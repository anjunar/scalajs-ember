package ember.editor.fxinput

import ember.editor.browser.EditorMode
import ember.editor.core.*
import ember.editor.richtext.RichText
import javafx.scene.input.KeyCode
import org.scalatest.funsuite.AnyFunSuite

/** The input-method cases of the browser suite (`composition.spec`) against the JavaFX input. */
final class FxCompositionSpec extends AnyFunSuite:

  import FxInputFixture.*

  test("a composition is shown inline and is not in the document until it is committed") {
    editing(new FxInputFixture(twoParagraphs)) { f =>
      f.caretAt("p0", 5)
      f.ime("", "ka")
      assert(f.text("p0") == "Hallo Welt")
      assert(f.fx(f.input.composing).contains("ka"))
      assert(f.fx(f.view.textBlock(NodeId("p0")).get.composition).exists(_.text == "ka"))
      f.ime("", "かな")
      assert(f.fx(f.view.textBlock(NodeId("p0")).get.composition).exists(_.text == "かな"))
      f.ime("かな")
      assert(f.text("p0") == "Halloかな Welt")
      assert(f.fx(f.view.textBlock(NodeId("p0")).get.composition).isEmpty)
      assert(f.caret.contains(("p0", 7)))
    }
  }

  test("a committed composition is inserted once and is one undo step") {
    editing(new FxInputFixture(twoParagraphs)) { f =>
      f.caretAt("p0", 10)
      f.ime("", "k")
      f.ime("", "ka")
      f.ime("", "kan")
      f.ime("漢")
      assert(f.text("p0") == "Hallo Welt漢")
      f.undo()
      assert(f.text("p0") == "Hallo Welt")
    }
  }

  test("a composition over a selection replaces it, and one undo brings it back") {
    editing(new FxInputFixture(twoParagraphs)) { f =>
      f.select("p0", 6, "p0", 10)
      f.ime("", "せかい")
      assert(f.text("p0") == "Hallo ", "the selection went when the composition started")
      f.ime("世界")
      assert(f.text("p0") == "Hallo 世界")
      f.undo()
      assert(f.text("p0") == "Hallo Welt")
    }
  }

  test("a cancelled composition leaves the document alone and closes its group") {
    editing(new FxInputFixture(twoParagraphs)) { f =>
      f.caretAt("p0", 10)
      f.ime("", "abc")
      f.ime("", "")
      assert(f.fx(f.input.composing).isEmpty)
      assert(f.text("p0") == "Hallo Welt")
      f.typeText("!")
      f.caretAt("p0", 0)
      f.typeText("?")
      f.undo()
      assert(f.text("p0") == "Hallo Welt!", "the typing after it is its own step")
    }
  }

  test(
    "leaving the editor commits the composition, and the input method's late commit is not a second one"
  ) {
    editing(new FxInputFixture(twoParagraphs)) { f =>
      f.caretAt("p0", 5)
      f.fx(f.view.content.requestFocus())
      f.ime("", "ka")
      f.fx(f.after.requestFocus())
      f.settle()
      assert(f.text("p0") == "Halloka Welt")
      f.ime("ka")
      assert(f.text("p0") == "Halloka Welt")
    }
  }

  test("a click ends the composition with what it composed") {
    editing(new FxInputFixture(twoParagraphs)) { f =>
      f.caretAt("p0", 5)
      f.ime("", "ka")
      f.click("p1", 0)
      assert(f.text("p0") == "Halloka Welt")
      assert(f.caret.contains(("p1", 0)))
    }
  }

  test("a change that is not the composition's is refused while it runs") {
    editing(new FxInputFixture(twoParagraphs)) { f =>
      f.caretAt("p1", 0)
      f.ime("", "x")
      val outside = f.fx(f.session.dispatch(RichText.InsertText, "y"))
      assert(outside.isLeft)
      f.ime("x")
      assert(f.text("p1") == "xZweiter Absatz")
      assert(f.fx(f.session.dispatch(RichText.InsertText, "y")).isRight)
    }
  }

  test("keys belong to the input method while it composes") {
    editing(new FxInputFixture(twoParagraphs)) { f =>
      f.caretAt("p0", 0)
      f.ime("", "ab")
      assert(!f.key(KeyCode.BACK_SPACE))
      assert(!f.key(KeyCode.ENTER))
      assert(f.texts == "Hallo Welt|Zweiter Absatz")
    }
  }

  test("a commit with no composition before it is inserted once") {
    editing(new FxInputFixture(twoParagraphs)) { f =>
      f.caretAt("p0", 10)
      f.ime("ä")
      assert(f.text("p0") == "Hallo Weltä")
      assert(f.fx(f.input.composing).isEmpty)
      f.undo()
      assert(f.text("p0") == "Hallo Welt")
    }
  }

  test("dispose ends a running composition and frees the session") {
    editing(new FxInputFixture(twoParagraphs)) { f =>
      f.caretAt("p0", 0)
      f.ime("", "ka")
      f.fx(f.input.dispose())
      assert(f.fx(f.view.textBlock(NodeId("p0")).get.composition).isEmpty)
      assert(f.fx(f.session.dispatch(RichText.InsertText, "y")).isRight, "the gate is open again")
      assert(f.text("p0") == "yHallo Welt")
    }
  }

  test("read-only takes no composition") {
    editing(new FxInputFixture(twoParagraphs, mode = EditorMode.ReadOnly)) { f =>
      f.caretAt("p0", 0)
      f.ime("", "ka")
      f.ime("か")
      assert(f.fx(f.input.composing).isEmpty)
      assert(f.text("p0") == "Hallo Welt")
    }
  }
