# ember-fx-demo

The JavaFX demo of Ember, in two tabs: the Word editor with pages
([`ember-fx-document-control`](../ember-fx-document-control/README.md)), and a form of Scala EE UI with the editor for an
article's Markdown body ([`ember-fx-control`](../ember-fx-control/README.md)) and what an application does around it.
**Not published**: an application, not a library.

It uses the local Ember modules and Scala EE UI 1.1.0 from Maven Central, and brings OpenJFX's native jars of the
platform it runs on.

## Running it

Prerequisites: a JDK 23 or later (OpenJFX 25 needs it) and sbt. From the repository root:

```powershell
sbt ember-fx-demo/run
```

A window opens on the tab **Word-Dokument**: the Word editor in German over a short sample document on A4 pages, the
same document as on the browser demo's Word page. It shows styles and character formatting, numbered headings and a
multilevel list, a table with a table style and a merged row, Find and Replace (Ctrl+F, Ctrl+H, F3), spelling, the
ruler, the status bar with the switch to the flow view and the zoom, and the Layout group with Page Setup; a header
and a footer with "Seite X von Y", a table of contents, a footnote and fields, a comment and tracked changes, and a
section with line numbers, a floating picture and a text box (the hyphenation it asks for only the browser draws). JavaFX shows no SVG, so the picture is a PNG
the demo draws into a temporary file at start (`WordView.picture`), its profile accepting `file:` sources. The demo
ships no dictionary, so its spell check knows only the sample's two typos; an application hands the Hunspell checker
of [`ember-fx-spelling`](../ember-fx-spelling/README.md) instead.

The tab **Markdown-Formular** holds the editor over a sample article (headings, marks, a link, lists, a quote, a code
block, a table) and, under it:

| Control | What it does |
| --- | --- |
| Submit | Validates the form; if it is valid, the model's Markdown appears under "Submitted Markdown" |
| Read-only | The form's editable state: the toolbar goes, the document stays |
| Markdown source | The editor's source view: the Markdown in a text area, edited there |
| Load sample, Clear | Set the model's body from outside; the editor follows |

The body must not be blank (`@NotBlank`): submitting an empty body shows the message instead.

`sbt "ember-fx-demo/run <file.png>"` writes a picture of the window two seconds after it is shown, and closes: a check
that the demo starts, without a person at the screen.

## Hand test

The list is in the plan, appendix J.4 ([docs/JAVAFX-PLAN.md](../docs/JAVAFX-PLAN.md)).

## Code

| File | Content |
| --- | --- |
| `DemoWindow.scala` | The window's two tabs, each view built when its tab is first shown |
| `WordView.scala` | The Word editor with pages over `WordSample`, in German, with the typo checker |
| `DemoView.scala` | `Article` (the `@reflect` model) and `DemoView`: the form, the editor with every plug-in, the buttons |
| `FxDemo.scala` | `main`: the JavaFX toolkit, the window, the picture |
| `../ember-demo/shared/scala-3/.../WordSample.scala` | The Word sample document, compiled into both demos |
| `FxDemoSpec.scala` | The views in a window on the FX thread: the Word sample on pages, kept through the flow view; the form's sample shown, submitted, an empty body refused, the modes switch |
