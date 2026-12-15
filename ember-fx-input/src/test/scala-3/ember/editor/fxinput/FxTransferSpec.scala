package ember.editor.fxinput

import ember.editor.clipboard.*
import ember.editor.browser.EditorMode
import ember.editor.core.*
import ember.editor.richtext.*
import javafx.scene.input.{ClipboardContent, DataFormat, KeyCode, TransferMode}
import org.scalatest.funsuite.AnyFunSuite

import java.io.File

/** The clipboard and drag and drop cases of the browser suite (`clipboard.spec`, `drop.spec`)
  * against the JavaFX input. The clipboard is one in memory; drags are driven through the input's
  * own steps, since a test cannot make a JavaFX dragboard.
  */
final class FxTransferSpec extends AnyFunSuite:

  import FxInputFixture.*

  private val marked = Vector(
    root("p0", "p1"),
    ParagraphNode(NodeId("p0"), Vector(NodeId("a"), NodeId("b"))),
    TextNode(NodeId("a"), "fett", MarkSet.of(StandardMarks.Strong)),
    TextNode(NodeId("b"), " normal")
  ) ++ paragraph("p1", "t1" -> "Ziel")

  test("the formats map onto JavaFX's, Ember's JSON as its own data format") {
    val content = FxClipboardFormats.content(
      ClipboardData(
        Map(
          ClipboardMime.Internal -> "{}",
          ClipboardMime.Html     -> "<p>x</p>",
          ClipboardMime.Text     -> "x"
        )
      )
    )
    assert(content.getString == "x")
    assert(content.getHtml == "<p>x</p>")
    assert(content.get(FxClipboardFormats.internal) == "{}")
    assert(FxClipboardFormats.internal eq DataFormat.lookupMimeType(ClipboardMime.Internal))
    val read =
      FxClipboardFormats.data(format => Option(content.get(format)).collect { case s: String => s })
    assert(
      read.formats.keySet == Set(ClipboardMime.Internal, ClipboardMime.Html, ClipboardMime.Text)
    )
    assert(FxClipboardFormats.readable(format => format == DataFormat.HTML))
    assert(!FxClipboardFormats.readable(format => format == DataFormat.FILES))
  }

  test("copy writes all three formats, and pasting them back keeps the marks") {
    editing(new FxInputFixture(marked)) { f =>
      f.select("p0", 0, "p0", 11)
      assert(f.key(KeyCode.C, shortcut = true))
      val data = f.clipboard.data.get
      assert(
        data.formats.keySet == Set(ClipboardMime.Internal, ClipboardMime.Html, ClipboardMime.Text)
      )
      assert(data.get(ClipboardMime.Text).contains("fett normal"))
      f.caretAt("p1", 4)
      assert(f.key(KeyCode.V, shortcut = true))
      assert(f.text("p1") == "Zielfett normal")
      val strong = f.fx(f.session.document.inDocumentOrder.collect {
        case text: TextNode if text.marks.contains(StandardMarks.Strong.markId) => text.text
      }.toVector)
      assert(strong == Vector("fett", "fett"))
    }
  }

  test("HTML from elsewhere is validated, and broken Ember JSON falls back to it") {
    editing(new FxInputFixture(twoParagraphs)) { f =>
      f.caretAt("p1", 0)
      f.clipboard.data = Some(
        ClipboardData(
          Map(
            ClipboardMime.Internal -> "{kaputt",
            ClipboardMime.Html     -> "<p><b>neu</b><script>alert(1)</script></p>",
            ClipboardMime.Text     -> "neu"
          )
        )
      )
      f.key(KeyCode.V, shortcut = true)
      assert(f.text("p1") == "neuZweiter Absatz")
      assert(!f.texts.contains("alert"))
    }
  }

  test("multi-line text pasted at a block start keeps the old text after its last line") {
    editing(new FxInputFixture(twoParagraphs)) { f =>
      f.caretAt("p1", 0)
      f.clipboard.data = Some(ClipboardData(Map(ClipboardMime.Text -> "eins\nzwei")))
      f.key(KeyCode.V, shortcut = true)
      assert(f.texts == "Hallo Welt|eins|zweiZweiter Absatz")
    }
  }

  test("Ctrl+Shift+V pastes the plain text only") {
    editing(new FxInputFixture(twoParagraphs)) { f =>
      f.caretAt("p1", 0)
      f.clipboard.data = Some(
        ClipboardData(
          Map(ClipboardMime.Html -> "<p><b>fett</b></p>", ClipboardMime.Text -> "plain")
        )
      )
      f.key(KeyCode.V, shortcut = true, shift = true)
      assert(f.text("p1") == "plainZweiter Absatz")
    }
  }

  test("a cut deletes only after the clipboard took it") {
    editing(new FxInputFixture(twoParagraphs)) { f =>
      f.select("p0", 0, "p0", 6)
      f.clipboard.refuseWrites = true
      f.key(KeyCode.X, shortcut = true)
      assert(f.text("p0") == "Hallo Welt")
      assert(f.errors.nonEmpty)
      f.clipboard.refuseWrites = false
      f.key(KeyCode.X, shortcut = true)
      assert(f.text("p0") == "Welt")
      assert(f.clipboard.data.flatMap(_.get(ClipboardMime.Text)).contains("Hallo "))
    }
  }

  test("a drag inside the editor moves, as one undo step") {
    editing(new FxInputFixture(twoParagraphs)) { f =>
      f.select("p0", 0, "p0", 6)
      val data = f.fx(f.input.startDrag())
      assert(data.nonEmpty)
      assert(
        f.fx(f.input.dropModes(local = true, readable = true, files = false))
          .contains(TransferMode.MOVE)
      )
      val result =
        f.fx(f.input.drop(f.point("p1", 14), local = true, move = true, data, Vector.empty))
      assert(result.isRight, result)
      f.settle()
      assert(f.texts == "Welt|Zweiter AbsatzHallo ")
      f.undo()
      assert(f.texts == "Hallo Welt|Zweiter Absatz")
    }
  }

  test("a copy drag (Ctrl) leaves the source") {
    editing(new FxInputFixture(twoParagraphs)) { f =>
      f.select("p0", 0, "p0", 5)
      val data = f.fx(f.input.startDrag())
      f.fx(f.input.drop(f.point("p1", 0), local = true, move = false, data, Vector.empty))
      f.settle()
      assert(f.texts == "Hallo Welt|HalloZweiter Absatz")
    }
  }

  test("another editor's drag is a copy, and the source is never deleted") {
    editing(new FxInputFixture(twoParagraphs)) { source =>
      editing(new FxInputFixture(twoParagraphs)) { target =>
        source.select("p0", 0, "p0", 5)
        val data = source.fx(source.input.startDrag())
        assert(
          target.fx(
            target.input.dropModes(local = false, readable = true, files = false)
          ) == Vector(TransferMode.COPY)
        )
        target.fx(
          target.input.drop(target.point("p1", 0), local = false, move = true, data, Vector.empty)
        )
        target.settle()
        assert(target.texts == "Hallo Welt|HalloZweiter Absatz")
        assert(source.texts == "Hallo Welt|Zweiter Absatz")
      }
    }
  }

  test("a source changed during the drag is not moved") {
    editing(new FxInputFixture(twoParagraphs)) { f =>
      f.select("p0", 0, "p0", 5)
      val data = f.fx(f.input.startDrag())
      f.caretAt("p1", 0)
      f.typeText("x")
      val result =
        f.fx(f.input.drop(f.point("p1", 3), local = true, move = true, data, Vector.empty))
      assert(result.isLeft)
      f.settle()
      assert(f.texts == "Hallo Welt|xZweiter Absatz")
    }
  }

  test("dropped files go to the application once, and only if it takes them") {
    editing(new FxInputFixture(twoParagraphs)) { f =>
      assert(f.fx(f.input.dropModes(local = false, readable = false, files = true)).isEmpty)
    }
    var drops = Vector.empty[FxFileDrop]
    val take  = (drop: FxFileDrop) =>
      drops :+= drop
      Right(())
    editing(new FxInputFixture(twoParagraphs, files = Some(take))) { f =>
      assert(
        f.fx(f.input.dropModes(local = false, readable = false, files = true)) == Vector(
          TransferMode.COPY
        )
      )
      val at = f.point("p1", 0)
      assert(
        f.fx(f.input.drop(at, local = false, move = false, None, Vector(new File("bild.png"))))
          .isRight
      )
      assert(drops.map(_.files.map(_.getName)) == Vector(Vector("bild.png")))
      assert(drops.head.at == at)
      assert(f.texts == "Hallo Welt|Zweiter Absatz")
    }
  }

  test("read-only takes no drop and no paste") {
    editing(new FxInputFixture(twoParagraphs, mode = EditorMode.ReadOnly)) { f =>
      assert(f.fx(f.input.dropModes(local = false, readable = true, files = true)).isEmpty)
      f.clipboard.data = Some(ClipboardData(Map(ClipboardMime.Text -> "x")))
      f.caretAt("p0", 0)
      f.key(KeyCode.V, shortcut = true)
      assert(
        f.fx(
          f.input
            .drop(f.point("p0", 0), local = false, move = false, f.clipboard.data, Vector.empty)
        ).isLeft
      )
      assert(f.texts == "Hallo Welt|Zweiter Absatz")
    }
  }
