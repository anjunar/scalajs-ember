package ember.editor.ui

import ember.editor.core.*
import ember.editor.html.*
import com.anjunar.scalaee.ui.component.{AbstractComponent, Runtime}
import com.anjunar.scalaee.ui.html.TextComponent
import com.anjunar.scalaee.ui.browser.{DomNodes, HostElement}
import com.anjunar.scalaee.ui.component.HostNode

/** Ein Textlauf mit stabilem Wrapper (§15.1).
  *
  * Das Textkind ueberlebt jede Textaenderung: [[spliceText]] reicht bis zu
  * `CharacterData.replaceData` durch, und ein neuer Textknoten naehme Caret und Selection mit ins
  * Grab. Das ist der Unterschied, um den es §15.1 bei langen Absaetzen geht.
  *
  * Genau eine Aenderung tauscht es doch aus, und §15.1 erlaubt sie ausdruecklich: ein Wechsel der
  * Markierungen ([[setMarkTags]]). Dort steht, warum es nicht anders geht.
  *
  * ==Tabs one by one==
  *
  * A run that [[setTabbed]] asks for it shows each tab in an element of its own ([[RunTab]]), so
  * that a view can give each its own width (docs/WORD-LEVEL-PLAN.md, 5.6): then the run holds
  * several text nodes, the pieces between the tabs and the tab in each [[RunTab]]. [[textHosts]]
  * names them with the offset each starts at. A run without a tab keeps its one text node.
  */
final class TextRunElement(tagName: String) extends SemanticElement(tagName):

  private var content                          = new TextComponent()
  private var tags                             = Vector.empty[String]
  private var chain: Vector[AbstractComponent] = Vector.empty
  private var tabbed                           = false
  // With tabs shown one by one and a tab in the text: the pieces in order, and `content` is not
  // mounted. Empty otherwise.
  private var pieces: Vector[TextRunElement.Piece] = Vector.empty

  override def compose(): Unit =
    super.compose()
    mountChain()

  def setText(value: String): Unit =
    ensureTextHost()
    if pieces.isEmpty && !splits(value) then content.setText(value)
    else
      val next = TextRunElement.cut(value)
      if pieces.nonEmpty && next.map(_ == "\t") == pieces.map(_.tab.isDefined) then
        pieces
          .zip(next)
          .foreach((piece, part) => if piece.tab.isEmpty then piece.text.setText(part))
      else restructure(value)

  /** Shows each tab of the run in an element of its own, or all of them in its one text node. */
  def setTabbed(on: Boolean): Unit =
    if on != tabbed then
      val carried = text
      tabbed = on
      if splits(carried) || pieces.nonEmpty then restructure(carried)

  def isTabbed: Boolean = tabbed

  /** The tabs of the run, in order, when they are shown one by one. */
  def tabs: Vector[RunTab] = pieces.flatMap(_.tab)

  /** The run's DOM text nodes, once mounted, each with the offset in the run's text it starts at:
    * the one text node, or the pieces and tabs of a run whose tabs are shown one by one.
    */
  def textHosts: Vector[(HostNode, Int)] =
    if pieces.isEmpty then textHost.toVector.map(_ -> 0)
    else
      val starts = pieces.scanLeft(0)(_ + _.length)
      pieces.zip(starts).flatMap((piece, start) => piece.host.map(_ -> start))

  private def splits(value: String): Boolean = tabbed && value.contains('\t')

  /** The DOM text node of this run, once mounted.
    *
    * The `SelectionPort` needs exactly this node: a `Point.Text` offset is a UTF-16 offset into it
    * (§11). Finding it from the outside by descending [[markTags]] levels would be a second
    * description of a structure this component already holds -- and the two would part ways the
    * first time a mark renders as something other than one element.
    *
    * A run whose tabs are shown one by one has several ([[textHosts]]); this is the first of them.
    */
  def textHost: Option[HostNode] =
    if pieces.isEmpty then content.physicalHosts.headOption else pieces.head.host

  def spliceText(start: Int, deleteCount: Int, inserted: String): Unit =
    ensureTextHost()
    if pieces.isEmpty && !splits(inserted) then content.spliceText(start, deleteCount, inserted)
    else
      val starts = pieces.scanLeft(0)(_ + _.length)
      // Within one piece of text, and it keeps a character: in place, as a run without tabs.
      val inPlace = pieces.zip(starts).find { (piece, from) =>
        piece.tab.isEmpty && start >= from && start + deleteCount <= from + piece.length &&
        piece.length - deleteCount + inserted.length > 0
      }
      inPlace match
        case Some((piece, from)) if !inserted.contains('\t') =>
          piece.text.spliceText(start - from, deleteCount, inserted)
        case _ =>
          setText(text.take(start) + inserted + text.drop(start + deleteCount))

  /** Native tooling can replace an identical Text node before the observer runs. Rebuild through UI
    * before writing; never mutate the detached former host. SSR has no DOM host and needs no
    * attachment check.
    */
  private def ensureTextHost(): Unit =
    if isBound then
      DomNodes.option(host).foreach { wrapper =>
        val owned = if pieces.isEmpty then Vector(textHost) else pieces.map(_.host)
        if owned.exists(node => !node.flatMap(DomNodes.option).exists(wrapper.contains)) then
          resetText(text)
      }

  def text: String =
    if pieces.isEmpty then content.getText else pieces.map(_.text.getText).mkString

  def markTags: Vector[String] = tags

  /** Replaces the inner semantic tags.
    *
    * §15.1 allows this and names its price in the same sentence: "Mark-Aenderungen koennen
    * semantische Innentags ersetzen und benoetigen Selection-Restoration." The text node inside
    * really is a new one afterwards -- there is no way to turn `<em>` into `<strong>` in place --
    * so a caret standing in it has to be put back. That restoration is the `SelectionPort`'s job
    * (P21); until it exists, this is the one operation in the projection that does not preserve a
    * caret, and it is the only one §15.1 permits not to.
    *
    * The wrapper itself survives. That is the point of having one: the node ID stays on an element
    * that formatting does not touch.
    */
  def setMarkTags(next: Vector[String]): Unit =
    if next != tags then
      tags = next
      if isBound then rebuild()

  /** Rebuilds this run's DOM from a known-good value.
    *
    * §15.4's sanctioned repair: "laesst UI diesen Bereich aus dem gueltigen State neu aufbauen." It
    * exists because a browser can leave more in the wrapper than the one text node the projection
    * owns -- Firefox splits a run into three when an astral character is inserted natively, and a
    * splice afterwards would write into one of them while the others stand.
    *
    * Unlike [[setMarkTags]] this also clears what the projection did not put there. That is the
    * point: the wrapper is the boundary of what this component owns, and after a repair it holds
    * exactly what the document says.
    */
  def resetText(value: String): Unit =
    if isBound then
      unmountChain()
      host.clearChildren()
      fill(value)
      mountChain()
    else fill(value)

  // New components for `value`: one text, or the pieces between its tabs.
  private def fill(value: String): Unit =
    if splits(value) then
      content = new TextComponent()
      pieces = TextRunElement.cut(value).map(TextRunElement.Piece.of)
    else
      pieces = Vector.empty
      content = new TextComponent(value)

  // From one text node to pieces or back, or to pieces of another order: new components.
  private def restructure(value: String): Unit =
    if isBound then
      unmountChain()
      fill(value)
      mountChain()
    else fill(value)

  private def build(): Vector[AbstractComponent] =
    val inner: Vector[AbstractComponent] =
      if pieces.isEmpty then Vector(content) else pieces.map(_.component)
    tags.foldRight(inner)((tag, within) => Vector(new MarkElement(tag, within)))

  private def mountChain(): Unit =
    chain = build().map(Runtime.mount(_, this))

  private def unmountChain(): Unit =
    chain.foreach(Runtime.unmount)
    chain = Vector.empty

  private def rebuild(): Unit =
    val carried = text
    unmountChain()
    fill(carried)
    mountChain()

object TextRunElement:

  /** One piece of a run whose tabs are shown one by one: text between tabs, or one tab. */
  private[ui] final class Piece private (val text: TextComponent, val tab: Option[RunTab]):
    def component: AbstractComponent = tab.getOrElse(text)
    def length: Int                  = if tab.isDefined then 1 else text.getText.length
    def host: Option[HostNode]       = text.physicalHosts.headOption

  private[ui] object Piece:
    def of(part: String): Piece =
      if part == "\t" then
        val tab = new RunTab()
        new Piece(tab.character, Some(tab))
      else new Piece(new TextComponent(part), None)

  /** A text cut at its tabs: each tab alone, the text between them, no empty piece. */
  private[ui] def cut(value: String): Vector[String] =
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
