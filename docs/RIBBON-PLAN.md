# Ember's ribbon: concept and design for the browser, JavaFX and phones

| | |
| --- | --- |
| Status | Draft 0.4 (2026-12-18). **RB1 to RB5 are built.** RB4, the single line, a ribbon of one tab with its chips and the mail composer, was built on the local branch `rb4`, which took in `master` at `95e6eed` (WL11) in its middle and placed WL11's commands, and was gated at its tip (E.10, E.11). That tip is what `master` is fast-forwarded to, locally, where it still stands at `95e6eed` with a clean tree. Nothing is pushed or released. Appendix E is the build log: what was built, the gates' numbers, the answers to the questions of 19.1 and 19.2, decisions and findings. Where the build proved the text wrong it is corrected and points there; RB6, the phone, is still a proposal, and so are touch density's own sizes (F-RB36). One question is open with the owner: whether the ribbon's dialogs and popups go onto Scala EE UI's viewport (Q-RB5). The visual design is on the design canvas "Ember Ribbon" (section 12). |
| Subject | the repository `anjunar/scala-ee-ui-ember`, checked out in `scala-ee/scala-ee-ui-ember`, branch `master`, version 3.4.0-SNAPSHOT when the plan was written and 3.5.0-SNAPSHOT since the merge. Code read at `ed69322` (WL10, mail merge). `master` stood at `cd0ff59` when draft 0.1 was finished; a diff showed that the commits between change none of the modules read for it. |
| Platform under it | `scala-ee/scala-ee-ui` 1.1: browser, server-side rendering and JavaFX (OpenJFX 25) |
| Toolchain | Scala 3.9.0, sbt 2.1.2, Scala.js 1.23 |
| Requested by | Patrick, 2026-12-17: "Bitte einmal die Toolbar in JavaFX und in Javascript konzipieren. […] Wir brauchen ein richtig gutes Design für die Ribbon bar in Java FX und in JavaScript", and the same day: "Was machen wir mit dem Handy? Wie kann man dort eine Toolbar konzipieren?" |
| Constraints | additive in 3.x (TASTy-MiMa stays clean); one definition for both platforms; headless first; the mail profile pays nothing |
| Names and IDs | the types, modules and commands of RB1 to RB5 are in the code; those of RB6 are proposals. Phases `RB…`, spikes `S-RB…`, decisions taken here `D-RB…`, questions for the owner `Q-RB…`, cross-repository items `XR-RB…`, requests to the Word-level track `XT-RB…` |

## Contents

- [1. Result in one page](#1-result-in-one-page)
- [2. What exists today](#2-what-exists-today)
- [3. Goals, non-goals, principles](#3-goals-non-goals-principles)
- [4. Anatomy and vocabulary](#4-anatomy-and-vocabulary)
- [5. The model](#5-the-model)
- [6. The ribbon of the Word profile](#6-the-ribbon-of-the-word-profile)
- [7. Scaling](#7-scaling)
- [8. Modes and density](#8-modes-and-density)
- [9. Keyboard, focus and key tips](#9-keyboard-focus-and-key-tips)
- [10. Popups](#10-popups)
- [11. Accessibility](#11-accessibility)
- [12. Visual design](#12-visual-design)
- [13. The browser's renderer](#13-the-browsers-renderer)
- [14. The JavaFX renderer](#14-the-javafx-renderer)
- [15. Phones](#15-phones)
- [16. Into the editors](#16-into-the-editors)
- [17. Modules](#17-modules)
- [18. Phases](#18-phases)
- [19. Spikes](#19-spikes)
- [20. Risks](#20-risks)
- [21. Other repositories, the Word-level track](#21-other-repositories-the-word-level-track)
- [22. Decisions taken here](#22-decisions-taken-here)
- [23. Questions for the owner](#23-questions-for-the-owner)
- [Appendix A. The items](#appendix-a-the-items)
- [Appendix B. Icons beyond the items'](#appendix-b-icons-beyond-the-items)
- [Appendix C. Key tips](#appendix-c-key-tips)
- [Appendix D. Sources](#appendix-d-sources)
- [Appendix E. Build log](#appendix-e-build-log)
- [Drafts](#drafts)

## 1. Result in one page

**The ribbon is a second presentation of the action model Ember already has, not a second set of commands.**
Every command of the Word profile is a `ToolbarItem` with an id, a label, a state and what it does
(`ember-toolbar-core`), and the browser's toolbar and the JavaFX one already draw the same items. A ribbon
needs one thing more: where an item goes and in which form. That is a small, cross-built description, the
**ribbon definition**: tabs, groups in a tab, and controls in a group that name items **by id** and say how they
look (large button, split button, menu, segmented choice, field, colour button, gallery, grid picker, stepper,
check box). The definition, the rule by which groups shrink, the keyboard model and the key tips are pure code
in one headless module, tested on the JVM and in Scala.js. Two thin renderers draw it: `EditorRibbon` for the
browser and `FxEditorRibbon` for JavaFX. A phone gets a third presentation from the same definition.

What this gives:

1. **One ribbon, three presentations.** The classic three-row ribbon for a wide window, a single-line ribbon
   for a narrow one, for tablets and for the mail composer, and on a phone a quick bar above the on-screen
   keyboard with a command sheet that takes the keyboard's place (section 15). All three read the same tabs,
   groups and items.
2. **Seven tabs and three contextual ones** from the items that exist today: Home, Insert, Layout, References,
   Mailings, Review, View, and Table, Picture, Header & Footer while the selection is in one (section 6). The
   82 items that exist are placed (one, a table of 3 × 3 at once, gives way to a grid picker); 35 are missing
   and listed, most of them thin actions over commands that exist (cut, copy and paste as buttons, link,
   picture, page break, table tools, zoom and view switches).
   The contextual tabs close D-WL56 (table properties and Word's table tabs "wait for the ribbon") and D-WL174
   (a contextual tab for headers and footers).
3. **Scaling as a pure function.** Each group has two to four layouts from wide to narrow and, last, a single
   button that opens the group as a popup. A solver picks one layout per group for the width there is, from
   widths the platform measured once. The same width always gives the same ribbon, on both platforms, and the
   function is tested without a screen (section 7).
4. **A keyboard model on both platforms**: the tab strip and the panel are two Tab stops with arrow keys
   inside, `Ctrl+Left` and `Ctrl+Right` step by group, key tips name every control, `Esc` gives the focus back
   to the document. On JavaFX the ribbon answers `Alt`, `F10`, `F6` and `Ctrl+F1` as Word does. In the browser
   `Alt` belongs to the browser, so the ribbon answers `Alt+F10` and `Ctrl+F6`, as rich text editors and Word
   for the web do (section 9).
5. **Its own look.** The ribbon takes the demo's warm paper, ink and one accent, drawn as a notebook tab over a
   calm panel, with icons from one family. It is not a copy of Office's ribbon and uses none of its assets. The
   colours are tokens: light, dark and high contrast in the browser, and on JavaFX colours derived from Modena
   so that an application's theme carries over (section 12).
6. **Additive.** The toolbar, the menu toolbar, the floating toolbar and the Markdown control stay as they are.
   The ribbon is switched on by an addition in the editor's options, the way the page module and the review
   are; no case class of 3.x gains a field (section 16). An application that does not ask for it pays nothing:
   its Scala.js bundle links none of it, the mail profile's included, and on the JVM it is one small headless
   jar on the class path.

**What it costs.** Five new modules (two of them cross-built), 35 new items, an icon set of 138 drawings (134 until RB4, E.11), and
three spikes before the build, of which the phone's is the one with open ends: a bar that follows
the on-screen keyboard, and commands while Android's keyboard composes a word (section 19). The build is seven
phases, RB0 to RB6, each on both platforms where both apply, and it lands as an additive minor after WL10
(section 18).

**What the owner decides** (section 23): whether a subset of Material Symbols ships as drawings in a module of
its own (Q-RB1, recommended), what the phone covers (Q-RB2), that the ribbon is opt-in in 3.x (Q-RB3), and
when the build starts (Q-RB4). For the local build all four were taken as recommended, and the owner has decided
one thing since: both Word demos show the ribbon only (D-RB23). A fifth question came from him on 2026-12-17 and is
open: whether the ribbon's dialogs and popups go onto Scala EE UI's viewport (Q-RB5).

**Where the phone stands.** Short answer to the owner's second question: a ribbon does not fit a phone, and
Word does not try either. The phone gets a bar of the commands one needs while typing, docked directly above
the keyboard, which changes with the selection (in a table it leads with the table's commands). Everything
else is one tap away in a sheet that slides in where the keyboard was, organised by the same tabs. Ember's
model keeps the selection while the keyboard is away, which is what makes that sheet safe. JavaFX has no phone
layout; it is not a target there.

## 2. What exists today

### 2.1 The action model

`ember-toolbar-core` (cross-built, package `ember.editor.toolbar`) describes an item once for both platforms:

| Type | What it is | Used for |
| --- | --- | --- |
| `ToolbarAction` | a command with `state: () => CommandState` and `activate`; `icon` is a Material Icons ligature name | bold, undo, insert footnote |
| `ToolbarChoice[A]` | one of a fixed set of options | alignment, line spacing, margins, orientation, page size, columns |
| `ToolbarValue[A]` | a value of an open range with `ValueKind.FontFamily`, `FontSize` or `Color` | font, size, text colour, highlight |
| `ToolbarGallery[A]` | entries with a `Preview` (font, size, colour, weight) | the style gallery |
| `ToolbarDialog` | opens a `DialogForm` (sections of text, choice, check and multi-line fields; `submit` or `actions`) | font, paragraph, page setup, find and replace, caption, cross-reference |
| `ToolbarGroup(label, items)` | a labelled group; it has no id | the toolbar's sections |
| `CommandState(enabled, pressed)` | `pressed` is `"true"`, `"false"` or `"mixed"` | toggles |

`ToolbarItem` is an open trait (`id`, `label`). Both toolbars skip an item kind they do not know, which is
what lets a new kind be added without a break (5.6).

Labels are keys: `ActionText` resolves them, English and German ship, an application overrides any of them.
Shortcuts are tables of `KeyChord`s (`DocumentInput` in `ember-actions`, read by both platforms); they are
partial functions and cannot be listed, so nothing today can tell a user which key an item has.

### 2.2 The two toolbars

| | Browser: `EditorToolbar` (`ember-toolbar`) | JavaFX: `FxEditorToolbar` (`ember-fx-toolbar`) |
| --- | --- | --- |
| Shape | one row that wraps; with groups, labelled sections ("ribbon mode", class `ember-ribbon-group`) | one Scala EE UI `ToolBar` |
| Narrow | below 640 px (`RibbonMobileQuery`) the sections become an accordion with one open | the tool bar's own overflow button |
| Keyboard | `role="toolbar"`, one roving Tab stop for the buttons; each field is a Tab stop of its own (D-WL41) | focus traversal of the tool bar |
| Focus | `mousedown` is prevented, so a click never takes the editor's focus | buttons are not focus traversable; `focusEditor` after a command |
| Fields | `ValueBox` (input with datalist), `ListBox` (select) | `FxValueBox`, `FxListBox` over `ComboBox` |
| Icons | a ligature in an icon font the host page loads | text labels; drawn glyphs for the four alignments only (`FxGlyphs`) |
| Dialogs | `FormDialog` through `EditorDialogHost` | `FxFormDialog` through `FxDialogHost` |
| Style | `ember-toolbar.css` | none shipped; Modena |

Beside them the browser has `MenuToolbar` and `FloatingToolbar` (a bubble at the selection), and the Markdown
control has `NativeEditorToolbar`, which is the nearest thing to a phone layout today: at 640 px and below a
quick bar of undo, bold and italic with three triggers ("format", "insert", "more") that open `popover="auto"`
panels placed with `visualViewport`. Its `mobileAction` gives the focus back to the editor and writes the
selection before and after a command, because "a touch-induced blur must not replace the selection with the
menu's focus". The phone concept below builds on exactly that experience.

### 2.3 The editors and their additions

`DocumentEditor` (browser) and `FxDocumentEditor` (JavaFX) are twins: toolbar, ruler above pages, the document
in the page or the flow view, status bar. Their options are case classes (`DocumentEditorOptions`,
`FxDocumentEditorOptions`) with `text`, `view` (`Flow`, `Page`, `FlowOnly`), `profile`, `spelling`, `pages` and
`additions`. An `EditorAddition` brings toolbar groups and a ruler (`needsPages` leaves it out where there are
no pages, D-WL112); an addition that also draws on the view is recognised by its type (`DocumentViewAddition`,
D-WL202). The demos use `PageActions`, `HeaderFooterActions`, `ReferenceActions`, `MailingsActions` and the
review.

Public today and therefore kept: `groups`, `actions`, `toolbar` (the platform's toolbar component), `find`,
`decorations`, `zoom`, `setZoom`, `showPages`, `showsPages`, `canShowPages`, `onViewSwitch`, `focus`.

### 2.4 What the toolbar cannot do

1. **It has no place for most of what exists.** 82 items in 12 groups sit in one wrapping row. With the
   additions of the demo the browser's toolbar wraps into several rows, and the JavaFX one moves what does not
   fit behind its overflow button, where a command is two clicks away and out of sight (not measured here; the
   row count depends on the window).
2. **No forms but buttons and lists.** A choice with icons is a row of buttons, every other choice a list, a
   colour a list of names. There is no split button, no menu that gathers related commands, no gallery that
   shows what a style looks like in place, no stepper, no grid to pick a table's size.
3. **No context.** Table commands are always there and mostly disabled; the header and footer tools are a
   group that is empty of use outside a header. D-WL174 names the missing contextual tab.
4. **Commands without an item.** The model has more than the toolbar shows: format painter
   (`CopyFormat`, `PasteFormat`), link and picture (`SetLink`, `InsertImage`, in the profile but without an
   action), page and column breaks in the text, the header row and column alignment of a table, table format
   and column widths, comment replies, style creation. Cut, copy and paste have no button, the view switch and
   the zoom are methods and status bar controls only (appendix A.2).
5. **No shortcut is shown, no key reaches a control by name.** There are no key tips and no tooltips that
   name a shortcut.
6. **JavaFX has no icons**, so its toolbar is a row of words.
7. **The phone layout is an accordion** of the same groups. It keeps the commands reachable but sits at the
   top of the page, away from the thumbs, and scrolls out of sight while one types.

### 2.5 The platform under it

Scala EE UI 1.1 has what a ribbon is built from. JavaFX controls: `Button`, `ToggleButton`, `MenuButton`,
`SplitMenuButton`, `Segmented`, `ComboBox`, `ColorPicker`, `Spinner`, `Slider`, `ContextMenu` with check and
radio items, `Tooltip`, `ScrollPane`, `Popover` and `PopupComponent`, `KeyChord` and `ShortcutHint`. Browser:
the `html` elements, `Tabs`, `Drawer`, `Overlay` and `Window` of the viewport module. Neither has a ribbon, a
gallery or a split button for the browser; Ember builds what is missing locally first, as it did for the
toolbar's fields (XR-WL1), and nothing is asked of `scala-ee-ui` (section 21).

## 3. Goals, non-goals, principles

**Goals.**

1. Every command of the Word profile is reachable in at most two steps with the mouse (tab, control) and by
   name with the keyboard.
2. One definition for the browser, JavaFX and phones; a new command is placed once.
3. The ribbon fits any width from 320 px to a wide screen without losing a command.
4. Full keyboard use and correct roles for a screen reader on both platforms.
5. An application can add tabs, groups and controls, remove and reorder them, and choose the mode. The mail
   composer gets a one-line ribbon from the same parts.
6. A look of its own that an application can theme with a handful of tokens.
7. No break in 3.x, and no cost for an application that keeps the toolbar.

**Non-goals** for the first release: a dialog in which users rearrange the ribbon; a full-page "File" view
(the application's business, 6.5); a preview of a gallery entry in the document while the pointer hovers
(RB7, on demand); a phone layout on JavaFX; a menu bar for macOS.

**Principles**, in the order in which they decide a conflict:

1. *Place by id.* The ribbon never builds a command. It shows items the editor has; an item that is not there
   is left out, and so is a group or a tab that is left empty.
2. *Headless first.* What can be decided without a screen is decided in the cross-built module and tested
   there: the merge of contributions, which layout a width gets, where an arrow key goes, which key tip a
   control has, what the phone's sheet holds.
3. *The same answer on both platforms.* The renderers measure and draw. They do not decide.
4. *The document keeps the focus.* A pointer never takes the focus out of the document; the keyboard enters the
   ribbon on purpose and one key gives the focus back.
5. *Nothing moves by itself.* A control keeps its place while its tab is shown; context adds a tab at the end
   of the strip and never shifts the others; the panel never changes its height.
6. *Pay for what is used.* An application that does not mount the ribbon links none of it.

## 4. Anatomy and vocabulary

```
 ┌──────────────────────────────────────────────────────────────────────────────────────────────┐
 │ ↶ ↷ │ Start   Einfügen   Layout   Referenzen   Sendungen   Überprüfen   Ansicht ┊ Tabelle  ⌄ │ tab strip
 ├──────────────────────────────────────────────────────────────────────────────────────────────┤
 │ ┌──────────────┐ ┌───────────────────────────┐ ┌──────────────────┐ ┌───────────────────┐     │
 │ │ controls     │ │ controls                  │ │ controls         │ │ gallery        ▴▾ │ …   │ panel
 │ │ Zwischenabl. │ │ Schriftart              ↘ │ │ Absatz         ↘ │ │ Formatvorlagen    │     │
 │ └──────────────┘ └───────────────────────────┘ └──────────────────┘ └───────────────────┘     │
 └──────────────────────────────────────────────────────────────────────────────────────────────┘
    1                 2                                                  3            4      5
```

| Part | What it is |
| --- | --- |
| **Tab strip** | one row: the quick access area at its start, the tabs, the contextual tabs after a divider, and at its end the trail (an application's slot and the ribbon's own menu ⌄ for the mode) |
| **Quick access** | a few items that are there whichever tab is shown: undo and redo, and what an application adds (save, print) |
| **Tab** | a named set of groups; one is selected |
| **Contextual tab** | a tab that is there while its context holds: the selection is in a table, a picture is selected, a header or footer is edited |
| **Panel** | the selected tab's groups; three rows high in the classic mode, one in the single-line mode |
| **Group** (1) | controls that belong together, with a label under them |
| **Launcher** (2) | the small arrow in a group's corner: it opens the dialog that holds everything of the group (font, paragraph, page setup) |
| **In-ribbon gallery** (3) | a gallery that shows some of its entries in the panel, with buttons to scroll and to open it whole (4) |
| **Collapsed group** (5) | a group as one button, when the width is short; it opens the group as a popup |
| **Control** | one item in one form (5.3) |
| **Popup** | what a control opens: a menu, a gallery, colour swatches, a grid picker, a collapsed group |
| **Key tip** | the letters over a control that reach it from the keyboard |
| **Screen tip** | the tooltip of a control: its name, its shortcut and a line of help |
| **Quick bar**, **command sheet** | the phone's two parts (section 15) |

## 5. The model

Everything in this section is cross-built and has no platform code. The model and its functions live in a
new module `ember-ribbon-core` (package `ember.editor.ribbon`) that depends on `ember-toolbar-core` and
`ember-core` only. What needs the session or the labels (the contributions of 5.4, the shell and the new
items of 5.6) sits in `ember-actions`, beside `EditorAddition` (section 17).

### 5.1 Place by id

The ribbon definition holds no command. A control names an item by the id the item already has (`"bold"`,
`"margins"`, `"font-dialog"`), and the editor hands the ribbon the items it built: those of
`DocumentActions.groups`, those of the additions, and the ribbon-only items of 5.6. Resolution binds ids to
items and leaves out what is not there:

| Missing | Effect |
| --- | --- |
| an item (the profile has no table extension, the view has no pages, the review addition is not in) | its control is left out |
| every control of a column, a row or a menu | the column, the row or the menu is left out |
| every control of a group | the group is left out |
| every group of a tab | the tab is left out |

This is how one definition serves the full editor and the mail composer, and why an application does not
write a ribbon to remove a feature: it removes the feature, and the ribbon follows.

Three consequences are worth stating. An item may be placed more than once (the cross-reference is on Insert
and on References, as in Word). An item that no control places is not lost: it is shown on a last tab "More"
that the resolver builds from the leftover toolbar groups, so an addition written for the toolbar works under
the ribbon unchanged (16.3). And the ids become part of the public surface: renaming one is a break, which the
definition's test catches (18, RB2).

### 5.2 Types

A sketch; the names are proposals and the final shape is RB1's to settle. *As built: E.1.*

```scala
package ember.editor.ribbon

/** A ribbon: its tabs in order and the items that are there whichever tab is shown. */
final class Ribbon(
    val tabs: Vector[RibbonTab],
    val quickAccess: Vector[String] = Vector("undo", "redo"),
    val hidden: Set[String] = Set.empty          // items left out on purpose; they do not go to "More"
)

final class RibbonTab(
    val id: String,                               // "home"
    val label: String,                            // in the user's language, as a ToolbarGroup's is
    val groups: Vector[RibbonGroup],
    val context: Option[RibbonContext] = None,    // a contextual tab
    val scaling: Vector[String] = Vector.empty,   // group ids in the order in which they shrink (7)
    val touch: Vector[String] = Vector.empty      // the phone's quick bar while this tab's context leads (15)
)

/** While `active` holds, the tab is in the strip. */
final class RibbonContext(val id: String, val active: () => Boolean, val select: ContextSelect)

enum ContextSelect:
  case Never        // the tab appears and waits: the table tab
  case OnEnter      // the tab is selected when its context begins: header and footer
  case OnActivate   // the tab is selected when its object is activated by a double click: a picture

final class RibbonGroup(
    val id: String,                               // "font"
    val label: String,
    val layouts: Vector[GroupLayout],             // widest first; the collapsed button is implied as the last
    val launcher: Option[String] = None,          // the id of a ToolbarDialog
    val icon: Option[String] = None,              // of the collapsed button
    val essentials: Vector[String] = Vector.empty // what the single-line mode shows of the group, in order
)

/** A group's arrangement in the panel's three rows: columns side by side. */
final class GroupLayout(val columns: Vector[Column])

enum Column:
  case Tall(control: Control)                     // one control over the full height
  case Stack(controls: Vector[Control])           // up to three controls, one per row
  case Strip(rows: Vector[Vector[Control]])       // two or three rows of controls that sit side by side
```

`Ribbon`, `RibbonTab` and `RibbonGroup` are final classes with `with…` methods, not case classes, and so is
every options carrier of this plan (D-RB4): the rule that keeps 3.x additive forbids a new field in a case
class, and a ribbon definition will gain fields.

### 5.3 Controls

A control is an item in a form. The form is the definition's choice, within what the item's kind allows:

| Control | Item kind | What the user sees |
| --- | --- | --- |
| `Button(item, size)` | `ToolbarAction`, `ToolbarDialog` | a button; with a `pressed` state a toggle. `Large`: icon over label, full height. `Medium`: icon and label, one row. `Small`: icon only |
| `Split(item, menu, size)` | action or dialog, with other items in its menu | a button that runs the item and, joined to it, an arrow that opens related items (Paste, Accept, Link) |
| `Menu(id, label, icon, entries, size)` | none of its own | a button that only opens a menu of items (Delete in a table, the multilevel list menu) |
| `Choice(item, form, size)` | `ToolbarChoice` | `Segmented`: one button per option, one pressed (alignment). `MenuButton`: a button that opens the options as a menu with the current one checked (margins, line spacing). `Dropdown`: a list field that shows the current option (display for review). `RadioLarge`: one large button per option (the two views) |
| `Field(item, width)` | `ToolbarValue` of a font or a size | an editable combo box |
| `Colour(item)` | `ToolbarValue` of a colour | a split button: the glyph over a bar in the colour used last, which it applies; the arrow opens the swatches (10.3) |
| `Gallery(item, columns)` | `ToolbarGallery` | `columns` entries in place with their previews, buttons to scroll, and one to open the whole gallery |
| `GalleryButton(item, size)` | `ToolbarGallery` | a button that opens the gallery (styles when narrow, symbols) |
| `Grid(item, size)` | `ToolbarGrid` (new, 5.6) | a button that opens a grid to pick rows and columns |
| `Stepper(item, width)` | `ToolbarNumber` (new, 5.6) | a number field with a unit and two step buttons |
| `Check(item)` | `ToolbarAction` with a `pressed` state | a check box with its label (ruler, different first page) |
| `Separator` | | a thin line in a strip |

Menu entries are `Item(id)`, `Options(choiceId)` (the options of a choice, checked where current),
`Header(label)` and `Separator`. A menu button over a choice may end with further items, which is how
"Suppress for current paragraph" sits under the line numbers and how a dialog becomes the last entry of the
menu it belongs to ("More columns…").

Two rules keep the forms honest. A control never shows a state the item does not have: a `Check` needs
`pressed`, a `Segmented` needs an icon for each option, and the resolver reports a mismatch instead of drawing
something else. And every layout of a group holds the same items: a narrower layout may move items into a
menu, never drop them (the definition's test checks it; the data of section 6 passes it).

### 5.4 Contributions

The Word profile's ribbon is not written in one place, because the items are not. Each module that brings
items brings their placement. *As built (E.1, E.2):* `ribbon` takes the `EditorParts`, a module's words are its
`ribbonTexts`, and a place names several neighbours, the first one that is there counting.

```scala
/** What a module adds to a ribbon. Mixed into an `EditorAddition`, or given on its own. */
trait RibbonAddition:
  /** Items the module has beyond its toolbar groups. */
  def ribbonItems(editor: EditorParts): Vector[ToolbarItem] = Vector.empty
  /** Where the module's items go. */
  def ribbon(text: ActionText): RibbonFragment

/** What items are built from. A final class, so that it can gain members (D-RB4). */
final class EditorParts(
    val session: EditorSession, val actions: DocumentActions, val text: ActionText,
    val available: () => Boolean, val shell: EditorShell
)

final class RibbonFragment(
    val tabs: Vector[(RibbonTab, Place)] = Vector.empty,              // whole tabs
    val groups: Vector[(String, RibbonGroup, Place)] = Vector.empty,  // a group into a tab that exists
    val quickAccess: Vector[String] = Vector.empty,
    val hidden: Set[String] = Set.empty
)

enum Place:
  case First, Last
  case Before(id: String)
  case After(id: String)
```

| Contributor | Module | Brings |
| --- | --- | --- |
| `DocumentRibbon.word` | `ember-actions` | the base of the Word profile's ribbon: Home, Insert (pages, tables, illustrations, links, symbols), View, the contextual tabs Table and Picture; and the 35 new items |
| `PageActions` | `ember-page-actions` | the Layout tab; the text box in Insert's group Text; the group Arrange of the Picture tab |
| `HeaderFooterActions` | `ember-page-actions` | the group Header & Footer and the date in the group Text on Insert; the contextual tab Header & Footer |
| `ReferenceActions` | `ember-page-actions` | the References tab; the cross-reference in Insert's group Links |
| `MailingsActions` | `ember-page-actions` | the Mailings tab |
| the review, Compare | `ember-review-actions` | the Review tab with WL10's Compare group (*Vergleichen*); the comment in Insert's group Comments; the reviewing pane on View |
| an application | its own code | a tab of its own (File, 6.5), items in the quick access area, anything else |

The merge is a pure function. The base comes first: `DocumentRibbon.word`, or `DocumentRibbon.mail` for the
mail ribbon of 6.4, or an application's own (`RibbonOptions.base`). Then the fragments are applied in the
order of the additions. A place that names an id that is not there falls back to `Last` and is reported. A tab or a
group whose id is there already joins it instead of standing twice (D-RB21): its layouts follow those that are
there, and stacks fill up to three rows. After that two groups with one id in one tab cannot be. After the merge an application may still pass a plain function
`Ribbon => Ribbon` (`RibbonOptions.customize`), which is the whole customisation API: drop a tab, rename a
group, reorder, replace a layout.

The objects that contribute are objects that exist (`object PageActions extends EditorAddition`). They gain
the trait `RibbonAddition`, which is an additive change, and the ribbon finds it by type among the editor's
additions, the way the editor finds a `DocumentViewAddition` (D-WL202).

### 5.5 What the core decides

| Function | In | Out | Tested by |
| --- | --- | --- | --- |
| `RibbonMerge` | base and fragments | a `Ribbon`, and reports | examples; the Word profile's definition as a golden file |
| `RibbonResolver` | a `Ribbon`, the items | a `ResolvedRibbon`: tabs, groups and controls bound to items; the "More" tab; reports | the rules of 5.1; no item of the profile lost, in the full and the mail profile |
| `RibbonScaling.solve` | widths of each group's layouts, the tab's order, the width | one layout per group | properties (7.2) |
| `SingleLine.solve` | widths of essentials, the width | what is shown, what is behind a group's arrow, what is in the overflow | properties (8.2) |
| `FocusGrid` | the layouts chosen | each control's cell; `next(from, key)` | examples for every form; no control unreachable (9.3) |
| `KeyTips.assign`, `KeyTipSession` | labels and fixed tips | a prefix-free tip per control; the state machine of typing them | properties (9.5) |
| `RibbonContexts` | the contexts, the selected tab | which tabs are in the strip, which is selected | a table of transitions (6.2) |
| `TouchSheet.of` (RB6, not built) | a resolved tab | the phone sheet's sections and rows | examples (15.4) |
| `RibbonState` | | selected tab, collapsed, mode, the colour used last per item, recent symbols; `encode` and `decode` | round trip |

The renderers supply two things the core cannot know, the measured widths and the events, and draw what comes
back.

### 5.6 New item kinds, new items, the shell

**Two item kinds** join `ember-toolbar-core`. Both are new classes under the open trait `ToolbarItem`, so
nothing that exists changes, and both toolbars skip a kind they do not know (checked in the code:
`case _ => None` in `EditorToolbar.fieldOf`, `case _ => ()` in `FxEditorToolbar.mountItem`).

```scala
/** A number that steps, with a unit: an indent, a spacing, a width, the zoom. */
final class ToolbarNumber(
    val id: String, val label: String,
    val state: () => ValueState[Double],
    val set: Double => Either[EditorError, Unit],
    val step: Double, val min: Double, val max: Double,
    val unit: String,                 // "cm", "pt", "%": shown, and accepted when typed
    val digits: Int = 1,
    val icon: Option[String] = None
) extends ToolbarItem

/** Rows and columns picked on a grid: the size of a new table. */
final class ToolbarGrid(
    val id: String, val label: String,
    val state: () => CommandState,
    val choose: (Int, Int) => Either[EditorError, Unit],
    val rows: Int = 8, val columns: Int = 10,
    val icon: Option[String] = None
) extends ToolbarItem
```

**The shell.** Some commands are not about the document but about the editor around it: the clipboard, the
view, the zoom, the ruler, printing, choosing a picture file. Today they are methods of the two editors or
controls of the status bar, each platform its own. A small cross-built trait names them once, each editor
offers one (`shell`), and `ShellActions` builds the same items for both:

```scala
trait EditorShell:
  def clipboard: Option[ShellClipboard]      // cut, copy, paste, pastePlain; None where the platform has none
  def canShowPages: Boolean
  def showsPages: Boolean
  def showPages(on: Boolean): Boolean
  def zoom: Double
  def setZoom(value: Double): Unit
  def zoomToFit(fit: ZoomFit): Unit          // page width, one page
  def rulerShown: Option[Boolean]            // None where there is no ruler
  def showRuler(on: Boolean): Unit
  def print: Option[() => Unit]
  def choosePicture: Option[PictureChooser]  // and which kind of address it gives, `data` or `file`
  def onPointerSelection(listener: () => Unit): Subscription   // for the format painter
  def focusDocument(): Unit
```

JavaFX has the clipboard already (`FxEditorInput.copy`, `cut`, `paste`, `pastePlainText`). The browser has only
the event path (`BrowserClipboardController` answers the browser's own copy, cut and paste events), so its
buttons need a second port over the asynchronous clipboard (13.6).

**35 new items**, listed with their commands in appendix A.2: 22 over the document's commands, which
`DocumentActions` builds as a new member `ribbonItems` that `groups` does not include, and 13 over the shell,
which `ShellActions` builds. The toolbar of 3.x therefore keeps its items one for one (16.5). By weight:

| Weight | Items |
| --- | --- |
| a few lines over a command that exists | `select-all`, `page-break`, `rule`, `remove-link`, `header-row`, `grow-font`, `shrink-font`, `zoom-100`, `zoom-page-width`, `zoom-one-page`, `show-ruler`, `view-mode`, `print` |
| a dialog form over a service or a command that exists | `link`, `picture-url`, `alt-text`, `insert-table-dialog`, `table-properties` |
| a number over a command that exists | `paragraph-indent-start`, `paragraph-indent-end`, `paragraph-space-before`, `paragraph-space-after`, `picture-width`, `picture-height`, `zoom` |
| a new kind of control | `table-grid`, `symbol`, `column-alignment` |
| platform work | `cut`, `copy`, `paste`, `paste-plain` (the browser's clipboard port), `picture-file`, `replace-picture` (file choosers), `format-painter` (a pointer hook on both surfaces) |

### 5.7 Icons

Today an icon is a name: a ligature of an icon font that the host page loads. JavaFX has no such font, and a
ribbon without icons is not a ribbon. The model keeps the names and adds where the drawing comes from:

```scala
/** Drawings by name: one path in a square view box. */
trait IconSet:
  def shape(name: String): Option[IconShape]

final class IconShape(val path: String, val minX: Double, val minY: Double, val size: Double)
```

The renderers ask the set for the name an item carries (or the name the definition gives the control, where
an item has none). With a shape, the browser draws an inline `svg` in the text colour and JavaFX an `SVGPath`.
Without one, the browser falls back to the ligature as today, and JavaFX to the label. So the ribbon works
before any icon is shipped, and an application may bring its own set.

The recommended set (Q-RB1) is a subset of **Material Symbols** (Outlined, weight 400, optical size 48), which
is the family whose names the items already carry. Checked for this plan: the licence is Apache 2.0, each icon
is a single path in the view box `0 -960 960 960`, and all 134 names the ribbon needed exist in the set
(appendix B); RB4 added four from the same package for WL11's commands and Restrict Editing, 138 since (E.11).
One name in today's code is not in it: `crop_landscape`, a name of the older Material Icons, for
which the ribbon takes `crop_3_2`.

The drawings are generated into a Scala source by a script from a pinned copy and live in a module of their
own, `ember-icons`, with the licence notice. Nothing is fetched at build time and nothing at run time. An
application that does not name `EmberIcons` does not link it.

Colour marks are not part of an icon: the bar under the text colour and under the highlighter is drawn by the
control in the colour it will apply.

### 5.8 Text

Labels stay keys. `RibbonText` is a table of defaults, English and German, that joins the application's
`ActionText` by `orElse`, the way an addition's labels do today. It holds: the tab and group labels (most
group labels exist as the toolbar groups' keys), the labels of the 35 new items, a line of help per item for its screen tip
(`tip.<id>`), fixed key tips where the generated one is poor (`keytip.<tab>.<id>`), the names of Word's own
styles in the user's language, and the ribbon's own words
(collapse, more, single line, key tips on). German labels follow the vocabulary the repository uses already
(Start, Einfügen, Layout, Referenzen, Sendungen, Überprüfen, Ansicht). One finding: `orientation` and
`alignment` share the German label "Ausrichtung"; they sit on different tabs, and the screen tips tell them
apart ("Hoch- oder Querformat").

Shortcuts in screen tips come from a table `ShortcutHints` in `ember-actions`, item id to `KeyChord`. Because
the bindings are partial functions and cannot be listed, the table is written by hand and a test keeps it
true: for every hint, pressing the chord in one session and activating the item in a twin session must leave
the same document and selection.

## 6. The ribbon of the Word profile

Ten tabs, 41 groups, 117 items: the 82 that exist and the 35 of 5.6. The tables below are generated from the
same data as the design canvas, and a check over that data found every existing item placed, every icon in the
set, and no layout that loses an item.

How to read a layout: columns are separated by `‖`, the controls of a stack by `/`, the rows of a strip by
`⏎`, and `·` is a separator. `L`, `M` and `S` are the button sizes of 5.3. `⁺` marks a new item. The
last column says what the single-line mode shows of the group before its arrow ("in order" means the first
controls as they stand).

### 6.1 The seven tabs

**Home** (`home`, German *Start*)

| Group | Layouts, widest first | Single line |
| --- | --- | --- |
| `clipboard` *Zwischenablage* | 0: `paste`⁺ L split (+ `paste-plain`⁺) ‖ `cut`⁺ M / `copy`⁺ M / `format-painter`⁺ M<br>1: `paste`⁺ L split (+ `paste-plain`⁺) ‖ `cut`⁺ S / `copy`⁺ S / `format-painter`⁺ S | `paste`⁺, `format-painter`⁺ |
| `font` *Schriftart*<br>launcher `font-dialog` | 0: `font-family` field 136 `font-size` field 54 `grow-font`⁺ S `shrink-font`⁺ S · `clear-formatting` S ⏎ `bold` S `italic` S `underline` S `strike` S `subscript` S `superscript` S · `highlight` colour `text-color` colour<br>1: `font-family` field 118 `font-size` field 54 ⏎ `bold` S `italic` S `underline` S `strike` S `subscript` S `superscript` S ⏎ `highlight` colour `text-color` colour `grow-font`⁺ S `shrink-font`⁺ S `clear-formatting` S<br>2: `font-family` field 96 `font-size` field 50 ⏎ `bold` S `italic` S `underline` S `strike` S ⏎ `highlight` colour `text-color` colour menu *More* S: `subscript`, `superscript`, `grow-font`⁺, `shrink-font`⁺, `clear-formatting` | `bold`, `italic`, `underline`, `font-size`, `font-family`, `text-color`, `highlight` |
| `paragraph` *Absatz*<br>launcher `paragraph-dialog` | 0: `bullets` S `numbering` S menu *Multilevel list* S: `multilevel`, `number-headings`, `restart-numbering`, `continue-numbering` · `indent-decrease` S `indent-increase` S ⏎ `alignment` segmented · `line-spacing` S menu<br>1: `bullets` S `numbering` S menu *Multilevel list* S: `multilevel`, `number-headings`, `restart-numbering`, `continue-numbering` ⏎ `alignment` segmented ⏎ `indent-decrease` S `indent-increase` S `line-spacing` S menu | `bullets`, `numbering`, `alignment` |
| `styles` *Formatvorlagen* | 0: `style` gallery ×6<br>1: `style` gallery ×5<br>2: `style` gallery ×4<br>3: `style` gallery ×3<br>4: `style` gallery ×2 | `style` |
| `editing` *Bearbeiten* | 0: `find-replace` M / `select-all`⁺ M<br>1: `find-replace` S / `select-all`⁺ S | `find-replace` |

Shrinks in this order: `styles`, `styles`, `editing`, `clipboard`, `styles`, `font`, `paragraph`, `styles`, `font`, `styles`, `editing`, `clipboard`, `paragraph`, `font`. Phone quick bar: `bold`, `italic`, `underline`, `highlight`, `text-color`, `bullets`, `numbering`, `indent-decrease`, `indent-increase`, `alignment`, `style`.

**Insert** (`insert`, German *Einfügen*)

| Group | Layouts, widest first | Single line |
| --- | --- | --- |
| `pages` *Seiten* | 0: `page-break`⁺ L | `page-break`⁺ |
| `tables` *Tabellen* | 0: `table-grid`⁺ L grid picker + `insert-table-dialog`⁺ | `table-grid`⁺ |
| `illustrations` *Illustrationen* | 0: menu *Picture* L: `picture-file`⁺, `picture-url`⁺ | menu `picture` |
| `links` *Links* | 0: `link`⁺ L split (+ `remove-link`⁺) ‖ `cross-reference` L<br>1: `link`⁺ M split (+ `remove-link`⁺) / `cross-reference` M | `link`⁺ |
| `comments` *Kommentare* | 0: `new-comment` L | `new-comment` |
| `header-footer` *Kopf- und Fußzeile*<br>needs pages | 0: `header` L ‖ `footer` L ‖ `page-number` L menu<br>1: `header` M / `footer` M / `page-number` M menu | in order |
| `text` *Text* | 0: `text-box` L ‖ `date-time` L menu | in order |
| `symbols` *Symbole* | 0: `symbol`⁺ L gallery button ‖ `rule`⁺ L | `symbol`⁺ |

Shrinks in this order: `header-footer`, `links`, `symbols`, `text`, `header-footer`, `links`, `comments`, `illustrations`, `pages`, `tables`. Phone quick bar: `table-grid`⁺, menu `picture`, `link`⁺, `new-comment`, `page-break`⁺, `symbol`⁺.

**Layout** (`layout`, German *Layout*)

| Group | Layouts, widest first | Single line |
| --- | --- | --- |
| `page-setup` *Seite einrichten*<br>launcher `page-setup`, needs pages | 0: `margins` L menu ‖ `orientation` L menu ‖ `page-size` L menu ‖ `columns` L menu ‖ `breaks` M menu / `line-numbers` M menu + `suppress-line-numbers` / `hyphenation` M menu<br>1: `margins` M menu / `orientation` M menu / `page-size` M menu ‖ `columns` M menu / `breaks` M menu / `line-numbers` M menu + `suppress-line-numbers` ‖ `hyphenation` M menu | `margins`, `orientation`, `page-size`, `columns` |
| `paragraph-layout` *Absatz*<br>launcher `paragraph-dialog` | 0: heading *Indent* / `paragraph-indent-start`⁺ stepper / `paragraph-indent-end`⁺ stepper ‖ heading *Spacing* / `paragraph-space-before`⁺ stepper / `paragraph-space-after`⁺ stepper | in order |
| `arrange` *Anordnen*<br>needs pages | 0: `position` L menu ‖ `wrap-text` L menu<br>1: `position` M menu / `wrap-text` M menu | in order |

Shrinks in this order: `arrange`, `page-setup`, `arrange`, `page-setup`, `paragraph-layout`. Phone quick bar: `margins`, `orientation`, `page-size`, `columns`, `breaks`.

**References** (`references`, German *Referenzen*)

| Group | Layouts, widest first | Single line |
| --- | --- | --- |
| `contents` *Inhaltsverzeichnis* | 0: `table-of-contents` L | in order |
| `footnotes` *Fußnoten* | 0: `insert-footnote` L ‖ `insert-endnote` M / `go-to-note` M menu / `convert-note` M<br>1: `insert-footnote` L ‖ `insert-endnote` S / `go-to-note` S menu / `convert-note` S | in order |
| `captions` *Beschriftungen* | 0: `insert-caption` L ‖ `cross-reference` L | in order |

Shrinks in this order: `footnotes`, `captions`, `footnotes`, `contents`. Phone quick bar: `insert-footnote`, `table-of-contents`, `insert-caption`, `cross-reference`.

**Mailings** (`mailings`, German *Sendungen*)

| Group | Layouts, widest first | Single line |
| --- | --- | --- |
| `start-merge` *Seriendruck starten* | 0: `select-recipients` L | in order |
| `write-fields` *Felder einfügen* | 0: `insert-merge-field` L | in order |
| `preview` *Vorschau* | 0: `preview-results` L ‖ `go-to-record` segmented | in order |
| `finish` *Fertig stellen* | 0: `finish-merge` L ‖ `end-mail-merge` M<br>1: `finish-merge` L ‖ `end-mail-merge` S | in order |

Shrinks in this order: `finish`, `finish`, `preview`, `write-fields`, `start-merge`. Phone quick bar: `insert-merge-field`, `preview-results`, `go-to-record`.

**Review** (`review`, German *Überprüfen*)

| Group | Layouts, widest first | Single line |
| --- | --- | --- |
| `comments` *Kommentare* | 0: `new-comment` L | in order |
| `tracking` *Nachverfolgung* | 0: `track-changes` L ‖ `review-display` M list / `reviewing-pane` M<br>1: `track-changes` M / `review-display` M list / `reviewing-pane` M | `track-changes` |
| `changes` *Änderungen* | 0: `accept` L split (+ `accept-all`) ‖ `reject` L split (+ `reject-all`) ‖ `previous-change` M / `next-change` M<br>1: `accept` M split (+ `accept-all`) / `reject` M split (+ `reject-all`) ‖ `previous-change` S / `next-change` S | `accept`, `reject` |

Shrinks in this order: `changes`, `tracking`, `changes`, `tracking`, `comments`. Phone quick bar: `track-changes`, `accept`, `reject`, `previous-change`, `next-change`, `new-comment`.

**View** (`view`, German *Ansicht*)

| Group | Layouts, widest first | Single line |
| --- | --- | --- |
| `views` *Ansichten*<br>needs pages | 0: `view-mode`⁺ two L radio buttons | `view-mode`⁺ |
| `show` *Anzeigen* | 0: `show-ruler`⁺ check / `reviewing-pane` check | in order |
| `zoom` *Zoom* | 0: `zoom-100`⁺ L ‖ `zoom-page-width`⁺ M / `zoom-one-page`⁺ M / `zoom`⁺ stepper<br>1: `zoom-100`⁺ S / `zoom-page-width`⁺ S / `zoom-one-page`⁺ S ‖ `zoom`⁺ stepper | `zoom`⁺ |

Shrinks in this order: `zoom`, `zoom`, `show`, `views`. Phone quick bar: `view-mode`⁺, `zoom`⁺.

Notes on the choices.

- **Home is the tab one lives in**, so it gets the most layouts: the font group alone has three before it
  collapses, and the styles gallery steps from six previews down to two, one at a time, before it becomes a
  button. At 1280 px every group but the gallery is in its widest layout, and the gallery shows four
  previews; Home entirely at its widest needs 1,443 px. The canvas shows 1280, 1024 and 800 px (7.5).
- **The font group changes shape, not only width.** Wide, it is two rows as one knows it. Narrower, it becomes
  three rows that use the panel's full height and are a third less wide. That is the kind of step a plain
  "hide the labels" rule cannot make and the reason a group lists its layouts.
- **Layout's paragraph group** brings indents and spacing out of the dialog, as steppers. They are numbers in
  the document's unit (`length-unit`, cm in German).
- **Mailings and References** are small today: References keeps its widest layout down to 666 px, Mailings
  to 788 px (7.5).
- **View** has no group "Views" where the editor cannot show pages; in a mail composer the tab would hold
  Zoom alone, and the mail ribbon of 6.4 does without it.
- **`print`** is built but not placed: it is offered for the quick access area and for an application's tab.

### 6.2 The three contextual tabs

**Table** (`table`, German *Tabelle*). Shown while the selection is in a table; selected never.

| Group | Layouts, widest first | Single line |
| --- | --- | --- |
| `table-format` *Tabellenformat* | 0: `table-style` M list / `header-row`⁺ check | in order |
| `rows-columns` *Zeilen und Spalten* | 0: `insert-row-above` M / `insert-row-below` M ‖ `insert-column-left` M / `insert-column-right` M ‖ menu *Delete* L: `delete-row`, `delete-column`, `delete-table`<br>1: `insert-row-above` S / `insert-row-below` S ‖ `insert-column-left` S / `insert-column-right` S ‖ menu *Delete* M: `delete-row`, `delete-column`, `delete-table` | `insert-row-below`, `insert-column-right` |
| `merge` *Zusammenführen* | 0: `merge-cells` M / `split-cell` M<br>1: `merge-cells` S / `split-cell` S | in order |
| `cell-alignment` *Ausrichtung* | 0: `column-alignment`⁺ segmented | in order |
| `table-props` *Tabelle* | 0: menu *Select* L: `table-select` ‖ `table-properties`⁺ L | in order |

Shrinks in this order: `rows-columns`, `merge`, `table-format`, `rows-columns`, `table-props`, `cell-alignment`, `merge`. Phone quick bar: `insert-row-below`, `insert-column-right`, `merge-cells`, `split-cell`, menu `table-delete`, `column-alignment`⁺.

**Picture** (`picture`, German *Bild*). Shown while one picture is selected; selected on a double click.

| Group | Layouts, widest first | Single line |
| --- | --- | --- |
| `picture-arrange` *Anordnen*<br>needs pages | 0: `position` L menu ‖ `wrap-text` L menu ‖ menu *Rotate* L: `image-rotate-right`, `image-rotate-left` | in order |
| `picture-size` *Größe* | 0: `image-crop` L ‖ `picture-width`⁺ stepper / `picture-height`⁺ stepper | in order |
| `picture-access` *Barrierefreiheit* | 0: `alt-text`⁺ L | in order |
| `picture-adjust` *Bild* | 0: `replace-picture`⁺ L ‖ `image-reset-size` M | in order |

Phone quick bar: `wrap-text`, `position`, `alt-text`⁺, `replace-picture`⁺.

Select, the crop, the two turns and the reset are WL11's commands of the handles, placed in RB4 (D-RB66, E.11). An editor
without the handles has none of them: a menu without entries is left out, and the groups are what they were.

**Header & Footer** (`header-footer`, German *Kopf- und Fußzeile*). Shown while a header or footer is edited; selected on entering.

| Group | Layouts, widest first | Single line |
| --- | --- | --- |
| `hf-insert` *Einfügen* | 0: `page-number` L menu ‖ `date-time` L menu | in order |
| `hf-options` *Optionen* | 0: `different-first-page` check / `odd-even` check / `link-to-previous` check | in order |
| `hf-close` *Schließen* | 0: `remove-header-footer` M ‖ `close-header-footer` L | in order |

Phone quick bar: `page-number`, `date-time`, `close-header-footer`.

How they behave (the table of `RibbonContexts`, 5.5):

| Event | The strip | The selected tab |
| --- | --- | --- |
| the caret enters a table | Table appears after the divider | unchanged. Typing in a table is the common case, and a ribbon that jumps to Table on every arrow key would take Home away |
| the caret leaves the table | Table goes | if Table was selected: the tab selected before it; else unchanged |
| a picture is selected | Picture appears | unchanged; a double click on the picture selects it |
| a header or footer is entered | Header & Footer appears | Header & Footer, because entering is a deliberate act and the commands one wants next are all there |
| the header or footer is left (its Close button, `Esc`, a click in the body) | the tab goes | the tab selected before |
| two contexts hold (a table in a header) | both tabs, in the definition's order | by the rules above; `OnEnter` wins over `Never` |

The fixed tabs never move, the panel never changes height, and a screen reader hears one polite line when a
contextual tab appears ("Tabelle: Registerkarte verfügbar"), once per appearance.

*Built in RB5 (E.7), with these additions.* A context names its way out: `RibbonContext.leave` is the id of a
command of its tab, for the header `close-header-footer`. The model answers with the way out of the contexts that hold
(`RibbonModel.leave`), the renderers run it on `Esc` in the document and draw its control in the accent, so an
application's context gets all of it by naming one command (D-RB38). `Esc` is the way out only with a caret or a range
in the document, no popup open, no key tip typed and no word being composed (D-RB39). A tab that waits is in the accent;
selected, it looks like every selected tab (D-RB40). In a strip too narrow for its tabs the tab that appears is brought
into sight (D-RB41). Tabs that appear together are told in one line ("Tabelle, Kopf- und Fußzeile: Registerkarten
verfügbar"), which stands six seconds in the live region and goes (D-RB42); JavaFX has nothing to say it with
(F-RB7). A click in the body leaves a header on JavaFX too since RB5 (D-RB48).

Table is one tab, not Word's two (Table Design, Layout), because Ember's table commands fill one. It closes
D-WL56 with `table-properties`, a dialog over `FormatTable` and `SetColumnWidths`, and with the header row and
the column alignment, for which the commands exist and the toolbar had no item. Header & Footer closes
D-WL174: the group `header-footer-tools` that is always in the toolbar today becomes the tab.

### 6.3 Places kept for the Word-level track

WL10 was built while this was written. Its commands arrived as `ToolbarItem`s with stable ids, as asked (XT-RB1);
Compare was there when RB2 was built, the others got their places when the branches were merged (E.8), and WL11's at
the second merge (E.11), so that the Word editor has no tab "More":

| What | Id | Place |
| --- | --- | --- |
| compare documents | `compare-documents` | Review, the group *Vergleichen* after `changes` (built in RB2) |
| document protection | `restrict-editing` | Review, the group *Schützen* after *Vergleichen* (built at the merge) |
| autocorrect options | `autocorrect-options` | the File tab, the group *Optionen*, last on it (built at the merge). The spelling context menu does not have it |
| template gallery, a template's styles | `new-from-template`, `template-styles` | the File tab, the group *Vorlagen*, first on it: a button and a gallery (built at the merge) |
| ODT import and export | none | an application's File tab (6.5) |
| crop, turn and reset a picture, select a table (WL11, the handles' commands) | `image-crop`, `image-rotate-right`, `image-rotate-left`, `image-reset-size`, `table-select` | Picture: the crop first in *Größe*, the menu *Drehen* last in *Anordnen*, the reset under *Bild ändern* in *Bild*; Table: the menu *Auswählen* before the properties in *Tabelle* (built at the second merge, D-RB66) |

"An application's File tab" was the plan for the last three. A module cannot wait for an application to bring that
tab, and without one its commands would stand on "More". So the File tab has one id, `file`, and whoever comes first
makes it, first in the strip as in Word: a module's fragment (`DocumentRibbon.onFileTab`) or the application's own; the
others join it by the id (D-RB49). A ribbon with a Home tab still starts on Home (D-RB50). An editor without these
modules and without an application's tab has no File tab, as before.

### 6.4 The mail ribbon

The mail composer (`FlowOnly`, the text profile, no page module) needs a fraction of this, in one line and
without a tab strip. It is a second, small definition from the same items, `DocumentRibbon.mail`: one tab
("Nachricht") with four groups.

| Group | Holds | The single line shows, in this priority |
| --- | --- | --- |
| `styles` | the style gallery | the style, as a list |
| `font` (launcher: the font dialog) | family, size, clear formatting; bold, italic, underline, strike; highlight, text colour | bold, italic, underline, size, family, text colour, highlight |
| `paragraph` (launcher: the paragraph dialog) | bullets, numbering, indents; alignment, line spacing | bullets, numbering, alignment (as one menu button that shows the current alignment) |
| `insert` | link (with "remove link"), picture (from a file, from an address), table grid, symbol | link, picture, table, symbol |

One tab, so the strip is not drawn and the quick access items lead the line (8.3). At 700 px the solver of
8.2 gives this line (canvas, artboard "Einzeilig und Mail"):

```
 ↶ ↷ │ [Standard ▾] │ F  K  U  ▾ │ •≡  1≡  ≡▾  ▾ │ Link▾  Bild▾  Tabelle▾  ▾ │ …
```

The small arrow after a group opens the whole group, so nothing is unreachable. At 44 px the mail ribbon is
no higher than today's toolbar row.

Two rules keep it one line. What the definition does not place (subscript and superscript, the multilevel
list with its numbering commands, find and replace) is named in its `hidden`, so no "More" tab appears; a mail
seldom needs them, and an application that does places them with a fragment. And the contextual tabs Table
and Picture belong to the mail definition too, but a ribbon without a strip shows a contextual tab as a
**chip** at the end of the line, in the accent, that opens the tab's groups as a popup (8.3). The table
commands are there the moment the caret is in a table, and the line keeps its height.

*As built (RB4, E.10).* The definition is RB2's, unchanged. Its `hidden` names what the text above names (superscript,
subscript, the multilevel list, numbered headings, restart and continue numbering, find and replace) and the table of
three by three, for which the grid stands, as in the Word ribbon. The mail composer is the document editor with
`FlowOnly` and the Word profile's formatting, not the text profile: the groups' commands are the document editor's. Both
demos have one, the page and the tab *E-Mail*. In the browser demo at a window of 700 px the ribbon is 642 px wide and
the line holds the style list, bold, italic and underline, bullets and numbering, link and picture, each group with its
arrow, and nothing behind "…"; with the caret in the table the chip *Tabelle* takes its room at the end and underline and
picture go behind their arrows (pictures `rb4-browser-mail-…` in `target\ribbon-pictures`).

### 6.5 An application's tab

Opening, saving, exporting and printing belong to the application: the editors have no such actions, by
design. An application adds a tab of its own through a fragment, as any module does, and may put it first:

```scala
RibbonFragment(tabs = Vector(
  RibbonTab("file", "Datei", Vector(
    RibbonGroup("document", "Dokument", Vector(GroupLayout(Vector(
      Column.Tall(Control.Button("open", Size.Large)),
      Column.Tall(Control.Split("save", Vector(MenuEntry.Item("save-docx"), MenuEntry.Item("save-pdf")), Size.Large)),
      Column.Tall(Control.Button("print", Size.Large))
    ))))
  )) -> Place.First
))
```

Both demos get such a tab in RB3 (open and save DOCX, print), which also shows the round trip the DOCX
modules already do.

## 7. Scaling

### 7.1 The rule

A group lists its layouts from the widest to the narrowest. One more is implied at the end: **collapsed**, the
group as a single button with its icon and label, which opens the group's widest layout as a popup. A tab
lists the order in which its groups take their next layout (`scaling`): a list of group ids in which a group
appears once per step it may take. Home's reads: the gallery goes from six previews to five and to four; then
Editing loses its labels, then Clipboard; the gallery goes to three; the font group becomes three rows, the
paragraph group likewise; the gallery goes to two; the font group moves its rarer buttons into a menu; and at
the very end the groups become buttons one by one, the gallery first and the font group last.

For a given width the solver starts with every group at its widest layout and walks the list, moving one group
one step at a time, until the groups fit. If the list ends first, the groups not yet collapsed collapse from
the end of the tab. If the tab does not fit even then (ten collapsed groups in 300 px), the panel scrolls
sideways with a button at each end; nothing is ever cut off without a way to reach it.

**A step must make the group narrower, or it is skipped.** Measuring the mock-ups showed that this is not a
given. A button with its label beside the icon is wider than the same button large when the label is long
("Seitenumbruch", "Tabelleneigenschaften"), and a collapsed button, which carries the group's name, is wider
than two small icons: the group *Bearbeiten* never becomes a button, because "Bearbeiten" under an icon needs
103 px and its two icons need 76. The solver therefore works on each group's **ladder**: of the layouts in
the definition, and the collapsed button, those that are narrower than the one before, by the widths measured
in the user's language and font. A definition may list a layout that some language never uses.

```scala
object RibbonScaling:
  /** The layout of each group for `width`: an index into the group's widths, of which the last is the collapsed
    * button's. `order` names a group once per step.
    */
  def solve(widths: Vector[Vector[Double]], order: Vector[Int], gap: Double, width: Double): Vector[Int]
```

### 7.2 What makes it right

1. **A function of the width alone.** The choice does not depend on whether the window grew or shrank to that
   width, so there is no flicker at a threshold and no state to get wrong. (The usual "shrink on overflow,
   grow when there is room" loop has both problems.)
2. **Monotone.** A narrower width never gives any group a wider layout: every width's answer is a prefix of
   the same list of steps.
3. **Fits whenever it can.** If any prefix of the steps fits, the first one that does is chosen, so the
   ribbon is always as rich as the width allows by the tab's own priorities. A step may free more than was
   needed (Clipboard's labels are worth 123 px), and the space stays free: taking a step back elsewhere would
   make the answer depend on more than the list, and a ribbon that is a little airy is no fault.
4. **The same on both platforms** for the same measured widths.

These four are the properties RB1 tests, over generated widths and orders.

### 7.3 Measuring

The solver needs each layout's width. A renderer measures a group's layouts once, when its tab is first shown:
it builds them out of sight, asks for their preferred width, and keeps the numbers by tab, group, layout,
density and language. Fonts that load late, a change of the theme's font or of the density clear the cache. A
tab of six groups has about fifteen layouts; measuring is a matter of a frame, once.

Considered and not taken: container queries in CSS for the browser. The thresholds depend on the width of
labels in the user's language and font, which CSS cannot know ahead; JavaFX has nothing like them; and two
platforms that shrink by different rules would be two ribbons.

### 7.4 Only the selected tab is alive

A renderer builds the controls of the selected tab, of the quick access area and of open popups, and only
those ask their items for their state after a change. Today's toolbar asks all 82 items on every selection
change (with the per-refresh cache of D-WL122). The ribbon asks the 30 or so of the tab one looks at, and the
contexts' three predicates. Built tabs are kept, so switching back to one is a swap.

### 7.5 Measured for this plan

The mock-ups of the canvas were built from the definition of section 6 by a script, every layout of every
group was laid out in a browser and its width read (German labels, Inter at 12.5 px, mouse density), and a
prototype of the solver chose the layouts. These are numbers of the design, not of an implementation; RB3
repeats them on both platforms.

Home, by the width of the ribbon (the panel's padding and 6 px of reserve are taken off first):

| Width | Clipboard | Font | Paragraph | Styles gallery | Editing | Used |
| --- | --- | --- | --- | --- | --- | --- |
| 1443 px and more | labels | two rows | two rows | 6 previews | labels | 1430 px |
| 1440 px | labels | two rows | two rows | 5 | labels | 1348 px |
| 1280 px | labels | two rows | two rows | 4 | labels | 1266 px |
| 1152 px | icons | two rows | two rows | 4 | icons | 1037 px |
| 1024 px | icons | two rows | two rows | 3 | icons | 955 px |
| 960 px | icons | three rows | two rows | 3 | icons | 846 px |
| 800 px | icons | three rows | three rows | 2 | icons | 717 px |
| 720 px | icons | three rows, rarer buttons in a menu | three rows | 2 | icons | 691 px |
| 640 px | icons | three rows, menu | three rows | a button | icons | 581 px |

All tabs: the width from which every group is in its widest layout, and the width from which no group is
collapsed to a button.

| Tab | Widest layouts from | No group collapsed from |
| --- | --- | --- |
| Home | 1443 px | 703 px |
| Insert | 1090 px | 951 px |
| Layout | 950 px | 879 px |
| References | 666 px | 447 px |
| Mailings | 788 px | 655 px |
| Review | 753 px | 496 px |
| View | 551 px | 528 px |
| Table | 936 px | 686 px |
| Picture | 547 px | 547 px |
| Header & Footer | 823 px | 823 px |

With every group at the end of its ladder Home still needs 445 px, which is more than a phone has
(section 15).

**Measured again on the build (RB3).** The tests measure every layout of every group on both platforms, with the
platform's own font (Segoe UI on Windows), and hold what the ribbon shows at eleven widths against the solver.
The widths differ from engine to engine by a pixel or two, and from the mock-ups by up to a twentieth, since
Inter is a little wider:

| Tab | Widest from: mock-up | Chromium | Firefox | WebKit | JavaFX | None collapsed from: mock-up | Chromium | Firefox | WebKit | JavaFX |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Home | 1443 | 1422 | 1422 | 1428 | 1423 | 703 | 696 | 696 | 698 | 697 |
| Insert | 1090 | 1041 | 1041 | 1049 | 1050 | 951 | 913 | 913 | 917 | 922 |
| Layout | 950 | 925 | 924 | 927 | 928 | 879 | 864 | 864 | 866 | 867 |
| References | 666 | 630 | 630 | 635 | 633 | 447 | 423 | 423 | 427 | 425 |
| Mailings | 788 | 750 | 750 | 756 | 752 | 655 | 624 | 624 | 630 | 625 |
| Review, with Compare and Protect of WL10 | 753 | 916 | 916 | 918 | 921 | 496 | 671 | 671 | 673 | 674 |
| View | 551 | 531 | 530 | 531 | 532 | 528 | 509 | 508 | 509 | 510 |
| Table | 936 | 903 | 903 | 908 | 906 | 686 | 670 | 670 | 674 | 670 |
| Picture | 547 | 527 | 527 | 529 | 530 | 547 | 527 | 527 | 529 | 530 |
| Header & Footer | 823 | 779 | 779 | 790 | 781 | 823 | 779 | 779 | 790 | 781 |

The three contextual tabs were measured in RB5, each while its context holds, and Review again after the merge (with
Compare alone it had been 814 and 569 in Chromium). The File tab of the templates and the options is two small groups and
always at its widest.

At 1280, 1152, 1024, 960, 800, 720 and 640 px Home has the layouts of the table above on JavaFX and in the three
engines alike.

Two things follow. **No tab collapses a group at 960 px or more**, which is where `Auto` hands over to the
single line (8.1): in the default configuration a user never meets a collapsed group, and the popup of a
collapsed group is the reserve for an application that fixes the classic mode in a narrow place. And the
long German labels cost real width: Insert, a tab of large buttons, needs 1,090 px to show every group at
its widest. English labels are shorter throughout.

## 8. Modes and density

### 8.1 Three modes from one definition

| Mode | Shape | Height at mouse density | For |
| --- | --- | --- | --- |
| **Classic** | tab strip and a panel of three rows with group labels | 36 + 110 = 146 px | a document editor in a window of 960 px and more |
| **Single line** | tab strip and one row of controls | 36 + 44 = 80 px; 44 px with one tab | narrow windows, laptops with little height, tablets, embedded editors, the mail composer |
| **Phone** | no ribbon at the top; a quick bar at the bottom and a command sheet (15) | 48 px | the browser at less than 640 px |

Beside the mode there is one state, **collapsed** ("tabs only"): the panel is hidden until a tab is clicked,
then shown over the document until a command ran or the focus left. `Ctrl+F1` or a double click on a tab
toggles it; a pin in the overlaid panel's corner brings the panel back for good.

`RibbonMode.Auto`, the default, chooses by the width of the ribbon's own container, not of the window or the
screen, because an editor may be a column of a page: Classic from 960 px, Single line from 640 px, Phone
below (in the browser; JavaFX stays at Single line). With a coarse pointer and no fine one, Auto chooses Single
line at touch density whatever the width. An application may fix the mode, and the user may switch between
Classic and Single line in the ribbon's own menu at the end of the strip; the choice is part of `RibbonState`,
which the application may store.

*As built (RB4, E.10).* `RibbonLook` decides: the application's mode, then the user's choice, then the width (D-RB55).
The phone is RB6's, so below 640 px the browser shows the single line too. The ribbon's menu (`ribbon-menu`) has
Automatic, Classic and Single line and the check entry Show Tabs Only (`Ctrl+F1`); it replaces RB3's button and the
pin (D-RB57). A double click on a tab still collapses. A ribbon of one fixed tab is always the line (D-RB56). JavaFX
cannot ask for the pointer, so `Auto` is a mouse's density there.

### 8.2 The single line

Each group shows its `essentials` as small controls, then a small arrow that opens the group's widest layout
as a popup (the arrow is left out where the group has nothing more), then a divider. At the end of the line
stands the overflow button "…". `essentials` is a priority list: its first entry is what the group keeps to
the last. On screen the essentials stand in the order of the group's widest layout, so a control is where
the classic ribbon has it.

When the width is short, `SingleLine.solve` takes the last essential away from the group that shows the
most (of two that show equally many, the later one), again and again, until the line fits or every group
shows one. Then it moves whole groups into the overflow, last group first, where they become headed sections
of a menu; the first group stays. Like the classic solver it is a function of the width alone, monotone, and
loses nothing.

Worked on Home's data: at 1024 px the line holds everything the groups name, 14 controls (paste, format
painter; family, size, bold, italic, underline, highlight, text colour; bullets, numbering, alignment; the
style list; find and replace) in 875 px. At 700 px the font group has given up highlight, text colour and the
family, in that order, and the line holds 11 controls in 657 px (canvas, artboard "Einzeilig und Mail").

The single line is not the classic ribbon with rows removed: its controls are a little larger (30 px against
26 px, icons 20 px against 18 px), because one row can afford it and a narrow window often means a small
screen.

*As built (RB4, E.10).* As written, with the measures of the canvas's artboard "Einzeilig": the line 44 px, controls 30,
drawings 20, split buttons and menus 44, the group's arrow 16, a gap of 13 px with a hairline, the overflow 30 with 4
before it. `LineForm` says what a control becomes in the line: a choice shown as buttons is one menu button that wears
the current option, the style gallery a list, a stepper the item's icon in place of its caption (D-RB58). The overflow
button is drawn only when a group is behind it, but the solver always keeps its room, so the line does not move when it
appears (D-RB59); the canvas draws it always. Both renderers measure their controls once and ask the one solver
(`SingleLine.Measure`), so a width gives the same line on both platforms. A strip too narrow for its tabs shows a
scroll button at each end where tabs are out of sight (F-RB23, D-RB64).

### 8.3 One tab

A ribbon with one tab draws no strip: the quick access items lead the line, and the ribbon's menu moves to
the line's end. This is the mail ribbon of 6.4, and what an application gets that wants "a good toolbar" and
no tabs.

Two things that would call for a strip take another form there. A contextual tab is a chip at the end of the
line, in the accent, that opens its groups as a popup in the overflow's form (10.6). And items that no
control places join the one tab as groups at its end instead of forming a "More" tab (16.3).

*As built (RB4, E.10).* A ribbon without a strip has no menu: there is no mode to choose and nothing to collapse
(D-RB56). Chips take their room from the line by the solver (D-RB61); their key tips are of one level with the
controls' (D-RB62). Items that no control places still make a tab "More", and with it a strip: the mail definition hides
what it does not place, so that it never happens there (F-RB38).

### 8.4 Density

Two densities, set by `RibbonOptions.density` or, with `Auto`, by the pointer: **mouse** (controls 26 px in
Classic, 30 px in the single line) and **touch** (40 px, more space between, the strip 44 px). Touch density
is for tablets and touch screens with a ribbon at the top; the phone has its own sizes (15.2). Classic at
touch density is possible and about 196 px high (44 + 152); Auto never chooses it.

*As built (RB4, E.10).* `RibbonLook` answers the density, and both renderers carry it: the browser asks the pointer's
media queries, JavaFX sets the pseudo-class `touch` where the application asks for touch. Its own sizes are not drawn
yet: a ribbon at touch density has a mouse's measures (F-RB36).

## 9. Keyboard, focus and key tips

### 9.1 Who has the focus

The document has it, and keeps it (principle 4).

- **A pointer never takes it.** A click on a button, a tab, a menu entry or a swatch runs the command and
  leaves the caret where it was. The browser's toolbar does this today by preventing `mousedown`; the JavaFX
  one by controls that are not focus traversable and `focusEditor` after a command. The ribbon keeps both.
- **A text field must take it**: the font, the size, a stepper. A press on another control ends the editing: what
  was typed is set first, and the command finds the focus in the document (E.3). Ember's model keeps the selection wherever
  the focus is, and both platforms have the means to give it back: in the browser `FocusController` captures
  a `SelectionBookmark` and restores it, and the Markdown control's `mobileAction` wraps its commands that
  way today; on JavaFX the view can keep its caret without the focus (`caretWhenUnfocused`). What is new is
  the look: while the focus is in the ribbon, in a popup or in the phone's sheet, the view draws the
  selection in an inactive colour, so that one sees what a command will apply to. *As built:* a browser shows
  nothing of the document's selection while an input has the focus, so the editor paints it then; JavaFX draws it
  whatever has the focus (E.4).
- **The keyboard enters on purpose** (9.2) and one key gives the focus back: `Esc`.
- **A command gives it back.** After a command that was run from the keyboard the focus returns to the
  document, as in Word: one enters the ribbon to do one thing. Repeating is cheap all the same, because the
  ribbon remembers the control used last (9.2). Controls that open something move the focus into what they
  open; a field in its edit state returns to the document on `Enter`.

### 9.2 Entering and leaving

| Key | JavaFX | Browser | Does |
| --- | --- | --- | --- |
| `Alt` pressed and released alone, `F10` | yes | no: both belong to the browser | focus to the selected tab, key tips shown (9.5) |
| `Alt+F10` | yes | yes | the same. It is the key rich text editors on the web have settled on for "to the toolbar" |
| `F6`, `Shift+F6` | yes | no: the browser's own pane switch | next and previous region of the editor: document, ribbon, an open pane (review, find), status bar. Entering the ribbon this way lands on the control used last in the selected tab, without key tips |
| `Ctrl+F6`, `Ctrl+Shift+F6` | yes | yes | the same. Word for the web uses exactly these |
| `Ctrl+F1` | yes | yes | collapse the ribbon to its tabs, or bring the panel back (8.1) |
| `Esc` | yes | yes | one step back: closes the open popup, else leaves the key tips' level, else returns the focus to the document |

The differences are forced, not chosen: in a browser `Alt`, `F10` and `F6` are the browser's (Chrome's list
of shortcuts gives `F6` and `F10` to its own toolbars), and a page that takes them breaks the browser for its
user. `Alt+F10` and `Ctrl+F1` are on no browser's list read for this plan. `Ctrl+F6` is on Chrome's, as "skip
to web contents", and Word for the web uses it all the same: a page that has the focus receives the key
first. S-RB2 presses all three in each engine. Both platforms accept the browser's keys too, so a user who
works in both learns one set.

"`Alt` alone" needs care on JavaFX and is S-RB1's first question: `AltGr` on a German keyboard arrives as
`Ctrl+Alt`, `Alt+Shift` switches the keyboard layout on Windows, and an input method may use `Alt` itself.
The rule is: key tips start when the left `Alt` goes down and up with no other key between and no other
modifier held, and never while a composition is open. A press of the mouse or another window in between ends it
too. *Built and tested* with the key sequences of all of these (E.4); `Alt` once more leaves the ribbon.

### 9.3 Moving inside

Two Tab stops (D-RB9), each with one roving focus: the **strip** and the **panel**.

| Key | In the strip | In the panel |
| --- | --- | --- |
| `Left`, `Right` | previous and next of: quick access items, tabs, the strip's menu. On a tab, the selection follows the focus | previous and next control in the row, across group borders |
| `Down` | into the panel, to the control used last in this tab, else the first | the control below; where there is none and the control has a popup, it opens (as in Word) |
| `Up` | nothing | the control above; from the top row, to the selected tab |
| `Ctrl+Left`, `Ctrl+Right` | first and last tab | first control of the previous and the next group |
| `Home`, `End` | first and last entry of the strip | first and last control of the panel |
| `Alt+Down` | opens the strip's menu when on it | opens the control's popup |
| `Enter`, `Space` | selects the tab and moves into the panel; runs a quick access item | runs the control (9.1) |
| `Tab`, `Shift+Tab` | to the panel; back to what is before the ribbon | to what follows the ribbon; to the strip |
| a letter or digit | with key tips shown: 9.5. Otherwise nothing | the same |

**The panel is a grid by geometry.** A group's layout mixes tall controls, stacks and strips, so "the control
below" is not an index. `FocusGrid.next(cells, from, key)` is a pure function of the controls' rectangles,
which the renderer has anyway: to the side, the nearest control that overlaps the line of travel; up and down,
the nearest that overlaps the column of travel, the greater overlap winning a tie. Sideways no column of a group is
passed over: where it has nothing on the line, its nearest control is next (D-RB22). The line of travel is
kept while one moves along it, the way a caret keeps its column, so going right across a tall button does
not drop to another row. Its tests run over every layout of every group of section 6: every control can be
reached from every other, and a step to the side and back ends where it began.

**Fields are cells with two states**, which is how the ribbon can do without a Tab stop per field (D-WL41
gave each field of the toolbar its own, and stays as it is for the toolbar). Reached by an arrow key, a
field shows the focus and its text is not being edited: arrow keys move on. A character, `F2` or `Enter`
starts editing, with the text selected; now the arrow keys belong to the text and `Alt+Down` opens the list.
`Enter` applies the value and returns to the document, `Esc` restores the old value and the first state. A
click goes straight to editing. It is the "editable cell" behaviour of a spreadsheet and of the ARIA grid
pattern.

**Unavailable controls stay in the order** (D-RB10). They take the arrow keys' focus, are named with their
state, and do nothing. A control that drops out of the order whenever the selection changes makes the
keyboard path to its neighbours unpredictable.

**The editor's shortcuts work from the ribbon.** With the focus in the strip or the panel, a chord the ribbon
does not use itself (`Ctrl+Z`, `Ctrl+B`) is handed to the document's bindings, so undo works from anywhere in
the editor. A field in its edit state keeps its own editing keys.

In the single-line mode the panel is one row and the same function applies. In popups: a menu has `Up`,
`Down`, `Home`, `End` and typing a first letter; a gallery, the swatches and the grid picker have the four
arrows; `Enter` chooses, `Esc` closes and returns the focus to the control that opened it. There are no
submenus (D-RB11): a menu that needs one is a dialog.

### 9.4 Regions

`F6` and `Ctrl+F6` walk the editor's regions in a fixed order: document, ribbon, pane, status bar. The
editors own the list (`EditorShell` gains nothing for it; the document controls register the regions they
mount). Outside the editor the keys are the application's; the editor only answers while the focus is in one
of its regions.

### 9.5 Key tips

Key tips give every control a name of one or two keys. The canvas shows both levels ("Tastentipps").

**Levels.** Level one names the tabs, the quick access items (digits, as in Word) and the strip's menu.
Typing a tab's tip selects it and shows level two: the controls of that tab. Typing a control's tip runs it,
opens it or starts editing it. `Esc` goes back one level; an arrow key ends the tips and leaves the focus
where it is, for ordinary navigation.

**Assignment** is `KeyTips.assign(targets, fixed)`, a pure function over the controls in visual order with
their labels:

1. Fixed tips first. `RibbonText` carries them per language (`keytip.<id>`) for the controls where a
   convention exists (V, X and C for paste, cut and copy, the digits 1 to 6 for bold to superscript) and for
   a tab that deserves tips made by hand.
2. If the remaining controls and the fixed single keys fit the alphabet, each control gets the first free
   letter of its label.
3. Otherwise controls are grouped by the first free letter of their label. A group of one gets that letter. A
   larger group gets two keys, the letter and the next free letter of each label.

By construction no tip is the beginning of another, so a tip fires on its last key without a pause and
without `Enter`. The prototype of this plan produced, for German: Start S, Einfügen E, Layout L, Referenzen
R, Sendungen N, Überprüfen U, Ansicht A, Tabelle T, Bild B, Kopf- und Fußzeile K. For Home's 32 controls it
gives correct but dull tips (SC for *Schriftart*, SH for *Schriftgrad*). Home is the tab one lives in, so it
gets a fixed table per language whose tips read as abbreviations (SA *Schriftart*, SG *Schriftgrad*, SF
*Schriftfarbe*); appendix C has both sets. The test in RB1 asserts the prefix property for every tab in every
language shipped, fixed tips included.

**Three rules that make tips worth learning.**

- *A tip does not depend on the width.* Tips are assigned over the tab's controls in the widest layout. When
  a control sits in a menu or in a collapsed group at the current width, typing its tip opens that popup and
  goes on to the control. What a user learns at one window size holds at every other.
- *A tip does not depend on the state.* Unavailable controls show their tip dimmed and do not fire; the others
  keep theirs.
- *Options have tips.* Each option of a segmented choice has its own (left, centred, right, justified), since
  each is a command to the user.

`KeyTipSession` is the state machine (idle, tabs, controls, prefix typed) with its transitions as a table;
the renderers show the tips it names and feed it keys. Tips are drawn over the lower edge of their control
and never cover its label; a tip is not announced by a screen reader, which has the names (11).

### 9.6 Screen tips and shortcuts

A control's screen tip has its name, its shortcut and one line of help (canvas, "Popups"). It appears after
a rest of 600 ms under the pointer or on the keyboard's focus, at once when another screen tip was up a
moment before, and goes on `Esc`, on a key, or when the pointer leaves. It never holds a control.

The shortcut comes from `ShortcutHints` (5.8) and is written for the platform and the language: `Strg+B` in
German, `Ctrl+B` in English, `⌘B` on a Mac. JavaFX formats with Scala EE UI's `ShortcutHint`; the browser
gets a twin of ten lines. The shortcut is also the control's `aria-keyshortcuts`.

At touch density there is no hover: a long press on an icon shows the control's name, and the phone's sheet
writes every name out.

## 10. Popups

### 10.1 One host, one set of rules

Menus, lists, swatches, galleries, the grid picker, a collapsed group and the single line's overflow are all
popups of one host per ribbon.

- **One at a time.** Opening one closes the other. The exception is a menu or list opened from inside a
  collapsed group or the overflow: two levels, never three.
- **Light dismissal.** A click outside, `Esc`, the focus leaving the editor, the window losing the focus, and
  a scroll or resize of what the ribbon sits in all close it.
- **Placement** is a pure function, `PopupPlacement.place(anchor, size, viewport)`: under the control and
  aligned with its start; above it where there is no room below; shifted sideways to stay 8 px inside the
  viewport; limited in height with a scroll inside where neither side has room. A popup never covers the
  control that opened it. Both platforms use the function, so a popup is in the same place on both.
- **Focus.** Opened with the pointer, a popup does not take the focus from the document. Opened with the
  keyboard, the focus moves into it, to the current entry or the first.
- **A choice closes it**, except in a collapsed group that holds fields: there the popup stays until it is
  dismissed, because one sets an indent and a spacing in one visit.

### 10.2 Menus

A menu entry has an icon, a label and, at the end, its shortcut. The options of a choice are radio entries
with the current one checked; toggles are check entries; a heading and a separator structure longer menus; a
dialog is the last entry and ends in an ellipsis ("Seite einrichten…").

A **split button** runs its item with the main part and opens related items with the arrow. Its menu repeats
the main item first, so that a keyboard user finds everything in one place and a touch user, for whom the two
parts are one target at phone size, loses nothing.

### 10.3 Colour

The colour control is a split button: a glyph over a bar in the colour used last, which the main part
applies, and an arrow that opens the swatches. One click repeats a colour, which is what one does with a
highlighter.

The popup, top to bottom: **Automatic** (for the highlighter: **No colour**), which removes the mark; a grid
of eight hues in five tints (the base colours, three lighter rows, one darker row); **Recently used**, up
to eight; **More colours…**, which opens the platform's colour dialog (`input type="color"` in the browser;
JavaFX has a colour picker and no dialog one could open by itself, so there a popup of the ribbon takes the colour as
`#rrggbb` or by hue, saturation and brightness). The palette is the item's `suggestions` where it has any, so the highlighter
gets a short row of light colours and an application sets its brand colours once.

Every swatch has a name ("Ton, heller 40 %") for its screen tip and for a screen reader. The current one has a
ring and a check mark, because a ring in a colour is no help to someone who cannot tell the colours apart.
Colour used last and the recent row are part of `RibbonState`, per item.

### 10.4 Galleries

The **style gallery in the panel** shows as many previews as the scaling gives it (two to six), two small
buttons step through the rest row by row, and a third opens the gallery whole: every style in a grid of
three, drawn from its `Preview` with its name under it, the current one ringed, and under the grid "Clear
formatting". A preview is the style's own font, weight and colour at a size that fits the cell, never the
style's real size.

A preview of a style *in the document* while the pointer rests on it is left out on purpose (non-goal, RB7):
it changes the document under a pointer that only looks, and it needs a transaction the model would have to
roll back.

The **symbol gallery** opens from a button: a row of the symbols used last (kept in `RibbonState`) and a grid
of about eighty in groups: currency, punctuation and typographic marks, arrows, mathematics, Greek. The set is
data of the core module. A search by name is RB7.

### 10.5 The grid picker

A grid of ten by eight cells. The pointer, a dragging finger or the arrow keys extend a rectangle from the
top left corner; a line above the grid says what it is ("Tabelle 4 × 3", columns first, as German and English
both say it); a click, lifting the finger or `Enter` inserts. Under the grid, "Tabelle einfügen…" opens the
dialog with two numbers, which is also the way for a larger table and the accessible way: a screen reader
user gets two number fields instead of eighty cells.

### 10.6 A collapsed group, the overflow

A collapsed group opens as a small floating panel: the group's widest layout, its label, its launcher. Inside
it the keys of 9.3 apply. The single line's overflow is the same idea with several groups under each other,
each under its name, in a popup that scrolls when it must.

*As built (RB4, E.10).* A group in a popup takes the widest of its layouts there is room for in the window or on the
screen; in the overflow's popup and a chip's a group is as high as its controls, with a hairline between two (D-RB63).

### 10.7 Dialogs

A launcher and every entry that ends in an ellipsis open a `DialogForm` through the hosts that exist
(`FormDialog`, `FxFormDialog`); nothing changes there. The five new dialogs (link, picture from an address,
alternative text, insert table, table properties) are `DialogForm`s like the others, and link and picture
go through `EditorDialogService`, which the profile has for them already.

*Built in RB2 and finished in RB5 (E.7).* The five are forms of `ember-actions` (`RibbonForms`) that each platform
shows as it shows the font dialog; link and picture did not need `EditorDialogService`. A dialog is called by what it
does: Insert Link, or Edit Link with the caret in a link. An address is read as one types it, as Word reads it:
`www.example.org` gets `https://`, a mail address `mailto:`, the rest is the profile's link policy's; without an address
the dialog says so and stays. A link typed by the dialog leaves the caret behind it (D-RB44). A form of one group gives
the group no name, a text of several lines has its label over it (D-RB43), and the fields of every group stand in one
line on both platforms (D-RB46). A dialog is the editor's native modal one; whether it becomes a window of Scala EE UI's
viewport is Q-RB5.

## 11. Accessibility

**Roles in the browser.**

| Part | Element and role |
| --- | --- |
| the ribbon | a `div` with `role="region"` and a label ("Menüband"), so that it is a landmark |
| quick access | `role="toolbar"` with a label |
| tab strip | `role="tablist"`; tabs are `button`s with `role="tab"`, `aria-selected`, `aria-controls` |
| panel | `role="tabpanel"` labelled by its tab, holding one `role="toolbar"` |
| group | `role="group"` labelled by its visible label |
| button, toggle | `button`; `aria-pressed` with `"mixed"` where the selection is mixed |
| split button | two `button`s in a `role="group"`; the arrow has `aria-haspopup="menu"` and `aria-expanded` |
| menu button, menu | `button` with `aria-haspopup="menu"`; `role="menu"` with `menuitem`, `menuitemradio`, `menuitemcheckbox` |
| segmented choice | `role="radiogroup"` of `button`s with `role="radio"` and `aria-checked` |
| field | `input` with `role="combobox"`, `aria-expanded`, `aria-controls` to a `listbox` |
| stepper | `input` with `role="spinbutton"`, `aria-valuenow`, `aria-valuetext` with the unit; the two step buttons are not Tab stops |
| check | `button` with `role="checkbox"` and `aria-checked`, drawn by the ribbon: one look on both platforms |
| list (`Dropdown`) | `button` with `role="combobox"` that one only selects from; `aria-expanded`, a `listbox` |
| gallery | `role="listbox"` with `option`s; in the panel one stop of the keyboard, which opens the gallery whole |
| swatches, grid picker | `role="grid"` with `gridcell`s; the label above the grid is a live region |
| key tips, screen tips | key tips are `aria-hidden`; a screen tip is `role="tooltip"`, referenced by `aria-describedby` |

Every control's accessible name is its label; an icon-only button has it as `aria-label`. An unavailable
control has `aria-disabled="true"` and not `disabled`, so that it stays in the order (D-RB10). One polite live
region per ribbon speaks the few things that happen without the user's doing: a contextual tab that appears
(6.2).

**JavaFX.** *As built (E.3):* the ribbon's controls are `Button`s, `ToggleButton`s and `TextField`s without
Modena's style classes, each with the `AccessibleRole` of what it is: `MENU_BUTTON`, `RADIO_BUTTON`,
`CHECK_BOX`, `COMBO_BOX`, `SPINNER`, `LIST_VIEW`, `TAB_ITEM` inside a row that reports `TAB_PANE`. JavaFX's own
`MenuButton`, `ComboBox` and `Spinner` bring a look, popups and keys of their own, which are not the ribbon's. A
control that cannot be used says so (`DISABLED`) and is no disabled node, which would take no focus. A
contextual tab that appears is not spoken: JavaFX 25 has no live region (F-RB7).

**Seeing.** Text has a contrast of 4.5 to 1 or more against its ground in the light and the dark tokens
(the labels' muted ink on the strip: 4.9 to 1; on the panel: 5.2 to 1). The focus ring is 2 px of the accent
with a gap of 1 px. Pressed is a fill and a line, mixed is a bar, current is a ring and a check: no state is
told by hue alone, and state wins over the pointer. Under forced colours (Windows contrast themes) the tokens map to system colours, buttons
get a border, and pressed uses `Highlight`. Sizes are in `rem` in the browser and in `em` on JavaFX, so text
zoom scales the ribbon, and at 200 % zoom `Auto` goes to the single line by the rule of 8.1 instead of
overflowing.

**Reaching.** A control is 26 px at mouse density (WCAG 2.2 asks for 24), 40 px at touch density and 44 px on
a phone.

**Motion.** A popup fades in over 80 ms and the phone's sheet slides; both are off under
`prefers-reduced-motion`. Nothing else moves.

**Testing.** The headless parts are tested as said. Each renderer has a test that walks every control of
every tab with the arrow keys and compares the roles and names it meets with a golden list. And RB3 ends with
a hand test with a screen reader on each platform (NVDA with Firefox and Chrome; NVDA or Narrator with
JavaFX), which no automated test replaces. The Word-level plan has the same test still open for the
document itself.

## 12. Visual design

The design canvas **"Ember Ribbon"** holds the look as fifteen artboards. Not drawn, because they follow from
the same parts: the collapsed state, touch density, forced colours, a contextual chip in a ribbon of one tab,
the "More" tab and a phone in landscape. It
is the owner's private canvas (`https://claude.ai/artifact/1xDRmzunjqZokwZSLnSgAd`); its artboards can be
exported as pictures into this repository when the plan is accepted. The artboards are drawn from the same
data as section 6 and with German labels, so what they show is what the definition gives.

| Artboard | Shows |
| --- | --- |
| Klassisch, 1280 px · 1024 px · 800 px | Home at three widths: the same ribbon, chosen by the solver |
| Aufbau, Maße, Zustände | the parts by number, the measures, the six states of a button, the tokens |
| Kontext: in einer Tabelle | the Table tab while the caret is in a table |
| Tastentipps | key tips for the tabs, then for Home |
| Popups | menu, split button, colour, grid picker, open gallery, symbols, a collapsed group, a screen tip |
| Einzeilig und Mail | the single line at 1024 and 700 px, the mail ribbon |
| Dunkles Thema | the Insert tab in the dark tokens |
| JavaFX, aus Modena abgeleitet | Home as the JavaFX stylesheet draws it by default |
| Alle Registerkarten | all ten tabs in their widest layout |
| Handy: beim Tippen · Befehlsblatt · in einer Tabelle · Unterseite Schriftfarbe | the phone (15) |

### 12.1 The idea

**A notebook tab over a calm panel.** The strip is the desk's colour and holds plain words. The selected tab
is a piece of the panel's paper that reaches up into the strip: the panel's fill, rounded upper corners, a
line of the accent along its top. The panel is one quiet surface. Groups are separated by a hairline, not
boxed, and named in small muted type along the bottom. A control has no frame until the pointer is on it;
only fields have a hairline and the page's white, because one types in them.

**One accent, used for five things:** the selected tab's line, a pressed control (a soft fill and an inner
line), the focus ring, the current entry of a gallery, and the contextual tab, which is a soft chip in the
accent after a divider so that it reads as an extra that will go again.

It is deliberately not Office's ribbon: none of its colours, shapes, icons or its backstage view. What it
shares with Word is what users rely on: the tabs' names and order, where a command is, and the keys.

### 12.2 Tokens

The browser's stylesheet reads custom properties and ships two sets of values; an application overrides any
of them on the ribbon's root.

| Token | Light | Dark | For |
| --- | --- | --- | --- |
| `--ember-ribbon-canvas` | `#f7f6f2` | `#1d211f` | the strip, the status bar |
| `--ember-ribbon-panel` | `#fffefa` | `#252a27` | the panel, the selected tab, popups |
| `--ember-ribbon-ink` | `#2c302d` | `#e5e8df` | text and icons |
| `--ember-ribbon-muted` | `#676e66` | `#a1aa9e` | group labels, hints |
| `--ember-ribbon-line` | `#dedfd6` | `#3b443d` | hairlines |
| `--ember-ribbon-hover` | `#efeee8` | `#303632` | a control under the pointer |
| `--ember-ribbon-accent` | `#af491f` | `#f0a276` | selected, focus, current |
| `--ember-ribbon-accent-soft` | `#f8e9dc` | `#423125` | pressed, the contextual chip |
| `--ember-ribbon-accent-line` | `#d9a586` | `#8c5b3f` | the line inside a pressed control |
| `--ember-ribbon-field` | `#ffffff` | `#1d211f` | a field's ground |
| `--ember-ribbon-field-line` | `#c3c6ba` | `#4a544c` | a field's border |
| `--ember-ribbon-disabled` | `#9a9f96` | `#727b72` | an unavailable control |
| `--ember-ribbon-radius` | `6px` | `6px` | controls, popups |
| `--ember-ribbon-shadow` | two soft layers | two darker layers | popups |

The light values are the demo's. `data-theme="light"`, `"dark"` or `"auto"` on the root chooses the set;
`auto` follows `prefers-color-scheme`. In the dark set the page stays paper white (canvas, "Dunkles Thema"):
the document's colours are the document's, and what one prints is not dark.

### 12.3 Measures

| | Mouse | Touch | Phone |
| --- | --- | --- | --- |
| tab strip | 36 px | 44 px | none |
| panel, classic | 110 px: three rows of 26 px with 2 px between, the group label 16 px, padding | 152 px | none |
| panel, single line | 44 px | 52 px | quick bar 48 px |
| small control | 26 × 26 px, icon 18 px | 40 × 40 px, icon 22 px | 44 × 44 px, icon 22 px |
| single-line control | 30 px high, icon 20 px | 40 px | |
| large button | 82 px high, icon 30 px, label on one or two lines | 124 px | |
| label | 12.5 px; group label 11 px; field 13 px | 14 px | 16 px in the sheet |
| gallery preview | 78 × 78 px | 96 × 96 px | a list row |
| sheet row | | | 48 px |

A large button's label may break once, at a place the text names (a soft hyphen, U+00AD, in the German labels:
`Seiten·umbruch`, `Tabellen·eigenschaften`, the dot standing for it), never in the middle of a word by the layout's choice.

### 12.4 Type

The ribbon sets no typeface. In the browser it inherits the application's (`font: inherit`); the canvas shows
Inter as a stand-in. On JavaFX it is the scene's font, Segoe UI on Windows under Modena. Sizes are relative
to it. Numbers in fields and steppers use tabular figures where the font has them, so a value does not shift
while it steps.

### 12.5 Icons

One family, Material Symbols Outlined at weight 400 (5.7), in the text colour, at 18 px in a small control,
20 px in the single line, 22 px on a phone and 30 px in a large button. Every item's icon was chosen by
looking at the drawing, not by its name (appendix B lists the 134 of RB1; RB4 added `crop`, `rotate_right`,
`rotate_left` and `lock`, E.11), with three rules: the same icon never
stands for two commands on one tab; an option of a choice has its own icon where it is shown as a button;
and a colour mark is drawn by the control, not by the icon. Four items that only ever stand in a menu have no
icon.

### 12.6 States

Normal, under the pointer, pressed, mixed, with the keyboard's focus, unavailable (canvas, "Aufbau, Maße,
Zustände"). While the mouse button is down a control is a shade darker than under the pointer. A toggle that
is on and under the pointer keeps the pressed look: state wins over hover.

### 12.7 JavaFX

`ember-fx-ribbon.css` draws the same shapes with JavaFX's means and takes its colours from **Modena's
looked-up colours** (`-fx-base`, `-fx-background`, `-fx-control-inner-background`, `-fx-accent`,
`-fx-focus-color`, `-fx-text-base-color`, `-fx-box-border`). An application that restyles Modena, a dark
variant included, gets a ribbon that follows without a line of ribbon CSS, and the ribbon does not look
foreign among the application's other controls. That is why the JavaFX artboard is grey and blue with a
radius of 3 px: it is Modena's default, not a second design.

The warm look of the browser is one step away: the stylesheet defines its own looked-up colours
(`-ember-ribbon-accent`, `-ember-ribbon-panel` and so on) with Modena's as their defaults, and the demo sets
them. JavaFX 25 has CSS media queries (`prefers-color-scheme`), which the stylesheet does not need for itself
because it derives from Modena, and which an application's own theme may use.

## 13. The browser's renderer

`EditorRibbon` in a new module `ember-ribbon` (Scala.js), beside `ember-toolbar` and built with the same
means: Scala EE UI's `html` elements, the items' own state functions, and the editor's refresh after a change
of selection or document.

### 13.1 Structure

```html
<div class="ember-ribbon" role="region" aria-label="Menüband"
     data-mode="classic" data-density="mouse" data-theme="light" lang="de">
  <div class="ember-ribbon__strip">
    <div role="toolbar" aria-label="Schnellzugriff">…</div>
    <div role="tablist">
      <button role="tab" aria-selected="true" aria-controls="…">Start</button>
      …
      <span class="ember-ribbon__divider" aria-hidden="true"></span>
      <button role="tab" class="ember-ribbon__tab--context">Tabelle</button>
    </div>
    <div class="ember-ribbon__trail">…</div>
  </div>
  <div role="tabpanel" aria-labelledby="…">
    <div role="toolbar" aria-label="Start">
      <div role="group" aria-labelledby="…" data-group="font" data-layout="1">
        <div class="ember-ribbon__body">columns of controls</div>
        <div class="ember-ribbon__label">Schriftart</div>
        <button class="ember-ribbon__launcher" aria-label="Schriftart: alle Einstellungen">…</button>
      </div>
      …
    </div>
  </div>
  <div class="ember-ribbon__live" aria-live="polite"></div>
</div>
```

`data-mode`, `data-density` and `data-layout` are the hooks for the stylesheet `ember-ribbon.css`; nothing is
styled inline but the positions of popups. One finding about names (F-RB1): the toolbar's grouped mode is
called "ribbon mode" in the code today, with the class `ember-ribbon-group` and `RibbonMobileQuery`. The new
component's classes are the block `ember-ribbon` with `__` elements, which cannot collide, and the toolbar's
names stay as they are because applications style them; the documentation will call the old thing the
grouped toolbar.

### 13.2 Measuring and solving

A measurer inside the ribbon's root, out of sight but styled like the panel, holds each layout of each group
of a tab once, when the tab is first shown, and reads its width (`getBoundingClientRect`). The numbers are cached by tab, group, layout,
density and language and thrown away when `document.fonts` finishes loading a face, because a label set in a
fallback font has another width.

A `ResizeObserver` on the ribbon's container hands the width to `RibbonScaling.solve`, in an animation frame.
The result is compared with the last one and the panel is touched only when a group's layout changed. The
ribbon's height does not depend on the result, so observing its width cannot loop.

### 13.3 The pointer

`mousedown` on the ribbon is cancelled unless it lands in a text input, as the toolbar cancels it today: the
focus stays in the document, the selection stays in the DOM, and `click` runs the command. The same holds inside
popups. `pointerdown` is left alone: the light dismissal of 13.4 goes by it (E.4).

### 13.4 Popups

Popups are elements with `popover="auto"` inside the ribbon's root. The browser then puts them in the top
layer, above everything and outside every clipping ancestor, and closes them on a click outside and on
`Esc`; a popup opened from inside another is nested by the platform and leaves its parent open, which is the
two-level rule of 10.1. The Popover API has been in every engine since April 2024 (MDN lists it as widely
available) and the Markdown control relies on it already (`NativeEditorToolbar`), so there is no fallback.

Position comes from `PopupPlacement` (10.1) and is written as fixed coordinates. CSS anchor positioning would
do it without script, and is not used: it reached the last of the three engines only in January 2026, JavaFX
needs the function anyway, and one function keeps a popup in the same place on both platforms.

### 13.5 Before the script runs

Where an application renders on the server, the ribbon comes as its strip and an empty panel of the right
height. The server cannot know the width, and a panel filled by a guess would rearrange itself in front of
the user. This way nothing shifts: the panel fills when the script has measured, in the frame in which the
editor becomes usable at all. *Not built:* `DocumentEditor` is mounted in the browser only, so there is no server
render of it that a ribbon could join.

### 13.6 The clipboard buttons

The browser's clipboard reaches Ember through events today: `BrowserClipboardController` answers the
browser's `copy`, `cut` and `paste` and reads or writes three representations (`ClipboardMime`): the editor's
own JSON (`application/x-ember-editor+json`), HTML and plain text. A button has no such event. What it can
use instead differs per command, and the differences are the platform's:

| Button | How | What the user meets |
| --- | --- | --- |
| Copy, Cut | `document.execCommand("copy")` in the click. The selection is still in the editor (13.3), the browser fires the same event the key does, and the controller writes all three representations. Where the call is refused: `navigator.clipboard.write` with HTML and plain text | nothing; it works as the key does |
| Paste | `navigator.clipboard.read()`: HTML, plain text, a picture | Chromium asks once for the permission to read the clipboard; Firefox and Safari show a small "Paste" bubble at the pointer on every use, which must be clicked. Where reading is refused or the page is not a secure context, the button says "Mit Strg+V einfügen" in a screen tip, which is what every web editor falls back to |
| Paste as text | `navigator.clipboard.readText()` | the same |

One loss follows and should be decided, not discovered: the asynchronous clipboard does not hand a page the
editor's own JSON, only the standard types. A paste by button between two Ember editors therefore goes
through HTML, while `Ctrl+V` keeps the lossless path. The remedy is to carry the fragment inside the HTML the
editor writes, as an attribute, and to prefer it when reading; other editors do the same. *Built in RB2 (E.2):* the
attribute is on the first element, with a mark of the text it came with, so that a fragment whose text another
program changed does not count; an editor without a chrome writes its HTML as before. Chromium's sanitising leaves
it alone (E.4).

A page that is not a secure context has no asynchronous clipboard. `ShellClipboard` then offers copy and cut
only, and paste and paste as text are left out by the rule of 5.1. `EditorShell.clipboard` is `None` only
where a platform has no clipboard at all.

### 13.7 Cost

Nothing for an application that does not mount it. For one that does: the core module, the renderer, the
stylesheet and the icons. The 134 drawings were 28 kB of path data, 11 kB compressed; the four of RB4 add 1.4 kB (E.11). RB1 and RB3 report the
real bundle sizes against the bundles of the release before, in the way the Word-level gates do (E.5); this plan
sets no budget before there is a number.

At run time a change of selection asks the 30 or so items of the visible tab and three context predicates,
and writes to the DOM only where a state changed.

### 13.8 Tests

The headless suites cover the decisions. The browser adds, in the existing Playwright harness and in the
three engines: the roles and names met by walking every tab with the arrow keys, against a golden list; the
layouts the DOM shows at a series of widths, against what the solver says for the measured widths; that no
popup leaves the viewport at its four corners; that a click on any control leaves `document.activeElement`
and the selection where they were; the keys of 9.2; and the clipboard buttons, with the permission granted
in Chromium and the refusal path in the other two. RB4 adds `ribbon-line.spec.mjs`: the line at a series of widths
against the solver, `Auto` and the ribbon's menu, the line's keys and key tips, the mail ribbon against its golden list
and its chips (E.10).

## 14. The JavaFX renderer

`FxEditorRibbon` in a new module `ember-fx-ribbon`, beside `ember-fx-toolbar`. The dialogs are that module's
(`FxFormDialog`, through the editor's host); fields, menus and lists are the ribbon's own.

### 14.1 Scene graph

```
FxRibbonPane                        Region, style class "ember-ribbon": asks the solver in layoutChildren
├─ measurer                         out of sight: every layout of a tab, once
├─ panel                            a Region of fixed height; its groups scroll where even the narrowest do not fit
│   └─ group                        body (columns) over a label row with the launcher
├─ strip                            HBox, over the panel's line
│   ├─ quick access                 Buttons
│   ├─ tabs                         ToggleButtons in a row that reports TAB_PANE; contextual ones after a divider
│   └─ trail                        the button that leaves the tabs alone
└─ key tips                         labels over everything, transparent for the mouse
```

| Control (5.3) | JavaFX |
| --- | --- |
| button, toggle | `Button`, `ToggleButton` |
| split | two `Button`s in one frame, at every size: JavaFX's own split button has its arrow at the side only, and Modena's look |
| menu, choice as a menu | a `Button` that opens a `Popup` with the menu's entries, `Button`s with the roles of menu items |
| segmented choice | `ToggleButton`s with the role of radio buttons |
| field | a `TextField` and a `Button` in one frame; the list in a `Popup` |
| list | a `Button` with the role of a combo box; the list in a `Popup` |
| stepper | a `TextField` and two `Button`s in one frame |
| check | a `ToggleButton` with the role of a check box and the drawing of one |
| colour | the split composite; a `Popup` with the swatches |
| gallery, grid picker | cells in a `GridPane`, in the panel and in a `Popup` |

Mnemonic parsing is off on every control: labels may hold an underscore, and `Alt` is the ribbon's (9.2).

### 14.2 Icons

An icon is an `SVGPath` with the drawing's path, scaled from the drawing's square of 960 units to the size
asked for and placed in a box of exactly that size; its fill is a looked-up colour, so the stylesheet turns it
with the text. The obvious shortcut, a `Region` with the path as `-fx-shape` and `-fx-scale-shape`, is not
taken: it scales the path's own bounds to the box, so a minus sign would grow into a bar and nothing would
sit where the designer put it.

Weight 400 is crisp at 18 px at 100, 125 and 150 % (E.4); there is no second weight.

With the icon set in place, `FxEditorToolbar` can show icons too, by an option. That closes item 6 of 2.4
for applications that keep the toolbar. It is not built and in no phase yet.

### 14.3 Layout

The panel builds every layout of the visible tab's groups once, measures them with `prefWidth` after
`applyCss`, and in `layoutChildren` asks the solver for the current width and shows the chosen layout of each
group. Its preferred height is a constant and its minimum width is zero, so the ribbon never pushes a window
wider and never changes the height of what is under it. The cache is cleared when the window gives the ribbon's
texts another font; the output scale does not change a width.

### 14.4 Popups, keys, style

Every popup, the menus among them, is a `Popup` with `autoHide` that does not swallow the press outside, placed by
`PopupPlacement` in screen coordinates against the visual bounds of the screen the ribbon is on: one look and one
placement, which a `ContextMenu` of Modena's would not have (D-RB31). Their nodes are not focus traversable.

Keys are an event filter on the editor's root. Two interactions with the application are settled by rule:
where the scene has a `MenuBar`, plain `Alt` and `F10` stay the menu bar's, as JavaFX and Windows have it,
and the ribbon answers `Alt+F10` and `F6`; and the filter acts only while the focus is inside the editor.

The stylesheet is the control's user agent stylesheet (`getUserAgentStylesheet`), so an application's own
stylesheets win over it without `!important`. Style classes: `ember-ribbon` and `ember-ribbon-…`
(`-tab`, `-context`, `-panel`, `-group`, `-large`, `-medium`, `-small`, `-popup`, `-tip`, …); pseudo-classes
`selected`, `mixed`, `showing`, `unavailable`, `editing`, `collapsed`.

JavaFX 25's `HeaderBar` would let the strip share the window's title bar, as Office does. It is a preview
feature behind a flag, so it is not used; it goes on the list for RB7.

### 14.5 Tests

Acceptance tests with `ember-fx-testkit`, as the other JavaFX modules have: the same keyboard walk against
the same golden list of names as in the browser, layouts at a series of widths against the solver, popups
inside the screen's bounds, a click that leaves the focus owner unchanged, and the `Alt` rule fed with the key
sequences of `AltGr`, `Alt+Shift` and `Alt+Tab`. RB4 adds `FxRibbonLineSpec`, the twin of the browser's line tests,
over the same golden lists (E.10).

## 15. Phones

The owner asked this separately, so it gets a direct answer first.

**A phone does not get a ribbon.** It gets two things made from the same definition: a **quick bar** that
sits directly above the on-screen keyboard and holds what one needs while typing, and a **command sheet**
that takes the keyboard's place and holds everything else, organised by the same tabs. Four artboards of the
canvas show it.

### 15.1 Why not a ribbon

- **Width.** A phone is 320 to 430 px wide. Home needs 445 px with every group at its narrowest (7.5).
- **Height.** The keyboard takes about two fifths of the screen. A ribbon at the top would leave a few lines
  of text between two bars.
- **Reach.** The thumbs are at the bottom, where the keyboard is. The top of the screen is the far end.
- **No hover, no key tips**, and a finger needs 44 px.
- **Word does not try either**: its phone apps show a bar above the keyboard and a palette that opens from
  it, with a menu for the tabs. Users who know that will find Ember's phone familiar.

Today's phone layout, the toolbar's accordion at the top of the page, has the reach and the height against
it and scrolls away while one types.

### 15.2 The quick bar

48 px high, across the width, docked to the top edge of the keyboard. Without an on-screen keyboard (a
hardware keyboard, or no caret yet) it sits at the bottom of the screen above the safe area.

```
 ┌───────────────────────────────────────────────┐
 │ ↶  ↷ │  F   K   U   ✎   A   •≡  1≡  ⇤  ⇥  … ┊ ⌃ │
 └───────────────────────────────────────────────┘
   pinned   scrolls sideways, fades at the edge   pinned: opens the sheet
```

- Buttons are 44 × 44 px with icons of 22 px and no labels; a toggle shows its pressed state.
- **Undo and redo are pinned** at the start: on a phone, undo is the command one wants most after a wrong
  tap.
- The middle **scrolls sideways** and fades at its end to show that it goes on. It holds the `touch` list of
  the tab that leads (below); Home's is bold, italic, underline, highlight, text colour, bullets, numbering,
  the two indents, alignment and the style.
- The **sheet button is pinned** at the end, under the right thumb.
- A control that needs a choice (alignment, style, a colour's arrow) does not open a popup over the text. It
  opens the sheet at that page. There is one mechanism for "more", not two.
- Cut, copy and paste are not on the bar. The phone's own callout at the selection has them, in the place
  users look for them, and without the clipboard's permission questions (13.6).

### 15.3 Context leads

The bar changes with the selection, by the contexts of 6.2. In a table it leads with a chip that names the
context ("Tabelle") and the Table tab's `touch` list: row below, column to the right, merge, split, delete,
alignment. The text commands follow after a divider and are a swipe away. The chip is a button: it opens the
sheet on the Table tab.

This is the same rule as on the desktop, turned around. There the tab appears and waits, because the panel
is big and jumping would hurt. Here the bar is small and what the context offers is exactly what one cannot
reach otherwise, so it goes first. Undo, redo and the sheet button never move.

### 15.4 The command sheet

The sheet slides in **where the keyboard was and at the keyboard's height**. That is the idea that makes it
calm: the document above does not move or resize when one switches between typing and commands. The height
is the last keyboard height measured in this orientation (kept in `RibbonState`); before there is one, 45 %
of the screen, and never less than 260 px.

```
 ┌───────────────────────────────────────────────┐
 │ [Start ▾]                          ↶   ↷   ⌨ │   header, 48 px
 ├───────────────────────────────────────────────┤
 │ Schriftart                                    │   a group is a section
 │ ┌───────────────────────────────────────────┐ │
 │ │  F     K     U     S     x₂     x²        │ │   toggles are one strip
 │ └───────────────────────────────────────────┘ │
 │ Schriftart                      Georgia    ›  │   a row opens a page
 │ Schriftgrad                    −   11   +     │   a number steps in place
 │ Schriftfarbe                        ●      ›  │
 │ Absatz                                        │
 │ …                                             │   scrolls
 └───────────────────────────────────────────────┘
```

The header holds the tab chooser (a button with the tab's name that opens the list of tabs, contextual ones
first), undo and redo again, and the keyboard button that gives the keyboard back. On a page reached from a
row, the chooser's place is taken by a back arrow and the page's title (artboard "Unterseite Schriftfarbe").

`TouchSheet.of` derives the sheet from a tab's widest layouts, so nobody writes a phone definition:

| In the group's layout | In the sheet |
| --- | --- |
| toggles in a row (bold, italic, underline…) | one strip of 44 px buttons |
| a choice with an icon per option and at most five options | a strip, one pressed |
| any other choice, a field, a gallery, a colour | a row with the current value and a chevron; its page is a list with a check mark, the gallery with its previews, or the swatches at 44 px |
| a stepper | a row with minus, the value and plus |
| a button, a dialog | a row; a dialog opens as a full page with "Fertig" and "Abbrechen" in its header |
| a split button, a menu | the main command as a row, the entries as rows under it |
| a check | a row with a switch |
| the grid picker | two steppers, columns and rows, and "Einfügen" |
| the launcher | a last row "Mehr…" that opens the group's dialog as a page |

Rows are 48 px high with the label at 16 px. A choice on a page applies at once, so one sees it in the
document above; a list of exclusive options then goes back by itself. A tap in the document closes the sheet
and brings the keyboard back with the caret where the tap was.

### 15.5 Keyboard and viewport

What the two mobile engines do was checked for this plan (appendix D), because the design rests on it:

- **Both resize only the visual viewport when the keyboard opens**: Safari on iOS, and Chrome on Android since
  version 108. An element fixed to the bottom of the page stays where it was and the keyboard covers it.
- So the bar is placed from `window.visualViewport`: its top is the visual viewport's offset plus its height
  minus the bar's height, updated on the viewport's `resize` and `scroll` events. The Markdown control places
  its panels the same way today, so the technique is in the repository.
- Chrome on Android lets a page ask for the old behaviour (`interactive-widget=resizes-content` in the
  viewport meta tag). It is the page's choice and iOS has no such key, so the bar must not depend on it; with
  it set, the same code still gives the right place.
- Chromium has a VirtualKeyboard API that tells a page the keyboard's rectangle and lets it hide the keyboard
  while a field keeps the focus. It is experimental and one engine's, so the design does not rest on it; it
  may improve the sheet on Android (below).

**How the sheet takes the keyboard's place.** The baseline works everywhere: the editor's input surface
gives up the focus, the system closes the keyboard, and the sheet stands in the space it leaves. The model
keeps the selection and the view draws it as inactive (9.1), so every command of the sheet has its target in
sight. The keyboard button puts the focus back inside its own tap, which is the only moment a browser allows
a page to open the keyboard. Two refinements keep the caret alive while the sheet is up, and S-RB3 tries
them: `inputmode="none"` on the surface for as long as the sheet is open, and on Chromium the VirtualKeyboard
API's `hide()`.

### 15.6 Focus, selection, composition

- **A tap on the bar does not take the focus**, by the pointer rule of 13.3. The keyboard stays up and the
  caret stays in the text.
- **The system's handles and callout are left alone.**
- **The caret stays in sight.** When the bar, the keyboard or the sheet appears, the editor scrolls the caret
  into the part of the document that is still visible; the bar adds its 48 px to what counts as covered.
- **Commands during a composition are the hard part.** Commands are unavailable while the input controller is
  composing (`ControllerState.Composing`), which is right on a desktop, where a composition is short and
  deliberate. Android's keyboards compose almost every word as it is typed, so by that rule the bar would be
  grey most of the time. On touch the bar's commands therefore stay enabled during a composition, and a tap
  first asks the input controller to settle: finish the composition, take its text into the model, then run
  the command. Whether a page can make every keyboard finish a composition without closing it is not
  something to assume; it is S-RB3's main question, and the reason the phone has a spike of its own.

### 15.7 Sizes, tablets, landscape

- A **tablet** is not a phone: from 640 px of width the editor shows the single line at touch density at the
  top (8.1), and iPadOS and Android have their own bar above a tablet's keyboard. An application may ask for
  the quick bar on a tablet too (`TouchOptions.quickBar`).
- **Phone in landscape**: little height is left above the keyboard. The bar stays, since it is the only way
  to the commands, and the sheet opens over the whole height with a close button.
- **The mail composer on a phone** gets the same bar from the mail ribbon's `touch` list: bold, italic,
  underline, bullets, numbering, link, picture.
- **JavaFX has no phone layout.** It is not a target there; JavaFX on a touch screen uses the touch density
  of 8.4.

The phone's two components are a module of their own, `ember-ribbon-touch` (D-RB13). A desktop application
that never meets a phone does not link them, and `Auto` then stops at the single line. An application asks
for them by naming `TouchRibbon.addition` where it would name `EditorRibbon.addition` (16.1).

## 16. Into the editors

### 16.1 Switching it on

The editors' options are case classes, and 3.x gives a case class no new field. The ribbon therefore comes in
the way the page module and the review do, as an addition (D-RB2). `EditorAddition` has a default for each of
its members, so an addition that brings nothing but a command surface is small:

```scala
// ember-document-control; ember-fx-document-control has the twin, whose chrome is a Node
/** An addition that brings the editor's command surface. With one among its additions, the editor mounts
  * that chrome where the toolbar would be.
  */
trait EditorChromeAddition extends EditorAddition:
  def chrome(host: EditorChromeHost): EditorChrome
```

`EditorChromeHost` is what the editor hands over: the `EditorParts` of 5.4, the toolbar's groups as the editor
builds them today, the additions in use, the dialog host, and the regions for `F6` (9.4). `EditorChrome` is
what comes back: the component to mount, `refresh()` after a change of selection or document, `focus()` for
the walk through the regions, and `dispose()`. The editor finds the addition by its type, as it finds a
`DocumentViewAddition` (D-WL202). Where there are two, the last one wins, so that a list of defaults can be
overridden by appending.

The trait sits in the document controls, beside `DocumentViewAddition`, and the ribbon's modules depend on
them, as the review's platform modules do (`ember-browser-review`, `ember-fx-review`). The document controls
know nothing of the ribbon.

An application writes one entry more than today:

```scala
// browser
DocumentEditorOptions(
  // text, view, profile, spelling, pages as before
  additions = Vector(PageActions, HeaderFooterActions, ReferenceActions, MailingsActions, review,
    EditorRibbon.addition(RibbonOptions().withIcons(EmberIcons)))
)

// JavaFX: the same line with FxEditorRibbon
FxDocumentEditorOptions(
  additions = Vector(PageActions, HeaderFooterActions, ReferenceActions, MailingsActions, review,
    FxEditorRibbon.addition(RibbonOptions().withIcons(EmberIcons)))
)

// the mail composer: the text profile, FlowOnly, no page module
DocumentEditorOptions(
  additions = Vector(
    EditorRibbon.addition(RibbonOptions().withBase(DocumentRibbon.mail).withIcons(EmberIcons)))
)

// with the phone's quick bar and command sheet (browser): TouchRibbon in place of EditorRibbon
TouchRibbon.addition(RibbonOptions().withIcons(EmberIcons))
```

What the ribbon does with the host is the whole wiring, and all of it but the last step is the core's:

1. **Items.** The items of the host's groups, and `ribbonItems` of the base and of every addition in use
   that is a `RibbonAddition`.
2. **Definition.** `RibbonMerge` over the base's fragment, the additions' fragments in their order and the
   options' fragments; then `customize`.
3. **Resolution.** `RibbonResolver` binds ids to items, leaves out what is empty and builds "More" (16.3).
4. **Drawing.** The renderer measures, asks the solver, draws, and from then on feeds events to the core's
   state machines.

Whatever the core could not place or bind is a **report**: a place that names an unknown id, a control whose
form the item's kind cannot fill, a group id used twice. Reports are values (`chrome.reports`), nothing is
thrown at a user, and the demos' tests assert that the list is empty.

### 16.2 Options

`RibbonOptions` is cross-built and sits in `ember-actions`, so shared code builds one value for both
platforms. Like every carrier of this plan it is a final class with `with…` methods (D-RB4).

| Option | Default | Meaning |
| --- | --- | --- |
| `mode` | `Auto` | `Auto`, `Classic` or `SingleLine` (8.1) |
| `density` | `Auto` | `Auto`, `Mouse` or `Touch` (8.4) |
| `base` | `DocumentRibbon.word` | the definition to start from: `DocumentRibbon.mail`, or an application's own `RibbonAddition` |
| `fragments` | none | fragments beyond those of the additions (5.4) |
| `customize` | the identity | a function `Ribbon => Ribbon`, applied after the merge |
| `icons` | none | an `IconSet`; `EmberIcons` for the drawings that ship. Without one the browser shows ligatures and JavaFX labels (5.7) |
| `state`, `onState` | none | the `RibbonState` to start from and a listener, for an application that stores it |
| `keyTips` | on | key tips (9.5); off for an application whose own `Alt` keys must win |
| `moreTab` | on | the tab of unplaced items (16.3) |
| `theme` | `Light` | in the browser `Light`, `Dark` or `Auto` (12.2). JavaFX takes its colours from the scene's stylesheets and ignores it (12.7) |

The phone has a carrier of its own, `TouchOptions`, given to `TouchRibbon.addition`. It has one option today:
`quickBar`, `Phones` (the default) or `PhonesAndTablets` (15.7).

### 16.3 The "More" tab

Nothing an editor has may vanish because a definition does not know it (D-RB18). An addition written for the
toolbar brings `ToolbarGroup`s and no placement: an application's own group, or a command of the Word-level
track that arrives before its place is defined. The items that no control of the merged definition places,
and that `hidden` does not name, are shown on a last tab **More** (*Weitere*): one ribbon group per toolbar
group, under the toolbar group's label, each item in the default form of its kind. The rule is about toolbar
groups only: a ribbon item of 5.6 that a definition does not place is simply not shown, as `print` is not.

| Item kind | Default form |
| --- | --- |
| action, dialog | a medium button: icon and label |
| choice | a segmented choice where every option has an icon and there are five at most; otherwise a menu button |
| value | a field for a font or a size; the colour control for a colour |
| gallery | a gallery button |
| number, grid | a stepper; a grid button |

These groups have two layouts, medium buttons in rows of three and then the collapsed button, and scale by
the rule of section 7.

- In the Word profile with the demo's additions the tab is empty, so it is not there (5.1). A test in RB2
  asserts it, which is the same as asserting that the definition places every item.
- A ribbon with one tab takes the leftover groups into that tab, at its end (8.3).
- `moreTab = false` leaves the leftovers out and reports them.

### 16.4 What stays

| | With the ribbon mounted |
| --- | --- |
| the toolbar (`EditorToolbar`, `FxEditorToolbar`) | the default, as before. With a chrome addition it is not mounted; the editors' member `toolbar` stays (16.5) |
| `MenuToolbar`, `FloatingToolbar` | unchanged. The bubble at the selection and the ribbon go together |
| the Markdown control, `NativeEditorToolbar` | unchanged. A ribbon for the Markdown control is RB7 |
| the status bar | stays. Its zoom and view controls and the View tab drive the same shell, so they always agree |
| the ruler | stays above the pages; `show-ruler` shows and hides it |
| dialogs, dialog hosts, `DialogForm` | used as they are (10.7) |
| shortcuts (`DocumentInput`) | unchanged. The ribbon adds the keys of 9.2 and nothing else |
| context menus, the spelling menu | unchanged |

### 16.5 Compatibility

Every change is additive. By kind:

| Kind of change | What |
| --- | --- |
| new modules | five (section 17), four of them built: the phone's waits for RB6 |
| new types in modules that exist | `ToolbarNumber`, `ToolbarGrid`, `IconSet`, `IconShape` in `ember-toolbar-core`; `RibbonAddition`, `EditorParts`, `RibbonOptions`, `DocumentRibbon`, `EditorShell`, `ShellActions`, `ShortcutHints` in `ember-actions`; `EditorChromeAddition`, `EditorChromeHost`, `EditorChrome` and their JavaFX twins in the document controls |
| new members of classes that exist | `DocumentActions.ribbonItems`; `shell` and `chrome` on `DocumentEditor` and `FxDocumentEditor` |
| a new parent of objects that exist | `RibbonAddition` on `PageActions`, `HeaderFooterActions`, `ReferenceActions`, `MailingsActions` and on the review's addition |
| new entries in tables | label keys; the fragment inside the clipboard's HTML (XT-RB2) |
| behaviour without a chrome addition | none changes. The toolbar's items, their order and the keys are the same, and a test holds the ids of `DocumentActions.groups` against the release before |

Three of these needed RB1's eye before anything was built on them, because TASTy-MiMa judges them: the new parent on
the addition objects, the new members on the editors, and whether the editors' `toolbar` may become lazy, so that a
toolbar that is not mounted is not built either. *Checked first, on stubs, and again on the build (E.1, E.5):* all
three are clean. In the browser `toolbar` is lazy; on JavaFX it was a component made when the editor is mounted, and
is `null` in an editor with a chrome.

An application that keeps the toolbar and wants one of the new items, a link button say, takes it from
`DocumentActions.ribbonItems` and puts it in a group of an addition of its own: the items are ordinary
`ToolbarItem`s. The two new kinds are the exception. The toolbars skip them (5.6), and teaching them is not
planned.

The ribbon stays opt-in for all of 3.x (Q-RB3). Making it the default of the Word profile would change what an
application sees without asking, which is a matter for 4.0 and not proposed here.

## 17. Modules

Five new modules, seven artifacts (`com.anjunar:scala-ee-ui-ember-<module>`, as since 3.0):

| Module | Rows | Depends on | Holds |
| --- | --- | --- | --- |
| `ember-ribbon-core` | JS, JVM | `ember-toolbar-core`, `ember-core` | the definition's types, `RibbonMerge`, `RibbonResolver`, `RibbonScaling`, `SingleLine`, `FocusGrid`, `KeyTips`, `KeyTipSession`, `RibbonContexts`, `PopupPlacement`, `RibbonState`, `RibbonModel`, the palette and the symbols; `TouchSheet` with RB6 |
| `ember-icons` | JS, JVM | `ember-toolbar-core` | `EmberIcons`: the 138 drawings as generated source, the generator with its pin, the licence notice |
| `ember-ribbon` | JS | `ember-ribbon-core`, `ember-actions`, `ember-document-control` | `EditorRibbon`, the popup host, `ember-ribbon.css` |
| `ember-ribbon-touch` | JS | `ember-ribbon` | `TouchRibbon`: the quick bar and the command sheet, their stylesheet |
| `ember-fx-ribbon` | JVM | `ember-ribbon-core`, `ember-actions`, `ember-fx-document-control`, `ember-fx-input` | `FxEditorRibbon`, `ember-fx-ribbon.css` |

```
ember-toolbar-core ─┬─ ember-ribbon-core ─┬─ ember-actions ─┬─ ember-page-actions
                    │                     │                 └─ ember-review-actions
                    │                     ├─ ember-ribbon ── ember-ribbon-touch     (with ember-document-control)
                    │                     └─ ember-fx-ribbon                        (with ember-fx-document-control)
                    └─ ember-icons                                                  (named by the application)
```

Modules that change, each additively:

| Module | Change |
| --- | --- |
| `ember-toolbar-core` | `ToolbarNumber`, `ToolbarGrid`, `IconSet`, `IconShape` |
| `ember-actions` | depends on `ember-ribbon-core`; `RibbonAddition`, `EditorParts`, `RibbonOptions`, `DocumentRibbon` (`word`, `mail`), `DocumentActions.ribbonItems` (22 items), `EditorShell`, `ShellActions` (13 items), `ShortcutHints`, `RibbonSetup`, `RibbonText` |
| `ember-page-actions`, `ember-review-actions` | their additions gain `RibbonAddition` and a fragment each |
| `ember-clipboard-core`, `ember-clipboard` | the fragment inside the HTML (XT-RB2); a port over the asynchronous clipboard for the buttons (13.6) |
| `ember-document-control`, `ember-fx-document-control` | the chrome types, `shell`, `chrome`, the regions of `F6`, the mounting |
| `ember-fx`, `ember-fx-page`, `ember-fx-input` | the picture under a point, a selected picture drawn and left by the arrow keys (F-RB4, F-RB5) |
| `ember-input` | settling a composition on request, for the phone (XT-RB4) |
| `ember-fx-toolbar` | icons for `FxEditorToolbar`, by an option (14.2) |
| `ember-demo`, `ember-fx-demo`, `ember-integration` | the ribbon alone on the Word page and in the Word tab, with a File tab (D-RB23); the harness pages of the tests |

Two things are gates, not hopes. An application that mounts no ribbon must link none of it: the Scala.js
linker drops what nothing reaches, nothing that exists reaches the new code, and RB1 and RB2 hold the existing
bundles to their sizes. And the mail profile must not gain a module it does not use: `ember-ribbon-core` is
headless and depends on nothing a mail composer lacks.

## 18. Phases

Seven phases. Each lands on both platforms where both apply, runs the gates the Word-level phases run (tests
on both rows, the browser suite in three engines, the JavaFX acceptance tests, TASTy-MiMa, bundle sizes) and
adds its evidence to this plan as an appendix. Sizes are relative to each other, not days.

| Phase | Builds | Its own gate | Size |
| --- | --- | --- | --- |
| **RB0** Decisions and spikes | the answers to Q-RB1 to Q-RB4; S-RB1 and S-RB2 (S-RB3 any time before RB6) | each question of section 19 answered or turned into a decision; this plan as draft 0.2 | S |
| **RB1** Model and icons | `ember-ribbon-core`, `ember-icons`, the two item kinds; headless on both rows | the properties of 7.2 and 8.2 over generated input; `FocusGrid` over generated layouts; the prefix property of key tips; the contexts' transitions; the state's round trip; every icon name resolves and the generator reproduces the source from its pin; TASTy-MiMa without a problem; the existing bundles unchanged | M |
| **RB2** Definition and items | `DocumentRibbon.word` and `.mail`, the additions' fragments, the 35 items, `EditorShell` on both editors, `ShortcutHints`, `RibbonText`, the clipboard's fragment in HTML | the resolved ribbon of the Word profile as a golden file; "More" empty in the Word and in the mail profile; every layout of a group holds the same items; the toolbar's ids unchanged; every shortcut hint true (5.8); each new item's command tested on both rows | M |
| **RB3** The classic ribbon | `ember-ribbon`, `ember-fx-ribbon`, the chrome in both editors, popups, keyboard, key tips, screen tips, the stylesheets, the ribbon in both demos with a File tab | one golden list of roles and names walked by both renderers; layouts at a series of widths equal to the solver's; the widths of 7.5 measured again on both platforms; popups inside the viewport; clicks that leave the focus alone; the keys of 9.2; bundle sizes reported. By hand: both platforms side by side at three widths, a screen reader on each, key tips with `AltGr`, dead keys and an input method, and the owner's look at the design | L |
| **RB4** Single line, density, mail | the single-line mode, `Auto`, touch density, the mail ribbon, chips for contexts in a one-tab ribbon | the properties of 8.2 in the renderers; the mail profile's bundle with its ribbon, reported; by hand on a touch screen. *As built:* all but touch density's own sizes (F-RB36); E.10 | S |
| **RB5** Contextual tabs | Table, Picture, Header & Footer; the five new dialogs | the transitions of 6.2 on both platforms; the announcement spoken once; D-WL56 and D-WL174 marked as closed in the Word-level plan by that track | M |
| **RB6** The phone | `ember-ribbon-touch` | `TouchSheet.of` by examples; layout in emulated phone viewports. By hand on real phones, because no emulation has a keyboard: the bar follows the keyboard, the sheet takes its place, commands while a word is being composed, the caret in sight, landscape | M |

**Built so far:** RB0's checks of 16.5, RB1 to RB5 (appendix E), but for touch density's own sizes (F-RB36). The hand
tests of RB3 to RB5 wait for the owner (E.6). XT-RB5, the marking of D-WL56 and D-WL174 in the Word-level plan, is that track's.

RB4 and RB5 do not depend on each other and may change places; a mail composer wants RB4 first, a document
editor RB5.

**RB7, on demand**, none of it planned: a preview of a gallery entry in the document while the pointer rests
on it; a search in the symbol gallery; a command search over the items' labels and help lines, which this
model makes cheap; a dialog in which users arrange the ribbon; the strip in the window's title bar with
JavaFX's `HeaderBar`, once that is no preview; a ribbon for the Markdown control; a menu bar for macOS.

**Releases.** The ribbon is an additive minor after WL10: RB1 to RB5 together in the minor that follows
WL10's, RB6 in the one after, or with them if S-RB3 leaves no open end (D-RB20). Nothing of it needs a major
version.

**Where it is built.** On a branch of its own, `ribbon`, in a worktree beside the Word-level track's working tree, from
`master` in the middle of WL10. The merge into `master` is agreed with that track: what WL10 added meanwhile got its place
then (6.3). The first merge was on 2026-12-18 (E.8): `master` at `9cda7c5` into `ribbon`, the full gate on the merge, and
`master` fast-forwarded to it. WL11 was built on `master` after that; RB4 was built on `rb4`, from `ribbon` at `1500cf8`,
which `master` had taken in. The second merge was on 2026-12-18 too (E.11): `master` at `95e6eed` into `rb4`, WL11's
commands placed, the full gate at the branch's tip, and `master` fast-forwarded to it.

## 19. Spikes

Three spikes, each a throwaway on a branch of its own, each ending in findings that go into this plan. A spike
answers questions; it builds nothing that is kept. *S-RB1 and S-RB2 were not run as spikes: the questions were
answered where they came up in RB3, on the code that stays. The answers are in E.4.*

### 19.1 S-RB1: JavaFX

One tab (Home) of the classic ribbon in a window beside a real `FxDocumentEditor`, without the core: layouts
by hand, enough to press and to look at.

| Question | Decides |
| --- | --- |
| Can an event filter tell "`Alt` down and up alone" from `AltGr` (which arrives as `Ctrl+Alt`), `Alt+Shift`, `Alt+Tab`, an Alt code on the number pad and an input method's own use of `Alt`? What do JavaFX's mnemonics and a `MenuBar` in the scene do with the same key? | the rule of 9.2, or that key tips start with `F10` and `Alt+F10` only |
| The strip: toggle buttons that report `TAB_ITEM`, or a real `TabPane` with an empty content area? What does a screen reader say for each? | 11, 14.1 |
| Are the drawings crisp at 18 px as scaled `SVGPath`s, at 100 %, 125 % and 150 % output scale? Weight 400 or 500 for the small size? | 12.5, Q-RB1's detail |
| What does measuring a tab cost (fifteen layouts built out of sight, `applyCss`, `prefWidth`), and can `layoutChildren` change a group's layout without a second pass or a flicker? | 14.3 |
| Does a `Popup` with `autoHide` leave the editor's focus and caret alone? Does the click that closes it reach what is under it? Where does it land at a screen's edge and on a second screen with another scale? | 10.1, 14.4 |
| The large split button as two buttons: does it look and behave as one control, for the pointer, the keys and a screen reader? | 14.1 |
| What does the view show of the selection while a field of the ribbon has the focus, and what does the inactive look need? | 9.1, XT-RB3 |
| Do Modena's looked-up colours give a good ribbon by default and under a dark `-fx-base`? | 12.7 |

### 19.2 S-RB2: the browser

The same tab as a page of the integration harness, in the three engines.

| Question | Decides |
| --- | --- |
| Do `Alt+F10`, `Ctrl+F6`, `Ctrl+Shift+F6` and `Ctrl+F1` reach a page that has the focus, and can the page keep them, in Chromium, Firefox and WebKit on Windows? | 9.2 |
| Do `popover="auto"` elements nest as the two-level rule needs when the pointer rule of 13.3 cancels `pointerdown`? Does light dismissal still work then? | 10.1, 13.4 |
| What does measuring cost, and how late do web fonts change a width? | 7.3, 13.2 |
| Does `execCommand("copy")` fire the controller's event from a button in each engine? Which prompts does `clipboard.read()` raise, and what does each engine hand over? Does the HTML that comes back still carry a `data-` attribute of the wrapper? | 13.6, XT-RB2 |
| What does each engine show of the selection while an input of the ribbon has the focus? | 9.1, XT-RB3 |
| A first pass with NVDA over the roles of section 11: is the tab strip with a toolbar inside the panel read as intended? | 11 |
| Forced colours: are all states told apart? | 11 |

### 19.3 S-RB3: the phone

This is the spike with open ends, and the only one a machine cannot judge: no emulation has an on-screen
keyboard. It is a page with numbered checks that shows its own measurements (the viewport's numbers, a log of
focus, selection and composition events), so that the person holding the phone reads results off the screen.

| Question | Decides |
| --- | --- |
| Does a bar placed from `visualViewport` follow the keyboard on iOS Safari and on Android Chrome: while the keyboard opens and closes, while the page scrolls, while the address bar collapses, under pinch zoom? How late do the events come? | 15.2, 15.5. The fallback is to hide the bar while the viewport moves and to show it at rest |
| Does a tap on the bar leave the focus, the keyboard and the caret alone when `pointerdown` is cancelled? | 15.6 |
| The sheet in the keyboard's place: after the surface gives up the focus, does the page jump? Does `focus()` inside the keyboard button's tap bring the keyboard back on both systems? | 15.5, the baseline |
| Does `inputmode="none"` close the keyboard and keep the caret, and does taking it away bring the keyboard back without a new tap? | 15.5, first refinement |
| On Chromium: `virtualkeyboardpolicy="manual"` with `hide()` and `show()` | 15.5, second refinement |
| **A command while a word is being composed**, on Gboard, on Samsung's keyboard and on iOS: can the page end the composition and keep the keyboard? Candidates: collapsing the selection again by script, switching `inputmode`, and, as what always works, a blur and refocus inside the tap, which makes the keyboard blink | 15.6. If no candidate holds everywhere, the order is: end the composition where the keyboard allows it; else take the command in the model at once and patch the paragraph being composed when the composition ends; else blur and refocus |
| Do the system's selection handles survive a command that redraws the selected text? | 15.6 |
| Is the caret scrolled into what the bar and the keyboard leave visible? | 15.6 |

**Reaching the phone.** The page must be served to a real phone, and each way is the owner's call (Q-RB2):

- *Over the local network*, from the demo's development server. It needs the PC's firewall to let the phone
  in. Over plain HTTP the page is not a secure context; everything above works without one except the
  VirtualKeyboard API.
- *Over USB, for Android*: with port forwarding the phone sees the page as `localhost`, which is a secure
  context, so the VirtualKeyboard API can be tried too. It needs USB debugging on the phone and Android's
  platform tools on the PC.
- *A pushed page*, served over HTTPS. It works for every phone and is public, so it needs the owner's word for
  the push.

## 20. Risks

| Risk | Why it is real | Answer |
| --- | --- | --- |
| Commands on the phone's bar while Android composes | Android's keyboards keep a word in composition while it is typed; a page that changes the text under a composition confuses the keyboard | S-RB3 before RB6, with a fallback order (19.3). The command sheet is safe in any case: opening it ends the composition, because the surface gives up the focus |
| The bar lags behind the keyboard on iOS | the visual viewport's events come after the keyboard's animation | hide the bar while the viewport moves, show it at rest; measured in S-RB3 |
| Scope | 35 items, two renderers, a phone presentation | phases that each leave something usable: after RB3 the Word editor has its ribbon; RB4, RB5 and RB6 are independent of each other |
| The two renderers drift apart | two code bases draw one design | every decision is the core's; one golden list of roles and names is walked by both; RB3's hand test puts them side by side |
| Labels are wider than planned | German labels cost real width (7.5), another language may cost more | ladders are built from widths measured in the user's language (7.1), so the ribbon adapts by itself; a test holds "no group collapsed at 960 px" for the languages that ship |
| The icons | a third party's drawings in the artifacts | Apache 2.0, a subset generated from a pinned copy, with the notice; the ribbon works without them and an application may bring its own set (5.7). Q-RB1 |
| Screen readers differ | NVDA with two browsers and JavaFX's bridge do not read alike | real controls on JavaFX, the ARIA patterns in the browser, a golden walk in the tests, and a hand test on each platform as part of RB3's gate |
| `Alt` on JavaFX | `AltGr`, layout switching, input methods, a `MenuBar` | S-RB1; the fallback is `F10` and `Alt+F10` |
| Measuring costs frames on JavaFX | layouts built out of sight | once per tab, cached; S-RB1 measures it |
| The clipboard buttons | permission prompts; the asynchronous clipboard carries no private format | the fragment inside the HTML (XT-RB2); an honest screen tip where reading is refused; no buttons where there is no clipboard |
| The Word-level track moves while this is built | new commands, perhaps renamed ids | place by id and the "More" tab: nothing is lost, and the golden file shows every drift (XT-RB1) |
| Height | 146 px is much for an editor inside a form | `Auto` gives the single line below 960 px; the collapsed state; an application fixes the mode |
| A new command is forgotten | every item needs a placement | it shows on "More" at once, and the test that "More" is empty in the demos fails until it is placed |
| It reads as Office | a ribbon invites the comparison | a look of its own and no Office asset (12.1). This plan is no legal assessment of the term or the pattern |

**What this draft did not check.** TASTy-MiMa on the additive changes of 16.5. The widths on an
implementation: section 7.5 measured drawn mock-ups in a browser with Inter, not JavaFX with Segoe UI. The
keys of 9.2 in the engines: read from documentation, not pressed. Anything on a real phone. How the drawings
look in JavaFX. The spikes and RB3 exist to close exactly these.

## 21. Other repositories, the Word-level track

Nothing in another repository has to change for this plan.

| Item | For | What |
| --- | --- | --- |
| XR-RB1 | `scala-ee-ui` | optional and later: the split button, the gallery and the ribbon's parts as components of the platform, for both of its targets. Ember builds them locally first, as it did for the toolbar's fields (XR-WL1) |
| XR-RB2 | `scala-ee-ui` | optional: a browser twin of `ShortcutHint`, which formats a `KeyChord` for display. Ember carries the ten lines until then |
| XR-RB3 | JMail | takes the mail ribbon and the phone's quick bar when it wants to; its own decision and its own change |
| XR-RB4 | `scala-ee-ui` | only if the owner answers Q-RB5 that way: what a dialog and a popup of the ribbon need of the viewport and 1.1.0 does not have (F-RB17): a window that is modal, `Escape`, the focus kept inside and given back, an overlay that closes on a press beside it and stays inside the viewport's height |

The documentation page in `scala-ee-docs` waits for the owner's word, as agreed for Ember as a whole; the
ribbon becomes a chapter of it then.

Requests to the Word-level track. None of them is needed before RB2, and none changes a file of that track
today:

| Item | What | Needed by |
| --- | --- | --- |
| XT-RB1 | new commands arrive as `ToolbarItem`s with stable ids in a `ToolbarGroup` (they then show on "More" at once), and their addition gains a fragment when their place is settled (6.3) | from WL10 on |
| XT-RB2 | the clipboard writes the editor's fragment inside its HTML as well and prefers it when reading (13.6) | RB2 |
| XT-RB3 | the views draw the selection in an inactive look while the focus is in the editor's chrome (9.1) | RB3 |
| XT-RB4 | the input controller settles a composition on request (15.6) | RB6 |
| XT-RB5 | D-WL56 and D-WL174 are marked as answered by this plan in `WORD-LEVEL-PLAN.md` | RB5: built, the marking is that track's |
| XT-RB6 | for that track's knowledge, since WL11 works in the same file: RB5 added to the press filter of `FxPageColumn` that a press beside the live header or footer goes to the body (D-RB48, F-RB20) | the next merge |
| XT-RB7 | WL11 reuses the ribbon's ids for tables and pictures instead of making new ones; what RB5 changed in their forms is in E.9 | WL11 |

## 22. Decisions taken here

Taken by this plan in the way the owner asked for ordinary design questions, and open to his veto. What is
his to decide is in section 23.

| Id | Decision | Why | Section |
| --- | --- | --- | --- |
| D-RB1 | The ribbon is a second presentation of the action model. A control places an item by its id and never builds a command | one set of commands for the toolbar, the ribbon and the phone; a feature that is absent removes its controls by itself | 5.1 |
| D-RB2 | The ribbon is switched on by a chrome addition among the editor's additions; the toolbar stays the default | the options are case classes that may gain no field in 3.x; additions are the way the page module and the review come in | 16.1 |
| D-RB3 | Each module that brings items brings their placement as a fragment; the merge is a pure function; an application customises with a function `Ribbon => Ribbon` | the items are spread over modules, and the mail profile must not know the page module | 5.4 |
| D-RB4 | The definition and every options carrier are final classes with `with…` methods | they will gain members, and a case class may not in 3.x | 5.2 |
| D-RB5 | Scaling is a pure function of the width over each group's ladder of measured layouts. No container queries, no loop that shrinks and grows | the same ribbon for the same width on both platforms, no flicker, testable without a screen | 7 |
| D-RB6 | Three modes from one definition; `Auto` changes at 960 and 640 px of the ribbon's own container; two densities | an editor may be a column of a page; a phone and a tablet are not small desktops | 8 |
| D-RB7 | Icons come through an `IconSet`. The set that ships is a subset of Material Symbols in a module of its own, generated from a pinned copy | JavaFX has no icon font; the names in the code are that family's already; nothing is fetched at build or run time | 5.7 |
| D-RB8 | Two new item kinds, `ToolbarNumber` and `ToolbarGrid`. The 35 new items are ribbon items and do not join the toolbar's groups | the toolbars skip unknown kinds, so nothing breaks; the toolbar of 3.x stays the same item for item | 5.6, 16.5 |
| D-RB9 | Two Tab stops, the strip and the panel, each with a roving focus. A field is a cell with two states | fifty controls must not be fifty Tab stops; arrow keys must pass a field | 9.3 |
| D-RB10 | Unavailable controls stay in the keyboard's order | a path that changes with the selection cannot be learned | 9.3 |
| D-RB11 | No submenus; popups nest two levels at most | a menu that needs a submenu is a dialog; three levels cannot be dismissed predictably | 9.3, 10.1 |
| D-RB12 | JavaFX answers `Alt`, `F10` and `F6` as Word does; both platforms answer `Alt+F10`, `Ctrl+F6` and `Ctrl+F1`. A command run from the keyboard returns the focus. Key tips are prefix-free and do not depend on the width or the state | the browser owns `Alt`, `F10` and `F6`; a tip that moves is not worth learning | 9 |
| D-RB13 | A phone gets a quick bar above the keyboard and a command sheet in the keyboard's place, not a ribbon. They are a module of their own | width, height and reach (15.1); a desktop application links none of it | 15 |
| D-RB14 | The Table tab appears and waits, Header & Footer is selected on entering, Picture on a double click. One Table tab. Fixed tabs never move and the panel keeps its height | typing in a table is the common case and must not take Home away | 6.2 |
| D-RB15 | A look of its own from a handful of tokens. On JavaFX the colours derive from Modena's looked-up colours | no Office asset; an application's JavaFX theme carries over without ribbon CSS | 12 |
| D-RB16 | Copy and cut by button go through the browser's own copy event, paste through the asynchronous clipboard, and the editor's fragment travels inside the HTML | the asynchronous clipboard carries no private format; a paste by button would lose what `Ctrl+V` keeps | 13.6 |
| D-RB17 | Not in the first release: a live preview in the document, a dialog to arrange the ribbon, a File view of the editor's own, the strip in the title bar | each is a feature of its own size, and none is needed for a good ribbon | 3, 18 |
| D-RB18 | Items that no control places show on a last tab "More"; a ribbon with one tab takes them as groups | an addition written for the toolbar must work under the ribbon unchanged; a forgotten placement must be seen | 16.3 |
| D-RB19 | `EditorShell` names the commands of the editor around the document once for both platforms | clipboard, view, zoom, ruler and print are methods and status bar controls today, each platform its own | 5.6 |
| D-RB21 | In the merge a tab or a group whose id is there joins it: its layouts follow column by column, and stacks fill up to three rows | the review's button on the View tab and an application's on Home stand with their neighbours, whatever the order of the additions | 5.4, E.1 |
| D-RB22 | Sideways the arrow keys pass over no column of a group | the one control beside a large button was not reached | 9.3, E.2 |
| D-RB23 | The Word demos show the ribbon only, with no switch back, and where a chrome is in use no toolbar is mounted, hidden or not. The toolbar stays in the library unchanged. **The owner's decision of 2026-12-17: "bitte die alte toolbar rausnehmen"** | his | Q-RB3, E.3 |
| D-RB24 to D-RB37 | taken while building | | E.3 |
| D-RB38 to D-RB48 | taken while building RB5 | | E.7 |
| D-RB49 to D-RB54 | taken at the merge with `master` | | E.8 |
| D-RB20 | RB1 to RB5 ship together in the minor after WL10's, RB6 in the next or with them | the phone has a spike with open ends and must not hold the desktop back | 18 |

## 23. Questions for the owner

Five questions. The first four have a recommendation each, and the plan is written as if all four were answered that way.
RB1 to RB3 and RB5 were built on that assumption; before a release the owner may still answer otherwise, but for what
D-RB23 settles. The fifth came from the owner himself and is open.

**Q-RB1. Do the icons ship with Ember?**
A subset of Material Symbols (Outlined, weight 400): 134 drawings as path data in a module of its own,
`ember-icons`, generated by a script from a pinned copy of the package `@material-symbols/svg-400` (0.51.0
when this was written, licence Apache 2.0), with the licence notice in the module. About 28 kB, 11 kB
compressed, and only for an application that names it.
*Recommended: yes.* Without it the browser keeps the ligatures of a font the host page must load, JavaFX
shows words until an application brings a set, and the ribbon's design is not what the canvas shows.
Drawing a family of 134 icons ourselves would cost weeks and not look better.

**Q-RB2. What does the phone cover, and how is it tested?**
*Recommended:* the browser only, Safari on iOS and Chrome on Android in their current versions, with the
quick bar and the command sheet of section 15; JavaFX gets no phone layout. The hand tests of S-RB3 and RB6
run on the owner's phone or phones, with the page served over the local network and nothing made public.
Needed from the owner then: which phones are at hand, and a go for the development server to be reachable
in the network for the length of the test (19.3).
A narrower answer is possible: one system first, or no phone at all for now, which drops RB6 and S-RB3 and
leaves the phone with the single line.

**Q-RB3. Is the ribbon opt-in?**
*Recommended: yes, for all of 3.x.* The toolbar stays the default and does not change by one item. An
application names the ribbon in its additions. **Decided by the owner on 2026-12-17 for the demos:** both Word demos show
the ribbon only, without a switch back to the toolbar (D-RB23).
The alternative, the ribbon as the default of the Word profile, changes what every application sees and
belongs in 4.0.

**Q-RB4. When is it built?**
*Recommended:* RB1 and after on `master` once WL10 has landed, so that two tracks never share a working tree.
The spikes S-RB1 and S-RB2 may run before that, in a worktree and on a branch of their own, where they touch
no file of the Word-level track; S-RB3 when the owner has time for the phone. Nothing is pushed, tagged or
published without his word, as always.
The alternatives: wait with everything until WL10 is released, or start RB1 at once in a worktree, which is
possible because RB1 only adds modules, and costs a merge later.

**Q-RB5. Do the ribbon's dialogs and popups go onto Scala EE UI's viewport?**
The owner asked on 2026-12-17, in the Word-level thread: "Denkst du daran unter Scala UI Browser den Viewport für die
Dialoge zu nehmen? und die Popover?" Today a dialog of the ribbon is the editor's native modal `dialog` and a popup a
native popover, both in the browser's top layer; `ember-toolbar`, `ember-document-control` and `ember-browser-review`
may not import the viewport by the build's own rule. The viewport of Scala EE UI 1.1.0 was read for the question
(F-RB17): its windows are not modal and can be dragged, its overlays stand at an anchor and have no light dismissal, no
`Escape`, no handling of the focus and no limit to the viewport's height, and there is no way from a DOM element to the
viewport around it. A dialog or a menu of the ribbon needs each of those. Three ways were put to the owner: add what is
missing to Scala EE UI first and move then (recommended, XR-RB4), build it in Ember alone, or leave the native dialogs
and popovers. *No answer yet.* Nothing of it is built, the import rule is as it was, and there is no side branch.

## Appendix A. The items

### A.1 The 82 items that exist

Read from the code at `ed69322`: `DocumentActions` (38), `PageActions` (12), `HeaderFooterActions` (9),
`ReferenceActions` (7), `MailingsActions` (6) and the review's actions (10). "Kind" is the item's type as the
ribbon sees it; a toggle is a `ToolbarAction` with a `pressed` state. The icon is the Material Symbols name
the ribbon uses, which is the name in the code except where 5.7 says otherwise; four items that only ever
stand in a menu have none.

| Item | Kind | From | English | German | Icon |
| --- | --- | --- | --- | --- | --- |
| `undo` | action | `DocumentActions` | Undo | Rückgängig | `undo` |
| `redo` | action | `DocumentActions` | Redo | Wiederholen | `redo` |
| `style` | gallery | `DocumentActions` | Style | Formatvorlage | `style` |
| `font-family` | value | `DocumentActions` | Font | Schriftart | `font_download` |
| `font-size` | value | `DocumentActions` | Font size | Schriftgrad | `format_size` |
| `bold` | toggle | `DocumentActions` | Bold | Fett | `format_bold` |
| `italic` | toggle | `DocumentActions` | Italic | Kursiv | `format_italic` |
| `underline` | toggle | `DocumentActions` | Underline | Unterstrichen | `format_underlined` |
| `strike` | toggle | `DocumentActions` | Strikethrough | Durchgestrichen | `strikethrough_s` |
| `superscript` | toggle | `DocumentActions` | Superscript | Hochgestellt | `superscript` |
| `subscript` | toggle | `DocumentActions` | Subscript | Tiefgestellt | `subscript` |
| `text-color` | value | `DocumentActions` | Font colour | Schriftfarbe | `format_color_text` |
| `highlight` | value | `DocumentActions` | Highlight | Texthervorhebungsfarbe | `format_ink_highlighter` |
| `clear-formatting` | action | `DocumentActions` | Clear formatting | Formatierung löschen | `format_clear` |
| `font-dialog` | dialog | `DocumentActions` | Font… | Schriftart… | `text_format` |
| `alignment` | choice | `DocumentActions` | Alignment | Ausrichtung | `format_align_left` |
| `line-spacing` | choice | `DocumentActions` | Line spacing | Zeilenabstand | `format_line_spacing` |
| `bullets` | toggle | `DocumentActions` | Bullets | Aufzählungszeichen | `format_list_bulleted` |
| `numbering` | toggle | `DocumentActions` | Numbering | Nummerierung | `format_list_numbered` |
| `multilevel` | toggle | `DocumentActions` | Multilevel list | Liste mit mehreren Ebenen | `segment` |
| `number-headings` | action | `DocumentActions` | Number headings | Überschriften nummerieren | `format_h1` |
| `restart-numbering` | action | `DocumentActions` | Restart at 1 | Neu beginnen mit 1 | `restart_alt` |
| `continue-numbering` | action | `DocumentActions` | Continue numbering | Nummerierung fortsetzen | `playlist_add` |
| `indent-decrease` | action | `DocumentActions` | Decrease indent | Einzug verkleinern | `format_indent_decrease` |
| `indent-increase` | action | `DocumentActions` | Increase indent | Einzug vergrößern | `format_indent_increase` |
| `paragraph-dialog` | dialog | `DocumentActions` | Paragraph… | Absatz… | `format_paragraph` |
| `find-replace` | dialog | `DocumentActions` | Find and Replace… | Suchen und Ersetzen… | `find_replace` |
| `insert-table` | action | `DocumentActions` | Insert table | Tabelle einfügen | `table` |
| `insert-row-above` | action | `DocumentActions` | Insert above | Oberhalb einfügen | `add_row_above` |
| `insert-row-below` | action | `DocumentActions` | Insert below | Unterhalb einfügen | `add_row_below` |
| `insert-column-left` | action | `DocumentActions` | Insert left | Links einfügen | `add_column_left` |
| `insert-column-right` | action | `DocumentActions` | Insert right | Rechts einfügen | `add_column_right` |
| `delete-row` | action | `DocumentActions` | Delete rows | Zeilen löschen | none |
| `delete-column` | action | `DocumentActions` | Delete columns | Spalten löschen | none |
| `delete-table` | action | `DocumentActions` | Delete table | Tabelle löschen | none |
| `merge-cells` | action | `DocumentActions` | Merge cells | Zellen verbinden | `cell_merge` |
| `split-cell` | action | `DocumentActions` | Split cells | Zellen teilen | `split_scene` |
| `table-style` | choice | `DocumentActions` | Table style | Tabellenformatvorlage | `table_chart` |
| `margins` | choice | `PageActions` | Margins | Seitenränder | `margin` |
| `orientation` | choice | `PageActions` | Orientation | Ausrichtung | `crop_portrait` |
| `page-size` | choice | `PageActions` | Size | Format | `aspect_ratio` |
| `columns` | choice | `PageActions` | Columns | Spalten | `view_column` |
| `breaks` | choice | `PageActions` | Breaks | Umbrüche | `insert_page_break` |
| `line-numbers` | choice | `PageActions` | Line Numbers | Zeilennummern | `123` |
| `suppress-line-numbers` | toggle | `PageActions` | Suppress for Current Paragraph | Für aktuellen Absatz unterdrücken | none |
| `hyphenation` | choice | `PageActions` | Hyphenation | Silbentrennung | `remove` |
| `page-setup` | dialog | `PageActions` | Page Setup | Seite einrichten | `fit_page` |
| `text-box` | action | `PageActions` | Text Box | Textfeld | `insert_text` |
| `position` | choice | `PageActions` | Position | Position | `picture_in_picture` |
| `wrap-text` | choice | `PageActions` | Wrap Text | Textumbruch | `format_image_left` |
| `header` | action | `HeaderFooterActions` | Header | Kopfzeile | `page_header` |
| `footer` | action | `HeaderFooterActions` | Footer | Fußzeile | `page_footer` |
| `page-number` | choice | `HeaderFooterActions` | Page Number | Seitenzahl | `tag` |
| `date-time` | choice | `HeaderFooterActions` | Date & Time | Datum und Uhrzeit | `calendar_today` |
| `different-first-page` | toggle | `HeaderFooterActions` | Different First Page | Erste Seite anders | `looks_one` |
| `odd-even` | toggle | `HeaderFooterActions` | Different Odd & Even Pages | Untersch. gerade & ungerade Seiten | `two_pager` |
| `link-to-previous` | toggle | `HeaderFooterActions` | Link to Previous | Mit vorheriger verknüpfen | `link` |
| `remove-header-footer` | action | `HeaderFooterActions` | Remove Header or Footer | Kopf- oder Fußzeile entfernen | `delete` |
| `close-header-footer` | action | `HeaderFooterActions` | Close Header and Footer | Kopf- und Fußzeile schließen | `close` |
| `table-of-contents` | action | `ReferenceActions` | Table of Contents | Inhaltsverzeichnis | `toc` |
| `insert-footnote` | action | `ReferenceActions` | Insert Footnote | Fußnote einfügen | `asterisk` |
| `insert-endnote` | action | `ReferenceActions` | Insert Endnote | Endnote einfügen | `notes` |
| `go-to-note` | choice | `ReferenceActions` | Next Footnote | Nächste Fußnote | `arrow_forward` |
| `convert-note` | action | `ReferenceActions` | Convert to Endnote or Footnote | In Endnote oder Fußnote umwandeln | `sync_alt` |
| `insert-caption` | dialog | `ReferenceActions` | Insert Caption | Beschriftung einfügen | `subtitles` |
| `cross-reference` | dialog | `ReferenceActions` | Cross-reference | Querverweis | `quick_reference` |
| `select-recipients` | dialog | `MailingsActions` | Select Recipients | Empfänger auswählen | `group` |
| `insert-merge-field` | dialog | `MailingsActions` | Insert Merge Field | Seriendruckfeld einfügen | `variable_insert` |
| `preview-results` | toggle | `MailingsActions` | Preview Results | Vorschau Ergebnisse | `preview` |
| `go-to-record` | choice | `MailingsActions` | Record | Datensatz | `skip_next` |
| `finish-merge` | action | `MailingsActions` | Finish & Merge | Fertig stellen und zusammenführen | `merge` |
| `end-mail-merge` | action | `MailingsActions` | Normal Document | Normales Dokument | `description` |
| `track-changes` | toggle | `ReviewActions` | Track Changes | Änderungen nachverfolgen | `track_changes` |
| `review-display` | choice | `ReviewActions` | Display for Review | Zur Überprüfung anzeigen | `visibility` |
| `reviewing-pane` | toggle | `ReviewActions` | Reviewing Pane | Überarbeitungsbereich | `view_sidebar` |
| `previous-change` | action | `ReviewActions` | Previous Change | Vorherige Änderung | `arrow_upward` |
| `next-change` | action | `ReviewActions` | Next Change | Nächste Änderung | `arrow_downward` |
| `accept` | action | `ReviewActions` | Accept | Annehmen | `check` |
| `reject` | action | `ReviewActions` | Reject | Ablehnen | `close` |
| `accept-all` | action | `ReviewActions` | Accept All Changes | Alle Änderungen annehmen | `done_all` |
| `reject-all` | action | `ReviewActions` | Reject All Changes | Alle Änderungen ablehnen | `playlist_remove` |
| `new-comment` | dialog | `ReviewActions` | New Comment | Neuer Kommentar | `add_comment` |

### A.2 The 35 new items

"Over" is the class that builds the item: `DocumentActions` for the 22 over commands of the document,
`ShellActions` for the 13 over the editor's shell (5.6).

| Item | Kind | Over | English | German | Icon | Note |
| --- | --- | --- | --- | --- | --- | --- |
| `cut` | action | `ShellActions` | Cut | Ausschneiden | `content_cut` | platform clipboard |
| `copy` | action | `ShellActions` | Copy | Kopieren | `content_copy` | platform clipboard |
| `paste` | action | `ShellActions` | Paste | Einfügen | `content_paste` | platform clipboard; the browser may ask |
| `paste-plain` | action | `ShellActions` | Paste Text Only | Nur Text einfügen | `content_paste_go` | platform clipboard |
| `format-painter` | toggle | `DocumentActions` | Format Painter | Format übertragen | `format_paint` | FormatCommands.CopyFormat, PasteFormat; needs a pointer hook of the shell |
| `grow-font` | action | `DocumentActions` | Increase Font Size | Schriftgrad vergrößern | `text_increase` | next of the usual sizes |
| `shrink-font` | action | `DocumentActions` | Decrease Font Size | Schriftgrad verkleinern | `text_decrease` | previous of the usual sizes |
| `select-all` | action | `DocumentActions` | Select All | Alles markieren | `select_all` |  |
| `page-break` | action | `DocumentActions` | Page Break | Seitenumbruch | `insert_page_break` | RichText.InsertBreak(BreakKind.Page) |
| `table-grid` | grid | `DocumentActions` | Table | Tabelle | `table` | new item kind ToolbarGrid: rows and columns picked on a grid |
| `insert-table-dialog` | dialog | `DocumentActions` | Insert Table… | Tabelle einfügen… | `table_edit` | rows and columns as numbers |
| `picture-file` | action | `ShellActions` | Picture from File… | Bild aus Datei… | `image` | the platform's file chooser, the application's media policy |
| `picture-url` | dialog | `DocumentActions` | Picture from Address… | Bild aus Adresse… | `add_photo_alternate` | EditorDialogService.insertImage |
| `link` | dialog | `DocumentActions` | Link | Link | `link` | EditorDialogService.setLink; pressed in a link |
| `remove-link` | action | `DocumentActions` | Remove Link | Link entfernen | `link_off` | EditorDialogService.removeLink |
| `symbol` | gallery | `DocumentActions` | Symbol | Symbol | `special_character` | a gallery of characters, the last used first |
| `rule` | action | `DocumentActions` | Horizontal Line | Horizontale Linie | `horizontal_rule` | RichText.InsertThematicBreak |
| `paragraph-indent-start` | number | `DocumentActions` | Indent Left | Einzug links | `format_indent_increase` | new item kind ToolbarNumber |
| `paragraph-indent-end` | number | `DocumentActions` | Indent Right | Einzug rechts | `format_indent_decrease` |  |
| `paragraph-space-before` | number | `DocumentActions` | Spacing Before | Abstand vor | `vertical_align_top` |  |
| `paragraph-space-after` | number | `DocumentActions` | Spacing After | Abstand nach | `vertical_align_bottom` |  |
| `view-mode` | choice | `ShellActions` | View | Ansicht | `description` | Print Layout or Draft; only where the editor can show pages |
| `show-ruler` | toggle | `ShellActions` | Ruler | Lineal | `straighten` |  |
| `zoom` | number | `ShellActions` | Zoom | Zoom | `zoom_in` |  |
| `zoom-100` | action | `ShellActions` | 100 % | 100 % | `view_real_size` |  |
| `zoom-page-width` | action | `ShellActions` | Page Width | Seitenbreite | `fit_page_width` |  |
| `zoom-one-page` | action | `ShellActions` | One Page | Eine Seite | `fit_page` |  |
| `header-row` | toggle | `DocumentActions` | Header Row | Tabellenkopf | `toolbar` | TableCommands.ToggleHeaderRow |
| `column-alignment` | choice | `DocumentActions` | Column Alignment | Spaltenausrichtung | `align_horizontal_left` | SetColumnAlignment |
| `table-properties` | dialog | `DocumentActions` | Table Properties… | Tabelleneigenschaften… | `table_edit` | FormatTable, SetColumnWidths (D-WL56) |
| `picture-width` | number | `DocumentActions` | Width | Breite | `arrow_range` | ImageCommands.UpdateImage |
| `picture-height` | number | `DocumentActions` | Height | Höhe | `height` | ImageCommands.UpdateImage |
| `alt-text` | dialog | `DocumentActions` | Alt Text… | Alternativtext… | `accessibility_new` | ImageCommands.UpdateImage |
| `replace-picture` | action | `ShellActions` | Change Picture… | Bild ändern… | `image_arrow_up` |  |
| `print` | action | `ShellActions` | Print | Drucken | `print` | the browser's print, FxPagePrinter |

## Appendix B. Icons beyond the items'

The items' own icons are in appendix A. These are the others: the options of choices that are shown as
buttons, the ribbon's own parts, and the icon of each group's collapsed button. With the items' icons they
make the 134 names of the set, each checked against the pinned package: every name exists, and every drawing
is one path. RB4 added `crop`, `rotate_right`, `rotate_left` and `lock` from the same package and version (E.11).

| Use | Icons |
| --- | --- |
| options of `alignment` | `format_align_left`, `format_align_center`, `format_align_right`, `format_align_justify` |
| options of `column-alignment` | `align_horizontal_left`, `align_horizontal_center`, `align_horizontal_right` |
| options of `go-to-record` | `first_page`, `chevron_left`, `chevron_right`, `last_page` |
| options of `orientation` | `crop_portrait`, `crop_3_2` |
| options of `view-mode` | `description`, `subject` |
| the ribbon's own parts | add: `add`, back: `arrow_back`, box-off: `check_box_outline_blank`, box-on: `check_box`, check: `check`, close: `close`, collapse: `keyboard_arrow_up`, delete: `delete`, expander: `keyboard_arrow_down`, forward: `chevron_right`, gallery-down: `keyboard_arrow_down`, gallery-open: `keyboard_double_arrow_down`, gallery-up: `keyboard_arrow_up`, keyboard: `keyboard`, keyboard-hide: `keyboard_hide`, launcher: `south_east`, menu-arrow: `arrow_drop_down`, more-format: `more_horiz`, no-color: `format_color_reset`, overflow: `more_horiz`, palette: `palette`, paragraph: `format_paragraph`, picture: `image`, pin: `keep`, radio: `radio_button_checked`, remove: `remove`, ribbon-menu: `more_vert`, search: `search`, sheet-open: `keyboard_arrow_up` |
| collapsed groups | `home/clipboard`: `content_paste`, `home/font`: `text_format`, `home/paragraph`: `format_paragraph`, `home/styles`: `style`, `home/editing`: `search`, `insert/pages`: `insert_page_break`, `insert/tables`: `table`, `insert/illustrations`: `image`, `insert/links`: `link`, `insert/comments`: `add_comment`, `insert/header-footer`: `page_header`, `insert/text`: `insert_text`, `insert/symbols`: `special_character`, `layout/page-setup`: `fit_page`, `layout/paragraph-layout`: `format_paragraph`, `layout/arrange`: `picture_in_picture`, `references/contents`: `toc`, `references/footnotes`: `asterisk`, `references/captions`: `subtitles`, `mailings/start-merge`: `group`, `mailings/write-fields`: `variable_insert`, `mailings/preview`: `preview`, `mailings/finish`: `merge`, `review/comments`: `add_comment`, `review/tracking`: `track_changes`, `review/changes`: `check`, `view/views`: `description`, `view/show`: `visibility`, `view/zoom`: `zoom_in`, `table/table-format`: `table_chart`, `table/rows-columns`: `add_row_below`, `table/merge`: `cell_merge`, `table/cell-alignment`: `align_horizontal_left`, `table/table-props`: `table_edit`, `picture/picture-arrange`: `picture_in_picture`, `picture/picture-size`: `aspect_ratio`, `picture/picture-access`: `accessibility_new`, `picture/picture-adjust`: `image`, `header-footer/hf-insert`: `tag`, `header-footer/hf-options`: `tune`, `header-footer/hf-close`: `close` |

## Appendix C. Key tips

**Tabs**, as the function of 9.5 assigns them without any fixed tip. German: Start S, Einfügen E, Layout L,
Referenzen R, Sendungen N, Überprüfen U, Ansicht A, Tabelle T, Bild B, Kopf- und Fußzeile K. English: Home H,
Insert I, Layout L, References R, Mailings M, Review E, View V, Table T, Picture P, Header & Footer A. The
quick access items are 1 and 2.

**Home**, 32 controls in the order of the panel. "Fixed tip, German" is the table proposed for `RibbonText`
and what the canvas shows; it was checked for the prefix property by the same script. The two "generated"
columns are what the function gives when only the conventional tips are fixed (V, X, C and 1 to 6); they show
why the tab one lives in is worth a table made by hand. The English table is RB2's to write.

| Control | German label | Fixed tip, German | Generated, German | English label | Generated, English |
| --- | --- | --- | --- | --- | --- |
| `paste` | Einfügen | V | V | Paste | V |
| `cut` | Ausschneiden | X | X | Cut | X |
| `copy` | Kopieren | C | C | Copy | C |
| `format-painter` | Format übertragen | P | FO | Format Painter | FO |
| `font-family` | Schriftart | SA | SC | Font | FN |
| `font-size` | Schriftgrad | SG | SH | Font size | FT |
| `grow-font` | Schriftgrad vergrößern | SV | SR | Increase Font Size | IN |
| `shrink-font` | Schriftgrad verkleinern | SK | SI | Decrease Font Size | DE |
| `clear-formatting` | Formatierung löschen | L | FR | Clear formatting | LE |
| `bold` | Fett | 1 | 1 | Bold | 1 |
| `italic` | Kursiv | 2 | 2 | Italic | 2 |
| `underline` | Unterstrichen | 3 | 3 | Underline | 3 |
| `strike` | Durchgestrichen | 4 | 4 | Strikethrough | 4 |
| `subscript` | Tiefgestellt | 5 | 5 | Subscript | 5 |
| `superscript` | Hochgestellt | 6 | 6 | Superscript | 6 |
| `highlight` | Texthervorhebungsfarbe | H | T | Highlight | H |
| `text-color` | Schriftfarbe | SF | SF | Font colour | FC |
| `font-dialog` | Schriftart | SD | ST | Font | F1 |
| `bullets` | Aufzählungszeichen | AU | AU | Bullets | B |
| `numbering` | Nummerierung | N | N | Numbering | N |
| `multilevel-menu` | Liste mit mehreren Ebenen | M | LI | Multilevel list | M |
| `indent-decrease` | Einzug verkleinern | EV | EI | Decrease indent | DC |
| `indent-increase` | Einzug vergrößern | EG | EN | Increase indent | IC |
| `alignment: left` | Linksbündig | AL | LN | Align left | AL |
| `alignment: centred` | Zentriert | AZ | ZE | Center | E |
| `alignment: right` | Rechtsbündig | AR | R | Align right | AI |
| `alignment: justified` | Blocksatz | AB | B | Justify | J |
| `line-spacing` | Zeilenabstand | Z | ZI | Line spacing | LI |
| `paragraph-dialog` | Absatz | AD | AB | Paragraph | P |
| `style` | Formatvorlage | F | FM | Style | ST |
| `find-replace` | Suchen und Ersetzen | SU | SU | Find and Replace | FI |
| `select-all` | Alles markieren | AM | AL | Select All | SE |

## Appendix D. Sources

Checked on 2026-12-16 and 2026-12-17. "Read" means the page was opened and read for this plan; the others
were found by a search and are named for further reading, and nothing in the plan rests on them alone.

| Subject | Source | |
| --- | --- | --- |
| Word for the web: `Ctrl+F6`, `Ctrl+F1`, moving in the ribbon | Microsoft Support, "Keyboard shortcuts in Word Web App", `https://support.microsoft.com/en-us/word/keyboard-shortcuts-in-word-web-app` | read |
| Word on the desktop: `Alt`, `F10`, `F6`, `Ctrl+F1`, `Ctrl+Left` and `Ctrl+Right`, key tips | Microsoft Support, "Use the keyboard to work with the ribbon in Word", `https://support.microsoft.com/en-au/office/use-the-keyboard-to-work-with-the-ribbon-in-word-467089f1-b4f9-4407-a80a-6a1f351fd44e` | read |
| Word's shortcuts in general | Microsoft Support, "Keyboard shortcuts in Word", `https://support.microsoft.com/en-us/accessibility/word/keyboard-shortcuts-in-word` | named |
| Chrome's own keys: `F6`, `Ctrl+F6`, `F10` | Google, "Chrome keyboard shortcuts", `https://support.google.com/chrome/answer/157179?hl=en` | read |
| The on-screen keyboard and the viewports; `interactive-widget` | Chrome for Developers, "Viewport resize behavior", `https://developer.chrome.com/blog/viewport-resize-behavior` | read |
| VirtualKeyboard API | MDN, `https://developer.mozilla.org/en-US/docs/Web/API/VirtualKeyboard_API` | read |
| | Chrome for Developers, `https://developer.chrome.com/docs/web-platform/virtual-keyboard` | named |
| Asynchronous clipboard: secure context, permissions, the types a page may read | MDN, "Clipboard API", `https://developer.mozilla.org/en-US/docs/Web/API/Clipboard_API` | read |
| | web.dev, "Unblocking clipboard access", `https://web.dev/articles/async-clipboard` | named |
| Popover: top layer, light dismissal, nesting, availability since April 2024 | MDN, the `popover` attribute, `https://developer.mozilla.org/docs/Web/HTML/Reference/Global_attributes/popover` | read |
| | MDN, "Using the Popover API", `https://developer.mozilla.org/en-US/docs/Web/API/Popover_API/Using` | named |
| CSS anchor positioning in every engine since January 2026 | web.dev, "New to the web platform in January", `https://web.dev/blog/web-platform-01-2026` | read |
| | Chrome for Developers, `https://developer.chrome.com/docs/css-ui/anchor-positioning-api` | named |
| JavaFX 25: CSS media queries, `HeaderBar` as a preview feature | inside.java, "JavaFX 25 Highlights", `https://inside.java/2025/09/23/javafx-25/` | read |
| | OpenJDK, JDK-8345348, `https://bugs.openjdk.org/browse/JDK-8345348` | named |
| ARIA patterns: toolbar, tabs, menu button, combobox, grid | W3C, "WAI-ARIA Authoring Practices 1.2", `https://www.w3.org/TR/2021/NOTE-wai-aria-practices-1.2-20211129/`; the toolbar example, `https://www.w3.org/WAI/ARIA/apg/patterns/toolbar/examples/toolbar/` | named |
| Material Symbols: the package, its version and licence | npm, `@material-symbols/svg-400`, `https://www.npmjs.com/package/@material-symbols/svg-400`; the package itself was unpacked and every name checked | read |
| | Google Fonts, "Material Symbols guide", `https://developers.google.com/fonts/docs/material_symbols` | named |

From general knowledge and not read again for this plan: WCAG 2.2 (contrast, target size), the Visual
Viewport API, and that browsers treat `localhost` as a secure context.

The facts about Ember are from the repository itself: the modules and their dependencies from `build.sbt`,
the items from the action classes, the toolbars, the editors and the clipboard from their sources, the
decisions from `docs/WORD-LEVEL-PLAN.md`.

## Appendix E. Build log

RB1, RB2 and RB3 were built on 2026-12-17 in the worktree `scala-ee-ui-ember-rb` on the local branch `ribbon`, from
`master` at `835e019` (WL10, Compare). Before anything was built `ember-toolbar-core` (14 tests on each row) and
`ember-actions` (22) were green there. RB5 was built there on 2026-12-17 and 2026-12-18, and in its middle the branch was
merged with `master` (E.8). RB4 was built there on 2026-12-18, on the branch `rb4`, and in its middle `master` was merged
into it again (E.10, E.11).

| Commit | What |
| --- | --- |
| `b82f6fc` | this plan, draft 0.1 |
| `ef4a89d` | RB1: `ember-ribbon-core`, `ember-icons`, `ToolbarNumber`, `ToolbarGrid`, `IconSet` |
| `23fbf49` | RB2: the Word profile's ribbon and the mail composer's, the 35 items, their words |
| `b9c0c4b` | RB2: the chrome and the shell in both editors, the clipboard's buttons |
| `2a46e8b` | RB3: `ember-ribbon`, and the browser demo under it |
| `42d574b` | RB3: `ember-fx-ribbon`, and the JavaFX demo under it |
| `6dbb5dd` | RB3: the browser's tests in three engines, the demos' tests in the ribbon |
| `d18dc56` | RB3: the selection painted while a field has the focus, states over the pointer, READMEs |
| `4cd4a64` | RB3: `Enter` on a tab goes on into its panel in the browser too; the tests measure |
| `93ecb1a` | this plan, draft 0.2 |
| `fe86bc8` | RB5: a context's way out, the announcement in one line, the dialogs' forms |
| `5d1e102` | the merge of `master` (`9cda7c5`, WL10 and 3.5.0-SNAPSHOT) into `ribbon`, with the places of WL10's commands; `master` was fast-forwarded to it |
| `fceb120` | RB5: the tests of the transitions and of the five dialogs on both platforms and in both demos, and what they found |
| `1500cf8` | this plan, draft 0.3; `master` took it in with WL11 (as `ca68b83`), and `rb4` starts here |
| `59637c2` | RB4: the single line, a ribbon of one tab and its chips, on both platforms |
| `e601586` | the merge of `master` (`95e6eed`, WL11) into `rb4` |
| `8a4897a` | four drawings for WL11's commands and Restrict Editing, 138 |
| `848e0f3` | WL11's commands in their places; Insert's Symbols with a middle step |
| `7608549` | the browser harness's port from `EMBER_HARNESS_PORT` |
| `30d7f6b` | the mail composer in both demos |
| `1dccd50` | the READMEs of RB4 |

### E.1 RB1: model and icons

**Built** as section 5 says, with these differences from its sketches: `Place` names several neighbours (D-RB24);
`ToolbarNumber` has `show` and `parse` in place of a unit and digits, since a length is written as the language
writes it (D-RB26); `RibbonModel` is the ribbon of one editor as both renderers hold it, with the strip, the
selection, the colours and symbols used last and the key tips behind one door; `MenuLines`, `Palette`, `Symbols` and
`RibbonLabels` (where a large button's label breaks) are shared too. `TouchSheet` waits for RB6.

**Gate.** 61 tests in `ember-ribbon-core` on each row: the properties of 7.2 and 8.2 over generated widths and orders,
Home's table of 7.5 from the mock-ups' widths, `FocusGrid` over generated panels, the prefix property over generated
labels, the transitions of 6.2, the state's round trip. `ember-icons`: the generator reproduces the checked-in source
from `icons.json` (a tool test), every drawing compared with the data, every name of the definition resolves.

**The three places of 16.5** were compiled as stubs and judged by TASTy-MiMa before anything used them: `RibbonAddition`
as a new parent of the additions, `shell` and `chrome` on both editors, the browser editor's `toolbar` as a lazy value. No
problem against `835e019` nor against the 3.3.0 state.

### E.2 RB2: definition and items

**Built:** ten tabs with 43 groups. The definition's data file (`ribbon-definition.json`) and the resolved ribbon agree but
for one group: WL10 had added Compare to the toolbar, and it stands on Review as 6.3 had reserved it, with the drawing
of two pages. All 83 items of the toolbar are placed; the one that inserts a table of 3 by 3 at once gives way to the
grid, as planned. The mail composer's definition is there and tested without a screen; its ribbon of one tab is drawn
by RB4.

**The clipboard in the HTML** (XT-RB2) is built: an attribute on the first element of what is copied, with a mark of the
text it came with. Only an editor with a chrome writes it.

**Gate.** The resolved Word ribbon and the mail ribbon as golden texts; nothing on "More"; every layout of a group holds
the same items; the toolbar's ids unchanged; words, help and key tips complete in English and German; every shortcut
hint held against the item it stands for in a twin session; each new command. In numbers: E.5.

### E.3 RB3: the classic ribbon

**Built:** both renderers over the same `RibbonModel`, from the design's measures; the browser's in the canvas's light and
dark tokens, JavaFX's in colours derived from Modena's. The pictures of both were laid beside `Main`, `Klassisch-1024`,
`Klassisch-800`, `Popups`, `Tastentipps`, `Dunkel`, `Registerkarten` and `JavaFX` of the canvas and corrected until only the fonts
differed. Both Word demos show the ribbon alone (D-RB23) with a File tab that opens and saves DOCX and prints: a
fragment in code both demos share (6.5). The contextual tabs come by their predicates; their finish is RB5.

**Decisions** (D-RB21 to D-RB23 are in section 22):

| Id | Decision | Why |
| --- | --- | --- |
| D-RB24 | A place names several neighbours; the first that is there counts | a fragment must not depend on which other modules an application has |
| D-RB25 | A `RibbonAddition` gets the `EditorParts` and brings the words of its ribbon itself (`ribbonTexts`) | contextual tabs ask the session; a module's labels are its own |
| D-RB26 | `ToolbarNumber` shows and reads its text itself | "2,5 cm" and "0.98\"" are one value |
| D-RB27 | An icon the definition names wins over the item's | the toolbar's ligatures are of another family; an application names its own with the fragment |
| D-RB28 | `RibbonText` lives in `ember-actions`; a label may hold soft hyphens, and Home has key tips made by hand in both languages | the core has no words; a large button breaks "Seitenränder" where German does |
| D-RB29 | A picture from a file is offered only where the profile's media policy takes the address the platform has for it, or the application stores the file | a command that would be refused is no command |
| D-RB30 | The fragment in the copied HTML counts only with its text unchanged, and only an editor with a chrome writes it | another program may change the text and keep the attribute; without a ribbon nothing changes |
| D-RB31 | On JavaFX the ribbon draws its menus, fields and lists itself, from buttons and text fields | one look, one placement and one set of keys for every popup, the browser's; Modena's would stand out among them |
| D-RB32 | The chrome belongs to the editor, not to its view: made once, it stays over a switch between pages and the continuous view | it keeps its tab, its focus and its state |
| D-RB33 | In an editor with a chrome a click on a picture selects it; a double click opens its tab | F-RB4; the commands for pictures could not be reached with the pointer |
| D-RB34 | The gallery in the panel is one stop of the keyboard, which opens the whole gallery; a split button's and a colour's key tip opens the menu | six previews would be six steps on the way to the next group; the menu repeats the main item (10.2) |
| D-RB35 | Word's own styles are called by their names in the user's language | "Heading 1" under a German label |
| D-RB36 | A press on another control sets what was typed into a field first and gives the focus back to the document | one typed 18 and pressed Bold: both are meant |
| D-RB37 | The browser's ribbon can change its theme while it stands | an application may have a switch of its own for light and dark, as the demo has |

**Findings:**

| Id | Finding | What became of it |
| --- | --- | --- |
| F-RB2 | `TableNode.alignments`, Markdown's column alignment, is shown by no Word view | `column-alignment` aligns the paragraphs of the column's cells, which every view shows |
| F-RB3 | The header's "back to where the caret was" lived from the toolbar asking every item for its state | `HeaderFooterActions` listens to the session itself |
| F-RB4 | A click on a picture selects it in no engine, nor on JavaFX | D-RB33 |
| F-RB5 | On JavaFX a picture selected as a node was not shown as selected, and an arrow key from it went to the start of the document | the view draws the box around it, also for a floating picture; the keys go on from its sides |
| F-RB6 | Chromium and Firefox show nothing of the document's selection while an input of the page has the focus | the chrome's host paints it on the editor's decoration layer until the focus is back (XT-RB3, for the ribbon's own fields and the dialogs it opens) |
| F-RB7 | JavaFX 25 has nothing that makes a screen reader speak by itself | a contextual tab appears silently there |
| F-RB8 | JavaFX sends what a key types as an event of its own, to whatever has the focus by then: the last letter of a key tip landed in the document | the ribbon lets nothing through that belongs to a key it used |
| F-RB9 | JavaFX forgets a popup's styles when it closes | each popup is made anew |
| F-RB10 | A small group's button can be wider than the group ("Tabellen": 79 px, its button 86) | the solver leaves such a group as it is (7.2 had it) |
| F-RB11 | Playwright's own Firefox does not start on the owner's PC ("spawn UNKNOWN", known from WL2) | the runs used the installed Firefox through the channel `moz-firefox` |
| F-RB12 | `data-command` on a select or an input, which the toolbar's tests used, has no counterpart where a list is a button | `data-menu` names what opens, `data-command` what runs, on both platforms (as properties of the nodes on JavaFX) |
| F-RB13 | A document editor without a ribbon grew by a third of a percent (E.5) | reported; the seam is small, and what a paste reads must be there for a copy from an editor with a ribbon |
| F-RB14 | `HANDOVER.md`, which the build's brief names for the owner's rules, does not exist | the brief's own list of them was followed |

### E.4 The questions of 19.1 and 19.2

**JavaFX (S-RB1).**

| Question | Answer |
| --- | --- |
| `Alt` alone, told from its other uses | Yes, by the rule of 9.2, with a filter on presses and releases. The test feeds the sequences of `AltGr` (as `Ctrl` and the right `Alt`, and as `Ctrl` with `Alt`), `Alt+Shift` in both orders, `Alt+Tab`, `Alt+0128` on the number pad and `Alt` held for a click: none starts the key tips. With a `MenuBar` in the window plain `Alt` and `F10` stay the menu bar's. What a keyboard, a dead key and an input method really send is a hand test (E.6) |
| The strip: toggle buttons or a `TabPane` | Toggle buttons with `TAB_ITEM` in a row with `TAB_PANE`, which answers which is selected. What a screen reader says is a hand test |
| Are the drawings crisp at 18 px | Yes, at 100, 125 and 150 %, at weight 400 |
| What does measuring a tab cost, can a layout change without a second pass | 4 to 13 ms for every layout of a tab, once, when the tab is first shown; reading the states of Home again, as every change of the selection does, 0.03 ms. `layoutChildren` changes the groups' layouts in the same pulse: the new nodes get their styles at once (`applyCss`) and are laid out by the pass that runs |
| Does a `Popup` with `autoHide` leave the focus alone, and where does its closing click go | Yes; the click reaches what is under it once the popup does not consume it. It stays on the screen at its edges (tested at the corners and near the lower edge). A second screen with another scale was not at hand |
| The large split button as two buttons | It looks and behaves as one: one frame under the pointer and while open, one stop for the arrow keys |
| What the view shows of the selection while a field has the focus | The selection as before, without the caret. Nothing more is needed |
| Modena's looked-up colours | A good ribbon by default and under a dark `-fx-base`; the panel needs its own step from the base in the dark, and a field's text Modena's colour for text on an inner background |

**The browser (S-RB2).**

| Question | Answer |
| --- | --- |
| Do the four keys reach the page | Yes, and it can keep them, in Chromium, Firefox and WebKit, as the tests press them. Whether a browser's own window takes one first is a hand test: the engines ran without their windows |
| Do popovers nest when the pointer rule cancels `mousedown`; does light dismissal still work | Yes to both, in the three engines: dismissal goes by `pointerdown`, which is not cancelled |
| What does measuring cost, how late do fonts change a width | 3 to 12 ms for every layout of a tab in Chromium and Firefox, 7 to 19 in WebKit, once, when the tab is first shown; `loadingdone` of `document.fonts` measures again. Reading the states of Home again, as every change of the selection does: 0.1 to 0.2 ms |
| Does a button's `execCommand("copy")` fire the controller's event; what does `clipboard.read()` hand over; does the attribute survive | It does in the three engines, with every format written. Chromium, with the permission, hands over `text/plain` and `text/html`, the attribute in it. Firefox and WebKit ask the user on the page, which no test can answer: a hand test. The refusal is tested in all three |
| What is shown of the selection while an input has the focus | Nothing (F-RB6) |
| NVDA over the roles | a hand test |
| Forced colours | Every state is told apart: pressed and selected take the system's highlight, buttons have a border, unavailable ones the system's grey |

### E.5 The gate

Run at `4cd4a64` in a clean clone of the branch, with an empty build cache of its own, so that every task ran.

| Step | Result |
| --- | --- |
| `compile`, `Test/compile`, `scalafmtCheckAll` | no error |
| `test`, every module on both rows | 418 suites, 5,208 tests (2,597 on Scala.js, 2,611 on the JVM), none failed. One is cancelled as before: the page timing run of `ember-fx-document-control`, which wants its switch |
| of these, the ribbon's | `ember-ribbon-core` 63 on each row; `ember-icons` 2 and 3; `ember-actions` 78 on each row (22 before RB2); `ember-page-actions` 30 and `ember-review-actions` 18 on each row, the whole Word ribbon among them (`WordRibbonSpec`, 11); the fragment in the clipboard's HTML 4 on each row; `FxEditorChromeSpec` 7; `FxEditorRibbonSpec` 24; `FxDemoSpec` 4 |
| the tools' tests, the boundaries of the resolved modules, the corpora | pass |
| the browser suite in Chromium, Firefox (the installed one, F-RB11) and WebKit | 1,361 tests, none failed; `ribbon.spec.mjs` is 59 of them, 21 in Chromium and 19 in each of the others |
| the demo's tests; the Pages build and its tests | 16 pass; 19 pass |
| TASTy-MiMa 1.4.1 | 46 Scala.js and 43 JVM artifacts, each against its counterpart at `835e019` and at 3.3.0: no problem. The four new modules have no counterpart |

**The three places of 16.5** are clean in that run too: the additions with their new parent (`ember-page-actions`,
`ember-review-actions`), `shell`, `chrome` and the other new members on both editors, the browser editor's lazy `toolbar`.

**Bundles**, `fullLinkJS`, bytes with gzip in brackets:

| Bundle | `835e019` | `4cd4a64` |
| --- | --- | --- |
| content profile text | 2,328,432 (327,199) | 2,328,432 (327,203) |
| content profile markdown | 2,950,200 (412,665) | 2,950,200 (412,670) |
| content profile standard | 3,348,985 (463,488) | 3,348,985 (463,494) |
| a mail composer: `DocumentEditor`, `FlowOnly`, no page module, the toolbar | 5,997,978 (816,804) | 6,012,870 (819,623) |
| a Word editor with pages and every addition of the demos, the toolbar | 8,414,618 (1,156,512) | 8,430,634 (1,159,497) |
| the same with the ribbon's model and no renderer | | 8,996,227 (1,242,809) |
| the same under the ribbon, without drawings | | 9,530,239 (1,326,448) |
| the same under the ribbon with `EmberIcons` | | 9,570,666 (1,340,247) |

The content profiles have the bytes they had. An application that mounts a document editor and no ribbon pays for the
seam: 14.9 to 16.0 kB, 2.8 to 3.0 kB compressed, a third of a percent (the chrome's host, the fragment a paste reads from
HTML, the dialogs' second door). That is not nothing, which section 17 asked for the mail profile (F-RB13); the ribbon's
own modules are not in it. The ribbon costs a Word editor 1.14 MB, 181 kB compressed, 15.6 %: half of it the definition
with the 35 commands, their dialogs and the words in two languages, nearly half the renderer, the drawings 40 kB
(14 kB compressed, against the plan's 11). No budget is set; where to save is in the words, which one language at a
time would halve, and is not looked for yet.

Not run: the CI's benchmark steps, which the ribbon's modules are not part of.

### E.6 Left for a person

Nothing here was ticked off by a machine. Items 1 to 6 are RB3's, 7 to 10 RB5's:

1. **The look**, side by side with the canvas, at three widths, on both platforms, and JavaFX at the screen's own scale.
2. **A screen reader**: NVDA with Firefox and Chrome, NVDA or Narrator with JavaFX. The strip, a tab, the panel, a split button,
   a field and its list, the gallery, an unavailable button; the appearing Table tab is spoken in the browser and not on
   JavaFX (F-RB7).
3. **Key tips with a real keyboard**: `AltGr+Q` and `AltGr+E` in the document must type `@` and `€` and show no key tips; a dead key
   (`´`, then `e`) and an input method likewise; `Alt` alone must show them on JavaFX, and nothing in the browser.
4. **The browser's own keys** in a real window: `Alt+F10`, `Ctrl+F6`, `Ctrl+F1` in Chrome, Edge and Firefox.
5. **Paste by the button** in Chrome (asks once), Firefox and Safari (a small "Paste" at the pointer).
6. **Two screens with different scales**: a popup of the JavaFX ribbon on each.
7. **The announcement with a screen reader**: NVDA with Firefox and Chrome. The caret into a table: "Tabelle: Registerkarte
   verfügbar" once, nothing while the caret moves on in the table, the line again after leaving and coming back; into a
   header: its line, and the tab is the selected one. On JavaFX nothing is said (F-RB7).
8. **The five dialogs with a screen reader**, in the browser and on JavaFX: the title, each field with its label, the
   line that says what was wrong after OK, and the focus back in the document after closing.
9. **`Esc` in a header with a real keyboard and an input method**: while a word is being composed `Esc` must end the
   composition and stay in the header; pressed again it leaves.
10. **The look of the contextual tabs**, beside "Kontext-Tabelle" and "Registerkarten" of the canvas, on both platforms: a
    tab that waits, the selected one, the way out of a header, two contexts at once, a narrow strip. The pictures of this
    build are in `target\ribbon-pictures` (`rb5-…`).

Items 11 to 15 are RB4's (E.10, E.11):

11. **The single line** beside "Einzeilig und Mail" of the canvas, on both platforms: the Word editor at 700 px and at 430 px,
    a group's arrow, "…", the ribbon's menu with its three modes and Show Tabs Only, `Ctrl+F1`, the key tips in the line.
    The pictures are `rb4-…` in `target\ribbon-pictures`.
12. **The mail composer** in both demos: writing a message, the table's chip and its popup, a picture's chip, the window
    narrowed until "…" appears; with NVDA in the browser the chip's line, "Tabelle: Befehle verfügbar", once.
13. **A touch screen**: with only a coarse pointer `Auto` gives the line at any width; whether the line can be used with a
    finger at a mouse's measures (F-RB36).
14. **The strip's scroll buttons** with a mouse, the wheel and a finger, on both platforms.
15. **WL11's commands** from their places in both demos: crop, the two turns and the reset of a picture, Select Table.

### E.7 RB5: the contextual tabs and the dialogs

**Built** as 6.2 and 10.7 say, in two commits around the merge (`fe86bc8`, `fceb120`). The three tabs came by their
predicates since RB3; RB5 is their finish: the ways out of a header, what a tab looks like while it waits and when it is
selected, the announcement, a strip too narrow for its tabs, the five dialogs, and the tests of all of it on both
platforms and in both demos. The pictures of both demos were laid beside "Kontext-Tabelle" and "Registerkarten" of the
canvas and the measures of "Aufbau": groups, layouts and looks of the three tabs are the canvas's. The dialogs have no
picture there and follow the editor's own.

**Decisions:**

| Id | Decision | Why |
| --- | --- | --- |
| D-RB38 | A context names its way out: `RibbonContext.leave`, the id of a command of its tab. `RibbonModel.leave` answers with the way out of the contexts that hold, the last in the strip first, and the control that runs it is marked in the model (`BoundControl.Button.leaves`), not named in a stylesheet | 6.2 gives a header three ways out; a renderer must not know what a header is, and an application's context gets the same by naming one command |
| D-RB39 | `Esc` is the way out only from the document, with a caret or a range there, no popup open, no key tip typed and no word being composed | `Esc` has older meanings: it closes a popup, ends the key tips and an input method's composition, and a selection of cells steps back to a caret first |
| D-RB40 | A selected contextual tab looks like every selected tab; the accent marks a tab that waits and the way out | the canvas ("Kontext-Tabelle"). RB3 had drawn the selected one in the accent too, and named the header's Close button in the stylesheet |
| D-RB41 | In a strip too narrow for its tabs, the tab that appears is brought into sight, after the selected one | a tab nobody sees has no commands |
| D-RB42 | Tabs that appear together are told in one line; the line stands six seconds in the live region and goes; the same line again is said again, for which the region is empty for a moment | 6.2: once per appearance. A line that stays is read by whoever walks the page later, and a region whose text did not change says nothing |
| D-RB43 | A form of one group gives the group no name; a text of several lines has its label over it, and the label breaks to the text's width | "Link" as a box around the three fields of "Link einfügen" said nothing; the alternative text's label is a sentence, which made the dialog 969 px wide on JavaFX |
| D-RB44 | The link's dialog is called Insert Link, or Edit Link in a link. An address is read as one types it: `www.` gets `https://`, a mail address `mailto:`, what names its scheme and everything else is left to the profile's link policy. Without an address the dialogs for a link and a picture say so. A link typed by the dialog leaves the caret behind it | Word's dialog, and what one types into it. The typed link had stayed selected: the next key replaced it (F-RB21) |
| D-RB45 | Insert Table has Word's heading for its two numbers, "Tabellengröße" | the one form of one group whose group says more than the title |
| D-RB46 | The fields of every group of a dialog stand in one line. JavaFX has one grid for all groups; in the browser the dialog measures its widest label when it opens and gives it to its rows (`--ember-form-label`) | each row is a grid of its own, so a label longer than the stylesheet's eight rem moved its field (F-RB22). `subgrid` was tried and does not reach through a `fieldset` |
| D-RB47 | The ribbon's page of the browser harness links the document editor's stylesheet | an application with a document editor links it; the ribbon's dialogs are the editor's, and were tested bare |
| D-RB48 | On JavaFX a press beside the live header or footer goes to the body: the page view puts the caret there before the press is read | 6.2's third way out, which the browser's page view had and JavaFX's had not (F-RB20) |

**Findings:**

| Id | Finding | What became of it |
| --- | --- | --- |
| F-RB15 | `Ctrl+Home` in a header goes to the start of the body, and so leaves the header | the Word-level track's keys; reported to it, not changed |
| F-RB16 | The 134 drawings have no lock | Restrict Editing wears `preview` (E.8). A new drawing needs the pinned package, which this build may not fetch. RB4 added `lock` (E.11): Restrict Editing and the group Protect wear it |
| F-RB17 | The viewport of Scala EE UI 1.1.0 has windows that are not modal, overlays without light dismissal, `Escape`, focus handling or a limit to the viewport's height, and no way from an element to its viewport | Q-RB5, XR-RB4. Nothing of it is built, and there is no side branch |
| F-RB18 | The phone panels of `NativeEditorToolbar` are native popovers too | for the same question |
| F-RB19 | WL10's AutoCorrect takes a second capital back while one types in a word | a demo test that typed "Danach" into a word types lower case now |
| F-RB20 | On JavaFX every press on the page of a live header went to the header: the hit test asks the live story first, wherever on its page the point is | D-RB48. A press on the header itself stays in it; the test presses both |
| F-RB21 | A link typed by its dialog stayed selected, so that the next key replaced it | the caret stands behind the link (D-RB44) |
| F-RB22 | At the system's font the fields of Table Properties stood at two edges, 22 px apart, and those of the link's dialog 9 px, in the three engines | D-RB46 |
| F-RB23 | The strip of tabs shows nothing of the tabs it has scrolled away when it is narrow; they are reached by the keys or the wheel | left for RB4, whose single line is what a narrow place gets |
| F-RB24 | `FxStandardViewsSpec`, a test of FX3 that waits ten seconds for a picture loaded in the background, timed out once in the gate's full run, while another thread's build ran beside it | not touched here; the full run was repeated (below). Reported to the Word-level track |

**Gate.** In the clean clone of E.8, at `fceb120`:

| Step | Result |
| --- | --- |
| `compile`, `Test/compile`, `ember-fx-spike/compile`, `scalafmtCheckAll` | no error |
| `test`, every module on both rows, the JavaFX suites among them | 438 suites, 5,355 tests (2,666 on Scala.js, 2,689 on the JVM). The first full run had one failure, F-RB24; the second, from an empty cache again, none. One is cancelled as before |
| against the merge's gate | no suite gone and none with fewer tests; 2 new (`FxRibbonContextSpec` 3, `FxRibbonDialogSpec` 5), 1 larger (`FxDemoSpec` 5) |
| of these, RB5's own | `RibbonModelSpec` 6, `RibbonItemsSpec` 26 and `WordRibbonSpec` 12 on each row; `FxEditorRibbonSpec` 24, `FxRibbonContextSpec` 3, `FxRibbonDialogSpec` 5, `FxDemoSpec` 5 |
| the full link, `editorMetadata`, `publishLocal`; the DOCX corpus and the schema check | no error; 1,647 of 1,647 files equal after the round trip |
| the tools' tests, the boundaries of 111 resolved projects, 11 corpus cases, the server import | pass |
| the browser suite in Chromium (472), Firefox (458, the installed one) and WebKit (458) | 1,388 tests: 1,386 passed and 2 expected failures as before, none unexpected, flaky or skipped. `ribbon.spec.mjs` is 86 of them, 30 in Chromium and 28 in each of the others (59 before RB5) |
| the CI's benchmarks | pass |
| the Pages build and its tests; the demo's tests | 23 pass; 20 pass |
| TASTy-MiMa 1.4.1 against 3.0.0, 3.1.0, 3.2.0, 3.3.0 and 3.4.0 | as at the merge: 437 comparisons; no problem against 3.3.0 and 3.4.0; against 3.0.0 to 3.2.0 the 17 known ones of `ember-docx` and nothing else |
| the content profiles' bundles, bytes (gzip) | text 2,328,634 (327,255), markdown 2,950,440 (412,707), standard 3,349,225 (463,540): the bytes they had |

**What a ribbon costs**, the applications of E.5 again, `fullLinkJS`, bytes with gzip in brackets:

| Bundle | `4cd4a64`, RB3 | `fe86bc8`, RB5's first commit | `5d1e102`, the merge | `fceb120`, RB5 |
| --- | --- | --- | --- | --- |
| a mail composer, the toolbar | 6,012,870 (819,623) | 6,012,927 (819,626) | 6,015,229 (819,877) | 6,019,980 (820,584) |
| a Word editor with pages and the six additions the demos had then, the toolbar | 8,430,634 (1,159,497) | 8,430,692 (1,159,534) | 8,540,754 (1,178,598) | 8,543,811 (1,179,109) |
| the same with the ribbon's model and no renderer | 8,996,227 (1,242,809) | 8,999,892 (1,243,498) | 9,110,890 (1,262,707) | 9,116,464 (1,263,472) |
| the same under the ribbon, without drawings | 9,530,239 (1,326,448) | 9,538,680 (1,327,973) | 9,650,971 (1,346,732) | 9,656,545 (1,347,560) |
| the same under the ribbon with `EmberIcons` | 9,570,666 (1,340,247) | 9,579,107 (1,341,757) | 9,691,398 (1,360,453) | 9,696,972 (1,361,316) |
| a Word editor with the nine additions the demos have since the merge, the toolbar | | | 8,666,203 (1,196,443) | 8,669,367 (1,196,961) |
| the same under the ribbon with `EmberIcons` | | | 9,824,744 (1,379,575) | 9,830,424 (1,380,289) |

RB5 costs the ribbon 14.0 kB, 2.4 kB compressed: 8.4 kB its first commit (the way out, the announcement, the forms), which an
editor without a ribbon does not see (58 bytes), and 5.6 kB its second. Of the second an editor without a ribbon has 3.1 kB
(0.5 kB compressed) and a mail composer 4.8 kB (0.7 kB): the dialog that measures its labels, which is the document editor's
and not the ribbon's. The 110 kB between the two middle columns are WL10's own, which the merge brought: what `master` gained
after `835e019`. The ribbon costs a Word editor 1.15 MB, 182 kB compressed, 15.5 %, as it did (E.5); with the nine additions
of today's demos it is 1.16 MB and 183 kB. The content profiles have the bytes they had.

### E.8 The merge with `master`

On 2026-12-18, in the middle of RB5 and on the coordinator's word: `master` at `9cda7c5` (WL10 complete, 3.5.0-SNAPSHOT,
3.4.0's base `12dee94` behind it) was merged into `ribbon` in the worktree (`5d1e102`), the full gate was run on the
merge in a clean clone, and `master` was fast-forwarded to it. Nothing was pushed or tagged, and no commit was rewritten:
the release bases `de88925`, `74af581`, `0d3a927`, `78a883d` and `12dee94` are ancestors of `5d1e102` as they were.

**Conflicts.** Five files, each because both sides had added to the same list: the README's module line, three module
lists of `build.sbt`, the additions of the two Word demos, and the JavaFX demo's test. Both sides are kept, and the demos
still show the ribbon alone.

**WL10's commands** got the places of 6.3, and the Word editor has no tab "More". **WL10's tests** of the demos pressed
the commands in the toolbar, which the demos no longer have: its three tests of the browser demo and its checks in
`FxDemoSpec` press them in the ribbon, with every check they had.

**Decisions:**

| Id | Decision | Why |
| --- | --- | --- |
| D-RB49 | The File tab has one id, `file`, and whoever comes first makes it, first in the strip: a module (`DocumentRibbon.onFileTab`) or an application. Templates stand first on it, the options last, an application's groups between | 6.3 had "an application's File tab" for three of WL10's commands. A module cannot wait for an application to bring the tab, and its commands would stand on "More" |
| D-RB50 | A ribbon with a fixed tab `home` starts on it when nothing is remembered, though File stands before it | Word starts on Home; the first tab of the strip was the start before there was a File tab |
| D-RB51 | Restrict Editing is a large toggle in a group *Schützen* on Review after *Vergleichen*, with the drawing `preview`; New from Template is a button (`description`), Styles from Template a gallery (`style`), AutoCorrect Options a button (`tune`) | 6.3 and Word; drawings of the set that ships (F-RB16) |
| D-RB52 | `ember-autocorrect` and `ember-templates` depend on `ember-ribbon-core`, and their additions and `ProtectAddition` are `RibbonAddition`s | a module's place on the ribbon is its own (D-RB25); the module is headless and small |
| D-RB53 | A label's soft hyphen after a real hyphen shows no second one | "AutoKorrektur-Optionen" breaks after its hyphen |
| D-RB54 | The viewport stays out of the ribbon until the owner has answered Q-RB5 | his question, and a change of the build's import rule |

**The gate at `5d1e102`**, in a clean clone with an empty build cache of its own and a private Ivy home, the load steps
under the lock the threads share:

| Step | Result |
| --- | --- |
| `compile`, `Test/compile`, `ember-fx-spike/compile`, `scalafmtCheckAll` | no error |
| `test`, every module on both rows, the JavaFX suites among them | 436 suites, 5,346 tests (2,666 on Scala.js, 2,680 on the JVM), none failed. One is cancelled as before: the page timing run, which wants its switch |
| against WL10's gate (395 suites, 5,027 tests) and RB3's (418, 5,208) | no suite gone and none with fewer tests against either: 41 new and 2 larger against the first, 18 new and 8 larger against the second |
| the full link, `editorMetadata`, `publishLocal`; the DOCX corpus and the schema check | no error; 1,647 of 1,647 files equal after the round trip, every line as in WL10's gate |
| the tools' tests, the boundaries of 111 resolved projects, 11 corpus cases, the server import | pass |
| the browser suite in Chromium (463), Firefox (449, the installed one) and WebKit (449) | 1,361 tests: 1,359 passed and 2 expected failures as on `master`, none unexpected, flaky or skipped |
| the CI's benchmarks (`run.mjs`, 15 in the browser, the large move in three engines) | pass |
| the Pages build and its tests; the demo's tests | 22 pass; 19 pass |
| TASTy-MiMa 1.4.1, 3.5.0-SNAPSHOT against 3.0.0, 3.1.0, 3.2.0, 3.3.0 and 3.4.0 (`12dee94`, published from a clone at that commit) | 437 comparisons of artifacts on both rows. Against 3.3.0 (89) and 3.4.0 (97): no problem. Against 3.0.0 to 3.2.0 only `ember-docx`, with the 17 known problems of WL10's own gate in package-private types, the same list line for line |
| the content profiles' bundles, bytes (gzip) | text 2,328,634 (327,255), markdown 2,950,440 (412,708), standard 3,349,225 (463,540): the bytes of WL10's gate, gzip within 8 bytes |

**The fast-forward.** The main working tree was on `master` at exactly `9cda7c5` and clean but for an untracked copy of
this plan's draft 0.1 (sha256 `6372a2b7…af13`), which was moved to
`scala-ee-ui-ember-ribbon-handoff\RIBBON-PLAN-0.1-main-tree-copy.md`; then `git merge --ff-only ribbon`. From then on that
tree is the Word-level track's again, which builds WL11 there.

### E.9 For the Word-level track: the items WL11 reuses

WL11 (pictures, the handles of tables, a context menu) uses these items instead of making new ones. RB5 changed no id
and no key of a field; what it changed in what an item does or shows is in the last column.

| Id | Kind | Keys of its form's fields | Changed in RB5 |
| --- | --- | --- | --- |
| `table-properties` | dialog | `table-width`, `table-place`, `table-indent`, `table-header`, `row-height`, `row-rule`, `row-break`, `column-width`, `cell-vertical` | nothing |
| `insert-table-dialog` | dialog | `table-columns`, `table-rows` | its group is called "Tabellengröße"; the title is the label without its ellipsis |
| `table-grid` | `ToolbarGrid` | | nothing |
| `alt-text` | dialog | `picture-alt`, a text of several lines | four rows of 44 columns for three of 40; the title without the ellipsis |
| `picture-url` | dialog | `picture-address`, `picture-alt` | without an address it says so and stays |
| `picture-file`, `replace-picture` | actions over the shell's file chooser | | nothing |
| `picture-width`, `picture-height` | `ToolbarNumber` | | nothing |
| `header-row` | toggle | | nothing |
| `column-alignment` | `ToolbarChoice` | | nothing |
| `insert-row-above`, `insert-row-below`, `insert-column-left`, `insert-column-right`, `delete-row`, `delete-column`, `delete-table`, `merge-cells`, `split-cell`, `table-style` | the toolbar's own | | nothing |
| `link`, not on WL11's list | dialog | `link-address`, `link-text` (only at a caret outside a link), `link-title` | called Insert Link or Edit Link; the address read as typed; the caret behind a typed link (D-RB44) |

Every dialog of the editor, WL's among them, has its fields in one line since RB5 (D-RB46): `FormDialog` sets
`--ember-form-label` on itself when it is shown, and the stylesheets of `ember-toolbar` and of the demo read it.

### E.10 RB4: the single line, one tab and the mail ribbon

**Built** on the local branch `rb4`, from `ribbon` at `1500cf8`, on 2026-12-18, in the commits of the table above. In its
middle the build changed hands (the owner, 03:38Z: the rest of the ribbon with another model); what was in the tree was
kept before anything was committed, and `59637c2` is all of it, finished and tested. What it is, section by section, is in
the notes *As built* of 6.4, 8.1 to 8.4 and 10.6; in short:

- **Headless.** `RibbonLook` gives the mode and the density for a width (D-RB55, D-RB56); `LineForm` what a control is in
  the line (D-RB58); `SingleLine.Measure` takes what a renderer measured and solves the line, keeping the overflow's room
  and, without a strip, that of the quick access items and the chips (D-RB59, D-RB61). `RibbonModel` holds the chosen mode
  (`RibbonState.mode`), the chips, the key tips of a ribbon without a strip (D-RB62) and the line that announces a chip.
- **Both renderers, twins**: the line (`LinePanel`, `FxLinePanel`), the ribbon's menu (D-RB57), chips, popups that fit
  (D-RB63), the strip's scroll buttons (D-RB64); in the browser the look guard (D-RB65) and a popup that closes only on a
  scroll that moves its control (F-RB25).
- **Fixtures.** The browser harness's page `/ribbon` takes `?mode=`, `?density=` and `?base=mail` (a mail composer under
  `DocumentRibbon.mail`); JavaFX's `FxRibbonFixture` has the same. Two golden lists, the Word ribbon's line on every tab and
  the mail ribbon's (`ember-ribbon-core/src/test/golden/word-ribbon-line.de.txt`, `mail-ribbon-line.de.txt`), are walked by
  both renderers.
- **The demos.** Both have a mail composer under the mail ribbon, the page and the tab *E-Mail*, over the same message
  (`MailSample`, shared like `WordSample`), with a test each; both Word demos show the line below 960 px.

**The pictures** of the line, the menu, the key tips, the overflow, the chips and the mail composer were laid beside
"Einzeilig und Mail" of the canvas on both platforms: they match it but for the font (Segoe UI here, Inter on the canvas)
and "…", which the canvas draws always (D-RB59). They are `rb4-browser-…` and `rb4-javafx-…` in `target\ribbon-pictures`.

**Not built:** touch density's own sizes (F-RB36). RB4's gate names "by hand on a touch screen"; that is E.6, 13.

**Decisions:**

| Id | Decision | Why |
| --- | --- | --- |
| D-RB55 | One place decides the look, `RibbonLook`: the mode an application fixes, else the user's choice in the ribbon's menu, else the width. `Auto` is the classic ribbon from 960 px of the ribbon's own container and the single line below; a renderer whose measures grow with the text divides its width by that factor. At touch density `Auto` never gives the classic ribbon | 8.1. One rule for both platforms; the container's width, because an editor may be a column of a page |
| D-RB56 | A ribbon of one fixed tab is always the line: no strip, no menu, no mode to choose, nothing to collapse | 8.3. A mail composer's toolbar must not turn into a panel of three rows, and a strip of one tab says nothing |
| D-RB57 | The ribbon's own menu at the strip's end replaces RB3's collapse button and the pin: the three modes as radio entries and Show Tabs Only (`Ctrl+F1`). The user's choice is kept in `RibbonState.mode`; a mode the application fixes leaves only Show Tabs Only | 8.1 names the menu. Two controls for one state were one too many, and the pin had nothing left to do |
| D-RB58 | `LineForm` says what a control is in the line: a button, a split button, a menu, the current option of a choice (one menu button that wears its icon), a list (the style gallery too, which opens the whole catalogue), a field (family 124 px, size 52 px), a colour, a stepper (84 px, the item's icon in place of its caption), a check box | the canvas's "Einzeilig"; one table both renderers read |
| D-RB59 | The overflow button "…" is drawn only when a group is behind it, but the solver keeps its room at every width | a button that opens nothing is noise, and a line that moved when it appeared would show the solver's steps as a jump. The canvas draws it always |
| D-RB60 | After every shown group a gap with a hairline, none after the last, so that the page holds exactly what the solver counted; a group none of whose named essentials is there keeps its first control | a group that shows nothing cannot be opened |
| D-RB61 | Chips take their room from the line by the solver; none is reserved. A chip opens its tab's groups under each other, each under its name | a reserved room would be empty most of the time; the line gives up essentials for a chip as it does for a narrower window |
| D-RB62 | In a ribbon without a strip the key tips are of one level: the quick access items' digits, the controls, the chips; `Esc` leaves. A control folded into its group's arrow, a current option's button or the overflow has its tip typed on what holds it | 9.5 has two levels because of the strip; without one, the second is the only one |
| D-RB63 | A group in a popup takes the widest of its layouts there is room for; in the overflow's popup and a chip's a group is as high as its controls, with a hairline between two | a group's widest layout can be wider than a narrow window, and the panel's three rows for a group of one row left holes |
| D-RB64 | F-RB23 is answered by a scroll button at each end of the strip, shown only where tabs are out of sight. They take no keyboard stop, and a tab reached by the keys comes into sight clear of them | the keys and the wheel reached every tab already; a pointer had nothing to see |
| D-RB65 | In the browser the look holds still where it would flip back within 250 ms by at most 32 px, as a page scroll bar that the ribbon's own height causes does: it stays the line in that band until the user chooses | a scroll bar that came with the classic ribbon and went with the line made the ribbon flicker between the two |
| D-RB66 | WL11's five commands of the handles stand on the contextual tabs: Crop first in Picture's *Größe*, the two turns the menu *Drehen* last in *Anordnen*, Reset Picture and Size under Change Picture in *Bild*, Select Table the menu *Auswählen* before the properties in *Tabelle*. An editor without the handles has none of them, and a menu without entries is left out | Word's places, as far as Ember's tabs have them. With WL11 the Word editor had a tab "More" again (E.11) |
| D-RB67 | Insert's *Symbole* has a middle layout, as *Links* has: the symbol gallery large and the rule a small button. The browser's test holds every group of Insert at 960 px on every platform again | under DejaVu Sans, the CI's Linux font, Insert needed 988 px, and the test had an exception for Linux (F-WL11-5). With the step it keeps every group from 931 px there and from 864 px under Segoe UI |
| D-RB68 | The browser harness takes its port from `EMBER_HARNESS_PORT`, 4188 without it: the server, both Playwright configurations and the LibreOffice tool | so that a second checkout's suites can run beside this one's; asked for by the coordinator |

**Findings:**

| Id | Finding | What became of it |
| --- | --- | --- |
| F-RB25 | In the browser any scroll outside a popup closed every popup, a scroll of the document's surface or of the strip too | fixed in `RibbonPopups`: a scroll closes a popup only where what scrolled holds the control that opened it, and the deeper ones with it; a scroll of the window closes all. Found by Firefox |
| F-RB26 | Firefox driven over WebDriver BiDi scrolls an `overflow: hidden` root to centre what is clicked, and the late scroll event closed the popup under test | the look guard's test page has `overflow: clip` |
| F-RB27 | Headless browsers draw no scroll bars, so the look guard's case does not arise there | its test makes the bar's effect: a `ResizeObserver` narrows the root by the ribbon's height |
| F-RB28 | An RB3 test ("a click leaves the focus …") died once with "session closed" and once hung at `page.goto` under three Firefox workers; alone it passed every time | judged the driver under load; in the gate's full run it passed in all three engines (below) |
| F-RB29 | The strip stays scrolled after a contextual tab that was brought into sight has gone, on both platforms | left as it is |
| F-RB30 | A JavaFX window cannot be made exactly 959 px wide on this machine | the threshold's test uses 964 and 956 px |
| F-RB31 | The sbt server does not see an environment variable that is set for one call of its client | a trap of the tool, not the repository's: a run that needs a variable starts sbt with it, as the batch mode of F-RB35 does |
| F-RB32 | In a JavaFX fixture where nothing has clicked into the editor, the stage gives the line's first control the focus | the demos' editors take the focus themselves, and the pictures of the mail tab show the caret in the message |
| F-RB33 | Firefox over BiDi also scrolls a page sideways to centre what is clicked, where the page is wider than the window (the harness's page with its ruler, 819 px); the popup under test closed | the line's tests clip the root's overflow sideways |
| F-RB34 | The JavaFX suites of one module run in parallel in one JVM; two shown windows took each other's focus, and a popup closes when its window loses it | the module's fixtures show one window at a time (`FxRibbonFixture`) |
| F-RB35 | From 05:16 local time on 2026-12-18 sbt's thin client could not connect to its server on this machine, nor a new server bind its socket, while the JDK's own Unix domain socket bound in the same folder | the machine's, not the repository's: the rest of the build ran sbt in batch mode without a server (`-Dsbt.server.autostart=false`) |
| F-RB36 | Touch density's own sizes (8.4: the strip 44 px, the line 52, controls 40, drawings 22, the classic panel 152) are not drawn: at touch density both platforms draw a mouse's measures. `Auto` gives a coarse pointer the line, as planned | left for a later phase, with a touch screen at hand. The browser can take them from its stylesheet, since it measures what it draws; JavaFX sizes its nodes in code. The phone's sizes are RB6's |
| F-RB37 | Before the editor has had a selection, the line's style list and size field are empty | the demos' mail composer puts the caret into the message when it is mounted; left as it is |
| F-RB38 | In a ribbon of one tab an item that no control places still makes a tab "More", and with it a strip, where 8.3 lets it join the one tab | the mail definition hides what it does not place, and RB2's golden list has nothing on "More"; left as it is |
| F-RB39 | In the gate's full run one Firefox test of WL5.5 (`document-editor-pages.spec.mjs`, "starts with pages, switches to the continuous surface and back, the selection kept") found the browser's selection empty right after setting it. It tests the editor under the toolbar, which RB4 did not change | in the gate's clone afterwards it passed 5 of 5 alone and 33 of 33 with its file; judged timing under the full run's load. For the Word-level track |

**Gate.** In a clean clone at `1dccd50`, the branch's tip before this draft, with an empty sbt cache of its own and sbt in
batch mode (F-RB35); every load step under the lock:

| Step | Result |
| --- | --- |
| `compile`, `Test/compile`, `ember-fx-spike/compile`, `scalafmtCheckAll` | no error |
| `test`, every module on both rows, the JavaFX suites among them | 448 suites, 5,487 tests (2,715 on Scala.js, 2,772 on the JVM), no failure; one is cancelled as before |
| against RB5's gate at `fceb120` | no suite gone and none with fewer tests; 10 new and 6 larger. RB4's: `RibbonLineSpec` (18 on each row), `FxRibbonLineSpec` (20), `FxDemoSpec` 5 to 6 (the mail tab). The rest are WL11's: `DocumentPictureSpec`, `HandleEditsSpec` and `PictureFrameSpec` on each row, `FxHandlesSpec`, more tests in `DocxPictureSpec`, `OdtRoundTripSpec` and `FxFloatSpec` |
| the ribbon's suites | on each row `RibbonLineSpec` 18, `RibbonModelSpec` 6, `RibbonItemsSpec` 26, `WordRibbonSpec` 12; `FxEditorRibbonSpec` 24, `FxRibbonLineSpec` 20, `FxRibbonContextSpec` 3, `FxRibbonDialogSpec` 5, `FxDemoSpec` 6 |
| the full link, `editorMetadata`, `publishLocal`; the DOCX corpus and the schema check | no error; 1,647 of 1,647 files equal after the round trip; the schema check as at RB5's gate |
| the tools' tests, the boundaries of 115 resolved projects, 11 corpus cases, the server import | pass |
| the browser suite in Chromium (505), Firefox (491, the installed one) and WebKit (491) | 1,487 tests: 1,484 passed, 2 expected failures as before, and one unexpected failure in Firefox, a test of WL5.5 under the toolbar (F-RB39); none flaky or skipped. `ribbon.spec.mjs` 86 (30, 28, 28) and `ribbon-line.spec.mjs` 63 (21 in each) all passed. The summary of the evidence refuses a run with an unexpected failure and was not written |
| the CI's benchmarks | pass |
| the Pages build and its tests; the demo's tests | 24 pass; 21 pass, `mail.spec.mjs` among them |
| TASTy-MiMa 1.4.1 against 3.0.0, 3.1.0, 3.2.0, 3.3.0 and 3.4.0 | 437 comparisons; nothing in a module of the ribbon nor anywhere else of RB4. Every problem is one of `ember-docx`'s `private[docx]` classes: against 3.3.0 and 3.4.0 the three of `PictureRead` that WL11's gate recorded (WORD-LEVEL-PLAN.md, X.11), against 3.0.0 to 3.2.0 those and the known ones |
| the content profiles' bundles, bytes (gzip) | text 2,328,634 (327,256), markdown 2,950,440 (412,707), standard 3,349,225 (463,539): the bytes they had |

**What a ribbon costs**, the applications of E.5 and E.7 again and a mail composer under the mail ribbon, `fullLinkJS`,
bytes with gzip in brackets. `95e6eed` is `master` with WL11 and without RB4, measured in the same clone:

| Bundle | `fceb120`, RB5 | `95e6eed`, `master` | `1dccd50`, RB4 |
| --- | --- | --- | --- |
| a mail composer, the toolbar | 6,019,980 (820,584) | 6,054,525 (825,741) | 6,054,525 (825,741) |
| the same under the mail ribbon with `EmberIcons` | | 7,194,690 (1,005,309) | 7,298,303 (1,023,523) |
| a Word editor with pages and six additions, the toolbar | 8,543,811 (1,179,109) | 8,582,758 (1,184,517) | 8,582,758 (1,184,517) |
| the same with the ribbon's model and no renderer | 9,116,464 (1,263,472) | 9,155,427 (1,268,721) | 9,158,652 (1,269,126) |
| the same under the ribbon, without drawings | 9,656,545 (1,347,560) | 9,695,521 (1,353,141) | 9,796,225 (1,370,143) |
| the same under the ribbon with `EmberIcons` | 9,696,972 (1,361,316) | 9,735,948 (1,367,146) | 9,838,146 (1,384,353) |
| a Word editor with the nine additions of the demos, the toolbar | 8,669,367 (1,196,961) | 8,708,330 (1,202,397) | 8,708,330 (1,202,397) |
| the same under the ribbon with `EmberIcons` | 9,830,424 (1,380,289) | 9,869,401 (1,385,708) | 9,971,594 (1,403,702) |

RB4 costs an editor without a ribbon nothing: the mail composer and both Word editors under the toolbar have `master`'s
bytes, to the byte. The ribbon's model grows by 3.2 kB (0.4 kB compressed) and the renderer by 97 kB (17 kB): the line, the
ribbon's menu, the chips, the strip's buttons and the popups that fit; the four drawings add 1.5 kB. That is much more than
RB5's 14 kB, because the line draws every control a second time in its line form; 13.7 sets no budget. A mail composer pays
1,243,778 bytes (197,782 compressed) for its ribbon, renderer, model and drawings, about what a Word editor pays (1,255,388
and 199,836 against its toolbar). What grew from `fceb120` to `95e6eed` is WL11's.

### E.11 The second merge with `master`

WL11 was built on `master` while RB4 was built on `rb4`; `master` had taken in `ribbon` at `1500cf8` before. At `95e6eed`,
WL11 and a fix of two of the ribbon's tests for the CI's Linux, pushed and green in the CI, it was merged into `rb4`
(`e601586`) without a conflict. What it asked of the ribbon was done on the branch:

- WL11 added five commands of the handles to the toolbar: the crop, the two turns, the reset of a picture, Select Table.
  The ribbon placed none of them, so the Word editor had a tab "More" again. They have their places (D-RB66, 6.2, 6.3), and
  the demos' tests look for each in its group.
- Three of them wanted drawings the set did not have (F-WL11-4), and Restrict Editing had worn a stand-in since E.8
  (F-RB16). `crop`, `rotate_right`, `rotate_left` and `lock` are in `icons.json` now, from the same package and version as
  the others (`@material-symbols/svg-400` 0.51.0, path data the coordinator copied over); nothing was downloaded. The
  generator wrote the source, its check passes, and pictures of both demos show the four (`rb4-…`). 138 drawings, 1.4 kB
  more path data.
- Under DejaVu Sans, the font of the CI's Linux, Insert collapsed a group at 960 px, and `95e6eed` had excepted Linux from
  the test (F-WL11-5). Symbols has a middle step now (D-RB67): Insert keeps every group from 931 px under DejaVu Sans and
  from 864 px under Segoe UI, measured in Chromium, and the exception is gone.
- The harness's port can be named (D-RB68).

The full gate ran at the branch's tip (E.10). That tip, with this draft, is what `master` in the main tree is
fast-forwarded to, where `master` still stands at `95e6eed` with a clean tree. Nothing is pushed.

## Drafts

| Draft | Date | What |
| --- | --- | --- |
| 0.4 | 2026-12-18 | RB4 built and `master` merged into its branch: 6.2 to 6.4, 8.1 to 8.4, 10.6, 13.8, 14.5 and 18 as built, the icons 138, E.10 and E.11 with the gate, D-RB55 to D-RB68, F-RB25 to F-RB39, the hand tests of RB4 in E.6 |
| 0.3 | 2026-12-18 | RB5 built and the branch merged with `master`: 6.2, 6.3, 7.5 and 10.7 as built, E.7 to E.9 with the gates, D-RB38 to D-RB54, F-RB15 to F-RB24, the hand tests of RB5 in E.6, Q-RB5 (the viewport) open with the owner |
| 0.2 | 2026-12-17 | RB1 to RB3 built: appendix E with the gates, the answers to 19.1 and 19.2, D-RB21 to D-RB37 and F-RB2 to F-RB14; the widths of 7.5 measured on the build; the text corrected in 5, 9 to 11, 13, 14, 16 to 19, 22 and 23 |
| 0.1 | 2026-12-17 | the first version: concept, design canvas, measured mock-ups; nothing built |
