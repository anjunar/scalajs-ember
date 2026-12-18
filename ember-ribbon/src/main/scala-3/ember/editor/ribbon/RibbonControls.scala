package ember.editor.ribbon

import ember.editor.core.EditorError
import ember.editor.toolbar.ValueKind
import org.scalajs.dom

import scala.scalajs.js

/** Where a key tip lies on its control (docs/RIBBON-PLAN.md, 9.5; canvas "Tastentipps"). */
private[ribbon] enum TipPlace:
  case Centre, Start, Launcher, Corner

/** A place the keyboard's focus stands on in the panel: a control, or an option of one.
  *
  * @param id
  *   the control's id, `id:n` for an option: what key tips and screen tips know it by
  * @param element
  *   what has the focus
  * @param box
  *   what it looks like, for the arrow keys' geometry and for where tips go
  * @param press
  *   what its key tip does: runs it, opens it, or starts editing it
  * @param unfold
  *   opens its popup by the keyboard, if it has one
  * @param holds
  *   the ids of the items inside its popup, which are reached through it
  */
private[ribbon] final class Stop(
    val id: String,
    val name: String,
    val element: dom.html.Element,
    val box: dom.html.Element,
    val press: () => Unit,
    val unfold: Option[() => Unit] = None,
    val tip: TipPlace = TipPlace.Centre,
    val holds: Vector[String] = Vector.empty,
    val field: Option[FieldState] = None
):
  def enabled: Boolean = element.getAttribute("aria-disabled") != "true"

/** The two states of a field in the panel (9.3): a cell the arrow keys pass over, and a text being
  * edited.
  */
private[ribbon] trait FieldState:

  /** A key pressed in the field; answers whether the field used it. */
  def key(event: dom.KeyboardEvent): Boolean

  /** Whether the text has the keys. */
  def editing: Boolean

/** A control of the panel, drawn. */
private[ribbon] abstract class ControlView(val control: BoundControl):
  def element: dom.html.Element
  def stops: Vector[Stop]
  def refresh(): Unit

private[ribbon] object ControlView:

  /** Draws a control.
    *
    * @param line
    *   whether it stands in the single line: then in the form the line gives it ([[LineForm]]),
    *   small whatever its size in the panel (8.2)
    */
  def of(control: BoundControl, parts: RibbonParts, line: Boolean = false): ControlView =
    if line then inLine(control, parts) else inPanel(control, parts)

  private def button(c: BoundControl.Button, size: ControlSize, parts: RibbonParts): ControlView =
    val made = new CommandButton(c.command, c.label, size, parts)
    // The way out of the tab's context is the one command the panel points to (6.2).
    if c.leaves then made.element.classList.add(RibbonDom.part("leave"))
    view(c, made.element, Vector(made.stop), made.refresh)

  private def menu(c: BoundControl.Menu, size: ControlSize, parts: RibbonParts): ControlView =
    new MenuView(
      c,
      c.icon,
      size,
      parts,
      "menu",
      () => MenuLines.available(c.entries),
      () => MenuContent(c.entries, parts)
    )

  private def options(c: BoundControl.Choice, size: ControlSize, parts: RibbonParts): ControlView =
    new MenuView(
      c,
      c.choice.icon,
      size,
      parts,
      "menu",
      () => c.choice.state.enabled || MenuLines.available(c.extra),
      () => MenuContent(c.menu, parts)
    )

  private def gallery(
      c: BoundControl.GalleryButton,
      size: ControlSize,
      parts: RibbonParts
  ): ControlView =
    new MenuView(
      c,
      c.gallery.icon,
      size,
      parts,
      "listbox",
      () => c.gallery.state.enabled,
      () =>
        if c.form == GalleryForm.Symbols then new SymbolContent(c.gallery, c.extra, parts)
        else new CatalogueContent(c.gallery, c.extra, parts)
    )

  private def grid(c: BoundControl.Grid, size: ControlSize, parts: RibbonParts): ControlView =
    new MenuView(
      c,
      c.icon,
      size,
      parts,
      "grid",
      () => c.grid.state().enabled,
      () => new PickerContent(c, parts)
    )

  private def inPanel(control: BoundControl, parts: RibbonParts): ControlView = control match
    case c: BoundControl.Button => button(c, c.size, parts)
    case c: BoundControl.Split  => new SplitView(c, parts)
    case c: BoundControl.Menu   => menu(c, c.size, parts)
    case c: BoundControl.Choice =>
      c.form match
        case ChoiceForm.Segmented | ChoiceForm.RadioLarge => new OptionsView(c, parts)
        case ChoiceForm.Dropdown                          => new DropdownView(c, parts)
        case ChoiceForm.MenuButton                        => options(c, c.size, parts)
    case c: BoundControl.Field         => new FieldView(c, parts)
    case c: BoundControl.Colour        => new ColourView(c, parts)
    case c: BoundControl.Gallery       => new GalleryView(c, parts)
    case c: BoundControl.GalleryButton => gallery(c, c.size, parts)
    case c: BoundControl.Grid          => grid(c, c.size, parts)
    case c: BoundControl.Stepper       => new StepperView(c, parts)
    case c: BoundControl.Check         => new CheckView(c, parts)
    case c: BoundControl.Heading       =>
      view(c, parts.make.span(c.name, "heading"), Vector.empty, () => ())
    case c: BoundControl.Separator =>
      val line = parts.make.element("span", "separator")
      line.setAttribute("aria-hidden", "true")
      view(c, line, Vector.empty, () => ())

  // The forms of the single line: the core says which, this draws it.
  private def inLine(control: BoundControl, parts: RibbonParts): ControlView =
    import ControlSize.{Medium, Small}
    (LineForm.of(control), control) match
      // A command without a drawing is its label.
      case (LineForm.Button, c: BoundControl.Button) =>
        button(c, if c.command.icon.isDefined then Small else Medium, parts)
      case (LineForm.Split, c: BoundControl.Split)        => new SplitView(c, parts, Some(Small))
      case (LineForm.Menu, c: BoundControl.Menu)          => menu(c, Small, parts)
      case (LineForm.Menu, c: BoundControl.Choice)        => options(c, Small, parts)
      case (LineForm.Menu, c: BoundControl.GalleryButton) => gallery(c, Small, parts)
      case (LineForm.Menu, c: BoundControl.Grid)          => grid(c, Small, parts)
      case (LineForm.Current, c: BoundControl.Choice)     => new CurrentView(c, parts)
      case (LineForm.List, c: BoundControl.Choice)        => new DropdownView(c, parts)
      case (LineForm.List, c: BoundControl.Gallery)       => new GalleryListView(c, parts)
      case (LineForm.Field, c: BoundControl.Field)        =>
        new FieldView(c, parts, Some(LineForm.fieldWidth(c.value.kind)))
      case (LineForm.Stepper, c: BoundControl.Stepper) => new StepperView(c, parts, line = true)
      // A colour and a check box are in the line what they are in the panel.
      case _ => inPanel(control, parts)

  private def view(
      control: BoundControl,
      made: dom.html.Element,
      places: Vector[Stop],
      read: () => Unit
  ): ControlView = new ControlView(control):
    def element: dom.html.Element = made
    def stops: Vector[Stop]       = places
    def refresh(): Unit           = read()

  /** Whether a control can be used now: an unavailable one stays in the order (D-RB10). */
  def enable(element: dom.Element, on: Boolean): Unit =
    RibbonDom.set(element, "aria-disabled", Option.when(!on)("true"))

  def classOf(size: ControlSize): String = size match
    case ControlSize.Large  => "large"
    case ControlSize.Medium => "medium"
    case ControlSize.Small  => "small"

  def iconSize(size: ControlSize): Double = if size == ControlSize.Large then 30 else 18

  /** Fills a button: icon over label, icon beside label, or the icon alone, with the arrow of one
    * that opens something.
    */
  def fill(
      button: dom.html.Element,
      icon: Option[String],
      label: String,
      size: ControlSize,
      menu: Boolean,
      make: RibbonDom
  ): Unit =
    val name = RibbonLabels.plain(label)
    button.classList.add(RibbonDom.part(classOf(size)))
    button.setAttribute("aria-label", name)
    icon.foreach(drawing => button.appendChild(make.icon(drawing, iconSize(size))))
    size match
      case ControlSize.Large =>
        button.appendChild(make.largeLabel(label, menu))
      case ControlSize.Medium =>
        button.appendChild(make.span(name))
        if menu then button.appendChild(make.arrow())
      case ControlSize.Small =>
        if icon.isEmpty then button.appendChild(make.span(name.take(2)))
        if menu then
          button.classList.add(RibbonDom.part("small--menu"))
          button.appendChild(make.arrow())

  def tipOf(size: ControlSize): TipPlace =
    if size == ControlSize.Medium then TipPlace.Start else TipPlace.Centre

/** A button over a command, a toggle or a dialog; the quick access buttons are the same. */
private[ribbon] final class CommandButton(
    command: BoundCommand,
    label: String,
    size: ControlSize,
    parts: RibbonParts,
    plain: Boolean = false
):

  val element: dom.html.Button = parts.make.button()

  if plain then
    element.setAttribute("aria-label", command.name)
    command.icon.foreach(icon => element.appendChild(parts.make.icon(icon, 18)))
  else ControlView.fill(element, command.icon, label, size, menu = false, parts.make)
  element.setAttribute("data-command", command.id)
  if command.opensDialog then element.setAttribute("aria-haspopup", "dialog")
  parts.model.words.ariaShortcut(command.id).foreach(element.setAttribute("aria-keyshortcuts", _))
  RibbonParts.onClick(element)(event =>
    parts.perform(RibbonParts.byKeys(event))(command.run(parts.host))
  )

  def refresh(): Unit =
    val state = command.state
    ControlView.enable(element, state.enabled)
    RibbonDom.set(element, "aria-pressed", state.pressed)

  val stop: Stop = new Stop(
    command.id,
    command.name,
    element,
    element,
    () => element.click(),
    tip = if plain then TipPlace.Centre else ControlView.tipOf(size)
  )

/** A button that runs its item and, joined to it, an arrow that opens related ones (10.2).
  *
  * @param sized
  *   the size it is drawn in where that is not the control's own: small in the single line
  */
private[ribbon] final class SplitView(
    split: BoundControl.Split,
    parts: RibbonParts,
    sized: Option[ControlSize] = None
) extends ControlView(split):

  private val make  = parts.make
  private val size  = sized.getOrElse(split.size)
  private val large = size == ControlSize.Large

  val element: dom.html.Element =
    if large then make.element("div", "split", "split--large") else make.element("div", "split")
  element.setAttribute("role", "group")
  element.setAttribute("aria-label", split.name)

  private val main = make.button("main")
  main.setAttribute("data-command", split.id)
  if large then
    main.classList.add(RibbonDom.part("large"))
    main.setAttribute("aria-label", split.name)
    split.command.icon.foreach(icon => main.appendChild(make.icon(icon, 30)))
  else ControlView.fill(main, split.command.icon, split.label, size, menu = false, make)
  if split.command.opensDialog then main.setAttribute("aria-haspopup", "dialog")
  parts.model.words.ariaShortcut(split.id).foreach(main.setAttribute("aria-keyshortcuts", _))
  RibbonParts.onClick(main)(event =>
    parts.perform(RibbonParts.byKeys(event))(split.command.run(parts.host))
  )

  private val more = make.button("more")
  more.setAttribute("aria-label", parts.word("ribbon-menu-of", split.name))
  more.setAttribute("aria-haspopup", "menu")
  more.setAttribute("aria-expanded", "false")
  more.setAttribute("data-menu", split.id)
  if large then more.appendChild(make.largeLabel(split.label, menu = true))
  else more.appendChild(make.arrow())
  RibbonParts.onClick(more)(event => unfold(RibbonParts.byKeys(event)))

  element.appendChild(main)
  element.appendChild(more)

  private def unfold(byKeys: Boolean): Unit =
    parts.popups.toggle(more, main, byKeys, split.name)(MenuContent(split.menu, parts))

  def refresh(): Unit =
    ControlView.enable(main, split.command.state.enabled)
    ControlView.enable(more, MenuLines.available(split.menu))

  val stops: Vector[Stop] = Vector(
    new Stop(
      split.id,
      split.name,
      main,
      element,
      () => if more.getAttribute("aria-disabled") != "true" then unfold(byKeys = true),
      Some(() => unfold(byKeys = true)),
      ControlView.tipOf(size),
      split.menu.flatMap(_.items)
    )
  )

/** A button that only opens something: a menu, a gallery, the grid. */
private[ribbon] final class MenuView(
    bound: BoundControl,
    icon: Option[String],
    size: ControlSize,
    parts: RibbonParts,
    popup: String,
    available: () => Boolean,
    content: () => PopupContent
) extends ControlView(bound):

  val element: dom.html.Button = parts.make.button()
  ControlView.fill(element, icon, bound.label, size, menu = true, parts.make)
  element.setAttribute("data-menu", bound.id)
  element.setAttribute("aria-haspopup", popup)
  element.setAttribute("aria-expanded", "false")
  RibbonParts.onClick(element)(event => unfold(RibbonParts.byKeys(event)))

  private def unfold(byKeys: Boolean): Unit =
    if element.getAttribute("aria-disabled") != "true" then
      parts.popups.toggle(element, element, byKeys, bound.name)(content())

  def refresh(): Unit = ControlView.enable(element, available())

  val stops: Vector[Stop] = Vector(
    new Stop(
      bound.id,
      bound.name,
      element,
      element,
      () => unfold(byKeys = true),
      Some(() => unfold(byKeys = true)),
      ControlView.tipOf(size),
      bound.items
    )
  )

/** One button per option of a choice: small ones in a row, or two large ones (the views). */
private[ribbon] final class OptionsView(bound: BoundControl.Choice, parts: RibbonParts)
    extends ControlView(bound):

  private val large = bound.form == ChoiceForm.RadioLarge

  val element: dom.html.Element = parts.make.element("div", "options")
  element.setAttribute("role", "radiogroup")
  element.setAttribute("aria-label", bound.name)

  private val buttons = bound.choice.options.zipWithIndex.map { (option, index) =>
    val made = parts.make.button()
    ControlView.fill(
      made,
      option.icon,
      option.label,
      if large then ControlSize.Large else ControlSize.Small,
      menu = false,
      parts.make
    )
    made.setAttribute("role", "radio")
    made.setAttribute("data-command", bound.id)
    made.setAttribute("data-value", index.toString)
    parts.model.words
      .ariaShortcut(s"${bound.id}:$index")
      .foreach(made.setAttribute("aria-keyshortcuts", _))
    RibbonParts.onClick(made)(event =>
      parts.perform(RibbonParts.byKeys(event))(bound.choice.choose(index))
    )
    element.appendChild(made)
    made
  }

  def refresh(): Unit =
    val state = bound.choice.state
    buttons.zipWithIndex.foreach { (button, index) =>
      ControlView.enable(button, state.enabled)
      RibbonDom.set(button, "aria-checked", state.current.contains(index).toString)
    }

  val stops: Vector[Stop] = buttons.zipWithIndex.map { (button, index) =>
    new Stop(
      s"${bound.id}:$index",
      bound.choice.options(index).name,
      button,
      button,
      () => button.click()
    )
  }

/** A list that shows the current option of a choice: a combo box one only selects from. */
private[ribbon] final class DropdownView(bound: BoundControl.Choice, parts: RibbonParts)
    extends ControlView(bound):

  val element: dom.html.Button = parts.make.button("dropdown")
  element.setAttribute("role", "combobox")
  element.setAttribute("aria-label", bound.name)
  element.setAttribute("aria-haspopup", "listbox")
  element.setAttribute("aria-expanded", "false")
  element.setAttribute("data-menu", bound.id)

  private val shown = parts.make.span("")
  element.appendChild(shown)
  element.appendChild(parts.make.icon("keyboard_arrow_down", 16))
  RibbonParts.onClick(element)(event => unfold(RibbonParts.byKeys(event)))

  private def unfold(byKeys: Boolean): Unit =
    parts.popups.toggle(element, element, byKeys, bound.name)(
      new ListContent(
        bound.id,
        bound.choice.options.map(_.name),
        bound.choice.state.current,
        parts,
        element.getBoundingClientRect().width - 14
      )((index, byKeys) => parts.perform(byKeys)(bound.choice.choose(index)))
    )

  def refresh(): Unit =
    val state = bound.choice.state
    ControlView.enable(element, state.enabled)
    val text = state.current.flatMap(bound.choice.options.lift).fold("")(_.name)
    if shown.textContent != text then shown.textContent = text

  val stops: Vector[Stop] = Vector(
    new Stop(
      bound.id,
      bound.name,
      element,
      element,
      () => unfold(byKeys = true),
      Some(() => unfold(byKeys = true))
    )
  )

/** A check box over a toggle (5.3). */
private[ribbon] final class CheckView(bound: BoundControl.Check, parts: RibbonParts)
    extends ControlView(bound):

  private val make = parts.make

  val element: dom.html.Button = make.button("check")
  element.setAttribute("role", "checkbox")
  element.setAttribute("aria-label", bound.name)
  element.setAttribute("data-command", bound.id)

  private val box = make.element("span", "box")
  element.appendChild(box)
  element.appendChild(make.span(bound.name))
  RibbonParts.onClick(element)(event =>
    parts.perform(RibbonParts.byKeys(event))(bound.command.run(parts.host))
  )

  def refresh(): Unit =
    val state   = bound.command.state
    val checked = state.pressed.getOrElse("false")
    ControlView.enable(element, state.enabled)
    if element.getAttribute("aria-checked") != checked then
      element.setAttribute("aria-checked", checked)
      val icon = checked match
        case "true"  => "check_box"
        case "mixed" => "indeterminate_check_box"
        case _       => "check_box_outline_blank"
      while box.firstChild != null do box.removeChild(box.firstChild)
      box.appendChild(make.icon(icon, 18))

  val stops: Vector[Stop] = Vector(
    new Stop(
      bound.id,
      bound.name,
      element,
      element,
      () => element.click(),
      tip = TipPlace.Start
    )
  )

/** A colour: a glyph over a bar in the colour used last, which it applies, and the arrow to the
  * swatches (10.3).
  */
private[ribbon] final class ColourView(bound: BoundControl.Colour, parts: RibbonParts)
    extends ControlView(bound):

  private val make = parts.make

  val element: dom.html.Element = make.element("div", "split")
  element.setAttribute("role", "group")
  element.setAttribute("aria-label", bound.name)

  private val main = make.button("colour")
  main.setAttribute("aria-label", bound.name)
  main.setAttribute("data-command", bound.id)
  bound.colour.icon.foreach(icon => main.appendChild(make.icon(icon, 17)))
  private val bar = make.element("span", "bar")
  main.appendChild(bar)
  RibbonParts.onClick(main) { event =>
    val colour = parts.model.colourOf(bound)
    parts.perform(RibbonParts.byKeys(event)) {
      val done = bound.colour.set(Some(colour))
      if done.isRight then parts.model.usedColour(bound, colour)
      done
    }
  }

  private val more = make.button("more")
  more.setAttribute("aria-label", parts.word("ribbon-colours-of", bound.name))
  more.setAttribute("aria-haspopup", "true")
  more.setAttribute("aria-expanded", "false")
  more.setAttribute("data-menu", bound.id)
  more.appendChild(make.arrow())
  RibbonParts.onClick(more)(event => unfold(RibbonParts.byKeys(event)))

  element.appendChild(main)
  element.appendChild(more)

  private def unfold(byKeys: Boolean): Unit =
    parts.popups.toggle(more, main, byKeys, bound.name)(new SwatchContent(bound, parts, others))

  // The platform's colour dialog, which the browser opens from an input of its kind.
  private def others(byKeys: Boolean): Unit =
    val input = make.element("input").asInstanceOf[dom.html.Input]
    input.`type` = "color"
    input.value = RibbonDom.hex(parts.model.colourOf(bound))
    input.setAttribute("tabindex", "-1")
    input.setAttribute("aria-label", bound.name)
    input.setAttribute(
      "style",
      "position: absolute; left: 0; bottom: 0; width: 1px; height: 1px; opacity: 0"
    )
    parts.popups.closeAll()
    element.appendChild(input)
    input.addEventListener(
      "change",
      (_: dom.Event) =>
        val rgb = Integer.parseInt(input.value.stripPrefix("#"), 16)
        input.remove()
        parts.perform(byKeys) {
          val done = bound.colour.set(Some(rgb))
          if done.isRight then parts.model.usedColour(bound, rgb)
          done
        }
    )
    input.addEventListener("cancel", (_: dom.Event) => input.remove())
    input.click()

  def refresh(): Unit =
    val on = bound.colour.state.enabled
    ControlView.enable(main, on)
    ControlView.enable(more, on)
    val colour = RibbonDom.hex(parts.model.colourOf(bound))
    if bar.getAttribute("data-colour") != colour then
      bar.setAttribute("data-colour", colour)
      bar.style.backgroundColor = colour

  val stops: Vector[Stop] = Vector(
    new Stop(
      bound.id,
      bound.name,
      main,
      element,
      () => if more.getAttribute("aria-disabled") != "true" then unfold(byKeys = true),
      Some(() => unfold(byKeys = true))
    )
  )

/** The styles in the panel: previews, the two buttons that turn to the next row, and the one that
  * opens them all (10.4). For the keyboard it is one control, which opens the whole gallery.
  */
private[ribbon] final class GalleryView(bound: BoundControl.Gallery, parts: RibbonParts)
    extends ControlView(bound):

  private val make = parts.make

  val element: dom.html.Element = make.element("div", "gallery")

  private val list = make.element("div", "previews")
  list.setAttribute("role", "listbox")
  list.setAttribute("aria-label", bound.name)
  list.setAttribute("tabindex", "-1")
  list.setAttribute("data-menu", bound.id)
  list.setAttribute("aria-expanded", "false")
  element.appendChild(list)

  private val turn = make.element("div", "turn")
  element.appendChild(turn)

  private def small(icon: String, label: String)(run: dom.MouseEvent => Unit): dom.html.Button =
    val made = make.button()
    made.setAttribute("aria-label", label)
    made.appendChild(make.icon(icon, 16))
    RibbonParts.onClick(made)(run)
    turn.appendChild(made)
    made

  private val up   = small("keyboard_arrow_up", parts.word("ribbon-gallery-up"))(_ => go(row - 1))
  private val down =
    small("keyboard_arrow_down", parts.word("ribbon-gallery-down"))(_ => go(row + 1))
  private val all =
    small("keyboard_double_arrow_down", parts.word("ribbon-gallery-open", bound.name))(event =>
      unfold(RibbonParts.byKeys(event))
    )
  all.setAttribute("aria-haspopup", "listbox")
  all.setAttribute("data-command", s"${bound.id}:open")
  all.setAttribute("aria-expanded", "false")

  private var entries            = Vector.empty[BoundPreview]
  private var cells              = Vector.empty[dom.html.Button]
  private var row                = 0
  private var shown: Option[Int] = None

  private def rows: Int = math.max(1, (entries.size + bound.columns - 1) / bound.columns)

  private def go(to: Int): Unit =
    row = math.max(0, math.min(rows - 1, to))
    draw()

  private def draw(): Unit =
    while list.firstChild != null do list.removeChild(list.firstChild)
    val from = row * bound.columns
    cells = entries.slice(from, from + bound.columns).zipWithIndex.map { (entry, at) =>
      val index = from + at
      val made  = RibbonPreview.of(make, entry, shown.contains(index))
      made.setAttribute("data-value", index.toString)
      RibbonParts.onClick(made)(event =>
        parts.perform(RibbonParts.byKeys(event))(bound.gallery.choose(index))
      )
      list.appendChild(made)
      made
    }
    // A last row that is not full keeps its width, so that nothing beside it moves.
    list.style.minWidth = RibbonDom.rem(bound.columns * 78.0 + (bound.columns - 1) * 4)
    ControlView.enable(up, enabled && row > 0)
    ControlView.enable(down, enabled && row < rows - 1)

  private var enabled = true

  private def unfold(byKeys: Boolean): Unit =
    parts.popups.toggle(element, list, byKeys, bound.name)(
      new CatalogueContent(bound.gallery, bound.extra, parts)
    )

  def refresh(): Unit =
    val state = bound.gallery.state
    val now   = bound.gallery.entries
    val moved = state.current != shown
    if !(now eq entries) || moved || state.enabled != enabled then
      entries = now
      shown = state.current
      enabled = state.enabled
      // The current style is in sight after the selection moved to another.
      if moved then shown.foreach(index => row = index / bound.columns)
      row = math.min(row, rows - 1)
      draw()
      ControlView.enable(element, enabled)
      ControlView.enable(list, enabled)
      ControlView.enable(all, enabled)

  private val keys = new FieldState:
    def editing: Boolean                       = false
    def key(event: dom.KeyboardEvent): Boolean =
      val opens = event.key == "Enter" || event.key == " "
      if opens && enabled then unfold(byKeys = true)
      opens

  val stops: Vector[Stop] = Vector(
    new Stop(
      bound.id,
      bound.name,
      list,
      element,
      () => if enabled then unfold(byKeys = true),
      Some(() => if enabled then unfold(byKeys = true)),
      TipPlace.Corner,
      bound.items,
      Some(keys)
    )
  )

/** An input of the panel: reached by the arrow keys it is a cell they pass over; a character, `F2`,
  * Enter or a click starts editing (9.3).
  */
private[ribbon] abstract class EditedField(parts: RibbonParts) extends FieldState:

  def input: dom.html.Input

  /** The text the input has while it is not edited. */
  def shown: String

  /** Sets what was typed. */
  def commit(text: String): Either[EditorError, Unit]

  /** A key while the text is edited, before the field's own. */
  def own(event: dom.KeyboardEvent): Boolean = false

  private var edited = false

  def editing: Boolean = edited

  def start(): Unit =
    edited = true
    RibbonDom.set(input, "data-state", "edit")
    input.select()

  /** Back to a cell, with the value as it is. */
  def end(): Unit =
    edited = false
    RibbonDom.set(input, "data-state", "cell")
    input.value = shown

  def attach(): Unit =
    RibbonDom.set(input, "data-state", "cell")
    // The first click selects the text as a whole, the next one puts a caret into it: the browser's
    // own answer to the first would take the selection away again after the click.
    input.addEventListener(
      "mousedown",
      (event: dom.MouseEvent) =>
        if !edited && !input.disabled then
          event.preventDefault()
          input.focus()
          start()
    )
    input.addEventListener("focus", (_: dom.Event) => if !edited then input.setSelectionRange(0, 0))
    // A cell's text stands until it is edited: no key deletes it, nothing is pasted into it. An input
    // method begins the editing with what it composes.
    input.addEventListener(
      "compositionstart",
      (_: dom.Event) => if !edited && !input.disabled then start()
    )
    input.addEventListener(
      "beforeinput",
      (event: dom.Event) => if !edited then event.preventDefault()
    )
    // Leaving the field by the pointer or with Tab sets what was typed, as the toolbar's fields do.
    input.addEventListener(
      "blur",
      (_: dom.Event) =>
        if edited then
          val typed = input.value
          edited = false
          RibbonDom.set(input, "data-state", "cell")
          if typed != shown then parts.perform(byKeys = false)(commit(typed))
          input.value = shown
    )

  def key(event: dom.KeyboardEvent): Boolean =
    if event.isComposing then true
    else if edited then
      if own(event) then true
      else
        event.key match
          case "Enter" =>
            val typed = input.value
            edited = false
            parts.perform(byKeys = true)(commit(typed))
            end()
            true
          case "Escape" =>
            end()
            input.setSelectionRange(0, 0)
            true
          case "Tab" => false
          // The caret's keys, the characters and the input's own shortcuts are the text's.
          case _ =>
            event.stopPropagation()
            false
    else if input.disabled then false
    else
      event.key match
        case "Enter" | "F2" =>
          start()
          true
        case key if key.length == 1 && !event.metaKey && (event.ctrlKey == event.altKey) =>
          // AltGr types characters too, and may arrive as Ctrl+Alt.
          // The character replaces the text, which is selected now.
          start()
          event.stopPropagation()
          false
        case _ => false

/** A font or a size: a box to type in, with the suggestions in a list (5.3).
  *
  * @param wide
  *   its width in pixels where that is not the control's own: the line's (8.2)
  */
private[ribbon] final class FieldView(
    bound: BoundControl.Field,
    parts: RibbonParts,
    wide: Option[Double] = None
) extends ControlView(bound):

  private val make = parts.make

  val element: dom.html.Element = make.element("span", "field")
  element.style.width = RibbonDom.rem(wide.getOrElse(bound.width))

  private val box = make.element("input").asInstanceOf[dom.html.Input]
  box.`type` = "text"
  Vector(
    "role"          -> "combobox",
    "aria-label"    -> bound.name,
    "aria-haspopup" -> "listbox",
    "aria-expanded" -> "false",
    "autocomplete"  -> "off",
    "spellcheck"    -> "false",
    "tabindex"      -> "-1",
    "data-command"  -> bound.id
  ).foreach((name, value) => box.setAttribute(name, value))
  if bound.value.kind == ValueKind.FontSize then box.setAttribute("inputmode", "decimal")
  element.appendChild(box)

  private val list = make.button()
  list.setAttribute("aria-label", parts.word("ribbon-list-of", bound.name))
  list.setAttribute("data-menu", bound.id)
  list.appendChild(make.icon("keyboard_arrow_down", 16))
  RibbonParts.onClick(list)(event => unfold(RibbonParts.byKeys(event)))
  element.appendChild(list)

  private val edited = new EditedField(parts):
    def input: dom.html.Input                           = box
    def shown: String                                   = bound.value.state.current.getOrElse("")
    def commit(text: String): Either[EditorError, Unit] = bound.value.commit(text.trim)
  edited.attach()

  private def unfold(byKeys: Boolean): Unit =
    if !box.disabled then
      val labels = bound.value.suggestions
      parts.popups.toggle(element, box, byKeys, bound.name)(
        new ListContent(
          bound.id,
          labels,
          bound.value.state.current.map(labels.indexOf(_)).filter(_ >= 0),
          parts,
          element.getBoundingClientRect().width - 14,
          font = bound.value.kind == ValueKind.FontFamily
        )((index, byKeys) =>
          if edited.editing then edited.end()
          parts.perform(byKeys)(bound.value.commit(labels(index)))
        )
      )

  def refresh(): Unit =
    val state = bound.value.state
    if box.disabled != !state.enabled then box.disabled = !state.enabled
    ControlView.enable(box, state.enabled)
    ControlView.enable(list, state.enabled)
    if !edited.editing then
      val text = state.current.getOrElse("")
      if box.value != text then box.value = text

  val stops: Vector[Stop] = Vector(
    new Stop(
      bound.id,
      bound.name,
      box,
      element,
      () =>
        box.focus()
        edited.start()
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
private[ribbon] final class StepperView(
    bound: BoundControl.Stepper,
    parts: RibbonParts,
    line: Boolean = false
) extends ControlView(bound):

  private val make   = parts.make
  private val number = bound.number

  val element: dom.html.Element = make.element("div", "stepper")
  // Without a drawing the caption stands in the line as well: a number alone says nothing.
  private val drawn = if line then bound.icon else None
  drawn match
    case Some(icon) => element.appendChild(make.icon(icon, 20, "stepper-icon"))
    case None       =>
      val caption = make.span(bound.caption, "caption")
      caption.setAttribute("aria-hidden", "true")
      element.appendChild(caption)

  private val frame = make.element("span", "field")
  frame.style.width = RibbonDom.rem(if line then LineForm.StepperWidth else bound.width - 50)
  element.appendChild(frame)

  private val box = make.element("input").asInstanceOf[dom.html.Input]
  box.`type` = "text"
  Vector(
    "role"         -> "spinbutton",
    "aria-label"   -> bound.name,
    "autocomplete" -> "off",
    "spellcheck"   -> "false",
    "tabindex"     -> "-1",
    "inputmode"    -> "decimal",
    "data-command" -> bound.id
  ).foreach((name, value) => box.setAttribute(name, value))
  frame.appendChild(box)

  private val steps = make.element("span", "steps")
  frame.appendChild(steps)

  private def step(icon: String, key: String, up: Boolean): dom.html.Button =
    val made = make.button()
    made.setAttribute("aria-label", parts.word(key, bound.name))
    made.setAttribute("data-step", if up then "up" else "down")
    made.appendChild(make.icon(icon, 13))
    RibbonParts.onClick(made)(_ => go(up, byKeys = false))
    steps.appendChild(made)
    made

  private val higher = step("keyboard_arrow_up", "ribbon-step-up", up = true)
  private val lower  = step("keyboard_arrow_down", "ribbon-step-down", up = false)

  private val edited = new EditedField(parts):
    def input: dom.html.Input                           = box
    def shown: String                                   = value
    def commit(text: String): Either[EditorError, Unit] = bound.commit(text)
    override def own(event: dom.KeyboardEvent): Boolean = event.key match
      case "ArrowUp"   => go(up = true, byKeys = true); true
      case "ArrowDown" => go(up = false, byKeys = true); true
      case _           => false
  edited.attach()

  private def value: String = number.state().current.fold("")(number.show)

  // A step from what stands there, typed or set. In the edited field the keys go on in it.
  private def go(up: Boolean, byKeys: Boolean): Unit =
    val state = number.state()
    if state.enabled then
      val from =
        if edited.editing then number.parse(box.value.trim).orElse(state.current) else state.current
      if byKeys then
        number.set(number.next(from, up)): Unit
        box.value = value
        box.select()
      else
        if edited.editing then edited.end()
        parts.perform(byKeys = false)(number.set(number.next(from, up)))

  def refresh(): Unit =
    val state = number.state()
    if box.disabled != !state.enabled then box.disabled = !state.enabled
    ControlView.enable(box, state.enabled)
    ControlView.enable(higher, state.enabled && state.current.forall(_ < number.max))
    ControlView.enable(lower, state.enabled && state.current.forall(_ > number.min))
    RibbonDom.set(box, "aria-valuenow", state.current.map(_.toString))
    RibbonDom.set(box, "aria-valuetext", state.current.map(number.show))
    if !edited.editing then
      val text = state.current.fold("")(number.show)
      if box.value != text then box.value = text

  val stops: Vector[Stop] = Vector(
    new Stop(
      bound.id,
      bound.name,
      box,
      element,
      () =>
        box.focus()
        edited.start()
      ,
      field = Some(edited)
    )
  )

/** A choice the panel draws as one button per option, in the single line (8.2): one button that
  * wears the current option's drawing and opens all of them as a menu.
  */
private[ribbon] final class CurrentView(bound: BoundControl.Choice, parts: RibbonParts)
    extends ControlView(bound):

  private val make = parts.make

  val element: dom.html.Button = make.button("small", "small--menu")
  element.setAttribute("aria-label", bound.name)
  element.setAttribute("data-menu", bound.id)
  element.setAttribute("aria-haspopup", "menu")
  element.setAttribute("aria-expanded", "false")

  private val drawing = make.element("span", "current")
  drawing.setAttribute("aria-hidden", "true")
  element.appendChild(drawing)
  element.appendChild(make.arrow())
  RibbonParts.onClick(element)(event => unfold(RibbonParts.byKeys(event)))

  private def unfold(byKeys: Boolean): Unit =
    if element.getAttribute("aria-disabled") != "true" then
      parts.popups.toggle(element, element, byKeys, bound.name)(MenuContent(bound.menu, parts))

  private var shown = Option.empty[String]

  def refresh(): Unit =
    val state = bound.choice.state
    ControlView.enable(element, state.enabled || MenuLines.available(bound.extra))
    // The choice's own drawing where the selection holds several of its options, or none.
    val icon = state.current
      .flatMap(bound.choice.options.lift)
      .flatMap(_.icon)
      .orElse(bound.choice.icon)
      .orElse(bound.choice.options.headOption.flatMap(_.icon))
    if icon != shown || drawing.firstChild == null then
      shown = icon
      while drawing.firstChild != null do drawing.removeChild(drawing.firstChild)
      icon match
        case Some(name) => drawing.appendChild(make.icon(name, 20))
        case None       => drawing.textContent = bound.name.take(2)

  val stops: Vector[Stop] = Vector(
    new Stop(
      bound.id,
      bound.name,
      element,
      element,
      () => unfold(byKeys = true),
      Some(() => unfold(byKeys = true)),
      holds = LineForm.holds(bound)
    )
  )

/** The styles in the single line (8.2): a list that shows the current one and opens the gallery
  * whole, with its previews.
  */
private[ribbon] final class GalleryListView(bound: BoundControl.Gallery, parts: RibbonParts)
    extends ControlView(bound):

  val element: dom.html.Button = parts.make.button("dropdown")
  element.setAttribute("role", "combobox")
  element.setAttribute("aria-label", bound.name)
  element.setAttribute("aria-haspopup", "listbox")
  element.setAttribute("aria-expanded", "false")
  element.setAttribute("data-menu", bound.id)

  private val shown = parts.make.span("")
  element.appendChild(shown)
  element.appendChild(parts.make.icon("keyboard_arrow_down", 16))
  RibbonParts.onClick(element)(event => unfold(RibbonParts.byKeys(event)))

  private def unfold(byKeys: Boolean): Unit =
    if element.getAttribute("aria-disabled") != "true" then
      parts.popups.toggle(element, element, byKeys, bound.name)(
        new CatalogueContent(bound.gallery, bound.extra, parts)
      )

  def refresh(): Unit =
    val state = bound.gallery.state
    ControlView.enable(element, state.enabled)
    val text = state.current.flatMap(bound.gallery.entries.lift).fold("")(_.label)
    if shown.textContent != text then shown.textContent = text

  val stops: Vector[Stop] = Vector(
    new Stop(
      bound.id,
      bound.name,
      element,
      element,
      () => unfold(byKeys = true),
      Some(() => unfold(byKeys = true)),
      holds = bound.items
    )
  )
