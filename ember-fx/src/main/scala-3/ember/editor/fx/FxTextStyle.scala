package ember.editor.fx

import javafx.scene.paint.Color
import javafx.scene.text.Text

/** The colour of a piece of text: one of the theme's, or a colour of its own. A style names the
  * theme's colours by role, so that it does not depend on the theme it is drawn with.
  */
enum FxTextColor:
  case Text
  case Link
  case Code
  case Muted
  case Custom(color: Color)

  /** The colour in a theme: one of its own as the theme's page can show it ([[FxTheme.ink]]). */
  def in(theme: FxTheme): Color = this match
    case FxTextColor.Text          => theme.textColor
    case FxTextColor.Link          => theme.linkColor
    case FxTextColor.Code          => theme.codeColor
    case FxTextColor.Muted         => theme.mutedColor
    case FxTextColor.Custom(color) => theme.ink(color)

/** How a line under text is drawn where JavaFX's own underline, single and in the text's colour, is
  * not enough (docs/WORD-LEVEL-PLAN.md, section 8).
  */
enum FxStroke:
  case Single, Double, Thick, Dotted, Dashed, Wavy

/** A line under text of a kind or a colour of its own: drawn by a block made with `decorated` over
  * the text, from the flow's underline shape. `None` draws it in the text's colour.
  */
final case class FxDecoration(stroke: FxStroke, color: Option[Color] = None)

/** How the case of text is shown: as it is, all capitals, or small capitals. The text itself does
  * not change, and every index stays where it is.
  */
enum FxCaps:
  case Normal, All, Small

/** How a piece of text is drawn: what a run's marks, the inline elements around it and its block
  * make of it, from the outside in.
  *
  * A value, so that two pieces with the same style compare equal and a `Text` whose style did not
  * change is not touched.
  *
  * The fields after [[color]] are the Word profile's (docs/WORD-LEVEL-PLAN.md, section 8): a font
  * and a size of the run's own, and what JavaFX's `Text` cannot draw itself. A background and a
  * decoration are drawn only by a block made with `decorated` ([[FxTextBlock]]); the case is shown
  * by any block.
  *
  * @param scale
  *   the font size relative to the theme's, 2.0 for a top-level heading; relative to [[size]] where
  *   that is set
  * @param family
  *   a family of the run's own instead of the theme's; not for monospace text
  * @param size
  *   a size of the run's own in pixels instead of the theme's
  * @param background
  *   a background behind the text: a highlight
  * @param decoration
  *   a line under the text of another kind or colour than [[underline]]'s
  * @param shift
  *   how far the text is raised above the baseline in pixels, negative to lower it
  * @param caps
  *   how the case is shown
  */
final case class FxTextStyle(
    bold: Boolean = false,
    italic: Boolean = false,
    underline: Boolean = false,
    strikethrough: Boolean = false,
    monospace: Boolean = false,
    scale: Double = 1.0,
    color: FxTextColor = FxTextColor.Text,
    family: Option[String] = None,
    size: Option[Double] = None,
    background: Option[Color] = None,
    decoration: Option[FxDecoration] = None,
    shift: Double = 0.0,
    caps: FxCaps = FxCaps.Normal
):

  /** Draws a `Text` in this style, writing only what differs. A decoration takes the place of the
    * underline.
    */
  def applyTo(text: Text, theme: FxTheme): Unit =
    val font = theme.font(this)
    if text.getFont ne font then text.setFont(font)
    val fill = color.in(theme)
    if text.getFill != fill then text.setFill(fill)
    val lined = underline && decoration.isEmpty
    if text.isUnderline != lined then text.setUnderline(lined)
    if text.isStrikethrough != strikethrough then text.setStrikethrough(strikethrough)
    if text.getTranslateY != -shift then text.setTranslateY(-shift)

  /** Whether a decorated block draws something for this text beside the text itself. */
  def isDecorated: Boolean = background.isDefined || decoration.isDefined

object FxTextStyle:

  val plain: FxTextStyle = FxTextStyle()

  /** Text as all capitals shows it: each character mapped on its own, so that the text keeps its
    * length; a character whose capital is longer (`ß`) stays as it is.
    */
  def upper(value: String): String =
    val result = new StringBuilder(value.length)
    var i      = 0
    while i < value.length do
      val char  = value.charAt(i)
      val upper = Character.toUpperCase(char)
      result.append(
        if String.valueOf(char).toUpperCase(java.util.Locale.ROOT).length == 1 then upper else char
      )
      i += 1
    result.result()
