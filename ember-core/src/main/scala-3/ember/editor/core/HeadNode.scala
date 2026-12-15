package ember.editor.core

/** The head: a second root beside the body, for what belongs to a document without being part of
  * its text (docs/WORD-LEVEL-PLAN.md, section 5.2.2 and D-WL4).
  *
  * A document has at most one, named by [[Document.headId]]. Like the root it is nobody's child and
  * no operation moves, removes or creates it. Its children are [[HeadPartNode]]s and nothing else;
  * what a head part holds is that part's own business.
  *
  * Nothing under the head is reachable from the root. Code that walks from `rootId` therefore sees
  * exactly what it saw before there was a head.
  *
  * The descriptor is not part of [[Schema.core]]: a profile that wants a head contributes it, the
  * way the rich-text profile contributes the root. Its wire name is `ember.core.head/1`, and its
  * JSON codec is `CoreJsonSupport.head` in ember-json.
  */
final case class HeadNode(id: NodeId, children: Vector[NodeId]) extends ElementNode

/** The descriptor of the head. */
object HeadNode extends ElementNodeType[HeadNode]:

  val typeId: NodeTypeId = NodeTypeId("ember.core.head/1")

  def project(node: EditorNode): Option[HeadNode] = node match
    case head: HeadNode => Some(head)
    case _              => None

  def rekey(node: HeadNode, id: NodeId): HeadNode = node.copy(id = id)

  def withChildren(node: HeadNode, children: Vector[NodeId]): HeadNode =
    node.copy(children = children)

  /** A head without parts. */
  def empty(id: NodeId): HeadNode = HeadNode(id, Vector.empty)
