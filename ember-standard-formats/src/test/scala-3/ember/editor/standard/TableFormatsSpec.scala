package ember.editor.standard

import ember.editor.code.CodeExtension
import ember.editor.core.*
import ember.editor.html.*
import ember.editor.image.{ImageExtension, MediaUrlPolicy}
import ember.editor.json.*
import ember.editor.link.{LinkExtension, LinkUrlPolicy}
import ember.editor.list.ListExtension
import ember.editor.markdown.*
import ember.editor.richtext.*
import ember.editor.table.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** Tables as JSON, Markdown and pasted HTML, and the semantic HTML of the standard node types -- on
  * Scala.js and on the JVM (FX2a).
  *
  * Until 2.1 these formats lived in `TableSupport` and the `*Support` objects of `ember-standard`,
  * next to the browser views, and so ran on Scala.js only. The JSON, Markdown and HTML import tests
  * came from `TableFormatSpec` unchanged but for the object they name. The view tests stayed there.
  *
  * Without a UI runtime there is no `DocumentView.renderToHtml` here, so [[SemanticHtml]] writes a
  * document from its [[HtmlSupport]] alone: enough to show that the semantics describe every node,
  * and to feed the HTML import with what the semantics say.
  */
final class TableFormatsSpec extends AnyFlatSpec with Matchers {

  private val generator = NodeIdGenerator.sequential("g")
  private val resolved  = ExtensionResolver
    .resolve(
      Vector(
        RichText(generator),
        ListExtension(generator),
        LinkExtension(generator),
        CodeExtension(generator),
        ImageExtension(generator, MediaUrlPolicy.default),
        TableExtension(generator)
      )
    )
    .getOrElse(fail("extensions"))

  private val root = NodeId("root")

  private val json     = StandardJsonSupport.everything() ++ TableFormats.json
  private val markdown = MarkdownSupports.everything() ++ TableFormats.markdownRules
  private val imports  = StandardHtmlImport
    .everything(LinkUrlPolicy.default, MediaUrlPolicy.default)
    .withRules(TableFormats.htmlImport*)

  private def cell(
      id: String,
      text: String,
      header: Boolean = false,
      alignment: ColumnAlignment = ColumnAlignment.Default
  ) =
    Vector(
      TableCellNode(NodeId(id), Vector(NodeId(s"$id-p")), header, alignment),
      ParagraphNode(NodeId(s"$id-p"), Vector(NodeId(s"$id-t"))),
      TextNode(NodeId(s"$id-t"), text)
    )

  /** `| A | B |` over `| 1 | 2 |`, the second column centred. */
  private val document: Document = Document.unsafe(
    resolved.schema,
    root,
    Vector(
      RootNode(root, Vector(NodeId("t"))),
      TableNode(
        NodeId("t"),
        Vector(NodeId("r0"), NodeId("r1")),
        header = true,
        Vector(ColumnAlignment.Default, ColumnAlignment.Center)
      ),
      TableRowNode(NodeId("r0"), Vector(NodeId("a"), NodeId("b"))),
      TableRowNode(NodeId("r1"), Vector(NodeId("c"), NodeId("d")))
    ) ++ cell("a", "A", header = true) ++ cell("b", "B", header = true, ColumnAlignment.Center) ++
      cell("c", "1") ++ cell("d", "2", alignment = ColumnAlignment.Center)
  )

  private def shape(document: Document): String =
    document.inDocumentOrder.collectFirst { case table: TableNode => table } match
      case None        => "-"
      case Some(table) =>
        val grid = Tables.grid(document, table.id).get
        val rows = grid.cells.map(_.map { value =>
          val text = document
            .subtreeOf(value.id)
            .flatMap(document.node)
            .collect { case run: TextNode => run.text }
            .mkString
          (if value.header then "*" else "") + text + (value.alignment match
            case ColumnAlignment.Default => ""
            case other                   => s"(${other.toString.head.toLower})")
        }.mkString("|"))
        rows.mkString(" / ")

  private def encodeMarkdown(document: Document): String =
    MarkdownCodec.encode(document, markdown).fold(error => fail(error.toString), _.source)

  private def decodeMarkdown(source: String): Document =
    MarkdownCodec
      .decode(
        source,
        resolved.schema,
        markdown,
        NodeIdGenerator.sequential("m"),
        root,
        MarkdownProfile.commonMarkSafeWithTables
      )
      .fold(error => fail(error.message), _.document)

  private def importHtml(html: String): Document =
    HtmlImport
      .imported(html, resolved.schema, imports, NodeIdGenerator.sequential("h"), root)
      .fold(error => fail(error.render), _.document)

  // ---------------------------------------------------------------------------------------
  // Semantic HTML
  // ---------------------------------------------------------------------------------------

  "The table semantics" should "describe table, tbody, tr, th and td" in {
    SemanticHtml.write(document, TableFormats.everything) shouldBe
      "<article><table><tbody><tr><th><p><span>A</span></p></th><th align=\"center\"><p>" +
      "<span>B</span></p></th></tr><tr><td><p><span>1</span></p></td><td align=\"center\"><p>" +
      "<span>2</span></p></td></tr></tbody></table></article>"
  }

  "Every standard node type" should "have semantics in the standard bundle" in {
    val source = Vector(
      "# Title",
      "",
      "Some *em* and **strong** text with [a link](https://example.com/a).",
      "",
      "> A quote",
      "",
      "- one",
      "- two",
      "",
      "3. three",
      "",
      "```scala",
      "val x = 1",
      "```",
      "",
      "![Alt](https://example.com/i.png)",
      "",
      "---",
      "",
      "| A | B |",
      "| --- | --: |",
      "| 1 | 2 |",
      ""
    ).mkString("\n")
    val decoded = decodeMarkdown(source)

    decoded.inDocumentOrder.filterNot(TableFormats.everything.knows).toVector shouldBe empty
    SemanticHtml.write(decoded, TableFormats.everything) shouldBe
      "<article><h1><span>Title</span></h1><p><span>Some </span><span><em>em</em></span>" +
      "<span> and </span><span><strong>strong</strong></span><span> text with </span>" +
      "<a href=\"https://example.com/a\"><span>a link</span></a><span>.</span></p>" +
      "<blockquote><p><span>A quote</span></p></blockquote>" +
      "<ul><li><p><span>one</span></p></li><li><p><span>two</span></p></li></ul>" +
      "<ol start=\"3\"><li><p><span>three</span></p></li></ol>" +
      "<pre class=\"language-scala\"><code><span>val x = 1</span></code></pre>" +
      "<p><img src=\"https://example.com/i.png\" alt=\"Alt\"></p><hr>" +
      "<table><tbody><tr><th><p><span>A</span></p></th><th align=\"right\"><p><span>B</span>" +
      "</p></th></tr><tr><td><p><span>1</span></p></td><td align=\"right\"><p><span>2</span>" +
      "</p></td></tr></tbody></table></article>"
  }

  it should "keep its Markdown through semantic HTML and the HTML import" in {
    val source = Vector(
      "# Title",
      "",
      "Some *em* and **strong** text with [a link](https://example.com/a).",
      "",
      "> A quote",
      "",
      "- one",
      "- two",
      "",
      "```scala",
      "val x = 1",
      "```",
      "",
      "![Alt](https://example.com/i.png)",
      "",
      "---",
      "",
      "| A | B |",
      "| --- | :---: |",
      "| 1 | 2 |",
      ""
    ).mkString("\n")
    val first  = decodeMarkdown(source)
    val second = importHtml(SemanticHtml.write(first, TableFormats.everything))

    encodeMarkdown(second) shouldBe encodeMarkdown(first)
  }

  "A document with a table" should "round-trip through JSON, Markdown and HTML on this platform" in {
    val viaJson = DocumentJson
      .decodeString(
        DocumentJson.encodeToString(document, json).fold(errors => fail(errors.toString), identity),
        resolved.schema,
        json
      )
      .fold(errors => fail(errors.toString), _.document)
    val viaMarkdown = decodeMarkdown(encodeMarkdown(viaJson))
    val viaHtml     = importHtml(SemanticHtml.write(viaMarkdown, TableFormats.everything))

    viaJson shouldBe document
    shape(viaMarkdown) shouldBe "*A|*B(c) / 1|2(c)"
    shape(viaHtml) shouldBe "*A|*B(c) / 1|2(c)"
    encodeMarkdown(viaHtml) shouldBe encodeMarkdown(document)
  }

  // ---------------------------------------------------------------------------------------
  // JSON
  // ---------------------------------------------------------------------------------------

  "JSON" should "round-trip a table completely" in {
    val text =
      DocumentJson.encodeToString(document, json).fold(errors => fail(errors.toString), identity)
    val decoded = DocumentJson
      .decodeString(text, resolved.schema, json)
      .fold(errors => fail(errors.toString), _.document)

    decoded.inDocumentOrder.toVector shouldBe document.inDocumentOrder.toVector
  }

  it should "refuse an unknown alignment" in {
    val text = DocumentJson
      .encodeToString(document, json)
      .fold(errors => fail(errors.toString), identity)
      .replace("\"center\"", "\"diagonal\"")

    DocumentJson.decodeString(text, resolved.schema, json) shouldBe a[Left[?, ?]]
  }

  // ---------------------------------------------------------------------------------------
  // Markdown
  // ---------------------------------------------------------------------------------------

  "Markdown" should "write a GFM table" in {
    MarkdownCodec.encode(document, markdown).map(_.source) shouldBe
      Right("| A | B |\n| --- | :---: |\n| 1 | 2 |\n")
  }

  it should "read it back into the same table" in {
    val decoded = decodeMarkdown(encodeMarkdown(document))

    shape(decoded) shouldBe shape(document)
    shape(decoded) shouldBe "*A|*B(c) / 1|2(c)"
  }

  it should "report a cell with two paragraphs as a loss" in {
    val session =
      EditorSession.create(document, resolved, resolved.sessionConfig()).getOrElse(fail("session"))
    session.update(_.select(RangeSelection.caret(Point.textBefore(NodeId("c-t"), 1))): Unit)
    session.dispatch(RichText.InsertParagraph)

    MarkdownCodec.encode(session.document, markdown) shouldBe a[Left[?, ?]]
    MarkdownCodec
      .encode(session.document, markdown, LossPolicy.AllowLossy)
      .map(_.losses.length) shouldBe Right(1)
  }

  it should "stay a paragraph under the plain CommonMark profile" in {
    MarkdownCodec
      .decode("| A |\n| - |", resolved.schema, markdown, NodeIdGenerator.sequential("m"), root)
      .fold(error => fail(error.message), result => shape(result.document)) shouldBe "-"
  }

  // ---------------------------------------------------------------------------------------
  // HTML import
  // ---------------------------------------------------------------------------------------

  // ---------------------------------------------------------------------------------------
  // Merged cells (C-WL7)
  // ---------------------------------------------------------------------------------------

  /** The test table with `A` spanning both header columns and `B`'s cell covered and empty. */
  private val merged: Document =
    def update(id: String, change: EditorNode => EditorNode)(nodes: Vector[EditorNode]) =
      nodes.map(node => if node.id == NodeId(id) then change(node) else node)
    val nodes = document.inDocumentOrder.toVector
    Document.unsafe(
      resolved.schema,
      root,
      update("a", { case cell: TableCellNode => cell.withFormat(FormatSet.of(ColumnSpan(2))) })(
        update("b", { case cell: TableCellNode => cell.withFormat(FormatSet.of(Covered)) })(
          update("b-t", { case run: TextNode => run.copy(text = "") })(nodes)
        )
      )
    )

  "A merged area" should "write colspan and rowspan on its first cell and hide the covered ones" in {
    SemanticHtml.write(merged, TableFormats.everything) should startWith(
      "<article><table><tbody><tr><th colspan=\"2\"><p><span>A</span></p></th>" +
        "<th align=\"center\" hidden=\"\"><p><span></span></p></th></tr>"
    )
  }

  it should "round-trip through JSON with its spans" in {
    val text =
      DocumentJson.encodeToString(merged, json).fold(errors => fail(errors.toString), identity)
    text should include(""""format":[{"property":"ember.table.column-span/1","columns":2}]""")
    text should include(""""format":[{"property":"ember.table.covered/1"}]""")
    DocumentJson
      .decodeString(text, resolved.schema, json)
      .fold(errors => fail(errors.toString), _.document)
      .inDocumentOrder
      .toVector shouldBe merged.inDocumentOrder.toVector
  }

  it should "be a loss in Markdown, which writes the covered cell as the empty cell it is" in {
    MarkdownCodec.encode(merged, markdown) shouldBe a[Left[?, ?]]
    val lossy = MarkdownCodec
      .encode(merged, markdown, LossPolicy.AllowLossy)
      .fold(error => fail(error.toString), identity)
    lossy.losses.length shouldBe 1
    lossy.source should startWith("| A |  |\n")
  }

  "Pasted HTML" should "become a table with its header and alignment" in {
    val result = importHtml(
      "<table><thead><tr><th>A</th><th align=\"right\">B</th></tr></thead>" +
        "<tbody><tr><td>1</td><td align=\"right\"><b>2</b></td></tr></tbody></table>"
    )

    shape(result) shouldBe "*A|*B(r) / 1|2(r)"
  }

  it should "keep a caption's absence honest" in {
    val result = HtmlImport
      .imported(
        "<table><caption>Titel</caption><tr><td>x</td></tr></table>",
        resolved.schema,
        imports,
        NodeIdGenerator.sequential("h"),
        root
      )
      .fold(error => fail(error.render), identity)

    shape(result.document) shouldBe "x"
    result.diagnostics.map(_.render).mkString should include("caption")
  }

  it should "be squared up once it enters a session" in {
    val pasted = importHtml("<table><tr><td>a</td><td>b</td></tr><tr><td>c</td></tr></table>")

    val session = EditorSession
      .create(
        RichText.emptyDocument(resolved.schema, generator).toOption.get,
        resolved,
        resolved.sessionConfig()
      )
      .getOrElse(fail("session"))
    session.update { tx =>
      tx.restore(pasted, None): Unit
    }

    // A restore is a document replacement: every node is new to the session, so the rules run.
    shape(session.document) should (equal("a|b / c|") or equal("a|b / c"))
  }

  it should "keep its column alignment once it enters a session" in {
    // Until 2.1 only the cells took `align`; the session's normalisation copies the table's
    // alignments onto the cells, and reset them.
    val pasted = importHtml(
      "<table><tr><th>A</th><th>B</th></tr><tr><td>1</td><td align=\"right\">2</td></tr></table>"
    )

    val session = EditorSession
      .create(
        RichText.emptyDocument(resolved.schema, generator).toOption.get,
        resolved,
        resolved.sessionConfig()
      )
      .getOrElse(fail("session"))
    session.update { tx =>
      tx.restore(pasted, None): Unit
    }

    shape(session.document) shouldBe "*A|*B(r) / 1|2(r)"
    encodeMarkdown(session.document) shouldBe "| A | B |\n| --- | ---: |\n| 1 | 2 |\n"
  }

  "The standard bundles" should "not contain tables unless asked" in {
    // X01: "normale Editoren ziehen das Modul nicht herein".
    ImageSemantics.everything.entries.exists(_.nodeType == TableNode) shouldBe false
    TableFormats.everything.entries.exists(_.nodeType == TableNode) shouldBe true
  }
}

/** A document as HTML from its semantics alone, in the content profile: what a server or a JVM
  * clipboard would write without a UI runtime. Test code, not a renderer: no pretty printing, no
  * entities beyond the five that matter.
  */
private object SemanticHtml:

  private val void = Set("img", "br", "hr")

  def write(document: Document, support: HtmlSupport): String =
    val out = new StringBuilder

    def attributes(values: Vector[HtmlAttribute]): String =
      values.map(value => s""" ${value.name}="${escape(value.value)}"""").mkString

    def node(id: NodeId): Unit =
      val current = document.node(id).getOrElse(sys.error(s"no node ${id.value}"))
      support.shapeOf(current, RenderProfile.Content) match
        case Some(HtmlShape.Element(tag, attrs, inner, _, _)) =>
          out ++= s"<$tag${attributes(attrs)}>"
          if !void(tag) then
            inner.foreach(name => out ++= s"<$name>")
            document.childrenOf(id).foreach(node)
            inner.reverse.foreach(name => out ++= s"</$name>")
            out ++= s"</$tag>"
        case Some(HtmlShape.TextRun(tag, value, attrs, marks, _)) =>
          out ++= s"<$tag${attributes(attrs)}>"
          marks.foreach(name => out ++= s"<$name>")
          out ++= escape(value)
          marks.reverse.foreach(name => out ++= s"</$name>")
          out ++= s"</$tag>"
        case None => sys.error(s"no semantics for ${current.getClass.getSimpleName}")

    node(document.rootId)
    out.result()

  private def escape(value: String): String =
    value
      .replace("&", "&amp;")
      .replace("<", "&lt;")
      .replace(">", "&gt;")
      .replace("\"", "&quot;")
      .replace("'", "&#39;")
