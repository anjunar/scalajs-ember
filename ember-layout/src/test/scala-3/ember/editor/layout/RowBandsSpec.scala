package ember.editor.layout

import ember.editor.core.*
import ember.editor.format.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import LayoutTestKit.*

/** Table rows that break across pages (WL9): the lines of a row's cells as bands, and the composer
  * ending a page between two bands of a row. A page's body is ten lines of 20 px.
  */
final class RowBandsSpec extends AnyFlatSpec with Matchers:

  private def line(top: Double, bottom: Double) = BreakPoint(top, bottom)

  "A row's bands" should "keep the lines of its cells that overlap in one band" in {
    // Cell a: lines of 20 from 0; cell b: lines of 30 from 0, which end with a's third; cell c:
    // lines of 20 from 10, which straddle a's fourth and fifth.
    val a     = (0 until 6).map(i => (line(i * 20.0, i * 20.0 + 20), s"a$i"))
    val b     = (0 until 2).map(i => (line(i * 30.0, i * 30.0 + 30), s"b$i"))
    val c     = Vector((line(70, 90), "c0"))
    val bands = RowBands.of(a ++ b ++ c)

    bands.map((band, marks) => (band.top, band.bottom, marks)) shouldBe Vector(
      (0.0, 60.0, Vector("a0", "b0", "a1", "b1", "a2")),
      (60.0, 100.0, Vector("a3", "c0", "a4")),
      (100.0, 120.0, Vector("a5"))
    )
  }

  it should "reach to the row's edges with its first and last band" in {
    val bands = RowBands.of(Vector((line(5, 25), 0), (line(25, 45), 1)), top = 0, bottom = 50)

    bands.map(_._1) shouldBe Vector(line(0, 25), line(25, 50))
  }

  it should "take a forced break of any of its lines, and never be a header" in {
    val bands = RowBands.of(
      Vector(
        (BreakPoint(0, 20, header = true), 0),
        (BreakPoint(10, 30, Some(ForcedBreak.Page)), 1)
      )
    )

    bands.map(_._1) shouldBe Vector(
      BreakPoint(0, 30, Some(ForcedBreak.Page), header = false)
    )
  }

  "A row" should "break across pages unless it keeps together, repeats or has an exact height" in {
    def row(properties: FormatProperty*) =
      ember.editor.table.TableRowNode(NodeId("r"), Vector.empty, FormatSet.of(properties*))

    RowBands.splits(row()) shouldBe true
    RowBands.splits(row(RowHeight(Length.pixels(40)))) shouldBe true
    RowBands.splits(row(RowKeepTogether(true))) shouldBe false
    RowBands.splits(row(RepeatHeaderRow(true))) shouldBe false
    RowBands.splits(row(RowHeight(Length.pixels(40), HeightRule.Exactly))) shouldBe false
  }

  "The composer" should "end a page between two bands of a row, and go on with the row" in {
    // A paragraph of 6 lines, then a table of one header row and one row of bands of 20 px: the
    // row's first four bands fit on the first page, the rest go to the next, after the header.
    val bands    = Vector(line(0, 20)) ++ (0 until 7).map(i => line(20 + i * 20.0, 40 + i * 20.0))
    val points   = bands.head.copy(header = true) +: bands.tail
    val measurer = new BlockMeasurer:
      def extent(block: NodeId, width: Double): BlockExtent =
        if block == id("t") then BlockExtent(160) else BlockExtent(120)
      def breakPoints(block: NodeId, width: Double): IndexedSeq[BreakPoint] =
        if block == id("t") then points
        else (0 until 6).map(i => line(i * 20.0, i * 20.0 + 20))
    val layout =
      PageComposer.compose(LayoutInput(Vector(section(Vector(text("a"), rows("t"))))), measurer)

    outline(layout) shouldBe "1[a t0-4] 2[t4-]"
    layout.pages(1).regions.head.fragments.head.header shouldBe 20.0
  }
