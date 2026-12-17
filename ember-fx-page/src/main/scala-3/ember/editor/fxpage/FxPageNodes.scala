package ember.editor.fxpage

import ember.editor.core.NodeId
import ember.editor.fx.FxTextFragment
import ember.editor.layout.{Fragment, Page, PageGeometry}
import javafx.collections.FXCollections
import javafx.geometry.Insets
import javafx.scene.{AccessibleAttribute, Node, Scene}
import javafx.scene.layout.{Background, BackgroundFill, Border, BorderStroke, BorderStrokeStyle, BorderWidths, CornerRadii, Region}
import javafx.scene.paint.Color
import javafx.scene.shape.Rectangle

import scala.jdk.CollectionConverters.*

/** The pages, one under the other, each centred in the column's width, on the desk's colour. */
final class FxPagesPane(column: FxPageColumn) extends Region:

  setBackground(new Background(new BackgroundFill(column.options.desk, null, null)))

  // The column composes before the pulse's layout, and on demand where a layout runs without a
  // pulse (a test's `layout()`).
  private val prePulse: Runnable = () => column.paginate()

  sceneProperty.addListener((_, previous: Scene, next: Scene) =>
    if previous != null then previous.removePreLayoutPulseListener(prePulse)
    if next != null then next.addPreLayoutPulseListener(prePulse)
  )

  def add(page: FxPageBox): Unit = getChildren.add(page): Unit

  def remove(page: FxPageBox): Unit = getChildren.remove(page): Unit

  override protected def computePrefWidth(height: Double): Double =
    column.paginate()
    column.widestPage + 2 * column.options.gap

  override protected def computePrefHeight(width: Double): Double =
    column.paginate()
    column.height

  override protected def layoutChildren(): Unit =
    column.paginate()
    (0 until column.pageCount).foreach { index =>
      val page     = column.page(index)
      val geometry = page.geometry
      // On a whole pixel: a page at half a pixel draws every glyph resampled (F-WL3-7).
      val left = math.floor(math.max(0.0, (getWidth - geometry.width) / 2))
      page.resizeRelocate(left, column.pageTop(index), geometry.width, geometry.height)
    }

/** One page: a sheet of its section's size with the boxes of the fragments the composer placed on
  * it, and its chrome: the header and footer the page shows, the separators of its note areas and
  * the lines between its columns (WL6).
  */
final class FxPageBox(options: FxPageOptions) extends Region:

  getStyleClass.add("ember-fx-page")
  setBackground(new Background(new BackgroundFill(options.sheet, null, null)))
  setBorder(
    new Border(
      new BorderStroke(
        options.edge,
        BorderStrokeStyle.SOLID,
        CornerRadii.EMPTY,
        new BorderWidths(1)
      )
    )
  )

  private var composed: Page               = null
  private var boxes: Vector[FxFragmentBox] = Vector.empty

  // The chrome, first among the children, so that the fragments stand over it: nodes the page view
  // places itself, each at its box. Then the floating pictures behind the text, and those in front
  // of it or wrapped by it, drawn over the fragments (WL9); the fragments follow.
  private val chrome = new FxChromeLayer()
  private val behind = new FxChromeLayer()
  private val front  = new FxChromeLayer()
  front.setViewOrder(-1)
  behind.setMouseTransparent(true)
  front.setMouseTransparent(true)
  getChildren.addAll(chrome, behind, front)
  private var placements = Vector.empty[(Node, Double, Double, Double, Double)]
  private var pictures   = Vector.empty[(Node, Double, Double, Double, Double)]

  /** The page as the composer made it. */
  def page: Page = composed

  def geometry: PageGeometry = composed.geometry

  /** The boxes shown, in order. */
  def shown: Vector[FxFragmentBox] = boxes

  /** Shows a page with these boxes, moving only those that are not where they belong. */
  def show(page: Page, wanted: Vector[FxFragmentBox]): Unit =
    composed = page
    show(wanted)

  private[fxpage] def show(wanted: Vector[FxFragmentBox]): Unit =
    if wanted.length != boxes.length || wanted.indices.exists(i => wanted(i) ne boxes(i)) then
      // The boxes follow the chrome and the pictures' layers.
      val list    = getChildren
      val size    = list.size - FxPageBox.Lead
      val shorter = math.min(size, wanted.length)
      var prefix  = 0
      while prefix < shorter && (list.get(FxPageBox.Lead + prefix) eq wanted(prefix)) do prefix += 1
      var suffix = 0
      while suffix < shorter - prefix &&
        (list.get(FxPageBox.Lead + size - 1 - suffix) eq wanted(wanted.length - 1 - suffix))
      do suffix += 1
      list.remove(FxPageBox.Lead + prefix, FxPageBox.Lead + size - suffix)
      wanted
        .slice(prefix, wanted.length - suffix)
        .zipWithIndex
        .foreach((box, i) => list.add(FxPageBox.Lead + prefix + i, box))
      boxes = wanted
    requestLayout()

  /** The chrome shown: each node at `(x, y)`, `width` wide and `height` high, in the page's
    * coordinates; the nodes that stand already are left where they are in the list.
    */
  private[fxpage] def showChrome(placed: Vector[(Node, Double, Double, Double, Double)]): Unit =
    val nodes = placed.map(_._1)
    val list  = chrome.getChildren
    if nodes.length != list.size || nodes.indices.exists(i => !(list.get(i) eq nodes(i))) then
      list.setAll(nodes*)
    placements = placed
    requestLayout()

  /** The nodes of the chrome. */
  def chromeNodes: Vector[Node] = placements.map(_._1)

  /** The floating pictures shown (WL9): each node at `(x, y)`, `width` wide and `height` high, in
    * the page's coordinates, behind the text where `under` says so, else over it.
    */
  private[fxpage] def showPictures(
      placed: Vector[(Node, Double, Double, Double, Double)],
      under: Node => Boolean
  ): Unit =
    if placed != pictures then
      val (low, high)                                          = placed.map(_._1).partition(under)
      def put(layer: FxChromeLayer, nodes: Vector[Node]): Unit =
        val list = layer.getChildren
        if nodes.length != list.size || nodes.indices.exists(i => !(list.get(i) eq nodes(i))) then
          list.setAll(nodes*)
      put(behind, low)
      put(front, high)
      pictures = placed
      requestLayout()

  /** The floating pictures' nodes, behind the text and over it, as shown. */
  def pictureNodes: (Vector[Node], Vector[Node]) =
    (behind.getChildren.asScala.toVector, front.getChildren.asScala.toVector)

  override protected def computePrefWidth(height: Double): Double =
    if composed == null then 0 else composed.geometry.width

  override protected def computePrefHeight(width: Double): Double =
    if composed == null then 0 else composed.geometry.height

  override protected def layoutChildren(): Unit =
    chrome.resizeRelocate(0, 0, getWidth, getHeight)
    behind.resizeRelocate(0, 0, getWidth, getHeight)
    front.resizeRelocate(0, 0, getWidth, getHeight)
    placements.foreach((node, x, y, w, h) => node.resizeRelocate(x, y, w, h))
    pictures.foreach((node, x, y, w, h) => node.resizeRelocate(x, y, w, h))
    boxes.foreach(box => box.resizeRelocate(box.left, box.top, box.boxWidth, box.boxHeight))

private[fxpage] object FxPageBox:

  // The children ahead of the fragments' boxes: the chrome and the two layers of pictures.
  val Lead = 3

/** One block, or one part of a block, on a page: a window of the fragment's size onto the node that
  * shows it, the node shifted so that the fragment's part stands in the window. The window clips
  * above and below; across, it reaches to the page's edges, so that a negative indent shows.
  */
final class FxFragmentBox(val block: NodeId, val part: Int, sheet: Color = Color.WHITE)
    extends Region:

  private val window = new Rectangle()
  setClip(window)

  // A table's header rows repeated above a later part: copies over the part's top, on the sheet's
  // colour, so that the rows above the part that the window would show stay covered.
  private val head       = new FxLayer()
  private val headWindow = new Rectangle()
  head.setBackground(new Background(new BackgroundFill(sheet, null, null)))
  head.setClip(headWindow)
  private var headNode: Node = null
  private var headHeight     = 0.0
  private var headShift      = 0.0

  // A note's number, hanging in front of the first line of its first block's first part (WL6).
  private var markerNode: Node = null

  private var content: Node                         = null
  private var shownFragment: Option[FxTextFragment] = None
  private var placedFragment: Fragment              = null
  private var x                                     = 0.0
  private var y                                     = 0.0
  private var width                                 = 0.0
  private var height                                = 0.0
  private var margin                                = Insets.EMPTY
  private var shift                                 = 0.0
  private var pageWidth                             = 0.0

  /** Where the box stands on its page, and its size. */
  def left: Double      = x
  def top: Double       = y
  def boxWidth: Double  = width
  def boxHeight: Double = height

  /** How far the node is moved down in the box: negative for a later part. */
  def nodeShift: Double = shift

  /** The text fragment the box shows, if it shows text. */
  def fragment: Option[FxTextFragment] = shownFragment

  /** The composer's fragment the box shows. */
  def composed: Fragment = placedFragment

  /** The node the box shows. */
  def node: Node = content

  /** Whether a point of the page is in the box. */
  def covers(px: Double, py: Double): Boolean =
    px >= x && px < x + width && py >= y && py < y + height

  def show(node: Node, fragment: Option[FxTextFragment], composed: Fragment): Unit =
    if content ne node then
      content = node
      arrange()
    shownFragment = fragment
    placedFragment = composed

  /** The header rows the box repeats above its part: `node` moved down by `shift`, `height` high;
    * `None` for none.
    */
  def showHeader(node: Option[Node], height: Double, shift: Double): Unit =
    val next = node.orNull
    if headNode ne next then
      headNode = next
      head.hold(node)
      arrange()
    if height != headHeight || shift != headShift then
      headHeight = height
      headShift = math.round(shift).toDouble
      requestLayout()

  /** The repeated header's node, if any. */
  def header: Option[Node] = Option(headNode)

  /** A note's number in front of the part's first line; `None` for none. */
  def showMarker(marker: Option[Node]): Unit =
    val next = marker.orNull
    if !(markerNode eq next) then
      markerNode = next
      arrange()

  /** The marker shown, if any. */
  def marker: Option[Node] = Option(markerNode)

  private def arrange(): Unit =
    getChildren.setAll(
      (Option(content).toSeq ++ Option.when(headNode != null)(head).toSeq ++
        Option(markerNode).toSeq)*
    )

  /** Places the box on its page: at `(left, top)` in a column `columnWidth` wide, `boxHeight` high;
    * the node inside the block's margins, moved down by `nodeShift`. On whole pixels (F-WL3-7).
    */
  def place(
      left: Double,
      top: Double,
      columnWidth: Double,
      boxHeight: Double,
      blockMargin: Insets,
      nodeShift: Double,
      geometry: PageGeometry
  ): Unit =
    val snappedX = math.round(left).toDouble
    val snappedY = math.round(top).toDouble
    // The content's own top on a whole pixel, not box and shift each: else the two roundings add up.
    val snappedShift = math.round(top + nodeShift).toDouble - snappedY
    if x != snappedX || y != snappedY || width != columnWidth || height != boxHeight ||
      margin != blockMargin || shift != snappedShift || pageWidth != geometry.width
    then
      x = snappedX
      y = snappedY
      width = columnWidth
      height = boxHeight
      margin = blockMargin
      shift = snappedShift
      pageWidth = geometry.width
      requestLayout()

  /** Lets go of the node, for a box no longer used. */
  def release(): Unit =
    if content != null && content.getParent == this then getChildren.remove(content)
    content = null
    shownFragment = None
    if headNode != null then
      head.hold(None)
      headNode = null
      getChildren.remove(head)
    if markerNode != null then
      getChildren.remove(markerNode)
      markerNode = null

  override protected def computePrefHeight(width: Double): Double = height
  override protected def computeMinHeight(width: Double): Double  = height
  override protected def computeMaxHeight(width: Double): Double  = height
  override protected def computePrefWidth(height: Double): Double = width

  override protected def layoutChildren(): Unit =
    if content != null then
      val inner = math.max(0.0, width - margin.getLeft - margin.getRight)
      content.resizeRelocate(margin.getLeft, shift, inner, content.prefHeight(inner))
    if headNode != null then
      val inner = math.max(0.0, width - margin.getLeft - margin.getRight)
      head.resizeRelocate(0, 0, width, headHeight)
      headNode.resizeRelocate(margin.getLeft, headShift, inner, headNode.prefHeight(inner))
      headWindow.setX(-x)
      headWindow.setY(0)
      headWindow.setWidth(pageWidth)
      headWindow.setHeight(headHeight)
    if markerNode != null then
      val bounds = markerNode.getLayoutBounds
      markerNode.relocate(
        margin.getLeft - bounds.getWidth - 3 - bounds.getMinX,
        shift - bounds.getMinY
      )
    window.setX(-x)
    window.setY(0)
    window.setWidth(pageWidth)
    window.setHeight(getHeight)

/** The chrome of a page: nodes the page places itself. Assistive technology sees the live header
  * and footer only, not their copies on the other pages nor the lines (5.12).
  */
private[fxpage] final class FxChromeLayer extends javafx.scene.layout.Pane:

  override protected def layoutChildren(): Unit = ()

  override def queryAccessibleAttribute(
      attribute: AccessibleAttribute,
      parameters: Object*
  ): Object =
    attribute match
      case AccessibleAttribute.CHILDREN =>
        FXCollections.observableArrayList(
          getChildren.asScala.filter(FxChromeLayer.read).asJava
        )
      case _ => super.queryAccessibleAttribute(attribute, parameters*)

private[fxpage] object FxChromeLayer:

  /** Whether assistive technology reads a node of the chrome: a live story, not a copy or a line.
    */
  def read(node: Node): Boolean =
    !node.isInstanceOf[FxContainerMirror] && node.getClass != classOf[Region]

/** A region that holds one node and leaves where it stands to its parent. */
private[fxpage] final class FxLayer extends Region:

  def hold(node: Option[Node]): Unit = getChildren.setAll(node.toSeq*)

  override protected def layoutChildren(): Unit = ()
