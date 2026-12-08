package ember.editor.demo

import ember.editor.core.EditorError
import com.anjunar.scalaee.ui.component.Runtime
import com.anjunar.scalaee.ui.html.{Button, TextComponent}
import com.anjunar.scalaee.ui.browser.DomNodes
import com.anjunar.scalaee.property.Property
import org.scalajs.dom
import com.anjunar.scalaee.ui.browser.Rendering
import com.anjunar.scalaee.ui.html.ElementComponent

/** Ordinary UI content mounted directly by Viewport.WindowConf.
  *
  * A field whose caption has `choices` becomes a `select` with those `(value, label)` options;
  * every other field is a text input.
  */
final class DemoDialogForm(
    title: String,
    fields: Vector[(String, String)],
    submit: Vector[String] => Either[EditorError, Unit],
    extra: Option[(String, Vector[String] => Either[EditorError, Unit])],
    close: () => Unit,
    description: String = "",
    choices: Map[String, Vector[(String, String)]] = Map.empty
) extends ElementComponent {
  val tagName                                = "form"
  private val error                          = Property("")
  private var inputs                         = Vector.empty[ElementComponent]
  private var cancelButton: Button           = null
  override def compose(): Unit = {
    addClass("demo-dialog")
    setAttribute("role", "dialog")
    setAttribute("aria-label", title)
    if (description.nonEmpty) Runtime.mount(TextComponent(description), this)
    inputs = fields.map { (caption, initial) =>
      var input: ElementComponent  = null
      val label                    = new ElementComponent {
        val tagName                                = "label"
        override def compose(): Unit = {
          Runtime.mount(TextComponent(caption), this)
          input = choices.get(caption) match {
            case Some(options) => choice(options, initial)
            case None          =>
              new ElementComponent {
                val tagName                                = "input"
                override def compose(): Unit = {
                  setAttribute("type", "text")
                  setAttribute("value", initial)
                }
              }
          }
          Runtime.mount(input, this)
        }
      }
      Runtime.mount(label, this)
      input
    }
    val status = new ElementComponent {
      val tagName                                = "p"
      override def compose(): Unit = {
        setAttribute("role", "alert")
        Runtime.mount(TextComponent.bind(error), this)
      }
    }
    Runtime.mount(status, this)
    def button(label: String, kind: String)(action: => Unit): Unit = {
      val control = new Button()
      Runtime.mount(control, this)
      control.label(label)
      control.buttonType(kind)
      if (label == "Abbrechen") cancelButton = control
      if (kind == "button") control.onClickHandler(_ => action)
    }
    button("Übernehmen", "submit")(())
    extra.foreach((label, action) => button(label, "button")(complete(action(values))))
    button("Abbrechen", "button")(close())
    onHandler("submit") { event => event.preventDefault(); complete(submit(values)) }
    onHandler("keydown") { event =>
      if (event.raw.asInstanceOf[dom.KeyboardEvent].key == "Escape") {
        event.preventDefault()
        event.stopPropagation()
        close()
      }
    }
  }
  private def choice(options: Vector[(String, String)], initial: String): ElementComponent =
    new ElementComponent {
      val tagName                                = "select"
      override def compose(): Unit =
        options.foreach { (value, text) =>
          val option = new ElementComponent {
            val tagName                                = "option"
            override def compose(): Unit = {
              setAttribute("value", value)
              if (value == initial) setAttribute("selected", "")
              Runtime.mount(TextComponent(text), this)
            }
          }
          Runtime.mount(option, this)
        }
    }
  override def afterCompose(): Unit = if (Rendering.isBrowser(using this))
    inputs.headOption
      .orElse(Option(cancelButton))
      .foreach(input => DomNodes.raw(input.host).asInstanceOf[dom.HTMLElement].focus())
  private def values =
    inputs.map(input =>
      DomNodes.raw(input.host) match {
        case select: dom.HTMLSelectElement => select.value
        case other                         => other.asInstanceOf[dom.HTMLInputElement].value
      }
    )
  private def complete(result: Either[EditorError, Unit]): Unit =
    result.fold(e => error.set(e.message), _ => close())
}
