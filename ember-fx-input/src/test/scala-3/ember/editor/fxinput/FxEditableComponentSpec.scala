package ember.editor.fxinput

import com.anjunar.scalaee.ui.component.Runtime
import com.anjunar.scalaee.ui.dsl.DslLayer
import com.anjunar.scalaee.ui.javafx.component.FxRuntime
import com.anjunar.scalaee.ui.javafx.layout.VBox
import com.anjunar.scalaee.ui.javafx.stage.SceneComponent
import ember.editor.core.*
import ember.editor.fxstandard.FxStandardViews
import ember.editor.fxtestkit.FxTestRuntime
import javafx.scene.control.ScrollPane
import javafx.stage.Stage
import org.scalatest.funsuite.AnyFunSuite

import java.lang.ref.WeakReference
import scala.jdk.CollectionConverters.*

/** The editable view as a component of Scala EE UI's JavaFX runtime. */
final class FxEditableComponentSpec extends AnyFunSuite:

  test("it mounts in the DSL with its input, and its parent's unmount disposes both") {
    val fixture                     = new FxInputFixture(FxInputFixture.twoParagraphs)
    var weakInput: WeakReference[?] = null
    var weakPane: WeakReference[?]  = null
    try
      fixture.fx {
        var editor: FxEditableComponent = null
        val stage                       = new Stage()
        val root = FxRuntime.mountRootStage(stage, "Ember", 640, 480, show = false) {
          new VBox
        }
        val box = root.children.head.asInstanceOf[SceneComponent].children.head.asInstanceOf[VBox]
        DslLayer.renderInto(box) {
          editor = FxEditableComponent.editor(fixture.session, FxStandardViews.support) {}
        }
        val pane = box.node.getChildren.asScala.collectFirst { case pane: ScrollPane => pane }
        assert(pane.exists(_ eq editor.view.node))
        assert(editor.view.textBlock(NodeId("p0")).map(_.plainText).contains("Hallo Welt"))
        assert(!editor.input.isDisposed)
        val input = editor.input
        val view  = editor.view
        weakInput = new WeakReference(input)
        weakPane = new WeakReference(pane.get)
        Runtime.unmount(root)
        assert(input.isDisposed)
        assert(view.isDisposed)
      }
    finally fixture.dispose()
    FxTestRuntime.assertCollectable(weakInput, weakPane)
  }

  test("asking for the view or the input before mounting is an error") {
    val fixture = new FxInputFixture(FxInputFixture.twoParagraphs)
    try
      val editor = new FxEditableComponent(fixture.session, FxStandardViews.support)
      assertThrows[IllegalStateException](editor.view)
      assertThrows[IllegalStateException](editor.input)
    finally fixture.dispose()
  }
