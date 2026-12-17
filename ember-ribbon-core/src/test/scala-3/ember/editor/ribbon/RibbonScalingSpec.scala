package ember.editor.ribbon

import org.scalatest.funsuite.AnyFunSuite

import scala.util.Random

/** The properties of docs/RIBBON-PLAN.md, 7.2, over generated widths and orders, and the widths of
  * 7.5, measured on the design's mock-ups.
  */
final class RibbonScalingSpec extends AnyFunSuite:

  private final case class Tab(widths: Vector[Vector[Double]], order: Vector[Int], gap: Double)

  private def generated(random: Random): Tab =
    val groups = 1 + random.nextInt(8)
    val widths = Vector.fill(groups) {
      // Mostly narrower from layout to layout, as a definition means it, and sometimes not.
      val start = 60 + random.nextInt(500)
      Vector.iterate(start.toDouble, 1 + random.nextInt(6))(last =>
        math.max(30.0, last + random.nextInt(60) - random.nextInt(200))
      )
    }
    val steps = widths.indices.flatMap(group => Vector.fill(widths(group).size - 1)(group)).toVector
    Tab(
      widths,
      random.shuffle(steps).take(random.nextInt(steps.size + 1)),
      if random.nextBoolean() then 0.0 else random.nextInt(8).toDouble
    )

  private def solve(tab: Tab, width: Double) =
    RibbonScaling.solve(tab.widths, tab.order, tab.gap, width)

  private def used(tab: Tab, layouts: Vector[Int]) =
    RibbonScaling.used(tab.widths, layouts, tab.gap)

  private val tabs = (1 to 400).map(seed => generated(new Random(seed)))

  private def widthsFor(tab: Tab) =
    val most = used(tab, tab.widths.map(_ => 0)) + 20
    Vector.tabulate(60)(step => most * step / 59.0)

  test("the choice is a function of the width, however the window came to it") {
    tabs.foreach { tab =>
      val growing   = widthsFor(tab).map(solve(tab, _))
      val shrinking = widthsFor(tab).reverse.map(solve(tab, _)).reverse
      assert(growing == shrinking)
    }
  }

  test("a narrower width gives no group a wider layout") {
    tabs.foreach { tab =>
      widthsFor(tab).map(solve(tab, _)).sliding(2).foreach {
        case Vector(narrow, wide) =>
          tab.widths.indices.foreach { group =>
            assert(tab.widths(group)(narrow(group)) <= tab.widths(group)(wide(group)))
            assert(narrow(group) >= wide(group))
          }
        case _ => ()
      }
    }
  }

  test("it fits wherever a ribbon of the tab's steps fits, and is then as wide as they allow") {
    tabs.foreach { tab =>
      val ladders  = tab.widths.map(RibbonScaling.ladder)
      val smallest = used(tab, ladders.map(_.last))
      widthsFor(tab).foreach { width =>
        val layouts = solve(tab, width)
        if width >= smallest then assert(used(tab, layouts) <= width + 1e-9)
        else assert(layouts == ladders.map(_.last))
        // One step less would not fit: no step was taken for nothing but those before the last.
        if layouts != tab.widths.map(_ => 0) then assert(used(tab, tab.widths.map(_ => 0)) > width)
      }
    }
  }

  test("a group steps only through layouts that are narrower than the one before") {
    assert(RibbonScaling.ladder(Vector(300, 200, 100)) == Vector(0, 1, 2))
    // A label beside its icon wider than under it, and a collapsed button wider than two icons.
    assert(RibbonScaling.ladder(Vector(98.2, 113)) == Vector(0))
    assert(RibbonScaling.ladder(Vector(182.7, 75.5, 102.6)) == Vector(0, 1))
    assert(RibbonScaling.ladder(Vector(155.8, 110.6, 101.4)) == Vector(0, 1, 2))
    tabs.foreach(tab =>
      widthsFor(tab).foreach(width =>
        solve(tab, width)
          .zip(tab.widths)
          .foreach((layout, widths) => assert(RibbonScaling.ladder(widths).contains(layout)))
      )
    )
  }

  test("without an order the groups collapse from the end of the tab") {
    val widths = Vector(Vector(200.0, 50.0), Vector(200.0, 50.0), Vector(200.0, 50.0))
    assert(RibbonScaling.solve(widths, Vector.empty, 0, 600) == Vector(0, 0, 0))
    assert(RibbonScaling.solve(widths, Vector.empty, 0, 599) == Vector(0, 0, 1))
    assert(RibbonScaling.solve(widths, Vector.empty, 0, 449) == Vector(0, 1, 1))
    assert(RibbonScaling.solve(widths, Vector.empty, 0, 299) == Vector(1, 1, 1))
    assert(RibbonScaling.solve(widths, Vector.empty, 0, 10) == Vector(1, 1, 1))
    assert(RibbonScaling.solve(Vector.empty, Vector(1, 2), 4, 10) == Vector.empty)
    // The order may name a group that is not there.
    assert(RibbonScaling.solve(widths, Vector(7, 0), 0, 599) == Vector(1, 0, 0))
  }

  test("Home at the widths of 7.5, from the mock-ups' measurements") {
    val clipboard = Vector(245.5, 123.3, 93.2)
    val font      = Vector(301, 192, 166, 93.7)
    val paragraph = Vector(173, 126, 80.3)
    val styles    = Vector[Double](528, 446, 364, 282, 200, 90.5)
    val editing   = Vector(182.7, 75.5, 102.6)
    val widths    = Vector(clipboard, font, paragraph, styles, editing)
    // styles, styles, editing, clipboard, styles, font, paragraph, styles, font, styles, …
    val order               = Vector(3, 3, 4, 0, 3, 1, 2, 3, 1, 3, 4, 0, 2, 1)
    def at(width: Double)   = RibbonScaling.solve(widths, order, 0, width - 12)
    def wide(width: Double) = RibbonScaling.used(widths, at(width), 0).round
    assert(at(1443) == Vector(0, 0, 0, 0, 0) && wide(1443) == 1430)
    assert(at(1440) == Vector(0, 0, 0, 1, 0) && wide(1440) == 1348)
    assert(at(1280) == Vector(0, 0, 0, 2, 0) && wide(1280) == 1266)
    assert(at(1152) == Vector(1, 0, 0, 2, 1) && wide(1152) == 1037)
    assert(at(1024) == Vector(1, 0, 0, 3, 1) && wide(1024) == 955)
    assert(at(960) == Vector(1, 1, 0, 3, 1) && wide(960) == 846)
    assert(at(800) == Vector(1, 1, 1, 4, 1) && wide(800) == 717)
    assert(at(720) == Vector(1, 2, 1, 4, 1) && wide(720) == 691)
    assert(at(640) == Vector(1, 2, 1, 5, 1) && wide(640) == 581)
  }
