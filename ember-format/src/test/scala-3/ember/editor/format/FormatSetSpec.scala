package ember.editor.format

import ember.editor.core.*
import ember.editor.richtext.StandardMarks.{Strong, Underline}
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** The vocabulary and the resolver by themselves, as spike S-WL5 tested its prototypes: the
  * properties read through their companions, the numbering under one id, tab stops that add up,
  * `MarkOff` as a level, the diagnostics of the resolver, and the toggle command of section 5.3.1.
  */
final class FormatSetSpec extends AnyFlatSpec with Matchers:

  private def tw(value: Int): Length = Length.twips(value)

  "A length" should "hold the units of DOCX without a remainder" in {
    tw(720).toEmu shouldBe 457200
    Length.points(1).toEmu shouldBe 12700
    FontSize.halfPoints(21).size.toEmu shouldBe 133350
    Length.points(12) shouldBe tw(240)
    tw(-360).isNegative shouldBe true
  }

  "A format set" should "give a property by its companion, with its type" in {
    val format = FormatSet.of(Alignment(Align.Center), IndentStart(tw(720)))
    format.get(Alignment).map(_.align) shouldBe Some(Align.Center)
    format.get(IndentStart).map(_.length) shouldBe Some(tw(720))
    format.get(SpaceAfter) shouldBe None
    (format - Alignment.propertyId).get(Alignment) shouldBe None
    (format - SpaceAfter.propertyId) shouldBe format
    format.ids shouldBe Vector(Alignment.propertyId, IndentStart.propertyId)
  }

  it should "keep the two forms of numbering under one id" in {
    val numbered = FormatSet.of(Numbering.Numbered(NumberingId("list"), 0))
    (numbered + Numbering.Unnumbered).properties shouldBe Vector(Numbering.Unnumbered)
    numbered.get(Numbering) shouldBe Some(Numbering.Numbered(NumberingId("list"), 0))
  }

  it should "keep body text and an outline level under one id, body text no level" in {
    val level = FormatSet.of(OutlineLevel(1))
    (level + OutlineLevel.BodyText).properties shouldBe Vector(OutlineLevel.BodyText)
    (level + OutlineLevel.BodyText).get(OutlineLevel) shouldBe None
    level.get(OutlineLevel) shouldBe Some(OutlineLevel(1))
  }

  "The vocabulary" should "have one id per property and per mark, each a versioned wire name" in {
    val properties = BlockProperties.descriptors.map(_.propertyId.value)
    properties.distinct shouldBe properties
    properties.foreach(id => id should fullyMatch regex "ember\\.format\\.[a-z-]+/1")
    val marks = FormatMarks.descriptors.map(_.markId.value)
    marks.distinct shouldBe marks
    marks.foreach(id => id should fullyMatch regex "ember\\.format\\.[a-z-]+/1")
    PropertyTypes.of(BlockProperties.descriptors*).isRight shouldBe true
  }

  it should "refuse values that cannot be" in {
    an[EditorContractViolation] should be thrownBy SpaceBefore(tw(-1))
    an[EditorContractViolation] should be thrownBy FontSize(Length.zero)
    an[EditorContractViolation] should be thrownBy OutlineLevel(10)
    an[EditorContractViolation] should be thrownBy Numbering.Numbered(NumberingId("l"), 9)
    an[EditorContractViolation] should be thrownBy LineSpacing(LineRule.Multiple(0))
    an[EditorContractViolation] should be thrownBy Color.rgb(0x1000000)
    LineSpacing.hundredths(115) shouldBe LineSpacing(LineRule.Multiple(276))
  }

  it should "toggle what ECMA-376 toggles, and override the rest" in {
    val toggles = FormatMarks.types.types.collect {
      case t if t.resolution == MarkResolution.Toggle => t.markId
    }.toSet
    toggles shouldBe Set(
      Strong.markId,
      ember.editor.richtext.StandardMarks.Emphasis.markId,
      ember.editor.richtext.StandardMarks.Strike.markId,
      AllCaps.markId,
      SmallCaps.markId,
      Hidden.markId
    )
    FormatMarks.types.isValued(FontSize.markId) shouldBe true
    FormatMarks.types.isValued(AllCaps.markId) shouldBe false
  }

  "Tab stops" should "add up over three levels in whatever way the levels are grouped" in {
    val first  = TabStops(Vector(TabStop(tw(1000)), TabStop(tw(2000))))
    val second = TabStops(Vector(TabStop(tw(3000), TabAlign.End)), Vector(tw(1000)))
    val third  = TabStops(Vector(TabStop(tw(1000), TabAlign.Center)), Vector(tw(3000), tw(4000)))
    val left   = third.over(second.over(first))
    val right  = third.over(second).over(first)
    left shouldBe right
    left match
      case TabStops(stops, _) =>
        stops shouldBe Vector(TabStop(tw(1000), TabAlign.Center), TabStop(tw(2000)))
      case other => fail(other.toString)
  }

  "An \"off\" as a level" should "displace its mark and be displaced by it" in {
    val bold    = MarkLayers.put(MarkSet.empty, Strong)
    val notBold = MarkLayers.put(bold, MarkOff.of(Strong))
    notBold shouldBe MarkSet.of(MarkOff.of(Strong))
    MarkLayers.put(notBold, Strong) shouldBe bold
    MarkOff.stated(bold, Strong.markId) shouldBe Some(true)
    MarkOff.stated(notBold, Strong.markId) shouldBe Some(false)
    MarkOff.stated(MarkSet.empty, Strong.markId) shouldBe None
    MarkLayers.put(bold, Underline) shouldBe MarkSet.of(Strong, Underline)
  }

  it should "leave nothing structural in what a view reads" in {
    MarkLayers.effective(
      MarkSet.of(Strong, MarkOff.of(Underline), CharacterStyle(StyleId("Emphasis")))
    ) shouldBe MarkSet.of(Strong)
  }

  "The resolver" should "say what it met that a document should not hold, and resolve all the same" in {
    def sid(value: String) = StyleId(value)
    val sheet              = StyleSheet(styles =
      Vector(
        StyleNode.of(sid("A"), StyleKind.Paragraph, basedOn = Some(sid("B"))),
        StyleNode.of(sid("B"), StyleKind.Paragraph, basedOn = Some(sid("A"))),
        StyleNode.of(sid("Orphan"), StyleKind.Paragraph, basedOn = Some(sid("Gone")))
      )
    )
    val resolver          = FormatResolver(sheet)
    def of(style: String) =
      resolver.paragraph(ParagraphInput(FormatSet.of(ParagraphStyle(sid(style))))).diagnostics
    of("A") shouldBe Vector(FormatDiagnostic.BasedOnCycle(sid("B")))
    of("Orphan") shouldBe Vector(FormatDiagnostic.BasedOnIgnored(sid("Orphan"), sid("Gone")))
    of("Nowhere") shouldBe Vector(
      FormatDiagnostic.MissingStyle(StyleKind.Paragraph, sid("Nowhere"))
    )
    val numbered = ParagraphInput(FormatSet.of(Numbering.Numbered(NumberingId("none"), 3)))
    resolver.paragraph(numbered).diagnostics shouldBe Vector(
      FormatDiagnostic.MissingNumbering(NumberingId("none"), 3)
    )
    resolver.paragraph(numbered).numbering shouldBe Some(
      Numbering.Numbered(NumberingId("none"), 3)
    )
  }

  it should "name the paragraph style that applies, the default where a paragraph names none" in {
    val normal = StyleNode.of(StyleId("Normal"), StyleKind.Paragraph, isDefault = true)
    val quote  =
      StyleNode.of(StyleId("Quote"), StyleKind.Paragraph, basedOn = Some(StyleId("Normal")))
    val resolver = FormatResolver(StyleSheet(styles = Vector(normal, quote)))
    resolver.paragraph(ParagraphInput()).style shouldBe Some(StyleId("Normal"))
    resolver
      .paragraph(ParagraphInput(FormatSet.of(ParagraphStyle(StyleId("Quote")))))
      .style shouldBe Some(StyleId("Quote"))
    resolver.chainOf(StyleId("Quote")).map(_.styleId) shouldBe Vector(
      StyleId("Normal"),
      StyleId("Quote")
    )
    FormatResolver(StyleSheet.empty).paragraph(ParagraphInput()).style shouldBe None
  }

  it should "give the same result from its cache as from a fresh resolver" in {
    val loud = StyleNode.of(
      StyleId("Loud"),
      StyleKind.Paragraph,
      format = StyleFormat(FormatSet.of(Alignment(Align.Center)), MarkSet.of(Strong))
    )
    val sheet     = StyleSheet(styles = Vector(loud))
    val resolver  = FormatResolver(sheet)
    val paragraph = ParagraphInput(FormatSet.of(ParagraphStyle(StyleId("Loud"))))
    val first     = resolver.paragraph(paragraph)
    (1 to 2000).foreach(n => resolver.paragraph(ParagraphInput(FormatSet.of(IndentStart(tw(n))))))
    resolver.paragraph(paragraph) shouldBe first
    resolver.paragraph(paragraph) shouldBe FormatResolver(sheet).paragraph(paragraph)
    resolver.run(paragraph, RunInput()).bold shouldBe true
    first.alignment shouldBe Align.Center
  }

  "The toggle command" should "never write an \"off\" where no style is" in {
    val resolver  = FormatResolver(StyleSheet())
    val paragraph = ParagraphInput()
    val once      = StyleAwareToggle.toggled(
      MarkSet.empty,
      Strong,
      resolver.inherited(paragraph, RunInput(), Strong.markId)
    )
    once shouldBe MarkSet.of(Strong)
    val twice = StyleAwareToggle.toggled(
      once,
      Strong,
      resolver.inherited(paragraph, RunInput(once), Strong.markId)
    )
    twice shouldBe MarkSet.empty
  }

  it should "write an \"off\" in a bold style, and take it away again" in {
    val loud = StyleNode.of(
      StyleId("Loud"),
      StyleKind.Paragraph,
      format = StyleFormat(marks = MarkSet.of(Strong))
    )
    val resolver  = FormatResolver(StyleSheet(styles = Vector(loud)))
    val paragraph = ParagraphInput(FormatSet.of(ParagraphStyle(StyleId("Loud"))))
    resolver.inherited(paragraph, RunInput(), Strong.markId) shouldBe true
    val once = StyleAwareToggle.toggled(MarkSet.empty, Strong, inherited = true)
    once shouldBe MarkSet.of(MarkOff.of(Strong))
    resolver.run(paragraph, RunInput(once)).marks shouldBe MarkSet.empty
    val twice = StyleAwareToggle.toggled(
      once,
      Strong,
      resolver.inherited(paragraph, RunInput(once), Strong.markId)
    )
    twice shouldBe MarkSet.empty
    resolver.run(paragraph, RunInput(twice)).marks shouldBe MarkSet.of(Strong)
    // A mark the style gives anyway is redundant, and the command still does what was asked.
    StyleAwareToggle.toggled(MarkSet.of(Strong), Strong, inherited = true) shouldBe MarkSet.of(
      MarkOff.of(Strong)
    )
  }

  it should "write the mark where two bold styles have toggled each other off" in {
    val sheet = StyleSheet(styles =
      Vector(
        StyleNode.of(
          StyleId("P"),
          StyleKind.Paragraph,
          format = StyleFormat(marks = MarkSet.of(Strong))
        ),
        StyleNode.of(
          StyleId("C"),
          StyleKind.Character,
          format = StyleFormat(marks = MarkSet.of(Strong))
        )
      )
    )
    val resolver  = FormatResolver(sheet)
    val paragraph = ParagraphInput(FormatSet.of(ParagraphStyle(StyleId("P"))))
    val styled    = MarkSet.of(CharacterStyle(StyleId("C")))
    resolver.inherited(paragraph, RunInput(styled), Strong.markId) shouldBe false
    val once = StyleAwareToggle.toggled(styled, Strong, inherited = false)
    once shouldBe MarkSet.of(CharacterStyle(StyleId("C")), Strong)
    resolver.run(paragraph, RunInput(once)).marks shouldBe MarkSet.of(Strong)
  }
