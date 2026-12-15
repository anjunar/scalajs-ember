package ember.editor.fx

import javafx.scene.layout.Region

/** Where text behind a tab lines up at a stop: by its start, centre, end or decimal separator. */
enum FxTabAlign:
  case Start, Center, End, Decimal

/** What fills the space a tab spans. */
enum FxTabLeader:
  case Blank, Dots, Dashes, Line, Thick, MiddleDots

/** A tab stop a `TabStopPolicy` cannot show: centred, end or decimal, or one with a leader
  * (docs/WORD-LEVEL-PLAN.md, section 8). `position` counts as [[FxBlockStyle.tabs]] does, from the
  * frame's start edge.
  */
final case class FxTabStop(
    position: Double,
    align: FxTabAlign = FxTabAlign.Start,
    leader: FxTabLeader = FxTabLeader.Blank
)

object FxTabStop:

  /** A tab that starts this close before a stop goes past it: what is measured is not exact. */
  val Tolerance: Double = 0.05

  /** The stop a tab that starts at `from` reaches: the first of `stops` behind it, the default
    * stops every `interval` behind them. The rule of `ember-format`'s `TabLayout`, in the flow's
    * coordinates.
    */
  def target(stops: Vector[FxTabStop], from: Double, interval: Double): FxTabStop =
    stops
      .find(_.position > from + Tolerance)
      .getOrElse {
        val step = if interval > 0 then interval else 48.0
        FxTabStop((math.floor((from + Tolerance) / step) + 1) * step)
      }

  /** How far a tab that starts at `from` advances: to its stop, or so that the text behind it (as
    * wide as `after`, its decimal separator at `toDecimal`) lines up there; never backwards.
    */
  def advance(stop: FxTabStop, from: Double, after: Double, toDecimal: Option[Double]): Double =
    val start = stop.align match
      case FxTabAlign.End     => stop.position - after
      case FxTabAlign.Center  => stop.position - after / 2
      case FxTabAlign.Decimal => stop.position - toDecimal.getOrElse(after)
      case FxTabAlign.Start   => stop.position
    math.max(0.0, start - from)

/** A tab the block lays out itself: an embedded node in place of the character, one index wide,
  * whose width is set after the flow has laid out the text before it. It stands on the baseline
  * with no height, so it changes no line's height.
  */
private[fx] final class FxTabSpacer extends Region:
  setMinHeight(0)
  setPrefHeight(0)
  setMaxHeight(0)
  setMouseTransparent(true)
  private var width = 0.0

  def advance: Double = width

  def setAdvance(next: Double): Unit =
    if next != width then
      width = next
      setMinWidth(next)
      setPrefWidth(next)
      setMaxWidth(next)
