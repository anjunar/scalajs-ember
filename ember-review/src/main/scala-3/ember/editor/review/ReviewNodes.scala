package ember.editor.review

import ember.editor.core.*
import ember.editor.richtext.StoryNode

/** That changes are tracked in this document (docs/WORD-LEVEL-PLAN.md, 5.9; D-WL192): a part of the
  * head, there exactly while tracking is on, so that it is saved with the document as Word's
  * `w:trackRevisions` is, and undone with the edit that switched it.
  */
final case class TrackChangesNode(id: NodeId) extends AtomNode with HeadPartNode

object TrackChangesNode extends NodeType[TrackChangesNode]:

  val typeId: NodeTypeId = NodeTypeId("ember.review.track-changes/1")

  /** The node id of the one tracking switch of a document. */
  val fixedId: NodeId = NodeId("ember.review.track-changes")

  def project(node: EditorNode): Option[TrackChangesNode] = node match
    case value: TrackChangesNode => Some(value)
    case _                       => None

  def rekey(node: TrackChangesNode, id: NodeId): TrackChangesNode = node.copy(id = id)

  override def validate(node: TrackChangesNode, document: DocumentRead): Vector[Violation] =
    if node.id == fixedId then Vector.empty
    else
      Vector(Violation.reject(node, s"The tracking switch's id is `${fixedId.value}`.", document))

  /** Whether changes are tracked in `document`. */
  def isOn(document: DocumentRead): Boolean =
    document.node(fixedId).exists(_.isInstanceOf[TrackChangesNode])

/** The comment threads of a document, in the head (5.9): one part, with the threads as its children
  * in the order they were made.
  */
final case class CommentsNode(id: NodeId, children: Vector[NodeId] = Vector.empty)
    extends ElementNode
    with HeadPartNode

object CommentsNode extends ElementNodeType[CommentsNode]:

  val typeId: NodeTypeId = NodeTypeId("ember.review.comments/1")

  /** The node id of a document's comments. */
  val fixedId: NodeId = NodeId("ember.review.comments")

  def project(node: EditorNode): Option[CommentsNode] = node match
    case value: CommentsNode => Some(value)
    case _                   => None

  def rekey(node: CommentsNode, id: NodeId): CommentsNode = node.copy(id = id)

  def withChildren(node: CommentsNode, children: Vector[NodeId]): CommentsNode =
    node.copy(children = children)

  override def validate(node: CommentsNode, document: DocumentRead): Vector[Violation] =
    val fixed =
      if node.id == fixedId then Vector.empty
      else Vector(Violation.reject(node, s"The comments' id is `${fixedId.value}`.", document))
    val threads = node.children.flatMap(document.node).collect {
      case child if !child.isInstanceOf[CommentThreadNode] =>
        Violation.NodeRejected(node.id, "The comments hold threads.", document.pathTo(child.id))
    }
    fixed ++ threads

  /** The threads of `document`, in the order they were made. */
  def threads(document: DocumentRead): Vector[CommentThreadNode] =
    document
      .childrenOf(fixedId)
      .flatMap(document.node)
      .collect { case thread: CommentThreadNode => thread }

/** A comment thread: the first comment and its replies, and whether the discussion is resolved. Its
  * range is the text that carries its id in a [[CommentRefs]] mark.
  */
final case class CommentThreadNode(
    id: NodeId,
    children: Vector[NodeId] = Vector.empty,
    resolved: Boolean = false
) extends ElementNode

object CommentThreadNode extends ElementNodeType[CommentThreadNode]:

  val typeId: NodeTypeId = NodeTypeId("ember.review.comment-thread/1")

  def project(node: EditorNode): Option[CommentThreadNode] = node match
    case value: CommentThreadNode => Some(value)
    case _                        => None

  def rekey(node: CommentThreadNode, id: NodeId): CommentThreadNode = node.copy(id = id)

  def withChildren(node: CommentThreadNode, children: Vector[NodeId]): CommentThreadNode =
    node.copy(children = children)

  override def validate(node: CommentThreadNode, document: DocumentRead): Vector[Violation] =
    val placed = document.parentOf(node.id).flatMap(document.node) match
      case Some(_: CommentsNode) => Vector.empty
      case _ => Vector(Violation.reject(node, "A thread stands among the comments.", document))
    val comments = node.children.flatMap(document.node).collect {
      case child if !child.isInstanceOf[CommentNode] =>
        Violation.NodeRejected(node.id, "A thread holds comments.", document.pathTo(child.id))
    }
    placed ++ comments

/** One comment: who wrote it and when, and its text as a story of its own. */
final case class CommentNode(
    id: NodeId,
    author: Author,
    at: Option[Timestamp] = None,
    children: Vector[NodeId] = Vector.empty
) extends ElementNode
    with StoryNode

object CommentNode extends ElementNodeType[CommentNode]:

  val typeId: NodeTypeId = NodeTypeId("ember.review.comment/1")

  def project(node: EditorNode): Option[CommentNode] = node match
    case value: CommentNode => Some(value)
    case _                  => None

  def rekey(node: CommentNode, id: NodeId): CommentNode = node.copy(id = id)

  def withChildren(node: CommentNode, children: Vector[NodeId]): CommentNode =
    node.copy(children = children)

  override def validate(node: CommentNode, document: DocumentRead): Vector[Violation] =
    document.parentOf(node.id).flatMap(document.node) match
      case Some(_: CommentThreadNode) => Vector.empty
      case _ => Vector(Violation.reject(node, "A comment stands in a thread.", document))
