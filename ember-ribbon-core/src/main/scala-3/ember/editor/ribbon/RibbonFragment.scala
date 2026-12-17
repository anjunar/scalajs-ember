package ember.editor.ribbon

/** What a module or an application adds to a ribbon (docs/RIBBON-PLAN.md, 5.4): tabs, groups for a
  * tab that is there, items for the quick access area, items to leave out and icons. Fragments are
  * merged in order by [[RibbonMerge]].
  *
  * @param tabs
  *   tabs and where they go. A tab whose id is there already joins it: its groups go into that tab.
  * @param groups
  *   groups for the tab of the given id, and where they go in it. A group whose id is there already
  *   joins that group: its layouts' columns go after that group's.
  */
final class RibbonFragment(
    val tabs: Vector[(RibbonTab, Place)] = Vector.empty,
    val groups: Vector[(String, RibbonGroup, Place)] = Vector.empty,
    val quickAccess: Vector[String] = Vector.empty,
    val hidden: Set[String] = Set.empty,
    val icons: Map[String, String] = Map.empty
):

  def withTabs(tabs: (RibbonTab, Place)*): RibbonFragment =
    new RibbonFragment(tabs.toVector, groups, quickAccess, hidden, icons)

  def withGroups(groups: (String, RibbonGroup, Place)*): RibbonFragment =
    new RibbonFragment(tabs, groups.toVector, quickAccess, hidden, icons)

  def withQuickAccess(items: String*): RibbonFragment =
    new RibbonFragment(tabs, groups, items.toVector, hidden, icons)

  def withHidden(items: String*): RibbonFragment =
    new RibbonFragment(tabs, groups, quickAccess, items.toSet, icons)

  def withIcons(icons: Map[String, String]): RibbonFragment =
    new RibbonFragment(tabs, groups, quickAccess, hidden, icons)

object RibbonFragment:

  /** Nothing. */
  val empty: RibbonFragment = new RibbonFragment()

/** Where a tab or a group goes among the others. */
enum Place:

  /** Before all others. */
  case First

  /** After all others. */
  case Last

  /** Before the first of `ids` that is there; with none of them, at the end. */
  case Before(ids: String*)

  /** After the first of `ids` that is there; with none of them, at the end. Several ids say what to
    * do where a neighbour is missing: after "layout", or else after "insert".
    */
  case After(ids: String*)

/** Something of a definition that could not be placed or bound. Reports are values for an
  * application's tests; nothing is thrown at a user.
  */
enum RibbonReport:

  /** None of the ids a [[Place]] names is there: the tab or group went to the end. */
  case UnknownPlace(what: String, names: Vector[String])

  /** A group for a tab that is not there. Its items go to the tab "More". */
  case UnknownTab(tab: String, group: String)

  /** Two tabs of one ribbon, or two groups of one tab, with the same id, in one definition. */
  case Duplicate(what: String)

  /** A control whose form the kind of its item cannot fill, with the reason. */
  case WrongForm(item: String, reason: String)

  /** A layout that does not hold the same items as the group's widest one. */
  case LayoutItems(tab: String, group: String, layout: Int, missing: Vector[String])

  /** An item of the toolbar's that no control places, where the ribbon has no tab "More". */
  case NotPlaced(item: String)
