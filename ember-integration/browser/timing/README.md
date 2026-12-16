# Timing runs

The runs here time what the plan's targets name (docs/WORD-LEVEL-PLAN.md, 5.7.9) and are not part of the suite:
they judge milliseconds, which a loaded machine changes. Run them alone, one engine after the other, with
nothing else busy.

`page-timing.spec.mjs` (WL5.6) types in a document of 300 pages and more in the Word profile's editor with pages,
the toolbar, the status bar and the ruler: in a paragraph on one page in the middle, and on both pages of a
paragraph across an edge. Each keystroke is timed inside the page (the key's task and the frame that shows it);
the median of each row must stay within a frame of 16.7 ms. In WebKit the key's task is judged alone: its frame
clock ticks every 30 ms under automation, so its frame tells nothing of the key (appendix F, D-WL118). A last
row types the same text in the flow view as a baseline, not judged. The results go to
`target/ember-page-timings.jsonl`.

The JavaFX run times each key from its event to the end of the layout pulse that shows it. That total holds the
wait for the toolkit's next pulse, which runs on a clock of its own: half a frame on average, and with one key
every 20 ms it locks to a phase, so that the same build measured a median of 11 ms in one run and 19.5 ms in the
next. Judged is the key's work, as in the browsers: the handler of its event, what the handler left in the event
queue (a task queued behind it measures that, about 0.04 ms), and the layout of the pulse (D-WL124). The total is
recorded beside it.

## The processor kept awake (D-WL117)

Typing is a light load in bursts: a few milliseconds for a key, then nothing until the next. Under the balanced
power plan of the reference machine the processor saves power between the bursts, and a key then takes up to
twice as long as the same work with the processor awake: in Firefox 16 to 19 ms against 7 to 9 ms, in Chromium
about a third more (F-WL5P-4). The runs therefore keep one efficiency core busy while they last:
`EMBER_TIMING_AWAKE` names it as an affinity mask, and `awake.setup.mjs` starts `keep-awake.mjs` there, which
ends with the run. The mask is recorded with the results.

## On the reference machine

A hybrid processor: performance cores 0 to 15 (`FFFF`), efficiency cores 16 to 27. Under the load-run lock
(`LOADRUN.lock` beside the repositories, announced), the browsers on the performance cores, core 27 kept awake:

```powershell
cmd /c "start /b /wait /affinity FFFF cmd /c set EMBER_FIREFOX_CHANNEL=moz-firefox^&^& set EMBER_TIMING_AWAKE=8000000^&^& npx playwright test -c timing.config.mjs --reporter=line"
```

`EMBER_TIMING_SECTIONS` changes the document's size (default 300 sections of about a page).

The JavaFX run is `FxPageTimingSpec` in `ember-fx-document-control`. Its switch goes to ScalaTest, as sbt on
Windows takes no quotes in a `set` of system properties; the same lock, and `keep-awake.mjs` started on core 27
for the shell of the run (`start /b /affinity 8000000 node timing/keep-awake.mjs <the shell's process id>`). The
test runs in the sbt server's JVM: for the run it goes onto the performance cores
(`(Get-Process -Id <id>).ProcessorAffinity = 0xFFFF`, the id from `sbt --client "eval java.lang.ProcessHandle.current.pid"`)
and back to all of them afterwards:

```powershell
sbt --client "ember-fx-document-control/testOnly ember.editor.fxdocumentcontrol.FxPageTimingSpec -- -Dember.timing=true"
```

`-Dember.timing.paragraphs=<n>` changes its size (default 3,000 paragraphs, about 300 pages). Its results go to
`ember-fx-document-control/target/ember-fx-page-timings.jsonl`.
