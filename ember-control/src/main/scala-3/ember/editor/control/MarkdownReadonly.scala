package ember.editor.control

import com.anjunar.scalaee.ui.component.AbstractComponent
import com.anjunar.scalaee.ui.browser.UrlScope
import com.anjunar.scalaee.ui.html.AttributeDsl.{setAttribute as setDslAttribute}
import com.anjunar.scalaee.ui.html.ClassDsl.classes
import com.anjunar.scalaee.ui.dsl.DslLayer.render
import com.anjunar.scalaee.ui.html.EventDsl.{on, onClick}
import com.anjunar.scalaee.ui.html.Div.div
import com.anjunar.scalaee.ui.html.TextComponent.text
import com.anjunar.scalaee.property.{Property, ReadOnlyProperty}
import com.anjunar.scalaee.ui.statement.dynamic
import org.scalajs.dom
import org.scalajs.dom.HTMLTextAreaElement
import com.anjunar.scalaee.ui.html.ElementComponent

/** The readonly SSR/no-JavaScript presentation owned by [[Editor]]. */
private final class MarkdownReadonly(valueProperty: Property[String], policy: MediaUrlPolicy)
    extends ElementComponent {
  override val tagName: String = "div"

  override def compose(): Unit =
    render(this) {
      classes = Seq("scalajs-ui-editor__readonly")
      div {
        classes = Seq("scalajs-ui-editor__preview", "scalajs-ui-editor-readonly")
        setDslAttribute("aria-readonly", "true")
        dynamic(valueProperty.map[AbstractComponent](value => new MarkdownRenderer(value, policy)))
      }
    }
}
