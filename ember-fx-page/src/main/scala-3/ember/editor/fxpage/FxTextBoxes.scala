package ember.editor.fxpage

import ember.editor.core.*
import ember.editor.fx.*
import ember.editor.layout.Px
import ember.editor.section.TextBoxNode
import javafx.geometry.{Insets, VPos}
import javafx.scene.Node
import javafx.scene.layout.{Border, BorderStroke, BorderStrokeStyle, BorderWidths, CornerRadii, Region}
import javafx.scene.paint.Color
import javafx.scene.shape.Rectangle
import javafx.scene.text.Text

import scala.collection.mutable

/** A floating text box's stand-in in its paragraph's line (docs/WORD-LEVEL-PLAN.md, 5.7.10; WL9;
  * D-WL226): of no size, one model index wide as any atom. The page view shows the box's story on
  * its page where the composer placed it.
  */
final class FxTextBoxAnchor(val box: NodeId) extends Region:
  setMinSize(0, 0)
  setPrefSize(0, 0)
  setMaxSize(0, 0)
  setFocusTraversable(false)

/** A text box in its line where its text is not edited (WL9): in the flow view, and on pages where
  * it does not float. Its text, one line per block, wrapped in a frame of the box's width; nobody
  * types in it, as nobody types in a field's value.
  */
final class FxTextBoxLabel(val box: NodeId) extends Region with FxCopiedNode:

  private val text = new Text()
  text.setTextOrigin(VPos.TOP)
  getChildren.add(text)
  getStyleClass.add("ember-fx-text-box-label")
  setPadding(new Insets(2, 6, 2, 6))
  setBorder(FxTextBoxes.frame(Color.web("#6b7280")))

  private var boxWidth                = 0.0
  private var shownStyle: FxTextStyle = FxTextStyle.plain
  private var theme: FxTheme          = null

  /** The text shown. */
  def value: String = text.getText

  /** Shows a box's text at its width in a style, writing only what differs. */
  def show(value: String, width: Double, style: FxTextStyle, theme: FxTheme): Unit =
    if text.getText != value || boxWidth != width || shownStyle != style || (this.theme ne theme)
    then
      text.setText(value)
      boxWidth = width
      shownStyle = style
      this.theme = theme
      style.applyTo(text, theme)
      text.setWrappingWidth(math.max(1, width - 14))
      requestLayout()

  /** Whether it shows this text at this width in this style. */
  def shows(value: String, width: Double, style: FxTextStyle): Boolean =
    text.getText == value && boxWidth == width && shownStyle == style

  override protected def computePrefWidth(height: Double): Double = boxWidth
  override protected def computePrefHeight(width: Double): Double =
    text.getLayoutBounds.getHeight + snappedTopInset() + snappedBottomInset()
  override protected def computeMinWidth(height: Double): Double = computePrefWidth(height)
  override protected def computeMaxWidth(height: Double): Double = computePrefWidth(height)
  override protected def computeMinHeight(width: Double): Double = computePrefHeight(width)
  override protected def computeMaxHeight(width: Double): Double = computePrefHeight(width)
  override def getBaselineOffset: Double        = snappedTopInset() + text.getBaselineOffset
  override protected def layoutChildren(): Unit =
    text.relocate(snappedLeftInset(), snappedTopInset())

  def copyNode(): Node =
    val copy = new FxTextBoxLabel(box)
    if theme != null then copy.show(value, boxWidth, shownStyle, theme)
    copy

  def copies(copy: Node): Boolean = copy match
    case other: FxTextBoxLabel => other.box == box && other.shows(value, boxWidth, shownStyle)
    case _                     => false

/** A text box's story on pages (WL9): its blocks in a frame of the box's size, white with a thin
  * black line and Word's inner margins, as Word draws a new text box. What does not fit is cut off.
  */
final class FxTextBoxStory(nodeId: NodeId) extends FxBlocks(nodeId, 0, FxTextBoxes.inner):

  frame(Some(Color.WHITE), Some(FxTextBoxes.frame(Color.BLACK)), FxTextBoxes.inner)
  box.getStyleClass.add("ember-fx-text-box")
  private val clip = new Rectangle()
  clip.widthProperty.bind(box.widthProperty)
  clip.heightProperty.bind(box.heightProperty)
  box.setClip(clip)

/** The JavaFX views of text boxes (WL9). */
private[fxpage] object FxTextBoxes:

  /** Word's inner margins of a text box: 0.05 inch above and below, 0.1 inch beside. */
  val inner: Insets = new Insets(4.8, 9.6, 4.8, 9.6)

  def frame(color: Color): Border =
    new Border(
      new BorderStroke(color, BorderStrokeStyle.SOLID, CornerRadii.EMPTY, new BorderWidths(1))
    )

  /** A box's text, one line per block. */
  def textOf(document: DocumentRead, box: NodeId): String =
    document
      .childrenOf(box)
      .map(block =>
        document
          .subtreeOf(block)
          .flatMap(document.node)
          .collect { case text: TextNode => text.text }
          .mkString
      )
      .mkString("\n")

/** The text boxes of one kind of view: their atoms per view, a JavaFX node having one parent. */
private[fxpage] final class FxTextBoxViews(pages: Boolean):

  private val labels = new java.util.WeakHashMap[FxViewContext, mutable.HashMap[NodeId, Node]]

  private def known(context: FxViewContext): mutable.HashMap[NodeId, Node] =
    Option(labels.get(context)).getOrElse {
      val made = mutable.HashMap.empty[NodeId, Node]
      labels.put(context, made)
      made
    }

  /** A text box in its line: on pages a floating one is a stand-in of no size; else its text. */
  val inline: FxInlineView[TextBoxNode] = new FxInlineView[TextBoxNode]:
    val nodeType: NodeType[TextBoxNode] = TextBoxNode

    override def atomIn(
        node: TextBoxNode,
        document: DocumentRead,
        style: FxTextStyle,
        context: FxViewContext
    ): Option[FxInline] =
      val nodes = known(context)
      if pages && node.floating.isDefined then
        val anchor = nodes.get(node.id) match
          case Some(found: FxTextBoxAnchor) => found
          case _                            =>
            val made = new FxTextBoxAnchor(node.id)
            nodes.update(node.id, made)
            made
        Some(FxInline.Embedded(anchor))
      else
        val value = FxTextBoxes.textOf(document, node.id)
        val width = Px.of(node.width)
        val label = nodes.get(node.id) match
          case Some(found: FxTextBoxLabel) if found.shows(value, width, style) => found
          case _                                                               =>
            val made = new FxTextBoxLabel(node.id)
            made.show(value, width, style, context.theme)
            nodes.update(node.id, made)
            made
        Some(FxInline.Embedded(label))

  /** A text box's story, which the page view mounts and shows on its page. */
  val story: FxNodeView[TextBoxNode] = new FxNodeView[TextBoxNode]:
    val nodeType: NodeType[TextBoxNode] = TextBoxNode

    def create(node: TextBoxNode, context: FxViewContext): FxView = new FxTextBoxStory(node.id)

    def accepts(view: FxView, node: TextBoxNode): Boolean = view.isInstanceOf[FxTextBoxStory]

    def update(view: FxView, node: TextBoxNode, context: FxViewContext): Unit = ()

  /** Both views. */
  def support: FxViewSupport = FxViewSupport(blocks = Seq(story), inlines = Seq(inline))
