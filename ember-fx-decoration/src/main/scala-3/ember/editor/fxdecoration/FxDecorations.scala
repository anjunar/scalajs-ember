package ember.editor.fxdecoration

import ember.editor.core.*
import ember.editor.decoration.*
import ember.editor.fx.{FxDocumentView, FxPositionMap, FxStroke, FxTextBlock, FxTextFragment}
import javafx.geometry.Bounds
import javafx.scene.{Group, Node}
import javafx.scene.paint.Color
import javafx.scene.shape.{Path, PathElement, Rectangle}

/** Paints a [[DecorationLayer]] on JavaFX (docs/WORD-LEVEL-PLAN.md, 5.8): `Path`s in the view's
  * overlay, over the text and under the selection.
  *
  * An inline decoration's background is the range's shape (`getRangeShape`), its underline a line
  * of its kind over each line's underline rectangle (`getUnderlineShape`), drawn as the run
  * underlines of `ember-fx` are, its strike over the strike-through rectangles. A node decoration
  * is a rectangle over the node's bounds. A text colour is not drawn: the text is the projection's.
  * A margin item (WL8, D-WL201) is the node [[drawMargins]] gives for its key, beside each part of
  * its anchor that the view shows; by default a thin bar at the anchor's start edge.
  *
  * Drawn again each time the view draws its overlay -- after a layout, a scroll that showed other
  * blocks, a change of the selection -- and when the layer changes; only the blocks near the
  * viewport, and only while the view shows the session's revision.
  *
  * @param resolve
  *   the colours of a style an application restyles by its name; the style's own by default
  */
final class FxDecorations private (
    val layer: DecorationLayer,
    view: FxDocumentView,
    resolve: DecorationStyle => DecorationStyle
):

  private val group = new Group()
  group.setManaged(false)
  group.setMouseTransparent(true)

  private var subscriptions                                = Vector.empty[Subscription]
  private var disposedFlag                                 = false
  private var drawing                                      = false
  private var margins: (WidgetKey, Bounds) => Option[Node] = FxDecorations.bar

  def isDisposed: Boolean = disposedFlag

  /** The nodes drawn last, for tests and for an application that inspects them. */
  def drawn: Vector[Node] =
    group.getChildren.toArray(Array.empty[Node]).toVector

  /** Draws now, if the view shows the session's revision. */
  def draw(): Unit =
    if !disposedFlag && !drawing && view.projectedRevision == layer.session.state.revision then
      drawing = true
      try
        val set      = layer.current
        val document = layer.session.document
        val band     = view.visibleBand.grow(200)
        val nodes    = Vector.newBuilder[Node]
        set.segments(document).foreach { (run, segments) =>
          segments.foreach(segment => nodes ++= inline(run, segment, band.top, band.bottom))
        }
        set.blocks.foreach { decoration =>
          resolve(decoration.style).background.foreach { color =>
            view.positions.shownBoundsOf(decoration.node).foreach { bounds =>
              if bounds.getMaxY >= band.top && bounds.getMinY <= band.bottom then
                nodes += filled(FxPositionMap.rectangle(bounds), color)
            }
          }
        }
        set.decorations.foreach {
          case Decoration.Margin(anchor, key) =>
            view.positions.shownBoundsOf(anchor).foreach { bounds =>
              if bounds.getMaxY >= band.top && bounds.getMinY <= band.bottom then
                margins(key, bounds).foreach(nodes += _)
            }
          case _ => ()
        }
        group.getChildren.setAll(nodes.result()*)
      finally drawing = false

  /** Draws margin items with `items`: the node for a key beside an anchor shown in `bounds`, in the
    * content's coordinates, or none. A new node each time it is asked.
    */
  def drawMargins(items: (WidgetKey, Bounds) => Option[Node]): Unit =
    margins = items
    draw()

  /** Takes everything this painter drew away and stops. The layer stays. */
  def dispose(): Unit =
    if !disposedFlag then
      disposedFlag = true
      subscriptions.foreach(_.dispose())
      subscriptions = Vector.empty
      group.getChildren.clear()

  private def attach(): Unit =
    subscriptions = Vector(
      view.addOverlay(group),
      view.onOverlay(() => draw()),
      layer.onChange(_ => draw())
    )
    draw()

  private def inline(
      run: NodeId,
      segment: InlineSegment,
      top: Double,
      bottom: Double
  ): Vector[Node] =
    val style = resolve(segment.style)
    (
      view.positions.locate(Point.textAfter(run, segment.start)),
      view.positions.locate(Point.textBefore(run, segment.end))
    ) match
      case (Some(from), Some(to)) if from.block == to.block && from.index < to.index =>
        view.textBlock(from.block).toVector.flatMap { block =>
          block.fragments.flatMap { fragment =>
            val origin = view.positions.origin(fragment)
            val near   =
              origin.getY + fragment.bottom >= top && origin.getY + fragment.top <= bottom
            if !near then Vector.empty
            else draw(fragment, from.index, to.index, style, origin.getX, origin.getY)
          }
        }
      case _ => Vector.empty

  private def draw(
      fragment: FxTextFragment,
      start: Int,
      end: Int,
      style: DecorationStyle,
      dx: Double,
      dy: Double
  ): Vector[Node] =
    val back = style.background.toVector.flatMap { color =>
      val shape = fragment.rangeShape(start, end)
      Option.when(shape.nonEmpty)(filled(FxPositionMap.translate(shape, dx, dy), color))
    }
    val under = style.underline.toVector.flatMap { line =>
      val color = line.color.map(FxDecorations.color).getOrElse(lineColor)
      FxTextBlock.rectangles(fragment.underlineShape(start, end)).flatMap {
        case (left, top, right, bottom) =>
          FxTextBlock.stroke(
            FxDecorations.stroke(line.kind),
            (left + dx, top + dy, right + dx, bottom + dy),
            color
          )
      }
    }
    val strike = Option.when(style.strike)(()).toVector.flatMap { _ =>
      val color = style.color.map(FxDecorations.color).getOrElse(lineColor)
      FxTextBlock.rectangles(fragment.strikeShape(start, end)).flatMap {
        case (left, top, right, bottom) =>
          FxTextBlock.stroke(FxStroke.Single, (left + dx, top + dy, right + dx, bottom + dy), color)
      }
    }
    back ++ under ++ strike

  // A line that names no colour: black, on a dark page the text's.
  private def lineColor: Color =
    if view.theme.isDark then view.theme.textColor else Color.BLACK

  private def filled(elements: Vector[PathElement], color: DecorationColor): Path =
    val path = new Path(elements*)
    path.setFill(FxDecorations.color(color))
    path.setStroke(null)
    path

object FxDecorations:

  /** A margin item as a bar: three pixels wide, six pixels before the anchor's start edge, as high
    * as the anchor, in a grey.
    */
  def bar(key: WidgetKey, bounds: Bounds): Option[Node] =
    Some(marginBar(bounds, Color.rgb(96, 96, 96)))

  /** A bar beside `bounds` in `color`. */
  def marginBar(bounds: Bounds, color: Color): Node =
    val bar = new Rectangle(bounds.getMinX - 9, bounds.getMinY, 3, math.max(1.0, bounds.getHeight))
    bar.setFill(color)
    bar.setStroke(null)
    bar

  /** Paints `layer` in `view`. */
  def attach(
      layer: DecorationLayer,
      view: FxDocumentView,
      resolve: DecorationStyle => DecorationStyle = identity
  ): FxDecorations =
    val painter = new FxDecorations(layer, view, resolve)
    painter.attach()
    painter

  /** A decoration colour as JavaFX's. */
  def color(value: DecorationColor): Color =
    Color.rgb(value.red, value.green, value.blue, value.alpha)

  /** The stroke `ember-fx` draws a line kind with. */
  def stroke(kind: UnderlineKind): FxStroke = kind match
    case UnderlineKind.Solid  => FxStroke.Single
    case UnderlineKind.Double => FxStroke.Double
    case UnderlineKind.Dotted => FxStroke.Dotted
    case UnderlineKind.Dashed => FxStroke.Dashed
    case UnderlineKind.Wavy   => FxStroke.Wavy
