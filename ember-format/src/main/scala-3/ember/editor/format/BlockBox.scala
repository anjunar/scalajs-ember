package ember.editor.format

import ember.editor.core.*

/** What of a paragraph's look the paragraphs beside it decide (ECMA-376 part 1, 17.3.1.9 and
  * 17.3.1.24).
  *
  *   - '''Contextual spacing''': a paragraph that has it drops its space before where the paragraph
  *     before it has the same style, and its space after where the one after it has.
  *   - '''Border groups''': paragraphs side by side with the same borders and the same indents
  *     stand in one box. Only the first draws the top border and only the last the bottom one;
  *     between two of them stands the border between, if there is one.
  *
  * Two paragraphs are side by side when they are text blocks next to each other under the same
  * parent: a table or a list between them parts them.
  *
  * @param contextualBefore
  *   the space before is dropped
  * @param contextualAfter
  *   the space after is dropped
  * @param groupedBefore
  *   the paragraph before is of the same border group
  * @param groupedAfter
  *   the paragraph after is of the same border group
  */
final case class BlockSides(
    contextualBefore: Boolean = false,
    contextualAfter: Boolean = false,
    groupedBefore: Boolean = false,
    groupedAfter: Boolean = false
):

  /** Whether the paragraphs beside it change nothing. */
  def isEmpty: Boolean = !contextualBefore && !contextualAfter && !groupedBefore && !groupedAfter

object BlockSides:

  val none: BlockSides = BlockSides()

  /** Whether a paragraph's look can depend on its neighbours at all: whether it has contextual
    * spacing or a border.
    */
  def dependsOnNeighbours(format: ResolvedBlockFormat): Boolean =
    format.contextualSpacing || bordered(format)

  /** The sides of a text block in a document. */
  def of(document: DocumentRead, block: NodeId, context: FormatContext): BlockSides =
    of(document, block, context, context.block(document, block))

  /** The sides of a text block whose resolved formatting is known. */
  def of(
      document: DocumentRead,
      block: NodeId,
      context: FormatContext,
      format: ResolvedBlockFormat
  ): BlockSides =
    if !dependsOnNeighbours(format) then none
    else
      val (before, after) = neighbours(document, block)
      val previous        = before.map(context.block(document, _))
      val next            = after.map(context.block(document, _))
      val sameStyle       = (other: Option[ResolvedBlockFormat]) =>
        format.contextualSpacing && other.exists(_.style == format.style)
      val sameGroup = (other: Option[ResolvedBlockFormat]) =>
        bordered(format) && other.exists(group(_) == group(format))
      BlockSides(sameStyle(previous), sameStyle(next), sameGroup(previous), sameGroup(next))

  /** The text blocks right before and after a block under its parent. */
  def neighbours(document: DocumentRead, block: NodeId): (Option[NodeId], Option[NodeId]) =
    document.parentOf(block) match
      case None         => (None, None)
      case Some(parent) =>
        val siblings                              = document.childrenOf(parent)
        val at                                    = siblings.indexOf(block)
        def textBlock(index: Int): Option[NodeId] =
          siblings.lift(index).filter(id => document.node(id).exists(TextBlocks.isTextBlock))
        if at < 0 then (None, None) else (textBlock(at - 1), textBlock(at + 1))

  private def bordered(format: ResolvedBlockFormat): Boolean =
    format.borderTop.isDefined || format.borderBottom.isDefined || format.borderStart.isDefined ||
      format.borderEnd.isDefined || format.borderBetween.isDefined

  /** What paragraphs of one border group share. */
  private def group(format: ResolvedBlockFormat) = (
    format.borderTop,
    format.borderBottom,
    format.borderStart,
    format.borderEnd,
    format.borderBetween,
    format.indentStart,
    format.indentEnd
  )

/** A paragraph's box as Word draws it: the platform-neutral half of what a view sets, in lengths.
  *
  * From the outside in: the space before and after the box; the distance from the text column's
  * edges to the box's ([[marginStart]], [[marginEnd]], negative where the paragraph reaches into
  * the margin); the borders that are drawn; the inner space between a border and the text (its
  * `space`); the first line's offset from the start indent ([[firstLine]], negative for a hanging
  * indent); the shading, which fills the box inside the borders.
  *
  * Word measures a paragraph's indents to its text and draws a border outside it, at its `space`
  * and its width: [[marginStart]] is the indent less both. Inside a border group (see
  * [[BlockSides]]) the space between two paragraphs is inside the box, so the side borders and the
  * shading run through it: it moves from the space before or after into the inner space.
  */
final case class BlockBox(
    spaceBefore: Length,
    spaceAfter: Length,
    marginStart: Length,
    marginEnd: Length,
    paddingTop: Length,
    paddingBottom: Length,
    paddingStart: Length,
    paddingEnd: Length,
    top: Option[Border],
    bottom: Option[Border],
    start: Option[Border],
    end: Option[Border],
    firstLine: Length,
    shading: Option[Color.Rgb]
)

object BlockBox:

  /** The box of a paragraph with this resolved formatting and these neighbours. */
  def of(format: ResolvedBlockFormat, sides: BlockSides = BlockSides.none): BlockBox =
    val zero                                  = Length.zero
    def reach(border: Option[Border]): Length = border.fold(zero)(b => b.space + b.width)
    def space(border: Option[Border]): Length = border.fold(zero)(_.space)
    val before = if sides.contextualBefore then zero else format.spaceBefore
    val after  = if sides.contextualAfter then zero else format.spaceAfter
    val top    = if sides.groupedBefore then format.borderBetween else format.borderTop
    val bottom = if sides.groupedAfter then None else format.borderBottom
    BlockBox(
      spaceBefore = if sides.groupedBefore then zero else before,
      spaceAfter = if sides.groupedAfter then zero else after,
      marginStart = format.indentStart - reach(format.borderStart),
      marginEnd = format.indentEnd - reach(format.borderEnd),
      paddingTop = space(top) + (if sides.groupedBefore then before else zero),
      paddingBottom = space(bottom) + (if sides.groupedAfter then after else zero),
      paddingStart = space(format.borderStart),
      paddingEnd = space(format.borderEnd),
      top = top,
      bottom = bottom,
      start = format.borderStart,
      end = format.borderEnd,
      firstLine = format.firstLineIndent,
      shading = format.shading
    )

  /** The box of a text block in a document, its neighbours looked at. */
  def of(document: DocumentRead, block: NodeId, context: FormatContext): BlockBox =
    val format = context.block(document, block)
    of(format, BlockSides.of(document, block, context, format))

/** Which paragraphs the paragraphs beside them change (see [[BlockSides]]): the index that reports
  * a paragraph whose neighbour changed, so that the projection draws it again
  * ([[Commit.invalidated]]). Typing a paragraph with the same style as its neighbour under one with
  * contextual spacing changes how that one looks, and the change set names only the new paragraph.
  *
  * The index holds every text block whose look can depend on its neighbours (contextual spacing or
  * a border) with its sides. A commit that changes no text block, no child list and not the sheet
  * returns it as it was, without a look at the formatting.
  */
object BlockNeighbours extends DerivedIndex[Map[NodeId, BlockSides]]:

  val name: String = "ember.format.block-neighbours"

  val initial: Map[NodeId, BlockSides] = Map.empty

  def compute(document: DocumentRead): Map[NodeId, BlockSides] =
    val context = FormatContext.of(document)
    document
      .subtreeOf(document.rootId)
      .flatMap(document.node)
      .filter(TextBlocks.isTextBlock)
      .flatMap(node => entry(document, node.id, context))
      .toMap

  override def update(
      previous: Map[NodeId, BlockSides],
      document: DocumentRead,
      changes: ChangeSet
  ): Map[NodeId, BlockSides] =
    if changes.documentReplaced || StyleUsage.touchesSheet(changes) then compute(document)
    else
      val changed =
        (changes.created.iterator ++ changes.updated ++ changes.moved ++ changes.removed)
          .filter(id => document.node(id).forall(TextBlocks.isTextBlock))
          .toSet
      if changed.isEmpty && changes.childListChanged.isEmpty then previous
      else
        lazy val context = FormatContext.of(document)
        // The changed blocks, their neighbours, and where a child list changed every candidate in
        // it: a removed paragraph leaves two others side by side.
        val near = changed.iterator.flatMap { id =>
          val (before, after) = BlockSides.neighbours(document, id)
          Iterator.single(id) ++ before ++ after
        }
        val listed = changes.childListChanged.iterator
          .flatMap(document.childrenOf)
          .filter(id => previous.contains(id) || changed(id))
        var next = previous
        (near ++ listed).toSet.foreach { id =>
          val now =
            if document.node(id).exists(TextBlocks.isTextBlock) then entry(document, id, context)
            else None
          if next.get(id) != now.map(_._2) then
            next = now.fold(next - id)((key, sides) => next.updated(key, sides))
        }
        if next == previous then previous else next

  private def entry(
      document: DocumentRead,
      block: NodeId,
      context: FormatContext
  ): Option[(NodeId, BlockSides)] =
    val format = context.block(document, block)
    Option.when(BlockSides.dependsOnNeighbours(format))(
      block -> BlockSides.of(document, block, context, format)
    )

  def invalidated(before: Map[NodeId, BlockSides], after: Map[NodeId, BlockSides]): Set[NodeId] =
    if before eq after then Set.empty
    else
      (before.keySet ++ after.keySet).filter { id =>
        before.get(id).getOrElse(BlockSides.none) != after.get(id).getOrElse(BlockSides.none)
      }
