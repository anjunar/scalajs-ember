package ember.editor.table

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.history.History
import ember.editor.richtext.*
import org.scalatest.Assertions.fail
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** The table formatting of the Word profile (docs/WORD-LEVEL-PLAN.md, 5.5): the place of a block in
  * its table, a table style's regions reaching text and cells, the commands that set table, row and
  * cell properties, and column widths that follow the columns.
  */
final class TableFormatSpec extends AnyFlatSpec with Matchers:

  private final class Fixture(rows: Int, columns: Int, style: Option[StyleId]):
    val generator: NodeIdGenerator   = NodeIdGenerator.sequential("g")
    val resolver: FormatMarkResolver = FormatMarkResolver(tables = TablePlaces)
    private val resolved             = ExtensionResolver
      .resolve(
        FormatExtension.richText(generator, UnicodeTextBoundaries, resolver) ++ Vector(
          TableExtension(generator),
          TableFormatExtension(),
          new History()
        )
      )
      .getOrElse(fail("extensions"))
    private val root  = NodeId("root")
    private val head  = NodeId("head")
    private val cells = for
      row    <- 0 until rows
      column <- 0 until columns
      id = s"c$row$column"
      node <- Vector(
        TableCellNode(NodeId(id), Vector(NodeId(s"$id-p"))),
        ParagraphNode(NodeId(s"$id-p"), Vector(NodeId(s"$id-t"))),
        TextNode(NodeId(s"$id-t"), s"$row$column")
      )
    yield node
    val session: EditorSession = EditorSession
      .create(
        Document.unsafe(
          resolved.schema,
          root,
          Vector(
            RootNode(root, Vector(NodeId("t"), NodeId("after"))),
            TableNode(
              NodeId("t"),
              (0 until rows).map(row => NodeId(s"r$row")).toVector,
              header = false,
              Vector.fill(columns)(ColumnAlignment.Default),
              style.fold(FormatSet.empty)(value => FormatSet.of(TableStyle(value)))
            )
          ) ++ (0 until rows).map(row =>
            TableRowNode(
              NodeId(s"r$row"),
              (0 until columns).map(column => NodeId(s"c$row$column")).toVector
            )
          ) ++ cells ++ Vector(
            ParagraphNode(NodeId("after"), Vector(NodeId("after-t"))),
            TextNode(NodeId("after-t"), "")
          ) ++ (DefaultTemplate.headOf(head) +: DefaultTemplate.nodes),
          Some(head)
        ),
        resolved,
        resolved.sessionConfig(errorSink = error => fail(error.render))
      )
      .getOrElse(fail("session"))

    def context: FormatContext = resolver.contextOf(session.document)

    def bold(cell: String): Boolean =
      context.run(session.document, NodeId(s"$cell-t")).marks.contains(StandardMarks.Strong.markId)

    def shading(cell: String): Option[Int] =
      context.cell(session.document, NodeId(cell)).flatMap(_.shading).map(_.value)

    def caret(cell: String): Unit =
      session.update(
        _.select(RangeSelection.caret(Point.textBefore(NodeId(s"$cell-t"), 0))): Unit
      ) match
        case Right(_)    => ()
        case Left(error) => fail(error.render)

    def exec[A](command: EditorCommand[A], payload: A): CommandResult =
      session.dispatch(command, payload) match
        case Right(outcome) => outcome.result
        case Left(error)    => fail(error.render)

    def table: TableNode = session.document.node(NodeId("t")).collect { case t: TableNode => t }.get

  "A block in a cell" should "stand at the cell's row and column under its table's style" in {
    val fixture = Fixture(3, 2, Some(DefaultTemplate.GridTable4))
    val place   = TablePlaces.placeOf(fixture.session.document, NodeId("c21-p")).get
    (place.rows, place.columns, place.row, place.column) shouldBe (3, 2, 2, 1)
    place.style shouldBe Some(DefaultTemplate.GridTable4)
    TablePlaces.placeOf(fixture.session.document, NodeId("after")) shouldBe None
  }

  "The places of a long table" should "come from one grid per document (F-WL3-15)" in {
    val fixture  = Fixture(40, 5, Some(DefaultTemplate.GridTable4))
    val document = fixture.session.document
    val grid     = Tables.grid(document, NodeId("t")).get
    for
      row    <- 0 until 40
      column <- 0 until 5
    do
      val place = TablePlaces.placeOf(document, NodeId(s"c$row$column-p")).get
      (place.rows, place.columns, place.row, place.column) shouldBe (40, 5, row, column)
    // Each block's place came from the grid built once, not from a grid of its own.
    Tables.grid(document, NodeId("t")).get should be theSameInstanceAs grid
    // Another document has grids of its own and replaces the kept ones.
    val other = Fixture(2, 2, None).session.document
    Tables.grid(other, NodeId("t")).get.rowCount shouldBe 2
    val again = Tables.grid(document, NodeId("t")).get
    again should not be theSameInstanceAs(grid)
    again shouldBe grid
  }

  "A table style" should "make its first row bold and shade it, and band the rows below" in {
    val fixture = Fixture(4, 2, Some(DefaultTemplate.GridTable4))
    fixture.bold("c00") shouldBe true
    fixture.bold("c11") shouldBe false
    fixture.shading("c00") shouldBe Some(0x4472c4)
    // Word's look by default (LookDefault): first row and first column, bands of rows, none of
    // columns; the bands count from the row below the first, as LibreOffice does (BandStart,
    // D-WL160).
    fixture.shading("c11") shouldBe Some(0xd9e2f3)
    fixture.shading("c21") shouldBe None
    fixture.shading("c31") shouldBe Some(0xd9e2f3)
  }

  it should "give the table its borders and the default table style's margins" in {
    val fixture = Fixture(2, 2, Some(DefaultTemplate.TableGrid))
    val format  = fixture.context.table(fixture.session.document, NodeId("t")).format
    format.get(TableBorders).flatMap(_.insideVertical).map(_.style) shouldBe Some(
      BorderStyle.Single
    )
    TableLooks.margins(format, FormatSet.empty) shouldBe TableLooks.defaultMargins
  }

  "Table style options" should "switch the first row off" in {
    val fixture = Fixture(3, 2, Some(DefaultTemplate.GridTable4))
    fixture.caret("c00")
    fixture.exec(
      TableFormatCommands.FormatTable,
      TableFormatChange(
        TablePart.Table,
        FormatSet.of(TableStyleOptions(TableLook(firstRow = false)))
      )
    ) shouldBe CommandResult.Handled
    fixture.bold("c00") shouldBe false
  }

  "A row repeated as a header row" should "be formatted as the first row" in {
    val fixture = Fixture(3, 2, Some(DefaultTemplate.GridTable4))
    fixture.caret("c10")
    fixture.exec(
      TableFormatCommands.FormatTable,
      TableFormatChange(TablePart.Rows, FormatSet.of(RepeatHeaderRow(true)))
    )
    fixture.bold("c10") shouldBe true
  }

  "Setting the table style" should "name it on the table, and None go back to the default" in {
    val fixture = Fixture(2, 2, None)
    fixture.caret("c00")
    fixture.bold("c00") shouldBe false
    fixture.exec(TableFormatCommands.SetTableStyle, Some(DefaultTemplate.GridTable4))
    fixture.table.format.get(TableStyle).map(_.style) shouldBe Some(DefaultTemplate.GridTable4)
    fixture.bold("c00") shouldBe true
    fixture.exec(TableFormatCommands.SetTableStyle, None)
    fixture.table.format.get(TableStyle) shouldBe None
  }

  "Cell formatting" should "reach the shown cells of a selection and lie over the style" in {
    val fixture = Fixture(2, 3, Some(DefaultTemplate.GridTable4))
    fixture.exec(TableCommands.SelectCells, (NodeId("c10"), NodeId("c11")))
    fixture.exec(
      TableFormatCommands.FormatTable,
      TableFormatChange(TablePart.Cells, FormatSet.of(CellShading(Color.rgb(0xff0000))))
    )
    // Row 1 is the first band (BandStart, D-WL160): the cell left out keeps the band's shade.
    Vector("c10", "c11", "c12").map(fixture.shading) shouldBe Vector(
      Some(0xff0000),
      Some(0xff0000),
      Some(0xd9e2f3)
    )
  }

  it should "keep the sides of a style's borders that a cell does not state" in {
    val fixture = Fixture(2, 2, Some(DefaultTemplate.GridTable4))
    fixture.caret("c00")
    fixture.exec(
      TableFormatCommands.FormatTable,
      TableFormatChange(TablePart.Cells, FormatSet.of(CellBorders(top = Some(Border.none))))
    )
    val borders = fixture.context
      .cell(fixture.session.document, NodeId("c00"))
      .flatMap(_.format.get(CellBorders))
      .get
    borders.top shouldBe Some(Border.none)
    borders.bottom.map(_.style) shouldBe Some(BorderStyle.Single)
  }

  "Column widths" should "be set by the command and follow inserted and deleted columns" in {
    val fixture = Fixture(2, 3, None)
    val widths  = Vector(Length.points(100), Length.points(60), Length.points(40))
    fixture.exec(TableFormatCommands.SetColumnWidths, (NodeId("t"), widths))
    fixture.table.format.get(ColumnWidths).map(_.widths) shouldBe Some(widths)
    fixture.caret("c01")
    fixture.exec(TableCommands.InsertColumn, ColumnPosition.After)
    fixture.table.format.get(ColumnWidths).map(_.widths) shouldBe Some(
      Vector(Length.points(100), Length.points(30), Length.points(30), Length.points(40))
    )
    fixture.caret("c00")
    fixture.exec(TableCommands.DeleteColumn, ())
    fixture.table.format.get(ColumnWidths).map(_.widths) shouldBe Some(
      Vector(Length.points(30), Length.points(30), Length.points(40))
    )
  }

  they should "share what a table leaves to the columns without one" in {
    val format = FormatSet.of(ColumnWidths(Vector(Length.points(100))))
    TableLooks.columnWidths(format, 3, Length.points(300)) shouldBe Vector(
      Length.points(100),
      Length.points(100),
      Length.points(100)
    )
    TableLooks.columnWidths(FormatSet.empty, 2, Length.points(300)) shouldBe Vector(
      Length.points(150),
      Length.points(150)
    )
  }

  "The table looks index" should "redraw every node of a table whose rows moved" in {
    val fixture = Fixture(3, 2, Some(DefaultTemplate.GridTable4))
    val before  = fixture.session.state.fields(TableLooksIndex)
    fixture.caret("c00")
    fixture.exec(TableCommands.InsertRow, RowPosition.Above)
    val after = fixture.session.state.fields(TableLooksIndex)
    TableLooksIndex.invalidated(before, after) should contain allOf (
      NodeId("c21-p"),
      NodeId("c21-t"),
      NodeId("c11")
    )
    after shouldBe TableLooksIndex.compute(fixture.session.document)
  }

  it should "stay the same object while text in a cell is typed" in {
    val fixture = Fixture(2, 2, Some(DefaultTemplate.GridTable4))
    val before  = fixture.session.state.fields(TableLooksIndex)
    fixture.caret("c00")
    fixture.exec(RichText.InsertText, "x")
    (fixture.session.state.fields(TableLooksIndex) eq before) shouldBe true
  }

  it should "equal the index from scratch after merges, widths and new paragraphs" in {
    val fixture = Fixture(3, 3, Some(DefaultTemplate.TableGrid))
    fixture.exec(TableCommands.SelectCells, (NodeId("c00"), NodeId("c11")))
    fixture.exec(TableCommands.MergeCells, ())
    fixture.exec(
      TableFormatCommands.SetColumnWidths,
      (NodeId("t"), Vector.fill(3)(Length.points(40)))
    )
    fixture.caret("c22")
    fixture.exec(RichText.InsertParagraph, ())
    fixture.exec(TableCommands.DeleteColumn, ())
    fixture.session.state.fields(TableLooksIndex) shouldBe
      TableLooksIndex.compute(fixture.session.document)
  }

  "A dragged column edge" should "give one column what the next loses, and widen the table last" in {
    TableResize.moved(Vector(100.0, 60.0, 40.0), 0, 20) shouldBe Vector(120.0, 40.0, 40.0)
    TableResize.moved(Vector(100.0, 60.0, 40.0), 0, 80) shouldBe Vector(148.0, 12.0, 40.0)
    TableResize.moved(Vector(100.0, 60.0, 40.0), 1, -70) shouldBe Vector(100.0, 12.0, 88.0)
    TableResize.moved(Vector(100.0, 60.0, 40.0), 2, 30) shouldBe Vector(100.0, 60.0, 70.0)
    TableResize.moved(Vector(100.0, 60.0, 40.0), 3, 30) shouldBe Vector(100.0, 60.0, 40.0)
  }

  it should "be the end of a merged cell's area, or the column before its start" in {
    val fixture = Fixture(2, 3, None)
    fixture.exec(TableCommands.SelectCells, (NodeId("c00"), NodeId("c01")))
    fixture.exec(TableCommands.MergeCells, ())
    val grid = Tables.grid(fixture.session.document, NodeId("t")).get
    TableResize.edgeOf(grid, NodeId("c00"), atEnd = true) shouldBe Some(1)
    TableResize.edgeOf(grid, NodeId("c00"), atEnd = false) shouldBe None
    TableResize.edgeOf(grid, NodeId("c11"), atEnd = false) shouldBe Some(0)
    TableResize.stated(grid) shouldBe None
    fixture.exec(
      TableFormatCommands.SetColumnWidths,
      (NodeId("t"), TableResize.lengths(Vector(96.0, 48.0, 24.0)))
    )
    TableResize.stated(Tables.grid(fixture.session.document, NodeId("t")).get) shouldBe
      Some(Vector(96.0, 48.0, 24.0))
  }
