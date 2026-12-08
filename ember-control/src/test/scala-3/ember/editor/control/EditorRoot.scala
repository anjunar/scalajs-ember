package ember.editor.control

import com.anjunar.scalaee.ui.component.AbstractComponent
import com.anjunar.scalaee.ui.dsl.DslLayer.render
import com.anjunar.scalaee.ui.html.ElementComponent

private abstract class EditorRoot extends ElementComponent {
  override val tagName: String = "main"
  protected def content(using AbstractComponent): Unit

  override def compose(): Unit =
    render(this) {
      content
    }
}
