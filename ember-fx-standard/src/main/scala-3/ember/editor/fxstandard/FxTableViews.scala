package ember.editor.fxstandard

import ember.editor.core.*
import ember.editor.fx.*
import ember.editor.table.*
import javafx.geometry.{Insets, Orientation}
import javafx.scene.Node
import javafx.scene.layout.*

import scala.jdk.CollectionConverters.*

/** Where a cell stands in its table's grid, as its view states it on its node (D-WL10): how many
  * rows and columns its area spans, or that it is covered by another cell's area.
  */
final case class FxCellSpan(rows: Int = 1, columns: Int = 1, covered: Boolean = false)

object FxCellSpan:

  private val Key = "ember.fx.table.span"

  /** States where a cell's node stands. */
  def set(node: Node, span: FxCellSpan): Unit =
    if of(node) != span then node.getProperties.put(Key, span)

  /** Where a cell's node stands: one row and one column unless stated. */
  def of(node: Node): FxCellSpan = node.getProperties.get(Key) match
    case span: FxCellSpan => span
    case _                => FxCellSpan()

/** A table's rows, one under the other. Its columns are as wide as the table states them
  * ([[setColumnWidths]]), or of equal width in the width it is given: the width a word processor
  * gives a new table. A row is as tall as its tallest cell at its width; a cell merged over rows
  * makes the last of them taller where it needs more room than they have.
  *
  * Rows and cells are views of their own ([[FxTableView]], [[FxTableRowView]],
  * [[FxTableCellView]]), so a cell's blocks are projected like any others; this pane and
  * [[FxTableRowPane]] only lay them out. Both have a horizontal content bias, as a `TextFlow` has:
  * their height depends on their width. A cell merged over rows reaches out of its row's pane, over
  * the covered cells below it, which are hidden.
  */
final class FxTableGrid extends Pane:

  private var stated = Vector.empty[Double]
  private var share  = 0.0
  private var offset = 0.0

  /** The columns' widths in pixels; empty for columns of equal width. */
  def columnWidths: Vector[Double] = stated

  /** The columns' widths in pixels as last laid out; empty before the first layout. */
  def drawnWidths: Vector[Double] =
    laid.fold(Vector.empty[Double])((at, _) =>
      at.sliding(2).collect { case Vector(a, b) => b - a }.toVector
    )

  /** States the columns' widths in pixels: empty for columns of equal width. */
  def setColumnWidths(widths: Vector[Double]): Unit =
    if widths != stated then
      stated = widths
      requestLayout()

  /** Where a table narrower than its place stands: `share` of the room left goes before it (0 at
    * the start, 0.5 centred, 1 at the end), or `indent` pixels from the start.
    */
  def setPlacement(share: Double, indent: Double): Unit =
    if share != this.share || indent != offset then
      this.share = share
      offset = indent
      requestLayout()

  /** The number of columns: the most cells any row has. */
  def columns: Int =
    math.max(1, rows.map(_.getChildrenUnmodifiable.size).maxOption.getOrElse(1))

  private def rows: Vector[Region] =
    getChildren.asScala.toVector.collect { case row: Region => row }

  /** The left edge of each column and the right edge of the last, from 0, in a width. */
  private def edges(width: Double): Vector[Double] =
    val count  = columns
    val widths =
      if stated.isEmpty then Vector.fill(count)(width / count)
      else
        val known = stated.take(count)
        val rest  = count - known.length
        val left  = math.max(0.0, width - known.sum)
        known ++ Vector.fill(rest)(math.max(24.0, left / math.max(1, rest)))
    widths.scanLeft(0.0)(_ + _)

  private def cellsOf(row: Region): Vector[Region] =
    row.getChildrenUnmodifiable.asScala.toVector.collect { case cell: Region => cell }

  /** The columns' edges and the rows' heights in a width. */
  private def plan(width: Double): (Vector[Double], Vector[Double]) =
    val lines   = rows
    val at      = edges(width)
    val count   = at.length - 1
    val heights = Array.fill(lines.length)(0.0)
    val tall    = scala.collection.mutable.ArrayBuffer.empty[(Int, Int, Double)]
    lines.zipWithIndex.foreach { (row, r) =>
      cellsOf(row).zipWithIndex.foreach { (cell, c) =>
        val span = FxCellSpan.of(cell)
        if !span.covered && c < count then
          val across = math.min(span.columns, count - c)
          val down   = math.min(span.rows, lines.length - r)
          val height = cell.prefHeight(math.max(0.0, at(c + across) - at(c)))
          if down <= 1 then heights(r) = math.max(heights(r), height)
          else tall += ((r, down, height))
      }
      row match
        case pane: FxTableRowPane =>
          pane.height.foreach((height, _) => heights(r) = math.max(heights(r), height))
        case _ => ()
    }
    tall.foreach { (r, down, height) =>
      val have = (r until r + down).map(heights).sum
      if height > have then heights(r + down - 1) += height - have
    }
    lines.zipWithIndex.foreach {
      case (pane: FxTableRowPane, r) =>
        pane.height.foreach { (height, exact) => if exact then heights(r) = height }
      case _ => ()
    }
    (at, heights.toVector)

  private var laid: Option[(Vector[Double], Vector[Double])] = None

  override def getContentBias: Orientation = Orientation.HORIZONTAL

  override protected def computePrefHeight(width: Double): Double =
    val insets = getInsets
    val w      = (if width >= 0 then width else getWidth) - insets.getLeft - insets.getRight
    insets.getTop + insets.getBottom + plan(math.max(0, w))._2.sum

  override protected def computePrefWidth(height: Double): Double =
    val insets = getInsets
    insets.getLeft + insets.getRight +
      (if stated.isEmpty then columns * 120.0 else edges(0).last)

  override protected def layoutChildren(): Unit =
    val insets        = getInsets
    val width         = math.max(0, getWidth - insets.getLeft - insets.getRight)
    val (at, heights) = plan(width)
    val table         = at.last
    val left          =
      if stated.isEmpty then 0.0
      else if share > 0 then math.max(0.0, width - table) * share
      else offset
    laid = Some((at, heights))
    var y = insets.getTop
    rows.zipWithIndex.foreach { (row, r) =>
      val height = heights.lift(r).getOrElse(0.0)
      row.resizeRelocate(insets.getLeft + left, y, table, height)
      y += height
    }
    // A row whose size stays the same is not laid out again: its cells are placed here, for the
    // columns may have moved inside it.
    rows.foreach {
      case row: FxTableRowPane => placeCells(row)
      case _                   => ()
    }

  /** Lays a row's cells out, each over the columns and rows its area spans. */
  private[fxstandard] def placeCells(row: FxTableRowPane): Unit =
    val (at, heights) = laid.getOrElse(plan(math.max(0, getWidth)))
    val r             = rows.indexOf(row)
    val count         = at.length - 1
    cellsOf(row).zipWithIndex.foreach { (cell, c) =>
      val span = FxCellSpan.of(cell)
      if span.covered || c >= count || r < 0 then
        if cell.isVisible then cell.setVisible(false)
        cell.resizeRelocate(at(math.min(c, count)), 0, 0, 0)
      else
        if !cell.isVisible then cell.setVisible(true)
        val across = math.min(span.columns, count - c)
        val down   = math.max(1, math.min(span.rows, heights.length - r))
        cell.resizeRelocate(at(c), 0, at(c + across) - at(c), heights.slice(r, r + down).sum)
    }

/** One table row: its cells side by side, each over the columns its area spans (see
  * [[FxTableGrid]]).
  */
final class FxTableRowPane extends Pane:

  // Clicks below a short cell go to the row under it, where a merged cell may reach.
  setPickOnBounds(false)

  private var stated: Option[(Double, Boolean)] = None

  /** The height the row states in pixels, and whether exactly or at least. */
  def height: Option[(Double, Boolean)] = stated

  def setHeight(height: Option[(Double, Boolean)]): Unit =
    if height != stated then
      stated = height
      requestLayout()

  private def columns: Int = getParent match
    case grid: FxTableGrid => grid.columns
    case _                 => math.max(1, getChildren.size)

  private def cells: Vector[Region] =
    getChildren.asScala.toVector.collect { case cell: Region => cell }

  override def getContentBias: Orientation = Orientation.HORIZONTAL

  override protected def computePrefHeight(width: Double): Double =
    val w = if width >= 0 then width else getWidth
    cells
      .filterNot(cell => FxCellSpan.of(cell).covered)
      .map(_.prefHeight(math.max(0, w / columns)))
      .maxOption
      .getOrElse(0.0)

  override protected def computePrefWidth(height: Double): Double = columns * 120.0

  override protected def layoutChildren(): Unit = getParent match
    case grid: FxTableGrid => grid.placeCells(this)
    case _                 =>
      val column = getWidth / columns
      cells.zipWithIndex.foreach { (cell, index) =>
        cell.resizeRelocate(index * column, 0, column, getHeight)
      }

/** A table: the grid of its rows. */
final class FxTableView(nodeId: NodeId, val grid: FxTableGrid) extends FxPaneView(nodeId, grid):

  override def childrenPlaced(views: Vector[FxView]): Unit = grid.requestLayout()

  override def hitCandidates: Vector[FxView] = placed.flatMap {
    case row: FxContainerView =>
      row.placed.filterNot(cell => FxCellSpan.of(cell.node).covered)
    case other => Vector(other)
  }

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
    case cell: FxTableCellView =>
      if cell.isHeader != node.header then cell.show(node.header)
      val span = FxCellSpan(node.rowSpan, node.columnSpan, node.covered)
      if FxCellSpan.of(cell.box) != span then
        FxCellSpan.set(cell.box, span)
        cell.box.requestLayout()
    case _ => ()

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
