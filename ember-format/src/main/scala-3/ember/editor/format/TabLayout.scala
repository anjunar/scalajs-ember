package ember.editor.format

import ember.editor.core.Length

/** Where a tab goes: the stop it reaches and how far it advances (docs/WORD-LEVEL-PLAN.md, 5.6).
  *
  * The rule is Word's, and both views follow it, so that a tab ends at the same place in the
  * browser and on JavaFX: a tab goes to the first custom stop behind the place it starts at; behind
  * the last custom stop it goes to the next default stop, every [[DefaultInterval]] from the start
  * margin (a custom stop clears the default stops before it). Bar stops are no stops: Word draws
  * them as a line and passes over them. The hanging indent is a custom stop already, put there by
  * the resolver (17.3.1).
  *
  * Positions are in one unit, which the view chooses (CSS pixels in both), and count from the start
  * margin, the edge of the column, never from the paragraph's indent.
  */
object TabLayout:

  /** The default interval when the settings name none: half an inch, as in Word's template. */
  val DefaultInterval: Length = Length.emu(Length.PerInch / 2)

  /** A tab that starts this close before a stop goes past it: what is measured is not exact. */
  val Tolerance: Double = 0.05

  /** The stop a tab reaches, in the view's unit. */
  final case class Target(position: Double, align: TabAlign, leader: TabLeader)

  /** The stop a tab that starts at `from` reaches.
    *
    * @param stops
    *   the paragraph's resolved stops (`ResolvedBlockFormat.tabStops`), in order
    * @param unit
    *   a length in the view's unit
    * @param interval
    *   the default interval in the view's unit
    */
  def target(
      stops: Vector[TabStop],
      from: Double,
      unit: Length => Double,
      interval: Double
  ): Target =
    stops.iterator
      .filterNot(_.align == TabAlign.Bar)
      .map(stop => Target(unit(stop.position), stop.align, stop.leader))
      .find(_.position > from + Tolerance)
      .getOrElse {
        val last = stops.lastOption.map(stop => unit(stop.position)).getOrElse(0.0)
        val past = math.max(from, last)
        val step = math.max(interval, 1.0)
        Target((math.floor((past + Tolerance) / step) + 1) * step, TabAlign.Start, TabLeader.Blank)
      }

  /** How far a tab that starts at `from` advances to reach `target`.
    *
    * @param after
    *   the width of the text behind the tab up to the next tab or the end of the line, which a
    *   centred, an end and a decimal stop line up
    * @param toDecimal
    *   the width of that text up to its decimal separator, if it has one; without one a decimal
    *   stop lines the text up as an end stop does
    * @return
    *   never less than zero: text that does not fit before an end or centre stop starts where the
    *   tab starts
    */
  def advance(target: Target, from: Double, after: Double, toDecimal: Option[Double]): Double =
    val start = target.align match
      case TabAlign.End     => target.position - after
      case TabAlign.Center  => target.position - after / 2
      case TabAlign.Decimal => target.position - toDecimal.getOrElse(after)
      case _                => target.position
    math.max(0.0, start - from)

  /** The separator a decimal stop lines up: the first full stop or comma behind the tab. */
  def decimalIn(text: String): Option[Int] =
    val at = text.indexWhere(char => char == '.' || char == ',')
    Option.when(at >= 0)(at)
