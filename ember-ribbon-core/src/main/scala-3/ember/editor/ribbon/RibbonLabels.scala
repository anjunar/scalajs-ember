package ember.editor.ribbon

/** How the ribbon writes a label (docs/RIBBON-PLAN.md, 10.2 and 12.3): in the panel a dialog's
  * label has no ellipsis, in a menu it ends in one; a large button's label breaks once, at a place
  * the text names.
  */
object RibbonLabels:

  /** The place in a word where a large button's label may break: the soft hyphen. */
  val SoftHyphen: Char = '­'

  private val Ellipsis = "…"

  /** Labels up to this length stay on one line. */
  val OneLine: Int = 11

  /** A label as the panel and a screen tip write it: without the ellipsis of a dialog's. */
  def panel(label: String): String = label.stripSuffix(Ellipsis).stripSuffix("...").trim

  /** The label of a dialog in a menu: with an ellipsis. */
  def dialogEntry(label: String): String = plain(panel(label)) + Ellipsis

  /** A label without its soft hyphens: what a screen reader and a single line get. */
  def plain(label: String): String = label.filterNot(_ == SoftHyphen)

  /** The one or two lines of a large button's label. It breaks at the space or the soft hyphen that
    * leaves the shorter longer line, the first of two that are as good; a soft hyphen it breaks at
    * shows as a hyphen, unless it stands after one. A label of up to [[OneLine]] characters, or
    * with no such place, stays whole.
    */
  def lines(label: String): (String, Option[String]) =
    val text = panel(label)
    if plain(text).length <= OneLine then (plain(text), None)
    else
      val breaks = text.indices.toVector.filter(at => text(at) == ' ' || text(at) == SoftHyphen)
      val halves = breaks.map { at =>
        val hyphen = if text(at) == SoftHyphen && !text.take(at).endsWith("-") then "-" else ""
        (plain(text.take(at)) + hyphen, plain(text.drop(at + 1)))
      }
      halves.filter((first, second) => first.nonEmpty && second.nonEmpty) match
        case Vector() => (plain(text), None)
        case some     =>
          val (first, second) = some.minBy((first, second) => math.max(first.length, second.length))
          (first, Some(second))
