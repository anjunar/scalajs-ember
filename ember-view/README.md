# scalajs-ember-view

The keyed projection of an Ember document onto the view nodes of one surface, without the surface. The algorithm is
the one `ember-ui`'s `DocumentProjection` has had since 1.0 -- one view per node, kept across commits, text splices
instead of rebuilt runs, moves that keep the view, a precise list of what each commit touched -- moved into a
headless module so that the browser view and the JavaFX view ([`ember-fx`](../ember-fx/README.md)) share it.

| | |
| --- | --- |
| sbt ID / artifact | `scalajs-ember-view` (JVM row: sbt ID `scalajs-ember-viewJVM`) |
| Platforms | Scala.js (`_sjs1_3`) and JVM (`_3`) |
| Scala package | `ember.editor.view` |
| Production dependencies | `scalajs-ember-core` |

## Overview

| Type | Role |
| --- | --- |
| `KeyedProjection[V, G]` | The engine: `mount`, `apply(commit)`, `rebuild`, `refresh`, `viewFor` |
| `ProjectionBackend[V, G]` | What a surface provides: create and update a view, keyed child groups, transfers, text splices |

`V` is the surface's view type (a Scala EE UI component in the browser, an `FxView` on JavaFX), `G` its keyed group
of child views. A commit is applied in a fixed order: containers that appear, views that move between parents, text
splices, reordered child lists, updated nodes (updated in place when the backend accepts them, replaced otherwise),
removed nodes, and last `applied` with every node the commit touched.

A backend may own the subtree of a view (`ownsSubtree`): the engine then keeps no view and no group below it and
calls `refreshSubtree` once per commit that touches anything inside. The JavaFX text blocks do so -- a paragraph's
runs, marks, links and inline atoms are drawn by one `TextFlow` -- while the browser backend owns none.

Two entry points beyond the browser's needs, for views that are not one flow of top-level blocks (XT-WL2 of the
word-processor plan):

- `mount(document, at = Some(nodeId))` mounts the subtree of one node, for a surface that shows part of a document
  (one page, one table cell);
- `refresh(nodes)` brings the views of the given nodes up to date without a change set, for a surface whose view of
  a node depends on more than the node (a page break moved, a theme changed).

The browser's public API does not change: `DocumentView`, `DocumentProjection` and their `private[ui]` signatures
are the same as in 2.0.0, and TASTy-MiMa finds `scalajs-ember-ui` compatible with 2.0.0.

## Installation

The module exists from 2.1.0, which is not released yet; until then `sbt publishLocal` in this repository provides
`2.1.0-SNAPSHOT`. An application does not depend on it directly: `scalajs-ember-ui` and `scalajs-ember-fx` bring it.

```scala
libraryDependencies += "com.anjunar" %% "scalajs-ember-view" % "2.1.0"
```

## Tests

```bash
sbt --server "scalajs-ember-view/Test/testOnly *" "scalajs-ember-viewJVM/Test/testOnly *"
```

`KeyedProjectionSpec` drives the engine with a backend of plain objects, on both platforms: build order, a splice
without a rebuild, a move into a new container that keeps the view, removal, replacement, rebuild, owned subtrees,
mounting at a node and refreshing without a change set. The browser's projection cases run against the real DOM in
[`ember-integration`](../ember-integration/README.md) (`projection.spec.mjs`); the JavaFX ones in
[`ember-fx-standard`](../ember-fx-standard/README.md).

## Related modules

- [`ember-ui`](../ember-ui/README.md) — the browser backend.
- [`ember-fx`](../ember-fx/README.md) — the JavaFX backend.
