# scala-ee-ui-ember 3.1.0: release checklist

Prepared 2026-12-17 with DX3 of the [Word-level plan](WORD-LEVEL-PLAN.md). The release is the owner's: nothing of it
is tagged, signed or published. 3.1.0 follows 3.0.0 ([RELEASE-3.0.0.md](RELEASE-3.0.0.md)), which is not released
yet either.

## The release base

**3.1.0 is `74af581`** (`74af5819420d974526b36bf1d4b9215c089c9be4`, "Release checklist for 3.1.0; F-DX3-5 in the
plan"), the last commit of 3.1 on `master`, the one that added this checklist. `master` goes on with WL8 for 3.2: it
is `3.2.0-SNAPSHOT` since the commit after it, and no commit after `74af581` is part of 3.1.0, this checklist's own
updates included. The release is made on a branch `release/3.1.x` cut at the base, which takes
the version, the signed artifacts and the tag `v3.1.0`; nothing else goes onto it. A fix for 3.1 is made on
`release/3.1.x` and brought to `master` as well.

The base is pushed: on the owner's word ("ja, pushen bis 74af581") `master` went up to `74af581` on 2026-12-17, and
its run 50006627461 passed every job, the Scala job, the browser suite, the Pages build and the deploy (decision 2).

## What 3.1.0 is

The rest of the page functions of the Word profile, and the same in DOCX: headers and footers with their variants,
footnotes and endnotes, fields, the table of contents, captions, cross-references and lines between columns, on the
pages of both platforms and in Word's Header & Footer and References groups; and sections, headers and footers,
notes, fields and the table of contents read from and written to DOCX. It adds to 3.0.0 and breaks nothing an
application calls ([MIGRATION-3.1.md](MIGRATION-3.1.md)).

| | 3.0.0 | 3.1.0 |
| --- | --- | --- |
| Artifacts | 79, `com.anjunar:scala-ee-ui-ember-<module>` | 83: the same 79 and both rows of `note` and `field` |
| Packages | `ember.editor.<module>` | the same, and `ember.editor.note`, `ember.editor.field` |
| API | | adds to 3.0.0. TASTy-MiMa against 3.0.0: no problem in 77 artifacts; in the two rows of `ember-docx` nine members of package-private types, which no application can name (plan, D-WL189 and appendix T.6; MIGRATION-3.1, section 4) |
| JSON | format version 2 for a document with a head | the same; the new nodes and properties are unknown to 3.0, which refuses them under `Strict` and keeps them under `Preserve` (MIGRATION-3.1, section 3) |
| Built on | Scala 3.9.0, Scala.js 1.23, Scala EE UI 1.1.0, OpenJFX 25.0.5.1, Apache Lucene 10.6.1 | the same |
| Java | 23 or later for the JavaFX modules | the same |
| Bundles | the three content profiles at most +6.98 % (gzip) against 2.1.0 | text +7.38 % (gzip +7.47 %), markdown +5.83 % (+5.98 %), standard +5.81 % (+6.03 %) against 2.1.0, within the 10 % the owner allowed (plan 6.2); no page module and not `ember-docx` in them |

What is in it, by phase of the plan (section 9 and its appendices):

* WL6, stories on pages: headers and footers as stories of the sections with first-page and even-page variants,
  footnotes and endnotes (`ember-note`), fields, the table of contents, captions and cross-references
  (`ember-field`), on the pages of both platforms; lines between columns; the Header & Footer and References
  groups in both editors (`ember-page-actions`) (appendix S).
* DX3, `ember-docx`: sections with their page setup and breaks, headers and footers, the fields Ember computes,
  cross-references to bookmarks, other plain fields with their result, Word's table of contents, and footnotes and
  endnotes, as the nodes of WL5 and WL6; everything else of them kept where it stands (appendix T).

## Decide before the release

1. **3.0.0 first.** 3.1.0 is released after 3.0.0: MIGRATION-3.1 and TASTy-MiMa take 3.0.0 as the version they
   move from, and Central should not have 3.1.0 without the 3.0.0 it builds on. RELEASE-3.0.0.md has those steps.
2. **Push and CI at the base.** As for 3.0.0, the release base should be a commit the CI ran green: push `master`
   exactly up to the base first, then later commits. The words that do it are the owner's own, "ja, pushen bis
   74af581"; the CI then runs the Scala job, the browser suite, the Pages build and the deploy at the base.
3. **Word.** It is still not on this machine. Besides what RELEASE-3.0.0.md's decision 1 lists for 3.0, what only
   Word can confirm for 3.1:
   * that the hand-check files 06 to 08 open in Word without a repair prompt, and look as their text says: the
     first-page, odd and even headers and footers and "Seite X von 6", the second section in landscape numbered i
     and ii with its own footers and the linked headers (06), footnotes across pages and endnotes at the end (07),
     the table of contents, the cross-references and the caption's sequence (08);
   * whether Word brings the table of contents and the page references Ember marks for an update (`w:dirty`) up to
     date when it opens the file, or only after F9 (F-DX3-3 of the plan); LibreOffice does not, and shows the
     entries without page numbers;
   * the mark of a note made in Ember stands right before its text, without the space Word puts there when it
     inserts a note (F-DX3-3): whether that is to change;
   * whether Word opens a footnote reference inside a block-level content control, which LibreOffice 26.8.3
     refuses (F-DX3-2): one public test file has it in its original, and Ember writes it back as it was.

   Recommended, as for 3.0: do not wait for Word. LibreOffice opened 540 of the 541 exports with DX3 content and
   the eight hand-check files without repair, and Ember read LibreOffice's DOCX of all of them back without a
   difference; a difference Word shows is a 3.1.x. The hand-check files are made by `WordHandcheck` and not kept
   in git; `target\word-handcheck\README.md`, beside them, says in German what to look at in each. In PowerShell:

   ```powershell
   sbt --client "ember-docxJVM/Test/runMain ember.editor.docx.WordHandcheck"
   ```

## Checks that are done

**The gate at `3e98fd7`** (plan, appendix T.4), in a clean clone with an empty sbt cache, published into a private
Ivy home:

* `compile`, `Test/compile`, `ember-fx-spike/compile`, `scalafmtCheckAll`: no error, 91 projects.
* `test`: 332 suites with 4,523 tests, all passed, none skipped (Scala.js 2,278, JVM 2,245 with the JavaFX suites);
  every suite of WL6's gate is there with at least its tests.
* The browser suite in Chromium, Firefox and WebKit: 1,224 tests, 1,222 passed and the two expected failures of
  WebKit's clipboard on Windows, as since 2.1.0; none flaky or skipped. The tool tests, the boundaries, the
  versioned corpora, the server import, the benchmarks, the stress test, the evidence summary, the demo's Pages
  build (16) and its tests (13).
* `publishLocal`: 83 artifacts into the private Ivy home, none into `~/.ivy2`.
* TASTy-MiMa of each 3.0.0 artifact against its 3.1.0-SNAPSHOT counterpart: as in the table above.
* DOCX: 1,647 public test files and the owner's two documents read, written and read again with the same model and
  carriers; the exports against the schemas of ECMA-376, no kind of error their originals had not but the two seen
  before (F-DX2-6, F-DX3-1); new documents made in Ember with sections, fields and a table of contents, and a note,
  valid.
* Fuzz tests of sections, fields and notes on both platforms (appendix T.3).

WL6's own gate ran at `f52b483` (appendix S.4), its manual checks are in S.

**LibreOffice 26.8.3**, headless, on 2026-12-17 (appendix T.3; `tools/libreoffice`): the four documents made in
Ember and the exports of the 537 public files with DX3 content, 35 more held back for an external target or a field
that loads something; 540 of 541 open without repair (F-DX3-2) and are written as PDF and DOCX, and Ember reads
LibreOffice's 540 DOCX back with the same model and carriers.

**After the gate**, at `edc08b4` (test sources and a tool only): the three new hand-check files and the other five,
written again, valid against the schemas in all 33 parts, read back by Ember without loss, opened by LibreOffice
without repair and looked at page by page; LibreOffice's page images had shown every page of a file as its last
until that commit (F-DX3-5). The probes of H.2 give the values of appendix R again. Not run again: the whole gate.

Not checked: Word (decision 3), and the editors by hand since WL6's tests.

## The owner's steps

In order, after 3.0.0 is released. PowerShell, not Git Bash: in Git Bash sbt finds the MSYS `gpg` without the key.

1. **The release branch.** With a clean working tree and no sbt server of this folder running (`sbt --client shutdown`),
   cut `release/3.1.x` at the release base and check that it stands there. Git on this machine has
   `core.autocrlf=true` in its system configuration, and the repository is LF throughout: switching branches without
   the option writes every file it touches with CRLF.

   ```powershell
   git -c core.autocrlf=false switch -c release/3.1.x 74af581
   ```

   ```powershell
   git log -1 --format=%H
   ```

   It prints `74af5819420d974526b36bf1d4b9215c089c9be4`. Everything from here to step 6 runs on this branch.
2. **Version.** In `build.sbt`, line 6: `version := "3.1.0-SNAPSHOT"` becomes `version := "3.1.0"`. The READMEs of the
   modules already name `3.1.0` where 3.1 brings something (`git grep -n '3\.1\.0' -- '*README.md'` lists them); in
   `README.md` the row "3.1.0 (in development)" loses "(in development)", and so does the 3.0.0 row if its release
   left it. Commit it on the branch ("Release scala-ee-ui-ember 3.1.0") with `git -c core.autocrlf=false commit`.
3. **Stage and sign.** Clear the staging of 3.0.0, then sign:

   ```powershell
   Remove-Item -Recurse -Force target\sona-staging
   ```

   ```powershell
   sbt --server publishSigned
   ```

   Check the staging: 83 artifact directories under `target\sona-staging\com\anjunar`, all named
   `scala-ee-ui-ember-<module>_sjs1_3` or `_3`, both rows of `note` and `field` among them, each with the jar, the
   sources jar and the javadoc jar, the POM, their `.asc` signatures and checksums. A POM names Scala EE UI at `1.1.0`,
   the POM of `ember-docx` names `-section`, `-note` and `-field`, and no POM the unpublished test kit, demos,
   profiles or the integration harness.
4. **Upload.** The script zips the staging and uploads it as `com.anjunar:scala-ee-ui-ember:3.1.0`; with
   `-SkipPublishSigned` it does not sign again.

   ```powershell
   .\scripts\publish-central.ps1 -SkipPublishSigned
   ```

   Central often stays in PUBLISHING longer than the script's 15 minutes of polling: a timeout is no failure. Check
   the deployment in the Portal and never upload twice.
5. **Check from Central.** With an empty cache, in a scratch project:
   `"com.anjunar" %% "scala-ee-ui-ember-docx" % "3.1.0"` and `"com.anjunar" %% "scala-ee-ui-ember-fx-page" % "3.1.0"`
   on the JVM, `"com.anjunar" %% "scala-ee-ui-ember-page" % "3.1.0"` in a Scala.js project, resolve, with `-note` and
   `-field` among their dependencies.
6. **Tag and push.** The tag goes on the release commit of step 2, and the branch is pushed with it, not `master`:

   ```powershell
   git tag -a v3.1.0 -m "scala-ee-ui-ember 3.1.0"
   ```

   ```powershell
   git push origin release/3.1.x v3.1.0
   ```

7. **GitHub release** `v3.1.0`, marked latest: headers, footers, notes, fields and the table of contents on the pages
   of both platforms and in DOCX (link MIGRATION-3.1.md).
8. **After the release.** Back to `master` (`git -c core.autocrlf=false switch master`, after `sbt --client shutdown`),
   which stays at `3.2.0-SNAPSHOT`; the release commit is not merged into it. TASTy-MiMa keeps 3.0.0 as its baseline
   for 3.x (plan 6.2), with 3.1.0 beside it for what 3.2 adds.

## If something goes wrong

* A failed upload before PUBLISHED: fix, clear the staging, sign again, upload again under the same version (nothing
  was published).
* After PUBLISHED, Central cannot be undone: a fix is 3.1.1, made on `release/3.1.x` and brought to `master`.
* A fix needed before the release goes onto `release/3.1.x` as a commit of its own before the release commit, and
  onto `master`; the base then is that commit, and the checks it needs are named with it.
