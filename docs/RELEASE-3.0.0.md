# scala-ee-ui-ember 3.0.0: release checklist

Prepared 2026-12-16 with DX2 of the [Word-level plan](WORD-LEVEL-PLAN.md). The release is the owner's: nothing of it
is tagged, signed or published, and `master` is pushed up to `a8be7a0` (2026-12-16); what came after it is local. The
owner's steps below start with two decisions.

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

## Decide before the release

1. **The page tests on the CI's Linux** (F-WL5P-11 to F-WL5P-15 of the plan, appendix O.8). After the push of
   `a8be7a0` seven page tests failed on `ubuntu-latest` (run 49863216250); the Scala job and the Pages build passed,
   and the demo was not deployed. Both causes are fixed after it, locally: the input's last read of a composition was
   laid out before the view had put back what the browser wrote (F-WL5P-13), shown on Windows with other fonts for
   Calibri, which the CI's Linux does not have; and Firefox 155's ArrowDown went a page too far (F-WL5P-11), a step
   the view now takes itself in every engine (D-WL159). A heading left at a page's foot was found on the way and
   fixed (F-WL5P-14). On Windows the browser suite passes in three engines, and the page tests also with six other
   fonts for Calibri, but Firefox with two of them as web fonts (F-WL5P-15, older, open, not on the CI).
   Recommended: push `263c203` and the plan after it, read the run, and release when it is green.
2. **Word and LibreOffice.** Neither is on this machine, so no export was opened in them (Q-WL5); the hand checks
   are listed in appendices P.6 and Q.8 of the plan. Every export passes the schemas of ECMA-376 as far as
   its original did. Recommended: do the checks that need only opening a file (a table, a list and a picture made
   in Ember; a round trip of one of your own documents) before the release, the rest after it. The files for them
   are made by `WordHandcheck` (`84eb581`), not kept in git: five documents made in Ember, with styles and run
   formatting, tables with merged cells and a table style, lists, a picture, and two sections, with a README in
   German of what to look at in each. In PowerShell:

   ```powershell
   sbt --client "ember-docxJVM/Test/runMain ember.editor.docx.WordHandcheck"
   ```

   writes them to `target\word-handcheck`; `--round-trip <in.docx> <out.docx>` reads a document of your own and
   writes it again.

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

Not checked: the CI on Linux since `a8be7a0` (decision 1), Word and LibreOffice (decision 2), and the editors by
hand since WL5's tests.

## The owner's steps

In order. PowerShell, not Git Bash: in Git Bash sbt finds the MSYS `gpg` without the key.

1. **Push and watch the CI.** `master` holds the hand-check files' program and the fixes after `a8be7a0`, not
   pushed. After the push every job of `verify` should be green on Java 25 (decision 1). A push to `master` also
   deploys the browser demo to GitHub Pages.
2. **Version.** In `build.sbt`, line 6: `version := "3.0.0-SNAPSHOT"` becomes `version := "3.0.0"`. The READMEs
   already name `3.0.0`; `git grep -n '"3.0.0"' -- '*README.md'` lists them. Commit it
   ("Release scala-ee-ui-ember 3.0.0").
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
6. **Tag and push.**

   ```powershell
   git tag -a v3.0.0 -m "scala-ee-ui-ember 3.0.0"
   ```

   ```powershell
   git push origin master v3.0.0
   ```

7. **GitHub release** `v3.0.0`, marked latest: the Word profile on both platforms, the pages, DOCX, the new names
   (link MIGRATION-3.0.md), Java 23+ for the JavaFX modules.
8. **After the release.** TASTy-MiMa takes 3.0.0 as its baseline for 3.x (plan 6.2). The docs site (`scala-ee-docs`)
   names Ember 2.0.0 and the old artifact names: a separate change in that repository.

## If something goes wrong

* A failed upload before PUBLISHED: fix, clear the staging, sign again, upload again under the same version (nothing
  was published).
* After PUBLISHED, Central cannot be undone: a fix is 3.0.1.
