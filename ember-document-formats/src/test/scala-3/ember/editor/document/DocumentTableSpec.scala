package ember.editor.document

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.html.*
import ember.editor.json.DocumentJson
import ember.editor.richtext.*
import ember.editor.table.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import DocumentFixture.*

/** Tables in the formats of the Word profile (docs/WORD-LEVEL-PLAN.md, 5.5 and WL3): the JSON of
  * table, row and cell properties, the HTML of a styled table with merged cells in the editor and
  * in the output, and Word's tables pasted with their merged cells, widths and borders. Run on both
  * platforms.
  */
final class DocumentTableSpec extends AnyFlatSpec with Matchers:

  private val line =
    Border(BorderStyle.Single, Length.emu(Length.PerPoint / 2), Color.rgb(0x112233))

  /** A table of two rows: `a` spans both columns of the first row, `b` and `c` below. */
  private val styled = document(
    Vector("t"),
    Vector(
      TableNode(
        id("t"),
        Vector(id("r0"), id("r1")),
        header = false,
        Vector(ColumnAlignment.Default, ColumnAlignment.Default),
        FormatSet.of(
          TableStyle(DefaultTemplate.GridTable4),
          ColumnWidths(Vector(pt(100), pt(50))),
          TableAlignment(TableAlign.Center)
        )
      ),
      TableRowNode(id("r0"), Vector(id("a"), id("x")), FormatSet.of(RowHeight(pt(20)))),
      TableRowNode(id("r1"), Vector(id("b"), id("c"))),
      TableCellNode(id("a"), Vector(id("a.p")), format = FormatSet.of(ColumnSpan(2))),
      ParagraphNode(id("a.p"), Vector(id("a.t"))),
      text("a.t", "head"),
      TableCellNode(id("x"), Vector(id("x.p")), format = FormatSet.of(Covered)),
      ParagraphNode(id("x.p"), Vector(id("x.t"))),
      text("x.t", ""),
      TableCellNode(
        id("b"),
        Vector(id("b.p")),
        format = FormatSet.of(
          CellBorders(bottom = Some(line)),
          CellMargins(CellSpace(pt(1), pt(2), pt(3), pt(4))),
          CellVerticalAlignment(VerticalAlign.Center)
        )
      ),
      ParagraphNode(id("b.p"), Vector(id("b.t"))),
      text("b.t", "left"),
      TableCellNode(id("c"), Vector(id("c.p"))),
      ParagraphNode(id("c.p"), Vector(id("c.t"))),
      text("c.t", "right")
    )
  )

  "Table, row and cell properties" should "come back from JSON" in {
    val withAll = document(
      Vector("t"),
      Vector(
        TableNode(
          id("t"),
          Vector(id("r")),
          header = true,
          Vector(ColumnAlignment.Default),
          FormatSet.of(
            TableStyle(DefaultTemplate.TableGrid),
            TableStyleOptions(TableLook(lastRow = true, columnBands = false)),
            TableWidth(TableMeasure.Percent(80)),
            TableIndent(pt(-5)),
            TableBorders(top = Some(line), insideVertical = Some(Border.none)),
            TableCellMargins(CellSpace(pt(0), pt(5), pt(0), pt(5))),
            TableLayout(TableLayoutKind.Fixed),
            ColumnWidths(Vector(pt(120)))
          )
        ),
        TableRowNode(
          id("r"),
          Vector(id("c")),
          FormatSet.of(
            RowHeight(pt(30), HeightRule.Exactly),
            RowKeepTogether(true),
            RepeatHeaderRow(true)
          )
        ),
        TableCellNode(
          id("c"),
          Vector(id("c.p")),
          header = true,
          format = FormatSet.of(
            CellBorders(start = Some(line)),
            CellMargins(CellSpace(pt(1), pt(1), pt(1), pt(1))),
            CellShading(Color.rgb(0xeeeeee))
          )
        ),
        ParagraphNode(id("c.p"), Vector(id("c.t"))),
        text("c.t", "cell")
      )
    )
    val first = DocumentJson
      .encodeToString(withAll, profile.json)
      .fold(errors => fail(errors.map(_.message).mkString("; ")), identity)
    val back = DocumentJson
      .decodeString(first, schema, profile.json)
      .fold(errors => fail(errors.map(_.message).mkString("; ")), _.document)
    back.inDocumentOrder.toVector shouldBe withAll.inDocumentOrder.toVector
  }

  private def shapeOf(node: String, shown: RenderProfile): HtmlShape.Element =
    profile.html.shapeIn(styled.node(id(node)).get, styled, shown) match
      case Some(element: HtmlShape.Element) => element
      case other                            => fail(s"$node: $other")

  private def style(node: String, shown: RenderProfile = RenderProfile.Editor): String =
    Css.styleText(shapeOf(node, shown).presentation)

  "A styled table" should "collapse its borders, take its columns' widths and stand centred" in {
    style("t") shouldBe
      "border-collapse: collapse; width: 150pt; margin-left: auto; margin-right: auto"
    style("r0") should include("height: 20pt")
  }

  it should "draw a merged cell over both columns, with the first row's look of its style" in {
    val head = shapeOf("a", RenderProfile.Editor)
    head.attributes.find(_.name == "colspan").map(_.value) shouldBe Some("2")
    style("a") should include("width: 150pt")
    style("a") should include("background-color: #4472c4")
    shapeOf("x", RenderProfile.Editor).attributes.exists(_.name == "hidden") shouldBe true
    // The first row's text is white, by the region of the table style, and strong.
    style("a.p") should include("color: #ffffff")
    profile.html.shapeIn(styled.node(id("a.t")).get, styled, RenderProfile.Editor) match
      case Some(run: HtmlShape.TextRun) => run.marks.toString should include("strong")
      case other                        => fail(other.toString)
  }

  it should "give a cell its own borders and margins over the table's" in {
    val cell = style("b")
    cell should include("border-bottom: 0.5pt solid #112233")
    cell should include("padding-top: 1pt")
    cell should include("padding-left: 2pt")
    cell should include("vertical-align: middle")
    cell should include("width: 100pt")
    // The grid line of the style where the cell states none.
    cell should include("border-top: 0.5pt solid #8eaadb")
  }

  it should "write the same table to the output, without the cells an area covers" in {
    val html = HtmlExport.render(styled, profile.html).getOrElse(fail("no shape"))
    html should startWith(
      "<table style=\"border-collapse: collapse; width: 150pt; margin-left: auto"
    )
    html should include("colspan=\"2\"")
    html should not include ("hidden")
    "<td".r.findAllIn(html).size shouldBe 3
  }

  // ---------------------------------------------------------------------------------------
  // Word's tables
  // ---------------------------------------------------------------------------------------

  private def imported(source: String): Document =
    HtmlImport
      .imported(
        source,
        schema,
        profile.htmlImport,
        NodeIdGenerator.sequential("i"),
        root,
        profile.htmlPolicy
      )
      .fold(error => fail(error.render), _.document)

  private def grid(document: Document): TableGrid =
    document.inDocumentOrder
      .collectFirst { case table: TableNode => table }
      .flatMap(table => Tables.grid(document, table.id))
      .getOrElse(fail("no table"))

  private def textOf(document: Document, cell: TableCellNode): String =
    document
      .subtreeOf(cell.id)
      .flatMap(document.node)
      .collect { case run: TextNode => run.text }
      .mkString

  /** The grid as text: `~` for a covered cell, `{rows x columns}` behind the first of an area. */
  private def merged(document: Document): String =
    grid(document).cells
      .map(_.map { cell =>
        if cell.covered then "~"
        else
          val spans =
            if cell.rowSpan > 1 || cell.columnSpan > 1 then s"{${cell.rowSpan}x${cell.columnSpan}}"
            else ""
          textOf(document, cell) + spans
      }.mkString("|"))
      .mkString(" / ")

  "A paste from Word" should "keep a table's merged cells as covered cells" in {
    val document = imported(
      """<table class=MsoTableGrid border=1 cellspacing=0 cellpadding=0 style='border-collapse:collapse;border:none'>
        |<tr><td colspan=2 valign=top style='width:300pt;border:solid windowtext 1.0pt;padding:0cm 5.4pt 0cm 5.4pt'><p class=MsoNormal>wide</p></td><td rowspan=2 style='width:100pt'><p class=MsoNormal>tall</p></td></tr>
        |<tr><td style='width:200pt;border:solid windowtext 1.0pt;border-top:none;padding:0cm 5.4pt 0cm 5.4pt'><p class=MsoNormal>a</p></td><td style='width:100pt'><p class=MsoNormal>b</p></td></tr>
        |</table>""".stripMargin
    )
    merged(document) shouldBe "wide{1x2}|~|tall{2x1} / a|b|~"
    grid(document).table.format.get(ColumnWidths).map(_.widths) shouldBe Some(
      Vector(pt(200), pt(100), pt(100))
    )
    val a = grid(document).cellAt(1, 0).get
    // Word's default margins, 0 and 5.4 pt, are no margins of the cell.
    a.format.get(CellMargins) shouldBe None
    val borders = a.format.get(CellBorders).get
    borders.top shouldBe Some(Border.none)
    borders.bottom.map(_.style) shouldBe Some(BorderStyle.Single)
  }

  it should "read back what the output wrote, merged cells included" in {
    val html     = HtmlExport.render(styled, profile.html).getOrElse(fail("no shape"))
    val document = imported(html)
    merged(document) shouldBe "head{1x2}|~ / left|right"
    grid(document).table.format.get(ColumnWidths).map(_.widths) shouldBe Some(
      Vector(pt(100), pt(50))
    )
  }
