package ember.editor.fxcontrol

import com.anjunar.scalaee.property.Property
import com.anjunar.scalaee.reflection.annotation.reflect
import com.anjunar.scalaee.ui.component.{AbstractComponent, Runtime}
import com.anjunar.scalaee.ui.dsl.DslLayer
import com.anjunar.scalaee.ui.javafx.component.FxRuntime
import com.anjunar.scalaee.ui.javafx.layout.VBox
import com.anjunar.scalaee.ui.javafx.stage.SceneComponent
import ember.editor.core.*
import ember.editor.fxtestkit.FxTestRuntime
import ember.editor.fxtoolbar.FxOpenDialog
import javafx.event.Event
import javafx.scene.{Node, Parent}
import javafx.scene.control.Label
import javafx.scene.input.{KeyCode, KeyEvent}
import javafx.scene.text.Text
import javafx.stage.Stage

import scala.jdk.CollectionConverters.*

// A form over a model binds through the model's description: Reflection's plug-in describes the classes marked so.
@reflect
final class Article(var body: Property[String] = Property(""))

/** A shown window with an [[FxForm]] over an [[Article]] and an [[FxEditor]] for its body.
  * Everything that touches JavaFX runs through [[fx]], on the JavaFX application thread.
  */
final class FxEditorFixture(markdown: String, configure: FxEditor ?=> Unit = ()):

  val article = new Article(Property(markdown))

  var stage: Stage            = null
  var root: AbstractComponent = null
  var box: VBox               = null
  var form: FxForm[Article]   = null
  var editor: FxEditor        = null

  fx {
    stage = new Stage()
    root = FxRuntime.mountRootStage(stage, "Editor", 720, 480, show = true)(new VBox)
    box = root.children.head.asInstanceOf[SceneComponent].children.head.asInstanceOf[VBox]
    DslLayer.renderInto(box) {
      form = FxForm.fxForm(article) {
        editor = FxEditor.editor("body")(configure)
      }
    }
  }
  settle()

  def fx[A](body: => A): A = FxTestRuntime.runOnFxAndWait()(body)

  def settle(): Unit = fx(FxTestRuntime.forceCssAndLayout(stage.getScene.getRoot))

  def session: EditorSession = fx(
    editor.editorSession.getOrElse(throw new AssertionError("no visual editor"))
  )

  /** The document's text, block by block. */
  def text: String = fx {
    session.document.inDocumentOrder.collect { case t: TextNode => t.text }.mkString
  }

  /** The texts and the labels the document view shows; on the JavaFX application thread. */
  def texts: Vector[Text] = shown.collect { case text: Text if text.getText.trim.nonEmpty => text }
  def labels: Vector[Label] = shown.collect { case label: Label => label }

  private def shown: Vector[Node] =
    def within(node: Node): Vector[Node] = node +: (node match
      case _: Label       => Vector.empty
      case parent: Parent => parent.getChildrenUnmodifiable.asScala.toVector.flatMap(within)
      case _              => Vector.empty)
    within(editor.editorView.get.view.content)

  /** Selects `word`, inside one text node. */
  def select(word: String): Unit = fx {
    val node = session.document.inDocumentOrder
      .collectFirst { case t: TextNode if t.text.contains(word) => t }
      .getOrElse(throw new AssertionError(s"no text node with '$word'"))
    val from = node.text.indexOf(word)
    session
      .update(
        _.select(
          RangeSelection(
            Point.textBefore(node.id, from),
            Point.textBefore(node.id, from + word.length)
          )
        ): Unit
      )
      .left
      .foreach(error => throw new AssertionError(error.render))
  }

  /** The caret after the last character of the document. */
  def caretAtEnd(): Unit = fx {
    val node = session.document.inDocumentOrder.collect { case t: TextNode => t }.toVector.last
    session.update(
      _.select(RangeSelection.caret(Point.textBefore(node.id, node.text.length))): Unit
    ): Unit
  }

  /** Presses a toolbar button. */
  def click(id: String): Unit = fx {
    editor.toolbar
      .flatMap(_.button(id))
      .getOrElse(throw new AssertionError(s"no button '$id'"))
      .fire()
  }

  def dialog: FxOpenDialog = fx(
    editor.dialogHostOption
      .flatMap(_.current)
      .getOrElse(throw new AssertionError("no dialog is open"))
  )

  /** Types `text` into the editor, one key event per character, as JavaFX delivers them. */
  def typeText(text: String): Unit = fx {
    val content = editor.editorView.get.view.content
    content.requestFocus()
    text.foreach { character =>
      Event.fireEvent(
        content,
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
    }
  }

  def dispose(): Unit = fx {
    if !root.isDisposed then Runtime.unmount(root)
    stage.close()
  }
