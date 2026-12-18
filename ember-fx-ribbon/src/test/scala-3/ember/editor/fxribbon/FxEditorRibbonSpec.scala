package ember.editor.fxribbon

import ember.editor.actions.*
import ember.editor.core.*
import ember.editor.fxtestkit.FxTestRuntime
import ember.editor.icons.EmberIcons
import ember.editor.ribbon.*
import javafx.event.Event
import javafx.scene.control.{Menu, MenuBar}
import javafx.scene.input.{KeyCode, KeyEvent, MouseEvent}
import javafx.stage.Screen
import org.scalatest.funsuite.AnyFunSuite

/** The ribbon on JavaFX over a real editor (docs/RIBBON-PLAN.md, 14.5 and the gate of RB3). The
  * single line, the ribbon's menu and the mail ribbon are `FxRibbonLineSpec` (RB4).
  */
final class FxEditorRibbonSpec extends AnyFunSuite:

  import FxRibbonFixture.golden

  private def fx[A](body: => A): A = FxTestRuntime.runOnFxAndWait()(body)

  // ---------------------------------------------------------------------------------------------
  // What it shows
  // ---------------------------------------------------------------------------------------------

  test("The ribbon stands where the toolbar was, and there is no toolbar in the scene"):
    FxRibbonFixture(new FxRibbonFixture()) { f =>
      val nodes = fx(f.all(f.scene.getRoot))
      assert(nodes.exists(_ eq f.ribbon.node))
      assert(f.editor.toolbar == null)
      assert(!nodes.exists(_.getStyleClass.contains("ember-toolbar")))
      // The File tab is the templates' and the options' here; one starts on Home all the same.
      assert(
        f.tabs == Vector(
          "file",
          "home",
          "insert",
          "layout",
          "references",
          "mailings",
          "review",
          "view"
        )
      )
      assert(f.ribbon.model.selected.exists(_.id == "home"))
      assert(fx(f.ribbon.node.getLayoutBounds.getHeight) == 146 * FxRibbonNodes.unit)
    }

  // The walk goes from every control it found in all four directions, as one who looks for a control.
  private def walk(f: FxRibbonFixture): Set[javafx.scene.Node] =
    val found        = scala.collection.mutable.LinkedHashSet.empty[javafx.scene.Node]
    val left         = scala.collection.mutable.Queue.empty[javafx.scene.Node]
    def meet(): Unit =
      val here = f.focused
      if f.said(here).startsWith("tab ") then ()
      else if found.add(here) then left.enqueue(here)
    fx(f.ribbon.focus())
    meet()
    while left.nonEmpty do
      val from = left.dequeue()
      for code <- Vector(KeyCode.RIGHT, KeyCode.DOWN, KeyCode.LEFT, KeyCode.UP) do
        fx(from.requestFocus())
        f.key(code)
        // Down on a control with nothing under it opens its popup.
        if f.popups.nonEmpty then f.key(KeyCode.ESCAPE)
        meet()
    found.toSet

  test("Every control of every tab is met with the arrow keys, and is what the golden list says"):
    FxRibbonFixture(new FxRibbonFixture()) { f =>
      val seen              = Vector.newBuilder[String]
      def visit(id: String) =
        fx(f.ribbon.select(id))
        f.settle()
        val stops = f.stops.map(_.node)
        val said  = stops.map(f.said)
        seen += s"# $id"
        seen ++= said
        seen += ""
        assert(walk(f) == stops.toSet, id)
        said
      val fixed = f.tabs.map(id => id -> visit(id))
      f.caretInTable()
      val table = "table" -> visit("table")
      fx(f.session.update(_.select(NodeSelection(Set(f.picture.id))): Unit))
      val picture = "picture" -> visit("picture")
      f.caret(0)
      fx(f.ribbon.select("insert"))
      f.settle()
      f.click(f.command("header"))
      val header = "header-footer" -> visit("header-footer")
      val all    = fixed ++ Vector(table, picture, header)
      val text   = seen.result().mkString("\n")
      for (id, said) <- all do assert(said == golden.getOrElse(id, Vector.empty), s"$id\n$text")
      assert(all.map(_._1).toSet == golden.keySet)
    }

  test("The layouts follow the width as the solver says for the measured widths"):
    // The classic ribbon at every width: by itself it gives way to the single line below 960 px.
    FxRibbonFixture(new FxRibbonFixture(options = FxRibbonFixture.classic)) { f =>
      val shown                      = Vector.newBuilder[String]
      def measure(tab: String): Unit =
        // Every layout of the tab is built, measured and chosen in one go (S-RB1).
        val took = fx {
          val from = System.nanoTime
          f.ribbon.select(tab)
          (System.nanoTime - from) / 1e6
        }
        shown += f"$tab shown after $took%.1f ms"
        for width <- Vector(1500, 1280, 1152, 1024, 960, 880, 800, 720, 640, 520, 400) do
          f.resize(width)
          val resolved = f.ribbon.model.ribbon.tab(tab).get
          val solved   = RibbonScaling.solve(
            f.ribbon.widths,
            resolved.order,
            0,
            f.scene.getWidth - 12 * FxRibbonNodes.unit
          )
          val expected = resolved.groups
            .zip(solved)
            .map((group, at) => group.id -> (if at == group.layouts.size then -1 else at))
          assert(f.ribbon.layouts == expected, s"$tab $width")
          // What is shown is as wide as measured, and fits where the solver says so.
          val wide = fx(
            f.all(f.ribbon.node)
              .filter(_.getProperties.containsKey(FxEditorRibbon.GroupKey))
              .map(_.getLayoutBounds.getWidth)
              .sum
          )
          val told = f.ribbon.widths.zip(solved).map((widths, at) => widths(at)).sum
          assert(math.abs(wide - told) <= 1, s"$tab $width: $wide, measured $told")
          assert(fx(f.ribbon.node.getLayoutBounds.getHeight) == 146 * FxRibbonNodes.unit)
          if width == 1500 then
            // For the plan's tables: from which width on every group has its widest layout, and none
            // is collapsed.
            def from(holds: Vector[Int] => Boolean): Int =
              (300 to 1600)
                .find(wide =>
                  holds(RibbonScaling.solve(f.ribbon.widths, resolved.order, 0, wide - 12.0))
                )
                .getOrElse(0)
            val widest = from(_.forall(_ == 0))
            val open   = from(
              _.zip(resolved.groups).forall((at, group) => at < group.layouts.size)
            )
            val widths = f.ribbon.widths.map(_.map(_.round).mkString("/")).mkString(" ")
            shown += s"$tab: widest from $widest, none collapsed from $open; $widths"
          // From 960 pixels on no tab collapses a group (7.5).
          if width >= 960 then assert(!f.ribbon.layouts.exists(_._2 < 0), s"$tab $width")
        f.resize(1500)
      f.tabs.foreach(measure)
      // The contextual tabs, each while its context holds (6.2).
      f.caretInTable()
      measure("table")
      fx(f.session.update(_.select(NodeSelection(Set(f.picture.id))): Unit))
      measure("picture")
      f.caret(0)
      fx(f.ribbon.select("insert"))
      f.settle()
      f.click(f.command("header"))
      measure("header-footer")
      f.click(f.command("close-header-footer"))
      // What a change of the selection costs: the states of the visible tab, read again.
      fx(f.ribbon.select("home"))
      f.caret(0, 3)
      val refresh = fx {
        (1 to 200).foreach(_ => f.ribbon.refresh())
        val from = System.nanoTime
        (1 to 200).foreach(_ => f.ribbon.refresh())
        (System.nanoTime - from) / 200 / 1e6
      }
      shown += f"Home read again in $refresh%.3f ms"
      info(shown.result().mkString("\n"))
    }

  test("The widths of Home's groups give the layouts of the plan's table (7.5)"):
    FxRibbonFixture(new FxRibbonFixture(options = FxRibbonFixture.classic)) { f =>
      // By width: clipboard, font, paragraph, styles, editing.
      val table = Vector(
        1280 -> Vector(0, 0, 0, 2, 0),
        1152 -> Vector(1, 0, 0, 2, 1),
        1024 -> Vector(1, 0, 0, 3, 1),
        960  -> Vector(1, 1, 0, 3, 1),
        800  -> Vector(1, 1, 1, 4, 1),
        720  -> Vector(1, 2, 1, 4, 1),
        640  -> Vector(1, 2, 1, -1, 1)
      )
      for (width, layouts) <- table do
        f.resize(width)
        assert(f.ribbon.layouts.map(_._2) == layouts, width)
    }

  // ---------------------------------------------------------------------------------------------
  // The pointer
  // ---------------------------------------------------------------------------------------------

  test("A click leaves the focus and the selection in the document"):
    FxRibbonFixture(new FxRibbonFixture()) { f =>
      f.caret(0, 3)
      f.focusDocument()
      val content = f.focused
      assert(f.documentFocused)
      f.click(f.command("bold"))
      assert(f.isOn("bold"))
      assert(f.focused eq content)
      // A tab, a menu and an entry of it, a colour, a gallery, a check, a step.
      f.click(f.menu("line-spacing"))
      assert(f.popups.size == 1 && (f.focused eq content))
      f.click(f.command("line-spacing:1"))
      assert(f.popups.isEmpty && (f.focused eq content))
      f.click(f.menu("text-color"))
      assert(f.focused eq content)
      f.click(f.menu("text-color"))
      assert(f.popups.isEmpty)
      f.click(f.command("style:open"))
      assert(f.popups.size == 1)
      f.click(f.tab("view"))
      assert(f.popups.isEmpty && (f.focused eq content))
      f.click(f.command("show-ruler"))
      assert(f.editor.rulerShown.contains(false) && (f.focused eq content))
      f.click(f.tab("layout"))
      val more = fx(f.all(f.ribbon.node))
        .filter(node => node.getProperties.get(FxEditorRibbon.ValueKey) == "up")
        .find(node => f.controlOf(node).contains("paragraph-indent-start"))
      f.click(more.get)
      assert(f.focused eq content)
      val selected = fx(f.session.selection)
      assert(selected.exists { case r: RangeSelection => !r.isCollapsed; case _ => false })
    }

  test("A press beside an open popup closes it and reaches what it is on"):
    FxRibbonFixture(new FxRibbonFixture()) { f =>
      f.caret(0, 3)
      f.focusDocument()
      f.click(f.menu("text-color"))
      assert(f.popups.size == 1)
      f.click(f.command("italic"))
      assert(f.popups.isEmpty && f.isOn("italic"))
      // Typing goes on without a popup the pointer opened.
      f.click(f.menu("text-color"))
      f.typeText("Das")
      assert(f.popups.isEmpty && f.text.startsWith("Das Satz hier."))
    }

  test("A field takes the focus: a click selects its text, Enter sets it and goes back"):
    FxRibbonFixture(new FxRibbonFixture()) { f =>
      f.caret(0, 3)
      f.focusDocument()
      val size = f.command("font-size").asInstanceOf[FxRibbonInput]
      f.click(size)
      assert(f.focused eq size)
      assert(fx(size.edited && size.getSelectedText == size.getText && size.getText.nonEmpty))
      f.typeText("18")
      assert(fx(size.getText) == "18")
      f.key(KeyCode.ENTER)
      assert(f.documentFocused)
      assert(fx(size.getText == "18" && !size.edited))
      assert(f.text.startsWith("Ein Satz"))
      // A press on another control sets what was typed first, and gives the focus back.
      f.click(size)
      f.typeText("20")
      f.click(f.command("bold"))
      assert(fx(size.getText) == "20" && f.isOn("bold") && f.documentFocused)
      // Its own list does not.
      f.click(size)
      f.click(f.menu("font-size"))
      assert(f.focused eq size)
      f.click(f.command("font-size:" + sizeAt(f, "18")))
      assert(fx(size.getText) == "18" && f.documentFocused)
      // Escape restores, and leaves the field as a cell.
      f.click(size)
      f.typeText("7")
      f.key(KeyCode.ESCAPE)
      assert((f.focused eq size) && fx(size.getText == "18" && !size.edited))
      f.key(KeyCode.ESCAPE)
      assert(f.documentFocused)
    }

  private def sizeAt(f: FxRibbonFixture, label: String): Int =
    f.ribbon.model.ribbon.tabs
      .flatMap(_.groups)
      .flatMap(_.layouts.head.controls)
      .collectFirst { case field: BoundControl.Field if field.id == "font-size" => field }
      .get
      .value
      .suggestions
      .indexOf(label)

  // ---------------------------------------------------------------------------------------------
  // The keyboard (9.2 and 9.3)
  // ---------------------------------------------------------------------------------------------

  test("Alt alone, F10 and Alt+F10 enter the ribbon with key tips, and Escape leaves it"):
    FxRibbonFixture(new FxRibbonFixture()) { f =>
      f.caret(0)
      val enters = Vector[(String, () => Unit)](
        "Alt"     -> (() => { f.press(KeyCode.ALT, alt = true); f.release(KeyCode.ALT) }),
        "F10"     -> (() => f.key(KeyCode.F10)),
        "Alt+F10" -> (() => f.key(KeyCode.F10, alt = true))
      )
      for (name, enter) <- enters do
        f.focusDocument()
        enter()
        assert(f.focused eq f.tab("home"), name)
        assert(f.ribbon.keyTips == KeyTipState.Tabs(), name)
        assert(
          f.ribbon.shownKeyTips == Vector("1", "2", "D", "S", "E", "L", "R", "N", "U", "A", "M"),
          name
        )
        f.key(KeyCode.ESCAPE)
        assert(f.documentFocused && f.ribbon.shownKeyTips.isEmpty, name)
      // Alt once more goes back, as in Word.
      f.press(KeyCode.ALT, alt = true)
      f.release(KeyCode.ALT)
      f.press(KeyCode.ALT, alt = true)
      f.release(KeyCode.ALT)
      assert(f.documentFocused)
    }

  test(
    "AltGr, Alt+Shift, Alt+Tab, a number typed with Alt and a held Alt with the mouse are no Alt alone"
  ):
    FxRibbonFixture(new FxRibbonFixture()) { f =>
      f.caret(0)
      def quiet(name: String)(keys: => Unit): Unit =
        f.focusDocument()
        keys
        f.settle()
        assert(f.documentFocused && f.ribbon.keyTips == KeyTipState.Idle, name)
      // As Windows sends AltGr: Ctrl, then the right Alt.
      quiet("AltGr+Q") {
        f.press(KeyCode.CONTROL, control = true)
        f.press(KeyCode.ALT_GRAPH, control = true, alt = true)
        f.press(KeyCode.Q, control = true, alt = true)
        f.release(KeyCode.Q, control = true, alt = true)
        f.release(KeyCode.CONTROL, alt = true)
        f.release(KeyCode.ALT_GRAPH)
      }
      quiet("AltGr alone, as Alt with Ctrl") {
        f.press(KeyCode.CONTROL, control = true)
        f.press(KeyCode.ALT, control = true, alt = true)
        f.release(KeyCode.CONTROL, alt = true)
        f.release(KeyCode.ALT)
      }
      quiet("Alt, then Shift") {
        f.press(KeyCode.ALT, alt = true)
        f.press(KeyCode.SHIFT, shift = true, alt = true)
        f.release(KeyCode.SHIFT, alt = true)
        f.release(KeyCode.ALT)
      }
      quiet("Shift, then Alt") {
        f.press(KeyCode.SHIFT, shift = true)
        f.press(KeyCode.ALT, shift = true, alt = true)
        f.release(KeyCode.ALT, shift = true)
        f.release(KeyCode.SHIFT)
      }
      quiet("Alt+Tab: the release goes to another window") {
        f.press(KeyCode.ALT, alt = true)
        f.press(KeyCode.TAB, alt = true)
        f.release(KeyCode.ALT)
      }
      quiet("Alt+0128 on the number pad") {
        f.press(KeyCode.ALT, alt = true)
        for code <- Vector(KeyCode.NUMPAD0, KeyCode.NUMPAD1, KeyCode.NUMPAD2, KeyCode.NUMPAD8) do
          f.press(code, alt = true)
          f.release(code, alt = true)
        f.release(KeyCode.ALT)
      }
      quiet("Alt held for a click") {
        f.press(KeyCode.ALT, alt = true)
        f.click(f.editor.editor.view.content)
        f.release(KeyCode.ALT)
      }
      quiet("a release without a press") { f.release(KeyCode.ALT) }
      // Held, Alt repeats: that is still Alt alone.
      f.press(KeyCode.ALT, alt = true)
      f.press(KeyCode.ALT, alt = true)
      f.release(KeyCode.ALT)
      assert(f.ribbon.keyTips == KeyTipState.Tabs())
    }

  test("With a menu bar in the window Alt alone and F10 stay the menu bar's"):
    FxRibbonFixture(new FxRibbonFixture()) { f =>
      fx {
        val bar = new MenuBar(new Menu("Datei"))
        f.editor.node.getChildren.add(0, bar)
      }
      f.settle()
      f.focusDocument()
      f.press(KeyCode.ALT, alt = true)
      f.release(KeyCode.ALT)
      f.key(KeyCode.F10)
      assert(f.ribbon.keyTips == KeyTipState.Idle)
      f.focusDocument()
      f.key(KeyCode.F10, alt = true)
      assert(f.ribbon.keyTips == KeyTipState.Tabs())
    }

  test("F6 and Ctrl+F6 walk document, ribbon and status bar, without key tips"):
    FxRibbonFixture(new FxRibbonFixture()) { f =>
      f.focusDocument()
      f.key(KeyCode.F6)
      assert(f.focused eq f.command("paste"))
      assert(f.ribbon.keyTips == KeyTipState.Idle)
      f.key(KeyCode.F6, control = true)
      assert(FxRibbonNodes.holds(f.editor.statusBarComponent.node, f.focused))
      f.key(KeyCode.F6)
      assert(f.documentFocused)
      f.key(KeyCode.F6, control = true, shift = true)
      assert(FxRibbonNodes.holds(f.editor.statusBarComponent.node, f.focused))
      // The control used last is where one comes back to.
      f.focusDocument()
      f.key(KeyCode.F6)
      f.key(KeyCode.RIGHT)
      val used = f.focused
      f.key(KeyCode.ESCAPE)
      assert(f.documentFocused)
      f.key(KeyCode.F6)
      assert(f.focused eq used)
    }

  test(
    "Ctrl+F1 leaves the tabs alone; a tab shows its panel over the document until a command ran"
  ):
    FxRibbonFixture(new FxRibbonFixture()) { f =>
      f.caret(0, 3)
      f.focusDocument()
      val below = fx(f.editor.editor.node.localToScene(0, 0).getY)
      f.key(KeyCode.F1, control = true)
      val unit = FxRibbonNodes.unit
      assert(f.ribbon.collapsed && f.documentFocused)
      assert(fx(f.ribbon.node.getLayoutBounds.getHeight) == 36 * unit)
      val moved = fx(f.editor.editor.node.localToScene(0, 0).getY)
      assert(math.abs(below - moved - 110 * unit) < 1)
      // A click on a tab lays the panel over the document, which stands still.
      f.click(f.tab("home"))
      assert(fx(f.command("bold").getScene != null))
      assert(fx(f.editor.editor.node.localToScene(0, 0).getY) == moved)
      f.click(f.command("bold"))
      assert(f.isOn("bold") && !panelShows(f))
      f.click(f.tab("home"))
      assert(panelShows(f))
      f.click(f.tab("home"))
      assert(!panelShows(f))
      // Beside it, it goes as well.
      f.click(f.tab("home"))
      f.click(f.editor.editor.view.content)
      assert(!panelShows(f))
      // Twice on a tab brings it back.
      f.click(f.tab("home"), clicks = 2)
      assert(!f.ribbon.collapsed && panelShows(f))
    }

  private def panelShows(f: FxRibbonFixture): Boolean = fx(
    f.all(f.ribbon.node).find(_.getStyleClass.contains("ember-ribbon-panel")).get.isVisible
  )

  test("A command run with the keyboard gives the focus back, and what the key types stays away"):
    FxRibbonFixture(new FxRibbonFixture()) { f =>
      f.caret(0, 3)
      f.focusDocument()
      val before = f.text
      f.key(KeyCode.F6)
      fx(f.command("bold").requestFocus())
      f.key(KeyCode.ENTER)
      assert(f.isOn("bold") && f.documentFocused && f.text == before)
      // By its key tip: the letters do not reach the document either.
      f.key(KeyCode.F10)
      f.key(KeyCode.S)
      assert(f.ribbon.keyTips == KeyTipState.Controls("home"))
      assert(f.ribbon.shownKeyTips.contains("V"))
      f.key(KeyCode.DIGIT2)
      assert(f.isOn("italic") && f.documentFocused && f.text == before)
      // Two keys, with the tips that cannot follow gone after the first.
      f.key(KeyCode.F10)
      f.key(KeyCode.S)
      f.key(KeyCode.A)
      assert(f.ribbon.shownKeyTips.forall(_.startsWith("A")) && f.ribbon.shownKeyTips.nonEmpty)
      f.key(KeyCode.Z)
      assert(f.isOn("bold") && f.documentFocused && f.text == before)
      assert(f.ribbon.model.ribbon.tab("home").isDefined)
    }

  test("Key tips open what opens, go through menus, and leave what cannot be used alone"):
    FxRibbonFixture(new FxRibbonFixture(options = FxRibbonFixture.classic)) { f =>
      f.caret(0, 3)
      f.focusDocument()
      f.key(KeyCode.F10)
      f.key(KeyCode.S)
      f.key(KeyCode.V)
      // The paste menu, with the focus on its first entry.
      assert(f.popups.size == 1 && f.focusedInPopup.isDefined)
      f.key(KeyCode.ESCAPE)
      assert(f.popups.isEmpty && (f.focused eq f.command("paste")))
      f.key(KeyCode.ESCAPE)
      // Undo cannot be used yet... unless something was done: redo cannot.
      f.key(KeyCode.F10)
      f.key(KeyCode.DIGIT2)
      assert(f.ribbon.keyTips == KeyTipState.Tabs())
      f.key(KeyCode.ESCAPE)
      // In a narrow ribbon a control is in a menu or a group's popup; its tip is the same.
      f.resize(400)
      assert(f.ribbon.layouts.contains("font" -> -1))
      f.focusDocument()
      f.key(KeyCode.F10)
      f.key(KeyCode.S)
      f.key(KeyCode.DIGIT1)
      assert(f.popups.isEmpty && f.documentFocused)
      f.resize(1500)
      assert(f.isOn("bold"))
    }

  test("Arrow keys end the key tips and go on as arrow keys; on a tab the selection follows"):
    FxRibbonFixture(new FxRibbonFixture()) { f =>
      f.focusDocument()
      f.key(KeyCode.F10)
      f.key(KeyCode.RIGHT)
      assert(f.ribbon.keyTips == KeyTipState.Idle)
      assert((f.focused eq f.tab("insert")) && f.ribbon.model.selected.exists(_.id == "insert"))
      f.key(KeyCode.END)
      assert(fx(f.focused.getProperties.get(FxEditorRibbon.MenuKey)) == RibbonModel.Menu)
      f.key(KeyCode.HOME)
      assert(fx(f.focused.getProperties.get(FxEditorRibbon.CommandKey)) == "undo")
      f.key(KeyCode.RIGHT, control = true)
      assert(f.focused eq f.tab("view"))
      f.key(KeyCode.DOWN)
      assert(f.said(f.focused).startsWith("option "))
      f.key(KeyCode.RIGHT, control = true)
      assert(f.focused eq f.command("show-ruler"))
      f.key(KeyCode.UP)
      assert(f.focused eq f.tab("view"))
      f.key(KeyCode.ENTER)
      assert(f.focused eq f.command("show-ruler"))
    }

  test("A field reached with the arrow keys is a cell; typing starts editing it"):
    FxRibbonFixture(new FxRibbonFixture()) { f =>
      f.caret(0, 3)
      f.focusDocument()
      f.key(KeyCode.F6)
      val family = f.command("font-family").asInstanceOf[FxRibbonInput]
      val size   = f.command("font-size").asInstanceOf[FxRibbonInput]
      fx(family.requestFocus())
      f.key(KeyCode.RIGHT)
      assert((f.focused eq size) && !fx(size.edited))
      f.key(KeyCode.LEFT)
      assert(f.focused eq family)
      f.key(KeyCode.RIGHT)
      // Nothing deletes a cell's text.
      val before = fx(size.getText)
      f.key(KeyCode.DELETE)
      f.key(KeyCode.BACK_SPACE)
      assert(fx(size.getText) == before)
      f.typeText("24")
      assert(fx(size.edited && size.getText == "24"))
      f.key(KeyCode.ENTER)
      assert(f.documentFocused && fx(size.getText) == "24")
      // Alt+Down opens the list, whose keys do not type into the field.
      f.key(KeyCode.F6)
      fx(size.requestFocus())
      f.key(KeyCode.DOWN, alt = true)
      assert(f.popups.size == 1)
      f.key(KeyCode.DIGIT7)
      assert(fx(size.getText) == "24")
      f.key(KeyCode.ENTER)
      assert(f.documentFocused && fx(size.getText) == "72")
    }

  test("The document's keys work from the ribbon"):
    FxRibbonFixture(new FxRibbonFixture()) { f =>
      f.caret(0, 3)
      f.focusDocument()
      f.click(f.command("bold"))
      f.key(KeyCode.F6)
      f.key(KeyCode.Z, control = true)
      assert(!f.isOn("bold"))
      assert(!f.documentFocused)
      f.key(KeyCode.B, control = true)
      assert(f.isOn("bold"))
    }

  // ---------------------------------------------------------------------------------------------
  // Popups
  // ---------------------------------------------------------------------------------------------

  test("No popup leaves the screen, at any of its corners"):
    FxRibbonFixture(
      new FxRibbonFixture(width = 700, height = 420, options = FxRibbonFixture.classic)
    ) { f =>
      val screen = fx(Screen.getPrimary.getVisualBounds)
      val places = fx {
        val (w, h) = (f.stage.getWidth, f.stage.getHeight)
        Vector(
          (screen.getMinX, screen.getMinY),
          (screen.getMaxX - w, screen.getMinY),
          (screen.getMinX, screen.getMaxY - h),
          (screen.getMaxX - w, screen.getMaxY - h),
          // The ribbon near the lower edge: what it opens stands above it.
          (screen.getMinX + 40, screen.getMaxY - 240)
        )
      }
      for (x, y) <- places do
        fx { f.stage.setX(x); f.stage.setY(y) }
        f.settle()
        for (tab, ids) <- Vector(
            "home"   -> Vector("font-family", "font-size", "text-color", "paste"),
            "insert" -> Vector("symbol", "table-grid")
          )
        do
          fx(f.ribbon.select(tab))
          f.settle()
          for id <- ids do
            val opener = scala.util.Try(f.menu(id)).toOption
            for node <- opener if fx(node.getScene != null) do
              f.click(node)
              assert(f.popups.size == 1, s"$id at $x $y")
              val popup = f.popups.head
              val shell = fx(popup.getScene.getRoot.getChildrenUnmodifiable.get(0))
              val box   = f.onScreen(shell)
              assert(
                box.getMinX >= screen.getMinX && box.getMaxX <= screen.getMaxX,
                s"$id $x $y: $box"
              )
              assert(
                box.getMinY >= screen.getMinY && box.getMaxY <= screen.getMaxY,
                s"$id $x $y: $box"
              )
              // It never lies over the control that opened it.
              val over = f.onScreen(node)
              assert(box.getMinY >= over.getMaxY || box.getMaxY <= over.getMinY, s"$id $x $y")
              fx(f.ribbon.select(if tab == "home" then "view" else "home"))
              fx(f.ribbon.select(tab))
              f.settle()
              assert(f.popups.isEmpty)
    }

  test("The grid picker inserts what the arrow keys chose, the swatches set a colour"):
    FxRibbonFixture(new FxRibbonFixture()) { f =>
      f.caret(0)
      f.focusDocument()
      fx(f.ribbon.select("insert"))
      f.settle()
      fx(f.menu("table-grid").requestFocus())
      f.key(KeyCode.ENTER)
      assert(f.popups.size == 1)
      f.key(KeyCode.RIGHT)
      f.key(KeyCode.RIGHT)
      f.key(KeyCode.DOWN)
      val cell = f.focusedInPopup.get
      assert(fx(cell.getAccessibleText) == "Tabelle 3 × 2")
      def tables =
        fx(f.session.document.inDocumentOrder.count(_.isInstanceOf[ember.editor.table.TableNode]))
      val before = tables
      f.key(KeyCode.ENTER)
      assert(tables == before + 1 && f.documentFocused && f.popups.isEmpty)
      f.caret(0, 3)
      fx(f.ribbon.select("home"))
      f.settle()
      f.click(f.menu("text-color"))
      val swatch = fx(
        f.all(f.popups.head.getScene.getRoot)
          .find(_.getProperties.get(FxEditorRibbon.ValueKey) == "#af491f")
          .get
      )
      f.click(swatch)
      assert(f.popups.isEmpty)
      val bound = f.ribbon.model.ribbon.tabs
        .flatMap(_.groups)
        .flatMap(_.layouts.head.controls)
        .collectFirst {
          case colour: BoundControl.Colour if colour.id == "text-color" => colour
        }
        .get
      assert(fx(bound.colour.state.current).contains(Some(0xaf491f)))
    }

  // ---------------------------------------------------------------------------------------------
  // Contexts and pictures
  // ---------------------------------------------------------------------------------------------

  test("The tabs of a table, a picture and a header come and go with the selection"):
    FxRibbonFixture(new FxRibbonFixture()) { f =>
      f.caret(0)
      f.focusDocument()
      assert(!f.tabs.contains("table"))
      f.caretInTable()
      assert(f.tabs.lastOption.contains("table"))
      // It appears and does not take the tab one works in (6.2).
      assert(f.ribbon.model.selected.exists(_.id == "home"))
      fx(f.ribbon.select("table"))
      f.caret(0)
      assert(!f.tabs.contains("table") && f.ribbon.model.selected.exists(_.id == "home"))
      // A click on the picture selects it, a double click opens its tab.
      val place  = fx(f.editor.editor.view.positions.atomBoundsOf(f.picture.id).head)
      val view   = f.editor.editor.view.content
      val (x, y) = (place.getMinX + place.getWidth / 2, place.getMinY + place.getHeight / 2)
      f.clickAt(view, x, y)
      assert(fx(f.session.selection).contains(NodeSelection(Set(f.picture.id))))
      assert(f.tabs.contains("picture") && f.ribbon.model.selected.exists(_.id == "home"))
      assert(fx(f.editor.editor.view.highlightElements).nonEmpty)
      f.clickAt(view, x, y, clicks = 2)
      assert(f.ribbon.model.selected.exists(_.id == "picture"))
      // The arrow keys go on from its sides.
      f.focusDocument()
      f.key(KeyCode.RIGHT)
      val after = fx(f.session.selection)
      val block = fx(f.session.document.parentOf(f.picture.id)).get
      assert(
        after.exists {
          case range: RangeSelection => range.focus == Point.childrenBefore(block, 1)
          case _                     => false
        },
        after
      )
      // Out of its line, with the text around it, it is selected by a click just the same.
      fx(f.session.update(_.select(NodeSelection(Set(f.picture.id))): Unit))
      fx(f.ribbon.select("picture"))
      f.settle()
      f.click(f.menu("wrap-text"))
      f.click(f.command("wrap-text:1"))
      f.caret(0)
      val apart = fx(f.editor.editor.view.positions.atomBoundsOf(f.picture.id).head)
      assert(apart.getWidth == 120 && apart.getHeight == 80)
      f.clickAt(view, apart.getMinX + 60, apart.getMinY + 40)
      assert(fx(f.session.selection).contains(NodeSelection(Set(f.picture.id))))
      f.focusDocument()
      // Delete takes it away.
      f.key(KeyCode.DELETE)
      assert(
        fx(
          f.session.document.inDocumentOrder.count(_.isInstanceOf[ember.editor.image.ImageNode])
        ) == 0
      )
      f.caret(0)
      fx(f.ribbon.select("insert"))
      f.settle()
      f.click(f.command("header"))
      assert(f.ribbon.model.selected.exists(_.id == "header-footer"))
      f.click(f.command("close-header-footer"))
      assert(!f.tabs.contains("header-footer"))
    }

  // ---------------------------------------------------------------------------------------------
  // The rest
  // ---------------------------------------------------------------------------------------------

  test("The screen tip names a control, its keys and what it does, after a rest"):
    FxRibbonFixture(new FxRibbonFixture()) { f =>
      f.focusDocument()
      f.key(KeyCode.F6)
      fx(f.command("bold").requestFocus())
      Thread.sleep(800)
      val tip = f.popups
      assert(tip.size == 1)
      val words = fx(f.all(tip.head.getScene.getRoot).collect {
        case label: javafx.scene.control.Label => label.getText
      })
      assert(words.take(2) == Vector("Fett", "Strg+B") && words.size == 3, words)
      f.key(KeyCode.RIGHT)
      assert(f.popups.isEmpty)
      assert(fx(f.command("bold").getAccessibleHelp).startsWith("Strg+B. "))
    }

  test("The state is the application's to keep, and the ribbon starts with it"):
    var kept = Option.empty[RibbonState]
    FxRibbonFixture(
      new FxRibbonFixture(options =
        RibbonOptions()
          .withIcons(EmberIcons)
          .withState(new RibbonState(tab = Some("review"), collapsed = true))
          .withOnState(state => kept = Some(state))
      )
    ) { f =>
      assert(f.ribbon.model.selected.exists(_.id == "review") && f.ribbon.collapsed)
      f.key(KeyCode.F1, control = true)
      assert(kept.exists(!_.collapsed))
      f.click(f.tab("layout"))
      assert(kept.exists(_.tab.contains("layout")))
    }

  test("The ribbon follows a dark window"):
    FxRibbonFixture(new FxRibbonFixture(style = "-fx-base: #2b2b2b;")) { f =>
      f.click(f.menu("text-color"))
      val panel = fx {
        val shell = f.popups.head.getScene.getRoot.getChildrenUnmodifiable.get(0)
        shell.asInstanceOf[javafx.scene.layout.Region].getBackground.getFills.get(1).getFill
      }
      assert(panel.asInstanceOf[javafx.scene.paint.Color].getBrightness < 0.3)
    }

  test("Disposed with its editor, it listens to nothing any more"):
    FxRibbonFixture(new FxRibbonFixture()) { f =>
      val ribbon  = f.ribbon
      val session = f.session
      fx(com.anjunar.scalaee.ui.component.Runtime.unmount(f.editor))
      fx(ribbon.refresh())
      fx(
        Event.fireEvent(
          f.scene.getRoot,
          new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.F10, false, false, false, false)
        )
      )
      assert(ribbon.keyTips == KeyTipState.Idle)
      assert(session != null)
    }
