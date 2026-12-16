package ember.editor.documentcontrol

import ember.editor.actions.{ActionText, DocumentStatus}
import org.scalajs.dom

import scala.scalajs.js

/** The status bar of the browser's `DocumentEditor` (docs/WORD-LEVEL-PLAN.md, 5.12): the page of
  * the selection and the number of pages, the words, the language at the caret, the view buttons
  * and the zoom, drawn from [[DocumentStatus]] as plain elements.
  *
  * `show` is called by the editor whenever something it shows may have changed; the words are
  * counted after a pause, so that typing does not count them at every key.
  */
private[documentcontrol] final class DocumentStatusBar(
    host: dom.Element,
    status: DocumentStatus,
    text: ActionText,
    canSwitch: Boolean,
    switchTo: Boolean => Unit,
    zoomTo: Double => Unit
):

  private val document = host.ownerDocument

  private def element(tag: String, data: String, parent: dom.Element): dom.html.Element =
    val made = document.createElement(tag).asInstanceOf[dom.html.Element]
    if data.nonEmpty then made.setAttribute("data-status", data)
    parent.appendChild(made)
    made

  private def hide(target: dom.Element, on: Boolean): Unit =
    if on then target.setAttribute("hidden", "") else target.removeAttribute("hidden")

  private def button(command: String, label: String, parent: dom.Element): dom.html.Button =
    val made = element("button", "", parent).asInstanceOf[dom.html.Button]
    made.setAttribute("type", "button")
    made.setAttribute("data-command", command)
    made.setAttribute("aria-label", label)
    made.title = label
    made

  host.classList.add("ember-document-editor__status")
  host.setAttribute("role", "group")
  host.setAttribute("aria-label", text("status"))

  private val page     = element("span", "page", host)
  private val words    = element("span", "words", host)
  private val language = element("span", "language", host)
  language.title = text("status-language")
  element("span", "", host).classList.add("ember-document-editor__status-gap")

  private val views = element("span", "view", host)
  views.setAttribute("role", "group")
  views.setAttribute("aria-label", text("view"))
  private val pagesButton = button("view-pages", text("view-pages"), views)
  pagesButton.textContent = "▭"
  private val flowButton = button("view-flow", text("view-flow"), views)
  flowButton.textContent = "≡"
  hide(views, !canSwitch)
  pagesButton.addEventListener("click", (_: dom.MouseEvent) => switchTo(true))
  flowButton.addEventListener("click", (_: dom.MouseEvent) => switchTo(false))

  private val zoom    = element("span", "zoom", host)
  private val smaller = button("zoom-out", text("zoom-out"), zoom)
  smaller.textContent = "−"
  private val slider = element("input", "", zoom).asInstanceOf[dom.html.Input]
  slider.`type` = "range"
  slider.min = "10"
  slider.max = "500"
  slider.step = "1"
  slider.setAttribute("data-command", "zoom")
  slider.setAttribute("aria-label", text("zoom"))
  private val larger = button("zoom-in", text("zoom-in"), zoom)
  larger.textContent = "+"
  private val percent = element("span", "zoom-value", zoom)

  private var shownZoom = 1.0
  smaller.addEventListener(
    "click",
    (_: dom.MouseEvent) => zoomTo(DocumentStatus.nextZoom(shownZoom, up = false))
  )
  larger.addEventListener(
    "click",
    (_: dom.MouseEvent) => zoomTo(DocumentStatus.nextZoom(shownZoom, up = true))
  )
  slider.addEventListener("input", (_: dom.Event) => zoomTo(slider.valueAsNumber / 100))

  private var counting = 0

  /** Shows what the editor reads now: the page of the selection and the count (none without pages),
    * the language and the zoom; the words after a pause, or now with `wordsNow`.
    */
  def show(pages: Option[(Option[Int], Int)], zoomFactor: Double, wordsNow: Boolean): Unit =
    pages match
      case Some((at, count)) =>
        hide(page, false)
        page.textContent = status.pageLabel(at.getOrElse(0), count)
      case None => hide(page, true)
    val tag = status.language
    hide(language, tag.isEmpty)
    language.textContent = tag.fold("")(DocumentStatusBar.languageName(_, text.language))
    tag.foreach(value => language.setAttribute("lang", value))
    pagesButton.setAttribute("aria-pressed", pages.isDefined.toString)
    flowButton.setAttribute("aria-pressed", pages.isEmpty.toString)
    hide(zoom, pages.isEmpty)
    shownZoom = zoomFactor
    slider.value = math.round(zoomFactor * 100).toString
    percent.textContent = status.zoomLabel(zoomFactor)
    if wordsNow then countWords()
    else
      if counting != 0 then dom.window.clearTimeout(counting)
      counting = dom.window.setTimeout(() => countWords(), 300)

  private def countWords(): Unit =
    if counting != 0 then dom.window.clearTimeout(counting)
    counting = 0
    words.textContent = status.wordsLabel(status.words)

  def dispose(): Unit =
    if counting != 0 then dom.window.clearTimeout(counting)
    counting = 0
    while host.firstChild != null do host.removeChild(host.firstChild)

private[documentcontrol] object DocumentStatusBar:

  /** A language's name in the editor's language, "Deutsch (Deutschland)" for `de-DE`, where the
    * browser knows it; else the tag.
    */
  def languageName(tag: String, in: String): String =
    try
      val names = js.Dynamic.newInstance(js.Dynamic.global.Intl.DisplayNames)(
        js.Array(in),
        js.Dynamic.literal(`type` = "language")
      )
      val name = names.of(tag)
      if js.isUndefined(name) || name == null then tag else name.toString
    catch case _: Throwable => tag
