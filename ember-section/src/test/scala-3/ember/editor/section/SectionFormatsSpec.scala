package ember.editor.section

import ember.editor.core.*
import ember.editor.format.NumberFormat
import ember.editor.html.HtmlExport
import ember.editor.json.*
import ember.editor.richtext.ParagraphNode
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import SectionTestKit.*

/** The JSON and HTML of sections (docs/WORD-LEVEL-PLAN.md, 5.2.3 and 5.3.3), and the profile's
  * additions that carry them (D-WL77).
  */
final class SectionFormatsSpec extends AnyFlatSpec with Matchers:

  private val schema: Schema = open()._1.document.schema

  private val first = FirstSectionNode(
    FirstSectionNode.fixedId,
    FormatSet.of(
      PageSize.Letter,
      PageMargins.Wide.copy(gutter = Length.millimetres(5)),
      SectionColumns(2, separator = true),
      PageNumbering(NumberFormat.LowerRoman, Some(1)),
      TitlePage(true),
      PageVerticalAlignment(PageAlign.Center),
      LineNumbering(5, 3, Some(Length.millimetres(4)), LineNumberRestart.EachSection),
      Hyphenation(zone = Some(Length.millimetres(5)), limit = 2, caps = false)
    )
  )

  private val document: Document =
    build(
      schema,
      Vector("p0", "s1", "p1", "s2", "p2", "p3"),
      pages ++ Vector(
        SectionNode.of(NodeId("s1"), SectionStart.Continuous),
        SectionNode(
          NodeId("s2"),
          FormatSet.of(
            SectionBreak(SectionStart.OddPage),
            PageSize.A4.turned,
            SectionColumns(
              2,
              widths = Vector(Length.millimetres(150), Length.millimetres(87)),
              spaces = Vector(Length.millimetres(10))
            ),
            PageNumbering(start = Some(7)),
            LineNumbering.off
          )
        ),
        ParagraphNode(NodeId("p3"), Vector.empty, FormatSet.of(SuppressLineNumbers(true)))
      ),
      Vector(first)
    ).fold(violations => fail(violations.map(_.render).mkString("; ")), identity)

  private def encoded(document: Document, json: JsonSupport = profile.json) =
    DocumentJson.encodeToString(document, json)

  "Every page property" should "have a codec" in {
    SectionJsonCodecs.properties.codecs.map(_.propertyId).toSet shouldBe
      (PageProperties.types ++ PageProperties.paragraphTypes ++ PageProperties.pictureTypes)
        .map(_.propertyId)
        .toSet
  }

  "A document with sections" should "come back from JSON as it was" in {
    val text =
      encoded(document).fold(errors => fail(errors.map(_.message).mkString("; ")), identity)
    val back = DocumentJson
      .decodeString(text, schema, profile.json)
      .fold(errors => fail(errors.map(_.message).mkString("; ")), _.document)

    back.inDocumentOrder.toVector shouldBe document.inDocumentOrder.toVector
    back.inHeadOrder.toVector shouldBe document.inHeadOrder.toVector
    encoded(back) shouldBe Right(text)
    text should include("\"setup\"")
    text should include("\"start\":\"oddPage\"")
    text should include("\"format\":\"lowerRoman\"")
    text should include("\"countBy\":5")
    text should include("\"restart\":\"eachSection\"")
    text should include("\"caps\":false")
    Hyphenation
      .of(back) shouldBe Hyphenation(zone = Some(Length.millimetres(5)), limit = 2, caps = false)
  }

  it should "give each section the line numbers it says or the section before says (WL9)" in {
    val first = LineNumbering(5, 3, Some(Length.millimetres(4)), LineNumberRestart.EachSection)

    LineNumbering.of(document) shouldBe Vector(first, first, LineNumbering.off)
    LineNumbering.any(document) shouldBe true
    LineNumbering.of(open()._1.document) shouldBe Vector(LineNumbering.off)
  }

  "Line numbers" should "refuse what Word's dialog refuses" in {
    an[EditorContractViolation] should be thrownBy LineNumbering(countBy = 101)
    an[EditorContractViolation] should be thrownBy LineNumbering(start = 0)
    an[EditorContractViolation] should be thrownBy
      LineNumbering(distance = Some(Length.millimetres(-1)))
    LineNumbering(countBy = 3).shows(6) shouldBe true
    LineNumbering(countBy = 3).shows(7) shouldBe false
    LineNumbering.off.shows(0) shouldBe false
  }

  "A floating picture's place" should "go through JSON, and refuse what Word does not place" in {
    val codec = SectionJsonCodecs.floating
    val value = Floating(
      FloatAxis(FloatFrom.Margin, align = Some(FloatAlign.Center)),
      FloatAxis(FloatFrom.Paragraph, Length.millimetres(5)),
      FloatWrap.Behind,
      FloatDistances(top = Length.millimetres(1), end = Length.millimetres(2))
    )
    val json = JsonValue.obj(codec.encode(value)*)
    codec.decode(json, DiagnosticPath.Root) shouldBe Right(value)
    json.fields.map(_._1) shouldBe Vector(
      "acrossFrom",
      "acrossAlign",
      "downFrom",
      "down",
      "wrap",
      "distanceTop",
      "distanceEnd"
    )
    val plain = JsonValue.obj(codec.encode(Floating())*)
    plain.fields.map(_._1) shouldBe Vector("acrossFrom", "downFrom", "wrap")
    codec.decode(plain, DiagnosticPath.Root) shouldBe Right(Floating())
    codec
      .decode(
        JsonValue.obj(codec.encode(Floating()).map {
          case ("downFrom", _) => "downFrom" -> JsonValue.Str("column")
          case other           => other
        }*),
        DiagnosticPath.Root
      )
      .isLeft shouldBe true
    an[EditorContractViolation] should be thrownBy Floating(horizontal = FloatAxis(FloatFrom.Line))
    an[EditorContractViolation] should be thrownBy
      Floating(distances = FloatDistances(start = Length.millimetres(-1)))
  }

  "A section" should "refuse a paragraph's property, and take its line numbers" in {
    val made = build(
      schema,
      Vector("p0", "s1", "p1"),
      paragraph("p0", "a") ++ paragraph("p1", "b") :+
        SectionNode(NodeId("s1"), FormatSet.of(SuppressLineNumbers(true)))
    )
    made.isLeft shouldBe true
  }

  it should "keep the setups it read" in {
    val sections = Sections.of(document)

    sections.map(_.start) shouldBe Vector(
      SectionStart.NextPage,
      SectionStart.Continuous,
      SectionStart.OddPage
    )
    sections(1).setup.size shouldBe PageSize.Letter
    sections(1).setup.titlePage shouldBe true
    sections(2).setup.size shouldBe PageSize.A4.turned
    sections(2).setup.numbering shouldBe PageNumbering(start = Some(7))
    sections(2).setup.verticalAlign shouldBe PageAlign.Center
  }

  "The Word profile without the pages' addition" should "not know sections" in {
    plain.json.codecFor(SectionNode.typeId) shouldBe None
    encoded(document, plain.json).isLeft shouldBe true
    profile.json.codecFor(SectionNode.typeId) should not be empty
    plain
      .extensions(NodeIdGenerator.sequential("x"))
      .map(_.id) should not contain SectionExtension.id
  }

  "The HTML of a document with sections" should "start a page where a section does" in {
    val html = HtmlExport.render(document, profile.html).getOrElse(fail("a node without a shape"))

    "break-before: page".r.findAllMatchIn(html).length shouldBe 1
    html should include("Zweite Seite")
    html should not include "data-ember"
  }
