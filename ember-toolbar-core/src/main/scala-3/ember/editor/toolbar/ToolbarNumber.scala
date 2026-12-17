package ember.editor.toolbar

import ember.editor.core.*

/** A number that steps, with a unit: an indent, a spacing, a width, the zoom (docs/RIBBON-PLAN.md,
  * 5.6). A ribbon draws it as a field with two step buttons. The toolbars skip the kind.
  *
  * A final class and no case class, so that it can gain members in 3.x (D-RB4).
  *
  * @param step
  *   what a step button adds; a step goes to the next multiple of it
  * @param min
  *   the smallest value, and where a mixed selection starts from
  * @param max
  *   the largest value
  * @param show
  *   a value as the field shows it, with its unit: `1,25 cm`
  * @param parse
  *   what the user typed, with the unit or without it; a text that does not parse is not set
  */
final class ToolbarNumber(
    val id: String,
    val label: String,
    val state: () => ValueState[Double],
    val set: Double => Either[EditorError, Unit],
    val step: Double,
    val min: Double,
    val max: Double,
    val show: Double => String,
    val parse: String => Option[Double],
    val icon: Option[String] = None
) extends ToolbarItem:

  /** The value inside `min` and `max` nearest to `value`. */
  def within(value: Double): Double = math.max(min, math.min(max, value))

  /** Where a step button goes from `current`: the next multiple of `step` in its direction, inside
    * `min` and `max`. Where the selection holds several values it starts from zero, or from the
    * bound nearest to zero.
    */
  def next(current: Option[Double], up: Boolean): Double =
    val from = current.getOrElse(within(0.0)) / step
    // A value a hair beside a multiple, as a length read back from its unit is, counts as on it.
    val near   = math.rint(from)
    val on     = math.abs(from - near) < 1e-6
    val target =
      if up then if on then near + 1 else math.ceil(from)
      else if on then near - 1
      else math.floor(from)
    within(target * step)
