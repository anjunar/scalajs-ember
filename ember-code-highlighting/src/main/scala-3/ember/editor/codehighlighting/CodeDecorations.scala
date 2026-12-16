package ember.editor.codehighlighting

import ember.editor.browserdecoration.{BrowserDecorations, HighlightApi}
import ember.editor.code.CodeBlockNode
import ember.editor.core.*
import ember.editor.decoration.*
import ember.editor.ui.{DocumentView, TextRunElement}
import org.scalajs.dom
import com.anjunar.scalaee.ui.browser.DomNodes

import scala.collection.mutable
import scala.scalajs.js

/** Colours code blocks in the editor without touching the document DOM.
  *
  * ==On the decoration layer==
  *
  * Since WL4 the tokens are decorations (C-WL14): each current result becomes the inline
  * decorations of its block, styled `ember-tok-<kind>`, on a [[DecorationLayer]] of its own, and
  * `ember-browser-decoration`'s painter draws them. Between an edit and the next result the layer
  * carries the old tokens through the commit, so the colours move along with the text rather than
  * land on the wrong characters.
  *
  * ==Why the CSS Custom Highlight API==
  *
  * A code block is one text node (§8.2, P15), and the rest of the editor stands on that: the
  * position map counts UTF-16 offsets into it (§11), recovery compares it with the document
  * (§15.4), and a composition must not have the DOM around it rebuilt (§15.3). Token spans would
  * split that node on every keystroke. X02 names the risk in one line: "Mehrere Textspans
  * veraendern DOM-Offsets." The painter's highlights create no element and split no text node.
  *
  * ==What is painted, and when==
  *
  * A result is taken only while the DOM text is exactly the text it was computed for. During a
  * composition it is not -- the browser is ahead of the model -- and the block simply waits: the
  * old ranges keep moving with the composed text, and the next commit brings a new result.
  *
  * A browser without the API gets no colours and no errors ([[isSupported]]).
  *
  * ==Many editors, one page==
  *
  * Highlight names are global per document. Every instance adds its ranges to the one
  * `ember-tok-keyword` highlight and removes exactly those again; the name is unregistered when the
  * last range is gone. Two editors on a page therefore share a theme and never erase each other.
  */
final class CodeDecorations private (
    session: EditorSession,
    view: DocumentView,
    highlighter: Highlighter,
    timing: DecorationTiming
):

  private val painted = mutable.HashSet.empty[NodeId]

  /** The tokens of the shown blocks, as decorations: one group per block. */
  private object Tokens extends DecorationSource:
    val patches = mutable.LinkedHashMap.empty[NodeId, Vector[Decoration]]
    def decorations(
        state: EditorState,
        previous: DecorationSet,
        commit: Option[Commit]
    ): DecorationSet =
      val next = patches.foldLeft(previous) { case (set, (block, decorations)) =>
        set.updated(block, decorations)
      }
      patches.clear()
      next

  private val layer = DecorationLayer.attach(session)
  layer.add(Tokens): Unit

  private val painter = BrowserDecorations.attach(layer, view)

  private val scheduler = new HighlightScheduler(
    session,
    highlighter,
    new HighlightSink:
      def show(result: HighlightResult): Boolean = take(result)
      def clear(block: NodeId): Unit             = erase(block)
    ,
    () => request()
  )

  private var projections               = Subscription.cancelled
  private var frame: Option[js.Dynamic] = None
  private var frameHandle: js.Any       = js.undefined
  private var disposedFlag              = false

  def isDisposed: Boolean = disposedFlag

  /** The blocks that currently carry colours. */
  def paintedBlocks: Set[NodeId] = painted.toSet

  /** Answers that arrived for a revision nobody was waiting for any more. */
  def staleResults: Int = scheduler.staleResults

  /** Requests everything outstanding now, instead of in the next frame. */
  def flush(): Unit =
    if !disposedFlag then
      cancelFrame()
      scheduler.flush()

  /** Asks for every block again. For a caller that repaired the view outside a commit (§15.4). */
  def refresh(): Unit =
    painter.repaint()
    scheduler.invalidateAll()

  /** Removes every range this instance added. The document is untouched, as it always was. */
  def dispose(): Unit =
    if !disposedFlag then
      disposedFlag = true
      projections.dispose()
      cancelFrame()
      scheduler.dispose()
      painter.dispose()
      layer.dispose()
      painted.clear()

  private def attach(): Unit =
    projections = view.onProjected(_ => request())
    scheduler.start()

  private def request(): Unit =
    if !disposedFlag && scheduler.isDirty then
      timing match
        case DecorationTiming.AfterProjection =>
          // The scheduler hears about a commit after the view has projected it -- or, if a caller
          // subscribed in another order, before. Only a projected revision has a text node to
          // paint on; the view's own announcement brings us back otherwise.
          if view.projectedRevision == session.state.revision then scheduler.flush()
        case DecorationTiming.NextFrame =>
          if frame.isEmpty then
            windowOfView match
              case Some(window) if !js.isUndefined(window.requestAnimationFrame) =>
                frame = Some(window)
                frameHandle = window.requestAnimationFrame((_: Double) =>
                  frame = None
                  if !disposedFlag then scheduler.flush()
                )
              case _ => scheduler.flush()

  private def cancelFrame(): Unit =
    frame.foreach(window => window.cancelAnimationFrame(frameHandle))
    frame = None

  private def windowOfView: Option[js.Dynamic] =
    Option(view.root)
      .flatMap(_.hostNodeOption)
      .flatMap(DomNodes.option)
      .flatMap(HighlightApi.windowOf)

  // ---------------------------------------------------------------------------------------
  // Results as decorations
  // ---------------------------------------------------------------------------------------

  /** Takes a current result while the DOM shows its text: its tokens become the block's
    * decorations, which the painter draws at once.
    */
  private def take(result: HighlightResult): Boolean =
    textNodeOf(result.block) match
      case Some((run, text)) if text.data == result.text =>
        HighlightApi.windowOf(text).filter(HighlightApi.supported) match
          // Nothing to paint on, and nothing to try again later either.
          case None    => true
          case Some(_) =>
            Tokens.patches(result.block) = result.tokens.map(token =>
              Decoration.inline(
                run,
                token.start,
                token.end,
                DecorationStyle.named(token.kind.className)
              )
            )
            painted += result.block
            layer.refresh(Tokens)
            true
      case _ => false

  private def erase(block: NodeId): Unit =
    if painted.remove(block) then
      Tokens.patches(block) = Vector.empty
      layer.refresh(Tokens)

  /** The one run of a code block and its text node, if the view shows one. */
  private def textNodeOf(block: NodeId): Option[(NodeId, dom.Text)] =
    session.document
      .node(block)
      .collect { case code: CodeBlockNode => code }
      .flatMap(_.children.headOption)
      .flatMap(run =>
        view
          .componentFor(run)
          .collect { case element: TextRunElement => element }
          .flatMap(_.textHost)
          .flatMap(DomNodes.option)
          .filter(_.nodeType == 3)
          .map(node => run -> node.asInstanceOf[dom.Text])
      )

object CodeDecorations:

  def attach(
      session: EditorSession,
      view: DocumentView,
      highlighter: Highlighter = new LocalHighlighter(),
      timing: DecorationTiming = DecorationTiming.NextFrame
  ): CodeDecorations =
    val decorations = new CodeDecorations(session, view, highlighter, timing)
    decorations.attach()
    decorations

  /** Whether this window can paint highlights at all. */
  def isSupported(window: dom.Window): Boolean = BrowserDecorations.isSupported(window)
