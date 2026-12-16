package ember.editor.decoration

import ember.editor.core.*

import scala.collection.mutable

/** What a [[BlockScheduler]] runs: an analysis of one block at a time, such as a highlighter or a
  * spell checker. `A` is its answer.
  *
  * Asynchronous by contract, even where an implementation answers at once: a worker answers later
  * or never, and a caller that relied on an immediate reply would break the day one is plugged in.
  */
trait BlockAnalysis[A]:

  /** Whether the analysis looks at `node`. */
  def covers(node: EditorNode, document: DocumentRead): Boolean

  /** Asks for `block` as `document` holds it at `revision`. The subscription cancels a pending
    * answer; one already given is not taken back.
    */
  def analyze(
      block: NodeId,
      revision: Revision,
      document: DocumentRead,
      reply: A => Unit
  ): Subscription

  /** The block an answer is for. */
  def blockOf(answer: A): NodeId

  /** The revision an answer was asked for. */
  def revisionOf(answer: A): Revision

  /** Whether an answer still describes its block in `document`: its text is still the block's. */
  def isCurrent(answer: A, document: DocumentRead): Boolean

  /** Whether an answer says there is nothing to show for its block, such as a language nobody
    * knows. What was shown for the block goes.
    */
  def isEmpty(answer: A): Boolean

  /** The block is gone or no longer analysed; whatever is cached for it can go too. */
  def forget(block: NodeId): Unit

/** Where a [[BlockScheduler]] puts current answers. */
trait BlockSink[A]:

  /** Shows a current answer.
    *
    * `false` means the view cannot show it yet -- the view's text is not the committed text, which
    * is exactly the state of a block during a composition (§15.3). The block is asked for again at
    * the next flush, and nothing is shown in the meantime.
    */
  def show(answer: A): Boolean

  /** Takes away what was shown for `block`. */
  def clear(block: NodeId): Unit

/** Decides which blocks need an analysis, asks for it, and throws away late answers
  * (docs/WORD-LEVEL-PLAN.md, 5.8): work per changed block, cancel on change, drop stale results.
  * Code highlighting's scheduler was the first of them and is now a view of this one.
  *
  * ==Derived view state, nothing else==
  *
  * The scheduler reads commits and never writes one. Its entire state is which blocks are dirty and
  * which revision was last asked for, and all of it can be thrown away and rebuilt from the
  * document.
  *
  * ==What counts as stale==
  *
  * An answer is shown only if it answers the '''latest''' request for its block and still describes
  * the block ([[BlockAnalysis.isCurrent]]). The first catches a slow worker overtaken by a newer
  * keystroke; the second an answer that arrives after a commit but before the flush that would have
  * asked again.
  *
  * ==Which blocks==
  *
  * A changed node the analysis covers is dirty; a changed node inside one makes its nearest covered
  * ancestor dirty. Every block of every story is looked at: the body with the stories in it, and
  * what hangs under the head.
  *
  * @param wake
  *   called when there is work, for the owner to schedule a [[flush]] (in the next frame, say)
  * @param budget
  *   the most blocks one flush asks for; the rest wait for the next flush, and `wake` is called
  *   again. A spell checker over a long document keeps the frames short with it.
  */
final class BlockScheduler[A](
    session: EditorSession,
    analysis: BlockAnalysis[A],
    sink: BlockSink[A],
    wake: () => Unit = () => (),
    budget: Int = Int.MaxValue
):

  require(budget > 0, "A flush asks for at least one block.")

  private val dirty     = mutable.LinkedHashSet.empty[NodeId]
  private val requested = mutable.HashMap.empty[NodeId, Revision]
  private val answered  = mutable.HashMap.empty[NodeId, Revision]
  private val pending   = mutable.HashMap.empty[NodeId, Subscription]
  private val shown     = mutable.HashSet.empty[NodeId]
  private var commits   = Subscription.cancelled
  private var started   = false
  private var disposed  = false
  private var stale     = 0

  def start(): Unit =
    if !started && !disposed then
      started = true
      markAll()
      commits = session.onCommit(onCommit)
      wake()

  def isStarted: Boolean = started

  def isDisposed: Boolean = disposed

  def isDirty: Boolean = dirty.nonEmpty

  def dirtyBlocks: Set[NodeId] = dirty.toSet

  def shownBlocks: Set[NodeId] = shown.toSet

  /** Answers that arrived too late to be shown. */
  def staleResults: Int = stale

  /** Asks for the dirty blocks, at most `budget` of them. */
  def flush(): Unit =
    if started && !disposed then
      val blocks =
        if dirty.size <= budget then dirty.toVector else dirty.iterator.take(budget).toVector
      blocks.foreach(dirty -= _)
      blocks.foreach(request)
      if dirty.nonEmpty && blocks.size == budget then wake()

  def invalidate(block: NodeId): Unit =
    if !disposed && covers(session.document, block) then
      dirty += block
      wake()

  def invalidateAll(): Unit =
    if !disposed then
      markAll()
      wake()

  def dispose(): Unit =
    if !disposed then
      disposed = true
      commits.dispose()
      pending.values.foreach(_.dispose())
      (shown ++ requested.keySet).foreach(analysis.forget)
      shown.foreach(sink.clear)
      pending.clear()
      shown.clear()
      requested.clear()
      answered.clear()
      dirty.clear()

  // ---------------------------------------------------------------------------------------

  private def onCommit(commit: Commit): Unit =
    if !disposed then
      val document = commit.current.document
      val changes  = commit.changes
      val before   = dirty.size

      if changes.documentReplaced then
        known.filterNot(covers(document, _)).foreach(drop)
        markAll()
      else
        (changes.changedNodes ++ changes.touchedAncestors).foreach { id =>
          document.node(id) match
            case Some(node) if analysis.covers(node, document) => dirty += id
            case _ if known.contains(id)                       => drop(id)
            // A container above a block: its own change says nothing about the text below it.
            case Some(element: ElementNode) if !element.isInstanceOf[InlineElementNode] => ()
            case Some(_) => coveredAncestor(document, id).foreach(dirty += _)
            case None    => ()
        }

      if dirty.size != before then wake()

  private def request(block: NodeId): Unit =
    val document = session.document
    if covers(document, block) then
      val revision = session.state.revision
      pending.remove(block).foreach(_.dispose())
      requested(block) = revision
      val subscription = analysis.analyze(block, revision, document, accept)
      // A local analysis has already answered by now; only an answer still to come is pending.
      if !answered.get(block).contains(revision) then pending(block) = subscription
    else drop(block)

  private def accept(answer: A): Unit =
    if !disposed then
      val block = analysis.blockOf(answer)
      if !requested.get(block).contains(analysis.revisionOf(answer)) then stale += 1
      else
        val document = session.document
        if covers(document, block) && analysis.isCurrent(answer, document) then
          pending.remove(block)
          answered(block) = analysis.revisionOf(answer)
          if analysis.isEmpty(answer) then
            if shown.remove(block) then sink.clear(block)
          else if sink.show(answer) then shown += block
          else dirty += block
        else stale += 1

  private def drop(block: NodeId): Unit =
    dirty -= block
    pending.remove(block).foreach(_.dispose())
    requested -= block
    answered -= block
    analysis.forget(block)
    if shown.remove(block) then sink.clear(block)

  /** Every covered block of the document, in every story: the body with the stories in it, and what
    * hangs under the head (C-WL16).
    */
  private def markAll(): Unit =
    val document = session.document
    (document.inDocumentOrder ++ document.inHeadOrder).foreach { node =>
      if analysis.covers(node, document) then dirty += node.id
    }

  /** The nearest ancestor of a changed leaf that the analysis covers. */
  private def coveredAncestor(document: DocumentRead, id: NodeId): Option[NodeId] =
    var current = document.parentOf(id)
    var found   = Option.empty[NodeId]
    while found.isEmpty && current.isDefined do
      val parent = current.get
      if document.node(parent).exists(analysis.covers(_, document)) then found = Some(parent)
      else current = document.parentOf(parent)
    found

  private def known: Set[NodeId] = shown.toSet ++ requested.keySet ++ dirty

  private def covers(document: DocumentRead, id: NodeId): Boolean =
    document.node(id).exists(analysis.covers(_, document))
