package ember.editor.fxdocument

import ember.editor.core.*
import ember.editor.document.{ForeignBlockNode, ForeignDisplay, ForeignInlineNode}
import ember.editor.fx.*
import javafx.geometry.Insets
import javafx.scene.Node
import javafx.scene.control.Label
import javafx.scene.image.ImageView
import javafx.scene.layout.{Border, BorderStroke, BorderStrokeStyle, BorderWidths, CornerRadii, Region, StackPane}

/** The JavaFX views of the foreign objects of an imported file (docs/WORD-LEVEL-PLAN.md, 5.6): a
  * dashed frame with the name of what is there, the picture the file shows in its place, or nothing
  * for a mark that has no look. The twin of their shapes in `ForeignObjects` for the browser.
  */
object FxForeignViews:

  private def frame(text: String, style: FxTextStyle, context: FxViewContext): Label =
    val label = new Label(text)
    FxLabels.color(label, context.theme.mutedColor)
    label.setFont(context.theme.font(style))
    label.setBorder(
      new Border(
        new BorderStroke(
          context.theme.mutedColor,
          BorderStrokeStyle.DASHED,
          new CornerRadii(2),
          BorderWidths.DEFAULT
        )
      )
    )
    label.setPadding(new Insets(0, 4, 0, 4))
    label

  /** Nothing to see, and one position wide all the same. */
  private def nothing(): Region =
    val region = new Region()
    region.setMinSize(0, 0)
    region.setPrefSize(0, 0)
    region.setMaxSize(0, 0)
    region

  private def picture(
      display: ForeignDisplay.Picture,
      style: FxTextStyle,
      context: FxViewContext
  ): Node =
    context.images(display.source.src.value) match
      case Some(image) if !image.isError =>
        val view = new ImageView(image)
        view.setPreserveRatio(true)
        view.setSmooth(true)
        display.width.foreach(width => view.setFitWidth(width.value.toDouble))
        display.height.foreach(height => view.setFitHeight(height.value.toDouble))
        view.setAccessibleText(display.label)
        view
      case _ => frame(display.label, style, context)

  private def shown(display: ForeignDisplay, style: FxTextStyle, context: FxViewContext): Node =
    display match
      case ForeignDisplay.Hidden           => nothing()
      case ForeignDisplay.Box(label)       => frame(label, style, context)
      case picture: ForeignDisplay.Picture => this.picture(picture, style, context)

  /** A foreign object in a line: one embedded node in the flow. */
  val inline: FxInlineView[ForeignInlineNode] = new FxInlineView[ForeignInlineNode]:
    val nodeType: NodeType[ForeignInlineNode] = ForeignInlineNode

    override def atom(
        node: ForeignInlineNode,
        style: FxTextStyle,
        context: FxViewContext
    ): FxInline =
      FxInline.Embedded(shown(node.display, style, context))

  /** A foreign object between blocks: its frame or picture across the column. */
  val block: FxNodeView[ForeignBlockNode] = new FxNodeView[ForeignBlockNode]:
    val nodeType: NodeType[ForeignBlockNode] = ForeignBlockNode

    private def content(node: ForeignBlockNode, context: FxViewContext): Node =
      val pane = new StackPane(shown(node.display, FxTextStyle.plain, context))
      pane.setAlignment(javafx.geometry.Pos.CENTER_LEFT)
      pane.setPadding(new Insets(4, 0, 4, 0))
      pane

    def create(node: ForeignBlockNode, context: FxViewContext): FxView =
      new FxLeafView(node.id, content(node, context))

    def accepts(view: FxView, node: ForeignBlockNode): Boolean = view.isInstanceOf[FxLeafView]

    def update(view: FxView, node: ForeignBlockNode, context: FxViewContext): Unit =
      view match
        case leaf: FxLeafView =>
          leaf.node match
            case pane: StackPane =>
              pane.getChildren.setAll(shown(node.display, FxTextStyle.plain, context))
            case _ => ()
        case _ => ()

  /** Both views. */
  val support: FxViewSupport = FxViewSupport(blocks = Seq(block), inlines = Seq(inline))
