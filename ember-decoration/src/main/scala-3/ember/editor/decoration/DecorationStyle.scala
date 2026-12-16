package ember.editor.decoration

/** How a decoration looks: a closed, typed vocabulary, not CSS (docs/WORD-LEVEL-PLAN.md, 5.8).
  *
  * `name` is the style's key. In the browser it is the name of the highlight (`::highlight(name)`)
  * and the CSS custom property a page can override it with; on JavaFX it is the key an application
  * can restyle it by. A style without any typed value is drawn the way the page's own stylesheet
  * says, which is how code tokens keep the colours of the application's theme.
  *
  * @param background
  *   a colour behind the text
  * @param color
  *   the colour of the text
  * @param underline
  *   a line under the text: its kind and colour
  * @param strike
  *   a line through the text
  */
final case class DecorationStyle(
    name: String,
    background: Option[DecorationColor] = None,
    color: Option[DecorationColor] = None,
    underline: Option[DecorationUnderline] = None,
    strike: Boolean = false
):

  require(DecorationStyle.validName(name), s"Not a decoration style name: `$name`")

  /** Whether the style has no typed value and is drawn as the page's stylesheet says. */
  def isPlain: Boolean = background.isEmpty && color.isEmpty && underline.isEmpty && !strike

object DecorationStyle:

  /** A style drawn as the page's stylesheet says. */
  def named(name: String): DecorationStyle = DecorationStyle(name)

  /** A name a browser accepts as a highlight name and in a custom property: a letter, then letters,
    * digits, `-` and `_`.
    */
  def validName(name: String): Boolean =
    name.nonEmpty && name.head.isLetter && name.forall(char =>
      (char >= 'a' && char <= 'z') || (char >= 'A' && char <= 'Z') || (char >= '0' && char <= '9') ||
        char == '-' || char == '_'
    )

  /** A misspelt word: a red wavy line. */
  val Spelling: DecorationStyle = DecorationStyle(
    "ember-spelling",
    underline = Some(DecorationUnderline(UnderlineKind.Wavy, Some(DecorationColor(220, 38, 38))))
  )

  /** A match of a search. */
  val SearchMatch: DecorationStyle =
    DecorationStyle("ember-search-match", background = Some(DecorationColor(255, 213, 0, 0.45)))

  /** The match a search stands on. */
  val SearchCurrent: DecorationStyle =
    DecorationStyle("ember-search-current", background = Some(DecorationColor(255, 140, 0, 0.65)))

  /** The cells of a table selection. */
  val TableSelection: DecorationStyle =
    DecorationStyle("ember-table-selection", background = Some(DecorationColor(56, 120, 255, 0.2)))

/** A colour: red, green and blue from 0 to 255, and an opacity from 0 to 1. */
final case class DecorationColor(red: Int, green: Int, blue: Int, alpha: Double = 1.0):

  require(
    Seq(red, green, blue).forall(part => part >= 0 && part <= 255) && alpha >= 0 && alpha <= 1,
    s"Not a colour: $red, $green, $blue, $alpha"
  )

  /** The colour as CSS: `rgb(…)`, or `rgba(…)` when it is not opaque. */
  def css: String =
    if alpha >= 1 then s"rgb($red,$green,$blue)"
    else s"rgba($red,$green,$blue,${DecorationColor.number(alpha)})"

object DecorationColor:

  /** A colour from `0xRRGGBB`. */
  def rgb(value: Int): DecorationColor =
    DecorationColor((value >> 16) & 0xff, (value >> 8) & 0xff, value & 0xff)

  // An opacity without a trailing `.0` and without more digits than CSS needs.
  private def number(value: Double): String =
    val rounded = math.round(value * 1000) / 1000.0
    if rounded == rounded.toLong then rounded.toLong.toString
    else
      val text = rounded.toString
      if text.startsWith("0.") then text.drop(1) else text

/** The kind of a line under text. */
enum UnderlineKind:
  case Solid, Double, Dotted, Dashed, Wavy

/** A line under text; without a colour it takes the colour of the text. */
final case class DecorationUnderline(kind: UnderlineKind, color: Option[DecorationColor] = None)
