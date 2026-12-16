package ember.editor.fxpage

import ember.editor.core.*
import ember.editor.fx.*
import javafx.scene.input.KeyCode
import javafx.scene.shape.{LineTo, MoveTo, PathElement}
import org.scalatest.funsuite.AnyFunSuite

/** Caret, hit test, range and selection across a page edge, through FX3's position map: a location
  * is drawn by the fragment that shows it, the affinity chooses at the edge, and the caret keys and
  * the mouse cross pages.
  */
final class FxPageGeometrySpec extends AnyFunSuite:

  import FxPageFixture.*
  import FxPageGeometrySpec.*

  test("every index of a split paragraph is drawn on the page of its part, and hit there again") {
    using(new FxPageFixture(6)) { f =>
      val (block, page) = f.split
      f.fx {
        val view          = f.block(block)
        val positions     = f.editor.view.positions
        val (_, end0)     = view.fragments(0).range
        val (start1, end) = view.fragments(1).range
        (0 to view.length).foreach { index =>
          val location = FxLocation(block, index)
          assert(positions.locate(positions.pointAt(location).get).contains(location))
          val box = FxPositionMap.caretBox(positions.caretShape(location, atLineEnd = false)).get
          val expected = if index < start1 then page else page + 1
          assert(f.column.pageIndexAt((box._2 + box._3) / 2) == expected, s"index $index")
          // Inside the page's body.
          assert(
            box._2 >= bodyTop(f, expected) - Snap && box._3 <= bodyBottom(f, expected) + Snap
          )
          // The middle of the caret hits the index again (an index at a wrapped line's end may come back as the next line's start).
          val (hit, atEnd) = positions.hit(box._1, (box._2 + box._3) / 2).get
          assert(hit.block == block)
          assert(
            hit.index == index || (atEnd && hit.index == index),
            s"index $index hit as ${hit.index}"
          )
        }
        assert(end0 == start1)
        assert(end == view.length)
      }
    }
  }

  test(
    "at the edge the affinity chooses the page: the end of the last line before it, or the start of the next page"
  ) {
    using(new FxPageFixture(6)) { f =>
      val (block, page) = f.split
      f.fx {
        val positions   = f.editor.view.positions
        val (start1, _) = f.block(block).fragments(1).range
        val location    = FxLocation(block, start1)
        val before = FxPositionMap.caretBox(positions.caretShape(location, atLineEnd = true)).get
        val after  = FxPositionMap.caretBox(positions.caretShape(location, atLineEnd = false)).get
        assert(f.column.pageIndexAt((before._2 + before._3) / 2) == page)
        assert(f.column.pageIndexAt((after._2 + after._3) / 2) == page + 1)
        assert(math.abs(after._2 - (bodyTop(f, page + 1))) < 3.0)
        assert(before._1 > after._1, "the line end is right of the line start")
        assert(positions.fragmentOf(location, atLineEnd = true).get.index == 0)
        assert(positions.fragmentOf(location, atLineEnd = false).get.index == 1)
      }
    }
  }

  test("a selection across the edge is drawn on both pages and not in the gap between them") {
    using(new FxPageFixture(6)) { f =>
      val (block, page) = f.split
      val (_, end0)     = f.range(block, 0)
      val (start1, _)   = f.range(block, 1)
      f.select((block, end0 - 30), (block, start1 + 30))
      f.fx {
        val elements = f.editor.view.selectionElements
        val rects    = rectangles(elements)
        assert(rects.nonEmpty)
        val gapTop    = bodyBottom(f, page)
        val gapBottom = bodyTop(f, page + 1)
        assert(rects.exists(r => f.column.pageIndexAt((r._2 + r._4) / 2) == page))
        assert(rects.exists(r => f.column.pageIndexAt((r._2 + r._4) / 2) == page + 1))
        assert(
          rects.forall(r => r._4 <= gapTop + Snap || r._2 >= gapBottom - Snap),
          s"a rectangle in the gap: $rects"
        )
      }
    }
  }

  test(
    "a run decoration across the edge (background, underline) is drawn by each part over its own lines"
  ) {
    using(new FxPageFixture(6)) { f =>
      val (block, page) = f.split
      f.fx {
        val view        = f.block(block)
        val positions   = f.editor.view.positions
        val (start1, _) = view.fragments(1).range
        val (from, to)  = (start1 - 25, start1 + 25)
        view.fragments.zipWithIndex.foreach { (fragment, part) =>
          val (lo, hi) = fragment.range
          val a        = math.max(from, lo)
          val b        = math.min(to, hi)
          val at       = positions.origin(fragment)
          // The background: the fragment's own range shape. The underline: the flow's, over the part's range.
          val background =
            rectangles(FxPositionMap.translate(fragment.rangeShape(from, to), at.getX, at.getY))
          val underline = rectangles(
            FxPositionMap.translate(
              fragment.flow.getUnderlineShape(a, b).toVector,
              at.getX,
              at.getY
            )
          )
          assert(background.nonEmpty && underline.nonEmpty, s"part $part")
          (background ++ underline).foreach { r =>
            assert(f.column.pageIndexAt((r._2 + r._4) / 2) == page + part, s"part $part: $r")
            assert(r._2 >= bodyTop(f, page + part) - Snap)
            assert(r._4 <= bodyBottom(f, page + part) + Snap)
          }
        }
      }
    }
  }

  test("Down and Up cross the edge line by line, with and without Shift") {
    using(new FxPageFixture(6)) { f =>
      val (block, page)    = f.split
      val view             = f.block(block)
      val (lastLine, edge) = f.fx {
        val lines = view.fragments(0).allLines
        val edge  = view.fragments(1).fromLine
        (lines(edge - 1), edge)
      }
      f.caretAt(block, lastLine.start + 5)
      assert(f.caretPage == page)
      f.key(KeyCode.DOWN)
      assert(
        f.caretPage == page + 1,
        "Down from the last line before the edge goes to the next page"
      )
      val down = f.caret.get
      assert(down._1 == block && down._2 >= f.fx(view.fragments(1).range._1))
      f.key(KeyCode.UP)
      assert(f.caretPage == page)
      assert(f.caret.contains((block, lastLine.start + 5)), "Up comes back to the same place")
      f.key(KeyCode.DOWN, shift = true)
      f.key(KeyCode.DOWN, shift = true)
      val ((anchorBlock, anchor), (focusBlock, focus)) = f.selection.get
      assert(anchorBlock == block && anchor == lastLine.start + 5)
      assert(focusBlock == block && focus > f.fx(view.fragments(1).range._1))
      assert(f.caretPage == page + 1)
    }
  }

  test("Left and Right step over the edge one character at a time") {
    using(new FxPageFixture(6)) { f =>
      val (block, page) = f.split
      val (start1, _)   = f.range(block, 1)
      f.caretAt(block, start1 - 1)
      f.key(KeyCode.RIGHT)
      assert(f.caret.contains((block, start1)))
      f.key(KeyCode.RIGHT)
      assert(f.caret.contains((block, start1 + 1)))
      assert(f.caretPage == page + 1)
      f.key(KeyCode.LEFT)
      f.key(KeyCode.LEFT)
      assert(f.caret.contains((block, start1 - 1)))
      assert(f.caretPage == page)
    }
  }

  test("a click, Shift+click and a drag select across pages") {
    using(new FxPageFixture(6)) { f =>
      val (block, page) = f.split
      val (_, end0)     = f.range(block, 0)
      val (start1, _)   = f.range(block, 1)
      f.showEdge(page)
      f.click(f.scenePoint(block, end0 - 20))
      assert(f.caret.contains((block, end0 - 20)))
      f.click(f.scenePoint(block, start1 + 20), shift = true)
      assert(f.selection.contains(((block, end0 - 20), (block, start1 + 20))))
      // From outside the selection: a press inside it would start a drag and drop.
      f.drag(f.scenePoint(block, start1 + 25), f.scenePoint(block, end0 - 15))
      assert(f.selection.contains(((block, start1 + 25), (block, end0 - 15))))
    }
  }

  test("a click in the gap between pages and in a page's margin finds the nearest text") {
    using(new FxPageFixture(6)) { f =>
      val (block, page) = f.split
      f.showPage(page)
      f.fx {
        val positions = f.editor.view.positions
        val gap       = f.column.pageTop(page + 1) - f.column.options.gap / 2
        val x         = f.editor.view.content.getWidth / 2
        val hit       = positions.hit(x, gap)
        assert(hit.isDefined)
        val footer = positions.hit(
          x,
          f.column.pageTop(page) + f.fx(f.column.layout.pages(page).geometry.height) - 20
        )
        assert(footer.exists(_._1.block == block), s"$footer")
      }
    }
  }

  test("copy across the edge copies the text without a break at the edge") {
    using(new FxPageFixture(6)) { f =>
      val (block, _)  = f.split
      val (_, end0)   = f.range(block, 0)
      val (start1, _) = f.range(block, 1)
      f.select((block, end0 - 12), (block, start1 + 12))
      f.key(KeyCode.C, shortcut = true)
      val plain = f.clipboard.data.flatMap(_.get("text/plain")).getOrElse("")
      assert(plain == f.text(block).substring(end0 - 12, start1 + 12))
      assert(!plain.contains("\n"))
    }
  }

object FxPageGeometrySpec:

  /** How far a line may stand from where the composer put it: fragments sit on whole pixels
    * (F-WL3-7), and a page's margins need not be whole pixels (2.5 cm is 94.49 px).
    */
  val Snap = 1.0

  /** The top of a page's body in the content. */
  def bodyTop(f: FxPageFixture, page: Int): Double =
    f.column.pageTop(page) + f.column.layout.pages(page).geometry.top

  /** The bottom of a page's body in the content. */
  def bodyBottom(f: FxPageFixture, page: Int): Double =
    bodyTop(f, page) + f.column.layout.pages(page).geometry.bodyHeight

  /** The rectangles of a range path as (left, top, right, bottom). */
  def rectangles(elements: Vector[PathElement]): Vector[(Double, Double, Double, Double)] =
    val out           = Vector.newBuilder[(Double, Double, Double, Double)]
    var points        = Vector.empty[(Double, Double)]
    def close(): Unit =
      if points.nonEmpty then
        out += ((
          points.map(_._1).min,
          points.map(_._2).min,
          points.map(_._1).max,
          points.map(_._2).max
        ))
      points = Vector.empty
    elements.foreach {
      case move: MoveTo =>
        close()
        points = Vector((move.getX, move.getY))
      case line: LineTo => points :+= ((line.getX, line.getY))
      case _            => ()
    }
    close()
    out.result()
