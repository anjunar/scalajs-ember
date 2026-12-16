package ember.editor.fxpage

import ember.editor.core.*
import ember.editor.fx.*
import javafx.scene.input.KeyCode
import org.scalatest.funsuite.AnyFunSuite

/** Editing at a page edge through FX4's input: typing, deletion, Enter and undo before and behind
  * the edge, and an input-method composition on both sides of it. Every mirror flow follows the
  * block, and the pages stay equal to a fresh layout.
  */
final class FxPageInputSpec extends AnyFunSuite:

  import FxPageFixture.*

  private def mirrorsAgree(f: FxPageFixture, block: NodeId): Unit =
    f.fx {
      val view = f.block(block)
      val main = FxPageCheck.shown(view.flow)
      view.fragments.drop(1).foreach(fragment => assert(FxPageCheck.shown(fragment.flow) == main))
    }

  test("typing before and behind the edge changes the block, every flow and the pages alike") {
    using(new FxPageFixture(6)) { f =>
      val (block, page) = f.split
      val (_, end0)     = f.range(block, 0)
      val before        = f.text(block)
      f.caretAt(block, end0 - 4)
      f.typeText("vor")
      assert(f.text(block) == before.patch(end0 - 4, "vor", 0))
      assert(f.caret.contains((block, end0 - 1)))
      mirrorsAgree(f, block)
      assert(f.sound().isEmpty, f.sound())

      val (start1, _) = f.range(block, 1)
      f.caretAt(block, start1 + 2)
      f.typeText("nach")
      assert(f.text(block).substring(start1 + 2, start1 + 6) == "nach")
      assert(f.caretPage == page + 1)
      mirrorsAgree(f, block)
      assert(f.sound().isEmpty, f.sound())
    }
  }

  test(
    "Backspace at the first index of the next page deletes the character before the edge, Delete at the last before it the one after"
  ) {
    using(new FxPageFixture(6)) { f =>
      val (block, _)  = f.split
      val (start1, _) = f.range(block, 1)
      val text        = f.text(block)
      f.caretAt(block, start1)
      f.key(KeyCode.BACK_SPACE)
      assert(f.text(block) == text.patch(start1 - 1, "", 1))
      assert(f.caret.contains((block, start1 - 1)))
      f.key(KeyCode.Z, shortcut = true)
      assert(f.text(block) == text)
      f.caretAt(block, start1 - 1)
      f.key(KeyCode.DELETE)
      assert(f.text(block) == text.patch(start1 - 1, "", 1))
      mirrorsAgree(f, block)
      assert(f.sound().isEmpty, f.sound())
    }
  }

  test(
    "Enter at the edge splits the paragraph there; undo joins it again and the paragraph is split by the page once more"
  ) {
    using(new FxPageFixture(6)) { f =>
      val (block, page) = f.split
      val (start1, _)   = f.range(block, 1)
      val text          = f.text(block)
      f.caretAt(block, start1)
      f.key(KeyCode.ENTER)
      assert(f.text(block) == text.substring(0, start1))
      val (next, index) = f.caret.get
      assert(next != block && index == 0)
      assert(f.text(next) == text.substring(start1))
      assert(f.sound().isEmpty, f.sound())
      f.key(KeyCode.Z, shortcut = true)
      assert(f.text(block) == text)
      assert(f.fx(f.block(block).fragments.length) == 2)
      assert(f.fx(f.column.layout.pagesOf(block)) == Vector(page, page + 1))
      assert(f.sound().isEmpty, f.sound())
    }
  }

  test(
    "a composition on either side of the edge is shown in the flow that shows its place, and commits"
  ) {
    using(new FxPageFixture(6)) { f =>
      val (block, page) = f.split
      // In the first word of the last line before the edge: a longer word stays where it begins.
      val lastLine = f.fx(f.block(block).fragments.head.lines.last.start)
      f.caretAt(block, lastLine + 1)
      f.ime("", "にほ")
      f.fx {
        val view = f.block(block)
        assert(view.composition.isDefined)
        // The first part shows it; the mirror shows the same text, so the lines stay alike.
        assert(FxPageCheck.shown(view.flow).contains("にほ"))
        assert(
          view.fragments
            .drop(1)
            .forall(fragment => FxPageCheck.shown(fragment.flow) == FxPageCheck.shown(view.flow))
        )
      }
      assert(f.caretPage == page)
      f.ime("日本", "")
      assert(f.text(f.split._1).contains("日本"))
      assert(f.sound().isEmpty, f.sound())

      val (start1, _) = f.range(block, 1)
      f.caretAt(block, start1 + 1)
      f.ime("", "ä")
      assert(f.caretPage == page + 1)
      f.ime("ä", "")
      assert(f.text(block).substring(start1 + 1, start1 + 2) == "ä")
      mirrorsAgree(f, block)
      assert(f.sound().isEmpty, f.sound())
    }
  }

  test("text typed at the end of a page's last line flows over the edge onto the next page") {
    using(new FxPageFixture(6)) { f =>
      val (block, page) = f.split
      val (_, end0)     = f.range(block, 0)
      f.caretAt(block, end0 - 1)
      f.typeText(" Wort" * 30)
      // The caret moved on with the text; where it is drawn, the page view shows it.
      val (at, index) = f.caret.get
      assert(at == block && index == end0 - 1 + 5 * 30)
      val shown = f.caretPage
      assert(shown == page || shown == page + 1)
      val expected = f.fx {
        val view = f.block(block)
        val part = view.fragmentAt(index, f.editor.view.caretAtLineEnd).index
        f.column.layout.pagesOf(block)(part)
      }
      assert(shown == expected)
      assert(f.sound().isEmpty, f.sound())
    }
  }
