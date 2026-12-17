package ember.editor.documentcontrol

import ember.editor.actions.{EditorAddition, EditorParts}
import ember.editor.browser.{SelectionPort, Shortcut}
import ember.editor.core.*
import ember.editor.input.{KeyChord, WriteIntent}
import ember.editor.toolbar.ToolbarGroup
import org.scalajs.dom

import scala.scalajs.js

/** An addition that brings the editor's command surface, such as a ribbon (docs/RIBBON-PLAN.md,
  * 16.1; D-RB2). With one among its additions a [[DocumentEditor]] mounts its chrome where the
  * toolbar would be, and no toolbar; of two the last one counts. The twin on JavaFX is
  * `FxEditorChromeAddition`.
  */
trait EditorChromeAddition extends EditorAddition:

  /** Draws the chrome into `host.element`. Called once, when the editor is mounted: the chrome
    * stays over a switch between pages and the continuous surface.
    */
  def chrome(host: EditorChromeHost): EditorChrome

/** The command surface in place of the toolbar, as its editor drives it. */
trait EditorChrome:

  /** Reads the commands' states again: after a change the session does not tell of, such as the
    * mode or the view.
    */
  def refresh(): Unit

  /** Opens the dialog of an item by its id, as its button does: for a key such as Ctrl+F. Refused
    * while the item is not enabled.
    */
  def showDialog(id: String): Either[EditorError, Unit]

  /** Shows a message: why a command was refused; none with an empty one. */
  def announce(message: String): Unit

  /** Puts the focus into the chrome, for the walk through the editor's regions. */
  def focus(): Unit

  /** Takes the chrome away. */
  def dispose(): Unit

/** What a [[DocumentEditor]] hands its chrome (docs/RIBBON-PLAN.md, 16.1). */
final class EditorChromeHost private[documentcontrol] (
    val editor: DocumentEditor,
    /** Where the chrome goes: the element the toolbar would be in, first in the editor's. */
    val element: dom.html.Element,
    container: dom.Element,
    surface: dom.Element,
    status: dom.Element,
    available: () => Boolean
):

  /** The toolbar's groups as the editor builds them: the actions', then the additions'. */
  def groups: Vector[ToolbarGroup] = editor.groups

  /** The additions the editor uses: those about pages only where it has pages. */
  def additions: Vector[EditorAddition] = editor.options.additionsInUse

  /** What the items of a ribbon are made from. */
  lazy val parts: EditorParts = new EditorParts(
    editor.session,
    editor.actions,
    editor.options.text,
    available,
    editor.shell,
    editor.profileInUse.links,
    editor.profileInUse.media
  )

  /** The selection between the session and the browser, over the view the editor shows now. */
  def selection: SelectionPort = editor.selection

  /** Whether the focus is in the document. */
  def documentFocused: Boolean = selection.scope.focusWithin

  /** Puts the focus into the document, at the selection the session holds. */
  def focusDocument(): Unit =
    if !editor.session.isDisposed then
      selection.scope.focus()
      selection.write(editor.session.selection, WriteIntent.Explicit): Unit

  /** Does what a chord does in the document; answers whether it did anything. A chrome with the
    * focus hands the keys over that it does not use itself (9.3).
    */
  def press(chord: KeyChord): Boolean = editor.input.press(Shortcut.fromChord(chord))

  /** Whether the keyboard is a Mac's, for how shortcuts are written. */
  def mac: Boolean = editor.keyboardIsMac

  /** Makes `Ctrl+F6` and `Ctrl+Shift+F6` walk the editor's regions while the focus is in one of
    * them (9.4): the document, the chrome, the open panes, the status bar. `F6` alone is the
    * browser's.
    */
  def walkRegions(chrome: EditorChrome): Subscription =
    val walk = new EditorRegions(
      container,
      surface,
      () => focusDocument(),
      Vector(element -> (() => chrome.focus())),
      status
    )
    Subscription(() => walk.dispose())

/** The walk through an editor's regions. The panes are what additions put into the editor's
  * element, such as the reviewing pane.
  */
private[documentcontrol] final class EditorRegions(
    container: dom.Element,
    surface: dom.Element,
    focusDocument: () => Unit,
    chrome: Vector[(dom.Element, () => Unit)],
    status: dom.Element
):

  private val Focusable =
    "button, [href], input, select, textarea, [tabindex]:not([tabindex=\"-1\"])"

  private def reachable(element: dom.Element): Boolean =
    element.asInstanceOf[js.Dynamic].getClientRects().length.asInstanceOf[Int] > 0 &&
      !element.hasAttribute("disabled")

  private def first(region: dom.Element): Option[dom.html.Element] =
    region
      .querySelectorAll(Focusable)
      .toVector
      .collectFirst { case element: dom.html.Element if reachable(element) => element }

  private def regions: Vector[(dom.Element, () => Unit)] =
    val own   = chrome.map(_._1) :+ surface :+ status
    val panes = container.children.toVector.filter(child => !own.contains(child))
    (surface -> focusDocument) +: (chrome ++ (panes :+ status).flatMap(region =>
      first(region).map(target => region -> (() => target.focus()))
    ))

  private val keys: js.Function1[dom.KeyboardEvent, Unit] = event =>
    if event.key == "F6" && event.ctrlKey && !event.altKey && !event.metaKey then
      val known = regions
      val at    = event.target match
        case node: dom.Node => known.indexWhere(_._1.contains(node))
        case _              => -1
      if at >= 0 then
        event.preventDefault()
        event.stopPropagation()
        val step = if event.shiftKey then known.size - 1 else 1
        known((at + step) % known.size)._2()

  container.addEventListener("keydown", keys)

  def dispose(): Unit = container.removeEventListener("keydown", keys)
