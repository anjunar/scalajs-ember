package ember.editor.docx

import ember.editor.core.*
import ember.editor.document.ForeignBlockNode
import ember.editor.format.*
import ember.editor.richtext.{ParagraphNode, StandardMarks}
import ember.editor.table.*
import org.scalatest.flatspec.AsyncFlatSpec
import org.scalatest.matchers.should.Matchers

/** Tables of DOCX (docs/WORD-LEVEL-PLAN.md, appendix B, DX2; D-WL139 to D-WL143): the grid with its
  * merged, covered and filled cells, the table, row and cell properties, and the round trip, on the
  * JVM and on Scala.js.
  */
final class DocxTableSpec extends AsyncFlatSpec with Matchers:

  implicit override def executionContext: scala.concurrent.ExecutionContext =
    TestPlatform.executionContext

  import DocxRoundTripSpec.*
  import DocxTableSpec.*

  behavior of "a DOCX table"

  it should "lay its rows out on the grid, with spans, merges, fills and its properties" in {
    for first <- read(docx(merged))
    yield
      val document = first.document
      val table    = blocks(document).collectFirst { case t: TableNode => t }.get
      val grid     = Tables.grid(document, table.id).get
      grid.rowCount shouldBe 3
      grid.cells.map(_.length) shouldBe Vector(3, 3, 3)
      table.header shouldBe false
      table.format.get(TableStyle) shouldBe Some(TableStyle(StyleId.parse("TableGrid").get))
      table.format.get(TableWidth) shouldBe Some(TableWidth(TableMeasure.Percent(100)))
      table.format.get(TableAlignment) shouldBe Some(TableAlignment(TableAlign.Center))
      table.format.get(TableStyleOptions).map(_.look) shouldBe Some(
        TableLook(firstRow = true, firstColumn = true, columnBands = false)
      )
      table.format.get(ColumnWidths) shouldBe Some(
        ColumnWidths(Vector(Length.twips(2000), Length.twips(3000), Length.twips(4000)))
      )
      tableExtras(table.format) should include("tblCaption")

      val Vector(first0, covered01, right) = grid.cells(0): @unchecked
      grid.rows(0).format.get(RepeatHeaderRow) shouldBe Some(RepeatHeaderRow(true))
      first0.columnSpan shouldBe 2
      first0.format.get(CellShading).map(_.fill) shouldBe Some(Color.Rgb(0xd9e2f3))
      tableExtras(first0.format) should include("tcW")
      covered01.covered shouldBe true
      right.rowSpan shouldBe 2
      right.format.get(CellVerticalAlignment) shouldBe Some(
        CellVerticalAlignment(VerticalAlign.Center)
      )
      grid.areas shouldBe Map((0, 0) -> (1, 2), (0, 2) -> (2, 1))

      grid.rows(1).format.get(RowHeight) shouldBe Some(
        RowHeight(Length.twips(400), HeightRule.Exactly)
      )
      grid.cells(1)(2).covered shouldBe true
      grid.cells(2).map(cell => fill(cell)) shouldBe Vector(true, false, true)
      grid.cells(2).map(cell => texts(document, cell.children.head)) shouldBe Vector(
        Vector(""),
        Vector("c"),
        Vector("")
      )
  }

  it should "be the same table after an export and an import, and write the grid as Word does" in {
    for
      first  <- read(docx(merged))
      bytes  <- write(first.document)
      main   <- part(bytes, "/word/document.xml")
      second <- read(bytes)
      third  <- write(second.document).flatMap(read)
    yield
      withoutParts(second.document) shouldBe withoutParts(first.document)
      comparable(third.document) shouldBe comparable(second.document)
      main should include("""<w:gridSpan w:val="2"/>""")
      main should include("""<w:vMerge w:val="restart"/>""")
      main should include("""<w:vMerge/>""")
      main should include("""<w:gridBefore w:val="1"/>""")
      // The short row ends in a fill, which the export writes as the columns it skips.
      main should include("""<w:gridAfter w:val="1"/>""")
      main should include("""<w:tblCaption w:val="Preise"/>""")
      main should include("""<w:tcW w:w="5000" w:type="dxa"/>""")
      main should include("""<w:trHeight w:val="400" w:hRule="exact"/>""")
  }

  it should "keep markers, content controls around rows and tables in cells in their places" in {
    val body =
      """<w:bookmarkStart w:id="1" w:name="vor"/>
        |<w:tbl><w:tblPr/><w:tblGrid><w:gridCol w:w="3000"/><w:gridCol w:w="3000"/></w:tblGrid>
        |<w:bookmarkStart w:id="2" w:name="zeile"/>
        |<w:sdt><w:sdtPr><w:alias w:val="Zeilen"/></w:sdtPr><w:sdtContent>
        |<w:tr><w:tc><w:p><w:r><w:t>a</w:t></w:r></w:p></w:tc><w:tc><w:p><w:r><w:t>b</w:t></w:r></w:p></w:tc></w:tr>
        |</w:sdtContent></w:sdt>
        |<w:tr><w:tc>
        |<w:tbl><w:tblPr/><w:tblGrid><w:gridCol w:w="1000"/></w:tblGrid><w:tr><w:tc><w:p><w:r><w:t>innen</w:t></w:r></w:p></w:tc></w:tr></w:tbl>
        |<w:p/></w:tc><w:tc><w:p><w:r><w:t>d</w:t></w:r></w:p></w:tc></w:tr>
        |<w:bookmarkEnd w:id="2"/>
        |</w:tbl><w:bookmarkEnd w:id="1"/><w:p/>""".stripMargin
    for
      first  <- read(docx(body))
      bytes  <- write(first.document)
      main   <- part(bytes, "/word/document.xml")
      second <- read(bytes)
      third  <- write(second.document).flatMap(read)
    yield
      first.losses.filter(_.kind == DocxLossKind.PreservedOnly) shouldBe empty
      val document = first.document
      val table    = blocks(document).collectFirst { case t: TableNode => t }.get
      val grid     = Tables.grid(document, table.id).get
      grid.rows(0).format.get(DocxBlockWrap.propertyId) should not be empty
      grid.rows(1).format.get(DocxBlockWrap.propertyId) shouldBe empty
      val inner = children(document, grid.cells(1)(0).id)
      inner.head shouldBe a[TableNode]
      inner.last shouldBe a[ParagraphNode]
      withoutParts(second.document) shouldBe withoutParts(first.document)
      comparable(third.document) shouldBe comparable(second.document)
      main should include("""<w:alias w:val="Zeilen"/>""")
      main.indexOf("w:name=\"vor\"") should be < main.indexOf(">a<")
      main.indexOf("w:name=\"zeile\"") should be < main.indexOf(">a<")
  }

  it should "end a cell with a paragraph after a table in it, as Word shows it" in {
    val body =
      """<w:tbl><w:tblPr><w:tblpPr w:tblpX="100" w:tblpY="200"/></w:tblPr><w:tblGrid><w:gridCol w:w="4000"/></w:tblGrid>
        |<w:tr><w:tc><w:tcPr><w:hMerge w:val="restart"/></w:tcPr>
        |<w:tbl><w:tblPr/><w:tblGrid><w:gridCol w:w="2000"/></w:tblGrid><w:tr><w:tc><w:p/></w:tc></w:tr></w:tbl>
        |</w:tc></w:tr></w:tbl><w:p/>""".stripMargin
    for
      first  <- read(docx(body))
      bytes  <- write(first.document)
      main   <- part(bytes, "/word/document.xml")
      second <- read(bytes)
    yield
      val table = blocks(first.document).collectFirst { case t: TableNode => t }.get
      val cell  = Tables.grid(first.document, table.id).get.cells(0)(0)
      children(first.document, cell.id).map(_.getClass.getSimpleName) shouldBe Vector(
        "TableNode",
        "ParagraphNode"
      )
      main should include("</w:tbl><w:p/></w:tc>")
      main should include("<w:tblpPr w:tblpX=\"100\" w:tblpY=\"200\"/>")
      withoutParts(second.document) shouldBe withoutParts(first.document)
      val losses = first.losses.map(loss => (loss.kind, loss.what))
      losses should contain(DocxLossKind.PreservedOnly -> "w:tblpPr")
      losses should contain(DocxLossKind.PreservedOnly -> "w:hMerge")
  }

  it should "keep a table it cannot lay out as it stands, and say why" in {
    val body =
      """<w:tbl><w:tblPr/><w:tblGrid/><w:tr><w:tc><w:p/></w:tc></w:tr><w:fremd/></w:tbl><w:p/>"""
    for first <- read(docx(body))
    yield
      blocks(first.document).head shouldBe a[ForeignBlockNode]
      first.losses.map(loss => (loss.kind, loss.what)) should contain(
        DocxLossKind.PreservedOnly -> s"w:tbl ({$wordNs}fremd)"
      )
  }

  it should "write a table of another format with its header row and column alignments" in {
    for
      first <- read(docx(simple))
      edited = replaced(first.document) {
        case table: TableNode =>
          table.copy(
            header = true,
            alignments = Vector(ColumnAlignment.Left, ColumnAlignment.Right),
            format = FormatSet.empty
          )
        case cell: TableCellNode =>
          cell.copy(alignment =
            if texts(first.document, cell.children.head).mkString == "b" then ColumnAlignment.Right
            else cell.alignment
          )
      }
      bytes  <- write(edited)
      main   <- part(bytes, "/word/document.xml")
      second <- read(bytes)
    yield
      main should include("<w:tblHeader/>")
      main should include("""<w:jc w:val="right"/>""")
      // No widths named: the columns share the width of the text.
      main should include("""<w:gridCol w:w="4680"/>""")
      val table = blocks(second.document).collectFirst { case t: TableNode => t }.get
      Tables.grid(second.document, table.id).get.rows(0).format.get(RepeatHeaderRow) shouldBe Some(
        RepeatHeaderRow(true)
      )
  }

  it should "write a filled cell that was given content as a cell of its own" in {
    for
      first <- read(docx(merged))
      grid = Tables
        .grid(first.document, blocks(first.document).collectFirst { case t: TableNode => t }.get.id)
        .get
      filled = grid.cells(2)(0).children.head
      edited = replaced(first.document) {
        case text: TextNode if first.document.parentOf(text.id).contains(filled) =>
          text.copy(text = "neu")
      }
      bytes <- write(edited)
      main  <- part(bytes, "/word/document.xml")
    yield
      main should not include ("""<w:gridBefore w:val="1"/>""")
      main should include(">neu<")
      main should include("""<w:gridAfter w:val="1"/>""")
  }

  it should "write a table made in Ember and read it back with its merges, header and widths" in {
    for
      bytes  <- write(made)
      main   <- part(bytes, "/word/document.xml")
      second <- read(bytes)
    yield
      main should include(
        """<w:gridCol w:w="2000"/><w:gridCol w:w="3000"/><w:gridCol w:w="4000"/>"""
      )
      main should include("""<w:gridSpan w:val="2"/>""")
      main should include("""<w:vMerge w:val="restart"/>""")
      main should include("<w:tblHeader/>")
      val table = blocks(second.document).collectFirst { case t: TableNode => t }.get
      val grid  = Tables.grid(second.document, table.id).get
      grid.areas shouldBe Map((0, 0) -> (1, 2), (1, 2) -> (2, 1))
      grid.rows(0).format.get(RepeatHeaderRow) shouldBe Some(RepeatHeaderRow(true))
      table.format.get(ColumnWidths) shouldBe Some(
        ColumnWidths(Vector(Length.twips(2000), Length.twips(3000), Length.twips(4000)))
      )
      grid.cells.map(_.map(cell => texts(second.document, cell.children.head).mkString)) shouldBe
        Vector(Vector("Kopf", "", "Rechts"), Vector("a", "b", "hoch"), Vector("c", "d", ""))
  }

  it should "read a table style with its regions and band sizes, and write it back" in {
    for
      first  <- read(docx(simple, styles = Some(tableStyles)))
      bytes  <- write(first.document)
      sheet  <- part(bytes, "/word/styles.xml")
      second <- read(bytes)
    yield
      val style = tableStyle(first.document, "Raster")
      style.kind shouldBe StyleKind.Table
      style.rowBand shouldBe Some(2)
      style.columnBand shouldBe None
      style.format.table.get(TableCellMargins).map(_.space.start) shouldBe Some(Length.twips(80))
      style.format.cell.get(CellVerticalAlignment) shouldBe Some(
        CellVerticalAlignment(VerticalAlign.Center)
      )
      style.format.block.get(SpaceAfter) shouldBe Some(SpaceAfter(Length.zero))
      style.regions.keySet shouldBe Set(TableRegion.FirstRow, TableRegion.Band1Horizontal)
      val firstRow = style.formatOf(TableRegion.FirstRow)
      firstRow.marks.contains(StandardMarks.Strong.markId) shouldBe true
      firstRow.cell.get(CellShading).map(_.fill) shouldBe Some(Color.Rgb(0x4472c4))
      // A region fills a side of its cells' margins from the style's.
      firstRow.cell.get(CellMargins).map(_.space) shouldBe Some(
        CellSpace(Length.twips(20), Length.twips(80), Length.zero, Length.twips(80))
      )
      first.losses.map(loss => (loss.kind, loss.what)) should contain(
        DocxLossKind.PreservedOnly -> "w:tblStylePr (wholeTable)"
      )
      withoutParts(second.document) shouldBe withoutParts(first.document)
      sheet should include("""<w:tblStyleRowBandSize w:val="2"/>""")
      sheet should include("""<w:tblStylePr w:type="wholeTable">""")
      sheet should include("""<w:tblStylePr w:type="firstRow">""")
      sheet should include("""<w:tblStylePr w:type="band1Horz">""")
      sheet.indexOf("wholeTable") should be < sheet.indexOf("firstRow")
  }

  it should "write a changed table style's regions: a removed one left out, a new one added" in {
    for
      first <- read(docx(simple, styles = Some(tableStyles)))
      edited = replaced(first.document) {
        case style: StyleNode if style.styleId.value == "Raster" =>
          style.copy(
            regions = style.regions - TableRegion.Band1Horizontal +
              (TableRegion.LastRow -> StyleFormat(marks =
                MarkSet.from(Vector(StandardMarks.Emphasis))
              )),
            columnBand = Some(3)
          )
      }
      bytes  <- write(edited)
      sheet  <- part(bytes, "/word/styles.xml")
      second <- read(bytes)
    yield
      sheet should not include ("band1Horz")
      sheet should include(
        """<w:tblStylePr w:type="lastRow"><w:rPr><w:i/></w:rPr></w:tblStylePr>"""
      )
      sheet should include("""<w:tblStyleColBandSize w:val="3"/>""")
      val style = tableStyle(second.document, "Raster")
      style.regions.keySet shouldBe Set(TableRegion.FirstRow, TableRegion.LastRow)
      style.columnBand shouldBe Some(3)
  }

object DocxTableSpec:

  private val wordNs = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"

  def tableExtras(format: FormatSet): String =
    format
      .get(DocxTableExtras.propertyId)
      .collect { case extras: DocxTableExtras => extras.xml }
      .getOrElse("")

  def tableStyle(document: DocumentRead, key: String): StyleNode =
    document
      .node(StyleNode.nodeIdOf(StyleId.parse(key).get))
      .collect { case style: StyleNode => style }
      .get

  /** A table style with band sizes, properties for the whole table and three regions, one of the
    * type Ember keeps and does not show.
    */
  val tableStyles: String =
    """<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
      |<w:style w:type="table" w:styleId="Raster"><w:name w:val="Raster"/>
      |<w:pPr><w:spacing w:after="0"/></w:pPr>
      |<w:tblPr><w:tblStyleRowBandSize w:val="2"/><w:tblCellMar><w:left w:w="80" w:type="dxa"/><w:right w:w="80" w:type="dxa"/></w:tblCellMar></w:tblPr>
      |<w:tcPr><w:vAlign w:val="center"/></w:tcPr>
      |<w:tblStylePr w:type="wholeTable"><w:rPr><w:sz w:val="18"/></w:rPr></w:tblStylePr>
      |<w:tblStylePr w:type="firstRow"><w:rPr><w:b/></w:rPr><w:tcPr><w:tcMar><w:top w:w="20" w:type="dxa"/></w:tcMar><w:shd w:val="clear" w:color="auto" w:fill="4472C4"/></w:tcPr></w:tblStylePr>
      |<w:tblStylePr w:type="band1Horz"><w:tcPr><w:shd w:val="clear" w:color="auto" w:fill="D9E2F3"/></w:tcPr></w:tblStylePr>
      |</w:style></w:styles>""".stripMargin

  /** A table made in Ember, in a new document of the profile: a header row repeated on each page,
    * three aligned columns of their own widths, two cells merged across and two down, and the cells
    * they cover empty (D-WL10), before the paragraph that ends the body. The schema check validates
    * its export.
    */
  def made: Document =
    val base = DocxRoundTripSpec.profile
      .emptyDocument(DocxRoundTripSpec.schema, NodeIdGenerator.sequential("e"))
      .fold(e => throw new AssertionError(e.toString), identity)
    val alignments = Vector(ColumnAlignment.Left, ColumnAlignment.Center, ColumnAlignment.Right)
    val nodes      = Vector.newBuilder[EditorNode]
    def cell(row: Int, column: Int, text: String, format: FormatSet = FormatSet.empty): NodeId =
      val (cellId, paragraphId, textId) =
        (NodeId(s"t$row$column"), NodeId(s"t${row}${column}p"), NodeId(s"t${row}${column}x"))
      nodes += TableCellNode(cellId, Vector(paragraphId), row == 0, alignments(column), format)
      if text.isEmpty then nodes += ParagraphNode(paragraphId, Vector.empty)
      else
        nodes += ParagraphNode(paragraphId, Vector(textId))
        nodes += TextNode(textId, text, MarkSet.empty)
      cellId
    def row(index: Int, format: FormatSet, cells: NodeId*): NodeId =
      val rowId = NodeId(s"r$index")
      nodes += TableRowNode(rowId, cells.toVector, format)
      rowId
    val rows = Vector(
      row(
        0,
        FormatSet.of(RepeatHeaderRow(true)),
        cell(0, 0, "Kopf", FormatSet.of(ColumnSpan(2))),
        cell(0, 1, "", FormatSet.of(Covered)),
        cell(0, 2, "Rechts")
      ),
      row(
        1,
        FormatSet.empty,
        cell(1, 0, "a"),
        cell(1, 1, "b"),
        cell(1, 2, "hoch", FormatSet.of(RowSpan(2)))
      ),
      row(
        2,
        FormatSet.empty,
        cell(2, 0, "c"),
        cell(2, 1, "d"),
        cell(2, 2, "", FormatSet.of(Covered))
      )
    )
    val table = TableNode(
      NodeId("table"),
      rows,
      header = true,
      alignments,
      FormatSet.of(ColumnWidths(Vector(Length.twips(2000), Length.twips(3000), Length.twips(4000))))
    )
    Document
      .build(
        DocxRoundTripSpec.schema,
        base.rootId,
        base.nodes.toVector.map {
          case root: RootNode if root.id == base.rootId =>
            root.copy(children = table.id +: root.children)
          case other => other
        } ++ (nodes.result() :+ table),
        base.headId
      )
      .fold(e => throw new AssertionError(e.toString), identity)

  def fill(cell: TableCellNode): Boolean =
    cell.format.get(DocxTableExtras.propertyId).exists {
      case extras: DocxTableExtras => extras.isFill
      case _                       => false
    }

  /** A table with a span, a vertical merge, a row that skips a column at both ends, and properties
    * Ember maps and does not.
    */
  val merged: String =
    """<w:tbl>
      |<w:tblPr><w:tblStyle w:val="TableGrid"/><w:tblW w:w="5000" w:type="pct"/><w:jc w:val="center"/>
      |<w:tblLook w:val="04A0" w:firstRow="1" w:lastRow="0" w:firstColumn="1" w:lastColumn="0" w:noHBand="0" w:noVBand="1"/>
      |<w:tblCaption w:val="Preise"/></w:tblPr>
      |<w:tblGrid><w:gridCol w:w="2000"/><w:gridCol w:w="3000"/><w:gridCol w:w="4000"/></w:tblGrid>
      |<w:tr><w:trPr><w:tblHeader/></w:trPr>
      |<w:tc><w:tcPr><w:tcW w:w="5000" w:type="dxa"/><w:gridSpan w:val="2"/><w:shd w:val="clear" w:color="auto" w:fill="D9E2F3"/></w:tcPr><w:p><w:r><w:t>Kopf</w:t></w:r></w:p></w:tc>
      |<w:tc><w:tcPr><w:vMerge w:val="restart"/><w:vAlign w:val="center"/></w:tcPr><w:p><w:r><w:t>Rechts</w:t></w:r></w:p></w:tc>
      |</w:tr>
      |<w:tr><w:trPr><w:trHeight w:val="400" w:hRule="exact"/></w:trPr>
      |<w:tc><w:p><w:r><w:t>a</w:t></w:r></w:p></w:tc>
      |<w:tc><w:p><w:r><w:t>b</w:t></w:r></w:p></w:tc>
      |<w:tc><w:tcPr><w:vMerge/></w:tcPr><w:p/></w:tc>
      |</w:tr>
      |<w:tr><w:trPr><w:gridBefore w:val="1"/></w:trPr>
      |<w:tc><w:p><w:r><w:t>c</w:t></w:r></w:p></w:tc>
      |</w:tr>
      |</w:tbl><w:p/>""".stripMargin

  /** Two columns, two rows, no properties. */
  val simple: String =
    """<w:tbl><w:tblPr/><w:tblGrid/>
      |<w:tr><w:tc><w:p><w:r><w:t>a</w:t></w:r></w:p></w:tc><w:tc><w:p><w:r><w:t>b</w:t></w:r></w:p></w:tc></w:tr>
      |<w:tr><w:tc><w:p><w:r><w:t>c</w:t></w:r></w:p></w:tc><w:tc><w:p><w:r><w:t>d</w:t></w:r></w:p></w:tc></w:tr>
      |</w:tbl><w:p/>""".stripMargin
