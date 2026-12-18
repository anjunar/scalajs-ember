package ember.editor.ribbon

import ember.editor.actions.{RibbonOptions, RibbonSetup}
import ember.editor.browser.Shortcut
import ember.editor.core.*
import ember.editor.documentcontrol.{EditorChrome, EditorChromeAddition, EditorChromeHost}
import ember.editor.input.WriteIntent
import ember.editor.toolbar.{ToolbarDialog, ToolbarFailure}
import org.scalajs.dom

import scala.scalajs.js

/** The ribbon in the browser (docs/RIBBON-PLAN.md, section 13), in the place of a
  * `DocumentEditor`'s toolbar, over a [[RibbonModel]]: the classic ribbon of a strip of tabs and a
  * panel of three rows, or the single line of each group's essentials, as the model says for the
  * width (8.1). A ribbon of one tab is the line without a strip, with the quick access items before
  * its groups and the contexts' tabs as chips after them (8.3). An application gives
  * [[EditorRibbon.addition]] to the editor's additions.
  *
  * Every decision is the model's: which tabs there are, how the ribbon looks at a width, which
  * layout a group takes and what a line shows, where an arrow key goes, which key names a control,
  * where a popup stands. This class draws, measures and hands events on.
  */
final class EditorRibbon private (
    host: EditorChromeHost,
    val model: RibbonModel,
    options: RibbonOptions
) extends EditorChrome:

  private val document = host.element.ownerDocument
  private val window   = document.asInstanceOf[dom.HTMLDocument].defaultView

  EditorRibbon.install(document)

  private object parts extends RibbonParts:
    val make: RibbonDom      = new RibbonDom(document, options.icons)
    def model: RibbonModel   = EditorRibbon.this.model
    def popups: RibbonPopups = EditorRibbon.this.popups
    val host: RibbonHost     = form => EditorRibbon.this.host.openForm(form)
    def leave(): Unit        = EditorRibbon.this.host.focusDocument()
    def perform(byKeys: Boolean)(run: => Either[EditorError, Unit]): Unit =
      EditorRibbon.this.perform(byKeys)(run)

  private val make = parts.make

  // With one tab there is no strip: the line has what the strip would hold (8.3).
  private val stripped = model.hasStrip

  /** The ribbon's element. */
  val element: dom.html.Element = make.document.createElement("div").asInstanceOf[dom.html.Element]
  element.className = "ember-ribbon"
  element.setAttribute("role", "region")
  element.setAttribute("aria-label", parts.word("ribbon"))
  element.setAttribute("lang", host.parts.text.language)
  element.setAttribute("data-mode", RibbonMode.Classic.key)
  element.setAttribute("data-density", RibbonDensity.Mouse.key)
  element.setAttribute("data-strip", stripped.toString)
  element.setAttribute("data-theme", options.theme.key)
  host.element.appendChild(element)

  private var coloured = options.theme

  /** The set of colours the ribbon wears (12.2). */
  def theme: RibbonTheme = coloured

  /** Changes the colours, for an application that has a switch of its own for light and dark. */
  def theme_=(theme: RibbonTheme): Unit =
    coloured = theme
    element.setAttribute("data-theme", theme.key)

  private val number  = EditorRibbon.nextNumber()
  private val panelId = s"ember-ribbon-$number-panel"

  private val strip    = make.element("div", "strip")
  private val quick    = make.element("div", "quick")
  private val divider  = make.element("span", "divider")
  private val frame    = make.element("div", "tabs-frame")
  private val tabs     = make.element("div", "tabs")
  private val trail    = make.element("div", "trail")
  private val panel    = make.element("div", "panel")
  private val groups   = make.element("div", "groups")
  private val measurer = make.element("div", "measure")

  private val popups: RibbonPopups = new RibbonPopups(make, element, () => ())

  quick.setAttribute("role", "toolbar")
  quick.setAttribute("aria-label", parts.word("ribbon-quick-access"))
  divider.setAttribute("aria-hidden", "true")
  tabs.setAttribute("role", "tablist")
  tabs.setAttribute("aria-label", parts.word("ribbon"))
  panel.id = panelId
  if stripped then panel.setAttribute("role", "tabpanel")
  groups.setAttribute("role", "toolbar")
  measurer.setAttribute("aria-hidden", "true")

  // The pixels of the design's measures as the page's text has grown them: every length of the
  // stylesheet is in rem.
  private def unit: Double =
    window
      .getComputedStyle(document.documentElement)
      .fontSize
      .stripSuffix("px")
      .toDoubleOption
      .getOrElse(16.0) / 16

  // ---------------------------------------------------------------------------------------------
  // The strip
  // ---------------------------------------------------------------------------------------------

  // In the strip, or without one as the line's first group.
  private val quickButtons = model.ribbon.quickAccess.map { command =>
    if stripped then
      val made = new CommandButton(command, command.label, ControlSize.Small, parts, plain = true)
      quick.appendChild(made.element)
      made
    else new CommandButton(command, command.label, ControlSize.Small, parts)
  }

  // The ribbon's own menu at the end of the strip: how it shows (8.1).
  private val menuButton = make.button()
  menuButton.setAttribute("data-menu", RibbonModel.Menu)
  menuButton.setAttribute("aria-haspopup", "menu")
  menuButton.setAttribute("aria-expanded", "false")
  menuButton.setAttribute("aria-label", parts.word("ribbon-menu"))
  RibbonParts.onClick(menuButton)(event => openMenu(RibbonParts.byKeys(event)))
  trail.appendChild(menuButton)

  private val menuStop = new Stop(
    RibbonModel.Menu,
    parts.word("ribbon-menu"),
    menuButton,
    menuButton,
    () => openMenu(byKeys = true),
    Some(() => openMenu(byKeys = true))
  )

  private def openMenu(byKeys: Boolean): Unit =
    popups.toggle(menuButton, menuButton, byKeys, parts.word("ribbon-menu"))(
      MenuContent.of(menuLines, parts)
    )

  // Classic, in one line or by the width, where the application left that open; and only the tabs.
  private def menuLines: Vector[MenuLine] =
    val modes = model.modes.map { mode =>
      MenuLine.Entry(
        s"ribbon-mode:${mode.key}",
        parts.word(s"ribbon-mode-${mode.key}"),
        None,
        MenuMark.Radio(model.chosenMode == mode),
        true,
        None,
        _ =>
          model.chooseMode(mode)
          relook()
          Right(())
      )
    }
    val only = MenuLine.Entry(
      "ribbon-collapse",
      parts.word("ribbon-collapse"),
      None,
      MenuMark.Check(model.collapsed.toString),
      true,
      model.words.shortcut("ribbon-collapse"),
      _ =>
        collapsed = !model.collapsed
        Right(())
    )
    if modes.isEmpty then Vector(only)
    else (MenuLine.Header(parts.word("ribbon-mode")) +: modes) ++ Vector(MenuLine.Separator, only)

  private var tabButtons = Vector.empty[(String, dom.html.Button)]

  private def tabButton(tab: ResolvedTab): dom.html.Button =
    val made = make.button("tab")
    if tab.isContextual then made.classList.add(RibbonDom.part("tab--context"))
    made.id = s"ember-ribbon-$number-tab-${tab.id}"
    made.setAttribute("role", "tab")
    made.setAttribute("data-tab", tab.id)
    made.setAttribute("aria-controls", panelId)
    made.textContent = tab.name
    made.addEventListener(
      "click",
      (event: dom.MouseEvent) =>
        // Enter and Space go on into the panel.
        if RibbonParts.byKeys(event) then
          select(tab.id)
          into()
        // A click on the tab that shows over the document takes the panel away again.
        else if model.collapsed && open && model.selected.exists(_.id == tab.id) then open = false
        else
          select(tab.id)
          if model.collapsed then open = true
    )
    made.addEventListener("dblclick", (_: dom.MouseEvent) => collapsed = !model.collapsed)
    made

  // A strip too narrow for its tabs scrolls, and says so: a button at each end where tabs are out
  // of sight (F-RB23). The keyboard has the arrow keys and does not stop on them.
  private def tabScroller(side: String, word: String, by: Double): dom.html.Button =
    val made = make.button("more-tabs")
    made.setAttribute("data-side", side)
    made.setAttribute("aria-label", parts.word(word))
    made.setAttribute("hidden", "")
    made.appendChild(make.icon(if side == "start" then "chevron_left" else "chevron_right", 18))
    made.addEventListener(
      "click",
      (_: dom.MouseEvent) =>
        tabs.scrollLeft = tabs.scrollLeft + by * tabs.clientWidth
        tabEnds()
    )
    made

  private val earlier = tabScroller("start", "ribbon-tabs-start", -0.6)
  private val later   = tabScroller("end", "ribbon-tabs-end", 0.6)
  tabs.addEventListener("scroll", (_: dom.Event) => tabEnds())

  private def tabEnds(): Unit =
    val room = tabs.scrollWidth - tabs.clientWidth
    RibbonDom.set(earlier, "hidden", Option.when(room <= 1 || tabs.scrollLeft <= 1)(""))
    RibbonDom.set(later, "hidden", Option.when(room <= 1 || tabs.scrollLeft >= room - 1)(""))

  // Brings a tab into sight, clear of the buttons at the strip's ends.
  private def reveal(button: dom.html.Element): Unit =
    val room = tabs.scrollWidth - tabs.clientWidth
    if room > 1 then
      val inset = EditorRibbon.TabScroll * unit
      val from  = button.offsetLeft - tabs.offsetLeft
      val to    = from + button.offsetWidth
      if from - inset < tabs.scrollLeft then tabs.scrollLeft = math.max(0, from - inset)
      else if to + inset > tabs.scrollLeft + tabs.clientWidth then
        tabs.scrollLeft = math.min(room, to + inset - tabs.clientWidth)

  // The tabs in the strip: the fixed ones, and after a divider those of the contexts that hold. In a
  // strip too narrow for its tabs the selected one is in sight, and so is one that has just appeared
  // (`shown`): a tab nobody sees has no commands.
  private def drawTabs(shown: Vector[String] = Vector.empty): Unit = if stripped then
    val wanted = model.strip
    if wanted.map(_.id) != tabButtons.map(_._1) then
      val focused = tabButtons.find(_._2 eq active).map(_._1)
      val known   = tabButtons.toMap
      tabButtons = wanted.map(tab => tab.id -> known.getOrElse(tab.id, tabButton(tab)))
      while tabs.firstChild != null do tabs.removeChild(tabs.firstChild)
      var apart = false
      wanted.zip(tabButtons).foreach { case (tab, (_, button)) =>
        if tab.isContextual && !apart then
          apart = true
          val line = make.element("span", "divider")
          line.setAttribute("aria-hidden", "true")
          tabs.appendChild(line)
        tabs.appendChild(button)
      }
      focused.foreach(id => tabButtons.find(_._1 == id).foreach(_._2.focus()))
    val selected = model.selected.map(_.id)
    tabButtons.foreach((id, button) =>
      RibbonDom.set(button, "aria-selected", selected.contains(id).toString)
    )
    (selected.toVector ++ shown)
      .flatMap(id => tabButtons.find(_._1 == id))
      .foreach((_, button) => reveal(button))
    tabEnds()
    tabStops()

  private def active: dom.Element =
    document.asInstanceOf[dom.HTMLDocument].activeElement

  // What the arrow keys walk in the strip.
  private def inStrip: Vector[dom.html.Button] =
    if stripped then quickButtons.map(_.element) ++ tabButtons.map(_._2) :+ menuButton
    else Vector.empty

  // ---------------------------------------------------------------------------------------------
  // The line's ends, in a ribbon without a strip (8.3)
  // ---------------------------------------------------------------------------------------------

  // The quick access items lead the line.
  private val lead: Vector[dom.html.Element] =
    if stripped || quickButtons.isEmpty then Vector.empty
    else
      val set = make.element("div", "set", "set--quick")
      set.setAttribute("role", "group")
      set.setAttribute("aria-label", parts.word("ribbon-quick-access"))
      quickButtons.foreach(button => set.appendChild(button.element))
      val gap = make.element("span", "gap")
      gap.setAttribute("aria-hidden", "true")
      Vector(set, gap)

  // A context's tab is a chip at the line's end, which opens the tab's groups.
  private final class Chip(
      val id: String,
      val button: dom.html.Button,
      val stop: Stop,
      val unfold: Boolean => Unit
  )

  private var chips = Vector.empty[Chip]

  private def chip(tab: ResolvedTab): Chip =
    val made = make.button("chip")
    made.setAttribute("data-menu", RibbonModel.tabTip(tab.id))
    made.setAttribute("data-chip", tab.id)
    made.setAttribute("aria-haspopup", "true")
    made.setAttribute("aria-expanded", "false")
    made.appendChild(make.span(tab.name))
    made.appendChild(make.arrow())
    def unfold(byKeys: Boolean): Unit =
      popups.toggle(made, made, byKeys, tab.name)(new GroupsContent(tab.groups, parts))
    RibbonParts.onClick(made)(event => unfold(RibbonParts.byKeys(event)))
    val stop = new Stop(
      RibbonModel.tabTip(tab.id),
      tab.name,
      made,
      made,
      () => unfold(byKeys = true),
      Some(() => unfold(byKeys = true))
    )
    new Chip(tab.id, made, stop, unfold)

  // The chips of the contexts that hold; answers whether they changed.
  private def drawChips(): Boolean =
    val wanted = model.chips
    val moved  = wanted.map(_.id) != chips.map(_.id)
    if moved then
      // A popup of a chip that goes has nothing to stand at.
      popups.closeAll()
      val known = chips.map(made => made.id -> made).toMap
      chips = wanted.map(tab => known.getOrElse(tab.id, chip(tab)))
    moved

  private def ends(): LineEnds =
    if stripped then EditorRibbon.NoEnds
    else new LineEnds(lead, quickButtons.map(_.stop), chips.map(_.button), chips.map(_.stop))

  // ---------------------------------------------------------------------------------------------
  // The panel
  // ---------------------------------------------------------------------------------------------

  private var look: RibbonLook = null
  private var panels           = Map.empty[(Boolean, String), PanelView]
  private var last             = Map.empty[String, String]

  private def panelOf(tab: ResolvedTab): PanelView =
    val line = look != null && look.singleLine
    panels.getOrElse(
      (line, tab.id), {
        val made =
          if line then new LinePanel(tab, parts, () => ends()) else new TabPanel(tab, parts)
        panels = panels.updated((line, tab.id), made)
        made
      }
    )

  private def current: Option[PanelView] = model.selected.map(panelOf)

  private def scroller(side: String, word: String, by: Double): dom.html.Button =
    val made = make.button("scroll")
    made.setAttribute("data-side", side)
    made.setAttribute("aria-label", parts.word(word))
    made.setAttribute("hidden", "")
    made.appendChild(
      make.icon(if side == "start" then "chevron_left" else "chevron_right", 18)
    )
    made.addEventListener(
      "click",
      (_: dom.MouseEvent) => groups.scrollLeft = groups.scrollLeft + by * groups.clientWidth
    )
    made

  private val back    = scroller("start", "ribbon-scroll-start", -0.8)
  private val forward = scroller("end", "ribbon-scroll-end", 0.8)
  groups.addEventListener("scroll", (_: dom.Event) => scrollers())

  private def scrollers(): Unit =
    val room                                              = groups.scrollWidth - groups.clientWidth
    def hide(button: dom.html.Element, on: Boolean): Unit =
      RibbonDom.set(button, "hidden", Option.when(on)(""))
    // A line never scrolls: what does not fit is behind its overflow.
    val line = look != null && look.singleLine
    hide(back, line || room <= 1 || groups.scrollLeft <= 1)
    hide(forward, line || room <= 1 || groups.scrollLeft >= room - 1)

  private def width: Double = element.getBoundingClientRect().width

  private val pointer = window.matchMedia("(pointer: coarse)")
  private val finer   = window.matchMedia("(any-pointer: fine)")

  // A finger, and no finer pointer beside it (8.4).
  private def coarse: Boolean = pointer.matches && !finer.matches

  // The ribbon's own change of height may give the page a scroll bar or take it away, and with it
  // the width that chose the mode. What flips back within a moment, by about a scroll bar's width,
  // was the page's doing: the ribbon stays the line between those two widths, and does not flicker.
  private var flipped = Option.empty[(Double, Double)]
  private var held    = Option.empty[(Double, Double)]

  private def lookAt(wide: Double): RibbonLook =
    val wanted = model.look(wide, coarse)
    if look == null || wanted.mode == look.mode then wanted
    else
      val now  = js.Date.now()
      val line = wanted.copy(mode = RibbonMode.SingleLine)
      val kept = held match
        case Some((low, high)) if wide >= low && wide <= high => line
        case _                                                =>
          flipped match
            case Some((at, before))
                if now - at < EditorRibbon.Settle && math.abs(wide - before) <= EditorRibbon.Bar =>
              held = Some((math.min(wide, before) - 1, math.max(wide, before) + 1))
              line
            case _ =>
              held = None
              wanted
      if kept.mode != look.mode then flipped = Some((now, wide))
      kept

  // The look anew, for another reason than the width: the user chose a mode, or the pointer is another.
  private def relook(): Unit =
    flipped = None
    held = None
    layout()

  // The mode and the density for the width there is (8.1). The panels of one look are not those of
  // another: a control of the line is not the panel's.
  private def present(): Unit =
    val next = lookAt(width / unit)
    if next != look then
      val focused =
        if look == null then None
        else current.flatMap(_.stops.map(_._3).find(_.element eq active)).map(_.id)
      if look != null && next.density != look.density then panels = Map.empty
      look = next
      popups.closeAll()
      endTips()
      hints.hide()
      element.setAttribute("data-mode", next.mode.key)
      element.setAttribute("data-density", next.density.key)
      while groups.firstChild != null do groups.removeChild(groups.firstChild)
      groups.scrollLeft = 0
      focused.foreach(id => focusAfter = Some(id))

  // The control that had the focus when the look changed is another element in the new one.
  private var focusAfter = Option.empty[String]

  // The width the groups may take: in the classic ribbon the panel's, less its padding and a
  // reserve (7.5); in the line what its padding leaves.
  private def room: Double =
    if look.singleLine then
      val style              = window.getComputedStyle(groups)
      def px(length: String) = length.stripSuffix("px").toDoubleOption.getOrElse(0.0)
      width - px(style.paddingLeft) - px(style.paddingRight)
    else width - EditorRibbon.Reserve * unit

  private def layout(): Unit =
    if !disposed && element.isConnected && width > 0 then
      present()
      current.foreach { shown =>
        if shown.show(groups, measurer, room) then tabStops()
        scrollers()
        focusAfter.foreach { id =>
          focusAfter = None
          shown.stopFor(id).foreach(_._3.element.focus())
        }
      }
      tabEnds()

  /** How the ribbon is drawn now: classic or the single line, for a mouse or for fingers. */
  def shownLook: RibbonLook =
    if look == null then model.look(width / unit, coarse) else look

  /** The layouts the classic panel shows now, by group id: an index into the group's layouts, `-1`
    * for the button a group collapsed to. Empty in the single line.
    */
  def layouts: Vector[(String, Int)] = current.toVector.flatMap {
    case shown: TabPanel =>
      shown.tab.groups
        .zip(shown.layouts)
        .map((group, at) => group.id -> (if at == group.layouts.size then -1 else at))
    case _ => Vector.empty
  }

  /** The measured widths of the selected tab's layouts by group, the collapsed button's last. Empty
    * in the single line.
    */
  def widths: Vector[Vector[Double]] = current match
    case Some(shown: TabPanel) => shown.measured
    case _                     => Vector.empty

  /** What the single line shows of each group of the selected tab, by group id: how many of its
    * essentials, none for a group behind the overflow. Empty in the classic ribbon.
    */
  def line: Vector[(String, Int)] = current.toVector.flatMap {
    case shown: LinePanel => shown.tab.groups.map(_.id).zip(shown.shown)
    case _                => Vector.empty
  }

  /** What the single line was measured at, and the width its groups may take: for one who asks the
    * solver again. None in the classic ribbon.
    */
  def lineMeasure: Option[(SingleLine.Measure, Double)] = current match
    case Some(shown: LinePanel) => shown.measure.map(_ -> room)
    case _                      => None

  private def showPanel(): Unit =
    model.selected.foreach { tab =>
      if stripped then panel.setAttribute("aria-labelledby", s"ember-ribbon-$number-tab-${tab.id}")
      groups.setAttribute("aria-label", tab.name)
      groups.setAttribute("data-tab", tab.id)
    }
    while groups.firstChild != null do groups.removeChild(groups.firstChild)
    groups.scrollLeft = 0
    layout()
    current.foreach(_.refresh())
    tabStops()

  // One Tab stop in the strip and one in the panel (9.3); without a strip the line's alone.
  private def tabStops(): Unit =
    val stop = tabButtons
      .find((id, _) => model.selected.exists(_.id == id))
      .map(_._2)
      .orElse(inStrip.headOption)
    inStrip.foreach(button =>
      RibbonDom.set(button, "tabindex", if stop.contains(button) then "0" else "-1")
    )
    current.foreach { shown =>
      val now   = shown.stops.map(_._3)
      val entry = entryOf(shown)
      now.foreach(place =>
        RibbonDom.set(place.element, "tabindex", if entry.contains(place) then "0" else "-1")
      )
    }

  // Where the focus enters the panel: the control used last in this tab, else the first.
  private def entryOf(shown: PanelView): Option[Stop] =
    last
      .get(shown.tab.id)
      .flatMap(shown.stopFor)
      .orElse(shown.stops.headOption)
      .map(_._3)

  /** Selects a tab, as a click on it does. */
  def select(id: String): Unit =
    endTips()
    popups.closeAll()
    hints.hide()
    val before = model.selected.map(_.id)
    model.select(id)
    if model.selected.map(_.id) != before then
      drawTabs()
      showPanel()

  // ---------------------------------------------------------------------------------------------
  // Only the tabs (8.1)
  // ---------------------------------------------------------------------------------------------

  // Whether the panel of a collapsed ribbon shows over the document.
  private var opened = false

  private def open: Boolean = opened

  private def open_=(on: Boolean): Unit =
    if opened != on then
      opened = on
      drawCollapsed()

  /** Whether only the tabs show. */
  def collapsed: Boolean = model.collapsed

  /** Shows only the tabs, or the whole ribbon again. A ribbon without a strip has no tabs to leave
    * alone and stays as it is.
    */
  def collapsed_=(on: Boolean): Unit =
    endTips()
    popups.closeAll()
    hints.hide()
    model.collapsed = on
    opened = false
    drawCollapsed()

  private def drawCollapsed(): Unit =
    element.setAttribute("data-collapsed", model.collapsed.toString)
    element.setAttribute("data-open", opened.toString)
    RibbonDom.set(panel, "hidden", Option.when(model.collapsed && !opened)(""))
    while menuButton.firstChild != null do menuButton.removeChild(menuButton.firstChild)
    menuButton.appendChild(
      make.icon(if model.collapsed then "keyboard_arrow_down" else "keyboard_arrow_up", 18)
    )
    if !model.collapsed || opened then layout()

  // ---------------------------------------------------------------------------------------------
  // Commands
  // ---------------------------------------------------------------------------------------------

  private val hints  = new RibbonHints(parts, element)
  private val tips   = new RibbonKeyTips(parts, element)
  private val notice = new RibbonNotice(parts, element)

  private var performing = false

  private def perform(byKeys: Boolean)(run: => Either[EditorError, Unit]): Unit =
    if !performing && !disposed && !host.editor.session.isDisposed then
      performing = true
      try
        // The caret the user sees is the one the command is about; a selected picture, which the
        // browser shows as a range around it, stays one.
        val focused = host.documentFocused
        if focused then host.selection.importPendingNative()
        // In the ribbon or in one of its popups, which the keyboard had opened.
        val inside = element.contains(active)
        endTips()
        hints.hide()
        popups.closeAll()
        val dialog = host.openDialog
        notice.show(run.fold(_.message, _ => ""))
        refresh()
        val opens = host.openDialog.exists(shown => !dialog.contains(shown))
        if !opens then
          // Run by the keyboard, or by the pointer in what the keyboard had opened.
          if byKeys || inside || element.contains(active) then host.focusDocument()
          // A command may have moved the caret, into a new note or a header: the document that kept
          // the focus shows it where the session has it.
          else if focused && host.documentFocused then
            host.selection.write(host.editor.session.selection, WriteIntent.Explicit): Unit
        if model.collapsed then open = false
      finally performing = false

  def announce(message: String): Unit = notice.show(message)

  /** The message shown under the ribbon, empty for none: why the last command was refused. */
  def message: String = notice.message

  def showDialog(id: String): Either[EditorError, Unit] =
    // What the ribbon shows, or an item of the editor that its definition leaves out.
    def hidden = host.groups.iterator.flatMap(_.items).collectFirst {
      case item: ToolbarDialog if item.id == id && item.state().enabled => item
    }
    model.ribbon.command(id).filter(command => command.opensDialog && command.state.enabled) match
      case Some(command) => command.run(parts.host)
      case None          => hidden.toRight(ToolbarFailure(id)).flatMap(_.form()).map(host.openForm)

  def refresh(): Unit = if !disposed then
    val before   = model.selected.map(_.id)
    val appeared = model.followContexts()
    drawTabs(appeared.map(_.id))
    // Heard once per appearance, whatever appeared, in one line (6.2).
    model.announcement(appeared).foreach(notice.speak)
    quickButtons.foreach(_.refresh())
    if model.selected.map(_.id) != before then
      popups.closeAll()
      showPanel()
    else
      // A chip that comes or goes takes its room from the line, or gives it back.
      if drawChips() then layout()
      current.foreach(_.refresh())
    popups.refresh()

  // ---------------------------------------------------------------------------------------------
  // Key tips (9.5)
  // ---------------------------------------------------------------------------------------------

  private var typing: KeyTipState = KeyTipState.Idle

  /** Where typing key tips stands. */
  def keyTips: KeyTipState = typing

  private def endTips(): Unit =
    typing = KeyTipState.Idle
    tips.hide()

  private def tipTargets: Vector[(String, String, dom.html.Element, TipPlace, Boolean)] =
    typing match
      case KeyTipState.Idle    => Vector.empty
      case KeyTipState.Tabs(_) =>
        val named = model.stripTips
        quickButtons.map(button =>
          (
            button.stop.id,
            named(button.stop.id),
            button.element,
            TipPlace.Centre,
            button.stop.enabled
          )
        ) ++ tabButtons.map { (id, button) =>
          val target = RibbonModel.tabTip(id)
          (target, named(target), button, TipPlace.Centre, true)
        } :+ (
          RibbonModel.Menu,
          named(RibbonModel.Menu),
          menuButton,
          TipPlace.Centre,
          true
        )
      case KeyTipState.Controls(_, _) =>
        // What is folded away shows its tips on what it is folded into: the first few of them on the
        // button of a group, and one on a control of the line, which is narrow.
        val few = if look != null && look.singleLine then 1 else 3
        current.toVector.flatMap { shown =>
          val named = model.controlTips(shown.tab)
          shown.stops.map(_._3).flatMap { stop =>
            named.get(stop.id) match
              case Some(tip) => Vector((stop.id, tip, stop.box, stop.tip, stop.enabled))
              // A control folded into a menu or a group shows its tip on what it is folded into.
              case None =>
                val inside = stop.holds.flatMap(named.get).distinct
                Option
                  .when(inside.nonEmpty)(
                    (
                      stop.id,
                      inside.take(few).mkString(" ") + (if inside.size > few then " …" else ""),
                      stop.box,
                      stop.tip,
                      stop.enabled
                    )
                  )
                  .toVector
          }
        }

  private def showTips(state: KeyTipState): Unit =
    typing = state
    hints.hide()
    val typed = state match
      case KeyTipState.Tabs(keys)        => keys
      case KeyTipState.Controls(_, keys) => keys
      case KeyTipState.Idle              => ""
    tips.show(
      tipTargets.collect {
        case (_, tip, box, place, enabled)
            if tip.split(' ').exists(KeyTipSession.shows(_, typed)) =>
          (tip, box, place, enabled)
      }
    )

  private def follow(step: KeyTipStep): Unit = step match
    case KeyTipStep.Show(state) => showTips(state)
    case KeyTipStep.Leave       =>
      endTips()
      host.focusDocument()
    case KeyTipStep.Strip(RibbonModel.Menu) =>
      endTips()
      menuButton.focus()
      openMenu(byKeys = true)
    case KeyTipStep.Strip(id) =>
      quickButtons.find(_.stop.id == id) match
        case Some(button) => button.element.click()
        case None         =>
          val tab = id.stripPrefix("tab:")
          select(tab)
          if model.collapsed then open = true
          tabButtons.find(_._1 == tab).foreach(_._2.focus())
          showTips(KeyTipState.Controls(tab))
    case KeyTipStep.Fire(id) =>
      endTips()
      current.flatMap(_.stopFor(id)).map(_._3).foreach { stop =>
        remember(stop)
        stop.element.focus()
        stop.press()
        // In a group that collapsed, or a menu, the key goes on to the control.
        if stop.id != id then popups.press(id)
      }

  // A key while the tips are shown; answers whether it was theirs.
  private def typed(event: dom.KeyboardEvent): Boolean =
    val named = typing match
      case KeyTipState.Idle           => Map.empty[String, String]
      case KeyTipState.Tabs(_)        => model.stripTips
      case KeyTipState.Controls(_, _) => current.fold(Map.empty)(p => model.controlTips(p.tab))
    if typing == KeyTipState.Idle then false
    else if event.key == "Escape" then
      follow(KeyTipSession.escape(typing, stripped))
      true
    else if event.key.length == 1 && event.key != " " && !event.ctrlKey && !event.metaKey then
      follow(
        KeyTipSession.typed(
          typing,
          event.key.head,
          named,
          id =>
            typing match
              case KeyTipState.Tabs(_) =>
                quickButtons.forall(b => b.stop.id != id || b.stop.enabled)
              case _ => current.flatMap(_.stopFor(id)).exists(_._3.enabled)
        )
      )
      true
    else if Set("Alt", "Shift", "Control", "Meta").contains(event.key) then false
    else
      // An arrow key ends the tips and goes on as one.
      endTips()
      false

  // ---------------------------------------------------------------------------------------------
  // The keyboard (9.2 and 9.3)
  // ---------------------------------------------------------------------------------------------

  /** Puts the focus on the selected tab and shows the key tips: what `Alt+F10` does. A ribbon
    * without a strip has one level: the focus goes into its line, and its controls show their tips.
    */
  def enter(): Unit =
    popups.closeAll()
    if stripped then
      tabButtons
        .find((id, _) => model.selected.exists(_.id == id))
        .map(_._2)
        .orElse(inStrip.headOption)
        .foreach(_.focus())
      if options.keyTips then showTips(KeyTipState.Tabs())
    else
      current.foreach { shown =>
        entryOf(shown).foreach(_.element.focus())
        if options.keyTips then showTips(KeyTipState.Controls(shown.tab.id))
      }

  /** Puts the focus on the control used last in the selected tab, without key tips: the walk
    * through the editor's regions.
    */
  def focus(): Unit =
    val target = if model.collapsed then None else current.flatMap(entryOf)
    target.map(_.element).orElse(inStrip.find(_.getAttribute("tabindex") == "0")).foreach(_.focus())

  // From a tab into its panel.
  private def into(): Unit =
    if model.collapsed then open = true
    current.flatMap(entryOf).foreach(_.element.focus())

  private def remember(stop: Stop): Unit =
    current.foreach { shown =>
      last = last.updated(shown.tab.id, stop.id)
      tabStops()
    }

  private val walk = new StopWalk(
    () => current.fold(Vector.empty)(_.stops),
    () =>
      tabButtons
        .find((id, _) => model.selected.exists(_.id == id))
        .foreach(_._2.focus())
      true
    ,
    stop => remember(stop)
  )

  private def alongStrip(event: dom.KeyboardEvent): Boolean =
    val buttons     = inStrip
    val at          = buttons.indexWhere(_ eq event.target)
    def go(to: Int) =
      buttons.lift(to).foreach { button =>
        button.focus()
        // On a tab the selection follows the focus, and the strip brings it into sight clear of
        // the buttons at its ends, also where it was selected already.
        tabButtons.find(_._2 eq button).foreach { (id, _) =>
          select(id)
          reveal(button)
          tabEnds()
        }
      }
      true
    val tabsFrom = quickButtons.size
    if at < 0 || event.metaKey then false
    else
      (event.key, event.altKey, event.ctrlKey) match
        case ("ArrowRight", false, false) => go(at + 1)
        case ("ArrowLeft", false, false)  => go(at - 1)
        case ("ArrowRight", false, true)  => go(tabsFrom + tabButtons.size - 1)
        case ("ArrowLeft", false, true)   => go(tabsFrom)
        case ("Home", false, false)       => go(0)
        case ("End", false, false)        => go(buttons.size - 1)
        case ("ArrowDown", true, false) if buttons(at) eq menuButton =>
          openMenu(byKeys = true)
          true
        case ("ArrowDown", _, false) =>
          into()
          true
        case ("ArrowUp", false, false) => true
        case _                         => false

  private val keys: js.Function1[dom.KeyboardEvent, Unit] = event =>
    if !event.defaultPrevented && !event.isComposing then
      val used =
        if popups.key(event) then true
        else if typed(event) then true
        else
          hints.hide()
          val inside = event.target match
            case node: dom.Node => strip.contains(node)
            case _              => false
          if inside then alongStrip(event) || escape(event) || handOver(event)
          else walk.key(event) || escape(event) || handOver(event)
      if used then
        event.preventDefault()
        event.stopPropagation()

  private def escape(event: dom.KeyboardEvent): Boolean =
    event.key == "Escape" && {
      if model.collapsed then open = false
      host.focusDocument()
      true
    }

  // The document's own keys work from the ribbon, as Ctrl+Z; a text being edited keeps its own.
  private def handOver(event: dom.KeyboardEvent): Boolean =
    val editing = event.target match
      case input: dom.html.Input => input.getAttribute("data-state") == "edit"
      case _                     => false
    (event.ctrlKey || event.metaKey) && !editing && host.press(Shortcut.of(event).chord)

  // The keys that reach the ribbon from wherever the focus is in the editor (9.2).
  private val entering: js.Function1[dom.KeyboardEvent, Unit] = event =>
    val plain = !event.metaKey && !event.shiftKey
    if event.key == "F10" && event.altKey && !event.ctrlKey && plain then
      event.preventDefault()
      event.stopPropagation()
      enter()
    else if event.key == "F1" && event.ctrlKey && !event.altKey && plain then
      // Without a strip there are no tabs to leave alone: the key is the browser's.
      if stripped then
        event.preventDefault()
        event.stopPropagation()
        val inside = element.contains(active)
        collapsed = !model.collapsed
        if inside then focus()
    else if popups.isOpen && host.documentFocused then
      // A popup the pointer opened: Escape closes it, typing goes on without it.
      if event.key == "Escape" then
        event.preventDefault()
        event.stopPropagation()
      if !Set("Alt", "Shift", "Control", "Meta").contains(event.key) then popups.closeAll()
    else if event.key == "Escape" && plain && !event.ctrlKey && !event.altKey then
      // One step back from a header is the body: the way out of the context that holds (6.2). A
      // selection of cells is the document's own to step back from first, and a word being composed
      // the input method's.
      val caret = host.editor.session.selection.exists(_.isInstanceOf[RangeSelection])
      if host.documentFocused && caret && !event.isComposing && typing == KeyTipState.Idle then
        model.leave.foreach { command =>
          event.preventDefault()
          event.stopPropagation()
          perform(byKeys = true)(command.run(parts.host))
        }

  private val entrance = host.onKey(entering)

  // ---------------------------------------------------------------------------------------------
  // The pointer and the focus
  // ---------------------------------------------------------------------------------------------

  // The focus stays in the document: only a text to type in takes it (13.3). A press on another
  // control ends that: what was typed is set, and the command finds the focus in the document.
  element.addEventListener(
    "mousedown",
    (event: dom.MouseEvent) =>
      event.target match
        case _: dom.html.Input => ()
        case target: dom.Node  =>
          event.preventDefault()
          current
            .flatMap(_.stops.map(_._3).find(stop => stop.element eq active))
            .filter(stop => stop.field.exists(_.editing) && !stop.box.contains(target))
            .filterNot(_ => popups.contains(target))
            .foreach(_ => host.focusDocument())
        case _ => event.preventDefault()
  )
  element.addEventListener(
    "pointerdown",
    (_: dom.Event) =>
      popups.pointerDown()
      endTips()
      hints.hide()
    ,
    true
  )
  element.addEventListener("keydown", keys)

  private def stopAt(target: dom.EventTarget): Option[Stop] = target match
    case node: dom.Node if !popups.contains(node) =>
      val all = quickButtons.map(_.stop) ++ current.toVector.flatMap(_.stops.map(_._3)) :+ menuStop
      all.find(_.box.contains(node))
    case _ => None

  element.addEventListener(
    "pointerover",
    (event: dom.PointerEvent) =>
      if event.pointerType != "touch" then
        stopAt(event.target) match
          case Some(stop) => hints.rest(stop.element, stop.box, stop.id, stop.name)
          case None       => hints.hide()
  )
  element.addEventListener("pointerleave", (_: dom.Event) => hints.hide())
  element.addEventListener(
    "focusin",
    (event: dom.FocusEvent) =>
      stopAt(event.target).foreach { stop =>
        if current.exists(_.stops.exists(_._3 eq stop)) then remember(stop)
        val byKeys =
          stop.element.asInstanceOf[js.Dynamic].matches(":focus-visible").asInstanceOf[Boolean]
        if byKeys && typing == KeyTipState.Idle then
          hints.rest(stop.element, stop.box, stop.id, stop.name)
      }
  )
  element.addEventListener(
    "focusout",
    (event: dom.FocusEvent) =>
      hints.hide()
      val to = event.relatedTarget match
        case node: dom.Node => Some(node)
        case _              => None
      // Into the document, or out of the editor: what stood open for the keyboard goes.
      if !to.exists(element.contains) && !performing then
        endTips()
        if to.isDefined && model.collapsed then open = false
  )

  // A click beside the panel of a collapsed ribbon takes the panel away.
  private val beside: js.Function1[dom.Event, Unit] = event =>
    event.target match
      case node: dom.Node if !element.contains(node) => if opened then open = false
      case _                                         => ()
  document.addEventListener("pointerdown", beside, true)

  // ---------------------------------------------------------------------------------------------
  // Put together
  // ---------------------------------------------------------------------------------------------

  private var disposed = false

  if stripped then
    if model.ribbon.quickAccess.nonEmpty then
      strip.appendChild(quick)
      strip.appendChild(divider)
    frame.appendChild(tabs)
    frame.appendChild(earlier)
    frame.appendChild(later)
    strip.appendChild(frame)
    strip.appendChild(trail)
  panel.appendChild(groups)
  panel.appendChild(back)
  panel.appendChild(forward)
  element.insertBefore(measurer, element.firstChild)
  element.insertBefore(panel, element.firstChild)
  if stripped then element.insertBefore(strip, element.firstChild)

  private val regions  = host.walkRegions(this)
  private val commits  = host.editor.session.onCommit(_ => refresh())
  private val painting =
    host.parts.shell.onPointerSelection(() =>
      host.parts.actions.paint().left.foreach(error => announce(error.message))
    )
  private val pictures = host.selectPictures()
  private val selected = host.keepSelectionShown()
  // A double click on a picture opens its tab (6.2), and without a strip its chip.
  private val activated = host.onActivate { () =>
    val answered = model.ribbon.tabs
      .flatMap(_.context)
      .filter(context => context.select == ContextSelect.OnActivate && context.active())
      .flatMap(context => model.activate(context.id))
    if stripped then
      val before = groups.getAttribute("data-tab")
      drawTabs()
      if model.selected.exists(_.id != before) then showPanel()
    else
      refresh()
      // By the pointer, which leaves the focus in the document.
      answered.lastOption
        .flatMap(tab => chips.find(_.id == tab.id))
        .foreach(chip => if !popups.isOpen(chip.button) then chip.unfold(false))
  }

  // The width is watched, and the look and the layouts follow it in the next frame. In one look the
  // ribbon's height does not depend on its width, so watching cannot loop (13.2); where the look
  // changes with the width, `lookAt` sees to it.
  private var frameId = 0
  private val resized = js.Dynamic
    .newInstance(window.asInstanceOf[js.Dynamic].ResizeObserver)(
      { () =>
        if frameId == 0 then
          frameId = window.requestAnimationFrame { _ =>
            frameId = 0
            if !disposed then layout()
          }
      }: js.Function0[Unit]
    )
  resized.observe(element): Unit

  // A mouse was plugged in, or taken away.
  private val pointed: js.Function1[dom.Event, Unit] = _ => if !disposed then relook()
  pointer.asInstanceOf[js.Dynamic].addEventListener("change", pointed): Unit
  finer.asInstanceOf[js.Dynamic].addEventListener("change", pointed): Unit

  // A label set in a fallback font has another width.
  private val fonts                                  = document.asInstanceOf[js.Dynamic].fonts
  private val arrived: js.Function1[dom.Event, Unit] = _ =>
    panels.values.foreach(_.forget())
    if !disposed then layout()
  if !js.isUndefined(fonts) && fonts != null then
    fonts.addEventListener("loadingdone", arrived): Unit

  model.followContexts(): Unit
  drawChips(): Unit
  drawTabs()
  drawCollapsed()
  showPanel()
  quickButtons.foreach(_.refresh())

  def dispose(): Unit = if !disposed then
    disposed = true
    if frameId != 0 then window.cancelAnimationFrame(frameId)
    resized.disconnect(): Unit
    pointer.asInstanceOf[js.Dynamic].removeEventListener("change", pointed): Unit
    finer.asInstanceOf[js.Dynamic].removeEventListener("change", pointed): Unit
    if !js.isUndefined(fonts) && fonts != null then
      fonts.removeEventListener("loadingdone", arrived): Unit
    document.removeEventListener("pointerdown", beside, true)
    entrance.dispose()
    regions.dispose()
    commits.dispose()
    painting.dispose()
    pictures.dispose()
    selected.dispose()
    activated.dispose()
    popups.dispose()
    hints.dispose()
    notice.dispose()
    tips.hide()
    element.remove()

object EditorRibbon:

  // The panel's padding, 3 px on each side, and 6 px that stay free (7.5).
  private val Reserve = 12.0

  // The room a tab keeps from an end of a strip that scrolls: the button that stands there.
  private val TabScroll = 22.0

  // How long after a change of the look a change back counts as the page's own answer to it, in
  // milliseconds, and how far the width may have moved for that: a scroll bar's width.
  private val Settle = 250.0
  private val Bar    = 32.0

  private val NoEnds = new LineEnds()

  private var counter = 0

  private def nextNumber(): Int =
    counter += 1
    counter

  /** The addition that puts a ribbon in the place of an editor's toolbar: give it to
    * `DocumentEditorOptions.additions`. The ribbon's definition comes from the options' base and
    * from every other addition that is a `RibbonAddition`.
    */
  def addition(options: RibbonOptions = RibbonOptions()): EditorChromeAddition =
    new EditorChromeAddition:
      def chrome(host: EditorChromeHost): EditorChrome = apply(host, options)

  private def apply(host: EditorChromeHost, options: RibbonOptions): EditorRibbon =
    val model = RibbonSetup.model(host.parts, host.groups, host.additions, options, host.mac)
    new EditorRibbon(host, model, options)

  /** The ribbon of an editor, if it has one. */
  def of(editor: ember.editor.documentcontrol.DocumentEditor): Option[EditorRibbon] =
    editor.chrome.collect { case ribbon: EditorRibbon => ribbon }

  /** The stylesheet, `ember-ribbon.css`. */
  val css: String = RibbonCss.text

  private val StylesId = "ember-ribbon-styles"

  /** Puts the stylesheet into the document's head once, first, so that a page's own rules win. A
    * page whose content security policy refuses styles in the page links `ember-ribbon.css` itself,
    * with the id `ember-ribbon-styles`, and nothing is written.
    */
  def install(document: dom.Document): Unit =
    if document.getElementById(StylesId) == null then
      Option(document.asInstanceOf[dom.HTMLDocument].head).foreach { head =>
        val style = document.createElement("style")
        style.id = StylesId
        style.textContent = css
        head.insertBefore(style, head.firstChild)
      }
