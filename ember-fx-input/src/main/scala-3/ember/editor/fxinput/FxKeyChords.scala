package ember.editor.fxinput

import ember.editor.browser.KeyChord
import javafx.scene.input.{KeyCode, KeyEvent}

/** JavaFX key events as [[KeyChord]]s, spelt as the DOM spells `KeyboardEvent.key`, so that the
  * binding tables of `ember-input-support` serve JavaFX unchanged.
  *
  * Letters and digits come from the key code, not from the text: `Ctrl+Z` has no text on some
  * platforms, and a table looks for `"z"`. `primary` is JavaFX's shortcut modifier: `Ctrl`, or
  * `Cmd` on macOS. `AltGr` arrives as `Ctrl+Alt` on Windows, so its chords carry `alt` and no
  * binding takes them; the character it produces comes as typed text.
  */
object FxKeyChords:

  /** Whether this JVM runs on macOS, where words move with `Option` and lines with `Cmd`. */
  val isMac: Boolean = System.getProperty("os.name", "").toLowerCase.contains("mac")

  def of(event: KeyEvent): KeyChord =
    KeyChord(
      keyName(event.getCode, event.getText),
      event.isShortcutDown,
      event.isShiftDown,
      event.isAltDown
    )

  /** The DOM's name for a key. */
  def keyName(code: KeyCode, text: String): String =
    code match
      case KeyCode.ENTER                      => "Enter"
      case KeyCode.TAB                        => "Tab"
      case KeyCode.ESCAPE                     => "Escape"
      case KeyCode.BACK_SPACE                 => "Backspace"
      case KeyCode.DELETE                     => "Delete"
      case KeyCode.INSERT                     => "Insert"
      case KeyCode.LEFT | KeyCode.KP_LEFT     => "ArrowLeft"
      case KeyCode.RIGHT | KeyCode.KP_RIGHT   => "ArrowRight"
      case KeyCode.UP | KeyCode.KP_UP         => "ArrowUp"
      case KeyCode.DOWN | KeyCode.KP_DOWN     => "ArrowDown"
      case KeyCode.HOME                       => "Home"
      case KeyCode.END                        => "End"
      case KeyCode.PAGE_UP                    => "PageUp"
      case KeyCode.PAGE_DOWN                  => "PageDown"
      case KeyCode.SPACE                      => " "
      case KeyCode.OPEN_BRACKET               => "["
      case KeyCode.CLOSE_BRACKET              => "]"
      case code if code.isFunctionKey         => code.getName
      case code if code.isLetterKey           => code.getChar.toLowerCase
      case code if code.isDigitKey            => code.getName.takeRight(1)
      case _ if text != null && text.nonEmpty => KeyChord.normalise(text)
      case code                               => code.getName

  /** Whether a typed character is text to insert. Control characters are keys, and a `Ctrl` or
    * `Alt` alone (`Cmd` on macOS) makes a shortcut, not text; `Ctrl+Alt` is `AltGr` on Windows, and
    * `Option` types characters on macOS.
    */
  def isText(event: KeyEvent): Boolean =
    val character = event.getCharacter
    val printable =
      character != null && character.nonEmpty && character != KeyEvent.CHAR_UNDEFINED &&
        character.forall(c => c >= ' ' && c != '\u007f')
    val modifiers =
      if isMac then !event.isMetaDown && !event.isControlDown
      else !(event.isControlDown ^ event.isAltDown) && !event.isMetaDown
    printable && modifiers
