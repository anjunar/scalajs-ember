# scala-ee-ui-ember 3.2.0: release checklist

Prepared 2026-12-17 with WL8 and DX4 of the [Word-level plan](WORD-LEVEL-PLAN.md). The release is the owner's:
nothing of it is tagged, signed or published. 3.2.0 follows 3.0.0 and 3.1.0 ([RELEASE-3.0.0.md](RELEASE-3.0.0.md),
[RELEASE-3.1.0.md](RELEASE-3.1.0.md)), which are not released yet either.

## The release base

**3.2.0 is `0d3a927`** (`0d3a927dd74b162ba257dabb662087d7d4dd6a44`, "Plan 0.22: WL8 and DX4 recorded, the 3.2.0
checklist (release base)"), the last commit of 3.2 on `master`, the one that added this checklist. `master` goes on
with WL9: it is `3.3.0-SNAPSHOT` since the commit after it, and no commit after `0d3a927` is part of 3.2.0, this
checklist's own updates included. The release is made on a branch `release/3.2.x` cut at the base, which takes the
version, the signed artifacts and the tag `v3.2.0`; nothing else goes onto it. A fix for 3.2 is made on
`release/3.2.x` and brought to `master` as well.

The base is pushed: on the owner's word ("ja, pushen bis 0d3a927") `master` went up to `0d3a927` on 2026-12-17, and
its run 50083798388 passed every job, the Scala job, the browser suite, the Pages build and the deploy (decision 2).

## What 3.2.0 is

The review of the Word profile, and the same in DOCX: tracked changes of text, of formatting, of paragraph marks and
of table rows, with accept and reject of one change, a range or all; comment threads with replies, resolved and
open; Word's four displays for review, the authors' colours, change bars and a reviewing pane, in both editors and
in Word's Review group; and comments, tracked changes and the Track Changes switch read from and written to DOCX. It
adds to 3.1.0 and breaks nothing an application calls ([MIGRATION-3.2.md](MIGRATION-3.2.md)).

| | 3.1.0 | 3.2.0 |
| --- | --- | --- |
| Artifacts | 83, `com.anjunar:scala-ee-ui-ember-<module>` | 89: the same 83, both rows of `review` and `review-actions`, `browser-review` (Scala.js) and `fx-review` (JVM) |
| Packages | `ember.editor.<module>` | the same, and `ember.editor.review`, `ember.editor.reviewactions`, `ember.editor.browserreview`, `ember.editor.fxreview` |
| API | | against 3.1.0 no problem in 81 of 83 artifacts; in both rows of `ember-docx` the constructors of two package-private types (MIGRATION-3.2, section 4) |
| JSON | format version 2 for a document with a head | the same; the review's nodes, marks and properties are unknown to 3.1, which refuses them under `Strict` and keeps them under `Preserve` (MIGRATION-3.2, section 3) |
| Built on | Scala 3.9.0, Scala.js 1.23, Scala EE UI 1.1.0, OpenJFX 25.0.5.1, Apache Lucene 10.6.1 | the same |
| Java | 23 or later for the JavaFX modules | the same |
| Bundles | text +7.38 % (gzip +7.47 %) against 2.1.0 | text +7.77 % (gzip +7.88 %) against 2.1.0: 8,412 bytes more than 3.1 for the seams of WL8; no module of the review in a content profile |

What is in it, by phase of the plan (section 9 and appendix U):

* WL8, review: `ember-review` with the model, tracked editing through a command interceptor, the safety net,
  accept and reject, comments, navigation, the displays, the overview and the decorations; `ember-review-actions`
  with the Review group and the pane's behaviour; `ember-browser-review` and `ember-fx-review` with the views; the
  seams C-WL17 to C-WL19 in the core, the HTML support, the editors and the decoration painters.
* DX4, `ember-docx`: insertions, deletions, moves, changes of run and paragraph formatting, paragraph marks and rows
  inserted or deleted, Track Changes, and comment threads with their replies, ranges and resolved state, as the
  review's model; the revisions of table, row and cell properties kept as Word wrote them.

## Decide before the release

1. **3.0.0 and 3.1.0 first.** 3.2.0 is released after them: MIGRATION-3.2 and TASTy-MiMa take 3.1.0 as the version
   they move from, and Central should not have 3.2.0 without the versions it builds on.
2. **Push and CI at the base.** As for 3.1.0, the release base should be a commit the CI ran green: push `master`
   exactly up to the base first, then later commits. The words that do it are the owner's own, "ja, pushen bis"
   and the base's hash; the CI then runs the Scala job, the browser suite, the Pages build and the deploy at it.
3. **Word.** It is still not on this machine. Besides what RELEASE-3.0.0.md and RELEASE-3.1.0.md list, what only
   Word can confirm for 3.2:
   * that the hand-check file `09-kommentare-und-aenderungen.docx` opens in Word without a repair prompt and shows
     what its text says: two comment threads, one with a reply and one resolved; an insertion, a deletion, a change
     of formatting, a paragraph inserted, a change of a paragraph's format, a move and a row inserted, by two
     authors; Track Changes on; and that accepting and rejecting all of it in Word works;
   * that Word makes its own durable comment ids again (`commentsIds`, `commentsExtensible`), which Ember drops
     on export (plan, D-WL207), without a message;
   * whether Word shows a resolved thread whose every comment Ember marks done as one resolved thread (F-DX4-5);
   * whether Word shows a comment whose range Ember writes from a table's first cell to beyond the table, which
     LibreOffice does not show (F-DX4-6).

   Recommended, as for 3.1: do not wait for Word. LibreOffice opened every export with comments or changes and the
   hand-check file without repair, counted in 97 of 109 public files the same changes and comments as in the
   original and in the other 12 what the plan's F-DX4-6 explains, and Ember read LibreOffice's DOCX of all of them
   back without a difference; a difference Word shows is a 3.2.x. In PowerShell:

   ```powershell
   sbt --client "ember-docxJVM/Test/runMain ember.editor.docx.WordHandcheck"
   ```

## Checks that are done

**The gate at `28bc6fc`** (plan, appendix U.5), in a clean clone with an empty sbt cache, published into a private
Ivy home that holds 3.0.0 and 3.1.0:

* `compile`, `Test/compile`, `ember-fx-spike/compile`, `scalafmtCheckAll`: no error, 97 projects.
* `test`: 347 suites with 4,672 tests, all passed, none skipped (Scala.js 2,351, JVM 2,321 with the JavaFX suites);
  every suite of DX3's gate is there with at least its tests.
* The browser suite in Chromium, Firefox and WebKit: 1,242 tests, 1,240 passed and the two expected failures of
  WebKit's clipboard on Windows, as since 2.1.0; none flaky or skipped. The tool tests, the boundaries, the
  versioned corpora, the server import, the benchmarks, the stress test, the evidence summary, the demo's Pages
  build (17) and its tests (14).
* `publishLocal`: 89 artifacts into the private Ivy home, none into `~/.ivy2`.
* TASTy-MiMa of each 3.0.0 and 3.1.0 artifact against its 3.2.0-SNAPSHOT counterpart: as in the table above.
* The bundles of the three content profiles, at most 7.88 % above 2.1.0; the text and Markdown profiles register
  only the rich text, and no content profile depends on a module of the review (the boundaries).
* DOCX: 1,647 public test files and the owner's two documents read, written and read again with the same model and
  carriers, with the review and without it; the exports against the schemas of ECMA-376, no kind of error their
  originals had not but the two seen before (F-DX2-6, F-DX3-1); documents made in Ember with comments and changes,
  and the review's fixture, valid in every part.
* Fuzz tests of the review's parts on both platforms (appendix U.4).

Three runs before it found what the commits after them fixed: the heap of sbt (F-WL8-3) and a JavaFX test that lost
its window's focus to another suite (F-WL8-4); the run at `a4e4612` was green in every step.

**LibreOffice 26.8.3**, headless, on 2026-12-17 (appendix U.4; `tools/libreoffice`): the exports of the 109 public
files with comments or changes, Ember's export of the review's fixture, the fixture and a document made in Ember, 112
files, open without repair and are written as PDF and DOCX; Ember reads LibreOffice's 112 DOCX back with the same
model and carriers. LibreOffice counts in 97 of the 109 public files the same changes and comments as in their
originals, in the other 12 what F-DX4-6 explains. The hand-check file `09-kommentare-und-aenderungen.docx` opens with
its page, changes and comments as its text says.

**Not checked:** Word (see "Decide before the release").

## The owner's steps

In order, after 3.1.0 is released. PowerShell, not Git Bash: in Git Bash sbt finds the MSYS `gpg` without the key.

1. **The release branch.** With a clean working tree and no sbt server of this folder running (`sbt --client shutdown`),
   cut `release/3.2.x` at the release base and check that it stands there. Git on this machine has
   `core.autocrlf=true` in its system configuration, and the repository is LF throughout: switching branches without
   the option writes every file it touches with CRLF.

   ```powershell
   git -c core.autocrlf=false switch -c release/3.2.x 0d3a927
   ```

   ```powershell
   git log -1 --format=%H
   ```

   It prints the base's full hash. Everything from here to step 6 runs on this branch.
2. **Version.** In `build.sbt`, line 6: `version := "3.2.0-SNAPSHOT"` becomes `version := "3.2.0"`. The READMEs of the
   modules already name `3.2.0` where 3.2 brings something (`git grep -n '3\.2\.0' -- '*README.md'` lists them); in
   `README.md` the row "3.2.0 (in development)" loses "(in development)", and so do the rows of 3.0.0 and 3.1.0 if
   their releases left them. Commit it on the branch ("Release scala-ee-ui-ember 3.2.0") with
   `git -c core.autocrlf=false commit`.
3. **Stage and sign.** Clear the staging of 3.1.0, then sign:

   ```powershell
   Remove-Item -Recurse -Force target\sona-staging
   ```

   ```powershell
   sbt --server publishSigned
   ```

   Check the staging: 89 artifact directories under `target\sona-staging\com\anjunar`, all named
   `scala-ee-ui-ember-<module>_sjs1_3` or `_3`, both rows of `review` and `review-actions`, `browser-review_sjs1_3`
   and `fx-review_3` among them, each with the jar, the sources jar and the javadoc jar, the POM, their `.asc`
   signatures and checksums. A POM names Scala EE UI at `1.1.0`, the POM of `ember-docx` names `-review`, and no POM
   the unpublished test kit, demos, profiles or the integration harness.
4. **Upload.** The script zips the staging and uploads it as `com.anjunar:scala-ee-ui-ember:3.2.0`; with
   `-SkipPublishSigned` it does not sign again.

   ```powershell
   .\scripts\publish-central.ps1 -SkipPublishSigned
   ```

   Central often stays in PUBLISHING longer than the script's 15 minutes of polling: a timeout is no failure. Check
   the deployment in the Portal and never upload twice.
5. **Check from Central.** With an empty cache, in a scratch project:
   `"com.anjunar" %% "scala-ee-ui-ember-docx" % "3.2.0"` and `"com.anjunar" %% "scala-ee-ui-ember-fx-review" % "3.2.0"`
   on the JVM, `"com.anjunar" %% "scala-ee-ui-ember-browser-review" % "3.2.0"` in a Scala.js project, resolve, with
   `-review` among their dependencies.
6. **Tag and push.** The tag goes on the release commit of step 2, and the branch is pushed with it, not `master`:

   ```powershell
   git tag -a v3.2.0 -m "scala-ee-ui-ember 3.2.0"
   ```

   ```powershell
   git push origin release/3.2.x v3.2.0
   ```

7. **GitHub release** `v3.2.0`, marked latest: comments and tracked changes in both editors and in DOCX (link
   MIGRATION-3.2.md).
8. **After the release.** Back to `master` (`git -c core.autocrlf=false switch master`, after `sbt --client shutdown`),
   which stays at `3.3.0-SNAPSHOT`; the release commit is not merged into it. TASTy-MiMa keeps 3.0.0 as its baseline
   for 3.x (plan 6.2), with the latest 3.x release beside it for what the next adds.

## If something goes wrong

* A failed upload before PUBLISHED: fix, clear the staging, sign again, upload again under the same version (nothing
  was published).
* After PUBLISHED, Central cannot be undone: a fix is 3.2.1, made on `release/3.2.x` and brought to `master`.
* A fix needed before the release goes onto `release/3.2.x` as a commit of its own before the release commit, and
  onto `master`; the base then is that commit, and the checks it needs are named with it.
