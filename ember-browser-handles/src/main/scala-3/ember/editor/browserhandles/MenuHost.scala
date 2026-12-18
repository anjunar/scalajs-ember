package ember.editor.browserhandles

import ember.editor.core.Subscription
import ember.editor.handles.MenuEntry
import org.scalajs.dom

import scala.scalajs.js

/** Where a context menu of the handles opens (WL11, D-WL273): the seam between the menus' content,
  * which `ember-handles` makes from the editor's items, and what draws them. [[MenuHost.native]]
  * draws a popup of the page's own elements, in the look of the spelling menu; an application that
  * has a menu of its own -- a viewport's overlay, say -- gives another host to [[BrowserHandles]],
  * and nothing else changes.
  */
trait MenuHost:

  /** Opens a menu of `entries` at the client point `(x, y)` of `owner`, labelled `label`; `back`
    * gives the focus back to the editor when it closes. Disposing the answer closes it.
    */
  def show(
      owner: dom.HTMLDocument,
      x: Double,
      y: Double,
      label: String,
      entries: Vector[MenuEntry],
      back: () => Unit
  ): Subscription

object MenuHost:

  /** The page's own popup: a `menu` of buttons at the pointer, kept inside the window. */
  val native: MenuHost = new NativeMenuHost

/** A menu of the page's own elements: `role="menu"` with `menuitem`s, a choice's options as a group
  * of `menuitemradio`s in it. The arrows move between the entries, Home and End to the ends, Enter
  * or a click runs one, Escape, Tab or a click elsewhere closes the menu.
  */
private final class NativeMenuHost extends MenuHost:

  def show(
      owner: dom.HTMLDocument,
      x: Double,
      y: Double,
      label: String,
      entries: Vector[MenuEntry],
      back: () => Unit
  ): Subscription =
    val menu = owner.createElement("div").asInstanceOf[dom.HTMLElement]
    menu.className = "ember-menu__dropdown ember-spelling-menu ember-context-menu"
    menu.setAttribute("role", "menu")
    menu.setAttribute("aria-label", label)
    menu.style.position = "fixed"
    menu.style.zIndex = "90001"
    menu.style.left = s"${x}px"
    menu.style.top = s"${y}px"
    var open                                        = true
    var away: Option[js.Function1[dom.Event, Unit]] = None

    def close(refocus: Boolean): Unit =
      if open then
        open = false
        away.foreach(owner.removeEventListener("pointerdown", _, true))
        if menu.parentNode != null then menu.parentNode.removeChild(menu)
        if refocus then back()

    def item(entry: MenuEntry, role: String): dom.HTMLElement =
      val button = owner.createElement("button").asInstanceOf[dom.HTMLButtonElement]
      button.`type` = "button"
      button.className = "ember-menu__item"
      button.setAttribute("role", role)
      button.setAttribute("data-ember-menu-id", entry.id)
      button.textContent = entry.label
      button.disabled = !entry.enabled
      if role != "menuitem" || entry.checked then
        button.setAttribute("aria-checked", entry.checked.toString)
      if entry.checked then button.classList.add("ember-menu__item--checked")
      button.addEventListener(
        "click",
        (_: dom.Event) =>
          close(refocus = true)
          entry.run(): Unit
      )
      button

    entries.foreach { entry =>
      if entry.separator then
        val line = owner.createElement("div").asInstanceOf[dom.HTMLElement]
        line.setAttribute("role", "separator")
        line.style.borderTop = "1px solid currentColor"
        line.style.opacity = "0.25"
        line.style.margin = "2px 0"
        menu.appendChild(line)
      else if entry.children.nonEmpty then
        val group = owner.createElement("div").asInstanceOf[dom.HTMLElement]
        group.setAttribute("role", "group")
        group.setAttribute("aria-label", entry.label)
        val title = owner.createElement("div").asInstanceOf[dom.HTMLElement]
        title.textContent = entry.label
        title.setAttribute("aria-hidden", "true")
        title.style.fontSize = "0.85em"
        title.style.opacity = "0.7"
        title.style.padding = "2px 6px"
        group.appendChild(title)
        entry.children.foreach(child => group.appendChild(item(child, "menuitemradio")))
        menu.appendChild(group)
      else menu.appendChild(item(entry, if entry.checked then "menuitemcheckbox" else "menuitem"))
    }

    def focusable: Vector[dom.HTMLElement] =
      val found = menu.querySelectorAll("button:not([disabled])")
      (0 until found.length).map(found(_).asInstanceOf[dom.HTMLElement]).toVector

    def move(step: Int): Unit =
      val all = focusable
      if all.nonEmpty then
        val active = owner.asInstanceOf[dom.HTMLDocument].activeElement
        val at     = all.indexWhere(_ == active)
        val next   =
          if at < 0 then if step > 0 then 0 else all.length - 1
          else (at + step + all.length) % all.length
        all(next).focus()

    menu.addEventListener(
      "keydown",
      (event: dom.KeyboardEvent) =>
        event.key match
          case "Escape" =>
            event.preventDefault()
            close(refocus = true)
          case "Tab" =>
            event.preventDefault()
            close(refocus = true)
          case "ArrowDown" =>
            event.preventDefault()
            move(1)
          case "ArrowUp" =>
            event.preventDefault()
            move(-1)
          case "Home" =>
            event.preventDefault()
            focusable.headOption.foreach(_.focus())
          case "End" =>
            event.preventDefault()
            focusable.lastOption.foreach(_.focus())
          case _ => ()
    )
    owner.body.appendChild(menu)
    // Inside the window: a menu near the right or the bottom edge opens to the other side.
    val box    = menu.getBoundingClientRect()
    val window = owner.defaultView
    if box.right > window.innerWidth then menu.style.left = s"${math.max(0.0, x - box.width)}px"
    if box.bottom > window.innerHeight then menu.style.top = s"${math.max(0.0, y - box.height)}px"
    val outside: js.Function1[dom.Event, Unit] = event =>
      event.target match
        case node: dom.Node if menu.contains(node) => ()
        case _                                     => close(refocus = false)
    owner.addEventListener("pointerdown", outside, true)
    away = Some(outside)
    move(1)
    Subscription(() => close(refocus = false))
