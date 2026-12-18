package ember.editor.fxdemo

import com.anjunar.scalaee.ui.component.Runtime
import com.anjunar.scalaee.ui.dsl.DslLayer
import com.anjunar.scalaee.ui.javafx.layout.VBox
import ember.editor.actions.{ActionText, DocumentViewOption, RibbonOptions}
import ember.editor.demo.word.{WordFile, WordSample}
import ember.editor.fxdocumentcontrol.{FxDocumentEditor, FxDocumentEditorOptions}
import ember.editor.fxhandles.FxHandles
import ember.editor.fxpage.{FxPageOptions, FxPageViews}
import ember.editor.fxreview.FxReview
import ember.editor.fxribbon.FxEditorRibbon
import ember.editor.pageactions.{HeaderFooterActions, MailingsActions, PageActions, ReferenceActions}
import ember.editor.reviewactions.{CompareAddition, DocumentVersions, ProtectAddition}
import ember.editor.ribbon.RibbonState
import ember.editor.toolbar.ToolbarFailure
import ember.editor.autocorrect.AutoCorrectAddition
import ember.editor.templates.TemplateAddition
import javafx.application.Platform
import javafx.scene.layout.Priority
import javafx.scene.paint.Color
import javafx.stage.FileChooser

import java.io.{File, IOException}
import java.nio.file.Files
import scala.concurrent.ExecutionContext
import scala.util.{Failure, Success}

/** The Word editor (D-WL123): `FxDocumentEditor` with pages over the demos' sample document, under
  * the ribbon, in German. Its File tab opens and saves DOCX files. Spelling knows the sample's two
  * typos only, as the demo ships no dictionary (`ember-fx-spelling` reads Hunspell's).
  */
final class WordView extends VBox {

  /** The editor, for the demo's test; another one after a file was opened. */
  var editor: FxDocumentEditor = null

  private var place: VBox = null

  // A session lives on the JavaFX thread, and so does what becomes of a file.
  private given ExecutionContext = ExecutionContext.fromExecutor(run =>
    if Platform.isFxApplicationThread then run.run() else Platform.runLater(run)
  )

  private val file = WordFile.addition(() => askToOpen(), () => askToSave())

  override def compose(): Unit = {
    DslLayer.render(this) {
      node.getStylesheets.add(getClass.getResource("word.css").toExternalForm)
      place = VBox.vbox()
      javafx.scene.layout.VBox.setVgrow(place.node, Priority.ALWAYS)
    }
    mount(
      WordSample
        .json(WordPictures.sample, WordPictures.media)
        .fold(error => throw new IllegalStateException(error), identity)
    )
  }

  // Another document is another editor: a session keeps the document it began with.
  private def mount(json: String): Unit = {
    if (editor != null) Runtime.unmount(editor)
    val options = WordView.options
    DslLayer.renderInto(place) {
      editor = FxDocumentEditor.documentEditor(
        Some(json),
        // The File tab first: the templates then stand before its groups and the options after them.
        options.copy(additions = file +: options.additions)
      )()
    }
    javafx.scene.layout.VBox.setVgrow(editor.node, Priority.ALWAYS)
  }

  private def say(message: String): Unit = editor.shell.report(ToolbarFailure(message))

  private def ask(title: String, show: FileChooser => File)(use: File => Unit): Unit = {
    val dialog = new FileChooser()
    dialog.setTitle(title)
    dialog.getExtensionFilters.add(new FileChooser.ExtensionFilter("Word-Dokumente", "*.docx"))
    Option(show(dialog)).foreach(use)
  }

  private def askToOpen(): Unit =
    ask("DOCX öffnen", _.showOpenDialog(node.getScene.getWindow))(open)

  private def askToSave(): Unit =
    ask(
      "Als DOCX speichern",
      dialog =>
        dialog.setInitialFileName("Ember-Dokument.docx")
        dialog.showSaveDialog(node.getScene.getWindow)
    )(save)

  /** Shows a DOCX file in the editor's place, or says why not. */
  def open(file: File): Unit =
    try
      WordFile
        .read(Files.readAllBytes(file.toPath), WordView.profile, WordPictures.store)
        .onComplete {
          case Success(Right(json)) =>
            mount(json)
            Platform.runLater(() => editor.focus())
          case Success(Left(error)) => say(error)
          case Failure(error)       => say(error.getMessage)
        }
    catch { case error: IOException => say(error.getMessage) }

  /** Writes the document as a DOCX file, or says why not. */
  def save(file: File): Unit =
    WordFile.write(editor.session.document, WordPictures.store).onComplete {
      case Success(Right(bytes)) =>
        try
          Files.write(file.toPath, bytes)
          say(s"Gespeichert: ${file.getPath}")
        catch { case error: IOException => say(error.getMessage) }
      case Success(Left(error)) => say(error)
      case Failure(error)       => say(error.getMessage)
    }
}

object WordView {

  /** German actions in a ribbon (docs/RIBBON-PLAN.md), the page view first, the page module's
    * actions, the review's (WL8), Compare with the document as opened, Restrict Editing, the
    * AutoCorrect options and the template gallery (WL10), the typo checker. The view adds its File
    * tab.
    */
  val options: FxDocumentEditorOptions = FxDocumentEditorOptions(
    text = ActionText.German,
    view = DocumentViewOption.Page,
    pages = Some(FxPageViews.pages(FxPageOptions(desk = Color.web("#d9d9d9")))),
    profile = WordFile.profile(WordPictures.media),
    additions = Vector(
      PageActions,
      HeaderFooterActions,
      ReferenceActions,
      MailingsActions,
      new FxReview(),
      new CompareAddition(DocumentVersions.asOpened()),
      new ProtectAddition(),
      new AutoCorrectAddition(WordSample.autoCorrect),
      new TemplateAddition(),
      // The handles of pictures and tables, and their context menus (WL11).
      new FxHandles(),
      FxEditorRibbon.addition(
        // The File tab stands first, and one starts writing on the next, as in Word.
        RibbonOptions()
          .withIcons(WordFile.icons)
          .withPictures(WordPictures.chosen)
          .withState(new RibbonState(tab = Some("home")))
      )
    ),
    spelling = Some(WordSample.spelling)
  )

  /** The profile the editor has with its pages: what a file is read for. */
  private def profile = options.pages.get.profile(options.profile)
}
