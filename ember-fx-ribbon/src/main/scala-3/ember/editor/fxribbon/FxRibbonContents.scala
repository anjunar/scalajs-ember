package ember.editor.fxribbon

import ember.editor.core.EditorError
import ember.editor.ribbon.*
import javafx.geometry.Pos
import javafx.scene.{AccessibleRole, Node}
import javafx.scene.control as jfxc
import javafx.scene.input.{KeyCode, KeyEvent, MouseEvent}
import javafx.scene.layout.{GridPane, HBox, Priority, Region, StackPane, VBox}
import javafx.scene.paint.Color

/** What the ribbon's controls and popups ask of the ribbon around them: the twin of the browser's.
  */
private[fxribbon] trait FxRibbonParts:

  def make: FxRibbonNodes
  def model: RibbonModel
  def popups: FxRibbonPopups

  /** Where a command's dialog opens. */
  def host: RibbonHost

  final def word(key: String): String               = model.words.word(key)
  final def word(key: String, name: String): String = word(key).replace("%s", name)

  /** Runs a command: closes the popups, shows why it was refused, reads the states again. Run by
    * the keyboard it gives the focus back to the document; the pointer never took it.
    */
  def perform(byKeys: Boolean)(run: => Either[EditorError, Unit]): Unit

  /** Sets what was typed into a field that the focus has left: it stays where it went. */
  def settle(run: => Either[EditorError, Unit]): Unit

/** Entries one above the other that the arrow keys walk: a menu, a list. */
private[fxribbon] abstract class FxEntryContent(parts: FxRibbonParts) extends FxPopupContent:

  private var made = Vector.empty[(String, String, jfxc.Button)]

  val node: VBox = new VBox()

  /** The entries' buttons by id. */
  def entries: Vector[(String, jfxc.Button)] = made.map((id, _, button) => id -> button)

  /** The entry the focus starts on. */
  protected def start: Option[jfxc.Button]

  def focus(): Unit = start.orElse(made.headOption.map(_._3)).foreach(_.requestFocus())

  /** Runs an entry by its id. */
  def press(id: String): Unit =
    made.find(_._1 == id).foreach(_._3.fire())

  def key(event: KeyEvent): Boolean =
    val buttons     = made.map(_._3)
    val at          = buttons.indexWhere(FxRibbonNodes.hasFocus)
    def go(to: Int) =
      buttons.lift(Math.floorMod(to, math.max(1, buttons.size))).foreach(_.requestFocus())
      true
    event.getCode match
      case KeyCode.DOWN                    => go(at + 1)
      case KeyCode.UP                      => go(if at < 0 then -1 else at - 1)
      case KeyCode.HOME | KeyCode.PAGE_UP  => go(0)
      case KeyCode.END | KeyCode.PAGE_DOWN => go(-1)
      case KeyCode.ENTER                   =>
        buttons.lift(at).foreach(_.fire())
        true
      case code
          if (code.isLetterKey || code.isDigitKey) && !event.isShortcutDown && !event.isAltDown =>
        // The next entry that begins with the letter.
        val wanted = code.getChar.toLowerCase
        val order  = made.drop(at + 1) ++ made.take(at + 1)
        order.find(_._2.toLowerCase.startsWith(wanted)).foreach(_._3.requestFocus())
        true
      case _ => false

  /** An entry: what stands before its label, the label and the keys that do the same. */
  protected def entry(
      role: AccessibleRole,
      id: String,
      label: String,
      before: Option[Node],
      shortcut: Option[String] = None,
      enabled: Boolean = true
  )(run: Boolean => Unit): jfxc.Button =
    val button = parts.make.button("ember-ribbon-entry")
    button.setAccessibleRole(role)
    button.setAccessibleText(label)
    button.getProperties.put(FxEditorRibbon.CommandKey, id)
    val place = new StackPane()
    val side  = 18 * FxRibbonNodes.unit
    place.setMinSize(side, side)
    place.setPrefSize(side, side)
    before.foreach(place.getChildren.add(_))
    val box = new HBox(
      10 * FxRibbonNodes.unit,
      place,
      parts.make.text(label, "ember-ribbon-entry-label"),
      FxRibbonNodes.grow()
    )
    shortcut.foreach(keys => box.getChildren.add(parts.make.text(keys, "ember-ribbon-entry-keys")))
    box.setAlignment(Pos.CENTER_LEFT)
    box.setMouseTransparent(true)
    button.setGraphic(box)
    button.setMaxWidth(Double.MaxValue)
    button.available = enabled
    // The graphic is at least as wide as the entry, so that the keys stand at its end.
    box.minWidthProperty.bind(button.widthProperty.subtract(20 * FxRibbonNodes.unit))
    FxRibbonNodes.onAction(button)(run)
    node.getChildren.add(button)
    made :+= (id, label, button)
    button

  protected def mark(on: Boolean): Option[Node] =
    if on then parts.make.icon("check", 18).map(accent) else None

  private def accent(icon: Region): Node =
    icon.getStyleClass.add("ember-ribbon-mark")
    icon

/** A menu of commands, options and toggles (docs/RIBBON-PLAN.md, 10.2): the lines as the core reads
  * them from the editor's items, or the ribbon's own.
  */
private[fxribbon] final class FxMenuContent private (lines: Vector[MenuLine], parts: FxRibbonParts)
    extends FxEntryContent(parts):

  node.setAccessibleRole(AccessibleRole.CONTEXT_MENU)

  private var current = Option.empty[jfxc.Button]

  lines.foreach {
    case MenuLine.Separator =>
      val rule = new Region()
      rule.getStyleClass.add("ember-ribbon-rule")
      node.getChildren.add(rule)
    case MenuLine.Header(label) =>
      node.getChildren.add(parts.make.text(label, "ember-ribbon-title"))
    case line: MenuLine.Entry =>
      def icon               = line.icon.flatMap(parts.make.icon(_, 18))
      val (role, before, on) = line.mark match
        case MenuMark.Plain          => (AccessibleRole.MENU_ITEM, icon, false)
        case MenuMark.Radio(current) => (AccessibleRole.RADIO_MENU_ITEM, mark(current), current)
        case MenuMark.Check(pressed) =>
          val on = pressed == "true"
          (AccessibleRole.CHECK_MENU_ITEM, if on then mark(true) else icon, on)
      val made = entry(role, line.id, line.label, before, line.shortcut, line.enabled)(byKeys =>
        parts.perform(byKeys)(line.run(parts.host))
      )
      made.pseudoClassStateChanged(FxRibbonNodes.Selected, on)
      if on && role == AccessibleRole.RADIO_MENU_ITEM then current = Some(made)
  }

  protected def start: Option[jfxc.Button] = current

private[fxribbon] object FxMenuContent:

  /** The menu of a control's entries, read now. */
  def apply(bound: Vector[BoundEntry], parts: FxRibbonParts): FxMenuContent =
    new FxMenuContent(MenuLines.of(bound, parts.model.words.shortcut), parts)

  /** A menu of lines that are no items of the editor: the ribbon's own. */
  def of(lines: Vector[MenuLine], parts: FxRibbonParts): FxMenuContent =
    new FxMenuContent(lines, parts)

/** The values of a field or the options of a list (5.3): the current one is checked. */
private[fxribbon] final class FxListContent(
    id: String,
    labels: Vector[String],
    current: Option[Int],
    parts: FxRibbonParts,
    width: Double,
    font: Boolean = false
)(choose: (Int, Boolean) => Unit)
    extends FxEntryContent(parts):

  node.setAccessibleRole(AccessibleRole.LIST_VIEW)
  node.setMinWidth(width)

  labels.zipWithIndex.foreach { (label, index) =>
    val on   = current.contains(index)
    val made = entry(AccessibleRole.LIST_ITEM, s"$id:$index", label, mark(on))(byKeys =>
      choose(index, byKeys)
    )
    made.pseudoClassStateChanged(FxRibbonNodes.Selected, on)
    if font then
      made.lookupAll(".ember-ribbon-entry-label").forEach {
        case text: jfxc.Label => text.setStyle(s"-fx-font-family: \"${label.replace("\"", "")}\"")
        case _                => ()
      }
  }

  protected def start: Option[jfxc.Button] = current.flatMap(entries.lift).map(_._2)

/** Buttons in rows that the four arrows walk: swatches, a gallery, symbols. */
private[fxribbon] abstract class FxRowsContent(parts: FxRibbonParts) extends FxPopupContent:

  /** The buttons, row by row, with the entries of a menu as rows of one. */
  protected def rows: Vector[Vector[jfxc.ButtonBase]]

  protected def start: Option[jfxc.ButtonBase]

  def focus(): Unit = start.orElse(rows.iterator.flatten.nextOption()).foreach(_.requestFocus())

  def key(event: KeyEvent): Boolean =
    val now = rows
    val row = now.indexWhere(_.exists(FxRibbonNodes.hasFocus))
    if row < 0 || event.isShortcutDown || event.isAltDown then false
    else
      val column                             = now(row).indexWhere(FxRibbonNodes.hasFocus)
      def go(row: Int, column: Int): Boolean =
        now
          .lift(row)
          .foreach(cells => cells(math.max(0, math.min(column, cells.size - 1))).requestFocus())
        true
      event.getCode match
        case KeyCode.RIGHT =>
          if column + 1 < now(row).size then go(row, column + 1) else go(row + 1, 0)
        case KeyCode.LEFT =>
          if column > 0 then go(row, column - 1) else go(row - 1, Int.MaxValue)
        case KeyCode.DOWN  => go(row + 1, column)
        case KeyCode.UP    => go(row - 1, column)
        case KeyCode.HOME  => go(row, 0)
        case KeyCode.END   => go(row, Int.MaxValue)
        case KeyCode.ENTER =>
          now(row)(column).fire()
          true
        case _ => false

  protected def rule(): Region =
    val made = new Region()
    made.getStyleClass.add("ember-ribbon-rule")
    made

  /** The menu entries under a grid or a gallery, as rows of one. */
  protected def under(box: VBox, extra: Vector[BoundEntry]): Vector[Vector[jfxc.ButtonBase]] =
    if extra.isEmpty then Vector.empty
    else
      val menu = FxMenuContent(extra, parts)
      box.getChildren.addAll(rule(), menu.node)
      menu.entries.map((_, button) => Vector(button))

/** The swatches of a colour (10.3): none, the palette or the item's own colours, the ones used
  * last, and the platform's colour dialog.
  */
private[fxribbon] final class FxSwatchContent(
    control: BoundControl.Colour,
    parts: FxRibbonParts,
    more: Boolean => Unit
) extends FxRowsContent(parts):

  import FxRibbonNodes.unit

  private val make = parts.make

  val node: VBox = new VBox()
  node.setAccessibleRole(AccessibleRole.LIST_VIEW)
  node.setAccessibleText(control.name)

  private val state   = control.colour.state
  private var started = Option.empty[jfxc.ButtonBase]

  private def line(id: String, label: String, before: Node)(
      choose: Boolean => Unit
  ): jfxc.Button =
    val made  = make.button("ember-ribbon-entry")
    val place = new StackPane(before)
    place.setMinSize(18 * unit, 18 * unit)
    val box = new HBox(10 * unit, place, make.text(label, "ember-ribbon-entry-label"))
    box.setAlignment(Pos.CENTER_LEFT)
    box.setMouseTransparent(true)
    box.minWidthProperty.bind(made.widthProperty.subtract(20 * unit))
    made.setGraphic(box)
    made.setMaxWidth(Double.MaxValue)
    made.setAccessibleText(label)
    made.getProperties.put(FxEditorRibbon.CommandKey, id)
    FxRibbonNodes.onAction(made)(choose)
    node.getChildren.add(made)
    made

  private def pick(rgb: Int)(byKeys: Boolean): Unit =
    parts.perform(byKeys) {
      val done = control.colour.set(Some(rgb))
      if done.isRight then parts.model.usedColour(control, rgb)
      done
    }

  private def swatches(colours: Vector[Vector[Int]]): Vector[Vector[jfxc.ButtonBase]] =
    val grid = new GridPane()
    grid.getStyleClass.add("ember-ribbon-swatches")
    node.getChildren.add(grid)
    colours.zipWithIndex.map { (row, y) =>
      row.zipWithIndex.map { (rgb, x) =>
        val made    = make.button("ember-ribbon-swatch")
        val current = state.current.contains(Some(rgb))
        val name    = Palette.name(rgb, parts.word(_))
        made.setAccessibleRole(AccessibleRole.LIST_ITEM)
        made.setAccessibleText(name)
        made.setTooltip(new jfxc.Tooltip(name))
        made.getProperties.put(FxEditorRibbon.ValueKey, BoundColours.hex(rgb))
        made.setStyle(s"-ember-ribbon-swatch: ${BoundColours.hex(rgb)}")
        made.pseudoClassStateChanged(FxRibbonNodes.Selected, current)
        if current then
          // A ring alone is no help to someone who cannot tell the colours apart.
          make.icon("check", 16).foreach { check =>
            check.getStyleClass.add(
              if Palette.isLight(rgb) then "ember-ribbon-dark-mark" else "ember-ribbon-light-mark"
            )
            made.setGraphic(check)
          }
          if started.isEmpty then started = Some(made)
        FxRibbonNodes.onAction(made)(pick(rgb))
        grid.add(made, x, y)
        made
      }
    }

  private val none = control.colour.none.toVector.map { label =>
    val patch = new StackPane()
    patch.getStyleClass.add("ember-ribbon-auto")
    if control.offers == ColourChoice.Suggested then
      patch.getStyleClass.add("ember-ribbon-no-colour")
    val made = line(s"${control.id}:none", label, patch)(byKeys =>
      parts.perform(byKeys)(control.colour.set(None))
    )
    made.pseudoClassStateChanged(FxRibbonNodes.Selected, state.current.contains(None))
    node.getChildren.add(rule())
    Vector[jfxc.ButtonBase](made)
  }

  private val offered = swatches(control.offers match
    case ColourChoice.Tints     => Palette.rows.map(_.map(_.rgb))
    case ColourChoice.Suggested => control.colour.suggestions.grouped(8).toVector)

  private val recent =
    val used = parts.model.recentColours(control)
    if used.isEmpty then Vector.empty
    else
      node.getChildren.add(make.text(parts.word("ribbon-recent"), "ember-ribbon-title"))
      swatches(Vector(used))

  private val others =
    node.getChildren.add(rule())
    line(
      s"${control.id}:more",
      parts.word("ribbon-more-colours"),
      make.icon("palette", 18).getOrElse(new Region())
    )(more)

  protected val rows: Vector[Vector[jfxc.ButtonBase]] =
    none ++ offered ++ recent :+ Vector(others)

  protected def start: Option[jfxc.ButtonBase] = started

private[fxribbon] object BoundColours:

  def hex(rgb: Int): String = f"#${rgb & 0xffffff}%06x"

  /** A colour written with six hexadecimal digits, or with three. */
  def parse(text: String): Option[Int] =
    val digits = text.trim.stripPrefix("#")
    val six    = if digits.length == 3 then digits.flatMap(c => s"$c$c") else digits
    Option.when(six.length == 6 && six.forall(Character.digit(_, 16) >= 0))(
      Integer.parseInt(six, 16)
    )

/** Any colour (10.3): its value as a page or a style names it, and hue, saturation and brightness.
  * JavaFX has a colour picker and no colour dialog one could open by itself.
  */
private[fxribbon] final class FxMixerContent(
    parts: FxRibbonParts,
    named: String,
    initial: Int,
    chosen: (Int, Boolean) => Unit
) extends FxPopupContent:

  import FxRibbonNodes.unit

  val node: VBox = new VBox(8 * unit)
  node.getStyleClass.add("ember-ribbon-mixer")
  node.setAccessibleText(named)

  private val patch = new StackPane()
  patch.getStyleClass.add("ember-ribbon-mixed")
  private val value = new FxRibbonInput()
  value.setAccessibleText(parts.word("ribbon-colour-value"))
  private val frame = new HBox(value)
  frame.getStyleClass.add("ember-ribbon-field")
  HBox.setHgrow(value, Priority.ALWAYS)
  HBox.setHgrow(frame, Priority.ALWAYS)
  private val use = parts.make.button("ember-ribbon-use")
  use.setText(parts.word("ok"))
  use.setContentDisplay(jfxc.ContentDisplay.TEXT_ONLY)
  FxRibbonNodes.onAction(use)(byKeys => colour.foreach(chosen(_, byKeys)))
  node.getChildren.add(new HBox(8 * unit, patch, frame, use))

  private var writing = false

  private def slider(key: String, most: Double): jfxc.Slider =
    val made = new jfxc.Slider(0, most, 0)
    made.setAccessibleText(parts.word(key))
    made.setBlockIncrement(most / 50)
    made.setFocusTraversable(false)
    made.valueProperty.addListener((_, _, _) => if !writing then mixed())
    node.getChildren.add(
      new VBox(2 * unit, parts.make.text(parts.word(key), "ember-ribbon-title"), made)
    )
    made

  private val hue        = slider("ribbon-hue", 360)
  private val saturation = slider("ribbon-saturation", 1)
  private val brightness = slider("ribbon-brightness", 1)

  private def colour: Option[Int] = BoundColours.parse(value.getText)

  private def mixed(): Unit =
    val mixed                    = Color.hsb(hue.getValue, saturation.getValue, brightness.getValue)
    def part(value: Double): Int = math.round(value * 255).toInt
    val rgb = (part(mixed.getRed) << 16) | (part(mixed.getGreen) << 8) | part(mixed.getBlue)
    value.setText(BoundColours.hex(rgb))
    paint(rgb)

  private def paint(rgb: Int): Unit =
    patch.setStyle(s"-ember-ribbon-swatch: ${BoundColours.hex(rgb)}")

  private def show(rgb: Int): Unit =
    writing = true
    val shown = FxRibbonNodes.colour(rgb)
    hue.setValue(shown.getHue)
    saturation.setValue(shown.getSaturation)
    brightness.setValue(shown.getBrightness)
    writing = false
    paint(rgb)

  value.edited = true
  value.setText(BoundColours.hex(initial))
  show(initial)
  value.textProperty.addListener((_, _, text) =>
    if FxRibbonNodes.hasFocus(value) then BoundColours.parse(text).foreach(show)
  )

  private val order = Vector[Node](value, hue, saturation, brightness, use)

  def focus(): Unit =
    value.requestFocus()
    value.selectAll()

  def key(event: KeyEvent): Boolean = event.getCode match
    case KeyCode.TAB =>
      val at = order.indexWhere(FxRibbonNodes.hasFocus)
      order(Math.floorMod(at + (if event.isShiftDown then -1 else 1), order.size)).requestFocus()
      true
    case KeyCode.ENTER =>
      colour.foreach(chosen(_, true))
      true
    case _ => false

private[fxribbon] object FxRibbonPreview:

  /** A gallery's cell: the preview and the entry's name. */
  def of(make: FxRibbonNodes, entry: BoundPreview, current: Boolean): jfxc.Button =
    val made = make.button("ember-ribbon-preview")
    val grow = new Region()
    VBox.setVgrow(grow, Priority.ALWAYS)
    val box = new VBox(
      make.sample(entry.preview),
      grow,
      make.text(entry.label, "ember-ribbon-preview-name")
    )
    box.setMouseTransparent(true)
    box.prefWidthProperty.bind(made.widthProperty.subtract(16 * FxRibbonNodes.unit))
    box.prefHeightProperty.bind(made.heightProperty.subtract(13 * FxRibbonNodes.unit))
    box.setMinWidth(0)
    made.setGraphic(box)
    made.setAccessibleRole(AccessibleRole.LIST_ITEM)
    made.setAccessibleText(entry.label)
    made.pseudoClassStateChanged(FxRibbonNodes.Selected, current)
    made

/** A gallery whole: every entry with its preview, and the entries under it (10.4). */
private[fxribbon] final class FxCatalogueContent(
    gallery: BoundGallery,
    extra: Vector[BoundEntry],
    parts: FxRibbonParts
) extends FxRowsContent(parts):

  val node: VBox = new VBox()

  private val grid = new GridPane()
  grid.getStyleClass.add("ember-ribbon-catalogue")
  grid.setAccessibleRole(AccessibleRole.LIST_VIEW)
  grid.setAccessibleText(gallery.name)
  node.getChildren.add(grid)

  private val state = gallery.state
  private val cells = gallery.entries.zipWithIndex.map { (entry, index) =>
    val made = FxRibbonPreview.of(parts.make, entry, state.current.contains(index))
    made.getProperties.put(FxEditorRibbon.ValueKey, index.toString)
    FxRibbonNodes.onAction(made)(byKeys => parts.perform(byKeys)(gallery.choose(index)))
    grid.add(made, index % 3, index / 3)
    made
  }

  protected val rows: Vector[Vector[jfxc.ButtonBase]] =
    cells.grouped(3).toVector ++ under(node, extra)

  protected def start: Option[jfxc.ButtonBase] = state.current.flatMap(cells.lift)

/** The symbols: the ones used last, then all of them (10.4). */
private[fxribbon] final class FxSymbolContent(
    gallery: BoundGallery,
    extra: Vector[BoundEntry],
    parts: FxRibbonParts
) extends FxRowsContent(parts):

  val node: VBox = new VBox()

  private val entries = gallery.entries

  private def cell(symbol: String): Option[jfxc.Button] =
    val index = entries.indexWhere(_.label == symbol)
    Option.when(index >= 0) {
      val made = parts.make.button("ember-ribbon-symbol")
      made.setText(symbol)
      made.setContentDisplay(jfxc.ContentDisplay.TEXT_ONLY)
      made.setAccessibleRole(AccessibleRole.LIST_ITEM)
      made.setAccessibleText(parts.word("ribbon-symbol", symbol))
      made.getProperties.put(FxEditorRibbon.ValueKey, symbol)
      FxRibbonNodes.onAction(made)(byKeys =>
        parts.perform(byKeys) {
          val done = gallery.choose(index)
          if done.isRight then parts.model.usedSymbol(symbol)
          done
        }
      )
      made
    }

  private def grid(title: String, symbols: Vector[String]): Vector[Vector[jfxc.ButtonBase]] =
    node.getChildren.add(parts.make.text(parts.word(title), "ember-ribbon-title"))
    val made = new GridPane()
    made.getStyleClass.add("ember-ribbon-symbols")
    made.setAccessibleRole(AccessibleRole.LIST_VIEW)
    made.setAccessibleText(parts.word(title))
    node.getChildren.add(made)
    val cells = symbols.flatMap(cell)
    cells.zipWithIndex.foreach((button, at) =>
      made.add(button, at % Symbols.Columns, at / Symbols.Columns)
    )
    cells.grouped(Symbols.Columns).toVector

  private val recent = grid("ribbon-recent", parts.model.recentSymbols.take(Symbols.Columns))
  private val all    = grid("ribbon-all-symbols", entries.map(_.label))

  protected val rows: Vector[Vector[jfxc.ButtonBase]] = recent ++ all ++ under(node, extra)

  protected def start: Option[jfxc.ButtonBase] = None

/** The grid to pick rows and columns from (10.5). */
private[fxribbon] final class FxPickerContent(control: BoundControl.Grid, parts: FxRibbonParts)
    extends FxRowsContent(parts):

  private val columns = control.grid.columns
  private val count   = control.grid.rows

  val node: VBox = new VBox()

  private val size = parts.make.text(control.name, "ember-ribbon-grid-size")
  node.getChildren.add(size)

  private val grid = new GridPane()
  grid.getStyleClass.add("ember-ribbon-picker")
  node.getChildren.add(grid)

  private val cells: Vector[Vector[jfxc.Button]] = Vector.tabulate(count, columns) {
    (row, column) =>
      val made = parts.make.button("ember-ribbon-cell")
      made.setAccessibleRole(AccessibleRole.LIST_ITEM)
      made.setAccessibleText(shown(row + 1, column + 1))
      made.getProperties.put(FxEditorRibbon.ValueKey, s"${row + 1}x${column + 1}")
      FxRibbonNodes.onAction(made)(byKeys =>
        parts.perform(byKeys)(control.grid.choose(row + 1, column + 1))
      )
      made.focusedProperty.addListener((_, _, focused) =>
        if focused then extend(row + 1, column + 1)
      )
      grid.add(made, column, row)
      made
  }

  // Columns first, as German and English both say it.
  private def shown(rows: Int, columns: Int): String =
    parts.word("ribbon-grid-size", s"$columns × $rows")

  private def extend(rows: Int, columns: Int): Unit =
    size.setText(if rows == 0 then control.name else shown(rows, columns))
    for (line, row) <- cells.zipWithIndex; (cell, column) <- line.zipWithIndex do
      cell.pseudoClassStateChanged(FxRibbonNodes.Selected, row < rows && column < columns)

  // The pointer draws the rectangle to where it is, also in the gaps between two cells.
  grid.addEventFilter(
    MouseEvent.ANY,
    (event: MouseEvent) =>
      val kind = event.getEventType
      if kind == MouseEvent.MOUSE_MOVED || kind == MouseEvent.MOUSE_DRAGGED then
        cells.flatten
          .find { cell =>
            val box = cell.getBoundsInParent
            event.getX < box.getMaxX && event.getY < box.getMaxY
          }
          .foreach { cell =>
            extend(GridPane.getRowIndex(cell) + 1, GridPane.getColumnIndex(cell) + 1)
          }
      else if kind == MouseEvent.MOUSE_EXITED && !node.isFocusWithin then extend(0, 0)
  )

  protected val rows: Vector[Vector[jfxc.ButtonBase]] = cells ++ under(node, control.extra)

  protected def start: Option[jfxc.ButtonBase] = None
