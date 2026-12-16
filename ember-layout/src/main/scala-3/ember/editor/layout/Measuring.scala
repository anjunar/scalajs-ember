package ember.editor.layout

import ember.editor.core.*

/** Lengths of the page view in CSS pixels (D-WL81): what both platforms measure, a `Double` so that
  * a long table does not overflow and a fraction of a pixel is kept. 96 pixels make an inch.
  */
object Px:

  /** A length of the model in pixels. */
  def of(length: Length): Double = length.toEmu.toDouble / Length.PerPixel

  /** Heights come from rectangles in fractions of a pixel: half a pixel is no reason to break. */
  val Slack: Double = 0.5

/** A break inside a block that the text asks for: `BreakKind.Page` or `BreakKind.Column` of the
  * rich text, after a line.
  */
enum ForcedBreak:
  case Page, Column

/** One line of a block, or one row of a table, measured from the top of the block's box (its space
  * before included, so the first line's top is at least that space).
  *
  * @param forced
  *   a break the text asks for after this line
  * @param header
  *   a table's header row that repeats at the top of each page the table continues on
  */
final case class BreakPoint(
    top: Double,
    bottom: Double,
    forced: Option[ForcedBreak] = None,
    header: Boolean = false
)

/** How much room a block takes in the flow, measured at a width.
  *
  * @param height
  *   the whole height, its space before and after included
  * @param spaceBefore
  *   the empty part at the top: left out at the top of a page that a natural break began, as Word
  *   does
  * @param spaceAfter
  *   the empty part at the bottom: it may hang over the bottom of a page
  */
final case class BlockExtent(height: Double, spaceBefore: Double = 0, spaceAfter: Double = 0)

/** What a platform answers about its views (docs/WORD-LEVEL-PLAN.md, 5.7.3): every block's extent,
  * and the lines or rows of a block only where the composer needs them, at a page or column edge or
  * where a block asks for a break. The browser answers from element rectangles and a measure box,
  * JavaFX from its `TextFlow`s laid out in the scene. Line breaking stays with the platform.
  *
  * A platform may answer an estimate for a block it has not measured yet and refine it later; the
  * composer composes again from the first page whose blocks changed.
  */
trait BlockMeasurer:

  def extent(block: NodeId, width: Double): BlockExtent

  def breakPoints(block: NodeId, width: Double): IndexedSeq[BreakPoint]
