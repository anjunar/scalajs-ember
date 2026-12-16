package ember.editor.document

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.richtext.{HeadingNode, ParagraphNode}
import ember.editor.ui.{ProjectedView, TextRunElement}
import com.anjunar.scalaee.ui.browser.DomNodes
import com.anjunar.scalaee.ui.component.AbstractComponent
import org.scalajs.dom

import scala.scalajs.js

/** The tab stops of the Word profile in the browser (docs/WORD-LEVEL-PLAN.md, 5.6 and section 8):
  * each tab of a paragraph sized after measuring, so that it ends where [[TabLayout]] says.
  *
  * CSS has no tab stops. [[DocumentViews]] show each tab of a paragraph in an element of its own;
  * this pass measures where each tab starts, finds its stop, measures the text a centred, end or
  * decimal stop lines up, and gives the tab the size that makes it end there, with a correction
  * where no size can. Tab by tab, in order, because each tab moves the ones behind it on its line.
  *
  * It runs after every projection and when the column's width changes, for the paragraphs whose
  * nodes, style sheet or place changed since; [[layout]] runs it for all of them, for a caller that
  * knows of a change it cannot see, such as a web font that has loaded.
  *
  * Limits: the text behind a centred, end or decimal stop is measured on one line; where it wraps,
  * its stop is missed. Bar stops are passed over and not drawn.
  */
final class DocumentTabs private (
    view: ProjectedView,
    session: EditorSession,
    profile: DocumentProfile
):

  private var done: Map[NodeId, DocumentTabs.Seen] = Map.empty
  private var watcher: Option[dom.ResizeObserver]  = None
  private var projected                            = Subscription.cancelled

  /** Lays out the tabs of every paragraph, measured or not. */
  def layout(): Unit =
    done = Map.empty
    update()

  /** Lays out the tabs of the paragraphs that changed. */
  def update(): Unit =
    if !view.isDisposed then
      val document = session.document
      val context  = profile.resolver.contextOf(document)
      columnLeft(document).foreach { column =>
        val blocks = document.inDocumentOrder.collect { case node: (ParagraphNode | HeadingNode) =>
          node.id
        }.toVector
        done = blocks.flatMap { id =>
          val runs = runsOf(document, id)
          if runs.forall((_, run) => TabbedRun.tabsOf(run).isEmpty) then None
          else
            hostElement(view.componentFor(id)).map { element =>
              val rect = element.getBoundingClientRect()
              val seen = DocumentTabs.Seen(
                context,
                subtree(document, id),
                rect.left - column,
                rect.width
              )
              if !done.get(id).exists(_.same(seen)) then
                lay(
                  element,
                  context.block(document, id).tabStops,
                  runs.flatMap((_, run) => TabbedRun.tabsOf(run)),
                  column
                )
              id -> seen
            }
        }.toMap
      }

  def dispose(): Unit =
    projected.dispose()
    watcher.foreach(_.disconnect())
    watcher = None
    done = Map.empty

  private def attach(): Unit =
    projected = view.onProjected(_ => update())
    hostElement(Option(view.root)).foreach { root =>
      val observer = new dom.ResizeObserver((_, _) => layout())
      observer.observe(root)
      watcher = Some(observer)
    }
    update()

  // The left edge of the column: the content of the root, where paragraphs start without indent.
  private def columnLeft(document: DocumentRead): Option[Double] =
    hostElement(view.componentFor(document.rootId)).map { root =>
      val style = dom.window.getComputedStyle(root)
      root.getBoundingClientRect().left + DocumentTabs.px(style.borderLeftWidth) +
        DocumentTabs.px(style.paddingLeft)
    }

  private def runsOf(document: DocumentRead, block: NodeId): Vector[(NodeId, TextRunElement)] =
    subtree(document, block).collect { case text: TextNode => text.id }.flatMap { id =>
      view.componentFor(id).collect { case run: TextRunElement => id -> run }
    }

  private def subtree(document: DocumentRead, id: NodeId): Vector[EditorNode] =
    document.node(id).toVector.flatMap {
      case element: ElementNode => element +: element.children.flatMap(subtree(document, _))
      case other                => Vector(other)
    }

  private def lay(
      block: dom.Element,
      stops: Vector[TabStop],
      tabs: Vector[RunTab],
      column: Double
  ) = DocumentTabs.lay(block, stops, tabs, column)

  private def hostElement(component: Option[AbstractComponent]): Option[dom.Element] =
    DocumentTabs.hostElement(component)

object DocumentTabs:

  /** Lays out the tabs of a view now, after every projection and when its width changes. */
  def attach(view: ProjectedView, session: EditorSession, profile: DocumentProfile): DocumentTabs =
    val tabs = new DocumentTabs(view, session, profile)
    tabs.attach()
    tabs

  /** Lays out the tabs of one element that shows a paragraph, or a part of one on a page: `tabs`
    * are the tabs of its runs in order, `stops` the paragraph's, `column` the left edge of the
    * content of the column it stands in, where a paragraph without indent starts. Tab by tab,
    * because each moves the ones behind it on its line. The page view lays the tabs of each part
    * and of each block it measures with it: a line of a part is a line of the paragraph, and its
    * tabs end where the paragraph's would. `scale` is the zoom the element is shown at: rectangles
    * are read at it, sizes are set in CSS pixels.
    */
  def lay(
      block: dom.Element,
      stops: Vector[TabStop],
      tabs: Vector[RunTab],
      column: Double,
      scale: Double = 1.0
  ): Unit =
    val content = (contentLeft(block, scale) - column) / scale
    tabs.foreach { tab =>
      hostElement(Some(tab)).foreach { element =>
        val from               = (element.getBoundingClientRect().left - column) / scale
        val target             = TabLayout.target(stops, from, DocumentLook.px, interval)
        val (after, toDecimal) =
          if target.align == TabAlign.Start || target.align == TabAlign.Number then (0.0, None)
          else
            val (width, point) = behind(element, block)
            (width / scale, point.map(_ / scale))
        val end = from + TabLayout.advance(target, from, after, toDecimal)
        // The size whose next multiple, counted from the content's edge, is the end; where the end
        // lies before that edge no size reaches it, and the correction does.
        val size = if end - content > 1 then end - content else Far
        tab.setFill(fill(target.leader))
        tab.setAdvance(Some(size), 0.0)
        val reached = (element.getBoundingClientRect().right - column) / scale
        val missing = end - reached
        if math.abs(missing) > 0.25 then tab.setAdvance(Some(size), missing)
      }
    }

  /** The left edge of the content of an element in the viewport: where its children start without
    * indent. `scale` is the zoom it is shown at, by which its computed border and padding are
    * drawn.
    */
  def contentLeft(element: dom.Element, scale: Double = 1.0): Double =
    val style = dom.window.getComputedStyle(element)
    element.getBoundingClientRect().left + (px(style.borderLeftWidth) + px(
      style.paddingLeft
    )) * scale

  private def hostElement(component: Option[AbstractComponent]): Option[dom.Element] =
    component
      .filter(_.isBound)
      .flatMap(_.hostNodeOption)
      .flatMap(DomNodes.option)
      .collect { case element: dom.Element => element }

  private val interval: Double = DocumentLook.px(TabLayout.DefaultInterval)

  // A size no tab reaches on a line: the tab ends at the content's edge, the correction takes it on.
  private val Far: Double = 1.0e6

  // What a paragraph was laid out for: its nodes, its style sheet, its place and width.
  private final case class Seen(
      context: FormatContext,
      nodes: Vector[EditorNode],
      left: Double,
      width: Double
  ):
    def same(other: Seen): Boolean =
      (context eq other.context) && nodes.size == other.nodes.size &&
        nodes.lazyZip(other.nodes).forall(_ eq _) && left == other.left && width == other.width

  private def px(value: String): Double =
    value.stripSuffix("px").toDoubleOption.getOrElse(0.0)

  private def fill(leader: TabLeader): TabFill = leader match
    case TabLeader.Blank      => TabFill.Blank
    case TabLeader.Dots       => TabFill.Dots
    case TabLeader.Hyphens    => TabFill.Dashes
    case TabLeader.Underscore => TabFill.Line
    case TabLeader.Heavy      => TabFill.Thick
    case TabLeader.MiddleDot  => TabFill.MiddleDots

  // The width of the text behind a tab, up to the next tab or the end of the paragraph, and up to
  // its decimal separator.
  private def behind(tab: dom.Element, block: dom.Element): (Double, Option[Double]) =
    val walker = dom.document.createTreeWalker(block, dom.NodeFilter.SHOW_TEXT, null, false)
    walker.currentNode = tab
    val texts = Vector.newBuilder[dom.Text]
    var next  = walker.nextNode()
    // The tab's own character comes first and is passed over; the text ends at the next tab.
    var stop = false
    while next != null && !stop do
      val text = next.asInstanceOf[dom.Text]
      if tab.contains(text) then ()
      else if text.data.contains('\t') then stop = true
      else texts += text
      if !stop then next = walker.nextNode()
    val nodes = texts.result()
    if nodes.isEmpty then (0.0, None)
    else
      val range = dom.document.createRange()
      range.setStart(nodes.head, 0)
      range.setEnd(nodes.last, nodes.last.length)
      val start = range.getBoundingClientRect().left
      val width = range.getBoundingClientRect().right - start
      val whole = nodes.map(_.data).mkString
      val point = TabLayout.decimalIn(whole).map { at =>
        var left  = at
        var index = 0
        while index < nodes.size - 1 && left >= nodes(index).length do
          left -= nodes(index).length
          index += 1
        val part = dom.document.createRange()
        part.setStart(nodes.head, 0)
        part.setEnd(nodes(index), left)
        part.getBoundingClientRect().right - start
      }
      (width, point)
