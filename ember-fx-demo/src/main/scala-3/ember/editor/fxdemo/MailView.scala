package ember.editor.fxdemo

import com.anjunar.scalaee.ui.dsl.DslLayer
import com.anjunar.scalaee.ui.javafx.layout.VBox
import ember.editor.actions.{ActionText, DocumentRibbon, DocumentViewOption, RibbonOptions}
import ember.editor.demo.mail.MailSample
import ember.editor.fxdocumentcontrol.{FxDocumentEditor, FxDocumentEditorOptions}
import ember.editor.fxribbon.FxEditorRibbon
import ember.editor.icons.EmberIcons
import javafx.geometry.Insets
import javafx.scene.control.Label
import javafx.scene.layout.{GridPane, Priority}

/** The mail composer (RB4, docs/RIBBON-PLAN.md 6.4): `FxDocumentEditor` without pages, the Word
  * profile's formatting, under the mail ribbon of one tab, which is one line with no tab strip. The
  * message is the browser demo's (`MailSample`).
  */
final class MailView extends VBox {

  /** The editor, for the demo's test. */
  var editor: FxDocumentEditor = null

  override def compose(): Unit =
    DslLayer.render(this) {
      node.getStylesheets.add(getClass.getResource("mail.css").toExternalForm)
      node.getStyleClass.add("ember-fx-demo-mail")
      // Whom it is for and what it is about, above the message.
      val fields = new GridPane()
      fields.getStyleClass.add("ember-fx-demo-mail-fields")
      fields.setPadding(new Insets(6, 12, 6, 12))
      fields.setHgap(16)
      fields.setVgap(4)
      Vector("An" -> MailSample.to, "Betreff" -> MailSample.subject).zipWithIndex.foreach {
        case ((label, value), row) =>
          val name = new Label(label)
          name.getStyleClass.add("ember-fx-demo-mail-label")
          fields.addRow(row, name, new Label(value))
      }
      node.getChildren.add(fields)
      editor = FxDocumentEditor.documentEditor(
        Some(MailSample.json.fold(error => throw new IllegalStateException(error), identity)),
        MailView.options
      )()
      javafx.scene.layout.VBox.setVgrow(editor.node, Priority.ALWAYS)
    }
}

object MailView {

  /** German actions under the mail ribbon (6.4), the text alone without pages. */
  val options: FxDocumentEditorOptions = FxDocumentEditorOptions(
    text = ActionText.German,
    view = DocumentViewOption.FlowOnly,
    profile = MailSample.profile,
    additions = Vector(
      FxEditorRibbon.addition(RibbonOptions().withBase(DocumentRibbon.mail).withIcons(EmberIcons))
    )
  )
}
