package ember.editor.review

import ember.editor.core.*
import ember.editor.richtext.{Flow, HeadingNode, Isolation, ParagraphNode, StoryNode}
import ember.editor.table.TableRowNode

import scala.collection.mutable

/** One thing in the flow of a story that a tracked change can take (docs/WORD-LEVEL-PLAN.md, 5.9;
  * D-WL193): characters of a run, an inline unit, the mark at a text block's end, a block the flow
  * passes as one, or a table row that a range takes whole.
  */
private[review] enum Piece:

  /** The characters `from` until `to` of a run. */
  case Chars(run: TextNode, from: Int, to: Int)

  /** An inline unit: a picture, a break, a field, a note's reference. */
  case Atom(node: MarkedNode, parent: NodeId, index: Int)

  /** The mark at the end of a text block: what Enter makes and Backspace at the next block's start
    * takes away.
    */
  case End(block: NodeId)

  /** A block that the flow passes as one: a horizontal line, a table of contents, a section break.
    */
  case Block(node: EditorNode, parent: NodeId, index: Int)

  /** A table row; reported before its cells. */
  case Row(row: EditorNode, table: NodeId, index: Int)

/** Walking the flow for the review: which pieces a range takes, the piece before or after a caret,
  * and the points around them.
  */
private[review] object ReviewFlow:

  // -----------------------------------------------------------------------------------------
  // Kinds of nodes
  // -----------------------------------------------------------------------------------------

  /** A block that holds text: a paragraph, a heading, and any block whose children are runs. */
  def isTextBlock(document: DocumentRead, id: NodeId): Boolean =
    document.node(id).exists {
      case _: ParagraphNode | _: HeadingNode => true
      case _: InlineElementNode              => false
      case _: OpaqueElementNode              => false
      case _: StoryNode                      => false
      case element: ElementNode              =>
        element.children.exists(child => document.node(child).exists(_.isInstanceOf[TextNode]))
      case _ => false
    }

  /** Whether the flow passes the node as one block: an atom, an opaque element, a story. */
  def passedWhole(node: EditorNode): Boolean = !entered(node) && !node.isInstanceOf[MarkedNode]

  /** Whether the walk goes into the node: a container of blocks, a row, a cell, an inline element.
    */
  private def entered(node: EditorNode): Boolean = node match
    case _: OpaqueElementNode => false
    case _: StoryNode         => false
    case _: ElementNode       => true
    case _                    => false

  private def isRow(node: EditorNode): Boolean = node.isInstanceOf[TableRowNode]

  // -----------------------------------------------------------------------------------------
  // Pieces of a range
  // -----------------------------------------------------------------------------------------

  /** The pieces that the range from `start` to `end` takes, in document order. Points in two
    * stories take nothing.
    */
  def pieces(document: DocumentRead, start: Point, end: Point): Vector[Piece] =
    val story = Flow.storyOfPoint(document, start)
    if Flow.storyOfPoint(document, end) != story || document.comparePoints(start, end) >= 0 then
      Vector.empty
    else
      val children = document.childrenOf(story)
      val first    = topIndex(document, story, start, isEnd = false)
      val last     = math.min(topIndex(document, story, end, isEnd = true), children.length - 1)
      val out      = Vector.newBuilder[Piece]
      var index    = math.max(first, 0)
      while index <= last do
        walk(document, story, index, start, end, out)
        index += 1
      out.result()

  /** Every piece below `top`, in document order. */
  def all(document: DocumentRead, top: NodeId): Vector[Piece] =
    val out      = Vector.newBuilder[Piece]
    val children = document.childrenOf(top)
    children.indices.foreach(index => walkAll(document, top, index, out))
    out.result()

  /** The index in the story's children of the top block that holds `point`. */
  private def topIndex(document: DocumentRead, story: NodeId, point: Point, isEnd: Boolean): Int =
    if point.owner == story then if isEnd then point.offset else point.offset
    else
      (point.owner +: document.ancestorsOf(point.owner))
        .find(id => document.parentOf(id).contains(story))
        .flatMap(document.indexOfChild)
        .getOrElse(0)

  private def walkAll(
      document: DocumentRead,
      parent: NodeId,
      index: Int,
      out: mutable.Builder[Piece, Vector[Piece]]
  ): Unit =
    val id = document.childrenOf(parent)(index)
    document.node(id).foreach {
      case run: TextNode          => out += Piece.Chars(run, 0, run.text.length)
      case atom: MarkedNode       => out += Piece.Atom(atom, parent, index)
      case node if !entered(node) => out += Piece.Block(node, parent, index)
      case node                   =>
        if isRow(node) then out += Piece.Row(node, parent, index)
        val children = document.childrenOf(id)
        children.indices.foreach(walkAll(document, id, _, out))
        if isTextBlock(document, id) && endsMark(document, id) then out += Piece.End(id)
    }

  private def walk(
      document: DocumentRead,
      parent: NodeId,
      index: Int,
      start: Point,
      end: Point,
      out: mutable.Builder[Piece, Vector[Piece]]
  ): Unit =
    val id     = document.childrenOf(parent)(index)
    val before = Point.childrenBefore(parent, index)
    val after  = Point.childrenBefore(parent, index + 1)
    // Wholly outside: nothing; wholly inside: everything.
    if document.comparePoints(after, start) <= 0 || document.comparePoints(end, before) <= 0 then ()
    else if document.comparePoints(start, before) <= 0 && document.comparePoints(after, end) <= 0 &&
      !isTextBlock(document, id)
    then walkAll(document, parent, index, out)
    else
      document.node(id).foreach {
        case run: TextNode =>
          val length = run.text.length
          val from   =
            if start.owner == id then math.min(math.max(start.offset, 0), length)
            else if document.comparePoints(start, Point.textBefore(id, 0)) <= 0 then 0
            else length
          val to =
            if end.owner == id then math.min(math.max(end.offset, 0), length)
            else if document.comparePoints(Point.textBefore(id, length), end) <= 0 then length
            else 0
          if from < to then out += Piece.Chars(run, from, to)
        case atom: MarkedNode =>
          if document.comparePoints(start, before) <= 0 && document.comparePoints(after, end) <= 0
          then out += Piece.Atom(atom, parent, index)
        case node if !entered(node) =>
          if document.comparePoints(start, before) <= 0 && document.comparePoints(after, end) <= 0
          then out += Piece.Block(node, parent, index)
        case node =>
          if isRow(node) && document.comparePoints(start, before) <= 0 &&
            document.comparePoints(after, end) <= 0
          then out += Piece.Row(node, parent, index)
          val children = document.childrenOf(id)
          children.indices.foreach(walk(document, id, _, start, end, out))
          if isTextBlock(document, id) && endsMark(document, id) then
            val mark = Point.childrenBefore(id, children.length)
            if document.comparePoints(start, mark) <= 0 && document.comparePoints(mark, end) < 0 &&
              !endInside(document, id, end)
            then out += Piece.End(id)
      }

  /** Whether `end` lies inside the block itself, so that the range stops before the block's mark.
    */
  private def endInside(document: DocumentRead, block: NodeId, end: Point): Boolean =
    end.owner == block || document.ancestorsOf(end.owner).contains(block)

  /** Whether a text block's end is a mark that can be taken: there is a text block after it in its
    * story, in the same isolated region, to join with.
    */
  def endsMark(document: DocumentRead, block: NodeId): Boolean =
    following(document, block).isDefined

  /** The text block that follows `block` in the flow of its story, if a join may reach it: the next
    * text block in document order, empty or not, in the same isolated region (as Backspace joins).
    * A block passed whole, such as a section break or a table of contents, stands between.
    */
  def following(document: DocumentRead, block: NodeId): Option[NodeId] =
    def first(id: NodeId): Option[Option[NodeId]] =
      if isTextBlock(document, id) then Some(Some(id))
      else
        document.node(id) match
          case Some(node) if entered(node) && !node.isInstanceOf[InlineElementNode] =>
            document.childrenOf(id).iterator.map(first).collectFirst { case Some(found) => found }
          case Some(node) if node.isInstanceOf[InlineElementNode] => None
          case _                                                  => Some(None)
    var current = block
    var found   = Option.empty[Option[NodeId]]
    while found.isEmpty && !document.node(current).exists(_.isInstanceOf[StoryNode]) &&
      current != document.rootId
    do
      (document.parentOf(current), document.indexOfChild(current)) match
        case (Some(parent), Some(index)) =>
          found = document.childrenOf(parent).iterator.drop(index + 1).map(first).collectFirst {
            case Some(next) => next
          }
          current = parent
        case _ => found = Some(None)
    found.flatten.filter(other =>
      Isolation.shared(document, block, other) && Flow.sameStory(document, block, other)
    )

  // -----------------------------------------------------------------------------------------
  // Points
  // -----------------------------------------------------------------------------------------

  /** The point at the start of a piece. */
  def startOf(document: DocumentRead, piece: Piece): Point = piece match
    case Piece.Chars(run, from, _)     => Point.textBefore(run.id, from)
    case Piece.Atom(_, parent, index)  => Point.childrenBefore(parent, index)
    case Piece.End(block)              => endOfText(document, block)
    case Piece.Block(_, parent, index) => Point.childrenBefore(parent, index)
    case Piece.Row(_, table, index)    => Point.childrenBefore(table, index)

  /** The point at the end of a piece. */
  def endOf(document: DocumentRead, piece: Piece): Point = piece match
    case Piece.Chars(run, _, to)      => Point.textBefore(run.id, to)
    case Piece.Atom(_, parent, index) => Point.childrenAfter(parent, index + 1)
    case Piece.End(block)             =>
      following(document, block).map(startOfText(document, _)).getOrElse(endOfText(document, block))
    case Piece.Block(_, parent, index) => Point.childrenAfter(parent, index + 1)
    case Piece.Row(_, table, index)    => Point.childrenAfter(table, index + 1)

  /** Where a caret stands at the end of a block's text. */
  def endOfText(document: DocumentRead, block: NodeId): Point =
    val children = document.childrenOf(block)
    children.lastOption.flatMap(document.node) match
      case Some(run: TextNode) => Point.textBefore(run.id, run.text.length)
      case _                   => Point.childrenBefore(block, children.length)

  /** Where a caret stands at the start of a block's text. */
  def startOfText(document: DocumentRead, block: NodeId): Point =
    document.childrenOf(block).headOption.flatMap(document.node) match
      case Some(run: TextNode) => Point.textBefore(run.id, 0)
      case _                   => Point.childrenBefore(block, 0)

  /** The point a selection's focus stands at, for a caret. */
  def caretOf(selection: Option[Selection]): Option[Point] =
    selection.collect { case range: RangeSelection if range.isCollapsed => range.focus }

  // -----------------------------------------------------------------------------------------
  // The piece beside a caret
  // -----------------------------------------------------------------------------------------

  /** The pieces of the top block that holds `caret` and of the blocks before it, nearest first,
    * each cut to what lies before the caret; lazily, a block at a time.
    */
  def before(document: DocumentRead, caret: Point): Iterator[Piece] =
    val story  = Flow.storyOfPoint(document, caret)
    val top    = topIndex(document, story, caret, isEnd = false)
    val story0 = Point.childrenBefore(story, 0)
    Iterator
      .iterate(top)(_ - 1)
      .takeWhile(_ >= 0)
      .flatMap { index =>
        val children = document.childrenOf(story)
        if index >= children.length then Iterator.empty
        else
          val out = Vector.newBuilder[Piece]
          if index == top then walk(document, story, index, story0, caret, out)
          else walkAll(document, story, index, out)
          out.result().reverseIterator
      }

  /** The pieces after `caret`, nearest first, a block at a time. */
  def after(document: DocumentRead, caret: Point): Iterator[Piece] =
    val story    = Flow.storyOfPoint(document, caret)
    val children = document.childrenOf(story)
    val top      = topIndex(document, story, caret, isEnd = false)
    val storyEnd = Point.childrenBefore(story, children.length)
    Iterator
      .iterate(math.max(top, 0))(_ + 1)
      .takeWhile(_ < children.length)
      .flatMap { index =>
        val out = Vector.newBuilder[Piece]
        if index == top then walk(document, story, index, caret, storyEnd, out)
        else walkAll(document, story, index, out)
        out.result().iterator
      }

  // -----------------------------------------------------------------------------------------
  // Marks and properties of a piece
  // -----------------------------------------------------------------------------------------

  /** The marks of a piece that has some. */
  def marksOf(piece: Piece): Option[MarkSet] = piece match
    case Piece.Chars(run, _, _) => Some(run.marks)
    case Piece.Atom(node, _, _) => Some(node.marks)
    case _                      => None

  /** The format of a block, if it carries one. */
  def formatOf(document: DocumentRead, block: NodeId): FormatSet =
    document.node(block) match
      case Some(formatted: FormattedNode) => formatted.format
      case _                              => FormatSet.empty
