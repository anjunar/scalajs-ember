package ember.editor.decoration

import ember.editor.core.*

import scala.collection.mutable

/** The decorations of one source at one revision, immutable (docs/WORD-LEVEL-PLAN.md, 5.8).
  *
  * ==Mapped, not recomputed==
  *
  * [[map]] carries a set through a commit's [[PositionMapping]]: a set computed for revision ''n''
  * stays in place on revision ''n+1'' until its source answers again. That is what lets a slow
  * source, such as a spell checker or a highlighter in a worker, answer later without the marks
  * jumping meanwhile. An inline decoration whose text is gone, and a node decoration whose node is
  * gone, are dropped.
  *
  * ==Groups==
  *
  * The decorations are kept in groups, each under a node: the block an analysis answered for, or
  * any node a source chooses (a source that computes everything at once may put all of it under the
  * root). A source that answers block by block replaces one group and leaves the others alone.
  */
final class DecorationSet private (private val groups: Map[NodeId, Vector[Decoration]]):

  /** Every decoration. */
  def decorations: Vector[Decoration] = groups.valuesIterator.flatten.toVector

  /** The decorations of one group. */
  def group(key: NodeId): Vector[Decoration] = groups.getOrElse(key, Vector.empty)

  /** The keys of the groups that hold anything. */
  def keys: Set[NodeId] = groups.keySet

  def isEmpty: Boolean = groups.isEmpty

  def nonEmpty: Boolean = groups.nonEmpty

  /** The number of decorations. */
  def size: Int = groups.valuesIterator.map(_.size).sum

  /** This set with one group replaced; an empty group is removed. */
  def updated(key: NodeId, decorations: Vector[Decoration]): DecorationSet =
    if decorations.isEmpty then removed(key)
    else if groups.get(key).contains(decorations) then this
    else new DecorationSet(groups.updated(key, decorations))

  /** This set without one group. */
  def removed(key: NodeId): DecorationSet =
    if groups.contains(key) then new DecorationSet(groups - key) else this

  /** Both sets; groups under the same key are joined. */
  def ++(other: DecorationSet): DecorationSet =
    if other.isEmpty then this
    else if isEmpty then other
    else
      new DecorationSet(other.groups.foldLeft(groups) { case (all, (key, more)) =>
        all.updated(key, all.getOrElse(key, Vector.empty) ++ more)
      })

  /** The inline decorations. */
  def inline: Vector[Decoration.Inline] =
    decorations.collect { case decoration: Decoration.Inline => decoration }

  /** The node decorations. */
  def blocks: Vector[Decoration.Block] =
    decorations.collect { case decoration: Decoration.Block => decoration }

  /** The set carried through a mapping: see the class comment. */
  def map(mapping: PositionMapping): DecorationSet =
    if isEmpty then this
    else
      var changed = false
      val next    = groups.flatMap { (key, decorations) =>
        val mapped = decorations.flatMap(DecorationSet.mapOne(_, mapping))
        if mapped != decorations then changed = true
        Option.when(mapped.nonEmpty)(key -> mapped)
      }
      if changed then new DecorationSet(next) else this

  /** The inline decorations cut at their runs, by run: what a painter draws on each text node. A
    * decoration whose ends no longer lie in order, or in runs of the document, is left out.
    */
  def segments(document: DocumentRead): Map[NodeId, Vector[InlineSegment]] =
    val out = mutable.LinkedHashMap.empty[NodeId, Vector[InlineSegment]]
    inline.foreach { decoration =>
      DecorationSet.cut(document, decoration).foreach { (run, segment) =>
        out.updateWith(run)(found => Some(found.getOrElse(Vector.empty) :+ segment)): Unit
      }
    }
    out.toMap

  override def equals(other: Any): Boolean = other match
    case set: DecorationSet => (set eq this) || set.groups == groups
    case _                  => false

  override def hashCode: Int = groups.hashCode

  override def toString: String = s"DecorationSet(${decorations.mkString(", ")})"

object DecorationSet:

  val empty: DecorationSet = new DecorationSet(Map.empty)

  /** One group. */
  def of(key: NodeId, decorations: Vector[Decoration]): DecorationSet =
    empty.updated(key, decorations)

  /** The most runs one inline decoration is cut into before it counts as broken. */
  private val MaxRuns = 100000

  private def mapOne(decoration: Decoration, mapping: PositionMapping): Option[Decoration] =
    decoration match
      case Decoration.Inline(from, to, style) =>
        (mapping.map(from).point, mapping.map(to).point) match
          case (start: Point.Text, end: Point.Text)
              if start.node != end.node || start.utf16Offset < end.utf16Offset =>
            if (start eq from) && (end eq to) then Some(decoration)
            else Some(Decoration.Inline(start, end, style))
          case _ => None
      case Decoration.Widget(at, key, side) =>
        val point = mapping.map(at).point
        Some(if point == at then decoration else Decoration.Widget(point, key, side))
      case Decoration.Block(node, _) =>
        Option.unless(mapping.removedNodes.contains(node))(decoration)
      case Decoration.Margin(anchor, _) =>
        Option.unless(mapping.removedNodes.contains(anchor))(decoration)

  /** An inline decoration as pieces of runs, from its start to its end in document order. */
  private[decoration] def cut(
      document: DocumentRead,
      decoration: Decoration.Inline
  ): Vector[(NodeId, InlineSegment)] =
    val from  = decoration.from
    val to    = decoration.to
    val style = decoration.style
    if from.node == to.node then
      lengthOf(document, from.node) match
        case Some(length) =>
          val start = clamp(from.utf16Offset, length)
          val end   = clamp(to.utf16Offset, length)
          if start < end then Vector(from.node -> InlineSegment(start, end, style))
          else Vector.empty
        case None => Vector.empty
    else
      (lengthOf(document, from.node), lengthOf(document, to.node)) match
        case (Some(first), Some(_)) =>
          val pieces = Vector.newBuilder[(NodeId, InlineSegment)]
          val start  = clamp(from.utf16Offset, first)
          if start < first then pieces += from.node -> InlineSegment(start, first, style)
          var current = next(document, from.node)
          var steps   = 0
          var reached = false
          while !reached && current.isDefined && steps < MaxRuns do
            val id = current.get
            if id == to.node then
              reached = true
              val end = clamp(to.utf16Offset, lengthOf(document, id).getOrElse(0))
              if end > 0 then pieces += id -> InlineSegment(0, end, style)
            else
              document.node(id) match
                case Some(text: TextNode) if text.text.nonEmpty =>
                  pieces += id -> InlineSegment(0, text.text.length, style)
                case _ => ()
              current = next(document, id)
            steps += 1
          if reached then pieces.result() else Vector.empty
        case _ => Vector.empty

  private def lengthOf(document: DocumentRead, run: NodeId): Option[Int] =
    document.node(run).collect { case text: TextNode => text.text.length }

  private def clamp(offset: Int, length: Int): Int = math.max(0, math.min(offset, length))

  /** The node after `id` in document order: its first child, else the next sibling of it or of the
    * nearest ancestor that has one.
    */
  private def next(document: DocumentRead, id: NodeId): Option[NodeId] =
    val children = document.childrenOf(id)
    if children.nonEmpty then Some(children.head)
    else
      var current = id
      var result  = Option.empty[NodeId]
      var done    = false
      while !done do
        document.parentOf(current) match
          case None         => done = true
          case Some(parent) =>
            val siblings = document.childrenOf(parent)
            val index    = siblings.indexOf(current)
            if index >= 0 && index + 1 < siblings.length then
              result = Some(siblings(index + 1))
              done = true
            else current = parent
      result

/** A piece of an inline decoration inside one run: `[start, end)` of its text, in UTF-16 units. */
final case class InlineSegment(start: Int, end: Int, style: DecorationStyle)
