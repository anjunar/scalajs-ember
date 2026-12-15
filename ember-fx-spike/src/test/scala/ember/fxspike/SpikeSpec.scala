package ember.fxspike

import ember.editor.browser.*
import ember.editor.core.*
import ember.editor.richtext.StandardMarks
import org.scalatest.funsuite.AnyFunSuite

/** The spike's parts that need no display: its options, where a composition is drawn, the
  * percentiles of the report, and the intents through Ember's session. The window itself is tried
  * by hand (appendix F of the plan).
  */
final class SpikeSpec extends AnyFunSuite:

  test("The options default to 1,000 paragraphs with the viewport cull on"):
    assert(SpikeOptions.parse(Vector()) == SpikeOptions())
    assert(SpikeOptions().paragraphs == 1000 && SpikeOptions().cull && !SpikeOptions().bench)
    val parsed =
      SpikeOptions.parse(Vector("--paragraphs", "10000", "--no-cull", "--bench", "--out", "x.txt"))
    assert(
      parsed.paragraphs == 10000 && !parsed.cull && parsed.bench && parsed.out.contains("x.txt")
    )
    assertThrows[RuntimeException](SpikeOptions.parse(Vector("--nonsense")))

  test("A composition is drawn inside the run it is typed into, with that run's marks"):
    val strong = MarkSet.of(StandardMarks.Strong)
    val runs   =
      Vector(Pieces.Piece("Hallo ", MarkSet.empty, false), Pieces.Piece("Welt", strong, false))
    val inside = Pieces.insert(runs, 8, "かん")
    assert(inside.map(_.text) == Vector("Hallo ", "We", "かん", "lt"))
    assert(inside(2).composing && inside(2).marks == strong)
    // At the boundary of two runs it joins the earlier one, where typed text would go.
    val boundary = Pieces.insert(runs, 6, "x")
    assert(
      boundary.map(_.text) == Vector("Hallo ", "x", "Welt") && boundary(1).marks == MarkSet.empty
    )
    assert(Pieces.insert(Vector.empty, 0, "x").map(_.text) == Vector("x"))

  test("The report's percentiles are nearest-rank"):
    val values = Vector.tabulate(100)(i => (i + 1).toLong * 1000000L)
    assert(LatencyProbe.percentile(values, 0.5) == 50000000L)
    assert(LatencyProbe.percentile(values, 0.95) == 95000000L)
    assert(LatencyProbe.summary(Vector.empty) == "-")

  private def text(editor: SpikeEditor, block: Int): String =
    val doc = editor.session.document
    doc
      .childrenOf(doc.rootId)(block)
      .pipe(doc.childrenOf)
      .flatMap(doc.node)
      .collect { case run: TextNode =>
        run.text
      }
      .mkString

  extension [A](value: A) private def pipe[B](f: A => B): B = f(value)

  test("The generated document has the paragraphs asked for, and the caret at its start"):
    val editor = new SpikeEditor(50)
    val doc    = editor.session.document
    assert(doc.childrenOf(doc.rootId).length == 50)
    assert(text(editor, 0).startsWith("1. ") && text(editor, 49).startsWith("50. "))
    assert(editor.session.selection.exists {
      case range: RangeSelection => range.isCollapsed
      case _                     => false
    })

  test("Typing, splitting, bold, undo and redo go through ember-input's intents"):
    val editor = new SpikeEditor(3)
    val first  = text(editor, 0)
    assert(editor.perform(InputIntent.InsertText("Ä")))
    assert(text(editor, 0) == "Ä" + first)
    assert(editor.perform(InputIntent.InsertParagraph))
    assert(editor.session.document.childrenOf(editor.session.document.rootId).length == 4)
    assert(editor.perform(InputIntent.Delete(Direction.Backward, Granularity.Character)))
    assert(text(editor, 0) == "Ä" + first)
    assert(editor.perform(InputIntent.Format(NativeFormat.Bold)))
    assert(editor.perform(InputIntent.History(HistoryDirection.Undo)))
    assert(editor.perform(InputIntent.History(HistoryDirection.Redo)))
    // What the spike does not bind, it does not answer.
    assert(!editor.perform(InputIntent.Transfer(TransferKind.Paste, Some("x"))))

  test("A composition grouped in the history is one undo step"):
    val editor = new SpikeEditor(2)
    val first  = text(editor, 0)
    editor.history.beginGroup(Some("composition"))
    assert(editor.perform(InputIntent.InsertText("漢")))
    assert(editor.perform(InputIntent.InsertText("字")))
    editor.history.endGroup()
    assert(text(editor, 0) == "漢字" + first)
    assert(editor.perform(InputIntent.History(HistoryDirection.Undo)))
    assert(text(editor, 0) == first)
