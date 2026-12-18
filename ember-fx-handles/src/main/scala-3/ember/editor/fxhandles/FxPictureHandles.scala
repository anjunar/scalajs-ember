package ember.editor.fxhandles

import ember.editor.core.*
import ember.editor.handles.*
import ember.editor.image.ImageNode
import ember.editor.input.KeyChord
import javafx.scene.{Cursor, Group, Node}
import javafx.scene.input.{MouseButton, MouseEvent}
import javafx.scene.paint.Color
import javafx.scene.shape.{Circle, Line, Rectangle}
import javafx.scene.transform.Rotate

/** A selected picture's handles on JavaFX (WL11), the twin of the browser's: its frame, eight
  * handles and a rotate handle over it, or in crop mode the crop handles and the whole picture
  * faintly around it; dragging a handle shows the new frame dashed, and letting go makes the edit.
  * A floating picture is dragged by itself over the pages. The keys of [[HandleKeys]] do the same.
  *
  * Everything is in the content's coordinates, which the zoom scales as a whole: a pointer's move
  * is a move in the document's pixels.
  */
private[fxhandles] final class FxPictureHandles(layer: FxHandleLayer):

  import FxHandles.{Accent, Size}

  private enum Grip:
    case Resize(handle: Handle)
    case Crop(handle: Handle)
    case Turn
    case Move

  private final case class Drag(
      id: NodeId,
      grip: Grip,
      start: PictureFrame,
      startX: Double,
      startY: Double,
      centerX: Double,
      centerY: Double,
      var moved: Boolean = false
  )

  private var dragging = Option.empty[Drag]
  private var drawn    = Option.empty[Node]
  private var ghost    = Option.empty[Node]
  private var shownAt  = Option.empty[(PictureFrame, Double, Double, HandleMode)]

  /** The picture the selection names. */
  def selected: Option[ImageNode] = layer.pictures.selected

  /** The middle of the selected picture's frame, in the content's coordinates. */
  def center: Option[(Double, Double)] = shownAt.map((_, x, y, _) => (x, y))

  /** The picture at a point of the content, in its line or floating. */
  def pictureAt(x: Double, y: Double): Option[NodeId] =
    layer.view.positions
      .atomAt(x, y)
      .filter(id => layer.pictures.picture(id).isDefined)

  /** How large a picture's bytes are, where they are loaded. */
  def naturalSize(id: NodeId): Option[(Int, Int)] =
    for
      image  <- layer.pictures.picture(id)
      loaded <- layer.view.options.images(image.src.value)
      if loaded.getProgress >= 1.0 && loaded.getWidth > 0
    yield (loaded.getWidth.round.toInt, loaded.getHeight.round.toInt)

  // The picture's frame and the middle of its box: the box stands in the middle of what the picture
  // takes (FxPicture), turned about it.
  private def placed(image: ImageNode): Option[(PictureFrame, Double, Double)] =
    layer.view.positions.atomBoundsOf(image.id).headOption.map { bounds =>
      val frame = PictureFrame
        .of(image)
        .getOrElse(PictureFrame.of(image, bounds.getWidth, bounds.getHeight))
      (frame, bounds.getCenterX, bounds.getCenterY)
    }

  private def floating(id: NodeId): Boolean = layer.column.isDefined && layer.pictures.floats(id)

  // ---------------------------------------------------------------------------------------------
  // Drawing
  // ---------------------------------------------------------------------------------------------

  /** Draws the frame of the selected picture, or takes it away. */
  def draw(): Unit =
    if dragging.isEmpty then
      drawn.foreach(layer.group.getChildren.remove)
      drawn = None
      shownAt = None
      val picked = selected.filter(_ => layer.available)
      if layer.state.cropping.exists(id => !picked.exists(_.id == id)) then layer.state.crop(None)
      for
        image                     <- picked
        (frame, centerX, centerY) <- placed(image)
      do
        val mode = layer.state.modeOf(image.id)
        val box  = outline(frame, centerX, centerY, dashed = false)
        box.setId(s"ember-picture-frame-${image.id.value}")
        box.setAccessibleText(s"${layer.text("picture-frame")}: ${image.alt}")
        box.setAccessibleHelp(
          layer.text(if mode == HandleMode.Crop then "crop-keys" else "picture-keys")
        )
        if mode == HandleMode.Crop then box.getChildren.add(whole(frame))
        Handle.all.foreach(handle => box.getChildren.add(knob(frame, handle, mode)))
        if mode == HandleMode.Resize then
          val stem = new Line(frame.width / 2, 0, frame.width / 2, -FxPictureHandles.Above)
          stem.setStroke(Accent)
          val turn = new Circle(frame.width / 2, -FxPictureHandles.Above, FxPictureHandles.Knob / 2)
          turn.setFill(Color.WHITE)
          turn.setStroke(Accent)
          turn.setId("ember-handle-rotate")
          turn.setAccessibleText(layer.text("handle.rotate"))
          box.getChildren.addAll(stem, turn)
        layer.group.getChildren.add(box)
        drawn = Some(box)
        shownAt = Some((frame, centerX, centerY, mode))

  // A group of `frame`'s box in its own coordinates, placed with its middle at `(x, y)` and turned
  // about it.
  private def outline(frame: PictureFrame, x: Double, y: Double, dashed: Boolean): Group =
    val edge = new Rectangle(0, 0, frame.width, frame.height)
    edge.setFill(Color.TRANSPARENT)
    edge.setStroke(Accent)
    if dashed then edge.getStrokeDashArray.addAll(4.0, 3.0)
    val box = new Group(edge)
    box.setLayoutX(x - frame.width / 2)
    box.setLayoutY(y - frame.height / 2)
    box.getTransforms.add(new Rotate(frame.degrees, frame.width / 2, frame.height / 2))
    box

  private def whole(frame: PictureFrame): Node =
    val (x, y, w, h) = frame.whole
    val part         = new Rectangle(x, y, w, h)
    part.setFill(Color.TRANSPARENT)
    part.setStroke(Accent)
    part.setOpacity(0.6)
    part.getStrokeDashArray.addAll(4.0, 3.0)
    part.setId("ember-picture-whole")
    part

  // Where a handle stands in the box's own coordinates.
  private def spot(frame: PictureFrame, handle: Handle): (Double, Double) =
    ((handle.across + 1) * frame.width / 2, (handle.down + 1) * frame.height / 2)

  private def knob(frame: PictureFrame, handle: Handle, mode: HandleMode): Node =
    val crop   = mode == HandleMode.Crop
    val size   = if crop then Size + 3 else Size
    val (x, y) = spot(frame, handle)
    val shape  = new Rectangle(x - size / 2, y - size / 2, size, size)
    if crop then
      shape.setFill(Color.BLACK)
      shape.setStroke(Color.WHITE)
      shape.setStrokeWidth(2)
    else
      shape.setFill(Color.WHITE)
      shape.setStroke(Accent)
    shape.setId(s"ember-handle-${if crop then "crop" else "resize"}-${handle.key}")
    shape.setAccessibleText(layer.text(s"${if crop then "crop" else "handle"}.${handle.key}"))
    shape

  // ---------------------------------------------------------------------------------------------
  // Under the pointer
  // ---------------------------------------------------------------------------------------------

  // A point of the content in the shown frame's own coordinates.
  private def inFrame(x: Double, y: Double): Option[(Double, Double)] =
    shownAt.map { (frame, cx, cy, _) =>
      val radians  = math.toRadians(frame.degrees)
      val (dx, dy) = (x - cx, y - cy)
      val lx       = dx * math.cos(radians) + dy * math.sin(radians)
      val ly       = -dx * math.sin(radians) + dy * math.cos(radians)
      (lx + frame.width / 2, ly + frame.height / 2)
    }

  // The handle of the shown frame under a point of the content.
  private def gripAt(x: Double, y: Double): Option[Grip] =
    for
      (frame, _, _, mode) <- shownAt
      (lx, ly)            <- inFrame(x, y)
      found               <- {
        val reach                        = Size / 2 + 3
        def near(px: Double, py: Double) = math.abs(lx - px) <= reach && math.abs(ly - py) <= reach
        Handle.all
          .find(handle => near.tupled(spot(frame, handle)))
          .map(handle => if mode == HandleMode.Crop then Grip.Crop(handle) else Grip.Resize(handle))
          .orElse(
            Option
              .when(mode == HandleMode.Resize && near(frame.width / 2, -FxPictureHandles.Above))(
                Grip.Turn
              )
          )
      }
    yield found

  private def cursorOf(grip: Grip): Cursor = grip match
    case Grip.Resize(handle) => FxHandles.cursors(handle.direction(shownAt.fold(0.0)(_._1.degrees)))
    case Grip.Crop(handle)   => FxHandles.cursors(handle.direction(shownAt.fold(0.0)(_._1.degrees)))
    case Grip.Turn           => Cursor.OPEN_HAND
    case Grip.Move           => Cursor.MOVE

  /** The pointer over a handle or a floating picture at a point of the content. */
  def cursorAt(x: Double, y: Double): Option[Cursor] =
    if dragging.isDefined then None
    else
      gripAt(x, y)
        .orElse(pictureAt(x, y).filter(floating).map(_ => Grip.Move))
        .map(cursorOf)

  layer.filter(layer.content, MouseEvent.MOUSE_PRESSED) { event =>
    if event.getButton == MouseButton.PRIMARY && dragging.isEmpty && layer.available then
      val at = layer.local(event)
      gripAt(at.getX, at.getY) match
        case Some(grip) =>
          event.consume()
          selected.foreach(image => begin(image.id, grip, at.getX, at.getY))
        case None =>
          if !event.isShiftDown then
            pictureAt(at.getX, at.getY).filter(floating).foreach { id =>
              event.consume()
              layer.selectNode(id)
              begin(id, Grip.Move, at.getX, at.getY)
            }
  }

  // A click on a picture selects it, as in Word: by itself the editor's press puts the caret beside it.
  layer.handler(layer.content, MouseEvent.MOUSE_CLICKED) { event =>
    if event.getButton == MouseButton.PRIMARY && event.isStillSincePress && !event.isShiftDown &&
      layer.available
    then
      val at = layer.local(event)
      pictureAt(at.getX, at.getY)
        .filter(id => !selected.exists(_.id == id))
        .foreach(layer.selectNode)
  }

  private def begin(id: NodeId, grip: Grip, x: Double, y: Double): Unit =
    for
      image                     <- layer.pictures.picture(id)
      (frame, centerX, centerY) <- placed(image)
    do dragging = Some(Drag(id, grip, frame, x, y, centerX, centerY))
    layer.content.requestFocus()

  // What the drag makes of the frame so far, its middle, and the shift of its place.
  private def preview(drag: Drag, x: Double, y: Double, shift: Boolean) =
    val dx                         = x - drag.startX
    val dy                         = y - drag.startY
    def about(change: FrameChange) =
      val cx = change.shiftX + (change.frame.width - drag.start.width) / 2
      val cy = change.shiftY + (change.frame.height - drag.start.height) / 2
      (change.frame, drag.centerX + cx, drag.centerY + cy, change.shiftX, change.shiftY)
    drag.grip match
      case Grip.Resize(handle) =>
        val (lx, ly) = drag.start.local(dx, dy)
        about(drag.start.resized(handle, lx, ly, keepRatio = handle.corner && !shift))
      case Grip.Crop(handle) =>
        val (lx, ly) = drag.start.local(dx, dy)
        about(drag.start.cropped(handle, lx, ly))
      case Grip.Turn =>
        (
          drag.start.turnedTowards(x - drag.centerX, y - drag.centerY, steps = shift),
          drag.centerX,
          drag.centerY,
          0.0,
          0.0
        )
      case Grip.Move =>
        (drag.start, drag.centerX + dx, drag.centerY + dy, dx, dy)

  layer.filter(layer.content, MouseEvent.MOUSE_DRAGGED) { event =>
    dragging.foreach { drag =>
      event.consume()
      val at = layer.local(event)
      if math.abs(at.getX - drag.startX) + math.abs(at.getY - drag.startY) >= 3 then
        drag.moved = true
      if drag.moved then
        val (frame, x, y, _, _) = preview(drag, at.getX, at.getY, event.isShiftDown)
        ghost.foreach(layer.group.getChildren.remove)
        val shape = outline(frame, x, y, dashed = true)
        shape.setId("ember-picture-ghost")
        layer.group.getChildren.add(shape)
        ghost = Some(shape)
    }
  }

  layer.filter(layer.content, MouseEvent.MOUSE_RELEASED) { event =>
    dragging.foreach { drag =>
      event.consume()
      dragging = None
      ghost.foreach(layer.group.getChildren.remove)
      ghost = None
      if drag.moved then
        val at = layer.local(event)
        finish(drag, at.getX, at.getY, event.isShiftDown)
      layer.redraw()
    }
  }

  private def finish(drag: Drag, x: Double, y: Double, shift: Boolean): Unit =
    val (frame, _, _, shiftX, shiftY) = preview(drag, x, y, shift)
    drag.grip match
      case Grip.Move =>
        for
          column <- layer.column
          if column.pageCount > 0
        do
          // The page under the pointer, and the picture's corner on it, in the page's pixels.
          val pane    = column.pane
          val pointer = pane.sceneToLocal(layer.content.localToScene(x, y))
          val index   = column.pageIndexAt(pointer.getY)
          val page    = column.page(index)
          val corner  = pane.sceneToLocal(
            layer.content.localToScene(
              drag.centerX - drag.start.width / 2 + shiftX,
              drag.centerY - drag.start.height / 2 + shiftY
            )
          )
          layer.told(
            layer.pictures.drop(
              drag.id,
              column.layout,
              index,
              corner.getX - page.getLayoutX,
              corner.getY - page.getLayoutY
            )
          )
      case grip =>
        if frame != drag.start then
          val label = grip match
            case Grip.Crop(_) => "picture-crop"
            case Grip.Turn    => "picture-rotate"
            case _            => "picture-resize"
          layer.told(layer.pictures.frame(drag.id, FrameChange(frame, shiftX, shiftY), label))

  // ---------------------------------------------------------------------------------------------
  // The keys
  // ---------------------------------------------------------------------------------------------

  /** Does what a key does to the selected picture; answers whether it did anything. */
  def key(chord: KeyChord): Boolean =
    selected.filter(_ => dragging.isEmpty) match
      case None        => false
      case Some(image) =>
        val id = image.id
        HandleKeys.gesture(chord, layer.state.modeOf(id), floating(id)) match
          case None          => false
          case Some(gesture) =>
            run(image, gesture)
            true

  private def run(image: ImageNode, gesture: Gesture): Unit =
    val id    = image.id
    val frame = placed(image).map(_._1).orElse(PictureFrame.of(image))
    gesture match
      case Gesture.EndCrop      => layer.state.crop(None)
      case Gesture.Leave        => layer.told(layer.pictures.leave(id))
      case Gesture.Turn(by)     => layer.told(layer.pictures.turnBy(id, by))
      case Gesture.Move(dx, dy) =>
        layer.column.foreach(column => layer.told(layer.pictures.nudge(id, column.layout, dx, dy)))
      case Gesture.Resize(handle, dx, dy, keep) =>
        frame.foreach(frame =>
          layer.told(
            layer.pictures.frame(id, frame.resized(handle, dx, dy, keep), "picture-resize")
          )
        )
      case Gesture.Crop(handle, dx, dy) =>
        frame.foreach(frame =>
          layer.told(layer.pictures.frame(id, frame.cropped(handle, dx, dy), "picture-crop"))
        )

  def dispose(): Unit =
    ghost.foreach(layer.group.getChildren.remove)
    ghost = None
    dragging = None
    drawn.foreach(layer.group.getChildren.remove)
    drawn = None

private[fxhandles] object FxPictureHandles:

  /** The rotate handle's size, and how far above the frame it stands, in pixels. */
  val Knob: Double  = 12
  val Above: Double = 20
