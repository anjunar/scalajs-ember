package ember.editor.table

import ember.editor.core.*
import ember.editor.richtext.*

/** Merged areas under the table commands (docs/WORD-LEVEL-PLAN.md, 5.5 and D-WL10): merge, split,
  * and what inserting and deleting rows and columns does to the areas they cut.
  *
  * ==Merge and split are format changes==
  *
  * Covered cells keep the grid rectangular, so merging a rectangle gives its first cell the spans
  * and marks every other cell covered; their content goes to the first cell, one cell after the
  * other, as Word moves it. Splitting takes the spans away and shows the covered cells again,
  * empty: Word's "Split Cells" with the numbers it proposes for a merged cell (D-WL49).
  *
  * ==Rows and columns through an area==
  *
  * A row inserted inside a vertically merged area belongs to it: the area grows by the row, and the
  * new cells under it are covered. A deleted row shrinks every area it cuts; where it takes the
  * first row of an area that goes on below, the first row after the cut inherits the area, its
  * content and its formatting. Columns do the same across.
  */
private[table] object TableSpans:

  // -----------------------------------------------------------------------------------------
  // Formats
  // -----------------------------------------------------------------------------------------

  private val spanIds = Vector(ColumnSpan.propertyId, RowSpan.propertyId, CoveredType.propertyId)

  private def plain(format: FormatSet): FormatSet = spanIds.foldLeft(format)(_ - _)

  /** The cell as the first cell of an area of `rows` by `columns`; one by one is no area. */
  def spanning(cell: TableCellNode, rows: Int, columns: Int): TableCellNode =
    val across =
      if columns > 1 then plain(cell.format) + ColumnSpan(columns) else plain(cell.format)
    cell.withFormat(if rows > 1 then across + RowSpan(rows) else across)

  def covered(cell: TableCellNode): TableCellNode = cell.withFormat(plain(cell.format) + Covered)

  def uncovered(cell: TableCellNode): TableCellNode =
    cell.withFormat(cell.format - CoveredType.propertyId)

  /** Replaces a cell with a change of its current state: a cell read from an older grid may have
    * lost or gained children since.
    */
  private def change(scope: TransformScope, cell: NodeId)(
      update: TableCellNode => TableCellNode
  ): Unit =
    scope.document.node(cell).collect { case value: TableCellNode => value }.foreach { current =>
      val updated = update(current)
      if updated != current then scope.replace(cell, updated): Unit
    }

  /** A cell with nothing in it but an empty paragraph: what merging leaves out. */
  private def isEmpty(document: DocumentRead, cell: NodeId): Boolean =
    document.childrenOf(cell) match
      case Vector()     => true
      case Vector(only) =>
        document.node(only).exists(_.isInstanceOf[ParagraphNode]) &&
        document
          .childrenOf(only)
          .forall(child =>
            document.node(child).exists {
              case text: TextNode => text.text.isEmpty
              case _              => false
            }
          )
      case _ => false

  /** Moves the content of one cell to the end of another. */
  private def moveContent(scope: TransformScope, from: NodeId, to: NodeId): Unit =
    scope.document.childrenOf(from).foreach { child =>
      scope.move(child, to, scope.document.childrenOf(to).length): Unit
    }

  // -----------------------------------------------------------------------------------------
  // Merge and split
  // -----------------------------------------------------------------------------------------

  /** Merges the cells of a cell selection; `Pass` for anything that is not two cells or more. */
  def merge(scope: TransformScope): CommandResult =
    scope.selection match
      case Some(selection: TableSelection) =>
        val found = Tables
          .grid(scope.document, selection.table)
          .flatMap(grid => grid.span(selection.anchor, selection.focus).map(grid -> _))
        found match
          case Some((grid, (rows, columns))) if rows.length > 1 || columns.length > 1 =>
            val origin = grid.cellAt(rows.start, columns.start).get.id
            val others = for
              row    <- rows.toVector
              column <- columns.toVector
              if (row, column) != (rows.start, columns.start)
              cell <- grid.cellAt(row, column)
            yield cell.id
            val filled = others.filterNot(isEmpty(scope.document, _))
            if filled.nonEmpty && isEmpty(scope.document, origin) then
              scope.document.childrenOf(origin).foreach(child => scope.remove(child): Unit)
            filled.foreach(moveContent(scope, _, origin))
            others.foreach(change(scope, _)(covered))
            change(scope, origin)(spanning(_, rows.length, columns.length))
            scope.select(RangeSelection.caret(Tables.endOf(scope.document, origin))): Unit
            CommandResult.Handled
          case _ => CommandResult.Pass
      case _ => CommandResult.Pass

  /** Splits the merged areas at the caret or in a cell selection; `Pass` where nothing is merged.
    */
  def split(scope: TransformScope): CommandResult =
    Tables.coveredAt(scope.document, scope.selection) match
      case None                           => CommandResult.Pass
      case Some((context, rows, columns)) =>
        val grid   = context.grid
        val inside = grid.areas.filter { case ((top, left), _) =>
          rows.contains(top) && columns.contains(left)
        }
        if inside.isEmpty then CommandResult.Pass
        else
          inside.foreach { case ((top, left), (down, across)) =>
            for
              row    <- top until top + down
              column <- left until left + across
              cell   <- grid.cellAt(row, column)
            do
              change(scope, cell.id)(value =>
                if (row, column) == (top, left) then spanning(value, 1, 1) else uncovered(value)
              )
          }
          CommandResult.Handled

  // -----------------------------------------------------------------------------------------
  // Rows and columns
  // -----------------------------------------------------------------------------------------

  /** After a row was inserted at `at`: the areas of `before` it cuts through grow by it. */
  def rowInserted(scope: TransformScope, before: TableGrid, at: Int): Unit =
    val crossing = before.areas.filter { case ((top, _), (down, _)) => top < at && at < top + down }
    if crossing.nonEmpty then
      Tables.grid(scope.document, before.table.id).foreach { after =>
        crossing.foreach { case ((top, left), (down, across)) =>
          after
            .cellAt(top, left)
            .foreach(origin => change(scope, origin.id)(spanning(_, down + 1, across)))
          (left until left + across).foreach(column =>
            after.cellAt(at, column).foreach(cell => change(scope, cell.id)(covered))
          )
        }
      }

  /** After a column was inserted at `at`: the areas of `before` it cuts through grow by it. */
  def columnInserted(scope: TransformScope, before: TableGrid, at: Int): Unit =
    val crossing = before.areas.filter { case ((_, left), (_, across)) =>
      left < at && at < left + across
    }
    if crossing.nonEmpty then
      Tables.grid(scope.document, before.table.id).foreach { after =>
        crossing.foreach { case ((top, left), (down, across)) =>
          after
            .cellAt(top, left)
            .foreach(origin => change(scope, origin.id)(spanning(_, down, across + 1)))
          (top until top + down)
            .foreach(row => after.cellAt(row, at).foreach(cell => change(scope, cell.id)(covered)))
        }
      }

  /** Before the rows `cut` go: every area they cut shrinks, and an area whose first row goes is
    * inherited by the first row after the cut.
    */
  def rowsDeleting(scope: TransformScope, grid: TableGrid, cut: Range): Unit =
    grid.areas.foreach { case ((top, left), (down, across)) =>
      val overlap = (math.max(top, cut.start) to math.min(top + down - 1, cut.last)).length
      if overlap > 0 && overlap < down then
        val origin = grid.cellAt(top, left).get
        if cut.contains(top) then
          grid.cellAt(cut.last + 1, left).foreach { heir =>
            inherit(scope, origin, heir.id)
            change(scope, heir.id)(spanning(_, down - overlap, across))
          }
        else change(scope, origin.id)(spanning(_, down - overlap, across))
    }

  /** Before the columns `cut` go; see [[rowsDeleting]]. */
  def columnsDeleting(scope: TransformScope, grid: TableGrid, cut: Range): Unit =
    grid.areas.foreach { case ((top, left), (down, across)) =>
      val overlap = (math.max(left, cut.start) to math.min(left + across - 1, cut.last)).length
      if overlap > 0 && overlap < across then
        val origin = grid.cellAt(top, left).get
        if cut.contains(left) then
          grid.cellAt(top, cut.last + 1).foreach { heir =>
            inherit(scope, origin, heir.id)
            change(scope, heir.id)(spanning(_, down, across - overlap))
          }
        else change(scope, origin.id)(spanning(_, down, across - overlap))
    }

  /** The heir of an area takes the first cell's content and formatting. */
  private def inherit(scope: TransformScope, origin: TableCellNode, heir: NodeId): Unit =
    scope.document.childrenOf(heir).foreach(child => scope.remove(child): Unit)
    moveContent(scope, origin.id, heir)
    change(scope, heir)(_.withFormat(origin.format))
