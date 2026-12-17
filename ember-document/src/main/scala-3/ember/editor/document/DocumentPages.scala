package ember.editor.document

import ember.editor.core.*
import ember.editor.ui.{ProjectedView, ViewSupport}
import org.scalajs.dom

/** A view of the document in pages, which a document control shows in place of its continuous
  * surface (docs/WORD-LEVEL-PLAN.md, 5.12, the view option): `ember-page`'s, handed to the control
  * by [[DocumentPages]].
  */
trait PagedDocumentView extends ProjectedView:

  /** How many pages there are now. */
  def pageCount: Int

  /** The page a node's first part is on, from 0, once it is laid out. */
  def pageOfNode(nodeId: NodeId): Option[Int]

  /** The scale the pages are shown at, 1 for 100 %. */
  def zoom: Double

  /** Shows the pages at a scale; the view keeps it within what it can show. */
  def setZoom(value: Double): Unit

  /** Calls `listener` after the pages were laid out again: their count or a block's page may have
    * changed.
    */
  def onLayout(listener: () => Unit): Subscription

  /** Takes the view out of its surface. */
  def dispose(): Unit

/** What a page module hands a document control so that the control can show pages without depending
  * on the module (docs/WORD-LEVEL-PLAN.md, 5.12; D-WL109): the mail profile, which has no pages,
  * pays nothing for them. `ember-page` gives one (`PageViews.pages`).
  */
trait DocumentPages:

  /** `base` with what the pages add to it: the sections, with their JSON and HTML. */
  def profile(base: DocumentProfile): DocumentProfile

  /** The views the continuous surface needs for the nodes the pages add, labelled in `language`: a
    * section break as a line with its name.
    */
  def flowViews(language: String): ViewSupport

  /** Mounts a view of pages over `session` in `surface`, with the views of `profile`. */
  def mount(
      session: EditorSession,
      surface: dom.Element,
      profile: DocumentProfile
  ): PagedDocumentView

  /** Makes the continuous view show what the pages add beyond the body, and follow `session`: the
    * notes listed after it (WL6). Nothing by default.
    */
  def attachFlow(
      view: ProjectedView,
      session: EditorSession,
      profile: DocumentProfile
  ): Subscription = Subscription.cancelled
