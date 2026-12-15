package ember.editor.standard.stories

import ember.editor.core.*
import ember.editor.richtext.*

// The node types the tests exercise the head and the stories with. They stand in for what the
// Word-level plan calls StyleSheetNode, StyleNode, NoteNode and HeaderFooterNode, and exist only
// here.

/** A head part with children: think of a style sheet with its styles. */
final case class SheetNode(id: NodeId, children: Vector[NodeId])
    extends ElementNode
    with HeadPartNode

object SheetNode extends ElementNodeType[SheetNode]:

  val typeId: NodeTypeId = NodeTypeId("ember.test.sheet/1")

  def project(node: EditorNode): Option[SheetNode] = node match
    case sheet: SheetNode => Some(sheet)
    case _                => None

  def rekey(node: SheetNode, id: NodeId): SheetNode = node.copy(id = id)

  def withChildren(node: SheetNode, children: Vector[NodeId]): SheetNode =
    node.copy(children = children)

  override def validate(node: SheetNode, document: DocumentRead): Vector[Violation] =
    node.children.flatMap(document.node).collect {
      case child if !child.isInstanceOf[EntryNode] =>
        Violation.NodeRejected(node.id, "A sheet holds entries", document.pathTo(child.id))
    }

/** One entry of a sheet: a named value, as a style is. A leaf, and not a head part: it stands under
  * one.
  */
final case class EntryNode(id: NodeId, name: String, value: String) extends EditorNode

object EntryNode extends NodeType[EntryNode]:

  val typeId: NodeTypeId = NodeTypeId("ember.test.entry/1")

  def project(node: EditorNode): Option[EntryNode] = node match
    case entry: EntryNode => Some(entry)
    case _                => None

  def rekey(node: EntryNode, id: NodeId): EntryNode = node.copy(id = id)

  override def validate(node: EntryNode, document: DocumentRead): Vector[Violation] =
    document.parentOf(node.id).flatMap(document.node) match
      case Some(_: SheetNode) => Vector.empty
      case _ => Vector(Violation.reject(node, "An entry stands in a sheet", document))

/** A note: an opaque inline element whose children are blocks, which makes it a story.
  *
  * To the paragraph that holds it, it is one unit, like a picture. Its own text is edited on its
  * own. The reference mark a reader sees would be the node itself; its number would be derived.
  */
final case class NoteNode(id: NodeId, children: Vector[NodeId])
    extends OpaqueElementNode
    with StoryNode

object NoteNode extends ElementNodeType[NoteNode]:

  val typeId: NodeTypeId = NodeTypeId("ember.test.note/1")

  def project(node: EditorNode): Option[NoteNode] = node match
    case note: NoteNode => Some(note)
    case _              => None

  def rekey(node: NoteNode, id: NodeId): NoteNode = node.copy(id = id)

  def withChildren(node: NoteNode, children: Vector[NodeId]): NoteNode =
    node.copy(children = children)

  /** What a story may hold and where a note may stand (plan 5.2.1): blocks, no note inside a note
    * or any other story but the body, and the note itself among the inline content of a block.
    */
  override def validate(node: NoteNode, document: DocumentRead): Vector[Violation] =
    val content = StoryContent.validate(node, document)
    val nested  =
      if document
          .ancestorsOf(node.id)
          .exists(id => document.node(id).exists(_.isInstanceOf[StoryNode]))
      then Vector(Violation.reject(node, "A note cannot stand inside another story", document))
      else Vector.empty
    val anchored = document.parentOf(node.id).flatMap(document.node) match
      case Some(_: ParagraphNode | _: HeadingNode | _: InlineElementNode) => Vector.empty
      case _ => Vector(Violation.reject(node, "A note is anchored in a block's text", document))
    content ++ nested ++ anchored

/** A header: a head part whose children are blocks. A story under the head. */
final case class HeaderNode(id: NodeId, children: Vector[NodeId])
    extends ElementNode
    with HeadPartNode
    with StoryNode

object HeaderNode extends ElementNodeType[HeaderNode]:

  val typeId: NodeTypeId = NodeTypeId("ember.test.header/1")

  def project(node: EditorNode): Option[HeaderNode] = node match
    case header: HeaderNode => Some(header)
    case _                  => None

  def rekey(node: HeaderNode, id: NodeId): HeaderNode = node.copy(id = id)

  def withChildren(node: HeaderNode, children: Vector[NodeId]): HeaderNode =
    node.copy(children = children)

  override def validate(node: HeaderNode, document: DocumentRead): Vector[Violation] =
    StoryContent.validate(node, document)

/** The children of a story are blocks: no run, no inline element, no note, no line break. */
object StoryContent:

  def validate(node: ElementNode, document: DocumentRead): Vector[Violation] =
    node.children.flatMap(document.node).collect {
      case child @ (_: TextNode | _: InlineElementNode | _: OpaqueElementNode | _: BreakNode) =>
        Violation.NodeRejected(node.id, "A story holds blocks", document.pathTo(child.id))
    }
