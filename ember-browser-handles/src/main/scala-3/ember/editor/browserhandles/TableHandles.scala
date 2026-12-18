package ember.editor.browserhandles

import ember.editor.core.*
import ember.editor.table.*
import org.scalajs.dom

/** A table's handles in the browser (WL11), shown while the pointer is over the table or near it:
  * the move handle at its top start corner, which selects the table on a click and moves it on a
  * drag; the resize handle at its bottom end corner; the lower edge of a row, dragged to its
  * height; and a "+" beside the edge between two rows or above the edge between two columns, which
  * inserts one there.
  */
private[browserhandles] final class TableHandles(layer: HandleLayer):

  import HandleLayer.Accent

  private enum Grip:
    case Move
    case Resize
    case Row(index: Int, height: Double)

  // The edge a "+" stands at: between rows, `index` and `position` as the insertion takes them, or
  // between columns; `at` is where it stands on the screen.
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
      ghost: dom.HTMLElement,
      var moved: Boolean = false
  )

  private var hovered  = Option.empty[NodeId]
  private var edge     = Option.empty[Edge]
  private var dragging = Option.empty[Drag]
  private var drawn    = Vector.empty[dom.HTMLElement]

  // The elements that show table `id`, in order: one per page it stands on.
  private def parts(id: NodeId): Vector[dom.Element] =
    layer.elementsOf(id).filter(_.tagName.equalsIgnoreCase("table"))

  // The rows of a table as they are shown: each row's index in the grid and its box.
  private def rows(id: NodeId, grid: TableGrid): Vector[(Int, dom.DOMRect)] =
    grid.rows.zipWithIndex.flatMap { (row, index) =>
      layer.elementsOf(row.id).headOption.map(element => index -> element.getBoundingClientRect())
    }

  // The edges of the shown columns, from the first row's cells: start edges, then the last end.
  private def columnEdges(grid: TableGrid): Vector[Double] =
    val boxes = grid.cells.headOption.toVector.flatten
      .flatMap(cell => layer.elementsOf(cell.id).headOption.map(_.getBoundingClientRect()))
    boxes.map(_.left) ++ boxes.lastOption.map(_.right)

  private def bounds(id: NodeId): Option[(Double, Double, Double, Double)] =
    val boxes = parts(id).map(_.getBoundingClientRect())
    Option.when(boxes.nonEmpty)(
      (boxes.map(_.left).min, boxes.head.top, boxes.map(_.right).max, boxes.last.bottom)
    )

  // ---------------------------------------------------------------------------------------------
  // Following the pointer
  // ---------------------------------------------------------------------------------------------

  layer.listen[dom.MouseEvent](layer.owner, "mousemove", capture = false) { event =>
    if dragging.isEmpty then
      val over = layer.nodeOf(event.target).flatMap((id, _) => tableOf(id))
      val near = hovered.filter(id =>
        bounds(id).exists((left, top, right, bottom) =>
          event.clientX >= left - TableHandles.Reach && event.clientX <= right + TableHandles.Reach &&
            event.clientY >= top - TableHandles.Reach && event.clientY <= bottom + TableHandles.Reach
        )
      )
      val next  = over.orElse(near)
      val ruled = next.flatMap(insertEdge(_, event.clientX, event.clientY))
      val host  = layer.surface.asInstanceOf[dom.HTMLElement]
      val want  = if rowEdge(event).isDefined then "row-resize" else ""
      if host.style.cursor != want && (want.nonEmpty || host.style.cursor == "row-resize") then
        host.style.cursor = want
      if next != hovered || ruled != edge then
        hovered = next
        edge = ruled
        layer.redraw()
  }

  private def tableOf(id: NodeId): Option[NodeId] =
    val document = layer.session.document
    (id +: document.ancestorsOf(id)).find(node =>
      document.node(node).exists(_.isInstanceOf[TableNode])
    ) match
      // The outermost table a nested one stands in is the one whose handles show.
      case Some(table) =>
        Some(
          (table +: document.ancestorsOf(table))
            .filter(node => document.node(node).exists(_.isInstanceOf[TableNode]))
            .last
        )
      case None => None

  // The lower edge of a row under the pointer: the table, the row's index and its shown height.
  private def rowEdge(event: dom.MouseEvent): Option[(NodeId, Int, Double)] =
    for
      (id, _) <- layer.nodeOf(event.target)
      table   <- tableOf(id)
      grid    <- Tables.grid(layer.session.document, table)
      found   <- rows(table, grid).find((_, box) =>
        math.abs(event.clientY - box.bottom) <= TableHandles.Edge &&
          event.clientX >= box.left && event.clientX <= box.right
      )
    yield (table, found._1, found._2.height / layer.zoom)

  layer.listen[dom.MouseEvent](layer.surface, "mousedown", capture = true) { event =>
    if event.button == 0 && dragging.isEmpty && layer.available then
      rowEdge(event).foreach { (table, row, height) =>
        event.preventDefault()
        event.stopPropagation()
        begin(table, Grip.Row(row, height), event)
      }
  }

  // ---------------------------------------------------------------------------------------------
  // Drawing
  // ---------------------------------------------------------------------------------------------

  /** Draws the handles of the table under the pointer, or takes them away. */
  def draw(): Unit =
    if dragging.isEmpty then
      drawn.foreach(old => if old.parentNode != null then old.parentNode.removeChild(old))
      drawn = Vector.empty
      for
        table                      <- hovered.filter(_ => layer.available)
        (left, top, right, bottom) <- bounds(table)
      do
        drawn :+= knob(
          "table-move",
          layer.text("table-move-handle"),
          left - TableHandles.Grip - 2,
          top - TableHandles.Grip - 2,
          "move"
        )(event => begin(table, Grip.Move, event))
        drawn.last.textContent = "✥"
        drawn :+= knob(
          "table-resize",
          layer.text("table-resize-handle"),
          right + 1,
          bottom + 1,
          "nwse-resize",
          size = 8
        )(event => begin(table, Grip.Resize, event))
        insertHandles(table, left, top)
        drawn.foreach(layer.root.appendChild)

  // The edge a "+" shows at for the pointer at `(x, y)`: between rows at the start side of the
  // table, between columns above it.
  private def insertEdge(table: NodeId, x: Double, y: Double): Option[Edge] =
    for
      grid              <- Tables.grid(layer.session.document, table)
      (left, top, _, _) <- bounds(table)
      found             <-
        if x <= left + 4 && x >= left - TableHandles.Reach then
          val shown = rows(table, grid)
          val edges =
            shown.headOption.map((index, box) => (index, box.top, RowPosition.Above)).toVector ++
              shown.map((index, box) => (index, box.bottom, RowPosition.Below))
          edges
            .find((_, at, _) => math.abs(at - y) <= TableHandles.Near)
            .map((index, at, position) => Edge(row = true, index, Left(position), at))
        else if y <= top + 4 && y >= top - TableHandles.Reach then
          columnEdges(grid).zipWithIndex
            .find((at, _) => math.abs(at - x) <= TableHandles.Near)
            .map { (at, count) =>
              if count == 0 then Edge(row = false, 0, Right(ColumnPosition.Before), at)
              else Edge(row = false, count - 1, Right(ColumnPosition.After), at)
            }
        else None
    yield found

  // The "+" of the edge the pointer is near.
  private def insertHandles(table: NodeId, left: Double, top: Double): Unit =
    edge.foreach {
      case Edge(true, index, Left(position), at) =>
        drawn :+= plus(
          "insert-row",
          layer.text("insert-row-here"),
          left - TableHandles.Grip - 4,
          at - TableHandles.Grip / 2
        )(() => layer.told(layer.tables.insertRow(table, index, position)))
      case Edge(false, index, Right(position), at) =>
        drawn :+= plus(
          "insert-column",
          layer.text("insert-column-here"),
          at - TableHandles.Grip / 2,
          top - TableHandles.Grip - 4
        )(() => layer.told(layer.tables.insertColumn(table, index, position)))
      case _ => ()
    }

  private def knob(
      name: String,
      label: String,
      x: Double,
      y: Double,
      cursor: String,
      size: Double = TableHandles.Grip
  )(press: dom.MouseEvent => Unit): dom.HTMLElement =
    val knob = layer.element()
    knob.setAttribute("data-ember-handle", name)
    knob.setAttribute("role", "button")
    knob.setAttribute("tabindex", "-1")
    knob.setAttribute("aria-label", label)
    knob.title = label
    knob.style.position = "fixed"
    knob.style.left = s"${x}px"
    knob.style.top = s"${y}px"
    knob.style.width = s"${size}px"
    knob.style.height = s"${size}px"
    knob.style.boxSizing = "border-box"
    knob.style.border = s"1px solid $Accent"
    knob.style.background = "#fff"
    knob.style.color = Accent
    knob.style.font = "10px/12px sans-serif"
    knob.style.textAlign = "center"
    knob.style.cursor = cursor
    knob.style.pointerEvents = "auto"
    knob.style.setProperty("user-select", "none")
    layer.listen[dom.MouseEvent](knob, "mousedown", capture = false) { event =>
      if event.button == 0 then
        event.preventDefault()
        event.stopPropagation()
        press(event)
    }
    knob

  private def plus(name: String, label: String, x: Double, y: Double)(
      run: () => Unit
  ): dom.HTMLElement =
    val button = knob(name, label, x, y, "pointer")(_ => ())
    button.textContent = "+"
    button.style.borderRadius = "50%"
    layer.listen[dom.MouseEvent](button, "click", capture = false) { event =>
      event.preventDefault()
      run()
      layer.redraw()
    }
    button

  // ---------------------------------------------------------------------------------------------
  // Dragging
  // ---------------------------------------------------------------------------------------------

  private def begin(table: NodeId, grip: Grip, event: dom.MouseEvent): Unit =
    val ghost = layer.element()
    ghost.setAttribute("data-ember-table-ghost", "")
    ghost.style.position = "fixed"
    ghost.style.display = "none"
    ghost.style.pointerEvents = "none"
    ghost.style.boxSizing = "border-box"
    layer.root.appendChild(ghost)
    dragging = Some(Drag(table, grip, event.clientX, event.clientY, ghost))

  layer.listen[dom.MouseEvent](layer.owner, "mousemove", capture = true) { event =>
    dragging.foreach { drag =>
      event.preventDefault()
      if math.abs(event.clientX - drag.startX) + math.abs(event.clientY - drag.startY) >= 3 then
        drag.moved = true
      if drag.moved then show(drag, event)
    }
  }

  private def show(drag: Drag, event: dom.MouseEvent): Unit =
    val ghost = drag.ghost
    ghost.style.display = ""
    bounds(drag.table).foreach { (left, top, right, bottom) =>
      drag.grip match
        case Grip.Move =>
          // Where the table goes: a line before the block under the pointer.
          val line = target(event).map(_._2).getOrElse(event.clientY)
          ghost.style.left = s"${left}px"
          ghost.style.top = s"${line - 1}px"
          ghost.style.width = s"${right - left}px"
          ghost.style.height = "0"
          ghost.style.borderTop = s"2px solid $Accent"
        case Grip.Resize =>
          ghost.style.left = s"${left}px"
          ghost.style.top = s"${top}px"
          ghost.style.width = s"${math.max(8.0, right - left + event.clientX - drag.startX)}px"
          ghost.style.height = s"${math.max(8.0, bottom - top + event.clientY - drag.startY)}px"
          ghost.style.border = s"1px dashed $Accent"
        case Grip.Row(_, _) =>
          ghost.style.left = s"${left}px"
          ghost.style.top = s"${event.clientY}px"
          ghost.style.width = s"${right - left}px"
          ghost.style.height = "0"
          ghost.style.borderTop = s"1px dashed $Accent"
    }

  // The block of the body a table dropped at the pointer goes before, and the line it shows at:
  // before the block under the pointer when the pointer is in its upper half, else after it.
  private def target(event: dom.MouseEvent): Option[(Option[NodeId], Double)] =
    val document = layer.session.document
    val root     = document.rootId
    for
      hit     <- Option(layer.owner.elementFromPoint(event.clientX, event.clientY))
      (id, _) <- layer.nodeOf(hit)
      block <- (id +: document.ancestorsOf(id)).find(node => document.parentOf(node).contains(root))
      shown <- layer.elementsOf(block).headOption
    yield
      val box      = shown.getBoundingClientRect()
      val children = document.childrenOf(root)
      if event.clientY < (box.top + box.bottom) / 2 then (Some(block), box.top)
      else (children.lift(children.indexOf(block) + 1), box.bottom)

  layer.listen[dom.MouseEvent](layer.owner, "mouseup", capture = true) { event =>
    dragging.foreach { drag =>
      event.preventDefault()
      dragging = None
      if drag.ghost.parentNode != null then drag.ghost.parentNode.removeChild(drag.ghost)
      finish(drag, event)
      layer.redraw()
    }
  }

  private def finish(drag: Drag, event: dom.MouseEvent): Unit =
    val zoom = layer.zoom
    val dx   = (event.clientX - drag.startX) / zoom
    val dy   = (event.clientY - drag.startY) / zoom
    drag.grip match
      case Grip.Move =>
        if !drag.moved then layer.told(layer.tables.select(drag.table))
        else target(event).foreach((before, _) => layer.told(layer.tables.move(drag.table, before)))
      case Grip.Row(row, height) =>
        if drag.moved then layer.told(layer.tables.rowHeight(drag.table, row, height + dy))
      case Grip.Resize =>
        if drag.moved then
          Tables.grid(layer.session.document, drag.table).foreach { grid =>
            val widths =
              columnEdges(grid).sliding(2).collect { case Seq(a, b) => (b - a) / zoom }.toVector
            val heights = rows(drag.table, grid).map(_._2.height / zoom)
            layer.told(
              layer.tables.resize(drag.table, widths, widths.sum + dx, heights, heights.sum + dy)
            )
          }

  def dispose(): Unit =
    dragging.foreach(drag =>
      if drag.ghost.parentNode != null then drag.ghost.parentNode.removeChild(drag.ghost)
    )
    dragging = None
    drawn.foreach(old => if old.parentNode != null then old.parentNode.removeChild(old))
    drawn = Vector.empty
    layer.surface.asInstanceOf[dom.HTMLElement].style.cursor = ""

private[browserhandles] object TableHandles:

  /** How far from a table the pointer still shows its handles, in pixels. */
  val Reach: Double = 28

  /** How near a row's lower edge the pointer grabs it. */
  val Edge: Double = 3

  /** How near an edge between rows or columns its "+" shows. */
  val Near: Double = 6

  /** The size of the move handle and of a "+". */
  val Grip: Double = 14
