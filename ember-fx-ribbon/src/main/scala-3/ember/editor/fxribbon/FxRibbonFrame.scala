package ember.editor.fxribbon

import javafx.css.PseudoClass
import javafx.scene.control as jfxc
import javafx.scene.layout.{HBox, Pane, Region}
import javafx.scene.shape.Rectangle
import javafx.scene.{AccessibleAttribute, AccessibleRole, Node}

/** The ribbon's frame (docs/RIBBON-PLAN.md, 14.1 and 14.3): the strip over the panel. It is as wide
  * as its place, never asks for more, and its height does not depend on its width, so that the
  * document under it stands still; its width decides the groups' layouts, which `arrange` chooses
  * before the panel lays them out.
  *
  * Collapsed to its tabs, the ribbon shows the panel over the document: out of the frame's height.
  */
private[fxribbon] final class FxRibbonPane(
    strip: Region,
    surface: Region,
    measurer: Pane,
    layer: Pane,
    arrange: () => Unit
) extends Region:

  import FxRibbonNodes.unit

  getStyleClass.add("ember-ribbon")

  override def getUserAgentStylesheet: String = FxRibbonNodes.stylesheet

  private var shown = true
  private var over  = false

  // Out of sight, but in the scene, where the stylesheets that count are.
  measurer.setManaged(false)
  measurer.setVisible(false)
  layer.setManaged(false)
  layer.setMouseTransparent(true)
  strip.setPickOnBounds(false)

  // Set in whatever font the ribbon's texts take from the window.
  private val gauge = new jfxc.Label("x")
  gauge.getStyleClass.setAll("ember-ribbon-text")
  gauge.setManaged(false)
  gauge.setVisible(false)

  // The selected tab lies over the panel's line.
  getChildren.addAll(measurer, gauge, surface, strip, layer)

  /** Calls `listener` when the ribbon's texts get another font. */
  def onFont(listener: () => Unit): Unit =
    gauge.fontProperty.addListener((_, _, _) => listener())

  /** Shows the panel or not, in the frame or over what is under it. */
  def panel(shown: Boolean, over: Boolean): Unit =
    this.shown = shown
    this.over = over
    surface.setVisible(shown)
    surface.pseudoClassStateChanged(FxRibbonPane.Overlaid, over)
    pseudoClassStateChanged(FxRibbonPane.Collapsed, over && !shown)
    requestLayout()

  override protected def computeMinWidth(height: Double): Double  = 0
  override protected def computePrefWidth(height: Double): Double = 0
  override protected def computeMinHeight(width: Double): Double  = computePrefHeight(width)
  override protected def computePrefHeight(width: Double): Double =
    (if over then FxRibbonPane.Strip else FxRibbonPane.Strip + FxRibbonPane.Panel) * unit

  override protected def layoutChildren(): Unit =
    arrange()
    val top = FxRibbonPane.Strip * unit
    surface.resizeRelocate(0, top, getWidth, FxRibbonPane.Panel * unit)
    strip.resizeRelocate(0, 0, getWidth, top + unit)
    layer.resizeRelocate(0, 0, getWidth, top + FxRibbonPane.Panel * unit)

private[fxribbon] object FxRibbonPane:

  /** The heights of the strip and of the panel, in pixels (12.3). */
  val Strip: Double = 36
  val Panel: Double = 110

  val Overlaid: PseudoClass  = PseudoClass.getPseudoClass("overlaid")
  val Collapsed: PseudoClass = PseudoClass.getPseudoClass("collapsed")

/** A row that keeps its height and shows what fits of its width, the rest by scrolling: the tabs,
  * and a panel narrower than its groups at their narrowest.
  */
private[fxribbon] final class FxScrollRow(row: HBox) extends Region:

  private val window = new Rectangle()
  setClip(window)
  getChildren.add(row)

  private var at      = 0.0
  private var watched = () => ()

  /** Calls `listener` when the row scrolled, or may need to. */
  def onScroll(listener: () => Unit): Unit = watched = listener

  private def wide: Double = row.prefWidth(-1)

  /** How far the row can scroll. */
  def room: Double = math.max(0, wide - getWidth)

  /** How far it is scrolled. */
  def position: Double = at

  def position_=(to: Double): Unit =
    val next = math.max(0, math.min(room, to))
    if next != at then
      at = next
      requestLayout()
      watched()

  def start(): Unit =
    at = 0
    requestLayout()

  /** Its content changed. */
  def moved(): Unit =
    requestLayout()
    watched()

  /** Scrolls a node of the row into sight. */
  def reveal(node: Node): Unit =
    if getWidth > 0 && room > 0 && node.getScene != null then
      val box = row.sceneToLocal(node.localToScene(node.getLayoutBounds))
      if box.getMinX < at then position = box.getMinX
      else if box.getMaxX > at + getWidth then position = box.getMaxX - getWidth

  override protected def computeMinWidth(height: Double): Double  = 0
  override protected def computePrefWidth(height: Double): Double = wide
  override protected def computePrefHeight(width: Double): Double = row.prefHeight(-1)

  override protected def layoutChildren(): Unit =
    at = math.max(0, math.min(room, at))
    window.setWidth(getWidth)
    window.setHeight(getHeight)
    row.resizeRelocate(-at, 0, math.max(getWidth, wide), getHeight)

/** The panel: its row of groups, and at its ends what scrolls it where it is too narrow. */
private[fxribbon] final class FxRibbonSurface(row: FxScrollRow) extends Region:

  getStyleClass.add("ember-ribbon-panel")
  setAccessibleRole(AccessibleRole.TOOL_BAR)
  getChildren.add(row)

  private var back: jfxc.ButtonBase    = null
  private var forward: jfxc.ButtonBase = null

  def scrollers(
      back: jfxc.ButtonBase,
      forward: jfxc.ButtonBase,
      parts: FxRibbonParts
  ): Unit =
    this.back = back
    this.forward = forward
    def dress(button: jfxc.ButtonBase, icon: String, word: String, by: Double): Unit =
      button.setAccessibleText(parts.word(word))
      parts.make.icon(icon, 18).foreach(button.setGraphic(_))
      button.setOnAction(_ => row.position = row.position + by * row.getWidth)
      button.setMaxHeight(Double.MaxValue)
      button.setVisible(false)
    dress(back, "chevron_left", "ribbon-scroll-start", -0.8)
    dress(forward, "chevron_right", "ribbon-scroll-end", 0.8)
    getChildren.addAll(back, forward)
    row.onScroll(() => ends())

  private def ends(): Unit =
    back.setVisible(row.position > 1)
    forward.setVisible(row.position < row.room - 1)

  override protected def computePrefHeight(width: Double): Double =
    FxRibbonPane.Panel * FxRibbonNodes.unit

  override protected def layoutChildren(): Unit =
    val side = 20 * FxRibbonNodes.unit
    row.resizeRelocate(0, 0, getWidth, getHeight)
    ends()
    back.resizeRelocate(0, 0, side, getHeight)
    forward.resizeRelocate(getWidth - side, 0, side, getHeight)

/** The tabs of the strip, which a screen reader hears as tabs: the buttons say that they are tabs,
  * their row says which is selected.
  */
private[fxribbon] final class FxTabRow extends HBox:

  setAccessibleRole(AccessibleRole.TAB_PANE)

  private def items: Vector[jfxc.ToggleButton] =
    val children = getChildren
    Vector.tabulate(children.size)(children.get).collect { case tab: jfxc.ToggleButton => tab }

  override def queryAccessibleAttribute(
      attribute: AccessibleAttribute,
      parameters: Object*
  ): Object = attribute match
    case AccessibleAttribute.ITEM_COUNT    => Integer.valueOf(items.size)
    case AccessibleAttribute.ITEM_AT_INDEX =>
      parameters.headOption
        .collect { case at: Integer => at.intValue }
        .flatMap(items.lift)
        .orNull
    case AccessibleAttribute.FOCUS_ITEM =>
      items.find(FxRibbonNodes.hasFocus).orElse(items.find(_.isSelected)).orNull
    case _ => super.queryAccessibleAttribute(attribute, parameters*)
