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

These are phases RB3 to RB5 of [the ribbon's plan](../docs/RIBBON-PLAN.md) (sections 6.2, 6.4 and 7 to 13): the classic
ribbon with its contextual tabs, the single line, and a ribbon of one tab with chips. The phone's command sheet is a later
phase. `RibbonOptions.density` is answered (`Auto` never gives a touch screen the classic ribbon), but touch density's own
sizes are not drawn yet.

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
| `shownLook` | The mode and the density shown, as the width and the user's choice give them |
| `layouts`, `widths`, `line`, `lineMeasure`, `keyTips`, `message` | What is shown, for tests and diagnosis |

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

**Contextual tabs.** While the caret is in a table, a picture is selected or a header or footer is edited, a tab for it
stands after the fixed ones, in the accent until it is selected. Table and Picture take no tab away; a double click on a
picture opens its tab. Header & Footer is selected on entering, and its Close button, `Escape` in the document and a click
in the body all lead back to the body and to the tab one came from. A tab that appears is brought into sight in a strip too
narrow for its tabs, and a screen reader hears of it in one polite line, which stays six seconds. An application's own
context is a `RibbonContext(id, active, select, leave)` of a tab in a fragment: `leave` names the command that is the
way out, which `Escape` runs and the panel shows in the accent.

**The single line.** Below 960 px of its own container (`RibbonMode.Auto`), or always with
`RibbonMode.SingleLine`, the ribbon is the strip over one line of 44 px: each group's essentials in the order of its
widest layout, a small arrow that opens the whole group, and "…" for the groups the line has no room for, each under its
name. The ribbon's menu at the strip's end chooses Automatic, Classic or Single line and holds "Show Tabs Only"
(`Ctrl+F1`); the user's choice is part of `RibbonState`, and a mode the application fixes leaves only "Show Tabs Only".
A strip too narrow for its tabs has a scroll button at each end where tabs are out of sight.

**One tab.** A ribbon of one tab, such as the mail composer's (`RibbonOptions().withBase(DocumentRibbon.mail)`), is always
the line, with no strip and no menu: the quick access items lead it, and a contextual tab whose context holds is a chip at
its end, in the accent, that opens the tab's groups.

**Popups** are native popovers, in the top layer, placed inside the viewport and never over the control that opened
them.

**Dialogs.** Insert Link and Edit Link, Picture from Address, Alt Text, Insert Table and Table Properties are forms of
[`ember-actions`](../ember-actions/README.md), shown as the editor shows its font dialog: a native modal `dialog`, in which
`Enter` applies, `Escape` cancels, and what cannot be read stays with its reason. The focus goes back to the document, and
while a dialog is open the document's selection stays painted. Their layout is the document editor's stylesheet's
(`ember-toolbar.css`, which a page with a document editor links).

**The clipboard's buttons.** Copy and Cut run the browser's own command, so that every format is written. Paste reads the
asynchronous clipboard: Chromium asks the user once, Firefox and Safari each time, and where it is refused the ribbon
says which keys paste.

## Tests

`ember-integration/browser/test/ribbon.spec.mjs`, in Chromium, Firefox and WebKit, through `RibbonFixtures`: every control
of every tab met with the arrow keys against the golden list
(`ember-ribbon-core/src/test/golden/word-ribbon-walk.de.txt`) that the JavaFX ribbon's tests walk too, the layouts at eleven
widths against the solver for the fixed and the contextual tabs, popups at the viewport's corners, the focus, the keys,
fields, the contexts' transitions (a header left by its button, by `Escape` and by a click in the body, a table in a
header, the announcement, a narrow strip), the five dialogs, the clipboard's buttons, forced colours.
`EMBER_RIBBON_WIDTHS=1` prints the measured widths. `ribbon-line.spec.mjs`: the line at a series of widths against
`SingleLine`, `Auto` and the ribbon's menu, the line's keys and key tips, the group's arrow and "…", popups that fit, the
mail ribbon of one tab against its golden list (`mail-ribbon-line.de.txt`), its chips, a strip too narrow for its tabs.

## Related modules

- [`ember-ribbon-core`](../ember-ribbon-core/README.md) — the definition and every decision.
- [`ember-icons`](../ember-icons/README.md) — the drawings.
- [`ember-fx-ribbon`](../ember-fx-ribbon/README.md) — the ribbon on JavaFX.
- [`ember-demo`](../ember-demo/README.md) — the Word page shows it, with a File tab of the application; the E-Mail
  page shows the mail ribbon.
