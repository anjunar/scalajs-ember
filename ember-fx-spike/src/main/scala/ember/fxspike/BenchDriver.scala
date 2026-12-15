package ember.fxspike

import ember.editor.core.*
import javafx.animation.PauseTransition
import javafx.application.Platform
import javafx.beans.property.StringProperty
import javafx.scene.input.{InputMethodEvent, InputMethodHighlight, InputMethodTextRun, KeyCode, KeyEvent}
import javafx.util.Duration

import java.nio.file.{Files, Path}
import scala.collection.mutable
import scala.jdk.CollectionConverters.*

/** The status line by hand, and the scripted run of `--bench`.
  *
  * The script fires real JavaFX events at the editor, one per pulse: the next one goes out when the
  * probe has taken the sample of the one before. So every number is one action on its own, the way
  * a person types, not a burst the pulse would merge.
  */
final class BenchDriver(
    options: SpikeOptions,
    startedAt: Long,
    editor: SpikeEditor,
    content: EditorContent,
    probe: LatencyProbe,
    status: StringProperty
):

  import LatencyProbe.*

  private enum Step:
    case Act(kind: String, run: () => Unit)
    case Now(run: () => Unit)
    case Wait(millis: Int)

  private val steps                   = mutable.Queue.empty[Step]
  private val checks                  = Vector.newBuilder[String]
  private var startup: Vector[String] = Vector.empty
  private var firstFrame              = 0L

  def start(): Unit =
    probe.begin("first layout")
    probe.onSample = sample =>
      if firstFrame == 0L then
        firstFrame = System.nanoTime() - startedAt
        startup = editor.timings.map((name, nanos) => s"$name ${millis(nanos)} ms") ++ Vector(
          s"build ${content.paragraphCount} paragraph views ${millis(content.buildNanos)} ms",
          s"first layout pulse ${millis(sample.layout)} ms",
          s"main to first layout ${millis(firstFrame)} ms"
        )
        if options.bench then Platform.runLater(() => script())
        else showStatus(sample)
      else if options.bench then Platform.runLater(() => advance())
      else showStatus(sample)

  private def showStatus(sample: Sample): Unit =
    val composing = content.composing.map(text => s" · composing \"$text\"").getOrElse("")
    status.set(
      s"${content.paragraphCount} paragraphs${if options.cull then "" else " (no cull)"} · " +
        s"${sample.kind}: ${millis(sample.total)} ms to layout " +
        s"(model ${millis(sample.model)}, view ${millis(sample.view)}, layout ${millis(sample.layout)}), " +
        s"frame interval ${millis(sample.interval)} ms · startup ${millis(firstFrame)} ms$composing"
    )

  // -----------------------------------------------------------------------------------------
  // The script
  // -----------------------------------------------------------------------------------------

  private val sentence = "Größere Äpfel über die Straße tragen, sagt Ember. "

  private def typed(character: String): KeyEvent =
    new KeyEvent(KeyEvent.KEY_TYPED, character, "", KeyCode.UNDEFINED, false, false, false, false)

  private def pressed(code: KeyCode, shift: Boolean = false, shortcut: Boolean = false): KeyEvent =
    new KeyEvent(
      KeyEvent.KEY_PRESSED,
      KeyEvent.CHAR_UNDEFINED,
      "",
      code,
      shift,
      shortcut,
      false,
      false
    )

  private def fire(event: javafx.event.Event): Unit = content.fireEvent(event)

  private def act(kind: String)(run: => Unit): Unit = steps += Step.Act(kind, () => run)

  private def now(run: => Unit): Unit = steps += Step.Now(() => run)

  private def typeText(kind: String, text: String): Unit =
    text
      .codePoints()
      .toArray
      .foreach(cp => act(kind)(fire(typed(new String(Character.toChars(cp))))))

  private def compose(kind: String, composed: String): Unit =
    act(kind) {
      val run = new InputMethodTextRun(composed, InputMethodHighlight.UNSELECTED_RAW)
      fire(
        new InputMethodEvent(
          InputMethodEvent.INPUT_METHOD_TEXT_CHANGED,
          java.util.List.of(run),
          "",
          composed.length
        )
      )
    }

  private def commit(kind: String, committed: String): Unit =
    act(kind)(
      fire(
        new InputMethodEvent(
          InputMethodEvent.INPUT_METHOD_TEXT_CHANGED,
          java.util.List.of[InputMethodTextRun](),
          committed,
          committed.length
        )
      )
    )

  /** The text of the block at an index of the root. */
  private def blockText(index: Int): String =
    val doc = editor.session.document
    doc
      .childrenOf(doc.rootId)
      .lift(index)
      .toVector
      .flatMap(doc.childrenOf)
      .flatMap(doc.node)
      .collect { case text: TextNode =>
        text.text
      }
      .mkString

  private def check(name: String)(ok: => Boolean): Unit =
    now(checks += s"$name: ${if ok then "ok" else "FAILED"}")

  private def script(): Unit =
    val count  = content.paragraphCount
    val middle = count / 2
    val pane   = content.scrollPane.nn

    steps += Step.Wait(500)
    // Warm-up: the JIT has seen none of this yet.
    act("warm-up")(content.placeCaret(1, 5))
    typeText("warm-up", sentence * 4)
    (1 to 30).foreach { _ =>
      act("warm-up")(fire(pressed(KeyCode.ENTER)))
      act("warm-up")(fire(pressed(KeyCode.BACK_SPACE)))
    }
    (1 to 50).foreach(_ => act("warm-up")(fire(pressed(KeyCode.DOWN))))
    now(probe.reset())

    // Typing in the middle of the document.
    var before = ""
    act("caret")(content.placeCaret(middle, 10))
    now { before = blockText(middle) }
    val typedText = sentence * 8
    typeText("typing", typedText)
    check("typing reaches the document")(
      blockText(middle) == before.take(10) + typedText + before.drop(10)
    )

    // Splitting and joining paragraphs: the block list changes.
    (1 to 60).foreach { _ =>
      act("enter")(fire(pressed(KeyCode.ENTER)))
      act("backspace")(fire(pressed(KeyCode.BACK_SPACE)))
    }
    check("enter and backspace leave the paragraph count")(content.paragraphCount == count)

    // A bold word, and back.
    (1 to 5).foreach(_ => act("caret")(fire(pressed(KeyCode.LEFT, shift = true))))
    (1 to 20).foreach(_ => act("format")(fire(pressed(KeyCode.B, shortcut = true))))

    // Undo and redo.
    var afterTyping = ""
    now { afterTyping = blockText(middle) }
    (1 to 40).foreach(_ => act("undo")(fire(pressed(KeyCode.Z, shortcut = true))))
    (1 to 40).foreach(_ => act("redo")(fire(pressed(KeyCode.Y, shortcut = true))))
    check("40 undos and 40 redos come back to the same text")(blockText(middle) == afterTyping)

    // An input method composition, as Windows' Japanese IME sends it: one undo step.
    act("caret")(content.placeCaret(middle, Int.MaxValue))
    var beforeIme = ""
    now { beforeIme = blockText(middle) }
    (1 to 10).foreach { _ =>
      Vector("k", "か", "かn", "かん", "かんj", "かんじ").foreach(compose("ime-compose", _))
      commit("ime-commit", "漢字")
    }
    check("ten compositions reach the document")(blockText(middle).endsWith("漢字" * 10))
    act("undo")(fire(pressed(KeyCode.Z, shortcut = true)))
    check("one undo takes one composition back")(blockText(middle) == beforeIme + "漢字" * 9)

    // The caret down through the document: the view scrolls with it.
    (1 to 200).foreach(_ => act("caret-down")(fire(pressed(KeyCode.DOWN))))

    // Scrolling: small steps from top to bottom, then jumps.
    act("scroll")(pane.setVvalue(0))
    (1 to 300).foreach(i => act("scroll")(pane.setVvalue(i / 300.0)))
    (1 to 30).foreach(i => act("scroll-jump")(pane.setVvalue(if i % 2 == 1 then 0.0 else 1.0)))

    now(finish())
    advance()

  private def advance(): Unit =
    var waiting = false
    while !waiting && steps.nonEmpty do
      steps.dequeue() match
        case Step.Now(run) => run()
        case Step.Wait(ms) =>
          waiting = true
          val pause = new PauseTransition(Duration.millis(ms))
          pause.setOnFinished(_ => advance())
          pause.play()
        case Step.Act(kind, run) =>
          waiting = true
          probe.begin(kind)
          run()

  // -----------------------------------------------------------------------------------------
  // The report
  // -----------------------------------------------------------------------------------------

  private def countNodes(node: javafx.scene.Node): Int = node match
    case parent: javafx.scene.Parent =>
      1 + parent.getChildrenUnmodifiable.asScala.iterator.map(countNodes).sum
    case _ => 1

  private def finish(): Unit =
    System.gc()
    System.gc()
    val runtime = Runtime.getRuntime
    val heap    = (runtime.totalMemory - runtime.freeMemory) / (1024.0 * 1024.0)
    val nodes   = countNodes(content)
    val header  =
      Vector(
        s"S-FX1 bench: ${content.paragraphCount} paragraphs, cull ${
            if options.cull then "on" else "off"
          }, " +
          s"${java.time.Instant.now()}",
        s"java ${System.getProperty("java.version")} (${System.getProperty("java.vm.name")}), " +
          s"javafx ${System.getProperty("javafx.runtime.version")}, ${System.getProperty("os.name")}, " +
          s"${runtime.availableProcessors} processors",
        s"startup: ${startup.mkString(", ")}",
        f"heap after GC: $heap%.1f MiB, scene nodes under the editor: $nodes, visible flows at the end: ${content.visibleFlows}",
        "",
        "milliseconds, median / p95 / max",
        f"${"action"}%-12s ${"n"}%5s  ${"model"}%-22s ${"view"}%-22s ${"layout"}%-22s ${"to layout"}%-22s ${"pulse interval"}%-22s"
      )
    val rows = probe.kinds.map { kind =>
      val samples = probe.of(kind)
      f"$kind%-12s ${samples.length}%5d  ${summary(samples.map(_.model))}%-22s ${summary(samples.map(_.view))}%-22s " +
        f"${summary(samples.map(_.layout))}%-22s ${summary(samples.map(_.total))}%-22s ${summary(samples.map(_.interval))}%-22s"
    }
    val report =
      (header ++ rows ++ Vector("", "checks:") ++ checks.result().map("  " + _)).mkString("\n")
    println(report)
    options.out.foreach { out =>
      val path = Path.of(out)
      Option(path.toAbsolutePath.getParent).foreach(Files.createDirectories(_))
      Files.writeString(path, report + "\n")
      println(s"written to ${path.toAbsolutePath}")
    }
    Platform.exit()
