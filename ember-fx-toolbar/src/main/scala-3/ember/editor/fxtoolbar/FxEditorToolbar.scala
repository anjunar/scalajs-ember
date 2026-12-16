package ember.editor.fxtoolbar

import com.anjunar.scalaee.ui.component.AbstractComponent
import com.anjunar.scalaee.ui.dsl.DslLayer
import com.anjunar.scalaee.ui.javafx.control.button.{Button, ToggleButton}
import com.anjunar.scalaee.ui.javafx.control.container.ToolBar
import com.anjunar.scalaee.ui.javafx.control.input.{ComboBox, Separator}
import ember.editor.core.*
import ember.editor.toolbar.*
import javafx.css.PseudoClass
import javafx.event.{ActionEvent, EventHandler}
import javafx.geometry.Orientation
import javafx.scene.Node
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
  private var fields                = Vector.empty[FxToolbarField]
  private var opened                = Option.empty[FxFormDialog]

  /** The field of a value, choice or gallery item by its ID: a combo box. */
  def field(id: String): Option[jfxc.ComboBox[?]] =
    fields.map(_.node).find(_.getProperties.get(FxEditorToolbar.CommandKey) == id)

  /** The open dialog of a [[ToolbarDialog]] item, if one is open. */
  def openDialog: Option[FxFormDialog] = opened

  /** The buttons by action ID, in the toolbar's order; the buttons of a choice's options all have
    * the choice's ID, and their option's index under [[FxEditorToolbar.ValueKey]].
    */
  def buttons: Vector[(String, jfxc.ButtonBase)] = entries.map(e => commandOf(e) -> e.button)

  /** The button of an action; of a choice, the first option's. */
  def button(id: String): Option[jfxc.ButtonBase] = entries.find(commandOf(_) == id).map(_.button)

  private def commandOf(entry: Entry): String =
    String.valueOf(entry.button.getProperties.get(FxEditorToolbar.CommandKey))

  override def compose(): Unit =
    DslLayer.render(this) {
      node.getStyleClass.add("ember-toolbar")
      node.setAccessibleText(name)
      groups.zipWithIndex.foreach { (group, index) =>
        if index > 0 then Separator.separator(Orientation.VERTICAL)()
        group.items.foreach(mountItem)
      }
    }
    node.addEventFilter(KeyEvent.KEY_PRESSED, keys)
    commits = session.onCommit(_ => refresh())
    refresh()

  /** Brings every button's enabled and pressed state up to date. */
  def refresh(): Unit = if !disposed then
    fields.foreach(_.refresh())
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

  private def mountItem(item: ToolbarItem)(using AbstractComponent): Unit = item match
    case action: ToolbarAction                                              => mount(action)
    case choice: ToolbarChoice[?] if choice.options.forall(_.icon.nonEmpty) =>
      choiceButtons(choice).zipWithIndex.foreach { (action, index) =>
        mount(action, Some(choice.id), Some(index.toString))
      }
    case dialog: ToolbarDialog                                   => mount(opener(dialog))
    case value: ToolbarValue[?] if value.kind == ValueKind.Color => fields :+= colorList(value)
    case value: ToolbarValue[?]                                  =>
      fields :+= new FxValueBox(value, ComboBox.comboBox[String]()().node, report, focusEditor)
    case choice: ToolbarChoice[?]   => fields :+= choiceList(choice)
    case gallery: ToolbarGallery[?] => fields :+= galleryList(gallery)
    case _                          => ()

  private def choiceButtons[A](choice: ToolbarChoice[A]): Vector[ToolbarAction] =
    choice.options.map { option =>
      ToolbarAction(
        s"${choice.id}:${option.label}",
        option.label,
        () =>
          val state = choice.state()
          CommandState(state.enabled, Some(state.current.contains(option.value).toString))
        ,
        () => choice.choose(option.value),
        icon = option.icon
      )
    }

  /** Opens the dialog of the [[ToolbarDialog]] item `id`, as its button does: for a key such as
    * Ctrl+H. Refused while the item is disabled.
    */
  def showDialog(id: String): Either[EditorError, Unit] =
    groups.iterator.flatMap(_.items).collectFirst {
      case item: ToolbarDialog if item.id == id => item
    } match
      case None                                => Left(ToolbarFailure(id))
      case Some(item) if !item.state().enabled => Left(ToolbarFailure(id))
      case Some(item)                          => item.form().map(open)

  private def opener(item: ToolbarDialog): ToolbarAction =
    ToolbarAction(item.id, item.label, item.state, () => item.form().map(open), icon = item.icon)

  private def open(form: DialogForm): Unit =
    opened.foreach(_.close())
    lazy val dialog: FxFormDialog = new FxFormDialog(
      form,
      () =>
        if opened.contains(dialog) then opened = None
        refresh()
        if !disposed then focusEditor()
    )
    opened = Some(dialog)
    dialog.show(this)

  private def entries[A](list: () => Vector[A], current: Option[A]): Option[Int] =
    current.map(list().indexOf).filter(_ >= 0)

  private def colorList[A](value: ToolbarValue[A])(using AbstractComponent): FxToolbarField =
    new FxListBox(
      value.id,
      value.label,
      ComboBox.comboBox[FxListBox.Entry]()().node,
      () =>
        value.suggestions().map { color =>
          val shown = value.show(color)
          FxListBox.Entry(shown, swatch = FxEditorToolbar.hex(shown))
        },
      () =>
        val state = value.state()
        (state.enabled, entries(value.suggestions, state.current))
      ,
      index => value.set(value.suggestions()(index)),
      report,
      focusEditor
    )

  private def choiceList[A](choice: ToolbarChoice[A])(using AbstractComponent): FxToolbarField =
    new FxListBox(
      choice.id,
      choice.label,
      ComboBox.comboBox[FxListBox.Entry]()().node,
      () => choice.options.map(option => FxListBox.Entry(option.label)),
      () =>
        val state = choice.state()
        (state.enabled, entries(() => choice.options.map(_.value), state.current))
      ,
      index => choice.choose(choice.options(index).value),
      report,
      focusEditor
    )

  private def galleryList[A](gallery: ToolbarGallery[A])(using AbstractComponent): FxToolbarField =
    new FxListBox(
      gallery.id,
      gallery.label,
      ComboBox.comboBox[FxListBox.Entry]()().node,
      () =>
        gallery
          .entries()
          .map(entry => FxListBox.Entry(entry.label, FxListBox.previewStyle(entry.preview))),
      () =>
        val state = gallery.state()
        (state.enabled, entries(() => gallery.entries().map(_.value), state.current))
      ,
      index => gallery.choose(gallery.entries()(index).value),
      report,
      focusEditor
    )

  private def mount(
      action: ToolbarAction,
      command: Option[String] = None,
      value: Option[String] = None
  )(using AbstractComponent): Unit =
    val glyph = action.icon.flatMap(FxGlyphs.of)
    val text  =
      if glyph.nonEmpty then "" else action.shortLabel.getOrElse(action.label)
    val toggle                  = action.state().pressed.nonEmpty
    val button: jfxc.ButtonBase =
      if toggle then ToggleButton.toggleButton(text)().node else Button.button(text)().node
    val index = entries.size
    button.getStyleClass.add("ember-toolbar-button")
    button.getProperties.put(FxEditorToolbar.CommandKey, command.getOrElse(action.id))
    value.foreach(button.getProperties.put(FxEditorToolbar.ValueKey, _))
    glyph.foreach(button.setGraphic)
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

  private def inField(event: KeyEvent): Boolean =
    def within(node: Node): Boolean =
      node != null && (fields.exists(_.node eq node) || within(node.getParent))
    event.getTarget match
      case node: Node => within(node)
      case _          => false

  private val keys: EventHandler[KeyEvent] = event =>
    // A press that did not end in a click is over once the keyboard is used.
    pointer = false
    if !inField(
        event
      ) && !event.isAltDown && !event.isControlDown && !event.isMetaDown && !event.isShortcutDown
    then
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
    opened.foreach(_.close())
    opened = None
    fields = Vector.empty
    if commits != null then commits.dispose()
    entries = Vector.empty
    super.onDispose()

object FxEditorToolbar:

  /** The pseudo-class of a toggle button whose state is `mixed`: part of the selection has it. */
  val Mixed: PseudoClass = PseudoClass.getPseudoClass("mixed")

  /** The key of a button's action ID in its node's properties. */
  val CommandKey: String = "ember.command"

  /** The key of a choice button's option, its index, in its node's properties. */
  val ValueKey: String = "ember.value"

  private[fxtoolbar] def hex(text: String): Option[Int] =
    val digits = text.stripPrefix("#")
    Option.when(digits.length == 6 && digits.forall(Character.digit(_, 16) >= 0))(
      Integer.parseInt(digits, 16)
    )

  /** The toolbar as a child of the enclosing component, in Scala EE UI's DSL. */
  def editorToolbar(
      session: EditorSession,
      groups: Vector[ToolbarGroup],
      name: String = "Editor toolbar",
      focusEditor: () => Unit = () => (),
      report: EditorError => Unit = _ => ()
  )(body: FxEditorToolbar ?=> Unit = ())(using AbstractComponent): FxEditorToolbar =
    DslLayer.child(new FxEditorToolbar(session, groups, name, focusEditor, report))(body)
