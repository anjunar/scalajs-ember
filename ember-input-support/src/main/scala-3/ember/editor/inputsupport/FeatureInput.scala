package ember.editor.inputsupport

import ember.editor.browser.*
import ember.editor.core.*
import ember.editor.code.{CodeCommands, CodeInfo}
import ember.editor.history.{History, HistoryCommands}
import ember.editor.link.{LinkCommands, LinkTarget}
import ember.editor.list.{ListCommands, ListKind}
import ember.editor.richtext.*
import ember.editor.table.{CellDirection, TableCommands, TableSelection, Tables}

/** Which input intent and which key becomes which rich-text command, on every surface.
  *
  * The platform-neutral tables behind `ember-browser-support`'s `RichTextBindings`, which forward
  * here; the reasons for each choice are written there and hold for JavaFX too. Plain Enter and
  * Backspace are intents, not keys: a surface turns them into `InsertParagraph` and `Delete`, so
  * that dictation and input methods take the same path.
  */
object RichTextInput:

  /** Typing, Enter, Backspace, Delete. Word and line deletion are not bound: no model command
    * exists for them yet, and a character command must not claim a broader request.
    */
  val editing: InputBinding =
    case InputIntent.InsertText(text) =>
      session => session.dispatch(RichText.InsertText, text)

    // Autocorrect replaces a range the user did not select. Until the target ranges are read and
    // applied (P23 brings the DOM abgleich that makes that safe), the honest answer is to let the
    // browser do it and import the result -- so `ReplaceText` is not bound here.

    case InputIntent.InsertParagraph =>
      session => session.dispatch(RichText.InsertParagraph)
    case InputIntent.InsertLineBreak =>
      session => session.dispatch(RichText.InsertBreak, BreakKind.Hard)

    // Word/line deletion stays native until matching model commands exist. A
    // character command must never claim those broader requests; input imports them.
    case InputIntent.Delete(Direction.Backward, Granularity.Character | Granularity.Selection) =>
      session => session.dispatch(RichText.DeleteBackward)
    case InputIntent.Delete(Direction.Forward, Granularity.Character | Granularity.Selection) =>
      session => session.dispatch(RichText.DeleteForward)

  /** The four formats of the standard profile. */
  val formatting: InputBinding =
    case InputIntent.Format(NativeFormat.Bold) =>
      session => session.dispatch(RichText.ToggleMark, StandardMarks.Strong)
    case InputIntent.Format(NativeFormat.Italic) =>
      session => session.dispatch(RichText.ToggleMark, StandardMarks.Emphasis)
    case InputIntent.Format(NativeFormat.Underline) =>
      session => session.dispatch(RichText.ToggleMark, StandardMarks.Underline)
    case InputIntent.Format(NativeFormat.StrikeThrough) =>
      session => session.dispatch(RichText.ToggleMark, StandardMarks.Strike)

  val input: InputBindings = InputBindings.of(editing, formatting)

  /** Shift+Enter for a line break, and the marks. In the browser Shift+Enter is a key because the
    * engines disagree about its intent; on JavaFX there is no intent for it at all.
    */
  val keys: ChordBindings =
    ChordBindings.of {
      // Shift+Enter is here, and Enter is not. The engines disagree about the first one:
      // WebKit reports `insertParagraph` for it, so the intent path would split the block
      // instead of inserting a break. A prevented `keydown` produces no `beforeinput` at all,
      // which makes the keyboard route the one place where all three engines agree.
      //
      // Enter needs no such treatment -- `insertParagraph` means the same thing everywhere --
      // and §15.2 keeps text on the input pipeline for good reasons.
      case KeyChord("Enter", false, true, false) =>
        session => session.dispatch(RichText.InsertBreak, BreakKind.Hard)
      case KeyChord("b", true, false, false) =>
        session => session.dispatch(RichText.ToggleMark, StandardMarks.Strong)
      case KeyChord("i", true, false, false) =>
        session => session.dispatch(RichText.ToggleMark, StandardMarks.Emphasis)
      case KeyChord("u", true, false, false) =>
        session => session.dispatch(RichText.ToggleMark, StandardMarks.Underline)
      case KeyChord("e", true, false, false) =>
        session => session.dispatch(RichText.ToggleMark, StandardMarks.InlineCode)
    }

/** Undo and redo through the editor's own history, on every surface (`HistoryBindings` in the
  * browser).
  */
object HistoryInput:

  val input: InputBindings =
    InputBindings.of {
      case InputIntent.History(HistoryDirection.Undo) =>
        session => session.dispatch(HistoryCommands.Undo)
      case InputIntent.History(HistoryDirection.Redo) =>
        session => session.dispatch(HistoryCommands.Redo)
    }

  /** `Ctrl/Cmd+Z`, and both spellings of redo: `Ctrl+Y` and `Ctrl/Cmd+Shift+Z`. */
  val keys: ChordBindings =
    ChordBindings.of {
      case KeyChord("z", true, false, false) => session => session.dispatch(HistoryCommands.Undo)
      case KeyChord("z", true, true, false)  => session => session.dispatch(HistoryCommands.Redo)
      case KeyChord("y", true, false, false) => session => session.dispatch(HistoryCommands.Redo)
    }

  /** One undo step for a whole composition: a group from its start to its end, closed as well when
    * it is discarded, so that an open group never swallows what is typed afterwards. Hand it to a
    * surface's composition events.
    */
  def compositionGroups(history: History): CompositionEvent => Unit =
    case CompositionEvent.Started(session, _) => history.beginGroup(Some(s"Texteingabe $session"))
    case CompositionEvent.Finished(_, _)      => history.endGroup()
    case CompositionEvent.Discarded(_, _, _)  => history.endGroup()

/** Lists on the keyboard (`ListBindings` in the browser). Tab only with an exit (`TabPolicy`). */
object ListInput:

  /** `Ctrl/Cmd+Shift+8` and `+7`, and the brackets for indenting. */
  val keys: ChordBindings =
    ChordBindings.of {
      case KeyChord("8", true, true, false) =>
        session => session.dispatch(ListCommands.ToggleList, ListKind.Unordered)
      case KeyChord("7", true, true, false) =>
        session => session.dispatch(ListCommands.ToggleList, ListKind.Ordered)
      // Indentation without Tab, always available -- so that the Tab binding below stays
      // genuinely optional rather than the only way to indent.
      case KeyChord("]", true, false, false) => session => session.dispatch(ListCommands.Indent)
      case KeyChord("[", true, false, false) => session => session.dispatch(ListCommands.Outdent)
    }

  val tabIndentation: ChordBindings =
    ChordBindings.of {
      case KeyChord("Tab", false, false, false) => session => session.dispatch(ListCommands.Indent)
      case KeyChord("Tab", false, true, false)  => session => session.dispatch(ListCommands.Outdent)
    }

  val input: InputBindings =
    InputBindings.of {
      case InputIntent.Unknown("insertUnorderedList") =>
        session => session.dispatch(ListCommands.ToggleList, ListKind.Unordered)
      case InputIntent.Unknown("insertOrderedList") =>
        session => session.dispatch(ListCommands.ToggleList, ListKind.Ordered)
    }

/** Code blocks on the keyboard (`CodeBindings` in the browser). */
object CodeInput:

  val keys: ChordBindings =
    // The spelling most editors share for a fenced block.
    ChordBindings.of { case KeyChord("e", true, true, false) =>
      session => session.dispatch(CodeCommands.ToggleCodeBlock, CodeInfo.empty)
    }

  /** Tab and Shift+Tab inside code. Only with `TabPolicy.IndentsUntilEscape`. */
  val tabIndentation: ChordBindings =
    ChordBindings.of {
      case KeyChord("Tab", false, false, false) =>
        session => session.dispatch(CodeCommands.IndentLine)
      case KeyChord("Tab", false, true, false) =>
        session => session.dispatch(CodeCommands.OutdentLine)
    }

/** Links on the keyboard (`LinkBindings` in the browser): removal outright, setting through the
  * application's own dialog.
  */
object LinkInput:

  val keys: ChordBindings =
    ChordBindings.of { case KeyChord("k", true, true, false) =>
      session => session.dispatch(LinkCommands.RemoveLink)
    }

  /** `Ctrl/Cmd+K` asks the application for a target; no target removes the link. */
  def keysWith(ask: () => Option[LinkTarget]): ChordBindings =
    ChordBindings.of { case KeyChord("k", true, false, false) =>
      session =>
        ask() match
          case Some(target) => session.dispatch(LinkCommands.SetLink, target)
          case None         => session.dispatch(LinkCommands.RemoveLink)
    } ++ keys

/** Tables on the keyboard (`TableBindings` in the browser). */
object TableInput:

  /** Tab to the next cell, Shift+Tab to the previous one. Only with `TabPolicy.IndentsUntilEscape`.
    */
  val tabNavigation: ChordBindings =
    ChordBindings.of {
      case KeyChord("Tab", false, false, false) =>
        session => session.dispatch(TableCommands.MoveToCell, CellDirection.Next)
      case KeyChord("Tab", false, true, false) =>
        session => session.dispatch(TableCommands.MoveToCell, CellDirection.Previous)
    }

  /** Escape turns a cell selection back into a caret. */
  val keys: ChordBindings =
    ChordBindings.of { case KeyChord("Escape", false, false, false) =>
      session => session.dispatch(TableCommands.CollapseCellSelection)
    }

  /** A range from one cell into another of the same table is a rectangle of cells, and a rectangle
    * is drawn and moved from as the range from the start of its anchor cell to the end of its focus
    * cell (or the reverse, when it was made backwards): the rules of `TableSelectionView`.
    */
  val cells: SelectionShape = new SelectionShape:

    def promote(document: DocumentRead, range: RangeSelection): Option[Selection] =
      for
        anchor <- Tables.cellOf(document, range.anchor.owner)
        focus  <- Tables.cellOf(document, range.focus.owner)
        if anchor != focus
        table <- Tables.tableOfCell(document, anchor)
        other <- Tables.tableOfCell(document, focus)
        if table == other
      yield TableSelection(table, anchor, focus)

    def represent(document: DocumentRead, selection: Selection): Option[RangeSelection] =
      selection match
        case cells: TableSelection =>
          Tables.grid(document, cells.table).flatMap { grid =>
            for
              anchorAt <- grid.positionOf(cells.anchor)
              focusAt  <- grid.positionOf(cells.focus)
            yield
              if Ordering[(Int, Int)].lteq(anchorAt, focusAt) then
                RangeSelection(
                  Tables.startOf(document, cells.anchor),
                  Tables.endOf(document, cells.focus)
                )
              else
                RangeSelection(
                  Tables.endOf(document, cells.anchor),
                  Tables.startOf(document, cells.focus)
                )
          }
        case _ => None

/** Everything this repository can wire, assembled in the order `EditorBindings` states and
  * explains: history first among the intents, code before rich text among the keys.
  */
object StandardInput:

  val richText: InputBindings = RichTextInput.input

  val richTextKeys: ChordBindings = RichTextInput.keys

  /** History, lists, rich text. */
  def everything: InputBindings = HistoryInput.input ++ ListInput.input ++ RichTextInput.input

  /** Tab and Shift+Tab for code and lists, in that order. Only with `TabPolicy.IndentsUntilEscape`.
    */
  val tabIndentation: ChordBindings = CodeInput.tabIndentation ++ ListInput.tabIndentation

  /** The shortcuts that need no application decision. Tab and the link dialog are not among them.
    */
  def everythingKeys: ChordBindings =
    HistoryInput.keys ++ ListInput.keys ++ CodeInput.keys ++ LinkInput.keys ++ RichTextInput.keys

/** How a feature's own kind of selection meets the pointer and the caret keys, on any surface.
  *
  * A selection that is not a range -- a rectangle of table cells -- still has to answer an arrow
  * key, and a range the user drags across two cells has to become one. The browser does both in
  * `TableSelectionView`; a surface without native selection asks these.
  */
trait SelectionShape:

  /** The feature's selection for a range the user made, if the range is one of its kind. */
  def promote(document: DocumentRead, range: RangeSelection): Option[Selection]

  /** A range standing for a selection of the feature's kind: where its edges are. */
  def represent(document: DocumentRead, selection: Selection): Option[RangeSelection]

object SelectionShape:

  /** The first shape's answer. */
  def promote(
      shapes: Seq[SelectionShape],
      document: DocumentRead,
      range: RangeSelection
  ): Option[Selection] =
    shapes.iterator.flatMap(_.promote(document, range)).nextOption()

  /** A range for any selection: a range itself, or the first shape's representation. */
  def represent(
      shapes: Seq[SelectionShape],
      document: DocumentRead,
      selection: Selection
  ): Option[RangeSelection] =
    selection match
      case range: RangeSelection => Some(range)
      case other => shapes.iterator.flatMap(_.represent(document, other)).nextOption()
