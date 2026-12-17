package ember.editor.ribbon

/** Which layout each group of a tab takes at a width (docs/RIBBON-PLAN.md, section 7): a pure
  * function of the width, so that the same width always gives the same ribbon, on both platforms,
  * whether the window grew or shrank to it.
  *
  * Every group starts at its widest layout. The tab's order is walked, one group one step at a
  * time, until the groups fit. Where the order ends first, the groups collapse from the end of the
  * tab. A layout that is no narrower than the one before it is skipped: a label beside an icon may
  * be wider than the same label under it, and a collapsed button wider than two small icons.
  */
object RibbonScaling:

  /** What counts as narrower, in pixels: less is the rounding of a measurement. */
  val Narrower: Double = 0.5

  /** The layouts of a group a narrower width can step through: indices into its widths, each
    * narrower than the one before.
    */
  def ladder(widths: Vector[Double]): Vector[Int] =
    widths.indices.foldLeft(Vector.empty[Int]) { (kept, index) =>
      if kept.lastOption.forall(last => widths(index) < widths(last) - Narrower) then kept :+ index
      else kept
    }

  /** The layout of each group for `width`.
    *
    * @param widths
    *   each group's layouts' measured widths, the widest layout first and the collapsed button's
    *   last
    * @param order
    *   indices of groups in the order in which they take their next layout, each once per step
    * @param gap
    *   the space between two groups
    * @return
    *   an index into each group's widths. Where even the narrowest do not fit, the narrowest: the
    *   panel then scrolls.
    */
  def solve(
      widths: Vector[Vector[Double]],
      order: Vector[Int],
      gap: Double,
      width: Double
  ): Vector[Int] =
    val ladders = widths.map(ladder)
    val at      = Array.fill(widths.size)(0)
    val room    = width - gap * math.max(0, widths.size - 1)

    def total: Double =
      widths.indices.iterator.map(group => widths(group)(ladders(group)(at(group)))).sum

    def step(group: Int): Boolean =
      val more = at(group) < ladders(group).size - 1
      if more then at(group) += 1
      more

    // The tab's own order, then the groups from its end, each down to its last step.
    val rest =
      widths.indices.reverseIterator.flatMap(group => Iterator.fill(widths(group).size)(group))
    val steps = order.iterator.filter(widths.indices.contains) ++ rest
    while total > room && steps.hasNext do step(steps.next()): Unit
    widths.indices.map(group => ladders(group)(at(group))).toVector

  /** The width the groups take in the given layouts. */
  def used(widths: Vector[Vector[Double]], layouts: Vector[Int], gap: Double): Double =
    widths.indices.iterator.map(group => widths(group)(layouts(group))).sum +
      gap * math.max(0, widths.size - 1)
