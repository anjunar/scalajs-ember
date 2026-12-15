package ember.editor.browsersupport

import ember.editor.core.*
import ember.editor.table.*
import org.scalajs.dom

import scala.scalajs.js

/** Dragging a table's column edge in the browser (docs/WORD-LEVEL-PLAN.md, 5.5, WL3).
  *
  * Near the start or end edge of a cell the pointer becomes a resize cursor. A drag moves the edge,
  * shown as a line over the page, and its end sets the table's column widths in one step
  * ([[TableFormatCommands.SetColumnWidths]]): the column before the edge grows by what the one
  * after it loses, the last column alone makes the table wider ([[TableResize.moved]]). The widths
  * it starts from are the table's own where it states them, else those drawn.
  *
  * Nothing inside the editor's DOM is written: the line is an element of the page's body, and the
  * cursor a style of the host.
  */
final class TableColumnResize private (session: EditorSession, host: dom.HTMLElement):

  private final case class Drag(
      table: NodeId,
      edge: Int,
      widths: Vector[Double],
      from: Double,
      guide: dom.HTMLElement
  )

  private var dragging: Option[Drag] = None
  private var listeners              = Vector.empty[() => Unit]
  private var disposedFlag           = false

  def isDisposed: Boolean = disposedFlag

  private def listen(target: dom.EventTarget, name: String, capture: Boolean)(
      handler: dom.MouseEvent => Unit
  ): Unit =
    val function: js.Function1[dom.Event, Unit] = event =>
      handler(event.asInstanceOf[dom.MouseEvent])
    target.addEventListener(name, function, capture)
    listeners :+= (() => target.removeEventListener(name, function, capture))

  private def attach(): Unit =
    listen(host, "mousemove", capture = false) { event =>
      if dragging.isEmpty then
        val near = grabbed(event).isDefined
        val want = if near then "col-resize" else ""
        if host.style.cursor != want then host.style.cursor = want
    }
    listen(host, "mousedown", capture = true) { event =>
      if event.button == 0 then
        grabbed(event).foreach { (table, edge, widths, element) =>
          event.preventDefault()
          event.stopPropagation()
          start(table, edge, widths, element, event.clientX)
        }
    }
    val owner = host.ownerDocument
    listen(owner, "mousemove", capture = true) { event =>
      dragging.foreach { drag =>
        event.preventDefault()
        val moved = TableResize.moved(drag.widths, drag.edge, event.clientX - drag.from)
        val shift = moved(drag.edge) - drag.widths(drag.edge)
        drag.guide.style.transform = s"translateX(${shift}px)"
      }
    }
    listen(owner, "mouseup", capture = true) { event =>
      dragging.foreach { drag =>
        event.preventDefault()
        finish(drag, event.clientX)
      }
    }

  /** The table, the edge, the widths and the cell's element under a pointer near a cell's edge. */
  private def grabbed(
      event: dom.MouseEvent
  ): Option[(NodeId, Int, Vector[Double], dom.Element)] =
    event.target match
      case element: dom.Element =>
        Option(element.closest("td[data-ember-node],th[data-ember-node]"))
          .filter(host.contains)
          .flatMap { cell =>
            val box      = cell.getBoundingClientRect()
            val atEnd    = math.abs(event.clientX - box.right) <= TableColumnResize.Reach
            val atStart  = math.abs(event.clientX - box.left) <= TableColumnResize.Reach
            val id       = NodeId(cell.getAttribute("data-ember-node"))
            val document = session.document
            if !atEnd && !atStart then None
            else
              for
                table <- Tables.tableOfCell(document, id)
                grid  <- Tables.grid(document, table)
                edge  <- TableResize.edgeOf(grid, id, atEnd)
              yield (table, edge, widths(grid), cell)
          }
      case _ => None

  /** The widths of a table's columns in pixels: its own, else those its cells are drawn with. */
  private def widths(grid: TableGrid): Vector[Double] =
    TableResize.stated(grid).getOrElse {
      val drawn = (0 until grid.columns).map { column =>
        (0 until grid.rowCount).iterator
          .flatMap(row =>
            grid.cellAt(row, column).filter(_ => grid.extentOf(row, column)._2.size == 1)
          )
          .filterNot(_.covered)
          .flatMap(cell => Option(host.querySelector(TableColumnResize.selector(cell.id))))
          .map(_.getBoundingClientRect().width)
          .nextOption()
      }
      val known = drawn.flatten
      val share = if known.isEmpty then 96.0 else known.sum / known.size
      drawn.map(_.getOrElse(share)).toVector
    }

  private def start(
      table: NodeId,
      edge: Int,
      widths: Vector[Double],
      cell: dom.Element,
      x: Double
  ): Unit =
    val owner  = host.ownerDocument
    val line   = owner.createElement("div").asInstanceOf[dom.HTMLElement]
    val frame  = Option(cell.closest("table")).getOrElse(cell).getBoundingClientRect()
    val window = owner.defaultView
    line.setAttribute("data-ember-column-guide", "")
    line.style.position = "absolute"
    line.style.left = s"${x + window.scrollX - 0.5}px"
    line.style.top = s"${frame.top + window.scrollY}px"
    line.style.height = s"${frame.height}px"
    line.style.width = "1px"
    line.style.background = "var(--ember-table-resize, #2b579a)"
    line.style.pointerEvents = "none"
    line.style.zIndex = "1000"
    owner.body.appendChild(line)
    dragging = Some(Drag(table, edge, widths, x, line))

  private def finish(drag: Drag, x: Double): Unit =
    dragging = None
    Option(drag.guide.parentNode).foreach(_.removeChild(drag.guide))
    host.style.cursor = ""
    val moved = TableResize.moved(drag.widths, drag.edge, x - drag.from)
    if moved != drag.widths then
      session
        .dispatch(TransactionMeta.labelled("column-width").withHistory(HistoryPolicy.Push))(
          TableFormatCommands.SetColumnWidths,
          (drag.table, TableResize.lengths(moved))
        ): Unit

  def dispose(): Unit =
    if !disposedFlag then
      disposedFlag = true
      dragging.foreach(drag => Option(drag.guide.parentNode).foreach(_.removeChild(drag.guide)))
      dragging = None
      listeners.foreach(_())
      listeners = Vector.empty
      host.style.cursor = ""

object TableColumnResize:

  /** How near an edge, in pixels, the pointer grabs it. */
  val Reach: Double = 4.0

  private def selector(id: NodeId): String =
    s"""[data-ember-node="${id.value.replace("\\", "\\\\").replace("\"", "\\\"")}"]"""

  /** Lets the columns of the tables in `host` be dragged wider and narrower. */
  def attach(session: EditorSession, host: dom.HTMLElement): TableColumnResize =
    val created = new TableColumnResize(session, host)
    created.attach()
    created
