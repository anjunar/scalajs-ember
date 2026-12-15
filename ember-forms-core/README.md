# scalajs-ember-forms-core

The half of [`ember-forms`](../ember-forms/README.md) that needs no browser: the editor as a form field's value
(codecs, the field, the commit rule that keeps the value valid), the protected source draft, and the media
coordinator. Headless and cross-built, for the browser's field and the JavaFX form control
([`ember-fx-control`](../ember-fx-control/README.md)).

| | |
| --- | --- |
| sbt ID / artifact | `scalajs-ember-forms-core` (JVM row: sbt ID `scalajs-ember-forms-coreJVM`) |
| Platforms | Scala.js (`_sjs1_3`) and JVM (`_3`) |
| Scala package | `ember.editor.forms` |
| Production dependencies | `scalajs-ember-core`, `-markdown`, `-json`, `-image`, `-clipboard-core` (`scalajs-ember-history` for tests) |

## Overview

Until 2.0 these files were part of `ember-forms`. 2.1 moved the 24 that need no DOM; the package stays
`ember.editor.forms`, and `ember-forms` depends on this module, so code that uses `scalajs-ember-forms` compiles
unchanged (TASTy-checked against 2.0.0).

| Area | Types |
| --- | --- |
| Field | `EditorField`, `EditorFields`, `EditorFormBinding`, `FieldMode`, `FieldError`, `SubmitPolicy` |
| Codecs | `FieldCodec`, `MarkdownFieldCodec`, `JsonFieldCodec`, `EncodedFieldValue` |
| Commit rule | `FormFieldExtension`, `IntentPolicy`, `IntentOutcome` |
| Source draft | `SourceDraft`, `SourceSelection` |
| Media | `MediaService`, `MediaCoordinator`, `MediaTarget`, `MediaStatus`, `MediaPhase`, `MediaFailure`, `MediaCancellation`, `MediaAvailability`, `MediaPreviews` |

What stays in `ember-forms`: the field's view (`EditorFieldView`, the textarea and the no-JavaScript path), the
browser's file picker and previews (`BrowserMediaPicker`, `BrowserMediaPreviews`) and `MediaFilePolicy`. The rules
(the format boundary before commit, the source draft) are described in
[`ember-forms`' README](../ember-forms/README.md); they are this module's.

## Installation

From 2.1.0, which is not released yet; until then `sbt publishLocal` in this repository provides `2.1.0-SNAPSHOT`.

```scala
libraryDependencies += "com.anjunar" %% "scalajs-ember-forms-core" % "2.1.0"
```

## Tests

`EditorFieldSpec` and `MediaCoordinatorSpec` (54 tests), on both rows.

## Related modules

- [`ember-forms`](../ember-forms/README.md) — the field in the browser.
- [`ember-control-core`](../ember-control-core/README.md) and [`ember-fx-control`](../ember-fx-control/README.md) —
  the form control on JavaFX, which uses `EditorField` and `FormFieldExtension`.
