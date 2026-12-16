package ember.editor.table

import ember.editor.core.*
import ember.editor.richtext.*

/** Reading and building tables. */
object Tables:

  /** The grid of a table. The grids of the last document a thread asked about are kept, by table:
    * the resolution of a document asks for the place of every block in a table, and building the
    * grid each time made drawing a table again cost the square of its cells (F-WL3-15). A document
    * is a value, so the same document has the same grids; the next document replaces them.
    */
  def grid(document: DocumentRead, table: NodeId): Option[TableGrid] =
    val kept = memo.get()
    if kept.document eq document then
      kept.grids.get(table) match
        case Some(found) => found
        case None        =>
          val built = build(document, table)
          memo.set(GridMemo(document, kept.grids.updated(table, built)))
          built
    else
      val built = build(document, table)
      memo.set(GridMemo(document, Map(table -> built)))
      built

  private final case class GridMemo(
      document: DocumentRead | Null,
      grids: Map[NodeId, Option[TableGrid]]
  )

  // One per thread: a thread's memo is its own, so that two threads drawing two documents do not
  // throw each other's grids away.
  private val memo: ThreadLocal[GridMemo] = new ThreadLocal[GridMemo]:
    override def initialValue(): GridMemo = GridMemo(null, Map.empty)

  private def build(document: DocumentRead, table: NodeId): Option[TableGrid] =
    document.node(table).collect { case value: TableNode => value }.map { node =>
      val rows  = node.children.flatMap(document.node).collect { case row: TableRowNode => row }
      val cells = rows.map(row =>
        row.children.flatMap(document.node).collect { case cell: TableCellNode => cell }
      )
      TableGrid(node, rows, cells)
    }

  /** The nearest cell containing a node, the node itself included. */
  def cellOf(document: DocumentRead, node: NodeId): Option[NodeId] =
    (node +: document.ancestorsOf(node)).find(id =>
      document.node(id).exists(_.isInstanceOf[TableCellNode])
    )

  /** The table a cell belongs to. */
  def tableOfCell(document: DocumentRead, cell: NodeId): Option[NodeId] =
    document
      .parentOf(cell)
      .flatMap(document.parentOf)
      .filter(id => document.node(id).exists(_.isInstanceOf[TableNode]))

  def contextOfCell(document: DocumentRead, cell: NodeId): Option[CellContext] =
    for
      table         <- tableOfCell(document, cell)
      grid          <- grid(document, table)
      (row, column) <- grid.positionOf(cell)
    yield CellContext(grid, cell, row, column)

  /** The cell context of a selection: the focus of a range, or the focus cell of a cell selection.
    */
  def contextAt(document: DocumentRead, selection: Option[Selection]): Option[CellContext] =
    selection match
      case Some(cells: TableSelection) => contextOfCell(document, cells.focus)
      case Some(range: RangeSelection) =>
        cellOf(document, range.focus.owner).flatMap(contextOfCell(document, _))
      case _ => None

  /** The rows and columns a selection covers: a cell selection's rectangle, or the caret's cell;
    * each grown to whole merged areas, so that a command never cuts one in two.
    */
  def coveredAt(
      document: DocumentRead,
      selection: Option[Selection]
  ): Option[(CellContext, Range, Range)] =
    contextAt(document, selection).map { context =>
      selection match
        case Some(cells: TableSelection) =>
          context.grid.span(cells.anchor, cells.focus) match
            case Some((rows, columns)) => (context, rows, columns)
            case None                  => whole(context)
        case _ => whole(context)
    }

  private def whole(context: CellContext): (CellContext, Range, Range) =
    val (rows, columns) = context.grid.extentOf(context.row, context.column)
    (context, rows.start to rows.last, columns.start to columns.last)

  // -----------------------------------------------------------------------------------------
  // Carets
  // -----------------------------------------------------------------------------------------

  /** The first run in a cell, row or table, in the flow of its story: a note in a cell is one unit
    * there, and its text is not where the caret goes (C-WL16, F-WL1-13).
    */
  def firstRun(document: DocumentRead, node: NodeId): Option[NodeId] =
    Flow.firstRunIn(document, node)

  /** The last run in a cell, row or table, in the flow of its story; see [[firstRun]]. */
  def lastRun(document: DocumentRead, node: NodeId): Option[NodeId] =
    Flow.lastRunIn(document, node)

  def startOf(document: DocumentRead, node: NodeId): Point =
    firstRun(document, node)
      .map(Point.textBefore(_, 0))
      .getOrElse(Point.childrenBefore(node, 0))

  def endOf(document: DocumentRead, node: NodeId): Point =
    lastRun(document, node) match
      case Some(run) =>
        val length =
          document.node(run).collect { case text: TextNode => text.text.length }.getOrElse(0)
        Point.textBefore(run, length)
      case None => Point.childrenBefore(node, document.childrenOf(node).length)

  // -----------------------------------------------------------------------------------------
  // Building
  // -----------------------------------------------------------------------------------------

  /** How many ids an empty cell needs: the cell, its paragraph and the paragraph's run. */
  val idsPerCell: Int = 3

  /** An empty cell with a paragraph and an empty run, from three fresh ids. */
  def emptyCell(
      ids: Vector[NodeId],
      header: Boolean = false,
      alignment: ColumnAlignment = ColumnAlignment.Default
  ): (TableCellNode, Vector[EditorNode]) =
    val Vector(cell, paragraph, text) = ids.take(idsPerCell): @unchecked
    (
      TableCellNode(cell, Vector(paragraph), header, alignment),
      Vector(ParagraphNode(paragraph, Vector(text)), TextNode(text, ""))
    )

  /** An empty row of `columns` cells, from `1 + columns * 3` fresh ids. */
  def emptyRow(
      ids: Vector[NodeId],
      table: TableNode,
      columns: Int,
      header: Boolean
  ): (TableRowNode, Vector[EditorNode]) =
    val cells = (0 until columns).map { column =>
      val from = 1 + column * idsPerCell
      emptyCell(ids.slice(from, from + idsPerCell), header, table.alignmentOf(column))
    }
    (
      TableRowNode(ids.head, cells.map(_._1.id).toVector),
      cells.toVector.flatMap((cell, below) => cell +: below)
    )
