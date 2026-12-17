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
import ember.editor.fxtestkit.FxTestRuntime
import ember.editor.history.HistoryCommands
import ember.editor.format.{FontFamily, FontName, StyleId, StyleSheet}
import ember.editor.toolbar.FormOption
import javafx.event.Event
import javafx.scene.input.{KeyCode, KeyEvent}
import javafx.stage.Stage
import org.scalatest.funsuite.AnyFunSuite

import java.net.URI
import java.nio.file.{Files, Paths}

/** The demo in a window: the Word editor's tab with the sample on pages (D-WL123), and the Markdown
  * form, which shows its sample, submits it, refuses an empty body and switches modes.
  */
final class FxDemoSpec extends AnyFunSuite:

  private def fx[A](body: => A): A = FxTestRuntime.runOnFxAndWait()(body)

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
      assert(fx(editor.toolbar.buttons.map(_._1)).contains("compare-documents"))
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
      // Autocorrect (WL10) as JavaFX types: keys at the start, German quotes, the demo's own entry and
      // a symbol; undo right after a correction takes back that correction alone.
      assert(fx(editor.toolbar.buttons.map(_._1)).contains("autocorrect-options"))
      assert(fx(editor.toolbar.buttons.map(_._1)).contains("restrict-editing"))
      fx(editor.session.update(_.select(RichText.caretAtStart(editor.session.document).get): Unit))
      "udn \"so\" (c) dsa ".foreach { character =>
        fx(
          Event.fireEvent(
            editor.editor.view.content,
            new KeyEvent(
              KeyEvent.KEY_TYPED,
              character.toString,
              "",
              KeyCode.UNDEFINED,
              false,
              false,
              false,
              false
            )
          )
        )
      }
      def start = fx(editor.session.document.inDocumentOrder.collect { case t: TextNode =>
        t.text
      }.mkString)
      assert(start.startsWith("Und „so“ © das Neu: "), start.take(40))
      fx(editor.session.dispatch(HistoryCommands.Undo, ()))
      assert(start.startsWith("Und „so“ © dsa Neu: "), start.take(40))
      // The template gallery (WL10): the minutes' styles on the sample, then a letter from New from
      // Template; undo takes each back.
      assert(fx(editor.toolbar.buttons.map(_._1)).contains("new-from-template"))
      val styleSets =
        fx(
          editor.toolbar
            .field("template-styles")
            .get
            .asInstanceOf[javafx.scene.control.ComboBox[Any]]
        )
      assert(fx(styleSets.getItems.size) == 4)
      def titleFont = fx(
        StyleSheet
          .of(editor.session.document)
          .style(StyleId("Title"))
          .get
          .format
          .marks
          .get(FontFamily.markId)
      )
      val arial = Some(FontFamily(FontName("Arial")))
      fx(styleSets.getSelectionModel.select(3))
      assert(titleFont == arial, titleFont)
      fx(editor.session.dispatch(HistoryCommands.Undo, ()))
      assert(titleFont != arial, titleFont)
      fx(editor.toolbar.button("new-from-template").get.fire())
      val newDialog = fx(editor.toolbar.openDialog.get)
      assert(fx(newDialog.title) == "Neu aus Vorlage")
      fx {
        val choice =
          newDialog.control("template").get.asInstanceOf[javafx.scene.control.ComboBox[FormOption]]
        choice.setValue(choice.getItems.toArray.collectFirst {
          case option: FormOption if option.value == "letter" => option
        }.get)
        newDialog.applyNow()
      }
      def texts = fx(editor.session.document.inDocumentOrder.collect { case t: TextNode =>
        t.text
      }.toVector)
      assert(texts.contains("[Betreff]"), texts.take(5))
      fx(editor.session.dispatch(HistoryCommands.Undo, ()))
      assert(!texts.contains("[Betreff]"))
      val before = fx(window.markdown)
      assert(before == null)
      fx(window.tabs.node.getSelectionModel.select(1))
      val markdown = fx(window.markdown)
      assert(markdown != null)
      val buttons = fx(markdown.editor.toolbar.get.buttons.map(_._1))
      assert(buttons.contains("table-insert"))
    finally fx { if root != null then Runtime.unmount(root); if stage != null then stage.close() }
  }
