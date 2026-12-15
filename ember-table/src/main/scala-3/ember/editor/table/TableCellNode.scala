package ember.editor.table

import ember.editor.core.*
import ember.editor.richtext.*

/** One cell: an isolated region of blocks.
  *
  * [[IsolatingElementNode]] is what keeps Backspace at its start from pulling the text into the
  * cell before it, and a range from one cell into another from joining them.
  *
  * `format` holds the cell's own block formatting (docs/WORD-LEVEL-PLAN.md, C-WL7), among it the
  * spans of a merged area: [[ColumnSpan]], [[RowSpan]] and [[Covered]].
  */
final case class TableCellNode(
    id: NodeId,
    children: Vector[NodeId],
    header: Boolean = false,
    alignment: ColumnAlignment = ColumnAlignment.Default,
    format: FormatSet = FormatSet.empty
) extends ElementNode
    with IsolatingElementNode
    with FormattedNode:

  def withFormat(format: FormatSet): TableCellNode = copy(format = format)

  /** How many columns the cell spans: one without a [[ColumnSpan]]. */
  def columnSpan: Int = format.get(ColumnSpan).fold(1)(_.columns)

  /** How many rows the cell spans: one without a [[RowSpan]]. */
  def rowSpan: Int = format.get(RowSpan).fold(1)(_.rows)

  /** Whether a span of an earlier cell covers this one. */
  def covered: Boolean = format.get(CoveredType).isDefined

/** The descriptor of a cell. */
object TableCellNode extends ElementNodeType[TableCellNode]:

  val typeId: NodeTypeId = NodeTypeId("ember.table.cell/1")

  def project(node: EditorNode): Option[TableCellNode] = node match
    case value: TableCellNode => Some(value)
    case _                    => None

  def rekey(node: TableCellNode, id: NodeId): TableCellNode = node.copy(id = id)

  def withChildren(node: TableCellNode, children: Vector[NodeId]): TableCellNode =
    node.copy(children = children)
