package ember.editor.fxribbon

import ember.editor.ribbon.{Box, PopupPlacement}
import javafx.beans.InvalidationListener
import javafx.scene.Node
import javafx.scene.control.ScrollPane
import javafx.scene.input.{KeyCode, KeyEvent}
import javafx.scene.layout.{Region, VBox}
import javafx.stage.{Popup, PopupWindow, Screen, Window}

/** What a popup of the ribbon shows: a menu, swatches, a gallery, a collapsed group. */
private[fxribbon] trait FxPopupContent:

  /** The node with the popup's role, which the popup holds. */
  def node: Region

  /** Puts the focus on the current entry, or the first: for a popup the keyboard opened. */
  def focus(): Unit

  /** A key pressed inside; answers whether the content used it. */
  def key(event: KeyEvent): Boolean

  /** Reads its states again, if what it shows may change while it is open. */
  def refresh(): Unit = ()

  /** More style classes for the popup. */
  def classes: Vector[String] = Vector.empty

  /** Makes itself no wider than `width` if it can: a group takes the widest of its layouts that the
    * screen has room for.
    */
  def fit(width: Double): Unit = ()

/** The one host of the ribbon's popups (docs/RIBBON-PLAN.md, 10.1 and 14.4): JavaFX popups that
  * hide on a press outside, placed by the same function as in the browser. One is open at a time,
  * and one more from inside a collapsed group. The window keeps the focus where it is; a popup the
  * keyboard opened has a focus of its own, to which the keys go first.
  *
  * The menus are drawn here too and are no `ContextMenu`s: one look and one placement for every
  * popup, the browser's, which a menu of Modena's would not have.
  *
  * @param used
  *   told when a key was the popup's: it types nothing afterwards
  */
private[fxribbon] final class FxRibbonPopups(used: () => Unit):

  import FxRibbonPopups.*

  private var stack     = Vector.empty[Open]
  private var dismissed = Vector.empty[Node]
  private var pressed   = Vector.empty[Node]

  /** Whether any popup is open. */
  def isOpen: Boolean = stack.nonEmpty

  /** Whether `anchor` has its popup open. */
  def isOpen(anchor: Node): Boolean = stack.exists(_.anchor eq anchor)

  /** The content of the popup on top. */
  def current: Option[FxPopupContent] = stack.lastOption.map(_.content)

  /** The popup on top, for where it stands. */
  def window: Option[PopupWindow] = stack.lastOption.map(_.popup)

  /** The pointer goes down in the ribbon: what the press has just dismissed is not opened again by
    * the click that follows, for that click meant to close it.
    */
  def pointerDown(): Unit =
    pressed = dismissed
    dismissed = Vector.empty

  /** Opens `content` under `anchor`, or closes it where it is open. */
  def toggle(anchor: Node, byKeys: Boolean)(content: => FxPopupContent): Unit =
    val was = pressed.exists(_ eq anchor)
    pressed = Vector.empty
    dismissed = Vector.empty
    if isOpen(anchor) then close()
    else if byKeys || !was then open(anchor, byKeys)(content)

  def open(anchor: Node, byKeys: Boolean)(content: => FxPopupContent): Unit =
    closeDownTo(stack.indexWhere(open => within(open.shell, anchor)) + 1)
    if anchor.getScene != null && anchor.getScene.getWindow != null then
      val inside = content
      val shell  = new FxRibbonRoot
      shell.getStyleClass.add("ember-ribbon-popup")
      inside.classes.foreach(shell.getStyleClass.add(_))
      shell.getChildren.add(inside.node)
      val popup = new Popup()
      popup.setAutoFix(false)
      popup.setAutoHide(true)
      // The press that closes it reaches what it is on, as in the browser.
      popup.setConsumeAutoHidingEvents(false)
      popup.setHideOnEscape(false)
      popup.setAnchorLocation(PopupWindow.AnchorLocation.CONTENT_TOP_LEFT)
      popup.getContent.add(shell)
      val made = new Open(popup, shell, anchor, inside, byKeys)
      popup.getScene.addEventFilter(KeyEvent.KEY_PRESSED, (event: KeyEvent) => key(made, event))
      // What a key types does not go on to the control that opened the popup.
      popup.getScene.addEventHandler(
        KeyEvent.KEY_TYPED,
        (event: KeyEvent) => if hasKeys(made) then event.consume()
      )
      popup.setOnAutoHide(_ => dismissed :+= anchor)
      popup.setOnHidden(_ => gone(made))
      stack :+= made
      expand(made, on = true)
      show(made)
      if byKeys then inside.focus()

  private def within(shell: Node, node: Node): Boolean =
    Iterator.iterate(node)(_.getParent).takeWhile(_ != null).exists(_ eq shell)

  // Placed by the same function as in the browser, in the screen's coordinates (10.1).
  private def show(open: Open): Unit =
    val bounds = open.anchor.localToScreen(open.anchor.getLayoutBounds)
    val anchor = Box(bounds.getMinX, bounds.getMinY, bounds.getWidth, bounds.getHeight)
    val screen = screenOf(anchor)
    dress(open.popup, open.anchor)
    open.shell.applyCss()
    // What the screen has room for, less the popup's own frame.
    val around = open.shell.prefWidth(-1) - open.content.node.prefWidth(-1)
    open.content.fit(screen.width - 2 * PopupPlacement.Margin - around)
    open.shell.applyCss()
    val width  = math.ceil(open.shell.prefWidth(-1))
    val height = math.ceil(open.shell.prefHeight(width))
    val placed = PopupPlacement.place(anchor, width, height, screen)
    val wide   =
      if placed.height >= height then width
      else
        // No side has room for all of it: it scrolls inside.
        open.shell.getChildren.remove(open.content.node)
        val scroll = new ScrollPane(open.content.node)
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER)
        scroll.setFitToWidth(true)
        scroll.setFocusTraversable(false)
        scroll.getStyleClass.add("ember-ribbon-scrolling")
        open.shell.getChildren.add(scroll)
        VBox.setVgrow(scroll, javafx.scene.layout.Priority.ALWAYS)
        open.shell.setMaxHeight(placed.height)
        open.shell.setPrefHeight(placed.height)
        width + 12 * FxRibbonNodes.unit
    open.shell.setPrefWidth(wide)
    open.popup.show(open.anchor, math.round(placed.x).toDouble, math.round(placed.y).toDouble)
    val window                      = owning(open.anchor)
    val moved: InvalidationListener = _ => closeAll()
    Vector(window.xProperty, window.yProperty, window.widthProperty, window.heightProperty)
      .foreach { property =>
        property.addListener(moved)
        open.watched :+= (() => property.removeListener(moved))
      }

  private def owning(node: Node): Window = node.getScene.getWindow match
    case popup: PopupWindow => Option(popup.getOwnerWindow).getOrElse(popup)
    case window             => window

  private def expand(open: Open, on: Boolean): Unit =
    open.anchor.pseudoClassStateChanged(FxRibbonNodes.Showing, on)

  // The keys go to the popup before the window has them (the popup's window redirects them).
  private def key(open: Open, event: KeyEvent): Unit =
    if stack.lastOption.contains(open) then
      val up = event.getCode == KeyCode.UP && event.isAltDown
      if event.getCode == KeyCode.ESCAPE || up then
        event.consume()
        used()
        close()
      else if !hasKeys(open) then
        // Opened by the pointer, it does not have the keys: typing goes on without it.
        if !event.getCode.isModifierKey then closeAll()
      else if open.content.key(event) then
        event.consume()
        used()
      else if event.getCode == KeyCode.TAB then closeAll()

  // A popup the keyboard opened has the keys, and one whose text the pointer is in.
  private def hasKeys(open: Open): Boolean =
    open.byKeys || FxRibbonNodes.holds(open.shell, open.popup.getScene.getFocusOwner)

  /** Reads the open popups' states again. */
  def refresh(): Unit = stack.foreach(_.content.refresh())

  /** Goes on to an item in the popup on top, for a key tip typed (9.5). */
  def press(id: String): Unit = stack.lastOption.foreach(_.content match
    case group: FxUnfoldedContent => group.press(id): Unit
    case groups: FxGroupsContent  => groups.press(id): Unit
    case entries: FxEntryContent  => entries.press(id)
    case _                        => ())

  /** Closes the popup on top; the control that opened it has the focus still. */
  def close(): Unit = if stack.nonEmpty then closeDownTo(stack.size - 1)

  def closeAll(): Unit = closeDownTo(0)

  private def closeDownTo(count: Int): Unit =
    while stack.size > count do
      val top = stack.last
      gone(top)
      top.popup.hide()

  // A popup closed, by the ribbon or by a press outside.
  private def gone(open: Open): Unit =
    val at = stack.indexWhere(_ eq open)
    if at >= 0 then
      val (kept, left) = stack.splitAt(at)
      stack = kept
      left.reverseIterator.foreach { closing =>
        expand(closing, on = false)
        closing.watched.foreach(_())
        if closing ne open then closing.popup.hide()
      }

private[fxribbon] object FxRibbonPopups:

  /** What is visible of the screen a control is on, without the task bar. */
  def screenOf(anchor: Box): Box =
    val found = Screen.getScreensForRectangle(
      anchor.x,
      anchor.y,
      math.max(1, anchor.width),
      math.max(1, anchor.height)
    )
    val bounds = (if found.isEmpty then Screen.getPrimary else found.get(0)).getVisualBounds
    Box(bounds.getMinX, bounds.getMinY, bounds.getWidth, bounds.getHeight)

  /** Gives a popup the application's stylesheets before it is measured, and what the window's root
    * sets by itself, a dark `-fx-base` for one.
    */
  def dress(popup: Popup, anchor: Node): Unit =
    val from = anchor.getScene
    val to   = popup.getScene
    to.getStylesheets.setAll(from.getStylesheets)
    if from.getUserAgentStylesheet != null then
      to.setUserAgentStylesheet(from.getUserAgentStylesheet)
    to.getRoot.setStyle(from.getRoot.getStyle)

  private final class Open(
      val popup: Popup,
      val shell: FxRibbonRoot,
      val anchor: Node,
      val content: FxPopupContent,
      val byKeys: Boolean
  ):
    var watched: Vector[() => Unit] = Vector.empty
