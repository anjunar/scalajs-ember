package ember.editor.actions

import ember.editor.core.*
import ember.editor.input.{ChordBindings, KeyChord}
import ember.editor.inputsupport.StandardInput
import ember.editor.toolbar.*
import org.scalatest.funsuite.AnyFunSuite

/** Every shortcut a screen tip or a menu shows is true (docs/RIBBON-PLAN.md, 5.8; gate of RB2): the
  * chord pressed in one session and the item run in a twin of it leave the same document and the
  * same selection.
  */
final class ShortcutHintsSpec extends AnyFunSuite:

  // The tables both platforms read, in the order the document editors have them.
  private def keys(fixture: RibbonFixture, opened: () => Unit): ChordBindings =
    DocumentInput.keys ++ DocumentInput.find(
      () =>
        opened()
        Right(())
      ,
      forward => fixture.actions.findAgain(forward)
    ) ++ DocumentInput.tab ++ StandardInput.everythingKeys

  private def press(
      fixture: RibbonFixture,
      chord: KeyChord,
      opened: () => Unit = () => ()
  ): Boolean =
    keys(fixture, opened)
      .resolveAll(chord)
      .iterator
      .map(_(fixture.session))
      .exists {
        case Right(outcome) => outcome.result == CommandResult.Handled
        case Left(error)    => fail(error.render)
      }

  // Two paragraphs, a step to undo and one to redo, and a selection across both.
  private def prepared(id: String): RibbonFixture =
    val fixture = RibbonFixture("Hallo Welt", "Noch ein Satz")
    fixture.select(("t0", 0), ("t0", 5))
    fixture.press("strike"): Unit
    if id == "redo" then fixture.undo()
    val run = fixture.runs("p0").last
    fixture.select((run.id.value, 2), ("t1", 4))
    fixture

  private def run(fixture: RibbonFixture, id: String): Unit = id.split(':') match
    case Array(item, option) =>
      val choice = fixture.item[ToolbarChoice[Any]](item)
      assert(choice.choose(choice.options(option.toInt).value) == Right(()), id)
    case _ => assert(fixture.press(id) == Right(()), id)

  for (id, chord) <- ShortcutHints.bound if id != "find-replace" do
    test(s"${ShortcutHints.show(chord, ActionText.English, mac = false)} does what $id does"):
      val typed   = prepared(id)
      val clicked = prepared(id)
      val start   = typed.session.document
      assert(start == clicked.session.document)
      // Start is where a new paragraph stands: it is moved away from there first.
      if id == "alignment:0" then Vector(typed, clicked).foreach(run(_, "alignment:2"))
      val before = typed.session.document
      assert(press(typed, chord))
      run(clicked, id)
      assert(typed.session.document != before, "the chord changed nothing")
      assert(typed.session.document == clicked.session.document)
      assert(typed.session.selection == clicked.session.selection)

  test("Ctrl+F opens the dialog of the item find-replace"):
    val fixture = RibbonFixture("Hallo")
    fixture.caret("t0", 0)
    var opened = 0
    assert(press(fixture, ShortcutHints.chord("find-replace").get, () => opened += 1))
    assert(opened == 1)
    assert(fixture.form("find-replace").isRight)

  test("The platforms' own keys are no key of a table, and each has its item"):
    val fixture = RibbonFixture("Hallo")
    fixture.select(("t0", 0), ("t0", 5))
    for (id, chord) <- ShortcutHints.platform do
      assert(keys(fixture, () => ()).resolveAll(chord).isEmpty, id)
      assert(fixture.state(id).enabled, id)

  test("A chord is written as its platform and its language write it"):
    val bold = ShortcutHints.chord("bold").get
    assert(ShortcutHints.show(bold, ActionText.German, mac = false) == "Strg+B")
    assert(ShortcutHints.show(bold, ActionText.English, mac = false) == "Ctrl+B")
    assert(ShortcutHints.show(bold, ActionText.German, mac = true) == "⌘B")
    assert(ShortcutHints.aria(bold, mac = false) == "Control+B")
    assert(ShortcutHints.aria(bold, mac = true) == "Meta+B")
    val all = KeyChord("n", primary = true, shift = true, alt = true)
    assert(ShortcutHints.show(all, ActionText.German, mac = false) == "Strg+Alt+Umschalt+N")
    assert(ShortcutHints.show(all, ActionText.English, mac = true) == "⌥⇧⌘N")
    assert(ShortcutHints.chord("strike").isEmpty)
