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
  * how it is drawn at a width, and its key tips. Both renderers hold one and draw what it says.
  *
  * @param initial
  *   what the ribbon remembers from before
  * @param changed
  *   called with the state after it changed, for an application that stores it
  * @param mode
  *   the mode the application wants; `Auto` leaves it to the user and to the width (8.1)
  * @param density
  *   the density the application wants; `Auto` goes by the pointer (8.4)
  */
final class RibbonModel(
    val ribbon: ResolvedRibbon,
    val words: RibbonWords,
    initial: RibbonState = new RibbonState(),
    changed: RibbonState => Unit = _ => (),
    mode: RibbonMode = RibbonMode.Auto,
    density: RibbonDensity = RibbonDensity.Auto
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

  /** The contextual tabs a ribbon without a strip shows as chips at the end of its line, while
    * their contexts hold (8.3): each opens its groups as a popup. With a strip there are none, for
    * the tabs stand in it.
    */
  def chips: Vector[ResolvedTab] =
    if hasStrip then Vector.empty else strip.filter(_.isContextual)

  /** Selects a tab of the strip. A ribbon without a strip keeps its one tab: a chip opens. */
  def select(id: String): Unit =
    if hasStrip || !ribbon.tab(id).exists(_.isContextual) then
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
      // Without a strip no context takes the one tab away: its commands come as a chip.
      tabs = if hasStrip then next else next.copy(selected = tabs.selected, before = Vector.empty)
      appeared

  /** The object of a context was activated, by a double click on a picture.
    *
    * @return
    *   the tab that answers: selected in a strip, and for a ribbon without one the chip to open
    */
  def activate(context: String): Option[ResolvedTab] =
    val tab = strip.find(
      _.context.exists(found => found.id == context && found.select == ContextSelect.OnActivate)
    )
    if hasStrip then tabs = RibbonContexts.activate(ribbon.tabs, tabs, context)
    tab

  /** The command that ends a context that holds, where it can be used: what `Esc` in the document
    * runs, as the button that closes a header does (6.2). Of two contexts the one whose tab stands
    * last.
    */
  def leave: Option[BoundCommand] =
    strip.reverseIterator.flatMap(_.leave).find(_.state.enabled)

  /** What a screen reader hears of the tabs [[followContexts]] told of, in one line (6.2). A ribbon
    * without a strip has no tabs to speak of: its line says that commands are there.
    */
  def announcement(appeared: Vector[ResolvedTab]): Option[String] =
    appeared.map(_.name) match
      case Vector()           => None
      case names if !hasStrip => Some(words.word("ribbon-chip").replace("%s", names.mkString(", ")))
      case Vector(one)        => Some(words.word("ribbon-context").replace("%s", one))
      case several => Some(words.word("ribbon-contexts").replace("%s", several.mkString(", ")))

  // A contextual tab is not where a ribbon starts the next time.
  private def rememberTab(): Unit =
    selected.filterNot(_.isContextual).foreach(tab => remember(state.withTab(Some(tab.id))))

  // ---------------------------------------------------------------------------------------------
  // How it is drawn (8.1, 8.4)
  // ---------------------------------------------------------------------------------------------

  /** The look of the ribbon in a container of `width` pixels, with a pointer that is a finger and
    * no finer one or not: classic or the single line, for a mouse or for fingers. A function of
    * what it is given and of what the user chose, so that both platforms draw the same ribbon.
    */
  def look(width: Double, coarse: Boolean = false): RibbonLook =
    RibbonLook.of(mode, state.mode, density, hasStrip, width, coarse)

  /** The modes the user may choose between in the ribbon's own menu: none where the application
    * fixed the mode, and none for a ribbon of one tab, which is the single line.
    */
  def modes: Vector[RibbonMode] =
    if hasStrip && mode == RibbonMode.Auto then RibbonMode.values.toVector else Vector.empty

  /** The mode the user chose: `Auto` for the width's. */
  def chosenMode: RibbonMode = state.mode

  /** The user chooses a mode; it is remembered. */
  def chooseMode(mode: RibbonMode): Unit = remember(state.withMode(mode))

  // ---------------------------------------------------------------------------------------------
  // What is remembered
  // ---------------------------------------------------------------------------------------------

  /** Whether only the tabs show, and the panel over the document when one is clicked. A ribbon
    * without a strip has no tabs to leave alone.
    */
  def collapsed: Boolean = hasStrip && state.collapsed

  def collapsed_=(on: Boolean): Unit = if hasStrip then remember(state.withCollapsed(on))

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

  // The quick access items have digits, as in Word.
  private def quickDigits: Map[String, String] =
    ribbon.quickAccess.take(9).zipWithIndex.map((item, at) => item.id -> (at + 1).toString).toMap

  /** The tips of the first level: the tabs by their ids, the quick access items by theirs, and the
    * strip's menu as [[RibbonModel.Menu]]. Assigned over every tab, so that a contextual tab
    * changes no other's.
    */
  def stripTips: Map[String, String] =
    assigned.getOrElse(
      RibbonModel.StripTips, {
        val fixed   = words.keyTips(RibbonModel.StripTips) ++ quickDigits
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
    *
    * A ribbon without a strip has one level (8.3): the tips of its one tab's controls are assigned
    * together with those of the quick access items, by their ids, and of the contextual tabs that
    * come as chips, by [[RibbonModel.tabTip]].
    */
  def controlTips(tab: ResolvedTab): Map[String, String] =
    assigned.getOrElse(
      tab.id, {
        val tips =
          if hasStrip || tab.isContextual then
            KeyTips.assign(KeyTips.targets(tab), words.keyTips(tab.id))
          else
            val fixed = words.keyTips(tab.id)
            // A digit the tab's own tips use is not a quick access item's as well.
            val quick =
              quickDigits.filterNot((_, digit) => fixed.values.exists(_.startsWith(digit)))
            KeyTips.assign(
              ribbon.quickAccess.map(item => TipTarget(item.id, item.name)) ++
                KeyTips.targets(tab) ++
                ribbon.tabs
                  .filter(_.isContextual)
                  .map(chip => TipTarget(RibbonModel.tabTip(chip.id), chip.name)),
              fixed ++ quick
            )
        assigned = assigned.updated(tab.id, tips)
        tips
      }
    )

object RibbonModel:

  /** The key of the first level's tips in [[RibbonWords.keyTips]]. */
  val StripTips: String = "strip"

  /** The id of the strip's menu among the tips. */
  val Menu: String = "ribbon-menu"

  /** The id of the line's overflow, as a stop of the keyboard. */
  val Overflow: String = "ribbon-overflow"

  /** A tab among the tips of the strip: a tab and an item may have one id. */
  def tabTip(id: String): String = s"tab:$id"

  /** The stop of a group's arrow in the line, and of the button a group collapses to: what opens
    * the whole group.
    */
  def groupStop(id: String): String = s"group:$id"
