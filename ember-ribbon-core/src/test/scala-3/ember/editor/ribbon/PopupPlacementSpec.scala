package ember.editor.ribbon

import org.scalatest.funsuite.AnyFunSuite

import scala.util.Random

/** Where a popup stands (docs/RIBBON-PLAN.md, 10.1). */
final class PopupPlacementSpec extends AnyFunSuite:

  private val viewport = Box(0, 0, 1000, 700)

  test("under the control, lined up with its start") {
    val placed = PopupPlacement.place(Box(100, 60, 26, 26), 200, 300, viewport)
    assert(placed == PopupPlacement.Placed(100, 90, 300, above = false))
    assert(PopupPlacement.place(Box(400, 60, 26, 26), 200, 300, viewport, fromEnd = true).x == 226)
  }

  test("shifted sideways to stay in sight") {
    assert(PopupPlacement.place(Box(950, 60, 26, 26), 200, 300, viewport).x == 792)
    assert(PopupPlacement.place(Box(-20, 60, 26, 26), 200, 300, viewport).x == 8)
    // Wider than what is visible: its start stays in sight.
    assert(PopupPlacement.place(Box(300, 60, 26, 26), 1200, 300, viewport).x == 8)
  }

  test("above where there is no room below, with a scroll where neither side has room") {
    val above = PopupPlacement.place(Box(100, 600, 26, 26), 200, 300, viewport)
    assert(above.above && above.y == 296 && above.height == 300)
    val low = PopupPlacement.place(Box(100, 200, 26, 26), 200, 900, viewport)
    assert(!low.above && low.y == 230 && low.height == 462)
    val high = PopupPlacement.place(Box(100, 500, 26, 26), 200, 900, viewport)
    assert(high.above && high.y == 8 && high.height == 488)
  }

  test("in sight and off its control, wherever the control stands") {
    val random = new Random(7)
    (1 to 3000).foreach { _ =>
      val anchor = Box(random.nextInt(980), random.nextInt(670), 14 + random.nextInt(60), 26)
      val placed =
        PopupPlacement.place(anchor, 60 + random.nextInt(900), 20 + random.nextInt(900), viewport)
      assert(placed.y >= 8 - 1e-9 && placed.y + placed.height <= 692 + 1e-9)
      assert(placed.x >= 8)
      assert(placed.y >= anchor.bottom || placed.y + placed.height <= anchor.y)
    }
  }
