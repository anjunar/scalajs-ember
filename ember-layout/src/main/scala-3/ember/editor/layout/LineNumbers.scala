package ember.editor.layout

import ember.editor.core.*
import ember.editor.format.FormatContext
import ember.editor.richtext.{HeadingNode, ParagraphNode}
import ember.editor.section.*

/** The number of one line as its page shows it (docs/WORD-LEVEL-PLAN.md, 5.7.10; WL9).
  *
  * @param page
  *   the page's index
  * @param number
  *   the line's number
  * @param end
  *   where the number ends, from the start edge of the page's body: the column's start edge less
  *   the distance of the section's line numbers, so mostly in the margin
  * @param top
  *   the top of the line's box, from the top of the page's body
  * @param bottom
  *   its bottom
  */
final case class LineLabel(page: Int, number: Int, end: Double, top: Double, bottom: Double)

/** The line numbers of a layout: which lines of each page show which number. Computed beside the
  * composer, from its pages and the lines the measurer gives, so that `PageLayout` stays as 3.0
  * made it; a view draws the labels where they say.
  *
  * Lines are counted column by column, from the top, as Word counts them: the lines of a text block
  * that [[counted]] lets count, in a section whose [[LineNumbering]] is on. A table's rows, a rule
  * or a picture standing alone, and the notes at the foot of a column are not counted.
  */
object LineNumbers:

  /** The labels of every page, in page order, each page's from the top of its columns.
    *
    * @param numbering
    *   the line numbers of each section of `input`, by index
    * @param counted
    *   whether the lines of a block count; the blocks of notes never do
    */
  def of(
      layout: PageLayout,
      input: LayoutInput,
      measurer: BlockMeasurer,
      numbering: Vector[LineNumbering],
      counted: NodeId => Boolean
  ): Vector[Vector[LineLabel]] =
    if !numbering.exists(_.on) then layout.pages.map(_ => Vector.empty)
    else
      val text = input.sections.iterator
        .flatMap(_.blocks)
        .collect { case block if block.kind == BlockKind.Text => block.id }
        .toSet
      val notes          = input.stories
      var count          = 0
      var lastSection    = -1
      var lastPage       = -1
      var numberedBefore = false
      layout.pages.map { page =>
        val labels = Vector.newBuilder[LineLabel]
        page.regions.foreach { region =>
          val lines = numbering.lift(region.section).getOrElse(LineNumbering.off)
          if lines.on then
            val restart = !numberedBefore || (lines.restart match
              case LineNumberRestart.EachPage    => page.index != lastPage
              case LineNumberRestart.EachSection => region.section != lastSection
              case LineNumberRestart.Continuous  => false)
            if restart then count = 0
            numberedBefore = true
            lastPage = page.index
            val distance = Px.of(lines.distance.getOrElse(LineNumbering.AutomaticDistance))
            region.columns.foreach { column =>
              column.fragments.foreach { fragment =>
                if text(fragment.block) && !notes.isNoteBlock(fragment.block) &&
                  counted(fragment.block)
                then
                  val points = measurer.breakPoints(fragment.block, column.box.width)
                  val to     = math.min(fragment.to.getOrElse(points.length), points.length)
                  (fragment.from until to).foreach { line =>
                    val point = points(line)
                    count += 1
                    val number = lines.start - 1 + count
                    if lines.shows(number) then
                      val shift = fragment.top + fragment.header - fragment.offset
                      labels += LineLabel(
                        page.index,
                        number,
                        column.box.x - distance,
                        point.top + shift,
                        point.bottom + shift
                      )
                  }
              }
            }
          lastSection = region.section
        }
        labels.result()
      }

  /** The labels of every page of a body, its sections' line numbers read from the document: the
    * sections of `input` are those of [[Sections.of]], matched by their nodes. No page has any
    * where no section numbers its lines, and nothing is measured then.
    */
  def of(
      layout: PageLayout,
      input: LayoutInput,
      measurer: BlockMeasurer,
      document: DocumentRead,
      context: FormatContext
  ): Vector[Vector[LineLabel]] =
    val all = LineNumbering.of(document)
    if !all.exists(_.on) then layout.pages.map(_ => Vector.empty)
    else
      val bySection = Sections.of(document).map(_.node).zip(all).toMap
      val numbering =
        input.sections.map(section => bySection.getOrElse(section.node, LineNumbering.off))
      of(layout, input, measurer, numbering, counted(document, context))

  /** Whether the lines of a block of the body count: a paragraph or heading unless its format
    * suppresses them ([[SuppressLineNumbers]]); a list or a quote unless every paragraph in it
    * does. A block that is not a child of the root, a note's, never counts.
    */
  def counted(document: DocumentRead, context: FormatContext): NodeId => Boolean =
    def suppressed(id: NodeId): Boolean =
      context.block(document, id).format.get(SuppressLineNumbers).exists(_.on)
    def textual(id: NodeId): Boolean = document.node(id).exists {
      case _: ParagraphNode | _: HeadingNode => true
      case _                                 => false
    }
    block =>
      document.parentOf(block).contains(document.rootId) && {
        if textual(block) then !suppressed(block)
        else
          val inside = document.subtreeOf(block).filter(textual).toVector
          inside.isEmpty || !inside.forall(suppressed)
      }
