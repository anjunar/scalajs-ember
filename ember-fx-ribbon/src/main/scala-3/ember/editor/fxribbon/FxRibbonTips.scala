package ember.editor.fxribbon

import ember.editor.ribbon.{Box, PopupPlacement}
import javafx.animation.PauseTransition
import javafx.scene.Node
import javafx.scene.input.{KeyCode, KeyEvent}
import javafx.scene.layout.{HBox, Pane, VBox}
import javafx.stage.{Popup, PopupWindow}
import javafx.util.Duration

/** The screen tips (docs/RIBBON-PLAN.md, 9.6): a control's name, its shortcut and a line of help,
  * after a rest of the pointer or of the keyboard's focus, at once when another was up a moment
  * before. They hold no control and go on Escape, on a key, or when the pointer leaves.
  */
private[fxribbon] final class FxRibbonHints(parts: FxRibbonParts):

  import FxRibbonNodes.unit

  private val timer                                = new PauseTransition()
  private var over: Option[Node]                   = None
  private var shown: Option[(Popup, FxRibbonRoot)] = None
  private var left                                 = 0L

  /** The control rests under the pointer, or has the keyboard's focus. */
  def rest(node: Node, anchor: Node, id: String, name: String): Unit =
    if !over.contains(node) then
      hide()
      over = Some(node)
      val soon = System.currentTimeMillis - left < FxRibbonHints.Again
      timer.setDuration(Duration.millis(if soon then 60 else FxRibbonHints.Rest))
      timer.setOnFinished(_ => show(anchor, id, name))
      timer.playFromStart()

  /** Whether a tip shows. */
  def isShowing: Boolean = shown.isDefined

  /** What the tip that shows says: the name, the shortcut, the help. */
  def texts: Vector[String] =
    shown.toVector.flatMap((_, shell) => FxRibbonHints.textsOf(shell))

  private def show(anchor: Node, id: String, name: String): Unit =
    val scene = anchor.getScene
    if scene != null && scene.getWindow != null && scene.getWindow.isShowing &&
      !parts.popups.isOpen
    then
      val words = parts.model.words
      val head  =
        new HBox(12 * unit, parts.make.text(name, "ember-ribbon-hint-name"), FxRibbonNodes.grow())
      words
        .shortcut(id)
        .foreach(keys => head.getChildren.add(parts.make.text(keys, "ember-ribbon-hint-keys")))
      val box = new VBox(5 * unit, head)
      words
        .tip(id)
        .orElse(words.tip(id.takeWhile(_ != ':')))
        .foreach { text =>
          val line = parts.make.text(text, "ember-ribbon-hint-text")
          line.setWrapText(true)
          line.setMaxWidth(224 * unit)
          box.getChildren.add(line)
        }
      // Not a JavaFX tooltip: one look with the ribbon's other popups, and the keyboard gets it too.
      // Made anew each time, for JavaFX forgets the styles of a popup that closed.
      val shell = new FxRibbonRoot
      shell.getStyleClass.addAll("ember-ribbon-popup", "ember-ribbon-hint")
      shell.setMouseTransparent(true)
      shell.getChildren.add(box)
      val popup = new Popup()
      popup.setAutoHide(false)
      popup.setAutoFix(false)
      popup.setHideOnEscape(false)
      popup.setAnchorLocation(PopupWindow.AnchorLocation.CONTENT_TOP_LEFT)
      popup.getContent.add(shell)
      FxRibbonPopups.dress(popup, anchor)
      shell.applyCss()
      val width  = math.ceil(shell.prefWidth(-1))
      val height = math.ceil(shell.prefHeight(width))
      val bounds = anchor.localToScreen(anchor.getLayoutBounds)
      val at     = Box(bounds.getMinX, bounds.getMinY, bounds.getWidth, bounds.getHeight)
      val placed = PopupPlacement.place(at, width, height, FxRibbonPopups.screenOf(at))
      popup.show(anchor, placed.x, placed.y)
      shown = Some(popup -> shell)

  /** Takes the tip away, and one that waits. */
  def hide(): Unit =
    timer.stop()
    over = None
    shown.foreach { (popup, _) =>
      shown = None
      left = System.currentTimeMillis
      popup.hide()
    }

private[fxribbon] object FxRibbonHints:

  /** How long the pointer rests before a tip shows, in milliseconds. */
  val Rest = 600.0

  /** How long after one tip the next shows at once. */
  val Again = 400L

  private def textsOf(node: Node): Vector[String] = node match
    case label: javafx.scene.control.Label => Vector(label.getText)
    case parent: javafx.scene.Parent       =>
      val children = parent.getChildrenUnmodifiable
      Vector.tabulate(children.size)(children.get).flatMap(textsOf)
    case _ => Vector.empty

/** The key tips over the controls (9.5): drawn where the state says, over the lower edge of what
  * they name; a screen reader does not read them.
  */
private[fxribbon] final class FxRibbonKeyTips(parts: FxRibbonParts, layer: Pane):

  import FxRibbonNodes.unit

  private var drawn = Vector.empty[String]

  /** The tips shown, in the order of their controls. */
  def shown: Vector[String] = drawn

  /** Draws the tips of `targets`: what each names, where it lies, and whether it can be used. */
  def show(targets: Vector[(String, Node, FxTipPlace, Boolean)]): Unit =
    val labels = targets.map { (tip, _, _, enabled) =>
      val made = parts.make.text(tip, "ember-ribbon-tip")
      made.setManaged(false)
      if !enabled then made.setOpacity(0.45)
      made
    }
    drawn = targets.map(_._1)
    layer.getChildren.setAll(labels*)
    layer.applyCss()
    targets.zip(labels).foreach { case ((_, node, place, _), label) =>
      label.autosize()
      val width  = label.getWidth
      val height = label.getHeight
      val box    = layer.sceneToLocal(node.localToScene(node.getLayoutBounds))
      val (x, y) = place match
        case FxTipPlace.Centre =>
          (box.getMinX + (box.getWidth - width) / 2, box.getMaxY + 7 * unit - height)
        case FxTipPlace.Start    => (box.getMinX, box.getMaxY + unit - height)
        case FxTipPlace.Launcher => (box.getMinX - unit - width, box.getMinY + unit)
        case FxTipPlace.Corner   =>
          (box.getMaxX + 4 * unit - width, box.getMaxY + 3 * unit - height)
      label.relocate(math.max(0, math.round(x).toDouble), math.round(y).toDouble)
    }

  def hide(): Unit =
    if drawn.nonEmpty then
      drawn = Vector.empty
      layer.getChildren.clear()

/** The left `Alt` pressed and released alone (9.2), told from its other uses: `AltGr`, which
  * arrives with `Ctrl` or as a key of its own, `Alt+Shift`, which switches the keyboard layout,
  * `Alt+Tab`, whose release another window gets, and a character typed by its number on the number
  * pad.
  */
private[fxribbon] final class FxAltTap:

  private var down = false

  private def alone(event: KeyEvent): Boolean =
    !event.isControlDown && !event.isShiftDown && !event.isMetaDown

  /** Hears a key; answers whether it ends a tap of `Alt`. */
  def hear(event: KeyEvent): Boolean =
    if event.getEventType == KeyEvent.KEY_PRESSED then
      // Held, the key repeats.
      down = event.getCode == KeyCode.ALT && alone(event)
      false
    else if event.getEventType == KeyEvent.KEY_RELEASED then
      val tapped = down && event.getCode == KeyCode.ALT && alone(event)
      down = false
      tapped
    else false

  /** Something else happened: the pointer was pressed, or the window lost the focus. */
  def cancel(): Unit = down = false
