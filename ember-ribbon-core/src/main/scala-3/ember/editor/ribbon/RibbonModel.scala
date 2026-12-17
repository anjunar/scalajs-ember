package ember.editor.ribbon

/** What a renderer asks the ribbon's texts for, by key and by id (docs/RIBBON-PLAN.md, 5.8). */
trait RibbonWords:

  /** The ribbon's own word for a key: `ribbon-collapse`. */
  def word(key: String): String

  /** The line of help of a control, for its screen tip. */
  def tip(id: String): Option[String]

  /** The keys that do what a control does, as they are written for the user: `Strg+B`. */
  def shortcut(id: String): Option[String]

  /** The same for `aria-keyshortcuts`: `Control+B`. */
  def ariaShortcut(id: String): Option[String]

  /** The key tips a language fixes by hand, for a tab or for the strip ([[RibbonModel.StripTips]]).
    */
  def keyTips(tab: String): Map[String, String]

/** The ribbon of one editor without a screen: its tabs, what is selected, collapsed and remembered,
  * and its key tips. Both renderers hold one and draw what it says.
  *
  * @param initial
  *   what the ribbon remembers from before
  * @param changed
  *   called with the state after it changed, for an application that stores it
  */
final class RibbonModel(
    val ribbon: ResolvedRibbon,
    val words: RibbonWords,
    initial: RibbonState = new RibbonState(),
    changed: RibbonState => Unit = _ => ()
):

  private var remembered: RibbonState = initial
  private var tabs: TabSelection      =
    val fixed = ribbon.tabs.filterNot(_.isContextual)
    val start =
      initial.tab.filter(id => fixed.exists(_.id == id)).orElse(fixed.headOption.map(_.id))
    TabSelection(start.getOrElse(""))

  /** What the ribbon remembers. */
  def state: RibbonState = remembered

  private def remember(next: RibbonState): Unit =
    if next != remembered then
      remembered = next
      changed(next)

  // ---------------------------------------------------------------------------------------------
  // Tabs
  // ---------------------------------------------------------------------------------------------

  /** The tabs in the strip now: the fixed ones, then those whose context holds. */
  def strip: Vector[ResolvedTab] = RibbonContexts.strip(ribbon.tabs, tabs.active)

  /** The selected tab; none for a ribbon without one. */
  def selected: Option[ResolvedTab] = strip.find(_.id == tabs.selected)

  /** Whether the ribbon draws its strip: with one tab and no more it does not (8.3). */
  def hasStrip: Boolean = ribbon.tabs.count(!_.isContextual) > 1

  /** Selects a tab of the strip. */
  def select(id: String): Unit =
    tabs = RibbonContexts.select(ribbon.tabs, tabs, id)
    rememberTab()

  /** Asks the contexts whether they hold, after a change of the document or the selection.
    *
    * @return
    *   the tabs that appeared, to be announced once
    */
  def followContexts(): Vector[ResolvedTab] =
    val holds = ribbon.tabs.flatMap(_.context).filter(_.active()).map(_.id).toSet
    if holds == tabs.active then Vector.empty
    else
      val (next, appeared) = RibbonContexts.update(ribbon.tabs, tabs, holds)
      tabs = next
      appeared

  /** The object of a context was activated, by a double click on a picture. */
  def activate(context: String): Unit =
    tabs = RibbonContexts.activate(ribbon.tabs, tabs, context)

  /** The command that ends a context that holds, where it can be used: what `Esc` in the document
    * runs, as the button that closes a header does (6.2). Of two contexts the one whose tab stands
    * last.
    */
  def leave: Option[BoundCommand] =
    strip.reverseIterator.flatMap(_.leave).find(_.state.enabled)

  /** What a screen reader hears of the tabs [[followContexts]] told of, in one line (6.2). */
  def announcement(appeared: Vector[ResolvedTab]): Option[String] =
    appeared.map(_.name) match
      case Vector()    => None
      case Vector(one) => Some(words.word("ribbon-context").replace("%s", one))
      case several     => Some(words.word("ribbon-contexts").replace("%s", several.mkString(", ")))

  // A contextual tab is not where a ribbon starts the next time.
  private def rememberTab(): Unit =
    selected.filterNot(_.isContextual).foreach(tab => remember(state.withTab(Some(tab.id))))

  // ---------------------------------------------------------------------------------------------
  // What is remembered
  // ---------------------------------------------------------------------------------------------

  /** Whether only the tabs show, and the panel over the document when one is clicked. */
  def collapsed: Boolean = state.collapsed

  def collapsed_=(on: Boolean): Unit = remember(state.withCollapsed(on))

  /** The colour the main part of a colour control applies: the one used last, or where the control
    * starts.
    */
  def colourOf(control: BoundControl.Colour): Int =
    state.colours.getOrElse(
      control.id,
      control.offers match
        case ColourChoice.Suggested =>
          control.colour.suggestions.headOption.getOrElse(Palette.Start)
        case ColourChoice.Tints => Palette.Start
    )

  /** The colours a control was given before, the last one first. */
  def recentColours(control: BoundControl.Colour): Vector[Int] =
    state.recentColours.getOrElse(control.id, Vector.empty)

  /** A control was given a colour. */
  def usedColour(control: BoundControl.Colour, rgb: Int): Unit =
    remember(state.withColour(control.id, rgb))

  /** The symbols used last, or the ones a gallery starts with. */
  def recentSymbols: Vector[String] =
    if state.recentSymbols.nonEmpty then state.recentSymbols else Symbols.start

  def usedSymbol(symbol: String): Unit = remember(state.withSymbol(symbol))

  // ---------------------------------------------------------------------------------------------
  // Key tips
  // ---------------------------------------------------------------------------------------------

  private var assigned = Map.empty[String, Map[String, String]]

  /** The tips of the first level: the tabs by their ids, the quick access items by theirs, and the
    * strip's menu as [[RibbonModel.Menu]]. Assigned over every tab, so that a contextual tab
    * changes no other's.
    */
  def stripTips: Map[String, String] =
    assigned.getOrElse(
      RibbonModel.StripTips, {
        val fixed = words.keyTips(RibbonModel.StripTips) ++
          ribbon.quickAccess.take(9).zipWithIndex.map((item, at) => item.id -> (at + 1).toString)
        val targets = ribbon.tabs.map(tab => TipTarget(RibbonModel.tabTip(tab.id), tab.name)) :+
          TipTarget(RibbonModel.Menu, words.word("ribbon-menu"))
        val tips = KeyTips.assign(
          targets ++ ribbon.quickAccess.map(item => TipTarget(item.id, item.name)),
          fixed
        )
        assigned = assigned.updated(RibbonModel.StripTips, tips)
        tips
      }
    )

  /** The tips of a tab's controls, by control id, by `id:n` for an option and by the launcher's id.
    */
  def controlTips(tab: ResolvedTab): Map[String, String] =
    assigned.getOrElse(
      tab.id, {
        val tips = KeyTips.assign(KeyTips.targets(tab), words.keyTips(tab.id))
        assigned = assigned.updated(tab.id, tips)
        tips
      }
    )

object RibbonModel:

  /** The key of the first level's tips in [[RibbonWords.keyTips]]. */
  val StripTips: String = "strip"

  /** The id of the strip's menu among the tips. */
  val Menu: String = "ribbon-menu"

  /** A tab among the tips of the strip: a tab and an item may have one id. */
  def tabTip(id: String): String = s"tab:$id"
