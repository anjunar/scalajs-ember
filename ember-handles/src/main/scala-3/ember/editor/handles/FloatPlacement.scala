package ember.editor.handles

import ember.editor.core.*
import ember.editor.image.ImageNode
import ember.editor.layout.*
import ember.editor.richtext.{Flow, HeadingNode, ParagraphNode}
import ember.editor.section.*

/** Where a dragged floating picture goes (WL11): its new [[Floating]] and the paragraph that holds
  * it then.
  *
  * @param anchor
  *   the paragraph the picture is to stand in: its block now where the drop did not leave it
  * @param moves
  *   whether the anchor is another block than the picture's own
  */
final case class FloatPlacement(floating: Floating, anchor: NodeId, moves: Boolean)

/** The arithmetic of dragging a floating picture over the pages (WL11, D-WL267..D-WL269).
  *
  * A picture keeps what its place is measured from where it can: across from the page, the margin
  * or the column, down from the page, the margin or its paragraph. An alignment it had is replaced
  * by the distance the drop gives, unless the drop lands near a margin's edge or middle: there it
  * snaps, aligned to that margin, as Word's alignment guides do. Its paragraph becomes the one its
  * top stands beside, on the page it is dropped on; a picture placed down from its paragraph is
  * then measured from that paragraph's top.
  */
object FloatPlacement:

  /** How near to a margin's edge or middle a dropped picture snaps to it, in pixels. */
  val Snap: Double = 6

  /** The page a floating picture stands on, by its place in the layout, and its box there. */
  def boxOf(document: DocumentRead, layout: PageLayout, picture: NodeId): Option[(Int, FloatBox)] =
    Floats
      .boxes(layout, document)
      .zipWithIndex
      .collectFirst(Function.unlift { (boxes, page) =>
        boxes.find(_.node == picture).map(page -> _)
      })

  /** The block of the picture's own story that holds it at the top: the block the layout places. */
  def blockOf(document: DocumentRead, picture: NodeId): Option[NodeId] =
    val story = Flow.storyOf(document, picture)
    document.ancestorsOf(picture).find(id => document.parentOf(id).contains(story))

  /** Where the floating picture `picture` goes when its box's top start corner is dropped at
    * `(x, y)` of page `page`, by its place in `layout`; `snap` is how near to a margin snaps, `0`
    * for not at all (the keys). With `keep` it stays in its paragraph, which must begin on the
    * page. `None` where it cannot go there: it does not float, or the page has no paragraph that
    * begins on it.
    */
  def placed(
      document: DocumentRead,
      layout: PageLayout,
      picture: NodeId,
      page: Int,
      x: Double,
      y: Double,
      snap: Double = Snap,
      keep: Boolean = false
  ): Option[FloatPlacement] =
    for
      image    <- document.node(picture).collect { case image: ImageNode => image }
      floater  <- Floats.of(image)
      own      <- blockOf(document, picture)
      geometry <- layout.pages.lift(page).map(_.geometry)
      anchored = (block: NodeId) => Floats.in(document, block).filterNot(_.node == picture)
      anchors  = Floats.anchors(layout, anchored)
      target <-
        if keep then anchors.find(anchor => anchor.block == own && anchor.page == page)
        else anchorAt(document, anchors, own, page, x + floater.width / 2, y, geometry)
    yield
      val floating = floater.floating
      FloatPlacement(
        floating.copy(
          horizontal = across(floating.horizontal, x, floater.width, geometry, target, snap),
          vertical = down(floating.vertical, y, floater.height, geometry, target, snap)
        ),
        target.block,
        target.block != own
      )

  // The paragraph beside the drop: of those that begin on the page, in the column the picture's
  // middle stands over, the last whose top is above the picture's; the picture's own block where
  // that is not a paragraph.
  private def anchorAt(
      document: DocumentRead,
      anchors: Vector[FloatAnchor],
      own: NodeId,
      page: Int,
      middle: Double,
      y: Double,
      geometry: PageGeometry
  ): Option[FloatAnchor] =
    val onPage  = anchors.filter(_.page == page)
    val columns = onPage.filter { anchor =>
      val left = geometry.start + anchor.box.x
      middle >= left && middle < left + anchor.box.width
    }
    val choices = (if columns.nonEmpty then columns else onPage).filter(anchor =>
      document.node(anchor.block).exists {
        case _: ParagraphNode | _: HeadingNode => true
        case _                                 => false
      } || anchor.block == own
    )
    choices
      .filter(anchor => geometry.top + anchor.top <= y + Px.Slack)
      .lastOption
      .orElse(choices.headOption)

  private def length(pixels: Double): Length =
    Length.ofUnits(pixels, Length.PerPixel).getOrElse(Length.zero)

  private def across(
      axis: FloatAxis,
      x: Double,
      width: Double,
      geometry: PageGeometry,
      target: FloatAnchor,
      snap: Double
  ): FloatAxis =
    val start  = geometry.start
    val end    = geometry.start + geometry.bodyWidth
    val middle = geometry.start + geometry.bodyWidth / 2
    if snap > 0 && math.abs(x - start) <= snap then
      FloatAxis(FloatFrom.Margin, align = Some(FloatAlign.Start))
    else if snap > 0 && math.abs(x + width - end) <= snap then
      FloatAxis(FloatFrom.Margin, align = Some(FloatAlign.End))
    else if snap > 0 && math.abs(x + width / 2 - middle) <= snap then
      FloatAxis(FloatFrom.Margin, align = Some(FloatAlign.Center))
    else
      axis.from match
        case FloatFrom.Page   => FloatAxis(FloatFrom.Page, length(x))
        case FloatFrom.Margin => FloatAxis(FloatFrom.Margin, length(x - start))
        case from             => FloatAxis(from, length(x - start - target.box.x))

  private def down(
      axis: FloatAxis,
      y: Double,
      height: Double,
      geometry: PageGeometry,
      target: FloatAnchor,
      snap: Double
  ): FloatAxis =
    val top    = geometry.top
    val bottom = geometry.top + geometry.bodyHeight
    if snap > 0 && math.abs(y - top) <= snap then
      FloatAxis(FloatFrom.Margin, align = Some(FloatAlign.Start))
    else if snap > 0 && math.abs(y + height - bottom) <= snap then
      FloatAxis(FloatFrom.Margin, align = Some(FloatAlign.End))
    else
      axis.from match
        case FloatFrom.Page   => FloatAxis(FloatFrom.Page, length(y))
        case FloatFrom.Margin => FloatAxis(FloatFrom.Margin, length(y - top))
        case from             => FloatAxis(from, length(y - top - target.top))
