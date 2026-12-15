package ember.editor.format

import ember.editor.core.*

/** A colour of text, a highlight, a fill or a border (docs/WORD-LEVEL-PLAN.md, 5.3.3).
  *
  * Either a definite RGB value, optionally with the theme slot it came from, or `Auto`: the
  * application's choice, which for text is the colour that contrasts with the background and for a
  * highlight or a fill is none.
  */
sealed trait Color

object Color:

  /** No colour of its own: the platform's text colour, or no fill. */
  case object Auto extends Color

  /** A definite colour, `0xRRGGBB`, and where it came from if a theme gave it. */
  final case class Rgb(value: Int, theme: Option[ThemeColor] = None) extends Color:
    if value < 0 || value > 0xffffff then throw EditorContractViolation(s"Not an RGB value: $value")

    def red: Int   = (value >> 16) & 0xff
    def green: Int = (value >> 8) & 0xff
    def blue: Int  = value & 0xff

    /** `#rrggbb`, lower case. */
    def hex: String =
      val digits = Integer.toHexString(value)
      "#" + ("0" * (6 - digits.length)) + digits

  /** The colour `0xRRGGBB`. */
  def rgb(value: Int): Rgb = Rgb(value)

  /** A colour written as `#rrggbb` or `rrggbb`, either case; `None` for anything else. */
  def parseHex(text: String): Option[Rgb] =
    val digits = if text.startsWith("#") then text.substring(1) else text
    if digits.length == 6 && digits.forall(c => Character.digit(c, 16) >= 0) then
      Some(Rgb(Integer.parseInt(digits, 16)))
    else None

/** The theme slot a colour came from, as DOCX keeps it: `accent1`, `text1`, with the tint or shade
  * applied to it (0 to 255 each; 0 is none). Kept so that a round trip keeps the theme link; the
  * colour itself is always the RGB value beside it.
  */
final case class ThemeColor(slot: String, tint: Int = 0, shade: Int = 0):
  if slot.isEmpty || slot.exists(c => c.isWhitespace || c.isControl) then
    throw EditorContractViolation(s"Not a theme slot: `$slot`")
  if tint < 0 || tint > 255 || shade < 0 || shade > 255 then
    throw EditorContractViolation(s"Tint and shade are 0 to 255: $tint, $shade")

/** The name of a font, with the names DOCX keeps apart for East Asian and complex scripts
  * (docs/WORD-LEVEL-PLAN.md, 5.3.3).
  *
  * A name is plain text. Nothing writes it into CSS without quoting it (`Css.fontFamily`).
  */
final case class FontName(
    name: String,
    eastAsian: Option[String] = None,
    complex: Option[String] = None
):
  FontName.check(name)
  eastAsian.foreach(FontName.check)
  complex.foreach(FontName.check)

object FontName:

  /** Whether this is a name a font may have: not empty, no control characters, at most 255 long. */
  def isValid(name: String): Boolean =
    name.trim.nonEmpty && name.length <= 255 && !name.exists(_.isControl)

  private def check(name: String): Unit =
    if !isValid(name) then throw EditorContractViolation(s"Not a font name: `$name`")

/** A language tag in the syntax of BCP 47: `de`, `en-GB`, `zh-Hant-TW`. Checked for its form, not
  * against the registry.
  */
opaque type LanguageTag = String

object LanguageTag:

  private def subtag(part: String): Boolean =
    part.nonEmpty && part.length <= 8 && part.forall(c => c < 128 && c.isLetterOrDigit)

  /** The tag, or `None` if it is not of the form of one. */
  def parse(value: String): Option[LanguageTag] =
    val parts = value.split("-", -1).toVector
    val first = parts.headOption.getOrElse("")
    if first.length >= 2 && first.length <= 8 && first.forall(c => c < 128 && c.isLetter) &&
      parts.tail.forall(subtag)
    then Some(value)
    else None

  /** The tag; throws for text that is not one. For tags written in code. */
  def apply(value: String): LanguageTag =
    parse(value).getOrElse(throw EditorContractViolation(s"Not a language tag: `$value`"))

  extension (tag: LanguageTag) def value: String = tag

/** The stable key of a style, as DOCX writes it: `Heading1`, `Normal`, `ListParagraph`
  * (docs/WORD-LEVEL-PLAN.md, 5.3.4). Not the name the gallery shows, which may change.
  *
  * Blocks and runs name a style by this key, not by the node id of its [[StyleNode]], so that the
  * reference survives a copy between documents and a round trip through DOCX. The node id is made
  * from the key ([[StyleNode.nodeIdOf]]), which is why a key has the form of a node id: not empty,
  * no whitespace, no control characters.
  */
opaque type StyleId = String

object StyleId:

  /** The key, or `None` for text that cannot be one. */
  def parse(value: String): Option[StyleId] =
    if value.nonEmpty && value.length <= 253 && !value.exists(c => c.isWhitespace || c.isControl)
    then Some(value)
    else None

  /** The key; throws for text that cannot be one. For keys written in code. */
  def apply(value: String): StyleId =
    parse(value).getOrElse(throw EditorContractViolation(s"Not a style id: `$value`"))

  given Ordering[StyleId] = Ordering.String

  extension (id: StyleId) def value: String = id

/** The key of a numbering definition (docs/WORD-LEVEL-PLAN.md, 5.4). Its definitions come with WL3;
  * the key is here because the paragraph property that names one is.
  */
opaque type NumberingId = String

object NumberingId:

  /** The key, or `None` for text that cannot be one. */
  def parse(value: String): Option[NumberingId] =
    if value.nonEmpty && !value.exists(c => c.isWhitespace || c.isControl) then Some(value)
    else None

  /** The key; throws for text that cannot be one. */
  def apply(value: String): NumberingId =
    parse(value).getOrElse(throw EditorContractViolation(s"Not a numbering id: `$value`"))

  given Ordering[NumberingId] = Ordering.String

  extension (id: NumberingId) def value: String = id
