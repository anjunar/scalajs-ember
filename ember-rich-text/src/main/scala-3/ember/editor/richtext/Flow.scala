package ember.editor.richtext

import ember.editor.core.*

import scala.collection.mutable

/** Reading a document story by story (docs/WORD-LEVEL-PLAN.md, section 5.2.1).
  *
  * A ''story'' is a flow of blocks that is edited on its own: the body under the root, a note, a
  * header. Its top is a [[StoryNode]], or the top of the tree a node hangs in (the root for the
  * body). The flow of a story is its subtree in document order '''without''' the inside of the
  * opaque elements in it: a note is one unit of the paragraph that holds its reference, and the
  * note's own text is another story.
  *
  * ==Why this exists==
  *
  * In 2.x `TextEditing.previousRun` collected every run of the document to find the one before a
  * given run, and `RangeFormatting.runOrder` ordered every run of the document to find the ones in
  * a range (finding F-FX1-4 of the JavaFX plan). Both were linear in the document on every
  * Backspace at a run's start and on every mark toggle. Everything here walks siblings and parents
  * from where it starts and reads nothing else. Nothing scans the document but [[stories]], which
  * is asked to.
  *
  * ==What it costs==
  *
  * A walk finds its node among its siblings (`indexOf` on the child list, as
  * `DocumentRead.indexOfChild` does) on the level it starts on, and on a level above only when it
  * runs out of siblings there; each step is amortised constant otherwise. So the cost is the length
  * of the child lists the walk actually leaves, plus the distance walked, never the number of nodes
  * in the document. The run before a run in the same paragraph costs the paragraph; only a walk out
  * of a top-level block looks through the root's child list, once.
  */
object Flow:

  // -----------------------------------------------------------------------------------------
  // Stories
  // -----------------------------------------------------------------------------------------

  /** Whether the flow around this node treats it as one unit and stays out of it. */
  def isOpaque(document: DocumentRead, id: NodeId): Boolean =
    document.node(id).exists(_.isInstanceOf[OpaqueElementNode])

  /** Whether a caret passes this node as a whole: an atom or an opaque element. */
  def isUnit(document: DocumentRead, id: NodeId): Boolean =
    document.node(id).exists {
      case _: AtomNode          => true
      case _: OpaqueElementNode => true
      case _                    => false
    }

  private def isStoryTop(document: DocumentRead, id: NodeId): Boolean =
    document.node(id).exists(_.isInstanceOf[StoryNode])

  /** Whether a walk over the flow around this node goes into its children: not into an opaque
    * element, and not into the top of another story.
    */
  private def entered(document: DocumentRead, id: NodeId): Boolean =
    document.node(id).exists {
      case _: OpaqueElementNode => false
      case _: StoryNode         => false
      case _                    => true
    }

  private def isRun(document: DocumentRead, id: NodeId): Boolean =
    document.node(id).exists(_.isInstanceOf[TextNode])

  /** The top of the story a node is part of.
    *
    * The nearest [[StoryNode]] '''above''' the node, otherwise the top of its tree: the root for
    * the body, the head for what lies under the head outside any story. A story node itself belongs
    * to the story around it, where it is one unit; the root and the head belong to themselves.
    */
  def storyOf(document: DocumentRead, node: NodeId): NodeId =
    var current = node
    var parent  = document.parentOf(current)
    while parent.isDefined do
      current = parent.get
      if isStoryTop(document, current) then return current
      parent = document.parentOf(current)
    current

  /** Whether two nodes are part of one story. */
  def sameStory(document: DocumentRead, left: NodeId, right: NodeId): Boolean =
    left == right || storyOf(document, left) == storyOf(document, right)

  /** The story a point lies in. A point between the children of a story's top lies in that story,
    * not in the one around it.
    */
  def storyOfPoint(document: DocumentRead, point: Point): NodeId = point match
    case Point.Text(node, _, _)                                       => storyOf(document, node)
    case Point.Children(parent, _, _) if isStoryTop(document, parent) => parent
    case Point.Children(parent, _, _)                                 =>
      if document.parentOf(parent).isEmpty then parent else storyOf(document, parent)

  /** Whether both ends of a range lie in one story. A caret always does. */
  def inOneStory(document: DocumentRead, range: RangeSelection): Boolean =
    range.isCollapsed ||
      storyOfPoint(document, range.anchor) == storyOfPoint(document, range.focus)

  /** Every story of the document: the body first, then the stories inside it in document order (a
    * story inside a story follows the outer one), then the stories under the head.
    *
    * This one reads the whole document, and is meant for what does so anyway: search, spelling,
    * export.
    */
  def stories(document: DocumentRead): Vector[NodeId] =
    val found = Vector.newBuilder[NodeId]
    found += document.rootId
    def collect(top: NodeId): Unit =
      document.subtreeOf(top).drop(1).foreach(id => if isStoryTop(document, id) then found += id)
    collect(document.rootId)
    document.headId.foreach(collect)
    found.result()

  // -----------------------------------------------------------------------------------------
  // Walking from a node, inside its story
  // -----------------------------------------------------------------------------------------

  /** One level of a walk: the element whose children are walked, its child list, and the position
    * in it.
    */
  private final class Frame(val owner: NodeId, val children: Vector[NodeId], var index: Int)

  private def frameAround(document: DocumentRead, node: NodeId): Option[Frame] =
    document.parentOf(node).map { parent =>
      val siblings = document.childrenOf(parent)
      new Frame(parent, siblings, siblings.indexOf(node))
    }

  /** A position in the flow of one story, moving forward or backward over its nodes. It never
    * enters an opaque element and never leaves the story it started in.
    */
  private final class Cursor(document: DocumentRead, start: NodeId, forward: Boolean):
    // The levels the walk knows, outermost first. It begins with the start node's own level and
    // learns a level above only when it has to leave the one below: looking a node up among the
    // root's children costs the length of that list, and most walks end inside one block.
    private val frames = mutable.ArrayBuffer.empty[Frame]
    frameAround(document, start).foreach(frames += _)

    /** Moves on from the current node and returns where the walk stands then, or `None` at the
      * story's edge. With `enter` the walk goes into the current node's children first, unless the
      * node is opaque or has none; otherwise to its neighbour, or the neighbour of the nearest
      * ancestor that has one.
      */
    def step(enter: Boolean): Option[NodeId] =
      if frames.isEmpty then None
      else
        val top     = frames.last
        val current = top.children(top.index)
        val inner   =
          if enter && entered(document, current) then document.childrenOf(current)
          else Vector.empty
        if inner.nonEmpty then
          val frame = new Frame(current, inner, if forward then 0 else inner.length - 1)
          frames += frame
          Some(inner(frame.index))
        else neighbour()

    private def neighbour(): Option[NodeId] =
      var result = Option.empty[NodeId]
      while result.isEmpty && frames.nonEmpty do
        val top  = frames.last
        val next = if forward then top.index + 1 else top.index - 1
        if next >= 0 && next < top.children.length then
          top.index = next
          result = Some(top.children(next))
        else
          frames.remove(frames.length - 1)
          // Out of siblings on the outermost level the walk knows: one level up, unless that
          // would leave the story.
          if frames.isEmpty && !isStoryTop(document, top.owner) then
            frameAround(document, top.owner).foreach(frames += _)
      result

  /** The nodes after `start` in its story's flow, in document order: an element before its
    * children, an opaque element without them. With `enter` the walk begins inside `start`,
    * otherwise behind it.
    */
  private def following(document: DocumentRead, start: NodeId, enter: Boolean): Iterator[NodeId] =
    new Steps:
      private val cursor                   = new Cursor(document, start, forward = true)
      private var first                    = true
      protected def step(): Option[NodeId] =
        val reached = cursor.step(if first then enter else true)
        first = false
        reached

  /** An iterator that takes a step only when its next element is asked for. A walk that looked one
    * element ahead would leave a block to find the element behind the one it was asked for, and
    * leaving a top-level block is what costs a look through the root's child list.
    */
  private abstract class Steps extends Iterator[NodeId]:
    private var pending  = Option.empty[NodeId]
    private var finished = false
    protected def step(): Option[NodeId]
    def hasNext: Boolean =
      if pending.isEmpty && !finished then
        pending = step()
        finished = pending.isEmpty
      pending.isDefined
    def next(): NodeId =
      if !hasNext then
        throw new NoSuchElementException("the walk has reached the edge of its story")
      val current = pending.get
      pending = None
      current

  /** What a caret passes before `start` in its story's flow, nearest first: runs, atoms, opaque
    * elements and elements without children. An element the walk goes into is not yielded itself.
    */
  private def preceding(document: DocumentRead, start: NodeId): Iterator[NodeId] =
    new Steps:
      private val cursor                   = new Cursor(document, start, forward = false)
      private var first                    = true
      protected def step(): Option[NodeId] =
        val reached = deepest(cursor.step(enter = !first))
        first = false
        reached
      // Goes on down to the last leaf of whatever the cursor has reached.
      private def deepest(reached: Option[NodeId]): Option[NodeId] =
        var current = reached
        while current.exists(id => entered(document, id) && document.childrenOf(id).nonEmpty)
        do current = cursor.step(enter = true)
        current

  /** The runs after the start of `node` in its story, nearest first: the runs inside `node` first,
    * unless it is opaque or the top of another story, then the runs behind it. For the root or the
    * head, which are the tops of their own stories, the runs of that story.
    */
  def runsAfter(document: DocumentRead, node: NodeId): Iterator[NodeId] =
    if document.parentOf(node).isEmpty then runs(document, node)
    else following(document, node, enter = true).filter(isRun(document, _))

  /** The runs before `node` in its story, nearest first. */
  def runsBefore(document: DocumentRead, node: NodeId): Iterator[NodeId] =
    preceding(document, node).filter(isRun(document, _))

  /** The run after this one in its story, or `None` at the story's end. */
  def nextRun(document: DocumentRead, run: NodeId): Option[NodeId] =
    val runs = runsAfter(document, run)
    if runs.hasNext then Some(runs.next()) else None

  /** The run before this one in its story, or `None` at the story's start. */
  def previousRun(document: DocumentRead, run: NodeId): Option[NodeId] =
    val runs = runsBefore(document, run)
    if runs.hasNext then Some(runs.next()) else None

  /** The runs from `first` to `last` in the flow of their story, both included; empty when `last`
    * does not follow `first` there.
    */
  def runsBetween(document: DocumentRead, first: NodeId, last: NodeId): Vector[NodeId] =
    if first == last then Vector(first)
    else if !sameStory(document, first, last) then Vector.empty
    else
      val collected = Vector.newBuilder[NodeId]
      collected += first
      val runs    = runsAfter(document, first)
      var reached = false
      while !reached && runs.hasNext do
        val run = runs.next()
        collected += run
        reached = run == last
      if reached then collected.result() else Vector.empty

  // -----------------------------------------------------------------------------------------
  // Walking below a node
  // -----------------------------------------------------------------------------------------

  /** The nodes below `top` in document order, without `top` and without the inside of the opaque
    * elements and the other stories below it. Lazy. `top` itself may be opaque or a story: a note
    * is opaque to its paragraph and the top of its own story.
    */
  def nodes(document: DocumentRead, top: NodeId): Iterator[NodeId] =
    new Iterator[NodeId]:
      private val stack    = mutable.ArrayBuffer.empty[Frame]
      private var pending  = enter(top, always = true)
      def hasNext: Boolean = pending.isDefined
      def next(): NodeId   =
        val current = pending.get
        pending = enter(current, always = false)
        current
      // Into the node's children if it has any and may be entered, otherwise on to what follows.
      private def enter(current: NodeId, always: Boolean): Option[NodeId] =
        val inner =
          if always || entered(document, current) then document.childrenOf(current)
          else Vector.empty
        if inner.nonEmpty then
          stack += new Frame(current, inner, 0)
          Some(inner(0))
        else
          var result = Option.empty[NodeId]
          while result.isEmpty && stack.nonEmpty do
            val level = stack.last
            if level.index + 1 < level.children.length then
              level.index += 1
              result = Some(level.children(level.index))
            else stack.remove(stack.length - 1)
          result

  /** The runs of a story in order. Lazy. */
  def runs(document: DocumentRead, story: NodeId): Iterator[NodeId] =
    nodes(document, story).filter(isRun(document, _))

  /** The block a node's text belongs to: the nearest ancestor that is not an inline element. */
  def blockOf(document: DocumentRead, node: NodeId): Option[NodeId] =
    document
      .ancestorsOf(node)
      .find(id => !document.node(id).exists(_.isInstanceOf[InlineElementNode]))

  /** The blocks that hold a story's text, in order: for each run its block, once. Lazy. */
  def blocks(document: DocumentRead, story: NodeId): Iterator[NodeId] =
    var last = Option.empty[NodeId]
    runs(document, story).flatMap { run =>
      val block = blockOf(document, run)
      if block == last then None
      else
        last = block
        block
    }

  /** The first run below `node`, or `node` itself if it is a run. Stays out of the opaque elements
    * and the other stories below it.
    */
  def firstRunIn(document: DocumentRead, node: NodeId): Option[NodeId] =
    if isRun(document, node) then Some(node)
    else
      val inside = runs(document, node)
      if inside.hasNext then Some(inside.next()) else None

  /** The last run below `node`, or `node` itself if it is a run. */
  def lastRunIn(document: DocumentRead, node: NodeId): Option[NodeId] =
    if isRun(document, node) then Some(node)
    else
      val children = document.childrenOf(node)
      val stack    = mutable.ArrayBuffer(new Frame(node, children, children.length - 1))
      var result   = Option.empty[NodeId]
      while result.isEmpty && stack.nonEmpty do
        val level = stack.last
        if level.index < 0 then stack.remove(stack.length - 1)
        else
          val current = level.children(level.index)
          level.index -= 1
          if isRun(document, current) then result = Some(current)
          else if entered(document, current) then
            val inner = document.childrenOf(current)
            if inner.nonEmpty then stack += new Frame(current, inner, inner.length - 1)
      result

  /** The first caret position of a story: the start of its first run, or the boundary before its
    * first child when it has no text.
    */
  def firstCaret(document: DocumentRead, story: NodeId): Option[Point] =
    if !document.contains(story) then None
    else
      Some(
        firstRunIn(document, story)
          .map(Point.textBefore(_, 0))
          .getOrElse(Point.childrenBefore(story, 0))
      )

  /** The last caret position of a story: the end of its last run, or the boundary behind its last
    * child when it has no text.
    */
  def lastCaret(document: DocumentRead, story: NodeId): Option[Point] =
    if !document.contains(story) then None
    else
      Some(
        lastRunIn(document, story)
          .flatMap(run =>
            document.node(run).collect { case text: TextNode =>
              Point.textBefore(run, text.text.length)
            }
          )
          .getOrElse(Point.childrenBefore(story, document.childrenOf(story).length))
      )

  // -----------------------------------------------------------------------------------------
  // Points
  // -----------------------------------------------------------------------------------------

  /** Whether a walk that leaves this node upwards would leave its story. */
  private def isTop(document: DocumentRead, node: NodeId): Boolean =
    isStoryTop(document, node) || document.parentOf(node).isEmpty

  /** The first run at or after a point, in the flow of the point's story. */
  def runAtOrAfter(document: DocumentRead, point: Point): Option[NodeId] = point match
    case Point.Text(node, _, _)           => Some(node)
    case Point.Children(parent, index, _) =>
      val children = document.childrenOf(parent)
      var at       = math.max(index, 0)
      var found    = Option.empty[NodeId]
      while found.isEmpty && at < children.length do
        if entered(document, children(at)) then found = firstRunIn(document, children(at))
        at += 1
      found.orElse {
        if isTop(document, parent) then None
        else
          val behind = following(document, parent, enter = false).filter(isRun(document, _))
          if behind.hasNext then Some(behind.next()) else None
      }

  /** The last run at or before a point, in the flow of the point's story. */
  def runAtOrBefore(document: DocumentRead, point: Point): Option[NodeId] = point match
    case Point.Text(node, _, _)           => Some(node)
    case Point.Children(parent, index, _) =>
      val children = document.childrenOf(parent)
      var at       = math.min(index, children.length) - 1
      var found    = Option.empty[NodeId]
      while found.isEmpty && at >= 0 do
        if entered(document, children(at)) then found = lastRunIn(document, children(at))
        at -= 1
      found.orElse(if isTop(document, parent) then None else previousRun(document, parent))
