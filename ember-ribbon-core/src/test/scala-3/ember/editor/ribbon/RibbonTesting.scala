package ember.editor.ribbon

import ember.editor.core.*
import ember.editor.toolbar.*

/** Items of every kind for the specs, which say what was done with them. */
final class RibbonTesting:

  var done                     = Vector.empty[String]
  var opened                   = Vector.empty[String]
  var pressed                  = Map.empty[String, String]
  var unavailable              = Set.empty[String]
  var chosen: Map[String, Int] = Map.empty
  var values: Map[String, Any] = Map.empty

  private def did(what: String): Either[EditorError, Unit] =
    done :+= what
    Right(())

  def action(id: String, label: String = "", icon: String = ""): ToolbarAction = ToolbarAction(
    id,
    if label.isEmpty then id.capitalize else label,
    () => CommandState(!unavailable(id), pressed.get(id)),
    () => did(id),
    icon = Option(icon).filter(_.nonEmpty)
  )

  def toggle(id: String, label: String = "", icon: String = ""): ToolbarAction =
    pressed = pressed.updated(id, "false")
    action(id, label, icon)

  def dialog(id: String, label: String): ToolbarDialog = ToolbarDialog(
    id,
    label,
    () => CommandState(!unavailable(id)),
    () => Right(DialogForm(label, Vector.empty, _ => Right(())))
  )

  def choice(id: String, label: String, options: (String, String)*): ToolbarChoice[String] =
    ToolbarChoice[String](
      id,
      label,
      options.toVector.map((option, icon) =>
        ToolbarOption(option, option, Option(icon).filter(_.nonEmpty))
      ),
      () => ValueState(!unavailable(id), chosen.get(id).map(options(_)._1)),
      value =>
        chosen = chosen.updated(id, options.indexWhere(_._1 == value))
        did(s"$id=$value")
    )

  def size(id: String): ToolbarValue[Double] = ToolbarValue[Double](
    id,
    "Font size",
    ValueKind.FontSize,
    () => Vector(8, 10.5, 12),
    () => ValueState(!unavailable(id), values.get(id).map(_.asInstanceOf[Double])),
    value =>
      values = values.updated(id, value)
      did(s"$id=$value")
    ,
    value => if value == value.floor then value.toLong.toString else value.toString,
    _.replace(',', '.').toDoubleOption
  )

  def colour(id: String, none: String): ToolbarValue[Option[Int]] = ToolbarValue[Option[Int]](
    id,
    id.capitalize,
    ValueKind.Color,
    () => Vector(Some(0xffff00), Some(0x00ff00), None),
    () => ValueState(!unavailable(id), values.get(id).map(_.asInstanceOf[Option[Int]])),
    value =>
      values = values.updated(id, value)
      did(s"$id=$value")
    ,
    _.fold(none)(rgb => "#" + ("000000" + rgb.toHexString).takeRight(6)),
    text =>
      if text == none then Some(None)
      else Option.when(text.startsWith("#"))(Some(Integer.parseInt(text.drop(1), 16)))
  )

  def gallery(id: String, label: String, names: String*): ToolbarGallery[String] =
    val entries = names.toVector.map(name => GalleryEntry(name, name, Preview()))
    ToolbarGallery[String](
      id,
      label,
      () => entries,
      () => ValueState(!unavailable(id), chosen.get(id).map(names(_))),
      value =>
        chosen = chosen.updated(id, names.indexOf(value))
        did(s"$id=$value")
    )

  def number(id: String, label: String): ToolbarNumber = new ToolbarNumber(
    id,
    label,
    () => ValueState(!unavailable(id), values.get(id).map(_.asInstanceOf[Double])),
    value =>
      values = values.updated(id, value)
      did(s"$id=$value")
    ,
    step = 0.5,
    min = 0,
    max = 20,
    show = value => s"$value cm",
    parse = _.stripSuffix("cm").trim.toDoubleOption
  )

  def grid(id: String, label: String): ToolbarGrid =
    new ToolbarGrid(id, label, () => CommandState(!unavailable(id)), (r, c) => did(s"$id=$r,$c"))

  val host: RibbonHost = form => opened :+= form.title

/** Words that are their keys. */
object PlainWords extends RibbonWords:
  def word(key: String): String                 = key
  def tip(id: String): Option[String]           = None
  def shortcut(id: String): Option[String]      = None
  def ariaShortcut(id: String): Option[String]  = None
  def keyTips(tab: String): Map[String, String] = Map.empty

/** The geometry of a layout as both renderers draw it, from the measures of docs/RIBBON-PLAN.md,
  * 12.3: rows of 26 px with 2 px between, the two rows of a strip spread over the panel's 82 px.
  */
object PanelGeometry:

  private val Height = 82.0
  private val Row    = 26.0

  private def widthOf(control: BoundControl): Vector[Double] = control match
    case choice: BoundControl.Choice if choice.form == ChoiceForm.Segmented =>
      choice.choice.options.map(_ => 26.0)
    case choice: BoundControl.Choice if choice.form == ChoiceForm.RadioLarge =>
      choice.choice.options.map(_ => 70.0)
    case field: BoundControl.Field          => Vector(field.width)
    case gallery: BoundControl.Gallery      => Vector(82.0 * gallery.columns + 18)
    case stepper: BoundControl.Stepper      => Vector(stepper.width)
    case button: BoundControl.Button        => Vector(wide(button.label, button.size))
    case split: BoundControl.Split          => Vector(wide(split.label, split.size) + 14)
    case menu: BoundControl.Menu            => Vector(wide(menu.label, menu.size) + 14)
    case choice: BoundControl.Choice        => Vector(wide(choice.label, choice.size) + 14)
    case _: BoundControl.Colour             => Vector(40.0)
    case heading: BoundControl.Heading      => Vector(heading.label.length * 7.0)
    case check: BoundControl.Check          => Vector(wide(check.label, ControlSize.Medium))
    case button: BoundControl.GalleryButton => Vector(wide(button.label, button.size) + 14)
    case grid: BoundControl.Grid            => Vector(wide(grid.label, grid.size) + 14)
    case _: BoundControl.Separator          => Vector(9.0)

  private def wide(label: String, size: ControlSize): Double = size match
    case ControlSize.Small  => 26
    case ControlSize.Medium => 38 + label.length * 7.0
    case ControlSize.Large  =>
      val (first, second) = RibbonLabels.lines(label)
      math.max(48, 14 + math.max(first.length, second.fold(0)(_.length)) * 6.5)

  /** The cells of a tab's groups in the given layouts, each with the control it belongs to. */
  def cells(tab: ResolvedTab, layouts: Vector[Int]): Vector[(BoundControl, FocusCell)] =
    var left = 0.0
    tab.groups.zipWithIndex.flatMap { (group, index) =>
      left += 9
      val layout = group.layouts(math.min(layouts(index), group.layouts.size - 1))
      val made   = layout.columns.zipWithIndex.flatMap { (column, at) =>
        val start = left
        val rows  = column match
          case ResolvedColumn.Tall(one)      => Vector((0.0, Height, Vector(one)))
          case ResolvedColumn.Stack(stacked) =>
            stacked.zipWithIndex.map((one, row) => (row * (Row + 2), Row, Vector(one)))
          case ResolvedColumn.Strip(rows) =>
            val space = (Height - rows.size * Row) / (rows.size + 1)
            rows.zipWithIndex.map((row, line) => (space + line * (Row + space), Row, row))
        val drawn = rows.flatMap { (top, height, row) =>
          var x = start
          row.flatMap { control =>
            val boxes = widthOf(control).map { width =>
              val box = Box(x, top, width, height)
              x += width + 1
              control -> FocusCell(index, at, box)
            }
            boxes.filter(_._1.focusable)
          }
        }
        left = drawn.map(_._2.box.right).maxOption.getOrElse(start) + 6
        drawn
      }
      left += 4
      made
    }
