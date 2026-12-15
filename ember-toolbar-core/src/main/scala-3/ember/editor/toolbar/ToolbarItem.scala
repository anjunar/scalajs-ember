package ember.editor.toolbar

import ember.editor.core.*

/** Anything a toolbar or a menu shows: a command ([[ToolbarAction]]), one of a fixed set
  * ([[ToolbarChoice]]), a value of an open range ([[ToolbarValue]]), a gallery ([[ToolbarGallery]])
  * or a dialog ([[ToolbarDialog]]).
  *
  * The action model of docs/WORD-LEVEL-PLAN.md, 5.12: an item is described once, with its state and
  * what it does, and the browser's toolbar and the JavaFX one draw the same items. Labels are the
  * application's text, or keys its i18n resolves.
  */
trait ToolbarItem:
  def id: String
  def label: String

/** What a choice or a value shows: whether it can be used now, and the current value; `None` where
  * the selection holds more than one value or none.
  */
final case class ValueState[+A](enabled: Boolean, current: Option[A])

/** One option of a [[ToolbarChoice]]. */
final case class ToolbarOption[+A](value: A, label: String, icon: Option[String] = None)

/** One of a fixed set of values: the alignment of a paragraph, its line spacing. A toolbar draws it
  * as buttons of which one is pressed, or as a list.
  */
final case class ToolbarChoice[A](
    id: String,
    label: String,
    options: Vector[ToolbarOption[A]],
    state: () => ValueState[A],
    choose: A => Either[EditorError, Unit]
) extends ToolbarItem

/** What kind of value a [[ToolbarValue]] holds, so that a platform draws its own control for it. */
enum ValueKind:
  /** A font's name: a combo box of the fonts there are. */
  case FontFamily

  /** A font's size in points: a combo box of the usual sizes. */
  case FontSize

  /** A colour, `0xRRGGBB`, or none for automatic: a colour picker. */
  case Color

/** A value from an open range: a font, a size, a colour. `show` writes a value as the control shows
  * it, `parse` reads what the user typed; a value that does not parse is not set.
  */
final case class ToolbarValue[A](
    id: String,
    label: String,
    kind: ValueKind,
    suggestions: () => Vector[A],
    state: () => ValueState[A],
    set: A => Either[EditorError, Unit],
    show: A => String,
    parse: String => Option[A],
    icon: Option[String] = None
) extends ToolbarItem

/** How a gallery entry looks: its font, size, colour and weight, in pixels and `0xRRGGBB`. */
final case class Preview(
    family: Option[String] = None,
    size: Option[Double] = None,
    color: Option[Int] = None,
    bold: Boolean = false,
    italic: Boolean = false
)

/** One entry of a [[ToolbarGallery]]. */
final case class GalleryEntry[+A](value: A, label: String, preview: Preview)

/** A gallery: entries that show what they do, the styles of a document. Its entries are read when
  * it is drawn, so that a style the document gains appears.
  */
final case class ToolbarGallery[A](
    id: String,
    label: String,
    entries: () => Vector[GalleryEntry[A]],
    state: () => ValueState[A],
    choose: A => Either[EditorError, Unit]
) extends ToolbarItem

/** An item that opens a dialog: the font dialog, the paragraph dialog. `form` describes the dialog
  * for the selection as it is when the item is used; the platform's toolbar shows it and gives the
  * focus back to the editor when it closes.
  */
final case class ToolbarDialog(
    id: String,
    label: String,
    state: () => CommandState,
    form: () => Either[EditorError, DialogForm],
    icon: Option[String] = None
) extends ToolbarItem
