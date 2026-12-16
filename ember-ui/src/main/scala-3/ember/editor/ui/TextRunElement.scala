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
  * ==Shapes==
  *
  * A profile can install a [[RunShape]] ([[setShape]]) for text that one text node does not show as
  * it wants, as the Word profile shows each tab in an element of its own (docs/WORD-LEVEL-PLAN.md,
  * 5.6). Text the shape splits goes to a [[RunBody]] of the shape, which may hold several text
  * nodes; [[textHosts]] names them with the offset each starts at. Any other text stays in the one
  * text node.
  *
  * ==Pieces==
  *
  * The page view shows a run that crosses a page edge in two elements, a piece on each page, each
  * with a range of the run's text (docs/WORD-LEVEL-PLAN.md, C-WL10). Such an element gets its range
  * by [[showRange]]; from then on [[setText]] and [[spliceText]] only remember the run's text, and
  * the next [[showRange]] writes the range of it with the smallest change, so that a text node the
  * browser has typed into is not written again.
  */
final class TextRunElement(tagName: String) extends SemanticElement(tagName):

  private var content                          = new TextComponent()
  private var tags                             = Vector.empty[String]
  private var chain: Vector[AbstractComponent] = Vector.empty
  private var shape: Option[RunShape]          = None
  // Text the shape splits, held by the shape's body; `content` is not mounted then.
  private var body: Option[RunBody] = None

  // The run's whole text, as last given, and the range of it a piece shows.
  private var whole                     = ""
  private var range: Option[(Int, Int)] = None

  override def compose(): Unit =
    super.compose()
    mountChain()

  def setText(value: String): Unit =
    whole = value
    if range.isEmpty then write(value)

  private def write(value: String): Unit =
    ensureTextHost()
    body match
      case None       => if splits(value) then restructure(value) else content.setText(value)
      case Some(held) => if !held.setText(value) then restructure(value)

  /** The run's whole text, as last given, of which a piece shows a range. */
  def runText: String = whole

  /** The range of the run's text this element shows: `None` for all of it. */
  def shownRange: Option[(Int, Int)] = range

  /** Makes this element a piece of its run, showing `[from, to)` of the run's text, and writes that
    * with the smallest change: the characters the text node shows already, typed by the browser or
    * shown before, are not written again (C-WL10).
    */
  def showRange(from: Int, to: Int): Unit =
    val end   = to.max(0).min(whole.length)
    val start = from.max(0).min(end)
    range = Some((start, end))
    val wanted  = whole.substring(start, end)
    val current = text
    if current != wanted then
      val limit  = math.min(current.length, wanted.length)
      var prefix = 0
      while prefix < limit && current.charAt(prefix) == wanted.charAt(prefix) do prefix += 1
      var suffix = 0
      while suffix < limit - prefix &&
        current.charAt(current.length - 1 - suffix) == wanted.charAt(wanted.length - 1 - suffix)
      do suffix += 1
      splice(
        prefix,
        current.length - prefix - suffix,
        wanted.substring(prefix, wanted.length - suffix)
      )

  /** Installs how the run holds text that one text node does not show as the profile wants it;
    * `None` keeps all of it in the one text node.
    */
  def setShape(next: Option[RunShape]): Unit =
    if next != shape then
      val carried = text
      shape = next
      if splits(carried) || body.isDefined then restructure(carried)

  def runShape: Option[RunShape] = shape

  /** The body that holds the run's text, while its shape splits it. */
  def runBody: Option[RunBody] = body

  /** The run's DOM text nodes, once mounted, each with the offset in the run's text it starts at:
    * the one text node, or those of its body.
    */
  def textHosts: Vector[(HostNode, Int)] = body match
    case None       => textHost.toVector.map(_ -> 0)
    case Some(held) => held.hosts.flatMap((host, start) => host.map(_ -> start))

  private def splits(value: String): Boolean = shape.exists(_.splits(value))

  /** The DOM text node of this run, once mounted.
    *
    * The `SelectionPort` needs exactly this node: a `Point.Text` offset is a UTF-16 offset into it
    * (§11). Finding it from the outside by descending [[markTags]] levels would be a second
    * description of a structure this component already holds -- and the two would part ways the
    * first time a mark renders as something other than one element.
    *
    * A run whose body holds its text has several ([[textHosts]]); this is the first of them.
    */
  def textHost: Option[HostNode] = body match
    case None       => content.physicalHosts.headOption
    case Some(held) => held.hosts.headOption.flatMap(_._1)

  def spliceText(start: Int, deleteCount: Int, inserted: String): Unit =
    range match
      case Some(_) => whole = whole.take(start) + inserted + whole.drop(start + deleteCount)
      case None    =>
        splice(start, deleteCount, inserted)
        whole = text

  // A splice of the text this element shows.
  private def splice(start: Int, deleteCount: Int, inserted: String): Unit =
    ensureTextHost()
    body match
      case None if !splits(inserted) => content.spliceText(start, deleteCount, inserted)
      case Some(held) if held.spliceText(start, deleteCount, inserted) => ()
      case _ => write(text.take(start) + inserted + text.drop(start + deleteCount))

  /** Native tooling can replace an identical Text node before the observer runs. Rebuild through UI
    * before writing; never mutate the detached former host. SSR has no DOM host and needs no
    * attachment check.
    */
  private def ensureTextHost(): Unit =
    if isBound then
      DomNodes.option(host).foreach { wrapper =>
        val owned = body.fold(Vector(textHost))(_.hosts.map(_._1))
        if owned.exists(node => !node.flatMap(DomNodes.option).exists(wrapper.contains)) then
          reset(text)
      }

  def text: String = body.fold(content.getText)(_.text)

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
    whole = value
    reset(
      range.fold(value)((from, to) => value.substring(from.min(value.length), to.min(value.length)))
    )

  // Rebuilds the DOM of the text this element shows.
  private def reset(shown: String): Unit =
    if isBound then
      unmountChain()
      host.clearChildren()
      fill(shown)
      mountChain()
    else fill(shown)

  // New components for `value`: one text, or a body of the shape.
  private def fill(value: String): Unit =
    if splits(value) then
      content = new TextComponent()
      body = shape.map(_.body(value))
    else
      body = None
      content = new TextComponent(value)

  // From one text node to a body or back, or to a body of another build: new components.
  private def restructure(value: String): Unit =
    if isBound then
      unmountChain()
      fill(value)
      mountChain()
    else fill(value)

  private def build(): Vector[AbstractComponent] =
    val inner: Vector[AbstractComponent] = body.fold(Vector(content))(_.components)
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
