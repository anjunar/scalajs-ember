package ember.editor.fxpage

import javafx.beans.value.ChangeListener
import javafx.geometry.Point2D
import javafx.scene.control.{Control, Label, Labeled}
import javafx.scene.image.ImageView
import javafx.scene.layout.Region
import javafx.scene.paint.Color
import javafx.scene.text.Text
import javafx.scene.{Node, Parent, SnapshotParameters}

import scala.collection.mutable
import scala.jdk.CollectionConverters.*

/** What stands in a container's mirror for one of the container's nodes. */
private[fxpage] enum FxStandIn:

  /** A copy of the node: a region with copies of its children, a text, a label, a picture. */
  case Copy

  /** Nothing: a text block with no line in the mirror's part. */
  case Omit

  /** Another node, where the node stands moved by `offset`, as large as `size` is: a text block's
    * mirror flow (one of its fragments) or a copy of it.
    */
  case Mirror(node: Node, offset: Point2D, size: Node)

/** A copy of a container's nodes for a later part of it on another page (docs/WORD-LEVEL-PLAN.md,
  * 5.7.5, F-WL3-5). A JavaFX node has one parent, so a list or table that crosses a page edge
  * cannot be shown twice by its own nodes: its first part shows them, clipped to the part's lines,
  * and every later part shows a mirror. The mirror does not lay anything out itself. It copies
  * where the container laid out each of its nodes and how large it made it, so that it stands
  * exactly like the container; a region becomes a region with the same background and border, a
  * text, label or picture a copy, and a text block the block's own mirror flow for this part (one
  * of its fragments, so caret, hit and selection find it), or a non-editable copy for a repeated
  * table header. Only the nodes near its window are copied: a long table's tenth page copies the
  * rows of that page.
  *
  * The mirror follows its container: whenever the container needs a layout, so does the mirror,
  * which a page view lays out after the container, since the container stands on an earlier page.
  */
private[fxpage] final class FxContainerMirror(container: Parent, val standIn: Node => FxStandIn)
    extends FxMirrorPane(container):

  owner = this

  private var from = Double.NegativeInfinity
  private var to   = Double.PositiveInfinity

  /** The top of the window the mirror shows, in the container's coordinates. */
  def top: Double = from

  /** The bottom of the window; see [[top]]. */
  def bottom: Double = to

  /** Sets the window: the nodes of the container between these heights are copied. */
  def window(top: Double, bottom: Double): Unit =
    if top != from || bottom != to then
      from = top
      to = bottom
      requestLayout()

  private val follow: ChangeListener[java.lang.Boolean] = (_, _, needed) =>
    if needed then requestLayout()
  container.needsLayoutProperty.addListener(follow)

  /** Stops following the container and lets go of the nodes that stand in it. */
  def dispose(): Unit =
    container.needsLayoutProperty.removeListener(follow)
    release()

  override protected def computePrefWidth(height: Double): Double =
    container.getLayoutBounds.getWidth

  override protected def computePrefHeight(width: Double): Double =
    container.getLayoutBounds.getHeight

  override protected def computeMinHeight(width: Double): Double = computePrefHeight(width)

  /** Called after each layout, once the copies stand: a header's mirror writes its page's numbers
    * into them (WL6).
    */
  private[fxpage] var onSynced: () => Unit = () => ()

  override protected def layoutChildren(): Unit =
    sync(0)
    onSynced()

/** The mirror of one parent node of a container: see [[FxContainerMirror]]. */
private[fxpage] class FxMirrorPane(val source: Parent) extends Region:

  private[fxpage] var owner: FxContainerMirror = null

  private val copies = mutable.HashMap.empty[Node, Node]
  private var shown  = Vector.empty[Node]

  /** Takes the source's look and puts the mirrors of its children where the source put them: those
    * near the window only. `dy` is the source's top in the mirror's coordinates.
    */
  private[fxpage] def sync(dy: Double): Unit =
    source match
      case region: Region =>
        if getBackground != region.getBackground then setBackground(region.getBackground)
        if getBorder != region.getBorder then setBorder(region.getBorder)
      case _ => ()
    val wanted = source.getChildrenUnmodifiable.asScala.toVector.flatMap { child =>
      val bounds = child.getBoundsInParent
      val near   =
        child.isVisible && dy + bounds.getMaxY >= owner.top - 1 && dy + bounds.getMinY <= owner.bottom + 1
      if !near then None
      else
        owner.standIn(child) match
          case FxStandIn.Omit                         => None
          case standIn @ FxStandIn.Mirror(node, _, _) => Some((child, node, standIn))
          case FxStandIn.Copy                         =>
            Some(
              (
                child,
                copies.getOrElseUpdate(child, FxMirrorPane.copyOf(child, owner)),
                FxStandIn.Copy
              )
            )
    }
    val nodes = wanted.map(_._2)
    if nodes.length != shown.length || nodes.zip(shown).exists((a, b) => !(a eq b)) then
      getChildren.setAll(nodes.asJava)
      shown = nodes
    copies.filterInPlace((child, _) => wanted.exists(_._1 eq child))
    wanted.foreach((child, mirror, standIn) => place(child, mirror, standIn, dy))

  private def place(child: Node, mirror: Node, standIn: FxStandIn, dy: Double): Unit =
    if mirror.getTranslateX != child.getTranslateX then mirror.setTranslateX(child.getTranslateX)
    if mirror.getTranslateY != child.getTranslateY then mirror.setTranslateY(child.getTranslateY)
    if mirror.getOpacity != child.getOpacity then mirror.setOpacity(child.getOpacity)
    val bounds = child.getLayoutBounds
    standIn match
      case FxStandIn.Mirror(node, offset, size) =>
        val box = size.getLayoutBounds
        node.resizeRelocate(
          child.getLayoutX + offset.getX,
          child.getLayoutY + offset.getY,
          box.getWidth,
          box.getHeight
        )
      case _ =>
        (child, mirror) match
          case (parent: Parent, pane: FxMirrorPane) =>
            pane.resizeRelocate(
              child.getLayoutX,
              child.getLayoutY,
              bounds.getWidth,
              bounds.getHeight
            )
            pane.sync(dy + child.getLayoutY + child.getTranslateY)
          case (text: Text, copy: Text)      => FxMirrorPane.copyText(text, copy)
          case (label: Labeled, copy: Label) =>
            FxMirrorPane.copyLabel(label, copy)
            copy.resizeRelocate(
              child.getLayoutX,
              child.getLayoutY,
              bounds.getWidth,
              bounds.getHeight
            )
          case (image: ImageView, copy: ImageView) => FxMirrorPane.copyImage(image, copy)
          case (_, picture: FxSnapshot)            => picture.take(child)
          case _                                   => ()

  /** Lets go of the nodes that stand in the mirror: a text block's mirror flow belongs elsewhere.
    */
  private[fxpage] def release(): Unit =
    getChildren.clear()
    shown = Vector.empty
    copies.valuesIterator.foreach {
      case pane: FxMirrorPane => pane.release()
      case _                  => ()
    }
    copies.clear()

  override protected def layoutChildren(): Unit = ()

private[fxpage] object FxMirrorPane:

  /** A copy of a node of the container, of a kind that takes over what [[FxMirrorPane.place]]
    * copies.
    */
  def copyOf(node: Node, owner: FxContainerMirror): Node = node match
    case _: Text        => new Text()
    case _: Labeled     => new Label()
    case _: ImageView   => new ImageView()
    case _: Control     => new FxSnapshot()
    case parent: Parent =>
      val pane = new FxMirrorPane(parent)
      pane.owner = owner
      pane
    case _ => new FxSnapshot()

  def copyText(source: Text, target: Text): Unit =
    if target.getText != source.getText then target.setText(source.getText)
    if target.getFont != source.getFont then target.setFont(source.getFont)
    if target.getFill != source.getFill then target.setFill(source.getFill)
    if target.getStroke != source.getStroke then target.setStroke(source.getStroke)
    if target.isUnderline != source.isUnderline then target.setUnderline(source.isUnderline)
    if target.isStrikethrough != source.isStrikethrough then
      target.setStrikethrough(source.isStrikethrough)
    if target.getTextOrigin != source.getTextOrigin then target.setTextOrigin(source.getTextOrigin)
    if target.getBoundsType != source.getBoundsType then target.setBoundsType(source.getBoundsType)
    if target.getWrappingWidth != source.getWrappingWidth then
      target.setWrappingWidth(source.getWrappingWidth)
    if target.getTextAlignment != source.getTextAlignment then
      target.setTextAlignment(source.getTextAlignment)
    target.setX(source.getX)
    target.setY(source.getY)
    target.setLayoutX(source.getLayoutX)
    target.setLayoutY(source.getLayoutY)

  def copyLabel(source: Labeled, target: Label): Unit =
    if target.getText != source.getText then target.setText(source.getText)
    if target.getFont != source.getFont then target.setFont(source.getFont)
    if target.getTextFill != source.getTextFill then target.setTextFill(source.getTextFill)
    // The source's style names its colour over the application's stylesheet (`FxLabels`).
    if target.getStyle != source.getStyle then target.setStyle(source.getStyle)
    if target.getAlignment != source.getAlignment then target.setAlignment(source.getAlignment)
    if target.getTextAlignment != source.getTextAlignment then
      target.setTextAlignment(source.getTextAlignment)
    if target.getPadding != source.getPadding then target.setPadding(source.getPadding)
    if target.isWrapText != source.isWrapText then target.setWrapText(source.isWrapText)
    if target.isUnderline != source.isUnderline then target.setUnderline(source.isUnderline)
    if target.getBackground != source.getBackground then target.setBackground(source.getBackground)
    if target.getBorder != source.getBorder then target.setBorder(source.getBorder)

  def copyImage(source: ImageView, target: ImageView): Unit =
    if target.getImage ne source.getImage then target.setImage(source.getImage)
    if target.getFitWidth != source.getFitWidth then target.setFitWidth(source.getFitWidth)
    if target.getFitHeight != source.getFitHeight then target.setFitHeight(source.getFitHeight)
    if target.isPreserveRatio != source.isPreserveRatio then
      target.setPreserveRatio(source.isPreserveRatio)
    if target.getViewport != source.getViewport then target.setViewport(source.getViewport)
    target.setX(source.getX)
    target.setY(source.getY)
    target.setLayoutX(source.getLayoutX)
    target.setLayoutY(source.getLayoutY)

/** A picture of a node that has no copy of its own (a shape, a control): taken again when the
  * node's size changes.
  */
private[fxpage] final class FxSnapshot extends ImageView:

  private var size = (-1.0, -1.0)

  def take(node: Node): Unit =
    val bounds = node.getBoundsInLocal
    if (bounds.getWidth, bounds.getHeight) != size then
      size = (bounds.getWidth, bounds.getHeight)
      if bounds.getWidth > 0 && bounds.getHeight > 0 then
        val parameters = new SnapshotParameters()
        parameters.setFill(Color.TRANSPARENT)
        setImage(node.snapshot(parameters, null))
      else setImage(null)
    setLayoutX(node.getLayoutX + bounds.getMinX)
    setLayoutY(node.getLayoutY + bounds.getMinY)
