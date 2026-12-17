package ember.editor.layout

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.note.NoteKind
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

/** What the composer composes: the sections of a body with their blocks, and what pages show
  * besides them ([[stories]], WL6).
  */
final case class LayoutInput(sections: Vector[LayoutSection]):

  // The stories of the pages; not a field of the case class, so that 3.0's constructor stays.
  private var storyValue: PageStories = PageStories.none

  /** The headers, footers and footnotes of the pages (WL6); none unless given. */
  def stories: PageStories = storyValue

  /** The same sections with these stories. */
  def withStories(stories: PageStories): LayoutInput =
    val copy = LayoutInput(sections)
    copy.known = known
    copy.storyValue = stories
    copy

  // The input this one was made from with the same blocks in the same order and the same sections,
  // so that an edit inside a block does not count them again ([[LayoutInputs]]).
  private var known: LayoutInput | Null = null

  /** Every block in order. */
  lazy val order: Vector[NodeId] =
    val same = known
    if same != null then same.order else sections.flatMap(_.blocks.map(_.id))

  /** Where each block stands in [[order]]. */
  lazy val positions: Map[NodeId, Int] =
    val same = known
    if same != null then same.positions else order.zipWithIndex.toMap

  /** The sections without their blocks: what a layout keeps to know whether it was made for the
    * same pages.
    */
  lazy val signature: Vector[LayoutSection] =
    val same = known
    if same != null then same.signature else sections.map(_.copy(blocks = Vector.empty))

  // The same blocks as `other`, in the same order and the same sections, with other rules or kinds.
  // The first of such inputs answers for all of them, so that no chain of inputs is kept.
  private[layout] def sameOrderAs(other: LayoutInput): LayoutInput =
    known = other.flat
    this

  // This input with what it read, standing alone.
  private def flat: LayoutInput =
    val same = known
    if same == null then this else same

object LayoutInput:

  /** The sections of a document with the rules of their blocks, read from the resolved formats. */
  def of(document: DocumentRead, context: FormatContext): LayoutInput =
    of(document, context, Sections.of(document))

  /** The given sections with the rules of their blocks, the stories of their pages (WL6) and the
    * blocks of the endnotes after the last block of the last section (D-WL166).
    */
  def of(document: DocumentRead, context: FormatContext, sections: Vector[Section]): LayoutInput =
    val endnotes = endnoteBlocks(document, sections)
    LayoutInput(sections.map { section =>
      val setup = section.setup
      LayoutSection(
        section.node,
        section.start,
        PageGeometry.of(setup),
        setup.columnBoxes.map((x, width) => ColumnBox(Px.of(x), Px.of(width))),
        setup.numbering,
        setup.titlePage,
        setup.verticalAlign,
        section.blocks.map(block(document, context, _)) ++
          (if section.index == sections.length - 1 then endnotes.map(block(document, context, _))
           else Vector.empty)
      )
    }).withStories(PageStories.of(document, context, sections))

  /** The blocks of the endnotes of a body, in the order of their references. */
  def endnoteBlocks(document: DocumentRead, sections: Vector[Section]): Vector[NodeId] =
    sections
      .flatMap(_.blocks)
      .flatMap(PageStories.notesIn(document, _, NoteKind.Endnote))
      .flatMap(_.children)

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

/** A layout input kept from one change of a document to the next (WL5.6): what a keystroke changes
  * is read again, not the whole body.
  *
  * Everything is read again when the format context is another one (a style or a numbering
  * definition changed), when the root's children are another vector, when the first section
  * changed, or when a touched child of the root is or was a marker. Otherwise only the touched
  * blocks are: the rules of a block come from its own subtree and the context, and a change
  * elsewhere that alters them, such as a list's numbering, names the block among the commit's
  * invalidated nodes. One per view; not shared between threads.
  */
final class LayoutInputs:

  private var last: LayoutInput | Null          = null
  private var lastContext: FormatContext | Null = null
  private var lastChildren: Vector[NodeId]      = Vector.empty
  private var lastFirst: Option[EditorNode]     = None
  private var markers: Set[NodeId]              = Set.empty
  private var places: Map[NodeId, (Int, Int)]   = Map.empty
  // The markers as they were read: a marker that is the same object changed only inside its headers
  // and footers, which the composer measures itself (WL6).
  private var markerNodes: Map[NodeId, EditorNode] = Map.empty
  // The endnotes of each block that has some, with their blocks: another set reads everything again.
  private var endnotes: Map[NodeId, Vector[(NodeId, Vector[NodeId])]] = Map.empty

  /** The input of `document`: `touched` are the root's children changed since the last call. */
  def of(document: DocumentRead, context: FormatContext, touched: Set[NodeId]): LayoutInput =
    val known    = last
    val children = document.childrenOf(document.rootId)
    val first    = FirstSectionNode.of(document)
    val same     =
      known != null && (lastContext eq context) && (lastChildren eq children) &&
        sameNode(lastFirst, first) &&
        // A marker that changed is among the touched children: no marker needs to be looked up.
        touched.forall(id =>
          if markers(id) then
            document.node(id).exists(node => markerNodes.get(id).exists(_ eq node))
          else
            !document.node(id).exists(_.isInstanceOf[SectionNode]) &&
            endnotesOf(document, id) == endnotes.getOrElse(id, Vector.empty)
        )
    val result =
      if !same then
        val fresh = LayoutInput.of(document, context, Sections.of(document))
        places = fresh.sections.zipWithIndex.flatMap { (section, s) =>
          section.blocks.zipWithIndex.map((block, b) => block.id -> (s, b))
        }.toMap
        markers = fresh.sections.flatMap(_.node).toSet
        markerNodes = markers.iterator.flatMap(id => document.node(id).map(id -> _)).toMap
        endnotes = fresh.sections
          .flatMap(_.blocks)
          .iterator
          .map(block => block.id -> endnotesOf(document, block.id))
          .filter(_._2.nonEmpty)
          .toMap
        fresh
      else
        // A touched block's endnotes are read again with it; they are the same notes (see `same`).
        val noted =
          touched.iterator.flatMap(id => endnotes.getOrElse(id, Vector.empty)).flatMap(_._2)
        val again =
          (touched.iterator ++ noted).flatMap(id => places.get(id).map(id -> _)).toVector.distinct
        val stories = withFootnotes(known.stories, document, context, touched)
        if again.isEmpty then if stories eq known.stories then known else known.withStories(stories)
        else
          // Only the sections of the touched blocks are made again.
          val sections =
            again.groupBy(_._2._1).foldLeft(known.sections) { case (all, (s, blocks)) =>
              val section = all(s)
              all.updated(
                s,
                section.copy(blocks = blocks.foldLeft(section.blocks) {
                  case (inner, (id, (_, b))) =>
                    inner.updated(b, LayoutInput.block(document, context, id))
                })
              )
            }
          LayoutInput(sections).sameOrderAs(known).withStories(stories)
    last = result
    lastContext = context
    lastChildren = children
    lastFirst = first
    result

  private def endnotesOf(document: DocumentRead, block: NodeId): Vector[(NodeId, Vector[NodeId])] =
    PageStories.notesIn(document, block, NoteKind.Endnote).map(note => note.id -> note.children)

  // The footnotes of the touched blocks read again; the same stories where none has or had one.
  private def withFootnotes(
      stories: PageStories,
      document: DocumentRead,
      context: FormatContext,
      touched: Set[NodeId]
  ): PageStories =
    val read = touched.iterator
      .filter(places.contains)
      .map(id =>
        id -> PageStories
          .notesIn(document, id, NoteKind.Footnote)
          .map(PageStories.layoutNote(document, context, _))
      )
      .filter((id, notes) => notes.nonEmpty || stories.footnotes.contains(id))
      .toVector
    if read.isEmpty then stories
    else
      stories.copy(footnotes = read.foldLeft(stories.footnotes) { case (all, (id, notes)) =>
        if notes.isEmpty then all - id else all.updated(id, notes)
      })

  private def sameNode(a: Option[EditorNode], b: Option[EditorNode]): Boolean = (a, b) match
    case (Some(x), Some(y)) => x eq y
    case (None, None)       => true
    case _                  => false

  /** Forgets the input: the next call reads everything. */
  def clear(): Unit =
    last = null
    lastContext = null
    lastChildren = Vector.empty
    lastFirst = None
    markers = Set.empty
    markerNodes = Map.empty
    endnotes = Map.empty
    places = Map.empty
