package ember.editor.ribbon

/** What the single line shows at a width (docs/RIBBON-PLAN.md, 8.2): like [[RibbonScaling]] a pure
  * function of the width.
  *
  * Each group shows its essentials, the first of them kept to the last. When the width is short,
  * the group that shows the most gives up its last one, the later of two that show as many, until
  * the line fits or every group shows one. Then whole groups go into the overflow, the last first;
  * the first group stays.
  */
object SingleLine:

  /** A group's widths: each essential in the order in which the group keeps them, and the arrow
    * that opens the whole group, where `more` says for a number shown whether the group has more.
    */
  final class Group(val essentials: Vector[Double], val arrow: Double, val more: Int => Boolean)

  /** The line at a width.
    *
    * @param shown
    *   how many essentials each group shows; zero for a group in the overflow
    * @param width
    *   what the line takes
    */
  final case class Line(shown: Vector[Int], width: Double):

    /** Whether the group `index` is in the overflow. */
    def overflows(index: Int): Boolean = shown(index) == 0

  /** @param gap
    *   between two controls of a group
    * @param divider
    *   what a group adds after its controls
    * @param overflow
    *   the overflow button's width, which the line always keeps
    */
  def solve(
      groups: Vector[Group],
      gap: Double,
      divider: Double,
      overflow: Double,
      width: Double
  ): Line =
    val shown = groups.map(_.essentials.size).toArray

    def widthOf(index: Int): Double =
      val group = groups(index)
      val count = shown(index)
      if count == 0 then 0.0
      else
        group.essentials.take(count).sum + gap * (count - 1) +
          (if group.more(count) then group.arrow else 0.0) + divider

    def total: Double = groups.indices.iterator.map(widthOf).sum + overflow

    var shrinking = true
    while shrinking && total > width do
      val most = shown.maxOption.getOrElse(0)
      if most <= 1 then shrinking = false
      else shown(shown.lastIndexOf(most)) -= 1

    var last = groups.size - 1
    while total > width && last > 0 do
      shown(last) = 0
      last -= 1
    Line(shown.toVector, total)
