package ember.editor.fxdocument

import ember.editor.core.*
import ember.editor.document.DocumentProfile
import ember.editor.fx.{FxDocumentView, FxViewSupport}

/** The pages of a view that shows them (docs/WORD-LEVEL-PLAN.md, 5.12, the view option): what a
  * document control reads of `ember-fx-page`'s page root, handed over by [[FxDocumentPages]]. The
  * twin of the browser's `PagedDocumentView`.
  */
trait FxPagedView:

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

  /** Asks the user for a printer and prints the pages, over a window: whether they printed, or why
    * not. None where the module does not print.
    */
  def print: Option[javafx.stage.Window => Either[String, Boolean]] = None

  /** Stops following the view; the view itself is disposed by its owner. */
  def dispose(): Unit

/** What a page module hands a document control on JavaFX so that the control can show pages without
  * depending on the module (D-WL109); `ember-fx-page` gives one (`FxPageViews.pages`). The twin of
  * the browser's `DocumentPages`.
  */
trait FxDocumentPages:

  /** `base` with what the pages add to it: the sections, with their JSON and HTML. */
  def profile(base: DocumentProfile): DocumentProfile

  /** The continuous view's support: `base` with the views of the nodes the pages add, labelled in
    * `language`, a section break as a line with its name.
    */
  def flow(base: FxViewSupport, profile: DocumentProfile, language: String): FxViewSupport

  /** The page view's support: `base` with the page root ahead of it. */
  def paged(base: FxViewSupport, profile: DocumentProfile, language: String): FxViewSupport

  /** Makes the page root of a view made with [[paged]] follow it, and gives its pages. */
  def attach(view: FxDocumentView): FxPagedView

  /** Whether the pages it attaches print ([[FxPagedView.print]]). */
  def prints: Boolean = false

  /** Makes a view made with [[flow]] follow its session where it shows more than the body: the
    * notes listed after it (WL6). Nothing by default.
    */
  def attachFlow(view: FxDocumentView): Subscription = Subscription.cancelled
