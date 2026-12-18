package ember.editor.toolbar

import com.anjunar.scalaee.property.Property
import com.anjunar.scalaee.ui.browser.DomNodes
import com.anjunar.scalaee.ui.component.Runtime
import com.anjunar.scalaee.ui.html.{Button, ElementComponent, TextComponent}
import ember.editor.core.*
import org.scalajs.dom

/** A [[DialogForm]] as a native modal `dialog`: a fieldset per section, a text box (with its
  * suggestions), a list or a check box per field, the error of the last Apply, Apply and Cancel. A
  * check box of a mixed selection starts undecided (`indeterminate`) and stays so until it is
  * clicked. Tab stays inside the dialog; Escape and Cancel close it.
  */
final class FormDialog(form: DialogForm, closed: () => Unit) extends ElementComponent:
  val tagName         = "dialog"
  private val error   = Property("")
  private var inputs  = Vector.empty[(FormField, ElementComponent)]
  private var closing = false

  override def compose(): Unit =
    addClass("ember-dialog")
    addClass("ember-form-dialog")
    setAttribute("aria-label", form.title)
    val heading = new ElementComponent:
      val tagName                  = "h2"
      override def compose(): Unit = Runtime.mount(TextComponent(form.title), this)
    Runtime.mount(heading, this)
    val body = new ElementComponent:
      val tagName                  = "form"
      override def compose(): Unit =
        form.sections.foreach { section =>
          val set = new ElementComponent:
            val tagName                  = "fieldset"
            override def compose(): Unit =
              // A form of one group may leave it without a name: the title says it all.
              if section.label.nonEmpty then
                val legend = new ElementComponent:
                  val tagName                  = "legend"
                  override def compose(): Unit = Runtime.mount(TextComponent(section.label), this)
                Runtime.mount(legend, this)
              section.fields.foreach(field => Runtime.mount(row(field), this))
          Runtime.mount(set, this)
        }
        val status = new ElementComponent:
          val tagName                  = "p"
          override def compose(): Unit =
            setAttribute("role", if form.actions.isEmpty then "alert" else "status")
            addClass("ember-dialog-error")
            Runtime.mount(TextComponent.bind(error), this)
        Runtime.mount(status, this)
        val buttons = new ElementComponent:
          val tagName                  = "div"
          override def compose(): Unit =
            addClass("ember-dialog-buttons")
            if form.actions.isEmpty then
              val apply = new Button()
              Runtime.mount(apply, this)
              apply.label(form.apply)
              apply.buttonType("submit")
              apply.setAttribute("data-dialog", "apply")
            form.actions.foreach { action =>
              val button = new Button()
              Runtime.mount(button, this)
              button.label(action.label)
              button.buttonType(if action.default then "submit" else "button")
              button.setAttribute("data-dialog", action.key)
              if !action.default then button.onClickHandler(_ => run(action))
            }
            val cancel = new Button()
            Runtime.mount(cancel, this)
            cancel.label(form.cancel)
            cancel.buttonType("button")
            cancel.setAttribute("data-dialog", "cancel")
            cancel.onClickHandler(_ => finish())
        Runtime.mount(buttons, this)
        onHandler("submit") { event =>
          event.preventDefault()
          form.defaultAction match
            case Some(action) => run(action)
            case None         =>
              form.submit(values).fold(problem => error.set(problem.message), _ => finish())
        }
    Runtime.mount(body, this)
    onHandler("cancel") { event => event.preventDefault(); finish() }
    onHandler("close")(_ => finish())
    onHandler("keydown") { event =>
      val key = event.raw.asInstanceOf[dom.KeyboardEvent]
      if key.key == "Escape" && !form.modal then
        event.preventDefault()
        finish()
      else if form.modal && key.key == "Tab" && !key.altKey && !key.ctrlKey && !key.metaKey then
        val element = DomNodes.raw(host).asInstanceOf[dom.HTMLElement]
        val stops   = element.querySelectorAll(
          "input:not([disabled]), select:not([disabled]), textarea:not([disabled]), " +
            "button:not([disabled])"
        )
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

  /** Shows the dialog, modally unless the form says otherwise, and puts the focus on its first
    * field.
    */
  def show(): Unit =
    val element = DomNodes.raw(host)
    if form.modal then element.asInstanceOf[scala.scalajs.js.Dynamic].showModal()
    else element.asInstanceOf[scala.scalajs.js.Dynamic].show()
    inputs.foreach {
      case (FormField.Check(_, _, ""), input) =>
        ToolbarField
          .element[dom.HTMLInputElement](input)
          .foreach(box => box.asInstanceOf[scala.scalajs.js.Dynamic].indeterminate = true)
      case _ => ()
    }
    alignFields(element.asInstanceOf[dom.HTMLElement])
    inputs.headOption
      .flatMap((_, input) => ToolbarField.element[dom.HTMLElement](input))
      .foreach(_.focus())

  /** Closes the dialog, as Cancel does. */
  def close(): Unit = finish()

  // The fields of every group in one line: each row is a grid of its own, so the widest label,
  // measured once the dialog is shown, is the first column of all of them (`--ember-form-label` in
  // the stylesheet). A check box and a text of several lines have no column for a label.
  private def alignFields(element: dom.HTMLElement): Unit =
    val widest = inputs.iterator
      .collect { case (_: FormField.Text | _: FormField.Choice | _: FormField.Secret, input) =>
        input
      }
      .flatMap(input => ToolbarField.element[dom.HTMLElement](input))
      .flatMap(control =>
        Option(control.parentElement).flatMap(row => Option(row.querySelector("span")))
      )
      .map(_.getBoundingClientRect().width)
      .maxOption
    widest.filter(_ > 0).foreach { width =>
      element.style.setProperty("--ember-form-label", s"${math.ceil(width)}px")
    }

  private def row(field: FormField): ElementComponent =
    new ElementComponent:
      val tagName                  = "label"
      override def compose(): Unit =
        addClass("ember-form-row")
        setAttribute("data-field", field.key)
        val caption = new ElementComponent:
          val tagName                  = "span"
          override def compose(): Unit = Runtime.mount(TextComponent(field.label), this)
        val control = field match
          case FormField.Text(key, label, value, suggestions, columns) =>
            val listId = ToolbarField.nextId("ember-form-list")
            val input  = new ElementComponent:
              val tagName                  = "input"
              override def compose(): Unit =
                setAttribute("type", "text")
                setAttribute("name", key)
                setAttribute("value", value)
                setAttribute("size", columns.toString)
                setAttribute("autocomplete", "off")
                if suggestions.nonEmpty then setAttribute("list", listId)
            if suggestions.nonEmpty then
              val list = new ElementComponent:
                val tagName                  = "datalist"
                override def compose(): Unit =
                  setAttribute("id", listId)
                  suggestions.foreach { suggestion =>
                    val option = new ElementComponent:
                      val tagName                  = "option"
                      override def compose(): Unit = setAttribute("value", suggestion)
                    Runtime.mount(option, this)
                  }
              Runtime.mount(list, this)
            input
          case FormField.Choice(key, label, options, value) =>
            new ElementComponent:
              val tagName                  = "select"
              override def compose(): Unit =
                setAttribute("name", key)
                if value.isEmpty then
                  val blank = new ElementComponent:
                    val tagName                  = "option"
                    override def compose(): Unit =
                      setAttribute("value", "")
                      setAttribute("selected", "")
                  Runtime.mount(blank, this)
                options.foreach { option =>
                  val element = new ElementComponent:
                    val tagName                  = "option"
                    override def compose(): Unit =
                      setAttribute("value", option.value)
                      if option.value == value then setAttribute("selected", "")
                      option.color.foreach(rgb =>
                        setAttribute("style", ToolbarField.swatchStyle(rgb))
                      )
                      Runtime.mount(TextComponent(option.label), this)
                  Runtime.mount(element, this)
                }
          case FormField.Check(key, label, value) =>
            new ElementComponent:
              val tagName                  = "input"
              override def compose(): Unit =
                setAttribute("type", "checkbox")
                setAttribute("name", key)
                if value == "true" then setAttribute("checked", "")
          case FormField.Lines(key, label, value, rows, columns) =>
            new ElementComponent:
              val tagName                  = "textarea"
              override def compose(): Unit =
                setAttribute("name", key)
                setAttribute("rows", rows.toString)
                setAttribute("cols", columns.toString)
                setAttribute("spellcheck", "false")
                Runtime.mount(TextComponent(value), this)
          case FormField.Secret(key, label, columns, _) =>
            new ElementComponent:
              val tagName                  = "input"
              override def compose(): Unit =
                setAttribute("type", "password")
                setAttribute("name", key)
                setAttribute("size", columns.toString)
                setAttribute("autocomplete", "new-password")
        field match
          case _: FormField.Check =>
            Runtime.mount(control, this)
            Runtime.mount(caption, this)
          case _ =>
            Runtime.mount(caption, this)
            Runtime.mount(control, this)
        inputs :+= field -> control

  private def values: Map[String, String] =
    inputs.map { (field, control) =>
      val value = field match
        case _: FormField.Check =>
          ToolbarField
            .element[dom.HTMLInputElement](control)
            .map(box =>
              if box.asInstanceOf[scala.scalajs.js.Dynamic].indeterminate.asInstanceOf[Boolean]
              then ""
              else box.checked.toString
            )
            .getOrElse(field.value)
        case _: FormField.Choice =>
          ToolbarField.element[dom.HTMLSelectElement](control).map(_.value).getOrElse(field.value)
        case _: FormField.Text | _: FormField.Secret =>
          ToolbarField.element[dom.HTMLInputElement](control).map(_.value).getOrElse(field.value)
        case _: FormField.Lines =>
          ToolbarField
            .element[dom.HTMLTextAreaElement](control)
            .map(_.value.replace("\r\n", "\n"))
            .getOrElse(field.value)
      field.key -> value
    }.toMap

  // An action of a dialog that stays open: its answer, or its error, in the message line.
  private def run(action: FormAction): Unit =
    error.set(action.run(values).fold(_.message, identity))

  /** The message the dialog shows: the error of the last Apply, or the answer of the last action.
    */
  def message: String = error.get

  private def finish(): Unit = if !closing then
    closing = true
    form.closed()
    closed()
