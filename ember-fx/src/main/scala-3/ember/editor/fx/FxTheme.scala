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

  private val fonts = mutable.HashMap.empty[(String, Boolean, Boolean, Double), Font]
