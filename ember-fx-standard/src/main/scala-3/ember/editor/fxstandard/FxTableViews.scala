package ember.editor.fxstandard

import ember.editor.core.*
import ember.editor.fx.*
import ember.editor.table.*
import javafx.geometry.{Insets, Orientation}
import javafx.scene.Node
import javafx.scene.layout.*

import scala.jdk.CollectionConverters.*

/** A table's rows, one under the other, with columns of equal width: the width a word processor
  * gives a new table. A row is as tall as its tallest cell at that width.
  *
  * Rows and cells are views of their own ([[FxTableView]], [[FxTableRowView]],
  * [[FxTableCellView]]), so a cell's blocks are projected like any others; this pane and
  * [[FxTableRowPane]] only lay them out. Both have a horizontal content bias, as a `TextFlow` has:
  * their height depends on their width.
  */
final class FxTableGrid extends Pane:

  /** The number of columns: the most cells any row has. */
  def columns: Int =
    math.max(1, rows.map(_.getChildrenUnmodifiable.size).maxOption.getOrElse(1))

  private def rows: Vector[Region] =
    getChildren.asScala.toVector.collect { case row: Region => row }

  override def getContentBias: Orientation = Orientation.HORIZONTAL

  override protected def computePrefHeight(width: Double): Double =
    val insets = getInsets
    val w      = (if width >= 0 then width else getWidth) - insets.getLeft - insets.getRight
    insets.getTop + insets.getBottom + rows.map(_.prefHeight(math.max(0, w))).sum

  override protected def computePrefWidth(height: Double): Double =
    val insets = getInsets
    insets.getLeft + insets.getRight + columns * 120.0

  override protected def layoutChildren(): Unit =
    val insets = getInsets
    val width  = math.max(0, getWidth - insets.getLeft - insets.getRight)
    var y      = insets.getTop
    rows.foreach { row =>
      val height = row.prefHeight(width)
      row.resizeRelocate(insets.getLeft, y, width, height)
      y += height
    }

/** One table row: its cells side by side, each one column wide (see [[FxTableGrid]]). */
final class FxTableRowPane extends Pane:

  private def columns: Int = getParent match
    case grid: FxTableGrid => grid.columns
    case _                 => math.max(1, getChildren.size)

  private def cells: Vector[Region] =
    getChildren.asScala.toVector.collect { case cell: Region => cell }

  override def getContentBias: Orientation = Orientation.HORIZONTAL

  override protected def computePrefHeight(width: Double): Double =
    val w = if width >= 0 then width else getWidth
    cells.map(_.prefHeight(math.max(0, w / columns))).maxOption.getOrElse(0.0)

  override protected def computePrefWidth(height: Double): Double = columns * 120.0

  override protected def layoutChildren(): Unit =
    val column = getWidth / columns
    cells.zipWithIndex.foreach { (cell, index) =>
      cell.resizeRelocate(index * column, 0, column, getHeight)
    }

/** A table: the grid of its rows. */
final class FxTableView(nodeId: NodeId, val grid: FxTableGrid) extends FxPaneView(nodeId, grid):

  override def childrenPlaced(views: Vector[FxView]): Unit = grid.requestLayout()

object FxTableView extends FxNodeView[TableNode]:

  val nodeType: NodeType[TableNode] = TableNode

  def create(node: TableNode, context: FxViewContext): FxView =
    val grid = new FxTableGrid()
    grid.setBorder(FxTableViews.lines(context, top = 1, left = 1))
    new FxTableView(node.id, grid)

  def accepts(view: FxView, node: TableNode): Boolean = view.isInstanceOf[FxTableView]

  def update(view: FxView, node: TableNode, context: FxViewContext): Unit = ()

/** A table row. */
final class FxTableRowView(nodeId: NodeId, val row: FxTableRowPane) extends FxPaneView(nodeId, row):

  override def childrenPlaced(views: Vector[FxView]): Unit =
    // A new cell may make this row the widest: every row's columns change.
    Option(row.getParent).foreach(_.requestLayout())
    row.requestLayout()

object FxTableRowView extends FxNodeView[TableRowNode]:

  val nodeType: NodeType[TableRowNode] = TableRowNode

  def create(node: TableRowNode, context: FxViewContext): FxView =
    new FxTableRowView(node.id, new FxTableRowPane())

  def accepts(view: FxView, node: TableRowNode): Boolean = view.isInstanceOf[FxTableRowView]

  def update(view: FxView, node: TableRowNode, context: FxViewContext): Unit = ()

/** A table cell: its blocks, framed; a header cell on the theme's code background. */
final class FxTableCellView(nodeId: NodeId, context: FxViewContext, private var header: Boolean)
    extends FxBlocks(nodeId, context.theme.blockSpacing):

  show(header)

  /** Draws the cell as a header cell or not. */
  def show(isHeader: Boolean): Unit =
    header = isHeader
    frame(
      Option.when(isHeader)(context.theme.codeBackground),
      Some(FxTableViews.lines(context, right = 1, bottom = 1)),
      new Insets(4, 6, 4, 6)
    )

  def isHeader: Boolean = header

object FxTableCellView extends FxNodeView[TableCellNode]:

  val nodeType: NodeType[TableCellNode] = TableCellNode

  def create(node: TableCellNode, context: FxViewContext): FxView =
    new FxTableCellView(node.id, context, node.header)

  def accepts(view: FxView, node: TableCellNode): Boolean = view.isInstanceOf[FxTableCellView]

  def update(view: FxView, node: TableCellNode, context: FxViewContext): Unit = view match
    case cell: FxTableCellView => if cell.isHeader != node.header then cell.show(node.header)
    case _                     => ()

/** A cell selection covers its rectangle of cells: the view highlights them. */
object FxTableSelectionView extends FxSelectionView:

  def covered(selection: Selection, document: DocumentRead): Option[Set[NodeId]] =
    selection match
      case cells: TableSelection => Some(cells.cells(document).toSet)
      case _                     => None

private[fxstandard] object FxTableViews:

  def lines(
      context: FxViewContext,
      top: Double = 0,
      right: Double = 0,
      bottom: Double = 0,
      left: Double = 0
  ): Border =
    new Border(
      new BorderStroke(
        context.theme.ruleColor,
        BorderStrokeStyle.SOLID,
        CornerRadii.EMPTY,
        new BorderWidths(top, right, bottom, left)
      )
    )
