package ember.editor.docx

import ember.editor.core.*
import ember.editor.document.ForeignDisplay
import ember.editor.format.*
import ember.editor.review.{RowDeleted, RowInserted}
import ember.editor.table.{ColumnSpan, Covered, RowSpan}

import scala.util.boundary
import scala.util.boundary.break

/** Tables of WordprocessingML to Ember's (docs/WORD-LEVEL-PLAN.md, appendix B, DX2; D-WL139 to
  * D-WL142).
  *
  * Ember's table is a rectangle with covered cells (D-WL10); WordprocessingML's is a grid
  * (`w:tblGrid`) that each row fills with cells spanning columns (`w:gridSpan`), with columns it
  * skips (`w:gridBefore`, `w:gridAfter`, a row that ends early) and cells that continue the cell
  * above (`w:vMerge`). The import lays every row out on the grid: a cell spanning columns is
  * followed by covered cells, a cell continuing the one above is a covered cell that keeps its own
  * content and properties, and a skipped column is an empty cell marked as a fill
  * ([[DocxTableExtras.fill]]).
  */
private[docx] object DocxTables:

  /** The widest grid a table may have; a wider one is kept as it stands, as before DX2 (D-WL142).
    * Word's own limit is 63 columns.
    */
  val MaxColumns: Int = 1024

  /** The most cells, covered and filled ones included, that a table may have (D-WL142). */
  val MaxCells: Long = 1000000L

  private enum Merge:
    case Not, Restart, Continue

  private final case class RawCell(
      tc: XElem,
      wraps: Vector[DocxWrapper],
      leading: Vector[Inline],
      span: Int,
      merge: Merge
  )

  private final case class RawRow(
      tr: XElem,
      wraps: Vector[DocxWrapper],
      before: Int,
      after: Int,
      cells: Vector[RawCell]
  )

  /** Where a column of a row stands in the grid. */
  private sealed trait Place
  private final class Origin(val cell: RawCell, var down: Int) extends Place
  private final class Continued(val cell: RawCell)             extends Place
  private case object Spanned                                  extends Place
  private case object Fill                                     extends Place

  private def w(local: String): XName = Wml.w(local)

  /** Whether `blocks` end with a table that no wrapper holds, mapped or kept as it stands. */
  private def endsInTable(blocks: Vector[Block]): Boolean =
    def bare(format: Vector[FormatProperty]) =
      !format.exists(_.propertyId == DocxBlockWrap.propertyId)
    blocks.lastOption.exists {
      case Block.Table(format, _, _)         => bare(format)
      case Block.Foreign(payload, _, format) =>
        bare(format) && (payload.startsWith("<w:tbl ") || payload.startsWith("<w:tbl>"))
      case _ => false
    }

  private def localOf(element: XElem): String =
    if element.name.namespace == Wml.W then element.name.local else ""

  private def count(container: Option[XElem], local: String): Int =
    container
      .flatMap(_.child(w(local)))
      .flatMap(Field.value)
      .flatMap(Values.int)
      .filter(_ >= 0)
      .getOrElse(0)

  /** A `w:tbl` as a table block, or why it stays as it stands. `leading` are markers before it,
    * which go into its first cell.
    */
  def read(
      tbl: XElem,
      wraps: Vector[DocxWrapper],
      leading: Vector[Inline],
      reader: BodyReader,
      context: ReadContext,
      tableProps: TableProps
  ): Either[String, Block.Table] =
    boundary:
      def fail(why: String): Nothing = break(Left(why))

      var pending = leading
      // A comment's or a move's range between rows is the review's, as in a paragraph (DX4).
      def marker(element: XElem): Inline =
        Inline.Foreign(
          context.fragment(element),
          ForeignDisplay.Hidden,
          MarkSet.empty,
          DocxReview.markerTag(element)
        )

      // -- The rows and cells, with the wrappers around them and the markers between them --

      val rows = Vector.newBuilder[RawRow]

      def row(tr: XElem, rowWraps: Vector[DocxWrapper]): RawRow =
        val cells = Vector.newBuilder[RawCell]
        def walk(children: Vector[XElem], cellWraps: Vector[DocxWrapper]): Unit =
          children.foreach { child =>
            localOf(child) match
              case "tc" =>
                val tcPr = child.child(w("tcPr"))
                val span = tcPr
                  .flatMap(_.child(w("gridSpan")))
                  .flatMap(Field.value)
                  .flatMap(Values.int)
                  .filter(_ >= 1)
                  .getOrElse(1)
                if span > MaxColumns then fail("a cell spans too many columns")
                val merge = tcPr.flatMap(_.child(w("vMerge"))) match
                  case None        => Merge.Not
                  case Some(found) =>
                    if Field.value(found).contains("restart") then Merge.Restart else Merge.Continue
                cells += RawCell(child, cellWraps, pending, span, merge)
                pending = Vector.empty
              case "sdt" =>
                val content = child.child(w("sdtContent")).toVector.flatMap(_.elements)
                if content.isEmpty then fail("an empty content control between cells")
                walk(content, cellWraps :+ reader.wrapper(child, _ != w("sdtContent")))
              case "customXml" =>
                val content = child.elements.filterNot(_.name == w("customXmlPr"))
                if content.isEmpty then fail("empty custom XML between cells")
                walk(content, cellWraps :+ reader.wrapper(child, _ == w("customXmlPr")))
              case "proofErr"                              => ()
              case marker_ if BodyReader.markers(marker_)  => pending :+= marker(child)
              case "tblPrEx" | "trPr" if cellWraps.isEmpty => ()
              case _                                       => fail(child.name.toString)
          }
        walk(tr.elements, Vector.empty)
        val trPr   = tr.child(w("trPr"))
        val before = count(trPr, "gridBefore")
        val after  = count(trPr, "gridAfter")
        if before > MaxColumns || after > MaxColumns then fail("a row skips too many columns")
        RawRow(tr, rowWraps, before, after, cells.result())

      def walk(children: Vector[XElem], rowWraps: Vector[DocxWrapper]): Unit =
        children.foreach { child =>
          localOf(child) match
            case "tr"  => rows += row(child, rowWraps)
            case "sdt" =>
              val content = child.child(w("sdtContent")).toVector.flatMap(_.elements)
              if content.isEmpty then fail("an empty content control between rows")
              walk(content, rowWraps :+ reader.wrapper(child, _ != w("sdtContent")))
            case "customXml" =>
              val content = child.elements.filterNot(_.name == w("customXmlPr"))
              if content.isEmpty then fail("empty custom XML between rows")
              walk(content, rowWraps :+ reader.wrapper(child, _ == w("customXmlPr")))
            case "proofErr"                              => ()
            case marker_ if BodyReader.markers(marker_)  => pending :+= marker(child)
            case "tblPr" | "tblGrid" if rowWraps.isEmpty => ()
            case _                                       => fail(child.name.toString)
        }

      walk(tbl.elements, Vector.empty)
      val raw = rows.result()
      if raw.isEmpty then fail("no rows")

      // -- The grid --

      val tblGrid  = tbl.child(w("tblGrid"))
      val gridCols = tblGrid.toVector.flatMap(_.elements).filter(_.name == w("gridCol"))
      val widest   = raw.map(r => r.before.toLong + r.cells.map(_.span.toLong).sum + r.after).max
      val columns  = math.max(gridCols.size.toLong, widest)
      if columns == 0 then fail("no cells")
      if columns > MaxColumns then fail("too many columns")
      if raw.size * columns > MaxCells then fail("too many cells")
      val width = columns.toInt

      val places = Array.fill[Array[Place]](raw.size)(Array.fill[Place](width)(Fill))
      var open   = Map.empty[Int, Origin] // a merge that the next row may continue, by column
      raw.zipWithIndex.foreach { (row, r) =>
        var column = row.before
        var next   = Map.empty[Int, Origin]
        row.cells.foreach { cell =>
          (cell.merge, open.get(column)) match
            case (Merge.Continue, Some(origin)) if origin.cell.span == cell.span =>
              origin.down += 1
              places(r)(column) = Continued(cell)
              next = next.updated(column, origin)
            case (merge, _) =>
              if merge == Merge.Continue then
                context.losses.add(DocxLossKind.DroppedProperty, "w:vMerge (no cell above)")
              val origin = Origin(cell, 1)
              places(r)(column) = origin
              if merge != Merge.Not then next = next.updated(column, origin)
          for spanned <- column + 1 until column + cell.span do places(r)(spanned) = Spanned
          column += cell.span
        }
        open = next
      }

      // -- The properties --

      val (read, tableRest) = tableProps.read(
        tbl.child(w("tblPr")),
        tableProps.tableFields,
        TableProps.tableOrder,
        Set.empty
      )
      // A floating table stands in the flow; its position is kept and said (appendix B).
      if tbl.child(w("tblPr")).exists(_.child(w("tblpPr")).nonEmpty) then
        context.losses.add(DocxLossKind.PreservedOnly, "w:tblpPr")
      val tableValues = read.map {
        case TableStyle(id) => TableStyle(context.style(id))
        case other          => other
      }
      val widths = gridCols.flatMap(_.attr(w("w")).flatMap(Values.twips).filterNot(_.isNegative))
      val mapsWidths =
        widths.size == width && gridCols.size == width &&
          tblGrid.exists(_.elements.forall(_.name == w("gridCol")))
      val tableAttributes = BodyReader.kept(tbl.attributes)
      // A grid Ember does not map stays as the file had it, a missing one too: the export writes
      // widths of its own only for a table that came without a shell (D-WL143).
      val keptGrid =
        if mapsWidths then None else Some(tblGrid.getOrElse(XElem(w("tblGrid"))))
      val tableShell  = tableRest.toVector ++ keptGrid.toVector
      val tableFormat = tableValues ++
        Option.when(mapsWidths)(ColumnWidths(widths)) ++
        Option.when(tableAttributes.nonEmpty || tableShell.nonEmpty)(
          DocxTableExtras(
            context.fragment(tbl.copy(attributes = tableAttributes, children = tableShell))
          )
        ) ++ reader.blockWrap(wraps)

      val margins = tableValues
        .collectFirst { case TableCellMargins(space) => space }
        .getOrElse(TableLooks.defaultMargins)
      val cellFields = tableProps.cellFields(margins)

      def empty: Vector[Block] =
        Vector(Block.Paragraph(Vector.empty, None, Vector.empty, MarkSet.empty))

      def content(cell: RawCell): Vector[Block] =
        val found =
          reader.blocks(cell.tc.elements.filterNot(_.name == w("tcPr")), Vector.empty, cell.leading)
        // A cell ends with a paragraph, after a table in it too: Word shows its mark, and the export
        // writes one (D-WL143).
        if found.isEmpty || endsInTable(found) then found ++ empty else found

      def cellFormat(cell: RawCell, shape: Vector[FormatProperty]): Vector[FormatProperty] =
        // The older horizontal merge is kept, not shown: the cells stand side by side (D-WL140).
        if cell.tc.child(w("tcPr")).exists(_.child(w("hMerge")).nonEmpty) then
          context.losses.add(DocxLossKind.PreservedOnly, "w:hMerge")
        val (values, rest) =
          tableProps.read(
            cell.tc.child(w("tcPr")),
            cellFields,
            TableProps.cellOrder,
            TableProps.cellShape
          )
        val attributes = BodyReader.kept(cell.tc.attributes)
        values ++ shape ++
          Option.when(attributes.nonEmpty || rest.nonEmpty)(
            DocxTableExtras(
              context.fragment(cell.tc.copy(attributes = attributes, children = rest.toVector))
            )
          ) ++ reader.blockWrap(cell.wraps)

      def rowFormat(row: RawRow): Vector[FormatProperty] =
        // Where the review is mapped, a row's insertion and deletion are properties of their own
        // (DX4).
        val trPr    = row.tr.child(w("trPr"))
        val revised = context.review.toVector.flatMap { review =>
          trPr.toVector.flatMap(_.elements).flatMap { element =>
            if element.name == w("ins") then Some(RowInserted(review.change(element)))
            else if element.name == w("del") then Some(RowDeleted(review.change(element)))
            else None
          }
        }
        val (values, rest) =
          tableProps.read(
            if revised.isEmpty then trPr
            else trPr.map(DocxReview.without(_, name => name == w("ins") || name == w("del"))),
            tableProps.rowFields,
            TableProps.rowOrder,
            TableProps.rowShape
          )
        val attributes = BodyReader.kept(row.tr.attributes)
        val shell      = row.tr.child(w("tblPrEx")).toVector ++ rest.toVector
        values ++
          Option.when(attributes.nonEmpty || shell.nonEmpty)(
            DocxTableExtras(
              context.fragment(row.tr.copy(attributes = attributes, children = shell))
            )
          ) ++ reader.blockWrap(row.wraps) ++ revised

      val built = raw.zipWithIndex.map { (row, r) =>
        val cells = (0 until width).toVector.map { column =>
          places(r)(column) match
            case origin: Origin =>
              val spans = Vector(
                Option.when(origin.cell.span > 1)(ColumnSpan(origin.cell.span)),
                Option.when(origin.down > 1)(RowSpan(origin.down))
              ).flatten
              CellBlock(cellFormat(origin.cell, spans), content(origin.cell))
            case continued: Continued =>
              CellBlock(cellFormat(continued.cell, Vector(Covered)), content(continued.cell))
            case Spanned => CellBlock(Vector(Covered), empty)
            case _       => CellBlock(Vector(DocxTableExtras.fill), empty)
        }
        RowBlock(rowFormat(row), cells)
      }

      // Markers after the last cell go into the last cell the file had.
      val withTrailing =
        if pending.isEmpty then built
        else
          val at = for
            r      <- built.indices.reverse.find(r => places(r).exists(isReal))
            column <- places(r).indices.reverse.find(c => isReal(places(r)(c)))
          yield (r, column)
          at match
            case None              => fail("no cells")
            case Some((r, column)) =>
              val row  = built(r)
              val cell = row.cells(column)
              built.updated(
                r,
                row.copy(cells =
                  row.cells.updated(
                    column,
                    cell.copy(blocks = reader.trailing(cell.blocks, pending, Vector.empty))
                  )
                )
              )
      if !places.exists(_.exists(isReal)) then fail("no cells")
      Right(Block.Table(tableFormat, width, withTrailing))

  private def isReal(place: Place): Boolean = place match
    case _: Origin | _: Continued => true
    case _                        => false
