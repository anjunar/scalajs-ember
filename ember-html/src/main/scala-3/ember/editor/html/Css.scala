package ember.editor.html

import ember.editor.core.*

/** A CSS property Ember writes and reads (docs/WORD-LEVEL-PLAN.md, 5.3.6 and C-WL9).
  *
  * ==A closed list==
  *
  * §19.1 rules out arbitrary CSS as a document format: `style` carries `position`, `url(…)` and
  * everything else the cascade can do. So the properties are these values and no others, and a
  * declaration exists only through the typed builders of [[Css]]. The list grows with the
  * vocabularies that need it; a program should not match it exhaustively.
  */
final class CssProperty private (val name: String):
  override def toString: String = name

/** The properties of the presentation, each value named after the CSS property it is (`TextAlign`
  * is `text-align`).
  */
object CssProperty:
  val TextAlign       = new CssProperty("text-align")
  val MarginTop       = new CssProperty("margin-top")
  val MarginBottom    = new CssProperty("margin-bottom")
  val MarginLeft      = new CssProperty("margin-left")
  val MarginRight     = new CssProperty("margin-right")
  val TextIndent      = new CssProperty("text-indent")
  val LineHeight      = new CssProperty("line-height")
  val FontFamily      = new CssProperty("font-family")
  val FontSize        = new CssProperty("font-size")
  val FontWeight      = new CssProperty("font-weight")
  val FontStyle       = new CssProperty("font-style")
  val FontVariant     = new CssProperty("font-variant")
  val TextTransform   = new CssProperty("text-transform")
  val TextDecoration  = new CssProperty("text-decoration")
  val VerticalAlign   = new CssProperty("vertical-align")
  val LetterSpacing   = new CssProperty("letter-spacing")
  val Color           = new CssProperty("color")
  val BackgroundColor = new CssProperty("background-color")

  /** Every property, in the order a declaration list is written. */
  val all: Vector[CssProperty] = Vector(
    TextAlign,
    MarginTop,
    MarginBottom,
    MarginLeft,
    MarginRight,
    TextIndent,
    LineHeight,
    FontFamily,
    FontSize,
    FontWeight,
    FontStyle,
    FontVariant,
    TextTransform,
    TextDecoration,
    VerticalAlign,
    LetterSpacing,
    Color,
    BackgroundColor
  )

  private val byName: Map[String, CssProperty] =
    all.map(property => property.name -> property).toMap

  /** The property of this name, in lower case, if Ember reads it. */
  def named(name: String): Option[CssProperty] = byName.get(name)

/** One declaration of a node's presentation: a property and its value, written by Ember.
  *
  * The constructor is private and every builder in [[Css]] takes typed values, so no string from a
  * document, a paste or a caller reaches a `style` attribute unchecked. Two declarations are equal
  * when property and value are.
  */
final class CssDeclaration private[html] (val property: CssProperty, val value: String):

  /** `name: value`, as in a `style` attribute. */
  def render: String = s"${property.name}: $value"

  override def equals(other: Any): Boolean = other match
    case that: CssDeclaration => (property eq that.property) && value == that.value
    case _                    => false

  override def hashCode(): Int = (property.name, value).hashCode()

  override def toString: String = render

/** Where a block's lines stand. `Start` and `End` are left and right while Ember lays out
  * left-to-right scripts only (D-WL19).
  */
enum CssTextAlign(val keyword: String):
  case Start   extends CssTextAlign("left")
  case Center  extends CssTextAlign("center")
  case End     extends CssTextAlign("right")
  case Justify extends CssTextAlign("justify")

/** The weight of a font: 100 to 900 in steps of 100; 400 is normal, 700 bold. */
opaque type CssFontWeight = Int

object CssFontWeight:

  /** 400, the weight of body text. */
  val Normal: CssFontWeight = 400

  /** 700, the weight `font-weight: bold` stands for. */
  val Bold: CssFontWeight = 700

  /** A weight, if `value` is one of the nine. */
  def of(value: Int): Option[CssFontWeight] =
    Option.when(value >= 100 && value <= 900 && value % 100 == 0)(value)

  extension (weight: CssFontWeight)
    /** The weight as a number, 100 to 900. */
    def value: Int = weight

/** The lines drawn through text. */
enum CssTextLine(val keyword: String):
  case Underline   extends CssTextLine("underline")
  case LineThrough extends CssTextLine("line-through")

/** Where a run stands against the line. */
enum CssVerticalAlign(val keyword: String):
  case Baseline extends CssVerticalAlign("baseline")
  case Super    extends CssVerticalAlign("super")
  case Sub      extends CssVerticalAlign("sub")

/** The height of a line: a multiple of the font's, or a length. */
enum CssLineHeight:
  /** A multiple in hundredths: 115 is 1.15. */
  case Multiple(hundredths: Int)
  case Exactly(length: Length)

/** A colour as red, green and blue, each 0 to 255. */
final case class CssColor private (red: Int, green: Int, blue: Int):

  /** `#rrggbb`. */
  def hex: String =
    def two(value: Int) =
      val digits = value.toHexString
      if digits.length == 1 then "0" + digits else digits
    "#" + two(red) + two(green) + two(blue)

object CssColor:

  /** A colour, if each channel is between 0 and 255. */
  def of(red: Int, green: Int, blue: Int): Option[CssColor] =
    Option.when(Vector(red, green, blue).forall(channel => channel >= 0 && channel <= 255))(
      new CssColor(red, green, blue)
    )

  /** A colour from `0xRRGGBB`. */
  def rgb(value: Int): CssColor =
    new CssColor((value >> 16) & 0xff, (value >> 8) & 0xff, value & 0xff)

/** A generic font family, the last resort of a family list. */
enum CssGenericFamily(val keyword: String):
  case Serif     extends CssGenericFamily("serif")
  case SansSerif extends CssGenericFamily("sans-serif")
  case Monospace extends CssGenericFamily("monospace")

/** The typed builders of [[CssDeclaration]]: the only way to make one. */
object Css:

  private def declare(property: CssProperty, value: String) = new CssDeclaration(property, value)

  private def length(value: Length): String =
    if value == Length.zero then "0" else value.pointsText + "pt"

  /** `text-align`: how the lines of a block sit between its margins. */
  def textAlign(align: CssTextAlign): CssDeclaration = declare(CssProperty.TextAlign, align.keyword)

  /** `margin-top`, in points: the space before a block. */
  def marginTop(value: Length): CssDeclaration = declare(CssProperty.MarginTop, length(value))

  /** `margin-bottom`, in points: the space after a block. */
  def marginBottom(value: Length): CssDeclaration = declare(CssProperty.MarginBottom, length(value))

  /** The margin where a line starts; `margin-left` while Ember lays out left-to-right scripts only
    * (D-WL19), which is also what every mail client reads.
    */
  def marginStart(value: Length): CssDeclaration = declare(CssProperty.MarginLeft, length(value))

  /** The margin where a line ends; `margin-right`, see [[marginStart]]. */
  def marginEnd(value: Length): CssDeclaration = declare(CssProperty.MarginRight, length(value))

  /** The indent of a block's first line; negative for a hanging indent. */
  def textIndent(value: Length): CssDeclaration = declare(CssProperty.TextIndent, length(value))

  /** `line-height`: a multiple of the font's line as a bare number (`1.15`), an exact height in
    * points.
    */
  def lineHeight(value: CssLineHeight): CssDeclaration = value match
    case CssLineHeight.Multiple(hundredths) =>
      val whole    = hundredths / 100
      val fraction = hundredths % 100
      val text     =
        if fraction == 0 then whole.toString
        else if fraction % 10 == 0 then s"$whole.${fraction / 10}"
        else s"$whole.${if fraction < 10 then "0" else ""}$fraction"
      declare(CssProperty.LineHeight, text)
    case CssLineHeight.Exactly(height) => declare(CssProperty.LineHeight, length(height))

  /** A family list: the names in order, quoted, then the generic family if there is one.
    *
    * A name is written as a CSS string, with `"` and `\` escaped and control characters refused, so
    * that no name can end the declaration it stands in.
    */
  def fontFamily(names: Vector[String], generic: Option[CssGenericFamily] = None): CssDeclaration =
    val quoted = names.map { name =>
      if name.isEmpty || name.exists(char => char < ' ' || char == '\u007f') then
        throw EditorContractViolation(s"`$name` is not a font family name.")
      "\"" + name.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
    }
    if quoted.isEmpty && generic.isEmpty then
      throw EditorContractViolation("A font family list names at least one family.")
    declare(CssProperty.FontFamily, (quoted ++ generic.map(_.keyword)).mkString(", "))

  /** `font-size`, in points. */
  def fontSize(value: Length): CssDeclaration = declare(CssProperty.FontSize, length(value))

  /** `font-weight`, as a number. */
  def fontWeight(weight: CssFontWeight): CssDeclaration =
    declare(CssProperty.FontWeight, weight.value.toString)

  /** `font-style`: `italic`, or `normal` to switch an inherited italic off. */
  def italic(on: Boolean): CssDeclaration =
    declare(CssProperty.FontStyle, if on then "italic" else "normal")

  /** `font-variant`: `small-caps`, or `normal` to switch inherited small capitals off. */
  def smallCaps(on: Boolean): CssDeclaration =
    declare(CssProperty.FontVariant, if on then "small-caps" else "normal")

  /** `text-transform`: `uppercase`, or `none` to switch inherited capitals off. The text itself
    * keeps its case.
    */
  def allCaps(on: Boolean): CssDeclaration =
    declare(CssProperty.TextTransform, if on then "uppercase" else "none")

  /** The lines through the text; an empty set is `none`. Written as the `text-decoration`
    * shorthand, which mail clients read where `text-decoration-line` is not.
    */
  def textLines(lines: Set[CssTextLine]): CssDeclaration =
    val ordered = CssTextLine.values.filter(lines.contains)
    declare(
      CssProperty.TextDecoration,
      if ordered.isEmpty then "none" else ordered.map(_.keyword).mkString(" ")
    )

  /** `vertical-align`: raised, lowered or on the baseline. */
  def verticalAlign(align: CssVerticalAlign): CssDeclaration =
    declare(CssProperty.VerticalAlign, align.keyword)

  /** `letter-spacing`, in points; negative to set letters closer. */
  def letterSpacing(value: Length): CssDeclaration =
    declare(CssProperty.LetterSpacing, length(value))

  /** `color`: the colour of the text, as `#rrggbb`. */
  def color(value: CssColor): CssDeclaration = declare(CssProperty.Color, value.hex)

  /** `background-color`: the colour behind the text, as `#rrggbb`. */
  def backgroundColor(value: CssColor): CssDeclaration =
    declare(CssProperty.BackgroundColor, value.hex)

  /** The declarations as one `style` attribute value, in the order given: `a: 1; b: 2`. */
  def styleText(declarations: Vector[CssDeclaration]): String =
    declarations.map(_.render).mkString("; ")

  /** Reads a `style` attribute: the declarations of the closed list, typed, and what was dropped.
    *
    * See [[CssReader]] for what is read and how.
    */
  def parse(style: String): CssReading = CssReader.read(style)
