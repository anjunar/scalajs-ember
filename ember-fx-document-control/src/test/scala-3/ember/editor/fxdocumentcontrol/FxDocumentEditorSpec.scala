package ember.editor.fxdocumentcontrol

import com.anjunar.scalaee.ui.component.{AbstractComponent, Runtime}
import com.anjunar.scalaee.ui.javafx.component.FxRuntime
import com.anjunar.scalaee.ui.javafx.layout.VBox
import com.anjunar.scalaee.ui.javafx.stage.SceneComponent
import ember.editor.actions.*
import ember.editor.core.*
import ember.editor.format.*
import ember.editor.fxpage.FxPageViews
import ember.editor.pageactions.PageActions
import ember.editor.fx.FxPositionMap
import ember.editor.fxdocument.FxDocumentViews
import ember.editor.fxtestkit.FxTestRuntime
import ember.editor.section.{SectionCommands, SectionNode, SectionStart}
import ember.editor.fxtoolbar.FxEditorToolbar
import ember.editor.richtext.{Flow, RichText}
import ember.editor.toolbar.FormOption
import javafx.event.Event
import javafx.scene.control as jfxc
import javafx.scene.input.{KeyCode, KeyEvent, MouseButton, MouseEvent}
import javafx.scene.paint.Color
import javafx.scene.text.Text
import javafx.stage.Stage
import org.scalatest.funsuite.AnyFunSuite

/** The editor of the Word profile on JavaFX: the same actions as the browser's
  * (`document-editor.spec.mjs`), drawn by the JavaFX toolbar over the editable view.
  */
final class FxDocumentEditorSpec extends AnyFunSuite:

  private final class Fixture(
      json: Option[String] = None,
      spelling: Option[ember.editor.decoration.SpellChecker] = None,
      view: DocumentViewOption = DocumentViewOption.Flow,
      pages: Boolean = false
  ):
    var stage: Stage             = null
    var root: AbstractComponent  = null
    var editor: FxDocumentEditor = null

    fx {
      stage = new Stage()
      root = FxRuntime.mountRootStage(stage, "Document", 1100, 600, show = true)(new VBox)
      val box = root.children.head.asInstanceOf[SceneComponent].children.head.asInstanceOf[VBox]
      editor = FxDocumentEditor
        .create(
          json,
          FxDocumentEditorOptions(
            text = ActionText.German,
            spelling = spelling,
            view = view,
            pages = Option.when(pages)(FxPageViews.pages()),
            additions = if pages then Vector(PageActions) else Vector.empty
          )
        )
        .fold(error => throw new AssertionError(error), identity)
      Runtime.mount(editor, box)
    }
    settle()

    def fx[A](body: => A): A = FxTestRuntime.runOnFxAndWait()(body)

    def settle(): Unit = fx(FxTestRuntime.forceCssAndLayout(stage.getScene.getRoot))

    def session: EditorSession = editor.session

    def blocks: Vector[NodeId] = fx(session.document.childrenOf(session.document.rootId))

    def textOf(block: Int): String = fx {
      val document = session.document
      Flow
        .runs(document, blocks(block))
        .flatMap(document.node)
        .collect { case run: TextNode => run.text }
        .mkString
    }

    /** Selects characters `from` to `to` of a block, over its runs. */
    def select(block: Int, from: Int, to: Int): Unit = fx {
      val document = session.document
      val runs     = Flow
        .runs(document, blocks(block))
        .flatMap(document.node)
        .collect { case run: TextNode => run }
        .toVector
      def point(offset: Int): Point =
        var left = offset
        val run  = runs.find { run =>
          if left <= run.text.length then true
          else
            left -= run.text.length
            false
        }
        run.fold(Point.textBefore(runs.last.id, runs.last.text.length))(found =>
          Point.textBefore(found.id, left)
        )
      session.update(_.select(RangeSelection(point(from), point(to))): Unit): Unit
    }

    def typeText(text: String): Unit = fx(session.dispatch(RichText.InsertText, text)): Unit

    def key(code: KeyCode, shift: Boolean = false): Unit = fx {
      editor.focus()
      Event.fireEvent(
        editor.editor.view.content,
        new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, shift, false, false, false)
      )
    }

    def button(id: String, value: Option[String] = None): jfxc.ButtonBase = fx {
      editor.toolbar.buttons
        .collect { case (`id`, button) => button }
        .find(button => value.forall(_ == button.getProperties.get(FxEditorToolbar.ValueKey)))
        .getOrElse(throw new AssertionError(s"no button $id $value"))
    }

    def field[A](id: String): jfxc.ComboBox[A] =
      fx(editor.toolbar.field(id).get.asInstanceOf[jfxc.ComboBox[A]])

    def dispose(): Unit = fx {
      if root != null && !root.isDisposed then Runtime.unmount(root)
      stage.close()
    }

  private def withFixture(json: Option[String] = None)(body: Fixture => Unit): Unit =
    val fixture = Fixture(json)
    try body(fixture)
    finally fixture.dispose()

  test("The toolbar shows the groups of the Home tab with values, lists, buttons and dialogs"):
    withFixture() { f =>
      val ids = f.fx(f.editor.toolbar.buttons.map(_._1))
      assert(
        Seq("undo", "redo", "bold", "italic", "underline", "font-dialog", "paragraph-dialog")
          .forall(ids.contains)
      )
      assert(ids.count(_ == "alignment") == 4)
      Seq("font-family", "font-size", "style", "text-color", "highlight", "line-spacing").foreach(
        id => assert(f.fx(f.editor.toolbar.field(id)).nonEmpty, id)
      )
      f.select(0, 0, 0)
      f.settle()
      assert(f.fx(f.field[String]("font-size").getValue) == "11")
      assert(
        f.fx(Option(f.field[Any]("style").getValue).map(_.toString)).exists(_.contains("Normal"))
      )
      assert(f.fx(f.button("bold").getText) == "F")
    }

  test("Tab types a tab character, and bold comes from the toolbar"):
    withFixture() { f =>
      f.select(0, 0, 0)
      f.typeText("Name")
      f.key(KeyCode.TAB)
      f.typeText("Wert")
      assert(f.textOf(0) == "Name\tWert")
      f.select(0, 0, 9)
      f.fx(f.button("bold").fire())
      assert(f.fx(f.editor.actions.font.bold).contains(true))
      assert(f.fx(f.button("bold").asInstanceOf[jfxc.ToggleButton].isSelected))
    }

  test("The size box and the style gallery set what they show"):
    withFixture() { f =>
      f.select(0, 0, 0)
      f.typeText("Hello world")
      f.select(0, 0, 11)
      f.fx(f.field[String]("font-size").setValue("16"))
      assert(f.fx(f.editor.actions.font.size).contains(16.0))
      val gallery = f.field[Any]("style")
      val heading = f.fx(gallery.getItems.toArray.indexWhere(_.toString.contains("Heading 1")))
      assert(heading >= 0)
      f.fx(gallery.getSelectionModel.select(heading))
      assert(f.fx(f.editor.actions.blocks.map(_.style)) == Vector(Some(DefaultTemplate.heading(1))))
      f.fx(f.button("alignment", Some("1")).fire())
      assert(f.fx(f.editor.actions.paragraph.alignment).contains(Align.Center))
      assert(f.fx(f.button("alignment", Some("1")).asInstanceOf[jfxc.ToggleButton].isSelected))
    }

  test("The font dialog shows the selection and applies what was changed"):
    withFixture() { f =>
      f.select(0, 0, 0)
      f.typeText("Hello world")
      f.select(0, 0, 5)
      f.fx(f.button("font-dialog").fire())
      val dialog = f.fx(f.editor.toolbar.openDialog.get)
      assert(dialog.title == "Schriftart")
      assert(f.fx(dialog.values("style")) == "regular")
      assert(f.fx(dialog.values("size")) == "11")
      f.fx {
        val style = dialog.control("style").get.asInstanceOf[jfxc.ComboBox[FormOption]]
        style.setValue(style.getItems.toArray.collectFirst {
          case option: FormOption if option.value == "bold-italic" => option
        }.get)
        dialog.control("size").get.asInstanceOf[jfxc.ComboBox[String]].getEditor.setText("14")
        dialog.control("small-caps").get.asInstanceOf[jfxc.CheckBox].setSelected(true)
        dialog.applyNow()
      }
      assert(f.fx(f.editor.toolbar.openDialog).isEmpty)
      val font = f.fx(f.editor.actions.font)
      assert(font.bold.contains(true) && font.italic.contains(true))
      assert(font.size.contains(14.0))
      assert(font.smallCaps.contains(true))
      // A refused value keeps it open with the reason.
      f.fx(f.button("font-dialog").fire())
      val again = f.fx(f.editor.toolbar.openDialog.get)
      f.fx {
        again.control("size").get.asInstanceOf[jfxc.ComboBox[String]].getEditor.setText("riesig")
        again.applyNow()
      }
      assert(f.fx(again.error) == "Kein Schriftgrad: riesig")
      f.fx(again.cancelNow())
      assert(f.fx(f.editor.toolbar.openDialog).isEmpty)
    }

  test("The paragraph dialog sets a hanging indent and the line rule"):
    withFixture() { f =>
      f.select(0, 0, 0)
      f.typeText("1.\tA hanging paragraph")
      f.fx(f.button("paragraph-dialog").fire())
      val dialog = f.fx(f.editor.toolbar.openDialog.get)
      assert(f.fx(dialog.values("indent-start")) == "0 cm")
      def choose(key: String, value: String): Unit =
        val combo = dialog.control(key).get.asInstanceOf[jfxc.ComboBox[FormOption]]
        combo.setValue(combo.getItems.toArray.collectFirst {
          case option: FormOption if option.value == value => option
        }.get)
      f.fx {
        dialog.control("indent-start").get.asInstanceOf[jfxc.TextField].setText("1,27")
        choose("special", "hanging")
        dialog.control("by").get.asInstanceOf[jfxc.TextField].setText("1,27 cm")
        choose("line-rule", "multiple")
        dialog.control("line-at").get.asInstanceOf[jfxc.TextField].setText("1,15")
        dialog.applyNow()
      }
      val paragraph = f.fx(f.editor.actions.paragraph)
      assert(paragraph.indentStart.contains(Length.emu(Length.PerInch / 2)))
      assert(paragraph.firstLine.contains(Length.emu(-Length.PerInch / 2)))
      assert(paragraph.lineSpacing.contains(Some(LineRule.Multiple(276))))
    }

  test("Word's keys, undo, the value as Ember JSON, and read-only"):
    withFixture() { f =>
      f.select(0, 0, 0)
      f.typeText("Title")
      var changes = 0
      f.fx(f.editor.onChange(_ => changes += 1))
      f.fx {
        f.editor.focus()
        Event.fireEvent(
          f.editor.editor.view.content,
          new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.E, false, true, false, false)
        )
      }
      assert(f.fx(f.editor.actions.paragraph.alignment).contains(Align.Center))
      // The listeners hear of it once typing pauses, or now (D-WL116).
      f.fx(f.editor.flushChanges())
      assert(changes == 1)
      assert(f.fx(f.editor.json).contains("\"head\""))
      assert(f.fx(f.editor.history.undo()).exists(identity))
      assert(f.fx(f.editor.actions.paragraph.alignment).contains(Align.Start))
      f.fx(f.editor.editable = false)
      assert(f.fx(f.button("bold").isDisable))
      assert(f.fx(f.field[String]("font-size").isDisable))
      assert(f.fx(f.button("font-dialog").isDisable))
    }

  test("Another theme: the document in its colours, the session, the focus and the place kept"):
    withFixture() { f =>
      val dark = FxDocumentViews.theme.copy(
        textColor = Color.web("#e6e7ec"),
        background = Color.web("#1b1c22"),
        caretColor = Color.web("#e6e7ec")
      )
      assert(f.fx(f.editor.theme) == FxDocumentViews.theme)
      f.select(0, 0, 0)
      (0 until 60).foreach { at =>
        f.typeText(s"Zeile $at")
        f.fx(f.session.dispatch(RichText.InsertParagraph, ()))
      }
      f.select(30, 0, 5)
      f.fx(f.editor.focus())
      f.settle()
      f.fx(f.editor.editor.view.scrollPane.setVvalue(0.5))
      val json     = f.fx(f.editor.json)
      val selected = f.fx(f.session.selection)
      val before   = f.fx(f.editor.editor.view)

      f.fx(f.editor.theme = dark)
      f.settle()
      val view = f.fx(f.editor.editor.view)
      assert((view ne before) && view.theme == dark && before.isDisposed)
      val text = f.fx(view.textBlock(f.session.document.childrenOf(f.session.document.rootId)(30)))
      val fill = f.fx {
        text.get.flow.getChildren.toArray.collectFirst { case run: Text => run.getFill }
      }
      assert(fill.contains(dark.textColor))
      assert(f.fx(f.editor.json) == json)
      assert(f.fx(f.session.selection) == selected)
      val focused = f.fx(f.editor.hasFocus)
      assert(focused)
      assert(math.abs(f.fx(view.scrollPane.getVvalue) - 0.5) < 0.05)
      // It goes on: typing, the history from before the switch.
      f.typeText("Reihe")
      assert(f.textOf(30) == "Reihe 30")
      f.fx(f.editor.history.undo()): Unit
      f.fx(f.editor.history.undo()): Unit
      assert(f.textOf(30) == "Zeile 30")

      // The same theme again makes nothing anew; read-only stays so.
      f.fx(f.editor.theme = dark)
      assert(f.fx(f.editor.editor.view) eq view)
      f.fx(f.editor.editable = false)
      f.fx(f.editor.theme = FxDocumentViews.theme)
      f.settle()
      val editable = f.fx(f.editor.editable)
      assert(!editable && f.fx(f.button("bold").isDisable))
    }

  test("A theme set before the editor is mounted is the one it opens in"):
    val editor = FxTestRuntime.runOnFxAndWait()(
      FxDocumentEditor.create().fold(error => throw new AssertionError(error), identity)
    )
    val green = FxDocumentViews.theme.copy(background = Color.web("#e8f5e9"))
    FxTestRuntime.runOnFxAndWait() {
      editor.theme = green
      FxRuntime.mountRoot(editor): Unit
    }
    try assert(FxTestRuntime.runOnFxAndWait()(editor.editor.view.theme) == green)
    finally FxTestRuntime.runOnFxAndWait()(Runtime.unmount(editor))

  test(
    "The table group inserts a table the view draws, merges its cells and gives it a style (WL3)"
  ):
    withFixture() { f =>
      f.select(0, 0, 0)
      f.typeText("Before")
      f.fx(f.button("insert-table").fire())
      f.settle()
      val table = f.fx(f.session.document.inDocumentOrder.collectFirst {
        case found: ember.editor.table.TableNode => found
      }.get)
      assert(f.fx(f.editor.editor.view.viewFor(table.id)).isDefined)
      assert(f.fx(f.button("insert-table").isDisable))
      assert(!f.fx(f.button("insert-row-below").isDisable))
      val grid  = f.fx(ember.editor.table.Tables.grid(f.session.document, table.id).get)
      val cells = grid.cells.map(_.map(_.id))
      f.fx(
        f.session.update(
          _.select(ember.editor.table.TableSelection(table.id, cells(0)(0), cells(0)(1))): Unit
        )
      )
      f.settle()
      f.fx(f.button("merge-cells").fire())
      f.settle()
      assert(
        f.fx(ember.editor.table.Tables.grid(f.session.document, table.id).get.cells(0)(1).covered)
      )
      assert(f.fx(f.editor.history.undo()).exists(identity))
      assert(
        !f.fx(ember.editor.table.Tables.grid(f.session.document, table.id).get.cells(0)(1).covered)
      )
    }

  test("Find and replace: Ctrl+H opens the dialog, Find Next selects, Replace All replaces (WL4)"):
    withFixture() { f =>
      f.select(0, 0, 0)
      f.typeText("Glut und Ember, ember und Glut.")
      f.fx {
        f.editor.focus()
        Event.fireEvent(
          f.editor.editor.view.content,
          new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.H, false, true, false, false)
        )
      }
      val dialog = f.fx(f.editor.toolbar.openDialog.get)
      assert(f.fx(dialog.title) == "Suchen und Ersetzen")
      assert(f.fx(dialog.native.getModality) == javafx.stage.Modality.NONE)
      f.fx(dialog.control("find").get.asInstanceOf[jfxc.TextField].setText("ember"))
      f.fx(dialog.control("replace").get.asInstanceOf[jfxc.TextField].setText("Funke"))
      f.fx(dialog.press("find-next"))
      assert(f.fx(dialog.error) == "Treffer 1 / 2")
      assert(f.fx(f.editor.find.current.map(_.text)).contains("Ember"))
      // The matches are painted, the current one apart.
      f.settle()
      val styles = f.fx(f.editor.decorations.current.inline.map(_.style.name).sorted)
      assert(styles == Vector("ember-search-current", "ember-search-match"))
      // F3 goes on, round the end.
      f.key(KeyCode.F3)
      assert(f.fx(f.editor.find.current.map(_.text)).contains("ember"))
      f.key(KeyCode.F3)
      assert(f.fx(f.editor.find.current.map(_.text)).contains("Ember"))
      f.fx(dialog.press("replace-all"))
      assert(f.fx(dialog.error) == "Fertig. 2 Ersetzungen vorgenommen.")
      assert(f.textOf(0) == "Glut und Funke, Funke und Glut.")
      f.fx(dialog.press("find-next"))
      assert(f.fx(dialog.error) == "Das Suchelement wurde nicht gefunden.")
      // One step of the history.
      assert(f.fx(f.editor.history.undo()).exists(identity))
      assert(f.textOf(0) == "Glut und Ember, ember und Glut.")
      // Closed, the dialog takes the marks with it; F3 still finds.
      f.fx(dialog.cancelNow())
      assert(f.fx(f.editor.toolbar.openDialog).isEmpty)
      assert(f.fx(f.editor.decorations.current.isEmpty))
      f.key(KeyCode.F3, shift = true)
      assert(f.fx(f.editor.find.current).isDefined)
    }

  test("A misspelt word is underlined and corrected from its menu, or ignored (WL4)"):
    val words   = Set("das", "haus", "ist", "schön", "und", "neu")
    val checker = ember.editor.decoration.SpellChecker.ofWords(
      Map(None -> words, Some("en") -> words, Some("de") -> words)
    )
    val f = Fixture(spelling = Some(checker))
    try
      f.select(0, 0, 0)
      f.typeText("Das Hauss ist schön und neuu.")
      f.settle()
      f.settle()
      def misspelt: Vector[String] = f.fx {
        val document = f.session.document
        f.editor.decorations.current
          .segments(document)
          .toVector
          .flatMap { (run, segments) =>
            val text = document.node(run).collect { case t: TextNode => t.text }.getOrElse("")
            segments.map(segment => text.slice(segment.start, segment.end))
          }
          .sorted
      }
      assert(misspelt == Vector("Hauss", "neuu"))
      // Underlined: a wavy line is drawn under each.
      assert(f.fx(f.editor.decorationPainter.drawn).nonEmpty)
      // The menu of the first word, at its place on screen.
      def menuAt(word: String): jfxc.ContextMenu = f.fx {
        val view     = f.editor.editor.view
        val run      = f.session.document.childrenOf(blocks0(f)).head
        val text     = f.session.document.node(run).collect { case t: TextNode => t.text }.get
        val location = view.positions.locate(Point.textAfter(run, text.indexOf(word) + 1)).get
        val caret    = view.positions.caretShape(location, false)
        val (x, top, bottom) = FxPositionMapBox(caret)
        val scene            = view.content.localToScene(x, (top + bottom) / 2)
        val screen           = view.content.localToScreen(x, (top + bottom) / 2)
        Event.fireEvent(
          view.content,
          new javafx.scene.input.ContextMenuEvent(
            javafx.scene.input.ContextMenuEvent.CONTEXT_MENU_REQUESTED,
            scene.getX,
            scene.getY,
            screen.getX,
            screen.getY,
            false,
            null
          )
        )
        f.editor.spellingMenu.getOrElse(throw new AssertionError(s"no menu over $word"))
      }
      val menu = menuAt("Hauss")
      assert(f.fx(menu.getItems.get(0).getText) == "Haus")
      assert(f.fx(menu.getItems.get(menu.getItems.size - 1).getText) == "Alle ignorieren")
      f.fx(menu.getItems.get(0).fire())
      f.settle()
      assert(f.textOf(0) == "Das Haus ist schön und neuu.")
      f.settle()
      assert(misspelt == Vector("neuu"))
      // One step of the history.
      assert(f.fx(f.editor.history.undo()).exists(identity))
      assert(f.textOf(0) == "Das Hauss ist schön und neuu.")
      f.settle()
      // Ignore All takes the line away.
      val again = menuAt("neuu")
      f.fx(again.getItems.get(again.getItems.size - 1).fire())
      f.settle()
      assert(misspelt == Vector("Hauss"))
      f.fx(f.editor.spellingMenu.foreach(_.hide()))
    finally f.dispose()

  private def blocks0(f: Fixture): NodeId =
    f.session.document.childrenOf(f.session.document.rootId).head

  /** The x, top and bottom of a caret shape. */
  private def FxPositionMapBox(
      shape: Vector[javafx.scene.shape.PathElement]
  ): (Double, Double, Double) =
    ember.editor.fx.FxPositionMap.caretBox(shape).getOrElse(throw new AssertionError("no caret"))

  test(
    "Pages and the continuous view: a switch keeps the selection, the history and the focus (WL5)"
  ):
    val f = Fixture(view = DocumentViewOption.Page, pages = true)
    try
      val holds1 = f.fx(f.editor.canShowPages)
      assert(holds1)
      val holds2 = f.fx(f.editor.showsPages)
      assert(holds2)
      val sentence =
        "Eine Zeile Text, die lang genug ist, um auf der Seite mehr als eine Zeile zu füllen. "
      f.select(0, 0, 0)
      (0 until 60).foreach { at =>
        f.typeText(sentence * 3)
        if at == 20 then
          f.fx(f.session.dispatch(SectionCommands.InsertSectionBreak, SectionStart.NextPage))
        else f.fx(f.session.dispatch(RichText.InsertParagraph, ()))
      }
      f.settle()
      f.settle()
      val count = f.fx(f.editor.pages.get.pageCount)
      assert(count > 3, count)
      val sections =
        f.fx(f.blocks.count(id => f.session.document.node(id).exists(_.isInstanceOf[SectionNode])))
      assert(sections == 1)
      // A block on a later page, selected, and the focus in the view.
      f.select(45, 5, 25)
      f.fx(f.editor.focus())
      f.settle()
      val focusedBefore = f.fx(f.editor.hasFocus)
      assert(focusedBefore)
      val holds3 = f
        .fx(
          f.editor.pages.get
            .pageOfNode(f.session.document.childrenOf(f.session.document.rootId)(45))
        )
        .exists(_ > 0)
      assert(holds3)
      val selected = f.fx(f.session.selection)

      val holds4 = f.fx(f.editor.showPages(false))
      assert(!holds4)
      f.settle()
      assert(f.fx(f.editor.pages).isEmpty)
      assert(f.fx(f.session.selection) == selected)
      val holds5 = f.fx(f.editor.hasFocus)
      assert(holds5)
      // The section break is a line with its name in the continuous view.
      val lines = f.fx {
        def walk(node: javafx.scene.Node): Int = node match
          case line: ember.editor.fxpage.FxSectionLine => 1
          case parent: javafx.scene.Parent             =>
            parent.getChildrenUnmodifiable.toArray
              .map(n => walk(n.asInstanceOf[javafx.scene.Node]))
              .sum
          case _ => 0
        walk(f.editor.editor.view.content)
      }
      assert(lines == 1)
      val before = f.textOf(45)
      f.typeText("und ")
      assert(f.textOf(45) == before.take(5) + "und " + before.drop(25))

      val holds6 = f.fx(f.editor.showPages(true))
      assert(holds6)
      f.settle()
      f.settle()
      assert(f.fx(f.editor.pages.get.pageCount) == count)
      val holds7 = f.fx(f.editor.hasFocus)
      assert(holds7)
      f.fx(f.editor.history.undo()): Unit
      assert(f.textOf(45) == before)
      assert(f.fx(f.session.selection) == selected)
      f.fx(f.editor.history.redo()): Unit
      assert(f.textOf(45) == before.take(5) + "und " + before.drop(25))
      f.typeText("zwei ")
      assert(f.textOf(45) == before.take(5) + "und zwei " + before.drop(25))
    finally f.dispose()

  test("The continuous view only: no pages, no switch, the profile without sections (WL5)"):
    val f = Fixture(view = DocumentViewOption.FlowOnly, pages = true)
    try
      val holds8 = f.fx(f.editor.canShowPages)
      assert(!holds8)
      val holds9 = f.fx(f.editor.showsPages)
      assert(!holds9)
      val holds10 = f.fx(f.editor.showPages(true))
      assert(!holds10)
      assert(f.fx(f.editor.pages).isEmpty)
      f.select(0, 0, 0)
      val refused =
        f.fx(f.session.dispatch(SectionCommands.InsertSectionBreak, SectionStart.NextPage))
      assert(refused.forall(!_.wasHandled))
    finally f.dispose()

  test("The status bar: the page, the words, the view buttons and the zoom (WL5)"):
    val f = Fixture(view = DocumentViewOption.Page, pages = true)
    try
      val sentence =
        "Eine Zeile Text, die lang genug ist, um auf der Seite mehr als eine Zeile zu füllen. "
      f.select(0, 0, 0)
      (0 until 40).foreach { at =>
        f.typeText(sentence * 3)
        f.fx(f.session.dispatch(RichText.InsertParagraph, ()))
      }
      f.settle()
      f.settle()
      val bar   = f.fx(f.editor.statusBarComponent)
      val count = f.fx(f.editor.pages.get.pageCount)
      val words = 40 * 3 * sentence.split("\\s+").count(_.nonEmpty)
      def eventually(what: String)(holds: => Boolean): Unit =
        val until = System.nanoTime() + 3_000_000_000L
        while !holds && System.nanoTime() < until do Thread.sleep(50)
        assert(holds, what)
      eventually("words")(f.fx(bar.words.getText) == s"$words Wörter")
      f.select(30, 0, 0)
      f.settle()
      val on = f
        .fx(
          f.editor.pages.get
            .pageOfNode(f.session.document.childrenOf(f.session.document.rootId)(30))
        )
        .get
      assert(on > 0)
      assert(f.fx(bar.page.getText) == s"Seite ${on + 1} von $count")

      f.fx(f.editor.focus())
      f.settle()
      // The caret where the view would draw it: the drawn caret goes when another window has the
      // system's focus, as another suite's may while the suites run side by side.
      def caretNow(): Option[(Double, Double, Double)] = f.fx {
        val shown = f.editor.editor.view
        f.session.selection
          .collect { case range: RangeSelection => range.focus }
          .flatMap(shown.positions.locate)
          .flatMap(location => FxPositionMap.caretBox(shown.positions.caretShape(location, false)))
      }
      // The zoom: the button goes by Word's steps, the slider anywhere; a click finds its place.
      val caretBefore = caretNow().get
      f.fx(bar.larger.fire())
      f.settle()
      assert(f.fx(f.editor.zoom) == 1.25)
      assert(f.fx(bar.percent.getText) == "125 %")
      f.fx(bar.slider.setValue(150))
      f.settle()
      assert(f.fx(f.editor.zoom) == 1.5)
      val view  = f.fx(f.editor.editor.view)
      val shown = f.fx(view.content.localToScene(view.content.getLayoutBounds))
      assert(math.abs(shown.getHeight / f.fx(view.content.getHeight) - 1.5) < 0.01)
      f.select(30, 12, 12)
      f.fx(f.editor.focus())
      f.settle()
      val (x, top, bottom) = caretNow().get
      assert(math.abs((bottom - top) - (caretBefore._3 - caretBefore._2)) < 0.5)
      f.select(0, 0, 0)
      f.settle()
      val scene = f.fx(view.content.localToScene(x, (top + bottom) / 2))
      f.fx {
        Seq(MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED).foreach { kind =>
          Event.fireEvent(
            view.content,
            new MouseEvent(
              kind,
              scene.getX,
              scene.getY,
              scene.getX,
              scene.getY,
              MouseButton.PRIMARY,
              1,
              false,
              false,
              false,
              false,
              kind == MouseEvent.MOUSE_PRESSED,
              false,
              false,
              false,
              false,
              true,
              null
            )
          )
        }
      }
      f.settle()
      val clicked  = f.fx(f.session.selection.collect { case range: RangeSelection => range.focus })
      val expected = f.fx(
        view.positions.locate(
          Point.textBefore(
            Flow
              .runs(
                f.session.document,
                f.session.document.childrenOf(f.session.document.rootId)(30)
              )
              .next(),
            12
          )
        )
      )
      assert(clicked.flatMap(point => f.fx(view.positions.locate(point))) == expected)

      // The continuous view has no pages and no zoom; back on pages the zoom is as it was.
      f.fx(bar.flowButton.fire())
      f.settle()
      val shows575 = f.fx(f.editor.showsPages)
      assert(!shows575)
      val shows576 = f.fx(bar.page.isVisible)
      assert(!shows576)
      f.fx(bar.pagesButton.fire())
      f.settle()
      val shows579 = f.fx(f.editor.showsPages)
      assert(shows579)
      assert(f.fx(f.editor.zoom) == 1.5)
      assert(f.fx(f.editor.editor.view.zoom) == 1.5)
      f.fx(bar.smaller.fire())
      assert(f.fx(f.editor.zoom) == 1.25)
    finally f.dispose()

  test(
    "The Layout group: there with pages, not in the continuous view only; it changes the pages (WL5)"
  ):
    val only = Fixture(view = DocumentViewOption.FlowOnly, pages = true)
    try
      val labels = only.fx(only.editor.groups.map(_.label))
      assert(!labels.contains("Layout"))
      val field = only.fx(only.editor.toolbar.field("margins"))
      assert(field.isEmpty)
    finally only.dispose()
    val f = Fixture(view = DocumentViewOption.Page, pages = true)
    try
      val sentence = "Eine Zeile Text, die lang genug ist, um mehr als eine Zeile zu füllen. "
      f.select(0, 0, 0)
      (0 until 30).foreach { _ =>
        f.typeText(sentence * 2)
        f.fx(f.session.dispatch(RichText.InsertParagraph, ()))
      }
      f.settle()
      f.select(3, 0, 0)
      f.settle()
      val labels = f.fx(f.editor.groups.map(_.label))
      assert(labels.contains("Layout"))
      val margins = f.fx(f.editor.toolbar.field("margins"))
      assert(margins.isDefined)
      val turn = f.fx(f.editor.toolbar.buttons.filter(_._1 == "orientation").lift(1).map(_._2))
      assert(turn.isDefined)
      def pageWidth: Double = f.fx(
        f.editor.editor.view.content
          .lookupAll(".ember-fx-page")
          .iterator()
          .next()
          .getLayoutBounds
          .getWidth
      )
      val before = pageWidth
      f.fx(turn.get.fire())
      f.settle()
      f.settle()
      val after = pageWidth
      assert(after > before * 1.3)
      val pressed  = f.fx(f.editor.toolbar.buttons.filter(_._1 == "orientation")(1)._2)
      val selected = f.fx(pressed.asInstanceOf[jfxc.ToggleButton].isSelected)
      assert(selected)
      f.fx(f.session.dispatch(ember.editor.history.HistoryCommands.Undo, ()))
      f.settle()
      f.settle()
      val back = pageWidth
      assert(math.abs(back - before) < 0.5)
    finally f.dispose()

  test("The ruler: above the caret's page, its markers set the indents, a click adds a tab (WL5)"):
    val f = Fixture(view = DocumentViewOption.Page, pages = true)
    try
      val sentence = "Eine Zeile Text, die lang genug ist, um mehr als eine Zeile zu füllen. "
      f.select(0, 0, 0)
      (0 until 8).foreach { _ =>
        f.typeText(sentence * 2)
        f.fx(f.session.dispatch(RichText.InsertParagraph, ()))
      }
      f.select(3, 0, 0)
      f.fx(f.editor.focus())
      f.settle()
      val ruler   = f.fx(f.editor.ruler).get
      val visible = f.fx(ruler.node.isVisible)
      assert(visible)
      // The ruler stands where the caret's page stands, as wide.
      val sheet = f.fx {
        val page = f.editor.editor.view.content.lookupAll(".ember-fx-page").iterator().next()
        page.localToScene(page.getLayoutBounds)
      }
      val bar = f.fx(ruler.pageNode.localToScene(ruler.pageNode.getLayoutBounds))
      assert(math.abs(bar.getMinX - sheet.getMinX) < 1.5)
      assert(math.abs(bar.getWidth - sheet.getWidth) < 1.5)

      def mouse(kind: javafx.event.EventType[MouseEvent], x: Double, y: Double): Unit =
        Event.fireEvent(
          ruler.pageNode,
          new MouseEvent(
            kind,
            x,
            y,
            x,
            y,
            MouseButton.PRIMARY,
            1,
            false,
            false,
            false,
            false,
            kind == MouseEvent.MOUSE_PRESSED || kind == MouseEvent.MOUSE_DRAGGED,
            false,
            false,
            false,
            false,
            true,
            null
          )
        )
      // Drags a node of the ruler by `dx`, `dy` scene pixels.
      def drag(node: () => javafx.scene.Node, dx: Double, dy: Double = 0): Unit =
        f.fx {
          val at = node().localToScene(node().getBoundsInLocal)
          val x  = at.getCenterX
          val y  = at.getCenterY
          Event.fireEvent(
            node(),
            new MouseEvent(
              MouseEvent.MOUSE_PRESSED,
              x,
              y,
              x,
              y,
              MouseButton.PRIMARY,
              1,
              false,
              false,
              false,
              false,
              true,
              false,
              false,
              false,
              false,
              true,
              null
            )
          )
          mouse(MouseEvent.MOUSE_DRAGGED, x + dx / 2, y + dy / 2)
          mouse(MouseEvent.MOUSE_DRAGGED, x + dx, y + dy)
          mouse(MouseEvent.MOUSE_RELEASED, x + dx, y + dy)
        }
        f.settle()
      def marker(which: RulerMarker): () => javafx.scene.Node = () => ruler.markerNode(which).get
      val cm                                                  = 96 / 2.54
      val before                                              = f.fx(f.editor.actions.paragraph)
      val start                                               = before.indentStart.get.toEmu
      val first                                               = before.firstLine.get.toEmu
      drag(marker(RulerMarker.FirstLine), 1.25 * cm + 2)
      val one = f.fx(f.editor.actions.paragraph)
      assert(one.firstLine.contains(Length.emu(first + 450000)))
      drag(marker(RulerMarker.Start), 1 * cm)
      val two = f.fx(f.editor.actions.paragraph)
      assert(two.indentStart.contains(Length.emu(start + 360000)))
      assert(two.firstLine.contains(Length.emu(first + 450000)))
      drag(marker(RulerMarker.Hanging), -0.5 * cm)
      val three = f.fx(f.editor.actions.paragraph)
      assert(three.indentStart.contains(Length.emu(start + 180000)))
      assert(three.firstLine.contains(Length.emu(first + 630000)))
      drag(marker(RulerMarker.End), -2 * cm)
      val four = f.fx(f.editor.actions.paragraph)
      assert(four.indentEnd.contains(Length.emu(720000)))

      // A click on the body adds a tab stop; dragged off the ruler it goes away.
      def stops: Vector[String] = f.fx(
        f.editor.ruler.get.tabNodes.map((tab, _) => s"${tab.align}@${tab.position.toEmu}")
      )
      f.fx {
        val body = PageActions.pageOf(f.session).get.bodyStart.toEmu.toDouble / Length.PerPixel
        val at   = ruler.pageNode.localToScene(body + 5 * cm + 1, FxDocumentRuler.Height - 4)
        mouse(MouseEvent.MOUSE_PRESSED, at.getX, at.getY)
        mouse(MouseEvent.MOUSE_RELEASED, at.getX, at.getY)
      }
      f.settle()
      assert(stops == Vector("Start@1800000"))
      def tab: () => javafx.scene.Node = () => f.editor.ruler.get.tabNodes.head._2
      drag(tab, 1 * cm)
      assert(stops == Vector("Start@2160000"))
      drag(tab, 0, 60)
      assert(stops.isEmpty)

      // Each drop is one step of the history.
      (0 until 7).foreach(_ =>
        f.fx(f.session.dispatch(ember.editor.history.HistoryCommands.Undo, ()))
      )
      f.settle()
      val back = f.fx(f.editor.actions.paragraph)
      assert(back.indentStart == before.indentStart)
      assert(back.firstLine == before.firstLine)
      assert(back.indentEnd.contains(Length.zero))

      // The continuous view shows no ruler.
      f.fx(f.editor.showPages(false))
      f.settle()
      val hidden = f.fx(ruler.node.isVisible)
      assert(!hidden)
    finally f.dispose()
