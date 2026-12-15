package ember.editor.inputsupport

import ember.editor.browser.*
import org.scalatest.funsuite.AnyFunSuite

final class FeatureInputSpec extends AnyFunSuite:

  test("a chord normalises a letter and keeps a named key") {
    assert(KeyChord.of("Z", primary = true, shift = true) == KeyChord("z", true, true, false))
    assert(KeyChord.of("Enter").key == "Enter")
    assert(!KeyChord.isShortcutCandidate(KeyChord("a")))
    assert(KeyChord.isShortcutCandidate(KeyChord("a", primary = true)))
    assert(KeyChord.isShortcutCandidate(KeyChord("ArrowLeft")))
  }

  test("the standard keys answer the shortcuts the browser tables answer") {
    val keys = StandardInput.everythingKeys
    for chord <- Seq(
        KeyChord("z", primary = true),
        KeyChord("z", primary = true, shift = true),
        KeyChord("y", primary = true),
        KeyChord("b", primary = true),
        KeyChord("i", primary = true),
        KeyChord("u", primary = true),
        KeyChord("e", primary = true),
        KeyChord("e", primary = true, shift = true),
        KeyChord("8", primary = true, shift = true),
        KeyChord("7", primary = true, shift = true),
        KeyChord("]", primary = true),
        KeyChord("[", primary = true),
        KeyChord("k", primary = true, shift = true),
        KeyChord("Enter", shift = true)
      )
    do assert(keys.resolve(chord).nonEmpty, chord)
    assert(keys.resolve(KeyChord("Enter")).isEmpty, "plain Enter is an intent, not a key")
    assert(keys.resolve(KeyChord("Tab")).isEmpty, "Tab needs a policy with an exit")
    assert(
      keys.resolve(KeyChord("k", primary = true)).isEmpty,
      "the link dialog is the application's"
    )
  }

  test("Tab tries code first and then lists, and a table before both when it is wired") {
    assert(StandardInput.tabIndentation.resolveAll(KeyChord("Tab")).size == 2)
    assert(StandardInput.tabIndentation.resolveAll(KeyChord("Tab", shift = true)).size == 2)
    val withTables = TableInput.tabNavigation ++ StandardInput.tabIndentation
    assert(withTables.resolveAll(KeyChord("Tab")).size == 3)
  }

  test("the link chord asks the application") {
    var asked = 0
    val keys  = LinkInput.keysWith { () =>
      asked += 1
      None
    }
    assert(keys.resolve(KeyChord("k", primary = true)).nonEmpty)
    assert(keys.resolve(KeyChord("k", primary = true, shift = true)).nonEmpty)
    assert(asked == 0, "resolving does not run the command")
  }

  test("the intents cover typing, paragraphs, deletion, formats, lists and history") {
    val input = StandardInput.everything
    for intent <- Seq(
        InputIntent.InsertText("a"),
        InputIntent.InsertParagraph,
        InputIntent.InsertLineBreak,
        InputIntent.Delete(Direction.Backward, Granularity.Character),
        InputIntent.Delete(Direction.Forward, Granularity.Selection),
        InputIntent.Format(NativeFormat.Bold),
        InputIntent.Format(NativeFormat.StrikeThrough),
        InputIntent.History(HistoryDirection.Undo),
        InputIntent.Unknown("insertOrderedList")
      )
    do assert(input.resolve(intent).nonEmpty, intent)
    assert(input.resolve(InputIntent.Delete(Direction.Backward, Granularity.Word)).isEmpty)
  }
