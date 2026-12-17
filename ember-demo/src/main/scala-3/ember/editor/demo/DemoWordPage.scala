package ember.editor.demo

import com.anjunar.scalaee.ui.browser.{DomNodes, Rendering}
import com.anjunar.scalaee.ui.component.Runtime
import com.anjunar.scalaee.ui.dsl.DslLayer
import com.anjunar.scalaee.ui.html.ClassDsl.classes
import com.anjunar.scalaee.ui.html.Div.div
import com.anjunar.scalaee.ui.html.TextComponent.text
import com.anjunar.scalaee.ui.html.{ElementComponent, TextComponent}
import ember.editor.actions.{ActionText, DocumentViewOption}
import ember.editor.demo.word.WordSample
import ember.editor.browserreview.BrowserReview
import ember.editor.documentcontrol.{DocumentEditor, DocumentEditorOptions}
import ember.editor.page.{PageOptions, PageViews}
import ember.editor.pageactions.{HeaderFooterActions, MailingsActions, PageActions, ReferenceActions}
import ember.editor.reviewactions.{CompareAddition, DocumentVersions, ProtectAddition}
import ember.editor.autocorrect.AutoCorrectAddition
import ember.editor.templates.TemplateAddition
import org.scalajs.dom

/** What the Word page keeps while another page is shown: the document and the view. */
final class DemoWordState:
  var json: Option[String] = None
  var pages: Boolean       = true

/** The Word editor of WL2 to WL5 (D-WL123): `DocumentEditor` with pages over the demos' sample
  * document, its toolbar in German, the browser's own spell check. It is mounted in the browser
  * only, after hydration; the server renders the page without it. Leaving the page keeps its
  * document and view in [[DemoWordState]], not its history.
  */
final class DemoWordPage(state: DemoWordState) extends ElementComponent:
  val tagName                        = "main"
  private var editor: DocumentEditor = null

  /** The editor once mounted, for the demo's tests. */
  def mounted: Option[DocumentEditor] = Option(editor)

  override def compose(): Unit =
    addClass("demo-page")
    addClass("demo-page--word")
    var host: ElementComponent = null
    DslLayer.render(this) {
      div {
        classes = Seq("demo-intro")
        div { classes = Seq("eyebrow"); text("DER WORD-EDITOR") {} }
        val title = new ElementComponent:
          val tagName                  = "h1"
          override def compose(): Unit =
            Runtime.mount(new TextComponent("Ein Dokument mit Seiten."), this): Unit
        DslLayer.child(title) {}
        div {
          classes = Seq("demo-description")
          text(
            "Formatvorlagen, Nummerierung, Tabellen, Suchen und Ersetzen (Strg+F, Strg+H), die " +
              "Rechtschreibung des Browsers und Seiten im Format A4. Die Statusleiste schaltet in " +
              "die Fließansicht und zurück."
          ) {}
        }
      }
      div {
        classes = Seq("word-card")
        host = div { classes = Seq("word-host") }
      }
    }
    if Rendering.isBrowser(using this) then
      val element = DomNodes.raw(host.host).asInstanceOf[dom.Element]
      Rendering.afterHydration(mount(element))(using this)

  private def mount(element: dom.Element): Unit =
    if !isDisposed then
      DocumentEditor.mount(
        element,
        state.json.orElse(WordSample.json.toOption),
        DemoWordPage.options
      ) match
        case Right(created) =>
          editor = created
          if !state.pages then created.showPages(false): Unit
          // A caret at the start, so that the toolbar and the ruler show; the window stays where it is.
          val (x, y) = (dom.window.scrollX, dom.window.scrollY)
          created.focus()
          dom.window.scrollTo(x.toInt, y.toInt)
          element.setAttribute("data-word", "ready")
        case Left(error) =>
          element.textContent = s"Der Word-Editor startet nicht: $error"
          element.setAttribute("data-word", "failed")

  override protected def onDispose(): Unit =
    if editor != null then
      state.json = Some(editor.json)
      state.pages = editor.showsPages
      editor.dispose()
      editor = null

object DemoWordPage:

  /** German actions, the page view first, the page module's actions, the review's (WL8), Compare
    * with the document as opened, Restrict Editing and the AutoCorrect options (WL10); spelling is
    * the browser's.
    */
  val options: DocumentEditorOptions = DocumentEditorOptions(
    text = ActionText.German,
    view = DocumentViewOption.Page,
    name = "Word-Dokument",
    // The desk around the sheets is the demo's, light or dark; the sheets stay paper.
    pages = Some(PageViews.pages(PageOptions(desk = "var(--desk)"))),
    profile = WordSample.editorProfile,
    additions = Vector(
      PageActions,
      HeaderFooterActions,
      ReferenceActions,
      MailingsActions,
      new BrowserReview(),
      new CompareAddition(DocumentVersions.asOpened()),
      new ProtectAddition(),
      new AutoCorrectAddition(WordSample.autoCorrect),
      new TemplateAddition()
    )
  )
