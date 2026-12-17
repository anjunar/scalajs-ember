package ember.editor.ribbon

/** A ribbon: its tabs in order, and the items that are there whichever tab is shown
  * (docs/RIBBON-PLAN.md, section 5). It names the editor's items by id and holds no command: what
  * an editor does not have is left out when the ribbon is resolved ([[RibbonResolver]]).
  *
  * The definition's types are final classes with `with…` methods and no case classes, so that they
  * can gain members in 3.x (D-RB4).
  *
  * @param tabs
  *   the tabs, the contextual ones among them; a strip shows those after the others
  * @param quickAccess
  *   ids of the items at the start of the strip
  * @param hidden
  *   ids of items left out on purpose: they do not go to the tab "More"
  * @param icons
  *   icon names by item id, or by `id:n` for the option `n` of a choice. A name given here wins
  *   over the one the item carries.
  */
final class Ribbon(
    val tabs: Vector[RibbonTab],
    val quickAccess: Vector[String] = Vector("undo", "redo"),
    val hidden: Set[String] = Set.empty,
    val icons: Map[String, String] = Map.empty
):

  /** The tab `id`, if there is one. */
  def tab(id: String): Option[RibbonTab] = tabs.find(_.id == id)

  def withTabs(tabs: Vector[RibbonTab]): Ribbon = new Ribbon(tabs, quickAccess, hidden, icons)

  def withQuickAccess(items: Vector[String]): Ribbon = new Ribbon(tabs, items, hidden, icons)

  def withHidden(items: Set[String]): Ribbon = new Ribbon(tabs, quickAccess, items, icons)

  def withIcons(icons: Map[String, String]): Ribbon = new Ribbon(tabs, quickAccess, hidden, icons)

  /** This ribbon with the tab `id` changed by `change`: what an application customises with. */
  def mapTab(id: String)(change: RibbonTab => RibbonTab): Ribbon =
    withTabs(tabs.map(tab => if tab.id == id then change(tab) else tab))

  /** This ribbon without the tab `id`. Its items go to the tab "More" unless they are hidden. */
  def withoutTab(id: String): Ribbon = withTabs(tabs.filterNot(_.id == id))

/** A named set of groups.
  *
  * @param id
  *   a stable name, `"home"`
  * @param label
  *   the tab's name in the user's language
  * @param context
  *   what makes the tab contextual: it is in the strip only while its context holds
  * @param scaling
  *   ids of groups in the order in which they give up width, each once per step it may take
  *   ([[RibbonScaling]])
  * @param touch
  *   the items a phone's quick bar shows while this tab leads (section 15; RB6)
  */
final class RibbonTab(
    val id: String,
    val label: String,
    val groups: Vector[RibbonGroup],
    val context: Option[RibbonContext] = None,
    val scaling: Vector[String] = Vector.empty,
    val touch: Vector[String] = Vector.empty
):

  /** The group `id`, if there is one. */
  def group(id: String): Option[RibbonGroup] = groups.find(_.id == id)

  def withLabel(label: String): RibbonTab =
    new RibbonTab(id, label, groups, context, scaling, touch)

  def withGroups(groups: Vector[RibbonGroup]): RibbonTab =
    new RibbonTab(id, label, groups, context, scaling, touch)

  def withContext(context: Option[RibbonContext]): RibbonTab =
    new RibbonTab(id, label, groups, context, scaling, touch)

  def withScaling(scaling: Vector[String]): RibbonTab =
    new RibbonTab(id, label, groups, context, scaling, touch)

  def withTouch(touch: Vector[String]): RibbonTab =
    new RibbonTab(id, label, groups, context, scaling, touch)

  /** This tab with the group `id` changed by `change`. */
  def mapGroup(id: String)(change: RibbonGroup => RibbonGroup): RibbonTab =
    withGroups(groups.map(group => if group.id == id then change(group) else group))

/** While `active` holds, the context's tab is in the strip.
  *
  * @param select
  *   when the tab is selected by itself
  * @param leave
  *   the id of the item that ends the context, as the one that closes a header: `Esc` in the
  *   document runs it, and its button is the one the tab's panel points to (section 6.2)
  */
final class RibbonContext(
    val id: String,
    val active: () => Boolean,
    val select: ContextSelect,
    val leave: Option[String] = None
)

/** When a contextual tab is selected without the user choosing it (D-RB14). */
enum ContextSelect:

  /** Never: the tab appears and waits. The table tab, since typing in a table is the common case.
    */
  case Never

  /** When its context begins: a header or a footer, since entering one is a deliberate act. */
  case OnEnter

  /** When its object is activated, by a double click: a picture. */
  case OnActivate

/** Controls that belong together, under one label.
  *
  * @param layouts
  *   the group's arrangements, the widest first, each with the same items; the group as one button
  *   that opens it is implied as the last
  * @param launcher
  *   the id of the dialog item the small arrow in the group's corner opens
  * @param icon
  *   the icon of the group as a button; the first item's where none is given
  * @param essentials
  *   what the single line shows of the group, the one it keeps to the last first (section 8.2);
  *   empty for the group's items as they stand
  */
final class RibbonGroup(
    val id: String,
    val label: String,
    val layouts: Vector[GroupLayout],
    val launcher: Option[String] = None,
    val icon: Option[String] = None,
    val essentials: Vector[String] = Vector.empty
):

  /** The ids of the items of the widest layout, in order, without the launcher's. */
  def items: Vector[String] = layouts.headOption.fold(Vector.empty)(_.items)

  def withLabel(label: String): RibbonGroup =
    new RibbonGroup(id, label, layouts, launcher, icon, essentials)

  def withLayouts(layouts: Vector[GroupLayout]): RibbonGroup =
    new RibbonGroup(id, label, layouts, launcher, icon, essentials)

  def withLauncher(launcher: Option[String]): RibbonGroup =
    new RibbonGroup(id, label, layouts, launcher, icon, essentials)

  def withIcon(icon: Option[String]): RibbonGroup =
    new RibbonGroup(id, label, layouts, launcher, icon, essentials)

  def withEssentials(essentials: Vector[String]): RibbonGroup =
    new RibbonGroup(id, label, layouts, launcher, icon, essentials)

/** One arrangement of a group in the panel's three rows: columns side by side. */
final class GroupLayout(val columns: Vector[Column]):

  /** The controls in reading order: column by column, each from top to bottom. */
  def controls: Vector[Control] = columns.flatMap(_.controls)

  /** The ids of the items it shows, its menus' among them, in order and once each. */
  def items: Vector[String] = controls.flatMap(_.items).distinct

object GroupLayout:

  /** A layout of the given columns. */
  def of(columns: Column*): GroupLayout = new GroupLayout(columns.toVector)

/** A column of a [[GroupLayout]]. */
enum Column:

  /** One control over the panel's full height. */
  case Tall(control: Control)

  /** Up to three controls, one per row. */
  case Stack(stacked: Vector[Control])

  /** Two or three rows of controls that sit side by side. */
  case Strip(rows: Vector[Vector[Control]])

  /** The column's controls in reading order. */
  def controls: Vector[Control] = this match
    case Tall(control)  => Vector(control)
    case Stack(stacked) => stacked
    case Strip(rows)    => rows.flatten

object Column:

  /** A stack of the given controls. */
  def stack(controls: Control*): Column = Column.Stack(controls.toVector)

  /** A strip of the given rows. */
  def strip(rows: Vector[Control]*): Column = Column.Strip(rows.toVector)
