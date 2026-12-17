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
    parts: FxRibbonParts
):

  import FxRibbonNodes.unit

  private val make = parts.make

  val node: VBox = new VBox(2 * unit)
  node.getStyleClass.add("ember-ribbon-group")
  node.setAccessibleText(group.name)
  node.getProperties.put(FxEditorRibbon.GroupKey, group.id)

  private val body = new HBox(6 * unit)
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
          val space  = (82.0 - rows.size * 26) / (rows.size + 1)
          val column = new VBox(space * unit)
          column.setPadding(new Insets(space * unit, 0, 0, 0))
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
    button.getProperties.put(FxEditorRibbon.MenuKey, FxLayoutView.collapsedId(group.id))
    def unfold(byKeys: Boolean): Unit =
      parts.popups.toggle(button, byKeys)(new FxUnfoldedContent(group, parts))
    FxRibbonNodes.onAction(button)(unfold)
    body.getChildren.add(button)
    new FxStop(
      FxLayoutView.collapsedId(group.id),
      group.name,
      button,
      button,
      () => unfold(byKeys = true),
      Some(() => unfold(byKeys = true)),
      holds = group.items
    )

  private val launcher: Option[FxStop] =
    // Collapsed, the label is the button's and the launcher is in the popup.
    if layout.isEmpty then None
    else
      val line = new StackPane()
      line.setMinHeight(16 * unit)
      line.setPrefHeight(16 * unit)
      line.getChildren.add(make.text(RibbonLabels.plain(group.label), "ember-ribbon-group-label"))
      node.getChildren.add(line)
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

private[fxribbon] object FxLayoutView:

  def collapsedId(group: String): String = s"group:$group"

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

/** A collapsed group's popup: its widest layout, its label, its launcher (10.6). */
private[fxribbon] final class FxUnfoldedContent(group: ResolvedGroup, parts: FxRibbonParts)
    extends FxPopupContent:

  private val view = new FxLayoutView(group, group.layouts.headOption, parts)
  view.refresh()

  def node: Region = view.node

  override def classes: Vector[String] = Vector("ember-ribbon-unfolded")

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

/** The panel of one tab: its groups in the layouts the width allows (7.3 and 14.3). The layouts are
  * built and measured once, when the tab is first shown; the solver then chooses.
  */
private[fxribbon] final class FxTabPanel(val tab: ResolvedTab, parts: FxRibbonParts):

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
