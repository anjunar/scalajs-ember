package ember.editor.fxdocument

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.fx.*
import ember.editor.fxstandard.{FxListBlocks, FxListItemView, FxListView, FxStandardViews, FxTableCellView}
import ember.editor.list.{ListItemNode, ListNode, ListNumberings, NumberingLabels}
import ember.editor.richtext.{HeadingNode, ParagraphNode}
import ember.editor.table.TableCellNode
import javafx.geometry.Pos

/** The JavaFX views of the Word profile (docs/WORD-LEVEL-PLAN.md, WL2): paragraphs and headings
  * with their resolved formatting, the document root as a column whose blocks space themselves,
  * table cells with their shading; every other node as `ember-fx-standard` shows it. The twin of
  * `DocumentSemantics` in the browser.
  *
  * A paragraph's look comes from the styles in the head, so its view reads the document
  * ([[FxNodeView]]'s document methods). When a style changes, the session's indexes name the
  * paragraphs it reaches ([[StyleUsage]], [[BlockNeighbours]]) and the projection updates their
  * views, which resolve again.
  *
  * One instance keeps the [[FormatContext]] of the last document it drew, and with it the
  * resolver's cache, while the style sheet stays the same.
  *
  * A numbered block shows its label in front of its first line ([[FxLabel]]); a list with a
  * numbering definition is a column without markers, whose paragraphs carry the level's indents.
  *
  * @param contexts
  *   the resolver, which knows the lists a block is an item of
  * @param labels
  *   where the labels are read: an editor makes it follow its session
  */
final class FxDocumentViews(
    contexts: FormatMarkResolver = FormatMarkResolver(ListNumberings),
    labels: NumberingLabels = NumberingLabels()
):

  private def contextOf(document: DocumentRead): FormatContext = contexts.contextOf(document)

  /** The style of a text block in a document. */
  def styleOf(id: NodeId, document: DocumentRead, theme: FxTheme): FxBlockStyle =
    val context = contextOf(document)
    val format  = context.block(document, id)
    val box     = BlockBox.of(format, BlockSides.of(document, id, context, format))
    val style   =
      FxFormatting.block(format, box, context.textWith(document, id, MarkSet.empty), theme)
    labels.labelOf(document, id) match
      case None        => style
      case Some(label) =>
        val width =
          if label.suffix == LevelSuffix.Tab && format.firstLineIndent.isNegative then
            FxFormatting.px(-format.firstLineIndent)
          else 0.0
        val text = if label.suffix == LevelSuffix.Space then label.text + " " else label.text
        style.copy(label = Some(FxLabel(text, width)))

  /** The style of a run, inside text of the style `around`. */
  def runStyleOf(run: TextNode, document: DocumentRead, around: FxTextStyle): FxTextStyle =
    TextBlocks.blockOf(document, run.id) match
      case None    => around
      case Some(_) =>
        FxFormatting.text(contextOf(document).textWith(document, run.id, run.marks), around)

  private def blockOf(id: NodeId, document: DocumentRead, context: FxViewContext): FxTextBlock =
    val block =
      new FxTextBlock(id, context, styleOf(id, document, context.theme), decorated = true)
    block.setRunStyle(runStyleOf)
    block

  private def restyle(view: FxView, id: NodeId, document: DocumentRead, context: FxViewContext) =
    view match
      case block: FxTextBlock =>
        block.setStyle(styleOf(id, document, context.theme))
        block.invalidate()
      case _ => ()

  private def formatted(view: FxView): Boolean = view match
    case block: FxTextBlock => block.decorated
    case _                  => false

  /** A paragraph. Without a document (no projection asks so) it is drawn plain. */
  val paragraph: FxNodeView[ParagraphNode] = new FxNodeView[ParagraphNode]:
    val nodeType: NodeType[ParagraphNode] = ParagraphNode

    def create(node: ParagraphNode, context: FxViewContext): FxView =
      new FxTextBlock(node.id, context, FxBlockStyle(), decorated = true)

    override def create(
        node: ParagraphNode,
        document: DocumentRead,
        context: FxViewContext
    ): FxView =
      blockOf(node.id, document, context)

    def accepts(view: FxView, node: ParagraphNode): Boolean = formatted(view)

    def update(view: FxView, node: ParagraphNode, context: FxViewContext): Unit = ()

    override def update(
        view: FxView,
        node: ParagraphNode,
        document: DocumentRead,
        context: FxViewContext
    ): Unit = restyle(view, node.id, document, context)

  /** A heading: a paragraph in the style its level names. */
  val heading: FxNodeView[HeadingNode] = new FxNodeView[HeadingNode]:
    val nodeType: NodeType[HeadingNode] = HeadingNode

    def create(node: HeadingNode, context: FxViewContext): FxView =
      new FxTextBlock(node.id, context, FxBlockStyle(), decorated = true)

    override def create(node: HeadingNode, document: DocumentRead, context: FxViewContext): FxView =
      blockOf(node.id, document, context)

    def accepts(view: FxView, node: HeadingNode): Boolean = formatted(view)

    def update(view: FxView, node: HeadingNode, context: FxViewContext): Unit = ()

    override def update(
        view: FxView,
        node: HeadingNode,
        document: DocumentRead,
        context: FxViewContext
    ): Unit = restyle(view, node.id, document, context)

  /** The document root: its blocks one under the other with no space of the theme's between them,
    * since paragraphs space themselves.
    */
  val root: FxNodeView[RootNode] = new FxNodeView[RootNode]:
    val nodeType: NodeType[RootNode] = RootNode

    def create(node: RootNode, context: FxViewContext): FxView =
      new FxBlocks(node.id, 0.0, context.theme.padding)

    def accepts(view: FxView, node: RootNode): Boolean = view.isInstanceOf[FxBlocks]

    def update(view: FxView, node: RootNode, context: FxViewContext): Unit = ()

  /** A table cell with its shading and the vertical alignment of its content. */
  val cell: FxNodeView[TableCellNode] = new FxNodeView[TableCellNode]:
    val nodeType: NodeType[TableCellNode] = TableCellNode

    def create(node: TableCellNode, context: FxViewContext): FxView =
      val view = FxTableCellView.create(node, context)
      update(view, node, context)
      view

    def accepts(view: FxView, node: TableCellNode): Boolean = FxTableCellView.accepts(view, node)

    def update(view: FxView, node: TableCellNode, context: FxViewContext): Unit =
      FxTableCellView.update(view, node, context)
      view match
        case cell: FxTableCellView =>
          node.format.get(CellShading).map(_.fill).collect { case rgb: Color.Rgb => rgb } match
            case Some(rgb) =>
              cell.box.setBackground(
                new javafx.scene.layout.Background(
                  new javafx.scene.layout.BackgroundFill(FxFormatting.color(rgb), null, null)
                )
              )
            case None => cell.show(cell.isHeader)
          cell.box.setAlignment(node.format.get(CellVerticalAlignment).map(_.align) match
            case Some(VerticalAlign.Center) => Pos.CENTER_LEFT
            case Some(VerticalAlign.Bottom) => Pos.BOTTOM_LEFT
            case _                          => Pos.TOP_LEFT)
        case _ => ()

  private def numbered(list: NodeId, document: DocumentRead): Boolean =
    ListNumberings.definitionOf(document, list)._1.isDefined

  private def column(view: FxView): Boolean = view match
    case _: FxListBlocks => false
    case _: FxBlocks     => true
    case _               => false

  /** A list: with a numbering definition a column without markers, otherwise as FX3 shows it. */
  val list: FxNodeView[ListNode] = new FxNodeView[ListNode]:
    val nodeType: NodeType[ListNode] = ListNode

    def create(node: ListNode, context: FxViewContext): FxView = FxListView.create(node, context)

    override def create(node: ListNode, document: DocumentRead, context: FxViewContext): FxView =
      if numbered(node.id, document) then new FxBlocks(node.id, 0.0)
      else FxListView.create(node, context)

    def accepts(view: FxView, node: ListNode): Boolean = FxListView.accepts(view, node)

    override def accepts(view: FxView, node: ListNode, document: DocumentRead): Boolean =
      if numbered(node.id, document) then column(view) else FxListView.accepts(view, node)

    def update(view: FxView, node: ListNode, context: FxViewContext): Unit =
      FxListView.update(view, node, context)

  /** An item of a list: in a numbered list a column whose blocks show their labels. */
  val item: FxNodeView[ListItemNode] = new FxNodeView[ListItemNode]:
    val nodeType: NodeType[ListItemNode] = ListItemNode

    private def inNumbered(node: ListItemNode, document: DocumentRead): Boolean =
      document.parentOf(node.id).exists(numbered(_, document))

    def create(node: ListItemNode, context: FxViewContext): FxView =
      FxListItemView.create(node, context)

    override def create(
        node: ListItemNode,
        document: DocumentRead,
        context: FxViewContext
    ): FxView =
      if inNumbered(node, document) then new FxBlocks(node.id, 0.0)
      else FxListItemView.create(node, context)

    def accepts(view: FxView, node: ListItemNode): Boolean = FxListItemView.accepts(view, node)

    override def accepts(view: FxView, node: ListItemNode, document: DocumentRead): Boolean =
      if inNumbered(node, document) then column(view) else FxListItemView.accepts(view, node)

    def update(view: FxView, node: ListItemNode, context: FxViewContext): Unit = ()

  /** The Word profile's views ahead of the standard ones, which show everything else. */
  val support: FxViewSupport =
    FxViewSupport(blocks = Seq(root, paragraph, heading, list, item, cell)) ++
      FxStandardViews.support

object FxDocumentViews:

  /** The theme of a Word document: text black where its colour is automatic, as Word draws it, and
    * the default template's font where a run names none.
    */
  val theme: FxTheme = FxTheme(
    fontFamily = "Calibri",
    fontSize = FxFormatting.px(Length.points(11)),
    textColor = javafx.scene.paint.Color.BLACK
  )

  /** The views of a profile, sharing its resolver. */
  def of(profile: ember.editor.document.DocumentProfile): FxDocumentViews =
    new FxDocumentViews(profile.resolver, profile.labels)
