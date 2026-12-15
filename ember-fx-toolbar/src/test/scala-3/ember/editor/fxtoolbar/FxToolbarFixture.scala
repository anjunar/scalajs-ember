package ember.editor.fxtoolbar

import com.anjunar.scalaee.ui.component.{AbstractComponent, Runtime}
import com.anjunar.scalaee.ui.javafx.component.FxRuntime
import com.anjunar.scalaee.ui.javafx.layout.VBox
import com.anjunar.scalaee.ui.javafx.stage.SceneComponent
import ember.editor.clipboard.ClipboardExtension
import ember.editor.core.*
import ember.editor.fxtestkit.FxTestRuntime
import ember.editor.history.History
import ember.editor.image.ImageExtension
import ember.editor.link.LinkExtension
import ember.editor.richtext.*
import ember.editor.toolbar.EditorDialogService
import javafx.event.Event
import javafx.scene.Node
import javafx.scene.control.TextField
import javafx.scene.input.{KeyCode, KeyEvent, MouseButton, MouseEvent}
import javafx.stage.Stage

/** A session with rich text, links, images and the history over one paragraph, a dialog service on
  * it, and a shown window whose root is a Scala EE UI `VBox` with a text field standing in for the
  * editor. Everything that touches JavaFX runs through [[fx]], on the JavaFX application thread.
  */
final class FxToolbarFixture:

  val generator: NodeIdGenerator = NodeIdGenerator.sequential("g")
  val history: History           = new History()
  var editable                   = true

  val session: EditorSession =
    val resolved = ExtensionResolver
      .resolve(
        Vector(
          RichText(generator),
          LinkExtension(generator),
          ImageExtension(generator),
          new ClipboardExtension(generator),
          history
        )
      )
      .fold(problems => throw new AssertionError(problems.map(_.render).mkString("; ")), identity)
    EditorSession
      .create(
        Document.unsafe(
          resolved.schema,
          NodeId("root"),
          Vector(
            RootNode(NodeId("root"), Vector(NodeId("p"))),
            ParagraphNode(NodeId("p"), Vector(NodeId("t"))),
            TextNode(NodeId("t"), "Hello world")
          )
        ),
        resolved,
        resolved.sessionConfig()
      )
      .fold(problems => throw new AssertionError(problems.map(_.render).mkString("; ")), identity)

  val service = new EditorDialogService(session, generator, () => editable)

  var stage: Stage            = null
  var root: AbstractComponent = null
  var box: VBox               = null
  var editor: TextField       = null

  fx {
    stage = new Stage()
    root = FxRuntime.mountRootStage(stage, "Toolbar", 640, 240, show = true)(new VBox)
    box = root.children.head.asInstanceOf[SceneComponent].children.head.asInstanceOf[VBox]
    editor = new TextField("editor")
    box.node.getChildren.add(editor)
  }

  def fx[A](body: => A): A = FxTestRuntime.runOnFxAndWait()(body)

  def settle(): Unit = fx {
    FxTestRuntime.forceCssAndLayout(stage.getScene.getRoot)
  }

  def focusOwner: Node = fx(stage.getScene.getFocusOwner)

  def focusEditor(): Unit = editor.requestFocus()

  /** Selects characters `from` to `to` of the paragraph. */
  def select(from: Int, to: Int): Unit = fx {
    session
      .update(
        _.select(
          RangeSelection(Point.textBefore(NodeId("t"), from), Point.textBefore(NodeId("t"), to))
        ): Unit
      )
      .left
      .foreach(error => throw new AssertionError(error.render))
  }

  def text: String = fx(session.document.inDocumentOrder.collect { case t: TextNode =>
    t.text
  }.mkString)

  /** A change of the document, as typing would make it. */
  def edit(): Unit = fx(session.update(_.spliceText(NodeId("t"), 0, 0, "x")): Unit)

  def key(target: Node, code: KeyCode, shift: Boolean = false): Unit =
    Event.fireEvent(
      target,
      new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, shift, false, false, false)
    )

  def press(target: Node): Unit =
    Event.fireEvent(
      target,
      new MouseEvent(
        MouseEvent.MOUSE_PRESSED,
        1,
        1,
        1,
        1,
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

  def dispose(): Unit =
    fx {
      if root != null && !root.isDisposed then Runtime.unmount(root)
      stage.close()
      service.dispose()
      session.dispose()
    }
