# scala-ee-ui-ember-ribbon

The ribbon in the browser, in the place of the toolbar of a document editor
([`ember-document-control`](../ember-document-control/README.md)): a strip of tabs over a panel of groups that follow
the width, split buttons, menus, colours, galleries, fields, contextual tabs for a table, a picture and a header, key
tips, and the whole of it by keyboard. It draws what [`ember-ribbon-core`](../ember-ribbon-core/README.md) decides;
[`ember-fx-ribbon`](../ember-fx-ribbon/README.md) draws the same on JavaFX.

| | |
| --- | --- |
| sbt ID | `ember-ribbon` |
| Artifact | `com.anjunar:scala-ee-ui-ember-ribbon` |
| Platforms | Scala.js (`_sjs1_3`) |
| Scala package | `ember.editor.ribbon` |
| Production dependencies | `scala-ee-ui-ember-ribbon-core`, `-actions`, `-document-control` |

This is phase RB3 of [the ribbon's plan](../docs/RIBBON-PLAN.md) (sections 7 to 13): the classic ribbon. The single line for
narrow places and the phone's command sheet are later phases; `RibbonOptions.mode` and `density` name them already,
and the classic ribbon is drawn for each.

## Switching it on

The ribbon is an addition of the editor. With it there is no toolbar in the page.

```scala
import ember.editor.actions.{ActionText, DocumentViewOption, RibbonOptions}
import ember.editor.documentcontrol.{DocumentEditor, DocumentEditorOptions}
import ember.editor.icons.EmberIcons
import ember.editor.page.PageViews
import ember.editor.pageactions.{HeaderFooterActions, MailingsActions, PageActions, ReferenceActions}
import ember.editor.ribbon.EditorRibbon

DocumentEditor.mount(
  container,
  None,
  DocumentEditorOptions(
    text = ActionText.German,
    view = DocumentViewOption.Page,
    pages = Some(PageViews.pages()),
    additions = Vector(
      PageActions,
      HeaderFooterActions,
      ReferenceActions,
      MailingsActions,
      EditorRibbon.addition(RibbonOptions().withIcons(EmberIcons))
    )
  )
)
```

The order of the additions does not matter. The definition is the Word profile's (`DocumentRibbon.word` of
[`ember-actions`](../ember-actions/README.md)) with the fragment of every addition that is a `RibbonAddition`: the Layout, References and
Mailings tabs come with the page module's additions, the Review tab with the review's. Without
[`ember-icons`](../ember-icons/README.md) the ribbon looks for the ligatures of an icon font named
`Material Symbols Outlined` or `Material Icons` on the page.

`RibbonOptions` also hold what the application adds or changes (`withFragments`, `withCustomize`, such as a File tab of
its own, which the demo has), the colours (`withTheme`: light, dark, or as the system prefers), whether `Alt+F10` shows
key tips, what becomes of a picture file the user chooses (`withPictures`), and the ribbon's memory: `withOnState` hands a
`RibbonState` to store, `withState` starts with one.

## Overview

| Member of `EditorRibbon` | Role |
| --- | --- |
| `EditorRibbon.addition(options)` | The addition for `DocumentEditorOptions.additions` |
| `EditorRibbon.of(editor)` | The ribbon of an editor, if it has one |
| `EditorRibbon.css`, `install(document)` | The stylesheet. The ribbon puts it into the head itself, before the page's, so that the page's rules win |
| `model` | The `RibbonModel`: the tabs, the selection, the state |
| `select(tab)`, `collapsed` | Selects a tab; leaves the tabs alone, as `Ctrl+F1` does |
| `theme` | The colours, for an application that has a switch of its own |
| `enter()`, `focus()` | The focus into the ribbon, with key tips or to the control used last |
| `layouts`, `widths`, `keyTips`, `message` | What is shown, for tests and diagnosis |

A page whose content security policy refuses styles written by scripts links `ember-ribbon.css`, a file of the jar,
with the id `ember-ribbon-styles`; the ribbon then writes nothing.

**Look.** The colours are custom properties on `.ember-ribbon` (`--ember-ribbon-accent`, `-panel`, `-ink`, ...); lengths
are `rem`, so that the ribbon grows with the page's text. Forced colours keep every state apart. The markup's
classes are `ember-ribbon__…`; buttons name their item in `data-command`, openers of a popup in `data-menu`, tabs in
`data-tab`.

**Focus.** A click never takes the focus from the document; only a text to type in does, and while it has it the
selection stays visible as a painted decoration. `Alt+F10` enters with key tips, `Ctrl+F6` walks document, ribbon, panes
and status bar, the arrow keys go by what is on the screen, `Enter` runs and gives the focus back, `Escape` goes back one
step. `Alt`, `F10` and `F6` stay the browser's.

**Popups** are native popovers, in the top layer, placed inside the viewport and never over the control that opened
them.

**The clipboard's buttons.** Copy and Cut run the browser's own command, so that every format is written. Paste reads the
asynchronous clipboard: Chromium asks the user once, Firefox and Safari each time, and where it is refused the ribbon
says which keys paste.

## Tests

`ember-integration/browser/test/ribbon.spec.mjs`, in Chromium, Firefox and WebKit, through `RibbonFixtures`: every control
of every tab met with the arrow keys against the golden list
(`ember-ribbon-core/src/test/golden/word-ribbon-walk.de.txt`) that the JavaFX ribbon's tests walk too, the layouts at eleven
widths against the solver, popups at the viewport's corners, the focus, the keys, fields, contexts, the clipboard's
buttons, forced colours. `EMBER_RIBBON_WIDTHS=1` prints the measured widths.

## Related modules

- [`ember-ribbon-core`](../ember-ribbon-core/README.md) — the definition and every decision.
- [`ember-icons`](../ember-icons/README.md) — the drawings.
- [`ember-fx-ribbon`](../ember-fx-ribbon/README.md) — the ribbon on JavaFX.
- [`ember-demo`](../ember-demo/README.md) — the Word page shows it, with a File tab of the application.
