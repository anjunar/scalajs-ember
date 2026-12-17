package ember.editor.fx

import ember.editor.core.*
import javafx.geometry.{BoundingBox, Bounds, Point2D}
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
  *
  * ==Stories==
  *
  * The view shows the body story (docs/WORD-LEVEL-PLAN.md, 5.2.1; C-WL16). The inside of an opaque
  * element -- a note's text -- is another story and has no place here: a point in it is located
  * nowhere, and no walk from a point between blocks goes into one.
  */
final class FxPositionMap private[fx] (view: FxDocumentView):

  /** The text block that draws a node: the node's own view if it is one, otherwise the nearest
    * ancestor with a view, if that is a text block. `None` for a node inside an opaque element
    * without a view of its own: it is part of another story.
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

  /** The fragment that draws a location; `atLineEnd` chooses where two fragments meet. */
  def fragmentOf(location: FxLocation, atLineEnd: Boolean = false): Option[FxTextFragment] =
    view.textBlock(location.block).map(_.fragmentAt(location.index, atLineEnd))

  /** The top left corner of a fragment's flow, in the content's coordinates. */
  def origin(fragment: FxTextFragment): Point2D = view.offsetOf(fragment.flow)

  /** The bounds of a node's view, in the content's coordinates. */
  def boundsOf(id: NodeId): Option[Bounds] =
    view.viewFor(id).map(shown => view.boundsOf(shown.node))

  /** Where a node's view is shown, in the content's coordinates: its bounds, or one rectangle for
    * each page a page view shows a part of it on ([[FxFragmentRoot.shownAt]]).
    */
  def shownBoundsOf(id: NodeId): Vector[Bounds] =
    view.viewFor(id).toVector.flatMap { shown =>
      val own = view.boundsOf(shown.node)
      view.rootView match
        case Some(root: FxFragmentRoot) => root.shownAt(shown.node, own)
        case _                          => Vector(own)
    }

  /** The caret at a location, in the content's coordinates. */
  def caretShape(location: FxLocation, atLineEnd: Boolean): Vector[PathElement] =
    fragmentOf(location, atLineEnd).toVector.flatMap { fragment =>
      val at = origin(fragment)
      FxPositionMap.translate(fragment.caretShape(location.index, atLineEnd), at.getX, at.getY)
    }

  /** The location under a point of the content, and whether it is the end of the wrapped line the
    * point is on. A point beside the text finds the nearest text block: above the first, below the
    * last, between two. A root view that places fragments itself ([[FxFragmentRoot]], a page view)
    * finds the fragment.
    */
  def hit(x: Double, y: Double): Option[(FxLocation, Boolean)] =
    val fragment = view.rootView match
      case Some(root: FxFragmentRoot) => root.fragmentNear(x, y)
      case Some(root)                 => descend(root, x, y).map(nearestFragment(_, y))
      case None                       => None
    fragment.map { fragment =>
      val at           = origin(fragment)
      val (index, end) = fragment.hit(x - at.getX, y - at.getY)
      (FxLocation(fragment.block.nodeId, index), end)
    }

  /** The text block under or nearest to a point, among a container's blocks and theirs: for a root
    * view that places blocks itself and finds a container under a point.
    */
  def blockNear(container: FxContainerView, x: Double, y: Double): Option[FxTextBlock] =
    descend(container, x, y)

  /** The fragment of a block nearest to a height of the content. */
  def nearestFragment(block: FxTextBlock, y: Double): FxTextFragment =
    val shown = block.fragments.filterNot(_.isEmpty)
    if shown.length <= 1 then shown.headOption.getOrElse(block.fragments.head)
    else
      shown.minBy { fragment =>
        val at     = origin(fragment).getY
        val top    = at + fragment.top
        val bottom = at + fragment.bottom
        if y < top then top - y else if y > bottom then y - bottom else 0.0
      }

  /** The model point under a point of the content. */
  def pointAt(x: Double, y: Double): Option[Point] =
    hit(x, y).flatMap((location, _) => pointAt(location))

  /** The inline atom -- a picture, a field -- drawn under a point of the content. */
  def atomAt(x: Double, y: Double): Option[NodeId] =
    val floating = view.rootView match
      case Some(root: FxFragmentRoot) => root.floatingAt(x, y)
      case _                          => None
    floating.orElse(
      hit(x, y).flatMap((location, _) =>
        view.textBlock(location.block).flatMap { block =>
          // The index is the boundary nearest to the point: the atom stands before it or after it.
          Vector(location.index - 1, location.index)
            .flatMap(block.atomAt)
            .find(id => atomBoundsOf(id).exists(_.contains(x, y)))
        }
      )
    )

  /** Where an inline atom is drawn, in the content's coordinates: where the root view shows it
    * apart from its line, such as a page view's floating picture, else the part of the line it
    * takes.
    */
  def atomBoundsOf(id: NodeId): Vector[Bounds] =
    val floating = view.rootView match
      case Some(root: FxFragmentRoot) => root.floatingBoundsOf(id)
      case _                          => None
    floating match
      case Some(bounds) => Vector(bounds)
      case None         =>
        val document = view.session.document
        for
          parent   <- document.parentOf(id).toVector
          location <- locate(
            Point.childrenBefore(parent, document.childrenOf(parent).indexOf(id))
          ).toVector
          fragment <- fragmentOf(location).toVector
          shape = fragment.rangeShape(location.index, location.index + 1)
          at    = origin(fragment)
          box <- FxPositionMap.boundsOf(FxPositionMap.translate(shape, at.getX, at.getY)).toVector
        yield box

  // -----------------------------------------------------------------------------------------

  /** The nearest node with a view, from `id` up, in `id`'s story: the walk does not leave an opaque
    * element it started inside of. An opaque element itself is a unit of the story around it, and
    * is drawn by its owner there.
    */
  private[fx] def ownerOf(id: NodeId): Option[NodeId] =
    val document                                     = view.session.document
    @tailrec def up(current: NodeId): Option[NodeId] =
      if view.viewFor(current).isDefined then Some(current)
      else if current != id && FxPositionMap.isOpaque(document, current) then None
      else
        document.parentOf(current) match
          case Some(parent) => up(parent)
          case None         => None
    up(id)

  /** The first text block in a node's subtree, in document order, outside opaque elements. */
  private def firstBlockIn(id: NodeId, document: DocumentRead): Option[NodeId] =
    view.viewFor(id) match
      case Some(_: FxTextBlock)                         => Some(id)
      case None if FxPositionMap.isOpaque(document, id) => None
      case _                                            =>
        document.childrenOf(id).iterator.map(firstBlockIn(_, document)).collectFirst {
          case Some(found) => found
        }

  /** The last text block in a node's subtree, in document order, outside opaque elements. */
  private def lastBlockIn(id: NodeId, document: DocumentRead): Option[NodeId] =
    view.viewFor(id) match
      case Some(_: FxTextBlock)                         => Some(id)
      case None if FxPositionMap.isOpaque(document, id) => None
      case _                                            =>
        document.childrenOf(id).reverseIterator.map(lastBlockIn(_, document)).collectFirst {
          case Some(found) => found
        }

  /** From a container down to the text block under or nearest to a point. */
  @tailrec private def descend(
      container: FxContainerView,
      x: Double,
      y: Double
  ): Option[FxTextBlock] =
    val children = container.hitCandidates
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

  /** Whether a node is an opaque element: its inside is another story, which this view does not
    * show.
    */
  private[fx] def isOpaque(document: DocumentRead, id: NodeId): Boolean =
    document.node(id).exists(_.isInstanceOf[OpaqueElementNode])

  /** A path's elements moved by `(dx, dy)`. */
  def translate(elements: Vector[PathElement], dx: Double, dy: Double): Vector[PathElement] =
    elements.flatMap {
      case move: MoveTo => Some(new MoveTo(move.getX + dx, move.getY + dy))
      case line: LineTo => Some(new LineTo(line.getX + dx, line.getY + dy))
      case _: ClosePath => Some(new ClosePath())
      case _            => None
    }

  /** The box around a path, if it has points. */
  private[fx] def boundsOf(elements: Vector[PathElement]): Option[Bounds] =
    val points = elements.collect {
      case move: MoveTo => (move.getX, move.getY)
      case line: LineTo => (line.getX, line.getY)
    }
    Option.when(points.nonEmpty) {
      val (left, top) = (points.map(_._1).min, points.map(_._2).min)
      new BoundingBox(left, top, points.map(_._1).max - left, points.map(_._2).max - top)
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
