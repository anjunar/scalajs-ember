package ember.editor.search

import ember.editor.core.*
import ember.editor.decoration.*
import ember.editor.richtext.{Flow, RichText}

import java.util.regex.Pattern

/** Find and replace over one session (docs/WORD-LEVEL-PLAN.md, 5.8), as Word's Find and Replace
  * dialog and its navigation pane do it.
  *
  * [[search]] sets what to look for and finds every match in every story. The matches follow the
  * document: after a commit only the blocks it touched are searched again. [[next]] and
  * [[previous]] select the match after or before the selection, round the end of the document.
  * [[replace]] replaces the match the selection is on and goes on to the next; [[replaceAll]]
  * replaces every match in one transaction, one undo step.
  *
  * As a [[DecorationSource]] it marks every match with `matchStyle` and the current one with
  * `currentStyle`. The current match is the one [[next]], [[previous]] or [[replace]] went to last,
  * followed through edits until it stops being a match.
  *
  * The replacement goes through `RichText.InsertText` on a selection of the match, so it takes the
  * marks of the match's first character, as Word's does; an empty replacement deletes.
  *
  * @param limit
  *   the most matches kept; past it [[truncated]] says the search stopped
  */
final class FindReplace(
    val session: EditorSession,
    val limit: Int = Search.DefaultLimit,
    matchStyle: DecorationStyle = DecorationStyle.SearchMatch,
    currentStyle: DecorationStyle = DecorationStyle.SearchCurrent
) extends DecorationSource:

  private var queryRef     = Option.empty[SearchQuery]
  private var compiled     = Option.empty[Pattern]
  private var problemRef   = Option.empty[SearchProblem]
  private var order        = Vector.empty[(NodeId, NodeId)]
  private var perBlock     = Map.empty[NodeId, Vector[SearchMatch]]
  private var flat         = Vector.empty[SearchMatch]
  private var truncatedRef = false

  // The commits seen and what they changed since the matches were last brought up to date.
  private var seen       = session.state.revision
  private var dirty      = Set.empty[NodeId]
  private var structural = false
  private var full       = false

  private var currentAt    = Option.empty[Point.Text]
  private var currentIndex = Option.empty[Int]

  private var published      = DecorationSet.empty
  private var publishedStale = true

  private var layers    = Vector.empty[DecorationLayer]
  private var listeners = Vector.empty[(Long, FindReplace => Unit)]
  private var handles   = 0L
  private var disposed  = false

  private val commits: Subscription = session.onCommit { commit =>
    if !disposed then
      note(commit)
      notifyListeners()
  }

  // -----------------------------------------------------------------------------------------
  // What is found
  // -----------------------------------------------------------------------------------------

  /** What is looked for, if anything. */
  def query: Option[SearchQuery] = queryRef

  /** Why the last query finds nothing to look for, if it does not. */
  def problem: Option[SearchProblem] = problemRef

  /** Every match, in story and block order. */
  def matches: Vector[SearchMatch] =
    sync()
    flat

  /** Whether there were more than [[limit]] matches. */
  def truncated: Boolean =
    sync()
    truncatedRef

  /** The index of the current match in [[matches]]. */
  def currentIndexOf: Option[Int] =
    sync()
    currentIndex

  /** The current match. */
  def current: Option[SearchMatch] =
    sync()
    currentIndex.map(flat)

  /** The match the selection covers exactly, if it covers one. */
  def atSelection: Option[SearchMatch] =
    sync()
    session.selection match
      case Some(range: RangeSelection) if !range.isCollapsed =>
        val (start, end) = ordered(range)
        flat.find(found => same(found.from, start) && same(found.to, end))
      case _ => None

  /** Looks for `query` from now on: finds every match and makes none current. Returns how many
    * there are, or why there is nothing to look for.
    */
  def search(query: SearchQuery): Either[SearchProblem, Int] =
    queryRef = Some(query)
    currentAt = None
    currentIndex = None
    query.pattern match
      case Left(problem) =>
        compiled = None
        problemRef = Some(problem)
        order = Vector.empty
        perBlock = Map.empty
        flat = Vector.empty
        truncatedRef = false
        changed()
        Left(problem)
      case Right(pattern) =>
        compiled = Some(pattern)
        problemRef = None
        full = true
        sync()
        changed()
        Right(flat.length)

  private var highlightedFlag = true

  /** Whether the matches are shown as decorations. A closed find dialog hides them; finding again
    * (F3) still finds.
    */
  def highlighted: Boolean = highlightedFlag

  def highlighted_=(on: Boolean): Unit =
    if on != highlightedFlag then
      highlightedFlag = on
      changed()

  /** Stops looking: no query, no matches, no decorations. */
  def clear(): Unit =
    queryRef = None
    compiled = None
    problemRef = None
    order = Vector.empty
    perBlock = Map.empty
    flat = Vector.empty
    truncatedRef = false
    currentAt = None
    currentIndex = None
    changed()

  // -----------------------------------------------------------------------------------------
  // Moving and replacing
  // -----------------------------------------------------------------------------------------

  /** Selects the match after the current one, or after the selection if it is on no match; after
    * the last, the first. `None` if there is none.
    */
  def next(): Option[SearchMatch] = move(forward = true)

  /** Selects the match before the current one, or before the selection; before the first, the last.
    */
  def previous(): Option[SearchMatch] = move(forward = false)

  /** Replaces the match the selection is on and selects the next, as Word's Replace does; with the
    * selection on no match it only selects the next. Answers the match selected afterwards.
    */
  def replace(replacement: String): Either[UpdateError, Option[SearchMatch]] =
    (atSelection, queryRef) match
      case (Some(found), Some(query)) =>
        val text = Search.expand(query, replacement, found)
        session
          .update(FindReplace.step("replace"))(tx =>
            replaceIn(tx, found.block, found.start, found.end, text)
          )
          .map { _ =>
            currentAt = None
            currentIndex = None
            move(forward = true)
          }
      case _ => Right(next())

  /** Replaces every match in one transaction and keeps the selection where it was. Answers how many
    * were replaced. Matches past [[limit]] are not.
    */
  def replaceAll(replacement: String): Either[UpdateError, Int] =
    sync()
    queryRef match
      case None                    => Right(0)
      case Some(_) if flat.isEmpty => Right(0)
      case Some(query)             =>
        val targets = flat
        val result  = session.update(FindReplace.step("replace-all")) { tx =>
          val keep = tx.selection.collect { case range: RangeSelection =>
            (tx.track(range.anchor), tx.track(range.focus))
          }
          // Block by block; within a block from its end, so that the offsets of the matches before
          // stay what they were.
          targets.groupBy(_.block).foreach { (block, inBlock) =>
            inBlock.sortBy(-_.start).foreach { found =>
              if !tx.hasFailed then
                replaceIn(
                  tx,
                  block,
                  found.start,
                  found.end,
                  Search.expand(query, replacement, found)
                )
            }
          }
          if !tx.hasFailed then
            keep.foreach { (anchor, focus) =>
              tx.select(RangeSelection(anchor.current.point, focus.current.point)): Unit
            }
        }
        result.map(_ => targets.length)

  /** Replaces `[start, end)` of `block`'s text in the draft with `text`, read afresh from the
    * draft.
    */
  private def replaceIn(tx: Transaction, block: NodeId, start: Int, end: Int, text: String): Unit =
    val now = BlockText.of(tx.document, block)
    (now.startAt(start), now.endAt(end)) match
      case (Some(from), Some(to)) =>
        tx.select(RangeSelection(from, to)) match
          case Left(_)  => ()
          case Right(_) =>
            val result =
              if text.isEmpty then tx.dispatch(RichText.DeleteBackward)
              else tx.dispatch(RichText.InsertText, text)
            if result == CommandResult.Pass && !tx.hasFailed then
              tx.reject(FindReplace.NotReplaced(block)): Unit
      case _ => tx.reject(FindReplace.NotReplaced(block)): Unit

  private def move(forward: Boolean): Option[SearchMatch] =
    sync()
    if flat.isEmpty then None
    else
      val index = currentIndex.filter(i => atSelection.contains(flat(i))) match
        case Some(i) =>
          if forward then (i + 1) % flat.length else (i - 1 + flat.length) % flat.length
        case None => fromSelection(forward)
      val found = flat(index)
      currentAt = Some(found.from)
      currentIndex = Some(index)
      session.update(_.select(found.selection): Unit)
      changed()
      Some(found)

  /** The first match from the selection's end on, or the last before its start; round the end. */
  private def fromSelection(forward: Boolean): Int =
    val document = session.document
    val position = session.selection match
      case Some(range: RangeSelection) =>
        val (start, end) = ordered(range)
        positionOf(document, if forward then end else start)
      case _ => None
    position match
      case None                  => if forward then 0 else flat.length - 1
      case Some((block, offset)) =>
        val order                               = Ordering[(Int, Int)]
        def key(found: SearchMatch): (Int, Int) =
          (blockIndices.getOrElse(found.block, -1), found.start)
        if forward then
          val at = flat.indexWhere(found => order.gteq(key(found), (block, offset)))
          if at < 0 then 0 else at
        else
          val at = flat.lastIndexWhere(found => order.lt(key(found), (block, offset)))
          if at < 0 then flat.length - 1 else at

  private var blockIndices = Map.empty[NodeId, Int]

  /** Where a point stands in search order: its block's index and its offset in the block's text. */
  private def positionOf(document: DocumentRead, point: Point): Option[(Int, Int)] =
    point match
      case text: Point.Text =>
        Flow.blockOf(document, text.node).flatMap { block =>
          blockIndices.get(block).flatMap { index =>
            BlockText.of(document, block).offsetOf(text).map(index -> _)
          }
        }
      case Point.Children(parent, index, _) =>
        blockIndices.get(parent).map(_ -> (if index == 0 then 0 else Int.MaxValue / 2))

  // -----------------------------------------------------------------------------------------
  // Following the document
  // -----------------------------------------------------------------------------------------

  private def note(commit: Commit): Unit =
    if commit.current.revision != seen then
      if commit.previous.revision == seen then
        if commit.documentChanged then
          val changes = commit.changes
          dirty ++= changes.changedNodes ++ changes.touchedAncestors
          structural ||= changes.created.nonEmpty || changes.removed.nonEmpty ||
            changes.moved.nonEmpty || changes.childListChanged.nonEmpty
          full ||= changes.documentReplaced
          currentAt = currentAt.flatMap { point =>
            commit.mapping.map(point) match
              case MappedPoint.Preserved(moved: Point.Text) => Some(moved)
              case _                                        => None
          }
      else
        full = true
        currentAt = None
      seen = commit.current.revision

  /** Brings the matches up to the session's document: the blocks touched since are searched again.
    */
  private def sync(): Unit =
    val revision = session.state.revision
    if revision != seen then
      // A commit this source has not been told of: its changes are unknown.
      full = true
      seen = revision
    if compiled.isDefined && (full || structural || dirty.nonEmpty) then
      val document = session.document
      val pattern  = compiled.get
      val query    = queryRef.get
      if full || structural || truncatedRef then
        order = Search.blocks(document)
        blockIndices = order.iterator.map(_._2).zipWithIndex.toMap
      val touched =
        if full || truncatedRef then Set.empty[NodeId]
        else
          dirty.filter(document.contains).flatMap { id =>
            Flow.blockOf(document, id).toSet + id
          }
      val reuse   = !(full || truncatedRef)
      var count   = 0
      val blocks  = Map.newBuilder[NodeId, Vector[SearchMatch]]
      val all     = Vector.newBuilder[SearchMatch]
      var stopped = false
      order.foreach { (story, block) =>
        if !stopped then
          val found =
            if reuse && !touched.contains(block) && perBlock.contains(block) then
              perBlock(block).map(found =>
                if found.story == story then found else found.copy(story = story)
              )
            else Search.inBlock(document, story, block, query, pattern)
          val kept = if count + found.length > limit then found.take(limit - count) else found
          if kept.length < found.length then stopped = true
          if kept.nonEmpty then blocks += block -> kept
          all ++= kept
          count += kept.length
      }
      perBlock = blocks.result()
      flat = all.result()
      truncatedRef = stopped
      publishedStale = true
    full = false
    structural = false
    dirty = Set.empty
    val index = currentAt.flatMap { point =>
      val at = flat.indexWhere(found => same(found.from, point))
      Option.when(at >= 0)(at)
    }
    if index != currentIndex then
      currentIndex = index
      publishedStale = true
    if currentIndex.isEmpty then currentAt = None

  private def same(left: Point, right: Point): Boolean = (left, right) match
    case (a: Point.Text, b: Point.Text) => a.node == b.node && a.utf16Offset == b.utf16Offset
    case _                              => left == right

  private def ordered(range: RangeSelection): (Point, Point) =
    if session.document.comparePoints(range.anchor, range.focus) <= 0 then
      (range.anchor, range.focus)
    else (range.focus, range.anchor)

  // -----------------------------------------------------------------------------------------
  // Decorations and listeners
  // -----------------------------------------------------------------------------------------

  def decorations(
      state: EditorState,
      previous: DecorationSet,
      commit: Option[Commit]
  ): DecorationSet =
    commit.foreach(note)
    sync()
    if !highlightedFlag then DecorationSet.empty
    else
      if publishedStale then
        val current = currentIndex.map(flat)
        published = perBlock.foldLeft(DecorationSet.empty) { case (set, (block, found)) =>
          set.updated(
            block,
            found.map(one =>
              one.decoration(if current.contains(one) then currentStyle else matchStyle)
            )
          )
        }
        publishedStale = false
      published

  override def attached(layer: DecorationLayer): Unit = layers :+= layer

  override def detached(layer: DecorationLayer): Unit = layers = layers.filterNot(_ eq layer)

  /** Calls `listener` whenever the matches or the current match may have changed: for the count a
    * dialog shows.
    */
  def onChange(listener: FindReplace => Unit): Subscription =
    if disposed then Subscription.cancelled
    else
      handles += 1
      val handle = handles
      listeners :+= handle -> listener
      Subscription(() => listeners = listeners.filterNot(_._1 == handle))

  /** Stops following the session. The decorations go with [[clear]] first. */
  def dispose(): Unit =
    if !disposed then
      clear()
      disposed = true
      commits.dispose()
      listeners = Vector.empty

  def isDisposed: Boolean = disposed

  private def changed(): Unit =
    publishedStale = true
    layers.foreach(_.refresh(this))
    notifyListeners()

  private def notifyListeners(): Unit = listeners.foreach(_._2(this))

object FindReplace:

  /** A match could not be replaced: its block no longer has text there, or no rich-text command
    * took the replacement.
    */
  final case class NotReplaced(block: NodeId) extends EditorError:
    def message: String = s"The match in block ${block} could not be replaced"

  /** A replacement is a step of the history of its own, never merged with typing. */
  private[search] def step(label: String): TransactionMeta =
    TransactionMeta.labelled(label).withHistory(HistoryPolicy.Push)

  /** A find-and-replace over `session`, its matches shown by `layer`. */
  def attach(
      session: EditorSession,
      layer: DecorationLayer,
      limit: Int = Search.DefaultLimit
  ): (FindReplace, Subscription) =
    val find = new FindReplace(session, limit)
    (find, layer.add(find))
