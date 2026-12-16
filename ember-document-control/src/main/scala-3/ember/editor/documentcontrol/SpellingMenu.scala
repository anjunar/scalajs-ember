package ember.editor.documentcontrol

import org.scalajs.dom

/** The menu of a misspelt word, for an editor that checks spelling with its own dictionary rather
  * than the browser's: its suggestions, then Ignore All. A popup at the pointer, outside the
  * editable surface, with the toolbar's menu look; the arrows move between its entries, Enter or a
  * click chooses, Escape or a click elsewhere closes it, and the focus goes back to the editor.
  *
  * @param back
  *   puts the focus back into the editor
  */
final class SpellingMenu(container: dom.Element, label: String, back: () => Unit):

  private var shown: Option[dom.HTMLElement]                               = None
  private var outside: Option[scala.scalajs.js.Function1[dom.Event, Unit]] = None

  /** The open menu's entries, in order. */
  def entries: Vector[String] =
    shown.toVector.flatMap { menu =>
      val items = menu.querySelectorAll("[role=menuitem]")
      (0 until items.length).map(i => items(i).textContent).toVector
    }

  def isOpen: Boolean = shown.isDefined

  /** Opens the menu at the client point `(x, y)`: one entry per `(label, enabled, action)`. */
  def show(x: Double, y: Double, items: Vector[(String, Boolean, () => Unit)]): Unit =
    close(refocus = false)
    val document = container.ownerDocument
    val menu     = document.createElement("div").asInstanceOf[dom.HTMLElement]
    menu.className = "ember-menu__dropdown ember-spelling-menu"
    menu.setAttribute("role", "menu")
    menu.setAttribute("aria-label", label)
    menu.style.left = s"${x}px"
    menu.style.top = s"${y}px"
    items.foreach { (text, enabled, action) =>
      val item = document.createElement("button").asInstanceOf[dom.HTMLButtonElement]
      item.`type` = "button"
      item.className = "ember-menu__item"
      item.setAttribute("role", "menuitem")
      item.textContent = text
      item.disabled = !enabled
      item.addEventListener(
        "click",
        (_: dom.Event) =>
          close()
          action()
      )
      menu.appendChild(item)
    }
    menu.addEventListener(
      "keydown",
      (event: dom.KeyboardEvent) =>
        event.key match
          case "Escape" =>
            event.preventDefault()
            close()
          case "ArrowDown" | "ArrowUp" =>
            event.preventDefault()
            move(menu, if event.key == "ArrowDown" then 1 else -1)
          case _ => ()
    )
    container.appendChild(menu)
    shown = Some(menu)
    val away: scala.scalajs.js.Function1[dom.Event, Unit] = (event: dom.Event) =>
      if !event.target.isInstanceOf[dom.Node] || !menu.contains(event.target.asInstanceOf[dom.Node])
      then close(refocus = false)
    document.addEventListener("pointerdown", away, true)
    outside = Some(away)
    move(menu, 1)

  /** Closes the menu, if it is open, and gives the focus back to the editor. */
  def close(refocus: Boolean = true): Unit =
    shown.foreach { menu =>
      outside.foreach(container.ownerDocument.removeEventListener("pointerdown", _, true))
      outside = None
      shown = None
      if menu.parentNode != null then menu.parentNode.removeChild(menu)
      if refocus then back()
    }

  // The focus to the next enabled entry, round the ends.
  private def move(menu: dom.HTMLElement, step: Int): Unit =
    val items = menu.querySelectorAll("[role=menuitem]:not([disabled])")
    val count = items.length
    if count > 0 then
      val active  = container.ownerDocument.asInstanceOf[dom.HTMLDocument].activeElement
      val current = (0 until count).find(i => items(i) == active)
      val next    = current.fold(if step > 0 then 0 else count - 1)(i => (i + step + count) % count)
      items(next).asInstanceOf[dom.HTMLElement].focus()
