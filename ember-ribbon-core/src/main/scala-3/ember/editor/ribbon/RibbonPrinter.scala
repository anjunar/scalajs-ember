package ember.editor.ribbon

/** A resolved ribbon as text, one line per layout: for an application's golden file, which then
  * shows every change of what is placed where. The notation is the one of docs/RIBBON-PLAN.md,
  * section 6.
  */
object RibbonPrinter:

  def render(ribbon: ResolvedRibbon): String =
    val quick = s"quick access: ${ribbon.quickAccess.map(_.id).mkString(", ")}"
    (quick +: ribbon.tabs.flatMap(tab)).mkString("\n") + "\n"

  private def tab(tab: ResolvedTab): Vector[String] =
    val context = tab.context.fold("") { context =>
      val leave = tab.leave.fold("")(command => s", leave ${command.id}")
      s" [while ${context.id}, select ${context.select}$leave]"
    }
    val scaling = tab.order.map(index => tab.groups(index).id)
    Vector(s"""tab ${tab.id} "${shown(tab.label)}"$context""") ++
      Option.when(scaling.nonEmpty)(s"  shrinks: ${scaling.mkString(", ")}") ++
      Option.when(tab.touch.nonEmpty)(s"  touch: ${tab.touch.mkString(", ")}") ++
      tab.groups.flatMap(group)

  private def group(group: ResolvedGroup): Vector[String] =
    val launcher = group.launcher.fold("")(dialog => s", launcher ${dialog.id}")
    val icon     = group.icon.fold("")(name => s", icon $name")
    Vector(s"""  group ${group.id} "${shown(group.label)}"$icon$launcher""") ++
      group.layouts.zipWithIndex.map((layout, index) =>
        s"    $index: ${layout.columns.map(column).mkString(" | ")}"
      ) :+ s"    line: ${group.essentials.map(_.id).mkString(", ")}"

  private def shown(label: String): String = label.replace(RibbonLabels.SoftHyphen, '-')

  private def column(column: ResolvedColumn): String = column match
    case ResolvedColumn.Tall(one)      => control(one)
    case ResolvedColumn.Stack(stacked) => stacked.map(control).mkString(" / ")
    case ResolvedColumn.Strip(rows)    =>
      rows.map(_.map(control).mkString(" ")).mkString("{", " ; ", "}")

  private def size(size: ControlSize): String = size match
    case ControlSize.Large  => "L"
    case ControlSize.Medium => "M"
    case ControlSize.Small  => "S"

  private def menu(entries: Vector[BoundEntry]): String =
    if entries.isEmpty then ""
    else
      entries
        .map {
          case entry: BoundEntry.Command => entry.command.id
          case entry: BoundEntry.Options => s"options ${entry.choice.id}"
          case entry: BoundEntry.Header  => s"'${entry.label}'"
          case BoundEntry.Separator      => "-"
        }
        .mkString("(", ", ", ")")

  private def control(control: BoundControl): String = control match
    case c: BoundControl.Button => s"${c.id}:${size(c.size)}"
    case c: BoundControl.Split  => s"${c.id}:${size(c.size)} split${menu(c.menu)}"
    case c: BoundControl.Menu   => s"${c.id}:${size(c.size)} menu${menu(c.entries)}"
    case c: BoundControl.Choice =>
      val options = s"[${c.choice.options.size}]"
      c.form match
        case ChoiceForm.Segmented  => s"${c.id}:segmented$options"
        case ChoiceForm.MenuButton => s"${c.id}:${size(c.size)} choice$options${menu(c.extra)}"
        case ChoiceForm.Dropdown   => s"${c.id}:list$options"
        case ChoiceForm.RadioLarge => s"${c.id}:L radio$options"
    case c: BoundControl.Field         => s"${c.id}:field ${c.width.toInt}"
    case c: BoundControl.Colour        => s"${c.id}:colour ${c.offers.toString.toLowerCase}"
    case c: BoundControl.Gallery       => s"${c.id}:gallery x${c.columns}${menu(c.extra)}"
    case c: BoundControl.GalleryButton => s"${c.id}:${size(c.size)} gallery${menu(c.extra)}"
    case c: BoundControl.Grid          => s"${c.id}:${size(c.size)} grid${menu(c.extra)}"
    case c: BoundControl.Stepper       => s"""${c.id}:stepper ${c.width.toInt} "${c.caption}""""
    case c: BoundControl.Check         => s"${c.id}:check"
    case c: BoundControl.Heading       => s""""${c.label}""""
    case _: BoundControl.Separator     => "·"
