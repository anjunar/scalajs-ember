# Moving from scala-ee-ui-ember 3.4 to 3.5

3.5.0 is the first release of 3.x on Maven Central. 3.0 to 3.4 were versions of `master` and were not published on
their own; what they brought is in 3.5.0. From 2.1.0 the steps are, in order, [3.0](MIGRATION-3.0.md) (the names of the
artifacts and packages, and the only step that breaks anything), [3.1](MIGRATION-3.1.md), [3.2](MIGRATION-3.2.md),
[3.3](MIGRATION-3.3.md), [3.4](MIGRATION-3.4.md) and this guide, with 3.5.0 as the version throughout.

3.5 adds to 3.4 and breaks nothing an application calls: code that compiles against 3.4 compiles against 3.5.

## 1. What an application gets

**A ribbon** in both document editors, in place of the toolbar where an application asks for it: tabs, groups that
shrink with the width, contextual tabs, key tips, a single line for narrow windows and for a mail composer. The
definition and every decision two renderers share are headless (`ember-ribbon-core`); `ember-ribbon` draws it in the
browser, `ember-fx-ribbon` on JavaFX, with the icons of `ember-icons` if the application names them. An editor without a
ribbon keeps its toolbar and links none of it ([RIBBON-PLAN.md](RIBBON-PLAN.md)).

**Pictures and tables under the pointer.** A picture is selected with a frame, handles to resize it and one to turn it,
and can be cropped; a floating picture is dragged over the pages; a table has handles to move it and its edges. Context
menus and keys do the same. `ember-handles` is the headless part, `ember-browser-handles` and `ember-fx-handles` the
two platforms'. The turn and the crop are properties of the document (`PictureRotation`, `PictureCrop` of
`ember-document-formats`), drawn by both editors and read and written in DOCX, ODT and HTML.

**Ember's words in more languages.** `ember-languages` has the labels of the document editor, its ribbon and dialogs and
the messages of the Markdown control in fifteen languages beside English (`EditorLanguage.text(tag)`,
`EditorLanguage.messages`). The fourteen beside German were not read by native speakers.

**A theme of the application's own on JavaFX.** `FxDocumentEditor.theme` and `FxEditor.theme` set the fonts and colours
the document is shown in, before mounting or at any time after. On a page darker than its text the colours a document
names are shown so that they can be read.

**Fixes.** The JavaFX page view measures a block again when its picture has loaded; switching between pages and the
continuous view keeps a read-only editor read-only; the label of a header in a document with several sections.

## 2. Modules and dependencies

New, as `com.anjunar:scala-ee-ui-ember-<module>`: `ribbon-core`, `icons`, `handles` and `languages` for Scala.js and the
JVM, `ribbon` and `browser-handles` for Scala.js, `fx-ribbon` and `fx-handles` for the JVM; 109 artifacts in all.
`ember-actions`, `ember-autocorrect`, `ember-templates` and `ember-review-actions` depend on `ember-ribbon-core` now.
The drawings of `ember-icons` are Material Symbols under the Apache License 2.0; its notice is in the jar.

## 3. Documents

A document with a turned or cropped picture has two format properties 3.4 does not know. Others are read by both.

## 4. API

TASTy-MiMa compared the artifacts of 3.3 and 3.4 with 3.5.0-SNAPSHOT at WL11's and the ribbon's gates
(WORD-LEVEL-PLAN.md, X.11; RIBBON-PLAN.md, E.10): the only problem is `PictureRead` of `ember-docx`, a `private[docx]`
class. The two themes and `ember-languages` came after those gates and are additions.
