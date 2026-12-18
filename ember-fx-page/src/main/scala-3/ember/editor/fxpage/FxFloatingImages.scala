package ember.editor.fxpage

import ember.editor.core.*
import ember.editor.fx.*
import ember.editor.fxdocument.{FxPicture, FxPictures}
import ember.editor.image.ImageNode
import ember.editor.layout.Floats
import javafx.scene.Node
import javafx.scene.control.Label
import javafx.scene.image.ImageView
import javafx.scene.layout.{Border, BorderStroke, BorderStrokeStyle, BorderWidths, CornerRadii, Region}

/** A floating picture's stand-in in its paragraph's line (docs/WORD-LEVEL-PLAN.md, 5.7.10; WL9): of
  * no size, so that the text is measured without the picture, and one model index wide as any atom.
  * It holds the picture, which the page view puts on its page where the composer placed it
  * ([[ember.editor.layout.Floats.boxes]]).
  *
  * @param image
  *   the picture's node
  * @param picture
  *   what the page shows: the picture at its size, or its alternative text in a dashed frame while
  *   there is no picture
  */
final class FxFloatingPicture(val image: NodeId, val picture: Node) extends Region:

  setMinSize(0, 0)
  setPrefSize(0, 0)
  setMaxSize(0, 0)
  setFocusTraversable(false)

/** The page view's view of a picture (WL9): one that floats stands in its line as a
  * [[FxFloatingPicture]]; any other as the flow view's support shows it. The flow view keeps every
  * picture in its line.
  */
private[fxpage] final class FxFloatingImages(flow: FxViewSupport) extends FxInlineView[ImageNode]:

  val nodeType: NodeType[ImageNode] = ImageNode

  override def atom(node: ImageNode, style: FxTextStyle, context: FxViewContext): FxInline =
    if Floats.of(node).isEmpty then flow.atomOf(node, style, context)
    else FxInline.Embedded(new FxFloatingPicture(node.id, picture(node, context)))

  // The picture at the node's size, filling it as the composer keeps it free, turned and cropped as
  // its format says (WL11); its alternative text while there is none, or for good if it fails.
  private def picture(node: ImageNode, context: FxViewContext): Node =
    val width  = node.width.fold(0.0)(_.value.toDouble)
    val height = node.height.fold(0.0)(_.value.toDouble)
    val shown  = context.images(node.src.value).filterNot(_.isError) match
      case Some(image) if FxPictures.changed(node) && image.getProgress >= 1.0 =>
        new FxPicture(node, image, inLine = false)
      case Some(image) =>
        val view = new ImageView(image)
        view.setPreserveRatio(false)
        view.setSmooth(true)
        view.setFitWidth(width)
        view.setFitHeight(height)
        view.setAccessibleText(node.alt)
        view
      case None =>
        val label = new Label(if node.alt.nonEmpty then s"[${node.alt}]" else "[image]")
        FxLabels.color(label, context.theme.mutedColor)
        label.setBorder(
          new Border(
            new BorderStroke(
              context.theme.ruleColor,
              BorderStrokeStyle.DASHED,
              new CornerRadii(3),
              BorderWidths.DEFAULT
            )
          )
        )
        label.setMinSize(width, height)
        label.setPrefSize(width, height)
        label.setMaxSize(width, height)
        label
    shown.getStyleClass.add("ember-fx-floating-picture")
    shown.setMouseTransparent(true)
    shown
