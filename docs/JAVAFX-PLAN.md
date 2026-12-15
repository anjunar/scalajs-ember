# Ember on JavaFX with Scala EE UI: plan

| | |
| --- | --- |
| Status | Draft 0.12 (2026-12-15). **FX0 to FX5 done, FX6 done up to the release itself** (section 5, evidence in appendices C to J). FX3 built the view (`ember-view`, `ember-fx`, `ember-fx-standard`), FX4 the input (`ember-fx-input` on `ember-input-support` and `ember-clipboard-core`; the owner's hand test passed, H.6), FX5 the toolbar and the form control (`ember-fx-toolbar`, `ember-fx-control` on `ember-forms-core`, `ember-toolbar-core` and `ember-control-core`; appendix I), FX6 the demo (`sbt ember-fx-demo/run`), the READMEs and the release checklist ([RELEASE-2.1.0.md](RELEASE-2.1.0.md); appendix J). JS API unchanged against 2.0.0 (TASTy-MiMa). Q-FX1 to Q-FX6 decided (section 8; Q-FX6: `FxForm` ships as public API in 2.1.0). XT-WL items: section 4.1. Open: the owner's hand test of the demo (J.4), and the release, which is the owner's; XR-FX4 stays open for after 2.1.0. |
| Subject | `scala-ee/scalajs-ember` (since 2026-12-15 `scala-ee/scala-ee-ui-ember`, the repository `anjunar/scala-ee-ui-ember`), branch `master`, `2173893` (2.0.0 released as `26f5b26`) |
| Platform under it | `scala-ee/scala-ee-ui` 1.1 (`dccf218`): core on JVM/JS/Native; `scala-ee-ui-javafx`, `-javafx-controls`, `-javafx-richtext`, `-javafx-terminal` on OpenJFX 25.0.5.1 |
| Toolchain | Scala 3.9.0, sbt 2.1.2, Scala.js 1.23 |
| Requested by | Patrick, 2026-12-15: "Wir brauchen auch Ember für JavaFX mit Scala EE UI" |

## 1. Result in one paragraph

Ember can run on JavaFX without a rewrite. The headless half of Ember (document model, transactions, rich text,
lists, links, images, code, tables, history, HTML contract, Markdown, the format half of `ember-standard`) already
compiles **unchanged** on the JVM, and its test suites pass there: **828 tests in 44 suites, 0 failures**
(spike S-FX0, appendix A). The only platform code in that half is `JsonText` (`js.JSON.parse`/`stringify`, 228
lines). What does not exist yet is the JavaFX surface: a view that projects the document onto JavaFX nodes, and an
input layer that turns JavaFX key, mouse and input-method events into Ember commands. Ember's design makes this
tractable: the browser surface already treats `contenteditable` only as an event source, owns the selection as
logical points and never lets the platform write to the document. On JavaFX there is no `contenteditable`, so the
surface is drawn by Ember itself on `TextFlow`, which JavaFX 25 supports with public caret, hit-test, range and
layout APIs.

## 2. What exists today

### 2.1 Ember's modules by platform dependency

Counted on `master`: files under `src/main` that import `scala.scalajs` or `org.scalajs`.

| Module | Platform code | On the JVM |
| --- | --- | --- |
| core, rich-text, list, link, image, code, table, history, html, markdown | none | compiles and tests pass unchanged (S-FX0) |
| json | `JsonText.scala` (parser/renderer), a dead `import` in `JsonValue.scala` | needs a JVM `JsonText`; the rest compiles |
| standard | 0 files import Scala.js, but 7 of 21 files are HTML views on `ember-ui` | the 14 format files compile unchanged (S-FX0); the 7 view files are browser-only |
| ui | 9 of 11 files use `scala-ee-ui-browser`/`-html` (`NodeView`, `TextRunElement`, `KeyedChildren`, …) | `DocumentProjection` uses only the UI core and `ember-html`'s `RenderProfile` |
| browser | 39 of 65 files use the DOM | 26 files are platform-neutral: intents, bindings, composition session/region, deferred-intent queue, operation log, recovery, protected regions (verified in FX2: 29 files moved, appendix E) |
| browser-support, clipboard, code-highlighting, forms, toolbar, control | DOM | browser-only; each needs a JavaFX counterpart or a neutral core extracted |
| demo, integration | DOM, Playwright | browser-only |

### 2.2 Scala EE UI on JavaFX

* `scala-ee-ui-core` is cross-built (JVM, JS, Native). `Runtime.reorderChildren`, `AbstractComponent`,
  `HostNode` are what Ember's projection uses, and they exist on the JVM.
* `scala-ee-ui-javafx` has components for `TextFlow`, `Text`, panes, canvas, shapes, popups, scenes, stages,
  keyboard and drag-and-drop DSLs, and an FX-thread guard. It has **no input-method (IME) API**; that is not a
  blocker, because Ember can set `InputMethodRequests` and an `InputMethodEvent` handler on its own host node.
* `scala-ee-ui-javafx-richtext` wraps the incubator `CodeArea` (`jfx.incubator.scene.control.richtext`) as a code
  editor with regex highlighting. It is plain text with token styles, not a document editor.
* `scala-ee-ui-forms` has a JVM row, so a JavaFX form control for the editor is possible.
* Note: `scala-ee-ui` has uncommitted work in `javafx/.../FxRuntime.scala` and an untracked
  `ApplicationIconsSpec.scala` (other work in progress). This plan does not touch them.

## 3. The JavaFX editing surface: options

| | F1: Ember draws its own surface on `TextFlow` (recommended) | F2: adapter on the incubator `RichTextArea` | F3: RichTextFX |
| --- | --- | --- | --- |
| Idea | One `TextFlow` per text block, one `Text` per run, keyed by `NodeId`; caret and selection as an overlay `Path` from `caretShape`/`rangeShape`; `hitTest` for the mouse | Implement `StyledTextModel` over an Ember `Document`; the control does caret, selection, navigation, IME, virtualization | Same as F2 with a third-party control |
| Model fit | Exact: Ember's tree (nested lists, tables, code blocks, inline atoms) projects 1:1 | Lossy: the control's model is a flat list of paragraphs with styled segments; tables and nested structure become embedded nodes or are lost | Same as F2 |
| One source of truth | Yes: selection, history and commands stay Ember's | No: the control keeps its own selection and undo, which must be kept in step with Ember's | No |
| API stability | Public, stable JavaFX API; `TextFlow` layout info is public since JavaFX 25 (JDK-8341670) | Incubator module: may change or disappear in any release, needs `--add-modules` and prints warnings | External library outside the family |
| Work | Caret movement by visual line, IME, accessibility and long-document virtualization are Ember's own work | Less work at first, more later when the model does not fit | Like F2 |
| Word-like page layout later | Natural: JavaFX measures synchronously, so pages can be laid out by Ember | Hard: the control owns layout | Hard |

**Recommendation: F1**, gated by spike S-FX1 (section 5). It is the same principle Ember follows in the browser
(the platform reports intent, Ember decides and the projection writes), and it is the only option that keeps
tables and nested structure and leads to page layout. F2 stays the fallback if S-FX1 shows that input methods on
Windows cannot be made reliable on a custom node.

## 4. Target module structure

Directory `ember-<module>`, package `ember.editor.<module>` as today. "Cross" means one source tree built for
Scala.js and the JVM with sbt 2's `projectMatrix`, as `scala-ee-ui` already does.

| Module | Rows | Content | Change |
| --- | --- | --- | --- |
| core, rich-text, list, link, image, code, table, history, html, markdown | JS + JVM | unchanged | build only |
| json | JS + JVM | `JsonText` split into `scala-js` (today's `js.JSON`) and `scala-jvm` (a small strict parser with the same limits and duplicate-key rule); dead import removed | small |
| **standard-formats** (new) | JS + JVM | the 14 format files of `ember-standard` (JSON codecs, Markdown rules, HTML import), same package `ember.editor.standard` | files moved |
| standard | JS | the 7 HTML view files; depends on standard-formats, so JS users see no change | smaller |
| **input** (new, FX2 done) | JS + JVM | the 29 platform-neutral files of `ember-browser` (intents, bindings, composition, deferred queue, operation log, focus, Tab and editability rules; appendix E), same package `ember.editor.browser` (Q-FX4) | files moved |
| browser | JS | the DOM half; depends on input | smaller |
| **view** (new, FX3 done) | JS + JVM | `KeyedProjection` over a `ProjectionBackend`: `DocumentProjection`'s algorithm without the surface (appendix G) | algorithm moved |
| ui | JS | `DocumentProjection` is now the browser backend of `view`'s engine; public and `private[ui]` API unchanged (FX3 done) | small refactor |
| **fx** (new, FX3 done) | JVM | `FxDocumentView`: projection onto JavaFX nodes (`TextFlow`/`Text`) through `view`'s engine, `FxPositionMap` (Point to block index and back), caret and selection overlay, scrolling with a viewport cull (appendix F), basic accessibility, the Scala EE UI component; later virtualization | new |
| fx-testkit (new, not published) | JVM | a copy of Scala EE UI's `FxTestRuntime` until XR-FX1 | new |
| **input-support** (new, FX4 done) | JS + JVM | the binding tables of `browser-support` keyed by `input`'s neutral `KeyChord`, `CaretMotion` over a `CaretGeometry`, `SelectionShape` (appendix H); `browser-support` forwards to them | tables moved |
| **forms-core** (new, FX5 done) | JS + JVM | the 24 DOM-free files of `ember-forms` (the field codecs, `EditorField`, `FormFieldExtension`, the source draft, the media coordinator), same package `ember.editor.forms`; `forms` depends on it | files moved |
| **toolbar-core** (new, FX5 done) | JS + JVM | the toolbar model of `ember-toolbar`: `ToolbarAction`, `ToolbarGroup`, `ToolbarState`, `CommandState`, `ToolbarFailure`, `DialogTarget`, `EditorDialogService` (XT-WL4), same package; `toolbar` depends on it | files moved |
| **control-core** (new, FX5 done) | JS + JVM | what the browser's and the JavaFX editor control share: the Markdown dialect (`UiMarkdownCodec`, `MarkdownImages`, `MediaUrlPolicy`), the messages (`EditorMessages`, `EditorText`), and, `private[editor]`, the session setup (`ControlEditing`), the toolbar's commands (`ControlToolbar`) and the link and image dialogs' logic (`ControlDialogs`); same package `ember.editor.control`, on `scala-ee-ui-core` for the messages | files moved, logic extracted |
| **clipboard-core** (new, FX4 done) | JS + JVM | the 15 DOM-free files of `ember-clipboard` (fragments, codec, service, ports), same package `ember.editor.clipboard`; `clipboard` depends on it | files moved |
| **fx-input** (new, FX4 done) | JVM | key bindings, typing, IME (`InputMethodRequests`), mouse selection, clipboard (`javafx.scene.input.Clipboard`, Ember JSON + HTML + plain text), drag and drop | new |
| **fx-standard** (new, FX3 done) | JVM | FX node views for paragraph, heading, quote, break, thematic break, list, link, image, code block, table and cell selection; the standard marks' styles | new |
| **fx-toolbar** (new, FX5 done) | JVM | command toolbar and dialogs on `scala-ee-ui-javafx-controls`, over `toolbar-core` | new |
| **fx-control** (new, FX5 done) | JVM | the editor as a form control of Scala EE UI on JavaFX, Markdown as its value, like `ember-control`; a minimal JavaFX form (`FxForm`) until XR-FX4 | new |
| **fx-demo** (new, not published, FX6 done) | JVM | the runnable demo: a form with the editor, `sbt ember-fx-demo/run` | new |
| fx-integration (not made) | JVM | tests on the FX thread: they live in each FX module instead (`FxTestRuntime`), and the demo has its own | — |

The boundary lint (`boundaryCheck`) gets one more rule: nothing below `fx` may import `javafx.*`, and nothing in
the cross modules may import `org.scalajs.*` or `javafx.*`.

### 4.1 Extension points for a word processor

The word-processor plan (`docs/WORD-LEVEL-PLAN.md`, a separate draft) builds on these modules. FX3 changes no
document model, node type or public JS API in anticipation of it, but keeps these points open:

| Point | Where | What it allows |
| --- | --- | --- |
| Block attributes | `FxBlockStyle` (text style, padding, background, alignment, line spacing), set by a block view's `update` | paragraph attributes (alignment, indents, spacing, line height) by a new node value, without changing `FxTextBlock` |
| Replaceable views | `FxViewSupport`: the first view registered for a node type wins | an application's own paragraph, list or root view ahead of the standard ones |
| Replaceable root and cull | the root's view is a view like any other (`FxRootView`); a root view that implements `FxCullingRoot` brings its own `FxViewportCull` | a paged layout: a page view as the root's view, culling pages instead of blocks |
| Mounting part of a document | `KeyedProjection.mount(document, at)` | one view per page, story or table cell |
| Refresh without a change set | `KeyedProjection.refresh(nodes)`, `FxDocumentView.refresh(nodes)` | views whose look depends on more than their node (page breaks, a theme, a style sheet) |
| Fragments | `FxTextBlock.fragments`, `FxTextFragment(block, flow, index)`; the position map works through fragments | a block split across pages into several flows |

The relayed items XT-WL1 to XT-WL6 of that plan (its section 12), and what was taken. XT-WL1 to XT-WL5 stand; that
plan withdrew XT-WL6 on 2026-12-15, after it was taken here:

| Item | Phase | Taken? | How, or why not |
| --- | --- | --- | --- |
| XT-WL1: no "one block is one `TextFlow`" in the position map's API; geometry by node and fragment | FX3 | **taken** | `FxPositionMap` speaks `FxLocation(block, index)` and asks the block for the fragment of an index (`fragmentAt`); caret, range and hit shapes come from `FxTextFragment`, which names its block and its index among the block's fragments. A block has one fragment today. `FxTextBlock.flow` stays public for the view and the tests, but nothing in the position map's signatures depends on it |
| XT-WL2: `mount` at a node; bring given nodes' views up to date without a change set | FX3 | **taken** | `KeyedProjection.mount(document, at: Option[NodeId] = None)` and `refresh(nodes)`, both rows, tested in `KeyedProjectionSpec`; no context parameter, as the item says: a backend is an instance |
| XT-WL5: the viewport cull behind a small interface | FX3 | **taken** | `FxViewportCull` (`cull`, `near`, `invalidate`, `showAll`) with `FxBlockCull` for the flow view; `FxCullingRoot` for a root view with its own |
| XT-WL3: the neutral `Shortcut` twin and the binding tables in a cross module | FX4 | **taken** | `KeyChord`, `ChordBinding`, `ChordBindings` in `ember-input`; the tables in the new cross module `ember-input-support` (`RichTextInput`, `HistoryInput`, `ListInput`, `CodeInput`, `LinkInput`, `TableInput`, `StandardInput`); `ember-browser-support`'s values forward through `KeyboardBindings.fromChords`, names and types unchanged; `Shortcut.chord` and `Shortcut.fromChord` translate. Additive: TASTy-MiMa clean |
| XT-WL6: visual-line caret movement free of JavaFX types where possible | FX4 | **taken; withdrawn by the Word-level plan on 2026-12-15** | withdrawn there because its spike S-WL2 showed that the browser page view does not need it (native movement holds at page edges); nothing is reverted, the neutral `CaretMotion` stays as built and `ember-fx-input` uses it. As built: `CaretMotion.move(geometry, from, move, goal)` in `ember-input-support` holds the rules (graphemes, words, lines at a kept column, a wrapped line's end, document edges); a surface implements `CaretGeometry` (blocks, text, `VisualLine`s, x positions, hit tests): `FxCaretGeometry` on JavaFX, a grid in `CaretMotionSpec`. A paged surface answers the same questions per page |
| XT-WL4: extract the neutral part of `ToolbarAction`, `ToolbarGroup`, `ToolbarState`, `CommandState` | FX5 | **taken** | the new cross module `ember-toolbar-core` holds the four, `ToolbarFailure`, `DialogTarget` and `EditorDialogService` (`git mv`, same package); the DOM imports `ToolbarAction` and `ToolbarGroup` carried were unused. `ember-toolbar` depends on it and keeps its components; `ember-fx-toolbar` draws the same model on JavaFX. Additive: TASTy-MiMa clean (`toolbar` against `toolbar` and `toolbar-core` merged) |

## 5. Phases

| Phase | Content | Acceptance |
| --- | --- | --- |
| **FX0** Cross-build (**done** 2026-12-15, appendix C) | `projectMatrix` for the ten headless modules, json and standard-formats; JVM `JsonText`; the CommonMark fixtures' source generator for both rows; JVM test row in the gate | every headless suite green on JS and JVM; JS API unchanged against 2.0.0 (TASTy-MiMa); `publishLocal` of both rows |
| **FX2a** Formats on the JVM (**done** 2026-12-15, appendix D) | the semantic HTML of the standard nodes and the table formats (JSON, Markdown, HTML import) from the JS-only `*Support` objects into `standard-formats`, which they forward to | a table round-trips through JSON, Markdown and HTML on the JVM; JS API unchanged against 2.0.0 (TASTy-MiMa); all suites green |
| **FX1** Spike S-FX1 (surface) (**done** 2026-12-15, appendix F; the owner's first hand test found a white editor after scrolling, fixed (F-FX1-8); his second hand test passed and confirmed Q-FX1) | throwaway prototype of F1: typing, delete, caret left/right/up/down/home/end by visual line, mouse and shift selection, German dead keys, a Windows IME (Japanese or Chinese), 1,000 and 10,000 paragraphs | the owner sees it run; keystroke latency and scrolling measured; decides Q-FX1 |
| **FX2** input (**done** 2026-12-15, appendix E) | move the neutral half of `ember-browser` into `ember-input` | browser suites and the Playwright suite unchanged and green |
| **FX3** fx + fx-standard (**done** 2026-12-15, appendix G) | the view, position map, caret/selection overlay, standard node views; `DocumentProjection` generalized | Ember's projection tests rerun against the FX view on the FX thread |
| **FX4** fx-input (**done** 2026-12-15, appendix H; the owner's hand test passed the same day) | keyboard, IME, mouse, clipboard, drag and drop, history grouping for typing and composition | an FX acceptance suite mirroring the browser suite's intent cases |
| **FX5** fx-toolbar + fx-control (**done** 2026-12-15, appendix I) | toolbar, dialogs, form control with Markdown value | a form in `scala-ee-ui-forms` on JavaFX edits and submits Markdown |
| **FX6** demo, docs, release (**done** 2026-12-15 up to the release, appendix J) | fx-demo, README, docs site page | release as 2.1.0 (Q-FX2), signed and uploaded by the owner ([RELEASE-2.1.0.md](RELEASE-2.1.0.md)); the docs site is another repository |
| later | virtualization for very long documents, accessibility beyond the basics, spell checking, page layout (see the Word-like editor answer of the same day) | |

FX0 and FX2 change only the build and move files; they can start at once and do not depend on the surface
decision. FX1 should run before FX3.

## 6. Risks

| Risk | Why | Mitigation |
| --- | --- | --- |
| Input methods on a custom node | `InputMethodRequests` on a non-`TextInputControl` node is less travelled than on `TextField`; composition text must be shown inline and committed as one history group | S-FX1 tests a real Windows IME first; Ember's composition session and region concepts already exist and are platform-neutral |
| Accessibility | a custom text surface must answer `queryAccessibleAttribute` (role `TEXT_AREA`, text, selection, caret offset) itself | basic support in FX3, screen-reader test in FX4 |
| Many `TextFlow`s in long documents | Prism draws every visible node on each frame, and the `VBox` asks every flow for its height on each layout pass | measured in S-FX1 (appendix F): 10,000 paragraphs give 112 ms frames with every flow visible, 16 ms with a viewport cull, which FX3 takes from the start; layout stays linear (8 to 16 ms per keystroke at 10,000), so a virtual flow stays "later", on measured need; the scroll pane's height trap (F-FX1-8) is known and FX3 avoids it |
| No spell checking | the browser gives it for free; JavaFX has none | out of scope for 2.1; later a Hunspell-based decoration |
| `TextFlow` geometry with padding/borders | caret and hit-test were wrong with non-empty padding/border before JDK-8341438 | closed by S-FX1 (F-FX1-5): JavaFX 25's `getCaretShape`, `getRangeShape` and `getHitInfo` count the insets, checked on 25.0.5.1; FX3 uses them |

## 7. Cross-repository items (need the owner's word)

None is needed for FX0 to FX2.

| ID | Repository | What | Needed for |
| --- | --- | --- | --- |
| XR-FX1 | scala-ee-ui | publish the JavaFX test runtime (`FxTestRuntime`, today in `javafx`'s test sources) as a test kit, so Ember can run suites on the FX thread | open; FX3 keeps a copy of 1.1.0's in `ember-fx-testkit` (not published), which goes when the test kit exists |
| XR-FX2 | scala-ee-ui | optional: an input-method hook in the JavaFX DSL | not needed; Ember sets it on its own node |
| XR-FX3 | scala-ee-ui | optional: keyed children in the core (Ember keeps its own `KeyedChildren`, which imports browser types) | not needed: FX3 wrote `FxKeyedChildren` in `ember-fx` |
| XR-FX4 | scala-ee-ui | a form component of `scala-ee-ui-forms` on JavaFX: a `Formular` in a JavaFX layout and the context its controls register with (the browser has `Form` and `Form.FormContext` in `scala-ee-ui-browser-forms`; 1.1 has the forms' model on the JVM, but no JavaFX form) | open, after 2.1.0 (Q-FX6); FX5 wrote the smallest one in `ember-fx-control` (`FxForm`, `FxForm.FormContext`), which ships in 2.1.0 and later forwards to Scala EE UI's own or is deprecated |

## 8. Questions and decisions

[D] = decided. Patrick decided Q-FX1 to Q-FX5 on 2026-12-15 as recommended ("wie empfohlen"); Q-FX1 was confirmed by
his hand test of spike S-FX1 the same day. Q-FX6 he decided the same day on a card, as recommended.

| ID | Question | Decision |
| --- | --- | --- |
| Q-FX1 [D] | Surface: F1 own `TextFlow` surface, or F2 incubator `RichTextArea` | F1, **confirmed 2026-12-15**: S-FX1 carries the editing mechanics and 10,000 paragraphs (appendix F), and the owner's hand test after the scroll fix passed (scrolling, dead keys, input method, Enter, Ctrl+Z, Esc, mouse: "ja habe ich"). F2 is no longer needed as a fallback |
| Q-FX2 [D] | Version and artifact names on the JVM | 2.1.0, additive; keep `scalajs-ember-*` names (the JVM row gets `_3`, the JS row stays `_sjs1_3`); a rename to a platform-neutral prefix only with a 3.0 |
| Q-FX3 [D] | Minimum JavaFX | 25, as Scala EE UI (`TextFlow` layout info API) |
| Q-FX4 [D] | Package of the neutral input module | keep `ember.editor.browser` for the moved files in 2.1 (source-compatible), rename in 3.0 |
| Q-FX5 [D] | Spell checking on JavaFX | not in 2.1 |
| Q-FX6 [D] | Release 2.1.0 with `FxForm`, the stopgap JavaFX form of `ember-fx-control` (XR-FX4), or wait for a JavaFX form in Scala EE UI | **with `FxForm`**, decided 2026-12-15 ("Ja, mit 2.1.0 veröffentlichen"): `FxForm` and `FxForm.FormContext` are public API of `ember-fx-control` in 2.1.0; the move to a JavaFX form of Scala EE UI (XR-FX4) is a follow-up, with `FxForm` forwarding to it or deprecated |

## Appendix A. Spike S-FX0: the headless modules on the JVM

Done in a scratch copy of `src` of the twelve modules (no change in the repository), with Scala CLI 1.19.0 and
Scala 3.9.0 on the JVM.

1. **Compile, unchanged:** core, rich-text, list, link, image, code, table, history, html, markdown. Result: 0
   errors (12 warnings, all the existing `andThen` infix warnings).
2. **Compile with json and standard-formats:** json with `JsonText` replaced by a signature stub and the dead
   `import scala.scalajs.js` removed; the 14 files of `ember-standard` that do not import `ember.editor.ui` or
   Scala EE UI. Result: 0 errors.
3. **Test:** the test sources of the ten modules with ScalaTest 3.2.19. Left out: `CoreEnvironmentSpec` (asserts
   that Node.js has no `window`, JS-only by purpose), and `CommonMarkConformanceSpec` and `MarkdownRoundTripSpec`,
   which need the `SpecFixtures` that sbt generates from `spec-0.31.2.txt` (the generator is not in a plain source
   copy). json's and standard's suites were not run (stubbed `JsonText`). Result: **44 suites, 828 tests,
   0 failed**.

## Appendix B. Sources

* JDK-8341670, public API for text layout info in `Text`/`TextFlow` (integrated for JavaFX 25):
  https://bugs.openjdk.org/browse/JDK-8341670
* JDK-8341438, `TextFlow` caret, hit-test and range shape with padding/border:
  https://bugs.openjdk.org/browse/JDK-8341438
* JavaFX 26 still ships `RichTextArea` as the incubator module `jfx.incubator.richtext`:
  https://openjfx.io/javadoc/26/jfx.incubator.richtext/module-summary.html

## Appendix C. FX0: evidence (2026-12-15)

Done on `master` in local commits `5f16b78` (cross-build, `JsonText`, core spec split) and `da2703d`
(`ember-standard-formats`), with this plan and the READMEs in the commit after them. Version `2.1.0-SNAPSHOT`.

**Build.** core, rich-text, list, link, image, code, table, history, html, markdown, json and the new
standard-formats are `projectMatrix` modules. The Scala.js row keeps the sbt ID and the artifact
(`scalajs-ember-core`, `_sjs1_3`); the JVM row is `scalajs-ember-coreJVM` and publishes `scalajs-ember-core_3`
(Q-FX2). The browser-only modules stay Scala.js projects on the Scala.js rows. Platform sources live in
`src/{main,test}/scala-js` and `scala-jvm`. The CommonMark fixtures' generator runs for both rows. Aliases
`testJVM` and `publishLocalJVM`.

**json.** `JsonText` reads through `JsonTextPlatform`: `js.JSON.parse` on Scala.js (the 2.0 code, unchanged), a
strict iterative parser on the JVM with the same semantics: the last of duplicate keys wins at the first key's
position, keys that are array indices come first in ascending order (as `js.JSON.parse` orders them), `__proto__`
is an ordinary key, a syntax error wins over a limit, and limits are reported in the same order. Numbers that are
not whole numbers up to 2^53 are written in JavaScript's form on both (shortest round-trip digits, `1e+21`,
`5e-324`). The text of a `MalformedJson` is the platform's own. The dead `import scala.scalajs.js` in
`JsonValue.scala` is gone.

**standard-formats.** The 14 files of `ember-standard` that know no view moved unchanged but for two unused
`import ember.editor.ui.*` lines (`Identity`, `StandardMarkTags`), with five suites (`HtmlImportSpec`,
`HtmlSecuritySpec`, `MarkdownDocumentSpec`, `ReviewFormatProbeSpec`, `StandardJsonRoundTripSpec`).

**Tests** (`sbt --server "Test/testOnly *"`, in a fresh clone of the commits; before: master `2173893` in a fresh
clone):

| Row | Suites | Tests | Failed |
| --- | --- | --- | --- |
| Scala.js, before (2.0) | 79 | 1426 | 0 |
| Scala.js, after | 81 | 1444 | 0 |
| JVM, after (12 modules) | 56 | 1068 | 0 |

Every one of the 1426 test names of before passes after. The Scala.js row has 18 more tests (`JsonTextSpec`, which
runs on both rows) and two more suites (`JsonTextSpec`, and `CoreConventionSpec`: the platform-neutral half of
`CoreEnvironmentSpec`, whose Node.js half stays Scala.js-only in `src/test/scala-js`). The JVM row adds
`JsonTextJvmSpec` (a million levels of nesting without a stack overflow, exact error messages, 200,000 random
doubles). S-FX0 had run 44 suites and 828 tests on the JVM; the rest are json's, standard-formats', and the
CommonMark conformance and round-trip suites, which need the generated fixtures. The fresh clone (checked out with
`core.autocrlf=false`, as CI sees the files) ran `clean` first and reported all 137 suites run, none from sbt's
cache; `scalafmtCheckAll` passes there, and `5f16b78` alone passes `Test/compile`.

**Browser.** `scalajs-ember-integration/fullLinkJS` (and the three profiles and `editorMetadata`, as in CI), then
`npm run verify` with `EMBER_FIREFOX_CHANNEL=moz-firefox`: server import without browser globals in order, **939
passed** in Chromium, Firefox and WebKit, 0 failed, the same as before. (One earlier run had a single
`net::ERR_NO_BUFFER_SPACE` in `page.goto` in Chromium, a Windows socket error; the test passed in the other two
browsers of that run and in the runs after it.) `npm ci` was not run: `node_modules` matched the lock file.

**API.** TASTy-MiMa 1.4.1 (with tasty-query 1.10.0, as Scala EE's `project/TastyMima.scala`), run from a scratch
build: the `2.1.0-SNAPSHOT` Scala.js artifacts of all 20 modules published in 2.0.0 against `2.0.0` from Maven
Central: **0 problems**. `ember-standard` was compared against `standard` and `standard-formats` merged, since its
users get both; the same check against `standard` alone reports exactly the 14 moved objects, which shows the check
sees a move. The POMs of the Scala.js artifacts name the same dependencies as in 2.0.0, plus
`standard-formats` in `standard`'s.

**Boundaries.** `boundaryCheck` runs on both rows. Probe files (removed again) showed that a `javafx` import fails
both rows and a `scala.scalajs` import in `src/main/scala-jvm` fails the JVM row. `editorMetadata` and
`tools/verify-editor-boundaries.mjs`: 39 projects, no cycles, no forbidden edges or imports.

**publishLocal.** 12 `_3` and 21 `_sjs1_3` artifacts at `2.1.0-SNAPSHOT` in the local Ivy repository.

**Found on the way, for later phases.**

* (Done in FX2a, appendix D.) The HTML semantics of the standard nodes (`ParagraphSupport.semantics` and the other `*Support.semantics`) and
  the table formats (`TableSupport.json`, `.markdownRules`, `.htmlImport`) sit in the seven view objects of
  `ember-standard`, so they are not on the JVM yet. Without `TableSupport.json` the JVM cannot decode a document
  with a table, and FX4's HTML clipboard needs the semantics. Proposal for FX2 or FX3: additive objects in
  `standard-formats` (for example `TableFormats`, `ParagraphSemantics`) that the `*Support` objects forward to,
  checked with TASTy-MiMa like FX0.
* Every module README ended with a stray `</content>` line; removed.

## Appendix D. FX2a: formats on the JVM, evidence (2026-12-15)

Done on `master` in one local commit after `9e6c93f` (see the commit list in the report). The finding of appendix
C: the semantic HTML of the standard nodes and the table formats sat in the JS-only `*Support` objects of
`ember-standard`.

**Change.** New objects in `ember-standard-formats` (Scala.js and JVM): `ParagraphSemantics`, `RichTextSemantics`,
`ListSemantics`, `LinkSemantics`, `CodeSemantics`, `ImageSemantics` (every member of the `*Support` objects but
`views`) and `TableFormats` (semantic HTML, JSON codecs, GFM Markdown rule, HTML import rules of tables). The seven
`*Support` objects keep every 2.0 member with its type and forward it to the same instance; they add only `views`.
`standard-formats` now depends on `ember-table`, as `ember-standard` always did.

**Two old HTML import gaps, fixed.** The JVM round trip (Markdown → document → HTML from the semantics → HTML import
→ Markdown) found two places where Ember's own HTML did not come back as it went out. Both are 2.0 behaviour on
Scala.js too:

* A code block's language: `CodeSemantics` writes `<pre class="language-x"><code>`, the import read the class only
  from the inner `<code>`. It now reads the `<pre>` first, then the `<code>`.
* A table's column alignment: the import put `align` on the cells but not on the table, and the table is where the
  column facts live; `TableNormalization` copies the table's alignments onto the cells as soon as the table enters a
  session, so a pasted table lost its alignment there and in its Markdown. The import now takes each column's
  alignment from the first cell in it that has one. A table without any `align` imports as before.

**Tests** (`sbt --server "Test/testOnly *"`):

| Row | Suites | Tests | Failed |
| --- | --- | --- | --- |
| Scala.js, after FX0 | 81 | 1444 | 0 |
| Scala.js, after FX2a | 83 | 1454 | 0 |
| JVM, after FX0 | 56 | 1068 | 0 |
| JVM, after FX2a | 57 | 1084 | 0 |

`TableFormatsSpec` (both rows, 15 tests): the nine JSON, Markdown and HTML import tests of `TableFormatSpec`, its
bundle test on the new objects (`TableFormatSpec` keeps the two view tests and the bundle test on the `*Support`
objects), and five new ones: the table's semantic HTML, semantics for
every standard node type, a document of every standard node type keeping its Markdown through semantic HTML and the
HTML import, a table round trip through JSON, Markdown and HTML, and a pasted table keeping its column alignment in a
session. `HtmlImportSpec` has one more test (the language on `<pre>`, both rows). `FormatForwardingSpec` (Scala.js,
3 tests) checks that every forwarded member is the same instance and that the views cover the same node types.

**API.** TASTy-MiMa as in appendix C, the 20 Scala.js modules of 2.0.0 against the new `2.1.0-SNAPSHOT`: 0 problems.

**Browser.** The full suite as in appendix C: server import without browser globals in order, **939 passed** in
Chromium, Firefox and WebKit, 0 failed.

## Appendix E. FX2: ember-input, evidence (2026-12-15)

Done on `master` in one local commit after FX2a. A new cross module `ember-input` (sbt IDs `scalajs-ember-input` and
`scalajs-ember-inputJVM`, artifacts `scalajs-ember-input_sjs1_3` and `_3`) holds the part of `ember-browser` that
needs no browser, in the same package `ember.editor.browser` (Q-FX4). `ember-browser` depends on it, so its POM
gains `scalajs-ember-input`; code written against 2.0 compiles unchanged. `ember-input` depends on `ember-core`
alone (`ember-rich-text` in test scope, for a document to compose in, as `ember-table` borrows `ember-history`).

**The list, verified.** Section 2.1 counted 26 neutral files from their imports. The check here was stricter: for
each of the 65 files, the code without comments and imports was searched for `dom.`, `js.` and the view types, and
then every file was dropped that refers to a file which is not neutral, until nothing changed. 45 files compile
without the DOM, the browser scope and the view. Of those, 29 moved: the ones whose subject is input on any
surface.

| Moved (29) | |
| --- | --- |
| Intents | `InputIntent`, `Direction`, `Granularity`, `HistoryDirection`, `NativeFormat`, `TransferKind`, `IntentOutcome` |
| Bindings | `InputBinding`, `InputBindings` |
| Composition | `CompositionSession`, `CompositionRegion`, `ProtectedRegion`, `CompositionGate`, `CompositionBusy`, `BusyPolicy`, `CompositionEvent` |
| Deferred intents | `DeferredIntent`, `DeferredIntentQueue`, `DeferralReason` |
| Exactly once | `InputOperationLog`, `InputOperationToken` |
| Rules of §22 | `EditorMode`, `TabPolicy`, `TabRule`, `FocusIntent`, `FocusPolicy`, `WriteIntent`, `SelectionBookmark`, `ControllerState` |

Kept in `ember-browser` although their code is pure (16), because their subject is the DOM: the `inputType` table
(`BeforeInputAdapter`), `TextSelectionDirection` (the DOM's `selectionDirection` strings), `MutationSummary`,
`NativeImport`, the selection port's results and problems (`SelectionReading`, `SelectionWrite`, `SkipReason`,
`SelectionCapability`, `SelectionWriteGate`, `PositionProblem`, `RestoreOutcome`), hydration and repair
(`HydrationProblem`, `HydrationMismatch`, `RecoveryOutcome`, `ActivationState`) and `InputOutcome` (which carries
`preventsDefault`). Kept because they refer to the DOM half: `CompositionHolder` (the controller),
`EditorActivation` (`HydrationSnapshot`), and the shortcut types `KeyBinding`, `KeyboardBindings`, `KeyboardRule`,
which use `Shortcut`.

The only change inside the moved files: 28 unused imports removed (`org.scalajs.dom`, `scala.scalajs.js`,
`ember.editor.ui.DocumentView`, `ember.editor.html.HtmlSupport`, in 9 files) and the 9 blank lines between them.

**Found, for FX4.**

* `Shortcut` is neutral except for `Shortcut.of(event: dom.KeyboardEvent)`. Moving it would take `of` out of the
  companion, which changes the 2.0 API, so the four shortcut types stay. A JavaFX key table needs its own reader
  anyway (`KeyEvent`), and can build `Shortcut` values once a neutral twin exists; that is an additive change for
  FX4 if the FX surface wants to share the shortcut tables.
* `ember-browser-support`'s per-feature bindings (`RichTextBindings`, `ListBindings`, ...) mix intent bindings, which
  are neutral now, with shortcut tables and, in two files, `SelectionPort` and `DomNodes`. For the FX surface to
  share the feature bindings, FX4 can split it as FX2a split `ember-standard`: the intent bindings into a cross
  module, the `*Bindings` objects forwarding to them. Additive, no API change.

**Tests** (`sbt --server "Test/testOnly *"`):

| Row | Suites | Tests | Failed |
| --- | --- | --- | --- |
| Scala.js, after FX2a | 83 | 1454 | 0 |
| Scala.js, after FX2 | 86 | 1455 | 0 |
| JVM, after FX2a | 57 | 1084 | 0 |
| JVM, after FX2 | 60 | 1128 | 0 |

`ember-input` has three suites with 44 tests on each row: `CompositionSpec` (moved, 21 tests), `InputRulesSpec` (11,
from `InputPipelineSpec`: intents, operation log, Tab, bindings) and `RestorePolicySpec` (12, from
`SelectionPolicySpec`: focus and bookmarks). `ember-browser` keeps `HydrationBoundarySpec` (17), `InputPipelineSpec`
(17), `SelectionPolicySpec` (11) and the new `RecoverySpec` (the two repair tests of `CompositionSpec`). The one test
more on Scala.js is a split: "let an editor without a feature simply not answer" asked both the intent and the
keyboard bindings; the keyboard half is its own test in `InputPipelineSpec` now.

**API.** TASTy-MiMa as in appendix C: the 20 Scala.js modules of 2.0.0 against `2.1.0-SNAPSHOT`, 0 problems;
`ember-browser` is compared against the new `browser` and `input` jars merged into one entry. Negative control
(`browser` without `input`): 106 problems, the moved classes missing.

**Boundary lint.** `editorMetadata` and `tools/verify-editor-boundaries.mjs`: 41 projects (39 + the two rows of
`ember-input`), no cycles, no forbidden dependencies or imports, publish graph valid. `ember-input`'s own lint allows
`ember-core` (and `ember-rich-text` for its tests) and bans the DOM, JavaFX, Scala EE UI, `ui`, `forms`, `toolbar`,
`control`, `html`, `markdown` and `json`; the JVM row also bans `scala.scalajs`.

**Browser.** The full suite as in appendix C: server import without browser globals in order, **939 passed** in
Chromium, Firefox and WebKit, 0 failed.

## Appendix F. FX1: spike S-FX1, evidence (2026-12-15)

Built on `master` in one local commit after FX2. The spike is the sbt project `ember-fx-spike` (directory
`ember-fx-spike`, package `ember.fxspike`): `publish / skip`, and not aggregated by the root, so `Test/testOnly *`,
`publishLocal`, the boundary lint and the gate leave it out. It runs on the JVM rows of `ember-core`,
`ember-rich-text`, `ember-history` and `ember-input`, and on Scala EE UI 1.1.0 from Maven Central
(`scala-ee-ui-javafx-controls`, OpenJFX 25.0.5.1 with the platform's jars chosen by `os.name` in `build.sbt`, as
Scala EE UI's own build does). Scala EE UI is not changed.

**What it is.** Eight source files, about 1,500 lines with their comments, throwaway by intent.

| Part | How |
| --- | --- |
| Window | `FxRuntime.launch` with a `SpikeApp` (`AbstractCustomComponent`) composed in the DSL: `vbox { label(status); scrollPane { fitToWidth = true; vgrow = Priority.ALWAYS; EditorSurface(content) } }`. The editor is a plain JavaFX `Region`, mounted as a `NodeComponent` through `DslLayer.child`. Scala EE UI needed nothing new; XR-FX2 stays unneeded. |
| Model | `SpikeEditor`: `RichText` and `History` resolved into one session over a generated document (seeded; German words with umlauts; one to four runs per paragraph, some strong or emphasised). `InputBindings` over `ember-input`'s `InputIntent`, answered by the same commands as `RichTextBindings` and `HistoryBindings`. |
| View | `ParagraphView`: one `TextFlow` per paragraph, one `Text` per run; marks become fonts (bold, italic, monospace for inline code), underline and strike. A commit's `ChangeSet` (changed nodes and touched ancestors) names the blocks to look at; a block renders again only if its node instances differ by reference, which Ember's shared unchanged nodes make exact. A changed block list patches the `VBox` between the common prefix and suffix. |
| Caret, selection | Two `Path`s in an unmanaged `Group` over the flows, drawn from the session's selection after every layout pass with `getCaretShape` and `getRangeShape`; the mouse finds the flow by a binary search over the flows' positions and the index with `getHitInfo`. |
| Movement | Left and right by grapheme (`UnicodeTextBoundaries`), across paragraphs. Up, down, Home and End by visual line from JavaFX 25's `TextFlow.getLayoutInfo().getTextLines(false)`, with a sticky column; the end of a wrapped line keeps the caret on that line, as the browser's affinity does. Ctrl+Home/End, Page Up/Down. Shift extends; mouse press, drag and Shift+click select. |
| Keys | `KEY_TYPED` becomes `InsertText` (control characters and Ctrl or Alt alone are shortcuts, AltGr, which Windows reports as Ctrl+Alt, types); `KEY_PRESSED`: Backspace, Delete, Enter, Ctrl+B, Ctrl+I, Ctrl+Z, Ctrl+Y and Ctrl+Shift+Z, Ctrl+A. |
| Input methods | `InputMethodRequests` and `onInputMethodTextChanged` on the editor's node. `getTextLocation` gives the screen point under the caret, where the candidate window should open. The composed text is drawn inline, underlined, inside the run at the caret, and is not in the document; the committed text goes through `InputIntent.InsertText`. A composition opens a `CompositionSession` of `ember-input` and a history group (`beginGroup`/`endGroup`), so it is one undo step; a selection is deleted first, as typing would. |
| Viewport cull | On by default (`--no-cull` turns it off): only the flows within one screen above and below the viewport are visible. The band comes from where the scroll pane has put the editor in the scene, looked at before every layout pulse, not from `vvalue` (F-FX1-8). Layout still covers every flow. |
| Bench | `--bench` fires real JavaFX events at the node (`KeyEvent`, `InputMethodEvent`, `ScrollEvent`, `MouseEvent`, the scroll pane's `vvalue`), one per pulse: the next goes out when the probe has the sample of the one before. It checks five results in the document, then the viewport after scrolling, prints a table and closes the window. |
| Viewport check | `--check` runs only the viewport part: it scrolls by the scroll bar's value (top, 0.4 %, 10 %, 37 %, 80 %, bottom, middle) and by three wheel steps down and one up, clicks and types after scrolling, and each time checks that the flows under the viewport are visible and laid out, that the editor is as tall as its paragraphs, and that the viewport shows text: dark pixels on the screen and in a snapshot of the scene. 15 checks. |

**Start it.** One command in the repository's root:

```
sbt --server "ember-fx-spike/run"
```

It opens a window with 1,000 paragraphs. Arguments go inside the quotes: `--paragraphs 10000`, `--no-cull`,
`--check` for the viewport check, and for the measurement `--bench --out target/s-fx1.txt` (`--pulse-log` adds
JavaFX's per-frame log on standard error). The status line above the text shows the last action's cost, the frame
interval (none for the first layout, which has no frame before it) and a running composition.
`sbt --server "ember-fx-spike/test"` runs the six tests that need no display (options, where a composition is drawn,
the report's percentiles, intents through the session, a composition as one undo step) and `ViewportSpec`, which
opens a window for each of three runs of the `--check` script (1,000 paragraphs with and without the cull, 10,000
with it) and needs every check to pass. JavaFX 25 has no headless platform, so without a display that test is
cancelled; the spike's tests run in a forked JVM, so the toolkit never starts inside the sbt server.

**What Patrick should try by hand.** An input method needs a person at the keyboard; the bench only simulates one.
His first try (07:36) found the editor white after any scroll with the wheel or the scroll bar; fixed (F-FX1-8), so
scrolling comes first this time, at 1,000 and at 10,000 paragraphs.

1. **Typing.** Click into a paragraph and type a sentence with ä, ö, ü and ß; AltGr+Q gives @, AltGr+E gives €.
   Shift+arrows select, Ctrl+B and Ctrl+I format the selection, Ctrl+Z and Ctrl+Y undo and redo.
2. **German dead keys.** ´ then e gives é; \` then a gives à; ^ then o gives ô; ´ then Space gives ´; ´ then n gives
   ´n. Expected: each character appears once, at the caret, with no stray accent and no doubled letter.
3. **Japanese IME.** Add Japanese in Windows (Settings, Time & language, Language & region, Add a language), switch
   with Win+Space, Hiragana mode. Type `kanji`: かんじ appears underlined at the caret. Space opens the candidate
   window: it should open right under the caret line, not at the window's corner. Choose 漢字 and press Enter: 漢字
   is in the text, the underline is gone, and **the Enter must not also split the paragraph**. Ctrl+Z takes 漢字
   back in one step. Type again and press Esc: nothing is inserted.
4. **Chinese IME** (Microsoft Pinyin): `zhongguo`, then Space or 1, gives 中国.
5. **Composition over a selection.** Select a word, then start composing: the word goes first.
6. **Mouse.** Click, drag across paragraphs, Shift+click; click right of a wrapped line's end: the caret stays at the
   end of that line.
7. **Lines.** Up and down across wrapped lines and paragraph borders keep the column; Home and End go to the visual
   line's start and end; Ctrl+Home and Ctrl+End to the document's.
8. **Long documents.** `--paragraphs 10000`: scroll with the wheel and the scroll bar, type in the middle; then the
   same with `--no-cull` to see why the cull is there.

What to report: anything off, above all the candidate window's position, a lost or doubled composition, a stray
dead-key accent, an Enter that commits and splits, and a caret that drifts from where the text goes.

**Not in the spike** (FX3 and FX4 work): clipboard, drag and drop, double-click word selection, Tab, accessibility,
blocks other than paragraphs, reconversion (`getSelectedText` and `cancelLatestCommittedText` are stubs,
`getLocationOffset` answers 0), and clause highlighting (the whole composition is underlined alike).

**Measured.** i7-14700KF pinned to the P-cores (affinity 0xFFFF, 16 logical processors), GeForce GTX 980, one
1920×1080 display at 60 Hz, Windows 11, Oracle GraalVM 25.0.4.1, OpenJFX 25.0.5.1 on Direct3D with vsync. Started
straight on `java` with the project's class path, `LOADRUN.lock` held from 08:02 to 08:07 (local time), after the
fix of F-FX1-8. Per action: *model* is the
event to Ember's commit (command, transforms, history), *view* the commit to the patched flows, *layout* JavaFX's CSS
and layout pass, *to layout* the event to the end of that pass, which includes the wait for the next 60 Hz pulse
(0 to 16.7 ms, about 8 on average). JavaFX has no public hook for "frame presented"; the render thread's work shows in
the *frame interval*, since a pulse waits until the previous frame is painted and presented. Milliseconds, median
(p95 where given); every column is one bench run of 1,229 measured actions after a warm-up: 400 keystrokes, 60
splits and 60 joins, 20 bold toggles, 41 undos and 40 redos, 10 compositions of six steps and a commit, 200 lines
down, 301 scroll steps, 30 jumps and 7 caret placements, then the 15 viewport checks.

| | 1,000, cull | 1,000, no cull | 10,000, cull | 10,000, no cull |
| --- | --- | --- | --- | --- |
| typing: model / view / layout | 0.52 / 0.20 / 1.54 | 0.32 / 0.11 / 0.73 | 0.32 / 0.10 / 7.95 | 0.34 / 0.11 / 9.10 |
| typing: to layout | 9.4 (16.5) | 8.8 (15.7) | 12.9 (15.8) | 16.0 (24.0) |
| split (Enter): to layout | 8.9 (15.6) | 8.6 (15.3) | 15.2 (17.8) | 23.3 (31.3) |
| join (Backspace): model; to layout | 1.1; 8.8 (16.7) | 1.0; 8.8 (15.7) | 5.5; 19.1 (21.4) | 5.4; 24.4 (29.3) |
| bold over 5 characters: model; to layout | 1.3; 7.1 (12.8) | 1.1; 10.4 (15.4) | 8.0; 17.5 (20.2) | 7.9; 19.4 (25.9) |
| undo: model; to layout | 1.5; 10.7 (15.7) | 1.3; 10.6 (15.7) | 11.8; 29.2 (38.0) | 10.6; 28.9 (43.6) |
| composition step: to layout | 9.4 (16.3) | 8.4 (15.5) | 12.7 (15.5) | 19.5 (25.6) |
| caret one line down: to layout | 8.7 (16.0) | 8.7 (15.5) | 11.5 (14.5) | 11.3 (19.0) |
| frame interval while typing | 16.0 (18.2) | 16.0 (17.0) | 16.1 (19.0) | 111.9 (113.5) |
| frame interval while scrolling | 16.0 (17.6) | 16.0 (16.9) | 16.0 (17.1) | 112.0 (112.6) |
| startup: model, views, `main` to first layout | 89 ms, 93 ms, 1.40 s | 89 ms, 85 ms, 1.41 s | 311 ms, 233 ms, 2.11 s | 303 ms, 230 ms, 2.12 s |
| heap after GC; scene nodes under the editor | 28 MiB; 3,501 | 28 MiB; 3,501 | 159 MiB; 34,915 | 159 MiB; 34,915 |

All checks passed in every run: typed text reaches the document; 60 splits and joins leave the paragraph count;
40 undos and 40 redos come back to the same text; ten compositions (k, か, かn, かん, かんj, かんじ, committed as 漢字)
reach the document; one undo takes exactly one composition back; and the 15 viewport checks.

Against the first table (07:15, before the fix) every median moved by less than 2.5 ms, up or down, within the noise
of the 60 Hz wait, since the bench typed before it scrolled and so had the right height from its first keystroke on;
layout itself got a little faster (typing at 10,000: 8.9 to 8.0 ms with the cull, 10.3 to 9.1 without). Startup at 10,000 paragraphs
dropped from 2.76 to 2.11 s and the heap from 171 to 159 MiB, since the first layout no longer wraps every paragraph
at width 0. A run in between (07:50 to 07:55) measured the first fix, which F-FX1-8 explains.

The first table's runs were made from 07:15 on. The runs before it (07:03 to 07:12) saw every frame's present take
30 ms, so frames came at 32 ms at best even with 50 paragraphs; a display or GPU power state, it seems, since nothing
else changed. Their pulse logs still show the render thread's share: painting took 3 ms a frame with 50 paragraphs
(179 nodes drawn), 18 ms with 1,000 (3,506) and 2 ms with 10,000 and the cull (157 drawn, 10,118 visited), whatever
the size of the dirty region.

**Findings.**

* **F-FX1-1, the surface carries editing.** F1 does typing, deletion, splitting and joining, marks, undo and redo,
  movement by visual line, mouse selection and (simulated) composition over Ember's session, with Ember's model and
  the view in about 1 ms per keystroke at 1,000 paragraphs. The mechanics support Q-FX1's F1; the input methods and
  dead keys wait for Patrick's hand test above.
* **F-FX1-2, Prism draws every visible node on every frame.** With all 34,915 nodes visible, 10,000 paragraphs give
  112 ms frames (9 per second) while typing and scrolling; hiding the flows outside the viewport gives 16 ms. FX3
  takes the cull from the start: about 30 lines, no new structure.
* **F-FX1-3, layout is linear in the blocks.** The `VBox` asks every flow for its height on each pass: 0.7 to 1.9 ms
  at 1,000 paragraphs, 8 to 16 ms at 10,000. With the cull, typing at 10,000 still fits a frame (12.9 ms, p95 15.8), a
  split or join takes one or two. A real virtual flow (only the flows near the viewport in the scene, estimated
  heights for the rest) is the step beyond; it stays under "later" (section 5) until a document or a slower machine
  needs it.
* **F-FX1-4, three model paths in Ember are linear in the document** (flight recording of the 10,000 run; the
  browser pays the same): undo and redo diff the whole document (`Transaction.restore` → `DocumentDiff.between`,
  11 to 13 ms); Backspace at a paragraph's start collects every run of the document to find the previous one
  (`TextEditing.previousRun` → `runsOf`, 5.5 ms); a mark over a range orders all runs of the document
  (`RangeFormatting.runOrder`, 8 ms). At 1,000 paragraphs each is 1 to 2 ms. Candidates for a later 2.x, not
  needed for FX3: let history hand the change set to `restore`, find the previous run through siblings and parents,
  bound the run order to the range's blocks. Not changed here.
* **F-FX1-5, JavaFX 25 fixes the inset problem in new methods.** `caretShape`, `rangeShape` and `hitTest` are
  deprecated in JavaFX 25 for `getCaretShape`, `getRangeShape` and `getHitInfo`, which count the flow's padding and
  border (JDK-8341438). Checked on 25.0.5.1 with a padding of 20: the old `caretShape(5)` starts at (27.6, 0) and
  `hitTest` answers 12, the new ones (47.6, 20) and 5, as they should. FX3 uses the new methods; the risk in section 6
  is closed.
* **F-FX1-6, visual lines are public.** `getLayoutInfo().getTextLines(false)` gives each line's start, end and
  bounds, so Home, End, up and down need no probing with hit tests.
* **F-FX1-7, the editor fits Scala EE UI as it is.** A `NodeComponent` around the editor's own node, and the input
  method handlers set on that node: nothing in Scala EE UI 1.1 had to change.
* **F-FX1-8, the scroll pane's height trap: the white editor of the first hand test.** Patrick scrolled with the
  wheel and with the scroll bar and saw the editor empty and white. Three things together:
  1. The scroll pane asks the editor for `prefHeight(-1)` before the first layout, while the editor's width is
     still 0. The paragraphs wrapped one character per line: 5.9 million instead of 56,000 pixels at 1,000
     paragraphs.
  2. JavaFX keeps a `prefHeight(-1)` answer until the node itself requests layout, and being resized to its real
     width does not ask again. So the editor kept that height until the first keystroke.
  3. The cull computed the visible band as `vvalue × (height − viewport)`. At any position but the top it showed
     paragraphs far below the viewport and hid the ones in it.

  The bench missed it: it typed before it scrolled, and it counted visible flows instead of looking at pixels.

  Fixed in three parts:
  * No wrapping at width 0, only an estimate.
  * A new width asks the scroll pane again, after the layout pass. JavaFX drops a layout request from a child while
    its parent lays out (`performingLayout`), and the parent is laying out exactly when it hands down the width.
  * The cull takes the band from where the scroll pane has put the editor in the scene, looked at before every
    layout pulse.

  A first fix with a horizontal content bias showed the right picture but was slow. With a bias, the scroll pane asks
  for the height at two widths per layout, with and without its scroll bar, and every paragraph wraps twice: 31
  instead of 8 ms of layout per keystroke at 10,000 paragraphs, 28 frames a second while typing. An always-visible
  scroll bar does not help, because the skin measures at the full width first in any case.

  FX3 takes all three: no content bias, the re-ask after the pass, and the band from the scene. `--check` and
  `ViewportSpec` look at the pixels after scrolling by the bar and by the wheel, and after a click and typing. Run on
  the old geometry they fail in all three configurations: no text in the snapshot with the cull, the wrong height
  without it, and a click 16,000 pixels off.

## Appendix G. FX3: the view, evidence (2026-12-15)

**What was built.**

* **`ember-view`** (new, JS + JVM, package `ember.editor.view`): `KeyedProjection[V, G]` over a
  `ProjectionBackend[V, G]`. It is `DocumentProjection`'s algorithm without the surface, in its order: containers
  that appear, transfers of moved views, text splices, reordered child lists, updates (in place or a replacement),
  removals, then `applied` with every touched node. A backend may own a view's subtree (`ownsSubtree`); the engine
  then keeps nothing below it and calls `refreshSubtree` once per commit that touches it. With XT-WL2: `mount` at a
  node and `refresh(nodes)` (section 4.1).
* **`ember-ui`**: `DocumentProjection` is the browser backend of the engine (components, `KeyedChildren` groups,
  splices on `TextRunElement`, caret placeholders in `applied`). Public and `private[ui]` signatures unchanged.
* **`ember-fx`** (new, JVM): `FxDocumentView` (scroll pane, content region, overlay), `FxTextBlock` (one
  `TextFlow` for a block's whole inline subtree), `FxBlocks`, `FxPaneView`, `FxLeafView`, `FxKeyedChildren`,
  `FxViewSupport` with its view traits, `FxTheme` and `FxTextStyle`, `FxImages`, `FxPositionMap` with
  `FxLocation` and `FxTextFragment`, `FxViewportCull` with `FxBlockCull`, the accessibility attributes, and
  `FxEditorComponent` for Scala EE UI's DSL.
* **`ember-fx-standard`** (new, JVM): views of paragraph, heading, quote, break, thematic break, list and item,
  link, image, code block, table, row, cell, the cell selection and the standard marks; `FxStandardViews.support`.
* **`ember-fx-testkit`** (new, not published): a copy of Scala EE UI 1.1.0's `FxTestRuntime` (XR-FX1).

**Decisions inside FX3** (clear choices, made without a question):

* **A text block owns its inline subtree.** A `TextFlow` lays out a flat list of children; a link around two runs
  cannot be a node between them. So a block draws its runs, inline elements and atoms itself: one `Text` per run,
  kept while the run lives and written only when its text or style changed; a link is a style of its runs; a line
  break is a `"\n"` `Text`, an image one node, each one model index wide. A keystroke writes one `Text`'s text and
  nothing else (`FxProjectionSpec`: one write, no change to the flow's children, the neighbour not rendered).
* **No CSS.** `FxTheme` holds fonts, colours and spacing; `FxTextStyle` writes font, fill, underline and
  strikethrough directly, only where they differ, with fonts cached per style. It spares a CSS pass over thousands
  of `Text`s; not measured against a CSS variant.
* **Empty lines.** An empty block, or one that ends in a line break, gets a zero-width placeholder `Text`, so the
  flow has a line box for the caret.
* **Input method text inline.** A running composition is drawn into the flow (`FxComposition`) and is not in the
  model; the block maps model indices to the flow's characters around it. FX4 drives it.
* **Overlay.** One `Path` each for highlights (node and cell selections), the selection and the caret, in the
  content's coordinates; a range is drawn only for the blocks near the viewport. The caret blinks (an option) and
  is hidden without focus unless `caretWhenUnfocused`.
* **Tables.** Columns of equal width, as a word processor's new table; rows as tall as their tallest cell; header
  cells shaded. The model has no column widths.
* **Images** load in the background; the alternative text stands until the picture is there, and stays if it
  fails.

**Acceptance: Ember's projection cases on the FX thread.** `projection.spec.mjs` has 13 cases; `FxProjectionSpec`
runs the 12 that apply to JavaFX: semantic structure (one `TextFlow` per paragraph, no view per run), model and view
in step, the same `Text` kept on typing, one write into the text and none into the flow's children, the neighbour
untouched, no write for an equal value, a move that keeps the `TextFlow`, a removed node out of the scene graph,
siblings in document order, one `Text` per run styled by its marks, the revision reported after the views show it,
nothing held after `dispose` (weak references collected). The thirteenth, "renders the same as the SSR path", has no
counterpart: there is no server render on JavaFX.

**Tests** (forked JVM, JavaFX application thread):

| Suite | Tests | What |
| --- | --- | --- |
| `KeyedProjectionSpec` (ember-view) | 12 on JS, 12 on JVM | the engine with a backend of plain objects: build order, splices, moves, removal, replacement, rebuild, clear, mount at a node, refresh without a change set, owned subtrees, a run moved between owners |
| `FxCoreSpec` (ember-fx) | 4 | text styles write only differences and share fonts; keyed placement of a flow's children; the block cull; model and flow indices around a composition |
| `FxProjectionSpec` (ember-fx-standard) | 12 | the projection cases above |
| `FxStandardViewsSpec` | 12 | each standard view; a paragraph that becomes a heading or changes level keeps its flow, one that becomes a code block does not; list numbering after an insert and a kind change; link style and indices; images loaded, missing, loading and failing (with a forced collection); line break; quote and rule; table geometry and the cell selection's highlight |
| `FxGeometrySpec` | 11 | position map round trips, including points between blocks and in nested containers; hit tests under the caret; caret and range overlay; an empty block's caret height; a trailing line break; an inline composition moves the caret; the accessibility attributes; the cull at five scroll positions of 2,000 paragraphs, with the content exactly as tall as its blocks (F-FX1-8); revealing the caret; no cull when switched off |
| `FxEditorComponentSpec` | 1 | mounted by Scala EE UI's DSL in a stage, follows its session, disposed and collected with its parent |

`FxSnapshot` (`Test/runMain ember.editor.fxstandard.FxSnapshot <png>`) writes a picture of a document with every
standard node, a selection and the caret. Looked at: headings, marks, the link, the image's alternative text, the
quote's rule, numbered and nested lists, the code block with its language, the rule, the table with its header row
and a wrapping cell, all as intended.

**Gate.**

* TASTy-MiMa against 2.0.0, JS rows: all 20 modules compatible, `ui` included (with `scalajs-ember-view` on the new
  class path); the negative control `browser-alone` fails with 106 problems, as it should.
* Boundary lint: `editorMetadata` and `tools/verify-editor-boundaries.mjs`, 46 projects, no cycles, no forbidden
  edges, modules or imports. The cross modules (`ember-view` included) ban `org.scalajs` and `javafx`.
* Gate on `151c073` in a fresh clone with `core.autocrlf=false`, on the E-cores: `clean "Test/testOnly *"
  editorMetadata`, 2,647 tests in 36 test runs on both rows (the four FX suites with 36, `ember-fx` with 4,
  `ember-view` with 12 per row; sbt's summary `passed: total 152`), none failed or cancelled, exit 0;
  `tools/verify-editor-boundaries.mjs` exit 0; `scalafmtCheckAll` exit 0.
* Browser suite on the same clone: 939 passed in 3.1 min, the count of 2.0.0.

**Found on the way.**

* **F-FX3-1, a weak listener and a constructor-only `private val`.** `FxLoadingImage` kept its listener in a
  `private val` used only in the constructor and gave JavaFX a `WeakInvalidationListener` to it. Scala 3 compiles
  such a val to a local (`javap` showed no field), so only the weak reference held the listener, and a collection
  took it: the picture never replaced the alternative text. The test passed alone and failed next to the suites
  that force collections. Fixed by a field that is read after the constructor; the test now forces a collection.
  Rule for FX4: a listener handed over weakly is held in a real field.
* **F-FX3-2, background images show nothing on their own.** An `ImageView` of an image that is loading, or failed,
  is empty and zero wide. Hence the alternative text until the picture is there.
* **F-FX3-3, a module ban that never matched.** The FX modules' list banned `org.scala-js:`, but the lint compares
  artifact names; replaced by `scalajs-library` (next to `_sjs1` and `scalajs-dom`).
* **F-FX3-4, inline code has no background on JavaFX.** A `Text` has no background, and one per run would need an
  overlay like the selection's. FX3 draws inline code monospace in the code colour; a background is a later item.

**Not in FX3:** input of any kind (FX4: keyboard, mouse, input methods, clipboard, drag and drop; the caret's
line-end affinity `caretAtLineEnd` is set by input), a virtual flow (section 5, "later"), a screen-reader test
(FX4), inline code backgrounds.

## Appendix H. FX4: input, evidence (2026-12-15)

**What was built.**

* **`ember-input`** (additive): `KeyChord` (key as the DOM spells it, primary, shift, alt; `normalise`,
  `isShortcutCandidate`), `ChordBinding`, `ChordBindings` (ordered, first answer wins, `resolveAll`). XT-WL3.
* **`ember-browser`** (additive): `Shortcut.chord`, `Shortcut.fromChord`, `KeyboardBindings.fromChords`.
* **`ember-input-support`** (new, JS + JVM, package `ember.editor.inputsupport`): the tables of
  `ember-browser-support` keyed by chords (`RichTextInput`, `HistoryInput`, `ListInput`, `CodeInput`, `LinkInput`,
  `TableInput`, `StandardInput`), `HistoryInput.compositionGroups`, `CaretMotion` over `CaretGeometry` (XT-WL6), and
  `SelectionShape` with `TableInput.cells`: the browser's `TableSelectionView` rule (a range across two cells of one
  table is a cell rectangle, and back) without the DOM.
* **`ember-browser-support`**: every value forwards to those tables (`RichTextBindings.keyboard` is
  `KeyboardBindings.fromChords(RichTextInput.keys)`, and so on); names, types and behaviour unchanged. The reasons
  that stood in its comments moved with the tables.
* **`ember-clipboard-core`** (new, JS + JVM): the 15 files of `ember-clipboard` that need neither the DOM nor
  `ember-browser` (`git mv`, history kept), same package; `ember-clipboard` depends on it and keeps its 4 browser
  files.
* **`ember-fx-input`** (new, JVM, package `ember.editor.fxinput`): `FxEditorInput` with `FxInputOptions`,
  `FxKeyChords`, `FxCaretGeometry`, `FxClipboardPort` and `FxClipboardFormats`, `FxCompositionGate`, `FxFileDrop`,
  `FxEditableComponent` for Scala EE UI's DSL; in the test scope `FxInputDemo` for the hand test.
* **`ember-fx`** (unreleased, so free to grow): a drop caret (`showDropCaret`), `textBlockIndex`, and `editable`,
  the `EDITABLE` attribute for assistive technology (false for a view alone, the input's mode while one is attached).

**Decisions inside FX4** (clear choices, made without a question):

* **A key press runs the browser controller's order.** A key that is no shortcut candidate is left to the typed
  text; Tab without a binding leaves the editor (not consumed, so JavaFX's focus traversal takes it); Escape arms the
  Tab policy's exit; the keyboard bindings, first answer wins; then the built-ins (caret keys, Backspace, Delete,
  Enter, select all, the clipboard keys). The built-ins are what "native" is in the browser: a binding overrides them.
* **Keys spelt as the DOM spells them** (`FxKeyChords.keyName`: `Enter`, `ArrowLeft`, `z`, `8`, `]`), so the tables
  are the browser's, unchanged. The shortcut modifier is `isShortcutDown` (Ctrl; Cmd on macOS); a typed character
  with Ctrl or Alt alone is a shortcut, with Ctrl+Alt it is AltGr text.
* **History.** Typing groups by itself (`HistoryGrouping` over the commits: same node, marks, time, caret). A
  composition opens and closes a group explicitly, as the browser's `groupCompositions`, also when it is discarded.
* **Input methods.** The composition is drawn inline in its flow (FX3's `FxComposition`), not written to the model;
  the selection under it goes when it starts, in the same group; the commit is one `InsertText`. While it runs,
  `CompositionGate` refuses every other change. The browser defers some changes instead, because the browser's own
  mutations must land first; JavaFX has no native mutation, so refusing is the whole rule.
* **Focus.** The scene's focus owner decides when the editor is left, not the content's `focused` (F-FX4-2).
* **Clipboard.** Ember JSON as a `DataFormat` of its own (`application/x-ember-editor+json`), HTML, plain text.
  Paste reads by the codec's priority with fallback, so HTML from a browser or Word goes through the HTML import. A
  cut deletes only after the port took the data (`PendingCut`).
* **Drag and drop.** Inside the editor COPY_OR_MOVE, elsewhere COPY only; the source is never deleted for another
  target, and a source changed during the drag is not moved (`FragmentMove`'s revision check). Files go to
  `FxInputOptions.files`, else the drop is refused.

**Acceptance: the browser suite's intent cases on the FX thread.** 61 tests in `ember-fx-input`:

| Browser spec (cases) | FX suite (tests) | Mirrored | Not mirrored, and why |
| --- | --- | --- | --- |
| `editing` (26) | `FxKeyboardSpec` (18) | typing once with the caret after it, replacing a selection, non-BMP, Backspace and Delete by grapheme, deleting a selection, Enter, Shift+Enter, a mark, undo and redo, an unbound shortcut, Tab leaves, Tab indents until Escape, read-only refuses and still selects and copies, editable again, the atom cases, `EDITABLE`, dispose; and FX's own: word deletion, arrows, Home/End, Page Down, up and down at a kept column on wrapped lines | "keeps DOM and model in step": no DOM (`FxProjectionSpec` checks view and model) |
| `caret-layout` (4) | `FxCaretLayoutSpec` (4) | all four: spaces move the drawn caret, Enter and Shift+Enter show the new line at once, an emptied block keeps its caret line | |
| `selection` (26) | `FxPointerSpec` (5), `FxKeyboardSpec` | a caret in a run and in an empty paragraph, a range over two blocks, a backward drag's direction, arrow motion (ours, `CaretMotion`, as the browser takes its native one); double and triple click, Shift+click, a click in the selection | the DOM mapping cases (mark chains, group anchors, `<code>` in `<pre>`, atom text areas, read-back, imports of one's own writes, host capabilities): the JavaFX mapping is `FxGeometrySpec`'s |
| `composition` (14) | `FxCompositionSpec` (11) | intermediate states inline, no second insert at the end, a commit without states, the blur commits, dispose cleans up, the core refuses an independent change, one undo step, undone as a whole; and a click ends it, keys belong to the input method, read-only | protected regions per block, deferral and its report, session numbers, bookmark expiry: the browser's deferral, see the decisions |
| `clipboard` (12) | `FxTransferSpec` (7 of 12) | all formats with marks, invalid internal data falls back to validated HTML, multi-line paste at a block start, a cut deletes after the write only, a refused write deletes nothing, read-only refuses paste; and Ctrl+Shift+V, the data formats | the `beforeinput` echo cases, a native text area in an atom, WebKit's native text area: DOM only |
| `drop` (8) | `FxTransferSpec` (5 of 12) | an internal move as one undo step, a Ctrl copy, another editor gets a copy, a stale source is not moved, files once (and refused without a handler), read-only refuses | a whole-block move that keeps node IDs: not written for JavaFX yet; dropping external text at the coordinates is covered by every drop here (they drop at a point, not at the selection) |
| `table-editing` (8) | `FxTableInputSpec` (6) | typing in a cell, Enter in a cell, Backspace at a cell's start, Tab to the next cell and a new row, Escape then Tab, a drag over cells and Delete, Ctrl+Z of a new row | the table's semantic HTML: `FxStandardViewsSpec` draws the table |
| `focus` (17), `native-input` (14), `editor-hydration`, `mutation-race`, `move`, `text-splice`, `identity` | | | the browser scope, native input and its recovery, hydration, DOM moves: no counterpart on JavaFX |

Also `FxKeyChordsSpec` (3: key names, chords, what typed text is) and `FxEditableComponentSpec` (2: mounted by the
DSL with its input, both disposed and collected with the parent). Events are fired at the content as JavaFX delivers
them (`KeyEvent` pressed and typed, `MouseEvent` in scene coordinates, `InputMethodEvent`); the clipboard is one in
memory; a drag runs through the input's own steps (`startDrag`, `dropModes`, `drop`), since a test cannot make a
`Dragboard`. The suite ran three times in a row without a failure.

`ember-input-support`: `FeatureInputSpec` (5) and `CaretMotionSpec` (8), on both rows. `ember-browser`:
`ShortcutChordSpec` (2: the chord round trip, `fromChords` keeps order and identity).

**Gate.**

* TASTy-MiMa against 2.0.0, JS rows: all 20 modules compatible, `clipboard` against `clipboard` and
  `clipboard-core` merged, `browser` against `browser` and `input`; the negative controls `browser-alone` (106
  problems) and `clipboard-alone` (28) fail, as they should.
* Boundary lint: `editorMetadata`, `boundaryCheck` and `tools/verify-editor-boundaries.mjs`, 51 projects, no cycles,
  no forbidden edges, modules or imports.
* Gate on `8838b05` in a fresh clone with `core.autocrlf=false`, on the E-cores: `clean "Test/testOnly *"
  editorMetadata`, 2,736 tests in 39 test runs on both rows (FX3's 2,647, `ember-fx-input` with 61,
  `ember-input-support` with 13 per row, `ShortcutChordSpec` with 2; sbt's summary `passed: total 165`, `cached 0`),
  none failed or cancelled, exit 0; `tools/verify-editor-boundaries.mjs` exit 0; `scalafmtCheckAll` exit 0.
* Browser suite on the same clone: 939 passed in 3.2 min, the count of 2.0.0.

**Found on the way.**

* **F-FX4-1, one package, two modules.** `ember.editor.browser` is both `ember-input`'s neutral package (Q-FX4) and
  `ember-browser`'s DOM package, and the FX modules' import ban named the package. `ember-fx-input` and
  `ember-input-support` allow the package; the DOM module stays out by the allowed projects, which the lint checks
  by artifact. The same for `ember.editor.standard` in `ember-fx-input`'s tests (`ember-standard-formats`' codecs).
  The rename in 3.0 (Q-FX4) removes the overlap.
* **F-FX4-2, `focused` falls with the window.** JavaFX's `Node.focused` is false while the window does not have the
  system's focus. A listener on it ended a composition and the Escape latch on every Alt+Tab, and in the suites,
  whose window does not always get the focus, three cases depended on it. The input now watches the scene's focus
  owner: leaving means another node takes the focus.
* **F-FX4-3, the input method's late commit** (a guard, not yet observed). When the editor ends a composition on its
  own because the focus left or a click came, an input method can still deliver its commit of the same text
  afterwards; the browser suite has that case ("does not insert a second time"). The input remembers what it
  committed on leaving and takes that one commit as done. Tested with a synthetic late commit; whether Windows' input
  methods send one is for the hand test (H.6, item 2).
* **F-FX4-4, arrows and page keys.** A `ScrollPane` consumes the arrow and page keys, and unconsumed arrows move the
  focus. The input handles key presses on the content, before the scroll pane, and consumes what it used; Tab
  without a binding stays unconsumed, so focus traversal leaves the editor.
* **F-FX4-5, a `DataFormat` exists once per JVM.** `new DataFormat(mime)` twice throws; `FxClipboardFormats` looks
  the format up first.
* **F-FX4-6, `KeyCode.getChar` of the numpad digits is a letter** (`NUMPAD7` gives `g`, its Windows virtual-key
  code). `FxKeyChords.keyName` takes digits from the key's name.
* **F-FX4-7, `EDITABLE` was always true.** FX3's view told assistive technology that it could be edited, also in
  read-only mode and without an input. Now false for a view alone and the input's mode while one is attached.

**Not in FX4:** autoscroll while a drag selection leaves the viewport; reconversion of committed text by the input
method; a screen-reader test (appendix G put it here; it needs a person, so it is in the hand test below); a
whole-block move that keeps node IDs in the suite; spell checking (Q-FX5); the toolbar and the form control (FX5).

**H.6 Hand test for the owner.** In `scala-ee\scala-ee-ui-ember` (until 2026-12-15 `scala-ee\scalajs-ember`):

```
sbt "ember-fx-input/Test/runMain ember.editor.fxinput.FxInputDemo"
```

A window opens with a heading, marks, a link, a list, a code block, a table and a quote; dropped files are printed
in the console. To try:

1. Typing: German dead keys (`^` then `e`, `´` then `e`), AltGr+Q and AltGr+E, Backspace and Delete, Enter and
   Shift+Enter, Ctrl+B, Ctrl+Z and Ctrl+Y.
2. Input method (Japanese): type `nihon`, the text shows underlined in the line; Space converts, Enter commits:
   the word once, and Ctrl+Z takes it back in one step. Then start a word and click elsewhere in the middle of it:
   the text is there once, not twice.
3. Mouse: click, drag in both directions, double click (word), triple click (paragraph), Shift+click; a drag across
   the two table cells shades the cells, Delete empties them.
4. Keyboard: arrows, Ctrl+arrows, Home, End, Page Up and Down, with Shift; in the list Tab indents, Escape then Tab
   leaves the editor; in the table Tab goes to the next cell and adds a row after the last.
5. Clipboard: copy bold text to Word (stays bold), copy from Word or a web page into the editor (formatting kept
   where Ember has it), Ctrl+Shift+V (plain text).
6. Drag and drop: drag a selection to another place (moves, Ctrl+Z undoes it in one step), the same with Ctrl
   (copies), drag a selection into Word or Notepad (a copy, the source stays), drag a file from Explorer (the console
   prints its name, the document stays as it was).
7. Optional: Windows Narrator (Ctrl+Win+Enter) on the editor reads its text and does not call it read-only.

**Result (2026-12-15, 10:07 local).** The owner ran the demo and answered "jupp läuft super": the hand test passed.
Microsoft Word is not installed on his machine, so the points that name Word (copy bold text to Word, paste from
Word, drag a selection into Word) were not tried with Word; Word interop stays untested. The other applications in
those points stand in for it as far as they were tried.

## Appendix I. FX5: toolbar and form control, evidence (2026-12-15)

**What was built.**

* **`ember-forms-core`** (new, JS + JVM): the 24 files of `ember-forms` that need no browser (`git mv`, history
  kept), same package `ember.editor.forms`: the field codecs, `EditorField`, `FormFieldExtension`, the source draft,
  the media coordinator and its types. `ember-forms` depends on it and keeps `EditorFieldView`, `BrowserMediaPicker`,
  `BrowserMediaPreviews` and `MediaFilePolicy`.
* **`ember-toolbar-core`** (new, JS + JVM): the toolbar model, XT-WL4 (section 4.1). `ember-toolbar` keeps its
  components (`EditorToolbar`, `MenuToolbar`, `FloatingToolbar`, the buttons, `EditorDialog`, `EditorDialogHost`,
  `LinkDialog`, `ImageDialog`).
* **`ember-control-core`** (new, JS + JVM): 11 files of `ember-control` (the Markdown dialect, the messages, the
  media references), same package `ember.editor.control`, on `scala-ee-ui-core` for `i18n` and the runtime messages.
  Three pieces of `NativeEditorAdapter` became classes here, `private[editor]`, so that the browser's control and the
  JavaFX one cannot drift: `ControlEditing` (the extensions, the history, the form field, the codec, and the
  document of a Markdown value, an empty value being one empty paragraph), `ControlToolbar` (the groups, IDs, labels
  and plug-in names of the browser control's toolbar, and the pressed state of block commands) and `ControlDialogs`
  (the link and image dialogs' fields and what Apply does, with the image width check and the media URL policy).
  The adapter builds from them; its behaviour is unchanged (`ember-control`'s 19 tests, the browser suite in the
  gate).
* **`ember-fx-toolbar`** (new, JVM, package `ember.editor.fxtoolbar`): `FxEditorToolbar`, a Scala EE UI `ToolBar`
  with one `Button` or `ToggleButton` per action and a `Separator` between groups; `FxDialogHost` and `FxOpenDialog`,
  the editor dialogs as Scala EE UI `Dialog`s over the browser's `EditorDialogService`; `FxLinkDialog` and
  `FxImageDialog`, the browser's `LinkDialog` and `ImageDialog` on them.
* **`ember-fx-control`** (new, JVM, package `ember.editor.fxcontrol`): `FxEditor`, a `VBox` and a
  `FieldControl[String]` of `scala-ee-ui-forms` (toolbar, `FxEditableComponent`, a status line), with the browser
  control's DSL (`editor(name) { basePlugin(); linkPlugin() }`, `value`, `mediaUrlPolicy`, `markdownMode`,
  `editable`); and `FxForm`, the smallest JavaFX form it can register with (XR-FX4).
* **`tools/verify-editor-boundaries.mjs`**: an allowed module (`allowedModules`) is accepted as its JVM artifact
  (`_3`) too, not only as its Scala.js one (F-FX5-4).

**Decisions inside FX5** (clear choices, made without a question):

* **One toolbar model, two drawings.** The JavaFX control's commands, IDs, labels and plug-in names are the
  browser's (`ControlToolbar`), its texts the same `EditorMessages` keys, so a translation serves both. A JavaFX
  button shows a short text (`B`, `I`, `H1`, `•`, `1.`, …; `FxEditor.shortLabels`), its label is the tooltip and the
  accessible text. Icons are not drawn: the browser's icon map is SVG in the DOM.
* **Focus as in the browser.** The toolbar is one Tab stop (roving: the current enabled button), the arrows, Home
  and End move over the enabled buttons, Escape returns to the editor. A click gives the focus back to the editor;
  Enter or Space on a focused button keeps it in the toolbar.
* **Dialogs.** Window-modal, one at a time, over the dialog service's captured target, so a change in between is
  mapped or refused, as in the browser. A failing Apply keeps the dialog open with the reason (the button's action
  event is consumed); Cancel, Escape, a read-only switch and unmounting the owner close it, and the focus goes back to
  the editor. The standalone `FxLinkDialog` and `FxImageDialog` default to the browser dialogs' texts; the control's
  dialogs take `EditorMessages`, like the browser control's.
* **The control's value.** The persisted dialect is the browser control's (CommonMark with tables, `{width=N}`,
  internal image addresses). An edit publishes Markdown and marks the field dirty; a value from the model restores
  the document as an import (no history step, not dirty). The checks are the browser's: an image outside the policy
  is a field message (`MarkdownImages.validationError`), embedded images are dropped from the value.
* **Read-only** hides the toolbar, closes an open dialog and keeps the document view, read-only; Markdown the
  visual editor cannot show (raw HTML, extra text marks, an image outside the policy) is shown as its source in a
  text area, with the reason in the status line, as the browser's fallback. `markdownModeProperty` switches by hand.
* **No upload on JavaFX yet.** The browser control's upload button needs a `MediaUploader` (a picker and a
  transport); the JavaFX image dialog takes an address. The toolbar leaves the button out.

**Acceptance: a form in `scala-ee-ui-forms` on JavaFX edits and submits Markdown.** `FxEditorSpec` (11 tests, on
the FX thread, in a shown window): an `FxForm` over a model marked `@reflect` with an `FxEditor` for its `body`;
the toolbar's bold makes `**Hello** world`, its heading `# **Hello** world`, typed key events add `!`, `validate()`
answers true and the model holds the Markdown. Also: the toolbar's IDs, short texts and labels; plug-ins choose the
commands; the link dialog makes `Hello [world](https://example.com/)`; the image dialog refuses an outside address
with "The image address is not allowed." and inserts `![Cat](/media/cat.webp){width=320}`; a value from the model
reaches the document without making the field dirty; `<div>Text</div>` shows as source with the reason, an edit
there reaches the model and the visual editor takes it back; an outside image fails the form's validation with its
message; read-only and back; unmounting leaves the form and disposes the session; `standalone` outside a form, and
the error without one.

`FxEditorToolbarSpec` (5): buttons, toggle buttons and separators; states follow the commits and `refresh`; a click
runs the action and returns the focus, a failure is reported; the keyboard; unmounting stops following the session.
`FxDialogHostSpec` (5): link set and removed, a failing Apply and Cancel, an image inserted and edited, one dialog at
a time, none while read-only, unmounting the owner closes it. The moved suites run on both rows: `ember-forms-core`
54, `ember-toolbar-core` 14, `ember-control-core` 17 tests.

**Checks before the commit.** TASTy-MiMa against 2.0.0, JS rows: all 20 modules compatible, `forms`, `toolbar` and
`control` each against itself and its new core merged; the negative controls fail as they should (`forms-alone` 49
problems, `toolbar-alone` 28, `control-alone` 36, `browser-alone` 106, `clipboard-alone` 28). Boundary lint:
`editorMetadata`, `boundaryCheck`, `tools/verify-editor-boundaries.mjs`, 59 projects, no cycles, forbidden edges,
modules or imports. `ember-control` 19, `ember-forms` 10, `ember-fx-input` 61 tests green; `ember-demo` and
`ember-integration` compile. The gate on the commit follows at the end of this appendix.

**Found on the way.**

* **F-FX5-1, no JavaFX form in Scala EE UI 1.1.** `scala-ee-ui-forms` has `Formular`, `FieldControl` and
  `FormController` on both platforms, but the form component and the context controls register with
  (`Form.FormContext`) are in `scala-ee-ui-browser-forms`. `ember-fx-control` has its own (`FxForm`), the smallest
  one: XR-FX4 (section 7).
* **F-FX5-2, unmounting a dialog's owner hides it without the dialog's hidden handler.** Scala EE UI closes an
  owner's dialogs by hiding their window; `Dialog.onHidden` did not run then, so the host thought the dialog open.
  The host watches the dialog's `showing` instead.
* **F-FX5-3, ScalaTest's `assert` takes `a.m(b)` apart and evaluates `b` first.** `assert(f.fx(x))` ran `x` on the
  test thread, not through `fx` (seen as "Not on FX application thread" from a form's `validate()`). The FX5 suites
  write `assert(f.fx(x) == true)`; one read of that shape in FX4's `FxKeyboardSpec` is changed the same way.
* **F-FX5-4, the boundary verifier knew allowed modules only as Scala.js artifacts**, and refused
  `ember-control-core`'s JVM row for `scala-ee-ui-core_3`.
* **F-FX5-5, dead imports.** `ToolbarAction`, `ToolbarGroup`, `MediaUrlPolicy`, `MediaReference`,
  `UploadedMediaReference` and `MediaUploadStatus` imported DOM or browser types they did not use; without them the
  files are platform-neutral as they were.

**Not in FX5:** media upload on JavaFX (the button is left out); the browser's menu and floating toolbar layouts
and its icons; the browser control's mode links (edit and read-only views by URL): on JavaFX the application sets
`editable` and `markdownMode`; a placeholder. The hand test of the form control comes with FX6's demo.

**Gate.**

* Gate on `d3f1d0b` in a fresh clone with `core.autocrlf=false`, on the E-cores: `clean "Test/testOnly *"
  editorMetadata`, 2,842 tests in 46 test runs on both rows (FX4's 2,736, `ember-fx-toolbar` with 10,
  `ember-fx-control` with 11, and the JVM rows of the moved suites: `ember-forms-core` 54, `ember-control-core`
  17, `ember-toolbar-core` 14; sbt's summary `passed: total 174`, `cached 0`), none failed or cancelled, exit 0;
  `tools/verify-editor-boundaries.mjs` exit 0, 59 projects; `scalafmtCheckAll` exit 0.
* Browser suite on the same clone: 939 passed in 3.4 min, the count of 2.0.0.

## Appendix J. FX6: demo, documents, release preparation (2026-12-15)

**J.1 What was built.**

* **`ember-fx-demo`** (new, JVM, not published, package `ember.editor.fxdemo`): `DemoView`, an `FxForm` over an
  `Article` (`@reflect`, its body `@NotBlank`) with an `FxEditor` with every plug-in, and around it Submit,
  Read-only, Markdown source, Load sample and Clear; `FxDemo`, its `main`, started with `sbt ember-fx-demo/run`;
  given a PNG path it writes a picture of the window and closes. `FxDemoSpec` runs the view on the FX thread: the
  sample is shown, submitted, an empty body refused with its message, read-only and the source view switch.
* **READMEs**: the root README (module table, limits, the demo), `ember-fx-demo`, and FX5's modules (appendix I).
* **[RELEASE-2.1.0.md](RELEASE-2.1.0.md)**: what 2.1.0 is (52 artifacts, 32 of them new), the checks that are done,
  what is open, and the owner's steps in order: push and CI, version, `publishSigned`, upload, check from Central,
  tag, GitHub release, docs site. None of them was done.

**J.2 Found while preparing the release.**

* **F-FX6-1, the CI's Java cannot build the JavaFX modules.** `verify.yml` ran Java 21; OpenJFX 25's classes are
  Java 23 class files (major version 67, checked in `javafx-base` 25.0.5.1). The three jobs that build now set
  Java 25, as this machine builds. The CI has not run since FX0: the commits are local.
* **F-FX6-2, the POMs named this machine's OpenJFX jars and the test kit.** `fxSettings` keeps the native jars of the
  build's platform as `Provided` with a classifier (`win` here), and the FX modules' tests depend on the unpublished
  `ember-fx-testkit`; both were in the POMs (`javafx-base`, `-graphics` and `-controls` with `<classifier>win</classifier>`
  as `provided`, the test kit as `test`; seen in `publishLocal`'s POM of `ember-fx-input`). Neither scope reaches a
  user, but a POM should not name a platform or an unpublished artifact.
  `pomPostProcess` drops them, as Scala EE UI 1.1 does for its JavaFX modules; the POMs name
  `org.openjfx:javafx-controls:25.0.5.1` without a classifier and Scala EE UI at 1.1.0.
* **F-FX6-3, short labels the font does not have.** The demo's picture showed `❝` and `▦` as boxes in Windows'
  default font, and `Bild` was German among English labels: the quote, table and image buttons now say `“”`,
  `Table` and `Image`.
* **The docs site** (`scala-ee-docs`) has no page on the JavaFX editor and names Ember 2.0.0: another repository, so
  it is step 8 of the release checklist, not done here.

**J.3 Gate.** On `6a8fecc` in a fresh clone with `core.autocrlf=false`, on the E-cores:

* `clean "Test/testOnly *" editorMetadata`: 2,843 tests in 47 test runs on both rows (FX5's 2,842 and
  `FxDemoSpec`; sbt's summary `passed: total 175`, `cached 0`), none failed or cancelled, exit 0;
  `tools/verify-editor-boundaries.mjs` exit 0, 60 projects; `scalafmtCheckAll` exit 0.
* Browser suite on the same clone: 939 passed in 3.1 min, the count of 2.0.0.
* `publishLocal` from the commit: 52 modules as `2.1.0-SNAPSHOT`; the five JavaFX POMs name no `win` classifier and
  no test kit.

**J.4 Hand test for the owner.** In `scala-ee\scala-ee-ui-ember` (until 2026-12-15 `scala-ee\scalajs-ember`), with Java 23 or later:

```
sbt ember-fx-demo/run
```

A window opens with the sample article in the editor. To try:

1. Toolbar: select a word, then B, I, H1, the list buttons, the quote and the code block; the tooltips name every
   button; the table buttons are enabled only with the caret in the table.
2. Toolbar by keyboard: Shift+Tab from the editor reaches the toolbar at one button, the arrows move, Enter
   presses, Escape returns to the editor.
3. Link: select a word, Link, address `https://example.com`, Apply. With the caret in the link, Link shows the
   address and offers Remove link.
4. Image: Image with `https://example.com/a.png` is refused with a message, the dialog stays; `/media/cat.webp`
   with width `320` is inserted (no picture loads, there is no server behind `/media`).
5. Submit: the Markdown under "Submitted Markdown" has the changes (`**…**`, the link `[…](…)`,
   `![…](/media/cat.webp){width=320}`).
6. Read-only: the toolbar goes, typing does nothing, selecting and copying still work; off again, editing works.
7. Markdown source: the Markdown in a text area; change something there, switch back: the visual editor shows it.
8. Clear, then Submit: "Not submitted: Write something first."; Load sample brings the article back.
9. Optional: German dead keys and a Japanese input method in the editor, as in H.6.
