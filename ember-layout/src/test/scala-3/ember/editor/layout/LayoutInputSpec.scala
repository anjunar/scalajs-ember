package ember.editor.layout

import ember.editor.core.*
import ember.editor.document.{DocumentProfile, ProfileAddition}
import ember.editor.format.*
import ember.editor.richtext.*
import ember.editor.section.*
import ember.editor.table.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** What the composer reads from a document of the Word profile: its sections in pixels and the
  * rules of its blocks from their resolved formats.
  */
final class LayoutInputSpec extends AnyFlatSpec with Matchers:

  private val profile = new DocumentProfile(
    additions = Vector(
      ProfileAddition(
        "pages",
        generator => Vector(SectionExtension(generator)),
        SectionJsonCodecs.json,
        SectionHtml.html
      )
    )
  )

  private val schema: Schema =
    ExtensionResolver
      .resolve(profile.extensions(NodeIdGenerator.sequential("g")))
      .fold(errors => fail(errors.map(_.render).mkString("; ")), _.schema)

  private def id(value: String) = NodeId(value)

  private def run(name: String, value: String): TextNode = TextNode(id(name), value)

  private val document: Document =
    val template = DefaultTemplate.nodes
    val nodes    = Vector(
      RootNode(id("root"), Vector("h", "p", "q", "t", "s", "r", "x").map(id)),
      HeadingNode(id("h"), Vector(id("h.t")), HeadingLevel.H1),
      run("h.t", "Title"),
      ParagraphNode(id("p"), Vector(id("p.a"), id("p.b"), id("p.c"))),
      run("p.a", "before"),
      BreakNode(id("p.b"), BreakKind.Page),
      run("p.c", "after"),
      ParagraphNode(
        id("q"),
        Vector(id("q.t")),
        FormatSet.of(PageBreakBefore(true), WidowControl(false))
      ),
      run("q.t", "new page"),
      TableNode(id("t"), Vector(id("t.r")), header = false),
      TableRowNode(id("t.r"), Vector(id("t.c"))),
      TableCellNode(id("t.c"), Vector(id("t.p"))),
      ParagraphNode(id("t.p"), Vector(id("t.t"))),
      run("t.t", "cell"),
      SectionNode(
        id("s"),
        FormatSet.of(SectionBreak(SectionStart.OddPage), PageSize.A4.turned, SectionColumns(2))
      ),
      ParagraphNode(id("r"), Vector(id("r.t"))),
      run("r.t", "landscape"),
      ThematicBreakNode(id("x"))
    ) ++ (HeadNode(id("head"), template.collect { case part: HeadPartNode => part.id }) +: template)
    Document
      .build(schema, id("root"), nodes, Some(id("head")))
      .fold(violations => fail(violations.map(_.render).mkString("; ")), identity)

  private val input = LayoutInput.of(document, FormatContext.of(document))

  "The input of a document" should "have its sections with their pages in pixels" in {
    input.sections.map(_.start) shouldBe Vector(SectionStart.NextPage, SectionStart.OddPage)
    input.sections.map(_.node) shouldBe Vector(None, Some(id("s")))
    val a4 = input.sections.head.geometry
    a4.width shouldBe 793.7 +- 0.1
    a4.height shouldBe 1122.5 +- 0.1
    a4.bodyWidth shouldBe 604.7 +- 0.1
    input.sections(1).geometry.width shouldBe a4.height
    input.sections(1).columns.length shouldBe 2
    val gap = Px.of(Length.emu(Length.PerMillimetre * 125 / 10))
    input.sections(1).columns(1).x shouldBe (input.sections(1).columns(0).width + gap) +- 0.01
    input.order shouldBe Vector("h", "p", "q", "t", "r", "x").map(id)
  }

  it should "read the rules of each block from its resolved format" in {
    val blocks = input.sections.flatMap(_.blocks).map(block => block.id.value -> block).toMap

    blocks("h").rules shouldBe BlockRules(keepWithNext = true, keepLines = true)
    blocks("h").kind shouldBe BlockKind.Text
    blocks("p").forced shouldBe true
    blocks("p").rules shouldBe BlockRules()
    blocks("q").rules shouldBe BlockRules(widowControl = false, pageBreakBefore = true)
    blocks("t").kind shouldBe BlockKind.Rows
    blocks("x").kind shouldBe BlockKind.Atom
  }
