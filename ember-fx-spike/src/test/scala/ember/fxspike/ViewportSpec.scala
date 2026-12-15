package ember.fxspike

import com.anjunar.scalaee.ui.javafx.component.FxRuntime
import javafx.application.Platform
import javafx.stage.Stage
import org.scalatest.funsuite.AnyFunSuite

import scala.concurrent.duration.*
import scala.concurrent.{Await, Promise}

/** The window after scrolling: the spike's `--check` script in a real stage, by the scroll bar's
  * value, by wheel events and by a click and typing after scrolling. Each step must show the
  * paragraphs the viewport is over: visible, laid out, and dark pixels in a snapshot of the scene.
  *
  * JavaFX 25 has no headless platform, so this needs a display; without one the test is canceled.
  * The first hand test found the white screen this guards against (appendix F, F-FX1-8).
  */
final class ViewportSpec extends AnyFunSuite:

  private lazy val toolkit: Boolean =
    try
      Platform.startup(() => ())
      Platform.setImplicitExit(false)
      true
    catch case _: UnsupportedOperationException => false

  private def check(options: SpikeOptions): Vector[String] =
    assume(toolkit, "no display for JavaFX")
    val result = Promise[Vector[String]]()
    Platform.runLater { () =>
      val stage = new Stage()
      FxRuntime.mountRootStage(stage, s"ViewportSpec (${options.paragraphs})", 1100, 800)(
        new SpikeApp(
          options,
          System.nanoTime(),
          checks =>
            stage.close()
            result.success(checks)
        )
      )
    }
    Await.result(result.future, 3.minutes)

  for (paragraphs, cull) <- Vector((1000, true), (1000, false), (10000, true)) do
    test(s"$paragraphs paragraphs, cull ${
        if cull then "on" else "off"
      }: the view shows text after scrolling") {
      val checks =
        check(SpikeOptions(paragraphs = paragraphs, check = true, screen = false, cull = cull))
      assert(checks.length >= 14, checks.mkString("\n"))
      assert(
        checks.forall(_.endsWith(": ok")) && checks.forall(!_.contains("FAILED")),
        checks.mkString("\n")
      )
    }
