package ember.editor.browserreview

import ember.editor.browserdecoration.BrowserDecorations
import ember.editor.core.*
import ember.editor.documentcontrol.{DocumentEditorView, DocumentViewAddition}
import ember.editor.review.{ReviewDecorations, ReviewDisplay}
import ember.editor.reviewactions.{ReviewAddition, ReviewPane, ReviewViewState}
import org.scalajs.dom

/** The review in the browser's document editor (docs/WORD-LEVEL-PLAN.md, 5.9; WL8, D-WL202): the
  * Review group, and on the editor's view
  *
  *   - the display: the surface says it in `data-ember-review-display`, and the review's stylesheet
  *     hides the `<del>` or `<ins>` runs it hides; a caret the model keeps in hidden text is shown
  *     beside it;
  *   - the review's decorations: authors' colours, comment ranges, change bars;
  *   - the reviewing pane, after the surface in the editor's element, with the class
  *     `ember-review-pane`; while it is shown the editor's element has the class
  *     `ember-review-side` and lays the two out side by side.
  *
  * Give it to `DocumentEditorOptions.additions`, and the review's profile addition
  * (`Review.addition`) to the profile.
  */
final class BrowserReview(state: ReviewViewState = new ReviewViewState())
    extends ReviewAddition(state)
    with DocumentViewAddition:

  def attach(shown: DocumentEditorView): Subscription =
    val editor  = shown.editor
    val surface = shown.surface
    val window  = surface.ownerDocument
      .asInstanceOf[scala.scalajs.js.Dynamic]
      .defaultView
      .asInstanceOf[dom.Window]
    BrowserReview.install(surface.ownerDocument, BrowserDecorations.isSupported(window))
    val source = editor.decorations.add(state.decorations)
    shown.painter.drawMargins(key =>
      val bar = BrowserDecorations.bar(key).asInstanceOf[dom.HTMLElement]
      if key == ReviewDecorations.ChangeBar then
        bar.className = "ember-margin-item ember-review-bar"
      bar
    )
    val presented = shown.selection.present(point =>
      ReviewDisplay.shownPoint(editor.session.document, point, state.display)
    )
    val pane = new BrowserReviewPane(
      new ReviewPane(editor.session, editor.options.text, () => editor.editable),
      surface,
      () => editor.refreshCommands()
    )
    def show(): Unit =
      surface.setAttribute(BrowserReview.DisplayAttribute, state.display.key)
      pane.visible = state.paneShown
      if state.paneShown then shown.container.classList.add("ember-review-side")
      else shown.container.classList.remove("ember-review-side")
      shown.selection.sync(): Unit
    show()
    val following = state.onChange(() =>
      show()
      editor.refreshCommands()
    )
    Subscription { () =>
      following.dispose()
      pane.dispose()
      presented.dispose()
      shown.painter.drawMargins(BrowserDecorations.bar)
      source.dispose()
      surface.removeAttribute(BrowserReview.DisplayAttribute)
      shown.container.classList.remove("ember-review-side")
    }

object BrowserReview:

  /** The attribute of the editor's surface that names the display (`ReviewDisplay.key`). */
  val DisplayAttribute: String = "data-ember-review-display"

  private val StylesId = "ember-review-styles"

  /** The review's stylesheet, once per document, first in the head so that a page's own rules win.
    * Where the browser paints inline decorations, the review's colours replace the browser's own
    * lines under `<ins>` and through `<del>`.
    */
  def install(document: dom.Document, decorated: Boolean): Unit =
    if document.getElementById(StylesId) == null then
      Option(document.asInstanceOf[dom.HTMLDocument].head).foreach { head =>
        val style = document.createElement("style")
        style.id = StylesId
        style.textContent = css(decorated)
        head.insertBefore(style, head.firstChild)
      }

  /** The stylesheet. */
  def css(decorated: Boolean): String =
    val shown = s"[$DisplayAttribute]"
    Vector(
      s"""$shown[$DisplayAttribute="final"] del,$shown[$DisplayAttribute="simple-markup"] del,""" +
        s"""$shown[$DisplayAttribute="original"] ins{display:none}""",
      s"""$shown[$DisplayAttribute="final"] ins,$shown[$DisplayAttribute="simple-markup"] ins,""" +
        s"""$shown[$DisplayAttribute="original"] del{text-decoration:none}""",
      if decorated then s"$shown ins,$shown del{text-decoration:none}" else "",
      ".ember-review-bar{background:var(--ember-review-bar,#b40000)}",
      ".ember-document-editor.ember-review-side{display:grid;" +
        "grid-template-columns:minmax(0,1fr) var(--ember-review-pane-width,18rem);column-gap:.5rem;align-items:start}",
      ".ember-document-editor.ember-review-side>*{grid-column:1/-1}",
      ".ember-document-editor.ember-review-side>.ember-document-editor__surface{grid-column:1}",
      ".ember-document-editor.ember-review-side>.ember-review-pane{grid-column:2}",
      ".ember-review-pane{font:inherit;font-size:.875em;max-height:80vh;overflow:auto;" +
        "border:1px solid currentColor;padding:.5rem}",
      ".ember-review-pane[hidden]{display:none}",
      ".ember-review-pane h3{font-size:1em;margin:.25rem 0}",
      ".ember-review-pane ol{list-style:none;margin:0;padding:0}",
      ".ember-review-pane li{border-top:1px solid rgba(128,128,128,.4);padding:.375rem 0}",
      ".ember-review-pane__byline{font-weight:600}",
      ".ember-review-pane__quote{display:block;margin:.125rem 0;opacity:.85;white-space:pre-wrap}",
      ".ember-review-pane__text{white-space:pre-wrap;margin:.125rem 0}",
      ".ember-review-pane button{margin:.125rem .25rem .125rem 0}"
    ).filter(_.nonEmpty).mkString("\n")
