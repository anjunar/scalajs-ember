package ember.editor.handles

import ember.editor.core.*
import ember.editor.document.{PictureCrop, PictureRotation}
import ember.editor.image.{ImageNode, MediaReference, MediaUrlPolicy, PositivePixels}
import ember.editor.input.KeyChord
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

/** The arithmetic of the handles (WL11): resizing, turning, cropping, the keys. */
final class PictureFrameSpec extends AnyFunSuite with Matchers:

  private val frame = PictureFrame(120, 80)

  private def near(value: Double, expected: Double) = value shouldBe expected +- 0.001

  test("a corner keeps the ratio unless Shift is held, and the opposite corner stays") {
    val kept = frame.resized(Handle.BottomEnd, 30, 0, keepRatio = true)
    kept.frame.width shouldBe 141
    kept.frame.height shouldBe 94
    (kept.shiftX, kept.shiftY) shouldBe (0.0, 0.0)
    val free = frame.resized(Handle.BottomEnd, 30, 10, keepRatio = false)
    (free.frame.width, free.frame.height) shouldBe (150.0, 90.0)
    val fromStart = frame.resized(Handle.TopStart, -20, -10, keepRatio = false)
    (fromStart.frame.width, fromStart.frame.height) shouldBe (140.0, 90.0)
    (fromStart.shiftX, fromStart.shiftY) shouldBe (-20.0, -10.0)
  }

  test("a side's handle changes that side only, and never below the smallest size") {
    val side = frame.resized(Handle.Start, 50, 30, keepRatio = false)
    (side.frame.width, side.frame.height) shouldBe (70.0, 80.0)
    side.shiftX shouldBe 50.0
    val tiny = frame.resized(Handle.End, -500, 0, keepRatio = false)
    tiny.frame.width shouldBe PictureFrame.Smallest
    val keys = frame.resized(Handle.End, 12, 0, keepRatio = true)
    (keys.frame.width, keys.frame.height) shouldBe (132.0, 88.0)
  }

  test("a turned picture is pulled along its own axes, and its far side stays on the screen") {
    val turned   = PictureFrame(120, 80, degrees = 90)
    val (lx, ly) = turned.local(0, 30)
    near(lx, 30)
    near(ly, 0)
    val change = turned.resized(Handle.End, lx, ly, keepRatio = false)
    change.frame.width shouldBe 150
    // The start side, on the screen the top, stays: the box's middle moves down by 15.
    near(change.shiftX, -15)
    near(change.shiftY, 15)
    val (hx, hy) = turned.handleAt(Handle.End)
    near(hx, 0)
    near(hy, 60)
    Handle.TopStart.direction(0) shouldBe 7
    Handle.Top.direction(90) shouldBe 2
  }

  test("the rotate handle turns towards the pointer, in steps of 15 degrees with Shift") {
    frame.turnedTowards(50, 0, steps = false).degrees shouldBe 90
    frame.turnedTowards(-50, 0, steps = false).degrees shouldBe 270
    frame.turnedTowards(50, -40, steps = true).degrees shouldBe 45
    frame.turnedTowards(0, 0, steps = true) shouldBe frame
    frame.turnedBy(-90).degrees shouldBe 270
    frame.turnedBy(450).degrees shouldBe 90
  }

  test("cropping moves a side over the picture, which keeps its size, and back") {
    val left = frame.cropped(Handle.Start, 30, 0)
    left.frame.width shouldBe 90
    left.frame.crop shouldBe PictureCrop.of(25000, 0, 0, 0)
    left.shiftX shouldBe 30
    val (wx, _, ww, wh) = left.frame.whole
    (wx, ww, wh) shouldBe (-30.0, 120.0, 80.0)
    val back = left.frame.cropped(Handle.Start, -30, 0)
    back.frame.crop shouldBe None
    back.frame.width shouldBe 120
    back.shiftX shouldBe -30
    val corner = frame.cropped(Handle.BottomEnd, -30, -20)
    corner.frame.crop shouldBe PictureCrop.of(0, 0, 25000, 25000)
    (corner.frame.width, corner.frame.height) shouldBe (90.0, 60.0)
    (corner.shiftX, corner.shiftY) shouldBe (0.0, 0.0)
    val most = frame.cropped(Handle.Start, 500, 0)
    most.frame.width shouldBe PictureFrame.Smallest
    // Outwards past the edge a handle does not go.
    frame.cropped(Handle.End, 40, 0).frame shouldBe frame
  }

  test("a frame writes its size, turn and crop into the picture, and takes them away") {
    val image = ImageNode(
      NodeId("img"),
      MediaReference(MediaUrlPolicy.default.parse("media/a.png").toOption.get, None),
      "Bild",
      None,
      PositivePixels.parse(120),
      PositivePixels.parse(80)
    )
    PictureFrame.of(image) shouldBe Some(frame)
    val written = PictureFrame(90, 80, 30, PictureCrop.of(25000, 0, 0, 0)).applyTo(image)
    written.width.map(_.value) shouldBe Some(90)
    written.format.get(PictureRotation) shouldBe PictureRotation.ofDegrees(30)
    written.format.get(PictureCrop) shouldBe PictureCrop.of(25000, 0, 0, 0)
    PictureFrame.of(written).map(_.degrees) shouldBe Some(30.0)
    val plain = PictureFrame(120, 80).applyTo(written)
    plain.format.get(PictureRotation) shouldBe None
    plain.format.get(PictureCrop) shouldBe None
  }

  test("the keys do every gesture, finer with Ctrl") {
    def keys(key: String, shift: Boolean = false, alt: Boolean = false, primary: Boolean = false) =
      KeyChord.of(key, primary = primary, shift = shift, alt = alt)
    HandleKeys.gesture(
      keys("ArrowRight", shift = true),
      HandleMode.Resize,
      floating = false
    ) shouldBe
      Some(Gesture.Resize(Handle.End, 8, 0, keepRatio = true))
    HandleKeys.gesture(
      keys("ArrowUp", shift = true, alt = true),
      HandleMode.Resize,
      floating = false
    ) shouldBe
      Some(Gesture.Resize(Handle.Bottom, 0, -8, keepRatio = false))
    HandleKeys.gesture(keys("ArrowLeft", alt = true), HandleMode.Resize, floating = false) shouldBe
      Some(Gesture.Turn(-15))
    HandleKeys.gesture(
      keys("ArrowRight", alt = true, primary = true),
      HandleMode.Resize,
      floating = false
    ) shouldBe
      Some(Gesture.Turn(1))
    HandleKeys.gesture(keys("ArrowDown"), HandleMode.Resize, floating = true) shouldBe
      Some(Gesture.Move(0, 8))
    HandleKeys.gesture(keys("ArrowDown"), HandleMode.Resize, floating = false) shouldBe None
    HandleKeys.gesture(
      keys("ArrowRight", primary = true),
      HandleMode.Crop,
      floating = false
    ) shouldBe
      Some(Gesture.Crop(Handle.Start, 1, 0))
    HandleKeys.gesture(keys("ArrowUp", shift = true), HandleMode.Crop, floating = false) shouldBe
      Some(Gesture.Crop(Handle.Bottom, 0, -8))
    HandleKeys.gesture(keys("Escape"), HandleMode.Crop, floating = false) shouldBe Some(
      Gesture.EndCrop
    )
    HandleKeys.gesture(keys("a"), HandleMode.Crop, floating = false) shouldBe None
    HandleKeys.gesture(keys("Escape"), HandleMode.Resize, floating = true) shouldBe Some(
      Gesture.Leave
    )
  }
