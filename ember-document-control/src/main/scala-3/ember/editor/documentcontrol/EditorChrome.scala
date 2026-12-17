package ember.editor.documentcontrol

import com.anjunar.scalaee.ui.browser.{DomNodes, UiBrowser}
import com.anjunar.scalaee.ui.component.Runtime
import ember.editor.actions.{EditorAddition, EditorParts}
import ember.editor.browser.{SelectionPort, Shortcut}
import ember.editor.core.*
import ember.editor.decoration.*
import ember.editor.image.ImageNode
import ember.editor.input.{KeyChord, WriteIntent}
import ember.editor.toolbar.{DialogForm, FormDialog, ToolbarGroup}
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

  // The dialogs' place, beside the chrome and not in it: their fields are no part of it.
  private var dialogs = Option.empty[dom.Element]
  private var opened  = Option.empty[FormDialog]

  /** The open dialog, if one is open. */
  def openDialog: Option[FormDialog] = opened

  /** Shows a form's dialog; one that is open closes first. Closed, it gives the focus back to the
    * document, or to what had it.
    */
  def openForm(form: DialogForm): Unit =
    closeForm()
    val place = dialogs.getOrElse {
      val made = element.ownerDocument.createElement("div")
      element.appendChild(made)
      dialogs = Some(made)
      made
    }
    val inDocument = documentFocused
    val previous   = Option(element.ownerDocument.asInstanceOf[dom.HTMLDocument].activeElement)
      .collect { case before: dom.html.Element => before }
    lazy val dialog: FormDialog = new FormDialog(
      form,
      () =>
        if opened.contains(dialog) then opened = None
        DomNodes.option(dialog.host).foreach(_.asInstanceOf[js.Dynamic].close())
        Runtime.unmount(dialog)
        if !editor.session.isDisposed then
          editor.refreshCommands()
          if inDocument || !previous.exists(before => before.isConnected && !isBody(before)) then
            focusDocument()
          else previous.foreach(_.focus())
    )
    UiBrowser.render(place)(dialog): Unit
    opened = Some(dialog)
    dialog.show()

  private def isBody(element: dom.Element): Boolean =
    element eq element.ownerDocument.asInstanceOf[dom.HTMLDocument].body

  private[documentcontrol] def closeForm(): Unit =
    opened.foreach { dialog =>
      opened = None
      DomNodes.option(dialog.host).foreach(_.asInstanceOf[js.Dynamic].close())
      Runtime.unmount(dialog)
    }

  /** Calls `listener` with every key pressed in the editor, before the document or the chrome gets
    * it: for the keys that reach a chrome from wherever the focus is (9.2).
    */
  def onKey(listener: js.Function1[dom.KeyboardEvent, Unit]): Subscription =
    container.addEventListener("keydown", listener, true)
    Subscription(() => container.removeEventListener("keydown", listener, true))

  /** Makes a click on a picture select it, as Word does, so that the commands for pictures can be
    * reached with the pointer: the engines leave the caret where it was (F-RB4).
    */
  def selectPictures(): Subscription =
    val clicked: js.Function1[dom.MouseEvent, Unit] = event =>
      if event.button == 0 && !event.shiftKey && !editor.session.isDisposed then
        pictureAt(event.target).foreach { picture =>
          editor.session.update(_.setSelection(Some(NodeSelection(Set(picture.id)))): Unit): Unit
          focusDocument()
        }
    surface.addEventListener("click", clicked)
    Subscription(() => surface.removeEventListener("click", clicked))

  private def pictureAt(target: dom.EventTarget): Option[ImageNode] = target match
    case image: dom.html.Image =>
      Option(image.closest("[data-ember-node]"))
        .flatMap(host => editor.session.document.node(NodeId(host.getAttribute("data-ember-node"))))
        .collect { case picture: ImageNode => picture }
    case _ => None

  /** Calls `listener` after a double click in the document: a picture's tab opens with it (6.2). */
  def onActivate(listener: () => Unit): Subscription =
    val clicked: js.Function1[dom.Event, Unit] = _ =>
      if !editor.session.isDisposed then
        selection.importPendingNative()
        listener()
    surface.addEventListener("dblclick", clicked)
    Subscription(() => surface.removeEventListener("dblclick", clicked))

  /** Shows what is selected in the document in a quiet colour while a text field of the chrome or
    * of its dialogs has the focus: a page has one selection only, the field's then, and one would
    * not see what a command is about (9.1). JavaFX draws the document's selection whatever has the
    * focus.
    */
  def keepSelectionShown(): Subscription =
    val painted      = new ManualDecorations()
    val layer        = editor.decorations.add(painted)
    var away         = false
    def draw(): Unit = painted.set(
      if away then EditorChromeHost.selected(editor.session.state) else DecorationSet.empty
    )
    def went(target: dom.EventTarget): Unit =
      val now = target match
        case field: dom.Element =>
          container.contains(field) && !surface.contains(field) &&
          Set("INPUT", "TEXTAREA", "SELECT")(field.tagName)
        case _ => false
      if now != away then
        away = now
        draw()
    val came: js.Function1[dom.FocusEvent, Unit] = event => went(event.target)
    val left: js.Function1[dom.FocusEvent, Unit] = event => went(event.relatedTarget)
    container.addEventListener("focusin", came)
    container.addEventListener("focusout", left)
    val commits = editor.session.onCommit(_ => if away then draw())
    Subscription { () =>
      container.removeEventListener("focusin", came)
      container.removeEventListener("focusout", left)
      commits.dispose()
      layer.dispose()
    }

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

private[documentcontrol] object EditorChromeHost:

  private val Away =
    DecorationStyle("ember-selection-away", background = Some(DecorationColor(128, 128, 128, 0.3)))

  /** The selected text as one decoration, from its first run to its last; none for a caret. */
  def selected(state: EditorState): DecorationSet =
    val document = state.document
    state.selection match
      case Some(range: RangeSelection) if !range.isCollapsed =>
        val (start, end) = range.ordered(document)
        // A point between nodes stands for the text nearest to it inside the range.
        lazy val texts = document.inDocumentOrder.collect {
          case text: TextNode
              if document.comparePoints(start, Point.textBefore(text.id, 0)) <= 0 &&
                document.comparePoints(Point.textBefore(text.id, text.text.length), end) <= 0 =>
            text
        }.toVector
        val from = start match
          case point: Point.Text => Some(point.node -> point.utf16Offset)
          case _                 => texts.headOption.map(_.id -> 0)
        val to = end match
          case point: Point.Text => Some(point.node -> point.utf16Offset)
          case _                 => texts.lastOption.map(text => text.id -> text.text.length)
        (from, to) match
          case (Some((first, at)), Some((last, until))) if first != last || at < until =>
            DecorationSet.of(first, Vector(Decoration.inline(first, at, last, until, Away)))
          case _ => DecorationSet.empty
      case _ => DecorationSet.empty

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
