package ember.editor.handles

import ember.editor.clipboard.{ClipboardCommands, FragmentMove}
import ember.editor.core.*
import ember.editor.format.{HeightRule, RowHeight}
import ember.editor.table.*

/** The gestures on a table as edits of the document (WL11): the height of a row, the size of the
  * whole table, moving it, selecting it, a row or a column inserted at an edge. Each is one
  * transaction with one step of history, through the table's own commands, so that the review sees
  * them as it sees the same command from a menu (D-WL270, D-WL272).
  */
final class TableEdits(session: EditorSession):

  /** The table the selection stands in: its caret's or its cells'. */
  def current: Option[NodeId] =
    Tables.contextAt(session.document, session.selection).map(_.grid.table.id)

  /** The table with the id `id`, as a grid. */
  def grid(id: NodeId): Option[TableGrid] = Tables.grid(session.document, id)

  /** Selects every cell of the table `id`: what a click on its move handle does. */
  def select(id: NodeId): Either[EditorError, Unit] =
    grid(id).flatMap(grid => grid.ordered.headOption.zip(grid.ordered.lastOption)) match
      case None                => Left(HandleError(s"There is no table $id."))
      case Some((first, last)) =>
        session
          .update(_.select(TableSelection(id, first.id, last.id)): Unit)
          .map(_ => ())

  // One gesture: a transaction that ends with the selection as it began, where it still holds.
  private def gesture(label: String)(body: Transaction => Unit): Either[EditorError, Unit] =
    val before = session.selection
    session
      .update(PictureEdits.meta(label)) { tx =>
        body(tx)
        if !tx.hasFailed then before.foreach(selection => tx.setSelection(Some(selection)): Unit)
      }
      .map(_ => ())

  // A caret in the first cell of row `row`: where a command for the row looks.
  private def inRow(tx: Transaction, grid: TableGrid, row: Int): Boolean =
    grid.cells.lift(row).flatMap(_.headOption) match
      case None       => false
      case Some(cell) =>
        tx.select(RangeSelection.caret(Tables.startOf(tx.document, cell.id))).isRight

  private def inCell(tx: Transaction, grid: TableGrid, row: Int, column: Int): Boolean =
    grid.shownAt(row, column) match
      case None       => false
      case Some(cell) =>
        tx.select(RangeSelection.caret(Tables.startOf(tx.document, cell.id))).isRight

  private def run[A](tx: Transaction, command: EditorCommand[A], payload: A): Unit =
    if tx.dispatch(command, payload) != CommandResult.Handled then
      tx.reject(HandleError("The table cannot be changed here.")): Unit

  /** Gives row `row` of table `id` the height `pixels` at least: what dragging its lower edge does.
    */
  def rowHeight(id: NodeId, row: Int, pixels: Double): Either[EditorError, Unit] =
    grid(id) match
      case None       => Left(HandleError(s"There is no table $id."))
      case Some(grid) =>
        gesture("table-row-height") { tx =>
          if !inRow(tx, grid, row) then tx.reject(HandleError(s"There is no row $row.")): Unit
          else run(tx, TableFormatCommands.FormatTable, heightOf(pixels))
        }

  private def heightOf(pixels: Double): TableFormatChange =
    val height = Length
      .ofUnits(math.max(1.0, math.round(pixels).toDouble), Length.PerPixel)
      .getOrElse(Length.zero)
    TableFormatChange(TablePart.Rows, set = FormatSet.empty + RowHeight(height, HeightRule.AtLeast))

  /** Resizes table `id` from its lower end corner: its columns, shown `columns` pixels wide, take
    * `width` between them in their ratio; its rows, shown `rows` pixels high, take `height` in
    * theirs, each at least as high. A side that keeps its size is left as it is.
    */
  def resize(
      id: NodeId,
      columns: Vector[Double],
      width: Double,
      rows: Vector[Double],
      height: Double
  ): Either[EditorError, Unit] =
    grid(id) match
      case None       => Left(HandleError(s"There is no table $id."))
      case Some(grid) =>
        val shownWidth  = columns.sum
        val shownHeight = rows.sum
        gesture("table-resize") { tx =>
          if columns.nonEmpty && shownWidth > 0 && math.abs(width - shownWidth) >= 1 then
            val factor = math.max(width, TableEdits.Smallest * columns.length) / shownWidth
            val widths = columns.map(column =>
              Length
                .ofUnits(math.max(TableEdits.Smallest, column * factor), Length.PerPixel)
                .getOrElse(Length.zero)
            )
            run(tx, TableFormatCommands.SetColumnWidths, (id, widths))
          if rows.nonEmpty && shownHeight > 0 && math.abs(height - shownHeight) >= 1 then
            val factor = math.max(height, TableEdits.Smallest * rows.length) / shownHeight
            rows.zipWithIndex.foreach { (shown, row) =>
              if !tx.hasFailed && inRow(tx, grid, row) then
                run(tx, TableFormatCommands.FormatTable, heightOf(shown * factor))
            }
        }

  /** Moves table `id` to before the block `before` of the body, or to its end: what dropping its
    * move handle does. The review cannot record a move; it refuses one while it records.
    */
  def move(id: NodeId, before: Option[NodeId]): Either[EditorError, Unit] =
    val document = session.document
    val root     = document.rootId
    val index    = before
      .flatMap(block => document.indexOfChild(block))
      .getOrElse(document.childrenOf(root).length)
    if before.contains(id) || document.parentOf(id) != Some(root) then
      Left(HandleError("The table cannot be moved there."))
    else
      session
        .update(PictureEdits.meta("table-move")) { tx =>
          val result = tx.dispatch(
            ClipboardCommands.Move,
            FragmentMove(NodeSelection(Set(id)), Point.childrenBefore(root, index))
          )
          if result != CommandResult.Handled then
            tx.reject(HandleError("The table cannot be moved here.")): Unit
        }
        .map(_ => ())

  /** Inserts a row into table `id` beside row `row`: what a row's insert handle does. */
  def insertRow(id: NodeId, row: Int, position: RowPosition): Either[EditorError, Unit] =
    grid(id) match
      case None       => Left(HandleError(s"There is no table $id."))
      case Some(grid) =>
        session
          .update(PictureEdits.meta("insert-row")) { tx =>
            if !inRow(tx, grid, row) then tx.reject(HandleError(s"There is no row $row.")): Unit
            else run(tx, TableCommands.InsertRow, position)
          }
          .map(_ => ())

  /** Inserts a column into table `id` beside column `column`: what a column's insert handle does.
    */
  def insertColumn(id: NodeId, column: Int, position: ColumnPosition): Either[EditorError, Unit] =
    grid(id) match
      case None       => Left(HandleError(s"There is no table $id."))
      case Some(grid) =>
        session
          .update(PictureEdits.meta("insert-column")) { tx =>
            if !inCell(tx, grid, 0, column) then
              tx.reject(HandleError(s"There is no column $column.")): Unit
            else run(tx, TableCommands.InsertColumn, position)
          }
          .map(_ => ())

object TableEdits:

  /** The narrowest a column and the lowest a row get from a handle, in pixels. */
  val Smallest: Double = 8
