package ember.editor.browser

import ember.editor.core.*
import ember.editor.input.*
import ember.editor.ui.ProjectedView
import org.scalajs.dom

import scala.scalajs.js

/** The browser side of §11: read the native selection, write the model's, and never loop.
  *
  * ==The two directions are not symmetric==
  *
  * Reading is nearly free and always allowed: `selectionchange` reports where the user went, and
  * §11 lets arrow navigation run natively and imports the result. Writing is the dangerous half. It
  * can move a caret out from under someone, steal focus, and -- worst -- trigger the very event
  * that made it happen. So every write passes [[SelectionWriteGate]] first, and every write records
  * what it wrote.
  *
  * ==How the loop is broken==
  *
  * §15.2: "eigene Selection-Schreibvorgaenge anhand Revision und tatsaechlichem Wert erkennen."
  * Both halves matter. A synchronous flag does not work, because `selectionchange` is delivered
  * asynchronously, after the flag is long reset. A revision alone does not work either, because the
  * user can move the caret without the revision changing. So the port remembers the four DOM values
  * it last wrote together with the revision it wrote them for, and an event carrying exactly those
  * is its own echo.
  *
  * ==What it does not do==
  *
  * It does not focus anything, and it does not decide when a dialog gives focus back. That is
  * [[FocusController]], and keeping the two apart is what makes "write the selection but do not
  * take the focus" expressible at all.
  */
final class SelectionPort private (
    session: EditorSession,
    view: ProjectedView,
    val scope: BrowserScope,
    val positions: DomPositionMap
):

  private var lastWrite: Option[WrittenSelection] = None
  private var listeners                           = Vector.empty[(Long, Option[Selection] => Unit)]
  private var nextHandle                          = 0L
  private var nativeListener: js.Function1[dom.Event, Unit] = null
  private var disposedFlag                                  = false
  private var ownWrites: Subscription                       = Subscription.cancelled

  def isDisposed: Boolean = disposedFlag

  // -----------------------------------------------------------------------------------------
  // Lesen
  // -----------------------------------------------------------------------------------------

  /** The native selection as a model selection, or why it is not one. */
  def read(): SelectionReading =
    scope.selection match
      case None         => SelectionReading.Absent
      case Some(native) =>
        val anchor = Option(native.anchorNode)
        val focus  = Option(native.focusNode)
        (anchor, focus) match
          case (Some(anchorNode), Some(focusNode)) =>
            if !scope.contains(anchorNode) || !scope.contains(focusNode) then
              SelectionReading.Outside
            else
              val document = session.document
              // §15.2s Event-Ownership. Drei Fragen, nicht eine: "Composed Event-Target, aktives
              // Element und tatsaechlich betroffener Editing-Host muessen zusammenpassen."
              //
              // Das aktive Element steht zuerst, und ein Firefox-Lauf hat gezeigt warum: waehrend
              // ein natives Feld in einem Atom den Fokus hat, setzt Firefox die Dokumentauswahl
              // an den Anfang des Editing-Hosts. Der Anker liegt dann voellig woanders als der
              // Benutzer, und eine Pruefung nur der Endpunkte haette den Caret an den
              // Dokumentanfang importiert.
              val foreign = scope.activeElement
                .flatMap(active => positions.atomAround(active, document))
                .orElse(positions.atomAround(anchorNode, document))
                .orElse(positions.atomAround(focusNode, document))

              if foreign.isDefined then SelectionReading.Foreign(foreign.get)
              else if native.rangeCount > 1 then cellRanges(native, document)
              else mapBoth(anchorNode, native.anchorOffset, focusNode, native.focusOffset, document)
          case _ => SelectionReading.Absent

  /** Firefox selects table cells dragged over as one range a cell, each around its cell's element,
    * in no promised order (D-WL105). Read as the range from the start of the cell that comes first
    * in the document to the end of the one that comes last: the corners of the rectangle the cells
    * fill, which a table selection takes.
    */
  private def cellRanges(native: dom.Selection, document: DocumentRead): SelectionReading =
    def around(range: dom.Range): Option[dom.Node] =
      Option
        .when(
          (range.startContainer eq range.endContainer) && range.endOffset == range.startOffset + 1 &&
            range.startOffset < range.startContainer.childNodes.length
        )(range.startContainer.childNodes(range.startOffset))
        .filter(_.nodeType == dom.Node.ELEMENT_NODE)
    // Whether a DOM position comes before another.
    def before(a: (dom.Node, Int), b: (dom.Node, Int)): Boolean =
      val at = b._1.ownerDocument.createRange()
      at.setStart(b._1, b._2)
      at.asInstanceOf[js.Dynamic].comparePoint(a._1, a._2).asInstanceOf[Int] < 0
    val ranges = (0 until native.rangeCount).map(native.getRangeAt)
    val starts = ranges.map(range =>
      around(range).fold((range.startContainer, range.startOffset))(cell => (cell, 0))
    )
    val ends = ranges.map(range =>
      around(range).fold((range.endContainer, range.endOffset))(cell =>
        (cell, cell.childNodes.length)
      )
    )
    val (anchorNode, anchorOffset) = starts.reduce((x, y) => if before(y, x) then y else x)
    val (focusNode, focusOffset)   = ends.reduce((x, y) => if before(x, y) then y else x)
    if !scope.contains(anchorNode) || !scope.contains(focusNode) then SelectionReading.Outside
    else mapBoth(anchorNode, anchorOffset, focusNode, focusOffset, document)

  private def mapBoth(
      anchorNode: dom.Node,
      anchorOffset: Int,
      focusNode: dom.Node,
      focusOffset: Int,
      document: DocumentRead
  ): SelectionReading =
    val mapped =
      for
        anchorPoint <- positions.toPoint(DomPosition(anchorNode, anchorOffset), document)
        focusPoint  <- positions.toPoint(DomPosition(focusNode, focusOffset), document)
      yield RangeSelection(anchorPoint, focusPoint)

    mapped match
      case Right(selection) => SelectionReading.Mapped(selection)
      case Left(problem)    => SelectionReading.Unmappable(problem)

  /** Reads and commits, if there is something to commit.
    *
    * A selection-only transaction, marked so the history does not record it: §14 keeps the
    * selection '''with''' a document snapshot, and a caret move is not a step to undo.
    */
  def importNative(): SelectionReading =
    val reading = read()
    reading match
      case SelectionReading.Mapped(selection) if session.selection.contains(selection) => reading
      case SelectionReading.Mapped(selection)                                          =>
        session.update(SelectionPort.importMeta)(_.select(selection): Unit) match
          case Right(_) => announce(Some(selection))
          case Left(_)  =>
            // A selection the core rejects is not a reason to fight the browser: the user is
            // standing somewhere the document cannot express, and P22 decides what that means.
            ()
        reading
      case other => other

  // -----------------------------------------------------------------------------------------
  // Schreiben
  // -----------------------------------------------------------------------------------------

  /** Writes the session's current selection into the DOM. */
  def sync(intent: WriteIntent = WriteIntent.FollowFocus): SelectionWrite =
    write(session.selection, intent)

  /** Writes a selection into the DOM, or says why it did not. */
  def write(
      selection: Option[Selection],
      intent: WriteIntent = WriteIntent.FollowFocus
  ): SelectionWrite =
    SelectionWriteGate.decide(
      view.projectedRevision,
      session.state.revision,
      scope.focusWithin,
      intent,
      scope.capability
    ) match
      case Some(reason) => SelectionWrite.Skipped(reason)
      case None         =>
        selection match
          case None                        => SelectionWrite.Skipped(SkipReason.NoSelection)
          case Some(range: RangeSelection) => writePoints(shown(range.anchor), shown(range.focus))
          case Some(nodes: NodeSelection)  => writeNodes(nodes)
          case Some(other)                 =>
            // A foreign selection kind (§11 keeps the contract open). It has a mapper in the
            // core, and the module that owns it may say how the browser should see it --
            // inventing a representation here would put the caret somewhere its owner never
            // meant.
            representations.view.flatMap((_, represent) => represent(other)).headOption match
              case Some((anchor, focus)) => writePoints(anchor, focus)
              case None                  => SelectionWrite.Skipped(SkipReason.NoSelection)

  private var representations = Vector.empty[(Long, Selection => Option[(Point, Point)])]
  private var presenters      = Vector.empty[(Long, Point => Point)]

  /** Teaches the port where the browser shows a point the view does not show (WL8, D-WL200): a
    * point in text that a display of the review hides is written beside it, where the caret can be
    * seen. The model keeps its point; what the port writes it recognises as its own echo.
    */
  def present(presenter: Point => Point): Subscription =
    if disposedFlag then Subscription.cancelled
    else
      nextHandle += 1
      val handle = nextHandle
      presenters = presenters :+ (handle, presenter)
      Subscription(() => presenters = presenters.filterNot(_._1 == handle))

  private def shown(point: Point): Point =
    presenters.foldLeft(point)((at, entry) => entry._2(at))

  /** Teaches the port how a foreign selection kind looks as a native range.
    *
    * A table's cell rectangle is the example: the browser has no rectangles, so the table module
    * writes the range from its anchor cell to its focus cell. What the port writes, it recognises
    * as its own echo, so the model keeps the rectangle rather than importing the range back over
    * it.
    */
  def represent(representation: Selection => Option[(Point, Point)]): Subscription =
    if disposedFlag then Subscription.cancelled
    else
      nextHandle += 1
      val handle = nextHandle
      representations = representations :+ (handle, representation)
      Subscription(() => representations = representations.filterNot(_._1 == handle))

  private def writePoints(anchor: Point, focus: Point): SelectionWrite =
    val document = session.document
    (positions.toDom(anchor, document), positions.toDom(focus, document)) match
      case (Left(problem), _)                => SelectionWrite.Failed(problem)
      case (_, Left(problem))                => SelectionWrite.Failed(problem)
      case (Right(anchorAt), Right(focusAt)) =>
        scope.selection match
          case None         => SelectionWrite.Skipped(SkipReason.Unsupported)
          case Some(native) =>
            if matches(native, anchorAt, focusAt) then
              // What the DOM shows is this revision's selection too, so a later echo of it is ours:
              // else a node selection the DOM still shows comes back as a range after the next
              // edit, and a picture is no longer selected (WL9, F-WL9-1).
              lastWrite = Some(
                WrittenSelection(
                  anchorAt.node,
                  anchorAt.offset,
                  focusAt.node,
                  focusAt.offset,
                  session.state.revision
                )
              )
              SelectionWrite.Skipped(SkipReason.AlreadyThere)
            else
              // `collapse` then `extend`, not two ranges: this is the pair that keeps anchor and
              // focus apart, so a backward selection stays backward and the next arrow key moves
              // the end the user was moving (§11, §17.7).
              native.collapse(anchorAt.node, anchorAt.offset)
              if anchorAt != focusAt then native.extend(focusAt.node, focusAt.offset)
              lastWrite = Some(
                WrittenSelection(
                  anchorAt.node,
                  anchorAt.offset,
                  focusAt.node,
                  focusAt.offset,
                  session.state.revision
                )
              )
              SelectionWrite.Written

  /** A node selection as the span that covers it.
    *
    * §11 keeps `NodeSelection` as its own kind because it '''is''' one -- several selected images
    * are not a text range. The browser has no such concept, so what it gets is the range from
    * before the first node to after the last, in document order. Reading it back gives a range, not
    * the node set; the model keeps the node set, and that asymmetry is the honest one.
    */
  private def writeNodes(selection: NodeSelection): SelectionWrite =
    val document = session.document
    val bounds   = selection.nodes.toVector.flatMap { id =>
      document.parentOf(id).flatMap { parent =>
        document.node(parent) match
          case Some(element: ElementNode) =>
            val index = element.children.indexOf(id)
            Option.when(index >= 0)(
              (Point.childrenBefore(parent, index), Point.childrenAfter(parent, index + 1))
            )
          case _ => None
      }
    }

    if bounds.isEmpty then SelectionWrite.Skipped(SkipReason.NoSelection)
    else
      val first = bounds.map(_._1).minBy(identity)(using pointOrder(document))
      val last  = bounds.map(_._2).maxBy(identity)(using pointOrder(document))
      writePoints(first, last)

  private def pointOrder(document: DocumentRead): Ordering[Point] =
    (left, right) => document.comparePoints(left, right)

  private def matches(native: dom.Selection, anchor: DomPosition, focus: DomPosition): Boolean =
    (Option(native.anchorNode).exists(_ eq anchor.node)) && native.anchorOffset == anchor.offset &&
      (Option(native.focusNode).exists(_ eq focus.node)) && native.focusOffset == focus.offset

  // -----------------------------------------------------------------------------------------
  // Beobachten
  // -----------------------------------------------------------------------------------------

  /** Starts listening for `selectionchange` on this host's own document.
    *
    * The event has no target inside the host -- it fires on the document -- so the filtering
    * happens here: anything anchored outside is somebody else's selection and is left alone.
    */
  def attach(): Unit =
    if !disposedFlag && nativeListener == null then
      val handler: js.Function1[dom.Event, Unit] = _ => onNativeChange()
      nativeListener = handler
      scope.ownerDocument.addEventListener("selectionchange", handler)
      ownWrites = view.onOwnWrite(before => if before then keepSelection() else restoreSelection())

  // The view is about to write on its own (ProjectedView.onOwnWrite): what the DOM shows now goes
  // into the document first, so that nothing the user did is lost to the write.
  private def keepSelection(): Unit = if scope.focusWithin then importPendingNative()

  // And after: the document's selection back into the DOM, where the write may have moved it.
  private def restoreSelection(): Unit =
    if scope.focusWithin then write(session.selection, WriteIntent.Explicit): Unit

  /** Called for every native selection change in this document. */
  private def onNativeChange(): Unit = importPendingNative()

  /** Captures navigation that has not delivered selectionchange yet. Our own DOM representation
    * must not replace a model NodeSelection with a generic range.
    */
  def importPendingNative(): Unit =
    if !disposedFlag && !isOwnEcho then importNative(): Unit

  /** Whether the current DOM selection is exactly what this port last wrote (§15.2). */
  private def isOwnEcho: Boolean =
    (scope.selection, lastWrite) match
      case (Some(native), Some(written)) =>
        written.revision == session.state.revision &&
        Option(native.anchorNode).exists(_ eq written.anchorNode) &&
        native.anchorOffset == written.anchorOffset &&
        Option(native.focusNode).exists(_ eq written.focusNode) &&
        native.focusOffset == written.focusOffset
      case _ => false

  /** Notified after a native selection was imported into the session. */
  def onImport(listener: Option[Selection] => Unit): Subscription =
    if disposedFlag then Subscription.cancelled
    else
      nextHandle += 1
      val handle = nextHandle
      listeners = listeners :+ (handle, listener)
      Subscription(() => listeners = listeners.filterNot(_._1 == handle))

  private def announce(selection: Option[Selection]): Unit =
    listeners.foreach { (_, listener) =>
      try listener(selection)
      catch case _: Throwable => ()
    }

  def dispose(): Unit =
    if !disposedFlag then
      disposedFlag = true
      if nativeListener != null then
        scope.ownerDocument.removeEventListener("selectionchange", nativeListener)
        nativeListener = null
      ownWrites.dispose()
      listeners = Vector.empty
      lastWrite = None

object SelectionPort:

  /** A selection change is not a document change and not an undo step (§14). */
  val importMeta: TransactionMeta =
    TransactionMeta(
      origin = Origin.User,
      label = Some("selectionchange"),
      history = Some(HistoryPolicy.Ignore)
    )

  def attachTo(session: EditorSession, view: ProjectedView, host: dom.Element): SelectionPort =
    val scope = BrowserScope.of(host)
    val port  = new SelectionPort(session, view, scope, new DomPositionMap(view, scope))
    port.attach()
    port

  /** Without the native listener. For a caller that drives the port itself, and for tests. */
  def detached(session: EditorSession, view: ProjectedView, host: dom.Element): SelectionPort =
    val scope = BrowserScope.of(host)
    new SelectionPort(session, view, scope, new DomPositionMap(view, scope))
