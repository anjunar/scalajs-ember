package ember.editor.ui

import ember.editor.core.*
import com.anjunar.scalaee.ui.component.{AbstractComponent, HostNode}

/** A session shown in the browser, as the input, the selection and the decorations see it
  * (docs/WORD-LEVEL-PLAN.md, C-WL10).
  *
  * The continuous [[DocumentView]] is one: a node has one component there. The page view of
  * `ember-page` is the other, and there a node may have several, one per page it is shown on: a
  * paragraph that crosses a page edge has a part on each page, a run in it a piece in each part, a
  * list a shell on each page that holds some of its items (spike S-WL2, F-WL2-3). Nothing above the
  * view needs to know which view it has: a model point is mapped to one of the places, its affinity
  * deciding at an edge, and a DOM position back to the one point.
  */
trait ProjectedView:

  /** The component the view is mounted as: the element all of the document is in. */
  def root: AbstractComponent

  def isDisposed: Boolean

  /** The revision shown now. */
  def projectedRevision: Revision

  /** Told after every projection, with the revision shown then. */
  def onProjected(listener: Revision => Unit): Subscription

  /** Told before and after the view writes to the DOM on its own, outside a commit: `true` before,
    * `false` after. The page view does that when it lays pages out again because a size changed or
    * a composition ended, and an element it shortens or moves can take the DOM's selection with it
    * (plan 5.7.4, F-WL2-11). So the selection is read into the document before and written back
    * after. The continuous view writes only for commits and never tells.
    */
  def onOwnWrite(listener: Boolean => Unit): Subscription = Subscription.cancelled

  /** Whether the DOM under [[root]] is the document's tree node for node, as hydration and the
    * recovery's check compare it (§15.4). The page view's is not: pages, parts of blocks, shells of
    * containers, copies of header rows. There a node is checked by the elements that show it.
    */
  def mirrorsDocument: Boolean = true

  /** The component that shows a node: its only one, or the first of its parts. */
  def componentFor(nodeId: NodeId): Option[AbstractComponent]

  /** Every component that shows a node, in document order: one in the continuous view; in the page
    * view a part per page for a block, a shell per page for a container, a piece per part for a
    * run.
    */
  def componentsFor(nodeId: NodeId): Vector[AbstractComponent] = componentFor(nodeId).toVector

  /** The components that show a run's text, each with the offset in the run's text at which the
    * text it shows begins: the run's one element at 0 in the continuous view.
    */
  def runPieces(nodeId: NodeId): Vector[(TextRunElement, Int)] =
    componentFor(nodeId).collect { case run: TextRunElement => (run, 0) }.toVector

  /** The nodes whose subtrees the view shows apart from the root's tree (docs/WORD-LEVEL-PLAN.md,
    * 5.7.6; WL6): a note's text listed after the body or set at the foot of a page, a header in its
    * area. A DOM position in one of their elements is looked up from there, as the root's tree does
    * not hold it. None by default.
    */
  def storyRoots: Vector[NodeId] = Vector.empty

  /** Builds a node's view again from the document (§15.4). */
  def rebuild(nodeId: NodeId): Boolean

  /** Builds a run's text again from the document (§15.4). */
  def resetRun(nodeId: NodeId): Boolean

object ProjectedView:

  /** The element of a component, once it is mounted. */
  def hostOf(component: AbstractComponent): Option[HostNode] =
    if component.isBound then component.hostNodeOption else None
