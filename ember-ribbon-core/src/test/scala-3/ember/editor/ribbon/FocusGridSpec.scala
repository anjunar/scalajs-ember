package ember.editor.ribbon

import org.scalatest.funsuite.AnyFunSuite

import scala.util.Random

/** Where the arrow keys go (docs/RIBBON-PLAN.md, 9.3), over layouts of every shape;
  * `WordRibbonSpec` of `ember-review-actions` runs the same checks over the Word profile's ribbon.
  */
final class FocusGridSpec extends AnyFunSuite:

  import FocusKey.*

  private def cell(
      group: Int,
      x: Double,
      y: Double,
      width: Double,
      height: Double,
      column: Int = 0
  ) = FocusCell(group, column, Box(x, y, width, height))

  // A tall button, a stack of three, then a strip of two rows, then a stack of one.
  private val panel = Vector(
    cell(0, 0, 0, 50, 82),
    cell(0, 56, 0, 100, 26, 1),
    cell(0, 56, 28, 80, 26, 1),
    cell(0, 56, 56, 120, 26, 1),
    cell(1, 200, 10, 136, 26),
    cell(1, 337, 10, 54, 26),
    cell(1, 200, 46, 26, 26),
    cell(1, 227, 46, 26, 26),
    cell(1, 254, 46, 26, 26),
    cell(2, 420, 0, 26, 26),
    cell(2, 447, 0, 26, 26)
  )

  private def walk(from: Int, keys: FocusKey*): Int =
    keys
      .foldLeft(FocusGrid.at(panel, from))((at, key) =>
        FocusGrid.next(panel, at, key).getOrElse(at)
      )
      .cell

  test("sideways along the row, across the border of a group and over a tall control") {
    assert(walk(1, Right) == 4)
    assert(walk(1, Right, Right) == 5)
    assert(walk(1, Right, Right, Left, Left) == 1)
    // Over the tall button and back: the row is kept.
    assert(walk(3, Left) == 0)
    assert(walk(3, Left, Right) == 3)
    assert(walk(2, Left, Right) == 2)
    assert(FocusGrid.next(panel, FocusGrid.at(panel, 0), Left).isEmpty)
  }

  test("no group is passed over where it has nothing on the row") {
    // The last group has its two buttons in the first row only; the third row comes to them.
    assert(walk(8, Right) == 9)
    assert(walk(8, Right, Right) == 10)
    assert(walk(8, Right, Right, Left, Left) == 8)
  }

  test("no column of a group is passed over either") {
    // A tall button, a stack of one, which the line through the button's middle does not meet, and
    // another tall button.
    val cells = Vector(
      cell(0, 0, 0, 50, 82),
      cell(0, 56, 0, 100, 26, 1),
      cell(0, 162, 0, 50, 82, 2)
    )
    def go(at: FocusAt, key: FocusKey) = FocusGrid.next(cells, at, key).get
    val start                          = FocusGrid.at(cells, 0)
    assert(go(start, Right).cell == 1)
    assert(go(go(start, Right), Right).cell == 2)
    assert(go(go(go(start, Right), Right), Left).cell == 1)
    assert(go(go(go(go(start, Right), Right), Left), Left).cell == 0)
  }

  test("up and down in the group, along a column that is kept") {
    assert(walk(4, Down) == 8)
    assert(walk(4, Down, Up) == 4)
    assert(walk(5, Down) == 8)
    assert(walk(5, Down, Up) == 5)
    assert(walk(1, Down, Down) == 3)
    assert(walk(3, Up, Up) == 1)
    assert(FocusGrid.next(panel, FocusGrid.at(panel, 0), Down).isEmpty)
    assert(FocusGrid.next(panel, FocusGrid.at(panel, 4), Up).isEmpty)
  }

  test("group by group, and to both ends") {
    assert(walk(3, NextGroup) == 4)
    assert(walk(3, NextGroup, NextGroup) == 9)
    assert(walk(3, NextGroup, NextGroup, NextGroup) == 9)
    assert(walk(9, PreviousGroup) == 4)
    assert(walk(7, First) == 0)
    assert(walk(7, Last) == 10)
  }

  // Groups of one to three columns, each a tall control, a stack or a strip.
  private def generated(random: Random): Vector[FocusCell] =
    var left                                              = 0.0
    def drawn(group: Int, column: Int): Vector[FocusCell] =
      left += 6
      val start = left
      val cells = random.nextInt(3) match
        case 0 => Vector(cell(group, start, 0, 60, 82, column))
        case 1 =>
          Vector.tabulate(1 + random.nextInt(3))(row =>
            cell(group, start, row * 28.0, 40.0 + random.nextInt(90), 26, column)
          )
        case _ =>
          val count = 2 + random.nextInt(2)
          val space = (82.0 - count * 26) / (count + 1)
          Vector
            .tabulate(count) { row =>
              var x = start
              Vector.fill(1 + random.nextInt(6)) {
                val width = if random.nextInt(4) == 0 then 90.0 else 26.0
                val made  = cell(group, x, space + row * (26 + space), width, 26, column)
                x += width + 1
                made
              }
            }
            .flatten
      left = cells.map(_.box.right).max
      cells
    Vector
      .tabulate(1 + random.nextInt(6)) { group =>
        left += 14
        Vector.tabulate(1 + random.nextInt(3))(drawn(group, _)).flatten
      }
      .flatten

  private val panels = (1 to 300).map(seed => generated(new Random(seed)))

  test("every control can be reached from every other") {
    panels.foreach { cells =>
      val reached = scala.collection.mutable.Set(0)
      val queue   = scala.collection.mutable.Queue(0)
      while queue.nonEmpty do
        val from = queue.dequeue()
        Vector(Left, Right, Up, Down).foreach { key =>
          FocusGrid
            .next(cells, FocusGrid.at(cells, from), key)
            .foreach(at => if reached.add(at.cell) then queue.enqueue(at.cell))
        }
      assert(reached.size == cells.size)
      // And back: the first is reached from each.
      cells.indices.foreach { from =>
        val home = FocusGrid.next(cells, FocusGrid.at(cells, from), First)
        assert(home.map(_.cell).contains(0))
      }
    }
  }

  test("a step to the side and back ends where it began, as does a whole way across") {
    panels.foreach { cells =>
      cells.indices.foreach { from =>
        val start = FocusGrid.at(cells, from)
        Vector(Right -> Left, Left -> Right).foreach { (there, back) =>
          FocusGrid.next(cells, start, there).foreach { at =>
            assert(FocusGrid.next(cells, at, back).map(_.cell).contains(from), s"$there from $from")
          }
          val way =
            Iterator
              .iterate(Option(start))(_.flatMap(FocusGrid.next(cells, _, there)))
              .takeWhile(_.isDefined)
              .flatten
              .toVector
          assert(way.map(_.cell).distinct.size == way.size, "no circle")
          val home = way.tail.foldLeft(way.last)((at, _) => FocusGrid.next(cells, at, back).get)
          assert(home.cell == from)
        }
      }
    }
  }
