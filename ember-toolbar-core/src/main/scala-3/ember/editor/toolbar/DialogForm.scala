package ember.editor.toolbar

import ember.editor.core.*

/** A dialog described once, for the browser and JavaFX to show: a title, sections of fields and
  * what Apply does with the fields' values. The font and the paragraph dialog of the Word profile
  * are forms (`ember-actions`).
  *
  * The values are the fields' texts by key: a text field's text, a choice's option value, a check's
  * `"true"` or `"false"`, or `""` for a check left undecided. `submit` checks them; on `Left` the
  * dialog shows the error and stays open, on `Right` it closes.
  */
final case class DialogForm(
    title: String,
    sections: Vector[FormSection],
    submit: Map[String, String] => Either[EditorError, Unit],
    apply: String = "OK",
    cancel: String = "Cancel"
):

  /** Every field, in order. */
  def fields: Vector[FormField] = sections.flatMap(_.fields)

  /** The fields' first values by key. */
  def initial: Map[String, String] = fields.map(field => field.key -> field.value).toMap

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

  def key: String
  def label: String
  def value: String
