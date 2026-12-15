# ember-fx-demo

The JavaFX demo of Ember: a form of Scala EE UI with the editor for an article's Markdown body
([`ember-fx-control`](../ember-fx-control/README.md)), and what an application does around it. **Not published**:
an application, not a library.

It uses the local Ember modules and Scala EE UI 1.1.0 from Maven Central, and brings OpenJFX's native jars of the
platform it runs on.

## Running it

Prerequisites: a JDK 23 or later (OpenJFX 25 needs it) and sbt. From the repository root:

```powershell
sbt ember-fx-demo/run
```

A window opens with the editor over a sample article (headings, marks, a link, lists, a quote, a code block, a
table) and, under it:

| Control | What it does |
| --- | --- |
| Submit | Validates the form; if it is valid, the model's Markdown appears under "Submitted Markdown" |
| Read-only | The form's editable state: the toolbar goes, the document stays |
| Markdown source | The editor's source view: the Markdown in a text area, edited there |
| Load sample, Clear | Set the model's body from outside; the editor follows |

The body must not be blank (`@NotBlank`): submitting an empty body shows the message instead.

`sbt "ember-fx-demo/run <file.png>"` writes a picture of the window once it is shown, and closes: a check that the
demo starts, without a person at the screen.

## Hand test

The list is in the plan, appendix J.4 ([docs/JAVAFX-PLAN.md](../docs/JAVAFX-PLAN.md)).

## Code

| File | Content |
| --- | --- |
| `DemoView.scala` | `Article` (the `@reflect` model) and `DemoView`: the form, the editor with every plug-in, the buttons |
| `FxDemo.scala` | `main`: the JavaFX toolkit, the window, the picture |
| `FxDemoSpec.scala` | The view in a window on the FX thread: the sample is shown, submitted, an empty body refused, the modes switch |
