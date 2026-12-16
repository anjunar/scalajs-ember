package ember.editor.section

import ember.editor.core.*

/** The page setup of a section with every property resolved (docs/WORD-LEVEL-PLAN.md, 5.2.3): what
  * the page view and the composer read.
  */
final case class PageSetup(
    size: PageSize = PageSize.A4,
    margins: PageMargins = PageMargins.Normal,
    columns: SectionColumns = SectionColumns.one,
    numbering: PageNumbering = PageNumbering(),
    titlePage: Boolean = false,
    verticalAlign: PageAlign = PageAlign.Top
):

  /** The width of the body: the page less its side margins and the gutter. */
  def bodyWidth: Length = size.width - margins.start - margins.end - margins.gutter

  /** The height of the body: the page less its top and bottom margins. */
  def bodyHeight: Length = size.height - margins.top - margins.bottom

  /** The widths of the columns and the spaces between them, from the start edge of the body. Equal
    * columns share what the spaces leave; given widths are taken as they are.
    */
  def columnBoxes: Vector[(Length, Length)] =
    if !columns.equal then
      columns.widths.indices.toVector.map { index =>
        val start = columns.widths.take(index).foldLeft(Length.zero)(_ + _) +
          columns.spaces.take(index).foldLeft(Length.zero)(_ + _)
        (start, columns.widths(index))
      }
    else
      val count = columns.count
      val gaps  = columns.space.toEmu.toLong * (count - 1)
      val width = math.max(1L, (bodyWidth.toEmu.toLong - gaps) / count).toInt
      Vector.tabulate(count)(index =>
        (Length.emu(((width.toLong + columns.space.toEmu) * index).toInt), Length.emu(width))
      )

  /** Every property of this setup, as a section node would hold them. */
  def properties: FormatSet =
    FormatSet.of(
      size,
      margins,
      columns,
      numbering,
      TitlePage(titlePage),
      PageVerticalAlignment(verticalAlign)
    )

  /** This setup with the properties of `format` over it. */
  def over(format: FormatSet): PageSetup =
    PageSetup(
      size = format.get(PageSize).getOrElse(size),
      margins = format.get(PageMargins).getOrElse(margins),
      columns = format.get(SectionColumns).getOrElse(columns),
      numbering = format.get(PageNumbering).getOrElse(numbering),
      titlePage = format.get(TitlePage).fold(titlePage)(_.on),
      verticalAlign = format.get(PageVerticalAlignment).fold(verticalAlign)(_.align)
    )

object PageSetup:

  /** A4 portrait with Word's "Normal" margins, one column, pages numbered 1, 2, 3 (D-WL78). */
  val default: PageSetup = PageSetup()

/** One section of the body.
  *
  * @param index
  *   its place among the sections, from 0
  * @param node
  *   the node that holds its setup: the head's [[FirstSectionNode]] for the first (if the head has
  *   one), else its marker
  * @param start
  *   how it begins; the first section begins the document
  * @param setup
  *   its page setup, resolved
  * @param blocks
  *   the root's children it holds, in order, without its marker
  */
final case class Section(
    index: Int,
    node: Option[NodeId],
    start: SectionStart,
    setup: PageSetup,
    blocks: Vector[NodeId]
)

/** The sections of a document, read from its markers (docs/WORD-LEVEL-PLAN.md, 5.2.3). A property a
  * marker leaves out is that of the section before it, the first section's falls back to
  * [[PageSetup.default]] (D-WL79); how a section begins is its marker's own.
  */
object Sections:

  // The last answer and the document it was read from: the toolbar, the ruler, the status bar and
  // the page views ask about one document after each change, and are answered once (WL5.6). A
  // document never changes, so the same one has the same sections.
  @volatile private var last: (DocumentRead, Vector[Section]) | Null = null

  /** The sections of the body, the first always among them. */
  def of(document: DocumentRead): Vector[Section] =
    val known = last
    if known != null && (known._1 eq document) then known._2
    else
      val read = this.read(document)
      last = (document, read)
      read

  // The sections of a document that [[SectionIndex]] carried over from the one before.
  private[section] def remember(document: DocumentRead, sections: Vector[Section]): Unit =
    last = (document, sections)

  // The sections read from the document itself, past every cache: what the tests hold the index to.
  private[section] def read(document: DocumentRead): Vector[Section] =
    val first    = FirstSectionNode.of(document)
    val children = document.childrenOf(document.rootId)
    val origin   = PageSetup.default.over(first.fold(FormatSet.empty)(_.setup))
    val result   = Vector.newBuilder[Section]
    var index    = 0
    var node     = first.map(_.id)
    var start    = SectionStart.NextPage
    var setup    = origin
    var blocks   = Vector.newBuilder[NodeId]
    children.foreach { child =>
      document.node(child) match
        case Some(marker: SectionNode) =>
          result += Section(index, node, start, setup, blocks.result())
          index += 1
          node = Some(marker.id)
          start = marker.start
          setup = setup.over(marker.setup)
          blocks = Vector.newBuilder[NodeId]
        case _ => blocks += child
    }
    result += Section(index, node, start, setup, blocks.result())
    result.result()

  /** The section a node of the body lies in: the section of the root's child above it. A marker
    * belongs to the section it begins.
    */
  def containing(document: DocumentRead, node: NodeId): Option[Section] =
    topOf(document, node).flatMap(top => holding(of(document), top))

  // Where each child of the root stands, for the last sections asked about: the same sections
  // after a keystroke are not searched block by block again (WL5.6).
  @volatile private var placed: (Vector[Section], Map[NodeId, Int]) | Null = null

  // The section that a marker begins or that holds a block.
  private def holding(sections: Vector[Section], top: NodeId): Option[Section] =
    val known = placed
    val where =
      if known != null && (known._1 eq sections) then known._2
      else
        val made = Map.newBuilder[NodeId, Int]
        sections.foreach { section =>
          section.blocks.foreach(block => made += block -> section.index)
          section.node.foreach(marker => made += marker -> section.index)
        }
        val read = made.result()
        placed = (sections, read)
        read
    where.get(top).flatMap(sections.lift)

  /** The root's child that holds `node`, or `node` itself when it is one. */
  def topOf(document: DocumentRead, node: NodeId): Option[NodeId] =
    if document.parentOf(node).contains(document.rootId) then Some(node)
    else document.ancestorsOf(node).find(id => document.parentOf(id).contains(document.rootId))

  /** The sections a selection touches, in order: from the section of its first end to that of its
    * last; the first section without a selection or where neither end lies in the body.
    */
  def touchedBy(document: DocumentRead, selection: Option[Selection]): Vector[Section] =
    val sections = of(document)
    selection match
      case None        => sections.take(1)
      case Some(value) =>
        val found = ends(value).flatMap(point => sectionAt(document, sections, point))
        if found.isEmpty then sections.take(1)
        else sections.slice(found.map(_.index).min, found.map(_.index).max + 1)

  private def ends(selection: Selection): Vector[Point] = selection match
    case range: RangeSelection => Vector(range.anchor, range.focus)
    case nodes: NodeSelection  => nodes.nodes.toVector.map(node => Point.childrenBefore(node, 0))
    case _                     => Vector.empty

  private def sectionAt(
      document: DocumentRead,
      sections: Vector[Section],
      point: Point
  ): Option[Section] =
    val node = point match
      case Point.Text(node, _, _)           => Some(node)
      case Point.Children(parent, index, _) =>
        if parent == document.rootId then
          document.childrenOf(parent).lift(index).orElse(document.childrenOf(parent).lastOption)
        else Some(parent)
    node.flatMap(topOf(document, _)).flatMap(holding(sections, _))
