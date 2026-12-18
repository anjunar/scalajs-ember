package ember.editor.fxribbon

import ember.editor.core.EditorError
import ember.editor.ribbon.*
import javafx.geometry.{Insets, Pos}
import javafx.scene.{AccessibleRole, Node}
import javafx.scene.control as jfxc
import javafx.scene.input.{KeyCode, KeyEvent}
import javafx.scene.layout.{HBox, Region, StackPane, VBox}

/** Where a key tip lies on its control (docs/RIBBON-PLAN.md, 9.5; canvas "Tastentipps"). */
private[fxribbon] enum FxTipPlace:
  case Centre, Start, Launcher, Corner

/** A place the keyboard's focus stands on in the panel: a control, or an option of one. The twin of
  * the browser's.
  *
  * @param node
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
private[fxribbon] final class FxStop(
    val id: String,
    val name: String,
    val node: Node,
    val box: Node,
    val press: () => Unit,
    val unfold: Option[() => Unit] = None,
    val tip: FxTipPlace = FxTipPlace.Centre,
    val holds: Vector[String] = Vector.empty,
    val field: Option[FxFieldState] = None
):
  def enabled: Boolean = node match
    case control: FxAvailable => control.available
    case _                    => true

/** The two states of a field in the panel (9.3): a cell the arrow keys pass over, and a text being
  * edited.
  */
private[fxribbon] trait FxFieldState:

  /** A key pressed in the field; answers whether the field used it. */
  def key(event: KeyEvent): Boolean

  /** Whether the text has the keys. */
  def editing: Boolean

/** A control of the panel, drawn. */
private[fxribbon] abstract class FxControlView(val control: BoundControl):
  def node: Node
  def stops: Vector[FxStop]
  def refresh(): Unit

private[fxribbon] object FxControlView:

  import FxRibbonNodes.unit

  /** Draws a control.
    *
    * @param line
    *   whether it stands in the single line: then in the form the line gives it ([[LineForm]]),
    *   small whatever its size in the panel (8.2)
    */
  def of(control: BoundControl, parts: FxRibbonParts, line: Boolean = false): FxControlView =
    if line then inLine(control, parts) else inPanel(control, parts)

  private def button(
      c: BoundControl.Button,
      size: ControlSize,
      parts: FxRibbonParts,
      line: Boolean
  ): FxControlView =
    val made = new FxCommandButton(c.command, c.label, size, parts, line = line)
    // The way out of the tab's context is the one command the panel points to (6.2).
    if c.leaves then made.node.getStyleClass.add("ember-ribbon-leave")
    view(c, made.node, Vector(made.stop), () => made.refresh())

  private def menu(
      c: BoundControl.Menu,
      size: ControlSize,
      parts: FxRibbonParts,
      line: Boolean
  ): FxControlView =
    new FxMenuView(
      c,
      c.icon,
      size,
      parts,
      () => MenuLines.available(c.entries),
      () => FxMenuContent(c.entries, parts),
      line
    )

  private def options(
      c: BoundControl.Choice,
      size: ControlSize,
      parts: FxRibbonParts,
      line: Boolean
  ): FxControlView =
    new FxMenuView(
      c,
      c.choice.icon,
      size,
      parts,
      () => c.choice.state.enabled || MenuLines.available(c.extra),
      () => FxMenuContent(c.menu, parts),
      line
    )

  private def gallery(
      c: BoundControl.GalleryButton,
      size: ControlSize,
      parts: FxRibbonParts,
      line: Boolean
  ): FxControlView =
    new FxMenuView(
      c,
      c.gallery.icon,
      size,
      parts,
      () => c.gallery.state.enabled,
      () =>
        if c.form == GalleryForm.Symbols then new FxSymbolContent(c.gallery, c.extra, parts)
        else new FxCatalogueContent(c.gallery, c.extra, parts),
      line
    )

  private def grid(
      c: BoundControl.Grid,
      size: ControlSize,
      parts: FxRibbonParts,
      line: Boolean
  ): FxControlView =
    new FxMenuView(
      c,
      c.icon,
      size,
      parts,
      () => c.grid.state().enabled,
      () => new FxPickerContent(c, parts),
      line
    )

  private def inPanel(control: BoundControl, parts: FxRibbonParts): FxControlView = control match
    case c: BoundControl.Button => button(c, c.size, parts, line = false)
    case c: BoundControl.Split  => new FxSplitView(c, parts)
    case c: BoundControl.Menu   => menu(c, c.size, parts, line = false)
    case c: BoundControl.Choice =>
      c.form match
        case ChoiceForm.Segmented | ChoiceForm.RadioLarge => new FxOptionsView(c, parts)
        case ChoiceForm.Dropdown                          => new FxDropdownView(c, parts)
        case ChoiceForm.MenuButton                        => options(c, c.size, parts, line = false)
    case c: BoundControl.Field         => new FxFieldView(c, parts)
    case c: BoundControl.Colour        => new FxColourView(c, parts)
    case c: BoundControl.Gallery       => new FxGalleryView(c, parts)
    case c: BoundControl.GalleryButton => gallery(c, c.size, parts, line = false)
    case c: BoundControl.Grid          => grid(c, c.size, parts, line = false)
    case c: BoundControl.Stepper       => new FxStepperView(c, parts)
    case c: BoundControl.Check         => new FxCheckView(c, parts)
    case c: BoundControl.Heading       =>
      view(c, parts.make.text(c.name, "ember-ribbon-heading"), Vector.empty, () => ())
    case c: BoundControl.Separator =>
      val line = new Region()
      line.getStyleClass.add("ember-ribbon-separator")
      view(c, line, Vector.empty, () => ())

  // The forms of the single line: the core says which, this draws it.
  private def inLine(control: BoundControl, parts: FxRibbonParts): FxControlView =
    import ControlSize.{Medium, Small}
    (LineForm.of(control), control) match
      // A command without a drawing is its label.
      case (LineForm.Button, c: BoundControl.Button) =>
        button(c, if c.command.icon.isDefined then Small else Medium, parts, line = true)
      case (LineForm.Split, c: BoundControl.Split) => new FxSplitView(c, parts, Some(Small), true)
      case (LineForm.Menu, c: BoundControl.Menu)   => menu(c, Small, parts, line = true)
      case (LineForm.Menu, c: BoundControl.Choice) => options(c, Small, parts, line = true)
      case (LineForm.Menu, c: BoundControl.GalleryButton) => gallery(c, Small, parts, line = true)
      case (LineForm.Menu, c: BoundControl.Grid)          => grid(c, Small, parts, line = true)
      case (LineForm.Current, c: BoundControl.Choice)     => new FxCurrentView(c, parts)
      case (LineForm.List, c: BoundControl.Choice)        => new FxDropdownView(c, parts, true)
      case (LineForm.List, c: BoundControl.Gallery)       => new FxGalleryListView(c, parts)
      case (LineForm.Field, c: BoundControl.Field)        =>
        new FxFieldView(c, parts, Some(LineForm.fieldWidth(c.value.kind)))
      case (LineForm.Stepper, c: BoundControl.Stepper) => new FxStepperView(c, parts, line = true)
      case (LineForm.Colour, c: BoundControl.Colour)   => new FxColourView(c, parts, line = true)
      // A check box is in the line what it is in the panel.
      case _ => inPanel(control, parts)

  private def view(
      control: BoundControl,
      made: Node,
      places: Vector[FxStop],
      read: () => Unit
  ): FxControlView = new FxControlView(control):
    def node: Node            = made
    def stops: Vector[FxStop] = places
    def refresh(): Unit       = read()

  /** Fills a button: icon over label, icon beside label, or the icon alone, with the arrow of one
    * that opens something. In the single line the small button's drawing is the line's size.
    */
  def fill(
      button: jfxc.ButtonBase,
      icon: Option[String],
      label: String,
      size: ControlSize,
      menu: Boolean,
      make: FxRibbonNodes,
      line: Boolean = false
  ): Unit =
    val name = RibbonLabels.plain(label)
    button.setAccessibleText(name)
    size match
      case ControlSize.Large =>
        button.getStyleClass.add("ember-ribbon-large")
        button.setGraphic(make.large(icon, label, menu))
      case ControlSize.Medium =>
        button.getStyleClass.add("ember-ribbon-medium")
        button.setGraphic(make.medium(icon, name, menu))
      case ControlSize.Small =>
        button.getStyleClass.add(if menu then "ember-ribbon-small-menu" else "ember-ribbon-small")
        button.setGraphic(make.small(icon, name, menu, if line then LineIcon else 18))

  /** The size of a drawing in the single line, in pixels (12.3). */
  val LineIcon: Double = 20

  def tipOf(size: ControlSize): FxTipPlace =
    if size == ControlSize.Medium then FxTipPlace.Start else FxTipPlace.Centre

  /** The width of a node as it stands, in pixels. */
  def wide(node: Node): Double = node.getLayoutBounds.getWidth

  def fixed(region: Region, width: Double, height: Double): Unit =
    region.setMinSize(width * unit, height * unit)
    region.setPrefSize(width * unit, height * unit)
    region.setMaxSize(width * unit, height * unit)

/** A button over a command, a toggle or a dialog; the quick access buttons are the same. */
private[fxribbon] final class FxCommandButton(
    command: BoundCommand,
    label: String,
    size: ControlSize,
    parts: FxRibbonParts,
    plain: Boolean = false,
    line: Boolean = false
):

  // A command with a pressed state is a toggle button, which says so to a screen reader.
  val node: jfxc.ButtonBase & FxAvailable =
    if command.state.pressed.isDefined then parts.make.toggle() else parts.make.button()

  if plain then
    node.getStyleClass.add("ember-ribbon-quick")
    node.setAccessibleText(command.name)
    command.icon.flatMap(parts.make.icon(_, 18)).foreach(node.setGraphic(_))
  else FxControlView.fill(node, command.icon, label, size, menu = false, parts.make, line)
  node.getProperties.put(FxEditorRibbon.CommandKey, command.id)
  FxRibbonNodes.onAction(node)(byKeys => parts.perform(byKeys)(command.run(parts.host)))

  def refresh(): Unit =
    val state = command.state
    node.available = state.enabled
    node match
      case toggle: jfxc.ToggleButton =>
        toggle.setSelected(state.pressed.contains("true"))
        toggle.pseudoClassStateChanged(FxRibbonNodes.Mixed, state.pressed.contains("mixed"))
      case _ => ()

  val stop: FxStop = new FxStop(
    command.id,
    command.name,
    node,
    node,
    () => node.fire(),
    tip = if plain then FxTipPlace.Centre else FxControlView.tipOf(size)
  )

/** A button that runs its item and, joined to it, an arrow that opens related ones (10.2).
  *
  * @param sized
  *   the size it is drawn in where that is not the control's own: small in the single line
  */
private[fxribbon] final class FxSplitView(
    split: BoundControl.Split,
    parts: FxRibbonParts,
    sized: Option[ControlSize] = None,
    line: Boolean = false
) extends FxControlView(split):

  private val make  = parts.make
  private val size  = sized.getOrElse(split.size)
  private val large = size == ControlSize.Large

  private val main = make.button("ember-ribbon-main")
  main.getProperties.put(FxEditorRibbon.CommandKey, split.id)
  if large then
    main.setAccessibleText(split.name)
    main.getStyleClass.add("ember-ribbon-large-main")
    split.command.icon.flatMap(make.icon(_, 30)).foreach(main.setGraphic(_))
  else FxControlView.fill(main, split.command.icon, split.label, size, menu = false, make, line)
  FxRibbonNodes.onAction(main)(byKeys => parts.perform(byKeys)(split.command.run(parts.host)))

  private val more = make.button("ember-ribbon-more")
  more.setAccessibleRole(AccessibleRole.MENU_BUTTON)
  more.setAccessibleText(parts.word("ribbon-menu-of", split.name))
  more.getProperties.put(FxEditorRibbon.MenuKey, split.id)
  if large then
    more.getStyleClass.add("ember-ribbon-large-more")
    more.setGraphic(make.large(None, split.label, menu = true))
  else more.setGraphic(make.arrow())
  FxRibbonNodes.onAction(more)(unfold)

  val node: Region =
    if large then
      main.setMaxWidth(Double.MaxValue)
      more.setMaxWidth(Double.MaxValue)
      new VBox(main, more)
    else
      val row = new HBox(main, more)
      row.setAlignment(Pos.CENTER_LEFT)
      row
  node.getStyleClass.add("ember-ribbon-split")

  private def unfold(byKeys: Boolean): Unit =
    if more.available then parts.popups.toggle(node, byKeys)(FxMenuContent(split.menu, parts))

  def refresh(): Unit =
    main.available = split.command.state.enabled
    more.available = MenuLines.available(split.menu)

  val stops: Vector[FxStop] = Vector(
    new FxStop(
      split.id,
      split.name,
      main,
      node,
      () => unfold(byKeys = true),
      Some(() => unfold(byKeys = true)),
      FxControlView.tipOf(size),
      split.menu.flatMap(_.items)
    )
  )

/** A button that only opens something: a menu, a gallery, the grid. */
private[fxribbon] final class FxMenuView(
    bound: BoundControl,
    icon: Option[String],
    size: ControlSize,
    parts: FxRibbonParts,
    available: () => Boolean,
    content: () => FxPopupContent,
    line: Boolean = false
) extends FxControlView(bound):

  val node: FxRibbonButton = parts.make.button()
  FxControlView.fill(node, icon, bound.label, size, menu = true, parts.make, line)
  node.setAccessibleRole(AccessibleRole.MENU_BUTTON)
  node.getProperties.put(FxEditorRibbon.MenuKey, bound.id)
  FxRibbonNodes.onAction(node)(unfold)

  private def unfold(byKeys: Boolean): Unit =
    if node.available then parts.popups.toggle(node, byKeys)(content())

  def refresh(): Unit = node.available = available()

  val stops: Vector[FxStop] = Vector(
    new FxStop(
      bound.id,
      bound.name,
      node,
      node,
      () => unfold(byKeys = true),
      Some(() => unfold(byKeys = true)),
      FxControlView.tipOf(size),
      bound.items
    )
  )

/** One button per option of a choice: small ones in a row, or two large ones (the views). */
private[fxribbon] final class FxOptionsView(bound: BoundControl.Choice, parts: FxRibbonParts)
    extends FxControlView(bound):

  private val large = bound.form == ChoiceForm.RadioLarge

  val node: HBox = new HBox(FxRibbonNodes.unit)
  node.setAccessibleText(bound.name)

  private val buttons = bound.choice.options.zipWithIndex.map { (option, index) =>
    val made = parts.make.toggle()
    FxControlView.fill(
      made,
      option.icon,
      option.label,
      if large then ControlSize.Large else ControlSize.Small,
      menu = false,
      parts.make
    )
    made.setAccessibleRole(AccessibleRole.RADIO_BUTTON)
    made.getProperties.put(FxEditorRibbon.CommandKey, bound.id)
    made.getProperties.put(FxEditorRibbon.ValueKey, index.toString)
    FxRibbonNodes.onAction(made)(byKeys => parts.perform(byKeys)(bound.choice.choose(index)))
    node.getChildren.add(made)
    made
  }

  def refresh(): Unit =
    val state = bound.choice.state
    buttons.zipWithIndex.foreach { (button, index) =>
      button.available = state.enabled
      button.setSelected(state.current.contains(index))
    }

  val stops: Vector[FxStop] = buttons.zipWithIndex.map { (button, index) =>
    new FxStop(
      s"${bound.id}:$index",
      bound.choice.options(index).name,
      button,
      button,
      () => button.fire()
    )
  }

/** A list that shows the current option of a choice: a combo box one only selects from. In the
  * single line it has the line's width, and a longer name ends in an ellipsis.
  */
private[fxribbon] final class FxDropdownView(
    bound: BoundControl.Choice,
    parts: FxRibbonParts,
    line: Boolean = false
) extends FxControlView(bound):

  val node: FxRibbonButton = parts.make.button("ember-ribbon-dropdown")
  node.setAccessibleRole(AccessibleRole.COMBO_BOX)
  node.setAccessibleText(bound.name)
  node.getProperties.put(FxEditorRibbon.MenuKey, bound.id)

  private val shown = parts.make.text("", "ember-ribbon-dropdown-label")
  private val row   = new HBox(shown, FxRibbonNodes.grow())
  parts.make.icon("keyboard_arrow_down", 16).foreach(row.getChildren.add(_))
  row.setAlignment(Pos.CENTER_LEFT)
  row.setMouseTransparent(true)
  row.minWidthProperty.bind(node.widthProperty.subtract(11 * FxRibbonNodes.unit))
  if line then FxLineList.fit(node, row, shown)
  node.setGraphic(row)
  FxRibbonNodes.onAction(node)(unfold)

  private def unfold(byKeys: Boolean): Unit =
    if node.available then
      parts.popups.toggle(node, byKeys)(
        new FxListContent(
          bound.id,
          bound.choice.options.map(_.name),
          bound.choice.state.current,
          parts,
          FxControlView.wide(node) - 14 * FxRibbonNodes.unit
        )((index, byKeys) => parts.perform(byKeys)(bound.choice.choose(index)))
      )

  def refresh(): Unit =
    val state = bound.choice.state
    node.available = state.enabled
    shown.setText(state.current.flatMap(bound.choice.options.lift).fold("")(_.name))

  val stops: Vector[FxStop] = Vector(
    new FxStop(
      bound.id,
      bound.name,
      node,
      node,
      () => unfold(byKeys = true),
      Some(() => unfold(byKeys = true))
    )
  )

/** A check box over a toggle (5.3), drawn as the browser's. */
private[fxribbon] final class FxCheckView(bound: BoundControl.Check, parts: FxRibbonParts)
    extends FxControlView(bound):

  private val make = parts.make

  val node: FxRibbonToggle = make.toggle("ember-ribbon-check")
  node.setAccessibleRole(AccessibleRole.CHECK_BOX)
  node.setAccessibleText(bound.name)
  node.getProperties.put(FxEditorRibbon.CommandKey, bound.id)

  private val box = new StackPane()
  box.getStyleClass.add("ember-ribbon-box")
  private val row =
    new HBox(6 * FxRibbonNodes.unit, box, make.text(bound.name, "ember-ribbon-medium-label"))
  row.setAlignment(Pos.CENTER_LEFT)
  row.setMouseTransparent(true)
  node.setGraphic(row)
  FxRibbonNodes.onAction(node)(byKeys => parts.perform(byKeys)(bound.command.run(parts.host)))

  private var drawn = ""

  def refresh(): Unit =
    val state   = bound.command.state
    val checked = state.pressed.getOrElse("false")
    node.available = state.enabled
    node.setSelected(checked == "true")
    if drawn != checked then
      drawn = checked
      val icon = checked match
        case "true"  => "check_box"
        case "mixed" => "indeterminate_check_box"
        case _       => "check_box_outline_blank"
      box.getChildren.setAll(make.icon(icon, 18).getOrElse(new Region()))

  val stops: Vector[FxStop] = Vector(
    new FxStop(
      bound.id,
      bound.name,
      node,
      node,
      () => node.fire(),
      tip = FxTipPlace.Start
    )
  )

/** A colour: a glyph over a bar in the colour used last, which it applies, and the arrow to the
  * swatches (10.3).
  */
private[fxribbon] final class FxColourView(
    bound: BoundControl.Colour,
    parts: FxRibbonParts,
    line: Boolean = false
) extends FxControlView(bound):

  import FxRibbonNodes.unit

  private val make = parts.make

  private val main = make.button("ember-ribbon-main", "ember-ribbon-small", "ember-ribbon-colour")
  main.setAccessibleText(bound.name)
  main.getProperties.put(FxEditorRibbon.CommandKey, bound.id)
  private val bar = make.patch(0, if line then 17 else 16, 3)
  bar.setArcWidth(2 * unit)
  bar.setArcHeight(2 * unit)
  private val glyph = new VBox()
  glyph.setAlignment(Pos.CENTER)
  glyph.setMouseTransparent(true)
  bound.colour.icon
    .flatMap(make.icon(_, if line then 18 else 17))
    .foreach(glyph.getChildren.add(_))
  VBox.setMargin(bar, new Insets(-1 * unit, 0, 0, 0))
  glyph.getChildren.add(bar)
  main.setGraphic(glyph)
  FxRibbonNodes.onAction(main)(byKeys => apply(parts.model.colourOf(bound), byKeys))

  private def apply(colour: Int, byKeys: Boolean): Unit =
    parts.perform(byKeys) {
      val done = bound.colour.set(Some(colour))
      if done.isRight then parts.model.usedColour(bound, colour)
      done
    }

  private val more = make.button("ember-ribbon-more")
  more.setAccessibleRole(AccessibleRole.MENU_BUTTON)
  more.setAccessibleText(parts.word("ribbon-colours-of", bound.name))
  more.getProperties.put(FxEditorRibbon.MenuKey, bound.id)
  more.setGraphic(make.arrow())
  FxRibbonNodes.onAction(more)(unfold)

  val node: HBox = new HBox(main, more)
  node.getStyleClass.add("ember-ribbon-split")

  private def unfold(byKeys: Boolean): Unit =
    if more.available then
      parts.popups.toggle(node, byKeys)(new FxSwatchContent(bound, parts, others))

  // The colours beyond the swatches: JavaFX's own picker of them, in a popup of the ribbon.
  private def others(byKeys: Boolean): Unit =
    parts.popups.closeAll()
    parts.popups.open(node, byKeys)(
      new FxMixerContent(
        parts,
        bound.name,
        parts.model.colourOf(bound),
        (colour, byKeys) => apply(colour, byKeys)
      )
    )

  def refresh(): Unit =
    val on = bound.colour.state.enabled
    main.available = on
    more.available = on
    bar.setFill(FxRibbonNodes.colour(parts.model.colourOf(bound)))
    bar.setOpacity(if on then 1 else 0.4)

  val stops: Vector[FxStop] = Vector(
    new FxStop(
      bound.id,
      bound.name,
      main,
      node,
      () => unfold(byKeys = true),
      Some(() => unfold(byKeys = true))
    )
  )

/** The styles in the panel: previews, the two buttons that turn to the next row, and the one that
  * opens them all (10.4). For the keyboard it is one control, which opens the whole gallery.
  */
private[fxribbon] final class FxGalleryView(bound: BoundControl.Gallery, parts: FxRibbonParts)
    extends FxControlView(bound):

  import FxRibbonNodes.unit

  private val make = parts.make

  private val list = new FxFocusRow(4 * unit)
  list.getStyleClass.add("ember-ribbon-previews")
  list.setAccessibleRole(AccessibleRole.LIST_VIEW)
  list.setAccessibleText(bound.name)
  list.getProperties.put(FxEditorRibbon.MenuKey, bound.id)

  private val turn = new VBox(2 * unit)
  turn.setAlignment(Pos.CENTER)

  val node: HBox = new HBox(4 * unit, list, turn)
  node.getStyleClass.add("ember-ribbon-gallery")

  private def small(icon: String, label: String)(run: Boolean => Unit): FxRibbonButton =
    val made = make.button("ember-ribbon-turn")
    made.setAccessibleText(label)
    make.icon(icon, 16).foreach(made.setGraphic(_))
    FxRibbonNodes.onAction(made)(run)
    turn.getChildren.add(made)
    made

  private val up   = small("keyboard_arrow_up", parts.word("ribbon-gallery-up"))(_ => go(row - 1))
  private val down =
    small("keyboard_arrow_down", parts.word("ribbon-gallery-down"))(_ => go(row + 1))
  private val all =
    small("keyboard_double_arrow_down", parts.word("ribbon-gallery-open", bound.name))(unfold)
  all.getProperties.put(FxEditorRibbon.CommandKey, s"${bound.id}:open")

  private var entries            = Vector.empty[BoundPreview]
  private var row                = 0
  private var shown: Option[Int] = None
  private var enabled            = true

  private def rows: Int = math.max(1, (entries.size + bound.columns - 1) / bound.columns)

  private def go(to: Int): Unit =
    row = math.max(0, math.min(rows - 1, to))
    draw()

  private def draw(): Unit =
    val from = row * bound.columns
    list.getChildren.clear()
    entries.slice(from, from + bound.columns).zipWithIndex.foreach { (entry, at) =>
      val index = from + at
      val made  = FxRibbonPreview.of(make, entry, shown.contains(index))
      made.getProperties.put(FxEditorRibbon.ValueKey, index.toString)
      FxRibbonNodes.onAction(made)(byKeys => parts.perform(byKeys)(bound.gallery.choose(index)))
      list.getChildren.add(made)
    }
    // A last row that is not full keeps its width, so that nothing beside it moves.
    list.setMinWidth((bound.columns * 78.0 + (bound.columns - 1) * 4) * unit)
    list.setPrefWidth(list.getMinWidth)
    list.setOpacity(if enabled then 1 else 0.5)
    up.available = enabled && row > 0
    down.available = enabled && row < rows - 1
    all.available = enabled

  private def unfold(byKeys: Boolean): Unit =
    if enabled then
      parts.popups.toggle(node, byKeys)(new FxCatalogueContent(bound.gallery, bound.extra, parts))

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

  private val keys = new FxFieldState:
    def editing: Boolean              = false
    def key(event: KeyEvent): Boolean =
      val opens = event.getCode == KeyCode.ENTER || event.getCode == KeyCode.SPACE
      if opens then unfold(byKeys = true)
      opens

  val stops: Vector[FxStop] = Vector(
    new FxStop(
      bound.id,
      bound.name,
      list,
      node,
      () => unfold(byKeys = true),
      Some(() => unfold(byKeys = true)),
      FxTipPlace.Corner,
      bound.items,
      Some(keys)
    )
  )

/** A row that takes the keyboard's focus as one control: the gallery's previews. */
private[fxribbon] final class FxFocusRow(spacing: Double) extends HBox(spacing):
  setFocusTraversable(false)

/** A list of the single line: as wide as the line gives it, its text cut where it does not fit. */
private[fxribbon] object FxLineList:

  def fit(node: jfxc.ButtonBase, row: HBox, shown: jfxc.Label): Unit =
    node.getStyleClass.add("ember-ribbon-line-list")
    row.prefWidthProperty.bind(node.widthProperty.subtract(11 * FxRibbonNodes.unit))
    row.maxWidthProperty.bind(node.widthProperty.subtract(11 * FxRibbonNodes.unit))
    shown.setMinWidth(0)
    shown.setTextOverrun(jfxc.OverrunStyle.ELLIPSIS)

/** A choice the panel draws as one button per option, in the single line (8.2): one button that
  * wears the current option's drawing and opens all of them as a menu.
  */
private[fxribbon] final class FxCurrentView(bound: BoundControl.Choice, parts: FxRibbonParts)
    extends FxControlView(bound):

  private val make = parts.make

  val node: FxRibbonButton = make.button("ember-ribbon-small-menu")
  node.setAccessibleRole(AccessibleRole.MENU_BUTTON)
  node.setAccessibleText(bound.name)
  node.getProperties.put(FxEditorRibbon.MenuKey, bound.id)
  FxRibbonNodes.onAction(node)(unfold)

  private def unfold(byKeys: Boolean): Unit =
    if node.available then parts.popups.toggle(node, byKeys)(FxMenuContent(bound.menu, parts))

  private var shown: Option[Option[String]] = None

  def refresh(): Unit =
    val state = bound.choice.state
    node.available = state.enabled || MenuLines.available(bound.extra)
    // The choice's own drawing where the selection holds several of its options, or none.
    val icon = state.current
      .flatMap(bound.choice.options.lift)
      .flatMap(_.icon)
      .orElse(bound.choice.icon)
      .orElse(bound.choice.options.headOption.flatMap(_.icon))
    if !shown.contains(icon) then
      shown = Some(icon)
      node.setGraphic(make.small(icon, bound.name, menu = true, FxControlView.LineIcon))

  val stops: Vector[FxStop] = Vector(
    new FxStop(
      bound.id,
      bound.name,
      node,
      node,
      () => unfold(byKeys = true),
      Some(() => unfold(byKeys = true)),
      holds = LineForm.holds(bound)
    )
  )

/** The styles in the single line (8.2): a list that shows the current one and opens the gallery
  * whole, with its previews.
  */
private[fxribbon] final class FxGalleryListView(bound: BoundControl.Gallery, parts: FxRibbonParts)
    extends FxControlView(bound):

  val node: FxRibbonButton = parts.make.button("ember-ribbon-dropdown")
  node.setAccessibleRole(AccessibleRole.COMBO_BOX)
  node.setAccessibleText(bound.name)
  node.getProperties.put(FxEditorRibbon.MenuKey, bound.id)

  private val shown = parts.make.text("", "ember-ribbon-dropdown-label")
  private val row   = new HBox(shown, FxRibbonNodes.grow())
  parts.make.icon("keyboard_arrow_down", 16).foreach(row.getChildren.add(_))
  row.setAlignment(Pos.CENTER_LEFT)
  row.setMouseTransparent(true)
  row.minWidthProperty.bind(node.widthProperty.subtract(11 * FxRibbonNodes.unit))
  FxLineList.fit(node, row, shown)
  node.setGraphic(row)
  FxRibbonNodes.onAction(node)(unfold)

  private def unfold(byKeys: Boolean): Unit =
    if node.available then
      parts.popups.toggle(node, byKeys)(new FxCatalogueContent(bound.gallery, bound.extra, parts))

  def refresh(): Unit =
    val state = bound.gallery.state
    node.available = state.enabled
    shown.setText(state.current.flatMap(bound.gallery.entries.lift).fold("")(_.label))

  val stops: Vector[FxStop] = Vector(
    new FxStop(
      bound.id,
      bound.name,
      node,
      node,
      () => unfold(byKeys = true),
      Some(() => unfold(byKeys = true)),
      holds = bound.items
    )
  )
