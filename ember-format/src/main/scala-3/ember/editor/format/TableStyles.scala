package ember.editor.format

import ember.editor.core.*

/** Which of the regions of its style a table switches on: `w:tblLook`. Bands are on unless switched
  * off.
  */
final case class TableLook(
    firstRow: Boolean = false,
    lastRow: Boolean = false,
    firstColumn: Boolean = false,
    lastColumn: Boolean = false,
    rowBands: Boolean = true,
    columnBands: Boolean = true
)

object TableLook:

  /** What the standard assumes for a table that says nothing: 0x0000. */
  val standard: TableLook = TableLook()

  /** What Word assumes, by Microsoft's note on 17.4.55: 0x04A0, first row, first column, no column
    * bands.
    */
  val word: TableLook = TableLook(firstRow = true, firstColumn = true, columnBands = false)

/** Where in a table a block stands, and what the table says about its style: what the resolver
  * needs of a table (docs/WORD-LEVEL-PLAN.md, 5.5). The table module finds it
  * ([[TablePlaceLocator]]).
  *
  * @param headerRows
  *   rows other than the first that repeat as header rows: they take the first row's format
  */
final case class TablePlace(
    rows: Int,
    columns: Int,
    row: Int,
    column: Int,
    style: Option[StyleId] = None,
    look: Option[TableLook] = None,
    headerRows: Set[Int] = Set.empty
)

/** Finds the table place of a block (docs/WORD-LEVEL-PLAN.md, 5.3.5): the seam through which the
  * table module, which knows its own nodes, tells the resolver where a block stands. WL3 brings the
  * table module's locator.
  */
trait TablePlaceLocator:

  /** Where this block stands in a table, or `None` outside one. */
  def placeOf(document: DocumentRead, block: NodeId): Option[TablePlace]

object TablePlaceLocator:

  /** Knows no table: every block stands outside one. */
  val none: TablePlaceLocator = new TablePlaceLocator:
    def placeOf(document: DocumentRead, block: NodeId): Option[TablePlace] = None

/** The regions of a table style that apply to a cell. */
object TableRegions:

  import TableRegion.*

  /** The order of 17.7.6: a later region overrides an earlier one. */
  val standardOrder: Vector[TableRegion] = Vector(
    WholeTable,
    Band1Vertical,
    Band2Vertical,
    Band1Horizontal,
    Band2Horizontal,
    FirstRow,
    LastRow,
    FirstColumn,
    LastColumn,
    NorthWest,
    NorthEast,
    SouthWest,
    SouthEast
  )

  /** The order Microsoft's note on 17.7.6.6 gives for Office: rows and columns change places. */
  val officeOrder: Vector[TableRegion] = Vector(
    WholeTable,
    Band1Horizontal,
    Band2Horizontal,
    Band1Vertical,
    Band2Vertical,
    FirstColumn,
    LastColumn,
    FirstRow,
    LastRow,
    NorthWest,
    NorthEast,
    SouthWest,
    SouthEast
  )

  /** The regions a cell belongs to, in the order in which their formats are applied. */
  def of(
      place: TablePlace,
      look: TableLook,
      rowBand: Int,
      columnBand: Int,
      readings: Readings
  ): Vector[TableRegion] =
    val top    = place.row == 0
    val bottom = place.row == place.rows - 1
    val left   = place.column == 0
    val right  = place.column == place.columns - 1

    // 0 for the odd bands, 1 for the even ones, nothing for a line that is in no band.
    def band(on: Boolean, index: Int, size: Int, firstIsSpecial: Boolean): Option[Int] =
      if !on || size <= 0 then None
      else if readings(Question.BandStart) && firstIsSpecial then
        if index == 0 then None else Some(((index - 1) / size) % 2)
      else Some((index / size) % 2)

    val rowBandOf    = band(look.rowBands, place.row, rowBand, look.firstRow)
    val columnBandOf = band(look.columnBands, place.column, columnBand, look.firstColumn)

    def corner(inRow: Boolean, inColumn: Boolean, rowOn: Boolean, columnOn: Boolean): Boolean =
      inRow && inColumn && (!readings(Question.Corners) || (rowOn && columnOn))

    def member(region: TableRegion): Boolean = region match
      case WholeTable      => true
      case Band1Vertical   => columnBandOf.contains(0)
      case Band2Vertical   => columnBandOf.contains(1)
      case Band1Horizontal => rowBandOf.contains(0)
      case Band2Horizontal => rowBandOf.contains(1)
      // 17.7.6: a later row that is marked as a header row takes the format of the first row.
      case FirstRow    => look.firstRow && (top || place.headerRows(place.row))
      case LastRow     => look.lastRow && bottom
      case FirstColumn => look.firstColumn && left
      case LastColumn  => look.lastColumn && right
      case NorthWest   => corner(top, left, look.firstRow, look.firstColumn)
      case NorthEast   => corner(top, right, look.firstRow, look.lastColumn)
      case SouthWest   => corner(bottom, left, look.lastRow, look.firstColumn)
      case SouthEast   => corner(bottom, right, look.lastRow, look.lastColumn)

    (if readings(Question.RegionOrder) then officeOrder else standardOrder).filter(member)
