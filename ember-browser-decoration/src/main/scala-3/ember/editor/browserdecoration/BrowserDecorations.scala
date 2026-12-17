package ember.editor.browserdecoration

import com.anjunar.scalaee.ui.browser.DomNodes
import ember.editor.core.*
import ember.editor.decoration.*
import ember.editor.ui.{ProjectedView, TextRunElement}
import org.scalajs.dom

import scala.collection.mutable
import scala.scalajs.js

/** Paints a [[DecorationLayer]] in the browser without writing the editor's DOM
  * (docs/WORD-LEVEL-PLAN.md, 5.8).
  *
  * ==Inline decorations: the CSS Custom Highlight API==
  *
  * A run's text node stays one text node: the position map counts UTF-16 offsets into it (§11),
  * recovery compares it with the document (§15.4), and a composition must not have the DOM around
  * it rebuilt (§15.3). A `Highlight` is a set of `Range`s the browser paints over text that is
  * already there; no element is created and a `MutationObserver` sees nothing. Highlight names are
  * global per document: every painter adds its ranges to the one highlight of a name and removes
  * exactly those again, so two editors on a page never erase each other.
  *
  * A run is painted only while its DOM text is the model's text. During a composition it is not --
  * the browser is ahead of the model -- and the run keeps what it had, its live ranges moving with
  * the composed text, until the next projection.
  *
  * A style with typed values gets a `::highlight(name)` rule in a stylesheet put first in the
  * document's head, where every stylesheet of the page comes after it and wins.
  *
  * ==Node decorations: a scoped stylesheet==
  *
  * A node decoration is a rule addressed by the node's `data-ember-node` and scoped to this
  * painter's element, in a stylesheet in the head. Nothing in the editor is re-rendered for it, and
  * recovery sees the DOM it would see without it.
  *
  * ==Margin items==
  *
  * A margin item (WL8, D-WL201) is an element drawn beside each element of its anchor's node, at
  * the anchor's start edge and as high as it, in an overlay put before the painter's scope element:
  * outside the editable flow, so that the projection and recovery never see it. The overlay places
  * its items in the next animation frame after a paint, and again after the window scrolls or
  * resizes. What an item is, [[drawMargins]] says by its key; by default a thin grey bar.
  *
  * ==When==
  *
  * After the layer changed, and after every projection; only when the view shows the session's
  * revision, since the decorations are positions in that revision's text.
  */
final class BrowserDecorations private (
    val layer: DecorationLayer,
    view: ProjectedView,
    scopeElement: Option[dom.Element]
):

  private final case class Painted(
      registry: js.Dynamic,
      node: EditorNode,
      hosts: Vector[dom.Text],
      segments: Vector[InlineSegment],
      ranges: Vector[(String, dom.Range)]
  )

  private val painted                              = mutable.HashMap.empty[NodeId, Painted]
  private var sheet: dom.HTMLStyleElement          = null
  private var scoped: dom.Element                  = null
  private val scopeName                            = BrowserDecorations.nextScope()
  private var disposedFlag                         = false
  private var subscriptions                        = Vector.empty[Subscription]
  private var full                                 = false
  private var overlay: dom.HTMLElement             = null
  private var margins: WidgetKey => dom.Element    = BrowserDecorations.bar
  private var marginItems                          = Vector.empty[Decoration.Margin]
  private var frame                                = 0
  private var moved: js.Function1[dom.Event, Unit] = null

  def isDisposed: Boolean = disposedFlag

  /** The runs that carry highlights now. */
  def paintedRuns: Set[NodeId] = painted.keySet.toSet

  /** Paints now, if the view shows the session's revision. */
  def paint(): Unit =
    if !disposedFlag && view.projectedRevision == layer.session.state.revision then
      val set      = layer.current
      val document = layer.session.document
      paintInline(set.segments(document), document)
      paintBlocks(set.blocks)
      paintMargins(set.decorations.collect { case margin: Decoration.Margin => margin })

  /** Checks every run against the DOM at the next paint, and paints now: for a caller that repaired
    * the view outside a commit (§15.4).
    */
  def repaint(): Unit =
    full = true
    paint()

  /** Erases everything this painter drew and stops. The layer stays. */
  def dispose(): Unit =
    if !disposedFlag then
      disposedFlag = true
      subscriptions.foreach(_.dispose())
      subscriptions = Vector.empty
      painted.keys.toVector.foreach(erase)
      if frame != 0 then dom.window.cancelAnimationFrame(frame)
      if moved != null then
        dom.window.removeEventListener("scroll", moved, true)
        dom.window.removeEventListener("resize", moved)
        moved = null
      if overlay != null then
        Option(overlay.parentNode).foreach(_.removeChild(overlay))
        overlay = null
      if sheet != null then
        Option(sheet.parentNode).foreach(_.removeChild(sheet))
        sheet = null
      if scoped != null then
        scoped.removeAttribute(BrowserDecorations.ScopeAttribute)
        scoped = null

  /** Draws margin items with `items`: the element for a key, made anew each time it is asked. The
    * painter positions it (absolutely) and sizes its height; its width and look are the element's.
    */
  def drawMargins(items: WidgetKey => dom.Element): Unit =
    margins = items
    placeSoon()

  /** The margin items drawn now, for tests and for an application that inspects them. */
  def marginElements: Vector[dom.Element] =
    if overlay == null then Vector.empty
    else (0 until overlay.children.length).map(overlay.children(_)).toVector

  private def attach(): Unit =
    // A scope given by the caller is marked at once, as the editor is set up; the view's own root
    // only when a node decoration first needs it.
    if scopeElement.isDefined then scope(): Unit
    subscriptions = Vector(layer.onChange(_ => paint()), view.onProjected(_ => paint()))
    paint()

  // -----------------------------------------------------------------------------------------
  // Inline
  // -----------------------------------------------------------------------------------------

  private def paintInline(
      wanted: Map[NodeId, Vector[InlineSegment]],
      document: DocumentRead
  ): Unit =
    (painted.keySet.toSet ++ wanted.keySet).foreach { run =>
      val segments = wanted.getOrElse(run, Vector.empty)
      val node     = document.node(run)
      // The run as painted last: nothing to do. Its DOM was not touched, since the model was not.
      val unchanged = painted
        .get(run)
        .exists(entry => !full && node.exists(_ eq entry.node) && entry.segments == segments)
      if !unchanged then
        (hostsOf(run), node) match
          case (Some(hosts), Some(text: TextNode)) if hosts.map(_._1.data).mkString == text.text =>
            val same = painted
              .get(run)
              .exists(entry =>
                entry.segments == segments && entry.hosts.size == hosts.size &&
                  entry.hosts.zip(hosts).forall((before, now) => before eq now._1)
              )
            if same then painted(run) = painted(run).copy(node = text)
            else
              erase(run)
              if segments.nonEmpty then paintRun(run, text, hosts, segments)
          case (Some(_), Some(_)) => () // A composition: the run keeps what it has for now.
          case _                  => erase(run)
    }
    full = false

  private def paintRun(
      run: NodeId,
      node: EditorNode,
      hosts: Vector[(dom.Text, Int)],
      segments: Vector[InlineSegment]
  ): Unit =
    HighlightApi.windowOf(hosts.head._1).filter(HighlightApi.supported).foreach { window =>
      val registry = window.CSS.highlights
      val document = hosts.head._1.ownerDocument
      val ranges   = segments.flatMap { segment =>
        for
          (startNode, startOffset) <- locate(hosts, segment.start, atEnd = false)
          (endNode, endOffset)     <- locate(hosts, segment.end, atEnd = true)
        yield
          val range = document.createRange()
          range.setStart(startNode, startOffset)
          range.setEnd(endNode, endOffset)
          if !segment.style.isPlain then styleRule(document, segment.style)
          segment.style.name -> range
      }
      ranges.foreach((name, range) => HighlightApi.add(window, registry, name, range))
      painted(run) = Painted(registry, node, hosts.map(_._1), segments, ranges)
    }

  private def erase(run: NodeId): Unit =
    painted.remove(run).foreach { entry =>
      entry.ranges.foreach((name, range) => HighlightApi.remove(entry.registry, name, range))
    }

  /** The text node and offset of a run offset: the host that holds it, or for an end the host it
    * ends in.
    */
  private def locate(
      hosts: Vector[(dom.Text, Int)],
      offset: Int,
      atEnd: Boolean
  ): Option[(dom.Text, Int)] =
    hosts
      .find((host, start) =>
        val length = host.data.length
        if atEnd then offset > start && offset <= start + length
        else offset >= start && offset < start + length
      )
      .orElse(hosts.lastOption.filter((host, start) => offset == start + host.data.length))
      .map((host, start) => host -> (offset - start))

  /** The DOM text nodes of a run with the offsets they start at, while the view shows them: over
    * every piece of the run, where the page view shows it on two pages.
    */
  private def hostsOf(run: NodeId): Option[Vector[(dom.Text, Int)]] =
    val pieces = view.runPieces(run).map { (element, from) =>
      val hosts = element.textHosts.flatMap((host, start) =>
        DomNodes
          .option(host)
          .filter(_.nodeType == 3)
          .map(_.asInstanceOf[dom.Text] -> (from + start))
      )
      Option.when(hosts.nonEmpty && hosts.size == element.textHosts.size)(hosts)
    }
    Option.when(pieces.nonEmpty && pieces.forall(_.isDefined))(pieces.flatMap(_.get))

  private def textOf(document: DocumentRead, run: NodeId): String =
    document.node(run).collect { case text: TextNode => text.text }.getOrElse("")

  // -----------------------------------------------------------------------------------------
  // Margin items
  // -----------------------------------------------------------------------------------------

  private def paintMargins(wanted: Vector[Decoration.Margin]): Unit =
    if wanted != marginItems || wanted.nonEmpty then
      marginItems = wanted
      placeSoon()

  // Placed in the next frame, once for all that asked in this one: the anchors' rectangles are
  // read after the browser laid out what the projection wrote.
  private def placeSoon(): Unit =
    if !disposedFlag && frame == 0 then
      frame = dom.window.requestAnimationFrame { _ =>
        frame = 0
        place()
      }

  private def place(): Unit =
    if !disposedFlag then
      if marginItems.isEmpty then
        if overlay != null then
          while overlay.firstChild != null do overlay.removeChild(overlay.firstChild)
      else
        scope().foreach { element =>
          val layer = overlayFor(element)
          while layer.firstChild != null do layer.removeChild(layer.firstChild)
          val origin = layer.getBoundingClientRect()
          marginItems.foreach { margin =>
            val selector = s"""[data-ember-node="${DecorationCss.quote(margin.anchor.value)}"]"""
            val hosts    = element.querySelectorAll(selector)
            (0 until hosts.length).foreach { index =>
              val rect = hosts(index).asInstanceOf[dom.Element].getBoundingClientRect()
              if rect.height > 0 then
                val item  = margins(margin.key)
                val style = item.asInstanceOf[dom.HTMLElement].style
                style.position = "absolute"
                style.top = s"${rect.top - origin.top}px"
                style.left = s"${rect.left - origin.left - 9}px"
                style.height = s"${rect.height}px"
                item.setAttribute(BrowserDecorations.WidgetAttribute, margin.key.value)
                layer.appendChild(item)
            }
          }
        }

  // The overlay before the scope element, made when first needed, and the listeners that place
  // its items again after a scroll or a resize.
  private def overlayFor(element: dom.Element): dom.HTMLElement =
    if overlay == null then
      val created = element.ownerDocument.createElement("div").asInstanceOf[dom.HTMLElement]
      created.setAttribute("data-ember-margins", scopeName)
      created.setAttribute("aria-hidden", "true")
      created.style.position = "absolute"
      created.style.width = "0"
      created.style.height = "0"
      created.style.pointerEvents = "none"
      Option(element.parentNode).foreach(_.insertBefore(created, element))
      overlay = created
      moved = _ => placeSoon()
      dom.window.addEventListener("scroll", moved, true)
      dom.window.addEventListener("resize", moved)
    overlay

  // -----------------------------------------------------------------------------------------
  // Node decorations and typed styles
  // -----------------------------------------------------------------------------------------

  private def paintBlocks(blocks: Vector[Decoration.Block]): Unit =
    val rules =
      if blocks.isEmpty then ""
      else
        scope().fold("") { _ =>
          val prefix = s"[${BrowserDecorations.ScopeAttribute}=\"$scopeName\"]"
          blocks
            .groupBy(_.style)
            .toVector
            .sortBy(_._1.name)
            .flatMap { (style, nodes) =>
              val css = DecorationCss.block(style)
              Option.when(css.nonEmpty) {
                val selectors = nodes
                  .map(node =>
                    s"""$prefix [data-ember-node="${DecorationCss.quote(node.node.value)}"]"""
                  )
                  .distinct
                s"${selectors.mkString(",")}{$css;}"
              }
            }
            .mkString
        }
    if rules.nonEmpty || sheet != null then
      blockSheet().foreach(element =>
        if element.textContent != rules then element.textContent = rules
      )

  /** The element node rules are scoped to: given, or the view's root element. */
  private def scope(): Option[dom.Element] =
    if scoped != null then Some(scoped)
    else
      scopeElement
        .orElse(
          Option(view.root)
            .flatMap(_.hostNodeOption)
            .flatMap(DomNodes.option)
            .filter(_.nodeType == 1)
            .map(_.asInstanceOf[dom.Element])
        )
        .map { element =>
          element.setAttribute(BrowserDecorations.ScopeAttribute, scopeName)
          scoped = element
          element
        }

  private def blockSheet(): Option[dom.HTMLStyleElement] =
    if sheet != null then Some(sheet)
    else
      scope().flatMap(element => Option(element.ownerDocument)).flatMap { document =>
        Option(document.asInstanceOf[dom.HTMLDocument].head).map { head =>
          val created = document.createElement("style").asInstanceOf[dom.HTMLStyleElement]
          created.setAttribute("data-ember-decorations", scopeName)
          head.appendChild(created)
          sheet = created
          created
        }
      }

  /** The `::highlight` rule of a typed style, once per document, in a stylesheet first in the head.
    */
  private def styleRule(document: dom.Document, style: DecorationStyle): Unit =
    Option(document.asInstanceOf[dom.HTMLDocument].head).foreach { head =>
      val existing = head.querySelector(s"style[${BrowserDecorations.StylesAttribute}]")
      val element  =
        if existing != null then existing.asInstanceOf[dom.HTMLStyleElement]
        else
          val created = document.createElement("style").asInstanceOf[dom.HTMLStyleElement]
          created.setAttribute(BrowserDecorations.StylesAttribute, "")
          head.insertBefore(created, head.firstChild)
          created
      val names = Option(element.getAttribute(BrowserDecorations.StylesAttribute))
        .filter(_.nonEmpty)
        .map(_.split(' ').toSet)
        .getOrElse(Set.empty)
      if !names.contains(style.name) then
        element.textContent =
          element.textContent + s"::highlight(${style.name}){${DecorationCss.inline(style)}}"
        element.setAttribute(
          BrowserDecorations.StylesAttribute,
          (names + style.name).toVector.sorted.mkString(" ")
        )
    }

object BrowserDecorations:

  /** The attribute that scopes a painter's node rules. */
  val ScopeAttribute: String = "data-ember-decoration-scope"

  /** The attribute of the stylesheet with the `::highlight` rules: the names it styles. */
  val StylesAttribute: String = "data-ember-highlight-styles"

  /** The attribute a margin item carries: its key. */
  val WidgetAttribute: String = "data-ember-widget"

  /** A margin item as a thin bar: three pixels wide, in a grey; the painter sets its place and
    * height.
    */
  def bar(key: WidgetKey): dom.Element =
    val element = dom.document.createElement("div").asInstanceOf[dom.HTMLElement]
    element.className = "ember-margin-item"
    element.style.width = "3px"
    element.style.background = "var(--ember-margin-item, #606060)"
    element

  private var counter = 0

  private def nextScope(): String =
    counter += 1
    s"d$counter"

  /** Paints `layer` in `view`.
    *
    * @param scope
    *   the element node decorations are scoped to, such as the editor's surface; the view's root
    *   element by default
    */
  def attach(
      layer: DecorationLayer,
      view: ProjectedView,
      scope: Option[dom.Element] = None
  ): BrowserDecorations =
    val painter = new BrowserDecorations(layer, view, scope)
    painter.attach()
    painter

  /** Whether this window can paint inline decorations at all. */
  def isSupported(window: dom.Window): Boolean =
    HighlightApi.supported(window.asInstanceOf[js.Dynamic])
