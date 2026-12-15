package ember.editor.fx

import ember.editor.core.*
import javafx.geometry.{Insets, Point2D, Pos}
import javafx.scene.Node
import javafx.scene.control.Label
import javafx.scene.layout.{Background, BackgroundFill, CornerRadii, VBox}
import javafx.scene.paint.Color
import javafx.scene.shape.PathElement
import javafx.scene.text.{Text, TextAlignment, TextFlow}

import scala.collection.mutable
import scala.jdk.CollectionConverters.*

/** The look of a text block: the style its text starts from, and its frame.
  *
  * A node view derives it from its node -- a heading's level, a code block -- and, later, from
  * paragraph attributes (alignment, indents, spacing, docs/WORD-LEVEL-PLAN.md): those are fields
  * here, so a view that knows them sets them without a new kind of block.
  */
final case class FxBlockStyle(
    text: FxTextStyle = FxTextStyle.plain,
    padding: Insets = Insets.EMPTY,
    background: Option[Color] = None,
    alignment: TextAlignment = TextAlignment.LEFT,
    lineSpacing: Double = 0.0
)

/** A running input-method composition, shown inline and underlined: `text` is shown at the model
  * index `at`, with the input method's caret `caret` characters into it. It is not in the document.
  */
final case class FxComposition(at: Int, text: String, caret: Int)

/** A block of inline content -- a paragraph, a heading, a code block -- as one `TextFlow`.
  *
  * ==It owns its inline subtree==
  *
  * A `TextFlow` lays out a flat list of `Text` nodes and embedded nodes. A link is not a node of
  * its own there, so the block renders its whole inline subtree itself: one `Text` per run, styled
  * by its marks and the inline elements around it, and one node per inline atom (an image, a break)
  * and per opaque element (a note, whose text is a story of its own). The projection keeps no view
  * for any of them; when one changes, it asks the block to render again ([[render]]), and the block
  * compares node instances -- the document shares what did not change -- and writes only what
  * differs. A run keeps its `Text` while it is typed in.
  *
  * ==Indexes==
  *
  * A ''model index'' is a UTF-16 offset into the block's inline content: the runs one after
  * another, an inline atom or an opaque element one index wide. [[indexOf]] and [[pointAt]] convert
  * between model points and model indexes. A running composition (FX4) is shown inline but is not
  * in the model; the geometry of [[fragments]] takes model indexes and accounts for it.
  *
  * ==Fragments==
  *
  * The geometry -- caret, range, hit test, visual lines -- is per [[FxTextFragment]]. A block is
  * one fragment until a page view splits it ([[split]]): a paragraph that crosses a page edge is
  * two, each a flow of the whole paragraph seen through a window on its lines (XT-WL1 of
  * docs/WORD-LEVEL-PLAN.md, measured in spike S-WL3). Nothing that asks for geometry assumes one.
  */
final class FxTextBlock(
    val nodeId: NodeId,
    context: FxViewContext,
    initial: FxBlockStyle,
    val captioned: Boolean = false
) extends FxView:

  /** The flow the content stands in. */
  val flow: TextFlow = new TextFlow()

  private val caption: Option[Label] = Option.when(captioned) {
    val label = new Label()
    label.setManaged(false)
    label.setVisible(false)
    label.setMouseTransparent(true)
    label.setTextFill(context.theme.mutedColor)
    label.setFont(context.theme.font(FxTextStyle(scale = 0.8)))
    label
  }

  private val frame: Node = caption match
    case Some(label) =>
      val box = new VBox(0.0, label, flow)
      box.setFillWidth(true)
      box.setAlignment(Pos.TOP_RIGHT)
      box
    case None => flow

  def node: Node = frame

  private var parts: Vector[FxTextFragment] = Vector(new FxTextFragment(this, flow, 0, 0, None))
  private var mirrors: Vector[TextFlow]     = Vector.empty

  /** The block's fragments, in order: one, unless a page view has split the block ([[split]]). */
  def fragments: Vector[FxTextFragment] = parts

  /** Shows the block as several fragments, for a page view (spike S-WL3, 5.7.5 of
    * docs/WORD-LEVEL-PLAN.md): `starts` are the first lines of the fragments after the first, in
    * ascending order; empty makes the block one fragment again.
    *
    * The first fragment draws in [[flow]]. Every other one draws in a flow of its own, a mirror
    * with the same content, frame and width, so that it breaks the same lines; the page view clips
    * and shifts each flow to its fragment's lines.
    */
  def split(starts: Vector[Int]): Vector[FxTextFragment] =
    if starts != parts.drop(1).map(_.fromLine) then
      while mirrors.length < starts.length do mirrors :+= new TextFlow()
      mirrors.drop(starts.length).foreach(_.getChildren.clear())
      mirrors = mirrors.take(starts.length)
      val bounds = 0 +: starts
      parts = bounds.indices.toVector.map { k =>
        new FxTextFragment(
          this,
          if k == 0 then flow else mirrors(k - 1),
          k,
          bounds(k),
          bounds.lift(k + 1)
        )
      }
      syncMirrors()
    parts

  /** The flows of the fragments after the first: copies of [[flow]]'s frame and children. */
  private def syncMirrors(): Unit =
    mirrors.foreach(mirror => FxTextBlock.mirror(flow, mirror))

  private var blockStyle: FxBlockStyle = null
  private var dirty                    = true
  setStyle(initial)

  /** The style the block is drawn in. */
  def style: FxBlockStyle = blockStyle

  /** Changes the block's style. The text is drawn again at the next [[render]]. */
  def setStyle(next: FxBlockStyle): Unit =
    if next != blockStyle then
      blockStyle = next
      flow.setPadding(next.padding)
      flow.setBackground(
        next.background
          .map(color => new Background(new BackgroundFill(color, new CornerRadii(4), null)))
          .orNull
      )
      flow.setTextAlignment(next.alignment)
      flow.setLineSpacing(next.lineSpacing)
      dirty = true
      syncMirrors()

  /** A small text above the block's top right corner, for a code block's language. Only for a
    * captioned block; empty hides it.
    */
  def setCaption(text: String): Unit =
    caption.foreach { label =>
      label.setText(text)
      label.setVisible(text.nonEmpty)
      label.setManaged(text.nonEmpty)
    }

  /** The caption's text, empty if it has none. */
  def captionText: String = caption.map(_.getText).getOrElse("")

  // -----------------------------------------------------------------------------------------
  // Rendering
  // -----------------------------------------------------------------------------------------

  /** Where one inline node stands: its model index range and its place in its parent. */
  private final case class Segment(
      node: NodeId,
      start: Int,
      length: Int,
      text: Boolean,
      parent: NodeId,
      position: Int
  ):
    def end: Int = start + length

  private var rendered: Vector[EditorNode]         = Vector.empty
  private var segments: Vector[Segment]            = Vector.empty
  private var boundaries: Map[NodeId, Vector[Int]] = Map.empty
  private var modelLength                          = 0
  private var plain                                = ""
  private var shown                                = 0
  private var lastElement: ElementNode             = null
  private var lastDocument: DocumentRead           = null
  private var running: Option[FxComposition]       = None
  private val runTexts                             = mutable.HashMap.empty[NodeId, Text]
  private val atoms   = mutable.HashMap.empty[NodeId, (EditorNode, Node)]
  private var renders = 0

  /** How often the block's content was drawn; for tests, which check that unchanged blocks stay
    * untouched.
    */
  def renderCount: Int = renders

  /** The block's inline content as text: runs as they are, an inline atom as U+FFFC or the one
    * character it stands for (a line break). The composition is not in it. For accessibility.
    */
  def plainText: String = plain

  /** The number of model indexes after the first: the length of [[plainText]]. */
  def length: Int = modelLength

  /** The composition shown in this block, if one runs here. */
  def composition: Option[FxComposition] = running

  /** Shows a running composition, or stops showing it (FX4's input-method handling). */
  def showComposition(value: Option[FxComposition]): Unit =
    if value != running then
      running = value
      dirty = true
      if lastElement != null then render(lastElement, lastDocument): Unit

  /** Draws the block's inline content as the document has it, if it changed since the last time;
    * `true` if it drew.
    */
  def render(element: ElementNode, document: DocumentRead): Boolean =
    val subtree = FxTextBlock.subtree(element, document)
    lastElement = element
    lastDocument = document
    if !dirty && subtree.length == rendered.length &&
      subtree.indices.forall(i => subtree(i) eq rendered(i))
    then false
    else
      draw(element, document)
      rendered = subtree
      dirty = false
      renders += 1
      true

  private def draw(element: ElementNode, document: DocumentRead): Unit =
    val theme     = context.theme
    val pieces    = Vector.newBuilder[Node]
    val segs      = Vector.newBuilder[Segment]
    val bounds    = Map.newBuilder[NodeId, Vector[Int]]
    val text      = new StringBuilder
    val usedRuns  = mutable.HashSet.empty[NodeId]
    val usedAtoms = mutable.HashSet.empty[NodeId]
    var position  = 0
    var inserted  = running.forall(_.text.isEmpty)
    var lastChar  = '\u0000'

    def composing(): Unit =
      running.foreach { composition =>
        val node = new Text(composition.text)
        blockStyle.text.copy(underline = true).applyTo(node, theme)
        pieces += node
      }
      inserted = true

    // An inline atom, or an opaque element: one model index, one character or node in the flow.
    // An opaque element -- a note -- is a unit of this block's story; its own text is another
    // story and is not shown here (docs/WORD-LEVEL-PLAN.md, 5.2.1; C-WL16).
    def unit(node: EditorNode, style: FxTextStyle, parent: NodeId, index: Int): Unit =
      if !inserted && running.exists(_.at == position) then composing()
      val shownAs = atomNode(node, style)
      pieces += shownAs._1
      usedAtoms += node.id
      segs += Segment(node.id, position, 1, text = false, parent, index)
      text.append(shownAs._2)
      lastChar = shownAs._2
      position += 1

    def walk(parent: ElementNode, style: FxTextStyle): Unit =
      val marks = Vector.newBuilder[Int]
      parent.children.zipWithIndex.foreach { (childId, index) =>
        marks += position
        document.node(childId) match
          case Some(run: TextNode) =>
            val runStyle = context.support.styleOf(run.marks, style)
            val value    = run.text
            val at       = running.map(_.at).getOrElse(-1)
            if !inserted && at >= position && at < position + value.length then
              val head = value.substring(0, at - position)
              if head.nonEmpty then pieces += runText(run.id, head, runStyle)
              composing()
              val tail = value.substring(at - position)
              val rest = new Text(tail)
              runStyle.applyTo(rest, theme)
              pieces += rest
            else if value.nonEmpty then pieces += runText(run.id, value, runStyle)
            usedRuns += run.id
            segs += Segment(run.id, position, value.length, text = true, parent.id, index)
            text.append(value)
            if value.nonEmpty then lastChar = value.last
            position += value.length
          case Some(opaque: OpaqueElementNode) => unit(opaque, style, parent.id, index)
          case Some(inline: ElementNode)       =>
            walk(inline, context.support.inlineStyle(inline, style))
          case Some(atom) => unit(atom, style, parent.id, index)
          case None       => ()
      }
      marks += position
      bounds += parent.id -> marks.result()

    walk(element, blockStyle.text)
    if !inserted then composing()

    // An empty block, or one that ends in a line break, needs a line box for the caret: a zero
    // width space after the content. It is past every model index, so it changes no mapping.
    val ends = position == 0 || lastChar == '\n'
    if ends then
      val placeholder = runTexts.getOrElseUpdate(FxTextBlock.placeholderKey, new Text("​"))
      blockStyle.text.applyTo(placeholder, theme)
      pieces += placeholder
      usedRuns += FxTextBlock.placeholderKey

    runTexts.filterInPlace((id, _) => usedRuns(id))
    atoms.filterInPlace((id, _) => usedAtoms(id))
    segments = segs.result()
    boundaries = bounds.result()
    modelLength = position
    plain = text.result()
    val nodes = pieces.result()
    shown = nodes.iterator.map {
      case node: Text => node.getText.length
      case _          => 1
    }.sum
    FxTextBlock.place(flow.getChildren, nodes)
    syncMirrors()

  /** The `Text` of a run, kept while the run lives: typing changes its text, not the node. */
  private def runText(id: NodeId, value: String, style: FxTextStyle): Text =
    val node = runTexts.getOrElseUpdate(id, new Text())
    if node.getText != value then node.setText(value)
    style.applyTo(node, context.theme)
    node

  /** An inline atom's node, kept while the atom's value is the same instance. */
  private def atomNode(atom: EditorNode, style: FxTextStyle): (Node, Char) =
    val shown = atoms.get(atom.id) match
      case Some((value, node)) if value eq atom => node
      case _                                    =>
        val node = context.support.atomOf(atom, style, context) match
          case FxInline.Character(character) =>
            val text = new Text(character.toString)
            style.applyTo(text, context.theme)
            text
          case FxInline.Embedded(embedded) => embedded
        atoms.update(atom.id, (atom, node))
        node
    val character = shown match
      case text: Text if text.getText.length == 1 => text.getText.charAt(0)
      case _                                      => '￼'
    (shown, character)

  // -----------------------------------------------------------------------------------------
  // Model points and model indexes
  // -----------------------------------------------------------------------------------------

  /** The model index of a point in this block, if it is in it. */
  def indexOf(point: Point): Option[Int] = point match
    case Point.Text(node, offset, _) =>
      segments
        .find(segment => segment.text && segment.node == node)
        .map(segment => segment.start + math.max(0, math.min(offset, segment.length)))
    case Point.Children(parent, offset, _) =>
      boundaries.get(parent).map(marks => marks(math.max(0, math.min(offset, marks.length - 1))))

  /** The model point at a model index: inside the earlier run where two runs meet, so that typing
    * continues the run the caret came from; a child boundary next to an atom with no run there.
    */
  def pointAt(index: Int): Point =
    val at = math.max(0, math.min(index, modelLength))
    segments.find(segment => segment.text && at >= segment.start && at <= segment.end) match
      case Some(run) => Point.textBefore(run.node, at - run.start)
      case None      =>
        segments.find(segment => at == segment.start || at == segment.end) match
          case Some(atom) =>
            Point.childrenBefore(
              atom.parent,
              if at == atom.start then atom.position else atom.position + 1
            )
          case None => Point.childrenBefore(nodeId, 0)

  /** The fragment that shows a model index. Where two fragments meet, one index is the end of the
    * first's last line and the start of the next's first line: `atLineEnd` chooses the first, as it
    * does between two wrapped lines.
    */
  def fragmentAt(index: Int, atLineEnd: Boolean = false): FxTextFragment =
    if parts.length == 1 then parts.head
    else parts.find(_.shows(index, atLineEnd)).getOrElse(parts.last)

  // -----------------------------------------------------------------------------------------
  // For the fragments: from model indexes to the flow's characters and back
  // -----------------------------------------------------------------------------------------

  /** Where a model index is among the flow's characters: after a composition that starts before it.
    */
  private[fx] def displayIndex(index: Int): Int =
    val at = math.max(0, math.min(index, modelLength))
    running match
      case Some(composition) if at > composition.at => at + composition.text.length
      case _                                        => at

  /** The model index of a flow character index: inside a composition, its start. */
  private[fx] def modelIndex(display: Int): Int =
    val index = running match
      case Some(composition) if display > composition.at + composition.text.length =>
        display - composition.text.length
      case Some(composition) if display > composition.at => composition.at
      case _                                             => display
    math.max(0, math.min(index, modelLength))

  /** The number of characters the flow shows, placeholder and composition included. */
  private[fx] def shownLength: Int = shown

object FxTextBlock:

  private val placeholderKey = NodeId("ember.fx.placeholder")

  /** An element and every node below it, in document order. */
  private def subtree(element: ElementNode, document: DocumentRead): Vector[EditorNode] =
    val all                           = Vector.newBuilder[EditorNode]
    def visit(node: EditorNode): Unit =
      all += node
      node match
        case parent: ElementNode => parent.children.foreach(id => document.node(id).foreach(visit))
        case _                   => ()
    visit(element)
    all.result()

  /** Makes `target` show what `source` shows, so that it lays out alike: the frame, and a copy of
    * each child. A `Text` is copied with everything that changes its glyphs or their place; an
    * embedded node, which cannot have two parents, by an empty region of its size. Children that
    * match by kind are written only where they differ: typing in a split paragraph writes one
    * `Text` in each flow.
    */
  private[fx] def mirror(source: TextFlow, target: TextFlow): Unit =
    if target.getPadding != source.getPadding then target.setPadding(source.getPadding)
    if target.getBackground != source.getBackground then target.setBackground(source.getBackground)
    if target.getTextAlignment != source.getTextAlignment then
      target.setTextAlignment(source.getTextAlignment)
    if target.getLineSpacing != source.getLineSpacing then
      target.setLineSpacing(source.getLineSpacing)
    if target.getTabStopPolicy != source.getTabStopPolicy then
      target.setTabStopPolicy(source.getTabStopPolicy)
    val from = source.getChildren
    val to   = target.getChildren
    val same = from.size == to.size && (0 until from.size).forall { i =>
      (from.get(i), to.get(i)) match
        case (_: Text, _: Text)                                       => true
        case (a, b) if !a.isInstanceOf[Text] && !b.isInstanceOf[Text] => true
        case _                                                        => false
    }
    if !same then to.setAll(from.asScala.map(copy).asJava)
    else
      (0 until from.size).foreach { i =>
        (from.get(i), to.get(i)) match
          case (a: Text, b: Text)                 => copyText(a, b)
          case (a, b: javafx.scene.layout.Region) =>
            val bounds = a.getLayoutBounds
            if b.getPrefWidth != bounds.getWidth || b.getPrefHeight != bounds.getHeight then
              b.setMinSize(bounds.getWidth, bounds.getHeight)
              b.setPrefSize(bounds.getWidth, bounds.getHeight)
              b.setMaxSize(bounds.getWidth, bounds.getHeight)
          case _ => ()
      }

  private def copy(node: Node): Node = node match
    case text: Text =>
      val twin = new Text()
      copyText(text, twin)
      twin
    case other =>
      val bounds = other.getLayoutBounds
      val twin   = new javafx.scene.layout.Region()
      twin.setMinSize(bounds.getWidth, bounds.getHeight)
      twin.setPrefSize(bounds.getWidth, bounds.getHeight)
      twin.setMaxSize(bounds.getWidth, bounds.getHeight)
      twin

  private def copyText(from: Text, to: Text): Unit =
    if to.getText != from.getText then to.setText(from.getText)
    if to.getFont ne from.getFont then to.setFont(from.getFont)
    if to.getFill != from.getFill then to.setFill(from.getFill)
    if to.isUnderline != from.isUnderline then to.setUnderline(from.isUnderline)
    if to.isStrikethrough != from.isStrikethrough then to.setStrikethrough(from.isStrikethrough)
    if to.getTranslateY != from.getTranslateY then to.setTranslateY(from.getTranslateY)

  /** Makes `list` hold `wanted`, touching only the middle that differs. */
  private[fx] def place(list: javafx.collections.ObservableList[Node], wanted: Vector[Node]): Unit =
    val size = list.size
    if size != wanted.length || !wanted.indices.forall(i => list.get(i) eq wanted(i)) then
      val shorter = math.min(size, wanted.length)
      var prefix  = 0
      while prefix < shorter && (list.get(prefix) eq wanted(prefix)) do prefix += 1
      var suffix = 0
      while suffix < shorter - prefix &&
        (list.get(size - 1 - suffix) eq wanted(wanted.length - 1 - suffix))
      do suffix += 1
      list.remove(prefix, size - suffix)
      list.addAll(prefix, wanted.slice(prefix, wanted.length - suffix).asJava)

/** One flow of a [[FxTextBlock]] and its geometry, in the flow's own coordinates and in model
  * indexes.
  *
  * JavaFX 25's `getCaretShape`, `getRangeShape` and `getHitInfo` honour the flow's padding and
  * border (JDK-8341438, F-FX1-5 of docs/JAVAFX-PLAN.md), so a block may have both.
  *
  * A fragment shows the lines from `fromLine` up to `toLine` (exclusive; `None` to the end). Every
  * flow of a block lays out the whole block alike (spike S-WL3): line `n` has the same text and the
  * same bounds in each, and a fragment is its flow seen through a window on its lines.
  */
final class FxTextFragment private[fx] (
    val block: FxTextBlock,
    val flow: TextFlow,
    val index: Int,
    val fromLine: Int = 0,
    val toLine: Option[Int] = None
):

  /** Whether the fragment shows the whole block. */
  def isWhole: Boolean = fromLine == 0 && toLine.isEmpty

  /** The first and the last model index this fragment shows. One fragment shows the whole block. */
  def range: (Int, Int) =
    if isWhole then (0, block.length)
    else
      val own = lines
      if own.isEmpty then (0, block.length)
      else (own.head.start, if toLine.isEmpty then block.length else own.last.end)

  /** Where the fragment's window on its flow begins and ends, in the flow's coordinates: the top of
    * its first line (0 for the first fragment, which shows the flow's top inset) and the bottom of
    * its last (the flow's height for the last fragment).
    */
  def top: Double =
    if fromLine == 0 then 0.0 else lines.headOption.map(_.top).getOrElse(0.0)

  /** Where the window ends; see [[top]]. */
  def bottom: Double =
    if toLine.isEmpty then flow.getHeight
    else lines.lastOption.map(_.bottom).getOrElse(flow.getHeight)

  /** Whether this fragment shows a model index; see [[FxTextBlock.fragmentAt]]. */
  def shows(index: Int, atLineEnd: Boolean): Boolean =
    val (start, end) = range
    if index > start && index < end then true
    else if index == start && index == end then true
    else if index == start then !(atLineEnd && fromLine > 0)
    else if index == end then toLine.isEmpty || atLineEnd
    else false

  /** The caret at a model index. `atLineEnd` draws it after the character before it, so that a
    * caret at the end of a wrapped line stays on that line; during a composition, the input
    * method's caret is drawn instead.
    */
  def caretShape(index: Int, atLineEnd: Boolean): Vector[PathElement] =
    val total   = block.shownLength
    val display = block.composition match
      case Some(composition) => block.displayIndex(composition.at) + composition.caret
      case None              => block.displayIndex(index)
    if total == 0 then Vector.empty
    else if atLineEnd && display > 0 && block.composition.isEmpty then
      flow.getCaretShape(display - 1, false).toVector
    else if display < total then flow.getCaretShape(display, true).toVector
    else flow.getCaretShape(total - 1, false).toVector

  /** The shape of the model range from `start` to `end`, where this fragment shows it. */
  def rangeShape(start: Int, end: Int): Vector[PathElement] =
    val (first, last) = range
    val from          = block.displayIndex(math.max(start, first))
    val to            = math.min(block.displayIndex(math.min(end, last)), block.shownLength)
    if to <= from then Vector.empty else flow.getRangeShape(from, to, false).toVector

  /** The model index nearest to a point in the flow's coordinates, and whether that index is the
    * end of a wrapped line the point is on: the same index starts the next line too. A point above
    * or below the fragment's lines counts as on its first or last line.
    */
  def hit(x: Double, y: Double): (Int, Boolean) =
    val own = lines
    val at  =
      if isWhole || own.isEmpty then y
      else math.max(own.head.top + 0.5, math.min(y, own.last.bottom - 0.5))
    val display = flow.getHitInfo(new Point2D(x, at)).getInsertionIndex
    val index   = block.modelIndex(display)
    val line    = own.find(line => at >= line.top && at < line.bottom)
    (index, line.exists(line => index == line.end && index < block.length))

  /** The visual lines of this fragment, in model indexes. */
  def lines: Vector[FxLine] =
    val all = allLines
    if isWhole then all else all.slice(fromLine, toLine.getOrElse(all.length))

  /** Every visual line of the flow, the block's lines. */
  def allLines: Vector[FxLine] =
    flow.getLayoutInfo
      .getTextLines(false)
      .asScala
      .toVector
      .map { line =>
        val bounds = line.bounds
        FxLine(
          block.modelIndex(line.start),
          block.modelIndex(line.end),
          bounds.getMinX,
          bounds.getMinY,
          bounds.getMaxX,
          bounds.getMaxY
        )
      }

/** A visual line: its model index range (end exclusive, like JavaFX's) and its bounds, in the
  * coordinates of the flow that shows it.
  */
final case class FxLine(
    start: Int,
    end: Int,
    left: Double,
    top: Double,
    right: Double,
    bottom: Double
)
