package ember.editor.clipboard

import ember.editor.core.*
import ember.editor.richtext.*
import scala.collection.mutable.{LinkedHashSet, Map}

/** A validated, detached slice. Open depths count containers below its synthetic root along the
  * first/last branch. IDs are retained on extraction and remapped only when inserting a copy into a
  * receiving document.
  *
  * ==The head==
  *
  * A fragment of a document with a head may carry a head of its own (docs/WORD-LEVEL-PLAN.md,
  * section 5.2.2 and C-WL12): the head nodes its content names through [[HeadReference]], the nodes
  * those name in turn, and the parts above them. A paste merges them into the receiving document's
  * head by id, keeping their ids. A fragment whose content names nothing in the head has none, and
  * is the fragment of 2.x.
  */
final class DocumentFragment private (
    val document: Document,
    val openStart: Int,
    val openEnd: Int
):
  def roots: Vector[NodeId] = document.childrenOf(document.rootId)
  def isEmpty: Boolean      = roots.isEmpty

  /** The head parts the fragment carries; empty when it has no head. */
  def head: Vector[NodeId] = document.headId.map(document.childrenOf).getOrElse(Vector.empty)

object DocumentFragment:
  def create(
      document: Document,
      openStart: Int = 0,
      openEnd: Int = 0
  ): Either[ClipboardError, DocumentFragment] =
    def depth(first: Boolean): Int =
      var children = document.childrenOf(document.rootId)
      var result   = 0
      var more     = true
      while children.nonEmpty && more do
        document.node(if first then children.head else children.last) match
          case Some(element: ElementNode) =>
            result += 1
            children = element.children
          case _ => more = false
      result
    Either.cond(
      openStart >= 0 && openEnd >= 0 && openStart <= depth(true) && openEnd <= depth(false),
      new DocumentFragment(document, openStart, openEnd),
      ClipboardError("Ungültige offene Fragmentgrenze.")
    )

  def extract(document: Document, selection: Selection): Either[ClipboardError, DocumentFragment] =
    val errors = SelectionSupport.core.validate(selection, document)
    if errors.nonEmpty then Left(ClipboardError(errors.map(_.render).mkString("; ")))
    else
      val range = selection match
        case r: RangeSelection => Some(r.ordered(document))
        case _                 => None
      val selected = selection match
        case n: NodeSelection => n.normalized(document).nodes
        case _                => Set.empty[NodeId]
      // The story the selection is in, whose top stands in for the fragment's root (C-WL16): a copy
      // inside a note is the note's blocks, not the body paragraph around the note, and a copy in a
      // header under the head is the header's blocks.
      val top = range
        .map((start, _) => Flow.storyOfPoint(document, start))
        .orElse(
          selected.toVector
            .sortWith((left, right) =>
              document
                .comparePoints(Point.childrenBefore(left, 0), Point.childrenBefore(right, 0)) < 0
            )
            .headOption
            .map(Flow.storyOf(document, _))
        )
        .getOrElse(document.rootId)
      val kept                       = Map.empty[NodeId, EditorNode]
      def whole(id: NodeId): Boolean =
        if selected.nonEmpty then
          selected.contains(id) || document.ancestorsOf(id).exists(selected.contains)
        else
          range.exists { (start, end) =>
            (document.parentOf(id), document.indexOfChild(id)) match
              case (Some(parent), Some(index)) =>
                document.comparePoints(start, Point.childrenBefore(parent, index)) <= 0 &&
                document.comparePoints(end, Point.childrenBefore(parent, index + 1)) >= 0
              case _ => false
          }
      document.subtreeOf(top).flatMap(document.node).toVector.reverse.foreach {
        case story if story.id == top =>
          kept(document.rootId) =
            RootNode(document.rootId, document.childrenOf(top).filter(kept.contains))
        case text: TextNode =>
          if whole(text.id) then kept(text.id) = text
          else
            range.foreach { (start, end) =>
              if document.comparePoints(end, Point.textBefore(text.id, 0)) > 0 &&
                document.comparePoints(start, Point.textBefore(text.id, text.text.length)) < 0
              then
                val from  = if start.owner == text.id then start.offset else 0
                val until = if end.owner == text.id then end.offset else text.text.length
                if until > from then
                  kept(text.id) = text.copy(text = text.text.substring(from, until))
            }
        case element: ElementNode =>
          val children = element.children.filter(kept.contains)
          if children.nonEmpty || whole(element.id) then
            kept(element.id) = FragmentNodes.children(document, element, children)
        case atom => if whole(atom.id) then kept(atom.id) = atom
      }
      def open(point: Point): Int =
        val chain = document.ancestorsOf(point.owner).takeWhile(_ != top) ++
          (point match
            case Point.Children(id, _, _) if id != top => Vector(id)
            case _                                     => Vector.empty)
        chain.count(kept.contains)
      val edges = range.map { (a, b) => (open(a), open(b)) }.getOrElse {
        val order               = document.subtreeOf(top).filter(selected.contains).toVector
        def parents(id: NodeId) = document.ancestorsOf(id).takeWhile(_ != top).size
        if order.isEmpty then (0, 0) else (parents(order.head), parents(order.last))
      }
      val body                            = kept.values.toVector
      def build(head: Vector[EditorNode]) = Document.build(
        document.schema,
        document.rootId,
        body ++ head,
        if head.isEmpty then None else document.headId
      )
      headsFor(document, body).iterator
        .map(build)
        .collectFirst { case built @ Right(_) => built }
        .getOrElse(build(Vector.empty))
        .left
        .map(v => ClipboardError(v.map(_.render).mkString("; ")))
        .flatMap(create(_, edges._1, edges._2))

  /** The heads a copy of `body` may carry, the narrowest first.
    *
    * The first holds the head nodes the body names, everything those name in turn, and each one's
    * ancestors up to the head with their children narrowed to what is carried. A head part may
    * refuse to be narrowed -- its validation sees children missing -- and the second therefore
    * holds every part that is named into, whole. A copy whose head is refused both ways carries
    * none: the content is what was asked for.
    */
  private def headsFor(document: Document, body: Vector[EditorNode]): Vector[Vector[EditorNode]] =
    document.headId match
      case None         => Vector.empty
      case Some(headId) =>
        val named                         = LinkedHashSet.empty[NodeId]
        def visit(node: EditorNode): Unit =
          HeadReference.namedBy(node).foreach { id =>
            if id != headId && document.contains(id) && document.topOf(id) == headId &&
              named.add(id)
            then document.subtreeOf(id).flatMap(document.node).foreach(visit)
          }
        body.foreach(visit)
        if named.isEmpty then Vector.empty
        else
          val whole    = named.iterator.flatMap(document.subtreeOf).toSet
          val carried  = whole ++ whole.iterator.flatMap(document.ancestorsOf)
          val narrowed = document.inHeadOrder
            .filter(node => carried.contains(node.id))
            .map {
              case element: ElementNode if !whole.contains(element.id) =>
                FragmentNodes.children(document, element, element.children.filter(carried.contains))
              case node => node
            }
            .toVector
          val parts     = document.childrenOf(headId).filter(carried.contains)
          val wholeHead = document.node(headId).toVector.collect { case head: ElementNode =>
            FragmentNodes.children(document, head, parts)
          } ++ parts.flatMap(document.subtreeOf).flatMap(document.node)
          Vector(narrowed, wholeHead)
