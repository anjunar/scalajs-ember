package ember.editor.fxinput

import javafx.scene.input.KeyCode
import org.scalatest.funsuite.AnyFunSuite

/** The caret cases of the browser suite (`caret-layout.spec`) against the JavaFX input: the drawn
  * caret follows every edit at once, also where a line has no letter yet.
  */
final class FxCaretLayoutSpec extends AnyFunSuite:

  import FxInputFixture.*

  private def box(f: FxInputFixture): (Double, Double, Double) =
    f.caretBox.getOrElse(fail("no caret drawn"))

  test("trailing and repeated spaces move the drawn caret at once") {
    editing(new FxInputFixture(twoParagraphs)) { f =>
      f.caretAt("p0", 10)
      val start = box(f)._1
      f.typeText(" ")
      val one = box(f)._1
      f.typeText(" ")
      val two = box(f)._1
      assert(one > start && two > one, (start, one, two))
    }
  }

  test("Enter at a block's end draws the caret on the new, empty line before any letter") {
    editing(new FxInputFixture(twoParagraphs)) { f =>
      f.caretAt("p0", 10)
      val (_, top, bottom) = box(f)
      f.key(KeyCode.ENTER)
      val (x, newTop, newBottom) = box(f)
      assert(newTop >= bottom - 0.5, (top, bottom, newTop))
      assert(newBottom - newTop > 4, "the empty line has a caret of a line's height")
      assert(x < 40, "at the line's start")
    }
  }

  test("Shift+Enter at a paragraph's end shows the new line at once") {
    editing(new FxInputFixture(twoParagraphs)) { f =>
      f.caretAt("p0", 10)
      val (_, _, bottom) = box(f)
      f.key(KeyCode.ENTER, shift = true)
      val (x, newTop, newBottom) = box(f)
      assert(newTop >= bottom - 0.5 && newBottom > newTop + 4, (bottom, newTop, newBottom))
      assert(x < 40)
      assert(f.texts.startsWith("Hallo Welt\n|"))
    }
  }

  test("deleting the last letter and undoing keep a caret line in the block") {
    val nodes = root("p0", "p1") +: (paragraph("p0", "t0" -> "x") ++ paragraph(
      "p1",
      "t1" -> "Zweiter Absatz"
    ))
    editing(new FxInputFixture(nodes)) { f =>
      f.caretAt("p0", 1)
      val (_, top, bottom) = box(f)
      f.key(KeyCode.BACK_SPACE)
      assert(f.text("p0") == "")
      val (_, emptyTop, emptyBottom) = box(f)
      assert(
        math.abs(emptyTop - top) < 1 && math.abs(emptyBottom - bottom) < 1,
        ((top, bottom), (emptyTop, emptyBottom))
      )
      f.undo()
      assert(f.text("p0") == "x")
      assert(box(f)._3 > box(f)._2 + 4)
    }
  }
