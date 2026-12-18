package ember.editor.ribbon

import ember.editor.toolbar.*

/** Binds a ribbon's definition to an editor's items (docs/RIBBON-PLAN.md, 5.1 and 16.3).
  *
  * An item that is not there takes its control with it; a column, a row, a menu, a group or a tab
  * that is left empty goes as well. So one definition serves the full editor and the mail composer,
  * and an application that leaves a feature out does not write a ribbon for it.
  *
  * Nothing the toolbar has is lost: an item of its groups that no control places, and that the
  * definition does not hide, stands on a last tab "More", one ribbon group per toolbar group, each
  * item in the form its kind has by default. A ribbon of one tab takes those groups at its end.
  */
object RibbonResolver:

  /** The id of the tab of the items no control places. */
  val More: String = "more"

  /** @param toolbar
    *   the editor's toolbar groups, whose every item the ribbon shows
    * @param items
    *   the ribbon's own items, shown where the definition places them
    * @param more
    *   the label of the tab "More"; without one its items are left out and reported
    * @param written
    *   how the ribbon writes a label: with the soft hyphens a language gives its long words
    * @param named
    *   what the ribbon calls an option of a choice or an entry of a gallery, by the item's id and
    *   the option's label: a style's name in the user's language
    * @param earlier
    *   what the merge reported, so that the resolved ribbon has all reports
    */
  def resolve(
      ribbon: Ribbon,
      toolbar: Vector[ToolbarGroup],
      items: Vector[ToolbarItem] = Vector.empty,
      more: Option[String] = Some("More"),
      written: String => String = identity,
      named: (String, String) => String = (_, label) => label,
      earlier: Vector[RibbonReport] = Vector.empty
  ): ResolvedRibbon =
    val known   = (toolbar.flatMap(_.items) ++ items).reverseIterator.map(i => i.id -> i).toMap
    val binding = new Binding(known, Dress(ribbon.icons.get, written, named))
    val twice   = ribbon.tabs.map(_.id).diff(ribbon.tabs.map(_.id).distinct).distinct
    val tabs    = ribbon.tabs.flatMap(binding.tab)
    val quick   = ribbon.quickAccess.flatMap(known.get).flatMap(BoundCommand.of(_, binding.dress))

    val placed = quick.map(_.id).toSet ++ tabs.flatMap(_.groups).flatMap(_.items) ++ ribbon.hidden
    val left   = toolbar
      .map(group => group.label -> group.items.filterNot(item => placed(item.id)))
      .filter(_._2.nonEmpty)
    val (all, lost) =
      if left.isEmpty then (tabs, Vector.empty)
      else
        more match
          case None => (tabs, left.flatMap(_._2).map(item => RibbonReport.NotPlaced(item.id)))
          case Some(label) => (withLeft(tabs, label, left, binding), Vector.empty)

    new ResolvedRibbon(
      all,
      quick,
      earlier ++ twice.map(id => RibbonReport.Duplicate(s"tab $id")) ++ binding.reports ++ lost
    )

  private def withLeft(
      tabs: Vector[ResolvedTab],
      label: String,
      left: Vector[(String, Vector[ToolbarItem])],
      binding: Binding
  ): Vector[ResolvedTab] =
    val groups = left.zipWithIndex.flatMap { case ((name, items), index) =>
      val controls = items.flatMap(item => defaultForm(item, binding.dress.icon))
      val columns  = controls.grouped(RibbonMerge.Rows).map(Column.Stack(_)).toVector
      binding.group(
        More,
        new RibbonGroup(s"$More-$index", name, Vector(new GroupLayout(columns)))
      )
    }
    val fixed = tabs.filterNot(_.isContextual)
    if groups.isEmpty then tabs
    else if fixed.sizeIs == 1 then
      val only   = fixed.head
      val joined = new ResolvedTab(
        only.id,
        only.label,
        None,
        only.groups ++ groups,
        groups.indices.reverse.map(_ + only.groups.size).toVector ++ only.order,
        only.touch
      )
      tabs.map(tab => if tab eq only then joined else tab)
    else
      // The last of the fixed tabs, before the contextual ones.
      val tab =
        new ResolvedTab(More, label, None, groups, groups.indices.reverse.toVector, Vector.empty)
      (fixed :+ tab) ++ tabs.filter(_.isContextual)

  /** The form an item has where no definition gives it one (16.3). */
  def defaultForm(item: ToolbarItem, icon: String => Option[String]): Option[Control] = item match
    case _: ToolbarAction | _: ToolbarDialog =>
      Some(new Control.Button(item.id, ControlSize.Medium))
    case choice: ToolbarChoice[?] =>
      val drawn = choice.options.zipWithIndex.forall((option, index) =>
        option.icon.isDefined || icon(s"${choice.id}:$index").isDefined
      )
      val form =
        if drawn && choice.options.sizeIs <= 5 then ChoiceForm.Segmented else ChoiceForm.MenuButton
      Some(new Control.Choice(item.id, form, ControlSize.Medium))
    case value: ToolbarValue[?] =>
      value.kind match
        case ValueKind.Color      => Some(new Control.Colour(item.id))
        case ValueKind.FontSize   => Some(new Control.Field(item.id, 54))
        case ValueKind.FontFamily => Some(new Control.Field(item.id, 136))
    case _: ToolbarGallery[?] => Some(new Control.GalleryButton(item.id, ControlSize.Medium))
    case _: ToolbarNumber     => Some(new Control.Stepper(item.id, 132))
    case _: ToolbarGrid       => Some(new Control.Grid(item.id, ControlSize.Medium))
    case _                    => None

  private final class Binding(known: Map[String, ToolbarItem], val dress: Dress):

    var reports: Vector[RibbonReport] = Vector.empty

    private def wrong(item: String, reason: String): None.type =
      reports = (reports :+ RibbonReport.WrongForm(item, reason)).distinct
      None

    // The item that ends the context of the tab being bound: its button is the way out.
    private var wayOut = Option.empty[String]

    def tab(tab: RibbonTab): Option[ResolvedTab] =
      val twice = tab.groups.map(_.id).diff(tab.groups.map(_.id).distinct).distinct
      reports ++= twice.map(id => RibbonReport.Duplicate(s"group ${tab.id}/$id"))
      wayOut = tab.context.flatMap(_.leave)
      val groups =
        try tab.groups.distinctBy(_.id).flatMap(group(tab.id, _))
        finally wayOut = None
      val here = groups.flatMap(_.layouts).flatMap(_.controls).map(_.id).toSet
      Option.when(groups.nonEmpty)(
        new ResolvedTab(
          tab.id,
          dress.written(tab.label),
          tab.context,
          groups,
          tab.scaling.map(id => groups.indexWhere(_.id == id)).filter(_ >= 0),
          // A menu of the definition is no item, and stands in a tab all the same.
          tab.touch.filter(id => here(id) || known.contains(id)),
          tab.context.flatMap(_.leave).flatMap(known.get).flatMap(BoundCommand.of(_, dress))
        )
      )

    def group(tab: String, group: RibbonGroup): Option[ResolvedGroup] =
      val layouts = group.layouts.map(layout)
      val widest  = layouts.headOption.fold(Vector.empty)(_.items)
      // Only a heading or a separator is no group.
      Option.when(widest.nonEmpty) {
        layouts.zipWithIndex.drop(1).foreach { (layout, index) =>
          val here    = layout.items
          val missing = widest.filterNot(here.contains) ++ here.filterNot(widest.contains)
          if missing.nonEmpty then
            reports :+= RibbonReport.LayoutItems(tab, group.id, index, missing)
        }
        new ResolvedGroup(
          group.id,
          dress.written(group.label),
          group.icon.orElse(layouts.head.controls.iterator.flatMap(iconOf).nextOption()),
          layouts,
          group.launcher.flatMap(known.get).flatMap(BoundCommand.of(_, dress)),
          essentials(group, layouts.head)
        )
      }

    // The controls the single line shows, in the order in which the group keeps them: those the
    // definition names, by the control's id, or the group's as they stand. Where none of the named
    // ones is there the group's first control stands for it: a group in the line shows something.
    private def essentials(group: RibbonGroup, widest: ResolvedLayout): Vector[BoundControl] =
      val all   = widest.controls.filter(_.focusable)
      val named = group.essentials.flatMap(id => all.find(_.id == id)).distinct
      if group.essentials.isEmpty then all
      else if named.isEmpty then all.take(1)
      else named

    private def iconOf(control: BoundControl): Option[String] = control match
      case button: BoundControl.Button        => button.command.icon
      case split: BoundControl.Split          => split.command.icon
      case menu: BoundControl.Menu            => menu.icon
      case choice: BoundControl.Choice        => choice.choice.icon
      case field: BoundControl.Field          => field.value.icon
      case colour: BoundControl.Colour        => colour.colour.icon
      case gallery: BoundControl.Gallery      => gallery.gallery.icon
      case button: BoundControl.GalleryButton => button.gallery.icon
      case grid: BoundControl.Grid            => grid.icon
      case stepper: BoundControl.Stepper      => stepper.icon
      case check: BoundControl.Check          => check.command.icon
      case _                                  => None

    private def layout(layout: GroupLayout): ResolvedLayout =
      new ResolvedLayout(layout.columns.flatMap {
        case Column.Tall(one)      => control(one).map(ResolvedColumn.Tall(_))
        case Column.Stack(stacked) =>
          val bound = stacked.flatMap(control)
          Option.when(bound.exists(_.focusable))(ResolvedColumn.Stack(bound))
        case Column.Strip(rows) =>
          val bound = rows.map(row => trimmed(row.flatMap(control))).filter(_.exists(_.focusable))
          Option.when(bound.nonEmpty)(ResolvedColumn.Strip(bound))
      })

    // No separator at the ends of a row, nor two in a row, where controls beside it are left out.
    private def trimmed(row: Vector[BoundControl]): Vector[BoundControl] =
      def separator(control: BoundControl) = control.isInstanceOf[BoundControl.Separator]
      row
        .foldLeft(Vector.empty[BoundControl]) { (kept, control) =>
          if separator(control) && kept.lastOption.forall(separator) then kept else kept :+ control
        }
        .reverse
        .dropWhile(separator)
        .reverse

    private def entries(menu: Vector[MenuEntry]): Vector[BoundEntry] =
      val bound = menu.flatMap {
        case MenuEntry.Item(id) =>
          known.get(id).flatMap { item =>
            BoundCommand.of(item, dress) match
              case Some(command) => Some(new BoundEntry.Command(command))
              case None          => wrong(id, "only a command or a dialog is a menu entry")
          }
        case MenuEntry.Options(id) =>
          known.get(id).flatMap {
            case choice: ToolbarChoice[?] =>
              Some(new BoundEntry.Options(BoundChoice.of(choice, dress)))
            case _ => wrong(id, "only a choice has options")
          }
        case MenuEntry.Header(label) => Some(new BoundEntry.Header(label))
        case MenuEntry.Separator     => Some(BoundEntry.Separator)
      }
      // A heading without entries after it goes, and so does a line at an end or beside another.
      val headed = bound.zipWithIndex
        .filter {
          case (_: BoundEntry.Header, at) =>
            bound.lift(at + 1).exists {
              case _: BoundEntry.Header | BoundEntry.Separator => false
              case _                                           => true
            }
          case _ => true
        }
        .map(_._1)
      val lined = headed.foldLeft(Vector.empty[BoundEntry]) { (kept, entry) =>
        if entry == BoundEntry.Separator && kept.lastOption.forall(_ == BoundEntry.Separator) then
          kept
        else kept :+ entry
      }
      if lined.lastOption.contains(BoundEntry.Separator) then lined.init else lined

    private def command(id: String)(use: BoundCommand => Option[BoundControl]) =
      known
        .get(id)
        .flatMap(item =>
          BoundCommand.of(item, dress) match
            case Some(command) => use(command)
            case None          => wrong(id, "a button needs a command or a dialog")
        )

    private def control(control: Control): Option[BoundControl] = control match
      case button: Control.Button =>
        command(button.item)(command =>
          Some(new BoundControl.Button(command, button.size, wayOut.contains(command.id)))
        )
      case split: Control.Split =>
        val menu = entries(split.menu)
        command(split.item) { command =>
          // Only the main item in the menu: nothing to open.
          if menu.flatMap(_.items).exists(_ != command.id) then
            Some(new BoundControl.Split(command, menu, split.size))
          else Some(new BoundControl.Button(command, split.size))
        }
      case menu: Control.Menu =>
        val bound = entries(menu.entries)
        Option.when(bound.exists(_.items.nonEmpty))(
          new BoundControl.Menu(
            menu.id,
            dress.written(menu.label),
            Some(menu.icon),
            bound,
            menu.size
          )
        )
      case choice: Control.Choice =>
        known.get(choice.item).flatMap {
          case item: ToolbarChoice[?] =>
            val bound = BoundChoice.of(item, dress)
            val needs = choice.form == ChoiceForm.Segmented || choice.form == ChoiceForm.RadioLarge
            if needs && !bound.options.forall(_.icon.isDefined) then
              wrong(choice.item, "a button per option needs an icon for each")
            else
              Some(new BoundControl.Choice(bound, choice.form, choice.size, entries(choice.extra)))
          case _ => wrong(choice.item, "not a choice")
        }
      case field: Control.Field =>
        known.get(field.item).flatMap {
          case value: ToolbarValue[?] =>
            BoundValue.of(value, dress) match
              case bound: BoundValue => Some(new BoundControl.Field(bound, field.width))
              case _                 => wrong(field.item, "a colour is no field")
          case _ => wrong(field.item, "not a value")
        }
      case colour: Control.Colour =>
        known.get(colour.item).flatMap {
          case value: ToolbarValue[?] =>
            BoundValue.of(value, dress) match
              case bound: BoundColour => Some(new BoundControl.Colour(bound, colour.offers))
              case _                  => wrong(colour.item, "not a colour")
          case _ => wrong(colour.item, "not a value")
        }
      case gallery: Control.Gallery =>
        known.get(gallery.item).flatMap {
          case item: ToolbarGallery[?] =>
            Some(
              new BoundControl.Gallery(
                BoundGallery.of(item, dress),
                math.max(1, gallery.columns),
                entries(gallery.extra)
              )
            )
          case _ => wrong(gallery.item, "not a gallery")
        }
      case button: Control.GalleryButton =>
        known.get(button.item).flatMap {
          case item: ToolbarGallery[?] =>
            Some(
              new BoundControl.GalleryButton(
                BoundGallery.of(item, dress),
                button.size,
                button.form,
                entries(button.extra)
              )
            )
          case _ => wrong(button.item, "not a gallery")
        }
      case grid: Control.Grid =>
        known.get(grid.item).flatMap {
          case item: ToolbarGrid =>
            Some(
              new BoundControl.Grid(
                item,
                dress.icon(item.id).orElse(item.icon),
                dress.written(item.label),
                grid.size,
                entries(grid.extra)
              )
            )
          case _ => wrong(grid.item, "not a grid")
        }
      case stepper: Control.Stepper =>
        known.get(stepper.item).flatMap {
          case item: ToolbarNumber =>
            val caption = stepper.caption.getOrElse(RibbonLabels.panel(item.label))
            Some(
              new BoundControl.Stepper(
                item,
                dress.written(item.label),
                stepper.width,
                caption,
                dress.icon(item.id).orElse(item.icon)
              )
            )
          case _ => wrong(stepper.item, "not a number")
        }
      case check: Control.Check =>
        command(check.item) { command =>
          if command.state.pressed.isDefined then Some(new BoundControl.Check(command))
          else wrong(check.item, "a check box needs a pressed state")
        }
      case heading: Control.Heading => Some(new BoundControl.Heading(heading.label))
      case _: Control.Separator     => Some(new BoundControl.Separator)
