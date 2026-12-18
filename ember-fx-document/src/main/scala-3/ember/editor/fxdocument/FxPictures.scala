package ember.editor.fxdocument

import ember.editor.core.*
import ember.editor.document.{PictureCrop, Pictures}
import ember.editor.fx.*
import ember.editor.fxstandard.FxImageView
import ember.editor.image.ImageNode
import javafx.beans.{InvalidationListener, WeakInvalidationListener}
import javafx.geometry.Rectangle2D
import javafx.scene.Node
import javafx.scene.image.{Image, ImageView}
import javafx.scene.layout.{Pane, Region, StackPane}

/** A picture drawn as the Word profile keeps it (docs/WORD-LEVEL-PLAN.md, WL11): what its crop
  * leaves stretched over its box, the box turned about its centre. The twin of the browser's
  * `Pictures.presentation`.
  *
  * The region is as large as what it takes in a line: the turned box's bounds for a picture in its
  * line where they reach beyond the box, so that the lines keep clear of it as the browser's
  * margins make them; the box alone for a floating picture, which the page view places by its box.
  *
  * @param image
  *   the picture's node
  * @param picture
  *   the loaded image
  * @param inLine
  *   whether the picture stands in its line, so that its turned bounds take room
  */
final class FxPicture(val image: ImageNode, picture: Image, inLine: Boolean) extends Region:

  private val boxWidth  = image.width.fold(picture.getWidth)(_.value.toDouble)
  private val boxHeight = image.height.fold(picture.getHeight)(_.value.toDouble)
  private val turn      = Pictures.degrees(image)

  // Never narrower than the box, as the browser's margins are never less than none.
  private val (outerWidth, outerHeight) =
    if inLine && turn != 0 then
      val (across, down) = Pictures.turned(boxWidth, boxHeight, turn)
      (math.max(across, boxWidth), math.max(down, boxHeight))
    else (boxWidth, boxHeight)

  private val box  = new Pane()
  private val view = new ImageView(picture)

  view.setPreserveRatio(false)
  view.setSmooth(true)
  view.setAccessibleText(image.alt)
  view.setMouseTransparent(true)
  FxPictures.frame(view, image, picture.getWidth, picture.getHeight, boxWidth, boxHeight)

  box.getChildren.add(view)
  box.setMinSize(boxWidth, boxHeight)
  box.setPrefSize(boxWidth, boxHeight)
  box.setMaxSize(boxWidth, boxHeight)
  box.setRotate(turn)
  box.setMouseTransparent(true)
  getChildren.add(box)

  setMinSize(outerWidth, outerHeight)
  setPrefSize(outerWidth, outerHeight)
  setMaxSize(outerWidth, outerHeight)
  getStyleClass.add("ember-fx-picture")

  override protected def layoutChildren(): Unit =
    box.resizeRelocate(
      (outerWidth - boxWidth) / 2,
      (outerHeight - boxHeight) / 2,
      boxWidth,
      boxHeight
    )

  /** The turn the box is drawn with, in degrees clockwise. */
  def degrees: Double = turn

  /** The part of the image that shows, in its own pixels; none for the whole image. */
  def shown: Option[Rectangle2D] = Option(view.getViewport)

/** A picture still loading: its alternative text until the image is there, then the picture as
  * [[FxPicture]] draws it. The twin of `FxLoadingImage`, which knows only a plain image view; the
  * listener is held as there (`listening`).
  */
final class FxLoadingPicture(image: Image, draw: Image => Node, placeholder: Node)
    extends StackPane
    with FxLoading:

  getChildren.add(placeholder)

  private val listeners = new FxLoading.Listeners

  private val settled: InvalidationListener = _ =>
    if image.isError then ()
    else if image.getProgress >= 1.0 && (getChildren.get(0) eq placeholder) then
      getChildren.setAll(draw(image))
      listeners.fire()

  private val weak = new WeakInvalidationListener(settled)
  image.progressProperty.addListener(weak)
  image.errorProperty.addListener(weak)

  /** The listener, while the image may still change. */
  private[fxdocument] def listening: InvalidationListener = settled

  /** Whether the picture is shown. */
  def loaded: Boolean = getChildren.get(0) ne placeholder

  def onLoaded(listener: () => Unit): Subscription =
    if loaded || image.isError then Subscription.cancelled else listeners.add(listener)

/** The pictures of the Word profile on JavaFX (WL11). */
object FxPictures:

  /** Whether the picture is drawn otherwise than the standard view draws it: turned or cropped. */
  def changed(image: ImageNode): Boolean =
    Pictures.degrees(image) != 0 || Pictures.crop(image).isDefined

  /** Sets what of the image `view` shows and where, so that the share the crop leaves fills a box
    * of `boxWidth` by `boxHeight`. A crop that leaves room beside the picture (a negative share)
    * shows the whole image there and leaves the rest of the box empty, as Word does.
    */
  def frame(
      view: ImageView,
      image: ImageNode,
      pictureWidth: Double,
      pictureHeight: Double,
      boxWidth: Double,
      boxHeight: Double
  ): Unit =
    Pictures.crop(image) match
      case None =>
        view.setViewport(null)
        view.setFitWidth(boxWidth)
        view.setFitHeight(boxHeight)
        view.relocate(0, 0)
      case Some(crop) =>
        def share(side: Int)     = side.toDouble / PictureCrop.Whole
        val (fromX, toX)         = (share(crop.left), 1 - share(crop.right))
        val (fromY, toY)         = (share(crop.top), 1 - share(crop.bottom))
        val (keptFromX, keptToX) = (math.max(fromX, 0.0), math.min(toX, 1.0))
        val (keptFromY, keptToY) = (math.max(fromY, 0.0), math.min(toY, 1.0))
        val across               = toX - fromX
        val down                 = toY - fromY
        if pictureWidth > 0 && pictureHeight > 0 then
          view.setViewport(
            new Rectangle2D(
              keptFromX * pictureWidth,
              keptFromY * pictureHeight,
              math.max((keptToX - keptFromX) * pictureWidth, 1e-3),
              math.max((keptToY - keptFromY) * pictureHeight, 1e-3)
            )
          )
        view.setFitWidth(boxWidth * (keptToX - keptFromX) / across)
        view.setFitHeight(boxHeight * (keptToY - keptFromY) / down)
        view.relocate(
          boxWidth * (keptFromX - fromX) / across,
          boxHeight * (keptFromY - fromY) / down
        )

  /** The picture as the Word profile draws it in a line or on a page, once its image has loaded;
    * its alternative text while it loads, or for good if it fails.
    */
  def atom(node: ImageNode, style: FxTextStyle, context: FxViewContext, inLine: Boolean): Node =
    context.images(node.src.value) match
      case Some(image) if image.isError            => FxImageView.placeholder(node, style, context)
      case Some(image) if image.getProgress >= 1.0 => new FxPicture(node, image, inLine)
      case Some(image)                             =>
        new FxLoadingPicture(
          image,
          loaded => new FxPicture(node, loaded, inLine),
          FxImageView.placeholder(node, style, context)
        )
      case None => FxImageView.placeholder(node, style, context)

  /** A picture in its line: turned or cropped as above, any other as the standard view shows it. */
  val inline: FxInlineView[ImageNode] = new FxInlineView[ImageNode]:
    val nodeType: NodeType[ImageNode] = ImageNode

    override def atom(node: ImageNode, style: FxTextStyle, context: FxViewContext): FxInline =
      if changed(node) then FxInline.Embedded(FxPictures.atom(node, style, context, inLine = true))
      else FxImageView.atom(node, style, context)
