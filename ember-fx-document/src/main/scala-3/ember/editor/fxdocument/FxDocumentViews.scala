package ember.editor.fxdocument

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.fx.*
import ember.editor.fxstandard.{FxListBlocks, FxListItemView, FxListView, FxStandardViews, FxTableCellView, FxTableRowView, FxTableView}
import ember.editor.list.{ListItemNode, ListNode, ListNumberings, NumberingLabels}
import ember.editor.richtext.{HeadingNode, ParagraphNode}
import ember.editor.table.{TableCellNode, TableNode, TablePlaces, TableRowNode, Tables}
import javafx.geometry.{Insets, Pos}

/** The JavaFX views of the Word profile (docs/WORD-LEVEL-PLAN.md, WL2): paragraphs and headings
  * with their resolved formatting, the document root as a column whose blocks space themselves,
  * tables with their columns' widths, rows with their heights, cells with their look; every other
  * node as `ember-fx-standard` shows it. The twin of `DocumentSemantics` in the browser.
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
    contexts: FormatMarkResolver = FormatMarkResolver(ListNumberings, TablePlaces),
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

  /** A table cell with its look: shading, borders and margins from its own format, its table's and
    * its table style's regions, and the vertical alignment of its content. Of two cells that meet,
    * the one above or before draws the line between them, unless the other states its own.
    */
  val cell: FxNodeView[TableCellNode] = new FxNodeView[TableCellNode]:
    val nodeType: NodeType[TableCellNode] = TableCellNode

    def create(node: TableCellNode, context: FxViewContext): FxView =
      FxTableCellView.create(node, context)

    override def create(
        node: TableCellNode,
        document: DocumentRead,
        context: FxViewContext
    ): FxView =
      val view = FxTableCellView.create(node, context)
      update(view, node, document, context)
      view

    def accepts(view: FxView, node: TableCellNode): Boolean = FxTableCellView.accepts(view, node)

    def update(view: FxView, node: TableCellNode, context: FxViewContext): Unit =
      FxTableCellView.update(view, node, context)

    override def update(
        view: FxView,
        node: TableCellNode,
        document: DocumentRead,
        context: FxViewContext
    ): Unit =
      FxTableCellView.update(view, node, context)
      view match
        case shown: FxTableCellView if !node.covered => look(shown, node, document, context.theme)
        case _                                       => ()

  private def look(
      view: FxTableCellView,
      node: TableCellNode,
      document: DocumentRead,
      theme: FxTheme
  ): Unit =
    val context = contextOf(document)
    val placed  = Tables.contextOfCell(document, node.id)
    val table = placed.fold(FormatSet.empty)(at => context.table(document, at.grid.table.id).format)
    val format = context.cell(document, node.id).fold(node.format)(_.format)
    val own    = node.format.get(CellBorders)
    val border = placed.flatMap { at =>
      val (rows, columns)           = at.grid.extentOf(at.row, at.column)
      val first                     = rows.start == 0
      val leftmost                  = columns.start == 0
      val (top, start, bottom, end) = TableLooks.borders(
        table,
        format,
        first,
        leftmost,
        rows.last == at.grid.rowCount - 1,
        columns.last == at.grid.columns - 1
      )
      FxFormatting.sides(
        top.filter(_ => first || own.exists(_.top.isDefined)),
        start.filter(_ => leftmost || own.exists(_.start.isDefined)),
        bottom,
        end,
        theme
      )
    }
    val space = TableLooks.margins(table, format)
    view.frame(
      format.get(CellShading).map(_.fill).collect { case rgb: Color.Rgb =>
        theme.fill(FxFormatting.color(rgb))
      },
      border,
      new Insets(
        FxFormatting.px(space.top),
        FxFormatting.px(space.end),
        FxFormatting.px(space.bottom),
        FxFormatting.px(space.start)
      )
    )
    view.box.setAlignment(format.get(CellVerticalAlignment).map(_.align) match
      case Some(VerticalAlign.Center) => Pos.CENTER_LEFT
      case Some(VerticalAlign.Bottom) => Pos.BOTTOM_LEFT
      case _                          => Pos.TOP_LEFT)

  /** A table with its columns' widths and its place; its cells draw its lines. */
  val table: FxNodeView[TableNode] = new FxNodeView[TableNode]:
    val nodeType: NodeType[TableNode] = TableNode

    def create(node: TableNode, context: FxViewContext): FxView = FxTableView.create(node, context)

    override def create(node: TableNode, document: DocumentRead, context: FxViewContext): FxView =
      val view = FxTableView.create(node, context)
      update(view, node, document, context)
      view

    def accepts(view: FxView, node: TableNode): Boolean = FxTableView.accepts(view, node)

    def update(view: FxView, node: TableNode, context: FxViewContext): Unit =
      FxTableView.update(view, node, context)

    override def update(
        view: FxView,
        node: TableNode,
        document: DocumentRead,
        context: FxViewContext
    ): Unit = view match
      case shown: FxTableView =>
        val format  = contextOf(document).table(document, node.id).format
        val columns = Tables.grid(document, node.id).fold(0)(_.columns)
        shown.grid.setBorder(null)
        shown.grid.setColumnWidths(
          format
            .get(ColumnWidths)
            .map(_.widths)
            .filter(_.length >= columns)
            .fold(Vector.empty[Double])(_.take(columns).map(FxFormatting.px))
        )
        format.get(TableAlignment).map(_.align) match
          case Some(TableAlign.Center) => shown.grid.setPlacement(0.5, 0.0)
          case Some(TableAlign.End)    => shown.grid.setPlacement(1.0, 0.0)
          case _                       =>
            shown.grid.setPlacement(
              0.0,
              format.get(TableIndent).fold(0.0)(found => FxFormatting.px(found.length))
            )
      case _ => ()

  /** A row with the height it states. */
  val row: FxNodeView[TableRowNode] = new FxNodeView[TableRowNode]:
    val nodeType: NodeType[TableRowNode] = TableRowNode

    def create(node: TableRowNode, context: FxViewContext): FxView =
      val view = FxTableRowView.create(node, context)
      update(view, node, context)
      view

    def accepts(view: FxView, node: TableRowNode): Boolean = FxTableRowView.accepts(view, node)

    def update(view: FxView, node: TableRowNode, context: FxViewContext): Unit = view match
      case shown: FxTableRowView =>
        shown.row.setHeight(
          node.format
            .get(RowHeight)
            .map(found => (FxFormatting.px(found.height), found.rule == HeightRule.Exactly))
        )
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

  /** The Word profile's views ahead of the standard ones, which show everything else; pictures
    * turned or cropped as their format says (WL11).
    */
  val support: FxViewSupport =
    FxViewSupport(
      blocks = Seq(root, paragraph, heading, list, item, table, row, cell),
      inlines = Seq(FxPictures.inline)
    ) ++
      FxForeignViews.support ++ FxStandardViews.support

object FxDocumentViews:

  /** The theme of a Word document: text black where its colour is automatic, as Word draws it, and
    * the default template's font where a run names none. An application's own page, a dark one for
    * instance, is this theme with other colours (`FxDocumentViews.theme.copy(...)`).
    */
  val theme: FxTheme = FxTheme(
    fontFamily = "Calibri",
    fontSize = FxFormatting.px(Length.points(11)),
    textColor = javafx.scene.paint.Color.BLACK
  )

  /** The views of a profile, sharing its resolver. */
  def of(profile: ember.editor.document.DocumentProfile): FxDocumentViews =
    new FxDocumentViews(profile.resolver, profile.labels)
