package ember.editor.ribbon

import org.scalatest.funsuite.AnyFunSuite

/** How fragments become a ribbon (docs/RIBBON-PLAN.md, 5.4). */
final class RibbonMergeSpec extends AnyFunSuite:

  private def large(id: String)  = Column.Tall(new Control.Button(id, ControlSize.Large))
  private def medium(id: String) = Column.stack(new Control.Button(id, ControlSize.Medium))

  private def group(id: String, layouts: GroupLayout*) = new RibbonGroup(id, id, layouts.toVector)
  private def tab(id: String, groups: RibbonGroup*)    = new RibbonTab(id, id, groups.toVector)
  private def simple(id: String)                       = group(id, GroupLayout.of(large(id)))

  private val base = new RibbonFragment()
    .withTabs(
      tab("home", simple("font"))                     -> Place.Last,
      tab("insert", simple("pages"), simple("links")) -> Place.Last,
      tab("view", simple("zoom"))                     -> Place.Last,
      tab("table", simple("rows")).withContext(
        Some(new RibbonContext("table", () => true, ContextSelect.Never))
      ) -> Place.Last
    )
    .withQuickAccess("undo", "redo")

  private def ids(merged: RibbonMerge.Merged) = merged.ribbon.tabs.map(_.id)

  test("tabs and groups go where their fragments say") {
    val merged = RibbonMerge.merge(
      Vector(
        base,
        new RibbonFragment()
          .withTabs(tab("layout", simple("setup")) -> Place.After("insert"))
          .withGroups(
            ("insert", simple("text"), Place.After("links")),
            ("insert", simple("first"), Place.First),
            ("home", simple("before"), Place.Before("font"))
          ),
        new RibbonFragment()
          .withTabs(tab("file", simple("document")) -> Place.First)
          .withQuickAccess("save", "undo")
          .withHidden("old")
          .withIcons(Map("save" -> "save"))
      )
    )
    assert(merged.reports.isEmpty)
    assert(ids(merged) == Vector("file", "home", "insert", "layout", "view", "table"))
    assert(
      merged.ribbon.tab("insert").get.groups.map(_.id) == Vector("first", "pages", "links", "text")
    )
    assert(merged.ribbon.tab("home").get.groups.map(_.id) == Vector("before", "font"))
    assert(merged.ribbon.quickAccess == Vector("undo", "redo", "save"))
    assert(merged.ribbon.hidden == Set("old") && merged.ribbon.icons == Map("save" -> "save"))
  }

  test("several neighbours give the same order however the modules come") {
    def module(id: String, after: String*) =
      new RibbonFragment().withTabs(tab(id, simple(id)) -> Place.After(after*))
    val modules = Vector(
      module("layout", "insert"),
      module("references", "layout", "insert"),
      module("mailings", "references", "layout", "insert"),
      module("review", "mailings", "references", "layout", "insert")
    )
    modules.permutations.foreach { order =>
      val merged = RibbonMerge.merge(base +: order)
      assert(
        ids(merged) ==
          Vector("home", "insert", "layout", "references", "mailings", "review", "view", "table")
      )
      assert(merged.reports.isEmpty)
    }
    val few = RibbonMerge.merge(Vector(base, modules(3), modules(1)))
    assert(ids(few) == Vector("home", "insert", "references", "review", "view", "table"))
  }

  test("a place that is not there is the end, and reported; a group for no tab is reported") {
    val merged = RibbonMerge.merge(
      Vector(
        base,
        new RibbonFragment()
          .withTabs(tab("new", simple("a")) -> Place.After("nowhere", "gone"))
          .withGroups(
            ("missing", simple("b"), Place.Last),
            ("home", simple("c"), Place.Before("x"))
          )
      )
    )
    // The end of the fixed tabs: a contextual tab stays behind them.
    assert(ids(merged) == Vector("home", "insert", "view", "new", "table"))
    assert(merged.ribbon.tab("home").get.groups.map(_.id) == Vector("font", "c"))
    assert(
      merged.reports == Vector(
        RibbonReport.UnknownPlace("tab new", Vector("nowhere", "gone")),
        RibbonReport.UnknownTab("missing", "b"),
        RibbonReport.UnknownPlace("group home/c", Vector("x"))
      )
    )
  }

  test("a group with an id that is there joins it, layout by layout, stacks while they have room") {
    val links = group("links", GroupLayout.of(large("link")), GroupLayout.of(medium("link")))
    val more  =
      group("links", GroupLayout.of(large("reference")), GroupLayout.of(medium("reference")))
    val merged = RibbonMerge.merge(
      Vector(
        new RibbonFragment().withTabs(tab("insert", links) -> Place.Last),
        new RibbonFragment().withGroups(("insert", more, Place.Last))
      )
    )
    val joined = merged.ribbon.tab("insert").get.group("links").get
    assert(joined.layouts.map(_.items) == Vector.fill(2)(Vector("link", "reference")))
    assert(joined.layouts(0).columns.size == 2)
    // One stack of two rows and not two stacks.
    assert(joined.layouts(1).columns.size == 1)
    // Alone where the other is missing.
    val alone = RibbonMerge.merge(
      Vector(
        new RibbonFragment().withTabs(tab("insert") -> Place.Last),
        new RibbonFragment().withGroups(("insert", more, Place.Last))
      )
    )
    assert(
      alone.ribbon.tab("insert").get.group("links").get.layouts(1).items == Vector("reference")
    )
  }

  test("a tab with an id that is there joins it") {
    val merged = RibbonMerge.merge(
      Vector(
        base,
        new RibbonFragment().withTabs(
          tab("view", simple("zoom2"), simple("show")).withScaling(Vector("show")) -> Place.First
        )
      )
    )
    assert(ids(merged) == Vector("home", "insert", "view", "table"))
    assert(merged.ribbon.tab("view").get.groups.map(_.id) == Vector("zoom", "zoom2", "show"))
    assert(merged.ribbon.tab("view").get.scaling == Vector("show"))
  }

  test("a group id twice in one tab of one definition is reported") {
    val merged =
      RibbonMerge.merge(
        Vector(new RibbonFragment().withTabs(tab("t", simple("g"), simple("g")) -> Place.Last))
      )
    assert(merged.reports == Vector(RibbonReport.Duplicate("group t/g")))
  }

  test("an application customises with a plain function") {
    val ribbon = RibbonMerge.merge(Vector(base)).ribbon
    val own    = ribbon
      .withoutTab("view")
      .mapTab("home")(_.withLabel("Start").mapGroup("font")(_.withLabel("Schrift")))
    assert(own.tabs.map(_.id) == Vector("home", "insert", "table"))
    assert(own.tab("home").get.label == "Start")
    assert(own.tab("home").get.groups.head.label == "Schrift")
  }
