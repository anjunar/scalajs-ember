package ember.editor.toolbar

import ember.editor.core.*
import ember.editor.browser.*
import org.scalajs.dom
import scala.scalajs.js
import com.anjunar.scalaee.ui.component.Runtime
import com.anjunar.scalaee.ui.browser.DomNodes
import com.anjunar.scalaee.ui.html.{Button, TextComponent}
import com.anjunar.scalaee.property.Property
import com.anjunar.scalaee.ui.html.ElementComponent

/** Native modal semantics, rendered through the same UI runtime as every other view. */
private[toolbar] final class EditorDialog(
    title: String,
    fields: Vector[(String, String)],
    submit: Vector[String] => Either[EditorError, Unit],
    extra: Option[(String, Vector[String] => Either[EditorError, Unit])],
    closed: () => Unit
) extends ElementComponent:
  val tagName         = "dialog"
  private val error   = Property("")
  private var inputs  = Vector.empty[ElementComponent]
  private var closing = false

  override def compose(): Unit =
    addClass("ember-dialog")
    setAttribute("aria-label", title)
    val heading = new ElementComponent:
      val tagName                                = "h2"
      override def compose(): Unit =
        Runtime.mount(TextComponent(title), this)
    Runtime.mount(heading, this)
    val form = new ElementComponent:
      val tagName                                = "form"
      override def compose(): Unit =
        inputs = fields.map { (label, initial) =>
          var input: ElementComponent  = null
          val field                    = new ElementComponent:
            val tagName                                = "label"
            override def compose(): Unit =
              Runtime.mount(TextComponent(label), this)
              input = new ElementComponent:
                val tagName                                = "input"
                override def compose(): Unit =
                  setAttribute("type", "text")
                  setAttribute("value", initial)
              Runtime.mount(input, this)
          Runtime.mount(field, this)
          input
        }
        val status = new ElementComponent:
          val tagName                                = "p"
          override def compose(): Unit =
            setAttribute("role", "alert")
            Runtime.mount(TextComponent.bind(error), this)
        Runtime.mount(status, this)
        def button(label: String, kind: String)(click: => Unit): Unit =
          val b = new Button()
          Runtime.mount(b, this)
          b.label(label)
          b.buttonType(kind)
          if kind == "button" then b.onClickHandler(_ => click)
        button("Übernehmen", "submit")(())
        extra.foreach { (label, callback) =>
          button(label, "button")(applyResult(callback(values)))
        }
        button("Abbrechen", "button")(finish())
        onHandler("submit") { event =>
          event.preventDefault()
          applyResult(submit(values))
        }
    Runtime.mount(form, this)
    onHandler("cancel") { event => event.preventDefault(); finish() }
    onHandler("close") { _ => finish() }
    onHandler("keydown") { event =>
      val key = event.raw.asInstanceOf[dom.KeyboardEvent]
      if key.key == "Tab" && !key.altKey && !key.ctrlKey && !key.metaKey then
        val element = DomNodes.raw(host).asInstanceOf[dom.HTMLElement]
        val stops   = element.querySelectorAll("input:not([disabled]), button:not([disabled])")
        if stops.length > 0 then
          val first  = stops(0).asInstanceOf[dom.HTMLElement]
          val last   = stops(stops.length - 1).asInstanceOf[dom.HTMLElement]
          val active = element.ownerDocument.activeElement
          if key.shiftKey && active == first then
            event.preventDefault()
            last.focus()
          else if !key.shiftKey && active == last then
            event.preventDefault()
            first.focus()
    }

  private def values: Vector[String] =
    inputs.map(input => DomNodes.raw(input.host).asInstanceOf[dom.HTMLInputElement].value)
  private def applyResult(result: Either[EditorError, Unit]): Unit =
    result.fold(problem => error.set(problem.message), _ => finish())
  private def finish(): Unit = if !closing then
    closing = true
    closed()
