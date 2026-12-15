package ember.editor.document

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.html.*
import ember.editor.richtext.{HeadingNode, ParagraphNode}
import ember.editor.standard.{ParagraphSemantics, RichTextSemantics, StandardMarkTags, TableFormats}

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
    FormatCss.block(context.block(document, id), base.font, profile) ++ FormatCss.inherited(base)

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
        element.copy(presentation = blockPresentation(node.id, document, profile))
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
                presentation = FormatCss.run(run, base)
              )
            case other => other

  /** The three shapes of formatted text. */
  val semantics: HtmlSupport = HtmlSupport.of(paragraph, heading, text)

  /** The Word profile's HTML: formatted text before every standard shape, tables included. */
  val everything: HtmlSupport = semantics ++ TableFormats.everything
