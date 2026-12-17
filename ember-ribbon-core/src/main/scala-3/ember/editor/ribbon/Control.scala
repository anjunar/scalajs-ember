package ember.editor.ribbon

/** How large a button is drawn (docs/RIBBON-PLAN.md, 5.3). */
enum ControlSize:

  /** The icon over the label, the panel's full height. */
  case Large

  /** The icon and the label in one row. */
  case Medium

  /** The icon alone. */
  case Small

/** How a choice is drawn. */
enum ChoiceForm:

  /** One small button per option, one pressed. Every option needs an icon. */
  case Segmented

  /** A button that opens the options as a menu, the current one checked. */
  case MenuButton

  /** A field that shows the current option and opens the others as a list. */
  case Dropdown

  /** One large button per option, one pressed. Every option needs an icon. */
  case RadioLarge

/** What the swatches of a colour control offer. */
enum ColourChoice:

  /** The colours the item suggests: a highlighter's. */
  case Suggested

  /** [[Palette]]: eight hues in five tints. */
  case Tints

/** What an open gallery looks like. */
enum GalleryForm:

  /** Cells with a preview and a name: styles. */
  case Previews

  /** A dense grid of single characters, the ones used last first: symbols. */
  case Symbols

/** An entry of a menu. */
enum MenuEntry:

  /** An item of the editor: a command, or a dialog, whose label then ends in an ellipsis. */
  case Item(id: String)

  /** The options of a choice, the current one checked. */
  case Options(choice: String)

  /** A heading over the entries after it. */
  case Header(label: String)

  /** A line between entries. */
  case Separator

/** One item of the editor in one form: the form is the definition's choice, within what the item's
  * kind allows (docs/RIBBON-PLAN.md, 5.3). [[RibbonResolver]] reports a form the item cannot fill.
  */
sealed trait Control:

  /** The ids of the items the control shows, its menu's among them, in order. */
  def items: Vector[String]

object Control:

  private def itemsOf(entries: Vector[MenuEntry]): Vector[String] = entries.collect {
    case MenuEntry.Item(id)        => id
    case MenuEntry.Options(choice) => choice
  }

  /** A command or a dialog as a button; with a pressed state a toggle. */
  final class Button(val item: String, val size: ControlSize = ControlSize.Small) extends Control:
    def items: Vector[String] = Vector(item)

  /** A button that runs the item and, joined to it, an arrow that opens related items. The menu
    * names the main item as well, first, so that the keyboard finds everything in one place.
    */
  final class Split(
      val item: String,
      val menu: Vector[MenuEntry],
      val size: ControlSize = ControlSize.Small
  ) extends Control:
    def items: Vector[String] = (item +: itemsOf(menu)).distinct

  /** A button without an item of its own that opens a menu of items. */
  final class Menu(
      val id: String,
      val label: String,
      val icon: String,
      val entries: Vector[MenuEntry],
      val size: ControlSize = ControlSize.Small
  ) extends Control:
    def items: Vector[String] = itemsOf(entries)

  /** A choice. `extra` are entries after its options where it opens as a menu. */
  final class Choice(
      val item: String,
      val form: ChoiceForm,
      val size: ControlSize = ControlSize.Small,
      val extra: Vector[MenuEntry] = Vector.empty
  ) extends Control:
    def items: Vector[String] = (item +: itemsOf(extra)).distinct

  /** A value the user types or picks, as an editable list: a font, a size. `width` in pixels. */
  final class Field(val item: String, val width: Double) extends Control:
    def items: Vector[String] = Vector(item)

  /** A colour as a split button: the main part applies the colour used last, the arrow opens the
    * swatches.
    */
  final class Colour(val item: String, val offers: ColourChoice = ColourChoice.Suggested)
      extends Control:
    def items: Vector[String] = Vector(item)

  /** A gallery in the panel: `columns` entries in place, buttons to step through the rest and one
    * to open it whole. `extra` are entries under the open gallery.
    */
  final class Gallery(
      val item: String,
      val columns: Int,
      val extra: Vector[MenuEntry] = Vector.empty
  ) extends Control:
    def items: Vector[String] = (item +: itemsOf(extra)).distinct

  /** A button that opens a gallery. */
  final class GalleryButton(
      val item: String,
      val size: ControlSize = ControlSize.Small,
      val form: GalleryForm = GalleryForm.Previews,
      val extra: Vector[MenuEntry] = Vector.empty
  ) extends Control:
    def items: Vector[String] = (item +: itemsOf(extra)).distinct

  /** A button that opens a grid to pick rows and columns on. `extra` are entries under the grid. */
  final class Grid(
      val item: String,
      val size: ControlSize = ControlSize.Small,
      val extra: Vector[MenuEntry] = Vector.empty
  ) extends Control:
    def items: Vector[String] = (item +: itemsOf(extra)).distinct

  /** A number as a field with two step buttons.
    *
    * @param width
    *   of the field with its caption, in pixels
    * @param caption
    *   the short text before the field, "Left" for "Indent Left"; the item's label is its name for
    *   a screen reader. Without one the label stands there.
    */
  final class Stepper(val item: String, val width: Double, val caption: Option[String] = None)
      extends Control:
    def items: Vector[String] = Vector(item)

  /** A toggle as a check box with its label. */
  final class Check(val item: String) extends Control:
    def items: Vector[String] = Vector(item)

  /** A heading in a stack, over the controls under it. */
  final class Heading(val label: String) extends Control:
    def items: Vector[String] = Vector.empty

  /** A thin line between the controls of a strip. */
  final class Separator extends Control:
    def items: Vector[String] = Vector.empty
