package ember.editor.table

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.richtext.*

/** A table read as a grid.
  *
  * Built from a document and never stored beside it: a stored grid would be a second description of
  * the table, and the first edit would make the two disagree. [[Tables.grid]] keeps the grids of
  * the last document a thread asked about, which no edit changes, as documents are values
  * (F-WL3-15).
  */
final case class TableGrid(
    table: TableNode,
    rows: Vector[TableRowNode],
    cells: Vector[Vector[TableCellNode]]
):

  lazy val columns: Int = cells.map(_.length).maxOption.getOrElse(0)

  def rowCount: Int = rows.length

  /** Row and column of a cell of this table. */
  def positionOf(cell: NodeId): Option[(Int, Int)] = positions.get(cell)

  private lazy val positions: Map[NodeId, (Int, Int)] =
    cells.zipWithIndex
      .flatMap { (row, rowIndex) =>
        row.zipWithIndex.map((cell, column) => cell.id -> (rowIndex, column))
      }
      .reverse
      .toMap // a cell named twice stands where it first stands

  /** The rows marked to repeat as header rows ([[RepeatHeaderRow]]), by index. */
  lazy val headerRows: Set[Int] =
    rows.indices.filter(row => rows(row).format.get(RepeatHeaderRow).exists(_.on)).toSet

  def cellAt(row: Int, column: Int): Option[TableCellNode] =
    cells.lift(row).flatMap(_.lift(column))

  /** Every cell, row by row. */
  def ordered: Vector[TableCellNode] = cells.flatten

  /** The merged areas the covered cells agree with (D-WL10): for the cell at the top left of each,
    * its rows and columns. A cell's span reaches as far as covered cells that no earlier area took
    * stand in its way, row by row and column by column, in reading order; so a span never hides a
    * cell that is not covered, and a covered cell outside every area is shown again.
    */
  def areas: Map[(Int, Int), (Int, Int)] = merged._1

  private def owners: Map[(Int, Int), (Int, Int)] = merged._2

  private lazy val merged: (Map[(Int, Int), (Int, Int)], Map[(Int, Int), (Int, Int)]) =
    val found = scala.collection.mutable.LinkedHashMap.empty[(Int, Int), (Int, Int)]
    val taken = scala.collection.mutable.HashMap.empty[(Int, Int), (Int, Int)]
    def free(row: Int, column: Int) =
      cellAt(row, column).exists(_.covered) && !taken.contains((row, column))
    for
      row    <- cells.indices
      column <- cells(row).indices
    do
      val cell = cells(row)(column)
      if !cell.covered && !taken.contains(
          (row, column)
        ) && (cell.columnSpan > 1 || cell.rowSpan > 1)
      then
        var across = 1
        while across < cell.columnSpan && free(row, column + across) do across += 1
        var down = 1
        while down < cell.rowSpan && (column until column + across).forall(free(row + down, _)) do
          down += 1
        if across > 1 || down > 1 then
          found((row, column)) = (down, across)
          for
            r <- row until row + down
            c <- column until column + across
            if (r, c) != (row, column)
          do taken((r, c)) = (row, column)
    (found.toMap, taken.toMap)

  /** The top left of the merged area that covers a place, the place itself where none does. */
  def originOf(row: Int, column: Int): (Int, Int) =
    owners.getOrElse((row, column), (row, column))

  /** The rows and columns of the area at a place: one by one where nothing is merged. */
  def extentOf(row: Int, column: Int): (Range, Range) =
    val (top, left)    = originOf(row, column)
    val (down, across) = areas.getOrElse((top, left), (1, 1))
    (top until top + down, left until left + across)

  /** The cell shown at a place: the one at the top left of its merged area. */
  def shownAt(row: Int, column: Int): Option[TableCellNode] =
    val (top, left) = originOf(row, column)
    cellAt(top, left)

  /** The rows and columns spanned by two cells, as inclusive ranges, grown until no merged area
    * stands half inside: a rectangle of whole cells, as Word selects one.
    */
  def span(anchor: NodeId, focus: NodeId): Option[(Range, Range)] =
    for
      (anchorRow, anchorColumn) <- positionOf(anchor)
      (focusRow, focusColumn)   <- positionOf(focus)
    yield
      var top    = math.min(anchorRow, focusRow)
      var bottom = math.max(anchorRow, focusRow)
      var left   = math.min(anchorColumn, focusColumn)
      var right  = math.max(anchorColumn, focusColumn)
      var grown  = true
      while grown do
        grown = false
        for
          row    <- top to bottom
          column <- left to right
        do
          val (rows, columns) = extentOf(row, column)
          if rows.start < top || rows.last > bottom || columns.start < left ||
            columns.last > right
          then
            top = math.min(top, rows.start)
            bottom = math.max(bottom, rows.last)
            left = math.min(left, columns.start)
            right = math.max(right, columns.last)
            grown = true
      (top to bottom, left to right)

  /** The cells of the rectangle two cells span, row by row. */
  def rectangle(anchor: NodeId, focus: NodeId): Vector[TableCellNode] =
    span(anchor, focus) match
      case Some((rowRange, columnRange)) =>
        rowRange.toVector.flatMap(row =>
          columnRange.toVector.flatMap(column => cellAt(row, column))
        )
      case None => Vector.empty
