package ember.editor.fxstandard

import ember.editor.core.*
import ember.editor.fx.*
import ember.editor.image.*
import ember.editor.link.*
import ember.editor.list.*
import ember.editor.richtext.*
import javafx.beans.{InvalidationListener, WeakInvalidationListener}
import javafx.collections.ObservableList
import javafx.geometry.{Insets, Pos}
import javafx.scene.Node
import javafx.scene.control.Label
import javafx.scene.image.{Image, ImageView}
import javafx.scene.layout.*

/** A block quote: its blocks behind a rule on the left. */
object FxQuoteView extends FxNodeView[QuoteNode]:

  val nodeType: NodeType[QuoteNode] = QuoteNode

  def create(node: QuoteNode, context: FxViewContext): FxView =
    val view = new FxBlocks(node.id, context.theme.blockSpacing)
    view.frame(
      None,
      Some(
        new Border(
          new BorderStroke(
            context.theme.ruleColor,
            BorderStrokeStyle.SOLID,
            CornerRadii.EMPTY,
            new BorderWidths(0, 0, 0, 4)
          )
        )
      ),
      new Insets(2, 0, 2, 14)
    )
    view

  def accepts(view: FxView, node: QuoteNode): Boolean = view.isInstanceOf[FxBlocks]

  def update(view: FxView, node: QuoteNode, context: FxViewContext): Unit = ()

/** A thematic break: a rule across the column. */
object FxThematicBreakView extends FxNodeView[ThematicBreakNode]:

  val nodeType: NodeType[ThematicBreakNode] = ThematicBreakNode

  def create(node: ThematicBreakNode, context: FxViewContext): FxView =
    val line = new Region()
    line.setMinHeight(1)
    line.setPrefHeight(1)
    line.setMaxHeight(1)
    line.setBackground(new Background(new BackgroundFill(context.theme.ruleColor, null, null)))
    val box = new StackPane(line)
    box.setPadding(new Insets(8, 0, 8, 0))
    box.setAlignment(Pos.CENTER)
    new FxLeafView(node.id, box)

  def accepts(view: FxView, node: ThematicBreakNode): Boolean = view.isInstanceOf[FxLeafView]

  def update(view: FxView, node: ThematicBreakNode, context: FxViewContext): Unit = ()

/** A list: its items one under the other, which it numbers. */
final class FxListBlocks(nodeId: NodeId, spacing: Double, private var list: ListNode)
    extends FxBlocks(nodeId, spacing):

  /** Takes a new value of the list: another kind or start renumbers. */
  def show(next: ListNode): Unit =
    if next.kind != list.kind || next.start != list.start then
      list = next
      childrenPlaced(placed)
    else list = next

  /** The marker of the item at an index: `n.` for an ordered list, a bullet otherwise. */
  def marker(index: Int): String = list.kind match
    case ListKind.Ordered   => s"${list.start + index}."
    case ListKind.Unordered => "•"

  override def childrenPlaced(views: Vector[FxView]): Unit =
    views.zipWithIndex.foreach {
      case (item: FxListItemView, index) => item.setMarker(marker(index))
      case _                             => ()
    }

object FxListView extends FxNodeView[ListNode]:

  val nodeType: NodeType[ListNode] = ListNode

  def create(node: ListNode, context: FxViewContext): FxView =
    new FxListBlocks(node.id, if node.tight then 2.0 else context.theme.blockSpacing, node)

  def accepts(view: FxView, node: ListNode): Boolean = view.isInstanceOf[FxListBlocks]

  def update(view: FxView, node: ListNode, context: FxViewContext): Unit = view match
    case list: FxListBlocks => list.show(node)
    case _                  => ()

/** A list item: its marker in a column of its own, its blocks beside it. The list sets the marker
  * ([[FxListBlocks]]).
  */
final class FxListItemView(val nodeId: NodeId, context: FxViewContext) extends FxContainerView:

  private val label = new Label("•")
  label.setMinWidth(26)
  label.setPrefWidth(26)
  label.setAlignment(Pos.TOP_RIGHT)
  label.setPadding(new Insets(0, 6, 0, 0))
  label.setFont(context.theme.font(FxTextStyle.plain))
  FxLabels.color(label, context.theme.textColor)

  private val content = new VBox(context.theme.blockSpacing)
  content.setFillWidth(true)
  HBox.setHgrow(content, Priority.ALWAYS)

  private val row = new HBox(0.0, label, content)
  row.setFillHeight(true)

  def node: Node = row

  def children: ObservableList[Node] = content.getChildren

  def setMarker(text: String): Unit = if label.getText != text then label.setText(text)

  def marker: String = label.getText

object FxListItemView extends FxNodeView[ListItemNode]:

  val nodeType: NodeType[ListItemNode] = ListItemNode

  def create(node: ListItemNode, context: FxViewContext): FxView =
    new FxListItemView(node.id, context)

  def accepts(view: FxView, node: ListItemNode): Boolean = view.isInstanceOf[FxListItemView]

  def update(view: FxView, node: ListItemNode, context: FxViewContext): Unit = ()

/** A link: its text in the theme's link colour, underlined. */
object FxLinkView extends FxInlineView[LinkNode]:

  val nodeType: NodeType[LinkNode] = LinkNode

  override def style(node: LinkNode, inherited: FxTextStyle): FxTextStyle =
    inherited.copy(underline = true, color = FxTextColor.Link)

/** An inline image: the picture at its width and height, or its alternative text while there is no
  * picture.
  */
object FxImageView extends FxInlineView[ImageNode]:

  val nodeType: NodeType[ImageNode] = ImageNode

  override def atom(node: ImageNode, style: FxTextStyle, context: FxViewContext): FxInline =
    context.images(node.src.value) match
      case Some(image) if image.isError => FxInline.Embedded(placeholder(node, style, context))
      case Some(image) if image.getProgress >= 1.0 => FxInline.Embedded(picture(node, image))
      case Some(image)                             =>
        FxInline.Embedded(
          new FxLoadingImage(image, picture(node, image), placeholder(node, style, context))
        )
      case None => FxInline.Embedded(placeholder(node, style, context))

  /** The picture at the node's width and height. */
  def picture(node: ImageNode, image: Image): ImageView =
    val view = new ImageView(image)
    view.setPreserveRatio(true)
    view.setSmooth(true)
    node.width.foreach(width => view.setFitWidth(width.value.toDouble))
    node.height.foreach(height => view.setFitHeight(height.value.toDouble))
    view.setAccessibleText(node.alt)
    view

  /** The alternative text in a dashed frame, while there is no picture. */
  def placeholder(node: ImageNode, style: FxTextStyle, context: FxViewContext): Label =
    val label = new Label(if node.alt.nonEmpty then s"[${node.alt}]" else "[image]")
    FxLabels.color(label, context.theme.mutedColor)
    label.setFont(context.theme.font(style))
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
    label.setPadding(new Insets(0, 3, 0, 3))
    label

/** An image still loading in the background: its alternative text until the picture is there, and
  * for good if it fails. One node either way, so the image stays one index wide in its flow.
  *
  * The listener on the shared image is weak: a paragraph dropped while its image loads is not kept
  * by the image cache. This node holds the listener itself in a field that is read after the
  * constructor (`listening`): a `private val` used only in the constructor is compiled to a local,
  * and the weak listener alone would let the collector take it.
  */
final class FxLoadingImage(image: Image, picture: ImageView, placeholder: Label)
    extends StackPane
    with FxLoading:

  getChildren.add(placeholder)

  private val listeners = new FxLoading.Listeners

  private val settled: InvalidationListener = _ =>
    if image.isError then ()
    else if image.getProgress >= 1.0 then
      if getChildren.get(0) ne picture then
        getChildren.setAll(picture)
        listeners.fire()

  private val weak = new WeakInvalidationListener(settled)
  image.progressProperty.addListener(weak)
  image.errorProperty.addListener(weak)

  /** The listener, while the image may still change. */
  private[fxstandard] def listening: InvalidationListener = settled

  /** Whether the picture is shown. */
  def loaded: Boolean = getChildren.get(0) eq picture

  def onLoaded(listener: () => Unit): Subscription =
    if loaded || image.isError then Subscription.cancelled else listeners.add(listener)
