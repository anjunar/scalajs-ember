package ember.editor.layout

import ember.editor.section.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import LayoutTestKit.*

/** The page composer's rules with fixed metrics (docs/WORD-LEVEL-PLAN.md, 5.7.2), alike on JS and
  * the JVM. A page's body is ten lines of 20 px.
  */
final class PageComposerSpec extends AnyFlatSpec with Matchers:

  private def lines(count: Int): Spec = Spec(lines = count)

  "The composer" should "fill a page and break a paragraph between its lines" in {
    val layout = single("a" -> lines(4), "b" -> lines(4), "c" -> lines(4))

    outline(layout) shouldBe "1[a b c0-2] 2[c2-]"
    layout.render shouldBe
      """page 0 number 1 section 0 first
        |  region 0 top 0.0 height 200.0
        |    column 0 x 0.0 width 240.0
        |      a whole top 0.0 height 80.0
        |      b whole top 80.0 height 80.0
        |      c part 0 lines 0-2 top 160.0 height 40.0
        |page 1 number 2 section 0
        |  region 0 top 0.0 height 40.0
        |    column 0 x 0.0 width 240.0
        |      c part 1 lines 2-end top 0.0 height 40.0 offset 40.0
        |""".stripMargin
  }

  it should "ask for the lines of a block only where it crosses an edge" in {
    val measurer = FixedMeasurer(Map(id("a") -> lines(4), id("b") -> lines(4), id("c") -> lines(4)))
    PageComposer.compose(
      LayoutInput(Vector(section(Vector(text("a"), text("b"), text("c"))))),
      measurer
    )

    measurer.asked.toVector shouldBe Vector(id("c"))
  }

  it should "leave no widow: a last line alone moves its paragraph" in {
    outline(single("a" -> lines(8), "b" -> lines(3))) shouldBe "1[a] 2[b]"
  }

  it should "leave no orphan: a first line alone moves its paragraph" in {
    outline(single("a" -> lines(9), "b" -> lines(5))) shouldBe "1[a] 2[b]"
  }

  it should "break anywhere without widow control" in {
    val layout = compose(
      Map("a" -> lines(8), "b" -> lines(3)),
      section(Vector(text("a"), text("b", BlockRules(widowControl = false))))
    )

    outline(layout) shouldBe "1[a b0-2] 2[b2-]"
  }

  it should "keep a heading with the paragraph after it" in {
    val layout = compose(
      Map("a" -> lines(8), "h" -> lines(1), "b" -> lines(3)),
      section(Vector(text("a"), text("h", BlockRules(keepWithNext = true)), text("b")))
    )

    outline(layout) shouldBe "1[a] 2[h b]"
  }

  it should "move a heading with a paragraph that would leave a widow where two of its lines fit" in {
    // Two lines of b fit below h, but the third alone on the next page is a widow: b moves whole,
    // and h with it (F-WL5P-14).
    val moved = compose(
      Map("a" -> lines(7), "h" -> lines(1), "b" -> lines(3)),
      section(Vector(text("a"), text("h", BlockRules(keepWithNext = true)), text("b")))
    )
    outline(moved) shouldBe "1[a] 2[h b]"

    // With five lines, three stay below h and two go on.
    val divided = compose(
      Map("a" -> lines(6), "h" -> lines(1), "b" -> lines(5)),
      section(Vector(text("a"), text("h", BlockRules(keepWithNext = true)), text("b")))
    )
    outline(divided) shouldBe "1[a h b0-3] 2[b3-]"
  }

  it should "give up keeping a chain that would not fit on an empty page" in {
    val headings = (1 to 11).map(index => s"h$index")
    val layout   = compose(
      (headings.map(_ -> lines(1)) ++ Seq("a" -> lines(5), "b" -> lines(1))).toMap,
      section(
        text("a") +: headings.map(text(_, BlockRules(keepWithNext = true))).toVector :+ text("b")
      )
    )

    // h1 and h2 stay: the chain from them would not fit on an empty page. From h3 on it would.
    outline(layout) shouldBe "1[a h1 h2] 2[h3 h4 h5 h6 h7 h8 h9 h10 h11 b]"
  }

  it should "keep the lines of a paragraph together" in {
    val layout = compose(
      Map("a" -> lines(8), "b" -> lines(4)),
      section(Vector(text("a"), text("b", BlockRules(keepLines = true))))
    )

    outline(layout) shouldBe "1[a] 2[b]"
  }

  it should "split a paragraph that keeps its lines but is taller than a page" in {
    val layout = compose(
      Map("a" -> lines(14)),
      section(Vector(text("a", BlockRules(keepLines = true))))
    )

    outline(layout) shouldBe "1[a0-10] 2[a10-]"
  }

  it should "begin a page before a paragraph that asks for it, unless the page is empty" in {
    val rules = BlockRules(pageBreakBefore = true)
    outline(compose(Map(), section(Vector(text("a"), text("b", rules))))) shouldBe "1[a] 2[b]"
    outline(compose(Map(), section(Vector(text("b", rules), text("a"))))) shouldBe "1[b a]"
  }

  it should "break where the text asks for a page break" in {
    val specs = Map("a" -> Spec(lines = 4, forced = Map(1 -> ForcedBreak.Page)))
    outline(compose(specs, section(Vector(text("a", forced = true), text("b"))))) shouldBe
      "1[a0-2] 2[a2- b]"

    val atEnd = Map("a" -> Spec(lines = 2, forced = Map(1 -> ForcedBreak.Page)))
    outline(
      compose(atEnd, section(Vector(text("a", forced = true), text("b"))))
    ) shouldBe "1[a] 2[b]"
  }

  it should "leave out the space before at the top of a page a natural break began" in {
    val layout     = single("a" -> lines(9), "b" -> Spec(lines = 2, spaceBefore = 10))
    val (_, moved) = layout.fragmentsOf(id("b")).head

    outline(layout) shouldBe "1[a] 2[b]"
    moved.offset shouldBe 10.0
    moved.height shouldBe 40.0
    single("b" -> Spec(lines = 2, spaceBefore = 10)).pages.head.fragments.head.height shouldBe 50.0

    val forced = compose(
      Map("a" -> lines(1), "b" -> Spec(lines = 2, spaceBefore = 10)),
      section(Vector(text("a"), text("b", BlockRules(pageBreakBefore = true))))
    )
    forced.fragmentsOf(id("b")).head._2.offset shouldBe 0.0
  }

  it should "let the space after hang over the bottom of a page" in {
    val layout = single("a" -> lines(9), "b" -> Spec(lines = 1, spaceAfter = 15))

    outline(layout) shouldBe "1[a b]"
    layout.pages.head.fragments.last.height shouldBe 20.0
  }

  it should "break a table between rows and repeat its header rows" in {
    val layout = compose(Map("t" -> Spec(lines = 12, headers = 2)), section(Vector(rows("t"))))

    outline(layout) shouldBe "1[t0-10] 2[t10-]"
    val (_, later) = layout.fragmentsOf(id("t")).last
    later.header shouldBe 40.0
    later.height shouldBe 80.0
  }

  it should "break a table without widow control" in {
    val layout =
      compose(Map("a" -> lines(9), "t" -> lines(3)), section(Vector(text("a"), rows("t"))))

    outline(layout) shouldBe "1[a t0-1] 2[t1-]"
  }

  it should "clip a block taller than a page that cannot break" in {
    val layout = compose(Map("p" -> lines(15)), section(Vector(atom("p"), text("b"))))

    outline(layout) shouldBe "1[p] 2[b]"
    layout.pages.head.fragments.head.height shouldBe 200.0
  }

  it should "fill the columns of a section one after the other" in {
    val layout = compose(
      Map("a" -> lines(6), "b" -> lines(6), "c" -> lines(6)),
      section(Vector(text("a"), text("b"), text("c")), columns = 2)
    )

    outline(layout) shouldBe "1[a b0-4 | b4- c]"
    layout.pages.head.regions.head.columns.map(_.box.x) shouldBe Vector(0.0, 130.0)
  }

  it should "measure a block in a column at the column's width" in {
    val layout = compose(
      Map("a" -> Spec(chars = Some(48))),
      section(Vector(text("a")), columns = 2)
    )

    layout.pages.head.fragments.head.height shouldBe 100.0
  }

  it should "break where the text asks for a column break" in {
    val specs = Map(
      "a" -> Spec(lines = 2, forced = Map(1 -> ForcedBreak.Column)),
      "b" -> Spec(lines = 2, forced = Map(1 -> ForcedBreak.Column))
    )
    val layout = compose(
      specs,
      section(Vector(text("a", forced = true), text("b", forced = true), text("c")), columns = 2)
    )

    outline(layout) shouldBe "1[a | b] 2[c | ]"
  }

  "Sections" should "begin on the next page" in {
    outline(
      compose(Map(), section(Vector(text("a"))), section(Vector(text("b"))))
    ) shouldBe "1[a] 2[b]"
  }

  it should "begin on an odd page, with a blank page between where needed" in {
    val layout = compose(
      Map(),
      section(Vector(text("a"))),
      section(Vector(text("b")), SectionStart.OddPage)
    )

    outline(layout) shouldBe "1[a] 2[blank] 3[b]"
    layout.pages.map(_.first) shouldBe Vector(true, false, true)
  }

  it should "begin on an even page" in {
    val layout = compose(
      Map(),
      section(Vector(text("a"))),
      section(Vector(text("b")), SectionStart.EvenPage),
      section(Vector(text("c")), SectionStart.EvenPage)
    )

    outline(layout) shouldBe "1[a] 2[b] 3[blank] 4[c]"
  }

  it should "restart the page numbers where a section says so" in {
    val layout = compose(
      Map(),
      section(Vector(text("a"))),
      section(Vector(text("b")), numbering = PageNumbering(roman, Some(1)))
    )

    outline(layout) shouldBe "1[a] 1[b]"
    layout.pages.map(_.format) shouldBe Vector(PageNumbering().format, roman)
  }

  it should "begin below what stands on the page when it is continuous" in {
    val layout = compose(
      Map("a" -> lines(3), "b" -> lines(3)),
      section(Vector(text("a"))),
      section(Vector(text("b")), SectionStart.Continuous)
    )

    outline(layout) shouldBe "1[a / b]"
    layout.pages.head.regions.map(_.top) shouldBe Vector(0.0, 60.0)
  }

  it should "balance the columns before a continuous section break" in {
    val layout = compose(
      Map("a" -> lines(6), "b" -> lines(4), "c" -> lines(2)),
      section(Vector(text("a"), text("b")), columns = 2),
      section(Vector(text("c")), SectionStart.Continuous)
    )

    outline(layout) shouldBe "1[a | b / c]"
    layout.pages.head.regions.head.height shouldBe 120.0 +- 0.5
    layout.pages.head.regions(1).top shouldBe 120.0 +- 0.5
  }

  it should "begin a page when a continuous section has another page size" in {
    val layout = compose(
      Map(),
      section(Vector(text("a"))),
      section(Vector(text("b")), SectionStart.Continuous, geometry = small.copy(width = 400))
    )

    outline(layout) shouldBe "1[a] 2[b]"
    layout.pages(1).geometry.width shouldBe 400.0
  }

  it should "restart the numbers on the page after a continuous section begins" in {
    val layout = compose(
      Map("a" -> lines(3), "b" -> lines(12)),
      section(Vector(text("a"))),
      section(
        Vector(text("b")),
        SectionStart.Continuous,
        numbering = PageNumbering(start = Some(10))
      )
    )

    outline(layout) shouldBe "1[a / b0-7] 10[b7-]"
  }

  "The vertical alignment" should "centre or lower the parts of a page" in {
    def tops(align: PageAlign) =
      compose(Map("a" -> lines(2)), section(Vector(text("a")), align = align)).pages.head.fragments
        .map(_.top)

    tops(PageAlign.Center) shouldBe Vector(80.0)
    tops(PageAlign.Bottom) shouldBe Vector(160.0)
  }

  it should "share the free space out on a page that does not end its section" in {
    val layout = compose(
      Map("a" -> lines(4), "b" -> lines(4), "c" -> lines(3)),
      section(Vector(text("a"), text("b"), text("c")), align = PageAlign.Justify)
    )

    outline(layout) shouldBe "1[a b] 2[c]"
    layout.pages.head.fragments.map(_.top) shouldBe Vector(0.0, 120.0)
    layout.pages(1).fragments.map(_.top) shouldBe Vector(0.0)
  }

  "A composition" should "come out the same when advanced a page at a time" in {
    val specs = Map("a" -> lines(7), "b" -> lines(9), "c" -> lines(5), "d" -> lines(13))
    val input = LayoutInput(
      Vector(
        section(Vector(text("a"), text("b"))),
        section(Vector(text("c"), text("d")), SectionStart.OddPage)
      )
    )
    val composition = PageComposer.start(input, FixedMeasurer(specs.map((k, v) => id(k) -> v)))
    var steps       = 0
    while !composition.advance(1) do steps += 1

    composition.layout shouldBe PageComposer.compose(
      input,
      FixedMeasurer(specs.map((k, v) => id(k) -> v))
    )
    steps should be > 2
  }

  "An empty body" should "have one page" in {
    val layout = compose(Map(), section(Vector.empty))

    layout.pages.length shouldBe 1
    layout.pages.head.first shouldBe true
  }
