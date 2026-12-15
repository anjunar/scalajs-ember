package ember.editor.browser

import ember.editor.core.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** The input rules that hold on every surface.
  *
  * What an intent is, when an operation counts as already handled, when `Tab` may be taken and how
  * bindings answer: functions of their inputs, with no event and no engine in them. Until 2.1 they
  * were part of `InputPipelineSpec` in `ember-browser`, which keeps the browser's own rules (the
  * `inputType` table, the splice of a native change, shortcuts). Here they run on Scala.js and the
  * JVM.
  */
final class InputRulesSpec extends AnyFlatSpec with Matchers {

  // ---------------------------------------------------------------------------------------
  // Intents
  // ---------------------------------------------------------------------------------------

  "An unknown intent" should "not count as a document change" in {
    // What a readonly editor asks. Refusing everything would prevent the defaults of events that
    // were never going to change anything.
    InputIntent.Unknown("x").editsDocument shouldBe false
    InputIntent.InsertText("a").editsDocument shouldBe true
    InputIntent.Delete(Direction.Backward, Granularity.Character).editsDocument shouldBe true
  }

  // ---------------------------------------------------------------------------------------
  // Genau einmal
  // ---------------------------------------------------------------------------------------

  "An operation log" should "let the echo of a handled event pass once" in {
    val log = new InputOperationLog()
    log.record("insertText"): Unit

    log.consume("insertText") shouldBe true
    log.consume("insertText") shouldBe false
  }

  it should "keep two of the same kind apart" in {
    // Two backspaces in a row are two operations. An `inputType` alone would collapse them and
    // the second `input` would be taken for the first one's echo -- so the second deletion would
    // never reach the model.
    val log = new InputOperationLog()
    log.record("deleteContentBackward"): Unit
    log.record("deleteContentBackward"): Unit

    log.consume("deleteContentBackward") shouldBe true
    log.consume("deleteContentBackward") shouldBe true
    log.consume("deleteContentBackward") shouldBe false
  }

  it should "not answer for a different kind" in {
    val log = new InputOperationLog()
    log.record("insertText"): Unit

    log.consume("insertParagraph") shouldBe false
    log.outstanding shouldBe 1
  }

  it should "forget the oldest claims rather than grow" in {
    // A `beforeinput` whose `input` never came would otherwise sit in the log and swallow the
    // next real event of its type -- a deletion that silently does nothing.
    val log = new InputOperationLog(limit = 2)
    log.record("a"): Unit
    log.record("b"): Unit
    log.record("c"): Unit

    log.outstanding shouldBe 2
    log.consume("a") shouldBe false
    log.consume("c") shouldBe true
  }

  // ---------------------------------------------------------------------------------------
  // Tab (§22)
  // ---------------------------------------------------------------------------------------

  "Tab" should "leave the editor by default" in {
    // §22: "Tab verlaesst die normale Editierflaeche."
    TabRule.handlesTab(TabPolicy.LeavesEditor, escapeArmed = false) shouldBe false
    TabRule.handlesTab(TabPolicy.LeavesEditor, escapeArmed = true) shouldBe false
  }

  it should "indent only where that was switched on" in {
    TabRule.handlesTab(TabPolicy.IndentsUntilEscape, escapeArmed = false) shouldBe true
  }

  it should "always have a way out" in {
    // "Keine permanente Keyboard-Falle." Escape first, then Tab, and the focus moves on -- the
    // convention other editors use, which is what a stuck user will try.
    TabRule.handlesTab(TabPolicy.IndentsUntilEscape, escapeArmed = true) shouldBe false
    TabRule.arms("Escape") shouldBe true
    TabRule.arms("a") shouldBe false
  }

  // ---------------------------------------------------------------------------------------
  // Bindings
  // ---------------------------------------------------------------------------------------

  private def answer(label: String): InputBinding = { case InputIntent.InsertText(_) =>
    _ => Left(UpdateError.InvalidDocument(Vector.empty))
  }

  "Bindings" should "answer with the first that is defined" in {
    // Two modules may both answer one intent -- a list splits an item, rich text splits a block.
    // Which goes first is the application's decision, expressed by the order it assembles them.
    val bindings = InputBindings.of(answer("erster"), answer("zweiter"))

    bindings.resolve(InputIntent.InsertText("a")).isDefined shouldBe true
    bindings.resolve(InputIntent.InsertParagraph) shouldBe None
  }

  it should "let an editor without a feature simply not answer" in {
    // The point of a partial function here: no binding means the controller leaves the event
    // native. An editor without lists is not one that breaks on `insertUnorderedList`.
    InputBindings.empty.resolve(InputIntent.Format(NativeFormat.Bold)) shouldBe None
  }

  it should "compose in order" in {
    val first  = InputBindings.of(answer("erster"))
    val second = InputBindings.of(answer("zweiter"))

    (first ++ second).bindings.length shouldBe 2
  }
}
