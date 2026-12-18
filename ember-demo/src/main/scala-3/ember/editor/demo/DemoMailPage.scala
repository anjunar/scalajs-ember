package ember.editor.demo

import com.anjunar.scalaee.property.Property
import com.anjunar.scalaee.ui.browser.{DomNodes, Rendering}
import com.anjunar.scalaee.ui.component.Runtime
import com.anjunar.scalaee.ui.dsl.DslLayer
import com.anjunar.scalaee.ui.html.ClassDsl.classes
import com.anjunar.scalaee.ui.html.Div.div
import com.anjunar.scalaee.ui.html.TextComponent.text
import com.anjunar.scalaee.ui.html.{ElementComponent, TextComponent}
import ember.editor.actions.{ActionText, DocumentRibbon, DocumentViewOption, RibbonOptions}
import ember.editor.demo.mail.MailSample
import ember.editor.documentcontrol.{DocumentEditor, DocumentEditorOptions}
import ember.editor.icons.EmberIcons
import ember.editor.ribbon.{EditorRibbon, RibbonTheme}
import org.scalajs.dom

/** What the mail page keeps while another page is shown: the message. */
final class DemoMailState:
  var json: Option[String] = None

/** The mail composer (RB4, docs/RIBBON-PLAN.md 6.4): `DocumentEditor` without pages, the Word
  * profile's formatting, under the mail ribbon of one tab, which is one line with no tab strip. It
  * is mounted in the browser only, after hydration; the server renders the page without it.
  */
final class DemoMailPage(state: DemoMailState, dark: Property[Boolean]) extends ElementComponent:
  val tagName                        = "main"
  private var editor: DocumentEditor = null

  /** The editor once mounted, for the demo's tests. */
  def mounted: Option[DocumentEditor] = Option(editor)

  override def compose(): Unit =
    addClass("demo-page")
    addClass("demo-page--mail")
    var host: ElementComponent = null
    DslLayer.render(this) {
      div {
        classes = Seq("demo-intro")
        div { classes = Seq("eyebrow"); text("DER MAIL-EDITOR") {} }
        val title = new ElementComponent:
          val tagName                  = "h1"
          override def compose(): Unit =
            Runtime.mount(new TextComponent("Eine Nachricht in einer Zeile."), this): Unit
        DslLayer.child(title) {}
        div {
          classes = Seq("demo-description")
          text(
            "Derselbe Editor ohne Seiten, mit dem Menüband einer Registerkarte: eine Zeile, die so " +
              "hoch ist wie eine Symbolleiste. Was nicht hineinpasst, öffnet der Pfeil einer Gruppe " +
              "oder „…“. Steht der Cursor in der Tabelle, erscheint am Ende der Zeile ihr Chip."
          ) {}
        }
      }
      div {
        classes = Seq("mail-card")
        div {
          classes = Seq("mail-fields")
          div {
            classes = Seq("mail-field")
            div { classes = Seq("mail-label"); text("An") {} }
            div { classes = Seq("mail-value"); text(MailSample.to) {} }
          }
          div {
            classes = Seq("mail-field")
            div { classes = Seq("mail-label"); text("Betreff") {} }
            div { classes = Seq("mail-value"); text(MailSample.subject) {} }
          }
        }
        host = div { classes = Seq("mail-host") }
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

  private def mount(element: dom.Element): Unit =
    if !isDisposed then
      DocumentEditor.mount(
        element,
        state.json.orElse(MailSample.json.toOption),
        DemoMailPage.options
      ) match
        case Right(created) =>
          editor = created
          theme()
          // A caret at the start, so that the line shows the style and the size; the window stays.
          val (x, y) = (dom.window.scrollX, dom.window.scrollY)
          created.focus()
          dom.window.scrollTo(x.toInt, y.toInt)
          element.setAttribute("data-mail", "ready")
        case Left(error) =>
          element.textContent = s"Der Mail-Editor startet nicht: $error"
          element.setAttribute("data-mail", "failed")

  override protected def onDispose(): Unit =
    if editor != null then
      state.json = Some(editor.json)
      editor.dispose()
      editor = null

object DemoMailPage:

  /** German actions under the mail ribbon (6.4), the text alone without pages. */
  val options: DocumentEditorOptions = DocumentEditorOptions(
    text = ActionText.German,
    view = DocumentViewOption.FlowOnly,
    name = "Nachricht",
    profile = MailSample.profile,
    additions = Vector(
      EditorRibbon.addition(RibbonOptions().withBase(DocumentRibbon.mail).withIcons(EmberIcons))
    )
  )
