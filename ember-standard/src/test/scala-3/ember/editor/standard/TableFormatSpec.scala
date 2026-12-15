package ember.editor.standard

import ember.editor.code.CodeExtension
import ember.editor.core.*
import ember.editor.html.*
import ember.editor.image.{ImageExtension, MediaUrlPolicy}
import ember.editor.link.LinkExtension
import ember.editor.list.ListExtension
import ember.editor.richtext.*
import ember.editor.table.*
import ember.editor.ui.*
import com.anjunar.scalaee.ui.ssr.SsrRoot
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** Tables as views (X01).
  *
  * The JSON, Markdown and HTML import tests moved with the formats to `TableFormatsSpec` in
  * `ember-standard-formats` (FX2a), where they run on Scala.js and the JVM.
  */
final class TableFormatSpec extends AnyFlatSpec with Matchers {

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

  // ---------------------------------------------------------------------------------------
  // HTML
  // ---------------------------------------------------------------------------------------

  "A table" should "render as table, tbody, tr, th and td" in {
    val html = DocumentView.renderToHtml(document, TableSupport.views)
    val tags = html.replaceAll("<!--.*?-->", "")

    tags.replace("<span>", "").replace("</span>", "") shouldBe
      "<article><table><tbody><tr><th><p>A</p></th><th align=\"center\"><p>B</p></th></tr>" +
      "<tr><td><p>1</p></td><td align=\"center\"><p>2</p></td></tr></tbody></table></article>"
  }

  it should "carry node ids in the editor profile and project through a session" in {
    val session =
      EditorSession.create(document, resolved, resolved.sessionConfig()).getOrElse(fail("session"))
    val cursor = new SsrRoot()
    DocumentView.mount(session, cursor, TableSupport.views, RenderProfile.Editor)

    cursor.collectHtml() should include("data-ember-node=\"b\"")

    session.update(_.select(RangeSelection.caret(Point.textBefore(NodeId("d-t"), 1))): Unit)
    session.dispatch(TableCommands.InsertRow, RowPosition.Below)

    cursor.collectHtml().split("<tr").length - 1 shouldBe 3
  }

  "The standard bundles" should "not contain tables unless asked" in {
    // X01: "normale Editoren ziehen das Modul nicht herein".
    ImageSupport.everything.entries.exists(_.nodeType == TableNode) shouldBe false
    TableSupport.everything.entries.exists(_.nodeType == TableNode) shouldBe true
  }
}
