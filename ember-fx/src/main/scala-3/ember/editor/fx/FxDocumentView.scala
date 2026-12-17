package ember.editor.fx

import ember.editor.core.*
import ember.editor.view.KeyedProjection
import javafx.animation.{Animation, KeyFrame, Timeline}
import javafx.application.Platform
import javafx.event.ActionEvent
import javafx.geometry.{BoundingBox, Bounds, Point2D}
import javafx.scene.{AccessibleAttribute, AccessibleRole, Group, Node, Scene}
import javafx.scene.control.ScrollPane
import javafx.scene.layout.{Background, BackgroundFill, Region}
import javafx.scene.paint.Color
import javafx.scene.shape.{Path, PathElement}
import javafx.scene.transform.Scale
import javafx.util.Duration

import scala.collection.mutable

/** How a [[FxDocumentView]] behaves beyond its look.
  *
  * @param cull
  *   hide what is far from the viewport ([[FxViewportCull]]); off only for measurements
  * @param blink
  *   blink the caret while the view has the focus
  * @param caretWhenUnfocused
  *   draw the caret without the focus too, as a read-only view or a test wants it
  * @param images
  *   the image loader of inline images
  */
final case class FxViewOptions(
    cull: Boolean = true,
    blink: Boolean = true,
    caretWhenUnfocused: Boolean = false,
    images: FxImages = new FxImages()
)

/** A root view that brings its own cull: a page view culls pages, not blocks (XT-WL5). A root view
  * without one is culled block by block ([[FxBlockCull]]).
  */
trait FxCullingRoot:
  def viewportCull: FxViewportCull

/** A root view that places text fragments itself, a page view, and so finds the fragment under or
  * nearest to a point of the content for the position map (spike S-WL3 of docs/WORD-LEVEL-PLAN.md).
  * A root view without it is searched block by block.
  */
trait FxFragmentRoot:

  /** The fragment under the point `(x, y)` of the content, or else the one nearest to it; `None`
    * while the view shows no fragment.
    */
  def fragmentNear(x: Double, y: Double): Option[FxTextFragment]

  /** Where a node of the content is shown, given the bounds it stands at in the content: there,
    * unless the root shows it elsewhere instead or as well; a page view shows a list or table that
    * crosses a page edge in parts, the later ones in copies of it on later pages.
    */
  def shownAt(node: Node, bounds: Bounds): Vector[Bounds] = Vector(bounds)

  /** The atom the root shows apart from its line under the point `(x, y)` of the content, over the
    * text: a page view's floating picture.
    */
  def floatingAt(x: Double, y: Double): Option[NodeId] = None

  /** Where the root shows an atom apart from its line, in the content's coordinates, if it does. */
  def floatingBoundsOf(id: NodeId): Option[Bounds] = None

/** An editor session shown on JavaFX: the document projected onto JavaFX nodes, the caret and the
  * selection drawn over it, in a scroll pane.
  *
  * The JavaFX counterpart of `ember-ui`'s `DocumentView` (FX3 of docs/JAVAFX-PLAN.md). The views
  * come from a [[FxViewSupport]] -- `ember-fx-standard` has the standard ones --; the projection is
  * Ember's keyed projection (`ember-view`), the same steps as in the browser. Input is not here:
  * `ember-fx-input` turns keys, the mouse and input methods into Ember intents against [[content]]
  * (FX4).
  *
  * ==Geometry==
  *
  * Three rules from spike S-FX1 (F-FX1-8 in the plan) keep the scroll pane honest: the content has
  * no content bias, so the scroll pane asks for one height per layout and every paragraph wraps
  * once; at width 0 it answers an estimate instead of wrapping every paragraph one character per
  * line; and a new width asks again after the layout pass, because JavaFX drops a child's layout
  * request while its parent lays out. The part the viewport shows is taken from where the scroll
  * pane put the content, not computed from `vvalue`.
  *
  * Everything here runs on the JavaFX application thread, as the session's commits must.
  */
final class FxDocumentView private (
    val session: EditorSession,
    support: FxViewSupport,
    val theme: FxTheme,
    val options: FxViewOptions
):

  private val context = new FxViewContext(theme, support ++ FxCoreViews.support, options.images)

  private val engine: KeyedProjection[FxView, FxKeyedChildren] =
    new KeyedProjection[FxView, FxKeyedChildren](
      new FxProjectionBackend(context, _ => (), () => engine.document)
    )

  /** The editing surface: the region the document is drawn in, which takes the focus and answers
    * assistive technology. Input handlers go here.
    */
  val content: FxDocumentContent = new FxDocumentContent(this)

  /** The scroll pane around [[content]]: the node to put into a scene. */
  val scrollPane: ScrollPane = new ScrollPane(content)
  scrollPane.setFitToWidth(true)
  scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER)
  scrollPane.setStyle(s"-fx-background: ${FxDocumentView.web(theme.background)};")

  /** The node to put into a scene: [[scrollPane]]. */
  def node: Region = scrollPane

  /** Between model points and the surface. */
  val positions: FxPositionMap = new FxPositionMap(this)

  private val selectionPath = new Path()
  selectionPath.setFill(theme.selectionColor)
  selectionPath.setStroke(Color.TRANSPARENT)

  private val highlightPath = new Path()
  highlightPath.setFill(theme.nodeSelectionColor)
  highlightPath.setStroke(Color.TRANSPARENT)

  private val caretPath = new Path()
  caretPath.setStroke(theme.caretColor)
  caretPath.setStrokeWidth(1.5)

  private val dropPath = new Path()
  dropPath.setStroke(theme.caretColor)
  dropPath.setStrokeWidth(2)
  dropPath.getStrokeDashArray.setAll(java.lang.Double.valueOf(3), java.lang.Double.valueOf(2))

  private val decorationGroup = new Group()
  decorationGroup.setManaged(false)
  decorationGroup.setMouseTransparent(true)

  private val overlay =
    new Group(decorationGroup, highlightPath, selectionPath, caretPath, dropPath)
  overlay.setManaged(false)
  overlay.setMouseTransparent(true)

  private var rootViewRef: FxView               = null
  private var cullRef: FxViewportCull           = null
  private var disposedFlag                      = false
  private var shown: Revision                   = session.state.revision
  private var listeners                         = Vector.empty[(Long, Revision => Unit)]
  private var overlayListeners                  = Vector.empty[(Long, () => Unit)]
  private var nextHandle                        = 0L
  private var revealPending                     = false
  private var lineEnd                           = false
  private var dropAt: Option[FxLocation]        = None
  private var order: Vector[NodeId]             = null
  private val orderIndex                        = mutable.HashMap.empty[NodeId, Int]
  private var accessible: (String, Vector[Int]) = null

  private val commits: Subscription = session.onCommit { commit =>
    if !disposedFlag then onCommit(commit)
  }

  mount()

  // -----------------------------------------------------------------------------------------
  // The projection
  // -----------------------------------------------------------------------------------------

  /** The view of a node, if it has one. Runs, links and inline atoms have none: their text block
    * draws them ([[positions]] finds it).
    */
  def viewFor(id: NodeId): Option[FxView] = engine.viewFor(id)

  /** Builds the views of a story -- a note, a header -- with the same projection as the body's, and
    * gives back the view of its root, for the caller to place in the content
    * (docs/WORD-LEVEL-PLAN.md, 5.2.1 and 5.7.6; C-WL10). Its text blocks are found by [[positions]]
    * like the body's, and each commit brings them up to date with the rest; a story whose root a
    * commit removes is forgotten with it. A story mounted before gives back its view; `None` for a
    * node the document does not have.
    */
  def mountStory(at: NodeId): Option[FxView] =
    if disposedFlag then None
    else
      engine
        .viewFor(at)
        .orElse(session.document.node(at).map(_ => engine.mount(session.document, Some(at))))

  /** The text block of a node that is one. */
  def textBlock(id: NodeId): Option[FxTextBlock] = engine.viewFor(id).collect {
    case block: FxTextBlock => block
  }

  /** How many nodes have a view. */
  def size: Int = engine.size

  /** The root's view, while mounted. */
  def rootView: Option[FxContainerView] = Option(rootViewRef).collect {
    case container: FxContainerView => container
  }

  /** The cull in use: the root view's own, or a block cull. */
  def viewportCull: FxViewportCull = cullRef

  /** The revision the views show. */
  def projectedRevision: Revision = shown

  /** Reports the end of each projection with the revision shown. */
  def onProjected(listener: Revision => Unit): Subscription =
    if disposedFlag then Subscription.cancelled
    else
      nextHandle += 1
      val handle = nextHandle
      listeners = listeners :+ (handle, listener)
      Subscription(() => listeners = listeners.filterNot(_._1 == handle))

  /** Puts `node` into the overlay over the text, under the selection and the caret, in the
    * content's coordinates: where decoration painters draw (`ember-fx-decoration`). Disposing the
    * subscription takes it out again.
    */
  def addOverlay(node: Node): Subscription =
    if disposedFlag then Subscription.cancelled
    else
      decorationGroup.getChildren.add(node)
      Subscription(() => decorationGroup.getChildren.remove(node): Unit)

  /** Calls `listener` each time the overlay is drawn: after every layout of the content, a scroll
    * that showed other blocks, and every change of the selection.
    */
  def onOverlay(listener: () => Unit): Subscription =
    if disposedFlag then Subscription.cancelled
    else
      nextHandle += 1
      val handle = nextHandle
      overlayListeners = overlayListeners :+ (handle, listener)
      Subscription(() => overlayListeners = overlayListeners.filterNot(_._1 == handle))

  /** Rebuilds one node's view from the current document (§15.4). Not the root's. */
  def rebuild(nodeId: NodeId): Boolean =
    !disposedFlag && nodeId != session.document.rootId && {
      val done = engine.rebuild(nodeId)
      if done then structureChanged()
      done
    }

  /** Brings the views of the given nodes up to date without a commit: for data they show that is
    * not in the nodes (XT-WL2 of docs/WORD-LEVEL-PLAN.md).
    */
  def refresh(nodes: Iterable[NodeId]): Unit =
    if !disposedFlag then
      engine.refresh(nodes)
      structureChanged()

  /** Leaves the runs `which` names out of every text block, or none (docs/WORD-LEVEL-PLAN.md, 5.9;
    * D-WL200): a hidden run has no geometry, a point in it is shown where it would start, and the
    * caret passes it. The review's displays use it for deleted or inserted text; every block is
    * drawn again.
    */
  def hideRuns(which: Option[(TextNode, DocumentRead) => Boolean]): Unit =
    if !disposedFlag then
      context.hideRuns(which)
      val blocks = session.document.ids.filter { id =>
        engine.viewFor(id) match
          case Some(block: FxTextBlock) =>
            block.invalidate()
            true
          case _ => false
      }.toVector
      refresh(blocks)
      drawOverlay()

  def isDisposed: Boolean = disposedFlag

  /** Stops following the session and lets go of every view. */
  def dispose(): Unit =
    if !disposedFlag then
      disposedFlag = true
      commits.dispose()
      scrollPane.viewportBoundsProperty.removeListener(zoomWidth)
      zoomed = Vector.empty
      blinker.stop()
      content.detachScene()
      engine.clear()
      content.show(Vector.empty)
      listeners = Vector.empty
      overlayListeners = Vector.empty
      rootViewRef = null

  private def mount(): Unit =
    rootViewRef = engine.mount(session.document)
    cullRef = rootViewRef match
      case culling: FxCullingRoot => culling.viewportCull
      case _                      => new FxBlockCull(() => rootView)
    content.show(Vector(rootViewRef.node, overlay))

  private def onCommit(commit: Commit): Unit =
    engine.apply(commit)
    val changes = commit.changes
    // A restyled block may change its height as a new one does: invalidated counts as structure.
    if changes.created.nonEmpty || changes.removed.nonEmpty || changes.moved.nonEmpty ||
      changes.childListChanged.nonEmpty || changes.documentReplaced || commit.invalidated.nonEmpty
    then structureChanged()
    else if commit.documentChanged then accessible = null
    if commit.previous.selection != commit.current.selection && content.isFocused then
      revealPending = true
    shown = commit.current.revision
    content.requestLayout()
    if commit.documentChanged then
      content.notifyAccessibleAttributeChanged(AccessibleAttribute.TEXT)
    content.notifyAccessibleAttributeChanged(AccessibleAttribute.SELECTION_START)
    content.notifyAccessibleAttributeChanged(AccessibleAttribute.SELECTION_END)
    content.notifyAccessibleAttributeChanged(AccessibleAttribute.CARET_OFFSET)
    listeners.foreach { (_, listener) =>
      try listener(shown)
      catch case _: Throwable => ()
    }

  private def structureChanged(): Unit =
    order = null
    accessible = null
    cullRef.invalidate()
    content.requestLayout()

  // -----------------------------------------------------------------------------------------
  // Text blocks in document order
  // -----------------------------------------------------------------------------------------

  /** Every text block of the body story, in document order. Computed when first asked after a
    * structural change.
    *
    * The walk does not go into an opaque element without a view: what is inside one, a note's text,
    * is another story (docs/WORD-LEVEL-PLAN.md, 5.2.1; C-WL16). The accessible text, the caret's
    * neighbours and select-all all read this order, and so stay in the body.
    */
  def textBlocks: Vector[NodeId] =
    if order == null then
      val all                     = Vector.newBuilder[NodeId]
      val document                = session.document
      def visit(id: NodeId): Unit =
        engine.viewFor(id) match
          case Some(_: FxTextBlock)                         => all += id
          case None if FxPositionMap.isOpaque(document, id) => ()
          case _ => document.childrenOf(id).foreach(visit)
      visit(document.rootId)
      order = all.result()
      orderIndex.clear()
      order.indices.foreach(i => orderIndex.update(order(i), i))
    order

  /** A text block's place in [[textBlocks]]. */
  def textBlockIndex(id: NodeId): Option[Int] =
    textBlocks
    orderIndex.get(id)

  /** The text blocks in a node's subtree, in document order, outside opaque elements. */
  private def textBlocksIn(id: NodeId): Vector[NodeId] =
    val all                          = Vector.newBuilder[NodeId]
    val document                     = session.document
    def visit(current: NodeId): Unit =
      engine.viewFor(current) match
        case Some(_: FxTextBlock)                              => all += current
        case None if FxPositionMap.isOpaque(document, current) => ()
        case _ => document.childrenOf(current).foreach(visit)
    visit(id)
    all.result()

  // -----------------------------------------------------------------------------------------
  // Accessibility: the document as one text
  // -----------------------------------------------------------------------------------------

  /** The document's text for assistive technology: the text blocks of the body story in document
    * order ([[textBlocks]]), one line each.
    */
  def accessibleText: String = accessibleState._1

  private var editableFlag = false

  /** Whether assistive technology is told that the text can be edited (`EDITABLE`). A view alone
    * only shows its session: `false`. An input sets it from its mode while it is attached.
    */
  def editable: Boolean = editableFlag

  def editable_=(value: Boolean): Unit =
    if value != editableFlag then
      editableFlag = value
      content.notifyAccessibleAttributeChanged(AccessibleAttribute.EDITABLE)

  /** The offset of a model point in [[accessibleText]]. */
  def accessibleOffset(point: Point): Option[Int] =
    positions.locate(point).flatMap { location =>
      val starts = accessibleState._2
      textBlocks
      orderIndex.get(location.block).map(i => starts(i) + location.index)
    }

  private def accessibleState: (String, Vector[Int]) =
    if accessible == null then
      val text   = new StringBuilder
      val starts = Vector.newBuilder[Int]
      textBlocks.zipWithIndex.foreach { (id, i) =>
        if i > 0 then text.append('\n')
        starts += text.length
        textBlock(id).foreach(block => text.append(block.plainText))
      }
      accessible = (text.result(), starts.result())
    accessible

  // -----------------------------------------------------------------------------------------
  // Caret and selection
  // -----------------------------------------------------------------------------------------

  /** Whether the caret is drawn at the end of the wrapped line its index ends, rather than at the
    * start of the next one: the same index is both. Input sets it with each caret move (FX4).
    */
  def caretAtLineEnd: Boolean = lineEnd

  def caretAtLineEnd_=(value: Boolean): Unit =
    if value != lineEnd then
      lineEnd = value
      content.requestLayout()

  /** Scrolls the caret into view at the next layout. */
  def revealCaret(): Unit =
    revealPending = true
    content.requestLayout()

  /** Shows a running composition in a text block, or stops showing it (FX4). */
  def showComposition(block: NodeId, composition: Option[FxComposition]): Unit =
    textBlock(block).foreach { view =>
      view.showComposition(composition)
      content.requestLayout()
    }

  /** Shows where a drag would drop, a dashed caret, or stops showing it (FX4). */
  def showDropCaret(location: Option[FxLocation]): Unit =
    if location != dropAt then
      dropAt = location
      content.requestLayout()

  /** Where a drag would drop, as last shown. */
  def dropCaret: Option[FxLocation] = dropAt

  /** The drop caret's path in the content's coordinates, as last drawn. */
  def dropCaretElements: Vector[PathElement] =
    dropPath.getElements.toArray(Array.empty[PathElement]).toVector

  /** The caret's path in the content's coordinates, as last drawn: empty without a caret. */
  def caretElements: Vector[PathElement] =
    caretPath.getElements.toArray(Array.empty[PathElement]).toVector

  /** The selection's path in the content's coordinates, as last drawn. */
  def selectionElements: Vector[PathElement] =
    selectionPath.getElements.toArray(Array.empty[PathElement]).toVector

  /** The highlighted nodes' path (a node or cell selection), as last drawn. */
  def highlightElements: Vector[PathElement] =
    highlightPath.getElements.toArray(Array.empty[PathElement]).toVector

  private[fx] def drawOverlay(): Unit =
    val document  = session.document
    val selection = session.selection
    val range     = Vector.newBuilder[PathElement]
    val highlight = Vector.newBuilder[PathElement]
    var caret     = Vector.empty[PathElement]
    selection.foreach {
      case selected: RangeSelection =>
        if !selected.isCollapsed then drawRange(selected, document, range)
        positions.locate(selected.focus).foreach { location =>
          caret = positions.caretShape(location, lineEnd)
        }
      case nodes: NodeSelection =>
        nodes.nodes.foreach { id =>
          // An atom, such as a picture, has no view of its own: its text block draws it.
          val shown = if viewFor(id).isDefined then positions.shownBoundsOf(id)
          else positions.atomBoundsOf(id)
          shown.foreach(highlight ++= FxPositionMap.rectangle(_))
        }
      case other =>
        context.support
          .covered(other, document)
          .foreach(_.foreach { id =>
            positions.shownBoundsOf(id).foreach(highlight ++= FxPositionMap.rectangle(_))
          })
    }
    selectionPath.getElements.setAll(range.result()*)
    highlightPath.getElements.setAll(highlight.result()*)
    val showCaret = content.isFocused || options.caretWhenUnfocused
    caretPath.getElements.setAll((if showCaret then caret else Vector.empty)*)
    dropPath.getElements.setAll(dropAt.toVector.flatMap(positions.caretShape(_, false))*)
    caretPath.setOpacity(1)
    if options.blink && content.isFocused then blinker.playFromStart()
    if revealPending then
      revealPending = false
      scrollCaretIntoView()
    overlayListeners.foreach(_._2())

  private def drawRange(
      selected: RangeSelection,
      document: DocumentRead,
      out: mutable.Builder[PathElement, Vector[PathElement]]
  ): Unit =
    val (start, end) = selected.ordered(document)
    (positions.locate(start), positions.locate(end)) match
      case (Some(from), Some(to)) =>
        def draw(block: FxTextBlock, a: Int, b: Int): Unit =
          block.fragments.foreach { fragment =>
            val shape = fragment.rangeShape(a, b)
            if shape.nonEmpty then
              val at = positions.origin(fragment)
              out ++= FxPositionMap.translate(shape, at.getX, at.getY)
          }
        if from.block == to.block then textBlock(from.block).foreach(draw(_, from.index, to.index))
        else
          textBlocks
          val first = orderIndex.getOrElse(from.block, -1)
          val last  = orderIndex.getOrElse(to.block, -1)
          // Only near the viewport: a selection of 10,000 paragraphs draws a few.
          cullRef.near(visibleBand.grow(200)).foreach { top =>
            textBlocksIn(top).foreach { id =>
              val i = orderIndex.getOrElse(id, -1)
              if i >= first && i <= last then
                textBlock(id).foreach { block =>
                  draw(
                    block,
                    if i == first then from.index else 0,
                    if i == last then to.index else block.length
                  )
                }
            }
          }
      case _ => ()

  private def scrollCaretIntoView(): Unit =
    FxPositionMap.caretBox(caretElements).foreach { (_, top, bottom) =>
      val band     = visibleBand
      val viewport = band.height
      val range    = content.getHeight - viewport
      if range > 0 then
        val margin = 24.0
        val next   =
          if top < band.top then top - margin
          else if bottom > band.bottom then bottom - viewport + margin
          else band.top
        if next != band.top then scrollPane.setVvalue(math.max(0, math.min(1, next / range)))
    }

  private val blinker: Timeline =
    val timeline = new Timeline(
      new KeyFrame(
        Duration.millis(530),
        (_: ActionEvent) => caretPath.setOpacity(if caretPath.getOpacity > 0 then 0 else 1)
      )
    )
    timeline.setCycleCount(Animation.INDEFINITE)
    timeline

  content.focusedProperty.addListener((_, _, focused) =>
    if !focused then blinker.stop()
    content.requestLayout()
  )

  // -----------------------------------------------------------------------------------------
  // Viewport
  // -----------------------------------------------------------------------------------------

  private var viewportNode: Node | Null = null

  /** The part of the content the viewport shows, in the content's coordinates: from where the
    * scroll pane has put the content, not computed from `vvalue`, whose mapping is the skin's.
    */
  def visibleBand: FxBand =
    if viewportNode == null then viewportNode = scrollPane.lookup(".viewport")
    val viewport = Option(viewportNode).getOrElse(scrollPane)
    Option(content.sceneToLocal(viewport.localToScene(viewport.getLayoutBounds))) match
      case Some(bounds) if content.getScene != null => FxBand(bounds.getMinY, bounds.getMaxY)
      case _                                        => FxBand(0, content.getHeight)

  private var lastBand = FxBand(Double.NaN, Double.NaN)

  /** Before each layout pass, after the scroll pane moved the content for the frame: shows the
    * blocks that scrolled into view and draws a selection's part there.
    */
  private[fx] def beforeLayout(): Unit =
    if !disposedFlag then
      val band = visibleBand
      if band != lastBand then
        lastBand = band
        if options.cull then cullRef.cull(band)
        session.selection match
          case Some(range: RangeSelection) if range.isCollapsed => ()
          case Some(_)                                          => drawOverlay()
          case None                                             => ()

  private[fx] def afterContentLayout(): Unit =
    if !disposedFlag then
      if options.cull then cullRef.cull(visibleBand) else cullRef.showAll()
      drawOverlay()

  // -----------------------------------------------------------------------------------------
  // Zoom
  // -----------------------------------------------------------------------------------------

  private var zoomFactor = 1.0
  private val zoomScale  = new Scale(1, 1, 0, 0)
  private val zoomHolder = new Group()

  // While zoomed, the content is as wide as the viewport shows at the zoom: what the scroll pane's
  // fitting does for it at 100 %.
  private val zoomWidth: javafx.beans.value.ChangeListener[Bounds] = (_, _, bounds) =>
    if zoomFactor != 1.0 && bounds != null then content.setPrefWidth(bounds.getWidth / zoomFactor)

  scrollPane.viewportBoundsProperty.addListener(zoomWidth)

  /** The scale the content is shown at: 1 for 100 %. */
  def zoom: Double = zoomFactor

  /** Shows the content at a scale, from 10 % to 500 % (D-WL110): a scale on the content, which the
    * scroll pane sees through a group around it. The content keeps its coordinates, so the position
    * map, the caret and the selection, drawn in them, need nothing of it; the line at the top of
    * the viewport stays there, and the focus stays in the content.
    */
  def setZoom(value: Double): Unit =
    val next = math.max(0.1, math.min(5.0, value))
    if !disposedFlag && next != zoomFactor then
      val top     = visibleBand.top
      val focused = Option(content.getScene).exists(_.getFocusOwner eq content)
      zoomFactor = next
      zoomScale.setX(next)
      zoomScale.setY(next)
      if next == 1.0 then
        content.getTransforms.remove(zoomScale)
        scrollPane.setContent(null)
        zoomHolder.getChildren.clear()
        content.setPrefWidth(Region.USE_COMPUTED_SIZE)
        scrollPane.setContent(content)
      else
        if !content.getTransforms.contains(zoomScale) then content.getTransforms.add(zoomScale)
        Option(scrollPane.getViewportBounds).foreach(bounds =>
          content.setPrefWidth(bounds.getWidth / next)
        )
        if scrollPane.getContent ne zoomHolder then
          scrollPane.setContent(null)
          zoomHolder.getChildren.setAll(content)
          scrollPane.setContent(zoomHolder)
      if focused then content.requestFocus()
      scrollPane.layout()
      scrollTo(top)
      zoomed.foreach(_(next))

  private var zoomed = Vector.empty[Double => Unit]

  /** Calls `listener` with the new zoom after every change of it. */
  def onZoom(listener: Double => Unit): Subscription =
    zoomed :+= listener
    Subscription(() => zoomed = zoomed.filterNot(_ eq listener))

  // Puts a height of the content at the top of the viewport.
  private def scrollTo(top: Double): Unit =
    val band  = visibleBand
    val range = content.getHeight - band.height
    if range > 0 then scrollPane.setVvalue(math.max(0, math.min(1, top / range)))

  // -----------------------------------------------------------------------------------------
  // Coordinates
  // -----------------------------------------------------------------------------------------

  /** A node's top left corner in the content's coordinates. */
  private[fx] def offsetOf(node: Node): Point2D =
    var point   = new Point2D(0, 0)
    var current = node
    while current != null && (current ne content) do
      point = current.localToParent(point)
      current = current.getParent
    point

  /** A node's layout box in the content's coordinates. */
  private[fx] def boundsOf(node: Node): Bounds =
    val box    = node.getLayoutBounds
    val corner = offsetOf(node)
    new BoundingBox(
      corner.getX + box.getMinX,
      corner.getY + box.getMinY,
      box.getWidth,
      box.getHeight
    )

object FxDocumentView:

  /** Shows a session with the given views; `ember-fx-standard`'s `FxStandardViews.support` has the
    * standard ones. The root's view is added if `support` has none.
    */
  def create(
      session: EditorSession,
      support: FxViewSupport,
      theme: FxTheme = FxTheme.default,
      options: FxViewOptions = FxViewOptions()
  ): FxDocumentView =
    new FxDocumentView(session, support, theme, options)

  private def web(color: Color): String =
    def part(value: Double): String = f"${math.round(value * 255).toInt}%02x"
    s"#${part(color.getRed)}${part(color.getGreen)}${part(color.getBlue)}"

/** The region a [[FxDocumentView]] draws in: the root view's node and the overlay for caret and
  * selection. It takes the focus, and it is the editor for assistive technology: role `TEXT_AREA`,
  * with the document's text, the selection and the caret as offsets into it.
  */
final class FxDocumentContent private[fx] (view: FxDocumentView) extends Region:

  setFocusTraversable(true)
  setAccessibleRole(AccessibleRole.TEXT_AREA)
  getStyleClass.add("ember-fx-document")
  setBackground(new Background(new BackgroundFill(view.theme.background, null, null)))

  // The scroll pane asks `prefHeight(-1)`, and JavaFX keeps that answer until this region requests
  // layout; being resized does not clear it. Asked before the first layout, at width 0, every
  // paragraph would wrap one character per line and the region would stay a hundred times too tall
  // (F-FX1-8). So: an estimate at width 0, and a new width asks again -- after the layout pass,
  // since JavaFX drops a child's request while its parent lays out, and the scroll pane's view node
  // lays out when it gives this region its width. No content bias either: with one, the scroll
  // pane asks for two heights per layout, and every paragraph wraps twice.
  private var cachedWidth  = Double.NaN
  private var cachedHeight = 0.0
  private var askAgain     = false

  widthProperty.addListener((_, _, _) =>
    if !askAgain then
      askAgain = true
      Platform.runLater { () =>
        askAgain = false
        requestLayout()
      }
  )

  override def requestLayout(): Unit =
    cachedWidth = Double.NaN
    super.requestLayout()

  override protected def computePrefHeight(width: Double): Double =
    val w = if width >= 0 then width else getWidth
    rootNode match
      case None       => 0.0
      case Some(root) =>
        if w <= 0 then view.textBlocks.length * view.theme.fontSize * 2.5
        else
          if w != cachedWidth then
            cachedHeight = root.prefHeight(w)
            cachedWidth = w
          cachedHeight

  override protected def computePrefWidth(height: Double): Double = 640

  override protected def layoutChildren(): Unit =
    rootNode.foreach { root =>
      val width = getWidth
      root.resizeRelocate(0, 0, width, computePrefHeight(width))
      root match
        case parent: javafx.scene.Parent => parent.layout()
        case _                           => ()
    }
    view.afterContentLayout()

  private[fx] def show(nodes: Vector[Node]): Unit = getChildren.setAll(nodes*)

  private def rootNode: Option[Node] =
    if getChildren.isEmpty then None else Some(getChildren.get(0))

  // The pre-layout pulse: the scroll pane has moved this region for the frame, the layout has not
  // run yet. The cull and the selection follow a scroll there.
  private val prePulse: Runnable = () => view.beforeLayout()

  sceneProperty.addListener((_, previous: Scene, next: Scene) =>
    if previous != null then previous.removePreLayoutPulseListener(prePulse)
    if next != null then next.addPreLayoutPulseListener(prePulse)
  )

  private[fx] def detachScene(): Unit =
    Option(getScene).foreach(_.removePreLayoutPulseListener(prePulse))

  override def queryAccessibleAttribute(
      attribute: AccessibleAttribute,
      parameters: Object*
  ): Object =
    def selection: Option[RangeSelection] =
      view.session.selection.collect { case range: RangeSelection => range }
    def ordered: Option[(Int, Int)] =
      selection.flatMap { range =>
        for
          anchor <- view.accessibleOffset(range.anchor)
          focus  <- view.accessibleOffset(range.focus)
        yield (math.min(anchor, focus), math.max(anchor, focus))
      }
    attribute match
      case AccessibleAttribute.TEXT            => view.accessibleText
      case AccessibleAttribute.SELECTION_START =>
        Integer.valueOf(ordered.map(_._1).getOrElse(0))
      case AccessibleAttribute.SELECTION_END =>
        Integer.valueOf(ordered.map(_._2).getOrElse(0))
      case AccessibleAttribute.CARET_OFFSET =>
        Integer.valueOf(selection.flatMap(range => view.accessibleOffset(range.focus)).getOrElse(0))
      case AccessibleAttribute.EDITABLE => java.lang.Boolean.valueOf(view.editable)
      case _                            => super.queryAccessibleAttribute(attribute, parameters*)
