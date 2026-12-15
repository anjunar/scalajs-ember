package ember.editor.format

import ember.editor.core.*

// The table vocabulary of the Word profile (docs/WORD-LEVEL-PLAN.md, 5.5): what a table, a row and
// a cell carry beyond the spans of `ember-table`. The table module reads them through
// `TablePlaces` and the views; nothing here knows the table's nodes, so a property is not refused
// on another node, as the cell properties before them.

// -------------------------------------------------------------------------------------------
// The table
// -------------------------------------------------------------------------------------------

/** The table style a table names (`w:tblStyle`). Structure, like [[ParagraphStyle]]: the resolver
  * follows it. Without one the table uses the default table style.
  */
final case class TableStyle(style: StyleId) extends FormatProperty with HeadReference:
  def propertyId: PropertyId = TableStyle.propertyId

  def headNodes: Set[NodeId] = Set(StyleNode.nodeIdOf(style))

object TableStyle extends FormatPropertyType[TableStyle]("ember.format.table-style/1")

/** Which regions of its style a table switches on (`w:tblLook`): Word's "Table Style Options". */
final case class TableStyleOptions(look: TableLook) extends FormatProperty:
  def propertyId: PropertyId = TableStyleOptions.propertyId

object TableStyleOptions
    extends FormatPropertyType[TableStyleOptions]("ember.format.table-style-options/1")

/** A width as a table or a cell prefers it (`ST_TblWidth`): automatic, a length, or a percentage of
  * what holds it.
  */
enum TableMeasure:
  case Auto
  case Fixed(length: Length)
  case Percent(percent: Double)

/** The width a table prefers (`w:tblW`). Without it the table is as wide as its columns. */
final case class TableWidth(width: TableMeasure) extends FormatProperty:
  width match
    case TableMeasure.Fixed(length)                   => nonNegative(length, "The width of a table")
    case TableMeasure.Percent(p) if p < 0 || p > 1000 =>
      throw EditorContractViolation(s"A table is 0 to 1000 % wide: $p")
    case _ => ()

  def propertyId: PropertyId = TableWidth.propertyId

object TableWidth extends FormatPropertyType[TableWidth]("ember.format.table-width/1")

/** Where a table that is narrower than its column sits (`w:jc` of a table). */
enum TableAlign:
  case Start, Center, End

final case class TableAlignment(align: TableAlign) extends FormatProperty:
  def propertyId: PropertyId = TableAlignment.propertyId

object TableAlignment extends FormatPropertyType[TableAlignment]("ember.format.table-alignment/1")

/** How far a table stands in from the start of its column (`w:tblInd`); negative reaches into the
  * margin.
  */
final case class TableIndent(length: Length) extends FormatProperty:
  def propertyId: PropertyId = TableIndent.propertyId

object TableIndent extends FormatPropertyType[TableIndent]("ember.format.table-indent/1")

/** The borders of a table (`w:tblBorders`): its four sides and the lines between its rows and its
  * columns. A side that is absent is inherited; [[Border.none]] takes a style's away.
  */
final case class TableBorders(
    top: Option[Border] = None,
    bottom: Option[Border] = None,
    start: Option[Border] = None,
    end: Option[Border] = None,
    insideHorizontal: Option[Border] = None,
    insideVertical: Option[Border] = None
) extends FormatProperty:
  def propertyId: PropertyId = TableBorders.propertyId

  /** These borders with the sides that `later` states taken from it. */
  def overlaid(later: TableBorders): TableBorders = TableBorders(
    later.top.orElse(top),
    later.bottom.orElse(bottom),
    later.start.orElse(start),
    later.end.orElse(end),
    later.insideHorizontal.orElse(insideHorizontal),
    later.insideVertical.orElse(insideVertical)
  )

object TableBorders extends FormatPropertyType[TableBorders]("ember.format.table-borders/1"):

  /** A single line on every side and between every row and column: Word's "Table Grid". */
  def grid(border: Border): TableBorders =
    TableBorders(
      Some(border),
      Some(border),
      Some(border),
      Some(border),
      Some(border),
      Some(border)
    )

/** The space between a cell's border and its content, on each side. */
final case class CellSpace(top: Length, start: Length, bottom: Length, end: Length):
  Vector(top, start, bottom, end).foreach(nonNegative(_, "The margin of a cell"))

object CellSpace:
  val zero: CellSpace = CellSpace(Length.zero, Length.zero, Length.zero, Length.zero)

/** The margins of every cell of a table that states none of its own (`w:tblCellMar`). */
final case class TableCellMargins(space: CellSpace) extends FormatProperty:
  def propertyId: PropertyId = TableCellMargins.propertyId

object TableCellMargins
    extends FormatPropertyType[TableCellMargins]("ember.format.table-cell-margins/1")

/** How a table finds its column widths (`w:tblLayout`): from its content or from its grid. */
enum TableLayoutKind:
  case Auto, Fixed

final case class TableLayout(layout: TableLayoutKind) extends FormatProperty:
  def propertyId: PropertyId = TableLayout.propertyId

object TableLayout extends FormatPropertyType[TableLayout]("ember.format.table-layout/1")

/** The widths of a table's columns (`w:tblGrid`), one per column of the grid. A table without them
  * shares its width equally; a column without a width (a shorter list) does the same with what is
  * left. Resizing a column writes them.
  */
final case class ColumnWidths(widths: Vector[Length]) extends FormatProperty:
  widths.foreach(nonNegative(_, "The width of a column"))

  def propertyId: PropertyId = ColumnWidths.propertyId

object ColumnWidths extends FormatPropertyType[ColumnWidths]("ember.format.column-widths/1")

// -------------------------------------------------------------------------------------------
// The row
// -------------------------------------------------------------------------------------------

/** Whether a row's height is a minimum or exact (`w:hRule`). */
enum HeightRule:
  case AtLeast, Exactly

/** The height of a row (`w:trHeight`). Without it the row is as tall as its tallest cell. */
final case class RowHeight(height: Length, rule: HeightRule = HeightRule.AtLeast)
    extends FormatProperty:
  nonNegative(height, "The height of a row")

  def propertyId: PropertyId = RowHeight.propertyId

object RowHeight extends FormatPropertyType[RowHeight]("ember.format.row-height/1")

/** Whether a row stays on one page (`w:cantSplit`): the off of Word's "Allow row to break across
  * pages".
  */
final case class RowKeepTogether(on: Boolean) extends FormatProperty:
  def propertyId: PropertyId = RowKeepTogether.propertyId

object RowKeepTogether
    extends FormatPropertyType[RowKeepTogether]("ember.format.row-keep-together/1")

/** Whether a row repeats as a header row at the top of every page (`w:tblHeader`). A table style
  * formats it as its first row (17.7.6).
  */
final case class RepeatHeaderRow(on: Boolean) extends FormatProperty:
  def propertyId: PropertyId = RepeatHeaderRow.propertyId

object RepeatHeaderRow
    extends FormatPropertyType[RepeatHeaderRow]("ember.format.repeat-header-row/1")

// -------------------------------------------------------------------------------------------
// The cell, beyond shading and vertical alignment
// -------------------------------------------------------------------------------------------

/** The borders of one cell (`w:tcBorders`), above the table's on the sides it states. */
final case class CellBorders(
    top: Option[Border] = None,
    bottom: Option[Border] = None,
    start: Option[Border] = None,
    end: Option[Border] = None
) extends FormatProperty:
  def propertyId: PropertyId = CellBorders.propertyId

  def overlaid(later: CellBorders): CellBorders = CellBorders(
    later.top.orElse(top),
    later.bottom.orElse(bottom),
    later.start.orElse(start),
    later.end.orElse(end)
  )

object CellBorders extends FormatPropertyType[CellBorders]("ember.format.cell-borders/1")

/** The margins of one cell (`w:tcMar`), instead of the table's. */
final case class CellMargins(space: CellSpace) extends FormatProperty:
  def propertyId: PropertyId = CellMargins.propertyId

object CellMargins extends FormatPropertyType[CellMargins]("ember.format.cell-margins/1")

/** What a table, a row and a cell show, from the resolved formats of the table and the cell: the
  * rules the two views and the HTML share (docs/WORD-LEVEL-PLAN.md, 5.5).
  */
object TableLooks:

  /** Word's default margins of a cell: none above and below, 0.08 inch at the sides. */
  val defaultMargins: CellSpace =
    CellSpace(Length.zero, Length.twips(108), Length.zero, Length.twips(108))

  /** The margins of a cell: its own, else the table's, else Word's. */
  def margins(table: FormatSet, cell: FormatSet): CellSpace =
    cell
      .get(CellMargins)
      .map(_.space)
      .orElse(table.get(TableCellMargins).map(_.space))
      .getOrElse(defaultMargins)

  /** The four sides of a cell, `top`, `start`, `bottom`, `end`: its own borders, else the table's
    * outer border where the cell meets the table's edge and the inner line elsewhere. The place is
    * the cell's area: its first row and column and its last ones.
    */
  def borders(
      table: FormatSet,
      cell: FormatSet,
      top: Boolean,
      start: Boolean,
      bottom: Boolean,
      end: Boolean
  ): (Option[Border], Option[Border], Option[Border], Option[Border]) =
    val outer = table.get(TableBorders).getOrElse(TableBorders())
    val own   = cell.get(CellBorders).getOrElse(CellBorders())
    def side(mine: Option[Border], edge: Boolean, outside: Option[Border], inside: Option[Border]) =
      mine.orElse(if edge then outside else inside).filter(_.style != BorderStyle.Nil)
    (
      side(own.top, top, outer.top, outer.insideHorizontal),
      side(own.start, start, outer.start, outer.insideVertical),
      side(own.bottom, bottom, outer.bottom, outer.insideHorizontal),
      side(own.end, end, outer.end, outer.insideVertical)
    )

  /** The widths of `columns` columns of a table: its stated ones, and the rest of `total` shared
    * equally among the columns without one. `total` is what the table may take.
    */
  def columnWidths(table: FormatSet, columns: Int, total: Length): Vector[Length] =
    val stated = table.get(ColumnWidths).map(_.widths).getOrElse(Vector.empty).take(columns)
    val open   = columns - stated.length
    if open <= 0 then stated
    else
      val used = stated.foldLeft(Length.zero)(_ + _)
      val left = math.max(0, total.toEmu - used.toEmu)
      stated ++ Vector.fill(open)(Length.emu(left / open))
