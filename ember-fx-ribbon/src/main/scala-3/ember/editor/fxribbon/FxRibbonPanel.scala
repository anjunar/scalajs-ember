package ember.editor.fxribbon

import ember.editor.ribbon.*
import javafx.geometry.{Insets, Pos}
import javafx.scene.{AccessibleRole, Node}
import javafx.scene.input.{KeyCode, KeyEvent}
import javafx.scene.layout.{HBox, Pane, Region, StackPane, VBox}

/** A group in one of its layouts, or as the one button it collapses to (docs/RIBBON-PLAN.md, 7.1).
  */
private[fxribbon] final class FxLayoutView(
    val group: ResolvedGroup,
    layout: Option[ResolvedLayout],
    parts: FxRibbonParts,
    section: Boolean = false
):

  import FxRibbonNodes.unit

  private val make = parts.make

  val node: VBox = new VBox(2 * unit)
  node.getStyleClass.add("ember-ribbon-group")
  node.setAccessibleText(group.name)
  node.getProperties.put(FxEditorRibbon.GroupKey, group.id)

  // The panel's three rows; a group among others in a popup is as high as its controls (10.6).
  private val body = new HBox(6 * unit)
  if !section then
    body.setMinHeight(82 * unit)
    body.setPrefHeight(82 * unit)
    body.setMaxHeight(82 * unit)
  node.getChildren.add(body)

  private var views = Vector.empty[FxControlView]

  private def drawn(control: BoundControl): FxControlView =
    val view = FxControlView.of(control, parts)
    views :+= view
    view

  // The stops by the column of the layout they stand in.
  private val inColumns: Vector[Vector[FxStop]] = layout match
    case None         => Vector(Vector(collapsed()))
    case Some(chosen) =>
      chosen.columns.map {
        case ResolvedColumn.Tall(control) =>
          val view   = drawn(control)
          val column = new HBox(view.node)
          column.setAlignment(Pos.TOP_LEFT)
          body.getChildren.add(column)
          view.stops
        case ResolvedColumn.Stack(stacked) =>
          val column = new VBox(2 * unit)
          body.getChildren.add(column)
          stacked.flatMap { control =>
            val view = drawn(control)
            column.getChildren.add(row(Vector(view.node)))
            view.stops
          }
        case ResolvedColumn.Strip(rows) =>
          // The rows share the height evenly, with as much space around them as between them.
          val space  = if section then 2.0 else (82.0 - rows.size * 26) / (rows.size + 1)
          val column = new VBox(space * unit)
          if !section then column.setPadding(new Insets(space * unit, 0, 0, 0))
          body.getChildren.add(column)
          rows.flatMap { controls =>
            val views = controls.map(drawn)
            column.getChildren.add(row(views.map(_.node)))
            views.flatMap(_.stops)
          }
      }

  private def row(nodes: Vector[Node]): HBox =
    val made = new HBox(unit)
    made.setAlignment(Pos.CENTER_LEFT)
    made.setMinHeight(26 * unit)
    made.setPrefHeight(26 * unit)
    made.setMaxHeight(26 * unit)
    made.getChildren.addAll(nodes*)
    made

  private def collapsed(): FxStop =
    val button = make.button()
    FxControlView.fill(button, group.icon, group.label, ControlSize.Large, menu = true, make)
    button.setAccessibleRole(AccessibleRole.MENU_BUTTON)
    button.getProperties.put(FxEditorRibbon.MenuKey, RibbonModel.groupStop(group.id))
    def unfold(byKeys: Boolean): Unit =
      parts.popups.toggle(button, byKeys)(new FxUnfoldedContent(group, parts))
    FxRibbonNodes.onAction(button)(unfold)
    body.getChildren.add(button)
    new FxStop(
      RibbonModel.groupStop(group.id),
      group.name,
      button,
      button,
      () => unfold(byKeys = true),
      Some(() => unfold(byKeys = true)),
      holds = group.items
    )

  // The group's name under its controls, with the launcher in its corner; a group among others in
  // a popup stands under its name, which begins where its controls begin (10.6).
  private val launcher: Option[FxStop] =
    // Collapsed, the label is the button's and the launcher is in the popup.
    if layout.isEmpty then None
    else
      val line  = new StackPane()
      val label = make.text(RibbonLabels.plain(group.label), "ember-ribbon-group-label")
      line.setMinHeight(16 * unit)
      line.setPrefHeight(16 * unit)
      line.getChildren.add(label)
      if section then
        node.getStyleClass.add("ember-ribbon-section")
        node.getChildren.add(0, line)
        StackPane.setAlignment(label, Pos.CENTER_LEFT)
      else node.getChildren.add(line)
      group.launcher.map { command =>
        val button = make.button("ember-ribbon-launcher")
        val name   = parts.word("ribbon-launcher", group.name)
        button.getProperties.put(FxEditorRibbon.CommandKey, command.id)
        button.setAccessibleText(name)
        make.icon("south_east", 12).foreach(button.setGraphic(_))
        FxRibbonNodes.onAction(button)(byKeys => parts.perform(byKeys)(command.run(parts.host)))
        StackPane.setAlignment(button, Pos.CENTER_RIGHT)
        // It stands in the corner of the group, over its padding.
        button.setTranslateX(6 * unit)
        line.getChildren.add(button)
        new FxStop(command.id, name, button, button, () => button.fire(), tip = FxTipPlace.Launcher)
      }

  /** The stops with their column; the launcher stands in a column of its own at the end, under
    * everything.
    */
  val stops: Vector[(Int, FxStop)] =
    inColumns.zipWithIndex.flatMap((column, at) => column.map(at -> _)) ++
      launcher.map(inColumns.size -> _)

  stops.foreach((_, stop) => FxEditorRibbon.describe(stop, parts.model.words))

  def refresh(): Unit =
    views.foreach(_.refresh())
    for stop <- launcher; command <- group.launcher do
      stop.node match
        case button: FxAvailable => button.available = command.state.enabled
        case _                   => ()

/** The arrow keys over the stops of a panel (9.3): by geometry, with the line of travel kept. */
private[fxribbon] final class FxStopWalk(
    places: () => Vector[(Int, Int, FxStop)],
    above: () => Unit,
    focused: FxStop => Unit
):

  private var at: Option[(Node, FocusAt)] = None

  private def cells(now: Vector[(Int, Int, FxStop)]): Vector[FocusCell] =
    now.map { (group, column, stop) =>
      val box = stop.box.localToScene(stop.box.getLayoutBounds)
      FocusCell(group, column, Box(box.getMinX, box.getMinY, box.getWidth, box.getHeight))
    }

  /** A key on the stop that has the focus; answers whether it was used. */
  def key(event: KeyEvent): Boolean =
    val now  = places()
    val here = now.indexWhere((_, _, stop) => FxRibbonNodes.hasFocus(stop.node))
    if here < 0 then false
    else
      val stop = now(here)._3
      if stop.field.exists(_.key(event)) then true
      else if stop.field.exists(_.editing) || event.isMetaDown then false
      else
        (event.getCode, event.isAltDown, event.isControlDown) match
          case (KeyCode.DOWN, true, false) =>
            stop.unfold.foreach(_())
            true
          case (KeyCode.RIGHT, false, true)  => move(now, here, FocusKey.NextGroup)
          case (KeyCode.LEFT, false, true)   => move(now, here, FocusKey.PreviousGroup)
          case (KeyCode.RIGHT, false, false) => move(now, here, FocusKey.Right)
          case (KeyCode.LEFT, false, false)  => move(now, here, FocusKey.Left)
          case (KeyCode.HOME, false, false)  => move(now, here, FocusKey.First)
          case (KeyCode.END, false, false)   => move(now, here, FocusKey.Last)
          case (KeyCode.UP, false, false)    =>
            if !go(now, here, FocusKey.Up) then above()
            true
          case (KeyCode.DOWN, false, false) =>
            // Where nothing is below, a control that opens something opens, as in Word.
            if !go(now, here, FocusKey.Down) then stop.unfold.foreach(_())
            true
          case (KeyCode.ENTER, false, false) =>
            // Enter runs a button here as Space does: JavaFX leaves it to a dialog's default button.
            stop.node match
              case button: javafx.scene.control.ButtonBase =>
                button.fire()
                true
              case _ => false
          case _ => false

  private def move(now: Vector[(Int, Int, FxStop)], here: Int, key: FocusKey): Boolean =
    go(now, here, key): Unit
    true

  private def go(now: Vector[(Int, Int, FxStop)], here: Int, key: FocusKey): Boolean =
    val drawn = cells(now)
    val from  = at
      .collect { case (node, line) if node eq now(here)._3.node => line.copy(cell = here) }
      .getOrElse(FocusGrid.at(drawn, here))
    FocusGrid.next(drawn, from, key) match
      case None     => false
      case Some(to) =>
        val stop = now(to.cell)._3
        at = Some(stop.node -> to)
        focused(stop)
        stop.node.requestFocus()
        true

/** A group in a popup, in the widest of its layouts that the screen has room for: the first that is
  * no wider than `width`, or the narrowest.
  */
private[fxribbon] object FxFittedLayout:

  def of(
      group: ResolvedGroup,
      view: FxLayoutView,
      width: Double,
      holder: javafx.scene.layout.Pane,
      parts: FxRibbonParts,
      headed: Boolean = false
  ): FxLayoutView =
    var shown = view
    var at    = 0
    while shown.node.prefWidth(-1) > width && at + 1 < group.layouts.size do
      at += 1
      val next = new FxLayoutView(group, Some(group.layouts(at)), parts, headed)
      next.refresh()
      val place = holder.getChildren.indexOf(shown.node)
      holder.getChildren.set(place, next.node)
      holder.applyCss()
      shown = next
    shown

/** A collapsed group's popup: its widest layout, its label, its launcher (10.6). */
private[fxribbon] final class FxUnfoldedContent(group: ResolvedGroup, parts: FxRibbonParts)
    extends FxPopupContent:

  private var view = new FxLayoutView(group, group.layouts.headOption, parts)
  view.refresh()

  val node: VBox = new VBox(view.node)

  override def classes: Vector[String] = Vector("ember-ribbon-unfolded")

  override def fit(width: Double): Unit = view = FxFittedLayout.of(group, view, width, node, parts)

  private val walk = new FxStopWalk(
    () => view.stops.map((column, stop) => (0, column, stop)),
    () => (),
    _ => ()
  )

  def focus(): Unit = view.stops.headOption.foreach(_._2.node.requestFocus())

  /** Goes on to a control of the group, for a key tip typed (9.5). */
  def press(id: String): Boolean =
    val found = view.stops.map(_._2).find(stop => stop.id == id || stop.holds.contains(id))
    found.foreach { stop =>
      stop.node.requestFocus()
      stop.press()
    }
    found.isDefined

  def key(event: KeyEvent): Boolean = walk.key(event)

  override def refresh(): Unit = view.refresh()

/** What the panel shows of one tab, in the classic ribbon or in the single line: built and measured
  * once, when the tab is first shown; a solver of the core then chooses for the width.
  */
private[fxribbon] trait FxPanelView:

  def tab: ResolvedTab

  /** Shows what `width` allows in `target`; answers whether anything changed. */
  def show(target: HBox, measurer: Pane, width: Double): Boolean

  /** The stops shown, with their group and their column. */
  def stops: Vector[(Int, Int, FxStop)]

  /** The stop that reaches an item now: the control itself, or what it is folded into. */
  def stopFor(id: String): Option[(Int, Int, FxStop)]

  def refresh(): Unit

  /** Measures again when the tab is shown next: the texts have another font. */
  def forget(): Unit

/** The panel of one tab: its groups in the layouts the width allows (7.3 and 14.3).
  */
private[fxribbon] final class FxTabPanel(val tab: ResolvedTab, parts: FxRibbonParts)
    extends FxPanelView:

  // Every layout of every group, and the button it collapses to.
  private lazy val views: Vector[Vector[FxLayoutView]] = tab.groups.map(group =>
    group.layouts.map(layout => new FxLayoutView(group, Some(layout), parts)) :+
      new FxLayoutView(group, None, parts)
  )

  private var widths: Option[Vector[Vector[Double]]] = None
  private var chosen: Vector[Int]                    = Vector.empty

  /** The layouts shown, by group: an index into the group's, the last for the collapsed button. */
  def layouts: Vector[Int] = chosen

  /** The measured widths of every layout of every group, once the tab was shown. */
  def measured: Vector[Vector[Double]] = widths.getOrElse(Vector.empty)

  /** Measures again when the tab is shown next: the texts have another font. */
  def forget(): Unit =
    widths = None
    chosen = Vector.empty

  def shown: Vector[FxLayoutView] = chosen.zip(views).map((layout, group) => group(layout))

  /** The stops of the layouts shown, with their group and their column. */
  def stops: Vector[(Int, Int, FxStop)] =
    shown.zipWithIndex.flatMap((view, group) =>
      view.stops.map((column, stop) => (group, column, stop))
    )

  // Measured in the scene, where the stylesheets that count are, and out of sight.
  private def measure(measurer: Pane): Vector[Vector[Double]] =
    widths.getOrElse {
      views.flatten.foreach { view =>
        view.refresh()
        measurer.getChildren.add(view.node)
      }
      measurer.applyCss()
      val read = views.map(_.map(view => math.ceil(view.node.prefWidth(-1))))
      measurer.getChildren.clear()
      chosen = Vector.empty
      widths = Some(read)
      read
    }

  /** Shows the layouts for `width` in `target`; answers whether anything changed. */
  def show(target: HBox, measurer: Pane, width: Double): Boolean =
    // Measuring takes what is shown out of its place.
    val had    = stops.map(_._3).find(stop => FxRibbonNodes.hasFocus(stop.node))
    val solved = RibbonScaling.solve(measure(measurer), tab.order, 0, width)
    if solved == chosen && !target.getChildren.isEmpty then false
    else
      chosen = solved
      val now = shown
      now.foreach(_.refresh())
      target.getChildren.setAll(now.map(_.node)*)
      // New in this pulse's layout: their look is worked out now, not with the next one.
      target.applyCss()
      // The control that had the focus is another node in another layout.
      had.foreach(stop => stopFor(stop.id).foreach(_._3.node.requestFocus()))
      true

  /** The stop that reaches an item now: the control itself, or what it is folded into. */
  def stopFor(id: String): Option[(Int, Int, FxStop)] =
    val now = stops
    now.find(_._3.id == id).orElse(now.find(_._3.holds.contains(id.takeWhile(_ != ':'))))

  def refresh(): Unit = shown.foreach(_.refresh())

/** Groups under each other, each under its name and in its widest layout (10.6): what the single
  * line's overflow holds, and what the chip of a context opens in a ribbon without a strip.
  */
private[fxribbon] final class FxGroupsContent(groups: Vector[ResolvedGroup], parts: FxRibbonParts)
    extends FxPopupContent:

  private var views =
    groups.map(group => new FxLayoutView(group, group.layouts.headOption, parts, section = true))

  val node: VBox = new VBox()
  node.getStyleClass.add("ember-ribbon-sections")
  views.zipWithIndex.foreach { (view, at) =>
    view.refresh()
    // A hairline between two sections.
    if at > 0 then
      val between = new Region()
      between.getStyleClass.add("ember-ribbon-section-line")
      node.getChildren.add(between)
    node.getChildren.add(view.node)
  }

  override def classes: Vector[String] = Vector("ember-ribbon-unfolded")

  override def fit(width: Double): Unit =
    views = groups
      .zip(views)
      .map((group, view) => FxFittedLayout.of(group, view, width, node, parts, headed = true))

  // One group for the arrow keys, so that up and down go on from one section into the next; the
  // columns count on through the sections, so that sideways no control is passed over.
  private def places: Vector[(Int, Int, FxStop)] =
    views
      .foldLeft((Vector.empty[(Int, Int, FxStop)], 0)) { case ((known, from), view) =>
        val here = view.stops.map((column, stop) => (0, from + column, stop))
        (known ++ here, from + view.stops.map(_._1).maxOption.fold(0)(_ + 1))
      }
      ._1

  private val walk = new FxStopWalk(() => places, () => (), _ => ())

  def focus(): Unit = places.headOption.foreach(_._3.node.requestFocus())

  /** Goes on to a control of one of the groups, for a key tip typed (9.5). */
  def press(id: String): Boolean =
    val all   = places.map(_._3)
    val found = all
      .find(_.id == id)
      .orElse(all.find(_.holds.contains(id)))
      .orElse(all.find(_.holds.contains(id.takeWhile(_ != ':'))))
    found.foreach { stop =>
      stop.node.requestFocus()
      stop.press()
    }
    found.isDefined

  def key(event: KeyEvent): Boolean = walk.key(event)

  override def refresh(): Unit = views.foreach(_.refresh())

/** What a ribbon without a strip has in its line beside its one tab's groups (8.3): the quick
  * access items before them, and after them the chips of the contexts that hold. With a strip the
  * line has neither.
  */
private[fxribbon] final class FxLineEnds(
    val lead: Vector[Node] = Vector.empty,
    val leadStops: Vector[FxStop] = Vector.empty,
    val chips: Vector[Node] = Vector.empty,
    val chipStops: Vector[FxStop] = Vector.empty
)

/** The single line of one tab (8.2 and 14.3): each group's essentials as small controls in one row,
  * the arrow that opens the whole group, and behind the overflow button the groups the row has no
  * room for. The twin of the browser's.
  */
private[fxribbon] final class FxLinePanel(
    val tab: ResolvedTab,
    parts: FxRibbonParts,
    ends: () => FxLineEnds
) extends FxPanelView:

  import FxRibbonNodes.unit

  private val make = parts.make

  // A group in the line: every essential in the form the line gives it, and the group's arrow.
  private final class Group(val group: ResolvedGroup):

    val node: HBox = new HBox(FxLinePanel.Gap * unit)
    node.getStyleClass.add("ember-ribbon-set")
    node.setAlignment(Pos.CENTER_LEFT)
    // Each control at its own height, in the middle of the line: a split or a field that the row
    // stretched would show its hover and its frame 44 px high.
    node.setFillHeight(false)
    node.setAccessibleText(group.name)
    node.getProperties.put(FxEditorRibbon.GroupKey, group.id)

    // In the order in which the group keeps them.
    val views: Vector[FxControlView] =
      group.essentials.map(control => FxControlView.of(control, parts, line = true))

    private val name          = parts.word("ribbon-group-all", group.name)
    val arrow: FxRibbonButton = make.button("ember-ribbon-all")
    arrow.setAccessibleRole(AccessibleRole.MENU_BUTTON)
    arrow.setAccessibleText(name)
    arrow.getProperties.put(FxEditorRibbon.MenuKey, RibbonModel.groupStop(group.id))
    make.icon("keyboard_arrow_down", 14).foreach(arrow.setGraphic(_))
    FxRibbonNodes.onAction(arrow)(unfold)

    private def unfold(byKeys: Boolean): Unit =
      parts.popups.toggle(arrow, byKeys)(new FxUnfoldedContent(group, parts))

    private var count = -1
    private var kept  = Vector.empty[FxControlView]
    private var all   = Option.empty[FxStop]

    /** Shows the first `count` essentials, where they stand in the widest layout, and the arrow
      * while the group holds more.
      */
    def show(count: Int): Unit = if count != this.count then
      this.count = count
      val line = group.line(count)
      kept = line.flatMap(control => group.essentials.zip(views).find(_._1 eq control).map(_._2))
      all = Option.when(group.more(count)) {
        val stop = new FxStop(
          RibbonModel.groupStop(group.id),
          name,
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
        stop
      }
      node.getChildren.setAll((kept.map(_.node) ++ all.map(_ => arrow))*)

    /** Every essential and the arrow, to be measured. */
    def spread(): Unit =
      count = -1
      node.getChildren.setAll((views.map(_.node) :+ arrow)*)

    def stops: Vector[FxStop] = kept.flatMap(_.stops) ++ all

    def refresh(): Unit = kept.foreach(_.refresh())

    /** What stands for the group among the key tips when it is in the overflow. */
    def held: Vector[String] =
      (group.folded(0).flatMap(control => KeyTips.targetsOf(control).map(_.id) ++ control.items) ++
        group.launcher.map(_.id)).distinct

  private lazy val sets: Vector[Group] =
    val made = tab.groups.map(new Group(_))
    made.foreach(_.views.foreach(_.stops.foreach(FxEditorRibbon.describe(_, parts.model.words))))
    made

  // After each group; the last one's has no hairline.
  private lazy val gaps: Vector[Region] = sets.map(_ => FxLinePanel.gap())

  private val space = FxRibbonNodes.grow()

  private val over: FxRibbonButton = make.button("ember-ribbon-overflow")
  over.setAccessibleRole(AccessibleRole.MENU_BUTTON)
  over.setAccessibleText(parts.word("ribbon-overflow"))
  over.getProperties.put(FxEditorRibbon.MenuKey, RibbonModel.Overflow)
  make.icon("more_horiz", FxControlView.LineIcon).foreach(over.setGraphic(_))
  FxRibbonNodes.onAction(over)(overflow)
  HBox.setMargin(over, new Insets(0, 0, 0, FxLinePanel.Before * unit))

  private def overflow(byKeys: Boolean): Unit =
    val groups = sets.zip(chosen).collect { case (set, 0) => set.group }
    if groups.nonEmpty then parts.popups.toggle(over, byKeys)(new FxGroupsContent(groups, parts))

  // With the room of the overflow button as what the line keeps.
  private var measured: Option[SingleLine.Measure] = None
  private var chosen: Vector[Int]                  = Vector.empty
  private var fixed                                = 0.0
  private var composed                             = Vector.empty[Node]
  private var shownEnds                            = new FxLineEnds()

  /** How many essentials each group shows; none for a group in the overflow. */
  def shown: Vector[Int] = chosen

  /** What the line was measured at, once the tab was shown, with all that it keeps at every width:
    * the room of the overflow button, the quick access items and the chips.
    */
  def measure: Option[SingleLine.Measure] = measured.map(_.keeping(fixed))

  def forget(): Unit =
    measured = None
    chosen = Vector.empty
    composed = Vector.empty

  private def wide(node: Node): Double = math.ceil(node.prefWidth(-1))

  // Measured in the scene, where the stylesheets that count are, and out of sight.
  private def measureAll(measurer: Pane): SingleLine.Measure =
    measured.getOrElse {
      sets.foreach { set =>
        set.spread()
        // A label is written by its state: a list shows its current entry.
        set.views.foreach(_.refresh())
        measurer.getChildren.add(set.node)
      }
      val probe = FxLinePanel.gap()
      measurer.getChildren.addAll(probe, over)
      measurer.applyCss()
      val gap  = FxLinePanel.Gap * unit
      val read = new SingleLine.Measure(
        sets.map(_.views.map(view => wide(view.node))),
        gap,
        sets.headOption.fold(0.0)(set => wide(set.arrow)) + gap,
        wide(probe),
        wide(over) + FxLinePanel.Before * unit
      )
      measurer.getChildren.clear()
      chosen = Vector.empty
      composed = Vector.empty
      measured = Some(read)
      read
    }

  // The ends are measured where they stand, or out of sight before they stand anywhere.
  private def widthOf(now: FxLineEnds, measurer: Pane): Double =
    (now.lead ++ now.chips).map { node =>
      if node.getParent == null then
        measurer.getChildren.add(node)
        measurer.applyCss()
      val margin =
        Option(HBox.getMargin(node)).fold(0.0)(insets => insets.getLeft + insets.getRight)
      wide(node) + margin
    }.sum

  def show(target: HBox, measurer: Pane, width: Double): Boolean =
    // Measuring takes what is shown out of its place.
    val had    = stops.map(_._3).find(stop => FxRibbonNodes.hasFocus(stop.node))
    val before = measured.isDefined
    val line   = measureAll(measurer)
    val now    = ends()
    fixed = widthOf(now, measurer)
    val solved = line.keeping(fixed).solve(tab, width).shown
    val last   = solved.lastIndexWhere(_ > 0)
    val groups = sets.indices.toVector.filter(solved(_) > 0).flatMap { index =>
      Vector[Node](sets(index).node, gaps(index))
    }
    val wanted = now.lead ++ groups ++ Vector(space) ++ now.chips ++
      Option.when(solved.contains(0))(over)
    val same = before && solved == chosen && wanted.size == composed.size &&
      wanted.zip(composed).forall(_ eq _) && (space.getParent eq target)
    if same then false
    else
      chosen = solved
      shownEnds = now
      sets.zip(solved).foreach { (set, count) =>
        if count > 0 then
          set.show(count)
          set.refresh()
      }
      gaps.zipWithIndex.foreach((gap, index) =>
        gap.pseudoClassStateChanged(FxLinePanel.Last, index == last)
      )
      composed = wanted
      measurer.getChildren.clear()
      target.getChildren.setAll(wanted*)
      // New in this pulse's layout: their look is worked out now, not with the next one.
      target.applyCss()
      // What had the focus is another node now, or behind an arrow.
      had.foreach(stop => stopFor(stop.id).foreach(_._3.node.requestFocus()))
      true

  private def overflowStop: Option[FxStop] = Option.when(chosen.contains(0)) {
    new FxStop(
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
  def stops: Vector[(Int, Int, FxStop)] =
    if chosen.isEmpty then Vector.empty
    else
      val lead   = shownEnds.leadStops.zipWithIndex.map((stop, at) => (0, at, stop))
      val groups = sets.zip(chosen).zipWithIndex.flatMap { case ((set, count), index) =>
        if count > 0 then set.stops.zipWithIndex.map((stop, at) => (index + 1, at, stop))
        else Vector.empty
      }
      val trail = (shownEnds.chipStops ++ overflowStop).zipWithIndex.map((stop, at) =>
        (sets.size + 1, at, stop)
      )
      lead ++ groups ++ trail

  def stopFor(id: String): Option[(Int, Int, FxStop)] =
    val now = stops
    now
      .find(_._3.id == id)
      .orElse(now.find(_._3.holds.contains(id)))
      .orElse(now.find(_._3.holds.contains(id.takeWhile(_ != ':'))))

  def refresh(): Unit = sets.zip(chosen).foreach((set, count) => if count > 0 then set.refresh())

private[fxribbon] object FxLinePanel:

  /** Between two controls of a group, and before the overflow button, in pixels. */
  val Gap: Double    = 2
  val Before: Double = 4

  val Last: javafx.css.PseudoClass = javafx.css.PseudoClass.getPseudoClass("last")

  /** What follows a group in the line: room with a hairline in its middle. */
  def gap(): Region =
    val made = new Region()
    made.getStyleClass.add("ember-ribbon-gap")
    made
