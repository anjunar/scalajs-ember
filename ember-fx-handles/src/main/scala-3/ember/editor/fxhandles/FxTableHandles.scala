package ember.editor.fxhandles

import ember.editor.core.*
import ember.editor.table.*
import javafx.geometry.{BoundingBox, Bounds}
import javafx.scene.{Cursor, Group, Node}
import javafx.scene.input.{MouseButton, MouseEvent}
import javafx.scene.paint.Color
import javafx.scene.shape.{Circle, Line, Rectangle}
import javafx.scene.text.Text

/** A table's handles on JavaFX (WL11), the twin of the browser's, shown while the pointer is over
  * the table or near it: the move handle at its top start corner, which selects the table on a
  * click and moves it on a drag; the resize handle at its bottom end corner; the lower edge of a
  * row, dragged to its height; and a "+" beside the edge between two rows or above the edge between
  * two columns, which inserts one there.
  */
private[fxhandles] final class FxTableHandles(layer: FxHandleLayer):

  import FxHandles.Accent

  private enum Grip:
    case Move
    case Resize
    case Row(index: Int, height: Double)
    case Insert(edge: Edge)

  // The edge a "+" stands at: between rows, or between columns; `at` is where.
  private final case class Edge(
      row: Boolean,
      index: Int,
      position: Either[RowPosition, ColumnPosition],
      at: Double
  )

  private final case class Drag(
      table: NodeId,
      grip: Grip,
      startX: Double,
      startY: Double,
      var moved: Boolean = false
  )

  private var hovered  = Option.empty[NodeId]
  private var edge     = Option.empty[Edge]
  private var dragging = Option.empty[Drag]
  private var drawn    = Option.empty[Node]
  private var ghost    = Option.empty[Node]
  private var grips    = Vector.empty[(Bounds, Grip)]

  private def document  = layer.session.document
  private def positions = layer.view.positions

  // The outermost table a node stands in.
  private def tableOf(id: NodeId): Option[NodeId] =
    (id +: document.ancestorsOf(id))
      .filter(node => document.node(node).exists(_.isInstanceOf[TableNode]))
      .lastOption

  // The table under a point of the content.
  private def tableAt(x: Double, y: Double): Option[NodeId] =
    positions.hit(x, y).flatMap((location, _) => tableOf(location.block))

  private def bounds(table: NodeId): Option[(Double, Double, Double, Double)] =
    val parts = positions.shownBoundsOf(table)
    Option.when(parts.nonEmpty)(
      (parts.map(_.getMinX).min, parts.head.getMinY, parts.map(_.getMaxX).max, parts.last.getMaxY)
    )

  // Each row's index and its shown box: from the cells that begin in it.
  private def rows(grid: TableGrid): Vector[(Int, Bounds)] =
    grid.rows.indices.flatMap { index =>
      val boxes =
        grid.cells.lift(index).toVector.flatten.flatMap(cell => positions.boundsOf(cell.id))
      Option.when(boxes.nonEmpty) {
        val left = boxes.map(_.getMinX).min
        val top  = boxes.map(_.getMinY).min
        index -> new BoundingBox(
          left,
          top,
          boxes.map(_.getMaxX).max - left,
          boxes.map(_.getMaxY).min - top
        )
      }
    }.toVector

  private def columnEdges(grid: TableGrid): Vector[Double] =
    val boxes = grid.cells.headOption.toVector.flatten.flatMap(cell => positions.boundsOf(cell.id))
    boxes.map(_.getMinX) ++ boxes.lastOption.map(_.getMaxX)

  // The lower edge of a row under a point: the table, the row and its shown height.
  private def rowEdge(x: Double, y: Double): Option[(NodeId, Int, Double)] =
    for
      table <- tableAt(x, y).orElse(tableAt(x, y - FxTableHandles.Edge))
      grid  <- Tables.grid(document, table)
      found <- rows(grid).find((_, box) =>
        math.abs(y - box.getMaxY) <= FxTableHandles.Edge && x >= box.getMinX && x <= box.getMaxX
      )
    yield (table, found._1, found._2.getHeight)

  private def insertEdge(table: NodeId, x: Double, y: Double): Option[Edge] =
    for
      grid              <- Tables.grid(document, table)
      (left, top, _, _) <- bounds(table)
      found             <-
        if x <= left + 4 && x >= left - FxTableHandles.Reach then
          val shown = rows(grid)
          val edges = shown.headOption
            .map((index, box) => (index, box.getMinY, RowPosition.Above))
            .toVector ++
            shown.map((index, box) => (index, box.getMaxY, RowPosition.Below))
          edges
            .find((_, at, _) => math.abs(at - y) <= FxTableHandles.Near)
            .map((index, at, position) => Edge(row = true, index, Left(position), at))
        else if y <= top + 4 && y >= top - FxTableHandles.Reach then
          columnEdges(grid).zipWithIndex
            .find((at, _) => math.abs(at - x) <= FxTableHandles.Near)
            .map { (at, count) =>
              if count == 0 then Edge(row = false, 0, Right(ColumnPosition.Before), at)
              else Edge(row = false, count - 1, Right(ColumnPosition.After), at)
            }
        else None
    yield found

  private def gripAt(x: Double, y: Double): Option[Grip] =
    grips.find((box, _) => box.contains(x, y)).map(_._2)

  /** Puts the caret at a point of a table the selection is not in, as a right click would. */
  def caretAt(x: Double, y: Double): Unit =
    tableAt(x, y).foreach { table =>
      val inside =
        Tables.contextAt(document, layer.session.selection).exists(_.grid.table.id == table)
      if !inside then
        positions
          .pointAt(x, y)
          .foreach(point => layer.session.update(_.select(RangeSelection.caret(point)): Unit): Unit)
    }

  // ---------------------------------------------------------------------------------------------
  // Following the pointer
  // ---------------------------------------------------------------------------------------------

  layer.filter(layer.content, MouseEvent.MOUSE_MOVED) { event =>
    if dragging.isEmpty then
      val at     = layer.local(event)
      val (x, y) = (at.getX, at.getY)
      val near   = hovered.filter(id =>
        bounds(id).exists((left, top, right, bottom) =>
          x >= left - FxTableHandles.Reach && x <= right + FxTableHandles.Reach &&
            y >= top - FxTableHandles.Reach && y <= bottom + FxTableHandles.Reach
        )
      )
      val next  = tableAt(x, y).orElse(near)
      val ruled = next.flatMap(insertEdge(_, x, y))
      if next != hovered || ruled != edge then
        hovered = next
        edge = ruled
        draw()
  }

  /** The pointer over a handle or a row's lower edge at a point of the content. */
  def cursorAt(x: Double, y: Double): Option[Cursor] =
    if dragging.isDefined then None
    else
      gripAt(x, y) match
        case Some(Grip.Move)      => Some(Cursor.MOVE)
        case Some(Grip.Resize)    => Some(Cursor.SE_RESIZE)
        case Some(Grip.Insert(_)) => Some(Cursor.HAND)
        case _                    => rowEdge(x, y).map(_ => Cursor.V_RESIZE)

  layer.filter(layer.content, MouseEvent.MOUSE_PRESSED) { event =>
    if event.getButton == MouseButton.PRIMARY && dragging.isEmpty && layer.available && !event.isConsumed
    then
      val at     = layer.local(event)
      val (x, y) = (at.getX, at.getY)
      gripAt(x, y) match
        case Some(grip) =>
          event.consume()
          hovered.foreach(table => dragging = Some(Drag(table, grip, x, y)))
        case None =>
          rowEdge(x, y).foreach { (table, row, height) =>
            event.consume()
            dragging = Some(Drag(table, Grip.Row(row, height), x, y))
          }
  }

  // ---------------------------------------------------------------------------------------------
  // Drawing
  // ---------------------------------------------------------------------------------------------

  private def square(id: String, label: String, x: Double, y: Double, size: Double): Rectangle =
    val shape = new Rectangle(x, y, size, size)
    shape.setFill(Color.WHITE)
    shape.setStroke(Accent)
    shape.setId(id)
    shape.setAccessibleText(label)
    shape

  /** Draws the handles of the table under the pointer, or takes them away. */
  def draw(): Unit =
    if dragging.isEmpty then
      drawn.foreach(layer.group.getChildren.remove)
      drawn = None
      grips = Vector.empty
      for
        table                      <- hovered.filter(_ => layer.available)
        (left, top, right, bottom) <- bounds(table)
      do
        val size  = FxTableHandles.Grip
        val group = new Group()
        val move  = square(
          "ember-handle-table-move",
          layer.text("table-move-handle"),
          left - size - 2,
          top - size - 2,
          size
        )
        val cross = new Text(left - size + 1, top - 4, "✥")
        cross.setFill(Accent)
        cross.setMouseTransparent(true)
        val resize = square(
          "ember-handle-table-resize",
          layer.text("table-resize-handle"),
          right + 1,
          bottom + 1,
          8
        )
        group.getChildren.addAll(move, cross, resize)
        grips = Vector(
          new BoundingBox(left - size - 2, top - size - 2, size, size) -> Grip.Move,
          new BoundingBox(right + 1, bottom + 1, 8, 8)                 -> Grip.Resize
        )
        edge.foreach { found =>
          val (cx, cy) =
            if found.row then (left - size / 2 - 4, found.at) else (found.at, top - size / 2 - 4)
          val circle = new Circle(cx, cy, size / 2)
          circle.setFill(Color.WHITE)
          circle.setStroke(Accent)
          circle.setId(if found.row then "ember-handle-insert-row"
          else "ember-handle-insert-column")
          circle.setAccessibleText(layer.text(if found.row then "insert-row-here"
          else "insert-column-here"))
          val across = new Line(cx - 4, cy, cx + 4, cy)
          val down   = new Line(cx, cy - 4, cx, cy + 4)
          across.setStroke(Accent)
          down.setStroke(Accent)
          group.getChildren.addAll(circle, across, down)
          grips :+= new BoundingBox(cx - size / 2, cy - size / 2, size, size) -> Grip.Insert(found)
        }
        layer.group.getChildren.add(group)
        drawn = Some(group)

  // ---------------------------------------------------------------------------------------------
  // Dragging
  // ---------------------------------------------------------------------------------------------

  layer.filter(layer.content, MouseEvent.MOUSE_DRAGGED) { event =>
    dragging.foreach { drag =>
      event.consume()
      val at = layer.local(event)
      if math.abs(at.getX - drag.startX) + math.abs(at.getY - drag.startY) >= 3 then
        drag.moved = true
      if drag.moved then show(drag, at.getX, at.getY)
    }
  }

  private def show(drag: Drag, x: Double, y: Double): Unit =
    ghost.foreach(layer.group.getChildren.remove)
    ghost = None
    bounds(drag.table).foreach { (left, top, right, bottom) =>
      val shape: Node = drag.grip match
        case Grip.Move =>
          val line      = target(y).fold(y)(_._2)
          val drawnLine = new Line(left, line, right, line)
          drawnLine.setStroke(Accent)
          drawnLine.setStrokeWidth(2)
          drawnLine
        case Grip.Resize =>
          val box = new Rectangle(
            left,
            top,
            math.max(8.0, right - left + x - drag.startX),
            math.max(8.0, bottom - top + y - drag.startY)
          )
          box.setFill(Color.TRANSPARENT)
          box.setStroke(Accent)
          box.getStrokeDashArray.addAll(4.0, 3.0)
          box
        case _ =>
          val drawnLine = new Line(left, y, right, y)
          drawnLine.setStroke(Accent)
          drawnLine.getStrokeDashArray.addAll(4.0, 3.0)
          drawnLine
      shape.setId("ember-table-ghost")
      layer.group.getChildren.add(shape)
      ghost = Some(shape)
    }

  // The block of the body a table dropped at height `y` goes before, and the line it shows at:
  // before the block under the point in its upper half, else after it.
  private def target(y: Double): Option[(Option[NodeId], Double)] =
    val root     = document.rootId
    val children = document.childrenOf(root)
    children.iterator
      .flatMap(block =>
        positions
          .shownBoundsOf(block)
          .find(box => y >= box.getMinY && y <= box.getMaxY)
          .map(block -> _)
      )
      .nextOption()
      .map { (block, box) =>
        if y < box.getCenterY then (Some(block), box.getMinY)
        else (children.lift(children.indexOf(block) + 1), box.getMaxY)
      }

  layer.filter(layer.content, MouseEvent.MOUSE_RELEASED) { event =>
    dragging.foreach { drag =>
      event.consume()
      dragging = None
      ghost.foreach(layer.group.getChildren.remove)
      ghost = None
      val at = layer.local(event)
      finish(drag, at.getX, at.getY)
      draw()
    }
  }

  private def finish(drag: Drag, x: Double, y: Double): Unit =
    val dx = x - drag.startX
    val dy = y - drag.startY
    drag.grip match
      case Grip.Move =>
        if !drag.moved then layer.told(layer.tables.select(drag.table))
        else target(y).foreach((before, _) => layer.told(layer.tables.move(drag.table, before)))
      case Grip.Row(row, height) =>
        if drag.moved then layer.told(layer.tables.rowHeight(drag.table, row, height + dy))
      case Grip.Resize =>
        if drag.moved then
          Tables.grid(document, drag.table).foreach { grid =>
            val widths  = columnEdges(grid).sliding(2).collect { case Seq(a, b) => b - a }.toVector
            val heights = rows(grid).map(_._2.getHeight)
            layer.told(
              layer.tables.resize(drag.table, widths, widths.sum + dx, heights, heights.sum + dy)
            )
          }
      case Grip.Insert(found) =>
        found.position match
          case Left(position) =>
            layer.told(layer.tables.insertRow(drag.table, found.index, position))
          case Right(position) =>
            layer.told(layer.tables.insertColumn(drag.table, found.index, position))

  def dispose(): Unit =
    ghost.foreach(layer.group.getChildren.remove)
    ghost = None
    dragging = None
    drawn.foreach(layer.group.getChildren.remove)
    drawn = None

private[fxhandles] object FxTableHandles:

  /** How far from a table the pointer still shows its handles, in pixels. */
  val Reach: Double = 28

  /** How near a row's lower edge the pointer grabs it. */
  val Edge: Double = 3

  /** How near an edge between rows or columns its "+" shows. */
  val Near: Double = 6

  /** The size of the move handle and of a "+". */
  val Grip: Double = 14
