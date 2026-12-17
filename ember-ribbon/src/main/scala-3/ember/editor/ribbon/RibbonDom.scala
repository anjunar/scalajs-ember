package ember.editor.ribbon

import ember.editor.toolbar.{IconSet, Preview}
import org.scalajs.dom

/** Makes the ribbon's elements, with the classes of `ember-ribbon.css`. */
private[ribbon] final class RibbonDom(val document: dom.Document, icons: IconSet):

  /** An element with the block's classes: `element("div", "group")` has `ember-ribbon__group`. */
  def element(tag: String, parts: String*): dom.html.Element =
    val made = document.createElement(tag).asInstanceOf[dom.html.Element]
    if parts.nonEmpty then made.className = parts.map(RibbonDom.part).mkString(" ")
    made

  /** A button that is no Tab stop until the ribbon makes it the one of its strip or panel. */
  def button(parts: String*): dom.html.Button =
    val made = element("button", parts*).asInstanceOf[dom.html.Button]
    made.setAttribute("type", "button")
    made.setAttribute("tabindex", "-1")
    made

  def span(text: String, parts: String*): dom.html.Element =
    val made = element("span", parts*)
    made.textContent = text
    made

  /** A drawing of the icon set, or where the set does not have it the ligature of an icon font. */
  def icon(name: String, size: Double, parts: String*): dom.Element =
    icons.shape(name) match
      case Some(shape) =>
        val svg = document.createElementNS(RibbonDom.Svg, "svg")
        svg.setAttribute("aria-hidden", "true")
        svg.setAttribute("viewBox", s"${shape.minX} ${shape.minY} ${shape.size} ${shape.size}")
        svg.setAttribute("width", RibbonDom.rem(size))
        svg.setAttribute("height", RibbonDom.rem(size))
        if parts.nonEmpty then svg.setAttribute("class", parts.map(RibbonDom.part).mkString(" "))
        val path = document.createElementNS(RibbonDom.Svg, "path")
        path.setAttribute("d", shape.path)
        svg.appendChild(path)
        svg
      case None =>
        val glyph = span(name, ("glyph" +: parts)*)
        glyph.setAttribute("aria-hidden", "true")
        glyph.style.width = RibbonDom.rem(size)
        glyph.style.height = RibbonDom.rem(size)
        glyph.style.fontSize = RibbonDom.rem(size)
        glyph

  def arrow(size: Double = 14): dom.Element = icon("arrow_drop_down", size, "arrow")

  /** The label of a large button: one line or two, with the arrow of a menu at its end. */
  def largeLabel(label: String, menu: Boolean): dom.html.Element =
    val (first, second) = RibbonLabels.lines(label)
    val made            = span(first)
    second.foreach { line =>
      made.appendChild(document.createElement("br"))
      made.appendChild(document.createTextNode(line))
    }
    if menu then made.appendChild(arrow())
    made

  /** A style's preview: its own font, weight, slant and colour, at a size that fits the cell. */
  def sample(preview: Preview): dom.html.Element =
    val made = span("AaBbCc", "sample")
    made.setAttribute("aria-hidden", "true")
    preview.family.foreach(family =>
      made.style.fontFamily = s"\"${family.replace("\"", "")}\", serif"
    )
    made.style.fontSize = RibbonDom.rem(RibbonDom.sampleSize(preview))
    preview.color.foreach(rgb => made.style.color = RibbonDom.hex(rgb))
    if preview.bold then made.style.fontWeight = "700"
    if preview.italic then made.style.setProperty("font-style", "italic")
    made

private[ribbon] object RibbonDom:

  private val Svg = "http://www.w3.org/2000/svg"

  def part(name: String): String = s"ember-ribbon__$name"

  /** Pixels at a root of 16 px as `rem`. */
  def rem(pixels: Double): String = s"${pixels / 16}rem"

  def hex(rgb: Int): String =
    val digits = (rgb & 0xffffff).toHexString
    "#" + "0" * (6 - digits.length) + digits

  /** The size a preview is written at, in pixels: 13.5 for the body's size, up to 17 for the
    * largest heading, so that larger styles read as larger and all of them fit.
    */
  def sampleSize(preview: Preview): Double =
    val body = 11 * 96 / 72.0
    val size = preview.size.getOrElse(body)
    math.max(12, math.min(17, 13.5 + (size - body) * 0.22))

  /** Writes an attribute where it differs: a refresh changes little of what is there. */
  def set(element: dom.Element, name: String, value: String): Unit =
    if element.getAttribute(name) != value then element.setAttribute(name, value)

  def set(element: dom.Element, name: String, value: Option[String]): Unit = value match
    case Some(text) => set(element, name, text)
    case None       => if element.hasAttribute(name) then element.removeAttribute(name)

  def box(element: dom.Element): Box =
    val rect = element.getBoundingClientRect()
    Box(rect.left, rect.top, rect.width, rect.height)
