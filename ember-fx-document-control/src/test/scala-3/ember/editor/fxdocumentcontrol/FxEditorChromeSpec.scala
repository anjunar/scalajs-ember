package ember.editor.fxdocumentcontrol

import com.anjunar.scalaee.ui.component.{AbstractComponent, Runtime}
import com.anjunar.scalaee.ui.javafx.component.FxRuntime
import com.anjunar.scalaee.ui.javafx.layout.VBox
import com.anjunar.scalaee.ui.javafx.stage.SceneComponent
import ember.editor.actions.*
import ember.editor.core.*
import ember.editor.fxpage.FxPageViews
import ember.editor.fxtestkit.FxTestRuntime
import ember.editor.fxtoolbar.FxEditorToolbar
import ember.editor.input.KeyChord
import ember.editor.pageactions.PageActions
import ember.editor.richtext.{Flow, RichText}
import ember.editor.toolbar.*
import javafx.event.Event
import javafx.scene.control.Button
import javafx.scene.{Node, Parent}
import javafx.scene.input.{Clipboard, ClipboardContent, KeyCode, KeyEvent, MouseButton, MouseEvent}
import javafx.stage.Stage
import org.scalatest.funsuite.AnyFunSuite

import scala.jdk.CollectionConverters.*

/** The place an addition's command surface takes in the JavaFX editor, and the editor as the items
  * of a ribbon see it (docs/RIBBON-PLAN.md, 5.6, 9.4 and 16.1).
  */
final class FxEditorChromeSpec extends AnyFunSuite:

  /** A chrome of one button that keeps what its editor asked of it. */
  private final class Plain extends FxEditorChromeAddition:
    var host: FxEditorChromeHost = null
    var refreshed                = 0
    var dialogs                  = Vector.empty[String]
    var disposed                 = false
    lazy val button              = new Button("Befehl")

    def chrome(handed: FxEditorChromeHost): FxEditorChrome =
      host = handed
      new FxEditorChrome:
        private val walk                                      = host.walkRegions(this)
        def node: Node                                        = button
        def refresh(): Unit                                   = refreshed += 1
        def focus(): Unit                                     = button.requestFocus()
        def showDialog(id: String): Either[EditorError, Unit] =
          dialogs :+= id
          host.groups.flatMap(_.items).find(_.id == id) match
            case Some(item: ToolbarDialog) => item.form().map(host.openForm)
            case _                         => Left(ToolbarFailure(id))
        def dispose(): Unit =
          walk.dispose()
          disposed = true

  private final class Fixture(additions: Vector[EditorAddition]):
    var stage: Stage             = null
    var root: AbstractComponent  = null
    var editor: FxDocumentEditor = null

    fx {
      stage = new Stage()
      root = FxRuntime.mountRootStage(stage, "Chrome", 1100, 600, show = true)(new VBox)
      val box = root.children.head.asInstanceOf[SceneComponent].children.head.asInstanceOf[VBox]
      editor = FxDocumentEditor
        .create(
          None,
          FxDocumentEditorOptions(
            text = ActionText.German,
            view = DocumentViewOption.Page,
            pages = Some(FxPageViews.pages()),
            additions = additions
          )
        )
        .fold(error => throw new AssertionError(error), identity)
      Runtime.mount(editor, box)
    }
    settle()

    def fx[A](body: => A): A = FxTestRuntime.runOnFxAndWait()(body)
    def settle(): Unit       = fx(FxTestRuntime.forceCssAndLayout(stage.getScene.getRoot))

    def all(node: Node): Vector[Node] = node match
      case parent: Parent => node +: parent.getChildrenUnmodifiable.asScala.toVector.flatMap(all)
      case _              => Vector(node)

    def key(target: Node, code: KeyCode, shift: Boolean = false, control: Boolean = false): Unit =
      fx(
        Event.fireEvent(
          target,
          new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, shift, control, false, false)
        )
      )

    def write(text: String): Unit = fx {
      val block = editor.session.document.childrenOf(editor.session.document.rootId).head
      editor.session.update(
        _.select(RangeSelection.caret(Flow.firstCaret(editor.session.document, block).get)): Unit
      ): Unit
      editor.session.dispatch(RichText.InsertText, text): Unit
    }

    def runs: Vector[TextNode] = fx(
      editor.session.document
        .subtreeOf(editor.session.document.rootId)
        .flatMap(editor.session.document.node)
        .collect { case run: TextNode => run }
        .toVector
    )

    def select(from: Int, to: Int): Unit =
      val run = runs.head
      fx(
        editor.session.update(
          _.select(
            RangeSelection(Point.textBefore(run.id, from), Point.textBefore(run.id, to))
          ): Unit
        )
      ): Unit

    def dispose(): Unit = fx {
      if root != null && !root.isDisposed then Runtime.unmount(root)
      stage.close()
    }

  private def withFixture(additions: EditorAddition*)(body: Fixture => Unit): Unit =
    val fixture = Fixture(additions.toVector)
    try body(fixture)
    finally fixture.dispose()

  test("The chrome stands where the toolbar would be, and there is no toolbar in the scene"):
    val plain = new Plain
    val other = new Plain
    withFixture(PageActions, other, plain) { f =>
      val nodes = f.fx(f.all(f.editor.node))
      assert(nodes.exists(_ eq plain.button))
      // Of two the last one counts.
      assert(!nodes.exists(_ eq other.button) && other.host == null)
      assert(!nodes.exists(_.getStyleClass.contains("ember-toolbar")))
      assert(f.editor.toolbar == null)
      assert(f.fx(f.editor.chrome.map(_.node)).contains(plain.button))
      assert(f.fx(f.editor.node.getChildren.indexOf(plain.button.getParent)) == 0)
      // Every group the toolbar would have is the chrome's.
      assert(plain.host.groups.flatMap(_.items).map(_.id).containsSlice(Vector("bold", "italic")))
      assert(plain.host.groups.flatMap(_.items).exists(_.id == "margins"))
      assert(plain.host.parts.actions eq f.editor.actions)
    }
    assert(plain.disposed)

  test("Without a chrome the toolbar is there as before"):
    withFixture(PageActions) { f =>
      assert(f.fx(f.editor.toolbar.button("bold")).isDefined)
      assert(f.editor.chrome.isEmpty)
      assert(f.fx(f.editor.showDialog("find-replace")).isRight)
      assert(f.fx(f.editor.openDialog).isDefined)
      f.fx(f.editor.openDialog.get.cancelNow())
      assert(f.fx(f.editor.openDialog).isEmpty)
    }

  test("The editor drives the chrome: Ctrl+F, a switch of the view, the mode, the zoom"):
    val plain = new Plain
    withFixture(PageActions, plain) { f =>
      f.write("Hallo Welt")
      f.key(f.editor.editor.view.content, KeyCode.F, control = true)
      assert(plain.dialogs == Vector("find-replace"))
      assert(f.fx(f.editor.openDialog.map(_.title)).contains("Suchen und Ersetzen"))
      f.fx(f.editor.openDialog.get.cancelNow())
      var before                   = plain.refreshed
      def refreshed(what: => Unit) =
        before = plain.refreshed
        f.fx(what)
        assert(plain.refreshed > before)
      refreshed(f.editor.showPages(false))
      assert(f.fx(f.editor.chrome.map(_.node)).contains(plain.button))
      refreshed(f.editor.showPages(true))
      refreshed(f.editor.editable = false)
      refreshed(f.editor.editable = true)
      refreshed(f.editor.setZoom(0.5))
    }

  test("The shell: zoom, ruler, a key handed over, what was refused"):
    val plain = new Plain
    withFixture(PageActions, plain) { f =>
      f.write("Hallo Welt")
      f.settle()
      val shell = f.editor.shell
      assert(f.fx(shell.canShowPages && shell.showsPages))
      f.fx(shell.zoomToFit(ZoomFit.PageWidth))
      f.settle()
      val page = f.fx(f.editor.editor.view.content.lookup(".ember-fx-page"))
      val seen = f.fx(f.editor.editor.view.scrollPane.getViewportBounds)
      assert(
        math.abs(f.fx(page.localToScene(page.getLayoutBounds).getWidth) - (seen.getWidth - 32)) < 10
      )
      f.fx(shell.zoomToFit(ZoomFit.OnePage))
      f.settle()
      assert(f.fx(page.localToScene(page.getLayoutBounds).getHeight) <= seen.getHeight)
      f.fx(shell.setZoom(1))
      assert(f.fx(shell.zoom) == 1.0)

      assert(f.fx(shell.rulerShown).contains(true))
      f.fx(f.editor.focus())
      f.settle()
      assert(f.fx(f.editor.ruler.get.node.isVisible))
      f.fx(shell.showRuler(false))
      f.settle()
      assert(f.fx(shell.rulerShown).contains(false))
      assert(!f.fx(f.editor.ruler.get.node.isVisible))

      f.select(0, 5)
      assert(f.fx(plain.host.press(KeyChord("b", primary = true))))
      assert(f.fx(f.editor.actions.font.bold).contains(true))
      assert(f.fx(plain.host.press(KeyChord("z", primary = true))))
      assert(f.fx(f.editor.actions.font.bold).contains(false))
      assert(!f.fx(plain.host.press(KeyChord("ArrowRight"))))

      f.fx(shell.report(ToolbarFailure("Das geht nicht")))
      assert(f.fx(f.editor.status) == "Das geht nicht")
      assert(f.fx(shell.print).isDefined)
    }

  test("The clipboard's buttons copy, cut and paste with their formatting, and as text alone"):
    val plain = new Plain
    withFixture(PageActions, plain) { f =>
      f.write("Hallo Welt")
      f.select(0, 5)
      f.fx(f.editor.actions.applyFont(FontSettings(), FontSettings(bold = Some(true)))): Unit
      f.select(0, 5)
      val clipboard = f.editor.shell.clipboard.get
      assert(f.fx(clipboard.copy()) == Right(()))
      assert(f.fx(Clipboard.getSystemClipboard.getString) == "Hallo")
      val last = f.runs.last
      f.fx(
        f.editor.session
          .update(_.select(RangeSelection.caret(Point.textBefore(last.id, 5))): Unit)
      ): Unit
      assert(f.fx(clipboard.paste()) == Right(()))
      assert(f.runs.map(_.text).mkString == "Hallo WeltHallo")
      assert(f.runs.last.text == "Hallo")
      assert(f.fx(clipboard.pastePlain()) == Right(()))
      assert(f.runs.map(_.text).mkString == "Hallo WeltHalloHallo")
      f.select(0, 5)
      assert(f.fx(clipboard.cut()) == Right(()))
      assert(f.runs.map(_.text).mkString == " WeltHalloHallo")
      f.fx {
        val content = new ClipboardContent()
        content.putString("")
        Clipboard.getSystemClipboard.setContent(content)
      }
    }

  test("F6 walks document, chrome and status bar, and back with Shift; Ctrl does the same"):
    val plain = new Plain
    withFixture(PageActions, plain) { f =>
      f.fx {
        f.stage.requestFocus()
        f.editor.focus()
      }
      val content  = f.editor.editor.view.content
      val status   = f.editor.statusBarComponent.node
      def owner    = f.fx(f.stage.getScene.getFocusOwner)
      def inStatus =
        f.fx(
          Iterator
            .iterate[Node](f.stage.getScene.getFocusOwner)(_.getParent)
            .takeWhile(_ != null)
            .exists(_ eq status)
        )
      f.key(content, KeyCode.F6)
      assert(owner eq plain.button)
      f.key(owner, KeyCode.F6)
      assert(inStatus)
      f.key(owner, KeyCode.F6, control = true)
      assert(owner eq content)
      f.key(content, KeyCode.F6, shift = true)
      assert(inStatus)
      // In the status bar the arrows go on, and Escape goes back.
      val first = owner
      f.key(owner, KeyCode.RIGHT)
      assert(inStatus && !(owner eq first))
      f.key(owner, KeyCode.ESCAPE)
      assert(owner eq content)
    }

  test("After the pointer made a selection the shell tells those who wait for one"):
    val plain = new Plain
    withFixture(PageActions, plain) { f =>
      f.write("Hallo Welt")
      var told            = 0
      val waiting         = f.fx(f.editor.shell.onPointerSelection(() => told += 1))
      def release(): Unit = f.fx {
        val content = f.editor.editor.view.content
        Event.fireEvent(
          content,
          new MouseEvent(
            MouseEvent.MOUSE_RELEASED,
            5,
            5,
            5,
            5,
            MouseButton.PRIMARY,
            1,
            false,
            false,
            false,
            false,
            false,
            false,
            false,
            false,
            false,
            true,
            null
          )
        )
      }
      release()
      assert(told == 1)
      // Over the new view as well.
      f.fx(f.editor.showPages(false))
      release()
      assert(told == 2)
      waiting.dispose()
      release()
      assert(told == 2)
    }
