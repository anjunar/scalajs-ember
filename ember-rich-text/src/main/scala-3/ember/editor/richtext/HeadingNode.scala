package ember.editor.richtext

import ember.editor.core.*

/** A heading. A block containing inline content, like a paragraph, plus a level.
  *
  * ==Why a level and not six node types==
  *
  * `H1` through `H6` differ in exactly one number and in nothing else -- same children, same
  * editing behaviour, same normalisation. Six descriptors would mean six of everything, and
  * `SetHeading` would become a replacement of one type by another rather than a change of one
  * field. §8.3 reserves node type replacement for something else entirely.
  *
  * `format` holds the heading's own block formatting (docs/WORD-LEVEL-PLAN.md, 5.3.2). The level
  * stays the semantic heading Markdown and HTML need, and implies the style `Heading n` (D-WL8).
  */
final case class HeadingNode(
    id: NodeId,
    children: Vector[NodeId],
    level: HeadingLevel,
    format: FormatSet = FormatSet.empty
) extends ElementNode
    with FormattedNode:

  def withFormat(format: FormatSet): HeadingNode = copy(format = format)

/** The descriptor of a heading. */
object HeadingNode extends ElementNodeType[HeadingNode]:

  val typeId: NodeTypeId = NodeTypeId("ember.rich-text.heading/1")

  def project(node: EditorNode): Option[HeadingNode] = node match
    case heading: HeadingNode => Some(heading)
    case _                    => None

  def rekey(node: HeadingNode, id: NodeId): HeadingNode = node.copy(id = id)

  def withChildren(node: HeadingNode, children: Vector[NodeId]): HeadingNode =
    node.copy(children = children)

  /** A heading of this level without children and without formatting. */
  def empty(id: NodeId, level: HeadingLevel): HeadingNode = HeadingNode(id, Vector.empty, level)

  override def validate(node: HeadingNode, document: DocumentRead): Vector[Violation] =
    InlineContent.validate(node, document)
