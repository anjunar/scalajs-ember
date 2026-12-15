package ember.editor.format

import ember.editor.core.*
import ember.editor.richtext.*

/** A session of the Word profile's formatting: the rich-text profile with the styles' say, the
  * format extension, and a document of paragraphs `p0`, `p1`, ... with runs `t0`, `t1`, ... and a
  * head `head` that holds the default template.
  */
final class FormatFixture(paragraphs: Vector[String], extensions: Vector[Extension] = Vector.empty):

  def this(paragraphs: String*) = this(paragraphs.toVector)

  val generator: NodeIdGenerator = NodeIdGenerator.sequential("n")

  val resolved: ResolvedExtensions =
    ExtensionResolver.resolve(FormatExtension.richText(generator) ++ extensions) match
      case Right(value) => value
      case Left(errors) => throw new IllegalStateException(errors.map(_.render).mkString("; "))

  val root: NodeId = NodeId("root")
  val head: NodeId = NodeId("head")

  private val blocks =
    (if paragraphs.isEmpty then Vector("") else paragraphs).zipWithIndex

  val session: EditorSession =
    EditorSession.create(
      Document.unsafe(
        resolved.schema,
        root,
        (RootNode(root, blocks.map((_, index) => NodeId(s"p$index"))) +:
          blocks.flatMap { (content, index) =>
            Vector(
              ParagraphNode(NodeId(s"p$index"), Vector(NodeId(s"t$index"))),
              TextNode(NodeId(s"t$index"), content)
            )
          }) ++
          (HeadNode(head, Vector(StyleSheetNode.fixedId)) +: DefaultTemplate.nodes),
        Some(head)
      ),
      resolved,
      resolved.sessionConfig()
    ) match
      case Right(value) => value
      case Left(errors) => throw new IllegalStateException(errors.map(_.render).mkString("; "))

  // -----------------------------------------------------------------------------------------
  // Reading
  // -----------------------------------------------------------------------------------------

  def document: Document = session.document

  def node(id: String): Option[EditorNode] = document.node(NodeId(id))

  def sheet: StyleSheet = StyleSheet.of(document)

  /** The blocks of the body, in order. */
  def blocksOfBody: Vector[EditorNode] = document.childrenOf(root).flatMap(document.node)

  /** Every text run of a block, in order. */
  def runs(block: String = "p0"): Vector[TextNode] =
    Flow
      .runs(document, NodeId(block))
      .flatMap(document.node)
      .collect { case run: TextNode => run }
      .toVector

  def textOf(block: String = "p0"): String = runs(block).map(_.text).mkString

  def typingMarks: TypingMarksValue = session.state.fields(TypingMarks)

  def usage: StyleUsageValue = session.state.fields(StyleUsage)

  def context: FormatContext = FormatContext.of(document)

  // -----------------------------------------------------------------------------------------
  // Changing
  // -----------------------------------------------------------------------------------------

  def edit(body: Transaction => Unit): Commit =
    session.update(body) match
      case Right(commit) => commit
      case Left(error)   => throw new AssertionError(s"refused: ${error.render}")

  def replace(node: EditorNode): Commit = edit(_.replace(node.id, node): Unit)

  def caretAt(node: String, offset: Int): Unit =
    edit(_.select(RangeSelection.caret(Point.textBefore(NodeId(node), offset))): Unit): Unit

  def selectRange(from: (String, Int), to: (String, Int)): Unit =
    edit(
      _.select(
        RangeSelection(
          Point.textBefore(NodeId(from._1), from._2),
          Point.textBefore(NodeId(to._1), to._2)
        )
      ): Unit
    ): Unit

  /** Selects all text of a block. */
  def selectBlock(block: String): Unit =
    val all = runs(block)
    selectRange((all.head.id.value, 0), (all.last.id.value, all.last.text.length))

  def dispatch[A](command: EditorCommand[A], payload: A): DispatchOutcome =
    session.dispatch(command, payload) match
      case Right(outcome) => outcome
      case Left(error)    => throw new AssertionError(s"refused: ${error.render}")

  def dispatch(command: EditorCommand[Unit]): DispatchOutcome = dispatch(command, ())
