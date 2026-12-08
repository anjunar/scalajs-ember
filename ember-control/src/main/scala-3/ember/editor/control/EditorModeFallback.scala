package ember.editor.control

import com.anjunar.scalaee.ui.component.AbstractComponent
import com.anjunar.scalaee.ui.html.ClassDsl.classes
import com.anjunar.scalaee.ui.dsl.DslLayer.{child, render}
import com.anjunar.scalaee.property.ReadOnlyProperty
import com.anjunar.scalaee.ui.html.ElementComponent

/** Preserve the existing navigation link for browsers without JavaScript. */
private[control] final class EditorModeFallback(
    url: String,
    label: ReadOnlyProperty[String],
    readonly: Boolean,
    onActivate: () => Unit
) extends ElementComponent {
  val tagName                                = "span"
  override def compose(): Unit = render(this) {
    classes = "scalajs-ui-editor__mode-fallback"
    child(new MarkdownModeLink(url, label, readonly, onActivate)) {}
  }
}
