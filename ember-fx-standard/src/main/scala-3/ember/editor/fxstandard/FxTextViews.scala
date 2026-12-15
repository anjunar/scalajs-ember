package ember.editor.fxstandard

import ember.editor.code.*
import ember.editor.core.*
import ember.editor.fx.*
import ember.editor.richtext.*
import javafx.geometry.Insets
import javafx.scene.text.TextAlignment

/** The text blocks of the standard nodes: paragraph, heading and code block, each one
  * [[FxTextBlock]].
  *
  * They accept each other's blocks -- a paragraph that becomes a heading keeps its `TextFlow` and
  * is drawn in the heading's style -- except where the frame differs: a code block has a caption
  * for its language, the others none.
  */
object FxParagraphView extends FxNodeView[ParagraphNode]:

  val nodeType: NodeType[ParagraphNode] = ParagraphNode

  def create(node: ParagraphNode, context: FxViewContext): FxView =
    new FxTextBlock(node.id, context, FxBlockStyle())

  def accepts(view: FxView, node: ParagraphNode): Boolean = FxTextViews.plainBlock(view)

  def update(view: FxView, node: ParagraphNode, context: FxViewContext): Unit =
    FxTextViews.restyle(view, FxBlockStyle())

object FxHeadingView extends FxNodeView[HeadingNode]:

  val nodeType: NodeType[HeadingNode] = HeadingNode

  /** The font size of a heading level, relative to body text. */
  def scale(level: HeadingLevel): Double = level match
    case HeadingLevel.H1 => 2.0
    case HeadingLevel.H2 => 1.6
    case HeadingLevel.H3 => 1.35
    case HeadingLevel.H4 => 1.15
    case HeadingLevel.H5 => 1.0
    case HeadingLevel.H6 => 0.9

  def style(node: HeadingNode): FxBlockStyle =
    FxBlockStyle(
      text = FxTextStyle(bold = true, scale = scale(node.level)),
      padding = new Insets(6 * scale(node.level), 0, 2, 0)
    )

  def create(node: HeadingNode, context: FxViewContext): FxView =
    new FxTextBlock(node.id, context, style(node))

  def accepts(view: FxView, node: HeadingNode): Boolean = FxTextViews.plainBlock(view)

  def update(view: FxView, node: HeadingNode, context: FxViewContext): Unit =
    FxTextViews.restyle(view, style(node))

/** A code block: monospace on the theme's code background, its language as a caption. */
object FxCodeBlockView extends FxNodeView[CodeBlockNode]:

  val nodeType: NodeType[CodeBlockNode] = CodeBlockNode

  val style: FxBlockStyle =
    FxBlockStyle(
      text = FxTextStyle(monospace = true, scale = 0.93),
      padding = new Insets(8, 10, 8, 10),
      alignment = TextAlignment.LEFT
    )

  def create(node: CodeBlockNode, context: FxViewContext): FxView =
    val block = new FxTextBlock(
      node.id,
      context,
      style.copy(background = Some(context.theme.codeBackground)),
      captioned = true
    )
    block.setCaption(language(node))
    block

  def accepts(view: FxView, node: CodeBlockNode): Boolean = view match
    case block: FxTextBlock => block.captioned
    case _                  => false

  def update(view: FxView, node: CodeBlockNode, context: FxViewContext): Unit =
    view match
      case block: FxTextBlock =>
        block.setStyle(style.copy(background = Some(context.theme.codeBackground)))
        block.setCaption(language(node))
      case _ => ()

  /** The language a code block names, as its caption says it. */
  def language(node: CodeBlockNode): String = node.info.language.map(_.value).getOrElse("")

/** How the standard marks draw: strong bold, emphasis italic, underline and strike as they say,
  * inline code monospace in the theme's code colour.
  */
object FxStandardMarks:

  val styles: Vector[FxMarkStyle] = Vector(
    FxMarkStyle(StandardMarks.Strong.markId, _.copy(bold = true)),
    FxMarkStyle(StandardMarks.Emphasis.markId, _.copy(italic = true)),
    FxMarkStyle(StandardMarks.Underline.markId, _.copy(underline = true)),
    FxMarkStyle(StandardMarks.Strike.markId, _.copy(strikethrough = true)),
    FxMarkStyle(
      StandardMarks.InlineCode.markId,
      _.copy(monospace = true, color = FxTextColor.Code)
    )
  )

/** A line break inside a block: one `\n` in its flow, soft or hard alike. */
object FxBreakView extends FxInlineView[BreakNode]:

  val nodeType: NodeType[BreakNode] = BreakNode

  override def atom(node: BreakNode, style: FxTextStyle, context: FxViewContext): FxInline =
    FxInline.Character('\n')

private[fxstandard] object FxTextViews:

  def plainBlock(view: FxView): Boolean = view match
    case block: FxTextBlock => !block.captioned
    case _                  => false

  def restyle(view: FxView, style: FxBlockStyle): Unit = view match
    case block: FxTextBlock => block.setStyle(style)
    case _                  => ()
