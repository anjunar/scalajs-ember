package ember.editor.toolbar

import com.anjunar.scalaee.ui.browser.DomNodes
import com.anjunar.scalaee.ui.component.Runtime
import com.anjunar.scalaee.ui.html.{ElementComponent, TextComponent}
import ember.editor.core.*
import org.scalajs.dom

/** A field of the toolbar beside its buttons: a box to type a value in, or a list to pick from.
  * Each is a Tab stop of its own, and the arrow keys stay inside it, as in Word's ribbon.
  */
private[toolbar] sealed trait ToolbarField:
  def component: ElementComponent
  def refresh(): Unit

private[toolbar] object ToolbarField:

  private var counter = 0

  def nextId(prefix: String): String =
    counter += 1
    s"$prefix-$counter"

  def element[A <: dom.Element](component: ElementComponent): Option[A] =
    DomNodes.option(component.host).map(_.asInstanceOf[A])

  def setDisabled(component: ElementComponent, disabled: Boolean): Unit =
    if disabled then component.setAttribute("disabled", "")
    else component.removeAttribute("disabled")

  /** `font-family`, `font-size`, `color`, weight and slant of a gallery entry, its size capped so
    * that a heading fits the list.
    */
  def previewStyle(preview: Preview): String =
    Vector(
      preview.family.map(family => s"font-family: \"${family.replace("\"", "")}\""),
      preview.size.map(size => s"font-size: ${math.min(size, 24.0).round}px"),
      preview.color.map(rgb => f"color: #$rgb%06x"),
      Option.when(preview.bold)("font-weight: bold"),
      Option.when(preview.italic)("font-style: italic")
    ).flatten.mkString("; ")

  /** `#rrggbb` as `0xRRGGBB`; `None` for anything else. */
  def hex(text: String): Option[Int] =
    val digits = text.stripPrefix("#")
    Option.when(digits.length == 6 && digits.forall(Character.digit(_, 16) >= 0))(
      Integer.parseInt(digits, 16)
    )

  /** A swatch: the colour as the background, the text black or white, whichever reads. */
  def swatchStyle(rgb: Int): String =
    val luma = 0.299 * ((rgb >> 16) & 0xff) + 0.587 * ((rgb >> 8) & 0xff) + 0.114 * (rgb & 0xff)
    f"background-color: #$rgb%06x; color: ${if luma > 140 then "#000000" else "#ffffff"}"

/** A value the user types or picks from suggestions: a font, a size. Enter or leaving the box sets
  * it; a text that does not parse is refused with `announce` and the box shows the value again;
  * Escape shows it again. Enter gives the focus back to the editor (`done`).
  */
private[toolbar] final class ValueBox[A](
    value: ToolbarValue[A],
    announce: String => Unit,
    done: () => Unit
) extends ToolbarField:

  private val listId = ToolbarField.nextId("ember-toolbar-list")

  val component: ElementComponent = new ElementComponent:
    val tagName                  = "span"
    override def compose(): Unit =
      addClass("ember-toolbar-field")
      addClass(s"ember-toolbar-field--${value.kind.toString.toLowerCase}")
      Runtime.mount(input, this)
      Runtime.mount(list, this)

  private val input: ElementComponent = new ElementComponent:
    val tagName                  = "input"
    override def compose(): Unit =
      setAttribute("type", "text")
      setAttribute("list", listId)
      setAttribute("aria-label", value.label)
      setAttribute("title", value.label)
      setAttribute("data-command", value.id)
      setAttribute("autocomplete", "off")
      setAttribute("size", if value.kind == ValueKind.FontSize then "4" else "14")
      onHandler("keydown") { event =>
        val key = event.raw.asInstanceOf[dom.KeyboardEvent]
        key.key match
          case "Enter" =>
            event.preventDefault()
            if commit() then done()
          case "Escape" =>
            event.preventDefault()
            refresh()
            done()
          case _ => ()
      }
      onHandler("change")(_ => commit(): Unit)

  private val list: ElementComponent = new ElementComponent:
    val tagName                  = "datalist"
    override def compose(): Unit =
      setAttribute("id", listId)
      value.suggestions().foreach { suggestion =>
        val option = new ElementComponent:
          val tagName                  = "option"
          override def compose(): Unit = setAttribute("value", value.show(suggestion))
        Runtime.mount(option, this)
      }

  private def shown: String = value.state().current.map(value.show).getOrElse("")

  private def typed: Option[dom.HTMLInputElement] =
    ToolbarField.element[dom.HTMLInputElement](input)

  /** Sets what was typed; whether it was set or there was nothing to set. */
  private def commit(): Boolean =
    typed match
      case None          => false
      case Some(element) =>
        val text = element.value
        if text == shown then true
        else
          val result = value.parse(text) match
            case Some(parsed) => value.set(parsed).map(_ => true)
            case None         => Left(ToolbarFailure(s"${value.label}: $text"))
          result.fold(error => announce(error.message), _ => announce(""))
          refresh()
          result.isRight

  def refresh(): Unit =
    val state = value.state()
    ToolbarField.setDisabled(input, !state.enabled)
    typed.foreach(element => element.value = state.current.map(value.show).getOrElse(""))

/** One of a list: a choice without icons (line spacing), a gallery (the styles), a colour. The list
  * shows nothing where the selection holds several values. Picking an entry runs it and gives the
  * focus back to the editor.
  */
private[toolbar] final class ListBox(
    id: String,
    label: String,
    kind: String,
    entries: () => Vector[ListBox.Entry],
    current: () => (Boolean, Option[Int]),
    choose: Int => Either[EditorError, Unit],
    announce: String => Unit,
    done: () => Unit
) extends ToolbarField:

  private var mounted = Vector.empty[ListBox.Entry]
  private var options = Vector.empty[ElementComponent]

  val component: ElementComponent = new ElementComponent:
    val tagName                  = "select"
    override def compose(): Unit =
      addClass("ember-toolbar-field")
      addClass(s"ember-toolbar-field--$kind")
      setAttribute("aria-label", label)
      setAttribute("title", label)
      setAttribute("data-command", id)
      onHandler("change") { _ =>
        ToolbarField.element[dom.HTMLSelectElement](component).foreach { select =>
          val index = select.selectedIndex
          if index >= 0 && index < mounted.size then
            choose(index).fold(error => announce(error.message), _ => announce(""))
            refresh()
            done()
        }
      }
      sync()

  private def sync(): Unit =
    val next = entries()
    if next != mounted then
      options.foreach(Runtime.unmount)
      options = next.zipWithIndex.map { (entry, index) =>
        val option = new ElementComponent:
          val tagName                  = "option"
          override def compose(): Unit =
            setAttribute("value", index.toString)
            entry.style.foreach(setAttribute("style", _))
            Runtime.mount(TextComponent(entry.label), this)
        Runtime.mount(option, component)
      }
      mounted = next

  def refresh(): Unit =
    sync()
    val (enabled, selected) = current()
    ToolbarField.setDisabled(component, !enabled)
    ToolbarField
      .element[dom.HTMLSelectElement](component)
      .foreach(select => select.selectedIndex = selected.getOrElse(-1))

private[toolbar] object ListBox:

  /** An entry: its text and its inline style. */
  final case class Entry(label: String, style: Option[String] = None)
