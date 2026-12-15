package ember.editor.richtext

import ember.editor.core.*
import ember.editor.richtext.StandardMarks.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** Block formatting, mark descriptors and the style-aware toggle in the rich-text profile
  * (docs/WORD-LEVEL-PLAN.md, C-WL6).
  */
final class BlockFormatSpec extends AnyFlatSpec with Matchers:

  /** A property of the test, standing for the alignment of WL2. */
  private final case class Centred(on: Boolean) extends FormatProperty:
    def propertyId: PropertyId = PropertyId("test.centred/1")

  private val centred = FormatSet.of(Centred(true))

  /** "The paragraph p1 has a bold style": what a style module would say through the SPI. */
  private object BoldStyleInP1 extends MarkResolver:
    def inherited(document: DocumentRead, node: NodeId, mark: MarkId): Boolean =
      mark == Strong.markId &&
        (node == NodeId("p1") || document.parentOf(node).contains(NodeId("p1")))

  private def styled = new RichTextFixture(BoldStyleInP1, Vector.empty, Vector("plain", "loud"))

  private def marksOf(f: RichTextFixture, block: String): Vector[MarkSet] =
    f.runs(block).map(_.marks)

  // ---------------------------------------------------------------------------------------
  // Block formatting
  // ---------------------------------------------------------------------------------------

  "A paragraph, a heading and a quote" should "carry formatting, empty by default" in {
    ParagraphNode.empty(NodeId("p")).format shouldBe FormatSet.empty
    HeadingNode.empty(NodeId("h"), HeadingLevel.H2).format shouldBe FormatSet.empty
    QuoteNode.empty(NodeId("q")).format shouldBe FormatSet.empty
    ThematicBreakNode(NodeId("r")).format shouldBe FormatSet.empty
    ParagraphNode.empty(NodeId("p")).withFormat(centred).format shouldBe centred
    HeadingNode.empty(NodeId("h"), HeadingLevel.H2).withFormat(centred).format shouldBe centred
    QuoteNode.empty(NodeId("q")).withFormat(centred).format shouldBe centred
    ThematicBreakNode(NodeId("r")).withFormat(centred).format shouldBe centred
  }

  "Making a paragraph a heading and back" should "keep its formatting" in {
    val f = new RichTextFixture("Title")
    f.edit(
      _.replace(NodeId("p0"), ParagraphNode(NodeId("p0"), Vector(NodeId("t0")), centred)): Unit
    )
    f.caretAt("t0", 2)
    f.dispatch(RichText.SetHeading, Some(HeadingLevel.H1)) shouldBe true
    f.node("p0") shouldBe Some(
      HeadingNode(NodeId("p0"), Vector(NodeId("t0")), HeadingLevel.H1, centred)
    )
    f.dispatch(RichText.SetHeading, None) shouldBe true
    f.node("p0") shouldBe Some(ParagraphNode(NodeId("p0"), Vector(NodeId("t0")), centred))
  }

  "Enter" should "give the new paragraph the block's formatting, in the middle and at the end" in {
    for offset <- Vector(2, 5) do
      val f = new RichTextFixture("Hallo")
      f.edit(
        _.replace(NodeId("p0"), ParagraphNode(NodeId("p0"), Vector(NodeId("t0")), centred)): Unit
      )
      f.caretAt("t0", offset)
      f.dispatch(RichText.InsertParagraph) shouldBe true
      val blocks = f.document.childrenOf(f.root).flatMap(f.document.node)
      blocks.map {
        case formatted: FormattedNode => formatted.format; case other => fail(other.toString)
      } shouldBe
        Vector(centred, centred)
  }

  "A page and a column break" should "be breaks of their own kind" in {
    for kind <- Vector(BreakKind.Page, BreakKind.Column) do
      val f = new RichTextFixture("Hallo")
      f.caretAt("t0", 2)
      f.dispatch(RichText.InsertBreak, kind) shouldBe true
      f.document.childrenOf(NodeId("p0")).flatMap(f.document.node).collect { case b: BreakNode =>
        b.kind
      } shouldBe Vector(kind)
  }

  "A break" should "carry marks, none by default" in {
    BreakNode.hard(NodeId("b")).marks shouldBe MarkSet.empty
    BreakNode.hard(NodeId("b")).withMarks(MarkSet.of(Strong)).marks shouldBe MarkSet.of(Strong)
  }

  // ---------------------------------------------------------------------------------------
  // Descriptors
  // ---------------------------------------------------------------------------------------

  "The profile" should "contribute the descriptors of its five marks" in {
    val types = new RichTextFixture("x").resolved.schema.markTypes
    types.types.map(_.markId) shouldBe StandardMarks.all.map(_.markId)
    types.kindOf(Strong.markId) shouldBe MarkKind.Semantic
    types.kindOf(Underline.markId) shouldBe MarkKind.Format
    types.resolution(Strong.markId) shouldBe MarkResolution.Toggle
    types.resolution(Underline.markId) shouldBe MarkResolution.Override
    types.resolution(Strike.markId) shouldBe MarkResolution.Toggle
    types.conflict(InlineCode.markId, Strong.markId) shouldBe true
    types.conflict(Emphasis.markId, Strong.markId) shouldBe false
  }

  "The commands" should "use the five descriptors where a schema has none" in {
    val bare = Schema.unsafe(RootNode, TextNode, ParagraphNode)
    StandardMarks.typesOf(bare) should be theSameInstanceAs StandardMarks.types
  }

  /** A mark with a value. */
  private final case class Size(points: Int) extends TextMark:
    def markId: MarkId = MarkId("test.size/1")

  /** A comment's reference: an annotation, which inline code does not displace. */
  private final case class Note(id: String) extends TextMark:
    def markId: MarkId = MarkId("test.note/1")

  private object NoteType extends MarkType[Note]:
    val markId: MarkId                        = MarkId("test.note/1")
    def project(mark: TextMark): Option[Note] = mark match
      case note: Note => Some(note)
      case _          => None
    override def kind: MarkKind = MarkKind.Annotation

  private object Notes extends Extension:
    val id: ExtensionId                             = ExtensionId("test.notes")
    override def contribute: ExtensionContributions =
      ExtensionContributions(marks = Vector(NoteType))

  "Inline code" should "displace every mark but an annotation the schema describes" in {
    val f = new RichTextFixture(MarkResolver.none, Vector(Notes), Vector("code"))
    f.edit(
      _.replace(NodeId("t0"), TextNode(NodeId("t0"), "code", MarkSet.of(Strong, Note("c1")))): Unit
    )
    f.toggleRun("code", InlineCode)
    marksOf(f, "p0") shouldBe Vector(MarkSet.of(InlineCode, Note("c1")))
    f.toggleRun("code", Emphasis)
    marksOf(f, "p0") shouldBe Vector(MarkSet.of(Emphasis, Note("c1")))
  }

  it should "displace an annotation the schema does not describe, as in 2.x" in {
    StandardMarks.add(MarkSet.of(Note("c1")), InlineCode) shouldBe MarkSet.of(InlineCode)
  }

  // ---------------------------------------------------------------------------------------
  // The style-aware toggle
  // ---------------------------------------------------------------------------------------

  "The toggle without styles" should "never write an \"off\"" in {
    val f = new RichTextFixture("Hallo")
    f.selectRange(("t0", 0), ("t0", 5))
    f.toggle(Strong) shouldBe true
    marksOf(f, "p0") shouldBe Vector(MarkSet.of(Strong))
    f.toggle(Strong) shouldBe true
    marksOf(f, "p0") shouldBe Vector(MarkSet.empty)
  }

  "The toggle in a bold style" should "write an \"off\", and take it away again" in {
    val f = styled
    f.selectRange(("t1", 0), ("t1", 4))
    f.toggle(Strong) shouldBe true
    marksOf(f, "p1") shouldBe Vector(MarkSet.of(MarkOff.of(Strong)))
    f.toggle(Strong) shouldBe true
    marksOf(f, "p1") shouldBe Vector(MarkSet.empty)
  }

  it should "switch off a mark the style gives anyway" in {
    val f = styled
    f.edit(_.replace(NodeId("t1"), TextNode(NodeId("t1"), "loud", MarkSet.of(Strong))): Unit)
    f.selectRange(("t1", 0), ("t1", 4))
    f.toggle(Strong) shouldBe true
    marksOf(f, "p1") shouldBe Vector(MarkSet.of(MarkOff.of(Strong)))
  }

  it should "make all of a range bold where part of it is bold by its style alone" in {
    val f = styled
    f.selectRange(("t0", 0), ("t1", 4))
    f.toggle(Strong) shouldBe true
    marksOf(f, "p0") shouldBe Vector(MarkSet.of(Strong))
    marksOf(f, "p1") shouldBe Vector(MarkSet.empty)
    f.toggle(Strong) shouldBe true
    marksOf(f, "p0") shouldBe Vector(MarkSet.empty)
    marksOf(f, "p1") shouldBe Vector(MarkSet.of(MarkOff.of(Strong)))
  }

  it should "record an \"off\" at a caret, which the next input uses" in {
    val f = styled
    f.caretAt("t1", 4)
    f.toggle(Strong) shouldBe true
    f.typingMarks match
      case TypingMarksValue.Explicit(marks, _) => marks shouldBe MarkSet.of(MarkOff.of(Strong))
      case other                               => fail(other.toString)
    f.typeText("!") shouldBe true
    f.shape("p1").map(_._1) shouldBe Vector("loud", "!")
    marksOf(f, "p1").last shouldBe MarkSet.of(MarkOff.of(Strong))
  }

  "Setting a mark to a state" should "remove a mark with a value rather than switch it off" in {
    val sized = new MarkType[Size]:
      val markId: MarkId                        = MarkId("test.size/1")
      def project(mark: TextMark): Option[Size] = mark match
        case size: Size => Some(size)
        case _          => None
      override def valued: Boolean = true
    val types = MarkTypes.unsafe(sized)
    RangeFormatting.withMark(
      types,
      MarkSet.of(Size(12)),
      Size(12),
      wanted = false,
      inherited = true
    ) shouldBe
      MarkSet.empty
    RangeFormatting.withMark(
      types,
      MarkSet.empty,
      Strong,
      wanted = false,
      inherited = true
    ) shouldBe
      MarkSet.of(MarkOff.of(Strong))
    RangeFormatting.withMark(
      types,
      MarkSet.of(MarkOff.of(Strong)),
      Strong,
      wanted = true,
      inherited = false
    ) shouldBe
      MarkSet.of(Strong)
  }
