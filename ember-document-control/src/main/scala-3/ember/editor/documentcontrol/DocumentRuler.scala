package ember.editor.documentcontrol

import ember.editor.actions.*
import ember.editor.core.Length
import org.scalajs.dom

/** The ruler of the browser's `DocumentEditor` (docs/WORD-LEVEL-PLAN.md, 5.12): above the pages, as
  * wide as the page of the caret's paragraph and lined up with it, its margins shaded, a mark every
  * step, the paragraph's indents as Word's markers and its tab stops. The pointer drags a marker or
  * a tab stop and drops it on Word's grid (Alt drops it anywhere); a click on the body adds a tab
  * stop; a tab stop dragged off the ruler is taken away. Each drop is one step of the history.
  *
  * `show` is called by the editor whenever the paragraph, the page or its place may have changed:
  * with the page's start edge in client pixels and the zoom, or none to hide the ruler.
  */
private[documentcontrol] final class DocumentRuler(
    host: dom.Element,
    ruler: ParagraphRuler,
    text: ActionText,
    refocus: () => Unit
):

  private val document = host.ownerDocument

  host.classList.add("ember-document-editor__ruler")
  host.setAttribute("role", "group")
  host.setAttribute("aria-label", text("ruler"))

  private val page = document.createElement("div").asInstanceOf[dom.html.Element]
  page.classList.add("ember-ruler__page")
  host.appendChild(page)

  private var origin = 0.0
  private var scale  = 1.0
  private var shown  = Option.empty[RulerState]
  private var drag   = Option.empty[Dragging]
  private var placed = Option.empty[(Double, Double)]
  // Where and how large the ruler was drawn last: a style read back may round differently.
  private var drawn = (Double.NaN, Double.NaN)

  // What the pointer holds: a marker, a tab stop, or the body (for a new stop).
  private enum Held:
    case Marker(marker: RulerMarker)
    case Tab(tab: RulerTab)
    case Body

  private final case class Dragging(held: Held, element: Option[dom.html.Element], startX: Double)

  private def px(length: Length): Double = length.toEmu.toDouble / Length.PerPixel * scale

  private def length(pixels: Double): Length =
    Length.emu(math.round(pixels / scale * Length.PerPixel).toInt)

  private def add(tag: String, classes: String*): dom.html.Element =
    val made = document.createElement(tag).asInstanceOf[dom.html.Element]
    classes.foreach(made.classList.add)
    page.appendChild(made)
    made

  private def place(element: dom.html.Element, left: Double): Unit =
    element.style.left = s"${left}px"

  /** Shows the ruler for the page whose start edge is at `pageLeft` (client pixels), at `zoom`; or
    * hides it.
    */
  def show(at: Option[(Double, Double)]): Unit =
    placed = at
    val state = at.flatMap(_ => ruler.state)
    (at, state) match
      case (Some((pageLeft, zoom)), Some(now)) if drag.isEmpty =>
        host.removeAttribute("hidden")
        scale = zoom
        origin = pageLeft - host.getBoundingClientRect().left
        if !shown.contains(now) || drawn != (origin, scale) then draw(now)
        shown = Some(now)
      case (None, _) | (_, None) =>
        host.setAttribute("hidden", "")
        shown = None
      case _ => ()

  private def draw(now: RulerState): Unit =
    drawn = (origin, scale)
    while page.firstChild != null do page.removeChild(page.firstChild)
    page.style.left = s"${origin}px"
    page.style.width = s"${px(now.page.width)}px"
    val start = add("div", "ember-ruler__margin")
    start.style.width = s"${px(now.page.bodyStart)}px"
    val end = add("div", "ember-ruler__margin")
    place(end, px(now.page.bodyEnd))
    end.style.width = s"${px(now.page.width - now.page.bodyEnd)}px"
    // A mark every step from the start margin both ways, a number every whole unit.
    val step  = ruler.step.toEmu
    val whole = if ruler.step.toEmu == Length.PerInch / 8 then 8 else 4
    val from  = -(now.page.bodyStart.toEmu / step)
    val to    = (now.page.width.toEmu - now.page.bodyStart.toEmu) / step
    (from to to).foreach { index =>
      val x = px(now.page.bodyStart) + px(Length.emu(index * step))
      if index % whole == 0 && index != 0 then
        val number = add("span", "ember-ruler__number")
        number.textContent = math.abs(index / whole).toString
        place(number, x)
      else
        val tick = add("span", "ember-ruler__tick")
        if index % (whole / 2) == 0 then tick.classList.add("ember-ruler__tick--half")
        place(tick, x)
    }
    now.defaultStops.foreach { stop =>
      place(add("span", "ember-ruler__default"), px(now.page.bodyStart + stop))
    }
    now.tabs.foreach { tab =>
      val mark = add("span", "ember-ruler__tab")
      mark.setAttribute("data-align", tab.align.toString)
      mark.setAttribute("aria-label", text("ruler-tab", ruler.show(tab.position)))
      mark.title = text("ruler-tab", ruler.show(tab.position))
      place(mark, px(now.at(tab)))
      grab(mark, Held.Tab(tab))
    }
    Vector(
      RulerMarker.FirstLine -> "first-line",
      RulerMarker.Hanging   -> "hanging",
      RulerMarker.Start     -> "start",
      RulerMarker.End       -> "end"
    ).foreach { (marker, key) =>
      val mark = add("span", "ember-ruler__marker")
      mark.setAttribute("data-marker", key)
      mark.setAttribute("role", "slider")
      mark.setAttribute("aria-label", text(s"ruler-$key"))
      val value = marker match
        case RulerMarker.FirstLine => now.firstLine
        case RulerMarker.Hanging   => now.indentStart
        case RulerMarker.Start     => now.indentStart
        case RulerMarker.End       => now.indentEnd
      mark.setAttribute("aria-valuetext", ruler.show(value))
      mark.title = text(s"ruler-$key")
      place(mark, px(now.at(marker)))
      grab(mark, Held.Marker(marker))
    }

  private def grab(element: dom.html.Element, held: Held): Unit =
    element.addEventListener(
      "pointerdown",
      (event: dom.PointerEvent) =>
        if event.button == 0 then
          event.preventDefault()
          event.stopPropagation()
          drag = Some(Dragging(held, Some(element), event.clientX))
          page.setPointerCapture(event.pointerId)
    )

  page.addEventListener(
    "pointerdown",
    (event: dom.PointerEvent) =>
      if event.button == 0 && drag.isEmpty then
        event.preventDefault()
        drag = Some(Dragging(Held.Body, None, event.clientX))
        page.setPointerCapture(event.pointerId)
  )

  // Where the pointer is, from the page's start edge, on the grid unless Alt is held.
  private def at(event: dom.PointerEvent): Length =
    val raw = length(event.clientX - page.getBoundingClientRect().left)
    shown.fold(raw)(now =>
      if event.altKey then raw else RulerState.snap(raw, now.page.bodyStart, ruler.step)
    )

  page.addEventListener(
    "pointermove",
    (event: dom.PointerEvent) =>
      drag.foreach { held =>
        held.element.foreach { element =>
          place(element, px(at(event)))
          val off = math.abs(event.clientY - centre) > Off
          element.classList.toggle("ember-ruler__tab--leaving", off && isTab(held))
        }
      }
  )

  private def isTab(held: Dragging): Boolean = held.held match
    case _: Held.Tab => true
    case _           => false

  private def centre: Double =
    val box = page.getBoundingClientRect()
    box.top + box.height / 2

  // How far from the ruler a tab stop must be dropped to be taken away.
  private val Off = 24.0

  page.addEventListener(
    "pointerup",
    (event: dom.PointerEvent) =>
      drag.foreach { held =>
        drag = None
        if page.hasPointerCapture(event.pointerId) then page.releasePointerCapture(event.pointerId)
        val to = at(event)
        // What the drop changes comes back through `show`; where it changes nothing, draw again.
        shown = None
        held.held match
          case Held.Marker(marker) => ruler.drag(marker, to): Unit
          case Held.Tab(tab)       =>
            if math.abs(event.clientY - centre) > Off then ruler.removeTab(tab): Unit
            else ruler.moveTab(tab, to): Unit
          case Held.Body =>
            if math.abs(event.clientX - held.startX) < 4 then ruler.addTab(to): Unit
        if shown.isEmpty then show(placed)
        refocus()
      }
  )

  page.addEventListener(
    "pointercancel",
    (_: dom.PointerEvent) =>
      drag = None
      shown = None
      show(placed)
  )

  /** Takes the ruler away. */
  def dispose(): Unit =
    drag = None
    while page.firstChild != null do page.removeChild(page.firstChild)
