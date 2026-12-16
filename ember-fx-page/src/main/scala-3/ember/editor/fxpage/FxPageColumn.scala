package ember.editor.fxpage

import ember.editor.core.*
import ember.editor.format.FormatMarkResolver
import ember.editor.fx.*
import ember.editor.layout.*
import ember.editor.richtext.{BreakKind, BreakNode}
import javafx.application.Platform
import javafx.collections.{FXCollections, ObservableList}
import javafx.geometry.Insets
import javafx.scene.{Node, Parent}
import javafx.scene.layout.VBox
import javafx.scene.paint.Color

import scala.collection.mutable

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
  * flow with the same content, and its box clips and shifts it to the fragment's lines. A block
  * that is no text block stays whole (a container is not split yet: D-WL87).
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

  private var view: FxDocumentView           = null
  private var dirty                          = true
  private var fresh                          = true
  private var current: PageLayout            = PageLayout.empty
  private var pending                        = Set.empty[NodeId]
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
    invalidateLayout()
    val projected = documentView.onProjected(_ => invalidateLayout())
    val commits   = documentView.session.onCommit(stale)
    Subscription(() =>
      projected.dispose()
      commits.dispose()
      if view eq documentView then view = null
    )

  /** The blocks of the body a commit touched, by the nodes it names in them. */
  private def stale(commit: Commit): Unit =
    val changes = commit.changes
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
    fresh = true
    invalidateLayout()

  /** Whether the next [[paginate]] composes. */
  def needsPagination: Boolean = dirty

  /** Asks for a new composition at the next pulse. */
  def invalidateLayout(): Unit =
    dirty = true
    pane.requestLayout()

  override def childrenPlaced(views: Vector[FxView]): Unit =
    unitsById = views.iterator.map(v => v.nodeId -> v).toMap
    invalidateLayout()

  /** The pages as last composed. */
  def layout: PageLayout = current

  def pageCount: Int = pageBoxes.length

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

  private final case class OtherMeasure(view: FxView, width: Double, extent: BlockExtent)

  private val texts      = mutable.HashMap.empty[NodeId, TextMeasure]
  private val containers = mutable.HashMap.empty[NodeId, OtherMeasure]
  private var unsettled  = Set.empty[NodeId]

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
        value

  private val measurer: BlockMeasurer = new BlockMeasurer:

    def extent(block: NodeId, width: Double): BlockExtent = unitsById.get(block) match
      case Some(text: FxTextBlock) => measureText(text, width).extent
      case Some(other)             => measureOther(other, width).extent
      case None                    => BlockExtent(0)

    def breakPoints(block: NodeId, width: Double): IndexedSeq[BreakPoint] =
      unitsById.get(block) match
        case Some(text: FxTextBlock) => points(text, width)
        case Some(other)             =>
          // Whole: a container is not split yet (D-WL87).
          val measured = measureOther(other, width).extent
          IndexedSeq(
            BreakPoint(measured.spaceBefore, measured.height - measured.spaceAfter)
          )
        case None => IndexedSeq.empty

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
      val input    = LayoutInput.of(document, resolver.contextOf(document))
      val present  = unitsById.keySet
      texts.filterInPlace((id, _) => present(id))
      containers.filterInPlace((id, _) => present(id))
      val touched = pending ++ unsettled ++ input.order.filter(changed)
      pending = Set.empty
      unsettled = Set.empty
      val composition =
        PageComposer.start(input, measurer, Option.when(!fresh)(current), touched)
      composition.advance(Int.MaxValue)
      fresh = false
      current = composition.layout
      place(current)
      compositions += 1
      lastMeasuredBlocks = measuring
      lastComposeNanos = System.nanoTime() - started
      // Blocks measured outside the scene: measured again once their boxes put them into it.
      if unsettled.nonEmpty then
        dirty = true
        Platform.runLater(() => pane.requestLayout())

  private def place(composed: PageLayout): Unit =
    // Which text blocks are split, and where their later parts begin.
    val starts = mutable.HashMap.empty[NodeId, Vector[Int]]
    composed.pages.foreach(_.fragments.foreach { fragment =>
      if fragment.part > 0 then
        starts.update(
          fragment.block,
          starts.getOrElse(fragment.block, Vector.empty) :+ fragment.from
        )
    })
    placed.foreach {
      case block: FxTextBlock => block.split(starts.getOrElse(block.nodeId, Vector.empty)): Unit
      case _                  => ()
    }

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
              val box = boxes.getOrElseUpdate(key, new FxFragmentBox(fragment.block, fragment.part))
              val margin               = marginOf(unit.node)
              val (node, text, offset) = unit match
                case block: FxTextBlock =>
                  val part = block.fragments(math.min(fragment.part, block.fragments.length - 1))
                  (part.node, Some(part), part.nodeOffset.getY)
                case other => (other.node, None, 0.0)
              box.show(node, text, fragment)
              box.place(
                geometry.start + column.box.x,
                geometry.top + fragment.top,
                column.box.width,
                fragment.height,
                margin,
                margin.getTop - fragment.offset + offset,
                geometry
              )
              box
            }
          }
        )
      )
      pageBoxes(index).show(page, wanted)
    }
    boxes.filterInPlace { (key, box) =>
      val keep = used(key)
      if !keep then box.release()
      keep
    }
    cullUnknown = true
    pane.requestLayout()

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

  private def textIn(box: FxFragmentBox, x: Double, y: Double): Option[FxTextFragment] =
    box.fragment.orElse {
      unitsById.get(box.block).collect { case container: FxContainerView => container }.flatMap {
        container =>
          view.positions
            .blockNear(container, x, y)
            .map(block => view.positions.nearestFragment(block, y))
      }
    }

object FxPageColumn:

  /** The block of the body a node is in: the root's child it is under. */
  private[fxpage] def topOf(document: DocumentRead, id: NodeId): Option[NodeId] =
    val root    = document.rootId
    var current = id
    var parent  = document.parentOf(current)
    while parent.isDefined && !parent.contains(root) do
      current = parent.get
      parent = document.parentOf(current)
    Option.when(parent.contains(root))(current)
