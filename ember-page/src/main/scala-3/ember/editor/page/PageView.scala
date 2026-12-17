package ember.editor.page

import ember.editor.core.*
import ember.editor.document.{DocumentLabels, DocumentProfile, DocumentTabs, FormatCss, PagedDocumentView, RunTab, TabbedRun}
import ember.editor.format.{Align, FormatContext, RepeatHeaderRow, ResolvedRunFormat}
import ember.editor.html.RenderProfile
import ember.editor.field.{DateParts, FieldNode, FieldValues, TocEntries}
import ember.editor.layout.*
import ember.editor.note.{NoteIndex, NoteLabels, NoteNode, NoteValue}
import ember.editor.richtext.{BreakKind, BreakNode, Flow, StructuralElementNode}
import ember.editor.image.ImageNode
import ember.editor.section.{FloatWrap, Floating, HeaderFooterNode, Hyphenation, LineNumbering, Section, SectionNode, Sections, TextBoxNode}
import ember.editor.ui.{ContainerElement, OpaqueElement, ProjectedView, TextRunElement, ViewSupport}
import com.anjunar.scalaee.ui.browser.{DomNodes, DomRoot, UiBrowser}
import com.anjunar.scalaee.ui.component.{AbstractComponent, Runtime, UiEnvironment}
import com.anjunar.scalaee.ui.html.{ElementComponent, TextComponent}
import org.scalajs.dom

import scala.collection.mutable
import scala.scalajs.js

/** How the page view looks around its pages.
  *
  * @param gap
  *   the space between two pages, and above the first, in pixels
  * @param desk
  *   the colour behind the pages
  */
final case class PageOptions(gap: Double = 24, desk: String = "#e5e7eb")

/** An element of the page view's own: the pages, a page, its body, a column. */
private[page] final class PageElement(val tagName: String) extends ElementComponent

/** The browser page view (docs/WORD-LEVEL-PLAN.md, 5.7.4, option P3; D-WL91).
  *
  * Page boxes are elements inside the one editable host, so that the native selection spans pages.
  * Each column of a page holds the parts of the blocks the composer of `ember-layout` put there, in
  * document order. A paragraph that crosses a page edge is two elements, its text divided between
  * them at a line start; a run in it is a piece in each, with its range of the run's text
  * ([[TextRunElement.showRange]]). A list, quote or table that crosses an edge is a shell on each
  * page around the items, rows and paragraphs that page shows; a table's leading header rows repeat
  * as copies nobody edits (D-WL90).
  *
  * ==Its own projection==
  *
  * The DOM of pages is not the document's tree, so the view does not use the flow view's
  * projection. It builds every element through the profile's node views ([[ViewSupport]]), the same
  * tags, attributes and presentation as the flow view, and places them with Scala EE UI's runtime,
  * which moves an element in one step and keeps the selection in it. A node may have several
  * components here, one per part; [[componentsFor]] and [[runPieces]] give them to the position map
  * (C-WL10, C-WL11). A component is kept by its node and its place among the node's parts, so that
  * a block that moves to the next page is moved, never rebuilt, and a paragraph that splits keeps
  * its first part.
  *
  * ==A commit==
  *
  *   1. The blocks it touched that stand whole are brought to the document where they stand.
  *   1. Blocks are measured (5.7.3): a block that stands whole on a page the engine does not skip,
  *      in place; any other in a measuring box outside the editable host, as one piece. Its lines
  *      and where each begins are read with range rectangles.
  *   1. The composer composes again from the page before the first changed block.
  *   1. The pages whose parts changed, and the pages of every block whose content changed, are
  *      brought to the layout in order; a component that another page now holds is moved there.
  *   1. Components no part needs any more are unmounted.
  *
  * All of it happens before [[onProjected]] is told, so a selection written then finds its places.
  *
  * ==Stories on pages (5.7.6; WL6)==
  *
  * A note's blocks are blocks of the layout: the composer puts their parts into the note area at
  * the foot of a column, which a spacer with the separator line pushes down to its place, and the
  * first part of a note shows its number in front of it. A header or footer is built once, live, on
  * one page, in an area of the page outside the body; the other pages that show it show copies,
  * which nobody edits, with their own page's numbers in their page fields. A double click on a copy
  * makes that page's the live one and puts the caret there; while the selection is not in it, a
  * header is drawn faint and a press on it goes to the body. Fields and tables of contents get
  * their pages after each composition and are drawn again where those changed.
  */
final class PageView private (
    val session: EditorSession,
    surface: dom.Element,
    documentProfile: DocumentProfile,
    val options: PageOptions,
    environment: UiEnvironment
) extends PagedDocumentView:

  private val profile  = RenderProfile.Editor
  private val resolver = documentProfile.resolver

  /** The language the page fields are drawn in; set before the view is mounted. */
  private[page] var language: String = "en"

  // The views of notes, fields and tables of contents, whose fields this view gives their pages.
  private lazy val stories = new StoryViews(new FieldPages(language), pages = true)
  private lazy val support = PageViews.paged(documentProfile, stories)

  // -----------------------------------------------------------------------------------------
  // State
  // -----------------------------------------------------------------------------------------

  private final class Piece(val node: NodeId, val ordinal: Int, val component: AbstractComponent):
    var from: Int = 0
    var to: Int   = 0
    // The node the component was last built or brought up to date for.
    var shows: EditorNode | Null = null

  private final class PageBox(val element: PageElement, val body: PageElement):
    val columns                        = mutable.ArrayBuffer.empty[PageElement]
    var shown: Page | Null             = null
    var geometry: Option[PageGeometry] = None

  // A block whole in the measuring box, kept while it stands in parts.
  private final class Twin(val column: PageElement):
    val components = mutable.HashMap.empty[NodeId, (AbstractComponent, EditorNode)]
    val used       = mutable.HashSet.empty[NodeId]
    var width      = -1.0
    // Whether the last bringing up to date changed a component of the twin.
    var changed = false

  private final class Measure(val width: Double, val extent: BlockExtent, val inPlace: Boolean):
    // The drift this measure is younger than: a sweep checks the older ones (F-WL5P-1).
    var epoch: Int                            = driftEpoch
    var points: IndexedSeq[BreakPoint] | Null = null
    // The lines of the text blocks, or the whole leaves, each break point stands for: one, or the
    // lines of a band of a row that breaks across pages (WL9).
    var marks: Vector[Vector[(NodeId, Int)]] | Null = null
    val starts                                      = mutable.HashMap.empty[NodeId, Vector[Int]]
    // The break point each note's reference stands on (WL6).
    val notes = mutable.HashMap.empty[NodeId, Int]

  private val index = mutable.HashMap.empty[NodeId, Vector[Piece]]
  private val byTop = mutable.HashMap.empty[NodeId, Set[(NodeId, Int)]]
  // The block each key of [[byTop]] was last made for, so that a key that moved is found (WL5.6).
  private val topOfKey = mutable.HashMap.empty[(NodeId, Int), NodeId]
  private val pages    = mutable.ArrayBuffer.empty[PageBox]
  private val pageOf   = mutable.HashMap.empty[AbstractComponent, PageBox]
  private val widthOf  = mutable.HashMap.empty[AbstractComponent, Double]
  private val placeOf  = mutable.HashMap.empty[AbstractComponent, (Double, Double)]
  private val ruleOf   = mutable.HashMap.empty[AbstractComponent, Option[(Double, Double, Double)]]
  private val measures = mutable.HashMap.empty[NodeId, Measure]
  private val twins    = mutable.HashMap.empty[NodeId, Twin]
  private val headers  =
    mutable.HashMap.empty[AbstractComponent, (Vector[EditorNode], Vector[AbstractComponent])]

  private var rootComponent: PageElement    = null
  private var measureHost: dom.html.Element = null
  private var measureRoot: PageElement      = null
  private var measureBody: PageElement      = null
  private var current: PageLayout           = PageLayout(Vector.empty, Vector.empty, Vector.empty)
  // The root's children the view last showed.
  private var shownTops: Vector[NodeId] = Vector.empty
  // The input [[current]] was composed from.
  private var composedInput: LayoutInput | Null = null
  private var listeners                         = Vector.empty[(Long, Revision => Unit)]
  private var layouts                           = Vector.empty[(Long, () => Unit)]
  private var writers                           = Vector.empty[(Long, Boolean => Unit)]
  private var nextHandle                        = 0L
  private var commits                           = Subscription.cancelled
  private var disposedFlag                      = false
  private var shown: Revision                   = Revision.initial
  private var refreshing: Set[NodeId]           = Set.empty
  private var zoomFactor                        = 1.0
  // The zoom to come back to after printing, which is at 100 %.
  private var printedFrom = 1.0
  // After a zoom, or a sweep that found a drift, while blocks keep their twins, and the timer that
  // ends it.
  private var keepTwins   = false
  private var zoomTimer   = 0
  private val ZoomSettles = 1000.0

  private val MinZoom = 0.1
  private val MaxZoom = 5.0

  private val beforePrint: js.Function1[dom.Event, Unit] = _ =>
    printedFrom = zoomFactor
    setZoom(1.0)

  private val afterPrint: js.Function1[dom.Event, Unit] = _ =>
    if printedFrom != 1.0 then setZoom(printedFrom)
    printedFrom = 1.0

  /** How often the view composed, the blocks it measured and how many in the box, and the time the
    * last projection took; for the tests and the bench.
    */
  var compositions: Int         = 0
  var lastMeasured: Int         = 0
  var lastBoxMeasured: Int      = 0
  var lastProjectMillis: Double = 0

  /** The sweeps of the skipped pages' measures that ran, and the blocks they found changed
    * (F-WL5P-1).
    */
  var sweeps: Int     = 0
  var sweptStale: Int = 0

  private def document: Document = session.document

  // -----------------------------------------------------------------------------------------
  // ProjectedView
  // -----------------------------------------------------------------------------------------

  def root: AbstractComponent = rootComponent

  def isDisposed: Boolean = disposedFlag

  def projectedRevision: Revision = shown

  def onProjected(listener: Revision => Unit): Subscription =
    if disposedFlag then Subscription.cancelled
    else
      nextHandle += 1
      val handle = nextHandle
      listeners = listeners :+ (handle, listener)
      Subscription(() => listeners = listeners.filterNot(_._1 == handle))

  def onLayout(listener: () => Unit): Subscription =
    if disposedFlag then Subscription.cancelled
    else
      nextHandle += 1
      val handle = nextHandle
      layouts = layouts :+ (handle, listener)
      Subscription(() => layouts = layouts.filterNot(_._1 == handle))

  override def onOwnWrite(listener: Boolean => Unit): Subscription =
    if disposedFlag then Subscription.cancelled
    else
      nextHandle += 1
      val handle = nextHandle
      writers = writers :+ (handle, listener)
      Subscription(() => writers = writers.filterNot(_._1 == handle))

  // A write to the DOM outside a commit, with the selection kept across it (onOwnWrite).
  private def ownWrite(body: => Unit): Unit =
    tell(true)
    try body
    finally tell(false)

  private def tell(before: Boolean): Unit =
    writers.foreach { (_, listener) =>
      try listener(before)
      catch case _: Throwable => ()
    }

  def componentFor(nodeId: NodeId): Option[AbstractComponent] =
    if nodeId == document.rootId then Option(rootComponent)
    else index.get(nodeId).flatMap(_.headOption).map(_.component)

  override def componentsFor(nodeId: NodeId): Vector[AbstractComponent] =
    if nodeId == document.rootId then Option(rootComponent).toVector
    else index.getOrElse(nodeId, Vector.empty).map(_.component)

  override def runPieces(nodeId: NodeId): Vector[(TextRunElement, Int)] =
    index.getOrElse(nodeId, Vector.empty).collect { piece =>
      piece.component match
        case run: TextRunElement => (run, piece.from)
    }

  /** The headers and footers shown live, the blocks of the notes and those of the text boxes shown:
    * outside the body's blocks.
    */
  override def storyRoots: Vector[NodeId] =
    val document = this.document
    liveAreas.keys.toVector ++ noteBlocks(document) ++
      boxAreas.keysIterator.filter(document.contains).flatMap(document.childrenOf)

  // -----------------------------------------------------------------------------------------
  // The blocks of the layout (WL6)
  // -----------------------------------------------------------------------------------------

  // The notes of the document, in the order of their references.
  private def notesOf(document: DocumentRead): Vector[NodeId] =
    session.state.fields
      .get(NoteIndex)
      .fold(Vector.empty[NodeId])(value => value.footnotes ++ value.endnotes)
      .filter(document.contains)

  // The blocks of the notes: blocks the composer lays out, not among the root's children.
  private def noteBlocks(document: DocumentRead): Vector[NodeId] =
    notesOf(document).flatMap(document.childrenOf)

  // The block of a note a node is in, or is.
  private def noteBlockOf(document: DocumentRead, id: NodeId): Option[NodeId] =
    var current = id
    var parent  = document.parentOf(id)
    while parent.isDefined && !document.node(parent.get).exists(_.isInstanceOf[NoteNode]) do
      current = parent.get
      parent = document.parentOf(current)
    parent.map(_ => current)

  // The blocks a commit may leave in place: the root's children, the notes' and the live stories',
  // the text boxes' shown.
  private def placedTops(document: DocumentRead): Set[NodeId] =
    document.childrenOf(document.rootId).toSet ++ noteBlocks(document) ++
      (liveAreas.keys ++ boxAreas.keys).filter(document.contains).flatMap(document.childrenOf)

  /** Builds a node's block again from the document (§15.4): every component of it is unmounted and
    * its parts are made anew where the layout puts them.
    */
  def rebuild(nodeId: NodeId): Boolean =
    !disposedFlag && nodeId != document.rootId && topOf(nodeId).exists { top =>
      val keys = byTop.getOrElse(top, Set.empty)
      keys.foreach(key => lookup(key).foreach(unmount))
      byTop.remove(top)
      dropTwins(_ != top)
      sweep(keys.iterator.map(_._1))
      place(current, Set(top))
      true
    }

  def resetRun(nodeId: NodeId): Boolean =
    (index.get(nodeId), document.node(nodeId)) match
      case (Some(found), Some(text: TextNode)) =>
        found.foreach(_.component match
          case run: TextRunElement => run.resetText(text.text)
          case _                   => ())
        found.nonEmpty
      case _ => false

  // -----------------------------------------------------------------------------------------
  // Reading the pages
  // -----------------------------------------------------------------------------------------

  /** The layout the pages show. */
  def layout: PageLayout = current

  def pageCount: Int = pages.length

  /** The element of a page, from 0. */
  def pageElement(index: Int): Option[dom.Element] =
    pages.lift(index).flatMap(page => elementOf(page.element))

  /** The elements that show a node: one per part, in document order. */
  def elementsOf(nodeId: NodeId): Vector[dom.Element] = componentsFor(nodeId).flatMap(elementOf)

  /** Whether an input method composes in the surface: the pages stand still until it ends. */
  def isComposing: Boolean = composing

  /** Pages, parts and shells: not the document's tree node for node. */
  override def mirrorsDocument: Boolean = false

  /** What the view measured of a block: its height with its space before and after, and the bottoms
    * of its break points, for the tests.
    */
  def measured(nodeId: NodeId): Option[(Double, Vector[Double], Boolean)] =
    measures
      .get(nodeId)
      .map(m =>
        (
          m.extent.height,
          Option(m.points).fold(Vector.empty[Double])(_.map(_.bottom).toVector),
          m.inPlace
        )
      )

  /** The page a node's first part stands on, from 0. */
  def pageOfNode(nodeId: NodeId): Option[Int] =
    componentFor(nodeId).flatMap(boxOf).map(pages.indexOf).filter(_ >= 0)

  /** The scale the pages are shown at: 1 for 100 %. */
  def zoom: Double = zoomFactor

  /** Shows the pages at a scale, from 10 % to 500 % (D-WL107).
    *
    * CSS `zoom` on the pages and on the measuring box alike: an engine lays text out at the size it
    * shows it, so a line breaks in the box where it breaks on the page. The layout keeps its CSS
    * pixels; what the view reads from the engine, it reads at the zoom and divides by it. Every
    * block is measured again, because a line may break elsewhere at another size. For a second
    * after, every block keeps the twin it was measured in, watched like a block on a page: Firefox
    * lays text of a new size out once more after its first frames, as it does with its system fonts
    * at the start, and a block measured in a twin that is gone would keep its first answer.
    * Printing is at 100 %: the view goes there before the browser prints and comes back after.
    */
  def setZoom(value: Double): Unit =
    val next = math.max(MinZoom, math.min(MaxZoom, value))
    if !disposedFlag && next != zoomFactor then
      zoomFactor = next
      Vector(rootComponent, measureRoot).foreach { root =>
        if next == 1.0 then root.removeStyle("zoom") else root.setStyle("zoom", next.toString)
      }
      drifted ++= document.childrenOf(document.rootId) ++ noteBlocks(document)
      if frame != 0 then
        dom.window.cancelAnimationFrame(frame)
        frame = 0
      settleLater()
      remeasure()

  /** Whether the view still watches the twins of a zoom (for the tests). */
  def isSettling: Boolean = keepTwins

  // Twins are kept and watched for a second from now on: Firefox lays the text of a new element or a
  // new size out once more after its first frames.
  private def settleLater(): Unit =
    keepTwins = true
    if zoomTimer != 0 then dom.window.clearTimeout(zoomTimer)
    zoomTimer = dom.window.setTimeout(() => settled(), ZoomSettles)

  // The end of that second: the twins of the blocks that stand whole go, and the blocks are
  // watched where they stand.
  private def settled(): Unit =
    zoomTimer = 0
    if !disposedFlag then
      if composing then zoomTimer = dom.window.setTimeout(() => settled(), ZoomSettles)
      else
        keepTwins = false
        val divided = current.pages
          .flatMap(_.regions.flatMap(_.columns.flatMap(_.fragments)))
          .groupBy(_.block)
          .collect { case (block, parts) if parts.length > 1 => block }
          .toSet
        dropTwins(divided.contains)
        watch(document.childrenOf(document.rootId) ++ noteBlocks(document))

  def dispose(): Unit =
    if !disposedFlag then
      disposedFlag = true
      commits.dispose()
      sizes.disconnect()
      watched.clear()
      if frame != 0 then dom.window.cancelAnimationFrame(frame)
      if zoomTimer != 0 then dom.window.clearTimeout(zoomTimer)
      if catchUp != 0 then dom.window.clearTimeout(catchUp)
      stopSweep()
      surface.removeEventListener("compositionstart", compositionStarted)
      surface.removeEventListener("compositionend", compositionEnded)
      surface.removeEventListener("keydown", keyDown)
      surface.removeEventListener("focusout", focusOut)
      surface.removeEventListener("mousedown", mouseDown)
      surface.removeEventListener("mousemove", mouseMove)
      surface.ownerDocument.removeEventListener("mouseup", mouseUp)
      dom.window.removeEventListener("beforeprint", beforePrint)
      dom.window.removeEventListener("afterprint", afterPrint)
      if writing != null then writing.disconnect()
      written.clear()
      reshaped.clear()
      listeners = Vector.empty
      writers = Vector.empty
      layouts = Vector.empty
      if rootComponent != null && !rootComponent.isDisposed then Runtime.unmount(rootComponent)
      if measureRoot != null && !measureRoot.isDisposed then Runtime.unmount(measureRoot)
      if measureHost != null && measureHost.parentNode != null then
        measureHost.parentNode.removeChild(measureHost): Unit
      val sheetElement = printSheet
      if sheetElement != null && sheetElement.parentNode != null then
        sheetElement.parentNode.removeChild(sheetElement): Unit
      printSheet = null
      index.clear()
      byTop.clear()
      pages.clear()
      measures.clear()
      twins.clear()
      storyTwins.clear()
      liveAreas.clear()
      areas.clear()

  // -----------------------------------------------------------------------------------------
  // Mounting
  // -----------------------------------------------------------------------------------------

  private def mount(): Unit =
    PageStyle.install(surface, options.gap, options.desk)
    StoryViews.install(surface)
    rootComponent = Runtime.mountRoot(new PageElement("div"), new DomRoot(surface), environment)
    rootComponent.setAttribute("class", "ember-pages")

    // The measuring box: beside the host, never inside it, so that nothing in it is ever a place of
    // the document or a target of the input's observer.
    measureHost = surface.ownerDocument.createElement("div").asInstanceOf[dom.html.Element]
    measureHost.setAttribute("class", (surface.getAttribute("class") + " ember-page-measure").trim)
    measureHost.setAttribute("aria-hidden", "true")
    Option(surface.parentNode).foreach(_.insertBefore(measureHost, surface.nextSibling))
    measureRoot = Runtime.mountRoot(new PageElement("div"), new DomRoot(measureHost), environment)
    measureRoot.setAttribute("class", "ember-pages")
    val sheet = Runtime.mount(new PageElement("div"), measureRoot)
    sheet.setAttribute("class", "ember-page")
    val body = Runtime.mount(new PageElement("div"), sheet)
    body.setAttribute("class", "ember-page-body")
    measureBody = body
    hyphenation(document): Unit

    // Every block whole in one column of the first page, measured there, then laid out.
    val input = layoutInput(Set.empty)
    val first = input.sections.headOption.map(_.geometry)
    val page  = pageBox(0, first)
    // A page the engine has not judged yet counts as skipped; the first one is laid out now, so that
    // every block is measured where it stands and not built a second time in the box.
    page.element.setStyle("content-visibility", "visible")
    first.foreach { geometry =>
      val box = input.sections.head.columns.headOption.getOrElse(ColumnBox(0, geometry.bodyWidth))
      columns(page, Vector((box, 0.0, None)))
    }
    val tops    = document.childrenOf(document.rootId)
    val loading = new Pass
    tops.zipWithIndex.foreach { (top, at) =>
      val spec = if layoutBlock(top) then PageSpecs.whole(document, top) else Spec.Leaf(top)
      realizeTop(top, spec, page.columns.head, at, loading)
    }
    collect(loading)
    elementOf(page.element).foreach(probeFonts)
    compose(input, Set.empty, fresh = true)
    page.element.removeStyle("content-visibility")
    place(current, tops.toSet)
    shownTops = tops
    shownPlaced = placedTops(document)
    fieldPasses()
    watch(tops ++ noteBlocks(document))
    shown = session.state.revision
    commits = session.onCommit(commit => if !disposedFlag then follow(commit))
    surface.addEventListener("compositionstart", compositionStarted)
    surface.addEventListener("compositionend", compositionEnded)
    surface.addEventListener("keydown", keyDown)
    surface.addEventListener("focusout", focusOut)
    surface.addEventListener("mousedown", mouseDown)
    surface.addEventListener("mousemove", mouseMove)
    surface.ownerDocument.addEventListener("mouseup", mouseUp)
    dom.window.addEventListener("beforeprint", beforePrint)
    dom.window.addEventListener("afterprint", afterPrint)

  // -----------------------------------------------------------------------------------------
  // A commit
  // -----------------------------------------------------------------------------------------

  private def follow(commit: Commit): Unit =
    if !commit.isNoOp then
      if commit.documentChanged || commit.invalidated.nonEmpty then
        // From the end of a composition until what the browser wrote is put back, a commit waits
        // with it: the input's last import comes in the end's own task, and a placement then
        // moved blocks before an element the browser had taken out of its column (F-WL5P-13).
        if composing || catchUp != 0 || commit.meta.tags.contains(TransactionMeta.CompositionTag)
        then keepUp(commit)
        else project(touchedBy(commit), commit.invalidated)
      if commit.previous.selection != commit.current.selection || commit.documentChanged then
        markActive()
      shown = commit.current.revision
      announce(shown)

  // The blocks a commit touched.
  private def touchedBy(commit: Commit): Set[NodeId] =
    val changes = commit.changes
    if hyphenation(document) || changes.documentReplaced then
      document.childrenOf(document.rootId).toSet
    else
      (changes.changedNodes ++ changes.touchedAncestors ++ commit.invalidated)
        .filter(document.contains)
        .flatMap(topOf)

  private def project(touchedNow: Set[NodeId], invalidated: Set[NodeId]): Unit =
    val began    = dom.window.performance.now()
    val document = this.document
    val tops     = document.childrenOf(document.rootId)
    val touched  = touchedNow ++ deferred.filter(document.contains)
    deferred.clear()
    // Blocks that are gone: their components go now. The same vector of blocks has lost none, and
    // the same notes and live stories.
    val goneKeys = mutable.ArrayBuffer.empty[(NodeId, Int)]
    val notes    = session.state.fields.get(NoteIndex)
    val goneTops =
      if (tops eq shownTops) && notes.exists(_ eq shownNotes) && !storiesMoved then Vector.empty
      else
        val present = placedTops(document)
        shownPlaced = present
        byTop.keySet.filterNot(present).toVector
    shownTops = tops
    shownNotes = notes.orNull
    storiesMoved = false
    goneTops.foreach { gone =>
      byTop(gone).foreach(key => lookup(key).foreach(unmount))
      goneKeys ++= byTop(gone)
      byTop(gone).foreach(key => if topOfKey.get(key).contains(gone) then topOfKey.remove(key))
      byTop.remove(gone)
      measures.remove(gone)
      twins
        .get(gone)
        .foreach(twin =>
          if twin.column.isBound && !twin.column.isDisposed then Runtime.unmount(twin.column)
        )
      twins.remove(gone)
      watched.remove(gone).foreach { old =>
        sizes.unobserve(old)
        watchers.delete(old)
      }
    }
    sweep(goneKeys.iterator.map(_._1))
    touched.foreach(measures.remove)
    // A style or label that changed shows in the block and in its runs.
    refreshing = invalidated
      .filter(document.contains)
      .flatMap(id => Iterator.single(id) ++ PageSpecs.leaves(document, id).iterator.map(_._1.id))

    // Writes: what stands whole is brought to the document where it stands; a new block stands
    // behind the block before it until the pages are placed. Only the touched blocks are visited,
    // the new ones in the order of the document (WL5.6).
    val pass  = new Pass
    val fresh = mutable.HashSet.empty[NodeId]
    touched.foreach { top =>
      val inBody = document.parentOf(top).contains(document.rootId)
      if inBody || noteBlockOf(document, top).contains(top) then
        val pieces = index.getOrElse(top, Vector.empty)
        if pieces.isEmpty then
          (if inBody then fresh += top
        )
        else if pieces.length == 1 && layoutBlock(top) && whole(top) then
          val component = pieces.head.component
          component.parent.foreach { holder =>
            realizeTop(
              top,
              PageSpecs.whole(document, top),
              holder,
              holder.children.indexOf(component),
              pass
            )
          }
    }
    if fresh.nonEmpty then
      var at = 0
      while at < tops.length do
        val top = tops(at)
        if fresh(top) then
          val (holder, position) = after(tops.take(at))
          val spec = if layoutBlock(top) then PageSpecs.whole(document, top) else Spec.Leaf(top)
          realizeTop(top, spec, holder, position, pass)
        at += 1
    collect(pass)

    try
      compose(layoutInput(touched), touched, fresh = false)
      place(current, touched)
    finally refreshing = Set.empty
    fieldPasses()
    lastProjectMillis = dom.window.performance.now() - began

  // -----------------------------------------------------------------------------------------
  // Sizes that change without a commit (D-WL92)
  // -----------------------------------------------------------------------------------------

  // The element each measured block is watched by: its one part where it stands whole, else its twin.
  private val watched  = mutable.HashMap.empty[NodeId, dom.Element]
  private val watchers = js.Map.empty[dom.Element, NodeId]
  private val drifted  = mutable.LinkedHashSet.empty[NodeId]
  private var frame    = 0

  /** Tells the view of every block whose height the engine changed without a commit: a font that
    * arrived, an image that loaded, a browser that lays text out again once its fonts are known (as
    * Firefox does with its system fonts). Such a block is measured again and the pages composed
    * again in the next frame.
    */
  private val sizes: dom.ResizeObserver = new dom.ResizeObserver((entries, _) =>
    var fontMoved = false
    entries.foreach { entry =>
      probes.get(entry.target).foreach { known =>
        val boxes = entry.borderBoxSize
        val width = if boxes.length > 0 then boxes(0).inlineSize
        else entry.target.getBoundingClientRect().width
        if math.abs(width - known) > Px.Slack then
          probes.update(entry.target, width)
          fontMoved = true
      }
      watchers.get(entry.target).foreach { block =>
        measures.get(block).foreach { known =>
          val expected = known.extent.height - known.extent.spaceBefore - known.extent.spaceAfter
          val boxes    = entry.borderBoxSize
          val height   = if boxes.length > 0 then boxes(0).blockSize
          else entry.target.getBoundingClientRect().height / zoomFactor
          if math.abs(height - expected) > Px.Slack then drifted += block
        }
      }
    }
    if fontMoved then fontDrifts += 1
    if drifted.nonEmpty && !disposedFlag then
      if frame == 0 then frame = dom.window.requestAnimationFrame(_ => remeasure())
      sweepSoon()
    else if fontMoved && !disposedFlag then sweepSoon()
  )

  // F-WL5P-15. A font the engine finds only after the first layout (Firefox loads a system font such
  // as Calibri Light the first time a text asks for it, and lays the text out again a moment later)
  // changes the blocks set in it on the skipped pages, where no observer sees them, while those on
  // the rendered pages may keep their heights: then nothing drifts and nothing is swept. A probe per
  // font of the first layout, a line of the text set in it in the measuring box, watched by the
  // observer, sees the font arrive, and its change counts as a drift that the rendered pages did not
  // show: it sends a sweep.
  private val probes      = js.Map.empty[dom.Element, Double]
  private var fontDrifts  = 0
  private val ProbeLength = 64

  /** How often a probe saw a font change after the first layout (for the tests). */
  def fontChanges: Int = fontDrifts

  // One probe per font the text in `root` is set in: its family, weight, style and stretch, read once
  // per kind of element (its tag, class and style, and its block's), with the first characters of
  // the text, so that the glyphs it asks for are those of the document.
  private def probeFonts(root: dom.Element): Unit =
    if js.typeOf(js.Dynamic.global.ResizeObserver) != "undefined" then
      val owner = root.ownerDocument
      val box   = owner.createElement("div")
      box.setAttribute("class", "ember-page-probes")
      measureHost.appendChild(box)
      val read   = mutable.HashSet.empty[String]
      val fonts  = mutable.HashSet.empty[String]
      val walker = owner.createTreeWalker(root, dom.NodeFilter.SHOW_TEXT, null, false)
      def kind(element: dom.Element): String =
        s"${element.tagName}.${element.getAttribute("class")}.${element.getAttribute("style")}"
      while walker.nextNode() != null do
        val text    = walker.currentNode.asInstanceOf[dom.Text]
        val element = text.parentNode match
          case element: dom.Element => element
          case _                    => null
        val sample = text.data.trim
        if element != null && sample.nonEmpty then
          val block = Option(element.closest(".ember-page-column > *")).getOrElse(element)
          if read.add(kind(block) + "|" + kind(element)) then
            val style = dom.window.getComputedStyle(element)
            val font  =
              s"${style.fontStyle}|${style.fontWeight}|${style.getPropertyValue("font-stretch")}|${style.fontFamily}"
            if fonts.add(font) then
              val probe = owner.createElement("span").asInstanceOf[dom.html.Element]
              probe.setAttribute("style", "display:inline-block;white-space:pre")
              probe.style.fontFamily = style.fontFamily
              probe.style.fontWeight = style.fontWeight
              probe.style.fontStyle = style.fontStyle
              probe.style.setProperty("font-stretch", style.getPropertyValue("font-stretch"))
              probe.style.fontSize = style.fontSize
              probe.textContent = sample.take(ProbeLength)
              box.appendChild(probe)
              probes.update(probe, probe.getBoundingClientRect().width)
              sizes.observe(probe)
      ()

  // F-WL5P-1. What drifted on a rendered page drifted on the skipped pages as well, where no observer
  // sees it until the page is rendered, and the reader scrolling there would see the pages move: an
  // engine that lays its text out again after its first frames (Firefox with its system fonts), a
  // font that arrived, a style that changed. A drift therefore sends a sweep, in idle time, through
  // every block measured before it that no observer watches where it is rendered: whole on a skipped
  // page, or divided, as a block divided by the first layout was measured whole on the first page and
  // has no twin. Each is measured in the measuring box and compared with what the pages were composed
  // from; those that differ are measured again, the pages composed again. A sweep that ends looks
  // again, for blocks the new pages moved there meanwhile, and once more after a drift seen while it
  // ran, which may have reached the blocks it had checked. Nothing is swept without a drift: the first
  // layout measured every block where it stood.
  private var driftEpoch  = 0
  private var driftDuring = false
  private var sweepQueue  = Vector.empty[NodeId]
  private var sweepBegun  = false
  private var sweepHandle = 0
  private var sweepIdle   = false
  private val SweepBudget = 6.0

  /** Whether a sweep of the skipped pages' measures is waiting or running (for the tests). */
  def isSweeping: Boolean = sweepHandle != 0 || sweepBegun

  // A drift begins a sweep of what was measured before it, or, while one runs, asks for one more.
  private def sweepSoon(): Unit =
    if sweepBegun then driftDuring = true
    else
      driftEpoch += 1
      if sweepHandle == 0 && !disposedFlag then
        sweepHandle = later(deadline => sweepSlice(deadline), first = true)

  // Calls `run` in idle time where the engine has it, else after a moment, with the time it may take.
  private def later(run: (() => Double) => Unit, first: Boolean): Int =
    val window = dom.window.asInstanceOf[js.Dynamic]
    sweepIdle = js.typeOf(window.requestIdleCallback) == "function"
    if sweepIdle then
      val callback: js.Function1[js.Dynamic, Unit] =
        deadline => run(() => deadline.timeRemaining().asInstanceOf[Double])
      window.requestIdleCallback(callback, js.Dynamic.literal(timeout = 2000)).asInstanceOf[Int]
    else
      val began = () => dom.window.performance.now()
      dom.window.setTimeout(
        () => {
          val start = began()
          run(() => SweepBudget - (began() - start))
        },
        if first then 200.0 else 16.0
      )

  private def stopSweep(): Unit =
    if sweepHandle != 0 then
      if sweepIdle then dom.window.asInstanceOf[js.Dynamic].cancelIdleCallback(sweepHandle)
      else dom.window.clearTimeout(sweepHandle)
    sweepHandle = 0
    sweepQueue = Vector.empty
    sweepBegun = false
    driftDuring = false

  // The blocks measured before the last drift that no observer sees: all but those that stand whole
  // on a page the engine renders now.
  private def unseenBlocks: Vector[NodeId] =
    (document.childrenOf(document.rootId) ++ noteBlocks(document)).filter { block =>
      measures.get(block).exists(_.epoch < driftEpoch) && index
        .get(block)
        .exists(parts =>
          parts.nonEmpty && parts.forall(_.component.isBound) &&
            !(parts.length == 1 && boxOf(parts.head.component).exists(readable))
        )
    }

  private def sweepSlice(left: () => Double): Unit =
    sweepHandle = 0
    if !disposedFlag then
      if composing || frame != 0 then sweepHandle = later(sweepSlice, first = false)
      else
        if !sweepBegun then
          sweeps += 1
          sweepBegun = true
          sweepQueue = unseenBlocks
        val swept = mutable.LinkedHashSet.empty[NodeId]
        while sweepQueue.nonEmpty && (swept.isEmpty || left() > 1) do
          val block = sweepQueue.head
          sweepQueue = sweepQueue.tail
          swept += block
          measures.get(block).filter(_ => document.contains(block)).foreach { known =>
            val (now, moved) =
              box(block, known.width)(find => (extentOf(block, find), startsMoved(known, find)))
            if math.abs(now.height - known.extent.height) > Px.Slack || moved then drifted += block
            else known.epoch = driftEpoch
          }
        // What drifted keeps the twin it was measured in for a second, watched: a new twin in Firefox
        // may still change once.
        if drifted.nonEmpty then settleLater()
        if !keepTwins then
          dropTwins(block => !swept.contains(block) || index.get(block).exists(_.length > 1))
        // A divided block is watched by its twin from now on.
        watch(swept)
        sweptStale += drifted.size
        if drifted.nonEmpty then remeasure()
        if sweepQueue.isEmpty then sweepQueue = unseenBlocks
        if sweepQueue.isEmpty && driftDuring then
          driftDuring = false
          driftEpoch += 1
          sweeps += 1
          sweepQueue = unseenBlocks
        if sweepQueue.nonEmpty then sweepHandle = later(sweepSlice, first = false)
        else sweepBegun = false

  // Whether the lines of a block's text blocks begin elsewhere than its measure says: a divided block
  // shows its parts by these offsets, and a font may move where a line breaks and keep the height.
  private def startsMoved(known: Measure, find: NodeId => Option[AbstractComponent]): Boolean =
    known.starts.exists { (leaf, before) =>
      find(leaf)
        .flatMap(elementOf)
        .exists(element => startsOf(leaf, find, lineBoxes(leaf, element, find)) != before)
    }

  // Watches the blocks by the element they were measured by, or would be measured by next.
  private def watch(blocks: Iterable[NodeId]): Unit =
    blocks.foreach { block =>
      val target =
        twins
          .get(block)
          .flatMap(_.components.get(block))
          .map(_._1)
          .orElse(index.get(block).filter(_.length == 1).flatMap(_.headOption).map(_.component))
          .filter(_.isBound)
          .flatMap(elementOf)
      if watched.get(block) != target then
        watched.get(block).foreach { old =>
          sizes.unobserve(old)
          watchers.delete(old)
        }
        target match
          case Some(element) =>
            watched.update(block, element)
            watchers.update(element, block)
            sizes.observe(element)
          case None => watched.remove(block)
    }

  private def remeasure(): Unit =
    frame = 0
    if !disposedFlag then
      val blocks = drifted.toSet.filter(document.contains)
      drifted.clear()
      if blocks.nonEmpty then
        if composing then
          // Nothing moves under a composition: what drifted is laid out when it ends.
          blocks.foreach(measures.remove)
          deferred ++= blocks
        else
          ownWrite {
            blocks.foreach(measures.remove)
            compose(layoutInput(blocks), blocks, fresh = false)
            place(current, blocks)
          }
          announce(shown)

  // -----------------------------------------------------------------------------------------
  // Compositions (plan 5.7.4)
  // -----------------------------------------------------------------------------------------

  // Whether an input method composes in the host, from compositionstart to its end.
  private var composing = false
  // The blocks a composition changed, laid out when it ends, and what it invalidated.
  private val deferred        = mutable.LinkedHashSet.empty[NodeId]
  private var deferredInvalid = Set.empty[NodeId]
  private var catchUp         = 0

  private val compositionStarted: js.Function1[dom.Event, Unit] = _ => started()

  // What the browser writes while an input method composes, wherever it writes it: the blocks the
  // document did not change there are put back from it when the composition ends (plan 5.7.4).
  private val written = mutable.LinkedHashSet.empty[dom.Node]
  // Where it added a node or removed an element: a block it gave another shape (F-WL5P-10), or a
  // stray character it left beside the runs.
  private val reshaped                      = mutable.LinkedHashSet.empty[dom.Node]
  private var writing: dom.MutationObserver = null

  private def started(): Unit =
    composing = true
    if writing == null then
      writing = new dom.MutationObserver((records, _) => records.foreach(noted))
    elementOf(rootComponent).foreach(element =>
      writing.observe(
        element,
        new dom.MutationObserverInit:
          subtree = true
          childList = true
          characterData = true
      )
    )

  private def noted(record: dom.MutationRecord): Unit =
    written += record.target
    def elements(nodes: dom.NodeList[dom.Node]): Seq[dom.Node] =
      (0 until nodes.length).map(nodes(_)).filter(_.nodeType == dom.Node.ELEMENT_NODE)
    if record.`type` == "childList" then
      val removed = elements(record.removedNodes)
      if record.addedNodes.length > 0 || removed.nonEmpty then reshaped += record.target
      // An element the browser took out of its place or put into another is a block's of its own:
      // a part it removed from a column, as Chromium does with the second part of a paragraph it
      // joins over an edge, belongs to no block the column would name (F-WL5P-12).
      (removed ++ elements(record.addedNodes)).foreach { node =>
        written += node
        reshaped += node
      }

  private val compositionEnded: js.Function1[dom.Event, Unit] = _ => ended()

  // A composition whose end never came is over when a key says it is not composing (plan 5.7.4):
  // the input, which waits for the end as well and is deaf until it comes, is told the way an
  // input method tells it, before it sees the key. When the focus leaves the host, the input ends
  // the composition itself.
  private val keyDown: js.Function1[dom.Event, Unit] = event =>
    val key    = event.asInstanceOf[dom.KeyboardEvent]
    val itsOwn =
      key.asInstanceOf[js.Dynamic].isComposing.asInstanceOf[js.UndefOr[Boolean]].getOrElse(false)
    val wasComposing = composing
    if !composing then if key.keyCode == 229 then pinSelection() else unpinSoon()
    if composing && !itsOwn && key.keyCode != 229 then
      ended()
      val init = js.Dynamic.literal(bubbles = true, data = "")
      surface.dispatchEvent(
        js.Dynamic
          .newInstance(js.Dynamic.global.CompositionEvent)("compositionend", init)
          .asInstanceOf[dom.Event]
      ): Unit
    val vertical   = key.key == "ArrowDown" || key.key == "ArrowUp"
    val horizontal = key.key == "ArrowRight" || key.key == "ArrowLeft"
    if (vertical || horizontal) && !wasComposing && !itsOwn && !disposedFlag &&
      !event.defaultPrevented && !key.ctrlKey && !key.altKey && !key.metaKey &&
      (overCut(key.key, key.shiftKey) ||
        vertical && overEdge(key.key == "ArrowDown", key.shiftKey))
    then event.preventDefault()

  /** ArrowDown on the lowest line of a column goes to the top line of the next column that holds
    * text, ArrowUp on the highest line to the lowest line of the one before, at the caret's x; with
    * Shift the selection is extended there (D-WL159). Within a column the engine's own step stays.
    * Firefox 155, as the CI's Linux runs it, went from the last line of a page to the last line of
    * the next page (F-WL5P-11), and from a page whose section has several columns it may land on
    * the next page's box (D-WL101): where an engine steps between the boxes of the pages is its
    * own, the view's step is the same in every engine. Returns whether the view took the step.
    */
  private def overEdge(down: Boolean, extend: Boolean): Boolean =
    val selection = dom.window.getSelection()
    if selection == null || selection.rangeCount == 0 then false
    else
      selection.focusNode match
        case text: dom.Text if text.parentNode != null && surface.contains(text) =>
          val parent = text.parentNode.asInstanceOf[dom.Element]
          val here   = Option(parent.closest(".ember-page-column"))
            .filter(_ => parent.closest(s"[${PageStyle.HeaderCopy}]") == null)
          val columns = pages.iterator.flatMap(_.columns.iterator).flatMap(elementOf).toVector
          here.flatMap(column => Option(columns.indexWhere(_ eq column)).filter(_ >= 0)).exists {
            at =>
              caretLine(text, selection.focusOffset).exists { (caret, x) =>
                val lines = textNodes(columns(at)).filter(_.data.nonEmpty).flatMap { node =>
                  if down then lineOf(node, node.data.length) else lineOf(node, 0)
                }
                // The caret is on the column's lowest line, or on its highest: no line beyond it.
                val atEdge =
                  if down then lines.forall(line => line.top < caret.bottom - 1)
                  else lines.forall(line => line.bottom > caret.top + 1)
                val others =
                  if down then columns.drop(at + 1).iterator
                  else columns.take(at).reverseIterator
                atEdge && others
                  .map(column => column -> textNodes(column).filter(_.data.nonEmpty))
                  .find(_._2.nonEmpty)
                  .exists { (next, texts) =>
                    // At the same distance from the column's left edge: the columns of a page stand
                    // side by side, those of two pages one above the other.
                    val from           = columns(at).getBoundingClientRect().left
                    val (node, offset) = placeIn(next, texts, x - from, down)
                    if extend then selection.extend(node, offset)
                    else selection.collapse(node, offset)
                    reveal(node, offset)
                    true
                  }
              }
          }
        case _ => false

  /** F-WL10-1. A cell of a row that a page cuts (D-WL221) shows its text in parts, one on each
    * page, each in its page's part of the table. The engine's caret keys follow the table: from the
    * end of the cell's first part to the next cell on the same page, from its last line to the row
    * below. Word goes on in the cell's text, and so does the view: ArrowRight at the end of a part
    * (or before the spaces that end it) goes to the start of the next part, ArrowLeft at the start
    * of a part to the end of the one before, ArrowDown on a part's lowest line to the top line of
    * the next part and ArrowUp on its highest line to the lowest line of the one before, at the
    * caret's x; with Shift the selection is extended there. Everywhere else the engine's step
    * stays. Returns whether the view took the step.
    */
  private def overCut(key: String, extend: Boolean): Boolean =
    val selection = dom.window.getSelection()
    if selection == null || selection.rangeCount == 0 then false
    else
      val focus  = selection.focusNode
      val offset = selection.focusOffset
      if focus == null || !surface.contains(focus) then false
      else
        cutCellParts(focus).exists { (parts, at) =>
          val part                                    = parts(at)
          def go(node: dom.Node, place: Int): Boolean =
            if extend then selection.extend(node, place) else selection.collapse(node, place)
            reveal(node, place)
            true
          def shown(element: dom.Element): Vector[dom.Text] =
            textNodes(element).filter(_.data.nonEmpty)
          key match
            case "ArrowRight" | "ArrowLeft" =>
              val rtl    = dom.window.getComputedStyle(part).direction == "rtl"
              val onward = (key == "ArrowRight") != rtl
              if onward && at + 1 < parts.length && beside(part, focus, offset, after = true)
                  .forall(_.isWhitespace)
              then shown(parts(at + 1)).headOption.exists(go(_, 0))
              else if !onward && at > 0 && beside(part, focus, offset, after = false).isEmpty then
                shown(parts(at - 1)).lastOption.exists(text => go(text, text.data.length))
              else false
            case "ArrowDown" | "ArrowUp" =>
              val down = key == "ArrowDown"
              val next = if down then at + 1 else at - 1
              next >= 0 && next < parts.length && (focus match
                case text: dom.Text =>
                  caretLine(text, offset).exists { (caret, x) =>
                    val lines = shown(part).flatMap { node =>
                      if down then lineOf(node, node.data.length) else lineOf(node, 0)
                    }
                    // The caret is on the part's lowest line, or on its highest.
                    val atEdge =
                      if down then lines.forall(line => line.top < caret.bottom - 1)
                      else lines.forall(line => line.bottom > caret.top + 1)
                    val target = shown(parts(next))
                    atEdge && target.nonEmpty && {
                      val from          = part.getBoundingClientRect().left
                      val (node, place) = placeIn(parts(next), target, x - from, down)
                      go(node, place)
                    }
                  }
                case _ => false)
            case _ => false
        }

  // The parts of the text block a node is in, with the number of the part that holds it, where the
  // block stands in a cell of a body and in more than one part.
  private def cutCellParts(node: dom.Node): Option[(Vector[dom.Element], Int)] =
    val document = this.document
    var at       = node.parentNode
    var found    = Option.empty[(Vector[dom.Element], Int)]
    var done     = false
    while !done && at != null && !(at eq surface) do
      at match
        case element: dom.Element if element.hasAttribute("data-ember-node") =>
          val id = NodeId(element.getAttribute("data-ember-node"))
          if PageSpecs.isTextBlock(document, id) then
            done = true
            val parts = elementsOf(id)
            val index = parts.indexWhere(_ eq element)
            if index >= 0 && parts.length > 1 && cellOf(element).isDefined then
              found = Some(parts -> index)
        case _ => ()
      at = at.parentNode
    found

  // The text of a part after a place, or before it.
  private def beside(part: dom.Element, node: dom.Node, offset: Int, after: Boolean): String =
    val range = surface.ownerDocument.createRange()
    if after then
      range.setStart(node, offset)
      range.setEnd(part, part.childNodes.length)
    else
      range.setStart(part, 0)
      range.setEnd(node, offset)
    range.toString

  // The line a caret stands on and its x: that of the character after the place, or of the one
  // before it at the end of its text. None where a wrapped line breaks, where the place is the end of
  // one line and the start of the next and only the engine knows which it shows.
  private def caretLine(text: dom.Text, offset: Int): Option[(dom.DOMRect, Double)] =
    val before = if offset > 0 then lineOf(text, offset) else None
    val after  = if offset < text.data.length then charLine(text, offset) else None
    (before, after) match
      case (Some(one), Some(other)) if !sameLine(one, other) => None
      case (_, Some(line))                                   => Some(line -> line.left)
      case (Some(line), None)                                => Some(line -> line.right)
      case _                                                 => None

  // The rectangle of the character after a place.
  private def charLine(text: dom.Text, offset: Int): Option[dom.DOMRect] =
    val range = surface.ownerDocument.createRange()
    range.setStart(text, offset)
    range.setEnd(text, offset + 1)
    val rects = range.getClientRects()
    if rects.length == 0 then None else Some(rects(0))

  // Whether two rectangles of text stand on one line: they overlap from top to bottom.
  private def sameLine(one: dom.DOMRect, other: dom.DOMRect): Boolean =
    one.top < other.bottom - 1 && other.top < one.bottom - 1

  // The place on the top line of a column, or on its lowest, nearest to `dx` from the column's left
  // edge. The line is scrolled into view first: the engine finds a place only for a point on screen.
  private def placeIn(
      column: dom.Element,
      texts: Vector[dom.Text],
      dx: Double,
      top: Boolean
  ): (dom.Node, Int) =
    val fallback: (dom.Node, Int) =
      if top then texts.head -> 0 else texts.last -> texts.last.data.length
    val end =
      if top then
        texts.flatMap(node => lineOf(node, 0).map(line => (node, 0, line))).minByOption(_._3.top)
      else
        texts
          .flatMap(node =>
            lineOf(node, node.data.length).map(line => (node, node.data.length, line))
          )
          .maxByOption(_._3.bottom)
    end
      .flatMap { (node, offset, _) =>
        reveal(node, offset)
        lineOf(node, offset).flatMap { found =>
          val box    = column.getBoundingClientRect()
          val inside = (box.left + 1).max((box.left + dx).min(box.right - 1))
          val middle = (found.top + found.bottom) / 2
          caretAt(inside, if top then below(inside, middle) else middle)
            .filter((place, _) => column.contains(place))
            .map {
              // The end of a wrapped line is the start of the next as well, which an engine may show:
              // the place before the line's last character stays on the line.
              case (text: dom.Text, at)
                  if at > 0 && charLine(text, at).exists(!sameLine(_, found)) &&
                    lineOf(text, at).exists(sameLine(_, found)) =>
                (text, at - 1)
              case other => other
            }
        }
      }
      .getOrElse(fallback)

  // Scrolls what holds the surface so that a place shows, as the engine does after its own step.
  private def reveal(node: dom.Node, offset: Int): Unit =
    node match
      case text: dom.Text =>
        val margin  = 8.0
        var element = text.parentNode match
          case found: dom.Element => found
          case _                  => null
        while element != null do
          val overflow = dom.window.getComputedStyle(element).getPropertyValue("overflow-y")
          if (overflow == "auto" || overflow == "scroll") && element.scrollHeight > element.clientHeight
          then
            lineOf(text, offset).foreach { line =>
              val box = element.getBoundingClientRect()
              if line.bottom > box.bottom then
                element.scrollTop += line.bottom - box.bottom + margin
              else if line.top < box.top then element.scrollTop -= box.top - line.top + margin
            }
          element = element.parentNode match
            case found: dom.Element => found
            case _                  => null
        lineOf(text, offset) match
          case Some(line) =>
            val height = dom.window.innerHeight
            if line.bottom > height then
              dom.window.scrollBy(0, math.ceil(line.bottom - height + margin).toInt)
            else if line.top < 0 then dom.window.scrollBy(0, math.floor(line.top - margin).toInt)
          case None =>
            Option(text.parentNode)
              .collect { case element: dom.Element => element }
              .foreach(
                _.asInstanceOf[js.Dynamic].scrollIntoView(js.Dynamic.literal(block = "nearest"))
              )
      case _ => ()

  private val focusOut: js.Function1[dom.Event, Unit] = _ => if composing then ended()

  private def ended(): Unit =
    composing = false
    if writing != null then
      writing.takeRecords().foreach(noted)
      writing.disconnect()
    // After every listener of the event, the input's last import of the composed text included.
    if catchUp == 0 && !disposedFlag then
      catchUp = dom.window.setTimeout(
        () =>
          catchUp = 0
          settle()
        ,
        0
      )

  // Lays out what the composition changed, now that nobody types into it.
  private def settle(): Unit =
    if !disposedFlag && !composing then
      val foreign = putBack()
      if deferred.nonEmpty || foreign.nonEmpty then
        val invalid = deferredInvalid
        deferredInvalid = Set.empty
        ownWrite {
          foreign.foreach(rebuild)
          if deferred.nonEmpty then project(Set.empty, invalid)
        }
        announce(shown)
      unpinSoon()

  // The pages the DOM selection stood on when an input method's key came, kept rendered until its
  // composition has ended and its blocks are laid out (D-WL128). Chromium loses a composition that
  // starts on a page it skips: over a selection that the document has just removed at the key
  // (D-WL93), the page that held it is no longer relevant to the engine once the selection is a
  // caret, and an input method that starts there writes its text into another block and leaves a
  // stray character behind (the open case of F-WL2-9).
  private val pinned    = mutable.ArrayBuffer.empty[PageElement]
  private var unpinning = 0

  private def pinSelection(): Unit =
    val selection = dom.window.getSelection()
    if selection != null && selection.rangeCount > 0 then
      Vector(selection.anchorNode, selection.focusNode).filter(_ != null).foreach { node =>
        pages.find(page => elementOf(page.element).exists(_.contains(node))).foreach { page =>
          if !pinned.exists(_ eq page.element) then
            page.element.setStyle("content-visibility", "visible")
            pinned += page.element
        }
      }

  // Gives the pages back to the engine a frame later, when nothing composes: a key that was an
  // input method's and began no composition, or a composition that has been laid out.
  private def unpinSoon(): Unit =
    if pinned.nonEmpty && unpinning == 0 && !disposedFlag then
      unpinning = dom.window.requestAnimationFrame(_ =>
        unpinning = 0
        if !composing && !disposedFlag then
          pinned.foreach(element =>
            if element.isBound && !element.isDisposed then element.removeStyle("content-visibility")
          )
          pinned.clear()
      )

  // The blocks the browser wrote into while it composed and that do not show the document: rebuilt
  // from it, the text its runs show compared first, so that a block whose text the browser only
  // touched and left as it was is not. A block the composition changed is among them when the
  // browser wrote it into another shape than its parts: Chromium, left to itself over a selection
  // across an edge, joins the two elements (F-WL2-8), and the parts cannot take the text the way
  // they show it, so the layout would keep what Chromium left (F-WL5P-10).
  private def putBack(): Vector[NodeId] =
    if written.isEmpty then Vector.empty
    else
      val owners = mutable.HashMap.empty[dom.Node, NodeId]
      byTop.keysIterator.foreach(top =>
        index
          .getOrElse(top, Vector.empty)
          .foreach(piece => elementOf(piece.component).foreach(owners.update(_, top)))
      )
      def topAround(node: dom.Node): Option[NodeId] =
        var at    = node
        var found = Option.empty[NodeId]
        while found.isEmpty && at != null do
          found = owners.get(at)
          at = at.parentNode
        found
      val touched = written.iterator.flatMap(topAround).toSet
      val other   = reshaped.iterator.flatMap(topAround).toSet
      written.clear()
      reshaped.clear()
      val document = this.document
      touched.iterator
        .filter(document.contains)
        .filter(top => other(top) || !shownAsDocument(top))
        .toVector

  // Whether every run of a block shows the run's text, and no element of it holds a stranger.
  private def shownAsDocument(top: NodeId): Boolean =
    val document = this.document
    val parts    = index.getOrElse(top, Vector.empty).flatMap(piece => elementOf(piece.component))
    def inItsPart(element: dom.Element): Boolean =
      element.isConnected && parts.exists(_.contains(element))
    PageSpecs.leaves(document, top).forall { (leaf, _) =>
      leaf match
        case run: TextNode =>
          val pieces = index
            .getOrElse(run.id, Vector.empty)
            .collect(piece =>
              piece.component match
                case element: TextRunElement => element
            )
          pieces.map(domText).mkString == run.text &&
          pieces.forall(element =>
            elementOf(element).forall(shown => inItsPart(shown) && onlyItsOwn(element, shown))
          )
        case _ => true
    }

  // Whether a run's element holds only the text nodes its run put there.
  private def onlyItsOwn(run: TextRunElement, element: dom.Element): Boolean =
    val own = run.textHosts.flatMap((host, _) => DomNodes.option(host)).toSet
    def walk(node: dom.Node): Boolean =
      val children = node.childNodes
      (0 until children.length).forall { at =>
        children(at) match
          case text: dom.Text => own.exists(_ eq text)
          case child          => walk(child)
      }
    walk(element)

  /** A commit while an input method composes: the browser has written the text already, and a page
    * that moved or a part that was rebuilt under it would end the composition. So nothing is
    * measured, composed or moved. The parts of a run take the text as the browser shows it: a part
    * keeps what its own text node holds now, the run's text being their texts in order. The blocks
    * are laid out when the composition ends.
    */
  private def keepUp(commit: Commit): Unit =
    deferred ++= touchedBy(commit)
    deferredInvalid ++= commit.invalidated
    commit.changes.textSplices.foreach { (id, splices) =>
      document.node(id).collect { case text: TextNode => text }.foreach { run =>
        val pieces = index
          .getOrElse(id, Vector.empty)
          .filter(_.component.isBound)
          .collect(piece =>
            piece.component match
              case element: TextRunElement => (piece, element)
          )
        pieces match
          case Vector((piece, element)) if element.shownRange.isEmpty =>
            if element.text != run.text then
              splices.foreach(splice =>
                element.spliceText(splice.start, splice.deleteCount, splice.inserted)
              )
            piece.shows = run
          case _ if pieces.nonEmpty =>
            val shown = pieces.map((_, element) => domText(element))
            if shown.mkString == run.text then
              var at = 0
              pieces.zip(shown).foreach { case ((piece, element), text) =>
                element.setText(run.text)
                element.showRange(at, at + text.length)
                piece.from = at
                piece.to = at + text.length
                piece.shows = run
                at += text.length
              }
          case _ => ()
      }
    }
    // A commit of the composition after its end: laid out as soon as the input is through.
    if !composing then ended()

  // What a run's element shows in its text nodes now.
  private def domText(element: TextRunElement): String =
    element.textHosts
      .flatMap((host, _) => DomNodes.option(host).collect { case text: dom.Text => text.data })
      .mkString

  // -----------------------------------------------------------------------------------------
  // The mouse (plan 5.7.4, F-WL2-5)
  // -----------------------------------------------------------------------------------------

  /** Two presses the engines answer wrong over pages, and the view answers itself. The selection it
    * sets is the DOM's, and the input reads it into the document as it reads every click.
    *
    * A triple click selects the paragraph, from its first character to its last on whatever pages
    * it stands; the engines take the element for the paragraph and select one part. A press outside
    * every page body (on the desk between two pages, in a page's margin, on a copy of a header row)
    * lands in each engine somewhere else, or nowhere; here it lands at the nearest place of the
    * nearest body: at the start or the end of the line beside it, the first line of the body below
    * it, the last of the body above it. With Shift it extends the selection there.
    */
  private val mouseDown: js.Function1[dom.Event, Unit] = event =>
    val mouse = event.asInstanceOf[dom.MouseEvent]
    if !disposedFlag && !composing && mouse.button == 0 then
      val target = mouse.target match
        case element: dom.Element => Some(element)
        case node: dom.Node       => Option(node.parentNode).collect { case e: dom.Element => e }
        case _                    => None
      target.filter(element => !measureHostContains(element)).foreach { element =>
        val inBody = element.closest(".ember-page-body") != null &&
          element.closest(s"[${PageStyle.HeaderCopy}]") == null
        cellDrag = if inBody then cellOf(element).orNull else null
        val story = Option(element.closest(".ember-page-story")).flatMap(areaOf)
        if story.exists((area, _) => pressedOnStory(area, mouse)) then event.preventDefault()
        else if story.exists((area, _) => area.live && activeStory.contains(area.story)) then ()
        // A text box's text is the engine's to place the caret in (WL9).
        else if element.closest(".ember-text-box") != null then ()
        else if inBody && mouse.detail == 3 then
          paragraphAround(element).foreach { (from, to) =>
            event.preventDefault()
            dom.window
              .getSelection()
              .asInstanceOf[js.Dynamic]
              .setBaseAndExtent(from._1, from._2, to._1, to._2)
          }
        else if !inBody then
          nearestPlace(mouse.clientX, mouse.clientY, element).foreach { (node, offset) =>
            event.preventDefault()
            surface.asInstanceOf[js.Dynamic].focus(js.Dynamic.literal(preventScroll = true))
            val selection = dom.window.getSelection()
            if mouse.shiftKey && selection.rangeCount > 0 then selection.extend(node, offset)
            else selection.collapse(node, offset)
          }
      }

  // The cell a drag began in, while the button is down.
  private var cellDrag: dom.Element | Null = null

  /** A drag from a cell into a cell of the same table on another page: the range from the one to
    * the other, which the table selection takes as its corners (D-WL106). Each part of a table is a
    * table element of its own, and Firefox selects cells only within one; Chromium and WebKit get
    * the same range they make themselves.
    */
  private val mouseMove: js.Function1[dom.Event, Unit] = event =>
    val mouse = event.asInstanceOf[dom.MouseEvent]
    val start = cellDrag
    if start != null then
      if (mouse.buttons & 1) == 0 || disposedFlag || composing then cellDrag = null
      else
        Option(surface.ownerDocument.elementFromPoint(mouse.clientX, mouse.clientY))
          .filter(surface.contains)
          .flatMap(cellOf)
          .filter(cell => !(cell eq start) && apart(start, cell))
          .foreach { cell =>
            val selection = dom.window.getSelection().asInstanceOf[js.Dynamic]
            if before(start, cell) then
              selection.setBaseAndExtent(start, 0, cell, cell.childNodes.length)
            else selection.setBaseAndExtent(start, start.childNodes.length, cell, 0)
          }

  private val mouseUp: js.Function1[dom.Event, Unit] = _ => cellDrag = null

  // The cell of a body that holds `element`, not one of a copied header row.
  private def cellOf(element: dom.Element): Option[dom.Element] =
    Option(element.closest("td, th"))
      .filter(cell => cell.closest(".ember-page-body") != null)
      .filter(cell => cell.closest(s"[${PageStyle.HeaderCopy}]") == null)

  // Two cells in different parts of one table: tables of different elements, labelled as one node.
  private def apart(one: dom.Element, other: dom.Element): Boolean =
    (Option(one.closest("table")), Option(other.closest("table"))) match
      case (Some(a), Some(b)) =>
        !(a eq b) && a.getAttribute("data-ember-node") != null &&
        a.getAttribute("data-ember-node") == b.getAttribute("data-ember-node")
      case _ => false

  // Whether an element comes before another in the document.
  private def before(one: dom.Node, other: dom.Node): Boolean =
    (one.compareDocumentPosition(other) & dom.Node.DOCUMENT_POSITION_FOLLOWING) != 0

  private def measureHostContains(element: dom.Element): Boolean =
    measureHost != null && measureHost.contains(element)

  // The first and the last place of the text block a part of which holds `element`.
  private def paragraphAround(element: dom.Element): Option[((dom.Node, Int), (dom.Node, Int))] =
    val document = this.document
    val parts    = mutable.HashMap.empty[dom.Node, NodeId]
    index.foreach { (id, pieces) =>
      if PageSpecs.isTextBlock(document, id) then
        pieces.foreach(piece => elementOf(piece.component).foreach(parts.update(_, id)))
    }
    var at: dom.Node = element
    var block        = Option.empty[NodeId]
    while block.isEmpty && at != null do
      block = parts.get(at)
      at = at.parentNode
    block.flatMap { id =>
      val elements = elementsOf(id)
      for
        first <- elements.headOption
        last  <- elements.lastOption
      yield
        val start = textNodes(first).headOption.fold[(dom.Node, Int)]((first, 0))(_ -> 0)
        val end = textNodes(last).lastOption.fold[(dom.Node, Int)]((last, last.childNodes.length))(
          text => text -> text.data.length
        )
        (start, end)
    }

  // The text nodes under an element, in order, those of copies of header rows left out.
  private def textNodes(element: dom.Element): Vector[dom.Text] =
    val found                      = Vector.newBuilder[dom.Text]
    def walk(node: dom.Node): Unit =
      node match
        case text: dom.Text                                                 => found += text
        case inner: dom.Element if inner.hasAttribute(PageStyle.HeaderCopy) => ()
        case _                                                              =>
          val children = node.childNodes
          (0 until children.length).foreach(at => walk(children(at)))
    walk(element)
    found.result()

  // The place of the nearest body for a press at (x, y) outside every body.
  private def nearestPlace(x: Double, y: Double, element: dom.Element): Option[(dom.Node, Int)] =
    val box = Option(element.closest(".ember-page")).flatMap(found =>
      pages.find(page => elementOf(page.element).exists(_ eq found))
    ) orElse {
      // On the desk: the page nearest to the press, above or below it.
      pages
        .flatMap(page => elementOf(page.element).map(page -> _.getBoundingClientRect()))
        .minByOption((_, rect) =>
          if y < rect.top then rect.top - y else if y > rect.bottom then y - rect.bottom else 0.0
        )
        .map(_._1)
    }
    box.flatMap { page =>
      elementOf(page.body).flatMap { body =>
        val texts = textNodes(body).filter(_.data.nonEmpty)
        if texts.isEmpty then None
        else
          val rect   = body.getBoundingClientRect()
          val first  = lineOf(texts.head, 0)
          val last   = lineOf(texts.last, texts.last.data.length)
          val inside = (rect.left + 1).max(x.min(rect.right - 1))
          if first.exists(line => y < line.top) then Some(texts.head -> 0)
          else if last.exists(line => y > line.bottom) then
            Some(texts.last -> texts.last.data.length)
          else
            val above = math.max(y, rect.top + 1).min(rect.bottom - 1)
            caretAt(inside, below(inside, above)).orElse(Some(texts.head -> 0))
      }
    }

  // Below the copies of header rows at that height, which hold no place of the document.
  private def below(x: Double, y: Double): Double =
    val owner = surface.ownerDocument
    var at    = y
    var guard = 0
    var copy  = Option(owner.elementFromPoint(x, at)).flatMap(e =>
      Option(e.closest(s"[${PageStyle.HeaderCopy}]"))
    )
    while copy.isDefined && guard < 8 do
      at = copy.get.getBoundingClientRect().bottom + 1
      copy = Option(owner.elementFromPoint(x, at)).flatMap(e =>
        Option(e.closest(s"[${PageStyle.HeaderCopy}]"))
      )
      guard += 1
    at

  // The rectangle of the line a place of a text node is on.
  private def lineOf(text: dom.Text, offset: Int): Option[dom.DOMRect] =
    val range = surface.ownerDocument.createRange()
    val at    = math.min(offset, text.data.length)
    if at > 0 then range.setStart(text, at - 1) else range.setStart(text, 0)
    range.setEnd(text, math.min(text.data.length, math.max(at, 1)))
    val rects = range.getClientRects()
    if rects.length == 0 then None else Some(rects(if at > 0 then rects.length - 1 else 0))

  // The engine's place for a point: `caretPositionFromPoint` where there is one, else
  // `caretRangeFromPoint`. Only a place in text counts.
  private def caretAt(x: Double, y: Double): Option[(dom.Node, Int)] =
    val owner                          = surface.ownerDocument.asInstanceOf[js.Dynamic]
    val found: Option[(dom.Node, Int)] =
      if !js.isUndefined(owner.caretPositionFromPoint) then
        Option(owner.caretPositionFromPoint(x, y))
          .filterNot(js.isUndefined)
          .map(p => (p.offsetNode.asInstanceOf[dom.Node], p.offset.asInstanceOf[Int]))
      else if !js.isUndefined(owner.caretRangeFromPoint) then
        Option(owner.caretRangeFromPoint(x, y))
          .filterNot(js.isUndefined)
          .map(r => (r.startContainer.asInstanceOf[dom.Node], r.startOffset.asInstanceOf[Int]))
      else None
    found.filter((node, _) =>
      node.isInstanceOf[dom.Text] && node.parentNode != null &&
        node.parentNode.asInstanceOf[dom.Element].closest(".ember-page-body") != null &&
        node.parentNode.asInstanceOf[dom.Element].closest(s"[${PageStyle.HeaderCopy}]") == null
    )

  // Whether every node of a block has one component: the block stands whole.
  private def whole(top: NodeId): Boolean =
    byTop.getOrElse(top, Set.empty).forall(_._2 == 0)

  // Where a new block goes until the pages are placed: behind the last part of the nearest block
  // before it that has one, else at the start of the first column.
  private def after(before: Vector[NodeId]): (AbstractComponent, Int) =
    before.reverseIterator
      .flatMap(id => index.get(id).flatMap(_.lastOption))
      .map(_.component)
      .find(component => component.isBound && component.parent.isDefined)
      .map(component =>
        val holder = component.parent.get
        (holder, holder.children.indexOf(component) + 1)
      )
      .getOrElse((pages.head.columns.head, 0))

  // The block of the layout a node is in: a note's block, or the root's child (a section break for
  // the headers and footers under it).
  private def topOf(id: NodeId): Option[NodeId] =
    val document = this.document
    if document.node(id).exists(_.isInstanceOf[HeaderFooterNode]) then None
    else storyBlockOf(document, id).orElse(Sections.topOf(document, id))

  // The block of a note, a header, a footer or a text box a node is in, or is.
  private def storyBlockOf(document: DocumentRead, id: NodeId): Option[NodeId] =
    var current = id
    var parent  = document.parentOf(id)
    while parent.isDefined && !document
        .node(parent.get)
        .exists(node =>
          node.isInstanceOf[NoteNode] || node.isInstanceOf[HeaderFooterNode] ||
            node.isInstanceOf[TextBoxNode]
        )
    do
      current = parent.get
      parent = document.parentOf(current)
    parent.map(_ => current)

  // Whether a root's child is a block the composer lays out: not a section break.
  private def layoutBlock(top: NodeId): Boolean =
    document.node(top).exists(node => !node.isInstanceOf[SectionNode])

  // The input of the composer, read again where `touched` changed (WL5.6).
  private val inputs = new LayoutInputs

  private def layoutInput(touched: Set[NodeId]): LayoutInput =
    inputs.of(document, resolver.contextOf(document), touched)

  private def announce(revision: Revision): Unit =
    listeners.foreach { (_, listener) =>
      try listener(revision)
      catch case _: Throwable => ()
    }

  // -----------------------------------------------------------------------------------------
  // Components: realizing parts
  // -----------------------------------------------------------------------------------------

  /** One placement: the parts each block made in it, and what each node has had so far. */
  private final class Pass:
    val produced = mutable.HashMap.empty[NodeId, mutable.HashSet[(NodeId, Int)]]
    val counters = mutable.HashMap.empty[NodeId, mutable.HashMap[NodeId, Int]]
    val totals   = mutable.HashMap.empty[NodeId, Map[NodeId, Int]]
    val specs    = mutable.HashMap.empty[NodeId, Vector[Spec]]
    val all      = mutable.HashSet.empty[(NodeId, Int)]
    val replaced = mutable.ArrayBuffer.empty[AbstractComponent]
    // The run pieces, by run and end, that end a part inside a word: they show a hyphen (WL9).
    val hyphens = mutable.HashSet.empty[(NodeId, Int)]

  private def lookup(key: (NodeId, Int)): Option[Piece] =
    index.get(key._1).flatMap(_.find(_.ordinal == key._2)).filterNot(_.component.isDisposed)

  private def register(piece: Piece): Unit =
    val others = index.getOrElse(piece.node, Vector.empty).filterNot(_.ordinal == piece.ordinal)
    index.update(piece.node, (others :+ piece).sortBy(_.ordinal))

  private def unmount(piece: Piece): Unit =
    if piece.component.isBound && !piece.component.isDisposed then Runtime.unmount(piece.component)

  // Drops what is disposed from the index: the pieces of the nodes named. Every place that unmounts
  // a piece names its node, so that a keystroke does not look through every node (WL5.6).
  private def sweep(nodes: Iterator[NodeId]): Unit =
    nodes.foreach { id =>
      index.get(id).foreach { found =>
        val live = found.filterNot(_.component.isDisposed)
        if live.isEmpty then index.remove(id)
        else if live.length != found.length then index.update(id, live)
      }
    }

  // Drops what is disposed from the index, of every node: after pages or columns went.
  private def sweepAll(): Unit =
    index.filterInPlace { (_, found) =>
      found.exists(!_.component.isDisposed)
    }
    index.mapValuesInPlace((_, found) => found.filterNot(_.component.isDisposed))

  /** Realizes one part of a top-level block at `at` in `holder`. */
  private def realizeTop(
      top: NodeId,
      spec: Spec,
      holder: AbstractComponent,
      at: Int,
      pass: Pass,
      lead: Int = 0
  ): AbstractComponent =
    val counter  = pass.counters.getOrElseUpdate(top, mutable.HashMap.empty)
    val totals   = pass.totals.getOrElse(top, Map.empty[NodeId, Int])
    val produced = pass.produced.getOrElseUpdate(top, mutable.HashSet.empty)
    realize(spec, holder, at, counter, totals, produced, pass, lead)

  private def realize(
      spec: Spec,
      holder: AbstractComponent,
      at: Int,
      counter: mutable.HashMap[NodeId, Int],
      totals: Map[NodeId, Int],
      produced: mutable.HashSet[(NodeId, Int)],
      pass: Pass,
      lead: Int
  ): AbstractComponent =
    val id      = spec.node
    val ordinal = counter.getOrElse(id, 0)
    counter.update(id, ordinal + 1)
    val key  = (id, ordinal)
    val node = document
      .node(id)
      .getOrElse(
        throw EditorContractViolation(s"The page view has no node `${id.value}` to show.")
      )
    // As the flow view: a component is brought up to date when its node changed, or when a derived
    // index changed how it looks (Commit.invalidated); else it shows its node already.
    val kept = lookup(key).filter(piece =>
      ((piece.shows eq node) && !refreshing(id)) || support.update(
        piece.component,
        node,
        document,
        profile
      )
    )
    val piece = kept.getOrElse {
      lookup(key).foreach(old => pass.replaced += old.component)
      val made = support.create(node, document, profile)
      made match
        case container: ContainerElement => container.holdChildren()
        case _                           => ()
      val fresh = new Piece(id, ordinal, made)
      register(fresh)
      fresh
    }
    val component = piece.component
    piece.shows = node
    put(component, holder, at)
    label(component, id)
    spec match
      case Spec.Run(_, from, to) =>
        component match
          case run: TextRunElement =>
            run.showRange(from, to)
            mark(run, PageStyle.Hyphen, pass.hyphens.contains((id, to)))
          case _ => ()
        piece.from = from
        piece.to = to
      case Spec.Element(_, children) =>
        component match
          case container: ContainerElement =>
            children.zipWithIndex.foreach { (child, j) =>
              realize(child, container.holder, lead + j, counter, totals, produced, pass, 0)
            }
            if container.editingTextBlock then
              container.showCaretPlaceholder(PageSpecs.needsLine(document, spec))
          case _ if children.isEmpty => ()
          case _                     =>
            throw EditorContractViolation(
              s"`${id.value}` has children and its view is no container: the page view cannot hold them."
            )
        component match
          case element: ElementComponent =>
            val total = totals.getOrElse(id, 1)
            mark(element, PageStyle.Continued, ordinal > 0)
            mark(element, PageStyle.Continues, ordinal < total - 1)
            mark(element, PageStyle.Justified, ordinal < total - 1 && justified(id))
          case _ => ()
      case Spec.Leaf(_) => ()
    produced += key
    pass.all += key
    component

  // Whether a text block is justified, for the last line of a part that continues (PageStyle).
  private def justified(id: NodeId): Boolean =
    PageSpecs.isTextBlock(document, id) && (formats.block(document, id).alignment match
      case Align.Justify | Align.Distribute => true
      case _                                => false)

  // The formats of the document the pages are brought to, resolved once per document.
  private def formats: FormatContext =
    val document = this.document
    known match
      case (read, context) if read eq document => context
      case _                                   =>
        val made = resolver.contextOf(document)
        known = (document, made)
        made

  private var known: (DocumentRead, FormatContext) | Null = null

  // -----------------------------------------------------------------------------------------
  // Tabs (DocumentTabs.lay)
  // -----------------------------------------------------------------------------------------

  // The text blocks in a block, the block itself if it is one.
  private def textBlocksIn(document: DocumentRead, block: NodeId): Vector[NodeId] =
    if PageSpecs.isTextBlock(document, block) then Vector(block)
    else document.childrenOf(block).toVector.flatMap(textBlocksIn(document, _))

  // The runs of a text block, its own and those in its inline elements, in order.
  private def runsUnder(document: DocumentRead, id: NodeId): Vector[NodeId] =
    document.childrenOf(id).toVector.flatMap { child =>
      document.node(child) match
        case Some(_: TextNode) => Vector(child)
        case _                 => runsUnder(document, child)
    }

  /** Lays out the tabs of a block's text blocks where `find` has their elements, in place or in the
    * twin, before the block is read: a tab's size moves the text behind it, and so where its lines
    * break.
    */
  private def layTabs(block: NodeId, find: NodeId => Option[AbstractComponent]): Unit =
    val document = this.document
    textBlocksIn(document, block).foreach { text =>
      val tabs = runsUnder(document, text).flatMap(run =>
        find(run)
          .collect { case element: TextRunElement => TabbedRun.tabsOf(element) }
          .getOrElse(Vector.empty)
      )
      if tabs.nonEmpty then
        find(text).flatMap(elementOf).foreach(element => layIn(text, element, tabs))
    }

  /** After a placement, the tabs of every part of the blocks it wrote: a part's lines are lines of
    * its paragraph, and its tabs end where the paragraph's would, against the column it stands in.
    */
  private def layPartTabs(tops: Iterable[NodeId]): Unit =
    val document = this.document
    tops.foreach { top =>
      textBlocksIn(document, top).foreach { text =>
        val tabbed = runsUnder(document, text)
          .flatMap(run => index.getOrElse(run, Vector.empty))
          .flatMap(piece =>
            piece.component match
              case element: TextRunElement if TabbedRun.tabsOf(element).nonEmpty =>
                elementOf(element).map(_ -> element)
              case _ => None
          )
        if tabbed.nonEmpty then
          index.getOrElse(text, Vector.empty).flatMap(piece => elementOf(piece.component)).foreach {
            part =>
              val tabs = tabbed
                .filter((element, _) => part.contains(element))
                .flatMap((_, run) => TabbedRun.tabsOf(run))
              if tabs.nonEmpty then layIn(text, part, tabs)
          }
      }
    }

  private def layIn(text: NodeId, element: dom.Element, tabs: Vector[RunTab]): Unit =
    Option(element.closest(".ember-page-column")).foreach(column =>
      DocumentTabs.lay(
        element,
        formats.block(document, text).tabStops,
        tabs,
        DocumentTabs.contentLeft(column, zoomFactor),
        zoomFactor
      )
    )

  // The widths of the labels of the document the pages are brought to, read once per document.
  private var labelWidths: (DocumentRead, NodeId => String) | Null = null

  private def labelWidth(id: NodeId): String =
    val document = this.document
    val known    = labelWidths
    val widths   = known match
      case (read, widths) if read eq document => widths
      case _                                  =>
        val value                    = documentProfile.labels.of(document)
        val context                  = resolver.contextOf(document)
        val widths: NodeId => String = id =>
          value.labels
            .get(id)
            .fold("")(label => DocumentLabels.width(label, context.block(document, id)))
        labelWidths = (document, widths)
        widths
    widths(id)

  /** Gives a block the width of its label ([[DocumentLabels]]) before it is measured: the label's
    * width moves the text of the first line, and so where the lines break.
    */
  private def label(component: AbstractComponent, id: NodeId): Unit =
    component match
      case element: ElementComponent =>
        elementOf(component).foreach { found =>
          val style  = found.asInstanceOf[dom.html.Element].style
          val wanted = labelWidth(id)
          if style.getPropertyValue(DocumentLabels.WidthProperty) != wanted then
            if wanted.isEmpty then style.removeProperty(DocumentLabels.WidthProperty): Unit
            else style.setProperty(DocumentLabels.WidthProperty, wanted)
        }
        // A paragraph that leaves itself out of the document's hyphenation (WL9).
        if hyphenating._1 && PageSpecs.isTextBlock(document, id) then
          mark(element, PageStyle.NoHyphens, formats.block(document, id).suppressHyphenation)
        // A floating picture leaves its line (WL9): [[placeFloats]] puts it where it stands.
        document.node(id) match
          case Some(image: ImageNode) =>
            val floating = Floats.of(image).map(_.floating)
            mark(element, PageStyle.Float, floating.isDefined)
            mark(element, PageStyle.FloatBehind, floating.exists(_.wrap == FloatWrap.Behind))
          case _ => ()
      case _ => ()

  // -----------------------------------------------------------------------------------------
  // Hyphenation (WL9)
  // -----------------------------------------------------------------------------------------

  // What the pages hyphenate: whether the document hyphenates, and the language of its text.
  private var hyphenating: (Boolean, Option[String]) = (false, None)

  /** Brings the pages and the measuring box to the document's hyphenation and language: the root of
    * both says the language of the document's text (`lang`), and hyphenates where the document
    * does. Whether it changed: then every block is measured again.
    */
  private def hyphenation(document: DocumentRead): Boolean =
    val wanted = (
      Hyphenation.of(document).auto,
      formats.textWith(document, document.rootId, MarkSet.empty).language.map(_.value)
    )
    if wanted == hyphenating then false
    else
      hyphenating = wanted
      Vector(rootComponent, measureRoot).foreach { root =>
        if root != null && root.isBound then
          mark(root, PageStyle.Hyphenate, wanted._1)
          wanted._2 match
            case Some(tag) => root.setAttribute("lang", tag)
            case None      => if root.attribute("lang").isDefined then root.removeAttribute("lang")
      }
      true

  // Whether a part that ends at `at` of a text block's text ends inside a word: after a soft hyphen,
  // or between two letters where the block is hyphenated.
  private def splitsWord(block: NodeId, at: Int): Boolean =
    val leaves                            = PageSpecs.leaves(document, block)
    def charAt(offset: Int): Option[Char] = leaves.collectFirst {
      case (text: TextNode, start) if offset >= start && offset < start + text.text.length =>
        text.text.charAt(offset - start)
    }
    charAt(at - 1) match
      case Some('\u00ad')                  => true
      case Some(before) if before.isLetter =>
        hyphenating._1 && charAt(at).exists(_.isLetter) &&
        !formats.block(document, block).suppressHyphenation
      case _ => false

  private def mark(element: ElementComponent, attribute: String, on: Boolean): Unit =
    if element.isBound then
      val has = element.attribute(attribute).isDefined
      if on && !has then element.setAttribute(attribute, "")
      else if !on && has then element.removeAttribute(attribute)

  // Puts a component at `at` in `holder`: moved in one step if it stands elsewhere, mounted if new.
  private def put(component: AbstractComponent, holder: AbstractComponent, at: Int): Unit =
    if component.isBound then
      val there =
        component.parent.exists(_ eq holder) && holder.children.lift(at).exists(_ eq component)
      if !there then
        val size = holder.children.length - (if component.parent.exists(_ eq holder) then 1 else 0)
        Runtime.move(component, holder, math.min(at, size))
    else Runtime.mount(component, holder, at)

  /** After a placement: what each block no longer shows is unmounted, replaced views too. */
  private def collect(pass: Pass): Unit =
    pass.replaced.foreach(component =>
      if component.isBound && !component.isDisposed then Runtime.unmount(component)
    )
    // What a replaced or unmounted component held is of the nodes of its block: the nodes the block
    // had and has are the ones to sweep.
    val swept = mutable.HashSet.empty[NodeId]
    pass.produced.foreach { (top, made) =>
      byTop.getOrElse(top, Set.empty).foreach { key =>
        swept += key._1
        if !pass.all.contains(key) then
          index.get(key._1).flatMap(_.find(_.ordinal == key._2)).foreach(unmount)
          if topOfKey.get(key).contains(top) then topOfKey.remove(key)
      }
      made.foreach(key => swept += key._1)
      byTop.update(top, made.toSet)
    }
    // A node that moved to another block left its key in the old one's set.
    pass.produced.foreach { (top, made) =>
      made.foreach { key =>
        topOfKey.put(key, top) match
          case Some(before) if before != top && !pass.produced.contains(before) =>
            byTop.get(before).foreach(keys => byTop.update(before, keys - key))
          case _ => ()
      }
    }
    sweep(swept.iterator)

  // -----------------------------------------------------------------------------------------
  // Pages
  // -----------------------------------------------------------------------------------------

  private def elementOf(component: AbstractComponent): Option[dom.Element] =
    if !component.isBound then None
    else
      component.hostNodeOption
        .flatMap(DomNodes.option)
        .collect { case element: dom.Element => element }

  // The page a component stands on.
  private def boxOf(component: AbstractComponent): Option[PageBox] =
    var current: Option[AbstractComponent] = Some(component)
    var found: Option[PageBox]             = None
    while found.isEmpty && current.isDefined do
      found = pageOf.get(current.get)
      current = current.get.parent
    found

  private def px(value: Double): String = s"${value}px"

  // The page box at `index`, made if missing, with the geometry of its page.
  private def pageBox(index: Int, geometry: Option[PageGeometry]): PageBox =
    while pages.length <= index do
      val element = Runtime.mount(new PageElement("div"), rootComponent, pages.length)
      element.setAttribute("class", "ember-page")
      val body = Runtime.mount(new PageElement("div"), element)
      body.setAttribute("class", "ember-page-body")
      val page = new PageBox(element, body)
      pageOf.update(element, page)
      pages += page
    val page = pages(index)
    page.element.setAttribute(PageStyle.PageAttribute, (index + 1).toString)
    geometry.filterNot(page.geometry.contains).foreach { value =>
      page.geometry = Some(value)
      page.element.setStyle("width", px(value.width))
      page.element.setStyle("height", px(value.height))
      page.element.setStyle("page", PageStyle.sheetName(value.width, value.height))
      sheet(value.width, value.height)
      // The body in the page's flow, at its place through the page's padding: an engine moves a
      // caret from line to line through the flow, and Firefox loses its way at a positioned body.
      page.element.setStyle("padding-left", px(value.start))
      page.element.setStyle("padding-top", px(value.top))
      page.body.setStyle("width", px(value.bodyWidth))
      page.body.setStyle("height", px(value.bodyHeight))
    }
    page

  // The sizes of the pages, each a printed sheet of its own (plan 5.7.7), in a style element of the
  // view's.
  private val sheetSizes = mutable.LinkedHashSet.empty[(Double, Double)]
  private var printSheet: dom.HTMLStyleElement | Null = null

  private def sheet(width: Double, height: Double): Unit =
    if sheetSizes.add((width, height)) then
      if printSheet == null then
        Option(surface.ownerDocument.asInstanceOf[dom.HTMLDocument].head).foreach { head =>
          val created =
            surface.ownerDocument.createElement("style").asInstanceOf[dom.HTMLStyleElement]
          created.setAttribute("data-ember-page-sheets", "")
          head.appendChild(created)
          printSheet = created
        }
      val known = printSheet
      if known != null then known.textContent = PageStyle.sheets(sheetSizes)

  // The columns of a page: one element per region and column, at its place, with the line in the
  // gap before it where its section wants one (left of it, from its top, and how long).
  private def columns(
      page: PageBox,
      wanted: Vector[(ColumnBox, Double, Option[(Double, Double, Double)])]
  ): Unit =
    while page.columns.length < wanted.length do
      val column = Runtime.mount(new PageElement("div"), page.body)
      column.setAttribute("class", "ember-page-column")
      page.columns += column
    wanted.zipWithIndex.foreach { case ((box, top, line), at) =>
      val column = page.columns(at)
      mark(column, PageStyle.ColumnLine, line.isDefined)
      if !ruleOf.get(column).contains(line) then
        line.foreach { (left, from, height) =>
          column.setStyle("--ember-column-line-left", px(left))
          column.setStyle("--ember-column-line-top", px(from))
          column.setStyle("--ember-column-line-height", px(height))
        }
        ruleOf.update(column, line)
      // The one column of a page that has one stands in the body's flow, as the body in the page's;
      // columns side by side or under a continuous section break are placed.
      mark(column, PageStyle.InFlow, wanted.length == 1 && box.x == 0 && top == 0)
      if !widthOf.get(column).contains(box.width) then
        column.setStyle("width", px(box.width))
        widthOf.update(column, box.width)
      if !placeOf.get(column).contains((box.x, top)) then
        column.setStyle("left", px(box.x))
        column.setStyle("top", px(top))
        placeOf.update(column, (box.x, top))
    }

  // The columns a page of the layout wants: their boxes, their tops and the line in the gap before
  // each, where the section wants lines between its columns (WL6): in the middle of the gap, as
  // long as the region.
  private def wantedColumns(
      target: Page,
      sections: Vector[Section]
  ): Vector[(ColumnBox, Double, Option[(Double, Double, Double)])] =
    target.regions.flatMap { region =>
      val lines = sections.lift(region.section).exists(_.setup.columns.separator)
      region.columns.zipWithIndex.map { (column, i) =>
        val first = column.fragments.headOption.fold(region.top)(_.top)
        val line  = Option.when(lines && i > 0) {
          val before = region.columns(i - 1).box
          val gap    = column.box.x - (before.x + before.width)
          (-gap / 2, region.top - first, region.height)
        }
        (column.box, first, line)
      }
    }

  // The sections whose lines between columns the pages show.
  private var linesFrom: Vector[Section] | Null = null

  // Whether a page or a column went since the last full sweep.
  private var boxesWent = false

  // Columns a page no longer has, once their parts have gone where the layout wants them.
  private def trim(page: PageBox, keep: Int): Unit =
    while page.columns.length > keep do
      val column = page.columns.remove(page.columns.length - 1)
      widthOf.remove(column)
      placeOf.remove(column)
      ruleOf.remove(column)
      gaps.remove(column)
      if column.isBound && !column.isDisposed then Runtime.unmount(column)
      boxesWent = true

  /** Brings the pages to a layout: the pages whose parts differ from what they show, and every page
    * of a block in `dirty`, in order. A page beyond the layout goes.
    */
  private def place(layout: PageLayout, dirty: Set[NodeId]): Unit =
    noteBlockSet = noteBlocks(document).toSet
    firstNoteBlocks =
      notesOf(document).flatMap(id => document.childrenOf(id).headOption.map(_ -> id)).toMap
    firstEndnote = session.state.fields
      .get(NoteIndex)
      .flatMap(_.endnotes.headOption)
      .flatMap(id => document.childrenOf(id).headOption)
    // The parts of the blocks asked for, found by halving the pages, not every block's (WL5.6).
    val positions =
      val input = composedInput
      if input != null && (input.order eq layout.order) then input.positions
      else layout.order.zipWithIndex.toMap
    val partsOf = mutable.HashMap.empty[NodeId, Option[Vector[(Int, Fragment)]]]
    // The parts of the footnotes, which are not in `positions`: read from every page, once, where the
    // document has notes (WL6).
    lazy val noteParts: Map[NodeId, Vector[(Int, Fragment)]] =
      if noteBlockSet.isEmpty then Map.empty
      else
        layout.pages
          .flatMap(page =>
            page.fragments.iterator
              .filter(fragment => !positions.contains(fragment.block))
              .map(page.index -> _)
          )
          .groupBy(_._2.block)
    def fragmentsOf(block: NodeId): Option[Vector[(Int, Fragment)]] =
      partsOf.getOrElseUpdate(
        block,
        Option(
          if positions.contains(block) then layout.partsOf(block, positions)
          else noteParts.getOrElse(block, Vector.empty)
        ).filter(_.nonEmpty)
      )
    val stale = mutable.SortedSet.empty[Int]
    layout.pages.indices.foreach { at =>
      if pages.lift(at).forall(page => page.shown == null || page.shown != layout.pages(at)) then
        stale += at
    }
    dirty.foreach(block => fragmentsOf(block).foreach(_.foreach(stale += _._1)))
    // A section break stands behind the block before it; one that changed makes that page stale.
    val sections             = Sections.of(document)
    val (sectionAt, leading) = breaksOf(sections)
    lazy val tops            = document.childrenOf(document.rootId)
    dirty.filterNot(layoutBlock).foreach { section =>
      val block = tops.takeWhile(_ != section).reverse.find(layoutBlock)
      block.flatMap(fragmentsOf).flatMap(_.lastOption) match
        case Some((page, _)) => stale += page
        case None            => if layout.pages.nonEmpty then stale += 0
    }
    // The pages of a block that a stale page shows a part of: its parts are realized together.
    var grown = true
    while grown do
      val before = stale.size
      stale.toVector.foreach { at =>
        layout.pages(at).fragments.foreach { fragment =>
          if !fragment.isWhole then fragmentsOf(fragment.block).foreach(_.foreach(stale += _._1))
        }
      }
      grown = stale.size != before

    // Reads first: where the lines begin that the stale pages divide.
    stale.foreach(at =>
      layout.pages(at).fragments.foreach(fragment => if !fragment.isWhole then starts(fragment))
    )

    val pass                                 = new Pass
    def specsOf(block: NodeId): Vector[Spec] =
      pass.specs.getOrElseUpdate(
        block, {
          val made =
            fragmentsOf(block).getOrElse(Vector.empty).map(_._2).map(specOf(_, pass))
          val totals                  = mutable.HashMap.empty[NodeId, Int]
          def count(spec: Spec): Unit =
            totals.update(spec.node, totals.getOrElse(spec.node, 0) + 1)
            spec match
              case Spec.Element(_, children) => children.foreach(count)
              case _                         => ()
          made.foreach(count)
          pass.totals.update(block, totals.toMap)
          made
        }
      )

    val trimmed = mutable.ArrayBuffer.empty[(PageBox, Int)]
    usedSpacers.clear()
    usedGaps.clear()
    stale.foreach { at =>
      val target = layout.pages(at)
      val page   = pageBox(at, Some(target.geometry))
      val boxes  = wantedColumns(target, sections)
      columns(page, boxes)
      val columnsOf = target.regions.flatMap(_.columns)
      if at == 0 then
        leading.zipWithIndex.foreach((section, i) =>
          realizeTop(section, Spec.Leaf(section), page.columns.head, i, pass)
        )
      // A block that stood whole on this page, that no change touched and that stands where the page
      // wants it already is left as it is: its components show it (WL5.6). A keystroke places the
      // page of its block again, not every block on it.
      val before    = page.shown
      val sameFrame =
        before != null && before.geometry == target.geometry &&
          before.regions.flatMap(_.columns).map(_.box) == columnsOf.map(_.box)
      val stoodWhole =
        if !sameFrame then Set.empty[NodeId]
        else before.fragments.iterator.filter(_.isWhole).map(_.block).toSet
      def standing(fragment: Fragment, holder: AbstractComponent, slot: Int) =
        if !fragment.isWhole || !stoodWhole(fragment.block) || dirty(fragment.block) ||
          refreshing(fragment.block)
        then None
        else
          index.get(fragment.block) match
            case Some(Vector(piece))
                if !piece.component.isDisposed && piece.component.parent.exists(_ eq holder) &&
                  holder.children.lift(slot).exists(_ eq piece.component) =>
              Some(piece.component)
            case _ => None
      columnsOf.zipWithIndex.foreach { (column, c) =>
        val holder = page.columns(c)
        var slot   = if at == 0 && c == 0 then leading.length else 0
        // The note area: a spacer with the separator above its first part (WL6).
        val firstNote = column.fragments.indexWhere(fragment => noteBlockSet(fragment.block))
        column.fragments.zipWithIndex.foreach { (fragment, i) =>
          if i == firstNote then
            val above = if i == 0 then fragment.top else column.fragments(i - 1).bottom
            spacer(holder, slot, math.max(0.0, fragment.top - above))
            usedSpacers += holder
            slot += 1
          else if i > 0 && fragment.top - column.fragments(i - 1).bottom > Px.Slack then
            // The stretch a floating picture keeps free of text between two parts (WL9).
            gap(holder, slot, fragment.top - column.fragments(i - 1).bottom)
            slot += 1
          val repeats = headerRows(fragment)
          val made    = standing(fragment, holder, slot).getOrElse(
            realizeTop(
              fragment.block,
              specsOf(fragment.block)(fragment.part),
              holder,
              slot,
              pass,
              repeats.length
            )
          )
          made match
            case element: ElementComponent =>
              mark(element, PageStyle.PageTop, fragment.part == 0 && fragment.offset > 0)
              noteLabel(element, fragment)
            case _ => ()
          copies(made, repeats)
          slot += 1
          if fragment.to.isEmpty then
            sectionAt.getOrElse(fragment.block, Vector.empty).foreach { section =>
              realizeTop(section, Spec.Leaf(section), holder, slot, pass)
              slot += 1
            }
        }
      }
      page.shown = target
      trimmed += page -> boxes.length
      page.columns.foreach(dropGaps)
      // A column that has no note area any more lets its spacer go.
      page.columns.foreach { column =>
        if !usedSpacers.contains(column) then
          spacers
            .remove(column)
            .foreach(old => if old.isBound && !old.isDisposed then Runtime.unmount(old))
      }
    }
    trimmed.foreach((page, keep) => trim(page, keep))
    // A section's lines between its columns stand on each of its pages, also on those the layout
    // left as they were (WL6).
    if !(sections eq linesFrom) then
      linesFrom = sections
      layout.pages.indices.foreach(at =>
        if !stale.contains(at) && at < pages.length then
          columns(pages(at), wantedColumns(layout.pages(at), sections))
      )
    placeStories(layout, pass)
    val floatBoxes =
      if floatAnchors.isEmpty then Vector.empty
      else Floats.boxes(layout, block => floatAnchors.getOrElse(block, Vector.empty))
    placeTextBoxes(floatBoxes, pass)
    placeLineNumbers(layout)
    collect(pass)
    // Pages the layout no longer has: their parts were taken by the pages before.
    while pages.length > math.max(1, layout.pages.length) do
      val page = pages.remove(pages.length - 1)
      pageOf.remove(page.element)
      page.columns.foreach { column =>
        widthOf.remove(column)
        placeOf.remove(column)
        ruleOf.remove(column)
      }
      if page.element.isBound && !page.element.isDisposed then Runtime.unmount(page.element)
      boxesWent = true
    placeFloats(layout, floatBoxes)
    if boxesWent then
      boxesWent = false
      sweepAll()
    // Only a block on a page placed again may have become whole: the twins of the others stay (WL5.6).
    if !keepTwins then
      val placedNow = dirty ++ stale.iterator.flatMap(at => layout.pages(at).fragments.map(_.block))
      dropTwins(block => !placedNow(block) || fragmentsOf(block).exists(_.length > 1))
    layPartTabs(pass.produced.keySet)
    watch(pass.produced.keySet ++ dirty)
    layouts.foreach { (_, listener) =>
      try listener()
      catch case _: Throwable => ()
    }

  // -----------------------------------------------------------------------------------------
  // Notes on pages (WL6)
  // -----------------------------------------------------------------------------------------

  // What the last placement knew of the notes: their blocks, the first block of each with its note,
  // the first block of the endnotes.
  private var noteBlockSet: Set[NodeId]            = Set.empty
  private var firstNoteBlocks: Map[NodeId, NodeId] = Map.empty
  private var firstEndnote: Option[NodeId]         = None
  // The notes, the live stories and the blocks a commit leaves in place, as the last one saw them.
  private var shownNotes: NoteValue | Null = null
  private var shownPlaced: Set[NodeId]     = Set.empty
  private var storiesMoved                 = false

  // The spacer of each column that has a note area: it pushes the notes to the foot of the column
  // and draws the separator.
  private val spacers     = mutable.HashMap.empty[AbstractComponent, PageElement]
  private val usedSpacers = mutable.HashSet.empty[AbstractComponent]

  private def spacer(column: AbstractComponent, at: Int, height: Double): Unit =
    val known = spacers.get(column).filterNot(_.isDisposed)
    val made  = known.getOrElse(new PageElement("div"))
    put(made, column, at)
    if known.isEmpty then
      made.setAttribute("class", "ember-note-space")
      made.setAttribute("contenteditable", "false")
      made.setAttribute("aria-hidden", "true")
      spacers.update(column, made)
    made.setStyle("height", px(height))

  // The number of a note in front of its first block's first part; the line above the endnotes.
  private def noteLabel(element: ElementComponent, fragment: Fragment): Unit =
    val label =
      if fragment.part != 0 then None
      else
        firstNoteBlocks.get(fragment.block).map(note => NoteLabels.shared.labelOf(document, note))
    label match
      case Some(value) =>
        if !element.attribute(StoryViews.NoteLabel).contains(value) then
          element.setAttribute(StoryViews.NoteLabel, value)
      case None =>
        if element.attribute(StoryViews.NoteLabel).isDefined then
          element.removeAttribute(StoryViews.NoteLabel)
    mark(element, Endnotes, fragment.part == 0 && firstEndnote.contains(fragment.block))

  private val Endnotes = "data-ember-endnotes"

  // -----------------------------------------------------------------------------------------
  // Floating pictures (WL9)
  // -----------------------------------------------------------------------------------------

  // The floating pictures of each block of the body that has some, as the last composition knew
  // them: all blocks read again for a fresh one, the touched ones for the others.
  private val floatAnchors = mutable.HashMap.empty[NodeId, Vector[FloatingObject]]
  private var floatsRead   = false

  private def anchorFloats(touched: Set[NodeId], fresh: Boolean): Unit =
    val document = this.document
    if fresh || !floatsRead then
      floatAnchors.clear()
      document.childrenOf(document.rootId).foreach(top => anchorFloat(document, top))
      floatsRead = true
    else
      // A block of a story is no block of the body: what floats in it does not float on the pages.
      touched.foreach(top =>
        if !document.contains(top) || document.parentOf(top).contains(document.rootId) then
          anchorFloat(document, top)
      )
      if floatAnchors.nonEmpty then floatAnchors.filterInPlace((top, _) => document.contains(top))

  private def anchorFloat(document: DocumentRead, top: NodeId): Unit =
    val found = if document.contains(top) then Floats.in(document, top) else Vector.empty
    if found.isEmpty then floatAnchors.remove(top): Unit
    else floatAnchors.update(top, found)

  // The gaps a column holds, in their order, and how many the column uses on its page now.
  private val gaps     = mutable.HashMap.empty[AbstractComponent, mutable.ArrayBuffer[PageElement]]
  private val usedGaps = mutable.HashMap.empty[AbstractComponent, Int]

  private def gap(column: AbstractComponent, at: Int, height: Double): Unit =
    val known = gaps.getOrElseUpdate(column, mutable.ArrayBuffer.empty)
    val index = usedGaps.getOrElse(column, 0)
    usedGaps.update(column, index + 1)
    val kept = known.lift(index).filterNot(_.isDisposed)
    val made = kept.getOrElse(new PageElement("div"))
    put(made, column, at)
    if kept.isEmpty then
      made.setAttribute("class", "ember-float-gap")
      made.setAttribute("contenteditable", "false")
      made.setAttribute("aria-hidden", "true")
      if index < known.length then known(index) = made else known += made
    made.setStyle("height", px(height))

  // The gaps of a column that its page no longer uses.
  private def dropGaps(column: AbstractComponent): Unit =
    gaps.get(column).foreach { known =>
      val keep = usedGaps.getOrElse(column, 0)
      while known.length > keep do
        val old = known.remove(known.length - 1)
        if old.isBound && !old.isDisposed then Runtime.unmount(old)
      if known.isEmpty then gaps.remove(column): Unit
    }

  // Where each floating picture stands, from the containing box of its column: the body for the one
  // column of a page in the body's flow, else the column (WL9). A text box has an area of its own.
  private def placeFloats(layout: PageLayout, boxes: Vector[Vector[FloatBox]]): Unit =
    if boxes.exists(_.nonEmpty) then
      val document = this.document
      val homeOf   = mutable.HashMap.empty[AbstractComponent, (PageBox, Int)]
      pages.foreach(page =>
        page.columns.zipWithIndex.foreach((c, i) => homeOf.update(c, (page, i)))
      )
      boxes.zipWithIndex.foreach { (onPage, at) =>
        onPage
          .filterNot(box => document.node(box.node).exists(_.isInstanceOf[TextBoxNode]))
          .foreach { box =>
            index.get(box.node).iterator.flatten.map(_.component).find(_.isBound).foreach {
              picture =>
                // The column the picture stands in, and its page.
                var holder = picture.parent
                while holder.exists(found => !homeOf.contains(found)) do
                  holder = holder.flatMap(_.parent)
                holder.flatMap(homeOf.get).foreach { (page, column) =>
                  val shown    = layout.pages.lift(pages.indexOf(page)).getOrElse(layout.pages(at))
                  val geometry = shown.geometry
                  val c        = page.columns(column)
                  val origin   =
                    if c.attribute(PageStyle.InFlow).isDefined then (0.0, 0.0)
                    else placeOf.getOrElse(c, (0.0, 0.0))
                  picture match
                    case element: ElementComponent =>
                      element.setStyle("left", px(box.x - geometry.start - origin._1))
                      element.setStyle("top", px(box.y - geometry.top - origin._2))
                    case _ => ()
                }
            }
          }
      }

  // -----------------------------------------------------------------------------------------
  // Text boxes (WL9, D-WL226)
  // -----------------------------------------------------------------------------------------

  // The area of a page that shows a floating text box's text, live: the one place it is edited.
  private final class BoxArea(val element: PageElement, val page: Int):
    var shows: Vector[EditorNode] = Vector.empty

  private val boxAreas = mutable.LinkedHashMap.empty[NodeId, BoxArea]

  /** The text boxes shown on the pages, each with the page it stands on (for the tests). */
  def textBoxPages: Vector[(NodeId, Int)] =
    boxAreas.iterator.map((id, area) => id -> area.page).toVector

  // Each floating text box of the body stands in an area of its page where the composer placed it,
  // its blocks in it as a header's are in its area: drawn again when the box's story changed.
  private def placeTextBoxes(boxes: Vector[Vector[FloatBox]], pass: Pass): Unit =
    val document = this.document
    val wanted   = mutable.LinkedHashMap.empty[NodeId, (Int, FloatBox)]
    boxes.zipWithIndex.foreach { (onPage, at) =>
      if at < pages.length then
        onPage.foreach(box =>
          if document.node(box.node).exists(_.isInstanceOf[TextBoxNode]) then
            wanted.update(box.node, (at, box))
        )
    }
    val before = boxAreas.keySet.toSet
    boxAreas.filterInPlace { (id, area) =>
      val keep = wanted.contains(id)
      if !keep && area.element.isBound && !area.element.isDisposed then
        Runtime.unmount(area.element)
      keep
    }
    wanted.foreach { case (id, (at, box)) =>
      val known = boxAreas.get(id)
      val area  = known.filter(_.page == at).getOrElse {
        val element = Runtime.mount(new PageElement("div"), pages(at).element)
        element.setAttribute("class", "ember-text-box")
        new BoxArea(element, at)
      }
      element(area, box)
      val nodes   = nodesOf(id)
      val changed =
        !known.exists(_ eq area) || area.shows.length != nodes.length ||
          area.shows.zip(nodes).exists((a, b) => !(a eq b)) ||
          nodes.exists(node => refreshing(node.id)) ||
          document
            .childrenOf(id)
            .exists(block => index.get(block).forall(_.forall(_.component.isDisposed)))
      if changed then
        // Blocks shown on another page before come over: the old area goes once it is empty.
        document.childrenOf(id).zipWithIndex.foreach { (block, i) =>
          realizeTop(block, PageSpecs.whole(document, block), area.element, i, pass)
        }
        area.shows = nodes
        known
          .filterNot(_ eq area)
          .foreach(old =>
            if old.element.isBound && !old.element.isDisposed then Runtime.unmount(old.element)
          )
      else
        document
          .childrenOf(id)
          .foreach(block =>
            byTop
              .get(block)
              .foreach(keys =>
                pass.produced.getOrElseUpdate(block, mutable.HashSet.empty) ++= keys
                pass.all ++= keys
              )
          )
      boxAreas.update(id, area)
    }
    if before != boxAreas.keySet.toSet then storiesMoved = true

  // An area's place and size on its page.
  private def element(area: BoxArea, box: FloatBox): Unit =
    val element = area.element
    element.setStyle("left", px(box.x))
    element.setStyle("top", px(box.y))
    element.setStyle("width", px(box.width))
    element.setStyle("height", px(box.height))
    mark(element, PageStyle.FloatBehind, box.behind)

  // -----------------------------------------------------------------------------------------
  // Line numbers (WL9)
  // -----------------------------------------------------------------------------------------

  // The layer of line numbers each page shows, with the labels it was made for: a page whose labels
  // are the same keeps its layer.
  private val lineLayers = mutable.HashMap.empty[PageBox, (PageElement, Vector[LineLabel])]

  /** Puts each page's line numbers into a layer of its own, left of its columns, where a section
    * numbers its lines: never edited, never read by the input, in the font of the document's
    * defaults, each number in the middle of its line's box.
    */
  private def placeLineNumbers(layout: PageLayout): Unit =
    val document = this.document
    val input    = composedInput
    val labels   =
      if input == null || !LineNumbering.any(document) then Vector.empty
      else LineNumbers.of(layout, input, measurer, document, formats)
    lazy val font =
      val defaults = ResolvedRunFormat(formats.sheet.defaults.marks, Vector.empty)
      defaults.font.map(FormatCss.fontFamily).toVector ++
        defaults.size.map(ember.editor.html.Css.fontSize)
    pages.zipWithIndex.foreach { (page, at) =>
      val wanted = labels.lift(at).getOrElse(Vector.empty)
      val known  = lineLayers.get(page)
      if !known.exists(_._2 == wanted) then
        known.foreach((layer, _) =>
          if layer.isBound && !layer.isDisposed then Runtime.unmount(layer)
        )
        lineLayers.remove(page)
        layout.pages.lift(at).filter(_ => wanted.nonEmpty).foreach { shown =>
          val geometry = shown.geometry
          val layer    = Runtime.mount(new PageElement("div"), page.element)
          layer.setAttribute("class", "ember-page-line-numbers")
          layer.setAttribute("contenteditable", "false")
          layer.setAttribute("aria-hidden", "true")
          layer.setStyle("left", px(geometry.start))
          layer.setStyle("top", px(geometry.top))
          font.foreach(declaration => layer.setStyle(declaration.property.name, declaration.value))
          wanted.foreach { label =>
            val number = Runtime.mount(new PageElement("span"), layer)
            val height = label.bottom - label.top
            number.setStyle("right", px(-label.end))
            number.setStyle("top", px(label.top))
            number.setStyle("height", px(height))
            number.setStyle("line-height", px(height))
            val text = new TextComponent()
            Runtime.mount(text, number): Unit
            text.setText(label.number.toString)
          }
          lineLayers.update(page, (layer, wanted))
        }
    }
    lineLayers.filterInPlace((page, _) => pages.contains(page))

  // -----------------------------------------------------------------------------------------
  // Headers and footers (WL6)
  // -----------------------------------------------------------------------------------------

  // An area of a page that shows a header or a footer: live, or a copy.
  private final class StoryArea(val element: PageElement, val header: Boolean):
    var story: NodeId | Null                   = null
    var live                                   = false
    var shows: Vector[EditorNode]              = Vector.empty
    var copies: Map[NodeId, AbstractComponent] = Map.empty
    var top                                    = Option.empty[AbstractComponent]

  private val areas = mutable.HashMap.empty[(Int, Boolean), StoryArea]
  // The page each header or footer is live on, and its area there.
  private val livePage  = mutable.HashMap.empty[NodeId, Int]
  private val liveAreas = mutable.LinkedHashMap.empty[NodeId, StoryArea]
  // Where the selection was when the areas were last marked.
  private var markedActive = Option.empty[NodeId]

  // The headers and footers of a page: the stories the input names for it.
  private def storiesOn(page: Page): (Option[NodeId], Option[NodeId]) =
    val input = composedInput
    if input == null then (None, None)
    else
      input.sections
        .lift(page.section)
        .fold((None, None))(section =>
          input.stories
            .storiesOf(page.section, section.titlePage, page.number, page.first, page.blank)
        )

  /** The story the selection is in, when it is a header or a footer. */
  private def activeStory: Option[NodeId] =
    val document = this.document
    session.selection
      .collect { case range: RangeSelection => range }
      .map(range => Flow.storyOfPoint(document, range.focus))
      .filter(id => document.node(id).exists(_.isInstanceOf[HeaderFooterNode]))

  // The nodes of a story, to tell whether it changed since an area showed it.
  private def nodesOf(story: NodeId): Vector[EditorNode] =
    document.subtreeOf(story).flatMap(document.node).toVector

  /** Brings the areas of the headers and footers to a layout: each story live where it was, if that
    * page still shows it, else on the first page that does; copies on the others.
    */
  private def placeStories(layout: PageLayout, pass: Pass): Unit =
    val document = this.document
    val wanted   = layout.pages.map(storiesOn)
    val shownBy  = mutable.LinkedHashMap.empty[NodeId, Vector[Int]]
    wanted.zipWithIndex.foreach { case ((header, footer), at) =>
      (header.toSeq ++ footer.toSeq).foreach(id =>
        shownBy.update(id, shownBy.getOrElse(id, Vector.empty) :+ at)
      )
    }
    livePage.filterInPlace((story, _) => shownBy.contains(story))
    shownBy.foreach((story, on) =>
      if !livePage.get(story).exists(on.contains) then livePage.update(story, on.head)
    )
    val before = liveAreas.keySet.toSet
    liveAreas.clear()
    layout.pages.zipWithIndex.foreach { (page, at) =>
      val (header, footer) = wanted(at)
      Vector(true -> header, false -> footer).foreach { (top, story) =>
        story match
          case None =>
            areas.remove((at, top)).foreach(area => dropArea(area))
          case Some(id) =>
            val area = areas.getOrElseUpdate((at, top), newArea(at, top))
            placeArea(area, page.geometry, top)
            val live = livePage.get(id).contains(at)
            showStory(area, id, live, at, pass)
            if live then liveAreas.update(id, area)
      }
    }
    areas.filterInPlace { case ((at, _), area) =>
      val keep = at < layout.pages.length
      if !keep then dropArea(area)
      keep
    }
    // Each story's node is shown by its live area: the input finds its blocks from there.
    (before -- liveAreas.keySet).foreach(index.remove)
    liveAreas.foreach((story, area) =>
      index.update(story, Vector(new Piece(story, 0, area.element)))
    )
    if before != liveAreas.keySet.toSet then storiesMoved = true
    markActive()

  private def newArea(page: Int, header: Boolean): StoryArea =
    val element = Runtime.mount(new PageElement("div"), pages(page).element)
    element.setAttribute("class", "ember-page-story")
    element.setAttribute("data-ember-story", if header then "header" else "footer")
    new StoryArea(element, header)

  private def placeArea(area: StoryArea, geometry: PageGeometry, header: Boolean): Unit =
    area.element.setStyle("left", px(geometry.start))
    area.element.setStyle("width", px(geometry.bodyWidth))
    if header then area.element.setStyle("top", px(geometry.header))
    else area.element.setStyle("bottom", px(geometry.footer))

  private def dropArea(area: StoryArea): Unit =
    clearArea(area)
    if area.element.isBound && !area.element.isDisposed then Runtime.unmount(area.element)

  // Takes what an area shows down: a copy's components; a live area's blocks go to their next place
  // or are collected.
  private def clearArea(area: StoryArea): Unit =
    if !area.live then
      area.copies.values.foreach(component =>
        if component.isBound && !component.isDisposed && component.parent.exists(_ eq area.element)
        then Runtime.unmount(component)
      )
    area.copies = Map.empty
    area.shows = Vector.empty

  private def showStory(
      area: StoryArea,
      story: NodeId,
      live: Boolean,
      page: Int,
      pass: Pass
  ): Unit =
    val document = this.document
    val nodes    = nodesOf(story)
    val changed  =
      area.story != story || area.live != live || area.shows.length != nodes.length ||
        area.shows.zip(nodes).exists((a, b) => !(a eq b)) ||
        nodes.exists(node => refreshing(node.id)) ||
        live && document
          .childrenOf(story)
          .exists(block => index.get(block).forall(_.forall(_.component.isDisposed)))
    if live then
      if changed || area.element.children.isEmpty || !area.live then
        val moved = !area.live
        if moved then clearArea(area)
        area.story = story
        area.live = true
        area.element.removeAttribute(PageStyle.HeaderCopy)
        area.element.removeAttribute("contenteditable")
        area.element.removeAttribute("aria-hidden")
        // On another page, its page fields show that page's values: they are drawn again.
        val before = refreshing
        if moved then
          refreshing = refreshing ++ nodes.collect {
            case field: FieldNode if field.field.onPages => field.id
          }
        try
          document.childrenOf(story).zipWithIndex.foreach { (block, at) =>
            realizeTop(block, PageSpecs.whole(document, block), area.element, at, pass)
          }
        finally refreshing = before
        area.shows = nodes
      else
        // Unchanged: its blocks stay as they are, kept from being collected.
        document
          .childrenOf(story)
          .foreach(block =>
            byTop
              .get(block)
              .foreach(keys =>
                pass.produced.getOrElseUpdate(block, mutable.HashSet.empty) ++= keys
                pass.all ++= keys
              )
          )
    else
      if changed then
        clearArea(area)
        area.story = story
        area.live = false
        area.element.setAttribute(PageStyle.HeaderCopy, "")
        area.element.setAttribute("contenteditable", "false")
        // A copy is read once, where the story is live (5.12).
        area.element.setAttribute("aria-hidden", "true")
        val made = mutable.HashMap.empty[NodeId, AbstractComponent]
        document.childrenOf(story).zipWithIndex.foreach { (block, at) =>
          val (built, found) = scratch(PageSpecs.whole(document, block), area.element, at)
          elementOf(built).foreach { element =>
            element.removeAttribute("data-ember-node")
            val named = element.querySelectorAll("[data-ember-node]")
            (0 until named.length)
              .foreach(i => named(i).asInstanceOf[dom.Element].removeAttribute("data-ember-node"))
          }
          made ++= found
          made.update(block, built)
        }
        area.copies = made.toMap
        area.shows = nodes
      pageNumbers(area, page)

  // A copy's page fields show its own page's values.
  private def pageNumbers(area: StoryArea, page: Int): Unit =
    val pages = pageFields
    if pages != null then
      val document = this.document
      val context  = pages.contextOn(Some(page), language, Some(PageView.now()))
      area.copies.foreach { (id, component) =>
        document
          .node(id)
          .collect { case field: FieldNode if field.field.onPages => field }
          .foreach { field =>
            component match
              case element: OpaqueElement =>
                element.setText(FieldValues.valueOf(document, field, context))
              case _ => ()
          }
      }

  // Marks the areas of the story the selection is in: they are drawn in full.
  private def markActive(): Unit =
    val active = activeStory
    areas.valuesIterator.foreach { area =>
      mark(area.element, "data-ember-story-active", active.contains(area.story))
    }
    markedActive = active

  // The area an element of a page is in, with its page.
  private def areaOf(element: dom.Element): Option[(StoryArea, Int)] =
    areas.collectFirst {
      case ((page, _), area) if elementOf(area.element).exists(_ eq element) => (area, page)
    }

  /** A press on a header or footer. A double click, or a press on a page's copy of the story the
    * selection is in, makes that page's the live one and puts the caret at the point. Returns
    * whether the view took the press. A press in the live story the selection is in is the
    * engine's; a single press elsewhere on a story goes to the body.
    */
  private def pressedOnStory(area: StoryArea, mouse: dom.MouseEvent): Boolean =
    val active = activeStory.contains(area.story)
    // A second press soon after the first at its place: Firefox counts no double click after a
    // first press whose default the view prevented.
    val now    = dom.window.performance.now()
    val double = mouse.detail >= 2 || lastPress.exists { (before, at, x, y) =>
      (before eq area) && now - at < 500 && math.abs(x - mouse.clientX) < 5 &&
      math.abs(y - mouse.clientY) < 5
    }
    lastPress = if double then None else Some((area, now, mouse.clientX, mouse.clientY))
    if area.live && active then false
    else if !active && !double then false
    else
      val page = areas.collectFirst { case ((at, _), found) if found eq area => at }
      page.foreach { at =>
        if !livePage.get(area.story.nn).contains(at) then
          livePage.update(area.story.nn, at)
          ownWrite {
            val pass = new Pass
            placeStories(current, pass)
            collect(pass)
            fieldPasses()
          }
      }
      liveAreas.get(area.story.nn).flatMap(found => elementOf(found.element)).foreach { element =>
        caretIn(element, mouse.clientX, mouse.clientY).foreach { (node, offset) =>
          surface.asInstanceOf[js.Dynamic].focus(js.Dynamic.literal(preventScroll = true))
          dom.window.getSelection().collapse(node, offset)
        }
      }
      true

  // The last press on a header or footer: its area, when, where.
  private var lastPress = Option.empty[(StoryArea, Double, Double, Double)]

  // The engine's place for a point in an element, else the nearest end of its text.
  private def caretIn(element: dom.Element, x: Double, y: Double): Option[(dom.Node, Int)] =
    val owner                          = surface.ownerDocument.asInstanceOf[js.Dynamic]
    val found: Option[(dom.Node, Int)] =
      if !js.isUndefined(owner.caretPositionFromPoint) then
        Option(owner.caretPositionFromPoint(x, y))
          .filterNot(js.isUndefined)
          .map(p => (p.offsetNode.asInstanceOf[dom.Node], p.offset.asInstanceOf[Int]))
      else if !js.isUndefined(owner.caretRangeFromPoint) then
        Option(owner.caretRangeFromPoint(x, y))
          .filterNot(js.isUndefined)
          .map(r => (r.startContainer.asInstanceOf[dom.Node], r.startOffset.asInstanceOf[Int]))
      else None
    found
      .filter((node, _) => node.isInstanceOf[dom.Text] && element.contains(node))
      .orElse {
        val texts = textNodes(element).filter(_.data.nonEmpty)
        texts.headOption.map(_ -> 0).orElse(Some(element -> 0))
      }

  // -----------------------------------------------------------------------------------------
  // Fields (WL6)
  // -----------------------------------------------------------------------------------------

  // Where the fields of the last layout find their pages.
  private var pageFields: PageFields | Null = null

  /** Gives the fields their pages from the layout, and draws again the blocks whose page fields or
    * tables of contents now show something else; a value that keeps changing stops after a few
    * passes.
    */
  private def fieldPasses(): Unit =
    var passes = 0
    var stale  = followFields()
    while stale.nonEmpty && passes < 3 do
      passes += 1
      val document = this.document
      val tops     = stale.flatMap(topOf)
      refreshing = stale
      try
        tops.foreach(measures.remove)
        compose(layoutInput(tops), tops, fresh = false)
        place(current, tops)
      finally refreshing = Set.empty
      stale = followFields()

  // The fields and tables of contents that the layout's pages would draw otherwise.
  private def followFields(): Set[NodeId] =
    val document = this.document
    val pages    = new PageFields(current, document)
    pageFields = pages
    val now = Some(PageView.now())
    stories.fields.follow { (id, read) =>
      if pages.inHeaderOrFooter(id) then
        pages.contextOn(livePage.get(Flow.storyOf(read, id)), language, now)
      else pages.contextOf(id, language, now)
    }
    areas.foreach { case ((page, _), area) => if !area.live then pageNumbers(area, page) }
    stories.staleFields(document) ++
      TocEntries.tocsOf(document).filter(id => stories.tocChanged(id, document))

  // -----------------------------------------------------------------------------------------
  // Story heights (WL6)
  // -----------------------------------------------------------------------------------------

  // A header's or footer's blocks whole in the measuring box, kept while the story is there.
  private val storyTwins = mutable.HashMap.empty[NodeId, Twin]

  private def storyHeightOf(story: NodeId, width: Double): Double =
    val document = this.document
    if !document.contains(story) then 0.0
    else
      val twin = storyTwins.getOrElseUpdate(
        story, {
          val column = Runtime.mount(new PageElement("div"), measureBody)
          column.setAttribute("class", "ember-page-column")
          new Twin(column)
        }
      )
      if twin.width != width then
        twin.column.setStyle("width", px(width))
        twin.width = width
      twin.used.clear()
      document.childrenOf(story).zipWithIndex.foreach { (block, at) =>
        build(PageSpecs.whole(document, block), twin.column, at, twin)
      }
      twin.components.filterInPlace { (id, made) =>
        val keep = twin.used.contains(id)
        if !keep && made._1.isBound && !made._1.isDisposed then Runtime.unmount(made._1)
        keep
      }
      storyTwins.filterInPlace { (id, kept) =>
        val stays = document.contains(id)
        if !stays && kept.column.isBound && !kept.column.isDisposed then
          Runtime.unmount(kept.column)
        stays
      }
      elementOf(twin.column).fold(0.0)(_.getBoundingClientRect().height / zoomFactor)

  // Where the section breaks stand: behind the block before each, or before every block. Read from
  // the sections, not from every block, and again only for other sections (WL5.6).
  private var breaksRead: (Vector[Section], Map[NodeId, Vector[NodeId]], Vector[NodeId]) | Null =
    null

  private def breaksOf(sections: Vector[Section]): (Map[NodeId, Vector[NodeId]], Vector[NodeId]) =
    val known = breaksRead
    if known != null && (known._1 eq sections) then (known._2, known._3)
    else
      val sectionAt = mutable.HashMap.empty[NodeId, Vector[NodeId]]
      var behind    = Option.empty[NodeId]
      var leading   = Vector.empty[NodeId]
      sections.foreach { section =>
        if section.index > 0 then
          section.node.foreach { marker =>
            behind match
              case Some(block) =>
                sectionAt.update(block, sectionAt.getOrElse(block, Vector.empty) :+ marker)
              case None => leading :+= marker
          }
        section.blocks.lastOption.foreach(block => behind = Some(block))
      }
      val read = sectionAt.toMap
      breaksRead = (sections, read, leading)
      (read, leading)

  // The spec of one part of a block.
  private def specOf(fragment: Fragment, pass: Pass): Spec =
    val block = fragment.block
    if fragment.isWhole then PageSpecs.whole(document, block)
    else if PageSpecs.isTextBlock(document, block) then
      val lines = lineStarts(block, block)
      val total = PageSpecs.textLength(document, block)
      val from  = lines.lift(fragment.from).getOrElse(total)
      val to    = fragment.to.fold(total)(line => lines.lift(line).getOrElse(total))
      val spec  = PageSpecs.range(document, block, from, to, fragment.to.isEmpty)
      // A part that ends inside a word, where its line was hyphenated, shows the hyphen the whole
      // block showed there: the text of a part ends at the edge, where no engine draws one.
      if to > from && to < total && splitsWord(block, to) then
        PageSpecs.lastRun(spec).foreach(pass.hyphens += _)
      spec
    else
      val marks  = measures.get(block).flatMap(m => Option(m.marks)).getOrElse(Vector.empty)
      val until  = fragment.to.getOrElse(marks.length)
      val shown  = marks.slice(fragment.from, until).flatten
      val byLeaf = shown
        .groupBy(_._1)
        .view
        .mapValues(lines => (lines.map(_._2).min, lines.map(_._2).max))
        .toMap
      val counts   = marks.flatten.groupBy(_._1).view.mapValues(_.length).toMap
      val included = byLeaf.map { case (leaf, (first, last)) =>
        val count = counts.getOrElse(leaf, 1)
        if first == 0 && last == count - 1 then leaf -> None
        else
          val lines = lineStarts(block, leaf)
          val total = PageSpecs.textLength(document, leaf)
          val from  = lines.lift(first).getOrElse(total)
          val to    = lines.lift(last + 1).getOrElse(total)
          leaf -> Some((from, to, last == count - 1))
      }
      PageSpecs.container(document, block, included).getOrElse(Spec.Element(block, Vector.empty))

  /** The leading header rows of a table that a later part repeats (D-WL90). */
  private def headerRows(fragment: Fragment): Vector[EditorNode] =
    if fragment.part == 0 || fragment.header <= 0 then Vector.empty
    else
      document.node(fragment.block) match
        case Some(table: ElementNode) if table.isInstanceOf[StructuralElementNode] =>
          table.children.flatMap(document.node).takeWhile(repeats)
        case _ => Vector.empty

  private def repeats(node: EditorNode): Boolean = node match
    case row: FormattedNode => row.format.get(RepeatHeaderRow).exists(_.on)
    case _                  => false

  /** Copies of a table's header rows at the top of a later part: built like the rows, without node
    * identity, and not editable.
    */
  private def copies(shell: AbstractComponent, rows: Vector[EditorNode]): Unit =
    val known = headers.get(shell)
    if !known.exists(_._1 == rows) then
      known.foreach(
        _._2.foreach(copy => if copy.isBound && !copy.isDisposed then Runtime.unmount(copy))
      )
      headers.remove(shell)
      shell match
        case container: ContainerElement if rows.nonEmpty =>
          val made = rows.zipWithIndex.map { (row, at) =>
            val built = scratch(PageSpecs.whole(document, row.id), container.holder, at)._1
            elementOf(built).foreach { element =>
              element.setAttribute("contenteditable", "false")
              element.setAttribute(PageStyle.HeaderCopy, "")
              element.setAttribute("aria-hidden", "true")
              element.removeAttribute("data-ember-node")
              val named = element.querySelectorAll("[data-ember-node]")
              (0 until named.length).foreach(i =>
                named(i).asInstanceOf[dom.Element].removeAttribute("data-ember-node")
              )
            }
            built
          }
          headers.update(shell, (rows, made))
        case _ => ()
    headers.filterInPlace((component, _) => !component.isDisposed)

  /** Builds a spec as components nobody finds: a copy to measure or to repeat. Returns the top
    * component and every node's component.
    */
  private def scratch(
      spec: Spec,
      holder: AbstractComponent,
      at: Int
  ): (AbstractComponent, Map[NodeId, AbstractComponent]) =
    val found = mutable.HashMap.empty[NodeId, AbstractComponent]
    def build(spec: Spec, holder: AbstractComponent, at: Int): AbstractComponent =
      val node = document.node(spec.node).get
      val made = support.create(node, document, profile)
      made match
        case container: ContainerElement => container.holdChildren()
        case _                           => ()
      Runtime.mount(made, holder, at)
      found.update(spec.node, made)
      spec match
        case Spec.Run(_, from, to) =>
          made match
            case run: TextRunElement => run.showRange(from, to)
            case _                   => ()
        case Spec.Element(_, children) =>
          made match
            case container: ContainerElement =>
              children.zipWithIndex.foreach((child, j) => build(child, container.holder, j))
              if container.editingTextBlock then
                container.showCaretPlaceholder(PageSpecs.needsLine(document, spec))
            case _ => ()
        case Spec.Leaf(_) => ()
      made
    val top = build(spec, holder, at)
    (top, found.toMap)

  // -----------------------------------------------------------------------------------------
  // Measuring (5.7.3)
  // -----------------------------------------------------------------------------------------

  private def compose(input: LayoutInput, touched: Set[NodeId], fresh: Boolean): Unit =
    anchorFloats(touched, fresh)
    lastMeasured = 0
    lastBoxMeasured = 0
    val composition =
      if fresh then PageComposer.start(input, measurer)
      else
        PageComposer.start(input, measurer, Some(current), touched.filter(input.positions.contains))
    composition.advance(Int.MaxValue): Unit
    current = composition.layout
    composedInput = input
    compositions += 1

  private val measurer: BlockMeasurer = new BlockMeasurer with StoryMeasurer with FloatMeasurer:
    def extent(block: NodeId, width: Double): BlockExtent = measure(block, width).extent

    def floatBands(block: NodeId, geometry: PageGeometry): Vector[FloatBand] =
      floatAnchors.get(block).fold(Vector.empty)(Floats.bands(_, geometry))

    def storyHeight(story: NodeId, width: Double): Double = storyHeightOf(story, width)

    def noteLine(block: NodeId, note: NodeId, width: Double): Option[Int] =
      breakPoints(block, width): Unit
      measures.get(block).flatMap(_.notes.get(note))

    def breakPoints(block: NodeId, width: Double): IndexedSeq[BreakPoint] =
      val known = measure(block, width)
      if known.points == null then
        inPlace(block, width) match
          case Some(find) => read(block, find, known, withStarts = false)
          case None       => box(block, width)(read(block, _, known, withStarts = true))
      known.points.nn

  private def measure(block: NodeId, width: Double): Measure =
    measures.get(block).filter(_.width == width).getOrElse {
      lastMeasured += 1
      val made = inPlace(block, width) match
        case Some(find) =>
          layTabs(block, find)
          new Measure(width, extentOf(block, find), inPlace = true)
        case None =>
          box(block, width) { find =>
            val value = new Measure(width, extentOf(block, find), inPlace = false)
            read(block, find, value, withStarts = true)
            value
          }
      measures.update(block, made)
      made
    }

  /** The components of a block where it stands, if it can be measured there: whole, on a page the
    * engine renders, in a column of the width asked for.
    */
  private def inPlace(block: NodeId, width: Double): Option[NodeId => Option[AbstractComponent]] =
    index
      .get(block)
      .filter(_.length == 1)
      .map(_.head.component)
      .filter(_.isBound)
      .filter { component =>
        whole(block) && component.parent.exists(column => widthOf.get(column).contains(width)) &&
        boxOf(component).exists(readable)
      }
      .map(_ => (id: NodeId) => componentFor(id))

  // Whether the engine renders a page now: rectangles read in a skipped page are not to be relied on.
  // Asked of the body: the page is the element with `content-visibility: auto`, which is never
  // skipped itself; what it skips is its content.
  private def readable(page: PageBox): Boolean =
    elementOf(page.body).exists { element =>
      val probe = element.asInstanceOf[js.Dynamic]
      js.typeOf(probe.checkVisibility) == "function" &&
      probe.checkVisibility(js.Dynamic.literal(contentVisibilityAuto = true)).asInstanceOf[Boolean]
    }

  /** Brings a block's twin in the measuring box to the document at a width, and reads it there.
    *
    * The twin is the block whole, in a column of its own, built by the same views as its parts and
    * brought up to date the same way: a component whose node did not change is kept as it is. It
    * stays while the block stands in more than one part, so that the next edit of a divided block
    * changes one element of the twin and the engine lays out what that changed, not the block
    * again; [[place]] takes the twins of blocks that stand whole again down.
    */
  private def box[A](block: NodeId, width: Double)(
      read: (NodeId => Option[AbstractComponent]) => A
  ): A =
    lastBoxMeasured += 1
    val twin = twins.getOrElseUpdate(
      block, {
        val column = Runtime.mount(new PageElement("div"), measureBody)
        column.setAttribute("class", "ember-page-column")
        new Twin(column)
      }
    )
    if twin.width != width then
      twin.column.setStyle("width", px(width))
      twin.width = width
    val spec = if layoutBlock(block) then PageSpecs.whole(document, block) else Spec.Leaf(block)
    twin.used.clear()
    val existed = twin.components.nonEmpty
    twin.changed = false
    build(spec, twin.column, 0, twin)
    twin.components.filterInPlace { (id, made) =>
      val keep = twin.used.contains(id)
      if !keep && made._1.isBound && !made._1.isDisposed then Runtime.unmount(made._1)
      keep
    }
    // Firefox keeps a line's old break when text is added at the end of a run that another run
    // follows: a letter typed before the edge of a word stays on the line above, where a fresh
    // layout puts it on the next line with the rest of its word (F-WL5P-8). A twin that changed is
    // laid out from nothing before it is read: its column leaves the layout and comes back.
    if existed && twin.changed then
      twin.column.setStyle("display", "none")
      elementOf(twin.column).foreach(_.asInstanceOf[dom.html.Element].offsetHeight)
      twin.column.removeStyle("display")
    layTabs(block, id => twin.components.get(id).map(_._1))
    read(id => twin.components.get(id).map(_._1))

  // One node of a twin, and what it holds.
  private def build(spec: Spec, holder: AbstractComponent, at: Int, twin: Twin): AbstractComponent =
    val id    = spec.node
    val node  = document.node(id).get
    val known = twin.components.get(id).filterNot(_._1.isDisposed)
    val kept  = known.filter((component, shows) =>
      ((shows eq node) && !refreshing(id)) || support.update(component, node, document, profile)
    )
    if !known.exists((_, shows) => (shows eq node) && !refreshing(id)) then twin.changed = true
    val component = kept.map(_._1).getOrElse {
      known.foreach((old, _) => if old.isBound then Runtime.unmount(old))
      val made = support.create(node, document, profile)
      made match
        case container: ContainerElement => container.holdChildren()
        case _                           => ()
      made
    }
    twin.components.update(id, (component, node))
    twin.used += id
    put(component, holder, at)
    label(component, id)
    spec match
      case Spec.Element(_, children) =>
        component match
          case container: ContainerElement =>
            children.zipWithIndex.foreach((child, j) => build(child, container.holder, j, twin))
            if container.editingTextBlock then
              container.showCaretPlaceholder(PageSpecs.needsLine(document, spec))
          case _ => ()
      case _ => ()
    component

  // Takes the twins down that no divided block needs.
  private def dropTwins(keep: NodeId => Boolean): Unit =
    twins.filterInPlace { (block, twin) =>
      val stays = keep(block)
      if !stays && twin.column.isBound && !twin.column.isDisposed then Runtime.unmount(twin.column)
      stays
    }

  private def extentOf(block: NodeId, find: NodeId => Option[AbstractComponent]): BlockExtent =
    find(block).flatMap(elementOf) match
      case Some(element) =>
        val style  = dom.window.getComputedStyle(element)
        val before = number(style.marginTop)
        val after  = number(style.marginBottom)
        BlockExtent(
          before + element.getBoundingClientRect().height / zoomFactor + after,
          before,
          after
        )
      case None => BlockExtent(0)

  private def number(value: String): Double =
    val parsed = value.stripSuffix("px").toDoubleOption
    parsed.getOrElse(0.0)

  /** Reads a block's break points, and where the lines begin of the text blocks in it. */
  private def read(
      block: NodeId,
      find: NodeId => Option[AbstractComponent],
      into: Measure,
      withStarts: Boolean
  ): Unit =
    find(block).flatMap(elementOf) match
      case None =>
        into.points = IndexedSeq(BreakPoint(0, into.extent.height))
        into.marks = Vector(Vector(block -> 0))
      case Some(element) =>
        // Rectangles are in the viewport's pixels, at the zoom; the points in CSS pixels.
        val scale  = zoomFactor
        val origin = element.getBoundingClientRect().top - into.extent.spaceBefore * scale
        val points = mutable.ArrayBuffer.empty[BreakPoint]
        val marks  = mutable.ArrayBuffer.empty[Vector[(NodeId, Int)]]
        def whole(id: NodeId, header: Boolean = false): Unit =
          find(id).flatMap(elementOf).foreach { found =>
            val rect = found.getBoundingClientRect()
            points += BreakPoint(
              (rect.top - origin) / scale,
              (rect.bottom - origin) / scale,
              header = header
            )
            marks += Vector(id -> 0)
          }
        def text(id: NodeId): Unit =
          find(id).flatMap(elementOf) match
            case Some(found) =>
              val boxes  = lineBoxes(id, found, find)
              val starts =
                if withStarts || hasForced(id) then Some(startsOf(id, find, boxes)) else None
              starts.foreach(into.starts.update(id, _))
              val forced = starts.fold(Map.empty[Int, ForcedBreak])(forcedLines(id, _))
              val first  = points.length
              notesIn(id, found, boxes, find).foreach((note, line) =>
                into.notes.update(note, first + line)
              )
              boxes.zipWithIndex.foreach { case ((top, bottom), line) =>
                points += BreakPoint(
                  (top - origin) / scale,
                  (bottom - origin) / scale,
                  forced.get(line)
                )
                marks += Vector(id -> line)
              }
            case None => ()
        def rows(table: ElementNode, repeat: Boolean): Unit =
          var leading = repeat
          table.children.foreach { row =>
            leading = leading && document.node(row).exists(repeats)
            document.node(row) match
              // A row that breaks across pages gives the lines of its cells as bands (WL9).
              case Some(cells: ElementNode) if !leading && RowBands.splits(cells) =>
                band(row, cells)
              case _ => whole(row, leading)
          }
        // The lines of a row's cells, read as any lines are, then put together in bands; the notes
        // that stand on them, on their bands.
        def band(row: NodeId, cells: ElementNode): Unit =
          val before = points.length
          cells.children.foreach(walk)
          val lines = points.slice(before, points.length).toVector
          val held  = marks.slice(before, marks.length).toVector
          points.dropRightInPlace(lines.length)
          marks.dropRightInPlace(held.length)
          if lines.isEmpty then whole(row)
          else
            val edges = find(row).flatMap(elementOf).map(_.getBoundingClientRect())
            val bands = RowBands.of(
              lines.indices.map(at => lines(at) -> at),
              edges.fold(Double.PositiveInfinity)(rect => (rect.top - origin) / scale),
              edges.fold(Double.NegativeInfinity)(rect => (rect.bottom - origin) / scale)
            )
            val bandOf = bands.zipWithIndex.flatMap((entry, at) => entry._2.map(_ -> at)).toMap
            into.notes.mapValuesInPlace((_, at) =>
              if at >= before then before + bandOf.getOrElse(at - before, 0) else at
            )
            bands.foreach { (point, members) =>
              points += point
              marks += members.flatMap(held(_))
            }
        def walk(id: NodeId): Unit =
          if PageSpecs.isTextBlock(document, id) then text(id)
          else
            document.node(id) match
              case Some(table: StructuralElementNode) => rows(table, repeat = false)
              case Some(element: ElementNode) if element.children.nonEmpty =>
                element.children.foreach(walk)
              case _ => whole(id)
        if PageSpecs.isTextBlock(document, block) then text(block)
        else
          document.node(block) match
            case Some(table: StructuralElementNode) => rows(table, repeat = true)
            case Some(element: ElementNode) if element.children.nonEmpty =>
              element.children.foreach(walk)
            case _ => ()
        if points.isEmpty then
          points += BreakPoint(into.extent.spaceBefore, into.extent.height - into.extent.spaceAfter)
          marks += Vector(block -> 0)
        into.points = points.toIndexedSeq
        into.marks = marks.toVector

  // The line each note reference of a text block stands on: the box its middle falls in.
  private def notesIn(
      block: NodeId,
      element: dom.Element,
      boxes: Vector[(Double, Double)],
      find: NodeId => Option[AbstractComponent]
  ): Vector[(NodeId, Int)] =
    if noteBlockSet.isEmpty && notesOf(document).isEmpty then Vector.empty
    else
      PageSpecs.leaves(document, block).collect { case (note: NoteNode, _) => note.id }.flatMap {
        note =>
          find(note).flatMap(elementOf).filter(element.contains).map { found =>
            val rect   = found.getBoundingClientRect()
            val middle = (rect.top + rect.bottom) / 2
            val line   = boxes.indexWhere((top, bottom) => middle >= top && middle <= bottom) match
              case -1 => math.max(0, boxes.lastIndexWhere(_._1 <= middle))
              case at => at
            note -> line
          }
      }

  private def hasForced(block: NodeId): Boolean =
    PageSpecs.leaves(document, block).exists {
      case (BreakNode(_, BreakKind.Page | BreakKind.Column, _), _) => true
      case _                                                       => false
    }

  // The lines a page or column break ends: the line its place is on.
  private def forcedLines(block: NodeId, starts: Vector[Int]): Map[Int, ForcedBreak] =
    PageSpecs
      .leaves(document, block)
      .collect {
        case (BreakNode(_, BreakKind.Page, _), at)   => lineAt(starts, at) -> ForcedBreak.Page
        case (BreakNode(_, BreakKind.Column, _), at) => lineAt(starts, at) -> ForcedBreak.Column
      }
      .toMap

  private def lineAt(starts: Vector[Int], offset: Int): Int =
    math.max(0, starts.lastIndexWhere(_ <= offset))

  /** The text nodes of a text block's runs and the elements of its other leaves, each with where it
    * begins in the block's text.
    */
  private def pieces(
      block: NodeId,
      find: NodeId => Option[AbstractComponent]
  ): Vector[(Either[dom.Text, dom.Element], Int)] =
    PageSpecs.leaves(document, block).flatMap { (node, at) =>
      node match
        case _: TextNode =>
          find(node.id).toVector.flatMap {
            case run: TextRunElement =>
              val start = run.shownRange.fold(0)(_._1)
              run.textHosts.flatMap((host, offset) =>
                DomNodes.option(host).collect { case text: dom.Text =>
                  (Left(text), at + start + offset)
                }
              )
            case _ => Vector.empty
          }
        case _ => find(node.id).flatMap(elementOf).map(element => (Right(element), at)).toVector
    }

  /** The line boxes of a text block, top to bottom, in the viewport's coordinates: the bands its
    * text covers, divided halfway between two bands, from the top of its content to its bottom.
    */
  private def lineBoxes(
      block: NodeId,
      element: dom.Element,
      find: NodeId => Option[AbstractComponent]
  ): Vector[(Double, Double)] =
    val bands                                  = mutable.ArrayBuffer.empty[(Double, Double)]
    def add(top: Double, bottom: Double): Unit =
      if bottom > top then
        val middle = (top + bottom) / 2
        bands.indexWhere((from, to) => middle >= from && middle <= to) match
          case -1 => bands += ((top, bottom))
          case at =>
            val (from, to) = bands(at)
            bands(at) = (math.min(from, top), math.max(to, bottom))
    val range = element.ownerDocument.createRange()
    pieces(block, find).foreach {
      case (Left(text), _) =>
        if text.length > 0 then
          range.selectNodeContents(text)
          val rects = range.getClientRects()
          (0 until rects.length).foreach(i => add(rects(i).top, rects(i).bottom))
      // A floating picture stands outside the lines (WL9): its box is no line's, wherever it is.
      case (Right(leaf), _) =>
        if !leaf.hasAttribute(PageStyle.Float) then
          val rect = leaf.getBoundingClientRect()
          add(rect.top, rect.bottom)
    }
    val breaks = element.querySelectorAll("br")
    (0 until breaks.length).foreach { i =>
      val rect = breaks(i).asInstanceOf[dom.Element].getBoundingClientRect()
      add(rect.top, rect.bottom)
    }
    val style = dom.window.getComputedStyle(element)
    val rect  = element.getBoundingClientRect()
    // The computed widths are CSS pixels; the rectangles are at the zoom.
    val top    = rect.top + (number(style.borderTopWidth) + number(style.paddingTop)) * zoomFactor
    val bottom =
      rect.bottom - (number(style.borderBottomWidth) + number(style.paddingBottom)) * zoomFactor
    val sorted = bands.sortBy(_._1).toVector
    if sorted.isEmpty then Vector((top, bottom))
    else
      val edges =
        top +: sorted.sliding(2).collect { case Seq(a, b) => (a._2 + b._1) / 2 }.toVector :+ bottom
      edges.sliding(2).collect { case Seq(a, b) => (a, b) }.toVector

  /** Where each line of a text block begins in its text: the first offset whose character's
    * rectangle lies in the line, found by halving, as lines come in order. A character without a
    * rectangle counts for the line of the next one that has one.
    */
  private def startsOf(
      block: NodeId,
      find: NodeId => Option[AbstractComponent],
      boxes: Vector[(Double, Double)]
  ): Vector[Int] =
    if boxes.length <= 1 then Vector(0)
    else
      val located                                       = pieces(block, find)
      val total                                         = PageSpecs.textLength(document, block)
      val range                                         = surface.ownerDocument.createRange()
      def rectAt(offset: Int): Option[(Double, Double)] =
        located.reverseIterator.find(_._2 <= offset).flatMap {
          case (Left(text), at) =>
            val local = offset - at
            Option
              .when(local < text.length) {
                range.setStart(text, local)
                range.setEnd(text, local + 1)
                // Chromium gives the letter after a soft hyphen where a line broke two boxes: the
                // hyphen it drew at the end of the line above and the letter's own (WL9).
                val rects = range.getClientRects()
                val drawn = (0 until rects.length).map(rects(_)).findLast(_.width > 0)
                Option
                  .when(rects.length > 0)(drawn.getOrElse(rects(0)))
                  .map(rect => (rect.top, rect.bottom))
              }
              .flatten
          // A floating picture counts for the line of the next character that has one.
          case (Right(leaf), at) =>
            Option.when(at == offset && !leaf.hasAttribute(PageStyle.Float)) {
              val rect = leaf.getBoundingClientRect()
              (rect.top, rect.bottom)
            }
        }
      def lineOf(offset: Int): Int =
        var at     = offset
        var result = -1
        while result < 0 && at < total do
          rectAt(at) match
            case Some((top, bottom)) =>
              val middle = (top + bottom) / 2
              result = boxes.indexWhere((from, to) => middle >= from - 0.5 && middle < to + 0.5)
              if result < 0 then at += 1
            case None => at += 1
        if result < 0 then boxes.length else result
      Vector.tabulate(boxes.length) { line =>
        if line == 0 then 0
        else
          var low  = 0
          var high = total
          while low < high do
            val middle = (low + high) / 2
            if lineOf(middle) >= line then high = middle else low = middle + 1
          low
      }

  /** Where the lines begin of a text block in a top-level block, read where they can be. */
  private def lineStarts(top: NodeId, leaf: NodeId): Vector[Int] =
    val known = measures.get(top)
    known.flatMap(_.starts.get(leaf)).getOrElse {
      val width = known.map(_.width).getOrElse(0.0)
      val read  = inPlace(top, width) match
        case Some(find) =>
          find(leaf)
            .flatMap(elementOf)
            .map(element => startsOf(leaf, find, lineBoxes(leaf, element, find)))
        case None =>
          box(top, width)(find =>
            find(leaf)
              .flatMap(elementOf)
              .map(element => startsOf(leaf, find, lineBoxes(leaf, element, find)))
          )
      val value = read.getOrElse(Vector(0))
      known.foreach(_.starts.update(leaf, value))
      value
    }

  // Makes sure the starts a divided part needs are read, before the placement writes.
  private def starts(fragment: Fragment): Unit =
    val block = fragment.block
    if PageSpecs.isTextBlock(document, block) then lineStarts(block, block): Unit
    else
      measures.get(block).flatMap(m => Option(m.marks)).foreach { marks =>
        val until = fragment.to.getOrElse(marks.length)
        Vector(marks.lift(fragment.from), marks.lift(until - 1)).flatten.flatten
          .map(_._1)
          .distinct
          .foreach { leaf =>
            if PageSpecs.isTextBlock(document, leaf) then lineStarts(block, leaf): Unit
          }
      }

object PageView:

  /** Shows a session in pages, as the content of `surface`, which becomes the editable host: the
    * profile's views of the page view ([[PageViews.paged]]), its rules of breaking, and the widths
    * of its labels, which the view gives a block before it measures it.
    */
  def mount(
      session: EditorSession,
      surface: dom.Element,
      profile: DocumentProfile,
      options: PageOptions = PageOptions(),
      environment: UiEnvironment = UiBrowser.environment()
  ): PageView =
    mountIn(session, surface, profile, options, "en", environment)

  /** [[mount]] with the language the page fields are drawn in (WL6). */
  def mountIn(
      session: EditorSession,
      surface: dom.Element,
      profile: DocumentProfile,
      options: PageOptions,
      language: String,
      environment: UiEnvironment = UiBrowser.environment()
  ): PageView =
    val view = new PageView(session, surface, profile, options, environment)
    view.language = language
    view.mount()
    view

  /** Now, for the date and time fields. */
  private[page] def now(): DateParts = partsOf(new js.Date())

  /** A moment's parts; JavaScript counts the days of the week from Sunday, 0, the fields from
    * Monday, 1, to Sunday, 7.
    */
  private[page] def partsOf(at: js.Date): DateParts =
    DateParts(
      at.getFullYear().toInt,
      at.getMonth().toInt + 1,
      at.getDate().toInt,
      at.getHours().toInt,
      at.getMinutes().toInt,
      at.getSeconds().toInt,
      if at.getDay().toInt == 0 then 7 else at.getDay().toInt
    )
