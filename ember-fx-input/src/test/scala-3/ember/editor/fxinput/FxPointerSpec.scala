package ember.editor.fxinput

import javafx.scene.input.KeyCode
import org.scalatest.funsuite.AnyFunSuite

/** The pointer cases of the browser suite (`selection.spec`, `caret-layout.spec`) against the
  * JavaFX input: clicks, drags, double and triple clicks, Shift+click.
  */
final class FxPointerSpec extends AnyFunSuite:

  import FxInputFixture.*

  test("a click places the caret, and Shift+click extends the selection") {
    editing(new FxInputFixture(twoParagraphs)) { f =>
      f.click("p0", 3)
      assert(f.caret.contains(("p0", 3)))
      f.click("p1", 7, shift = true)
      assert(f.selection.contains((("p0", 3), ("p1", 7))))
      f.typeText("-")
      assert(f.texts == "Hal- Absatz")
    }
  }

  test("a drag selects, and a backward drag keeps its direction") {
    editing(new FxInputFixture(twoParagraphs)) { f =>
      f.dragSelect("p0", 1, "p1", 2)
      assert(f.selection.contains((("p0", 1), ("p1", 2))))
      f.dragSelect("p1", 5, "p0", 6)
      assert(f.selection.contains((("p1", 5), ("p0", 6))))
      f.key(KeyCode.RIGHT, shift = true)
      assert(f.selection.contains((("p1", 5), ("p0", 7))), "the focus is the end the drag ended at")
    }
  }

  test("a double click selects a word, a triple click the block") {
    editing(new FxInputFixture(twoParagraphs)) { f =>
      f.click("p1", 10, clicks = 2)
      assert(f.selection.contains((("p1", 8), ("p1", 14))))
      f.click("p1", 2, clicks = 3)
      assert(f.selection.contains((("p1", 0), ("p1", 14))))
    }
  }

  test("a click in an empty paragraph puts the caret there") {
    val nodes = root("p0", "p1") +: (paragraph("p0", "t0" -> "voll") ++ paragraph("p1", "t1" -> ""))
    editing(new FxInputFixture(nodes)) { f =>
      f.click("p1", 0)
      assert(f.caret.contains(("p1", 0)))
      f.typeText("neu")
      assert(f.texts == "voll|neu")
    }
  }

  test("a click in the selection that drags nothing places the caret on release") {
    editing(new FxInputFixture(twoParagraphs)) { f =>
      f.select("p0", 0, "p0", 10)
      f.click("p0", 4)
      assert(f.caret.contains(("p0", 4)))
    }
  }
