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
  val BorderTop       = new CssProperty("border-top")
  val BorderBottom    = new CssProperty("border-bottom")
  val BorderLeft      = new CssProperty("border-left")
  val BorderRight     = new CssProperty("border-right")
  val PaddingTop      = new CssProperty("padding-top")
  val PaddingBottom   = new CssProperty("padding-bottom")
  val PaddingLeft     = new CssProperty("padding-left")
  val PaddingRight    = new CssProperty("padding-right")
  val BreakBefore     = new CssProperty("break-before")
  val DecorationStyle = new CssProperty("text-decoration-style")
  val DecorationColor = new CssProperty("text-decoration-color")
  val Display         = new CssProperty("display")
  val FlexDirection   = new CssProperty("flex-direction")
  val Width           = new CssProperty("width")
  val Height          = new CssProperty("height")
  val BorderCollapse  = new CssProperty("border-collapse")
  val TableLayout     = new CssProperty("table-layout")
  // WL11: how a picture is turned and cropped in its box (docs/WORD-LEVEL-PLAN.md, 5.14).
  val TransformOrigin = new CssProperty("transform-origin")
  val Transform       = new CssProperty("transform")
  val ClipPath        = new CssProperty("clip-path")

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
    DecorationStyle,
    DecorationColor,
    VerticalAlign,
    LetterSpacing,
    Color,
    BackgroundColor,
    BorderTop,
    BorderBottom,
    BorderLeft,
    BorderRight,
    PaddingTop,
    PaddingBottom,
    PaddingLeft,
    PaddingRight,
    BreakBefore,
    Display,
    FlexDirection,
    Width,
    Height,
    BorderCollapse,
    TableLayout,
    TransformOrigin,
    Transform,
    ClipPath
  )

  private val byName: Map[String, CssProperty] =
    all.map(property => property.name -> property).toMap

  /** The property of this name, in lower case, if Ember reads it. */
  def named(name: String): Option[CssProperty] = byName.get(name)

/** One declaration of a node's presentation: a property and its value, written by Ember.
  *
  * The constructor is private and every builder in [[Css]] takes typed values, so no string from a
  * document, a paste or a caller reaches a `style` attribute unchecked. Two declarations are equal
  * when property and value are. [[typed]] is the value the builder took.
  */
final class CssDeclaration private[html] (
    val property: CssProperty,
    val value: String,
    val typed: CssValue
):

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

/** How the lines through the text are drawn: `text-decoration-style`. */
enum CssDecorationStyle(val keyword: String):
  case Solid  extends CssDecorationStyle("solid")
  case Double extends CssDecorationStyle("double")
  case Dotted extends CssDecorationStyle("dotted")
  case Dashed extends CssDecorationStyle("dashed")
  case Wavy   extends CssDecorationStyle("wavy")

/** Where a run stands against the line. */
enum CssVerticalAlign(val keyword: String):
  case Baseline extends CssVerticalAlign("baseline")
  case Super    extends CssVerticalAlign("super")
  case Sub      extends CssVerticalAlign("sub")
  // A table cell's content at its top, middle or bottom.
  case Top    extends CssVerticalAlign("top")
  case Middle extends CssVerticalAlign("middle")
  case Bottom extends CssVerticalAlign("bottom")

/** The height of a line: a multiple of the font's, or a length. */
enum CssLineHeight:
  /** A multiple in thousandths: 1150 is 1.15. Thousandths, so that a word processor's line spacing,
    * which counts in 240ths of a line, comes back from its CSS exactly.
    */
  case Multiple(thousandths: Int)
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

/** How a border line is drawn: the styles mail clients and word processors share. */
enum CssBorderStyle(val keyword: String):
  case Solid  extends CssBorderStyle("solid")
  case Dotted extends CssBorderStyle("dotted")
  case Dashed extends CssBorderStyle("dashed")
  case Double extends CssBorderStyle("double")

/** A border on one side: drawn in a style, a width and a colour, or none. */
enum CssBorder:
  case None
  case Line(style: CssBorderStyle, width: Length, color: CssColor)

/** A generic font family, the last resort of a family list. */
enum CssGenericFamily(val keyword: String):
  case Serif     extends CssGenericFamily("serif")
  case SansSerif extends CssGenericFamily("sans-serif")
  case Monospace extends CssGenericFamily("monospace")

/** The typed value of a [[CssDeclaration]], the one its builder took: what an import reads back
  * without parsing the text again. Which case a property has is fixed by its builder in [[Css]].
  */
enum CssValue:
  /** `text-align`. */
  case Align(value: CssTextAlign)

  /** A length: the margins, `text-indent`, `font-size`, `letter-spacing`. */
  case Size(value: Length)

  /** `line-height`. */
  case Height(value: CssLineHeight)

  /** `font-family`: the names in order and the generic family. */
  case Families(names: Vector[String], generic: Option[CssGenericFamily])

  /** `font-weight`. */
  case Weight(value: CssFontWeight)

  /** On or off: `font-style`, `font-variant`, `text-transform`. */
  case Switch(on: Boolean)

  /** `text-decoration`; empty is `none`. */
  case Lines(value: Set[CssTextLine])

  /** `vertical-align`. */
  case Vertical(value: CssVerticalAlign)

  /** `color`, `background-color`. */
  case Colour(value: CssColor)

  /** A border side. */
  case Edge(value: CssBorder)

  /** `text-decoration-style`. */
  case Decoration(value: CssDecorationStyle)

  /** A layout keyword of the editor's own, which no import reads: `display: flex`. */
  case Layout(value: String)

  /** A share of what holds the element: a table's `width: 100%`. */
  case Percent(value: Double)

/** The typed builders of [[CssDeclaration]]: the only way to make one. */
object Css:

  private def declare(property: CssProperty, value: String, typed: CssValue) =
    new CssDeclaration(property, value, typed)

  private def length(value: Length): String =
    if value == Length.zero then "0" else value.pointsText + "pt"

  /** `text-align`: how the lines of a block sit between its margins. */
  def textAlign(align: CssTextAlign): CssDeclaration =
    declare(CssProperty.TextAlign, align.keyword, CssValue.Align(align))

  /** `margin-top`, in points: the space before a block. */
  def marginTop(value: Length): CssDeclaration =
    declare(CssProperty.MarginTop, length(value), CssValue.Size(value))

  /** `margin-bottom`, in points: the space after a block. */
  def marginBottom(value: Length): CssDeclaration =
    declare(CssProperty.MarginBottom, length(value), CssValue.Size(value))

  /** The margin where a line starts; `margin-left` while Ember lays out left-to-right scripts only
    * (D-WL19), which is also what every mail client reads.
    */
  def marginStart(value: Length): CssDeclaration =
    declare(CssProperty.MarginLeft, length(value), CssValue.Size(value))

  /** The margin where a line ends; `margin-right`, see [[marginStart]]. */
  def marginEnd(value: Length): CssDeclaration =
    declare(CssProperty.MarginRight, length(value), CssValue.Size(value))

  /** The indent of a block's first line; negative for a hanging indent. */
  def textIndent(value: Length): CssDeclaration =
    declare(CssProperty.TextIndent, length(value), CssValue.Size(value))

  /** `line-height`: a multiple of the font's line as a bare number (`1.15`), an exact height in
    * points.
    */
  def lineHeight(value: CssLineHeight): CssDeclaration = value match
    case CssLineHeight.Multiple(thousandths) =>
      val whole    = thousandths / 1000
      val fraction = thousandths % 1000
      val digits   = ("00" + fraction.toString).takeRight(3).reverse.dropWhile(_ == '0').reverse
      val text     = if fraction == 0 then whole.toString else s"$whole.$digits"
      declare(CssProperty.LineHeight, text, CssValue.Height(value))
    case CssLineHeight.Exactly(height) =>
      declare(CssProperty.LineHeight, length(height), CssValue.Height(value))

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
    declare(
      CssProperty.FontFamily,
      (quoted ++ generic.map(_.keyword)).mkString(", "),
      CssValue.Families(names, generic)
    )

  /** `font-size`, in points. */
  def fontSize(value: Length): CssDeclaration =
    declare(CssProperty.FontSize, length(value), CssValue.Size(value))

  /** `font-weight`, as a number. */
  def fontWeight(weight: CssFontWeight): CssDeclaration =
    declare(CssProperty.FontWeight, weight.value.toString, CssValue.Weight(weight))

  /** `font-style`: `italic`, or `normal` to switch an inherited italic off. */
  def italic(on: Boolean): CssDeclaration =
    declare(CssProperty.FontStyle, if on then "italic" else "normal", CssValue.Switch(on))

  /** `font-variant`: `small-caps`, or `normal` to switch inherited small capitals off. */
  def smallCaps(on: Boolean): CssDeclaration =
    declare(CssProperty.FontVariant, if on then "small-caps" else "normal", CssValue.Switch(on))

  /** `text-transform`: `uppercase`, or `none` to switch inherited capitals off. The text itself
    * keeps its case.
    */
  def allCaps(on: Boolean): CssDeclaration =
    declare(CssProperty.TextTransform, if on then "uppercase" else "none", CssValue.Switch(on))

  /** The lines through the text; an empty set is `none`. Written as the `text-decoration`
    * shorthand, which mail clients read where `text-decoration-line` is not.
    */
  def textLines(lines: Set[CssTextLine]): CssDeclaration =
    val ordered = CssTextLine.values.filter(lines.contains)
    declare(
      CssProperty.TextDecoration,
      if ordered.isEmpty then "none" else ordered.map(_.keyword).mkString(" "),
      CssValue.Lines(lines)
    )

  /** `text-decoration-style`: how the lines of [[textLines]] are drawn. */
  def decorationStyle(value: CssDecorationStyle): CssDeclaration =
    declare(CssProperty.DecorationStyle, value.keyword, CssValue.Decoration(value))

  /** `text-decoration-color`: the colour of the lines of [[textLines]]. */
  def decorationColor(value: CssColor): CssDeclaration =
    declare(CssProperty.DecorationColor, value.hex, CssValue.Colour(value))

  /** `display: none`: hidden text, in the document and not shown. `on = false` writes nothing a
    * reader could mistake for a layout: there is no `display` that shows text as it was.
    */
  def hidden: CssDeclaration =
    declare(CssProperty.Display, "none", CssValue.Switch(true))

  /** A column of blocks whose margins add up instead of collapsing, as a word processor spaces
    * paragraphs: `display: flex; flex-direction: column`. For the editor's own surface; no import
    * reads it back.
    */
  def column: Vector[CssDeclaration] = Vector(
    declare(CssProperty.Display, "flex", CssValue.Layout("flex")),
    declare(CssProperty.FlexDirection, "column", CssValue.Layout("column"))
  )

  /** `vertical-align`: raised, lowered or on the baseline; a cell's content at its top, middle or
    * bottom.
    */
  def verticalAlign(align: CssVerticalAlign): CssDeclaration =
    declare(CssProperty.VerticalAlign, align.keyword, CssValue.Vertical(align))

  /** `letter-spacing`, in points; negative to set letters closer. */
  def letterSpacing(value: Length): CssDeclaration =
    declare(CssProperty.LetterSpacing, length(value), CssValue.Size(value))

  /** `color`: the colour of the text, as `#rrggbb`. */
  def color(value: CssColor): CssDeclaration =
    declare(CssProperty.Color, value.hex, CssValue.Colour(value))

  /** `background-color`: the colour behind the text, as `#rrggbb`. */
  def backgroundColor(value: CssColor): CssDeclaration =
    declare(CssProperty.BackgroundColor, value.hex, CssValue.Colour(value))

  private def border(property: CssProperty, value: CssBorder): CssDeclaration = value match
    case CssBorder.None                      => declare(property, "none", CssValue.Edge(value))
    case CssBorder.Line(style, width, color) =>
      declare(property, s"${length(width)} ${style.keyword} ${color.hex}", CssValue.Edge(value))

  /** `border-top`: the line above a block, as width, style and colour, or `none`. */
  def borderTop(value: CssBorder): CssDeclaration = border(CssProperty.BorderTop, value)

  /** `border-bottom`: the line below a block. */
  def borderBottom(value: CssBorder): CssDeclaration = border(CssProperty.BorderBottom, value)

  /** The line where a block's lines start; `border-left`, see [[marginStart]]. */
  def borderStart(value: CssBorder): CssDeclaration = border(CssProperty.BorderLeft, value)

  /** The line where a block's lines end; `border-right`, see [[marginStart]]. */
  def borderEnd(value: CssBorder): CssDeclaration = border(CssProperty.BorderRight, value)

  /** `padding-top`, in points: the space between the top border and the text. */
  def paddingTop(value: Length): CssDeclaration =
    declare(CssProperty.PaddingTop, length(value), CssValue.Size(value))

  /** `padding-bottom`, in points. */
  def paddingBottom(value: Length): CssDeclaration =
    declare(CssProperty.PaddingBottom, length(value), CssValue.Size(value))

  /** The padding where lines start; `padding-left`, see [[marginStart]]. */
  def paddingStart(value: Length): CssDeclaration =
    declare(CssProperty.PaddingLeft, length(value), CssValue.Size(value))

  /** The padding where lines end; `padding-right`. */
  def paddingEnd(value: Length): CssDeclaration =
    declare(CssProperty.PaddingRight, length(value), CssValue.Size(value))

  /** `width`, in points: a table's or a cell's. */
  def width(value: Length): CssDeclaration =
    declare(CssProperty.Width, length(value), CssValue.Size(value))

  /** `width` as a share of what holds the element, 0 to 1000 %. */
  def widthPercent(value: Double): CssDeclaration =
    val bounded = math.max(0.0, math.min(1000.0, value))
    val text    = if bounded.isWhole then bounded.toLong.toString else bounded.toString
    declare(CssProperty.Width, text + "%", CssValue.Percent(bounded))

  /** `height`, in points: a row's, which CSS takes as its least height. */
  def height(value: Length): CssDeclaration =
    declare(CssProperty.Height, length(value), CssValue.Size(value))

  /** `border-collapse: collapse`: a table whose cells share their borders, as Word draws them. */
  def borderCollapse: CssDeclaration =
    declare(CssProperty.BorderCollapse, "collapse", CssValue.Layout("collapse"))

  /** `table-layout: fixed` or `auto`: whether a table takes its column widths from its first row
    * and its own width, or from its content.
    */
  def tableLayout(fixed: Boolean): CssDeclaration =
    val value = if fixed then "fixed" else "auto"
    declare(CssProperty.TableLayout, value, CssValue.Layout(value))

  /** `margin-left: auto` or `margin-right: auto`: what centres a table or puts it at the end. */
  def marginAuto(start: Boolean): CssDeclaration =
    declare(
      if start then CssProperty.MarginLeft else CssProperty.MarginRight,
      "auto",
      CssValue.Layout("auto")
    )

  // A number as CSS writes it, the same on every platform: at most four decimals, no exponent.
  private def decimal(value: Double): String =
    val scaled   = math.round(math.abs(value) * 10000)
    val whole    = scaled / 10000
    val digits   = ("000" + (scaled % 10000).toString).takeRight(4)
    val fraction = digits.reverse.dropWhile(_ == '0').reverse
    val sign     = if value < 0 && scaled != 0 then "-" else ""
    if fraction.isEmpty then sign + whole.toString else s"$sign$whole.$fraction"

  /** How a picture is drawn in its box (WL11, docs/WORD-LEVEL-PLAN.md 5.14): the whole picture
    * behind the part that shows, `scaleX` and `scaleY` times the box and moved by `shiftX` and
    * `shiftY` percent of it, then turned clockwise by `degrees` about the box's centre. Lengths are
    * shares of the box, so that the box may have any size: `transform-origin: 0 0` and one
    * `transform`. Nothing for a picture neither turned nor cropped.
    */
  def picture(
      degrees: Double,
      shiftX: Double,
      shiftY: Double,
      scaleX: Double,
      scaleY: Double
  ): Vector[CssDeclaration] =
    val turned  = math.abs(degrees) > 1e-9
    val shifted = math.abs(shiftX) > 1e-9 || math.abs(shiftY) > 1e-9
    val scaled  = math.abs(scaleX - 1) > 1e-9 || math.abs(scaleY - 1) > 1e-9
    if !turned && !shifted && !scaled then Vector.empty
    else
      val steps =
        Vector(
          Option.when(turned)(
            s"translate(50%, 50%) rotate(${decimal(degrees)}deg) translate(-50%, -50%)"
          ),
          Option.when(shifted)(s"translate(${decimal(shiftX)}%, ${decimal(shiftY)}%)"),
          Option.when(scaled)(s"scale(${decimal(scaleX)}, ${decimal(scaleY)})")
        ).flatten.mkString(" ")
      Vector(
        declare(CssProperty.TransformOrigin, "0 0", CssValue.Layout("0 0")),
        declare(CssProperty.Transform, steps, CssValue.Layout(steps))
      )

  /** `clip-path: inset(…)`: what shows of an element, its sides cut in by shares of its box in
    * percent; a negative share shows space beside it. Nothing where no side is cut.
    */
  def clipInset(top: Double, right: Double, bottom: Double, left: Double): Option[CssDeclaration] =
    if Vector(top, right, bottom, left).forall(side => math.abs(side) < 1e-9) then None
    else
      val value =
        s"inset(${decimal(top)}% ${decimal(right)}% ${decimal(bottom)}% ${decimal(left)}%)"
      Some(declare(CssProperty.ClipPath, value, CssValue.Layout(value)))

  /** A margin in CSS pixels: the room a turned picture takes beside its box in its line. */
  def marginPixels(side: CssProperty, pixels: Double): CssDeclaration =
    val value = if math.abs(pixels) < 1e-9 then "0" else decimal(pixels) + "px"
    declare(
      side,
      value,
      CssValue.Size(Length.ofUnits(pixels, Length.PerPixel).getOrElse(Length.zero))
    )

  /** `break-before`: `page` to start a block on a new page, `auto` for no break. */
  def pageBreakBefore(on: Boolean): CssDeclaration =
    declare(CssProperty.BreakBefore, if on then "page" else "auto", CssValue.Switch(on))

  /** The declarations as one `style` attribute value, in the order given: `a: 1; b: 2`. */
  def styleText(declarations: Vector[CssDeclaration]): String =
    declarations.map(_.render).mkString("; ")

  /** Reads a `style` attribute: the declarations of the closed list, typed, and what was dropped.
    *
    * See [[CssReader]] for what is read and how.
    */
  def parse(style: String): CssReading = CssReader.read(style)
