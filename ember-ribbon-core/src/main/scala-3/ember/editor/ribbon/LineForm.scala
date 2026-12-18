package ember.editor.ribbon

import ember.editor.toolbar.ValueKind

/** How a control is drawn in the single line (docs/RIBBON-PLAN.md, 8.2): small, whatever its size
  * in the panel, and in one piece where the panel spreads it out. The form follows from the control
  * alone, so both renderers draw the same line.
  */
enum LineForm:

  /** The icon alone, or the label where the control has no icon: a command, a toggle, a dialog. */
  case Button

  /** The icon and, joined to it, the arrow to the related items. */
  case Split

  /** The icon with an arrow: it opens a menu, a gallery or a grid. */
  case Menu

  /** A choice the panel draws as one button per option: here one button with the current option's
    * icon, which opens them all as a menu.
    */
  case Current

  /** A list that shows the current entry: a choice drawn as a list, and the gallery, which opens
    * whole with its previews.
    */
  case List

  /** A text to type in, with its list. */
  case Field

  /** The colour's glyph over its bar, and the arrow to the swatches. */
  case Colour

  /** A number with its two steps, the control's icon before it in place of the panel's caption. */
  case Stepper

  /** A check box with its label. */
  case Check

object LineForm:

  def of(control: BoundControl): LineForm = control match
    case _: BoundControl.Split                                => Split
    case _: BoundControl.Menu                                 => Menu
    case _: BoundControl.GalleryButton | _: BoundControl.Grid => Menu
    case choice: BoundControl.Choice                          =>
      choice.form match
        case ChoiceForm.Segmented | ChoiceForm.RadioLarge => Current
        case ChoiceForm.MenuButton                        => Menu
        case ChoiceForm.Dropdown                          => List
    case _: BoundControl.Gallery => List
    case _: BoundControl.Field   => Field
    case _: BoundControl.Colour  => Colour
    case _: BoundControl.Stepper => Stepper
    case _: BoundControl.Check   => Check
    case _                       => Button

  /** The width of a field in the line, in pixels: a font's name, or a size (canvas, "Einzeilig und
    * Mail").
    */
  def fieldWidth(kind: ValueKind): Double = if kind == ValueKind.FontSize then 52 else 124

  /** The width of a list in the line. */
  val ListWidth: Double = 132

  /** The width of a number's field in the line, its steps included. */
  val StepperWidth: Double = 84

  /** What the keyboard's focus stands on in the line and key tips name, for a control in its line
    * form: the control itself, by its id. A choice whose options are buttons in the panel is one
    * stop here, which holds the options.
    */
  def holds(control: BoundControl): Vector[String] = control match
    case choice: BoundControl.Choice if of(choice) == Current =>
      choice.choice.options.indices.map(index => s"${choice.id}:$index").toVector ++ choice.items
    case other => other.items
