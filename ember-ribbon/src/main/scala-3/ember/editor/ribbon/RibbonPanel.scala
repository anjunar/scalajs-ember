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
    button.setAttribute("data-menu", RibbonModel.groupStop(group.id))
    button.setAttribute("aria-haspopup", "true")
    button.setAttribute("aria-expanded", "false")
    def unfold(byKeys: Boolean): Unit =
      parts.popups.toggle(button, button, byKeys, group.name)(new UnfoldedContent(group, parts))
    RibbonParts.onClick(button)(event => unfold(RibbonParts.byKeys(event)))
    body.appendChild(button)
    new Stop(
      RibbonModel.groupStop(group.id),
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

/** A group in a popup, in the widest of its layouts that the page has room for: the first that is
  * no wider than `width`, or the narrowest.
  */
private[ribbon] object FittedLayout:

  def of(
      group: ResolvedGroup,
      view: LayoutView,
      width: Double,
      parts: RibbonParts
  ): LayoutView =
    var shown = view
    var at    = 0
    while shown.element.getBoundingClientRect().width > width && at + 1 < group.layouts.size do
      at += 1
      val next = new LayoutView(group, Some(group.layouts(at)), parts)
      next.refresh()
      shown.element.parentNode.replaceChild(next.element, shown.element)
      shown = next
    shown

/** A collapsed group's popup: its widest layout, its label, its launcher (10.6). */
private[ribbon] final class UnfoldedContent(group: ResolvedGroup, parts: RibbonParts)
    extends PopupContent:

  private var view = new LayoutView(group, group.layouts.headOption, parts)
  view.refresh()

  val element: dom.html.Element = parts.make.element("div", "fold")
  element.appendChild(view.element)

  override def classes: Vector[String] = Vector("unfolded")

  override def fit(width: Double): Unit = view = FittedLayout.of(group, view, width, parts)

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

/** What the panel shows of one tab, in the classic ribbon or in the single line: built and measured
  * once, out of sight, when the tab is first shown; a solver of the core then chooses for the
  * width.
  */
private[ribbon] trait PanelView:

  def tab: ResolvedTab

  /** Shows what `width` allows in `target`; answers whether anything changed. */
  def show(target: dom.html.Element, measurer: dom.html.Element, width: Double): Boolean

  /** The stops shown, with their group and their column. */
  def stops: Vector[(Int, Int, Stop)]

  /** The stop that reaches an item now: the control itself, or what it is folded into. */
  def stopFor(id: String): Option[(Int, Int, Stop)]

  def refresh(): Unit

  /** Measures again the next time: a font arrived, or the text grew. */
  def forget(): Unit

/** The panel of one tab: its groups in the layouts the width allows (7.3 and 13.2).
  */
private[ribbon] final class TabPanel(val tab: ResolvedTab, parts: RibbonParts) extends PanelView:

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

/** Groups under each other, each under its name and in its widest layout (10.6): what the single
  * line's overflow holds, and what the chip of a context opens in a ribbon without a strip.
  */
private[ribbon] final class GroupsContent(groups: Vector[ResolvedGroup], parts: RibbonParts)
    extends PopupContent:

  private var views = groups.map(group => new LayoutView(group, group.layouts.headOption, parts))

  val element: dom.html.Element = parts.make.element("div", "sections")
  views.foreach { view =>
    view.refresh()
    element.appendChild(view.element)
  }

  override def classes: Vector[String] = Vector("unfolded")

  override def fit(width: Double): Unit =
    views = groups.zip(views).map((group, view) => FittedLayout.of(group, view, width, parts))

  // One group for the arrow keys, so that up and down go on from one section into the next; the
  // columns count on through the sections, so that sideways no control is passed over.
  private def places: Vector[(Int, Int, Stop)] =
    views
      .foldLeft((Vector.empty[(Int, Int, Stop)], 0)) { case ((known, from), view) =>
        val here = view.stops.map((column, stop) => (0, from + column, stop))
        (known ++ here, from + view.stops.map(_._1).maxOption.fold(0)(_ + 1))
      }
      ._1

  private val walk = new StopWalk(() => places, () => false, _ => ())

  def focus(): Unit = places.headOption.foreach(_._3.element.focus())

  /** Goes on to a control of one of the groups, for a key tip typed (9.5). */
  def press(id: String): Boolean =
    val all   = places.map(_._3)
    val found = all
      .find(_.id == id)
      .orElse(all.find(_.holds.contains(id)))
      .orElse(all.find(_.holds.contains(id.takeWhile(_ != ':'))))
    found.foreach { stop =>
      stop.element.focus()
      stop.press()
    }
    found.isDefined

  def key(event: dom.KeyboardEvent): Boolean = walk.key(event)

  override def refresh(): Unit = views.foreach(_.refresh())

/** What a ribbon without a strip has in its line beside its one tab's groups (8.3): the quick
  * access items before them, and after them the chips of the contexts that hold. With a strip the
  * line has neither.
  */
private[ribbon] final class LineEnds(
    val lead: Vector[dom.html.Element] = Vector.empty,
    val leadStops: Vector[Stop] = Vector.empty,
    val chips: Vector[dom.html.Element] = Vector.empty,
    val chipStops: Vector[Stop] = Vector.empty
)

/** The single line of one tab (8.2 and 13.2): each group's essentials as small controls in one row,
  * the arrow that opens the whole group, and behind the overflow button the groups the row has no
  * room for.
  */
private[ribbon] final class LinePanel(
    val tab: ResolvedTab,
    parts: RibbonParts,
    ends: () => LineEnds
) extends PanelView:

  private val make = parts.make

  // A group in the line: every essential in the form the line gives it, and the group's arrow.
  private final class Group(val group: ResolvedGroup):

    val element: dom.html.Element = make.element("div", "set")
    element.setAttribute("role", "group")
    element.setAttribute("aria-label", group.name)
    element.setAttribute("data-group", group.id)

    // In the order in which the group keeps them.
    val views: Vector[ControlView] =
      group.essentials.map(control => ControlView.of(control, parts, line = true))

    val arrow: dom.html.Button = make.button("all")
    arrow.setAttribute("data-menu", RibbonModel.groupStop(group.id))
    arrow.setAttribute("aria-label", parts.word("ribbon-group-all", group.name))
    arrow.setAttribute("aria-haspopup", "true")
    arrow.setAttribute("aria-expanded", "false")
    arrow.appendChild(make.icon("keyboard_arrow_down", 14))
    RibbonParts.onClick(arrow)(event => unfold(RibbonParts.byKeys(event)))

    private def unfold(byKeys: Boolean): Unit =
      parts.popups.toggle(arrow, arrow, byKeys, group.name)(new UnfoldedContent(group, parts))

    private var count = -1
    private var kept  = Vector.empty[ControlView]
    private var all   = Option.empty[Stop]

    /** Shows the first `count` essentials, where they stand in the widest layout, and the arrow
      * while the group holds more.
      */
    def show(count: Int): Unit = if count != this.count then
      this.count = count
      val line = group.line(count)
      kept = line.flatMap(control => group.essentials.zip(views).find(_._1 eq control).map(_._2))
      all = Option.when(group.more(count)) {
        new Stop(
          RibbonModel.groupStop(group.id),
          parts.word("ribbon-group-all", group.name),
          arrow,
          arrow,
          () => unfold(byKeys = true),
          Some(() => unfold(byKeys = true)),
          // What the line does not show of the group: its key tips are typed on the arrow.
          holds = (group
            .folded(count)
            .flatMap(control =>
              KeyTips.targetsOf(control).map(_.id) ++ control.items
            ) ++ group.launcher.map(_.id)).distinct
        )
      }
      while element.firstChild != null do element.removeChild(element.firstChild)
      kept.foreach(view => element.appendChild(view.element))
      if all.isDefined then element.appendChild(arrow)

    /** Every essential and the arrow, to be measured. */
    def spread(): Unit =
      count = -1
      while element.firstChild != null do element.removeChild(element.firstChild)
      views.foreach(view => element.appendChild(view.element))
      element.appendChild(arrow)

    def stops: Vector[Stop] = kept.flatMap(_.stops) ++ all

    def refresh(): Unit = kept.foreach(_.refresh())

    /** What stands for the group among the key tips when it is in the overflow. */
    def held: Vector[String] =
      (group.folded(0).flatMap(control => KeyTips.targetsOf(control).map(_.id) ++ control.items) ++
        group.launcher.map(_.id)).distinct

  private lazy val sets: Vector[Group] = tab.groups.map(new Group(_))

  // After each group; the last one's has no hairline.
  private lazy val gaps: Vector[dom.html.Element] = sets.map { _ =>
    val made = make.element("span", "gap")
    made.setAttribute("aria-hidden", "true")
    made
  }

  private val space = make.element("span", "space")
  space.setAttribute("aria-hidden", "true")

  private val over: dom.html.Button = make.button("overflow")
  over.setAttribute("data-menu", RibbonModel.Overflow)
  over.setAttribute("aria-label", parts.word("ribbon-overflow"))
  over.setAttribute("aria-haspopup", "true")
  over.setAttribute("aria-expanded", "false")
  over.appendChild(make.icon("more_horiz", 20))
  RibbonParts.onClick(over)(event => overflow(RibbonParts.byKeys(event)))

  private def overflow(byKeys: Boolean): Unit =
    val groups = sets.zip(chosen).collect { case (set, 0) => set.group }
    if groups.nonEmpty then
      parts.popups.toggle(over, over, byKeys, parts.word("ribbon-overflow"))(
        new GroupsContent(groups, parts)
      )

  // With the room of the overflow button as what the line keeps.
  private var measured: Option[SingleLine.Measure] = None
  private var chosen: Vector[Int]                  = Vector.empty
  private var fixed                                = 0.0
  private var composed                             = Vector.empty[dom.Element]
  private var shownEnds                            = new LineEnds()

  /** How many essentials each group shows; none for a group in the overflow. */
  def shown: Vector[Int] = chosen

  /** What the line was measured at, once the tab was shown, with all that it keeps at every width:
    * the room of the overflow button, the quick access items and the chips.
    */
  def measure: Option[SingleLine.Measure] = measured.map(_.keeping(fixed))

  def forget(): Unit = measured = None

  private def view: dom.Window =
    make.document.asInstanceOf[dom.HTMLDocument].defaultView

  private def outer(element: dom.Element): Double =
    val style              = view.getComputedStyle(element)
    def px(length: String) = length.stripSuffix("px").toDoubleOption.getOrElse(0.0)
    element.getBoundingClientRect().width + px(style.marginLeft) + px(style.marginRight)

  private def measureAll(measurer: dom.html.Element): SingleLine.Measure =
    measured.getOrElse {
      sets.foreach { set =>
        set.spread()
        // A label is written by its state: a list shows its current entry.
        set.views.foreach(_.refresh())
        measurer.appendChild(set.element)
      }
      val probe = make.element("span", "gap")
      measurer.appendChild(probe)
      measurer.appendChild(over)
      val gap = sets.headOption.fold(0.0) { set =>
        view
          .getComputedStyle(set.element)
          .getPropertyValue("column-gap")
          .stripSuffix("px")
          .toDoubleOption
          .getOrElse(0.0)
      }
      val read = new SingleLine.Measure(
        sets.map(_.views.map(view => outer(view.element))),
        gap,
        sets.headOption.fold(0.0)(set => outer(set.arrow)) + gap,
        outer(probe),
        outer(over)
      )
      while measurer.firstChild != null do measurer.removeChild(measurer.firstChild)
      chosen = Vector.empty
      composed = Vector.empty
      measured = Some(read)
      read
    }

  // The ends are measured where they stand, or out of sight before they stand anywhere.
  private def widthOf(now: LineEnds, measurer: dom.html.Element): Double =
    (now.lead ++ now.chips).map { element =>
      if !element.isConnected then measurer.appendChild(element)
      outer(element)
    }.sum

  def show(target: dom.html.Element, measurer: dom.html.Element, width: Double): Boolean =
    val line = measureAll(measurer)
    val now  = ends()
    fixed = widthOf(now, measurer)
    val solved = line.keeping(fixed).solve(tab, width).shown
    val last   = solved.lastIndexWhere(_ > 0)
    val groups = sets.indices.toVector.filter(solved(_) > 0).flatMap { index =>
      Vector[dom.Element](sets(index).element, gaps(index))
    }
    val wanted = now.lead ++ groups ++ Vector(space) ++ now.chips ++
      Option.when(solved.contains(0))(over)
    if solved == chosen && wanted.size == composed.size &&
      wanted.zip(composed).forall(_ eq _) && (space.parentNode eq target)
    then false
    else
      val focused = target.ownerDocument.asInstanceOf[dom.HTMLDocument].activeElement
      val had     = Option(focused).filter(target.contains).flatMap { element =>
        stops.map(_._3).find(_.element eq element)
      }
      chosen = solved
      shownEnds = now
      sets.zip(solved).foreach { (set, count) =>
        if count > 0 then
          set.show(count)
          set.refresh()
      }
      gaps.zipWithIndex.foreach((gap, index) =>
        RibbonDom.set(gap, "data-last", Option.when(index == last)(""))
      )
      composed = wanted
      while target.firstChild != null do target.removeChild(target.firstChild)
      wanted.foreach(target.appendChild(_))
      // What had the focus is another element now, or behind an arrow.
      had.foreach(stop => stopFor(stop.id).foreach(_._3.element.focus()))
      true

  private def overflowStop: Option[Stop] = Option.when(chosen.contains(0)) {
    new Stop(
      RibbonModel.Overflow,
      parts.word("ribbon-overflow"),
      over,
      over,
      () => overflow(byKeys = true),
      Some(() => overflow(byKeys = true)),
      holds = sets.zip(chosen).collect { case (set, 0) => set.held }.flatten.distinct
    )
  }

  // One row: each control is a column of its own, in the line's order. The quick access items are
  // a group before the tab's, the chips and the overflow one after them.
  def stops: Vector[(Int, Int, Stop)] =
    val lead   = shownEnds.leadStops.zipWithIndex.map((stop, at) => (0, at, stop))
    val groups = sets.zip(chosen).zipWithIndex.flatMap { case ((set, count), index) =>
      if count > 0 then set.stops.zipWithIndex.map((stop, at) => (index + 1, at, stop))
      else Vector.empty
    }
    val trail = (shownEnds.chipStops ++ overflowStop).zipWithIndex.map((stop, at) =>
      (sets.size + 1, at, stop)
    )
    lead ++ groups ++ trail

  def stopFor(id: String): Option[(Int, Int, Stop)] =
    val now = stops
    now
      .find(_._3.id == id)
      .orElse(now.find(_._3.holds.contains(id)))
      .orElse(now.find(_._3.holds.contains(id.takeWhile(_ != ':'))))

  def refresh(): Unit = sets.zip(chosen).foreach((set, count) => if count > 0 then set.refresh())
