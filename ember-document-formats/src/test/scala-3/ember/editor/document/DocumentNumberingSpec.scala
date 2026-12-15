package ember.editor.document

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.html.*
import ember.editor.json.DocumentJson
import ember.editor.list.*
import ember.editor.richtext.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import DocumentFixture.*

/** Numbering in the formats of the Word profile (docs/WORD-LEVEL-PLAN.md, 5.4 and WL3): the JSON of
  * definitions, lists and restarts, Word's list paragraphs read as lists, and the HTML of a
  * numbered list in the editor and in the output. Run on both platforms.
  */
final class DocumentNumberingSpec extends AnyFlatSpec with Matchers:

  private def roundTrip(document: Document): Unit =
    val first = DocumentJson
      .encodeToString(document, profile.json)
      .fold(errors => fail(errors.map(_.message).mkString("; ")), identity)
    val back = DocumentJson
      .decodeString(first, schema, profile.json)
      .fold(errors => fail(errors.map(_.message).mkString("; ")), _.document)
    back.inDocumentOrder.toVector shouldBe document.inDocumentOrder.toVector
    back.inHeadOrder.toVector shouldBe document.inHeadOrder.toVector

  private val legal = NumberingDefinitionNode(
    NumberingDefinitionNode.nodeIdOf(NumberingId("legal")),
    NumberingId("legal"),
    Vector(
      NumberingLevel(
        NumberFormat.UpperRoman,
        "Article %1",
        start = 3,
        suffix = LevelSuffix.Space,
        labelMarks = MarkSet.of(StandardMarks.Strong),
        block = FormatSet.of(IndentStart(pt(18))),
        linkedStyle = Some(StyleId("Heading1"))
      ),
      NumberingLevel(
        NumberFormat.DecimalZero,
        "%1.%2",
        restart = LevelRestart.Never,
        suffix = LevelSuffix.Nothing,
        legal = true
      ),
      NumberingLevel(NumberFormat.NoNumber, "", restart = LevelRestart.AfterLevel(0))
    ),
    "Legal"
  )

  "Numbering" should "come back from JSON: definitions, a list's definition and a restart" in {
    val sheet = DefaultTemplate.numberingNode
    roundTrip(
      document(
        Vector("l", "p"),
        Vector(
          ListNode(
            id("l"),
            Vector(id("i")),
            ListKind.Ordered,
            format = FormatSet.of(ListNumbering(NumberingId("legal"), continues = true))
          ),
          ListItemNode(id("i"), Vector(id("i.p"))),
          ParagraphNode(id("i.p"), Vector(id("i.t"))),
          text("i.t", "item"),
          ParagraphNode(
            id("p"),
            Vector(id("p.t")),
            FormatSet.of(Numbering.Numbered(NumberingId("legal"), 1), NumberingRestart(4))
          ),
          text("p.t", "numbered")
        ),
        DefaultTemplate.nodes.map {
          case node: NumberingSheetNode if node.id == sheet.id =>
            node.copy(children = node.children :+ legal.id)
          case other => other
        } :+ legal
      )
    )
  }

  // ---------------------------------------------------------------------------------------
  // Word's lists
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

  private def label(text: String): String =
    s"""<![if !supportLists]><span style='mso-list:Ignore'>$text<span style='font:7.0pt "Times New Roman"'>&nbsp;&nbsp;&nbsp; </span></span><![endif]>"""

  private def item(text: String, level: Int, list: String, mark: String): String =
    s"""<p class=MsoListParagraphCxSpMiddle style='margin-left:${36 * level}pt;text-indent:-18pt;mso-list:$list level$level lfo1'>${label(
        mark
      )}$text<o:p></o:p></p>
"""

  /** The lists of a document as text: `ol(numbers)[a, b ul[c]]`. */
  private def shape(document: Document, id: NodeId): String =
    document.node(id) match
      case Some(list: ListNode) =>
        val tag  = if list.kind == ListKind.Ordered then "ol" else "ul"
        val name = list.format.get(ListNumbering).fold("")(found => s"(${found.definition.value})")
        val from = if list.start != 1 then s"@${list.start}" else ""
        s"$tag$name$from[" + list.children.map(shape(document, _)).mkString(", ") + "]"
      case Some(entry: ListItemNode)  => entry.children.map(shape(document, _)).mkString(" ")
      case Some(block: ParagraphNode) =>
        block.children.flatMap(document.node).collect { case run: TextNode => run.text }.mkString
      case other => other.toString

  "A paste from Word" should "turn its list paragraphs into lists, by level, without labels" in {
    val document = imported(
      "<p class=MsoNormal>before</p>\n" +
        item("one", 1, "l0", "1.") + item("one a", 2, "l0", "a.") + item("two", 1, "l0", "2.") +
        "<p class=MsoNormal>between</p>\n" +
        item("dot", 1, "l1", "·") + item("ring", 2, "l1", "o") +
        item("first", 1, "l2", "3.") +
        item("outline", 1, "l3", "1.1.")
    )
    val blocks = document.childrenOf(root)
    blocks.map(shape(document, _)) shouldBe Vector(
      "before",
      "ol(numbers)[one ol[one a], two]",
      "between",
      "ul(bullets)[dot ul[ring]]",
      "ol(numbers)@3[first]",
      "ol(outline)[outline]"
    )
    // Word's paragraph style for a run of list paragraphs.
    val one = document.inDocumentOrder.collectFirst {
      case block: ParagraphNode if shape(document, block.id) == "one" => block
    }
    one.flatMap(_.format.get(ParagraphStyle)).map(_.style) shouldBe Some(StyleId("ListParagraph"))
  }

  it should "lose the label of a heading Word numbers, and keep its text" in {
    val document = imported(
      """<h1 style='mso-list:l4 level1 lfo3'><![if !supportLists]><span style='mso-list:Ignore'>1<span>&nbsp;&nbsp;</span></span><![endif]>Introduction</h1>"""
    )
    document.inDocumentOrder.collect { case run: TextNode => run.text }.mkString shouldBe
      "Introduction"
  }

  // ---------------------------------------------------------------------------------------
  // HTML of a numbered list
  // ---------------------------------------------------------------------------------------

  private val list = document(
    Vector("l"),
    Vector(
      ListNode(
        id("l"),
        Vector(id("i1"), id("i2")),
        ListKind.Ordered,
        format = FormatSet.of(ListNumbering(DefaultTemplate.Numbers))
      ),
      ListItemNode(id("i1"), Vector(id("p1"))),
      ParagraphNode(id("p1"), Vector(id("p1.t"))),
      text("p1.t", "one"),
      ListItemNode(id("i2"), Vector(id("p2"))),
      ParagraphNode(id("p2"), Vector(id("p2.t"))),
      text("p2.t", "two")
    )
  )

  private def shapeOf(node: String, shown: RenderProfile): HtmlShape.Element =
    profile.html.shapeIn(list.node(id(node)).get, list, shown) match
      case Some(element: HtmlShape.Element) => element
      case other                            => fail(s"$node: $other")

  "A numbered list" should "show its labels in the editor and lay itself out by its paragraphs" in {
    shapeOf("p1", RenderProfile.Editor).attributes
      .find(_.name == "data-ember-label")
      .map(
        _.value
      ) shouldBe Some("1.")
    shapeOf("p2", RenderProfile.Editor).attributes
      .find(_.name == "data-ember-label")
      .map(
        _.value
      ) shouldBe Some("2.")
    Css.styleText(shapeOf("p1", RenderProfile.Editor).presentation) should include(
      "margin-left: 36pt; text-indent: -18pt"
    )
    Css.styleText(shapeOf("l", RenderProfile.Editor).presentation) should include("padding-left: 0")
    Css.styleText(shapeOf("i1", RenderProfile.Editor).presentation) should include("display: flex")
  }

  it should "be a list its reader numbers in the output, without labels or a level's indents" in {
    val html = HtmlExport.render(list, profile.html).getOrElse(fail("no shape"))
    html should startWith("<ol><li><p style=\"")
    html should not include ("data-ember-label")
    html should not include ("margin-left: 36pt")
    html should not include ("padding-left")
  }
