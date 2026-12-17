package ember.editor.layout

import ember.editor.core.NodeId
import ember.editor.section.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.util.Random

import LayoutTestKit.*

/** The stories of pages in the composer (docs/WORD-LEVEL-PLAN.md, 5.7.6, WL6): headers and footers
  * that move the body, footnotes at the foot of their column, a note that goes on, and restart and
  * converge with all of it. Fixed metrics, alike on JS and the JVM: a body of ten lines of 20 px.
  */
final class PageStoriesSpec extends AnyFlatSpec with Matchers:

  /** Fixed metrics with the heights of headers and footers and the lines of note references. */
  private final class StoryKit(
      specs: Map[NodeId, Spec],
      heights: Map[NodeId, Double] = Map.empty,
      references: Map[NodeId, Int] = Map.empty
  ) extends BlockMeasurer
      with StoryMeasurer:
    private val inner = FixedMeasurer(specs)
    val measured      = scala.collection.mutable.Set.empty[NodeId]
    def extent(block: NodeId, width: Double): BlockExtent =
      measured += block
      inner.extent(block, width)
    def breakPoints(block: NodeId, width: Double): IndexedSeq[BreakPoint] =
      inner.breakPoints(block, width)
    def storyHeight(story: NodeId, width: Double): Double = heights.getOrElse(story, 0)
    def noteLine(block: NodeId, note: NodeId, width: Double): Option[Int] = references.get(note)

  private def lines(count: Int): Spec = Spec(lines = count)

  // A page 300 by 260 with margins of 30 and the header and footer 10 from the edges.
  private val paper = small.copy(header = 10, footer = 10)

  private def note(name: String, blocks: String*): LayoutNote =
    LayoutNote(id(name), blocks.map(text(_)).toVector)

  private def compose(
      input: LayoutInput,
      specs: Map[String, Spec],
      heights: Map[String, Double] = Map.empty,
      references: Map[String, Int] = Map.empty
  ): PageLayout =
    PageComposer.compose(
      input,
      StoryKit(
        specs.map((k, v) => id(k) -> v),
        heights.map((k, v) => id(k) -> v),
        references.map((k, v) => id(k) -> v)
      )
    )

  private def headed(
      blocks: Vector[LayoutBlock],
      headers: Map[HeaderFooterVariant, String] = Map.empty,
      footers: Map[HeaderFooterVariant, String] = Map.empty,
      oddEven: Boolean = false,
      titlePage: Boolean = false
  ): LayoutInput =
    LayoutInput(Vector(section(blocks, geometry = paper).copy(titlePage = titlePage))).withStories(
      PageStories(
        Vector(SectionStories(headers.view.mapValues(id).toMap, footers.view.mapValues(id).toMap)),
        oddEven = oddEven
      )
    )

  "A header taller than the top margin" should "move the body down, and a footer move its foot up" in {
    val blocks = Vector(text("a"), text("b"))
    val input  = headed(
      blocks,
      headers = Map(HeaderFooterVariant.Default -> "hd"),
      footers = Map(HeaderFooterVariant.Default -> "ft")
    )
    val layout = compose(input, Map("a" -> lines(6), "b" -> lines(6)), Map("hd" -> 40, "ft" -> 10))

    // Top: 10 + 40 = 50 > 30; bottom: 10 + 10 = 20 < 30. The body is 180 high: nine lines.
    layout.pages.map(_.geometry.top) shouldBe Vector(50.0, 50.0)
    layout.pages.map(_.geometry.bottom) shouldBe Vector(30.0, 30.0)
    outline(layout) shouldBe "1[a b0-3] 2[b3-]"
  }

  it should "leave a page without a header as its section has it" in {
    val input = headed(
      Vector(text("a"), text("b"), text("c")),
      headers = Map(HeaderFooterVariant.Default -> "hd", HeaderFooterVariant.Even -> "ev"),
      oddEven = true,
      titlePage = true
    )
    val layout = compose(
      input,
      Map("a"  -> lines(10), "b" -> lines(10), "c" -> lines(10)),
      Map("hd" -> 40, "ev"       -> 60)
    )

    // Page 1 is the title page, whose first-page header is empty; page 2 is even.
    layout.pages.map(_.geometry.top) shouldBe Vector(30.0, 70.0, 50.0, 70.0)
    PageStories(
      Vector(SectionStories(Map(HeaderFooterVariant.Default -> id("hd")))),
      oddEven = true
    ).storiesOf(0, titlePage = false, number = 2, first = false, blank = false) shouldBe (
      None,
      None
    )
  }

  "A footnote" should "stand at the foot of the column, below a gap, its text above it" in {
    val input = LayoutInput(Vector(section(Vector(text("a"), text("b")))))
      .withStories(PageStories(footnotes = Map(id("a") -> Vector(note("n1", "n1p")))))
    val layout = compose(input, Map("a" -> lines(4), "b" -> lines(4), "n1p" -> lines(2)))

    // a 80, the note 12 + 40: 68 left, three lines of b, of which two stay for the widow.
    outline(layout) shouldBe "1[a b0-2 n1p] 2[b2-]"
    layout.render shouldBe
      """page 0 number 1 section 0 first
        |  region 0 top 0.0 height 200.0
        |    column 0 x 0.0 width 240.0
        |      a whole top 0.0 height 80.0
        |      b part 0 lines 0-2 top 80.0 height 40.0
        |      n1p whole top 160.0 height 40.0
        |page 1 number 2 section 0
        |  region 0 top 0.0 height 40.0
        |    column 0 x 0.0 width 240.0
        |      b part 1 lines 2-end top 0.0 height 40.0 offset 40.0
        |""".stripMargin
  }

  it should "move on with the line of its reference where it does not fit" in {
    val input = LayoutInput(Vector(section(Vector(text("a"), text("b")))))
      .withStories(PageStories(footnotes = Map(id("b") -> Vector(note("n1", "n1p")))))
    // b's note is on its fourth line: with the note's 12 + 60 that line does not fit after a's 100.
    val layout = compose(
      input,
      Map("a" -> lines(5), "b" -> lines(5), "n1p" -> lines(3)),
      references = Map("n1" -> 3)
    )

    outline(layout) shouldBe "1[a b0-3] 2[b3- n1p]"
  }

  it should "be divided in a column that holds nothing else, and its rest go first on the next" in {
    val input = LayoutInput(Vector(section(Vector(text("a")))))
      .withStories(PageStories(footnotes = Map(id("a") -> Vector(note("n1", "n1p")))))
    val layout =
      compose(input, Map("a" -> lines(6), "n1p" -> lines(15)), references = Map("n1" -> 0))

    // Page 1: a's first line, the gap, eight lines of the note. Page 2: seven lines of the note
    // below their gap, and two lines of a above them; page 3: the rest of a.
    outline(layout) shouldBe "1[a0-1 n1p0-8] 2[a1-3 n1p8-] 3[a3-]"
    PageComposer
      .compose(
        input,
        StoryKit(Map(id("a") -> lines(1), id("n1p") -> lines(25)), references = Map(id("n1") -> 0))
      )
      .pages
      .length shouldBe 3
  }

  it should "keep a vertical alignment of the body to the body" in {
    val input = LayoutInput(Vector(section(Vector(text("a")), align = PageAlign.Bottom)))
      .withStories(PageStories(footnotes = Map(id("a") -> Vector(note("n1", "n1p")))))
    val layout = compose(input, Map("a" -> lines(2), "n1p" -> lines(1)))

    val parts = layout.pages.head.fragments.map(f => f.block.value -> f.top).toMap
    parts("n1p") shouldBe 180.0
    parts("a") shouldBe 128.0
  }

  "A composition from the layout before" should "end as a fresh one with notes and headers" in {
    var divided = 0
    var resumed = 0
    (1 to 200).foreach { seed =>
      val random = new Random(seed.toLong * 7919)
      val count  = 10 + random.nextInt(40)
      var specs = (0 until count).map(i => id(s"b$i") -> Spec(lines = 1 + random.nextInt(12))).toMap
      var notes = Map.empty[NodeId, Vector[LayoutNote]]
      var refs  = Map.empty[NodeId, Int]
      (0 until count).filter(_ => random.nextInt(4) == 0).foreach { i =>
        val made = (0 until 1 + random.nextInt(2)).map { k =>
          val name = s"n$i-$k"
          specs = specs.updated(
            id(s"$name-p"),
            Spec(lines = 1 + random.nextInt(if seed % 5 == 0 then 14 else 4))
          )
          refs = refs.updated(id(name), random.nextInt(specs(id(s"b$i")).lines))
          note(name, s"$name-p")
        }.toVector
        notes = notes.updated(id(s"b$i"), made)
      }
      val heights =
        Map(id("hd") -> (20.0 + random.nextInt(40)), id("ft") -> 10.0 * random.nextInt(4))
      def input(stories: PageStories) =
        LayoutInput(
          Vector(
            section(
              (0 until count).map(i => text(s"b$i")).toVector,
              geometry = paper,
              columns = 1 + seed % 2
            )
          )
        ).withStories(stories)
      val stories = PageStories(
        Vector(
          SectionStories(
            Map(HeaderFooterVariant.Default -> id("hd")),
            Map(HeaderFooterVariant.Default -> id("ft"))
          )
        ),
        notes
      )
      val before = input(stories)
      val old    = PageComposer.compose(before, StoryKit(specs, heights, refs))

      // A block or a note grows or shrinks, or the header changes its height.
      var changedSpecs   = specs
      var changedHeights = heights
      var touched        = Set.empty[NodeId]
      random.nextInt(3) match
        case 0 =>
          val block = id(s"b${random.nextInt(count)}")
          changedSpecs = specs.updated(block, Spec(lines = 1 + random.nextInt(12)))
          touched = Set(block)
        case 1 if notes.nonEmpty =>
          val noted = notes.values.flatten.toVector
          val block = noted(random.nextInt(noted.length)).blocks.head.id
          changedSpecs = specs.updated(block, Spec(lines = 1 + random.nextInt(10)))
          touched = Set(block)
        case _ =>
          changedHeights = heights.updated(id("hd"), 20.0 + random.nextInt(60))
      val after       = input(stories)
      val fresh       = PageComposer.compose(after, StoryKit(changedSpecs, changedHeights, refs))
      val composition =
        PageComposer.start(after, StoryKit(changedSpecs, changedHeights, refs), Some(old), touched)
      composition.advance(Int.MaxValue)

      withClue(s"seed $seed, touched ${touched.map(_.value)}:\n${outline(old)}\n") {
        outline(composition.layout) shouldBe outline(fresh)
        composition.layout.pages shouldBe fresh.pages
        composition.layout.starts shouldBe fresh.starts
      }
      if fresh.pages.exists(_.fragments.exists(f => stories.isNoteBlock(f.block) && f.part > 0))
      then divided += 1
      if composition.layout.pages.headOption.exists(_ eq old.pages.head) then resumed += 1
    }
    // Notes were divided in some documents, and most compositions kept their first page.
    divided should be > 5
    resumed should be > 50
  }

  it should "find the parts of a block on pages that hold notes" in {
    val input = LayoutInput(Vector(section((0 until 30).map(i => text(s"b$i")).toVector)))
      .withStories(PageStories(footnotes = Map(id("b3") -> Vector(note("n1", "n1p")))))
    val layout =
      compose(input, (0 until 30).map(i => s"b$i" -> lines(3)).toMap + ("n1p" -> lines(4)))

    (0 until 30).foreach(i =>
      layout.partsOf(id(s"b$i"), input.positions) shouldBe layout.fragmentsOf(id(s"b$i"))
    )
    layout.fragmentsOf(id("n1p")).map(_._1) shouldBe Vector(layout.pagesOf(id("b3")).head)
  }
