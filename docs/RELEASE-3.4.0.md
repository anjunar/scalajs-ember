# scala-ee-ui-ember 3.4.0: release checklist

Prepared 2026-12-17 with WL10 of the [Word-level plan](WORD-LEVEL-PLAN.md), its last phase. The release is the
owner's: nothing of it is tagged, signed or published. 3.4.0 follows 3.0.0, 3.1.0, 3.2.0 and 3.3.0
([RELEASE-3.0.0.md](RELEASE-3.0.0.md), [RELEASE-3.1.0.md](RELEASE-3.1.0.md), [RELEASE-3.2.0.md](RELEASE-3.2.0.md),
[RELEASE-3.3.0.md](RELEASE-3.3.0.md)), which are not released yet either.

## The release base

**3.4.0 is `12dee94`** (`12dee944930755b2fa8b126d4d32f49778893911`, "Plan 0.24: WL10 recorded, the 3.4.0 checklist
(release base)"), the last commit of 3.4 on `master`, the one that added this checklist. `master` goes on: it is
`3.5.0-SNAPSHOT` since the commit after it, and no commit after `12dee94` is part of 3.4.0, this checklist's own
updates included. The release is made on a branch `release/3.4.x` cut at the base, which takes the version, the
signed artifacts and the tag `v3.4.0`; nothing else goes onto it but the test fix of decision 2. A fix for 3.4 is
made on `release/3.4.x` and brought to `master` as well.

The base is not pushed: `origin/master` is `63156c8`, which the owner's word ("ja, pushen bis 63156c8") put there
on 2026-12-17 with WL10's mail merge and F-WL10-1. Pushing `master` up to the base, on the owner's word, runs the CI
at it (decision 2).

## What 3.4.0 is

The long tail of the plan, each feature headless and in the toolbars of both platforms: mail merge with Word's
Mailings group, compare documents as tracked changes, AutoCorrect as the user types, Word's Restrict Editing, ODT
import and export, and a template gallery with Ember's own templates and `.dotx` files. It adds to 3.3.0 and breaks
nothing an application calls ([MIGRATION-3.4.md](MIGRATION-3.4.md)).

| | 3.3.0 | 3.4.0 |
| --- | --- | --- |
| Artifacts | 89, `com.anjunar:scala-ee-ui-ember-<module>` | 97: the same 89 and `-merge`, `-autocorrect`, `-odt`, `-templates` in both rows |
| Packages | `ember.editor.<module>` | the same, and `ember.editor.merge`, `.autocorrect`, `.odt`, `.templates` |
| API | | against 3.3.0 no problem in any of the 89 artifacts (MIGRATION-3.4, section 4) |
| JSON | format version 2 for a document with a head | the same; the mail merge and the protection are head nodes 3.3 does not know, which it refuses under `Strict` and keeps under `Preserve` (MIGRATION-3.4, section 3) |
| Built on | Scala 3.9.0, Scala.js 1.23, Scala EE UI 1.1.0, OpenJFX 25.0.5.1, Apache Lucene 10.6.1 | the same |
| Java | 23 or later for the JavaFX modules | the same |
| Bundles | text +7.78 % (gzip +7.89 %) against 2.1.0 | text +7.79 % (gzip +7.90 %) against 2.1.0: 202 bytes more than 3.3, the core's `enqueueUpdate(meta)`; no module of WL10 in a content profile |


What is in it, by feature (section 5.13 and appendix W of the plan):

* Mail merge: the recipients in the document's head and the previewed record (`ember-field`), Finish & Merge and
  recipients from CSV (`ember-merge`), Word's Mailings group (`MailingsActions` of `ember-page-actions`).
* Compare documents: `Compare.documents` (`ember-review`), the Compare group with its dialog (`CompareAddition` of
  `ember-review-actions`).
* AutoCorrect: `ember-autocorrect`, with Word's AutoFormat As You Type and the AutoCorrect Options dialog.
* Document protection: `ProtectionNode` with Word's password hash (`ember-review`), `w:documentProtection` in DOCX,
  the Protect group with Restrict Editing (`ProtectAddition`).
* ODT: `ember-odt`, OpenDocument text of the Word profile written and read.
* Template gallery: `ember-templates` with New from Template and Styles from Template, `DocxTemplates` for `.dotx`.
* Fixes: the caret keys in a table cell a page cuts (F-WL10-1), a date field in the body of the page views, a
  weekday on Sundays, line numbers beside a floating picture in the browser.

## Decide before the release

1. **3.0.0 to 3.3.0 first.** 3.4.0 is released after them: MIGRATION-3.4 and TASTy-MiMa take 3.3.0 as the version
   they move from, and Central should not have 3.4.0 without the versions it builds on. 3.3.0's base had a CI that
   failed in two tests, not in the editor; [RELEASE-3.3.0.md](RELEASE-3.3.0.md) says how to release it.
2. **Push and CI at the base.** As for 3.3.0, the release base should be a commit the CI ran green: push `master`
   exactly up to the base first, then later commits. The base's tests have the two faults the CI found at
   `63156c8` (F-WL10-10, F-WL10-11), fixed after it in `812f74a`, tests only: put that commit onto
   `release/3.4.x` before the release commit (`git cherry-pick 812f74a`, which applies cleanly), so that the branch's
   CI is the one to wait for. The words that do it are the owner's own, "ja, pushen bis"
   and the base's hash; the CI then runs the Scala job, the browser suite, the Pages build and the deploy at it.
3. **Word.** It is still not on this machine. Besides what the checklists before list, what only Word can confirm
   for 3.4:
   * that a document Ember protected opens protected in Word, and Word lifts the protection with the password
     given in Ember (the hash matches two documents Word protected, appendix W.4);
   * that Ember's templates open in Word as DOCX and as `.dotx`, the latter as a template;
   * that Word's own mail merge, compare and AutoCorrect agree with Ember's where Ember follows them (5.13).

   Recommended, as for 3.3: do not wait for Word. LibreOffice opened Ember's ODT and its templates without repair
   (appendix W.5, W.6); a difference Word shows is a 3.4.x.

## Checks that are done

**The gate at `090b276`** (plan, appendix W.9), in a clean clone with an empty sbt cache, published into a private
Ivy home that holds 3.0.0, 3.1.0, 3.2.0 and 3.3.0:

* `compile`, `Test/compile`, `ember-fx-spike/compile`: no error, 105 projects. `scalafmtCheckAll` found two test
  programs of the JVM rows not formatted; `572048d` formatted them, and at that commit it passed in the gate's clone.
* `test`: 395 suites with 5,027 tests, all passed, none skipped (Scala.js 2,523, JVM 2,504 with the JavaFX suites);
  every suite of WL9's gate is there with at least its tests.
* The browser suite in Chromium, Firefox and WebKit: 1,302 tests, 1,300 passed and the two expected failures of
  WebKit's clipboard on Windows, as since 2.1.0; none flaky or skipped. The tool tests, the boundaries, the
  versioned corpora, the server import, the benchmarks, the stress test, the evidence summary, the demo's Pages
  build (21) and its tests (18).
* `publishLocal`: 97 artifacts into the private Ivy home, none into `~/.ivy2`.
* TASTy-MiMa of each 3.0.0, 3.1.0, 3.2.0 and 3.3.0 artifact against its 3.4.0-SNAPSHOT counterpart: against 3.3.0 no
  problem; against the others only the package-private members of `ember-docx` the checklists before name.
* The bundles of the three content profiles, at most 7.90 % above 2.1.0; no content profile depends on a module of
  WL10 (the boundaries).
* DOCX: 1,647 public test files read, written and read again with the same model and carriers, with the review
  and without it, 40 protections among them; the exports against the schemas of ECMA-376 as at 3.3.0.
* The benchmarks in the gate's run were above 3.3.0's (0.032 against 0.018 ms an edit at 100,001 paragraphs); an
  A/B of 3.3.0's base and WL10 on the performance cores, three rounds each, gave the same on both sides (core
  0.018 to 0.020 ms, the string form 225 to 252 ms): the machine, not WL10.


The commit after `090b276` up to the base is `572048d` (formatting of two test programs) and the documents.

**LibreOffice 26.8**, headless, on 2026-12-17 (appendix W.5, W.6; `tools/libreoffice`, Ember's own files only): the
sample and the ten hand-check documents as ODT open without repair, with the page counts of their DOCX but one
(D-WL251), and LibreOffice's ODT of them reads back into Ember; the four templates as DOCX and ODT open on one page
each without repair.

**Not checked:** Word (see "Decide before the release").


## The owner's steps

In order, after 3.3.0 is released. PowerShell, not Git Bash: in Git Bash sbt finds the MSYS `gpg` without the key.

1. **The release branch.** With a clean working tree and no sbt server of this folder running (`sbt --client shutdown`),
   cut `release/3.4.x` at the release base and check that it stands there. Git on this machine has
   `core.autocrlf=true` in its system configuration, and the repository is LF throughout: switching branches without
   the option writes every file it touches with CRLF.

   ```powershell
   git -c core.autocrlf=false switch -c release/3.4.x 12dee94
   ```

   ```powershell
   git log -1 --format=%H
   ```

   It prints the base's full hash. Everything from here to step 6 runs on this branch.
2. **Version.** In `build.sbt`, line 6: `version := "3.4.0-SNAPSHOT"` becomes `version := "3.4.0"`. In `README.md`
   the row "3.4.0 (in development)" loses "(in development)", and so do the rows of 3.0.0 to 3.3.0 if their
   releases left them. Commit it on the branch ("Release scala-ee-ui-ember 3.4.0") with
   `git -c core.autocrlf=false commit`.
3. **Stage and sign.** Clear the staging of 3.3.0, then sign:

   ```powershell
   Remove-Item -Recurse -Force target\sona-staging
   ```

   ```powershell
   sbt --server publishSigned
   ```

   Check the staging: 97 artifact directories under `target\sona-staging\com\anjunar`, all named
   `scala-ee-ui-ember-<module>_sjs1_3` or `_3`, each with the jar, the sources jar and the javadoc jar, the POM,
   their `.asc` signatures and checksums; among them the new `-merge`, `-autocorrect`, `-odt` and `-templates` in
   both rows. A POM names Scala EE UI at `1.1.0`, the POM of `ember-page-actions` names `-merge`, and no POM the
   unpublished test kit, demos, profiles or the integration harness.
4. **Upload.** The script zips the staging and uploads it as `com.anjunar:scala-ee-ui-ember:3.4.0`; with
   `-SkipPublishSigned` it does not sign again.

   ```powershell
   .\scripts\publish-central.ps1 -SkipPublishSigned
   ```

   Central often stays in PUBLISHING longer than the script's 15 minutes of polling: a timeout is no failure. Check
   the deployment in the Portal and never upload twice.
5. **Check from Central.** With an empty cache, in a scratch project:
   `"com.anjunar" %% "scala-ee-ui-ember-odt" % "3.4.0"` and `"com.anjunar" %% "scala-ee-ui-ember-templates" % "3.4.0"`
   on the JVM, `"com.anjunar" %% "scala-ee-ui-ember-autocorrect" % "3.4.0"` in a Scala.js project, resolve.
6. **Tag and push.** The tag goes on the release commit of step 2, and the branch is pushed with it, not `master`:

   ```powershell
   git tag -a v3.4.0 -m "scala-ee-ui-ember 3.4.0"
   ```

   ```powershell
   git push origin release/3.4.x v3.4.0
   ```

7. **GitHub release** `v3.4.0`, marked latest: mail merge, compare documents, AutoCorrect, Restrict Editing, ODT and
   the template gallery (link MIGRATION-3.4.md).
8. **After the release.** Back to `master` (`git -c core.autocrlf=false switch master`, after `sbt --client shutdown`),
   which stays at `3.5.0-SNAPSHOT`; the release commit is not merged into it. TASTy-MiMa keeps 3.0.0 as its baseline
   for 3.x (plan 6.2), with the latest 3.x release beside it for what the next adds.

## If something goes wrong

* A failed upload before PUBLISHED: fix, clear the staging, sign again, upload again under the same version (nothing
  was published).
* After PUBLISHED, Central cannot be undone: a fix is 3.4.1, made on `release/3.4.x` and brought to `master`.
* A fix needed before the release goes onto `release/3.4.x` as a commit of its own before the release commit, and
  onto `master`; the base then is that commit, and the checks it needs are named with it.
