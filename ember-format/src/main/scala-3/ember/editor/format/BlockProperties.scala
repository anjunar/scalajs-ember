package ember.editor.format

import ember.editor.core.*

// The paragraph vocabulary of the Word profile (docs/WORD-LEVEL-PLAN.md, 5.3.2): one property per
// kind, each a FormatProperty whose companion is its descriptor and its key. A property that is
// absent is inherited; one that is present overrides what an earlier level gave, also when its
// value is what a default would be. An on/off property therefore holds a Boolean: `false` says
// "off" against a style that says "on".

private def nonNegative(length: Length, what: String): Unit =
  if length.isNegative then throw EditorContractViolation(s"$what is not negative: $length")

// -------------------------------------------------------------------------------------------
// Alignment and direction
// -------------------------------------------------------------------------------------------

/** How the lines of a paragraph sit between its indents. `Start` and `End` follow the paragraph's
  * direction. `Distribute` spreads the last line too.
  */
enum Align:
  case Start, Center, End, Justify, Distribute

/** The alignment of a paragraph: `w:jc`. */
final case class Alignment(align: Align) extends FormatProperty:
  def propertyId: PropertyId = Alignment.propertyId

object Alignment extends FormatPropertyType[Alignment]("ember.format.alignment/1")

/** The direction in which a paragraph's lines run. */
enum Direction:
  case LeftToRight, RightToLeft

/** The direction of a paragraph: `w:bidi`. Ember carries it from the start and lays out left to
  * right first (D-WL19).
  */
final case class TextDirection(direction: Direction) extends FormatProperty:
  def propertyId: PropertyId = TextDirection.propertyId

object TextDirection extends FormatPropertyType[TextDirection]("ember.format.text-direction/1")

// -------------------------------------------------------------------------------------------
// Indents
// -------------------------------------------------------------------------------------------

/** The indent at the start of the lines; negative reaches into the margin. */
final case class IndentStart(length: Length) extends FormatProperty:
  def propertyId: PropertyId = IndentStart.propertyId

object IndentStart extends FormatPropertyType[IndentStart]("ember.format.indent-start/1")

/** The indent at the end of the lines. */
final case class IndentEnd(length: Length) extends FormatProperty:
  def propertyId: PropertyId = IndentEnd.propertyId

object IndentEnd extends FormatPropertyType[IndentEnd]("ember.format.indent-end/1")

/** The indent of the first line against the others. Negative for a hanging indent: one value for
  * what WordprocessingML writes as two attributes, `firstLine` and `hanging` (F-WL5-12).
  */
final case class FirstLineIndent(length: Length) extends FormatProperty:
  def propertyId: PropertyId = FirstLineIndent.propertyId

object FirstLineIndent
    extends FormatPropertyType[FirstLineIndent]("ember.format.first-line-indent/1")

// -------------------------------------------------------------------------------------------
// Spacing
// -------------------------------------------------------------------------------------------

/** The space above a paragraph. */
final case class SpaceBefore(length: Length) extends FormatProperty:
  nonNegative(length, "Space before a paragraph")

  def propertyId: PropertyId = SpaceBefore.propertyId

object SpaceBefore extends FormatPropertyType[SpaceBefore]("ember.format.space-before/1")

/** The space below a paragraph. */
final case class SpaceAfter(length: Length) extends FormatProperty:
  nonNegative(length, "Space after a paragraph")

  def propertyId: PropertyId = SpaceAfter.propertyId

object SpaceAfter extends FormatPropertyType[SpaceAfter]("ember.format.space-after/1")

/** How far apart the lines of a paragraph are: `w:spacing` with `line` and `lineRule`. */
enum LineRule:

  /** A multiple of the line's own height, in 240ths of a line as WordprocessingML counts: 240 is
    * single, 276 is 1.15, 360 one and a half, 480 double. More than zero.
    */
  case Multiple(per240: Int)

  /** At least this height; a larger font makes the line taller. */
  case AtLeast(height: Length)

  /** Exactly this height, whatever the fonts on the line. */
  case Exactly(height: Length)

/** The line spacing of a paragraph. */
final case class LineSpacing(rule: LineRule) extends FormatProperty:
  rule match
    case LineRule.Multiple(per240) if per240 <= 0 =>
      throw EditorContractViolation(s"A multiple of the line height is more than zero: $per240")
    case LineRule.AtLeast(height) if height.toEmu <= 0 =>
      throw EditorContractViolation(s"A line height is more than zero: $height")
    case LineRule.Exactly(height) if height.toEmu <= 0 =>
      throw EditorContractViolation(s"A line height is more than zero: $height")
    case _ => ()

  def propertyId: PropertyId = LineSpacing.propertyId

object LineSpacing extends FormatPropertyType[LineSpacing]("ember.format.line-spacing/1"):

  /** Single spacing. */
  val single: LineSpacing = LineSpacing(LineRule.Multiple(240))

  /** A multiple in hundredths of a line, as a dialog asks for it: 115 is 1.15. */
  def hundredths(value: Int): LineSpacing = LineSpacing(LineRule.Multiple(value * 240 / 100))

/** Whether the space between two paragraphs of the same style is left out: `w:contextualSpacing`.
  */
final case class ContextualSpacing(on: Boolean) extends FormatProperty:
  def propertyId: PropertyId = ContextualSpacing.propertyId

object ContextualSpacing
    extends FormatPropertyType[ContextualSpacing]("ember.format.contextual-spacing/1")

// -------------------------------------------------------------------------------------------
// Pagination
// -------------------------------------------------------------------------------------------

/** Whether a paragraph stays on one page with the next: `w:keepNext`. */
final case class KeepWithNext(on: Boolean) extends FormatProperty:
  def propertyId: PropertyId = KeepWithNext.propertyId

object KeepWithNext extends FormatPropertyType[KeepWithNext]("ember.format.keep-with-next/1")

/** Whether the lines of a paragraph stay on one page: `w:keepLines`. */
final case class KeepLines(on: Boolean) extends FormatProperty:
  def propertyId: PropertyId = KeepLines.propertyId

object KeepLines extends FormatPropertyType[KeepLines]("ember.format.keep-lines/1")

/** Whether a paragraph begins a new page: `w:pageBreakBefore`. */
final case class PageBreakBefore(on: Boolean) extends FormatProperty:
  def propertyId: PropertyId = PageBreakBefore.propertyId

object PageBreakBefore
    extends FormatPropertyType[PageBreakBefore]("ember.format.page-break-before/1")

/** Whether a page may end after a paragraph's first line or begin with its last: `w:widowControl`.
  */
final case class WidowControl(on: Boolean) extends FormatProperty:
  def propertyId: PropertyId = WidowControl.propertyId

object WidowControl extends FormatPropertyType[WidowControl]("ember.format.widow-control/1")

/** Whether a paragraph is left out of automatic hyphenation: `w:suppressAutoHyphens`. */
final case class SuppressHyphenation(on: Boolean) extends FormatProperty:
  def propertyId: PropertyId = SuppressHyphenation.propertyId

object SuppressHyphenation
    extends FormatPropertyType[SuppressHyphenation]("ember.format.suppress-hyphenation/1")

// -------------------------------------------------------------------------------------------
// Tab stops
// -------------------------------------------------------------------------------------------

/** Where text after a tab lines up at a stop. `Number` is the list tab of a numbering level, `num`
  * in WordprocessingML.
  */
enum TabAlign:
  case Start, Center, End, Decimal, Bar, Number

/** What fills the space before a stop. */
enum TabLeader:
  case Blank, Dots, Hyphens, Underscore, Heavy, MiddleDot

/** One tab stop, at a position measured from the start margin (not from the indent). */
final case class TabStop(
    position: Length,
    align: TabAlign = TabAlign.Start,
    leader: TabLeader = TabLeader.Blank
)

/** The tab stops that one level of the hierarchy sets, and the positions it clears.
  *
  * Tab stops are the property that does not override: the stops of every level add up (ECMA-376
  * part 1, 17.3.1, `tabs`), and a level takes a stop of an earlier level away by clearing its
  * position. Two things the standard does not say are decided as spike S-WL5 decided them (appendix
  * H): a position is cleared when it is equal, and a stop at a position that an earlier level also
  * set replaces that one.
  */
final case class TabStops(stops: Vector[TabStop], cleared: Vector[Length] = Vector.empty)
    extends FormatProperty:

  def propertyId: PropertyId = TabStops.propertyId

  override def over(earlier: FormatProperty): FormatProperty = earlier match
    case TabStops(before, clearedBefore) =>
      val own  = stops.map(_.position).toSet
      val gone = cleared.toSet
      val kept = before.filterNot(stop => gone(stop.position) || own(stop.position))
      TabStops(
        (kept ++ stops).sortBy(_.position),
        (clearedBefore ++ cleared).distinct.filterNot(own).sorted
      )
    case _ => this

object TabStops extends FormatPropertyType[TabStops]("ember.format.tab-stops/1"):

  /** These stops and nothing cleared. */
  def of(stops: TabStop*): TabStops = TabStops(stops.toVector.sortBy(_.position))

// -------------------------------------------------------------------------------------------
// Borders and shading
// -------------------------------------------------------------------------------------------

/** The line styles of a border, as WordprocessingML names them (ST_Border), without the art
  * borders. `Nil` is "no border" against a style that has one.
  */
enum BorderStyle:
  case Nil, Single, Thick, Double, Dotted, Dashed, DotDash, DotDotDash, Triple, ThinThickSmallGap,
    ThickThinSmallGap, ThinThickThinSmallGap, ThinThickMediumGap, ThickThinMediumGap,
    ThinThickThinMediumGap, ThinThickLargeGap, ThickThinLargeGap, ThinThickThinLargeGap, Wave,
    DoubleWave, DashSmallGap, DashDotStroked, ThreeDEmboss, ThreeDEngrave, Outset, Inset

/** One side of a border: its line, its width, its colour and its distance from the text. */
final case class Border(
    style: BorderStyle,
    width: Length = Length.emu(Length.PerPoint / 2),
    color: Color = Color.Auto,
    space: Length = Length.zero
):
  nonNegative(width, "The width of a border")
  nonNegative(space, "The space of a border")

object Border:

  /** No border, against one that a style draws. */
  val none: Border = Border(BorderStyle.Nil, Length.zero)

/** The border above a paragraph, or above a group of paragraphs with the same borders. */
final case class BorderTop(border: Border) extends FormatProperty:
  def propertyId: PropertyId = BorderTop.propertyId

object BorderTop extends FormatPropertyType[BorderTop]("ember.format.border-top/1")

/** The border below a paragraph or a group. */
final case class BorderBottom(border: Border) extends FormatProperty:
  def propertyId: PropertyId = BorderBottom.propertyId

object BorderBottom extends FormatPropertyType[BorderBottom]("ember.format.border-bottom/1")

/** The border at the start of the lines. */
final case class BorderStart(border: Border) extends FormatProperty:
  def propertyId: PropertyId = BorderStart.propertyId

object BorderStart extends FormatPropertyType[BorderStart]("ember.format.border-start/1")

/** The border at the end of the lines. */
final case class BorderEnd(border: Border) extends FormatProperty:
  def propertyId: PropertyId = BorderEnd.propertyId

object BorderEnd extends FormatPropertyType[BorderEnd]("ember.format.border-end/1")

/** The border between two paragraphs of a group with the same borders. */
final case class BorderBetween(border: Border) extends FormatProperty:
  def propertyId: PropertyId = BorderBetween.propertyId

object BorderBetween extends FormatPropertyType[BorderBetween]("ember.format.border-between/1")

/** The background of a paragraph. `Auto` is none. */
final case class Shading(fill: Color) extends FormatProperty:
  def propertyId: PropertyId = Shading.propertyId

object Shading extends FormatPropertyType[Shading]("ember.format.shading/1")

// -------------------------------------------------------------------------------------------
// Structure
// -------------------------------------------------------------------------------------------

/** The paragraph style a block names (docs/WORD-LEVEL-PLAN.md, 5.3.4). Structure, not formatting:
  * the resolver follows it and leaves it out of what it returns.
  */
final case class ParagraphStyle(style: StyleId) extends FormatProperty with HeadReference:
  def propertyId: PropertyId = ParagraphStyle.propertyId

  def headNodes: Set[NodeId] = Set(StyleNode.nodeIdOf(style))

object ParagraphStyle extends FormatPropertyType[ParagraphStyle]("ember.format.paragraph-style/1")

/** The outline level of a paragraph that is no heading, 1 to 9: Word's levels 7 to 9 and every
  * paragraph that the navigation and the table of contents should list (D-WL8). Body text is the
  * absence of the property, or [[OutlineLevel.BodyText]] where it stands against a style's level.
  */
final case class OutlineLevel(level: Int) extends FormatProperty:
  if level < 1 || level > 9 then
    throw EditorContractViolation(s"An outline level is 1 to 9: $level")

  def propertyId: PropertyId = OutlineLevel.propertyId

object OutlineLevel extends FormatPropertyType[OutlineLevel]("ember.format.outline-level/1"):

  /** Body text, against a style that gives a level (D-WL187): Word's outline level "body text",
    * which its "TOC Heading" says against the "Heading 1" it is based on. It has the outline
    * level's property id, so that it replaces the level the style brings, and
    * `format.get(OutlineLevel)` is empty for it.
    */
  case object BodyText extends FormatProperty:
    def propertyId: PropertyId = OutlineLevel.propertyId

/** Whether a paragraph is numbered, as a block or a paragraph style says it
  * (docs/WORD-LEVEL-PLAN.md, 5.4). Both forms have one property id, so that "not numbered" on a
  * paragraph replaces the numbering its style brings: what WordprocessingML writes as `numId` 0.
  */
sealed trait Numbering extends FormatProperty:
  def propertyId: PropertyId = Numbering.propertyId

object Numbering extends FormatPropertyType[Numbering]("ember.format.numbering/1"):

  /** Numbered by this definition at this level, 0 to 8. The level is held here wherever the
    * property stands, in a style too (F-WL5-14).
    */
  final case class Numbered(definition: NumberingId, level: Int)
      extends Numbering
      with HeadReference:
    if level < 0 || level > 8 then
      throw EditorContractViolation(s"A numbering level is 0 to 8: $level")

    /** The definition, which a copy carries along. */
    def headNodes: Set[NodeId] = Set(NumberingDefinitionNode.nodeIdOf(definition))

  /** Not numbered, against a style that numbers. */
  case object Unnumbered extends Numbering

/** Where a numbered paragraph starts its level's counter again, and at which value
  * (docs/WORD-LEVEL-PLAN.md, 5.4): Word's "restart at 1", which it writes as a new instance with a
  * level override. A paragraph in a list does not carry it; its list has a start of its own.
  */
final case class NumberingRestart(start: Int) extends FormatProperty:
  if start < 0 then throw EditorContractViolation(s"A counter restarts at 0 or later: $start")

  def propertyId: PropertyId = NumberingRestart.propertyId

object NumberingRestart
    extends FormatPropertyType[NumberingRestart]("ember.format.numbering-restart/1")

// -------------------------------------------------------------------------------------------
// Table cells
// -------------------------------------------------------------------------------------------

/** The background of a table cell. `Auto` is none. */
final case class CellShading(fill: Color) extends FormatProperty:
  def propertyId: PropertyId = CellShading.propertyId

object CellShading extends FormatPropertyType[CellShading]("ember.format.cell-shading/1")

/** Where the content of a cell sits between its top and its bottom. */
enum VerticalAlign:
  case Top, Center, Bottom

/** The vertical alignment of a table cell: `w:vAlign`. */
final case class CellVerticalAlignment(align: VerticalAlign) extends FormatProperty:
  def propertyId: PropertyId = CellVerticalAlignment.propertyId

object CellVerticalAlignment
    extends FormatPropertyType[CellVerticalAlignment]("ember.format.cell-vertical-alignment/1")

/** The block vocabulary of the Word profile as descriptors. */
object BlockProperties:

  /** The paragraph properties, in the order of 5.3.2. */
  val paragraph: Vector[PropertyType[?]] = Vector(
    Alignment,
    TextDirection,
    IndentStart,
    IndentEnd,
    FirstLineIndent,
    SpaceBefore,
    SpaceAfter,
    LineSpacing,
    ContextualSpacing,
    KeepWithNext,
    KeepLines,
    PageBreakBefore,
    WidowControl,
    TabStops,
    BorderTop,
    BorderBottom,
    BorderStart,
    BorderEnd,
    BorderBetween,
    Shading,
    ParagraphStyle,
    OutlineLevel,
    Numbering,
    NumberingRestart,
    SuppressHyphenation
  )

  /** The cell properties. */
  val cell: Vector[PropertyType[?]] =
    Vector(CellShading, CellVerticalAlignment, CellBorders, CellMargins)

  /** The table properties (5.5). */
  val table: Vector[PropertyType[?]] = Vector(
    TableStyle,
    TableStyleOptions,
    TableWidth,
    TableAlignment,
    TableIndent,
    TableBorders,
    TableCellMargins,
    TableLayout,
    ColumnWidths
  )

  /** The row properties (5.5). */
  val row: Vector[PropertyType[?]] = Vector(RowHeight, RowKeepTogether, RepeatHeaderRow)

  /** Every descriptor of this module. */
  val descriptors: Vector[PropertyType[?]] = paragraph ++ cell ++ table ++ row
