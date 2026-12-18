package ember.editor.fxribbon

import ember.editor.actions.{RibbonOptions, RibbonSetup}
import ember.editor.core.*
import ember.editor.fxdocumentcontrol.*
import ember.editor.fxinput.FxKeyChords
import ember.editor.ribbon.*
import ember.editor.toolbar.{ToolbarDialog, ToolbarFailure}
import javafx.application.Platform
import javafx.beans.value.ChangeListener
import javafx.geometry.{Insets, Pos}
import javafx.scene.control as jfxc
import javafx.scene.input.{KeyCode, KeyEvent, MouseEvent}
import javafx.scene.layout.{HBox, Pane, Priority, Region}
import javafx.scene.{AccessibleRole, Node}
import javafx.stage.Window

/** The ribbon on JavaFX (docs/RIBBON-PLAN.md, section 14), in the place of an `FxDocumentEditor`'s
  * toolbar, over a [[RibbonModel]]: the classic ribbon of a strip of tabs and a panel of three
  * rows, or the single line of each group's essentials, as the model says for the width (8.1). A
  * ribbon of one tab is the line without a strip, with the quick access items before its groups and
  * the contexts' tabs as chips after them (8.3). An application gives [[FxEditorRibbon.addition]]
  * to the editor's additions.
  *
  * The twin of the browser's `EditorRibbon`: every decision is the model's, this class draws,
  * measures and hands events on. Its colours come from Modena's, so that it follows the
  * application's theme; `RibbonOptions.theme` is the browser's.
  */
final class FxEditorRibbon private (
    host: FxEditorChromeHost,
    val model: RibbonModel,
    options: RibbonOptions
) extends FxEditorChrome:

  import FxRibbonNodes.unit

  private object parts extends FxRibbonParts:
    val make: FxRibbonNodes    = new FxRibbonNodes(options.icons)
    def model: RibbonModel     = FxEditorRibbon.this.model
    def popups: FxRibbonPopups = FxEditorRibbon.this.popups
    val host: RibbonHost       = form => FxEditorRibbon.this.host.openForm(form)
    def perform(byKeys: Boolean)(run: => Either[EditorError, Unit]): Unit =
      // Run by the keyboard, or by the pointer while the keyboard was in the ribbon.
      FxEditorRibbon.this.perform(run, () => byKeys || within(focusOwner))
    def settle(run: => Either[EditorError, Unit]): Unit =
      FxEditorRibbon.this.perform(run, () => false)

  private val make = parts.make

  // With one tab there is no strip: the line has what the strip would hold (8.3).
  private val stripped = model.hasStrip

  // The look for a width, which the frame asks before it has the width: a function of the width and
  // of what the user chose. JavaFX cannot tell a screen for fingers from one with a mouse as well,
  // so the density is a mouse's unless the application asks for touch.
  private def lookAt(width: Double): RibbonLook = model.look(width / unit)

  private def heights(width: Double): (Double, Double) =
    val line = lookAt(width).singleLine
    (
      if stripped then FxRibbonPane.Strip * unit else 0.0,
      (if line then FxRibbonPane.Line else FxRibbonPane.Panel) * unit
    )

  private val groups   = new HBox()
  private val panel    = new FxScrollRow(groups)
  private val surface  = new FxRibbonSurface(panel, () => heights(root.getWidth)._2)
  private val tabs     = new FxTabRow()
  private val tabRow   = new FxScrollRow(tabs)
  private val tabSpace = new FxTabSpace(tabRow, parts)
  private val quick    = new HBox(unit)
  private val trail    = new HBox()
  private val strip    = new HBox()
  private val measurer = new Pane()
  private val layer    = new Pane()

  private val root: FxRibbonPane =
    new FxRibbonPane(strip, surface, measurer, layer, () => layout(), heights)
  root.setAccessibleRole(AccessibleRole.PARENT)
  root.setAccessibleText(parts.word("ribbon"))

  /** The ribbon's node, which the editor mounts above the document. */
  def node: Node = root

  groups.getStyleClass.add("ember-ribbon-groups")

  private val popups: FxRibbonPopups = new FxRibbonPopups(() => swallow = true)

  // ---------------------------------------------------------------------------------------------
  // The strip
  // ---------------------------------------------------------------------------------------------

  // In the strip, or without one as the line's first group.
  private val quickButtons = model.ribbon.quickAccess.map { command =>
    val made =
      if stripped then
        new FxCommandButton(command, command.label, ControlSize.Small, parts, plain = true)
      else new FxCommandButton(command, command.label, ControlSize.Small, parts, line = true)
    FxEditorRibbon.describe(made.stop, model.words)
    if stripped then quick.getChildren.add(made.node)
    made
  }

  // The ribbon's own menu at the end of the strip: how it shows (8.1).
  private val menuButton = make.button("ember-ribbon-collapse")
  menuButton.setAccessibleRole(AccessibleRole.MENU_BUTTON)
  menuButton.setAccessibleText(parts.word("ribbon-menu"))
  menuButton.getProperties.put(FxEditorRibbon.MenuKey, RibbonModel.Menu)
  FxRibbonNodes.onAction(menuButton)(openMenu)

  private val menuStop = new FxStop(
    RibbonModel.Menu,
    parts.word("ribbon-menu"),
    menuButton,
    menuButton,
    () => openMenu(byKeys = true),
    Some(() => openMenu(byKeys = true))
  )
  FxEditorRibbon.describe(menuStop, model.words)

  private def openMenu(byKeys: Boolean): Unit =
    popups.toggle(menuButton, byKeys)(FxMenuContent.of(menuLines, parts))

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
          root.requestLayout()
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

  private var tabButtons = Vector.empty[(String, FxRibbonToggle)]

  private def tabButton(tab: ResolvedTab): FxRibbonToggle =
    val made = make.toggle("ember-ribbon-tab")
    if tab.isContextual then made.getStyleClass.add("ember-ribbon-context")
    made.setAccessibleRole(AccessibleRole.TAB_ITEM)
    made.setText(tab.name)
    made.setContentDisplay(jfxc.ContentDisplay.TEXT_ONLY)
    made.getProperties.put(FxEditorRibbon.TabKey, tab.id)
    FxRibbonNodes.onAction(made) { byKeys =>
      // A click on the tab that shows over the document takes the panel away again.
      if model.collapsed && opened && model.selected.exists(_.id == tab.id) then open = false
      else
        select(tab.id)
        if model.collapsed then open = true
      drawTabs()
      if byKeys then into()
    }
    made.addEventHandler(
      MouseEvent.MOUSE_CLICKED,
      (event: MouseEvent) => if event.getClickCount == 2 then collapsed = !model.collapsed
    )
    made

  // The tabs in the strip: the fixed ones, and after a divider those of the contexts that hold. In a
  // strip too narrow for its tabs the selected one is in sight, and so is one that has just appeared
  // (`shown`): a tab nobody sees has no commands.
  private def drawTabs(shown: Vector[String] = Vector.empty): Unit = if stripped then
    val wanted = model.strip
    val redraw = wanted.map(_.id) != tabButtons.map(_._1)
    if redraw then
      val focused = tabButtons.find((_, button) => FxRibbonNodes.hasFocus(button)).map(_._1)
      val known   = tabButtons.toMap
      tabButtons = wanted.map(tab => tab.id -> known.getOrElse(tab.id, tabButton(tab)))
      val shown = Vector.newBuilder[Node]
      var apart = false
      wanted.zip(tabButtons).foreach { case (tab, (_, button)) =>
        if tab.isContextual && !apart then
          apart = true
          shown += FxEditorRibbon.divider(8)
        shown += button
      }
      tabs.getChildren.setAll(shown.result()*)
      focused.foreach(id => tabButtons.find(_._1 == id).foreach(_._2.requestFocus()))
    val selected = model.selected.map(_.id)
    tabButtons.foreach { (id, button) =>
      val on = selected.contains(id)
      button.setSelected(on)
      // The selected tab is a piece of the panel; with the panel away none is.
      val margin = new Insets(0, 0, if on && panelShows then 0 else 5 * unit, 0)
      if HBox.getMargin(button) != margin then HBox.setMargin(button, margin)
    }
    // Where the tabs stand after what has just changed, and not in the next frame.
    if redraw && tabSpace.getScene != null then
      tabSpace.applyCss()
      tabSpace.layout()
    (selected.toVector ++ shown)
      .flatMap(id => tabButtons.find(_._1 == id))
      .foreach((_, button) => tabSpace.reveal(button))
    tabStops()

  // What the arrow keys walk in the strip.
  private def inStrip: Vector[jfxc.ButtonBase] =
    if stripped then quickButtons.map(_.node) ++ tabButtons.map(_._2) :+ menuButton
    else Vector.empty

  // ---------------------------------------------------------------------------------------------
  // The line's ends, in a ribbon without a strip (8.3)
  // ---------------------------------------------------------------------------------------------

  // The quick access items lead the line.
  private val lead: Vector[Node] =
    if stripped || quickButtons.isEmpty then Vector.empty
    else
      val set = new HBox()
      set.getStyleClass.addAll("ember-ribbon-set", "ember-ribbon-set-quick")
      set.setAlignment(Pos.CENTER_LEFT)
      set.setAccessibleText(parts.word("ribbon-quick-access"))
      quickButtons.foreach(button => set.getChildren.add(button.node))
      Vector(set, FxLinePanel.gap())

  // A context's tab is a chip at the line's end, which opens the tab's groups.
  private final class Chip(
      val id: String,
      val button: FxRibbonButton,
      val stop: FxStop,
      val unfold: Boolean => Unit
  )

  private var chips = Vector.empty[Chip]

  private def chip(tab: ResolvedTab): Chip =
    val made = make.button("ember-ribbon-chip")
    made.setAccessibleRole(AccessibleRole.MENU_BUTTON)
    made.setAccessibleText(tab.name)
    made.getProperties.put(FxEditorRibbon.MenuKey, RibbonModel.tabTip(tab.id))
    made.getProperties.put(FxEditorRibbon.ChipKey, tab.id)
    val shown = new HBox(2 * unit, make.text(tab.name, "ember-ribbon-chip-label"), make.arrow())
    shown.setAlignment(Pos.CENTER_LEFT)
    shown.setMouseTransparent(true)
    made.setGraphic(shown)
    HBox.setMargin(made, new Insets(0, 0, 0, 6 * unit))
    def unfold(byKeys: Boolean): Unit =
      popups.toggle(made, byKeys)(new FxGroupsContent(tab.groups, parts))
    FxRibbonNodes.onAction(made)(unfold)
    val stop = new FxStop(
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

  private def ends(): FxLineEnds =
    if stripped then FxEditorRibbon.NoEnds
    else new FxLineEnds(lead, quickButtons.map(_.stop), chips.map(_.button), chips.map(_.stop))

  // ---------------------------------------------------------------------------------------------
  // The panel
  // ---------------------------------------------------------------------------------------------

  private var look: RibbonLook = null
  private var panels           = Map.empty[(Boolean, String), FxPanelView]
  private var last             = Map.empty[String, String]

  private def panelOf(tab: ResolvedTab): FxPanelView =
    val line = look != null && look.singleLine
    panels.getOrElse(
      (line, tab.id), {
        val made =
          if line then new FxLinePanel(tab, parts, () => ends()) else new FxTabPanel(tab, parts)
        panels = panels.updated((line, tab.id), made)
        made
      }
    )

  private def current: Option[FxPanelView] = model.selected.map(panelOf)

  surface.scrollers(
    make.button("ember-ribbon-scroll"),
    make.button("ember-ribbon-scroll"),
    parts
  )

  // The mode and the density for the width there is (8.1). The panels of one look are not those of
  // another: a control of the line is not the panel's.
  private def present(): Unit =
    val next = lookAt(root.getWidth)
    if next != look then
      val focused =
        if look == null then None
        else current.flatMap(_.stops.map(_._3).find(stop => FxRibbonNodes.hasFocus(stop.node)))
      if look != null && next.density != look.density then panels = Map.empty
      look = next
      popups.closeAll()
      endTips()
      hints.hide()
      root.pseudoClassStateChanged(FxEditorRibbon.SingleLine, next.singleLine)
      root.pseudoClassStateChanged(FxEditorRibbon.Touch, next.touch)
      if next.singleLine then
        groups.getStyleClass.setAll("ember-ribbon-groups", "ember-ribbon-line")
      else groups.getStyleClass.setAll("ember-ribbon-groups")
      groups.getChildren.clear()
      panel.start()
      focusAfter = focused.map(_.id)

  // The control that had the focus when the look changed is another node in the new one.
  private var focusAfter = Option.empty[String]

  // The width the groups may take: in the classic ribbon the ribbon's, less the panel's padding and
  // a reserve (7.5); in the line what its padding leaves.
  private def room: Double =
    root.getWidth - (if look.singleLine then FxEditorRibbon.LinePadding
                     else FxEditorRibbon.Reserve) * unit

  private def layout(): Unit =
    if !disposed && root.getScene != null && root.getWidth > 0 then
      present()
      current.foreach { shown =>
        if shown.show(groups, measurer, room) then
          panel.moved()
          tabStops()
        focusAfter.foreach { id =>
          focusAfter = None
          shown.stopFor(id).foreach(_._3.node.requestFocus())
        }
      }

  /** How the ribbon is drawn now: classic or the single line. */
  def shownLook: RibbonLook = if look == null then lookAt(root.getWidth) else look

  /** The layouts the classic panel shows now, by group id: an index into the group's layouts, `-1`
    * for the button a group collapsed to. Empty in the single line.
    */
  def layouts: Vector[(String, Int)] = current.toVector.flatMap {
    case shown: FxTabPanel =>
      shown.tab.groups
        .zip(shown.layouts)
        .map((group, at) => group.id -> (if at == group.layouts.size then -1 else at))
    case _ => Vector.empty
  }

  // The controls of the selected tab as the arrow keys know them, in reading order.
  private[fxribbon] def stops: Vector[FxStop] = current.toVector.flatMap(_.stops.map(_._3))

  /** The measured widths of the selected tab's layouts by group, the collapsed button's last. Empty
    * in the single line.
    */
  def widths: Vector[Vector[Double]] = current match
    case Some(shown: FxTabPanel) => shown.measured
    case _                       => Vector.empty

  /** What the single line shows of each group of the selected tab, by group id: how many of its
    * essentials, none for a group behind the overflow. Empty in the classic ribbon.
    */
  def line: Vector[(String, Int)] = current.toVector.flatMap {
    case shown: FxLinePanel => shown.tab.groups.map(_.id).zip(shown.shown)
    case _                  => Vector.empty
  }

  /** What the single line was measured at, and the width its groups may take: for one who asks the
    * solver again. None in the classic ribbon.
    */
  def lineMeasure: Option[(SingleLine.Measure, Double)] = current match
    case Some(shown: FxLinePanel) => shown.measure.map(_ -> room)
    case _                        => None

  private def showPanel(): Unit =
    model.selected.foreach { tab =>
      surface.setAccessibleText(tab.name)
      groups.getProperties.put(FxEditorRibbon.TabKey, tab.id)
    }
    groups.getChildren.clear()
    panel.start()
    layout()
    current.foreach(_.refresh())
    tabStops()

  // One Tab stop in the strip and one in the panel (9.3); without a strip the line's alone.
  private def tabStops(): Unit =
    val stop = tabButtons
      .find((id, _) => model.selected.exists(_.id == id))
      .map(_._2)
      .orElse(inStrip.headOption)
    inStrip.foreach(button => button.setFocusTraversable(stop.exists(_ eq button)))
    current.foreach { shown =>
      val entry = entryOf(shown)
      shown.stops.foreach((_, _, place) =>
        place.node.setFocusTraversable(entry.exists(_.node eq place.node))
      )
    }

  // Where the focus enters the panel: the control used last in this tab, else the first.
  private def entryOf(shown: FxPanelView): Option[FxStop] =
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

  private def open_=(on: Boolean): Unit =
    if opened != on then
      opened = on
      drawCollapsed()

  private def open: Boolean = opened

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

  private def panelShows: Boolean = !model.collapsed || opened

  private def drawCollapsed(): Unit =
    root.panel(shown = panelShows, over = model.collapsed)
    make
      .icon(if model.collapsed then "keyboard_arrow_down" else "keyboard_arrow_up", 18)
      .foreach(menuButton.setGraphic(_))
    drawTabs()
    if panelShows then layout()

  // ---------------------------------------------------------------------------------------------
  // Commands
  // ---------------------------------------------------------------------------------------------

  private val hints = new FxRibbonHints(parts)
  private val tips  = new FxRibbonKeyTips(parts, layer)

  private var performing = false

  private def perform(run: => Either[EditorError, Unit], back: () => Boolean): Unit =
    if !performing && !disposed && !host.editor.session.isDisposed then
      performing = true
      try
        endTips()
        hints.hide()
        popups.closeAll()
        val dialog = host.openDialog
        run.left.foreach(host.report)
        refresh()
        val opens = host.openDialog.exists(shown => !dialog.contains(shown))
        if !opens && back() then host.focusDocument()
        if model.collapsed then open = false
      finally performing = false

  def showDialog(id: String): Either[EditorError, Unit] =
    // What the ribbon shows, or an item of the editor that its definition leaves out.
    def hidden = host.groups.iterator.flatMap(_.items).collectFirst {
      case item: ToolbarDialog if item.id == id && item.state().enabled => item
    }
    model.ribbon.command(id).filter(command => command.opensDialog && command.state.enabled) match
      case Some(command) => command.run(parts.host)
      case None          => hidden.toRight(ToolbarFailure(id)).flatMap(_.form()).map(host.openForm)

  def refresh(): Unit = if !disposed then
    val before = model.selected.map(_.id)
    // A screen reader hears nothing of a tab that appears: JavaFX has no way to say it (F-RB7).
    val appeared = model.followContexts()
    drawTabs(appeared.map(_.id))
    quickButtons.foreach(_.refresh())
    if model.selected.map(_.id) != before then
      popups.closeAll()
      showPanel()
    else
      // A chip that comes or goes takes its room from the line, or gives it back.
      if drawChips() then
        layout()
        root.requestLayout()
      current.foreach(_.refresh())
    popups.refresh()

  // ---------------------------------------------------------------------------------------------
  // Key tips (9.5)
  // ---------------------------------------------------------------------------------------------

  private var typing: KeyTipState = KeyTipState.Idle

  /** Where typing key tips stands. */
  def keyTips: KeyTipState = typing

  /** The key tips shown now. */
  def shownKeyTips: Vector[String] = tips.shown

  private def endTips(): Unit =
    typing = KeyTipState.Idle
    tips.hide()

  private def tipTargets: Vector[(String, Node, FxTipPlace, Boolean)] =
    typing match
      case KeyTipState.Idle    => Vector.empty
      case KeyTipState.Tabs(_) =>
        val named = model.stripTips
        quickButtons.map(button =>
          (named(button.stop.id), button.node, FxTipPlace.Centre, button.stop.enabled)
        ) ++ tabButtons.map((id, button) =>
          (named(RibbonModel.tabTip(id)), button, FxTipPlace.Centre, true)
        ) :+ (named(RibbonModel.Menu), menuButton, FxTipPlace.Centre, true)
      case KeyTipState.Controls(_, _) =>
        // What is folded away shows its tips on what it is folded into: the first few of them on the
        // button of a group, and one on a control of the line, which is narrow.
        val few = if look != null && look.singleLine then 1 else 3
        current.toVector.flatMap { shown =>
          val named = model.controlTips(shown.tab)
          shown.stops.map(_._3).flatMap { stop =>
            named.get(stop.id) match
              case Some(tip) => Vector((tip, stop.box, stop.tip, stop.enabled))
              // A control folded into a menu or a group shows its tip on what it is folded into.
              case None =>
                val inside = stop.holds.flatMap(named.get).distinct
                Option
                  .when(inside.nonEmpty)(
                    (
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
    // Where the controls stand after what has just changed, and not in the next frame.
    root.applyCss()
    root.layout()
    tips.show(tipTargets.filter(_._1.split(' ').exists(KeyTipSession.shows(_, typed))))

  private def follow(step: KeyTipStep): Unit = step match
    case KeyTipStep.Show(state) => showTips(state)
    case KeyTipStep.Leave       =>
      endTips()
      host.focusDocument()
    case KeyTipStep.Strip(RibbonModel.Menu) =>
      endTips()
      menuButton.requestFocus()
      openMenu(byKeys = true)
    case KeyTipStep.Strip(id) =>
      quickButtons.find(_.stop.id == id) match
        case Some(button) => button.node.fire()
        case None         =>
          val tab = id.stripPrefix("tab:")
          select(tab)
          if model.collapsed then open = true
          tabButtons.find(_._1 == tab).foreach(_._2.requestFocus())
          showTips(KeyTipState.Controls(tab))
    case KeyTipStep.Fire(id) =>
      endTips()
      current.flatMap(_.stopFor(id)).map(_._3).foreach { stop =>
        remember(stop)
        stop.node.requestFocus()
        stop.press()
        // In a group that collapsed, or a menu, the key goes on to the control.
        if stop.id != id then popups.press(id)
      }

  // A key while the tips are shown; answers whether it was theirs.
  private def typed(event: KeyEvent): Boolean =
    val named = typing match
      case KeyTipState.Idle           => Map.empty[String, String]
      case KeyTipState.Tabs(_)        => model.stripTips
      case KeyTipState.Controls(_, _) => current.fold(Map.empty)(p => model.controlTips(p.tab))
    val key = Option(event.getText)
      .filter(text => text.length == 1 && text.head > ' ')
      .orElse(
        Option.when(event.getCode.isLetterKey || event.getCode.isDigitKey)(event.getCode.getChar)
      )
    if typing == KeyTipState.Idle then false
    else if event.getCode == KeyCode.ESCAPE then
      follow(KeyTipSession.escape(typing, stripped))
      true
    else if key.isDefined && !event.isControlDown && !event.isMetaDown then
      follow(
        KeyTipSession.typed(
          typing,
          key.get.head,
          named,
          id =>
            typing match
              case KeyTipState.Tabs(_) =>
                quickButtons.forall(button => button.stop.id != id || button.stop.enabled)
              case _ => current.flatMap(_.stopFor(id)).exists(_._3.enabled)
        )
      )
      true
    else if event.getCode.isModifierKey then false
    else
      // An arrow key ends the tips and goes on as one.
      endTips()
      false

  // ---------------------------------------------------------------------------------------------
  // The keyboard (9.2 and 9.3)
  // ---------------------------------------------------------------------------------------------

  /** Puts the focus on the selected tab and shows the key tips: what `Alt` alone, `F10` and
    * `Alt+F10` do. A ribbon without a strip has one level: the focus goes into its line, and its
    * controls show their tips.
    */
  def enter(): Unit =
    popups.closeAll()
    if stripped then
      tabButtons
        .find((id, _) => model.selected.exists(_.id == id))
        .map(_._2)
        .orElse(inStrip.headOption)
        .foreach(_.requestFocus())
      if options.keyTips then showTips(KeyTipState.Tabs())
    else
      current.foreach { shown =>
        entryOf(shown).foreach(_.node.requestFocus())
        if options.keyTips then showTips(KeyTipState.Controls(shown.tab.id))
      }

  /** Puts the focus on the control used last in the selected tab, without key tips: the walk
    * through the editor's regions.
    */
  def focus(): Unit =
    val target = if model.collapsed then None else current.flatMap(entryOf)
    target.map(_.node).orElse(inStrip.find(_.isFocusTraversable)).foreach(_.requestFocus())

  // From a tab into its panel.
  private def into(): Unit =
    if model.collapsed then open = true
    current.flatMap(entryOf).foreach(_.node.requestFocus())

  private def remember(stop: FxStop): Unit =
    current.foreach { shown =>
      last = last.updated(shown.tab.id, stop.id)
      tabStops()
    }

  private val walk = new FxStopWalk(
    () => current.fold(Vector.empty)(_.stops),
    () =>
      tabButtons
        .find((id, _) => model.selected.exists(_.id == id))
        .foreach(_._2.requestFocus()),
    stop =>
      remember(stop)
      // A group the pointer scrolled out of a narrow panel comes into sight again.
      panel.reveal(stop.box)
  )

  private def alongStrip(event: KeyEvent): Boolean =
    val buttons     = inStrip
    val at          = buttons.indexWhere(FxRibbonNodes.hasFocus)
    def go(to: Int) =
      buttons.lift(to).foreach { button =>
        button.requestFocus()
        // On a tab the selection follows the focus, and the strip brings it into sight, also where
        // it was selected already and the strip was scrolled away from it.
        tabButtons.find(_._2 eq button).foreach { (id, _) =>
          select(id)
          tabSpace.reveal(button)
        }
      }
      true
    val tabsFrom = quickButtons.size
    if at < 0 || event.isMetaDown then false
    else
      (event.getCode, event.isAltDown, event.isControlDown) match
        case (KeyCode.RIGHT, false, false) => go(at + 1)
        case (KeyCode.LEFT, false, false)  => go(at - 1)
        case (KeyCode.RIGHT, false, true)  => go(tabsFrom + tabButtons.size - 1)
        case (KeyCode.LEFT, false, true)   => go(tabsFrom)
        case (KeyCode.HOME, false, false)  => go(0)
        case (KeyCode.END, false, false)   => go(buttons.size - 1)
        case (KeyCode.DOWN, true, false) if buttons(at) eq menuButton =>
          openMenu(byKeys = true)
          true
        case (KeyCode.DOWN, _, false) =>
          into()
          true
        case (KeyCode.UP, false, false)    => true
        case (KeyCode.ENTER, false, false) =>
          // JavaFX leaves Enter to a dialog's default button.
          buttons(at).fire()
          true
        case _ => false

  // A key the ribbon used types nothing: JavaFX sends what it types as an event of its own, which
  // would reach the document when the command gave the focus back to it.
  private var swallow = false

  root.addEventFilter(
    KeyEvent.KEY_PRESSED,
    (event: KeyEvent) =>
      if !event.isConsumed then
        val used =
          if typed(event) then true
          else
            if !event.getCode.isModifierKey then hints.hide()
            val inside = inStrip.exists(FxRibbonNodes.hasFocus)
            if inside then alongStrip(event) || escape(event) || handOver(event)
            else walk.key(event) || escape(event) || handOver(event)
        if used then
          swallow = true
          event.consume()
  )

  private def escape(event: KeyEvent): Boolean =
    event.getCode == KeyCode.ESCAPE && {
      if model.collapsed then open = false
      host.focusDocument()
      true
    }

  // The document's own keys work from the ribbon, as Ctrl+Z; a text being edited keeps its own.
  private def handOver(event: KeyEvent): Boolean =
    val editing = current.exists(
      _.stops.exists((_, _, stop) =>
        FxRibbonNodes.hasFocus(stop.node) && stop.field.exists(_.editing)
      )
    )
    (event.isControlDown || event.isMetaDown) && !editing && host.press(FxKeyChords.of(event))

  private val alt = new FxAltTap()

  // A menu bar in the window has plain Alt and F10, as JavaFX and Windows have it (14.4).
  private def menuBar: Boolean =
    Option(root.getScene).exists(scene => scene.getRoot.lookup(".menu-bar") != null)

  private def composing: Boolean =
    host.editor.editor != null && host.editor.editor.input.composing.nonEmpty

  // The keys that reach the ribbon from wherever the focus is in the editor (9.2).
  private def entering(event: KeyEvent): Unit =
    val plain  = !event.isMetaDown && !event.isShiftDown
    val tapped = alt.hear(event)
    if event.getEventType == KeyEvent.KEY_TYPED then { if swallow then event.consume() }
    else if tapped && !composing && options.keyTips && !menuBar then
      event.consume()
      // Again it goes back, as in Word.
      if typing == KeyTipState.Idle then enter() else follow(KeyTipStep.Leave)
    else if event.getEventType == KeyEvent.KEY_PRESSED then
      swallow = false
      val f10 = event.getCode == KeyCode.F10 && !event.isControlDown && plain
      if f10 && (event.isAltDown || !menuBar) then
        event.consume()
        enter()
      else if event.getCode == KeyCode.F1 && event.isControlDown && !event.isAltDown && plain then
        // Without a strip there are no tabs to leave alone: the key is the application's.
        if stripped then
          event.consume()
          val inside = within(focusOwner)
          collapsed = !model.collapsed
          if inside then focus()
      else if event.getCode == KeyCode.ESCAPE && plain && !event.isControlDown && !event.isAltDown
      then
        // One step back from a header is the body: the way out of the context that holds (6.2). A
        // selection of cells is the document's own to step back from first, and a word being composed
        // the input method's.
        val caret = host.editor.session.selection.exists(_.isInstanceOf[RangeSelection])
        if host.documentFocused && caret && !composing && !popups.isOpen &&
          typing == KeyTipState.Idle
        then
          model.leave.foreach { command =>
            event.consume()
            swallow = true
            perform(command.run(parts.host), () => true)
          }

  private val entrance = host.onKey(entering)

  // ---------------------------------------------------------------------------------------------
  // The pointer and the focus
  // ---------------------------------------------------------------------------------------------

  private def within(node: Node): Boolean = FxRibbonNodes.holds(root, node)

  private def focusOwner: Node = Option(root.getScene).map(_.getFocusOwner).orNull

  // The focus stays in the document: only a text to type in takes it (9.1). JavaFX gives it to a
  // button that is a Tab stop, so while the pointer presses there is none.
  root.addEventFilter(
    MouseEvent.MOUSE_PRESSED,
    (event: MouseEvent) =>
      popups.pointerDown()
      endTips()
      hints.hide()
      leaveField(event.getTarget)
      (inStrip ++ current.toVector.flatMap(_.stops.map(_._3.node)))
        .foreach(_.setFocusTraversable(false))
      Platform.runLater(() => if !disposed then tabStops())
  )

  // A press on another control ends the editing of a field: what was typed is set, and the command
  // finds the focus in the document.
  private def leaveField(target: javafx.event.EventTarget): Unit =
    for
      stop <- stops.find(stop => FxRibbonNodes.hasFocus(stop.node))
      if stop.field.exists(_.editing)
      pressed <- Option(target).collect { case node: Node => node }
      if !FxRibbonNodes.holds(stop.box, pressed)
    do host.focusDocument()

  private def stopAt(target: Node): Option[FxStop] =
    val all = quickButtons.map(_.stop) ++ current.toVector.flatMap(_.stops.map(_._3)) :+ menuStop
    all.find(stop => FxRibbonNodes.holds(stop.box, target))

  root.addEventFilter(
    MouseEvent.MOUSE_ENTERED_TARGET,
    (event: MouseEvent) =>
      event.getTarget match
        case target: Node =>
          stopAt(target).foreach(stop => hints.rest(stop.node, stop.box, stop.id, stop.name))
        case _ => ()
  )
  root.addEventFilter(
    MouseEvent.MOUSE_EXITED_TARGET,
    (event: MouseEvent) =>
      event.getTarget match
        case target: Node if (target eq root) || stopAt(target).isDefined => hints.hide()
        case _                                                            => ()
  )

  // The focus came to a control of the ribbon, or left it.
  private val moved: ChangeListener[Node] = (_, _, now) =>
    hints.hide()
    if now != null && within(now) then
      stopAt(now).foreach { stop =>
        if current.exists(_.stops.exists(_._3 eq stop)) then remember(stop)
        if typing == KeyTipState.Idle then hints.rest(stop.node, stop.box, stop.id, stop.name)
      }
    else if !performing then
      endTips()
      if now != null && model.collapsed then open = false

  // Another window: a tap of Alt that began here does not end here.
  private val activity: ChangeListener[java.lang.Boolean] = (_, _, _) =>
    alt.cancel()
    endTips()
    hints.hide()
  private val windows: ChangeListener[Window] = (_, before, now) =>
    if before != null then before.focusedProperty.removeListener(activity)
    if now != null then now.focusedProperty.addListener(activity)

  root.sceneProperty.addListener { (_, before, now) =>
    if before != null then
      before.focusOwnerProperty.removeListener(moved)
      before.windowProperty.removeListener(windows)
      if before.getWindow != null then before.getWindow.focusedProperty.removeListener(activity)
    if now != null && !disposed then
      now.focusOwnerProperty.addListener(moved)
      now.windowProperty.addListener(windows)
      if now.getWindow != null then now.getWindow.focusedProperty.addListener(activity)
  }

  // A press beside the panel of a collapsed ribbon takes the panel away, and ends a tap of Alt.
  private val beside = host.onPress { event =>
    alt.cancel()
    event.getTarget match
      case target: Node if !within(target) =>
        endTips()
        if opened then open = false
      case _ => ()
  }

  // ---------------------------------------------------------------------------------------------
  // Put together
  // ---------------------------------------------------------------------------------------------

  private var disposed = false

  quick.setAlignment(Pos.CENTER_LEFT)
  quick.setPadding(new Insets(0, 0, unit, 0))
  quick.setAccessibleText(parts.word("ribbon-quick-access"))
  tabs.setAlignment(Pos.BOTTOM_LEFT)
  tabs.setSpacing(2 * unit)
  tabs.setAccessibleText(parts.word("ribbon"))
  trail.setAlignment(Pos.CENTER_LEFT)
  trail.setPadding(new Insets(0, 0, unit, 8 * unit))
  trail.getChildren.add(menuButton)
  strip.setAlignment(Pos.BOTTOM_LEFT)
  strip.setPadding(new Insets(0, 8 * unit, 0, 8 * unit))
  if stripped then
    if quickButtons.nonEmpty then strip.getChildren.addAll(quick, FxEditorRibbon.divider(10))
    strip.getChildren.addAll(tabSpace, trail)
    HBox.setHgrow(tabSpace, Priority.ALWAYS)

  private val regions  = host.walkRegions(this)
  private val commits  = host.editor.session.onCommit(_ => refresh())
  private val painting =
    host.parts.shell.onPointerSelection(() => host.parts.actions.paint().left.foreach(host.report))
  private val pictures = host.selectPictures()
  // A double click on a picture opens its tab (6.2), and without a strip its chip.
  private val activated = host.onActivate { () =>
    val answered = model.ribbon.tabs
      .flatMap(_.context)
      .filter(context => context.select == ContextSelect.OnActivate && context.active())
      .flatMap(context => model.activate(context.id))
    if stripped then
      val before = groups.getProperties.get(FxEditorRibbon.TabKey)
      drawTabs()
      if model.selected.exists(_.id != before) then showPanel()
    else
      refresh()
      // By the pointer, which leaves the focus in the document.
      answered.lastOption
        .flatMap(tab => chips.find(_.id == tab.id))
        .foreach(chip => if !popups.isOpen(chip.button) then chip.unfold(false))
  }

  // A label set in another font has another width.
  root.onFont { () =>
    panels.values.foreach(_.forget())
    root.requestLayout()
  }

  model.followContexts(): Unit
  drawChips(): Unit
  drawCollapsed()
  showPanel()
  quickButtons.foreach(_.refresh())

  def dispose(): Unit = if !disposed then
    disposed = true
    Vector(entrance, beside, regions, commits, painting, pictures, activated).foreach(_.dispose())
    Option(root.getScene).foreach { scene =>
      scene.focusOwnerProperty.removeListener(moved)
      scene.windowProperty.removeListener(windows)
      if scene.getWindow != null then scene.getWindow.focusedProperty.removeListener(activity)
    }
    popups.closeAll()
    hints.hide()
    tips.hide()

object FxEditorRibbon:

  /** The property of a button's node that holds the id of the command it runs. */
  val CommandKey: String = "ember-ribbon-command"

  /** The property of a node that opens a popup: the id of the control it belongs to. */
  val MenuKey: String = "ember-ribbon-menu"

  /** The property of a node that stands for one value of a control: an option, a colour, a step. */
  val ValueKey: String = "ember-ribbon-value"

  /** The property of a tab's button, and of the panel's row of groups: the tab's id. */
  val TabKey: String = "ember-ribbon-tab"

  /** The property of a group's node: the group's id. */
  val GroupKey: String = "ember-ribbon-group"

  /** The property of a chip, a context's tab in a ribbon without a strip: the tab's id. */
  val ChipKey: String = "ember-ribbon-chip"

  /** The ribbon's node while it is the single line, and while its controls are sized for fingers.
    */
  val SingleLine: javafx.css.PseudoClass = javafx.css.PseudoClass.getPseudoClass("single-line")
  val Touch: javafx.css.PseudoClass      = javafx.css.PseudoClass.getPseudoClass("touch")

  // The panel's padding, 3 px on each side, and 6 px that stay free (7.5).
  private val Reserve = 12.0

  // The line's padding: 8 px on each side (12.3).
  private val LinePadding = 16.0

  private val NoEnds = new FxLineEnds()

  /** The addition that puts a ribbon in the place of an editor's toolbar: give it to
    * `FxDocumentEditorOptions.additions`. The ribbon's definition comes from the options' base and
    * from every other addition that is a `RibbonAddition`.
    */
  def addition(options: RibbonOptions = RibbonOptions()): FxEditorChromeAddition =
    new FxEditorChromeAddition:
      def chrome(host: FxEditorChromeHost): FxEditorChrome = apply(host, options)

  private def apply(host: FxEditorChromeHost, options: RibbonOptions): FxEditorRibbon =
    val model =
      RibbonSetup.model(host.parts, host.groups, host.additions, options, FxKeyChords.isMac)
    new FxEditorRibbon(host, model, options)

  /** The ribbon of an editor, if it has one, once it is mounted. */
  def of(editor: FxDocumentEditor): Option[FxEditorRibbon] =
    editor.chrome.collect { case ribbon: FxEditorRibbon => ribbon }

  /** The address of the stylesheet, `ember-fx-ribbon.css`. The ribbon brings it along as its user
    * agent stylesheet; an application's own rules win over it.
    */
  def stylesheet: String = FxRibbonNodes.stylesheet

  private[fxribbon] def divider(below: Double): Region =
    val made = new Region()
    made.getStyleClass.add("ember-ribbon-divider")
    HBox.setMargin(
      made,
      new Insets(0, 8 * FxRibbonNodes.unit, below * FxRibbonNodes.unit, 8 * FxRibbonNodes.unit)
    )
    made

  /** What a screen reader says of a control after its name: its shortcut and its line of help. */
  private[fxribbon] def describe(stop: FxStop, words: RibbonWords): Unit =
    val said = words.shortcut(stop.id).toVector ++
      words.tip(stop.id).orElse(words.tip(stop.id.takeWhile(_ != ':')))
    if said.nonEmpty then stop.node.setAccessibleHelp(said.mkString(". "))
