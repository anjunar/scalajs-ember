package ember.fxspike

import ember.editor.browser.*
import ember.editor.core.*
import ember.editor.richtext.UnicodeTextBoundaries
import javafx.animation.{KeyFrame, Timeline}
import javafx.application.Platform
import javafx.event.ActionEvent
import javafx.geometry.{Bounds, Insets, Point2D}
import javafx.scene.{Group, Node}
import javafx.scene.control.ScrollPane
import javafx.scene.input.{InputMethodEvent, InputMethodRequests, KeyCode, KeyEvent, MouseEvent}
import javafx.scene.layout.{Background, BackgroundFill, Region, VBox}
import javafx.scene.paint.Color
import javafx.scene.shape.{Path, PathElement}
import javafx.util.Duration

import scala.annotation.tailrec
import scala.collection.mutable
import scala.jdk.CollectionConverters.*

/** The editing surface: one [[ParagraphView]] per block in a `VBox`, the caret and the selection as
  * two `Path`s in an overlay above it, and every input turned into an Ember intent or selection.
  *
  * The document is Ember's; nothing here edits text. A key becomes an `InputIntent`, the bindings
  * turn it into a command, the session commits, and the commit's `ChangeSet` names the paragraphs
  * to render again. The caret and the selection are drawn from the session's selection after every
  * layout, so they are always where the model says.
  */
final class EditorContent(editor: SpikeEditor, probe: LatencyProbe, blink: Boolean, cull: Boolean)
    extends Region:

  private val blocks = new VBox(6.0)
  blocks.setPadding(new Insets(16, 28, 16, 28))
  blocks.setFillWidth(true)

  private val selectionPath = new Path()
  selectionPath.setFill(Color.web("#2563eb", 0.25))
  selectionPath.setStroke(Color.TRANSPARENT)

  private val caretPath = new Path()
  caretPath.setStroke(Color.web("#111827"))
  caretPath.setStrokeWidth(1.5)

  private val overlay = new Group(selectionPath, caretPath)
  overlay.setManaged(false)
  overlay.setMouseTransparent(true)

  getChildren.addAll(blocks, overlay)
  setFocusTraversable(true)
  setBackground(new Background(new BackgroundFill(Color.WHITE, null, null)))

  private var pane: ScrollPane | Null = null

  /** The scroll pane around the content: the caret is scrolled into view through it. */
  def scrollPane: ScrollPane | Null = pane

  def scrollPane_=(value: ScrollPane): Unit = pane = value

  /** The band last culled and drawn for, to notice a scroll in [[beforeLayout]]. */
  private var lastBand = (Double.NaN, Double.NaN)

  /** Called by the scene before each layout pass, after the scroll pane has moved this region for
    * the frame: shows the flows that scrolled into view and draws a selection's part there.
    */
  def beforeLayout(): Unit =
    val band = visibleBand
    if band != lastBand then
      lastBand = band
      cullToViewport()
      if selection.exists(!_.isCollapsed) then drawOverlay()

  private val views                     = mutable.HashMap.empty[NodeId, ParagraphView]
  private var order: Vector[NodeId]     = Vector.empty
  private var positions                 = new java.util.HashMap[NodeId, Integer]()
  private var stickyX: Option[Double]   = None
  private var caretAtLineEnd            = false
  private var revealCaret               = false
  private var dragAnchor: Option[Point] = None

  /** With `--cull`, the flows that are visible. */
  private val shown = mutable.HashSet.empty[NodeId]

  /** A running input-method composition: where it is, what it shows, and Ember's session for it. */
  private final case class Composition(
      block: NodeId,
      at: Int,
      text: String,
      caret: Int,
      session: CompositionSession
  )
  private var composition: Option[Composition] = None

  /** How long building every paragraph view took, for `--bench`. */
  val buildNanos: Long =
    val t0 = System.nanoTime()
    syncAll()
    System.nanoTime() - t0

  editor.session.onCommit(onCommit): Unit

  // -----------------------------------------------------------------------------------------
  // Model to view
  // -----------------------------------------------------------------------------------------

  def paragraphCount: Int = order.length

  private def document: Document = editor.session.document

  private def viewFor(id: NodeId): ParagraphView = views.getOrElseUpdate(id, new ParagraphView(id))

  private def compositionIn(id: NodeId): Option[(Int, String)] =
    composition.filter(_.block == id).map(c => (c.at, c.text))

  private def syncView(doc: DocumentRead, id: NodeId): Unit =
    viewFor(id).sync(doc, compositionIn(id)): Unit

  private def syncAll(): Unit =
    val doc = document
    val ids = doc.childrenOf(doc.rootId)
    ids.foreach(syncView(doc, _))
    reorder(doc, ids)

  /** Puts the flows in the document's order, touching only the middle that changed. */
  private def reorder(doc: DocumentRead, ids: Vector[NodeId]): Unit =
    if ids != order then
      val shorter = math.min(ids.length, order.length)
      var prefix  = 0
      while prefix < shorter && ids(prefix) == order(prefix) do prefix += 1
      var suffix = 0
      while suffix < shorter - prefix && ids(ids.length - 1 - suffix) == order(
          order.length - 1 - suffix
        )
      do suffix += 1
      val removed  = order.slice(prefix, order.length - suffix)
      val added    = ids.slice(prefix, ids.length - suffix)
      val children = blocks.getChildren
      children.remove(prefix, prefix + removed.length)
      added.foreach(syncView(doc, _))
      // A flow comes in hidden; the next layout pass shows it if it is near the viewport.
      if cull then
        added.foreach { id =>
          viewFor(id).flow.setVisible(false)
          shown.remove(id)
        }
      children.addAll(prefix, added.map(id => viewFor(id).flow).asJava)
      val kept = added.toSet
      removed.filterNot(kept).foreach(views.remove)
      order = ids
      positions = new java.util.HashMap[NodeId, Integer](ids.length * 2)
      ids.indices.foreach(i => positions.put(ids(i), i))

  private def position(id: NodeId): Int = Option(positions.get(id)).map(_.intValue).getOrElse(-1)

  /** The block (a child of the root) a node is in. */
  private def blockOf(doc: DocumentRead, id: NodeId): Option[NodeId] =
    @tailrec def up(current: NodeId): Option[NodeId] = doc.parentOf(current) match
      case Some(parent) if parent == doc.rootId => Some(current)
      case Some(parent)                         => up(parent)
      case None                                 => None
    if id == doc.rootId then None else up(id)

  private def onCommit(commit: Commit): Unit =
    probe.viewStarted()
    if commit.documentChanged then
      val doc = commit.current.document
      if commit.changes.documentReplaced then syncAll()
      else
        val changed = commit.changes.changedNodes ++ commit.changes.touchedAncestors
        if changed.contains(doc.rootId) then reorder(doc, doc.childrenOf(doc.rootId))
        val dirty = mutable.LinkedHashSet.empty[NodeId]
        changed.foreach { id =>
          blockOf(doc, id).orElse(blockOf(commit.previous.document, id)).foreach(dirty += _)
        }
        dirty.filter(id => doc.node(id).isDefined && views.contains(id)).foreach(syncView(doc, _))
    requestLayout()
    probe.viewFinished()

  // -----------------------------------------------------------------------------------------
  // Layout and the overlay
  // -----------------------------------------------------------------------------------------

  // The VBox asks every flow for its height: with 10,000 flows that is worth asking once per layout,
  // not once for the scroll pane and once more for `layoutChildren`.
  private var cachedWidth  = Double.NaN
  private var cachedHeight = 0.0

  override def requestLayout(): Unit =
    cachedWidth = Double.NaN
    super.requestLayout()

  // The scroll pane asks `prefHeight(-1)`, and JavaFX keeps that answer until this region requests
  // layout; being resized does not clear it. The first hand test's white screen: asked before the
  // first layout, at width 0, the paragraphs wrapped one character per line, the region stayed a
  // hundred times too tall, and the cull looked for the viewport in the wrong place. So: no wrapping
  // at width 0, only an estimate, and a new width asks again: after the layout pass, since JavaFX
  // drops a request that comes from a child while its parent lays out (`performingLayout`), and
  // the scroll pane's view node lays out when it gives this region its width.
  //
  // No horizontal content bias either: with one, the scroll pane asks for the height at two widths
  // per layout, with and without its scroll bar, and every paragraph wraps twice (31 instead of 8 ms
  // of layout per keystroke at 10,000 paragraphs).
  private var askAgain = false
  widthProperty.addListener((_, _, _) =>
    if !askAgain then
      askAgain = true
      Platform.runLater { () =>
        askAgain = false
        requestLayout()
      }
  )

  override protected def computePrefHeight(width: Double): Double =
    val w = if width >= 0 then width else getWidth
    if w <= 0 then order.length * 40.0
    else
      if w != cachedWidth then
        cachedHeight = blocks.prefHeight(w)
        cachedWidth = w
      cachedHeight

  override protected def computePrefWidth(height: Double): Double = 640

  override protected def layoutChildren(): Unit =
    val width = getWidth
    blocks.resizeRelocate(0, 0, width, computePrefHeight(width))
    blocks.layout()
    cullToViewport()
    drawOverlay()

  private def offsetOf(view: ParagraphView): (Double, Double) =
    (blocks.getLayoutX + view.flow.getLayoutX, blocks.getLayoutY + view.flow.getLayoutY)

  /** Where a model point is drawn: its block and its flow index. */
  private def locate(point: Point): Option[(NodeId, Int)] =
    val doc   = document
    val block = point match
      case Point.Text(node, _, _)                                    => blockOf(doc, node)
      case Point.Children(parent, _, _) if views.contains(parent)    => Some(parent)
      case Point.Children(parent, offset, _) if parent == doc.rootId =>
        order.lift(math.min(offset, order.length - 1))
      case _ => None
    block.flatMap(id =>
      views.get(id).flatMap(view => view.indexOf(point).orElse(Some(0)).map(id -> _))
    )

  private def selection: Option[RangeSelection] =
    editor.session.selection.collect { case range: RangeSelection => range }

  // -----------------------------------------------------------------------------------------
  // `--cull`: only the flows near the viewport are visible
  // -----------------------------------------------------------------------------------------

  // Prism visits every node of the scene on each frame, however small the dirty region: with all
  // flows visible, painting grows with the document. An invisible node is left at the first check.
  // Layout still covers every flow; only the render thread is spared. `shown` (above) holds the
  // flows made visible here.

  /** The index of the flow at a y of the content: the last one that starts at or above it. */
  private def indexAtY(y: Double): Int =
    var low  = 0
    var high = order.length - 1
    while low < high do
      val middle = (low + high + 1) / 2
      if offsetOf(views(order(middle)))._2 <= y then low = middle else high = middle - 1
    low

  private def cullToViewport(): Unit =
    if cull && order.nonEmpty then
      val (top, bottom) = visibleBand
      val screen        = bottom - top
      val from          = indexAtY(top - screen)
      val to            = indexAtY(bottom + screen)
      val wanted        = (from to to).iterator.map(order).toSet
      shown.filterInPlace { id =>
        val keep = wanted.contains(id)
        if !keep then views.get(id).foreach(_.flow.setVisible(false))
        keep
      }
      wanted.foreach { id =>
        if shown.add(id) then views.get(id).foreach(_.flow.setVisible(true))
      }

  /** How many flows are visible, for `--bench`. */
  def visibleFlows: Int = blocks.getChildren.asScala.count(_.isVisible)

  /** Whether this region is as tall as its paragraphs, for `--check`. */
  def heightMatches: Boolean = math.abs(getHeight - blocks.getHeight) < 1.0

  /** The flows the viewport shows, for `--check`: how many, how many of them are hidden, and how
    * many have no height.
    */
  def viewportFlows: (Int, Int, Int) =
    if order.isEmpty then (0, 0, 0)
    else
      val (top, bottom) = visibleBand
      val flows         = (indexAtY(top) to indexAtY(bottom)).map(i => views(order(i)).flow)
      (flows.length, flows.count(!_.isVisible), flows.count(_.getHeight <= 0))

  private var viewportNode: Node | Null = null

  /** The part of this region the viewport shows, in this region's coordinates: taken from where the
    * scroll pane has put it, not computed from `vvalue`, whose mapping is the skin's business.
    */
  private def visibleBand: (Double, Double) =
    val pane = scrollPane
    if pane == null then (0, getHeight)
    else
      if viewportNode == null then viewportNode = pane.lookup(".viewport")
      val viewport = Option(viewportNode).getOrElse(pane)
      val shown    = Option(sceneToLocal(viewport.localToScene(viewport.getLayoutBounds)))
      shown.map(bounds => (bounds.getMinY, bounds.getMaxY)).getOrElse((0, getHeight))

  private def drawOverlay(): Unit =
    val selectionElements = Vector.newBuilder[PathElement]
    var caretElements     = Vector.empty[PathElement]
    selection.foreach { range =>
      composition match
        case Some(c) =>
          views.get(c.block).foreach { view =>
            val (dx, dy) = offsetOf(view)
            caretElements =
              ParagraphView.translate(view.caretShape(c.at + c.caret, atLineEnd = false), dx, dy)
          }
        case None =>
          if !range.isCollapsed then
            val (start, end) = range.ordered(document)
            (locate(start), locate(end)) match
              case (Some((from, fromIndex)), Some((to, toIndex))) =>
                val (top, bottom) = visibleBand
                val first         = position(from)
                val last          = position(to)
                // Only the part near the viewport: a selection of 10,000 paragraphs draws a few.
                val near =
                  math.max(first, indexAtY(top - 200)) to math.min(last, indexAtY(bottom + 200))
                near.foreach { i =>
                  val view     = views(order(i))
                  val (dx, dy) = offsetOf(view)
                  val a        = if i == first then fromIndex else 0
                  val b        = if i == last then toIndex else view.length
                  selectionElements ++= ParagraphView.translate(view.rangeShape(a, b), dx, dy)
                }
              case _ => ()
          locate(range.focus).foreach { (block, index) =>
            val view     = views(block)
            val (dx, dy) = offsetOf(view)
            caretElements = ParagraphView.translate(view.caretShape(index, caretAtLineEnd), dx, dy)
          }
    }
    selectionPath.getElements.setAll(selectionElements.result()*)
    caretPath.getElements.setAll(caretElements*)
    caretPath.setOpacity(1)
    restartBlink()
    if revealCaret then
      revealCaret = false
      // In the same layout pass: the scroll pane has sized this region already.
      scrollCaretIntoView()

  private def scrollCaretIntoView(): Unit =
    val pane = scrollPane
    if pane != null && !caretPath.getElements.isEmpty then
      val bounds        = caretPath.getBoundsInParent
      val (top, bottom) = visibleBand
      val viewport      = bottom - top
      val range         = getHeight - viewport
      if range > 0 then
        val offset = top
        val margin = 24.0
        val next   =
          if bounds.getMinY < offset then bounds.getMinY - margin
          else if bounds.getMaxY > offset + viewport then bounds.getMaxY - viewport + margin
          else offset
        if next != offset then pane.setVvalue(math.max(0, math.min(1, next / range)))

  private val blinker: Timeline =
    val timeline = new Timeline(
      new KeyFrame(
        Duration.millis(530),
        (_: ActionEvent) => caretPath.setOpacity(if caretPath.getOpacity > 0 then 0 else 1)
      )
    )
    timeline.setCycleCount(javafx.animation.Animation.INDEFINITE)
    timeline

  private def restartBlink(): Unit =
    if blink then
      blinker.stop()
      blinker.playFromStart()

  // -----------------------------------------------------------------------------------------
  // Selection and caret movement
  // -----------------------------------------------------------------------------------------

  private def moveTo(block: NodeId, index: Int, extend: Boolean, atLineEnd: Boolean = false): Unit =
    val point  = views(block).pointAt(index)
    val anchor = if extend then selection.map(_.anchor).getOrElse(point) else point
    caretAtLineEnd = atLineEnd
    probe.begin("caret")
    revealCaret = true
    editor.select(anchor, point)
    requestLayout()

  private def focusLocation: Option[(NodeId, Int)] = selection.flatMap(range => locate(range.focus))

  private def neighbour(block: NodeId, delta: Int): Option[NodeId] =
    order.lift(position(block) + delta)

  private def moveHorizontal(forward: Boolean, extend: Boolean): Unit =
    stickyX = None
    selection match
      case Some(range) if !range.isCollapsed && !extend =>
        val (start, end) = range.ordered(document)
        locate(if forward then end else start).foreach((block, index) =>
          moveTo(block, index, extend = false)
        )
      case _ =>
        focusLocation.foreach { (block, index) =>
          val view = views(block)
          if forward then
            if index < view.length then
              val next = UnicodeTextBoundaries.nextGraphemeBoundary(view.plainText, index)
              moveTo(block, next.getOrElse(view.length), extend)
            else neighbour(block, 1).foreach(next => moveTo(next, 0, extend))
          else if index > 0 then
            val previous = UnicodeTextBoundaries.previousGraphemeBoundary(view.plainText, index)
            moveTo(block, previous.getOrElse(0), extend)
          else
            neighbour(block, -1).foreach(previous =>
              moveTo(previous, views(previous).length, extend)
            )
        }

  /** Up and down by visual line, keeping the column the first of a run of vertical moves started
    * in.
    */
  private def moveVertical(down: Boolean, extend: Boolean): Unit =
    focusLocation.foreach { (block, index) =>
      val view      = views(block)
      val (x, _, _) = ParagraphView.caretBox(view.caretShape(index, caretAtLineEnd))
      val column    = stickyX.getOrElse(x)
      val lines     = view.lines
      val target    = view.lineAt(index, caretAtLineEnd) + (if down then 1 else -1)
      def middle(line: javafx.scene.text.TextLineInfo): Double =
        line.bounds.getMinY + line.bounds.getHeight / 2
      if target >= 0 && target < lines.length then
        val (at, atEnd) = view.hit(column, middle(lines(target)))
        moveTo(block, at, extend, atEnd)
      else
        neighbour(block, if down then 1 else -1) match
          case Some(next) =>
            val nextView  = views(next)
            val nextLines = nextView.lines
            val y         = if nextLines.isEmpty then 1.0
            else middle(if down then nextLines.head else nextLines.last)
            val (at, atEnd) = nextView.hit(column, y)
            moveTo(next, at, extend, atEnd)
          case None => moveTo(block, if down then view.length else 0, extend)
      stickyX = Some(column)
    }

  /** Home and End of the visual line. End of a wrapped line stays on it, after its last space. */
  private def moveLineEdge(toEnd: Boolean, extend: Boolean): Unit =
    stickyX = None
    focusLocation.foreach { (block, index) =>
      val view  = views(block)
      val lines = view.lines
      if lines.isEmpty then moveTo(block, 0, extend)
      else
        val line = lines(view.lineAt(index, caretAtLineEnd))
        if toEnd then moveTo(block, line.end, extend, atLineEnd = line.end < view.length)
        else moveTo(block, line.start, extend)
    }

  private def moveDocumentEdge(toEnd: Boolean, extend: Boolean): Unit =
    stickyX = None
    (if toEnd then order.lastOption else order.headOption).foreach { block =>
      moveTo(block, if toEnd then views(block).length else 0, extend)
    }

  private def movePage(down: Boolean, extend: Boolean): Unit =
    val pane = scrollPane
    if pane != null then
      focusLocation.foreach { (block, index) =>
        val view             = views(block)
        val (dx, dy)         = offsetOf(view)
        val (x, top, bottom) = ParagraphView.caretBox(view.caretShape(index, caretAtLineEnd))
        val page             = pane.getViewportBounds.getHeight * 0.9
        val y                = dy + (top + bottom) / 2 + (if down then page else -page)
        hitContent(dx + x, y).foreach((target, at, atEnd) => moveTo(target, at, extend, atEnd))
      }

  def selectAll(): Unit =
    (order.headOption, order.lastOption) match
      case (Some(first), Some(last)) =>
        probe.begin("caret")
        editor.select(views(first).pointAt(0), views(last).pointAt(views(last).length))
        requestLayout()
      case _ => ()

  /** The block, the insertion index and the line-end flag at a point of the content. */
  private def hitContent(x: Double, y: Double): Option[(NodeId, Int, Boolean)] =
    if order.isEmpty then None
    else
      val low         = indexAtY(y)
      val view        = views(order(low))
      val (dx, dy)    = offsetOf(view)
      val localY      = math.max(0.0, math.min(view.flow.getHeight - 1.0, y - dy))
      val (at, atEnd) = view.hit(x - dx, localY)
      Some((order(low), at, atEnd))

  /** A point on the first line of the paragraph in the middle of the viewport, in scene
    * coordinates, and that paragraph's index, for `--check`.
    */
  def clickTarget: (Int, Point2D) =
    val (top, bottom) = visibleBand
    val index         = indexAtY((top + bottom) / 2)
    val (dx, dy)      = offsetOf(views(order(index)))
    (index, localToScene(dx + 40, dy + 6))

  /** The caret's box in scene coordinates, when it is drawn inside the viewport, for `--check`. */
  def caretInView: Option[Bounds] =
    val (top, bottom) = visibleBand
    val box           = caretPath.getBoundsInParent
    Option.when(
      !caretPath.getElements.isEmpty && box.getMinY >= top - 1 && box.getMaxY <= bottom + 1
    )(
      overlay.localToScene(box)
    )

  /** Puts the caret into a paragraph, for `--bench`. */
  def placeCaret(blockIndex: Int, index: Int): Unit =
    order.lift(blockIndex).foreach(block => moveTo(block, index, extend = false))

  // -----------------------------------------------------------------------------------------
  // Input
  // -----------------------------------------------------------------------------------------

  private def perform(kind: String, intent: InputIntent): Boolean =
    stickyX = None
    caretAtLineEnd = false
    revealCaret = true
    probe.begin(kind)
    val done = editor.perform(intent)
    requestLayout()
    done

  addEventHandler(
    MouseEvent.MOUSE_PRESSED,
    (event: MouseEvent) =>
      requestFocus()
      if composition.isEmpty then
        stickyX = None
        hitContent(event.getX, event.getY).foreach { (block, index, atEnd) =>
          val point = views(block).pointAt(index)
          caretAtLineEnd = atEnd
          val anchor = if event.isShiftDown then selection.map(_.anchor).getOrElse(point) else point
          dragAnchor = Some(anchor)
          probe.begin("caret")
          editor.select(anchor, point)
          requestLayout()
        }
      event.consume()
  )

  addEventHandler(
    MouseEvent.MOUSE_DRAGGED,
    (event: MouseEvent) =>
      dragAnchor.foreach { anchor =>
        hitContent(event.getX, event.getY).foreach { (block, index, atEnd) =>
          caretAtLineEnd = atEnd
          editor.select(anchor, views(block).pointAt(index))
          requestLayout()
        }
      }
      event.consume()
  )

  addEventHandler(MouseEvent.MOUSE_RELEASED, (_: MouseEvent) => dragAnchor = None)

  addEventHandler(
    KeyEvent.KEY_PRESSED,
    (event: KeyEvent) =>
      // While an input method composes, the keys are its own.
      if composition.isEmpty then
        val shortcut = event.isShortcutDown
        val shift    = event.isShiftDown
        val handled  = event.getCode match
          case KeyCode.LEFT             => moveHorizontal(forward = false, shift); true
          case KeyCode.RIGHT            => moveHorizontal(forward = true, shift); true
          case KeyCode.UP               => moveVertical(down = false, shift); true
          case KeyCode.DOWN             => moveVertical(down = true, shift); true
          case KeyCode.HOME if shortcut => moveDocumentEdge(toEnd = false, shift); true
          case KeyCode.END if shortcut  => moveDocumentEdge(toEnd = true, shift); true
          case KeyCode.HOME             => moveLineEdge(toEnd = false, shift); true
          case KeyCode.END              => moveLineEdge(toEnd = true, shift); true
          case KeyCode.PAGE_UP          => movePage(down = false, shift); true
          case KeyCode.PAGE_DOWN        => movePage(down = true, shift); true
          case KeyCode.BACK_SPACE       =>
            perform("backspace", InputIntent.Delete(Direction.Backward, Granularity.Character))
            true
          case KeyCode.DELETE =>
            perform("delete", InputIntent.Delete(Direction.Forward, Granularity.Character))
            true
          case KeyCode.ENTER =>
            perform("enter", InputIntent.InsertParagraph)
            true
          case KeyCode.B if shortcut =>
            perform("format", InputIntent.Format(NativeFormat.Bold)); true
          case KeyCode.I if shortcut =>
            perform("format", InputIntent.Format(NativeFormat.Italic)); true
          case KeyCode.Z if shortcut && shift =>
            perform("history", InputIntent.History(HistoryDirection.Redo)); true
          case KeyCode.Z if shortcut =>
            perform("history", InputIntent.History(HistoryDirection.Undo)); true
          case KeyCode.Y if shortcut =>
            perform("history", InputIntent.History(HistoryDirection.Redo)); true
          case KeyCode.A if shortcut => selectAll(); true
          case _                     => false
        if handled then event.consume()
  )

  addEventHandler(
    KeyEvent.KEY_TYPED,
    (event: KeyEvent) =>
      val character = event.getCharacter
      // AltGr arrives as Ctrl+Alt on Windows; Ctrl or Alt alone is a shortcut, not text.
      val text = character.nonEmpty && character != KeyEvent.CHAR_UNDEFINED &&
        character.forall(c => c >= ' ' && c != '\u007f') &&
        !(event.isControlDown ^ event.isAltDown) && !event.isMetaDown
      if composition.isEmpty && text then
        perform("typing", InputIntent.InsertText(character))
        event.consume()
  )

  // -----------------------------------------------------------------------------------------
  // Input methods: Windows IME, and whatever else composes text before it is committed
  // -----------------------------------------------------------------------------------------

  setInputMethodRequests(new InputMethodRequests {
    override def getTextLocation(offset: Int): Point2D =
      val box = caretPath.getBoundsInParent
      Option(overlay.localToScreen(box.getMinX, box.getMaxY)).getOrElse(new Point2D(0, 0))
    override def getLocationOffset(x: Int, y: Int): Int = 0
    override def cancelLatestCommittedText(): Unit      = ()
    override def getSelectedText: String                = ""
  })

  setOnInputMethodTextChanged((event: InputMethodEvent) =>
    val committed = event.getCommitted
    val composed  = event.getComposed.asScala.map(_.getText).mkString
    if committed.nonEmpty then
      val open = composition
      composition = None
      perform("ime-commit", InputIntent.InsertText(committed))
      if open.nonEmpty then editor.history.endGroup()
      open.foreach(c => syncView(document, c.block))
    if composed.nonEmpty then
      probe.begin("ime-compose")
      if composition.isEmpty then startComposition()
      composition = composition.map(_.copy(text = composed, caret = event.getCaretPosition))
      probe.viewStarted()
      composition.foreach(c => syncView(document, c.block))
      probe.viewFinished()
      requestLayout()
    else if composition.nonEmpty then
      val open = composition
      composition = None
      editor.history.endGroup()
      open.foreach(c => syncView(document, c.block))
      requestLayout()
    event.consume()
  )

  /** Opens a composition at the caret. A selection goes first, as typing would replace it; the
    * composition is one undo step, as `HistoryBindings.groupCompositions` makes it in the browser.
    */
  private def startComposition(): Unit =
    if selection.exists(!_.isCollapsed) then
      perform("ime-start", InputIntent.Delete(Direction.Backward, Granularity.Selection)): Unit
    focusLocation.foreach { (block, index) =>
      val session =
        CompositionSession.start(document, editor.session.selection, editor.session.state.revision)
      editor.history.beginGroup(Some(s"Texteingabe ${session.id}"))
      composition = Some(Composition(block, index, "", 0, session))
    }

  /** The composition, for the status line. */
  def composing: Option[String] = composition.map(_.text)
