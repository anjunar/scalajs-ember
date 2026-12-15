package ember.editor.fx

import ember.editor.core.*
import javafx.geometry.{Bounds, Point2D}
import javafx.scene.shape.{ClosePath, LineTo, MoveTo, PathElement}

import scala.annotation.tailrec

/** A model index in a text block: the place a model [[Point]] is drawn at.
  *
  * Keyed by the block's node, not by its `TextFlow`: the flow that shows an index is the block's
  * fragment for it ([[FxTextBlock.fragmentAt]]), and a block may later have more than one (XT-WL1
  * of docs/WORD-LEVEL-PLAN.md).
  */
final case class FxLocation(block: NodeId, index: Int)

/** Between model points and the JavaFX surface: [[locate]] finds where a point is drawn,
  * [[pointAt]] the point at a location, [[hit]] the location under a point of the content.
  *
  * The JavaFX counterpart of `ember-browser`'s `DomPositionMap`. Coordinates are the content
  * region's ([[FxDocumentView.content]]); a fragment's own coordinates are its flow's, and
  * [[origin]] converts.
  */
final class FxPositionMap private[fx] (view: FxDocumentView):

  /** The text block that draws a node: the node's own view if it is one, otherwise the nearest
    * ancestor with a view, if that is a text block.
    */
  def textBlockOf(id: NodeId): Option[FxTextBlock] =
    ownerOf(id).flatMap(view.viewFor).collect { case block: FxTextBlock => block }

  /** Where a model point is drawn.
    *
    * A point between blocks -- a child boundary of the root, a list, a table cell -- is drawn at
    * the start of the first text block after it, or at the end of the last one before it.
    */
  def locate(point: Point): Option[FxLocation] =
    val document = view.session.document
    textBlockOf(point.owner) match
      case Some(block) => block.indexOf(point).map(FxLocation(block.nodeId, _))
      case None        =>
        point match
          case Point.Children(parent, offset, _) =>
            val children = document.childrenOf(parent)
            if children.isEmpty then None
            else if offset < children.length then
              firstBlockIn(children(math.max(0, offset)), document).map(FxLocation(_, 0))
            else
              lastBlockIn(children.last, document).flatMap(id =>
                view.textBlock(id).map(block => FxLocation(id, block.length))
              )
          case _ => None

  /** The model point at a location. */
  def pointAt(location: FxLocation): Option[Point] =
    view.textBlock(location.block).map(_.pointAt(location.index))

  /** The fragment that draws a location. */
  def fragmentOf(location: FxLocation): Option[FxTextFragment] =
    view.textBlock(location.block).map(_.fragmentAt(location.index))

  /** The top left corner of a fragment's flow, in the content's coordinates. */
  def origin(fragment: FxTextFragment): Point2D = view.offsetOf(fragment.flow)

  /** The bounds of a node's view, in the content's coordinates. */
  def boundsOf(id: NodeId): Option[Bounds] =
    view.viewFor(id).map(shown => view.boundsOf(shown.node))

  /** The caret at a location, in the content's coordinates. */
  def caretShape(location: FxLocation, atLineEnd: Boolean): Vector[PathElement] =
    fragmentOf(location).toVector.flatMap { fragment =>
      val at = origin(fragment)
      FxPositionMap.translate(fragment.caretShape(location.index, atLineEnd), at.getX, at.getY)
    }

  /** The location under a point of the content, and whether it is the end of the wrapped line the
    * point is on. A point beside the text finds the nearest text block: above the first, below the
    * last, between two.
    */
  def hit(x: Double, y: Double): Option[(FxLocation, Boolean)] =
    view.rootView.flatMap(root => descend(root, x, y)).map { block =>
      val fragment     = block.fragments.head
      val at           = origin(fragment)
      val (index, end) = fragment.hit(x - at.getX, y - at.getY)
      (FxLocation(block.nodeId, index), end)
    }

  /** The model point under a point of the content. */
  def pointAt(x: Double, y: Double): Option[Point] =
    hit(x, y).flatMap((location, _) => pointAt(location))

  // -----------------------------------------------------------------------------------------

  /** The nearest node with a view, from `id` up. */
  private[fx] def ownerOf(id: NodeId): Option[NodeId] =
    val document                                     = view.session.document
    @tailrec def up(current: NodeId): Option[NodeId] =
      if view.viewFor(current).isDefined then Some(current)
      else
        document.parentOf(current) match
          case Some(parent) => up(parent)
          case None         => None
    up(id)

  /** The first text block in a node's subtree, in document order. */
  private def firstBlockIn(id: NodeId, document: DocumentRead): Option[NodeId] =
    view.viewFor(id) match
      case Some(_: FxTextBlock) => Some(id)
      case _                    =>
        document.childrenOf(id).iterator.map(firstBlockIn(_, document)).collectFirst {
          case Some(found) => found
        }

  /** The last text block in a node's subtree, in document order. */
  private def lastBlockIn(id: NodeId, document: DocumentRead): Option[NodeId] =
    view.viewFor(id) match
      case Some(_: FxTextBlock) => Some(id)
      case _                    =>
        document.childrenOf(id).reverseIterator.map(lastBlockIn(_, document)).collectFirst {
          case Some(found) => found
        }

  /** From a container down to the text block under or nearest to a point. */
  @tailrec private def descend(
      container: FxContainerView,
      x: Double,
      y: Double
  ): Option[FxTextBlock] =
    val children = container.placed
    if children.isEmpty then None
    else
      val nearest = children.minBy { child =>
        val bounds = view.boundsOf(child.node)
        val dy     =
          if y < bounds.getMinY then bounds.getMinY - y
          else if y > bounds.getMaxY then y - bounds.getMaxY
          else 0.0
        val dx =
          if x < bounds.getMinX then bounds.getMinX - x
          else if x > bounds.getMaxX then x - bounds.getMaxX
          else 0.0
        (dy, dx)
      }
      nearest match
        case block: FxTextBlock     => Some(block)
        case inner: FxContainerView => descend(inner, x, y)
        case _                      =>
          // A leaf (a thematic break): the text block next to it.
          val at = children.indexOf(nearest)
          (children.drop(at + 1) ++ children.take(at).reverse).collectFirst {
            case block: FxTextBlock => block
          }

object FxPositionMap:

  /** A path's elements moved by `(dx, dy)`. */
  def translate(elements: Vector[PathElement], dx: Double, dy: Double): Vector[PathElement] =
    elements.flatMap {
      case move: MoveTo => Some(new MoveTo(move.getX + dx, move.getY + dy))
      case line: LineTo => Some(new LineTo(line.getX + dx, line.getY + dy))
      case _: ClosePath => Some(new ClosePath())
      case _            => None
    }

  /** A rectangle as path elements. */
  def rectangle(bounds: Bounds): Vector[PathElement] =
    Vector(
      new MoveTo(bounds.getMinX, bounds.getMinY),
      new LineTo(bounds.getMaxX, bounds.getMinY),
      new LineTo(bounds.getMaxX, bounds.getMaxY),
      new LineTo(bounds.getMinX, bounds.getMaxY),
      new ClosePath()
    )

  /** The bounding box of a caret path: `(x, top, bottom)`, if it has points. */
  def caretBox(elements: Vector[PathElement]): Option[(Double, Double, Double)] =
    val points = elements.collect {
      case move: MoveTo => (move.getX, move.getY)
      case line: LineTo => (line.getX, line.getY)
    }
    Option.when(points.nonEmpty)(
      (points.map(_._1).min, points.map(_._2).min, points.map(_._2).max)
    )
