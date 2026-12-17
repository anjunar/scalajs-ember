package ember.editor.layout

import ember.editor.core.*
import ember.editor.format.{HeightRule, RepeatHeaderRow, RowHeight, RowKeepTogether}

import scala.collection.mutable

/** Table rows that break across pages (docs/WORD-LEVEL-PLAN.md, 5.7.10; WL9).
  *
  * A row breaks where Word's "Allow row to break across pages" lets it, which is its default: not a
  * row that keeps together (`w:cantSplit`), a header row that repeats, nor one of an exact height.
  * Such a row gives the composer the lines of its cells as bands: lines of different cells that
  * overlap in height stand in one band, so that a page ends between two bands and never inside a
  * line of any cell. A row that does not break stays one break point, as before WL9 (D-WL225).
  */
object RowBands:

  /** Whether a row may break across pages. */
  def splits(row: EditorNode): Boolean = row match
    case formatted: FormattedNode =>
      val format = formatted.format
      !format.get(RowKeepTogether).exists(_.on) && !format.get(RepeatHeaderRow).exists(_.on) &&
      !format.get(RowHeight).exists(_.rule == HeightRule.Exactly)
    case _ => true

  /** The lines of a row's cells as bands, top to bottom: each band from the top of its first line
    * to the bottom of its lowest, with the marks of its lines in the order of their tops; the first
    * from the row's `top` and the last to its `bottom`, where the row reaches beyond its lines, so
    * that a page shows the row's edges with its first and last lines. A band ends with a break the
    * text asks for if one of its lines does. No band is a header.
    */
  def of[A](
      lines: Seq[(BreakPoint, A)],
      top: Double = Double.PositiveInfinity,
      bottom: Double = Double.NegativeInfinity
  ): Vector[(BreakPoint, Vector[A])] =
    val bands = mutable.ArrayBuffer.empty[(BreakPoint, Vector[A])]
    lines.sortBy(_._1.top).foreach { (line, mark) =>
      bands.lastOption match
        case Some((band, marks)) if line.top < band.bottom - Px.Slack =>
          bands(bands.length - 1) = (
            band.copy(
              bottom = math.max(band.bottom, line.bottom),
              forced = band.forced.orElse(line.forced)
            ),
            marks :+ mark
          )
        case _ => bands += ((line.copy(header = false), Vector(mark)))
    }
    if bands.nonEmpty then
      val (first, firstMarks) = bands.head
      bands(0) = (first.copy(top = math.min(first.top, top)), firstMarks)
      val (last, lastMarks) = bands.last
      bands(bands.length - 1) = (last.copy(bottom = math.max(last.bottom, bottom)), lastMarks)
    bands.toVector
