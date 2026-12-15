package ember.editor.json

import ember.editor.core.*

/** A node directly under the head whose kind the schema does not know, kept under
  * [[UnknownNodePolicy.Preserve]] (docs/WORD-LEVEL-PLAN.md, 6.2 and F-WL1-9).
  *
  * The head-part form of [[UnsupportedNode]], with the same fields and the same promise: the
  * payload is not interpreted and is written back unchanged, under its original wire name. It is a
  * form of its own because the core lets only a [[HeadPartNode]] stand under the head, and an
  * [[UnsupportedNode]] is none: a head part of a later 3.x -- the comments, the numbering, a
  * settings part -- would otherwise make a 3.0 reader refuse the whole document.
  *
  * @param typeId
  *   the '''original''' wire name, written again when the document is encoded
  */
final case class UnsupportedHeadPart(
    id: NodeId,
    typeId: NodeTypeId,
    codecVersion: Int,
    payload: JsonValue.Obj,
    children: Vector[NodeId],
    fallbackText: String
) extends ElementNode
    with HeadPartNode

/** The descriptor of a kept head part. Its own wire name never stands in a document. */
object UnsupportedHeadPart extends ElementNodeType[UnsupportedHeadPart]:

  val typeId: NodeTypeId = NodeTypeId("ember.json.unsupported-head-part/1")

  def project(node: EditorNode): Option[UnsupportedHeadPart] = node match
    case unsupported: UnsupportedHeadPart => Some(unsupported)
    case _                                => None

  def rekey(node: UnsupportedHeadPart, id: NodeId): UnsupportedHeadPart = node.copy(id = id)

  def withChildren(node: UnsupportedHeadPart, children: Vector[NodeId]): UnsupportedHeadPart =
    node.copy(children = children)
