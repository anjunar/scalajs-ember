# scala-ee-ui-ember 3.0.0: release checklist

Prepared 2026-12-16 with DX2 of the [Word-level plan](WORD-LEVEL-PLAN.md). The release is the owner's: nothing of it
is tagged, signed or published. The owner's steps below start with one decision.

## The release base

**3.0.0 is `de88925`** (`de889259fbbe64c6f92f1921c87abd38b3987174`, "Record the LibreOffice checks in the plan and the
release checklist"): `master` as the owner pushed it on 2026-12-16 at 22:20 UTC, with every job of the CI green (run
49919603938). The release is made on a branch `release/3.0.x` cut at that commit, which takes the version, the
signed artifacts and the tag `v3.0.0`; nothing else goes onto it. `master` goes on with WL6 for 3.1: it is
`3.1.0-SNAPSHOT` since `59d5feb`, and no commit on it after `de88925` is part of 3.0.0, this checklist's own updates
included. A fix for 3.0 is made on `release/3.0.x` and brought to `master` as well.

At `de88925` the READMEs of WL5's five modules (`ember-section`, `ember-layout`, `ember-page`, `ember-fx-page`,
`ember-page-actions`) still say "Available from 3.1.0" and name `3.1.0`, from before the owner decided that WL5 ships
with 3.0. The release commit sets them to `3.0.0` with the version (step 2); on `master` they were set in `59d5feb`.

## What 3.0.0 is

Ember at Word level: a second profile beside the content editor, with formatting and styles, lists and tables at
Word's level, decorations, find and replace and spelling, pages, and DOCX import and export, in the browser and on
JavaFX. The content editor of 2.x stays as it was, under new names.

| | 2.1.0 | 3.0.0 |
| --- | --- | --- |
| Artifacts | 52, `com.anjunar:scalajs-ember-<module>` | 79, `com.anjunar:scala-ee-ui-ember-<module>` (Q-WL12): the same 52 renamed, and 27 of new modules: both rows of `format`, `document-formats`, `docx`, `decoration`, `search`, `section`, `layout`, `page-actions`, `actions`; Scala.js only `browser-decoration`, `document`, `document-control`, `page`; JVM only `fx-decoration`, `fx-document`, `fx-document-control`, `fx-page`, `fx-spelling` |
| Packages | `ember.editor.<module>` | the same; `ember-input`'s types moved to `ember.editor.input` |
| API | | breaks against 2.1.0 as [MIGRATION-3.0.md](MIGRATION-3.0.md) lists them; TASTy-MiMa shows exactly those (plan, appendix Q.6) |
| JSON | format version 1 | reads every 2.x document; a document that uses nothing of 3.0 is written byte for byte as 2.x wrote it, one with a head as version 2 (plan 6.2) |
| Built on | Scala 3.9.0, Scala.js 1.23, Scala EE UI 1.1.0, OpenJFX 25.0.5.1 | the same; `ember-fx-spelling` also on Apache Lucene 10.6.1 |
| Java | 23 or later for the JavaFX modules | the same |
| Bundles | | the three content profiles +6.89 %, +5.44 % and +5.47 % against 2.1.0 (gzip at most +6.98 %), within the 10 % the owner allowed (plan 6.2) |

What is in it, by phase of the plan (section 9 and its appendices):

* WL1, the foundation: the head with styles, stories and `Flow`, `FormatSet`, mark descriptors, opaque elements,
  JSON and the clipboard for them; the renames (appendix K).
* WL2, formatting and styles with their resolver, both flow views, the toolbar with its dialogs, HTML with
  presentation and Word's paste, `DocumentEditor` on both platforms (appendix L).
* WL3, numbering, multilevel lists and numbered headings, merged cells, table formatting and table styles (M).
* WL4, the decoration layer, find and replace, spelling with Hunspell dictionaries on JavaFX (N).
* WL5, sections, the page composer, the page views on both platforms with zoom and print, the Layout group, the
  Page Setup dialog, a ruler and a status bar (O). The plan had named WL5 for 3.1; the owner decided that it ships
  with 3.0 (Q-WL13, below).
* DX1 and DX2, `ember-docx`: DOCX import and export on both platforms, everything Ember does not map kept where it
  stands; text, run and paragraph formatting, styles with the theme, links, document properties, tables with table
  styles, numbering and lists, pictures, and foreign objects with their pictures (P, Q).

## Decided

* **WL5 ships with 3.0** (Q-WL13 of the plan, decided 2026-12-16 at 18:43 local time on a decision card: "Ja, master
  wie er ist als 3.0"). 3.0 is `master` as it is: formatting, DOCX and the page view. 3.1 gets the rest of the page
  functions as the plan has them, WL6 with DX3; 3.2 stays WL8 with DX4.

## Settled after the push of `de88925`

* **The CI is green at the release base.** On the owner's word `master` was pushed up to `de88925` on 2026-12-16
  (`d5998b6`, the LibreOffice tools and a fixture of the browser harness; `565031b`, D-WL160; `de88925`, the plan
  and this checklist). Its run 49919603938 passed every job: the Scala job, the browser suite, the Pages build and
  the deploy, whose GitHub Pages deployment is `de88925`. D-WL160 holds in the three engines of the CI, not only
  on this machine.

## Settled after the push of `10aea2b`

* **The page tests on the CI's Linux are green** (decision 1 of the earlier checklist; F-WL5P-11 to F-WL5P-14 of
  the plan, appendix O.8). After the push of `a8be7a0` seven page tests had failed on `ubuntu-latest`; their two
  causes were fixed (F-WL5P-13, and D-WL159 for F-WL5P-11), and on the owner's word `master` was pushed up to
  `10aea2b`. Its run 49898658057 passed every job: the Scala job, the browser suite with 1,191 tests (none failed or
  flaky, the seven among them), the Pages build, and the deploy; the demo's Word page is live. F-WL5P-15 (Firefox on
  Windows with two web fonts for Calibri) is older, open and not on the CI.
* **LibreOffice first** (Q-WL5). The owner installed LibreOffice 26.8.3 on 2026-12-16; what it
  showed is in the plan's appendix R and under the checks below. Where Ember's default reading of a point of style
  resolution was the literal one and LibreOffice took the other, Ember follows LibreOffice since D-WL160, a commit
  of its own after `10aea2b` that can be reverted alone.

## Decide before the release

1. **Word.** It is still not on this machine. LibreOffice has checked what it can (below); what only Word can
   confirm:
   * that the exports open in Word itself without a repair prompt, which is stricter than LibreOffice's loading;
     `stylesWithEffects.xml` (plan P.6);
   * the numbering counters across list instances and the other numbering checks of Q.8, links in revisions
     (D-WL138), the margins of a turned page (D-WL113);
   * the two points of style resolution LibreOffice cannot decide, because it has no default character style and
     inherits nothing of a parent table style (F-LO-3), and once the nine points of H.2 as Word draws them, since
     LibreOffice is not Word: the files of `tools/libreoffice/h2_cases.py` are made for that;
   * where `ß` in capitals stands (F-LO-2): the browser writes `SS`, LibreOffice keeps `ß`.

   Recommended: do not wait for Word, as LibreOffice opened every file and found no mapping that differs; open the
   hand-check files and one of your own documents after a round trip in Word when it is at hand, and a difference
   there is a 3.0.x or a decision of 3.1. The files to open are made
   by `WordHandcheck` (`84eb581`), not kept in git: five documents made in Ember, with styles and run formatting,
   tables with merged cells and a table style, lists, a picture, and two sections, with a README in German of what to
   look at in each. In PowerShell:

   ```powershell
   sbt --client "ember-docxJVM/Test/runMain ember.editor.docx.WordHandcheck"
   ```

   writes them to `target\word-handcheck`; `--round-trip <in.docx> <out.docx>` reads a document of your own and
   writes it again. `tools\libreoffice\README.md` has the commands of the LibreOffice checks.

## Checks that are done (at `cbac380`)

The gate ran in a clean clone with an empty sbt cache, published into a private Ivy home (plan, appendix Q.6).

* `compile`, `Test/compile`, `scalafmtCheckAll`: no error, 87 projects.
* `test`: 313 suites with 4,328 tests, all passed, none skipped (Scala.js 2,185, JVM 2,143 with the JavaFX suites);
  every suite of the WL5 gate is there with at least its tests.
* The browser suite in Chromium, Firefox and WebKit: 1,185 tests, 1,183 passed and the two expected failures of
  WebKit's clipboard on Windows, as since 2.1.0; none flaky or skipped. The benchmarks, the stress test, the evidence
  summary, the demo's Pages build (16) and its tests (13).
* `publishLocal`: 79 artifacts into a private Ivy home, 41 `_sjs1_3` and 38 `_3`, none into `~/.ivy2`.
* TASTy-MiMa of each 2.1.0 artifact against its 3.0.0 counterpart: 223 problems in 16 of 28 Scala.js artifacts and
  187 in 14 of 24 JVM artifacts, line for line the run after WL5, all of them in MIGRATION-3.0's sections 1 and 3.
* The bundles of the content profiles against 2.1.0: text +6.89 % (gzip +6.98 %), markdown +5.44 % (+5.64 %),
  standard +5.47 % (+5.71 %). `ember-docx` and the page modules are in none of them.
* DOCX: 1,647 public test files and the owner's two documents read, written and read again with the same model and
  carriers; the exports against the schemas of ECMA-376, no kind of error their originals had not but one the
  original hid (F-DX2-6); new documents made in Ember, empty and with a picture, valid, and after the gate
  (`12094fa`, test sources only) with a table of merged cells and with lists.
* The boundary lint, the versioned corpora, the server import, `editorMetadata`.

After the CI run of `a8be7a0`, at `263c203` on Windows: the browser suite in Chromium, Firefox (162, the installed
one) and WebKit, 1,191 tests, all passed; the page tests in Chromium and WebKit also with Times New Roman, Verdana,
Trebuchet MS, Arial, Georgia and Tahoma for Calibri; `ember-layout` on both platforms, `ember-page`, `ember-fx-page`,
`scalafmtCheck` of the changed modules, the boundary lint. Not run again: the whole gate.

After the push of `10aea2b`: the CI's run 49898658057, every job green (above).

LibreOffice 26.8.3, headless, on 2026-12-16 (plan, appendix R; `tools/libreoffice`):

* The five hand-check files and 85 exports of `CorpusRun --write` (every 20th public file after a round trip, a new
  document and the fixture; one more held back for a field that could load something) load without repair or
  error and are written as PDF and DOCX: 129 pages, 30 tables, 13 pictures with their size and alternative text.
  Ember reads LibreOffice's DOCX of all of them back, with the same model after one export and no export loss.
* The hand-check files look in LibreOffice as in Ember's page view: styles, run formats, merged cells, the table
  style, lists on three levels, pictures. Two differences of the file, not of the mapping: a document without a
  section opens on Letter in LibreOffice and on A4 in Ember (F-LO-1, until DX3 writes sections), and the second
  section of `05-seiteneinrichtung` shows only in LibreOffice (DX3, 3.1).
* Seven of the nine points of H.2 are decided in LibreOffice, every one for the other reading; Ember's page view
  gives the same results since D-WL160. Checked after it: `ember-format`, `ember-table`, `ember-list`,
  `ember-document-formats`, `ember-docx`, `ember-actions` on both platforms, `ember-document`, `ember-fx-document`
  and `ember-fx-document-control`.

After the push of `de88925`: the CI's run 49919603938, every job green (above).

Not checked: Word (decision 1), the editors by hand since WL5's tests, and the whole gate since `cbac380`.

## The owner's steps

In order. PowerShell, not Git Bash: in Git Bash sbt finds the MSYS `gpg` without the key.

1. **The release branch.** With a clean working tree and no sbt server of this folder running (`sbt --client shutdown`
   stops one, so that the build is loaded again from the branch), cut `release/3.0.x` at the release base and check
   that it stands there. Git on this machine has `core.autocrlf=true` in its system configuration, and the repository
   is LF throughout: switching branches without the option writes every file it touches with CRLF.

   ```powershell
   git -c core.autocrlf=false switch -c release/3.0.x de88925
   ```

   ```powershell
   git log -1 --format=%H
   ```

   It prints `de889259fbbe64c6f92f1921c87abd38b3987174`. Everything from here to step 6 runs on this branch.
2. **Version.** In `build.sbt`, line 6: `version := "3.0.0-SNAPSHOT"` becomes `version := "3.0.0"`. In the READMEs of
   `ember-section`, `ember-layout`, `ember-page`, `ember-fx-page` and `ember-page-actions`, "Available from 3.1.0" and
   the `"3.1.0"` of the dependency become `3.0.0` (`git grep -n '3\.1\.0' -- '*README.md'` lists the ten lines, and
   lists none after). The other READMEs already name `3.0.0`; `git grep -n '"3.0.0"' -- '*README.md'` lists them.
   Commit it on the branch ("Release scala-ee-ui-ember 3.0.0") with `git -c core.autocrlf=false commit`. Nothing
   else changes: the CI runs on `master` and on pull requests, not on this branch, and the release commit changes
   no code against `de88925`, whose run was green.
3. **Stage and sign.** Clear the staging of 2.1.0, then sign:

   ```powershell
   Remove-Item -Recurse -Force target\sona-staging
   ```

   ```powershell
   sbt --server publishSigned
   ```

   Check the staging: 79 artifact directories under `target\sona-staging\com\anjunar`, all named
   `scala-ee-ui-ember-<module>_sjs1_3` or `_3`, none `scalajs-ember-…`, each with the jar, the sources jar and the
   javadoc jar, the POM, their `.asc` signatures and checksums. A POM names Scala EE UI at `1.1.0`, the JavaFX
   modules OpenJFX's platform-neutral artifacts, and no POM the unpublished test kit, demos, profiles or the
   integration harness.
4. **Upload.** The script zips the staging and uploads it as `com.anjunar:scala-ee-ui-ember:3.0.0`; with
   `-SkipPublishSigned` it does not sign again.

   ```powershell
   .\scripts\publish-central.ps1 -SkipPublishSigned
   ```

   Central often stays in PUBLISHING longer than the script's 15 minutes of polling: a timeout is no failure. Check
   the deployment in the Portal and never upload twice.
5. **Check from Central.** With an empty cache, in a scratch project:
   `"com.anjunar" %% "scala-ee-ui-ember-docx" % "3.0.0"` and `"com.anjunar" %% "scala-ee-ui-ember-fx-document-control" % "3.0.0"`
   on the JVM, `"com.anjunar" %% "scala-ee-ui-ember-document-control" % "3.0.0"` in a Scala.js project, resolve.
6. **Tag and push.** The tag goes on the release commit of step 2, and the branch is pushed with it, not
   `master`:

   ```powershell
   git tag -a v3.0.0 -m "scala-ee-ui-ember 3.0.0"
   ```

   ```powershell
   git push origin release/3.0.x v3.0.0
   ```

7. **GitHub release** `v3.0.0`, marked latest: the Word profile on both platforms, the pages, DOCX, the new names
   (link MIGRATION-3.0.md), Java 23+ for the JavaFX modules.
8. **After the release.** Back to `master` (`git -c core.autocrlf=false switch master`, after `sbt --client shutdown`),
   which stays at `3.1.0-SNAPSHOT`; the release commit is not merged into it. TASTy-MiMa takes 3.0.0 as its baseline
   for 3.x (plan 6.2). The docs site (`scala-ee-docs`) names Ember 2.0.0 and the old artifact names: a separate change
   in that repository.

## If something goes wrong

* A failed upload before PUBLISHED: fix, clear the staging, sign again, upload again under the same version (nothing
  was published).
* After PUBLISHED, Central cannot be undone: a fix is 3.0.1, made on `release/3.0.x` and brought to `master`.
* A fix needed before the release goes onto `release/3.0.x` as a commit of its own before the release commit, and
  onto `master`; the base then is that commit, and the checks it needs are named with it.
