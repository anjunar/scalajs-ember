package ember.editor.browser

import ember.editor.core.*
import ember.editor.input.*
import org.scalatest.funsuite.AnyFunSuite

final class ShortcutChordSpec extends AnyFunSuite:

  private type Run = EditorSession => Either[UpdateError, DispatchOutcome]

  // Told apart by identity; none of them runs.
  private val first: Run  = _ => throw new IllegalStateException("first")
  private val second: Run = _ => throw new IllegalStateException("second")
  private val bold: Run   = _ => throw new IllegalStateException("bold")

  test("a shortcut and its chord are the same combination") {
    val shortcut = Shortcut("z", primary = true, shift = true)
    assert(shortcut.chord == KeyChord("z", primary = true, shift = true))
    assert(Shortcut.fromChord(shortcut.chord) == shortcut)
  }

  test("a chord table in the browser's terms answers the same shortcuts in the same order") {
    val chords = ChordBindings.of(
      { case KeyChord("Tab", false, false, false) => first },
      { case KeyChord("Tab", false, _, false) => second },
      { case KeyChord("b", true, false, false) => bold }
    )
    val keyboard = KeyboardBindings.fromChords(chords)
    assert(keyboard.bindings.size == 3)
    val tab = keyboard.resolveAll(Shortcut("Tab"))
    assert(tab.size == 2)
    assert(tab(0) eq first)
    assert(tab(1) eq second)
    assert(keyboard.resolveAll(Shortcut("Tab", shift = true)) == Vector(second))
    assert(keyboard.resolve(Shortcut("b", primary = true)).exists(_ eq bold))
    assert(keyboard.resolve(Shortcut("b")).isEmpty)
  }
