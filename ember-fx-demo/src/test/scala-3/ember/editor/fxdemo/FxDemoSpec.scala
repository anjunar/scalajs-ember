package ember.editor.fxdemo

import com.anjunar.scalaee.ui.component.Runtime
import com.anjunar.scalaee.ui.javafx.component.FxRuntime
import ember.editor.core.TextNode
import ember.editor.fxtestkit.FxTestRuntime
import javafx.stage.Stage
import org.scalatest.funsuite.AnyFunSuite

/** The demo's view in a window: it shows the sample, submits it, refuses an empty body and switches
  * modes.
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
