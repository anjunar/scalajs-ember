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

/** The ribbon on JavaFX (docs/RIBBON-PLAN.md, section 14): the classic ribbon of a strip of tabs
  * and a panel of three rows over a [[RibbonModel]], in the place of an `FxDocumentEditor`'s
  * toolbar. An application gives [[FxEditorRibbon.addition]] to the editor's additions.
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

  private val groups   = new HBox()
  private val panel    = new FxScrollRow(groups)
  private val surface  = new FxRibbonSurface(panel)
  private val tabs     = new FxTabRow()
  private val tabSpace = new FxScrollRow(tabs)
  private val quick    = new HBox(unit)
  private val trail    = new HBox()
  private val strip    = new HBox()
  private val measurer = new Pane()
  private val layer    = new Pane()

  private val root = new FxRibbonPane(strip, surface, measurer, layer, () => layout())
  root.setAccessibleRole(AccessibleRole.PARENT)
  root.setAccessibleText(parts.word("ribbon"))

  /** The ribbon's node, which the editor mounts above the document. */
  def node: Node = root

  groups.getStyleClass.add("ember-ribbon-groups")

  private val popups: FxRibbonPopups = new FxRibbonPopups(() => swallow = true)

  // ---------------------------------------------------------------------------------------------
  // The strip
  // ---------------------------------------------------------------------------------------------

  private val quickButtons = model.ribbon.quickAccess.map { command =>
    val made = new FxCommandButton(command, command.label, ControlSize.Small, parts, plain = true)
    FxEditorRibbon.describe(made.stop, model.words)
    quick.getChildren.add(made.node)
    made
  }

  private val collapser = make.button("ember-ribbon-collapse")
  collapser.getProperties.put(FxEditorRibbon.CommandKey, "ribbon-collapse")
  FxRibbonNodes.onAction(collapser) { byKeys =>
    collapsed = !model.collapsed
    if byKeys then collapser.requestFocus()
  }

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
  private def drawTabs(shown: Vector[String] = Vector.empty): Unit =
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
    quickButtons.map(_.node) ++ tabButtons.map(_._2) :+ collapser

  // ---------------------------------------------------------------------------------------------
  // The panel
  // ---------------------------------------------------------------------------------------------

  private var panels = Map.empty[String, FxTabPanel]
  private var last   = Map.empty[String, String]

  private def panelOf(tab: ResolvedTab): FxTabPanel = panels.getOrElse(
    tab.id, {
      val made = new FxTabPanel(tab, parts)
      panels = panels.updated(tab.id, made)
      made
    }
  )

  private def current: Option[FxTabPanel] = model.selected.map(panelOf)

  surface.scrollers(
    make.button("ember-ribbon-scroll"),
    make.button("ember-ribbon-scroll"),
    parts
  )

  // The width the groups may take: the ribbon's, less the panel's padding and a reserve (7.5).
  private def layout(): Unit =
    if !disposed && root.getScene != null && root.getWidth > 0 then
      current.foreach { shown =>
        if shown.show(groups, measurer, root.getWidth - FxEditorRibbon.Reserve * unit) then
          panel.moved()
          tabStops()
      }

  /** The layouts the panel shows now, by group id: an index into the group's layouts, `-1` for the
    * button a group collapsed to.
    */
  def layouts: Vector[(String, Int)] = current.toVector.flatMap { shown =>
    shown.tab.groups
      .zip(shown.layouts)
      .map((group, at) => group.id -> (if at == group.layouts.size then -1 else at))
  }

  // The controls of the selected tab as the arrow keys know them, in reading order.
  private[fxribbon] def stops: Vector[FxStop] = current.toVector.flatMap(_.stops.map(_._3))

  /** The measured widths of the selected tab's layouts by group, the collapsed button's last. */
  def widths: Vector[Vector[Double]] = current.fold(Vector.empty)(_.measured)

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

  // One Tab stop in the strip and one in the panel (9.3).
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
  private def entryOf(shown: FxTabPanel): Option[FxStop] =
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

  /** Shows only the tabs, or the whole ribbon again. */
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
    val (icon, word) =
      if model.collapsed then ("keyboard_arrow_down", "ribbon-pin")
      else ("keyboard_arrow_up", "ribbon-collapse")
    make.icon(icon, 18).foreach(collapser.setGraphic(_))
    collapser.setAccessibleText(parts.word(word))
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
    else current.foreach(_.refresh())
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
        ) :+ (named(RibbonModel.Menu), collapser, FxTipPlace.Centre, true)
      case KeyTipState.Controls(_, _) =>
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
                      inside.take(3).mkString(" ") + (if inside.size > 3 then " …" else ""),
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
      collapser.fire()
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
      follow(KeyTipSession.escape(typing))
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
    * `Alt+F10` do.
    */
  def enter(): Unit =
    popups.closeAll()
    tabButtons
      .find((id, _) => model.selected.exists(_.id == id))
      .map(_._2)
      .orElse(inStrip.headOption)
      .foreach(_.requestFocus())
    if options.keyTips then showTips(KeyTipState.Tabs())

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
        // On a tab the selection follows the focus.
        tabButtons.find(_._2 eq button).foreach((id, _) => select(id))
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
        case (KeyCode.DOWN, _, false)      =>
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
    val all = quickButtons.map(_.stop) ++ current.toVector.flatMap(_.stops.map(_._3)) :+
      new FxStop(
        if model.collapsed then "ribbon-pin" else "ribbon-collapse",
        parts.word(if model.collapsed then "ribbon-pin" else "ribbon-collapse"),
        collapser,
        collapser,
        () => ()
      )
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
  trail.getChildren.add(collapser)
  strip.setAlignment(Pos.BOTTOM_LEFT)
  strip.setPadding(new Insets(0, 8 * unit, 0, 8 * unit))
  if quickButtons.nonEmpty then strip.getChildren.addAll(quick, FxEditorRibbon.divider(10))
  strip.getChildren.addAll(tabSpace, trail)
  HBox.setHgrow(tabSpace, Priority.ALWAYS)

  private val regions  = host.walkRegions(this)
  private val commits  = host.editor.session.onCommit(_ => refresh())
  private val painting =
    host.parts.shell.onPointerSelection(() => host.parts.actions.paint().left.foreach(host.report))
  private val pictures = host.selectPictures()
  // A double click on a picture opens its tab (6.2).
  private val activated = host.onActivate { () =>
    model.ribbon.tabs
      .flatMap(_.context)
      .filter(context => context.select == ContextSelect.OnActivate && context.active())
      .foreach(context => model.activate(context.id))
    val before = groups.getProperties.get(FxEditorRibbon.TabKey)
    drawTabs()
    if model.selected.exists(_.id != before) then showPanel()
  }

  // A label set in another font has another width.
  root.onFont { () =>
    panels.values.foreach(_.forget())
    root.requestLayout()
  }

  model.followContexts(): Unit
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

  // The panel's padding, 3 px on each side, and 6 px that stay free (7.5).
  private val Reserve = 12.0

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
