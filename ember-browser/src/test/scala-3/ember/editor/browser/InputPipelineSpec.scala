package ember.editor.browser

import ember.editor.core.*
import ember.editor.input.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** The input pipeline's rules, as rules (P22).
  *
  * ==What is here==
  *
  * The parts that are functions of their inputs: which intent an `inputType` means, what the
  * smallest splice between two strings is, and how a shortcut is spelled. Those carry most of the
  * pipeline's reasoning and none of its plumbing. The rules that are not about the browser -- what
  * an intent is, when an operation counts as already handled, when `Tab` may be taken, how bindings
  * answer -- moved to `ember-input` in 2.1 (`InputRulesSpec`).
  *
  * ==What is not==
  *
  * Everything that needs an engine: whether a keystroke actually produces a `beforeinput`, whether
  * it is cancelable, whether preventing it really stops the DOM change, and what a browser does
  * when nobody prevents anything. `editing.spec.mjs` and `native-input.spec.mjs`.
  */
final class InputPipelineSpec extends AnyFlatSpec with Matchers {

  // ---------------------------------------------------------------------------------------
  // Die Tabelle
  // ---------------------------------------------------------------------------------------

  "An input type" should "become the intent it names" in {
    BeforeInputAdapter.intentOf("insertText", Some("a")) shouldBe InputIntent.InsertText("a")
    BeforeInputAdapter.intentOf("insertParagraph") shouldBe InputIntent.InsertParagraph
    BeforeInputAdapter.intentOf("insertLineBreak") shouldBe InputIntent.InsertLineBreak
    BeforeInputAdapter.intentOf("formatBold") shouldBe InputIntent.Format(NativeFormat.Bold)
    BeforeInputAdapter.intentOf("historyUndo") shouldBe
      InputIntent.History(HistoryDirection.Undo)
  }

  it should "carry no text when the browser sent none" in {
    // `data` is null for a deletion, and `null.toString` is how an editor inserts the word
    // "null" into someone's document.
    BeforeInputAdapter.intentOf("insertText", None) shouldBe InputIntent.InsertText("")
  }

  it should "keep autocorrect apart from typing" in {
    // §15.2 lists "Autokorrektur-Replacement" as its own case, because the range it replaces is
    // not the selection -- it comes from `getTargetRanges`. Reporting it as ordinary typing
    // would insert the correction and leave the mistake standing.
    BeforeInputAdapter.intentOf("insertReplacementText", Some("Haus")) shouldBe
      InputIntent.ReplaceText("Haus")
  }

  it should "give a deletion its direction and its granularity" in {
    BeforeInputAdapter.intentOf("deleteContentBackward") shouldBe
      InputIntent.Delete(Direction.Backward, Granularity.Character)
    BeforeInputAdapter.intentOf("deleteWordForward") shouldBe
      InputIntent.Delete(Direction.Forward, Granularity.Word)
    BeforeInputAdapter.intentOf("deleteSoftLineBackward") shouldBe
      InputIntent.Delete(Direction.Backward, Granularity.Line)
  }

  it should "treat a plain deleteContent as the selection, not as a character" in {
    // A `deleteContent` has no direction: what goes is what is selected. Reading it as backward
    // would take one character too many at a caret that was never there.
    BeforeInputAdapter.intentOf("deleteContent") shouldBe
      InputIntent.Delete(Direction.Backward, Granularity.Selection)
  }

  it should "find a paste's payload in the data transfer, not in data" in {
    BeforeInputAdapter.intentOf("insertFromPaste", None, Some("Text")) shouldBe
      InputIntent.Transfer(TransferKind.Paste, Some("Text"))
  }

  it should "stay unknown when it is" in {
    // The important half: an unknown type is not an error and not a no-op. It is an event this
    // editor leaves to the browser, and `Unknown` is what makes the controller do that.
    BeforeInputAdapter.intentOf("insertHorizontalRule") shouldBe
      InputIntent.Unknown("insertHorizontalRule")
  }

  // ---------------------------------------------------------------------------------------
  // preventDefault
  // ---------------------------------------------------------------------------------------

  "preventDefault" should "follow the take-over or the refusal, and nothing else" in {
    // P22's risk list, verbatim: "Event-Ownership und erfolgreiche Modelluebernahme oder bewusste
    // Ablehnung bestimmen preventDefault, nicht die blosse Existenz eines Handlers."
    InputOutcome.TakenOver(InputIntent.InsertParagraph).preventsDefault shouldBe true
    InputOutcome.Refused(InputIntent.InsertParagraph, "readonly").preventsDefault shouldBe true

    InputOutcome.LeftNative(InputIntent.InsertParagraph).preventsDefault shouldBe false
    InputOutcome.NotOurs.preventsDefault shouldBe false
    InputOutcome.Deduplicated.preventsDefault shouldBe false
    InputOutcome.Unimported("kaputt").preventsDefault shouldBe false
    InputOutcome.Idle(ControllerState.Composing).preventsDefault shouldBe false
  }

  // ---------------------------------------------------------------------------------------
  // Der Splice
  // ---------------------------------------------------------------------------------------

  "A native change" should "be the smallest splice that explains it" in {
    // §15.1's whole argument: a splice reaches `replaceData` for the changed range, an assignment
    // rewrites the run. In a long paragraph that is the difference between a caret that stays and
    // one that jumps to the end.
    NativeInputReader.delta("Hallo", "Hallo") shouldBe None
    NativeInputReader.delta("Hallo", "Hallo!") shouldBe Some(TextSplice(5, 0, "!"))
    NativeInputReader.delta("Hallo", "Hall") shouldBe Some(TextSplice(4, 1, ""))
    NativeInputReader.delta("Hallo", "Hallo Welt") shouldBe Some(TextSplice(5, 0, " Welt"))
  }

  it should "touch only the middle when both ends stayed" in {
    NativeInputReader.delta("Hallo Welt", "Hallo schoene Welt") shouldBe
      Some(TextSplice(6, 0, "schoene "))
    NativeInputReader.delta("abXYZcd", "abQcd") shouldBe Some(TextSplice(2, 3, "Q"))
  }

  it should "describe an insertion at the very front" in {
    NativeInputReader.delta("Welt", "Hallo Welt") shouldBe Some(TextSplice(0, 0, "Hallo "))
  }

  it should "describe emptying a run" in {
    NativeInputReader.delta("Hallo", "") shouldBe Some(TextSplice(0, 5, ""))
    NativeInputReader.delta("", "Hallo") shouldBe Some(TextSplice(0, 0, "Hallo"))
  }

  it should "never cut a surrogate pair in half" in {
    // §11: UTF-16 is the offset measure, and an offset inside a pair addresses half a codepoint.
    // The splice would produce two broken strings, and every position in the run would then fail
    // `Point.validateIn`.
    val grinning = "😀" // U+1F600
    val thinking = "🤔" // U+1F914, shares no unit with it

    val splice = NativeInputReader.delta(s"a${grinning}b", s"a${thinking}b").value
    splice.start shouldBe 1
    splice.deleteCount shouldBe 2
    splice.inserted shouldBe thinking
  }

  it should "not split a pair whose halves happen to match" in {
    // Both emoji start with the same high surrogate. A naive common prefix would stop between
    // the two units and hand back an offset in the middle of a character.
    val one = "😀" // grinning
    val two = "😁" // beaming: same high surrogate

    val splice = NativeInputReader.delta(one, two).value
    splice.start shouldBe 0
    splice.deleteCount shouldBe 2
    splice.inserted shouldBe two
  }

  it should "apply to the string it came from" in {
    // The property that matters, checked on every case above at once.
    val cases = Vector(
      ("Hallo", "Hallo!"),
      ("Hallo", "Hall"),
      ("abXYZcd", "abQcd"),
      ("", "neu"),
      ("weg", ""),
      ("aXa", "aYa"),
      ("😀x", "🤔x")
    )

    cases.foreach { (before, after) =>
      NativeInputReader.delta(before, after) match
        case None         => before shouldBe after
        case Some(splice) =>
          val applied =
            before.take(splice.start) + splice.inserted +
              before.drop(splice.start + splice.deleteCount)
          applied shouldBe after
    }
  }

  // ---------------------------------------------------------------------------------------
  // Shortcuts
  // ---------------------------------------------------------------------------------------

  "A shortcut" should "compare letters in lower case and keep named keys" in {
    // `Ctrl+Shift+Z` arrives with `key == "Z"`. A table written in lower case would miss it, and
    // an editor would have undo but no redo.
    Shortcut.normalise("B") shouldBe "b"
    Shortcut.normalise("b") shouldBe "b"
    Shortcut.normalise("Tab") shouldBe "Tab"
    Shortcut.normalise("ArrowLeft") shouldBe "ArrowLeft"
  }

  // ---------------------------------------------------------------------------------------
  // Keyboard bindings
  // ---------------------------------------------------------------------------------------

  "Keyboard bindings" should "let an editor without a feature simply not answer" in {
    // The intent bindings say the same in `ember-input` (`InputRulesSpec`).
    KeyboardBindings.empty.resolve(Shortcut("b", primary = true)) shouldBe None
  }

  extension [A](option: Option[A])
    private def value: A = option.getOrElse(fail("Erwartet: ein Wert, gefunden: None"))
}
