package ember.editor.core

/** A length on the page, as an integer in EMU (docs/WORD-LEVEL-PLAN.md, 5.3.3 and D-WL3).
  *
  * ==Why EMU==
  *
  * English Metric Units, 914,400 to the inch, are the unit of DOCX drawings, and every other unit
  * that occurs in DOCX, CSS and JavaFX is a whole number of them: a point is 12,700, a CSS pixel
  * 9,525, a millimetre 36,000, a twip 635. So a length converts exactly from each of them, compares
  * as an integer and comes back from a round trip unchanged. An `Int` reaches about 59 metres,
  * which is enough for coordinates relative to a page; a `Long` would be slow on JavaScript.
  *
  * A length may be negative: a hanging indent is a negative first-line indent.
  */
opaque type Length = Int

object Length:

  /** EMU in one inch. */
  val PerInch: Int = 914400

  /** EMU in one point. */
  val PerPoint: Int = 12700

  /** EMU in one CSS pixel (1/96 inch). */
  val PerPixel: Int = 9525

  /** EMU in one millimetre. */
  val PerMillimetre: Int = 36000

  /** EMU in one twip (1/20 point), the unit of most DOCX paragraph properties. */
  val PerTwip: Int = 635

  val zero: Length = 0

  def emu(value: Int): Length = value

  /** Whole points; refuses a value that does not fit. */
  def points(value: Int): Length = scaled(value, PerPoint, "points")

  /** Whole CSS pixels; refuses a value that does not fit. */
  def pixels(value: Int): Length = scaled(value, PerPixel, "pixels")

  /** Whole millimetres; refuses a value that does not fit. */
  def millimetres(value: Int): Length = scaled(value, PerMillimetre, "millimetres")

  /** Twips; refuses a value that does not fit. */
  def twips(value: Int): Length = scaled(value, PerTwip, "twips")

  /** A fractional count of a unit of `perUnit` EMU, rounded to the nearest EMU, or `None` when the
    * result does not fit an `Int`. For values read from text, such as `12.5pt` in CSS.
    */
  def ofUnits(value: Double, perUnit: Int): Option[Length] =
    val result = math.rint(value * perUnit)
    Option.when(!result.isNaN && result >= Int.MinValue && result <= Int.MaxValue)(result.toInt)

  private def scaled(value: Int, per: Int, unit: String): Length =
    val result = value.toLong * per
    if result < Int.MinValue || result > Int.MaxValue then
      throw EditorContractViolation(s"$value $unit do not fit a Length.")
    result.toInt

  given Ordering[Length] = Ordering.Int

  extension (length: Length)
    /** The length in EMU. */
    def toEmu: Int = length

    def +(other: Length): Length = length + other

    def -(other: Length): Length = length - other

    def unary_- : Length = -length

    def isNegative: Boolean = length < 0

    /** The length in points, rounded to hundredths and written without a trailing zero: `12`,
      * `12.5`, `-0.25`. The same digits on every platform, which a `Double`'s `toString` is not.
      */
    def pointsText: String =
      val hundredths = math.round(length.toDouble * 100 / PerPoint)
      val sign       = if hundredths < 0 then "-" else ""
      val absolute   = math.abs(hundredths)
      val whole      = absolute / 100
      val fraction   = absolute % 100
      if fraction == 0 then s"$sign$whole"
      else if fraction % 10 == 0 then s"$sign$whole.${fraction / 10}"
      else s"$sign$whole.${if fraction < 10 then "0" else ""}$fraction"
