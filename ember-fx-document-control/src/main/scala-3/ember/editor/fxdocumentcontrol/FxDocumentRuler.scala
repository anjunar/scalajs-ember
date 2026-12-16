package ember.editor.fxdocumentcontrol

import com.anjunar.scalaee.ui.javafx.component.NodeComponent
import ember.editor.actions.*
import ember.editor.core.Length
import ember.editor.format.TabAlign
import javafx.scene.Node
import javafx.scene.input.{MouseButton, MouseEvent}
import javafx.scene.layout.Pane
import javafx.scene.paint.Color
import javafx.scene.shape.*
import javafx.scene.text.{Font, Text}

/** The ruler of `FxDocumentEditor` (docs/WORD-LEVEL-PLAN.md, 5.12), the twin of the browser's:
  * above the pages, as wide as the page of the caret's paragraph and lined up with it, its margins
  * shaded, a mark every step, the paragraph's indents as Word's markers and its tab stops. The
  * pointer drags a marker or a tab stop and drops it on Word's grid (Alt drops it anywhere); a
  * click on the body adds a tab stop; a tab stop dragged off the ruler is taken away. Each drop is
  * one step of the history.
  */
final class FxDocumentRuler private[fxdocumentcontrol] (
    ruler: ParagraphRuler,
    text: ActionText,
    refocus: () => Unit
) extends NodeComponent[Pane]:

  import FxDocumentRuler.*

  private val page   = new Pane()
  private var origin = 0.0
  private var scale  = 1.0
  private var shown  = Option.empty[RulerState]
  private var drawn  = (Double.NaN, Double.NaN)
  private var placed = Option.empty[(Double, Double)]
  private var drag   = Option.empty[Dragging]

  private var markers = Map.empty[RulerMarker, Node]
  private var tabs    = Vector.empty[(RulerTab, Node)]

  /** The page's extent on the ruler. */
  def pageNode: Pane = page

  /** A marker's node, as last drawn. */
  def markerNode(marker: RulerMarker): Option[Node] = markers.get(marker)

  /** The tab stops' nodes, as last drawn. */
  def tabNodes: Vector[(RulerTab, Node)] = tabs

  private enum Held:
    case Marker(marker: RulerMarker)
    case Tab(tab: RulerTab)
    case Body

  private final case class Dragging(held: Held, node: Option[Node], startX: Double)

  private def px(length: Length): Double = length.toEmu.toDouble / Length.PerPixel * scale

  private def length(pixels: Double): Length =
    Length.emu(math.round(pixels / scale * Length.PerPixel).toInt)

  override protected def createNode(): Pane =
    val pane = new Pane(page)
    pane.getStyleClass.add("ember-fx-document-ruler")
    pane.setMinHeight(Height)
    pane.setPrefHeight(Height)
    pane.setMaxHeight(Height)
    val clip = new Rectangle()
    clip.widthProperty.bind(pane.widthProperty)
    clip.heightProperty.bind(pane.heightProperty)
    pane.setClip(clip)
    pane.setAccessibleText(text("ruler"))
    pane.setVisible(false)
    pane.setManaged(false)
    page.setPrefHeight(Height)
    page.addEventHandler(MouseEvent.MOUSE_PRESSED, pressed)
    page.addEventHandler(MouseEvent.MOUSE_DRAGGED, dragged)
    page.addEventHandler(MouseEvent.MOUSE_RELEASED, released)
    pane

  /** Shows the ruler for the page whose start edge is at the scene's `x`, at `zoom`; or hides it.
    */
  def show(at: Option[(Double, Double)]): Unit =
    placed = at
    val state = at.flatMap(_ => ruler.state)
    (at, state) match
      case (Some((sceneX, zoom)), Some(now)) if drag.isEmpty =>
        node.setVisible(true)
        node.setManaged(true)
        scale = zoom
        origin = node.sceneToLocal(sceneX, 0).getX
        if !shown.contains(now) || drawn != (origin, scale) then draw(now)
        shown = Some(now)
      case (None, _) | (_, None) =>
        node.setVisible(false)
        node.setManaged(false)
        shown = None
      case _ => ()

  private def draw(now: RulerState): Unit =
    drawn = (origin, scale)
    page.getChildren.clear()
    page.setLayoutX(origin)
    val width = px(now.page.width)
    page.setPrefWidth(width)
    page.resize(width, Height)
    val sheet = new Rectangle(0, 0, width, Height)
    sheet.setFill(Color.WHITE)
    sheet.setStroke(Color.web("#c4c4c4"))
    sheet.setMouseTransparent(true)
    val start = new Rectangle(0, 1, px(now.page.bodyStart), Height - 2)
    val end   =
      new Rectangle(px(now.page.bodyEnd), 1, px(now.page.width - now.page.bodyEnd), Height - 2)
    Vector(start, end).foreach { margin =>
      margin.setFill(Color.web("#d6d6d6"))
      margin.setMouseTransparent(true)
    }
    page.getChildren.addAll(sheet, start, end)
    val step  = ruler.step.toEmu
    val whole = if step == Length.PerInch / 8 then 8 else 4
    val from  = -(now.page.bodyStart.toEmu / step)
    val to    = (now.page.width.toEmu - now.page.bodyStart.toEmu) / step
    (from to to).foreach { index =>
      val x = px(now.page.bodyStart) + px(Length.emu(index * step))
      if index % whole == 0 && index != 0 then
        val number = new Text(math.abs(index / whole).toString)
        number.setFont(Font.font(9))
        number.setLayoutX(x - number.getLayoutBounds.getWidth / 2)
        number.setLayoutY(12)
        number.setMouseTransparent(true)
        page.getChildren.add(number)
      else
        val tall = if index % (whole / 2) == 0 then 7.0 else 3.0
        val tick = new Line(x, Height - 7 - tall / 2, x, Height - 7 + tall / 2)
        tick.setStroke(Color.web("#666"))
        tick.setMouseTransparent(true)
        page.getChildren.add(tick)
    }
    now.defaultStops.foreach { stop =>
      val x    = px(now.page.bodyStart + stop)
      val mark = new Line(x, Height - 4, x, Height - 1)
      mark.setStroke(Color.web("#999"))
      mark.setMouseTransparent(true)
      page.getChildren.add(mark)
    }
    tabs = now.tabs.map { tab =>
      val mark = tabShape(tab.align)
      mark.setLayoutX(px(now.at(tab)))
      mark.setLayoutY(Height - 3)
      mark.setAccessibleText(text("ruler-tab", ruler.show(tab.position)))
      mark.getProperties.put(HeldKey, Held.Tab(tab))
      page.getChildren.add(mark)
      tab -> mark
    }
    markers = Vector(
      RulerMarker.FirstLine -> "first-line",
      RulerMarker.Hanging   -> "hanging",
      RulerMarker.Start     -> "start",
      RulerMarker.End       -> "end"
    ).map { (marker, key) =>
      val mark = markerShape(marker)
      mark.setLayoutX(px(now.at(marker)))
      mark.setAccessibleText(text(s"ruler-$key"))
      mark.getProperties.put(HeldKey, Held.Marker(marker))
      page.getChildren.add(mark)
      marker -> (mark: Node)
    }.toMap

  // Where the pointer is, from the page's start edge, on the grid unless Alt is held.
  private def at(event: MouseEvent): Length =
    val raw = length(page.sceneToLocal(event.getSceneX, event.getSceneY).getX)
    shown.fold(raw)(now =>
      if event.isAltDown then raw else RulerState.snap(raw, now.page.bodyStart, ruler.step)
    )

  private def heldBy(target: AnyRef): Option[(Held, Node)] = target match
    case node: Node =>
      Iterator
        .iterate(node)(_.getParent)
        .takeWhile(parent => parent != null && (parent ne page))
        .collectFirst {
          case held if held.getProperties.get(HeldKey) != null =>
            (held.getProperties.get(HeldKey).asInstanceOf[Held], held)
        }
    case _ => None

  private def off(event: MouseEvent): Boolean =
    math.abs(event.getSceneY - page.localToScene(0, Height / 2).getY) > Off

  private val pressed: javafx.event.EventHandler[MouseEvent] = event =>
    if event.getButton == MouseButton.PRIMARY && shown.isDefined then
      drag = Some(heldBy(event.getTarget) match
        case Some((held, node)) => Dragging(held, Some(node), event.getSceneX)
        case None               => Dragging(Held.Body, None, event.getSceneX))
      event.consume()

  private val dragged: javafx.event.EventHandler[MouseEvent] = event =>
    drag.foreach { held =>
      held.node.foreach { node =>
        node.setLayoutX(px(at(event)))
        held.held match
          case _: Held.Tab => node.setOpacity(if off(event) then 0.35 else 1.0)
          case _           => ()
      }
      event.consume()
    }

  private val released: javafx.event.EventHandler[MouseEvent] = event =>
    drag.foreach { held =>
      drag = None
      val to = at(event)
      // What the drop changes comes back through `show`; where it changes nothing, draw again.
      shown = None
      held.held match
        case Held.Marker(marker) => ruler.drag(marker, to): Unit
        case Held.Tab(tab)       =>
          if off(event) then ruler.removeTab(tab): Unit else ruler.moveTab(tab, to): Unit
        case Held.Body =>
          if math.abs(event.getSceneX - held.startX) < 4 then ruler.addTab(to): Unit
      if shown.isEmpty then show(placed)
      event.consume()
      refocus()
    }

object FxDocumentRuler:

  /** The ruler's height. */
  val Height: Double = 22

  // How far from the ruler a tab stop must be dropped to be taken away.
  private val Off = 24.0

  private val HeldKey = "ember.ruler.held"

  private val Ink = Color.web("#555")

  private def markerShape(marker: RulerMarker): Shape = marker match
    case RulerMarker.FirstLine =>
      val shape = new Polygon(-5, 0, 5, 0, 0, 6)
      shape.setFill(Ink)
      shape
    case RulerMarker.Hanging | RulerMarker.End =>
      val shape = new Polygon(-5, Height, 5, Height, 0, Height - 6)
      if marker == RulerMarker.Hanging then shape.setTranslateY(-6)
      shape.setFill(Ink)
      shape
    case RulerMarker.Start =>
      val shape = new Rectangle(-5, Height - 6, 10, 6)
      shape.setFill(Ink)
      shape

  private def tabShape(align: TabAlign): Shape =
    val path = align match
      case TabAlign.Start => new Path(new MoveTo(0, -7), new LineTo(0, 0), new LineTo(7, 0))
      case TabAlign.End   => new Path(new MoveTo(0, -7), new LineTo(0, 0), new LineTo(-7, 0))
      case TabAlign.Bar   => new Path(new MoveTo(0, -8), new LineTo(0, 0))
      case _              =>
        new Path(new MoveTo(-4, 0), new LineTo(4, 0), new MoveTo(0, 0), new LineTo(0, -7))
    path.setStrokeWidth(2)
    path.setStroke(Color.BLACK)
    if align == TabAlign.Decimal then
      path.getElements.addAll(new MoveTo(3, -4), new LineTo(3.5, -4))
    path
