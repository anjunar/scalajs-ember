# scala-ee-ui-ember-handles

Direct manipulation of pictures and tables, headless: what a handle of a picture's frame does to its size, turn and
crop, where a floating picture dragged over a page goes and which paragraph holds it then, what a table's handles
do, the keys that do the same as the mouse, the commands of the gestures, and the entries of the context menus of a
picture and a table. Each gesture is one edit of the document, one step that undo takes back. The browser's handles
([`ember-browser-handles`](../ember-browser-handles/README.md)) and JavaFX's
([`ember-fx-handles`](../ember-fx-handles/README.md)) draw them; both run the same arithmetic.

| | |
| --- | --- |
| sbt ID | `ember-handles` (JVM row `ember-handlesJVM`) |
| Artifact | `com.anjunar:scala-ee-ui-ember-handles` |
| Platforms | Scala.js (`_sjs1_3`) and JVM (`_3`) |
| Scala package | `ember.editor.handles` |
| Production dependencies | `scala-ee-ui-ember-core`, `-rich-text`, `-format`, `-image`, `-section`, `-table`, `-layout`, `-document-formats`, `-clipboard-core`, `-input`, `-actions`, `-toolbar-core` |

This is part of phase WL11 of [the Word-level plan](../docs/WORD-LEVEL-PLAN.md) (section 5.14, appendix X).

## Overview

| Type | Role |
| --- | --- |
| `Handle`, `HandleMode` | The eight handles of a frame, corners and sides, with the direction each points to on a turned picture; resize or crop |
| `PictureFrame` | A picture's frame in pixels: its box, turn and crop. `resized` (a corner keeps the ratio unless told not to, a side changes one side), `cropped` (a side over the picture, back to its edge at most), `turnedTowards` (to the pointer, in steps of 15 degrees with Shift), `turnedBy`; each with the shift that keeps the other side where it was |
| `FloatPlacement` | Where a floating picture dropped at a point of a page goes: snapped to the margins or the middle within 6 pixels, else its offset from what it is placed from, with the paragraph under it as its anchor |
| `PictureEdits` | The edits of a picture over a session: `frame`, `turnBy`, `reset`, `drop`, `nudge`, each one labelled step of history |
| `TableEdits` | The edits of a table: `select`, `rowHeight`, `resize`, `move`, `insertRow`, `insertColumn` |
| `HandleKeys`, `Gesture` | The keys of a selected picture: Shift and the arrows resize (Alt: freely), Alt and the arrows turn (Ctrl: by one degree), the arrows move a floating one; in crop mode the arrows crop, Enter and Escape end it |
| `HandleAddition`, `HandleActions`, `HandleState` | The commands `image-crop`, `image-rotate-right`, `image-rotate-left`, `image-reset-size` and `table-select` as a toolbar group; whether a picture is in crop mode |
| `ContextMenus`, `MenuEntry` | The ids of the context menus of a picture and a table, and their entries from the editor's items by id: a command runs, a dialog shows, a choice is a group of radio entries |
| `HandleText` | The labels in English and German, under the editor's `ActionText`, whose own entries win |

The size of a picture is the size of its node (`ImageNode.width`, `height`); its turn and crop are the format
properties `PictureRotation` and `PictureCrop` of [`ember-document-formats`](../ember-document-formats/README.md),
which DOCX, ODT and HTML carry. A picture's box is what it shows: cropped, the part left.

Under tracked changes (`ember-review`'s strict policy) a turn and a floating picture's place are recorded as
formatting; a new size or crop is refused, since the review records no picture size yet (appendix X, F-WL11-1), and
a floating picture keeps its paragraph, its place measured from it.

## Installation

Available from 3.5.0:

```scala
libraryDependencies += "com.anjunar" %%% "scala-ee-ui-ember-handles" % "3.5.0"
```
