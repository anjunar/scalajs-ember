package ember.editor.fx

import javafx.scene.control.Labeled
import javafx.scene.paint.Color

/** Labels in a document: a list item's marker, a code block's language, the stand-in of a picture.
  */
private[editor] object FxLabels:

  /** Gives a label a colour of the theme. Its own style names the colour too: a rule of the
    * application's stylesheet, such as `.label { -fx-text-fill: white; }` for a dark window, wins
    * over a colour set in code, but not over a node's style.
    */
  def color(label: Labeled, color: Color): Unit =
    label.setTextFill(color)
    label.setStyle(s"${Option(label.getStyle).getOrElse("")}-fx-text-fill: ${css(color)};")

  private def css(color: Color): String =
    def part(value: Double): Long = math.round(value * 255)
    s"rgba(${part(color.getRed)}, ${part(color.getGreen)}, ${part(color.getBlue)}, " +
      s"${math.round(color.getOpacity * 1000) / 1000.0})"
