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

  /** The colour in a theme. */
  def in(theme: FxTheme): Color = this match
    case FxTextColor.Text          => theme.textColor
    case FxTextColor.Link          => theme.linkColor
    case FxTextColor.Code          => theme.codeColor
    case FxTextColor.Muted         => theme.mutedColor
    case FxTextColor.Custom(color) => color

/** How a piece of text is drawn: what a run's marks, the inline elements around it and its block
  * make of it, from the outside in.
  *
  * A value, so that two pieces with the same style compare equal and a `Text` whose style did not
  * change is not touched.
  *
  * @param scale
  *   the font size relative to the theme's, 2.0 for a top-level heading
  */
final case class FxTextStyle(
    bold: Boolean = false,
    italic: Boolean = false,
    underline: Boolean = false,
    strikethrough: Boolean = false,
    monospace: Boolean = false,
    scale: Double = 1.0,
    color: FxTextColor = FxTextColor.Text
):

  /** Draws a `Text` in this style, writing only what differs. */
  def applyTo(text: Text, theme: FxTheme): Unit =
    val font = theme.font(this)
    if text.getFont ne font then text.setFont(font)
    val fill = color.in(theme)
    if text.getFill != fill then text.setFill(fill)
    if text.isUnderline != underline then text.setUnderline(underline)
    if text.isStrikethrough != strikethrough then text.setStrikethrough(strikethrough)

object FxTextStyle:

  val plain: FxTextStyle = FxTextStyle()
