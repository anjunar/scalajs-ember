package ember.editor.section

import ember.editor.core.*
import ember.editor.richtext.{BreakNode, Flow, HeadingNode, ParagraphNode, StoryNode}

/** A text box (docs/WORD-LEVEL-PLAN.md, 5.7.10; WL9; D-WL226): a box of a fixed size on the page
  * that holds blocks of its own, as Word's text box (`wps:txbx`) does. Like a floating picture, it
  * is a unit of the paragraph that anchors it, and its [[Floating]] in its format says where it
  * stands and how the text goes around it; without one it stands in its line. Its blocks are a
  * story of their own, as a note's are: the text around it is one story, the text in it another,
  * and a selection stays in one of them.
  *
  * What does not fit the box is not shown, as in Word for a box that does not grow with its text.
  * It stands in the body or in a header or footer, and holds neither a note nor another text box.
  *
  * @param width
  *   the box's width, its frame included
  * @param height
  *   the box's height, its frame included
  */
final case class TextBoxNode(
    id: NodeId,
    width: Length,
    height: Length,
    children: Vector[NodeId] = Vector.empty,
    format: FormatSet = FormatSet.empty
) extends OpaqueElementNode
    with StoryNode
    with FormattedNode:
  if width.toEmu <= 0 || height.toEmu <= 0 then
    throw EditorContractViolation(s"A text box has a size: ${width.toEmu} by ${height.toEmu} EMU.")

  def withFormat(format: FormatSet): TextBoxNode = copy(format = format)

  /** Where it floats, if it does. */
  def floating: Option[Floating] = format.get(Floating)

object TextBoxNode extends ElementNodeType[TextBoxNode]:

  val typeId: NodeTypeId = NodeTypeId("ember.section.text-box/1")

  def project(node: EditorNode): Option[TextBoxNode] = node match
    case box: TextBoxNode => Some(box)
    case _                => None

  def rekey(node: TextBoxNode, id: NodeId): TextBoxNode = node.copy(id = id)

  def withChildren(node: TextBoxNode, children: Vector[NodeId]): TextBoxNode =
    node.copy(children = children)

  /** Whether a story may hold a text box: the body, a header or a footer. */
  def allowedIn(document: DocumentRead, story: NodeId): Boolean =
    story == document.rootId || document.node(story).exists(_.isInstanceOf[HeaderFooterNode])

  /** It stands among the inline content of a text block of the body, a header or a footer, and
    * holds blocks.
    */
  override def validate(node: TextBoxNode, document: DocumentRead): Vector[Violation] =
    val blocks = node.children.flatMap(document.node).collect {
      case child @ (_: TextNode | _: InlineElementNode | _: OpaqueElementNode | _: BreakNode) =>
        Violation.NodeRejected(node.id, "A text box holds blocks.", document.pathTo(child.id))
    }
    val anchored = document.parentOf(node.id).flatMap(document.node) match
      case Some(_: ParagraphNode | _: HeadingNode | _: InlineElementNode) => Vector.empty
      case _                                                              =>
        Vector(Violation.reject(node, "A text box is anchored in a block's text.", document))
    val story = document.parentOf(node.id) match
      case Some(parent) if allowedIn(document, Flow.storyOf(document, parent)) => Vector.empty
      case _                                                                   =>
        Vector(
          Violation.reject(node, "A text box stands in the body, a header or a footer.", document)
        )
    blocks ++ anchored ++ story

/** A new text box: its size and where it floats. Word's Draw Text Box makes one of two inches by
  * one, square to the text, at its anchor's paragraph.
  */
final case class TextBoxInsert(
    width: Length = Length.pixels(192),
    height: Length = Length.pixels(96),
    floating: Option[Floating] = Some(Floating(wrap = FloatWrap.Square))
)

private[section] object TextBoxEditing:

  /** Puts a text box at the caret, holding an empty paragraph, and the caret into it. Only in a
    * text block of the body, a header or a footer; elsewhere the command passes.
    */
  def insert(
      scope: TransformScope,
      generator: NodeIdGenerator,
      spec: TextBoxInsert
  ): CommandResult =
    val document                       = scope.document
    def holds(parent: NodeId): Boolean =
      document.node(parent).exists {
        case _: ParagraphNode | _: HeadingNode | _: InlineElementNode => true
        case _                                                        => false
      } && TextBoxNode.allowedIn(document, Flow.storyOf(document, parent))
    val caret = scope.selection.collect { case range: RangeSelection if range.isCollapsed => range }
    def box(parent: NodeId, index: Int): Either[UpdateError, Unit] =
      val ids    = generator.nextBatch(3, scope.document.contains)
      val format = spec.floating.fold(FormatSet.empty)(FormatSet.of(_))
      scope
        .insert(
          parent,
          index,
          TextBoxNode(ids(0), spec.width, spec.height, Vector(ids(1)), format),
          Vector(ParagraphNode(ids(1), Vector(ids(2))), TextNode(ids(2), ""))
        )
        .flatMap(_ => scope.select(RangeSelection.caret(Point.textBefore(ids(2), 0))))
    def handled(result: Either[UpdateError, Unit]): CommandResult =
      result: Unit
      CommandResult.Handled
    caret.map(_.focus) match
      case Some(Point.Text(run, offset, _)) =>
        (for
          parent <- document.parentOf(run)
          if holds(parent)
          index <- document.indexOfChild(run)
          text  <- document.node(run).collect { case text: TextNode => text }
        yield (text, math.min(offset, text.text.length), parent, index)) match
          case None                                => CommandResult.Pass
          case Some((text, offset, parent, index)) =>
            val split =
              if offset > 0 && offset < text.text.length then
                scope.splitText(text.id, offset, generator.nextFor(scope.document))
              else Right(())
            handled(
              split.flatMap(_ =>
                box(parent, if offset == 0 && text.text.nonEmpty then index else index + 1)
              )
            )
      case Some(Point.Children(parent, index, _)) if holds(parent) =>
        handled(box(parent, math.min(math.max(index, 0), document.childrenOf(parent).length)))
      case _ => CommandResult.Pass
