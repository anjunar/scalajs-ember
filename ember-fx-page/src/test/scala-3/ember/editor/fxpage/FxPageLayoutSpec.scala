package ember.editor.fxpage

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.fx.*
import ember.editor.section.*
import javafx.geometry.Rectangle2D
import javafx.scene.{Node, SnapshotParameters}
import javafx.scene.image.{PixelReader, WritableImage}
import javafx.scene.input.KeyCode
import javafx.scene.paint.Color
import org.scalatest.funsuite.AnyFunSuite

/** Pages on JavaFX (docs/WORD-LEVEL-PLAN.md, 5.7.5): pages of the section's size; a paragraph
  * across a page edge as two flows with the same content, each clipped and shifted to its lines;
  * the pages equal a fresh layout after edits; the cull shows only pages near the viewport;
  * sections with their own page size and start.
  */
final class FxPageLayoutSpec extends AnyFunSuite:

  import FxPageFixture.*
  import FxPageLayoutSpec.*

  test("the document is laid out in A4 pages, each body showing what the composer placed there") {
    using(new FxPageFixture(6)) { f =>
      val (count, sizes, filled) = f.fx {
        val column = f.column
        (
          column.pageCount,
          (0 until column.pageCount).map(i => (column.page(i).getWidth, column.page(i).getHeight)),
          (0 until column.pageCount).map(column.page(_).shown.nonEmpty)
        )
      }
      assert(count >= 5, s"$count pages")
      assert(sizes.forall((w, h) => math.abs(w - 793.7) < 0.1 && math.abs(h - 1122.5) < 0.1), sizes)
      assert(filled.forall(identity), "every page's body shows something")
      assert(f.sound().isEmpty, f.sound())
    }
  }

  test(
    "a paragraph across a page edge is two flows with the same content, clipped and shifted to their lines"
  ) {
    using(new FxPageFixture(6)) { f =>
      val (block, page) = f.split
      f.fx {
        val view      = f.block(block)
        val fragments = view.fragments
        val column    = f.column
        val composed  = column.layout.pages(page).fragments.last
        val next      = column.layout.pages(page + 1).fragments.head
        val geometry  = column.layout.pages(page).geometry
        assert(fragments.length == 2)
        assert(
          composed.block == block && composed.part == 0 && next.block == block && next.part == 1
        )
        val (first, second) = (fragments(0), fragments(1))
        assert(first.flow eq view.flow)
        assert(second.flow ne view.flow)
        assert(FxPageCheck.shown(second.flow) == FxPageCheck.shown(first.flow))
        val lines = first.allLines
        assert(
          second.allLines.map(l => (l.start, l.end, l.top, l.bottom)) ==
            lines.map(l => (l.start, l.end, l.top, l.bottom))
        )
        val edge = composed.to.get
        assert(first.toLine.contains(edge) && second.fromLine == edge)
        assert(second.range._1 == lines(edge).start && second.range._2 == view.length)

        // Part 1 is shifted so that its first line is at the top of the next page's body.
        val at = f.editor.view.positions.origin(second)
        assert(
          math.abs(at.getY + lines(edge).top - (column.pageTop(page + 1) + geometry.top)) < 1.0
        )
        // Part 0's last line ends in its page's body.
        val at0 = f.editor.view.positions.origin(first)
        assert(
          at0.getY + lines(edge - 1).bottom <= column.pageTop(
            page
          ) + geometry.top + geometry.bodyHeight + 1.0
        )
        assert(column.page(page).shown.last eq column.boxOf(block, 0).get)
        assert(column.page(page + 1).shown.head eq column.boxOf(block, 1).get)
      }
    }
  }

  test(
    "the page edge in pixels: the line after the edge is not drawn on the first page, but at the top of the next"
  ) {
    using(new FxPageFixture(6)) { f =>
      val (block, page) = f.split
      f.fx {
        val column   = f.column
        val view     = f.block(block)
        val geometry = column.layout.pages(page).geometry
        val lines    = view.fragments.head.allLines
        val edge     = view.fragments(1).fromLine
        val box0     = column.boxOf(block, 0).get
        val sheet    = snapshot(column.page(page))
        val bounds   = column.page(page).getBoundsInLocal
        // Below part 0's box down to the page's bottom margin: nothing.
        val below    = (box0.top + box0.boxHeight + 1 - bounds.getMinY).ceil.toInt
        val inkBelow = ink(
          sheet,
          (geometry.start - bounds.getMinX).toInt,
          below,
          geometry.bodyWidth.toInt,
          (geometry.height - geometry.bottom / 2 - bounds.getMinY).toInt - below
        )
        assert(inkBelow == 0, s"$inkBelow dark pixels below the clip")

        // The next page's first line shows the pixels of the line after the edge.
        val nextSheet  = snapshot(column.page(page + 1))
        val nextBounds = column.page(page + 1).getBoundsInLocal
        val box1       = column.boxOf(block, 1).get
        val height     = (lines(edge).bottom - lines(edge).top).floor.toInt
        val width      = (box1.boxWidth - 2).toInt
        val original   =
          snapshotOf(view.flow, new Rectangle2D(0, lines(edge).top.round.toDouble, width, height))
        // Within a pixel up or down: the fragment sits on whole pixels (F-WL3-7), the line need not.
        val (differing, shown) = (-1 to 1)
          .map { dy =>
            val at = region(
              nextSheet,
              (box1.left - nextBounds.getMinX).round.toInt,
              (box1.top - nextBounds.getMinY).round.toInt + dy,
              width,
              height
            )
            (differ(at, original), at)
          }
          .minBy(_._1)
        assert(
          differing < shown.length / 50,
          s"$differing of ${shown.length} pixels differ from the line in the first flow"
        )
        assert(shown.count(dark) > 100)
      }
    }
  }

  test(
    "the pages equal a fresh layout after typing, Enter and Backspace at both sides of an edge"
  ) {
    using(new FxPageFixture(6)) { f =>
      val (block, _) = f.split
      val (_, end0)  = f.range(block, 0)
      f.caretAt(block, end0 - 10)
      f.typeText(" Ein längerer Einschub, der Zeilen über die Kante schiebt, und noch einer mehr")
      assert(f.sound().isEmpty, f.sound())
      val (start1, _) = f.range(block, 1)
      f.caretAt(block, start1 + 3)
      f.key(KeyCode.ENTER)
      assert(f.sound().isEmpty, f.sound())
      f.key(KeyCode.BACK_SPACE)
      assert(f.sound().isEmpty, f.sound())
      (1 to 40).foreach(_ => f.key(KeyCode.BACK_SPACE))
      assert(f.sound().isEmpty, f.sound())
      f.key(KeyCode.Z, shortcut = true)
      assert(f.sound().isEmpty, f.sound())
    }
  }

  test("justified text and line spacing across an edge: both parts lay out alike") {
    using(new FxPageFixture(6)) { f =>
      val (block, _) = f.split
      f.caretAt(block, 5)
      f.dispatch(FormatCommands.SetBlockFormat, Alignment(Align.Justify))
      f.dispatch(FormatCommands.SetBlockFormat, LineSpacing(LineRule.Multiple(360)))
      val (again, _) = f.split
      f.fx {
        val view = f.block(again)
        assert(view.fragments.length == 2)
        if again == block then
          assert(
            view.fragments.forall(
              _.flow.getTextAlignment == javafx.scene.text.TextAlignment.JUSTIFY
            )
          )
        val a = view.fragments(0).allLines
        val b = view.fragments(1).allLines
        assert(a.map(l => (l.start, l.end, l.top)) == b.map(l => (l.start, l.end, l.top)))
      }
      assert(f.sound().isEmpty, f.sound())
    }
  }

  test("a shaded, bordered paragraph across an edge shows its frame on both pages") {
    using(new FxPageFixture(6)) { f =>
      val (block, _) = f.split
      f.caretAt(block, 5)
      f.dispatch(FormatCommands.SetBlockFormat, Shading(ember.editor.format.Color.rgb(0xffe696)))
      f.fx {
        val view = f.block(block)
        if view.fragments.length > 1 then
          val second = view.fragments(1)
          assert(second.node ne second.flow, "a decorated block's mirror has a frame")
          val frame = second.node.asInstanceOf[javafx.scene.layout.Region]
          assert(frame.getBackground != null, "the frame has the block's shading")
      }
      assert(f.sound().isEmpty, f.sound())
    }
  }

  test("the cull shows the pages near the viewport, and others when scrolled to") {
    using(new FxPageFixture(30, cull = true)) { f =>
      val count = f.fx(f.column.pageCount)
      assert(count >= 25, s"$count pages")
      val first = f.fx(f.column.visiblePages)
      assert(first <= 4, s"$first pages shown at the top")
      assert(f.fx(f.column.page(0).isVisible))
      f.showPage(20)
      f.fx {
        assert(f.column.page(20).isVisible)
        assert(!f.column.page(0).isVisible)
        assert(f.column.visiblePages <= 5, s"${f.column.visiblePages}")
      }
      assert(f.sound().isEmpty, f.sound())
    }
  }

  test("sections: one begins on the next odd page with a blank page between, one is landscape") {
    using(
      new FxPageFixture(6, breaks = Map(2 -> SectionStart.OddPage, 4 -> SectionStart.NextPage))
    ) { f =>
      val markers = f.fx(
        f.editor.session.document
          .childrenOf(f.editor.session.document.rootId)
          .filter(id => f.editor.session.document.node(id).exists(_.isInstanceOf[SectionNode]))
      )
      assert(markers.length == 2)
      // The third section in landscape.
      f.fx {
        val document = f.editor.session.document
        val second   = markers(1)
        val after    = document.childrenOf(document.rootId).dropWhile(_ != second)(1)
        val at       = FxPagePlaces.point(f.editor, after, 0)
        f.editor.session.update(_.select(RangeSelection(at, at)): Unit)
      }
      f.dispatch(
        SectionCommands.ChangePageSetup,
        PageSetupChange(FormatSet.of(PageSize.A4.turned), scope = SectionScope.Selected)
      )
      val layout   = f.fx(f.column.layout)
      val sections = layout.pages.map(_.section)
      assert(sections.distinct == Vector(0, 1, 2), sections)
      val firstOfSecond = layout.pages.indexWhere(p => p.section == 1 && !p.blank)
      assert(firstOfSecond % 2 == 0, "the second section begins on an odd page (an even index)")
      val lastOfFirst   = layout.pages.lastIndexWhere(p => p.section == 0 && !p.blank)
      assert(
        layout.pages.slice(lastOfFirst + 1, firstOfSecond).forall(_.blank),
        "only blank pages between the sections"
      )
      val landscape = layout.pages.filter(_.section == 2)
      assert(landscape.nonEmpty && landscape.forall(p => p.geometry.width > p.geometry.height))
      f.fx {
        val index = layout.pages.indexWhere(_.section == 2)
        assert(math.abs(f.column.page(index).getWidth - 1122.5) < 0.1)
      }
      assert(f.sound().isEmpty, f.sound())
    }
  }

object FxPageLayoutSpec:

  def snapshot(node: Node): WritableImage =
    val parameters = new SnapshotParameters()
    parameters.setFill(Color.WHITE)
    node.snapshot(parameters, null)

  def snapshotOf(node: Node, viewport: Rectangle2D): Array[Int] =
    val parameters = new SnapshotParameters()
    parameters.setFill(Color.WHITE)
    parameters.setViewport(viewport)
    val image = node.snapshot(parameters, null)
    region(image, 0, 0, viewport.getWidth.toInt, viewport.getHeight.toInt)

  def region(image: WritableImage, x: Int, y: Int, width: Int, height: Int): Array[Int] =
    val reader: PixelReader = image.getPixelReader
    val out                 = new Array[Int](width * height)
    for row <- 0 until height; column <- 0 until width do
      out(row * width + column) = reader.getArgb(x + column, y + row)
    out

  def dark(argb: Int): Boolean =
    val r = (argb >> 16) & 0xff
    val g = (argb >> 8) & 0xff
    val b = argb & 0xff
    r + g + b < 3 * 160

  /** Dark pixels in a rectangle of an image. */
  def ink(image: WritableImage, x: Int, y: Int, width: Int, height: Int): Int =
    if height <= 0 then 0 else region(image, x, y, width, height).count(dark)

  def differ(a: Array[Int], b: Array[Int]): Int =
    a.indices.count { i =>
      val (p, q) = (a(i), b(i))
      math.abs(((p >> 16) & 0xff) - ((q >> 16) & 0xff)) > 64 ||
      math.abs(((p >> 8) & 0xff) - ((q >> 8) & 0xff)) > 64 ||
      math.abs((p & 0xff) - (q & 0xff)) > 64
    }
