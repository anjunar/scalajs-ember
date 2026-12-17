package ember.editor.fxdocumentcontrol

import ember.editor.actions.{EditorAddition, EditorParts}
import ember.editor.core.*
import ember.editor.fxtoolbar.{FxFormDialog, FxFormDialogs}
import ember.editor.image.ImageNode
import ember.editor.input.KeyChord
import ember.editor.toolbar.{DialogForm, ToolbarGroup}
import javafx.event.EventHandler
import javafx.scene.control as jfxc
import javafx.scene.{Node, Parent}
import javafx.scene.input.{KeyCode, KeyEvent, MouseEvent}

import scala.jdk.CollectionConverters.*

/** An addition that brings the editor's command surface, such as a ribbon (docs/RIBBON-PLAN.md,
  * 16.1; D-RB2). With one among its additions an [[FxDocumentEditor]] mounts its chrome where the
  * toolbar would be, and no toolbar; of two the last one counts. The twin in the browser is
  * `EditorChromeAddition`.
  */
trait FxEditorChromeAddition extends EditorAddition:

  /** Makes the chrome. Called once, when the editor is mounted: the chrome stays over a switch
    * between pages and the continuous view.
    */
  def chrome(host: FxEditorChromeHost): FxEditorChrome

/** The command surface in place of the toolbar, as its editor drives it. */
trait FxEditorChrome:

  /** What stands above the document. */
  def node: Node

  /** Reads the commands' states again: after a change the session does not tell of, such as the
    * mode or the view.
    */
  def refresh(): Unit

  /** Opens the dialog of an item by its id, as its button does: for a key such as Ctrl+F. Refused
    * while the item is not enabled.
    */
  def showDialog(id: String): Either[EditorError, Unit]

  /** Puts the focus into the chrome, for the walk through the editor's regions. */
  def focus(): Unit

  /** Takes the chrome away. */
  def dispose(): Unit

/** What an [[FxDocumentEditor]] hands its chrome (docs/RIBBON-PLAN.md, 16.1). */
final class FxEditorChromeHost private[fxdocumentcontrol] (
    val editor: FxDocumentEditor,
    available: () => Boolean,
    panes: () => Vector[Node]
):

  /** The toolbar's groups as the editor builds them: the actions', then the additions'. */
  def groups: Vector[ToolbarGroup] = editor.groups

  /** The additions the editor uses: those about pages only where it has pages. */
  def additions: Vector[EditorAddition] = editor.options.additionsInUse

  /** What the items of a ribbon are made from. */
  lazy val parts: EditorParts =
    val profile = editor.options.profileInUse
    new EditorParts(
      editor.session,
      editor.actions,
      editor.options.text,
      available,
      editor.shell,
      profile.links,
      profile.media
    )

  private val dialogs = new FxFormDialogs(
    editor,
    () =>
      editor.refreshCommands()
      if !editor.session.isDisposed then editor.focus()
  )

  /** Shows a form's dialog; one that is open closes first. The focus goes back to the document when
    * it closes.
    */
  def openForm(form: DialogForm): Unit = dialogs.open(form): Unit

  /** The open dialog, if one is open. */
  def openDialog: Option[FxFormDialog] = dialogs.current

  /** Whether the focus is in the document. */
  def documentFocused: Boolean = editor.hasFocus

  /** Puts the focus into the document. */
  def focusDocument(): Unit = editor.focus()

  /** Shows why a command was refused, in the editor's status line. */
  def report(error: EditorError): Unit = editor.shell.report(error)

  /** Does what a chord does in the document; answers whether it did anything. A chrome with the
    * focus hands the keys over that it does not use itself (9.3).
    */
  def press(chord: KeyChord): Boolean =
    editor.editor != null && editor.editor.input.press(chord)

  /** Calls `listener` with every key event in the editor, before the document or the chrome gets
    * it: for the keys that reach a chrome from wherever the focus is (9.2).
    */
  def onKey(listener: KeyEvent => Unit): Subscription =
    val keys: EventHandler[KeyEvent] = event => listener(event)
    val root                         = editor.node
    root.addEventFilter(KeyEvent.ANY, keys)
    Subscription(() => root.removeEventFilter(KeyEvent.ANY, keys))

  /** Calls `listener` with every press of a mouse button in the editor, before anything gets it. */
  def onPress(listener: MouseEvent => Unit): Subscription =
    val presses: EventHandler[MouseEvent] = event => listener(event)
    val root                              = editor.node
    root.addEventFilter(MouseEvent.MOUSE_PRESSED, presses)
    Subscription(() => root.removeEventFilter(MouseEvent.MOUSE_PRESSED, presses))

  /** Makes a click on a picture select it, as Word does, so that the commands for pictures can be
    * reached with the pointer: by itself a press puts the caret beside it (F-RB4).
    */
  def selectPictures(): Subscription = editor.onClick { event =>
    if !event.isShiftDown then
      for
        id <- editor.editor.view.positions.atomAt(event.getX, event.getY)
        if editor.session.document.node(id).exists(_.isInstanceOf[ImageNode])
      do editor.session.update(_.select(NodeSelection(Set(id))): Unit): Unit
  }

  /** Calls `listener` after a double click in the document: a picture's tab opens with it (6.2). */
  def onActivate(listener: () => Unit): Subscription =
    editor.onClick(event => if event.getClickCount == 2 then listener())

  /** Makes `F6` and `Shift+F6`, and the browser's `Ctrl+F6` and `Ctrl+Shift+F6`, walk the editor's
    * regions while the focus is in one of them (9.4): the document, the chrome, the open panes, the
    * status bar.
    */
  def walkRegions(chrome: FxEditorChrome): Subscription =
    val root = editor.node

    def within(region: Node, node: Node): Boolean =
      Iterator.iterate(node)(_.getParent).takeWhile(_ != null).exists(_ eq region)

    // What takes the focus: the status bar's controls leave it alone under the pointer, so they are
    // no Tab stops, and take it all the same.
    def takesFocus(node: Node): Boolean = node match
      case _: jfxc.ButtonBase | _: jfxc.Slider => true
      case other                               => other.isFocusTraversable

    def targets(region: Node): Vector[Node] =
      if !region.isVisible || region.isDisabled then Vector.empty
      else if takesFocus(region) then Vector(region)
      else
        region match
          case parent: Parent => parent.getChildrenUnmodifiable.asScala.toVector.flatMap(targets)
          case _              => Vector.empty

    def status: Node = editor.statusBarComponent.node

    def regions: Vector[(Node, () => Unit)] =
      Vector[(Node, () => Unit)](
        editor.editor.node -> (() => editor.focus()),
        chrome.node        -> (() => chrome.focus())
      ) ++ (panes() :+ status).flatMap(region =>
        targets(region).headOption.map(target => region -> (() => target.requestFocus()))
      )

    val keys: EventHandler[KeyEvent] = event =>
      event.getTarget match
        case node: Node if event.getCode == KeyCode.F6 && !event.isAltDown && !event.isMetaDown =>
          val known = regions
          val at    = known.indexWhere((region, _) => within(region, node))
          if at >= 0 then
            event.consume()
            val step = if event.isShiftDown then known.size - 1 else 1
            known((at + step) % known.size)._2()
        // The status bar as one who came with the keyboard needs it: the arrows go along its controls
        // unless a slider has them, Escape goes back.
        case node: Node if within(status, node) && !event.isAltDown && !event.isControlDown =>
          val controls          = targets(status)
          def go(by: Int): Unit =
            val at = controls.indexWhere(_ eq node) + by
            event.consume()
            controls.lift(at).foreach(_.requestFocus())
          event.getCode match
            case KeyCode.ESCAPE =>
              event.consume()
              editor.focus()
            case KeyCode.RIGHT if !node.isInstanceOf[jfxc.Slider] => go(1)
            case KeyCode.LEFT if !node.isInstanceOf[jfxc.Slider]  => go(-1)
            case KeyCode.TAB if event.isShiftDown                 => go(-1)
            case KeyCode.TAB                                      => go(1)
            case _                                                => ()
        case _ => ()
    root.addEventFilter(KeyEvent.KEY_PRESSED, keys)
    Subscription(() => root.removeEventFilter(KeyEvent.KEY_PRESSED, keys))

  private[fxdocumentcontrol] def dispose(): Unit = dialogs.close()
