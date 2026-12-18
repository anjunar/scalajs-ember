package ember.editor.ribbon

import org.scalajs.dom

import scala.scalajs.js

/** What a popup of the ribbon shows: a menu, swatches, a gallery, a collapsed group. */
private[ribbon] trait PopupContent:

  /** The element with the popup's role, which the popup holds. */
  def element: dom.html.Element

  /** Puts the focus on the current entry, or the first: for a popup the keyboard opened. */
  def focus(): Unit

  /** A key pressed inside; answers whether the content used it. */
  def key(event: dom.KeyboardEvent): Boolean

  /** Reads its states again, if what it shows may change while it is open. */
  def refresh(): Unit = ()

  /** More classes for the popup. */
  def classes: Vector[String] = Vector.empty

  /** Makes itself no wider than `width` if it can: a group takes the widest of its layouts that the
    * page has room for.
    */
  def fit(width: Double): Unit = ()

/** The one host of the ribbon's popups (docs/RIBBON-PLAN.md, 10.1 and 13.4): native popovers inside
  * the ribbon's root, so that the browser lays them above everything and closes them on a click
  * outside. One is open at a time, and one more from inside a collapsed group.
  *
  * @param closed
  *   called after the last popup closed
  */
private[ribbon] final class RibbonPopups(
    make: RibbonDom,
    root: dom.html.Element,
    closed: () => Unit
):

  import RibbonPopups.Open

  private var stack   = Vector.empty[Open]
  private var pressed = Vector.empty[dom.Element]

  private def window: dom.Window =
    root.ownerDocument.asInstanceOf[dom.HTMLDocument].defaultView

  /** Whether any popup is open. */
  def isOpen: Boolean = stack.nonEmpty

  /** Whether `anchor` has its popup open. */
  def isOpen(anchor: dom.Element): Boolean = stack.exists(_.anchor eq anchor)

  /** Whether an element is in an open popup. */
  def contains(node: dom.Node): Boolean = stack.exists(_.shell.contains(node))

  /** Notes which popups are open as the pointer goes down: the browser closes them before the click
    * arrives, and a click on the control that opened one means to close it.
    */
  def pointerDown(): Unit = pressed = stack.map(_.anchor)

  /** Opens `content` under `anchor`, or closes it where it is open.
    *
    * @param owner
    *   what gets the focus back when a popup the keyboard opened closes
    */
  def toggle(
      anchor: dom.html.Element,
      owner: dom.html.Element,
      byKeys: Boolean,
      named: String = ""
  )(content: => PopupContent): Unit =
    val was = pressed.exists(_ eq anchor)
    pressed = Vector.empty
    if isOpen(anchor) then close(byKeys)
    else if byKeys || !was then open(anchor, owner, byKeys, named)(content)

  def open(
      anchor: dom.html.Element,
      owner: dom.html.Element,
      byKeys: Boolean,
      named: String = ""
  )(content: => PopupContent): Unit =
    // What the control does not stand in closes: the one popup beside it.
    closeDownTo(stack.indexWhere(_.shell.contains(anchor)) + 1)
    val inside = content
    val shell  = make.element("div", ("popup" +: inside.classes)*)
    shell.setAttribute("popover", "auto")
    shell.appendChild(inside.element)
    if named.nonEmpty && !inside.element.hasAttribute("aria-label") then
      inside.element.setAttribute("aria-label", named)
    stack.lastOption.fold(root)(_.shell).appendChild(shell)
    val made = new Open(shell, anchor, owner, inside, byKeys)
    stack :+= made
    expand(made, on = true)
    shell.addEventListener(
      "toggle",
      (event: dom.Event) =>
        if event.asInstanceOf[js.Dynamic].newState.toString == "closed" then gone(made)
    )
    shell.asInstanceOf[js.Dynamic].showPopover(): Unit
    // What the page has room for, less the popup's own frame.
    val around = shell.getBoundingClientRect().width - inside.element.getBoundingClientRect().width
    inside.fit(
      root.ownerDocument.documentElement.clientWidth - 2 * PopupPlacement.Margin - around
    )
    place(made)
    if byKeys then inside.focus()

  // The control that says it opens something says whether it is open: an arrow, a field.
  private def expand(open: Open, on: Boolean): Unit =
    Vector(open.owner, open.anchor)
      .filter(_.hasAttribute("aria-expanded"))
      .foreach(_.setAttribute("aria-expanded", on.toString))

  // Where the popup stands: the same function as on JavaFX (10.1).
  private def place(open: Open): Unit =
    val shell = open.shell
    shell.style.maxHeight = ""
    shell.style.left = "0"
    shell.style.top = "0"
    val size   = shell.getBoundingClientRect()
    val view   = root.ownerDocument.documentElement
    val placed = PopupPlacement.place(
      RibbonDom.box(open.anchor),
      size.width,
      size.height,
      Box(0, 0, view.clientWidth, view.clientHeight)
    )
    shell.style.left = s"${placed.x}px"
    shell.style.top = s"${placed.y}px"
    shell.style.maxHeight = s"${math.ceil(placed.height)}px"

  /** Reads the open popups' states again. */
  def refresh(): Unit = stack.foreach(_.content.refresh())

  /** Goes on to an item in the popup on top, for a key tip typed (9.5): runs a menu's entry, uses a
    * collapsed group's control.
    */
  def press(id: String): Unit = stack.lastOption.foreach { top =>
    top.content match
      case group: UnfoldedContent => group.press(id): Unit
      case groups: GroupsContent  => groups.press(id): Unit
      case _                      =>
        Option(top.shell.querySelector(s"[data-command=\"$id\"]"))
          .collect { case entry: dom.html.Element => entry.click() }
  }

  /** Closes the popup on top. With `refocus` the control that opened it gets the focus. */
  def close(refocus: Boolean = false): Unit =
    stack.lastOption.foreach { top =>
      closeDownTo(stack.size - 1)
      if refocus then top.owner.focus()
    }

  def closeAll(): Unit = closeDownTo(0)

  private def closeDownTo(count: Int): Unit =
    while stack.size > count do
      val top = stack.last
      if top.shell.asInstanceOf[js.Dynamic].matches(":popover-open").asInstanceOf[Boolean] then
        top.shell.asInstanceOf[js.Dynamic].hidePopover(): Unit
      gone(top)

  // A popup closed, by the ribbon or by the browser.
  private def gone(open: Open): Unit =
    val at = stack.indexWhere(_ eq open)
    if at >= 0 then
      val (kept, left) = stack.splitAt(at)
      stack = kept
      left.reverseIterator.foreach { closing =>
        expand(closing, on = false)
        // The focus was in it: it would be nowhere, and the page would have the keys.
        val focused =
          closing.shell.contains(root.ownerDocument.asInstanceOf[dom.HTMLDocument].activeElement)
        if focused then closing.owner.focus()
        closing.shell.remove()
      }
      if stack.isEmpty then closed()

  /** A key pressed while a popup has the focus; answers whether it was used. */
  def key(event: dom.KeyboardEvent): Boolean =
    stack.lastOption.exists { top =>
      top.shell.contains(event.target.asInstanceOf[dom.Node]) && {
        if event.key == "Escape" || (event.key == "ArrowUp" && event.altKey) then
          close(refocus = true)
          true
        else if event.key == "Tab" then
          // A popup has no Tab stops of its own: Tab goes on from the control that opened it.
          close(refocus = true)
          false
        else top.content.key(event)
      }
    }

  private val moved: js.Function1[dom.Event, Unit] = event =>
    if isOpen then
      event.target match
        // A scroll of what a control with an open popup sits in takes the control away from under it:
        // the page, the box the ribbon stands in, a panel that scrolls its groups. The popup closes,
        // and those opened from inside it. Another scroll is no one's: a strip that scrolls its tabs,
        // a list that scrolls in its popup.
        case node: dom.Node =>
          val at = stack.indexWhere(open => node.contains(open.anchor))
          if at >= 0 then closeDownTo(at)
        // The window's size.
        case _ => closeAll()

  private val left: js.Function1[dom.Event, Unit] = _ => if isOpen then closeAll()

  window.addEventListener("scroll", moved, true)
  window.addEventListener("resize", moved)
  window.addEventListener("blur", left)

  def dispose(): Unit =
    closeAll()
    window.removeEventListener("scroll", moved, true)
    window.removeEventListener("resize", moved)
    window.removeEventListener("blur", left)

private[ribbon] object RibbonPopups:

  private final class Open(
      val shell: dom.html.Element,
      val anchor: dom.html.Element,
      val owner: dom.html.Element,
      val content: PopupContent,
      val byKeys: Boolean
  )
