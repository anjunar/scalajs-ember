# scalajs-ember 2.1.0: release checklist

Prepared 2026-12-15 with FX6 of the [JavaFX plan](JAVAFX-PLAN.md). The owner gave the go for the release the same
day ("jupp"); on it, steps 1 to 7 of "The owner's steps" are carried out from this commit. Step 8, the docs site, is
another repository's.

## What 2.1.0 is

The 2.0 editor, unchanged for Scala.js users, plus the headless modules on the JVM and an editor on JavaFX with Scala
EE UI (Q-FX2 of the plan: one release, 2.1.0).

| | 2.0.0 | 2.1.0 |
| --- | --- | --- |
| Artifacts | 20 (`_sjs1_3`) | 52: the same 20, 16 more `_sjs1_3` and `_3` of 8 new cross modules, 11 `_3` rows of existing modules, 5 JavaFX modules |
| JS API | | unchanged against 2.0.0 (TASTy-MiMa, appendix I of the plan): additive only, moved types keep their packages |
| Built on | Scala 3.9.0, Scala.js 1.23, Scala EE 1.1.0 | the same; the JavaFX modules also on `scala-ee-ui-javafx`, `-javafx-controls`, `-forms` 1.1.0 (all on Maven Central) and OpenJFX 25.0.5.1 |
| Java | | **23 or later for the JavaFX modules** (OpenJFX 25's classes are Java 23 class files); the rest as 2.0.0 |

New artifacts (sbt ID, artifact `com.anjunar:<id>_sjs1_3` or `_3`):

* JVM rows of `core`, `rich-text`, `list`, `link`, `image`, `code`, `table`, `history`, `json`, `html`, `markdown`.
* New cross modules, both rows: `standard-formats`, `input`, `input-support`, `view`, `clipboard-core`, `forms-core`,
  `toolbar-core`, `control-core`.
* JavaFX, JVM only: `fx`, `fx-standard`, `fx-input`, `fx-toolbar`, `fx-control`.
* Not published: `ember-fx-testkit`, `ember-fx-spike`, `ember-fx-demo`, `scalajs-ember-demo`,
  `scalajs-ember-integration`, the three `scalajs-ember-profile-*`.

## Checks that are done (on the FX6 commit)

The evidence is in the plan's appendices C to J.

* All suites on both rows and on the FX thread, in a fresh clone (`sbt --server clean "Test/testOnly *"
  editorMetadata`), `tools/verify-editor-boundaries.mjs`, `scalafmtCheckAll`.
* The browser suite in Chromium, Firefox and WebKit (939 tests, the count of 2.0.0).
* TASTy-MiMa against 2.0.0 for every JS row (a scratch harness outside the repository, as appendix C describes).
* The POMs: the JavaFX modules name OpenJFX's platform-neutral artifacts only (no `win` classifier, as Scala EE UI
  1.1 does) and not the unpublished test kit; Scala EE UI at 1.1.0.
* The demo starts (`sbt ember-fx-demo/run`) and the owner's hand test of FX4 passed (Word interop untested, no Word
  on the machine).

## Decided

* **`FxForm` ships in 2.1.0** (Q-FX6 of the plan, decided 2026-12-15: "Ja, mit 2.1.0 veröffentlichen"). Scala EE UI
  has no JavaFX form (XR-FX4, section 7 of the plan), so `ember-fx-control` brings the smallest one, `FxForm` and
  `FxForm.FormContext`, as public API. When Scala EE UI gets its own, `FxForm` forwards to it or is deprecated: a
  follow-up after 2.1.0, not a reason to wait.

## Open at the release

* **The owner's hand test of the JavaFX demo** (appendix J.4 of the plan) was not confirmed before the release. The
  owner gave the go for the release on 2026-12-15 ("jupp") without it; findings from it go into 2.1.1.
* **CI on Java 25: green.** `verify` on `a32f549` (run 49551285769, 2026-12-15): `scala`, `browser`, `pages` and
  `deploy` passed. 2,724 tests passed and 119 JavaFX tests were cancelled for want of a display, as intended; sbt's
  summary `passed: total 175`.

## The owner's steps

In order. PowerShell, not Git Bash: in Git Bash sbt finds the MSYS `gpg` without the key.

1. **Push and watch the CI.** `master` holds the FX0 to FX6 commits, not pushed. After `git push`, every job of
   `verify` should be green on Java 25. A push to `master` also deploys the browser demo to GitHub Pages (job
   `deploy`), as it did for 2.0.0.
2. **Version.** In `build.sbt`, line 6: `version := "2.1.0-SNAPSHOT"` becomes `version := "2.1.0"`. In the same
   commit the READMEs:
   * 21 READMEs (the root one and those of the 2.0 modules) give `% "2.0.0"` as the version: it becomes
     `% "2.1.0"`.
   * 13 READMEs of new modules say `From 2.1.0, which is not released yet; until then sbt publishLocal ...`: that
     sentence goes.

   `git grep -n '"2.0.0"\|not released yet' -- '*README.md'` lists them. Commit it ("Release scalajs-ember
   2.1.0", as 2.0.0's commit was named). After 2.0.0 the version stayed until FX0 set `2.1.0-SNAPSHOT`; the next
   snapshot can wait the same way.
3. **Stage and sign.** `target\sona-staging` holds 1.0.4's staging (on Central since then); clear it, then sign:

   ```powershell
   Remove-Item -Recurse -Force target\sona-staging
   ```

   ```powershell
   sbt --server publishSigned
   ```

   Check the staging: 52 artifact directories under `target\sona-staging\com\anjunar`, each with the jar, the sources jar
   and the javadoc jar (empty), the POM, their `.asc` signatures and checksums. A JavaFX module's POM names
   `org.openjfx:javafx-controls:25.0.5.1` without a classifier and Scala EE UI at `1.1.0`.
4. **Upload.** The script zips the staging and uploads it; with `-SkipPublishSigned` it does not sign again.

   ```powershell
   .\scripts\publish-central.ps1 -SkipPublishSigned
   ```

   It publishes automatically (`-PublishingType USER_MANAGED` waits for the button in the Central Portal instead).
   Central often stays in PUBLISHING longer than the script's 15 minutes of polling: a timeout is no failure. Check
   the deployment in the Portal and never upload twice.
5. **Check from Central.** With an empty cache, in a scratch project:
   `libraryDependencies += "com.anjunar" %% "scalajs-ember-fx-control" % "2.1.0"` (JVM) and
   `"com.anjunar" %% "scalajs-ember-control" % "2.1.0"` in a Scala.js project (sbt 2's `%%` picks the row) resolve.
6. **Tag and push.**

   ```powershell
   git tag -a v2.1.0 -m "scalajs-ember 2.1.0"
   ```

   ```powershell
   git push origin master v2.1.0
   ```

7. **GitHub release** `v2.1.0`, as for `v2.0.0` (notes from the README and the plan: the JVM rows, the JavaFX editor,
   Java 23+ for it, the JS API unchanged); marked latest.
8. **Docs site.** `scala-ee-docs` names Ember 2.0.0 and has no page on the JavaFX editor yet: a separate change in that
   repository.

## If something goes wrong

* A failed upload before PUBLISHED: fix, clear the staging, sign again, upload again under the same version (nothing
  was published).
* After PUBLISHED, Central cannot be undone: a fix is 2.1.1.
