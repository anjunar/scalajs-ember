package ember.editor.ribbon

import ember.editor.toolbar.*
import org.scalatest.funsuite.AnyFunSuite

/** Binding a definition to items (docs/RIBBON-PLAN.md, 5.1, 5.3 and 16.3). */
final class RibbonResolverSpec extends AnyFunSuite:

  import ControlSize.*

  private def ribbon(groups: RibbonGroup*) =
    new Ribbon(
      Vector(
        new RibbonTab("a", "A", groups.toVector),
        new RibbonTab(
          "b",
          "B",
          Vector(
            new RibbonGroup(
              "rest",
              "Rest",
              Vector(GroupLayout.of(Column.stack(new Control.Button("z"))))
            )
          )
        )
      ),
      Vector("undo")
    )

  private def group(id: String, columns: Column*) =
    new RibbonGroup(id, id, Vector(GroupLayout.of(columns*)))

  private def toolbar(items: ToolbarItem*) = Vector(ToolbarGroup("Tools", items.toVector))

  test("what is not there is left out, with what holds nothing without it") {
    val t        = new RibbonTesting()
    val resolved = RibbonResolver.resolve(
      ribbon(
        group(
          "one",
          Column.Tall(new Control.Button("gone", Large)),
          Column.stack(new Control.Button("x"))
        ),
        group(
          "two",
          Column.stack(new Control.Button("gone"), new Control.Heading("Only a heading"))
        ),
        group(
          "menu",
          Column.Tall(new Control.Menu("m", "M", "icon", Vector(MenuEntry.Item("gone")))),
          Column.strip(
            Vector(new Control.Button("x"), new Control.Separator(), new Control.Button("gone")),
            Vector(new Control.Button("gone"), new Control.Separator(), new Control.Button("y"))
          )
        )
      ),
      toolbar(t.action("x"), t.action("y"), t.action("undo"))
    )
    assert(resolved.tabs.map(_.id) == Vector("a"), "a tab without a group goes")
    val tab = resolved.tabs.head
    assert(tab.groups.map(_.id) == Vector("one", "menu"))
    assert(tab.groups(0).layouts.head.columns.size == 1)
    // The menu without entries goes; a separator at the end of a row with it.
    val columns = tab.groups(1).layouts.head.columns
    assert(columns.size == 1)
    assert(columns.head.controls.map(_.id) == Vector("x", "y"))
    assert(resolved.quickAccess.map(_.id) == Vector("undo"))
    assert(resolved.reports.isEmpty)
  }

  test("an item in each form, bound to its state and to what it does") {
    val t = new RibbonTesting()
    t.chosen = Map("align" -> 1)
    t.values = Map("size" -> 10.5, "ink" -> Some(0x00ff00), "width" -> 1.2)
    val items = toolbar(
      t.toggle("bold", "Bold", "format_bold"),
      t.dialog("find", "Find…"),
      t.choice("align", "Alignment", "left" -> "l", "centre" -> "c"),
      t.choice("spacing", "Spacing", "1.0"  -> "", "1.5"     -> ""),
      t.size("size"),
      t.colour("ink", "Automatic"),
      t.gallery("style", "Style", "Normal", "Title"),
      t.number("width", "Width"),
      t.grid("table", "Table"),
      t.action("paste", "Paste"),
      t.action("plain", "Paste Text")
    )
    val resolved = RibbonResolver.resolve(
      new Ribbon(
        Vector(
          new RibbonTab(
            "a",
            "A",
            Vector(
              group(
                "all",
                Column.strip(
                  Vector(
                    new Control.Check("bold"),
                    new Control.Button("find", Medium),
                    new Control.Choice("align", ChoiceForm.Segmented),
                    new Control.Choice(
                      "spacing",
                      ChoiceForm.MenuButton,
                      Small,
                      Vector(MenuEntry.Item("find"))
                    ),
                    new Control.Field("size", 54),
                    new Control.Colour("ink", ColourChoice.Tints),
                    new Control.Gallery("style", 3),
                    new Control.Stepper("width", 132, Some("W")),
                    new Control.Grid("table", Large),
                    new Control.Split(
                      "paste",
                      Vector(MenuEntry.Item("paste"), MenuEntry.Item("plain")),
                      Large
                    )
                  )
                )
              )
            )
          )
        ),
        Vector.empty
      ),
      items
    )
    assert(resolved.reports.isEmpty, resolved.reports)
    val controls = resolved.tabs.head.groups.head.layouts.head.controls
    def control[A <: BoundControl](at: Int): A = controls(at).asInstanceOf[A]

    val check = control[BoundControl.Check](0)
    assert(check.command.state == CommandState(true, Some("false")))
    val find = control[BoundControl.Button](1)
    assert(
      find.label == "Find" && find.command.run(t.host) == Right(()) && t.opened == Vector("Find…")
    )
    val align = control[BoundControl.Choice](2).choice
    assert(align.state == OptionState(true, Some(1)))
    assert(align.choose(0) == Right(()) && align.state.current.contains(0))
    val spacing = control[BoundControl.Choice](3)
    assert(spacing.items == Vector("spacing", "find"))
    val lines = MenuLines.of(spacing.menu, id => Option.when(id == "find")("Ctrl+F"))
    assert(lines.size == 4)
    lines(0) match
      case entry: MenuLine.Entry =>
        assert(entry.id == "spacing:0" && entry.mark == MenuMark.Radio(false))
        assert(entry.run(t.host) == Right(()) && spacing.choice.state.current.contains(0))
      case other => fail(other.toString)
    assert(lines(2) == MenuLine.Separator)
    lines(3) match
      case entry: MenuLine.Entry =>
        assert(entry.label == "Find…" && entry.shortcut.contains("Ctrl+F"))
      case other => fail(other.toString)
    val size = control[BoundControl.Field](4).value
    assert(
      size.state == ValueState(true, Some("10.5")) && size.suggestions == Vector("8", "10.5", "12")
    )
    assert(size.commit("12") == Right(()) && size.state.current.contains("12"))
    assert(size.commit("wide").isLeft && size.state.current.contains("12"))
    val ink = control[BoundControl.Colour](5).colour
    assert(ink.state.current.contains(Some(0x00ff00)) && ink.none.contains("Automatic"))
    assert(ink.suggestions == Vector(0xffff00, 0x00ff00))
    assert(ink.set(None) == Right(()) && ink.state.current.contains(None))
    assert(ink.set(Some(0x0000af)) == Right(()) && ink.state.current.contains(Some(0x0000af)))
    val style = control[BoundControl.Gallery](6).gallery
    assert(style.entries.map(_.label) == Vector("Normal", "Title") && style.state.current.isEmpty)
    assert(style.entries eq style.entries)
    assert(style.choose(1) == Right(()) && style.state.current.contains(1))
    val width = control[BoundControl.Stepper](7)
    assert(width.caption == "W" && width.name == "Width")
    assert(width.number.next(Some(1.2), up = true) == 1.5)
    assert(width.number.next(Some(1.5), up = true) == 2.0)
    assert(width.number.next(Some(1.2), up = false) == 1.0)
    assert(width.number.next(Some(20), up = true) == 20)
    assert(width.number.next(None, up = true) == 0.5)
    assert(
      control[BoundControl.Grid](8).grid.choose(2, 3) == Right(()) && t.done.last == "table=2,3"
    )
    assert(control[BoundControl.Split](9).items == Vector("paste", "plain"))
  }

  test("an unavailable item does nothing and says so") {
    val t = new RibbonTesting()
    t.unavailable = Set("x", "align", "ink", "style", "find")
    val resolved = RibbonResolver.resolve(
      new Ribbon(Vector.empty, Vector("x")),
      toolbar(
        t.action("x"),
        t.choice("align", "Alignment", "a" -> "i", "b" -> "i"),
        t.colour("ink", "None"),
        t.gallery("style", "Style", "A"),
        t.dialog("find", "Find…")
      )
    )
    assert(!resolved.quickAccess.head.state.enabled)
    assert(resolved.quickAccess.head.run(t.host) == Right(()))
    resolved.tabs.flatMap(_.groups).flatMap(_.layouts.head.controls).foreach {
      case c: BoundControl.Choice        => assert(c.choice.choose(0) == Right(()))
      case c: BoundControl.Colour        => assert(c.colour.set(Some(1)) == Right(()))
      case c: BoundControl.GalleryButton => assert(c.gallery.choose(0) == Right(()))
      case c: BoundControl.Button        => assert(c.command.run(t.host) == Right(()))
      case _                             => ()
    }
    assert(t.done.isEmpty && t.opened.isEmpty)
    assert(!MenuLines.available(Vector(new BoundEntry.Command(resolved.quickAccess.head))))
  }

  test("a form the item cannot fill is reported, and the item stands on More") {
    val t        = new RibbonTesting()
    val resolved = RibbonResolver.resolve(
      ribbon(
        group(
          "wrong",
          Column.stack(
            new Control.Check("plain"),
            new Control.Choice("bare", ChoiceForm.Segmented),
            new Control.Field("plain", 10)
          )
        ),
        group("z", Column.stack(new Control.Button("ok")))
      ),
      toolbar(t.action("plain"), t.action("ok"), t.action("z"), t.choice("bare", "Bare", "a" -> ""))
    )
    assert(
      resolved.reports.map {
        case RibbonReport.WrongForm(item, _) => item; case other => other.toString
      } ==
        Vector("plain", "bare", "plain")
    )
    assert(resolved.tabs.map(_.id) == Vector("a", "b", "more"))
    assert(resolved.tab("more").get.groups.flatMap(_.items) == Vector("plain", "bare"))
  }

  test("what no control places stands on More, by toolbar group, in the form of its kind") {
    val t     = new RibbonTesting()
    val tools = Vector(
      ToolbarGroup(
        "First",
        Vector(t.action("z"), t.action("a1"), t.action("a2"), t.action("a3"), t.action("a4"))
      ),
      ToolbarGroup("Second", Vector(t.action("hidden"), t.action("ok"))),
      ToolbarGroup("Third", Vector(t.size("size"), t.choice("c", "C", "a" -> "i", "b" -> "i")))
    )
    val definition =
      ribbon(group("g", Column.stack(new Control.Button("ok")))).withHidden(Set("hidden"))
    val resolved =
      RibbonResolver.resolve(definition, tools, Vector(t.action("mine")), Some("Weitere"))
    val more = resolved.tab(RibbonResolver.More).get
    assert(resolved.tabs.last.id == RibbonResolver.More && more.label == "Weitere")
    assert(more.groups.map(_.label) == Vector("First", "Third"))
    assert(
      more.groups(0).layouts.head.columns.map(_.controls.map(_.id)) == Vector(
        Vector("a1", "a2", "a3"),
        Vector("a4")
      )
    )
    assert(
      more.groups(1).layouts.head.controls.map(_.getClass.getSimpleName) == Vector(
        "Field",
        "Choice"
      )
    )
    // A ribbon item nobody places is not shown: only the toolbar's are owed.
    assert(!resolved.items("mine") && !resolved.items("hidden"))
    // Without the tab they are reported.
    val strict = RibbonResolver.resolve(definition, tools, Vector.empty, None)
    assert(strict.tab(RibbonResolver.More).isEmpty)
    assert(
      strict.reports == Vector("a1", "a2", "a3", "a4", "size", "c").map(RibbonReport.NotPlaced(_))
    )
  }

  test(
    "a ribbon of one tab takes what is left at its end; More stands before the contextual tabs"
  ) {
    val t   = new RibbonTesting()
    val one = new Ribbon(
      Vector(
        new RibbonTab("m", "M", Vector(group("g", Column.stack(new Control.Button("ok"))))),
        new RibbonTab(
          "ctx",
          "C",
          Vector(group("c", Column.stack(new Control.Button("in")))),
          Some(new RibbonContext("ctx", () => false, ContextSelect.Never))
        )
      ),
      Vector.empty
    )
    val tools    = toolbar(t.action("ok"), t.action("in"), t.action("left"))
    val resolved = RibbonResolver.resolve(one, tools)
    assert(resolved.tabs.map(_.id) == Vector("m", "ctx"))
    assert(resolved.tabs.head.groups.map(_.id) == Vector("g", "more-0"))
    val two = one.withTabs(
      one.tabs :+ new RibbonTab(
        "n",
        "N",
        Vector(group("n", Column.stack(new Control.Button("ok"))))
      )
    )
    assert(RibbonResolver.resolve(two, tools).tabs.map(_.id) == Vector("m", "n", "more", "ctx"))
  }

  test("a layout that loses an item is reported") {
    val t      = new RibbonTesting()
    val layout = new RibbonGroup(
      "g",
      "G",
      Vector(
        GroupLayout.of(Column.stack(new Control.Button("x"), new Control.Button("y"))),
        GroupLayout.of(Column.stack(new Control.Button("x")))
      )
    )
    val resolved =
      RibbonResolver.resolve(ribbon(layout), toolbar(t.action("x"), t.action("y"), t.action("z")))
    assert(resolved.reports == Vector(RibbonReport.LayoutItems("a", "g", 1, Vector("y"))))
  }

  test("the definition's icons win over the item's, for an option as well") {
    val t          = new RibbonTesting()
    val definition = ribbon(
      group(
        "g",
        Column.stack(new Control.Button("x"), new Control.Choice("c", ChoiceForm.Segmented))
      )
    ).withIcons(Map("x" -> "own", "c:1" -> "second"))
    val resolved = RibbonResolver.resolve(
      definition,
      toolbar(
        t.action("x", "X", "items"),
        t.choice("c", "C", "a" -> "first", "b" -> ""),
        t.action("z")
      )
    )
    val tabGroup = resolved.tab("a").get.groups.head
    assert(tabGroup.icon.contains("own"), "the first control's icon stands for the group")
    tabGroup.layouts.head.controls match
      case Vector(x: BoundControl.Button, c: BoundControl.Choice) =>
        assert(x.command.icon.contains("own"))
        assert(c.choice.options.map(_.icon) == Vector(Some("first"), Some("second")))
      case other => fail(other.toString)
  }

  test("a resolved ribbon as text") {
    val t        = new RibbonTesting()
    val resolved = RibbonResolver.resolve(
      ribbon(
        new RibbonGroup(
          "g",
          "Seiten­zahl",
          Vector(
            GroupLayout.of(
              Column.Tall(
                new Control.Split("x", Vector(MenuEntry.Item("x"), MenuEntry.Item("y")), Large)
              ),
              Column.stack(new Control.Heading("H"), new Control.Stepper("n", 132, Some("N")))
            )
          ),
          launcher = Some("d"),
          icon = Some("i"),
          essentials = Vector("n")
        )
      ),
      toolbar(
        t.action("x"),
        t.action("y"),
        t.dialog("d", "D…"),
        t.action("z"),
        t.number("n", "Num"),
        t.action("undo")
      )
    )
    assert(
      RibbonPrinter.render(resolved) ==
        """quick access: undo
          |tab a "A"
          |  group g "Seiten-zahl", icon i, launcher d
          |    0: x:L split(x, y) | "H" / n:stepper 132 "N"
          |    line: n
          |tab b "B"
          |  group rest "Rest"
          |    0: z:S
          |    line: z
          |""".stripMargin
    )
  }
