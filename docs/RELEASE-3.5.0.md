# scala-ee-ui-ember 3.5.0: the release

Released 2026-12-18, on the owner's word of that day. 3.5.0 is the first 3.x on Maven Central: it was
proposed to the owner as the one to publish, and 3.0.0 to 3.4.0, whose checklists ([3.0.0](RELEASE-3.0.0.md), [3.1.0](RELEASE-3.1.0.md),
[3.2.0](RELEASE-3.2.0.md), [3.3.0](RELEASE-3.3.0.md), [3.4.0](RELEASE-3.4.0.md)) wanted each released before the next,
were not published. 3.5.0 has all they have. The base is `ce819f3` on `master`; the release commit and the tag `v3.5.0`
follow it there, without a release branch.

## What 3.5.0 is

3.4 with the ribbon (RB1 to RB5), the handles of pictures and tables (WL11), Ember's words in more languages and a theme
of the application's own on JavaFX. It adds to 3.4 and breaks nothing an application calls
([MIGRATION-3.5.md](MIGRATION-3.5.md)); from 2.1.0 it is the major step of [MIGRATION-3.0.md](MIGRATION-3.0.md).

| | 2.1.0 | 3.5.0 |
| --- | --- | --- |
| Artifacts | 52, `com.anjunar:scalajs-ember-<module>` | 109, `com.anjunar:scala-ee-ui-ember-<module>` |
| Built on | Scala 3.9.0, Scala.js 1.23, Scala EE UI 1.1.0 | Scala 3.9.0, Scala.js 1.23, Scala EE UI 1.1.0, OpenJFX 25.0.5.1 |
| Java | 23 or later for the JavaFX modules | the same |

## Checks

* At `ce819f3`, in a clean clone: `scalafmtCheckAll`, and `testFull` with every module on both rows and the JavaFX suites:
  5,618 tests passed, none failed, one cancelled as before (the page timing run, which wants its switch).
* The CI at `ce819f3`: the Scala job, the browser suite in Chromium, Firefox and WebKit, the boundaries, the corpora,
  the benchmarks and the Pages build.
* Before it, the gates of WL11 and of RB4 (WORD-LEVEL-PLAN.md, appendix X; RIBBON-PLAN.md, E.10) with the DOCX corpus and
  TASTy-MiMa against 3.3 and 3.4. They did not run again for the three commits after `69cc754` (the themes and
  `ember-languages`).
* The staging: 109 modules, each with the jar, the sources jar, the javadoc jar and the POM, each signed; no POM names a
  snapshot.

**Not checked:** Microsoft Word, which is not on this machine: the open points of the checklists before stand. The words of
fourteen languages were not read by native speakers.

## After the release

`master` goes on as `3.6.0-SNAPSHOT`. What an application of 3.x may rely on starts here: TASTy-MiMa takes 3.5.0 as the
baseline of 3.x, in place of 3.0.0. Central published it as deployment
`dadf4ac3-1e4a-4ee9-bb66-150f6397c896`. Once published, Central cannot be undone: a fix is 3.5.1.
