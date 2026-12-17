# scala-ee-ui-ember 3.3.0: release checklist

Prepared 2026-12-17 with WL9 of the [Word-level plan](WORD-LEVEL-PLAN.md). The release is the owner's: nothing of it
is tagged, signed or published. 3.3.0 follows 3.0.0, 3.1.0 and 3.2.0 ([RELEASE-3.0.0.md](RELEASE-3.0.0.md),
[RELEASE-3.1.0.md](RELEASE-3.1.0.md), [RELEASE-3.2.0.md](RELEASE-3.2.0.md)), which are not released yet either.

## The release base

**3.3.0 is `78a883d`** (`78a883d3dee6815f5bd2a0190a19e972cbf5f8cf`, "Plan 0.23: WL9 recorded, the 3.3.0 checklist
(release base)"), the last commit of 3.3 on `master`, the one that added this checklist. `master` goes on with WL10:
it is `3.4.0-SNAPSHOT` since the commit after it, and no commit after `78a883d` is part of 3.3.0, this checklist's
own updates included. The release is made on a branch `release/3.3.x` cut at the base, which takes the
version, the signed artifacts and the tag `v3.3.0`; nothing else goes onto it but the test fixes below. A fix for
3.3 is made on `release/3.3.x` and brought to `master` as well.

The base is pushed: on the owner's word ("ja, pushen bis 78a883d") `master` went up to `78a883d` on 2026-12-17. Its
run 50103260592 passed the Scala job; the browser suite failed 14 tests and the Pages build its demo test, so the
deploy did not run. Both were the tests, not the editor, and both are fixed on `master` after the base:

* The 14 were page edge tests of Chromium on Linux (`page-keys`, `page-input`, `page-print`). They look for the
  first paragraph that stands on two pages; since WL9 a table row breaks across pages, and with the CI's fonts the
  first was one in a table cell, where the caret keys go to the neighbouring cell and not on in the cell as in Word.
  `e9552a1` makes the tests take a paragraph of the body, as they mean to; that the keys went to the neighbouring
  cell is finding F-WL10-1 of 3.4 (fixed in `63156c8`, in 3.4.0).
* The demo test found the merged row of the Word sample twice, as the row now breaks across pages: in `a2ad21c`
  the locator takes its first part (`td[colspan="3"]`, then `.first()`).

The run at `63156c8`, pushed on the owner's word after it, showed that `e9552a1` was not all: 7 page tests of
Chromium on Linux failed there, again in the tests (F-WL10-10, F-WL10-11 of the plan's appendix W), fixed in
`812f74a`. Both apply cleanly to `78a883d`.

Recommended for the release: cut `release/3.3.x` at `78a883d` as below, put the test fixes onto it as one commit
of their own before the release commit (`ember-integration/browser/test/page-helpers.mjs` and
`page-input.spec.mjs` as in `e9552a1`, then `page-helpers.mjs` and `page-keys.spec.mjs` as in `812f74a`, and
the one line of `ember-demo/test/word.spec.mjs`), push the branch, and release once its CI is green. In 3.3.0 the
caret keys in a cell a page cuts go to the neighbouring cell (F-WL10-1).

## What 3.3.0 is

Advanced layout on the pages of both platforms and in DOCX: line numbers, hyphenation in the browser, floating
pictures with Word's Wrap Text and Position, text boxes that are edited where they stand, and table rows that break
across pages between the lines of their cells, with Word's lists and buttons in the Layout group. It adds to 3.2.0
and breaks nothing an application calls ([MIGRATION-3.3.md](MIGRATION-3.3.md)).

| | 3.2.0 | 3.3.0 |
| --- | --- | --- |
| Artifacts | 89, `com.anjunar:scala-ee-ui-ember-<module>` | the same 89 |
| Packages | `ember.editor.<module>` | the same |
| API | | against 3.2.0 no problem in 87 of 89 artifacts; in both rows of `ember-docx` six members of package-private types (MIGRATION-3.3, section 4) |
| JSON | format version 2 for a document with a head | the same; the text box and the new properties are unknown to 3.2, which refuses them under `Strict` and keeps them under `Preserve` (MIGRATION-3.3, section 3) |
| Built on | Scala 3.9.0, Scala.js 1.23, Scala EE UI 1.1.0, OpenJFX 25.0.5.1, Apache Lucene 10.6.1 | the same |
| Java | 23 or later for the JavaFX modules | the same |
| Bundles | text +7.77 % (gzip +7.88 %) against 2.1.0 | text +7.78 % (gzip +7.89 %) against 2.1.0: 295 bytes more than 3.2, F-WL9-1's fix; nothing of WL9 in a content profile |

What is in it, by phase of the plan (section 5.7.10 and appendix V):

* Line numbers: a section's `LineNumbering` and a paragraph's `SuppressLineNumbers`, counted beside the composer
  (`LineNumbers`) and drawn by both page views; `w:lnNumType` and `w:suppressLineNumbers`.
* Hyphenation: the document's `Hyphenation` and a paragraph's `SuppressHyphenation`; the browser's page view
  hyphenates natively in the document's language, JavaFX does not; the four settings of `settings.xml` and
  `w:suppressAutoHyphens`.
* Floating pictures: `Floating` in a picture's format, the text kept above and below it; the composer's bands and
  `Floats.boxes`; a layer over or under the text on both platforms; `wp:anchor`.
* Text boxes: `TextBoxNode` with a story of its own, edited on the pages of both platforms; Word's `wps:txbx`.
* Rows across pages: a row that may break is cut between the bands of its cells' lines (`RowBands`).
* The Layout group: Line Numbers, Hyphenation, Text Box, Wrap Text and Position.

## Decide before the release

1. **3.0.0, 3.1.0 and 3.2.0 first.** 3.3.0 is released after them: MIGRATION-3.3 and TASTy-MiMa take 3.2.0 as the
   version they move from, and Central should not have 3.3.0 without the versions it builds on.
2. **Push and CI at the base.** As for 3.2.0, the release base should be a commit the CI ran green: push `master`
   exactly up to the base first, then later commits. The words that do it are the owner's own, "ja, pushen bis"
   and the base's hash; the CI then runs the Scala job, the browser suite, the Pages build and the deploy at it.
3. **Word.** It is still not on this machine. Besides what the checklists before list, what only Word can confirm
   for 3.3:
   * that the hand-check file `10-objekte-und-zeilen.docx` opens in Word without a repair prompt and shows what its
     text says: line numbers, hyphenation, a floating picture, a text box and a table row across a page;
   * that Word shows Ember's line numbers with the same first number (`w:start` counts from 0, plan D-WL216);
   * that a text box made in Ember, written as Word's new text box without a VML fallback, opens as one.

   Recommended, as for 3.2: do not wait for Word. LibreOffice opened the hand-check files and 286 of the 287
   exports with WL9's content without repair, the one it does not open being a file it does not open as the original
   either (F-DX3-2), and Ember read LibreOffice's 286 DOCX back with the same carriers; a difference Word shows is a
   3.3.x. In PowerShell:

   ```powershell
   sbt --client "ember-docxJVM/Test/runMain ember.editor.docx.WordHandcheck"
   ```

## Checks that are done

**The gate at `dd17a13`** (plan, appendix V.4), in a clean clone with an empty sbt cache, published into a private
Ivy home that holds 3.0.0, 3.1.0 and 3.2.0:

* `compile`, `Test/compile`, `ember-fx-spike/compile`, `scalafmtCheckAll`: no error, 97 projects.
* `test`: 365 suites with 4,809 tests, all passed, none skipped (Scala.js 2,416, JVM 2,393 with the JavaFX suites);
  every suite of WL8's gate is there with at least its tests.
* The browser suite in Chromium, Firefox and WebKit: 1,278 tests, 1,276 passed and the two expected failures of
  WebKit's clipboard on Windows, as since 2.1.0; none flaky or skipped. The tool tests, the boundaries, the
  versioned corpora, the server import, the benchmarks, the stress test, the evidence summary, the demo's Pages
  build (17) and its tests (14).
* `publishLocal`: 89 artifacts into the private Ivy home, none into `~/.ivy2`.
* TASTy-MiMa of each 3.0.0, 3.1.0 and 3.2.0 artifact against its 3.3.0-SNAPSHOT counterpart: as in the table
  above, after F-WL9-3, which this run found: `86f41d6` fixed it, and TASTy-MiMa finds no problem in `ember-page`
  at that commit.
* The bundles of the three content profiles, at most 7.89 % above 2.1.0; no content profile depends on a module of
  WL9 (the boundaries).
* DOCX: 1,647 public test files read, written and read again with the same model and carriers, with the review
  and without it, 198 text boxes in 109 files among them, and after the gate, at `27d51ed`, the owner's two
  documents the same; the exports against the
  schemas of ECMA-376, no kind of error their originals had not but the two seen before (F-DX2-6, F-DX3-1); a
  document made in Ember with floating pictures valid in every part.

The commits after `dd17a13` up to the base are `86f41d6` (F-WL9-3, one constructor of `ember-page`), `27d51ed` (a
mode of the test tool `CorpusRun`) and the documents; `ember-page` compiled and its tests passed at `86f41d6`.

**LibreOffice 26.8.3**, headless, on 2026-12-17 (appendix V.4; `tools/libreoffice`): the hand-check files, the
exports of the 286 public files with WL9's content and a document made in Ember with all of it, 287 files; 286 open
without repair and are written as PDF and DOCX, the other is F-DX3-2's. Ember reads LibreOffice's 286 DOCX back with
the same carriers, 284 with the same model after one export and the other two once LibreOffice's empty text box
fallbacks are left out (D-WL226). The hand-check file `10-objekte-und-zeilen.docx` opens with its two pages, line
numbers, hyphenation, the floating picture, the text box and the row across the page as its text says.

**Not checked:** Word (see "Decide before the release").

## The owner's steps

In order, after 3.2.0 is released. PowerShell, not Git Bash: in Git Bash sbt finds the MSYS `gpg` without the key.

1. **The release branch.** With a clean working tree and no sbt server of this folder running (`sbt --client shutdown`),
   cut `release/3.3.x` at the release base and check that it stands there. Git on this machine has
   `core.autocrlf=true` in its system configuration, and the repository is LF throughout: switching branches without
   the option writes every file it touches with CRLF.

   ```powershell
   git -c core.autocrlf=false switch -c release/3.3.x 78a883d
   ```

   ```powershell
   git log -1 --format=%H
   ```

   It prints the base's full hash. Everything from here to step 6 runs on this branch.
2. **Version.** In `build.sbt`, line 6: `version := "3.3.0-SNAPSHOT"` becomes `version := "3.3.0"`. In `README.md`
   the row "3.3.0 (in development)" loses "(in development)", and so do the rows of 3.0.0, 3.1.0 and 3.2.0 if their
   releases left them. Commit it on the branch ("Release scala-ee-ui-ember 3.3.0") with
   `git -c core.autocrlf=false commit`.
3. **Stage and sign.** Clear the staging of 3.2.0, then sign:

   ```powershell
   Remove-Item -Recurse -Force target\sona-staging
   ```

   ```powershell
   sbt --server publishSigned
   ```

   Check the staging: 89 artifact directories under `target\sona-staging\com\anjunar`, all named
   `scala-ee-ui-ember-<module>_sjs1_3` or `_3`, each with the jar, the sources jar and the javadoc jar, the POM,
   their `.asc` signatures and checksums. A POM names Scala EE UI at `1.1.0`, the POMs of `ember-page-actions` and
   `ember-fx-page` name `-image`, and no POM the unpublished test kit, demos, profiles or the integration harness.
4. **Upload.** The script zips the staging and uploads it as `com.anjunar:scala-ee-ui-ember:3.3.0`; with
   `-SkipPublishSigned` it does not sign again.

   ```powershell
   .\scripts\publish-central.ps1 -SkipPublishSigned
   ```

   Central often stays in PUBLISHING longer than the script's 15 minutes of polling: a timeout is no failure. Check
   the deployment in the Portal and never upload twice.
5. **Check from Central.** With an empty cache, in a scratch project:
   `"com.anjunar" %% "scala-ee-ui-ember-docx" % "3.3.0"` and `"com.anjunar" %% "scala-ee-ui-ember-fx-page" % "3.3.0"`
   on the JVM, `"com.anjunar" %% "scala-ee-ui-ember-page" % "3.3.0"` in a Scala.js project, resolve.
6. **Tag and push.** The tag goes on the release commit of step 2, and the branch is pushed with it, not `master`:

   ```powershell
   git tag -a v3.3.0 -m "scala-ee-ui-ember 3.3.0"
   ```

   ```powershell
   git push origin release/3.3.x v3.3.0
   ```

7. **GitHub release** `v3.3.0`, marked latest: line numbers, hyphenation, floating pictures, text boxes and rows
   across pages (link MIGRATION-3.3.md).
8. **After the release.** Back to `master` (`git -c core.autocrlf=false switch master`, after `sbt --client shutdown`),
   which stays at `3.4.0-SNAPSHOT`; the release commit is not merged into it. TASTy-MiMa keeps 3.0.0 as its baseline
   for 3.x (plan 6.2), with the latest 3.x release beside it for what the next adds.

## If something goes wrong

* A failed upload before PUBLISHED: fix, clear the staging, sign again, upload again under the same version (nothing
  was published).
* After PUBLISHED, Central cannot be undone: a fix is 3.3.1, made on `release/3.3.x` and brought to `master`.
* A fix needed before the release goes onto `release/3.3.x` as a commit of its own before the release commit, and
  onto `master`; the base then is that commit, and the checks it needs are named with it.
