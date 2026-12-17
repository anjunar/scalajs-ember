package ember.editor.fxdemo

import com.anjunar.scalaee.ui.dsl.DslLayer
import com.anjunar.scalaee.ui.javafx.control.text.Label
import com.anjunar.scalaee.ui.javafx.layout.VBox
import ember.editor.actions.{ActionText, DocumentViewOption}
import ember.editor.demo.word.WordSample
import ember.editor.fxdocumentcontrol.{FxDocumentEditor, FxDocumentEditorOptions}
import ember.editor.fxpage.FxPageViews
import ember.editor.fxreview.FxReview
import ember.editor.pageactions.{HeaderFooterActions, MailingsActions, PageActions, ReferenceActions}
import javafx.geometry.Insets
import javafx.scene.layout.Priority

/** The Word editor of WL2 to WL5 (D-WL123): `FxDocumentEditor` with pages over the demos' sample
  * document, its toolbar in German. Spelling knows the sample's two typos only, as the demo ships
  * no dictionary (`ember-fx-spelling` reads Hunspell's).
  */
final class WordView extends VBox {

  /** The editor, for the demo's test. */
  var editor: FxDocumentEditor = null

  override def compose(): Unit = DslLayer.render(this) {
    node.setSpacing(8.0)
    node.setPadding(new Insets(12.0))
    Label.label(
      "Der Word-Editor: Formatvorlagen, Nummerierung, Tabellen, Suchen (Strg+F, Strg+H), " +
        "Rechtschreibung und Seiten. Die Statusleiste schaltet zwischen Seiten- und Fließansicht."
    )()
    editor = FxDocumentEditor.documentEditor(
      Some(WordSample.json.fold(error => throw new IllegalStateException(error), identity)),
      WordView.options
    )()
    javafx.scene.layout.VBox.setVgrow(editor.node, Priority.ALWAYS)
  }
}

object WordView {

  /** German actions, the page view first, the page module's actions and the review's (WL8), the
    * typo checker.
    */
  val options: FxDocumentEditorOptions = FxDocumentEditorOptions(
    text = ActionText.German,
    view = DocumentViewOption.Page,
    pages = Some(FxPageViews.pages()),
    profile = WordSample.editorProfile,
    additions =
      Vector(PageActions, HeaderFooterActions, ReferenceActions, MailingsActions, new FxReview()),
    spelling = Some(WordSample.spelling)
  )
}
