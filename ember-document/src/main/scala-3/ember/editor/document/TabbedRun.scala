package ember.editor.document

import ember.editor.ui.{RunBody, RunShape, TextRunElement}
import com.anjunar.scalaee.ui.browser.DomNodes
import com.anjunar.scalaee.ui.component.{AbstractComponent, HostNode}
import com.anjunar.scalaee.ui.html.TextComponent
import org.scalajs.dom

/** The text of a run whose tabs are shown one by one (docs/WORD-LEVEL-PLAN.md, 5.6): the text
  * between the tabs in text nodes of its own, and each tab in a [[RunTab]], so that
  * [[DocumentTabs]] can give each tab its own width. [[DocumentViews]] install [[TabbedRun.shape]]
  * on the runs of paragraphs with tab stops; the shape leaves text without a tab in the run's one
  * text node.
  *
  * It lives here, and not with the run in `ember-ui`, so that a profile that shows no tab stops
  * does not link it.
  */
final class TabbedRun private (value: String) extends RunBody:

  private val pieces: Vector[TabbedRun.Piece] = TabbedRun.cut(value).map(TabbedRun.Piece.of)

  /** The tabs, in order. */
  def tabs: Vector[RunTab] = pieces.flatMap(_.tab)

  def components: Vector[AbstractComponent] = pieces.map(_.component)

  def text: String = pieces.map(_.text.getText).mkString

  def hosts: Vector[(Option[HostNode], Int)] = pieces.map(_.host).zip(starts)

  def setText(value: String): Boolean =
    val next = TabbedRun.cut(value)
    val same = next.map(_ == "\t") == pieces.map(_.tab.isDefined)
    if same then
      pieces.zip(next).foreach((piece, part) => if piece.tab.isEmpty then piece.text.setText(part))
    same

  // Within one piece of text, and it keeps a character: in place, as in a run without tabs.
  def spliceText(start: Int, deleteCount: Int, inserted: String): Boolean =
    val inPlace =
      if inserted.contains('\t') then None
      else
        pieces.zip(starts).find { (piece, from) =>
          piece.tab.isEmpty && start >= from && start + deleteCount <= from + piece.length &&
          piece.length - deleteCount + inserted.length > 0
        }
    inPlace.foreach((piece, from) => piece.text.spliceText(start - from, deleteCount, inserted))
    inPlace.isDefined

  // The piece of text the offset falls in, its end before a tab and its start behind one, so that
  // typed text lands in text; a tab only where no text touches the offset, as between two tabs or
  // behind the last.
  def domPointOf(offset: Int): Option[(HostNode, Int)] =
    val placed = pieces.zip(starts).flatMap((piece, start) => piece.host.map((_, start, piece)))
    placed
      .find((_, start, piece) =>
        piece.tab.isEmpty && start <= offset && offset <= start + piece.length
      )
      .orElse(
        placed
          .find((_, start, piece) => piece.tab.isDefined && start <= offset && offset <= start + 1)
      )
      .map((host, start, _) => host -> (offset - start))

  // In one of its text nodes, the node's start and the offset; anywhere else in the run, the
  // length of the text nodes before the position.
  def offsetOf(node: dom.Node, offset: Int): Int =
    val texts = hosts.flatMap((host, start) =>
      host
        .flatMap(DomNodes.option)
        .filter(_.nodeType == dom.Node.TEXT_NODE)
        .map(text => text.asInstanceOf[dom.Text] -> start)
    )
    texts.find(_._1 eq node) match
      case Some((_, start)) => start + offset.max(0)
      case None             =>
        val at = dom.document.createRange()
        at.setStart(node, offset.max(0))
        at.collapse(true)
        texts.foldLeft(0) { case (sum, (text, _)) =>
          val end = dom.document.createRange()
          end.setStart(text, text.length)
          end.collapse(true)
          if end.compareBoundaryPoints(dom.Range.START_TO_START, at) <= 0 then sum + text.length
          else sum
        }

  private def starts: Vector[Int] = pieces.scanLeft(0)(_ + _.length)

object TabbedRun:

  /** Shows each tab of a run in an element of its own. */
  val shape: RunShape = new RunShape:
    def splits(value: String): Boolean = value.contains('\t')
    def body(value: String): RunBody   = new TabbedRun(value)

  /** The tabs of a run, in order, when they are shown one by one. */
  def tabsOf(run: TextRunElement): Vector[RunTab] =
    run.runBody.collect { case body: TabbedRun => body.tabs }.getOrElse(Vector.empty)

  /** One piece of the run: text between tabs, or one tab. */
  private final class Piece private (val text: TextComponent, val tab: Option[RunTab]):
    def component: AbstractComponent = tab.getOrElse(text)
    def length: Int                  = if tab.isDefined then 1 else text.getText.length
    def host: Option[HostNode]       = text.physicalHosts.headOption

  private object Piece:
    def of(part: String): Piece =
      if part == "\t" then
        val tab = new RunTab()
        new Piece(tab.character, Some(tab))
      else new Piece(new TextComponent(part), None)

  /** A text cut at its tabs: each tab alone, the text between them, no empty piece. */
  private[document] def cut(value: String): Vector[String] =
    val out  = Vector.newBuilder[String]
    val text = new StringBuilder
    value.foreach { char =>
      if char == '\t' then
        if text.nonEmpty then out += text.result()
        text.clear()
        out += "\t"
      else text += char
    }
    if text.nonEmpty then out += text.result()
    out.result()
