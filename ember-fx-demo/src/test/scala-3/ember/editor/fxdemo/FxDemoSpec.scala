package ember.editor.fxdemo

import com.anjunar.scalaee.ui.component.Runtime
import com.anjunar.scalaee.ui.javafx.component.FxRuntime
import ember.editor.core.TextNode
import ember.editor.demo.word.WordSample
import ember.editor.field.{FieldNode, TocNode}
import ember.editor.image.ImageNode
import ember.editor.note.NoteNode
import ember.editor.actions.ActionText
import ember.editor.review.{CommentNode, ReviewCommands, ReviewOverview}
import ember.editor.reviewactions.{CompareActions, DocumentVersion, DocumentVersions}
import ember.editor.richtext.RichText
import ember.editor.section.{HeaderFooterNode, SectionNode, TextBoxNode}
import ember.editor.fxribbon.FxEditorRibbon
import ember.editor.fxtestkit.FxTestRuntime
import javafx.scene.control.{ButtonBase, ToggleButton}
import javafx.scene.{Node, Parent}
import javafx.stage.Stage
import org.scalatest.funsuite.AnyFunSuite

import java.net.URI
import java.nio.file.{Files, Paths}
import scala.jdk.CollectionConverters.*

/** The demo in a window: the Word editor's tab with the sample on pages (D-WL123) under the ribbon
  * (docs/RIBBON-PLAN.md), and the Markdown form, which shows its sample, submits it, refuses an
  * empty body and switches modes.
  */
final class FxDemoSpec extends AnyFunSuite:

  private def fx[A](body: => A): A = FxTestRuntime.runOnFxAndWait()(body)

  private def nodes(node: Node): Vector[Node] = node match
    case parent: Parent => node +: parent.getChildrenUnmodifiable.asScala.toVector.flatMap(nodes)
    case _              => Vector(node)

  /** The ribbon's button that runs an item, if the selected tab shows one. */
  private def button(ribbon: FxEditorRibbon, id: String): Option[ButtonBase] = fx(
    nodes(ribbon.node).collectFirst {
      case button: ButtonBase if button.getProperties.get(FxEditorRibbon.CommandKey) == id => button
    }
  )

  private def press(ribbon: FxEditorRibbon, id: String): Unit =
    val found = button(ribbon, id)
    assert(found.isDefined, id)
    fx(found.get.fire())

  test(
    "the demo shows the sample, submits it, refuses an empty body and switches to read-only and the source"
  ) {
    var stage: Stage                                             = null
    var root: com.anjunar.scalaee.ui.component.AbstractComponent = null
    // Built on the FX thread: without a display the toolkit cancels the test before any node exists.
    val view = fx(new DemoView(new Article()))
    try
      fx {
        stage = new Stage()
        root = FxRuntime.mountRootStage(stage, "Ember on JavaFX", 960, 760)(view)
      }
      val text = fx(view.editor.editorSession.get.document.inDocumentOrder.collect {
        case t: TextNode => t.text
      }.mkString)
      assert(text.startsWith("Ember on JavaFX"))
      assert(fx(view.editor.toolbar.get.buttons.map(_._1)).contains("table-insert"))
      fx(view.submit())
      assert(view.submitted.get == DemoView.sample)
      assert(view.status.get.startsWith("Submitted"))
      fx(view.article.body.set(""))
      fx(view.submit())
      assert(view.submitted.get == "")
      assert(view.status.get == "Not submitted: Write something first.")
      fx(view.readOnly.set(true))
      assert(fx(view.editor.toolbar.get.node.isVisible) == false)
      fx(view.readOnly.set(false))
      fx(view.editor.markdownModeProperty.set(true))
      assert(fx(view.editor.sourceView).isDefined)
    finally fx { if root != null then Runtime.unmount(root); if stage != null then stage.close() }
  }

  test(
    "the window opens on the Word editor with the sample on pages, which the flow view keeps (D-WL123)"
  ) {
    var stage: Stage                                             = null
    var root: com.anjunar.scalaee.ui.component.AbstractComponent = null
    val window                                                   = fx(new DemoWindow)
    try
      fx {
        stage = new Stage()
        root = FxRuntime.mountRootStage(stage, "Ember on JavaFX", 1280, 900)(window)
      }
      val editor = fx(window.word.editor)
      val text   = fx(editor.session.document.inDocumentOrder.collect { case t: TextNode =>
        t.text
      }.mkString)
      assert(text.startsWith("Ember Word-Editor"))
      // WL6 to WL9 in the sample, each at least once; the picture is the demo's own PNG file.
      val nodes = fx {
        val document = editor.session.document
        (document.inDocumentOrder ++ document.inHeadOrder).toVector
      }
      assert(nodes.exists(_.isInstanceOf[HeaderFooterNode]))
      assert(nodes.exists(_.isInstanceOf[TocNode]))
      assert(nodes.exists(_.isInstanceOf[NoteNode]))
      assert(nodes.exists(_.isInstanceOf[FieldNode]))
      assert(nodes.exists(_.isInstanceOf[CommentNode]))
      assert(nodes.exists(_.isInstanceOf[TextBoxNode]))
      assert(nodes.exists(_.isInstanceOf[SectionNode]))
      val picture = nodes.collectFirst { case image: ImageNode => image.source.src.value }
      assert(picture.exists(_.startsWith("file:")), s"picture: $picture")
      assert(Files.size(Paths.get(URI.create(picture.get))) > 0)
      val pages = fx(editor.pages.map(_.pageCount))
      assert(pages.exists(_ >= 3), s"pages: $pages")
      val json = fx(editor.json)
      // Bound first: ScalaTest's assert would evaluate the argument of `fx` off the FX thread.
      // `showPages` answers whether the editor shows pages afterwards.
      val onFlow   = fx(editor.showPages(false))
      val onPages  = fx(editor.showPages(true))
      val jsonBack = fx(editor.json)
      assert(!onFlow && onPages)
      assert(jsonBack == json)
      // The demo ships no dictionary: its checker knows the sample's two typos.
      assert(WordSample.spelling.check("Rechtschriebung", Some("de-DE")).contains(false))
      assert(WordSample.spelling.check("Rechtschreibung", Some("de-DE")).contains(true))
      assert(
        WordSample.spelling.suggest("Dokumnet", Some("de-DE"), 8).headOption.contains("Dokument")
      )
      // Compare (WL10) on the sample, with all it holds. Its tracked changes are accepted first, as
      // Word asks; then a word typed at the start shows as the one change, nothing is left
      // untracked, accepting gives the edited text.
      // The ribbon has the command, on its Review tab, and opens its dialog; there is no toolbar.
      assert(fx(editor.toolbar) == null)
      val ribbon = fx(FxEditorRibbon.of(editor).get)
      fx(ribbon.select("review"))
      fx(FxTestRuntime.forceCssAndLayout(stage.getScene.getRoot))
      press(ribbon, "compare-documents")
      val dialog = fx(editor.openDialog)
      assert(dialog.isDefined)
      fx(dialog.get.cancelNow())
      fx(editor.session.dispatch(ReviewCommands.AcceptAll, ()))
      val opened  = fx(editor.session.document)
      val actions = fx(
        new CompareActions(
          editor.session,
          DocumentVersions.of(DocumentVersion("sample", "Beispiel", () => Right(opened))),
          () => CompareActions.DefaultAuthor,
          ActionText.German
        )
      )
      val typed = fx {
        editor.session.update(_.select(RichText.caretAtStart(opened).get): Unit)
        editor.session.dispatch(RichText.InsertText, "Neu: ")
        editor.session.document.inDocumentOrder.collect { case t: TextNode => t.text }.mkString
      }
      val compared = fx(actions.compare("sample", "current", "Prüfer"))
      assert(compared == Right(()), compared)
      assert(fx(actions.untracked).isEmpty, fx(actions.untracked))
      val found = fx(ReviewOverview.of(editor.session.document).changes)
      assert(found.map(_.text) == Vector("Neu: "), found)
      fx(editor.session.dispatch(ReviewCommands.AcceptAll, ()))
      val accepted = fx(editor.session.document.inDocumentOrder.collect { case t: TextNode =>
        t.text
      }.mkString)
      assert(accepted == typed)
      val before = fx(window.markdown)
      assert(before == null)
      fx(window.tabs.node.getSelectionModel.select(1))
      val markdown = fx(window.markdown)
      assert(markdown != null)
      val buttons = fx(markdown.editor.toolbar.get.buttons.map(_._1))
      assert(buttons.contains("table-insert"))
    finally fx { if root != null then Runtime.unmount(root); if stage != null then stage.close() }
  }

  test("the Word editor has only the ribbon, which reaches every command the toolbar had") {
    var stage: Stage                                             = null
    var root: com.anjunar.scalaee.ui.component.AbstractComponent = null
    val window                                                   = fx(new DemoWindow)
    try
      fx {
        stage = new Stage()
        root = FxRuntime.mountRootStage(stage, "Ember on JavaFX", 1280, 900)(window)
      }
      val editor = fx(window.word.editor)
      val ribbon = fx(FxEditorRibbon.of(editor).get)
      val shown  = fx(nodes(window.word.node))
      assert(shown.exists(_ eq ribbon.node))
      assert(!shown.exists(_.getStyleClass.contains("ember-toolbar")))
      val tabs = fx(ribbon.model.strip.map(_.id))
      assert(
        tabs == Vector(
          "file",
          "home",
          "insert",
          "layout",
          "references",
          "mailings",
          "review",
          "view"
        )
      )
      assert(fx(ribbon.model.selected.map(_.id)).contains("home"))
      // The grid to pick rows and columns from stands for the toolbar's button.
      val reached = ribbon.model.ribbon.items
      val missing = editor.groups.flatMap(_.items).map(_.id).filterNot(reached)
      assert(missing == Vector("insert-table"))
      assert(reached("table-grid") && reached("open-docx") && reached("save-docx"))
      assert(reached("print"))
      fx(editor.session.update(_.select(RichText.caretAtStart(editor.session.document).get): Unit))
      press(ribbon, "bold")
      val on = button(ribbon, "bold").exists {
        case toggle: ToggleButton => fx(toggle.isSelected)
        case _                    => false
      }
      assert(on)
    finally fx { if root != null then Runtime.unmount(root); if stage != null then stage.close() }
  }

  test("the File tab writes the document as a DOCX file and opens one") {
    var stage: Stage                                             = null
    var root: com.anjunar.scalaee.ui.component.AbstractComponent = null
    val window                                                   = fx(new DemoWindow)
    val file = Files.createTempFile("ember-demo-", ".docx")
    try
      fx {
        stage = new Stage()
        root = FxRuntime.mountRootStage(stage, "Ember on JavaFX", 1280, 900)(window)
      }
      def words(): String = fx(
        window.word.editor.session.document.inDocumentOrder.collect { case t: TextNode =>
          t.text
        }.mkString
      )
      def pictures(): Int =
        fx(window.word.editor.session.document.inDocumentOrder.count(_.isInstanceOf[ImageNode]))
      val first = fx(window.word.editor)
      fx(first.session.update(_.select(RichText.caretAtStart(first.session.document).get): Unit))
      fx(first.session.dispatch(RichText.InsertText, "Gespeichert: "))
      val (text, images) = (words(), pictures())
      fx(window.word.save(file.toFile))
      assert(Files.size(file) > 10000)
      assert(fx(first.status).startsWith("Gespeichert"), fx(first.status))
      fx(window.word.open(file.toFile))
      val second = fx(window.word.editor)
      assert(second ne first, fx(first.status))
      assert(fx(first.isDisposed))
      assert(words().startsWith("Gespeichert: Ember Word-Editor"))
      assert(pictures() == images)
      assert(words().length > text.length * 0.9)
      assert(fx(FxEditorRibbon.of(second)).isDefined)
      // No DOCX file: the editor stays and says why.
      Files.writeString(file, "kein Word-Dokument")
      fx(window.word.open(file.toFile))
      assert(fx(window.word.editor) eq second)
      assert(fx(second.status).startsWith("Keine lesbare DOCX-Datei"), fx(second.status))
    finally
      fx { if root != null then Runtime.unmount(root); if stage != null then stage.close() }
      Files.deleteIfExists(file)
  }
