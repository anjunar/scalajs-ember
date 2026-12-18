package ember.editor.browserhandles

import ember.editor.browser.Shortcut
import ember.editor.core.*
import ember.editor.handles.*
import ember.editor.image.ImageNode
import org.scalajs.dom

/** A selected picture's handles in the browser (WL11): its frame, eight handles and a rotate handle
  * over it, or in crop mode the crop handles and the whole picture faintly around it; dragging a
  * handle shows the new frame as a dashed outline, and letting go makes the edit. A floating
  * picture is dragged by itself over the pages. The keys of [[HandleKeys]] do the same.
  */
private[browserhandles] final class PictureHandles(layer: HandleLayer):

  import HandleLayer.{Accent, Size}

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
      ghost: dom.HTMLElement,
      var moved: Boolean = false
  )

  private var dragging = Option.empty[Drag]
  private var drawn    = Option.empty[dom.HTMLElement]
  private var shownAt  = Option.empty[(Double, Double)]

  /** The picture the selection names. */
  def selected: Option[ImageNode] = layer.pictures.selected

  /** The middle of the selected picture's frame on the screen. */
  def center: Option[(Double, Double)] = shownAt

  /** The picture an element of the surface shows, if it is one. */
  def pictureAt(target: dom.EventTarget): Option[NodeId] = target match
    case image: dom.html.Image =>
      layer.nodeOf(image).map(_._1).filter(id => layer.pictures.picture(id).isDefined)
    case _ => None

  private def imageOf(id: NodeId): Option[dom.html.Image] =
    layer.elementsOf(id).headOption.flatMap {
      case image: dom.html.Image => Some(image)
      case host => Option(host.querySelector("img")).collect { case image: dom.html.Image => image }
    }

  /** How large a picture's bytes are, where the browser loaded them. */
  def naturalSize(id: NodeId): Option[(Int, Int)] =
    imageOf(id).filter(_.naturalWidth > 0).map(image => (image.naturalWidth, image.naturalHeight))

  // The picture's frame, and the middle of its box on the screen: from the element's box, which is
  // the whole picture turned about the box's middle (Pictures.presentation).
  private def placed(image: ImageNode): Option[(PictureFrame, Double, Double)] =
    imageOf(image.id).map { element =>
      val zoom  = layer.zoom
      val box   = element.getBoundingClientRect()
      val frame = PictureFrame
        .of(image)
        .getOrElse(
          PictureFrame.of(image, element.offsetWidth.toDouble, element.offsetHeight.toDouble)
        )
      val (wx, wy, ww, wh) = frame.whole
      val (ox, oy) = frame.turnedOut(wx + ww / 2 - frame.width / 2, wy + wh / 2 - frame.height / 2)
      (frame, (box.left + box.right) / 2 - ox * zoom, (box.top + box.bottom) / 2 - oy * zoom)
    }

  private def floating(id: NodeId): Boolean = layer.page.isDefined && layer.pictures.floats(id)

  // ---------------------------------------------------------------------------------------------
  // Drawing
  // ---------------------------------------------------------------------------------------------

  /** Draws the frame of the selected picture, or takes it away. */
  def draw(): Unit =
    if dragging.isEmpty then
      drawn.foreach(old => if old.parentNode != null then old.parentNode.removeChild(old))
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
        box.setAttribute("data-ember-picture-frame", image.id.value)
        box.setAttribute("role", "group")
        box.setAttribute("aria-label", s"${layer.text("picture-frame")}: ${image.alt}")
        box.setAttribute(
          "aria-description",
          layer.text(if mode == HandleMode.Crop then "crop-keys" else "picture-keys")
        )
        if mode == HandleMode.Crop then box.appendChild(whole(frame))
        Handle.all.foreach(handle => box.appendChild(grip(image.id, frame, handle, mode)))
        if mode == HandleMode.Resize then box.appendChild(rotator(image.id))
        layer.root.appendChild(box)
        drawn = Some(box)
        shownAt = Some((centerX, centerY))

  // A box of `frame` about the client point `(x, y)`, turned with it.
  private def outline(frame: PictureFrame, x: Double, y: Double, dashed: Boolean): dom.HTMLElement =
    val zoom = layer.zoom
    val box  = layer.element()
    box.style.position = "fixed"
    box.style.boxSizing = "border-box"
    box.style.left = s"${x - frame.width * zoom / 2}px"
    box.style.top = s"${y - frame.height * zoom / 2}px"
    box.style.width = s"${frame.width * zoom}px"
    box.style.height = s"${frame.height * zoom}px"
    box.style.border = s"1px ${if dashed then "dashed" else "solid"} $Accent"
    box.style.transform = s"rotate(${frame.degrees}deg)"
    box.style.pointerEvents = "none"
    box

  // The whole picture around a cropped one, faintly: what crop mode can bring back.
  private def whole(frame: PictureFrame): dom.HTMLElement =
    val zoom         = layer.zoom
    val (x, y, w, h) = frame.whole
    val part         = layer.element()
    part.setAttribute("data-ember-picture-whole", "")
    part.style.position = "absolute"
    part.style.left = s"${x * zoom - 1}px"
    part.style.top = s"${y * zoom - 1}px"
    part.style.width = s"${w * zoom}px"
    part.style.height = s"${h * zoom}px"
    part.style.border = s"1px dashed $Accent"
    part.style.opacity = "0.6"
    part.style.pointerEvents = "none"
    part

  private def grip(
      id: NodeId,
      frame: PictureFrame,
      handle: Handle,
      mode: HandleMode
  ): dom.HTMLElement =
    val knob   = layer.element()
    val crop   = mode == HandleMode.Crop
    val size   = if crop then Size + 3 else Size
    val across = (handle.across + 1) * 50
    val down   = (handle.down + 1) * 50
    knob.setAttribute("data-ember-handle", s"${if crop then "crop" else "resize"}-${handle.key}")
    knob.setAttribute("role", "button")
    knob.setAttribute("tabindex", "-1")
    knob.setAttribute(
      "aria-label",
      layer.text(s"${if crop then "crop" else "handle"}.${handle.key}")
    )
    knob.title = layer.text(s"${if crop then "crop" else "handle"}.${handle.key}")
    knob.style.position = "absolute"
    knob.style.left = s"calc($across% - ${size / 2}px)"
    knob.style.top = s"calc($down% - ${size / 2}px)"
    knob.style.width = s"${size}px"
    knob.style.height = s"${size}px"
    knob.style.boxSizing = "border-box"
    knob.style.pointerEvents = "auto"
    knob.style.cursor = HandleLayer.cursors(handle.direction(frame.degrees))
    if crop then
      knob.style.background = "#000"
      knob.style.border = "2px solid #fff"
    else
      knob.style.background = "#fff"
      knob.style.border = s"1px solid $Accent"
    layer.listen[dom.MouseEvent](knob, "mousedown", capture = false) { event =>
      if event.button == 0 then
        event.preventDefault()
        event.stopPropagation()
        begin(id, if crop then Grip.Crop(handle) else Grip.Resize(handle), event)
    }
    knob

  private def rotator(id: NodeId): dom.HTMLElement =
    val knob = layer.element()
    knob.setAttribute("data-ember-handle", "rotate")
    knob.setAttribute("role", "button")
    knob.setAttribute("tabindex", "-1")
    knob.setAttribute("aria-label", layer.text("handle.rotate"))
    knob.title = layer.text("handle.rotate")
    knob.style.position = "absolute"
    knob.style.left = s"calc(50% - ${PictureHandles.Knob / 2}px)"
    knob.style.top = s"${-PictureHandles.Above - PictureHandles.Knob / 2}px"
    knob.style.width = s"${PictureHandles.Knob}px"
    knob.style.height = s"${PictureHandles.Knob}px"
    knob.style.borderRadius = "50%"
    knob.style.boxSizing = "border-box"
    knob.style.background = "#fff"
    knob.style.border = s"1px solid $Accent"
    knob.style.pointerEvents = "auto"
    knob.style.cursor = "grab"
    layer.listen[dom.MouseEvent](knob, "mousedown", capture = false) { event =>
      if event.button == 0 then
        event.preventDefault()
        event.stopPropagation()
        begin(id, Grip.Turn, event)
    }
    knob

  // ---------------------------------------------------------------------------------------------
  // The pointer
  // ---------------------------------------------------------------------------------------------

  private def begin(id: NodeId, grip: Grip, event: dom.MouseEvent): Unit =
    for
      image                     <- layer.pictures.picture(id)
      (frame, centerX, centerY) <- placed(image)
    do
      val ghost = outline(frame, centerX, centerY, dashed = true)
      ghost.setAttribute("data-ember-picture-ghost", "")
      ghost.style.display = "none"
      layer.root.appendChild(ghost)
      dragging = Some(Drag(id, grip, frame, event.clientX, event.clientY, centerX, centerY, ghost))

  // What the drag makes of the frame so far, and where its middle stands on the screen.
  private def preview(
      drag: Drag,
      event: dom.MouseEvent
  ): (PictureFrame, Double, Double, Double, Double) =
    val zoom                       = layer.zoom
    val dx                         = (event.clientX - drag.startX) / zoom
    val dy                         = (event.clientY - drag.startY) / zoom
    def about(change: FrameChange) =
      val cx = change.shiftX + (change.frame.width - drag.start.width) / 2
      val cy = change.shiftY + (change.frame.height - drag.start.height) / 2
      (
        change.frame,
        drag.centerX + cx * zoom,
        drag.centerY + cy * zoom,
        change.shiftX,
        change.shiftY
      )
    drag.grip match
      case Grip.Resize(handle) =>
        val (lx, ly) = drag.start.local(dx, dy)
        about(drag.start.resized(handle, lx, ly, keepRatio = handle.corner && !event.shiftKey))
      case Grip.Crop(handle) =>
        val (lx, ly) = drag.start.local(dx, dy)
        about(drag.start.cropped(handle, lx, ly))
      case Grip.Turn =>
        val turned = drag.start.turnedTowards(
          event.clientX - drag.centerX,
          event.clientY - drag.centerY,
          steps = event.shiftKey
        )
        (turned, drag.centerX, drag.centerY, 0, 0)
      case Grip.Move =>
        (drag.start, drag.centerX + dx * zoom, drag.centerY + dy * zoom, dx, dy)

  layer.listen[dom.MouseEvent](layer.owner, "mousemove", capture = true) { event =>
    dragging.foreach { drag =>
      event.preventDefault()
      if math.abs(event.clientX - drag.startX) + math.abs(event.clientY - drag.startY) >= 3 then
        drag.moved = true
      if drag.moved then
        val (frame, x, y, _, _) = preview(drag, event)
        val zoom                = layer.zoom
        drag.ghost.style.display = ""
        drag.ghost.style.left = s"${x - frame.width * zoom / 2}px"
        drag.ghost.style.top = s"${y - frame.height * zoom / 2}px"
        drag.ghost.style.width = s"${frame.width * zoom}px"
        drag.ghost.style.height = s"${frame.height * zoom}px"
        drag.ghost.style.transform = s"rotate(${frame.degrees}deg)"
    }
  }

  layer.listen[dom.MouseEvent](layer.owner, "mouseup", capture = true) { event =>
    dragging.foreach { drag =>
      event.preventDefault()
      dragging = None
      if drag.ghost.parentNode != null then drag.ghost.parentNode.removeChild(drag.ghost)
      if drag.moved then finish(drag, event)
      layer.redraw()
    }
  }

  private def finish(drag: Drag, event: dom.MouseEvent): Unit =
    val (frame, _, _, shiftX, shiftY) = preview(drag, event)
    drag.grip match
      case Grip.Move =>
        for
          page <- layer.page
          at   <- (0 until page.pageCount).find(index =>
            page.pageElement(index).exists { element =>
              val box = element.getBoundingClientRect()
              event.clientX >= box.left && event.clientX < box.right &&
              event.clientY >= box.top && event.clientY < box.bottom
            }
          )
          element <- page.pageElement(at)
        do
          val zoom = layer.zoom
          val box  = element.getBoundingClientRect()
          val left = drag.centerX - drag.start.width * zoom / 2 + (event.clientX - drag.startX)
          val top  = drag.centerY - drag.start.height * zoom / 2 + (event.clientY - drag.startY)
          layer.told(
            layer.pictures
              .drop(drag.id, page.layout, at, (left - box.left) / zoom, (top - box.top) / zoom)
          )
      case grip =>
        if frame != drag.start then
          val label = grip match
            case Grip.Crop(_) => "picture-crop"
            case Grip.Turn    => "picture-rotate"
            case _            => "picture-resize"
          layer.told(layer.pictures.frame(drag.id, FrameChange(frame, shiftX, shiftY), label))

  // A click on a picture selects it; a floating one is dragged by itself.
  layer.listen[dom.MouseEvent](layer.surface, "mousedown", capture = true) { event =>
    if event.button == 0 && !event.shiftKey && layer.available then
      pictureAt(event.target).filter(floating).foreach { id =>
        event.preventDefault()
        layer.selectNode(id)
        begin(id, Grip.Move, event)
      }
  }

  layer.listen[dom.MouseEvent](layer.surface, "click", capture = false) { event =>
    if event.button == 0 && !event.shiftKey && layer.available then
      pictureAt(event.target).foreach(id =>
        if !selected.exists(_.id == id) then layer.selectNode(id)
      )
  }

  // ---------------------------------------------------------------------------------------------
  // The keys
  // ---------------------------------------------------------------------------------------------

  /** Does what a key does to the selected picture; answers whether it did anything. */
  def key(event: dom.KeyboardEvent): Boolean =
    selected.filter(_ => dragging.isEmpty) match
      case None        => false
      case Some(image) =>
        val id = image.id
        HandleKeys.gesture(Shortcut.of(event).chord, layer.state.modeOf(id), floating(id)) match
          case None          => false
          case Some(gesture) =>
            run(image, gesture)
            true

  private def run(image: ImageNode, gesture: Gesture): Unit =
    val id    = image.id
    val frame = placed(image).map(_._1).orElse(PictureFrame.of(image))
    gesture match
      case Gesture.EndCrop => layer.state.crop(None)
      case Gesture.Leave   =>
        layer.told(layer.pictures.leave(id))
        layer.writeSelection()
      case Gesture.Turn(by)     => layer.told(layer.pictures.turnBy(id, by))
      case Gesture.Move(dx, dy) =>
        layer.page.foreach(page => layer.told(layer.pictures.nudge(id, page.layout, dx, dy)))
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
    dragging.foreach(drag =>
      if drag.ghost.parentNode != null then drag.ghost.parentNode.removeChild(drag.ghost)
    )
    dragging = None
    drawn.foreach(old => if old.parentNode != null then old.parentNode.removeChild(old))
    drawn = None

private[browserhandles] object PictureHandles:

  /** The rotate handle's size, and how far above the frame it stands, in pixels. */
  val Knob: Double  = 12
  val Above: Double = 20
