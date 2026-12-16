package ember.editor.toolbar

import ember.editor.core.*
import com.anjunar.scalaee.ui.html.Button
final class CommandButton(val action: ToolbarAction) extends Button:
  // Writes only what changed: a keystroke refreshes every button, and changes few (WL5.6).
  def refresh(): Unit =
    val current = action.state()
    if disabled == current.enabled then disabled = !current.enabled
    current.pressed match
      case Some(value) =>
        if !attribute("aria-pressed").contains(value) then setAttribute("aria-pressed", value)
      case None => if attribute("aria-pressed").isDefined then removeAttribute("aria-pressed")
