package ember.editor.fxribbon

import ember.editor.core.EditorError
import ember.editor.ribbon.*
import ember.editor.toolbar.ValueKind
import javafx.application.Platform
import javafx.geometry.Pos
import javafx.scene.AccessibleRole
import javafx.scene.input.{KeyCode, KeyEvent, MouseEvent}
import javafx.scene.layout.{HBox, Priority, VBox}

/** An input of the panel (docs/RIBBON-PLAN.md, 9.3): reached by the arrow keys it is a cell they
  * pass over; a character, `F2`, Enter or a click starts editing. The twin of the browser's.
  */
private[fxribbon] abstract class FxEditedField(parts: FxRibbonParts) extends FxFieldState:

  def input: FxRibbonInput

  /** The text the input has while it is not edited. */
  def shown: String

  /** Sets what was typed. */
  def commit(text: String): Either[EditorError, Unit]

  /** A key while the text is edited, before the field's own. */
  def own(event: KeyEvent): Boolean = false

  def editing: Boolean = input.edited

  def start(): Unit =
    input.edited = true
    input.selectAll()

  /** Back to a cell, with the value as it is. */
  def end(): Unit =
    input.edited = false
    input.setText(shown)
    input.deselect()

  def attach(): Unit =
    // The first click selects the text as a whole, the next one puts a caret into it.
    input.addEventFilter(
      MouseEvent.MOUSE_PRESSED,
      (event: MouseEvent) =>
        if !input.available then event.consume()
        else if !editing then
          event.consume()
          input.requestFocus()
          start()
    )
    input.focusedProperty.addListener { (_, _, focused) =>
      // Leaving the field by the pointer or with Tab sets what was typed, as the toolbar's fields do;
      // the focus is on its way, and what the command does with it comes after. Another window in
      // front is no leaving.
      if !focused && editing && !FxRibbonNodes.hasFocus(input) then
        val typed = input.getText
        input.edited = false
        if typed == shown then input.deselect()
        else
          Platform.runLater { () =>
            parts.settle(commit(typed))
            input.setText(shown)
          }
    }

  def key(event: KeyEvent): Boolean =
    if editing then
      if own(event) then true
      else
        event.getCode match
          case KeyCode.ENTER =>
            val typed = input.getText
            input.edited = false
            parts.perform(byKeys = true)(commit(typed))
            end()
            true
          case KeyCode.ESCAPE =>
            end()
            true
          case _ => false
    else if !input.available then false
    else
      event.getCode match
        case KeyCode.ENTER | KeyCode.F2 =>
          start()
          true
        case _ if typesText(event) =>
          // The character replaces the text, which is selected now.
          start()
          false
        case _ => false

  private def typesText(event: KeyEvent): Boolean =
    val plain = !event.isShortcutDown && !event.isAltDown && !event.isMetaDown
    val code  = event.getCode
    // AltGr types characters too, and arrives as Ctrl+Alt on Windows; a dead key types with the next.
    (plain || (event.isControlDown && event.isAltDown)) && !code.isNavigationKey &&
    !code.isFunctionKey && !code.isModifierKey && code != KeyCode.DELETE &&
    (code.name.startsWith("DEAD_") || Option(event.getText).exists(_.exists(_ >= ' ')))

/** A font or a size: a box to type in, with the suggestions in a list (5.3).
  *
  * @param wide
  *   its width in pixels where that is not the control's own: the line's (8.2), where it is the
  *   line's height as well
  */
private[fxribbon] final class FxFieldView(
    bound: BoundControl.Field,
    parts: FxRibbonParts,
    wide: Option[Double] = None
) extends FxControlView(bound):

  private val make = parts.make

  private val box = new FxRibbonInput()
  box.setAccessibleRole(AccessibleRole.COMBO_BOX)
  box.setAccessibleText(bound.name)
  box.getProperties.put(FxEditorRibbon.CommandKey, bound.id)

  private val list = make.button("ember-ribbon-field-button")
  list.setAccessibleText(parts.word("ribbon-list-of", bound.name))
  list.getProperties.put(FxEditorRibbon.MenuKey, bound.id)
  make.icon("keyboard_arrow_down", 16).foreach(list.setGraphic(_))
  FxRibbonNodes.onAction(list)(unfold)

  val node: HBox = new HBox(box, list)
  node.getStyleClass.add("ember-ribbon-field")
  node.setAlignment(Pos.CENTER_LEFT)
  HBox.setHgrow(box, Priority.ALWAYS)
  FxControlView.fixed(node, wide.getOrElse(bound.width), if wide.isDefined then 28 else 24)

  private val edited = new FxEditedField(parts):
    def input: FxRibbonInput                            = box
    def shown: String                                   = bound.value.state.current.getOrElse("")
    def commit(text: String): Either[EditorError, Unit] = bound.value.commit(text.trim)
  edited.attach()

  private def unfold(byKeys: Boolean): Unit =
    if box.available then
      val labels = bound.value.suggestions
      parts.popups.toggle(node, byKeys)(
        new FxListContent(
          bound.id,
          labels,
          bound.value.state.current.map(labels.indexOf(_)).filter(_ >= 0),
          parts,
          FxControlView.wide(node) - 14 * FxRibbonNodes.unit,
          font = bound.value.kind == ValueKind.FontFamily
        )((index, byKeys) =>
          if edited.editing then edited.end()
          parts.perform(byKeys)(bound.value.commit(labels(index)))
        )
      )

  def refresh(): Unit =
    val state = bound.value.state
    box.available = state.enabled
    list.available = state.enabled
    if !edited.editing then
      val text = state.current.getOrElse("")
      if box.getText != text then box.setText(text)

  val stops: Vector[FxStop] = Vector(
    new FxStop(
      bound.id,
      bound.name,
      box,
      node,
      () =>
        box.requestFocus()
        if box.available then edited.start()
      ,
      Some(() => unfold(byKeys = true)),
      field = Some(edited)
    )
  )

/** A number with its unit and two step buttons (5.3).
  *
  * @param line
  *   whether it stands in the single line: there the number's drawing says what it is, in the place
  *   of the caption, and the field has the line's width (8.2)
  */
private[fxribbon] final class FxStepperView(
    bound: BoundControl.Stepper,
    parts: FxRibbonParts,
    line: Boolean = false
) extends FxControlView(bound):

  import FxRibbonNodes.unit

  private val make   = parts.make
  private val number = bound.number

  // Without a drawing the caption stands in the line as well: a number alone says nothing.
  private val drawing =
    if line then bound.icon.flatMap(make.icon(_, FxControlView.LineIcon)) else None
  private val caption: javafx.scene.Node = drawing match
    case Some(icon) =>
      icon.getStyleClass.add("ember-ribbon-stepper-icon")
      icon
    case None =>
      val text = make.text(bound.caption, "ember-ribbon-caption")
      text.setMinWidth(50 * unit)
      text.setPrefWidth(50 * unit)
      text.setMaxWidth(50 * unit)
      text

  private val box = new FxRibbonInput()
  box.setAccessibleRole(AccessibleRole.SPINNER)
  box.setAccessibleText(bound.name)
  box.getProperties.put(FxEditorRibbon.CommandKey, bound.id)

  private def step(icon: String, key: String, up: Boolean): FxRibbonButton =
    val made = make.button("ember-ribbon-step")
    made.setAccessibleText(parts.word(key, bound.name))
    made.getProperties.put(FxEditorRibbon.ValueKey, if up then "up" else "down")
    make.icon(icon, 13).foreach(made.setGraphic(_))
    FxRibbonNodes.onAction(made)(_ => go(up, byKeys = false))
    made

  private val higher = step("keyboard_arrow_up", "ribbon-step-up", up = true)
  private val lower  = step("keyboard_arrow_down", "ribbon-step-down", up = false)

  private val frame = new HBox(box, new VBox(higher, lower))
  frame.getStyleClass.add("ember-ribbon-field")
  frame.setAlignment(Pos.CENTER_LEFT)
  HBox.setHgrow(box, Priority.ALWAYS)
  if line then FxControlView.fixed(frame, LineForm.StepperWidth, 28)
  else FxControlView.fixed(frame, bound.width - 50, 24)

  val node: HBox = new HBox(if drawing.isDefined then 4 * unit else 0, caption, frame)
  node.setAlignment(Pos.CENTER_LEFT)
  node.getStyleClass.add("ember-ribbon-stepper")

  private val edited = new FxEditedField(parts):
    def input: FxRibbonInput                            = box
    def shown: String                                   = value
    def commit(text: String): Either[EditorError, Unit] = bound.commit(text)
    override def own(event: KeyEvent): Boolean          = event.getCode match
      case KeyCode.UP   => go(up = true, byKeys = true); true
      case KeyCode.DOWN => go(up = false, byKeys = true); true
      case _            => false
  edited.attach()

  private def value: String = number.state().current.fold("")(number.show)

  // A step from what stands there, typed or set. In the edited field the keys go on in it.
  private def go(up: Boolean, byKeys: Boolean): Unit =
    val state = number.state()
    if state.enabled then
      val from =
        if edited.editing then number.parse(box.getText.trim).orElse(state.current)
        else state.current
      if byKeys then
        number.set(number.next(from, up)): Unit
        box.setText(value)
        box.selectAll()
      else
        if edited.editing then edited.end()
        parts.perform(byKeys = false)(number.set(number.next(from, up)))

  def refresh(): Unit =
    val state = number.state()
    box.available = state.enabled
    higher.available = state.enabled && state.current.forall(_ < number.max)
    lower.available = state.enabled && state.current.forall(_ > number.min)
    if !edited.editing then
      val text = state.current.fold("")(number.show)
      if box.getText != text then box.setText(text)

  val stops: Vector[FxStop] = Vector(
    new FxStop(
      bound.id,
      bound.name,
      box,
      node,
      () =>
        box.requestFocus()
        if box.available then edited.start()
      ,
      field = Some(edited)
    )
  )
