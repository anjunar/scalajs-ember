# scala-ee-ui-ember-icons

The icons of Ember's ribbon: 138 drawings as path data, the same for the browser and for JavaFX. They are a subset of
**Material Symbols** (Outlined, weight 400), copyright Google LLC, under the Apache License 2.0, taken unchanged from
the npm package `@material-symbols/svg-400` 0.51.0. [`NOTICE`](NOTICE) and
[`LICENSE-Apache-2.0.txt`](LICENSE-Apache-2.0.txt) are in the published jars.

| | |
| --- | --- |
| sbt ID | `ember-icons` (JVM row `ember-iconsJVM`) |
| Artifact | `com.anjunar:scala-ee-ui-ember-icons` |
| Platforms | Scala.js (`_sjs1_3`) and JVM (`_3`) |
| Scala package | `ember.editor.icons` |
| Production dependencies | `scala-ee-ui-ember-toolbar-core` |

This is phase RB1 of [the ribbon's plan](../docs/RIBBON-PLAN.md) (section 5.7).

`EmberIcons` is an `IconSet` (`ember-toolbar-core`): `shape("format_bold")` answers the path and its view box. An
application names it in the ribbon's options; one that does not, links none of it. Its own icons go over the set with
`own.orElse(EmberIcons)`.

## The data and its generator

[`icons.json`](icons.json) holds the path data with the package, version and tarball integrity it came from. The Scala
source is written from it and checked in; nothing is fetched at build time or at run time:

```sh
node ember-icons/generate.mjs          # writes EmberIconPaths.scala
node ember-icons/generate.mjs --check  # fails where the source differs
```

`tools/test/icons.test.mjs` runs the check, and a test of the JVM row compares every drawing with the data.
