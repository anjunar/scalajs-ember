package ember.editor.browserreview

import ember.editor.core.*
import ember.editor.review.{ChangeEntry, ThreadEntry}
import ember.editor.reviewactions.ReviewPane
import org.scalajs.dom

/** The reviewing pane in the browser (docs/WORD-LEVEL-PLAN.md, 5.9; WL8, D-WL202): an `<aside>`
  * after the editor's surface with the changes and the comment threads of [[ReviewPane]], each with
  * its buttons. It is drawn again after the document changed, while it is visible.
  *
  * @param refreshed
  *   called after an action of the pane ran, for the toolbar to show the new state
  */
final class BrowserReviewPane(
    pane: ReviewPane,
    surface: dom.Element,
    refreshed: () => Unit
):

  private val document = surface.ownerDocument
  private val text     = pane.text

  /** The pane's element. */
  val element: dom.HTMLElement = document.createElement("aside").asInstanceOf[dom.HTMLElement]
  element.className = "ember-review-pane"
  element.setAttribute("aria-label", text("reviewing-pane"))
  element.setAttribute("hidden", "")
  Option(surface.parentNode).foreach(_.insertBefore(element, surface.nextSibling))

  private var shown    = false
  private var message  = ""
  private val changing = pane.onChange(() => if shown then draw())

  /** Whether the pane is shown. */
  def visible: Boolean = shown

  def visible_=(on: Boolean): Unit =
    shown = on
    if on then
      element.removeAttribute("hidden")
      draw()
    else element.setAttribute("hidden", "")

  /** Takes the pane away. */
  def dispose(): Unit =
    changing.dispose()
    Option(element.parentNode).foreach(_.removeChild(element))

  // -----------------------------------------------------------------------------------------

  private def run(action: => Either[EditorError, Unit]): Unit =
    message = action.fold(_.message, _ => "")
    draw()
    refreshed()

  private def node(tag: String, className: String = "", content: String = ""): dom.HTMLElement =
    val created = document.createElement(tag).asInstanceOf[dom.HTMLElement]
    if className.nonEmpty then created.className = className
    if content.nonEmpty then created.textContent = content
    created

  private def button(label: String, action: => Either[EditorError, Unit]): dom.HTMLElement =
    val created =
      node("button", "ember-review-pane__button", label).asInstanceOf[dom.HTMLButtonElement]
    created.`type` = "button"
    created.addEventListener("click", (_: dom.Event) => run(action))
    created

  private def draw(): Unit =
    while element.firstChild != null do element.removeChild(element.firstChild)
    val overview = pane.overview
    if message.nonEmpty then element.appendChild(node("p", "ember-review-pane__message", message))
    if overview.isEmpty then
      element.appendChild(node("p", "ember-review-pane__empty", text("no-changes")))
    else
      if overview.changes.nonEmpty then
        element.appendChild(node("h3", "", s"${text("changes")} (${overview.changes.size})"))
        val list = node("ol", "ember-review-pane__changes")
        overview.changes.foreach(entry => list.appendChild(change(entry)))
        element.appendChild(list)
      if overview.threads.nonEmpty then
        element.appendChild(node("h3", "", s"${text("comments")} (${overview.threads.size})"))
        val list = node("ol", "ember-review-pane__threads")
        overview.threads.foreach(thread => list.appendChild(this.thread(thread)))
        element.appendChild(list)

  private def change(entry: ChangeEntry): dom.HTMLElement =
    val item = node("li", "ember-review-pane__change")
    item.setAttribute("data-ember-change", entry.change.id)
    item.appendChild(
      node("div", "ember-review-pane__byline", pane.byline(entry.change.author, entry.change.at))
    )
    item.appendChild(node("div", "ember-review-pane__kind", pane.describe(entry)))
    if entry.text.nonEmpty then item.appendChild(node("q", "ember-review-pane__quote", entry.text))
    item.appendChild(button(text("go-to"), pane.goTo(entry)))
    item.appendChild(button(text("accept"), pane.accept(entry)))
    item.appendChild(button(text("reject"), pane.reject(entry)))
    item

  private def thread(entry: ThreadEntry): dom.HTMLElement =
    val item = node("li", "ember-review-pane__thread")
    item.setAttribute("data-ember-thread", entry.thread.value)
    if entry.resolved then item.classList.add("ember-review-pane__thread--resolved")
    if entry.quoted.nonEmpty then
      item.appendChild(node("q", "ember-review-pane__quote", entry.quoted))
    entry.comments.foreach { comment =>
      item.appendChild(
        node("div", "ember-review-pane__byline", pane.byline(comment.author, comment.at))
      )
      item.appendChild(node("div", "ember-review-pane__text", comment.text))
    }
    if entry.resolved then
      item.appendChild(node("div", "ember-review-pane__kind", text("resolved")))
    val reply = document.createElement("input").asInstanceOf[dom.HTMLInputElement]
    reply.className = "ember-review-pane__reply"
    reply.setAttribute("aria-label", text("reply-text"))
    item.appendChild(reply)
    item.appendChild(button(text("reply"), pane.reply(entry, reply.value)))
    if entry.range.isDefined then item.appendChild(button(text("go-to"), pane.goTo(entry)))
    item.appendChild(
      if entry.resolved then button(text("reopen"), pane.resolve(entry, resolved = false))
      else button(text("resolve"), pane.resolve(entry, resolved = true))
    )
    item.appendChild(button(text("delete-thread"), pane.delete(entry)))
    item
