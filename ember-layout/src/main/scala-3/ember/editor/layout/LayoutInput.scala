package ember.editor.layout

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.richtext.*
import ember.editor.section.*

/** How the composer may break a block. */
enum BlockKind:

  /** Between lines, with widow and orphan control: a paragraph, a list, a quote, a code block. */
  case Text

  /** Between rows, with repeated header rows: a table. Rows themselves split in WL9. */
  case Rows

  /** Not at all: a rule, a picture on its own. Taller than a page, it is clipped. */
  case Atom

/** The rules of a block's resolved paragraph format that decide where pages break. */
final case class BlockRules(
    keepWithNext: Boolean = false,
    keepLines: Boolean = false,
    widowControl: Boolean = true,
    pageBreakBefore: Boolean = false
)

/** A block of the body as the composer sees it.
  *
  * @param forced
  *   whether its text holds a page or column break, so that its lines are needed even where it fits
  */
final case class LayoutBlock(
    id: NodeId,
    kind: BlockKind = BlockKind.Text,
    rules: BlockRules = BlockRules(),
    forced: Boolean = false
)

/** A page's measures in pixels: the paper, and the body between the margins. */
final case class PageGeometry(
    width: Double,
    height: Double,
    top: Double,
    bottom: Double,
    start: Double,
    end: Double,
    header: Double = 0,
    footer: Double = 0
):

  def bodyWidth: Double  = width - start - end
  def bodyHeight: Double = height - top - bottom

object PageGeometry:

  /** The pixels of a section's page setup; the gutter is added to the start margin. */
  def of(setup: PageSetup): PageGeometry =
    val margins = setup.margins
    PageGeometry(
      Px.of(setup.size.width),
      Px.of(setup.size.height),
      Px.of(margins.top),
      Px.of(margins.bottom),
      Px.of(margins.start) + Px.of(margins.gutter),
      Px.of(margins.end),
      Px.of(margins.header),
      Px.of(margins.footer)
    )

/** A column of a section's body: its start edge from the body's and its width. */
final case class ColumnBox(x: Double, width: Double)

/** A section as the composer sees it. */
final case class LayoutSection(
    node: Option[NodeId],
    start: SectionStart,
    geometry: PageGeometry,
    columns: Vector[ColumnBox],
    numbering: PageNumbering,
    titlePage: Boolean,
    verticalAlign: PageAlign,
    blocks: Vector[LayoutBlock]
)

/** What the composer composes: the sections of a body with their blocks. */
final case class LayoutInput(sections: Vector[LayoutSection]):

  /** Every block in order. */
  lazy val order: Vector[NodeId] = sections.flatMap(_.blocks.map(_.id))

object LayoutInput:

  /** The sections of a document with the rules of their blocks, read from the resolved formats. */
  def of(document: DocumentRead, context: FormatContext): LayoutInput =
    LayoutInput(Sections.of(document).map { section =>
      val setup = section.setup
      LayoutSection(
        section.node,
        section.start,
        PageGeometry.of(setup),
        setup.columnBoxes.map((x, width) => ColumnBox(Px.of(x), Px.of(width))),
        setup.numbering,
        setup.titlePage,
        setup.verticalAlign,
        section.blocks.map(block(document, context, _))
      )
    })

  /** One block: its kind, the rules of its own format or, for a container, of its first and last
    * paragraph.
    */
  def block(document: DocumentRead, context: FormatContext, id: NodeId): LayoutBlock =
    def rules(of: NodeId): FormatSet = context.block(document, of).format
    def on[P <: FormatProperty](format: FormatSet, key: PropertyKey[P])(value: P => Boolean) =
      format.get(key).exists(value)
    def textBlocks: Vector[NodeId] =
      document
        .subtreeOf(id)
        .filter(node =>
          document.node(node).exists {
            case _: ParagraphNode | _: HeadingNode => true
            case _                                 => false
          }
        )
        .toVector
    val forced = document.subtreeOf(id).flatMap(document.node).exists {
      case BreakNode(_, BreakKind.Page | BreakKind.Column, _) => true
      case _                                                  => false
    }
    document.node(id) match
      case Some(_: ParagraphNode | _: HeadingNode) =>
        val format = rules(id)
        LayoutBlock(
          id,
          BlockKind.Text,
          BlockRules(
            keepWithNext = on(format, KeepWithNext)(_.on),
            keepLines = on(format, KeepLines)(_.on),
            widowControl = format.get(WidowControl).forall(_.on),
            pageBreakBefore = on(format, PageBreakBefore)(_.on)
          ),
          forced
        )
      case Some(_: AtomNode | _: ThematicBreakNode | _: OpaqueElementNode) =>
        LayoutBlock(id, BlockKind.Atom)
      case Some(node) =>
        val inner = textBlocks
        val first = inner.headOption.map(rules)
        val last  = inner.lastOption.map(rules)
        LayoutBlock(
          id,
          if node.isInstanceOf[StructuralElementNode] then BlockKind.Rows else BlockKind.Text,
          BlockRules(
            keepWithNext = last.exists(on(_, KeepWithNext)(_.on)),
            widowControl = first.forall(_.get(WidowControl).forall(_.on)),
            pageBreakBefore = first.exists(on(_, PageBreakBefore)(_.on))
          ),
          forced
        )
      case None => LayoutBlock(id, BlockKind.Atom)
