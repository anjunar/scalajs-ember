# scala-ee-ui-ember-clipboard-core

The half of [`ember-clipboard`](../ember-clipboard/README.md) that needs no browser: validated document fragments,
their codec to Ember JSON, HTML and plain text, copy, cut and paste as session operations, structured moves, and the
clipboard port. Headless and cross-built, for the browser and the JavaFX editor
([`ember-fx-input`](../ember-fx-input/README.md)).

| | |
| --- | --- |
| sbt ID | `ember-clipboard-core` (JVM row `ember-clipboard-coreJVM`) |
| Artifact | `com.anjunar:scala-ee-ui-ember-clipboard-core` |
| Platforms | Scala.js (`_sjs1_3`) and JVM (`_3`) |
| Scala package | `ember.editor.clipboard` |
| Production dependencies | `scala-ee-ui-ember-core`, `-rich-text`, `-json`, `-html` |

## Overview

Until 2.0 these files were part of `ember-clipboard`. 2.1 moved the 15 that need neither the DOM nor
`ember-browser`; the package stays `ember.editor.clipboard`, and `ember-clipboard` depends on this module, so code
that uses `scala-ee-ui-ember-clipboard` compiles unchanged (TASTy-checked against 2.0.0).

| Area | Types |
| --- | --- |
| Data | `ClipboardData`, `ClipboardMime` (Ember JSON, HTML, plain text), `ClipboardError` |
| Fragments | `DocumentFragment`, `FragmentNodes`, `FragmentEditing`, `FragmentMove` |
| Codec | `ClipboardCodec` (encode to every format, decode by priority with fallback), `ClipboardDecoded` |
| Operations | `ClipboardService` (copy, cut, paste, move), `ClipboardCommands`, `ClipboardExtension`, `PendingCut` |
| Ports | `ClipboardPort` (synchronous), `AsyncClipboardPort` |

`ClipboardCodec.carrying` (`FragmentHtml`) writes the fragment into the HTML as well, in an attribute of the first element,
for a clipboard that hands over HTML and text only, the one a browser's button reads. Read back, the fragment counts only
where the text it came with is still the same; changed by another program, the HTML counts.

What stays in `ember-clipboard`: the browser's event controller, the `DataTransfer` port and the drop controller.
The exchange contract (formats, envelope, limits, what copy and paste keep) is described in
[`ember-clipboard`'s README](../ember-clipboard/README.md#exchange-contract); it is this module's.

## Installation

Available from 2.1.0:

```scala
libraryDependencies += "com.anjunar" %% "scala-ee-ui-ember-clipboard-core" % "3.0.0"
```

## Tests

The standard-profile tests stay in `ember-standard` (`ClipboardSpec`, `AsyncClipboardSpec`, `FragmentSpec`), as
before; the JavaFX transfer cases are in `ember-fx-input`'s `FxTransferSpec`, against this module's JVM row.

## Related modules

- [`ember-clipboard`](../ember-clipboard/README.md) — the browser's clipboard and drag events.
- [`ember-fx-input`](../ember-fx-input/README.md) — the JavaFX clipboard and drag and drop.
