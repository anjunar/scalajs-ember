package ember.editor.layout

import ember.editor.core.*
import ember.editor.section.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import LayoutTestKit.*

/** Line numbers over composed pages with fixed metrics (WL9): which lines count, which show their
  * number, where the numbers stand and where they start again. A page's body is ten lines of 20 px;
  * Word's automatic distance is 24 px.
  */
final class LineNumbersSpec extends AnyFlatSpec with Matchers:

  private def lines(count: Int): Spec = Spec(lines = count)

  private def labels(
      specs: Map[String, Spec],
      numbering: Vector[LineNumbering],
      sections: LayoutSection*
  )(counted: NodeId => Boolean = _ => true): Vector[Vector[LineLabel]] =
    val input    = LayoutInput(sections.toVector)
    val measurer = FixedMeasurer(specs.map((name, spec) => id(name) -> spec))
    LineNumbers.of(PageComposer.compose(input, measurer), input, measurer, numbering, counted)

  // Each page's numbers, pages split by `|`.
  private def numbers(of: Vector[Vector[LineLabel]]): String =
    of.map(_.map(_.number).mkString(" ")).mkString(" | ")

  private val each = LineNumbering()

  "Line numbers" should "number every line of the text, from the top, left of the column" in {
    val shown = labels(
      Map("a" -> lines(3), "b" -> lines(2)),
      Vector(each),
      section(Vector(text("a"), text("b")))
    )()

    numbers(shown) shouldBe "1 2 3 4 5"
    shown.head.map(label => (label.top, label.bottom)) shouldBe
      Vector((0.0, 20.0), (20.0, 40.0), (40.0, 60.0), (60.0, 80.0), (80.0, 100.0))
    shown.head.map(_.end).distinct shouldBe Vector(-24.0)
    shown.head.map(_.page).distinct shouldBe Vector(0)
  }

  it should "show only every n-th number, and start at the number asked for" in {
    val specs = Map("a" -> lines(9))
    numbers(
      labels(specs, Vector(LineNumbering(countBy = 5)), section(Vector(text("a"))))()
    ) shouldBe
      "5"
    numbers(
      labels(specs, Vector(LineNumbering(countBy = 2, start = 4)), section(Vector(text("a"))))()
    ) shouldBe "4 6 8 10 12"
  }

  it should "number nothing in a section whose count is 0, and measure nothing for it" in {
    val input    = LayoutInput(Vector(section(Vector(text("a")))))
    val measurer = FixedMeasurer(Map(id("a") -> lines(3)))
    val layout   = PageComposer.compose(input, measurer)
    measurer.asked.clear()

    LineNumbers.of(layout, input, measurer, Vector(LineNumbering.off), _ => true) shouldBe
      Vector(Vector.empty)
    measurer.asked shouldBe empty
  }

  it should "start again on each page, or count on through the pages" in {
    val specs                           = Map("a" -> lines(8), "b" -> lines(6))
    def run(restart: LineNumberRestart) = numbers(
      labels(
        specs,
        Vector(LineNumbering(restart = restart)),
        section(Vector(text("a"), text("b")))
      )()
    )

    run(LineNumberRestart.EachPage) shouldBe "1 2 3 4 5 6 7 8 9 10 | 1 2 3 4"
    run(LineNumberRestart.Continuous) shouldBe "1 2 3 4 5 6 7 8 9 10 | 11 12 13 14"
  }

  it should "count a block's later part on from its first, at the part's place" in {
    val shown = labels(
      Map("a" -> lines(8), "b" -> lines(6)),
      Vector(LineNumbering(restart = LineNumberRestart.Continuous)),
      section(Vector(text("a"), text("b")))
    )()

    // b's first two lines end the first page, its last four begin the second.
    shown(1).map(label => (label.number, label.top)) shouldBe
      Vector((11, 0.0), (12, 20.0), (13, 40.0), (14, 60.0))
  }

  it should "count column by column, each number left of its own column" in {
    val shown = labels(
      Map("a" -> lines(14)),
      Vector(each),
      section(Vector(text("a", BlockRules(widowControl = false))), columns = 2)
    )()

    numbers(shown) shouldBe "1 2 3 4 5 6 7 8 9 10 11 12 13 14"
    // Two columns of 110 px with 20 between them.
    shown.head.map(_.end).distinct shouldBe Vector(-24.0, 106.0)
    shown.head.drop(10).map(_.top) shouldBe Vector(0.0, 20.0, 40.0, 60.0)
  }

  it should "start again in each section, skip a section without them, and count on after it" in {
    val shown = labels(
      Map("a" -> lines(2), "b" -> lines(2), "c" -> lines(2), "d" -> lines(2)),
      Vector(
        each,
        LineNumbering(restart = LineNumberRestart.EachSection),
        LineNumbering.off,
        LineNumbering(restart = LineNumberRestart.Continuous)
      ),
      section(Vector(text("a"))),
      section(Vector(text("b")), SectionStart.Continuous),
      section(Vector(text("c")), SectionStart.Continuous),
      section(Vector(text("d")), SectionStart.Continuous)
    )()

    numbers(shown) shouldBe "1 2 1 2 3 4"
    shown.head.map(_.top) shouldBe Vector(0.0, 20.0, 40.0, 60.0, 120.0, 140.0)
  }

  it should "not count a table's rows, a block standing alone, or a block left out" in {
    val shown = labels(
      Map("a" -> lines(2), "t" -> lines(3), "r" -> lines(1), "s" -> lines(2), "b" -> lines(1)),
      Vector(each),
      section(Vector(text("a"), rows("t"), atom("r"), text("s"), text("b")))
    )(block => block != id("s"))

    numbers(shown) shouldBe "1 2 3"
    shown.head.map(_.top) shouldBe Vector(0.0, 20.0, 160.0)
  }

  it should "stand the given distance before the column" in {
    val shown = labels(
      Map("a" -> lines(1)),
      Vector(LineNumbering(distance = Some(Length.emu(Length.PerInch / 2)))),
      section(Vector(text("a")))
    )()

    shown.head.map(_.end) shouldBe Vector(-48.0)
  }

  it should "leave out the space before that a natural break leaves out" in {
    val shown = labels(
      Map("a" -> lines(9), "b" -> Spec(lines = 2, spaceBefore = 10)),
      Vector(each),
      section(Vector(text("a"), text("b")))
    )()

    numbers(shown) shouldBe "1 2 3 4 5 6 7 8 9 | 1 2"
    shown(1).map(_.top) shouldBe Vector(0.0, 20.0)
  }
