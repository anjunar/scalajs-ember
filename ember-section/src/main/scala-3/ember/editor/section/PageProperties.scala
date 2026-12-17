package ember.editor.section

import ember.editor.core.*
import ember.editor.format.{FormatPropertyType, NumberFormat}

// The page vocabulary of a section (docs/WORD-LEVEL-PLAN.md, 5.2.3): what Word's `w:sectPr` says
// about the pages of a stretch of the body. A section node carries these in its `FormatSet`; a
// property it leaves out is the section's before it, and the first section's falls back to
// `PageSetup.default` (D-WL79).

private def atLeastZero(length: Length, what: String): Unit =
  if length.toEmu < 0 then
    throw EditorContractViolation(s"$what cannot be negative: ${length.toEmu} EMU")

/** The size of a page (`w:pgSz`). Landscape is a page wider than high, as in Word, whose `orient`
  * only follows the two lengths.
  */
final case class PageSize(width: Length, height: Length) extends FormatProperty:
  if width.toEmu <= 0 || height.toEmu <= 0 then
    throw EditorContractViolation(s"A page has a size: ${width.toEmu} x ${height.toEmu} EMU")

  def propertyId: PropertyId = PageSize.propertyId

  def landscape: Boolean = width.toEmu > height.toEmu

  /** The same page turned: width and height exchanged. */
  def turned: PageSize = PageSize(height, width)

object PageSize extends FormatPropertyType[PageSize]("ember.section.page-size/1"):

  /** ISO A4, 210 by 297 mm. */
  val A4: PageSize = PageSize(Length.millimetres(210), Length.millimetres(297))

  /** ISO A5, 148 by 210 mm. */
  val A5: PageSize = PageSize(Length.millimetres(148), Length.millimetres(210))

  /** ISO A3, 297 by 420 mm. */
  val A3: PageSize = PageSize(Length.millimetres(297), Length.millimetres(420))

  /** US Letter, 8.5 by 11 inches. */
  val Letter: PageSize =
    PageSize(Length.emu(Length.PerInch * 17 / 2), Length.emu(Length.PerInch * 11))

  /** US Legal, 8.5 by 14 inches. */
  val Legal: PageSize =
    PageSize(Length.emu(Length.PerInch * 17 / 2), Length.emu(Length.PerInch * 14))

/** The margins of a page (`w:pgMar`): the body stands within top, bottom, start and end; the header
  * stands `header` below the page's top edge and the footer `footer` above its bottom edge; the
  * gutter is added to the start margin, for binding.
  */
final case class PageMargins(
    top: Length,
    bottom: Length,
    start: Length,
    end: Length,
    header: Length,
    footer: Length,
    gutter: Length = Length.zero
) extends FormatProperty:
  atLeastZero(top, "The top margin")
  atLeastZero(bottom, "The bottom margin")
  atLeastZero(start, "The start margin")
  atLeastZero(end, "The end margin")
  atLeastZero(header, "The header distance")
  atLeastZero(footer, "The footer distance")
  atLeastZero(gutter, "The gutter")

  def propertyId: PropertyId = PageMargins.propertyId

object PageMargins extends FormatPropertyType[PageMargins]("ember.section.page-margins/1"):

  /** Word's "Normal" margins in its German template: 2.5 cm at the top, 2 cm at the bottom, 2.5 cm
    * at either side, header and footer 1.25 cm from the edge.
    */
  val Normal: PageMargins = PageMargins(
    top = Length.millimetres(25),
    bottom = Length.millimetres(20),
    start = Length.millimetres(25),
    end = Length.millimetres(25),
    header = Length.emu(Length.PerMillimetre * 25 / 2),
    footer = Length.emu(Length.PerMillimetre * 25 / 2)
  )

  /** Word's "Narrow": 1.27 cm all round. */
  val Narrow: PageMargins = PageMargins(
    top = Length.emu(Length.PerInch / 2),
    bottom = Length.emu(Length.PerInch / 2),
    start = Length.emu(Length.PerInch / 2),
    end = Length.emu(Length.PerInch / 2),
    header = Length.emu(Length.PerInch / 2),
    footer = Length.emu(Length.PerInch / 2)
  )

  /** Word's "Wide": 2.54 cm at top and bottom, 5.08 cm at either side. */
  val Wide: PageMargins = PageMargins(
    top = Length.emu(Length.PerInch * 1),
    bottom = Length.emu(Length.PerInch * 1),
    start = Length.emu(Length.PerInch * 2),
    end = Length.emu(Length.PerInch * 2),
    header = Length.emu(Length.PerInch / 2),
    footer = Length.emu(Length.PerInch / 2)
  )

/** The columns of a section's body (`w:cols`): `count` columns of equal width with `space` between
  * them, or the widths and spaces given one by one; `separator` draws a line between them.
  *
  * @param widths
  *   empty for equal columns, else one width per column; the space after each column but the last
  *   is in `spaces`
  */
final case class SectionColumns(
    count: Int,
    space: Length = Length.emu(Length.PerMillimetre * 125 / 10),
    separator: Boolean = false,
    widths: Vector[Length] = Vector.empty,
    spaces: Vector[Length] = Vector.empty
) extends FormatProperty:
  if count < 1 || count > 45 then
    throw EditorContractViolation(s"A section has 1 to 45 columns, as in Word: $count")
  atLeastZero(space, "The space between columns")
  if widths.nonEmpty && widths.length != count then
    throw EditorContractViolation(s"$count columns need $count widths, not ${widths.length}")
  if widths.nonEmpty && spaces.length != count - 1 then
    throw EditorContractViolation(s"$count columns need ${count - 1} spaces, not ${spaces.length}")
  widths.foreach(width =>
    if width.toEmu <= 0 then throw EditorContractViolation(s"A column has a width: ${width.toEmu}")
  )
  spaces.foreach(atLeastZero(_, "The space between columns"))

  def propertyId: PropertyId = SectionColumns.propertyId

  /** Whether the columns are equal: none of their widths is given. */
  def equal: Boolean = widths.isEmpty

object SectionColumns extends FormatPropertyType[SectionColumns]("ember.section.columns/1"):

  /** One column, as a section without the property has. */
  val one: SectionColumns = SectionColumns(1)

/** Where a section begins (`w:type`). */
enum SectionStart:

  /** On a new page. Word's default and Ember's. */
  case NextPage

  /** On the same page, below what stands before it. */
  case Continuous

  /** On the next page with an even number, with an empty page before it where needed. */
  case EvenPage

  /** On the next page with an odd number, likewise. */
  case OddPage

  /** In the next column, or on the next page after the last. */
  case NextColumn

/** How a section begins. A property of the section's own node: it says how the section after the
  * marker starts, and it is not inherited.
  */
final case class SectionBreak(start: SectionStart) extends FormatProperty:
  def propertyId: PropertyId = SectionBreak.propertyId

object SectionBreak extends FormatPropertyType[SectionBreak]("ember.section.break/1")

/** How the pages of a section are numbered (`w:pgNumType`): the format of their numbers and, where
  * the numbering restarts, the number of the section's first page.
  */
final case class PageNumbering(
    format: NumberFormat = NumberFormat.Decimal,
    start: Option[Int] = None
) extends FormatProperty:
  start.foreach(value =>
    if value < 0 then throw EditorContractViolation(s"A page number is not negative: $value")
  )

  def propertyId: PropertyId = PageNumbering.propertyId

object PageNumbering extends FormatPropertyType[PageNumbering]("ember.section.page-numbering/1")

/** Whether the first page of the section has a header and footer of its own (`w:titlePg`). */
final case class TitlePage(on: Boolean) extends FormatProperty:
  def propertyId: PropertyId = TitlePage.propertyId

object TitlePage extends FormatPropertyType[TitlePage]("ember.section.title-page/1")

/** Where the body's text stands between the top and the bottom margin (`w:vAlign`). */
enum PageAlign:
  case Top, Center, Justify, Bottom

final case class PageVerticalAlignment(align: PageAlign) extends FormatProperty:
  def propertyId: PropertyId = PageVerticalAlignment.propertyId

object PageVerticalAlignment
    extends FormatPropertyType[PageVerticalAlignment]("ember.section.vertical-alignment/1")

/** A property that a format keeps on a section beside the page vocabulary (DX3, D-WL179): what an
  * imported file said of the section that Ember does not model, such as DOCX's document grid or
  * line numbers, which that format's export writes back. The composer, the views and the commands
  * pass it by; a section keeps it through copies and changes of its page setup.
  */
trait SectionCarrier extends FormatProperty

/** The descriptors of the page vocabulary, for an extension to contribute. */
object PageProperties:

  val types: Vector[PropertyType[?]] = Vector(
    PageSize,
    PageMargins,
    SectionColumns,
    SectionBreak,
    PageNumbering,
    TitlePage,
    PageVerticalAlignment,
    OddEvenPages,
    LineNumbering,
    Hyphenation
  )

  /** The paragraph properties of pages: [[SuppressLineNumbers]] (WL9). */
  val paragraphTypes: Vector[PropertyType[?]] = Vector(SuppressLineNumbers)

  /** The picture properties of pages: [[Floating]] (WL9). */
  val pictureTypes: Vector[PropertyType[?]] = Vector(Floating)
