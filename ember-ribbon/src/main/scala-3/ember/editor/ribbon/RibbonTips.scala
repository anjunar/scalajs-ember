package ember.editor.ribbon

import org.scalajs.dom

import scala.scalajs.js

/** The screen tips (docs/RIBBON-PLAN.md, 9.6): a control's name, its shortcut and a line of help,
  * after a rest of the pointer or of the keyboard's focus, at once when another was up a moment
  * before. They hold no control and go on Escape, on a key, or when the pointer leaves.
  */
private[ribbon] final class RibbonHints(parts: RibbonParts, root: dom.html.Element):

  private val make = parts.make

  private def window: dom.Window =
    root.ownerDocument.asInstanceOf[dom.HTMLDocument].defaultView

  private val shell = make.element("div", "hint")
  shell.setAttribute("popover", "manual")
  shell.setAttribute("role", "tooltip")
  shell.id = RibbonHints.nextId()
  root.appendChild(shell)

  private var timer                     = 0
  private var over: Option[dom.Element] = None
  private var shown                     = false
  private var left                      = 0.0

  /** The control rests under the pointer, or has the keyboard's focus. */
  def rest(element: dom.html.Element, anchor: dom.html.Element, id: String, name: String): Unit =
    if !over.contains(element) then
      hide()
      over = Some(element)
      val soon = js.Date.now() - left < RibbonHints.Again
      timer = window.setTimeout(
        () => show(element, anchor, id, name),
        if soon then 60 else RibbonHints.Rest
      )

  private def show(
      element: dom.html.Element,
      anchor: dom.html.Element,
      id: String,
      name: String
  ): Unit =
    timer = 0
    if element.isConnected && !parts.popups.isOpen then
      val words = parts.model.words
      while shell.firstChild != null do shell.removeChild(shell.firstChild)
      val head = make.element("div", "hint-head")
      head.appendChild(make.span(name))
      words.shortcut(id).foreach(keys => head.appendChild(make.span(keys, "hint-keys")))
      shell.appendChild(head)
      words
        .tip(id)
        .orElse(words.tip(id.takeWhile(_ != ':')))
        .foreach { text =>
          val line = make.element("div", "hint-text")
          line.textContent = text
          shell.appendChild(line)
        }
      shell.style.left = "0"
      shell.style.top = "0"
      shell.asInstanceOf[js.Dynamic].showPopover(): Unit
      val size   = shell.getBoundingClientRect()
      val view   = root.ownerDocument.documentElement
      val placed = PopupPlacement.place(
        RibbonDom.box(anchor),
        size.width,
        size.height,
        Box(0, 0, view.clientWidth, view.clientHeight)
      )
      shell.style.left = s"${placed.x}px"
      shell.style.top = s"${placed.y}px"
      element.setAttribute("aria-describedby", shell.id)
      shown = true

  /** Takes the tip away, and one that waits. */
  def hide(): Unit =
    if timer != 0 then window.clearTimeout(timer)
    timer = 0
    over.foreach(_.removeAttribute("aria-describedby"))
    over = None
    if shown then
      shown = false
      left = js.Date.now()
      shell.asInstanceOf[js.Dynamic].hidePopover(): Unit

  def dispose(): Unit =
    hide()
    shell.remove()

private[ribbon] object RibbonHints:

  /** How long the pointer rests before a tip shows, in milliseconds. */
  val Rest = 600.0

  /** How long after one tip the next shows at once. */
  val Again = 400.0

  private var counter = 0

  def nextId(): String =
    counter += 1
    s"ember-ribbon-hint-$counter"

/** The key tips over the controls (9.5): drawn where the state says, over the lower edge of what
  * they name; a screen reader does not read them.
  */
private[ribbon] final class RibbonKeyTips(parts: RibbonParts, root: dom.html.Element):

  private var drawn = Vector.empty[dom.html.Element]

  /** Draws the tips of `targets`: what each names, where it lies, and whether it can be used. */
  def show(targets: Vector[(String, dom.html.Element, TipPlace, Boolean)]): Unit =
    hide()
    val origin = root.getBoundingClientRect()
    drawn = targets.map { (tip, element, place, enabled) =>
      val made = parts.make.span(tip, "tip")
      made.setAttribute("aria-hidden", "true")
      made.setAttribute("data-tip", tip)
      if !enabled then made.classList.add(RibbonDom.part("tip--off"))
      root.appendChild(made)
      val box    = element.getBoundingClientRect()
      val size   = made.getBoundingClientRect()
      val unit   = size.height / 14
      val (x, y) = place match
        case TipPlace.Centre =>
          (box.left + (box.width - size.width) / 2, box.bottom + 7 * unit - size.height)
        case TipPlace.Start    => (box.left, box.bottom + unit - size.height)
        case TipPlace.Launcher => (box.left - unit - size.width, box.top + unit)
        case TipPlace.Corner   =>
          (box.right + 4 * unit - size.width, box.bottom + 3 * unit - size.height)
      made.style.left = s"${math.max(0, x - origin.left)}px"
      made.style.top = s"${y - origin.top}px"
      made
    }

  def hide(): Unit =
    drawn.foreach(_.remove())
    drawn = Vector.empty

/** Says why a command was refused: under the ribbon for a while, and to a screen reader. */
private[ribbon] final class RibbonNotice(parts: RibbonParts, root: dom.html.Element):

  private val shell = parts.make.element("div", "notice")
  shell.setAttribute("popover", "manual")
  root.appendChild(shell)

  // One live region speaks what happens without the user's doing (11).
  private val live = parts.make.element("div", "live")
  live.setAttribute("role", "status")
  live.setAttribute("aria-live", "polite")
  root.appendChild(live)

  private var timer  = 0
  private var spoken = 0

  private def window: dom.Window =
    root.ownerDocument.asInstanceOf[dom.HTMLDocument].defaultView

  /** The message shown, empty for none. */
  def message: String = if timer == 0 then "" else shell.textContent

  /** Says a line to a screen reader, once: it stands in the live region for a while and goes, so
    * that nobody who reads the page later finds it. The same line again is said again, which a
    * region whose text did not change would not do.
    */
  def speak(text: String): Unit =
    if spoken != 0 then window.clearTimeout(spoken)
    def say(): Unit =
      live.textContent = text
      spoken = window.setTimeout(
        () =>
          spoken = 0
          live.textContent = ""
        ,
        RibbonNotice.Shown
      )
    if live.textContent == text then
      live.textContent = ""
      spoken = window.setTimeout(() => say(), RibbonNotice.Again)
    else say()

  def show(text: String): Unit =
    if timer != 0 then window.clearTimeout(timer)
    if timer != 0 && text.isEmpty then shell.asInstanceOf[js.Dynamic].hidePopover(): Unit
    if text.isEmpty then
      timer = 0
      shell.textContent = ""
    else
      speak(text)
      shell.textContent = text
      if timer == 0 then shell.asInstanceOf[js.Dynamic].showPopover(): Unit
      val box  = root.getBoundingClientRect()
      val size = shell.getBoundingClientRect()
      shell.style.left = s"${math.max(8, box.right - size.width - 12)}px"
      shell.style.top = s"${math.max(8, box.bottom + 8)}px"
      timer = window.setTimeout(() => show(""), RibbonNotice.Shown)

  def dispose(): Unit =
    if timer != 0 then window.clearTimeout(timer)
    if spoken != 0 then window.clearTimeout(spoken)
    timer = 0
    spoken = 0
    shell.remove()
    live.remove()

private[ribbon] object RibbonNotice:

  /** How long a message stays, in milliseconds. */
  val Shown = 6000.0

  /** How long the live region stands empty before the same line is said again. */
  val Again = 40.0
