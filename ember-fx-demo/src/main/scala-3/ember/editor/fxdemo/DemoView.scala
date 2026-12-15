package ember.editor.fxdemo

import com.anjunar.scalaee.property.Property
import com.anjunar.scalaee.reflection.annotation.reflect
import com.anjunar.scalaee.ui.dsl.DslLayer
import com.anjunar.scalaee.ui.javafx.control.button.{Button, CheckBox}
import com.anjunar.scalaee.ui.javafx.control.text.{Label, TextArea}
import com.anjunar.scalaee.ui.javafx.dsl.EventDsl.onAction
import com.anjunar.scalaee.ui.javafx.layout.{HBox, VBox}
import com.anjunar.scalaee.validation.constraints.NotBlank
import ember.editor.fxcontrol.FxEditor.*
import ember.editor.fxcontrol.FxForm.fxForm
import ember.editor.fxcontrol.{FxEditor, FxForm}
import javafx.geometry.Insets
import javafx.scene.layout.Priority

/** The demo's model: an article whose body is Markdown. A form binds through the model's
  * description, which Reflection's plug-in writes for classes marked `@reflect`.
  */
@reflect
final class Article(
    @NotBlank(message = "Write something first.") var body: Property[String] = Property(
      DemoView.sample
    )
)

/** A form with the Ember editor for an article's body, and what an application does around it:
  * submit, switch to read-only or to the Markdown source, load the sample again or clear the body.
  */
final class DemoView(val article: Article) extends VBox {

  /** The form, the editor, and what the last submit sent, for the demo's test. */
  var form: FxForm[Article]       = null
  var editor: FxEditor            = null
  val readOnly: Property[Boolean] = Property(false)
  val submitted: Property[String] = Property("")
  val status: Property[String]    = Property("")

  override def compose(): Unit = DslLayer.render(this) {
    node.setSpacing(8.0)
    node.setPadding(new Insets(12.0))
    Label.label(
      "Ember on JavaFX: the editor as a form control of Scala EE UI, with Markdown as its value."
    )()

    form = fxForm(article) {
      editor = FxEditor.editor("body") {
        basePlugin(); headingPlugin(); listPlugin(); linkPlugin(); imagePlugin(); codePlugin();
        tablePlugin()
        horizontalRulePlugin()
      }
    }
    javafx.scene.layout.VBox.setVgrow(form.node, Priority.ALWAYS)
    javafx.scene.layout.VBox.setVgrow(editor.node, Priority.ALWAYS)
    own(readOnly.observe(value => form.editableProperty.set(!value)))

    HBox.hbox {
      summon[HBox].node.setSpacing(8.0)
      Button.button("Submit") { onAction(_ => submit()) }
      CheckBox.checkBox("Read-only", readOnly) {}
      CheckBox.checkBox("Markdown source", editor.markdownModeProperty) {}
      Button.button("Load sample") { onAction(_ => article.body.set(DemoView.sample)) }
      Button.button("Clear") { onAction(_ => article.body.set("")) }
    }
    Label.label(status)()
    Label.label("Submitted Markdown:")()
    TextArea.textArea(submitted) {
      summon[TextArea].node.setEditable(false)
      summon[TextArea].node.setPrefRowCount(6)
    }
  }

  /** What an application does on submit: validate the form, and send the model's Markdown if it is
    * valid.
    */
  def submit(): Unit =
    if (form.validate()) {
      submitted.set(article.body.get)
      status.set(s"Submitted ${article.body.get.length} characters of Markdown.")
    } else {
      submitted.set("")
      status.set(s"Not submitted: ${editor.messages.get.mkString(" ")}")
    }
}

object DemoView {

  val sample: String =
    """# Ember on JavaFX
      |
      |This is the **same editor** as in the browser, on *JavaFX*: the document, the commands and the
      |Markdown are Ember's, the window is Scala EE UI's. Try the toolbar, the keyboard and an
      |[input method](https://en.wikipedia.org/wiki/Input_method).
      |
      |## Lists
      |
      |- Bold with Ctrl+B, italic with Ctrl+I
      |- Undo with Ctrl+Z, redo with Ctrl+Y
      |  - Ctrl+] indents in a list, Ctrl+[ outdents; Tab leaves the editor
      |
      |1. Select a word
      |2. Press *Link* in the toolbar
      |
      |> A quote: the toolbar's quote button takes it back.
      |
      |```scala
      |val markdown = article.body.get
      |```
      |
      || Module | Platform |
      || --- | --- |
      || ember-fx-control | JavaFX |
      || ember-control | Browser |
      |""".stripMargin
}
