package ember.editor.format

import ember.editor.core.*
import ember.editor.richtext.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.util.Random

/** A paragraph's box and its neighbours (ECMA-376 part 1, 17.3.1.9 and 17.3.1.24): contextual
  * spacing, border groups, and the index that reports a paragraph whose neighbour changed.
  */
final class BlockBoxSpec extends AnyFlatSpec with Matchers:

  private def pt(value: Int): Length = Length.points(value)

  private val line = Border(BorderStyle.Single, pt(1), Color.rgb(0xff0000), pt(4))

  private def box(f: FormatFixture, block: String): BlockBox =
    BlockBox.of(f.document, NodeId(block), f.context)

  private def format(f: FormatFixture, block: String, properties: FormatProperty*): Unit =
    f.selectBlock(block)
    properties.foreach(property => f.dispatch(FormatCommands.SetBlockFormat, property))

  "A paragraph's box" should "stand its border outside the indent, at its space and width" in {
    val f = new FormatFixture("Eins")
    format(
      f,
      "p0",
      IndentStart(pt(36)),
      IndentEnd(pt(10)),
      FirstLineIndent(-pt(18)),
      BorderStart(line),
      Shading(Color.rgb(0x00ff00))
    )
    val shown = box(f, "p0")
    shown.marginStart shouldBe pt(31)
    shown.marginEnd shouldBe pt(10)
    shown.paddingStart shouldBe pt(4)
    shown.start shouldBe Some(line)
    shown.end shouldBe None
    shown.firstLine shouldBe -pt(18)
    shown.shading shouldBe Some(Color.rgb(0x00ff00))
  }

  "Contextual spacing" should "drop the space between paragraphs of the same style only" in {
    val f = new FormatFixture("Eins", "Zwei", "Drei")
    Vector("p0", "p1").foreach(block =>
      f.selectBlock(block)
      f.dispatch(FormatCommands.ApplyStyle, StyleId("ListParagraph"))
    )
    Vector("p0", "p1", "p2").foreach(block =>
      format(f, block, SpaceBefore(pt(6)), SpaceAfter(pt(12)))
    )
    // ListParagraph has contextual spacing; Normal, the third's style, has not.
    val first = box(f, "p0")
    (first.spaceBefore, first.spaceAfter) shouldBe (pt(6), Length.zero)
    val second = box(f, "p1")
    (second.spaceBefore, second.spaceAfter) shouldBe (Length.zero, pt(12))
    val third = box(f, "p2")
    (third.spaceBefore, third.spaceAfter) shouldBe (pt(6), pt(12))
  }

  "A border group" should "draw its top border once, its bottom border once, the border between" in {
    val f       = new FormatFixture("Eins", "Zwei", "Drei", "Vier")
    val between = Border(BorderStyle.Dotted, pt(1), Color.Auto, pt(2))
    Vector("p0", "p1", "p2").foreach(block =>
      format(
        f,
        block,
        BorderTop(line),
        BorderBottom(line),
        BorderStart(line),
        BorderBetween(between),
        SpaceBefore(pt(3)),
        SpaceAfter(pt(5))
      )
    )
    format(f, "p3", BorderTop(line))
    val first  = box(f, "p0")
    val middle = box(f, "p1")
    val last   = box(f, "p2")
    (first.top, first.bottom) shouldBe (Some(line), None)
    (middle.top, middle.bottom) shouldBe (Some(between), None)
    (last.top, last.bottom) shouldBe (Some(between), Some(line))
    // The space between two paragraphs of the group is inside the box.
    (first.spaceBefore, first.spaceAfter) shouldBe (pt(3), Length.zero)
    (first.paddingTop, first.paddingBottom) shouldBe (pt(4), pt(5))
    (middle.spaceBefore, middle.paddingTop) shouldBe (Length.zero, pt(2) + pt(3))
    (last.spaceAfter, last.paddingBottom) shouldBe (pt(5), pt(4))
    // Other borders: a group of its own.
    box(f, "p3").top shouldBe Some(line)
    BlockSides.of(f.document, NodeId("p2"), f.context).groupedAfter shouldBe false
  }

  // ---------------------------------------------------------------------------------------------

  private def boxes(f: FormatFixture): Map[NodeId, BlockBox] =
    val context = f.context
    f.document
      .subtreeOf(f.root)
      .flatMap(f.document.node)
      .filter(TextBlocks.isTextBlock)
      .map(block => block.id -> BlockBox.of(f.document, block.id, context))
      .toMap

  private def step(f: FormatFixture, random: Random): Commit =
    val blocks = f.blocksOfBody.filter(TextBlocks.isTextBlock).map(_.id.value)
    val block  = blocks(random.nextInt(blocks.size))
    f.selectBlock(block)
    random.nextInt(9) match
      case 0 => f.dispatch(FormatCommands.ApplyStyle, StyleId("ListParagraph")).commit
      case 1 => f.dispatch(FormatCommands.ApplyStyle, StyleId("Normal")).commit
      case 2 => f.dispatch(FormatCommands.SetBlockFormat, BorderTop(line)).commit
      case 3 => f.dispatch(FormatCommands.SetBlockFormat, BorderBottom(line)).commit
      case 4 => f.dispatch(FormatCommands.SetBlockFormat, ContextualSpacing(true)).commit
      case 5 =>
        f.caretAt(f.runs(block).head.id.value, 0)
        f.dispatch(RichText.InsertParagraph).commit
      case 6 =>
        f.caretAt(f.runs(block).head.id.value, 0)
        f.dispatch(RichText.DeleteBackward).commit
      case 7 =>
        val style = f.sheet.style(StyleId("ListParagraph")).get
        f.dispatch(
          FormatCommands.ModifyStyle,
          style.copy(format =
            style.format.copy(block = style.format.block + ContextualSpacing(random.nextBoolean()))
          )
        ).commit
      case _ =>
        f.caretAt(f.runs(block).head.id.value, 0)
        f.dispatch(RichText.InsertText, "x").commit

  "The neighbour index" should "stay equal to computing it afresh, and name every box it changes" in {
    for seed <- 1 to 30 do
      val random = Random(seed)
      val f      = new FormatFixture("Eins", "Zwei", "Drei", "Vier", "Fünf")
      for round <- 1 to 40 do
        val before = boxes(f)
        val commit = step(f, random)
        withClue(s"seed $seed, round $round: ") {
          f.session.state.fields(BlockNeighbours) shouldBe BlockNeighbours.compute(f.document)
          val reported = commit.changes.changedNodes ++ commit.invalidated
          for (id, shown) <- boxes(f) if before.get(id).exists(_ != shown) do
            reported should contain(id)
        }
  }

  it should "return the same index for typing" in {
    val f = new FormatFixture("Hallo")
    format(f, "p0", BorderTop(line))
    val before = f.session.state.fields(BlockNeighbours)
    f.caretAt("t0", 5)
    f.dispatch(RichText.InsertText, " Welt")
    f.session.state.fields(BlockNeighbours) should be theSameInstanceAs before
  }
