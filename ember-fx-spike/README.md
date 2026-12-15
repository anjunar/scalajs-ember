# ember-fx-spike

Spike S-FX1 of [the JavaFX plan](../docs/JAVAFX-PLAN.md): a throwaway JavaFX editor over Ember's `EditorSession`, on
Scala EE UI's JavaFX DSL. One `TextFlow` per paragraph, one `Text` per run, the caret and the selection as an overlay
`Path`, keys and input methods turned into `ember-input` intents. Not published and not part of the root build.

```
sbt --server "ember-fx-spike/run"
sbt --server "ember-fx-spike/run --paragraphs 10000"
sbt --server "ember-fx-spike/run --check"
sbt --server "ember-fx-spike/run --paragraphs 10000 --bench --out target/s-fx1.txt"
sbt --server "ember-fx-spike/test"
```

Options: `--paragraphs N` (default 1,000), `--no-cull` (every flow visible), `--check` (scrolls by the scroll bar
and the wheel, clicks and types, and checks after each step that the viewport shows text; prints the checks and
closes), `--bench` (types, splits, joins, composes and scrolls by itself, then the same checks, prints a table and
closes), `--out FILE`, `--pulse-log` (JavaFX's per-frame log), `--width W`, `--height H`.

The tests fork their own JVM. `ViewportSpec` opens a window (JavaFX 25 has no headless platform) and is cancelled
where no display is available.

What to try by hand, what was measured and what was found: appendix F of the plan.
