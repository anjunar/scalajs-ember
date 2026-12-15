package ember.editor.fx

import ember.editor.core.NodeId
import javafx.scene.Node

import scala.collection.mutable

/** The part of the document's content the viewport shows: from `top` to `bottom`, in the
  * coordinates of the content region.
  */
final case class FxBand(top: Double, bottom: Double):

  def height: Double = bottom - top

  /** The band grown by `margin` on both sides. */
  def grow(margin: Double): FxBand = FxBand(top - margin, bottom + margin)

/** Keeps only what is near the viewport visible.
  *
  * Prism visits every visible node of a scene on each frame, however small the dirty region: with
  * 10,000 visible paragraphs a frame took 112 ms in spike S-FX1, with the far ones invisible 16 ms
  * (appendix F of docs/JAVAFX-PLAN.md). Layout still covers everything; only rendering is spared.
  *
  * An interface (XT-WL5 of docs/WORD-LEVEL-PLAN.md), because what is culled depends on the root
  * view: blocks for the flow view of `ember-fx` ([[FxBlockCull]]), pages for a page view later.
  */
trait FxViewportCull:

  /** Shows what is near the band and hides the rest. Called before every layout pass that the
    * viewport moved for, and after every layout of the content.
    */
  def cull(band: FxBand): Unit

  /** The culled units near the band -- the document's top-level nodes here, pages later -- in
    * document order; the view draws a selection only there.
    */
  def near(band: FxBand): Vector[NodeId]

  /** Forgets what is shown: the next [[cull]] looks at every unit. Called after the units changed.
    */
  def invalidate(): Unit

  /** Shows every unit, for a view without a cull. */
  def showAll(): Unit

/** Culls the blocks of a root view that is a column of blocks ([[FxBlocks]]): the block at a height
  * is found by binary search, so a cull costs the blocks near the viewport, not the document.
  *
  * @param root
  *   the root view, once the document is mounted
  */
final class FxBlockCull(root: () => Option[FxContainerView]) extends FxViewportCull:

  private val shown   = mutable.HashSet.empty[Node]
  private var unknown = true

  def cull(band: FxBand): Unit =
    root().foreach { container =>
      val views = container.placed
      if views.nonEmpty then
        val screen = math.max(band.height, 1.0)
        val from   = indexAt(container, views, band.top - screen)
        val to     = indexAt(container, views, band.bottom + screen)
        val wanted = (from to to).iterator.map(i => views(i).node).toSet
        if unknown then
          unknown = false
          shown.clear()
          views.foreach { view =>
            val visible = wanted.contains(view.node)
            if view.node.isVisible != visible then view.node.setVisible(visible)
            if visible then shown += view.node
          }
        else
          shown.filterInPlace { node =>
            val keep = wanted.contains(node)
            if !keep then node.setVisible(false)
            keep
          }
          wanted.foreach(node => if shown.add(node) then node.setVisible(true))
    }

  def near(band: FxBand): Vector[NodeId] =
    root().toVector.flatMap { container =>
      val views = container.placed
      if views.isEmpty then Vector.empty
      else
        val from = indexAt(container, views, band.top)
        val to   = indexAt(container, views, band.bottom)
        (from to to).map(views(_).nodeId)
    }

  def invalidate(): Unit = unknown = true

  def showAll(): Unit =
    root().foreach(
      _.placed.foreach(view => if !view.node.isVisible then view.node.setVisible(true))
    )
    shown.clear()
    unknown = true

  /** The last block that starts at or above `y`, in the content's coordinates. */
  private def indexAt(container: FxContainerView, views: Vector[FxView], y: Double): Int =
    val offset = container.node.getLayoutY
    var low    = 0
    var high   = views.length - 1
    while low < high do
      val middle = (low + high + 1) / 2
      if offset + views(middle).node.getLayoutY <= y then low = middle else high = middle - 1
    low
