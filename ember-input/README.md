# scala-ee-ui-ember-input

The half of Ember's input layer that needs no browser: input intents and their bindings, the composition protocol
with its protected regions and the deferred-intent queue, the operation log, and the focus, Tab and editability
rules. Headless and cross-built: the same code runs on Scala.js and on the JVM, so a second editing surface (a
JavaFX editor) shares it with the browser.

| | |
| --- | --- |
| sbt ID | `ember-input` (JVM row `ember-inputJVM`) |
| Artifact | `com.anjunar:scala-ee-ui-ember-input` |
| Platforms | Scala.js (`_sjs1_3`) and JVM (`_3`) |
| Scala package | `ember.editor.input` (up to 2.1 `ember.editor.browser`) |
| Production dependencies | `scala-ee-ui-ember-core`, `scala-ee-ui-ember-rich-text` |

## Overview

Until 2.0 these files were part of [`ember-browser`](../ember-browser/README.md). 2.1 moved the 29 files that
compile without the DOM, the browser scope and the view, and whose subject is not the DOM itself, into this module.
In 2.1 they kept the package `ember.editor.browser`, so that code using `scalajs-ember-browser` compiled unchanged.
From 3.0 the package is `ember.editor.input` (C-WL15): nothing on the JVM imports a package named after the browser,
and `ember-browser` keeps `ember.editor.browser` for what is its own. Code that uses these types adds
`import ember.editor.input.*` ([migration guide](../docs/MIGRATION-3.0.md)). Also from 3.0 the module depends on
`ember-rich-text`: a composition protects a block of its own story, which `Flow` finds.

| Area | Types |
| --- | --- |
| Intents | `InputIntent` with `Direction`, `Granularity`, `HistoryDirection`, `NativeFormat`, `TransferKind`; `IntentOutcome` |
| Bindings | `InputBinding` (intent to command), `InputBindings` (ordered, first answer wins) |
| Composition | `CompositionSession`, `CompositionRegion`, `ProtectedRegion`, `CompositionGate` (the pre-commit rule), `CompositionBusy`, `BusyPolicy`, `CompositionEvent` |
| Deferred intents | `DeferredIntent`, `DeferredIntentQueue`, `DeferralReason` |
| Exactly once | `InputOperationLog`, `InputOperationToken` |
| Rules of §22 | `EditorMode`, `TabPolicy`, `TabRule`, `FocusIntent`, `FocusPolicy`, `WriteIntent`, `SelectionBookmark`, `ControllerState` |

What stays in `ember-browser`: everything that touches the DOM, the browser scope or the view
(`BrowserInputController`, `SelectionPort`, `FocusController`, `DomPositionMap`, the hydration, the recovery), and
the types whose subject is the DOM even where their code is pure: the `inputType` table (`BeforeInputAdapter`),
selection reads and writes and their problems, mutation summaries, native-change import, hydration and repair
results. The keyboard shortcut types (`Shortcut`, `KeyBinding`, `KeyboardBindings`, `KeyboardRule`) stay too:
`Shortcut.of` reads a `dom.KeyboardEvent`, and splitting it off would change the 2.0 API.

Their neutral twin is here from 2.1: `KeyChord` (key, primary, shift, alt, with `normalise` and
`isShortcutCandidate`), `ChordBinding` and `ChordBindings` (ordered, first answer wins, `resolveAll` as
`KeyboardBindings` has it). `Shortcut.chord`, `Shortcut.fromChord` and `KeyboardBindings.fromChords` in
`ember-browser` translate; the feature tables keyed by chords are in
[`ember-input-support`](../ember-input-support/README.md).

## Installation

The module exists from 2.1.0.

```scala
libraryDependencies += "com.anjunar" %% "scala-ee-ui-ember-input" % "3.0.0"
```

In sbt 2, `%%` picks the row by the project's platform: `_sjs1_3` in a Scala.js project, `_3` on the JVM.

## Tests

```bash
sbt --server "ember-input/Test/testOnly *" "ember-inputJVM/Test/testOnly *"
```

`CompositionSpec` moved here with the composition protocol; `InputRulesSpec` (intents, operation log, Tab, bindings)
and `RestorePolicySpec` (focus, bookmarks) are the parts of `ember-browser`'s `InputPipelineSpec` and
`SelectionPolicySpec` about these types. All of them run on both platforms, over the rich-text profile for a document to compose in;
`CompositionStoriesSpec` composes in a note's story.

## Related modules

- [`ember-browser`](../ember-browser/README.md) — the browser surface built on these types.
- [`ember-browser-support`](../ember-browser-support/README.md) — the bindings of the feature commands to the intents.
