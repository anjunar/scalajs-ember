package ember.editor.actions

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.input.*
import ember.editor.list.{ListCommands, ListItemNode}
import ember.editor.richtext.RichText

/** The keys of the Word profile, in the neutral tables both platforms read
  * (docs/WORD-LEVEL-PLAN.md, 5.12, XT-WL3). Placed before the standard tables, they decide where
  * both answer the same chord: `Ctrl+E` centres, as in Word, and is no longer inline code.
  */
object DocumentInput:

  /** Alignment (`Ctrl+L`, `E`, `R`, `J`), the Normal style (`Ctrl+Shift+N`) and the headings
    * (`Ctrl+Alt+1` to `3`).
    */
  val keys: ChordBindings =
    def align(value: Align) =
      (session: EditorSession) => session.dispatch(FormatCommands.SetBlockFormat, Alignment(value))
    def style(id: StyleId) =
      (session: EditorSession) => session.dispatch(FormatCommands.ApplyStyle, id)
    ChordBindings.of {
      case KeyChord("l", true, false, false) => align(Align.Start)
      case KeyChord("e", true, false, false) => align(Align.Center)
      case KeyChord("r", true, false, false) => align(Align.End)
      case KeyChord("j", true, false, false) => align(Align.Justify)
      case KeyChord("n", true, true, false)  => style(DefaultTemplate.Normal)
      case KeyChord("1", true, false, true)  => style(DefaultTemplate.heading(1))
      case KeyChord("2", true, false, true)  => style(DefaultTemplate.heading(2))
      case KeyChord("3", true, false, true)  => style(DefaultTemplate.heading(3))
    }

  /** Tab as in Word: a list item moves a level, anywhere else a tab character is typed. Shift+Tab
    * moves a list item back. Only with a tab policy that lets the editor keep Tab, and Escape, then
    * Tab, still leaves it.
    */
  val tab: ChordBindings =
    ChordBindings.of {
      case KeyChord("Tab", false, false, false) =>
        session =>
          if inList(session) then session.dispatch(ListCommands.Indent)
          else session.dispatch(RichText.InsertText, "\t")
      case KeyChord("Tab", false, true, false) => session => session.dispatch(ListCommands.Outdent)
    }

  /** Whether the caret is in a list item. */
  private def inList(session: EditorSession): Boolean =
    val document = session.document
    session.selection.collect { case range: RangeSelection => range.focus }.exists { point =>
      val at = point match
        case Point.Text(id, _, _)     => id
        case Point.Children(id, _, _) => id
      (at +: document.ancestorsOf(at))
        .exists(id => document.node(id).exists(_.isInstanceOf[ListItemNode]))
    }
