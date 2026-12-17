package ember.editor.document

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.json.*
import ember.editor.richtext.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import DocumentFixture.*

/** The JSON of the Word profile (docs/WORD-LEVEL-PLAN.md, 5.3 and WL2): every mark, property and
  * style of `ember-format` written and read back, on both platforms.
  */
final class DocumentJsonSpec extends AnyFlatSpec with Matchers:

  private val json = profile.json

  private def encoded(document: Document): String =
    DocumentJson
      .encodeToString(document, json)
      .fold(errors => fail(errors.map(_.message).mkString("; ")), identity)

  private def decoded(source: String): Document =
    DocumentJson
      .decodeString(source, schema, json)
      .fold(errors => fail(errors.map(_.message).mkString("; ")), _.document)

  private def roundTrip(document: Document): Unit =
    val first = encoded(document)
    val back  = decoded(first)
    back.inDocumentOrder.toVector shouldBe document.inDocumentOrder.toVector
    back.inHeadOrder.toVector shouldBe document.inHeadOrder.toVector
    encoded(back) shouldBe first

  "Every descriptor of ember-format" should "have a codec" in {
    FormatJsonCodecs.marks.codecs.map(_.markId).toSet shouldBe
      FormatMarks.descriptors.map(_.markId).toSet
    FormatJsonCodecs.properties.codecs.map(_.propertyId).toSet shouldBe
      BlockProperties.descriptors.map(_.propertyId).toSet
  }

  "A formatted document" should "come back from JSON as it was, head and template included" in {
    roundTrip(sample)
  }

  it should "come back with every property and mark there is" in {
    val tabs = TabStops(
      Vector(
        TabStop(pt(72)),
        TabStop(pt(144), TabAlign.Decimal, TabLeader.Dots),
        TabStop(pt(216), TabAlign.End, TabLeader.MiddleDot)
      ),
      Vector(pt(36))
    )
    val paragraph = FormatSet.of(
      Alignment(Align.Distribute),
      TextDirection(Direction.RightToLeft),
      IndentStart(pt(36)),
      IndentEnd(pt(-4.5)),
      FirstLineIndent(pt(12)),
      SpaceBefore(pt(3)),
      SpaceAfter(pt(9)),
      LineSpacing(LineRule.AtLeast(pt(15))),
      ContextualSpacing(true),
      KeepWithNext(false),
      KeepLines(true),
      PageBreakBefore(false),
      WidowControl(true),
      tabs,
      BorderTop(Border(BorderStyle.ThinThickSmallGap, pt(3), Color.Auto, pt(1))),
      BorderBottom(Border.none),
      BorderStart(Border(BorderStyle.Dotted)),
      BorderEnd(
        Border(BorderStyle.Wave, pt(0.75), Color.Rgb(0x2f5496, Some(ThemeColor("accent1", 0, 191))))
      ),
      BorderBetween(Border(BorderStyle.Single)),
      Shading(Color.Auto),
      ParagraphStyle(StyleId("ListParagraph")),
      OutlineLevel(7),
      Numbering.Numbered(NumberingId("bullets"), 2),
      SuppressHyphenation(true)
    )
    val marks = MarkSet.of(
      StandardMarks.Strong,
      StandardMarks.Emphasis,
      StandardMarks.Strike,
      MarkOff(StandardMarks.Underline.markId),
      FontFamily(FontName("Yu Gothic", Some("Yu Gothic"), Some("Arial"))),
      FontSize.halfPoints(21),
      TextColor(Color.Auto),
      Highlight(Color.rgb(0x00ff00)),
      VerticalPosition(Script.Subscript),
      CharacterSpacing(pt(-0.5)),
      Language(LanguageTag("zh-Hant-TW")),
      UnderlineStyle(UnderlineKind.DashDotDotHeavy, Color.rgb(0x123456)),
      CharacterStyle(StyleId("Hyperlink")),
      AllCaps,
      SmallCaps,
      Hidden,
      NoProof
    )
    roundTrip(
      document(
        Vector("a", "b"),
        Vector(
          ParagraphNode(id("a"), Vector(id("a.t")), paragraph),
          TextNode(id("a.t"), "everything", marks),
          ParagraphNode(
            id("b"),
            Vector(id("b.t")),
            FormatSet.of(
              Numbering.Unnumbered,
              LineSpacing(LineRule.Multiple(276)),
              OutlineLevel.BodyText
            )
          ),
          text("b.t", "not numbered")
        )
      )
    )
  }

  "A style sheet" should "keep its defaults and every field of its styles" in {
    val tableStyle = StyleNode.of(
      StyleId("GridTable4"),
      StyleKind.Table,
      name = "Grid Table 4",
      basedOn = Some(DefaultTemplate.TableNormal),
      format = StyleFormat(
        block = FormatSet.of(SpaceAfter(Length.zero)),
        marks = MarkSet.of(FontSize.points(10)),
        cell = FormatSet.of(CellVerticalAlignment(VerticalAlign.Center))
      ),
      regions = Map(
        TableRegion.FirstRow -> StyleFormat(
          marks = MarkSet.of(StandardMarks.Strong),
          cell = FormatSet.of(CellShading(Color.rgb(0x4472c4)))
        ),
        TableRegion.Band1Horizontal -> StyleFormat(cell = FormatSet.of(CellShading(Color.Auto)))
      ),
      rowBand = Some(2),
      columnBand = Some(1),
      gallery = true,
      priority = Some(49),
      hidden = true
    )
    val linked = StyleNode.of(
      StyleId("MyQuote"),
      StyleKind.Paragraph,
      name = "My quote",
      basedOn = Some(DefaultTemplate.Normal),
      next = Some(DefaultTemplate.Normal),
      linked = Some(StyleId("MyQuoteChar")),
      isDefault = false,
      format = StyleFormat(FormatSet.of(IndentStart(pt(18))), MarkSet.of(StandardMarks.Emphasis))
    )
    val styles = DefaultTemplate.styles ++ Vector(tableStyle, linked)
    roundTrip(
      document(
        Vector("a"),
        Vector(ParagraphNode(id("a"), Vector(id("a.t"))), text("a.t", "x")),
        StyleSheetNode.of(DefaultTemplate.defaults, styles) +: styles
      )
    )
  }

  it should "be written in a form a person can read" in {
    val style = StyleNode.of(
      StyleId("Strong"),
      StyleKind.Character,
      name = "Strong",
      format = StyleFormat(marks = MarkSet.of(StandardMarks.Strong, TextColor(Color.rgb(0x1f3864))))
    )
    val written = encoded(
      document(
        Vector("a"),
        Vector(ParagraphNode(id("a"), Vector(id("a.t"))), text("a.t", "x")),
        Vector(StyleSheetNode.of(StyleFormat.empty, Vector(style)), style)
      )
    )
    written should include(
      """{"id":"ember.style.Strong","type":"ember.format.style/1","codecVersion":1,""" +
        """"style":"Strong","kind":"character","name":"Strong","format":{"marks":[""" +
        """{"mark":"ember.format.text-color/1","color":"#1f3864"},""" +
        """{"mark":"ember.rich-text.strong/1"}]}}"""
    )
  }

  "A value the model refuses" should "be a decode error, not an exception" in {
    val at = DiagnosticPath.Root
    FormatJsonCodecs.fontSize.decode(JsonValue.obj("size" -> JsonValue.num(0)), at).isLeft shouldBe
      true
    FormatJsonCodecs.outlineLevel
      .decode(JsonValue.obj("level" -> JsonValue.num(12)), at)
      .isLeft shouldBe true
    FormatJsonCodecs.textColor
      .decode(JsonValue.obj("color" -> JsonValue.Str("#12")), at)
      .isLeft shouldBe true
    FormatJsonCodecs.alignment
      .decode(JsonValue.obj("align" -> JsonValue.Str("middle")), at)
      .isLeft shouldBe true
    FormatJsonCodecs.characterStyle
      .decode(JsonValue.obj("style" -> JsonValue.Str("two words")), at)
      .isLeft shouldBe true
    FormatJsonCodecs.spaceBefore
      .decode(JsonValue.obj("length" -> JsonValue.num(-1)), at)
      .isLeft shouldBe true
  }
