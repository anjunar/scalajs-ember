package ember.editor.decoration

import ember.editor.core.*

/** The decorations of one session: its sources, each one's current set, and the painters that draw
  * them (docs/WORD-LEVEL-PLAN.md, 5.8).
  *
  * ==What happens at a commit==
  *
  * Every source's set is carried through the commit's mapping and handed back to the source with
  * the commit; what the source answers is its set at the new revision. Then the painters hear of
  * it.
  *
  * ==Order does not matter==
  *
  * A source that listens to the session itself, such as a block scheduler, may hear of a commit
  * before the layer does and ask for a refresh. The layer then first carries every set to the
  * session's revision through [[EditorSession.mappingSince]], and skips the mapping when its own
  * turn at that commit comes. A set whose mapping has fallen out of the session's retention is
  * dropped and asked for again.
  *
  * Derived view state only: the layer writes no transaction, no command and no state field, and all
  * of it can be thrown away and rebuilt.
  */
final class DecorationLayer private (val session: EditorSession):

  private final class Entry(val source: DecorationSource, var set: DecorationSet)

  private var entries      = Vector.empty[Entry]
  private var listeners    = Vector.empty[(Long, DecorationLayer => Unit)]
  private var nextHandle   = 0L
  private var at           = session.state.revision
  private var merged       = Option.empty[DecorationSet]
  private var disposedFlag = false
  private val commits      = session.onCommit(onCommit)

  def isDisposed: Boolean = disposedFlag

  /** The revision [[current]] belongs to: the session's, once [[current]] has been read. */
  def revision: Revision = at

  /** Every source's decorations together, at the session's revision.
    *
    * A painter that reads this after the view showed a commit the layer has not heard of yet gets
    * the sets carried there: in place, though the sources have not been asked about the commit.
    */
  def current: DecorationSet =
    if !disposedFlag then catchUp()
    merged match
      case Some(set) => set
      case None      =>
        val set = entries.foldLeft(DecorationSet.empty)(_ ++ _.set)
        merged = Some(set)
        set

  /** The current decorations of one source, at the session's revision. */
  def setOf(source: DecorationSource): DecorationSet =
    if !disposedFlag then catchUp()
    entries.find(_.source eq source).map(_.set).getOrElse(DecorationSet.empty)

  /** The sources, in the order they were added. */
  def sources: Vector[DecorationSource] = entries.map(_.source)

  /** Adds a source and asks it at once. Disposing the subscription takes it off again. */
  def add(source: DecorationSource): Subscription =
    if disposedFlag || entries.exists(_.source eq source) then Subscription.cancelled
    else
      catchUp()
      val entry = new Entry(source, DecorationSet.empty)
      entries :+= entry
      // A source may answer while it is attached, through a refresh; what it answered stays.
      source.attached(this)
      catchUp()
      val before = entry.set
      entry.set = source.decorations(session.state, before, None)
      if entry.set != before then publish()
      Subscription(() => remove(source))

  /** Takes a source off; its decorations go. */
  def remove(source: DecorationSource): Unit =
    entries.find(_.source eq source).foreach { entry =>
      entries = entries.filterNot(_ eq entry)
      source.detached(this)
      if entry.set.nonEmpty then publish()
    }

  /** Asks `source` again outside a commit: it has learnt something since it last answered. */
  def refresh(source: DecorationSource): Unit =
    if !disposedFlag then
      entries.find(_.source eq source).foreach { entry =>
        catchUp()
        val next = source.decorations(session.state, entry.set, None)
        if next != entry.set then
          entry.set = next
          publish()
      }

  /** Calls `listener` after the decorations changed. */
  def onChange(listener: DecorationLayer => Unit): Subscription =
    if disposedFlag then Subscription.cancelled
    else
      nextHandle += 1
      val handle = nextHandle
      listeners :+= handle -> listener
      Subscription(() => listeners = listeners.filterNot(_._1 == handle))

  /** Takes every source off. The painters hear of it once more and erase what they drew. */
  def dispose(): Unit =
    if !disposedFlag then
      disposedFlag = true
      commits.dispose()
      val all = entries
      entries = Vector.empty
      all.foreach(_.source.detached(this))
      publish()
      listeners = Vector.empty

  // -----------------------------------------------------------------------------------------

  private def onCommit(commit: Commit): Unit =
    if !disposedFlag then
      // The sets are at the commit's previous revision, or have been carried further already.
      val carried =
        if commit.previous.revision == at then
          at = commit.current.revision
          merged = None
          Some(commit.mapping)
        else
          catchUp()
          None
      var changed = false
      entries.foreach { entry =>
        val before = entry.set
        val moved  = carried match
          case Some(mapping) if commit.documentChanged => before.map(mapping)
          case _                                       => before
        entry.set = entry.source.decorations(commit.current, moved, Some(commit))
        if entry.set != before then changed = true
      }
      if changed then publish()

  /** Carries every set to the session's revision. */
  private def catchUp(): Unit =
    val now = session.state.revision
    if now != at then
      session.mappingSince(at) match
        case Right(step) => entries.foreach(entry => entry.set = entry.set.map(step.mapping))
        case Left(_)     => entries.foreach(entry => entry.set = DecorationSet.empty)
      at = now
      merged = None

  private def publish(): Unit =
    merged = None
    listeners.foreach(_._2(this))

object DecorationLayer:

  /** A layer for `session`, with no source yet. */
  def attach(session: EditorSession): DecorationLayer = new DecorationLayer(session)
