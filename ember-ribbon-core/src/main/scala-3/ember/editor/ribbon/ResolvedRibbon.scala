package ember.editor.ribbon

/** A ribbon bound to an editor's items: what a renderer draws (docs/RIBBON-PLAN.md, 5.5). Nothing
  * in it is empty: a control without its item, and what holds nothing without it, is left out.
  *
  * @param quickAccess
  *   the commands at the start of the strip
  * @param reports
  *   what could not be placed or bound; an application's tests assert that it is empty
  */
final class ResolvedRibbon private[ribbon] (
    val tabs: Vector[ResolvedTab],
    val quickAccess: Vector[BoundCommand],
    val reports: Vector[RibbonReport]
):

  /** The tab `id`, if the ribbon has it. */
  def tab(id: String): Option[ResolvedTab] = tabs.find(_.id == id)

  /** The ids of every item the ribbon shows, the launchers' among them. */
  def items: Set[String] =
    quickAccess.map(_.id).toSet ++ tabs.flatMap(_.groups).flatMap(_.items)

  /** A command or a dialog the ribbon shows, in a button, a menu or a launcher, by its id. */
  def command(id: String): Option[BoundCommand] =
    def inMenu(entries: Vector[BoundEntry]): Vector[BoundCommand] =
      entries.collect { case entry: BoundEntry.Command => entry.command }
    def of(control: BoundControl): Vector[BoundCommand] = control match
      case c: BoundControl.Button        => Vector(c.command)
      case c: BoundControl.Split         => c.command +: inMenu(c.menu)
      case c: BoundControl.Menu          => inMenu(c.entries)
      case c: BoundControl.Choice        => inMenu(c.extra)
      case c: BoundControl.Gallery       => inMenu(c.extra)
      case c: BoundControl.GalleryButton => inMenu(c.extra)
      case c: BoundControl.Grid          => inMenu(c.extra)
      case c: BoundControl.Check         => Vector(c.command)
      case _                             => Vector.empty
    val groups = tabs.iterator.flatMap(_.groups)
    (quickAccess.iterator ++ groups.flatMap(group =>
      group.launcher.iterator ++ group.layouts.head.controls.iterator.flatMap(of)
    )).find(_.id == id)

/** A tab bound to the editor's items.
  *
  * @param leave
  *   of a contextual tab: the command that ends its context, where the editor has it
  */
final class ResolvedTab private[ribbon] (
    val id: String,
    val label: String,
    val context: Option[RibbonContext],
    val groups: Vector[ResolvedGroup],
    val order: Vector[Int],
    val touch: Vector[String],
    val leave: Option[BoundCommand] = None
):

  /** The tab's name without soft hyphens. */
  val name: String = RibbonLabels.plain(label)

  def isContextual: Boolean = context.isDefined

/** A group: its layouts, the widest first.
  *
  * @param order
  *   of a [[ResolvedTab]]: the groups' indices in the order in which they take their next layout
  */
final class ResolvedGroup private[ribbon] (
    val id: String,
    val label: String,
    val icon: Option[String],
    val layouts: Vector[ResolvedLayout],
    val launcher: Option[BoundCommand],
    val essentials: Vector[BoundControl]
):

  /** The group's name without soft hyphens. */
  val name: String = RibbonLabels.plain(label)

  /** The ids of its items, the launcher's last. */
  def items: Vector[String] = (layouts.head.items ++ launcher.map(_.id)).distinct

  /** Whether the group holds something its essentials do not show: the single line then puts an
    * arrow after them that opens the whole group.
    */
  def hasMore: Boolean = more(essentials.size)

  /** Whether the group holds something its first `count` essentials do not show (8.2). */
  def more(count: Int): Boolean = essentialsCover(count) < items.size

  /** What the single line shows of the group when it keeps `count` of its essentials: those it
    * keeps longest, in the order of the group's widest layout, so that a control stands where the
    * classic ribbon has it (8.2).
    */
  def line(count: Int): Vector[BoundControl] =
    val kept = essentials.take(count)
    layouts.head.controls.filter(control => kept.exists(_ eq control))

  /** What the group's arrow in the line stands for when `count` essentials show: the controls of
    * the widest layout that the line does not show.
    */
  def folded(count: Int): Vector[BoundControl] =
    val kept = essentials.take(count)
    layouts.head.controls.filter(control => control.focusable && !kept.exists(_ eq control))

  /** How many of the group's items its first `count` essentials show. */
  private[ribbon] def essentialsCover(count: Int): Int =
    essentials.take(count).flatMap(_.items).distinct.count(items.contains)

final class ResolvedLayout private[ribbon] (val columns: Vector[ResolvedColumn]):

  /** The controls in reading order, headings and separators among them. */
  def controls: Vector[BoundControl] = columns.flatMap(_.controls)

  def items: Vector[String] = controls.flatMap(_.items).distinct

enum ResolvedColumn:
  case Tall(control: BoundControl)
  case Stack(stacked: Vector[BoundControl])
  case Strip(rows: Vector[Vector[BoundControl]])

  def controls: Vector[BoundControl] = this match
    case Tall(control)  => Vector(control)
    case Stack(stacked) => stacked
    case Strip(rows)    => rows.flatten
