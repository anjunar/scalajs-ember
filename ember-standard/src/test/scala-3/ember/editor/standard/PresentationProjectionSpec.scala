package ember.editor.standard

import ember.editor.core.*
import ember.editor.html.*
import ember.editor.richtext.*
import ember.editor.ui.*
import com.anjunar.scalaee.ui.ssr.SsrRoot
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** A shape's presentation in the editor and in the HTML output (docs/WORD-LEVEL-PLAN.md, C-WL9).
  *
  * The semantics here stand for what WL2's format resolver will hand over: a paragraph whose format
  * says "centred" is presented with `text-align`, a strong run in colour.
  */
final class PresentationProjectionSpec extends AnyFlatSpec with Matchers:

  private final case class Centred(on: Boolean) extends FormatProperty:
    def propertyId: PropertyId = PropertyId("test.centred/1")

  private val centredKey = PropertyKey.of[Centred](PropertyId("test.centred/1"))

  private val paragraph: HtmlSemantics[ParagraphNode] = new HtmlSemantics[ParagraphNode]:
    val nodeType: NodeType[ParagraphNode] = ParagraphNode

    def shapeOf(node: ParagraphNode, profile: RenderProfile): HtmlShape =
      val base = ParagraphSemantics.paragraph.shapeOf(node, profile)
      base match
        case element: HtmlShape.Element if node.format.get(centredKey).exists(_.on) =>
          element.copy(presentation = Vector(Css.textAlign(CssTextAlign.Center)))
        case other => other

  private val text: HtmlSemantics[TextNode] = new HtmlSemantics[TextNode]:
    val nodeType: NodeType[TextNode] = TextNode

    def shapeOf(node: TextNode, profile: RenderProfile): HtmlShape =
      ParagraphSemantics.text.shapeOf(node, profile) match
        case run: HtmlShape.TextRun if node.marks.contains(StandardMarks.Strong.markId) =>
          run.copy(presentation = Vector(Css.color(CssColor.rgb(0xcc0000))))
        case other => other

  private val views =
    ViewSupport.semantic(HtmlSupport.of(ParagraphSemantics.root, paragraph, text))

  private val root = NodeId("root")

  private def open(): EditorSession =
    val generator = NodeIdGenerator.sequential("g")
    val resolved  = ExtensionResolver
      .resolve(Vector(RichText(generator)))
      .getOrElse(fail("extensions"))
    val document = Document.unsafe(
      resolved.schema,
      root,
      Vector(
        RootNode(root, Vector(NodeId("p0"))),
        ParagraphNode(NodeId("p0"), Vector(NodeId("t0")), FormatSet.of(Centred(true))),
        TextNode(NodeId("t0"), "laut", MarkSet.of(StandardMarks.Strong))
      )
    )
    EditorSession
      .create(
        document,
        resolved,
        resolved.sessionConfig(errorSink = error => fail(error.render))
      )
      .getOrElse(fail("session"))

  "The HTML output" should "write a shape's presentation as its style" in {
    val html = DocumentView.renderToHtml(open().document, views)
    html should include("""<p style="text-align: center">""")
    html should include("""<span style="color: #cc0000"><strong>laut</strong></span>""")
  }

  "The editor" should "write it through setStyle and follow its changes" in {
    val editor = open()
    val cursor = new SsrRoot()
    DocumentView.mount(editor, cursor, views): Unit
    cursor.collectHtml() should include("text-align: center")

    editor.update { tx =>
      tx.replace(NodeId("p0"), ParagraphNode(NodeId("p0"), Vector(NodeId("t0")))): Unit
      tx.replace(NodeId("t0"), TextNode(NodeId("t0"), "laut")): Unit
    }

    val after = cursor.collectHtml()
    after should not include "text-align"
    after should not include "color"
    after should include("laut")
  }
