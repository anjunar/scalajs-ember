package ember.editor.fxstandard

import ember.editor.core.*
import ember.editor.fx.*
import ember.editor.table.*
import javafx.event.EventHandler
import javafx.scene.Cursor
import javafx.scene.input.MouseEvent

/** Dragging a table's column edge on JavaFX (docs/WORD-LEVEL-PLAN.md, 5.5, WL3): the twin of the
  * browser's `TableColumnResize`.
  *
  * Near the start or end edge of a cell the pointer becomes a resize cursor. A drag moves the edge,
  * the table's grid showing the widths as they would be, and its end sets the table's column widths
  * in one step ([[TableFormatCommands.SetColumnWidths]], [[TableResize.moved]]). The widths it
  * starts from are the table's own where it states them, else those drawn.
  *
  * The cell under the pointer is found as the caret would be ([[FxPositionMap.hit]]), so a drag
  * starts where a click would land in a cell.
  */
final class FxTableColumnResize private (view: FxDocumentView):

  private final case class Drag(
      table: NodeId,
      edge: Int,
      widths: Vector[Double],
      before: Vector[Double],
      from: Double,
      grid: FxTableGrid
  )

  private val content                = view.content
  private var dragging: Option[Drag] = None
  private var cursor: Option[Cursor] = None
  private var disposedFlag           = false

  def isDisposed: Boolean = disposedFlag

  /** The table, the edge, the widths and the grid under a point of the content near a cell's edge.
    */
  private def grabbed(x: Double, y: Double): Option[(NodeId, Int, Vector[Double], FxTableGrid)] =
    val document = view.session.document
    for
      (location, _) <- view.positions.hit(x, y)
      cell          <- Tables.cellOf(document, location.block)
      bounds        <- view.positions.boundsOf(cell)
      atEnd = math.abs(x - bounds.getMaxX) <= FxTableColumnResize.Reach
      if atEnd || math.abs(x - bounds.getMinX) <= FxTableColumnResize.Reach
      table <- Tables.tableOfCell(document, cell)
      grid  <- Tables.grid(document, table)
      edge  <- TableResize.edgeOf(grid, cell, atEnd)
      shown <- view.viewFor(table).collect { case found: FxTableView => found.grid }
    yield
      val drawn  = shown.drawnWidths
      val widths = TableResize
        .stated(grid)
        .orElse(Option.when(drawn.length == grid.columns)(drawn))
        .getOrElse(Vector.fill(grid.columns)(96.0))
      (table, edge, widths, shown)

  private def local(event: MouseEvent) = content.sceneToLocal(event.getSceneX, event.getSceneY)

  private def show(resize: Boolean): Unit =
    if resize && cursor.isEmpty then
      cursor = Some(content.getCursor)
      content.setCursor(Cursor.H_RESIZE)
    else if !resize then
      cursor.foreach(previous => content.setCursor(previous))
      cursor = None

  private val moved: EventHandler[MouseEvent] = event =>
    if dragging.isEmpty then
      val at = local(event)
      show(grabbed(at.getX, at.getY).isDefined)

  private val pressed: EventHandler[MouseEvent] = event =>
    if event.isPrimaryButtonDown && dragging.isEmpty then
      val at = local(event)
      grabbed(at.getX, at.getY).foreach { (table, edge, widths, grid) =>
        event.consume()
        show(true)
        dragging = Some(Drag(table, edge, widths, grid.columnWidths, at.getX, grid))
      }

  private val dragged: EventHandler[MouseEvent] = event =>
    dragging.foreach { drag =>
      event.consume()
      drag.grid.setColumnWidths(
        TableResize.moved(drag.widths, drag.edge, local(event).getX - drag.from)
      )
    }

  private val released: EventHandler[MouseEvent] = event =>
    dragging.foreach { drag =>
      event.consume()
      dragging = None
      show(false)
      val widths = TableResize.moved(drag.widths, drag.edge, local(event).getX - drag.from)
      val done   =
        widths != drag.widths && view.session
          .dispatch(TransactionMeta.labelled("column-width").withHistory(HistoryPolicy.Push))(
            TableFormatCommands.SetColumnWidths,
            (drag.table, TableResize.lengths(widths))
          )
          .exists(_.wasHandled)
      if !done then drag.grid.setColumnWidths(drag.before)
    }

  private def attach(): Unit =
    content.addEventFilter(MouseEvent.MOUSE_MOVED, moved)
    content.addEventFilter(MouseEvent.MOUSE_PRESSED, pressed)
    content.addEventFilter(MouseEvent.MOUSE_DRAGGED, dragged)
    content.addEventFilter(MouseEvent.MOUSE_RELEASED, released)

  def dispose(): Unit =
    if !disposedFlag then
      disposedFlag = true
      content.removeEventFilter(MouseEvent.MOUSE_MOVED, moved)
      content.removeEventFilter(MouseEvent.MOUSE_PRESSED, pressed)
      content.removeEventFilter(MouseEvent.MOUSE_DRAGGED, dragged)
      content.removeEventFilter(MouseEvent.MOUSE_RELEASED, released)
      dragging.foreach(drag => drag.grid.setColumnWidths(drag.before))
      dragging = None
      show(false)

object FxTableColumnResize:

  /** How near an edge, in pixels, the pointer grabs it. */
  val Reach: Double = 4.0

  /** Lets the columns of the tables in a view be dragged wider and narrower. */
  def attach(view: FxDocumentView): FxTableColumnResize =
    val created = new FxTableColumnResize(view)
    created.attach()
    created
