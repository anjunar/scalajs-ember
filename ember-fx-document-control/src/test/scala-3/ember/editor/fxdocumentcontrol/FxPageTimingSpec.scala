package ember.editor.fxdocumentcontrol

import com.anjunar.scalaee.ui.component.{AbstractComponent, Runtime}
import com.anjunar.scalaee.ui.javafx.component.FxRuntime
import com.anjunar.scalaee.ui.javafx.layout.VBox
import com.anjunar.scalaee.ui.javafx.stage.SceneComponent
import ember.editor.actions.*
import ember.editor.core.*
import ember.editor.fxpage.FxPageViews
import ember.editor.fxtestkit.FxTestRuntime
import ember.editor.json.DocumentJson
import ember.editor.pageactions.PageActions
import ember.editor.richtext.Flow
import javafx.application.Platform
import javafx.event.Event
import javafx.scene.input.{KeyCode, KeyEvent}
import javafx.stage.Stage
import org.scalatest.{Args, Status}
import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.{Files, Path, StandardOpenOption}
import java.util.concurrent.{CountDownLatch, TimeUnit}
import scala.collection.mutable

/** The timing run of WL5.6 on JavaFX (docs/WORD-LEVEL-PLAN.md, 5.7.9): typing in a document of 300
  * pages and more in `FxDocumentEditor` with pages, the toolbar, the status bar and the ruler. Each
  * keystroke is a key event at the view, one at a time, timed from the event to the end of the
  * layout pulse that shows it (the frame goes to the render thread right after); the median must
  * stay within a frame of 16.7 ms.
  *
  * Not part of the suite: it runs only with `-Dember.timing=true`, given to ScalaTest after `--` or
  * as a system property (see the README), alone, under the load-run lock and on the performance
  * cores. Results go to `target/ember-fx-page-timings.jsonl`.
  */
final class FxPageTimingSpec extends AnyFunSuite:

  // The switches of the run, from ScalaTest's arguments (`-- -Dember.timing=true`) or the system
  // properties: an argument needs no quotes in a command line, where sbt on Windows refuses them.
  @volatile private var switches = Map.empty[String, String]

  override def run(testName: Option[String], args: Args): Status =
    switches = args.configMap.collect { case (key, value: String) => key -> value }
    super.run(testName, args)

  private def switch(key: String): Option[String] = switches.get(key).orElse(sys.props.get(key))

  private def fx[A](body: => A): A = FxTestRuntime.runOnFxAndWait(120L)(body)

  test("Typing in 300 pages stays within a frame (WL5.6)"):
    assume(switch("ember.timing").contains("true"), "a timing run: -Dember.timing=true")
    val options = FxDocumentEditorOptions(
      text = ActionText.German,
      view = DocumentViewOption.Page,
      pages = Some(FxPageViews.pages()),
      additions = Vector(PageActions)
    )
    val paragraphs = switch("ember.timing.paragraphs").map(_.toInt).getOrElse(3000)
    val schema     = FxDocumentEditor.create(None, options).toOption.get.session.document.schema
    val json       = DocumentJson
      .encodeToString(
        FxProse
          .document(schema, paragraphs)
          .fold(violations => fail(violations.map(_.render).mkString("; ")), identity),
        options.profileInUse.json
      )
      .fold(errors => fail(errors.map(_.message).mkString("; ")), identity)

    var stage: Stage             = null
    var root: AbstractComponent  = null
    var editor: FxDocumentEditor = null
    val began                    = System.nanoTime()
    fx {
      stage = new Stage()
      root = FxRuntime.mountRootStage(stage, "Timing", 1280, 900, show = true)(new VBox)
      val box = root.children.head.asInstanceOf[SceneComponent].children.head.asInstanceOf[VBox]
      editor = FxDocumentEditor.create(Some(json), options).fold(error => fail(error), identity)
      Runtime.mount(editor, box)
    }
    def settle(): Unit = (1 to 3).foreach { _ =>
      fx(FxTestRuntime.forceCssAndLayout(stage.getScene.getRoot))
      Thread.sleep(30)
    }
    settle()
    val mounted = (System.nanoTime() - began) / 1e6
    try
      val scene = fx(stage.getScene)

      // One permanent listener ends the open sample at the end of the layout pulse.
      @volatile var open: Long           = 0L
      @volatile var done: CountDownLatch = null
      val samples                        = mutable.ArrayBuffer.empty[Double]
      val ended: Runnable                = () =>
        if open != 0L then
          samples += (System.nanoTime() - open) / 1e6
          open = 0L
          if done != null then done.countDown()
      fx(scene.addPostLayoutPulseListener(ended))

      def key(character: String): Unit =
        val latch = new CountDownLatch(1)
        done = latch
        fx {
          open = System.nanoTime()
          Event.fireEvent(
            editor.editor.view.content,
            new KeyEvent(
              KeyEvent.KEY_TYPED,
              character,
              "",
              KeyCode.UNDEFINED,
              false,
              false,
              false,
              false
            )
          )
          Platform.requestNextPulse()
        }
        assert(latch.await(10, TimeUnit.SECONDS), "no pulse after a key")
        Thread.sleep(20)

      def blocks: Vector[NodeId] =
        fx(editor.session.document.childrenOf(editor.session.document.rootId))
      def textOf(block: NodeId): Vector[TextNode] = fx {
        val document = editor.session.document
        Flow
          .runs(document, block)
          .flatMap(document.node)
          .collect { case run: TextNode => run }
          .toVector
      }
      def pagesOf(block: NodeId): Vector[Int] = fx {
        FxPageViews
          .column(editor.editor.view)
          .fold(Vector.empty[Int])(column =>
            column.layout.pages.zipWithIndex.collect {
              case (page, at)
                  if page.regions
                    .flatMap(_.columns)
                    .flatMap(_.fragments)
                    .exists(_.block == block) =>
                at
            }
          )
      }
      def typeAt(block: NodeId, offset: Int, text: String): Vector[Double] =
        val runs = textOf(block)
        fx {
          var left = offset
          val run  = runs
            .find { run =>
              if left <= run.text.length then true
              else
                left -= run.text.length
                false
            }
            .getOrElse(runs.last)
          editor.session.update(
            _.select(
              RangeSelection.caret(Point.textBefore(run.id, math.min(left, run.text.length)))
            ): Unit
          ): Unit
          editor.focus()
          editor.editor.view.revealCaret()
        }
        settle()
        Thread.sleep(300)
        samples.clear()
        text.foreach(character => key(character.toString))
        samples.toVector

      val pages = fx(editor.pages.get.pageCount)
      assert(pages >= 300, s"$pages pages")
      val middle = pages / 2
      val ids    = blocks
      // A paragraph whole on the middle page, and one across an edge nearest to it.
      val placed = ids.iterator
        .drop(ids.length * 2 / 5)
        .take(ids.length / 5)
        .map(id => id -> pagesOf(id))
        .toVector
      val whole = placed.filter(_._2.length == 1).minBy((_, on) => math.abs(on.head - middle))._1
      val split = placed.filter(_._2.length == 2).minBy((_, on) => math.abs(on.head - middle))._1
      val text  = "Die schnelle Eingabe in der Mitte des Dokuments. "

      val warmUp = typeAt(whole, 10, text)
      val rows   = Vector(
        "paragraph on one page"                 -> typeAt(whole, 40, text),
        "paragraph on two pages, on the first"  -> typeAt(split, 20, text),
        "paragraph on two pages, on the second" -> typeAt(
          split,
          textOf(split).map(_.text.length).sum - 20,
          text
        )
      )
      // The baseline, not judged: the same editor and document in the flow view, the same paragraph.
      assert(!fx(editor.showPages(false)))
      settle()
      val flow = typeAt(whole, 40, text)

      def quantile(values: Vector[Double], q: Double): Double =
        val sorted = values.sorted
        sorted(math.min(sorted.length - 1, math.floor(q * (sorted.length - 1)).toInt))
      // JSON wants a point, whatever the machine's locale.
      def number(value: Double): String = String.format(java.util.Locale.ROOT, "%.2f", value)
      def summary(values: Vector[Double]): String =
        val median = number(quantile(values, 0.5))
        val p95    = number(quantile(values, 0.95))
        s"""{"median":$median,"p95":$p95,"worst":${number(values.max)},"count":${values.length}}"""
      val out = Path.of("target", "ember-fx-page-timings.jsonl")
      Files.createDirectories(out.getParent)
      val at    = java.time.Instant.now()
      val lines =
        s"""{"at":"$at","engine":"javafx","what":"setup","paragraphs":$paragraphs,"pages":$pages,"mountedMillis":${mounted.round},"warmUp":${summary(
            warmUp
          )},"java":"${System.getProperty("java.version")}"}""" +:
          rows.map((what, values) =>
            s"""{"at":"$at","engine":"javafx","what":"$what","pages":$pages,"total":${summary(
                values
              )}}"""
          ) :+
          s"""{"at":"$at","engine":"javafx","what":"flow view, the same paragraph","pages":$pages,"total":${summary(
              flow
            )}}"""
      Files.writeString(
        out,
        lines.mkString("", "\n", "\n"),
        StandardOpenOption.CREATE,
        StandardOpenOption.APPEND
      )
      lines.foreach(line => info(line))
      rows.foreach((what, values) =>
        assert(quantile(values, 0.5) < 16.7, s"$what: median ${quantile(values, 0.5)} ms")
      )
      fx(scene.removePostLayoutPulseListener(ended))
    finally
      fx {
        if root != null && !root.isDisposed then Runtime.unmount(root)
        stage.close()
      }
