package ember.editor.demo

import org.scalajs.dom
import scala.scalajs.js
import com.anjunar.scalaee.ui.component.AbstractComponent
import com.anjunar.scalaee.ui.html.ClassDsl.{classes, classIf}
import com.anjunar.scalaee.ui.dsl.DslLayer
import com.anjunar.scalaee.ui.html.EventDsl.onClick
import com.anjunar.scalaee.ui.html.Anchor.*
import com.anjunar.scalaee.ui.html.Button.button
import com.anjunar.scalaee.ui.statement.when
import com.anjunar.scalaee.ui.html.Div.div
import com.anjunar.scalaee.ui.html.TextComponent.text
import com.anjunar.scalaee.property.Property
import com.anjunar.scalaee.ui.viewport.Viewport.viewport
import com.anjunar.scalaee.property.Subscription
import com.anjunar.scalaee.ui.browser.Rendering
import com.anjunar.scalaee.ui.html.ElementComponent

/** Showcase shell. Example sessions survive navigation; the browser adapters follow the active
  * page.
  */
final class DemoApp extends ElementComponent:
  val tagName         = "div"
  private val editors = DemoExample.all.map(example => example.id -> new DemoSession(example)).toMap
  private val word    = new DemoWordState
  private val mail    = new DemoMailState
  private val active  = Property("article")
  private val dark    = Property(false)
  private var browserActivated = false

  // The pages of the navigation: the Markdown examples, then the Word editor (D-WL123) and the mail
  // composer (RB4).
  private def known(id: String): Boolean =
    editors.contains(id) || id == DemoApp.Word || id == DemoApp.Mail

  override def compose(): Unit =
    addClass("demo-app")
    DslLayer.render(this) {
      viewport {
        div {
          classes = Seq("demo-shell")
          div {
            classes = Seq("demo-sidebar")
            div {
              classes = Seq("demo-brand")
              div { classes = Seq("demo-brand__symbol"); text("e") {} }
              div {
                div { classes = Seq("demo-brand__name"); text("ember") {} }
                div { classes = Seq("demo-brand__caption"); text("EDITOR SHOWCASE") {} }
              }
            }
            div { classes = Seq("nav-caption"); text("ENTDECKEN") {} }
            div {
              classes = Seq("demo-navigation")
              DemoExample.all.zipWithIndex.foreach { (example, index) =>
                val entry = anchor() {
                  href = s"#${example.id}"
                  classes = Seq("demo-nav-link")
                  classIf("is-active", active.map(_ == example.id))
                  div { classes = Seq("demo-nav-number"); text(f"${index + 1}%02d") {} }
                  text(example.label) {}
                }
                def mark(): Unit = if active.get == example.id then
                  entry.setAttribute("aria-current", "page")
                else entry.removeAttribute("aria-current")
                mark()
                entry.own(active.observe(_ => mark()))
              }
              Vector(DemoApp.Word -> "Word-Dokument", DemoApp.Mail -> "E-Mail").zipWithIndex
                .foreach { case ((id, label), index) =>
                  val entry = anchor() {
                    href = s"#$id"
                    classes = Seq("demo-nav-link")
                    classIf("is-active", active.map(_ == id))
                    div {
                      classes = Seq("demo-nav-number")
                      text(f"${DemoExample.all.length + index + 1}%02d") {}
                    }
                    text(label) {}
                  }
                  def mark(): Unit = if active.get == id then
                    entry.setAttribute("aria-current", "page")
                  else entry.removeAttribute("aria-current")
                  mark()
                  entry.own(active.observe(_ => mark()))
                }
            }
            div {
              classes = Seq("demo-sidebar-note")
              div { classes = Seq("nav-caption"); text("DEIN DOKUMENT. DEIN TEMPO.") {} }
              text(
                "Alle Beispiele sind editierbar. Wechsle zwischen ihnen, ohne deine Änderungen zu verlieren."
              ) {}
              div {
                classes = Seq("demo-session-note"); text("Nur in dieser Sitzung · kein Upload") {}
              }
            }
          }
          div {
            classes = Seq("demo-main")
            div {
              classes = Seq("demo-topbar")
              div { text("Spielraum für Inhalte") {}; classes = Seq("demo-breadcrumb") }
              button("Hell / Dunkel") {
                classes = Seq("subtle-button")
                onClick(_ => dark.set(!dark.get))
              }
            }
            DemoExample.all.foreach { example =>
              when(active.map(_ == example.id)) {
                DslLayer.child(new DemoPage(editors(example.id))) {}
              }
            }
            when(active.map(_ == DemoApp.Word)) {
              DslLayer.child(new DemoWordPage(word, dark)) {}
            }
            when(active.map(_ == DemoApp.Mail)) {
              DslLayer.child(new DemoMailPage(mail, dark)) {}
            }
            div {
              classes = Seq("demo-footer")
              text("Mit Scala.js UI gebaut. Angetrieben von Ember.") {}
              anchor() {
                href = "https://github.com/anjunar/scala-ee-ui-ember"; text("Quellcode ↗") {}
              }
            }
          }
        }
      }
    }
    if Rendering.isBrowser(using this) then Rendering.afterHydration(activateBrowser())(using this)

  private def activateBrowser(): Unit =
    if !browserActivated then
      browserActivated = true
      val selected = dom.window.location.hash.stripPrefix("#")
      if known(selected) then active.set(selected)
      dark.set(dom.window.matchMedia("(prefers-color-scheme: dark)").matches)
      def theme(): Unit =
        dom.document.documentElement.setAttribute(
          "data-theme",
          if dark.get then "dark" else "light"
        )
      theme()
      own(dark.observe(_ => theme()))
      val navigate: js.Function1[dom.Event, Unit] = _ =>
        val id = dom.window.location.hash.stripPrefix("#")
        if known(id) then active.set(id)
      dom.window.addEventListener("hashchange", navigate)
      own(
        Subscription.onClose(dom.window.removeEventListener("hashchange", navigate))
      )

  // Runs after the view/controller trees are disposed, before the long-lived sessions are (6.5).
  override protected def onDispose(): Unit =
    editors.values.foreach(_.dispose())

object DemoApp:

  /** The Word editor's page in the navigation and its fragment. */
  val Word = "word"

  /** The mail composer's page in the navigation and its fragment. */
  val Mail = "mail"
