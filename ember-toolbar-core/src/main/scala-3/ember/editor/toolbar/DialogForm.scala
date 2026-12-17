package ember.editor.toolbar

import ember.editor.core.*

/** A dialog described once, for the browser and JavaFX to show: a title, sections of fields and
  * what Apply does with the fields' values. The font and the paragraph dialog of the Word profile
  * are forms (`ember-actions`).
  *
  * The values are the fields' texts by key: a text field's text, a choice's option value, a check's
  * `"true"` or `"false"`, or `""` for a check left undecided. `submit` checks them; on `Left` the
  * dialog shows the error and stays open, on `Right` it closes.
  *
  * A form with [[actions]] is a dialog that stays open, as Word's Find and Replace does: each
  * action is a button that runs with the values and shows its answer, and the one marked `default`
  * answers Enter. Such a form has no Apply button; `submit` is not used, and `cancel` names the
  * button that closes it.
  *
  * @param modal
  *   whether the dialog keeps the rest of the window from the user while it is open; a dialog with
  *   actions is usually not, so that the user can edit the document beside it
  * @param closed
  *   called once when the dialog closes, however it closes
  */
final case class DialogForm(
    title: String,
    sections: Vector[FormSection],
    submit: Map[String, String] => Either[EditorError, Unit],
    apply: String = "OK",
    cancel: String = "Cancel",
    actions: Vector[FormAction] = Vector.empty,
    modal: Boolean = true,
    closed: () => Unit = () => ()
):

  /** The action Enter runs, if the form has one. */
  def defaultAction: Option[FormAction] = actions.find(_.default)

  /** Every field, in order. */
  def fields: Vector[FormField] = sections.flatMap(_.fields)

  /** The fields' first values by key. */
  def initial: Map[String, String] = fields.map(field => field.key -> field.value).toMap

/** A button of a [[DialogForm]] that keeps the dialog open: `run` gets the values and answers a
  * message for the dialog to show, such as how many matches there are, or the error.
  */
final case class FormAction(
    key: String,
    label: String,
    run: Map[String, String] => Either[EditorError, String],
    default: Boolean = false
)

/** A titled group of fields. */
final case class FormSection(label: String, fields: Vector[FormField])

/** One option of a [[FormField.Choice]]: its value, its label, and a colour to show beside it
  * (`0xRRGGBB`).
  */
final case class FormOption(value: String, label: String, color: Option[Int] = None)

/** A field of a [[DialogForm]]. */
enum FormField:
  /** Text the user types, such as a size or a length; `suggestions` are offered as a list. */
  case Text(
      key: String,
      label: String,
      value: String,
      suggestions: Vector[String] = Vector.empty,
      columns: Int = 10
  )

  /** One of fixed options; `value` is `""` where none is chosen yet (the selection is mixed). */
  case Choice(key: String, label: String, options: Vector[FormOption], value: String)

  /** On or off; `""` where it is undecided (the selection is mixed), and it stays so unless the
    * user sets it.
    */
  case Check(key: String, label: String, value: String)

  /** Text of several lines, such as a list pasted from a spreadsheet (WL10): `rows` lines of
    * `columns` characters are shown, and the value keeps its line breaks as `\n`.
    */
  case Lines(key: String, label: String, value: String, rows: Int = 6, columns: Int = 40)

  /** A password (WL10): its characters are not shown and the browser does not keep it. Its `value`
    * is the empty string: a dialog never shows a password.
    */
  case Secret(key: String, label: String, columns: Int = 20, value: String = "")

  def key: String
  def label: String
  def value: String
