package ember.editor.reviewactions

import ember.editor.core.Subscription
import ember.editor.review.{ReviewDecorations, ReviewDisplay}

/** What the review's parts of one editor share (docs/WORD-LEVEL-PLAN.md, 5.9; D-WL202): the
  * display, whether the reviewing pane is shown, and the decorations drawn for the display. The
  * Review group sets them; the views of each platform follow them.
  *
  * It is view state: nothing of it is in the document or its history.
  */
final class ReviewViewState(
    initial: ReviewDisplay = ReviewDisplay.AllMarkup,
    paneInitially: Boolean = false
):

  /** The decorations of the display, for the editor's decoration layer. */
  val decorations: ReviewDecorations = new ReviewDecorations(initial)

  private var pane      = paneInitially
  private var listeners = Vector.empty[(Int, () => Unit)]
  private var next      = 0

  /** How the views show the review. */
  def display: ReviewDisplay = decorations.display

  /** Shows the review another way. */
  def display_=(value: ReviewDisplay): Unit =
    if value != display then
      decorations.display = value
      tell()

  /** Whether the reviewing pane is shown. */
  def paneShown: Boolean = pane

  /** Shows or hides the reviewing pane. */
  def paneShown_=(on: Boolean): Unit =
    if on != pane then
      pane = on
      tell()

  /** Calls `listener` after the display or the pane changed. */
  def onChange(listener: () => Unit): Subscription =
    next += 1
    val handle = next
    listeners = listeners :+ (handle -> listener)
    Subscription(() => listeners = listeners.filterNot(_._1 == handle))

  private def tell(): Unit = listeners.foreach(_._2())
