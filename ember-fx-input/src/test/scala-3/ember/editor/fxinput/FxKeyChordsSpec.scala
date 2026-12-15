package ember.editor.fxinput

import ember.editor.browser.KeyChord
import javafx.scene.input.{KeyCode, KeyEvent}
import org.scalatest.funsuite.AnyFunSuite

final class FxKeyChordsSpec extends AnyFunSuite:

  private def pressed(
      code: KeyCode,
      text: String = "",
      shift: Boolean = false,
      control: Boolean = false,
      alt: Boolean = false
  ) =
    new KeyEvent(
      KeyEvent.KEY_PRESSED,
      KeyEvent.CHAR_UNDEFINED,
      text,
      code,
      shift,
      control,
      alt,
      false
    )

  private def typed(character: String, control: Boolean = false, alt: Boolean = false) =
    new KeyEvent(KeyEvent.KEY_TYPED, character, "", KeyCode.UNDEFINED, false, control, alt, false)

  test("keys are spelt as the DOM spells them") {
    assert(FxKeyChords.keyName(KeyCode.ENTER, "\r") == "Enter")
    assert(FxKeyChords.keyName(KeyCode.BACK_SPACE, "") == "Backspace")
    assert(FxKeyChords.keyName(KeyCode.LEFT, "") == "ArrowLeft")
    assert(FxKeyChords.keyName(KeyCode.PAGE_DOWN, "") == "PageDown")
    assert(FxKeyChords.keyName(KeyCode.F5, "") == "F5")
    assert(FxKeyChords.keyName(KeyCode.Z, "") == "z", "a letter from its code, even without text")
    assert(
      FxKeyChords.keyName(KeyCode.DIGIT8, "(") == "8",
      "a digit from its code, whatever Shift makes of it"
    )
    assert(FxKeyChords.keyName(KeyCode.NUMPAD7, "7") == "7")
    assert(FxKeyChords.keyName(KeyCode.CLOSE_BRACKET, "") == "]")
    assert(FxKeyChords.keyName(KeyCode.SPACE, " ") == " ")
  }

  test("a key press becomes a chord with the shortcut modifier as primary") {
    if !FxKeyChords.isMac then
      assert(
        FxKeyChords.of(pressed(KeyCode.Z, "z", shift = true, control = true)) == KeyChord(
          "z",
          true,
          true,
          false
        )
      )
      assert(
        FxKeyChords.of(pressed(KeyCode.E, "€", control = true, alt = true)) == KeyChord(
          "e",
          true,
          false,
          true
        )
      )
    assert(FxKeyChords.of(pressed(KeyCode.TAB)) == KeyChord("Tab"))
  }

  test("typed text is text, a control character or a shortcut is not") {
    assert(FxKeyChords.isText(typed("a")))
    assert(FxKeyChords.isText(typed("😀")))
    assert(!FxKeyChords.isText(typed("\r")))
    assert(!FxKeyChords.isText(typed("\t")))
    assert(!FxKeyChords.isText(typed("\u007f")))
    assert(!FxKeyChords.isText(typed(KeyEvent.CHAR_UNDEFINED)))
    if !FxKeyChords.isMac then
      assert(!FxKeyChords.isText(typed("b", control = true)))
      assert(!FxKeyChords.isText(typed("b", alt = true)))
      assert(FxKeyChords.isText(typed("@", control = true, alt = true)), "AltGr")
  }
