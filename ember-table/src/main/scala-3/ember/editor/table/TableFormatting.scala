package ember.editor.table

import ember.editor.core.*
import ember.editor.format.*

/** Where a block stands in a table, for the resolver (docs/WORD-LEVEL-PLAN.md, 5.3.5 and 5.5): the
  * table module's [[TablePlaceLocator]]. A block in a cell, or the cell itself, stands at the
  * cell's row and column of the grid, under the style and the style options of its table; rows
  * marked to repeat as header rows are formatted as the first row.
  */
object TablePlaces extends TablePlaceLocator:

  def placeOf(document: DocumentRead, block: NodeId): Option[TablePlace] =
    for
      cell    <- Tables.cellOf(document, block)
      context <- Tables.contextOfCell(document, cell)
    yield
      val grid   = context.grid
      val format = grid.table.format
      TablePlace(
        grid.rowCount,
        grid.columns,
        context.row,
        context.column,
        format.get(TableStyle).map(_.style),
        format.get(TableStyleOptions).map(_.look),
        grid.rows.zipWithIndex.collect {
          case (row, index) if row.format.get(RepeatHeaderRow).exists(_.on) => index
        }.toSet
      )

/** What a format change of a table applies to. */
enum TablePart:
  /** The table at the selection. */
  case Table

  /** The rows a selection covers. */
  case Rows

  /** The cells a selection covers: the shown cells of its rectangle. */
  case Cells

/** A format change of a part of a table: the properties to set and the ones to take away.
  *
  * @param clear
  *   properties to take away; `set` wins where both name one
  */
final case class TableFormatChange(
    part: TablePart,
    set: FormatSet = FormatSet.empty,
    clear: Set[PropertyId] = Set.empty
)

/** The commands of the table formatting (5.5). Values, not names (§12). */
object TableFormatCommands:

  /** Sets and clears properties of the table, the rows or the cells at the selection. */
  val FormatTable: EditorCommand[TableFormatChange] =
    EditorCommand.of[TableFormatChange]("table.format")

  /** The table style of the table at the selection; `None` for the default one. */
  val SetTableStyle: EditorCommand[Option[StyleId]] =
    EditorCommand.of[Option[StyleId]]("table.set-style")

  /** The widths of a table's columns: what dragging a column's edge writes. */
  val SetColumnWidths: EditorCommand[(NodeId, Vector[Length])] =
    EditorCommand.of[(NodeId, Vector[Length])]("table.set-column-widths")

/** The table formatting as an extension: the commands above, for a profile with `ember-format` (the
  * Word profile). The properties are `ember-format`'s, contributed by its `FormatExtension`.
  *
  * Column widths follow the columns: a column inserted next to one with a width shares it, and a
  * deleted column takes its width with it (D-WL50). [[TableEditing]] does this for every profile,
  * since a table of another profile has no widths to keep.
  */
final class TableFormatExtension extends Extension:

  val id: ExtensionId = ExtensionId("ember.table.format")

  override val dependsOn: Vector[ExtensionId] = Vector(ExtensionId("ember.table"))

  override def contribute: ExtensionContributions =
    ExtensionContributions(
      fields = Vector(TableLooksIndex),
      commands = Vector(
        CommandRegistration(TableFormatCommands.FormatTable)(TableFormatting.format),
        CommandRegistration(TableFormatCommands.SetTableStyle) { (scope, style) =>
          TableFormatting.format(
            scope,
            style.fold(TableFormatChange(TablePart.Table, clear = Set(TableStyle.propertyId)))(
              value => TableFormatChange(TablePart.Table, FormatSet.of(TableStyle(value)))
            )
          )
        },
        CommandRegistration(TableFormatCommands.SetColumnWidths) { (scope, payload) =>
          TableFormatting.columnWidths(scope, payload._1, payload._2)
        }
      )
    )

private[table] object TableFormatting:

  private def changed(format: FormatSet, change: TableFormatChange): FormatSet =
    change.set.properties.foldLeft(change.clear.foldLeft(format)(_ - _))(_ + _)

  def format(scope: TransformScope, change: TableFormatChange): CommandResult =
    Tables.coveredAt(scope.document, scope.selection) match
      case None                           => CommandResult.Pass
      case Some((context, rows, columns)) =>
        val grid    = context.grid
        val targets = change.part match
          case TablePart.Table => Vector(grid.table.id)
          case TablePart.Rows  => rows.toVector.flatMap(grid.rows.lift).map(_.id)
          case TablePart.Cells =>
            (for
              row    <- rows.toVector
              column <- columns.toVector
              cell   <- grid.cellAt(row, column)
              if !cell.covered
            yield cell.id).distinct
        targets.foreach { id =>
          scope.document.node(id).foreach {
            case table: TableNode =>
              val next = changed(table.format, change)
              if next != table.format then scope.replace(id, table.withFormat(next)): Unit
            case row: TableRowNode =>
              val next = changed(row.format, change)
              if next != row.format then scope.replace(id, row.withFormat(next)): Unit
            case cell: TableCellNode =>
              val next = changed(cell.format, change)
              if next != cell.format then scope.replace(id, cell.withFormat(next)): Unit
            case _ => ()
          }
        }
        CommandResult.Handled

  def columnWidths(scope: TransformScope, table: NodeId, widths: Vector[Length]): CommandResult =
    scope.document.node(table) match
      case Some(node: TableNode) if widths.nonEmpty && widths.forall(!_.isNegative) =>
        val next = node.format + ColumnWidths(widths)
        if next != node.format then scope.replace(table, node.withFormat(next)): Unit
        CommandResult.Handled
      case _ => CommandResult.Pass

  /** The widths after a column was inserted at `at`, next to `beside`: the two share its width. */
  def inserted(table: TableNode, at: Int, beside: Int): Option[TableNode] =
    table.format.get(ColumnWidths).map(_.widths).filter(_.isDefinedAt(beside)).map { widths =>
      val half     = Length.emu(widths(beside).toEmu / 2)
      val rest     = widths(beside) - half
      val adjusted = widths.updated(beside, rest)
      val next     = adjusted.patch(math.min(at, adjusted.length), Vector(half), 0)
      table.withFormat(table.format + ColumnWidths(next))
    }

  /** The widths after the columns `cut` went. */
  def deleted(table: TableNode, cut: Range): Option[TableNode] =
    table.format.get(ColumnWidths).map(_.widths).map { widths =>
      val kept = widths.zipWithIndex.collect {
        case (width, index) if !cut.contains(index) => width
      }
      table.withFormat(
        if kept.isEmpty then table.format - ColumnWidths.propertyId
        else table.format + ColumnWidths(kept)
      )
    }

/** What a table looks like as a whole, and the nodes that show it: see [[TableLooksIndex]]. */
final case class TableShape(
    format: FormatSet,
    styles: Vector[StyleNode],
    rows: Vector[FormatSet],
    cells: Vector[Vector[NodeId]],
    areas: Map[(Int, Int), (Int, Int)],
    members: Set[NodeId]
):

  /** Whether the two shapes would draw the table's nodes the same. */
  def looksLike(other: TableShape): Boolean =
    format == other.format && styles == other.styles && rows == other.rows &&
      cells == other.cells && areas == other.areas

/** Which nodes of a table look different when the table changes elsewhere (docs/WORD-LEVEL-PLAN.md,
  * 5.5, [[Commit.invalidated]]). A cell's borders depend on the edges of the table it meets, a
  * paragraph's look on the region of the table style it stands in, and both on the table's own
  * format and style: a row inserted at the top moves every band, and the change set names only the
  * new row. When a table's shape changes, every node in it is drawn again.
  *
  * The shape holds the table's format, its style with what it is based on, the rows' formats, the
  * grid of cell ids and the merged areas; typing in a cell changes none of them.
  */
object TableLooksIndex extends DerivedIndex[Map[NodeId, TableShape]]:

  val name: String = "ember.table.looks"

  val initial: Map[NodeId, TableShape] = Map.empty

  def compute(document: DocumentRead): Map[NodeId, TableShape] =
    val sheet = StyleSheet.of(document)
    document
      .subtreeOf(document.rootId)
      .flatMap(document.node)
      .collect { case table: TableNode =>
        table.id -> shapeOf(document, table.id, sheet)
      }
      .collect { case (id, Some(shape)) => id -> shape }
      .toMap

  private def shapeOf(
      document: DocumentRead,
      table: NodeId,
      sheet: StyleSheet
  ): Option[TableShape] =
    Tables.grid(document, table).map { grid =>
      val named  = grid.table.format.get(TableStyle).map(_.style)
      val styles = named
        .flatMap(sheet.style)
        .orElse(sheet.default(StyleKind.Table))
        .fold(Vector.empty[StyleNode]) { style =>
          Iterator
            .iterate(Option(style))(_.flatMap(_.basedOn).flatMap(sheet.style))
            .takeWhile(_.isDefined)
            .flatten
            .take(16)
            .toVector
        }
      TableShape(
        grid.table.format,
        styles,
        grid.rows.map(_.format),
        grid.cells.map(_.map(_.id)),
        grid.areas,
        document.subtreeOf(table).toSet
      )
    }

  override def update(
      previous: Map[NodeId, TableShape],
      document: DocumentRead,
      changes: ChangeSet
  ): Map[NodeId, TableShape] =
    val sheetChanged = (changes.created.iterator ++ changes.updated ++ changes.removed ++
      changes.moved ++ changes.childListChanged).exists(id =>
      id == StyleSheetNode.fixedId || StyleNode.styleIdOf(id).isDefined
    )
    if changes.documentReplaced || sheetChanged then compute(document)
    else
      // The tables of every changed table, row or cell, and of every child list of one.
      val touched = (changes.created.iterator ++ changes.updated ++ changes.moved ++
        changes.childListChanged).flatMap { id =>
        document.node(id) match
          case Some(_: TableNode)     => Iterator.single(id)
          case Some(_: TableRowNode)  => document.parentOf(id).iterator
          case Some(_: TableCellNode) => Tables.tableOfCell(document, id).iterator
          case _                      => Iterator.empty
      }.toSet
      val gone =
        previous.keySet.filterNot(id => document.node(id).exists(_.isInstanceOf[TableNode]))
      if touched.isEmpty && gone.isEmpty && changes.created.isEmpty then previous
      else
        lazy val sheet = StyleSheet.of(document)
        // A table created inside another change, a pasted one for one, is found by its id.
        val created = changes.created.iterator
          .filter(id => document.node(id).exists(_.isInstanceOf[TableNode]))
          .toSet
        var next = previous -- gone
        (touched ++ created).foreach { table =>
          shapeOf(document, table, sheet) match
            case Some(shape) =>
              if !next.get(table).contains(shape) then next = next.updated(table, shape)
            case None => next = next - table
        }
        if next == previous then previous else next

  def invalidated(
      before: Map[NodeId, TableShape],
      after: Map[NodeId, TableShape]
  ): Set[NodeId] =
    if before eq after then Set.empty
    else
      (before.keySet ++ after.keySet).flatMap { table =>
        (before.get(table), after.get(table)) match
          case (Some(was), Some(now)) if was.looksLike(now) => Set.empty[NodeId]
          case (was, now)                                   =>
            was.fold(Set.empty[NodeId])(_.members) ++ now.fold(Set.empty)(_.members)
      }

/** A column's edge dragged (docs/WORD-LEVEL-PLAN.md, 5.5): what both platforms' drags share. */
object TableResize:

  /** The narrowest a column gets by a drag, in pixels. */
  val Minimum: Double = 12.0

  /** The edge a pointer grabs at a cell: the end of the cell's area, or the end of the column
    * before it at its start; none at the table's start.
    */
  def edgeOf(grid: TableGrid, cell: NodeId, atEnd: Boolean): Option[Int] =
    grid.positionOf(cell).flatMap { (row, column) =>
      val (_, columns) = grid.extentOf(row, column)
      if atEnd then Some(columns.last) else Option.when(columns.start > 0)(columns.start - 1)
    }

  /** The widths after the end of column `edge` moved by `delta`: the column grows by what the one
    * after it loses, neither narrower than `minimum`; the last column alone makes the table wider
    * or narrower.
    */
  def moved(
      widths: Vector[Double],
      edge: Int,
      delta: Double,
      minimum: Double = Minimum
  ): Vector[Double] =
    if edge < 0 || edge >= widths.length then widths
    else if edge == widths.length - 1 then
      widths.updated(edge, math.max(minimum, widths(edge) + delta))
    else
      val pair = widths(edge) + widths(edge + 1)
      val left = math.max(minimum, math.min(widths(edge) + delta, pair - minimum))
      widths.updated(edge, left).updated(edge + 1, pair - left)

  /** The widths a table states, in pixels, where it states one for every column. */
  def stated(grid: TableGrid): Option[Vector[Double]] =
    grid.table.format
      .get(ColumnWidths)
      .map(_.widths)
      .filter(_.length >= grid.columns)
      .map(_.take(grid.columns).map(length => length.toEmu.toDouble / Length.PerPixel))

  /** Pixel widths as lengths, to the nearest unit. */
  def lengths(pixels: Vector[Double]): Vector[Length] =
    pixels.map(px => Length.ofUnits(px, Length.PerPixel).getOrElse(Length.zero))
