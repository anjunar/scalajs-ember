package ember.editor.ribbon

import org.scalatest.funsuite.AnyFunSuite

import scala.util.Random

/** The properties of docs/RIBBON-PLAN.md, 8.2, over generated lines, and its worked example. */
final class SingleLineSpec extends AnyFunSuite:

  private val Gap      = 2.0
  private val Divider  = 13.0
  private val Arrow    = 16.0
  private val Overflow = 34.0

  private def solve(groups: Vector[SingleLine.Group], width: Double) =
    SingleLine.solve(groups, Gap, Divider, Overflow, width)

  private def generated(random: Random): Vector[SingleLine.Group] =
    Vector.fill(1 + random.nextInt(7)) {
      val essentials = Vector.fill(1 + random.nextInt(7))(30.0 + random.nextInt(100))
      val items      = essentials.size + random.nextInt(4)
      new SingleLine.Group(essentials, Arrow, shown => items > shown)
    }

  private val lines = (1 to 400).map(seed => generated(new Random(seed)))

  private def widthsFor(groups: Vector[SingleLine.Group]) =
    val most = solve(groups, Double.MaxValue).width + 20
    Vector.tabulate(60)(step => most * step / 59.0)

  test("a narrower width shows no group more") {
    lines.foreach { groups =>
      widthsFor(groups).map(solve(groups, _)).sliding(2).foreach {
        case Vector(narrow, wide) =>
          groups.indices.foreach(group => assert(narrow.shown(group) <= wide.shown(group)))
          assert(narrow.width <= wide.width)
        case _ => ()
      }
    }
  }

  test("it fits wherever the first group's first control fits, and is full where all fits") {
    lines.foreach { groups =>
      val full = solve(groups, Double.MaxValue)
      assert(full.shown == groups.map(_.essentials.size))
      val first    = groups.head
      val smallest =
        first.essentials.head + (if first.more(1) then Arrow else 0.0) + Divider + Overflow
      widthsFor(groups).foreach { width =>
        val line = solve(groups, width)
        assert(line.shown.head >= 1, "the first group stays")
        if width >= smallest then assert(line.width <= width + 1e-9)
        if width >= full.width then assert(line == full)
      }
    }
  }

  test("whole groups go into the overflow only when every group is down to one control") {
    lines.foreach { groups =>
      widthsFor(groups).map(solve(groups, _)).foreach { line =>
        if line.shown.contains(0) then
          assert(line.shown.forall(_ <= 1))
          // The last groups first: what overflows is the end of the line.
          assert(line.shown.dropWhile(_ > 0).forall(_ == 0))
      }
    }
  }

  test("the group that shows the most gives up its last control, the later of two as full") {
    val even = Vector.fill(3)(new SingleLine.Group(Vector(30, 30), Arrow, _ < 2))
    val full = solve(even, Double.MaxValue)
    assert(solve(even, full.width - 1).shown == Vector(2, 2, 1))
    val uneven = Vector(
      new SingleLine.Group(Vector(30, 30, 30), Arrow, _ < 3),
      new SingleLine.Group(Vector(30), Arrow, _ => false)
    )
    assert(solve(uneven, solve(uneven, Double.MaxValue).width - 1).shown == Vector(2, 1))
  }

  test("Home at 1024 and 700 px, as in the plan") {
    // Paste (split) and the format painter; bold, italic, underline, size, family, text colour and
    // highlight; bullets, numbering, alignment; the style list; find and replace.
    val split = 44.0
    val home  = Vector(
      new SingleLine.Group(Vector(split, 30), Arrow, _ => true),
      new SingleLine.Group(Vector(30, 30, 30, 52, 124, split, split), Arrow, _ => true),
      new SingleLine.Group(Vector(30, 30, split), Arrow, _ => true),
      new SingleLine.Group(Vector(132), Arrow, _ => false),
      new SingleLine.Group(Vector(30), Arrow, _ => true)
    )
    val wide = solve(home, 1024 - 12)
    assert(wide.shown == Vector(2, 7, 3, 1, 1) && wide.shown.sum == 14)
    val narrow = solve(home, 700 - 12)
    // The font group has given up highlight, text colour and the family, in that order.
    assert(narrow.shown == Vector(2, 4, 3, 1, 1) && narrow.shown.sum == 11)
  }
