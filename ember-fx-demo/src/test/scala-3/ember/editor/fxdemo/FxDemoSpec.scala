package ember.editor.fxdemo

import com.anjunar.scalaee.ui.component.Runtime
import com.anjunar.scalaee.ui.javafx.component.FxRuntime
import ember.editor.core.{NodeSelection, Point, RangeSelection, TextNode}
import ember.editor.demo.word.WordSample
import ember.editor.field.{FieldNode, TocNode}
import ember.editor.image.ImageNode
import ember.editor.link.LinkNode
import ember.editor.note.NoteNode
import ember.editor.actions.ActionText
import ember.editor.review.{CommentNode, ReviewCommands, ReviewOverview}
import ember.editor.reviewactions.{CompareActions, DocumentVersion, DocumentVersions}
import ember.editor.richtext.{Flow, RichText}
import ember.editor.section.{HeaderFooterNode, SectionNode, TextBoxNode}
import ember.editor.table.TableCellNode
import ember.editor.fxribbon.FxEditorRibbon
import ember.editor.fxtestkit.FxTestRuntime
import ember.editor.history.HistoryCommands
import ember.editor.format.{FontFamily, FontName, StyleId, StyleSheet}
import ember.editor.toolbar.FormOption
import javafx.event.Event
import javafx.scene.control.{ButtonBase, ToggleButton}
import javafx.scene.input.{KeyCode, KeyEvent}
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
      // Autocorrect (WL10) as JavaFX types: keys at the start, German quotes, the demo's own entry and
      // a symbol; undo right after a correction takes back that correction alone. Its options are on
      // the ribbon's File tab, Restrict Editing on Review.
      def show(tab: String): Unit =
        fx(ribbon.select(tab))
        fx(FxTestRuntime.forceCssAndLayout(stage.getScene.getRoot))
      show("file")
      assert(button(ribbon, "autocorrect-options").isDefined)
      show("review")
      assert(button(ribbon, "restrict-editing").isDefined)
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
      // The template gallery (WL10), on the File tab: the minutes' styles on the sample, then a
      // letter from New from Template; undo takes each back.
      show("file")
      assert(button(ribbon, "new-from-template").isDefined)
      // The styles open as a gallery: a cell for each template.
      val styles = fx(FxDemoSpec.this.nodes(ribbon.node).collectFirst {
        case opener: ButtonBase
            if opener.getProperties.get(FxEditorRibbon.MenuKey) == "template-styles" =>
          opener
      })
      assert(styles.isDefined)
      fx(styles.get.fire())
      def styleSets = fx(
        javafx.stage.Window.getWindows.asScala.toVector
          .collect { case popup: javafx.stage.PopupWindow if popup.isShowing => popup }
          .flatMap(popup => FxDemoSpec.this.nodes(popup.getScene.getRoot))
          .collect {
            case cell: ButtonBase if cell.getProperties.containsKey(FxEditorRibbon.ValueKey) => cell
          }
      )
      assert(styleSets.size == 4, styleSets)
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
      fx(styleSets(3).fire())
      assert(titleFont == arial, titleFont)
      assert(styleSets.isEmpty)
      fx(editor.session.dispatch(HistoryCommands.Undo, ()))
      assert(titleFont != arial, titleFont)
      press(ribbon, "new-from-template")
      val newDialog = fx(editor.openDialog.get)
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
      // Every item has its place, WL10's and WL11's among them: nothing is reported, and no tab More
      // is needed. The handles' five commands are where D-RB66 puts them.
      assert(fx(ribbon.model.ribbon.reports).isEmpty)
      def items(tab: String, group: String): Vector[String] =
        fx(ribbon.model.ribbon.tab(tab).get.groups.find(_.id == group).get.items)
      assert(items("picture", "picture-size").head == "image-crop")
      assert(
        items("picture", "picture-arrange").endsWith(
          Vector("image-rotate-right", "image-rotate-left")
        )
      )
      assert(items("picture", "picture-adjust") == Vector("replace-picture", "image-reset-size"))
      assert(items("table", "table-props") == Vector("table-select", "table-properties"))
      // The File tab: the templates, the demo's own groups, the options.
      assert(
        fx(ribbon.model.ribbon.tab("file").get.groups.map(_.id)) ==
          Vector("templates", "document", "output", "options")
      )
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

  test("the mail composer writes under one line of the mail ribbon, with a chip for its table") {
    var stage: Stage                                             = null
    var root: com.anjunar.scalaee.ui.component.AbstractComponent = null
    val window                                                   = fx(new DemoWindow)
    try
      fx {
        stage = new Stage()
        root = FxRuntime.mountRootStage(stage, "Ember on JavaFX", 1280, 900)(window)
      }
      // The mail tab builds its view when it is first shown.
      assert(fx(window.mail) == null)
      fx(window.tabs.node.getSelectionModel.select(2))
      val mail = fx(window.mail)
      assert(mail != null)
      val editor         = fx(mail.editor)
      val ribbon         = fx(FxEditorRibbon.of(editor).get)
      def settle(): Unit = fx(FxTestRuntime.forceCssAndLayout(stage.getScene.getRoot))
      settle()
      val text = fx(editor.session.document.inDocumentOrder.collect { case t: TextNode =>
        t.text
      }.mkString)
      assert(text.startsWith("Hallo Anna,"), text.take(40))
      // One tab: no strip and nothing on a tab More; a line no higher than a toolbar's row (6.4).
      assert(fx(ribbon.model.strip.map(_.id)) == Vector("mail"))
      assert(fx(ribbon.model.ribbon.reports).isEmpty)
      assert(!fx(nodes(ribbon.node)).exists {
        case tab: ButtonBase => tab.getProperties.containsKey(FxEditorRibbon.TabKey)
        case _               => false
      })
      val size = javafx.scene.text.Font.getDefault.getSize
      val unit = if size < 14 then 1.0 else size / 12
      assert(fx(ribbon.node.getLayoutBounds.getHeight) == 44 * unit)
      for id <- Vector("bold", "italic", "underline", "bullets", "numbering") do
        assert(button(ribbon, id).isDefined, id)
      // Bold from the line, at the caret.
      fx {
        val document = editor.session.document
        val first    = document.inDocumentOrder.collectFirst { case t: TextNode => t.id }.get
        editor.session.update(_.select(RangeSelection.caret(Point.textAfter(first, 5))): Unit)
      }
      press(ribbon, "bold")
      settle()
      assert(fx(button(ribbon, "bold").get.asInstanceOf[ToggleButton].isSelected))
      // In the table the line gets the table's chip, and keeps its height.
      def chips = fx(
        nodes(ribbon.node).flatMap(node =>
          Option(node.getProperties.get(FxEditorRibbon.ChipKey)).map(_.toString)
        )
      )
      assert(chips.isEmpty)
      fx {
        val document = editor.session.document
        val cell = document.inDocumentOrder.collectFirst { case cell: TableCellNode => cell.id }.get
        val caret = Flow.firstCaret(document, document.childrenOf(cell).head).get
        editor.session.update(_.select(RangeSelection.caret(caret)): Unit)
      }
      settle()
      assert(chips == Vector("table"))
      assert(fx(ribbon.model.chips.map(_.id)) == Vector("table"))
      assert(fx(ribbon.node.getLayoutBounds.getHeight) == 44 * unit)
    finally fx { if root != null then Runtime.unmount(root); if stage != null then stage.close() }
  }

  test(
    "the sample's table, picture and header have their tabs, and the ribbon's dialogs change it"
  ) {
    var stage: Stage                                             = null
    var root: com.anjunar.scalaee.ui.component.AbstractComponent = null
    val window                                                   = fx(new DemoWindow)
    try
      fx {
        stage = new Stage()
        root = FxRuntime.mountRootStage(stage, "Ember on JavaFX", 1280, 900)(window)
      }
      val editor            = fx(window.word.editor)
      val ribbon            = fx(FxEditorRibbon.of(editor).get)
      def settle(): Unit    = fx(FxTestRuntime.forceCssAndLayout(stage.getScene.getRoot))
      def strip             = fx(ribbon.model.strip.map(_.id))
      def selected          = fx(ribbon.model.selected.map(_.id))
      def show(tab: String) =
        fx(ribbon.select(tab))
        settle()
      def dialog =
        settle()
        fx(editor.openDialog).getOrElse(fail("no dialog"))
      // The caret in the sample's table: its tab comes, and Home stays the one to work in.
      fx {
        val document = editor.session.document
        val cell = document.inDocumentOrder.collectFirst { case cell: TableCellNode => cell.id }.get
        val caret = Flow.firstCaret(document, document.childrenOf(cell).head).get
        editor.session.update(_.select(RangeSelection.caret(caret)): Unit)
      }
      settle()
      assert(strip.lastOption.contains("table") && selected.contains("home"))
      show("table")
      press(ribbon, "table-properties")
      assert(fx(dialog.title) == "Tabelleneigenschaften")
      fx {
        val place = dialog
          .control("table-place")
          .get
          .asInstanceOf[javafx.scene.control.ComboBox[FormOption]]
        place.setValue(place.getItems.asScala.find(_.value == "center").get)
        dialog.applyNow()
      }
      settle()
      assert(fx(editor.openDialog).isEmpty)
      press(ribbon, "table-properties")
      assert(fx(dialog.values("table-place")) == "center")
      fx(dialog.cancelNow())
      // The picture: selected, it has its tab; its alternative text is a dialog of the ribbon.
      def picture =
        fx(editor.session.document.inDocumentOrder.collectFirst { case image: ImageNode =>
          image
        }.get)
      fx(editor.session.update(_.select(NodeSelection(Set(picture.id))): Unit))
      settle()
      assert(strip.lastOption.contains("picture"))
      show("picture")
      press(ribbon, "alt-text")
      assert(fx(dialog.title) == "Alternativtext")
      fx {
        dialog
          .control("picture-alt")
          .get
          .asInstanceOf[javafx.scene.control.TextArea]
          .setText("Eine Landschaft am Abend")
        dialog.applyNow()
      }
      settle()
      assert(picture.alt == "Eine Landschaft am Abend")
      // The header: Insert's button goes into it and selects its tab; its own button goes back to the
      // body and to Insert.
      fx(editor.session.update(_.select(RichText.caretAtStart(editor.session.document).get): Unit))
      show("insert")
      press(ribbon, "header")
      settle()
      assert(selected.contains("header-footer") && strip.lastOption.contains("header-footer"))
      press(ribbon, "close-header-footer")
      settle()
      assert(selected.contains("insert") && !strip.contains("header-footer"))
      // A link by its dialog, at the caret.
      press(ribbon, "link")
      assert(fx(dialog.title) == "Link einfügen")
      fx {
        def field(key: String) =
          dialog.control(key).get.asInstanceOf[javafx.scene.control.TextField]
        field("link-address").setText("www.example.org")
        field("link-text").setText("Beispiel")
        dialog.applyNow()
      }
      settle()
      val links = fx {
        val document = editor.session.document
        document.inDocumentOrder.collect { case link: LinkNode =>
          link.url.value -> link.children
            .flatMap(document.node)
            .collect { case run: TextNode =>
              run.text
            }
            .mkString
        }.toVector
      }
      assert(links.contains("https://www.example.org" -> "Beispiel"), links)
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
