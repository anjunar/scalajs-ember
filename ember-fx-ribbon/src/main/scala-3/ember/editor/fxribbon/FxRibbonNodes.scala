package ember.editor.fxribbon

import ember.editor.ribbon.RibbonLabels
import ember.editor.toolbar.{IconSet, Preview}
import javafx.application.Platform
import javafx.css.PseudoClass
import javafx.event.ActionEvent
import javafx.geometry.Pos
import javafx.scene.{AccessibleAttribute, Node}
import javafx.scene.control as jfxc
import javafx.scene.input.MouseEvent
import javafx.scene.layout.{HBox, Priority, Region, VBox}
import javafx.scene.paint.Color
import javafx.scene.shape.{Rectangle, SVGPath}
import javafx.scene.text.{Font, FontPosture, FontWeight, Text}
import javafx.scene.transform.{Scale, Translate}

import java.nio.charset.StandardCharsets
import java.util.Base64

/** Makes the ribbon's nodes, with the style classes of `ember-fx-ribbon.css`. */
private[fxribbon] final class FxRibbonNodes(icons: IconSet):

  import FxRibbonNodes.unit

  /** A drawing of the icon set in a square of `size` pixels, in the text's colour
    * (docs/RIBBON-PLAN.md, 14.2); none where the set does not have it.
    */
  def icon(name: String, size: Double): Option[Region] =
    icons.shape(name).map { shape =>
      val path = new SVGPath()
      path.setContent(shape.path)
      path.getStyleClass.add("ember-ribbon-drawing")
      val side  = size * unit
      val scale = side / shape.size
      path.getTransforms.setAll(new Scale(scale, scale), new Translate(-shape.minX, -shape.minY))
      path.setManaged(false)
      path.setMouseTransparent(true)
      val box = new Region:
        getChildren.add(path)
      box.setMinSize(side, side)
      box.setPrefSize(side, side)
      box.setMaxSize(side, side)
      box.setMouseTransparent(true)
      box
    }

  def arrow(size: Double = 14): Node = icon("arrow_drop_down", size).getOrElse(new Region())

  /** A text in a style class. */
  def text(value: String, classes: String*): jfxc.Label =
    val made = new jfxc.Label(value)
    made.getStyleClass.setAll(("ember-ribbon-text" +: classes)*)
    made.setMnemonicParsing(false)
    made.setMouseTransparent(true)
    made

  /** A button of the ribbon: without Modena's class, so that only the ribbon's stylesheet draws it.
    */
  def button(classes: String*): FxRibbonButton = dressed(new FxRibbonButton(), classes*)

  def toggle(classes: String*): FxRibbonToggle = dressed(new FxRibbonToggle(), classes*)

  private def dressed[B <: jfxc.ButtonBase](button: B, classes: String*): B =
    button.getStyleClass.setAll(("ember-ribbon-button" +: classes)*)
    button.setMnemonicParsing(false)
    button.setFocusTraversable(false)
    button.setContentDisplay(jfxc.ContentDisplay.GRAPHIC_ONLY)
    button

  /** Icon over the label of one or two lines, with the arrow of a button that opens something. */
  def large(icon: Option[String], label: String, menu: Boolean): Node =
    val (first, second) = RibbonLabels.lines(label)
    val lines           = new VBox()
    lines.setAlignment(Pos.TOP_CENTER)
    def line(value: String, last: Boolean): Node =
      val shown = text(value, "ember-ribbon-large-label")
      if menu && last then
        val row = new HBox(shown, arrow())
        row.setAlignment(Pos.CENTER)
        HBox.setMargin(
          row.getChildren.get(1),
          new javafx.geometry.Insets(1 * unit, -4 * unit, 0, -2 * unit)
        )
        row
      else shown
    lines.getChildren.add(line(first, second.isEmpty))
    second.foreach(value => lines.getChildren.add(line(value, last = true)))
    val box = new VBox(3 * unit)
    box.setAlignment(Pos.TOP_CENTER)
    icon.flatMap(this.icon(_, 30)).foreach(box.getChildren.add(_))
    box.getChildren.add(lines)
    box.setMouseTransparent(true)
    box

  /** Icon beside the label. */
  def medium(icon: Option[String], label: String, menu: Boolean): Node =
    val box = new HBox(6 * unit)
    box.setAlignment(Pos.CENTER_LEFT)
    icon.flatMap(this.icon(_, 18)).foreach(box.getChildren.add(_))
    box.getChildren.add(text(label, "ember-ribbon-medium-label"))
    if menu then
      val shown = arrow()
      HBox.setMargin(shown, new javafx.geometry.Insets(0, -4 * unit, 0, -4 * unit))
      box.getChildren.add(shown)
    box.setMouseTransparent(true)
    box

  /** The icon alone, or the label's first letters where there is none.
    *
    * @param drawn
    *   the icon's size in pixels: 18 in the panel, 20 in the single line (12.3)
    */
  def small(icon: Option[String], label: String, menu: Boolean, drawn: Double = 18): Node =
    val shown = icon.flatMap(this.icon(_, drawn)).getOrElse(text(label.take(2)))
    if !menu then shown
    else
      val box = new HBox(shown, arrow())
      box.setAlignment(Pos.CENTER_LEFT)
      box.setMouseTransparent(true)
      box

  /** A style's preview: its own font, weight, slant and colour, at a size that fits the cell. */
  def sample(preview: Preview): Node =
    val made = new Text("AaBbCc")
    made.setFont(
      Font.font(
        preview.family.getOrElse(Font.getDefault.getFamily),
        if preview.bold then FontWeight.BOLD else FontWeight.NORMAL,
        if preview.italic then FontPosture.ITALIC else FontPosture.REGULAR,
        FxRibbonNodes.sampleSize(preview) * unit
      )
    )
    made.setFill(preview.color.fold(Color.web("#2c302d"))(FxRibbonNodes.colour))
    made.setMouseTransparent(true)
    made

  /** A patch of a colour. */
  def patch(rgb: Int, width: Double, height: Double): Rectangle =
    val made = new Rectangle(width * unit, height * unit, FxRibbonNodes.colour(rgb))
    made.setMouseTransparent(true)
    made

private[fxribbon] object FxRibbonNodes:

  val Mixed: PseudoClass    = PseudoClass.getPseudoClass("mixed")
  val Selected: PseudoClass = PseudoClass.getPseudoClass("selected")
  val Showing: PseudoClass  = PseudoClass.getPseudoClass("showing")

  /** A control that cannot be used now; not JavaFX's `disabled`, which would take the focus from
    * it.
    */
  val Unavailable: PseudoClass = PseudoClass.getPseudoClass("unavailable")

  /** A field whose text is being edited (9.3). */
  val Editing: PseudoClass = PseudoClass.getPseudoClass("editing")

  /** Whether a node is what its scene's keys go to, also while the window itself is not in front.
    */
  def hasFocus(node: Node): Boolean =
    node.getScene != null && (node.getScene.getFocusOwner eq node)

  /** Whether `node` is `parent` or stands in it. */
  def holds(parent: Node, node: Node): Boolean =
    Iterator.iterate(node)(_.getParent).takeWhile(_ != null).exists(_ eq parent)

  /** The measures are the design's at JavaFX's font of 12 px, the one of Windows; where the
    * platform's or the user's font is clearly larger, the ribbon grows with it.
    */
  lazy val unit: Double =
    val size = Font.getDefault.getSize
    if size < 14 then 1 else size / 12

  def colour(rgb: Int): Color =
    Color.rgb((rgb >> 16) & 0xff, (rgb >> 8) & 0xff, rgb & 0xff)

  /** The size a preview is written at, in pixels: the browser's rule. */
  def sampleSize(preview: Preview): Double =
    val body = 11 * 96 / 72.0
    val size = preview.size.getOrElse(body)
    math.max(12, math.min(17, 13.5 + (size - body) * 0.22))

  /** The stylesheet as an address a region can name: the file of the module, or with a larger font
    * a copy whose lengths have grown with it.
    */
  lazy val stylesheet: String =
    val file = getClass.getResource("ember-fx-ribbon.css")
    if unit == 1 then file.toExternalForm
    else
      val stream = file.openStream()
      val css    =
        try new String(stream.readAllBytes(), StandardCharsets.UTF_8)
        finally stream.close()
      val grown = """(-?\d+(?:\.\d+)?)px""".r
        .replaceAllIn(css, found => s"${found.group(1).toDouble * unit}px")
      "data:text/css;base64," + Base64.getEncoder.encodeToString(
        grown.getBytes(StandardCharsets.UTF_8)
      )

  /** Runs `run` when a button is pressed, told whether the keyboard did it. */
  def onAction(button: jfxc.ButtonBase)(run: Boolean => Unit): Unit =
    var pointer = false
    button.addEventFilter(MouseEvent.MOUSE_PRESSED, (_: MouseEvent) => pointer = true)
    // Released beside the button it ran nothing, and the next press may be a key's.
    button.addEventFilter(
      MouseEvent.MOUSE_RELEASED,
      (_: MouseEvent) => Platform.runLater(() => pointer = false)
    )
    button.setOnAction { (_: ActionEvent) =>
      val byKeys = !pointer
      pointer = false
      run(byKeys)
    }

  def grow(): Region =
    val made = new Region()
    HBox.setHgrow(made, Priority.ALWAYS)
    made

/** A control that may be unavailable and stays in the order of the arrow keys (D-RB10): it takes
  * the focus, says that it is disabled, and does nothing. A disabled node of JavaFX takes no focus.
  */
private[fxribbon] trait FxAvailable extends Node:

  private var open = true

  def available: Boolean = open

  def available_=(on: Boolean): Unit =
    if open != on then
      open = on
      pseudoClassStateChanged(FxRibbonNodes.Unavailable, !on)
      notifyAccessibleAttributeChanged(AccessibleAttribute.DISABLED)

private[fxribbon] final class FxRibbonButton extends jfxc.Button with FxAvailable:
  override def fire(): Unit = if available then super.fire()
  override def queryAccessibleAttribute(
      attribute: AccessibleAttribute,
      parameters: Object*
  ): Object =
    if attribute == AccessibleAttribute.DISABLED then java.lang.Boolean.valueOf(!available)
    else super.queryAccessibleAttribute(attribute, parameters*)

private[fxribbon] final class FxRibbonToggle extends jfxc.ToggleButton with FxAvailable:
  override def fire(): Unit = if available then super.fire()
  override def queryAccessibleAttribute(
      attribute: AccessibleAttribute,
      parameters: Object*
  ): Object =
    if attribute == AccessibleAttribute.DISABLED then java.lang.Boolean.valueOf(!available)
    else super.queryAccessibleAttribute(attribute, parameters*)

/** The text of a field or a stepper: no Modena class, so that the ribbon's stylesheet draws it. It
  * can be typed in only while it is edited (9.3), which a screen reader does not hear as read-only.
  */
private[fxribbon] final class FxRibbonInput extends jfxc.TextField with FxAvailable:
  getStyleClass.setAll("ember-ribbon-input")
  setFocusTraversable(false)
  setEditable(false)

  def edited: Boolean = isEditable

  def edited_=(on: Boolean): Unit =
    setEditable(on)
    pseudoClassStateChanged(FxRibbonNodes.Editing, on)

  override def queryAccessibleAttribute(
      attribute: AccessibleAttribute,
      parameters: Object*
  ): Object =
    attribute match
      case AccessibleAttribute.DISABLED => java.lang.Boolean.valueOf(!available)
      case AccessibleAttribute.EDITABLE => java.lang.Boolean.valueOf(available)
      case _                            => super.queryAccessibleAttribute(attribute, parameters*)

/** A region the ribbon's stylesheet draws: the ribbon itself, and the content of each of its
  * popups, whose scene is another. The stylesheet is the control's own, so that an application's
  * wins.
  */
private[fxribbon] class FxRibbonRoot extends VBox:
  getStyleClass.add("ember-ribbon")
  override def getUserAgentStylesheet: String = FxRibbonNodes.stylesheet
