package ember.editor.layout

import ember.editor.core.*
import ember.editor.format.NumberFormat
import ember.editor.section.*

import scala.collection.mutable

/** A measurer with fixed metrics, and small pages, for the composer's tests: a block is `lines`
  * lines of 20 px, or as many lines as its `chars` take at 10 px a character in the width it is
  * measured at.
  */
object LayoutTestKit:

  final case class Spec(
      lines: Int = 1,
      chars: Option[Int] = None,
      lineHeight: Double = 20,
      spaceBefore: Double = 0,
      spaceAfter: Double = 0,
      forced: Map[Int, ForcedBreak] = Map.empty,
      headers: Int = 0
  ):
    def linesAt(width: Double): Int =
      chars.fold(lines)(count => math.max(1, math.ceil(count * 10 / width).toInt))

  final class FixedMeasurer(specs: Map[NodeId, Spec]) extends BlockMeasurer:

    /** The blocks whose lines were asked for, in order. */
    val asked: mutable.ArrayBuffer[NodeId] = mutable.ArrayBuffer.empty

    private def spec(block: NodeId): Spec = specs.getOrElse(block, Spec())

    def extent(block: NodeId, width: Double): BlockExtent =
      val value = spec(block)
      BlockExtent(
        value.spaceBefore + value.linesAt(width) * value.lineHeight + value.spaceAfter,
        value.spaceBefore,
        value.spaceAfter
      )

    def breakPoints(block: NodeId, width: Double): IndexedSeq[BreakPoint] =
      asked += block
      val value = spec(block)
      (0 until value.linesAt(width)).map(line =>
        BreakPoint(
          value.spaceBefore + line * value.lineHeight,
          value.spaceBefore + (line + 1) * value.lineHeight,
          value.forced.get(line),
          line < value.headers
        )
      )

  /** A page 300 by 260 px with margins of 30: a body 240 wide and 200 high, ten lines. */
  val small: PageGeometry = PageGeometry(300, 260, 30, 30, 30, 30)

  def id(name: String): NodeId = NodeId(name)

  def text(name: String, rules: BlockRules = BlockRules(), forced: Boolean = false): LayoutBlock =
    LayoutBlock(id(name), BlockKind.Text, rules, forced)

  def rows(name: String): LayoutBlock = LayoutBlock(id(name), BlockKind.Rows)

  def atom(name: String): LayoutBlock = LayoutBlock(id(name), BlockKind.Atom)

  def section(
      blocks: Vector[LayoutBlock],
      start: SectionStart = SectionStart.NextPage,
      columns: Int = 1,
      geometry: PageGeometry = small,
      numbering: PageNumbering = PageNumbering(),
      align: PageAlign = PageAlign.Top,
      node: Option[String] = None
  ): LayoutSection =
    val gap   = 20.0
    val width = (geometry.bodyWidth - gap * (columns - 1)) / columns
    LayoutSection(
      node.map(id),
      start,
      geometry,
      Vector.tabulate(columns)(index => ColumnBox(index * (width + gap), width)),
      numbering,
      titlePage = false,
      align,
      blocks
    )

  def compose(specs: Map[String, Spec], sections: LayoutSection*): PageLayout =
    PageComposer.compose(
      LayoutInput(sections.toVector),
      FixedMeasurer(specs.map((k, v) => id(k) -> v))
    )

  def single(specs: (String, Spec)*): PageLayout =
    compose(specs.toMap, section(specs.map((name, _) => text(name)).toVector))

  /** The pages as `[part, part | part]`: each page's parts, columns split by `|`, regions by `/`.
    */
  def outline(layout: PageLayout): String =
    layout.pages
      .map { page =>
        val regions = page.regions.map(region =>
          region.columns
            .map(
              _.fragments
                .map(fragment =>
                  if fragment.isWhole then fragment.block.value
                  else
                    s"${fragment.block.value}${fragment.from}-${fragment.to.fold("")(_.toString)}"
                )
                .mkString(" ")
            )
            .mkString(" | ")
        )
        val body = if page.blank then "blank" else regions.mkString(" / ")
        s"${page.number}[$body]"
      }
      .mkString(" ")

  val roman: NumberFormat = NumberFormat.LowerRoman
