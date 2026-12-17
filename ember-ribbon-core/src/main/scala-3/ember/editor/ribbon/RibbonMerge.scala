package ember.editor.ribbon

/** Puts fragments together to a ribbon (docs/RIBBON-PLAN.md, 5.4): a pure function of the fragments
  * in their order, the base's first.
  *
  * A tab or a group with an id that is there already joins what is there (D-RB21): the columns of
  * its layouts go after those of the same layout, and two stacks become one while the panel's three
  * rows have room. So the cross-reference of the references module stands under the link of the
  * base, and on its own where there is no link.
  */
object RibbonMerge:

  /** A ribbon, and what could not be placed as asked. */
  final class Merged(val ribbon: Ribbon, val reports: Vector[RibbonReport])

  def merge(fragments: Vector[RibbonFragment]): Merged =
    var reports = Vector.empty[RibbonReport]
    var tabs    = Vector.empty[RibbonTab]

    fragments.foreach { fragment =>
      fragment.tabs.foreach { (tab, place) =>
        val own = joined(tab)
        reports ++= own._2
        tabs.indexWhere(_.id == tab.id) match
          case -1 =>
            val (next, report) = insert(tabs, own._1, place, _.id, s"tab ${tab.id}")
            tabs = next
            reports ++= report
          case at => tabs = tabs.updated(at, join(tabs(at), own._1))
      }
      fragment.groups.foreach { (tab, group, place) =>
        tabs.indexWhere(_.id == tab) match
          case -1 => reports :+= RibbonReport.UnknownTab(tab, group.id)
          case at =>
            val target = tabs(at)
            target.groups.indexWhere(_.id == group.id) match
              case -1 =>
                val (next, report) =
                  insert(target.groups, group, place, _.id, s"group $tab/${group.id}")
                tabs = tabs.updated(at, target.withGroups(next))
                reports ++= report
              case index =>
                tabs = tabs.updated(
                  at,
                  target.withGroups(
                    target.groups.updated(index, joinGroups(target.groups(index), group))
                  )
                )
      }
    }

    val ribbon = new Ribbon(
      // The contextual tabs after the fixed ones, as a strip shows them, each in its order.
      tabs.filter(_.context.isEmpty) ++ tabs.filter(_.context.isDefined),
      fragments.flatMap(_.quickAccess).distinct,
      fragments.flatMap(_.hidden).toSet,
      fragments.foldLeft(Map.empty[String, String])(_ ++ _.icons)
    )
    new Merged(ribbon, reports)

  // A tab of one fragment with its own groups of one id put together, which a definition should not
  // have.
  private def joined(tab: RibbonTab): (RibbonTab, Vector[RibbonReport]) =
    val twice = tab.groups.map(_.id).diff(tab.groups.map(_.id).distinct).distinct
    if twice.isEmpty then (tab, Vector.empty)
    else
      val groups = tab.groups.foldLeft(Vector.empty[RibbonGroup]) { (known, group) =>
        known.indexWhere(_.id == group.id) match
          case -1 => known :+ group
          case at => known.updated(at, joinGroups(known(at), group))
      }
      (tab.withGroups(groups), twice.map(id => RibbonReport.Duplicate(s"group ${tab.id}/$id")))

  private def join(there: RibbonTab, more: RibbonTab): RibbonTab =
    val groups = more.groups.foldLeft(there.groups) { (known, group) =>
      known.indexWhere(_.id == group.id) match
        case -1 => known :+ group
        case at => known.updated(at, joinGroups(known(at), group))
    }
    there
      .withGroups(groups)
      .withScaling(there.scaling ++ more.scaling)
      .withTouch((there.touch ++ more.touch).distinct)
      .withContext(there.context.orElse(more.context))

  private def joinGroups(there: RibbonGroup, more: RibbonGroup): RibbonGroup =
    val count   = math.max(there.layouts.size, more.layouts.size)
    val layouts = Vector.tabulate(count) { index =>
      // The one with fewer layouts keeps its narrowest.
      val left  = there.layouts.lift(index).orElse(there.layouts.lastOption)
      val right = more.layouts.lift(index).orElse(more.layouts.lastOption)
      new GroupLayout(
        joinColumns(left.fold(Vector.empty)(_.columns), right.fold(Vector.empty)(_.columns))
      )
    }
    new RibbonGroup(
      there.id,
      there.label,
      layouts,
      there.launcher.orElse(more.launcher),
      there.icon.orElse(more.icon),
      (there.essentials ++ more.essentials).distinct
    )

  private def joinColumns(left: Vector[Column], right: Vector[Column]): Vector[Column] =
    (left.lastOption, right.headOption) match
      case (Some(Column.Stack(above)), Some(Column.Stack(below)))
          if above.size + below.size <= Rows =>
        (left.init :+ Column.Stack(above ++ below)) ++ right.tail
      case _ => left ++ right

  /** The rows of the panel. */
  val Rows: Int = 3

  private def insert[A](
      there: Vector[A],
      added: A,
      place: Place,
      idOf: A => String,
      what: String
  ): (Vector[A], Vector[RibbonReport]) =
    def at(ids: Seq[String], offset: Int): (Vector[A], Vector[RibbonReport]) =
      ids.iterator.map(id => there.indexWhere(idOf(_) == id)).find(_ >= 0) match
        case Some(index) => (there.patch(index + offset, Vector(added), 0), Vector.empty)
        case None        => (there :+ added, Vector(RibbonReport.UnknownPlace(what, ids.toVector)))
    place match
      case Place.First        => (added +: there, Vector.empty)
      case Place.Last         => (there :+ added, Vector.empty)
      case Place.Before(ids*) => at(ids, 0)
      case Place.After(ids*)  => at(ids, 1)
