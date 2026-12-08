package ember.editor.control

import ember.editor.core.EditorError
import com.anjunar.scalaee.ui.html.AttributeDsl.{setAttribute as setDslAttribute}
import com.anjunar.scalaee.ui.html.ClassDsl.classes
import com.anjunar.scalaee.ui.dsl.DslLayer.{child, render}
import com.anjunar.scalaee.ui.html.EventDsl.{on, onClick}
import com.anjunar.scalaee.ui.i18n.RuntimeMessage
import com.anjunar.scalaee.ui.html.Button.{button, buttonType}
import com.anjunar.scalaee.ui.html.Label.label
import com.anjunar.scalaee.ui.html.Paragraph.paragraph
import com.anjunar.scalaee.ui.html.TextComponent.text
import com.anjunar.scalaee.ui.browser.DomNodes
import com.anjunar.scalaee.property.Property
import org.scalajs.dom
import com.anjunar.scalaee.ui.browser.Rendering
import com.anjunar.scalaee.ui.html.ElementComponent

/** Ordinary UI content mounted directly by Viewport.WindowConf. */
private[control] final class EditorDialogForm(
    labels: EditorText,
    fields: Vector[(RuntimeMessage, String)],
    submit: Vector[String] => Either[EditorError, Unit],
    extra: Option[(RuntimeMessage, Vector[String] => Either[EditorError, Unit])],
    close: () => Unit
) extends ElementComponent {
  val tagName        = "form"
  private val error  = Property("")
  private var inputs = Vector.empty[ElementComponent]

  override def compose(): Unit =
    render(this) {
      classes = "scalajs-ui-editor-dialog"
      inputs = fields.map { (caption, initial) =>
        var field: ElementComponent = null
        label {
          text(labels.text(caption)) {}
          field = child(new ElementComponent { val tagName = "input" }) {
            setDslAttribute("type", "text")
            setDslAttribute("value", initial)
          }
        }
        field
      }
      paragraph {
        setDslAttribute("role", "alert")
        text(error) {}
      }
      button(labels.text(EditorMessages.apply)) {
        buttonType("submit")
      }
      extra.foreach { (caption, action) =>
        button(labels.text(caption)) {
          buttonType("button")
          onClick { _ => complete(action(values)) }
        }
      }
      button(labels.text(EditorMessages.cancel)) {
        buttonType("button")
        onClick { _ => close() }
      }
      on("submit") { event =>
        event.preventDefault()
        complete(submit(values))
      }
      on("keydown") { event =>
        if (event.raw.asInstanceOf[dom.KeyboardEvent].key == "Escape") {
          event.preventDefault()
          event.stopPropagation()
          close()
        }
      }
    }

  override def afterCompose(): Unit = if (Rendering.isBrowser(using this))
    inputs.headOption.foreach(input =>
      DomNodes.raw(input.host).asInstanceOf[dom.HTMLElement].focus()
    )

  private def values =
    inputs.map(input => DomNodes.raw(input.host).asInstanceOf[dom.HTMLInputElement].value)

  private def complete(result: Either[EditorError, Unit]): Unit =
    result.fold(e => error.set(e.message), _ => close())
}
