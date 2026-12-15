package ember.editor.fxstandard

import com.anjunar.scalaee.ui.component.Runtime
import com.anjunar.scalaee.ui.javafx.component.FxRuntime
import com.anjunar.scalaee.ui.javafx.layout.VBox
import com.anjunar.scalaee.ui.javafx.stage.SceneComponent
import ember.editor.core.*
import ember.editor.fx.*
import ember.editor.fx.FxEditorComponent.documentView
import ember.editor.fxtestkit.FxTestRuntime
import javafx.scene.control.ScrollPane
import javafx.stage.Stage
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import java.lang.ref.WeakReference
import scala.jdk.CollectionConverters.*

/** The view as a component of Scala EE UI's JavaFX runtime: added by the DSL, disposed with its
  * parent.
  */
final class FxEditorComponentSpec extends AnyFlatSpec with Matchers {

  "The editor component" should "mount in Scala EE UI's JavaFX DSL, follow its session, and go with its parent" in {
    val session                    = FxFixture.session(FxFixture.twoParagraphs)
    var editor: FxEditorComponent  = null
    var weakView: WeakReference[?] = null
    var weakPane: WeakReference[?] = null

    FxTestRuntime.runOnFxAndWait() {
      val stage     = new Stage()
      val stageComp = FxRuntime.mountRootStage(stage, "Ember", 640, 480, show = false) {
        new VBox
      }
      val scene = stageComp.children.head.asInstanceOf[SceneComponent]
      val box   = scene.children.head.asInstanceOf[VBox]
      com.anjunar.scalaee.ui.dsl.DslLayer.renderInto(box) {
        editor = documentView(session, FxStandardViews.support) {}
      }
      val pane = box.node.getChildren.asScala.collectFirst { case pane: ScrollPane => pane }
      pane shouldBe defined
      (pane.get eq editor.view.node) shouldBe true
      editor.view.textBlock(NodeId("p0")).map(_.plainText) shouldBe Some("Hallo")

      session.update(_.spliceText(NodeId("t0"), 5, 0, "!"): Unit).isRight shouldBe true
      editor.view.textBlock(NodeId("p0")).map(_.plainText) shouldBe Some("Hallo!")

      weakView = new WeakReference(editor.view)
      weakPane = new WeakReference(pane.get)
      val view = editor.view
      Runtime.unmount(stageComp)
      view.isDisposed shouldBe true
      editor = null
    }
    session.dispose()
    FxTestRuntime.assertCollectable(weakView, weakPane)
  }
}
