package ember.editor.fxtoolbar

import com.anjunar.scalaee.ui.component.AbstractComponent
import com.anjunar.scalaee.ui.dsl.DslLayer
import com.anjunar.scalaee.ui.javafx.control.button.{Button, ToggleButton}
import com.anjunar.scalaee.ui.javafx.control.container.ToolBar
import com.anjunar.scalaee.ui.javafx.control.input.Separator
import ember.editor.core.*
import ember.editor.toolbar.*
import javafx.css.PseudoClass
import javafx.event.{ActionEvent, EventHandler}
import javafx.geometry.Orientation
import javafx.scene.control as jfxc
import javafx.scene.input.{KeyCode, KeyEvent, MouseEvent}

/** Ember's command toolbar on JavaFX: one button per [[ToolbarAction]], the groups apart by a
  * separator, on Scala EE UI's `ToolBar`, `Button` and `ToggleButton`.
  *
  * The model is the browser's (`ember-toolbar-core`): an action's [[CommandState]] decides whether
  * its button is enabled and, where it has a pressed state, the button is a toggle button that
  * shows it (`true` selected, `mixed` the pseudo-class `:mixed`). The states follow every commit of
  * the session; [[refresh]] brings them up to date after anything else that changes them, such as
  * the editor's mode.
  *
  * A click leaves the keyboard focus where it was: the editor keeps it, as in the browser, and
  * `focusEditor` gives it back to the editor after a button took it. The keyboard reaches the
  * toolbar with Tab, at one button: the arrows, Home and End move between the enabled buttons,
  * Enter and Space activate one, Escape returns to the editor.
  *
  * A failed action is reported to `report`, e.g. to show it in a status line.
  *
  * On the JavaFX application thread only.
  */
final class FxEditorToolbar(
    session: EditorSession,
    groups: Vector[ToolbarGroup],
    name: String = "Editor toolbar",
    focusEditor: () => Unit = () => (),
    report: EditorError => Unit = _ => ()
) extends ToolBar:

  private final case class Entry(action: ToolbarAction, button: jfxc.ButtonBase)

  private var entries               = Vector.empty[Entry]
  private var current               = 0
  private var pointer               = false
  private var commits: Subscription = null
  private var disposed              = false

  /** The buttons by action ID, in the toolbar's order. */
  def buttons: Vector[(String, jfxc.ButtonBase)] = entries.map(e => e.action.id -> e.button)

  /** The button of an action. */
  def button(id: String): Option[jfxc.ButtonBase] = entries.find(_.action.id == id).map(_.button)

  override def compose(): Unit =
    DslLayer.render(this) {
      node.getStyleClass.add("ember-toolbar")
      node.setAccessibleText(name)
      groups.zipWithIndex.foreach { (group, index) =>
        if index > 0 then Separator.separator(Orientation.VERTICAL)()
        group.actions.foreach(mount)
      }
    }
    node.addEventFilter(KeyEvent.KEY_PRESSED, keys)
    commits = session.onCommit(_ => refresh())
    refresh()

  /** Brings every button's enabled and pressed state up to date. */
  def refresh(): Unit = if !disposed then
    entries.foreach { entry =>
      val state = entry.action.state()
      entry.button.setDisable(!state.enabled)
      entry.button match
        case toggle: jfxc.ToggleButton =>
          toggle.setSelected(state.pressed.contains("true"))
          toggle.pseudoClassStateChanged(FxEditorToolbar.Mixed, state.pressed.contains("mixed"))
        case _ => ()
    }
    if !entries.lift(current).exists(enabled) then current = entries.indexWhere(enabled).max(0)
    tabStops()

  private def enabled(entry: Entry): Boolean = !entry.button.isDisabled

  private def mount(action: ToolbarAction)(using AbstractComponent): Unit =
    val text                    = action.shortLabel.getOrElse(action.label)
    val toggle                  = action.state().pressed.nonEmpty
    val button: jfxc.ButtonBase =
      if toggle then ToggleButton.toggleButton(text)().node else Button.button(text)().node
    val index = entries.size
    button.getStyleClass.add("ember-toolbar-button")
    button.getProperties.put(FxEditorToolbar.CommandKey, action.id)
    button.setAccessibleText(action.label)
    button.setTooltip(new jfxc.Tooltip(action.label))
    button.setMnemonicParsing(false)
    button.addEventFilter(MouseEvent.MOUSE_PRESSED, (_: MouseEvent) => pointer = true)
    button.setOnAction((_: ActionEvent) => activate(index))
    button.focusedProperty.addListener((_, _, focused) =>
      if focused then
        current = index
        tabStops()
    )
    entries :+= Entry(action, button)

  private def activate(index: Int): Unit =
    val byPointer = pointer
    pointer = false
    val entry = entries(index)
    if entry.action.state().enabled && !session.isDisposed then
      entry.action.activate().left.foreach(report)
    refresh()
    if byPointer then focusEditor()

  /** One Tab stop: the current button, if it is enabled. */
  private def tabStops(): Unit =
    entries.zipWithIndex.foreach { (entry, index) =>
      entry.button.setFocusTraversable(index == current && enabled(entry))
    }

  private val keys: EventHandler[KeyEvent] = event =>
    // A press that did not end in a click is over once the keyboard is used.
    pointer = false
    if !event.isAltDown && !event.isControlDown && !event.isMetaDown && !event.isShortcutDown then
      val open = entries.indices.filter(i => enabled(entries(i))).toVector
      val at   = open.indexOf(current)
      val next = event.getCode match
        case KeyCode.RIGHT | KeyCode.DOWN if open.nonEmpty => Some(open((at + 1) % open.size))
        case KeyCode.LEFT | KeyCode.UP if open.nonEmpty    =>
          Some(open(if at <= 0 then open.size - 1 else at - 1))
        case KeyCode.HOME if open.nonEmpty => Some(open.head)
        case KeyCode.END if open.nonEmpty  => Some(open.last)
        case _                             => None
      next match
        case Some(index) =>
          event.consume()
          current = index
          tabStops()
          entries(index).button.requestFocus()
        case None =>
          if event.getCode == KeyCode.ESCAPE then
            event.consume()
            focusEditor()

  override protected def onDispose(): Unit =
    disposed = true
    if commits != null then commits.dispose()
    entries = Vector.empty
    super.onDispose()

object FxEditorToolbar:

  /** The pseudo-class of a toggle button whose state is `mixed`: part of the selection has it. */
  val Mixed: PseudoClass = PseudoClass.getPseudoClass("mixed")

  /** The key of a button's action ID in its node's properties. */
  val CommandKey: String = "ember.command"

  /** The toolbar as a child of the enclosing component, in Scala EE UI's DSL. */
  def editorToolbar(
      session: EditorSession,
      groups: Vector[ToolbarGroup],
      name: String = "Editor toolbar",
      focusEditor: () => Unit = () => (),
      report: EditorError => Unit = _ => ()
  )(body: FxEditorToolbar ?=> Unit = ())(using AbstractComponent): FxEditorToolbar =
    DslLayer.child(new FxEditorToolbar(session, groups, name, focusEditor, report))(body)
