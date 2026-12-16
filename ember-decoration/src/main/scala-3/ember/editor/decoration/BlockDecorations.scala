package ember.editor.decoration

import ember.editor.core.*

import scala.collection.mutable

/** A decoration source that analyses block by block on a [[BlockScheduler]]: each current answer
  * becomes the decorations of its block, in the group of that block, and stays in place through
  * later commits until the block's next answer replaces it.
  *
  * @param render
  *   the decorations of a current answer, in the document it answers
  * @param schedule
  *   runs a flush of the scheduler when there is work: at once by default; an editor hands it its
  *   next frame
  * @param budget
  *   the most blocks a flush analyses ([[BlockScheduler]])
  */
final class BlockDecorations[A](
    analysis: BlockAnalysis[A],
    render: (A, DocumentRead) => Vector[Decoration],
    schedule: (() => Unit) => Unit = run => run(),
    budget: Int = Int.MaxValue
) extends DecorationSource:

  private var layer: DecorationLayer       = null
  private var scheduler: BlockScheduler[A] = null
  private val patches                      = mutable.LinkedHashMap.empty[NodeId, Vector[Decoration]]
  private var queued                       = false

  // The source the layer knows: this one, or the source that wraps it.
  private[decoration] var target: DecorationSource = this

  private val sink = new BlockSink[A]:
    def show(answer: A): Boolean =
      if layer != null then
        patches(analysis.blockOf(answer)) = render(answer, layer.session.document)
        layer.refresh(target)
      true
    def clear(block: NodeId): Unit =
      if layer != null then
        patches(block) = Vector.empty
        layer.refresh(target)

  /** The scheduler while the source is on a layer. */
  def blocks: Option[BlockScheduler[A]] = Option(scheduler)

  /** Analyses every block again: the dictionary or the options changed. */
  def restart(): Unit = Option(scheduler).foreach(_.invalidateAll())

  /** Runs the pending analyses now, instead of when `schedule` gets to it. */
  def flush(): Unit = Option(scheduler).foreach(_.flush())

  def decorations(
      state: EditorState,
      previous: DecorationSet,
      commit: Option[Commit]
  ): DecorationSet =
    val next = patches.foldLeft(previous) { case (set, (block, decorations)) =>
      set.updated(block, decorations)
    }
    patches.clear()
    next

  override def attached(layer: DecorationLayer): Unit =
    if this.layer == null then
      this.layer = layer
      scheduler = new BlockScheduler(layer.session, analysis, sink, () => wake(), budget)
      scheduler.start()

  override def detached(layer: DecorationLayer): Unit =
    if this.layer eq layer then
      val running = scheduler
      scheduler = null
      this.layer = null
      patches.clear()
      running.dispose()

  private def wake(): Unit =
    if !queued then
      queued = true
      schedule { () =>
        queued = false
        if scheduler != null then scheduler.flush()
      }
