package ember.editor.fxribbon

import ember.editor.fxtestkit.FxTestRuntime
import javafx.scene.Node
import javafx.scene.control.{Label, Labeled}
import javafx.scene.input.KeyCode
import javafx.scene.paint.Paint
import org.scalatest.funsuite.AnyFunSuite

/** The contextual tabs on JavaFX (docs/RIBBON-PLAN.md, 6.2 and the gate of RB5): how a header is
  * left, two contexts at once, what a tab and the way out look like, and a strip too narrow for its
  * tabs. That a tab comes and goes with the selection is in [[FxEditorRibbonSpec]]; a screen reader
  * hears nothing of it on JavaFX (F-RB7).
  */
final class FxRibbonContextSpec extends AnyFunSuite:

  private def fx[A](body: => A): A = FxTestRuntime.runOnFxAndWait()(body)

  private val fixed =
    Vector("file", "home", "insert", "layout", "references", "mailings", "review", "view")

  // Into the header from the body, by Insert's button.
  private def enter(f: FxRibbonFixture): Unit =
    fx(f.ribbon.select("insert"))
    f.settle()
    f.click(f.command("header"))
    assert(f.selectedTab == "header-footer" && f.inHeader && f.documentFocused)

  // The colour of a control's text: of the first label in it, or its own where it is the text.
  private def ink(f: FxRibbonFixture, node: Node): Paint = fx(
    f.all(node)
      .collectFirst {
        case text: Label if Option(text.getText).exists(_.nonEmpty) => text.getTextFill
      }
      .orElse(Some(node).collect { case text: Labeled => text.getTextFill })
      .get
  )

  test("A header is left by its button, by Escape and by a click in the body, to the tab before"):
    FxRibbonFixture(new FxRibbonFixture()) { f =>
      f.caret(0)
      f.focusDocument()
      def left(how: String): Unit =
        assert(f.tabs == fixed, how)
        assert(f.selectedTab == "insert", how)
        assert(!f.inHeader, how)
        assert(f.documentFocused, how)
      enter(f)
      // Selected, the tab is in the ink of every selected tab; the way out is in the accent (the
      // canvas, "Kontext-Tabelle").
      val selected = ink(f, f.tab("header-footer"))
      val way      = ink(f, f.command("close-header-footer"))
      assert(way != selected)
      assert(ink(f, f.command("remove-header-footer")) != way)
      f.click(f.command("close-header-footer"))
      left("its button")
      assert(ink(f, f.tab("insert")) == selected)
      enter(f)
      f.key(KeyCode.ESCAPE)
      left("Escape")
      // With no header to leave, Escape is the document's again.
      f.key(KeyCode.ESCAPE)
      left("Escape again")
      enter(f)
      // A press on the header itself stays in it; one beside it is the body's (F-RB20).
      f.clickHeader()
      assert(f.inHeader && f.selectedTab == "header-footer")
      f.clickBody()
      left("a click in the body")
    }

  test("A table in a header shows both tabs, and leaving the header takes both"):
    FxRibbonFixture(new FxRibbonFixture()) { f =>
      f.caret(0)
      f.focusDocument()
      enter(f)
      f.insertTable()
      f.settle()
      // Both, in the definition's order; entering the header chose its tab, and a table takes no tab
      // away (6.2).
      assert(f.tabs == fixed ++ Vector("table", "header-footer"))
      assert(f.selectedTab == "header-footer")
      // Until it is selected a contextual tab is in the accent, as the way out of the header is.
      val accent = ink(f, f.command("close-header-footer"))
      assert(ink(f, f.tab("table")) == accent)
      f.click(f.tab("table"))
      assert(f.selectedTab == "table" && ink(f, f.tab("table")) != accent)
      // Its commands are about the table in the header.
      f.click(f.command("insert-row-below"))
      assert(f.shapes.contains("3x2") && f.inHeader)
      // Escape is the way out of the header whatever tab is selected: both tabs go, and the tab one
      // came from is back.
      f.focusDocument()
      f.key(KeyCode.ESCAPE)
      assert(!f.inHeader && f.tabs == fixed && f.selectedTab == "insert")
    }

  test("In a strip too narrow for its tabs the tab that appears is in sight"):
    FxRibbonFixture(new FxRibbonFixture(width = 430)) { f =>
      def inSight(id: String): Boolean = fx {
        val tab = f.tab(id)
        val row = Iterator
          .iterate(tab.getParent)(_.getParent)
          .collectFirst { case row: FxScrollRow => row }
          .get
        val (box, around) =
          (tab.localToScene(tab.getLayoutBounds), row.localToScene(row.getLayoutBounds))
        box.getMinX >= around.getMinX - 0.5 && box.getMaxX <= around.getMaxX + 0.5
      }
      assert(inSight("home") && !inSight("view"))
      f.caret(0)
      f.focusDocument()
      f.caretInTable()
      f.settle()
      assert(f.tabs.lastOption.contains("table") && inSight("table"))
      // The tab one works in is still the selected one; the new one is a click away.
      assert(f.selectedTab == "home")
      f.click(f.tab("table"))
      assert(f.selectedTab == "table" && inSight("table"))
      f.caret(0)
      f.settle()
      assert(f.selectedTab == "home" && inSight("home"))
    }
