# scalajs-ember-fx-input

Editing on JavaFX: keyboard, mouse, input methods, the clipboard and drag and drop for
[`ember-fx`](../ember-fx/README.md)'s document view. The keys and intents are the browser's own tables
([`ember-input-support`](../ember-input-support/README.md)), the commands the session's, so a JavaFX editor and a
browser editor on the same profile do the same thing.

| | |
| --- | --- |
| sbt ID / artifact | `scalajs-ember-fx-input` |
| Platforms | JVM (`_3`), JavaFX 25 |
| Scala package | `ember.editor.fxinput` |
| Production dependencies | `scalajs-ember-fx`, `-core`, `-rich-text`, `-history`, `-input`, `-input-support`, `-clipboard-core` (JVM rows), `scala-ee-ui-javafx` 1.1 |

This is phase FX4 of [the JavaFX plan](../docs/JAVAFX-PLAN.md).

## Overview

| Type | Role |
| --- | --- |
| `FxEditorInput`, `FxEditorInput.attach(view, options)` | Everything below on one view; `mode`, `perform(intent)`, `dispose` |
| `FxInputOptions` | Intents, keys, Tab policy, history, clipboard codec and port, composition gate, file drops, selection shapes, mode, error sink |
| `FxEditableComponent`, `FxEditableComponent.editor(...)` | The view with its input as a Scala EE UI component |
| `FxKeyChords` | A `KeyEvent` as a `KeyChord`, keys spelt as the DOM spells them; which typed characters are text |
| `FxCaretGeometry` | `CaretGeometry` over the view's text flows: visual lines, x positions, hit tests |
| `FxClipboardPort`, `FxClipboardFormats` | The system clipboard: Ember JSON as a `DataFormat` of its own, HTML, plain text |
| `FxCompositionGate` | Whether a composition runs, for the session's commit rule |
| `FxFileDrop` | Files dropped on the editor, with the document point they were dropped at |

### Keyboard

A key press is a `KeyChord` (`Ctrl`, or `Cmd` on macOS, is primary). The order is the browser's: a key that is no
shortcut candidate is left to the typed text; Tab without a binding leaves the editor; Escape arms the exit of a Tab
policy; then the keyboard bindings, first answer wins; then the built-ins (caret keys, Backspace, Delete, Enter,
select all, the clipboard keys), which a binding can override. Typed text goes through the intent bindings as
`InsertText`, one code point per event as JavaFX delivers them; `Ctrl` or `Alt` alone make a shortcut, `Ctrl+Alt` is
`AltGr`. Caret movement is `ember-input-support`'s `CaretMotion`; the history groups typing by itself.

### Mouse

A click places the caret, Shift+click extends, a drag selects (backwards too), a double click selects a word, a
triple click the block. A range across two cells of one table becomes a cell selection (`TableInput.cells`), as in the
browser. A press inside the selection starts a drag of it instead.

### Input methods

The composition is drawn inline (underlined) in its text block, not written into the document; the commit is one
`InsertText`, one undo step, together with the selection it replaced. While a composition runs, the session refuses
any change that is not the composition's (`CompositionGate`), and keys belong to the input method. A click elsewhere
or the focus leaving commits what was composed; the input method's own commit after that is not inserted twice.

### Clipboard and drag and drop

Copy writes Ember JSON, HTML and plain text; paste reads the richest valid one, so HTML from a browser or Word is
validated through the codec's HTML import, never taken as it is. A cut deletes only after the clipboard took the data.
`Ctrl+Shift+V` pastes plain text. A drag of the selection inside the editor moves it (one undo step), with Ctrl it
copies; to another editor or application it is always a copy, and the source is never deleted for it. Files go to
`FxInputOptions.files`; without a handler, a file drop is refused.

## Example

```scala
import ember.editor.fxinput.*
import ember.editor.fxstandard.FxStandardViews

vbox {
  FxEditableComponent.editor(
    session,
    FxStandardViews.support,
    input = FxInputOptions(history = Some(history), clipboard = Some(codec))
  ) {}
}
```

Without the DSL: `val view = FxDocumentView.create(session, support); val input = FxEditorInput.attach(view, options)`,
and later `input.dispose(); view.dispose()`. A session that takes input methods needs the gate's rule in its config,
since the session reads its commit rules once: `config.copy(preCommitRules = config.preCommitRules :+ gate.rule)`, with
the same `gate` in `FxInputOptions(composition = gate)`.

To try it by hand: `sbt "scalajs-ember-fx-input/Test/runMain ember.editor.fxinput.FxInputDemo"` opens a window with a
heading, marks, a link, a list, a code block, a table and a quote, on the system clipboard, with a file-drop handler
that prints the files.

## Installation

From 2.1.0, which is not released yet; until then `sbt publishLocal` in this repository provides `2.1.0-SNAPSHOT`.

```scala
libraryDependencies += "com.anjunar" %% "scalajs-ember-fx-input" % "2.1.0"
```

The application adds its platform's OpenJFX jars, as for [`ember-fx`](../ember-fx/README.md#installation).

## Tests

```bash
sbt --server "scalajs-ember-fx-input/Test/testOnly *"
```

The acceptance suite mirrors the browser suite's intent cases: `FxKeyboardSpec`, `FxPointerSpec`,
`FxCompositionSpec`, `FxTransferSpec` (the clipboard is one in memory; drags run through the input's own steps, since a
test cannot make a dragboard), `FxTableInputSpec`, plus `FxKeyChordsSpec` and `FxEditableComponentSpec`. Events are
fired at the view as JavaFX delivers them. The suites run on the JavaFX application thread in a forked JVM and are
cancelled where there is no display.

## Limits

- No autoscroll while a drag selection leaves the viewport.
- The input method's candidate window is placed at the caret (`InputMethodRequests`); reconversion of committed text
  is not offered.
- Spell checking, autocorrect and the browser's native-input recovery have no JavaFX counterpart.

## Boundaries

The lint keeps Scala.js, the browser modules and HTML out, as for `ember-fx`. `ember.editor.browser` is allowed as
the package of `ember-input`'s neutral types, and `ember.editor.standard` for the tests, which read
`ember-standard-formats`' codecs; the DOM modules of both packages stay out by the allowed projects.

## Related modules

- [`ember-fx`](../ember-fx/README.md) — the view this module edits.
- [`ember-input-support`](../ember-input-support/README.md) — the tables, caret motion and selection shapes.
- [`ember-clipboard-core`](../ember-clipboard-core/README.md) — fragments, codec and clipboard operations.
