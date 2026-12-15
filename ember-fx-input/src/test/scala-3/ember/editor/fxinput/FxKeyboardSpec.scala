package ember.editor.fxinput

import ember.editor.browser.*
import ember.editor.core.*
import ember.editor.image.*
import ember.editor.inputsupport.*
import ember.editor.list.*
import ember.editor.richtext.*
import javafx.scene.AccessibleAttribute
import javafx.scene.input.KeyCode
import org.scalatest.funsuite.AnyFunSuite

/** The keyboard cases of the browser suite (`editing.spec`, `selection.spec`, `caret-layout.spec`)
  * against the JavaFX input.
  */
final class FxKeyboardSpec extends AnyFunSuite:

  import FxInputFixture.*

  test("typed text goes in at the caret, once per key, and the caret follows it") {
    editing(new FxInputFixture(twoParagraphs)) { f =>
      f.caretAt("p0", 5)
      // The press of a letter key is not a shortcut; only its KEY_TYPED inserts.
      assert(!f.key(KeyCode.X))
      f.typeText("!")
      assert(f.text("p0") == "Hallo! Welt")
      assert(f.caret.contains(("p0", 6)))
    }
  }

  test("typing replaces a selection") {
    editing(new FxInputFixture(twoParagraphs)) { f =>
      f.select("p0", 0, "p0", 5)
      f.typeText("Tschüss")
      assert(f.text("p0") == "Tschüss Welt")
    }
  }

  test("a character outside the BMP is one character for typing, Backspace and the arrows") {
    editing(new FxInputFixture(twoParagraphs)) { f =>
      f.caretAt("p0", 5)
      f.typeText("😀")
      assert(f.text("p0") == "Hallo😀 Welt")
      assert(f.caret.contains(("p0", 7)))
      f.key(KeyCode.LEFT)
      assert(f.caret.contains(("p0", 5)))
      f.key(KeyCode.RIGHT)
      f.key(KeyCode.BACK_SPACE)
      assert(f.text("p0") == "Hallo Welt")
    }
  }

  test("Backspace and Delete remove one grapheme each, and a selection as a whole") {
    editing(new FxInputFixture(twoParagraphs)) { f =>
      f.caretAt("p0", 5)
      assert(f.key(KeyCode.BACK_SPACE))
      assert(f.text("p0") == "Hall Welt")
      assert(f.key(KeyCode.DELETE))
      assert(f.text("p0") == "HallWelt")
      f.select("p0", 1, "p0", 5)
      f.key(KeyCode.DELETE)
      assert(f.text("p0") == "Helt")
    }
  }

  test("Ctrl+Backspace and Ctrl+Delete remove a word") {
    editing(new FxInputFixture(twoParagraphs)) { f =>
      f.caretAt("p1", 14)
      f.key(KeyCode.BACK_SPACE, shortcut = !FxKeyChords.isMac, alt = FxKeyChords.isMac)
      assert(f.text("p1") == "Zweiter ")
      f.caretAt("p1", 0)
      f.key(KeyCode.DELETE, shortcut = !FxKeyChords.isMac, alt = FxKeyChords.isMac)
      assert(f.text("p1") == " ")
    }
  }

  test("Enter splits the block; Shift+Enter breaks the line") {
    editing(new FxInputFixture(twoParagraphs)) { f =>
      f.caretAt("p0", 5)
      assert(f.key(KeyCode.ENTER))
      assert(f.texts == "Hallo| Welt|Zweiter Absatz")
      f.caretAt("p1", 7)
      assert(f.key(KeyCode.ENTER, shift = true))
      assert(f.text("p1") == "Zweiter\n Absatz")
    }
  }

  test("a shortcut toggles a mark over the selection") {
    editing(new FxInputFixture(twoParagraphs)) { f =>
      f.select("p0", 0, "p0", 5)
      assert(f.key(KeyCode.B, shortcut = true))
      val strong = f.fx(f.session.document.inDocumentOrder.collect {
        case text: TextNode if text.marks.contains(StandardMarks.Strong.markId) => text.text
      }.toVector)
      assert(strong == Vector("Hallo"))
    }
  }

  test("a typed word is one undo step; undo and both redos work") {
    editing(new FxInputFixture(twoParagraphs)) { f =>
      f.caretAt("p0", 10)
      f.typeText("!!!")
      assert(f.text("p0") == "Hallo Welt!!!")
      f.undo()
      assert(f.text("p0") == "Hallo Welt")
      f.redo()
      assert(f.text("p0") == "Hallo Welt!!!")
      f.undo()
      f.key(KeyCode.Z, shift = true, shortcut = true)
      assert(f.text("p0") == "Hallo Welt!!!")
    }
  }

  test("an unbound shortcut is left alone") {
    editing(new FxInputFixture(twoParagraphs)) { f =>
      f.caretAt("p0", 0)
      assert(!f.key(KeyCode.Q, shortcut = true))
      assert(f.text("p0") == "Hallo Welt")
    }
  }

  test("Tab leaves the editor by default") {
    editing(new FxInputFixture(twoParagraphs)) { f =>
      f.caretAt("p0", 0)
      assert(!f.key(KeyCode.TAB))
      assert(f.text("p0") == "Hallo Welt")
    }
  }

  test("with IndentsUntilEscape Tab indents a list item, and Escape then Tab leaves") {
    val list = Vector(
      root("l"),
      ListNode(NodeId("l"), Vector(NodeId("i1"), NodeId("i2")), ListKind.Unordered),
      ListItemNode(NodeId("i1"), Vector(NodeId("i1p"))),
      ListItemNode(NodeId("i2"), Vector(NodeId("i2p")))
    ) ++ paragraph("i1p", "i1t" -> "eins") ++ paragraph("i2p", "i2t" -> "zwei")
    val keys = StandardInput.everythingKeys ++ StandardInput.tabIndentation
    editing(new FxInputFixture(list, keys = keys, tabPolicy = TabPolicy.IndentsUntilEscape)) { f =>
      f.caretAt("i2p", 0)
      assert(f.key(KeyCode.TAB))
      val nested = f.fx(f.session.document.childrenOf(NodeId("i1")))
      assert(nested.length == 2, "the second item went into the first")
      assert(!f.key(KeyCode.ESCAPE))
      assert(!f.key(KeyCode.TAB), "Escape opened the door")
      assert(f.key(KeyCode.TAB, shift = true), "and the next Tab is the editor's again")
    }
  }

  test("read-only refuses every edit but still selects and copies") {
    editing(new FxInputFixture(twoParagraphs, mode = EditorMode.ReadOnly)) { f =>
      def editable = f.fx(f.view.content.queryAccessibleAttribute(AccessibleAttribute.EDITABLE))
      assert(editable == java.lang.Boolean.FALSE, "assistive technology hears that it is read-only")
      f.caretAt("p0", 5)
      f.typeText("x")
      assert(f.key(KeyCode.BACK_SPACE))
      assert(f.key(KeyCode.ENTER))
      assert(f.key(KeyCode.B, shortcut = true))
      assert(f.key(KeyCode.V, shortcut = true))
      assert(f.texts == "Hallo Welt|Zweiter Absatz")
      assert(f.errors.nonEmpty)
      f.key(KeyCode.RIGHT, shift = true)
      assert(f.selection.contains((("p0", 5), ("p0", 6))))
      assert(f.key(KeyCode.C, shortcut = true))
      assert(f.clipboard.data.flatMap(_.get("text/plain")).contains(" "))
      f.fx(f.input.mode = EditorMode.Editable)
      assert(editable == java.lang.Boolean.TRUE)
      f.typeText("x")
      assert(f.text("p0") == "HalloxWelt", "the selected space was replaced")
      f.fx(f.input.dispose())
      assert(editable == java.lang.Boolean.FALSE, "without its input the view only shows")
    }
  }

  test("an atom goes with Backspace after it, Delete before it, or selected, and the text stays") {
    val withImage = Vector(
      root("p"),
      ParagraphNode(NodeId("p"), Vector(NodeId("a"), NodeId("img"), NodeId("b"))),
      TextNode(NodeId("a"), "vor"),
      ImageNode(NodeId("img"), MediaReference(url("https://example.org/bild.png")), alt = "Bild"),
      TextNode(NodeId("b"), "nach")
    )
    editing(new FxInputFixture(withImage)) { f =>
      assert(f.text("p") == "vor￼nach")
      f.caretAt("p", 4)
      f.key(KeyCode.BACK_SPACE)
      assert(f.text("p") == "vornach")
      f.undo()
      f.caretAt("p", 3)
      f.key(KeyCode.DELETE)
      assert(f.text("p") == "vornach")
      f.undo()
      f.select("p", 3, "p", 4)
      f.key(KeyCode.BACK_SPACE)
      assert(f.text("p") == "vornach")
    }
  }

  test("the arrows move by grapheme and word, across blocks, and Shift extends") {
    editing(new FxInputFixture(twoParagraphs)) { f =>
      f.caretAt("p0", 10)
      f.key(KeyCode.RIGHT)
      assert(f.caret.contains(("p1", 0)))
      f.key(KeyCode.LEFT)
      assert(f.caret.contains(("p0", 10)))
      f.key(KeyCode.LEFT, shortcut = !FxKeyChords.isMac, alt = FxKeyChords.isMac)
      assert(f.caret.contains(("p0", 6)))
      f.key(KeyCode.RIGHT, shift = true)
      f.key(KeyCode.RIGHT, shift = true)
      assert(f.selection.contains((("p0", 6), ("p0", 8))))
      f.key(KeyCode.LEFT)
      assert(f.caret.contains(("p0", 6)), "a selection collapses to the side the arrow points to")
    }
  }

  test("Home, End, the document edges and select all") {
    editing(new FxInputFixture(twoParagraphs)) { f =>
      f.caretAt("p1", 4)
      f.key(KeyCode.HOME)
      assert(f.caret.contains(("p1", 0)))
      f.key(KeyCode.END)
      assert(f.caret.contains(("p1", 14)))
      f.key(KeyCode.HOME, shortcut = true)
      assert(f.caret.contains(("p0", 0)))
      f.key(KeyCode.END, shortcut = true, shift = true)
      assert(f.selection.contains((("p0", 0), ("p1", 14))))
      f.caretAt("p0", 3)
      f.key(KeyCode.A, shortcut = true)
      assert(f.selection.contains((("p0", 0), ("p1", 14))))
    }
  }

  test("up and down keep the column, and End stays on a wrapped line") {
    val long =
      "Ein langer Absatz, der in einem schmalen Fenster ganz sicher umbricht, mehrmals sogar."
    val nodes = root("p0", "p1", "p2") +:
      (paragraph("p0", "t0" -> "Oben steht eine Zeile") ++ paragraph("p1", "t1" -> "kurz") ++
        paragraph("p2", "t2" -> long))
    editing(new FxInputFixture(nodes, width = 240)) { f =>
      f.caretAt("p0", 15)
      f.key(KeyCode.DOWN)
      assert(f.caret.contains(("p1", 4)), "the short line takes the caret at its end")
      f.key(KeyCode.DOWN)
      val (block, index) = f.caret.get
      assert(block == "p2")
      assert(math.abs(index - 15) <= 2, s"the column came back: $index")
      f.caretAt("p2", 0)
      f.key(KeyCode.END)
      val (_, end) = f.caret.get
      assert(end > 0 && end < long.length, "End of the first visual line, not of the block")
      assert(f.fx(f.view.caretAtLineEnd) == true)
      f.key(KeyCode.HOME)
      assert(f.caret.contains(("p2", 0)), "Home from the end of a wrapped line stays on it")
    }
  }

  test("Page Down moves the caret a viewport further and scrolls") {
    val many  = (0 until 60).map(i => s"p$i")
    val nodes = root(many*) +: many.flatMap(p => paragraph(p, s"${p}t" -> s"Absatz $p")).toVector
    editing(new FxInputFixture(nodes, height = 300)) { f =>
      f.caretAt("p0", 0)
      f.key(KeyCode.PAGE_DOWN)
      val (block, _) = f.caret.get
      assert(block.drop(1).toInt >= 5, s"the caret went a page down: $block")
      assert(f.fx(f.view.scrollPane.getVvalue) > 0)
    }
  }

  test("dispose removes every handler") {
    editing(new FxInputFixture(twoParagraphs)) { f =>
      f.caretAt("p0", 0)
      f.fx(f.input.dispose())
      f.typeText("x")
      assert(!f.key(KeyCode.BACK_SPACE))
      assert(f.text("p0") == "Hallo Welt")
    }
  }
