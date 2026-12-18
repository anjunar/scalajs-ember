package ember.editor.fx

import ember.editor.core.*
import javafx.geometry.{Insets, Orientation, Point2D, Pos}
import javafx.scene.{Group, Node}
import javafx.scene.control.Label
import javafx.scene.layout.{Background, BackgroundFill, Border, CornerRadii, HBox, Region, VBox}
import javafx.scene.paint.Color
import javafx.scene.shape.{ClosePath, LineTo, MoveTo, Path, PathElement, StrokeLineCap}
import javafx.scene.text.{TabStop, TabStopPolicy, Text, TextAlignment, TextFlow}

import scala.collection.mutable
import scala.jdk.CollectionConverters.*

/** The look of a text block: the style its text starts from, and its frame.
  *
  * A node view derives it from its node -- a heading's level, a code block -- and from paragraph
  * formatting (alignment, indents, spacing, borders, docs/WORD-LEVEL-PLAN.md): those are fields
  * here, so a view that knows them sets them without a new kind of block.
  *
  * @param padding
  *   the space between the frame and the text
  * @param background
  *   the frame's fill
  * @param lineSpacing
  *   the extra space below each line, negative to set lines closer than the font's own height
  *   (`TextFlow.lineSpacing`)
  * @param margin
  *   the space around the frame, in a column of blocks: the space before and after a paragraph, its
  *   indents beyond its border
  * @param border
  *   the frame's border
  * @param firstLine
  *   how far the first line starts after the others, negative for a hanging indent: a spacer at the
  *   start of the flow, one index wide, that the model does not see (docs/WORD-LEVEL-PLAN.md,
  *   section 8)
  * @param tabs
  *   tab stops, from the frame's start edge, whatever the padding: as Word counts them from the
  *   margin and not from the indent
  * @param tabInterval
  *   the stops after the last of [[tabs]], 0 for JavaFX's default
  * @param drawnTabs
  *   the stops among [[tabs]] that JavaFX cannot show: centred, end and decimal stops, and stops
  *   with a leader. With one, a decorated block lays out all of its tabs itself, as spacers sized
  *   after a first layout (section 8 of docs/WORD-LEVEL-PLAN.md)
  * @param corner
  *   the radius of the background's corners
  * @param label
  *   the label of a numbered block, drawn after the first line's spacer as one index of the flow
  *   that the model does not see
  */
final case class FxBlockStyle(
    text: FxTextStyle = FxTextStyle.plain,
    padding: Insets = Insets.EMPTY,
    background: Option[Color] = None,
    alignment: TextAlignment = TextAlignment.LEFT,
    lineSpacing: Double = 0.0,
    margin: Insets = Insets.EMPTY,
    border: Option[Border] = None,
    firstLine: Double = 0.0,
    tabs: Vector[Double] = Vector.empty,
    tabInterval: Double = 0.0,
    corner: Double = 4.0,
    drawnTabs: Vector[FxTabStop] = Vector.empty,
    label: Option[FxLabel] = None
)

/** The label of a numbered block (docs/WORD-LEVEL-PLAN.md, 5.4): its text, in the block's text
  * style, at least `width` wide, so that a tab behind it reaches the hanging indent.
  */
final case class FxLabel(text: String, width: Double)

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
  *
  * ==Decorated==
  *
  * A block made with `decorated` draws what JavaFX's `Text` cannot (section 8 of
  * docs/WORD-LEVEL-PLAN.md): a run's background as a path behind the text, from the flow's range
  * shape, and an underline of another kind or colour as paths over it, from the flow's underline
  * shape. The block's own background and border then belong to a frame around the flow, so that a
  * run's background lies on the block's. Each further fragment of a split block has a frame of its
  * own with copies of them, so that a page shows the block's look on every page it is on (WL5).
  */
final class FxTextBlock(
    val nodeId: NodeId,
    context: FxViewContext,
    initial: FxBlockStyle,
    val captioned: Boolean = false,
    val decorated: Boolean = false
) extends FxView:

  require(!(captioned && decorated), "A text block is captioned or decorated, not both.")

  /** The flow the content stands in. */
  val flow: TextFlow = new TextFlow()

  private val caption: Option[Label] = Option.when(captioned) {
    val label = new Label()
    label.setManaged(false)
    label.setVisible(false)
    label.setMouseTransparent(true)
    FxLabels.color(label, context.theme.mutedColor)
    label.setFont(context.theme.font(FxTextStyle(scale = 0.8)))
    label
  }

  private val decorations: Option[FxDecoratedFrame] =
    Option.when(decorated)(new FxDecoratedFrame(flow, () => redecorate(), () => settleTabs()))

  private val frame: Node = caption match
    case Some(label) =>
      val box = new VBox(0.0, label, flow)
      box.setFillWidth(true)
      box.setAlignment(Pos.TOP_RIGHT)
      box
    case None => decorations.getOrElse(flow)

  /** The region that draws the block's background and border: the frame of a decorated block, the
    * flow otherwise.
    */
  private def framing: Region = decorations.getOrElse(flow)

  def node: Node = frame

  private var parts: Vector[FxTextFragment] = Vector(new FxTextFragment(this, flow, 0, 0, None))
  private var mirrors: Vector[TextFlow]     = Vector.empty
  private var mirrorFrames                  = Vector.empty[FxMirrorFrame]

  /** The block's fragments, in order: one, unless a page view has split the block ([[split]]). */
  def fragments: Vector[FxTextFragment] = parts

  /** Shows the block as several fragments, for a page view (spike S-WL3, 5.7.5 of
    * docs/WORD-LEVEL-PLAN.md): `starts` are the first lines of the fragments after the first, in
    * ascending order; empty makes the block one fragment again. A first start of 0 leaves the first
    * fragment empty ([[FxTextFragment.isEmpty]]): a block in a list or table whose lines all stand
    * on later pages than the list's or table's first part.
    *
    * The first fragment draws in [[flow]]. Every other one draws in a flow of its own, a mirror
    * with the same content, frame and width, so that it breaks the same lines; the page view clips
    * and shifts each flow to its fragment's lines.
    */
  def split(starts: Vector[Int]): Vector[FxTextFragment] =
    if starts != parts.drop(1).map(_.fromLine) then
      while mirrors.length < starts.length do
        val mirror = new TextFlow()
        mirrors :+= mirror
        if decorated then mirrorFrames :+= new FxMirrorFrame(mirror)
      mirrors.drop(starts.length).foreach(_.getChildren.clear())
      mirrors = mirrors.take(starts.length)
      mirrorFrames = mirrorFrames.take(starts.length)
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

  /** The flows of the fragments after the first: copies of [[flow]]'s frame and children, and of a
    * decorated block's frame.
    */
  private def syncMirrors(): Unit =
    mirrors.foreach(mirror => FxTextBlock.mirror(flow, mirror))
    mirrorFrames.foreach(_.copyFrame(framing))
    copies.foreach { (copy, copyFrame) =>
      FxTextBlock.mirror(flow, copy)
      copyFrame.foreach(_.copyFrame(framing))
    }

  /** The node that shows a fragment in a page: the block's own node for the first; for a further
    * one, the frame of its mirror in a decorated block, the mirror itself in any other.
    */
  private[fx] def nodeOf(fragment: Int): Node =
    if fragment == 0 then frame
    else mirrorFrames.lift(fragment - 1).getOrElse(mirrors(fragment - 1))

  private var copies = Vector.empty[(TextFlow, Option[FxMirrorFrame])]
  private var drawn  = (Vector.empty[Node], Vector.empty[Node])

  /** A copy of the block that is no fragment, for a page view's repeated table header (5.7.5): a
    * mirror flow with the same content and frame, kept in step with the block, in which nothing is
    * hit, selected or typed. It stands where the block's node would, moved by [[copyOffset]].
    * [[dropCopy]] lets go of it.
    */
  def copy(): Node =
    val twin  = new TextFlow()
    val frame = Option.when(decorated)(new FxMirrorFrame(twin))
    copies :+= ((twin, frame))
    FxTextBlock.mirror(flow, twin)
    frame.foreach { shown =>
      shown.copyFrame(framing)
      shown.draw(drawn._1.flatMap(FxTextBlock.copyShape), drawn._2.flatMap(FxTextBlock.copyShape))
    }
    frame.getOrElse(twin)

  /** Lets go of a [[copy]]. */
  def dropCopy(node: Node): Unit =
    copies = copies.filterNot { (twin, frame) =>
      val gone = frame.getOrElse(twin) eq node
      if gone then twin.getChildren.clear()
      gone
    }

  /** How far from where the block's node stands a [[copy]] stands: nothing in a frame like the
    * block's, the flow's place in the block's node for a bare flow.
    */
  def copyOffset: Point2D = if decorated then Point2D.ZERO else parts.head.flowOffset

  private var blockStyle: FxBlockStyle = null
  private var dirty                    = true
  setStyle(initial)

  /** The style the block is drawn in. */
  def style: FxBlockStyle = blockStyle

  /** Changes the block's style. The text is drawn again at the next [[render]]. */
  def setStyle(next: FxBlockStyle): Unit =
    if next != blockStyle then
      val before = blockStyle
      blockStyle = next
      flow.setPadding(next.padding)
      framing.setBackground(
        next.background
          .map(color =>
            new Background(
              new BackgroundFill(
                context.theme.fill(color),
                if next.corner > 0 then new CornerRadii(next.corner) else CornerRadii.EMPTY,
                null
              )
            )
          )
          .orNull
      )
      framing.setBorder(next.border.orNull)
      flow.setTextAlignment(next.alignment)
      flow.setLineSpacing(next.lineSpacing)
      if before == null || before.tabs != next.tabs || before.tabInterval != next.tabInterval then
        flow.setTabStopPolicy(FxTextBlock.tabPolicy(next.tabs, next.tabInterval))
      VBox.setMargin(frame, if next.margin == Insets.EMPTY then null else next.margin)
      dirty = true
      syncMirrors()

  private var styler: Option[(TextNode, DocumentRead, FxTextStyle) => FxTextStyle] = None

  /** Styles the block's runs with a function of its own instead of their marks: the Word profile's
    * resolved formatting, which comes from the document's styles. It gets the run, the document and
    * the style of the text around the run.
    */
  def setRunStyle(style: (TextNode, DocumentRead, FxTextStyle) => FxTextStyle): Unit =
    styler = Some(style)
    dirty = true

  /** Draws the content again at the next [[render]], although no node of it changed: for a view
    * whose look comes from outside its nodes, a style for one.
    */
  def invalidate(): Unit = dirty = true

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
      position: Int,
      hidden: Boolean = false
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
  private val tabSpacers                           = mutable.HashMap.empty[NodeId, FxTabSpacer]
  // The tabs a decorated block lays out itself: spacer, model index, the run's style; and the
  // leader each one got at the last layout.
  private var tabUnits: Vector[(FxTabSpacer, Int, FxTextStyle)] = Vector.empty
  private var tabLeaders: Vector[FxTabLeader]                   = Vector.empty
  private val atoms = mutable.HashMap.empty[NodeId, (EditorNode, Node)]
  // The atoms drawn through `atomIn`, with the style they were drawn in: asked again at each render.
  private val derived = mutable.HashMap.empty[NodeId, (FxTextStyle, Node)]
  private var renders = 0

  /** Whether the flow starts with the first line's spacer: one flow index before the model's. */
  private var lead                                            = 0
  private var spacer: (Double, Node)                          = null
  private var decorationRuns: Vector[(Int, Int, FxTextStyle)] = Vector.empty
  private var runStyles: Map[NodeId, FxTextStyle]             = Map.empty

  /** How often the block's content was drawn; for tests, which check that unchanged blocks stay
    * untouched.
    */
  def renderCount: Int = renders

  /** The style a run was last drawn in, while it is in this block. */
  def styleOf(run: NodeId): Option[FxTextStyle] = runStyles.get(run)

  /** The `Text` that shows a run, while it is in this block: its first piece, for a run in small
    * capitals.
    */
  def textOf(run: NodeId): Option[Text] = runTexts.get(run)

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
  // Whether every atom drawn through `atomIn` would be drawn by the same node again: a view that
  // changes its node itself (a field's value) needs no new drawing, another answer does.
  private def derivedHold(document: DocumentRead): Boolean =
    derived.forall { case (id, (style, drawn)) =>
      document.node(id).forall { atom =>
        context.support.atomIn(atom, document, style, context) match
          case Some(FxInline.Embedded(node))       => node eq drawn
          case Some(FxInline.Character(character)) =>
            drawn match
              case text: Text => text.getText == character.toString
              case _          => false
          case None => false
      }
    }

  def render(element: ElementNode, document: DocumentRead): Boolean =
    val subtree = FxTextBlock.subtree(element, document)
    lastElement = element
    lastDocument = document
    if !dirty && subtree.length == rendered.length &&
      subtree.indices.forall(i => subtree(i) eq rendered(i)) && derivedHold(document)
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
    val decorated = Vector.newBuilder[(Int, Int, FxTextStyle)]
    val styles    = Map.newBuilder[NodeId, FxTextStyle]
    val tabs      = Vector.newBuilder[(FxTabSpacer, Int, FxTextStyle)]
    val spacers   = mutable.HashSet.empty[NodeId]
    val drawsTabs = decorations.isDefined && blockStyle.drawnTabs.nonEmpty
    var position  = 0
    var inserted  = running.forall(_.text.isEmpty)
    var lastChar  = '\u0000'

    // The first line's spacer: one index of the flow before the model's first.
    lead = 0
    if blockStyle.firstLine != 0 then
      pieces += firstLineSpacer(blockStyle.firstLine)
      lead = 1
    blockStyle.label.foreach { label =>
      pieces += labelNode(label)
      lead += 1
    }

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
      val shownAs = atomNode(node, style, document)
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
          case Some(run: TextNode) if context.hides(run, document) =>
            // A run the view hides (docs/WORD-LEVEL-PLAN.md, 5.9): no text in the flow and no
            // model index; a point in it stands where it would start.
            segs += Segment(run.id, position, 0, text = true, parent.id, index, hidden = true)
          case Some(run: TextNode) =>
            val runStyle = styler match
              case Some(styled) => styled(run, document, style)
              case None         => context.support.styleOf(run.marks, style)
            styles += run.id -> runStyle
            val value = run.text
            val at    = running.map(_.at).getOrElse(-1)
            if !inserted && at >= position && at < position + value.length then
              val head = value.substring(0, at - position)
              if head.nonEmpty then pieces += runText(run.id, head, runStyle)
              composing()
              val tail = value.substring(at - position)
              val rest = new Text(FxTextBlock.cased(tail, runStyle.caps))
              runStyle.applyTo(rest, theme)
              pieces += rest
            else if value.nonEmpty then
              // A run in a block that lays out its tabs itself: a spacer for each tab, the text
              // between them in `Text`s of their own, the first under the run's id.
              val parts =
                if drawsTabs && value.contains('\t') then FxTextBlock.cut(value) else Vector(value)
              var offset = 0
              var texts  = 0
              parts.foreach { part =>
                if parts.length > 1 && part == "\t" then
                  val key    = NodeId(s"${run.id.value}~tab~$offset")
                  val spacer = tabSpacers.getOrElseUpdate(key, new FxTabSpacer())
                  pieces += spacer
                  spacers += key
                  tabs += ((spacer, position + offset, runStyle))
                else
                  val key = if texts == 0 then run.id else NodeId(s"${run.id.value}~part~$offset")
                  texts += 1
                  if runStyle.caps == FxCaps.Small then
                    smallCaps(key, part, runStyle).foreach { (piece, text) =>
                      pieces += text
                      usedRuns += piece
                    }
                  else
                    pieces += runText(key, part, runStyle)
                    usedRuns += key
                offset += part.length
              }
            if decorations.isDefined && runStyle.isDecorated && value.nonEmpty then
              decorated += ((position, position + value.length, runStyle))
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
    tabSpacers.filterInPlace((id, _) => spacers(id))
    tabUnits = tabs.result()
    tabLeaders = tabUnits.map(_ => FxTabLeader.Blank)
    atoms.filterInPlace((id, _) => usedAtoms(id))
    derived.filterInPlace((id, _) => usedAtoms(id))
    decorationRuns = decorated.result()
    runStyles = styles.result()
    decorations.foreach(_.requestLayout())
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
    val node  = runTexts.getOrElseUpdate(id, new Text())
    val shown = FxTextBlock.cased(value, style.caps)
    if node.getText != shown then node.setText(shown)
    style.applyTo(node, context.theme)
    node

  /** A run in small capitals, synthetic (JavaFX has no OpenType features): each stretch of lower
    * case as capitals at 80 % of the size in a `Text` of its own, on the same baseline. The pieces
    * add up to the run's length, so every index stays.
    */
  private def smallCaps(id: NodeId, value: String, style: FxTextStyle): Vector[(NodeId, Text)] =
    val size    = style.size.getOrElse(context.theme.fontSize) * style.scale
    val small   = style.copy(size = Some(size * 0.8), scale = 1.0, caps = FxCaps.Normal)
    val capital = style.copy(caps = FxCaps.Normal)
    def lower(char: Char): Boolean =
      Character.isLowerCase(char) && FxTextStyle.upper(char.toString) != char.toString
    val pieces = Vector.newBuilder[(NodeId, Text)]
    var start  = 0
    var k      = 0
    while start < value.length do
      val isLower = lower(value.charAt(start))
      var end     = start + 1
      while end < value.length && lower(value.charAt(end)) == isLower do end += 1
      val key   = if k == 0 then id else NodeId(s"${id.value}~caps~$k")
      val piece = value.substring(start, end)
      pieces += key -> runText(
        key,
        if isLower then FxTextStyle.upper(piece) else piece,
        if isLower then small else capital
      )
      start = end
      k += 1
    pieces.result()

  /** The label of a numbered block, one node of the flow: its text in the block's style. */
  private def labelNode(label: FxLabel): Node =
    val text = new Text(label.text)
    blockStyle.text.applyTo(text, context.theme)
    val box = new HBox(text)
    box.setMinWidth(label.width)
    box.setMouseTransparent(true)
    box.getStyleClass.add("ember-label")
    box

  /** The first line's spacer: a fixed width ahead of the text, or a node of negative width that
    * pulls the first line back for a hanging indent (a `Region` clamps a negative width to 0, a
    * `Group` does not have to). Kept while the width stays.
    */
  private def firstLineSpacer(width: Double): Node =
    if spacer == null || spacer._1 != width then
      val node =
        if width > 0 then
          val region = new Region()
          region.setMinWidth(width)
          region.setPrefWidth(width)
          region.setMaxWidth(width)
          region
        else
          new Group():
            override def prefWidth(height: Double): Double = width
            override def minWidth(height: Double): Double  = width
            override def maxWidth(height: Double): Double  = width
      spacer = (width, node)
    spacer._2

  /** Draws the runs' backgrounds and decorations of a decorated block from the flow's geometry: at
    * every layout, since a new width wraps the lines anew.
    */
  private def redecorate(): Unit = decorations.foreach { frame =>
    val back  = Vector.newBuilder[Node]
    val front = Vector.newBuilder[Node]
    decorationRuns.foreach { (start, end, style) =>
      val from = displayIndex(start)
      val to   = displayIndex(end)
      style.background.foreach { color =>
        val path = new Path(flow.getRangeShape(from, to, false)*)
        path.setFill(context.theme.fill(color))
        path.setStroke(null)
        back += path
      }
      style.decoration.foreach { decoration =>
        val color =
          decoration.color.fold(style.color.in(context.theme))(context.theme.ink)
        FxTextBlock.rectangles(flow.getUnderlineShape(from, to).toVector).foreach { line =>
          front ++= FxTextBlock.stroke(decoration.stroke, line, color)
        }
      }
    }
    tabUnits.zip(tabLeaders).foreach { case ((spacer, _, style), leader) =>
      if leader != FxTabLeader.Blank && spacer.advance > 0 then
        val bounds = spacer.getBoundsInParent
        val size   = style.size.getOrElse(context.theme.fontSize) * style.scale
        front ++= FxTextBlock.leader(
          leader,
          bounds.getMinX,
          bounds.getMaxX,
          bounds.getMaxY,
          size,
          style.color.in(context.theme)
        )
    }
    val behind = back.result()
    val over   = front.result()
    frame.draw(behind, over)
    drawn = (behind, over)
    // The mirrors lay their lines out alike: copies of the same paths show the same decorations
    // there, and a tab sized in this layout is sized in theirs.
    if mirrors.nonEmpty || copies.nonEmpty then
      syncMirrors()
      (mirrorFrames ++ copies.flatMap(_._2)).foreach(mirror =>
        mirror.draw(behind.flatMap(FxTextBlock.copyShape), over.flatMap(FxTextBlock.copyShape))
      )
  }

  /** Sizes the tabs the block lays out itself, after a layout of the flow; `true` if a width
    * changed and the flow has to lay out again.
    *
    * Tab by tab, in order: a tab starts where the layout put it, moved by the tabs before it on its
    * line that this pass changed; it goes to its stop ([[FxTabStop.target]]) and advances so that
    * the text behind it, up to the next tab, lines up there. That text is measured on its first
    * line: where it wraps, its stop is missed (section 8 of docs/WORD-LEVEL-PLAN.md).
    */
  private def settleTabs(): Boolean =
    if tabUnits.isEmpty then false
    else
      val drawn = blockStyle.drawnTabs
      val stops = (blockStyle.tabs
        .filterNot(at => drawn.exists(stop => math.abs(stop.position - at) < 0.001))
        .map(FxTabStop(_)) ++ drawn).sortBy(_.position)
      var changed = false
      var line    = Double.NaN
      var shift   = 0.0
      tabLeaders = tabUnits.zipWithIndex.map { case ((spacer, index, _), k) =>
        val bounds = spacer.getBoundsInParent
        if bounds.getMaxY != line then
          line = bounds.getMaxY
          shift = 0.0
        val from             = bounds.getMinX + shift
        val stop             = FxTabStop.target(stops, from, blockStyle.tabInterval)
        val (after, decimal) =
          if stop.align == FxTabAlign.Start then (0.0, None)
          else behind(index, tabUnits.lift(k + 1).map(_._2).getOrElse(modelLength))
        val advance = FxTabStop.advance(stop, from, after, decimal)
        if math.abs(advance - spacer.advance) > 0.25 then
          shift += advance - spacer.advance
          spacer.setAdvance(advance)
          changed = true
        stop.leader
      }
      changed

  // The width of the text behind the tab at `index`, up to `end`, on its first line, and the width
  // up to its decimal separator.
  private def behind(index: Int, end: Int): (Double, Option[Double]) =
    def width(from: Int, to: Int): Double =
      if to <= from then 0.0
      else
        FxTextBlock
          .rectangles(flow.getRangeShape(displayIndex(from), displayIndex(to), false).toVector)
          .headOption
          .map((left, _, right, _) => right - left)
          .getOrElse(0.0)
    val start   = index + 1
    val text    = plain.substring(math.min(start, plain.length), math.min(end, plain.length))
    val decimal = text.indexWhere(char => char == '.' || char == ',')
    (width(start, end), Option.when(decimal >= 0)(width(start, start + decimal)))

  /** An inline atom's node, kept while the atom's value is the same instance. */
  private def atomNode(atom: EditorNode, style: FxTextStyle, document: DocumentRead): (Node, Char) =
    val fromDocument = context.support.atomIn(atom, document, style, context).map { inline =>
      val node = (inline, atoms.get(atom.id)) match
        case (FxInline.Embedded(embedded), _) => embedded
        case (FxInline.Character(character), Some((_, known: Text)))
            if known.getText == character.toString =>
          style.applyTo(known, context.theme)
          known
        case (FxInline.Character(character), _) =>
          val text = new Text(character.toString)
          style.applyTo(text, context.theme)
          text
      atoms.update(atom.id, (atom, node))
      derived.update(atom.id, (style, node))
      node
    }
    val shown = fromDocument.getOrElse(atoms.get(atom.id) match
      case Some((value, node)) if value eq atom => node
      case _                                    =>
        val node = context.support.atomOf(atom, style, context) match
          case FxInline.Character(character) =>
            val text = new Text(character.toString)
            style.applyTo(text, context.theme)
            text
          case FxInline.Embedded(embedded) => embedded
        atoms.update(atom.id, (atom, node))
        node)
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
    segments
      .find(segment => segment.text && !segment.hidden && at >= segment.start && at <= segment.end)
      .orElse(
        segments.find(segment => segment.text && at >= segment.start && at <= segment.end)
      ) match
      case Some(run) => Point.textBefore(run.node, at - run.start)
      case None      =>
        segments.find(segment => at == segment.start || at == segment.end) match
          case Some(atom) =>
            Point.childrenBefore(
              atom.parent,
              if at == atom.start then atom.position else atom.position + 1
            )
          case None => Point.childrenBefore(nodeId, 0)

  /** The inline atom -- a picture, a break, a field -- that stands at a model index. */
  def atomAt(index: Int): Option[NodeId] =
    segments.collectFirst { case atom if !atom.text && atom.start == index => atom.node }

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

  /** Where a model index is among the flow's characters: after the first line's spacer, and after a
    * composition that starts before it.
    */
  private[fx] def displayIndex(index: Int): Int =
    val at = math.max(0, math.min(index, modelLength))
    lead + (running match
      case Some(composition) if at > composition.at => at + composition.text.length
      case _                                        => at)

  /** The model index of a flow character index: inside a composition, its start; the first line's
    * spacer is the model's first index.
    */
  private[fx] def modelIndex(display: Int): Int =
    val shown = display - lead
    val index = running match
      case Some(composition) if shown > composition.at + composition.text.length =>
        shown - composition.text.length
      case Some(composition) if shown > composition.at => composition.at
      case _                                           => shown
    math.max(0, math.min(index, modelLength))

  /** The number of characters the flow shows, placeholder and composition included. */
  private[fx] def shownLength: Int = shown

object FxTextBlock:

  private val placeholderKey = NodeId("ember.fx.placeholder")

  /** Text as its case is shown; small capitals are split by the block ([[FxCaps]]). */
  private[fx] def cased(value: String, caps: FxCaps): String =
    if caps == FxCaps.All then FxTextStyle.upper(value) else value

  /** A text cut at its tabs: each tab alone, the text between them, no empty piece. */
  private[fx] def cut(value: String): Vector[String] =
    val out  = Vector.newBuilder[String]
    val text = new StringBuilder
    value.foreach { char =>
      if char == '\t' then
        if text.nonEmpty then out += text.result()
        text.clear()
        out += "\t"
      else text += char
    }
    if text.nonEmpty then out += text.result()
    out.result()

  /** A leader from `left` to `right` on the line whose baseline is at `baseline`, for text of
    * `size` pixels: dots and dashes just above the baseline, a line where an underline goes, middle
    * dots at half the height of a small letter.
    */
  private[fx] def leader(
      kind: FxTabLeader,
      left: Double,
      right: Double,
      baseline: Double,
      size: Double,
      color: Color
  ): Vector[Node] =
    def line(y: Double, width: Double, dashes: Double*): Path =
      val path = new Path(new MoveTo(left, y), new LineTo(right, y))
      path.setStroke(color)
      path.setStrokeWidth(width)
      path.setStrokeLineCap(if dashes.nonEmpty && dashes.head < 1.5 then StrokeLineCap.ROUND
      else StrokeLineCap.BUTT)
      path.getStrokeDashArray.setAll(dashes.map(dash => java.lang.Double.valueOf(dash))*)
      path
    kind match
      case FxTabLeader.Blank      => Vector.empty
      case FxTabLeader.Dots       => Vector(line(baseline - 1.2, 1.2, 0.1, 3.9))
      case FxTabLeader.MiddleDots => Vector(line(baseline - size * 0.25, 1.2, 0.1, 3.9))
      case FxTabLeader.Dashes     => Vector(line(baseline - 1.5, 1.0, 3.0, 3.0))
      case FxTabLeader.Line       => Vector(line(baseline + 1.5, 1.0))
      case FxTabLeader.Thick      => Vector(line(baseline + 1.5, 2.0))

  /** The tab stops of a flow; `null` for JavaFX's default. */
  private[fx] def tabPolicy(stops: Vector[Double], interval: Double): TabStopPolicy =
    if stops.isEmpty && interval <= 0 then null
    else
      val policy = new TabStopPolicy()
      policy.tabStops().setAll(stops.map(new TabStop(_)).asJava)
      if interval > 0 then policy.setDefaultInterval(interval)
      policy

  /** The rectangles of a shape made of closed four-cornered paths, as `getUnderlineShape` gives
    * them: left, top, right, bottom.
    */
  def rectangles(
      elements: Vector[PathElement]
  ): Vector[(Double, Double, Double, Double)] =
    val found         = Vector.newBuilder[(Double, Double, Double, Double)]
    var points        = Vector.empty[(Double, Double)]
    def close(): Unit =
      if points.nonEmpty then
        val xs = points.map(_._1)
        val ys = points.map(_._2)
        found += ((xs.min, ys.min, xs.max, ys.max))
      points = Vector.empty
    elements.foreach {
      case move: MoveTo =>
        close()
        points = Vector((move.getX, move.getY))
      case line: LineTo => points :+= (line.getX, line.getY)
      case _: ClosePath => close()
      case _            => ()
    }
    close()
    found.result()

  /** An underline of a kind over one line's underline rectangle (spike S-WL3's emulation). */
  def stroke(
      kind: FxStroke,
      line: (Double, Double, Double, Double),
      color: Color
  ): Vector[Node] =
    val (left, top, right, bottom)            = line
    val thickness                             = math.max(1.0, bottom - top)
    def bar(dy: Double, height: Double): Path =
      val path = new Path(
        new MoveTo(left, top + dy),
        new LineTo(right, top + dy),
        new LineTo(right, top + dy + height),
        new LineTo(left, top + dy + height),
        new ClosePath()
      )
      path.setFill(color)
      path.setStroke(null)
      path
    def dashed(dashes: Double*): Path =
      val y    = top + thickness / 2
      val path = new Path(new MoveTo(left, y), new LineTo(right, y))
      path.setStroke(color)
      path.setStrokeWidth(thickness)
      path.setStrokeLineCap(StrokeLineCap.BUTT)
      path.getStrokeDashArray.setAll(
        dashes.map(dash => java.lang.Double.valueOf(dash * thickness))*
      )
      path
    kind match
      case FxStroke.Single => Vector(bar(0, thickness))
      case FxStroke.Thick  => Vector(bar(0, thickness * 2))
      case FxStroke.Double => Vector(bar(-thickness, thickness), bar(thickness * 1.5, thickness))
      case FxStroke.Dotted => Vector(dashed(1, 2))
      case FxStroke.Dashed => Vector(dashed(4, 3))
      case FxStroke.Wavy   =>
        val y        = top + thickness / 2
        val amp      = 1.5 * thickness
        val elements = Vector.newBuilder[PathElement]
        elements += new MoveTo(left, y)
        var x  = left
        var up = true
        while x < right do
          x = math.min(right, x + 2 * thickness)
          elements += new LineTo(x, if up then y - amp else y + amp)
          up = !up
        val path = new Path(elements.result().asJava)
        path.setStroke(color)
        path.setStrokeWidth(thickness)
        path.setFill(null)
        Vector(path)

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
    if target.getBorder != source.getBorder then target.setBorder(source.getBorder)
    val from = source.getChildren
    val to   = target.getChildren
    val same = from.size == to.size && (0 until from.size).forall { i =>
      (from.get(i), to.get(i)) match
        case (a: FxCopiedNode, b)                                     => a.copies(b)
        case (_: Text, _: Text)                                       => true
        case (a, b) if !a.isInstanceOf[Text] && !b.isInstanceOf[Text] => true
        case _                                                        => false
    }
    if !same then to.setAll(from.asScala.map(copy).asJava)
    else
      (0 until from.size).foreach { i =>
        (from.get(i), to.get(i)) match
          case (a: Text, b: Text)                 => copyText(a, b)
          case (_: FxCopiedNode, _)               => ()
          case (a, b: javafx.scene.layout.Region) =>
            val bounds = a.getLayoutBounds
            if b.getPrefWidth != bounds.getWidth || b.getPrefHeight != bounds.getHeight then
              b.setMinSize(bounds.getWidth, bounds.getHeight)
              b.setPrefSize(bounds.getWidth, bounds.getHeight)
              b.setMaxSize(bounds.getWidth, bounds.getHeight)
          case _ => ()
      }

  private def copy(node: Node): Node = node match
    case copied: FxCopiedNode => copied.copyNode()
    case text: Text           =>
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

  /** A copy of a drawn shape, for a mirror's frame: the decorations are paths. */
  private[fx] def copyShape(node: Node): Option[Node] = node match
    case path: Path =>
      val twin = new Path(path.getElements)
      twin.setFill(path.getFill)
      twin.setStroke(path.getStroke)
      twin.setStrokeWidth(path.getStrokeWidth)
      twin.setStrokeLineCap(path.getStrokeLineCap)
      twin.setStrokeLineJoin(path.getStrokeLineJoin)
      twin.getStrokeDashArray.setAll(path.getStrokeDashArray)
      twin.setOpacity(path.getOpacity)
      Some(twin)
    case _ => None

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

  /** Whether the fragment shows no line: the first fragment of a block in a list or table that a
    * page view divides, where the block's lines all stand on later pages. It shows no index, and no
    * caret, hit or selection goes to it.
    */
  def isEmpty: Boolean = toLine.contains(fromLine)

  /** The first and the last model index this fragment shows. One fragment shows the whole block. */
  def range: (Int, Int) =
    if isWhole then (0, block.length)
    else if isEmpty then
      val at = allLines.lift(fromLine).map(_.start).getOrElse(0)
      (at, at)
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
    if isEmpty then false
    else if index > start && index < end then true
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

  /** The underline rectangles of the model range from `start` to `end`, one per line, where this
    * fragment shows it: what a decoration painter draws a line of any kind over.
    */
  def underlineShape(start: Int, end: Int): Vector[PathElement] =
    val (from, to) = displayRange(start, end)
    if to <= from then Vector.empty else flow.getUnderlineShape(from, to).toVector

  /** The strike-through rectangles of the model range from `start` to `end`, one per line. */
  def strikeShape(start: Int, end: Int): Vector[PathElement] =
    val (from, to) = displayRange(start, end)
    if to <= from then Vector.empty else flow.getStrikeThroughShape(from, to).toVector

  private def displayRange(start: Int, end: Int): (Int, Int) =
    val (first, last) = range
    (
      block.displayIndex(math.max(start, first)),
      math.min(block.displayIndex(math.min(end, last)), block.shownLength)
    )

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

  /** The node that shows this fragment in a page: for the first fragment the block's node, for a
    * further one its mirror (in a frame of its own if the block is decorated). It lays out like the
    * block's node and is as wide; a page view clips it to the fragment's lines.
    */
  def node: Node = block.nodeOf(index)

  /** Where this fragment's flow stands in [[node]], as last laid out: the frame's insets, a code
    * block's caption above the flow.
    */
  def flowOffset: Point2D =
    var point   = new Point2D(0, 0)
    var current = flow: Node
    val top     = node
    while current != null && (current ne top) do
      point = current.localToParent(point)
      current = current.getParent
    point

  /** How far from where the block's node stands this fragment's [[node]] must stand, so that its
    * flow lies where the block's flow lies: nothing for the first fragment and for a mirror in a
    * frame like the block's; a bare mirror stands where the block's flow stands in its node.
    */
  def nodeOffset: Point2D =
    if index == 0 || !node.isInstanceOf[TextFlow] then Point2D.ZERO
    else block.fragments.head.flowOffset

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

/** The frame of a decorated [[FxTextBlock]]: the block's background and border around its flow, a
  * layer of run backgrounds between them and the text, and a layer of decorations over the text.
  * Both layers are in the flow's coordinates and are drawn again after every layout.
  */
private[fx] final class FxDecoratedFrame(flow: TextFlow, redraw: () => Unit, settle: () => Boolean)
    extends Region:

  private val back  = new Group()
  private val front = new Group()
  Vector(back, front).foreach { layer =>
    layer.setManaged(false)
    layer.setMouseTransparent(true)
  }
  getChildren.setAll(back, flow, front)

  override def getContentBias: Orientation = Orientation.HORIZONTAL

  private def across: Double = snappedLeftInset + snappedRightInset

  override protected def computeMinWidth(height: Double): Double = across + flow.minWidth(-1)

  override protected def computePrefWidth(height: Double): Double = across + flow.prefWidth(-1)

  override protected def computeMinHeight(width: Double): Double =
    snappedTopInset + snappedBottomInset + flow.minHeight(if width < 0 then -1 else width - across)

  override protected def computePrefHeight(width: Double): Double =
    snappedTopInset + snappedBottomInset + flow.prefHeight(if width < 0 then -1 else width - across)

  override protected def layoutChildren(): Unit =
    val x = snappedLeftInset
    val y = snappedTopInset
    flow.resizeRelocate(x, y, getWidth - across, getHeight - y - snappedBottomInset)
    flow.layout()
    // Tabs the block lays out itself: sized after this layout, then laid out again, a few times at
    // most, since a tab can move the line breaks behind it.
    var passes = 0
    while passes < 6 && settle() do
      flow.requestLayout()
      flow.layout()
      passes += 1
    Vector(back, front).foreach { layer =>
      layer.setLayoutX(x)
      layer.setLayoutY(y)
    }
    redraw()

  /** Shows these paths, in the flow's coordinates. */
  def draw(behind: Vector[Node], over: Vector[Node]): Unit =
    back.getChildren.setAll(behind*)
    front.getChildren.setAll(over*)

/** The frame of a further fragment of a decorated [[FxTextBlock]]: the block's background and
  * border around a mirror flow, and copies of its run backgrounds and decorations (WL5). The mirror
  * breaks the same lines as the block's flow, so the copied paths, in the flow's coordinates, fall
  * on the same text.
  */
private[fx] final class FxMirrorFrame(flow: TextFlow) extends Region:

  private val back  = new Group()
  private val front = new Group()
  Vector(back, front).foreach { layer =>
    layer.setManaged(false)
    layer.setMouseTransparent(true)
  }
  getChildren.setAll(back, flow, front)

  /** Takes over the background and border of the block's frame. */
  def copyFrame(source: Region): Unit =
    if getBackground != source.getBackground then setBackground(source.getBackground)
    if getBorder != source.getBorder then setBorder(source.getBorder)

  override def getContentBias: Orientation = Orientation.HORIZONTAL

  private def across: Double = snappedLeftInset + snappedRightInset

  override protected def computeMinWidth(height: Double): Double = across + flow.minWidth(-1)

  override protected def computePrefWidth(height: Double): Double = across + flow.prefWidth(-1)

  override protected def computeMinHeight(width: Double): Double =
    snappedTopInset + snappedBottomInset + flow.minHeight(if width < 0 then -1 else width - across)

  override protected def computePrefHeight(width: Double): Double =
    snappedTopInset + snappedBottomInset + flow.prefHeight(if width < 0 then -1 else width - across)

  override protected def layoutChildren(): Unit =
    val x = snappedLeftInset
    val y = snappedTopInset
    flow.resizeRelocate(x, y, getWidth - across, getHeight - y - snappedBottomInset)
    Vector(back, front).foreach { layer =>
      layer.setLayoutX(x)
      layer.setLayoutY(y)
    }

  /** Shows these paths, in the flow's coordinates. */
  def draw(behind: Vector[Node], over: Vector[Node]): Unit =
    back.getChildren.setAll(behind*)
    front.getChildren.setAll(over*)
