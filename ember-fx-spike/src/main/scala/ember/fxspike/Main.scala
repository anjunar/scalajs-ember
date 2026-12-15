package ember.fxspike

import com.anjunar.scalaee.ui.javafx.component.FxRuntime

/** Spike S-FX1 of `docs/JAVAFX-PLAN.md`: a throwaway JavaFX editor over Ember's `EditorSession`.
  *
  * Not a product and not published. It answers three questions before FX3 builds the real surface:
  * does a `TextFlow` per paragraph carry a caret, a selection and an input method; how fast is a
  * keystroke from event to the next layout pulse; and how does it scroll with 1,000 and 10,000
  * paragraphs.
  *
  * {{{
  * sbt --server "ember-fx-spike/run"                         # 1,000 paragraphs, by hand
  * sbt --server "ember-fx-spike/run --paragraphs 10000"
  * sbt --server "ember-fx-spike/run --paragraphs 10000 --bench --out target/s-fx1-10000.txt"
  * }}}
  *
  * `--bench` types, splits, joins and scrolls by itself, prints what it measured and closes the
  * window.
  */
object Main:

  def main(args: Array[String]): Unit =
    val startedAt = System.nanoTime()
    val options   = SpikeOptions.parse(args.toVector)
    if options.pulseLog then
      // Read when the toolkit starts: every pulse, with the render thread's painting and presenting.
      System.setProperty("javafx.pulseLogger", "true")
      System.setProperty("javafx.pulseLogger.threshold", "0")
    FxRuntime.launch(
      s"Ember on JavaFX: spike S-FX1 (${options.paragraphs} paragraphs)",
      width = options.width,
      height = options.height
    )(new SpikeApp(options, startedAt))

/** The command line. */
final case class SpikeOptions(
    paragraphs: Int = 1000,
    bench: Boolean = false,
    check: Boolean = false,
    screen: Boolean = true,
    out: Option[String] = None,
    pulseLog: Boolean = false,
    cull: Boolean = true,
    width: Double = 1100,
    height: Double = 800
)

object SpikeOptions:

  def parse(args: Vector[String]): SpikeOptions =
    args match
      case "--paragraphs" +: value +: rest => parse(rest).copy(paragraphs = value.toInt)
      case "--bench" +: rest               => parse(rest).copy(bench = true)
      case "--check" +: rest               => parse(rest).copy(check = true)
      case "--out" +: value +: rest        => parse(rest).copy(out = Some(value))
      case "--pulse-log" +: rest           => parse(rest).copy(pulseLog = true)
      case "--no-cull" +: rest             => parse(rest).copy(cull = false)
      case "--width" +: value +: rest      => parse(rest).copy(width = value.toDouble)
      case "--height" +: value +: rest     => parse(rest).copy(height = value.toDouble)
      case Vector()                        => SpikeOptions()
      case other                           =>
        sys.error(
          s"Unknown arguments: ${other.mkString(" ")}. " +
            "Use --paragraphs N, --no-cull, --bench, --check, --out FILE, --pulse-log, --width W, --height H."
        )
