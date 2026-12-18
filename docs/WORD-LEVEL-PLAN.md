# Ember at Word level: architecture plan

| | |
| --- | --- |
| Status | Draft 0.26 (2026-12-18). **WL11, direct manipulation of pictures and tables, is built on `master`, locally and not pushed** (appendix X): a picture is selected as an object with a frame, eight handles and a rotate handle, resized (the corners keeping the ratio, Shift freeing it), turned and cropped, a floating one dragged over the pages with its anchor and snapping to the margins; a table has its move and resize handles, its rows' edges and "+" between rows and between columns; both have context menus behind a seam for the open Viewport decision (Q-RB5), every gesture has its keys and is one step of history, on both platforms, on pages and on the continuous surface. A picture's turn and crop are carried by DOCX, ODT and HTML, and LibreOffice opens Ember's files with them. The ribbon's RB5 was merged at a green point (`ca68b83`). The gate passed at `d4ce7bb` (X.9): 445 suites with 5,430 tests, 1,424 browser tests in three engines, the corpus 1,647 of 1,647, the bundles as at WL10, TASTy-MiMa against 3.3.0 and 3.4.0 additive but for a package-private case class of `ember-docx`. Open: the review records no picture size (F-WL11-1), the ribbon's places and three icons for WL11's five commands (XT-RB8, F-WL11-4). Draft 0.25 (2026-12-18). **WL11, direct manipulation of pictures and tables, is planned** (5.14, Q-WL14): on the owner's decision card of 2026-12-17 ("Ja, nach dem Ribbon-Merge") a phase of its own after the ribbon's merge, pictures first. Nothing of it is built. The CI at `63156c8` failed 7 page tests of Chromium on Linux, in the tests only (F-WL10-10, F-WL10-11, fixed in `812f74a`); 3.4.0's base stays `12dee94`, and its release branch takes that fix, as 3.3.0's takes it with `e9552a1` ([RELEASE-3.4.0.md](RELEASE-3.4.0.md), [RELEASE-3.3.0.md](RELEASE-3.3.0.md)). `master` is 3.5.0-SNAPSHOT.  Draft 0.24 (2026-12-17). **WL10 is done on `master` as far as it can be without Word, and with it the plan's last phase; locally, but for its first commits up to `63156c8`, pushed on the owner's word** (appendix W): mail merge with Word's Mailings group, compare documents as tracked changes, AutoCorrect as the user types, Word's Restrict Editing with its password hash, ODT import and export, and a template gallery with four templates of Ember's own in English and German and `.dotx` files, each headless with specs on both rows and in the toolbars of both platforms (5.13). LibreOffice opens Ember's ODT and its templates without repair, and Ember reads LibreOffice's ODT back (F-WL10-3 to F-WL10-9, fixed on the way); the caret keys in a cell a page cuts go on in the cell as in Word (F-WL10-1, which the CI found at `78a883d`). D-WL227 to D-WL261 and C-WL20 were taken by recommendation on the way. The gate at `090b276` (W.9) was green in every step but the format of two test programs, fixed in `572048d`: 5,027 sbt tests in 395 suites, 1,302 browser tests in three engines with none skipped, 1,647 public test files the same after the round trip, the content-profile bundles at most 7.90 % above 2.1.0 with nothing of WL10 in them but a method of the core, and TASTy-MiMa without a problem against 3.3.0; 3.4 adds to 3.3 and breaks nothing an application calls ([MIGRATION-3.4.md](MIGRATION-3.4.md)). With WL10 the scope of 3.4 is on `master` (section 9); [RELEASE-3.4.0.md](RELEASE-3.4.0.md) has its checklist, for after 3.0.0 to 3.3.0. On the owner's word `master` was pushed up to `78a883d`, 3.3.0's base, on 2026-12-17; its CI failed in tests only, which [RELEASE-3.3.0.md](RELEASE-3.3.0.md) records with the way to release it; on his word again `master` went up to `63156c8`, with the fixes of those tests. 
 Draft 0.23 (2026-12-17). **WL9 is done on `master` as far as it can be without Word, locally and not pushed** (appendix V): line numbers of a section with paragraphs that leave themselves out, hyphenation of the document in the browser's page view, floating pictures with Word's Wrap Text and Position, text boxes edited where they stand, and table rows that break across pages between the lines of their cells, on the pages of both platforms (JavaFX without hyphenation), in Word's Layout group and in DOCX (5.7.10). Over 1,647 public test files the model is the same after one export and the carriers from the second on, 198 text boxes in 109 files mapped; LibreOffice opens 286 of the 287 exports with WL9's content without repair (F-DX3-2) and Ember reads its DOCX back with the same carriers. D-WL215 to D-WL226 were taken by recommendation on the way. The gate at `dd17a13` (V.4) was green in every step but TASTy-MiMa, which found a constructor of `ember-page` missing (F-WL9-3), fixed in `86f41d6`: 4,809 sbt tests in 365 suites, 1,278 browser tests in three engines with none skipped, the content-profile bundles at most 7.89 % above 2.1.0 with nothing of WL9 in them; 3.3 adds to 3.2 and breaks nothing an application calls ([MIGRATION-3.3.md](MIGRATION-3.3.md)). With WL9 the scope of 3.3 is on `master` (section 9); [RELEASE-3.3.0.md](RELEASE-3.3.0.md) has its checklist, for after 3.0.0 to 3.2.0. On the owner's word `master` was pushed up to `0d3a927`, 3.2.0's base, on 2026-12-17, and the CI was green in every job. WL10 follows. Draft 0.22 (2026-12-17). **WL8 and DX4 are done on `master` as far as they can be without Word, locally and not pushed** (appendix U): `ember-review` holds the review of the Word profile, tracked changes of text, formatting, paragraph marks and table rows through an interceptor around every command (C-WL17) with a safety net, accept and reject of one change, a range or all, comment threads with replies, resolved and open, and Word's four displays with the authors' colours, change bars and a reviewing pane, in both editors and in Word's Review group (`ember-review-actions`, `ember-browser-review`, `ember-fx-review`); `ember-docx` reads and writes all of it with Track Changes. Over 1,647 public test files the model is the same after one export and the carriers from the second on, with the review as without it; no export has a kind of schema error its original had not; LibreOffice opens the 112 exports and documents with comments or changes without repair and Ember reads its DOCX back the same, and in 97 of the 109 public files LibreOffice counts the same as in their originals, the other 12 for causes F-DX4-6 names. D-WL190 to D-WL214 were taken by recommendation on the way. The gate is green at `28bc6fc` (U.5), after sbt was given 8 GiB (F-WL8-3): 4,672 sbt tests in 347 suites, 1,242 browser tests in three engines with none skipped, the content-profile bundles at most 7.88 % above 2.1.0 with no module of the review in them, and TASTy-MiMa reports against 3.1.0 only the constructors of two package-private types of `ember-docx` (D-WL189): 3.2 adds to 3.1 and breaks nothing an application calls ([MIGRATION-3.2.md](MIGRATION-3.2.md)). With WL8 and DX4 the scope of 3.2 is on `master` (section 9); [RELEASE-3.2.0.md](RELEASE-3.2.0.md) has its checklist, for after 3.0.0 and 3.1.0. On the owner's word `master` was pushed up to `74af581`, 3.1.0's base, on 2026-12-17, and the CI was green in every job. WL9 and WL10 follow on the coordinator's brief of 2026-12-17, which read the owner's "Dann zieh mal bis ende durch" as the end of this plan. Draft 0.21 (2026-12-17). **DX3 is done on `master` as far as it can be without Word, locally and not pushed** (appendix T): `ember-docx` reads and writes sections with their page setup and breaks, headers and footers with their variants, the fields Ember computes, cross-references to bookmarks, other plain fields with their result, Word's table of contents, and footnotes and endnotes as the nodes of WL5 and WL6, and keeps the rest where it stands. Over 1,647 public test files and the owner's two documents the model is the same after one export and the carriers from the second on; no export has a kind of schema error its original had not; LibreOffice opens 540 of the 541 exports with DX3 content without repair (F-DX3-2), and Ember reads its 540 DOCX back without a difference; fuzz tests of sections, fields and notes found six causes, fixed. D-WL179 to D-WL189 were taken by recommendation on the way. The gate is green at `3e98fd7` (T.4): 4,523 sbt tests in 332 suites, 1,224 browser tests in three engines with none skipped, the content-profile bundles as after WL6, and TASTy-MiMa reports 9 package-private members of `ember-docx` on each platform and nothing else (D-WL189): 3.1 still breaks nothing an application calls. With WL6 and DX3 the scope of 3.1 is on `master` (section 9); [RELEASE-3.1.0.md](RELEASE-3.1.0.md) has its checklist, for after 3.0.0, and what only Word can confirm. Draft 0.20 (2026-12-17). **WL6 is built on `master`, locally and not pushed** (appendix S): headers and footers with their variants as stories of the sections, footnotes and endnotes (`ember-note`), fields, the table of contents, captions and cross-references (`ember-field`), all of them on the pages of both platforms, where a footnote moves with its reference, a header edited on any page shows on every page with each page's number, and the table of contents follows its headings; lines between columns; Word's Header & Footer and References groups in both editors (`ember-page-actions`). D-WL161 to D-WL178 were taken by recommendation on the way. F-WL5P-15 is fixed (D-WL177), F-WL6-1 is open. The gate is green at `f52b483` (S.4): 4,471 sbt tests in 326 suites, 1,224 browser tests in three engines with none skipped, the content-profile bundles at most 7.47 % above 2.1.0 with no page module in them, and TASTy-MiMa finds no problem in any of the 79 artifacts of 3.0.0: 3.1 adds to 3.0 and breaks nothing ([MIGRATION-3.1.md](MIGRATION-3.1.md)). 3.0.0 is `de88925`, released from `release/3.0.x` ([RELEASE-3.0.0.md](RELEASE-3.0.0.md)); `master` is 3.1.0-SNAPSHOT. Draft 0.19 (2026-12-16): **LibreOffice has opened Ember's exports** (appendix R). On the owner's word `master` was pushed up to `10aea2b` on 2026-12-16, and the CI was green in every job (run 49898658057: 1,191 browser tests, none failed, the seven page tests of F-WL5P-11 and F-WL5P-13 among them), with the Word page deployed. The owner then installed LibreOffice 26.8.3: the five hand-check files and 85 corpus exports open in it without repair and are written as PDF and DOCX, Ember reads LibreOffice's DOCX back without loss, the hand-check files look as in Ember's page view except where sections wait for DX3, and LibreOffice decides seven of the nine points of H.2, every one for the other reading. Ember had the literal one at two of them and follows LibreOffice there since D-WL160, a commit of its own. Word is still to check (Q-WL5, R.6). **DX2 is done on `master` as far as it can be without Word** (appendix Q): `ember-docx` maps tables with their grid, merged cells and table styles, numbering with lists where numbered paragraphs nest cleanly, and pictures in the line and floating ones (in the line until WL9); charts, shapes, text boxes, equations, embedded objects and alternative content show the picture their file has for them, and everything Ember does not map stays where it stands. Over 1,647 public test files and the owner's two documents the model is the same after one export and the carriers from the second on, and no export has a kind of schema error its original had not, but one its original hid (F-DX2-6). D-WL139 to D-WL158 were taken by recommendation on the way. With DX2 the scope of 3.0 is on `master`, WL1 to WL5 with DX1 and DX2 (section 9), and the gate is green at `cbac380`: 4,328 sbt tests in 313 suites, 1,185 browser tests in three engines with none skipped, the content-profile bundles at most 6.98 % above 2.1.0, TASTy-MiMa line for line as after WL5 (Q.6). The owner decided on 2026-12-16 that WL5 ships with 3.0 (Q-WL13). [RELEASE-3.0.0.md](RELEASE-3.0.0.md) has the release's checklist and two questions the owner decides first: the four page tests the CI's Linux fails (F-WL5P-11, F-WL5P-12), and the hand checks in Word (Q-WL5). On the owner's word `master` was pushed up to `a8be7a0` on 2026-12-16, DX2 with it; the CI's Linux then failed seven page tests, of two causes that are fixed after it, locally: the input's last read of a composition laid out before the view had put back what the browser wrote (F-WL5P-13), and Firefox's ArrowDown a page too far (F-WL5P-11), whose step the view now takes itself (D-WL159). A heading left at a page's foot (F-WL5P-14) was found on the way and fixed; F-WL5P-15 is open (appendix O.8). **DX1 is done on `master` as far as it can be without Word** (appendix P): `ember-docx` imports and exports DOCX on both platforms, maps text, run and paragraph formatting, styles with the theme, links and document properties, and keeps everything else where it stands. Over 1,647 public test files and the owner's two documents, the Ember model is the same after one export and the carriers from the second on; no export has a kind of schema error its original had not; fuzz tests on both platforms end in a document or a named error. D-WL130 to D-WL138 were taken by recommendation on the way. Opening the exports in Word and LibreOffice is still to do (Q-WL5). On the owner's word `master` was pushed up to `184fac1` on 2026-12-16, DX1 with it; the CI's Linux then failed the same four page tests (F-WL5P-12). **WL5 is done on `master`** (section 9, appendix O): sections and the page vocabulary (`ember-section`), the page composer with keep rules, widow and orphan control, columns and sections (`ember-layout`), the page views on both platforms (`ember-page`, `ember-fx-page`) with input over page edges, zoom and print, and the shell: both editors switch between pages and the flow without losing selection or history, with a status bar, Word's Layout group and Page Setup dialog (`ember-page-actions`) and a ruler. Typing in 300 pages stays within a frame: Chromium 6.9 to 9.5 ms a key, Firefox 9 ms, WebKit 15 ms of the key's task, JavaFX 2.2 to 2.7 ms of work (5.7.9). Both demos open the Word editor with pages (D-WL123), the browser demo's in its own light and dark theme with the pages as white paper (D-WL127). D-WL77 to D-WL129 were taken by recommendation on the way. The case spike S-WL2 left open, an input method over a selection on pages off screen in Chromium, is closed (D-WL128). The gate is green at `0cbbbae`: 4,096 sbt tests in 293 suites, 1,182 browser tests in three engines with none skipped, and the demos' and the Pages build's tests (appendix O). The owner did the input-method hand test at a page edge on 2026-12-16 and reported no fault (O.3). WL5 was built before DX1 and DX2, which 3.0 needs; the plan had it in 3.1, and the owner decided that it ships with 3.0 (Q-WL13). On the owner's word `master` was pushed up to `55f25eb` on 2026-12-16, WL1 to WL5; the CI's Linux then found F-WL5P-11 (O.8). **WL4 is done on `master`** (section 9, appendix N): a decoration layer with painters on both platforms (the Custom Highlight API in the browser, paths in the view's overlay on JavaFX), code highlighting and the table selection moved onto it, find and replace over every story in a modeless dialog on both platforms, and spelling: the browser's own check in the language `lang` says, or a `SpellChecker` with Ember's lines and menu on both platforms, Hunspell dictionaries through `ember-fx-spelling` over Apache Lucene 10.6.1 (loaded on the owner's "ja, laden"; the dictionaries are the application's); D-WL58 to D-WL76 were taken by recommendation on the way. Its gate passed in a clean clone at `10cb3bb`: 272 suites with 3,887 tests and 993 browser tests; in a first run at `e462b0c` three suites ran but were not counted (F-WL4-1). TASTy-MiMa against 2.1.0 shows the lines of WL3 and two more, `TableSelectionView.attach` with a new defaulted parameter and a package-private object that moved. The content-profile bundles have WL3's bytes, the text profile at +5.75 % against 2.1.0. F-WL3-15 is scheduled as the first item of DX2. Pushed with WL5. **WL3 is done on `master`**
 (section 9, appendix M): numbering definitions with their labels on both platforms, multilevel lists and numbered headings, merged cells with merge and split, table, row and cell formatting with table styles, column edges dragged on both platforms, and Word's lists and tables pasted; D-WL47 to D-WL57 were taken by recommendation on the way. Its gate passed in its second run, in a clean clone at `9e448ad`, after the first had run out of sbt's heap of 4 GiB in the tests; the CI's test step, replayed on four processors, ran out of it too, and the repository gives sbt 6 GiB since `be13237` (F-WL3-14). TASTy-MiMa against 2.1.0 shows exactly the lines of WL2. The content-profile bundles are nearly where WL2 left them (the standard profile 348 bytes more), the text profile at +5.75 % against 2.1.0, within the 10 % the owner allowed for the 3.0 line on 2026-12-15 (6.2). Pushed with WL5. **WL2 is done on `master`** (section 9, appendix L): formatting and styles with their resolver, both flow views with one look, the toolbar with its dialogs, HTML with presentation and Word's paste, and the beginning of `DocumentEditor` on both platforms; D-WL28 to D-WL46 were taken by recommendation on the way. Its gate passed in its third run, in a clean clone at `a64b900`, after the tab elements had been taken out of the content profile's link path (F-WL2-1); the text profile then had 0.25 % of the budget of 6 % left. **WL1 is done on `master`** (section 9): on 2026-12-15 at 14:54 local time the owner wrote "Bitte WL1 starten, wir warten nicht auf den maven release". It was begun on the local branch `wl1` in a worktree, cut from `master` at `7114c2a` (the release commit of 2.1.0), as 3.0.0-SNAPSHOT; after the release the owner allowed the merge at 16:08 ("Ja, nach master übernehmen"), and `master` was fast-forwarded to it. This file on `master` is the authoritative copy of the plan. C-WL1 to C-WL9, C-WL12, C-WL13, C-WL16 and XT-WL1 are built, with [MIGRATION-3.0.md](MIGRATION-3.0.md) and a TASTy-MiMa run against 2.1.0 that shows exactly its breaks (appendix K). The names of 3.0 are decided and applied: at 17:29 the owner wrote "mach mal die artefakte scala-ee-ui-ember-*" (Q-WL12); the artifacts are `com.anjunar:scala-ee-ui-ember-<module>`, `ember-input` is in `ember.editor.input` (C-WL15, 6.3). The gate passed on 2026-12-15 (appendix K.8): WL1 is done, on `master`. WL0 is complete: the five spikes have run, and the owner did both hand tests, of S-WL2 and of S-WL3, and reported no fault (appendices F and I). What WL0 leaves open are the nine resolution questions that need Word (appendix H.2), which wait for WL2 and DX1. The results of the spikes, as draft 0.8 summed them up: **Spike S-WL1 is done (appendix E): the head as a second root and stories read through `Flow` hold in the code, D-WL4 and D-WL5 are confirmed, and the break list of the foundation is exact (6.1.1). Spike S-WL2 is done (appendix F): the page view of fragments, option P3, holds in Chromium, Firefox and WebKit; D-WL12 is confirmed for the browser, the fallback P2 is needed in no engine, and 5.7.3 and 5.7.4 carry the rules the spike found.** The owner's hand test of it (dead keys, a Japanese input method and the spell check at a paragraph on two pages) found no fault (appendix F). **Spike S-WL4 is done (appendix G): the container, package and XML readers of `ember-docx` work from one source on the JVM and on Scala.js and refuse every hostile file they were given, and a census over the owner's two documents and 1,648 public test documents of Apache POI and LibreOffice has set the order inside DX1 to DX4. The public sets show which constructs exist, not how often people use them (Q-WL11, decided).** **Spike S-WL5 is done as far as it can be without Word (appendix H): a prototype of `FormatResolver` over prototypes of `FormatSet` and `MarkOff` resolves 83 cases derived from ECMA-376 on Scala.js and on the JVM. D-WL1 and D-WL2 are confirmed with additions, the place of numbering in 5.3.5 is corrected, and nine points of resolution stay open with both readings written down, because the standard is silent or Word differs from it and neither Word nor LibreOffice is here to check.** **Spike S-WL3 is done, the owner's hand test included (appendix I): on JavaFX 25 a paragraph on two pages is two `TextFlow`s with the same content, clipped and shifted, and caret, hit, selection, typing, Enter, undo, the mouse, copy and a composition hold across the edge through FX4's input unchanged; after every edit the pages equal a fresh layout. D-WL12 is confirmed for JavaFX. Of the twelve features of section 8 it checked, two are native, five emulations hold, four hold with limits, and character spacing waits, as expected. One page and three pages were printed through `PrinterJob` to the PDF printer without a dialog, and a 300-page document types within a frame.** Patrick added a requirement on 2026-12-15: a mode without visible pages, one continuous surface, for a mail composer (5.7.1, 5.12, 5.3.6); S-WL3 shows that the flow view and the page view swap over one session on JavaFX without losing the selection or the history. No code of the main working tree was changed for the spikes: they live in a git worktree on the branch `wl-spikes`, which is never merged. Patrick decided all questions of section 14 on 2026-12-15 as recommended, ruled out co-editing, and doubled the bundle budget of the foundation to 6 % (6.2). All five spikes have run. The JavaFX track has made the release commit of 2.1.0 ([JAVAFX-PLAN.md](JAVAFX-PLAN.md)). Section 13 lists the design decisions this plan takes by recommendation. |
| Subject | the repository `anjunar/scala-ee-ui-ember` (called `scalajs-ember` until 2026-12-15, 6.3), checked out in `scala-ee/scala-ee-ui-ember` (until then `scala-ee/scalajs-ember`). WL1: on `master` since the fast-forward to `ee37a1d`, begun on the branch `wl1` from `7114c2a` (2.1.0), version 3.0.0-SNAPSHOT. Before WL1: branch `master`, 2.1.0-SNAPSHOT. Code read at `ad2848d`; `30567b2` (a fix in the spike) followed the same day. FX0, FX1, FX2a and FX2 are done, FX3 is in progress in the working tree. S-WL3 read and merged `master` at `a32f549`, with FX0 to FX6 done (section 12 states the cross-track requests against that code) |
| Platform under it | `scala-ee/scala-ee-ui` 1.1: browser, server-side rendering and JavaFX (OpenJFX 25) |
| Toolchain | Scala 3.9.0, sbt 2.1.2, Scala.js 1.23 |
| Requested by | Patrick, 2026-12-15: "ember erweitern, damit wir auf Word niveau kommen, wenn Java FX fertig ist" |
| Constraints | extend, do not rebuild; one architecture for the browser and for JavaFX; this plan touches no file of the JavaFX track |
| Names and IDs | every type, module and command name below is a proposal. Phases `WL…`, spikes `S-WL…`, changes to existing code `C-WL…`, decisions taken here `D-WL…`, questions for the owner `Q-WL…`, cross-repository items `XR-WL…`, requests to the JavaFX track `XT-WL…` |

## 1. Result in one page

Ember can reach Word level by extension. Its foundation is the right one for it: an immutable, validated
document; seven primitive operations that each produce a change set and a position mapping; transactions,
transforms and typed session fields; open, typed marks and node types contributed by extensions; and a view that
is a projection of the model, with the platform (contenteditable in the browser, `TextFlow` on JavaFX) used as an
event source and a text shaper, never as the owner of the document. None of that has to be replaced.

What is missing falls into five architectural additions. This plan is about getting those five right, because
the long list of Word features then becomes vocabulary on top of them:

1. **A place for what is not body text** (section 5.2). A Word document is several *stories* (body, headers,
   footers, footnotes, comments) plus document-wide definitions (styles, numbering, page setup). Ember gets
   stories as isolated sub-flows that are owned through the ordinary parent/child relation, and a *head*: a
   second root beside the body for the definitions. Existing code keeps walking from the root and sees exactly
   what it sees today.
2. **Formatting as open, typed property sets** (section 5.3). Runs keep marks and gain marks with values (font,
   size, colour). Blocks gain a `FormatSet`, the twin of `MarkSet` for block properties (alignment, indents,
   spacing, keep rules, borders, numbering, style reference). Styles are nodes in the head, built from the same
   two sets, and one pure resolver turns "style chain plus direct formatting" into what views and layout read.
   One breaking change adds the `format` field to the block nodes; after it every further property is additive.
3. **A layout stage between projection and screen** (section 5.7). Pages are computed by a shared, pure page
   composer (headless, cross-built, testable without a UI) that asks the platform only to measure: block heights
   and line boundaries. The browser shows pages as DOM fragments inside the one editable host; JavaFX shows them
   as clipped `TextFlow` fragments. No canvas renderer and no own text shaper: the platforms keep doing what
   they are good at.
4. **One decoration layer** (section 5.8) for everything that is drawn over the text without being part of it:
   spelling, search hits, comment ranges, and the code highlighting that exists today.
5. **A DOCX module that is headless and owned** (section 5.10): a reader and a writer in plain Scala for both
   platforms, mapping what Ember models and preserving what it does not, with a loss report instead of silent
   loss.

Review (comments and tracked changes, section 5.9) builds on 1, 2 and 4 and needs no further foundation.
Co-editing is not part of this plan: the owner ruled it out on 2026-12-15 (section 5.11).

The route, decided with Q-WL2: **3.0** directly after 2.1.0, with all breaking changes in one foundation phase
(WL1) and an additive 3.x after it. Three releases are natural. **3.0**: formatting, styles, numbering, tables,
decorations and the first DOCX stages; documents look like Word documents in the continuous view. **3.1**: pages,
that is sections, the page view on both platforms, headers and footers, footnotes, fields, table of contents,
print. **3.2**: review and the full DOCX exchange. The long tail (floating objects, hyphenation, mail merge)
follows on demand. The existing content profile (Markdown, HTML, the form control with its Markdown value) stays
as it is and does not pay for the new profile, neither in API nor in bundle size.

The largest risks are known, and each has a spike before its phase: the browser page view over one editable host
in three engines (S-WL2, done: it holds, appendix F), the JavaFX page view and the emulations for what
`TextFlow` lacks (S-WL3, done: the clipped flows hold and all but character spacing can be emulated, appendix I),
and the size of the DOCX format (S-WL4, done: the readers hold, and a census of 1,650 documents has counted the
part of the format that is in use, appendix G). Pages will not break at identical places in the browser and on JavaFX in the first paged
release, because each platform breaks lines itself. That is accepted for 3.1 (Q-WL4); the architecture keeps a
seam for an own line breaker should identical pages be required later.

## 2. What "Word level" means

Word has more features than any plan should promise. This plan fixes the meaning in tiers. Each tier is
releasable; section 9 maps them to phases.

| Tier | What a user can do | Phases |
| --- | --- | --- |
| **T1 Formatting** | character formatting (font, size, colour, highlight, super/subscript, capitals, spacing); paragraph formatting (alignment, indents, spacing, line spacing, tab stops, borders, shading, keep rules); styles (paragraph, character, table, list; based-on chains; a style gallery); multilevel numbering and bullets, numbered headings; tables with widths, borders, shading, merged cells, header rows and table styles; inline pictures with a size | WL1 to WL3 |
| **T2 Pages** | page size, orientation, margins; sections; columns; page and column breaks; widow/orphan and keep rules; headers and footers (first page, odd/even); page numbers and other fields; footnotes and endnotes; table of contents, cross-references, captions; print, and PDF through the platform's print path | WL5, WL6 |
| **T3 Review and proofing** | find and replace; spelling; comments with replies; tracked changes with accept and reject; display modes | WL4, WL8 |
| **T4 Exchange** | DOCX import and export with a loss report; paste from Word and from other editors; HTML export with formatting | WL7 (first stages with 3.0) |
| Later | floating pictures with text wrap, text boxes, table rows that split across pages, balanced columns, hyphenation, line numbers, autocorrect, document protection, mail merge, compare documents, ODT | WL9, WL10 |

Carried through a DOCX round trip but not editable: equations, charts, SmartArt, WordArt, embedded objects,
content controls, citations and bibliography, index, watermarks. Not supported and not carried: macros, ActiveX,
rights management, digital signatures (a signature cannot survive an edit anyway).

**Not a goal: co-editing.** Several people editing one document at the same time is not wanted (owner,
2026-12-15). Review happens by turns, with comments and tracked changes.

**Not a goal: Word's exact line and page breaks.** Word itself does not keep them across machines (fonts,
printer metrics, version). The goal is the same content, the same formatting vocabulary and the same pagination
*rules*: a document imported from Word reads and prints as the same document, with breaks that may fall a line
earlier or later.

## 3. Where Ember stands

| Area | Today (2.1.0-SNAPSHOT) | Gap to Word level |
| --- | --- | --- |
| Document model | immutable `Document` (nodes by id, one root, derived parent index), five-stage validator, seven operations with change set and position mapping | no place for document-wide definitions or for text outside the body: everything reachable from the one root is body content |
| Character formatting | open typed marks; `MarkSet` holds one value per `MarkId`; five payload-free marks (strong, emphasis, underline, strike, inline code) | no marks with values in the standard set; no mark descriptors (the rule "inline code displaces the others" is hard-coded in `StandardMarks.add`); no explicit "off" against a style |
| Paragraph formatting | `ParagraphNode(id, children)`, `HeadingNode(id, children, level)`: no attributes | everything: alignment, indents, spacing, tab stops, borders, keep rules |
| Styles | none | style sheet, inheritance, resolution, style-aware commands |
| Lists | `ListNode(kind, start, tight)` with nested items | numbering definitions, multilevel formats, numbered headings, restart and continue |
| Tables | rows; cells that hold blocks; header flag; column alignments (GFM level); cell selection | widths, borders, shading, merged cells, row properties, table styles, repeated header rows |
| Pictures | inline atom with a media reference and a pixel size | crop and rotation carried; floating with wrap (later) |
| Breaks | soft and hard line break, thematic break | page break, column break, section break |
| Layout | one continuous flow, laid out by CSS in the browser and by `TextFlow`s in a `VBox` on JavaFX (spike S-FX1) | pages, sections, columns, header and footer areas, note areas, keep rules, print |
| Overlays | code highlighting through the CSS Custom Highlight API with its own scheduler; a table selection view | a general decoration layer; spelling; search; comment ranges |
| Review | none | comments, tracked changes |
| Formats | JSON (versioned envelope, migrations, unknown-node policy); semantic HTML with a closed attribute list (no `style`); Markdown (CommonMark and GFM tables); clipboard fragments | formatting in JSON and HTML; DOCX; paste from Word |
| History | a pair of snapshots per entry, restored through a document diff | works as it is; one path that is linear in the document can go (5.11) |
| Co-editing | `Origin.Remote` as a placeholder | not wanted (owner, 2026-12-15); the placeholder stays as it is |
| Commands and UI | commands by identity with prioritized handlers; browser toolbar and dialogs (`ember-toolbar`); a form control with a Markdown value | many more commands; one action model for two toolbars; style gallery, dialogs, ruler, panes; a document control |
| Platforms | headless half cross-built for JS and JVM (FX0, FX2a, FX2); browser surface complete; JavaFX surface in progress (FX3 to FX6) | every addition below lands on both |

Appendix A lists the gaps by file.

## 4. Principles

1. **The document stays the single source of truth, and it stays typed.** No CSS strings, no raw OOXML and no
   HTML as the editing model. What Ember does not understand may be carried as an inert, opaque payload; it is
   never interpreted and never becomes a second model.
2. **Persistent things are nodes, or typed values on nodes.** Styles, numbering definitions, sections and
   comments are nodes. So the seven operations, transactions, undo, change sets, JSON codecs and validation work
   on them without anything new.
3. **Derived things are never stored as truth.** List labels, heading numbers, note numbers, page numbers, the
   entries of a table of contents, resolved formats and the page layout are functions of the document (and, for
   pages, of measurements). An export may write cached results where the target format expects them; Ember does
   not read them back as truth.
4. **Headless first, on both platforms.** Every model, resolver, index, composer and codec lives in a cross-built
   module with tests on JS and JVM. A view is the last thing a feature gets, never the first.
5. **One vocabulary for direct formatting and for styles.** A style is made of the same marks and properties a
   user applies directly. There is no second formatting language.
6. **Layout is a pure function** of document, formats and measurements. The platform measures and draws; it does
   not decide where a page ends.
7. **Additive for today's users.** The content profile (Markdown, HTML, forms) keeps its API after the one step
   to 3.0, its JSON byte for byte, and its bundle size within a guarded budget. Word-level features live in
   their own modules and their own profile.
8. **Loss is reported, never silent.** Every export to a poorer format and every import from a richer one returns
   what it could not carry, as the HTML import does today (`HtmlLoss`).
9. **One extension mechanism for our features and for anyone's.** Every Word-level feature is an `Extension`
   with node types, marks, properties, fields, transforms and commands. Nothing is special-cased in the core
   beyond the additions of section 6.

## 5. Architecture

### 5.1 Overview

```text
 Document (immutable, validated)
 ├─ head   style sheet · numbering · first section · comment threads · settings · preserved parts
 └─ root   body story: blocks, runs with marks
           owned stories: notes under their reference, headers and footers under their section

      │  operations · transactions · transforms · history                              (as today)
      ▼
 headless, cross-built (JS and JVM)
   FormatResolver     style chain + direct formatting       →  resolved block and run formats
   derived indexes    numbering, outline, notes, style use  →  labels, numbers, "who uses this style"
   DecorationSet      ranges, widgets, margin items         →  mapped through every commit
   PageComposer       resolved formats + measurements       →  PageLayout: pages → areas → fragments
 ───────────────────────────────────────────────────────────────────────────────────────────────────
 platform             browser                               │  JavaFX
   flow view          DOM in one contenteditable            │  column of TextFlows       ── measure ──▲
   page view          DOM fragments in page boxes           │  clipped TextFlow fragments
   painters           Highlight API + overlay layer         │  Path overlay
   input              beforeinput, composition              │  key and input-method events
                      → intents → commands                                              (as today)
```

Everything above the line is headless: new modules, or additions to modules that are already cross-built.
Below the line, the flow view and the input exist today in the browser and are being built for JavaFX (FX3,
FX4); the page view and the painters are new on both.

### 5.2 Document structure: stories, the head, sections, notes

```text
Document
├─ head: HeadNode
│   ├─ StyleSheetNode ── StyleNode*
│   ├─ NumberingNode ── NumberingDefinitionNode*
│   ├─ SectionNode                                   page setup of the first section
│   │    ├─ HeaderFooterNode(Header, Default) ── blocks          ← a story
│   │    └─ HeaderFooterNode(Footer, Default) ── blocks          ← a story
│   ├─ CommentsNode ── CommentThreadNode* ── CommentNode* ── blocks   ← each comment is a story
│   ├─ SettingsNode, MetadataNode
│   └─ PreservedPartNode*                            parts of an imported file, carried uninterpreted
└─ root: RootNode                                    ← the body story
    ├─ HeadingNode ── TextNode
    ├─ ParagraphNode ── TextNode, NoteNode ── ParagraphNode ── TextNode   ← a note: a story under its reference
    ├─ SectionNode ── HeaderFooterNode*              the next section starts here
    ├─ TableNode ── …
    └─ ParagraphNode ── …
```

#### 5.2.1 Stories

A *story* is a flow of blocks that is edited and laid out on its own: the body, one header, one footnote, one
comment. Three small concepts carry it.

- **`StoryNode`** (marker trait, `ember-rich-text`): an element whose children are the blocks of a story. It
  isolates the way a table cell does today (`IsolatingElementNode`): a range selection has both ends in one
  story, Backspace at its start does not merge outwards, caret movement stops at its edges.
- **`OpaqueElementNode`** (marker trait, `ember-core`): an element that the flow around it treats as one unit and
  never descends into. A `NoteNode` is an opaque inline element (its paragraph sees one atom-like thing); a
  `SectionNode` is an opaque block. `InlineContent.validate`, which today rejects any block below inline
  content, stops at an opaque element. Spike S-WL1 found that "isolating" and "opaque" are two properties and
  that editing has to ask for both: a table cell isolates and is walked through, a note isolates and is passed
  as one unit, like a picture (F-WL1-5).
- **`Flow`** (API, `ember-rich-text`): `storyOf(node)`, the runs and blocks of a story in order, `previousRun`,
  `nextRun`, first and last caret position. It walks siblings and parents and stops at story edges and opaque
  nodes. It replaces the whole-document scans the JavaFX spike found (F-FX1-4: `TextEditing.runsOf` behind
  `previousRun`, and `RangeFormatting.runOrder`). The first beneficiary of this change is therefore typing speed
  in long documents, on both platforms and before any Word feature exists. Spike S-WL1 built it (appendix E):
  seven text walks of the rich-text profile moved onto it, and besides the functions named here it needed the
  ones that start at a boundary between blocks (`runAtOrAfter`, `runAtOrBefore`, `storyOfPoint`) and
  `runsBetween` for a range (F-WL1-4).

A node can be both at once: a `NoteNode` is opaque to its paragraph and is the root of the note's story. The
transform that keeps a block under the root today (`RootNeedsBlock`) generalises to every story. The schema says
what a story may contain: no note inside a note, a header or a comment, and no section break outside the body.

Stories are owned through parent and child, not through references. Copying a paragraph copies its footnotes;
deleting a section break deletes its headers; undo brings them back; there is no reference table that could go
out of step.

A view can mount a projection at any story root, not only at the document root. The page view mounts note
stories in the note area of the page their reference falls on and header stories in each page's header area;
the flow view lists notes after the body and shows comments in a panel. Search, spelling and export iterate
`Flow.stories(document)` instead of the subtree of the root. The platform-neutral projection that FX3 is
building (`KeyedProjection` in the new module `ember-view`) mounts at the document root; mounting at a given
node is the addition (C-WL10).

#### 5.2.2 The head

Document-wide definitions need a home that is part of the document but not part of the body.

| Option | How | Verdict |
| --- | --- | --- |
| **H1 second root** (taken, D-WL4) | `Document.headId: Option[NodeId]`; a core `HeadNode` whose children are head parts; "reachable" means from the root or from the head | one generalised invariant in the core. All code that walks from `rootId` is untouched by construction. Head parts are ordinary nodes for operations, undo and JSON |
| H2 pinned first child of the root | a `HeadNode` as child 0 of `RootNode` | no core change, but every walk over the body must skip it: `caretAtStart`, `runOrder`, `RootNeedsBlock`, the Markdown and HTML exports, every third-party extension. Mistakes would be silent |
| H3 typed fields on `Document` | `document.styles`, `document.numbering`, … outside the node graph | new operations, change-set kinds, history handling and JSON sections per field: a second model beside the first |

How a head comes to exist: `Document.build(schema, rootId, nodes, headId = None)`. A document without a head
stays valid forever; the content profile never has one. The Word profile *adopts* a document before a session
starts: a pure function adds a head with the default style sheet. Inside a session the head therefore always
exists, no operation ever creates or removes a root, and the engine protects the head exactly as it protects the
root today (`RootIsImmovable`). The JSON envelope gains one optional key, `"head"` (section 6.2).

| Head part | Content | Module |
| --- | --- | --- |
| `StyleSheetNode` → `StyleNode`* | styles (5.3.4) | format |
| `NumberingNode` → `NumberingDefinitionNode`* | numbering definitions (5.4) | list |
| `SectionNode` (exactly one) | page setup, headers and footers of the first section (5.2.3) | section |
| `CommentsNode` → `CommentThreadNode`* → `CommentNode`* | comment threads (5.9) | review |
| `SettingsNode` | default tab stop, default language, odd/even headers, compatibility flags | format, section |
| `MetadataNode` | title, author, keywords, custom properties | field |
| `PreservedPartNode`* | parts of an imported file that Ember carries without interpreting (5.10) | docx |

A clipboard fragment is itself a `Document` today, with a synthetic root. It simply gains a head too, carrying
the styles, numbering definitions and comment threads the copied content uses. Pasting merges them by id, the
way Word brings styles along.

#### 5.2.3 Sections

A section is a stretch of the body with its own page setup. Three shapes were considered.

| Option | How | Verdict |
| --- | --- | --- |
| S1 section containers | root → `SectionNode`* → blocks | changes the shape of every body; all code that expects blocks under the root must learn a level; Markdown and HTML have no such level |
| S2 Word's shape | section properties as a property of the section's last paragraph; the last section's on the body | hidden coupling: deleting a paragraph mark silently changes the page setup of the text before it. Word users know the surprise |
| **S3 start markers** (taken, D-WL6) | a `SectionNode` is an opaque block between blocks and says "a new section starts here, with this page setup"; the first section's node lives in the head | the body of a document without section breaks is unchanged; deleting a marker merges the section into the one before, which keeps the setup the reader sees above. Mapping to DOCX is a shift by one position (appendix B) |

`SectionNode` is allowed only as a child of the root (Word allows section breaks only at body level as well)
and once in the head. Its properties are a `FormatSet` (5.3.2) with the page vocabulary: page size, margins,
header and footer distance, gutter, columns, how the section starts (next page, continuous, odd or even page),
page-number format and restart, "different first page", vertical alignment, note placement. Its children are
`HeaderFooterNode(role, variant)` stories, role header or footer, variant default, first or even. A missing
variant inherits from the section before, as in Word. In the flow view the marker shows as a labelled line; in
the page view it is the boundary itself.

#### 5.2.4 Notes

`NoteNode(id, children, kind, marks)` is an opaque inline element with kind footnote or endnote. Its children
are the blocks of the note. The reference mark the reader sees is the node itself; the number is derived
(`NoteIndex`), never stored. The alternative, note bodies in the head referenced by id as in DOCX, needs
reference integrity on every copy, cut, paste, delete and undo, and was rejected for that reason (D-WL7). DOCX
import and export translate between the two shapes.

### 5.3 Formatting

#### 5.3.1 Runs: marks with values, descriptors, an explicit "off"

Marks stay what they are: open, typed values, one per `MarkId`, compared by value. Three additions.

**Marks with values.** `FontFamily`, `FontSize`, `TextColor`, `Highlight`, `VerticalPosition` (superscript,
subscript), `AllCaps` and `SmallCaps` (two marks, F-WL5-7), `CharacterSpacing`, `Language`, `Hidden`, `NoProof`,
`CharacterStyle(StyleId)`, and detail for the existing ones (`UnderlineStyle(kind, colour)` beside `Underline`).
The model supports this already: `MarkSet` replaces an earlier value of the same `MarkId` with the later one.
Only the vocabulary and its codecs are missing.

**Mark descriptors.** One `MarkType` per mark, contributed through `ExtensionContributions.marks`.

| Field | Meaning | Today |
| --- | --- | --- |
| `kind` | `Semantic` (strong, emphasis, inline code), `Format` (font, colour) or `Annotation` (comment reference, tracked change) | implicit |
| `inclusive` | whether typing at the end of the marked range continues the mark | always yes |
| `excludes` | marks that cannot coexist with this one | hard-coded for inline code in `StandardMarks.add` |
| `resolution` (new with S-WL5, F-WL5-3) | how the values of several levels become one: `Override`, the later level stands (every mark with a value, underline), or `Toggle`, the levels are combined as ECMA-376 17.7.3 says (bold, italic, capitals, small capitals, strike, hidden) | does not exist: nothing is inherited |
| codecs, presentation | JSON, HTML and CSS, DOCX; how the mark shows on each platform | spread over `MarkSupport` and the views |

Annotation marks are never displaced by another mark and are not picked up by "copy formatting". Inline code
keeps displacing format marks, now because its descriptor says so. A mark without a descriptor stays legal and
behaves as today (format, inclusive, no exclusions), so third-party marks keep working.

**An explicit "off".** A presence-only mark cannot say "not bold" inside a style that is bold. `MarkOff(target:
MarkId)` says it. It has a mark id of its own, made from its target's, so that code which asks for the mark
does not find the "off", and a set never holds a mark and its "off" together (F-WL5-3). On a run "off" is
absolute. In a style it is the value of that style and no more, which for a toggle mark is weaker than it
sounds: it hides the bold of the style's parents and does nothing against another level (F-WL5-4). An "off"
against a mark with a value is refused by the validator (F-WL5-12). Toggle commands become style-aware: the
wanted state is the opposite of the *resolved* state;
if the inherited value already equals it, the direct mark or its `MarkOff` is removed, otherwise one of the two
is added. Without styles nothing is inherited, `MarkOff` never appears, and the commands behave exactly as
today. The inherited value reaches `ember-rich-text` through a small `MarkResolver` SPI, injected the way
`TextBoundaryService` is today; the default resolver inherits nothing.

Inline atoms and opaque inline elements may carry marks as well (`MarkedNode`): a tracked insertion of a
picture, a comment on a field, the character format of a footnote reference.

#### 5.3.2 Blocks: `FormatSet`

Block formatting needs many properties (Word's paragraph properties alone are nearly forty), most of them unset
on most paragraphs, all of them inheritable from styles. Three shapes were considered.

| Option | How | Verdict |
| --- | --- | --- |
| F1 fields on each node | `ParagraphNode(id, children, alignment, indent, …)` | every new property is a breaking change of a case class, on every node type that needs it |
| F2 one closed record | `ParagraphFormat` with forty `Option` fields | one break per added property; other extensions cannot add a property; "unset" and "inherit" need care in every field |
| **F3 open typed set** (taken, D-WL1) | `FormatSet` of `FormatProperty` values, one per `PropertyId`: the twin of `MarkSet` | one break in total. Afterwards a new property is a new type with a codec and a presentation, contributed by an extension. Unknown properties can be preserved |

```scala
// ember-core
trait FormatProperty:
  def propertyId: PropertyId
  def over(earlier: FormatProperty): FormatProperty = this   // tab stops add up instead (S-WL5)

final class FormatSet private (private val byId: Map[PropertyId, FormatProperty]):
  def get[P <: FormatProperty](key: PropertyKey[P]): Option[P]
  def updated(property: FormatProperty): FormatSet   // a later value replaces the earlier one
  def removed(id: PropertyId): FormatSet
  def overlaid(later: FormatSet): FormatSet          // the next level of the hierarchy (S-WL5)
  def isEmpty: Boolean

trait FormattedNode extends EditorNode:
  def format: FormatSet
  def withFormat(format: FormatSet): EditorNode

// ember-rich-text, the one breaking change per node
final case class ParagraphNode(id: NodeId, children: Vector[NodeId], format: FormatSet = FormatSet.empty)
```

Absent means "inherit"; a present value is direct formatting and overrides the style, including a value that
equals a default (`IndentStart(0)` against a style that indents). All standard block and object nodes gain the
field in the same release (paragraph, heading, quote, list, list item, table, row, cell, code block, picture), so
that 3.x never has to break a node again. Existing commands that rebuild a node must carry the set over:
`BlockFormatting.setHeading` today replaces `ParagraphNode(block, children)` by `HeadingNode(block, children,
level)` and would drop it; it becomes descriptor-based (`withFormat`).

The paragraph vocabulary of the first release:

| Group | Properties |
| --- | --- |
| Alignment and direction | `Alignment` (start, centre, end, justify), `TextDirection` |
| Indents | `IndentStart`, `IndentEnd`, `FirstLineIndent` (negative for a hanging indent) |
| Spacing | `SpaceBefore`, `SpaceAfter`, `LineSpacing` (multiple, at least, exactly), `ContextualSpacing` |
| Pagination | `KeepWithNext`, `KeepLines`, `PageBreakBefore`, `WidowControl` |
| Tab stops | `TabStops` (position, alignment, leader; a level may add and clear stops) |
| Borders and shading | `BorderTop`, `BorderBottom`, `BorderStart`, `BorderEnd`, `BorderBetween`, `Shading` |
| Structure | `ParagraphStyle(StyleId)`, `OutlineLevel`, `Numbering(definition, level)` (5.4), `SuppressHyphenation` |
| Carried | `DocxExtras` (paragraph properties of an imported file that Ember does not model, 5.10) |

Table, row, cell, section and picture properties are further vocabularies in the same mechanism (5.5, 5.2.3,
5.6).

#### 5.3.3 Typed values

- **`Length`**: an opaque `Int` in EMU (English Metric Units, 914,400 per inch), the unit DOCX drawings use.
  One point is 12,700, one CSS pixel 9,525, one millimetre 36,000, one twip 635: every unit that occurs in DOCX,
  CSS and JavaFX converts exactly, and values compare and round-trip as integers. `Int` reaches about 59 metres,
  which is enough because layout coordinates are relative to a page. (`Long` would be slow on JavaScript.)
- **`Color`**: RGB, optionally with the theme slot and tint it came from, or `Auto`.
- **`FontFamily`**: a name, with optional separate names for East Asian and complex scripts as in DOCX. Never
  written into CSS unescaped.
- **`LanguageTag`**: BCP 47, for spelling, hyphenation and `lang`.
- **`StyleId`**, **`PropertyId`**: opaque strings like `MarkId`.

#### 5.3.4 Styles

```scala
final case class StyleNode(
    id: NodeId,
    styleId: StyleId,            // stable key, kept through DOCX: "Heading1"
    name: String,                // what the gallery shows
    kind: StyleKind,             // Paragraph | Character | Table | List
    basedOn: Option[StyleId],
    next: Option[StyleId],       // the style of the paragraph that Enter creates
    linked: Option[StyleId],     // a paragraph style and its character twin
    block: FormatSet,            // paragraph (or table) properties
    marks: MarkSet,              // run properties
    regions: Map[TableRegion, StyleFormat] = Map.empty  // table styles: first row, banding, …
)
```

A style is a node in the head, so "modify style" is an ordinary `Replace` with undo, change set and JSON. Blocks
and runs refer to a style by `StyleId`, not by `NodeId`: the id survives copy and paste between documents and
the DOCX round trip. A reference to a style that does not exist is not a violation; it resolves like the default
style and is reported as a diagnostic, because pasting must never make a document invalid. (WordprocessingML
gives such a paragraph no style at all. The DOCX import keeps that meaning by creating an empty style for every
id a file names and does not define, F-WL5-11.) A cycle in `basedOn` is a violation, and the resolver ends such
a chain where it would close.

Spike S-WL5 adds three things to the node above (F-WL5-8). A style has a flag that makes it the default of its
type, for everything that names no style; of several the last in the head is it. `block` is the paragraph set:
a table style gives formats to paragraphs, runs and cells at once, and to rows and the table itself, for the
whole table and for each region, so a `StyleFormat` holds one set per target. And a table style has two band
sizes.

`HeadingNode(level)` stays the semantic heading, because Markdown and HTML need it, and implicitly uses the
style `Heading n`; a `ParagraphStyle` property overrides that. Word's outline levels 7 to 9 are paragraphs with
an `OutlineLevel` (D-WL8). The outline, which feeds navigation and the table of contents, is a derived index
over both.

The default template defines the styles a Word user expects (Normal, Heading 1 to 6, Title, Subtitle, Quote,
List Paragraph, Caption, Header, Footer, Footnote Text, Hyperlink, TOC 1 to 3) under Word's own style ids, so
that an exported file behaves natively in Word. A template is nothing but a document whose head is copied.

#### 5.3.5 Resolution

`FormatResolver` is a pure function, shared by both platforms and by the headless exports.

```text
blocks   document defaults → table style, region by region → numbering level, if a style brings the numbering
         → paragraph style chain → numbering level, if the paragraph itself names the numbering → direct
runs     document defaults → table style → paragraph style chain → character style chain → direct marks and MarkOff
```

Each level overrides the one before, property by property. A property may say how it lies over an earlier level
instead (tab stops add up and clear). Numbering stands at two places, which draft 0.6 did not have: a level
that a style brings lies under the paragraph styles, a level that the paragraph itself names lies over them
(F-WL5-5). Toggle marks are not overridden but combined, by the rule of ECMA-376 Part 1, 17.7.3: what the run
itself says stands; otherwise "on" in the document defaults stands; otherwise the mark is on if an odd number of
the three levels table, paragraph and character say so, where a level says what the nearest style of its chain
says. A bold character style in a bold paragraph style is therefore not bold.

Spike S-WL5 built this as a prototype (appendix H): 83 cases resolve the same on Scala.js and on the JVM. Nine
points have two readings, because the standard is silent or because Microsoft's notes say that Word differs
from it (H.2). The resolver has a switch for each, and they stay open until a check in Word decides them
(Q-WL5). The resolver returns closed records for
what the standard views and the composer read (`ResolvedBlockFormat`, `ResolvedRunFormat`) and keeps the open
sets for properties that other extensions contributed. It is memoized by node and style-sheet identity:
documents are immutable, so an unchanged node resolves from the cache.

A style change touches one `StyleNode` and changes how hundreds of blocks look, but the change set lists only
the style node. Derived data therefore gets its own invalidation channel (C-WL5): an index field (`StyleUsage`,
`NumberingIndex`, `NoteIndex`) reports the nodes whose derived data changed in a commit, and the projection and
the composer treat them like changed nodes. Each index is a `StateField` in a session and a pure function of the
document outside one; a property test holds the two equal.

#### 5.3.6 Presentation

Resolved formats reach the two platforms differently, and in both cases typed.

- **Browser and HTML.** `HtmlShape` gains `presentation: Vector[CssDeclaration]`. A `CssDeclaration` has a
  private constructor and is built only from typed values (`Css.textAlign(Alignment)`, `Css.fontFamily(…)`,
  `Css.marginStart(Length)`); there is no way to pass a string through. The closed attribute list keeps
  excluding `style` for everything else. The editor writes declarations with `HostElement.setStyle`, which Scala
  EE UI already has, so no cross-repository change is needed. The HTML export writes them inline, or as classes
  with a generated style sheet when the caller asks for it. Inline is the default and the one a mail composer
  uses (the owner's requirement of 2026-12-15, 5.7.1): mail clients drop style sheets and `<style>` elements,
  so a mail body carries every declaration on its element, with no class and no style sheet. The HTML import
  parses a closed list of CSS properties into typed values and drops the rest, with a loss entry.
- **JavaFX.** The node views receive the same resolved records and set fonts, fills, paddings and alignment on
  their nodes directly.

Markdown has no form for most of this. The Markdown export of a formatted document reports the loss; the content
profile never produces such a document.

#### 5.3.7 Commands

`SetMark` and `ClearMark` for value marks beside the existing `ToggleMark`; `SetBlockFormat` and
`ClearBlockFormat` over the blocks of the selection; `ApplyStyle`, `ModifyStyle`, `CreateStyleFromSelection`;
`ClearDirectFormatting`; `CopyFormat` and `PasteFormat`. Typing marks (`TypingMarks`) work for value marks
unchanged. Enter at the end of a paragraph applies the style's `next`. The state a toolbar shows ("this
selection is 11 pt, mixed fonts") is a pure query on resolved formats.

### 5.4 Lists and numbering

Today a list is structure: `ListNode(kind, start, tight)` holds `ListItemNode`s that hold blocks, nested for
levels. Word's lists are flat: any paragraph may point at a numbering definition and a level, and headings are
numbered through their style.

| Option | How | Verdict |
| --- | --- | --- |
| **L1 structure plus definitions** (taken, D-WL9) | `ListNode` stays the list. A numbering definition in the head gives it its look per level. A block property `Numbering(definition, level)` numbers paragraphs that are not list items: headings ("1.1"), captions, legal numbering | keeps Markdown, HTML and today's list commands; covers Word's cases that are not lists in any structural sense |
| L2 flat lists | drop `ListNode`; every list item is a paragraph with `Numbering` | exactly Word's model, but it breaks the content profile, forces the Markdown and HTML exports to reconstruct nesting, and discards the existing commands |

A `NumberingDefinitionNode` has up to nine levels. A level has a number format (decimal, letters, roman, a
bullet with its character and font, none), a label pattern (`%1.%2.`), a start value, a restart rule, the marks
of the label, the indents and tab of the level, the suffix (tab, space, nothing) and optionally a linked
paragraph style (numbered headings). A `ListNode` names its definition in its `format`; its level is its nesting
depth; `kind` remains the look of a list without a definition. A paragraph inside a list item may not carry
`Numbering` (validator), so there is one way to number any given paragraph. In WordprocessingML a numbered
style names the definition only, and its level is the one that names the style; the import looks that up once,
so that `Numbering(definition, level)` holds the level itself wherever it stands (F-WL5-14).

Labels are derived. `NumberingIndex` maps each numbered block to its counter values and its label text,
incrementally, and reports the blocks whose label changed (inserting an item renumbers the ones after it). Views
draw the label as their own non-editable element. Nothing in the document stores "3.".

DOCX import builds `ListNode` nesting when consecutive numbered paragraphs form a clean nest and uses the
`Numbering` property otherwise (levels that skip, numbered headings, paragraphs their style numbers); a list that
body text interrupts goes on counting where it continues (D-WL151). Export writes both as Word's paragraph
numbering. Word's two-step indirection (abstract
definition, instance, level override) maps onto definitions plus restart and continue.

### 5.5 Tables

Cells already hold blocks, and the cell selection exists. The additions are properties.

| Node | Properties |
| --- | --- |
| `TableNode` | column widths (the grid); table width (automatic, fixed, percent); alignment and indent; borders; default cell margins; table style and which of its regions apply (first row, last row, first column, last column, banding); fixed or automatic layout |
| `TableRowNode` | height (at least, exactly); "may break across pages"; "repeat as header row" |
| `TableCellNode` | borders, shading, margins, vertical alignment; `ColumnSpan`, `RowSpan`, `Covered` |

Merged cells use **covered cells** (D-WL10): the grid stays rectangular and every row has one cell per column.
The first cell of a merged area carries the spans; the cells it covers stay in place, empty and marked
`Covered`. The alternative, rows of unequal length as in HTML, makes every table command and the cell
selection compute the grid before they can do anything. With covered cells `TableSelection`
and `TableCommands` stay valid as they are, and merge and split become property changes plus moving content.
The HTML export skips covered cells and writes `colspan` and `rowspan`; DOCX has the same idea in `gridSpan` and
`vMerge`.

The existing `header` flag and the column `alignments` (GFM) stay and act as defaults below the properties. A
table style is a `StyleNode` of kind table; its regions feed the resolver before the paragraph styles (5.3.5).
Five of the nine open questions of S-WL5 are about regions: their order, what a table switches on when it says
nothing, the corners, where the bands begin to count, and what a table style inherits (F-WL5-9).
Column widths are resolved once per table (automatic layout needs the platform's measurement) and shared by all
page fragments of the table.

### 5.6 Inline objects, fields, references

- **Tab** stays the character U+0009 inside text, so plain-text copy stays natural. Views split runs at tabs and
  position them from the resolved tab stops.
- **Breaks.** `BreakKind` gains `Page` and `Column`.
- **Pictures.** `ImageNode` keeps its fields: its source, alternative text, title and size in pixels. What a
  DOCX picture has beyond them, crop, rotation, effects, borders and the anchor and wrap of a floating picture,
  stays in its carrier `DocxDrawing` and is written back (D-WL153, D-WL155); a size as `Length` in the format
  waits for a view that reads it. Since WL9 a picture floats where its format has a `Floating`, and a text box
  (`TextBoxNode`) is an atom of the same kind whose blocks are a story of its own (5.7.10). An imported floating
  picture floats where the profile has pages (D-WL223); elsewhere it is shown inline at its anchor, the anchor data
  carried and the loss reported (D-WL154).
- **Fields.** `FieldNode(id, field: FieldKind, marks, cached)` is an inline atom. Kinds: page number, page
  count, section pages, date and time with a format, document property, style reference (running titles),
  sequence (caption numbers), cross-reference (the target is a `NodeId`; it shows text, number or page), merge
  field, and `Raw(instruction)` for a field code of an imported file that Ember does not compute. A raw field
  shows its cached result and is carried unchanged. Fields that depend on the layout (page number, "page X of
  Y", page references) are rendered from the layout state and are not written into the document while editing;
  `cached` is filled on save and export, for readers that do not compute.
- **Table of contents.** `TocNode(spec)` is a block whose entries are derived from the outline index and the
  layout. The DOCX export writes the field together with its result paragraphs, so Word shows it without an
  update.
- **Bookmarks.** Ember's own references target nodes, so bookmarks are needed only as link targets and for
  DOCX. A bookmark is an inline anchor atom (a pair for a range). Low priority; carried from the first DOCX
  stage.
- **Foreign objects.** Equations, charts, SmartArt and embedded objects of an imported file become a
  `ForeignObjectNode` (block or inline atom). It shows the fallback picture the file carries when there is one,
  otherwise a labelled box, and it is written back unchanged.

### 5.7 Layout and pages

#### 5.7.1 Two views, one pipeline

The flow view, today's continuous view, stays: for the content profile, for small screens, and as what Word
calls web layout. The page view is a second view over the same session. Both read resolved formats; only the
page view runs the composer. Server-side rendering stays a feature of the flow view, because pages need
measurements.

**The flow view is a first-class view, not a fallback.** This is the owner's requirement of 2026-12-15:
"Denkst du daran, das wir für Ember auch einen modus brauchen für JMail also ohne sichtbare Seiten? Als
durchgehende fläche?" On both platforms the flow view shows everything of T1: formatting, styles, lists, tables,
pictures. What it does not show is what only pages have (T2: headers, footers, page numbers, notes at the foot
of a page, columns). In the Word profile the document keeps those and the page view shows them again; the mail
profile has none of them (5.12). An application can

- switch between the flow view and the page view at runtime over the same session, keeping the selection and
  the history (S-WL3 has done it on JavaFX, F-WL3-13); and
- leave the page view out entirely. A mail composer uses the flow view only. It then depends on none of the
  page modules (`ember-section`, `ember-layout`, `ember-page`, `ember-fx-page`) and pays nothing for them in
  bundle size: the flow view and the formatting modules do not depend on them (section 7, and the profile of
  5.12).

```text
Document ──► FormatResolver ──► resolved formats ─┐
   │                                              ├─► block views (platform) ──► BlockMeasurer (platform)
   └──► derived indexes (labels, outline, notes) ─┘                                   │ heights, line and
                                                                                       │ row boundaries
                 sections, keep rules, notes ──► PageComposer (pure, shared) ◄─────────┘
                                                        │
                                                        ▼
                                          PageLayout: pages → areas → fragments
                                                        │
                                                        ▼
                                              page view (platform)
```

#### 5.7.2 The page composer (`ember-layout`, headless)

The composer takes the blocks of a story with their resolved formats, the page geometry of the sections and a
measurer, and returns a `PageLayout`: pages, their areas (header, body columns, note area, footer) and the
fragments in each area (block, part number, range of lines or rows, offset).

It decides: page and column breaks; keep with next, keep lines together, widow and orphan control, page break
before; where a table breaks (between rows, and since WL9 between the lines of a row that may break, D-WL221; a
row that may not and is taller than a page is clipped across pages, D-WL225) and which header rows repeat; the note area of each page (the notes whose references fall on the
lines placed there, continued on the next page when they do not fit); columns; how a section starts (next page,
odd, even, continuous, with blank pages where needed); vertical alignment of a page.

It is pure and deterministic for given measurements, so it is tested headless on JS and JVM with a fixed-metric
measurer and golden files. It is incremental: after a change it restarts at the first affected page and stops as
soon as a page begins with the same block, line and carried state as before. It is time-sliced: the pages in the
viewport first, the rest in idle slices. `onLaidOut(revision)` becomes the third moment after commit and
projection; the page count and page references settle there.

#### 5.7.3 Measuring

```scala
trait BlockMeasurer:
  def height(block: NodeId, width: Length): Length
  def breakPoints(block: NodeId, width: Length): IndexedSeq[BreakPoint]  // line or row boundaries, on demand
```

The composer asks for the height of every block, but for break points only of a block that crosses a page edge.
The platform answers from its own layout: the browser from element rectangles and `Range.getClientRects()`,
JavaFX from the `TextFlow` layout and `LayoutInfo.getTextLines` (JavaFX 25, F-FX1-6). Results are cached by node
identity, resolved format and width.

**Where the browser measures** (spike S-WL2, F-WL2-9 and F-WL2-10). Three rules, each with a failure behind it:

- A block is measured where it stands when it stands whole on a page that the engine is rendering: when it is
  created, and when it is typed in.
- A block that lies on two pages is never joined in the page to be measured. It is laid out a second time, whole,
  in a **measure box**: a hidden element outside the editable host, as wide as a page's body, with the same
  containers around the block (a list item's lines are shorter). Its height, its lines and where each line
  begins in its text come from there; the two elements in the pages keep their text nodes and get the new text
  patched in.
- No rectangle is read in a page whose rendering the engine has skipped (`content-visibility`, 5.7.4). What
  an engine answers there depends on what was read before.

**Where JavaFX measures** (spike S-WL3, F-WL3-6 and F-WL3-8). A paragraph is measured by its own `TextFlow`:
the lines from `getLayoutInfo.getTextLines`, the height from the last line's bottom. A flow that is split
over two pages is laid out whole in each of its fragments, so there is nothing to join and no measure box. Two
rules, each with a failure behind it:

- A container view (list, table, quote) is measured in the scene, after `applyCss` and a layout pass, and not
  from its preferred height before them: a list measured outside the scene came out 2 px shorter than the same
  list in it, and the difference depended on what had been laid out before. A container measured too early is
  measured again in the next pulse.
- The cache needs a key that changes with the view. A text block has one (`renderCount` and its style); FX3's
  container views have none, so the spike keeps a container's height until a commit touches a node inside it
  and drops all of them on a change of style. WL5 gives container views a render counter of their own.

**Line breaking stays with the platform.** The seam is a `ParagraphLayouter` SPI whose default asks the
platform. A later pure implementation over font metrics would give identical lines in the browser, on JavaFX
and on a server, at the price of an own shaper (feasible for simple scripts, not for complex ones) and of
rendering every line at fixed positions. This plan does not build it: identical pages are not required for 3.1
(Q-WL4).

#### 5.7.4 The browser page view

| Option | How | Verdict |
| --- | --- | --- |
| P1 CSS multi-column | one flow in a multi-column container whose columns are the pages; the browser fragments the content | wrapping columns into rows (`column-wrap`) exists in Chrome 145 only; no place for headers, footers and footnotes; keep rules limited to what CSS offers |
| P2 spacers | keep the flow DOM and push blocks to the next page with spacer decorations | breaks only between blocks: a paragraph cannot split, so pages end ragged. A fallback, not Word level |
| **P3 fragments** (taken, D-WL12; holds in three engines, S-WL2) | page boxes are real elements inside the one editable host; each area holds fragment elements in document order; a paragraph that crosses a page is two fragment elements with its text partitioned between them | line-level breaks with native text, native selection, native spell check and native accessibility. The cost is in the position map and in re-fragmenting after edits |
| P4 canvas | draw everything, as Google Docs has done since 2021 | needs an own shaper, line breaker, selection, input-method bridge and a parallel accessibility tree. Years of work, and JavaFX could not share it |
| P5 own surface with EditContext | decouple input from contenteditable | EditContext exists in Chromium only (Chrome 121; not Firefox, not Safari) |

How P3 works:

- **One editable host stays.** Contenteditable remains what it is in Ember, an event source. Native selection
  can span pages because all fragments are in the same host. Page gaps, page chrome and the read-only header and
  footer copies are `contenteditable="false"`.
- **One node, several elements.** `DomPositionMap` already asks the projection for positions. The projection
  learns that a node may have several fragment elements, and `TextRunElement` that it may show a sub-range of
  its run. Nothing above the projection changes: commands and selection keep working on model points. S-WL2
  settles the shape for the browser (F-WL2-3): a block keeps **one view, and the view has parts**, one per page;
  a run that crosses the edge is shown by one span in each part, and each span knows its range of the run. The
  offset at the edge is then two places in the DOM, the end of one page's last line and the start of the next
  page's first, and the **affinity** a `Point` already has says which. S-WL3 settles the same for JavaFX.
- **Splitting a paragraph.** The split offset is a line boundary found with range rectangles, in the measure
  box (5.7.3). The halves lay out like the whole with no first-line indent and no space before on a continuation
  fragment, and with `text-wrap-style: stable`, so that the lines before the split do not depend on the text
  after it (Chrome 130, Firefox 124, Safari 17.5). For a justified paragraph `text-align-last: justify` on the
  fragment that continues is **not enough**: its last line ends with the space at which the paragraph's line
  broke, the last line of a block does not hang that space, and the line ends one space short of the right edge
  in Chromium and Firefox (F-WL2-7). The style sheet makes that line not the last one instead: a generated box
  of full width and no height follows the text, the fragment's own line height is 0 and its runs carry the line
  height. Nothing of it is in the DOM. Document white space is never made collapsible: Chromium's input method
  removes a collapsed space next to the caret.
- **Composition is protected.** No re-fragmenting while an input method composes (the protection exists today).
  The paragraph being composed may overflow its page box until the composition ends; the page clips at its own
  edge and not at its body, so the overflow shows in the bottom margin. S-WL2 adds four rules (F-WL2-8): a
  selection is removed by the document at the key of the input method (key code 229), before the composition
  begins, because what the engines do themselves over a selection across two elements is not usable; nothing is
  written to the DOM or to its selection from within `compositionstart`; a composition whose end was never told
  is ended by the next key that is not the input method's; and whatever the browser wrote into other blocks
  while it composed is put back from the document. WL5 adds two: a block the browser gave another shape while
  it composed (an element added or removed, a stray character beside the runs) is built again from the document
  even where the composition changed it, and a composition whose end the view or the repair had to build again
  leaves the editor ready for the next key (D-WL128, D-WL129).
- **Tables and containers.** A table that crosses a page is one `<table>` per fragment with the same fixed
  column widths; repeated header rows are non-editable copies. Lists and quotes repeat their container chain per
  fragment; labels are drawn by Ember, so nothing depends on the browser counting list items.
- **Caret across a page edge.** Native movement, and it holds in the three engines (F-WL2-4): up and down keep
  the column between the last line of a page and the first of the next, Home and End stay on their line, Shift
  extends over the edge. Left and right make one stop more than inside a paragraph, because the offset at the
  edge is two places; the view may take that stop out at the key. Ember's own visual-line logic is not needed
  in the browser (XT-WL6 is withdrawn for it).
- **Mouse.** Clicks, Shift+click and a drag over pages are native and hold. Two things the view does itself
  (F-WL2-5): a triple click selects the fragment on the clicked page and not the paragraph, and a click beside
  the text (in a page margin, between two pages, on a header) lands differently in every engine.
- **The clipboard reads the document.** The text the DOM gives for a selection across an edge has a line break
  where the page ends (F-WL2-6). Ember's clipboard takes its text from the model already; the page view makes
  that a necessity, and the browser's own find-in-page will not find a phrase across an edge.
- **Patching pages.** After a change only elements that do not stand right are moved, each in one step and the
  page behind first, so that nothing is out of the DOM in between: to take an element out, even to put it back
  at once, moves the selection out of it and costs it the browser's spelling marks. Pages further behind follow
  in slices; a slice reads the DOM's selection into the document before it writes and writes it back after
  (F-WL2-11).
- **Off-screen pages.** `content-visibility: auto` on page boxes keeps the DOM and skips its rendering (Chrome
  85, Firefox 125, Safari 26). S-WL2 measured what it is worth and what it costs (F-WL2-9). Worth: in Chromium
  a change of the selection costs 0.5 ms with it and 6 to 7 ms without at 300 pages, which is most of a
  keystroke; in Firefox and WebKit it makes no difference. Cost: three rules. The property is **never changed
  while the editor runs**, but around a composition (below), not to measure and not to keep the caret's page awake: Chromium skips a page for a
  moment when it gets `auto` back, and an input method that starts then, or an ArrowUp into that page, goes
  astray. Rectangles are not read in skipped pages (5.7.3). The case S-WL2 left open is closed in WL5: an input
  method that starts over a selection on pages that are off screen lost its text in Chromium, with the property
  and not without it, because the page that held the selection stops being relevant to the engine once the
  document has made the selection a caret. The pages the selection stands on at the input method's key are
  kept rendered until the composition has ended and is laid out, and given back a frame later (D-WL128): the
  property changes before the composition and after it, never within. Removing off-screen pages from the DOM is held back for measured need, because it costs the
  browser's find-in-page and far selections. Where `Element.moveBefore` exists (Chrome 133, Firefox 144, not
  Safari) a fragment moves to another page without losing its state; it is used where present and never
  required.

Spike S-WL2 tested these points in Chromium, Firefox and WebKit (appendix F). P3 holds in all three; P2 is not
needed as a fallback in any of them. The owner's hand test with real input methods found no fault (appendix F).

#### 5.7.5 The JavaFX page view

A page is a region with its areas; a fragment is a node in an area. A paragraph that lies on one page is one
`TextFlow`, as in FX3. A paragraph that crosses a page edge is shown by two `TextFlow`s with the *same* content,
each clipped and shifted to its range of lines. Partitioning the text as in the browser would be wrong here:
`TextFlow` has no way to justify the last line of a partial paragraph and no notion of a continuation, while
laying the whole paragraph out in both flows keeps every line identical. Caret, hit test and range shapes come
from the fragment that shows the line (`getCaretShape`, `getHitInfo`, `getRangeShape` of JavaFX 25, behind the
position map of FX3). Tables use FX3's table view per fragment with shared column widths. FX3's viewport cull
applies to pages instead of blocks.

Spike S-WL3 built this on JavaFX 25 and it holds (appendix I). What the spike settles:

- **One block, one view, and the view has fragments** (F-WL3-3), the same shape as in the browser.
  `FxTextBlock` keeps its `TextFlow` as the source and gets one mirror flow per further page; every change of
  text or style is copied to the mirrors, so all flows of a block lay out the same lines. A fragment knows its
  range of lines and answers caret, hit and range shapes clipped to them. The offset at a page edge is two
  places, and the affinity of the `Point` says which; `fragmentAt(index, atLineEnd)` picks it. A hit in a gap
  between pages or in a margin goes to the nearest fragment. Commands, selection, history, clipboard and FX4's
  input needed nothing new: Left and Right make no extra stop at the edge, because the view answers the
  affinity itself.
- **A fragment is placed on whole pixels** (F-WL3-7). A page at a fractional x makes JavaFX resample the
  glyphs, and the line after an edge differs from the same line in the flow before it in a fifth of its pixels.
  Page boxes and fragment offsets are snapped; at a zoom, to whole device pixels.
- **Containers are not mirrored.** A JavaFX node has one parent, so a list or a table cannot be shown twice
  by the same view. In the spike they stay whole on one page (clipped when taller). Dividing them needs a
  container view per fragment over the same nodes, as planned above for tables; that is WL5 work, and S-WL3
  did not try it (F-WL3-5).
- **A composition flows over the edge while it runs** and the pages are composed again when it ends, as in the
  browser. Both flows show the composed text, because the mirrors follow the source (F-WL3-4).
- **Printing prints the page nodes** that are on screen (5.7.7), so the printed pages are the screen's pages by
  construction (F-WL3-11).

#### 5.7.6 Stories on pages

- **Headers and footers.** One story per section and variant is shown on every page of the section. Each page
  gets its own read-only projection of the story, because page-dependent fields differ per page. Activating a
  header (double click or command) makes that page's instance the live one: the selection moves into the story,
  the position map registers that instance, and the copies on the other pages follow each commit.
- **Notes.** A note story is projected into the note area of the page its reference falls on. A long note
  continues in the next page's note area, as a fragment like any other block.
- **Comments.** Balloons in the page margin (margin decorations plus a mounted comment story), or a panel.

#### 5.7.7 Print and PDF

- **Browser.** The pages exist as boxes, so printing is a print style sheet: `@page` with the page size and no
  margin, one box per sheet. Before printing, the composer finishes all pages. PDF is the browser's "save as
  PDF".
- **JavaFX.** `PrinterJob`, one `printPage` per page node; PDF through a PDF printer. S-WL3 printed one and
  three pages this way to "Microsoft Print to PDF" (F-WL3-11). `JobSettings.setOutputFile` names the file, so
  no dialog is needed; the page layout is A4 with no margins, and each page node is scaled from 96 to 72 per
  inch for its print. Two things the view does: it moves the page node to the origin while it prints, because
  a printed node keeps its place in its parent (pages two and three came out blank before), and it makes a page
  that the cull has hidden visible for its print. The PDF holds the text as text, with its fonts embedded.
- **Server, without a UI.** This needs a measurer without a platform, which is the pure `ParagraphLayouter` of
  5.7.3 plus a PDF writer (for example Apache PDFBox on the JVM). Not in this plan's releases; Q-WL6.

#### 5.7.8 Fonts

A `FontCatalog` SPI answers which families exist, what substitutes a missing one, and when a font has finished
loading (the browser lays out again on `document.fonts` events). A document names fonts and never embeds them.
For documents that come from Word, metric-compatible open fonts keep line breaks close to the original: Carlito
for Calibri, Caladea for Cambria, the Liberation families for Arial, Times New Roman and Courier New. Shipping
them is the application's choice (Q-WL7); their licences are open, to be checked per font before bundling.

#### 5.7.9 Performance

Targets, accepted in WL5 on the reference machine: typing in a 300-page document stays within one frame for the
visible page; the rest repaginates in the background; opening shows the first page before the whole document is
measured (estimated heights first, refined in slices, the page count settling as it does in Word).

Mechanisms: the measurement cache; the composer's restart-and-converge; time slicing; `content-visibility` in
the browser and the viewport cull on JavaFX; incremental labels and resolved formats (5.3.5); and model paths
that are no longer linear in the document (5.2.1, 5.11). Benchmarks follow the owner's rule: one load run at a
time, announced, `LOADRUN.lock`.

What spike S-WL2 measured for the browser, with a composer that is not incremental yet (appendix F): at 301
pages a keystroke in the middle costs 1 to 1.6 ms of script in a paragraph on one page and 3.5 to 5.6 ms in a
paragraph on two pages (medians, the three engines), and about 1 ms of rendering after it; Enter in the middle
10 to 15 ms; the first page shows 124 to 170 ms after the navigation starts and all pages stand after 0.33 to
0.86 s. The targets are within reach with the mechanisms named.

What spike S-WL3 measured on JavaFX, with the same composer, on the P-cores (appendix I, F-WL3-12): at 312
pages a keystroke costs 5.7 ms from the key event to the end of the layout pulse in a paragraph on one page
and 5.7 to 6.9 ms in a paragraph on two pages (medians; 10 to 11 ms at the 95th percentile), of which 3.2 to
4.5 ms is composing all pages again; at 11 pages 2.1 to 2.5 ms. Enter at an edge costs 10 ms, a change of the
selection 3.5 to 4.4 ms, most of it again the composer, which the spike also runs when only the selection
changed. The first page shows 2.5 s after the application starts at 312 pages, of which 1.7 s is building the
document and the editor and 0.27 s the first composition of 2,525 units. Typing stays within one frame on
JavaFX as well; the composer's restart-and-converge (5.7.2), and composing only after a change of the
document, take the part that grows with the document.

What WL5 measured (appendix O), under the lock with an efficiency core kept awake (D-WL117), 300 sections: a key
in the middle of 320 pages costs Chromium 6.9 to 9.5 ms from its event to the end of its frame, Firefox 9 ms, and
WebKit 15 ms of the key's task, whose frame clock ticks every 30 ms under automation (D-WL118); on JavaFX, at 309
pages, the key's work is 2.2 to 2.7 ms (D-WL124). Before WL5.6 the same key cost Chromium about 124 ms: the
listeners of each commit did work in the size of the document, which they now keep per state or limit to what the
commit touched (D-WL119 to D-WL122). The flow view, not a target here, costs Chromium 13 ms and JavaFX 5.7 ms
(F-WL5P-2).

#### 5.7.10 Advanced layout (WL9)

WL9 adds what section 2 put under "later" for pages. Every part of it is an addition to 3.2: new property types, a
new node, new pure functions beside the composer and new layers of the page views. No case class that 3.2 has gains
a field, as TASTy-MiMa guards 3.x (6.2): what `PageLayout` does not hold is computed next to it, from its pages and
the measurer (D-WL215), and the composer learns of floating objects through a trait a measurer may also be
(D-WL220).

| Feature | Model | Layout | Views | DOCX |
| --- | --- | --- | --- | --- |
| Line numbers | `LineNumbering(countBy, start, distance, restart)` in a section's format, beside `PageSetup` and inherited as D-WL79 says (`LineNumbering.of`); `SuppressLineNumbers` on a paragraph | `LineNumbers.of`: per page the numbered lines with their column, top and number (`LineLabel`), counted column by column from the measurer's lines: those of the body's paragraphs, headings and list items, not of tables, notes, headers, footers and text boxes (D-WL217) | a layer of each page beside its columns, never edited and hidden from assistive technology, in the browser; chrome of the page on JavaFX; both in the font of the document's defaults. Word's Line Numbers list and "Suppress for Current Paragraph" in the Layout group | `w:lnNumType`, whose start counts from 0 (D-WL216), and `w:suppressLineNumbers` |
| Hyphenation | `Hyphenation(auto, zone, limit, caps)`, the document's own on the first section's setup (D-WL219); `SuppressHyphenation` of `ember-format` on a paragraph | none: line breaking stays with the platform (5.7.3) | the browser's page view hyphenates natively in the document's language, a part that ends inside a word shows its hyphen; JavaFX has none (section 8: waits), the flow views do not hyphenate (D-WL218). The Hyphenation list in the Layout group | `w:autoHyphenation`, `w:hyphenationZone`, `w:consecutiveHyphenLimit` and `w:doNotHyphenateCaps` in the settings; `w:suppressAutoHyphens` |
| Floating pictures | `Floating(horizontal, vertical, wrap, distances)` in an `ImageNode`'s format: the picture stays an atom of the paragraph that anchors it. The text keeps above and below it, never beside it (D-WL222) | a `FloatMeasurer` gives the bands of each block's floating objects, which the composer keeps free of text; `Floats.boxes` replays a column and says where each object stands on its page (D-WL220) | a layer of each page over or under the text; in the line the picture is a stand-in without a size, on both platforms. The flow views keep it in its line. Word's Wrap Text and Position lists in the Layout group (D-WL224) | `wp:anchor` with `wp:positionH`, `wp:positionV`, the wrap, its distances and `behindDoc`; the file's anchor kept while it says the same, and a picture turns between `wp:inline` and `wp:anchor` (D-WL223) |
| Text boxes | `TextBoxNode(width, height, children, format)` in `ember-section`: an atom of its paragraph whose blocks are a story of their own, as a note's are, floating through the same `Floating`; `SectionCommands.InsertTextBox` (D-WL226) | as floating pictures: `FloatingObject` is either | its story on its page where the composer put it, edited there on both platforms, its overflow cut off; in the flow view a framed box of its text that nobody types in. The Text Box button in the Layout group | `wps:wsp` with `wps:txbx` in a `w:drawing` or in the first `mc:Choice` that needs `wps`; the carrier is the whole run, the drawing's text left out (D-WL226) |
| Rows across pages | Word's "Allow row to break across pages" as Word has it: a row breaks unless it keeps together (`RowKeepTogether`), repeats as a header or has an exact height | `RowBands`: the lines of a row's cells as bands, a page ends between two bands and never inside a line (D-WL221); a row that does not break stays one break point (D-WL225) | the browser shows every cell of a cut row in each part, empty where it has nothing there; JavaFX shows the parts as windows over the table, as for rows since WL5 | `w:cantSplit` (WL3) |
| Balanced columns | built in WL5 (D-WL84) | | | |

What the views take from the layout is the layout's own: a floating object stands on the page of its anchor
block's first part; its place across is measured from the page, the body or the column that part stands in, its
place down from the page, the body or the top of the anchor's block. A block that the composer moves to the next
column or page takes its bands along. A view reads the bands of each block at a fresh composition and again only for
the blocks a commit touched.

What WL9 does not do, by decision: text never flows beside a floating object, neither in the browser nor on JavaFX
(D-WL222); JavaFX does not hyphenate; a text box does not grow with its text, and one in a header or footer is not
placed where it floats; a row that may not break and is taller than a page is still clipped (D-WL225). The limits
found on the way are in appendix V.8.

### 5.8 Decorations

A decoration is something drawn over or beside the text that is not part of the document. It is derived from the
document or from session state and disappears when its source says so. Today two places do this on their own:
`CodeDecorations` (ranges through the CSS Custom Highlight API, with `HighlightScheduler` dropping stale
results) and `TableSelectionView`. Word level adds spelling, search hits, comment ranges, change bars and, on
JavaFX, the composition underline. One layer serves all of them.

```scala
// ember-decoration, cross-built
enum Decoration:
  case Inline(from: Point.Text, to: Point.Text, style: DecorationStyle)   // within one story
  case Widget(at: Point, key: WidgetKey, side: Side)
  case Block(node: NodeId, style: DecorationStyle)
  case Margin(anchor: NodeId, key: WidgetKey)

trait DecorationSource:
  def decorations(state: EditorState, previous: DecorationSet, commit: Option[Commit]): DecorationSet
```

- A `DecorationSet` is immutable and is mapped through the `PositionMapping` of every commit. A set computed
  for revision *n* therefore stays in place on revision *n+1* until its source recomputes, which is what lets
  slow sources be asynchronous without visible jumps.
- A source is synchronous (search hits, comment ranges read from marks, the selected cells of a table) or an
  analysis per block on a scheduler. The scheduler is today's `HighlightScheduler` made generic: work per
  changed block, cancel on change, drop stale results.
- `DecorationStyle` is a closed, typed vocabulary (background, text colour, underline kind and colour, strike).
  It is not CSS.
- **Painters.** Browser: inline decorations through the CSS Custom Highlight API, which changes no DOM (Chrome
  105, Safari 17.2, Firefox 140, there with text decoration from 146); widgets and margin items in an overlay
  layer outside the editable flow, positioned from range rectangles; block decorations as typed presentation
  through the projection. JavaFX: `Path` overlays from `getRangeShape` and `getUnderlineShape`; widgets as nodes
  in an overlay pane.
- Code highlighting and the table selection view move onto the layer (C-WL14). Nothing else changes for them.
  Done in WL4 (appendix N): `TableSelectionView.attach` takes the editor's layer as a new last parameter.
- WL4 built the layer with its painters for inline and block decorations (D-WL58 to D-WL67). Widgets and margin
  items are in the model and are mapped through commits, but no painter draws them yet: comments and change bars
  bring them (WL8).

**Spelling.** In the browser the native spell checker keeps working, because the text stays in contenteditable
and carries `lang` from the `Language` mark; a correction chosen in the native menu arrives as
`insertReplacementText`, which `BeforeInputAdapter` maps to `InputIntent.ReplaceText` today. JavaFX has no spell
checker. A `SpellChecker` SPI (check a word in a language, suggest) gets an implementation over Hunspell
dictionaries; the candidate is the pure-Java `Hunspell` class of Apache Lucene, in a module of its own so that
only applications that want spelling pull the dependency (Q-WL7). Its results are decorations, its suggestions
entries of the context menu. The same SPI can serve the browser when an application wants one dictionary on
both platforms. WL4 built the SPI, the source and the menus on both platforms (D-WL72 to D-WL74), and `ember-fx-spelling`
over Lucene 10.6.1 (D-WL75, D-WL76).

**Find and replace** (`ember-search`, headless) searches `Flow.stories`, shows matches as decorations and
replaces through ordinary transactions. Options: case, whole word, regular expression; later by format or
style. Built in WL4 (D-WL68 to D-WL71), with a modeless dialog in both editors (D-WL70).

### 5.9 Review

**Comments.**

- A thread is a `CommentThreadNode(threadId, resolved)` in the head with `CommentNode(author, at)` children; the
  text of each comment is a story.
- The commented range is an annotation mark `CommentRefs(threads: Set[ThreadId])` on runs and marked atoms. It
  is a set because ranges overlap and `MarkSet` holds one value per `MarkId`. Marks split and merge with the
  text; copying carries them, and the fragment head carries the threads (5.2.2).
- A transform removes a thread whose last anchor was deleted; undo brings both back.
- Display: the range is a decoration; the thread is a balloon in the page margin or an entry in a panel.
  Commands: add, reply, edit, resolve, reopen, delete.
- Identity comes from the application: an `AuthorProvider` SPI supplies `Author(id, name)`. Ember stores what
  it is given and decides nothing about identity or permission.

**Tracked changes.**

- Runs carry annotation marks: `Inserted(revision)`, `Deleted(revision)`, `Reformatted(revision, previous:
  MarkSet)`, with `Revision(id, author, at)`. Deleted text stays in the document under its mark. A run may be
  inserted by one author and deleted by another; these are different `MarkId`s.
- Paragraph marks, block formats and rows carry block properties: `ParagraphInserted`, `ParagraphDeleted` (the
  paragraph mark at the block's end), `FormatChanged(revision, previous: FormatSet)`, `RowInserted`,
  `RowDeleted`. A move is a deletion and an insertion that share a move id.
- **How tracking hooks in.** Commands have prioritized handlers today (`CommandRegistration(command, priority,
  handler)`). `ember-review` registers handlers above the standard ones for the editing commands. With tracking
  off they pass. With tracking on, an insertion is the standard path with `Inserted` among the typing marks; a
  deletion marks instead of removing (and really removes text the same author inserted in the same revision); a
  format change records the previous value once. A pre-commit rule is the safety net for commands `ember-review`
  does not know: with tracking on, a user commit that removes untracked content is rejected (strict) or accepted
  and flagged (lenient).
- Accept and reject are commands over a range or a revision. Accepting an insertion removes the mark, rejecting
  it removes the text, and so on for each kind.
- **Display modes are a view option, not document state**: all markup, simple markup, final, original. Final
  hides deleted runs, original hides inserted ones. Hidden runs are a general ability of projection and layout
  that the `Hidden` mark needs as well: a hidden run has no geometry and caret movement skips it.
- HTML writes `<ins>` and `<del>`; DOCX writes `w:ins`, `w:del`, `w:rPrChange` and `w:pPrChange`.

Comparing two documents (later, WL10) is a document diff expressed as tracked changes.

### 5.10 DOCX and other formats

| Option | Verdict |
| --- | --- |
| Libraries: Apache POI or docx4j on the JVM, mammoth or docx.js in the browser | two libraries with two behaviours and no parity between the platforms; large on the JVM; the JavaScript libraries are lossy by design or write-only; none preserves what it does not understand in a way Ember could carry |
| Conversion on a server only (LibreOffice headless) | needs a server and an installation; no offline or browser-only use; fidelity is decided elsewhere |
| **An own reader and writer in Scala** (taken, D-WL15) | the same code and the same result in the browser, on JavaFX and on a server; preservation is possible because the reader sees everything. The price is the size of the format, which staging and the census of S-WL4 keep under control |

`ember-docx` is headless, cross-built and has no third-party dependency. Its layers:

1. **Container.** OPC over ZIP: an own small reader and writer for the ZIP structure and CRC. Inflate and deflate
   come from the platform behind a seam like `JsonTextPlatform`: `java.util.zip` on the JVM, Compression Streams
   in the browser (Chrome 80, Firefox 113, Safari 16.4). Import and export are therefore asynchronous on JS.
   Spike S-WL4 built the reading half (appendix G): 185 lines for ZIP, 41 and 64 for the two sides of the seam,
   and one API for both platforms, a read that may come later and may be refused.
2. **XML.** An own strict pull parser: namespaces, no DTD, no external entities, limits on depth and size. It is
   safe by construction (there is no entity expansion to attack), identical on both platforms, and runs in the
   Node test suites. S-WL4 built it (411 lines) and the markup it must refuse is in its tests.
3. **Parts.** Document, styles, numbering, settings, theme, font table, headers, footers, footnotes, endnotes,
   comments, relationships, media, document properties. A part is known by its content type, compared whole
   (F-WL4-10). An item of the archive whose name is no part name is no part: Word leaves such items behind, the
   import passes over them and the export does not write them (F-WL4-9).
4. **Mapping.** WordprocessingML to Ember and back (appendix B). It reads the transitional and the strict
   namespaces and writes transitional, as Word does.
5. **Preservation.** What the mapping does not understand is kept at the smallest carrier that survives
   editing: unknown run and paragraph properties in `DocxExtras` (a mark and a property that hold inert XML),
   unknown inline and block content as `ForeignObjectNode`, unknown parts as `PreservedPartNode`. Preserved
   payloads are never interpreted. They go when their carrier is deleted, and the export writes them back.
   Preservation is built first and mapping second (F-WL4-13): what a later stage will map is preserved where it
   stands until then, and a preserved fragment keeps the ids of the relationships it names (F-WL4-14).
6. **Loss report.** A `DocxLoss` entry for every construct that is neither mapped nor preserved, like `HtmlLoss`
   today.

**Media.** Documents hold no file data today; `ImageNode.source` is a `MediaReference`. The import hands binary
parts to the application's media service through a `DocxMediaStore` SPI and stores references; the export asks
it for the bytes.

**Security.** Limits against decompression bombs (entries, sizes, ratio). Part names are never used as file
paths: an item whose name could be taken for one ends the import. An embedded document is bytes and is never
opened. External relationships are never fetched: linked pictures become placeholders, hyperlinks stay links.
Macros are neither executed nor carried. `altChunk` content is reported, not imported. The container and the
XML reader are fuzz-tested. The limits S-WL4 proposes as defaults (F-WL4-3): an archive of 256 MiB, 4,096
entries, 64 MiB for one part and 512 MiB for all, a compression ratio of 100 for a part above 1 MiB, names of
512 bytes, and in XML a depth of 256, 512 attributes on an element and names of 256 characters. A size the
directory names is checked before anything is inflated, and the inflating stops at the first byte beyond it.
An error names the kind of fault and, for XML, the offset; it never quotes the file. Two kinds are worded for
the person who opened the file: a document with a password (or an old binary one), and an OpenDocument file
(F-WL4-11). S-WL4 ran the readers over 1,673 public test files: every one of the 1,648 that are documents was
read within these limits, and the 25 others were refused by a kind with a name.

**Tests.** A corpus round trip (import, export, import again: equal documents). The corpus has two halves
(Q-WL11): the owner's documents, and the public test documents of Apache POI and LibreOffice at the commits
appendix G names, which stay outside the repository. Fixtures in the repository are written by hand. Exported
files are validated against the transitional schemas of ECMA-376 by a program of the JVM test sources, which
reads them from a folder outside the repository, as the corpus round trip reads its files (D-WL135). Opening
exported files in Word and LibreOffice is a manual acceptance step (Q-WL5). Appendix P has DX1's results.

| Stage | Content | Needs |
| --- | --- | --- |
| DX1 | preservation in place and the loss report first; then text, run and paragraph formatting, styles, the theme's fonts and colours, hyperlinks, document properties, markup compatibility, content controls opened. Every document also brings a section, and many bring a numbering part, table styles, bookmarks, note parts, headers, fields, tables and drawings: DX1 preserves them where they stand (F-WL4-7, F-WL4-13) | WL2 |
| DX2 | tables, numbering and lists, inline pictures, foreign objects | WL3 |
| DX3 | sections, headers and footers, bookmarks, fields, table of contents, notes | WL5, WL6 |
| DX4 | comments, tracked changes | WL8 |

The order inside each stage is in appendix G.5, with the counts it rests on.

**Other formats.**

- **Ember JSON** remains the native, lossless format (D-WL16). DOCX is an exchange format: an application stores
  JSON and offers DOCX as import and export.
- **HTML.** Export with formatting (5.3.6). Import with typed CSS. Paste from Word gets its own dialect, because
  Word's clipboard HTML carries formatting as CSS plus `mso-` hints (lists must be reconstructed from them).
  Paste from Google Docs and LibreOffice goes through the general path. Pictures from Word's clipboard need its
  RTF part and come later.
- **Markdown** is unchanged and reports the loss for formatted documents.
- **ODT** since WL10 (5.13): `ember-odt`, import and export. The model was neutral where it mattered; covered cells
  and section start markers are in fact closer to ODF than to DOCX.

### 5.11 History, and why there is no co-editing

**Co-editing is not part of this plan.** The owner decided on 2026-12-15 that it is not needed. So there is no
rebase protocol, no presence, no server module and no cross-repository item for it, and `Origin.Remote` stays
the placeholder it is. Review happens by turns, with comments and tracked changes (5.9). An application that
stores documents centrally guards against two people saving over each other with its own means (a version check
on save); Ember has no part in that. Nothing in the model stands in the way of a later change of mind, since
operations address nodes by id and every operation produces a position mapping; but nothing is prepared for it
either, and adding it later would need a new major version for a few core types.

**History stays snapshot-based.** The JavaFX spike found that undo is linear in the document, because a
restore goes through `DocumentDiff.between` over all nodes (F-FX1-4). Spike S-WL1 measured it and built the
remedy (F-WL1-11, appendix E): undoing one keystroke at 10,000 paragraphs took 7 ms on the JVM and 51 ms in
Node.js, and takes under 10 microseconds on both with the remedy. The remedy is smaller than this plan thought.
An entry has kept the nodes its commits touched since 2.0, for its byte estimate; what was missing is handing
them to the restore, which then compares those nodes and not the document. That holds as long as the session
stands exactly at the entry's other end; after a commit the history was told to ignore, every node is compared
as before. C-WL13 is therefore part of WL1: one overload in the core and a few lines in `ember-history`.

### 5.12 Commands, input, toolbar, shell

- **Commands.** Each feature module contributes its commands as today. There is no new mechanism.
- **Input.** Only new bindings (alignment, styles, page break, find, comment, tracking), in the neutral binding
  tables that both platforms read (XT-WL3). Tab depends on context (list level, table cell, tab character),
  which prioritized handlers already express.
- **Action model.** Word level means a few hundred commands on two toolbars. `ember-actions` (cross-built)
  describes an action once: id, label and icon keys, enabled, active or current value (queries on state and
  resolved formats), invoke with a typed argument; plus groups and galleries. `ember-toolbar` has most of this
  today in `ToolbarAction`, `ToolbarGroup`, `ToolbarState` and `CommandState`, tied to browser views. The neutral
  part moves down, and the browser and JavaFX toolbars render the same model (XT-WL4).
- **Shell.** A `DocumentEditor` control per platform: toolbar or ribbon, ruler, page or flow view, status bar
  (page, words, language, zoom), navigation pane, comment and review panes, dialogs (font, paragraph, tabs, page
  setup, table properties, style). Its value is Ember JSON; DOCX is an import and an export action. The Markdown
  control (`ember-control`) stays unchanged beside it (D-WL17). The shell grows with each phase; it is not a
  project of its own at the end.
- **View option and the mail profile** (the owner's requirement of 2026-12-15, 5.7.1). `DocumentEditor` takes
  a view option: `Flow`, `Page`, or `FlowOnly`. With `Flow` and `Page` the user can switch, and the option is
  where it starts; with `FlowOnly` there is no switch, no page setup and no print layout. For that to cost
  nothing, the page view is an addition to the control and not a part of it: `ember-document-control` and
  `ember-fx-document-control` do not depend on `ember-page`, `ember-fx-page`, `ember-layout` or
  `ember-section`; an application that wants pages adds the page module and hands its view to the control.
  The mail profile is the Word profile's formatting extensions (formatting, styles, lists and numbering,
  tables, links, pictures) without sections, notes and the fields that need pages (page number, page count,
  table of contents); with it go `FlowOnly` and the inline HTML export of 5.3.6. A mail composer such as JMail
  uses it.
- **Labels** are keys resolved by the application's i18n; German and English ship.
- **Accessibility.** The page view keeps real text in document order in the DOM; header and footer copies are
  hidden from assistive technology. JavaFX answers `queryAccessibleAttribute`, as planned for FX3 and FX4.

### 5.13 The long tail (WL10)

WL10 is what section 2 left for last: mail merge, compare documents, autocorrect, document protection, ODT and a
template gallery. Each is a feature of its own, headless first and then in both editors, and each is an addition to
3.3 as WL9 was (6.2): new nodes, commands, modules and groups, and no field added to a case class that 3.3 has. The
mail profile has none of them but autocorrect, which is not about pages (5.12).

| Feature | Model | Views | Actions | DOCX |
| --- | --- | --- | --- | --- |
| Mail merge | `MailMergeNode(id, data, preview)` in `ember-field`: a head part with the recipients (`MergeData`: named columns and records of strings) and the record the merge fields show, as Word keeps `w:viewMergedData` and `w:activeRecord` (D-WL227). A merge field shows the previewed record's value where a context gives none, else its name in chevrons. `MergePreview`, a derived index, names every merge field when the record changes, so the views draw them again. `FieldCommands.SetMergeData`, `PreviewMerge` and `EndMailMerge`. `ember-merge` merges: `MailMerge.merge` puts every record into one document, each after the first on new pages of a section of its own; `letters` makes one document a record (D-WL228); `MergeTable` reads recipients from CSV or tab-separated text (D-WL229) | nothing new: the fields' text follows the index on the pages and in the flow of both platforms | Word's Mailings group in `ember-page-actions` (`MailingsActions`): Select Recipients with a list typed or pasted into a text area (`FormField.Lines`, new), Insert Merge Field, Preview Results with the record buttons, Finish & Merge, which makes the editor's document the merged one as one step undo takes back, and Normal Document (D-WL230) | `MERGEFIELD` as since DX3; the recipients are the document's, Word links to a data source instead: they stay behind, reported as a loss, and `w:mailMerge` of the settings is kept as the file has it (D-WL231) |

What the mail merge does not do, by decision: no data source but the document's own list, no filter or sort of the
recipients, no rules (`IF`, `NEXT`, `SKIPIF`), no envelopes and labels, and no sending of e-mail; a merge field takes
its record's value as it stands, without Word's switches for numbers and dates.

| Feature | Model | Views | Actions | DOCX |
| --- | --- | --- | --- | --- |
| Compare documents | `Compare.documents(original, revised, author, at)` in `ember-review`: the revised document with the differences from the original as tracked changes of one author, so that accepting every change gives the revised document and rejecting every change the original; documents with tracked changes are refused (D-WL232). The blocks of each container are matched whole first, the stretches between by words, a paragraph's mark and a block as a unit (`Lcs`); each difference is one change, and "X ¶" after "¶" shows as "¶ X" (D-WL233); a paragraph's and a heading's marks match (D-WL234); formatting of shared text and of blocks becomes format changes, chosen so that the joins of accept and reject land on the right block properties (D-WL235); a block both sides have with the same own properties is compared inside, another is deleted or inserted whole, and what no change can carry is listed as `Untracked` (D-WL236) | nothing new: the comparison is a document with tracked changes, which both platforms show since WL8 | Word's Compare group in `ember-review-actions`, an addition of its own (`CompareAddition`): the Compare Documents dialog with the original, the revised version and the name the changes are made under; the versions come from the application (`DocumentVersions`, the demos offer the document as opened) or are the document as it is; the comparison becomes the editor's document as one step undo takes back (D-WL237) | nothing new: the changes are written as WL8 writes them |

What the comparison does not do, by decision: no comparison of the head (styles, settings, headers and footers come from
the revised document as they are), no moves (a paragraph moved is deleted in one place and inserted in the other), no
Combine of two reviewed documents, no comparison at the level of characters or of whole paragraphs only, and no
comparison of a table's columns: a table whose columns differ is deleted and inserted whole.

| Feature | Model | Views | Actions | DOCX |
| --- | --- | --- | --- | --- |
| Autocorrect | `ember-autocorrect`, an addition to any profile with formatting, the mail profile's too (5.12): an interceptor around `InsertText`, `InsertParagraph` and a line break asks, after a trigger (white space, punctuation, a quote, Enter), for the corrections in a step of the history of its own, so that undo right after it takes back the correction and keeps the typing, as in Word (D-WL238; C-WL20). The rules work on the paragraph's text alone (`AutoCorrectText`): Replace text as you type with Word's symbols and the application's entries, a capital carried over; TWo INitial CApitals; the first letter of sentences and of table cells, past abbreviations, initials and numbers; quotes as the text's language writes them; dashes, fractions, English ordinals; a paragraph's `*`, `-` or `1.` and a space as a list; Internet and e-mail addresses as links (D-WL239). With tracked changes on, the corrections go through the review and are tracked; lists and links, which the review cannot record, are left out where the application says so (D-WL240) | nothing new: the corrections are edits | the Proofing group with the AutoCorrect Options dialog (`AutoCorrectAddition`), Word's AutoCorrect and AutoFormat As You Type tabs as two sections; the options belong to the application and hold for all its editors (D-WL241) | nothing: autocorrect changes text as typing does |

What autocorrect does not do, by decision: no correction of accidental cAPS LOCK, which needs the keyboard's state;
none while an input method composes; no automatic tables, borders, headings or styles; no AutoCorrect Options button
beside a correction; no rich-text entries (an entry's replacement is plain text); and quotes only in German and English
forms, the English ones for every other language.

| Feature | Model | Views | Actions | DOCX |
| --- | --- | --- | --- | --- |
| Document protection | `ProtectionNode(id, restriction, enforced, password)` in `ember-review`, a part of the head at a fixed id as Word's `w:documentProtection` is a setting: `EditingRestriction` Read only, Comments, Tracked changes or Forms, and the hash of the password (`ProtectionHash`) as Word computes it, verified against documents Word protected (D-WL242, D-WL243). `ProtectionCommands.Protect` and `Unprotect`, neither a step undo takes back (D-WL244). A rule of the review enforces it on every edit of the user, and on undo and redo: read only and forms leave the document as it was outside the editable ranges Word's `w:permStart` and `w:permEnd` mark for everyone or for the editor; comments allow comments too; tracked changes keep tracking on and every edit tracked, and accept and reject nothing (D-WL245) | nothing new: a refused edit is not made, and the editor reports it as any refused edit | the Protect group with Restrict Editing (`ProtectAddition`): Start Enforcing Protection with the restriction and the password twice, Stop Protection with the password; `FormField.Secret`, new, for a password the dialogs do not show (D-WL247) | `w:documentProtection` in both forms Word writes, the file's element written back while it says the same, else as Word 2013 writes it; the editable ranges stay where they stood (D-WL246) |

What document protection does not do, by decision: no formatting restrictions (Word's `w:formatting` and its list of
styles; the file's value is kept), no editable ranges made in Ember (those a file brings are honoured and kept), no
shading of the editable ranges, no form fields to fill in (Forms locks the document as read only does), and no
groups of people but everyone: a range for a named editor is matched by the author's name or id. The protection is
a lock on the editor as Word's is, not encryption: whoever has the file can read it, and another program can edit it.

| Feature | Model | Views | Actions | DOCX |
| --- | --- | --- | --- | --- |
| ODT | `ember-odt`, a module beside `ember-docx` on its ZIP and XML layer, with its errors, limits, media store and loss report (D-WL248): `OdtExport.write` writes OpenDocument text 1.3 of the Word profile, `OdtImport.read` reads it into the profile's nodes, both on JVM and Scala.js. Styles as LibreOffice names its own, Normal as `Standard` and Heading 1 as `Heading_20_1` (D-WL254); numbering definitions as list styles (D-WL253); sections as page styles whose headers and footers carry over as Word's do (D-WL255); fields, the table of contents and date pictures (D-WL252); pictures and text boxes in the line (D-WL251); breaks and tab stops as LibreOffice reads them (D-WL249, D-WL250); what a table style gives written on the cells and their text (D-WL256) | nothing new: an imported document is a document of the profile | none of its own: the application offers ODT beside DOCX where it opens and saves files; the browser harness reads ODT as it reads DOCX (`mountOdt`) | nothing: ODT is a format of its own; a DOCX file read into Ember and written as ODT reports what DOCX's import kept and ODT cannot carry |

What ODT does not do, by decision: no comments (reported), no tracked changes (written as accepted, read as accepted,
reported), no document protection, no mail merge data, no table or list styles as styles (their effect is written on
the tables, lists and text), no numbered headings through LibreOffice's chapter numbering (reported), no floating
places of pictures and text boxes (written and read in the line, reported), no bookmarks, no embedded objects or
drawings but a shape with text, no `.ott` written (a template is read as a document), no flat XML (`.fodt`) and no
encrypted files (refused as protected). Nothing a file names outside the package is ever fetched.

| Feature | Model | Views | Actions | DOCX |
| --- | --- | --- | --- | --- |
| Template gallery | `ember-templates`: a template is a document (`DocumentTemplate`, built when it is used), the gallery the application's (`TemplateGallery`), Ember's own templates first or not at all (D-WL257). `Templates.applyStyles` gives a document a template's styles as Word updates them from a template: its defaults, its styles in place of the document's of the same id or after them, the document's own kept, the numbering definitions its styles name and the document lacks; the body as it was (D-WL258). Ember's templates are four of its own, a blank document, a letter, a report and meeting minutes, in English or German, on the default template's styles and with nodes every Word profile has (D-WL260) | nothing new: a new document and a document with other styles are documents of the profile | the Templates group (`TemplateAddition`): New from Template with the gallery's templates, the new document handed to the application, which by default makes it the editor's as one step undo takes back; Styles from Template, a gallery of the templates in their first heading's look, which gives the document the styles of the one chosen as one step undo takes back and shows the one whose styles the document has (D-WL259) | a `.dotx` file is read as a template and written back as one; `DocxTemplates` tells a template, makes the document a template starts, and writes any document as a template (D-WL261) |

What the template gallery does not do, by decision: no online templates and no pictures of pages in the gallery;
no template attached to a document and kept in step with it (Word's attached template and "Automatically update
document styles" when the document opens); no Organizer that copies single styles; no themes, no style sets but the
templates' styles, no building blocks; placeholders are text in brackets, not Word's placeholder controls; and no
`.ott` written (an `.ott` file is read as a document).

### 5.14 Direct manipulation (WL11)

WL11 was not in this plan's scope (section 2). On 2026-12-17 the owner asked what Ember does with tables and pictures
under the mouse ("Was ist eigentlich mit inline Editing? Also Tabellen und Bilder?") and chose on a decision card the
same night to build it as a phase of its own after the ribbon is merged into `master` (Q-WL14). It was built on
2026-12-18 after the ribbon's merge (appendix X); what each item below became is in X.8, the decisions are D-WL262 to
D-WL280.

**What there was** before WL11, read from the code on 2026-12-17 and not run. With the mouse both platforms drag a column's edge
(D-WL57; on JavaFX only in the first part of a table a page cuts) and select cells by a drag. Everything else goes
through the toolbar or is missing. Word's editors cannot insert a picture or edit its address and alternative text:
the dialogs exist in `ember-toolbar` and `ember-fx-toolbar` but no action of the Word editors opens them. A click on
a picture selects it in the browser only as the engine does, without a frame of Ember's; on JavaFX it places the
caret, and a floating picture takes no mouse at all. There are no handles for a picture's size, rotation or
cropping, no drag of a floating picture, no "+" between rows or columns and no handle for a whole table. Row heights
are not dragged (M.9), and the only context menu is spelling's.

**Scope, in this order.** Each item is headless first and then on both platforms. It goes into the ribbon's tabs
where the ribbon's plan has a place for it (Picture Format, Table Design and Layout, the Table Properties dialog),
coordinated with that plan.

| Item | Content |
| --- | --- |
| WL11.1 Pictures in the Word editor | Insert Picture (from a file or an address, as the application allows) and Edit Picture in both editors' actions; alternative text and title; a picture's size in its dialog |
| WL11.2 The picture as an object | a click selects a picture as a node, floating ones too, on both platforms, with a frame of Ember's and eight handles; Escape and the caret keys leave it |
| WL11.3 Size | the handles resize, the corners keeping the aspect ratio and Shift freeing it, with a live outline and as one step that undo takes back; the size as `Length` in the model (5.6) |
| WL11.4 Floating pictures | a drag moves a floating picture: its position relative to its anchor, the anchor going to the paragraph under it; a Layout Options button beside a selected picture for its wrap (the lists of D-WL224) |
| WL11.5 Rotate and crop | a rotation handle and a crop mode, on the properties DOCX already carries (5.6) |
| WL11.6 Tables under the mouse | a row's height dragged at its edge; the table's handle to move it and its corner to resize it; "+" between rows and between columns to insert one |
| WL11.7 Context menus | for a table (insert and delete rows and columns, merge and split cells, Table Properties) and for a picture (size, wrap, alternative text), beside spelling's, on both platforms |

**Acceptance**, a gate as for the phases before. Per item: specs on both rows for the commands; Playwright tests in
three engines and JavaFX suites for the mouse (press, drag and release, undo as one step, on pages and in the flow);
the DOCX round trip of what the model gains (size, position, rotation, crop, row height); the content-profile bundles
within the budget, with no module of WL11 in them; TASTy-MiMa against the release before, additive. Decisions taken
on the way are numbered D-WL262 on, findings F-WL11-1 on.

## 6. Changes to existing code

### 6.1 The changes (C-WL)

All breaking changes land in WL1, which makes it the 3.0 release. "Break" means that source written against 2.x
may need an edit; the wire format is covered in 6.2.

| ID | Module | Change | Kind |
| --- | --- | --- | --- |
| C-WL1 | core | `Document.headId`, `HeadNode`, head parts; `Document.build(…, headId = None)`; validator: reachable from root or head, head parts only under the head; engine: the head is immovable like the root, and the head rules are kept by the operations. Built in spike S-WL1; the exact list is in 6.1.1 | break (three signatures, two sealed error types), invariant generalised |
| C-WL2 | core | `FormatSet`, `FormatProperty`, `PropertyId`, `PropertyKey`, `FormattedNode`; property descriptors in `ExtensionContributions.properties` | break (`ExtensionContributions` gains fields) |
| C-WL3 | core | `MarkType` descriptors in `ExtensionContributions.marks`; `MarkedNode` | as C-WL2 |
| C-WL4 | core | `OpaqueElementNode`; validation and text walks stop at it. The core only declares the marker; the walks are those of C-WL6 and C-WL16 | additive |
| C-WL5 | core | derived invalidation: an index field reports the nodes whose derived data changed | additive |
| C-WL6 | rich-text | `format` on `ParagraphNode`, `HeadingNode`, `QuoteNode`; `StoryNode`; `Flow` replaces `runsOf`, `runOrder` and five more text walks (6.1.1); `BreakKind.Page` and `.Column`; `MarkOff` and the `MarkResolver` SPI; mark exclusion from descriptors; `setHeading` keeps the format | break (constructors in patterns, enum cases); one change of behaviour at a caret between two blocks (6.1.1) |
| C-WL7 | list, table, image, code | `format` on their nodes; table spans as properties with covered cells | break (as C-WL6) |
| C-WL8 | json | envelope key `head` and `formatVersion` 2 with it; `format` in the node codecs; property codecs; unknown properties under the unknown-node policy; a head-part form of `UnsupportedNode` (F-WL1-9) | additive on the wire (6.2) |
| C-WL9 | html | `HtmlShape.presentation`; the import parses a closed list of CSS properties | break (`HtmlShape` gains a field) |
| C-WL10 | view (cross, new with FX3), ui (JS) | `KeyedProjection` mounts at a given node; a refresh for views whose derived data changed; fragments, as S-WL2 shaped them: one view per block with a part per page, a span per run and part, elements moved only where they do not stand right (F-WL2-3, F-WL2-11); presentation through `HostElement.setStyle` | additive |
| C-WL11 | browser (JS) | `DomPositionMap` over fragments: one offset can be two places and the point's affinity decides (F-WL2-3); selection clamped to one story; a composition's end and an input without `beforeinput` read back per block over all its parts (F-WL2-8, F-WL2-12) | internal |
| C-WL12 | clipboard | fragments carry a head | additive on the wire |
| C-WL13 | history, core | a restore compares the nodes its history entry names and not the whole document. An entry has kept them since 2.0; what is new is `Transaction.restore` taking them. Spike S-WL1 measured the need and built it (5.11, F-WL1-11) | additive (one overload each on `Transaction` and `TransformScope`), internal otherwise |
| C-WL14 | code-highlighting, browser-support | move onto `ember-decoration` | internal |
| C-WL15 | all | the renames deferred by Q-FX2 and Q-FX4 (Q-WL3: yes): artifacts `scala-ee-ui-ember-<module>`, sbt IDs `ember-<module>`, `ember-input` in `ember.editor.input` (Q-WL12); built in WL1 (`d6ad95a`, `0a6d3cc`) | break |
| C-WL16 | table, input, code-highlighting, clipboard, fx, fx-input | their own walks over a document's text go through `Flow`, as those of rich-text do since C-WL6: `Tables.firstRun` and `lastRun` (now through `Flow.firstRunIn` and `lastRunIn`), the empty-block test of `TableEditing.placement`, `CompositionRegion`, the highlight scheduler, the fragment copy. The JavaFX walks (`FxDocumentView.textBlocks`, the accessible text, the caret's neighbours, select-all, `FxPositionMap.ownerOf`) stop at an opaque element. Found by spike S-WL1 (F-WL1-13); none is wrong for a document without stories. Built in WL1 (`8d805eb`, `485a79b`) | internal; `ember-input` gains a dependency on `ember-rich-text` (D-WL25) |
| C-WL17 | core | `CommandInterceptor`: `EditorSession.intercept`, `Transaction.around`; a step around the handlers of every command passes it on, hands the rest another payload (`handOn`) or takes it (WL8, D-WL190) | additive |
| C-WL18 | html, ui | `HtmlRefinement`, `HtmlSupport.refinedBy` and `refine`: an addition marks up nodes it does not own; the editor's semantic views apply the refinements as the export does (WL8, D-WL191) | additive |
| C-WL19 | document-control, fx-document-control, browser, fx, browser-decoration, fx-decoration | `DocumentViewAddition` and `FxDocumentViewAddition` with the views they get; `SelectionPort.present`; `FxDocumentView.hideRuns`; the margin item painters (`drawMargins`) (WL8, D-WL200 to D-WL202) | additive |
| C-WL20 | core | `EditorSession.enqueueUpdate(meta)(body)`: a following update with its own label and history policy, as autocorrect's step after the typing (WL10, D-WL238); `enqueueUpdate(body)` stays as it was | additive |

C-WL10 and C-WL11 are additive and arrive with the phase that needs them: presentation and derived invalidation
in WL2, fragments in WL5, story mounts in WL6. C-WL14 belongs to WL4. C-WL16 came with WL1 as a whole,
the JavaFX walks included (appendix K), so that no walk is left for WL6 to find.

The JavaFX modules of FX3 to FX6 get the twins of C-WL10 and C-WL11. They do not exist yet, so they are not
listed as changes; section 12 asks the JavaFX track to leave room for them.

#### 6.1.1 The break list of the head and the stories (spike S-WL1)

What C-WL1, C-WL4, the story part of C-WL6, the envelope of C-WL8 and C-WL13 change in code that exists, as
the spike built them (appendix E). Outside `ember-core`, `ember-rich-text`, `ember-json` and `ember-history`
no line had to change: every other module, its tests included, compiles and passes as it is.

| # | Module | What changes | Who notices |
| --- | --- | --- | --- |
| 1 | core | `Document.build`, `Document.unsafe` and `DocumentValidator.validate` take a fourth parameter `headId: Option[NodeId] = None` | a call with three arguments compiles unchanged; a library compiled against 2.x no longer links. An overload in place of the default would avoid that, which a 3.0 does not need |
| 2 | core | `Violation` gains six cases (`MissingHead`, `NotAHead`, `HeadIsChild`, `StrayHead`, `HeadPartOutsideHead`, `NotAHeadPart`), `OperationError` gains `HeadRule` | both are sealed: a match over all cases without a default gets a warning |
| 3 | core | `DocumentRead` gains `headId` (not abstract, `None`) and `topOf` | nobody, unless a foreign implementation has a member of that name |
| 4 | core | `Document`: equality includes the head id. `inDocumentOrder` stays what it was, the body; the head is listed by the new `inHeadOrder`. `ids`, `nodes` and `size` cover both trees | only documents with a head. The four callers of `ids` and `nodes` in the modules were read: each wants every node |
| 5 | core | `comparePoints` puts every point of the body before every point under the head. Paths of child positions alone cannot tell the two trees apart | only documents with a head |
| 6 | core | the operations refuse what breaks the head rules: a head part outside the head, anything else directly under it, a second head, a `Replace` that makes or unmakes either. The head is refused like the root | nobody today: no 2.x node type is a head part |
| 7 | rich-text | `InlineContent.validate` accepts an opaque element among inline content | nobody today: no 2.x node type is opaque |
| 8 | rich-text | seven text walks go through `Flow`: `TextEditing.previousRun` and `nextRun`, the empty-block test, the caret after Enter, the resolution of a child boundary; `RangeFormatting.runOrder` behind `runsIn` and the range's bounds; `RichText.caretAtStart` | nobody for a document without opaque elements: the flow of the body is then its document order. All 2,583 existing tests pass unchanged |
| 9 | rich-text | **behaviour**: a caret that stands between two blocks (`Point.Children` of the root, a quote, a cell) now means the neighbouring block. Typing, Enter, Backspace and Delete act on that block, and so do the block commands. Before, typing put a run directly under the root, Enter and the deletes did nothing, and `SetHeading` was refused by the commit (F-WL1-6) | an application that relied on a bare run under the root. No existing test did |
| 10 | json | the reader takes `formatVersion` 2 together with the key `head`; `DocumentJson.formatVersion` stays 1 and `headFormatVersion` is 2 | nobody: a 2.x document has neither |
| 11 | core, history | `Transaction.restore` and `TransformScope.restore` get an overload with the nodes to compare; `History` uses it | nobody: the two-argument form stays |

New and therefore additive: `HeadNode`, `HeadPartNode`, `OpaqueElementNode`, `Document.inHeadOrder`, `StoryNode`,
`Flow`, `CoreJsonSupport.head`.

Two existing tests constrain the design without having been changed. `LocalHistoryCostSpec` of ember-history is
declared in the core's package and calls the private `Document.trusted` with four arguments, so that door keeps
a defaulted fifth; the operations no longer use it and go through `Document.derived`, which cannot lose the
head. `DocumentJsonSpec` pins that an envelope of version 2 is refused with "found 2, supported 1"; the rule
"version 2 exactly with a head" keeps that true.

### 6.2 Compatibility

- **API.** The breaks are the ones in the table. TASTy-MiMa gets 3.0.0 as its new baseline and guards 3.x. A
  migration note lists the cases: a constructor call keeps compiling because `format` is a defaulted last
  parameter; a pattern with a fixed number of fields needs one more wildcard; an exhaustive match on `BreakKind`
  needs two more cases.
- **JSON.** 3.0 reads every 2.x document. A document that uses no 3.0 feature encodes byte for byte as in 2.x:
  an empty `format` is omitted, there is no `head` key, and a node's `codecVersion` rises only when the node
  carries something new. A document with a head has `formatVersion` 2, so that a 2.x reader stops with a clear
  "newer format" message instead of a confusing reachability violation. Golden fixtures from 2.x guard both
  directions. Spike S-WL1 built the envelope and the first 17 fixtures (F-WL1-8): version 2 and the key `head`
  come together or not at all. An envelope that says 2 and names no head is refused as in 2.x, which an
  existing test pins, and one that says 1 and names a head is refused too.
- **Unknown properties and marks** follow `UnknownNodePolicy`: strict rejects them, preserve keeps them as
  inert values. An unknown node directly under the head is the exception today: `UnsupportedNode` is no head
  part, and the core lets nothing else stand there. WL1 gives the decoder a head-part form of it, so that a
  head part of a later 3.x survives a 3.0 reader under the preserve policy (F-WL1-9).
- **Profiles.** A content-profile document becomes a Word-profile document by adoption (a head is added). The
  reverse is not promised: a document that uses Word-level nodes opens in the content profile only under the
  preserve policy.
- **Bundle size.** The content-profile bundles are measured before and after WL1 with
  `tools/measure-editor-bundles.mjs`. The budget for the foundation is 6 % (doubled from 3 % by the owner on
  2026-12-15, 10:05, after F-WL1-15: "verdopple das budget"); Word-level modules are separate artifacts. For the
  3.0 line the budget of the content-profile bundles (text, markdown, standard) against 2.1.0 is 10 %: the owner
  raised it on 2026-12-15 at 22:57 local time ("Das Budget darf auch noch höher sein", relayed by the
  coordinator), when WL2 had left the text profile 0.25 % of the 6 %. Seams like D-WL46 stay the preferred design
  where they are cheap, so that the text profile stays lean for a mail composer; every gate reports the bundle
  numbers as before.

### 6.3 The renames (C-WL15, Q-WL12)

Q-WL3 decided that the renames deferred by Q-FX2 and Q-FX4 come with 3.0, and that WL1 proposes the names. They
are applied last in WL1, after the owner's answer to Q-WL12, so that the break list of
[MIGRATION-3.0.md](MIGRATION-3.0.md) and TASTy-MiMa are checked once, with the final names.

**Decided** on 2026-12-15 at 17:29 local time, in the owner's words: "mach mal die artefakte scala-ee-ui-ember-*".
That is none of the three options below: the artifacts are `com.anjunar:scala-ee-ui-ember-<module>`, `_sjs1_3` and
`_3`. The owner did not object to (b) and (c), so they are applied as recommended. The sbt IDs follow Scala EE UI,
whose IDs are its artifact names without the family prefix (`core` for `scala-ee-ui-core`): `ember-<module>` and
`ember-<module>JVM`, the folder's name (D-WL27). Applied in `d6ad95a` (artifacts and IDs) and `0a6d3cc` (the
package), which closes F-FX4-1. What the A2 row says against a family prefix holds for this name too: the
artifacts carry Scala EE UI's prefix and keep Ember's own version line, 3.0.0 beside Scala EE UI's 1.1.
[MIGRATION-3.0.md](MIGRATION-3.0.md), section 1, lists every old and new name.

**(a) The artifact prefix.** All 52 artifacts of 2.1.0 are called `scalajs-ember-<module>`: the 28 Scala.js rows
(`_sjs1_3`) and the 24 JVM rows (`_3`), among them the five JavaFX modules, which have no Scala.js row at all
(`scalajs-ember-fx_3`). The module folders are called `ember-<module>` already, the sbt IDs `scalajs-ember-<module>`.

| Option | Artifacts | For | Against |
| --- | --- | --- | --- |
| **A1 (recommended)** | `com.anjunar:ember-<module>_sjs1_3` and `_3`, sbt IDs alike | folder, sbt ID and artifact agree; the suffix already names the platform; the group has no `ember-` artifact yet | every user changes the coordinates once, in the release that breaks anyway |
| A2 | `com.anjunar:scala-ee-ember-<module>` | ember appears as a member of the Scala EE family | ember keeps a version line of its own (3.0 while the family is at 1.1), and the family name promises the family's releases |
| A3 | unchanged | no change of coordinates | a JavaFX artifact stays named after Scala.js, which is what Q-FX2 deferred |

Not part of it: the repository's name `scalajs-ember` and the URLs of the docs site, which are another repository's.
A rename of the GitHub repository is the owner's and independent of the artifacts.

**The repository renamed** on 2026-12-15 by the owner: `anjunar/scalajs-ember` is now `anjunar/scala-ee-ui-ember`,
the name of the artifacts. GitHub forwards the old links. The build's homepage and SCM URLs, the README, the demo's
Pages path and its private npm name follow; release notes and evidence keep the old name, as they were written. The
artifacts are unchanged by it. The docs site and the website keep their own URLs (`/guides/ui/ember`, `/scalajs-ember`),
which are other repositories'.

**(b) The package of `ember-input`.** Its 30 platform-neutral files (intents, bindings, `KeyChord`, composition, the
deferred queue, the operation log, focus, Tab and editability rules) kept the package `ember.editor.browser` in 2.1
(Q-FX4), which `ember-browser` (Scala.js only) has too; on the JVM the JavaFX input imports a package named after
the browser (F-FX4-1). Recommended: **`ember.editor.input`**, as `ember-input-support` has `ember.editor.inputsupport`;
`ember-browser` keeps `ember.editor.browser`. No forwarders in the old package: on the JVM there is no
`ember-browser` to hold them, and 3.0 is the break. Code that uses those types adds `import ember.editor.input.*`; in
the repository that is `ember-browser`, `-browser-support`, `-clipboard`, `-control`, `-forms`, `-toolbar`,
`-input-support`, `-fx-input`, `-fx-control`, the demo and the integration suite. The alternative is to keep the
package, which leaves F-FX4-1 open.

**(c) Anything else.** Nothing else is proposed. The five other platform-neutral modules that share a package with
their Scala.js twin (`standard-formats`, `clipboard-core`, `forms-core`, `toolbar-core`, `control-core`) have neutral
package names, and on the JVM the twin does not exist, so no package is split there. Java module names
(`Automatic-Module-Name`) are left out on purpose: without them the JVM jars cannot be automatic modules on the module
path (their file names end in `_3`), but the Scala EE UI jars that the JavaFX modules need have none either, so it is
a question for the whole family and not one ember can settle alone.

## 7. Module structure

Names are proposals. "Cross" means built for JS and JVM, like the headless modules since FX0.

| Module | Platform | Content | Status |
| --- | --- | --- | --- |
| `ember-core` | cross | + head, `FormatSet`, mark and property descriptors, opaque elements, derived invalidation | extended |
| `ember-rich-text` | cross | + `format` on blocks, stories, `Flow`, page and column break, `MarkOff`, `MarkResolver` | extended |
| `ember-format` | cross | typed values, value marks, paragraph properties, styles, `FormatResolver`, default template | new |
| `ember-list` | cross | + numbering definitions, `NumberingIndex`, the `Numbering` property | extended |
| `ember-table` | cross | + table, row and cell properties, covered cells, table style regions | extended |
| `ember-image`, `ember-code` | cross | + `format` | extended |
| `ember-section` | cross | sections, the page vocabulary, section breaks and their commands, JSON and HTML; header and footer stories and odd and even pages (WL6, D-WL161, D-WL162) | new (WL5) |
| `ember-note` | cross | notes, `NoteIndex`, their commands, JSON and HTML (D-WL165) | new (WL6) |
| `ember-field` | cross | fields, `FieldValues`, the table of contents, captions and cross-references, their commands, JSON and HTML (D-WL167 to D-WL169); anchors wait for DX3 | new (WL6) |
| `ember-decoration` | cross | `DecorationSet`, sources, the block-analysis scheduler, the `SpellChecker` SPI and the spelling source (D-WL58) | new (WL4) |
| `ember-search` | cross | find and replace | new (WL4) |
| `ember-review` | cross | comments, tracked changes; Compare (WL10, D-WL232 to D-WL236); document protection (WL10, D-WL242 to D-WL246) | new |
| `ember-layout` | cross | measurer SPI, page composer, `PageLayout`, `Pages` (the Word profile with sections, D-WL86, and with notes and fields since WL6); the stories on pages (`PageStories`, `StoryMeasurer`, `PageFields`) | new (WL5) |
| `ember-docx` | cross | container, XML, mapping, preservation, loss report | new |
| `ember-actions` | cross | the action model for toolbars and menus; the models of the status bar and the ruler (WL5) | new |
| `ember-page-actions` | cross | the Layout group and the Page Setup dialog, as an `EditorAddition` (D-WL112); the Header & Footer and References groups (WL6, D-WL174); the Mailings group (WL10, D-WL230) | new (WL5) |
| `ember-merge` | cross | Finish & Merge (`MailMerge`) and recipients from CSV (`MergeTable`); the mail merge's model is `ember-field`'s (D-WL227 to D-WL229) | new (WL10) |
| `ember-autocorrect` | cross | Word's AutoCorrect and AutoFormat As You Type, the options dialog; an addition to the mail and the Word profile (D-WL238 to D-WL241) | new (WL10) |
| `ember-odt` | cross | ODT import and export of the Word profile on `ember-docx`'s ZIP and XML layer (D-WL248 to D-WL256) | new (WL10) |
| `ember-templates` | cross | the template gallery: templates as documents, a new document from one, a document given a template's styles, Ember's four templates, the Templates group (D-WL257 to D-WL260) | new (WL10) |
| `ember-json`, `ember-html`, `ember-markdown`, `ember-clipboard`, `ember-history`, `ember-input` | cross | as in 6.1 | extended |
| `ember-view` | cross | the platform-neutral projection that FX3 is building; + mount at a node, refresh for derived changes, fragments | extended |
| `ember-document-formats` | cross | the Word profile, headless half: its extension set and format supports (the twin of `ember-standard-formats`) | new |
| `ember-ui`, `ember-browser` | JS | story mounts, fragments, typed presentation | extended |
| `ember-browser-decoration` | JS | painters: Highlight API, scoped style sheets; the overlay layer for widgets comes with WL8 | new (WL4) |
| `ember-page` | JS | the browser page view, zoom, print | new (WL5) |
| `ember-document` | JS | the Word profile for the browser: its node views (the twin of `ember-standard`) | new |
| `ember-toolbar` | JS | renders `ember-actions`; new dialogs | extended |
| `ember-document-control` | JS | `DocumentEditor` | new |
| `ember-fx`, `ember-fx-standard`, `ember-fx-input`, `ember-fx-toolbar` | JVM | the same additions as their browser twins, once FX3 to FX6 have built the modules | extended |
| `ember-fx-decoration` | JVM | painters: `Path` overlay | new (WL4) |
| `ember-fx-page` | JVM | the JavaFX page view, print | new (WL5) |
| `ember-fx-spelling` | JVM | `SpellChecker` over Hunspell dictionaries; the only module with a third-party dependency (D-WL76) | new (WL4) |
| `ember-fx-document`, `ember-fx-document-control` | JVM | the Word profile and `DocumentEditor` on JavaFX | new |

```text
core ◄─ rich-text ◄─ format ◄─ list, table, review ◄─ document-formats ◄─ docx ◄─ odt
format, list, table, actions ◄─ templates
format ◄─ section, note ◄─ field          section, note, field, document-formats ◄─ layout ◄─ page, fx-page
field, section ◄─ merge
section, note, field, merge, actions ◄─ page-actions
core ◄─ decoration ◄─ search, review
```

`boundaryCheck` gets the matching rules: a cross module imports neither `org.scalajs.*` nor `javafx.*`;
`ember-layout` and `ember-docx` depend on no view module and on no third-party library.
Neither `ember-document-formats` nor the editors and their views depend on `ember-section`, `ember-note`, `ember-field`
or a page module: the mail profile pays nothing for pages (D-WL77, WL6). The application hands the editors a page module's views and its toolbar
addition (D-WL109, D-WL112).

## 8. Platform matrix

What each platform gives natively, what Ember emulates on top of the platform's text, and what waits. The
JavaFX column is what spike S-WL3 found on JavaFX 25.0.5.1 (appendix I, F-WL3-10); its last column gives the
verdict: **native**, **emulated, holds**, **emulated, with limits** (the limits are in the row), **waits**, or
**not checked** where S-WL3 did not look. Each emulated row, the left tab stops and character spacing have a
test in `EmulationSpec` (`ember-fx-page-spike`) that measures the geometry and looks at the pixels; the other
native rows are what the spike's page tests and its printed pages use.

| Capability | Browser | JavaFX 25 | S-WL3 |
| --- | --- | --- | --- |
| Font, size, colour, bold, italic | native (CSS) | native (`Text` font and fill) | native |
| Underline, strike, single and in the text colour | native | native (`Text.underline`, `Text.strikethrough`) | native |
| Underline kinds (double, dotted, wavy, …) and colour, strike kinds | native (`text-decoration-style`, `-color`) | `getUnderlineShape` and `getStrikeThroughShape` give one rectangle per line at the font's position; the kind and the colour are drawn as paths over it | emulated, holds |
| Run background (highlight, shading) | native | a path from `getRangeShape(start, end, false)` behind the flow, across line breaks and page edges | emulated, holds |
| Superscript, subscript | native (`vertical-align`) | a smaller font and `translateY` on the run's `Text`; hit and caret come from the layout as before. The caret has the line's height, and a large shift does not make the line taller | emulated, holds |
| All capitals | native (`text-transform`) | the case mapped at render time, character by character, so every index stays; `ß` stays `ß` (whether Word shows `SS` there is to be checked with Word) | emulated, with limits |
| Small capitals | native (`font-variant-caps`) | synthetic: lower case as capitals at 80 % in `Text` nodes of their own, on the same baseline. JavaFX has no OpenType features, so no `smcp` | emulated, with limits |
| Character spacing | native (`letter-spacing`) | no API on `Text`, `TextFlow` or `Font`, and none in their CSS (JDK-8092100 is open) | waits |
| Alignment including justify | native | native (`TextFlow.textAlignment`) | native |
| Last line of a split justified paragraph | `text-align-last` and a generated box (5.7.4) | not needed: both fragments lay out the whole paragraph (5.7.5) | not needed, holds |
| First-line indent | native (`text-indent`) | a leading spacer node of the indent's width: one index of the flow that the view skips (model index = flow index − 1) | emulated, holds |
| Indents, hanging indent | native (margins, `text-indent`) | padding for all lines; for a hanging indent a leading `Group` of negative width (a `Region` clamps a negative width to 0) | emulated, holds |
| Space before and after | native | native (margins in the column) | native |
| Line spacing | native (`line-height`) | `TextFlow.lineSpacing` is the extra between two lines and may be negative, so "exactly" below the natural height works (exactly 12 gives a pitch of 12.0 against a natural 17.04); multiple and "at least" are computed from the font. One value per paragraph: a line with a larger font gets the same extra. The extra goes below a line and not above it as in Word, so a paragraph's first line sits higher; glyphs that reach above a tight line are drawn, not clipped | emulated, with limits |
| Tab stops, left | emulated: tab spans sized after measuring (CSS has only `tab-size`) | `TabStopPolicy` (new in JavaFX 25), with the default interval behind the last stop. Positions count from the flow's left edge whatever its padding, which is how ECMA-376 counts them (from the margin, not from the indent) | native |
| Tab stops, centre, right, decimal; leaders | emulated (as above) | a spacer node per tab, sized after a first layout: two passes when a line changes. The flow needs `snapToPixel` off, or the stops are 1 px off. A leader is a row of dots in the spacer. Text after a stop that does not fit does not wrap the way Word wraps it | emulated, with limits |
| Paragraph borders and shading | native | native (region border and background) | not checked |
| List labels | generated content: `::before`, named by `data-ember-label` (D-WL48, WL3) | a node of the block's text flow, after the first line's spacer (`FxLabel`, WL3) | native (FX3's list views, shown and printed) |
| Tables | native table layout with fixed column widths and `colspan`, `rowspan` for merged cells; across pages a table element per part (WL5) | FX3's table view, widths from Ember; since WL3 the grid places merged cells and hides covered ones itself. Across pages one laid-out table and a mirror of it per later part, header rows repeated (D-WL89, D-WL90); since WL9 a row that may break is cut between the lines of its cells (D-WL221), one that may not and is taller than a page is clipped | holds across an edge (WL5) |
| Hit test, caret and range geometry | ranges; `caretPositionFromPoint` (Chrome 128, Firefox 20, Safari 26.2) with `caretRangeFromPoint` as the older twin | `getHitInfo`, `getCaretShape`, `getRangeShape`, per fragment and clipped to its lines | native |
| Line boundaries for pagination | `Range.getClientRects()` | `LayoutInfo.getTextLines` | native |
| Inline decorations | CSS Custom Highlight API | `Path` overlay | holds (the run background and underline rows are such overlays; WL4 draws search matches and spelling lines so) |
| Spelling | native, in the language `lang` says (D-WL72); or the `SpellChecker` SPI with Ember's lines and menu | `SpellChecker` SPI: a wavy line drawn by the painter, suggestions in a `ContextMenu`; Hunspell dictionaries through `ember-fx-spelling` | emulated, holds: word lists and Hunspell dictionaries in the editor (WL4) |
| Input methods | composition events (exists) | `InputMethodRequests` (FX4) | holds at both sides of an edge with JavaFX's own input-method events, and with a real input method in the owner's hand test (I.7) |
| Hyphenation | native where the engine has a dictionary for the language: the page view since WL9, in the document's language (D-WL218) | none | waits |
| Bidirectional text | native | native | not checked |
| Print | print style sheet over the page boxes, a sheet of each page's size (D-WL108) | `PrinterJob` over the page nodes; PDF through a PDF printer | native |
| Zoom | CSS `zoom` on the pages, so text is laid out at the size it shows (D-WL107) | a `Scale` on the content in a `Group` (D-WL110) | holds (WL5) |

JavaFX's incubating `RichTextArea` is not used, as decided in Q-FX1. This plan needs nothing from it.

## 9. Phases

Building starts after 2.1.0. Every phase is headless first and then delivers on both platforms; a feature is not
done on one platform only, except where section 8 says "waits".

| Phase | Content | Acceptance | Size |
| --- | --- | --- | --- |
| **WL0** Decisions and spikes | the owner's answers (section 14, given on 2026-12-15); spikes S-WL1 to S-WL5 (section 10) | the answers are recorded in this plan; each spike has a result appendix here | S |
| **WL1** Foundation, the 3.0 model | C-WL1 to C-WL9 and C-WL12: head, stories and `Flow`, `FormatSet`, mark descriptors and `MarkOff`, opaque elements, derived invalidation, JSON and clipboard for all of it, typed presentation; C-WL15 (the renames, Q-WL3); C-WL13 (measured in S-WL1: needed); the headless part of C-WL16. No user-visible feature | every existing suite green on JS, JVM, the three browsers and JavaFX, at the counts 2.1.0 ends with; the 2.x JSON fixtures decode and encode byte for byte; a model-based test drives random operations over documents with a head and stories and validates after each; `previousRun` and range formatting no longer scale with the document (10,000 paragraphs); content-profile bundles within 6 % (6.2); TASTy-MiMa baseline 3.0.0 | M to L |
| **WL2** Formatting and styles | `ember-format`: value marks, paragraph properties, styles, resolver, default template; both flow views show all of it; commands, `ember-actions`, toolbar, style gallery, font and paragraph dialogs; HTML export and import with typed CSS, paste from Word; `DocumentEditor` begins | the 83 resolution cases of S-WL5 (appendix H.3) pass on JS and JVM, under the readings decided by then (H.2); a view test per property in three browsers and on JavaFX, emulations included; HTML round trip of formatted documents; a document formatted on one platform shows the same formatting on the other | L |
| **WL3** Numbering and tables | numbering definitions, multilevel lists, numbered headings; table properties, covered cells, merge and split, column resize, table styles | `NumberingIndex` equals a from-scratch computation (property test); the existing table suites pass and gain span cases; GFM tables unchanged in Markdown; the content-profile bundles within 10 % of 2.1.0 (6.2) | L |
| **WL4** Decorations, search, spelling | `ember-decoration` with painters on both platforms; code highlighting and table selection moved onto it; `ember-search`; spelling (native in the browser, `ember-fx-spelling` on JavaFX) | the code-highlighting suites pass unchanged on the new layer; decorations stay in place through edits (mapping test); find and replace over all stories; a misspelt word is underlined and corrected on both platforms | M |
| **WL5** Pages | `ember-section` (page setup, section breaks), `ember-layout`, the page views, page and column breaks, keep rules, widow and orphan control, print, ruler, zoom | composer golden tests identical on JS and JVM; S-WL2's cases as a Playwright suite in three browsers (the spike has 63, appendix F) and S-WL3's as a JavaFX suite (the spike has 45, appendix I), each ending with "the pages equal a fresh layout of the same document" (on JavaFX laid out in a scene of its own, F-WL3-8); switching between the flow view and the page view keeps selection and history; an input-method hand test at a page edge on both platforms; 300 pages: typing within one frame on the visible page; printed pages equal the pages on screen | XL |
| **WL6** Stories on pages | headers and footers with variants, fields, notes, table of contents, cross-references, captions, columns | page numbers and "page X of Y" correct after edits; a note moves with its reference across pages; the table of contents follows outline and layout; editing a header on any page updates all pages | L |
| **WL7** DOCX | `ember-docx` in stages, each after the phase that provides its model: DX1 after WL2, DX2 after WL3, DX3 after WL6, DX4 after WL8. DX2 begins with F-WL3-15: the grid of a table kept per table, so that drawing a long table again is linear (appendix M.8) | corpus round trip without a difference in the Ember model; exported files valid against the ECMA-376 schemas and opened by Word and LibreOffice without repair (manual); every unmapped construct either preserved or in the loss report; limits and fuzz tests green | XL |
| **WL8** Review | `ember-review`: comments, tracked changes, display modes, accept and reject, panes | a tracked twin test for every editing command; accepting all changes yields the document that editing without tracking yields, rejecting all yields the original (property test); DOCX round trip of comments and revisions | L |
| **WL9** Advanced layout | floating pictures with wrap, text boxes, table rows that split across pages, balanced columns, hyphenation, line numbers | per feature, with composer golden tests | L to XL |
| **WL10** Long tail | mail merge, compare documents, autocorrect, document protection, ODT, template gallery | per feature | per feature |
| **WL11** Direct manipulation | pictures in the Word editor, selected as objects with handles for size, rotation and cropping; floating pictures dragged; row heights, the table's handle and "+" between rows and columns; context menus for tables and pictures (5.14). Started after the ribbon's merge (Q-WL14); built on 2026-12-18 (appendix X) | per item (5.14; X.8) | L |

Sizes are relative to the JavaFX track: FX2 (29 files moved into `ember-input`) is an S, FX0 an M.

**Releases.** 3.0 is WL1 to WL5 with DX1 and DX2. 3.1 is WL6 with DX3, the rest of the page functions. 3.2 is WL8
with DX4. WL9 and WL10 follow in later 3.x releases, on demand: 3.3 is WL9, 3.4 is WL10. The plan first put WL5
into 3.1; it was built before DX1 and DX2, and the owner decided on 2026-12-16 that it ships with 3.0 as `master` has
it (Q-WL13). WL11 was added on the owner's decision of 2026-12-17 (Q-WL14); it follows the ribbon's merge, in a later
3.x release. Both are on `master` (3.5.0-SNAPSHOT) since 2026-12-18, locally; which release takes them is the owner's
to say.

**Dependencies on the JavaFX track.** WL1 needs 2.1.0 released (FX6), because it breaks APIs the track builds
on. Every later phase assumes the JavaFX modules of FX3 to FX6. Only spikes run earlier (Q-WL10), in a git
worktree and branch of their own, never in the working tree of the JavaFX track.

## 10. Spikes

| Spike | Question | Method | Decides |
| --- | --- | --- | --- |
| **S-WL1** Head and stories | does the second root fit the core without touching body code, and is `Flow` enough for every text walk | throwaway branch: `headId`, an opaque note node, `Flow`; rerun the headless suites; a model-based test; time `previousRun` at 10,000 paragraphs | D-WL4 and D-WL5; the exact break list of WL1 |
| **S-WL2** Browser page view | does P3 hold in Chromium, Firefox and WebKit | throwaway module like `ember-fx-spike`: 300 pages; a paragraph split across a page; typing, Backspace and Enter at the split; caret up and down across the edge; mouse and Shift selection across pages; copy across an edge; native spell check; dead keys and a Japanese input method at a split (the owner's hand test, as for S-FX1); keystroke latency at 10, 100 and 300 pages | D-WL12 for the browser; the fallback P2 per engine |
| **S-WL3** JavaFX page view | do clipped fragments and the emulations hold | after FX3: a split paragraph as two clipped `TextFlow`s with caret and selection; first-line indent, super/subscript, run background, tab stops, line spacing; one page through `PrinterJob` to a PDF printer; 300 pages with the viewport cull | D-WL12 for JavaFX; which rows of section 8 are emulated and which wait |
| **S-WL4** DOCX reader and census | how large is the part of the format that real documents use | the container and XML readers on JS and JVM, with limits; a census over a corpus (the owner's documents and public test files): which elements and attributes occur, and how often | the order inside DX1 to DX4; what is mapped, preserved, reported |
| **S-WL5** Resolution conformance | does `FormatResolver` resolve as Word does | about fifty cases derived by hand from ECMA-376 (style chains, toggles, table regions, numbering levels, tab stops); a handful checked in Word if it is available (Q-WL5) | the fixtures of WL2 |

**Results.**

- **S-WL1, done 2026-12-15 (appendix E).** Both questions are answered with yes. The second root fits the core
  without touching code that walks the body: six core files changed, no module above the core had to change to
  compile, and all 146 existing suites with 2,583 tests pass on Scala.js and the JVM without a test adapted.
  `Flow` is enough for the text walks of the rich-text profile: seven moved onto it, and random editing over a
  document with a head, a header and notes (3,600 steps) kept every range inside one story and every command
  inside the story it was given. D-WL4 and D-WL5 are confirmed; the break list is 6.1.1. What the spike adds to
  the plan: "opaque" and "isolating" are two properties (F-WL1-5); a caret between two blocks had two old
  faults, repaired (F-WL1-6); an unknown head part cannot be preserved yet (F-WL1-9); C-WL13 is needed and is
  smaller than planned (F-WL1-11); and the walks of four more modules have to follow (C-WL16, F-WL1-13).
- **S-WL2, done 2026-12-15 (appendix F), the owner's hand test included.** P3 holds in Chromium 153, Firefox 162
  and WebKit 26.6: the same pages in all three, a paragraph on two pages as two elements with its text divided,
  and typing, Backspace, Delete, Enter, undo, marks, the caret keys, the mouse, copy, cut, paste, a correction
  from the spelling menu and a composition at both sides of the edge all right, in 63 checks per engine (159
  passed; 30 are Chromium's own input-method pipeline and are skipped elsewhere). After every edit the pages
  equal a fresh layout of the same document. D-WL12 is confirmed for the browser, and P2 is needed nowhere.
  What the spike adds to the plan are rules, each from a failure it met: measure a split paragraph in a box of
  its own and never join it in the page (F-WL2-10); move only what does not stand right (F-WL2-11); justify the
  last line before an edge by style and not by `text-align-last` alone (F-WL2-7); let the document remove a
  selection before an input method starts (F-WL2-8); never change `content-visibility` while the editor runs,
  and read no rectangle in a skipped page (F-WL2-9). Not verified by a machine: the spell check (no engine here
  has a dictionary under automation), dead keys and a real input method in Firefox and WebKit. Those were the
  hand test, which the owner did on 2026-12-15 without finding a fault.
- **S-WL4, done 2026-12-15 (appendix G).** The readers hold: ZIP, the package layer and a strict XML pull parser
  in one throwaway module without a dependency, 55 tests green on Scala.js (in Node.js, with the Compression
  Streams API) and on the JVM, and every hostile fixture refused: decompression bombs that tell their size, that
  lie about it and that are spread over many entries; a document type declaration in any part; an external
  entity with and without a declaration; entry names and relationship targets that are paths. The census ran
  over three corpora, kept apart: the owner's folder (2 documents, both read), the test documents of Apache POI
  (130, of which 113 read) and of LibreOffice (1,543, of which 1,535 read). The two public sets were fetched on
  the owner's word and are in no commit (Q-WL11). All 25 refusals are files that are no documents: cut-off and
  damaged archives, documents with a password, OpenDocument files, malformed XML, a part with a document type
  declaration, and one with 15,005 elements nested in one another. The public files also showed two faults of the first reader, both repaired (F-WL4-9,
  F-WL4-10). What the counts say: the format in use is 882 element names, 484 of them WordprocessingML's own
  and 169 of those in a tenth or more of a public set (F-WL4-12); a document that Word wrote lately is 97 %
  definitions (F-WL4-6); and DX1 meets nearly everything on its first day, so its first feature is preservation
  in place (F-WL4-13). The order inside the stages changed in four places (appendix G.5): content controls move
  into DX1, tables come before numbering, fields before notes, and bookmarks before the fields that point at
  them. The public sets show which constructs exist and not how often people use them. For frequency there are
  the owner's two documents, which are plain text with styles.
- **S-WL5, done 2026-12-15 as far as it can be without Word (appendix H).** A prototype of `FormatResolver` in
  the spike module, over prototypes of `FormatSet`, `MarkOff` and the style, numbering and table-region types
  it needs: a thousand lines of shared code and none for a platform. 83 resolution cases as data, each with its
  place in ECMA-376: document defaults, chains of paragraph and character styles, linked styles, toggle
  properties, the regions of a table style, numbering levels, tab stops, and "off" against an inherited value.
  100 tests are green on Scala.js and the same 100 on the JVM. D-WL1 and D-WL2 are confirmed, with additions: a
  property says how it lies over an earlier level, `MarkOff` has an id of its own, and a mark's descriptor says
  whether it overrides or toggles. The plan is corrected in four places: numbering has two places in the
  hierarchy and not one (F-WL5-5), the toggle rule is the standard's exclusive or (H.1), capitals are two marks
  (F-WL5-7), and a table style needs more sets than `StyleNode` had (F-WL5-8). The spike's own question, whether
  the resolver resolves as Word does, is not answered: nothing was checked against an application. Nine points
  have two readings (H.2), four of them because Microsoft's notes say that Word differs from the standard.
  Thirteen cases hold both results, every case runs under all 512 combinations of answers, and the resolver has
  one switch per question.
- **S-WL3, done 2026-12-15 (appendix I), the owner's hand test included.** Built after FX3 to FX6, on `master` at
  `a32f549` merged into the branch: a throwaway JVM module `ember-fx-page-spike` with pages of header, body and
  footer, S-WL2's composer compiled from its own source with a measurer over `TextFlow`, and FX3's viewport cull
  over pages; four files of `ember-fx` and `ember-fx-input` gained fragments (251 lines). Clipped fragments hold
  on JavaFX 25: a paragraph on two pages is two `TextFlow`s with the same content, clipped and shifted, its
  lines identical in both, and the line after the edge drawn at the top of the next page and nowhere on the
  first. Caret, hit and selection across the edge go through the position map by fragment and affinity;
  typing, Backspace, Delete, Enter, undo, Left, Right, Up, Down, Shift, click, Shift+click, a drag, copy and a
  composition at both sides of the edge go through FX4's input unchanged. After every edit the pages equal a
  fresh layout of the same document. 45 tests are green, 13 of them the composer's own, now on the JVM. D-WL12 is confirmed
  for JavaFX. Of section 8, two features are native, five emulations hold, four hold with limits and character
  spacing waits (F-WL3-10). One page and three pages printed through `PrinterJob` to "Microsoft Print to PDF"
  with no dialog (F-WL3-11). At 312 pages a keystroke takes 5.7 to 6.9 ms to the end of its layout pulse
  (F-WL3-12). For the owner's requirement of the same day, the spike swaps the flow view and the page view over
  one session without losing selection or history (F-WL3-13). What the spike adds to the plan: pages on whole
  pixels (F-WL3-7); containers measured in the scene, with a cache that a commit and a style change clear
  (F-WL3-6); the fresh-layout check in a scene of its own (F-WL3-8); printing moves a page to the origin and
  shows a culled page (F-WL3-11). Not verified by a machine: dead keys and a real Japanese input method at a
  split paragraph, and a hand's look at the demo; those were the hand test in appendix I, which found no fault. Lists and tables are
  not divided across pages (F-WL3-5).

## 11. Risks

| Risk | Why | Mitigation |
| --- | --- | --- |
| One editable host over page fragments | engines differ in caret movement over non-editable gaps, in selection across them, and in what an input method does at a fragment edge | S-WL2 has run: P3 holds in three engines and P2 is not needed (appendix F), and the owner's hand test with real input methods found no fault. What remains: the rules of 5.7.4, above all for `content-visibility`; one open case (an input method over a selection that is off screen, Chromium) |
| Pages differ between browser and JavaFX | each platform breaks lines itself; fonts and shaping differ | the same fonts through `FontCatalog`; the same rules through the shared composer; Q-WL4 decides whether an own line breaker is worth its price |
| JavaFX emulations | `TextFlow` has no run background, no baseline shift, no letter spacing, no first-line indent and only left tab stops | S-WL3 has run (appendix I): each is emulated and holds, or holds with stated limits, except letter spacing, which waits for JDK-8092100; section 8 gives the verdict per feature. What remains: the limits of line spacing and of centre, right and decimal stops (two layout passes), and synthetic small capitals. JDK issues are tracked, not worked around at any price |
| Large documents | measuring, composing and mounting hundreds of pages | measurement cache, restart-and-converge, time slices, `content-visibility` and cull, estimated heights on open; targets in WL5's acceptance |
| DOCX is very large, and users expect everything | hundreds of elements in use, each with attributes and rules of its own (F-WL4-12); differences in layout are seen at once | staged mapping; preservation; the loss report; a stated target (section 2, Q-WL5). S-WL4 has counted the format in use and ordered the stages by it (appendix G): 882 element names in 1,650 documents, 484 of them WordprocessingML's own. What stays open is frequency, because the owner's corpus is two documents (Q-WL11) |
| Styles resolve differently than in Word | nine points of resolution have two readings (appendix H.2); for four of them Microsoft has written down that Word differs from the standard, and five concern table style regions | one switch per point in the resolver; Microsoft's notes where there are any; the check in Word at DX1 and DX2 (Q-WL5); the 83 cases of S-WL5 hold both results |
| "Word level" has no end | every user knows a different fifth of Word | tiers with releases; an explicit list of what waits and what is never done; Q-WL9 |
| The 3.0 break | applications on 2.x have to migrate | one break, a migration note, byte-identical JSON, unchanged Markdown and HTML, a bundle budget of 10 % (6.2; 6 % up to WL2) |
| Derived state drifts | labels, resolved formats and page numbers are computed incrementally | every index has a from-scratch twin and a property test that holds the two equal |
| Tracked changes multiply cases | every editing command gets a tracked behaviour; tables and structure are hard | text and paragraph marks first; the strict safety net; the accept-all and reject-all property tests |
| Own ZIP and XML code | they parse untrusted files | no DTD and no entities by construction; limits; fuzz tests; part names are never file paths. S-WL4 built both readers with the limits and with hostile fixtures made by hand, and ran them over 1,673 public test files: 25 refused, each by a kind with a name, no exception and no hang (appendix G). DX1's import refuses 26 of them and takes the rest through a round trip without a difference in the model, and its fuzz tests run on both platforms (appendix P) |
| Fonts | a missing font changes every line; licences | substitution table; an optional font pack (Q-WL7); layout again when a font has loaded |
| Two tracks in one repository | WL1 breaks what FX3 to FX6 build on | nothing is built in the main tree before 2.1.0; spikes in their own worktree; the requests of section 12, so that less has to be redone |
| Accessibility of the page view | fragments and copies could confuse assistive technology | document order kept in the DOM; copies hidden; a screen-reader check in WL5, and on JavaFX on top of FX4's support |

## 12. Cross-repository and cross-track items

**Cross-repository** (each needs the owner's word; none is needed before WL2). Typed presentation needs no
change in scala-ee-ui, because `HostElement.setStyle` exists. The JavaFX test runtime is already asked for as
XR-FX1 in the JavaFX plan; the Word-level suites use the same one.

| ID | Repository | What | Needed for |
| --- | --- | --- | --- |
| XR-WL1 | scala-ee-ui | controls the document toolbar needs on both platforms, where they are missing: colour picker, font and size combo box, a gallery with previews, a ruler. To be checked against the control modules at the start of WL2; Ember can build them locally first. **Checked in WL2** (appendix L): the JavaFX controls have a `ComboBox` and a `ColorPicker`, the browser controls neither; neither has a gallery with previews or a ruler. Ember builds the toolbar's fields itself on both platforms (D-WL41), on JavaFX over Scala EE UI's `ComboBox`; nothing is asked of scala-ee-ui for WL2. The ruler waits for WL5 | WL2, WL5 |
| XR-WL2 | scala-ee-docs | pages for the Word profile | each release |

**Cross-track requests to the JavaFX track.** These are requests, not requirements: where the JavaFX track
cannot take one, the named WL phase does the refactoring later. They are listed so that FX3 to FX6 do not build
something Word level has to tear down. This plan itself touches none of those files.

| ID | Phase | Request | Why | Status in `master` at `a32f549` (S-WL3) |
| --- | --- | --- | --- | --- |
| XT-WL1 | FX3 | keep "one block is one `TextFlow`" out of the position map's API: key geometry by node and fragment | 5.7.5: a paragraph on two pages has two flows | **built in WL1** (`485a79b`). 2.1.0 had the shape of the API (`FxTextBlock.fragments`, `FxTextFragment`, an `FxLocation` of block and index) with always one fragment, and S-WL3 filled it in on its branch (251 lines in four files, F-WL3-3). WL1 took that over with tests: `FxTextBlock.split` into mirror flows with line ranges, `fragmentAt(index, atLineEnd)`, `FxPositionMap.fragmentOf` and `nearestFragment`, `FxFragmentRoot`, the selection drawn over every fragment, and the caret geometry over the lines of all fragments. What is left is WL5's page view itself |
| XT-WL2 | FX3 | let `KeyedProjection.mount` take the node to mount at (the root by default), and add a call that brings the views of given nodes up to date without a change set | 5.2.1 story mounts; 5.3.5 derived invalidation. No context parameter is needed: a `ProjectionBackend` is an instance and can hold the resolver itself | **built.** `KeyedProjection.mount(document, at: Option[NodeId] = None)` and `KeyedProjection.refresh(nodes)` (`ember-view/src/main/scala-3/ember/editor/view/KeyedProjection.scala:69` and `:86`), `ProjectionBackend.refreshSubtree` (`ProjectionBackend.scala:76`), and `FxDocumentView.refresh(nodes)` on JavaFX (`ember-fx/src/main/scala-3/ember/editor/fx/FxDocumentView.scala:179`). S-WL3 used `refresh` to restyle paragraphs |
| XT-WL3 | FX4 | put the neutral `Shortcut` twin and the binding tables into a cross module | 5.12: Word-level bindings are written once | **built.** `KeyChord` in the cross module `ember-input` (`ember-input/src/main/scala-3/ember/editor/browser/KeyChord.scala`; the package keeps its old name until the renames of Q-WL3), the binding tables of every feature in the cross module `ember-input-support` (`ember-input-support/src/main/scala-3/ember/editor/inputsupport/FeatureInput.scala`), read by the browser and by `FxEditorInput` (`ember-fx-input/src/main/scala-3/ember/editor/fxinput/FxEditorInput.scala`). S-WL3's undo and redo keys went through them |
| XT-WL4 | FX5 | extract the neutral part of `ToolbarAction`, `ToolbarGroup`, `ToolbarState` and `CommandState` instead of writing a second toolbar model | 5.12: one action model | **built.** The cross module `ember-toolbar-core` holds `ToolbarAction`, `ToolbarGroup`, `ToolbarState`, `CommandState` (`ember-toolbar-core/src/main/scala-3/ember/editor/toolbar/`), and `FxEditorToolbar` renders the same model (`ember-fx-toolbar/src/main/scala-3/ember/editor/fxtoolbar/FxEditorToolbar.scala`). `ember-actions` (5.12) grows from it. S-WL3 did not use a toolbar |
| XT-WL5 | FX3 | keep the viewport cull behind a small interface | 5.7.5: the page view culls pages instead of blocks | **built.** `trait FxViewportCull` with `FxBlockCull` as FX3's own (`ember-fx/src/main/scala-3/ember/editor/fx/FxViewportCull.scala:27` and `:52`), and `trait FxCullingRoot` for a root view that culls itself (`FxDocumentView.scala:39`). S-WL3's page root culls pages through it with no change to `ember-fx` (F-WL3-9) |
| XT-WL6 | FX4 | ~~keep the visual-line caret movement (up, down, home, end) free of JavaFX types where possible~~ withdrawn on 2026-12-15 | 5.7.4: the browser page view might have needed it at page edges. S-WL2 shows that it does not: native movement holds there in the three engines (F-WL2-4) | withdrawn. FX4 built `CaretMotion` in `ember-input-support` anyway, and it stays (the JavaFX plan's own note). On JavaFX, Up and Down cross a page edge with it once `FxCaretGeometry` reads the lines of every fragment (F-WL3-4) |

**Requests of the ribbon track** ([RIBBON-PLAN.md](RIBBON-PLAN.md), section 21). The ribbon is on `master` since
`5d1e102`; its RB5 came in with the merge `ca68b83` (2026-12-18), at a green point of WL11.

| ID | Request | Status in `master` at `ca68b83` |
| --- | --- | --- |
| XT-RB1 | new commands arrive as `ToolbarItem`s with stable ids in a `ToolbarGroup`, and their addition gains a fragment when their place is settled | done for WL10, and for WL11's commands (appendix X): the ribbon places them by id |
| XT-RB5 | D-WL56 and D-WL174 are marked as answered by the ribbon | **done** (section 13): the contextual tabs Table and Header & Footer answer both. Known from the ribbon's RB5, not changed: `Ctrl+Home` in a header goes to the start of the body, and so leaves the header (F-RB15); Word stays in the header |
| XT-RB6 | RB5 added to the press filter of `FxPageColumn` that a press beside the live header or footer goes to the body (D-RB48) | merged without a conflict; WL11's JavaFX handles listen on the view's content and leave that filter alone |
| XT-RB7 | WL11 reuses the ribbon's ids for tables and pictures instead of making new ones; what RB5 changed in their forms is in the ribbon plan's E.9 | WL11 does (appendix X). Since RB5 every dialog of the editor, the Word level's among them, has its fields in one line (D-RB46); the browser and JavaFX suites of those dialogs are green after the merge |
| XT-RB8 | WL11's five new commands (`image-crop`, `image-rotate-right`, `image-rotate-left`, `image-reset-size`, `table-select`) get their places in the ribbon's tabs by id; until then they stand on its tab More, as XT-RB1 has it, and both demos' tests expect that tab for them | open, for the ribbon (X.6): the suggested places, labels and icons are in X.6; three of the icons are not in `ember-icons` (F-WL11-4) |

## 13. Decisions taken by recommendation (D-WL)

The owner asked for ordinary design questions to be decided by recommendation and recorded. These are the
records; a word overturns any of them. The ones marked ◆ shape the 3.0 break; Q-WL2 confirmed them on
2026-12-15, subject to what spike S-WL1 finds in the code. S-WL1 has run (appendix E) and confirms the two it
could test, D-WL4 and D-WL5; D-WL1 and D-WL2 were not part of it. S-WL2 has run (appendix F) and confirms the
browser's half of D-WL12. S-WL5 has run (appendix H) and confirms D-WL1 and D-WL2, on prototypes of its own.
S-WL3 has run (appendix I) and confirms the JavaFX half of D-WL12. D-WL28 to D-WL46 were taken while WL2 was built (appendix L), D-WL47 to D-WL57 while WL3 was (appendix M), D-WL58 to D-WL76 while WL4 was (appendix N), D-WL77 to D-WL129 while WL5 was (appendix O), D-WL130 to D-WL138 while DX1 was (appendix P), D-WL139 to D-WL158 while DX2 was (appendix Q), D-WL159 after its push (appendix O.8), D-WL160 after the check in LibreOffice (appendix R), D-WL161 to D-WL178 while WL6 was (appendix S), D-WL179 to D-WL189 while DX3 was (appendix T), D-WL190 to D-WL202 while WL8 was and D-WL203 to D-WL214 while DX4 was (appendix U), D-WL215 to D-WL226 while WL9 was (appendix V), D-WL227 to D-WL261 while WL10 was (appendix W) and D-WL262 to D-WL280 while WL11 was (appendix X).

| ID | Decision | Instead of | Section |
| --- | --- | --- | --- |
| D-WL1 ◆ | block formatting is an open, typed `FormatSet`. **Confirmed by S-WL5** on a prototype: one value per property, absent is inherited, levels laid over each other, and a property may say how it lies over an earlier level (F-WL5-2) | fields per node; one closed record | 5.3.2 |
| D-WL2 ◆ | marks get descriptors; "off" is an explicit mark. **Confirmed by S-WL5**, with three additions: the "off" has a mark id of its own, a set never holds a mark and its "off", and the descriptor says whether a mark overrides or toggles (F-WL5-3) | payloads on the five standard marks | 5.3.1 |
| D-WL3 | lengths are integers in EMU | floating point; twips | 5.3.3 |
| D-WL4 ◆ | the head is a second root. **Confirmed by S-WL1**: one generalised invariant, six core files, nothing above the core changed (F-WL1-1) | a pinned child of the root; fields on `Document` | 5.2.2 |
| D-WL5 ◆ | stories are owned through parent and child; opaque elements hide them from the flow around. **Confirmed by S-WL1**: a note moves, goes and comes back with its paragraph through the ordinary operations, and `Flow` keeps every text walk inside one story (F-WL1-4) | reference tables | 5.2.1 |
| D-WL6 | sections are start markers; the first one lives in the head | section containers; Word's end-of-section properties | 5.2.3 |
| D-WL7 | notes live in the tree, under their reference | note bodies in the head | 5.2.4 |
| D-WL8 | `HeadingNode` stays, with six levels, and implies its style | headings only as styled paragraphs | 5.3.4 |
| D-WL9 | lists stay structural; numbering definitions plus a `Numbering` property | flat lists | 5.4 |
| D-WL10 | merged cells are covered cells | ragged rows | 5.5 |
| D-WL11 | derived data is never stored; cached results only on save and export | stored labels and page numbers | 4, 5.6 |
| D-WL12 | layout: a shared pure composer; line breaking by the platform; DOM fragments in the browser; clipped `TextFlow`s on JavaFX. **Confirmed for the browser by S-WL2**: the fragments hold in Chromium, Firefox and WebKit, and the fallback P2 is needed in none (F-WL2-1). **Confirmed for JavaFX by S-WL3**: two clipped and shifted `TextFlow`s with the same content show a paragraph on two pages with identical lines, and caret, hit, selection and input hold across the edge through the position map by fragment; the pages equal a fresh layout after every edit (F-WL3-2, F-WL3-3) | canvas; an own surface; an own line breaker now | 5.7 |
| D-WL13 | one decoration layer with painters per platform | a mechanism per feature | 5.8 |
| D-WL14 | comments in the head with a set-valued mark; tracked changes as marks and properties, hooked in through prioritized handlers | range marker nodes; tracking by diff | 5.9 |
| D-WL15 | DOCX through an own dependency-free reader and writer with preservation | a library per platform; conversion on a server | 5.10 |
| D-WL16 | Ember JSON is the stored format; DOCX is for exchange | DOCX as the stored format | 5.10 |
| D-WL17 | a `DocumentEditor` control beside the unchanged Markdown control | one control with modes | 5.12 |
| D-WL18 | one action model for both toolbars | a toolbar model per platform | 5.12 |
| D-WL19 | left-to-right scripts first; the model carries direction and language from the start; no vertical text | | 5.3 |
| D-WL20 | a tab is the character U+0009 | a tab node | 5.6 |
| D-WL21 | `Length` lives in the core, as an opaque `Int` in EMU with exact conversions from every unit (WL1, C-WL9) | a type in `ember-html` or in a format module, which the core's properties could not use | 5.3.3 |
| D-WL22 | presentation is a vector of typed `CssDeclaration`s of a closed property list, built only through `Css`; the editor sets it with `setStyle`, the HTML output and the clipboard write it inline as `style`, which a mail body needs; the parser reads `style` into declarations and reports each part it drops, and WL2's import rules turn them into formatting (WL1, C-WL9) | CSS strings; classes and a style sheet | 5.3.6 |
| D-WL23 | the span properties are checked per cell: a span below two, a span on a covered cell and either on anything but a cell are refused; whether a table's spans and covered cells agree is left to WL3, which brings merge and split (WL1, C-WL7) | a grid validator in WL1 | 5.5 |
| D-WL24 | a value names a head node by `NodeId` (`HeadReference`). A copy carries the named head nodes with what they need, narrowed, else their whole parts, else no head; a paste merges the head by id before the body, the receiving document wins, unknown, refused or colliding nodes are left behind, a document without a head takes none, and nothing in the head makes a paste fail. On the wire the head is the envelope's optional key, so a 2.x reader falls back to HTML (WL1, C-WL12) | names as strings; the whole head in every copy; a paste that fails on a head conflict | 5.2.2 |
| D-WL25 | `ember-input` depends on `ember-rich-text`, so that `CompositionRegion` walks through `Flow` (WL1, C-WL16) | `Flow` in the core; a walk interface in the core | 7 |
| D-WL26 | the JavaFX walks stop at the core's `OpaqueElementNode`; `ember-fx` keeps depending on the core and `ember-view` only (WL1, C-WL16) | `ember-fx` on `ember-rich-text` for `Flow` | 5.7.5 |
| D-WL27 | after Q-WL12: sbt IDs `ember-<module>`, the artifact without the family prefix, as Scala EE UI names its projects; both boundary checks leave the build's own `scala-ee-ui-ember-*` artifacts to the project allowlist, since the blocklist entry `scala-ee-ui` matches them; `ember.editor.input` joins the imports forbidden below the input layer, and `ember-input`, `-input-support`, `-fx-input` and `-fx-control` forbid `ember.editor.browser` | IDs equal to the artifacts (`scala-ee-ui-ember-core`); the 2.x IDs kept | 6.3 |
| D-WL28 | the resolver's default readings are `Readings.recommended` (F-WL5-10): Microsoft's reading where Microsoft has written that Word differs from the standard (Toggle, RegionOrder, LookDefault, Corners), Ember's for FirstLine and MissingStyle; LibreOffice's for BandStart and StyleNumbering since D-WL160. The 83 cases still run under all 512 readings (WL2) | the standard's reading at every point | 5.3.5, H.2 |
| D-WL29 | the default template is modelled on Word 2013 to 2021's `Normal.dotm`: Calibri 11 pt in the document defaults, 8 pt after, a line of 1.08; headings in Calibri Light in the theme's first accent, kept with the next paragraph; an empty document of the profile starts with it. The theme itself is not modelled: fonts and colours are the values it gives. DX1 compares it with a file Word writes (WL2) | an empty style sheet; Word 365's Aptos template | 5.3.4 |
| D-WL30 | `FormatExtension` contributes `HeadNode`; every later part of the head (numbering, notes, headers) depends on it, so that one extension contributes the head (WL2) | each head part bringing the head | 5.2, 5.3.4 |
| D-WL31 | `ApplyStyle` keeps a paragraph's direct formatting and its runs' marks; Word's rule that a paragraph style removes a character format covering more than half of the paragraph is not reproduced (WL2) | Word's 50 % rule | 5.3.7 |
| D-WL32 | what Enter opens after a block is a seam of `RichText` (`BlockSplit`, injected like `MarkResolver`): the Word profile's `FollowingStyle` opens the style's next at the end of a paragraph and keeps a heading a heading when it is split; `BlockSplit.none` keeps 2.x's behaviour (WL2) | a Word-profile Enter handler beside the rich-text one | 5.3.4, 5.3.7 |
| D-WL33 | the Word profile's HTML: semantic tags come from the resolved marks, a styled or coloured underline is CSS; a block carries its paragraph CSS and the run CSS its style gives, a run writes only what differs; headings get `font-weight: 400` where their style is not bold; a border style becomes the closest of CSS's; superscript and subscript are set at two thirds of the size. Word's `mso-` hints are left out without a diagnostic, Word's `Mso` classes are read as styles, a paragraph style is written as Word's class (WL2) | inline CSS for every property of every run; tags for nothing | 5.3.6 |
| D-WL34 | a multiple of line spacing: the editor sets it against the font's own line height (ascender, descender and gap of a table of fonts, `FontMetrics`), the HTML export as Word writes it (the multiple itself); "at least" becomes "exactly" through HTML, since CSS has no minimum line height (WL2) | the multiple as CSS's `line-height` everywhere, which draws Calibri's lines about 20 % too tight | 5.3.6, 8 |
| D-WL35 | a `CssDeclaration` keeps the typed value it was built from (`CssValue`), so an import reads values back without parsing text; line heights are written in thousandths; `HtmlPresentationImport` is an SPI beside the import rules, and the import policy takes class prefixes (`Mso`); `HtmlExport` is the body as HTML, which the clipboard uses (WL2) | the declaration as text only; Word-specific code in `ember-html` | 5.3.6 |
| D-WL36 | a paragraph's box is drawn as Word draws it (`BlockBox`): borders outside the indents, their space inside; what the paragraphs beside it decide (contextual spacing, 17.3.1.9; a border group and its border between, 17.3.1.24) is the derived index `BlockNeighbours`, held equal to computing it afresh by a random-edit test. In the flow views spacing before and after adds up as Word adds it; that HTML collapses it outside the editor is accepted until the page view (WL2) | CSS's box model; spacing collapsed in the editor too | 5.3.6, 8 |
| D-WL37 | hidden text is drawn dotted in the editor on both platforms and left out (`display: none`) in the export (WL2) | hidden text not shown in the editor | 8 |
| D-WL38 | tab stops: `TabLayout` (`ember-format`) is Word's rule for where a tab goes, read by both views. In the browser a run shows each tab in an element of its own (`RunTab`, in `ember-document` behind the run shape of `ember-ui`, so that the content profile does not link it) sized after measuring, leaders as backgrounds; on JavaFX a block with centre, end or decimal stops or leaders lays its tabs out itself as spacers, left stops stay with `TabStopPolicy` (WL2) | CSS `tab-size` alone, which knows only one interval | 5.3.2, 8 |
| D-WL39 | the action model is in `ember-toolbar-core`: `ToolbarItem` with the kinds `ToolbarAction`, `ToolbarChoice`, `ToolbarValue`, `ToolbarGallery` and `ToolbarDialog`; `ToolbarGroup` holds items (a 3.0 break, MIGRATION-3.0 section 2). `ember-actions` describes the Word profile's Home tab with them once, for both platforms (WL2) | a model of its own in `ember-actions`; actions only, with the toolbars knowing the rest | 5.12 |
| D-WL40 | a dialog is described by a neutral form (`DialogForm`: sections of text, choice and check fields, and what applying the values does), which each platform draws as it draws any form; a refused form stays open with its reason; a mixed selection shows an empty field or an indeterminate check box, and what the user leaves alone stays as it is (WL2) | a dialog kind per dialog that each platform implements | 5.12 |
| D-WL41 | the toolbars draw a choice whose options have icons as one button per option and one without as a list, a font or size as an editable box with suggestions, a colour as a list with swatches, the style gallery as a list whose entries show their style (a strip of previews later, with the ribbon); every field is a Tab stop of its own whose arrow keys stay inside it (WL2) | a gallery strip now; one Tab stop for the whole bar | 5.12 |
| D-WL42 | Word's keys in the neutral tables, placed before the standard ones: `Ctrl+L`, `E`, `R`, `J` align, `Ctrl+Shift+N` sets Normal, `Ctrl+Alt+1` to `3` the headings, so `Ctrl+E` centres and no longer marks inline code in the Word profile; Tab types a tab character outside a list and indents in one, with `TabPolicy.IndentsUntilEscape` (WL2) | the standard keys unchanged; Tab always indenting | 5.12 |
| D-WL43 | the dialogs show lengths by language: German in centimetres with a decimal comma, English in inches with a point, spacing in points; typed values may name `cm`, `mm`, `in`, `"` or `pt` and use either separator (WL2) | points everywhere; the platform's locale | 5.12 |
| D-WL44 | `ClipboardCodec` takes the HTML import policy (`htmlPolicy`, by default the one of 2.x), so the Word profile's editors paste Word's styles as the profile's import reads them (WL2; MIGRATION-3.0 section 3) | a codec of the profile's own | 5.3.6, 5.12 |
| D-WL45 | `DocumentEditor` begins as `ember-document-control` and `ember-fx-document-control`: the toolbar and the continuous surface, Ember JSON as the value. Every `DocumentViewOption` shows the continuous surface until the page view of WL5 hands the control a page view (WL2) | waiting with the shell until pages exist | 5.12 |
| D-WL46 | What the Word profile draws differently in a shared module sits behind a seam its own module fills, so that the content profile does not link it: a run takes a `RunShape` (`ember-ui`), and the tabbed run with `RunTab` lives in `ember-document` (WL2, F-WL2-1) | the tab elements in `ember-ui`, as first built: the text profile at +6.67 %, over the budget | 4 (principle 7), 6.2, 5.6 |
| D-WL47 | the export carries no numbering labels: a list is an HTML list its reader numbers, and a numbered paragraph is written without its level's indents, since HTML has no label to go with them; in the editor a list with a definition is laid out by its paragraphs, which resolve the level's indents, and has no marker or indent of its own (WL3) | labels written as text into the output | 5.4, 5.3.6 |
| D-WL48 | a label is generated content: in the browser the block's shape names it in `data-ember-label` and a rule of `DocumentLabels`' style sheet draws it with `::before`, as wide as the hanging indent where a tab follows it; on JavaFX an `FxLabel` in the block's text flow, after the first line's spacer. The caret cannot enter it and the selection does not count it (WL3) | a label element in the editor's DOM, which caret and selection would have to step over | 5.4, 8 |
| D-WL49 | split is the inverse of merge: the covered cells come back empty and the content stays in the first cell, Word's "Split Cells" with the numbers it proposes for a merged cell (WL3) | a dialog of rows and columns to split into | 5.5 |
| D-WL50 | column widths follow their columns: an inserted column takes half its neighbour's width, a deleted one takes its width with it; normalization trims widths beyond the last column, and missing widths share what is left (WL3) | widths kept by position, the table reflowing | 5.5 |
| D-WL51 | merge and split belong to `TableExtension`, since every profile can hold merged cells (C-WL7); the formatting of tables is `TableFormatExtension`, and `ember-table` depends on `ember-format` for its properties. The content profiles link none of it (WL3) | a table module of the Word profile | 5.5, 7 |
| D-WL52 | what a table looks like reaches every node in it: `TableLooksIndex` keeps per table its format, its style with what that is based on, the rows' formats, the grid and the merged areas, and names every node of a table whose shape changed, so the projection draws them again; typing in a cell changes no shape (WL3) | drawing a table again on every change in it | 5.5, C-WL10 |
| D-WL53 | on JavaFX, of two cells that meet, the one above or before draws the line between them, unless the other states that side itself; the browser collapses borders with `border-collapse` (WL3) | each cell drawing all four sides, doubling the inner lines | 5.5, 8 |
| D-WL54 | the HTML export leaves out an element its shape hides, above all a cell a merged area covers, since a mail client need not honour `hidden`; the editor keeps the hidden cell, and the import writes covered cells back where `colspan` and `rowspan` leave places out (WL3) | the covered cells in the output as `hidden`, as C-WL7 had it | 5.5, 5.3.6 |
| D-WL55 | a paste of Word's tables reads Word's default cell margins (0 and 5.4 pt, which every cell of its HTML and of Ember's states) as no margins of the cell, the column widths from the cells that span one column, the alignment from `align` or automatic margins, and `valign` (WL3) | margins on every pasted cell | 5.3.6, 5.10 |
| D-WL56 | "insert table" makes three rows of three columns in Table Grid without header cells, as Word does; the toolbar's table group holds what WL3 has: rows and columns, delete, merge, split, and the table style as a list. A table properties dialog and Word's Table Design and Layout tabs wait for the ribbon; `FormatTable` sets any table, row or cell property already (WL3). **Answered by the ribbon** (XT-RB5): the contextual tab Table with `table-properties`, a dialog over `FormatTable` ([RIBBON-PLAN.md](RIBBON-PLAN.md), 6.2, E.7) | a properties dialog in WL3 | 5.12 |
| D-WL57 | a dragged column edge moves between its two columns, the one before growing by what the next loses, neither below 12 px; the last edge widens the table. The widths start from the table's own or from those drawn and are set at the end in one step (`SetColumnWidths`); both platforms share `TableResize` (WL3) | a drag that scales every column | 5.5, 5.12 |
| D-WL58 | the layer, its sets and sources, `BlockText`, the spelling SPI and `SpellingDecorations` live in `ember-decoration`, cross-built and headless, so both painters, `ember-search` and the Word profile share one of each; a module only for spelling would hold one class (WL4) | a module `ember-spelling` beside it | 5.8, 7 |
| D-WL59 | `SpellChecker` is synchronous: a Hunspell lookup takes microseconds, and the block scheduler of the layer checks at most a budget of blocks per flush (200 by default) and throws away answers to a revision that has passed (WL4) | a checker that answers with futures | 5.8 |
| D-WL60 | the spell check leaves alone what Word leaves alone by default: words in capitals, words with digits, internet and file addresses (`SpellingOptions`); Ignore All holds for the session and does not write into the document or a dictionary (WL4) | checking every word; an ignore list in the document | 5.8 |
| D-WL61 | the browser painter writes no DOM of the editor: inline decorations are ranges of the Custom Highlight API, their typed styles `::highlight` rules in a style sheet put first in the head, every value behind a custom property named after the style; node decorations are rules addressed by `data-ember-node` in a style sheet scoped to the editor (WL4) | wrapper elements or classes written through the projection | 5.8, 5.3.6 |
| D-WL62 | a `DecorationSet` groups decorations under a node id, the block of a block analysis, so that a source replaces the decorations of one block without touching the rest; a commit maps every group (WL4) | one flat vector per source | 5.8 |
| D-WL63 | a source that hears of a commit before the layer and asks for a refresh makes the layer catch every set up through `EditorSession.mappingSince` first; the layer then skips that commit's mapping, and a set whose mapping has left the session's retention is asked for again (WL4) | an order of listeners that the layer enforces | 5.8 |
| D-WL64 | the browser's cell selection keeps its rule that hides the native selection in selected cells and paints the cells as node decorations, on the editor's layer when it is given one; on JavaFX the cell selection stays in `FxSelectionView`, which draws it with the text selection (WL4) | the cell selection as a source on both platforms | 5.8, 5.5 |
| D-WL65 | code highlighting stays in the browser: its tokens are a source on a layer of its own, painted by the browser painter, with its API and highlight names of 2.1.0; JavaFX gets it when a profile wants it (WL4) | a JavaFX code highlighter in WL4 | 5.8 |
| D-WL66 | a replacement and a spelling correction select the range and type the new text through `RichText.InsertText` (or delete with `DeleteBackward`), so the new text takes the marks of the first replaced character, as in Word, and the history's rules apply (WL4) | a splice of the run's text | 5.8, 5.11 |
| D-WL67 | the JavaFX painter draws `Path`s in an unmanaged group at the bottom of the view's overlay, under the selection, each time the view draws its overlay and when the layer changes; a decoration's text colour is not drawn there, since the text is the projection's (WL4) | colouring the `Text` nodes | 5.8, 8 |
| D-WL68 | a search walks the stories in `Flow.stories`' order; a match stays inside one block and is skipped where it would start or end at an atom or a note (`U+FFFC`); a whole word has no letter, digit or `_` next to it; `$0` to `$9` and `$$` are expanded in regular-expression mode only; at most 10,000 matches, with a flag that there were more (WL4) | matches across blocks; an unlimited search | 5.8 |
| D-WL69 | Replace replaces the selected match only, as Word does, and goes on to the next; Replace All is one transaction and one step of the history and keeps the selection where it was; Find Next starts from the selection unless the selection is the current match (WL4) | Replace All as one step per match | 5.8, 5.11 |
| D-WL70 | Find and Replace is a form of the toolbar's dialog service with buttons of its own and without modality (`DialogForm.actions`, `modal`), not a new kind of dialog; Ctrl+F and Ctrl+H open it, since Word's navigation pane waits for the shell; F3 and Shift+F4 find the next match, Shift+F3 the one before; it opens with the last query, or the selection within one paragraph, and closing it takes the highlights away (WL4) | a find bar of its own on each platform | 5.12 |
| D-WL71 | `BlockText` reads an opaque element, a note, as `U+FFFC` like an atom, so that the offsets of the text after it stay true and no search or check joins the words on both sides of it (WL4) | leaving the note out of the block's text | 5.8, 5.2.4 |
| D-WL72 | in the browser the native spell check runs unless the application gives a dictionary: `lang` on the editor's root is the document's language, on a block where its language differs, on a run where it differs from its block's, and a correction from the browser's menu arrives as `insertReplacementText` and is read back from the DOM. With a dictionary `spellcheck` is off and Ember draws its own lines and menu, so the user sees one checker, not two (WL4) | both checkers at once | 5.8, 8 |
| D-WL73 | the browser's spelling menu for an application's dictionary is a small menu of Ember's beside the surface (`role="menu"`, the arrows, Enter, Escape), since a page cannot add entries to the browser's context menu; over a word that is not misspelt the browser's own menu opens (WL4) | a menu in the toolbar | 5.8, 5.12 |
| D-WL74 | suggestions come in the case of the misspelt word: capitalised for a capitalised word, in capitals for one in capitals, as Word offers them; Hunspell does this itself, the word lists of `SpellChecker.ofWords` do it after the lookup (WL4) | the dictionary's case | 5.8 |
| D-WL75 | `ember-fx-spelling` reads a dictionary into memory (Lucene's in-memory sorting, no temporary files) and finds a run's dictionary by its whole language tag, else its primary language, else another dictionary of the same primary language, so that a German dictionary checks Austrian German rather than nothing; a suggestion stops after 250 ms with what it has found (WL4) | sorting in a temporary directory; checking only exact tags | 5.8, Q-WL7 |
| D-WL76 | Apache Lucene is `ember-fx-spelling`'s alone: the boundary lint forbids it in every other module (`forbiddenArtifacts`, `fxForbiddenModules`) and this module allows it; the module needs neither JavaFX nor Scala EE UI, which are test dependencies of its editor test (WL4) | relying on nobody adding the dependency | 7, Q-WL7 |
| D-WL77 | the Word profile's headless half and both editors depend on no page module: `DocumentProfile(additions)` takes extensions, JSON and HTML from other modules, and the page modules hand theirs and their views to the control, so that the mail profile pays nothing for pages (5.12) (WL5) | `ember-document-formats` on `ember-section`, as section 7's diagram drew | 5.12, 7 |
| D-WL78 | `PageSetup.default` is A4 portrait with Word's German "Normal" margins (2.5, 2, 2.5 and 2.5 cm, header and footer at 1.25 cm), one column, decimal page numbers (WL5) | Letter with the American margins | 5.2.3 |
| D-WL79 | a section break's missing property is that of the section before it, the first section's the default; how a section starts belongs to its break and is not inherited, and the first section has none (WL5) | every missing property from the default | 5.2.3 |
| D-WL80 | a break inserted at a block's start goes before it, elsewhere the block splits as Enter splits it; breaks stand only among the root's children (passed inside tables, lists and stories); Backspace at a section's start and Delete before a break remove the break as one unit (WL5) | breaks inside containers; an empty paragraph around each break | 5.2.3, 5.12 |
| D-WL81 | the measurer and the composer count CSS pixels as `Double` (`Px.of(length)`): both platforms measure pixels, `Length` is an `Int` of EMU that overflows at 2.35 m of a long table, and doubles add alike on Scala.js and the JVM; golden text writes tenths of a pixel (WL5) | `Length` throughout | 5.7.2, 5.7.3 |
| D-WL82 | a block's extent includes its space before and after; the composer leaves the space before out at the top of a page that a natural break began (keeping it on the first page, after forced breaks and at section starts) and lets the space after hang below the body (WL5) | the platform's margins outside the extent | 5.7.2 |
| D-WL83 | keep with next moves a chain only if it would fit on an empty page; otherwise the blocks whose chain cannot fit stay where they are. Containers take page break before and widow control from their first paragraph and keep with next from their last (WL5) | a chain that always moves, leaving empty pages | 5.7.2 |
| D-WL84 | a continuous section with another page geometry begins a page; NextColumn is treated as continuous; a continuous section's restart of page numbers counts from its next page; columns are balanced only before a continuous break and not after a forced column break; vertical alignment applies to a page of one region; Justify spreads the free space between the parts of a one-column page that does not end its section (WL5) | | 5.7.2, 5.2.3 |
| D-WL85 | restart and converge: the composer adds inserted and removed blocks to the changed set itself, the caller names blocks measured again and blocks whose rules changed; it restarts one page before the first page that holds a changed block or its predecessor, and splices the old pages once a page starts where an old one did past every change; a change of the sections' signature composes everything again (WL5) | | 5.7.2 |
| D-WL86 | `Pages`, the Word profile with sections and its addition, lives in `ember-layout`, which depends on `ember-document-formats`; every page module needs it, and neither editor gets `ember-section` (WL5) | the addition in `ember-section` | 7 |
| D-WL87 | on JavaFX a text block across an edge is mirror flows (F-WL3-3), a decorated block gets a frame per mirror (`FxMirrorFrame`); a container's measures are dropped by a commit that touches a node in it and by a change of style (WL5) | a render counter on container views, as 5.7.3 asked: the projection does not tell a container when a descendant renders again | 5.7.3, 5.7.5 |
| D-WL88 | `FxProjectionBackend.ownsSubtree` is true for an `FxLeafView` too: a leaf view of an element (a section break, an opaque element) shows it whole (WL5) | asking such a view for a container | 5.7.5 |
| D-WL89 | a container across pages on JavaFX is laid out once, in its first part's box; the later parts show `FxContainerMirror`, a copy of its geometry kept in step through `needsLayout`, with its text blocks split like paragraphs, so column widths, list numbers and indents are the same on every page; its break points lie between its lines or rows (WL5) | a container view per part (5.7.5), which needs widths and counters handed between the parts | 5.7.5 |
| D-WL90 | only rows marked `RepeatHeaderRow` repeat, and only leading rows (Word's `w:tblHeader`); the copies stand in a header layer, the caret never goes there, and a click there goes to the real row (WL5) | | 5.5, 5.7.5 |
| D-WL91 | the browser's page view is a projection of its own (`PageView`), not the flow view's `KeyedProjection`: it builds its elements through the profile's node views (`ViewSupport.create` and `update`, public now) and places them with Scala EE UI's runtime; a node may have several components, keyed by node and part; the seam is `ProjectedView`, which the selection port, the input, labels, tabs, decorations and the table selection take (WL5) | the flow projection with a second DOM | 5.7.4 |
| D-WL92 | a `ResizeObserver` watches every measured block: a height that changes without a commit is measured again and the pages composed again in the next frame. Firefox lays text out again once it knows its system fonts, and images load (WL5) | measuring only at commits | 5.7.3, 5.7.4 |
| D-WL93 | the key of an input method (229) over a DOM selection whose ends lie in different text nodes takes the selection out through the document, in every view; inside one text node the engine is left to it; nothing is written in `compositionstart` (WL5) | | 5.7.4, 5.12 |
| D-WL94 | in the page view a lost `compositionend` is ended by the next key that is not the input method's; the flow view keeps the contract of `native-input.spec.mjs` (WL5) | | 5.7.4 |
| D-WL95 | during a composition the page view takes commits without writing (`keepUp`) and lays the touched blocks out in the task after `compositionend` (WL5) | | 5.7.4 |
| D-WL96 | two seams on `ProjectedView`: `onOwnWrite` around a view's writes outside a commit, over which the selection port carries the selection, and `mirrorsDocument`, so that the recovery compares DOM and tree only where the view is the tree (WL5) | | 5.7.4 |
| D-WL97 | `NativeInputReader` reads a run over all its pieces: C-WL11's read-back (WL5) | | 5.7.4 |
| D-WL98 | a block the browser wrote into during a composition and the document did not change is built again; a `MutationObserver` that runs only from `compositionstart` to its end collects the targets (WL5) | | 5.7.4 |
| D-WL99 | a justified part that continues on the next page: `data-ember-justified`, a generated inline-block of full width after the text and `margin-bottom: -1lh` (WL5) | the spike's line height 0, which needs the line height on every run | 5.7.4 |
| D-WL100 | a triple click selects a text block without its mark over all its parts; a press outside every body goes to the nearest page, above its first line to its start, below its last to its end; all of it as DOM selections the port imports (WL5) | | 5.7.4 |
| D-WL101 | the page body stands in the page's flow, and the one column of a page that has one in the body's (`data-ember-in-flow`); columns side by side and under a continuous break stay placed. With every column placed, Firefox's ArrowDown from a page's last line left the text (WL5) | every column placed | 5.7.4 |
| D-WL102 | `DomPositionMap.toPoint` maps a position in the scope around the root's hosts to the document's start or end, for Firefox's select-all in the page view (WL5) | | 5.7.4 |
| D-WL103 | the page view lays its tabs itself through `DocumentTabs.lay`, public with `contentLeft`, for every part and every block it measures; the shell attaches `DocumentTabs` to the flow view only (WL5) | | 5.7.4 |
| D-WL104 | decorations need nothing of the page view: runs map over `runPieces`, nodes go by `data-ember-node`, which every part carries and a copy of a header row does not (WL5) | | 5.8, 5.7.4 |
| D-WL105 | `SelectionPort.read` takes a selection of several ranges (Firefox's cells) as the range from the first cell's start to the last cell's end, which `TableSelectionView` promotes; in the flow view too (WL5) | the first range alone | 5.5, 5.7.4 |
| D-WL106 | a drag from a cell into a cell of the same table on another page: the page view sets the range from the one to the other, as Firefox selects cells within one table element only (WL5) | | 5.5, 5.7.4 |
| D-WL107 | zoom is CSS `zoom` on the pages' root and on the measuring box's root alike, from 10 % to 500 %; rectangles are divided by it and computed borders multiplied, and every block is measured again at a new zoom, its twin kept and watched for a second (WL5) | a transform, which draws a layout made at 100 % | 5.7.4 |
| D-WL108 | print: each page box names a sheet of its size, with an `@page` rule per size; the view prints at 100 % and comes back afterwards (WL5) | printing the zoom on screen | 5.7.7 |
| D-WL109 | the view seam: `DocumentPages` and `PagedDocumentView` in `ember-document`, `FxDocumentPages` and `FxPagedView` in `ember-fx-document`; the editors' options take `pages`, which `FlowOnly` ignores; a switch keeps session, selection and history and is no edit (WL5) | the editors depending on the page modules | 5.12, 5.7.1 |
| D-WL110 | zoom only on pages, on both platforms: Word's steps on the buttons and a slider from 10 % to 500 %; the continuous view follows the window; the zoom is kept over a switch; on JavaFX a `Scale` on the content (WL5) | a zoom of the continuous view | 5.12 |
| D-WL111 | the status bar: `DocumentStatus` in `ember-actions` counts the body's words per block by its runs' identity, names the language at the caret and labels from `ActionText`; both bars count 300 ms after the last change; page n of m from the paged view (WL5) | counting the whole document at each key | 5.12 |
| D-WL112 | the Layout group reaches the editors as an `EditorAddition` of the cross module `ember-page-actions`; the application hands `pages` and `additions`, and an addition that needs pages is left out without them (WL5) | the page view's seam carrying the groups; the page modules depending on the actions | 5.12, 7 |
| D-WL113 | the Layout group and the Page Setup dialog as Word's: margins, size, columns, orientation, breaks; a list shows what every touched section shares; the dialog changes only what the user changed, unless it applies to the whole document; turning the page keeps the margins (to compare with Word); less than a centimetre for the text is refused; each change is one step of the history (WL5) | | 5.12 |
| D-WL114 | a ruler above the pages only, lined up with the caret's page and scaled with the zoom; a headless model in `ember-actions` drawn by `DocumentRuler` and `FxDocumentRuler`; markers move as Word's, a drop snaps to a quarter centimetre (an eighth of an inch), Alt drops anywhere, a click adds a left stop, a stop dragged off goes; one step of the history per drop; keyboard users have the Paragraph dialog (WL5) | a ruler on the continuous view | 5.12 |
| D-WL115 | a drift the `ResizeObserver` sees on a rendered page sends a sweep, in idle time, through every block measured before it that no observer sees: whole on a skipped page, or divided without a twin. Each is measured in the measuring box and compared with what the pages were composed from, its height and where its lines begin; those that differ are measured again and keep their twins, watched, for a second; a drift seen while a sweep runs asks for one more; nothing is swept without a drift (F-WL5P-1, F-WL5P-5, WL5) | measuring every page at load; leaving skipped pages until they are scrolled to | 5.7.3, 5.7.9 |
| D-WL116 | `DocumentEditor.onChange` and `FxDocumentEditor.onChange` tell their listeners 300 ms after the last change; `flushChanges()` tells them at once and `dispose` flushes, since encoding 300 pages as JSON took most of a frame (WL5) | telling at every change | 5.12, 5.7.9 |
| D-WL117 | the timing runs keep one efficiency core busy while they last (`EMBER_TIMING_AWAKE`), as under a balanced power plan a processor that saves power between keys makes Firefox take twice as long for the same key (F-WL5P-4, WL5) | judging the power plan's saving | 5.7.9 |
| D-WL118 | WebKit is judged by the key's task alone: its frame clock ticks every 30 ms under automation (appendix F), so a key and its frame always cost 40 ms there; the frame is recorded (WL5) | failing WebKit on its clock | 5.7.9 |
| D-WL119 | the sections are derived: `SectionIndex`, a field of `SectionExtension`, keeps them through a commit that touches no child of the root that is or was a marker, nor the first section; `Sections.of` caches by document, `containing` looks a block up in a map kept per sections (WL5) | reading the sections from the document at every commit | 5.2.3, 5.7.9 |
| D-WL120 | `LayoutInputs`, one per view, reads only the touched blocks again when the context, the root's children and the markers are the same, and an input made so shares order, positions and signature with the input before; the composer finds its restart page by halving (`PageLayout.partsOf`) (WL5) | `LayoutInput.of` over the whole document at every commit | 5.7.2, 5.7.9 |
| D-WL121 | after a commit the browser's page view visits only the touched blocks, sweeps only the keys that went, leaves a block standing that stood whole and untouched on the same frame, and keeps the places of section breaks per sections (WL5) | realizing and placing every block of every touched page | 5.7.4, 5.7.9 |
| D-WL122 | what the editor's listeners read is kept per state: the runs and blocks of the actions per session state, the style gallery per format context, a style sheet while its nodes are the same; the toolbar reads a choice's state once per refresh; buttons, the status bar and tab stops write only what changed; the flow view's tabs are laid out in the children of the root a commit changed (WL5) | reading the whole document in each listener at each key | 5.7.9, 5.12 |
| D-WL123 | both demos show the Word editor: `ember-fx-demo` opens on a tab with `FxDocumentEditor` and pages beside the Markdown form, `ember-demo` has a page "Word-Dokument" (`#word`) with `DocumentEditor` and pages, mounted in the browser after hydration; one German sample document (`ember-demo/shared`, `WordSample`) is compiled into both; spelling is the browser's own, on JavaFX a checker of the sample's two typos (the demos ship no dictionary); the demos stay outside the bundle budgets (WL5, Patrick's wish via the coordinator) | the Word editor in the test harness only | 5.12 |
| D-WL124 | the JavaFX timing judges the key's work: the handler of its event, what it left in the event queue and the layout of the pulse that shows it; the wait for the toolkit's next pulse, which runs on its own clock and locked to a phase made the same build measure 11 or 19.5 ms, is recorded as the total and not judged, as the browsers count the key's task and its frame's rendering (F-WL5P-6, WL5) | judging the time to the end of the pulse | 5.7.9 |
| D-WL125 | the browser suite skips no test, as the CI's evidence summary refuses a run with a skipped one: a test whose engine or driver cannot do a step checks there what it can. Where the driver counts no second or third press (Playwright's Firefox over WebDriver BiDi) the test sends the press the engine sends for a third click, or selects the word a double click selects; where print media is not emulated it reads the print rules and the named sheets from the style sheets; every engine prints from a zoom at 100 % and comes back, and Chromium alone makes the PDF. A test only Chromium can run at all (its own input method, driven through the DevTools protocol, as S-WL2 drove it) carries the tag `@chromium`, and the projects of Firefox and WebKit leave it out by `grepInvert` (F-WL5P-7, WL5) | skipping in those engines; a project per engine for engine-only tests; a file per engine | 5.7.7, 5.7.9 |
| D-WL126 | a twin of a divided block that the view changed is laid out from nothing before its lines are read: its column leaves the layout and comes back. Firefox keeps a line's old break when text is added at the end of a run that another run follows, so a letter typed before a word at a page edge stayed on the page above, where a fresh layout puts it with its word on the next (F-WL5P-8, WL5) | reading the twin as the engine left it; a Firefox-only path | 5.7.3 |
| D-WL127 | a page is paper: white, with black ink and a light colour scheme of its own in `ember-page`'s rules, whatever the host's theme; the host chooses the desk around the pages (`PageOptions.desk`). In the demo's dark theme the sheets took the host's light ink and their text was nearly white on white (WL5, the demo's Word page) | the host's ink on the page; a dark sheet in a dark theme, which Word does not do | 5.7.4 |
| D-WL128 | the pages the DOM selection stands on at an input method's key (229) are kept rendered (`content-visibility: visible`) until the composition has ended and its blocks are laid out, and are given back a frame later, or a frame after a key that is not the input method's when no composition began. Chromium lost a composition over a selection on pages off screen: once the document had made the selection a caret (D-WL93), the page was no longer relevant to the engine, and the input method wrote into a block near the view and left a stray character behind (the open case of F-WL2-9, closed in WL5) | patching only text and moving no element until the composition ends, which cannot express the document's removal over two parts; scrolling the selection into view at the key, which comes too late for the engine | 5.7.4 |
| D-WL129 | a composition whose end left a structure that the import could not read, and that the repair or the view built again from the document, leaves the controller ready: at once where the repair mended it, or after the view's own write that made the view sound. The composed text the import could not read is not in the document, and the outcome said so. Outside a composition an unreadable structure still waits for `resume()` (`native-input.spec.mjs`). Without the input method's key, Chromium joined the two parts of a paragraph over a page edge, and the editor stayed deaf to every later key (F-WL5P-10, WL5) | staying in recovery until the host resumes, which no host of the document editor does | 5.7.4, 15.4 |
| D-WL130 | a construct of a file that Ember does not map is a node of the Word profile where it stands: `ForeignBlockNode` and `ForeignInlineNode` hold its XML, shown hidden, as a box with a label, or as a picture; the HTML, JSON and JavaFX views know them (DX1) | inert XML in a mark or a property only; dropping and reporting it | 5.10 |
| D-WL131 | a paragraph style whose `w:name` is "heading N" gets the key `HeadingN` where that key is free, and the references to it are renamed with it, so that its paragraphs are headings; German Word keys it `berschrift1` (DX1) | keeping the file's key and recognising headings by name | appendix B |
| D-WL132 | the merge rule of the export: a mapped element is written back as the file had it while the values it owns are unchanged; otherwise it is written from the values, keeping the attributes it does not own; children Ember does not know are always kept; the output follows the order of `CT_RPr` and `CT_PPr` (DX1) | writing every property from the model; keeping only the original | 5.10 |
| D-WL133 | settings, the font table and the theme are preserved parts in DX1, the settings without `w:rsids`; `MetadataNode` maps title, subject, creator, keywords, description, category, status, company and manager and keeps the other properties where they are; a new document gets a settings part with Word's tab stop and the compatibility of Word 2013 and later (DX1) | a `SettingsNode` at once; a new document without settings, which Word opens in compatibility mode | appendix B |
| D-WL134 | bookmarks, comment ranges, `w:fldChar` and `w:instrText` are hidden inline atoms where they stand; markers between blocks move into the next paragraph, trailing ones into the last (DX1) | markers as block nodes; dropping them until DX3 and DX4 | appendix B |
| D-WL135 | the corpus round trip and the schema check are programs in the JVM test sources (`CorpusRun`, `SchemaCheck`), run over folders outside the repository; they print counts and kinds only, and a file's name only where asked for a public corpus. The corpus and the schemas are downloads that stay out of the repository (Q-WL11), and a test that passes for want of its input proves nothing (D-WL125) | tests that cancel without their folders; the schemas in the repository | 5.10 |
| D-WL136 | what one export changes is not content, and the test says so: the model after one export equals the model before, the carriers equal from the second export on (F-DX1-2). Whitespace between elements, the order of declarations, a property element Ember models written as Ember writes it, a second element of one kind in run or paragraph properties, an empty run between two texts of the same marks, and values that are none (no highlight, the baseline, a line of "at least nothing") are no content (F-DX1-4) | equal carriers after the first export, which would mean writing parts and properties byte for byte | 5.10 |
| D-WL137 | the text of a `w:sym` is its character in a family of the symbol's font for Latin text and the run's own East Asian and complex-script fonts; the run's extras keep only what that family does not say (F-DX1-4) | a symbol as a foreign atom, which search, spelling and copy do not see | appendix B |
| D-WL138 | a link inside a revision (`w:ins`, `w:moveTo`) is written as the `HYPERLINK` field Word writes there, as a revision holds runs and no `w:hyperlink` (F-DX1-5) | the revision split around a `w:hyperlink`, which gives two revisions one `w:id` | appendix B |
| D-WL139 | a `w:tbl` is a `TableNode` when its rows lay out on one grid; content controls and custom XML around rows and cells are wrappers, markers between rows and cells move into the next cell, trailing ones into the last. A table that does not lay out (an element between rows that is none of these, no row, no cell, more than 1,024 columns or 1,000,000 cells) stays where it stands as a foreign block, and the loss report says why; so does a table where WordprocessingML allows none, such as inside a run (DX2) | tables preserved until a later step; Word's 63 columns as the limit, which would refuse tables other programs write | 5.5, appendix B |
| D-WL140 | the grid is the file's: `w:gridSpan` is `ColumnSpan`, `w:vMerge` is `RowSpan` on the first cell; a continued cell is `Covered` and keeps its own properties and content, which Word keeps too; a cell inside a span is `Covered` and empty; columns a row leaves out (`w:gridBefore`, `w:gridAfter`, a short row) are fill cells, empty and marked in the table carrier, written back as columns left out while they stay empty. A continued cell with no cell above it, or with another span, begins a cell of its own and is reported. The older `w:hMerge` is kept and reported, its cells side by side (DX2) | dropping the content of continued cells; rows of unequal length; filling short rows with cells Word never had | 5.5 |
| D-WL141 | what the table, row and cell properties map: the table's style, width, alignment, indent, borders, cell margins, layout and look (`w:tblLook` in both its forms, the attributes and the older hexadecimal `w:val`, and written in both); a row's height (no `w:hRule` is "at least"), "may not break" and "repeat as header row"; a cell's borders, shading, margins and vertical alignment. Sides Word has that Ember has not (`w:insideH`, `w:insideV`, the diagonals) stay in the element. A cell's margins are whole: a side the file leaves out comes from the table's, or from Word's 0 and 108 twips. Everything else of `w:tblPr`, `w:trPr`, `w:tcPr`, `w:tblPrEx` and the attributes stays in a carrier, `DocxTableExtras`, on the table, the row and the cell; the export writes them in the order of `CT_TblPr`, `CT_TrPr` and `CT_TcPr` by the merge rule of D-WL132, and `w:tblPr`, which `CT_Tbl` requires, as `<w:tblPr/>` when it is empty. A floating table (`w:tblpPr`) stands in the flow, its position kept and reported (DX2) | a carrier per property; floating tables as foreign blocks | 5.5, appendix B |
| D-WL142 | white space and text inside a property element (`w:pPr`, `w:rPr`, `w:tblPr`, `w:tcPr` and the others) are no content: the carriers keep elements only, so that a carrier is the same after one export (F-DX2-1) | keeping text in the carriers, which the export cannot write where it was | 5.10 |
| D-WL143 | the export of a table Ember made or changed: column widths from `ColumnWidths`, else the file's grid as the file had it (a missing grid stays missing, as `<w:tblGrid/>`), else equal shares of the table's fixed width or of the text of a Letter page with Word's margins, 9,360 twips; Ember's header row is Word's "repeat as header row" on the first row; a column's alignment is the alignment of its paragraphs that name none; a cell ends with a paragraph, which the import adds after a table at the end of a cell as Word shows it and the export writes (F-DX2-2, F-DX2-3). A table made in Ember therefore has `ColumnWidths`, a first row that repeats and aligned paragraphs after one round trip, not `header` and `alignments` (DX2) | `w:gridCol` without widths, which Word may draw as columns of no width; mapping Word's header row to `header`, which draws it as a header in Ember where Word does not | 5.5 |
| D-WL144 | a table style is a `StyleNode` of kind table: its `w:pPr`, `w:rPr`, `w:tblPr`, `w:trPr` and `w:tcPr` are the five sets of its format, `w:tblStyleRowBandSize` and `w:tblStyleColBandSize` its bands; each `w:tblStylePr` of a type Ember knows is a region with the same five sets, the first of a type (a second is no content, D-WL136), its cells filling a side of their margins from the style's. A `w:tblStylePr` of the type `wholeTable`, which is the style's own format in Ember, and one of a type the schema does not name are kept as they stand and reported. The export writes the regions into the elements the file had, leaves out a region the style no longer has, and adds a new one in the order of `ST_TblStyleOverrideType`; numbering styles stay preserved until the numbering step (DX2) | `wholeTable` laid over the style's format, which the export could not give back; regions preserved as XML until the resolver needs them | 5.3.5, 5.5 |
| D-WL145 | the numbering definitions of a DOCX: each abstract definition (`w:abstractNum`) that has levels and does not lead to another through `w:numStyleLink` is a `NumberingDefinitionNode` keyed by its id; an instance (`w:num`) that overrides a level with a `w:lvl` is a definition of its own, keyed `n` and its id, its other levels its abstract definition's; an instance that overrides start values only (`w:startOverride`) is its abstract definition, and the first paragraph that names it at such a level carries `NumberingRestart`. A `w:numStyleLink` leads to the abstract definition whose `w:styleLink` names the same style. A level without `w:start` starts at 0 (17.9.25), without `w:suff` ends in a tab, without `w:lvlRestart` restarts after the level above, with 0 never. Number formats Ember does not count (ordinal, words, other scripts), picture bullets, `w:legacy`, a label not aligned at the start and alternative content in a level stay in the file and are reported; Ember counts such a label in decimals | every instance a definition (6,449 in the corpus for 5,247 abstract ones, and Ember's list commands would see copies); start overrides as definitions of their own | 5.4 |
| D-WL146 | a paragraph's `w:numPr` is `Numbering(definition, level)`, with `w:numId` 0 `Unnumbered`. Which instance a paragraph names is chosen the same way by the import and the export: the one the definition's paragraphs name at that point, the last that restarted it, otherwise its first plain instance. The carrier keeps a `w:numPr` only where the paragraph names another instance or writes it in another form, such as without `w:ilvl` for the first level, as Word does (F-DX2-4); the export writes the carrier's element where it says the same | the instance in the model, which hands Word's indirection to the editor; every `w:numPr` in a carrier, which nearly every numbered paragraph would have | 5.4 |
| D-WL147 | the numbering part is kept whole and the export merges into it as into the style part (D-WL132): a definition is written into the `w:abstractNum` or `w:num` it came from, a definition Ember made gets the first free abstract id (its own key where that is a free number) and an instance. The import adds the default template's definitions (bullets, numbers, outline, headings) where the file has none of their keys, so that Ember's list commands find them; the export leaves out such a definition where nothing names it and it is still the template's | a numbering part written from the model alone, which loses what Ember does not map; template definitions in every exported file | 5.4 |
| D-WL148 | a paragraph style's `w:numPr` numbers the style: the level is the one of the definition that names the style (`w:pStyle` in a `w:lvl`), otherwise `w:ilvl`, otherwise 0 (NUM-10, F-WL5-14); the export leaves `w:ilvl` out where a level names the style. Numbering on a style of another type is reported and not written. A paragraph that its style numbers counts on export as in `NumberingIndex` | the written `w:ilvl` taken as the level, which Word ignores where a level names the style | 5.3, 5.4 |
| D-WL149 | Ember's lists are written as Word's numbered paragraphs: the list's definition, otherwise the template's for its kind; the level is the nesting depth, at most 8; the first labelled paragraph of a list restarts at the list's start through a new instance with `w:startOverride`, unless the list continues the one before or Word would count to the same value. The blocks after the first of an item are not numbered and are indented to the level's text; a block in a list that its style would number is written `Unnumbered` | a definition per list; a restart on every list, which gives every list an instance | 5.4 |
| D-WL150 | an alternative content (`mc:AlternateContent`) among properties stands where the element it offers stands, the first of its choices and its fallback (Part 3, 10.2), when the export sorts the properties (F-DX2-5) | its own place at the end, which the schema refuses | 5.10 |
| D-WL151 | numbered paragraphs become lists where they nest cleanly: a run of sibling paragraphs (no heading) in the body or a table cell, each with a numbering of its own of one definition at a level it has, beginning at the first level and going at most one level deeper from one paragraph to the next, with a restart only on a list's first paragraph. A list starts where its first paragraph restarts, otherwise at its level's start where the counter was not used yet; else it continues (`ListNumbering(definition, continues = true)`), and so does a list whose level starts below 1. The top list names the definition, a nested list only where it continues; the kind follows the level's format, bullets unordered. A run stays numbered paragraphs unless `NumberingIndex` gives every block the label it had: levels that skip, numbered headings, paragraphs their style numbers, and runs whose labels would change. The export writes a list's restart through the instance its first paragraph named, also where Word would count to the same value, so that the carriers stay the same (DX2) | lists only where nothing continues a count, as 5.4 had drafted, which leaves interrupted lists as paragraphs Ember's list commands do not reach; no lists from DOCX | 5.4 |
| D-WL152 | two ordered lists side by side that name one definition and start again are two lists, as Word's restarted lists come in from a DOCX: neighbouring lists of one kind and format join only where the right one starts where the left one ends, so that no label changes. The numbering commands put a paragraph numbered right after such a list into it, as Word goes on with the list (DX2, F-DX2-7) | joining every such pair, which counted a restarted list on after its first edit | 5.4 |
| D-WL153 | a picture in the line (`wp:inline` with a `pic:pic`) whose blip embeds a part of a type both engines show (PNG, JPEG, GIF, BMP) is an `ImageNode`: its source the part's reference in the `DocxMediaStore`, its alternative text `wp:docPr/@descr`, its title `@title`, its size the `wp:extent` in pixels at 9,525 EMU each. The run's properties are its marks; the `w:drawing` is its carrier `DocxDrawing`, with crop, rotation, effects and borders. EMF, WMF and TIFF, a picture linked and not embedded and a part that is missing stay foreign objects labelled "Picture" (DX2) | every picture an `ImageNode`, which shows a broken image in both engines for 17 of the corpus's pictures; the size as a `Length` in the format, which no view reads yet | 5.6 |
| D-WL154 | a floating picture (`wp:anchor`) is the same `ImageNode`, in the line where its anchor stands; its position, wrapping and place behind or before the text stay in the carrier and are written back, and the loss report names `wp:anchor`. Floating objects come with WL9 (DX2); since WL9 a picture in the body floats where the profile has pages (D-WL223) | a foreign object until WL9, which keeps 77 pictures of the corpus out of reach of the picture commands | 5.6 |
| D-WL155 | the export writes a picture into its carrier: the blip names the file's own relationship while that names the part of the picture's source, else a relationship to another part of the same source, else a new part `/word/media/ember-imageN.<type>` with the store's bytes, whose type their signature says. It writes the size only where the pixels changed, in EMU (the file's EMU stay otherwise, so that a size does not drift), a missing side at the drawing's ratio; the text and the title only where they changed; and a new source drops the blip's extensions that name parts of the old picture (`asvg:svgBlip`). A picture without a carrier gets a drawing in the line of its own, at the size it gives or its bytes say. A source the store has no bytes of in one of the four types is left out and reported (DX2) | a new drawing for every picture, which loses crop, rotation, effects and anchors; failing the export for one picture | 5.10 |
| D-WL156 | every drawing of the main part has an id of its own (`wp:docPr/@id`, which the standard wants unique in the document): the import gives a repeated or missing id the next number past the part's highest, the export does the same for a picture copied in Ember and a new one (DX2, F-DX2-9) | keeping the file's repeats, which every copy would multiply | 5.10 |
| D-WL157 | an alternative content (`mc:AlternateContent`) in the text is one foreign object, written back whole. It is named after what its first choice is (a shape, a group, a canvas, a chart) and shown by the branch a reader takes: the first choice whose required namespaces Ember understands, otherwise the fallback, with that branch's picture where it has one of a type Ember shows. No choice in the corpus is one Ember maps (DX2) | mapping the branch it takes, which loses the others on the first edit | 5.10 |
| D-WL158 | a foreign object shows the picture its file has for it: a VML picture (`w:pict`) or an embedded object (`w:object`) its `v:imagedata`, at the width and height of its shape's style, a drawing its blip; otherwise it is a box with its name: Picture, Chart, Diagram, Shape, Text box, Group, Canvas, Drawing, Object, Equation (DX2) | a box for every object, as DX1 had | 5.6 |
| D-WL159 | ArrowDown on the lowest line of a column of the page view goes to the top line of the next column that holds text, ArrowUp on the highest line to the lowest line of the one before, at the caret's distance from its column's left edge, Shift extending the selection: the view takes that step itself, in every engine. Within a column the step stays the engine's, and so does a step from a caret at the end of a wrapped line, where only the engine knows which line it shows; the view's own step never leaves the caret there. Firefox on the CI's Linux went a page too far from a page's last line (F-WL5P-11), and the engines step between columns side by side each in their own way (D-WL101) (WL5) | leaving every step to the engine | 5.7.4 |
| D-WL160 | the resolver's default answers `BandStart` and `StyleNumbering` the other way, as LibreOffice does (appendix R): the bands are counted from the row or column after a first row or column that has a format of its own, and the level of a numbered paragraph style lies directly under that style, over the styles it is based on. LibreOffice takes the other reading at every point of H.2 it decides, Microsoft's at the four where Microsoft has written down what Word does, and Word's own previews of its banded table styles start the bands below the header row. `TableInheritance` stays literal, which LibreOffice cannot decide (F-LO-3). To be confirmed in Word (after the check in LibreOffice) | the literal reading at both, as D-WL28 had it | 5.3.5, H.2, R.4 |
| D-WL161 | a header or footer is a story, `HeaderFooterNode(id, role, variant, children)` of `ember-section`, a child of its section's node (the head's `FirstSectionNode`, the body's `SectionNode`), at most one per role and variant, holding blocks only. The section owns it: deleting a section break deletes its headers and footers, and undo brings them back (WL6) | a head part per header, named by the sections as DOCX's relationships do, which deleting a break would leave behind | 5.2.3 |
| D-WL162 | different odd and even pages are the document's, as Word's `w:evenAndOddHeaders` is: the property `OddEvenPages` on the first section's setup only; a section node refuses it elsewhere, and a change of the page setup leaves it out (WL6) | a property of every section, which Word does not have; a settings node in the head for one flag | 5.2.3 |
| D-WL163 | the story a page shows: `First` on the first page of a section with a title page, `Even` where odd and even pages are on and the page's number is even (the parity the composer uses for odd and even section starts), `Default` otherwise. A section without that variant shows the nearest earlier section's (Word's Link to Previous), else none. A blank page that an odd or even start adds shows its headers too, as Word does (WL6) | a blank page without headers | 5.7.6 |
| D-WL164 | a header taller than its margin moves the body down: the body's top is the larger of the top margin and the header's distance plus its height, the bottom alike with the footer. The composer puts the page's own body into `Page.geometry`, so no type gains a field (WL6) | the header over the body, as a fixed margin would leave it; a new field of `Page`, which TASTy-MiMa would refuse in 3.x | 5.7.6 |
| D-WL165 | a note is `NoteNode(id, kind, children, marks)` of the new module `ember-note`: an opaque inline element in the text, its story its children. Footnotes are numbered 1, 2, 3 and endnotes i, ii, iii in the order of their references in the body, by a derived `NoteIndex` that is never stored. A note stands only in the text of the body, tables included, not in a note, header or footer (WL6) | stored numbers, which every edit before a reference would have to change; notes in the head, linked by id as DOCX's are | 5.2.4 |
| D-WL166 | a footnote stands at the foot of the column whose line holds its reference, below a gap (`NoteArea.Gap`, 12 px, the separator in its middle); its blocks are fragments of that column after the body's, so no layout type is new. A line whose notes do not fit goes on to the next column with them, unless the column holds nothing else, where the notes are divided and their rest stands first in the next column's area. Endnotes follow the last block of the last section (WL6) | one note area per page, which a section of several columns does not have in Word; types of their own for note areas | 5.7.6 |
| D-WL167 | a field is `FieldNode(id, kind, marks, cached)` of the new module `ember-field`, an inline atom; its kinds are the page number, the number of pages, the pages of a section, a date with Word's pattern, a document property, a running title (STYLEREF), a sequence, a cross-reference (text, number, page, above or below), a merge field and a raw field kept as it came. Its value comes from the pure `FieldValues` with a `FieldContext`; page fields take theirs from the layout in the page view and show `cached`, or `#`, in the continuous view; only an export writes `cached` (WL6) | Word's field codes as runs between begin, separator and end, which every command would have to step over | 5.6 |
| D-WL168 | a table of contents is `TocNode(id, spec, marks)`, a block atom of `ember-field` whose entries are derived from the headings and outline levels (1 to 3 unless the spec says otherwise), their numbers and their pages; the views draw them, and the composer lays it out as one block (WL6) | the entries as paragraphs stored in the document, which go stale until updated by hand as in Word | 5.6 |
| D-WL169 | a caption is a paragraph in the style Caption with its label ("Figure ") and a `Sequence` field of that label; a cross-reference is a field that points to a heading, a caption or a note (WL6) | a caption node, which DOCX does not have | 5.6 |
| D-WL170 | an opaque element's view may own its subtree in the browser as JavaFX's leaf views do (`OpaqueElement`): a section break's line in the continuous view and a note's reference are such views. The HTML export writes an opaque element's shape without its subtree: no header or footer with its section break, a note's number without its text (WL6) | projecting a note's text into the line of its reference | 5.7.4 |
| D-WL171 | a header or footer is mounted once in a page view and stands live on one page: the page it stood on, else the first page that shows it. The other pages show copies, built by the same views, that cannot be edited. A double click on a copy makes the story live on that page; while the selection is in the story, one press on a copy does; while it is outside, headers and footers are drawn faint (WL6) | one editable copy per page kept in step, which the input of 5.7.4 would have to know; editing on the first page only | 5.7.6 |
| D-WL172 | the page fields of a copy show the values of the copy's page, those of the live story the values of its own page; after each composition the views refresh the blocks whose page fields or table-of-contents entries changed, at most three times per commit, since a number with more digits can move a page (WL6) | composing again until nothing changes, which a document can keep from ending | 5.7.6 |
| D-WL173 | the continuous view lists the notes after the body, below a short line, and they are edited there. Both editors call the seam of the page modules for it (`DocumentPages.attachFlow`, `FxDocumentPages.attachFlow`, concrete and empty by default) (WL6) | no notes in the continuous view; a pane of notes as Word's draft view has | 5.7.1 |
| D-WL174 | Word's Header & Footer group (Header, Footer, Page Number, Date & Time), its tools (Different First Page, Different Odd & Even Pages, Link to Previous, Remove, Close) and the References group (Table of Contents, Insert Footnote, Insert Endnote, Next Footnote, Convert, Insert Caption, Cross-reference) are additions of `ember-page-actions`, which depends on `ember-note` and `ember-field` for them. The tools are a group of their own, enabled while the selection is in a header or footer, and act on the section the header was opened for; Close goes back to where the caret was in the body. Labels in English and German (`StoryText`) (WL6). **Answered by the ribbon** (XT-RB5): the contextual tab Header & Footer, shown while a header or footer is edited, with its ways out ([RIBBON-PLAN.md](RIBBON-PLAN.md), 6.2, D-RB38, D-RB48) | a module per group; a contextual tab, which the toolbar does not have | 5.12 |
| D-WL175 | a field or a note goes in at a caret between two inline atoms (`Point.Children`), as after a page number in "Page X of Y"; and the browser's toolbar writes the session's selection into the page after a button command that kept the focus, so that a command that moves the caret into another story leaves it there (WL6) | refusing the caret there; the selection the click left in the page | 5.12 |
| D-WL176 | a section whose columns have a separator gets a line of 1 px in the middle of each gap between its columns, as tall as the region: in the browser the `::before` of the column (`data-ember-column-line`, its place in custom properties), on JavaFX a region of the page's chrome (`ember-fx-column-line`) (WL6) | a border of the column, which takes width from the text; a line as tall as the page's body | 5.7.6 |
| D-WL177 | the browser's page view sets a probe for each font of its first layout in the measuring box, a line of the document's text in that font, watched by the observer of the blocks; a probe that changes width counts as a drift and sends a sweep (F-WL5P-15) | the events of `document.fonts`, which name the fonts a page loads, not a system font the engine lays out again when it arrives; measuring everything again after a timer | 5.7.4 |
| D-WL178 | copies of a header or footer and the repeated header rows of a table's later parts are hidden from assistive technology (`aria-hidden`); on JavaFX the chrome of a page reports its live areas only (5.12) | reading every header once per page | 5.12 |
| D-WL179 | a format keeps what it says of a section beside the page vocabulary as a `SectionCarrier`, a seam of `ember-section` that the setup's check lets pass and the composer, the views and the commands pass by: DOCX's is `DocxSectionExtras`, the `w:sectPr` with what Ember does not map, the references of the headers and footers among it (DX3) | a field of `PageSetup`; the rest in the head beside the first section | 5.10 |
| D-WL180 | Word ends a section with its properties, Ember begins one with them: the first `w:sectPr` is the head's `FirstSectionNode`, each later one the setup of the `SectionNode` after the paragraph that held the one before, a missing last one Word's page. A section's setup is its `w:sectPr` and, where that leaves out an element the section before has otherwise, Word's default, since Ember inherits and Word does not; an element Ember cannot read is no gap and stays in the carrier. Different odd and even pages are `OddEvenPages` from the settings; a new document gets A4 with Normal margins (F-LO-1) (DX3) | inheriting what Word leaves out; mapping the body's last section alone | appendix B |
| D-WL181 | a header or footer is a story read with its part's own relationships; the part stays as a shell, its root without children, into which the export writes the story under its relationship. A story another section changed while they shared a part gets a part of its own, one made in Ember a new part; a section names each role and variant once, and a second reference to one that has its story is reported and not kept (DX3) | a part per story on every export; keeping every reference | appendix B |
| D-WL182 | the export writes the body, then the stories of the sections in their order, and the import reads them in that order: the body, the first section's stories, the others. Numbering counts in it, so a list of the body counts as it did when read; with the stories first, a numbered paragraph in a header made the body's first list start again in a file LibreOffice wrote (DX3) | the stories first, in the order of their parts | 5.10 |
| D-WL183 | a field Ember computes (PAGE, NUMPAGES, SECTIONPAGES, DATE and TIME with a picture, DOCPROPERTY and the property fields, STYLEREF, SEQ, MERGEFIELD) is a `FieldNode` of its kind where its result is text of one formatting and nothing is nested in it, another plain field a raw `FieldNode` with its instruction and result; a nested field, a form field, a result that is more than text, links, indexes and embedded objects stay as Word wrote them. The field carries its code (`DocxFieldCode`), written back while the field is the kind it was read as; one made or changed in Ember gets a code of the export's own, and `w:dirty` where it has no result to write (DX3) | every field a raw one; a code of the export's own for every field | appendix B |
| D-WL184 | REF and PAGEREF to a bookmark around a whole block, or around a caption's label and number, are cross-references to that block, others raw fields. Bookmarks stay hidden atoms where they stand; a reference or a table of contents made in Ember gets a `_Ref` or `_Toc` bookmark of its own around its target's text, numbered after every bookmark id of the file, an end's too (DX3) | bookmarks as anchor nodes of the model | appendix B |
| D-WL185 | a `_Toc` bookmark that nothing but the entries of a mapped table of contents names, in any part, is the table's: the import leaves it, and the export makes one anew on each heading the table lists, beside one the file keeps; a line that loses one has its fields read again. Kept, a table without links gained bookmarks on its first export, and a bookmark the export took over was left out the next time (DX3) | keeping every bookmark; taking a heading's `_Toc` bookmark over | appendix B |
| D-WL186 | a `TOC` field that begins its first paragraph and ends its last is one `TocNode`, its levels, page numbers and links from `\o`, `\n` and `\h`; one with another switch than those and `\z`, `\u`, `\w`, `\x`, such as a table of figures, stays as Word wrote it, and the title above it stays a paragraph. The export writes Word's form: an entry paragraph in the `TOC n` style of its level, its text linked to its heading's bookmark with a `PAGEREF`, the field marked for Word to update where Ember knows no pages. A content control around the table, as Word's gallery writes, is left out and reported (DX3) | the entries as paragraphs with raw fields | appendix B |
| D-WL187 | Word's outline level 9, body text, is `OutlineLevel.BodyText` under the outline level's id: a style based on a heading that says it is body text, as Word's "TOC Heading" does, lists in no table of contents (DX3) | leaving level 9 to the carrier, which made the title of the table an entry | 5.3.2 |
| D-WL188 | a footnote or endnote reference in the body's text is a `NoteNode` whose story is the note's blocks, read with its part's own relationships; the mark that begins the note's text is left out where it has the reference's formatting and written again on export. Separators and notes nothing refers to stay in the part's shell, Ember's notes follow them under ids after theirs, or go into a new part with Word's separators. A note made in Ember gets the sheet's "footnote reference" or "endnote reference" style, else a raise; a reference of a file with neither keeps an empty run of its own, so that it is not taken for one made in Ember (DX3) | a part written anew on every export; separators as notes of the model | appendix B |
| D-WL189 | what TASTy-MiMa reports of package-private members of `ember-docx` (`private[docx]`: the reader and writer of the body) does not hold a minor release of 3.x back, since no application can name them; the evidence and MIGRATION-3.1 list them, as MIGRATION-3.0 did its own (DX3) | overloads that keep the old signatures of internal classes | 6.2 |
| D-WL190 | a command interceptor in the core (C-WL17): `EditorSession.intercept` puts a step around the handlers of every command, the outermost first; a step passes the command on, hands the rest of the chain another payload (`handOn`) or takes it. The review is one such step: a tracked edit is the standard path with something before and after it, which a handler that can only take or pass cannot express (WL8) | handlers above the standard ones that rebuild each command (5.9 as drafted) | 5.9, 6.1 |
| D-WL191 | an addition marks up nodes it does not own through refinements of the HTML support (C-WL18), applied in order to the shape a description gave: the review wraps inserted text in `<ins>` and deleted text in `<del>`. The editor's semantic views apply them as the export does, so the browser's editor draws the same tags (WL8) | each node's semantics knowing the review's marks | 5.9, 6.1 |
| D-WL192 | a change is `Change(id, author, at)` (the core's `Revision` is the session's counter); its pieces share the id. Whether tracking is on is a head part, `TrackChangesNode`, so it travels with the document and switching it is one step of the history (WL8) | a session option, lost on save | 5.9 |
| D-WL193 | the interceptor tracks typing, Enter, Backspace and Delete, a selection's deletion and the paste each in their own way and every other editing command by the difference between the document's original view before and after it; moves, column operations, merging and splitting cells, list toggles and indents, code blocks and quotes cannot be tracked and follow the policy of D-WL198; rows inserted or deleted are flagged; undo and redo are not tracked; the text of comments never is (WL8) | a tracked twin of every command | 5.9 |
| D-WL194 | a thread whose last anchor went is dropped with the edit that took it, by the interceptor; undo brings both back (WL8) | a late transform, whose edit History would keep as a step of its own | 5.9 |
| D-WL195 | accepting and rejecting go in three passes over the target from the end: text, units and rows; the blocks' formatting; the paragraph marks. Accepting a deleted paragraph mark or rejecting an inserted one joins the block with the next as Backspace would: the first keeps its format and takes the mark of the block it absorbs. A range's whole run that goes is taken away, not left empty with its change (WL8) | resolving piece by piece in document order, which a join under a later piece breaks | 5.9 |
| D-WL196 | the safety net: with tracking on, a user's commit that changes the original view of the window it touched without a record is refused (strict) or let through and reported (lenient). Imports, `documentReplaced`, other origins and the review's own resolving are exempt; headers, footers, section setup and the head are not guarded (WL8) | guarding the whole document on every commit | 5.9 |
| D-WL197 | a comment's text is a story of one paragraph per line; at a caret a new comment takes the character after it, or before it at a block's end (WL8) | a comment on an empty range, which DOCX cannot anchor | 5.9 |
| D-WL198 | an edit tracking cannot record is refused under the strict policy, the default, so that what the review shows is all that changed; under the lenient policy it is made without a record and the application hears of it (`ReviewSettings.untracked`) (WL8) | lenient as the default | 5.9 |
| D-WL199 | a tracked paste inserts the final view of what was copied, as one change: the source's changes accepted in a throwaway session, then the fragment split into the run or between the blocks as the untracked paste would merge it, every node it brings marked inserted. A paste of nothing leaves the selection as it was (WL8) | pasting the source's own changes, which would keep other authors' records under the paster's change | 5.9 |
| D-WL200 | the displays for review are a view option of each editor, not document state: on JavaFX a hidden run is a segment of length 0 in its text block, so caret motion and hit testing need no change; in the browser the surface names the display (`data-ember-review-display`), the review's stylesheet hides `<del>` or `<ins>`, and a caret the model keeps in hidden text is written beside it (`SelectionPort.present`). Hidden atoms and a paragraph whose text and mark are both deleted still show (WL8) | hidden runs in the projection itself, which would change the view's position maps on both platforms | 5.9, 5.12 |
| D-WL201 | the review's look comes from the decoration layer: inserted and deleted text in the author's colour (eight, by first appearance), the ranges of open threads, and change bars as margin items beside a changed block, with margin painters on both platforms (`drawMargins`); on JavaFX the colour is on the lines, the text keeps its own (WL8) | the review drawing its own overlays | 5.8, 5.9 |
| D-WL202 | the review's views hang on the editors through additions that draw on the view (`DocumentViewAddition`, `FxDocumentViewAddition`; C-WL19), called again after a switch to or from pages; the group and the pane's behaviour are one cross module (`ember-review-actions`), each platform draws them (`ember-browser-review`, `ember-fx-review`). The pane stands beside the document; balloons in the margin are not built (WL8) | fields in the editors' options, which would break 3.x; balloons, which need a widget painter in the page view | 5.9, 5.12 |
| D-WL203 | the review's names are settled once a file is read: its changes are named `r1`, `r2` … in the order the document holds them (the marks and properties of one node in their own order), and a thread has a stand-in id while the import reads and takes a node id only once the text is known to hold it. A revision that held nothing names no change, and an insertion nested in a move names it as a move nested in an insertion would (DX4) | the file's `w:id` as the name, which another writer numbers otherwise and which empty revisions and nesting change on the way back, so that a round trip gave other names; thread ids in the order of `comments.xml`, which a thread the text does not hold used up | 5.10 |
| D-WL204 | a comment thread holds one range, its first: a second `w:commentRangeStart` of the same comment, or one that starts while the thread's range is open, is left out, and so is the range a reply has of its own, as Word gives a reply the range of the comment it answers (DX4) | a range per comment, or several per thread: the export writes one range per thread, so a second came back as another range | 5.9, 5.10 |
| D-WL205 | a change does not cross the edge of a link: what stands in a link and what stands after it are parts of the change with names of their own, as the export will write them. Word's `w:hyperlink` holds revisions, a revision never holds a link, so the export has to write such a change as two (DX4) | one change across the edge, which the export wrote as two `w:ins` and the import read back as two changes | 5.10 |
| D-WL206 | pieces side by side of one author's change of one kind at one time are one change, read so: where Word wrote one run with one revision and something Ember keeps apart stands in it (a marker, a range), the pieces keep one name. The export writes each piece with a revision of its own, which reads back as the same one change (DX4) | a change per piece, so that the second import named the pieces apart and the model differed | 5.10 |
| D-WL207 | comments and tracked changes are mapped only where the profile's schema has the review's nodes (`Review.addition`); otherwise DX1's preservation holds, unchanged. `w:trackRevisions` in the settings is the head's `TrackChangesNode`; the part `people` is preserved; the parts `commentsIds` and `commentsExtensible` are dropped and their relationships with them, as they key Word's durable ids and dates by the comments' paragraphs, which the export makes anew; Word makes them again. The export gives every revision and comment a new `w:id` above every id the file keeps (DX4) | appendix B's first plan, which preserved `commentsIds` and `commentsExtensible`: their keys would then point at nothing; the file's own ids, which may collide with the ids of what Ember adds | 5.10, appendix B |
| D-WL208 | Word has no ids for people: an author's name is the review's author id, and `Author` where the file names none, as Word writes it. Initials are read of comments only; dates in whole seconds, since the export writes none finer (DX4) | an id per file and name, which would make the same person two authors in two files | 5.9, 5.10 |
| D-WL209 | `w:moveFrom` and `w:moveTo` are `Deleted` and `Inserted` with the move's name; the export writes them as moves again, with their range markers outside the revisions, as Word does (DX4) | a move node of its own, which `ember-review` does not have: accepting and rejecting a move are a deletion's and an insertion's | 5.9, 5.10 |
| D-WL210 | `w:rPrChange` is `Reformatted` with the marks the run had, `w:pPrChange` the property `FormatChanged` with the format and the kind (paragraph or heading) the block had; a former property Ember does not model is reported as lost. A former numbering that differs from the paragraph's present one is written without it and reported (`w:pPrChange/w:numPr`): Ember's numbering is a list's, not a paragraph's (DX4) | the whole former `w:pPr` kept in a carrier, which accepting and rejecting in Ember could not use and which would contradict an edited block | 5.9, 5.10 |
| D-WL211 | a row's `w:ins` and `w:del` are `RowInserted` and `RowDeleted`; `w:tblPrChange`, `w:trPrChange`, `w:tcPrChange`, `w:cellIns`, `w:cellDel` and `w:cellMerge` stay in the table's carriers as Word wrote them, as `ember-review` tracks no change of a table's, row's or cell's properties (DX4). Review markers between rows are tagged where they stand | dropping them, or mapping them to changes the editor cannot accept or reject | 5.9, 5.10 |
| D-WL212 | a thread's replies come from `w15:paraIdParent` of `commentsExtended`, its resolved state from its first comment's `w15:done`; the export writes `w15:done` on every comment of a resolved thread. A comment the text does not hold is dropped and reported (`w:comment (no text holds it)`); comments in headers and footers, and a comment's range inside a comment, are left out, as Word has none there (DX4) | a thread for every comment of the part, which Ember could not show anywhere; `done` on the first comment only, which LibreOffice reads as a thread half resolved | 5.9, 5.10 |
| D-WL213 | a table of contents whose blocks carry a tracked change is not mapped to a `TocNode`: it stays paragraphs with their field, so that the change stays where it stands (DX4) | a `TocNode`, whose entries Ember makes anew, so that a tracked change in them went, and a file LibreOffice wrote read back otherwise | 5.10 |
| D-WL214 | a paragraph mark's `w:moveFrom` or `w:moveTo` is read as `ParagraphDeleted` or `ParagraphInserted` and the move is reported (`moveFrom of a paragraph mark`): Ember's paragraph mark has no move, and the export writes it as a deletion or an insertion (DX4, F-DX4-6) | a field `move` on the two properties, with ranges the writer places around paragraph marks, which can come later as a type of its own without a break; or the move dropped without a word | 5.10 |
| D-WL215 | what WL9 adds to the pages is computed beside the composer, from its `PageLayout`, its input and the measurer: line numbers (`LineNumbers.of`), where floating objects stand (`Floats.boxes`). Line numbers and hyphenation are properties of their own beside `PageSetup`, read through `LineNumbering.of` and the first section's format (WL9) | fields in `PageLayout`, `PageSetup` or `LayoutBlock`, which break 3.x for every application that builds or matches them | 5.7.10, 6.2 |
| D-WL216 | `w:lnNumType`: `w:start` counts from 0, so Ember's first number 1 is written without it, and a missing `w:countBy` numbers no line, as LibreOffice shows such files; a section without the element after one that numbers has none, and a section that inherits numbers says them in its own `w:sectPr` (WL9) | `w:start` as the first number, which shows every number one too low in Word and LibreOffice | 5.10, appendix B |
| D-WL217 | the lines counted are those of the body's paragraphs, headings and list items, column by column from the top as the measurer gives them; a table's rows, a rule or a picture standing alone, notes, headers, footers, text boxes and a paragraph with `SuppressLineNumbers` are not counted (WL9) | every line the measurer gives, which numbers table cells and notes as Word does not | 5.7.10 |
| D-WL218 | the browser's page view hyphenates with CSS `hyphens: auto` in the document's default language, which its root now says; the zone, the limit and capitals are kept for the file and not shown, as no CSS every engine reads has them. The measurer reads the last drawn box of a character, so that a soft hyphen at a part's end is measured where it is drawn. The flow views do not hyphenate; JavaFX has no hyphenation (WL9) | hyphenation of Ember's own with pattern files, which needs dictionaries and a line breaker of Ember's own (Q-WL4) | 5.7.10, section 8 |
| D-WL219 | hyphenation is the document's, as Word keeps it in `settings.xml`: the property `Hyphenation` on the first section's setup only, refused on a later section's break, as `OddEvenPages` is (D-WL162); a paragraph leaves itself out with `SuppressHyphenation` of `ember-format` (WL9) | a property of every section, which Word does not have; a settings node in the head for four values | 5.7.10 |
| D-WL220 | the composer keeps the text out of bands: a measurer that is also a `FloatMeasurer` gives, for each block when it begins a column, the bands its floating objects keep free, measured from the block's top or from the page's body; the text stands above and below them, a block that moves on takes its bands along, and `Floats.boxes` replays a column as the composer filled it to place each object on its page. A measurer without the trait has no floats, so every measurer of 3.2 composes as before (WL9) | floats as fragments of the layout, a field of `PageLayout` and a change of every measurer; shapes the text flows around, which neither platform's line breaking has | 5.7.2, 5.7.10 |
| D-WL221 | a row that may break gives the composer the lines of its cells as bands: lines of different cells that overlap in height stand in one band, the first band reaching to the row's top and the last to its bottom, so that a page ends between two bands and never inside a line of any cell; a band ends with a break the text asks for if one of its lines does, and no band is a header. The browser keeps the marks of a band together and shows every cell of a cut row in each part (WL9) | a cut at the page's height, through the lines of the cells; a row's cells each breaking on its own, which a table's grid cannot show | 5.7.2, 5.7.10 |
| D-WL222 | the text keeps above and below a floating object, never beside it: a square, tight or through wrap is shown as top and bottom and kept as it is for the file. Word measures down from the anchor's line where a picture says `line`, and across from its character where it says `character`: Ember takes the anchor block's top and the column (WL9) | text flowing beside a picture, which line breaking by the platform (5.7.3) and JavaFX's `TextFlow` cannot do on a page without a line breaker of Ember's own | 5.7.10 |
| D-WL223 | a `wp:anchor` in the body is read into `Floating` where the profile has pages; the export writes the file's anchor back while the picture's `Floating` says the same, writes a changed place, wrap or distance into it, and turns a picture between `wp:inline` and `wp:anchor` when it floats or comes into its line. A floating picture outside the body (a header, a note, a comment) and every one in a profile without pages stands in its line as D-WL154 says, and the export writes a picture outside the body in the frame its file had unless it floats (F-WL9-2) (WL9) | a new anchor on every export, which loses Word's other settings of the frame; floating only pictures Ember made | 5.6, 5.10 |
| D-WL224 | Word's Wrap Text and Position lists of its Arrange group stand at the end of the Layout group of `ember-page-actions`, over the selected picture: Wrap Text in Word's order (in line, square, tight, through, top and bottom, behind, in front), a picture that comes out of its line standing at the start of its column at the top of its paragraph and one that floats keeping its place; Position aligns it in the margins, square from its line as Word's list does. Each is one step, both are dark for a picture without a size, and the labels are Word's in English and German (WL9) | a dialog of its own, Word's Layout dialog, which can come later | 5.12, 5.7.10 |
| D-WL225 | a row that does not break (`RowKeepTogether`, a repeated header row, an exact height) stays one break point, as before WL9: one taller than a page is clipped across pages (WL9) | splitting it anyway, against what the row says | 5.7.2 |
| D-WL226 | a text box is `TextBoxNode`, an opaque atom of the paragraph that anchors it whose blocks are a story of their own, as a note's; it floats through `Floating` as a picture does, holds neither a note nor another text box and stands in the body or a header or footer; what does not fit is cut off. It is edited on the pages of both platforms where it stands, a read-only framed box of its text in the flow views; HTML writes the box without its text, as for a note (D-WL170); a box in a header or footer is not placed. DOCX maps `wps:wsp` with `wps:txbx` in a `w:drawing` or in the first `mc:Choice` that needs `wps`, in the body only; a box whose content has notes, comments, nested boxes, floating drawings or a section's end, one in a wrapper or a changed run's formatting, and where the review is mapped one with tracked changes in it or around it, stays a foreign object. The carrier is the whole run with the drawing's text left out; the fallback is kept only while size, place and text are the fallback's; a new box is written as Word's new text box, in an alternative content without a fallback (WL9) | a box as a foreign object with its fallback picture (DX2), which cannot be edited; a story in the head, which a paragraph's anchor would have to name | 5.6, 5.7.10, 5.10 |
| D-WL227 | the recipients of a mail merge live in the document: `MailMergeNode` is a head part with a fixed id, its columns and records as strings and the previewed record; a merge field shows a value a `FieldContext` gives, else the previewed record's, else its name in chevrons; `MergePreview` names every merge field when the previewed record changes, and is no work while a document has no mail merge. Looking at records is no step of the history (`HistoryPolicy.Ignore`), as in Word; setting the recipients is (WL10) | a data source outside the document, which no export could carry; the preview as editor state, which the page views and an export would not see | 5.6, 5.13 |
| D-WL228 | Finish & Merge makes one document of every record: the first record keeps the main document's node ids, every later one begins with a section break to a new page that carries the first section's setup in full, copies of its headers and footers and page numbers from 1, as Word's "Edit Individual Documents" puts each letter on pages of its own; a merge field becomes a run with the field's marks and the record's value, joined to the runs beside it, and an empty value leaves nothing; a cross-reference into the body points into its own record; the recipients leave the head. `MailMerge.letters` makes one document a record (WL10) | a document per record only; merge fields left as fields with values in a context | 5.13 |
| D-WL229 | recipients from text: the first line names the columns, the separator is the first tab, semicolon or comma of that line outside quotes, values follow RFC 4180, blank lines are skipped, and a line with more values than columns is an error that names it (WL10) | a fixed separator, which reads a German spreadsheet's CSV as one column | 5.13 |
| D-WL230 | the Mailings group is an `EditorAddition` of `ember-page-actions`, which shows it with pages only, as Finish & Merge makes sections; Finish & Merge replaces the editor's document with the merged one as one step of the history; a list goes into a dialog through `FormField.Lines`, a new case that both toolbars draw as a text area (WL10) | a new document from the application, which a toolbar addition has no way to open; a field of one line, in which a pasted list loses its line breaks | 5.12, 5.13 |
| D-WL231 | DOCX writes merge fields as `MERGEFIELD` (DX3) and not the recipients, which Word keeps in a data source of its own: the export reports them as a loss, and `w:mailMerge` in the settings stays as the file has it; an import makes no `MailMergeNode` (WL10) | writing an ODSO data source, which needs a file beside the document | 5.10, 5.13 |
| D-WL232 | Compare is headless and in `ember-review`: `Compare.documents(original, revised, author, at)` gives `Comparison(document, untracked)`, the revised document under its own head and with the ids of what it keeps, the differences from the original as tracked changes of one author, so that accepting every change gives the revised document and rejecting every change the original (a property test over random documents with paragraphs, headings, formatting, tables and lists, both ways). A document with tracked changes is refused (`CompareError.HasChanges`), as Word asks to accept or reject them first; the original's comments are left out, the revised one's stay (WL10) | a format of differences of its own, which no view shows; Word's Combine of two reviewed documents | 5.9, 5.13 |
| D-WL233 | the matching: the blocks of each container (the body, a list, a list item, a quote, a table, a pair of cells) are matched whole by what they read, then each stretch between two matched blocks by tokens: a run of letters and digits, a run of white space, any other character, an inline unit, a paragraph's mark, a block as one unit. `Lcs` matches the common start and end, the rest by a table of lengths while it has at most four million cells, beyond that by the keys that occur once on each side (patience). Each stretch of difference is one change, its units first, then what the original had, then what the revised one has; a difference of whole paragraphs after a paragraph both have, "X ¶" after "¶", shows as "¶ X", so that the paragraph keeps its own properties (WL10) | a character diff, whose changes cut words; a whole-paragraph diff, which shows a word as a paragraph replaced | 5.13 |
| D-WL234 | a paragraph's mark and a heading's match each other, so that a paragraph made a heading is a format change of its kind; the mark of another text block (a code block) matches only one of its own kind (WL10) | every text block's mark alike, which could ask a code block's change of kind that `FormatChanged` cannot carry | 5.9, 5.13 |
| D-WL235 | formatting: text both have takes the revised marks, with the original's as `Reformatted` where they differ; a paragraph takes, where accepting begins a run of joins at it, the kind and properties of the revised paragraph that run ends in, and where rejecting begins one, those of the original paragraph as `FormatChanged`, so that the joins of accept and reject land on the right properties (WL10) | the revised properties on every paragraph, which rejecting would leave on the original's text | 5.9, 5.13 |
| D-WL236 | a block both sides have with the same own properties is compared inside (a table row by row, a row with the same cells cell by cell, a list, a list item, a quote); another is deleted or inserted whole, a row by its row flag, a list or a quote by the paragraph's flag on it with every run in it marked, which accept and reject now take whole; an empty paragraph whose mark goes is taken away rather than joined where the next text block is not beside it (end of a cell, before a table). What no change can carry (a table of contents or a section break that differs, an inline element without marks) is `Untracked`: the revised one kept, the original's left out (WL10) | joining across a table or out of a list, which takes text out of its container; refusing such documents | 5.9, 5.13 |
| D-WL237 | the Compare group is an addition of its own in `ember-review-actions` (`CompareAddition(versions, author)`), with Word's Compare Documents dialog: original and revised version, "Label changes with"; the versions come from the application (`DocumentVersions`), `asOpened` takes each editor's document as it opened, and the editor's document as it is is always one; the comparison becomes the editor's document as one step of the history, as Finish & Merge does (D-WL230); both demos offer it (WL10) | a new editor for the result, which an addition cannot open; a file picker in the dialog, which is a platform's and reads DOCX asynchronously in the browser | 5.12, 5.13 |
| D-WL238 | autocorrect corrects after the typing that caused it, in a step of the history of its own (`TransactionMeta` labelled `autocorrect`, `HistoryPolicy.Push`) that the session runs right after the typing's commit (`enqueueUpdate(meta)`, C-WL20): undo right after it takes back the correction and keeps what was typed, as in Word. A trigger is one typed character that is white space or punctuation, Enter or a line break; the step works on what the typing committed, so that an interceptor outside autocorrect, as the review's, has done its part; it makes its edits through the commands (`InsertText` over a range, `SetMark`, `SetLink`, `ApplyList`) and puts the caret back after the trigger (WL10) | the correction inside the typing's own transaction, which undo takes back with the trigger, or a second history entry kept by autocorrect | 5.12, 5.13 |
| D-WL239 | the rules work on a paragraph's text before the trigger with objects as U+FFFC, and only in paragraphs and headings outside inline code: entries ending with punctuation (`(c)`) are replaced as it is typed, others as the word ends; an entry with a letter or a digit must not follow one (a German `Student(e)n` stays), and a capital first letter or all capitals carry over; two initial capitals are corrected in a word of letters with at least two small letters after them (`IDs` stays); a sentence begins at a paragraph's start (a cell's first paragraph by its own option) and after `.`, `!` or `?`, not after an ellipsis, one of the exceptions, a single letter or a number; a word with a capital inside (`iPhone`) is left as it is; quotes follow the language of the trigger's run, German „…“ ‚…‘ else English “…” ‘…’, and a single quote after a letter is an apostrophe; English ordinals only; links only at white space (WL10) | Word's per-language lists, which are its own; a correction of every word on every keystroke | 5.13 |
| D-WL240 | with tracked changes on, the corrections go through the review's interceptor and are tracked as any edit; a list or a link the review cannot record would make the review's safety net refuse the step, so `AutoCorrect(settings, restructure)` asks the application in which documents they may be made, and an application with the review answers `!TrackChangesNode.isOn(document)`; autocorrect does not depend on the review, which the mail profile does not have (WL10) | a dependency of autocorrect on the review; a refused step and its message on every list typed while tracking | 5.9, 5.13 |
| D-WL241 | the options are the application's, as Word's are: one `AutoCorrect` holds them for all editors made with its addition, and the AutoCorrect Options dialog (`AutoCorrectAddition`, a Proofing group) shows and sets them, with the entries one a line, what is typed and what it becomes after the first space; it is open in a read-only editor too. The dialogs of the additions (Compare, Mailings, Page Setup, References, Review) name their buttons in the editor's language now, as the document dialogs do (WL10) | options in the document, which Word keeps in the application; options per editor | 5.12, 5.13 |
| D-WL242 | Restrict Editing is the review's (Word puts it in the Review tab): `ProtectionNode` in the head at a fixed id, with Word's four restrictions (`EditingRestriction`), whether it is enforced, and the hash of its password; a restriction not enforced does nothing and is kept, as Word keeps it for the next protection. Forms is kept and enforced as read only, Ember having no form fields (WL10) | a module of its own, which would need the review's comments and tracking anyway; a document option outside the model | 5.9, 5.13 |
| D-WL243 | a password is kept as Word keeps it: Word's legacy key of at most 15 characters (ECMA-376 Part 4), its bytes reversed as hexadecimal text, salted and hashed, then hashed again `spinCount` times with the round's number. SHA-1, SHA-256, SHA-384 and SHA-512 are written out in `ember-review`, Scala.js having no `MessageDigest`, their constants computed from the primes; tested against the standard's digests and against the passwords of two documents Word protected (Apache POI's `bug56076.docx`, SHA-1, and LibreOffice's `tdf66398_permissions.docx`, SHA-512). A new password is SHA-512 with 100,000 rounds as Word 2013 makes it; a check takes about a tenth of a second on the JVM and well under a second in Node.js. The salt comes from `scala.util.Random` unless the application gives a source: it only makes equal passwords hash differently (WL10) | the platform's digests, which Scala.js lacks; Web Crypto, which is asynchronous; a hash of Ember's own, which Word would not accept | 5.13 |
| D-WL244 | `Protect` and `Unprotect` are commands of the review; the actions dispatch them with `HistoryPolicy.Ignore`, so that undo neither lifts a protection nor puts one back, and an application that records them anyway finds undo refused at that step. `Unprotect` with a wrong password is refused with `ProtectionError.WrongPassword`; a protection without a password is lifted with none. Protecting with tracked changes switches tracking on (WL10) | protection steps undo takes back, which would lift a protection without its password | 5.13 |
| D-WL245 | a pre-commit rule of the review enforces the protection for the user's edits and for undo and redo; imports, other participants and the program pass. Read only and forms compare the document outside the editable ranges as tokens without node ids before and after an edit (`LockedView`), the head with it but the protection itself; comments leave out the comment threads and their ranges; tracked changes refuse switching tracking off, accepting and rejecting, and an edit the original shows (`OriginalView`, the safety net's view, whatever the tracking policy). An editable range is a pair of the import's hidden markers, `w:permStart` with `w:edGrp="everyone"` or a `w:ed` the author's name or id matches, and the `w:permEnd` of its id; the markers themselves stay locked. The comparison reads the whole document on every edit of a protected one (WL10) | a list of commands each restriction allows, which misses every command a module adds; refusing in the views, which the headless editor and the history would pass | 5.9, 5.13 |
| D-WL246 | DOCX: `w:documentProtection` is read where the schema has the protection, its hash in the transitional form (`w:cryptAlgorithmSid`, `w:cryptSpinCount`, `w:hash`, `w:salt`) or the newer one (`w:algorithmName`, `w:spinCount`, `w:hashValue`, `w:saltValue`); a hash of an algorithm Ember does not know is kept and matches no password. The export writes the file's element back while the protection says the same, else one as Word 2013 writes it, with the file's other attributes such as `w:formatting`; none where the document has no protection. `w:permStart` and `w:permEnd` stay hidden markers, written back where they stood (WL10) | mapping the editable ranges to marks of their own, which Ember makes none of yet | appendix B |
| D-WL247 | the Protect group (`ProtectAddition`, `ProtectActions`) in `ember-review-actions`: one Restrict Editing button, pressed while a protection is enforced, whose dialog starts the protection (the restriction, the password twice) or stops it (the password, where there is one); the restriction kept unenforced is offered again. `FormField.Secret`, new in `ember-toolbar-core`: a password field that starts empty and that the browser does not keep (`autocomplete="new-password"`), JavaFX's `PasswordField` (WL10) | Word's Restrict Editing pane, a side pane of its own; a password in a text field that shows it | 5.12, 5.13 |
| D-WL248 | ODT is a module of its own, `ember-odt`, on `ember-docx`'s ZIP and XML layer, which WL10 opens to the editor's modules (`private[editor]`: the ZIP reader and writer, the XML tree, reader and writer, `Step`, the UTF-8 codec, the loss report and the picture sniffing). It shares DOCX's errors (`DocxError`), limits, media store and loss report, so that an application handles both formats alike. `OdtExport.write(document, media)` and `OdtImport.read(bytes, schema, media, generator, links)` mirror DOCX's. ODF 1.3: `mimetype` stored first, the manifest, content, styles, meta and settings, pictures under `Pictures/`; an encrypted file is refused as protected, another kind of package as not a text document (WL10) | a ZIP and XML layer of its own; a format SPI that both formats implement | 5.13 |
| D-WL249 | Tab stops stand from the margin, as Word's: the export writes LibreOffice's `TabsRelativeToIndent` as false, and the import moves a file's tab stops by the paragraph's indent where it says true, as LibreOffice's own documents do. Default tab stops stand every half inch (`TabLayout.DefaultInterval`): the export writes that distance, and the import reports another as a loss (LibreOffice's 1.25 cm) | tab stops written relative to the indent; the file's default distance as a model property | 5.13 |
| D-WL250 | OpenDocument has no break inside a paragraph: a page or column break splits the paragraph, the part after it beginning with `fo:break-before`. A break that ends a paragraph goes to the next paragraph of the story, as LibreOffice writes it, and leaves no empty paragraph; at the end of a story the empty paragraph stays. The import reads a page break before a paragraph as `PageBreakBefore`, a column break as a break at its start | an empty paragraph after every break; breaks as soft page breaks | 5.13 |
| D-WL251 | Pictures and text boxes are written as frames in the line (`as-char`), on LibreOffice's graphic styles `Graphics` and `Frame`, without which LibreOffice reads a picture as a drawing; the place of a floating one is lost both ways, and reported. A shape with text (`draw:custom-shape`, `draw:rect`), the form LibreOffice gives a Word text box it read from DOCX, is read as a text box and its outline reported; other drawings and embedded objects are lost, and a picture outside the package is never fetched | floating frames anchored to the paragraph; drawings as preserved XML | 5.13 |
| D-WL252 | Fields: page number, page count, date and time with a date style made from Word's picture and read back into one (`number:date-style`), title, subject, comments, keywords, author, and sequences with their declarations; a field Ember knows but ODT has no element for is written as its text and reported, a field of ODT Ember has no kind for is read as its text and reported. The table of contents is `text:table-of-content` with its levels, page numbers and links and its entries as the index body | every field as its text; fields kept as preserved XML | 5.13 |
| D-WL253 | Numbering definitions are named list styles: the name from the definition's id, the display name the definition's, but not `Outline`, the name of LibreOffice's chapter numbering, which LibreOffice would number the headings with (written `Outline list`); levels in the label-alignment mode, a list's start as the first item's start value, a continued list as `continue-numbering`. The import reads named and automatic list styles as definitions, gives a list without a style the one its first paragraph's style names (as OpenDocument says of `text:list`), and reports numbered headings of LibreOffice's chapter numbering as lost | automatic list styles per list; heading numbering mapped to a definition linked to the heading styles | 5.13 |
| D-WL254 | Styles: Word's Normal and Heading 1 to 6 are LibreOffice's `Standard` and `Heading_20_1` to `Heading_20_6` both ways, unless a file has styles of those names already; other names are encoded as ODF encodes them (`_20_` for a space), the display name where it differs. The import keeps the gallery, priority, hidden flag and links of the template's built-in styles and shows a file's own styles in the gallery. Table and list styles are not OpenDocument's: their effect is written on the tables, lists and text, reported where a style is not the template's own, whose table styles the import adds again | table styles as LibreOffice's table templates; every style under its encoded id | 5.13 |
| D-WL255 | Sections are page styles (`Standard`, then `Section_1` and on) with their page layouts. Word's top margin is where the text begins, OpenDocument's where the header begins: the export writes the header distance as the margin and the rest as the header's height, and the import adds them up again. Word's headers and footers carry over from the section before, OpenDocument's page styles stand alone: the export writes every page style with its resolved stories, all bands of a role some page shows (an empty one where a page shows none, as OpenDocument shows the plain band where a left or first one is missing); the import writes a section's story only where it differs from what Word would carry over, comparing the bands without the values of their fields and the names of automatic styles, as LibreOffice writes each page style with its own field values | a section's stories always written; headers compared as written | 5.13 |
| D-WL256 | What a table style gives a region (the header row's bold white text, banded shading) is written where OpenDocument can carry it: shading, borders and margins on the cells, and on the paragraphs and runs of a cell the difference between their formatting resolved with and without their place in the table, so that a paragraph style keeps its precedence over the table style. A note or text box in a cell gets nothing from it, as in Word | the table style's region formatting laid on directly; the table style lost | 5.13 |
| D-WL257 | The template gallery is a module of its own, `ember-templates`, on the format, list and table modules and the toolbar's model, with no page module: a template is a document (`DocumentTemplate(id, name, description, document)`), built for the editor's schema when it is used, so that an application can read a file only then; `DocumentTemplate.of` takes a document the application holds, such as one it read from a `.dotx` file. The gallery is the application's (`TemplateGallery`): Ember's own (`builtIn`), the application's (`of`), or both (`withBuiltIn`) (WL10) | templates as `.dotx` files among the resources, read by `ember-docx` when the gallery opens: every editor with templates would carry DOCX and wait for a read | 5.13 |
| D-WL258 | A template's styles go into a document as Word updates a document's styles from its template: the template's document defaults; each of its styles in place of the document's of the same id, or after the document's own; the document's other styles kept, so that no paragraph loses the style it names; the numbering definitions the template's styles name and the document lacks added, one the document has kept, so that its lists keep their numbers. Nothing of the body changes. The step restores the changed head nodes alone (C-WL13); a protection that locks the head refuses it as any edit, and tracked changes do not record it, as Word does not | the template's styles alone, the document's own removed; Word's Organizer, style by style | 5.13 |
| D-WL259 | The Templates group (`TemplateAddition`, `TemplateActions`): New from Template, a dialog with the gallery's templates and their descriptions; the new document goes to the application (`NewDocument`), whose default makes it the editor's as one step undo takes back, as Finish & Merge and Compare do; an application with several editors opens it in another, as Word opens a window. Styles from Template, a gallery of the templates in their first heading's font, size and colour, gives the editor's document the styles of the one chosen as one step undo takes back, and shows the template whose styles the document has. Toolbar ids `new-from-template` and `template-styles` | Word's File, New with pictures of the first page; the Design tab's style sets apart from the templates | 5.13 |
| D-WL260 | Ember's templates are its own, not Microsoft's (whose designs and texts are theirs): a blank document with the default template, a letter in Cambria with sender line, address, date, subject and closing as styles of its own, a report in teal with a title rule, headings, lists and a Grid Table 4, and meeting minutes in Arial with dark heading bars and two tables. Their text is English or German by the toolbar's language, and so is the language of their document defaults; placeholders stand in square brackets. They use the nodes every document of the Word profile has and no field, section or note, so that the profile with pages and the one without both take them | templates with page numbers and a header, which the profile without pages cannot hold; one language | 5.13 |
| D-WL261 | DOCX: a `.dotx` (and `.dotm`, its macros never carried) is read as a document whose main part keeps the template's type, so that the export writes a template back as one, as the import did before WL10. `DocxTemplates.isTemplate` tells one, `asDocument` gives the document a template starts, which the export writes as `.docx`, and `write` writes any document as a template. ODT: an `.ott` is read as a document (D-WL248), and none is written | a template flag in the model; templates written only from templates | 5.13 |
| D-WL262 | A picture's turn and crop are format properties of the Word profile, `PictureRotation` (clockwise, in 60,000ths of a degree) and `PictureCrop` (the shares cut away on each side, in thousandths of a per cent), DrawingML's own units, in `ember-document-formats`, whose extension every `DocumentProfile` has; `ImageNode` keeps its fields and its JSON, and a DOCX drawing that did not change is written as read | fields of `ImageNode`, which would break its API and every picture of a profile without them | 5.14 |
| D-WL263 | A picture's box, `ImageNode.width` and `height`, is what it shows: cropped, the part that is left, the whole picture larger behind it; turned, the box before the turn, and the line makes room for the turned bounds (`wp:effectExtent` in DOCX, margins in HTML), as Word does | the whole picture's size with the crop inside it, which would make a crop change the size the text sees | 5.14 |
| D-WL264 | The keys of a selected picture: Shift+arrows resize by 8 pixels from the end side or the bottom keeping the ratio, with Alt as well one side only; Alt+Left and Alt+Right turn by 15 degrees, as Word does; the arrows move a floating picture by 8 pixels and leave an inline one to the caret; in crop mode the arrows move the start side and the top, Shift+arrows the end side and the bottom, Enter or Escape end it; Escape leaves the picture, the caret after it; Ctrl makes each step 1 pixel or 1 degree. The frame names the keys to the screen reader | handles only for a pointer | 5.14 |
| D-WL265 | A corner keeps the ratio by the pointer's way along the box's diagonal and Shift frees it, as in Word; a side's handle changes that side only; the keys keep the ratio unless Alt is held; nothing gets smaller than 8 pixels, and the side not dragged stays where it was on the screen, also when the picture is turned | the ratio from the larger of the two movements, which jumps when the pointer crosses the diagonal | 5.14 |
| D-WL266 | Crop mode shows the whole picture faintly around the part shown and eight crop handles, no rotate handle; a crop handle moves its side over the picture, which keeps its place and size, inwards until 8 pixels are left and outwards to the picture's edge, no farther; a crop past the edge from a file (Word allows one, as a margin) may be taken back, not made larger | Word's outward crop, a frame around the picture, which no other gesture of the editor makes | 5.14 |
| D-WL267 | A floating picture dropped on a page keeps what each of its axes is measured from (the page, the margin, the column or its paragraph); an alignment it had becomes the distance the drop gives, unless the drop lands within 6 pixels of a margin's edge or middle, where it is aligned to that margin, as Word's alignment guides do. The keys move it without snapping | snapping to other pictures and to paragraphs, which Word does too: left for later | 5.14 |
| D-WL268 | A dropped floating picture's paragraph becomes the one its top stands beside on the page it is dropped on, moved there in the same step; a picture placed down from its paragraph is then measured from that paragraph's top, as Word moves the anchor with the picture | the old anchor kept, which leaves a picture far from the paragraph that holds it | 5.14 |
| D-WL269 | While the review records, a drop that would move the picture to another paragraph (a move of content, which it cannot record) keeps the picture in its paragraph, its place measured from it, and the place is recorded as formatting | refusing the drag | 5.14 |
| D-WL270 | Each gesture is one transaction and one step of history, labelled (`picture-resize`, `picture-rotate`, `picture-crop`, `picture-move`, `picture-reset`, `table-row-height`, `table-resize`, `table-move`), through the picture's own command `ImageCommands.UpdateImage` or the table's commands, so that the review sees it as it sees the same change from a dialog, and document protection judges it as any edit; the picture is selected by the transaction | changes written into the document past the commands | 5.14 |
| D-WL271 | The handles' commands, `image-crop`, `image-rotate-right`, `image-rotate-left`, `image-reset-size` and `table-select`, are a toolbar group of `HandleAddition`, which the platforms' additions extend; the ribbon places them by id (XT-RB1), and until it does they stand on its tab More | a ribbon fragment of WL11's own, which the ribbon's plan keeps for the ribbon's thread | 5.14 |
| D-WL272 | The table's gestures go through the table's commands: a row's lower edge sets its height as at least that much (`RowHeight`, `AtLeast`); the corner gives the columns the new width in the ratio they are shown and each row its share of the new height; the move handle selects the table by a click and moves a table of the body by a drag (`ClipboardCommands.Move` to before the block under the drop); a "+" appears where the pointer comes within 28 pixels beside or above the table and 6 pixels of an edge between two rows or two columns, and inserts one there | handles of their own on every row and column | 5.14 |
| D-WL273 | The context menus of a picture and a table are lists of the editor's item ids in Word's order (`ContextMenus`), each entry the item of that id among the toolbar's, the ribbon's and the shell's, a dialog opened as its button opens it, an id the editor lacks left out; a host draws them, `MenuHost` in the browser (a popup of the page's own) and `FxMenuHost` on JavaFX (its `ContextMenu`), so that the owner's decision on the Viewport (Q-RB5) changes only the host. A choice is a group of radio entries in the browser and a submenu of radio items on JavaFX. The right button, Shift+F10 and the Menu key open it; spelling's menu keeps a misspelt word, and in the browser the right button with Shift gives the browser's own menu | menus of their own commands, which would drift from the ribbon's; the Viewport of `scala-ee-ui`, which the owner has not decided | 5.14 |
| D-WL274 | The browser draws the handles in a fixed layer outside the editor's DOM, placed from the page's rectangles, so that the editable surface never holds them and the browser's selection is written back from the model; JavaFX draws them in the view's overlay in the content's coordinates, which takes no pointer, and finds a handle by its geometry in event filters on the content, before the editor's input and the page view; `FxPageColumn`'s press filter is left alone. Every handle has a name for the screen reader | handles inside the editable DOM, which the browser's editing would move and select | 5.14 |
| D-WL275 | WL11.1 (insert and edit a picture, its alternative text, its size in a dialog) is the ribbon's since RB5: `picture-file`, `picture-url`, `replace-picture`, `alt-text`, `picture-width` and `picture-height` of `ShellActions`, in both editors; WL11 builds none of it again | a second set of picture dialogs | 5.14 |
| D-WL276 | No Layout Options button beside a selected picture: the wrap is in the picture's context menu and, with the position, in the ribbon's Arrange group, as the same lists (D-WL224); Word's button is a shortcut to them. The context menu has no Position, which the browser's menu would show as nine more lines | the button, a third place for one list | 5.14 |
| D-WL277 | Dragging a floating picture is a gesture of the pages: on the continuous surface, which has no page, a floating picture is selected, resized, turned and cropped as one in its line | a place on the continuous surface that the pages would not show | 5.14 |
| D-WL278 | Reset Picture and Size takes the turn and the crop away and gives the picture the image's own size, as loaded; before the image has loaded, the size it had whole | Word's two commands Reset Picture and Reset Picture and Size; Ember has one | 5.14 |
| D-WL279 | A picture's size stays `ImageNode`'s whole pixels (`PositivePixels`), not a `Length` as 5.14 asked: it is what the model and its JSON have had since 1.x, DOCX's EMU and ODT's lengths convert at 96 pixels to the inch, and gestures end on whole pixels; a `Length` would break the API for less than a pixel | a `Length` | 5.14 |
| D-WL280 | F-WL11-2: a node of `ember-fx` that waits for what it shows (`FxLoading`) says when it is there; `FxLoadingImage` and `FxLoadingPicture` are ones, and the JavaFX page column measures a block again when one of its waiting nodes has loaded | measuring every picture's block at every layout, or a commit for a loaded picture, which would enter the history | X.10 |

## 14. Questions and decisions

[D] = decided. Patrick decided Q-WL1 to Q-WL7, Q-WL9 and Q-WL10 on 2026-12-15 as recommended ("Alle wie
empfohlen" on the decision card); Q-WL8 he had decided in words the same morning, and Q-WL11 he decided at 12:16
on a card of its own. Q-WL12 to Q-WL14 he decided as their rows say.

| ID | Question | Decision |
| --- | --- | --- |
| Q-WL1 [D] | What is the editor for, and in which order do the tiers come? | T1, then T2, then the rest of DOCX, then review: the releases 3.0, 3.1 and 3.2 of section 9 |
| Q-WL2 [D] | May the foundation be a 3.0 with the breaks of 6.1, among them the head as a second root and `format` on the standard nodes? | yes: one break directly after 2.1.0, additive 3.x afterwards. This confirms the ◆ decisions of section 13, subject to spike S-WL1 |
| Q-WL3 [D] | Shall the same 3.0 carry the renames deferred in Q-FX2 and Q-FX4 (a platform-neutral artifact prefix, the package of `ember-input`)? | yes: one migration instead of two. The new names are proposed with WL1 |
| Q-WL4 [D] | Must pages break at identical places in the browser, on JavaFX and on a server? | not for 3.1: the same rules, line breaking by each platform. Looked at again after 3.1, with real documents |
| Q-WL5 [D] | DOCX target and acceptance | the target: what Ember models round-trips, the rest is preserved or reported, breaks may differ. Manual acceptance in Word and LibreOffice at each DOCX stage. Looked up in WL0 on 2026-12-15, read-only (uninstall entries, Click-to-Run configuration, App Paths, the usual program folders, Store packages): **neither Microsoft Word nor LibreOffice is installed** on the owner's machine, and `.docx` has no file association. The one office program found is the Store app NeatOffice. The installation of LibreOffice (or of Word) is asked again when DX1's acceptance is due; until then S-WL5 checks its cases against ECMA-376 alone. S-WL5 has run and leaves nine points of style resolution for that check, four of them with a note of Microsoft's on what Word does (appendix H.2). On 2026-12-16 the owner installed LibreOffice 26.8.3 ("Libre office ist installiert"); its checks are in appendix R. Word is still not installed |
| Q-WL6 [D] | Headless generation of documents on a server, as DOCX or as PDF | nothing is built for it now. DOCX generation can be pulled ahead on request; PDF without a UI comes after 3.1, if at all |
| Q-WL7 [D] | Third-party assets: fonts, dictionaries, Apache Lucene's Hunspell class | fonts as an optional artifact; dictionaries supplied by the application; Lucene only in `ember-fx-spelling` |
| Q-WL8 [D] | Co-editing | not wanted. Removed from the plan (5.11) |
| Q-WL9 [D] | The scope of section 2 | as listed; nothing under "later" is pulled forward |
| Q-WL10 [D] | May spikes start before 2.1.0 is released? | yes, in a git worktree and branch of their own, never in the working tree of the JavaFX track: S-WL1, S-WL2, S-WL4 and S-WL5. S-WL3 waits for FX3 |
| Q-WL11 [D] | A corpus for the census of S-WL4. The folder named on 2026-12-15 holds two documents, both plain text. May public test files be fetched? | yes: "Ja, laden", on the card that asked whether 1,673 public Word test files (44 MiB) may be loaded onto his machine, with the warning that some of POI's are malicious on purpose. Recorded as: **public corpus for coverage, owner's documents for frequency.** The files of Apache POI and LibreOffice lie in a folder of the worktree that git ignores, are in no commit and no fixture, and were counted apart from the owner's (appendix G). The owner's folder is counted again, under the same rules, whenever it holds more documents |
| Q-WL12 [D] | The names of 3.0 (C-WL15, carrying out Q-WL3): the artifact prefix, the package of `ember-input`, anything else? | recommended (6.3): artifacts `com.anjunar:ember-<module>` (A1); `ember-input` in `ember.editor.input` (b); nothing else (c). Asked on 2026-12-15. **Decided** the same day at 17:29: "mach mal die artefakte scala-ee-ui-ember-*": artifacts `com.anjunar:scala-ee-ui-ember-<module>_sjs1_3` and `_3`, sbt IDs `ember-<module>` (D-WL27); (b) and (c) as recommended. Applied in `d6ad95a` and `0a6d3cc` |
| Q-WL13 [D] | WL5, the page view, was built before DX1 and DX2 and is on `master` with them. Shall it ship with 3.0, or wait for 3.1 as section 9 had it? | recommended in RELEASE-3.0.0.md: `master` as it is. **Decided** on 2026-12-16 at 18:43 local time on a decision card: "Ja, master wie er ist als 3.0". 3.0 has formatting, DOCX and the page view; 3.1 gets the rest of the page functions, WL6 with DX3 (section 9) |
| Q-WL14 [D] | Shall direct manipulation with the mouse, of pictures and tables, be built as a new phase? | **Decided** on 2026-12-17 at 23:58 local time on a decision card: "Ja, nach dem Ribbon-Merge". A new phase WL11 on `master` once the ribbon is merged: pictures first (inserting, the frame, handles, alternative text), then the tables' handles and the context menu (5.14) |

## Appendix A. The gaps by file

Read at `ad2848d` on 2026-12-15; `ember-view` from the working tree of the same day. The column on the right
names what Word level needs from the file; "unchanged" is stated where a reader might expect a change.

| Module | File | Today | Word level needs |
| --- | --- | --- | --- |
| core | `Document.scala` | one root, nodes by id, derived parent index; `build` validates | `headId` (C-WL1) |
| core | `DocumentValidator.scala` | identity, references, cycles, reachability, schema | reachability from two roots; head parts only under the head; opaque elements |
| core | `OperationEngine.scala` | seven operations; `RootIsImmovable`; `Replace` keeps id and children | the head is immovable too. Nothing else: `Replace` already carries a node with a changed `format` |
| core | `MarkSet.scala`, `TextMark.scala` | open marks, one value per id, value equality | unchanged; `FormatSet` is built as their twin |
| core | `ExtensionContributions.scala` | node types, replacements, selection mappers, fields, pre-commit rules, transforms, commands | + marks and properties (C-WL2, C-WL3) |
| core | `StateField.scala` | typed session fields with `reduce` | derived indexes use it as it is; they also report the nodes they affect (C-WL5) |
| core | `DocumentDiff.scala` | diff of two documents, used by the history restore | unchanged; history calls it on fewer nodes (C-WL13) |
| core | `TextBoundaryService.scala` | an injected service | the pattern `MarkResolver` follows |
| rich-text | `ParagraphNode.scala`, `HeadingNode.scala`, `QuoteNode.scala` | no attributes (the heading has its level) | `format` (C-WL6) |
| rich-text | `BreakNode.scala` | soft and hard | page and column |
| rich-text | `InlineContent.scala` | rejects blocks below inline content | stops at an opaque element |
| rich-text | `Isolation.scala` | isolation of cells | the same rule serves stories |
| rich-text | `StandardMarks.scala` | five marks; `add` with the inline-code rule | the rule comes from descriptors; `MarkOff` |
| rich-text | `RichTextCommands.scala` | `BlockFormatting.setHeading` rebuilds a paragraph or heading from id and children | keeps `format` through `withFormat` |
| rich-text | `RangeFormatting.scala` | `toggleMark`, `applyToRange`; `runOrder` walks the whole subtree of the root | `Flow`; style-aware toggle through `MarkResolver`; set and clear for value marks |
| rich-text | `TextEditing.scala` | `blockOf`, `runsOf`, `previousRun`, `nextRun`, isolation checks | `Flow`; story edges |
| rich-text | `TextRunNormalization.scala` | merges adjacent runs with equal marks | unchanged: value equality covers value marks |
| rich-text | `TypingMarks.scala` | the marks of the next typed text | unchanged; review adds `Inserted` to them |
| list | `ListNode.scala`, `ListItemNode.scala`, `ListCommands.scala` | kind, start, tight; nesting | `format`; the definition reference; labels from `NumberingIndex` |
| table | `TableNode.scala`, `TableRowNode.scala`, `TableCellNode.scala` | header flag and column alignments; rows without properties; cells hold blocks | `format` with the table, row and cell vocabularies; covered cells |
| table | `TableCommands.scala`, `TableSelection.scala` | assume a rectangular grid | stay valid with covered cells; merge, split and resize are added |
| image | `ImageNode.scala` | media reference, alt, title, pixel size | `format`; `MarkedNode` |
| code | `CodeBlockNode.scala` | one unmarked text node, an info string | `format` (spacing, keep rules) |
| json | `DocumentJson.scala` | envelope with `formatVersion` 1, root, nodes | `head`; `formatVersion` 2 when a head is present |
| json | `NodeJsonCodec.scala`, `MarkJsonCodec.scala`, `MarkSupport.scala` | codecs per node and per mark, with versions | `format`; codecs per property |
| json | `SchemaMigrations.scala`, `UnknownNodePolicy.scala` | pure migrations; strict or preserve | unknown properties and marks under the same policy |
| html | `HtmlShape.scala`, `HtmlAttribute.scala` | element or text run; a closed attribute list without `style` | `presentation` (C-WL9); the list stays closed |
| html | `HtmlImportRule.scala`, `HtmlLoss.scala` | rules per tag; loss entries | typed CSS; the Word dialect |
| clipboard | `DocumentFragment.scala`, `ClipboardCodec.scala` | a fragment is a document with a synthetic root | a fragment head |
| history | `HistoryEntry.scala`, `HistorySnapshot.scala` | snapshot pairs; restore through a diff | the touched nodes per entry (C-WL13) |
| view | `KeyedProjection.scala`, `ProjectionBackend.scala` (new with FX3, uncommitted on 2026-12-15) | the platform-neutral projection: one view per node id, mounted at the document root; a JavaFX view may own its subtree (a paragraph is one `TextFlow`) | mount at a story root; a refresh for derived changes; fragments; an owning view stops at opaque elements |
| ui | `DocumentProjection.scala`, `DocumentView.scala` | projection from the root, keyed by node id (FX3 is moving it onto `KeyedProjection`); `onProjected` | mount at a story; fragments; derived invalidation; `onLaidOut` |
| ui | `TextRunElement.scala`, `ContainerElement.scala` | one element per run and per container | runs over a sub-range; container chains per fragment; typed presentation |
| browser | `DomPositionMap.scala`, `SelectionPort.scala` | positions through the projection; the selection is model-first | fragments; clamping to a story |
| browser | `BrowserInputController.scala`, `BeforeInputAdapter.scala` | beforeinput, input and keydown routes; composition protection; `insertReplacementText` | unchanged in principle; no re-fragmenting during a composition |
| input | `InputIntent.scala`, `InputBindings.scala` | neutral intents and bindings | new bindings |
| code-highlighting | `CodeDecorations.scala`, `HighlightScheduler.scala`, `HighlightSink.scala` | ranges through the Highlight API; stale results dropped | a source and a painter of `ember-decoration` |
| browser-support | `TableSelectionView.scala` | draws the cell selection | a decoration source |
| toolbar | `ToolbarAction.scala` and its neighbours, the dialogs | the browser toolbar's model and views | the neutral part moves into `ember-actions`; new dialogs |
| forms | `MarkdownFieldCodec.scala`, `JsonFieldCodec.scala` | the form control's value codecs | unchanged; `DocumentEditor` uses the JSON codec |

## Appendix B. DOCX: how the main constructs map

A first mapping, corrected on 2026-12-15 by spike S-WL4 from its census of the owner's two documents and of two
public corpora (appendix G); the rows it touched say so. A pair of shares in a row is the test documents of
LibreOffice and of POI, in this order: the share of test files that hold a construct, never the share of
documents people write. "Preserved" means carried uninterpreted and written back (5.10). Until the stage that
maps it, every construct is preserved where it stands, from DX1 on (F-WL4-13).

| WordprocessingML | Ember | Stage |
| --- | --- | --- |
| `w:body` | the body story under the root | DX1 |
| `w:p` with `w:pPr` | `ParagraphNode` or `HeadingNode` with its `FormatSet`; unknown properties in `DocxExtras` | DX1 |
| `w:r` with `w:rPr`, `w:t` | `TextNode` with its `MarkSet`; unknown properties in `DocxExtras` | DX1 |
| `w:tab`, `w:br`, `w:noBreakHyphen`, `w:softHyphen`, `w:sym` | the tab character, `BreakNode` kinds, characters. S-WL4: `w:tab` in 14 % and 14 %, `w:br` in 11 % and 19 %, the three others under 2 %. `w:ptab` (1.0 % and 7.1 %), a tab to a place on the line and not to a tab stop, is preserved | DX1 |
| `w:bCs`, `w:iCs`, `w:szCs`, `w:rFonts @w:cs`, the East Asian attributes (new with S-WL4) | carried in `DocxExtras` beside the property they double, and written back. `w:szCs` is in 28 % and 18 %, in step with `w:sz` (F-WL4-16) | DX1 |
| `w:sdt` (content controls), `w:smartTag` | the content is mapped; the wrapper preserved. S-WL4: moved here from DX2. The wrapper is in 12 % and 13 %, and what it wraps is ordinary paragraphs, runs and tables (F-WL4-15) | DX1 |
| `styles.xml`: `w:docDefaults`, `w:style`, `w:latentStyles` | `StyleSheetNode` and `StyleNode`s; latent styles preserved. S-WL4: styles of the types `table` and `numbering` are preserved here and mapped in DX2. They are in the style sheet of a document that holds no table (1,298 `w:tblStylePr` in the owner's two documents). The public style sheets are trimmed: a `w:tblStylePr` in 5.0 % and 4.4 % (F-WL4-18) | DX1 |
| `theme1.xml` | preserved; theme fonts and colours resolved for display. S-WL4: needed at once. In the owner's documents 144 of 158 `w:rFonts` name a theme font and 516 of 534 `w:color` a theme colour, with tints and shades. The public sets: a theme part in 89 % and 92 %, a theme font in the style sheet of 69 % and 68 % | DX1 |
| `mc:Ignorable`, `mc:ProcessContent`, `mc:MustUnderstand` (new with S-WL4) | read by the import itself: a namespace a part declares ignorable and Ember does not know is preserved, one it must understand and does not stops the import. `mc:Ignorable` is on the root of every WordprocessingML part of the owner's documents, and on the main part of 79 % and 50 % of the public ones | DX1 |
| `w:proofErr`, `w:lastRenderedPageBreak`, the `w:rsid…` attributes and `w:rsids`, `w14:paraId`, `w14:textId` (new with S-WL4) | dropped, and not reported as a loss: marks of Word's own sessions that are wrong after the first edit. `w14:paraId` is kept where DX4 needs it to tie a comment to its paragraph | DX1 |
| `w:hyperlink` and the HYPERLINK field | `LinkNode`. S-WL4: the element in 5.3 % and 11 %, the field in 0.7 % and 1.8 %. A link to a place in the document (`w:anchor`, 2.7 % and 1.8 %) points at a bookmark that is preserved until DX3 | DX1 |
| `docProps/*`, `settings.xml`, `fontTable.xml` | `MetadataNode`, `SettingsNode` for what Ember models; the rest preserved. S-WL4: `webSettings.xml` and the `customXml` parts, which both of the owner's documents have, are preserved parts; so are custom properties (15 % and 3.5 %), the glossary document (3.9 % and 11 %) and the thumbnail | DX1 |
| `stylesWithEffects.xml` (new with S-WL4) | a second style sheet, in 33 % and 19 % and in neither of the owner's: dropped on export, because it would be stale after the first change of a style (appendix G.5) | DX1 |
| items of the archive that are no parts, such as `[trash]/0000.dat` (new with S-WL4) | passed over on import, not written back; 19 of LibreOffice's documents (F-WL4-9) | DX1 |
| `numbering.xml` (`w:abstractNum`, `w:num`, `w:lvlOverride`), `w:numPr` | `NumberingDefinitionNode`s; `ListNode` nesting, or the `Numbering` property (5.4). S-WL4: DX1 preserves the part and the `w:numPr` of styles. The owner's two documents have 18 definitions between them, styles that point at them, and no numbered paragraph. The public sets: a numbering part in 28 % and 20 %, a numbered paragraph in 11 % and 12 %, an override in 5.9 % and 3.5 % | DX2 |
| `w:tbl`, `w:tblGrid`, `w:tr`, `w:tc`, `w:gridSpan`, `w:vMerge`, the table, row and cell properties, `w:tblStylePr` | `TableNode`, `TableRowNode`, `TableCellNode` with properties and covered cells; a table `StyleNode` with regions. S-WL4: a table in 23 % and 26 %; `w:gridSpan` in 3.4 % and 7.1 %, `w:vMerge` in 2.0 % and 2.7 %, `w:hMerge` in one document; `w:cnfStyle` in 1.6 % and 0.9 %. A floating table (`w:tblpPr`, 3.8 % and 2.7 %) is imported in the flow, its position preserved and reported | DX2 |
| `w:drawing` with `wp:inline` and a picture | `ImageNode`; the bytes go to the media service. S-WL4: 8.9 % and 13 % | DX2 |
| `w:drawing` with `wp:anchor` (floating) | `ImageNode` with `Floating` in its format where the profile has pages (WL9, D-WL223), the file's anchor kept while it says the same; elsewhere, and outside the body, inline at the anchor with the anchor data preserved and the loss reported (D-WL154). S-WL4: 21 % and 6.2 % | DX2, WL9 |
| `m:oMath`, charts, SmartArt, embedded objects, VML, shapes, text boxes | `ForeignObjectNode` with the fallback picture when the file has one. S-WL4: VML in 25 % and 8.0 %, a shape in 18 % and 3.5 %, text box content in 16 % and 3.5 %, an equation in 2.7 % and none, an embedded object in 2.3 % and 3.5 %, a chart in 1.1 % and 1.8 %. A shape has no fallback picture, so its text is kept and not shown (F-WL4-19). An embedded workbook, presentation or document is preserved as bytes and never opened (F-WL4-10) | DX2 |
| `mc:AlternateContent` | the choice Ember understands, otherwise the fallback; the alternatives preserved. S-WL4: 16 % and 5.3 % | DX2 |
| `wps:wsp` with `wps:txbx` (a text box of Word 2010) in `w:drawing` or the first `mc:Choice` that needs `wps` | `TextBoxNode` in the body, its text as blocks of its own, its size from `wp:extent`, its place as a floating picture's; the whole run its carrier without the drawing's text, the fallback kept while it says the same; foreign where its content or its run holds what D-WL226 names (WL9) | WL9 |
| `w:lnNumType` in `w:sectPr`, `w:suppressLineNumbers` | `LineNumbering` of a section, `SuppressLineNumbers` of a paragraph; `w:start` counts from 0 (D-WL216) | WL9 |
| `w:autoHyphenation`, `w:hyphenationZone`, `w:consecutiveHyphenLimit`, `w:doNotHyphenateCaps` in `settings.xml`, `w:suppressAutoHyphens` | `Hyphenation` on the first section's setup (D-WL219), `SuppressHyphenation` of a paragraph; the file's elements kept while the value is the same | WL9 |
| `w:sectPr` (`w:pgSz`, `w:pgMar`, `w:cols`, `w:docGrid`, `w:type`, `w:pgNumType`, `w:titlePg`) | `SectionNode`. Word stores a section's properties at its end, Ember at its start: a shift by one position, the first into the head. S-WL4: nearly every document ends with one (both of the owner's, 98 % and 96 % of the public ones), so DX1 preserves the body's `w:sectPr` in the head, and DX3 maps it. A document without one is a document all the same, and the import gives it the default page. A section break in the text is in 8.7 % and 1.8 % | DX3 |
| `header*.xml`, `footer*.xml`, `w:headerReference`, `w:footerReference` | `HeaderFooterNode` stories. S-WL4: a header in 20 % and 27 %, a first-page or even variant in 11 % to 14 %. DX1 preserves the parts and the references that name them, ids included (F-WL4-14) | DX3 |
| `footnotes.xml`, `endnotes.xml`, `w:footnoteReference`, `w:endnoteReference` | `NoteNode` in the tree; separator notes preserved. S-WL4: the two parts are in 32 % and 33 % and nearly always hold the separators alone; a footnote reference is in 2.6 % and 4.4 %, an endnote reference in 0.8 % and 1.8 % (F-WL4-17) | DX3 |
| `w:fldSimple`, `w:fldChar` with `w:instrText` | `FieldNode`, `TocNode`, or a raw field with its cached result. S-WL4: a field in 17 % and 13 %; PAGE first (8.8 % and 7.1 %), then NUMPAGES, TOC, PAGEREF and REF, each under 3 %; 57 kinds in LibreOffice's set, 44 of them in under 0.5 % of its documents. Until DX3 every field is a raw field: its result is text and its code is preserved | DX3 |
| `w:bookmarkStart`, `w:bookmarkEnd` | anchors. S-WL4: in 60 % and 42 %, so DX1 preserves every one where it stands (F-WL4-17) | DX3 |
| `comments.xml`, `commentsExtended.xml`, `w:commentRangeStart`, `w:commentRangeEnd`, `w:commentReference` | `CommentThreadNode`s and the `CommentRefs` mark; a reply through `w15:paraIdParent`, a thread resolved by its first comment's `w15:done`; one range per thread (D-WL204); a comment without a range takes a character beside its reference (D-WL197); none in headers and footers. S-WL4: a comment in 2.0 % and 2.7 %; the part `people` is preserved, `commentsIds` and `commentsExtensible` are dropped and made by Word again (D-WL207) | DX4 |
| `w:ins`, `w:del` with `w:delText`, `w:rPrChange`, `w:pPrChange`, `w:moveFrom`, `w:moveTo`, row revisions, `w:trackRevisions` | review marks and properties; moves as a deletion and an insertion under one name, a paragraph mark's move as its deletion or insertion, reported (D-WL214); `w:trackRevisions` as `TrackChangesNode`; `w:tblPrChange`, `w:trPrChange`, `w:tcPrChange` and cell revisions preserved (D-WL207 to D-WL211). S-WL4: `w:ins` in 2.4 % and 2.7 %, `w:del` in 2.9 % and 2.7 %, a property change in 0.8 % and 1.8 %, a move in 0.7 % and 0.9 % | DX4 |
| `w:altChunk` | not imported; reported. S-WL4: in none of the 1,650 documents | |
| macros (`vbaProject.bin`), ActiveX | dropped; reported. S-WL4: ActiveX in 6 of LibreOffice's documents; files with macros were not fetched | |

## Appendix C. Sources, and what this draft rests on

**Read.** Ember's code at `ad2848d`: the model and session types of `ember-core`; the nodes, marks, commands and
text editing of `ember-rich-text`; the nodes of `ember-list`, `ember-table`, `ember-image`, `ember-link` and
`ember-code`; the envelope and codecs of `ember-json`; the HTML contract of `ember-html`; projection and views
of `ember-ui`; the input controller and position map of `ember-browser`; the intents of `ember-input`; the
decorations of `ember-code-highlighting`; history entries; clipboard fragments. `docs/JAVAFX-PLAN.md` draft 0.5 in
full and its status up to draft 0.7 (FX1 done, Q-FX1 confirmed, FX3 in progress). The two files of the new
module `ember-view`, uncommitted in the working tree. `HostElement` in scala-ee-ui.

**Not done.** Nothing was compiled, tested or measured for this plan. `ember-markdown`, `ember-toolbar`,
`ember-control` and the control modules of scala-ee-ui were looked at by file list only. The performance figures
are targets, not measurements. The DOCX mapping comes from the standard as remembered, not from a census; S-WL4
replaces it. That was the state of draft 0.2. Since then the spikes have compiled, tested and measured what
appendices E, F and G report, and S-WL4 has corrected the mapping from the owner's two documents and from two
public corpora.

**Platform facts** (read on 2026-12-15).

- MDN browser-compat-data, `github.com/mdn/browser-compat-data`, branch `main`: `css.selectors.highlight`
  (Chrome 105, Safari 17.2, Firefox 140 partially: text decoration from 146, text shadow from 149),
  `api.EditContext` (Chrome 121; not Firefox, not Safari),
  `css.properties.column-wrap` (Chrome 145 only), `css.properties.text-align-last` (Chrome 47, Firefox 49,
  Safari 16), `css.properties.text-wrap-style` (`stable`: Chrome 130, Firefox 124, Safari 17.5),
  `css.properties.content-visibility` (`auto`: Chrome 85, Firefox 125, Safari 26), `api.CompressionStream`
  (Chrome 80, Firefox 113, Safari 16.4), `api.Document.caretPositionFromPoint` (Chrome 128, Firefox 20, Safari
  26.2), `api.Element.moveBefore` (Chrome 133, Firefox 144; not Safari).
- MDN, `::highlight()`: <https://developer.mozilla.org/en-US/docs/Web/CSS/::highlight> (what a highlight may
  style: colours, text decoration, text shadow).
- OpenJFX: the `TextFlow` and `LayoutInfo` API of JavaFX 25 (F-FX1-5, F-FX1-6 in the JavaFX plan);
  `TabStopPolicy`, <https://bugs.openjdk.org/browse/JDK-8314482>; letter spacing still open,
  <https://bugs.openjdk.org/browse/JDK-8092100>; JavaFX 26 highlights, <https://openjfx.io/highlights/26/>.
- Google Workspace Updates, May 2021, "Google Docs will now use canvas based rendering":
  <https://workspaceupdates.googleblog.com/2021/05/Google-Docs-Canvas-Based-Rendering-Update.html>.
- ECMA-376, Office Open XML file formats:
  <https://ecma-international.org/publications-and-standards/standards/ecma-376/>.
- Apache Lucene, `org.apache.lucene.analysis.hunspell.Hunspell`: named as a candidate, not evaluated yet.

**The standard, for spike S-WL5** (read on 2026-12-15 as pages on the web; nothing was downloaded, the PDF of
ECMA-376 not either).

- A copy of the first edition of ECMA-376, WordprocessingML, as HTML:
  <https://webapp.docx4java.org/OnlineDemo/ecma376/WordML/index.html>. The pages read are named in appendix H.
- The current edition of part 1, chapters 17.7 and 17.9, in Chinese and English:
  <https://hellowac.github.io/ecma-376-zh-cn/ecma-part1/chapter17/07styles>. Read for 17.7.3 and 17.7.4.6.
- Microsoft, [MS-OI29500], Office Implementation Information for ISO/IEC 29500: the notes on 17.7.8, 17.7.6.6
  and 17.4.55, under <https://learn.microsoft.com/en-us/openspecs/office_standards/ms-oi29500/>.
- Microsoft, "OpenXML styles 101: understanding table style conditional formatting", and Eric White, "Open XML
  WordprocessingML style inheritance" and "Assembling paragraph and run properties for cells in an Open XML
  WordprocessingML table", in the archive of <https://learn.microsoft.com/en-us/archive/blogs/>.

**Test documents** (fetched on 2026-12-15 with the owner's word, Q-WL11; counted, not kept in the repository).

- Apache POI, <https://github.com/apache/poi>, commit `7e0013ff6b937e25a20b7e197a4434832b675f75`, the 130
  `.docx` files of `test-data/document`. Apache License 2.0.
- LibreOffice, <https://github.com/LibreOffice/core>, commit `9de80904d0e96e7459a6c6cfabdada6ac8b4c083`, the
  1,379 `.docx` files of `sw/qa/extras/ooxmlexport/data` and the 164 of `sw/qa/extras/ooxmlimport/data`. Mozilla
  Public License 2.0.

## Appendix D. Glossary

| Term | Meaning |
| --- | --- |
| Story | a flow of blocks that is edited and laid out on its own: the body, a header, a footnote, a comment |
| Head | the second root of a document: styles, numbering, the first section, comments, settings |
| Head part | a node allowed directly under the head |
| Opaque element | an element that the flow around it treats as one unit and never descends into |
| Section | a stretch of the body with its own page setup, starting at a `SectionNode` |
| Mark | a typed value on a run; one per `MarkId` |
| Format set | the typed block properties of a node; one per `PropertyId` |
| Direct formatting | marks and properties on the node itself, as opposed to those a style supplies |
| Resolved format | what a block or run finally looks like, after styles and direct formatting |
| Derived index | data computed from the document: labels, outline, note numbers, style usage |
| Flow view | the continuous view without pages |
| Page view | the view that shows pages |
| Measurer | the platform's answer to "how tall is this block at this width, and where can it break" |
| Composer | the pure function from blocks, formats and measurements to pages |
| Area | a rectangle of a page that takes content: header, body column, note area, footer |
| Fragment | the part of a block that lies in one area |
| Decoration | something drawn over or beside the text that is not part of the document |
| Painter | the platform code that draws decorations |
| Profile | a set of extensions with its formats: the content profile of today, the Word profile of this plan |
| Adoption | turning a content-profile document into a Word-profile document by adding a head |
| EMU | English Metric Unit, 1/914,400 inch; the unit of `Length` |

## Appendix E. Spike S-WL1: evidence (2026-12-15)

Built in the git worktree `scala-ee/scalajs-ember-wl` on the branch `wl-spikes`, cut from `master` at `30567b2`.
Five local commits carry the spike after the copy of this plan (`41e9288`): `cdc8ade` (the spike module with its
bench, on the code as it was), `72ae99f` (head, opaque elements, stories and `Flow`, the JSON envelope),
`9ce2c7f` (the spike's node types, tests and fixtures, and the two repairs of F-WL1-6), `6045a6d` and `74539a4`
(the undo remedy and the three refinements of F-WL1-12). The branch is throwaway and is never merged; nothing was pushed.
The main working tree, where the JavaFX track works, was read and not touched, but for this file.

**The questions.** Does a second root, the head, fit the core without touching code that walks the body? Is a
`Flow` API enough for every text walk? Both: yes, with the findings below.

**What was built.**

| Part | How |
| --- | --- |
| Core, the head (C-WL1) | `Document.headId: Option[NodeId]`; `HeadNode` (an element type with the wire name `ember.core.head/1`; like `RootNode` it is contributed by a profile and is not part of `Schema.core`) and the marker `HeadPartNode`; `Document.build` and `unsafe` take `headId = None`. The validator checks that a named head is there, is a `HeadNode`, is not the root and is nobody's child; that a head part stands directly under the head and that the head holds nothing else; that there is no second `HeadNode`; and that every node is reachable from the root or from the head. The operation engine keeps the same rules by construction: it refuses to remove or move the head as it refuses the root, and `Insert`, `Move` and `Replace` refuse what would put a head part elsewhere, something else directly under the head, or a second head (`OperationError.HeadRule`). `comparePoints` orders the body before the head. |
| Core, opaque elements (C-WL4) | the marker `OpaqueElementNode`. The core declares it and does nothing with it. |
| Rich text, stories (part of C-WL6) | `StoryNode`, a marker that extends `IsolatingElementNode`, and `Flow` (395 lines). `Flow` answers for a node or a point which story it is in (`storyOf`, `sameStory`, `storyOfPoint`, `inOneStory`), lists the stories of a document (`stories`), walks a story (`nodes`, `runs`, `blocks`, `firstRunIn`, `lastRunIn`, `firstCaret`, `lastCaret`), finds neighbours (`previousRun`, `nextRun`, `runsBefore`, `runsAfter`, `runsBetween`) and resolves a boundary between blocks (`runAtOrAfter`, `runAtOrBefore`). A walk stays in its story and passes an opaque element as one unit. It finds its node among its siblings on the level it starts on, and on a level above only when it runs out of siblings; only `stories` reads the whole document. Seven text walks of the profile moved onto it (6.1.1, row 8), and `InlineContent.validate` accepts an opaque element among inline content. |
| JSON (the envelope of C-WL8) | the key `head` after `root`; `formatVersion` 2 exactly when a head is named; the nodes of the head after those of the body; a codec for `HeadNode`. A document without a head is written as before. |
| History and core (C-WL13) | `Transaction.restore(document, selection, changed)` and `DocumentDiff.between(before, after, candidates)`: a restore that compares the nodes it is told. `History` tells it the nodes its entry has kept since 2.0, when the draft stands exactly at the entry's other end. |
| `ember-wl-spike` | a throwaway cross module like `ember-fx-spike`, not published and not aggregated by the root: 834 lines of main sources and 1,981 of tests. Its node types stand in for the plan's: `SheetNode` with `EntryNode`s (a head part with children, think of a style sheet), `NoteNode` (an opaque inline element whose children are blocks, which makes it a story) and `HeaderNode` (a head part that is a story). The header is a third type beside the two the spike was asked for, added so that a story under the head is exercised too. The extension `WlSpike` contributes them with `HeadNode`, a rule that keeps a block in every story, a command that puts a note at the caret, and JSON codecs. |

In code that exists the spike changes 17 files and adds 5, in `ember-core`, `ember-rich-text`, `ember-json` and
`ember-history`: 959 lines added, 145 removed. Outside those four modules it changes one file, `build.sbt`, to
declare its own module. No test was changed.

**Commands**, in the worktree:

```
sbt --server "Test/testOnly *"                       every existing suite, Scala.js and JVM
sbt --server "ember-wl-spike/Test/testOnly *"        the spike's suites on Scala.js
sbt --server "ember-wl-spikeJVM/Test/testOnly *"     and on the JVM
sbt --server "ember-wl-spikeJVM/run"                 FlowBench on the JVM
sbt --server "ember-wl-spike/run"                    FlowBench on Node.js (the fastLinkJS output)
```

The two `run` commands show the bench. The figures below were not taken through sbt: the class directories and
the `fullLinkJS` output of each build were copied aside and started with `java` and `node` directly, pinned, so
that the code before and the code after the spike could run in turn.

**Tests.** Every existing headless suite, before and after, from a build without earlier output:

| Row | Suites | Tests | Failed |
| --- | --- | --- | --- |
| Scala.js and JVM together, `master` at `30567b2` | 146 | 2,583 | 0 |
| Scala.js and JVM together, `wl-spikes` at `74539a4` | 146 | 2,583 | 0 |
| of these the JVM rows alone (`testJVM`), at `74539a4` | 60 | 1,128 | 0 |

The 2,583 test names are the same before and after, and none is reported from sbt's cache. The split is the one
the JavaFX plan counts for `master`: 86 suites with 1,455 tests on Scala.js, 60 with 1,128 on the JVM. The
spike's own suites, 80 tests in 8 suites on each row, all green on both:

| Suite | Tests | What it holds |
| --- | --- | --- |
| `HeadOperationModelSpec` | 1 | 40 rounds of 60 random operations over a document with a head, a head part with children and opaque elements. The generator also makes operations the head rules must refuse. Of 2,331 operations 1,409 were accepted and 922 refused: 862 by a head rule, 47 as "the head, like the root, is immovable", 13 as a move into the node's own subtree. After each accepted one: full validation from scratch, a reference model of plain maps, the head in its place, the two trees disjoint, tracked points still valid |
| `StoryCommandModelSpec` | 1 | 30 rounds of 120 random steps through the rich-text commands in the body, in notes and in the header: 876 selections, 2,457 commands (typing, Backspace, Delete, Enter, marks, headings, quotes, breaks, new notes) and 267 undos and redos. After each step: full validation, the head and the sheet untouched, every range in one story, nothing changed outside the story the command was given, and nothing inside a note anchored in that story. No command was refused |
| `FlowSpec` | 11 | `Flow` on the sample with the answers written out, and against its definition (a recursive walk, and `comparePoints` for "before" and "after") on 60 generated documents with notes, quotes, tables and a header: 513 stories, 3,100 runs, every boundary between children. On 40 more, 32,000 pairs of points for `comparePoints` itself against the order of the addresses |
| `StoryEditingSpec` | 17 | the behaviours that follow from "a note is one unit of its paragraph and a story of its own": Backspace and Delete next to a note, Enter in front of it, a range across it, marks that do not reach into it, the start of the document, the header |
| `HeadDocumentSpec` | 18 | what the validator accepts and names, what the operations refuse, the order of points in two trees |
| `HeadJsonSpec` | 10 | the envelope: version 2 with a head and never without, the order of the nodes, unknown nodes under the head |
| `Json2xFixtureSpec` | 19 | 17 documents as the code before the spike wrote them, read and written again byte for byte |
| `UndoCostSpec` | 3 | undo and redo walk the node map of a document of 100,000 nodes zero times |

**The 2.x fixtures.** `FixtureWriter` ran against the classes of the code before the spike (kept from the build
of `cdc8ade`, JVM row) and wrote `Fixtures2x.scala`: the JSON of 17 documents that between them use every
standard node type and every standard mark: paragraphs, the five marks alone and combined, six heading levels,
nested quotes, hard and soft breaks, a thematic break, tight, loose, ordered and nested lists, links, pictures
with and without a size, code blocks, a table with alignments, text outside ASCII and outside the BMP, and a
node of an unknown type kept under the preserve policy. The wire format of `30567b2` is that of release 2.0.0
(`git diff 26f5b26 30567b2`): `DocumentJson` and the core codecs are unchanged, the standard codecs moved without
a change in FX0, the table codecs moved into `TableFormats` in FX2a, and the JSON text layer was split by
platform in FX0. The code after the spike reads each fixture and
writes the same bytes, on Scala.js and on the JVM, and writes the same bytes for the documents built afresh.

**Timings.** `FlowBench` drives the public commands of a session (rich text and history, the default session
configuration) over a generated document of 1,000 and of 10,000 paragraphs (3,496 and 34,913 nodes) and times
each call from outside: the command, the transforms, the commit and the history's bookkeeping. No view is
involved. 200 rounds warm up, 300 are measured; every round leaves the document as it found it, and the bench
checks that. The same bench source was built against the code before the spike (`cdc8ade`) and after it
(`74539a4`), and the two builds ran in turn: on the JVM (Oracle GraalVM 25.0.4.1 with its own JIT) straight on
`java` with the class directories, in Node.js 26.4.0 from the `fullLinkJS` output. i7-14700KF, every run pinned
to the P-cores (affinity 0xFFFF, 16 logical processors), `LOADRUN.lock` held from 09:28:59 to 09:33:45, from
09:43:09 to 09:46:11 and from 09:48:24 to 09:48:56 local time. Microseconds, medians of the 300 calls (600 for
undo); two figures are the lowest and the highest median of the runs: five runs before and two after on the
JVM, two and two in Node.js.

| At 10,000 paragraphs | JVM, before | JVM, after | Node.js, before | Node.js, after |
| --- | --- | --- | --- | --- |
| typing one character in the middle of the document | 32 to 38 | 13 to 14 | 34 to 35 | 16 |
| undo of that keystroke (`DocumentDiff.between`) | 6,890 to 7,060 | 6.3 to 6.7 | 49,600 to 50,900 | 7.5 to 7.6 |
| redo of it | 6,810 to 6,910 | 4.0 to 4.1 | 49,400 to 50,900 | 6.6 |
| Backspace at the start of a run, the run before it in the same paragraph (`previousRun`) | 2,180 to 2,640 | 16 to 17 | 10,800 to 10,900 | 17 |
| Delete at the end of a run (`nextRun`) | 2,170 to 2,530 | 12 | 9,760 to 10,000 | 14 |
| Backspace at the start of the last paragraph (`previousRun` and the join of two blocks) | 2,280 to 2,700 | 203 to 212 | 10,100 to 10,200 | 385 to 393 |
| Enter at the same place (the split) | 174 to 196 | 139 to 150 | 316 to 333 | 247 to 251 |
| a mark switched on over one word (`runOrder`) | 4,940 to 5,730 | 26 to 27 | 19,750 to 19,770 | 28 |
| the mark switched off again | 4,790 to 5,700 | 19 to 21 | 19,760 | 26 |

At 1,000 paragraphs the same actions take after the spike 9, 7, 33, 27, 121, 145, 47 and 41 microseconds on
the JVM and 8, 7, 18, 17, 119, 103, 29 and 28 in Node.js (undo, redo, Backspace, Delete, join, split, mark on,
mark off). What happens inside one paragraph no longer grows with the document. What crosses a top-level block
grows with the root's list of children (F-WL1-12). Before the spike every one of them but the split grew
at least tenfold with the document: at 1,000 paragraphs undo took 540, `previousRun` 175, the join 235 and the mark 340
microseconds on the JVM, and 3,700, 665, 720 and 1,280 in Node.js.

After the spike the 95th percentile at 10,000 paragraphs stays under 60 microseconds for everything inside one
paragraph, and under 340 (JVM) and 570 (Node.js) for the join and the split.

The first run of the day (08:51:50 to 08:54:23) overlapped a build of the JavaFX track on all cores; it is
discarded, as the coordinator asked. At the start of some later runs another process was using more than half
a processor: Windows Defender, a browser, and during the last run Java builds of another session, which keeps
its builds on the E-cores while the lock is held. Repeated runs agree within about 20 %.

**Bundle size.** The three content-profile bundles (`fullLinkJS`, as `tools/measure-editor-bundles.mjs` counts
them), before the spike (a plain copy of `30567b2`) and after it (`6045a6d`):

| Profile | Bytes | gzip |
| --- | --- | --- |
| text | 2,153,364 → 2,192,107 (+1.80 %) | 301,955 → 307,126 (+1.71 %) |
| markdown | 2,772,406 → 2,811,412 (+1.41 %) | 387,135 → 392,367 (+1.35 %) |
| standard | 3,145,363 → 3,194,585 (+1.56 %) | 434,063 → 440,752 (+1.54 %) |

**Findings.**

* **F-WL1-1, the head fits.** A second root is one generalised invariant in the core: six files changed for it
  and two were added. No module above the core had to change to compile, and none of their tests. What walks
  from `rootId` sees what it saw: `inDocumentOrder`, the Markdown and HTML exports, the projection. The head
  rules are structure, not schema, like "one parent per node": the operations keep them by construction and the
  validator checks them. *Decides:* D-WL4 is confirmed.
* **F-WL1-2, what a second tree needs beyond reachability.** Four things the plan did not name. An order for
  points in different trees: a way of child positions does not say which tree it runs through, so
  `comparePoints` puts the body first. A word for the top of a node's tree (`topOf`), since "no parent" no
  longer means "the root". A rule for `Replace`, the one operation that could have turned the head into
  something else. And the head id in the document's equality. *Decides:* rows 3 to 6 of the break list (6.1.1).
* **F-WL1-3, a head is made outside the session.** No operation creates or removes a head, and none can: `Insert`
  refuses a `HeadNode`. Adoption (5.2.2) is therefore `Document.build` over the old nodes and a head, a pure
  function before the session starts, as planned. `Transaction.restore` takes any valid document of the same
  schema, also one with another head; history never produces that, because every snapshot of a session has the
  same head.
* **F-WL1-4, `Flow` is enough for the text walks of the rich-text profile.** Seven moved onto it (6.1.1, row 8).
  For a document without opaque elements the flow of the body is its document order, so nothing changes: all
  existing tests pass. For a document with notes the walks change their meaning in the intended way: a mark over
  a stretch of text does not reach into the notes anchored in it, the caret at the start of a document does not
  land in a note that comes first, Backspace at the start of a note does nothing, and Enter in front of a note
  takes the note along. The API is larger than the plan's list by the functions that start at a boundary between
  blocks, by `runsBetween` and by `isUnit`. *Decides:* D-WL5 is confirmed; 5.2.1 names the additions.
* **F-WL1-5, "isolating" and "opaque" are two properties.** That a story extends `IsolatingElementNode` gives
  what a cell has: no join outwards and no pruning of empty parents past it, and that is right. Three places
  need "opaque" as well, and the spike found each by a failing case. Backspace and Delete next to a note: the
  note goes as a whole, like a picture; without that the key deleted a character on the far side of the note
  and left the note standing. The empty-block test: a paragraph that holds only a note is not empty. And a
  range that leaves a table cell: it takes a note with the text instead of emptying the note and keeping it.
  *Decides:* the wording of 5.2.1; editing asks `Flow.isUnit` where it asked for an atom.
* **F-WL1-6, a caret between two blocks had two faults, both older than the spike.** The command model found
  them in its first run: of 3,600 random steps 28 commands were refused, every one with the selection's focus
  on a boundary between blocks (`Point.Children` of a story's top). Typing there put a run directly under the
  top. The root has no content rule and took it, so 2.x leaves a bare run under the root; a story with a content
  rule refuses the commit, and the keystroke is lost. Enter did nothing there, and the delete keys only removed
  an atom that stood next to it. And the
  block commands took the container for "the block at the caret": `SetHeading` tried to make a heading of the
  root, or of a note, and the commit refused it. Such carets are real: the position mapping leaves one where
  the block a caret stood in is removed. The spike resolves such a caret into the neighbouring block, as a view
  shows it (`TextEditing.runAtEdge`); after that no command was refused. *Decides:* row 9 of the break list, a
  change of behaviour in the content profile.
* **F-WL1-7, a join behind a unit leaves the caret in front of it.** Backspace at the start of a paragraph whose
  predecessor ends with a note joins the two as it should and puts the caret at the end of the last run before
  the note, although the joined text begins behind it. `joinBlocks` does the same behind a picture today. Not
  changed here: it is an existing behaviour and no part of the question. *Decides:* an item for WL1, with a
  test for pictures and for notes.
* **F-WL1-8, version 2 and a head come together or not at all.** An existing test (`DocumentJsonSpec`, "rejected
  by version") pins that an envelope of version 2 is refused with "found 2, supported 1". With the rule
  "version 2 exactly when a head is named" that stays true without touching the test, and the reader is strict
  both ways. `DocumentJson.formatVersion` stays 1; `headFormatVersion` is 2. The nodes of the head are written
  after those of the body, so the body's part of the array is what it would be without a head. *Decides:* 6.2.
* **F-WL1-9, an unknown head part cannot be preserved yet.** Under the preserve policy an unknown node type
  becomes an `UnsupportedNode`. That is no head part, and the core lets nothing else stand directly under the
  head, so a 3.0 reader would refuse a document that a later 3.x wrote with a new kind of head part, which is
  exactly the case the policy exists for. An unknown node inside a story under the head is preserved as
  everywhere else (tested). *Decides:* C-WL8 gains a head-part form of `UnsupportedNode`; the decoder knows the
  head's children and can choose it. The core's rule stays strict.
* **F-WL1-10, "a story needs a block" is one registration per story type.** `RootNeedsBlock` is bound to
  `RootNode`, because a transform is bound to one node type. The spike's `StoryNeedsBlock` is the same rule with
  the node type as a parameter, registered once for notes and once for headers by the extension that
  contributes those types. *Decides:* "generalises to every story" in 5.2.1 means a rule each extension
  registers for its story types, not one rule in the profile.
* **F-WL1-11, C-WL13 is needed, and it is smaller than planned.** Undoing one keystroke at 10,000 paragraphs
  took 6.9 to 7.1 ms on the JVM and 50 ms in Node.js, which is what a browser pays: three frames for one
  Ctrl+Z, and it grows with the document. With the remedy it takes 6 to 8 microseconds on both and does not
  grow. A history entry has kept the nodes its commits changed since 2.0 (`HistoryEntry.changedNodes`, for the
  byte estimate). What was missing is handing them to the restore: one overload each on `Transaction` and
  `TransformScope`, a second `DocumentDiff.between`, and 37 lines in `History`. The entry's nodes are complete
  only for a restore that starts at the entry's other end, so `History` checks that the draft is that very
  document and otherwise lets every node be compared; a commit the history was told to ignore is such a case,
  and it is tested. *Decides:* C-WL13 is part of WL1 (5.11, 6.1).
* **F-WL1-12, what stays linear is looking a node up among its siblings.** The first timing run after the move
  showed the walks 10 to 50 times faster and still growing with the document. Three causes, all removed. The
  walk built its levels up to the root before it took a step, and so looked the paragraph up among the root's
  10,000 children to find a neighbour inside it; now it learns a level above only when it leaves the one below.
  Its iterators looked one element ahead, which left the paragraph whenever the neighbour was its first run;
  now they step when asked. And `comparePoints` built both points' addresses up to the root, twice through the
  root's children for a comparison of two points in one paragraph, three comparisons per mark toggle; now it
  compares the two where their ways part. What remains is honest: a walk that leaves a top-level block looks
  through the root's child list once, and inserting, removing or moving a top-level block copies that list. At
  10,000 paragraphs that is the 0.2 to 0.4 ms of the join and the 0.14 to 0.25 ms of the split. *Decides:*
  WL1's acceptance sentence "no longer scale with the document" holds for the number of nodes and needs the
  qualifier "but with the length of one child list"; a position index for long child lists, which the core's
  design allows as a cache, is the remedy if a document ever needs it.
* **F-WL1-13, four more modules walk text on their own.** `Tables.firstRun` and `lastRun` and the empty-block
  test of `TableEditing.placement` scan a subtree and would enter a note in a cell. `CompositionRegion` (input)
  takes "the child of the root that contains the node" for the block to protect, which is the whole body block
  around a note and, under the head, the whole host as its fallback. The highlight scheduler walks `inDocumentOrder` and would
  miss a code block in a header. The clipboard's fragment code and `DomPositionMap`, the recovery controller
  and the hydration assume the root as the one mount. None is wrong for a document without stories, and none
  was changed. *Decides:* a new row C-WL16 in 6.1 for the headless ones and the walks; the mounts are C-WL10
  and C-WL11 as planned.
* **F-WL1-14, a range across two stories is valid for the core.** `RangeSelectionMapper.validate` checks that
  both points exist; stories are known to the rich-text profile only. The commands never produced such a range
  from a selection inside one story, in the body, in a note or in the header (3,600 steps), and
  `Flow.inOneStory` is the test. *Decides:* the rule needs a home in WL1: the browser's selection port clamps
  (C-WL11), and a pre-commit rule of the rich-text profile is the safety net for selections set by code. Not
  built here.
* **F-WL1-15, the bundle budget is tight.** The head, `Flow` and the undo remedy alone cost the content-profile
  bundles 1.4 to 1.8 % (1.3 to 1.7 % after gzip), more than half of the 3 % that 6.2 gives the whole
  foundation, before `FormatSet`, the mark descriptors and the typed presentation exist. *Decides:* WL1 either
  finds the bytes (six new violation classes and a walker with its own iterators are the obvious places to
  look) or the owner is asked for a larger budget when WL1 starts. *Decided on 2026-12-15:* the owner doubled
  the budget to 6 % (6.2). The 1.4 to 1.8 % measured here are less than a third of it.
* **F-WL1-16, evidence needs an LF checkout and a clean build.** A worktree made under `core.autocrlf=true`
  fails five test tasks of an untouched `master`: multi-line string literals in test sources get CR LF. The
  worktree was checked out again with LF, as CI and the JavaFX track's gate have it. And after the sources had
  changed back, sbt kept a stale Scala.js link output for two projects until `target` was deleted. The counts
  above are from builds that started without a `target`.

**Not done, not verified.**

* TASTy-MiMa against 2.0.0 was not run: the break list of 6.1.1 comes from reading the diff, and from the fact
  that every module compiles against the changed core without an edit.
* The browser suite (Playwright, 939 tests in three engines) was not run for S-WL1. It ran with S-WL2, on this
  branch: all 939 pass (appendix F).
* Nothing was run on JavaFX. `ember-view` and `ember-fx` are uncommitted work of the JavaFX track in the main
  tree and are not on this branch.
* No view shows a note or a head. The spike is headless: what a note looks like, and how a projection mounts at
  a story, are C-WL10's.
* `FormatSet`, mark descriptors, `MarkOff` and the rest of C-WL2, C-WL3 and C-WL6 were not part of the spike;
  D-WL1 and D-WL2 are as open as they were.
* The timings are of the model alone, on one machine.

## Appendix F. Spike S-WL2: evidence (2026-12-15)

Built in the same worktree and on the same branch as S-WL1, in one local commit, `b7bd2bc`: a throwaway module
`ember-page-spike` (Scala.js only, not published, not aggregated by the root) and one line group in
`build.sbt` to declare it. No existing source file was changed. The main working tree was read and not touched,
but for this file. Nothing was pushed.

**The question.** Does option P3 hold in Chromium, Firefox and WebKit: page boxes inside the one editable host,
fragments in document order, and a paragraph that crosses a page edge as two fragment elements with its text
divided between them? **Yes, in all three**, with the rules below. P2 is not needed as a fallback anywhere.

**What was built.**

| Part | Lines | How |
| --- | --- | --- |
| `Composer` | 167 | pure: units with heights in, pages with fragments out. A break falls between two units or two lines; a paragraph leaves two lines and takes two along (orphans, widows); a heading goes with what follows it; a table row is never divided. It asks for the lines of a unit only where a page edge falls into one. Not incremental: it composes from the first unit every time |
| `PageView` | 1,457 | the DOM: page boxes (A4 at 96 dpi, margins of one inch, a header and a footer that are `contenteditable="false"`) in the one host; in each body the unit elements in document order, inside shells for list, item and table that each page repeats; a paragraph on two pages as two `<p>` with one span per run and part. The measurer: element rectangles, `Range.getClientRects()` for lines, a halving search over character rectangles for where a line begins, a measure box for a paragraph on two pages. The patch: pages whose fragments differ from the composer's are set in order, two at once and the rest in slices of 8 ms. The position map: model point to DOM place and back, over parts |
| `PageInput` | 492 | the editable host as an event source, as Ember has it: `beforeinput` is cancelled and answered with a command (through Ember's `BeforeInputAdapter`); the caret keys and the mouse stay native and the DOM's selection is read into the document; a composition is left alone and read back when it ends; an input without `beforeinput` is read back; copy and cut take their text from the document |
| `SpikeDocument`, `PageStyle`, `PageSpike` | 452 | a generated German document (per section a heading and seven paragraphs with bold and italic runs, a list of four items every fourth section, a table of four rows every sixth, seeded); the style sheet; what the demo page and the checks call |
| `browser/` | 1,737 in checks | a demo server (`server.mjs`, port 4189, no dependency), seven Playwright files, a timing run and a spell check probe |

The spike does not use Ember's own browser projection. It has a view and an input layer of its own over the
same session, the same commands, the same `Point` and the same `BeforeInputAdapter`. So what it shows is this:
the model, the commands and the selection need nothing new for fragments, and what C-WL10 and C-WL11 have to
build is what `PageView` and `PageInput` do.

**Commands**, in the worktree:

```
sbt --server "ember-page-spike/Test/testOnly *"      the composer's tests, on Node.js
sbt --server "ember-page-spike/fullLinkJS"           the demo, into target/ember-page-spike
node ember-page-spike/browser/server.mjs             then http://127.0.0.1:4189/?pages=10

cd ember-page-spike/browser
EMBER_FIREFOX_CHANNEL=moz-firefox npx playwright test --trace off
EMBER_FIREFOX_CHANNEL=moz-firefox npx playwright test --config timing.config.mjs --trace off
EMBER_FIREFOX_CHANNEL=moz-firefox node spell-probe.mjs firefox
```

The Playwright runner and the browsers are the ones the repository's own suite uses (`@playwright/test`
1.63.0). The worktree had no `node_modules`: for the runs a directory junction `ember-page-spike/browser/node_modules`
pointed at `ember-integration/browser/node_modules` of the main tree, read only, and was removed afterwards.
Nothing was installed. The demo server needs none of it.

**Engines.** Chromium 153.0.8010.12 (Playwright's headless shell), Firefox 162.0 (the installed release,
driven over WebDriver BiDi through the channel `moz-firefox`, as the repository's suite does on this machine),
WebKit 26.6 (Playwright's build for Windows, which is not Safari).

**Tests.** The composer: 13 tests on Node.js, with fixed metrics, among them 300 rounds of random units that
check every page for overflow, order, completeness and the rules. In the browsers: 63 checks per engine, run
with three workers in 54 s. 159 passed and 30 were skipped: the 15 that drive Chromium's own input-method
pipeline through the DevTools protocol run in Chromium only.

| File | Checks | What it holds |
| --- | --- | --- |
| `layout.spec.mjs` | 8 | one editable host with page boxes and nothing editable nested; a paragraph on two pages is two elements, its text divided at a line start, no indent on the continuation, the first ending at the bottom of its page and the second beginning at the top of the next; no heading last on a page, no row divided, a shell per page for a list or table that crosses; justified text; loading in slices; skipped pages |
| `editing.spec.mjs` | 13 | typing in either part and at the edge from both sides; Backspace and Delete at the edge take a character and not a page break; Enter at the edge and the join back; text that grows by six lines and shrinks again; undo to the start and redo, by the keyboard; bold over both parts; a list item and a table cell; a page far off screen; and that a keystroke leaves both elements and every text node of the paragraph in place |
| `caret.spec.mjs` | 10 | left and right over the edge; up and down between the last line of a page and the first of the next, inside a paragraph and between two; Home and End; Shift with the caret keys; Ctrl+A; typing over a selection of several pages |
| `mouse.spec.mjs` | 3 | click, Shift+click, a drag across the edge and a drag over pages; double and triple click; clicks beside the text |
| `clipboard.spec.mjs` | 5 | copy across the edge and over pages, cut and paste back, a paste of several lines at the edge, a correction from the spelling menu (`insertReplacementText` with the browser's target range) in either part |
| `composition.spec.mjs` | 24 | the protocol of a composition at both sides of the edge, over a selection, and one that outgrows the page; in Chromium the engine's own pipeline for the same, with and without the key that starts it, on screen and off |

**The repository's own browser suite**, which S-WL1 had left for this spike: `ember-integration`, 939 tests in
the three engines, run on the branch with the core as S-WL1 changed it (head, `Flow`, the caret repairs, the
undo remedy). All pass. The run itself gave 936 passed and 3 failed in 3.1 minutes; the three are one test in
three engines that reads `target/editor-metadata`, which `scalajs-ember-integration/editorMetadata` writes and
the run had not made; after that step the test's file passes, 9 of 9. The suite ran on port 4288 through copies
of its server and its configuration that were not committed, so that it could not meet a run of the main tree
on 4188. (A first attempt on port 4190 failed for a reason of its own: Firefox and WebKit refuse that port.)

Most checks run twice, for the **two kinds of edge**: inside a run, where one run of the document is shown by
two spans and one offset is two places in the DOM, and at a run boundary, where each page has its own runs.
The first split paragraph of the generated document happens to break at a run boundary; the first version of
the checks tested only that and missed a fault in the kind that matters more.

Every check that edits ends with the same five conditions (`expectSound`): each block shows the document's
text; each unit is in the DOM once, in document order, its parts side by side and their ranges adding up; what
the composer was told of each unit's height is what its elements have; no page holds more than its body, and
each part of a split paragraph has the lines and the height the composer counted; and **the pages equal the
pages a fresh layout of the same document gives**. That last one was added late and failed twelve checks at
once: it is the one that finds state left over from the way a document came about.

**What the engines agree on.** The generated document comes out with the same page count and the same split
paragraphs in all three: 10 pages with 4 paragraphs on two pages, 30 with 16, 99, 301. Georgia at 15 px breaks
the same lines in each. The same keys give the same offsets: up and down keep the column within one pixel and
come back to the offset they left; Home and End stay on their line; a drag from one part into the other
selects the same 110 characters; undo restores the same pages.

**Timings.** i7-14700KF, every run pinned to the P-cores (affinity 0xFFFF), `LOADRUN.lock` held from 11:30:50 to
11:33:38 local time for the run reported here (earlier runs of the same kind, which led to changes, held it
from 11:19:35 to 11:20:00, 11:20:31 to 11:22:00, 11:23:26 to 11:26:10 and 11:27:32 to 11:28:00). One engine
after the other, headless, a viewport of 1280 by 800. The clocks are in the page. Firefox and WebKit give
`performance.now()` in whole milliseconds. The document sizes are 10 pages (76 units), 99 pages (772) and 301
pages (2,328).

Typing 49 characters in the middle of the document, twice. The time of the `beforeinput` handler from its
first line to its last: the command, the commit, the view's writes and the layout its measuring forces.
Milliseconds, median and worst:

| Pages | Paragraph | Chromium | Firefox | WebKit |
| --- | --- | --- | --- | --- |
| 10 | on one page | 1.0 / 7.3 | 1 / 4 | 1 / 7 |
| 10 | on two pages, typing before the edge | 2.9 / 4.1 | 1.5 / 4 | 2 / 6 |
| 10 | on two pages, typing behind the edge | 2.0 / 3.6 | 2.5 / 5 | 2 / 6 |
| 99 | on one page | 0.9 / 2.6 | 1 / 4 | 1 / 5 |
| 99 | on two pages, before the edge | 2.7 / 6.1 | 2.5 / 7 | 2.5 / 20 |
| 99 | on two pages, behind the edge | 3.4 / 9.2 | 1 / 5 | 3 / 8 |
| 301 | on one page | 1.6 / 7.7 | 1 / 4 | 1 / 7 |
| 301 | on two pages, before the edge | 5.6 / 7.7 | 4.5 / 10 | 5 / 15 |
| 301 | on two pages, behind the edge | 3.6 / 22.4 | 3.5 / 23 | 4.5 / 12 |
| 301, no `content-visibility` | on one page | 6.8 / 15.4 | 1 / 8 | 1 / 9 |
| 301, no `content-visibility` | on two pages, before the edge | 9.3 / 21.4 | 4 / 10 | 5 / 10 |
| 301, no `content-visibility` | on two pages, behind the edge | 10.1 / 22.0 | 4 / 20 | 5 / 13 |

Of the handler's time nearly all is the view's. In Chromium at 301 pages, for the paragraph on one page: 1.0
of 1.6 ms, of which measuring 0.2 and writing the selection 0.5; for the paragraph on two pages 3.2 to 5.1 of
3.6 to 5.6 ms, of which the measure box 1.0 to 1.6. The rendering that follows the handler, from the next
animation frame to the task after it, has a median of 0.8 to 1.8 ms in Chromium and of 0 to 1 ms in Firefox
(worst 19 and 129 ms). WebKit's frame clock ticks every 30 ms under automation and gives no such figure.

Loading, six times per size. "First page shown" is from the start of the navigation to the first animation
frame after the first 120 units stand in page boxes; it contains fetching and compiling the 2.2 MB module.
"All pages" is from the start of mounting to the last page box. Milliseconds, median and worst:

| Pages | | Chromium | Firefox | WebKit |
| --- | --- | --- | --- | --- |
| 10 | first page shown | 60 / 86 | 98 / 178 | 103 / 127 |
| 10 | all pages | 9 / 22 | 10 / 22 | 18 / 25 |
| 99 | first page shown | 83 / 109 | 121 / 155 | 144 / 152 |
| 99 | all pages | 77 / 96 | 116 / 130 | 200 / 220 |
| 301 | first page shown | 124 / 143 | 147 / 183 | 170 / 202 |
| 301 | all pages | 328 / 335 | 395 / 421 | 858 / 874 |
| 301, no `content-visibility` | first page shown | 134 / 150 | 160 / 179 | 171 / 235 |
| 301, no `content-visibility` | all pages | 333 / 358 | 361 / 389 | 907 / 939 |

Changes that move pages, in the middle of the document, handler time in milliseconds, median and worst of six:

| Pages | | Chromium | Firefox | WebKit |
| --- | --- | --- | --- | --- |
| 10 | Enter, Backspace | 3.2 / 7.9, 4.1 / 7.3 | 3 / 8, 3 / 5 | 4 / 10, 3 / 6 |
| 99 | Enter, Backspace | 8.8 / 17.6, 7.7 / 16.1 | 5 / 7, 4.5 / 7 | 5 / 11, 4.5 / 7 |
| 301 | Enter, Backspace | 14.5 / 30.3, 13.0 / 21.2 | 11 / 30, 11.5 / 23 | 10.5 / 22, 12 / 16 |

At 301 pages every page stood again 17 to 23 ms after the key (medians; the figure contains the test driver's
round trips). A paste of twelve paragraphs in the middle, which moves all 138 pages behind it by half a page,
took 157 to 161 ms in Chromium, 184 to 205 in Firefox and 255 to 265 in WebKit, and the last page stood after
0.21, 0.36 to 0.39 and 0.53 s. The spike makes 24 commits of it and composes from the first unit after each;
one transaction and an incremental composer is what WL5 builds. Undoing it, one step: 4 to 14 ms.

**Findings.**

* **F-WL2-1, P3 holds.** One `contenteditable` host; page boxes as its children; their chrome not editable; in
  each body the fragments in document order; a paragraph on two pages as two elements whose texts add up to the
  paragraph's, divided where a line begins. In the three engines the second element begins at the top of its
  page's body within half a pixel, the first ends less than a line above the bottom of its body (less than two
  where a line went along for the widow rule), each part has exactly the lines the composer gave it, and its
  height is the composer's within a pixel. *Decides:* D-WL12 for the browser; no P2.
* **F-WL2-2, the lines of the parts are the lines of the whole.** A paragraph laid out whole and the same
  paragraph as two elements break at the same places, in every case the checks made, and the pages after any
  sequence of edits are the pages of a fresh layout. `text-wrap-style: stable` is declared; nothing here told
  its effect apart from that of plain greedy breaking.
* **F-WL2-3, one offset, two places.** Where a run crosses the edge it has a span on each page, and the offset
  at the edge is the end of the one and the start of the other. `Point.Text` carries an affinity; "before"
  means the end of the last line on the page, "after" the start of the first line on the next. Typing,
  Backspace, Delete and Enter are right from both places, because the commands see one offset. Reading the
  DOM's selection gives "after" exactly for offset 0 of a span that does not begin its run. *Decides:* the
  shape in 5.7.4 and C-WL11: a view per block with parts, a span per run and part with its range, the affinity
  as the tie-break. No new concept above the view.
* **F-WL2-4, the caret keys can stay native.** Up, down, Home, End and their Shift forms behave at a page edge
  as between two lines, in the three engines; the column drifts by one pixel. Left and right stop twice at the
  edge, once at each of the two places, in all three. *Decides:* no visual-line logic of Ember's own in the
  browser; XT-WL6 is withdrawn; the extra stop may be taken out at the key.
* **F-WL2-5, the mouse needs two corrections.** Click, Shift+click and drags are right. A triple click selects
  from the edge to the end of the paragraph, the 96 characters of the part on that page out of 357, in
  Chromium and WebKit: the engine's "paragraph" is the element. A click beside the text lands where each engine
  likes. In the gap between two pages: on the first line below (Chromium, WebKit) or on the last line above
  (Firefox). On a page's header: nowhere, the caret stays. In the left and right margin: at the start and at
  the end of the line. WebKit gave these answers in one run and others in the run before: the first line of the
  page for the header, the line above for the left margin, the start of the line for the right one. All of it
  leaves the document sound.
  *Decides:* the page view answers a triple click and a click outside a body itself (WL5). Double and triple
  clicks could not be produced in the installed Firefox by the driver; they are part of the hand test.
* **F-WL2-6, the DOM's text of a selection has a break at the edge.** `Selection.toString()` over the edge
  gives a line break in the middle of the paragraph: two line feeds in Chromium, two CR LF in Firefox, one line
  feed in WebKit. Copy and cut from the document give the paragraph in one piece. *Decides:* nothing new for
  the clipboard, which reads the model; but anything that would read text from the DOM is wrong in the page
  view, and the browser's own find-in-page does not find a phrase across an edge.
* **F-WL2-7, the justified line before an edge.** With `text-align-last: justify` the last line of the first
  part ends 3.3 px (Chromium) and 3 px (Firefox) before the right edge, one space at 15 px; in WebKit it is
  flush. The space at which the paragraph's line broke is the last thing in the element; inner lines hang it,
  the last line of a block does not. Two remedies were tried. A span that lets that space collapse: flush in
  Chromium and Firefox, 3.3 px short in WebKit, and Chromium's input method deletes the collapsed space from
  the document when it composes next to it. Rejected. A generated full-width box after the text, which takes
  the last line for itself at no height: flush in all three, the same page layout as unjustified text, nothing
  in the DOM. Taken (5.7.4).
* **F-WL2-8, compositions.** At a caret, on either side of either kind of edge, a composition is harmless: the
  view writes nothing while it runs (the page counters stand still, the two elements and their spans are the
  same objects), the composed text shows in the part where the caret was, and at the end the document takes it
  as one replacement and one step of history. This holds for the protocol in the three engines and for
  Chromium's own pipeline. A composition that makes the paragraph longer than the page shows in the bottom
  margin and is fragmented when it ends. Over a selection across the edge it is different. Left to itself
  Chromium joins the two elements; where the text behind the selection begins with a space it turns that space
  into U+00A0; and on pages off screen it writes outside every block and tells no end. The remedy is to remove
  the selection through the document at the key that starts the composition (key code 229, which comes before
  `compositionstart`), so that the engine finds a caret. That is right on screen, for both kinds of edge. Doing
  the same inside `compositionstart` is wrong: Chromium then puts the composed text into a text node of its own
  under the page box and sends no `compositionend`. *Decides:* the four rules of 5.7.4. One case is open, see
  F-WL2-9.
* **F-WL2-9, `content-visibility: auto` is worth having and has to be left alone.** Worth: in Chromium at 301
  pages writing the selection costs 0.5 ms with it and 6 to 7 ms without, so a keystroke costs 1.6 against 6.8
  ms; Firefox and WebKit show no difference, and loading is the same either way, since every unit is measured
  once. Three things went wrong around it, all in Chromium. (a) A rectangle read in a skipped page is not to be
  relied on: after `getComputedStyle` of an element in one skipped page and two rectangle reads in another, the
  next `getBoundingClientRect` of the first came back empty, and right the time after; in WebKit a range read
  before any element of a skipped page gave one rectangle where it gives four once an element has been read.
  (b) The view first took a page out
  of `auto` while it read and gave it back after. An input method that started in the same frame on that page
  wrote outside every block. (c) The view then kept the pages of the selection out of `auto` by a class. The
  class moves with the caret, and ArrowUp into the page that had just lost it jumped to the top of the
  document. Both are switched off in the spike and kept behind `?force=` and `?pin=`. What stays without a
  remedy: an input method that starts over a selection on pages that are off screen, right after the document
  removed the selection, loses its text in Chromium 153 (the editor stays sound and hears the next key); with
  `?skip=0`, no `content-visibility`, the same case is right. *Decides:* the rules in 5.7.3 and 5.7.4; the
  open case goes to WL5 with two candidates (patch only text and move no element until the composition has
  ended; or keep the pages of a selection that is at rest out of `auto`).
* **F-WL2-10, a paragraph on two pages is measured elsewhere.** The first view joined the two elements in the
  page, measured, and divided them again: at every key in such a paragraph an element left the DOM and a new one
  came. The selection had to be put back each time, the continuation lost whatever the browser had hung on its
  text nodes, and it fed finding F-WL2-9 (b). The measure box costs 1.0 to 1.6 ms per key in a paragraph on two
  pages, and afterwards a keystroke moves no element and replaces no text node there (checked by identity,
  for both kinds of edge, in the three engines). *Decides:* the second rule of 5.7.3.
* **F-WL2-11, patch little, and mind the selection.** Setting a page by emptying its body and filling it again
  moved every element of two pages at each key in a split paragraph. The patch now walks the wanted children
  against the present ones and moves only what differs, the page behind first. And the slices that patch later
  pages run after the commit: a click that falls between the commit and a slice, or a caret in a paragraph a
  slice moves, was lost until the slices read the DOM's selection before they write and wrote the document's
  back after. *Decides:* part of the view's contract (5.7.4, C-WL10).
* **F-WL2-12, input without `beforeinput`.** Playwright's `insertText` in the installed Firefox changes the
  DOM and sends `input` alone. The document then lacked the character. The spike reads such an input back as
  it reads a composition: the text all parts of the block show against the text the document has, as one
  replacement. *Decides:* Ember's native input path (§15.2 of the editor's plan) must compare a block's text
  over all its parts; C-WL11.
* **F-WL2-13, the spell check could not be seen.** None of the three browsers marks a word under automation on
  this machine: the probe compares a screenshot of a wrongly spelt word with the spell check on and off, and
  no pixel differs, in Chromium (headless shell, and the full build with a window), in the installed Firefox
  (which has no dictionary folder) and in WebKit for Windows. What is checked is what the marks depend on: the
  host has `spellcheck`, a keystroke leaves the text nodes of both parts in place, and a correction that
  arrives as `insertReplacementText` with the browser's target range replaces the right word in either part.
  *Decides:* the spell check is part of the hand test.
* **F-WL2-14, lists and tables.** A list or a table that crosses an edge has a shell on each page; the item
  that continues shows no second marker; a row stays whole and its cells keep their widths (`table-layout:
  fixed`). Typing in an item and in a cell next to an edge re-flows soundly. Ordered lists, repeated header
  rows and a row taller than a page were not in the document.
* **F-WL2-15, what is the spike's and not the design's.** The composer runs from the first unit after every
  change of structure and the view walks all units then; that is the 10 to 15 ms of Enter at 301 pages. The
  search for the first stale page looks at every page. A paste is as many commits as it has lines. Before a
  fix late in the spike the view also built a set of all units at every keystroke, which made typing 5 ms at
  301 pages. None of this is in the way of the plan's incremental composer; the figures above are what remains
  without it.

**The owner's hand test.** What no machine here could do. In the worktree:

```
sbt --server "ember-page-spike/fullLinkJS"        only if target/ember-page-spike is gone
node ember-page-spike/browser/server.mjs
```

and then `http://127.0.0.1:4189/?pages=10` in the browser of daily use, and in a second engine. The dark bar
shows the page count, the selection as block and offset, the time of the last input, and a check that compares
document and display four times a second: green, or the first deviation in red. The panel at the lower right
logs compositions. The first paragraph on two pages ends page 1 ("… Wahrheit Dokument Taste für.") and begins
page 2 ("Genau Satz geteiltem …"); the second ends page 3.

1. Dead keys, at the end of the last line of page 1 and at the start of the first line of page 2: `´` then `e`,
   `^` then `o`, `` ` `` then `a`, `´` then space. Each character where the caret was; the check stays green.
2. A Japanese input method (Windows: Microsoft IME, Win+Space), at the same two places and in the paragraph that
   ends page 3: type `nihongo`, convert with space, accept with Enter; once more and leave with Escape. While it
   runs nothing jumps and the candidate window sits at the caret; a long composition may run into the bottom
   margin; after Enter the text is in the paragraph, the pages re-flow, the panel shows "composition starts"
   and "composition ends", the check stays green.
3. The same over a selection: select from the last word of page 1 into the first word of page 2 with
   Shift+ArrowRight, then type with the input method. The panel shows "the selection was removed before the
   composition (keydown)". Once more after scrolling the selection out of sight (the open case of F-WL2-9).
4. Selection across pages: drag from the middle of page 1 into page 2; Shift+click; Shift+ArrowDown over the
   edge; Ctrl+A. Copy and paste into a plain editor: the paragraph across the edge is one line.
5. Double click a word next to the edge, triple click in the part on page 2 (F-WL2-5 says what to expect).
6. Spell check, in a browser that has a German dictionary: a wrongly spelt word at the end of page 1's last line
   and one at the start of page 2's first. Both get their wavy line; typing elsewhere in the paragraph does not
   make the lines flicker; a suggestion from the context menu replaces the word and the check stays green.
7. "Blocksatz" in the bar: the last line of page 1 reaches the right edge like the lines above it.
8. `?pages=300`: type in the middle; the bar shows the handler's and the frame's time.

**Result of the hand test.** The owner did this hand test on 2026-12-15 and reported at about 14:26 local time
(in the project chat, relayed by the coordinator) that he found no fault: "Handtests durchgeführt. Nun fehlt aber
noch etwas oder?". Which engines and which of the
eight steps he ran is not recorded here; a fault found later is a finding of WL5.

**Not done, not verified.**

* A real input method in Firefox and in WebKit, dead keys in any engine, the spell check: the hand test above,
  done by the owner on 2026-12-15 without a fault, and not by a machine.
* Safari. Playwright's WebKit for Windows shares the engine and not the platform's text input.
* Touch, a phone, the on-screen keyboard; zoom; a font that arrives late; right-to-left text.
* Headers and footers that can be edited, notes, sections, columns, repeated header rows, a row that splits:
  the spike's composer has four rules and one story.
* The browser's find-in-page, the accessibility tree and a screen reader over fragments.
* Print: the style sheet has the rules for it and nothing looked at the result.
* `Element.moveBefore`, which the patch does not use.
* The timings are of a headless browser driven by a test runner, on one machine, with a composer that is not
  incremental.

## Appendix G. Spike S-WL4: evidence (2026-12-15)

Built in the same worktree and on the same branch as the two spikes before it, in two local commits: `18fae7e`,
the readers and the census of the owner's folder, and `b6d1278`, the census of two public corpora and what
their files changed in the reader. The module is `ember-docx-spike`, a throwaway cross module for Scala.js and
the JVM, not published and not aggregated by the root, with its declaration in `build.sbt`. It depends on
nothing, not on Ember either. No existing source file was changed, and the main working tree was not touched
but for this file. Nothing was pushed.

**The questions.** Do an own container reader and an own XML reader hold on both platforms, under limits, and
against hostile files? **Yes**: on fixtures made by hand, and on 1,673 public test files, some of which exist to
break readers. How large is the part of the format that real documents use? **Answered for coverage, not for
frequency.** The 1,650 documents that were read use 882 element names, 484 of them in WordprocessingML's own
namespace, and a tenth or more of a public set uses 169 of those. How often a construct occurs in documents that
people write, the public sets cannot say, and the owner's folder holds two documents.

**What was built.**

| Part | Lines | How |
| --- | --- | --- |
| `ZipArchive` | 185 | the part of ZIP that a package uses, read from memory. The central directory is the truth for names, sizes and checksums; local headers are only walked over. Stored and deflated entries; Zip64, encryption, an archive on several disks and every other method are refused by name, and so is an OLE compound file, by its first eight bytes. Opening inflates nothing. Reading an entry checks its length and its CRC-32 (own, 22 lines) |
| `DeflatePlatform` | 41 and 64 | the seam: `java.util.zip.Inflater` on the JVM, `DecompressionStream("deflate-raw")` on Scala.js. Both are told how many bytes the directory names and stop at the first byte beyond: the JVM by a one-byte probe, the stream by cancelling its reader |
| `Step` | 33 | what a read returns on both platforms: a `Future` of either an error or the value. On the JVM it is complete when it returns; in the browser it is not |
| `XmlReader` | 411 | a strict XML 1.0 pull parser over a string, with namespaces: start, end and text events with expanded names. `<!DOCTYPE` ends the parse; the five entities of XML and character references are all there is; nothing is fetched because there is nothing to fetch with. Checked: one root, matching tags, unique attributes also across two prefixes of one namespace, declared prefixes, the rules for `xml` and `xmlns`, legal characters and surrogate pairs, `--` in comments, `]]>` in text, the declaration's version and encoding. Limits on depth, on the attributes of one element and on the length of a name. No recursion: a hundred thousand open elements end as an error and not as a stack overflow |
| `OpcPackage`, `PartName` | 282 | part names by their grammar (ECMA-376 part 2) and never as paths; an item whose name could be taken for a path ends the read, one whose name merely is no part name is passed over (F-WL4-9); content types by override and by extension; relationships with their targets resolved against the source part; the main document through the `officeDocument` relationship, transitional or strict. An external target is kept as text and never followed |
| `Wml`, `DocxText` | 148 | namespace to the prefix the standard uses; the kind of a part by its content type, taken exactly (F-WL4-10); and the least a reader of documents does, the paragraphs of the main part as text |
| `Census`, `CensusMain` | 354 and 98 | see below |
| `ReadError`, `ReadLimits`, `Utf8`, `Ascii` | 138 | errors that name a kind and never quote the file; the limits; strict UTF-8; case mapping of A to Z |

The reading layers without the census are 1,324 lines, the tests 1,189.

**Commands**, in the worktree:

```
sbt --server "ember-docx-spike/Test/testOnly *"       on Scala.js, in Node.js
sbt --server "ember-docx-spikeJVM/Test/testOnly *"    on the JVM
sbt --server "ember-docx-spikeJVM/runMain ember.docxspike.CensusMain <folder>"
```

**Tests.** 55 tests in 4 suites, green on Scala.js (Node.js 26.4.0, which has the Compression Streams API) and
on the JVM (Oracle GraalVM 25.0.4.1). Every fixture is written by hand in the test sources, byte by byte for
the archives, so that a test can put a lie into any field. No document of anybody's is a fixture: not the
owner's, and none of the public ones either. What a public file taught the reader is in a fixture made by hand.

| Suite | Tests | What it holds |
| --- | --- | --- |
| `ZipArchiveSpec` | 16 | stored and deflated entries, an empty one, a directory entry, an archive comment; deflate data written bit by bit with the fixed codes against the platform's inflate; what is not an archive, and an OLE compound file by its name; Zip64, several disks, encryption, other methods; a directory that does not add up (count, duplicate names also by case, sizes, names that are empty, not UTF-8 or hold a control character); the limits; the bombs; entries that are not what the directory says (length, checksum, broken data, a local header that is not there) |
| `XmlReaderSpec` | 17 | the events of a part with namespaces, entities, character references outside the BMP, CDATA, comments, instructions, a byte order mark; line ends and attribute values normalised; scopes of declarations; 140,002 events of a large part; and 69 texts that must be refused, each for its own reason |
| `OpcPackageSpec` | 16 | the part name grammar with 16 names that could be taken for paths and 6 that merely are no part names; relationship targets resolved, nine that leave the package and three that dangle; a document made by hand opened, its relationships read, its paragraphs given as text, also with Word's trash item and a picture with a space in its name beside it; the hostile packages; a package of another kind |
| `CensusSpec` | 6 | the counts of the hand-made document, table by table; that the report holds no text, name, author, style name, address or custom element of it; that a refused document counts under the kind of its refusal and leaves nothing else behind; that a document embedded in a document is not taken for a part of it |

The hostile fixtures, all refused, on both platforms:

| Fixture | Refused as | When |
| --- | --- | --- |
| a decompression bomb that says how large it is: 5.2 MB of zeros in 32.5 KB, 159 to 1 | the ratio limit; with that limit lifted, the size limit | on opening, before anything is inflated |
| the same bomb declared as 1,000 bytes | a length that is not the directory's | while inflating, at byte 1,001 |
| sixty entries of 258 KB of zeros each, every one below the floor of the ratio limit | the limit on all entries together | on opening |
| more entries than allowed | the entry limit | on opening |
| `<!DOCTYPE …>` in the main part, in the content types and in the relationships; with an internal subset, with `SYSTEM`, with a parameter entity, and the "billion laughs" | a document type declaration | at the declaration: nothing behind it is read |
| `&ext;` with no declaration at all, in text and in an attribute | an entity that is not one of the five | at the reference |
| entries named `../evil.xml`, `word/../../evil.xml`, `word\evil.xml`, `/absolute.xml`, `C:/evil.xml`, `word/%2e%2e/evil.xml`, `word/evil.xml.`, `[trash]/../evil.xml` | a part name with a dot segment, a backslash, a leading slash, a drive, an escaped dot, a final dot | on opening the package |
| a relationship whose target is `../../../windows/win.ini` | a target that leaves the package | when the relationships are read |
| Zip64 markers, an encrypted entry, a second disk, compression methods 9, 12 and 14 | each by its name | on opening |
| a main part in ISO 8859-1, and one in UTF-16 | not UTF-8; an encoding the reader does not take | when the part is read |

**The census, and how it kept to its rules.** `CensusMain` walks a folder and hands every `.docx` to `Census`
as bytes read into memory. It opens no file for writing and writes nothing anywhere; a file the cloud holds
only a placeholder of is not read; an owner file of Word (`~$…`) is not a document. `Census` counts, per
document and in total: the kinds of parts by content type; the names of elements and attributes in the parts
that hold WordprocessingML, by the standard's prefix for their namespace; and four closed sets of kinds
(sections, the first word of a field instruction if it is one of 85 field names, revisions, drawings). An
element or attribute of a namespace that is not on its list is counted without its name, and so is a name that
does not look like a schema's. It reads no text but the first 64 characters of a field instruction, keeps no
attribute value but a keyword of those closed sets, and no name of a part, a style or a font. What it prints is
counts; a document it cannot read is counted under the kind of its error, and errors quote nothing. A test
holds all of this against a hand-made document with names, an address and an author in it. Nothing of the
owner's two documents is in the repository, in a fixture, in this plan or in a kept log, beyond the aggregates
below; the log of each run over them was deleted once its figures stood here. For a corpus of public files
`CensusMain` has one more option, `--explain`, which prints for a refused document the kind and the start of
the file's SHA-256, so that the file can be looked at. It was never used on the owner's folder.

### G.1 The three corpora

**The public sets show coverage, not frequency.** They are test data. Each file is there because it holds
something a program once got wrong, often something rare, often alone in an otherwise empty document:
LibreOffice's documents have 17 paragraphs on average. A share of 20 % below means that a fifth of the test
files exercise a construct. It never means that a fifth of the documents people write contain it. Frequency can
only come from documents of the kind the editor is meant for, and of those there are two. Q-WL11 is decided
with this reading. The owner's own word, on the card of 2026-12-15, was the yes to the download ("Ja, laden");
what follows from it is recorded as "public corpus for coverage, owner's documents for frequency".

| | The owner's | LibreOffice | Apache POI |
| --- | --- | --- | --- |
| Source | the folder `Desktop\Tati` | `github.com/LibreOffice/core`, `sw/qa/extras/ooxmlexport/data` and `sw/qa/extras/ooxmlimport/data` | `github.com/apache/poi`, `test-data/document` |
| Commit | | `9de80904d0e96e7459a6c6cfabdada6ac8b4c083` | `7e0013ff6b937e25a20b7e197a4434832b675f75` |
| Licence of the repository | private | Mozilla Public License 2.0 | Apache License 2.0 |
| `.docx` files | 2 | 1,543 (1,379 and 164) | 130 |
| Bytes | | 38,682,390 | 7,929,071 |
| Read | 2 | 1,535 | 113 |
| Refused | 0 | 8 | 17 |
| Largest document | 29,654 bytes | 935,746 bytes | 2,959,626 bytes |
| Slowest document, warm JVM | 12.9 ms | 17.8 ms | 190.5 ms |
| Slowest document in the first pass of a cold JVM | 120.9 ms | 113.1 ms | 329.6 ms |

*How the public files came here.* On the owner's word (the decision card "Ja, laden", 12:16), between 12:18:15
and 12:19:01, with `curl` from `raw.githubusercontent.com` at the two commits, into `target\docx-corpus` of the
worktree, which git ignores: 1,673 files and 46,611,461 bytes, the count and the sizes checked against the
listing of the two repositories. Only files named `.docx` were fetched, no `.docm`, `.dotx` or `.doc`. They are
data. Nothing was installed, no file was opened in an application, and none is in a commit or a fixture. Their
local names are numbers. The virus scanner took none of them: after the last run the folder still held 1,673
files and the same number of bytes.

*The runs.* The census ran four times as the reader changed, each time over all three corpora, on the JVM,
pinned to the P-cores (affinity 0xFFFF) with `LOADRUN.lock` held: 12:19:55 to 12:20:22, 12:25:30 to 12:25:56,
12:27:46 to 12:28:13 and 12:33:38 to 12:34:04. The figures here are the last run's. The owner's folder still
held two documents in each. The runs of the morning over that folder alone were at 12:03:26 and 12:06:19.

*What was refused, and what those files are.* The last column is from a look at the public files with a script
of the spike, not from the census.

| Refused as | LibreOffice | POI | What the files are |
| --- | --- | --- | --- |
| no end-of-central-directory record | | 7 | archives cut off before their end |
| a truncated central directory | | 5 | an end record whose directory does not fit in front of it |
| no central directory signature | | 1 | an end record that points at something else |
| an OLE compound file | 4 | 2 | no ZIP at all. It is what a document with a password is, and a binary document of before 2007; the reader names the kind and reads nothing of it |
| a package of another kind | 2 | | OpenDocument files with the extension `.docx` |
| a document type declaration | | 1 | a part that declares one |
| elements nested deeper than allowed | | 1 | 15,005 elements inside one another in the main part |
| an attribute named twice | 1 | | `w:val` twice on one `w:jc` |
| an end tag that does not close the open element | 1 | | inside an equation |

No document was refused by a limit on size, count or compression ratio, none for Zip64, an encrypted entry or
another compression method, and a separate look at every XML item of the two sets found none in UTF-16. The
first run refused 22 more, wrongly: F-WL4-9 and F-WL4-10.

### G.2 The counts, side by side

The share of the documents read in which a construct occurs: 2 of the owner's, 1,535 of LibreOffice's, 113 of
POI's. Everywhere in this appendix and in appendix B a pair of shares is in this order, LibreOffice's first.
"Content parts" are the main document, headers, footers, footnotes, endnotes and comments; "definition parts"
are styles, numbering, settings, the font table and web settings. A dash is "in none".

*Parts, by content type*

| | Owner's | LibreOffice | POI | | Owner's | LibreOffice | POI |
| --- | --- | --- | --- | --- | --- | --- | --- |
| main document | 2 of 2 | 100 % | 100 % | people | – | 2.1 % | – |
| styles | 2 of 2 | 98 % | 96 % | styles with effects | – | 33 % | 19 % |
| settings | 2 of 2 | 95 % | 98 % | glossary document | – | 3.9 % | 11 % |
| font table | 2 of 2 | 96 % | 96 % | custom XML item | 2 of 2 | 23 % | 15 % |
| theme | 2 of 2 | 89 % | 92 % | custom XML properties | 2 of 2 | 22 % | 15 % |
| web settings | 2 of 2 | 82 % | 87 % | picture: PNG | – | 8.1 % | 8.8 % |
| core properties | 2 of 2 | 97 % | 96 % | picture: JPEG | – | 5.0 % | 12 % |
| extended properties | 2 of 2 | 97 % | 96 % | picture: EMF | – | 4.3 % | 4.4 % |
| custom properties | – | 15 % | 3.5 % | picture: WMF | – | 1.3 % | 2.7 % |
| numbering | 2 of 2 | 28 % | 20 % | picture: GIF | – | 1.1 % | 4.4 % |
| footnotes | – | 32 % | 33 % | chart | – | 1.2 % | 1.8 % |
| endnotes | – | 32 % | 33 % | embedded workbook | – | 1.1 % | 2.7 % |
| header | – | 20 % | 27 % | OLE object | – | 1.0 % | 2.7 % |
| footer | – | 20 % | 24 % | embedded document | – | 0.2 % | – |
| comments | – | 2.2 % | 2.7 % | ActiveX | – | 0.4 % | – |
| comments, extended | – | 0.7 % | 0.9 % | diagram data | – | 0.7 % | – |

*Text, formatting and what wraps them (DX1)*

| | Owner's | LibreOffice | POI | | Owner's | LibreOffice | POI |
| --- | --- | --- | --- | --- | --- | --- | --- |
| `w:p` | 2 of 2 | 100 % | 100 % | `w:color @w:themeColor` | – | 6.6 % | 3.5 % |
| `w:r` | 2 of 2 | 97 % | 98 % | `w:rFonts` | – | 30 % | 22 % |
| `w:t` | 2 of 2 | 81 % | 90 % | `w:rFonts @w:asciiTheme` | – | 6.0 % | 4.4 % |
| `w:pPr` | 2 of 2 | 77 % | 75 % | `w:rFonts @w:cs` | – | 17 % | 11 % |
| `w:rPr` | 1 of 2 | 79 % | 68 % | `w:lang` | – | 32 % | 33 % |
| `w:pStyle` | 2 of 2 | 52 % | 59 % | `w:lang @w:eastAsia` | – | 18 % | 12 % |
| `w:rStyle` | – | 14 % | 19 % | `w:noProof` | – | 40 % | 24 % |
| `w:br` | 2 of 2 | 11 % | 19 % | `w:rtl` | – | 1.6 % | 2.7 % |
| `w:tab` | – | 14 % | 14 % | `w:jc` | – | 30 % | 26 % |
| `w:ptab` | – | 1.0 % | 7.1 % | `w:ind` | – | 15 % | 17 % |
| `w:sym` | – | 0.7 % | 0.9 % | `w:spacing` | 1 of 2 | 38 % | 35 % |
| `w:softHyphen` | – | 0.3 % | 1.8 % | `w:tabs` | – | 10 % | 5.3 % |
| `w:noBreakHyphen` | – | 0.2 % | – | `w:shd` | – | 11 % | 7.1 % |
| `w:hyperlink` | – | 5.3 % | 11 % | `w:pBdr` | – | 4.8 % | 5.3 % |
| external hyperlink (relationship) | – | 3.5 % | 11 % | `w:keepNext` | – | 1.8 % | 1.8 % |
| `w:hyperlink @w:anchor` | – | 2.7 % | 1.8 % | `w:keepLines` | – | 0.5 % | 0.9 % |
| `w:b` | 1 of 2 | 19 % | 27 % | `w:widowControl` | – | 3.8 % | 2.7 % |
| `w:bCs` | – | 12 % | 14 % | `w:outlineLvl` | – | 1.8 % | 2.7 % |
| `w:i` | 1 of 2 | 7.5 % | 13 % | `w:framePr` | – | 5.3 % | 2.7 % |
| `w:iCs` | – | 4.4 % | 8.0 % | `w:bookmarkStart` | – | 60 % | 42 % |
| `w:u` | – | 5.0 % | 12 % | `w:sdt` | – | 12 % | 13 % |
| `w:strike` | – | 0.8 % | 0.9 % | `w:docPartObj` | – | 6.3 % | 0.9 % |
| `w:caps` | – | 2.2 % | 4.4 % | `w:smartTag` | – | 0.9 % | 2.7 % |
| `w:smallCaps` | – | 0.9 % | 0.9 % | `w:document @mc:Ignorable` | 2 of 2 | 79 % | 50 % |
| `w:vanish` | – | 1.0 % | 1.8 % | `mc:AlternateContent` | – | 16 % | 5.3 % |
| `w:vertAlign` | – | 2.3 % | 2.7 % | `w:proofErr` | 1 of 2 | 16 % | 17 % |
| `w:highlight` | – | 1.7 % | 1.8 % | `w:lastRenderedPageBreak` | 2 of 2 | 10 % | 17 % |
| `w:sz` | – | 32 % | 21 % | `w:p @w:rsidR` | 2 of 2 | 82 % | 87 % |
| `w:szCs` | – | 28 % | 18 % | `w:p @w14:paraId` | 2 of 2 | 16 % | 14 % |
| `w:color` | – | 17 % | 14 % | | | | |

*Lists, tables, pictures and objects (DX2)*

| | Owner's | LibreOffice | POI | | Owner's | LibreOffice | POI |
| --- | --- | --- | --- | --- | --- | --- | --- |
| `w:numPr` | – | 11 % | 12 % | group (`wpg:wgp`) | – | 4.0 % | 1.8 % |
| `w:tbl` | – | 23 % | 26 % | text box content (`w:txbxContent`) | – | 16 % | 3.5 % |
| `w:tblStyle` | – | 13 % | 12 % | VML (`w:pict`) | – | 25 % | 8.0 % |
| `w:tblLook` | – | 22 % | 21 % | VML picture (`v:imagedata`) | – | 4.6 % | 3.5 % |
| `w:gridSpan` | – | 3.4 % | 7.1 % | `mc:AlternateContent` | – | 16 % | 5.3 % |
| `w:vMerge` | – | 2.0 % | 2.7 % | equation (`m:oMath`) | – | 2.7 % | – |
| `w:tblHeader` | – | 1.3 % | 2.7 % | embedded object (`w:object`) | – | 2.3 % | 3.5 % |
| `w:cantSplit` | – | 2.1 % | 2.7 % | chart (`c:chart`) | – | 1.1 % | 1.8 % |
| `w:cnfStyle` | – | 1.6 % | 0.9 % | diagram | – | 0.5 % | – |
| `w:tblpPr` | – | 3.8 % | 2.7 % | wrap: none | – | 15 % | 3.5 % |
| `w:drawing` | – | 28 % | 19 % | wrap: square | – | 5.2 % | 3.5 % |
| in the line (`wp:inline`) | – | 8.9 % | 13 % | wrap: tight | – | 0.9 % | – |
| floating (`wp:anchor`) | – | 21 % | 6.2 % | wrap: through | – | 0.9 % | – |
| picture (`pic:pic`) | – | 10 % | 14 % | wrap: top and bottom | – | 0.8 % | – |
| shape (`wps:wsp`) | – | 18 % | 3.5 % | | | | |

*Sections, headers, fields, notes (DX3)*

| | Owner's | LibreOffice | POI | | Owner's | LibreOffice | POI |
| --- | --- | --- | --- | --- | --- | --- | --- |
| a section at the end of the body | 2 of 2 | 98 % | 96 % | `w:fldSimple` | – | 2.1 % | 3.5 % |
| a section break in the text | – | 8.7 % | 1.8 % | field: PAGE | – | 8.8 % | 7.1 % |
| starts: continuous | – | 6.3 % | 0.9 % | field: NUMPAGES | – | 1.2 % | 2.7 % |
| landscape | – | 16 % | 0.9 % | field: TOC | – | 2.5 % | – |
| 2 columns | – | 3.1 % | – | field: PAGEREF | – | 2.2 % | – |
| page numbers restart | – | 5.0 % | 5.3 % | field: REF | – | 1.0 % | – |
| `w:titlePg` | – | 6.8 % | 5.3 % | field: HYPERLINK | – | 0.7 % | 1.8 % |
| `w:hdr` | – | 20 % | 27 % | field: SEQ | – | 0.7 % | – |
| `w:ftr` | – | 20 % | 24 % | field: DATE | – | 0.7 % | – |
| header: default | – | 18 % | 25 % | field: FORMTEXT | – | 0.7 % | 0.9 % |
| header: first | – | 13 % | 12 % | `w:footnoteReference` | – | 2.6 % | 4.4 % |
| header: even | – | 11 % | 14 % | `w:endnoteReference` | – | 0.8 % | 1.8 % |
| `w:fldChar` | – | 17 % | 13 % | `w:footnote` | – | 32 % | 33 % |

*Comments and revisions (DX4)*

| | Owner's | LibreOffice | POI | | Owner's | LibreOffice | POI |
| --- | --- | --- | --- | --- | --- | --- | --- |
| `w:commentReference` | – | 2.0 % | 2.7 % | `w:moveFrom` | – | 0.7 % | 0.9 % |
| `w:commentRangeStart` | – | 1.5 % | 1.8 % | `w:cellIns` | – | 0.2 % | – |
| `w:ins` | – | 2.4 % | 2.7 % | `w:sectPrChange` | – | 0.1 % | – |
| `w:del` | – | 2.9 % | 2.7 % | setting `w:trackRevisions` | – | 3.8 % | 4.4 % |
| `w:rPrChange` | – | 0.8 % | 1.8 % | setting `w:documentProtection` | – | 2.3 % | 7.1 % |
| `w:pPrChange` | – | 0.7 % | – | | | | |

*Styles, numbering and settings (the definition parts)*

| | Owner's | LibreOffice | POI | | Owner's | LibreOffice | POI |
| --- | --- | --- | --- | --- | --- | --- | --- |
| `w:docDefaults` | 2 of 2 | 95 % | 96 % | `w:tblStylePr` | 2 of 2 | 5.0 % | 4.4 % |
| `w:style` | 2 of 2 | 98 % | 96 % | `w:tblStyleRowBandSize` | 2 of 2 | 3.6 % | 4.4 % |
| `w:basedOn` | 2 of 2 | 77 % | 77 % | `w:abstractNum` | 2 of 2 | 28 % | 20 % |
| `w:link` | 2 of 2 | 50 % | 51 % | `w:lvlOverride` | – | 5.9 % | 3.5 % |
| `w:next` | 2 of 2 | 42 % | 45 % | `w:startOverride` | – | 4.8 % | 1.8 % |
| `w:latentStyles` | 2 of 2 | 86 % | 88 % | `w:styleLink` | – | 1.9 % | 1.8 % |
| `w:style @w:customStyle` | 2 of 2 | 58 % | 59 % | `w:numStyleLink` | – | 0.7 % | – |
| `w:rFonts @w:asciiTheme` | 2 of 2 | 69 % | 68 % | `w:numPicBullet` | – | 1.2 % | 0.9 % |
| `w:color @w:themeColor` | 2 of 2 | 19 % | 14 % | `w:isLgl` | – | 1.9 % | 1.8 % |
| `w:shd @w:themeFill` | 2 of 2 | 3.6 % | 3.5 % | `w:suff` | – | 6.3 % | 4.4 % |
| `w:tabs` | 2 of 2 | 40 % | 43 % | `w:compat` | 2 of 2 | 91 % | 96 % |
| `w:ind` | 2 of 2 | 36 % | 27 % | `w:compatSetting` | 2 of 2 | 75 % | 52 % |
| `w:numPr` | 2 of 2 | 15 % | 11 % | `w:defaultTabStop` | 2 of 2 | 95 % | 96 % |
| `w:outlineLvl` | 2 of 2 | 25 % | 32 % | `w:autoHyphenation` | – | 9.4 % | 7.1 % |
| `w:b` | 2 of 2 | 29 % | 37 % | `w:evenAndOddHeaders` | – | 2.0 % | 1.8 % |
| `w:b @w:val` | 2 of 2 | 7.8 % | 4.4 % | `w:mirrorMargins` | – | 0.8 % | – |
| `w:i` | 2 of 2 | 36 % | 33 % | `w:footnotePr` | – | 32 % | 33 % |
| `w:i @w:val` | 2 of 2 | 6.5 % | 6.2 % | `m:mathPr` | 2 of 2 | 82 % | 87 % |
| `w:caps` | – | 6.6 % | 8.8 % | `w:attachedTemplate` | – | 2.8 % | 3.5 % |
| `w:smallCaps` | 2 of 2 | 7.4 % | 5.3 % | `w:docVars` | – | 1.6 % | – |
| `w:vanish` | – | 2.8 % | 3.5 % | | | | |

*The vocabulary.* Element names by namespace, over all three corpora and both kinds of parts. The columns of
shares count a name by the larger of its two public shares. Every name of the owner's documents and every name
of POI's is also in LibreOffice's.

| Namespace | Element names | in 10 % or more of a public set | in 5 % or more | in 1 % or more | below 1 % |
| --- | --- | --- | --- | --- | --- |
| WordprocessingML (`w`) | 484 | 169 | 222 | 346 | 138 |
| DrawingML (`a`) | 146 | 22 | 30 | 56 | 90 |
| mathematics (`m`) | 80 | 12 | 12 | 19 | 61 |
| Word 2010 text effects and identifiers (`w14`) | 47 | 1 | 1 | 9 | 38 |
| VML (`v`, `o`, `w10`) | 42 | 9 | 15 | 27 | 15 |
| where a drawing stands (`wp`, `wp14`) | 25 | 15 | 17 | 20 | 5 |
| shapes, groups, canvas (`wps`, `wpg`, `wpc`) | 21 | 6 | 6 | 13 | 8 |
| the rest (`a14`, `w15`, `pic`, `mc` and five with one name each) | 37 | 11 | 12 | 16 | 21 |
| all | 882 | 245 | 315 | 506 | 376 |

The twelve names of mathematics in the first column of shares are the defaults in the settings part, not
equations. In the content parts alone the owner's documents use 19 element names, LibreOffice's 636 and POI's
341; seven, 113 and 26 names, in that order, make up nine tenths of all elements there. With their elements,
attributes are 1,210 different pairs in the content parts and 553 in the definition parts.

### G.3 The owner's two documents

Both were read, none refused, no placeholder, no owner file. The larger is 29,654 bytes.

*Parts*, in both documents each: the main document, styles, numbering, settings, font table, web settings, a
theme, core and extended properties, one custom XML item with its properties part, and three relationships
parts. No header, footer, footnotes, endnotes, comments or media in either.

*Kinds.* Sections: one per document, the body's last, starting on a new page by default, portrait, one column.
Fields: none. Revisions and comments: none. Drawings and objects: none. Names outside the known namespaces:
none.

*Elements in the content parts*: 19 names, 549 elements. Documents, occurrences:

| Element | | | Element | | |
| --- | --- | --- | --- | --- | --- |
| `w:r` | 2 | 145 | `w:docGrid` | 2 | 2 |
| `w:t` | 2 | 144 | `w:document` | 2 | 2 |
| `w:p` | 2 | 87 | `w:pgMar` | 2 | 2 |
| `w:pPr` | 2 | 34 | `w:pgSz` | 2 | 2 |
| `w:pStyle` | 2 | 34 | `w:sectPr` | 2 | 2 |
| `w:lastRenderedPageBreak` | 2 | 3 | `w:proofErr` | 1 | 50 |
| `w:body` | 2 | 2 | `w:rPr` | 1 | 17 |
| `w:br` | 2 | 2 | `w:b` | 1 | 16 |
| `w:cols` | 2 | 2 | `w:spacing` | 1 | 2 |
| | | | `w:i` | 1 | 1 |

*Attributes in the content parts*: 28 names, 516 attributes. On every paragraph `w14:paraId`, `w14:textId`,
`w:rsidR` and `w:rsidRDefault` (87 each, both documents); `xml:space` on 38 of the 144 `w:t`; `w:val` on the 34
`w:pStyle`; on the two `w:sectPr` their `w:rsidR` and `w:rsidSect`, with `w:pgSz` (`w:w`, `w:h`), `w:pgMar`
(seven attributes), `w:cols` (`w:space`) and `w:docGrid` (`w:linePitch`); `mc:Ignorable` on both roots; and in
one document `w:proofErr @w:type` (50), `w:r @w:rsidR` (7), `w:p @w:rsidP` (5), `w:spacing` with `w:before`,
`w:after` and the two `…Autospacing` attributes, and `w:br @w:type` (1).

*Elements in the definition parts*: 116 names, 17,905 elements; 191 attribute names, 27,515 attributes. The
most frequent, all in both documents:

| Element | Occurrences | Element | Occurrences | Element | Occurrences |
| --- | --- | --- | --- | --- | --- |
| `w:tblStylePr` | 1,298 | `w:left`, `w:right` | 760 each | `w:spacing` | 396 |
| `w:tblPr` | 1,292 | `w:lsdException` | 734 | `w:rsid` | 349 |
| `w:tcPr` | 1,190 | `w:insideH`, `w:insideV` | 702 each | `w:style`, `w:name` | 329 each |
| `w:rPr`, `w:shd` | 938 each | `w:b`, `w:bCs` | 632 each | `w:uiPriority` | 327 |
| `w:top` | 830 | `w:color` | 534 | `w:basedOn` | 317 |
| `w:tcBorders` | 812 | `w:pPr` | 428 | `w:rFonts` | 158 |
| `w:bottom` | 792 | | | | |

Below them: the rest of the style machinery (`w:link`, `w:next`, `w:qFormat`, `w:semiHidden`,
`w:unhideWhenUsed`, `w:latentStyles`, `w:docDefaults`), numbering (18 each of `w:abstractNum`, `w:num`, `w:lvl`,
`w:numFmt`, `w:lvlText`, `w:lvlJc`, `w:start`, `w:multiLevelType`; 14 `w:numPr`, all in styles), the font table
(14 `w:font` with `w:panose1`, `w:charset`, `w:family`, `w:pitch`, `w:sig`), settings (`w:compat` with 12
`w:compatSetting`, `w:rsids`, `w:zoom`, `w:proofState`, `w:defaultTabStop`, `w:hyphenationZone`,
`w:themeFontLang`, `w:clrSchemeMapping`, `w:characterSpacingControl`, `w:decimalSymbol`, `w:listSeparator`),
the math defaults (`m:mathPr` and eleven children), VML defaults (`o:shapedefaults`, `o:shapelayout`,
`o:idmap`), and identifiers of newer versions (`w14:docId`, `w15:docId`, `w14:defaultImageDpi`). Of the
attributes, theme references stand out: `w:shd @w:themeFill` 938, `w:color @w:themeColor` 516, the borders'
`@w:themeColor` 2,034 together, `w:rFonts @w:asciiTheme` 144, with `@w:themeTint`, `@w:themeShade`,
`@w:themeFillTint` and `@w:themeFillShade` beside them. And extensions: `w:abstractNum
@w15:restartNumberingAfterBreak`, `w:num @w16cid:durableId`.

### G.4 Findings

* **F-WL4-1, one source, two platforms.** The four layers are shared code; the platforms differ in 105 lines,
  the two sides of the inflate seam. The price of the browser's side is in the API: a read is a `Future`
  everywhere, because `DecompressionStream` is a stream. On the JVM the same `Future` is complete when it
  returns. *Decides:* 5.10 as written; `ember-docx` reads and writes asynchronously on every platform.
* **F-WL4-2, hostile files are refused by construction.** The table above. The XML reader has no code path for
  a document type declaration, so there is no option that could switch one on; the container never forms a
  path; an error carries a kind and an offset and nothing of the file, which a test holds. The public sets
  agree: 25 files refused, each for a reason with a name, and no run ended in an exception or stood still.
  *Decides:* the two readers of 5.10 are built as specified. The fuzz tests of 5.10 were not written.
* **F-WL4-3, the limits.** As in 5.10 now. Two of them deserve a word. The ratio limit asks only parts above
  1 MiB, because an almost empty part has a ratio that says nothing, and what small parts add up to is the
  business of the limit on all parts together (the third bomb). And deflate with the fixed codes cannot exceed
  159 to 1, with its own codes about a thousand. The defaults let through every one of the 1,650 documents that
  are documents: no limit on size, count or ratio refused one. The depth limit of 256 refused one, which nests
  15,005 elements.
* **F-WL4-4, three things Scala.js does differently.** `java.util.Locale` does not exist, so
  `toLowerCase(Locale.ROOT)` does not link; the reader maps A to Z itself, which is the comparison the
  conventions mean for part names anyway. ScalaTest's asynchronous suites run on a serial context of their own
  that never sees the event loop, so a test that waits for the stream fails with "queue is empty"; the suites
  take the JavaScript queue instead. And the Compression Streams API is there in Node.js 26, so the Scala.js
  tests of the container run without a browser, as 5.10 assumed.
* **F-WL4-5, the two kinds of evidence, and what each is worth.** The owner's two documents are plain text with
  paragraph styles and a little bold: a share there is 0, 1 or 2 of 2, and they are silent on every table,
  list item, picture, field, note, header, comment and revision. The public sets hold all of those and say
  nothing about how often people use them. So the order inside the stages below rests on three things in this
  order: what depends on what, what the public sets show to be widespread among test files, and, where it
  speaks, what the owner's documents hold. *Decides:* Q-WL11, as recorded in section 14. A folder with more of
  the owner's documents would still change the order, and the census runs over it in seconds.
* **F-WL4-6, a document is mostly definitions, if Word wrote it lately.** In the owner's documents 549 elements
  are content and 17,905 are styles, numbering, settings and fonts: 97 %. They carry 329 styles, 734
  latent-style exceptions and 18 numbering definitions between them, and have one section each and a style
  named on 34 of their 87 paragraphs. In LibreOffice's set the share is 71 %, in POI's 26 %. *Decides:* the
  first cost of an import is the style sheet, not the text; DX1 needs the preserved form of a style before it
  needs the mapped form of most properties; and an importer that resolved every style eagerly would spend most
  of its time on styles the document never uses.
* **F-WL4-7, what the simplest document brings that appendix B had later, or not at all.** A `w:sectPr` at the
  end of the body, with page size, margins, columns and a document grid (appendix B: DX3). Table styles, 1,298
  `w:tblStylePr` in documents without a table (DX2). Numbering parts with 18 definitions between them and
  styles that point at them, with no numbered paragraph (DX2). `mc:Ignorable` on the root of every part
  (appendix B knew `mc:AlternateContent` only, in DX2). Theme references on nearly every colour and font of the
  style sheet (DX1, confirmed). Web settings and a custom XML item (not named). And marks of Word's own
  sessions: `w:proofErr`, `w:lastRenderedPageBreak`, six kinds of `rsid`, `w14:paraId` and `w14:textId` on
  every paragraph (not named). *Decides:* the rows of appendix B that say "S-WL4", and DX1's row in 5.10.
* **F-WL4-8, speed is no question.** 12.9 ms for a document of 30 KB, style sheet included, on a warm JVM;
  17.8 ms for the slowest of LibreOffice's 1,535 and 190.5 ms for the slowest of POI's 113, whose largest file
  has 3 MB. The whole of LibreOffice's set, 38.7 MB, is opened, read and counted four times inside the twelve
  seconds of its sbt run. Nothing was measured on Scala.js.
* **F-WL4-9, Word writes items that are no parts.** 19 of LibreOffice's documents hold an item named
  `[trash]/0000.dat`. Square brackets are not in the grammar of part names, and the first reader refused the
  whole package for it. That was the reader's fault: such an item is no part, and nothing refers to it. Now a
  name fails in one of two ways. One that could be taken for a path (a dot segment, a backslash, a leading
  slash, a drive, an escaped separator, a final dot) ends the read, as before. One that merely is no part name
  (a character outside the grammar, a broken escape) makes its item no part: it is passed over and counted,
  and a relationship that names such a target dangles and is kept as text. *Decides:* 5.10. The writer never
  writes such items back: they are dropped, and that is no loss.
* **F-WL4-10, a part is what its content type says, exactly.** Three of LibreOffice's documents hold a Word
  document as an embedded object. Its content type is that of a whole file, the same words as a main part's
  without `+xml` at the end, and a census that compared the beginning of the type took the embedded file for
  WordprocessingML and failed on its bytes. *Decides:* types are compared whole; an embedded package is bytes
  that are preserved and never opened, also because a package inside a package is how a bomb nests.
* **F-WL4-11, two refusals a user should read in plain words.** "No end-of-central-directory record" is true
  of a document with a password and says nothing to the person who opened it. The reader now knows an OLE
  compound file by its first eight bytes, and an OpenDocument package by its `mimetype` item, and names both.
  *Decides:* `ember-docx` reports "protected by a password, or an old binary document" and "an OpenDocument
  file" as kinds of their own. Decryption is not planned.
* **F-WL4-12, the format in use is hundreds of names, not thousands.** The table of G.2: 882 element names in
  1,650 documents, 484 of them WordprocessingML's own, and 169 of those in a tenth or more of a public set.
  Most of the long tail is not WordprocessingML: DrawingML, mathematics, VML and the shape namespaces together
  are 314 names, and the plan maps none of them (they are foreign objects, 5.10). What the mapping has to know
  by name is some hundreds of `w` elements, and the stages can count them. *Decides:* the risk "DOCX is very
  large" in section 11, which now has a number.
* **F-WL4-13, DX1 meets everything, so preservation in place is its first feature and not its last.** Among
  the public documents a bookmark is in 60 % and 42 %, a drawing in 28 % and 19 %, a table in 23 % and 26 %, a
  header in 20 % and 27 %, a field in 17 % and 13 %, a content control in 12 % and 13 %, a numbered paragraph in
  11 % and 12 %. The owner's two documents have none of these, and for documents like them DX1 is complete on
  its first day. For the rest, an import that stops at what it cannot map is of no use, and one that drops it
  destroys the document on the way back. *Decides:* the first deliverable of DX1 after the readers is the
  preserved form for inline content, block content and parts, with a round trip that proves a document full of
  unmapped constructs comes back unchanged. Mapping follows construct by construct, and each one moves from
  the preserved form to the mapped form without a change to the others.
* **F-WL4-14, what is preserved holds relationship ids.** A preserved `w:sectPr` names its headers by `r:id`
  (19 % and 27 % of the public documents), a preserved drawing its picture by `r:embed` (11 % and 14 %), VML by
  `r:id`, a chart, an OLE object, a control, a hyperlink the same. *Decides:* the import keeps the ids of the
  relationships of every part it preserves XML from, and the export writes the mapped constructs' new
  relationships around them without reusing an id. A preserved fragment is never rewritten to fit.
* **F-WL4-15, content controls wrap ordinary text.** `w:sdt` is in 12 % and 13 % of the public documents, and
  what is inside is paragraphs, runs and tables: a table of contents from Word's gallery, a cover page, a date,
  a field bound to a property. Appendix B had it in DX2. *Decides:* DX1 opens `w:sdt` and `w:smartTag`, maps
  what is inside and preserves the wrapper around it.
* **F-WL4-16, the twins for complex scripts are where their originals are.** `w:szCs` is in 28 % and 18 % of
  the public documents (`w:sz` in 32 % and 21 %), `w:bCs` in 12 % and 14 %, a complex-script font in 17 % and
  11 %, an East Asian language in 18 % and 12 %; and the owner's two style sheets hold 632 `w:bCs` beside
  632 `w:b` between them. D-WL19 keeps the editor to left-to-right scripts first. *Decides:* DX1 carries the twins in
  `DocxExtras` beside the property they double and writes them back; whether a change of the original also
  changes its twin is a rule the mapping states per property, and S-WL5 has no case for it.
* **F-WL4-17, two parts that are nearly always boilerplate, and one element that is nearly always there.** The
  footnotes and endnotes parts are in a third of the public documents, a footnote reference in 2.6 % and 4.4 %:
  the parts hold the two separators and nothing else. Bookmarks are in 60 % and 42 %; the census reads no
  names, so it cannot say how many are Word's own mark of the last editing position. *Decides:* DX1 preserves
  both note parts and every bookmark where it stands; DX3 maps them.
* **F-WL4-18, test files are trimmed, the owner's are not.** A `w:tblStylePr` is in 5.0 % and 4.4 % of the
  public style sheets and in both of the owner's, 649 in each on average; latent styles in 86 % and 88 %. A
  test document is often saved by an old version or cut down by hand. *Decides:* nothing about the order. It
  is the reason the public shares are no frequencies, shown on one element.
* **F-WL4-19, text that the first release would hide.** Text box content is in 16 % of LibreOffice's documents
  and 3.5 % of POI's, a shape in 18 % and 3.5 %, VML in 25 % and 8.0 %. Appendix B makes all of them foreign
  objects, shown by a fallback picture where the file has one. A shape has none: its fallback is VML. So the
  text in a text box would be kept, written back, and not seen. *Decides:* nothing yet. Whether text boxes
  deserve more than a placeholder before WL9 depends on how many of the owner's kind of documents have one,
  which is what the owner's corpus is for. The loss report names every such object.

### G.5 The order inside DX1 to DX4

By dependency first, then by what the public sets show to be widespread, then by the owner's documents where
they speak. The stages themselves stay where the phases put them (5.10). Shares are LibreOffice's and POI's, in
this order.

| Stage | In this order | What the counts say |
| --- | --- | --- |
| DX1 | (1) container, package, content types, relationships with their ids, markup compatibility, limits; items that are no parts passed over. (2) the preserved forms for inline content, block content and parts, and the round trip of a document that is nothing but preserved. (3) `w:body`, `w:p`, `w:r`, `w:t` with `xml:space`, `w:br`, `w:tab`, the special characters; `w:sdt` and `w:smartTag` opened; the session marks dropped. (4) styles: document defaults, paragraph and character styles with `w:basedOn`, `w:next`, `w:link`; table and numbering styles and the latent styles preserved. (5) the theme: its font scheme and colour scheme, tints and shades. (6) run and paragraph properties, the ones Ember models mapped and the rest in `DocxExtras`, the complex-script twins among them; tab stops, which 40 % and 43 % of the style sheets hold. (7) hyperlinks, document properties, the settings Ember models, the font table. (8) the writer for all of it, the loss report, the round trip | (1), (3), (4) and (5) are in all of the owner's and in nine tenths or more of the public documents. (2) is new and second because of F-WL4-13: preserved until their stage are bookmarks (60 %, 42 %), the note parts (32 %, 33 %), drawings (28 %, 19 %), tables (23 %, 26 %), headers and footers (20 %, 27 %), fields with their results as text (17 %, 13 %), numbering (11 %, 12 %), the section properties (98 %, 96 %). `w:sdt` moved here from DX2 (F-WL4-15). Hyperlinks are in 5.3 % and 11 % |
| DX2 | (1) tables: grid, rows, cells, spans, vertical merges, table properties; then table styles with their regions. (2) numbering: definitions, instances, overrides, `w:numPr` on paragraphs and in styles. (3) pictures in the line. (4) floating drawings as pictures in the line with their anchor preserved. (5) `mc:AlternateContent`. (6) foreign objects: shapes and text boxes, VML, equations, charts, diagrams, embedded objects | tables before numbering, which is new: a table is in 23 % and 26 %, a numbered paragraph in 11 % and 12 %, and neither is in the owner's. Merged cells are rarer than tables by far: `w:gridSpan` 3.4 % and 7.1 %, `w:vMerge` 2.0 % and 2.7 %, `w:hMerge` in one document. A picture in the line is in 8.9 % and 13 %, a floating drawing in 21 % and 6.2 %: the two sets disagree, which is what test corpora do. Equations 2.7 % and none, charts 1.1 % and 1.8 %, embedded objects 2.3 % and 3.5 % |
| DX3 | (1) sections mapped, section breaks. (2) headers and footers with their variants, and the two fields that live in them, PAGE and NUMPAGES. (3) bookmarks as anchors. (4) the other fields: TOC, PAGEREF, REF, SEQ, dates; the rest stay raw fields with their result. (5) footnotes and endnotes. Floating drawings stay preserved until WL9 | fields moved before notes, and bookmarks before the fields that point at them. A header is in 20 % and 27 % (first-page and even variants in 11 % to 14 %), PAGE in 8.8 % and 7.1 %, TOC, PAGEREF and REF in 2.5 %, 2.2 % and 1.0 % of LibreOffice's, a footnote reference in 2.6 % and 4.4 %, an endnote reference in 0.8 % and 1.8 %. A section break in the text is in 8.7 % and 1.8 %. LibreOffice's set names 57 field kinds, and 44 of them are in under 0.5 % of its documents |
| DX4 | (1) comments with their extended part. (2) insertions and deletions. (3) property changes. (4) moves and the revisions of rows and cells | unchanged, and the counts agree: a comment in 2.0 % and 2.7 %, `w:ins` in 2.4 % and 2.7 %, `w:del` in 2.9 % and 2.7 %, `w:rPrChange` in 0.8 % and 1.8 %, a move in 0.7 % and 0.9 %, a cell revision in 0.2 % and none. The parts `people`, `commentsIds` and `commentsExtensible` (2.1 %, 0.6 %, 0.1 % of LibreOffice's) are preserved |

**Mapped, preserved, reported, dropped**, for the constructs the three corpora hold. Appendix B has the rows.

| | Constructs |
| --- | --- |
| Mapped in DX1 | `w:p`, `w:r`, `w:t`, `w:br`, `w:tab`, the special characters; `w:pStyle`, `w:rStyle` and the styles they name; the run and paragraph properties Ember models; the content of `w:sdt` and `w:smartTag`; document defaults; theme fonts and colours; hyperlinks; core and extended properties |
| Preserved in DX1 where it stands, mapped by a later stage | tables, numbering and `w:numPr`, drawings and VML, `mc:AlternateContent`, styles of type table and numbering (DX2); every `w:sectPr`, headers and footers, the note parts and references, fields as raw fields with their result, bookmarks (DX3); comments and revisions (DX4). A document with revisions needs a rule for the releases before DX4. Recommended, and to be decided with DX1: inserted text is shown as text, deleted text is preserved and out of sight, both keep their revision data, and the loss report says that the document has changes Ember does not show yet |
| Preserved for good | the wrappers of `w:sdt`; latent styles; web settings; custom XML parts and custom properties; the glossary document; compatibility settings; math and VML defaults; the font signatures; identifiers of newer versions; `people` and the comment id parts; embedded workbooks, presentations and documents, as bytes; the thumbnail |
| Dropped, not a loss | `w:proofErr`, `w:lastRenderedPageBreak`, every `rsid`, `w14:paraId`, `w14:textId`; items of the archive that are no parts; `stylesWithEffects.xml` (see below) |
| Reported as a loss | a floating drawing shown in the line; a shape or text box shown as a placeholder; ActiveX controls (0.4 % of LibreOffice's); a linked picture or object whose target is outside the package (3 and 1 of LibreOffice's documents), kept as a placeholder and never fetched |

*`stylesWithEffects.xml`* is in 33 % and 19 % of the public documents and in neither of the owner's. It is a
second style sheet beside `styles.xml`. As far as this plan's author remembers, only Word 2010 wrote and read
it; that was not looked up. A second style sheet that Ember does not edit would be stale after the first
change of a style, so it is dropped on export rather than preserved. If the manual acceptance of DX1 (Q-WL5)
shows a Word that needs it, the answer changes there.

### G.6 Not done, not verified

* Frequency. The owner's corpus is two documents (Q-WL11 is decided, and the folder may grow).
* The writer: no ZIP is written, nothing is deflated, no XML is produced. S-WL4 is the reading half.
* Fuzz tests of the container and of the XML reader. The 25 broken public files are a first sample and not a
  fuzz test.
* Zip64, UTF-16 parts and data that arrives as a stream: refused or not supported, by decision of the spike. No
  public file needed any of them. The archive is held in memory whole.
* Attribute values. The census keeps none but a few keywords, so it cannot say how many documents are in the
  strict namespaces, which toggle properties are written with a value, or what the bookmarks are called.
* Files that are not `.docx`: templates and documents with macros were not fetched.
* The mapping to Ember. The spike has no dependency on Ember and builds no node.
* Validation against the schemas of ECMA-376, and anything in Word or LibreOffice, which this machine does not
  have (Q-WL5).
* A browser: the Scala.js tests ran in Node.js. `DecompressionStream` is the same interface there; no test
  proves it in the three engines.
* Speed on Scala.js.

## Appendix H. Spike S-WL5: evidence (2026-12-15)

Built in the same worktree and on the same branch as the spikes before it, in one local commit, `a4db91f`:
ten new files in the package `ember.wlspike.format` of the throwaway module `ember-wl-spike`, seven of them
sources and three tests. No existing file was changed, and the main working tree was not touched but for this
file. Nothing was pushed.

**The question.** Does `FormatResolver` resolve as Word does? **That cannot be answered on this machine**, which
has neither Word nor LibreOffice (Q-WL5), and the spike did not try. What it answers is what comes before: can
the resolution of 5.3.5 be built as a pure function over the `FormatSet` and the marks of D-WL1 and D-WL2, and
what does ECMA-376 ask of it? **Yes, it can**, in about a thousand lines that are the same on both platforms,
with four corrections to the plan. And **the standard does not settle everything**: nine points have two
readings, because its text is silent or because Microsoft's own notes say that Word does something else. The
spike guesses at none of them. The resolver takes the readings it is given, and thirteen cases hold both
results.

**What was built.**

| Part | Lines | What it is |
| --- | --- | --- |
| `Format.scala` | 124 | `Length` in EMU (D-WL3); `PropertyId`, `FormatProperty`, `PropertyKey` and `FormatSet`, the twin of `MarkSet`: one value per property id, ordered by id, compared by value, absent means inherited. `overlaid` lays a later level over an earlier one, and a property may say how (`over`) |
| `Vocabulary.scala` | 120 | a part of the paragraph vocabulary of 5.3.2: alignment, the three indents, spacing, keep with next, the style and the numbering a paragraph names, tab stops; and two cell properties for the table regions |
| `Marks.scala` | 119 | `MarkOff`; marks with values (size, family, colour, the character style a run names); three more presence marks; `MarkTypes`, which says of a mark whether it overrides or toggles; `MarkLayers`, mark sets as levels |
| `Styles.scala` | 191 | `StyleDef`, the prototype of the `StyleNode` of 5.3.4: kind, `basedOn`, `linked`, default, a format for paragraphs, runs and cells, the regions of a table style, band sizes; `StyleSheet` with the document defaults; `TableLook`, `TablePlace`, and which regions a cell is in, in which order |
| `Numbering.scala` | 42 | a definition, its levels (block formatting, the marks of the label, the paragraph style that stands for the level) |
| `Readings.scala` | 96 | the nine open questions, each with its two readings in words, and the set of answers a resolver follows |
| `FormatResolver.scala` | 319 | the resolver: `paragraph`, `run`, `cell`, `inherited`; diagnostics for what a document should not hold; and `StyleAwareToggle`, the toggle command of 5.3.1 as a function |

The sources are 1,011 lines, the tests 1,553, of which 1,273 are the cases.

**Commands**, in the worktree:

```
sbt --server "ember-wl-spike/Test/testOnly ember.wlspike.format.*"       on Scala.js, in Node.js
sbt --server "ember-wl-spikeJVM/Test/testOnly ember.wlspike.format.*"    on the JVM
```

**Tests.** 100 on Scala.js (Node.js 26.4.0) and the same 100 on the JVM (Oracle GraalVM 25.0.4.1), all green.

| Suite | Tests | What it holds |
| --- | --- | --- |
| `ResolutionCaseSpec` | 87 | the 83 cases of H.3, each under all 512 combinations of answers to the nine questions; that every case has an id, a source and an expectation; that a case turns on a question only where the two readings differ, and that every question has a case; the count of the cases by group |
| `FormatSetSpec` | 13 | `Length` in every unit of DOCX; `FormatSet` by itself (one value per property, typed access, absent against zero, a later level laid over); tab stops that add up the same however three levels are grouped; `MarkOff` with an id of its own and exclusive with its mark; the resolver's diagnostics; the toggle command without a style, in a bold style, and where two bold styles have toggled each other off |

A case that expects one result must get it from all 512 resolvers. That is how the spike knows that 70 cases
do not depend on any open point. A case that turns on a question must get the one result from the 256 resolvers
that answer it literally and the other from the 256 that do not, whatever they answer to the other eight. As a
check on the checks, the exclusive or of the toggle rule was once replaced by an or: five cases failed.

**The sources, and how they were read.** ECMA-376 part 1 through pages on the web, one at a time; no file was
downloaded, the PDF of the standard not either.

- An HTML copy of the first edition at `webapp.docx4java.org/OnlineDemo/ecma376/WordML/`: the pages on the style
  hierarchy, style inheritance, `style`, `basedOn`, `docDefaults`, `rPrDefault`, `pPrDefault`, `pStyle`,
  `rStyle`, `tblStyle`, `b`, `i`, `caps`, `vanish`, `u`, `ind`, `tabs`, `tab`, the tab types, `defaultTabStop`,
  table styles, `tblStylePr`, the region types, `tblLook`, the band sizes, `cnfStyle`, numbering in paragraph
  styles, `numPr`, `ilvl`, `numId`, `lvl` with its `pPr`, `rPr` and `pStyle`, `lvlOverride`, `startOverride`,
  `suff`, `numStyleLink`, `styleLink`, and two compatibility settings for tabs. That copy has no page for
  17.7.3.
- 17.7.3, toggle properties, and 17.7.4.6, `link`, from a page that carries the current edition in Chinese and
  English, `hellowac.github.io/ecma-376-zh-cn`, chapter 17.7.
- Microsoft's notes on its own implementation, [MS-OI29500]: on 17.7.8 (paragraph styles), 17.7.6.6
  (`tblStylePr`) and 17.4.55 (`tblLook`); Microsoft's article "OpenXML styles 101: understanding table style
  conditional formatting"; and two articles by Eric White on style inheritance and on table cells.

The sub-clause numbers in the cases are the ones these pages gave. Where a case names a chapter only (17.3.1
for paragraph properties, 17.3.2 for run properties, 17.7.5 for the document defaults, 17.9 for numbering), the
element it names is what identifies the rule. Two of the pages contradict themselves in an example (`numId` 0 as
a definition, `ind` with the wrong attribute names); the rule was taken, not the example.

### H.1 The rules the resolver follows

Everything in this section has one reading, and the cases named hold it.

1. **Six levels, in this order** (17.7.2): document defaults; the table style; numbering; the paragraph style;
   the character style; direct formatting. A later level overrides an earlier one property by property and mark
   by mark; what it does not name stays (DEF-1, DEF-3, TBL-2, TBL-3, CHR-2, CHR-3, PAR-8).
2. **A level of styles is a chain** (17.7.1, 17.7.4.3): a style, the style it is based on, and so on, the root
   first. The parent has to be of the same type; a parent that is not there or is of another type is ignored and
   the style is a root (PAR-1, PAR-5, PAR-6, CHR-1). A later style of the chain may switch off what an earlier
   one switched on (PAR-2).
3. **What names no style has the default style of its type** (17.7.4, `style`), the last one if several claim to
   be it, and none if none does (DEF-3, DEF-4, CHR-4, TBL-18). No document defaults at all means that the
   defaults are the application's: the resolver starts from nothing (DEF-2).
4. **Toggle properties are combined, not overridden** (17.7.3). They are twelve: bold and italic with their
   complex-script twins, capitals, small capitals, strike, hidden, outline, shadow, emboss, imprint. For each by
   itself (TOG-2, TOG-10, TOG-12):
   - what the run itself says stands, on or off (TOG-6, TOG-7, DEF-6, OFF-1);
   - otherwise "on" in the document defaults stands, and "off" there says nothing (DEF-5, DEF-7);
   - otherwise the property is on if an odd number of the three levels table, paragraph and character say so
     (TOG-1);
   - and a level says what the nearest style of its chain says: bold in a style and in its parent is bold once
     (PAR-3, TOG-8), and "not bold" in a style hides its parent's bold (PAR-4) and nothing else: against another
     level it changes nothing (TOG-9).
   Underline is not one of the twelve and overrides like any value (TOG-11, OFF-2, OFF-4).
5. **A linked pair is two styles** (17.7.4.6): on a paragraph the paragraph style, on a run the character style,
   and nothing in the resolution follows the link (LNK-1, LNK-2, LNK-4). Where both meet on one run they combine
   like any two styles, toggles included (LNK-3).
6. **A table style is one level with up to thirteen formats** (17.7.6): one for the whole table and twelve for
   regions, each for paragraphs, runs and cells (TBL-17). The whole table comes first and the corners last (TBL-1, TBL-7,
   TBL-19). A region that the table does not switch on is not applied (TBL-9). Bands are groups of one row or
   column unless the style gives a size (TBL-4, TBL-11). A later row that is marked as a header row takes the
   first row's format (TBL-13). Inside the level a later format overrides, also for a toggle property: bold for
   the whole table and for its first row is bold (TBL-16). Along `basedOn` a region overrides the same region
   value by value (TBL-15).
7. **Numbering stands at two places** (17.7.2, 17.7.8, 17.9). When the paragraph itself names the numbering, the
   level's paragraph properties come with the direct formatting: over the paragraph style and under the
   paragraph's own values, attribute by attribute (NUM-1, NUM-2, NUM-3). When a paragraph style brings the
   numbering, the level comes before the style, and the style's values win (NUM-4, NUM-6, NUM-12). "Not
   numbered" on a paragraph, `numId` 0, takes the style's numbering away (NUM-8). The run properties of a level
   format the label and never the text (NUM-7). The level of a numbered style is the one that names the style,
   and a level written into the style is ignored (NUM-10).
8. **Tab stops add up over all levels** (17.3.1, `tabs`), a level may clear a stop of an earlier one, and a
   hanging indent is a tab stop where the other lines begin (TAB-1, TAB-2, TAB-3, TAB-5, TAB-6, TAB-7, TAB-8,
   NUM-11).
9. **The parts of an indent are inherited one by one** (17.3.1, `ind`): a new left indent keeps the hanging
   indent of the level before (PAR-10, NUM-3).

Where the standard says nothing and no second reading suggests itself, Ember decides, and the case says so in
its source: a cycle of `basedOn` ends where it would close and is reported (PAR-7; in a document it is a
violation, 5.3.4); a tab stop at a position where an earlier level has one replaces it, and a position is
cleared when it is equal (TAB-4); of the numbering of a paragraph and that of its style only one formats
(NUM-9); and an "off" resolves to nothing and is never in a result (OFF-3, OFF-5).

### H.2 The nine open questions

"Literal" is the standard's text as it stands, or where it is silent the reading that follows from its general
rules. The resolver of the spike follows the literal reading everywhere but for the last two, where Ember's own
model has decided. Nothing here is verified in Word. Appendix R has what LibreOffice does at each point; since
D-WL160 Ember's default follows it at `BandStart` and `StyleNumbering` too.

| Question | Literal reading | Other reading | Cases | Where it shows |
| --- | --- | --- | --- | --- |
| `Toggle` | a toggle property is the exclusive or of the table, paragraph and character levels (17.7.3, with the standard's own example) | a value in the paragraph style replaces what the table style said, and only the character style toggles against it (Microsoft's note on 17.7.8: Word does this) | TOG-3, TOG-4, TOG-5 | a bold paragraph style in the bold header row of a table: not bold by the standard, bold in Word |
| `RegionOrder` | column bands, row bands, first and last row, first and last column, corners (17.7.6) | row bands, column bands, first and last column, first and last row, corners (Microsoft's note on 17.7.6.6: Office does this) | TBL-5, TBL-6 | where a row band crosses a column band, and where the first row meets the first column |
| `LookDefault` | a table without `tblLook` switches on nothing but the bands, 0x0000 (17.4.55) | first row, first column and row bands, 0x04A0 (Microsoft's note on 17.4.55: Word assumes this) | TBL-10 | every table that has a style and no `tblLook` |
| `Corners` | a corner format applies to the corner cell; nothing in `tblLook` switches it | a corner needs its row and its column switched on (Microsoft's note on 17.4.55) | TBL-8 | the top left cell of a table with a header row and no special first column |
| `BandStart` | the bands are counted from the first row and column of the table | the count begins behind a first row or column that has a format of its own | TBL-12 | which rows are shaded in every banded table with a header row |
| `TableInheritance` | region by region: the regions of a style and of its parent lie over the whole-table formats of both | style by style: all of the parent, then all of the child | TBL-14 | a table style that is based on another and changes the whole-table format |
| `StyleNumbering` | the level lies under the whole chain of paragraph styles (17.7.2) | the level lies directly under the style that carries the numbering (17.7.8: "before the style") | NUM-5 | a numbered style that is based on a style with an indent |
| `MissingStyle` | a reference to a style that is not there gives no style of that type, not the default either (`pStyle`, `rStyle`) | it gives the default style, as if nothing were named (5.3.4) | PAR-9, CHR-5 | a pasted paragraph whose style the document does not have |
| `FirstLine` | `hanging` and `firstLine` are two attributes that are inherited one by one, and where both are there `hanging` stands (17.3.1, `ind`) | the indent of the first line is one value, and the later level stands | PAR-11 | a first-line indent set on a paragraph whose style has a hanging indent |

The thirteen cases that turn on a question, with both results:

| Case | Literal reading | Other reading |
| --- | --- | --- |
| TOG-3, bold in the table style, the paragraph style and the character style | bold | not bold |
| TOG-4, a bold paragraph style in a table whose style is bold | not bold | bold |
| TOG-5, a paragraph style that says "not bold" in a table whose style is bold | bold | not bold |
| TBL-5, a cell in a row band and in a column band | the row band's shading | the column band's shading |
| TBL-6, the first row meets the first column, no corner format | the first column's shading | the first row's shading |
| TBL-8, the top left cell with only the first row switched on | the corner's shading | the first row's shading |
| TBL-10, a table that says nothing about its look | the odd row band's shading | the first row's shading |
| TBL-12, the row below a first row with a format of its own | the even band | the odd band |
| TBL-14, the parent formats the first row, the child the whole table | the parent's first-row shading | the child's whole-table shading |
| NUM-5, a numbered style based on a style with an indent | the indent of the base style, 240, with the level's hanging indent | the indent of the level, 720, with its hanging indent |
| PAR-9, a paragraph that names a style which is not there | the document defaults alone | the default paragraph style |
| CHR-5, a run that names a character style which is not there | no character style | the default character style |
| PAR-11, a first-line indent over a style's hanging indent | the hanging indent stays | the first line is indented |

### H.3 The cases: the fixtures of WL2

83 cases in nine groups, as data in `ResolutionCases.scala`: a style sheet, numbering definitions, a paragraph
with its place in a table, a run, and what is expected, with the source of the expectation. They are the
fixtures the acceptance of WL2 names (section 9). The table style of the TBL cases is one style with ten
regions on a table of four rows and three columns; the numbering of the NUM cases is the standard's own example,
a level at 720 with a hanging indent of 360 and a list tab at 720.

| Id | Case | From | Turns on |
| --- | --- | --- | --- |
| DEF-1 | document defaults reach a paragraph and a run that say nothing | 17.7.5 docDefaults, with the standard's example: bold and centred |  |
| DEF-2 | a style sheet without defaults gives nothing: the defaults are the application's | 17.7.5 docDefaults: omitted means application-defined |  |
| DEF-3 | the default paragraph style lies over the document defaults | 17.7.2 levels 1 and 4; 17.7.4 style, attribute default |  |
| DEF-4 | of two styles that claim to be the default, the last is it | 17.7.4 style, attribute default |  |
| DEF-5 | bold in the document defaults stays bold under a paragraph style that is bold too | 17.7.3: true in the document defaults is true, whatever the styles say |  |
| DEF-6 | only the run itself takes bold out of bold document defaults | 17.7.3: direct formatting is used as it is |  |
| DEF-7 | "not bold" in the document defaults adds nothing: a bold style is bold | 17.7.3: the defaults count only when they say true |  |
| PAR-1 | a chain of three styles: each overrides what it names and inherits the rest | 17.7.1 style inheritance; 17.7.4.3 basedOn |  |
| PAR-2 | a later style switches off what an earlier one switched on | 17.7.1: a later level overrides, also by turning a property off; 17.3.2 u is no toggle |  |
| PAR-3 | bold in a style and in the style it is based on is bold, not bold twice | 17.7.3: inside one level the first value found along basedOn is the level's |  |
| PAR-4 | "not bold" in a style hides the bold of the style it is based on | 17.7.3: the first value found is false, so the paragraph level says false |  |
| PAR-5 | a style based on a style that is not there is a root | 17.7.4.3 basedOn: a reference without a style is ignored |  |
| PAR-6 | a paragraph style based on a character style is a root | 17.7.4.3 basedOn: the parent has to be of the same type, or the element is ignored |  |
| PAR-7 | two styles based on each other resolve, and the one that is named has the last word | Ember: the standard is silent on a cycle; it is a violation (5.3.4) and the chain ends where it closes |  |
| PAR-8 | the paragraph's own value overrides its style, also when it is zero | 17.7.2 level 6, direct formatting |  |
| PAR-9 | a paragraph that names a style which is not there | 17.3.1 pStyle: no paragraph style is applied; the plan (5.3.4) resolves it like the default style | `MissingStyle` |
| PAR-10 | the parts of an indent are inherited one by one: a new left indent keeps the hanging one | 17.3.1 ind: an attribute that is omitted keeps the value of the level before |  |
| PAR-11 | a first-line indent on a paragraph whose style has a hanging indent | 17.3.1 ind: hanging and firstLine are two attributes, and of the two hanging stands | `FirstLine` |
| CHR-1 | a chain of character styles | 17.7.1; 17.7.4.3 basedOn |  |
| CHR-2 | a character style overrides what the paragraph style gives its runs, value by value | 17.7.2 levels 4 and 5 |  |
| CHR-3 | the run's own value overrides its character style | 17.7.2 level 6 |  |
| CHR-4 | the default character style reaches a run that names none | 17.7.4 style, attribute default: for every object of the type that names no style |  |
| CHR-5 | a run that names a character style which is not there | 17.3.2 rStyle: no character style is applied; the plan (5.3.4) resolves it like the default style | `MissingStyle` |
| TOG-1 | a bold character style in a bold paragraph style is not bold | 17.7.3: exclusive or of the paragraph and the character level |  |
| TOG-2 | every toggle property is combined by itself: bold from one level, italic from another | 17.7.3 |  |
| TOG-3 | bold in the table style, the paragraph style and the character style | 17.7.3: true at an odd number of levels is true; Microsoft's note on 17.7.8 for Word | `Toggle` |
| TOG-4 | a bold paragraph style in a table whose style is bold | 17.7.3, the standard's own example: not bold; Microsoft's note on 17.7.8: Word sets bold | `Toggle` |
| TOG-5 | a paragraph style that says "not bold" in a table whose style is bold | 17.3.2.1 b: false in a style leaves the state as it is; Microsoft's note on 17.7.8: Word sets the value | `Toggle` |
| TOG-6 | bold on the run itself is bold, whatever three bold styles make of each other | 17.7.3: direct formatting is looked at first and used as it is |  |
| TOG-7 | "not bold" on the run itself is not bold, whatever the styles say | 17.3.2.1 b: false as direct formatting switches bold off |  |
| TOG-8 | a chain of two bold character styles counts once against a bold paragraph style | 17.7.3: the chain is one level; the levels are combined, not the styles |  |
| TOG-9 | a character style cannot switch off the bold of a paragraph style by saying "not bold" | 17.3.2.1 b: false in a style leaves the state as it is |  |
| TOG-10 | capitals and small capitals are two toggle properties, and both can be on | 17.7.3: caps and smallCaps are both in the list of twelve |  |
| TOG-11 | underline is no toggle property: underlined twice is underlined | 17.3.2 u: not in the list of 17.7.3; a later level overrides |  |
| TOG-12 | hidden text that a character style hides again is shown; its strike stays | 17.7.3: vanish and strike are toggle properties |  |
| LNK-1 | a linked pair used on a paragraph is its paragraph style | 17.7.4.6 link: one style for the user, two in the file |  |
| LNK-2 | a linked pair used on a run is its character style, and the paragraph gets nothing | 17.7.4.6 link |  |
| LNK-3 | both halves of a linked pair on one run: the size stands, the bold toggles off | 17.7.3 has no exception for a linked pair; 17.7.4.6 does not speak of resolution |  |
| LNK-4 | a link to nothing, or to a style of the same type, changes no resolution | 17.7.4.6 link: such a link is ignored |  |
| TBL-1 | the whole-table format reaches the cell, the paragraph and the run | 17.7.6 table styles; 17.7.2 level 2 |  |
| TBL-2 | a table style lies over the document defaults | 17.7.2 levels 1 and 2 |  |
| TBL-3 | a paragraph style lies over the table style | 17.7.2 levels 2 and 4 |  |
| TBL-4 | row bands: the second row is in the even band | 17.7.6 band1Horz, band2Horz; band size 1 when none is given |  |
| TBL-5 | a cell in a row band and in a column band | 17.7.6: column bands, then row bands; Microsoft's note on 17.7.6.6: row bands, then column bands | `RegionOrder` |
| TBL-6 | the cell where the first row meets the first column, in a style without corners | 17.7.6: first row, then first column; Microsoft's note on 17.7.6.6: first column, then first row | `RegionOrder` |
| TBL-7 | a corner format lies over row and column | 17.7.6: the corners are applied last |  |
| TBL-8 | the top left cell when only the first row is switched on | 17.4.55 tblLook has no flag for a corner; Microsoft's note: a corner is a special row and a special column | `Corners` |
| TBL-9 | a region that the table does not switch on is not applied | 17.4.55 tblLook |  |
| TBL-10 | a table that says nothing about its look | 17.4.55 tblLook: 0x0000 when omitted; Microsoft's note: Word assumes 0x04A0 | `LookDefault` |
| TBL-11 | bands of two rows: the second row is still in the odd band | 17.7.6 tblStyleRowBandSize |  |
| TBL-12 | the row below a first row that has a format of its own | 17.7.6 says how many rows a band has, and not where the count begins | `BandStart` |
| TBL-13 | a later row that is marked as a header row takes the first row's format | 17.7.6 firstRow: also for every later row with tblHeader |  |
| TBL-14 | a table style whose parent formats the first row and which itself formats the whole table | 17.7.1 and 17.7.6 together: the standard does not say how regions are inherited | `TableInheritance` |
| TBL-15 | a region of a table style overrides the same region of its parent, value by value | 17.7.1: a later level overrides what it names and keeps the rest |  |
| TBL-16 | bold for the whole table and for its first row is bold: regions override, they do not toggle | 17.7.6: a later format overrides an earlier one; 17.7.3 combines the table level as one |  |
| TBL-17 | a region gives paragraph properties to the paragraphs of its cells | 17.7.6.6 tblStylePr: a region holds paragraph, run, table, row and cell properties |  |
| TBL-18 | the default table style reaches a table that names none | 17.7.4 style, attribute default |  |
| TBL-19 | the bottom right cell with last row and last column switched on | 17.7.6 seCell |  |
| NUM-1 | a numbered paragraph takes the indents of its level | 17.9 lvl, pPr: for every paragraph that names the definition and the level |  |
| NUM-2 | numbering on the paragraph itself: the level's indent beats the paragraph style's | 17.7.2 level 6: direct numbering is applied with its paragraph properties |  |
| NUM-3 | the paragraph's own indent beats the level's, and the hanging indent of the level stays | 17.9 lvl, pPr: the paragraph's own properties override; 17.3.1 ind: attribute by attribute |  |
| NUM-4 | numbering through a paragraph style: the style's indent beats the level's | 17.7.8 numbering in paragraph styles: the level is applied before the style |  |
| NUM-5 | a numbered style that is based on a style with an indent | 17.7.2 puts numbering before paragraph styles; 17.7.8 puts the level before "the style" | `StyleNumbering` |
| NUM-6 | a style based on a numbered style inherits the numbering and overrides the level's indent | 17.7.1; 17.7.8 |  |
| NUM-7 | the run properties of a level format the label and not the text | 17.9 lvl, rPr: only the numbering text itself |  |
| NUM-8 | "not numbered" on a paragraph takes away the numbering of its style, and the level's indents with it | 17.9 numId: the value 0 removes numbering at a level of the hierarchy |  |
| NUM-9 | numbering on the paragraph replaces the numbering of its style: one level formats, not two | 17.7.2 level 6; that the style's level no longer applies is Ember's reading |  |
| NUM-10 | the level of a numbered style is the one that names the style | 17.9 numPr and the pStyle of a level: a level written into the style is ignored |  |
| NUM-11 | the list tab of a level and its hanging indent are one tab stop | 17.9, the standard's example: a tab of type num at 720 beside ind left 720, hanging 360 |  |
| NUM-12 | a numbering level lies over the table style | 17.7.2 levels 2 and 3 |  |
| TAB-1 | the tab stops of a style are added to those of the style it is based on | 17.3.1 tabs: the stops of every level are added to each other; the standard's 2160 and 5040 |  |
| TAB-2 | a style clears a stop of the style it is based on | 17.3.1 tab, type clear: the stop is removed |  |
| TAB-3 | the paragraph itself clears a stop of its style | 17.3.1 tab, type clear |  |
| TAB-4 | a stop where an earlier level has one replaces it | Ember: the standard does not say what two stops at one position are |  |
| TAB-5 | a cleared stop can be set again further down, and clearing where no stop is does nothing | 17.3.1 tabs and tab: levels in their order |  |
| TAB-6 | a hanging indent is a tab stop where the other lines begin | 17.3.1 tabs: a hanging indent always creates a custom tab stop at its place |  |
| TAB-7 | the stops of the paragraph style, of the numbering level and of the paragraph add up | 17.3.1 tabs; 17.7.2 |  |
| TAB-8 | the stops of a table style and of a paragraph style add up | 17.3.1 tabs: every level of the hierarchy |  |
| OFF-1 | "not bold" on a run in a bold style | 17.3.2.1 b with the value false as direct formatting |  |
| OFF-2 | "not underlined" on a run in an underlined style | 17.3.2 u: a later level overrides |  |
| OFF-3 | an "off" against nothing resolves to nothing, and no "off" is ever in a result | Ember (D-WL2) |  |
| OFF-4 | "not underlined" in a character style overrides an underlined paragraph style | 17.7.2 levels 4 and 5; underline is no toggle property |  |
| OFF-5 | an "off" against a mark with a value takes the inherited value away | Ember: WordprocessingML has no form for it (F-WL5-12) |  |

### H.4 Findings

* **F-WL5-1, the resolver is small, pure and the same on both platforms.** 319 lines for the resolver and 692
  for what it resolves over, no platform code, no dependency beyond `ember-core` and the standard marks of
  `ember-rich-text`. 83 cases under 512 readings run in 2.3 seconds on Scala.js and in 1.1 on the JVM, which is
  a duration and not a measurement. *Decides:* 5.3.5 as a design. The cache by node and style sheet and the
  closed records for the views were not built.
* **F-WL5-2, D-WL1 holds.** `FormatSet` as the twin of `MarkSet` carries everything the cases need: one value
  per property, typed access by a key, "absent" kept apart from "zero" (PAR-8), levels laid over each other
  property by property. One thing the plan only mentioned is in the trait now: a property says how it lies over
  an earlier level, and tab stops are the one that does (rule 8). The merge has to give the same result however
  the levels are grouped, because a table style is folded region by region before it meets the paragraph style;
  a test holds that. *Decides:* D-WL1 is confirmed. `FormatProperty` gets `over`.
* **F-WL5-3, D-WL2 holds, with three additions to the mark descriptor.** (a) `MarkOff` needs a mark id of its
  own, made from its target's. With the target's id a set could hold only the mark or its "off", which would be
  tidy, but every line of today's code that asks `marks.contains(Strong.markId)` would take "not strong" for
  strong. With an id of its own, code that does not know "off" passes it by. (b) A set must not hold a mark and
  its "off" together: that is an exclusion in the sense of the descriptor's `excludes`, kept where marks are
  put and checked by the validator. (c) The descriptor needs a field the plan does not have: how the mark
  resolves, by override or as a toggle. Without it the resolver cannot tell bold from underline. *Decides:* the
  table of 5.3.1.
* **F-WL5-4, "off" means two things, and a style editor has to know.** On a run "not bold" is absolute. In a
  style it is weaker than it looks: it hides the bold of the style's own parents (PAR-4) and does nothing
  against another level, because a toggle property that is false at a level simply does not count (TOG-9). A
  character style cannot take the bold out of a heading. For a mark that overrides, such as underline, "off" in
  a style does what one expects (OFF-4). *Decides:* the style dialog of WL2 offers "off" for a toggle mark only
  with this meaning, and the commands that clear formatting work on the run, not through a style.
* **F-WL5-5, the plan had numbering at one place in the hierarchy, and it has two.** 5.3.5 put the numbering
  level before the paragraph style chain. That is right when a style brings the numbering. When the paragraph
  itself names it, which is what the list button of a toolbar does, the level comes with the direct formatting
  and beats the style's indent (NUM-2). With the plan's order every such list would have been indented by its
  paragraph style instead of its level. *Decides:* 5.3.5 is corrected. Open beside it is `StyleNumbering`.
* **F-WL5-6, bold on bold is not bold, and that reaches the commands.** By rule 4 a bold character style inside
  a bold paragraph style is not bold (TOG-1), and so are the two halves of a linked pair when they meet on one
  run (LNK-3): the size stands and the bold is gone. The standard makes no exception for a linked pair, and
  what Word shows there was not seen. *Decides:* `ApplyStyle` of 5.3.7 never puts the character half of a
  linked style on a run of a paragraph that has the paragraph half. And the toggle command has to ask the
  resolver: where two styles have toggled each other off, "make this bold" writes the mark although two styles
  around it say bold (a test of `StyleAwareToggle`).
* **F-WL5-7, capitals are two marks, not one with two values.** `caps` and `smallCaps` are two of the twelve
  toggle properties, combined each by itself, and both can be on at once (TOG-10). The `Capitals (all, small)`
  of 5.3.1 cannot hold "capitals from the paragraph style, toggled by a character style, small capitals
  beside". *Decides:* two presence marks, `AllCaps` and `SmallCaps`, both toggles. `Hidden` is a toggle as
  well. `NoProof` is a presence mark that overrides.
* **F-WL5-8, a table style needs more than `StyleNode` has.** The plan's node has one `block` set, "paragraph
  (or table) properties". A table style has both at once, for the paragraphs in the table and for its cells,
  and so has each of its regions; rows and the table itself make it up to five sets. It also has two band
  sizes. A style needs the flag that makes it the default of its type, and "the last one wins" is a rule about
  the order of the styles in the head. *Decides:* 5.3.4.
* **F-WL5-9, table style regions are where the standard and Word part most.** Five of the nine questions are
  about them: `RegionOrder`, `LookDefault`, `Corners`, `BandStart`, `TableInheritance`. For the first three
  Microsoft has written down what Office does, and it is not what the standard says. For the last two nothing
  was found on either side. *Decides:* nothing before WL3. The table style resolver is built with the five
  switches it has here, so that the check in Word at DX2 is a change of defaults and not of code.
* **F-WL5-10, the toggle rule itself has a second reading, and it is Word's.** Microsoft's note on 17.7.8 says
  that Word does not toggle a paragraph style against the table style: a value in the paragraph style is taken
  as it is. The standard's own example says the opposite. The difference shows in every table whose style makes
  a row bold and whose cells hold a bold paragraph style (TOG-3, TOG-4, TOG-5). *Decides:* nothing yet; the
  switch is `Toggle`. Recommended for WL2, to be confirmed in Word: follow Microsoft's notes where there is one
  (`Toggle`, `RegionOrder`, `LookDefault`, `Corners`), because the documents come from Word and Q-WL5 wants
  them to look as they do there; stay literal where there is none.
* **F-WL5-11, a style that is not there: the two readings need not fight.** The standard gives a paragraph
  with a dangling `pStyle` no paragraph style at all; the plan gives it the default style, because a paste must
  never break a document. Ember cannot say "no style" on a paragraph, since a paragraph that names none has the
  default. But the DOCX import can: for every style id that a document names and does not define it creates an
  empty style of that id. The reference then resolves to nothing, which is the standard's reading, and Ember's
  own rule stays what the plan says. *Decides:* 5.3.4 keeps its rule; DX1 gets this step.
* **F-WL5-12, a first-line indent is one value in Ember and two attributes in the file.** Read literally, a
  `firstLine` at a later level does not undo a `hanging` of an earlier one: both are then there, and `hanging`
  stands (PAR-11). Ember's `FirstLineIndent` is one signed value, and the later level stands, which is the only
  thing an editor can mean. *Decides:* Ember's model stays. What Word shows for such a file belongs to the
  check at DX1, and if Word reads it literally the import has to resolve it away. An "off" against a mark with
  a value is a smaller case of the same kind: WordprocessingML has no form for it (OFF-5). Recommended: the
  validator refuses a `MarkOff` whose target is not a presence mark, and "clear the font size" removes the
  mark.
* **F-WL5-13, tab stops: what the resolver returns and what it leaves to others.** The stops of all levels,
  and the one a hanging indent brings, as one list. Two compatibility settings change the second part
  (`noTabHangInd`, and one that keeps the tab behind a numbering label away from the hanging indent); they are
  preserved settings in DX1, and whether the layout reads them is for WL5. The automatic stops at every
  `defaultTabStop` behind the last custom one are layout as well.
* **F-WL5-14, what WL3 has to bring for numbering.** A level with block formatting and label marks kept apart;
  the level of a numbered style looked up at import, so that Ember's `Numbering(definition, level)` in a style
  holds the level itself (NUM-10); and three things the pages read did not say: what a label's formatting is
  based on before the level's run properties, whether a level override replaces a level whole or value by
  value, and what a level written beside `numId` 0 means. For the second: an abstract level with an indent of
  720 and an override that names only a new label text keeps the indent under the one reading and loses it
  under the other.
* **F-WL5-15, what could not be read.** The table style diagrams of the standard are pictures; 17.7.3 was read
  in a copy of the current edition and everything else in a copy of the first; Microsoft's notes were read for
  three sub-clauses and not searched through. *Decides:* the first task of WL2 is to read the nine questions
  against the official text, which may close some of them without Word.

### H.5 Not done, not verified

* Anything in Word or LibreOffice. No case is checked against an application, and the nine questions stay open
  until one is at hand (Q-WL5).
* The official text of ECMA-376. The cases come from two copies on the web and from Microsoft's notes.
* The cache of 5.3.5, the closed records `ResolvedBlockFormat` and `ResolvedRunFormat`, and the derived
  invalidation of C-WL5. The prototype knows no document and no node.
* Row and table properties of a table style, `cnfStyle` (which the standard calls an optimisation and the
  resolver does not need), borders and their conflicts between cells.
* The complex-script twins of bold and italic (F-WL4-16), the theme behind fonts and colours, and the DOCX
  mapping of any of this: the cases are written in Ember's terms, each with the element of the standard it
  stands for.
* Level overrides, the start values and the text of a label: numbering beyond the formatting of a level is WL3.
* Speed. The suites ran once per platform under no lock, and the durations above are not measurements.

## Appendix I. Spike S-WL3: evidence (2026-12-15)

Built in the same worktree and on the same branch as the other spikes, after the JavaFX track's FX3 to FX6.
First `master` at `a32f549` was merged into `wl-spikes` (`d220fd8`, a merge and no rebase); then two local
commits: `2d997b7` (the spike) and `5d3cfdd` (printing placement, the swap between flow view and page view, the
bench's last rows). A throwaway module `ember-fx-page-spike` (JVM only, not published, not aggregated by the
root), its group in `build.sbt`, and changes to four files of the JavaFX modules: `FxTextBlock`,
`FxPositionMap` and `FxDocumentView` in `ember-fx`, `FxCaretGeometry` in `ember-fx-input` (251 lines added, 25
removed). The main working tree was read and not touched, but for this file. Nothing was pushed.

**The question.** Do clipped `TextFlow` fragments and the planned emulations hold on JavaFX 25? **Yes.** A
paragraph on two pages is two `TextFlow`s with the same content, each clipped to its lines and shifted to its
page; caret, hit, selection and input hold across the edge; after every edit the pages equal a fresh layout.
Of the twelve features of section 8 that the spike checked, two are native, five emulations hold, four hold
with limits, and character spacing waits for the JDK, as section 8 expected.

### I.1 What was built

| Part | Lines | How |
| --- | --- | --- |
| `PageColumn` | 576 | the page root, an `FxContainerView` that is also the cull (`FxCullingRoot`) and finds the nearest fragment for a hit (`FxFragmentRoot`). Pages of 794 × 1,123 px (A4 at 96 per inch), margins of one inch, a header and a footer ("Seite i von N") outside the body, 24 px between pages. It measures each unit (a paragraph's lines from `getLayoutInfo.getTextLines`, a container's height in the scene), asks S-WL2's composer for pages, and places one `FragmentBox` per fragment: a clip of the body's size with the block's flow shifted into it. The composer runs in a pre-layout pulse listener when a projection or a commit has made the column dirty |
| `PageEditor` | 182 | the session over S-WL2's generated document (rich text, lists, tables, links, pictures, history, clipboard), FX3's `FxDocumentView` with the page root and a paragraph view styled from the spike's settings, FX4's `FxEditorInput`; `show(paged)` swaps between this view and FX3's flow view over the same session |
| `PageCheck` | 156 | the sound check after every edit: each block's flows show the block's text and the same lines; the pages are what the composer says; and the pages equal a fresh layout, made by a second view of a copy of the document in a scene of its own |
| `PageDemo`, `PageSpikeMain`, `PageEvents` | 528 | the demo window (a bar with the state, the check, "Prüfen", "Blocksatz", "Seitenansicht", "Drucken (PDF)"), `--snapshot`, `--print`, `--bench`; printing through `PrinterJob`; real JavaFX events at the content for the tests and the bench |
| `PageBench`, `LatencyProbe` | 367 | the timing run: one real event at a time, 20 ms after the last frame, measured from the event to the end of the layout pulse that shows it, with the share of the projection, of composing pages and of layout |
| `Composer`, `SpikeDocument` | (S-WL2) | not copied: `build.sbt` compiles the two files of `ember-page-spike` into this JVM module, and its `ComposerSpec` with them. The composer needed no change for the JVM |
| `FxTextBlock` and the three other files | 251 | fragments: `split(starts)` makes one mirror `TextFlow` per further page, every change of text or style is copied to the mirrors (`syncMirrors`), `FxTextFragment` knows its line range and answers caret, hit and range shapes clipped to it, `fragmentAt(index, atLineEnd)` chooses by affinity, `FxPositionMap.fragmentOf` and `blockNear`, a trait `FxFragmentRoot` for hits outside every flow, and `FxCaretGeometry` reads the lines of all fragments |
| tests | 1,509 | 32 tests in five specifications, below |

**Commands**, in the worktree:

```
sbt --server "ember-fx-page-spike/Test/testOnly *"                 45 tests; they open JavaFX windows
sbt --server "ember-fx-page-spike/run --pages 10"                  the demo, ten sections (11 pages)
sbt --server "ember-fx-page-spike/run --pages 5 --print <a.pdf> 3" three pages to "Microsoft Print to PDF", no dialog
sbt --server "ember-fx-page-spike/run --pages 300 --bench <b.txt>" the timing run, written to b.txt
sbt --server "ember-fx-page-spike/run --pages 10 --snapshot <c.png>"
```

`--no-cull` turns the viewport cull off. The runs here used `sbt --client` against a server pinned to the
E-cores; the timing runs used `java` directly with sbt's runtime classpath, pinned to the P-cores (I.6).

### I.2 The merge

`master` at `a32f549` (FX3 to FX6 and the JavaFX plan's note on XT-WL6) went into `wl-spikes` with one conflict,
in `build.sbt`, where both sides had added module groups; both were kept. No source file conflicted, and nothing
of S-WL1's core changes collides with the JavaFX modules: after the merge the root's `Test/testOnly *` ran
2,843 tests, S-WL1's `ember-wl-spike` 180 on Scala.js and 180 on the JVM, S-WL2's composer 13, S-WL4's
`ember-docx-spike` 55 and 55, none failed. One design note for C-WL16 (F-WL3-1).

### I.3 Tests

45 tests, all green, in the worktree and again in a fresh clone of the branch at `5d3cfdd` (`git clone` with
`core.autocrlf=false` into a scratch folder, built and tested from nothing on the E-cores in 176 s): there the
JavaFX modules' own suites ran too, `scalajs-ember-fx` 4, `-fx-standard` 36, `-fx-input` 61, `-fx-toolbar` 10,
`-fx-control` 11, `ember-fx-demo` 1, `ember-fx-spike` 9, all green with the four changed files.

| File | Tests | What it holds |
| --- | --- | --- |
| `PageLayoutSpec` | 7 | pages with a header, a body and a footer; a paragraph across an edge as two flows with the same content, clipped and shifted; the edge in pixels (no ink of the next line under the first page's clip, and the next page's first line drawn like the first flow's line, under 2 % of pixels apart); the pages equal a fresh layout after typing, Enter and Backspace at both sides of an edge; justified text and line spacing across an edge; the cull over 30 sections |
| `PageGeometrySpec` | 9 | every index of a split paragraph drawn on the page of its part and hit there again; the affinity at the edge; a selection drawn on both pages and not in the gap; a run background and an underline drawn by each part over its own lines; Down and Up, Left and Right across the edge, with and without Shift; click, Shift+click and a drag across pages; a click in the gap and in a margin; copy across the edge without a break |
| `PageInputSpec` | 5 | typing before and behind the edge; Backspace at the first index of the next page and Delete at the last before the edge; Enter at the edge and undo; a composition at both sides of the edge; typing that flows over the edge |
| `EmulationSpec` | 10 | one test per row of section 8 that is emulated or doubtful (I.4), each measuring geometry and pixels |
| `PageSwapSpec` | 1 | the flow view and the page view swapped twice over one session, with an edit in each view undone in the other (I.8) |
| `ComposerSpec` (S-WL2's) | 13 | the composer, now on the JVM |

Most checks end with the same condition as in S-WL2: `PageCheck.problems` is empty, which includes **the pages
equal a fresh layout of the same document**. On JavaFX that check found two faults in the spike, both in the
measuring of containers (F-WL3-6).

### I.4 The emulations

Section 8 carries the verdicts and their limits. The evidence, from `EmulationSpec` on JavaFX 25.0.5.1:

| Feature | Measured |
| --- | --- |
| first-line indent | a leading spacer of 30 px: the first character at x = 30, the second and third lines at x = 0, no ink in the indent; the model index is the flow's index − 1, and a hit in the indent lands on index 0 |
| hanging indent | padding 30 and a leading `Group` of width −30: the first line's text at x = 0, the later lines at x = 30. A `Region` of negative width is clamped to 0 |
| superscript, subscript | a run at 65 % of the size, moved up by 35 % or down by 20 % of the size with `translateY`: its ink starts above the x-height of the letters before it, or ends below their baseline; the caret has the line's height; the line is no taller than without the run |
| run background | `getRangeShape(start, end, false)` filled behind the flow: two rectangles for a range across a line break, the yellow inside them, none outside |
| underline kinds and colour | `getUnderlineShape` gives one rectangle per line, at the font's underline position within the line; double, dotted, dashed and wavy drawn in red over it, each with red ink and gaps where the kind has them; `getStrikeThroughShape` likewise |
| left tab stops | `TabStopPolicy` with stops at 100 and 250: the text after the tabs at 100 and 250, then the default interval of 48. With a padding of 20 the stop at 100 is still at 100: stops count from the flow's edge |
| right, centre, decimal, leaders | a spacer per tab sized after a first layout: a right stop at 300 ends the text at 300.0, a centred text is centred on 300, a decimal stop puts the separator at 300; leader dots fill the spacer. With `snapToPixel` on, the flow rounds the spacer's width and the stops are 1 px off |
| line spacing | natural pitch 17.04 px (Georgia 15); multiple 1.5 gives 25.57, at least 30 gives 30, exactly 12 gives 12.0 by a negative `lineSpacing`; a hit on the third line of the tight paragraph finds that line; ink reaches above the line's top and is drawn |
| all capitals, small capitals | "Straße und Maß, Größe" shows as "STRAßE UND MAß, GRÖßE" with one character per index; small capitals as lower case raised to capitals at 80 % in their own `Text` nodes, on the same baseline, with the caret moving through them |
| character spacing | the CSS properties of `Text` and `TextFlow` and the methods of `Text`, `TextFlow` and `Font` were listed: none sets the spacing between characters |

### I.5 Printing

`PrinterJob` to "Microsoft Print to PDF", the only printer on this machine and its default; no other printer
was used, and no printer setting was changed (the list was read with `Get-Printer`). `JobSettings.setOutputFile`
named the file, so the printer asked for no file name and no dialog was shown: the step needs no hand.

| Run | File | Pages | Checked |
| --- | --- | --- | --- |
| `--pages 5 --print … 1` | 199,014 bytes, PDF 1.7 | `/Count 1` | rendered back to PNG with Windows' own PDF renderer and looked at: header, body text, footer "Seite 1 von 6" |
| `--pages 5 --print … 3` | 217,096 bytes, PDF 1.7 | `/Count 3` | the same for each page: pages 1 to 3 as on screen, the split paragraph ending on page 2 and continuing on page 3 |

Each page is 793.76 × 1,122.56 units of 1/96 inch, that is A4. The text is text: four embedded font programs
and no image in either file. The first attempt printed page 1 right and pages 2 and 3 blank (F-WL3-11). The PDFs
lie in the session's scratch folder and are in no commit.

### I.6 Timings

One run per size, in series, on Windows 11 and an Intel Core i7-14700KF: Oracle GraalVM 25.3.4.1 (Java
25.0.4.1, the Graal JIT), OpenJFX 25.0.5.1, `-Xmx2g`, started as `java` with sbt's runtime classpath, the
process pinned to the P-cores (affinity 0xFFFF; the JVM saw 16 processors). `LOADRUN.lock` held "ember-word
spikes" from 14:11:10 to 14:11:53 local time (13:11:10 to 13:11:53 UTC); no build ran meanwhile. The
viewport cull was on. Times are from the event at the content to the end of the layout pulse that shows its
result, as median (95th percentile) in ms; "composing" is the composer's share, which is in the total.

| | 10 sections, 11 pages | 100 sections, 103 pages | 300 sections, 312 pages |
| --- | --- | --- | --- |
| first page shown, after `Application.start` | 1,832 | 2,128 | 2,472 |
| of it: document, session and view built | 1,402 | 1,520 | 1,652 |
| first composition | 76 (85 units) | 165 (842 units) | 266 (2,525 units) |
| typing in a paragraph on one page (60 keys) | 2.54 (5.56) | 3.28 (7.29) | 5.71 (10.85) |
| typing before the edge of a split paragraph (60) | 2.15 (4.46) | 3.23 (5.73) | 5.74 (10.26) |
| typing behind the edge (60) | 2.10 (4.32) | 2.15 (4.62) | 6.85 (10.04) |
| of it composing, typing before the edge | 0.39 | 1.24 | 3.51 |
| Enter at the edge (10) | 4.72 (56.50) | 4.46 (48.08) | 10.06 (55.77) |
| Backspace at the edge, joining again (10) | 4.37 (16.44) | 3.47 (18.47) | 7.60 (21.02) |
| Shift+Down across the edge (15) | 1.29 (31.17) | 2.00 (26.40) | 3.83 (33.52) |
| Shift+Up back (15) | 1.10 (1.44) | 1.91 (4.51) | 4.37 (10.55) |
| Shift+click on the next page (10) | 1.04 (9.58) | 4.14 (17.71) | 3.49 (17.47) |
| click on the first page (10) | 0.88 (1.58) | 3.29 (5.30) | 3.61 (9.34) |
| swap to the flow view (3) | 17.45 (27.43) | 61.89 (102.01) | 143.28 (247.56) |
| swap back to the page view (3) | 20.92 (23.34) | 61.95 (84.88) | 133.06 (196.18) |

The places are in the middle of the document: the paragraph on one page is on the middle page, the split one on
pages 6 and 7 of 11, 53 and 54 of 103, 157 and 158 of 312. A warm-up of 40 keys on the first page ran before
and is not in the table. With 10 and 15 samples the 95th percentile is the slowest sample; for Enter (48 to 56
ms) and Shift+Down (26 to 34 ms) it is one slow event against medians of 1 to 10 ms, and the run does not show
whether that is the first use of a code path. The first page includes starting JavaFX; the JVM had run 2.4 to
3.2 s when the bench began. Smoke runs of the bench on the E-cores were not counted.

### I.7 The hand test (done by the owner, no fault)

On the owner's machine, with a German keyboard and, for step 4, the Microsoft IME for Japanese if it is
installed (nothing is to be installed for the test):

```
cd C:\Users\Patrick\IdeaProjects\scala-ee\scalajs-ember-wl
sbt --server "ember-fx-page-spike/run --pages 10"
```

The window shows eleven pages. The bar says how many, where the caret is (`n57:120` is node `n57`, index 120),
what the last input cost, and the check, which should read "✓ Seiten stimmig" or "✓ Seiten = frische
Anordnung" after every step. "Prüfen" runs the full check at once.

1. **Find the split paragraph.** Scroll to the bottom of page 2. Its last paragraph continues at the top of page
   3 (node `n57`; it begins "Einzige Blocksatz Browser"). Clicking in it shows `n57` in the bar on both pages.
2. **Dead keys before the edge.** Click into the last line of page 2. Type `^` then `e` (ê), `´` then `e` (é),
   `` ` `` then `a` (à), and `^` then the space bar (^). Each character appears at the caret on page 2; the
   paragraph may grow and push a line onto page 3. Ctrl+Z takes them back.
3. **Dead keys behind the edge.** The same in the first line of page 3.
4. **Japanese input method, both sides.** Switch to Japanese (Win+Space), type `nihongo`, convert with the
   space bar, commit with Enter, once at the end of the last line of page 2 and once at the start of page 3.
   While composing, the underlined text shows where the caret is, also when it runs over the page's last line;
   after Enter the pages are laid out again. Then select from page 2's last line into page 3's first line
   (Shift+Down) and compose over the selection: the selection is replaced by the committed text. Escape during
   a composition should cancel it and leave the text as it was.
5. **Selection with the mouse.** Drag from the middle of page 2's last paragraph into page 3; Shift+click
   further down on page 3; click in the gap between the pages and in the left margin (the caret goes to the
   nearest line). The selection is drawn on both pages and not in the gap.
6. **Selection with Shift.** From page 2's last line, Shift+Down twice, Shift+Up once, Shift+Right and
   Shift+Left over the edge, Shift+End. Then Ctrl+C and paste into an editor: no line break where the page
   ends.
7. **Without pages.** Switch "Seitenansicht" off: one continuous surface, the selection where it was. Type,
   Ctrl+Z, switch "Seitenansicht" on again: the pages come back with the change and the caret on its page.
8. **Printing** is not needed for the test: the spike printed without a dialog (I.5). If wanted: "Drucken
   (PDF)" opens the print dialog; choose **Microsoft Print to PDF** only. The spike cancels the job for any
   other printer, but a physical printer should not be chosen at all.

What to report: any step where a character landed elsewhere, where the composition showed in the wrong place,
where a selection or a caret was drawn wrongly, or where the check turned red, with the step's number.

**Result.** The owner did this hand test on 2026-12-15 and reported at about 14:26 local time (in the project
chat, relayed by the coordinator) that he found no fault: "Handtests durchgeführt. Nun fehlt aber noch etwas
oder?". Which steps he ran with which input method is not
recorded here.

### I.8 The flow view and the page view over one session

The owner's requirement of 2026-12-15 (5.7.1) came in while the spike ran, and the spike took one test of it.
`PageEditor.show(paged)` disposes the view and the input on it and makes FX3's flow view, or the page view, over
the same `EditorSession`; the history, the composition gate, the clipboard codec and the selection belong to
the session and stay. `PageSwapSpec` types in a split paragraph in the page view and selects across the edge;
in the flow view the selection is the same and drawn, the paragraph is one flow, Ctrl+Z takes back the edit
made in the page view and Ctrl+Y brings it again; after an edit in the flow view and the swap back, the
paragraph is two flows again, the caret is where it was, the page count is the same, the check is sound, and
Ctrl+Z twice takes back the flow view's edit and then the page view's. In the demo the bar's toggle
"Seitenansicht" does it. The price is a new view per swap (I.6: 143 ms at 312 pages), because a view mounts
the whole document.

### I.9 Findings

* **F-WL3-1, the merge and S-WL1.** No conflict with S-WL1's core changes, in text or in compilation, and all
  suites green after the merge (I.2). For C-WL16: the JavaFX modules have walks of their own that start at the
  root and will have to follow `Flow` once there are stories, like the four modules of F-WL1-13:
  `FxDocumentView.textBlocks`, the text that `ember-fx` gives to accessibility, `FxCaretGeometry`'s neighbours,
  select-all in `ember-fx-input`, and `FxPositionMap.ownerOf`. *Decides:* five more entries for C-WL16.
* **F-WL3-2, clipped flows hold.** A paragraph on two pages is two `TextFlow`s with the same children and the
  same width, the second a mirror of the first; each sits in a clip of the page body, shifted so that its part's
  first line is at the clip's top. Because both flows lay out the whole paragraph, the lines are identical in
  both, justified and with any line spacing; nothing like S-WL2's rule for the last justified line is needed. In
  pixels, nothing of the line after the edge is drawn on the first page, and that line on the next page differs
  from the same line in the first flow in under 2 % of its pixels. *Decides:* D-WL12 holds for JavaFX; 5.7.5
  stands as planned.
* **F-WL3-3, one view with fragments, and nothing above it.** As in the browser, a block keeps one view and the
  view has parts. What the parts need is in four files of `ember-fx` and `ember-fx-input` (251 lines): mirrors,
  line ranges, the choice of fragment by affinity, the nearest fragment for a hit outside every flow, and the
  lines of every fragment for the caret's up and down. The model, the commands, the selection, the history, the
  clipboard, and FX4's input with its key tables needed no change. Unlike the browser, Left and Right make no
  extra stop at the edge, because the view resolves the affinity itself. *Decides:* the shape of C-WL11 on
  JavaFX; XT-WL1 is finished by these changes in WL5 (section 12).
* **F-WL3-4, input across the edge.** Typing, Backspace, Delete, Enter and undo at both sides of the edge, the
  caret keys with and without Shift, click, Shift+click and a drag, copy, and a composition at a caret on either
  side all hold (I.3). A composition is shown in the flow that shows its place and in its mirror; while it runs,
  the paragraph may grow over the page's last line, and the pages are composed again when it ends, as the
  composition gate already arranges. The events were JavaFX events at the content, synthetic for the input
  method: real input methods and dead keys are the hand test (I.7). *Decides:* nothing new for FX4's input.
* **F-WL3-5, containers are not mirrored.** A node has one parent in JavaFX, so a list, a quote or a table
  cannot be shown on two pages by one view. The spike keeps them whole as one unit each and clips one that is
  taller than a page. *Decides:* dividing a container across pages needs a container view per fragment over the
  same nodes, sharing its widths (5.7.5 planned this for tables); WL5 builds it, and S-WL3 did not test it.
* **F-WL3-6, measuring containers.** A list measured by its preferred height outside the scene came out 2 px
  shorter than in it (122 against 124 px), and how much depended on what had been laid out before; the fresh
  layout check found it. The spike measures a container in the scene after `applyCss` and a layout pass,
  measures it again in the next pulse when it was measured too early, and caches its height until a commit
  touches a node inside it. A second fault followed: after a change of style the cache kept old heights (124
  against 136 px), because FX3's container views have nothing that changes with their rendering. Text blocks
  have `renderCount`. *Decides:* the JavaFX rules of 5.7.3; WL5 gives container views a render counter.
* **F-WL3-7, pages on whole pixels.** With the pages centred at a fractional x, the line after the edge
  differed from the same line in the first flow in 22 % of its pixels: JavaFX resampled the glyphs at another
  sub-pixel offset. With the page at a whole pixel, under 2 %. *Decides:* page boxes and fragment offsets are
  snapped (5.7.5).
* **F-WL3-8, the fresh layout needs a scene of its own.** The check "the pages equal a fresh layout" builds a
  second view over a copy of the document (the copy built against the second view's schema, because a document
  belongs to one schema) and lays it out in its own `Scene` with CSS, up to four rounds until its column is
  composed. Without the scene its containers measured differently and the check failed where the pages were
  right. *Decides:* how WL5's acceptance check runs on JavaFX (section 9).
* **F-WL3-9, the cull over pages.** FX3's `FxCullingRoot` let the page root cull whole pages without a change
  to `ember-fx`: with 30 sections only the pages near the viewport are visible, and scrolling shows the others.
  A culled page must be made visible to print (F-WL3-11). *Decides:* XT-WL5 is enough as built.
* **F-WL3-10, the emulations.** Section 8 has the verdicts, I.4 the measurements. Four things to know beyond the
  table: `TabStopPolicy` counts from the flow's edge and not from its padding, which is how ECMA-376 counts
  stops, so an indented paragraph's stops need no shift; a flow with emulated stops needs `snapToPixel` off, or
  the stops are a pixel off; a negative `lineSpacing` is accepted and gives "exactly" below the natural height;
  and a leading node of negative width works only as a `Group`. Superscript and small capitals cannot be checked
  through node bounds, because a `Text` in a `TextFlow` reports the line's height: the tests read ink rows.
  *Decides:* section 8's JavaFX column; character spacing waits for JDK-8092100.
* **F-WL3-11, printing.** One `printPage` per page node, the node scaled by 72/96, A4 with no margins, the file
  named in `JobSettings`: no dialog. Two faults on the way: a node prints at its position in its parent, so
  every page but the first was printed off the sheet and the PDF showed blank pages until the view moved the
  node to the origin for its print; and a page hidden by the cull prints nothing unless it is made visible for
  the print. *Decides:* 5.7.7's JavaFX rules. Printed pages are the screen's pages by construction, which is
  half of WL5's acceptance "printed pages equal the pages on screen".
* **F-WL3-12, timings.** Typing stays within one frame at 312 pages (5.7 to 6.9 ms median, 10 to 11 ms at the 95th
  percentile), and the part that grows with the document is the composer, which composes every page after every
  projection: 0.4 ms at 11 pages, 1.2 at 103, 3.5 at 312. It also runs after a change of the selection alone,
  which costs a click 2.3 ms at 312 pages for nothing. The first page takes 2.5 s at 312 pages, of which the
  composer is 0.27 s and building the document, the session and the views most of the rest. *Decides:* compose
  only after a change of the document, and the restart-and-converge of 5.7.2 before WL5's targets are tested;
  the first page waits for the whole document to be mounted, which the estimated heights of 5.7.9 address.
* **F-WL3-13, flow view and page view over one session.** For the owner's requirement (5.7.1), the views swap
  at runtime: the selection, the history and the input's state stay, and edits made in one view are undone in
  the other (I.8). A swap builds the new view whole: 17 ms at 11 pages, 62 ms at 103, 143 ms at 312. A swap
  while an input method composes was not tried; the control ends the composition before it swaps. *Decides:*
  the view option of 5.12; the page modules can stay out of a flow-only build, since the flow view is FX3's own
  and needs none of them.

### I.10 Not done, not verified

* Real input methods and dead keys by a machine: the tests send JavaFX's own events, as FX4's tests do. The
  owner's hand test (I.7) covered them and found no fault.
* Lists, quotes and tables across a page edge (F-WL3-5), headers and footers as stories (the spike's are fixed
  text), notes, columns, sections with different page sizes.
* An incremental composer, time slicing and estimated heights: the spike composes everything at once.
* Accessibility. A mirror flow holds the same text again; whether a screen reader reads a split paragraph twice
  was not checked, and the mirrors may have to be hidden from it.
* Paragraph borders and shading, bidirectional text, zoom, spelling, and a display scale other than 100 %.
* Word: whether Word shows "ß" in all capitals as "SS", and where it puts the extra of a line spacing, were not
  compared.
* A physical printer, a printer with margins, and a dialog: forbidden or not needed.
* A swap during a composition (F-WL3-13).
* Other machines and operating systems; the timings are one run per size on this one.

## Appendix K. WL1: evidence

WL1 began on 2026-12-15 at 14:54 local time, when the owner wrote "Bitte WL1 starten, wir warten nicht auf den
maven release". It was built on the local branch `wl1` in the worktree `scala-ee/scalajs-ember-wl1`, cut from
`master` at `7114c2a` (the release commit of 2.1.0), with LF line endings. After the release the owner allowed the
merge at 16:08 ("Ja, nach master übernehmen"). `master` was fast-forwarded from `7114c2a` to `ee37a1d`, the worktree
removed and `wl1` deleted; `wl-spikes` was left as it was. Since then WL1 continues on `master`. Nothing is pushed.
This appendix collects the evidence of the phase and of its gate (section 9).

### K.1 The commits

| Commit | Items | What |
| --- | --- | --- |
| `b52d7c6` | | the plan, draft 0.9; version 3.0.0-SNAPSHOT |
| `872be91` | C-WL1, C-WL4 | the head as a second root (`Document.headId`, `HeadNode`, `HeadPartNode`, six violations, `OperationError.HeadRule`), `OpaqueElementNode`; `restore` overloads (C-WL13's core half). Ported from S-WL1 with `HeadOperationModelSpec` |
| `07380ba` | C-WL13 | `History` hands the entry's nodes to `Transaction.restore` |
| `df5308d` | C-WL8 | the envelope key `head` with `formatVersion` 2; `CoreJsonSupport.head` |
| `377f8ae` | C-WL6 | `StoryNode`, `Flow` and the seven text walks of the profile; F-WL1-6, F-WL1-7, F-WL1-10, F-WL1-14 (`SelectionInOneStory`) |
| `34bcf73` | | the suites of S-WL1 in `ember-standard-formats` and the 17 fixtures of the 2.x wire format |
| `96ec1a4` | C-WL2, C-WL3 | `FormatSet` and the property types, `MarkType`, `MarkTypes`, `MarkOff`; `TextNode` is a `MarkedNode` |
| `529374f` | C-WL6 | `format` on paragraph, heading, quote and thematic break, `marks` on a break; `BreakKind.Page` and `.Column`; the profile's mark descriptors; `MarkResolver` |
| `8ad3bd7` | C-WL8 | property codecs, `FormatJson`, the wire form of `MarkOff`, `writtenVersion`; unknown marks, properties and head parts under the preserve policy (F-WL1-9) |
| `f9ca5e7` | C-WL7 | `format` on list, list item, table, row, cell and code block, `format` and `marks` on a picture |
| `67aacf6` | C-WL7 | merged cells: `ColumnSpan`, `RowSpan`, `Covered` (D-WL10) with JSON, HTML and Markdown |
| `4858bd8` | C-WL5 | `DerivedIndex`, `StateField.initialFor`, `Commit.invalidated` |
| `ee37a1d` | C-WL9 | `Length` (D-WL3, D-WL21), `Css`, `CssReader`, the presentation of `HtmlShape` and `HtmlFragment`, `setStyle` in the editor |
| `e313b97` | C-WL12 | `HeadReference`; a copy carries the head its content names, a paste merges it by id (D-WL24) |
| `8d805eb` | C-WL16 | the walks of table, input, code highlighting and the clipboard follow `Flow` |
| `485a79b` | XT-WL1, C-WL16 | S-WL3's fragments in `ember-fx`; the five JavaFX walks stay in the body story; F-WL1-5's cell case |
| `c500e53` | | [MIGRATION-3.0.md](MIGRATION-3.0.md), section 6.3 and Q-WL12, appendix K |
| `c5da713` | | the doc comments of the public members WL1 added that had none |
| `a0c9675` | | K.6 and K.7: the timings at 10,000 paragraphs and the bundles |
| `d6ad95a` | C-WL15 (a) | artifacts `scala-ee-ui-ember-<module>`, sbt IDs `ember-<module>`; the boundary checks, tools, CI, READMEs |
| `0a6d3cc` | C-WL15 (b) | `ember-input` in `ember.editor.input`; F-FX4-1 closed, the import rules tightened |
| `681217c` | C-WL15 | the new names in [MIGRATION-3.0.md](MIGRATION-3.0.md); Q-WL12 decided, 6.3, D-WL27 |

Every commit has its tests, and each full run after a commit passed. The last full run, `sbt test` on `485a79b` (all
projects, both rows, the JavaFX suites on the FX thread), passed 225 test tasks.

### K.2 New suites

The suites of S-WL1 (`HeadDocumentSpec`, `HeadOperationModelSpec`, `FlowSpec`, `StoryEditingSpec`,
`StoryCommandModelSpec`, `HeadJsonSpec`, `Json2xFixtureSpec`, `UndoCostSpec`), and: `FormatSpec` (core),
`BlockFormatSpec` (rich-text), `FormatJsonSpec` (json), `BlockFormatJsonSpec`, `FeatureFormatJsonSpec` and
`JoinBehindUnitSpec` (standard-formats), `CellSpanSpec` (table), `DerivedIndexSpec` with a property test over 2,400 random
edits, `LengthSpec`, `CssSpec`, `PresentationProjectionSpec`, `HeadReferenceSpec`, `FragmentHeadSpec` (ten cases of
the head's merge), `TableStoriesSpec`, `CompositionStoriesSpec`, `FragmentStoriesSpec`, `HighlightStoriesSpec`,
`FxStoriesSpec`, `FxFragmentSpec` and `FxFragmentGeometrySpec`.

### K.3 F-WL1-5: the three places that need "opaque"

All three were ported with S-WL1 and each has a test: Backspace and Delete next to a note take the note as a whole
(`StoryEditingSpec`); a paragraph that holds only a note is not empty (`TableStoriesSpec`, inserting a table); a
range that leaves a table takes a note in a cell with the text (`TableStoriesSpec`, new in `485a79b`). The last one
was checked against the rule: with the opaque branch of `discardAcross` disabled, the test fails ("true was not
equal to false": the note stays), and with it, it passes.

### K.4 The 2.x fixtures written by 2.1.0

The 17 fixture documents were written in S-WL1 by the code before the spike (`30567b2`, 2.1.0-SNAPSHOT). For the gate
they were written again by release 2.1.0 itself: `FixtureWriter` and `FixtureDocuments`, copied into a scratch clone
at `v2.1.0` (`7114c2a`) and run on its JVM row. The output is identical to `Fixtures2x.scala`, byte for byte below the
header, whose origin line now names 2.1.0.

### K.5 API: TASTy-MiMa against 2.1.0

TASTy-MiMa 1.4.1 with tasty-query 1.10.0, from a scratch harness outside the repository, as appendix C of the JavaFX
plan describes. Both sides were published from scratch clones into a private Ivy home inside the session's scratch
folder, never into `~/.ivy2`: `v2.1.0` (52 artifacts) and `master` at `485a79b` (3.0.0-SNAPSHOT, the same 52). Each
2.1.0 artifact was compared with its counterpart.

| Row | Artifacts | Without problems | With problems |
| --- | --- | --- | --- |
| Scala.js (`_sjs1_3`) | 28 | 20 | 8: core 7, rich-text 15, list 6, image 3, code 3, table 9, html 9, json 8 (60) |
| JVM (`_3`) | 24 | 15 | 9: the same eight with the same counts, and fx 4 (64) |

Every problem is in section 3 of [MIGRATION-3.0.md](MIGRATION-3.0.md): the constructors, `apply` and `copy` of the
nodes, shapes and contexts that gained a field; the fourth parameter of `Document.build`, `Document.unsafe` and
`DocumentValidator.validate`; `fragmentAt`, `fragmentOf` and `fragments` of `ember-fx`; and four package-private
members. This run is before the renames of C-WL15.

**With the final names (the gate).** The same harness, its new sides renamed: each 2.1.0 artifact
`scalajs-ember-<module>` against `scala-ee-ui-ember-<module>`, published from the gate's clone of `master` at
`681217c` into the private Ivy home.

| Row | Artifacts | Without problems | With problems |
| --- | --- | --- | --- |
| Scala.js (`_sjs1_3`) | 28 | 16 | 12 (202): the eight above with the same 60, and browser 56, browser-support 7, input 58, input-support 21 |
| JVM (`_3`) | 24 | 12 | 12 (167): the nine above with the same 64, and input 58, input-support 21, fx-input 24 |

The problems of the earlier eight and nine artifacts are identical, line by line, to the run before the renames. The
new ones (142 and 103) are all the package move of `ember-input` (C-WL15 (b)), section 1 of
[MIGRATION-3.0.md](MIGRATION-3.0.md): in `ember-input` the 31 classes and the alias `ChordBinding` that left
`ember.editor.browser` (116 `MissingClass` on both rows), and in the four modules above it every member whose
signature names one of them (36 `MissingTermMember`, and 93 internal errors of tasty-query where the old signature
names a type or, on the JVM, a package it no longer finds). Each of those names a moved type or the old package;
none is anything else.

### K.6 Timings at 10,000 paragraphs

`FlowBench`, the source of spike S-WL1 (`cdc8ade`, appendix E), unchanged, built into a scratch copy of each clone of
K.5 and run against release 2.1.0 and against 3.0.0-SNAPSHOT at `485a79b`, in turn: on the JVM straight on `java`
with the class directories (Oracle GraalVM 25.0.4.1, whose JIT is Graal), in Node.js 26.4.0 from the `fullLinkJS`
output. i7-14700KF, every run pinned to the P-cores (affinity 0xFFFF), `LOADRUN.lock` held from 17:07:32 to 17:11:57
local time, two rounds. Medians in microseconds, the lower and the higher of the two rounds.

| At 10,000 paragraphs (34,913 nodes) | JVM, 2.1.0 | JVM, 3.0 | Node.js, 2.1.0 | Node.js, 3.0 |
| --- | --- | --- | --- | --- |
| typing one character | 28.7 to 31.3 | 10.0 to 10.4 | 30.8 to 33.5 | 14.6 |
| undo of that keystroke | 6,690 to 7,030 | 5.2 to 5.3 | 43,080 to 45,590 | 6.9 to 7.0 |
| redo of it | 6,650 to 6,920 | 3.3 to 3.4 | 42,730 to 45,280 | 6.3 |
| Backspace at a run boundary (`previousRun`) | 2,320 to 2,460 | 12.5 | 9,690 to 10,510 | 15.6 to 15.7 |
| Delete at a run boundary (`nextRun`) | 2,280 to 2,460 | 9.7 to 9.9 | 8,780 to 9,490 | 14.1 |
| Backspace at the last paragraph's start (the join) | 2,420 to 2,550 | 133 to 134 | 9,020 to 9,710 | 375 to 390 |
| Enter at the same place (the split) | 173 to 181 | 101 | 302 to 317 | 239 to 246 |
| a mark switched on over one word (range formatting) | 5,130 to 5,410 | 25 to 26 | 17,730 to 19,290 | 32.1 to 32.4 |
| the mark switched off again | 5,070 to 5,270 | 17.1 to 17.6 | 17,680 to 19,070 | 27.2 to 27.4 |

At 1,000 paragraphs 3.0 takes 28 to 31 microseconds for `previousRun` and 49 to 54 for the mark on the JVM, 16 and
33 to 35 in Node.js: what happens inside one paragraph no longer grows with the document. At 10,000 paragraphs
`previousRun`, `nextRun` and range formatting are 180 to 700 times faster than in 2.1.0, undo and redo 1,200 to 7,200
times. The qualifier of F-WL1-12 holds as written: what crosses a top-level
block grows with the length of the root's child list. The join takes 112 to 125 microseconds at 1,000 paragraphs and
133 to 134 at 10,000 on the JVM, 106 to 109 and 375 to 390 in Node.js; the split 120 to 130 and 101 on the JVM, 91 to
94 and 239 to 246 in Node.js. That is one look through, and one copy of, a list of 10,000 ids, not a walk over the
document.

### K.7 Bundles

The three content-profile bundles (`fullLinkJS`, as `tools/measure-editor-bundles.mjs` counts them), built in the
two clones of K.5: release 2.1.0 and 3.0.0-SNAPSHOT at `485a79b`. The budget of 6.2 is 6 %.

| Profile | Bytes | gzip | Brotli |
| --- | --- | --- | --- |
| text | 2,160,274 → 2,268,648 (+5.02 %) | 303,283 → 317,414 (+4.66 %) | 214,240 → 224,097 (+4.60 %) |
| markdown | 2,779,316 → 2,889,897 (+3.98 %) | 388,191 → 403,067 (+3.83 %) | 274,437 → 284,026 (+3.49 %) |
| standard | 3,156,531 → 3,281,568 (+3.96 %) | 435,900 → 452,425 (+3.79 %) | 303,211 → 314,507 (+3.73 %) |

All three are within the budget; the text profile, the smallest, has the least room left (about 1 %).

**With the final names (the gate)**, built in the gate's clone at `681217c`:

| Profile | Bytes | gzip | Brotli |
| --- | --- | --- | --- |
| text | 2,160,274 → 2,266,214 (+4.90 %) | 303,283 → 317,994 (+4.85 %) | 214,240 → 223,897 (+4.51 %) |
| markdown | 2,779,316 → 2,887,463 (+3.89 %) | 388,191 → 403,587 (+3.97 %) | 274,437 → 284,531 (+3.68 %) |
| standard | 3,156,531 → 3,279,076 (+3.88 %) | 435,900 → 452,709 (+3.86 %) | 303,211 → 314,904 (+3.86 %) |

2,434 to 2,492 bytes fewer than before the renames: the names of the input layer are two characters shorter
(`ember.editor.input` and `ember_editor_input_` instead of `..browser..`), and the text profile names them 1,217
times. Compressed, the sizes move by less than 0.6 KB, up or down.

### K.8 The gate

Run on 2026-12-15 between 17:46 and 18:10 local time, from a clean clone of `master` at `681217c` in the session's
scratch folder (LF line endings, no build output, and an sbt disk cache of its own that was empty, so every task ran:
114 compile runs over 1,350 source files, all 60 projects, and the test run reports "cached 0"). Published only into
the private Ivy home of K.5. The acceptance of WL1 in section 9, point by point:

| Acceptance (section 9) | Result |
| --- | --- |
| every existing suite green on JS and JVM, at the counts 2.1.0 ends with | `test`: 226 suites with 3,280 tests (Scala.js 115 and 1,697, JVM 111 and 1,583), all passed. A clean clone of `v2.1.0`, run the same way, has 175 suites with 2,843 tests. Each of the 175 is in 3.0 (the four of `ember-input` in its new package): 169 with the same number of tests, 6 with more, none with fewer. 51 suites are new (K.2) |
| ... and JavaFX | the 20 suites of the five JavaFX modules and the JavaFX demo, 134 tests, within `test` (17 suites and 123 tests in 2.1.0); `FxStoriesSpec`, `FxFragmentSpec` and `FxFragmentGeometrySpec` are new. `ember-fx-spike` compiles |
| ... and the three browsers | 939 of 939 in Chromium, Firefox and WebKit, twice (the second run with the CI's JSON report); the same 939 tests in the same 27 files as 2.1.0, whose specs are unchanged. Two of them are `test.fail` for WebKit on Windows (clipboard), as in 2.1.0 |
| the 2.x JSON fixtures decode and encode byte for byte | `Json2xFixtureSpec` on both rows, over the 17 fixtures written by release 2.1.0 (K.4) |
| a model-based test over documents with a head and stories | `HeadOperationModelSpec` (core) and `StoryCommandModelSpec` (standard-formats), both rows |
| `previousRun` and range formatting no longer scale with the document | K.6, at 10,000 paragraphs; the renames change no code |
| content-profile bundles within 6 % | +3.88 % to +4.90 % (K.7, with the final names) |
| TASTy-MiMa | against 2.1.0 with the final names: exactly section 3 of [MIGRATION-3.0.md](MIGRATION-3.0.md) and the package move of its section 1 (K.5). "Baseline 3.0.0" (6.2) is the guard of 3.x: it is taken when 3.0.0 is published |
| `scalafmtCheckAll` and the boundary checks | `scalafmtCheckAll` passes. The sbt `boundaryCheck` runs with every compile; `tools/verify-editor-boundaries.mjs` finds 60 projects without cycles or forbidden dependencies and imports. In the main tree a probe import of `ember.editor.input` from `ember-core`, and one of `ember.editor.browser` from `ember-fx-input`, were refused, then removed |

The other steps of the CI workflow (`verify.yml`) passed in the same clone: the tests of the tools (8), the versioned
corpora (11 cases), the server import, `benchmarks/run.mjs`, `test:bench` (15) and `test:bench:stress` (3, a block
of 100,001 nodes moved in 99 to 144 ms in the three engines), the evidence summary, and the demo's GitHub Pages
build with its test (`verify:pages`, 11 of 11), which also checks the demo's build scripts on the new sbt IDs.
`benchmarks/run.mjs` was then run on 2.1.0 and on 3.0 in turn, two rounds each, under `LOADRUN.lock` on the P-cores:
core, history and the string form are the same within the spread of the rounds (at 100,001 paragraphs the string form takes 225 and 241 ms
in 2.1.0, 240 and 234 ms in 3.0).

Not part of the gate, and known before it: `scalafmtSbtCheck` fails on `build.sbt` and `project/plugins.sbt` in 2.1.0
as in 3.0. The CI does not run it, and running `scalafmtSbt` would rewrite the whole build, so it is left as it was.

Line endings: 148 files of the main working tree had CRLF endings from an earlier checkout under
`core.autocrlf=true`; their content in git was LF and unchanged. They were written back with LF before C-WL15, so
that the working tree matches the index. No commit contains a changed line from it.

WL1 is done. Nothing is pushed, tagged or published.

## Appendix L. WL2: evidence

WL2 began on 2026-12-15 on the coordinator's brief to start it as this plan describes it, locally on `master`, with
ordinary design questions decided by recommendation and recorded from D-WL28 on (section 13). It was built on
`master` after the WL1 gate (`5a4a1b2`) and the rename of the repository (`a5a2e6d`, `87bd3d1`, pushed with the
owner's word). Nothing of WL2 is pushed. This appendix collects the evidence of the phase and of its gate (section 9).

### L.1 The commits

| Commit | What |
| --- | --- |
| `5a37bf4` | `ember-format`: typed values, marks with values and presence marks with descriptors, the paragraph vocabulary of 5.3.2, `StyleSheetNode` and `StyleNode` in the head, `FormatResolver` ported from S-WL5 with `Readings.recommended` (D-WL28); the 83 cases of H.3 under all 512 readings on both rows |
| `d40e847` | the commands of 5.3.7, `FormatExtension` (D-WL30), the default template (D-WL29), `StyleUsage` checked against a fresh computation over random edits, `ApplyStyle` (D-WL31), the `BlockSplit` seam and `FollowingStyle` (D-WL32) |
| `75eaf48` | the projection brings what derived indexes invalidated up to date (C-WL10's refresh) |
| `b696086` | `HtmlSemantics.shapeIn`, typed values in `CssDeclaration` (D-WL35), borders, paddings and `break-before` |
| `2268723` | `ember-document-formats`: the profile's JSON, HTML with presentation and HTML import, Word's paste (D-WL33, D-WL34) |
| `631366e` | `BlockBox` and `BlockSides` with the index `BlockNeighbours` (D-WL36), cells, hidden text (D-WL37) |
| `49be0c4` | `ember-fx-document` and the seams of section 8 in `ember-fx` |
| `a7d301e` | `ember-document`; `DocumentLook` and `DocumentSample`: one look, checked in three browsers and on JavaFX |
| `497185f` | tab stops on both platforms (D-WL38) |
| `d0ca38b` | the item kinds of `ember-toolbar-core` and `ember-actions` (D-WL39) |
| `fce8cbd` | the toolbars' fields and form dialogs, Word's keys, `ember-document-control` and `ember-fx-document-control` (D-WL40 to D-WL45) |
| `82e93bc` | the READMEs |
| `6eb6ec4` | the JavaFX test runtime waits a minute (L.5) |
| `a64b900` | the tab elements out of the content profile's link path, behind the run shape (D-WL46, F-WL2-1) |
| this commit | D-WL28 to D-WL46, the check of XR-WL1, this appendix, [MIGRATION-3.0.md](MIGRATION-3.0.md) |

### L.2 New modules and suites

Seven modules are new, all at 3.0.0-SNAPSHOT and none released:

| Module | Platforms | What |
| --- | --- | --- |
| `ember-format` | JS + JVM | the vocabulary, styles in the head, the resolver, the commands, `TabLayout`, `BlockBox` |
| `ember-document-formats` | JS + JVM | the Word profile headless: JSON, HTML with presentation, the import of `style` and of Word's HTML, `DocumentProfile`, `DocumentLook`, `DocumentSample` |
| `ember-document` | JS | the profile's browser views, `DocumentTabs` |
| `ember-fx-document` | JVM | the profile's JavaFX views |
| `ember-actions` | JS + JVM | the Home tab's actions, the dialogs' forms, Word's keys, the view option |
| `ember-document-control` | JS | `DocumentEditor` in the browser |
| `ember-fx-document-control` | JVM | `FxDocumentEditor` on JavaFX |

23 suites are new: `ResolutionCaseSpec` (87 tests: the 83 cases, each under all 512 readings, and four about the
cases), `FormatSetSpec` (15), `FormatCommandsSpec` (19), `StyleUsageSpec` (2), `BlockBoxSpec` (5), `TabLayoutSpec`
(6), `DocumentJsonSpec` (6), `DocumentHtmlSpec` (11) and `DocumentActionsSpec` (15), each on both rows;
`DocumentViewsSpec` (2) in the browser row; `FxDocumentViewsSpec` (9), `FxDocumentLookSpec` (4),
`FxToolbarItemsSpec` (2) and `FxDocumentEditorSpec` (6) on JavaFX. `CssSpec` and `KeyedProjectionSpec` gained three
and two tests on each row. In the browser, `document.spec.mjs` (6 tests) and `document-editor.spec.mjs` (8) are new,
each in the three engines.

### L.3 XR-WL1: the controls

Checked against Scala EE UI 1.1 at the start of WL2. Its JavaFX controls have a `ComboBox` and a `ColorPicker`; its
browser controls have neither; neither platform has a gallery with previews or a ruler. Ember builds the toolbar's
fields itself (D-WL41): on JavaFX over Scala EE UI's `ComboBox` (`FxValueBox`, `FxListBox`), in the browser over
native `select`, `input` and `datalist` (`ValueBox`, `ListBox`), and the form dialogs over `GridPane` and `<dialog>`.
A colour is a list with swatches on both platforms, as in Word's menu, so `ColorPicker` is not used. Nothing is asked
of scala-ee-ui for WL2; the ruler is WL5's.

### L.4 The acceptance of WL2

| Acceptance (section 9) | Result |
| --- | --- |
| the 83 resolution cases of S-WL5 pass on JS and JVM, under the readings decided by then | `ResolutionCaseSpec` on both rows: every case under each of the 512 combinations of readings, and the resolver's default is `Readings.recommended` (D-WL28). The nine points of H.2 stay open for Word (Q-WL5) |
| a view test per property in three browsers and on JavaFX, emulations included | `DocumentLook` works out from the model alone how every block and run of `DocumentSample` looks, a property or two per paragraph, tab stops and their leaders included. `document.spec.mjs` holds the browser's computed styles and boxes to it in Chromium, Firefox and WebKit, `FxDocumentLookSpec` the JavaFX nodes; the emulations of section 8 (a run's background, underlines of a kind and colour, raised and lowered runs, small capitals, a hanging first line, tab stops, borders and shading) are among the properties checked |
| HTML round trip of formatted documents | `DocumentHtmlSpec` on both rows: a formatted document, borders on every side, a hanging indent and a multiple come back from their HTML with the same resolved formatting; a paste from Word takes its styles by class and its direct formatting by `style`; table cells keep shading and vertical alignment |
| a document formatted on one platform shows the same formatting on the other | the JSON of the profile is one cross module (`DocumentJsonSpec` on both rows), and both views are held to the same `DocumentLook` (`FxDocumentLookSpec` checks that the look is the one the browser's CSS gives). The editors on both platforms make and read the same JSON (`document-editor.spec.mjs`, `FxDocumentEditorSpec`) |

### L.5 The gate

Three runs, each in a clean clone of `master` in the session's scratch folder (LF line endings, no build output, and
an sbt disk cache of its own that was empty), published only into the private Ivy home of L.7. `LOADRUN.lock` was
absent at every start; the browser suite and the CI's benchmark steps held it, on the P-cores.

* **Run 1**, at `82e93bc`: compile, tests, link and publish in one sbt invocation ran out of memory in the tests
  (F-WL2-3). In separate invocations, two suites of `ember-fx-standard` timed out waiting for the FX thread under the
  full load (F-WL2-2). Fixed in `6eb6ec4`.
* **Run 2**, at `6eb6ec4`: every step passed, but the bundles put the text profile over the budget (F-WL2-1). Fixed
  in `a64b900`.
* **Run 3**, at `a64b900`, is the gate's result:

| Step | Result |
| --- | --- |
| `compile`, `Test/compile`, `ember-fx-spike/compile`, `scalafmtCheckAll` | no error: 117 compile runs over 1,457 source files, all 70 projects |
| `test` | 249 suites with 3,645 tests, all passed, "cached 0": Scala.js 125 suites and 1,870 tests, JVM 124 and 1,775, the JavaFX suites among them. The same suites with the same counts as run 2 |
| ... against WL1 | each of WL1's 226 suites is there: 222 with the same number of tests, 4 with more (`CssSpec` 12 → 15 and `KeyedProjectionSpec` 12 → 14, on both rows), none with fewer. 23 suites are new (L.2) |
| `fullLinkJS` of the integration and the three profiles, `editorMetadata`, `publishLocal` | no error; 62 artifacts into the private Ivy home, none into `~/.ivy2` |
| the browser suite, with the CI's JSON report | 981 tests in 29 files in Chromium, Firefox and WebKit: WL1's 939 and the 14 of `document.spec.mjs` and `document-editor.spec.mjs` in each engine. 979 passed; the other two are the `test.fail` of WebKit on Windows (clipboard), as in 2.1.0 and WL1 |
| the other steps of `verify.yml` | the tests of the tools (8), the boundaries (70 projects without cycles or forbidden dependencies and imports), the versioned corpora (11 cases), the server import, `benchmarks/run.mjs`, `test:bench` (15), `test:bench:stress` (3: a block of 100,001 nodes moved in 92 to 139 ms in the three engines), the evidence summary, and the demo's GitHub Pages build with its test (`verify:pages`, 11 of 11) |
| the benchmarks | core, history and the string form within the spread K.8 measured: at 100,001 paragraphs the string form takes 234 ms in runs 2 and 3, against 225 to 241 ms in K.8 |
| bundles, TASTy-MiMa | L.6, L.7 |

`scalafmtSbtCheck` still fails on `build.sbt` and `project/plugins.sbt`, as in 2.1.0 and WL1 (K.8); the CI does not
run it.


### L.6 Bundles

The three content-profile bundles (`fullLinkJS`, as `tools/measure-editor-bundles.mjs` counts them) against release
2.1.0 (K.7), in the gate's clone. The budget of 6.2 is 6 %.

| Profile | Bytes | gzip | Brotli |
| --- | --- | --- | --- |
| text | 2,160,274 → 2,284,560 (+5.75 %) | 303,283 → 320,612 (+5.71 %) | 214,240 → 225,962 (+5.47 %) |
| markdown | 2,779,316 → 2,905,912 (+4.55 %) | 388,191 → 406,311 (+4.67 %) | 274,437 → 286,438 (+4.37 %) |
| standard | 3,156,531 → 3,297,609 (+4.47 %) | 435,900 → 455,649 (+4.53 %) | 303,211 → 316,971 (+4.54 %) |

All three are within the budget. Run 2 measured the text profile at 2,304,266 bytes (+6.67 %), with the tab elements
in `ember-ui`; moving them to `ember-document` (D-WL46) took 19,553 to 19,706 bytes off each profile (F-WL2-1).
Against the WL1 gate (K.7, 2,266,214 bytes) WL2 adds 18,346 bytes to the text profile, the seams of F-WL2-1. The text
profile has 0.25 % of the budget left.

### L.7 API: TASTy-MiMa against 2.1.0

TASTy-MiMa 1.4.1 with tasty-query 1.10.0, from the scratch harness of K.5: each 2.1.0 artifact against its
counterpart published from the gate's clone (`a64b900`) into a private Ivy home inside the session's scratch folder,
never into `~/.ivy2`. The seven new modules have no 2.1.0 counterpart. The artifacts of run 2 gave the same lines.

| Row | Artifacts | Without problems | With problems |
| --- | --- | --- | --- |
| Scala.js (`_sjs1_3`) | 28 | 13 | 15 (214) |
| JVM (`_3`) | 24 | 10 | 14 (187) |

Compared line by line with the WL1 gate's run (K.5), every problem of WL1 is there unchanged, and WL2 adds 12 on
Scala.js and 20 on the JVM, all in [MIGRATION-3.0.md](MIGRATION-3.0.md):

| Module | Problems (JS, JVM) | What |
| --- | --- | --- |
| html | 3, 3 | `apply`, `copy` and the constructor of `HtmlImportPolicy`, which gained `classPrefixes` (sections 2.1 and 3) |
| clipboard-core | 1, 1 | the constructor of `ClipboardCodec`, which gained `htmlPolicy` (D-WL44, section 3) |
| toolbar-core | 6, 6 | `ToolbarGroup` holds items (D-WL39, section 2.2): its second field, `actions` now a `def`, `apply`, `copy`, `copy$default$2` and the constructor |
| fx | –, 10 | `apply`, `copy` and the constructor of `FxTextStyle` and of `FxBlockStyle`, the constructor of `FxTextBlock` (section 3); and three package-private: `FxViewSupport.create` and `update`, the constructor of `FxProjectionBackend` |
| ui | 2, – | package-private: `ViewSupport.create` and `update` (`private[ui]`), which take the document now |

What TASTy-MiMa does not see was read from the diff since `5a4a1b2`: the new members of open types in section 2.4
(`HtmlSemantics.shapeIn`, the document-aware `create`, `accepts` and `update` of `NodeView` and `FxNodeView`, all
concrete). No enum or sealed type of 2.1.0 gained a case in WL2.


### L.8 Findings

* **F-WL2-1, the text profile went over the budget.** The gate's first runs measured the content-profile bundles
  against 2.1.0 at +6.67 % (text), +5.26 % (markdown) and +5.09 % (standard) in bytes: the text profile over the
  budget of 6 % (6.2), where principle 7 and the overview promise that the content profile does not pay for the
  Word profile. Half of the 69.5 KB that WL2 had added to the text profile's `fastLinkJS` output since the WL1 gate
  were the tab elements of D-WL38 in `ember-ui` and `ember-browser`, which every profile links. *Fixed:* they moved
  behind a seam (D-WL46, `a64b900`), and the text profile is at +5.75 % (L.6). What WL2 still adds to it, about
  18 KB, are the seams the Word profile needs in shared modules: the block split (D-WL32), views that read the
  document they are in, the projection's refresh of what derived indexes invalidate, the run shape, and the
  mapping of a run that holds several text nodes. *Decides:* 0.25 % of the budget is left for the text profile.
  WL3 and WL4 put what they need in shared modules behind such seams too and measure the bundles before their gate;
  where a seam does not fit into the rest, the owner is asked for more, as for F-WL1-15.
* **F-WL2-2, the JavaFX suites need longer under full load.** In the gate's first run, two suites of
  `ember-fx-standard` timed out after 15 s waiting for the FX thread while every test task ran at once; alone they
  passed (6 suites, 46 tests). The test runtime of `ember-fx-testkit` waits a minute now (`6eb6ec4`); a test that
  is not slow waits no longer than before.
* **F-WL2-3, the whole gate in one sbt invocation runs out of memory.** The first attempt ran compile, tests, link
  and publish in one `sbt -batch` invocation, and the server (4 GiB) ran out of heap during the tests. The gate
  runs them in three invocations (L.5).


### L.9 Not done, not verified

* Word itself: neither Word nor LibreOffice is on this machine (Q-WL5). The nine points of H.2, the default template
  (D-WL29), the font metrics of D-WL34 and the HTML of a paste were derived from the standard, Microsoft's notes and
  Word's HTML as files show it; DX1 compares them with files Word writes.
* Outside the editor, HTML collapses the space between paragraphs where Word adds it (D-WL36); the page view of WL5
  lays it out as Word does.
* The page view, the ruler, zoom, the status bar and the gallery as a strip of previews: WL5 and later (D-WL41,
  D-WL45). `DocumentViewOption.Page` shows the continuous surface until then.
* Keep rules, widow and orphan control and page breaks before a paragraph are kept in the model and its JSON, and
  take effect only with pages (WL5).
* A screen-reader check of the toolbar's fields and the form dialogs; the keyboard paths are tested, the reading is
  not.
* Real input methods in the editors: both editors use the input layers of 2.1.0, whose own suites cover them; no
  hand test was made in WL2.

WL2 is done. Nothing is pushed, tagged or published.

## Appendix M. WL3: evidence

WL3 began on 2026-12-15 on the coordinator's brief to start it as this plan describes it, locally on `master`, with
the rules of WL2: ordinary design questions decided by recommendation and recorded, from D-WL47 on (section 13). It
was built on `master` after the end of WL2 (`6690e79`). During it the owner raised the bundle budget of the content
profiles to 10 % for the 3.0 line (6.2, `5296383`). Nothing of WL3 is pushed. This appendix collects the evidence of
the phase and of its gate (section 9). Its findings are numbered from F-WL3-14 on, after those of spike S-WL3
(appendix I).

### M.1 The commits

| Commit | What |
| --- | --- |
| `048507e` | numbering definitions in the head beside the styles (`ember-format`), the resolver's level indents, the default template's bullets, numbers, outline and numbered headings; `ember-list` depends on `ember-format` and holds `ListNumbering`, `ListNumberings`, the derived `NumberingIndex`, `NumberingLabels` and the numbering commands; the property test of the index |
| `5296383` | the plan: the budget of the content profiles is 10 % for the 3.0 line (6.2) |
| `9a4bbb2` | the labels of numbered blocks in both editors, `DocumentLabels` in the browser and `FxLabel` on JavaFX (D-WL47, D-WL48) |
| `8c04f84` | Word's list paragraphs (`mso-list`) pasted as nested lists with their kind, start and definition; the numbering items of the toolbar's paragraph group |
| `86bd985` | merged cells under the table commands: merge and split, rows and columns inserted and deleted through merged areas, Tab over covered cells, the normalization's repair (D-WL49, D-WL51) |
| `2ba7125` | table, row and cell formatting in `ember-format`, the table styles Table Grid, Grid Table 4 - Accent 1 and Plain Table 1, `TableFormatExtension` and `TableLooksIndex`, the tables' HTML and Word's tables pasted (D-WL50, D-WL52, D-WL55) |
| `6ce791e` | tables on JavaFX with their widths, merged cells and their look; `FxContainerView.hitCandidates` (D-WL53) |
| `6f8ed93` | a column edge dragged in both editors (`TableColumnResize`, `FxTableColumnResize`, `TableResize`); the table group of the toolbar (D-WL56, D-WL57) |
| `2d339d7` | the HTML export leaves out what its shape hides (D-WL54) |
| `9e448ad` | the READMEs |
| `be13237` | sbt gets 6 GiB (F-WL3-14) |
| this commit | D-WL47 to D-WL57, section 8's rows on labels and tables, this appendix, [MIGRATION-3.0.md](MIGRATION-3.0.md) |

### M.2 New suites

No module is new. `ember-list` and `ember-table` depend on `ember-format` now, and `ember-actions` on `ember-table`
(MIGRATION-3.0, section 1); the boundary check knows each.

Five suites are new, each on both rows: `NumberingSpec` (15 tests), `TableMergeSpec` (15), `TableFormatSpec` (15),
`DocumentNumberingSpec` (5) and `DocumentTableSpec` (7). Five gained tests: `DocumentActionsSpec` on both
rows (15 → 18), `DocumentViewsSpec` in the browser row (2 → 3), `FxDocumentViewsSpec` (9 → 14) and
`FxDocumentEditorSpec` (6 → 7) on JavaFX. In the browser, `document-editor.spec.mjs` gained a test that inserts a
table from the toolbar and drags a column edge (8 → 9), in each of the three engines.

### M.3 The acceptance of WL3

| Acceptance (section 9) | Result |
| --- | --- |
| `NumberingIndex` equals a from-scratch computation (property test) | `NumberingSpec`, on both rows: 40 seeds of 40 random edits each, of fifteen kinds (typing, Enter, deleting, lists toggled and nested, levels changed, definitions set, numbering restarted and continued, headings), over a document of eight paragraphs; after every edit the session's index equals `NumberingIndex.compute` of the document, its labels and its members included. `TableFormatSpec` holds `TableLooksIndex` to its own computation from scratch after merges, widths and new paragraphs |
| the existing table suites pass and gain span cases | every table suite of 2.1.0 to WL2 passes with the tests it had: `TableEditingSpec` (29), `TableStructureSpec` (9), `CellSpanSpec` (7), `TableSelectionSpec` (7), `TableStoriesSpec` (3) and `TableFormatsSpec` (18) on both rows, `FxTableInputSpec` (6) on JavaFX, and `table-editing.spec.mjs` in the three engines. The span cases are new suites beside them: `TableMergeSpec` (merge, split, rows and columns inserted and deleted through merged areas, Tab, the repair of spans that disagree with the covered cells, and random edits that keep them in agreement), `TableFormatSpec` (widths that follow their columns, the looks index, the column drag over merged cells) and `DocumentTableSpec` (Word's merged cells pasted, the export without covered cells), each on both rows |
| GFM tables unchanged in Markdown | WL3 changes no line of `ember-markdown`, `ember-standard-formats` or `ember-standard`. The Markdown suites pass with the tests they had on both rows (`MarkdownTableSpec` 13, `MarkdownRoundTripSpec` 19, `CommonMarkConformanceSpec` 7, `MarkdownDocumentSpec` 38, `TableFormatsSpec` 18), and so do the 11 versioned corpus cases. A table without formatting keeps codec version 1 and its JSON of 2.x; a merged table is written as GFM with its covered cells as the empty cells they are (C-WL7, M.9) |
| the content-profile bundles within 10 % of 2.1.0 (6.2) | M.6: the text profile at +5.75 %, the most of the three, as at the end of WL2 |

### M.4 The gate

Two runs, both at `9e448ad` in the clean clone of the WL2 gate, made clean again before each (LF line endings, no
build output, an empty sbt disk cache of its own), published only into the private Ivy home of L.7. `LOADRUN.lock` was
absent at every start; the browser suite and the CI's benchmark steps held it, on the P-cores.

* **Run 1**: every step passed but the tests. The sbt server ran out of its heap of 4 GiB after 1,180 s of the test
  step (F-WL3-14). No suite had failed before the heap was gone: every suite that had reported by then had passed,
  and what failed after were the errors of the full heap. The browser suite and the other steps of the CI, which
  ran on the link of the step after, passed as in run 2.
* **Run 2**, with 6 GiB for sbt (`SBT_OPTS=-Xmx6G`; the repository's `.jvmopts` is unchanged), is the gate's result:

| Step | Result |
| --- | --- |
| `compile`, `Test/compile`, `ember-fx-spike/compile`, `scalafmtCheckAll` | no error: 117 compile runs over 1,488 source files, all 70 projects |
| `test` | 259 suites with 3,772 tests, all passed, "cached 0": Scala.js 130 suites and 1,931 tests, JVM 129 and 1,841, the JavaFX suites among them |
| ... against WL2 | each of WL2's 249 suites is there: 244 with the same number of tests, 5 with more, none with fewer. 10 suites are new (M.2) |
| `fullLinkJS` of the integration and the three profiles, `editorMetadata`, `publishLocal` | no error; 62 artifacts into the private Ivy home, none into `~/.ivy2` |
| the browser suite, with the CI's JSON report | 984 tests in 29 files in Chromium, Firefox and WebKit: WL2's 981 and the new test of `document-editor.spec.mjs` in each engine. 982 passed; the other two are the `test.fail` of WebKit on Windows (clipboard), as since 2.1.0 |
| the other steps of `verify.yml` | the tests of the tools (8), the boundaries (70 projects without cycles or forbidden dependencies and imports), the versioned corpora (11 cases), the server import, `benchmarks/run.mjs`, `test:bench` (15), `test:bench:stress` (3: a block of 100,001 nodes moved in 103 to 121 ms in the three engines), the evidence summary, and the demo's GitHub Pages build with its test (`verify:pages`, 11 of 11) |
| the benchmarks | core, history and the string form within the spread of K.8 and L.5: at 100,001 paragraphs the string form takes 235 ms, against 234 ms in L.5 and 225 to 241 ms in K.8 |
| bundles, TASTy-MiMa | M.6, M.7 |

The CI does not run `scalafmtSbtCheck`, which fails on `build.sbt` and `project/plugins.sbt` since 2.1.0 (K.8).

**The CI's test step, replayed.** `verify.yml` runs the tests as `sbt --server "Test/testOnly *"` on a GitHub runner
with four processors and the repository's heap. The step was replayed in the gate's clone, made clean again so that
compiling and linking were part of it, with an empty cache and `-XX:ActiveProcessorCount=4`. With 4 GiB the heap was
full after about 40 minutes, when 57 of the 58 projects with ScalaTest suites had reported, none with a failure; the
run was stopped (F-WL3-14). The repository's `.jvmopts` gives sbt 6 GiB since `be13237`; replayed with it, at
`be13237`, the step passed in 171 s: compiling (116 runs over 1,480 source files), linking and every suite,
259 with 3,772 tests, "cached 0", the same as in run 2, with no warning of a full heap.

### M.5 What the phase built

* **Numbering.** A definition has up to nine levels, each with its number format (decimal, with a leading zero,
  letters, Roman numerals, a bullet or none), a pattern such as `%1.%2.`, a start, when it restarts, what follows
  the label (a tab, a space or nothing), the legal form, the label's marks, its indents and the style linked to it.
  A list names its definition (`ListNumbering`), a paragraph or heading its level (`Numbering.Numbered`), and
  `NumberingIndex`, a derived index, counts every numbered block of the document once per change and names the
  blocks whose label changed. Lists nested in a numbered list take the next level of its definition. The toolbar
  offers bullets, numbering, the outline, numbered headings, restart and continue.
* **Labels** (D-WL47, D-WL48) are drawn by the views and are not text: the caret and the selection do not see them,
  and the HTML export writes lists that their reader numbers.
* **Merged cells** (D-WL49, D-WL51). The grid reads the merged areas from the spans and the covered cells (C-WL7),
  a cell selection grows over every area it touches, and every table command keeps spans and covered cells in
  agreement; random edits check it.
* **Table formatting** (D-WL50, D-WL52, D-WL55, D-WL56). Width, alignment, indent, borders, cell margins and layout
  of a table; column widths that follow their columns; height, keeping together and header repetition of a row;
  borders and margins of a cell, beside the shading and vertical alignment WL2 gave it. Table styles lie under the
  direct formatting with the conditional regions of WL2's resolver (17.7.6), which now get every block's real
  place in its table (`TablePlaces`): the first and last row and column, the corners, banded rows and columns. The
  default template has Table Grid, Grid Table 4 - Accent 1 and Plain Table 1.
* **Both platforms.** The browser draws tables with `border-collapse`, `colspan` and `rowspan`; JavaFX with a grid
  that places merged cells and hides covered ones itself, and lines collapsed by rule (D-WL53). A column edge drags
  on both (D-WL57); on JavaFX a click finds the cell under the pointer through `hitCandidates`.
* **HTML.** The export writes tables with their style and their cells with presentation, without the covered cells
  (D-WL54); the import reads Word's tables and their widths and writes the covered cells back.

### M.6 Bundles

The three content-profile bundles (`fullLinkJS`, as `tools/measure-editor-bundles.mjs` counts them) against release
2.1.0 (K.7), in the gate's clone. The budget of 6.2 is 10 % for the 3.0 line.

| Profile | Bytes | gzip | Brotli |
| --- | --- | --- | --- |
| text | 2,160,274 → 2,284,560 (+5.75 %) | 303,283 → 320,611 (+5.71 %) | 214,240 → 225,967 (+5.47 %) |
| markdown | 2,779,316 → 2,905,912 (+4.55 %) | 388,191 → 406,311 (+4.67 %) | 274,437 → 286,243 (+4.30 %) |
| standard | 3,156,531 → 3,297,957 (+4.48 %) | 435,900 → 455,651 (+4.53 %) | 303,211 → 317,105 (+4.58 %) |

All three are within the budget, and nearly where WL2 left them (L.6): the text and markdown profiles have the same
bytes, the standard profile 348 more, which came with the numbering (`048507e` to `8c04f84`) in `ember-list`, which it
links. No content profile registers tables, so the table work of WL3 is in none of them, and none of the names WL3
brings (`ember.format.numbering-restart`, `ember.list.numbering`, `table.merge-cells`, `table.split-cell`,
`ember.format.table-style`, `data-ember-label`, `border-collapse`) occurs in any of the three bundles. The text
profile has 4.25 % of the budget left.

### M.7 API: TASTy-MiMa against 2.1.0

TASTy-MiMa 1.4.1 with tasty-query 1.10.0, from the scratch harness of K.5: each 2.1.0 artifact against its
counterpart published from the gate's clone (`9e448ad`) into the private Ivy home of L.7, never into `~/.ivy2`.

| Row | Artifacts | Without problems | With problems |
| --- | --- | --- | --- |
| Scala.js (`_sjs1_3`) | 28 | 13 | 15 (214) |
| JVM (`_3`) | 24 | 10 | 14 (187) |

The 401 lines are those of the WL2 gate (L.7), line for line, and so is the verdict of each artifact: WL3 breaks
nothing more against 2.1.0. What TASTy-MiMa does not see was read from the diff since `6690e79`: one new member of an
open type of 2.1.0, `FxContainerView.hitCandidates`, which is concrete (MIGRATION-3.0, section 2.4); no enum or
sealed type of 2.1.0 gained a case. `ember-list` and `ember-table` depend on `ember-format` now (section 1).

### M.8 Findings

* **F-WL3-14, the tests of 3.0 need more than 4 GiB of heap.** The repository gave sbt 4 GiB (`.jvmopts`). The test
  step links the tests of every Scala.js project and runs the JVM suites in the sbt server. In the gate's first run
  it filled that heap with all 28 hardware threads at work and failed after 1,180 s; no suite had failed before
  (M.4). The WL2 gate had passed the same step with five warnings of a full heap (L.5). The CI's step, replayed on
  four processors as a GitHub runner has them, ran out of 4 GiB as well (M.4), so a push of WL3 would very likely
  have failed in the CI. With 6 GiB the gate's step took 142 s. *Fixed:* `.jvmopts` gives sbt 6 GiB (`be13237`); a
  GitHub runner has 16 GB of memory. Replayed with 6 GiB, the CI's step passed in 171 s with no warning of a full
  heap.
* **F-WL3-15, a table's places cost the square of its cells when it is drawn again.** Every block's resolution asks
  `TablePlaces.placeOf` for its place, and that builds the grid of the whole table each time (`Tables.contextOfCell`),
  so drawing a table again after its shape changed (D-WL52) visits its cells once per block in it. Typing in a cell
  draws no table again. Not measured: the tables of the suites and the sample are small, and no case was slow. A grid
  kept per table, in `TableLooksIndex` or keyed by the document, makes it linear; it is to be done before DX2 brings
  Word's long tables. *Scheduled* as the first item of DX2 (section 9, WL7), on the coordinator's brief of
  2026-12-16.
* **F-WL3-16, JavaFX lays out a pane again only when its size changes.** A dragged column edge changed the widths of
  a table's cells but not the size of its rows, so the rows did not lay out their cells again. The grid places the
  cells of every row in its own layout pass (`FxTableGrid.layoutChildren`, `6f8ed93`).
* **Numbers of findings.** The findings of WL2 (L.8, F-WL2-1 to F-WL2-3) share their numbers with those of spike
  S-WL2 (appendix F); where it matters, a reference names the appendix. WL3's findings begin after spike S-WL3's
  F-WL3-13 for that reason.

### M.9 Not done, not verified

* Word itself: neither Word nor LibreOffice is on this machine (Q-WL5). Word's list paragraphs, its tables and their
  widths, the default cell margins of D-WL55 and the three table styles were derived from the standard and from
  Word's HTML as files show it; DX2 compares them with the files Word writes.
* Word's two steps of numbering, an abstract definition and the instances that name it with level overrides, are
  one definition in Ember (`NumberingDefinitionNode`); restarting and continuing are said where the numbering is
  used. DX2 is to read an instance with overrides as a definition of its own; the questions of F-WL5-14 about overrides
  wait for it and for Word.
* A table properties dialog and the Table Design and Layout tabs wait for the ribbon (D-WL56). `FormatTable` sets
  every table, row and cell property already, and a paste of Word's tables brings what its HTML states.
* Row heights are not dragged; only column edges are (D-WL57). A table is not moved or resized as a whole by a
  handle.
* Header rows repeated on each page, rows kept together and the breaking of tables across pages take effect with
  pages (WL5), as do the labels of numbered blocks on a page.
* Markdown has no merged cells: a merged table is written as GFM with its covered cells as the empty cells they are
  (C-WL7); its spans do not come back.
* A screen-reader check of the labels and of merged cells; the keyboard paths are tested, the reading is not.

WL3 is done. Nothing is pushed, tagged or published.

## Appendix N. WL4: evidence

WL4 began on 2026-12-16 on the coordinator's brief to start it as this plan describes it, locally on `master`, with
the rules of WL3: ordinary design questions decided by recommendation and recorded, from D-WL58 on (section 13). It
was built on `master` after the end of WL3 (`860ef87`). Nothing of WL4 is pushed. This appendix collects the evidence
of the phase and of its gate (section 9). Its findings are numbered from F-WL4-1 on; WL4 had no spike, so they collide
with nothing.

### N.1 The commits

| Commit | What |
| --- | --- |
| `7122e6b` | `ember-decoration`: `Decoration`, `DecorationStyle`, `DecorationSet` with its mapping, `DecorationSource`, `DecorationLayer`, the block scheduler made generic from `HighlightScheduler` (`BlockScheduler`, `BlockDecorations`), `BlockText`, the spelling SPI `SpellChecker`, `Words` and `SpellingDecorations` (D-WL58 to D-WL60, D-WL62, D-WL63) |
| `aaa000f` | `ember-browser-decoration`, the browser painter (D-WL61); code highlighting and the table selection on the layer, C-WL14 (D-WL64, D-WL65) |
| `fa3c643` | `ember-fx-decoration`, the JavaFX painter, with the overlay hooks of `FxDocumentView` and the underline and strike shapes of `FxTextFragment` (D-WL67) |
| `bd0c79a` | `ember-search`: `SearchQuery`, `Search`, `FindReplace`; `BlockText` reads a note as `U+FFFC` (D-WL68, D-WL69, D-WL71) |
| `3bb0fd3` | Find and Replace in both editors: `DialogForm` with actions and without modality, `showDialog(id)` on both toolbars, the Editing group, Ctrl+F, Ctrl+H, F3 (D-WL66, D-WL70) |
| `e64dd40` | spelling in both editors: `DocumentSpelling`, `lang` on the root and on blocks, the `spelling` option, the menus, `DocumentActions.correct`, Ignore All (D-WL72 to D-WL74) |
| `e462b0c` | the READMEs of the four new modules, [MIGRATION-3.0.md](MIGRATION-3.0.md) |
| `10cb3bb` | `ember-fx-spelling`: `HunspellDictionary` and `HunspellSpellChecker` over Apache Lucene 10.6.1, its README; Lucene forbidden in every other module (D-WL75, D-WL76) |
| this commit | D-WL58 to D-WL76, sections 5.8, 7, 8 and 9, this appendix |

### N.2 New modules and suites

Five modules are new: `ember-decoration` and `ember-search`, cross-built, `ember-browser-decoration` in the browser,
`ember-fx-decoration` on JavaFX, and `ember-fx-spelling` on the JVM, the only module with a third-party dependency
(Apache Lucene's `lucene-analysis-common` and `lucene-core` 10.6.1, nothing else; loaded on the owner's "ja, laden"
of 2026-12-16 02:46 local). `ember-code-highlighting` and `ember-browser-support` depend on the decoration
modules now, `ember-actions` on `ember-decoration` and `ember-search`, `ember-document-formats` on `ember-decoration`,
and both editors on the painters and on `ember-search` (MIGRATION-3.0, section 6); the boundary check knows each.

Eight suites are new: `DecorationLayerSpec` (7 tests), `DecorationMappingSpec` (10), `SpellingDecorationsSpec` (14),
`WordsSpec` (6) and `FindReplaceSpec` (12), each on both rows, `FxDecorationsSpec` (5) on JavaFX,
`HunspellSpellCheckerSpec` (7) on the JVM over two dictionaries written for it, and `FxHunspellEditorSpec` (1) on
JavaFX: thirteen by row, as the gate counts them. Two gained tests: `DocumentHtmlSpec` on both rows (the languages,
one test) and `FxDocumentEditorSpec` (7 → 9: Find and Replace, spelling). In the browser, `document-editor.spec.mjs`
gained three tests (9 → 12): Find and Replace through its dialog, spelling with a dictionary and its menu, and the
browser's own check in the document's language with its correction taken, in each of the three engines.

### N.3 The acceptance of WL4

| Acceptance (section 9) | Result |
| --- | --- |
| the code-highlighting suites pass unchanged on the new layer | WL4 changes no line of `HighlightSchedulerSpec` or of `code-highlighting.spec.mjs`; both pass, the browser spec in the three engines, with the tokens painted by `ember-browser-decoration` and scheduled by the generic `BlockScheduler`. The table selection's tests (`table-editing.spec.mjs`) are unchanged too and pass |
| decorations stay in place through edits (mapping test) | `DecorationMappingSpec`, on both rows: text typed before, after and inside a decoration, part or all of it deleted, its run split and merged, its run and its node removed, a decoration across runs, and random edits that keep every decoration on exactly the text it covered. `FxDecorationsSpec` checks that the drawn background moves with typed text, `FindReplaceSpec` that the matches follow the document |
| find and replace over all stories | `FindReplaceSpec`, on both rows: the body, then a note's story inside it, then the head's stories, in that order; Replace All replaces in every story in one step of the history. Both editors open the dialog and replace (`FxDocumentEditorSpec`, `document-editor.spec.mjs`) |
| a misspelt word is underlined and corrected on both platforms | `FxDocumentEditorSpec` and `document-editor.spec.mjs` (three engines) with a word list: the misspelt words underlined (on JavaFX a wavy line drawn, in the browser the `ember-spelling` highlight), corrected from the menu in one step of the history, undone, and ignored with Ignore All. On JavaFX with Hunspell (`FxHunspellEditorSpec`): an English and a German sentence, each checked with its dictionary once the German one carries its `Language` mark, and a German noun corrected from the context menu. In the browser without a dictionary the native check runs in the document's language, and a correction it makes is read back into the document |

### N.4 The gate

Two runs in the clean clone of the earlier gates, made clean again before each (LF line endings, no build output, an
empty sbt disk cache of its own), with the repository's 6 GiB for sbt, published only into the private Ivy home of
L.7. `LOADRUN.lock` was absent at every start; the browser suite and the CI's benchmark steps held it, on the P-cores.

* **Run 1**, at `e462b0c` (everything but `ember-fx-spelling`), passed every step: 267 suites with 3,857 tests, the
  browser suite and the rest of the CI as in run 2. Three suites of `ember-fx-standard` ran and passed but reached
  neither sbt's count nor its JUnit reports (F-WL4-1); that project alone, run again in the clone, wrote all six.
* **Run 2**, at `10cb3bb`, with `ember-fx-spelling`, is the gate's result:

| Step | Result |
| --- | --- |
| `compile`, `Test/compile`, `ember-fx-spike/compile`, `scalafmtCheckAll` | no error: 144 compile runs over 1,555 source files, all 77 projects |
| `test` | 272 suites with 3,887 tests, all passed, "cached 0": Scala.js 135 suites and 1,981 tests, JVM 137 and 1,906, the JavaFX suites among them |
| ... against WL3 | each of WL3's 259 suites is there: 256 with the same number of tests, 3 with more (`DocumentHtmlSpec` on both rows, `FxDocumentEditorSpec`), none with fewer. 13 suites are new (N.2) |
| `fullLinkJS` of the integration and the three profiles, `editorMetadata`, `publishLocal` | no error; 69 artifacts into the private Ivy home, none into `~/.ivy2` |
| the browser suite, with the CI's JSON report | 993 tests in 29 files in Chromium, Firefox and WebKit: WL3's 984 and the three new tests of `document-editor.spec.mjs` (Find and Replace, the spelling with a dictionary, the native spelling) in each engine. 991 passed; the other two are the `test.fail` of WebKit on Windows (clipboard), as since 2.1.0. No flaky test |
| the other steps of `verify.yml` | the tests of the tools (8), the boundaries (77 projects without cycles or forbidden dependencies and imports), the versioned corpora (11 cases), the server import, `benchmarks/run.mjs`, `test:bench` (15), `test:bench:stress` (3: a block of 100,001 nodes moved in 97.5 to 121 ms in the three engines), the evidence summary, and the demo's GitHub Pages build with its test (`verify:pages`, 11 of 11) |
| the benchmarks | core and history within the spread of K.8 to M.4. The string form at 100,001 paragraphs took 226 ms in run 1 and 257 ms in run 2, where it is the same code; M.4 had 235 ms and K.8 225 to 241 ms. WL4 changes nothing it measures, so this is the spread of the machine's cores (the benchmarks run on the P-cores, the sbt server beside them was on the E-cores), not a regression |
| bundles, TASTy-MiMa | N.6, N.7 |

The CI does not run `scalafmtSbtCheck`, which fails on `build.sbt` and `project/plugins.sbt` since 2.1.0 (K.8).

### N.5 What the phase built

* **The layer.** A decoration is a range of text, a whole node, a widget at a point or an item in the margin, with a
  typed style. A source answers a set at every commit; the layer carries each set through the commit's mapping
  first, so a slow source's decorations stay on their text until it answers again. A block analysis (the spell
  check, the code tokens) runs on `BlockScheduler`, the generic form of 2.1.0's `HighlightScheduler`: work per changed
  block, a budget per flush, answers to a passed revision thrown away.
* **The painters.** In the browser, ranges of the Custom Highlight API for text and scoped rules for nodes, without
  a write to the editor's DOM (D-WL61); a page restyles a decoration through custom properties named after its style.
  On JavaFX, paths in the view's overlay over the shapes `TextFlow` gives for ranges, underlines and strikes (D-WL67).
  Code highlighting and the table selection now paint through them (C-WL14).
* **Search.** A query is text or a regular expression, with match case and whole words; the search walks every story
  and keeps its matches per block, searching again only the blocks a commit touched. Replace and Replace All are steps
  of the history. Both editors open it as a modeless dialog beside the document, which highlights every match and the
  current one apart while it is open (D-WL68 to D-WL71).
* **Spelling.** A dictionary is a `SpellChecker`. The Word profile's source checks each run in the language its
  formatting resolves to, leaves out runs marked `NoProof` and code blocks, and leaves alone what Word leaves alone by
  default. JavaFX underlines and offers suggestions and Ignore All in a context menu; the browser either lets its own
  checker run in the language that `lang` says or, given a dictionary, does what JavaFX does with a menu of its own
  (D-WL72, D-WL73). Hunspell dictionaries come through `ember-fx-spelling` over Apache Lucene, a dictionary per
  language found by its tag or its primary language (D-WL75); Lucene stays in that module (D-WL76).

### N.6 Bundles

The three content-profile bundles (`fullLinkJS`, as `tools/measure-editor-bundles.mjs` counts them) against release
2.1.0 (K.7), in the gate's clone. The budget of 6.2 is 10 % for the 3.0 line.

| Profile | Bytes | gzip | Brotli |
| --- | --- | --- | --- |
| text | 2,160,274 → 2,284,560 (+5.75 %) | 303,283 → 320,613 (+5.71 %) | 214,240 → 225,928 (+5.46 %) |
| markdown | 2,779,316 → 2,905,912 (+4.55 %) | 388,191 → 406,311 (+4.67 %) | 274,437 → 286,409 (+4.36 %) |
| standard | 3,156,531 → 3,297,957 (+4.48 %) | 435,900 → 455,652 (+4.53 %) | 303,211 → 316,955 (+4.53 %) |

The bytes are WL3's (M.6) to the byte in all three profiles: none of them registers a decoration source, search or
spelling, and none of the names WL4 brings (`ember-spelling`, `ember-search`, `find-replace`) occurs in the three
bundles. The compressed sizes differ from M.6 by up to 170 bytes; they differ as much between the two runs of this
gate, with the same bytes, so a link orders the same output differently from run to run. The text profile has 4.25 %
of the budget left, as after WL3. Code highlighting is in no content profile; it paints through
`ember-browser-decoration` now, which only the demo and the integration bundle link.

### N.7 API: TASTy-MiMa against 2.1.0

TASTy-MiMa 1.4.1 with tasty-query 1.10.0, from the scratch harness of K.5: each 2.1.0 artifact against its
counterpart published from the gate's clone (`10cb3bb`) into the private Ivy home of L.7, never into `~/.ivy2`.

| Row | Artifacts | Without problems | With problems |
| --- | --- | --- | --- |
| Scala.js (`_sjs1_3`) | 28 | 12 | 16 (216) |
| JVM (`_3`) | 24 | 10 | 14 (187) |

The 403 lines are the 401 of WL3 (M.7), line for line, and two new ones, both on the Scala.js row:

* `ember-browser-support`: `TableSelectionView.attach` with its 2.1.0 signature is gone; it has a last parameter
  `layer: Option[DecorationLayer] = None` (D-WL64). Source-compatible, not binary-compatible; MIGRATION-3.0,
  section 3, says so.
* `ember-code-highlighting`: `HighlightApi` moved to `ember-browser-decoration`. It was a top-level `private object`
  in 2.1.0, visible only inside its package, so no user could call it; TASTy-MiMa counts package-private members.

What TASTy-MiMa does not see was read from the diff since `860ef87`: no open type of 2.1.0 gained an abstract member
(the new members of `FxDocumentView` and `FxTextBlock` are concrete, and both are final), and no enum or sealed type
of 2.1.0 gained a case. The five new modules are new artifacts and have nothing to be compared with.

### N.8 Findings

* **F-WL4-1, three suites ran but were not counted.** In run 1 of the gate (N.4) `ember-fx-standard`, which runs its
  tests in a forked JVM, printed ScalaTest's summary of all six suites, 46 tests, all passed; but sbt counted only 267
  suites, and three of the project's six JUnit reports (`FxFragmentSpec`, `FxProjectionSpec`, `FxStoriesSpec`) were
  not written. The results of three suites did not reach sbt from the fork. The project run again in the clone, and
  run 2 of the gate, counted and wrote all six. Not reproduced, cause not found. A lost suite shows as a suite gone
  in the comparison against the last gate, which is how it was seen; whether a failure in a lost suite would also be
  missed by sbt is not known. The gate therefore keeps comparing suites and their tests against the last phase.
* **Numbers of findings.** WL4 had no spike, so its findings begin at F-WL4-1.

### N.9 Not done, not verified

* Real dictionaries: `ember-fx-spelling` is tested with two small dictionaries written for its tests. LibreOffice's
  German and English dictionaries, which an application would use, were not downloaded; their size, the time to read
  them and the time of a suggestion on them are not measured.
* Widgets and margin items have no painter yet; comments and change bars bring them (WL8). The JavaFX composition
  underline is still drawn by `ember-fx-input`, not by the layer.
* Code highlighting stays in the browser (D-WL65).
* Search by format or style, Word's "Go To", its navigation pane and special characters (`^p`, `^t`) in a query wait
  for the shell and for DX1's fields.
* Word itself is not on this machine (Q-WL5): its default ignore rules (D-WL60), its whole-word rule (D-WL68) and the
  case of its suggestions (D-WL74) are taken from its documentation and behaviour as described, not compared.
* A screen-reader check of the Find and Replace dialog and of the spelling menus; their keyboard paths are tested,
  the reading is not.

WL4 is done. Nothing is pushed, tagged or published.

## Appendix O. WL5: evidence

WL5 began on 2026-12-16 on the coordinator's brief to start it as this plan describes it, locally on `master`, with
the rules of WL4: ordinary design questions decided by recommendation and recorded, from D-WL77 on (section 13). It
was built on `master` after the push of `f8374b8`, the last commit of WL4's round on `origin/master`. Nothing of WL5
is pushed. This appendix collects the evidence of the phase and of its gate (section 9). Its findings are numbered
F-WL5P-1 on for the pages and F-WL5S-1 for the sections, so that they collide neither with spike S-WL5's F-WL5-n
(appendix H) nor with each other.

### O.1 The commits

| Commit | What |
| --- | --- |
| `859212f` | `ember-section`: the section nodes, the page vocabulary, `Sections`, the commands, JSON, HTML and labels, and the seam `ProfileAddition` of the Word profile (D-WL77 to D-WL80) |
| `dcda594` | `ember-layout`: the measurer SPI and the page composer, with golden tests on both rows (D-WL81 to D-WL85) |
| `a2bf52e` | `ember-fx-page`: the page view on JavaFX, its fragments, print and the flow view's section line (D-WL86 to D-WL88) |
| `6e00892` | lists, quotes and tables across pages on JavaFX: mirror containers, header rows repeated (D-WL89, D-WL90) |
| `94e8e41` | the seam of the browser page view: `ProjectedView`, one node in several places |
| `7aa25a0` | `ember-page`: the page view in the browser (D-WL91, D-WL92) |
| `26bd2a6` | input over page edges in the browser: input methods, the read-back over parts, the justified continuation, presses beside the bodies (D-WL93 to D-WL100) |
| `81018dd` | caret keys, the clipboard, the mouse, tabs and decorations over page edges: the rest of S-WL2's cases (D-WL101 to D-WL106) |
| `e709d8d` | zoom and print of the browser page view (D-WL107, D-WL108) |
| `a75ae01` | the document editors show pages and switch to the flow and back, on both platforms (D-WL109) |
| `1b605cc` | the status bar and the zoom of the editors (D-WL110, D-WL111) |
| `ee28fe2` | `ember-page-actions`: the Layout group and the Page Setup dialog (D-WL112, D-WL113, F-WL5S-1) |
| `6341838` | the ruler over the pages, on both platforms (D-WL114) |
| `95b8a46` | the measures of skipped pages swept after a drift (D-WL115, F-WL5P-1) |
| `96451fa` | typing in 300 pages within a frame: derived sections, kept layout inputs, the page view after a commit, the editors' listeners once per state, `onChange` after a pause, the timing runs (D-WL116 to D-WL122, F-WL5P-2 to F-WL5P-5) |
| `276e577` | the Word editor in both demos (D-WL123); D-WL77 to D-WL123 in section 13 |
| `75fba11` | the official timing run; JavaFX judged by the key's work (D-WL124, F-WL5P-6) |
| `cd52f09` | the browser suite skips no test (D-WL125, F-WL5P-7) |
| `48d20f7` | the spelling menu's correction at a page edge, from S-WL2 |
| `3b0836d` | S-WL2's edits at the edge itself, keys between two paragraphs on two pages, the double click; Firefox's line break (D-WL126, F-WL5P-8) |
| `2650512` | the demo's Word page in the demo's theme, the page as paper (D-WL127) |
| `0cbbbae` | Chromium's own input method over a page edge: the caret after the end, a block the engine reshaped, the controller after a mended composition, the pages of the selection kept rendered (D-WL128, D-WL129, F-WL5P-9, F-WL5P-10) |
| this commit | the status line and this appendix; sections 5.7.9, 7 and 8 and MIGRATION-3.0 came with the commits above |

### O.2 New modules and suites

Five modules are new: `ember-section`, `ember-layout` and `ember-page-actions`, cross-built, `ember-page` in the
browser and `ember-fx-page` on JavaFX. None has a third-party dependency. `ember-layout` depends on
`ember-document-formats` (D-WL86), `ember-fx-page` on `ember-fx-document`, `ember-page` on `ember-document`; the
editors, their views and `ember-document-formats` depend on none of the five (D-WL77, D-WL109, D-WL112), and the
boundary check knows each.

| Module | Suites | Tests |
| --- | --- | --- |
| `ember-section` (JS and JVM) | `SectionEditingSpec` (25), `SectionFormatsSpec` (5) | 30 on each row |
| `ember-layout` (JS and JVM) | `PageComposerSpec` (31), `IncrementalSpec` (3), `LayoutInputSpec` (2) | 36 on each row |
| `ember-page-actions` (JS and JVM) | `PageActionsSpec` (10) | 10 on each row |
| `ember-page` (JS) | `PageSpecsSpec` (8); in the browser the page specs of O.3 | 8, and 189 browser tests |
| `ember-fx-page` | `FxPageLayoutSpec` (8), `FxPageGeometrySpec` (9), `FxPageInputSpec` (5), `FxPageSwapSpec` (1), `FxPageContainerSpec` (8), `FxPagePrintSpec` (2), `FxSectionLineSpec` (1) | 34 |
| `ember-fx-document-control` | `FxPageTimingSpec` (1), besides the editor's suites that gained the page view | 1 |

The editors' suites on both platforms gained the switch between the views, the status bar, the zoom and the ruler
(`document-editor-pages.spec.mjs`, `FxDocumentEditorSpec`), and the demos theirs (`word.spec.mjs` with the theme of
D-WL127, `FxDemoSpec`).


### O.3 The acceptance of WL5

| Acceptance (section 9) | Result |
| --- | --- |
| composer golden tests identical on JS and JVM | `PageComposerSpec` (31 cases), `IncrementalSpec` and `LayoutInputSpec` run on both rows against the same expected text: the composer writes its pages as text in tenths of a pixel (`PageLayout.tenth`, D-WL81), and each golden case compares that text. The cases of S-WL2's composer are among them, ported (a page that fills, a split between lines, the hanging space after, widows and orphans, a paragraph over several pages, a heading kept with what follows, table rows never split and clipped when too tall, an empty body), and new ones for keep together, page breaks, columns, sections, vertical alignment and advancing a page at a time (D-WL82 to D-WL84). `IncrementalSpec` changes 300 random documents from fixed seeds and compares the restarted composition with a fresh one (D-WL85) |
| S-WL2's cases as a Playwright suite in three browsers (the spike has 63) | 189 tests in five specs, in Chromium, Firefox and WebKit: `page-view.spec.mjs` (11), `page-input.spec.mjs` (12, and 12 more in Chromium alone), `page-keys.spec.mjs` (25), `page-print.spec.mjs` (4) and `document-editor-pages.spec.mjs` (7), so 71 in Chromium and 59 in each of the others. S-WL2's 63 cases are in them by area: its 8 of layout (a paragraph across an edge, both kinds of edge, justified text, a page that grows and shrinks) in `page-view`; its 13 of editing (typing at both sides of an edge and at the edge itself, Backspace and Delete over it, Enter and a join, a paragraph that grows onto the next page and shrinks back, undo and redo, bold, a list item and a table cell across an edge, an edit on a far page, and the check that a key at an edge replaces no element and no text node) and its 10 of the caret (left and right over an edge, up and down between pages and between two paragraphs on two pages, Home and End, Shift over an edge, Ctrl+A) in `page-keys`; its 3 of the mouse (a click on either side, Shift+click and a drag over pages, the double and triple click, a click beside the text) and its 5 of the clipboard (copy, cut and paste over an edge, the text without the page's line break, the spelling menu's correction at an edge) in `page-keys` too; and its 24 of compositions in `page-input`, the protocol at both sides of both kinds of edge, over a selection with and without the input method's key and one that outgrows its page in the three engines, and Chromium's own input method for the same, on screen and off (`@chromium`, D-WL125). The spike's loading in slices has no case of its own: the sweep of the skipped pages (`page-view`, F-WL5P-1) and the timing run cover it. Each test ends with the fresh-layout check (below)
 |
| S-WL3's cases as a JavaFX suite (the spike has 45) | S-WL3's 45 cases are in `ember-fx-page`'s suites and in the composer's: its `PageLayoutSpec` (7) is `FxPageLayoutSpec` (8), `PageGeometrySpec` (9) is `FxPageGeometrySpec` (9), `PageInputSpec` (5) is `FxPageInputSpec` (5), `PageSwapSpec` (1) is `FxPageSwapSpec` (1), and the spike composer's 13 cases are among `PageComposerSpec`'s 31 on both rows. The remaining 10 of `EmulationSpec` were WL2's formatting emulations on JavaFX and are WL2's suites (`FxDocumentLookSpec` and its neighbours). New in WL5: `FxPageContainerSpec` (8: lists, quotes and tables across pages, header rows repeated), `FxPagePrintSpec` (2), `FxSectionLineSpec` (1) and `FxPageTimingSpec` (1). Each case ends with `FxPageCheck`
 |
| each ending with "the pages equal a fresh layout of the same document" | in the browser every test of the page specs ends with `fresh()`: a second page view mounted on the same session lays the pages out from nothing, and its pages, parts and line ranges must equal the first's (`PageFixtures.fresh`, which names a differing height first). On JavaFX `FxPageCheck` lays out a copy of the document in a second view in a scene of its own (F-WL3-8) and compares the pages, and checks that every block's flows show its text and lines |
| switching between the flow view and the page view keeps selection and history | `document-editor-pages.spec.mjs` in the three engines and `FxDocumentEditorSpec` on JavaFX: a switch both ways keeps the selection and the session; typing on both sides of a switch is undone in one step, since a switch is no edit; `FlowOnly` offers no switch (D-WL109) |
| an input-method hand test at a page edge on both platforms | **done by the owner, no fault reported.** On 2026-12-16 he tried the JavaFX demo with the Word editor on pages ("Habe ich sieht sehr gut aus!", 11:13 local time) and reported at 11:38 that he had done the hand test ("Habe schon den Handtest gemacht."), both in the project chat, relayed by the coordinator. Which engines and which steps he ran is not recorded here, as for S-WL2 (appendix F); a fault found later is a finding of WL5. The tools: the harness's `/document-editor?view=page&prose=20` (23 pages, a paragraph across each edge), `FxPagesDemo` (21 pages) and both demos. The automated composition tests at an edge pass (`page-input.spec.mjs`, with Chromium's own input method among them, and `FxPageInputSpec`) |
| 300 pages: typing within one frame on the visible page | the official run of 2026-12-16 (5.7.9): Chromium 6.9 to 9.5 ms a key at 320 pages, Firefox 9 ms, WebKit 15 ms of the key's task (D-WL118), JavaFX 2.2 to 2.7 ms of work at 309 pages (D-WL124); medians, under the lock, an efficiency core kept awake (D-WL117) |
| printed pages equal the pages on screen | `page-print.spec.mjs`: Chromium's PDF has one sheet a page at the page's size, also when the view stood at 150 %, and the print media shows the pages the view laid out (D-WL108); in Firefox, where Playwright does not switch to print media, the test reads the print rules and the named page sheets from the style sheets, and every engine prints from a zoom of 150 % at 100 % and comes back (D-WL125). `FxPagePrintSpec`: one page and three pages printed through `PrinterJob` without a dialog, page for page as on screen |

### O.4 The gate

Four runs in the clean clone of the earlier gates, made clean again before each (LF line endings, no build output,
an empty sbt disk cache of its own), with the repository's 6 GiB for sbt, published only into the private Ivy home
of L.7. `LOADRUN.lock` was absent at every start.

* **Run 1**, at `75fba11`, passed every sbt step and every test, and failed at the CI's evidence summary: four tests
  of the browser suite had skipped (F-WL5P-7).
* **Run 2**, at `cd52f09` (D-WL125; only the CI steps, as the commit changed no Scala), passed every step: 1,155
  browser tests, none skipped.
* **Run 3**, at `3b0836d`, with more of S-WL2's cases, passed every step: 293 suites with 4,096 tests, 1,170 browser
  tests.
* **Run 4**, at `0cbbbae`, with Chromium's own input method and the fixes it called for, is the gate's result:

| Step | Result |
| --- | --- |
| `compile`, `Test/compile`, `ember-fx-spike/compile`, `scalafmtCheckAll` | no error: 160 compile runs over 1,647 source files, all 85 projects |
| `test` | 293 suites with 4,096 tests, all passed, "cached 0": Scala.js 142 suites and 2,069 tests, JVM 151 and 2,027, the JavaFX suites among them |
| ... against WL4 | each of WL4's 272 suites is there: 268 with the same number of tests, 4 with more (`DocumentActionsSpec` on both rows with the status bar's words, `FxDocumentEditorSpec` with the switch, the status bar, the Layout group and the ruler, `FxDemoSpec` with the Word editor), none with fewer. 21 suites are new (O.2) |
| ... against run 3 | the same 293 suites with the same number of tests: `0cbbbae` changed browser tests only |
| `fullLinkJS` of the integration and the three profiles, `editorMetadata`, `publishLocal` | no error; 77 artifacts into the private Ivy home, none into `~/.ivy2` |
| the browser suite, with the CI's JSON report | 1,182 tests in 34 files in Chromium, Firefox and WebKit, 402 in Chromium and 390 in each of the others: WL4's 993 and the 189 tests of the page specs (O.3). 1,180 passed; the other two are the `test.fail` of WebKit on Windows (clipboard), as since 2.1.0. No flaky test, none skipped |
| the other steps of `verify.yml` | the tests of the tools (8), the boundaries (85 projects without cycles or forbidden dependencies and imports), the versioned corpora (11 cases), the server import, `benchmarks/run.mjs`, `test:bench` (15), `test:bench:stress` (3: a block of 100,001 nodes moved in 98.6 to 122 ms in the three engines), the evidence summary, the demo's GitHub Pages build with its test (`verify:pages`, 16 of 16) and the demo's own tests (13 of 13) |
| the benchmarks | core and history within the spread of K.8 to N.4; the string form at 100,001 paragraphs took 237 ms (N.4: 226 and 257 ms) |
| bundles, TASTy-MiMa | O.6, O.7 |

The CI does not run `scalafmtSbtCheck`, which fails on `build.sbt` and `project/plugins.sbt` since 2.1.0 (K.8).


### O.5 What the phase built

* **Sections.** A document is divided by section breaks among the root's children; a section's page setup is what
  its break says, and what it leaves out it takes from the section before (D-WL79). Inserting a break splits a
  paragraph as Enter does, or goes before a block at its start; Backspace and Delete remove a break as one unit
  (D-WL80). Breaks have JSON and HTML, and the flow view shows them as a line with their kind.
* **The composer.** `PageComposer` fills pages and columns from measured blocks: break points between lines,
  keep with next and keep together, widow and orphan control, page breaks before, column and section breaks,
  continuous sections with balanced columns, vertical alignment (D-WL82 to D-WL84). After an edit it restarts one
  page before the first change and splices the old pages once a page starts where an old one did (D-WL85), and
  finds that page by halving (D-WL120).
* **The JavaFX page view.** A paragraph across an edge is one `TextFlow` and mirror flows clipped to their lines,
  as S-WL3 found (F-WL3-3); a list, quote or table across an edge is laid out once and shown by mirrors of its
  geometry on later pages, with header rows repeated (D-WL89, D-WL90). Printing goes through `PrinterJob`.
* **The browser page view.** A projection of its own: each part of a block is an element, keyed by its node and
  its ordinal, measured in place on a rendered page or in a twin in a measuring box beside the editable host;
  `content-visibility` skips pages out of view, and a `ResizeObserver` with an idle sweep keeps the measures true
  when fonts or images change them later (D-WL91, D-WL92, D-WL115). Input over an edge holds: input methods,
  the read-back over parts, a lost `compositionend`, justified continuation lines, caret keys, the clipboard, the
  mouse beside the bodies, tabs and decorations (D-WL93 to D-WL106), with Chromium's own input method too: the pages of a selection stay rendered from the input method's key to the end of its composition (D-WL128), and a block the engine reshaped while composing is built again (D-WL129). Zoom is CSS `zoom`, and print gives each page
  a sheet of its size (D-WL107, D-WL108).
* **The shell.** Both editors take a page module through their options and switch between pages and the flow
  without losing selection or history (D-WL109); a status bar with the page, the words, the language and the zoom
  (D-WL110, D-WL111); Word's Layout group and Page Setup dialog from `ember-page-actions` (D-WL112, D-WL113); a ruler
  over the pages that moves indents and sets tab stops (D-WL114).
* **Performance.** At 320 pages a key cost Chromium about 124 ms before WL5.6: the listeners of each commit did work
  in the size of the document. They now keep what they derive per state or limit it to what a commit touched
  (D-WL119 to D-WL122), and `onChange` waits for a pause (D-WL116). O.3 has the result.
* **The demos.** Both demos open the Word editor with pages on a German sample document (D-WL123); in the browser demo the Word page wears the demo's light and dark theme, and a page is white paper with black ink in either (D-WL127).

### O.6 Bundles

The three content-profile bundles (`fullLinkJS`, as `tools/measure-editor-bundles.mjs` counts them) against release
2.1.0 (K.7), in the gate's clone. The budget of 6.2 is 10 % for the 3.0 line.

| Profile | Bytes | gzip | Brotli |
| --- | --- | --- | --- |
| text | 2,160,274 → 2,309,014 (+6.89 %) | 303,283 → 324,450 (+6.98 %) | 214,240 → 228,458 (+6.64 %) |
| markdown | 2,779,316 → 2,930,559 (+5.44 %) | 388,191 → 410,088 (+5.64 %) | 274,437 → 289,020 (+5.31 %) |
| standard | 3,156,531 → 3,322,622 (+5.26 %) | 435,900 → 459,546 (+5.42 %) | 303,211 → 319,432 (+5.35 %) |

Against WL4 (N.6) each profile grew by about 24.5 KB, 3.8 KB with gzip: the seam of the page view in `ember-ui` and
`ember-browser`, which every editor links (`ProjectedView`, one node in several places, the position map over pieces,
the own writes, the controller's changes of D-WL129 and F-WL5P-9). None of the page modules is in the three bundles:
`ember-pages`, `content-visibility`, `data-ember-continued` and `ember-section` occur in none of them. The text profile
has 3.1 % of the budget left; the owner has said the budget may be higher.


### O.7 API: TASTy-MiMa against 2.1.0

TASTy-MiMa 1.4.1 ran at `75fba11` as for MIGRATION-3.0 (its section 7), each 2.1.0 artifact against its 3.0.0-SNAPSHOT counterpart: of the 28 Scala.js artifacts 12 report no problem and 16 report 223, of the 24 JVM artifacts 10 report none and 14 report 187. WL5's share is the seam of the page view, `ProjectedView` in the signatures of `SelectionPort`, `FocusController`, `RecoveryController`, `DomPositionMap` and `ProjectionWriteGuard` (MIGRATION-3.0, section 3); the rest of WL5 is new modules and new members (its section 6). The commits after `75fba11` change no public signature, only private members and behaviour (D-WL125 to D-WL129, MIGRATION-3.0 section 4), so the list stands.

### O.8 Findings

* **F-WL5S-1, a section's change reached the sections after it** (fixed in `ee28fe2`). Changing the setup of one
  section changed the sections after it that took the property from it (D-WL79), so turning the first of two
  sections turned both. A section after a changed one now keeps what it showed.
* **F-WL5P-1, Firefox lays its system fonts out again after the first frames** (D-WL115). A block on a skipped page
  kept the measure of the first layout until its page was rendered.
* **F-WL5P-2, the flow view at 300 sections costs Chromium 13 to 25 ms a key**, nearly all of it the engine's own
  layout of the whole surface and its selection sync: the flow view has no `content-visibility`. Not a WL5 target
  (the flow view is for mail and short documents); for later.
* **F-WL5P-3, the tabs of the flow view measured the column at every key.** Firefox's flow view took 33 ms a key; with
  D-WL122 it takes 8 to 9.
* **F-WL5P-4, the power plan doubles a light load's time** (D-WL117). Under the reference machine's balanced plan
  Firefox needs 16 to 19 ms for a key whose work takes 7 to 9 ms with the processor kept awake.
* **F-WL5P-5, the sweep missed blocks** (fixed in `96451fa`). A block divided by the first layout had no twin and
  was never swept; a font may move a divided paragraph's line breaks and keep its height; a twin the sweep made in
  Firefox is laid out once more after its first frames; and WebKit, which has no idle callback, began the sweep
  again at every drift. With six workers the sweep test failed 8 times in 12 before; now 48 of 48 pass.
* **F-WL5P-6, the JavaFX total measures the pulse clock** (D-WL124). The time from a key to the end of its layout
  pulse locks to a phase of the toolkit's pulse: the same build measured 11 ms and 19.5 ms.
* **F-WL5P-7, the evidence summary refuses a skipped test** (D-WL125, fixed in `cd52f09`). The first gate run had
  four: the triple click and the print media in Firefox, where Playwright's driver over WebDriver BiDi counts no
  third press and does not switch to print media, and the PDF, which only Chromium makes. The CI's
  `tools/summarize-editor-evidence.mjs` takes no skipped, flaky or unexpected test, so the run failed there with
  every test green. Each of the four now checks in every engine what that engine can show; what only Chromium can
  run carries the tag `@chromium`, which the projects of the other engines leave out.
* **F-WL5P-8, Firefox keeps a line's old break when text is added at the end of a run that another run follows**
  (D-WL126, fixed in `3b0836d`). Found by porting S-WL2's check of typing at the edge itself: a letter typed at the
  end of the first part, where the next run begins a word, joins that word, and a fresh layout puts it on the next
  page with the word; the page view kept it on the page above. The twin in the measuring box showed the cause
  with a letter appended by hand: Firefox leaves the letter on the line above until the column is laid out from
  nothing, while Chromium and WebKit move it at once. A twin the view changed is now laid out again before its
  lines are read. The browser timing run after the fix gave the same times as before (O.3).

* **F-WL5P-9, Chromium's caret stood before the composed text** (fixed in `0cbbbae`, in the flow view too). Found by
  porting S-WL2's cases with Chromium's own input method: after the candidate was chosen the caret stood at the
  start of the composed word. Chromium ends a composition in the task of its last input, whose selection change is
  still queued then, and the controller's sync at the end wrote the selection it had last read. The controller now
  reads the queued selection before it syncs. The protocol tests could not show it, as they set the selection
  themselves.
* **F-WL5P-10, without the input method's key Chromium reshapes the paragraph over an edge** (D-WL129, fixed in
  `0cbbbae`). Over a selection across a page edge and with no key before the composition (D-WL93 needs it), Chromium
  moves the rest of the paragraph into the part on the first page and writes runs outside their parts. The page
  view put back only blocks the document had not changed, so the pages kept Chromium's shape; the controller found
  the structure unreadable and stayed in recovery, deaf to every later key, although the repair at the end had built
  the damage again. Now the page view builds again every block the browser gave another shape while composing, and
  checks that each run stands in its part, and the controller goes on once the repair or the view's own write has
  made the view sound. The composed text is not kept in this case, as S-WL2 expected (appendix F): what holds is that
  the next key lands and that the pages are the document's.
* **The case S-WL2 left open is closed** (F-WL2-9, D-WL128). Off screen, an input method that starts over a selection
  the document has just removed at its key went, in Chromium, into a block near the view and left a stray character
  in the paragraph: once the selection was a caret, its page was no longer relevant to the engine and was skipped. The
  view now keeps the pages of the selection rendered from the key until the composition has ended and is laid out,
  and gives them back a frame later; the composed text lands where the selection was, on screen and off, in both
  kinds of edge. Of S-WL2's two candidates (appendix F) this is the second, narrowed to a composition: the first,
  patching only text until the end, cannot express the document's removal over two parts. Scrolling the selection
  into view at the key was tried and is too late for the engine.
* **F-WL5P-11, the page tests on the CI's Linux** (found after the push of `55f25eb`). 14 of the 1,182 browser tests
  failed on `ubuntu-latest`, all of the page view, and 15 were skipped; on Windows all of them pass, also with
  DejaVu Serif, DejaVu Sans, Verdana, Times New Roman and seven other families for Georgia (the harness takes
  `EMBER_PAGES_FONT`, and `EMBER_PAGES_FONT_DIR` serves the fonts of a folder as web fonts) and with the CPU slowed
  eightfold. Ten failures were chance. No Linux font put a page edge at a run boundary: seven tests of Chromium's
  input method failed on the missing edge and the fifteen that skip without one were skipped, which the evidence
  summary does not take (D-WL125). Now such an edge is made: the first paragraph on two pages gets a run boundary at
  its edge, the rest of the run underlined, which moves no line. A double click at a fixed distance from the edge
  met a space (Chromium, WebKit); it now aims at a letter inside a word. A printed length rounded the other way
  (Firefox, 279.15); printed and shown lengths now agree within half a pixel. WebKit took longer than the history's
  half second to switch the view, so the typing on both sides became two steps; the page's clock now stands still
  over the switch, and what is tested is that the switch itself ends no step. Four are not explained without a
  Linux: Firefox's ArrowDown went a page too far from the last line of a page (three tests; compare D-WL101), and
  in Chromium an input method without its key over an edge with the pages off screen ended in a DOM move whose
  reference node was no longer its parent's child. Every page test now leaves its evidence in the report when it
  fails: the fonts, the pages the engine renders, the DOM's and the session's selection, the layout, the errors, and
  the stack of every DOM insertion or move that failed.
* **F-WL5P-12, a part the browser took out of its column** (found in the CI's evidence for `184fac1`, fixed in DX2).
  In the run after the push of `184fac1` the same four tests failed; the Chromium one left the stack of its failed
  move: a placement put a block's part before an element that was no longer its column's child.
  Taking a part's element out of its column while an input method composes, as Chromium does with the second part
  of a paragraph it joins over an edge, shows it: the view noted the change on the column, which names no block,
  kept the part as it was, empty on its page, and the pages differed from a new view's. Now an element the browser
  takes out of its place or puts into another names its own block, which is built again when the composition ends;
  a test takes the part out in the three engines. Whether this was all of the CI's failure only its next run can
  say. For the three Firefox tests the evidence now also names, per page, the text blocks whose parts its DOM holds
  and the part that holds the DOM's focus, so that the next run tells a DOM off its layout from a reading off the DOM.

* **F-WL5P-13, the input's last read of a composition was laid out at once** (found in the CI's evidence for
  `a8be7a0`, fixed in `263c203`). After the push of `a8be7a0` seven page tests failed on the CI's Linux
  (run 49863216250): F-WL5P-12's new test in the three engines, Chromium's input method without its key over an
  edge with the pages off screen, and Firefox's three of ArrowDown (F-WL5P-11). The four of input failed in the move
  F-WL5P-12 had named, a block's part put before an element the browser had taken out of its column. The view stops
  holding the pages at a composition's end and puts back what the browser wrote a task later; the input reads the
  composed text in the end's own task, after the view, and the view laid that commit out at once. Where the commit
  moved the edge, the next block went before the part that was gone. A commit between the end and the put-back now
  waits for it. Windows' own fonts served by the harness as Calibri, the template's family that the CI's Linux does
  not have, showed it on Windows: under Times New Roman, Verdana and Trebuchet MS variants of the test failed as on
  the CI. A new test composes over a text node longer than the paragraph's second part, which leaves the
  paragraph on one page under any fonts; WebKit fails it without the fix.
* **F-WL5P-11, Firefox's ArrowDown, read from the evidence** (fixed in `263c203`). In the same run the DOM's
  selection after ArrowDown from the first part of block 7, on the first page, stood in block 17 on the third, and
  the DOM held every part where the layout put it: Firefox 155's own step went a page too far, not the view's
  reading of it. Firefox 162 steps right on Windows, and Playwright's Firefox 155 does not start there. The view
  now takes a vertical step over a column's edge itself (D-WL159); a new test steps between two columns side by
  side, for which the fixture's prose takes a number of columns.
* **F-WL5P-14, a heading stayed at a page's foot** (found under those fonts, fixed in `263c203`). Keep with next
  (D-WL83) asked only whether two lines of the next paragraph fit below the heading; a paragraph of three lines
  with room for two moves whole under widow control, and the heading was left alone at the foot of its page
  (WebKit, Times New Roman for Calibri). The composer now asks what its line breaking does: lines that leave two
  for the next page as well. Two cases in `PageComposerSpec`. Under Times New Roman and Trebuchet MS the bold
  over the edge test also met a bold run of the prose's own, and a page under Georgia began with a table, whose
  cell below the caret is not the next paragraph; both tests now allow for that.
* **F-WL5P-15, Firefox with the harness's web fonts keeps a measure from a moment of the load** (fixed in WL6,
  `95a22b6`, D-WL177; the cause in S.6). With Georgia
  or Tahoma served as Calibri, Firefox 162 on Windows has a block on the first page measured with two lines where a
  new view measures one, a second and a half after the load and with no edit, and every page test that compares
  the pages with a new view's fails; under the four other fonts it does not. It is so at `a8be7a0` as well, and
  neither with installed fonts nor on the CI. Not understood yet; a guess is that the engine lays the text out
  more than once while the fonts arrive, the view measures the block again at the first change (D-WL92), and the
  block, by then on a page the engine skips, is not seen to change back, nor swept (D-WL115). For WL6, which
  found the cause: a system font that arrives late, not a web font (S.6).

### O.9 Not done, not verified

* A table row taller than a page is clipped, not split (WL9). On JavaFX an inline embedded node shows empty in a
  mirror flow, controls and pictures in a later part of a container are snapshots taken again when their size
  changes, and a table's column handles work on its first part only.
* The view takes a vertical step over a column's edge itself (D-WL159), tested from page to page and between two
  columns side by side; whether Firefox 155 on the CI's Linux passes F-WL5P-11's three tests with it, and the
  input tests with F-WL5P-13's fix, only the next run there shows. F-WL5P-15 is fixed in WL6 (S.6).
* Turning the page keeps the margins as they are; whether Word turns them is to be checked against Word with DX1
  (D-WL113). Word is not on this machine (Q-WL5).
* The ruler has no tab-kind selector and no double click to the Tabs dialog; its markers are read by a screen reader
  but not moved by keys (D-WL114). A screen-reader check of the status bar, the Layout group and the Page Setup
  dialog was not made.
* Headers, footers, notes and fields on pages are WL6; a section's header and footer distances are in its setup and
  its dialog, but nothing stands there yet. Done in WL6 (appendix S).
* The flow view's cost at 300 sections (F-WL5P-2).
* The timing run was not repeated after `0cbbbae`: its changes run while an input method composes and add one
  comparison to a key.

WL5 is done and pushed (`55f25eb`); nothing of it is tagged or published.

## Appendix P. DX1: evidence

DX1 began on 2026-12-16 on the coordinator's brief to finish the 3.0 scope with DX1 and DX2 as section 5.10,
appendix B and G.5 describe them, locally on `master`, with the rules of WL5: ordinary design questions decided by
recommendation and recorded, from D-WL130 on (section 13). The public corpus of appendix G (1,673 files of
LibreOffice and Apache POI at the commits G names) and the transitional schemas of ECMA-376 Part 4 (fifth edition,
December 2016) were downloaded on the owner's word ("ja, laden", 2026-12-16) into ignored folders under `target/`.
Nothing of them is in a commit or a fixture, and their files are read with Ember's own bounded reader alone. The
owner's two documents were read in place, and only counts of them are written down. Findings are numbered
F-DX1-n.

### P.1 The commits

| Commit | What |
| --- | --- |
| `30a1b62` | `ember-docx` with the container (ZIP read and write), the XML (reader, tree, writer, markup compatibility) and the package (parts, content types, relationships), on both rows |
| `5d5dcfb` | the import and the export, first cut: paragraphs, headings, runs and their properties, styles and the theme, links and `HYPERLINK` fields, document properties, wrappers kept around what they wrap, everything else preserved where it stands, and the loss report (D-WL130 to D-WL134, F-DX1-1, F-DX1-2) |
| `69cf05c` | the corpus round trip (`CorpusRun`), what it found between the first export and the second, and the tests the first cut lacked (D-WL135 to D-WL137, F-DX1-3, F-DX1-4) |
| `9b5f144` | the exports against the schemas (`SchemaCheck`), and a link inside a revision written as a field (D-WL138, F-DX1-5, F-DX1-6) |
| `9a186bb` | fuzz tests of the import and the export on both rows |

### P.2 The corpus round trip

`CorpusRun` takes every file through import, export, import, export and import, and compares the Ember model
after one export and the carriers from the second export on (D-WL136). The last run, at `9b5f144`, on the JVM
with eight threads:

| | Files |
| --- | --- |
| public files | 1,673 |
| refused by the import, each by a kind with a name | 26 |
| taken | 1,647 |
| the same Ember model after one export | 1,647 |
| the same carriers from the second export on | 1,647 |
| the owner's documents: taken, the same model, the same carriers | 2 of 2 |

The 26 refused are S-WL4's 25 (appendix G.1) and one more: a POI fuzz file whose damaged entry the census never
opened. The import reads every part, so it meets the entry's wrong checksum and names it. A file takes 21 ms in the
median, 122 ms at the 95th percentile and 6.4 s at most, which is one of LibreOffice's large test documents on a
busy machine; the 1,673 take 15 s. The first run, over the first cut, ended five files in an exception (a line of
"at least nothing", which `LineSpacing` rightly refuses), refused four more than now, and had another model
after one export in 753 of the 1,638 it took; the runs after each round of changes had 29, 2 and none (F-DX1-4).

### P.3 The schemas

`SchemaCheck` checks every XML part of an export whose root a transitional schema declares (WordprocessingML,
DrawingML main, chart and diagram, the extended and custom properties, custom XML properties and bibliography),
and the part of the same name in the file it came from. Markup compatibility is applied first, as Part 3 has a
consumer of these schemas do it: a namespace the schemas do not define and the part declares ignorable is taken
out, and an alternative content gives its first choice the schemas understand, or else its fallback. The schemas
come from their folder alone; an import of anything else would stop the check, so nothing is fetched. The validator
sees Ember's serialization only.

| | Count |
| --- | --- |
| a new document of the profile: parts checked, valid | 3, 3 |
| the hand-made fixture after a round trip: parts with errors | 1, whose two errors the fixture has itself |
| public exports: parts checked | 15,373 |
| valid exports of them | 15,038 |
| valid originals of them | 14,985 |
| exported files with every checked part valid | 1,354 of 1,647 |
| exports with a kind of error the original part had not | 0 |
| the owner's documents: parts checked, valid in the export, valid in the original | 20, 20, 20 |

Every error of an export is one its original had: LibreOffice's test files hold invalid markup on purpose
(`w:qFormat` inside paragraph properties, `w:numId` outside `w:numPr`, out-of-range values), which Ember keeps as it
found it. Exports are valid more often than their originals because the export drops Word's session marks
(appendix B). Not checked: the core properties, relationships and content types, whose schemas are in Part 2 and
were not downloaded, and parts in Microsoft's own namespaces (chart styles, 34 parts).

### P.4 Findings

* **F-DX1-1, shared code must not use `java.util.Locale`.** `String.toUpperCase(Locale.ROOT)` does not link on
  Scala.js; hex digits are written without a locale.
* **F-DX1-2, the first export is not a fixed point of the carriers.** It drops parts and relationships nothing
  names (the fixture's picture that no drawing names) and declares extension namespaces ignorable. *Decides:*
  D-WL136.
* **F-DX1-3, the first cut's tests were thin.** Nine tests were added in `69cf05c` and `9b5f144`: document
  properties read and written back with the ones Ember does not name kept, several runs of one content control
  written into one control, the marks of an empty paragraph's mark, the loss report's kinds, a link the policy
  refuses kept as Word wrote it, a link made in Ember with a relationship id of its own, a strict document written
  in the transitional names, a link inside a revision, and one document with everything the corpus found.
* **F-DX1-4, what the corpus found between the first export and the second.** Whitespace between elements was read
  as content; namespace declarations came back in another order; properties Ember models stayed in the run's
  extras beside the value, or a second element of one kind beside the first; "none" and the baseline were read as
  marks that switch something off; an East Asian or complex-script font without a Latin one was lost; a symbol's
  run kept its fonts twice; an empty run parted two texts of the same marks; markers between blocks and inside
  content controls moved; and the numbers of wrapper groups had gaps that a second import closed. *Decides:*
  D-WL136 and D-WL137; the reader takes each in the form the export writes.
* **F-DX1-5, a link inside a revision.** A `HYPERLINK` field inside `w:ins` became a `w:hyperlink` inside `w:ins`
  on export, which the schema does not allow: a revision of a run holds runs. Two public files had it. *Decides:*
  D-WL138.
* **F-DX1-6, the JDK's validator is not safe for threads in a bounded repetition.** It keeps the counts of a
  `maxOccurs="3"` (the separators of `w:footnotePr`) in the grammar it shares, and eight threads gave errors neither
  file has. The check loads its schemas once per thread. This concerns the check, not Ember.

### P.5 Fuzz tests

`DocxFuzzSpec` changes the hand-made fixture at random with fixed seeds, on both rows: 150 packages with bytes
changed, cut or repeated, 150 main parts and 200 style parts with ranges deleted, markup put in (entities, a
document type, CDATA, broken tags, content controls, revisions, fields, symbols) and ranges repeated. Every case
ends in a document or in an error with a kind, never in an exception, and every file the import takes the export
writes and the import takes again as the same model.

### P.6 Not done, not verified

* Neither Word nor LibreOffice is on this machine (Q-WL5), so no export was opened in either. The coordinator
  allowed NeatOffice's `soffice.exe` as a partial stand-in for exported files only. NeatOffice is a derivative of
  LibreOffice, not LibreOffice itself, and would not replace the hand checks; and it could not be started: it is a
  Store package, Windows refuses to start a program of a package from its folder, and the package has no execution
  alias. Nothing was changed to get around that.
* The hand checks that need Word and LibreOffice: exported files open without a repair prompt (a new document, the
  fixture, and a sample of the corpus, which `CorpusRun --write` writes); the nine points of resolution of
  appendix H.2; whether `stylesWithEffects.xml`, which the export drops, is missed by an older Word; the look of
  styles, the theme and headings after a round trip; a link inside a revision shown as a link (D-WL138); and
  D-WL113's margins of a turned page.
* DX2: tables, numbering and lists, inline pictures, floating drawings and the alternative content around them
  are preserved where they stand, not mapped (appendix B). DX2 maps them in appendix Q.

## Appendix Q. DX2: evidence

DX2 continues DX1 on the coordinator's brief of 2026-12-16, with the same rules: locally on `master`, ordinary
design questions decided by recommendation and recorded from D-WL139 on, the public corpus and the schemas of
appendix P read from their ignored folders with Ember's own reader, nothing of them in a commit or a fixture.
Findings are numbered F-DX2-n. F-WL3-15, the grid of a table built once per document and not once per place, was
the first item (`af143b0`, appendix M.8); the CI fix of F-DX1-7 came before it (`184fac1`).

### Q.1 Tables

`DocxTables` lays a `w:tbl` out on its grid and builds the table, its rows and cells, with the properties of
D-WL141 and the carriers of the rest (D-WL139 to D-WL141); `TableProps` reads and writes the table, row and cell
properties. `BodyWriter` writes the table back from the grid of `Tables.grid` (D-WL143): a merged area as
`w:gridSpan` and `w:vMerge`, empty fill cells at either end of a row as `w:gridBefore` and `w:gridAfter`,
wrappers around rows and cells again, the properties in the schema's order. A cell inside a merged area to the
right of its first column is written by the span; content that was put into it is lost and reported.

| | Count |
| --- | --- |
| public files taken (`CorpusRun`) | 1,647 |
| the same Ember model after one export | 1,647 |
| the same carriers from the second export on | 1,647 |
| tables kept as they stand: no rows (one file, two tables); inside a run (one) | 3 |
| floating tables in the flow, their position kept and reported (`w:tblpPr`) | 63 in 56 files |
| cells of the older horizontal merge, kept and reported (`w:hMerge`) | 2 in one file |
| exports with a kind of schema error the original part had not (`SchemaCheck`) | 0 |
| exported parts valid, against DX1 | 15,044 against 15,038 of 15,373 |
| exported files with every checked part valid, against DX1 | 1,359 against 1,354 of 1,647 |

A file takes 25 ms in the median and 196 ms at the 95th percentile; the 1,673 take 33 s on eight threads. The
exports are valid more often than in DX1 because the export writes the table properties in the schema's order
where the originals had them out of it. `DocxTableSpec` has seven tests on both rows: the grid with spans, merges and fills, the round
trip and what it writes, markers and content controls around rows and a table in a cell, a cell that ends with a
table, a table kept as it stands, a table of another format with a header row and column alignments, and a fill
cell given content. `DocxFuzzSpec` has a fourth case: 200 tables changed element by element (deleted, put in,
repeated, moved), every one taken and written back as the same model; 4,000 of another seed were, once.

### Q.2 Table styles

`DocxStyles` maps table styles as D-WL144 says, with `TableProps` for their table, row and cell properties, so
that the resolver of 5.3.5 applies their regions to the tables that name them.

| | Count |
| --- | --- |
| table styles in the public files | 4,160 in 1,432 files |
| their regions: first row, first column, last row, last column | 2,115, 1,683, 1,406, 1,296 |
| their bands: first and second of rows, first and second of columns | 996, 243, 809, 199 |
| their corners: north-west, north-east, south-west, south-east | 465, 442, 781, 110 |
| regions of the type `wholeTable` or of no known type | 0 |
| the same Ember model after one export, the same carriers from the second export on | 1,647, 1,647 |
| exported parts valid (`SchemaCheck`), against Q.1 | 15,046 against 15,044 |
| the owner's documents: table styles, regions | 200, 1,298 |
| the owner's documents: the same model and carriers, parts valid in the export and the original | 2 of 2, 20 of 20 |

The owner's 1,298 regions are the 1,298 `w:tblStylePr` the census of S-WL4 counted in their style sheets (appendix
G.3), every one mapped. `DocxTableSpec` has two more tests: a style with band sizes, properties and three regions
read and written back, and a style whose regions were changed in Ember written as changed. `DocxFuzzSpec` has a
fifth case: 200 style parts with a table style changed element by element. Each one the import takes it writes
back as the same model; the 21 it refuses are parts that are no XML document any more, the root deleted, repeated
or a `w:` element moved out of it.

### Q.3 Numbering

`DocxNumbering` reads the numbering part into definitions (D-WL145), the paragraphs' and the paragraph styles'
`w:numPr` into `Numbering` and `NumberingRestart` (D-WL146, D-WL148), and writes them back into the part and the
`w:numPr` it had (D-WL147); `BodyWriter` writes Ember's lists as numbered paragraphs (D-WL149). In this step the
import built no lists from numbered paragraphs yet: every numbered paragraph was a paragraph with `Numbering`,
and the counts below are of that state (Q.4 builds the lists). A census of the corpus (`NumberingCensus`, counts only) came first and settled the defaults of the
standard where Ember's model and Word's part differ.

| | Count |
| --- | --- |
| files with a numbering part; abstract definitions; instances | 455; 5,247; 6,449 |
| definitions from the files in the model | 5,398 |
| numbered paragraphs, in files | 1,515, 160 |
| paragraphs that turn numbering off (`w:numId` 0) | 39 in 25 files |
| paragraphs that restart a count (`NumberingRestart`) | 30 in 18 files |
| numbered paragraph styles; styles that turn it off | 1,107 in 192 files; 91 in 48 |
| labels aligned at the end or centred, kept and reported | 3,547 in 221 files, 8 in 4 |
| levels in a number format Ember does not count, kept and reported | 81, in 15 formats |
| picture bullets; `w:legacy`; alternative content in a level, kept and reported | 64; 219; 2 |
| start overrides of a deeper level that differ from the level's start, reported | 9 in 3 files |
| `w:numPr` that name no definition, kept and reported | 173 in 87 files |
| the same Ember model after one export, the same carriers from the second export on | 1,647, 1,647 |
| exported parts valid (`SchemaCheck`), against Q.2 | 15,062 against 15,046 |
| exported files with every checked part valid, against Q.2 | 1,366 against 1,359 of 1,647 |
| exports with a kind of schema error the original part had not | 1 (F-DX2-6) |
| the owner's documents: definitions, numbered styles, `w:numPr` with no definition | 26, 12, 2 |
| the owner's documents: the same model and carriers, parts valid in the export and the original | 2 of 2, 20 of 20 |

A file takes 25 ms in the median and 228 ms at the 95th percentile. `DocxNumberingSpec` has seven tests on both
rows: definitions, instances, restarts and the paragraphs' numbering read with their labels; the round trip and
the instances it writes; numbered styles at the level that names them; numbering changed in Ember (another level,
none, a restart Ember made, which gets an instance of its own); Ember's lists written as numbered paragraphs that
count as the lists did, with a continued list and one without a definition; a `w:numPr` without a level kept as
it was; and no numbering part for a document that numbers nothing. `DocxFuzzSpec` has a sixth case: 200 numbering
parts changed element by element under a body and styles that name them. More than 150 are taken and written
back as the same model, the rest refused as parts that are no XML document any more.

What the standard leaves open, or Word may do otherwise, and Ember decided (to be checked in Word, Q.8): instances
of one abstract definition share its counters (64 paragraphs in 7 files name a plain instance after another
restarted the definition, and Ember counts on from the restart); a `w:lvl` in a level override replaces the
whole level (one file overrides a level in part); a level without `w:start` starts at 0 (809 levels).

### Q.4 Lists from numbered paragraphs

`DocxLists` is a pass over the body the import has built, before the document is (D-WL151): runs of sibling
paragraphs in the body or in a table cell that nest cleanly become lists, each paragraph an item, a deeper level
the nested list in the item before it. A run is kept only where `NumberingIndex` gives every block of the document
the label it had as numbered paragraphs; otherwise the paragraphs stay as they were. The export writes the lists
back as the paragraphs they came from (D-WL149), a restart through the instance the first paragraph named. Two
restarted lists side by side stayed two lists only until the first edit in the second (F-DX2-7, D-WL152).

| | Count |
| --- | --- |
| lists; items, in files | 691; 1,353, in 140 |
| numbered paragraphs that stay paragraphs (levels that skip, headings, a label that would change), in files | 162, in 35 |
| restarts left on paragraphs, against Q.3 | 11 in 8 files, against 30 in 18 |
| the same Ember model after one export, the same carriers from the second export on | 1,647, 1,647 |
| exported parts valid (`SchemaCheck`); files with every checked part valid | 15,062 of 15,373; 1,366 of 1,647 |
| exports with a kind of schema error the original part had not | 1 (F-DX2-6, as in Q.3) |
| the owner's documents: lists; the same model and carriers; parts valid | none (they number through styles); 2 of 2; 20 of 20 |

The corpus takes 17.7 s on eight threads, a file 16 ms in the median, 126 ms at the 95th percentile and 10.4 s at
most, against 39.6 s, 34 ms, 209 ms and 25.2 s with the lists before F-DX2-8 was fixed (the same machine, not on
pinned cores). `DocxNumberingSpec` has an eighth test on both rows: numbered paragraphs that nest, skip a level,
restart a nested level, continue after body text and stand in a table cell, read as lists and written back as the
same paragraphs and instances; the first and the fourth test now read lists where they read paragraphs.
`NumberingSpec` has a test for D-WL152, which fails without it.

### Q.5 Pictures, drawings, alternative content and foreign objects

`Drawings` reads a `w:drawing` whose graphic is a picture of a type both engines show as an `ImageNode`, in the
line or floating (D-WL153, D-WL154), and gives every other drawing, VML picture, embedded object and alternative
content the picture its file has for it, or a box with its name (D-WL157, D-WL158). The export writes a picture
into its carrier and a new one into a part of its own (D-WL155), and every drawing keeps an id of its own
(D-WL156). `DrawingCensus` counted what the corpus has, read with Ember's own reader, counts only; the owner's
two documents have no drawing at all, so the shares are the public sets' and no frequencies (F-WL4-18).

| | Count |
| --- | --- |
| pictures in runs of the main part, nested ones included: in the line; floating | 150 in 81 files; 85 in 62 |
| their parts: PNG, JPEG, GIF; EMF, WMF, TIFF; no content type or no part | 129, 64, 19; 8, 4, 5; 3 |
| pictures read as an `ImageNode`, in files; of them floating | 187 in 114; 77 in 56 |
| drawings that stay foreign objects (charts, diagrams, shapes, groups, locked canvases, pictures of other types), in files | 114 in 80 |
| alternative content in runs, in files; its choices: shapes, groups, canvases, chart extensions | 429 in 213; 358, 60, 9, 2 |
| its fallbacks: VML (with a picture Ember shows), a drawing with a picture | 425 (4), 2 |
| VML pictures with `v:imagedata`, nested ones included; of a type Ember shows | 42 in 21 files; 36 |
| embedded objects (`w:object`), nested ones included; previews Ember shows, previews in EMF or WMF | 53 in 38 files; 2, 50 |
| drawing ids repeated in the main part, in files (F-DX2-9) | 9 in 8 |
| the same Ember model after one export, the same carriers from the second export on | 1,647, 1,647 |
| exported parts valid (`SchemaCheck`); files with every checked part valid; a kind of error the original had not | 15,062 of 15,373; 1,366 of 1,647; 1 (F-DX2-6) |
| a new document with a picture made in Ember: parts valid | 3 of 3 |
| the owner's documents: drawings; the same model and carriers; parts valid | none; 2 of 2; 20 of 20 |

The corpus takes 17.9 s on eight threads, a file 17 ms in the median, 129 ms at the 95th percentile and 10.6 s at
most, as in Q.4. The export reports no loss over the corpus. `DocxPictureSpec` has ten tests on both rows: a
picture in the line and a floating one read with source, size, text, title and marks; the boxes and fallback
pictures of an EMF picture, a chart, a shape's alternative content, an embedded object and a text box; the round
trip of all of them; a changed size, text and title written into the drawing the file had; a picture made in
Ember in a part of its own at the size its bytes say; a copied picture with an id of its own; a changed source in
a new part without the old SVG; a picture the store has no bytes of, left out and reported; a repeated id read;
and a profile without pictures, which keeps them foreign objects showing their picture. `SchemaCheck` checks a new
document with a picture made in Ember besides the corpus.

### Q.6 The gate

DX2 completes the scope of 3.0 (section 9, Q-WL13): WL1 to WL5 with DX1 and DX2. The
gate ran once, at `cbac380`, in a clean clone of its own (LF line endings, no build output, an empty sbt disk cache
of its own), with the repository's 6 GiB for sbt, published only into a private Ivy home in the session's scratch
folder. `LOADRUN.lock` was absent at the start; the gate held it over the browser suite and the benchmarks.

| Step | Result |
| --- | --- |
| `compile`, `Test/compile`, `ember-fx-spike/compile`, `scalafmtCheckAll` | no error, all 87 projects |
| `test` | 313 suites with 4,328 tests, all passed, none skipped: Scala.js 152 suites and 2,185 tests, JVM 161 and 2,143, the JavaFX suites among them |
| ... against WL5 (O.4, run 4) | each of WL5's 293 suites is there: 289 with the same number of tests, 4 with one more (`NumberingSpec` and `TableFormatSpec` on both rows: D-WL152 and F-WL3-15), none with fewer. 20 suites are new: the ten of `ember-docx` on both rows, with 114 tests on each |
| `fullLinkJS` of the integration and the three profiles, `editorMetadata`, `publishLocal` | no error; 79 artifacts into the private Ivy home, 41 Scala.js and 38 JVM rows, none into `~/.ivy2` |
| the corpus round trip and the schema check, from the clone | as in Q.5: 1,647 of 1,647 the same model and carriers, no export loss, 19.2 s on eight threads; 15,062 of 15,373 parts valid and 1,366 of 1,647 files, one file with a kind of error its original had not (F-DX2-6); a new document, and a new one with a picture, valid |
| the browser suite, with the CI's JSON report | 1,185 tests in 34 files in Chromium, Firefox and WebKit (403, 391 and 391): WL5's 1,182 and F-WL5P-12's test in each engine. 1,183 passed; the other two are the `test.fail` of WebKit on Windows (clipboard), as since 2.1.0. No flaky test, none skipped |
| the other steps of `verify.yml` | the tests of the tools, the boundaries (87 projects without cycles or forbidden dependencies and imports), the versioned corpora (11 cases), the server import, `benchmarks/run.mjs`, `test:bench` (15), `test:bench:stress` (3: a block of 100,001 nodes moved in 97 to 120 ms in the three engines), the evidence summary, the demo's GitHub Pages build with its test (`verify:pages`, 16 of 16) and the demo's own tests (13 of 13) |
| the benchmarks | core and history within the spread of K.8 to O.4; the string form at 100,001 paragraphs took 223 ms (O.4: 237 ms) |

After the gate, `12094fa` added a table made in Ember to `DocxTableSpec` (a header row, aligned columns of their
own widths, cells merged across and down), written and read back with the same merges, header and widths on both
rows, and two more documents made in Ember to `SchemaCheck`, with that table and with the lists of
`DocxNumberingSpec`: 3 of 3 and 4 of 4 parts valid. It changed test sources only; `ember-docx` has 115 tests on
each row since.
**Bundles.** The three content-profile bundles (`fullLinkJS`, as `tools/measure-editor-bundles.mjs` counts them)
against release 2.1.0 (K.7), in the gate's clone. The budget of 6.2 is 10 % for the 3.0 line.

| Profile | Bytes | gzip | Brotli |
| --- | --- | --- | --- |
| text | 2,160,274 → 2,309,014 (+6.89 %) | 303,283 → 324,453 (+6.98 %) | 214,240 → 228,567 (+6.69 %) |
| markdown | 2,779,316 → 2,930,559 (+5.44 %) | 388,191 → 410,088 (+5.64 %) | 274,437 → 288,916 (+5.28 %) |
| standard | 3,156,531 → 3,329,061 (+5.47 %) | 435,900 → 460,773 (+5.71 %) | 303,211 → 320,257 (+5.62 %) |

Against WL5 (O.6) the text and markdown profiles have the same bytes, their compressed sizes within a hundred bytes.
The standard profile, the one of the three that uses tables and lists, grew by 6,439 bytes, 1,227 with gzip: DX2's
changes in `ember-table` and `ember-list` (F-WL3-15, D-WL152). Neither `ember-docx` nor the foreign objects of
`ember-document-formats` are in any of the three bundles. The text profile has 3.1 % of the budget left.

**API: TASTy-MiMa against 2.1.0.** TASTy-MiMa 1.4.1 with tasty-query 1.10.0, from the scratch harness of K.5: each 2.1.0
artifact (the side K.5 published from the clone of `v2.1.0`) against its counterpart published from the gate's clone
at `cbac380` into the private Ivy home. Of the 28 Scala.js artifacts 12 report no problem and 16 report 223, of the
24 JVM artifacts 10 report none and 14 report 187. The 410 lines are those of WL5 (O.7), line for line: DX1 and DX2
changed no signature of 2.1.0. What TASTy-MiMa does not see was read from the diff since `0cbbbae`: no open type of
2.1.0 gained a member; the one sealed trait that came, `ForeignObjectNode`, is new with its nodes, and so are
`ember-docx` and `MetadataNode` (MIGRATION-3.0, section 6).

### Q.7 Findings

* **F-DX2-1, text in a property element.** The fuzz test put text into a `w:tcPr`; the carrier kept it, and the
  export, which writes elements alone, did not. The corpus had white space only, which the first export dropped
  from two cells' carriers. *Decides:* D-WL142.
* **F-DX2-2, a cell that ends with a table.** The schema allows it and Word does not: Word writes a paragraph after
  it and shows its mark. The export writes one, and so the model had another paragraph after one export.
  One public file had it. *Decides:* D-WL143; the import adds the paragraph.
* **F-DX2-3, a table without a grid.** Five public files have tables with no `w:tblGrid`, which `CT_Tbl`
  requires. The export gave them widths of its own, and the next import read them as `ColumnWidths`.
  *Decides:* D-WL143; the grid stays as the file had it.
* **F-DX2-4, a `w:numPr` without a level.** Word writes none for the first level. The export wrote `w:ilvl`, so
  the carriers of seven public files differed after one export, in paragraphs that name a plain instance after a
  restart. *Decides:* D-WL146; the form is the carrier's to keep.
* **F-DX2-5, alternative content among properties.** Two public files offer a level's `w:numFmt` in an
  `mc:AlternateContent`. The export kept it and sorted it behind `w:rPr`, which the schema refuses. *Decides:*
  D-WL150, for every property container.
* **F-DX2-6, an error the original hid.** One public file has its numbering part's elements out of order; the
  validator stops at each and never reaches the colours (`#000000`) and the ids (`3`) inside. The export writes
  them in the schema's order, the order errors go away and the values' errors show. No change: the values are the
  file's, and the check counts the export as having a kind of error its original had not.
* **F-DX2-7, restarted lists joined on the first edit.** The rule that joins neighbouring lists of one kind and
  format (`ListNormalization`) took the second of two lists that name one definition and start again into the
  first as soon as the second changed, and its items counted on: "1. 2. / 1. 2." became "1. 2. 3. 4.". Ember's
  own commands never left two such lists side by side, the import does wherever Word restarts a list.
  *Decides:* D-WL152.
* **F-DX2-8, the default style searched for every block.** The list pass cost 1.4 s per import of the largest
  public file (180,193 nodes). Most of it was `StyleSheet.default`, a search through the styles that
  `ParagraphStyles.of` made for every text block, in `NumberingIndex` and the resolver too. The sheet now finds
  the default of each kind once; the corpus takes less than half the time (Q.4).
* **F-DX2-9, drawing ids repeated.** Nine drawings in eight public files repeat a `wp:docPr/@id` of their part,
  which the standard wants unique in the document; a picture copied in Ember repeated its id too, and a picture
  made in Ember had none. *Decides:* D-WL156, on import and export alike, so that the model stays the same after
  one export.

### Q.8 Not done, not verified

* Floating pictures stand in the line until WL9. Text boxes, shapes, groups, canvases, charts, diagrams, equations
  and embedded objects are kept and written back, and shown as their picture or a box; the text of a text box is
  not shown (F-WL4-19).
* No page of Ember imports DOCX yet. An application's `DocxMediaStore` must give addresses its views can load: the
  in-memory store's `media/n.png` resolves against nothing in a browser.
* The hand checks of pictures in Word: a picture made in Ember, a size, text and title changed in Ember, a copied
  picture, a picture whose source changed (its SVG gone, Word showing the new PNG), a floating picture after a
  round trip, and alternative content after one.
* A `w:numPr` that names a level only takes the instance from the paragraph's style in Word; Ember keeps it and
  reports it as naming no definition (one public file).
* The hand checks in Word and LibreOffice (Q-WL5): a table Ember made, with merged cells, a header row and aligned
  columns, opens without repair and looks as in Ember; a table of the corpus after a round trip; a cell whose
  table ends it shows one paragraph mark, not two; an empty `w:tblGrid` written back where the file had none;
  a table style changed in Ember, its regions in Word's look, which also tests the five of the nine points of
  appendix H.2 that concern regions.
* The hand checks of numbering in Word: whether instances of one abstract definition share counters, and how a
  plain instance after a restart counts; a start override of a deeper level; a level override with part of a
  level; a level without `w:start`; a definition reached through `w:numStyleLink`; Ember's lists, nested,
  restarted and continued, as Word numbers them. NeatOffice's headless `soffice`, a LibreOffice derivative that
  the coordinator allowed as a partial stand-in for Ember's own exports, does not replace them; it could not be
  started in DX1, as it is a Store package, and was not tried again.

DX2 is done on `master` as far as it can be without Word, and with it the scope of 3.0. Its commits after `184fac1`
are local, not pushed; nothing of 3.0 is tagged or published. [RELEASE-3.0.0.md](RELEASE-3.0.0.md) has the release's
checklist and what the owner decides first; WL5 ships with 3.0 (Q-WL13).

## Appendix R. LibreOffice: evidence (2026-12-16)

The owner installed LibreOffice 26.8.3.1 on 2026-12-16 ("Libre office ist installiert", Q-WL5), and the checks of
P.6 and Q.8 that LibreOffice can do ran the same evening, on the coordinator's brief: headless, with a profile of
their own whose update check is off, one LibreOffice process at a time, which each run ended; no setting of the
owner's own profile was read or changed, and nothing was fetched online. LibreOffice was given only files Ember
wrote, never the public test files themselves. Word is still not on this machine. What LibreOffice shows is
LibreOffice's reading of a file; where Word may differ, this appendix says so.

### R.1 The tools

`tools/libreoffice` (its README has the commands):

* `h2_cases.py` writes the thirteen cases of H.2 that turn on a point as small DOCX files, each with the style
  sheet, table and paragraph of its fixture in `ResolutionCases.scala`, and controls beside them that show whether
  a program applies the mechanism at all: toggles between a paragraph and a character style (TOG-1), row bands
  (TBL-4), corners (TBL-7), a region that is off (TBL-9), a table style that inherits a region and formats nothing
  itself (TBL-14c), a numbered style with an indent of its own (NUM-4), the default paragraph and character style
  (DEF-3, CHR-4). TBL-5 and TBL-6 are written a second time with the regions in the reverse order, and TBL-12 once
  more for columns (TBL-12v). 22 files; `cases.json` names each probe and the values of both readings.
* `lo_check.py`, run with LibreOffice's own Python, loads each file hidden, without an interaction handler and
  without repair, so that a file LibreOffice would only open after asking to repair it fails to load; writes it as
  PDF and as DOCX, each page as PNG at 144 dpi in the page's own size; counts pages, paragraphs, tables and
  pictures with their size and alternative text; and reads a probe through LibreOffice's API (a cell's background,
  a run's weight or colour, a paragraph's space after) or from the rendered page (where the ink of a paragraph's
  first and second line begins).
* `ember-pages.mjs` shows the same files in Ember's page view in Chromium, through a new fixture of the browser
  harness, `documentEditor.mountDocx`: `ember-docx` reads the file in the browser as the Word profile with its DOCX
  addition and pages, and the editor mounts it; the harness depends on `ember-docx` for it and is never published.
  Each page is written as PNG at 144 dpi, and the probes are read from the computed page.

### R.2 Opening Ember's exports

| | Count |
| --- | --- |
| hand-check files of `WordHandcheck` (84eb581), written again at `10aea2b`, loaded without repair or error | 5 of 5 |
| ... written by LibreOffice as PDF and as DOCX; LibreOffice's DOCX read by Ember and written again (`--round-trip`), with losses | 5 of 5; 5 of 5, none |
| exports of `CorpusRun --write <folder> 20`: every 20th public file after a round trip, a new document and the fixture | 86 |
| held back: a field that could load something (`INCLUDEPICTURE`, `INCLUDETEXT` or `LINK`) | 1 |
| loaded without repair or error, written as PDF and DOCX | 85 of 85: 129 pages, 703 paragraphs, 30 tables in 14 files, 13 pictures in 7 |
| time per file in LibreOffice, load, PDF, DOCX and counts | 0.52 s in the median, 1.79 s at most |
| LibreOffice's 85 DOCX read by Ember (`CorpusRun`): the model the same after one export, the carriers from the second, export losses | 85, 85 and 85 of 85; none |
| ... parts kept without a mapping, as in the originals: alternative content, floating anchors, footnote references, maths, objects | 17, 4, 4, 3 and 2 files |

### R.3 The look, against Ember's page view

The five hand-check files, LibreOffice's pages beside Ember's in Chromium, by eye:

* `01-formatvorlagen`: the same in both. Title and subtitle, the headings, every run format as its word says,
  the character style "Markiert", the alignments, the indent of 2 cm with 1 cm more for the first line, 18 points
  before and after with double spacing, and "Hinweis" with its shading, its blue line and blue italics. Two
  differences, F-LO-1 and F-LO-2.
* `02-tabellen`: the merged cells over two columns, over two rows (light yellow, centred) and over three, the
  column alignments and widths, the repeated header row; the table style's blue header row in white bold and its
  bold first column. **The bands differ**: LibreOffice shades the first row below the header, January and March,
  as Word's own previews of its table styles show them; Ember shaded February and April. That is the case TBL-12
  of H.2 (R.4), and D-WL160 changes it: since then Ember shades January and March too, and the page is otherwise
  the same as before.
* `03-listen`: the same in both: bullets on two levels, numbers that restart and count on across a paragraph, the
  second paragraph of an item without a label, and the list on three levels. In both, "1.1.1." stands against its
  text: Ember writes Word's own values of its built-in multilevel list (left 1224, hanging 504), and in Calibri 11
  the label is about as wide as the hanging indent; that it touches its text is the font's metrics, not a mapping.
* `04-bilder`: the same in both. LibreOffice reads the pictures at 84.7 × 42.3 mm and 42.3 × 21.2 mm, in the line,
  with their alternative text; the first is centred, the second stands in a line of text, which it makes higher.
* `05-seiteneinrichtung`: LibreOffice shows an A4 page upright and then A4 across with two columns and margins of
  2 cm, with the bold, centred paragraph in the second section, as the file says. Ember's page view shows one
  section, A4 upright: the import keeps `w:sectPr` as it is and maps sections only with DX3 (3.1), as Q.8 and the
  file's own text say.

The 85 corpus exports were loaded and written, not compared by eye.

### R.4 The nine points of H.2

Each case read in LibreOffice and in Ember's page view (`mountDocx`, then the computed page), against the two
readings of H.2. Lengths are where the ink begins on the page, from the left margin, so they carry about half a
millimetre of the glyph's own side bearing.

| Point | Case | Literal | Other | LibreOffice | Ember, before → after D-WL160 |
| --- | --- | --- | --- | --- | --- |
| `Toggle` | TOG-3 | bold | not bold | not bold | not bold |
| | TOG-4 | not bold | bold | bold | bold |
| | TOG-5 | bold | not bold | not bold | not bold |
| `RegionOrder` | TBL-5, and with the regions in reverse order | row band | column band | column band, in both orders | column band |
| | TBL-6, both orders | first column | first row | first row, in both orders | first row |
| `Corners` | TBL-8 | the corner | first row | first row | first row |
| `LookDefault` | TBL-10 | odd row band | first row | first row | first row |
| `BandStart` | TBL-12 | even band | odd band | **odd band** | even band → odd band |
| | TBL-12v, columns | even band | odd band | **odd band** | even band → odd band |
| `TableInheritance` | TBL-14 | the parent's first row | the child's whole table | the child's whole table, but see TBL-14c | the parent's first row |
| `StyleNumbering` | NUM-5 | the base style's 240 twips: label at −2 mm, text at 4.2 mm | the level's 720: label at 6.4 mm, text at 12.7 mm | **label at 6.8 mm, text at 13.2 mm** | label at −1.9 mm, text at 4.3 mm → label at 6.6 mm, text at 12.9 mm |
| `MissingStyle` | PAR-9 | the document defaults' 200 twips after | the default style's 160 | 160, the default style | 160 |
| | CHR-5 | no character style | the default character style, grey | not grey, but see CHR-4 | grey |
| `FirstLine` | PAR-11 | the hanging indent stays: first line at 6.4 mm | the first line at 25.4 mm | first line at 25.5 mm | first line at 25.4 mm |

The controls hold in both: TOG-1 not bold, TBL-4 the even band, TBL-7 the
corner, TBL-9 white, NUM-4 the style's indent (text at 19.5 mm in LibreOffice and 19.3 mm in Ember), DEF-3 the
default style's 160. Two controls show what LibreOffice does not do. **TBL-14c**: LibreOffice takes nothing of a parent table style, not even a region the child
does not have, where Ember takes the parent's first row; so TBL-14 shows LibreOffice's missing inheritance, not
one of the two readings. **CHR-4**: LibreOffice applies no default character style at all, so CHR-5 decides
nothing either.

So LibreOffice takes the other reading at every point it decides. At the four where Microsoft has written down
what Word does, that is Word's (D-WL28); at `FirstLine` and `MissingStyle` it is what Ember's model decided. At
`BandStart` and `StyleNumbering`, where Ember had the literal reading because no one said anything, LibreOffice
decides for the other, and Word's own previews of its banded table styles agree for `BandStart`. **D-WL160**
takes LibreOffice's reading at both. `TableInheritance` stays literal: LibreOffice cannot decide it, and neither
can the default character style of `MissingStyle`; both wait for Word with the files of `h2_cases.py`. After
D-WL160 Ember's page view gives LibreOffice's result at every point LibreOffice decides: of the 22 files only
TBL-12, TBL-12v and NUM-5 changed, of the five hand-check files only `02-tabellen`. Ember's ink begins about
0.3 mm left of LibreOffice's in every indent case, the controls included: the glyphs' side bearing, not an
indent.

### R.5 Findings

* **F-LO-1, the page of a new document.** Ember writes no `w:sectPr` until DX3 maps sections, so its new
  documents name no page. LibreOffice then opens them on Letter, 215.9 × 279.4 mm with margins of 25.4 mm, its
  reading of Word's default; Ember's page view shows A4 with 25 mm, and Word takes the default page of its own
  template. Lines and pages break differently, the formatting is the same. *Decides:* nothing for 3.0; DX3 (3.1)
  writes the section Ember has. Fixed in DX3 (`4ba5604`, D-WL180): a new document is A4 with Normal margins in
  LibreOffice too (T.3).
* **F-LO-2, `ß` in capitals.** A run in capitals shows "GROSSBUCHSTABEN" in the browser, which writes `ß` as
  `SS` under `text-transform: uppercase`, and "GROßBUCHSTABEN" in LibreOffice, which keeps it; the text is the
  same in both. What Word shows is not known here. Open, a detail of the view.
* **F-LO-3, two points LibreOffice cannot decide.** It applies no default character style and inherits no region
  of a table style's parent (R.4). They stay open for Word.
* **F-LO-4, two defaults against LibreOffice.** `BandStart` and `StyleNumbering` (R.4). *Decides:* D-WL160.

### R.6 Not done, not verified

* Word: whether its exports open without a repair prompt in Word itself, `stylesWithEffects.xml` (P.6), the
  numbering counters across instances and the other numbering checks of Q.8, links in revisions (D-WL138), the
  turned page's margins (D-WL113), and the points of H.2 LibreOffice cannot decide (F-LO-3). The files of
  `h2_cases.py` are the ones to open there, and all nine points are worth seeing in Word once, since LibreOffice
  is not Word.
* The corpus exports were loaded and converted, not compared by eye; one was held back (R.2).
* Ember's page view was compared in Chromium only, not on JavaFX, and with the fonts of this machine.
* D-WL160 is a commit of its own, so that it can be reverted alone if Word decides otherwise.

## Appendix S. WL6: evidence

WL6 began on 2026-12-17 on the coordinator's brief to start it as this plan describes it, locally on `master`, after
the owner's "Dann mal weiter =)" (00:05 UTC), with the rules of the phases before: ordinary design questions decided
by recommendation and recorded, from D-WL161 on (section 13). It was built on `master` after `de88925`, the release
candidate of 3.0.0 on `origin/master`; [RELEASE-3.0.0.md](RELEASE-3.0.0.md) cuts `release/3.0.x` there, and
`master` is 3.1.0-SNAPSHOT. Nothing of WL6 is pushed. Its findings are numbered F-WL6-1 on.

3.1 adds to 3.0 and breaks nothing (6.2: TASTy-MiMa guards 3.x against 3.0.0). So no case class of 3.0 gains a
field and no trait an application implements an abstract member: the page's own body is `Page.geometry`
(D-WL164), a measurer mixes in `StoryMeasurer` for the stories, and the seams of the editors are concrete methods
(`DocumentPages.attachFlow`, D-WL173). [MIGRATION-3.1.md](MIGRATION-3.1.md) says what an application adds.

### S.1 The commits

| Commit | What |
| --- | --- |
| `59d5feb` | `master` is 3.1.0-SNAPSHOT; WL5's modules are available from 3.0.0 |
| `a3dd626` | RELEASE-3.0.0.md: 3.0.0 is `de88925`, released from `release/3.0.x` |
| `20c9a51` | headers and footers as stories of the sections, odd and even pages, Link to Previous, their commands, JSON and HTML; the browser projection lets an opaque element's view own its subtree (D-WL161 to D-WL163, D-WL170) |
| `d3cf44e` | `ember-note`: footnotes and endnotes, `NoteIndex`, insert, convert, go to, JSON and HTML (D-WL165) |
| `31e994c` | `ember-field`: fields, `FieldValues`, sequences, the table of contents, captions and cross-references, JSON and HTML (D-WL167 to D-WL169) |
| `a7f67da` | `ember-layout`: headers and footers move the body, footnotes at the foot of their column, endnotes, the incremental composition with stories, golden tests on both rows (D-WL164, D-WL166) |
| `9fc70e1` | `ember-fx-page`: notes, headers and footers, fields and the table of contents on JavaFX's pages and in its flow view (D-WL171 to D-WL173) |
| `018bb55` | `ember-page`: the same in the browser; `page-stories.spec.mjs` |
| `62ceb28` | `ember-page-actions`: the Header & Footer group and its tools, the References group, in both editors (D-WL174, D-WL175) |
| `987d1fc` | lines between columns on both page views (D-WL176); a stale page after a change of the page setup (F-WL6-2) |
| `95a22b6` | font probes in the browser's page view (D-WL177, F-WL5P-15) |
| `012fc03` | copies of headers and footers hidden from assistive technology on both platforms (D-WL178) |
| `f52b483` | the status line, D-WL161 to D-WL178, this appendix, MIGRATION-3.1 and the READMEs |
| this commit | the gate's results (S.4, S.7), F-WL6-3, the status line, the API check in MIGRATION-3.1 |

### S.2 New modules and suites

Two modules are new, both cross-built and without a third-party dependency: `ember-note` and `ember-field`.
`ember-layout`, `ember-page`, `ember-fx-page` and `ember-page-actions` depend on them; the editors, their views,
`ember-document-formats` and the profiles of the controls do not (5.12), and the boundary check knows both.

| Module | Suites | Tests |
| --- | --- | --- |
| `ember-section` (JS and JVM) | `HeaderFooterSpec` (13) | 13 more on each row |
| `ember-note` (JS and JVM) | `NoteSpec` (14) | 14 on each row |
| `ember-field` (JS and JVM) | `FieldSpec` (16) | 16 on each row |
| `ember-layout` (JS and JVM) | `PageStoriesSpec` (8), `StoryInputSpec` (5); `IncrementalSpec` gained 1 | 14 more on each row |
| `ember-page-actions` (JS and JVM) | `StoryActionsSpec` (8) | 8 more on each row |
| `ember-fx-page` | `FxStorySpec` (9) | 9 more |
| `ember-integration` (browser) | `page-stories.spec.mjs` (9); `page-view.spec.mjs` and `document-editor-pages.spec.mjs` gained 1 each | 11 more in each engine |

### S.3 The acceptance of WL6

| Acceptance (section 9) | Result |
| --- | --- |
| page numbers and "page X of Y" correct after edits | `page-stories.spec.mjs` "a header shows on every page with that page's number, and a new page counts": every page's header shows its own number, and after typing that adds a page every header counts it; `document-editor-pages.spec.mjs` builds "Page X of Y" with the Page Number list and reads it on every page; `FxStorySpec` the same on JavaFX. The values come from the layout (`PageFields`), not the document (D-WL167, D-WL172) |
| a note moves with its reference across pages | `page-stories.spec.mjs` and `FxStorySpec` "a footnote moves to the next page with its reference, and is numbered in order"; `PageStoriesSpec` "move on with the line of its reference where it does not fit" and its division in a column that holds nothing else (D-WL166) |
| the table of contents follows outline and layout | `page-stories.spec.mjs` and `FxStorySpec` "a table of contents lists the headings with their pages, and follows them": a heading typed, one moved to another page; `FieldSpec` lists headings and outline levels up to its levels (D-WL168) |
| editing a header on any page updates all pages | `page-stories.spec.mjs` and `FxStorySpec` "a double click on another page's header makes it live there; what is typed shows on all" (D-WL171) |

Every browser test of the page specs ends with the check that the pages equal a fresh view's, every JavaFX test with
`FxPageCheck` (O.3), the stories included.

### S.4 The gate

The gate ran at `f52b483` in a clean clone of its own (LF line endings, no build output, an empty sbt disk cache of
its own), with the repository's 6 GiB for sbt, published only into a private Ivy home in the session's scratch
folder. That home also holds 3.0.0, published from a clone at `de88925`, for TASTy-MiMa (S.7). `LOADRUN.lock` was
absent at the start; the gate held it over the browser suite and the benchmarks, on the performance cores. The test
step ran twice: in the first run one JavaFX suite reached neither sbt's count nor its JUnit report (F-WL6-3), and
`testFull` in the same clone is the gate's result.

| Step | Result |
| --- | --- |
| `compile`, `Test/compile`, `ember-fx-spike/compile`, `scalafmtCheckAll` | no error, all 91 projects, 27 minutes from the empty cache |
| `test`, run 1 | 325 suites with 4,466 tests, all passed; `FxDialogHostSpec` of `ember-fx-toolbar` printed four of its five tests and was not counted (F-WL6-3). Run alone in the clone afterwards: 5 of 5 |
| `testFull`, run 2 | 326 suites with 4,471 tests, all passed, none skipped: Scala.js 158 suites and 2,252 tests, JVM 168 and 2,219, the JavaFX suites among them |
| ... against 3.0 (Q.6) | each of the 313 suites of 3.0's gate is there: 307 with the same number of tests, 6 with one more, none with fewer. `IncrementalSpec` on both rows is WL6's; `PageComposerSpec` (F-WL5P-14) and `DocxTableSpec` (`12094fa`) on both rows came after that gate, before `de88925`. 13 suites are new (S.2), with 139 tests |
| `fullLinkJS` of the integration and the three profiles, `editorMetadata`, `publishLocal` | no error; 83 artifacts into the private Ivy home, 3.0's 79 and the two rows of `ember-note` and `ember-field`, none into `~/.ivy2` |
| the corpus round trip and the schema check, from the clone | as in Q.6: 1,647 of 1,647 the same model and carriers, no export loss, 37.2 s on eight threads; 15,062 of 15,373 parts valid and 1,366 of 1,647 files, one file with a kind of error its original had not (F-DX2-6); the new documents, with a picture, a table and lists, valid |
| the browser suite, with the CI's JSON report | 1,224 tests in 35 files in Chromium, Firefox and WebKit (416, 404 and 404): 3.0's 1,185, the two of `263c203` in each engine (the fixes after the CI run of `a8be7a0`), and WL6's 11 in each engine (S.2). 1,222 passed; the other two are the `test.fail` of WebKit on Windows (clipboard), as since 2.1.0. No flaky test, none skipped; 4.2 minutes |
| the other steps of `verify.yml` | the tests of the tools, the boundaries (91 projects without cycles or forbidden dependencies and imports), the versioned corpora (11 cases), the server import, `benchmarks/run.mjs`, `test:bench` (15), `test:bench:stress` (3: a block of 100,001 nodes moved in 110, 123 and 131 ms in the three engines), the evidence summary, the demo's GitHub Pages build with its test (16) and the demo's tests (13) |
| the benchmarks | core and history within the spread of K.8 to Q.6; the string form at 100,001 paragraphs took 249 ms in the gate (Q.6: 223 ms). An A/B on the performance cores, three rounds alternating, gave 3.0.0 (`de88925`) 244 to 246 ms and WL6 240 to 249 ms: the same, so the difference to Q.6 is the machine, not WL6 |
| TASTy-MiMa against 3.0.0 | no problem in any of the 79 artifacts (S.7) |

### S.5 What the phase built

* **The model.** Headers and footers are stories of their sections (D-WL161 to D-WL163), notes stories in the text
  (D-WL165), fields and the table of contents atoms whose values are derived (D-WL167, D-WL168); none of them stores
  a number or a page. Every command is one step of the history, and the indexes (`NoteIndex`, the sequences) equal
  their count from scratch over random edits.
* **The composer.** A tall header or footer moves the body (D-WL164); footnotes stand at the foot of their column
  and move with the line of their reference (D-WL166); the incremental composition maps a changed note block to the
  block of its reference and resumes at the first page that changed.
* **The views.** A story is mounted once and live on one page, the other pages show copies (D-WL171); page fields
  show each page's values (D-WL172); the continuous view lists the notes after the body (D-WL173); lines between
  columns (D-WL176). On JavaFX the copies are `FxContainerMirror`s in a chrome layer of the page; in the browser they
  are realized by the same views in areas of their own.
* **The shell.** Word's Header & Footer group and tools and the References group on both editors (D-WL174,
  D-WL175), with the Caption and Cross-reference dialogs; both demos and the harness hand them in.
* **Fonts.** The browser's page view sees a font that arrives after its first layout (D-WL177, F-WL5P-15).

### S.6 Findings

* **F-WL5P-15, the cause** (fixed, `95a22b6`). Firefox loads a system font the first time a text asks for it, here
  Calibri Light of the headings, and lays that text out again about 400 ms later: a probe in that font went from
  535.8 px to 529.5 px in Firefox and stayed the same in Chromium. With the body in a web font loaded before the
  view mounts, no block on the rendered first page changes height, so the view saw no drift and swept nothing, and a
  heading on a skipped page kept its measure of two lines. With Georgia served as Calibri, the page-view, input,
  keys and stories specs had 12 failures in Firefox before the probes of D-WL177 and none after.
* **F-WL6-1, the zoom tests with Georgia served as Calibri** (open). With the harness's fonts set to Georgia under
  the name Calibri, two tests of `page-print.spec.mjs` fail, with the probes and without: in Chromium "at another
  zoom" finds a list on page 10 (its line height from the harness's body) ending 4.2 px below the body at 100 %,
  8 px at 150 %, although the layout equals a fresh view's; in Firefox "typing and a tab at an edge at 150 %" finds
  two blocks measured differently. It does not happen with the fonts installed here. For WL9 or a
  later look at measuring under served fonts.
* **F-WL6-2, a stale page after a change of the page setup** (fixed, `987d1fc`). A change of a section node marked
  the page before it stale only after the growth of the parts of divided blocks, so the next page of a block
  divided there kept its old text after any change of the page setup, even one that moved no block. The marking now
  comes first.
* **F-WL6-3, a suite ran but was not counted, as F-WL4-1.** In the first test run of the gate (S.4) `FxDialogHostSpec`
  of `ember-fx-toolbar`, which runs its tests in a forked JVM, printed four of its five tests as passed, then
  nothing: no summary, no JUnit report, and sbt counted 325 suites with no failure and no error. Run alone in the
  clone it passed 5 of 5, and the second full run counted all 326. WL6 changed nothing in that module or its tests. Not
  reproduced, cause not found; the comparison of suites against the last gate is what shows it, so the gate keeps it.

### S.7 Bundles and API

**Bundles.** The three content-profile bundles (`fullLinkJS`, as `tools/measure-editor-bundles.mjs` counts them)
against release 2.1.0 (K.7), in the gate's clone. The budget of 6.2 is 10 % for the 3.x line.

| Profile | Bytes | gzip | Brotli |
| --- | --- | --- | --- |
| text | 2,160,274 → 2,319,725 (+7.38 %) | 303,283 → 325,943 (+7.47 %) | 214,240 → 229,646 (+7.19 %) |
| markdown | 2,779,316 → 2,941,303 (+5.83 %) | 388,191 → 411,423 (+5.98 %) | 274,437 → 289,984 (+5.67 %) |
| standard | 3,156,531 → 3,339,812 (+5.81 %) | 435,900 → 462,177 (+6.03 %) | 303,211 → 320,890 (+5.83 %) |

Against 3.0 (Q.6) each profile grew by about 10.7 KB, 1.3 to 1.5 KB with gzip: the seams in `ember-ui` and
`ember-browser` that every editor links, an opaque element's view that owns its subtree in the projection, the
document view and the position map (D-WL170), and the projection's refresh of an owning view. None of the page
modules is in the three bundles: `ember.note`, `ember.field`, `ember.section`, `ember-pages`,
`data-ember-header-copy`, `ember-page-probes`, `data-ember-column-line`, `content-visibility` and
`data-ember-continued` occur in none of them, while the browser harness's bundle, which links the page modules, has
each of them. So the mail profile pays nothing for WL6 (5.12). The text profile has 2.5 % of the budget left.

**API.** TASTy-MiMa 1.4.1 (with tasty-query 1.10.0) compared every 3.0.0 artifact, published from a clone at
`de88925`, with its 3.1.0-SNAPSHOT counterpart from the gate: 41 Scala.js and 38 JVM artifacts, no problem in any.
3.1 adds to 3.0 and breaks nothing ([MIGRATION-3.1.md](MIGRATION-3.1.md), section 4).

### S.8 Not done, not verified

* DX3, the DOCX mapping of sections, headers, footers, notes and fields, followed as the next stage of 3.1
  (section 9); it is done (appendix T).
* Comments in the margin (5.7.6) are WL8.
* A note in a header or footer, a note inside a note, and endnotes at the end of each section (Word's option) are
  not supported; a note stands in the body's text (D-WL165).
* Fields are computed, not typed as codes: there is no field-code view (Alt+F9) and no field dialog beyond the
  lists and dialogs of D-WL174; a raw field of an imported file shows its cached result.
* The table of contents has no update command, since it follows by itself, and no dialog for its levels and options;
  the References group inserts it with levels 1 to 3.
* No screen-reader check of the new groups, the dialogs and the pages was made (D-WL178 hides the copies).
* F-WL6-1 is open; F-WL6-3 and F-WL4-1 are not understood.

## Appendix T. DX3: evidence

DX3 began on 2026-12-17 on the coordinator's brief to start it exactly as this plan describes it, locally on
`master` after WL6, with the rules of the phases before: ordinary design questions decided by recommendation and
recorded, D-WL179 to D-WL188 (section 13). Its stages are those of section 9 and appendix G.5: (1) sections and
breaks, (2) headers and footers with their variants and the page fields in them, (3) bookmarks as the targets of
references, (4) the other fields and the table of contents, (5) footnotes and endnotes. Nothing of DX3 is pushed.
Its findings are numbered F-DX3-1 on.

### T.1 The commits

| Commit | What |
| --- | --- |
| `4ba5604` | (1) and (2): sections with their page setup and breaks, headers and footers as stories, `DocxSectionExtras` behind the new seam `SectionCarrier` of `ember-section`, a new document's page (F-LO-1; D-WL179 to D-WL181) |
| `239d07c` | (2) to (4): the fields Ember computes, references to bookmarks, raw fields, Word's table of contents, `OutlineLevel.BodyText` (D-WL183 to D-WL187) |
| `25e15c0` | (5): footnotes and endnotes (D-WL188) |
| `813080b` | what the LibreOffice round found: the body before the stories (D-WL182) and the table's own bookmarks (D-WL185); `CorpusRun --dx3`, the documents with fields and a note in `SchemaCheck` |
| `3e98fd7` | fuzz tests of sections, fields and notes, and the six causes they found (F-DX3-4) |
| this commit | D-WL179 to D-WL188, this appendix, the status line, MIGRATION-3.1 and the READMEs |

### T.2 What is mapped

| Construct | In Ember | Mapped in the public corpus |
| --- | --- | --- |
| `w:sectPr` | the head's `FirstSectionNode`, a `SectionNode` for each break, with type, page size, margins, page numbers, columns, vertical alignment and title page; the rest in `DocxSectionExtras` | 1,608 first sections; 254 breaks in 135 files |
| headers and footers | `HeaderFooterNode` stories of their sections, default, first and even | 1,446 in 399 files |
| fields | `FieldNode`: computed kinds, cross-references and raw fields with their result | 631 in 220 files |
| `TOC` | `TocNode` | 19 in 17 files |
| footnotes and endnotes | `NoteNode` with its story | 133 in 50 files |

The counts are what the gate's corpus run mapped (T.4). The originals have more of some, counted in their XML for
comparison: 1,220 fields in 300 files in the parts of the body, headers, footers and notes, 43 `TOC` fields in 39
files and 144 note references in the bodies of 54. What Ember does not map of them stays as Word wrote it: a field
for the reasons of D-WL183, a table of contents for those of D-WL186, and a note reference with a mark of its own
(`w:customMarkFollows`), in a header or a note, or to no note: 9 in 5 files, which the loss report names. A content control around a table of contents was left out and reported
in 12 files (14 times, D-WL186).

Bookmarks stay hidden atoms where they stand (D-WL184). A nested field, a form field, a result that is more than
text of one formatting, links as fields, indexes and embedded objects stay as Word wrote them (D-WL183), and so
do separator notes and notes nothing refers to (D-WL188). A profile without the nodes of `ember-section`,
`ember-note` and `ember-field` keeps all of it as DX1 did; a test of each kind says so.

### T.3 The acceptance of DX3

The row of WL7 in section 9 asks four things of each stage.

| Acceptance | Result |
| --- | --- |
| the corpus round trip without a difference in the Ember model | 1,647 of 1,647 public files the same model after one export and the same carriers from the second on, with the counts of T.2, in the gate (T.4); the owner's two documents the same, counted only: they have a first section each and nothing else of DX3 |
| exported files valid against the ECMA-376 schemas | 15,072 of 15,373 exported parts valid against the transitional schemas (the originals: 14,985), 1,373 of 1,647 files with every checked part valid. Two files have an error their original had not, the two of the kinds seen before: F-DX2-6, and F-DX3-1, the original's own fault in another place. The documents made in Ember with sections, with fields and a table of contents, and with a note are valid in every part (6, 3 and 4 parts); the owner's two in 20 of 20 parts |
| opened by Word and LibreOffice without repair (manual) | LibreOffice: 541 files went to LibreOffice 26.8.3 at `3e98fd7`: the four documents made in Ember with sections, fields, a table of contents and a note, and the export of each of the 537 corpus files with a section break, a header or footer, a field or a note; 35 more were held back for an external target or a field that loads one (`tools/libreoffice`). 540 open without repair and are written as PDF and DOCX, 1,275 pages, 22 files with pages of more than one size; the one that does not is F-DX3-2. The four made documents open on A4, the second section of the one with sections turned, as in Ember (F-LO-1). Ember reads LibreOffice's 540 DOCX back with the same model after one export and the same carriers from the second, 540 of 540, mapping 238 section breaks, 1,978 header and footer stories, 493 fields, 24 tables of contents and 134 notes in them. Word is not available here (T.7) |
| every unmapped construct preserved or in the loss report; limits and fuzz tests green | what DX3 does not map stays where it stands (T.2); a repeated reference to a header or footer is reported (D-WL181), a content control around a table of contents too (D-WL186). The header, footer and note parts are parsed under the limits of DX1, as the main part is. Three fuzz cases of 200 files each, on both platforms, change the parts of a document with sections, headers and footers, of one with every kind of field and a table of contents, and of one with notes, element by element; every file the import takes comes back as the same model. Before the fixes of `3e98fd7` they found six causes (F-DX3-4); after them 9,000 cases of other seeds passed once |

### T.4 The gate

The gate ran at `3e98fd7` as WL6's did (S.4): in a clean clone of its own with an empty sbt disk cache of its own,
the repository's 6 GiB for sbt, published only into the private Ivy home of S.4, which holds 3.0.0 for TASTy-MiMa.
`LOADRUN.lock` was absent at the start; the gate held it over the browser suite and the benchmarks, on the
performance cores. A first run at `813080b`, before the fuzz tests, was green in every step as well.

| Step | Result |
| --- | --- |
| `compile`, `Test/compile`, `ember-fx-spike/compile`, `scalafmtCheckAll` | no error, all 91 projects, 184 s |
| `test` | 332 suites with 4,523 tests, all passed, none skipped: Scala.js 161 suites and 2,278 tests, JVM 171 and 2,245 |
| ... against WL6 (S.4) | each of WL6's 326 suites is there: 322 with the same number of tests, 4 with more, none with fewer: `DocxFuzzSpec` 6 → 9 and `FormatSetSpec` 15 → 16 (`OutlineLevel.BodyText`) on both rows. New on both rows: `DocxSectionSpec` (8), `DocxFieldSpec` (9), `DocxNoteSpec` (5) |
| `fullLinkJS` of the integration and the three profiles, `editorMetadata`, `publishLocal` | no error; WL6's 83 artifacts into the private Ivy home, none into `~/.ivy2` |
| the corpus round trip, from the clone | 1,647 of 1,647 the same model after one export and the same carriers from the second, no export loss, 46.7 s on eight threads; mapped as T.2 says |
| the schema check, from the clone | as T.3 says |
| the browser suite, with the CI's JSON report | 1,224 tests, as in WL6: DX3 adds none, as `ember-docx` has no browser test of its own. 1,222 passed; the other two are the `test.fail` of WebKit on Windows (clipboard), as since 2.1.0. No flaky test, none skipped; 4.1 minutes |
| the other steps of `verify.yml` | the tests of the tools, the boundaries (91 projects without cycles or forbidden dependencies and imports), the versioned corpora (11 cases), the server import, `benchmarks/run.mjs`, `test:bench` (15), `test:bench:stress` (3: a block of 100,001 nodes moved in 94, 119 and 124 ms in the three engines), the evidence summary, the demo's GitHub Pages build with its test (16) and the demo's tests (13) |
| the benchmarks | core and history within the spread of K.8 to S.4; the string form at 100,001 paragraphs took 244 ms (S.4: 249 ms). DX3 changes nothing they measure |
| TASTy-MiMa against 3.0.0 | 9 problems in `ember-docx` on each platform, all of them package-private; none in the 77 other artifacts (T.6) |

### T.5 Findings

* **F-DX3-1, a section that names an element twice** (not new). `multi-column-line-separator-SAVED.docx` has two
  `w:pgSz`, `w:textDirection` and `w:docGrid` in one `w:sectPr`. The export writes the mapped page size once and
  keeps the unmapped repeats, so the schema error the original has at its second `w:pgSz` shows at its second
  `w:textDirection`: the same fault in another place, not a new kind.
* **F-DX3-2, LibreOffice and a note in a content control.** LibreOffice 26.8.3 gives no document for a file with a
  footnote reference inside a block-level content control, without an interaction handler. Hand-written files of a
  few lines show it, in the body and in a table, with a content control of nothing but an id; without the control,
  or without the reference, they load. One corpus file has it in its original, and its export keeps it
  (`tdf158349_SDTstreamStateStack.docx`). Word is not here to say whether it opens; Ember reads the file and writes
  it back as it was.
* **F-DX3-3, what LibreOffice shows of Ember's own documents.** A table of contents made in Ember shows its
  entries without page numbers: Ember writes the field dirty and without cached numbers where it has no pages to
  count, and LibreOffice does not update a field on loading (Word asks to). A footnote made in Ember reads "1Notiz"
  in LibreOffice: Word puts a space after the mark when it inserts a note, Ember writes the text the user typed.
  Neither is a fault of the file.
* **F-DX3-4, six causes the fuzz tests found** (fixed, `3e98fd7`). A new bookmark took the id of an end whose
  start the file lacks; two bookmarks under one id lost the wrong one; a table's bookmark inside a field kept the
  field as the file wrote it, and the field mapped once the bookmark was gone; a reference the file left without a
  style was given Word's style as if made in Ember; a section naming one header twice kept the second reference
  until the export dropped it; a section element Ember cannot read was overridden by Word's default. Each has a
  test of its own (D-WL180, D-WL181, D-WL184, D-WL185, D-WL188).
* **F-DX3-5, LibreOffice's image of a page** (fixed, `edc08b4`). `lo_check.py --pages` drew every page of a file
  as its last page: LibreOffice's PNG filter draws the page the view cursor is on and passes `PageRange` by, and
  counting the pages had left the cursor on the last one. It now moves the cursor to each page first. What it
  touched: the look of a page other than the last in a file of more pages, so in R.3 the first page of
  `05-seiteneinrichtung`, whose image showed the second; the probes of H.2, all single pages, give R.4's values
  again, and the page counts and sizes came from the document, not the images.
* **The LibreOffice round** found two more, fixed in `813080b` before the fuzz tests: a numbered paragraph in a
  header made the body's first list start again in a file LibreOffice wrote (D-WL182), and a table of contents
  without links gained bookmarks on the first export (D-WL185).

### T.6 Bundles and API

**Bundles.** The three content-profile bundles against release 2.1.0 (K.7), in the gate's clone:

| Profile | Bytes | gzip | Brotli |
| --- | --- | --- | --- |
| text | 2,160,274 → 2,319,725 (+7.38 %) | 303,283 → 325,942 (+7.47 %) | 214,240 → 229,729 (+7.23 %) |
| markdown | 2,779,316 → 2,941,303 (+5.83 %) | 388,191 → 411,421 (+5.98 %) | 274,437 → 289,899 (+5.63 %) |
| standard | 3,156,531 → 3,339,812 (+5.81 %) | 435,900 → 462,178 (+6.03 %) | 303,211 → 320,928 (+5.84 %) |

The bytes are WL6's to the byte (S.7); gzip and Brotli differ from it by at most 0.05 %, as the compressors' output
varies from build to build. DX3 changed `ember-docx`, `ember-section`'s seam and the outline level's JSON, and
none of them is in a content profile: the mail and text profiles pay nothing for DX3 (5.12). The text profile has
2.5 % of the budget left.

**API.** TASTy-MiMa 1.4.1 with tasty-query 1.10.0 compared every 3.0.0 artifact with its 3.1.0-SNAPSHOT
counterpart from the gate at `3e98fd7`, as in S.7: 41 Scala.js and 38 JVM artifacts. 77 have no problem. The two
rows of `ember-docx` have 9 each, the same 9: the constructors of `BodyWriter`, `ReadContext` and
`PictureWriter`, `apply`, `copy` and the constructor of the case `Inline.Foreign`, `BodyReader.blocks`,
`Blocks.build` and `Fields.hyperlinks`. Every one is a member of a type that is `private[docx]`: the reader and
writer of the body, which DX3 gave the sections, notes, fields and bookmarks they pass on. No application can name
them, as TASTy-MiMa counts package-private members too (MIGRATION-3.0, section 3; D-WL189). Of what TASTy-MiMa does
not see the diff since `964cfb8` was read: no open type of 3.0 gained an abstract member and no existing public
case class a field. New are the trait `SectionCarrier` of `ember-section`, the case `OutlineLevel.BodyText` with
the codec `FormatJsonCodecs.outlineLevels`, and in `ember-docx` the carriers `DocxSectionExtras` and
`DocxFieldCode` and an overload of `DocxExport.write` that takes the pages' `FieldContext`. 3.1 still adds to 3.0 and breaks nothing an application calls ([MIGRATION-3.1.md](MIGRATION-3.1.md),
section 4).

### T.7 Not done, not verified

* Word: whether Ember's sections, headers, fields and notes open in it without repair, and whether it updates a
  table of contents Ember wrote (Q-WL5).
* LibreOffice's PDFs of the corpus exports were counted, not compared by eye. The four documents made in Ember, and
  the hand-check files 06 to 08 of `WordHandcheck` with headers and footers, notes and a table of contents, were
  looked at page by page after F-DX3-5 was fixed, and show what they should.
* A field Ember computes shows its value from the layout on Ember's pages; the export writes the result the file
  had, or for a field made in Ember the value of the flow, and marks it dirty.
* A note in a header or footer, a note inside a note and endnotes at the end of each section stay as Word wrote
  them, as in WL6 (D-WL165).
* The owner's documents were counted only, and have nothing of DX3 but their first section: what DX3 maps was checked
  on public files alone.

## Appendix U. WL8 and DX4: evidence

WL8 and DX4 were built on 2026-12-17, locally on `master` after 3.1.0's release base `74af581`, on the coordinator's
brief to carry the plan to its end in order (WL8, DX4, then WL9 and WL10), which passed on the owner's "Dann zieh mal
bis ende durch" of that morning. `600401a` moved `master` to 3.2.0-SNAPSHOT first; 3.1.0 is to be released from
`release/3.1.x` at `74af581`. On the owner's word ("ja, pushen bis 74af581", 08:02 UTC) `master` was pushed up to
`74af581` before WL8 began, and the CI was green in every job (run 50006627461, its browser job run again once after an
HTTP 429 of a download), the Word page deployed. Ordinary design questions were decided by recommendation and recorded:
D-WL190 to D-WL202 for WL8, D-WL203 to D-WL214 for DX4 (section 13). Nothing of WL8 and DX4 is pushed. Findings are
numbered F-WL8-1 and F-DX4-1 on.

### U.1 The commits

| Commit | What |
| --- | --- |
| `600401a` | `master` to 3.2.0-SNAPSHOT; 3.1.0 is `74af581` |
| `1fa44b2` | the seams: `CommandInterceptor` around the handlers of every command (C-WL17), mark and property codecs with a context (nested JSON) |
| `6084190` | `ember-review`: the model of changes and comments, tracked editing through the interceptor, the safety net, accept and reject, comments, navigation, JSON, HTML through `HtmlRefinement` (C-WL18); the twin tests |
| `4e476fe` | F-WL8-1: undo never ended where a restored paragraph kept an empty run |
| `d2b5048` | `CommandInterceptor.handOn`, the tracked paste (D-WL199), F-WL8-2, the tests of comments and formats, paste in the property test |
| `1221055` | the displays, the overview and the decorations of the review, headless; `FxDocumentView.hideRuns`; margin painters on both platforms; `ember-review-actions` |
| `7e3c889` | the review in both editors (C-WL19): `ember-browser-review`, `ember-fx-review`, the demos, the browser and JavaFX tests, the READMEs |
| `d2d3363` | D-WL190 to D-WL202 and C-WL17 to C-WL19 in this plan |
| `4e6bf8e` | DX4: comments and tracked changes in `ember-docx`, import and export (D-WL203, D-WL205, D-WL207 to D-WL212) |
| `41a2a2d` | DX4's round of robustness: the fuzz test of the review and what it found, a table of contents with tracked changes (D-WL204, D-WL206, D-WL213), the review in `CorpusRun`, `SchemaCheck`, `lo_check.py` and `WordHandcheck` |
| `a4e4612` | F-WL8-3: sbt gets 8 GiB of heap |
| `bf87934` | F-DX4-6: a moved paragraph mark is reported (D-WL214) |
| `28bc6fc` | F-WL8-4: the status bar's test reads the caret where the view puts it |
| this commit | D-WL203 to D-WL214, this appendix, the status line, RELEASE-3.2.0, MIGRATION-3.2 and the READMEs |

### U.2 What WL8 built

* **`ember-review`** (both platforms): a change is `Change(id, author, at)`, its pieces share the id (D-WL192). Text
  carries the marks `Inserted` and `Deleted` (a move is both under one name), a change of formatting the mark
  `Reformatted` with what it replaced; a paragraph mark carries `ParagraphInserted`, `ParagraphDeleted` and
  `FormatChanged`, a row `RowInserted` and `RowDeleted`. Comments are threads in the head (`CommentsNode`,
  `CommentThreadNode`, `CommentNode`, a comment's text a story of its own) whose ranges are the mark `CommentRefs`.
  Tracking is on while `TrackChangesNode` stands in the head, so switching it is a step of the history. The
  review's interceptor (D-WL190, D-WL193) turns typing, Enter, Backspace, Delete, deleting a selection, pasting
  (D-WL199) and table rows into their tracked form and records what other commands insert and reformat by the
  original view before and after them; what it cannot record is refused under the strict policy, the default, or
  made and reported under the lenient one (D-WL198). The safety net refuses a user's commit that changes the
  original view without a record (D-WL196). Accept and reject work on every change, one change or a range
  (D-WL195); a thread whose last anchor goes is dropped with the edit (D-WL194). Ember JSON, HTML (`<ins>`,
  `<del>`) and the clipboard carry all of it.
* **The views** (D-WL200 to D-WL202): Word's four displays (All Markup, Simple Markup, No Markup, Original) as a view
  option of each editor; the authors' colours, the ranges of open threads and change bars from the decoration
  layer, with margin painters on both platforms; the Review group (`ember-review-actions`) and the reviewing pane,
  drawn by `ember-browser-review` and `ember-fx-review`. Both demos open the Word editor with the review.
* **The seams**, all additive (6.1): C-WL17 (`EditorSession.intercept`, `Transaction.around`, `handOn`), C-WL18
  (`HtmlRefinement`), C-WL19 (`DocumentViewAddition`, `FxDocumentViewAddition`, `SelectionPort.present`,
  `FxDocumentView.hideRuns`, `drawMargins`).

### U.3 What DX4 maps

Where the profile has the review (`Review.addition`), `ember-docx` reads and writes:

| Construct | In Ember | Mapped in the public corpus |
| --- | --- | --- |
| `w:ins`, `w:moveTo` | the mark `Inserted`, a move’s with its name (D-WL209) | 219 runs in 40 files |
| `w:del` with `w:delText`, `w:moveFrom` | the mark `Deleted` | 223 runs in 46 files |
| `w:rPrChange` | the mark `Reformatted` with the marks the run had (D-WL210) | 294 runs in 14 files |
| `w:ins`, `w:del` of a paragraph mark | the properties `ParagraphInserted`, `ParagraphDeleted` | 95 in 21 files, 162 in 26 |
| `w:pPrChange` | the property `FormatChanged` with the format and kind the block had (D-WL210) | 136 in 11 files |
| `w:ins`, `w:del` of a row | the properties `RowInserted`, `RowDeleted` (D-WL211) | 5 in 2 files, 23 in 2 |
| `w:trackRevisions` | `TrackChangesNode` in the head (D-WL207) | 60 files |
| `comments.xml`, `commentsExtended.xml`, comment ranges and references | `CommentThreadNode`s with their `CommentNode`s; the mark `CommentRefs` (D-WL204, D-WL212) | 76 threads with 84 comments in 30 files; 295 runs with a range in 29 |

The counts are what the gate's corpus run with the review mapped (U.5). What DX4 does not map stays where it stands
or is reported: a former property Ember does not model (`w:rPrChange` 120 times in 4 files, `w:pPrChange` 11 times
in 2), a former numbering on export (`w:pPrChange/w:numPr`, 4 times in 3 files), a comment the text does not hold
(25 in 11 files), a paragraph mark's move (42 in 8 files, D-WL214). The revisions of a
table's, row's and cell's properties and of cells stay in the table's carriers (D-WL211). A profile without the
review keeps all of it as DX1 did, and the corpus run without the review is DX3's to the file (U.5).

### U.4 The acceptance of WL8 and DX4

The row of WL8 in section 9:

| Acceptance | Result |
| --- | --- |
| a tracked twin test for every editing command | `TrackedEditingSpec`, 27 tests on both rows: an editing command run with tracking on beside its twin without, the tracked document's final view equal to the twin's result and its original view equal to the start: typing (over a selection, at a block's edges), deleting (text, an author's own insertion, a paragraph mark, an empty block, a range across blocks, text already deleted), Enter, formatting of runs and of a block's kind, table rows, the commands tracking refuses or reports (D-WL193, D-WL198), the safety net, undo, switching, two authors, accepting one change and at a caret, walking the changes. Paste, a page break and a horizontal line have theirs in `ReviewFormatsSpec`, paste again in the property test |
| accepting all yields the untracked document, rejecting all the original (property test) | `ReviewPropertySpec` on both rows: 300 random sequences of up to ten edits (typing, Enter, Backspace, Delete, cutting, replacing, splitting and pasting at random places) run on four sessions; after each step the final and the original view are checked, at the end `AcceptAll` gives the untracked document, `RejectAll` the original and undoing every edit the start, node for node. Once 10,000 sequences of up to 16 steps ran green; the run found F-WL8-1 and F-WL8-2 |
| DOCX round trip of comments and revisions | DX4, below |

The row of WL7 in section 9, for DX4:

| Acceptance | Result |
| --- | --- |
| the corpus round trip without a difference in the Ember model | with the review: 1,647 of 1,647 public files the same model after one export and the same carriers from the second on; without it, 1,647 of 1,647 as in DX3. The documents made in Ember with comments and changes and the fixture of the review (`DocxReviewSpec`: insertion, deletion, a change of formatting, a paragraph mark inserted with a change of format, a move, a row inserted, a resolved thread with a reply, a point comment, a comment nothing holds) come back the same; the owner’s two documents have neither comments nor changes and come back the same with the review |
| exported files valid against the ECMA-376 schemas | with the review: 15,075 of 15,373 exported parts valid against the transitional schemas (the originals: 14,985), 1,375 of 1,647 files with every checked part valid (DX3: 15,072 and 1,373). Two files have an error their original had not, the two of DX3 (F-DX2-6, F-DX3-1). A document made in Ember with comments and changes and the fixture of the review are valid in every part (4 and 4) |
| opened by Word and LibreOffice without repair (manual) | LibreOffice 26.8.3, headless (`tools/libreoffice`): the 109 exports of the public files with comments or changes (two more held back, as they load from elsewhere), Ember's export of the review's fixture, the fixture itself and a document made in Ember, 112 files, all open without repair and are written as PDF and DOCX, 195 pages, 446 tracked changes in 77 files and 90 comments in 33. Ember reads LibreOffice's 112 DOCX back with the review with the same model and carriers. Against the 109 originals, opened the same way, 97 count the same in LibreOffice and 12 otherwise, for the causes F-DX4-6 names. The hand-check file `09-kommentare-und-aenderungen.docx` opens with 1 page, 7 changes, 3 comments, 1 of them resolved, and recording on, and its page image shows what its text says. Word is not available here (U.8) |
| every unmapped construct preserved or in the loss report; limits and fuzz tests green | U.3; the comments part and its extended part are parsed under DX1's limits. A fuzz case changes the main part, the comments, the extended comments and the settings of the fixture element by element, 300 files a run on both platforms: every file the import takes comes back as the same model. 6,300 cases of three seeds ran green after the fixes of F-DX4-3 and F-DX4-4 |

### U.5 The gate

The gate ran at `28bc6fc` as DX3's did (T.4): in a clean clone of its own with an empty sbt disk cache of its own,
published only into the private Ivy home of S.4, which holds 3.0.0 and now 3.1.0 for TASTy-MiMa (3.1.0 published
there from `74af581`). `LOADRUN.lock` was absent at the start; the gate held it over the browser suite and the
benchmarks, on the performance cores. It took four runs:

* at `41a2a2d` the test step filled sbt's heap of 6 GiB and hung (F-WL8-3); the steps after it were green;
* at `a4e4612`, with 8 GiB, every step was green;
* at `bf87934`, after D-WL214, every step was green but one JavaFX test, which lost the window's focus to another
  suite's (F-WL8-4);
* at `28bc6fc`, with that test fixed, every step was green; the table gives this run.

| Step | Result |
| --- | --- |
| `compile`, `Test/compile`, `ember-fx-spike/compile`, `scalafmtCheckAll` | no error, all 97 projects, 196 s |
| `test` | 347 suites with 4,672 tests, all passed, none skipped: Scala.js 168 suites and 2,351 tests, JVM 179 and 2,321; 196 s, no sign of a full heap |
| ... against DX3 (T.4) | each of DX3's 332 suites is there: 326 with the same number of tests, 6 with more, none with fewer: `CommandSpec` 17 → 24 on both rows (the interceptor), `DocxFuzzSpec` 9 → 10 on both rows (the review's fuzz test), `FxCoreSpec` 4 → 5 (`hideRuns`). New: `TrackedEditingSpec` (27), `CommentsSpec` (10), `ReviewFormatsSpec` (7), `ReviewViewSpec` (7), `ReviewPropertySpec` (1), `ReviewActionsSpec` (4) and `DocxReviewSpec` (9) on both rows, and `FxReviewSpec` (1) |
| `fullLinkJS` of the integration and the three profiles, `editorMetadata`, `publishLocal` | no error; 89 artifacts into the private Ivy home, none into `~/.ivy2` |
| the corpus round trip, from the clone | without the review 1,647 of 1,647 as in DX3; with it 1,647 of 1,647 the same model after one export and the same carriers from the second, no export loss but the four former numberings of U.3; mapped as U.3 says |
| the schema check, from the clone | as U.4 says |
| the browser suite, with the CI's JSON report | 1,242 tests: DX3's 1,224 and WL8's `review.spec.mjs` (6 tests in three engines). 1,240 passed; the other two are the `test.fail` of WebKit on Windows (clipboard), as since 2.1.0. No flaky test, none skipped; 4.3 minutes |
| the other steps of `verify.yml` | the tests of the tools, the boundaries (97 projects without cycles or forbidden dependencies and imports), the versioned corpora (11 cases), the server import, `benchmarks/run.mjs`, `test:bench` (15), `test:bench:stress` (3: a block of 100,001 nodes moved in 100, 113 and 123 ms in the three engines), the evidence summary, the demo's GitHub Pages build with its test (17) and the demo's tests (14) |
| the benchmarks | core and history within the spread of K.8 to T.4; the string form at 100,001 paragraphs took 238 ms (T.4: 244 ms). The interceptor costs nothing they measure where none is installed |
| TASTy-MiMa against 3.0.0 and 3.1.0 | as U.7 says |

### U.6 Findings

* **F-WL8-1, undo that never ended** (fixed, `4e476fe`). The transform that drops empty runs beside text left the
  run alone that the caret stood in. Restored by undo under another selection, the run was dropped, the undo became
  an edit, the history kept it as a new step, and undoing never ran out. A document restored whole is now left as
  it was published. The property test found it.
* **F-WL8-2, a seam only an undo closed** (fixed, `d2b5048`). A dropped empty run between two runs with the same
  marks left them apart; only an undo's normalization joined them, so undo again never ran out.
  `RichText.DropRedundantEmptyText` closes the seam, and the review closes the seams its own removals leave.
* **F-DX4-1, what the corpus with the review found first** (fixed, `4e6bf8e` and `41a2a2d`). Of 1,647 files 1,631 had
  the same model at first. Four causes: a thread the text does not hold used up a node id, so the next file's ids
  shifted (stand-in ids, D-WL203); an empty revision used up a change's name, and Word nests an insertion in a move
  in either order (names settled in document order, D-WL203); a move's range end between two table rows stood
  untagged and was lost (D-WL211); one change across a link's edge came back as two (D-WL205). After them 1,647 of
  1,647.
* **F-DX4-2, a table of contents with tracked changes** (fixed, `41a2a2d`). In a DOCX LibreOffice wrote of an Ember
  export, a table of contents inside a tracked insertion was mapped to a `TocNode` when read again, but not when read
  first. A table of contents whose blocks carry a change now stays paragraphs (D-WL213).
* **F-DX4-3, a reply's range before its comment's** (fixed, `41a2a2d`). In a changed fixture a reply's range started
  after its own end, so its range ran to the paragraph's end, and the export wrote one wide range. A thread holds
  only its first range (D-WL204).
* **F-DX4-4, what 6,000 more fuzz cases found** (fixed, `41a2a2d`). Of the cases of two more seeds, 21 of 3,000 and then
  none came back otherwise, of three causes: a marker inside a run with a change of formatting split the change into two
  pieces, which the export wrote with a revision each and the import read as two changes (D-WL206); a comment's range
  inside a comment's own text was read as a thread (D-WL212); the marker of a comment the comments part does not have,
  inside a move, came back without the move.
* **F-DX4-5, resolved comments in LibreOffice.** LibreOffice counts a comment as resolved by its own `w15:done`: the
  fixture, whose thread has `done` on its first comment only, shows one resolved comment in LibreOffice, Ember's
  export of it two, as Ember writes `done` on every comment of a resolved thread (D-WL212). Ember reads both as one
  resolved thread.
* **F-WL8-3, the gate's tests no longer fit into 6 GiB** (fixed, `a4e4612`). The gate's first run, at `41a2a2d`,
  filled sbt's heap of 6 GiB nine minutes into the test step: the reader of a forked JavaFX suite's results ran out
  of memory, two JavaFX suites waited for their FX thread in vain (`FxDocumentViewsSpec` and one more), and sbt hung
  until it was stopped. A class histogram of the full heap held the Scala.js linker's analyses and optimizer state
  of the test projects linked in the session and Zinc's name hashes, not the state of a test; WL8 added eight test
  projects. With 8 GiB, as F-WL3-14 raised it from 4 to 6, the test step took 201 s without a sign of a full heap,
  as DX3's took 205 s. A runner of GitHub's has 16 GB.
* **F-WL8-4, a caret that went with the window's focus** (fixed, `28bc6fc`, a test). The gate's third run, at
  `bf87934`, failed the status bar test of the JavaFX document editor once, where the first two had passed it: the
  drawn caret was empty. The view draws the caret only while its content has the focus, and a node loses the focus
  when its window loses the system's, as another suite's window may take it while the forked suites run side by
  side. The test asks the view's position map where the caret stands now, which does not depend on the focus.
* **F-DX4-6, what LibreOffice counts otherwise** (one cause fixed, `bf87934`). LibreOffice opened the 109 corpus
  exports with comments or changes and, for comparison, their 109 originals (U.4). 97 of them have in LibreOffice
  the same pages, paragraphs, tables, changes of each kind, comments, resolved comments and recording state as
  their originals, and all 109 the same pages, 192. The other 12, by cause:
  * In four files LibreOffice counts deletions and insertions where the original has moves: a paragraph mark's
    move was read as a plain deletion or insertion of the mark, without a word. It is now reported (D-WL214);
    the corpus has 42 such marks in 8 files, 21 moved away and 21 moved there.
  * In four files it counts fewer changes, as pieces of one change side by side are one (D-WL206).
  * In three files it counts fewer comments. Two have three comments each in paragraphs without text, which no character
    holds; Ember drops and reports them (D-WL212). In both, one of these paragraphs has a deleted mark, which
    LibreOffice counts as a deletion only once the comment is gone. The third has one of those, and one more LibreOffice
    does not show: a range that began in an empty paragraph before a table and ended after it, which Ember holds on the
    table's text and the text after it and so writes from the table's first cell to beyond the table (U.8).
  * In the same three files it counts one paragraph fewer: the table of contents, whose entries Ember makes anew
    from the headings (DX3), has one entry or one closing paragraph fewer than the one the file had.
  * In one file (Tika-792) an insertion moved away is written with the insertion outside the move, where the
    original nests it the other way round, and LibreOffice counts it as a third deletion instead of a change of
    format.

### U.7 Bundles and API

**Bundles.** The three content-profile bundles against release 2.1.0 (K.7), in the gate's clone:

| Profile | Bytes | gzip | Brotli |
| --- | --- | --- | --- |
| text | 2,160,274 → 2,328,137 (+7.77 %) | 303,283 → 327,169 (+7.88 %) | 214,240 → 230,318 (+7.50 %) |
| markdown | 2,779,316 → 2,949,905 (+6.14 %) | 388,191 → 412,618 (+6.29 %) | 274,437 → 290,624 (+5.90 %) |
| standard | 3,156,531 → 3,348,690 (+6.09 %) | 435,900 → 463,428 (+6.32 %) | 303,211 → 321,894 (+6.16 %) |

Against DX3 (T.6) the text profile has 8,412 bytes more, 1,227 of them after gzip: the seams of WL8 that every
editor carries, the interceptor around the handlers (`CommandInterceptor`, `TransformScope.changes`), the codecs
with a context, the refinements of HTML and the presenter of `SelectionPort` (5.12). No module of the review is
in a content profile: the mail and text profiles do not track changes, and the review is an addition of the Word
profile's editors. The text profile has 2.12 % of the budget of 10 % left.

**API.** TASTy-MiMa 1.4.1 with tasty-query 1.10.0 compared every 3.0.0 artifact and every 3.1.0 artifact with its
3.2.0-SNAPSHOT counterpart from the gate, as in T.6. Against 3.0.0, 41 Scala.js and 38 JVM artifacts: 77 have no
problem, the two rows of `ember-docx` the 9 of T.6, the same 9. Against 3.1.0, 43 Scala.js and 40 JVM artifacts:
81 have no problem, the two rows of `ember-docx` have 2 each, the constructors of `BodyWriter` and `ReadContext`,
which DX4 gave the review. All of them are members of types that are `private[docx]`, which no application can
name (D-WL189). Of what TASTy-MiMa does not see the diff since `74af581` was read: no open type gained an
abstract member and no existing public case class a field. New are, besides the four modules of the review, the
trait `CommandInterceptor` with `EditorSession.intercept` and `TransformScope.changes` (`ember-core`); `encodeIn`
and `decodeIn` of `MarkJsonCodec` and `PropertyJsonCodec`, with defaults that call the old members (`ember-json`);
the trait `HtmlRefinement` with `HtmlSupport.refinedBy` (`ember-html`); `SelectionPort.present` (`ember-browser`);
`drawMargins` of both decoration painters; `FxDocumentView.hideRuns` (`ember-fx`); and the traits
`DocumentViewAddition` and `FxDocumentViewAddition` with the views they attach to (`ember-document-control`,
`ember-fx-document-control`). 3.2 adds to 3.1 and breaks nothing an application calls
([MIGRATION-3.2.md](MIGRATION-3.2.md), section 4).

### U.8 Known limits, not done, not verified

* Word: whether Ember's comments and changes open in it without repair, and whether Word shows them as Ember wrote
  them (Q-WL5). The hand-check file `09-kommentare-und-aenderungen.docx` of `WordHandcheck` says in its text what a
  reader should see; LibreOffice shows it so (seven changes, three comments, one resolved, recording on).
* The views: the final view shows a paragraph whose text and mark are both deleted as an empty line; inline atoms in
  deleted text are not hidden by the final view; on JavaFX the authors' colours are on the lines under and through the
  text, not on the text; Word's balloons are not built, the reviewing pane takes their place; the pane gives times in
  UTC; the page view lays out text the display hides before the browser hides it, so a page may end early in the final
  view.
* Tracked editing: formatting a block that the final view joins with the next applies to the tracked block at the
  caret; toggling a mark over deleted text decides by the deleted text too; `<ins>` and `<del>` in pasted HTML are
  not read as changes; a table's own normalization can trip the safety net; a tracked paste into a cell, a note or
  a list item takes the usual paste and reads the change off the final view; a paste whose first block starts
  inside the second of two blocks joined by a deleted mark takes that block's format, not the final paragraph's; a
  pasted table or list that starts the final paragraph leaves an empty paragraph before it.
* DOCX: Word's durable comment ids and dates (`commentsIds`, `commentsExtensible`) are made again by Word
  (D-WL207); a thread keeps one range (D-WL204); comments in headers and footers are left out (D-WL212); a change of
  a table's, row's or cell's properties stays as Word wrote it and cannot be accepted or rejected in Ember
  (D-WL211); a paragraph mark's move is written as a deletion or insertion of the mark (D-WL214); a comment in a
  paragraph without text is dropped and reported (D-WL212); a comment whose range Ember holds from a table's text
  to text after the table is written from the table's first cell on, which LibreOffice does not show (F-DX4-6).
* The owner's two documents have no comment and no tracked change: what DX4 maps was checked on public files and on
  documents made in Ember alone.

## Appendix V. WL9: evidence

WL9 was built on 2026-12-17, locally on `master` after 3.2.0's release base `0d3a927`, on the coordinator's brief to
carry the plan to its end in order, which read the owner's "Dann zieh mal bis ende durch" of that morning as the
demand that section 9 asks before WL9 and WL10 (Q-WL9 puts nothing under "later" forward without it). `29620ba`
moved `master` to 3.3.0-SNAPSHOT first; 3.2.0 is to be released from `release/3.2.x` at `0d3a927`. On the owner's
word ("ja, pushen bis 0d3a927", 15:01 UTC) `master` was pushed up to `0d3a927` while WL9's gate ran, and the CI was
green in every job (run 50083798388), the Word page deployed. Ordinary design questions were decided by
recommendation and recorded: D-WL215 to D-WL226 (section 13). Nothing of WL9 is pushed. Findings are numbered
F-WL9-1 on.

### V.1 The commits

| Commit | What |
| --- | --- |
| `29620ba` | `master` to 3.3.0-SNAPSHOT; 3.2.0 is `0d3a927` |
| `17965a1` | line numbers in the model, the composer's pages and DOCX (D-WL215 to D-WL217) |
| `a4b93cf` | line numbers on both page views and in the Layout group |
| `6ae151a` | hyphenation of the document, in DOCX and the browser's pages (D-WL218, D-WL219) |
| `b685c86` | floating pictures in the model, the composer and DOCX (D-WL220, D-WL222, D-WL223) |
| `aa26b94` | floating pictures in the browser's page view |
| `925b165` | floating pictures in the JavaFX page view |
| `b5e7eeb` | F-WL9-1: a selected picture stays selected after an edit |
| `46aa530` | the Position and Wrap Text lists of the Layout group (D-WL224) |
| `dd5eb2e` | table rows that break across pages (D-WL221, D-WL225) |
| `c9ae075` | text boxes in the model, the composer and the browser's pages (D-WL226) |
| `2dd4c8a` | the JavaFX page column follows the floats of pictures and text boxes |
| `4c4a329` | text boxes in the JavaFX page view |
| `ca74139` | text boxes in DOCX; F-WL9-2; the hand-check file `10-objekte-und-zeilen.docx` |
| `d21dda2` | the Text Box button of the Layout group |
| `dd17a13` | the browser test of the Text Box button |
| `86f41d6` | F-WL9-3: `StoryViews` keeps the constructor of 3.1 and 3.2 (found by the gate's TASTy-MiMa) |
| `27d51ed` | `CorpusRun --wl9`: the exports of V.4's check in LibreOffice (test sources only, after the gate) |
| this commit | D-WL215 to D-WL226, section 5.7.10, this appendix, the status line, RELEASE-3.3.0, MIGRATION-3.3 and the READMEs |

### V.2 What WL9 built

5.7.10 has the design; in short, on both platforms unless a line says otherwise:

* **Line numbers**: a section's `LineNumbering` (count, first number, distance, restart by page, section or never)
  and a paragraph's `SuppressLineNumbers`; `LineNumbers.of` counts the lines of each page beside the composer; a
  layer of each page in the browser and the page's chrome on JavaFX; Word's Line Numbers list in the Layout group.
* **Hyphenation**: the document's `Hyphenation` and a paragraph's `SuppressHyphenation`; the browser's page view
  hyphenates natively in the document's language and shows the hyphen where a part ends inside a word; JavaFX has
  none (section 8); the Hyphenation list.
* **Floating pictures**: `Floating` in a picture's format; the composer's bands and `Floats.boxes`; a layer over or
  under the text on each page, the picture's place in its line empty; Word's Wrap Text and Position lists.
* **Text boxes**: `TextBoxNode` with a story of its own, placed by the composer as a floating picture is, edited on
  the pages where it stands, a framed label in the flow views; the Text Box button.
* **Rows across pages**: `RowBands` for a row that may break; the browser shows every cell in each part, JavaFX
  the parts as windows over the table.
* **DOCX**: `w:lnNumType`, `w:suppressLineNumbers`, the hyphenation of the settings and `w:suppressAutoHyphens`,
  `wp:anchor`, Word's text boxes (`wps:txbx`); Ember's own floating pictures and text boxes valid against the
  schemas.

### V.3 The acceptance of WL9

The row of WL9 in section 9 asks "per feature, with composer golden tests":

| Feature | Composer and model | Views | DOCX |
| --- | --- | --- | --- |
| Line numbers | `LineNumbersSpec` (10 on both rows): counted lines per page and column, restarts, steps, suppressed paragraphs, sections that do not number, headings and list items counted, tables and notes not; `SectionFormatsSpec`, `SectionEditingSpec` | the line-number test of `page-stories.spec.mjs` in three engines; `FxPageContainerSpec` on JavaFX; the Line Numbers list in `PageActionsSpec` | `DocxLineNumberSpec` (4 on both rows) |
| Hyphenation | none: the platform breaks lines (D-WL218) | two tests of `page-stories.spec.mjs` in three engines: the engine is told the language, a suppressed paragraph is left out, a part that ends at a soft hyphen shows it; the Hyphenation list in `PageActionsSpec` | `DocxHyphenationSpec` (4 on both rows) |
| Floating pictures | `FloatsSpec` (12 on both rows): bands, a block that moves on with its bands, places from the page, the margin, the column and the paragraph, behind and in front | `page-floats.spec.mjs` (4 tests in three engines) against a fresh view and with undo; `FxFloatSpec` (3); the Layout group's lists in `PageActionsSpec` and the editor's page spec | `DocxFloatingSpec` (6 on both rows) |
| Text boxes | `TextBoxSpec` (5 on both rows), the text box cases of `FloatsSpec` | `page-text-boxes.spec.mjs` (2 in three engines): placed, typed in, undone; `FxTextBoxSpec` (2); the Text Box button in the editor's page spec | `DocxTextBoxSpec` (6 on both rows) |
| Rows across pages | `RowBandsSpec` (5 on both rows) with a composer golden test | `page-rows.spec.mjs` (1 in three engines) and a JavaFX test, each against a fresh layout | `w:cantSplit` as in WL3 |

The corpus (V.4) and the hand-check file add what a reader of the files sees.

### V.4 The gate

The gate ran at `dd17a13` as WL8's did (U.5): in a clean clone of its own with an empty sbt disk cache of its own,
published only into a private Ivy home that holds 3.0.0, 3.1.0 and now 3.2.0 for TASTy-MiMa (3.2.0 published there
from `0d3a927`, with its version set to 3.2.0 in that clone only). `LOADRUN.lock` was absent at the start; the gate
held it over the browser suite and the benchmarks, on the performance cores. Every step passed in its first run but
TASTy-MiMa, which found one break of the API, F-WL9-3; `86f41d6` fixed it and TASTy-MiMa was run again for
`ember-page`.

| Step | Result |
| --- | --- |
| `compile`, `Test/compile`, `ember-fx-spike/compile`, `scalafmtCheckAll` | no error, all 97 projects, 193 s |
| `test` | 365 suites with 4,809 tests, all passed, none skipped: Scala.js 176 suites and 2,416 tests, JVM 189 and 2,393; 218 s |
| ... against WL8 (U.5) | each of WL8's 347 suites is there: 337 with the same number of tests, 10 with more, none with fewer: `SectionFormatsSpec` 5 → 9, `SectionEditingSpec` 25 → 28, `HeaderFooterSpec` 13 → 14 and `PageActionsSpec` 10 → 15 on both rows, `FxPageContainerSpec` 8 → 9 and `FxStorySpec` 9 → 10. New: `LineNumbersSpec` (10), `FloatsSpec` (12), `RowBandsSpec` (5), `TextBoxSpec` (5), `DocxLineNumberSpec` (4), `DocxHyphenationSpec` (4), `DocxFloatingSpec` (6) and `DocxTextBoxSpec` (6) on both rows, and `FxFloatSpec` (3) and `FxTextBoxSpec` (2) |
| `fullLinkJS` of the integration and the three profiles, `editorMetadata`, `publishLocal` | no error; 89 artifacts into the private Ivy home, none into `~/.ivy2` |
| the corpus round trip, from the clone | without the review and with it, 1,647 of 1,647 the same model after one export and the same carriers from the second; 198 text boxes in 109 files mapped; 20 floating pictures in 13 files outside the body kept in their line (`wp:anchor`, D-WL223). The owner's two documents the same, after the gate at `27d51ed`, counted only |
| the schema check, from the clone | with the review: 15,075 of 15,373 exported parts valid (the originals: 14,985), 1,375 of 1,647 files with every checked part valid, as in U.5. Two files have an error their original had not, the two of DX3 (F-DX2-6, F-DX3-1). The new document with floating pictures is valid in every part |
| the browser suite, with the CI's JSON report | 1,278 tests: WL8's 1,242 and WL9's 12 in three engines, three of `page-stories.spec.mjs` (line numbers, hyphenation), four of `page-floats.spec.mjs`, two of `page-text-boxes.spec.mjs`, one of `page-rows.spec.mjs` and two of `document-editor-pages.spec.mjs` (the Layout group's lists for a picture and its Text Box button). 1,276 passed; the other two are the `test.fail` of WebKit on Windows (clipboard), as since 2.1.0. No flaky test, none skipped; 5.0 minutes |
| the other steps of `verify.yml` | the tests of the tools, the boundaries (97 projects without cycles or forbidden dependencies and imports), the versioned corpora (11 cases), the server import, `benchmarks/run.mjs`, `test:bench` (15), `test:bench:stress` (3: a block of 100,001 nodes moved in 102, 120 and 126 ms in the three engines), the evidence summary, the demo's GitHub Pages build with its test (17) and the demo's tests (14) |
| the benchmarks | at 100,001 paragraphs an edit took 0.018 ms in the core and 0.023 ms with the history (p50), the string form 243 ms (U.5: 238 ms). Of WL9 only F-WL9-1's note of a revision runs in an editor without pages |
| TASTy-MiMa against 3.0.0, 3.1.0 and 3.2.0 | one public constructor missing, F-WL9-3, fixed in `86f41d6` and checked again at that commit; the rest in package-private types (V.6) |

**LibreOffice 26.8.3**, headless (`tools/libreoffice`), after the gate: the hand-check files of `WordHandcheck`, and
the exports `CorpusRun --wl9` writes: the 286 public files whose model has a floating picture, a text box, line
numbers or hyphenation that is on (12 more held back, as they load from elsewhere), and a document made in Ember with
all of it, 287 files. 286 open without repair and are written as PDF and DOCX; the one that does not is F-DX3-2's, a
note in a content control, which LibreOffice does not open in the original either. Ember reads LibreOffice's 286 DOCX
back, with the review and without it, with the same carriers from the second export, 284 of them with the same model
after the first. In the other two LibreOffice writes a text box with an empty VML fallback; Ember's export leaves a
fallback out that does not say what the box says (D-WL226), so the run kept with the box differs once. LibreOffice
writes 271 text boxes of Word 2010 in 118 files where Ember's exports have 254 in 114, as it writes the VML text
boxes Ember keeps whole in both forms, 406 floating drawings where they have 386, and their 10 line numberings in 9
files. It switches automatic hyphenation on in every file and writes `w:suppressAutoHyphens` into the document
defaults of a document that does not hyphenate; Ember reads that so, as the resolution of a paragraph's format starts
from the defaults. The hand-check file `10-objekte-und-zeilen.docx` opens with 2 pages, 67 paragraphs, a table and a
picture, and its page images show what its text says: line numbers that start again on each page, hyphenated lines,
the floating picture, the text box and the row across the page. LibreOffice, as Word, wraps the text beside the
picture and the box, where Ember keeps it above and below (D-WL222).

### V.5 Findings

* **F-WL9-1, a picture that lost its selection** (fixed, `b5e7eeb`). When the browser's selection port found the
  DOM already showing the selection it was to write, it skipped the write without noting the new revision; its echo
  check then took the next `selectionchange` for the user's and imported the range around a picture over the node
  selection. After the second change of a picture from the toolbar the picture was no longer selected and the
  Layout group's lists went dark. The port now notes the revision when the DOM shows its selection already.
* **F-WL9-2, pictures outside the body lost their frame** (fixed, `ca74139`). The corpus round trip found 14 files
  whose model differed after one export: a picture anchored in a header, a note or a comment came back in the line,
  as the import floats pictures in the body only and the export wrote every picture without a `Floating` as one in
  the line. The export now changes a picture's frame outside the body only when it floats (D-WL223). Before it,
  1,633 of 1,647; after it 1,646, and 1,647 once the fallback of a text box was kept only while it says the same
  (D-WL226).
* **F-WL9-3, a constructor of `StoryViews`** (fixed, `86f41d6`). TASTy-MiMa found at the gate that `StoryViews` of
  `ember-page` had lost the constructor `(FieldPages, NoteLabels)` of 3.1 and 3.2: WL9 gave it a third parameter
  with a default, `pages`, which tells the text box view whether it stands on pages, and a default makes no
  constructor of its own. Code compiled against 3.2 that makes its own views would have failed to link. The old
  constructor is there again beside the new one; at `86f41d6` TASTy-MiMa finds no problem in `ember-page` against
  3.0.0, 3.1.0 and 3.2.0.
* The LibreOffice round (V.4) found nothing to fix.

### V.6 Bundles and API

**Bundles.** The three content-profile bundles against release 2.1.0 (K.7), in the gate's clone:

| Profile | Bytes | gzip | Brotli |
| --- | --- | --- | --- |
| text | 2,160,274 → 2,328,432 (+7.78 %) | 303,283 → 327,200 (+7.89 %) | 214,240 → 230,478 (+7.58 %) |
| markdown | 2,779,316 → 2,950,200 (+6.15 %) | 388,191 → 412,664 (+6.30 %) | 274,437 → 290,664 (+5.91 %) |
| standard | 3,156,531 → 3,348,985 (+6.10 %) | 435,900 → 463,488 (+6.33 %) | 303,211 → 321,904 (+6.17 %) |

Against WL8 (U.7) each profile has 295 bytes more, 31 to 60 of them after gzip: the fix of F-WL9-1 in
`SelectionPort`, which every editor in a browser carries. Everything else of WL9 is in `ember-section`,
`ember-layout`, the page modules and `ember-docx`, none of which a content profile depends on (the boundaries). The
text profile has 2.11 % of the budget of 10 % left.

**API.** TASTy-MiMa 1.4.1 with tasty-query 1.10.0 compared every 3.0.0, 3.1.0 and 3.2.0 artifact with its
3.3.0-SNAPSHOT counterpart from the gate. Against 3.2.0, 46 Scala.js and 43 JVM artifacts, the review's modules among
them: 86 have no problem; the two rows of `ember-docx` have 6 each, the constructor, `apply` and `copy` of
`PictureRead`, the constructors of `PictureWriter` and `ReadContext` and `PictureWriter.drawing`, which WL9 changed
for floating pictures and text boxes; `ember-page` had 1, F-WL9-3. Against 3.1.0 (43 and 40 artifacts) the two rows
of `ember-docx` have 7 each, these and the constructor of `BodyWriter` of U.7, and `ember-page` the same 1; against
3.0.0 (41 and 38) `ember-docx` has 13 each, these and those of T.6, and `ember-page` none, as 3.0 had no
`StoryViews`. Every problem of `ember-docx` is in a type that is `private[docx]`, which no application can name
(D-WL189); F-WL9-3 is fixed, and at `86f41d6` `ember-page` has none against any of the three. Of what TASTy-MiMa does
not see the diff since `0d3a927` was read: no open type gained an abstract member and no existing public case class a
field. New are the types of 5.7.10 in `ember-section` (`LineNumbering`, `LineNumberRestart`, `SuppressLineNumbers`,
`Hyphenation`, `Floating` with `FloatAxis`, `FloatFrom`, `FloatAlign`, `FloatWrap` and `FloatDistances`,
`TextBoxNode`, `TextBoxInsert`), with `SectionCommands.SetHyphenation` and `InsertTextBox`, their codecs and HTML;
`LineNumbers`, `LineLabel`, `Floats`, `FloatBand`, `FloatBox`, `FloatingObject`, the trait `FloatMeasurer` and
`RowBands` (`ember-layout`); the text box view of `StoryViews` with its parameter `pages`, `PageView.textBoxPages`
and the attributes of `PageStyle` (`ember-page`); `FxFloatingPicture`, `FxTextBoxAnchor`, `FxTextBoxLabel`,
`FxTextBoxStory` and `FxPageColumn.textBoxes` (`ember-fx-page`); and the Layout group's entries of `PageActions`. 3.3
adds to 3.2 and breaks nothing an application calls ([MIGRATION-3.3.md](MIGRATION-3.3.md), section 4).

### V.7 Not done, not verified

* Word: whether Ember's line numbers, floating pictures and text boxes open in it without repair and stand where
  Ember wrote them (Q-WL5). The hand-check file `10-objekte-und-zeilen.docx` of `WordHandcheck` says in its text
  what a reader should see; LibreOffice shows it so (V.4).
* The pages of Ember and of Word differ by design where a picture or a text box wraps square, tight or through:
  Ember keeps the text above and below it (D-WL222). LibreOffice, like Word, wraps beside it.

### V.8 Known limits

* Floating objects: an anchor's place across from its character and down from its line is taken from the column
  and the block's top (D-WL222); on JavaFX a floating picture is transparent to the mouse, so it is selected through
  its stand-in in the line or the keyboard; a text box in a header or footer is not placed where it floats; new
  drawings in headers keep `docPr id=""` (the ids are made unique in the main part only, as before WL9).
* Text boxes: they do not grow with their text, and what does not fit is cut off; one whose content has notes,
  comments, other boxes, floating drawings, a section's end or tracked changes stays a foreign object in DOCX.
* Rows across pages: an inline atom in a later part of a cut row is not shown there; the borders where a row is cut
  are clipped; a cell that has nothing in a part is shown empty; a row that may not break and is taller than a page
  is clipped (D-WL225).
* Hyphenation: none on JavaFX and in the flow views; the zone, the limit of consecutive hyphens and the capitals
  are kept for the file and not shown (D-WL218).

## Appendix W. WL10: evidence

WL10 was built on 2026-12-17, locally on `master` after 3.3.0's base `78a883d`, on the owner's "Dann zieh mal bis
ende durch" and the coordinator's brief to finish the plan in order; `d831351` moved `master` to 3.4.0-SNAPSHOT
first. On the owner's word ("ja, pushen bis 78a883d", 16:35 UTC) `master` had been pushed up to `78a883d`
just before; the CI failed there in tests only (W.10, RELEASE-3.3.0). Ordinary design questions were decided by
recommendation and recorded: D-WL227 to D-WL261 and C-WL20 (sections 13 and 6.1). W.1 to W.6 hold what each
feature left as it was built. On the owner's word ("ja, pushen bis 63156c8", 22:17 UTC) `master` was pushed up to
`63156c8` after the gate, with the mail merge, the demos' sample and F-WL10-1; the rest of WL10 is local. Findings
are numbered F-WL10-1 on.

### W.1 Mail merge

`MailMergeNode` and the merge preview in `ember-field`, the module `ember-merge`, the Mailings group of
`ember-page-actions` (5.13, D-WL227 to D-WL231), `ed69322`. Checked on 2026-12-17:

* **Specs, both rows.** `MailMergeSpec` of `ember-field` (9): the recipients put into the head as one step of the
  history; a record's values in the merge fields and their names without one; every merge field named for the
  views to draw again when the record changes, and none for an edit beside them; new recipients keep the previewed
  record while it is there; ending the merge leaves the fields with their names; columns without a name or twice,
  longer records and a record that is not there refused; JSON; the preview index equal to one computed from scratch
  after random edits. `MailMergeSpec` of `ember-merge` (9): each record on pages of its own after a section break,
  with the first section's page setup, headers and page 1; a cross-reference of a record pointing into that record;
  one letter per record; a merge without records; CSV, semicolons and tabs with RFC 4180's quotes, the line of what
  cannot be read, written back as read. `MailingsActionsSpec` (7): the group in German and English, Select
  Recipients with the list typed into it, Insert Merge Field at the caret, Preview Results and the record buttons,
  Finish & Merge as one undo step, Normal Document. `DocxFieldSpec`: the recipients a loss, the fields kept.
* **Views.** `page-mailings.spec.mjs` (2) and the Mailings test of `document-editor-pages.spec.mjs` in the browser;
  `FxMailMergeSpec` (2) and the multi-line field of `FxToolbarItemsSpec` on JavaFX.

Not verified: Word's own mail merge on a file Ember wrote; Ember writes the merge fields, not the recipients
(D-WL231).

### W.2 Compare documents

`Compare.documents` in `ember-review` and the Compare group of `ember-review-actions` (5.13, D-WL232 to D-WL237),
`cd0ff59` and `835e019`. Checked on 2026-12-17:

* **Specs, both rows.** `CompareSpec` (13): two documents that read the same; a word replaced; a paragraph deleted by
  the mark before it and one inserted, each with its own properties; formatting as a format change of the same
  text; a paragraph made a heading; a table cell by cell with rows deleted and inserted as rows; a list item
  deleted and a list inserted whole; a paragraph alone before a table; a document with tracked changes refused; the
  revised document's comments kept, the original's left out; and two properties over 400 random documents with
  paragraphs, headings, formatting, tables and lists, both ways: accepting every change gives the revised document,
  rejecting every change the original, and a document compared with itself gives nothing (4,000 seeds with up to
  nine edits passed once, locally). `CompareActionsSpec` (3): the document as opened against the document as it
  is, the same version twice and a document with tracked changes refused, an application's versions and author.
* **Both demos.** `FxDemoSpec` compares the whole Word sample (sections, headers, the table of contents, notes,
  fields, comments, a text box, a picture) after a word typed at its start: one change, nothing untracked, and
  accepting it gives the edited text.

### W.3 AutoCorrect

`ember-autocorrect` (5.13, D-WL238 to D-WL241, C-WL20), `64ded2a`. Checked on 2026-12-17:

* **Specs, both rows.** `AutoCorrectSpec` (12): a word replaced as it ends, a step undo takes back alone; a capital
  carried over and Word's symbols; sentences capitalized past abbreviations, initials and numbers; quotes as the
  language writes them; dashes, fractions and English ordinals; a list from a marker and a space; links of
  Internet and e-mail addresses; a correction at Enter with the caret in the new paragraph; corrections tracked
  where changes are; nothing that is switched off; the entries as lines and back; the options dialog for every
  editor. `SubscriptionSpec`: `enqueueUpdate(meta)` (C-WL20).
* **Both demos.** `word.spec.mjs` types `udn "so" (c) dsa` into the Word page and finds `Und „so“ © das`, the
  demo's own entries, German quotes and a symbol; undo takes back the last correction alone; the options dialog shows
  the entries; in Chromium, Firefox and WebKit. `FxDemoSpec` types the same on JavaFX.

### W.4 Document protection

`ProtectionNode` and its rule in `ember-review`, `w:documentProtection` in `ember-docx`, the Protect group of
`ember-review-actions` (5.13, D-WL242 to D-WL247), `0015a11`. Checked on 2026-12-17:

* **Specs, both rows.** `ProtectionSpec` (12): SHA-1, -256, -384 and -512 give the standard's values; Word's legacy
  key the one ECMA-376 gives for its example; the hash matches the passwords of two documents Word protected
  (Apache POI's `bug56076.docx`, "Example", SHA-1, and LibreOffice's `tdf66398_permissions.docx`, "12345",
  SHA-512); a new hash with a salt of its own, read back; read only refuses every edit until it is lifted with its
  password, and undo does not lift it; an editable range is written while the rest stays locked, by the editor it
  names alone; comments the only edit outside the editable ranges; tracked changes track every edit and stay on;
  forms lock as read only; Ember JSON. `DocxProtectionSpec` (4): Word's protection, password and editable ranges
  read; the file's element written back while the protection is the same; the newer form of the hash and the
  formatting restriction; a protection made in Ember written, none where there is none. `ProtectActionsSpec` (3):
  start and stop with and without a password, closed where the editor is not available.
* **Both demos.** `word.spec.mjs` protects the Word page read only with a password (a confirmation that differs
  refused, the fields not showing what is typed), finds typing refused, refuses a wrong password and lifts the
  protection with the right one, in Chromium, Firefox and WebKit; `FxDemoSpec` finds the Restrict Editing button.

Not verified: Word opening a document Ember protected and lifting the protection with its password. The hash is
Word's by the two documents above, which Word protected.

### W.5 ODT

`ember-odt` writes and reads OpenDocument text of the Word profile (5.13, D-WL248 to D-WL256). Checked on
2026-12-17:

* **Specs, both rows, 23 green.** `OdtRoundTripSpec`: the package (the `mimetype` first and stored, the manifest),
  the elements and styles as LibreOffice names them, a sample with a heading, runs, a style of its own, a break
  inside a paragraph, nested and numbered lists, merged cells, a footnote, a link, fields with a date picture, a
  table of contents, a section across the page with a picture, a header and metadata read back as it was, the
  picture's bytes, a second round giving the same, and no loss for the sample; then the cases LibreOffice reads
  otherwise (below). `OdtImportSpec`: a file as LibreOffice writes one, its built-in styles as Word's, white space
  collapsed, tab stops relative to the indent, automatic list styles, the page style with its header, data styles,
  the losses, an encrypted file, a spreadsheet, the smallest file; headers carried over between page styles, a
  list's style from its first paragraph, a shape with text. `OdtFuzzSpec`: 400 damaged files read or refused, none
  with an exception.
* **Ember's ODT in LibreOffice 26.8, headless** (`tools/libreoffice`, only Ember's files): the sample and the ten
  hand-check documents made in Ember (`target/word-handcheck`, read with `ember-docx` and written as ODT) all open
  without repair, with the page counts of their DOCX in LibreOffice but one (`10-objekte-und-zeilen`: 3 pages
  against 2, its floating picture and text box in the line, D-WL251), the same paragraphs and tables, and their
  pictures as pictures. Pages looked at: lists (every number as the text says it should be), tables (merged cells,
  the table style's header row and first column), pictures, the landscape section with its own footer and the
  header carried over, page numbers in roman figures.
* **Back from LibreOffice.** LibreOffice's ODT of each of those files, and LibreOffice's ODT of Ember's DOCX files,
  read by Ember: the same text as the file it came from in all of them but the documented losses (a cross-reference
  read as its text, tracked deletions accepted, a text box's place); no loss at all for the files LibreOffice wrote
  from Ember's ODT.
* **Ember's page view of ODT** (`mountOdt` of the browser harness, `ember-pages.mjs`): the sample's first page as
  LibreOffice draws it, the tab stops included.

Findings, all fixed before the commit, with a spec each:

| Finding | What | Fix |
| --- | --- | --- |
| F-WL10-3 | A page break that ends a paragraph left an empty paragraph at the top of the next page | the break goes to the next paragraph (D-WL250) |
| F-WL10-4 | Reading headers back, every later section got empty first-page stories, and Word's carrying over was compared on the XML as written | what Word shows so far is tracked per story; bands compared without field values and style names (D-WL255) |
| F-WL10-5 | LibreOffice read Ember's pictures as drawings | frames on LibreOffice's `Graphics` and `Frame` styles (D-WL251) |
| F-WL10-6 | A table style's text formatting (the header row's bold white text) was lost | written as the difference on the cell's text (D-WL256) |
| F-WL10-7 | LibreOffice took the list style named `Outline` for its chapter numbering, numbered the headings and counted the list on from them | the display name `Outline list` (D-WL253) |
| F-WL10-8 | LibreOffice's default tab stops (1.25 cm) instead of Word's 12.7 mm | `style:tab-stop-distance` written; another distance reported on import (D-WL249) |
| F-WL10-9 | LibreOffice's ODT of a Word text box (a shape with text) lost its text; a list styled through its paragraphs lost its numbering definition | read as a text box; the first paragraph's list style (D-WL251, D-WL253) |

Not verified: Word itself reading Ember's ODT, other programs than LibreOffice, and the corpus (its files are not
ODT, and only Ember's own exports go to LibreOffice).

### W.6 Template gallery

`ember-templates` and `DocxTemplates` (5.13, D-WL257 to D-WL261). Checked on 2026-12-17:

* **Specs, both rows.** `TemplatesSpec`, 7 tests on the JVM and on Scala.js: every template in both languages is a
  document of the Word profile with pages and without; a template's styles replace the document's of the same id,
  add the others, keep the document's own and its body, give the template's defaults, change nothing but the sheet
  when applied again, and bring the numbering definitions the document lacks; the Templates group makes a letter
  from New from Template and undo brings the document back; the gallery shows the four templates in their
  heading's look, marks the blank one for the profile's empty document, gives the document the minutes' styles,
  and undo takes them back; an application's template comes after Ember's; every template written as DOCX, `.dotx`
  and ODT and read back with its text and its heading style, DOCX without a loss, ODT with the table style it
  writes on the cells (D-WL256). `DocxTemplatesSpec` (both rows): a template written, read as one, written back
  as one, made a document.
* **Both demos.** The Templates group in the Word page and the JavaFX Word tab: `word.spec.mjs` gives the sample the
  minutes' styles from the gallery (Arial on the title), undoes it, makes a letter from New from Template and undoes
  that, in Chromium, Firefox and WebKit; `FxDemoSpec` does the same through the JavaFX toolbar's list and dialog.
* **LibreOffice 26.8, headless**, on Ember's exports only (`TemplateHandcheck` of the JVM test sources writes them):
  the four German templates as DOCX and ODT open without repair, each on one page, with their paragraphs and
  tables; the letter, the report and the minutes looked at as Ember means them. Ember's page view draws the minutes
  as LibreOffice does.

Found and changed on the way: the minutes' heading bars got their own colour as a border, so that the text stands
inside the bar, and a header row's text is bold where the table style (Table Grid) gives it nothing.

Not verified: Word opening the templates and a `.dotx` written by Ember (no Word on this machine, Q-WL5).

### W.7 The commits

| Commit | What |
| --- | --- |
| `d831351` | `master` to 3.4.0-SNAPSHOT; 3.3.0 is `78a883d` |
| `ed69322` | mail merge: the recipients and the preview in `ember-field`, `ember-merge`, the Mailings group (D-WL227 to D-WL231) |
| `9307de8` | three faults the demos' sample showed: a date field in the body of the page views, Sunday shown as Monday, line numbers beside a floating picture in the browser |
| `a2ad21c` | the demos' Word sample shows WL6 to WL9; the Pages job's locator of the merged row |
| `e9552a1` | the page edge tests take a paragraph of the body: the 14 failures of the CI at `78a883d` |
| `63156c8` | F-WL10-1: the caret keys go on in a cell a page cuts |
| `cd0ff59` | compare two documents as tracked changes, two fixes of accept and reject |
| `835e019` | the Compare group in both demos; D-WL232 to D-WL237 |
| `64ded2a` | AutoCorrect, `EditorSession.enqueueUpdate(meta)` (C-WL20); D-WL238 to D-WL241 |
| `0015a11` | document protection; D-WL242 to D-WL247 |
| `5a0749f` | ODT, F-WL10-3 to F-WL10-9; D-WL248 to D-WL256 |
| `090b276` | the template gallery and `.dotx`; D-WL257 to D-WL261 |
| `572048d` | the format of two test programs of the JVM rows, which the gate's `scalafmtCheckAll` found |
| this commit | this appendix, the status line, RELEASE-3.4.0, MIGRATION-3.4 and the READMEs; RELEASE-3.3.0 records the CI at its base |

### W.8 The acceptance of WL10

The row of WL10 in section 9 asks "per feature". Each feature is headless first, with specs on both rows, and then
in the toolbars of both platforms with a test on each (W.1 to W.6):

| Feature | Headless, JVM and Scala.js | Browser | JavaFX | Files |
| --- | --- | --- | --- | --- |
| Mail merge | `MailMergeSpec` of `ember-field` (9) and of `ember-merge` (9), `MailingsActionsSpec` (7) | `page-mailings.spec.mjs` (2), the Mailings test of `document-editor-pages.spec.mjs` | `FxMailMergeSpec` (2), `FxToolbarItemsSpec` | `DocxFieldSpec`: the recipients a loss |
| Compare documents | `CompareSpec` (13, two of them properties over 400 random documents), `CompareActionsSpec` (3) | the dialog of the shared toolbar model, drawn as the other dialogs; no test of its own | `FxDemoSpec`: the whole Word sample compared | |
| AutoCorrect | `AutoCorrectSpec` (12), `SubscriptionSpec` | `word.spec.mjs` in three engines | `FxDemoSpec` | |
| Document protection | `ProtectionSpec` (12), `ProtectActionsSpec` (3) | `word.spec.mjs` in three engines | `FxDemoSpec` | `DocxProtectionSpec` (4); the hash of two documents Word protected |
| ODT | `OdtRoundTripSpec` (10), `OdtImportSpec` (12), `OdtFuzzSpec` (400 files) | Ember's page view of ODT (`mountOdt` of the harness, W.5) | | LibreOffice reads Ember's ODT and Ember LibreOffice's (W.5) |
| Template gallery | `TemplatesSpec` (7), `DocxTemplatesSpec` (1) | `word.spec.mjs` in three engines | `FxDemoSpec` | `.dotx`; LibreOffice reads the templates (W.6) |

### W.9 The gate

The gate ran at `090b276` as WL9's did (V.4): in a clean clone of its own with an empty sbt disk cache of its own,
published only into a private Ivy home that holds 3.0.0, 3.1.0, 3.2.0 and now 3.3.0 for TASTy-MiMa (3.3.0 published
there from `78a883d`, with its version set to 3.3.0 in that clone only: 89 artifacts). `LOADRUN.lock` was absent at
the start; the gate held it over the browser suite and the benchmarks, on the performance cores. Every step passed in
its first run but `scalafmtCheckAll`, which found two test programs of the JVM rows not formatted (`OdtHandcheck`
and `TemplateHandcheck`, which the Scala.js rows' `Test/scalafmt` does not reach); `572048d` formatted them, and at
that commit `scalafmtCheckAll` passed in the gate's clone and both compiled.

| Step | Result |
| --- | --- |
| `compile`, `Test/compile`, `ember-fx-spike/compile`, `scalafmtCheckAll` | no error in the compile steps, all 105 projects; the format of two test programs, fixed in `572048d` (above) |
| `test` | 395 suites with 5,027 tests, all passed: Scala.js 191 suites and 2,523 tests, JVM 204 and 2,504; none skipped, and the 300 pages' timing test of `FxPageTimingSpec`, which runs only with `-Dember.timing=true`, cancelled itself as at every gate; 134 s |
| ... against WL9 (V.4) | each of WL9's 365 suites is there: 358 with the same number of tests, 7 with more, none with fewer: `SubscriptionSpec` 15 → 16 and `DocxFieldSpec` 9 → 10 on both rows, `FxFloatSpec` 3 → 4, `FxPageContainerSpec` 9 → 10 and `FxStorySpec` 10 → 12. New: `MailMergeSpec` of `ember-field` (9) and of `ember-merge` (9), `MailingsActionsSpec` (7), `CompareSpec` (13), `CompareActionsSpec` (3), `AutoCorrectSpec` (12), `ProtectionSpec` (12), `DocxProtectionSpec` (4), `ProtectActionsSpec` (3), `OdtRoundTripSpec` (10), `OdtImportSpec` (12), `OdtFuzzSpec` (1), `TemplatesSpec` (7) and `DocxTemplatesSpec` (1) on both rows, `FxMailMergeSpec` (2) and `PageClockSpec` (2, Scala.js) |
| `fullLinkJS` of the integration and the three profiles, `editorMetadata`, `publishLocal` | no error; 97 artifacts into the private Ivy home, the 89 of 3.3 and `-merge`, `-autocorrect`, `-odt` and `-templates` in both rows, none into `~/.ivy2` |
| the corpus round trip, from the clone | without the review and with it, 1,647 of 1,647 the same model after one export and the same carriers from the second; with the review, 40 files' protections read as `ProtectionNode`s and written back |
| the schema check, from the clone | with the review: 15,075 of 15,373 exported parts valid, 1,375 of 1,647 files with every checked part valid, as in V.4; the two files with an error their original had not are those of DX3 (F-DX2-6, F-DX3-1) |
| the browser suite, with the CI's JSON report | 1,302 tests: WL9's 1,278 and WL10's 8 in three engines, four of `page-cut-cells.spec.mjs` (F-WL10-1), two of `page-mailings.spec.mjs`, the Mailings group in `document-editor-pages.spec.mjs` and the line numbers beside a floating picture in `page-floats.spec.mjs`. 1,300 passed; the other two are the `test.fail` of WebKit on Windows (clipboard), as since 2.1.0. No flaky test, none skipped; 4.8 minutes |
| the other steps of `verify.yml` | the tests of the tools, the boundaries (105 projects without cycles or forbidden dependencies and imports), the versioned corpora (11 cases), the server import, `benchmarks/run.mjs`, `test:bench` (15), `test:bench:stress` (3: a block of 100,001 nodes moved in 117, 141 and 148 ms in the three engines), the evidence summary, the demo's GitHub Pages build with its test (21) and the demo's tests (18) |
| the benchmarks | at 100,001 paragraphs an edit took 0.032 ms in the core and 0.024 ms with the history (p50) in the gate's run, the string form 261 ms (V.4: 0.018, 0.023 and 238 ms). WL10 changes nothing a benchmark runs but the queue of `EditorSession`, so an A/B under the lock on the performance cores followed, three rounds each of 3.3.0's base (`78a883d`) and WL10 (`090b276`), alternating: the core 0.019, 0.019, 0.019 against 0.020, 0.018, 0.019 ms, the history 0.022 to 0.023 ms on both, the string form 252, 228, 225 against 230, 227, 226 ms. The gate's figures were the machine's, not WL10's; the stress move (117 to 148 ms against 102 to 126 at V.4) ran in the same minutes
 |
| TASTy-MiMa against 3.0.0, 3.1.0, 3.2.0 and 3.3.0 | against 3.3.0 no problem in any of the 89 artifacts; against the others the problems of V.6 in the package-private types of `ember-docx`, and nothing else (W.11) |

### W.10 Findings

* **F-WL10-1, the caret keys in a cell a page cuts** (fixed, `63156c8`). Since rows break across pages (D-WL221), a
  paragraph in a cell can stand on two pages. At the end of its first part the browsers' caret keys followed the
  table, to the neighbouring cell on the same page (Chromium and WebKit even to a cell far down the table, Firefox
  to the one before), and Shift lost the selection; Word goes on in the cell's text. The CI found it at `78a883d` as
  14 failed page edge tests of Chromium on Linux, whose fonts put the first paragraph on two pages into a cell;
  `e9552a1` made those tests take a paragraph of the body, as they mean to, and `63156c8` made the page view take the
  step itself where the caret is in a cell that stands in more than one part: Right, Left, Down and Up go on in the
  cell's text, with Shift as well. JavaFX steps by the model and was right already. `page-cut-cells.spec.mjs` (4 in
  three engines, also under Liberation and DejaVu fonts) and `FxPageContainerSpec`.
* **F-WL10-2, a list part below its page's body with other fonts** (open, older than WL9). With Liberation Sans in
  place of Calibri, prose 12 after zoom 1.25 and back has a list part on page 10 that ends 4 CSS px below its page's
  body at every zoom (`page-print.spec.mjs:39`); the same at `0d3a927`, so not of WL9 or WL10. With the CI's Linux
  fonts and the Windows fonts the test passes.
* **F-WL10-3 to F-WL10-9**, LibreOffice reading Ember's ODT and Ember reading LibreOffice's, are in W.5, all fixed
  before ODT's commit.
* **The demos' sample** with WL6 to WL9 in it (`a2ad21c`) showed three faults, fixed in `9307de8` on both platforms
  where they were: a date field in the body of the page views showed "#", as their flow context had no clock; on
  Sundays a weekday field showed Monday (JavaScript and `java.time` count Sunday 0 and 7, the fields 7); and in the
  browser a paragraph beside a floating picture had one line number for all its lines, as the measurer read the
  picture's box as a line. `PageClockSpec`, `FxStorySpec`, `FxFloatSpec` and `page-floats.spec.mjs` check them.
* **The demo's Pages test at `78a883d`** found the merged row of the sample twice, as the row now breaks across
  pages; `a2ad21c` takes its first part.
* The gate found the format of two test programs (W.9), and nothing in the editor.
* **F-WL10-10 and F-WL10-11, the page tests at `63156c8` on the CI's Linux** (fixed in `812f74a`, tests only). On the
  owner's word `master` was pushed up to `63156c8` after the gate; the CI's Scala job and the Pages build were green,
  and 7 of the 1,302 browser tests failed, all of Chromium, with 5 skipped (run 50171323995).
  F-WL10-10: an edge at a run boundary was made in the prose of 6 sections only. Since `e9552a1` a cell's paragraph
  no longer counts, and under the CI's fonts Chromium had no paragraph of the body on two pages there: six tests of
  Chromium's input method found no edge and failed, the five that skip without one were skipped. Both kinds of edge
  now try the prose's sizes in turn, as an edge inside a run did; `EMBER_EDGE_SIZES` sets others, and with 12 and
  up, under Liberation and DejaVu fonts, the edge tests pass. F-WL10-11: the drag over a page edge ended in a caret.
  Playwright hands Chromium the mouse at fractions of a pixel, and a drag pressed at a fraction in text set at a
  fraction of a pixel (the page's margin of 25 mm is 94.49 px) at times only moved the caret along. It came the same
  in a copy of the page without Ember's scripts and not in a plain editable paragraph, and never at whole pixels,
  which a mouse gives: of 128 drags over every paragraph on two pages in prose of 6 to 48 sections under three sets
  of fonts, 10 ended in a caret at fractions and none at whole pixels. The page tests' drags now press and move at
  whole pixels (`whole` in `page-helpers.mjs`).

### W.11 Bundles and API

**Bundles.** The three content-profile bundles against release 2.1.0 (K.7), in the gate's clone:

| Profile | Bytes | gzip | Brotli |
| --- | --- | --- | --- |
| text | 2,160,274 → 2,328,634 (+7.79 %) | 303,283 → 327,249 (+7.90 %) | 214,240 → 230,476 (+7.58 %) |
| markdown | 2,779,316 → 2,950,440 (+6.16 %) | 388,191 → 412,703 (+6.31 %) | 274,437 → 290,762 (+5.95 %) |
| standard | 3,156,531 → 3,349,225 (+6.10 %) | 435,900 → 463,532 (+6.34 %) | 303,211 → 321,757 (+6.12 %) |

Against WL9 (V.6) the text profile has 202 bytes more (49 after gzip, 2 fewer after Brotli), the markdown and the
standard profile 240 (39 and 44 after gzip): `EditorSession.enqueueUpdate(meta)` of the core (C-WL20), the one
change of WL10 in a module a content profile has. None of the three depends on a page module or on `ember-merge`,
`ember-autocorrect`, `ember-odt` or `ember-templates` (the boundaries); AutoCorrect reaches a mail or text editor only
where the application adds it. The text profile has 2.10 % of the budget of 10 % left.

**API.** TASTy-MiMa 1.4.1 with tasty-query 1.10.0 compared every 3.0.0, 3.1.0, 3.2.0 and 3.3.0 artifact with its
3.4.0-SNAPSHOT counterpart from the gate. Against 3.3.0, 46 Scala.js and 43 JVM artifacts: no problem in any. Against
3.2.0, 3.1.0 and 3.0.0 the same problems as at WL9's gate after F-WL9-3 and no other: 6, 7 and 13 in each row of
`ember-docx`, all in types that are `private[docx]` (D-WL189). The four new modules have no counterpart. Of what
TASTy-MiMa does not see the diff since `78a883d` was read: no open type gained an abstract member and no existing
public case class a field. `FormField` of `ember-toolbar-core`, an enum, has two new cases, `Lines` and `Secret`; both
toolbars draw them, and an application that matches the fields of a `DialogForm` itself gets a warning that the match
is not exhaustive (MIGRATION-3.4, section 4). `ember-docx`'s ZIP and XML layer (`Zip`, `Xml`, `XmlTree`, `Step`,
`Text`, `DocxLoss`, `DocxDrawings`) is `private[editor]` now, for `ember-odt` (D-WL248): package-private still, and
wider, so nothing that compiled against it fails. New are the types of W.1 to W.6: `MailMergeNode`, `MergeData`,
`MergePreview`, `MergePreviewValue` and three `FieldCommands` (`ember-field`); `MailMerge`, `MergeError`,
`MergeTable`, `MergeTableError` (`ember-merge`); `MailingsActions`, `MailingsText`, `RecordStep`
(`ember-page-actions`); `Compare`, `Comparison`, `CompareError`, `ComparedDocument`, `Untracked`, `ProtectionNode`,
`EditingRestriction`, `ProtectionHash`, `ProtectionCommands`, `ProtectionRequest`, `ProtectionError`
(`ember-review`); `CompareAddition`, `CompareActions`, `DocumentVersion`, `DocumentVersions`, `ProtectAddition`,
`ProtectActions` (`ember-review-actions`); the modules `ember-autocorrect`, `ember-odt` and `ember-templates`;
`DocxTemplates` (`ember-docx`); and `EditorSession.enqueueUpdate(meta)` (`ember-core`). 3.4 adds to 3.3 and breaks
nothing an application calls ([MIGRATION-3.4.md](MIGRATION-3.4.md), section 4).

### W.12 Not done, not verified

* Word, which is not on this machine (Q-WL5): whether a document Ember protected opens protected in Word and Word
  lifts the protection with its password (the hash is Word's by two documents Word protected, W.4); whether Word
  opens Ember's templates, the `.dotx` as a template; whether Word's own Compare, mail merge and AutoCorrect give
  what Ember gives where Ember follows them. Ember's ODT in Word.
* Programs other than LibreOffice for ODT; the corpus is DOCX, and only Ember's own exports went to LibreOffice.
* The Compare group has no browser test of its own: it is a dialog of the shared toolbar model, drawn as the other
  dialogs, and `FxDemoSpec` drives it on JavaFX.

### W.13 Known limits

What each feature does not do by decision is in 5.13, after its row. Beside it:

* AutoCorrect makes no lists and links where the application says it may not (`restructure`): the demos say so
  while changes are tracked, as the review cannot record those two (D-WL240).
* Compare lists what a tracked change cannot carry (a table of contents, a section break) as untracked and keeps
  the revised side; the original's comments are left out (D-WL232, D-WL236).
* Document protection is a lock on the editor, as Word's is, not encryption (5.13); Forms locks as read only,
  as Ember has no form fields.
* ODT writes floating pictures and text boxes in the line and a table style on its cells (D-WL251, D-WL256).
* The template gallery's New from Template replaces the editor's document in the demos (an application with more
  than one editor opens another, D-WL259).
* F-WL10-2 (W.10).

## Appendix X. WL11: evidence

WL11 was built on 2026-12-18, locally on `master` after `9cda7c5`, on the owner's decision card of 2026-12-17 ("Ja, nach
dem Ribbon-Merge", Q-WL14) and his standing "Dann zieh mal bis ende durch", in the order 5.14 gives: pictures first,
then tables, then the context menus, each headless first and then on both platforms. The ribbon's branch had been
merged into `master` before (`5d1e102`); its RB5 came in at a green point of WL11 (`ca68b83`, section 12). Ordinary
design questions were decided by recommendation and recorded: D-WL262 to D-WL280 (section 13). Findings are numbered
F-WL11-1 on. Nothing of WL11 is pushed: `origin/master` is `9cda7c5`, and everything after it, the ribbon's merged commits among
them, is local.

### X.1 Pictures turned and cropped

A picture's turn and crop are format properties of the Word profile, `PictureRotation` (clockwise, in 60,000ths of a
degree, DrawingML's `rot`) and `PictureCrop` (the shares cut away on each side, in thousandths of a per cent,
DrawingML's `a:srcRect`), in `ember-document-formats` beside `Pictures`, and every `DocumentProfile` has their
extension (D-WL262). `ImageNode` keeps its fields and its JSON; a picture's box, its `width` and `height`, is what it
shows: cropped, the part that is left; turned, the box before the turn (D-WL263). The browser draws them through an
HTML refinement of the picture (a transform in shares of the box, a `clip-path`, and margins that give a picture
turned in its line the room of its turned bounds), and the HTML export writes the same; JavaFX draws them with
`FxPicture` (the image's viewport, the box turned). DOCX reads `rot` and `srcRect` into the model and writes changed
ones back, a turned picture with `wp:effectExtent` as Word does; a drawing that did not change is written as the
file had it. ODT writes the crop as `fo:clip` in lengths of the picture at 96 pixels to the inch and the turn as
`draw:transform` on a frame with a drawing's style, as LibreOffice writes a turned picture, and reads both from
Ember's files and from LibreOffice's; a crop of a picture whose bytes do not say its size is reported as a loss.
`DocumentPictureSpec`, `DocxPictureSpec` (3 new), `OdtRoundTripSpec` (2 new); `WordHandcheck` has
`11-bilder-gedreht.docx` (a crop, a turn of 30 degrees in the line, a quarter turn with a crop, a floating picture
turned by 15 degrees).

**LibreOffice** (26.8, headless, `tools/libreoffice/lo_check.py` with a profile of its own and no repair handler)
opened `11-bilder-gedreht.docx` and its ODT from `OdtHandcheck --write` without a repair, drew all four pictures
turned and cropped as Ember does (in the ODT the floating one in its line, as ODT writes floating pictures, D-WL251),
and wrote them back; Ember read LibreOffice's ODT back to the same pictures
(`OdtHandcheck --read`). The gate did it again with its clone's exports (X.9).

### X.2 The handles, headless: `ember-handles`

`ember-handles` (JVM and Scala.js) holds what a gesture does, so that both platforms only draw and point:

* `PictureFrame`: a selected picture's box, turn and crop; where its eight handles and its rotate handle stand,
  turned with it; `resized` (a corner keeps the ratio by the pointer's way along the diagonal, Shift frees it, a
  side's handle changes that side; never below 8 pixels, D-WL265), `turnedTowards` (Shift in steps of 15 degrees),
  `cropped` (a side over the picture and back to its edge, D-WL266). Each gives the new frame and how far the box's
  corner moved, so that a floating picture keeps its far side where it was.
* `FloatPlacement`: where a dropped floating picture goes (D-WL267 to D-WL269), with `Floats.anchors` of
  `ember-layout` for the paragraphs that begin on a page.
* `PictureEdits` and `TableEdits`: the gestures as edits, each one transaction and one labelled step of history
  through the picture's or the table's own commands (D-WL270, D-WL272).
* `HandleKeys`: the keys that do every gesture without a pointer (D-WL264).
* `HandleAddition` and `HandleActions`: the commands `image-crop`, `image-rotate-right`, `image-rotate-left`,
  `image-reset-size` and `table-select` as a toolbar group (D-WL271); `HandleState` says which picture is in crop
  mode and knows the pictures' own sizes for Reset Picture and Size (D-WL278).
* `ContextMenus` and `MenuEntry`: the menus of a picture and of a table as ids of the editor's items (D-WL273).
* `HandleText`: the labels and the screen reader's names in English and German, under the editor's `ActionText`.

`PictureFrameSpec` (7) and `HandleEditsSpec` (10), on both rows.

### X.3 The handles in the browser: `ember-browser-handles`

`BrowserHandles`, an addition of the document editor, draws a selected picture's frame with its eight handles and
its rotate handle, crop mode (the whole picture faint around the part shown, eight crop handles, no rotate handle),
a ghost while a floating picture is dragged, and a table's move handle (✥, above its start corner), resize handle
(its end corner), the row pointer over a row's lower edge and the "+" beside an edge between two rows or above an edge
between two columns. They stand in a fixed layer outside the editor's DOM, placed from the page's own rectangles, so
that the editable surface never holds them (D-WL274); each handle is a button with a name (`aria-label`), the frame
names the picture and the keys. A click on a picture selects it as a node, floating ones too. The context menus show
through `MenuHost`, by default a popup of the page's own (`role="menu"`, arrow keys, Escape, focus back), opened by
the right button, Shift+F10 or the Menu key (D-WL273). The harness has `/handles` and `handles.spec.mjs`: 12 tests in
three engines, at 100 % and 150 % zoom, on pages and on the continuous surface.

### X.4 The handles on JavaFX: `ember-fx-handles`

`FxHandles` is the twin over the same `ember-handles`: the frame, handles, crop mode, ghosts and table handles in the
view's overlay, in the content's coordinates, so that the zoom scales them; the overlay takes no pointer, and the
layer's event filters on the content find a handle by its geometry before the editor's input and the page view see
the press. `FxPageColumn`'s press filter (with RB5's press beside a live header, XT-RB6) is left alone (D-WL274). A
click on a picture selects it. The context menus show through `FxMenuHost`, by default JavaFX's own `ContextMenu`
with a choice as a submenu of radio items. `FxHandlesSpec`: 12 tests over the browser suite's document with a real
picture from a file, the pointer's events fired at the content, at 100 % and 150 % zoom, on pages and on the
continuous surface, and the native menu host.

**F-WL11-2** came up here: with a picture that really loads (the first version of the suite had one that never did),
7 of its tests failed, as the page view had placed the table over the picture's paragraph (X.10).

### X.5 Both demos

Both Word pages add the handles (`BrowserHandles`, `FxHandles`) before the ribbon. The sample's section of objects
gained a picture turned by 6 degrees and cropped to its middle, and a paragraph on the table's handles and the keys.
`word.spec.mjs` and `FxDemoSpec` pass with them; the demo shows the frame and the handles on the turned picture and
the table's handles (screenshots in the session, not kept).

### X.6 The ribbon

WL11 reuses the ribbon's ids (XT-RB7): the context menus run `cut`, `copy`, `paste`, `wrap-text`, `alt-text`,
`replace-picture`, `insert-row-above`, `insert-row-below`, `insert-column-left`, `insert-column-right`, `delete-row`,
`delete-column`, `delete-table`, `merge-cells`, `split-cell` and `table-properties` as the ribbon's buttons do.
WL11.1's insert and edit picture, alternative text and size fields are the ribbon's own since RB5 (`picture-file`,
`picture-url`, `replace-picture`, `alt-text`, `picture-width`, `picture-height`, D-WL275). Five commands are new:

| Id | English | German | Icon (suggested) | Place (suggested) |
| --- | --- | --- | --- | --- |
| `image-crop` | Crop | Zuschneiden | `crop` | Picture Format › Size, before the width and height |
| `image-rotate-right` | Rotate right 90° | Rechts drehen 90° | `rotate_right` | Picture Format › Arrange, a Rotate menu |
| `image-rotate-left` | Rotate left 90° | Links drehen 90° | `rotate_left` | Picture Format › Arrange, the same menu |
| `image-reset-size` | Reset picture and size | Bild und Größe zurücksetzen | `restart_alt` | Picture Format › Adjust, beside Change Picture |
| `table-select` | Select table | Tabelle auswählen | `select_all` | Table Layout › Table, a Select menu |

Until the ribbon places them they stand on its tab More ("Weitere"), one group "Picture and table", as XT-RB1 has it;
both demos' tests expect that tab (XT-RB8). `crop`, `rotate_right` and `rotate_left` are not in `ember-icons`' set
(F-WL11-4).

### X.7 The commits

| Commit | What |
| --- | --- |
| `7dc9004` | pictures turned and cropped: the model, the browser, HTML, JavaFX and DOCX (D-WL262, D-WL263) |
| `72711f3` | ODT writes and reads a turn and a crop as LibreOffice does |
| `4c13c60` | `ember-handles`, `ember-browser-handles`, `Floats.anchors`, the harness's `/handles` (D-WL264 to D-WL274) |
| `ca68b83` | the merge of the ribbon's RB5 (`1500cf8`), without a conflict |
| `d2f5aa9` | this plan: XT-RB5, D-WL56 and D-WL174 answered by the ribbon |
| `51ff88e` | `ember-fx-handles` |
| `b5af147` | the handles in both demos, a turned and cropped picture in the sample (XT-RB8) |
| `2c125e7` | F-WL11-2: the JavaFX page view measures a block again when its picture has loaded; `FxHandlesSpec` with a real picture |
| `6855a3d` | the handles on the continuous surface, tested on both platforms (D-WL277) |
| `d4ce7bb` | F-WL11-2: the page column drops its watches when it is detached; the gate ran here (X.9) |
| `aa011a9` | in the browser the right button with Shift gives the browser's own menu (D-WL273) |
| this commit | this appendix, the status line, sections 9, 12 and 13, the READMEs |

### X.8 The acceptance of WL11

The row of WL11 in section 9 asks "per item (5.14)", and 5.14's acceptance: per item specs on both rows for the
commands, Playwright tests in three engines and JavaFX suites for the mouse (press, drag and release, undo as one
step, on pages and in the flow), the DOCX round trip of what the model gains, the bundles, TASTy-MiMa.

| Item | Headless, JVM and Scala.js | Browser (three engines) | JavaFX | Files |
| --- | --- | --- | --- | --- |
| WL11.1 Pictures in the Word editor | the ribbon's (RB5, D-WL275) | the ribbon's suites | the ribbon's suites | |
| WL11.2 The picture as an object | `HandleEditsSpec` (Escape leaves, the caret after the picture) | a click selects: the frame, eight named handles and the rotate handle; on pages and in the flow | the same in `FxHandlesSpec`, and Escape leaves | |
| WL11.3 Size | `PictureFrameSpec` (ratio, sides, smallest, turned axes), `HandleEditsSpec` (one step, far side kept) | corner with and without Shift, side, undo per drag, the keys, zoom 150 %, in the flow | the same | `DocxPictureSpec`, the corpus round trip (sizes were carried before) |
| WL11.4 Floating pictures | `HandleEditsSpec` (keys, snap, new paragraph in one step, under the review) | drag to the margin snaps, undo | drag over the page, undo; not in the flow (D-WL277) | carried since WL9 (D-WL224) |
| WL11.5 Rotate and crop | `PictureFrameSpec`, `HandleEditsSpec`, `DocumentPictureSpec` | rotate handle with Shift, crop mode from the menu and by the keys | rotate handle, crop mode from the command, Reset Picture and Size, drawn turn and crop | `DocxPictureSpec`, `OdtRoundTripSpec`, LibreOffice (X.1) |
| WL11.6 Tables under the mouse | `HandleEditsSpec` (row height, resize, insert, select, move, review) | move handle selects, resize handle, row edge as one step, "+" for a row and a column, in the flow | the same | row heights carried since DX2 |
| WL11.7 Context menus | `HandleEditsSpec` (entries by id, missing ids left out, choices) | the table's menu runs its commands, Shift+F10; the picture's starts crop mode | both menus by the pointer and Shift+F10; JavaFX's own menu | |

### X.9 The gate

The gate ran at `d4ce7bb` as WL10's did (W.9): in a clean clone of its own with an empty sbt disk cache of its own,
published only into a private Ivy home that holds 3.0.0 to 3.3.0 and now 3.4.0 for TASTy-MiMa (3.4.0 published there
from `12dee94`, with its version set to 3.4.0 in that clone only: 97 artifacts). The Ribbon thread held
`LOADRUN.lock` when the gate began, so the compile and the tests ran on the efficiency cores; the gate took the lock
when it was free and held it over the browser suite and the benchmarks, on the performance cores. Every step passed
in its first run. `aa011a9` followed it (the right button with Shift in the browser, D-WL273): `handles.spec.mjs`
passed again there, 36 in three engines.

| Step | Result |
| --- | --- |
| `compile`, `Test/compile`, `ember-fx-spike/compile`, `scalafmtCheckAll` | no error, all 115 projects |
| `test` | 445 suites with 5,430 tests, all passed: Scala.js 213 suites and 2,697 tests, JVM 232 and 2,733; none skipped, and the 300 pages' timing test of `FxPageTimingSpec`, which runs only with `-Dember.timing=true`, cancelled itself as at every gate; 315 s. In the run of all of them the 7 tests of `HunspellSpellCheckerSpec` began and neither sbt nor its JUnit report counted them (444 suites, 5,423 tests, no failure); `ember-fx-spelling/testFull` in the same clone then ran both of its suites, 8 tests, all passed, with their reports, which the sums include |
| ... against WL10 (W.9) | each of WL10's 395 suites is there: 388 with the same number of tests, 7 with more, none with fewer: `DocxPictureSpec` 10 → 13 and `OdtRoundTripSpec` 10 → 12 on both rows, `FxFloatSpec` 4 → 5 (WL11), `FxDemoSpec` 2 → 5 and `ClipboardSpec` 17 → 18 of Scala.js (the ribbon's). New: WL11's `DocumentPictureSpec` (9), `PictureFrameSpec` (7) and `HandleEditsSpec` (10) on both rows and `FxHandlesSpec` (12); the ribbon's 21 suites of `ember-ribbon-core`, `ember-icons`, `ember-actions`, `ember-clipboard`, `ember-review-actions`, `ember-fx-document-control` and `ember-fx-ribbon` |
| `fullLinkJS` of the integration and the three profiles, `editorMetadata`, `publishLocal` | no error; 107 artifacts into the private Ivy home, the 97 of 3.4 and `-handles` in both rows, `-browser-handles`, `-fx-handles`, and the ribbon's `-ribbon-core` and `-icons` in both rows, `-ribbon` and `-fx-ribbon`; none into `~/.ivy2` |
| the corpus round trip, from the clone | without the review and with it, 1,647 of 1,647 the same model after one export and the same carriers from the second |
| the schema check, from the clone | with the review: 15,075 of 15,373 exported parts valid, 1,375 of 1,647 files with every checked part valid, as at W.9; the two files with an error their original had not are those of DX3 (F-DX2-6, F-DX3-1) |
| LibreOffice, from the clone | `WordHandcheck` and `OdtHandcheck --write` in the clone; `04-bilder`, `10-objekte-und-zeilen` and `11-bilder-gedreht` as DOCX and as ODT, all six loaded without a repair and drawn as X.1 says |
| the browser suite, with the CI's JSON report | 1,424 tests: WL10's 1,302, WL11's 36 (`handles.spec.mjs`, 12 in three engines) and the ribbon's 86. 1,422 passed; the other two are the `test.fail` of WebKit on Windows (clipboard), as since 2.1.0. No flaky test, none skipped; 6.5 minutes |
| the other steps of `verify.yml` | the tests of the tools, the boundaries (115 projects without cycles or forbidden dependencies and imports), the versioned corpora (11 cases), the server import, `benchmarks/run.mjs`, `test:bench` (15), `test:bench:stress` (3: a block of 100,001 nodes moved in 109, 120 and 132 ms in the three engines), the evidence summary, the demo's GitHub Pages build with its test (23) and the demo's tests (20) |
| the benchmarks | at 100,001 paragraphs an edit took 0.019 ms in the core and 0.026 ms with the history (p50), the string form 241 ms (W.9: 0.032, 0.024 and 261 ms). WL11 changes nothing a benchmark runs |
| TASTy-MiMa against 3.3.0 and 3.4.0 | in each row one problem, three times: `PictureRead` of `ember-docx`, which is `private[docx]`, gained a field (X.11); nothing else in any of the 89 artifacts of 3.3.0 and the 97 of 3.4.0 |


### X.10 Findings

* **F-WL11-1, the review records no picture size** (open). While the review records (its strict policy), a new
  size of a picture is refused with its message, and so is a crop or Reset Picture and Size where they change the
  size; a turn and a floating picture's place are recorded as formatting, and a dropped floating picture keeps its
  paragraph (D-WL269); a table's move is refused, as `ClipboardCommands.Move` is (D-WL193's list). Word records a
  picture's new size as a formatting change; the review would need a change of an atom's size to do it.
* **F-WL11-2, the JavaFX page view and a picture that loads late** (fixed, `2c125e7` and `d4ce7bb`). A picture of a
  line loads in the background and shows its alternative text until then. The page view keeps each block's measure
  until a commit names the block, so a picture that loaded after the first layout made its paragraph taller with
  nothing below it moved: the next blocks overlapped it, and a hit test there found the table under the picture.
  Older than WL11 (a picture from a file or the web in the JavaFX page view), found by its handles. `FxLoading` in
  `ember-fx` is a node that waits for what it shows and says when it is there; `FxLoadingImage` and
  `FxLoadingPicture` are ones, and the page column measures a block again when one of its waiting nodes has loaded
  (D-WL280). `FxFloatSpec` (a large picture shown small) and the page check's fresh layout with the editor's loaded
  images. The browser's page view hears a picture's new size through its `ResizeObserver` and had no such fault.
* **F-WL11-3, Firefox's measure over WebDriver BiDi** (tests only). Playwright's own box of an element on a scrolled
  page can differ from the page's `getBoundingClientRect` in Firefox driven over WebDriver BiDi
  (`EMBER_FIREFOX_CHANNEL=moz-firefox`), and the mouse goes where the page says: `handles.spec.mjs` measures with the
  page's rectangles and moves the mouse by whole pixels, as F-WL10-11 has it.
* **F-WL11-4, three icons the set lacks** (open, for the ribbon). `ember-icons` has no `crop`, `rotate_right` or
  `rotate_left`. The browser's ribbon draws a missing icon as a ligature of the icon font, which the demo loads, so the
  tab More shows them; the JavaFX ribbon draws none. The set's source package (`@material-symbols/svg-400`) is not on
  this machine; adding the three is `icons.json` and `generate.mjs` with it.
* **F-WL11-5 and F-WL11-6, the ribbon's tests on the CI's Linux** (tests only; F-WL11-5 open for the ribbon). On the
  owner's word `master` was pushed up to `4fdacd9`, the first push with the ribbon in it; the CI's Scala job and the
  Pages build were green, and 5 of the 1,424 browser tests failed, all in `ribbon.spec.mjs` (run 50218507340). The
  ribbon's test page takes the system's font, and the CI's Linux gives DejaVu Sans: with it on Windows the same
  layouts come in all three engines, so the ribbon was right and two widths held for Segoe UI only.
  F-WL11-5: no tab collapses a group from 960 px on (ribbon plan 7.5) holds under Segoe UI, where Insert keeps every
  group from 913 px on (Chromium); under DejaVu Sans it does so from 988 px, and at 960 px Symbols is collapsed. The
  test holds Insert from 1,024 px on where the platform is not Windows, and every other tab from 960 px as before
  (under DejaVu Sans Layout needs 909, Review 726, Home 711). Left to the ribbon's track: a medium layout of Symbols
  (`symbol` M / `rule` M, as Links has) would give the 960 px back under wider fonts. F-WL11-6: the alternative
  text's dialog was held under 520 px; a text of 44 columns is as wide as the font's average letter makes it, and
  under DejaVu Sans Firefox and WebKit made the dialog 562 px. The test now holds what it means in any font: the text
  is as wide as its columns ask, measured by a copy of it beside it, and the dialog is the text and its frame. It
  still fails where the sentence widens the dialog (the label's `width: 0` taken out: 550 px against 358).

### X.11 Bundles and API

**Bundles.** The three content-profile bundles against release 2.1.0 (K.7), in the gate's clone:

| Profile | Bytes | gzip | Brotli |
| --- | --- | --- | --- |
| text | 2,160,274 → 2,328,634 (+7.79 %) | 303,283 → 327,255 (+7.90 %) | 214,240 → 230,409 (+7.55 %) |
| markdown | 2,779,316 → 2,950,440 (+6.16 %) | 388,191 → 412,709 (+6.32 %) | 274,437 → 290,696 (+5.92 %) |
| standard | 3,156,531 → 3,349,225 (+6.10 %) | 435,900 → 463,540 (+6.34 %) | 303,211 → 321,790 (+6.13 %) |

Each has as many bytes as at WL10's gate (W.11); compressed they differ from it by 6 to 67 bytes. No module of WL11
(`ember-handles`, `ember-browser-handles`, `ember-fx-handles`) and none of the ribbon's is in a content profile (the
boundaries); what WL11 changed in modules the profiles have (`ember-document-formats` and `ember-html` for the turn
and the crop) is in the Word profile's parts, which the content profiles do not link. The text profile has 2.21 % of
the budget of 10 % left.

**API.** TASTy-MiMa 1.4.1 with tasty-query 1.10.0 compared every 3.3.0 and 3.4.0 artifact with its 3.5.0-SNAPSHOT
counterpart from the gate: 46 Scala.js and 43 JVM artifacts of 3.3.0, 50 and 47 of 3.4.0. In each row one problem,
three times, and no other: `PictureRead` of `ember-docx`, a `private[docx]` case class (D-WL153), gained the field
`look` (the turn and the crop the import read), so its constructor, `apply` and `copy` of the old shape are gone;
package-private, as D-WL189's were, nothing outside `ember-docx` can have used them. The new modules have no
counterpart: WL11's `ember-handles` (both rows), `ember-browser-handles` and `ember-fx-handles`, the ribbon's
`ember-ribbon-core` and `ember-icons` (both rows), `ember-ribbon` and `ember-fx-ribbon`. New of WL11 in modules that
were there: `PictureRotation`, `PictureCrop`, `PictureExtension` and `Pictures` (`ember-document-formats`),
`Floats.anchors` (`ember-layout`), `FxLoading` (`ember-fx`), which `FxLoadingImage` (`ember-fx-standard`) and the new
`FxPicture` and `FxLoadingPicture` (`ember-fx-document`) extend. WL11 adds to 3.4 and breaks nothing an application
calls.


### X.12 Not done, not verified

* Word, which is not on this machine (Q-WL5): whether Word shows Ember's turned and cropped pictures as LibreOffice
  does, and Word's own crop of a turned picture against Ember's.
* A Layout Options button beside a selected picture (5.14's WL11.4): not built, D-WL276; wrap and position are in the
  ribbon's Arrange group, wrap also in the context menu.
* A picture's size as a `Length` (5.14's WL11.3): kept in whole pixels, D-WL279.
* Touch: the handles take the mouse's events; a pen or a finger on a touch screen was not tried.
* A real right click and a real drag on JavaFX: `FxHandlesSpec` fires the events at the content, as the page suites
  of JavaFX do; the native `ContextMenu` is shown and chosen from in a test of its own.
* The Viewport decision (Q-RB5) is the owner's: the context menus wait behind `MenuHost` and `FxMenuHost` for it
  (D-WL273).

### X.13 Known limits

* A floating picture is dragged only on the pages; on the continuous surface it is resized, turned and cropped as
  one in its line (D-WL277).
* A table is moved by its handle only where it stands in the body: one in a cell, a text box, a header or a note is
  selected by it, not moved.
* Under the review: F-WL11-1.
* The context menu of a picture has no Position and no Size and Position dialog: Position is in the ribbon's Arrange
  group, the size in its Size group (D-WL276).
