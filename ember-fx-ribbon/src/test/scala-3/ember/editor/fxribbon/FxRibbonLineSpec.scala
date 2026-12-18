package ember.editor.fxribbon

import ember.editor.actions.*
import ember.editor.core.*
import ember.editor.fxtestkit.FxTestRuntime
import ember.editor.icons.EmberIcons
import ember.editor.ribbon.*
import javafx.scene.Node
import javafx.scene.input.KeyCode
import javafx.stage.Screen
import org.scalatest.funsuite.AnyFunSuite

import scala.jdk.CollectionConverters.*

/** The single line on JavaFX over a real editor (docs/RIBBON-PLAN.md, 8.1 to 8.3, 6.4 and the gate
  * of RB4): Auto and the ribbon's own menu, what the line shows at a width, the mail ribbon of one
  * tab with its chips, and a strip too narrow for its tabs (F-RB23). The twin of the browser's
  * `ribbon-line.spec.mjs`.
  */
final class FxRibbonLineSpec extends AnyFunSuite:

  import FxRibbonFixture.{goldenOf, line as inOneLine}

  private def fx[A](body: => A): A = FxTestRuntime.runOnFxAndWait()(body)

  private val unit = FxRibbonNodes.unit

  private def mode(f: FxRibbonFixture): RibbonMode = fx(f.ribbon.shownLook.mode)

  // What the scene shows is what the solver says, drawn as the definition has it, and it fits.
  private def expectLine(f: FxRibbonFixture, where: String): Vector[Int] =
    val tab             = fx(f.ribbon.model.selected.get)
    val line            = fx(f.ribbon.line.map(_._2))
    val (measure, room) = fx(f.ribbon.lineMeasure.get)
    val solved          = measure.solve(tab, room)
    assert(line == solved.shown, where)
    val expected = tab.groups.zip(line).collect {
      case (group, count) if count > 0 =>
        group.id -> (group.line(count).map(_.id) ++
          Option.when(group.more(count))(RibbonModel.groupStop(group.id)))
    }
    assert(f.shownLine.filterNot(_._1 == "quick") == expected, where)
    assert(f.hasMenu(RibbonModel.Overflow) == line.contains(0), where)
    // What the row takes: its groups with what follows each, the chips and the overflow.
    val used = fx {
      val row = f
        .all(f.ribbon.node)
        .collectFirst {
          case row: javafx.scene.layout.HBox if row.getStyleClass.contains("ember-ribbon-line") =>
            row
        }
        .get
      row.getChildren.asScala.toVector.map { child =>
        val margin = Option(javafx.scene.layout.HBox.getMargin(child))
          .fold(0.0)(insets => insets.getLeft + insets.getRight)
        // The room between the groups and what stands at the line's end is no one's.
        if javafx.scene.layout.HBox.getHgrow(child) != null then 0.0
        else child.getLayoutBounds.getWidth + margin
      }.sum
    }
    // The overflow's room is kept whether its button shows or not.
    val kept = if line.contains(0) then 0.0 else 34 * unit
    assert(
      math.abs(used + kept - solved.width) <= 1,
      s"$where: $used drawn, ${solved.width} counted"
    )
    if line.zipWithIndex.exists((count, at) => count > 1 || (at > 0 && count > 0)) then
      assert(solved.width <= room + 0.01, where)
    line

  // The walk goes from every control it found in all four directions, as one who looks for a control.
  private def walk(f: FxRibbonFixture): Set[Node] =
    val found        = scala.collection.mutable.LinkedHashSet.empty[Node]
    val left         = scala.collection.mutable.Queue.empty[Node]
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
        // There is nothing under a control of the line: Down opens what opens.
        if f.popups.nonEmpty then f.key(KeyCode.ESCAPE)
        meet()
    found.toSet

  // ---------------------------------------------------------------------------------------------
  // Auto, and the ribbon's own menu (8.1)
  // ---------------------------------------------------------------------------------------------

  test("By itself the ribbon is classic from 960 px of its own width, and the single line below"):
    var told = Vector.empty[RibbonState]
    FxRibbonFixture(
      new FxRibbonFixture(options = RibbonOptions().withIcons(EmberIcons).withOnState(told :+= _))
    ) { f =>
      f.caret(0, 3)
      f.focusDocument()
      assert(mode(f) == RibbonMode.Classic && f.ribbonHeight == 146)
      // Windows gives a window a width to its own pixel, which is not always the scene's: the
      // threshold itself is the core's test, and the browser's.
      f.resize(964)
      assert(mode(f) == RibbonMode.Classic)
      f.resize(956)
      assert(mode(f) == RibbonMode.SingleLine)
      // The strip and one row: 36 and 44 px.
      assert(f.ribbonHeight == 80)
      assert(f.selectedTab == "home" && f.documentFocused)
      assert(f.shownLine.map(_._1) == Vector("clipboard", "font", "paragraph", "styles", "editing"))
      // The document under it has moved up by what the ribbon gave back, and no further.
      val under = fx(f.editor.editor.view.content.localToScene(0, 0).getY)
      f.resize(700)
      assert(mode(f) == RibbonMode.SingleLine && f.ribbonHeight == 80)
      assert(fx(f.editor.editor.view.content.localToScene(0, 0).getY) == under)
      f.resize(1280)
      assert(mode(f) == RibbonMode.Classic && f.ribbonHeight == 146)
      // Nothing of it is the application's to remember: the user chose nothing.
      assert(told.isEmpty)
    }

  test("The control that has the focus keeps it when the ribbon changes its look"):
    FxRibbonFixture(new FxRibbonFixture()) { f =>
      f.caret(0, 3)
      fx(f.ribbon.focus())
      fx(f.command("italic").requestFocus())
      f.resize(800)
      assert(mode(f) == RibbonMode.SingleLine)
      assert(f.focused eq f.command("italic"))
      f.resize(1500)
      assert(f.focused eq f.command("italic"))
      // What the line folds away gives the focus to what it is folded into.
      fx(f.command("strike").requestFocus())
      f.resize(800)
      assert(f.focused eq f.menu(RibbonModel.groupStop("font")))
    }

  test("The ribbon's menu chooses classic, the single line or by the width, and it is remembered"):
    var told = Vector.empty[RibbonState]
    FxRibbonFixture(
      new FxRibbonFixture(options = RibbonOptions().withIcons(EmberIcons).withOnState(told :+= _))
    ) { f =>
      f.caret(0, 3)
      f.focusDocument()
      def entries: Vector[String] = fx(
        f.popups.lastOption.toVector.flatMap(popup =>
          f.all(popup.getScene.getRoot)
            .filter(_.getStyleClass.contains("ember-ribbon-entry"))
            .map(entry =>
              val on = entry.getPseudoClassStates.asScala.exists(_.getPseudoClassName == "selected")
              (if on then "*" else "") + entry.getAccessibleText
            )
        )
      )
      f.click(f.menu(RibbonModel.Menu))
      assert(
        entries == Vector(
          "*Automatisch",
          "Klassisches Menüband",
          "Einzeiliges Menüband",
          "Nur Registerkarten anzeigen"
        )
      )
      assert(f.documentFocused)
      f.click(f.command("ribbon-mode:single-line"))
      assert(f.popups.isEmpty && mode(f) == RibbonMode.SingleLine && f.ribbonHeight == 80)
      assert(f.documentFocused && told.lastOption.exists(_.mode == RibbonMode.SingleLine))
      f.click(f.menu(RibbonModel.Menu))
      assert(entries.contains("*Einzeiliges Menüband"))
      f.click(f.command("ribbon-mode:classic"))
      assert(mode(f) == RibbonMode.Classic)
      // What the user chose holds at every width.
      f.resize(700)
      assert(mode(f) == RibbonMode.Classic && f.ribbonHeight == 146)
      assert(RibbonState.decode(told.last.encode).exists(_.mode == RibbonMode.Classic))
      // With the keyboard: M of the first level, the focus on what is chosen, and back.
      f.key(KeyCode.F10)
      f.key(KeyCode.M)
      assert(f.focusedInPopup.exists(_ eq f.command("ribbon-mode:classic")))
      f.key(KeyCode.UP)
      assert(f.focusedInPopup.exists(_ eq f.command("ribbon-mode:auto")))
      f.key(KeyCode.ENTER)
      assert(f.popups.isEmpty && f.documentFocused)
      assert(mode(f) == RibbonMode.SingleLine && told.last.mode == RibbonMode.Auto)
      f.resize(1500)
      assert(mode(f) == RibbonMode.Classic)
      // Only the tabs, from the same menu.
      f.click(f.menu(RibbonModel.Menu))
      f.click(f.command("ribbon-collapse"))
      assert(fx(f.ribbon.collapsed) && f.ribbonHeight == 36)
      f.click(f.menu(RibbonModel.Menu))
      assert(entries.contains("*Nur Registerkarten anzeigen"))
      f.click(f.command("ribbon-collapse"))
      assert(!fx(f.ribbon.collapsed) && f.ribbonHeight == 146)
    }

  test("A mode the application fixed is not the user's to choose, nor the width's"):
    FxRibbonFixture(new FxRibbonFixture(width = 700, options = FxRibbonFixture.classic)) { f =>
      assert(mode(f) == RibbonMode.Classic)
      f.click(f.menu(RibbonModel.Menu))
      assert(f.hasCommand("ribbon-collapse") && !f.hasCommand("ribbon-mode:auto"))
    }
    FxRibbonFixture(new FxRibbonFixture(options = inOneLine)) { f =>
      assert(mode(f) == RibbonMode.SingleLine && f.ribbonHeight == 80)
      f.click(f.menu(RibbonModel.Menu))
      assert(f.hasCommand("ribbon-collapse") && !f.hasCommand("ribbon-mode:auto"))
    }

  test("The ribbon that leaves its tabs alone shows the line over the document"):
    FxRibbonFixture(new FxRibbonFixture(width = 800)) { f =>
      f.caret(0, 3)
      f.focusDocument()
      f.key(KeyCode.F1, control = true)
      assert(fx(f.ribbon.collapsed) && f.ribbonHeight == 36)
      f.click(f.tab("home"))
      assert(f.ribbonHeight == 36)
      expectLine(f, "over the document")
      f.click(f.command("bold"))
      f.key(KeyCode.F1, control = true)
      assert(f.isOn("bold") && f.ribbonHeight == 80)
    }

  // ---------------------------------------------------------------------------------------------
  // The single line (8.2)
  // ---------------------------------------------------------------------------------------------

  test("The line shows what the solver says for the measured widths, at every width and tab"):
    FxRibbonFixture(new FxRibbonFixture(options = inOneLine)) { f =>
      val shown                     = Vector.newBuilder[String]
      def follow(tab: String): Unit =
        f.resize(1500)
        fx(f.ribbon.select(tab))
        f.settle()
        val all                                      = expectLine(f, s"$tab 1500")
        val resolved                                 = fx(f.ribbon.model.selected.get)
        val (measure, _)                             = fx(f.ribbon.lineMeasure.get)
        val full                                     = measure.solve(resolved, 100000).shown
        def from(holds: Vector[Int] => Boolean): Int =
          (300 to 1600).find(wide => holds(measure.solve(resolved, wide - 16.0).shown)).getOrElse(0)
        val widths = measure.widths.map(_.map(_.round).mkString("/")).mkString(" ")
        shown += s"$tab: all of ${all.mkString(" ")} from ${from(_ == full)}, " +
          s"no overflow from ${from(!_.contains(0))}; $widths"
        var wider = all
        for width <- Vector(1280, 1024, 959, 880, 800, 720, 640, 560, 480, 400, 320) do
          f.resize(width)
          val line = expectLine(f, s"$tab $width")
          // A narrower width shows no group more, and the first group stays.
          assert(line.zip(wider).forall(_ <= _) && line.head > 0, s"$tab $width")
          // Whole groups go only when every group is down to one control, the last ones first.
          if line.contains(0) then
            assert(line.max <= 1 && line.dropWhile(_ > 0).forall(_ == 0), s"$tab $width")
          assert(f.ribbonHeight == 80, s"$tab $width")
          wider = line
      f.tabs.foreach(follow)
      // The contextual tabs, each while its context holds (6.2).
      f.resize(1500)
      f.caretInTable()
      follow("table")
      f.resize(1500)
      fx(f.session.update(_.select(NodeSelection(Set(f.picture.id))): Unit))
      follow("picture")
      f.resize(1500)
      f.caret(0)
      fx(f.ribbon.select("insert"))
      f.settle()
      f.click(f.command("header"))
      follow("header-footer")
      info(shown.result().mkString("\n"))
    }

  test("Home in one line at 1024 and at 700 px is the line of the plan"):
    FxRibbonFixture(new FxRibbonFixture(width = 1024, options = inOneLine)) { f =>
      def stop(id: String): String = RibbonModel.groupStop(id)
      assert(
        f.shownLine == Vector(
          "clipboard" -> Vector("paste", "format-painter", stop("clipboard")),
          "font"      -> Vector(
            "font-family",
            "font-size",
            "bold",
            "italic",
            "underline",
            "highlight",
            "text-color",
            stop("font")
          ),
          "paragraph" -> Vector("bullets", "numbering", "alignment", stop("paragraph")),
          "styles"    -> Vector("style"),
          "editing"   -> Vector("find-replace", stop("editing"))
        )
      )
      // At 700 px the font group has given up highlight, text colour and the family, in that order.
      f.resize(700)
      assert(
        f.shownLine(1) == ("font" -> Vector(
          "font-size",
          "bold",
          "italic",
          "underline",
          stop("font")
        ))
      )
      assert(fx(f.ribbon.line.map(_._2)) == Vector(2, 4, 3, 1, 1))
      // The line's measures (12.3): a control of 30 px in a row of 44, a field 28 px high.
      def box(node: Node): (Double, Double) =
        fx((node.getLayoutBounds.getWidth / unit, node.getLayoutBounds.getHeight / unit))
      assert(box(f.command("bold")) == (30.0, 30.0))
      assert(box(f.menu("alignment")) == (44.0, 30.0))
      assert(box(f.menu(stop("font"))) == (16.0, 30.0))
      assert(box(f.menu("style")) == (132.0, 28.0))
      assert(box(fx(f.command("paste").getParent)) == (44.0, 30.0))
      assert(box(fx(f.command("font-size").getParent)) == (52.0, 28.0))
    }

  test("Every control of every tab's line is met with the arrow keys, as the golden list says"):
    FxRibbonFixture(new FxRibbonFixture(options = inOneLine)) { f =>
      val golden            = goldenOf("word-ribbon-line.de.txt")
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

  test("A group's arrow opens the whole group, and a click in it leaves the focus in the document"):
    FxRibbonFixture(new FxRibbonFixture(width = 700)) { f =>
      f.caret(0, 3)
      f.focusDocument()
      val arrow = f.menu(RibbonModel.groupStop("font"))
      assert(fx(arrow.getAccessibleText) == "Schriftart: alle Befehle")
      f.click(arrow)
      assert(f.popups.size == 1 && f.documentFocused)
      // The group as the classic ribbon has it at its widest: every control and its launcher.
      for id <- Vector("grow-font", "clear-formatting", "strike", "subscript", "font-dialog") do
        assert(f.hasCommand(id), id)
      f.click(f.command("strike"))
      assert(f.popups.isEmpty && f.documentFocused)
      f.click(arrow)
      assert(f.isOn("strike"))
      // The arrow that opened it closes it.
      f.click(arrow)
      assert(f.popups.isEmpty)
    }

  test("The arrow keys walk the line, open what opens, and Escape goes back a step at a time"):
    FxRibbonFixture(new FxRibbonFixture(width = 700)) { f =>
      def group(id: String): Node = f.menu(RibbonModel.groupStop(id))
      f.caret(0, 3)
      f.focusDocument()
      f.key(KeyCode.F6)
      assert(f.focused eq f.command("paste"))
      f.key(KeyCode.RIGHT)
      assert(f.focused eq f.command("format-painter"))
      f.key(KeyCode.RIGHT)
      assert(f.focused eq group("clipboard"))
      f.key(KeyCode.RIGHT)
      assert(f.focused eq f.command("font-size"))
      // By group, to its first control; to the ends of the line.
      f.key(KeyCode.RIGHT, control = true)
      assert(f.focused eq f.command("bullets"))
      f.key(KeyCode.LEFT, control = true)
      assert(f.focused eq f.command("font-size"))
      f.key(KeyCode.END)
      assert(f.focused eq group("editing"))
      f.key(KeyCode.HOME)
      assert(f.focused eq f.command("paste"))
      // Up is the tab; Down from it comes back to the control used last.
      f.key(KeyCode.UP)
      assert(f.focused eq f.tab("home"))
      f.key(KeyCode.DOWN)
      assert(f.focused eq f.command("paste"))
      // There is nothing under a control of the line: Down opens what opens.
      fx(group("font").requestFocus())
      f.key(KeyCode.DOWN)
      assert(f.popups.size == 1 && f.focusedInPopup.exists(_ eq f.command("font-family")))
      // In the group the keys are the panel's: down to what stands under the field's middle.
      f.key(KeyCode.DOWN)
      assert(f.focusedInPopup.exists(_ eq f.command("underline")))
      f.key(KeyCode.LEFT)
      assert(f.focusedInPopup.exists(_ eq f.command("italic")))
      f.key(KeyCode.ENTER)
      assert(f.popups.isEmpty && f.isOn("italic") && f.documentFocused)
      // Escape: the popup first, to what opened it; then the ribbon, to the document.
      f.key(KeyCode.F6)
      fx(group("font").requestFocus())
      f.key(KeyCode.DOWN, alt = true)
      assert(f.popups.size == 1)
      f.key(KeyCode.ESCAPE)
      assert(f.popups.isEmpty && (f.focused eq group("font")))
      f.key(KeyCode.ESCAPE)
      assert(f.documentFocused)
    }

  test("A choice of buttons is one button in the line that wears the current option"):
    FxRibbonFixture(new FxRibbonFixture(width = 1100, options = inOneLine)) { f =>
      f.caret(0, 3)
      f.focusDocument()
      def worn: String = fx(
        f.all(f.menu("alignment"))
          .collectFirst { case path: javafx.scene.shape.SVGPath =>
            path.getContent
          }
          .get
      )
      val left = worn
      assert(fx(f.menu("alignment").getAccessibleText) == "Ausrichtung")
      f.click(f.menu("alignment"))
      assert(f.popups.size == 1 && f.hasCommand("alignment:3"))
      f.click(f.command("alignment:1"))
      assert(f.popups.isEmpty && worn != left && f.documentFocused)
      // The style list shows the paragraph's style and opens the gallery whole.
      def style: String = fx(
        f.all(f.menu("style"))
          .collectFirst { case label: javafx.scene.control.Label =>
            label.getText
          }
          .get
      )
      assert(style == "Standard")
      f.click(f.menu("style"))
      assert(f.popups.size == 1)
      val heading = fx(
        f.all(f.popups.last.getScene.getRoot)
          .find(node => node.getAccessibleText == "Überschrift 1")
          .get
      )
      f.click(heading)
      assert(f.popups.isEmpty && style == "Überschrift 1" && f.documentFocused)
    }

  test("What the line has no room for is behind the overflow, group by group under its name"):
    FxRibbonFixture(new FxRibbonFixture(width = 430)) { f =>
      f.caret(0, 3)
      f.focusDocument()
      val line = expectLine(f, "home 430")
      assert(line.last == 0)
      val more = f.menu(RibbonModel.Overflow)
      assert(fx(more.getAccessibleText) == "Weitere Befehle")
      f.click(more)
      assert(f.popups.size == 1 && f.documentFocused)
      val tab                      = fx(f.ribbon.model.selected.get)
      val hidden                   = tab.groups.zip(line).collect { case (group, 0) => group.id }
      def sections: Vector[String] = fx(
        f.all(f.popups.last.getScene.getRoot)
          .flatMap(node => Option(node.getProperties.get(FxEditorRibbon.GroupKey)))
          .map(_.toString)
      )
      assert(sections == hidden)
      f.click(f.command("select-all"))
      assert(f.popups.isEmpty)
      assert(fx(f.session.selection.exists {
        case range: RangeSelection => !range.isCollapsed
        case _                     => false
      }))
      // With the keyboard it is the line's last stop, and its groups are walked as one.
      f.resize(360)
      val narrow = expectLine(f, "home 360")
      assert(narrow.count(_ == 0) > 1)
      f.key(KeyCode.F6)
      f.key(KeyCode.END)
      assert(f.focused eq f.menu(RibbonModel.Overflow))
      f.key(KeyCode.DOWN)
      assert(f.popups.size == 1 && f.focusedInPopup.isDefined)
      assert(sections.size == narrow.count(_ == 0))
      def group: String = fx(
        Iterator
          .iterate(f.focusedInPopup.get)(_.getParent)
          .takeWhile(_ != null)
          .flatMap(node => Option(node.getProperties.get(FxEditorRibbon.GroupKey)))
          .next()
          .toString
      )
      val first = group
      var steps = 0
      while group == first && steps < 6 do
        f.key(KeyCode.DOWN)
        steps += 1
      assert(group != first)
      f.key(KeyCode.ESCAPE)
      assert(f.focused eq f.menu(RibbonModel.Overflow))
      // Wide enough, there is no such button: a button that opens nothing is not drawn.
      f.resize(900)
      assert(!f.hasMenu(RibbonModel.Overflow))
    }

  test("Key tips name the same control in the line: on it, on its group's arrow, on the overflow"):
    FxRibbonFixture(new FxRibbonFixture(width = 700)) { f =>
      f.caret(0, 3)
      f.focusDocument()
      val before = f.text
      f.key(KeyCode.F10)
      f.key(KeyCode.S)
      assert(f.ribbon.keyTips == KeyTipState.Controls("home"))
      val shown = fx(f.ribbon.shownKeyTips)
      // What shows has its own tip; what a group folds away has its tips on the group's arrow.
      for tip <- Vector("V", "P", "1", "2", "3", "SG", "AU", "N", "F", "SU") do
        assert(shown.contains(tip), tip)
      assert(shown.exists(_.split(' ').contains("SA")), "the family, on the arrow")
      assert(shown.exists(_.split(' ').contains("AL")), "the alignments, on their button")
      f.key(KeyCode.DIGIT1)
      assert(f.isOn("bold") && f.documentFocused)
      // An option of the alignment: its button opens and the key goes on to the option.
      f.key(KeyCode.F10)
      f.key(KeyCode.S)
      f.key(KeyCode.A)
      f.key(KeyCode.Z)
      assert(f.popups.isEmpty && f.documentFocused)
      f.click(f.menu("alignment"))
      assert(
        fx(
          f.command("alignment:1")
            .getPseudoClassStates
            .asScala
            .exists(_.getPseudoClassName == "selected")
        )
      )
      f.click(f.menu("alignment"))
      // The family is behind the font group's arrow at this width: the group opens, and the field
      // is being edited.
      f.key(KeyCode.F10)
      f.key(KeyCode.S)
      f.key(KeyCode.S)
      f.key(KeyCode.A)
      assert(f.popups.size == 1 && f.focusedInPopup.exists(_ eq f.command("font-family")))
      assert(fx(f.command("font-family").asInstanceOf[FxRibbonInput].edited))
      f.key(KeyCode.ESCAPE)
      f.key(KeyCode.ESCAPE)
      f.key(KeyCode.ESCAPE)
      assert(f.popups.isEmpty && f.documentFocused)
      // In the overflow: the group that is there opens, and the key goes on to its control.
      f.resize(430)
      assert(f.hasMenu(RibbonModel.Overflow))
      f.focusDocument()
      f.key(KeyCode.F10)
      f.key(KeyCode.S)
      f.key(KeyCode.A)
      f.key(KeyCode.M)
      assert(f.popups.isEmpty && f.text == before)
      assert(fx(f.session.selection.exists {
        case range: RangeSelection => !range.isCollapsed
        case _                     => false
      }))
    }

  // ---------------------------------------------------------------------------------------------
  // The mail ribbon: one tab, no strip (6.4, 8.3)
  // ---------------------------------------------------------------------------------------------

  private def mail(width: Double = 700) = new FxRibbonFixture(width = width, mail = true)

  test("The mail ribbon is one line without a strip, and at 700 px the line of the design"):
    FxRibbonFixture(mail()) { f =>
      def stop(id: String): String = RibbonModel.groupStop(id)
      assert(mode(f) == RibbonMode.SingleLine && fx(!f.ribbon.model.hasStrip))
      assert(f.tabs.isEmpty)
      // No higher than a toolbar's row (6.4).
      assert(f.ribbonHeight == 44)
      // The quick access items lead the line; then what the design's board has at this width.
      assert(
        f.shownLine == Vector(
          "quick"     -> Vector("undo", "redo"),
          "styles"    -> Vector("style"),
          "font"      -> Vector("bold", "italic", "underline", stop("font")),
          "paragraph" -> Vector("bullets", "numbering", "alignment", stop("paragraph")),
          "insert"    -> Vector("link", "picture", "table-grid", stop("insert"))
        )
      )
      expectLine(f, "mail 700")
      // Wide, it shows all that its groups keep, and is the line still.
      f.resize(1100)
      assert(f.shownLine.map(_._2.size) == Vector(2, 1, 8, 4, 4))
      f.resize(1700)
      assert(mode(f) == RibbonMode.SingleLine && f.ribbonHeight == 44)
      // Narrow, groups go behind the overflow as in any line.
      for width <- Vector(640, 560, 480, 400, 320) do
        f.resize(width)
        expectLine(f, s"mail $width")
        assert(f.ribbonHeight == 44)
      assert(f.hasMenu(RibbonModel.Overflow))
    }

  test("Every control of the mail ribbon's line is met with the arrow keys, as the golden list"):
    FxRibbonFixture(mail(1100)) { f =>
      val golden = goldenOf("mail-ribbon-line.de.txt")
      val stops  = f.stops.map(_.node)
      assert(stops.map(f.said) == golden("mail"), stops.map(f.said).mkString("\n"))
      assert(walk(f) == stops.toSet)
    }

  test("Without a strip the keyboard enters the line, and its key tips are one level"):
    FxRibbonFixture(mail(900)) { f =>
      f.caret(0, 3)
      f.focusDocument()
      f.key(KeyCode.F10)
      assert(f.focused eq f.command("undo"))
      assert(f.ribbon.keyTips == KeyTipState.Controls("mail"))
      val shown = fx(f.ribbon.shownKeyTips)
      // The quick access items have their digits beside the controls' letters.
      assert(shown.take(2) == Vector("1", "2") && shown.size > 10 && shown.distinct == shown)
      val tips = fx(f.ribbon.model.controlTips(f.ribbon.model.selected.get))
      tips("bold").foreach(key => f.key(KeyCode.getKeyCode(key.toString)))
      assert(f.isOn("bold") && f.documentFocused)
      // Escape leaves from the one level there is.
      f.key(KeyCode.F10)
      f.key(KeyCode.ESCAPE)
      assert(f.ribbon.keyTips == KeyTipState.Idle && f.documentFocused)
      // The quick access is the line's first group, and there is nothing above the line.
      f.key(KeyCode.F6)
      f.key(KeyCode.HOME)
      assert(f.focused eq f.command("undo"))
      f.key(KeyCode.UP)
      assert(f.focused eq f.command("undo"))
      f.key(KeyCode.RIGHT, control = true)
      assert(f.focused eq f.menu("style"))
      f.key(KeyCode.LEFT, control = true)
      assert(f.focused eq f.command("undo"))
      f.key(KeyCode.ESCAPE)
      // Ctrl+F1 has no tabs to leave alone here.
      f.key(KeyCode.F1, control = true)
      assert(!fx(f.ribbon.collapsed) && f.ribbonHeight == 44)
    }

  test("In a ribbon without a strip a context is a chip at the end of the line"):
    FxRibbonFixture(mail(900)) { f =>
      f.caret(0)
      f.focusDocument()
      val before = f.shownLine
      assert(fx(f.ribbon.model.chips).isEmpty && !f.hasChip("table"))
      f.caretInTable()
      f.settle()
      val table = f.chip("table")
      assert(
        fx(table.getAccessibleText) == "Tabelle" && fx(f.ribbon.model.chips.map(_.id)) == Vector(
          "table"
        )
      )
      // At the end of the line, which keeps its height and makes room by the solver's rule.
      assert(f.ribbonHeight == 44)
      expectLine(f, "with the chip")
      val last = fx(
        f.all(f.ribbon.node)
          .filter(node => node.getStyleClass.contains("ember-ribbon-set") && node.getScene != null)
          .map(node => node.localToScene(node.getLayoutBounds).getMaxX)
          .max
      )
      assert(fx(table.localToScene(table.getLayoutBounds).getMinX) >= last)
      // It opens the tab's groups, each under its name, and a click leaves the focus where it is.
      f.click(table)
      assert(f.popups.size == 1 && f.documentFocused)
      val sections = fx(
        f.all(f.popups.last.getScene.getRoot)
          .flatMap(node => Option(node.getProperties.get(FxEditorRibbon.GroupKey)))
          .map(_.toString)
      )
      assert(
        sections == Vector("table-format", "rows-columns", "merge", "cell-alignment", "table-props")
      )
      f.click(f.command("insert-row-below"))
      assert(f.popups.isEmpty && f.shapes.contains("3x2") && f.documentFocused)
      // Out of the table the chip goes, and the line is what it was.
      f.caret(0)
      f.settle()
      assert(!f.hasChip("table") && f.shownLine == before)
      // A picture: selected, its chip comes; a double click opens the chip.
      fx(f.session.update(_.select(NodeSelection(Set(f.picture.id))): Unit))
      f.settle()
      assert(f.hasChip("picture") && f.popups.isEmpty)
      val place = fx(f.editor.editor.view.positions.atomBoundsOf(f.picture.id).head)
      f.clickAt(
        fx(f.editor.editor.view.content),
        place.getMinX + place.getWidth / 2,
        place.getMinY + place.getHeight / 2,
        clicks = 2
      )
      assert(f.popups.size == 1 && f.hasCommand("alt-text"))
      // A chip that goes takes its popup with it.
      f.caret(0)
      f.settle()
      assert(f.popups.isEmpty && !f.hasChip("picture"))
    }

  test("A chip is a stop of the line and has its key tip"):
    FxRibbonFixture(mail(900)) { f =>
      f.caretInTable()
      f.focusDocument()
      f.settle()
      val table = f.chip("table")
      f.key(KeyCode.F6)
      f.key(KeyCode.END)
      assert(f.focused eq table)
      f.key(KeyCode.DOWN)
      assert(f.popups.size == 1 && f.focusedInPopup.isDefined)
      f.key(KeyCode.ESCAPE)
      assert(f.popups.isEmpty && (f.focused eq table))
      f.key(KeyCode.ESCAPE)
      assert(f.documentFocused)
      // By its key tip, which is its name's letter.
      val tip =
        fx(f.ribbon.model.controlTips(f.ribbon.model.selected.get)(RibbonModel.tabTip("table")))
      assert(tip.startsWith("T"))
      f.key(KeyCode.F10)
      tip.foreach(key => f.key(KeyCode.getKeyCode(key.toString)))
      assert(f.popups.size == 1 && f.focusedInPopup.isDefined)
      // A command run there with the keyboard gives the focus back to the document.
      val rows = f.shapes.head
      fx(f.command("insert-row-below").requestFocus())
      f.key(KeyCode.ENTER)
      assert(f.popups.isEmpty && f.shapes.head != rows && f.documentFocused)
    }

  // ---------------------------------------------------------------------------------------------
  // A strip too narrow for its tabs (F-RB23)
  // ---------------------------------------------------------------------------------------------

  test("A strip too narrow for its tabs says at each end that tabs are out of sight"):
    FxRibbonFixture(new FxRibbonFixture(width = 430)) { f =>
      val scrollers = fx(
        f.all(f.ribbon.node).filter(_.getStyleClass.contains("ember-ribbon-more-tabs"))
      )
      val Vector(earlier, later) = scrollers: @unchecked
      val row                    = fx(
        f.all(f.ribbon.node)
          .collectFirst { case row: FxScrollRow if row.getParent eq earlier.getParent => row }
          .get
      )
      def clear(id: String): Unit =
        val (box, around) = fx {
          val tab = f.tab(id)
          (tab.localToScene(tab.getLayoutBounds), row.localToScene(row.getLayoutBounds))
        }
        assert(
          box.getMinX >= around.getMinX - 0.5 && box.getMaxX <= around.getMaxX + 0.5,
          s"$id in sight"
        )
        for button <- Vector(earlier, later) if fx(button.isVisible) do
          val over = fx(button.localToScene(button.getLayoutBounds))
          assert(
            box.getMaxX <= over.getMinX + 0.5 || box.getMinX >= over.getMaxX - 0.5,
            s"$id under a button"
          )
      assert(fx(row.room > 0) && fx(later.isVisible))
      assert(fx(later.getAccessibleText) == "Weitere Registerkarten")
      assert(fx(earlier.getAccessibleText) == "Vorherige Registerkarten")
      clear("home")
      // To the end: the button there goes, the one at the start is there; and back.
      var steps = 0
      while fx(later.isVisible) && steps < 8 do
        f.click(later)
        steps += 1
      assert(!fx(later.isVisible) && fx(earlier.isVisible))
      val last = f.tabs.last
      f.click(f.tab(last))
      assert(f.selectedTab == last)
      clear(last)
      steps = 0
      while fx(earlier.isVisible) && steps < 8 do
        f.click(earlier)
        steps += 1
      assert(!fx(earlier.isVisible) && fx(row.position) == 0)
      // A press on a button takes no focus, and the keyboard does not stop on one.
      f.focusDocument()
      f.click(later)
      assert(f.documentFocused)
      f.key(KeyCode.F10)
      f.key(KeyCode.END)
      assert(fx(f.focused.getProperties.get(FxEditorRibbon.MenuKey)) == RibbonModel.Menu)
      f.key(KeyCode.LEFT)
      assert(f.focused eq f.tab(last))
      clear(last)
      f.key(KeyCode.ESCAPE)
      // Wide enough for its tabs the strip has no such button.
      f.resize(1500)
      assert(!fx(earlier.isVisible) && !fx(later.isVisible))
    }

  // ---------------------------------------------------------------------------------------------
  // Popups
  // ---------------------------------------------------------------------------------------------

  test("No popup of the line leaves the screen, at any of its corners"):
    FxRibbonFixture(new FxRibbonFixture(width = 700, height = 420)) { f =>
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
      f.resize(430)
      for (x, y) <- places do
        fx { f.stage.setX(x); f.stage.setY(y) }
        f.settle()
        for id <- Vector(
            RibbonModel.groupStop("clipboard"),
            RibbonModel.groupStop("font"),
            RibbonModel.Overflow,
            "style",
            "paste",
            RibbonModel.Menu
          )
        do
          for node <- scala.util.Try(f.menu(id)).toOption if fx(node.getScene != null) do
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
            f.click(node)
            assert(f.popups.isEmpty, s"$id at $x $y")
    }
