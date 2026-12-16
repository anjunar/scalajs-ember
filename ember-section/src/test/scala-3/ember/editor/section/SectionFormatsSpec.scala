package ember.editor.section

import ember.editor.core.*
import ember.editor.format.NumberFormat
import ember.editor.html.HtmlExport
import ember.editor.json.*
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
      PageVerticalAlignment(PageAlign.Center)
    )
  )

  private val document: Document =
    build(
      schema,
      Vector("p0", "s1", "p1", "s2", "p2"),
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
            PageNumbering(start = Some(7))
          )
        )
      ),
      Vector(first)
    ).fold(violations => fail(violations.map(_.render).mkString("; ")), identity)

  private def encoded(document: Document, json: JsonSupport = profile.json) =
    DocumentJson.encodeToString(document, json)

  "Every page property" should "have a codec" in {
    SectionJsonCodecs.properties.codecs.map(_.propertyId).toSet shouldBe
      PageProperties.types.map(_.propertyId).toSet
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
