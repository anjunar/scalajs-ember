package ember.editor.ribbon

import ember.editor.core.EditorError
import ember.editor.toolbar.*

/** A control of a resolved ribbon: the form the definition chose, bound to the editor's items. The
  * renderers draw these and run what they hold; they know neither the items nor the definition.
  */
sealed trait BoundControl:

  /** The item's id, or the menu's: what key tips, screen tips and tests name the control by. Empty
    * for a heading and a separator.
    */
  def id: String

  /** The label as the panel writes it, with its soft hyphens. */
  def label: String

  /** The label as one line, for a screen reader and a screen tip. */
  final def name: String = RibbonLabels.plain(label)

  /** The ids of the items it holds, its menu's among them. */
  def items: Vector[String]

  /** Whether it takes the keyboard's focus: everything but a heading and a separator. */
  def focusable: Boolean = true

object BoundControl:

  /** @param leaves
    *   whether it is the way out of its tab's context, as the button that closes a header: the one
    *   command the panel points to
    */
  final class Button private[ribbon] (
      val command: BoundCommand,
      val size: ControlSize,
      val leaves: Boolean = false
  ) extends BoundControl:
    def id: String            = command.id
    val label: String         = RibbonLabels.panel(command.label)
    def items: Vector[String] = Vector(command.id)

  final class Split private[ribbon] (
      val command: BoundCommand,
      val menu: Vector[BoundEntry],
      val size: ControlSize
  ) extends BoundControl:
    def id: String            = command.id
    val label: String         = RibbonLabels.panel(command.label)
    def items: Vector[String] = (command.id +: menu.flatMap(_.items)).distinct

  final class Menu private[ribbon] (
      val id: String,
      val label: String,
      val icon: Option[String],
      val entries: Vector[BoundEntry],
      val size: ControlSize
  ) extends BoundControl:
    def items: Vector[String] = entries.flatMap(_.items)

  final class Choice private[ribbon] (
      val choice: BoundChoice,
      val form: ChoiceForm,
      val size: ControlSize,
      val extra: Vector[BoundEntry]
  ) extends BoundControl:
    def id: String            = choice.id
    val label: String         = RibbonLabels.panel(choice.label)
    def items: Vector[String] = choice.id +: extra.flatMap(_.items)

    /** What a menu button over the choice opens: the options, then the extra entries. */
    val menu: Vector[BoundEntry] =
      BoundEntry.Options(choice) +:
        (if extra.isEmpty then Vector.empty else BoundEntry.Separator +: extra)

  final class Field private[ribbon] (val value: BoundValue, val width: Double) extends BoundControl:
    def id: String            = value.id
    val label: String         = RibbonLabels.panel(value.label)
    def items: Vector[String] = Vector(value.id)

  final class Colour private[ribbon] (val colour: BoundColour, val offers: ColourChoice)
      extends BoundControl:
    def id: String            = colour.id
    val label: String         = RibbonLabels.panel(colour.label)
    def items: Vector[String] = Vector(colour.id)

  final class Gallery private[ribbon] (
      val gallery: BoundGallery,
      val columns: Int,
      val extra: Vector[BoundEntry]
  ) extends BoundControl:
    def id: String            = gallery.id
    val label: String         = RibbonLabels.panel(gallery.label)
    def items: Vector[String] = gallery.id +: extra.flatMap(_.items)

  final class GalleryButton private[ribbon] (
      val gallery: BoundGallery,
      val size: ControlSize,
      val form: GalleryForm,
      val extra: Vector[BoundEntry]
  ) extends BoundControl:
    def id: String            = gallery.id
    val label: String         = RibbonLabels.panel(gallery.label)
    def items: Vector[String] = gallery.id +: extra.flatMap(_.items)

  final class Grid private[ribbon] (
      val grid: ToolbarGrid,
      val icon: Option[String],
      written: String,
      val size: ControlSize,
      val extra: Vector[BoundEntry]
  ) extends BoundControl:
    def id: String            = grid.id
    val label: String         = RibbonLabels.panel(written)
    def items: Vector[String] = grid.id +: extra.flatMap(_.items)

  /** @param icon
    *   the drawing that stands for the number where there is no room for its caption: in the single
    *   line
    */
  final class Stepper private[ribbon] (
      val number: ToolbarNumber,
      written: String,
      val width: Double,
      val caption: String,
      val icon: Option[String] = None
  ) extends BoundControl:
    def id: String            = number.id
    val label: String         = RibbonLabels.panel(written)
    def items: Vector[String] = Vector(number.id)

    /** Sets what was typed, within the item's bounds. A text that is no number of the item is
      * refused, with the item's name.
      */
    def commit(text: String): Either[EditorError, Unit] =
      val typed = text.trim
      val state = number.state()
      if !state.enabled || state.current.map(number.show).contains(typed) then Right(())
      else
        number.parse(typed) match
          case Some(value) => number.set(number.within(value))
          case None        => Left(ToolbarFailure(s"$name: $typed"))

  final class Check private[ribbon] (val command: BoundCommand) extends BoundControl:
    def id: String            = command.id
    val label: String         = RibbonLabels.panel(command.label)
    def items: Vector[String] = Vector(command.id)

  final class Heading private[ribbon] (val label: String) extends BoundControl:
    def id: String                  = ""
    def items: Vector[String]       = Vector.empty
    override def focusable: Boolean = false

  final class Separator private[ribbon] extends BoundControl:
    def id: String                  = ""
    def label: String               = ""
    def items: Vector[String]       = Vector.empty
    override def focusable: Boolean = false

/** An entry of a menu, bound to the editor's items. */
sealed trait BoundEntry:
  def items: Vector[String]

object BoundEntry:

  /** A command, a toggle or a dialog. */
  final class Command private[ribbon] (val command: BoundCommand) extends BoundEntry:
    def items: Vector[String] = Vector(command.id)

  /** The options of a choice. */
  final class Options private[ribbon] (val choice: BoundChoice) extends BoundEntry:
    def items: Vector[String] = Vector(choice.id)

  final class Header private[ribbon] (val label: String) extends BoundEntry:
    def items: Vector[String] = Vector.empty

  case object Separator extends BoundEntry:
    def items: Vector[String] = Vector.empty
