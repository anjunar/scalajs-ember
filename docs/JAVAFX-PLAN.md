# Ember on JavaFX with Scala EE UI: plan

| | |
| --- | --- |
| Status | Draft 0.4 (2026-12-15). **FX0, FX2a and FX2 done** (section 5, evidence in appendices C, D and E); Q-FX1 to Q-FX5 decided as recommended (section 8). Next: FX1 (spike S-FX1). |
| Subject | `scala-ee/scalajs-ember`, branch `master`, `2173893` (2.0.0 released as `26f5b26`) |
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
| ui | JS | unchanged; `DocumentProjection` is later generalized over a node-view factory so the FX view can reuse it (FX3) | small refactor |
| **fx** (new) | JVM | `FxDocumentView`: projection onto `scala-ee-ui-javafx` (`TextFlow`/`Text`), `FxPositionMap` (Point to flow/char index and back), caret and selection overlay, scrolling, later virtualization | new |
| **fx-input** (new) | JVM | key bindings, typing, IME (`InputMethodRequests`), mouse selection, clipboard (`javafx.scene.input.Clipboard`, Ember JSON + HTML + plain text), drag and drop | new |
| **fx-standard** (new) | JVM | FX node views for paragraph, heading, quote, list, link, image, code block, table | new |
| **fx-toolbar** (new) | JVM | command toolbar and dialogs on `scala-ee-ui-javafx-controls` | new |
| **fx-control** (new) | JVM | the editor as a form control of Scala EE UI on JavaFX, Markdown as its value, like `ember-control` | new |
| fx-demo, fx-integration (new, not published) | JVM | runnable demo; tests on the FX thread | new |

The boundary lint (`boundaryCheck`) gets one more rule: nothing below `fx` may import `javafx.*`, and nothing in
the cross modules may import `org.scalajs.*` or `javafx.*`.

## 5. Phases

| Phase | Content | Acceptance |
| --- | --- | --- |
| **FX0** Cross-build (**done** 2026-12-15, appendix C) | `projectMatrix` for the ten headless modules, json and standard-formats; JVM `JsonText`; the CommonMark fixtures' source generator for both rows; JVM test row in the gate | every headless suite green on JS and JVM; JS API unchanged against 2.0.0 (TASTy-MiMa); `publishLocal` of both rows |
| **FX2a** Formats on the JVM (**done** 2026-12-15, appendix D) | the semantic HTML of the standard nodes and the table formats (JSON, Markdown, HTML import) from the JS-only `*Support` objects into `standard-formats`, which they forward to | a table round-trips through JSON, Markdown and HTML on the JVM; JS API unchanged against 2.0.0 (TASTy-MiMa); all suites green |
| **FX1** Spike S-FX1 (surface) | throwaway prototype of F1: typing, delete, caret left/right/up/down/home/end by visual line, mouse and shift selection, German dead keys, a Windows IME (Japanese or Chinese), 1,000 and 10,000 paragraphs | the owner sees it run; keystroke latency and scrolling measured; decides Q-FX1 |
| **FX2** input (**done** 2026-12-15, appendix E) | move the neutral half of `ember-browser` into `ember-input` | browser suites and the Playwright suite unchanged and green |
| **FX3** fx + fx-standard | the view, position map, caret/selection overlay, standard node views; `DocumentProjection` generalized | Ember's projection tests rerun against the FX view on the FX thread |
| **FX4** fx-input | keyboard, IME, mouse, clipboard, drag and drop, history grouping for typing and composition | an FX acceptance suite mirroring the browser suite's intent cases |
| **FX5** fx-toolbar + fx-control | toolbar, dialogs, form control with Markdown value | a form in `scala-ee-ui-forms` on JavaFX edits and submits Markdown |
| **FX6** demo, docs, release | fx-demo, README, docs site page | release as 2.1.0 (Q-FX2), signed and uploaded by the owner |
| later | virtualization for very long documents, accessibility beyond the basics, spell checking, page layout (see the Word-like editor answer of the same day) | |

FX0 and FX2 change only the build and move files; they can start at once and do not depend on the surface
decision. FX1 should run before FX3.

## 6. Risks

| Risk | Why | Mitigation |
| --- | --- | --- |
| Input methods on a custom node | `InputMethodRequests` on a non-`TextInputControl` node is less travelled than on `TextField`; composition text must be shown inline and committed as one history group | S-FX1 tests a real Windows IME first; Ember's composition session and region concepts already exist and are platform-neutral |
| Accessibility | a custom text surface must answer `queryAccessibleAttribute` (role `TEXT_AREA`, text, selection, caret offset) itself | basic support in FX3, screen-reader test in FX4 |
| Many `TextFlow`s in long documents | one `TextFlow` per block is fine for hundreds of blocks; tens of thousands need virtualization | measured in S-FX1; virtualization only on measured need |
| No spell checking | the browser gives it for free; JavaFX has none | out of scope for 2.1; later a Hunspell-based decoration |
| `TextFlow` geometry with padding/borders | caret and hit-test were wrong with non-empty padding/border before JDK-8341438 | keep padding on a wrapper, not on the `TextFlow`; verify on 25.0.5.1 in S-FX1 |

## 7. Cross-repository items (need the owner's word)

None is needed for FX0 to FX2.

| ID | Repository | What | Needed for |
| --- | --- | --- | --- |
| XR-FX1 | scala-ee-ui | publish the JavaFX test runtime (`FxTestRuntime`, today in `javafx`'s test sources) as a test kit, so Ember can run suites on the FX thread | FX3 (until then Ember keeps a small copy in fx-integration) |
| XR-FX2 | scala-ee-ui | optional: an input-method hook in the JavaFX DSL | not needed; Ember sets it on its own node |
| XR-FX3 | scala-ee-ui | optional: keyed children in the core (Ember keeps its own `KeyedChildren`, which imports browser types) | FX3, or Ember writes an FX variant |

## 8. Questions and decisions

[D] = decided. Patrick decided all five on 2026-12-15 as recommended ("wie empfohlen").

| ID | Question | Decision |
| --- | --- | --- |
| Q-FX1 [D] | Surface: F1 own `TextFlow` surface, or F2 incubator `RichTextArea` | F1; still to be confirmed by spike S-FX1 (FX1), F2 is the fallback if S-FX1 fails on input methods |
| Q-FX2 [D] | Version and artifact names on the JVM | 2.1.0, additive; keep `scalajs-ember-*` names (the JVM row gets `_3`, the JS row stays `_sjs1_3`); a rename to a platform-neutral prefix only with a 3.0 |
| Q-FX3 [D] | Minimum JavaFX | 25, as Scala EE UI (`TextFlow` layout info API) |
| Q-FX4 [D] | Package of the neutral input module | keep `ember.editor.browser` for the moved files in 2.1 (source-compatible), rename in 3.0 |
| Q-FX5 [D] | Spell checking on JavaFX | not in 2.1 |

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
