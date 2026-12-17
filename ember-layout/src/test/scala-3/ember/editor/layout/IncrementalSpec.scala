package ember.editor.layout

import ember.editor.core.NodeId
import ember.editor.section.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.util.Random

import LayoutTestKit.*

/** Restart and converge (docs/WORD-LEVEL-PLAN.md, 5.7.2): a composition that starts from the layout
  * before a change ends as a fresh composition of the changed document, and composes fewer pages.
  * Random documents and changes, from fixed seeds, alike on JS and the JVM.
  */
final class IncrementalSpec extends AnyFlatSpec with Matchers:

  private final case class Case(input: LayoutInput, specs: Map[NodeId, Spec])

  private def randomBlock(random: Random, name: String): (LayoutBlock, Spec) =
    val kind = random.nextInt(10) match
      case 0 => BlockKind.Rows
      case 1 => BlockKind.Atom
      case _ => BlockKind.Text
    val forced =
      if kind == BlockKind.Text && random.nextInt(12) == 0 then
        Map(random.nextInt(3) -> (if random.nextBoolean() then ForcedBreak.Page
                                  else ForcedBreak.Column))
      else Map.empty[Int, ForcedBreak]
    val spec = Spec(
      lines = 1 + random.nextInt(if kind == BlockKind.Atom then 4 else 14),
      chars = Option.when(random.nextInt(4) == 0)(20 + random.nextInt(400)),
      spaceBefore = if random.nextBoolean() then 0 else 6.0 * random.nextInt(3),
      spaceAfter = if random.nextBoolean() then 0 else 6.0 * random.nextInt(3),
      forced = forced,
      headers = if kind == BlockKind.Rows then random.nextInt(3) else 0
    )
    val rules = BlockRules(
      keepWithNext = random.nextInt(5) == 0,
      keepLines = random.nextInt(8) == 0,
      widowControl = random.nextInt(6) != 0,
      pageBreakBefore = random.nextInt(15) == 0
    )
    (LayoutBlock(NodeId(name), kind, rules, forced.nonEmpty), spec)

  private def randomCase(random: Random, blocks: Int): Case =
    val built    = (0 until blocks).map(index => randomBlock(random, s"b$index"))
    val cuts     = (0 until random.nextInt(3)).map(_ => random.nextInt(blocks + 1)).sorted.distinct
    val ranges   = (0 +: cuts :+ blocks).sliding(2).map(pair => pair(0) -> pair(1)).toVector
    val sections = ranges.zipWithIndex.map { case ((from, until), index) =>
      section(
        built.slice(from, until).map(_._1).toVector,
        start = SectionStart.values(random.nextInt(SectionStart.values.length)),
        columns = 1 + random.nextInt(2),
        numbering =
          if random.nextInt(4) == 0 then PageNumbering(start = Some(1 + random.nextInt(5)))
          else PageNumbering(),
        align = if random.nextInt(5) == 0 then PageAlign.Center else PageAlign.Top,
        node = Option.when(index > 0)(s"s$index")
      )
    }
    Case(LayoutInput(sections), built.map((block, spec) => block.id -> spec).toMap)

  /** The same document with one to three blocks changed: other heights or rules, a block inserted
    * after one, or one removed.
    */
  private def changed(random: Random, before: Case, serial: Int): (Case, Set[NodeId]) =
    var specs   = before.specs
    var touched = Set.empty[NodeId]
    val order   = before.input.order
    val picked = (0 until 1 + random.nextInt(3)).map(_ => order(random.nextInt(order.length))).toSet
    val sections = before.input.sections.map { section =>
      val blocks = section.blocks.flatMap { block =>
        (if picked(block.id) then random.nextInt(5) else 5) match
          case 0 =>
            val (other, spec) = randomBlock(random, s"${block.id.value}x$serial")
            specs = specs.updated(block.id, spec.copy(forced = Map.empty))
            specs = specs.updated(other.id, spec)
            touched += block.id
            Vector(block.copy(forced = false), other)
          case 1 if section.blocks.length > 1 =>
            touched += block.id
            Vector.empty
          case 2 | 3 =>
            val spec = specs(block.id)
            specs = specs.updated(
              block.id,
              spec.copy(lines = math.max(1, spec.lines + random.nextInt(7) - 3))
            )
            touched += block.id
            Vector(block)
          case 4 =>
            touched += block.id
            Vector(block.copy(rules = block.rules.copy(keepWithNext = !block.rules.keepWithNext)))
          case _ => Vector(block)
      }
      section.copy(blocks = blocks)
    }
    (Case(LayoutInput(sections), specs), touched)

  "A composition from the layout before" should "end as a fresh one, for random documents and changes" in {
    var saved = 0
    var all   = 0
    (1 to 300).foreach { seed =>
      val random           = new Random(seed.toLong)
      val before           = randomCase(random, 10 + random.nextInt(60))
      val old              = PageComposer.compose(before.input, FixedMeasurer(before.specs))
      val (after, touched) = changed(random, before, seed)
      val fresh            = PageComposer.compose(after.input, FixedMeasurer(after.specs))
      val counter          = CountingMeasurer(FixedMeasurer(after.specs))
      val composition      = PageComposer.start(after.input, counter, Some(old), touched)
      composition.advance(Int.MaxValue)

      withClue(s"seed $seed, touched ${touched.map(_.value)}:\n${outline(old)}\n") {
        outline(composition.layout) shouldBe outline(fresh)
        composition.layout.pages shouldBe fresh.pages
        composition.layout.starts shouldBe fresh.starts
      }
      saved += fresh.order.length - counter.measured.size
      all += fresh.order.length
    }
    // Most changes touch a few blocks: most blocks are not looked at again.
    saved should be > all / 3
  }

  it should "compose only from the page before the change" in {
    val specs = (0 until 100).map(index => NodeId(s"b$index") -> Spec(lines = 3)).toMap
    val input = LayoutInput(Vector(section((0 until 100).map(index => text(s"b$index")).toVector)))
    val old   = PageComposer.compose(input, FixedMeasurer(specs))
    val grown = specs.updated(NodeId("b50"), Spec(lines = 4))
    val counter     = CountingMeasurer(FixedMeasurer(grown))
    val composition = PageComposer.start(input, counter, Some(old), Set(NodeId("b50")))
    composition.advance(Int.MaxValue)

    composition.layout shouldBe PageComposer.compose(input, FixedMeasurer(grown))
    counter.measured.size should be < 20
  }

  it should "lay out a new first block that only it touched" in {
    // A table of contents put before the first block: the new block is the change, and nothing
    // stands before it (WL6).
    val specs       = (0 until 30).map(index => NodeId(s"b$index") -> Spec(lines = 5)).toMap
    val blocks      = (0 until 30).map(index => text(s"b$index")).toVector
    val before      = LayoutInput(Vector(section(blocks)))
    val after       = LayoutInput(Vector(section(atom("toc") +: blocks)))
    val grown       = specs.updated(NodeId("toc"), Spec(lines = 4))
    val old         = PageComposer.compose(before, FixedMeasurer(specs))
    val composition =
      PageComposer.start(after, FixedMeasurer(grown), Some(old), Set(NodeId("toc")))
    composition.advance(Int.MaxValue)

    composition.layout.pagesOf(NodeId("toc")) shouldBe Vector(0)
    composition.layout shouldBe PageComposer.compose(after, FixedMeasurer(grown))
  }

  it should "compose everything again when a section changed" in {
    val specs       = Map(NodeId("a") -> Spec(lines = 3))
    val before      = LayoutInput(Vector(section(Vector(text("a")))))
    val after       = LayoutInput(Vector(section(Vector(text("a")), columns = 2)))
    val old         = PageComposer.compose(before, FixedMeasurer(specs))
    val composition = PageComposer.start(after, FixedMeasurer(specs), Some(old), Set.empty)
    composition.advance(Int.MaxValue)

    composition.layout shouldBe PageComposer.compose(after, FixedMeasurer(specs))
  }

  /** Counts the blocks a composition measures. */
  private final class CountingMeasurer(inner: BlockMeasurer) extends BlockMeasurer:
    val measured = scala.collection.mutable.Set.empty[NodeId]
    def extent(block: NodeId, width: Double): BlockExtent =
      measured += block
      inner.extent(block, width)
    def breakPoints(block: NodeId, width: Double): IndexedSeq[BreakPoint] =
      inner.breakPoints(block, width)
