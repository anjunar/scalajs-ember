package ember.editor.fx

import javafx.geometry.Insets
import javafx.scene.paint.Color
import javafx.scene.text.{Font, FontPosture, FontWeight}

import scala.collection.mutable

/** How the editor looks: fonts, colours and spacing.
  *
  * The views set these on their JavaFX nodes directly rather than through CSS: a document of 10,000
  * paragraphs has as many `Text` nodes, and the spike measured the direct way (appendix F of
  * docs/JAVAFX-PLAN.md). An application changes the look by passing another theme.
  *
  * A theme whose text is lighter than its background is a dark one ([[isDark]]). On it a colour the
  * document names, black text or a light shading, could not be read as it is: it is shown as
  * [[ink]] and [[fill]] say. The document keeps its colours; only what is drawn differs.
  *
  * @param fontFamily
  *   the family of body text; the platform's default font when empty
  * @param fontSize
  *   the size of body text in points; headings and code scale from it
  * @param monoFamily
  *   the family of code
  * @param padding
  *   the space around the document inside the scroll pane
  * @param blockSpacing
  *   the space between two blocks of one container
  */
final case class FxTheme(
    fontFamily: String = "",
    fontSize: Double = 15.0,
    monoFamily: String = "Consolas",
    textColor: Color = Color.web("#111827"),
    linkColor: Color = Color.web("#1d4ed8"),
    codeColor: Color = Color.web("#9f1239"),
    mutedColor: Color = Color.web("#6b7280"),
    background: Color = Color.WHITE,
    codeBackground: Color = Color.web("#f3f4f6"),
    ruleColor: Color = Color.web("#d1d5db"),
    selectionColor: Color = Color.web("#2563eb", 0.25),
    nodeSelectionColor: Color = Color.web("#2563eb", 0.18),
    caretColor: Color = Color.web("#111827"),
    padding: Insets = new Insets(16, 28, 16, 28),
    blockSpacing: Double = 6.0
):

  private val dark: Boolean = FxTheme.luminance(textColor) > FxTheme.luminance(background)

  /** Whether the page is dark: its text is lighter than its background. */
  def isDark: Boolean = dark

  /** A colour the document names for text or a line, as this theme shows it: as it is on a light
    * page and where it reads on a dark one; otherwise lighter in its hue, black as the theme's
    * text.
    */
  def ink(color: Color): Color =
    if !dark || FxTheme.contrast(color, background) >= FxTheme.Readable then color
    else
      val start = (1 - FxTheme.lightness(color)) * FxTheme.lightness(textColor)
      Iterator
        .iterate(start)(_ + 0.02)
        .takeWhile(_ < 1)
        .map(FxTheme.withLightness(color, _))
        .find(FxTheme.contrast(_, background) >= FxTheme.Readable)
        .getOrElse(textColor)

  /** A colour the document names for a surface, a shading or a highlight, as this theme shows it:
    * as it is on a light page and where the theme's text reads on it; otherwise darker in its hue,
    * white as the page.
    */
  def fill(color: Color): Color =
    if !dark || FxTheme.contrast(textColor, color) >= FxTheme.Readable then color
    else
      val page  = FxTheme.lightness(background)
      val start = page + (1 - FxTheme.lightness(color)) * (FxTheme.lightness(textColor) - page)
      Iterator
        .iterate(start)(_ - 0.02)
        .takeWhile(_ > 0)
        .map(FxTheme.withLightness(color, _))
        .find(FxTheme.contrast(textColor, _) >= FxTheme.Readable)
        .getOrElse(background)

  /** The family body text is set in. */
  def family: String = if fontFamily.nonEmpty then fontFamily else Font.getDefault.getFamily

  /** A font of this theme, shared: a document asks for the same handful thousands of times. */
  def font(style: FxTextStyle): Font =
    val familyName = if style.monospace then monoFamily else style.family.getOrElse(family)
    val size       = style.size.getOrElse(fontSize) * style.scale
    FxTheme.fonts.getOrElseUpdate(
      (familyName, style.bold, style.italic, size),
      Font.font(
        familyName,
        if style.bold then FontWeight.BOLD else FontWeight.NORMAL,
        if style.italic then FontPosture.ITALIC else FontPosture.REGULAR,
        size
      )
    )

object FxTheme:

  val default: FxTheme = FxTheme()

  /** The contrast text needs to be read, after WCAG 2.2, 1.4.3. */
  private val Readable = 4.5

  /** The relative luminance of WCAG 2.2, from 0 for black to 1 for white. */
  private def luminance(color: Color): Double =
    def linear(part: Double): Double =
      if part <= 0.04045 then part / 12.92 else math.pow((part + 0.055) / 1.055, 2.4)
    0.2126 * linear(color.getRed) + 0.7152 * linear(color.getGreen) +
      0.0722 * linear(color.getBlue)

  /** The contrast ratio of WCAG 2.2, from 1 to 21. */
  private def contrast(one: Color, other: Color): Double =
    val (a, b) = (luminance(one), luminance(other))
    (math.max(a, b) + 0.05) / (math.min(a, b) + 0.05)

  /** The lightness of HSL, from 0 to 1. */
  private def lightness(color: Color): Double =
    val high = math.max(color.getRed, math.max(color.getGreen, color.getBlue))
    val low  = math.min(color.getRed, math.min(color.getGreen, color.getBlue))
    (high + low) / 2

  /** A colour with another lightness, its hue and HSL saturation kept. */
  private def withLightness(color: Color, value: Double): Color =
    val light      = lightness(color)
    val room       = math.min(light, 1 - light)
    val high       = math.max(color.getRed, math.max(color.getGreen, color.getBlue))
    val saturation = if room <= 0 then 0.0 else math.min(1.0, (high - light) / room)
    val brightness = value + saturation * math.min(value, 1 - value)
    Color.hsb(
      color.getHue,
      if brightness <= 0 then 0.0 else math.max(0.0, math.min(1.0, 2 * (1 - value / brightness))),
      math.max(0.0, math.min(1.0, brightness)),
      color.getOpacity
    )

  private val fonts = mutable.HashMap.empty[(String, Boolean, Boolean, Double), Font]
