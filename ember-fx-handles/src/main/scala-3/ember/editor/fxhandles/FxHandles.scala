package ember.editor.fxhandles

import ember.editor.actions.{EditorParts, ShellActions}
import ember.editor.core.*
import ember.editor.fx.FxDocumentView
import ember.editor.fxdocumentcontrol.{FxDocumentEditorView, FxDocumentViewAddition}
import ember.editor.fxinput.FxKeyChords
import ember.editor.fxpage.FxPageColumn
import ember.editor.handles.*
import ember.editor.table.Tables
import ember.editor.toolbar.ToolbarItem
import javafx.event.{Event, EventHandler, EventType}
import javafx.geometry.Point2D
import javafx.scene.{Cursor, Group, Node}
import javafx.scene.input.{ContextMenuEvent, KeyCode, KeyEvent, MouseEvent}
import javafx.scene.paint.Color
import javafx.scene.shape.{LineTo, MoveTo, PathElement}

/** The handles of pictures and tables in the JavaFX document editor (docs/WORD-LEVEL-PLAN.md,
  * appendix X; WL11), the twin of `BrowserHandles`: a selected picture's frame with eight handles
  * and a rotate handle, its crop mode, dragging a floating picture over the pages, a table's move,
  * resize, row height and insert handles, and the context menus of both, behind [[FxMenuHost]].
  *
  * An application names it among the editor's additions (`FxDocumentEditorOptions.additions`),
  * beside the page module's: its commands come with it as a toolbar group ([[HandleAddition]]). The
  * handles are drawn in the view's overlay, which takes no pointer; the layer's own event filters
  * on the view's content find them under the pointer, before the editor's input and the page view
  * see a press.
  */
class FxHandles(menus: FxMenuHost = FxMenuHost.native)
    extends HandleAddition
    with FxDocumentViewAddition:

  def attach(shown: FxDocumentEditorView): Subscription =
    val layer = new FxHandleLayer(shown, menus)
    Subscription(() => layer.dispose())

object FxHandles:

  /** The key under which a context menu of [[FxMenuHost.native]] keeps its name in its properties.
    */
  val MenuLabel: String = "ember.menu.label"

  /** The colour the handles are drawn in. */
  val Accent: Color = Color.web("#2b579a")

  /** A handle's size, in the document's pixels. */
  val Size: Double = 9

  /** The resize cursor of each of eight directions, up first, clockwise. */
  val cursors: Vector[Cursor] = Vector(
    Cursor.N_RESIZE,
    Cursor.NE_RESIZE,
    Cursor.E_RESIZE,
    Cursor.SE_RESIZE,
    Cursor.S_RESIZE,
    Cursor.SW_RESIZE,
    Cursor.W_RESIZE,
    Cursor.NW_RESIZE
  )

/** The layer of one view: shared by the picture's handles and the table's. */
private[fxhandles] final class FxHandleLayer(val shown: FxDocumentEditorView, menus: FxMenuHost):

  val editor                 = shown.editor
  val session: EditorSession = editor.session
  val view: FxDocumentView   = shown.view
  val content: Node          = view.content
  val state: HandleState     = HandleState.of(session)
  val pictures               = new PictureEdits(session)
  val tables                 = new TableEdits(session)
  private val words          =
    editor.options.text.orElse(HandleText.forLanguage(editor.options.text.language))

  def text(key: String): String = words(key)

  /** The page view's column, where the editor shows pages. */
  def column: Option[FxPageColumn] = view.rootView.collect { case found: FxPageColumn => found }

  /** Whether the editor takes commands now. */
  def available: Boolean = editor.editable && !session.isDisposed

  /** Shows what went wrong where the editor shows refusals. */
  def told(result: Either[EditorError, Unit]): Unit = result.left.foreach(editor.shell.report)

  /** Selects node `id` as a node. */
  def selectNode(id: NodeId): Unit =
    session.update(_.select(NodeSelection(Set(id))): Unit): Unit

  /** A point of a mouse event in the content's coordinates. */
  def local(event: MouseEvent): Point2D = content.sceneToLocal(event.getSceneX, event.getSceneY)

  /** What the handles draw: in the view's overlay, in the content's coordinates. */
  val group: Group = new Group()

  private var listeners = Vector.empty[() => Unit]
  private var disposed  = false
  private var cursor    = Option.empty[Cursor]

  def keep(subscription: Subscription): Unit = listeners :+= (() => subscription.dispose())

  def filter[E <: Event](target: Node, kind: EventType[E])(handler: E => Unit): Unit =
    val function: EventHandler[E] = event => if !disposed then handler(event)
    target.addEventFilter(kind, function)
    listeners :+= (() => target.removeEventFilter(kind, function))

  def handler[E <: Event](target: Node, kind: EventType[E])(handler: E => Unit): Unit =
    val function: EventHandler[E] = event => if !disposed then handler(event)
    target.addEventHandler(kind, function)
    listeners :+= (() => target.removeEventHandler(kind, function))

  /** Shows `wanted` as the pointer over the content, or the content's own again. */
  def point(wanted: Option[Cursor]): Unit =
    wanted match
      case Some(shape) =>
        if cursor.isEmpty then cursor = Some(content.getCursor)
        content.setCursor(shape)
      case None =>
        cursor.foreach(previous => content.setCursor(previous))
        cursor = None

  /** The items a context menu finds by id: the toolbar's, the ribbon's, the shell's. */
  def items: Vector[ToolbarItem] =
    val parts =
      new EditorParts(session, editor.actions, editor.options.text, () => available, editor.shell)
    editor.groups.flatMap(_.items) ++ editor.actions.ribbonItems(parts.links, parts.media) ++
      new ShellActions(parts).items

  /** Opens the context menu of `ids` at the content's point `(x, y)`. */
  def menu(ids: Vector[String], x: Double, y: Double): Unit =
    val entries = ContextMenus
      .entries(ids, items, id => editor.showDialog(id))
      .map(announcing)
    if entries.nonEmpty then
      val screen = content.localToScreen(x, y)
      if screen != null then
        menus.show(
          content,
          screen.getX,
          screen.getY,
          text("context-menu"),
          entries,
          () => editor.focus()
        ): Unit

  private def announcing(entry: MenuEntry): MenuEntry =
    entry.copy(
      run = () =>
        val result = entry.run()
        told(result)
        editor.refreshCommands()
        result
      ,
      children = entry.children.map(announcing)
    )

  private val pictureHandles = new FxPictureHandles(this)
  private val tableHandles   = new FxTableHandles(this)

  /** Draws the handles again. */
  def redraw(): Unit =
    if !disposed then
      pictureHandles.draw()
      tableHandles.draw()

  keep(view.addOverlay(group))
  keep(view.onOverlay(() => redraw()))
  keep(state.onChange(() => redraw()))
  keep(session.onCommit(_ => redraw()))
  keep(state.knowSizes(id => pictureHandles.naturalSize(id)))

  // The pointer's shape over the handles: the picture's first, then the table's.
  filter(content, MouseEvent.MOUSE_MOVED) { event =>
    val at = local(event)
    point(pictureHandles.cursorAt(at.getX, at.getY).orElse(tableHandles.cursorAt(at.getX, at.getY)))
  }

  // The context menu of a picture or a table, where the spelling menu did not take the event: on
  // the scroll pane, which hears it after the content's own handlers.
  handler(view.scrollPane, ContextMenuEvent.CONTEXT_MENU_REQUESTED) { event =>
    if !event.isConsumed && available then
      val at = content.sceneToLocal(event.getSceneX, event.getSceneY)
      pictureHandles.pictureAt(at.getX, at.getY) match
        case Some(id) => selectNode(id)
        case None     => tableHandles.caretAt(at.getX, at.getY)
      ids.foreach { ids =>
        event.consume()
        val (x, y) =
          if event.isKeyboardTrigger then anchorPoint else (at.getX, at.getY)
        menu(ids, x, y)
      }
  }

  // Shift+F10 and the menu key: the same menu, at the picture or the caret. The keys of a picture.
  filter(content, KeyEvent.KEY_PRESSED) { event =>
    if available && !event.isConsumed then
      val chord = FxKeyChords.of(event)
      val opens = event.getCode == KeyCode.CONTEXT_MENU ||
        (event.getCode == KeyCode.F10 && chord.shift && !chord.primary && !chord.alt)
      if opens then
        ids.foreach { ids =>
          event.consume()
          val (x, y) = anchorPoint
          menu(ids, x, y)
        }
      else if pictureHandles.key(chord) then event.consume()
  }

  private def ids: Option[Vector[String]] =
    if pictureHandles.selected.isDefined then Some(ContextMenus.picture)
    else
      Option.when(Tables.contextAt(session.document, session.selection).isDefined)(
        ContextMenus.table
      )

  private def anchorPoint: (Double, Double) =
    pictureHandles.center.getOrElse {
      session.selection
        .collect { case range: RangeSelection => range.focus }
        .flatMap(view.positions.locate)
        .map(location =>
          FxHandleLayer.corner(view.positions.caretShape(location, atLineEnd = false))
        )
        .getOrElse((16.0, 16.0))
    }

  redraw()

  def dispose(): Unit =
    if !disposed then
      pictureHandles.dispose()
      tableHandles.dispose()
      point(None)
      listeners.foreach(_())
      listeners = Vector.empty
      disposed = true

private[fxhandles] object FxHandleLayer:

  /** The bottom start corner of a path's points: where a menu opens under a caret. */
  def corner(elements: Vector[PathElement]): (Double, Double) =
    val points = elements.collect {
      case move: MoveTo => (move.getX, move.getY)
      case line: LineTo => (line.getX, line.getY)
    }
    if points.isEmpty then (16.0, 16.0) else (points.map(_._1).min, points.map(_._2).max)
