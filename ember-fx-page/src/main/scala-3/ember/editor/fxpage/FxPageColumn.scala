package ember.editor.fxpage

import ember.editor.core.*
import ember.editor.format.{FormatMarkResolver, RepeatHeaderRow, ResolvedRunFormat}
import ember.editor.fx.*
import ember.editor.field.{DateParts, FieldContext, FieldNode, FieldValues, TocNode}
import ember.editor.layout.*
import ember.editor.note.{NoteIndex, NoteKind, NoteNode, NoteValue}
import ember.editor.richtext.{BreakKind, BreakNode, Flow, StructuralElementNode}
import ember.editor.fxdocument.FxFormatting
import ember.editor.image.ImageNode
import ember.editor.section.{Floating, HeaderFooterNode, LineNumbering, Sections, TextBoxNode}
import javafx.application.Platform
import javafx.collections.{FXCollections, ObservableList}
import javafx.event.EventHandler
import javafx.geometry.{BoundingBox, Bounds, Insets, Point2D, VPos}
import javafx.scene.{Node, Parent}
import javafx.scene.input.{MouseButton, MouseEvent}
import javafx.scene.layout.{Background, BackgroundFill, Region, VBox}
import javafx.scene.paint.Color
import javafx.scene.text.{Text, TextFlow}

import scala.collection.mutable
import scala.jdk.CollectionConverters.*

/** How a page view looks.
  *
  * @param gap
  *   the space between two pages, and around them
  * @param desk
  *   the colour behind the pages
  * @param sheet
  *   a page's colour
  * @param edge
  *   the colour of a page's edge
  */
final case class FxPageOptions(
    gap: Double = 24,
    desk: Color = Color.web("#e5e7eb"),
    sheet: Color = Color.WHITE,
    edge: Color = Color.web("#9ca3af")
)

/** The root view of the page view (docs/WORD-LEVEL-PLAN.md, 5.7.5): the document's blocks laid out
  * in pages by `ember-layout`'s composer.
  *
  * The projection places the blocks' nodes into [[children]], a list in no scene; the column takes
  * them from there into pages. A page ([[FxPageBox]]) holds one [[FxFragmentBox]] per fragment the
  * composer placed on it: a window of the fragment's size onto the block's node. A paragraph that
  * crosses a page edge is split ([[FxTextBlock.split]]): each further fragment is a mirror of its
  * flow with the same content, and its box clips and shifts it to the fragment's lines. A list,
  * quote or table that crosses an edge is shown in parts: the first part is the container's node,
  * clipped; a later part an [[FxContainerMirror]] of it, in which the container's text blocks stand
  * as their mirror flows and a table's repeated header rows as copies above (D-WL89, D-WL90). Any
  * other block stays whole.
  *
  * It measures the blocks with JavaFX's own layout (5.7.3): a text block by its flow at the
  * column's width, its lines from `LayoutInfo.getTextLines`; a container in the scene, after its
  * CSS. Measurements are kept while the view's render count and style stay the same (a text block)
  * or until a commit touches a node inside it (anything else). After a commit it composes again
  * from the page before the first changed block ([[PageComposer.start]]), before the next layout
  * pulse.
  *
  * It is its document view's cull ([[FxCullingRoot]]: pages, not blocks) and finds the fragment
  * under a point for the position map ([[FxFragmentRoot]]). Follow a document view with [[attach]];
  * [[FxPageViews.attach]] does it for a view that shows pages.
  *
  * ==Stories on pages (docs/WORD-LEVEL-PLAN.md, 5.7.6; WL6)==
  *
  * Each note is its own story, mounted with the view's projection ([[FxDocumentView.mountStory]]);
  * its blocks are placed in the note areas the composer made, like the body's, and the first part
  * of a note shows its number in front of it. A header or footer is mounted once and shown live on
  * one page, the active one; the other pages that show it show a mirror of it, whose page fields
  * carry their own page's numbers. A double click on a header or footer makes that page's the live
  * one and puts the caret there; while the selection is not in it, a header is drawn faint and a
  * click passes through to the body. Fields and tables of contents get their pages after each
  * composition, and draw again where those changed.
  *
  * @param resolver
  *   the profile's resolver, which the rules of the blocks are read with
  */
final class FxPageColumn(
    val nodeId: NodeId,
    resolver: FormatMarkResolver,
    val options: FxPageOptions = FxPageOptions()
) extends FxContainerView,
      FxCullingRoot,
      FxFragmentRoot:

  private val detached: ObservableList[Node] = FXCollections.observableArrayList()

  def children: ObservableList[Node] = detached

  /** The node of the column: the pages one under the other. */
  val pane: FxPagesPane = new FxPagesPane(this)

  def node: Node = pane

  private var view: FxDocumentView = null
  private var dirty                = true
  private var fresh                = true
  private var current: PageLayout  = PageLayout.empty
  private var pending              = Set.empty[NodeId]
  // The input of the composer, read again where a commit touched it (WL5.6).
  private val inputs                         = new LayoutInputs
  private var unitsById: Map[NodeId, FxView] = Map.empty
  private val pageBoxes                      = mutable.ArrayBuffer.empty[FxPageBox]
  private val boxes                          = mutable.HashMap.empty[(NodeId, Int), FxFragmentBox]
  private var tops                           = Vector.empty[Double]
  private var widest                         = 0.0

  /** How often the column composed, and what the last time cost; for the tests and the bench. */
  var compositions       = 0
  var lastComposeNanos   = 0L
  var lastMeasuredBlocks = 0
  private var measuring  = 0

  /** Follows a document view: a projection may have changed a block's height, a commit names the
    * blocks to measure again.
    */
  def attach(documentView: FxDocumentView): Subscription =
    view = documentView
    fresh = true
    inputs.clear()
    invalidateLayout()
    val projected = documentView.onProjected(_ => invalidateLayout())
    val commits   = documentView.session.onCommit(stale)
    Subscription(() =>
      projected.dispose()
      commits.dispose()
      loading.values.foreach(_.foreach(_.dispose()))
      loading.clear()
      if view eq documentView then view = null
    )

  /** The blocks of the body a commit touched, by the nodes it names in them. */
  private def stale(commit: Commit): Unit =
    val changes = commit.changes
    fieldPasses = 0
    if commit.previous.selection != commit.current.selection then dimChrome()
    if changes.documentReplaced then restyled()
    else
      val ids =
        changes.created ++ changes.updated ++ changes.removed ++ changes.moved ++
          changes.childListChanged ++ changes.textSplices.keySet ++ changes.touchedAncestors ++
          commit.invalidated
      ids.foreach { id =>
        FxPageColumn.topOf(commit.current.document, id).foreach(touch)
        FxPageColumn.topOf(commit.previous.document, id).foreach(touch)
      }

  private def touch(block: NodeId): Unit =
    pending += block
    containers.remove(block)

  /** Composes everything again at the next pulse, measuring every block anew: after a change of the
    * look that no commit names.
    */
  def restyled(): Unit =
    texts.clear()
    containers.clear()
    inputs.clear()
    fresh = true
    invalidateLayout()

  /** Whether the next [[paginate]] composes. */
  def needsPagination: Boolean = dirty

  /** Asks for a new composition at the next pulse. */
  def invalidateLayout(): Unit =
    dirty = true
    pane.requestLayout()

  override def childrenPlaced(views: Vector[FxView]): Unit =
    bodyUnits = views.iterator.map(v => v.nodeId -> v).toMap
    rebuildUnits()
    invalidateLayout()

  // -----------------------------------------------------------------------------------------
  // Stories: notes, headers and footers, fields (WL6)
  // -----------------------------------------------------------------------------------------

  /** The views of notes, fields and tables of contents, which [[FxPageViews]] gives its root. */
  private[fxpage] var stories: FxStoryViews = null

  private var bodyUnits: Map[NodeId, FxView] = Map.empty
  private var noteValue: NoteValue           = null
  private val noteViews                      = mutable.LinkedHashMap.empty[NodeId, FxNoteStory]
  // The views of the headers and footers, each mounted once, and the page each is live on.
  private val storyViews = mutable.HashMap.empty[NodeId, FxView]
  private val livePage   = mutable.HashMap.empty[NodeId, Int]
  private val mirrorsOf  = mutable.HashMap.empty[(NodeId, Int), FxContainerMirror]
  // Field passes since the last commit: values that keep changing stop after a few.
  private var fieldPasses               = 0
  private var fields: PageFields | Null = null

  private def rebuildUnits(): Unit =
    unitsById = bodyUnits ++ noteViews.valuesIterator.flatMap(_.placed).map(v => v.nodeId -> v)

  /** The notes of the document, mounted, in the order of their references. */
  def notes: Vector[NodeId] = noteViews.keys.toVector

  private def syncNotes(): Unit =
    val value = view.session.state.fields.get(NoteIndex).getOrElse(NoteValue.empty)
    if !(value eq noteValue) then
      noteValue = value
      // In the order of the references: the map is made again.
      val before = noteViews.toMap
      noteViews.clear()
      (value.footnotes ++ value.endnotes).foreach { id =>
        before
          .get(id)
          .orElse(view.mountStory(id).collect { case story: FxNoteStory =>
            story.onPlaced = () =>
              rebuildUnits()
              invalidateLayout()
            story
          })
          .foreach(noteViews.update(id, _))
      }
      rebuildUnits()

  /** The view of a header's or footer's story, mounted when first asked for. */
  def storyView(story: NodeId): Option[FxView] =
    storyViews.get(story).orElse {
      if view == null then None
      else
        val mounted = view.mountStory(story)
        mounted.foreach(storyViews.update(story, _))
        mounted
    }

  /** The page a header's or footer's story is live on, once shown. */
  def livePageOf(story: NodeId): Option[Int] = livePage.get(story)

  // The story the selection is in, when it is a header or a footer.
  private def activeStory: Option[NodeId] =
    Option(view).flatMap { shown =>
      val document = shown.session.document
      shown.session.selection
        .collect { case range: RangeSelection => range }
        .map(range => Flow.storyOfPoint(document, range.focus))
        .filter(id => document.node(id).exists(_.isInstanceOf[HeaderFooterNode]))
    }

  // The headers and footers of a page: the stories the input names for it.
  private def storiesOf(input: LayoutInput, page: Page): (Option[NodeId], Option[NodeId]) =
    input.sections
      .lift(page.section)
      .fold((None, None))(section =>
        input.stories
          .storiesOf(page.section, section.titlePage, page.number, page.first, page.blank)
      )

  /** The line of a layout block a note's reference stands on, at a width: the break point of the
    * text block's line that holds it, counted in the block's break points.
    */
  private def noteLine(block: NodeId, note: NodeId, width: Double): Option[Int] =
    val document = view.session.document
    for
      parent <- document.parentOf(note)
      text   <- textBlockOf(document, parent)
      unit   <- unitsById.get(block)
      index  <- {
        unit match
          case t: FxTextBlock => points(t, width): Unit
          case other          => otherPoints(other, width): Unit
        text.indexOf(Point.childrenBefore(parent, document.childrenOf(parent).indexOf(note)))
      }
      lines = text.fragments.head.allLines
      line  = lines.indexWhere(l => index >= l.start && index < l.end) match
        case -1 => lines.length - 1
        case at => at
      if line >= 0
      found <- unit match
        case direct: FxTextBlock if direct eq text => Some(line)
        case other                                 =>
          val all = otherPoints(other, width)
          val y = marginOf(other.node).getTop + FxPageColumn.offsetIn(text.flow, other.node).getY +
            lines(line).top
          Option.when(all.nonEmpty)(all.indices.minBy(i => math.abs(all(i).top - y)))
    yield found

  // The text block a node of inline content is drawn by.
  private def textBlockOf(document: DocumentRead, id: NodeId): Option[FxTextBlock] =
    var current = Option(id)
    var found   = Option.empty[FxTextBlock]
    while found.isEmpty && current.nonEmpty do
      found = view.textBlock(current.get)
      current = if found.isEmpty then document.parentOf(current.get) else None
    found

  // The fields' pages from the layout, and the blocks whose page fields now show other values drawn
  // again; the tables of contents too. A value that keeps changing stops after a few passes.
  private def fieldPass(document: DocumentRead, input: LayoutInput): Unit =
    if stories != null then
      val pages = new PageFields(current, document)
      fields = pages
      val now = Some(FxPageColumn.now())
      stories.fields.follow { (id, read) =>
        if pages.inHeaderOrFooter(id) then
          val story = Flow.storyOf(read, id)
          pages.contextOn(livePage.get(story), stories.language, now)
        else pages.contextOf(id, stories.language, now)
      }
      if fieldPasses < 3 then
        val stale =
          stories.staleFields(document).flatMap(id => textBlockOf(document, id)).map(_.nodeId)
        val tocs = FxFlowRoot.tocsOf(document).filter(id => stories.tocChanged(id, document))
        if stale.nonEmpty || tocs.nonEmpty then
          fieldPasses += 1
          view.refresh(stale ++ tocs)
          (stale ++ tocs).flatMap(FxPageColumn.topOf(document, _)).foreach(touch)
          invalidateLayout()

  /** The pages as last composed. */
  def layout: PageLayout = current

  def pageCount: Int = pageBoxes.length

  /** The page a node's first part is on, from 0, once it is laid out. */
  def pageOfNode(nodeId: NodeId): Option[Int] =
    Option(view).flatMap(shown => FxPageColumn.topOf(shown.session.document, nodeId)).flatMap {
      top =>
        val at = current.pages.indexWhere(_.fragments.exists(_.block == top))
        Option.when(at >= 0)(at)
    }

  private var layouts    = Vector.empty[(Long, () => Unit)]
  private var nextLayout = 0L

  /** Calls `listener` after the pages were composed and placed again. */
  def onLayout(listener: () => Unit): Subscription =
    nextLayout += 1
    val handle = nextLayout
    layouts = layouts :+ (handle, listener)
    Subscription(() => layouts = layouts.filterNot(_._1 == handle))

  def page(index: Int): FxPageBox = pageBoxes(index)

  /** The box that shows a block's part, while it is shown. */
  def boxOf(block: NodeId, part: Int): Option[FxFragmentBox] = boxes.get((block, part))

  /** The top of a page in the column's coordinates. */
  def pageTop(index: Int): Double = tops.lift(index).getOrElse(options.gap)

  /** The width of the widest page. */
  def widestPage: Double = widest

  /** The height of all pages with the gaps between and around them. */
  def height: Double =
    if pageBoxes.isEmpty then 2 * options.gap
    else tops.last + current.pages.last.geometry.height + options.gap

  /** The page at a height of the column, the nearest if none is there. */
  def pageIndexAt(y: Double): Int =
    if tops.isEmpty then 0
    else
      val at = java.util.Arrays.binarySearch(tops.toArray, y - options.gap / 2)
      math.max(0, math.min(tops.length - 1, if at >= 0 then at else -at - 2))

  // -----------------------------------------------------------------------------------------
  // Measuring (5.7.3)
  // -----------------------------------------------------------------------------------------

  private final case class TextMeasure(
      view: FxTextBlock,
      renders: Int,
      style: FxBlockStyle,
      width: Double,
      extent: BlockExtent,
      var points: IndexedSeq[BreakPoint] | Null
  )

  private final case class OtherMeasure(
      view: FxView,
      width: Double,
      extent: BlockExtent,
      var points: IndexedSeq[BreakPoint] | Null = null
  )

  private val texts      = mutable.HashMap.empty[NodeId, TextMeasure]
  private val containers = mutable.HashMap.empty[NodeId, OtherMeasure]
  private var unsettled  = Set.empty[NodeId]

  // F-WL11-2. A picture of a line that loads after its block was measured changes the block's size and
  // no commit says so: the block is measured again when it is there.
  private val loading = mutable.HashMap.empty[NodeId, Vector[Subscription]]

  private def watchLoading(block: NodeId, node: Node): Unit =
    loading.remove(block).foreach(_.foreach(_.dispose()))
    val waiting = FxLoading.waitingIn(node)
    if waiting.nonEmpty then
      loading.update(
        block,
        waiting.map(_.onLoaded { () =>
          loading.remove(block).foreach(_.foreach(_.dispose()))
          texts.remove(block)
          touch(block)
          invalidateLayout()
        })
      )

  private def marginOf(node: Node): Insets = Option(VBox.getMargin(node)).getOrElse(Insets.EMPTY)

  private def inner(node: Node, width: Double): Double =
    val margin = marginOf(node)
    math.max(0.0, width - margin.getLeft - margin.getRight)

  /** Lays a block's node out at a width, as its box will: its flow's lines are those of its last
    * layout.
    */
  private def layOut(node: Node, width: Double): Double =
    val height = node.prefHeight(width)
    if node.getLayoutBounds.getWidth != width || node.getLayoutBounds.getHeight != height then
      node.resize(width, height)
    node match
      case parent: Parent => parent.layout()
      case _              => ()
    height

  private def known(block: FxTextBlock, width: Double): Option[TextMeasure] =
    texts
      .get(block.nodeId)
      .filter(m =>
        (m.view eq block) && m.renders == block.renderCount && m.style == block.style && m.width == width
      )

  private def measureText(block: FxTextBlock, width: Double): TextMeasure =
    known(block, width).getOrElse {
      measuring += 1
      val margin = marginOf(block.node)
      val height = layOut(block.node, inner(block.node, width))
      val value  = TextMeasure(
        block,
        block.renderCount,
        block.style,
        width,
        BlockExtent(margin.getTop + height + margin.getBottom, margin.getTop, margin.getBottom),
        null
      )
      texts.update(block.nodeId, value)
      watchLoading(block.nodeId, block.node)
      value
    }

  private def points(block: FxTextBlock, width: Double): IndexedSeq[BreakPoint] =
    val measured = measureText(block, width)
    if measured.points == null then
      // The lines of the last layout at this width: lay it out again if another width came since.
      val node = block.node
      if node.getLayoutBounds.getWidth != inner(node, width) then layOut(node, inner(node, width))
      val first  = block.fragments.head
      val dy     = marginOf(node).getTop + first.flowOffset.getY
      val lines  = first.allLines
      val forced = forcedLines(block, lines)
      measured.points =
        lines.indices.map(i => BreakPoint(dy + lines(i).top, dy + lines(i).bottom, forced.get(i)))
    measured.points.nn

  /** The lines a page or column break ends. */
  private def forcedLines(block: FxTextBlock, lines: Vector[FxLine]): Map[Int, ForcedBreak] =
    val document = view.session.document
    document
      .subtreeOf(block.nodeId)
      .flatMap(id => document.node(id))
      .collect {
        case BreakNode(id, BreakKind.Page, _)   => id -> ForcedBreak.Page
        case BreakNode(id, BreakKind.Column, _) => id -> ForcedBreak.Column
      }
      .flatMap { (id, kind) =>
        for
          parent <- document.parentOf(id)
          at = document.childrenOf(parent).indexOf(id)
          index <- block.indexOf(Point.childrenBefore(parent, at))
          line = lines.indexWhere(line => index >= line.start && index < line.end)
          if line >= 0
        yield line -> kind
      }
      .toMap

  private def measureOther(unit: FxView, width: Double): OtherMeasure =
    containers.get(unit.nodeId) match
      case Some(known) if (known.view eq unit) && known.width == width => known
      case _                                                           =>
        measuring += 1
        // In the scene, after its CSS: a container measured outside it comes out otherwise
        // (F-WL3-6). One measured too early is measured again at the next pulse.
        val node   = unit.node
        val margin = marginOf(node)
        val ready  = node.getScene != null
        if ready then node.applyCss()
        val at = inner(node, width)
        layOut(node, at)
        val height = node.prefHeight(at)
        val value  = OtherMeasure(
          unit,
          width,
          BlockExtent(margin.getTop + height + margin.getBottom, margin.getTop, margin.getBottom)
        )
        if ready then containers.update(unit.nodeId, value) else unsettled += unit.nodeId
        watchLoading(unit.nodeId, node)
        value

  /** Where a page may break a block that is no text block: between the lines of a list's or a
    * quote's text blocks, between a table's rows (its leading header rows marked); a picture or a
    * rule not at all.
    */
  private def otherPoints(unit: FxView, width: Double): IndexedSeq[BreakPoint] =
    val measured = measureOther(unit, width)
    if measured.points == null then
      val node = unit.node
      if node.getLayoutBounds.getWidth != inner(node, width) then layOut(node, inner(node, width))
      val whole = IndexedSeq(
        BreakPoint(measured.extent.spaceBefore, measured.extent.height - measured.extent.spaceAfter)
      )
      measured.points = unit match
        case container: FxContainerView =>
          val found = pointsIn(container, marginOf(node).getTop)
          if found.isEmpty then whole else found
        case _ => whole
    measured.points.nn

  private def pointsIn(unit: FxContainerView, top: Double): IndexedSeq[BreakPoint] =
    val document               = view.session.document
    val root                   = unit.node
    val out                    = mutable.ArrayBuffer.empty[BreakPoint]
    def at(node: Node): Double = top + FxPageColumn.offsetIn(node, root).getY
    def whole(node: Node, header: Boolean = false): Unit =
      if node.isVisible then
        val y = at(node) + node.getLayoutBounds.getMinY
        out += BreakPoint(y, y + node.getLayoutBounds.getHeight, header = header)
    def rows(table: FxContainerView, repeat: Boolean): Unit =
      var leading = repeat
      table.placed.foreach { row =>
        leading = leading && FxPageColumn.repeats(document, row.nodeId)
        row match
          // A row that breaks across pages gives the lines of its cells as bands (WL9).
          case cells: FxContainerView
              if !leading && row.node.isVisible &&
                document.node(row.nodeId).exists(RowBands.splits) =>
            val before = out.length
            cells.placed.foreach(walk)
            val lines = out.slice(before, out.length).toVector
            out.dropRightInPlace(lines.length)
            if lines.isEmpty then whole(row.node)
            else
              val y = at(row.node) + row.node.getLayoutBounds.getMinY
              out ++= RowBands
                .of(lines.map(_ -> ()), y, y + row.node.getLayoutBounds.getHeight)
                .map(_._1)
          case _ => whole(row.node, leading)
      }
    def walk(child: FxView): Unit = child match
      case block: FxTextBlock =>
        val lines = block.fragments.head.allLines
        if lines.isEmpty then whole(block.node)
        else
          val dy     = at(block.flow)
          val forced = forcedLines(block, lines)
          lines.indices.foreach { i =>
            out += BreakPoint(dy + lines(i).top, dy + lines(i).bottom, forced.get(i))
          }
      case table: FxContainerView if FxPageColumn.structural(document, table.nodeId) =>
        rows(table, repeat = false)
      case container: FxContainerView => container.placed.foreach(walk)
      case leaf                       => whole(leaf.node)
    if FxPageColumn.structural(document, unit.nodeId) then rows(unit, repeat = true)
    else unit.placed.foreach(walk)
    out.sortBy(_.top).toIndexedSeq

  private val measurer: BlockMeasurer = new BlockMeasurer with StoryMeasurer with FloatMeasurer:

    def floatBands(block: NodeId, geometry: PageGeometry): Vector[FloatBand] =
      floatAnchors.get(block).fold(Vector.empty)(Floats.bands(_, geometry))

    def storyHeight(story: NodeId, width: Double): Double =
      storyView(story).fold(0.0)(shown => layOut(shown.node, width))

    def noteLine(block: NodeId, note: NodeId, width: Double): Option[Int] =
      FxPageColumn.this.noteLine(block, note, width)

    def extent(block: NodeId, width: Double): BlockExtent = unitsById.get(block) match
      case Some(text: FxTextBlock) => measureText(text, width).extent
      case Some(other)             => measureOther(other, width).extent
      case None                    => BlockExtent(0)

    def breakPoints(block: NodeId, width: Double): IndexedSeq[BreakPoint] =
      unitsById.get(block) match
        case Some(text: FxTextBlock) => points(text, width)
        case Some(other)             => otherPoints(other, width)
        case None                    => IndexedSeq.empty

  /** Whether a block's measurement may have changed since the last composition. */
  private def changed(block: NodeId): Boolean = unitsById.get(block) match
    case Some(text: FxTextBlock) =>
      texts
        .get(block)
        .forall(m => !(m.view eq text) || m.renders != text.renderCount || m.style != text.style)
    case Some(other) => containers.get(block).forall(m => !(m.view eq other))
    case None        => true

  // -----------------------------------------------------------------------------------------
  // Composing
  // -----------------------------------------------------------------------------------------

  /** Composes the pages if something changed since the last time, and puts every block's parts into
    * their pages.
    */
  def paginate(): Unit =
    if dirty && view != null then
      dirty = false
      val started = System.nanoTime()
      measuring = 0
      val document = view.session.document
      syncNotes()
      val input   = inputs.of(document, resolver.contextOf(document), pending)
      val present = unitsById.keySet
      texts.filterInPlace((id, _) => present(id))
      containers.filterInPlace((id, _) => present(id))
      val touched = pending ++ unsettled ++ input.order.filter(changed)
      anchorFloats(document, input.order, touched, fresh)
      pending = Set.empty
      unsettled = Set.empty
      val composition =
        PageComposer.start(input, measurer, Option.when(!fresh)(current), touched)
      composition.advance(Int.MaxValue)
      fresh = false
      current = composition.layout
      lastInput = input
      fieldPass(document, input)
      place(current)
      compositions += 1
      lastMeasuredBlocks = measuring
      lastComposeNanos = System.nanoTime() - started
      layouts.foreach { (_, listener) =>
        try listener()
        catch case _: Throwable => ()
      }
      // Blocks measured outside the scene: measured again once their boxes put them into it.
      if unsettled.nonEmpty then
        dirty = true
        Platform.runLater(() => pane.requestLayout())

  // The input of the last composition: which stories each page shows.
  private var lastInput: LayoutInput = LayoutInput(Vector.empty)

  private def place(composed: PageLayout): Unit =
    // The parts of each block, in order: a text block splits at its later parts' first lines; a
    // list or table shows itself in its first part and a mirror in each later one.
    val partsOf = mutable.HashMap.empty[NodeId, Vector[Fragment]]
    composed.pages.foreach(_.fragments.foreach { fragment =>
      partsOf.update(fragment.block, partsOf.getOrElse(fragment.block, Vector.empty) :+ fragment)
    })
    val divided = mutable.HashSet.empty[FxTextBlock]
    placed.foreach {
      case block: FxTextBlock =>
        block.split(partsOf.get(block.nodeId).fold(Vector.empty)(_.drop(1).map(_.from))): Unit
      case container: FxContainerView =>
        partsOf.get(container.nodeId).filter(_.length > 1).foreach(divide(container, _, divided))
      case _ => ()
    }
    innerSplit.filterNot(divided).foreach(_.split(Vector.empty))
    innerSplit = divided.toSet

    while pageBoxes.length < composed.pages.length do
      val box = new FxPageBox(options)
      pageBoxes += box
      pane.add(box)
    while pageBoxes.length > composed.pages.length do
      val box = pageBoxes.remove(pageBoxes.length - 1)
      box.show(Vector.empty)
      pane.remove(box)

    var y = options.gap
    tops = composed.pages.map { page =>
      val top = math.round(y).toDouble
      y += page.geometry.height + options.gap
      top
    }
    widest = composed.pages.map(_.geometry.width).maxOption.getOrElse(0.0)

    val used = mutable.HashSet.empty[(NodeId, Int)]
    composed.pages.zipWithIndex.foreach { (page, index) =>
      val geometry = page.geometry
      val wanted   = page.regions.flatMap(region =>
        region.columns.flatMap(column =>
          column.fragments.flatMap { fragment =>
            unitsById.get(fragment.block).map { unit =>
              val key = (fragment.block, fragment.part)
              used += key
              val box = boxes.getOrElseUpdate(
                key,
                new FxFragmentBox(fragment.block, fragment.part, options.sheet)
              )
              val margin               = marginOf(unit.node)
              val mirror               = if fragment.part > 0 then mirrors.get(key) else None
              val (node, text, offset) = unit match
                case block: FxTextBlock =>
                  val part = block.fragments(math.min(fragment.part, block.fragments.length - 1))
                  (part.node, Some(part), part.nodeOffset.getY)
                case other => (mirror.fold(other.node)(_.body), None, 0.0)
              box.show(node, text, fragment)
              box.showMarker(markerOf(fragment))
              box.showHeader(
                mirror.flatMap(_.head),
                fragment.header,
                mirror.fold(0.0)(m => -m.headerTop)
              )
              box.place(
                geometry.start + column.box.x,
                geometry.top + fragment.top,
                column.box.width,
                fragment.height,
                margin,
                margin.getTop - fragment.offset + offset + fragment.header,
                geometry
              )
              box
            }
          }
        )
      )
      pageBoxes(index).show(page, wanted)
    }
    placeChrome(composed)
    placeFloats(composed)
    boxes.filterInPlace { (key, box) =>
      val keep = used(key)
      if !keep then box.release()
      keep
    }
    mirrors.filterInPlace { (key, mirror) =>
      val keep = used(key) && unitsById.get(key._1).exists(_ eq mirror.container)
      if !keep then mirror.dispose()
      keep
    }
    cullUnknown = true
    pane.requestLayout()

  // -----------------------------------------------------------------------------------------
  // Floating pictures (WL9)
  // -----------------------------------------------------------------------------------------

  // The floating pictures of each block that has any: read from the document for every block at a
  // fresh composition, else for the blocks a commit touched.
  private val floatAnchors = mutable.HashMap.empty[NodeId, Vector[FloatingObject]]

  private def anchorFloats(
      document: DocumentRead,
      order: Vector[NodeId],
      touched: Set[NodeId],
      all: Boolean
  ): Unit =
    def anchor(block: NodeId): Unit =
      val found = Floats.in(document, block)
      if found.isEmpty then floatAnchors.remove(block): Unit
      else floatAnchors.update(block, found)
    if all then
      floatAnchors.clear()
      order.foreach(anchor)
    else
      touched.foreach(anchor)
      if floatAnchors.nonEmpty then
        floatAnchors.filterInPlace((block, _) => document.contains(block))

  // The floating text boxes on the pages: each one's page and its box there (WL9).
  private var boxesShown = Vector.empty[(NodeId, Int, FloatBox)]

  /** The floating text boxes shown, each with its page and where it stands there (WL9). */
  def textBoxes: Vector[(NodeId, Int, FloatBox)] = boxesShown

  // The floating pictures on the pages, the same way.
  private var picturesShown = Vector.empty[(NodeId, Int, FloatBox)]

  override def floatingAt(x: Double, y: Double): Option[NodeId] =
    if view == null || picturesShown.isEmpty then None
    else
      picturesShown.reverseIterator.collectFirst {
        case (id, page, box) if !box.behind && onContent(page, box).contains(x, y) => id
      }

  override def floatingBoundsOf(id: NodeId): Option[Bounds] =
    picturesShown.collectFirst { case (`id`, page, box) => onContent(page, box) }

  private def onContent(page: Int, box: FloatBox): Bounds =
    val at = pageBoxes(page)
    new BoundingBox(at.getLayoutX + box.x, at.getLayoutY + box.y, box.width, box.height)

  // Each page shows the pictures anchored on it where the composer placed them: the stand-ins in the
  // anchors' lines hold them. A text box's story stands there, mounted as a header's is (WL9).
  private def placeFloats(composed: PageLayout): Unit =
    val pictures =
      floatAnchors.keysIterator
        .flatMap(unitsById.get)
        .flatMap(unit => FxPageColumn.floatingIn(unit.node))
        .map(picture => picture.image -> picture)
        .toMap
    val boxes =
      if floatAnchors.isEmpty then composed.pages.map(_ => Vector.empty[FloatBox])
      else Floats.boxes(composed, block => floatAnchors.getOrElse(block, Vector.empty))
    val document                     = view.session.document
    def textBox(id: NodeId): Boolean = document.node(id).exists(_.isInstanceOf[TextBoxNode])
    boxesShown = boxes.zipWithIndex.flatMap((onPage, index) =>
      onPage.filter(box => textBox(box.node)).map(box => (box.node, index, box))
    )
    picturesShown = boxes.zipWithIndex.flatMap((onPage, index) =>
      onPage.filter(box => pictures.contains(box.node)).map(box => (box.node, index, box))
    )
    boxes.zipWithIndex.foreach { (onPage, index) =>
      val shown = onPage.flatMap(box =>
        pictures
          .get(box.node)
          .map(box -> _.picture)
          .orElse(
            Option.when(textBox(box.node))(view.mountStory(box.node)).flatten.map(box -> _.node)
          )
      )
      val behind = shown.collect { case (box, node) if box.behind => node }.toSet
      pageBoxes(index).showPictures(
        shown.map((box, node) => (node, box.x, box.y, box.width, box.height)),
        behind
      )
    }

  // A note's number in front of the first part of its first block.
  private val markers = mutable.HashMap.empty[NodeId, Text]

  private def markerOf(fragment: Fragment): Option[Node] =
    if fragment.part != 0 || view == null then None
    else
      val document = view.session.document
      document
        .parentOf(fragment.block)
        .flatMap(document.node)
        .collect {
          case note: NoteNode if document.childrenOf(note.id).headOption.contains(fragment.block) =>
            note
        }
        .map { note =>
          val label  = ember.editor.note.NoteLabels.shared.labelOf(document, note.id)
          val marker = markers.getOrElseUpdate(note.id, new Text())
          if marker.getText != label then marker.setText(label)
          FxTextStyle(scale = 0.65, color = FxTextColor.Text).applyTo(marker, view.theme)
          marker.setTextOrigin(VPos.TOP)
          marker
        }

  // The chrome of each page: its header and footer, live on one page and mirrored on the others,
  // and a short line above the notes of each column and above the endnotes.
  private def placeChrome(composed: PageLayout): Unit =
    val document = view.session.document
    val sections = Sections.of(document)
    val input    = lastInput
    val shownBy  = mutable.HashMap.empty[NodeId, Vector[Int]]
    val wanted   = composed.pages.map(page => storiesOf(input, page))
    wanted.zipWithIndex.foreach { case ((header, footer), index) =>
      (header.toSeq ++ footer.toSeq).foreach(id =>
        shownBy(id) = shownBy.getOrElse(id, Vector.empty) :+ index
      )
    }
    // A story stays live where it was, if that page still shows it; else on the first that does.
    livePage.filterInPlace((story, _) => shownBy.contains(story))
    shownBy.foreach((story, pages) =>
      if !livePage.get(story).exists(pages.contains) then livePage(story) = pages.head
    )
    val usedMirrors = mutable.HashSet.empty[(NodeId, Int)]
    val usedLines   = mutable.HashSet.empty[Region]
    // Line numbers (WL9): the labels of each page, in the font of the document's defaults.
    val numbers =
      if !LineNumbering.any(document) then Vector.empty
      else
        val context = resolver.contextOf(document)
        val style   =
          FxFormatting.text(
            ResolvedRunFormat(context.sheet.defaults.marks, Vector.empty),
            FxTextStyle()
          )
        LineNumbers
          .of(composed, input, measurer, document, context)
          .map(_.map(label => (label, style)))
    val usedNumbers                = mutable.HashSet.empty[Text]
    def used(line: Region): Region =
      usedLines += line
      line
    val firstEndnote = noteValue match
      case null  => None
      case value =>
        value.endnotes.headOption.flatMap(id => document.childrenOf(id).headOption)
    composed.pages.zipWithIndex.foreach { (page, index) =>
      val geometry         = page.geometry
      val (header, footer) = wanted(index)
      def area(story: NodeId, top: Boolean): Option[(Node, Double, Double, Double, Double)] =
        storyView(story).map { live =>
          val width  = geometry.bodyWidth
          val height = layOut(live.node, width)
          val y      = if top then geometry.header else geometry.height - geometry.footer - height
          val node: Node =
            if livePage.get(story).contains(index) then live.node
            else
              usedMirrors += ((story, index))
              val mirror = mirrorsOf.getOrElseUpdate(
                (story, index), {
                  val made = storyMirror(live)
                  made.onSynced = () => pageNumbersIn(made, index)
                  made
                }
              )
              mirror.window(Double.NegativeInfinity, Double.PositiveInfinity)
              mirror
          (node, geometry.start, y, width, height)
        }
      val lines = page.regions.flatMap { region =>
        region.columns.flatMap { column =>
          val notes = column.fragments.filter(f => lastInput.stories.isNoteBlock(f.block))
          val above = notes.headOption.map(_.top - NoteArea.Gap / 2) ++
            column.fragments
              .find(f => f.part == 0 && firstEndnote.contains(f.block))
              .map(_.top - NoteArea.Gap / 2)
          above.map(y =>
            (
              used(separator(index, region.top + y, column.box.x)),
              geometry.start + column.box.x,
              geometry.top + y,
              math.min(144.0, column.box.width / 3),
              1.0
            )
          )
        }
      }
      // A line in the middle of each gap between columns where the section wants one, as long as
      // the region.
      val columnLines = page.regions.flatMap { region =>
        if !sections.lift(region.section).exists(_.setup.columns.separator) then Vector.empty
        else
          region.columns.sliding(2).collect { case Vector(before, after) =>
            val x =
              before.box.x + before.box.width + (after.box.x - before.box.x - before.box.width) / 2
            (
              used(columnLine(index, region.top, x)),
              geometry.start + x,
              geometry.top + region.top,
              1.0,
              region.height
            )
          }
      }
      // Each number ends where the label says, in the middle of its line's box.
      val labels = numbers.lift(index).getOrElse(Vector.empty).map { (label, style) =>
        val text   = lineNumber(index, label, style)
        val bounds = text.getLayoutBounds
        usedNumbers += text
        (
          text: Node,
          geometry.start + label.end - bounds.getWidth,
          geometry.top + label.top + (label.bottom - label.top - bounds.getHeight) / 2,
          bounds.getWidth,
          bounds.getHeight
        )
      }
      pageBoxes(index).showChrome(
        header.flatMap(area(_, top = true)).toVector ++ footer
          .flatMap(area(_, top = false))
          .toVector ++ lines ++ columnLines ++ labels
      )
    }
    mirrorsOf.filterInPlace { (key, mirror) =>
      val keep =
        usedMirrors(key) && storyViews.get(key._1).exists(live => mirror.source eq live.node)
      if !keep then mirror.dispose()
      keep
    }
    // Lines of places no page has any more go.
    separators.filterInPlace((_, line) => usedLines(line))
    columnLines.filterInPlace((_, line) => usedLines(line))
    lineNumbers.filterInPlace((_, text) => usedNumbers(text))
    pageNumbersInMirrors()
    dimChrome()

  private val separators  = mutable.HashMap.empty[(Int, Double, Double), Region]
  private val lineNumbers = mutable.HashMap.empty[(Int, LineLabel, FxTextStyle), Text]

  // A line's number (WL9): never edited, never a node of the document.
  private def lineNumber(page: Int, label: LineLabel, style: FxTextStyle): Text =
    lineNumbers.getOrElseUpdate(
      (page, label, style), {
        val text = new Text(label.number.toString)
        style.applyTo(text, view.theme)
        text.setTextOrigin(VPos.TOP)
        text.setMouseTransparent(true)
        text.getStyleClass.add("ember-fx-line-number")
        text
      }
    )
  private val columnLines = mutable.HashMap.empty[(Int, Double, Double), Region]

  // The line between two columns (`SectionColumns.separator`, WL6): black, as Word draws it.
  private def columnLine(page: Int, y: Double, x: Double): Region =
    columnLines.getOrElseUpdate(
      (page, y, x), {
        val line = new Region()
        line.setBackground(new Background(new BackgroundFill(Color.BLACK, null, null)))
        line.getStyleClass.add("ember-fx-column-line")
        line
      }
    )

  private def separator(page: Int, y: Double, x: Double): Region =
    separators.getOrElseUpdate(
      (page, y, x), {
        val line = new Region()
        line.setBackground(new Background(new BackgroundFill(Color.web("#6b7280"), null, null)))
        line.getStyleClass.add("ember-fx-note-separator")
        line
      }
    )

  // A mirror of a live header or footer: its text blocks as copies of their flows, the rest copied.
  private def storyMirror(live: FxView): FxContainerMirror =
    val blocks = live match
      case container: FxContainerView => FxPageColumn.textBlocksIn(container)
      case block: FxTextBlock         => Vector(block)
      case _                          => Vector.empty
    val copies = mutable.HashMap.empty[Node, Node]
    new FxContainerMirror(
      live.node.asInstanceOf[Parent],
      node =>
        blocks.find(_.node eq node) match
          case Some(block) =>
            val copy = copies.getOrElseUpdate(node, block.copy())
            FxStandIn.Mirror(
              copy,
              block.copyOffset,
              if copy.isInstanceOf[TextFlow] then block.flow else block.node
            )
          case None => FxStandIn.Copy
    )

  // Each mirror's page fields show the numbers of its own page: after each composition, and after
  // each layout of the mirror, which may have copied the live labels again.
  private def pageNumbersInMirrors(): Unit =
    mirrorsOf.foreach { case ((_, index), mirror) => pageNumbersIn(mirror, index) }

  private def pageNumbersIn(mirror: FxContainerMirror, index: Int): Unit =
    val pages = fields
    if pages != null && stories != null && view != null then
      val document = view.session.document
      val context  = pages.contextOn(Some(index), stories.language, Some(FxPageColumn.now()))
      FxPageColumn.atomLabelsIn(mirror).filter(_.perPage).foreach { label =>
        document.node(label.atom).collect { case field: FieldNode => field }.foreach { field =>
          label.showValue(FieldValues.valueOf(document, field, context))
        }
      }

  // Headers and footers are faint while the selection is not in them.
  private def dimChrome(): Unit =
    if view != null then
      val active = activeStory
      storyViews.foreach((story, live) =>
        live.node.setOpacity(if active.contains(story) then 1.0 else 0.5)
      )
      mirrorsOf.foreach { case ((story, _), mirror) =>
        mirror.setOpacity(if active.contains(story) then 1.0 else 0.5)
      }

  /** The header or footer whose area holds a point of the column, with its page. */
  def storyAt(x: Double, y: Double): Option[(NodeId, Int)] =
    if pageBoxes.isEmpty then None
    else
      val index            = pageIndexAt(y)
      val page             = pageBoxes(index)
      val px               = x - page.getLayoutX
      val py               = y - page.getLayoutY
      val (header, footer) = storiesOf(lastInput, current.pages(index))
      (header.toSeq ++ footer.toSeq)
        .find { story =>
          page.chromeNodes.exists { node =>
            (livePage.get(story).contains(index) && storyViews.get(story).exists(_.node eq node)) ||
            mirrorsOf.get((story, index)).exists(_ eq node)
          } && {
            val node = page.chromeNodes.find(node =>
              storyViews
                .get(story)
                .exists(_.node eq node) || mirrorsOf.get((story, index)).exists(_ eq node)
            )
            node.exists(n => n.getBoundsInParent.contains(px, py))
          }
        }
        .map(_ -> index)

  /** Makes a page's header or footer the live one and lays the pages out at once, so that a point
    * on it finds its text.
    */
  def activate(story: NodeId, page: Int): Unit =
    if !livePage.get(story).contains(page) then
      livePage(story) = page
      place(current)
      pane.layout()

  // A press on a header or footer: a double click makes it live and puts the caret at the point; a
  // press on a page's copy of the story the selection is in moves the live one there first. A press
  // beside the live one is the body's, as in the browser's page view: the caret goes there before
  // the press is read, and that is the pointer's way out of a header (docs/RIBBON-PLAN.md, 6.2).
  private val pressed: EventHandler[MouseEvent] = event =>
    if view != null && event.getButton == MouseButton.PRIMARY then
      val content = view.content.sceneToLocal(event.getSceneX, event.getSceneY)
      val inPane  = pane.sceneToLocal(event.getSceneX, event.getSceneY)
      val onStory = storyAt(inPane.getX, inPane.getY)
      if onStory.isEmpty && activeStory.isDefined &&
        inTextBox(content.getX, content.getY).isEmpty
      then
        inBody(content.getX, content.getY).foreach { fragment =>
          val origin     = view.positions.origin(fragment)
          val (point, _) = fragment.hit(content.getX - origin.getX, content.getY - origin.getY)
          view.positions.pointAt(FxLocation(fragment.block.nodeId, point)).foreach { at =>
            view.session.update(_.select(RangeSelection(at, at)): Unit)
          }
        }
      onStory.foreach { (story, index) =>
        val active = activeStory.contains(story)
        if active || event.getClickCount >= 2 then
          activate(story, index)
          if !active then
            storyFragment(story, content.getX, content.getY).foreach { fragment =>
              val origin     = view.positions.origin(fragment)
              val (point, _) = fragment.hit(content.getX - origin.getX, content.getY - origin.getY)
              view.positions.pointAt(FxLocation(fragment.block.nodeId, point)).foreach { at =>
                view.session.update(_.select(RangeSelection(at, at)): Unit)
              }
            }
            view.content.requestFocus()
            event.consume()
      }
  pane.addEventFilter(MouseEvent.MOUSE_PRESSED, pressed)

  // -----------------------------------------------------------------------------------------
  // Lists and tables across pages (5.7.5, F-WL3-5)
  // -----------------------------------------------------------------------------------------

  /** The mirror that shows a later part of a list or table, with what stands in it. */
  private final class PartMirror(val container: FxContainerView):

    var stands: collection.Map[Node, FxStandIn] = Map.empty
    var blocks: collection.Set[Node]            = Set.empty

    /** The fragment of each text block that this part shows. */
    var fragments: collection.Map[NodeId, Int] = Map.empty

    val body: FxContainerMirror = new FxContainerMirror(
      container.node.asInstanceOf[Parent],
      node => stands.getOrElse(node, if blocks(node) then FxStandIn.Omit else FxStandIn.Copy)
    )

    /** The header rows repeated above the part, and where they begin in the container. */
    var head: Option[FxContainerMirror] = None
    var headerTop                       = 0.0
    private var headBlocks              = Map.empty[Node, FxTextBlock]
    private val copies                  = mutable.HashMap.empty[Node, Node]

    def header(top: Double, height: Double, of: Map[Node, FxTextBlock]): Unit =
      val before = headBlocks
      copies.filterInPlace { (node, copy) =>
        val keep = of.get(node).exists(block => before.get(node).exists(_ eq block))
        if !keep then before.get(node).foreach(_.dropCopy(copy))
        keep
      }
      headerTop = top
      headBlocks = of
      if height <= 0 then
        head.foreach(_.dispose())
        head = None
      else
        val mirror = head.getOrElse {
          val made = new FxContainerMirror(container.node.asInstanceOf[Parent], standInHead)
          head = Some(made)
          made
        }
        mirror.window(top, top + height)

    private def standInHead(node: Node): FxStandIn = headBlocks.get(node) match
      case Some(block) =>
        val copy = copies.getOrElseUpdate(node, block.copy())
        FxStandIn.Mirror(
          copy,
          block.copyOffset,
          if copy.isInstanceOf[TextFlow] then block.flow else block.node
        )
      case None => if blocks(node) then FxStandIn.Omit else FxStandIn.Copy

    def dispose(): Unit =
      body.dispose()
      head.foreach(_.dispose())
      copies.foreach((node, copy) => headBlocks.get(node).foreach(_.dropCopy(copy)))
      copies.clear()

  private val mirrors    = mutable.HashMap.empty[(NodeId, Int), PartMirror]
  private var innerSplit = Set.empty[FxTextBlock]

  /** Shows a list or table in parts: its text blocks split where a part begins, a mirror for each
    * later part with the blocks' mirror flows in it, and a table's header rows repeated.
    */
  private def divide(
      container: FxContainerView,
      parts: Vector[Fragment],
      divided: mutable.HashSet[FxTextBlock]
  ): Unit =
    val root = container.node
    val top  = marginOf(root).getTop
    // Where each part begins in the container: a later part at the top of its first line or row.
    val starts = parts.map(p => if p.part == 0 then Double.NegativeInfinity else p.offset - top)
    val ends   = starts.drop(1) :+ Double.PositiveInfinity
    val stands = Vector.fill(parts.length)(mutable.HashMap.empty[Node, FxStandIn])
    val shows  = Vector.fill(parts.length)(mutable.HashMap.empty[NodeId, Int])
    val blocks = FxPageColumn.textBlocksIn(container)
    def partAt(y: Double): Int = math.max(0, starts.lastIndexWhere(_ <= y + 0.01))
    blocks.foreach { block =>
      val lines = block.fragments.head.allLines
      val dy    = FxPageColumn.offsetIn(block.flow, root).getY
      val parts =
        if lines.isEmpty then Vector(partAt(FxPageColumn.offsetIn(block.node, root).getY))
        else lines.map(line => partAt(dy + line.top))
      val in = parts.distinct
      if in == Vector(0) then block.split(Vector.empty): Unit
      else
        val firsts    = in.map(parts.indexOf)
        val skip      = if in.head == 0 then 0 else 1
        val fragments = block.split(if in.head == 0 then firsts.tail else 0 +: firsts.tail)
        divided += block
        in.zipWithIndex.foreach { (k, i) =>
          if k > 0 then
            val fragment = fragments(i + skip)
            stands(k)(block.node) = FxStandIn.Mirror(
              fragment.node,
              fragment.nodeOffset,
              if fragment.node.isInstanceOf[TextFlow] then block.flow else block.node
            )
            shows(k)(block.nodeId) = i + skip
        }
    }
    val blockNodes = blocks.map(_.node).toSet
    val points     = containers.get(container.nodeId).flatMap(m => Option(m.points)).map(_.nn)
    parts.indices.foreach { k =>
      val part = parts(k)
      if part.part > 0 then
        val key    = (container.nodeId, part.part)
        val mirror = mirrors.get(key) match
          case Some(known) if known.container eq container => known
          case other                                       =>
            other.foreach(_.dispose())
            val made = new PartMirror(container)
            mirrors.update(key, made)
            made
        mirror.stands = stands(k)
        mirror.blocks = blockNodes
        mirror.fragments = shows(k)
        mirror.body.window(starts(k), ends(k))
        mirror.body.requestLayout()
        val headerTop = points.flatMap(_.headOption).fold(0.0)(_.top - top)
        mirror.header(
          headerTop,
          part.header,
          if part.header <= 0 then Map.empty
          else
            blocks
              .filter(block =>
                FxPageColumn.offsetIn(block.node, root).getY < headerTop + part.header - 0.01
              )
              .map(block => block.node -> block)
              .toMap
        )
    }

  // -----------------------------------------------------------------------------------------
  // The cull: pages, not blocks (XT-WL5)
  // -----------------------------------------------------------------------------------------

  private var cullUnknown = true
  private val shownPages  = mutable.HashSet.empty[Int]

  val viewportCull: FxViewportCull = new FxViewportCull:

    def cull(band: FxBand): Unit =
      if pageBoxes.nonEmpty then
        val screen = math.max(band.height, 1.0)
        val from   = pageIndexAt(band.top - screen)
        val to     = pageIndexAt(band.bottom + screen)
        if cullUnknown then
          cullUnknown = false
          shownPages.clear()
          pageBoxes.indices.foreach { index =>
            val visible = index >= from && index <= to
            if pageBoxes(index).isVisible != visible then pageBoxes(index).setVisible(visible)
            if visible then shownPages += index
          }
        else
          shownPages.filterInPlace { index =>
            val keep = index >= from && index <= to && index < pageBoxes.length
            if !keep && index < pageBoxes.length then pageBoxes(index).setVisible(false)
            keep
          }
          (from to to).foreach(index =>
            if shownPages.add(index) then pageBoxes(index).setVisible(true)
          )

    def near(band: FxBand): Vector[NodeId] =
      if current.pages.isEmpty then Vector.empty
      else
        val from = pageIndexAt(band.top)
        val to   = math.min(pageIndexAt(band.bottom), current.pages.length - 1)
        (from to to).flatMap(index => current.pages(index).fragments.map(_.block)).distinct.toVector

    def invalidate(): Unit = cullUnknown = true

    def showAll(): Unit =
      pageBoxes.foreach(page => if !page.isVisible then page.setVisible(true))
      shownPages.clear()
      cullUnknown = true

  /** The number of pages the cull shows. */
  def visiblePages: Int = pageBoxes.count(_.isVisible)

  // -----------------------------------------------------------------------------------------
  // Hit testing (FxFragmentRoot)
  // -----------------------------------------------------------------------------------------

  def fragmentNear(x: Double, y: Double): Option[FxTextFragment] =
    if view == null || pageBoxes.isEmpty then None
    else inTextBox(x, y).orElse(inActiveStory(x, y)).orElse(inBody(x, y))

  // The text box under a point, the frontmost first, and the fragment of its text nearest to it. A
  // box behind the text is the body's there (WL9).
  private def inTextBox(x: Double, y: Double): Option[FxTextFragment] =
    if boxesShown.isEmpty then None
    else
      val index = pageIndexAt(y)
      val page  = pageBoxes(index)
      val px    = x - page.getLayoutX
      val py    = y - page.getLayoutY
      boxesShown.reverseIterator
        .collectFirst {
          case (id, at, box)
              if at == index && !box.behind && px >= box.x && px <= box.x + box.width &&
                py >= box.y && py <= box.y + box.height =>
            id
        }
        .flatMap(id => view.mountStory(id))
        .flatMap {
          case container: FxContainerView =>
            view.positions.blockNear(container, x, y).map(view.positions.nearestFragment(_, y))
          case _ => None
        }

  // The live header or footer the selection is in, where it stands on the page under the point.
  private def inActiveStory(x: Double, y: Double): Option[FxTextFragment] =
    activeStory
      .filter(story => livePage.get(story).contains(pageIndexAt(y)))
      .flatMap(storyFragment(_, x, y))

  // The fragment of a live header or footer nearest to a point of the content.
  private def storyFragment(story: NodeId, x: Double, y: Double): Option[FxTextFragment] =
    storyViews.get(story).flatMap {
      case container: FxContainerView =>
        view.positions.blockNear(container, x, y).map(view.positions.nearestFragment(_, y))
      case block: FxTextBlock => Some(view.positions.nearestFragment(block, y))
      case _                  => None
    }

  private def inBody(x: Double, y: Double): Option[FxTextFragment] =
    if pageBoxes.isEmpty then None
    else
      val index = pageIndexAt(y)
      // A page with no text: the nearest page that has some.
      Iterator
        .from(0)
        .take(pageBoxes.length * 2)
        .flatMap(d => Iterator(index - d, index + d))
        .filter(i => i >= 0 && i < pageBoxes.length)
        .distinct
        .map(i => fragmentOnPage(i, x, y))
        .collectFirst { case Some(found) => found }

  private def fragmentOnPage(index: Int, x: Double, y: Double): Option[FxTextFragment] =
    val shown = pageBoxes(index).shown
    if shown.isEmpty then None
    else
      val page   = pageBoxes(index)
      val localX = x - page.getLayoutX
      val localY = y - page.getLayoutY
      nearestFirst(shown, localX, localY).iterator
        .map(textIn(_, x, y))
        .collectFirst { case Some(found) => found }

  /** The boxes by their distance from a point of their page: first by height, then across, so that
    * a point between two columns finds the line at its height.
    */
  private def nearestFirst(
      boxes: Vector[FxFragmentBox],
      x: Double,
      y: Double
  ): Vector[FxFragmentBox] =
    boxes.sortBy { box =>
      val dy =
        if y < box.top then box.top - y
        else if y > box.top + box.boxHeight then y - box.top - box.boxHeight
        else 0.0
      val dx =
        if x < box.left then box.left - x
        else if x > box.left + box.boxWidth then x - box.left - box.boxWidth
        else 0.0
      (dy, dx)
    }

  /** A paragraph across an edge is shown by its fragments, a node in a list or table across an edge
    * in each part that its height reaches: the first part shows the container, a later one its
    * mirror.
    */
  override def shownAt(node: Node, bounds: Bounds): Vector[Bounds] =
    if view == null then Vector(bounds)
    else
      def under(ancestor: Node): Boolean =
        var current = node
        while current != null && (current ne ancestor) do current = current.getParent
        current != null
      val split = unitsById.valuesIterator.collectFirst {
        case block: FxTextBlock if (block.node eq node) && block.fragments.length > 1 => block
      }
      split match
        case Some(block) =>
          block.fragments.filterNot(_.isEmpty).map { fragment =>
            val at = view.positions.origin(fragment)
            new BoundingBox(
              bounds.getMinX,
              at.getY + fragment.top,
              bounds.getWidth,
              fragment.bottom - fragment.top
            )
          }
        case None =>
          mirrors.valuesIterator.map(_.container).find(container => under(container.node)) match
            case None            => Vector(bounds)
            case Some(container) =>
              val origin = FxPageColumn.offsetIn(container.node, view.content)
              val parts  = mirrors.toVector
                .collect {
                  case ((_, part), mirror) if mirror.container eq container => (part, mirror)
                }
                .sortBy(_._1)
              val firstEnd = parts.map(_._2.body.top).minOption.getOrElse(Double.PositiveInfinity)
              val top      = bounds.getMinY - origin.getY
              val bottom   = bounds.getMaxY - origin.getY
              def cut(from: Double, to: Double, at: Point2D): Option[Bounds] =
                val a = math.max(top, from)
                val b = math.min(bottom, to)
                Option.when(b > a)(
                  new BoundingBox(
                    bounds.getMinX - origin.getX + at.getX,
                    a + at.getY,
                    bounds.getWidth,
                    b - a
                  )
                )
              cut(Double.NegativeInfinity, firstEnd, origin).toVector ++ parts.flatMap {
                (_, mirror) =>
                  cut(
                    mirror.body.top,
                    mirror.body.bottom,
                    FxPageColumn.offsetIn(mirror.body, view.content)
                  )
              }

  private def textIn(box: FxFragmentBox, x: Double, y: Double): Option[FxTextFragment] =
    box.fragment.orElse {
      unitsById.get(box.block).collect { case container: FxContainerView => container }.flatMap {
        container =>
          val mirror = if box.part > 0 then mirrors.get((box.block, box.part)) else None
          // A later part shows a mirror: the point is looked for where the container shows it.
          val (atX, atY) = mirror.fold((x, y)) { part =>
            val corner = FxPageColumn.offsetIn(box, view.content)
            val shown  = part.head match
              case Some(head) if y - corner.getY < box.composed.header => head
              case _                                                   => part.body
            val from = FxPageColumn.offsetIn(shown, view.content)
            val to   = FxPageColumn.offsetIn(container.node, view.content)
            (x - from.getX + to.getX, y - from.getY + to.getY)
          }
          view.positions.blockNear(container, atX, atY).map { block =>
            mirror
              .flatMap(_.fragments.get(block.nodeId))
              .flatMap(block.fragments.lift)
              .getOrElse(view.positions.nearestFragment(block, y))
          }
      }
    }

object FxPageColumn:

  /** The date and time now, for the date fields. */
  private[fxpage] def now(): DateParts = partsOf(java.time.LocalDateTime.now())

  /** A moment's parts, the days of the week from Monday, 1, to Sunday, 7. */
  private[fxpage] def partsOf(at: java.time.LocalDateTime): DateParts =
    DateParts(
      at.getYear,
      at.getMonthValue,
      at.getDayOfMonth,
      at.getHour,
      at.getMinute,
      at.getSecond,
      at.getDayOfWeek.getValue
    )

  /** The atom labels under a node, a mirror's copies among them. */
  /** The stand-ins of floating pictures in a node (WL9). */
  private[fxpage] def floatingIn(node: Node): Vector[FxFloatingPicture] = node match
    case picture: FxFloatingPicture => Vector(picture)
    case parent: Parent => parent.getChildrenUnmodifiable.asScala.toVector.flatMap(floatingIn)
    case _              => Vector.empty

  private[fxpage] def atomLabelsIn(node: Node): Vector[FxAtomLabel] = node match
    case label: FxAtomLabel => Vector(label)
    case parent: Parent     => parent.getChildrenUnmodifiable.asScala.toVector.flatMap(atomLabelsIn)
    case _                  => Vector.empty

  /** Where a node stands in an ancestor's coordinates, by its parents' transforms. */
  private[fxpage] def offsetIn(node: Node, ancestor: Node): Point2D =
    var point   = new Point2D(0, 0)
    var current = node
    while current != null && (current ne ancestor) do
      point = current.localToParent(point)
      current = current.getParent
    point

  /** Whether a node is broken between its children as rows: a table, a row. */
  private[fxpage] def structural(document: DocumentRead, id: NodeId): Boolean =
    document.node(id).exists(_.isInstanceOf[StructuralElementNode])

  /** Whether a table row repeats as a header row on every page (`w:tblHeader`). */
  private[fxpage] def repeats(document: DocumentRead, id: NodeId): Boolean =
    document.node(id).exists {
      case row: FormattedNode => row.format.get(RepeatHeaderRow).exists(_.on)
      case _                  => false
    }

  /** The text blocks in a container, in order, theirs included. */
  private[fxpage] def textBlocksIn(container: FxContainerView): Vector[FxTextBlock] =
    container.placed.flatMap {
      case block: FxTextBlock     => Vector(block)
      case inner: FxContainerView => textBlocksIn(inner)
      case _                      => Vector.empty
    }

  /** The block of the body a node is in: the root's child it is under. */
  private[fxpage] def topOf(document: DocumentRead, id: NodeId): Option[NodeId] =
    val root    = document.rootId
    var current = id
    var parent  = document.parentOf(current)
    while parent.isDefined && !parent.contains(root) do
      current = parent.get
      parent = document.parentOf(current)
    Option.when(parent.contains(root))(current)
