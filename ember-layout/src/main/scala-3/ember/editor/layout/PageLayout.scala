package ember.editor.layout

import ember.editor.core.*
import ember.editor.format.NumberFormat

/** The part of a block that stands in one column of one page (docs/WORD-LEVEL-PLAN.md, 5.7.2).
  *
  * @param part
  *   0 for the first part of a block, 1 for the second, ...
  * @param from
  *   the first line or row of the part
  * @param to
  *   the line or row the next part begins with, or `None` when this part runs to the block's end
  * @param top
  *   where the part stands, from the top of the page's body
  * @param height
  *   how high it is on the page, a repeated table header included
  * @param offset
  *   where in the block's box the part begins: 0 for a whole block, its space before where a
  *   natural break left that out, the top of line `from` for a later part
  * @param header
  *   the height of a table's header rows repeated above the part, 0 for none
  */
final case class Fragment(
    block: NodeId,
    part: Int,
    from: Int,
    to: Option[Int],
    top: Double,
    height: Double,
    offset: Double = 0,
    header: Double = 0
):

  /** Whether the whole block stands here. */
  def isWhole: Boolean = part == 0 && to.isEmpty

  def bottom: Double = top + height

/** One column of a region, with the parts that stand in it. */
final case class Column(box: ColumnBox, fragments: Vector[Fragment])

/** A stretch of a page's body that one section fills with its columns. A page holds several when
  * continuous section breaks stand on it.
  */
final case class Region(section: Int, top: Double, height: Double, columns: Vector[Column]):

  def fragments: Vector[Fragment] = columns.flatMap(_.fragments)

/** One page.
  *
  * @param number
  *   the number the page shows; [[format]] says how
  * @param section
  *   the section the page begins in
  * @param blank
  *   a page left empty so that a section begins on an odd or an even page
  * @param first
  *   whether the page is the first of its section, which may have its own header and footer
  */
final case class Page(
    index: Int,
    number: Int,
    format: NumberFormat,
    section: Int,
    geometry: PageGeometry,
    regions: Vector[Region],
    blank: Boolean = false,
    first: Boolean = false
):

  def fragments: Vector[Fragment] = regions.flatMap(_.fragments)

/** Where a page begins: what the composer carries from one page to the next. Two compositions that
  * reach the same start with the same blocks after it go on alike; restart-and-converge rests on
  * that.
  */
final case class PageStart(
    section: Int,
    block: Option[NodeId],
    line: Int,
    part: Int,
    number: Int,
    natural: Boolean,
    begun: Boolean
)

/** The pages of a body (docs/WORD-LEVEL-PLAN.md, 5.7.2): pages, their regions and columns, and the
  * parts of blocks in each.
  *
  * @param starts
  *   where each page began
  * @param order
  *   the blocks composed, in order
  * @param signature
  *   the sections composed, without their blocks: a composition that starts from this layout
  *   restarts only where these are the same
  */
final case class PageLayout(
    pages: Vector[Page],
    starts: Vector[PageStart],
    order: Vector[NodeId],
    signature: Vector[LayoutSection] = Vector.empty
):

  /** The pages a block stands on, by index. */
  def pagesOf(block: NodeId): Vector[Int] =
    pages.collect { case page if page.fragments.exists(_.block == block) => page.index }

  /** Every part of a block with the index of its page. */
  def fragmentsOf(block: NodeId): Vector[(Int, Fragment)] =
    pages.flatMap(page => page.fragments.filter(_.block == block).map((page.index, _)))

  /** The page that holds a line of a block, the line counted as the measurer counts them. */
  def pageOfLine(block: NodeId, line: Int): Option[Int] =
    fragmentsOf(block).collectFirst {
      case (page, fragment) if fragment.from <= line && fragment.to.forall(line < _) => page
    }

  /** The layout as text, one line per page, region, column and part, every length to a tenth of a
    * pixel: the form golden tests compare on both platforms.
    */
  def render: String =
    val out = new StringBuilder
    pages.foreach { page =>
      out ++= s"page ${page.index} number ${page.number} section ${page.section}"
      if page.blank then out ++= " blank"
      if page.first then out ++= " first"
      out ++= "\n"
      page.regions.foreach { region =>
        out ++= s"  region ${region.section} top ${PageLayout.tenth(region.top)} height ${PageLayout.tenth(region.height)}\n"
        region.columns.zipWithIndex.foreach { (column, index) =>
          out ++= s"    column $index x ${PageLayout.tenth(column.box.x)} width ${PageLayout.tenth(column.box.width)}\n"
          column.fragments.foreach { fragment =>
            out ++= s"      ${fragment.block.value}"
            if fragment.isWhole then out ++= " whole"
            else
              out ++= s" part ${fragment.part} lines ${fragment.from}-${fragment.to.fold("end")(_.toString)}"
            out ++= s" top ${PageLayout.tenth(fragment.top)} height ${PageLayout.tenth(fragment.height)}"
            if fragment.offset != 0 then out ++= s" offset ${PageLayout.tenth(fragment.offset)}"
            if fragment.header != 0 then out ++= s" header ${PageLayout.tenth(fragment.header)}"
            out ++= "\n"
          }
        }
      }
    }
    out.result()

object PageLayout:

  val empty: PageLayout = PageLayout(Vector.empty, Vector.empty, Vector.empty)

  /** A length to a tenth of a pixel, written alike on both platforms. */
  def tenth(value: Double): String =
    val tenths = math.round(value * 10)
    val sign   = if tenths < 0 then "-" else ""
    val whole  = math.abs(tenths)
    s"$sign${whole / 10}.${whole % 10}"
