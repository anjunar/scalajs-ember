package ember.editor.table

import ember.editor.core.*
import ember.editor.richtext.*

/** One row. Structure and, since 3.0, its own block formatting (docs/WORD-LEVEL-PLAN.md, C-WL7). */
final case class TableRowNode(
    id: NodeId,
    children: Vector[NodeId],
    format: FormatSet = FormatSet.empty
) extends ElementNode
    with StructuralElementNode
    with FormattedNode:

  def withFormat(format: FormatSet): TableRowNode = copy(format = format)

/** The descriptor of a row. */
object TableRowNode extends ElementNodeType[TableRowNode]:

  val typeId: NodeTypeId = NodeTypeId("ember.table.row/1")

  def project(node: EditorNode): Option[TableRowNode] = node match
    case value: TableRowNode => Some(value)
    case _                   => None

  def rekey(node: TableRowNode, id: NodeId): TableRowNode = node.copy(id = id)

  def withChildren(node: TableRowNode, children: Vector[NodeId]): TableRowNode =
    node.copy(children = children)
