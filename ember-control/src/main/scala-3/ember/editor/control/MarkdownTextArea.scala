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

/** The editable SSR/no-JavaScript presentation owned by [[Editor]]. */
private final class MarkdownTextArea(
    name: String,
    valueProperty: Property[String],
    placeholderProperty: Property[String],
    onMarkdownChanged: String => Unit,
    onFocusChanged: Boolean => Unit
) extends ElementComponent {
  override val tagName: String = "textarea"

  override def compose(): Unit =
    render(this) {
      classes = Seq("scalajs-ui-editor__markdown-textarea")
      setDslAttribute("name", name)
      setDslAttribute("aria-label", name)
      setDslAttribute("aria-multiline", "true")
      setDslAttribute("spellcheck", "true")
      Option(placeholderProperty.get).filter(_.nonEmpty).foreach(setDslAttribute("placeholder", _))

      text(valueProperty) {}

      on("input") { event =>
        event.raw match {
          case domEvent: dom.Event =>
            domEvent.target match {
              case textarea: HTMLTextAreaElement => onMarkdownChanged(textarea.value)
              case _                             => ()
            }
          case _ => ()
        }
      }
      on("focus") { _ => onFocusChanged(true) }
      on("blur") { _ => onFocusChanged(false) }

      if (Rendering.isBrowser(using this))
        // The text child already initializes the value. An eager property write would erase
        // edits made to the server-rendered textarea before hydration.
        own(valueProperty.onChange((_, value) => setProperty("value", value)))
    }
}
