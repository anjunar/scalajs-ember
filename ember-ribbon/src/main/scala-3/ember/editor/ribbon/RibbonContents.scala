package ember.editor.ribbon

import ember.editor.core.EditorError
import org.scalajs.dom

import scala.scalajs.js

/** What the ribbon's controls and popups ask of the ribbon around them. */
private[ribbon] trait RibbonParts:

  def make: RibbonDom
  def model: RibbonModel
  def popups: RibbonPopups

  /** Where a command's dialog opens. */
  def host: RibbonHost

  final def word(key: String): String               = model.words.word(key)
  final def word(key: String, name: String): String = word(key).replace("%s", name)

  /** Runs a command: closes the popups, shows why it was refused, reads the states again. Run by
    * the keyboard it gives the focus back to the document; the pointer never took it.
    */
  def perform(byKeys: Boolean)(run: => Either[EditorError, Unit]): Unit

  /** Puts the focus into the document. */
  def leave(): Unit

private[ribbon] object RibbonParts:

  /** Whether the keyboard made a click: a pointer's click counts its presses. */
  def byKeys(event: dom.MouseEvent): Boolean =
    event.asInstanceOf[js.Dynamic].detail.asInstanceOf[Int] == 0

  def onClick(button: dom.html.Element)(listener: dom.MouseEvent => Unit): Unit =
    button.addEventListener(
      "click",
      (event: dom.MouseEvent) =>
        if button.getAttribute("aria-disabled") != "true" then listener(event)
    )

/** Entries one above the other that the arrow keys walk: a menu, a list. */
private[ribbon] abstract class EntryContent(parts: RibbonParts) extends PopupContent:

  protected def entries: Vector[dom.html.Button]

  /** The entry the focus starts on. */
  protected def start: Option[dom.html.Button]

  def focus(): Unit = start.orElse(entries.headOption).foreach { entry =>
    entry.focus()
    entry.asInstanceOf[js.Dynamic].scrollIntoView(js.Dynamic.literal(block = "nearest")): Unit
  }

  def key(event: dom.KeyboardEvent): Boolean =
    val at          = entries.indexWhere(_ eq event.target)
    def go(to: Int) = entries.lift(Math.floorMod(to, math.max(1, entries.size))).foreach(_.focus())
    val plain       = !event.ctrlKey && !event.metaKey && !event.altKey
    event.key match
      case "ArrowDown"                                   => go(at + 1); true
      case "ArrowUp"                                     => go(if at < 0 then -1 else at - 1); true
      case "Home" | "PageUp"                             => go(0); true
      case "End" | "PageDown"                            => go(-1); true
      case key if key.length == 1 && key != " " && plain =>
        // The next entry that begins with the letter.
        val wanted = key.toLowerCase
        val order  = entries.drop(at + 1) ++ entries.take(at + 1)
        order
          .find(_.getAttribute("data-label").toLowerCase.startsWith(wanted))
          .foreach(_.focus())
        true
      case _ => false

  /** An entry's button: what stands before its label, the label and the keys that do the same. */
  protected def entry(
      role: String,
      id: String,
      label: String,
      before: Option[dom.Element],
      shortcut: Option[String] = None
  ): dom.html.Button =
    val made = parts.make.button("entry")
    made.setAttribute("role", role)
    made.setAttribute("data-command", id)
    made.setAttribute("data-label", label)
    made.appendChild(before.getOrElse(parts.make.element("span", "mark")))
    made.appendChild(parts.make.span(label))
    shortcut.foreach { keys =>
      val shown = parts.make.span(keys, "keys")
      shown.setAttribute("aria-hidden", "true")
      made.appendChild(shown)
      made.setAttribute("aria-label", label)
    }
    made

  protected def mark(on: Boolean): dom.Element =
    if on then parts.make.icon("check", 18, "mark") else parts.make.element("span", "mark")

/** A menu of commands, options and toggles (10.2): the lines as the core reads them from the
  * editor's items, or the ribbon's own.
  */
private[ribbon] final class MenuContent private (
    lines: Vector[MenuLine],
    parts: RibbonParts,
    within: Option[dom.html.Element]
) extends EntryContent(parts):

  // A menu under a grid or a gallery goes into that one's element.
  val element: dom.html.Element = within.getOrElse(parts.make.element("div"))
  element.setAttribute("role", "menu")

  protected val entries: Vector[dom.html.Button] = lines.flatMap {
    case MenuLine.Separator =>
      val rule = parts.make.element("div", "rule")
      rule.setAttribute("role", "separator")
      element.appendChild(rule)
      None
    case MenuLine.Header(label) =>
      element.appendChild(parts.make.span(label, "title"))
      None
    case line: MenuLine.Entry =>
      val (role, checked, before) = line.mark match
        case MenuMark.Plain =>
          ("menuitem", None, line.icon.map(parts.make.icon(_, 18)))
        case MenuMark.Radio(current) =>
          ("menuitemradio", Some(current.toString), Some(mark(current)))
        case MenuMark.Check(pressed) =>
          (
            "menuitemcheckbox",
            Some(pressed),
            if pressed == "true" then Some(mark(true)) else line.icon.map(parts.make.icon(_, 18))
          )
      val made = entry(role, line.id, line.label, before, line.shortcut)
      RibbonDom.set(made, "aria-checked", checked)
      if !line.enabled then made.setAttribute("aria-disabled", "true")
      parts.model.words.ariaShortcut(line.id).foreach(made.setAttribute("aria-keyshortcuts", _))
      RibbonParts.onClick(made)(event =>
        parts.perform(RibbonParts.byKeys(event))(line.run(parts.host))
      )
      element.appendChild(made)
      Some(made)
  }

  protected def start: Option[dom.html.Button] =
    entries.find(entry =>
      entry.getAttribute("role") == "menuitemradio" && entry.getAttribute("aria-checked") == "true"
    )

private[ribbon] object MenuContent:

  /** The menu of a control's entries, read now. */
  def apply(
      bound: Vector[BoundEntry],
      parts: RibbonParts,
      within: Option[dom.html.Element] = None
  ): MenuContent =
    new MenuContent(MenuLines.of(bound, parts.model.words.shortcut), parts, within)

  /** A menu of lines that are no items of the editor: the ribbon's own. */
  def of(lines: Vector[MenuLine], parts: RibbonParts): MenuContent =
    new MenuContent(lines, parts, None)

/** The values of a field or the options of a list (5.3): the current one is checked. */
private[ribbon] final class ListContent(
    id: String,
    labels: Vector[String],
    current: Option[Int],
    parts: RibbonParts,
    width: Double,
    font: Boolean = false
)(choose: (Int, Boolean) => Unit)
    extends EntryContent(parts):

  val element: dom.html.Element = parts.make.element("div", "list")
  element.setAttribute("role", "listbox")
  element.style.minWidth = s"${width}px"

  protected val entries: Vector[dom.html.Button] = labels.zipWithIndex.map { (label, index) =>
    val made = entry("option", s"$id:$index", label, Some(mark(current.contains(index))))
    made.setAttribute("aria-selected", current.contains(index).toString)
    if font then
      made.lastElementChild.asInstanceOf[dom.html.Element].style.fontFamily =
        s"\"${label.replace("\"", "")}\", sans-serif"
    RibbonParts.onClick(made)(event => choose(index, RibbonParts.byKeys(event)))
    element.appendChild(made)
    made
  }

  protected def start: Option[dom.html.Button] = current.flatMap(entries.lift)

/** Buttons in rows that the four arrows walk: swatches, a gallery, symbols. */
private[ribbon] abstract class RowsContent extends PopupContent:

  /** The buttons, row by row, with the entries of a menu as rows of one. */
  protected def rows: Vector[Vector[dom.html.Button]]

  protected def start: Option[dom.html.Button]

  def focus(): Unit =
    start.orElse(rows.iterator.flatten.nextOption()).foreach(_.focus())

  def key(event: dom.KeyboardEvent): Boolean =
    val row = rows.indexWhere(_.exists(_ eq event.target))
    if row < 0 || event.ctrlKey || event.metaKey || event.altKey then false
    else
      val column                          = rows(row).indexWhere(_ eq event.target)
      def go(row: Int, column: Int): Unit =
        rows
          .lift(row)
          .foreach(cells => cells(math.max(0, math.min(column, cells.size - 1))).focus())
      event.key match
        case "ArrowRight" =>
          if column + 1 < rows(row).size then go(row, column + 1) else go(row + 1, 0)
          true
        case "ArrowLeft" =>
          if column > 0 then go(row, column - 1) else go(row - 1, Int.MaxValue)
          true
        case "ArrowDown" => go(row + 1, column); true
        case "ArrowUp"   => go(row - 1, column); true
        case "Home"      => go(row, 0); true
        case "End"       => go(row, Int.MaxValue); true
        case _           => false

/** The swatches of a colour (10.3): none, the palette or the item's own colours, the ones used
  * last, and the platform's colour dialog.
  */
private[ribbon] final class SwatchContent(
    control: BoundControl.Colour,
    parts: RibbonParts,
    more: Boolean => Unit
) extends RowsContent:

  private val make = parts.make

  val element: dom.html.Element = make.element("div")
  element.setAttribute("role", "group")

  private val state   = control.colour.state
  private var started = Option.empty[dom.html.Button]

  private def line(id: String, label: String, before: dom.Element)(
      choose: Boolean => Unit
  ): dom.html.Button =
    val made = make.button("entry")
    made.setAttribute("data-command", id)
    made.appendChild(before)
    made.appendChild(make.span(label))
    RibbonParts.onClick(made)(event => choose(RibbonParts.byKeys(event)))
    element.appendChild(made)
    made

  private def rule(): Unit = element.appendChild(make.element("div", "rule")): Unit

  private def pick(rgb: Int)(byKeys: Boolean): Unit =
    parts.perform(byKeys) {
      val done = control.colour.set(Some(rgb))
      if done.isRight then parts.model.usedColour(control, rgb)
      done
    }

  private def swatches(colours: Vector[Vector[(Int, String)]], named: String) =
    val columns = colours.map(_.size).maxOption.getOrElse(0)
    val grid    = make.element("div", "swatches")
    grid.setAttribute("role", "grid")
    grid.setAttribute("aria-label", named)
    grid.style.setProperty("grid-template-columns", s"repeat($columns, max-content)")
    element.appendChild(grid)
    colours.map { row =>
      val line = make.element("div")
      line.setAttribute("role", "row")
      line.style.display = "contents"
      grid.appendChild(line)
      row.map { (rgb, name) =>
        val made    = make.button("swatch")
        val current = state.current.contains(Some(rgb))
        made.setAttribute("role", "gridcell")
        made.setAttribute("aria-label", name)
        made.setAttribute("title", name)
        made.setAttribute("aria-selected", current.toString)
        made.setAttribute("data-colour", RibbonDom.hex(rgb))
        made.style.backgroundColor = RibbonDom.hex(rgb)
        if current then
          // A ring alone is no help to someone who cannot tell the colours apart.
          val check = make.icon("check", 16)
          check.setAttribute("style", s"color: ${if Palette.isLight(rgb) then "#000" else "#fff"}")
          made.appendChild(check)
          if started.isEmpty then started = Some(made)
        RibbonParts.onClick(made)(event => pick(rgb)(RibbonParts.byKeys(event)))
        line.appendChild(made)
        made
      }
    }

  private def named(rgb: Int): String = Palette.name(rgb, parts.word(_))

  private val none = control.colour.none.map { label =>
    val patch = make.element("span", "auto")
    if control.offers == ColourChoice.Suggested then
      patch.classList.add(RibbonDom.part("auto--none"))
    val made = line(s"${control.id}:none", label, patch)(byKeys =>
      parts.perform(byKeys)(control.colour.set(None))
    )
    if state.current.contains(None) then
      made.classList.add(RibbonDom.part("entry--current"))
      made.setAttribute("aria-pressed", "true")
    rule()
    Vector(made)
  }

  private val offered =
    val colours = control.offers match
      case ColourChoice.Tints     => Palette.rows.map(_.map(_.rgb))
      case ColourChoice.Suggested => control.colour.suggestions.grouped(8).toVector
    swatches(colours.map(_.map(rgb => rgb -> named(rgb))), control.name)

  private val recent =
    val used = parts.model.recentColours(control)
    if used.isEmpty then Vector.empty
    else
      element.appendChild(make.span(parts.word("ribbon-recent"), "title"))
      swatches(Vector(used.map(rgb => rgb -> named(rgb))), parts.word("ribbon-recent"))

  private val others =
    rule()
    line(s"${control.id}:more", parts.word("ribbon-more-colours"), make.icon("palette", 18))(more)

  protected val rows: Vector[Vector[dom.html.Button]] =
    none.toVector ++ offered ++ recent :+ Vector(others)

  protected def start: Option[dom.html.Button] = started

/** A gallery whole: every entry with its preview, and the entries under it (10.4). */
private[ribbon] final class CatalogueContent(
    gallery: BoundGallery,
    extra: Vector[BoundEntry],
    parts: RibbonParts
) extends RowsContent:

  private val make = parts.make

  val element: dom.html.Element = make.element("div")

  private val grid = make.element("div", "catalogue")
  grid.setAttribute("role", "listbox")
  grid.setAttribute("aria-label", gallery.name)
  grid.style.setProperty("grid-template-columns", "repeat(3, max-content)")
  element.appendChild(grid)

  private val state = gallery.state
  private val cells = gallery.entries.zipWithIndex.map { (entry, index) =>
    val made = RibbonPreview.of(make, entry, state.current.contains(index))
    made.setAttribute("data-value", index.toString)
    RibbonParts.onClick(made)(event =>
      parts.perform(RibbonParts.byKeys(event))(gallery.choose(index))
    )
    grid.appendChild(made)
    made
  }

  private val below = UnderContent.of(element, extra, parts)

  protected val rows: Vector[Vector[dom.html.Button]] =
    cells.grouped(3).toVector ++ below

  protected def start: Option[dom.html.Button] = state.current.flatMap(cells.lift)

private[ribbon] object RibbonPreview:

  /** A gallery's cell: the preview and the entry's name. */
  def of(make: RibbonDom, entry: BoundPreview, current: Boolean): dom.html.Button =
    val made = make.button("preview")
    made.setAttribute("role", "option")
    made.setAttribute("aria-label", entry.label)
    made.setAttribute("title", entry.label)
    made.setAttribute("aria-selected", current.toString)
    made.appendChild(make.sample(entry.preview))
    made.appendChild(make.span(entry.label, "name"))
    made

/** The menu entries under a grid or a gallery, as rows of one. */
private[ribbon] object UnderContent:

  def of(
      element: dom.html.Element,
      extra: Vector[BoundEntry],
      parts: RibbonParts
  ): Vector[Vector[dom.html.Button]] =
    if extra.isEmpty then Vector.empty
    else
      val rule = parts.make.element("div", "rule")
      val menu = parts.make.element("div")
      element.appendChild(rule)
      element.appendChild(menu)
      MenuContent(extra, parts, Some(menu)): Unit
      menu.children.toVector.collect { case entry: dom.html.Button => Vector(entry) }

/** The symbols: the ones used last, then all of them (10.4). */
private[ribbon] final class SymbolContent(
    gallery: BoundGallery,
    extra: Vector[BoundEntry],
    parts: RibbonParts
) extends RowsContent:

  private val make = parts.make

  val element: dom.html.Element = make.element("div")

  private val entries = gallery.entries

  private def cell(symbol: String): Option[dom.html.Button] =
    val index = entries.indexWhere(_.label == symbol)
    Option.when(index >= 0) {
      val made = make.button("symbol")
      made.setAttribute("role", "option")
      made.setAttribute("aria-label", parts.word("ribbon-symbol", symbol))
      made.setAttribute("data-value", symbol)
      made.textContent = symbol
      RibbonParts.onClick(made)(event =>
        parts.perform(RibbonParts.byKeys(event)) {
          val done = gallery.choose(index)
          if done.isRight then parts.model.usedSymbol(symbol)
          done
        }
      )
      made
    }

  private def grid(title: String, symbols: Vector[String]) =
    element.appendChild(make.span(parts.word(title), "title"))
    val made = make.element("div", "symbols")
    made.setAttribute("role", "listbox")
    made.setAttribute("aria-label", parts.word(title))
    made.style.setProperty("grid-template-columns", s"repeat(${Symbols.Columns}, max-content)")
    element.appendChild(made)
    val cells = symbols.flatMap(cell)
    cells.foreach(made.appendChild(_))
    cells.grouped(Symbols.Columns).toVector

  private val recent = grid("ribbon-recent", parts.model.recentSymbols.take(Symbols.Columns))
  private val all    = grid("ribbon-all-symbols", entries.map(_.label))
  private val below  = UnderContent.of(element, extra, parts)

  protected val rows: Vector[Vector[dom.html.Button]] = recent ++ all ++ below

  protected def start: Option[dom.html.Button] = None

/** The grid to pick rows and columns from (10.5). */
private[ribbon] final class PickerContent(control: BoundControl.Grid, parts: RibbonParts)
    extends PopupContent:

  private val make    = parts.make
  private val columns = control.grid.columns
  private val count   = control.grid.rows

  val element: dom.html.Element = make.element("div")

  private val size = make.span(control.name, "size")
  size.setAttribute("aria-live", "polite")
  element.appendChild(size)

  private val grid = make.element("div", "picker")
  grid.setAttribute("role", "grid")
  grid.setAttribute("aria-label", control.name)
  grid.style.setProperty("grid-template-columns", s"repeat($columns, max-content)")
  element.appendChild(grid)

  private val cells: Vector[Vector[dom.html.Button]] = Vector.tabulate(count) { row =>
    val line = make.element("div")
    line.setAttribute("role", "row")
    line.style.display = "contents"
    grid.appendChild(line)
    Vector.tabulate(columns) { column =>
      val made = make.button("cell")
      made.setAttribute("role", "gridcell")
      made.setAttribute("aria-label", shown(row + 1, column + 1))
      made.setAttribute("aria-selected", "false")
      made.setAttribute("data-value", s"${row + 1}x${column + 1}")
      RibbonParts.onClick(made)(event => choose(row + 1, column + 1, RibbonParts.byKeys(event)))
      line.appendChild(made)
      made
    }
  }

  private val below = UnderContent.of(element, control.extra, parts)

  // Columns first, as German and English both say it.
  private def shown(rows: Int, columns: Int): String =
    parts.word("ribbon-grid-size", s"$columns × $rows")

  private var picked = (0, 0)

  private def extend(rows: Int, columns: Int): Unit =
    if picked != (rows, columns) then
      picked = (rows, columns)
      size.textContent = if rows == 0 then control.name else shown(rows, columns)
      for (line, row) <- cells.zipWithIndex; (cell, column) <- line.zipWithIndex do
        RibbonDom.set(cell, "aria-selected", (row < rows && column < columns).toString)

  private def choose(rows: Int, columns: Int, byKeys: Boolean): Unit =
    parts.perform(byKeys)(control.grid.choose(rows, columns))

  // The pointer, and a finger that stays down, draw the rectangle to where they are.
  grid.addEventListener(
    "pointermove",
    (event: dom.PointerEvent) =>
      val here = grid.getBoundingClientRect()
      cells.flatten
        .find { cell =>
          val box = cell.getBoundingClientRect()
          event.clientX < box.right && event.clientY < box.bottom
        }
        .filter(_ => event.clientX <= here.right + 8 && event.clientY <= here.bottom + 8)
        .foreach { cell =>
          val row = cells.indexWhere(_.contains(cell))
          extend(row + 1, cells(row).indexOf(cell) + 1)
        }
  )
  grid.addEventListener(
    "pointerup",
    (event: dom.PointerEvent) =>
      // A finger that was dragged lifts over another cell than it went down on: no click comes.
      if event.pointerType == "touch" && picked != (0, 0) then
        choose(picked._1, picked._2, byKeys = false)
  )
  grid.addEventListener(
    "pointerleave",
    (_: dom.PointerEvent) =>
      if !grid.contains(element.ownerDocument.asInstanceOf[dom.HTMLDocument].activeElement)
      then extend(0, 0)
  )

  def focus(): Unit =
    extend(1, 1)
    cells.head.head.focus()

  def key(event: dom.KeyboardEvent): Boolean =
    val (row, column) =
      val at = cells.indexWhere(_.exists(_ eq event.target))
      (at, if at < 0 then -1 else cells(at).indexWhere(_ eq event.target))
    def go(nextRow: Int, nextColumn: Int): Boolean =
      val r = math.max(0, math.min(count - 1, nextRow))
      val c = math.max(0, math.min(columns - 1, nextColumn))
      extend(r + 1, c + 1)
      cells(r)(c).focus()
      true
    if row >= 0 then
      event.key match
        case "ArrowRight"                                      => go(row, column + 1)
        case "ArrowLeft"                                       => go(row, column - 1)
        case "ArrowDown" if row == count - 1 && below.nonEmpty =>
          extend(0, 0)
          below.head.head.focus()
          true
        case "ArrowDown" => go(row + 1, column)
        case "ArrowUp"   => go(row - 1, column)
        case "Home"      => go(row, 0)
        case "End"       => go(row, columns - 1)
        case _           => false
    else if event.key == "ArrowUp" && below.headOption.exists(_.exists(_ eq event.target)) then
      go(count - 1, 0)
    else false
