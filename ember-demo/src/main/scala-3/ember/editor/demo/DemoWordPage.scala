package ember.editor.demo

import com.anjunar.scalaee.property.Property
import com.anjunar.scalaee.ui.browser.{DomNodes, Rendering}
import com.anjunar.scalaee.ui.component.Runtime
import com.anjunar.scalaee.ui.dsl.DslLayer
import com.anjunar.scalaee.ui.html.ClassDsl.classes
import com.anjunar.scalaee.ui.html.Div.div
import com.anjunar.scalaee.ui.html.TextComponent.text
import com.anjunar.scalaee.ui.html.{ElementComponent, TextComponent}
import ember.editor.actions.{ActionText, DocumentViewOption, RibbonOptions}
import ember.editor.demo.word.{WordFile, WordSample}
import ember.editor.browserhandles.BrowserHandles
import ember.editor.browserreview.BrowserReview
import ember.editor.documentcontrol.{DocumentEditor, DocumentEditorOptions}
import ember.editor.page.{PageOptions, PageViews}
import ember.editor.pageactions.{HeaderFooterActions, MailingsActions, PageActions, ReferenceActions}
import ember.editor.reviewactions.{CompareAddition, DocumentVersions, ProtectAddition}
import ember.editor.ribbon.{EditorRibbon, RibbonState, RibbonTheme}
import ember.editor.autocorrect.AutoCorrectAddition
import ember.editor.templates.TemplateAddition
import org.scalajs.dom

import scala.concurrent.ExecutionContext

/** What the Word page keeps while another page is shown: the document and the view. */
final class DemoWordState:
  var json: Option[String] = None
  var pages: Boolean       = true

/** The Word editor (D-WL123): `DocumentEditor` with pages over the demos' sample document, under
  * the ribbon, in German, with the browser's own spell check. It is mounted in the browser only,
  * after hydration; the server renders the page without it. Leaving the page keeps its document and
  * view in [[DemoWordState]], not its history.
  */
final class DemoWordPage(state: DemoWordState, dark: Property[Boolean]) extends ElementComponent:
  val tagName                        = "main"
  private var editor: DocumentEditor = null

  private given ExecutionContext = ExecutionContext.parasitic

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
            "Das Menüband zeigt alle Befehle, mit der Maus oder über die Tastatur (Alt+F10). Unter " +
              "Datei öffnet und speichert es Word-Dokumente; die Statusleiste schaltet in die " +
              "Fließansicht und zurück."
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
      own(dark.observe(_ => theme()))

  // The ribbon wears the demo's theme.
  private def theme(): Unit =
    Option(editor)
      .flatMap(EditorRibbon.of)
      .foreach(_.theme = if dark.get then RibbonTheme.Dark else RibbonTheme.Light)

  private val file = WordFile.addition(
    () => DemoWordFiles.choose(open),
    () =>
      WordFile.write(editor.session.document, DemoWordFiles.store).foreach {
        case Right(bytes) => DemoWordFiles.download(bytes, "Ember-Dokument.docx")
        case Left(error)  => editor.announce(error)
      }
  )

  // Another document is another editor: a session keeps the document it began with.
  private def open(bytes: Array[Byte]): Unit =
    val profile = DemoWordPage.options.pages.get.profile(DemoWordPage.options.profile)
    WordFile.read(bytes, profile, DemoWordFiles.store).foreach {
      case Left(error) => editor.announce(error)
      case Right(json) =>
        editor.dispose()
        editor = null
        state.json = Some(json)
        state.pages = true
        mount(hostElement)
    }

  private var hostElement: dom.Element = null

  private def mount(element: dom.Element): Unit =
    if !isDisposed then
      hostElement = element
      DocumentEditor.mount(
        element,
        state.json.orElse(WordSample.json.toOption),
        // The File tab first: the templates then stand before its groups and the options after them.
        DemoWordPage.options.copy(additions = file +: DemoWordPage.options.additions)
      ) match
        case Right(created) =>
          editor = created
          theme()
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

  /** German actions in a ribbon (docs/RIBBON-PLAN.md), the page view first, the page module's
    * actions, the review's (WL8), Compare with the document as opened, Restrict Editing, the
    * AutoCorrect options and the template gallery (WL10); spelling is the browser's. The page adds
    * its File tab, which needs the page.
    */
  val options: DocumentEditorOptions = DocumentEditorOptions(
    text = ActionText.German,
    view = DocumentViewOption.Page,
    name = "Word-Dokument",
    // The desk around the sheets is the demo's, light or dark; the sheets stay paper.
    pages = Some(PageViews.pages(PageOptions(desk = "var(--desk)"))),
    profile = WordFile.profile(DemoWordFiles.media),
    additions = Vector(
      PageActions,
      HeaderFooterActions,
      ReferenceActions,
      MailingsActions,
      new BrowserReview(),
      new CompareAddition(DocumentVersions.asOpened()),
      new ProtectAddition(),
      new AutoCorrectAddition(WordSample.autoCorrect),
      new TemplateAddition(),
      // The handles of pictures and tables, and their context menus (WL11).
      new BrowserHandles(),
      EditorRibbon.addition(
        // The File tab stands first, and one starts writing on the next, as in Word.
        RibbonOptions().withIcons(WordFile.icons).withState(new RibbonState(tab = Some("home")))
      )
    )
  )
