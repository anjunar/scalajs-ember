package ember.editor.control

import com.anjunar.scalaee.ui.component.AbstractComponent
import com.anjunar.scalaee.ui.browser.UrlScope
import com.anjunar.scalaee.ui.html.AttributeDsl.{setAttribute as setDslAttribute}
import com.anjunar.scalaee.ui.html.ClassDsl.classes
import com.anjunar.scalaee.ui.dsl.DslLayer.render
import com.anjunar.scalaee.ui.html.EventDsl.{on, onClick}
import com.anjunar.scalaee.ui.html.Div.div
import com.anjunar.scalaee.ui.html.TextComponent.text
import com.anjunar.scalaee.property.{Property, ReadOnlyProperty}
import com.anjunar.scalaee.ui.statement.dynamic
import org.scalajs.dom
import org.scalajs.dom.HTMLTextAreaElement
import com.anjunar.scalaee.ui.browser.Rendering
import com.anjunar.scalaee.ui.html.ElementComponent

/** The ordinary link used to change editor mode with or without JavaScript. */
private[control] final class MarkdownModeLink(
    url: String,
    label: ReadOnlyProperty[String],
    readonly: Boolean,
    onActivate: () => Unit
) extends ElementComponent {
  def this(url: String, label: String, readonly: Boolean, onActivate: () => Unit) =
    this(url, Property(label), readonly, onActivate)

  override val tagName: String = "a"

  override def compose(): Unit =
    render(this) {
      val safeUrl = MarkdownSecurity.safeLinkUrl(url)
      classes = Seq("scalajs-ui-editor__mode-toggle", "scalajs-ui-editor__edit-link") ++
        Option.when(readonly)("scalajs-ui-editor__readonly-link")
      setDslAttribute("href", safeUrl)
      text(label) {}
      if (Rendering.isBrowser(using this) && isInternalDestination(safeUrl))
        onClick { event =>
          event.preventDefault()
          onActivate()
          UrlScope.current(using this) match {
            case Some(scope) => scope.navigate(safeUrl, replace = false)
            case None        => dom.window.history.pushState(null, "", safeUrl)
          }
        }
    }

  private def isInternalDestination(destination: String): Boolean =
    (destination.startsWith("/") && !destination.startsWith("//")) ||
      destination.startsWith("?") ||
      destination.startsWith("#")
}
