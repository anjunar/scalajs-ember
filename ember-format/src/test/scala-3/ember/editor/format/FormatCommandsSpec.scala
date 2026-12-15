package ember.editor.format

import ember.editor.core.*
import ember.editor.richtext.*
import ember.editor.richtext.StandardMarks.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** The commands of docs/WORD-LEVEL-PLAN.md, 5.3.7, the default template and Enter's following
  * style, in a session of the Word profile's formatting.
  */
final class FormatCommandsSpec extends AnyFlatSpec with Matchers:

  private val H1     = DefaultTemplate.heading(1)
  private val Normal = DefaultTemplate.Normal
  private val Title  = StyleId("Title")
  private val centre = Alignment(Align.Center)

  private def paragraph(id: String, format: FormatSet = FormatSet.empty): ParagraphNode =
    ParagraphNode(NodeId(id), Vector(NodeId("t" + id.drop(1))), format)

  // ---------------------------------------------------------------------------------------
  // The extension and the template
  // ---------------------------------------------------------------------------------------

  "The format extension" should "contribute the head, the styles, the vocabulary and the index" in {
    val f      = new FormatFixture("Hallo")
    val schema = f.resolved.schema
    schema.markTypes.knows(FontSize.markId) shouldBe true
    schema.markTypes.knows(Strong.markId) shouldBe true
    schema.propertyTypes.knows(ParagraphStyle.propertyId) shouldBe true
    f.usage shouldBe StyleUsage.compute(f.document)
    f.usage.blocks shouldBe Map(NodeId("p0") -> Some(Normal))
  }

  "An empty document" should "hold the default template in its head" in {
    val generator = NodeIdGenerator.sequential("e")
    val resolved  = ExtensionResolver.resolve(FormatExtension.richText(generator)).toOption.get
    val document  = FormatExtension.emptyDocument(resolved.schema, generator).toOption.get
    StyleSheet.of(document) shouldBe DefaultTemplate.sheet
    document.headId.map(document.childrenOf) shouldBe Some(DefaultTemplate.parts)
    NumberingCatalog.of(document).definitions.keySet shouldBe DefaultTemplate.definitions
      .map(_.definition)
      .toSet
    val resolver = FormatResolver(StyleSheet.of(document))
    val normal   = resolver.run(ParagraphInput(), RunInput())
    normal.font shouldBe Some(FontName("Calibri"))
    normal.size shouldBe Some(Length.points(11))
    resolver.paragraph(ParagraphInput()).diagnostics shouldBe empty
  }

  "The default template" should "resolve its headings as Word 2013 to 2021 shows them (D-WL29)" in {
    val resolver = FormatResolver(DefaultTemplate.sheet)
    val one      = resolver.run(ParagraphInput(FormatSet.of(ParagraphStyle(H1))), RunInput())
    one.font shouldBe Some(FontName("Calibri Light"))
    one.size shouldBe Some(Length.points(16))
    one.bold shouldBe false
    val four = resolver.run(
      ParagraphInput(FormatSet.of(ParagraphStyle(DefaultTemplate.heading(4)))),
      RunInput()
    )
    four.italic shouldBe true
    four.size shouldBe Some(Length.points(11))
    val block = resolver.paragraph(ParagraphInput(FormatSet.of(ParagraphStyle(H1))))
    block.format.get(KeepWithNext) shouldBe Some(KeepWithNext(true))
    block.format.get(SpaceAfter) shouldBe Some(SpaceAfter(Length.zero))
    block.format.get(OutlineLevel) shouldBe Some(OutlineLevel(1))
    DefaultTemplate.sheet.styles.map(_.styleId).distinct.size shouldBe DefaultTemplate.styles.size
    for kind <- Vector(StyleKind.Paragraph, StyleKind.Character, StyleKind.Table) do
      DefaultTemplate.sheet.default(kind) should not be empty
  }

  // ---------------------------------------------------------------------------------------
  // Marks with a value
  // ---------------------------------------------------------------------------------------

  "SetMark over a range" should "put the value on the selected text only" in {
    val f = new FormatFixture("Hallo Welt!")
    f.selectRange(("t0", 6), ("t0", 10))
    f.dispatch(FormatCommands.SetMark, FontSize.points(14)).wasHandled shouldBe true
    f.runs().map(run => (run.text, run.marks.get(FontSize.markId))) shouldBe Vector(
      ("Hallo ", None),
      ("Welt", Some(FontSize.points(14))),
      ("!", None)
    )
    f.dispatch(FormatCommands.SetMark, FontSize.points(9))
    f.runs().map(_.marks.get(FontSize.markId)) shouldBe
      Vector(None, Some(FontSize.points(9)), None)
    f.dispatch(FormatCommands.ClearMark, FontSize.markId)
    f.runs().map(_.text) shouldBe Vector("Hallo Welt!")
  }

  "SetMark at a caret" should "go into the typing marks and onto the next text" in {
    val f = new FormatFixture("Hallo")
    f.caretAt("t0", 5)
    f.dispatch(FormatCommands.SetMark, TextColor(Color.rgb(0xff0000)))
    f.typingMarks match
      case TypingMarksValue.Explicit(marks, _) =>
        marks.get(TextColor.markId) shouldBe Some(TextColor(Color.rgb(0xff0000)))
      case other => fail(other.toString)
    f.dispatch(RichText.InsertText, "!")
    f.runs().map(run => (run.text, run.marks.contains(TextColor.markId))) shouldBe
      Vector(("Hallo", false), ("!", true))
  }

  // ---------------------------------------------------------------------------------------
  // Block properties
  // ---------------------------------------------------------------------------------------

  "SetBlockFormat" should "format every text block of the selection and ClearBlockFormat undo it" in {
    val f = new FormatFixture("eins", "zwei", "drei")
    f.selectRange(("t0", 2), ("t1", 2))
    f.dispatch(FormatCommands.SetBlockFormat, centre)
    f.blocksOfBody.map(f.context.ownFormat(_).get(Alignment)) shouldBe
      Vector(Some(centre), Some(centre), None)
    f.dispatch(FormatCommands.ClearBlockFormat, Alignment.propertyId)
    f.blocksOfBody.map(f.context.ownFormat) shouldBe Vector.fill(3)(FormatSet.empty)
  }

  // ---------------------------------------------------------------------------------------
  // Styles
  // ---------------------------------------------------------------------------------------

  "ApplyStyle" should "make a block a heading of the style's level, and a paragraph again" in {
    val f = new FormatFixture("Kapitel")
    f.caretAt("t0", 3)
    f.dispatch(FormatCommands.ApplyStyle, H1)
    f.node("p0") shouldBe Some(HeadingNode(NodeId("p0"), Vector(NodeId("t0")), HeadingLevel.H1))
    f.usage.blocks(NodeId("p0")) shouldBe Some(H1)
    f.dispatch(FormatCommands.ApplyStyle, Title)
    f.node("p0") shouldBe Some(paragraph("p0", FormatSet.of(ParagraphStyle(Title))))
    f.dispatch(FormatCommands.ApplyStyle, Normal)
    // The default style is the absence of the property.
    f.node("p0") shouldBe Some(paragraph("p0"))
  }

  it should "keep the block's direct formatting" in {
    val f = new FormatFixture("Kapitel")
    f.replace(paragraph("p0", FormatSet.of(centre)))
    f.caretAt("t0", 0)
    f.dispatch(FormatCommands.ApplyStyle, H1)
    f.node("p0") shouldBe Some(
      HeadingNode(NodeId("p0"), Vector(NodeId("t0")), HeadingLevel.H1, FormatSet.of(centre))
    )
  }

  it should "put a character style on the selected text" in {
    val f = new FormatFixture("Siehe hier")
    f.selectRange(("t0", 6), ("t0", 10))
    f.dispatch(FormatCommands.ApplyStyle, StyleId("Hyperlink"))
    f.runs().map(run => (run.text, run.marks.get(CharacterStyle.markId))) shouldBe Vector(
      ("Siehe ", None),
      ("hier", Some(CharacterStyle(StyleId("Hyperlink"))))
    )
    f.usage.characters.values.toSet shouldBe Set(StyleId("Hyperlink"))
    f.dispatch(FormatCommands.ApplyStyle, DefaultTemplate.DefaultParagraphFont)
    f.runs().map(_.text) shouldBe Vector("Siehe hier")
  }

  it should "put a linked style's character half on a stretch of one paragraph (F-WL5-6)" in {
    val f      = new FormatFixture("Ein Zitat hier", "noch eins")
    val quote  = StyleId("StrongQuote")
    val char   = StyleId("StrongQuoteChar")
    val marks  = MarkSet.of(Strong)
    val styles = Vector(
      StyleNode.of(
        quote,
        StyleKind.Paragraph,
        basedOn = Some(Normal),
        linked = Some(char),
        format = StyleFormat(FormatSet.of(centre), marks)
      ),
      StyleNode.of(
        char,
        StyleKind.Character,
        linked = Some(quote),
        format = StyleFormat(marks = marks)
      )
    )
    styles.foreach(style => f.dispatch(FormatCommands.ModifyStyle, style))
    f.sheet.contains(quote) shouldBe true
    // A stretch inside one paragraph: the character half.
    f.selectRange(("t0", 4), ("t0", 9))
    f.dispatch(FormatCommands.ApplyStyle, quote)
    f.runs().map(run => (run.text, run.marks.get(CharacterStyle.markId))) shouldBe Vector(
      ("Ein ", None),
      ("Zitat", Some(CharacterStyle(char))),
      (" hier", None)
    )
    f.node("p0").collect { case p: ParagraphNode => p.format } shouldBe Some(FormatSet.empty)
    // The whole paragraph: the paragraph half.
    f.selectBlock("p1")
    f.dispatch(FormatCommands.ApplyStyle, quote)
    f.node("p1") shouldBe Some(paragraph("p1", FormatSet.of(ParagraphStyle(quote))))
    // A stretch of a paragraph that has the paragraph half: never the character half.
    f.selectRange(("t1", 0), ("t1", 4))
    f.dispatch(FormatCommands.ApplyStyle, quote)
    f.runs("p1").map(_.marks) shouldBe Vector(MarkSet.empty)
  }

  "ModifyStyle" should "redraw the blocks of the style and of the styles based on it" in {
    val f = new FormatFixture("Normal", "Titel", "Kapitel")
    f.caretAt("t1", 0)
    f.dispatch(FormatCommands.ApplyStyle, Title)
    f.caretAt("t2", 0)
    f.dispatch(FormatCommands.ApplyStyle, H1)
    val normal = f.sheet.style(Normal).get
    val commit = f
      .dispatch(
        FormatCommands.ModifyStyle,
        normal.copy(format = StyleFormat(marks = MarkSet.of(FontSize.points(12))))
      )
      .commit
    // Title and Heading 1 are based on Normal: all three blocks look different now.
    commit.invalidated should contain allOf (NodeId("p0"), NodeId("p1"), NodeId("p2"))
    f.context.run(f.document, NodeId("t0")).size shouldBe Some(Length.points(12))
    val title = f.sheet.style(Title).get
    val only  = f
      .dispatch(
        FormatCommands.ModifyStyle,
        title.copy(format = title.format.copy(block = title.format.block + centre))
      )
      .commit
    only.invalidated.filter(id => f.document.node(id).exists(TextBlocks.isTextBlock)) shouldBe
      Set(NodeId("p1"))
  }

  "CreateStyleFromSelection" should "make a style of the block's formatting and use it" in {
    val f = new FormatFixture("Laut")
    f.replace(paragraph("p0", FormatSet.of(centre)))
    f.selectBlock("p0")
    f.dispatch(RichText.ToggleMark, Strong)
    f.dispatch(FormatCommands.SetMark, FontSize.points(20))
    val loud = StyleId("Loud")
    f.caretAt(f.runs().head.id.value, 1)
    f.dispatch(FormatCommands.CreateStyleFromSelection, NewStyle(loud, "Loud"))
    val style = f.sheet.style(loud).get
    style.basedOn shouldBe Some(Normal)
    style.next shouldBe Some(loud)
    style.format.block shouldBe FormatSet.of(centre)
    style.format.marks shouldBe MarkSet.of(Strong, FontSize.points(20))
    f.node("p0").collect { case p: ParagraphNode => p.format } shouldBe
      Some(FormatSet.of(ParagraphStyle(loud)))
    f.runs().map(_.marks) shouldBe Vector(MarkSet.empty)
    val shown = f.context.run(f.document, f.runs().head.id)
    shown.bold shouldBe true
    shown.size shouldBe Some(Length.points(20))
  }

  // ---------------------------------------------------------------------------------------
  // Clearing and the painter
  // ---------------------------------------------------------------------------------------

  "ClearDirectFormatting" should "leave the default style's paragraph and unmarked text" in {
    val f = new FormatFixture("Alles weg")
    f.replace(
      HeadingNode(NodeId("p0"), Vector(NodeId("t0")), HeadingLevel.H2, FormatSet.of(centre))
    )
    f.selectBlock("p0")
    f.dispatch(RichText.ToggleMark, Strong)
    f.dispatch(FormatCommands.SetMark, FontSize.points(30))
    f.selectBlock("p0")
    f.dispatch(FormatCommands.ClearDirectFormatting)
    f.node("p0") shouldBe Some(paragraph("p0"))
    f.runs().map(_.marks) shouldBe Vector(MarkSet.empty)
  }

  "CopyFormat and PasteFormat" should "carry a paragraph's style, formatting and marks once" in {
    val f = new FormatFixture("Vorbild", "Ziel")
    f.caretAt("t0", 0)
    f.dispatch(FormatCommands.ApplyStyle, Title)
    f.dispatch(FormatCommands.SetBlockFormat, centre)
    f.selectBlock("p0")
    f.dispatch(FormatCommands.SetMark, TextColor(Color.rgb(0x00ff00)))
    f.selectRange(("t0", 1), ("t0", 3))
    f.dispatch(FormatCommands.CopyFormat)
    f.session.state.fields(FormatPainter).map(_.block) shouldBe
      Some(FormatSet.of(ParagraphStyle(Title), centre))
    f.selectBlock("p1")
    f.dispatch(FormatCommands.PasteFormat)
    f.node("p1") shouldBe Some(paragraph("p1", FormatSet.of(ParagraphStyle(Title), centre)))
    f.runs("p1").map(_.marks) shouldBe Vector(MarkSet.of(TextColor(Color.rgb(0x00ff00))))
    f.session.state.fields(FormatPainter) shouldBe None
  }

  // ---------------------------------------------------------------------------------------
  // The style-aware toggle and Enter
  // ---------------------------------------------------------------------------------------

  "Italic in an italic heading" should "switch italic off with an \"off\" (5.3.1)" in {
    val f = new FormatFixture("Vier")
    f.caretAt("t0", 0)
    f.dispatch(FormatCommands.ApplyStyle, DefaultTemplate.heading(4))
    f.selectBlock("p0")
    f.dispatch(RichText.ToggleMark, Emphasis)
    f.runs().map(_.marks) shouldBe Vector(MarkSet.of(MarkOff(Emphasis.markId)))
    f.context.run(f.document, NodeId("t0")).italic shouldBe false
    f.dispatch(RichText.ToggleMark, Emphasis)
    f.runs().map(_.marks) shouldBe Vector(MarkSet.empty)
  }

  "Enter at the end of a heading" should "open a paragraph of the style's next" in {
    val f = new FormatFixture("Kapitel")
    f.replace(
      HeadingNode(NodeId("p0"), Vector(NodeId("t0")), HeadingLevel.H1, FormatSet.of(centre))
    )
    f.caretAt("t0", 7)
    f.dispatch(RichText.InsertParagraph)
    f.blocksOfBody.map {
      case heading: HeadingNode     => s"h${heading.level.level} ${heading.format.size}"
      case paragraph: ParagraphNode => s"p ${paragraph.format.size}"
      case other                    => other.toString
    } shouldBe Vector("h1 1", "p 0")
  }

  "Enter inside a heading" should "leave a heading on both sides" in {
    for offset <- Vector(0, 3) do
      val f = new FormatFixture("Kapitel")
      f.replace(HeadingNode(NodeId("p0"), Vector(NodeId("t0")), HeadingLevel.H2))
      f.caretAt("t0", offset)
      f.dispatch(RichText.InsertParagraph)
      f.blocksOfBody.map(_.getClass.getSimpleName) shouldBe Vector("HeadingNode", "HeadingNode")
  }

  "Enter at the end of a paragraph of its own next style" should "keep its formatting" in {
    val f = new FormatFixture("Text")
    f.replace(paragraph("p0", FormatSet.of(centre)))
    f.caretAt("t0", 4)
    f.dispatch(RichText.InsertParagraph)
    f.blocksOfBody.map(f.context.ownFormat) shouldBe Vector.fill(2)(FormatSet.of(centre))
  }

  "Enter at the end of a Title" should "open a Normal paragraph without the Title's formatting" in {
    val f = new FormatFixture("Titel")
    f.replace(paragraph("p0", FormatSet.of(ParagraphStyle(Title), centre)))
    f.caretAt("t0", 5)
    f.dispatch(RichText.InsertParagraph)
    f.blocksOfBody.map(f.context.ownFormat) shouldBe
      Vector(FormatSet.of(ParagraphStyle(Title), centre), FormatSet.empty)
  }
