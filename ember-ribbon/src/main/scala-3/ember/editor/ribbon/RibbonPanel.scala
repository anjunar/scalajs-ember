package ember.editor.ribbon

import org.scalajs.dom

import scala.scalajs.js

/** A group in one of its layouts, or as the one button it collapses to (docs/RIBBON-PLAN.md, 7.1).
  */
private[ribbon] final class LayoutView(
    val group: ResolvedGroup,
    layout: Option[ResolvedLayout],
    parts: RibbonParts
):

  private val make = parts.make

  val element: dom.html.Element = make.element("div", "group")
  element.setAttribute("role", "group")
  element.setAttribute("aria-label", group.name)
  element.setAttribute("data-group", group.id)
  element.setAttribute(
    "data-layout",
    layout.fold("collapsed")(group.layouts.indexOf(_).toString)
  )

  private val body = make.element("div", "body")
  element.appendChild(body)

  private var views = Vector.empty[ControlView]

  private def drawn(control: BoundControl): ControlView =
    val view = ControlView.of(control, parts)
    views :+= view
    view

  // The stops by the column of the layout they stand in.
  private val inColumns: Vector[Vector[Stop]] = layout match
    case None         => Vector(Vector(collapsed()))
    case Some(chosen) =>
      chosen.columns.map {
        case ResolvedColumn.Tall(control) =>
          val column = make.element("div", "tall")
          val view   = drawn(control)
          column.appendChild(view.element)
          body.appendChild(column)
          view.stops
        case ResolvedColumn.Stack(stacked) =>
          val column = make.element("div", "stack")
          body.appendChild(column)
          stacked.flatMap { control =>
            val view = drawn(control)
            column.appendChild(view.element)
            view.stops
          }
        case ResolvedColumn.Strip(rows) =>
          val column = make.element("div", "strips")
          body.appendChild(column)
          rows.flatMap { row =>
            val line = make.element("div", "row")
            column.appendChild(line)
            row.flatMap { control =>
              val view = drawn(control)
              line.appendChild(view.element)
              view.stops
            }
          }
      }

  private def collapsed(): Stop =
    val button = make.button()
    ControlView.fill(button, group.icon, group.label, ControlSize.Large, menu = true, make)
    button.setAttribute("data-collapsed", group.id)
    button.setAttribute("data-menu", LayoutView.collapsedId(group.id))
    button.setAttribute("aria-haspopup", "true")
    button.setAttribute("aria-expanded", "false")
    def unfold(byKeys: Boolean): Unit =
      parts.popups.toggle(button, button, byKeys, group.name)(new UnfoldedContent(group, parts))
    RibbonParts.onClick(button)(event => unfold(RibbonParts.byKeys(event)))
    body.appendChild(button)
    new Stop(
      LayoutView.collapsedId(group.id),
      group.name,
      button,
      button,
      () => unfold(byKeys = true),
      Some(() => unfold(byKeys = true)),
      holds = group.items
    )

  private val launcher: Option[Stop] =
    // Collapsed, the label is the button's and the launcher is in the popup.
    if layout.isEmpty then None
    else
      val label = make.element("div", "label")
      label.appendChild(make.span(RibbonLabels.plain(group.label)))
      label.firstElementChild.setAttribute("aria-hidden", "true")
      element.appendChild(label)
      group.launcher.map { command =>
        val button = make.button("launcher")
        button.setAttribute("data-command", command.id)
        button.setAttribute("aria-label", parts.word("ribbon-launcher", group.name))
        button.setAttribute("aria-haspopup", "dialog")
        button.appendChild(make.icon("south_east", 12))
        RibbonParts.onClick(button)(event =>
          parts.perform(RibbonParts.byKeys(event))(command.run(parts.host))
        )
        label.appendChild(button)
        new Stop(
          command.id,
          parts.word("ribbon-launcher", group.name),
          button,
          button,
          () => button.click(),
          tip = TipPlace.Launcher
        )
      }

  /** The stops with their column; the launcher stands in a column of its own at the end, under
    * everything.
    */
  val stops: Vector[(Int, Stop)] =
    inColumns.zipWithIndex.flatMap((column, at) => column.map(at -> _)) ++
      launcher.map(inColumns.size -> _)

  def refresh(): Unit =
    views.foreach(_.refresh())
    for stop <- launcher; command <- group.launcher do
      ControlView.enable(stop.element, command.state.enabled)

private[ribbon] object LayoutView:

  def collapsedId(group: String): String = s"group:$group"

/** The arrow keys over the stops of a panel (9.3): by geometry, with the line of travel kept. */
private[ribbon] final class StopWalk(
    places: () => Vector[(Int, Int, Stop)],
    above: () => Boolean,
    focused: Stop => Unit
):

  private var at: Option[(dom.html.Element, FocusAt)] = None

  private def cells(now: Vector[(Int, Int, Stop)]): Vector[FocusCell] =
    now.map((group, column, stop) => FocusCell(group, column, RibbonDom.box(stop.box)))

  def current(target: dom.EventTarget): Option[Stop] =
    places().map(_._3).find(stop => stop.element eq target)

  /** A key on the stop that has the focus; answers whether it was used. */
  def key(event: dom.KeyboardEvent): Boolean =
    val now  = places()
    val here = now.indexWhere(_._3.element eq event.target)
    if here < 0 then false
    else
      val stop = now(here)._3
      if stop.field.exists(_.key(event)) then true
      else if event.defaultPrevented || event.metaKey then false
      else if stop.field.exists { case field: EditedField => field.editing; case _ => false } then
        false
      else
        (event.key, event.altKey, event.ctrlKey) match
          case ("ArrowDown", true, false) =>
            stop.unfold.foreach(_())
            true
          case ("ArrowRight", false, true)  => move(now, here, FocusKey.NextGroup)
          case ("ArrowLeft", false, true)   => move(now, here, FocusKey.PreviousGroup)
          case ("ArrowRight", false, false) => move(now, here, FocusKey.Right)
          case ("ArrowLeft", false, false)  => move(now, here, FocusKey.Left)
          case ("Home", false, false)       => move(now, here, FocusKey.First)
          case ("End", false, false)        => move(now, here, FocusKey.Last)
          case ("ArrowUp", false, false)    =>
            if !go(now, here, FocusKey.Up) then above(): Unit
            true
          case ("ArrowDown", false, false) =>
            // Where nothing is below, a control that opens something opens, as in Word.
            if !go(now, here, FocusKey.Down) then stop.unfold.foreach(_())
            true
          case _ => false

  private def move(now: Vector[(Int, Int, Stop)], here: Int, key: FocusKey): Boolean =
    go(now, here, key): Unit
    true

  private def go(now: Vector[(Int, Int, Stop)], here: Int, key: FocusKey): Boolean =
    val drawn = cells(now)
    val from  = at
      .collect { case (element, line) if element eq now(here)._3.element => line.copy(cell = here) }
      .getOrElse(FocusGrid.at(drawn, here))
    FocusGrid.next(drawn, from, key) match
      case None     => false
      case Some(to) =>
        val stop = now(to.cell)._3
        at = Some(stop.element -> to)
        focused(stop)
        stop.element.focus()
        true

/** A collapsed group's popup: its widest layout, its label, its launcher (10.6). */
private[ribbon] final class UnfoldedContent(group: ResolvedGroup, parts: RibbonParts)
    extends PopupContent:

  private val view = new LayoutView(group, group.layouts.headOption, parts)
  view.refresh()

  def element: dom.html.Element = view.element

  override def classes: Vector[String] = Vector("unfolded")

  private val walk = new StopWalk(
    () => view.stops.map((column, stop) => (0, column, stop)),
    () => false,
    _ => ()
  )

  def focus(): Unit = view.stops.headOption.foreach(_._2.element.focus())

  /** Goes on to a control of the group, for a key tip typed (9.5). */
  def press(id: String): Boolean =
    val found =
      view.stops.map(_._2).find(stop => stop.id == id || stop.holds.contains(id))
    found.foreach { stop =>
      stop.element.focus()
      stop.press()
    }
    found.isDefined

  def key(event: dom.KeyboardEvent): Boolean = walk.key(event)

  override def refresh(): Unit = view.refresh()

/** The panel of one tab: its groups in the layouts the width allows (7.3 and 13.2). The layouts are
  * built and measured once, out of sight, when the tab is first shown; the solver then chooses.
  */
private[ribbon] final class TabPanel(val tab: ResolvedTab, parts: RibbonParts):

  private val make = parts.make

  // Every layout of every group, and the button it collapses to.
  private lazy val views: Vector[Vector[LayoutView]] = tab.groups.map(group =>
    group.layouts.map(layout => new LayoutView(group, Some(layout), parts)) :+
      new LayoutView(group, None, parts)
  )

  private var widths: Option[Vector[Vector[Double]]] = None
  private var chosen: Vector[Int]                    = Vector.empty

  /** The layouts shown, by group: an index into the group's, the last for the collapsed button. */
  def layouts: Vector[Int] = chosen

  /** The measured widths of every layout of every group, once the tab was shown. */
  def measured: Vector[Vector[Double]] = widths.getOrElse(Vector.empty)

  private def shown: Vector[LayoutView] =
    chosen.zip(views).map((layout, group) => group(layout))

  /** The stops of the layouts shown, with their group and their column. */
  def stops: Vector[(Int, Int, Stop)] =
    shown.zipWithIndex.flatMap((view, group) =>
      view.stops.map((column, stop) => (group, column, stop))
    )

  /** Measures the layouts again the next time: a font arrived, or the text grew. */
  def forget(): Unit = widths = None

  private def measure(measurer: dom.html.Element): Vector[Vector[Double]] =
    widths.getOrElse {
      views.flatten.foreach { view =>
        // A label is written by its state: a list shows its current option.
        view.refresh()
        measurer.appendChild(view.element)
      }
      val read = views.map(_.map(_.element.getBoundingClientRect().width))
      while measurer.firstChild != null do measurer.removeChild(measurer.firstChild)
      chosen = Vector.empty
      widths = Some(read)
      read
    }

  /** Shows the layouts for `width` in `target`; answers whether anything changed. */
  def show(target: dom.html.Element, measurer: dom.html.Element, width: Double): Boolean =
    val solved = RibbonScaling.solve(measure(measurer), tab.order, 0, width)
    if solved == chosen && target.firstElementChild != null then false
    else
      val before = chosen
      chosen = solved
      shown.zipWithIndex.foreach { (view, index) =>
        if !before.lift(index).contains(solved(index)) || (view.element.parentNode ne target) then
          view.refresh()
      }
      val focused = target.ownerDocument.asInstanceOf[dom.HTMLDocument].activeElement
      val had     = Option(focused)
        .filter(target.contains)
        .flatMap(element =>
          before
            .zip(views)
            .flatMap((layout, group) => group(layout).stops.map(_._2))
            .find(_.element eq element)
        )
      while target.firstChild != null do target.removeChild(target.firstChild)
      shown.foreach(view => target.appendChild(view.element))
      // The control that had the focus is another element in another layout.
      had.foreach(stop => stopFor(stop.id).foreach(_._3.element.focus()))
      true

  /** The stop that reaches an item now: the control itself, or what it is folded into. */
  def stopFor(id: String): Option[(Int, Int, Stop)] =
    val now = stops
    now.find(_._3.id == id).orElse(now.find(_._3.holds.contains(id.takeWhile(_ != ':'))))

  def refresh(): Unit = shown.foreach(_.refresh())
