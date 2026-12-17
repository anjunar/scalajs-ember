package ember.editor.ribbon

import ember.editor.core.*
import ember.editor.toolbar.*

/** How the ribbon dresses the items: their icons, by item id or `id:n`, how it writes a label, and
  * what it calls an option of an item (the item's id, the option's label).
  */
private[ribbon] final class Dress(
    val icon: String => Option[String],
    val written: String => String,
    val named: (String, String) => String = (_, label) => label
)

/** What an item needs of the platform to run. */
trait RibbonHost:

  /** Shows a dialog item's form; the platform gives the focus back when it closes. */
  def open(form: DialogForm): Unit

/** A command or a dialog of the editor, bound to what runs it. */
final class BoundCommand private[ribbon] (
    val id: String,
    val label: String,
    val icon: Option[String],
    val opensDialog: Boolean,
    read: () => CommandState,
    start: RibbonHost => Either[EditorError, Unit]
):

  /** The label without a soft hyphen and without an ellipsis: its name. */
  val name: String = RibbonLabels.plain(RibbonLabels.panel(label))

  /** Whether it can be used now, and its pressed state if it has one. */
  def state: CommandState = read()

  /** Runs it, unless it is unavailable: then nothing happens (D-RB10). */
  def run(host: RibbonHost): Either[EditorError, Unit] =
    if read().enabled then start(host) else Right(())

private[ribbon] object BoundCommand:

  def of(item: ToolbarItem, dress: Dress): Option[BoundCommand] = item match
    case action: ToolbarAction =>
      Some(
        new BoundCommand(
          action.id,
          dress.written(action.label),
          dress.icon(action.id).orElse(action.icon),
          opensDialog = false,
          action.state,
          _ => action.activate()
        )
      )
    case dialog: ToolbarDialog =>
      Some(
        new BoundCommand(
          dialog.id,
          dress.written(dialog.label),
          dress.icon(dialog.id).orElse(dialog.icon),
          opensDialog = true,
          dialog.state,
          host => dialog.form().map(host.open)
        )
      )
    case _ => None

/** Whether a choice, a gallery or a value can be used now, and which of its options is current, by
  * index; none where the selection holds several.
  */
final case class OptionState(enabled: Boolean, current: Option[Int])

/** One option of a choice: its label and its icon. */
final class BoundOption private[ribbon] (val label: String, val icon: Option[String]):

  /** The label without soft hyphens. */
  val name: String = RibbonLabels.plain(label)

/** A choice of the editor: its options by index. */
final class BoundChoice private[ribbon] (
    val id: String,
    val label: String,
    val icon: Option[String],
    val options: Vector[BoundOption],
    read: () => OptionState,
    pick: Int => Either[EditorError, Unit]
):
  val name: String = RibbonLabels.plain(RibbonLabels.panel(label))

  def state: OptionState = read()

  /** Chooses the option `index`, unless the choice is unavailable. */
  def choose(index: Int): Either[EditorError, Unit] =
    if options.indices.contains(index) && read().enabled then pick(index) else Right(())

private[ribbon] object BoundChoice:

  def of(choice: ToolbarChoice[?], dress: Dress): BoundChoice =
    bind(choice, dress)

  private def bind[A](choice: ToolbarChoice[A], dress: Dress): BoundChoice =
    new BoundChoice(
      choice.id,
      dress.written(choice.label),
      dress.icon(choice.id),
      choice.options.zipWithIndex.map((option, index) =>
        new BoundOption(
          dress.written(dress.named(choice.id, option.label)),
          dress.icon(s"${choice.id}:$index").orElse(option.icon)
        )
      ),
      () =>
        val state = choice.state()
        OptionState(
          state.enabled,
          state.current.map(value => choice.options.indexWhere(_.value == value)).filter(_ >= 0)
        )
      ,
      index => choice.choose(choice.options(index).value)
    )

/** One entry of a gallery: its name and how it looks. */
final class BoundPreview private[ribbon] (val label: String, val preview: Preview)

/** A gallery of the editor: its entries by index, read anew each time, as a document gains styles.
  */
final class BoundGallery private[ribbon] (
    val id: String,
    val label: String,
    val icon: Option[String],
    list: () => Vector[BoundPreview],
    read: () => OptionState,
    pick: Int => Either[EditorError, Unit]
):
  val name: String = RibbonLabels.plain(RibbonLabels.panel(label))

  /** The entries now; the same vector as before while nothing changed. */
  def entries: Vector[BoundPreview] = list()

  def state: OptionState = read()

  /** Chooses the entry `index`, unless the gallery is unavailable. */
  def choose(index: Int): Either[EditorError, Unit] =
    if read().enabled && list().indices.contains(index) then pick(index) else Right(())

private[ribbon] object BoundGallery:

  def of(gallery: ToolbarGallery[?], dress: Dress): BoundGallery =
    bind(gallery, dress)

  private def bind[A](gallery: ToolbarGallery[A], dress: Dress): BoundGallery =
    var from  = Vector.empty[GalleryEntry[A]]
    var drawn = Vector.empty[BoundPreview]
    new BoundGallery(
      gallery.id,
      dress.written(gallery.label),
      dress.icon(gallery.id),
      () =>
        val entries = gallery.entries()
        if !(entries eq from) then
          if entries != from then
            drawn = entries.map(entry =>
              new BoundPreview(dress.named(gallery.id, entry.label), entry.preview)
            )
          from = entries
        drawn
      ,
      () =>
        val state = gallery.state()
        OptionState(
          state.enabled,
          state.current.map(value => gallery.entries().indexWhere(_.value == value)).filter(_ >= 0)
        )
      ,
      index => gallery.choose(gallery.entries()(index).value)
    )

/** A value the user types or picks, as texts: a font, a size. */
final class BoundValue private[ribbon] (
    val id: String,
    val label: String,
    val icon: Option[String],
    val kind: ValueKind,
    offers: () => Vector[String],
    read: () => ValueState[String],
    write: String => Either[EditorError, Unit]
):
  val name: String = RibbonLabels.plain(RibbonLabels.panel(label))

  /** The values the list offers, as the field shows them. */
  def suggestions: Vector[String] = offers()

  /** The value as the field shows it, none where the selection holds several. */
  def state: ValueState[String] = read()

  /** Sets what was typed. A text that is no value of the item is refused, with the item's name. */
  def commit(text: String): Either[EditorError, Unit] =
    val state = read()
    if !state.enabled || state.current.contains(text) then Right(()) else write(text)

/** A colour the user applies or picks: `0xRRGGBB`, or none for automatic, or for no highlight. */
final class BoundColour private[ribbon] (
    val id: String,
    val label: String,
    val icon: Option[String],
    val none: Option[String],
    offers: () => Vector[Int],
    read: () => ValueState[Option[Int]],
    write: Option[Int] => Either[EditorError, Unit]
):
  val name: String = RibbonLabels.plain(RibbonLabels.panel(label))

  /** The colours the item suggests, without the entry for none. */
  def suggestions: Vector[Int] = offers()

  def state: ValueState[Option[Int]] = read()

  /** Applies a colour, or takes it away with none, unless the item is unavailable. */
  def set(colour: Option[Int]): Either[EditorError, Unit] =
    if read().enabled then write(colour) else Right(())

private[ribbon] object BoundValue:

  def of(value: ToolbarValue[?], dress: Dress): BoundValue | BoundColour =
    if value.kind == ValueKind.Color then colour(value, dress) else text(value, dress)

  private def text[A](value: ToolbarValue[A], dress: Dress): BoundValue =
    new BoundValue(
      value.id,
      dress.written(value.label),
      dress.icon(value.id).orElse(value.icon),
      value.kind,
      () => value.suggestions().map(value.show),
      () =>
        val state = value.state()
        ValueState(state.enabled, state.current.map(value.show))
      ,
      typed =>
        value.parse(typed) match
          case Some(parsed) => value.set(parsed)
          case None         => Left(ToolbarFailure(s"${value.label}: $typed"))
    )

  // A colour item's values are of its own type; its texts are `#rrggbb`, and a word for none.
  private def colour[A](value: ToolbarValue[A], dress: Dress): BoundColour =
    val none = value.suggestions().map(value.show).find(shown => hex(shown).isEmpty)
    new BoundColour(
      value.id,
      dress.written(value.label),
      dress.icon(value.id).orElse(value.icon),
      none,
      () => value.suggestions().flatMap(colour => hex(value.show(colour))),
      () =>
        val state = value.state()
        ValueState(state.enabled, state.current.map(colour => hex(value.show(colour))))
      ,
      wanted =>
        wanted.map(show).orElse(none).flatMap(value.parse) match
          case Some(parsed) => value.set(parsed)
          case None         => Left(ToolbarFailure(value.label))
    )

  /** `0xRRGGBB` as `#rrggbb`. */
  def show(rgb: Int): String =
    val digits = (rgb & 0xffffff).toHexString
    "#" + "0" * (6 - digits.length) + digits

  def hex(text: String): Option[Int] =
    val digits = text.stripPrefix("#")
    Option.when(
      text.startsWith("#") && digits.length == 6 && digits.forall(Character.digit(_, 16) >= 0)
    )(Integer.parseInt(digits, 16))
