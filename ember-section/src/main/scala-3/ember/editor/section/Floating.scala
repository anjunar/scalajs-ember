package ember.editor.section

import ember.editor.core.*
import ember.editor.format.FormatPropertyType

// Floating pictures (docs/WORD-LEVEL-PLAN.md, 5.7.10; WL9): a picture of the text that stands at a
// place of the page rather than in its line. It stays an atom of its paragraph, where Word anchors
// it; what it says of its place is a property of the picture's format, which only the page views
// read.

/** What a floating picture's place is measured from, across or down the page (`relativeFrom` of
  * `wp:positionH` and `wp:positionV`).
  */
enum FloatFrom:

  /** The page's edge. */
  case Page

  /** The edge of the page's body: its margin. */
  case Margin

  /** The column the anchor stands in: across only. */
  case Column

  /** The anchor's paragraph: down only, from its top. */
  case Paragraph

  /** The anchor's character: across only; Ember measures from the column. */
  case Character

  /** The anchor's line: down only; Ember measures from the paragraph's top. */
  case Line

/** Where a floating picture stands in its frame of reference: at the start, the middle or the end
  * (`wp:align`: left, center, right across; top, center, bottom down).
  */
enum FloatAlign:
  case Start, Center, End

/** One axis of a floating picture's place: from what, and how far from its start, or aligned in it.
  * An alignment wins over the offset, as in Word.
  */
final case class FloatAxis(
    from: FloatFrom,
    offset: Length = Length.zero,
    align: Option[FloatAlign] = None
)

/** How the text goes around a floating picture.
  *
  * Ember keeps the text above and below a picture that the text wraps, and never beside it: line
  * breaking stays with the platform (5.7.3), and JavaFX's text has no shapes to flow around. A
  * square, tight or through wrap is shown as top and bottom (D-WL222).
  */
enum FloatWrap:

  /** Text above and below the picture, none beside it (`wp:wrapTopAndBottom`). */
  case TopAndBottom

  /** Text around the picture's box (`wp:wrapSquare`). */
  case Square

  /** Text around the picture's outline (`wp:wrapTight`). */
  case Tight

  /** Text around and through the picture's outline (`wp:wrapThrough`). */
  case Through

  /** No wrap, the picture over the text (`wp:wrapNone`). */
  case InFront

  /** No wrap, the picture under the text (`wp:wrapNone` with `behindDoc`). */
  case Behind

  /** Whether the text keeps away from the picture. */
  def wraps: Boolean = this != InFront && this != Behind

/** The distances a wrapped text keeps from a floating picture (`distT`, `distB`, `distL` and
  * `distR` of `wp:anchor`).
  */
final case class FloatDistances(
    top: Length = Length.zero,
    bottom: Length = Length.zero,
    start: Length = Length.zero,
    end: Length = Length.zero
)

/** A picture that floats (`wp:anchor`): where it stands, measured across and down, and how the text
  * goes around it. A picture without it stands in its line.
  */
final case class Floating(
    horizontal: FloatAxis = FloatAxis(FloatFrom.Column),
    vertical: FloatAxis = FloatAxis(FloatFrom.Paragraph),
    wrap: FloatWrap = FloatWrap.TopAndBottom,
    distances: FloatDistances = FloatDistances()
) extends FormatProperty:
  if horizontal.from == FloatFrom.Paragraph || horizontal.from == FloatFrom.Line then
    throw EditorContractViolation(s"A picture is not placed across from its ${horizontal.from}.")
  if vertical.from == FloatFrom.Column || vertical.from == FloatFrom.Character then
    throw EditorContractViolation(s"A picture is not placed down from its ${vertical.from}.")
  Vector(distances.top, distances.bottom, distances.start, distances.end).foreach(length =>
    if length.toEmu < 0 then
      throw EditorContractViolation(s"A wrap keeps no negative distance: ${length.toEmu}")
  )

  def propertyId: PropertyId = Floating.propertyId

object Floating extends FormatPropertyType[Floating]("ember.section.floating/1")
