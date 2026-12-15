package ember.editor.list

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.richtext.*

/** A session of the Word profile's lists: the rich text with the styles' say, the format extension,
  * lists and numbering, over paragraphs `p0`, `p1`, ... with runs `t0`, `t1`, ... and the default
  * template in the head.
  */
final class NumberingFixture(paragraphs: String*):

  val generator: NodeIdGenerator = NodeIdGenerator.sequential("n")

  val resolver: FormatMarkResolver = FormatMarkResolver(ListNumberings)

  private val resolved: ResolvedExtensions =
    ExtensionResolver.resolve(
      FormatExtension.richText(generator, resolver = resolver) ++
        Vector(ListExtension(generator), NumberingExtension(generator))
    ) match
      case Right(value) => value
      case Left(errors) => throw new IllegalStateException(errors.map(_.render).mkString("; "))

  val root: NodeId = NodeId("root")
  val head: NodeId = NodeId("head")

  private val blocks =
    (if paragraphs.isEmpty then Vector("") else paragraphs.toVector).zipWithIndex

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
          }) ++ (DefaultTemplate.headOf(head) +: DefaultTemplate.nodes),
        Some(head)
      ),
      resolved,
      resolved.sessionConfig()
    ) match
      case Right(value) => value
      case Left(errors) => throw new IllegalStateException(errors.map(_.render).mkString("; "))

  def document: Document = session.document

  def numbering: NumberingValue = session.state.fields(NumberingIndex)

  /** The labels of the body's blocks in document order, by the text of each block. */
  def labels: Vector[(String, String)] =
    document.inDocumentOrder
      .filter(TextBlocks.isTextBlock)
      .flatMap(block => numbering.labelOf(block.id).map(label => textOf(block.id) -> label.text))
      .toVector

  def textOf(id: NodeId): String = document.node(id) match
    case Some(run: TextNode)        => run.text
    case Some(element: ElementNode) => element.children.map(textOf).mkString
    case _                          => ""

  /** The text block whose text this is. */
  def blockWith(text: String): NodeId =
    document.inDocumentOrder
      .find(node => TextBlocks.isTextBlock(node) && textOf(node.id) == text)
      .map(_.id)
      .getOrElse(throw new AssertionError(s"no block reads `$text`"))

  def edit(body: Transaction => Unit): Commit =
    session.update(body) match
      case Right(commit) => commit
      case Left(error)   => throw new AssertionError(s"refused: ${error.render}")

  def caretIn(text: String, offset: Int = 0): Unit =
    val block = blockWith(text)
    val run   = Flow.runs(document, block).nextOption().getOrElse(block)
    edit(_.select(RangeSelection.caret(Point.textBefore(run, offset))): Unit): Unit

  /** Selects from the start of one block to the end of another. */
  def selectBlocks(from: String, to: String): Unit =
    val first = Flow.runs(document, blockWith(from)).toVector.head
    val last  = Flow.runs(document, blockWith(to)).toVector.last
    val end   = textOf(last).length
    edit(
      _.select(RangeSelection(Point.textBefore(first, 0), Point.textBefore(last, end))): Unit
    ): Unit

  def dispatch[A](command: EditorCommand[A], payload: A): DispatchOutcome =
    session.dispatch(command, payload) match
      case Right(outcome) => outcome
      case Left(error)    => throw new AssertionError(s"refused: ${error.render}")

  def dispatch(command: EditorCommand[Unit]): DispatchOutcome = dispatch(command, ())
