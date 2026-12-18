package ember.editor.layout

import ember.editor.core.*
import ember.editor.image.ImageNode
import ember.editor.richtext.Flow
import ember.editor.section.*

/** The stretch of its column that a floating picture keeps free of text (docs/WORD-LEVEL-PLAN.md,
  * 5.7.10; WL9): from `top` to `bottom`, the wrap's distances included.
  *
  * @param from
  *   [[FloatFrom.Paragraph]]: measured from the top of the anchor's block, its space before
  *   included; [[FloatFrom.Margin]]: from the top of the page's body
  */
final case class FloatBand(top: Double, bottom: Double, from: FloatFrom)

/** What a platform tells the composer of the floating pictures of a block, beside its measures: the
  * bands the text keeps away from. A measurer that is not one has no floating pictures.
  */
trait FloatMeasurer:
  def floatBands(block: NodeId, geometry: PageGeometry): Vector[FloatBand]

/** What floats in a block's text: a picture or a text box, its size in pixels, and where it floats.
  */
final case class FloatingObject(node: NodeId, width: Double, height: Double, floating: Floating)

/** Where a floating picture or text box stands on its page: `x` and `y` from the page's top start
  * corner.
  *
  * @param column
  *   the column its anchor's first part stands in, counted over the page's regions in order
  * @param behind
  *   whether the text stands over it
  */
final case class FloatBox(
    node: NodeId,
    x: Double,
    y: Double,
    width: Double,
    height: Double,
    column: Int,
    behind: Boolean
)

/** A block whose first part stands on a page, as floating pictures see it (WL11): the page, by its
  * place in the layout, the column, counted over the page's regions in order, that column's box,
  * and the top its pictures are measured down from, from the body's top.
  */
final case class FloatAnchor(block: NodeId, page: Int, column: Int, box: ColumnBox, top: Double)

/** Floating pictures beside the composer (WL9): the bands the text keeps away from, and where each
  * picture stands on its page. A picture floats where its format has a [[Floating]] and it says its
  * size; it stands on the page of its anchor block's first part. Its place across is measured from
  * the page, the body or the column the anchor's first part stands in; its place down from the
  * page, the body or the anchor block's top. Word measures down from the anchor's line where the
  * picture says `line`, and across from the anchor's character where it says `character`: Ember
  * takes the block's top and the column (D-WL222).
  */
object Floats:

  /** A picture's or a text box's floating, where it floats: a picture that says its size and has a
    * [[Floating]], a text box with one (D-WL226).
    */
  def of(node: EditorNode): Option[FloatingObject] = node match
    case image: ImageNode if image.width.isDefined && image.height.isDefined =>
      image.format
        .get(Floating)
        .map(
          FloatingObject(
            image.id,
            image.width.get.value.toDouble,
            image.height.get.value.toDouble,
            _
          )
        )
    case box: TextBoxNode =>
      box.floating.map(FloatingObject(box.id, Px.of(box.width), Px.of(box.height), _))
    case _ => None

  /** The floating pictures and text boxes anchored in a block, in document order: in its own story,
    * not in a note's or a text box's in it.
    */
  def in(document: DocumentRead, block: NodeId): Vector[FloatingObject] =
    (Iterator(block) ++ Flow.nodes(document, block)).flatMap(document.node).flatMap(of).toVector

  /** Whether the document has a floating picture. */
  def any(document: DocumentRead): Boolean =
    document.nodes.exists(node => of(node).isDefined)

  // Where a length of an axis starts in a frame of `size`, for a box of `length`.
  private def along(axis: FloatAxis, size: Double, length: Double): Double =
    axis.align match
      case Some(FloatAlign.Start)  => 0
      case Some(FloatAlign.Center) => (size - length) / 2
      case Some(FloatAlign.End)    => size - length
      case None                    => Px.of(axis.offset)

  /** The bands the floating pictures of a block keep free on a page of `geometry`, where the text
    * keeps away from them: from the block's top for a picture placed down from its paragraph or
    * line, from the body's top for one placed down from the page or the body.
    */
  def bands(document: DocumentRead, block: NodeId, geometry: PageGeometry): Vector[FloatBand] =
    bands(in(document, block), geometry)

  /** The bands of the floating pictures `anchored` in one block. */
  def bands(anchored: Vector[FloatingObject], geometry: PageGeometry): Vector[FloatBand] =
    anchored.collect {
      case FloatingObject(_, _, height, floating) if floating.wrap.wraps =>
        val vertical    = floating.vertical
        val (top, from) = vertical.from match
          case FloatFrom.Page =>
            (along(vertical, geometry.height, height) - geometry.top, FloatFrom.Margin)
          case FloatFrom.Margin => (along(vertical, geometry.bodyHeight, height), FloatFrom.Margin)
          // Aligned in its paragraph: at its top, as the paragraph's height is not known yet.
          case _ =>
            (if vertical.align.isDefined then 0.0 else Px.of(vertical.offset), FloatFrom.Paragraph)
        FloatBand(
          top - Px.of(floating.distances.top),
          top + height + Px.of(floating.distances.bottom),
          from
        )
    }

  /** Where the floating pictures of each page stand, in page order, given as the composer placed
    * the text around them: each column is walked as the composer filled it, so that a picture
    * placed down from its paragraph stands where the paragraph began, above the text its band moved
    * below it.
    */
  def boxes(layout: PageLayout, document: DocumentRead): Vector[Vector[FloatBox]] =
    if !any(document) then layout.pages.map(_ => Vector.empty)
    else boxes(layout, block => in(document, block))

  /** Where the floating pictures of each page stand, those of each block given by `anchored`. */
  def boxes(
      layout: PageLayout,
      anchored: NodeId => Vector[FloatingObject]
  ): Vector[Vector[FloatBox]] =
    val found = walk(layout, anchored, all = false).groupBy(_._1.page)
    layout.pages.zipWithIndex.map { (page, at) =>
      found.getOrElse(at, Vector.empty).flatMap { (anchor, own) =>
        own.map(place(_, page.geometry, anchor.box, anchor.top, anchor.column))
      }
    }

  /** The blocks that may hold floating pictures, where their first parts stand, in page order: the
    * top the composer measures their pictures down from, below the bands of the pictures before
    * them (WL11). A picture dragged to another paragraph takes its top from here.
    */
  def anchors(
      layout: PageLayout,
      anchored: NodeId => Vector[FloatingObject]
  ): Vector[FloatAnchor] =
    walk(layout, anchored, all = true).map(_._1)

  // The walk of each column as the composer filled it: the blocks that begin there with their
  // pictures, all of them or those with pictures.
  private def walk(
      layout: PageLayout,
      anchored: NodeId => Vector[FloatingObject],
      all: Boolean
  ): Vector[(FloatAnchor, Vector[FloatingObject])] =
    layout.pages.zipWithIndex.flatMap { (page, pageAt) =>
      val geometry = page.geometry
      page.regions.flatMap(region => region.columns.map(region -> _)).zipWithIndex.flatMap {
        case ((region, column), index) =>
          val bands  = scala.collection.mutable.ArrayBuffer.empty[(Double, Double)]
          var cursor = region.top
          def leave(at: Double): Double =
            var y     = at
            var moved = true
            while moved do
              moved = false
              bands.foreach { (from, to) =>
                if from <= y + Px.Slack && to > y then
                  y = to
                  moved = true
              }
            y
          column.fragments.flatMap { fragment =>
            val placed =
              if fragment.part != 0 then None
              else
                // Where the composer measured the block's bands from: its first part's place
                // below the bands before it.
                val boxTop = leave(cursor)
                val own    = anchored(fragment.block)
                bands ++= Floats.bands(own, geometry).map { band =>
                  val shift = if band.from == FloatFrom.Paragraph then boxTop else 0.0
                  (band.top + shift, band.bottom + shift)
                }
                Option.when(all || own.nonEmpty)(
                  (FloatAnchor(fragment.block, pageAt, index, column.box, boxTop), own)
                )
            cursor = fragment.top + fragment.height
            placed
          }
      }
    }

  // A picture's box on its page, its anchor block's box beginning at `boxTop` of the body.
  private def place(
      floater: FloatingObject,
      geometry: PageGeometry,
      column: ColumnBox,
      boxTop: Double,
      index: Int
  ): FloatBox =
    val FloatingObject(node, width, height, floating) = floater
    val (left, across)                                = floating.horizontal.from match
      case FloatFrom.Page   => (0.0, geometry.width)
      case FloatFrom.Margin => (geometry.start, geometry.bodyWidth)
      case _                => (geometry.start + column.x, column.width)
    val y = floating.vertical.from match
      case FloatFrom.Page   => along(floating.vertical, geometry.height, height)
      case FloatFrom.Margin => geometry.top + along(floating.vertical, geometry.bodyHeight, height)
      case _                =>
        geometry.top + boxTop +
          (if floating.vertical.align.isDefined then 0.0 else Px.of(floating.vertical.offset))
    FloatBox(
      node,
      left + along(floating.horizontal, across, width),
      y,
      width,
      height,
      index,
      floating.wrap == FloatWrap.Behind
    )
