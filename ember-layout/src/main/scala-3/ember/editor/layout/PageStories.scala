package ember.editor.layout

import ember.editor.core.*
import ember.editor.format.FormatContext
import ember.editor.note.{NoteKind, NoteNode}
import ember.editor.section.*

/** The headers and footers one section shows, with the links to earlier sections resolved: for each
  * variant the story a page shows, none for an empty header.
  */
final case class SectionStories(
    headers: Map[HeaderFooterVariant, NodeId] = Map.empty,
    footers: Map[HeaderFooterVariant, NodeId] = Map.empty
)

/** A footnote as the composer sees it: its id and its blocks. */
final case class LayoutNote(note: NodeId, blocks: Vector[LayoutBlock])

/** What pages show besides the body (docs/WORD-LEVEL-PLAN.md, 5.7.6; D-WL161 to D-WL166): the
  * headers and footers of each section, and the footnotes each block of the body refers to.
  * Endnotes are no story of a page: [[LayoutInput.of]] puts their blocks after the last block of
  * the last section.
  *
  * @param sections
  *   by section index, as the input's sections
  * @param footnotes
  *   the footnotes each block of the body refers to, in the order of their references
  * @param oddEven
  *   whether even pages show headers and footers of their own
  */
final case class PageStories(
    sections: Vector[SectionStories] = Vector.empty,
    footnotes: Map[NodeId, Vector[LayoutNote]] = Map.empty,
    oddEven: Boolean = false
):

  /** The body block whose text refers to a note block, for every block of every footnote. */
  lazy val owners: Map[NodeId, NodeId] =
    footnotes.iterator.flatMap((block, notes) => notes.flatMap(_.blocks.map(_.id -> block))).toMap

  /** For every block of every footnote, whether it is the note's first. */
  lazy val firstBlocks: Set[NodeId] =
    footnotes.valuesIterator.flatMap(_.flatMap(_.blocks.headOption.map(_.id))).toSet

  /** Whether a block is a footnote's. */
  def isNoteBlock(block: NodeId): Boolean = owners.contains(block)

  /** The header and footer a page shows (D-WL163): a blank page shows those of the section before
    * the one it leads into, as in Word, where it belongs to that section.
    *
    * @param section
    *   the section the page begins in
    * @param first
    *   whether the page is the first of its section
    */
  def storiesOf(
      section: Int,
      titlePage: Boolean,
      number: Int,
      first: Boolean,
      blank: Boolean
  ): (Option[NodeId], Option[NodeId]) =
    val owner   = if blank && section > 0 then section - 1 else section
    val variant = HeaderFooters.variantOf(titlePage && !blank, oddEven, first && !blank, number)
    sections
      .lift(owner)
      .fold((None, None))(stories => (stories.headers.get(variant), stories.footers.get(variant)))

object PageStories:

  val none: PageStories = PageStories()

  /** The stories of a document's sections and the footnotes of their blocks. */
  def of(document: DocumentRead, context: FormatContext, sections: Vector[Section]): PageStories =
    val variants = HeaderFooterVariant.values.toVector
    def resolved(index: Int, role: HeaderFooterRole): Map[HeaderFooterVariant, NodeId] =
      variants.flatMap { variant =>
        HeaderFooters.storyOf(document, sections, index, role, variant).map(variant -> _.id)
      }.toMap
    PageStories(
      sections.indices.toVector.map(index =>
        SectionStories(
          resolved(index, HeaderFooterRole.Header),
          resolved(index, HeaderFooterRole.Footer)
        )
      ),
      sections.iterator
        .flatMap(_.blocks)
        .flatMap(block =>
          val notes = notesIn(document, block, NoteKind.Footnote)
          Option.when(notes.nonEmpty)(block -> notes.map(layoutNote(document, context, _)))
        )
        .toMap,
      HeaderFooters.oddEven(document)
    )

  /** A footnote with its blocks. */
  def layoutNote(document: DocumentRead, context: FormatContext, note: NoteNode): LayoutNote =
    LayoutNote(note.id, note.children.map(LayoutInput.block(document, context, _)))

  /** The notes of a kind a block's text refers to, in order. */
  def notesIn(document: DocumentRead, block: NodeId, kind: NoteKind): Vector[NoteNode] =
    val found                   = Vector.newBuilder[NoteNode]
    def visit(id: NodeId): Unit = document.node(id) match
      case Some(note: NoteNode)       => if note.kind == kind then found += note
      case Some(_: OpaqueElementNode) => ()
      case Some(element: ElementNode) => element.children.foreach(visit)
      case _                          => ()
    visit(block)
    found.result()

/** What a measurer answers beyond blocks, for the stories of pages (WL6): the height of a header or
  * footer laid out at the body's width, and the line of a block that holds a note's reference. A
  * measurer without it gives pages no header or footer height, and puts the references on the last
  * line of their block.
  */
trait StoryMeasurer:

  /** The height of a header or a footer laid out at a width. */
  def storyHeight(story: NodeId, width: Double): Double

  /** The line of a block, as [[BlockMeasurer.breakPoints]] counts them, that holds a note's
    * reference; `None` where the measurer cannot tell.
    */
  def noteLine(block: NodeId, note: NodeId, width: Double): Option[Int]

/** The note area of a column (D-WL166): the gap above the first note, where the separator is drawn.
  */
object NoteArea:

  /** The gap above the notes of a column: a separator line in the middle of 12 px. */
  val Gap: Double = 12
