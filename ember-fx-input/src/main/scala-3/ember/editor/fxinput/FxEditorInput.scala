package ember.editor.fxinput

import ember.editor.input.*
import ember.editor.clipboard.*
import ember.editor.core.*
import ember.editor.fx.*
import ember.editor.history.History
import ember.editor.inputsupport.*
import javafx.beans.value.ChangeListener
import javafx.event.EventHandler
import javafx.geometry.Point2D
import javafx.scene.{Node, Scene}
import javafx.scene.input.*

import java.io.File
import scala.jdk.CollectionConverters.*

/** Files dropped on the editor, at a model point. The application decides what they become (an
  * image upload, an attachment), as `ClipboardFileIntent` lets it in the browser.
  */
final case class FxFileDrop(files: Vector[File], at: Point)

/** Whether an input-method composition runs, for the session's commit rule: while one runs, a
  * change that is not the composition's is refused (`CompositionGate`, §15.3). Create it before the
  * session, put [[rule]] into its `preCommitRules`, and hand it to the input.
  */
final class FxCompositionGate:

  private var current: Option[Long] = None

  /** The running composition's number. */
  def running: Option[Long] = current

  private[fxinput] def set(value: Option[Long]): Unit = current = value

  val rule: PreCommitRule = CompositionGate.rule(() => current)

/** How an [[FxEditorInput]] behaves.
  *
  * @param input
  *   intents to commands: typing, Enter, deletion, formats, history (`StandardInput.everything`)
  * @param keys
  *   shortcuts to commands (`StandardInput.everythingKeys`); add `StandardInput.tabIndentation` or
  *   `TableInput.tabNavigation` together with [[tabPolicy]] `IndentsUntilEscape`
  * @param history
  *   the session's history, for one undo step per composition
  * @param clipboard
  *   the codec for copy, cut, paste and drag and drop; without one they report an error
  * @param clipboardPort
  *   where copy writes and paste reads: the system clipboard
  * @param composition
  *   the gate whose rule is in the session's `preCommitRules`
  * @param files
  *   what dropped files become; without it, files are not accepted
  * @param shapes
  *   selections that are not ranges: a range dragged across table cells becomes a cell selection,
  *   and the caret keys move from one (`TableInput.cells`)
  * @param errors
  *   where refusals and failures are reported
  */
final case class FxInputOptions(
    input: InputBindings = StandardInput.everything,
    keys: ChordBindings = StandardInput.everythingKeys,
    tabPolicy: TabPolicy = TabPolicy.LeavesEditor,
    history: Option[History] = None,
    clipboard: Option[ClipboardCodec] = None,
    clipboardPort: ClipboardPort = FxClipboardPort.system,
    composition: FxCompositionGate = new FxCompositionGate(),
    files: Option[FxFileDrop => Either[ClipboardError, Unit]] = None,
    shapes: Vector[SelectionShape] = Vector(TableInput.cells),
    mode: EditorMode = EditorMode.Editable,
    errors: String => Unit = _ => ()
)

/** Keyboard, mouse, input methods, clipboard and drag and drop for a [[FxDocumentView]]: the JavaFX
  * counterpart of `ember-browser`'s `BrowserInputController` with `ember-clipboard`'s controllers.
  *
  * ==The same tables, the same order==
  *
  * A key press is a [[KeyChord]] first: shortcuts go through [[FxInputOptions.keys]], the tables
  * the browser uses (`ember-input-support`), and a command that answers `Pass` lets the next one
  * try. What no binding takes is the editor's own: caret motion ([[CaretMotion]]), deletion and
  * Enter as intents through [[FxInputOptions.input]], select all, the clipboard. Typed text arrives
  * as `KEY_TYPED` and becomes `InsertText`, as `beforeinput` does in the browser. Tab leaves the
  * editor unless [[FxInputOptions.tabPolicy]] says otherwise, and Escape then Tab always leaves
  * (§22).
  *
  * ==Input methods==
  *
  * A composition is shown inline in its text block ([[FxDocumentView.showComposition]]) and is not
  * in the document until the input method commits it; then it is one `InsertText`, and with a
  * history one undo step together with the selection it replaced. Leaving the editor commits it.
  *
  * ==Clipboard and drag and drop==
  *
  * Through `ember-clipboard-core`: copy writes Ember's JSON, HTML and plain text, paste reads the
  * best of them through the codec's validation, a cut deletes only after its write succeeded. A
  * drag inside the editor moves (one undo step); with Ctrl, to another editor or from outside, it
  * copies, and the source is never deleted by the receiver.
  *
  * On the JavaFX application thread only.
  */
final class FxEditorInput private (val view: FxDocumentView, val options: FxInputOptions):

  private val session  = view.session
  private val content  = view.content
  private val geometry = new FxCaretGeometry(view)

  private val compositionEvents: CompositionEvent => Unit =
    options.history.map(HistoryInput.compositionGroups).getOrElse(_ => ())

  private enum Outcome:
    case Handled, Passed
    case Rejected(error: String)

  private enum Grain:
    case Character, Word, Block

  /** A primary press: the range it selected, by what grain a drag extends it, and whether it was in
    * a selection, where it may start a drag and drop instead.
    */
  private final case class Press(start: Point, end: Point, grain: Grain, pendingDrag: Boolean)

  private final case class LocalDrag(selection: Selection, revision: Revision)

  private final case class Composing(
      block: NodeId,
      at: Int,
      text: String,
      caret: Int,
      started: CompositionSession
  )

  private var currentMode                      = options.mode
  private var disposedFlag                     = false
  private var escapeArmed                      = false
  private var goal: Option[Double]             = None
  private var press: Option[Press]             = None
  private var localDrag: Option[LocalDrag]     = None
  private var composition: Option[Composing]   = None
  private var committedOnLeave: Option[String] = None

  // -----------------------------------------------------------------------------------------
  // State
  // -----------------------------------------------------------------------------------------

  def mode: EditorMode = currentMode

  def mode_=(value: EditorMode): Unit =
    if value == EditorMode.ReadOnly && composition.nonEmpty then endComposition(None)
    currentMode = value
    if !view.isDisposed then view.editable = value != EditorMode.ReadOnly

  def isDisposed: Boolean = disposedFlag

  /** The text of the running composition, not yet in the document. */
  def composing: Option[String] = composition.map(_.text)

  private def live: Boolean = !disposedFlag && !view.isDisposed

  private def readOnly: Boolean = currentMode == EditorMode.ReadOnly

  private val readOnlyMessage = "The editor is read-only."

  private def report(message: String): Unit = options.errors(message)

  // -----------------------------------------------------------------------------------------
  // Intents and commands
  // -----------------------------------------------------------------------------------------

  /** Runs an intent through [[FxInputOptions.input]]; `false` when nothing took it. */
  def perform(intent: InputIntent): Boolean =
    if !live then false
    else if readOnly && intent.editsDocument then
      report(readOnlyMessage)
      false
    else
      run(options.input.resolveAll(intent)) match
        case Outcome.Handled =>
          edited()
          true
        case Outcome.Passed          => false
        case Outcome.Rejected(error) =>
          report(error)
          false

  private def run(
      candidates: Vector[EditorSession => Either[UpdateError, DispatchOutcome]]
  ): Outcome =
    var index           = 0
    var result: Outcome = Outcome.Passed
    while index < candidates.length && result == Outcome.Passed do
      candidates(index)(session) match
        case Right(outcome) if outcome.result == CommandResult.Handled => result = Outcome.Handled
        case Right(_)                                                  => ()
        case Left(error) => result = Outcome.Rejected(error.render)
      index += 1
    result

  /** After an edit the caret stands where the command put it, at the start of a wrapped line, and
    * in view.
    */
  private def edited(): Unit =
    goal = None
    view.caretAtLineEnd = false
    view.revealCaret()

  // -----------------------------------------------------------------------------------------
  // Keyboard
  // -----------------------------------------------------------------------------------------

  private val keyPressed: EventHandler[KeyEvent] = event =>
    // While an input method composes, the keys are its own.
    if live && composition.isEmpty then
      committedOnLeave = None
      if keyDown(FxKeyChords.of(event)) then event.consume()

  private val keyTyped: EventHandler[KeyEvent] = event =>
    if live && composition.isEmpty && FxKeyChords.isText(event) then
      if typed(event.getCharacter) then event.consume()

  /** Does what a chord does by the tables, without a key event in the view: a command surface that
    * has the focus hands over what it does not use itself (docs/RIBBON-PLAN.md, 9.3). Answers
    * whether a binding took it; the caret's keys are the view's own and are not taken.
    */
  def press(chord: KeyChord): Boolean =
    live && !readOnly && composition.isEmpty && KeyChord.isShortcutCandidate(chord) && {
      run(options.keys.resolveAll(chord)) match
        case Outcome.Handled =>
          edited()
          true
        case Outcome.Rejected(error) =>
          report(error)
          true
        case Outcome.Passed => false
    }

  /** A key press as a chord; `true` when the editor took it. */
  private[fxinput] def keyDown(chord: KeyChord): Boolean =
    if !KeyChord.isShortcutCandidate(chord) then
      // Plain text: it comes as `KEY_TYPED`.
      escapeArmed = false
      false
    else if chord.key == TabRule.TabKey && !TabRule.handlesTab(options.tabPolicy, escapeArmed) then
      // §22: no keyboard trap. The focus moves on, by JavaFX's traversal.
      escapeArmed = false
      false
    else
      escapeArmed = TabRule.arms(chord.key)
      val candidates = options.keys.resolveAll(chord)
      val bound      =
        if candidates.isEmpty then Outcome.Passed
        else if readOnly then Outcome.Rejected(readOnlyMessage)
        else run(candidates)
      bound match
        case Outcome.Handled =>
          edited()
          true
        case Outcome.Rejected(error) =>
          report(error)
          true
        case Outcome.Passed => builtIn(chord)

  /** Typed text; `true` when the editor took it. */
  private[fxinput] def typed(text: String): Boolean =
    if readOnly then report(readOnlyMessage)
    else perform(InputIntent.InsertText(text)): Unit
    true

  /** The keys no binding took that the editor answers itself. Navigation keys are always taken,
    * even at an edge: JavaFX would otherwise move the focus with them.
    */
  private def builtIn(chord: KeyChord): Boolean =
    val mac      = FxKeyChords.isMac
    val extend   = chord.shift
    val word     = if mac then chord.alt else chord.primary
    val onlyMain = chord.primary && !chord.shift && !chord.alt
    chord.key match
      case "ArrowLeft" =>
        move(
          if mac && chord.primary then CaretMove.LineStart
          else if word then CaretMove.WordBackward
          else CaretMove.CharacterBackward,
          extend
        )
        true
      case "ArrowRight" =>
        move(
          if mac && chord.primary then CaretMove.LineEnd
          else if word then CaretMove.WordForward
          else CaretMove.CharacterForward,
          extend
        )
        true
      case "ArrowUp" =>
        move(if mac && chord.primary then CaretMove.DocumentStart else CaretMove.LineUp, extend)
        true
      case "ArrowDown" =>
        move(if mac && chord.primary then CaretMove.DocumentEnd else CaretMove.LineDown, extend)
        true
      case "Home" =>
        move(if chord.primary then CaretMove.DocumentStart else CaretMove.LineStart, extend)
        true
      case "End" =>
        move(if chord.primary then CaretMove.DocumentEnd else CaretMove.LineEnd, extend)
        true
      case "PageUp" =>
        page(down = false, extend)
        true
      case "PageDown" =>
        page(down = true, extend)
        true
      case "Backspace" if mac || !chord.alt => delete(Direction.Backward, word)
      case "Delete" if !mac && chord.shift && !chord.primary && !chord.alt =>
        clipboardKey(cut())
      case "Delete" if mac || !chord.alt           => delete(Direction.Forward, word)
      case "Enter" if !chord.primary && !chord.alt =>
        if readOnly then report(readOnlyMessage)
        else
          perform(
            if chord.shift then InputIntent.InsertLineBreak else InputIntent.InsertParagraph
          ): Unit
        true
      case "Insert" if chord.primary && !chord.shift && !chord.alt => clipboardKey(copy())
      case "Insert" if chord.shift && !chord.primary && !chord.alt => clipboardKey(paste())
      case "a" if onlyMain                                         =>
        selectAll()
        true
      case "c" if onlyMain                                   => clipboardKey(copy())
      case "x" if onlyMain                                   => clipboardKey(cut())
      case "v" if onlyMain                                   => clipboardKey(paste())
      case "v" if chord.primary && chord.shift && !chord.alt => clipboardKey(pastePlainText())
      case _                                                 => false

  private def clipboardKey(result: Either[ClipboardError, Unit]): Boolean =
    result.left.foreach(error => report(error.message))
    true

  /** Backspace and Delete: a character, the selection, or with the word modifier a word. A word is
    * deleted by its intent if a binding takes it, and otherwise as a selection of the word.
    */
  private def delete(direction: Direction, word: Boolean): Boolean =
    if readOnly then report(readOnlyMessage)
    else
      val collapsed = currentRange.forall(_.isCollapsed)
      if !word || !collapsed then
        perform(
          InputIntent
            .Delete(direction, if collapsed then Granularity.Character else Granularity.Selection)
        ): Unit
      else if !perform(InputIntent.Delete(direction, Granularity.Word)) then
        focusPlace.foreach { from =>
          val by = if direction == Direction.Backward then CaretMove.WordBackward
          else CaretMove.WordForward
          val target = CaretMotion.move(geometry, from, by, None).place
          for
            anchor <- pointOf(from)
            focus  <- pointOf(target)
            if anchor != focus
          do
            select(anchor, focus)
            perform(InputIntent.Delete(direction, Granularity.Selection)): Unit
        }
    true

  // -----------------------------------------------------------------------------------------
  // Caret and selection
  // -----------------------------------------------------------------------------------------

  /** The selection as a range: a range itself, what a shape says another selection stands for, or
    * the range around a selected picture.
    */
  private def currentRange: Option[RangeSelection] =
    session.selection.flatMap(selection =>
      SelectionShape
        .represent(options.shapes, session.document, selection)
        .orElse(aroundAtom(selection))
    )

  // An atom selected as a node, as the browser shows it: the arrow keys go on from its sides.
  private def aroundAtom(selection: Selection): Option[RangeSelection] = selection match
    case nodes: NodeSelection if nodes.nodes.size == 1 =>
      val id = nodes.nodes.head
      for
        parent <- session.document.parentOf(id)
        if view.viewFor(id).isEmpty && view.positions.textBlockOf(id).isDefined
      yield
        val at = session.document.childrenOf(parent).indexOf(id)
        RangeSelection(Point.childrenBefore(parent, at), Point.childrenBefore(parent, at + 1))
    case _ => None

  private def focusPlace: Option[CaretPlace] =
    currentRange
      .flatMap(range => view.positions.locate(range.focus))
      .map(location => CaretPlace(location.block, location.index, view.caretAtLineEnd))

  private def pointOf(place: CaretPlace): Option[Point] =
    view.positions.pointAt(FxLocation(place.block, place.index))

  /** Selects a range; one the user extended may become a shape's own selection (cells). */
  private def select(anchor: Point, focus: Point, extended: Boolean = false): Unit =
    val range    = RangeSelection(anchor, focus)
    val selected =
      if extended then
        SelectionShape.promote(options.shapes, session.document, range).getOrElse(range)
      else range
    session.update(_.select(selected): Unit).left.foreach(error => report(error.render))

  /** Puts the caret at a place, or with `extend` the selection's focus. */
  private def place(target: CaretPlace, extend: Boolean): Unit =
    pointOf(target).foreach { focus =>
      val anchor = if extend then currentRange.map(_.anchor).getOrElse(focus) else focus
      view.caretAtLineEnd = target.atLineEnd
      select(anchor, focus, extended = extend)
      view.revealCaret()
    }

  /** A caret move; with `extend` the selection grows or shrinks. Up and down keep their column. */
  def move(by: CaretMove, extend: Boolean): Unit =
    if live then
      currentRange match
        case Some(range)
            if !range.isCollapsed && !extend &&
              (by == CaretMove.CharacterBackward || by == CaretMove.CharacterForward) =>
          // A selection collapses to the side the arrow points to.
          val (start, end) = range.ordered(session.document)
          val point        = if by == CaretMove.CharacterForward then end else start
          goal = None
          view.caretAtLineEnd = false
          select(point, point)
          view.revealCaret()
        case _ =>
          focusPlace match
            case Some(from) =>
              val vertical = by == CaretMove.LineUp || by == CaretMove.LineDown
              val result   = CaretMotion.move(geometry, from, by, if vertical then goal else None)
              goal = result.goal
              place(result.place, extend)
            case None =>
              goal = None
              geometry
                .edge(last = false)
                .foreach(block => place(CaretPlace(block, 0), extend = false))

  /** Page Up and Page Down: the caret a viewport further, and the view with it. */
  private def page(down: Boolean, extend: Boolean): Unit =
    focusPlace.foreach { from =>
      val shape = view.positions.caretShape(FxLocation(from.block, from.index), from.atLineEnd)
      FxPositionMap.caretBox(shape).foreach { (x, top, bottom) =>
        val band   = view.visibleBand
        val step   = band.height * 0.9 * (if down then 1 else -1)
        val column = goal.getOrElse(x)
        view.positions.hit(column, (top + bottom) / 2 + step).foreach { (location, atEnd) =>
          val range = content.getHeight - band.height
          if range > 0 then
            view.scrollPane.setVvalue(math.max(0, math.min(1, (band.top + step) / range)))
          place(CaretPlace(location.block, location.index, atEnd), extend)
        }
        goal = Some(column)
      }
    }

  /** Selects the whole body story, from the start of its first text block to the end of its last
    * ([[FxDocumentView.textBlocks]]): never into a note's text, which is another story (C-WL16).
    */
  def selectAll(): Unit =
    if live then
      for
        first <- geometry.edge(last = false)
        last  <- geometry.edge(last = true)
        start <- pointOf(CaretPlace(first, 0))
        end   <- pointOf(CaretPlace(last, geometry.text(last).length))
      do
        goal = None
        view.caretAtLineEnd = false
        select(start, end)

  // -----------------------------------------------------------------------------------------
  // Mouse
  // -----------------------------------------------------------------------------------------

  private val mousePressed: EventHandler[MouseEvent] = event =>
    if live && event.getButton == MouseButton.PRIMARY then
      content.requestFocus()
      pressAt(event.getX, event.getY, event.getClickCount, event.isShiftDown)
      event.consume()

  private val mouseDragged: EventHandler[MouseEvent] = event =>
    if live && event.isPrimaryButtonDown then
      dragTo(event.getX, event.getY)
      event.consume()

  private val mouseReleased: EventHandler[MouseEvent] = event =>
    if live && event.getButton == MouseButton.PRIMARY then
      release()
      event.consume()

  /** A primary press at a point of the content: one click places the caret (Shift extends the
    * selection), two select a word, three the text block. A single press inside the selection may
    * start a drag; it places the caret only when released without one.
    */
  private[fxinput] def pressAt(x: Double, y: Double, clicks: Int, shift: Boolean): Unit =
    // A click ends a composition as the input method would: what was composed stays.
    composition.foreach { open =>
      if open.text.nonEmpty then committedOnLeave = Some(open.text)
      endComposition(Some(open.text).filter(_.nonEmpty))
    }
    goal = None
    press = None
    view.positions.hit(x, y).foreach { (location, atEnd) =>
      view.positions.pointAt(location).foreach { point =>
        val text = geometry.text(location.block)
        if clicks >= 3 then rangePress(location.block, 0, text.length, Grain.Block)
        else if clicks == 2 then
          val (from, to) = CaretMotion.wordAt(text, location.index)
          rangePress(location.block, from, to, Grain.Word)
        else if !shift && inside(location) then
          press = Some(Press(point, point, Grain.Character, true))
        else
          view.caretAtLineEnd = atEnd
          val anchor = if shift then currentRange.map(_.anchor).getOrElse(point) else point
          select(anchor, point, extended = shift)
          press = Some(Press(anchor, anchor, Grain.Character, false))
      }
    }

  private def rangePress(block: NodeId, from: Int, to: Int, grain: Grain): Unit =
    for
      start <- pointOf(CaretPlace(block, from))
      end   <- pointOf(CaretPlace(block, to))
    do
      view.caretAtLineEnd = false
      select(start, end)
      press = Some(Press(start, end, grain, false))

  /** Extends the pressed selection to a point, by the grain of the press. */
  private[fxinput] def dragTo(x: Double, y: Double): Unit =
    press.filter(!_.pendingDrag).foreach { pressed =>
      view.positions.hit(x, y).foreach { (location, atEnd) =>
        val text     = geometry.text(location.block)
        val (lo, hi) = pressed.grain match
          case Grain.Character => (location.index, location.index)
          case Grain.Word      => CaretMotion.wordAt(text, location.index)
          case Grain.Block     => (0, text.length)
        for
          low  <- pointOf(CaretPlace(location.block, lo))
          high <- pointOf(CaretPlace(location.block, hi))
        do
          view.caretAtLineEnd = pressed.grain == Grain.Character && atEnd
          if before(low, pressed.start) then select(pressed.end, low, extended = true)
          else select(pressed.start, high, extended = true)
          view.revealCaret()
      }
    }

  private[fxinput] def release(): Unit =
    // A press in the selection that dragged nothing places the caret there after all.
    press.filter(_.pendingDrag).foreach(pressed => select(pressed.start, pressed.start))
    press = None

  private def before(a: Point, b: Point): Boolean =
    a != b && RangeSelection(a, b).ordered(session.document)._1 == a

  /** Whether a location is inside the selection, not at its edges. */
  private def inside(location: FxLocation): Boolean =
    currentRange.filter(!_.isCollapsed).exists { range =>
      val (start, end) = range.ordered(session.document)
      (
        view.positions.locate(start),
        view.positions.locate(end),
        view.textBlockIndex(location.block)
      ) match
        case (Some(from), Some(to), Some(at)) =>
          val first      = view.textBlockIndex(from.block).getOrElse(-1)
          val last       = view.textBlockIndex(to.block).getOrElse(-1)
          val afterStart = at > first || (at == first && location.index > from.index)
          val beforeEnd  = at < last || (at == last && location.index < to.index)
          afterStart && beforeEnd
        case _ => false
    }

  // -----------------------------------------------------------------------------------------
  // Clipboard
  // -----------------------------------------------------------------------------------------

  private def codec: Either[ClipboardError, ClipboardCodec] =
    options.clipboard.toRight(ClipboardError("No clipboard codec is configured."))

  /** Writes the selection to the clipboard: Ember's JSON, HTML and plain text. */
  def copy(): Either[ClipboardError, Unit] =
    codec.flatMap(new ClipboardService(session, _).copy()).flatMap(options.clipboardPort.write)

  /** Copies the selection and deletes it, but only once the clipboard has taken it. */
  def cut(): Either[ClipboardError, Unit] =
    if readOnly then Left(ClipboardError(readOnlyMessage))
    else
      codec.flatMap(new ClipboardService(session, _).cut(options.clipboardPort)).map(_ => edited())

  /** Pastes the best format the clipboard holds, validated by the codec. */
  def paste(): Either[ClipboardError, Unit] =
    if readOnly then Left(ClipboardError(readOnlyMessage))
    else
      for
        decoder <- codec
        data    <- options.clipboardPort.read()
        _       <- new ClipboardService(session, decoder).paste(data)
      yield edited()

  /** Pastes the clipboard's plain text only. */
  def pastePlainText(): Either[ClipboardError, Unit] =
    if readOnly then Left(ClipboardError(readOnlyMessage))
    else
      for
        decoder <- codec
        data    <- options.clipboardPort.read()
        text <- data.get(ClipboardMime.Text).toRight(ClipboardError("The clipboard holds no text."))
        _    <- new ClipboardService(session, decoder).paste(
          ClipboardData(Map(ClipboardMime.Text -> text))
        )
      yield edited()

  // -----------------------------------------------------------------------------------------
  // Drag and drop
  // -----------------------------------------------------------------------------------------

  private val dragDetected: EventHandler[MouseEvent] = event =>
    if live && press.exists(_.pendingDrag) then
      press = None
      startDrag().foreach { data =>
        val modes = if readOnly then Array(TransferMode.COPY) else TransferMode.COPY_OR_MOVE
        content.startDragAndDrop(modes*).setContent(FxClipboardFormats.content(data))
      }
      event.consume()

  private val dragOver: EventHandler[DragEvent] = event =>
    if live then
      val board = event.getDragboard
      val modes = dropModes(
        event.getGestureSource eq content,
        FxClipboardFormats.readable(board.hasContent),
        board.hasFiles
      )
      if modes.nonEmpty then
        event.acceptTransferModes(modes*)
        view.showDropCaret(view.positions.hit(event.getX, event.getY).map(_._1))
      else view.showDropCaret(None)
      event.consume()

  private val dragExited: EventHandler[DragEvent] = _ => if live then view.showDropCaret(None)

  private val dragDropped: EventHandler[DragEvent] = event =>
    if live then
      view.showDropCaret(None)
      val board  = event.getDragboard
      val result = view.positions
        .pointAt(event.getX, event.getY)
        .toRight(ClipboardError("The drop target could not be found."))
        .flatMap { at =>
          drop(
            at,
            event.getGestureSource eq content,
            event.getTransferMode == TransferMode.MOVE,
            Option
              .when(FxClipboardFormats.readable(board.hasContent))(FxClipboardFormats.of(board)),
            if board.hasFiles then board.getFiles.asScala.toVector else Vector.empty
          )
        }
      result.left.foreach(error => report(error.message))
      event.setDropCompleted(result.isRight)
      event.consume()

  private val dragDone: EventHandler[DragEvent] = _ => localDrag = None

  /** Starts a drag of the selection: its formats, and the selection and revision it came from. */
  private[fxinput] def startDrag(): Option[ClipboardData] =
    codec.flatMap(new ClipboardService(session, _).copy()) match
      case Right(data) =>
        localDrag = session.selection.map(LocalDrag(_, session.state.documentRevision))
        Some(data)
      case Left(error) =>
        report(error.message)
        None

  /** What a drag may do here: move or copy its own selection, copy what the codec can read or files
    * an application takes, nothing while read-only.
    */
  private[fxinput] def dropModes(
      local: Boolean,
      readable: Boolean,
      files: Boolean
  ): Vector[TransferMode] =
    if readOnly then Vector.empty
    else if local && localDrag.nonEmpty then Vector(TransferMode.COPY, TransferMode.MOVE)
    else if readable && options.clipboard.nonEmpty then Vector(TransferMode.COPY)
    else if files && options.files.nonEmpty then Vector(TransferMode.COPY)
    else Vector.empty

  /** A drop at a model point. This editor's own drag moves, as one undo step, unless the document
    * changed since it started; everything else is pasted there as a copy.
    */
  private[fxinput] def drop(
      at: Point,
      local: Boolean,
      move: Boolean,
      data: Option[ClipboardData],
      files: Vector[File]
  ): Either[ClipboardError, Unit] =
    val source = if local then localDrag else None
    localDrag = None
    if readOnly then Left(ClipboardError(readOnlyMessage))
    else
      source match
        case Some(dragged) if move =>
          if dragged.revision != session.state.documentRevision then
            Left(ClipboardError("The dragged content changed during the drag; nothing was moved."))
          else
            session
              .dispatch(ClipboardCommands.meta("drag-move"))(
                ClipboardCommands.Move,
                FragmentMove(dragged.selection, at)
              )
              .left
              .map(error => ClipboardError(error.render))
              .flatMap { dispatched =>
                if dispatched.result == CommandResult.Handled then Right(edited())
                else Left(ClipboardError("The clipboard extension is not installed."))
              }
        case _ =>
          data match
            case Some(formats) =>
              codec.flatMap { decoder =>
                select(at, at)
                new ClipboardService(session, decoder).paste(formats).map(_ => edited())
              }
            case None if files.nonEmpty =>
              options.files
                .toRight(ClipboardError("Dropped files are not accepted here."))
                .flatMap(_(FxFileDrop(files, at)))
            case None => Left(ClipboardError("The drop holds nothing to insert."))

  // -----------------------------------------------------------------------------------------
  // Input methods
  // -----------------------------------------------------------------------------------------

  private val requests: InputMethodRequests = new InputMethodRequests:
    override def getTextLocation(offset: Int): Point2D =
      FxPositionMap
        .caretBox(view.caretElements)
        .flatMap((x, _, bottom) => Option(content.localToScreen(x, bottom)))
        .getOrElse(new Point2D(0, 0))
    override def getLocationOffset(x: Int, y: Int): Int = 0
    override def cancelLatestCommittedText(): Unit      = ()
    override def getSelectedText: String                = ""

  private val methodText: EventHandler[InputMethodEvent] = event =>
    if live then
      inputMethod(
        event.getCommitted,
        event.getComposed.asScala.map(_.getText).mkString,
        event.getCaretPosition
      )
      event.consume()

  /** An input method's step: text it commits, and the text it composes now with its caret. */
  private[fxinput] def inputMethod(committed: String, composed: String, caret: Int): Unit =
    if readOnly then
      if composition.nonEmpty then endComposition(None)
      if committed.nonEmpty || composed.nonEmpty then report(readOnlyMessage)
    else
      if committed.nonEmpty then
        // Leaving the editor committed the composition already; the input method's own commit of
        // the same text that may follow is not a second one.
        if composition.isEmpty && committedOnLeave.contains(committed) then committedOnLeave = None
        else
          committedOnLeave = None
          endComposition(Some(committed))
      else if composed.isEmpty && composition.nonEmpty then endComposition(None)
      if composed.nonEmpty then
        committedOnLeave = None
        if composition.isEmpty then startComposition()
        composition = composition.map(
          _.copy(text = composed, caret = math.max(0, math.min(caret, composed.length)))
        )
        composition.foreach(open =>
          view.showComposition(open.block, Some(FxComposition(open.at, open.text, open.caret)))
        )
        view.revealCaret()

  /** Opens a composition at the caret. The history group opens first, so that the selection the
    * composition replaces comes back with one undo.
    */
  private def startComposition(): Unit =
    val started =
      CompositionSession.start(session.document, session.selection, session.state.revision)
    compositionEvents(CompositionEvent.Started(started.id, started.region))
    if currentRange.exists(!_.isCollapsed) then
      perform(InputIntent.Delete(Direction.Backward, Granularity.Selection)): Unit
    focusPlace match
      case Some(at) =>
        composition = Some(Composing(at.block, at.index, "", 0, started))
        options.composition.set(Some(started.id))
      case None =>
        compositionEvents(CompositionEvent.Discarded(started.id, "no caret", Vector.empty))

  /** Ends the composition: what is committed goes into the document as typed text. */
  private def endComposition(commit: Option[String]): Unit =
    val open = composition
    composition = None
    options.composition.set(None)
    open.foreach(running => view.showComposition(running.block, None))
    commit.foreach(text => perform(InputIntent.InsertText(text)): Unit)
    open.foreach { running =>
      val id = running.started.id
      compositionEvents(
        if commit.nonEmpty then CompositionEvent.Finished(id, Vector.empty)
        else CompositionEvent.Discarded(id, "cancelled", Vector.empty)
      )
    }

  // -----------------------------------------------------------------------------------------
  // Focus
  // -----------------------------------------------------------------------------------------

  // The scene's focus owner, not the content's `focused`: that one also drops when only the window
  // loses the system's focus, and a composition or the Escape latch survive a switch to another
  // window, as JavaFX's own input-method handling lets them.
  private val focusOwner: ChangeListener[Node] = (_, previous, next) =>
    if live then
      if (next eq content) && (previous ne content) then entered()
      else if (previous eq content) && (next ne content) then left()

  private var watched: Scene = null

  private val sceneChange: ChangeListener[Scene] = (_, _, next) => watch(next)

  private def watch(scene: Scene): Unit =
    if watched != null then watched.focusOwnerProperty.removeListener(focusOwner)
    watched = scene
    if scene != null then scene.focusOwnerProperty.addListener(focusOwner)

  /** An editor without a selection cannot take text: the caret starts at the beginning. */
  private def entered(): Unit =
    if session.selection.isEmpty then
      geometry.edge(last = false).foreach(block => place(CaretPlace(block, 0), extend = false))

  /** Another node took the focus: a composition ends with what it composed. */
  private[fxinput] def left(): Unit =
    composition.foreach { open =>
      if open.text.nonEmpty then committedOnLeave = Some(open.text)
      endComposition(Some(open.text).filter(_.nonEmpty))
    }
    escapeArmed = false
    press = None

  // -----------------------------------------------------------------------------------------
  // Wiring
  // -----------------------------------------------------------------------------------------

  content.addEventHandler(KeyEvent.KEY_PRESSED, keyPressed)
  content.addEventHandler(KeyEvent.KEY_TYPED, keyTyped)
  content.addEventHandler(MouseEvent.MOUSE_PRESSED, mousePressed)
  content.addEventHandler(MouseEvent.MOUSE_DRAGGED, mouseDragged)
  content.addEventHandler(MouseEvent.MOUSE_RELEASED, mouseReleased)
  content.addEventHandler(MouseEvent.DRAG_DETECTED, dragDetected)
  content.addEventHandler(DragEvent.DRAG_OVER, dragOver)
  content.addEventHandler(DragEvent.DRAG_EXITED, dragExited)
  content.addEventHandler(DragEvent.DRAG_DROPPED, dragDropped)
  content.addEventHandler(DragEvent.DRAG_DONE, dragDone)
  content.addEventHandler(InputMethodEvent.INPUT_METHOD_TEXT_CHANGED, methodText)
  content.setInputMethodRequests(requests)
  content.sceneProperty.addListener(sceneChange)
  watch(content.getScene)
  view.editable = currentMode != EditorMode.ReadOnly

  /** Removes every handler; a running composition is dropped. The view stays. */
  def dispose(): Unit =
    if !disposedFlag then
      if composition.nonEmpty && !view.isDisposed then endComposition(None)
      disposedFlag = true
      content.removeEventHandler(KeyEvent.KEY_PRESSED, keyPressed)
      content.removeEventHandler(KeyEvent.KEY_TYPED, keyTyped)
      content.removeEventHandler(MouseEvent.MOUSE_PRESSED, mousePressed)
      content.removeEventHandler(MouseEvent.MOUSE_DRAGGED, mouseDragged)
      content.removeEventHandler(MouseEvent.MOUSE_RELEASED, mouseReleased)
      content.removeEventHandler(MouseEvent.DRAG_DETECTED, dragDetected)
      content.removeEventHandler(DragEvent.DRAG_OVER, dragOver)
      content.removeEventHandler(DragEvent.DRAG_EXITED, dragExited)
      content.removeEventHandler(DragEvent.DRAG_DROPPED, dragDropped)
      content.removeEventHandler(DragEvent.DRAG_DONE, dragDone)
      content.removeEventHandler(InputMethodEvent.INPUT_METHOD_TEXT_CHANGED, methodText)
      if content.getInputMethodRequests eq requests then content.setInputMethodRequests(null)
      content.sceneProperty.removeListener(sceneChange)
      watch(null)
      press = None
      localDrag = None
      if !view.isDisposed then
        view.showDropCaret(None)
        view.editable = false

object FxEditorInput:

  /** Wires input to a view. On the JavaFX application thread. */
  def attach(view: FxDocumentView, options: FxInputOptions = FxInputOptions()): FxEditorInput =
    new FxEditorInput(view, options)
