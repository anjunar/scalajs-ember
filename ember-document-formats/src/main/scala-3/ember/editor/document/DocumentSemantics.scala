package ember.editor.document

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.html.*
import ember.editor.list.{ListItemNode, ListNode, ListNumberings, NumberingLabels}
import ember.editor.richtext.{HeadingNode, ParagraphNode}
import ember.editor.standard.{ListSemantics, ParagraphSemantics, RichTextSemantics, StandardMarkTags, TableFormats}
import ember.editor.table.{TableCellNode, TableNode, TableRowNode, Tables}

/** The HTML of the Word profile's text (docs/WORD-LEVEL-PLAN.md, 5.3.6): paragraphs, headings and
  * runs with their resolved formatting as presentation, as [[FormatCss]] writes it.
  *
  * The tags are those of the rich-text profile; only the presentation is new, and it needs the
  * document: a paragraph's look comes from the styles in the head. So the three override
  * [[HtmlSemantics.shapeIn]]; without a document ([[HtmlSemantics.shapeOf]]) they are the rich-text
  * profile's shapes. A run outside a paragraph or heading, the text of a code block for one, keeps
  * the rich-text profile's shape too: Word's formatting is for text blocks.
  *
  * One instance keeps the [[FormatContext]] of the last document it shaped, and with it the
  * resolver's cache, while the style sheet stays the same: the shapes of one editor or one export
  * come from one context.
  *
  * ==Numbering==
  *
  * In the editor a numbered block shows its label (docs/WORD-LEVEL-PLAN.md, 5.4): the shape names
  * it in `data-ember-label`, which the browser's view draws in front of the first line and the
  * caret cannot enter, and a list with a numbering definition is laid out by its paragraphs, which
  * resolve the level's indents, so that it has no marker and no indent of its own. The export
  * writes lists as HTML lists that the reader numbers, and paragraphs without the indents of a list
  * level, since HTML carries no label (D-WL47).
  *
  * @param contexts
  *   the resolver of the editor, which knows the lists a block is an item of
  * @param labels
  *   where the editor reads the labels
  */
final class DocumentSemantics(
    contexts: FormatMarkResolver = FormatMarkResolver(ListNumberings),
    labels: NumberingLabels = NumberingLabels()
):

  private val exported = contexts.withNumbering(NumberingReader.head)

  private def contextOf(document: DocumentRead, profile: RenderProfile): FormatContext =
    if profile == RenderProfile.Editor then contexts.contextOf(document)
    else exported.contextOf(document)

  /** `data-ember-label`: the label of a numbered block in the editor, with a space behind it where
    * the level says so.
    */
  private def labelOf(
      id: NodeId,
      document: DocumentRead,
      profile: RenderProfile
  ): Option[HtmlAttribute] =
    if profile != RenderProfile.Editor then None
    else
      labels
        .labelOf(document, id)
        .flatMap { label =>
          val text = label.suffix match
            case LevelSuffix.Space => label.text + "\u00a0"
            case _                 => label.text
          HtmlAttribute.parse(DocumentSemantics.LabelAttribute, text)
        }

  /** `lang` of a block whose language is not the document's, and of the root, the document's: so
    * that the browser's spell check and a screen reader read each run in its language (the runs say
    * theirs where it differs from their block's).
    */
  private def languageOf(
      id: NodeId,
      document: DocumentRead,
      profile: RenderProfile
  ): Option[HtmlAttribute] =
    val context = contextOf(document, profile)
    val own     = context.textWith(document, id, MarkSet.empty).language
    val whole   =
      if id == document.rootId then None
      else context.textWith(document, document.rootId, MarkSet.empty).language
    own.filterNot(tag => whole.contains(tag)).flatMap(tag => HtmlAttribute.parse("lang", tag.value))

  private def blockPresentation(
      id: NodeId,
      document: DocumentRead,
      profile: RenderProfile
  ): Vector[CssDeclaration] =
    val context = contextOf(document, profile)
    val base    = context.textWith(document, id, MarkSet.empty)
    val format  = context.block(document, id)
    val box     = BlockBox.of(format, BlockSides.of(document, id, context, format))
    FormatCss.block(format, box, base.font, profile) ++ FormatCss.inherited(base)

  /** A paragraph style as Word's HTML names it, `class="MsoQuote"`, where the paragraph names one
    * other than the default: Word reads its own styles back by these classes, and so does
    * [[DocumentHtmlImport]] for the styles of the default template.
    */
  private def styleClass(
      format: FormatSet,
      document: DocumentRead,
      profile: RenderProfile
  ): Option[HtmlAttribute] =
    format
      .get(ParagraphStyle)
      .map(_.style)
      .filterNot(style =>
        contextOf(document, profile).sheet.default(StyleKind.Paragraph).exists(_.styleId == style)
      )
      .flatMap(style => HtmlAttribute.parse("class", s"Mso${style.value}"))

  val paragraph: HtmlSemantics[ParagraphNode] = new HtmlSemantics[ParagraphNode]:
    val nodeType: NodeType[ParagraphNode] = ParagraphNode

    def shapeOf(node: ParagraphNode, profile: RenderProfile): HtmlShape =
      ParagraphSemantics.paragraph.shapeOf(node, profile)

    override def shapeIn(
        node: ParagraphNode,
        document: DocumentRead,
        profile: RenderProfile
    ): HtmlShape = shapeOf(node, profile) match
      case element: HtmlShape.Element =>
        element.copy(
          attributes = element.attributes ++ styleClass(node.format, document, profile) ++
            labelOf(node.id, document, profile) ++ languageOf(node.id, document, profile),
          presentation = blockPresentation(node.id, document, profile)
        )
      case other => other

  val heading: HtmlSemantics[HeadingNode] = new HtmlSemantics[HeadingNode]:
    val nodeType: NodeType[HeadingNode] = HeadingNode

    def shapeOf(node: HeadingNode, profile: RenderProfile): HtmlShape =
      RichTextSemantics.heading.shapeOf(node, profile)

    // `font-weight: 400` against the user agent's bold `h1`: a heading is bold where its runs
    // are, as their `strong` says.
    override def shapeIn(
        node: HeadingNode,
        document: DocumentRead,
        profile: RenderProfile
    ): HtmlShape = shapeOf(node, profile) match
      case element: HtmlShape.Element =>
        element.copy(
          attributes = element.attributes ++ labelOf(node.id, document, profile) ++
            languageOf(node.id, document, profile),
          presentation =
            blockPresentation(node.id, document, profile) :+ Css.fontWeight(CssFontWeight.Normal)
        )
      case other => other

  val text: HtmlSemantics[TextNode] = new HtmlSemantics[TextNode]:
    val nodeType: NodeType[TextNode] = TextNode

    def shapeOf(node: TextNode, profile: RenderProfile): HtmlShape =
      ParagraphSemantics.text.shapeOf(node, profile)

    override def shapeIn(
        node: TextNode,
        document: DocumentRead,
        profile: RenderProfile
    ): HtmlShape =
      TextBlocks.blockOf(document, node.id) match
        case None        => shapeOf(node, profile)
        case Some(block) =>
          val context = contextOf(document, profile)
          val base    = context.textWith(document, block, MarkSet.empty)
          val run     = context.textWith(document, node.id, node.marks)
          shapeOf(node, profile) match
            case shape: HtmlShape.TextRun =>
              // A language of its own is `lang`, which a screen reader and a spell check read.
              val language = run.language
                .filterNot(tag => base.language.contains(tag))
                .flatMap(tag => HtmlAttribute.parse("lang", tag.value))
              shape.copy(
                attributes = shape.attributes ++ language,
                marks = StandardMarkTags.tagsFor(FormatCss.tags(run)),
                presentation = FormatCss.run(run, base, profile)
              )
            case other => other

  /** The document root. In the editor its blocks stand in a column whose margins add up, as Word
    * spaces paragraphs (space after and space before, not the larger of the two); CSS would
    * collapse them. The export writes the root not at all.
    */
  val root: HtmlSemantics[RootNode] = new HtmlSemantics[RootNode]:
    val nodeType: NodeType[RootNode] = RootNode

    def shapeOf(node: RootNode, profile: RenderProfile): HtmlShape =
      ParagraphSemantics.root.shapeOf(node, profile)

    override def shapeIn(
        node: RootNode,
        document: DocumentRead,
        profile: RenderProfile
    ): HtmlShape =
      shapeOf(node, profile) match
        case element: HtmlShape.Element if profile == RenderProfile.Editor =>
          element.copy(
            attributes = element.attributes ++ languageOf(node.id, document, profile),
            presentation = element.presentation ++ Css.column
          )
        case other => other

  // ---------------------------------------------------------------------------------------
  // Tables (docs/WORD-LEVEL-PLAN.md, 5.5)
  // ---------------------------------------------------------------------------------------

  /** The width, the layout and the place of a table. A table with every column's width is as wide
    * as they are, and its cells say their widths; one without shares the column equally, as Word's
    * new table does (`table-layout: fixed` at 100 %).
    */
  private def tablePresentation(
      node: TableNode,
      document: DocumentRead,
      profile: RenderProfile
  ): Vector[CssDeclaration] =
    val format  = contextOf(document, profile).table(document, node.id).format
    val columns = Tables.grid(document, node.id).fold(0)(_.columns)
    val stated  = format.get(ColumnWidths).map(_.widths).filter(_.length >= columns)
    val width   = format.get(TableWidth).map(_.width) match
      case Some(TableMeasure.Fixed(length))  => Vector(Css.width(length))
      case Some(TableMeasure.Percent(share)) => Vector(Css.widthPercent(share))
      case Some(TableMeasure.Auto)           => Vector.empty
      case None                              =>
        stated match
          case Some(widths) => Vector(Css.width(widths.take(columns).foldLeft(Length.zero)(_ + _)))
          case None         => Vector(Css.widthPercent(100), Css.tableLayout(true))
    val place = format.get(TableAlignment).map(_.align) match
      case Some(TableAlign.Center) => Vector(Css.marginAuto(true), Css.marginAuto(false))
      case Some(TableAlign.End)    => Vector(Css.marginAuto(true))
      case _ => format.get(TableIndent).map(indent => Css.marginStart(indent.length)).toVector
    Css.borderCollapse +: (width ++ place)

  /** A cell's borders, margins, shading, alignment and width, its own laid over its table's and its
    * table style's regions. A cell of a merged area takes the borders of the edges the area meets.
    */
  private def cellPresentation(
      node: TableCellNode,
      document: DocumentRead,
      profile: RenderProfile
  ): Vector[CssDeclaration] =
    if node.covered then Vector.empty else drawn(node, document, profile)

  private def drawn(
      node: TableCellNode,
      document: DocumentRead,
      profile: RenderProfile
  ): Vector[CssDeclaration] =
    val context = contextOf(document, profile)
    val placed  = Tables.contextOfCell(document, node.id)
    val table = placed.fold(FormatSet.empty)(at => context.table(document, at.grid.table.id).format)
    val cell  = context.cell(document, node.id).fold(node.format)(_.format)
    val edges = placed.map { at =>
      val (rows, columns) = at.grid.extentOf(at.row, at.column)
      TableLooks.borders(
        table,
        cell,
        rows.start == 0,
        columns.start == 0,
        rows.last == at.grid.rowCount - 1,
        columns.last == at.grid.columns - 1
      )
    }
    val borders = edges.toVector.flatMap { (top, start, bottom, end) =>
      top.map(side => Css.borderTop(FormatCss.border(side))).toVector ++
        start.map(side => Css.borderStart(FormatCss.border(side))) ++
        bottom.map(side => Css.borderBottom(FormatCss.border(side))) ++
        end.map(side => Css.borderEnd(FormatCss.border(side)))
    }
    val space   = TableLooks.margins(table, cell)
    val padding = Vector(
      Css.paddingTop(space.top),
      Css.paddingStart(space.start),
      Css.paddingBottom(space.bottom),
      Css.paddingEnd(space.end)
    )
    val shading = cell.get(CellShading).map(_.fill).collect { case rgb: Color.Rgb =>
      Css.backgroundColor(FormatCss.color(rgb))
    }
    val align = cell.get(CellVerticalAlignment).map(_.align).collect {
      case VerticalAlign.Center => Css.verticalAlign(CssVerticalAlign.Middle)
      case VerticalAlign.Bottom => Css.verticalAlign(CssVerticalAlign.Bottom)
    }
    val width = placed.flatMap { at =>
      table.get(ColumnWidths).map(_.widths).filter(_.length >= at.grid.columns).map { widths =>
        val (_, columns) = at.grid.extentOf(at.row, at.column)
        Css.width(columns.map(widths).foldLeft(Length.zero)(_ + _))
      }
    }
    borders ++ padding ++ shading ++ align ++ width

  /** A table: its borders collapse into the cells', with its width and its place. */
  val table: HtmlSemantics[TableNode] = new HtmlSemantics[TableNode]:
    val nodeType: NodeType[TableNode] = TableNode

    def shapeOf(node: TableNode, profile: RenderProfile): HtmlShape =
      TableFormats.table.shapeOf(node, profile)

    override def shapeIn(
        node: TableNode,
        document: DocumentRead,
        profile: RenderProfile
    ): HtmlShape = shapeOf(node, profile) match
      case element: HtmlShape.Element =>
        element.copy(presentation =
          element.presentation ++ tablePresentation(node, document, profile)
        )
      case other => other

  /** A row with the height it states. */
  val row: HtmlSemantics[TableRowNode] = new HtmlSemantics[TableRowNode]:
    val nodeType: NodeType[TableRowNode] = TableRowNode

    def shapeOf(node: TableRowNode, profile: RenderProfile): HtmlShape =
      TableFormats.row.shapeOf(node, profile)

    override def shapeIn(
        node: TableRowNode,
        document: DocumentRead,
        profile: RenderProfile
    ): HtmlShape = shapeOf(node, profile) match
      case element: HtmlShape.Element =>
        element.copy(presentation =
          element.presentation ++ node.format.get(RowHeight).map(row => Css.height(row.height))
        )
      case other => other

  /** A table cell with its borders, margins, shading, vertical alignment and width. */
  val cell: HtmlSemantics[TableCellNode] = new HtmlSemantics[TableCellNode]:
    val nodeType: NodeType[TableCellNode] = TableCellNode

    def shapeOf(node: TableCellNode, profile: RenderProfile): HtmlShape =
      TableFormats.cell.shapeOf(node, profile)

    override def shapeIn(
        node: TableCellNode,
        document: DocumentRead,
        profile: RenderProfile
    ): HtmlShape = shapeOf(node, profile) match
      case element: HtmlShape.Element =>
        element.copy(presentation =
          element.presentation ++ cellPresentation(node, document, profile)
        )
      case other => other

  /** Whether Ember lays a list out: in the editor, where it has a numbering definition. */
  private def numbered(list: NodeId, document: DocumentRead, profile: RenderProfile): Boolean =
    profile == RenderProfile.Editor && ListNumberings.definitionOf(document, list)._1.isDefined

  // A column, as the root is, so that the space between two paragraphs of a list adds up as Word
  // spaces them; no margin and no padding, since the paragraphs carry the level's indents.
  private val laidOut: Vector[CssDeclaration] =
    Css.column ++ Vector(Css.marginTop(Length.zero), Css.marginBottom(Length.zero)) :+
      Css.paddingStart(Length.zero)

  /** A list: in the editor one with a numbering definition has no marker and no indent. */
  val list: HtmlSemantics[ListNode] = new HtmlSemantics[ListNode]:
    val nodeType: NodeType[ListNode] = ListNode

    def shapeOf(node: ListNode, profile: RenderProfile): HtmlShape =
      ListSemantics.list.shapeOf(node, profile)

    override def shapeIn(
        node: ListNode,
        document: DocumentRead,
        profile: RenderProfile
    ): HtmlShape = shapeOf(node, profile) match
      case element: HtmlShape.Element if numbered(node.id, document, profile) =>
        element.copy(presentation = element.presentation ++ laidOut)
      case other => other

  /** An item of such a list: a column without the marker of a list item. */
  val item: HtmlSemantics[ListItemNode] = new HtmlSemantics[ListItemNode]:
    val nodeType: NodeType[ListItemNode] = ListItemNode

    def shapeOf(node: ListItemNode, profile: RenderProfile): HtmlShape =
      ListSemantics.item.shapeOf(node, profile)

    override def shapeIn(
        node: ListItemNode,
        document: DocumentRead,
        profile: RenderProfile
    ): HtmlShape = shapeOf(node, profile) match
      case element: HtmlShape.Element
          if document.parentOf(node.id).exists(numbered(_, document, profile)) =>
        element.copy(presentation = element.presentation ++ Css.column)
      case other => other

  /** The shapes of formatted text, numbered lists, the root and tables. */
  val semantics: HtmlSupport =
    HtmlSupport.of(root, paragraph, heading, text, list, item, table, row, cell)

  /** The Word profile's HTML: formatted text before every standard shape, tables included. */
  val everything: HtmlSupport = semantics ++ TableFormats.everything

object DocumentSemantics:

  /** The attribute that names a numbered block's label in the editor. */
  val LabelAttribute: String = "data-ember-label"
