# scala-ee-ui-ember-control-core

What the browser's editor control ([`ember-control`](../ember-control/README.md)) and the JavaFX one
([`ember-fx-control`](../ember-fx-control/README.md)) share: the Markdown dialect of their value, their messages,
and the session, toolbar and dialogs they are built from. Cross-built; it needs Scala EE UI's core for its
translatable messages, and no browser.

| | |
| --- | --- |
| sbt ID | `ember-control-core` (JVM row `ember-control-coreJVM`) |
| Artifact | `com.anjunar:scala-ee-ui-ember-control-core` |
| Platforms | Scala.js (`_sjs1_3`) and JVM (`_3`) |
| Scala package | `ember.editor.control` |
| Production dependencies | `scala-ee-ui-ember-core`, `-rich-text`, `-list`, `-link`, `-image`, `-code`, `-table`, `-history`, `-markdown`, `-forms-core`, `-toolbar-core`, `-standard-formats`, `com.anjunar:scala-ee-ui-core` |

## Overview

Until 2.0 these files were part of `ember-control`. 2.1 moved the 11 that need no browser, same package, and
`ember-control` depends on this module, so code that uses `scala-ee-ui-ember-control` compiles unchanged
(TASTy-checked against 2.0.0).

| Area | Types |
| --- | --- |
| The value's dialect | `UiMarkdownCodec` (CommonMark with tables, `{width=N}` on images, refused raw HTML), `MarkdownImages` (image checks, embedded images), `MediaUrlPolicy`, `InternalImageUrl`, `ImageReference` |
| Media | `MediaReference`, `UploadedMediaReference`, `MediaUploadStatus` |
| Messages | `EditorMessages` (the control's translatable texts), `EditorText` |

Shared by the two controls, `private[editor]`, so that they cannot drift apart: `ControlEditing` (the extensions,
the history, the form field and the codec; the document of a Markdown value), `ControlToolbar` (the commands, their
IDs, labels and plug-in names) and `ControlDialogs` (the link and image dialogs' fields and what Apply does).

## Installation

Available from 2.1.0:
An application takes `scala-ee-ui-ember-control` or `scala-ee-ui-ember-fx-control`, which bring this module.

```scala
libraryDependencies += "com.anjunar" %% "scala-ee-ui-ember-control-core" % "3.5.0"
```

## Tests

`UiMarkdownCodecSpec` and `MarkdownImagesSpec` (17 tests), on both rows.

## Related modules

- [`ember-control`](../ember-control/README.md) — the control in the browser.
- [`ember-fx-control`](../ember-fx-control/README.md) — the control on JavaFX.
