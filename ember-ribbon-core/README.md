# scala-ee-ui-ember-ribbon-core

The ribbon without a screen: its definition, and every decision the browser's and the JavaFX renderer must share.
A ribbon names the editor's items by id and says where each goes and in which form; it holds no command. So one
definition serves both platforms, the full editor and a mail composer, and an item an editor does not have takes its
control with it.

| | |
| --- | --- |
| sbt ID | `ember-ribbon-core` (JVM row `ember-ribbon-coreJVM`) |
| Artifact | `com.anjunar:scala-ee-ui-ember-ribbon-core` |
| Platforms | Scala.js (`_sjs1_3`) and JVM (`_3`) |
| Scala package | `ember.editor.ribbon` |
| Production dependencies | `scala-ee-ui-ember-core`, `-toolbar-core` |

This is phase RB1 of [the ribbon's plan](../docs/RIBBON-PLAN.md) (sections 5, 7 to 10).

## Overview

| Type | Role |
| --- | --- |
| `Ribbon`, `RibbonTab`, `RibbonGroup`, `GroupLayout`, `Column` | The definition: tabs, groups, a group's arrangements from wide to narrow. Final classes with `with…` methods, so that they can gain members in 3.x |
| `Control`, `MenuEntry` | One item in one form: button, split button, menu, choice, field, colour, gallery, grid, stepper, check box |
| `RibbonContext`, `ContextSelect` | A contextual tab: while its predicate holds it is in the strip; when it is selected by itself; and the command that is the way out of it (`leave`), which a renderer binds to `Escape` and shows in the accent |
| `RibbonFragment`, `Place`, `RibbonMerge` | What a module or an application adds, where it goes, and the merge of all of them |
| `RibbonResolver`, `ResolvedRibbon`, `BoundControl` | The definition bound to an editor's items: what a renderer draws. What is not there is left out; a toolbar item no control places stands on a last tab "More" |
| `RibbonReport` | What could not be placed or bound, as values: an application's tests assert that there is none |
| `RibbonScaling`, `SingleLine` | Which layout each group takes at a width, and what one line shows: pure functions of the measured widths |
| `RibbonLook`, `LineForm` | Classic ribbon or single line, mouse or touch, for a width: the application's mode before the user's choice before the width; and what a control is in the line |
| `FocusGrid` | Where the arrow keys go in the panel, by geometry |
| `KeyTips`, `KeyTipSession` | Names of one or two keys for the controls of a tab, none the beginning of another, and typing them |
| `RibbonContexts`, `RibbonModel`, `RibbonState` | Tabs as contexts come and go; the ribbon of one editor as both renderers hold it, with the way out of the contexts that hold (`leave`) and the one line that tells of the tabs that appeared (`announcement`); what it remembers, as a text an application stores |
| `MenuLines`, `PopupPlacement`, `RibbonLabels`, `Palette`, `Symbols` | An open menu's lines, where a popup stands, how a label breaks, the swatches' colours, the symbols |
| `RibbonPrinter` | A resolved ribbon as text, for a golden file |

## A definition

```scala
import ember.editor.ribbon.*

val fragment = new RibbonFragment().withTabs(
  new RibbonTab(
    "file",
    "File",
    Vector(
      new RibbonGroup(
        "document",
        "Document",
        Vector(
          GroupLayout.of(
            Column.Tall(new Control.Button("open", ControlSize.Large)),
            Column.Tall(new Control.Button("save", ControlSize.Large))
          )
        )
      )
    )
  ) -> Place.First
)
```

`RibbonMerge.merge(fragments)` gives the ribbon, `RibbonResolver.resolve(ribbon, toolbarGroups, items)` binds it. The
Word profile's definition and the items it needs are in [`ember-actions`](../ember-actions/README.md)
(`DocumentRibbon`).
