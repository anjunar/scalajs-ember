# scalajs-ember-clipboard-core

The half of [`ember-clipboard`](../ember-clipboard/README.md) that needs no browser: validated document fragments,
their codec to Ember JSON, HTML and plain text, copy, cut and paste as session operations, structured moves, and the
clipboard port. Headless and cross-built, for the browser and the JavaFX editor
([`ember-fx-input`](../ember-fx-input/README.md)).

| | |
| --- | --- |
| sbt ID / artifact | `scalajs-ember-clipboard-core` (JVM row: sbt ID `scalajs-ember-clipboard-coreJVM`) |
| Platforms | Scala.js (`_sjs1_3`) and JVM (`_3`) |
| Scala package | `ember.editor.clipboard` |
| Production dependencies | `scalajs-ember-core`, `-rich-text`, `-json`, `-html` |

## Overview

Until 2.0 these files were part of `ember-clipboard`. 2.1 moved the 15 that need neither the DOM nor
`ember-browser`; the package stays `ember.editor.clipboard`, and `ember-clipboard` depends on this module, so code
that uses `scalajs-ember-clipboard` compiles unchanged (TASTy-checked against 2.0.0).

| Area | Types |
| --- | --- |
| Data | `ClipboardData`, `ClipboardMime` (Ember JSON, HTML, plain text), `ClipboardError` |
| Fragments | `DocumentFragment`, `FragmentNodes`, `FragmentEditing`, `FragmentMove` |
| Codec | `ClipboardCodec` (encode to every format, decode by priority with fallback), `ClipboardDecoded` |
| Operations | `ClipboardService` (copy, cut, paste, move), `ClipboardCommands`, `ClipboardExtension`, `PendingCut` |
| Ports | `ClipboardPort` (synchronous), `AsyncClipboardPort` |

What stays in `ember-clipboard`: the browser's event controller, the `DataTransfer` port and the drop controller.
The exchange contract (formats, envelope, limits, what copy and paste keep) is described in
[`ember-clipboard`'s README](../ember-clipboard/README.md#exchange-contract); it is this module's.

## Installation

From 2.1.0, which is not released yet; until then `sbt publishLocal` in this repository provides `2.1.0-SNAPSHOT`.

```scala
libraryDependencies += "com.anjunar" %% "scalajs-ember-clipboard-core" % "2.1.0"
```

## Tests

The standard-profile tests stay in `ember-standard` (`ClipboardSpec`, `AsyncClipboardSpec`, `FragmentSpec`), as
before; the JavaFX transfer cases are in `ember-fx-input`'s `FxTransferSpec`, against this module's JVM row.

## Related modules

- [`ember-clipboard`](../ember-clipboard/README.md) — the browser's clipboard and drag events.
- [`ember-fx-input`](../ember-fx-input/README.md) — the JavaFX clipboard and drag and drop.
