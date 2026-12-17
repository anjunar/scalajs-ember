package ember.editor.review

import ember.editor.core.*
import ember.editor.richtext.StoryNode
import ember.editor.table.TableRowNode

/** The document as it was before its tracked changes, as a sequence of tokens without node ids
  * (docs/WORD-LEVEL-PLAN.md, 5.9; D-WL196): what rejecting every change would leave, read without
  * making it.
  *
  * Its use is the safety net: with tracking on, an edit by the user may change the document as it
  * will be, never the document as it was. So the original of what an edit touched must read the
  * same before and after it; an edit that breaks this changed text without recording it.
  */
private[review] object OriginalView:

  /** One token of the original. */
  enum Token:
    case Text(text: String, marks: MarkSet)
    case Unit(node: Any)
    case Open(node: Any)
    case Close
    case Start(kind: Any, format: FormatSet)
    case Stop

  private val Blank = NodeId("ember.review.blank")

  /** Whether the original of the body differs between `base` and `candidate`, which `changes` made
    * from it. Only the top blocks that changed are read, with one on each side: the original of a
    * block depends on whether the one before it continues into it.
    */
  def differs(base: DocumentRead, candidate: DocumentRead, changes: ChangeSet): Boolean =
    val root    = base.rootId
    val touched = changes.changedNodes ++ changes.touchedAncestors
    if !touched.contains(root) || candidate.rootId != root then false
    else
      val before = base.childrenOf(root)
      val after  = candidate.childrenOf(root)
      val limit  = math.min(before.length, after.length)
      var prefix = 0
      while prefix < limit && before(prefix) == after(prefix) && !touched(before(prefix)) do
        prefix += 1
      var suffix = 0
      while suffix < limit - prefix &&
        before(before.length - 1 - suffix) == after(after.length - 1 - suffix) &&
        !touched(before(before.length - 1 - suffix))
      do suffix += 1
      val from = math.max(prefix - 1, 0)
      tokens(base, root, from until math.min(before.length - suffix + 1, before.length)) !=
        tokens(candidate, root, from until math.min(after.length - suffix + 1, after.length))

  /** The tokens of the children `indices` of `parent`. */
  def tokens(document: DocumentRead, parent: NodeId, indices: Range): Vector[Token] =
    val out      = new Builder(document)
    val children = document.childrenOf(parent)
    indices.foreach(index => children.lift(index).foreach(out.visit))
    out.result()

  /** The tokens of the whole body. */
  def body(document: DocumentRead): Vector[Token] =
    tokens(document, document.rootId, document.childrenOf(document.rootId).indices)

  private final class Builder(document: DocumentRead):

    private val out  = Vector.newBuilder[Token]
    private var last = Option.empty[Token.Text]
    private var open = false

    def result(): Vector[Token] =
      flush()
      out.result()

    private def add(token: Token): Unit =
      flush()
      out += token

    private def flush(): Unit =
      last.foreach(out += _)
      last = None

    private def text(value: String, marks: MarkSet): Unit =
      if value.nonEmpty then
        last match
          case Some(Token.Text(previous, same)) if same == marks =>
            last = Some(Token.Text(previous + value, marks))
          case _ =>
            flush()
            last = Some(Token.Text(value, marks))

    def visit(id: NodeId): Unit =
      document.node(id).foreach {
        case run: TextNode =>
          if ReviewMarks.inOriginal(run.marks) then text(run.text, ReviewMarks.original(run.marks))
        case atom: MarkedNode =>
          if ReviewMarks.inOriginal(atom.marks) then
            add(Token.Unit(blank(document, atom)))
            nested(document.childrenOf(id))
        case row: TableRowNode if ReviewProperties.rowInserted(row.format).isDefined => ()
        case node if ReviewFlow.isTextBlock(document, id)                            =>
          val format = ReviewFlow.formatOf(document, id)
          if !open then
            add(Token.Start(kindOf(document, node, format), ReviewProperties.original(format)))
          open = false
          document.childrenOf(id).foreach(visit)
          if ReviewProperties.paragraphInserted(format).isDefined &&
            ReviewFlow.following(document, id).isDefined
          then open = true
          else add(Token.Stop)
        case node: StoryNode =>
          add(Token.Open(blank(document, node)))
          nested(document.childrenOf(id))
          add(Token.Close)
        case node: OpaqueElementNode =>
          // A section break: there or not. Its page setup and its headers are not tracked.
          add(Token.Unit(node.getClass.getName))
        case node: ElementNode =>
          add(Token.Open(blank(document, node)))
          node.children.foreach(visit)
          add(Token.Close)
        case node =>
          val format = ReviewFlow.formatOf(document, id)
          if ReviewProperties.paragraphInserted(format).isEmpty then
            add(Token.Unit(blank(document, node)))
      }

    /** A story inside a unit, a note's: its own flow. */
    private def nested(children: Vector[NodeId]): Unit =
      if children.nonEmpty then
        val inner = new Builder(document)
        children.foreach(inner.visit)
        add(Token.Open(Token.Stop))
        inner.result().foreach(add)
        add(Token.Close)

  // ---------------------------------------------------------------------------------------
  // Nodes without their ids
  // ---------------------------------------------------------------------------------------

  /** A text block's kind as the original had it. */
  private def kindOf(document: DocumentRead, node: EditorNode, format: FormatSet): Any =
    ReviewProperties.formatChanged(format).flatMap(_.kind).orElse(TextBlockKind.of(node)) match
      case Some(kind) => kind
      case None       => blank(document, node)

  /** The node without its id, its children, and its review marks and properties, which the original
    * replaces by what they recorded.
    */
  def blank(document: DocumentRead, node: EditorNode): EditorNode =
    val schema    = Some(document.schema)
    val rekeyed   = schema.flatMap(_.descriptorFor(node)).fold(node)(rekey(_, node))
    val childless = schema.flatMap(_.descriptorFor(rekeyed)) match
      case Some(element: ElementNodeType[?]) => emptied(element, rekeyed)
      case _                                 => rekeyed
    val marked = childless match
      case marked: MarkedNode => marked.withMarks(ReviewMarks.original(marked.marks))
      case other              => other
    marked match
      case formatted: FormattedNode =>
        formatted.withFormat(ReviewProperties.original(formatted.format))
      case other => other

  private def rekey[N <: EditorNode](descriptor: NodeType[N], node: EditorNode): EditorNode =
    descriptor.project(node).fold(node)(descriptor.rekey(_, Blank))

  private def emptied[N <: ElementNode](
      descriptor: ElementNodeType[N],
      node: EditorNode
  ): EditorNode =
    descriptor.project(node).fold(node)(descriptor.withChildren(_, Vector.empty))
