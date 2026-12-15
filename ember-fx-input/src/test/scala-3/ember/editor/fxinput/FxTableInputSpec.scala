package ember.editor.fxinput

import ember.editor.browser.TabPolicy
import ember.editor.core.*
import ember.editor.inputsupport.*
import ember.editor.table.*
import javafx.scene.input.KeyCode
import org.scalatest.funsuite.AnyFunSuite

/** The table cases of the browser suite (`table-editing.spec`) against the JavaFX input. */
final class FxTableInputSpec extends AnyFunSuite:

  import FxInputFixture.*

  private val keys =
    StandardInput.everythingKeys ++ TableInput.keys ++ TableInput.tabNavigation ++ StandardInput.tabIndentation

  private def tables(): FxInputFixture =
    new FxInputFixture(table, keys = keys, tabPolicy = TabPolicy.IndentsUntilEscape)

  private def grid(f: FxInputFixture): String =
    f.fx {
      val document = f.session.document
      Tables
        .grid(document, NodeId("t"))
        .map { grid =>
          grid.cells
            .map(
              _.map(cell =>
                f.view.textBlocks
                  .filter(b => Tables.cellOf(document, b).contains(cell.id))
                  .flatMap(b => f.view.textBlock(b).map(_.plainText))
                  .mkString("+")
              ).mkString("|")
            )
            .mkString(" / ")
        }
        .getOrElse("")
    }

  test("typing goes into a cell") {
    editing(tables()) { f =>
      f.click("cp", 1)
      f.typeText("0")
      assert(grid(f) == "A|B / 10|2")
    }
  }

  test("Enter makes a second paragraph in the same cell") {
    editing(tables()) { f =>
      f.caretAt("ap", 1)
      f.key(KeyCode.ENTER)
      f.typeText("x")
      assert(grid(f) == "A+x|B / 1|2")
    }
  }

  test("Backspace at a cell's start pulls nothing out of the cell before it") {
    editing(tables()) { f =>
      f.caretAt("bp", 0)
      f.key(KeyCode.BACK_SPACE)
      assert(grid(f) == "A|B / 1|2")
    }
  }

  test("Tab goes to the next cell and adds a row after the last") {
    editing(tables()) { f =>
      f.caretAt("ap", 1)
      assert(f.key(KeyCode.TAB))
      assert(f.caret.contains(("bp", 0)) || f.selection.exists(_._2._1 == "bp"))
      f.caretAt("dp", 1)
      assert(f.key(KeyCode.TAB))
      f.typeText("neu")
      assert(grid(f) == "A|B / 1|2 / neu|")
      f.undo()
      f.undo()
      assert(grid(f) == "A|B / 1|2", "Ctrl+Z takes the added row back")
    }
  }

  test("Escape then Tab leaves the editor from inside a table") {
    editing(tables()) { f =>
      f.caretAt("ap", 0)
      f.key(KeyCode.ESCAPE)
      assert(!f.key(KeyCode.TAB))
      assert(grid(f) == "A|B / 1|2")
    }
  }

  test("a drag across cells selects a rectangle, and Delete empties it") {
    editing(tables()) { f =>
      f.dragSelect("ap", 0, "dp", 1)
      val selected = f.fx(f.session.selection)
      assert(
        selected.exists {
          case cells: TableSelection => cells.anchor == NodeId("a") && cells.focus == NodeId("d")
          case _                     => false
        },
        selected
      )
      assert(f.fx(f.view.highlightElements).nonEmpty, "the cells are drawn selected")
      f.key(KeyCode.DELETE)
      assert(grid(f) == "| / |")
      f.key(KeyCode.RIGHT)
      assert(f.selection.nonEmpty, "an arrow moves on from a cell selection")
    }
  }
