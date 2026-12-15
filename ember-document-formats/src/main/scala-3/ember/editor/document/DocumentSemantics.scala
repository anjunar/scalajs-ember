package ember.editor.document

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.html.*
import ember.editor.richtext.{HeadingNode, ParagraphNode}
import ember.editor.standard.{ParagraphSemantics, RichTextSemantics, StandardMarkTags, TableFormats}
import ember.editor.table.TableCellNode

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
  */
final class DocumentSemantics(contexts: FormatMarkResolver = FormatMarkResolver()):

  private def contextOf(document: DocumentRead): FormatContext = contexts.contextOf(document)

  private def blockPresentation(
      id: NodeId,
      document: DocumentRead,
      profile: RenderProfile
  ): Vector[CssDeclaration] =
    val context = contextOf(document)
    val base    = context.textWith(document, id, MarkSet.empty)
    val format  = context.block(document, id)
    val box     = BlockBox.of(format, BlockSides.of(document, id, context, format))
    FormatCss.block(format, box, base.font, profile) ++ FormatCss.inherited(base)

  /** A paragraph style as Word's HTML names it, `class="MsoQuote"`, where the paragraph names one
    * other than the default: Word reads its own styles back by these classes, and so does
    * [[DocumentHtmlImport]] for the styles of the default template.
    */
  private def styleClass(format: FormatSet, document: DocumentRead): Option[HtmlAttribute] =
    format
      .get(ParagraphStyle)
      .map(_.style)
      .filterNot(style =>
        contextOf(document).sheet.default(StyleKind.Paragraph).exists(_.styleId == style)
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
          attributes = element.attributes ++ styleClass(node.format, document),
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
        element.copy(presentation =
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
          val context = contextOf(document)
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
          element.copy(presentation = element.presentation ++ Css.column)
        case other => other

  /** A table cell with its shading and the vertical alignment of its content. */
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
        val shading = node.format.get(CellShading).map(_.fill).collect { case rgb: Color.Rgb =>
          Css.backgroundColor(FormatCss.color(rgb))
        }
        val align = node.format.get(CellVerticalAlignment).map(_.align).collect {
          case VerticalAlign.Center => Css.verticalAlign(CssVerticalAlign.Middle)
          case VerticalAlign.Bottom => Css.verticalAlign(CssVerticalAlign.Bottom)
        }
        element.copy(presentation = element.presentation ++ shading ++ align)
      case other => other

  /** The shapes of formatted text, the root and table cells. */
  val semantics: HtmlSupport = HtmlSupport.of(root, paragraph, heading, text, cell)

  /** The Word profile's HTML: formatted text before every standard shape, tables included. */
  val everything: HtmlSupport = semantics ++ TableFormats.everything
