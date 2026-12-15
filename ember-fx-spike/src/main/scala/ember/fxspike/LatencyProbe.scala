package ember.fxspike

import javafx.application.Platform

import scala.collection.mutable

/** What one user action cost, from the event to the end of the next layout pulse.
  *
  * JavaFX has no public "frame presented" hook. The post-layout pulse listener runs after CSS and
  * layout and right before the scene graph is handed to the render thread, so "event to layout
  * pulse" is the latency up to the frame being produced; the render thread's own time shows in the
  * interval between pulses, since a pulse waits for the previous frame.
  */
final class LatencyProbe:

  import LatencyProbe.*

  private final class Mark(val kind: String, val began: Long):
    var viewStart: Long   = 0L
    var viewEnd: Long     = 0L
    var layoutStart: Long = 0L

  private var pending: Mark | Null = null
  private var lastPulse: Long      = 0L
  private val samples = mutable.LinkedHashMap.empty[String, mutable.ArrayBuffer[Sample]]

  /** Called after a sample has been taken, on the FX thread. */
  var onSample: Sample => Unit = _ => ()

  /** Opens a sample, unless one is open: the first event before a pulse is the one waited on. */
  def begin(kind: String): Unit =
    if pending == null then pending = new Mark(kind, System.nanoTime())
    Platform.requestNextPulse()

  /** The pre-layout pulse listener: where CSS and layout of the pulse begin. */
  def preLayout(): Unit =
    val mark = pending
    if mark != null then mark.layoutStart = System.nanoTime()

  def viewStarted(): Unit =
    val mark = pending
    if mark != null && mark.viewStart == 0L then mark.viewStart = System.nanoTime()

  def viewFinished(): Unit =
    val mark = pending
    if mark != null then mark.viewEnd = System.nanoTime()

  /** The post-layout pulse listener. */
  def pulse(): Unit =
    val now      = System.nanoTime()
    val interval = if lastPulse == 0L then 0L else now - lastPulse
    lastPulse = now
    val mark = pending
    if mark != null then
      pending = null
      val model  = if mark.viewStart == 0L then 0L else mark.viewStart - mark.began
      val view   = if mark.viewStart == 0L then 0L else mark.viewEnd - mark.viewStart
      val layout = if mark.layoutStart == 0L then 0L else now - mark.layoutStart
      val sample = Sample(mark.kind, model, view, layout, now - mark.began, interval)
      samples.getOrElseUpdate(mark.kind, mutable.ArrayBuffer.empty) += sample
      onSample(sample)

  def kinds: Vector[String] = samples.keys.toVector

  def of(kind: String): Vector[Sample] = samples.get(kind).map(_.toVector).getOrElse(Vector.empty)

  def last(kind: String): Option[Sample] = samples.get(kind).flatMap(_.lastOption)

  def reset(): Unit = samples.clear()

object LatencyProbe:

  /** One action: `model` is the event to the session's commit (the command, the transforms, the
    * history), `view` the commit to the patched `TextFlow`s, `layout` the CSS and layout pass of
    * the pulse, `total` the event to the end of that pass, `interval` the time since the pulse
    * before. `total` minus the other three is the wait for the pulse, which JavaFX ticks at 60 Hz.
    */
  final case class Sample(
      kind: String,
      model: Long,
      view: Long,
      layout: Long,
      total: Long,
      interval: Long
  )

  def millis(nanos: Long): String = f"${nanos / 1e6}%.2f"

  def percentile(values: Vector[Long], p: Double): Long =
    if values.isEmpty then 0L
    else
      val sorted = values.sorted
      sorted(math.min(sorted.length - 1, math.ceil(p * sorted.length).toInt - 1).max(0))

  /** `median / p95 / max` in milliseconds. */
  def summary(values: Vector[Long]): String =
    if values.isEmpty then "-"
    else
      s"${millis(percentile(values, 0.5))} / ${millis(percentile(values, 0.95))} / ${millis(values.max)}"
