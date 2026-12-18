package ember.editor.handles

import ember.editor.core.*
import ember.editor.document.{PictureCrop, PictureRotation, Pictures}
import ember.editor.image.{ImageNode, PositivePixels}

/** A picture as its handles see it (WL11): the box it takes before it is turned, in the document's
  * pixels, how far it is turned clockwise, and what of it is cropped away. The box is what the
  * picture shows: a cropped picture's box is the part that is left (D-WL263).
  *
  * The gestures are pure: each gives a new frame and how far the box's top start corner moves, so
  * that a floating picture stays put on the side that was not dragged. Lengths are the document's
  * pixels, not the screen's; a platform divides what the pointer moved by its zoom first.
  */
final case class PictureFrame(
    width: Double,
    height: Double,
    degrees: Double = 0,
    crop: Option[PictureCrop] = None
):

  private def radians: Double = math.toRadians(degrees)

  /** A vector of the picture's own axes as the screen shows it: turned clockwise. */
  def turnedOut(x: Double, y: Double): (Double, Double) =
    val (sin, cos) = (math.sin(radians), math.cos(radians))
    (x * cos - y * sin, x * sin + y * cos)

  /** A vector on the screen in the picture's own axes: what a pointer's movement means to it. */
  def local(dx: Double, dy: Double): (Double, Double) =
    val (sin, cos) = (math.sin(radians), math.cos(radians))
    (dx * cos + dy * sin, -dx * sin + dy * cos)

  /** Where a handle stands, from the middle of the box, as the screen shows it. */
  def handleAt(handle: Handle): (Double, Double) =
    turnedOut(handle.across * width / 2, handle.down * height / 2)

  /** Where the rotate handle stands, `distance` above the middle of the top side, from the middle
    * of the box.
    */
  def rotateHandleAt(distance: Double): (Double, Double) =
    turnedOut(0, -height / 2 - distance)

  /** The width and height the turned picture takes on the screen. */
  def extent: (Double, Double) = Pictures.turned(width, height, degrees)

  /** The whole picture, the cropped parts with it, from the box's top start corner before it is
    * turned: left, top, width and height. What crop mode shows faintly around the box.
    */
  def whole: (Double, Double, Double, Double) = crop match
    case None       => (0, 0, width, height)
    case Some(crop) =>
      val across = width / crop.shownAcross
      val down   = height / crop.shownDown
      (
        -across * crop.left / PictureCrop.Whole,
        -down * crop.top / PictureCrop.Whole,
        across,
        down
      )

  /** The frame resized by dragging `handle` by `(dx, dy)` of its own axes ([[local]]).
    *
    * @param keepRatio
    *   whether width and height keep their ratio: a corner keeps it unless Shift is held, as in
    *   Word; a side's handle changes one side only, except from the keys, which keep the ratio
    *   unless Alt is held (D-WL265)
    */
  def resized(handle: Handle, dx: Double, dy: Double, keepRatio: Boolean): FrameChange =
    val pulledW = if handle.across == 0 then width else width + handle.across * dx
    val pulledH = if handle.down == 0 then height else height + handle.down * dy
    val (w, h)  =
      if !keepRatio then (fit(pulledW), fit(pulledH))
      else
        val factor =
          if handle.corner then
            1 + (handle.across * dx * width + handle.down * dy * height) /
              (width * width + height * height)
          else if handle.across != 0 then pulledW / width
          else pulledH / height
        val smallest = math.max(PictureFrame.Smallest / width, PictureFrame.Smallest / height)
        val largest  = math.min(PositivePixels.max / width, PositivePixels.max / height)
        val kept     = math.min(math.max(factor, smallest), largest)
        (math.round(width * kept).toDouble, math.round(height * kept).toDouble)
    moved(handle, copy(width = w, height = h))

  /** The frame turned so that its rotate handle points from the middle of the box to `(x, y)`;
    * `steps` turns in steps of 15 degrees, as Shift does.
    */
  def turnedTowards(x: Double, y: Double, steps: Boolean): PictureFrame =
    if x == 0 && y == 0 then this
    else
      val angle = math.toDegrees(math.atan2(x, -y))
      turnedTo(if steps then math.round(angle / 15.0) * 15.0 else math.round(angle).toDouble)

  /** The frame turned by `by` degrees more, clockwise. */
  def turnedBy(by: Double): PictureFrame = turnedTo(degrees + by)

  /** The frame turned to `angle` degrees, clockwise, kept between 0 and 360. */
  def turnedTo(angle: Double): PictureFrame =
    val kept = angle % 360.0
    copy(degrees = if kept < 0 then kept + 360.0 else kept)

  /** The frame cropped by dragging `handle` by `(dx, dy)` of its own axes in crop mode: the side it
    * stands on moves over the picture, which stays as large as it is. A side moves inwards as far
    * as leaves [[PictureFrame.Smallest]] pixels, and outwards to the picture's edge; a crop that
    * reaches past the edge already, from a document, may be taken back but not made larger
    * (D-WL266).
    */
  def cropped(handle: Handle, dx: Double, dy: Double): FrameChange =
    val (_, _, wholeW, wholeH) = whole
    val shares                 = crop.fold((0.0, 0.0, 0.0, 0.0))(c =>
      (
        c.left.toDouble / PictureCrop.Whole,
        c.top.toDouble / PictureCrop.Whole,
        c.right.toDouble / PictureCrop.Whole,
        c.bottom.toDouble / PictureCrop.Whole
      )
    )
    val (left, top, right, bottom)                                            = shares
    def side(share: Double, other: Double, by: Double, whole: Double): Double =
      val most  = 1.0 - other - PictureFrame.Smallest / whole
      val least = math.min(0.0, share)
      math.max(least, math.min(math.max(most, least), share + by / whole))
    val l = if handle.across < 0 then side(left, right, dx, wholeW) else left
    val r = if handle.across > 0 then side(right, left, -dx, wholeW) else right
    val t = if handle.down < 0 then side(top, bottom, dy, wholeH) else top
    val b = if handle.down > 0 then side(bottom, top, -dy, wholeH) else bottom
    val w = math.max(1.0, math.round(wholeW * (1 - l - r)).toDouble)
    val h = math.max(1.0, math.round(wholeH * (1 - t - b)).toDouble)
    moved(handle, copy(width = w, height = h, crop = PictureCrop.ofShares(l, t, r, b)))

  // The change to `next`, the handle across from `handle` staying where it stood on the screen.
  private def moved(handle: Handle, next: PictureFrame): FrameChange =
    val shrinkW  = width - next.width
    val shrinkH  = height - next.height
    val (fx, fy) = turnedOut(-handle.across * shrinkW / 2, -handle.down * shrinkH / 2)
    val (cx, cy) = (shrinkW / 2 + fx, shrinkH / 2 + fy)
    FrameChange(next, cx, cy)

  private def fit(length: Double): Double =
    math.round(math.min(math.max(length, PictureFrame.Smallest), PositivePixels.max)).toDouble

  /** The picture `image` with this frame: its size, its turn and its crop. A turn of 0 and a crop
    * of nothing take the properties away.
    */
  def applyTo(image: ImageNode): ImageNode =
    val format = image.format - PictureRotation.propertyId - PictureCrop.propertyId
    val turned = PictureRotation.ofDegrees(degrees).fold(format)(format + _)
    val framed = crop.fold(turned)(turned + _)
    image.copy(
      width = PositivePixels.parse(math.round(width).toInt),
      height = PositivePixels.parse(math.round(height).toInt),
      format = framed
    )

/** What a gesture did to a picture: its new frame, and how far the top start corner of its box,
  * before it is turned, moved on the page. A floating picture's place moves by it; an inline
  * picture's place is its line's.
  */
final case class FrameChange(frame: PictureFrame, shiftX: Double, shiftY: Double)

object PictureFrame:

  /** The smallest a picture's side gets from a handle, in pixels. */
  val Smallest: Double = 8

  /** The frame of a picture that says its size. */
  def of(image: ImageNode): Option[PictureFrame] =
    for
      width  <- image.width
      height <- image.height
    yield of(image, width.value.toDouble, height.value.toDouble)

  /** The frame of a picture shown `width` by `height` pixels: one that does not say its size is as
    * large as its bytes, which only the platform knows.
    */
  def of(image: ImageNode, width: Double, height: Double): PictureFrame =
    PictureFrame(width, height, Pictures.degrees(image), Pictures.crop(image))
