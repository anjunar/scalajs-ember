package ember.editor.format

import ember.editor.core.*
import ember.editor.richtext.*
import ember.editor.richtext.StandardMarks.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.util.Random

/** The style index over random edits (docs/WORD-LEVEL-PLAN.md, 5.3.5 and C-WL5): [[StyleUsage]]'s
  * `update` equals its `compute`, and every block and run whose resolved formatting a commit
  * changed is in the commit's change set or in what the index invalidated.
  */
final class StyleUsageSpec extends AnyFlatSpec with Matchers:

  private val paragraphStyles =
    DefaultTemplate.styles.filter(_.kind == StyleKind.Paragraph).map(_.styleId)
  private val characterStyles =
    DefaultTemplate.styles.filter(_.kind == StyleKind.Character).map(_.styleId)

  /** What a reader sees of the body: each block's resolved format, each run's resolved marks. */
  private def appearance(f: FormatFixture): (Map[NodeId, FormatSet], Map[NodeId, MarkSet]) =
    val context = f.context
    val blocks  = f.document
      .subtreeOf(f.root)
      .flatMap(f.document.node)
      .filter(TextBlocks.isTextBlock)
      .map(block => block.id -> context.block(f.document, block.id).format)
      .toMap
    val runs = f.document
      .subtreeOf(f.root)
      .flatMap(f.document.node)
      .collect { case run: TextNode => run.id -> context.run(f.document, run.id).marks }
      .toMap
    (blocks, runs)

  private def randomRange(f: FormatFixture, random: Random): Unit =
    val runs = f.document
      .subtreeOf(f.root)
      .flatMap(f.document.node)
      .collect { case run: TextNode => run }
      .toVector
    val first = runs(random.nextInt(runs.size))
    val last  = runs(random.nextInt(runs.size))
    f.selectRange(
      (first.id.value, random.nextInt(first.text.length + 1)),
      (last.id.value, random.nextInt(last.text.length + 1))
    )

  private def modifiedStyle(f: FormatFixture, random: Random): StyleNode =
    val styles = f.sheet.styles.filter(style => style.kind != StyleKind.Table)
    val style  = styles(random.nextInt(styles.size))
    random.nextInt(4) match
      case 0 =>
        style.copy(format =
          style.format.copy(marks = style.format.marks + FontSize.points(8 + random.nextInt(20)))
        )
      case 1 =>
        style.copy(format =
          style.format.copy(block =
            style.format.block + Alignment(Align.values(random.nextInt(Align.values.length)))
          )
        )
      case 2 =>
        // A parent whose chain does not lead back to the style: the validator refuses a cycle.
        def chain(id: StyleId): LazyList[StyleId] =
          LazyList
            .iterate(Option(id))(_.flatMap(f.sheet.style).flatMap(_.basedOn))
            .takeWhile(_.isDefined)
            .map(_.get)
            .take(50)
        val parents = f.sheet.styles.filter(other =>
          other.kind == style.kind && !chain(other.styleId).contains(style.styleId)
        )
        style.copy(basedOn =
          Option.when(parents.nonEmpty)(parents(random.nextInt(parents.size)).styleId)
        )
      case _ => style.copy(format = style.format.copy(marks = style.format.marks + Strong))

  private def step(f: FormatFixture, random: Random): Commit =
    randomRange(f, random)
    if random.nextInt(3) == 0 then
      f.edit(
        _.select(
          RangeSelection.caret(f.session.selection.collect { case r: RangeSelection =>
            r.focus
          }.get)
        ): Unit
      )
    random.nextInt(11) match
      case 0 =>
        f.dispatch(FormatCommands.ApplyStyle, paragraphStyles(random.nextInt(paragraphStyles.size)))
          .commit
      case 1 =>
        f.dispatch(FormatCommands.ApplyStyle, characterStyles(random.nextInt(characterStyles.size)))
          .commit
      case 2 => f.dispatch(FormatCommands.SetMark, FontSize.points(6 + random.nextInt(30))).commit
      case 3 => f.dispatch(RichText.ToggleMark, Strong).commit
      case 4 => f.dispatch(RichText.InsertParagraph).commit
      case 5 => f.dispatch(RichText.InsertText, "abc").commit
      case 6 => f.dispatch(RichText.DeleteBackward).commit
      case 7 => f.dispatch(FormatCommands.ModifyStyle, modifiedStyle(f, random)).commit
      case 8 => f.dispatch(FormatCommands.ClearDirectFormatting).commit
      case 9 => f.dispatch(RichText.SetHeading, HeadingLevel.fromInt(1 + random.nextInt(3))).commit
      case _ => f.dispatch(FormatCommands.SetBlockFormat, Alignment(Align.Center)).commit

  "The style index" should "stay equal to computing it afresh, and name what a commit restyles" in {
    for seed <- 1 to 40 do
      val random = Random(seed)
      val f      = new FormatFixture("Erster Absatz", "Zweiter", "Dritter Absatz hier")
      for round <- 1 to 40 do
        val before = appearance(f)
        val commit = step(f, random)
        withClue(s"seed $seed, round $round: ") {
          f.usage shouldBe StyleUsage.compute(f.document)
          val (blocks, runs) = appearance(f)
          val reported       = commit.changes.changedNodes ++ commit.invalidated
          for (id, format) <- blocks if before._1.get(id).exists(_ != format) do
            reported should contain(id)
          for (id, marks) <- runs if before._2.get(id).exists(_ != marks) do
            val block = TextBlocks.blockOf(f.document, id)
            (reported.contains(id) || block.exists(reported.contains)) shouldBe true
        }
  }

  it should "return the same index for a commit that touches no style" in {
    val f      = new FormatFixture("Hallo")
    val before = f.usage
    f.caretAt("t0", 5)
    f.dispatch(RichText.InsertText, " Welt")
    f.usage should be theSameInstanceAs before
  }
