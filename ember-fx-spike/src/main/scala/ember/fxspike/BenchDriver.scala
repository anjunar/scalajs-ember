package ember.fxspike

import ember.editor.core.*
import javafx.animation.PauseTransition
import javafx.application.Platform
import javafx.beans.property.StringProperty
import javafx.geometry.Point2D
import javafx.scene.image.Image
import javafx.scene.input.{InputMethodEvent, InputMethodHighlight, InputMethodTextRun, KeyCode, KeyEvent, MouseButton, MouseEvent, ScrollEvent}
import javafx.scene.robot.Robot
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
    status: StringProperty,
    done: Vector[String] => Unit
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
        else if options.check then Platform.runLater(() => checkScript())
        else showStatus(sample)
      else if options.bench || options.check then Platform.runLater(() => advance())
      else showStatus(sample)

  private def showStatus(sample: Sample): Unit =
    val composing = content.composing.map(text => s" · composing \"$text\"").getOrElse("")
    status.set(
      s"${content.paragraphCount} paragraphs${if options.cull then "" else " (no cull)"} · " +
        s"${sample.kind}: ${millis(sample.total)} ms to layout " +
        s"(model ${millis(sample.model)}, view ${millis(sample.view)}, layout ${millis(sample.layout)}), " +
        s"frame interval ${
            if sample.interval == 0 then "- (no frame before)" else millis(sample.interval) + " ms"
          } · startup ${millis(firstFrame)} ms$composing"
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

    // What the window shows after scrolling.
    viewportChecks()

    now(finish())
    advance()

  /** `--check`: only what the window shows, then the report. */
  private def checkScript(): Unit =
    steps += Step.Wait(500)
    viewportChecks()
    now(finish())
    advance()

  /** Scrolls by the scroll bar's value and by the wheel, and after each step looks at the viewport:
    * the flows in it must be visible and have a height, and its pixels must show text, both on the
    * screen (the window must be in front) and in a snapshot of the scene.
    */
  private def viewportChecks(): Unit =
    val pane = content.scrollPane.nn
    now(
      Option(content.getScene)
        .map(_.getWindow)
        .collect { case stage: javafx.stage.Stage => stage }
        .foreach(_.toFront())
    )
    Vector(0.0, 0.004, 0.1, 0.37, 0.8, 1.0, 0.5).foreach { value =>
      act("check")(pane.setVvalue(value))
      viewportCheckStep(s"scroll bar at $value")
    }
    (1 to 3).foreach { step =>
      act("check")(fire(wheel(-120)))
      viewportCheckStep(s"wheel down $step")
    }
    act("check")(fire(wheel(360)))
    viewportCheckStep("wheel up")
    // A click after scrolling puts the caret where the click was, and typing lands there.
    var clicked    = -1
    var clickAt    = new Point2D(0, 0)
    var textBefore = ""
    var scrolledTo = 0.0
    act("check")(pane.setVvalue(0.5))
    steps += Step.Wait(300)
    now {
      val (index, point) = content.clickTarget
      clicked = index
      clickAt = point
      textBefore = blockText(index)
      scrolledTo = pane.getVvalue
    }
    act("check")(fire(mouse(MouseEvent.MOUSE_PRESSED, clickAt)))
    act("check")(fire(mouse(MouseEvent.MOUSE_RELEASED, clickAt)))
    steps += Step.Wait(300)
    now {
      val caret = content.caretInView
      val under = caret.exists(box =>
        box.getMinY <= clickAt.getY && box.getMaxY >= clickAt.getY &&
          math.abs(box.getCenterX - clickAt.getX) < 12
      )
      checks += f"click after scrolling: caret ${caret.fold("not in view")(box =>
          f"at ${box.getCenterX}%.0f,${box.getMinY}%.0f"
        )}, click at ${clickAt.getX}%.0f,${clickAt.getY}%.0f: ${if under then "ok" else "FAILED"}"
    }
    act("check")(fire(typed("Q")))
    steps += Step.Wait(300)
    now {
      val after = blockText(clicked)
      val ok    = after.length == textBefore.length + 1 && after.contains("Q") &&
        content.caretInView.isDefined && math.abs(pane.getVvalue - scrolledTo) < 1e-9
      val outcome = if ok then "ok" else s"FAILED ($after)"
      checks += s"typing at the click (paragraph $clicked): $outcome"
    }
    viewportCheckStep("after the click")
    act("check")(fire(pressed(KeyCode.DOWN)))
    act("check")(fire(typed("x")))
    viewportCheckStep("typing after scrolling")

  private def mouse(kind: javafx.event.EventType[MouseEvent], at: Point2D): MouseEvent =
    val screen = content.localToScreen(content.sceneToLocal(at))
    new MouseEvent(
      kind,
      at.getX,
      at.getY,
      screen.getX,
      screen.getY,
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

  private def viewportCheckStep(label: String): Unit =
    steps += Step.Wait(300)
    now(viewportCheck(label))

  private def wheel(deltaY: Double): ScrollEvent =
    val bounds = content.localToScreen(content.getLayoutBounds)
    new ScrollEvent(
      ScrollEvent.SCROLL,
      100,
      100,
      bounds.getMinX + 100,
      bounds.getMinY + 100,
      false,
      false,
      false,
      false,
      false,
      false,
      0,
      deltaY,
      0,
      deltaY,
      ScrollEvent.HorizontalTextScrollUnits.NONE,
      0,
      ScrollEvent.VerticalTextScrollUnits.LINES,
      -deltaY / 40,
      0,
      null
    )

  /** The share of dark pixels in an image: text, not white paper. */
  private def darkShare(image: Image): Double =
    val reader = image.getPixelReader
    val width  = image.getWidth.toInt
    val height = image.getHeight.toInt
    var dark   = 0
    for y <- 0 until height; x <- 0 until width do
      val argb = reader.getArgb(x, y)
      if ((argb >> 16) & 0xff) + ((argb >> 8) & 0xff) + (argb & 0xff) < 384 then dark += 1
    if width * height == 0 then 0.0 else dark.toDouble / (width * height)

  private def viewportCheck(label: String): Unit =
    val pane                    = content.scrollPane.nn
    val (inView, hidden, empty) = content.viewportFlows
    val viewport                = Option(pane.lookup(".viewport")).getOrElse(pane)
    // The screen needs the window in front; the test looks at the scene's snapshot only.
    val onScreen =
      Option.when(options.screen) {
        val screen = viewport.localToScreen(viewport.getLayoutBounds)
        darkShare(
          new Robot()
            .getScreenCapture(
              null,
              screen.getMinX,
              screen.getMinY,
              screen.getWidth,
              screen.getHeight,
              false
            )
        )
      }
    val inSnapshot = darkShare(viewport.snapshot(null, null))
    val height     = content.heightMatches
    val ok         = height && inView > 0 && hidden == 0 && empty == 0 &&
      onScreen.forall(_ > 0.005) && inSnapshot > 0.005
    val text =
      onScreen.fold("")(share => f"${share * 100}%.1f%% of the screen, ") +
        f"${inSnapshot * 100}%.1f%% of a snapshot"
    checks += s"$label: $inView flows in view, $hidden hidden, $empty empty, " +
      s"height ${if height then "right" else "WRONG"}, text $text: ${if ok then "ok" else "FAILED"}"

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
    done(checks.result())
