package ember.editor.control

import com.anjunar.scalaee.ui.component.AbstractComponent
import com.anjunar.scalaee.ui.html.ClassDsl.classes
import com.anjunar.scalaee.ui.dsl.DslLayer.render
import com.anjunar.scalaee.ui.html.Span.span
import com.anjunar.scalaee.ui.html.TextComponent.text
import com.anjunar.scalaee.property.{Property, ReadOnlyProperty}
import com.anjunar.scalaee.ui.forms.SelectInput.selectInput
import com.anjunar.scalaee.ui.forms.SelectOption
import com.anjunar.scalaee.ui.html.ElementComponent

/** A persistent toolbar control, also available while the native editing surface is hidden. */
private[control] final class EditorViewSelector(
    editable: Property[Boolean],
    markdown: Property[Boolean],
    labels: EditorText,
    editLabel: ReadOnlyProperty[String],
    readonlyLabel: ReadOnlyProperty[String]
) extends ElementComponent {
  val tagName = "label"

  override def compose(): Unit = {
    def current  = if (!editable.get) "readonly" else if (markdown.get) "markdown" else "visual"
    val selected = Property(current)
    var synchronizing = false
    def sync(): Unit  = if (!synchronizing) {
      synchronizing = true
      try selected.set(current)
      finally synchronizing = false
    }
    own(editable.onChange((_, _) => sync()))
    own(markdown.onChange((_, _) => sync()))
    own(
      selected.onChange((_, mode) =>
        if (!synchronizing) {
          synchronizing = true
          try
            mode match {
              case "markdown" => markdown.set(true); editable.set(true)
              case "readonly" => editable.set(false); markdown.set(false)
              case "visual"   => editable.set(true); markdown.set(false)
              case _          => ()
            }
          finally { synchronizing = false; sync() }
        }
      )
    )
    render(this) {
      classes = "scalajs-ui-editor__view-selector"
      span { text(labels.text(EditorMessages.view)) {} }
      selectInput(
        "editor-view",
        Seq(
          SelectOption("visual", editLabel),
          SelectOption("readonly", readonlyLabel),
          SelectOption("markdown", labels.text(EditorMessages.markdown))
        ),
        standalone = true
      ) {}.bindValue(selected)
    }
  }
}
