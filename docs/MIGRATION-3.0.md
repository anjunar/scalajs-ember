# Migrating from scalajs-ember 2.x to scala-ee-ui-ember 3.0

3.0 is the foundation of the Word-level editor (phase WL1 of [WORD-LEVEL-PLAN.md](WORD-LEVEL-PLAN.md)). It adds the
model that later 3.x releases build on: a document head beside the body, stories, block formatting, mark
descriptors, derived indexes and typed presentation. All of its breaks land in this one release (Q-WL2), and 3.x
after it is additive.

Most applications need four things:

1. Change the version and the artifact names (section 1).
2. Add wildcards to every pattern that takes a node, an HTML shape, a JSON context or a JavaFX style apart by position
   (section 2.1).
3. Add the new cases to exhaustive matches over `BreakKind` and the sealed error types, or give those matches a
   default (section 2.3).
4. Import `ember.editor.input` where the input types of `ember-input` are used: intents, bindings, key chords,
   composition, `EditorMode`, `TabPolicy` (section 1).

Everything else compiles unchanged. Libraries built against 2.x have to be compiled again, because several
signatures gained a parameter (section 3). An application that assembles its own toolbar groups reads section 2.2.

This list was checked with TASTy-MiMa: 2.1.0 against 3.0.0, every Scala.js row and every JVM row. It reports these
breaks and no others (section 7).

## 1. Coordinates and packages

**Artifacts.** Every artifact has a new name (C-WL15; the owner decided Q-WL12 on 2026-12-15):
`com.anjunar:scalajs-ember-<module>` is now `com.anjunar:scala-ee-ui-ember-<module>`. The module names, the group
`com.anjunar` and the platform suffixes stay: `_sjs1_3` for Scala.js, `_3` for the JVM. In sbt:

```scala
// 2.x
libraryDependencies += "com.anjunar" %% "scalajs-ember-control" % "2.1.0"
// 3.0
libraryDependencies += "com.anjunar" %% "scala-ee-ui-ember-control" % "3.0.0"
```

Move every Ember artifact at once. Because the names differ, sbt sees a 2.x artifact and its 3.0 successor as two
libraries. It does not evict one for the other, and both copies of the same classes end up on the class path. The
2.x artifacts stay on Maven Central under their old names; 3.0 is published only under the new ones.

| 2.x | 3.0 | Platforms |
| --- | --- | --- |
| `scalajs-ember-browser` | `scala-ee-ui-ember-browser` | Scala.js |
| `scalajs-ember-browser-support` | `scala-ee-ui-ember-browser-support` | Scala.js |
| `scalajs-ember-clipboard` | `scala-ee-ui-ember-clipboard` | Scala.js |
| `scalajs-ember-clipboard-core` | `scala-ee-ui-ember-clipboard-core` | Scala.js, JVM |
| `scalajs-ember-code` | `scala-ee-ui-ember-code` | Scala.js, JVM |
| `scalajs-ember-code-highlighting` | `scala-ee-ui-ember-code-highlighting` | Scala.js |
| `scalajs-ember-control` | `scala-ee-ui-ember-control` | Scala.js |
| `scalajs-ember-control-core` | `scala-ee-ui-ember-control-core` | Scala.js, JVM |
| `scalajs-ember-core` | `scala-ee-ui-ember-core` | Scala.js, JVM |
| `scalajs-ember-forms` | `scala-ee-ui-ember-forms` | Scala.js |
| `scalajs-ember-forms-core` | `scala-ee-ui-ember-forms-core` | Scala.js, JVM |
| `scalajs-ember-fx` | `scala-ee-ui-ember-fx` | JVM |
| `scalajs-ember-fx-control` | `scala-ee-ui-ember-fx-control` | JVM |
| `scalajs-ember-fx-input` | `scala-ee-ui-ember-fx-input` | JVM |
| `scalajs-ember-fx-standard` | `scala-ee-ui-ember-fx-standard` | JVM |
| `scalajs-ember-fx-toolbar` | `scala-ee-ui-ember-fx-toolbar` | JVM |
| `scalajs-ember-history` | `scala-ee-ui-ember-history` | Scala.js, JVM |
| `scalajs-ember-html` | `scala-ee-ui-ember-html` | Scala.js, JVM |
| `scalajs-ember-image` | `scala-ee-ui-ember-image` | Scala.js, JVM |
| `scalajs-ember-input` | `scala-ee-ui-ember-input` | Scala.js, JVM |
| `scalajs-ember-input-support` | `scala-ee-ui-ember-input-support` | Scala.js, JVM |
| `scalajs-ember-json` | `scala-ee-ui-ember-json` | Scala.js, JVM |
| `scalajs-ember-link` | `scala-ee-ui-ember-link` | Scala.js, JVM |
| `scalajs-ember-list` | `scala-ee-ui-ember-list` | Scala.js, JVM |
| `scalajs-ember-markdown` | `scala-ee-ui-ember-markdown` | Scala.js, JVM |
| `scalajs-ember-rich-text` | `scala-ee-ui-ember-rich-text` | Scala.js, JVM |
| `scalajs-ember-standard` | `scala-ee-ui-ember-standard` | Scala.js |
| `scalajs-ember-standard-formats` | `scala-ee-ui-ember-standard-formats` | Scala.js, JVM |
| `scalajs-ember-table` | `scala-ee-ui-ember-table` | Scala.js, JVM |
| `scalajs-ember-toolbar` | `scala-ee-ui-ember-toolbar` | Scala.js |
| `scalajs-ember-toolbar-core` | `scala-ee-ui-ember-toolbar-core` | Scala.js, JVM |
| `scalajs-ember-ui` | `scala-ee-ui-ember-ui` | Scala.js |
| `scalajs-ember-view` | `scala-ee-ui-ember-view` | Scala.js, JVM |

Inside this repository the sbt IDs follow Scala EE UI's convention: the artifact without the family prefix, which is
also the folder. So `ember-core` and `ember-coreJVM` replace `scalajs-ember-core` and `scalajs-ember-coreJVM`, and
the root is `ember-root`.

**The repository.** It was renamed from `anjunar/scalajs-ember` to
[`anjunar/scala-ee-ui-ember`](https://github.com/anjunar/scala-ee-ui-ember) on 2026-12-15. GitHub forwards links
to the old name, and a clone keeps working; `git remote set-url origin https://github.com/anjunar/scala-ee-ui-ember.git`
makes it explicit. The rename does not touch the coordinates above. The demo is now at
[anjunar.github.io/scala-ee-ui-ember](https://anjunar.github.io/scala-ee-ui-ember/); the old address answers 404.

**The package of `ember-input`.** Its types move from `ember.editor.browser` to `ember.editor.input`. In 2.1 they
kept the browser's package so that 2.0 code compiled unchanged (Q-FX4). On the JVM, though, that meant importing a
package named after the browser (F-FX4-1). `ember-browser` keeps `ember.editor.browser` for its own types:
`Shortcut`, `KeyBinding`, `KeyboardBindings`, `BrowserInputController`, the selection and DOM types and the rest.

The types that moved: `BusyPolicy`, `ChordBinding`, `ChordBindings`, `CompositionBusy`, `CompositionEvent`,
`CompositionGate`, `CompositionRegion`, `CompositionSession`, `ControllerState`, `DeferralReason`, `DeferredIntent`,
`DeferredIntentQueue`, `Direction`, `EditorMode`, `FocusIntent`, `FocusPolicy`, `Granularity`, `HistoryDirection`,
`InputBinding`, `InputBindings`, `InputIntent`, `InputOperationLog`, `InputOperationToken`, `IntentOutcome`,
`KeyChord`, `NativeFormat`, `ProtectedRegion`, `SelectionBookmark`, `TabPolicy`, `TabRule`, `TransferKind` and
`WriteIntent`.

To update your code:

- Code that names one of these types adds `import ember.editor.input.*`.
- A file that imports `ember.editor.browser.*` keeps that import for the browser's own types and adds the new one.
- A selective import or a fully qualified name changes its package.

There are no forwarders in the old package: on the JVM there is no `ember-browser` to hold them. A library compiled
against 2.x that names one of these types in a signature has to be compiled again, like those of section 3.

`ember-input` now depends on `ember-rich-text` (C-WL16). An application that has `ember-input` gets
`ember-rich-text` transitively, and every editor already has it.

`ember-list` and `ember-table` now depend on `ember-format` (WL3): a list names its numbering definition and a table
holds its properties in their `format`. An application that has either gets `ember-format` transitively; a bundle
that does not use numbering or table formatting links none of it, and the content profiles measure as before.

## 2. Source breaks

### 2.1 Patterns that take a case class apart by position

These case classes gained fields after their last parameter. The new fields have defaults, so code that constructs
them or calls `copy` compiles unchanged. A pattern that lists the fields by position needs one more wildcard for each
new field: one for most, two for `ImageNode`, six for `FxTextStyle`, seven for `FxBlockStyle`.

| Module | Type | 2.x fields | Added in 3.0 |
| --- | --- | --- | --- |
| rich-text | `ParagraphNode` | `id, children` | `format: FormatSet` |
| rich-text | `HeadingNode` | `id, children, level` | `format: FormatSet` |
| rich-text | `QuoteNode` | `id, children` | `format: FormatSet` |
| rich-text | `ThematicBreakNode` | `id` | `format: FormatSet` |
| rich-text | `BreakNode` | `id, kind` | `marks: MarkSet` |
| list | `ListNode` | `id, children, kind, start, tight` | `format: FormatSet` |
| list | `ListItemNode` | `id, children` | `format: FormatSet` |
| code | `CodeBlockNode` | `id, children, info` | `format: FormatSet` |
| image | `ImageNode` | `id, source, alt, title, width, height` | `format: FormatSet`, `marks: MarkSet` |
| table | `TableNode` | `id, children, header, alignments` | `format: FormatSet` |
| table | `TableRowNode` | `id, children` | `format: FormatSet` |
| table | `TableCellNode` | `id, children, header, alignment` | `format: FormatSet` |
| html | `HtmlShape.Element` | `tag, attributes, inner, textBlock` | `presentation: Vector[CssDeclaration]` |
| html | `HtmlShape.TextRun` | `tag, value, attributes, marks` | `presentation: Vector[CssDeclaration]` |
| html | `HtmlFragment.Element` | `tag, attributes, children` | `presentation: Vector[CssDeclaration]` |
| core | `ExtensionContributions` | `nodeTypes` … `commands` (7 fields) | `marks: Vector[MarkType[?]]`, `properties: Vector[PropertyType[?]]` |
| json | `DecodeContext` | `codecVersion, path, limits, marks` | `properties: PropertySupport`, `unknown: UnknownNodePolicy` |
| json | `EncodeContext` | `nodeId, path, marks` | `properties: PropertySupport` |
| html | `HtmlImportPolicy` | `droppedTags, entities, limits` | `classPrefixes: Set[String]` (the class prefixes an import keeps; `Set("language-")` as in 2.x) |
| fx | `FxTextStyle` | `bold, italic, underline, strikethrough, monospace, scale, color` | `family`, `size`, `background`, `decoration`, `shift`, `caps` |
| fx | `FxBlockStyle` | `text, padding, background, alignment, lineSpacing` | `margin`, `border`, `firstLine`, `tabs`, `tabInterval`, `corner`, `drawnTabs` |

```scala
// 2.x
case ParagraphNode(id, children) => …
case HtmlShape.Element(tag, attributes, inner, textBlock) => …

// 3.0
case ParagraphNode(id, children, _) => …
case HtmlShape.Element(tag, attributes, inner, textBlock, _) => …

// or, independent of the arity:
case paragraph: ParagraphNode => … paragraph.children …
```

A node codec that writes its own nodes should write the new field too: `FormatJson` reads and writes a node's
`format` and `marks` and leaves both out when they are empty, so an unformatted node is written as 2.x wrote it.
The standard codecs do this already.

### 2.2 Toolbar groups hold items

`ToolbarGroup` (`ember-toolbar-core`) held `actions: Vector[ToolbarAction]`; it holds `items: Vector[ToolbarItem]` now,
so that a group can show a choice, a value, a gallery or a dialog beside its commands. `ToolbarAction` is one kind of
`ToolbarItem`, so constructing a group compiles unchanged, and `group.actions` still gives its commands (the
actions among its items). What changes:

```scala
// 2.x
group.copy(actions = group.actions.map(rename))
case ToolbarGroup(label, actions) => actions.map(_.id)

// 3.0
group.mapActions(rename)
case ToolbarGroup(label, items) => items.map(_.id)   // every item has an ID and a label
```

A toolbar of 2.x shows the commands of its groups as before; the other kinds are drawn by `ember-toolbar` and
`ember-fx-toolbar` from 3.0 on.

### 2.3 New cases of enums and sealed types

A match over all cases without a default gets an "exhaustive" warning, which is an error under `-Werror`.

| Module | Type | New cases |
| --- | --- | --- |
| rich-text | `BreakKind` | `Page`, `Column` |
| core | `Violation` | `MissingHead`, `NotAHead`, `HeadIsChild`, `StrayHead`, `HeadPartOutsideHead`, `NotAHeadPart`, `MarkWithItsOff`, `OffOfValuedMark` |
| core | `OperationError` | `HeadRule` |
| core | `SchemaError` | `DuplicateMarkId`, `DuplicatePropertyId` |
| core | `ExtensionError` | `DuplicateMarkType`, `DuplicatePropertyType` |
| json | `DecodeError` | `UnknownProperty` |
| json | `EncodeError` | `NoPropertyCodec`, `FormatNotWritten`, `MarksNotWritten` |

None of the new cases can occur in a document without a head, formats or `MarkOff`, but the compiler cannot know
that. Where an application shows a break to the user, a page break and a column break are new: Ember's HTML writes
both as `<br>`, Markdown as a hard line break with a reported loss.

### 2.4 Members that are new on open types

These members are concrete, so an implementation compiles unchanged unless it already has a member of the same
name.

| Module | Type | New member |
| --- | --- | --- |
| core | `DocumentRead` | `headId: Option[NodeId]` (`None`), `topOf(id)` |
| core | `StateField` | `initialFor(document)` (the field's `initial`) |
| json | `NodeJsonCodec` | `writtenVersion(node)` (the codec's `codecVersion`) |
| html | `HtmlSemantics` | `shapeIn(node, document, profile)` (its `shapeOf`) |
| ui | `NodeView` | `create`, `accepts` and `update` with the document (the ones without it) |
| fx | `FxNodeView` | `create`, `accepts` and `update` with the document (the ones without it) |
| fx | `FxContainerView` | `hitCandidates` (its `placed` views): the views a point is looked for among; a table gives its cells (WL3) |

## 3. Binary breaks: compile again

These keep source compatibility through a defaulted parameter or a kept name, but the compiled signature changed. A
library built against 2.x stops linking against 3.0 until it is compiled again; its source needs no edit.

| Module | Member | Change |
| --- | --- | --- |
| core | `Document.build`, `Document.unsafe`, `DocumentValidator.validate` | a fourth parameter `headId: Option[NodeId] = None` |
| core | `ExtensionContributions.apply`, `copy`, constructor | two more fields (2.1) |
| rich-text, list, code, image, table | the `apply`, `copy` and constructor of the nodes in 2.1 | one more field, two for `ImageNode` |
| html | `HtmlShape.Element`, `HtmlShape.TextRun`, `HtmlFragment.Element` | one more field |
| json | `DecodeContext`, `EncodeContext` | more fields |
| fx | `FxTextBlock.fragments` | a `def` instead of a `val` (a block can be split into fragments now) |
| fx | `FxTextBlock.fragmentAt(index)` | `fragmentAt(index, atLineEnd = false)` |
| fx | `FxPositionMap.fragmentOf(location)` | `fragmentOf(location, atLineEnd = false)` |
| html | `HtmlImportPolicy.apply`, `copy`, constructor | one more field (2.1) |
| clipboard-core | the constructor of `ClipboardCodec` | a last parameter `htmlPolicy: HtmlImportPolicy = HtmlImportPolicy.default`, the import policy of a paste |
| toolbar-core | `ToolbarGroup.apply`, `copy`, constructor, `actions` | `items` instead of `actions`, which is a `def` now (section 2.2) |
| fx | `FxTextStyle` and `FxBlockStyle`: `apply`, `copy`, constructor | more fields (2.1) |
| fx | the constructor of `FxTextBlock` | a last parameter `decorated: Boolean = false` |
| browser-support | `TableSelectionView.attach` | a last parameter `layer: Option[DecorationLayer] = None`, the editor's decoration layer to paint the cells on (WL4) |
| browser | `SelectionPort.attachTo` and `detached`, `FocusController.attachTo` and `detached`, the constructors of `RecoveryController`, `DomPositionMap` and `ProjectionWriteGuard` | the view they take is a `ProjectedView`, which `DocumentView` is, so that a page view can stand there too (WL5) |

TASTy-MiMa also reports package-private members: `Document.trusted` (`private[core]`), `JsonSupport.decode` and
`MarkSupport.decode` (`private[json]`), `ViewSupport.create` and `update` (`private[ui]`), and in `ember-fx`
`FxViewSupport.create` and `update`, the constructor of `FxTextFragment` and that of the class `FxProjectionBackend`
(`private[fx]`), and the object `HighlightApi` of `ember-code-highlighting`, private to its package, which
moved to `ember-browser-decoration` (WL4). They are not API.

## 4. Behaviour that changed for 2.x documents

Each of these was a fault in 2.x or follows from a fault that was fixed.

* **A caret between two blocks means the neighbouring block** (F-WL1-6). A collapsed selection on a boundary
  between blocks (`Point.Children` of the root, a quote or a cell) now acts on the block next to it: typing, Enter,
  Backspace, Delete and the block commands. In 2.x typing there put a run directly under the root, and Enter and
  the delete keys did nothing. An application that relied on a bare run under the root has to change; no test of
  2.x did.
* **A join behind a picture or a line break leaves the caret where the joined text begins** (F-WL1-7). 2.x put
  the caret at the end of the last run before the atom, in front of it.
* **The HTML parser reads `style`** (C-WL9). 2.x dropped a `style` attribute as a whole and reported it as a
  loss. 3.0 reads a closed list of CSS properties through `CssReader` into typed declarations on the fragment
  (`HtmlFragment.Element.presentation`) and reports only what it drops. The HTML import of the standard profile
  does not turn them into formatting; that of the Word profile (`ember-document-formats`, WL2) does. An application
  that counts the parser's diagnostics sees fewer of them.
* **The HTML attribute list accepts `colspan`, `rowspan` and `hidden`.** Ember writes them for merged table cells
  (C-WL7); a 2.x document has none.
* **Undo and redo compare the nodes of their history entry** (C-WL13), not the whole document. The result is the
  same; the time no longer grows with the document.
* **An input method ends where its text ends** (F-WL5P-9). In Chromium, after a composition the caret stood before
  the composed text in 2.x, as Chromium ends a composition before the selection of its last input is told.
* **A composition that left a structure the editor built again leaves the controller ready** (D-WL129). In 2.x a
  composition whose last state could not be read put `BrowserInputController` into `Recovering` even when the
  repair at its end had built the damage again from the document, and every later key was refused until the host
  called `resume()`. Now the controller is `Ready` again; the outcome of the import still reports what was not
  read. Outside a composition an unreadable native structure still waits for `resume()`.

Unchanged for 2.x documents: `StandardMarks.add` and the toggle give the same results as in 2.x (inline code still
displaces the other standard marks), the HTML and Markdown output of an unformatted document, and the JSON (section
5).

## 5. JSON and the clipboard

* 3.0 reads every 2.x document, and writes a document that uses no 3.0 feature byte for byte as 2.x wrote it. 17
  documents written by 2.x, covering every standard node type and mark, are kept as fixtures and checked in both
  directions.
* A document with a head says `formatVersion` 2 and names the head under `head`. A 2.x reader refuses it with
  "newer format" instead of reading it wrong. Version 2 and a head come together or not at all.
* A node that carries a format or marks, or a page or column break, is written with `codecVersion` 2; a 2.x reader
  refuses that node. Do not send documents that use 3.0 features to a 2.x application.
* A property or mark without a codec follows `UnknownNodePolicy`: `Strict` refuses it, `Preserve` keeps it as
  `UnsupportedProperty` or `UnsupportedMark` with a diagnostic. Under `Preserve` an unknown node directly under the
  head is kept as `UnsupportedHeadPart`.
* The clipboard's internal JSON carries the head nodes that the copied content names (C-WL12). Such a fragment says
  `formatVersion` 2, so a 2.x editor that receives it falls back to the HTML of the same copy. A paste merges the
  incoming head by node id: the receiving document's nodes win, and nothing in the head makes a paste fail.

## 6. New, and therefore additive

For reference, the main new API; none of it needs a change in existing code.

* core: `HeadNode`, `HeadPartNode`, `HeadReference`, `Document.inHeadOrder`, `OpaqueElementNode`, `FormatSet`,
  `FormatProperty`, `PropertyId`, `PropertyKey`, `PropertyType`, `FormattedNode`, `MarkedNode`, `MarkType`,
  `MarkTypes`, `MarkKind`, `MarkResolution`, `MarkOff`, `DerivedIndex`, `Commit.invalidated`, `Length`, and a
  `restore` overload on `Transaction` and `TransformScope` that compares only the named nodes.
* rich-text: `StoryNode`, `Flow`, `MarkResolver`, `RangeAcrossStories`, `RichText.StoryNeedsBlock`.
* table: `ColumnSpan`, `RowSpan`, `Covered`.
* html: `Css`, `CssDeclaration`, `CssReader`, `CssColor`.
* json: `PropertyJsonCodec`, `PropertySupport`, `FormatJson`, `UnsupportedProperty`, `UnsupportedMark`,
  `UnsupportedHeadPart`, `CoreJsonSupport.head`.
* fx: `FxTextBlock.split`, `FxTextFragment.fromLine`, `toLine`, `range`, `lines`, `allLines`, and
  `FxFragmentRoot` for a page view.

From WL2, the Word profile:

* new modules: `ember-format` (the vocabulary, styles in the head, the resolver, the commands), `ember-document-formats`
  (its JSON, HTML and HTML import), `ember-document` and `ember-fx-document` (its views), `ember-actions` (the toolbar's
  actions, forms and keys), `ember-document-control` and `ember-fx-document-control` (`DocumentEditor`);
* rich-text: `BlockSplit`, and a `RichText.apply` that takes it;
* html: `HtmlExport`, `HtmlPresentationImport` and `HtmlImportSupport.withPresentation`, the typed values of
  `CssDeclaration` (`CssValue`), more properties in the closed list;
* toolbar-core: `ToolbarItem` with `ToolbarChoice`, `ToolbarValue`, `ToolbarGallery`, `ToolbarDialog`, and the forms
  of dialogs (`DialogForm`, `FormSection`, `FormField`, `FormOption`); `ToolbarGroup.mapActions`;
* toolbar and fx-toolbar: the fields of those items and `FormDialog`, `FxFormDialog`;
* ui and browser: `RunShape` and `RunBody` with `TextRunElement.setShape`, `runBody` and `textHosts`,
  `DomPositionMap.textNodesOf`; the tab elements of the Word profile (`RunTab`, `TabbedRun`) are in `ember-document`;
* fx: `FxTabStop`, `FxDecoration`, `FxStroke`, `FxCaps`, `FxTextBlock.setRunStyle`, `invalidate`, `styleOf`, `textOf`.

From WL3, numbering and tables:

* format: numbering definitions in the head (`NumberingSheetNode`, `NumberingDefinitionNode`, `NumberingLevel`,
  `NumberFormat`, `LevelSuffix`, `LevelRestart`), `NumberingRestart`, `NumberLabels`, `ParagraphNumbering`; the table
  vocabulary (`TableStyle`, `TableStyleOptions`, `TableWidth`, `TableAlignment`, `TableIndent`, `TableBorders`,
  `TableCellMargins`, `TableLayout`, `ColumnWidths`, `RowHeight`, `RowKeepTogether`, `RepeatHeaderRow`, `CellBorders`,
  `CellMargins`, `TableLooks`); `FormatContext.table`, `row` and `cell`, `FormatResolver.table` and `row`,
  `FormatMarkResolver.withNumbering`; the default template's bullets, numbers, outline and numbered headings, and the
  table styles Table Grid, Grid Table 4 - Accent 1 and Plain Table 1;
* list: `ListNumbering`, `ListNumberings`, `NumberingIndex`, `NumberingLabels`, `NumberingExtension` with
  `NumberingCommands`;
* table: `TableGrid.areas`, `originOf`, `extentOf` and `shownAt`, `TableCommands.MergeCells` and `SplitCell`,
  `TableFormatExtension` with `TableFormatCommands`, `TablePlaces`, `TableLooksIndex` and `TableResize`;
* html: `Css.width`, `widthPercent`, `height`, `borderCollapse`, `tableLayout` and `marginAuto`, `CssValue.Percent`;
  `CssReader` reads the `border` and `padding` shorthands, `width`, `height`, `border-collapse` and `table-layout`,
  and `CssReader.wordList` Word's `mso-list`; `HtmlPresentationImport.fragments` may rewrite the parsed fragments.
  `HtmlExport` leaves out an element its shape hides (D-WL54);
* browser-support: `TableColumnResize`; fx-standard: `FxCellSpan`, `FxTableGrid.setColumnWidths`, `setPlacement`
  and `drawnWidths`, `FxTableRowPane.setHeight`, `FxTableColumnResize`;
* actions: the numbering items of the paragraph group and the table group, `DocumentActions.tableStyles`.

From WL4, decorations, search and spelling:

* new modules: `ember-decoration` (the layer, its sources and sets, `BlockText`, the spelling SPI `SpellChecker` and
  `SpellingDecorations`), `ember-browser-decoration` and `ember-fx-decoration` (its painters), `ember-search`
  (`SearchQuery`, `Search`, `FindReplace`), `ember-fx-spelling` (Hunspell dictionaries over Apache
  Lucene: `HunspellDictionary`, `HunspellSpellChecker`);
* code-highlighting: `CodeDecorations` and `HighlightScheduler` keep their API and highlight names, but stand on the
  decoration layer and its browser painter now; the browser support's `TableSelectionView` can paint on an editor's
  layer (section 3);
* toolbar-core: `DialogForm.actions`, `modal` and `closed`, `FormAction`, for a modeless dialog with buttons of its
  own; toolbar and fx-toolbar: `EditorToolbar.showDialog(id)` and `FxEditorToolbar.showDialog(id)`;
* actions: the Editing group (Find and Replace) with `DocumentActions(…, find)`, `findNext`, `replaceNext`,
  `replaceAll`, `findAgain`, `correct`, and `DocumentInput.find`;
* document-formats: `DocumentSpelling`; `lang` on the editor's root and on blocks whose language is not the
  document's;
* document-control and fx-document-control: `decorations`, `find` and `spelling` on the editors, `spelling` in their
  options;
* fx: `FxDocumentView.addOverlay` and `onOverlay`, `FxTextFragment.underlineShape` and `strikeShape`,
  `FxTextBlock.rectangles` and `stroke`.

From WL5, pages. They are on `master` with 3.0.0-SNAPSHOT, although the plan names them for 3.1 (its section 9);
what they change in types that 2.x had is in section 3, so that 3.x after 3.0 stays additive:

* new modules: `ember-section` (sections and the page vocabulary: `SectionNode`, `FirstSectionNode`, `PageSetup`,
  `Section`, `Sections`, `PageSize`, `PageMargins`, `SectionColumns`, `SectionStart`, `PageNumbering`,
  `PageVerticalAlignment`, `SectionCommands`, `SectionExtension` with its JSON and HTML), `ember-layout` (the measurer
  SPI `BlockMeasurer`, `PageComposer`, `PageLayout`, `LayoutInputs`, and `Pages`, the Word profile with sections),
  `ember-page` (`PageView`, `PageViews`, `PageStyle`: the page view in the browser, with zoom and print),
  `ember-fx-page` (`FxPageViews`, `FxPagePrinter`: the page view on JavaFX, with print), `ember-page-actions`
  (`PageActions`: the Layout group and the Page Setup dialog);
* document-formats: `ProfileAddition`, and `DocumentProfile(additions = …)`, through which a page module adds its
  extension, JSON and HTML to the Word profile;
* ui: `ProjectedView`, which `DocumentView` and the page view implement, with `onOwnWrite` and `mirrorsDocument`;
  `ViewSupport.create` and `update` are public; `TextRunElement.showRange`, `shownRange`, `runText` and `resetText`;
  `ContainerElement.holdChildren`, `holder`, `showCaretPlaceholder` and `setEditable`;
* document and fx-document: `DocumentPages` with `PagedDocumentView`, `FxDocumentPages` with `FxPagedView`, the seams
  through which an application hands an editor a page view; `DocumentTabs.lay` and `contentLeft`;
* actions: `DocumentStatus` (the words, the language and the labels of a status bar), `EditorAddition` (toolbar groups
  and a ruler from another module), and the ruler's model (`RulerState`, `RulerMarker`, `RulerTab`, `RulerPage`,
  `ParagraphRuler`);
* document-control and fx-document-control: `pages` and `additions` in the options, `showPages`, `zoom` and
  `setZoom`, `documentStatus`, `flushChanges`; a status bar, and a ruler over the pages; `onChange` tells its
  listeners 300 ms after the last change (D-WL116);
* fx: `FxDocumentView.setZoom`, `FxTextBlock.copy()`.

From DX1 and DX2, DOCX:

* new module: `ember-docx` (`DocxImport` and `DocxExport` with their results `DocxImported`, `DocxExported`,
  `DocxLoss`, `DocxLossKind` and `DocxError`; `DocxLimits`; the media SPI `DocxMediaStore` with
  `DocxMediaStore.inMemory`; `DocxFormat.addition`, the carriers as an addition of the Word profile:
  `PreservedPartNode`, `DocxRunExtras`, `DocxParagraphExtras`, `DocxTableExtras`, `DocxWrap`, `DocxBlockWrap` and
  `DocxDrawing`), see [its README](../ember-docx/README.md);
* document-formats: the foreign objects of imported files, `ForeignInlineNode`, `ForeignBlockNode`,
  `ForeignPayload` and `ForeignDisplay` with their JSON and HTML (`ForeignObjects`); `ForeignObjectExtension` is
  among the Word profile's extensions, so that a document with a foreign object opens in every Word editor;
* fx-document: `FxForeignViews`, the foreign objects on JavaFX;
* format: `MetadataNode`, the document's properties (title, author, subject and the others) as a part of the head,
  with its JSON in `StyleJsonCodecs`;
* list: two ordered lists side by side that name one definition and start again stay two lists (D-WL152), and
  numbering a paragraph right after such a list puts it into the list.

## 7. How this list was checked

TASTy-MiMa 1.4.1 (with tasty-query 1.10.0), run from a scratch harness outside the repository: each 2.1.0 artifact
(`scalajs-ember-<module>`) against its 3.0.0-SNAPSHOT counterpart (`scala-ee-ui-ember-<module>`), both published from
scratch clones into a private Ivy home; the modules that are new in 3.0 have nothing to be compared with. Of the 28
Scala.js artifacts, 12 report no problem and 16 report 223; of the 24 JVM artifacts, 10 report none and 14 report 187.
Every problem is one of these:

- a member of section 2.2 or 3, one of the package-private members named there, or a `val` that became a `def` (81
  on Scala.js, 84 on the JVM);
- the package move of section 1 (142 on Scala.js, 103 on the JVM). In `ember-input` the 31 classes and the type
  alias `ChordBinding` are missing from `ember.editor.browser`. In `ember-browser`, `ember-browser-support`,
  `ember-input-support` and `ember-fx-input` it is every member whose signature names one of them: TASTy-MiMa reports
  it as missing, or, where the old signature names a type it can no longer find, as an internal error of
  tasty-query.

TASTy-MiMa does not report new enum cases, new cases of sealed types or new concrete members, which is why sections
2.3 and 2.4 come from reading the diff.

The evidence is in appendices K, N and O of the plan.
