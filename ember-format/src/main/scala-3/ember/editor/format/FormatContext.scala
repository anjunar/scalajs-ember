package ember.editor.format

import ember.editor.core.*
import ember.editor.richtext.*

/** The blocks formatting applies to: paragraphs and headings, the blocks that hold text
  * (docs/WORD-LEVEL-PLAN.md, 5.3.2). Containers (quotes, lists, tables) carry formats of their own
  * vocabularies; styles and the paragraph vocabulary are for these.
  */
object TextBlocks:

  /** Whether the node is a block that holds text. */
  def isTextBlock(node: EditorNode): Boolean = node match
    case _: ParagraphNode | _: HeadingNode => true
    case _                                 => false

  /** The text block a node is or stands in: a run's paragraph, through a link if there is one, the
    * nearest one where a note's paragraph stands in another.
    */
  def blockOf(document: DocumentRead, id: NodeId): Option[NodeId] =
    (id +: document.ancestorsOf(id)).find(candidate => document.node(candidate).exists(isTextBlock))

  /** The text blocks a selection touches, in document order and in one story: the caret's block, or
    * the blocks from the range's first to its last.
    */
  def blocksIn(document: DocumentRead, selection: Option[Selection]): Vector[NodeId] =
    selection match
      case Some(range: RangeSelection) =>
        val (start, end) = range.ordered(document)
        val runs         =
          (for
            first <- Flow.runAtOrAfter(document, start).orElse(Flow.runAtOrBefore(document, start))
            last  <- Flow.runAtOrBefore(document, end).orElse(Some(first))
          yield Flow.runsBetween(document, first, last)).getOrElse(Vector.empty)
        val fromRuns = runs.flatMap(blockOf(document, _)).distinct
        if fromRuns.nonEmpty then fromRuns
        else blockOf(document, pointNode(range.focus)).toVector
      case _ => Vector.empty

  private def pointNode(point: Point): NodeId = point match
    case Point.Text(node, _, _)       => node
    case Point.Children(parent, _, _) => parent

/** The paragraph style of a text block, and a text block in a style (D-WL8).
  *
  * A heading names the style of its level without saying so; a block that names no style has the
  * sheet's default. The other way round, a block in `Heading<n>` is a [[HeadingNode]] of that level
  * where the sheet has the style, and a block in the default style names none.
  */
object ParagraphStyles:

  /** The style a heading's level implies, where the sheet has it. */
  def impliedBy(heading: HeadingNode, sheet: StyleSheet): Option[StyleId] =
    val implied = DefaultTemplate.heading(heading.level.level)
    Option.when(sheet.contains(implied))(implied)

  /** The style the block names, or its heading level implies. */
  def namedBy(node: EditorNode, sheet: StyleSheet): Option[StyleId] = node match
    case heading: HeadingNode =>
      heading.format.get(ParagraphStyle).map(_.style).orElse(impliedBy(heading, sheet))
    case formatted: FormattedNode => formatted.format.get(ParagraphStyle).map(_.style)
    case _                        => None

  /** The style that applies to the block: the one it names, otherwise the sheet's default. */
  def of(node: EditorNode, sheet: StyleSheet): Option[StyleId] =
    namedBy(node, sheet).orElse(sheet.default(StyleKind.Paragraph).map(_.styleId))

  /** The level whose heading a style is, where the sheet has the style. */
  def headingLevelOf(style: StyleId, sheet: StyleSheet): Option[HeadingLevel] =
    if !sheet.contains(style) then None
    else HeadingLevel.values.find(level => DefaultTemplate.heading(level.level) == style)

  /** A text block with these children and this formatting in this style; `None` and the default
    * style are the absence of [[ParagraphStyle]].
    */
  def block(
      id: NodeId,
      children: Vector[NodeId],
      format: FormatSet,
      style: Option[StyleId],
      sheet: StyleSheet
  ): EditorNode =
    val rest  = format - ParagraphStyle.propertyId
    val named = style.filterNot(id => sheet.default(StyleKind.Paragraph).exists(_.styleId == id))
    named match
      case None        => ParagraphNode(id, children, rest)
      case Some(value) =>
        headingLevelOf(value, sheet) match
          case Some(level) => HeadingNode(id, children, level, rest)
          case None        => ParagraphNode(id, children, rest + ParagraphStyle(value))

/** What Enter opens in the Word profile (docs/WORD-LEVEL-PLAN.md, 5.3.7), the [[BlockSplit]] given
  * to `RichText`.
  *
  * Enter at the end of a paragraph opens one in the style's `next`, without the old paragraph's
  * direct formatting, where `next` is another style: after "Heading 1" comes "Normal". Everywhere
  * else the new block goes on in the old one's style: a heading split in two is a heading on both
  * sides. Without a style the rich-text profile's paragraph stands.
  */
object FollowingStyle extends BlockSplit:

  def following(
      document: DocumentRead,
      original: NodeId,
      created: ParagraphNode,
      atEnd: Boolean
  ): EditorNode =
    document.node(original) match
      case Some(block) if TextBlocks.isTextBlock(block) =>
        val sheet = StyleSheet.of(document)
        val style = ParagraphStyles.of(block, sheet)
        val next  = style.flatMap(sheet.style).map(found => found.next.getOrElse(found.styleId))
        next match
          case Some(following) if atEnd && !style.contains(following) =>
            ParagraphStyles.block(created.id, created.children, FormatSet.empty, next, sheet)
          // No style to go by: after a heading comes a paragraph, as in the rich-text profile.
          case None if atEnd => created
          case _             => continued(block, created)
      case _ => created

  private def continued(block: EditorNode, created: ParagraphNode): EditorNode = block match
    case heading: HeadingNode =>
      HeadingNode(created.id, created.children, heading.level, created.format)
    case _ => created

/** The formatting of a document: its style sheet, a resolver over it, and the way from a node to
  * what the resolver reads (docs/WORD-LEVEL-PLAN.md, 5.3.5).
  *
  * A context holds one style sheet and one set of numbering definitions. [[updated]] keeps the
  * context, and with it the resolver's cache, while both are unchanged in a document, which is
  * every keystroke that does not edit a style or a definition.
  *
  * A heading names the style of its level without saying so: `HeadingNode(level)` implies
  * `Heading<level>` when the sheet has it and the heading names no style of its own (D-WL8).
  */
final class FormatContext private (
    val sheet: StyleSheet,
    val resolver: FormatResolver,
    val definitions: NumberingSource,
    numbering: NumberingReader,
    tables: TablePlaceLocator
):

  /** The same context for a later document: itself while the style sheet and the numbering
    * definitions are unchanged.
    */
  def updated(document: DocumentRead): FormatContext =
    val next    = StyleSheet.of(document)
    val defined = numbering.definitions(document)
    if next == sheet && defined == definitions then this
    else
      new FormatContext(
        next,
        FormatResolver(next, defined, typesOf(document), resolver.readings),
        defined,
        numbering,
        tables
      )

  /** The block's own formatting with the style its heading level implies. */
  def ownFormat(node: EditorNode): FormatSet = node match
    case heading: HeadingNode if !heading.format.contains(ParagraphStyle.propertyId) =>
      ParagraphStyles
        .impliedBy(heading, sheet)
        .fold(heading.format)(heading.format + ParagraphStyle(_))
    case formatted: FormattedNode => formatted.format
    case _                        => FormatSet.empty

  /** What the resolver reads of a text block. */
  def paragraphInput(document: DocumentRead, block: NodeId): ParagraphInput =
    ParagraphInput(
      document.node(block).fold(FormatSet.empty)(ownFormat),
      tables.placeOf(document, block),
      numbering.listOf(document, block)
    )

  /** The resolved formatting of a text block. */
  def block(document: DocumentRead, block: NodeId): ResolvedBlockFormat =
    resolver.paragraph(paragraphInput(document, block))

  /** The resolved formatting of a table: its style's for the whole table and its own (5.5). */
  def table(document: DocumentRead, table: NodeId): ResolvedTableFormat =
    val own = document.node(table).fold(FormatSet.empty)(ownFormat)
    resolver.table(own.get(TableStyle).map(_.style), own - TableStyle.propertyId)

  /** The resolved formatting of a table cell, with the regions of its table's style; `None` for a
    * node the table module does not place.
    */
  def cell(document: DocumentRead, cell: NodeId): Option[ResolvedCellFormat] =
    tables
      .placeOf(document, cell)
      .map(place => resolver.cell(place, document.node(cell).fold(FormatSet.empty)(ownFormat)))

  /** The resolved formatting of the row of a table cell; empty outside a table. */
  def row(document: DocumentRead, cell: NodeId, row: NodeId): FormatSet =
    tables
      .placeOf(document, cell)
      .fold(FormatSet.empty)(place =>
        resolver.row(place, document.node(row).fold(FormatSet.empty)(ownFormat))
      )

  /** The resolved formatting of the text at a node, a run or a marked atom, with its own marks. */
  def run(document: DocumentRead, node: NodeId): ResolvedRunFormat =
    val marks = document.node(node) match
      case Some(marked: MarkedNode) => marked.marks
      case _                        => MarkSet.empty
    textWith(document, node, marks)

  /** The resolved formatting of text at a node with these marks of its own: a caret's typing marks.
    */
  def textWith(document: DocumentRead, node: NodeId, marks: MarkSet): ResolvedRunFormat =
    resolver.run(
      TextBlocks.blockOf(document, node).fold(ParagraphInput())(paragraphInput(document, _)),
      RunInput(marks)
    )

  /** Whether the levels below a node's own marks give it a presence mark. */
  def inherited(document: DocumentRead, node: NodeId, mark: MarkId): Boolean =
    val marks = document.node(node) match
      case Some(marked: MarkedNode) => marked.marks
      case _                        => MarkSet.empty
    resolver.inherited(
      TextBlocks.blockOf(document, node).fold(ParagraphInput())(paragraphInput(document, _)),
      RunInput(marks),
      mark
    )

  private def typesOf(document: DocumentRead): MarkTypes =
    document.schema.markTypes.orElse(FormatMarks.types)

object FormatContext:

  /** The context of a document. */
  def of(
      document: DocumentRead,
      numbering: NumberingReader = NumberingReader.head,
      tables: TablePlaceLocator = TablePlaceLocator.none,
      readings: Readings = Readings.recommended
  ): FormatContext =
    val sheet   = StyleSheet.of(document)
    val defined = numbering.definitions(document)
    new FormatContext(
      sheet,
      FormatResolver(
        sheet,
        defined,
        document.schema.markTypes.orElse(FormatMarks.types),
        readings
      ),
      defined,
      numbering,
      tables
    )

/** What the levels below a run give it, for the style-aware toggle of the rich-text profile
  * (docs/WORD-LEVEL-PLAN.md, 5.3.1): the [[MarkResolver]] of the Word profile, injected into
  * `RichText`.
  *
  * It keeps the last [[FormatContext]] and reuses it while the style sheet and the numbering
  * definitions are unchanged. The list and table modules give it what they know of their nodes: the
  * lists a block is an item of ([[NumberingReader]]) and the place of a block in a table
  * ([[TablePlaceLocator]]).
  */
final class FormatMarkResolver(
    numbering: NumberingReader = NumberingReader.head,
    tables: TablePlaceLocator = TablePlaceLocator.none,
    readings: Readings = Readings.recommended
) extends MarkResolver:

  @volatile private var last: Option[FormatContext] = None
  // The document the last context was asked for: the same one is answered without reading its head
  // again, as the views and the toolbar each ask after a change (WL5.6).
  @volatile private var lastRead: (DocumentRead, FormatContext) | Null = null

  /** The context of a document, the last one where its sheet is unchanged. */
  def contextOf(document: DocumentRead): FormatContext =
    val known = lastRead
    if known != null && (known._1 eq document) then known._2
    else
      val context = last match
        case Some(previous) => previous.updated(document)
        case None           => FormatContext.of(document, numbering, tables, readings)
      last = Some(context)
      lastRead = (document, context)
      context

  /** The same resolver reading numbering through `reader`: `NumberingReader.head` for an output
    * that draws no labels and leaves lists to their reader.
    */
  def withNumbering(reader: NumberingReader): FormatMarkResolver =
    FormatMarkResolver(reader, tables, readings)

  def inherited(document: DocumentRead, node: NodeId, mark: MarkId): Boolean =
    contextOf(document).inherited(document, node, mark)
