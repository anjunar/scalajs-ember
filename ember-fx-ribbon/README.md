# scala-ee-ui-ember-fx-ribbon

The ribbon on JavaFX, in the place of the toolbar of a document editor
([`ember-fx-document-control`](../ember-fx-document-control/README.md)): the twin of
[`ember-ribbon`](../ember-ribbon/README.md), over the same model and the same definition
([`ember-ribbon-core`](../ember-ribbon-core/README.md)). A width gives the same layouts on both platforms, a key tip the
same control.

| | |
| --- | --- |
| sbt ID | `ember-fx-ribbon` |
| Artifact | `com.anjunar:scala-ee-ui-ember-fx-ribbon` |
| Platforms | JVM (`_3`), JavaFX 25 |
| Scala package | `ember.editor.fxribbon` |
| Production dependencies | the JVM rows of `scala-ee-ui-ember-ribbon-core` and `-actions`, `-fx-document-control`, `-fx-input` |

These are phases RB3 to RB5 of [the ribbon's plan](../docs/RIBBON-PLAN.md) (sections 6.2, 6.4, 7 to 12 and 14): the
classic ribbon with its contextual tabs, the single line, and a ribbon of one tab with chips. `RibbonOptions.density` is
answered (the pseudo-class `touch`), but touch density's own sizes are not drawn yet.

## Switching it on

The ribbon is an addition of the editor. With it there is no toolbar in the scene graph.

```scala
import ember.editor.actions.{ActionText, DocumentViewOption, RibbonOptions}
import ember.editor.fxdocumentcontrol.{FxDocumentEditor, FxDocumentEditorOptions}
import ember.editor.fxpage.FxPageViews
import ember.editor.fxribbon.FxEditorRibbon
import ember.editor.icons.EmberIcons
import ember.editor.pageactions.{HeaderFooterActions, MailingsActions, PageActions, ReferenceActions}

FxDocumentEditor.documentEditor(
  None,
  FxDocumentEditorOptions(
    text = ActionText.German,
    view = DocumentViewOption.Page,
    pages = Some(FxPageViews.pages()),
    additions = Vector(
      PageActions,
      HeaderFooterActions,
      ReferenceActions,
      MailingsActions,
      FxEditorRibbon.addition(RibbonOptions().withIcons(EmberIcons))
    )
  )
)()
```

The options are those of the browser's ribbon (`RibbonOptions` of [`ember-actions`](../ember-actions/README.md)); `withTheme` is the
browser's alone, see below.

## Overview

| Member of `FxEditorRibbon` | Role |
| --- | --- |
| `FxEditorRibbon.addition(options)` | The addition for `FxDocumentEditorOptions.additions` |
| `FxEditorRibbon.of(editor)` | The ribbon of an editor, if it has one, once it is mounted |
| `node` | What stands above the document, with the style class `ember-ribbon` |
| `model` | The `RibbonModel`: the tabs, the selection, the state |
| `select(tab)`, `collapsed` | Selects a tab; leaves the tabs alone, as `Ctrl+F1` does |
| `enter()`, `focus()` | The focus into the ribbon, with key tips or to the control used last |
| `shownLook` | The mode and the density shown, as the width and the user's choice give them |
| `layouts`, `widths`, `line`, `lineMeasure`, `keyTips`, `shownKeyTips` | What is shown, for tests and diagnosis |
| `CommandKey`, `MenuKey`, `ValueKey`, `TabKey`, `GroupKey`, `ChipKey` | Properties of the nodes that name their item, for an application's tests |
| `SingleLine`, `Touch` | The pseudo-classes of the ribbon's node in the single line and at touch density |

**Look.** `ember-fx-ribbon.css` is the ribbon's user agent stylesheet, so that an application's own rules win. Its colours come
from Modena's looked-up colours: an application that sets `-fx-base` or `-fx-accent` on its root, a dark one included,
gets a ribbon that follows. Each is a looked-up colour of its own on `.ember-ribbon` to change (`-ember-ribbon-accent`,
`-ember-ribbon-panel`, ...). The measures are the design's at JavaFX's font of 12 px; with a clearly larger one they
grow.

**Focus.** A click never takes the focus from the document; only a text to type in does. `Alt` alone, `F10` and
`Alt+F10` enter with key tips, `F6` and `Ctrl+F6` walk document, ribbon, panes and status bar. `Alt` is told from `AltGr`,
`Alt+Shift`, `Alt+Tab` and a character typed by its number, and waits for nothing while an input method composes; in a
window with a `MenuBar`, plain `Alt` and `F10` stay the menu bar's.

**Contextual tabs.** As in the browser: Table, Picture and Header & Footer stand after the fixed tabs while their
context holds, in the accent until selected; Header & Footer is selected on entering, and its Close button, `Escape` in
the document and a click in the body lead back to the body and to the tab one came from. A tab that appears is brought
into sight in a narrow strip. JavaFX has nothing that makes a screen reader speak by itself, so a tab appears silently
here.

**The single line and one tab.** As in the browser: below 960 px of its own width (`RibbonMode.Auto`), or always with
`RibbonMode.SingleLine`, one line of 44 px under the strip, the groups' essentials, an arrow per group, "…" for what has no
room; the ribbon's menu at the strip's end chooses the mode and holds "Show Tabs Only". A ribbon of one tab, such as the mail
composer's (`DocumentRibbon.mail`), is always the line, without strip and menu, and a context that holds is a chip at its
end. A strip too narrow for its tabs has a scroll button at each end where tabs are out of sight; the wheel scrolls it too.

**Popups** are JavaFX popups with the ribbon's own look, placed inside the screen by the browser's rule and never over the
control that opened them. A press beside one closes it and reaches what it is on.

**Dialogs.** Insert Link and Edit Link, Picture from Address, Alt Text, Insert Table and Table Properties are forms of
[`ember-actions`](../ember-actions/README.md), shown by the editor as its font dialog is (`FxFormDialog`): window-modal,
`Enter` applies, `Escape` cancels, what cannot be read stays with its reason, and the focus goes back to the document.

A control that cannot be used stays in the order of the arrow keys and tells assistive technology that it is disabled;
it is not a disabled node of JavaFX, which would take no focus.

## Tests

`FxEditorRibbonSpec` (24, in a shown window, over a real editor): every control of every tab met with the arrow keys
against the golden list (`ember-ribbon-core/src/test/golden/word-ribbon-walk.de.txt`) that the browser's tests walk too,
the layouts at eleven widths against the solver for the fixed and the contextual tabs, popups at the screen's corners,
the focus, the keys with the sequences of `AltGr`, `Alt+Shift` and `Alt+Tab`, fields, contexts, a dark window.
`FxRibbonContextSpec` (3): a header left by its button, by `Escape` and by a click in the body, a table in a header, a
narrow strip. `FxRibbonDialogSpec` (5): the five dialogs, as the browser's tests do them. `FxRibbonLineSpec` (20): the
single line as the browser's `ribbon-line.spec.mjs` has it, the mail ribbon against its golden list, chips, a narrow strip.
Cancelled where there is no display. The module's suites run one window at a time (`FxRibbonFixture`): a window that shows
takes the focus from another's, whose popups then close.

## Related modules

- [`ember-ribbon`](../ember-ribbon/README.md) — the ribbon in the browser.
- [`ember-ribbon-core`](../ember-ribbon-core/README.md) — the definition and every decision.
- [`ember-icons`](../ember-icons/README.md) — the drawings.
- [`ember-fx-demo`](../ember-fx-demo/README.md) — the Word tab shows it, with a File tab of the application; the E-Mail
  tab shows the mail ribbon.
