# scala-ee-ui-ember-fx-control

The Ember editor as a form control of [Scala EE UI](https://github.com/anjunar/scala-ee-ui) on JavaFX, with
Markdown as its value: the counterpart of [`ember-control`](../ember-control/README.md), with the same dialect,
commands and messages.

| | |
| --- | --- |
| sbt ID | `ember-fx-control` |
| Artifact | `com.anjunar:scala-ee-ui-ember-fx-control` |
| Platforms | JVM (`_3`), JavaFX 25 |
| Scala package | `ember.editor.fxcontrol` |
| Production dependencies | `scala-ee-ui-ember-fx`, `-fx-standard`, `-fx-input`, `-fx-toolbar`, `-control-core`, `-input-support`, `-standard-formats` (JVM rows), `com.anjunar:scala-ee-ui-forms`, `com.anjunar:scala-ee-ui-javafx-controls` |

This is part of phase FX5 of [the JavaFX plan](../docs/JAVAFX-PLAN.md).

## Overview

| Type | Role |
| --- | --- |
| `FxEditor`, `FxEditor.editor(name, standalone)` | The control: a `FieldControl[String]`, a toolbar over the editable document view and a status line |
| `FxForm`, `FxForm.fxForm(model)`, `FxForm.FormContext` | A form of `scala-ee-ui-forms` on JavaFX, for the editor to register with |

The value is the Markdown `ember-control` reads and writes: CommonMark with tables, `{width=N}` on images, internal
image addresses (`/media/…`) under the default `MediaUrlPolicy`. Inside an `FxForm` the editor binds to the model's
`String` property of its name, as any field does; an edit writes Markdown and marks the field dirty, a value from
the model is shown without either. The form's checks are the browser control's: an image outside the policy is a
message of the field.

The toolbar has the browser control's commands, chosen by the same plug-ins (`basePlugin`, `headingPlugin`,
`listPlugin`, `linkPlugin`, `imagePlugin`, `codePlugin`, `tablePlugin`, `horizontalRulePlugin`; none means all but
the table), and their translated labels as tooltips; the buttons show short texts. Link and image open JavaFX
dialogs ([`ember-fx-toolbar`](../ember-fx-toolbar/README.md)). Read-only (`editable = false`, or the form's) hides
the toolbar and keeps the document, read-only. Markdown the visual editor cannot show (raw HTML, text marks it does
not have) is shown as its source in a text area, with the reason; `markdownMode = true` does so on purpose.

`theme` is the fonts and colours the document is shown in (3.5), `FxTheme.default` to begin with: set before the control
is mounted or at any time after, with the value, the selection, the history and the focus kept. An application that
follows a light and a dark theme gives it `FxTheme.default.copy(textColor = …, background = …)`; the toolbar, the status
line and the Markdown source are the application's CSS.

`FxForm` is the smallest JavaFX form: Scala EE UI 1.1 has the forms' model on the JVM but no form component on
JavaFX (XR-FX4 of the plan). It validates live against the model's constraints; `validate()` shows every control's
messages and answers whether the model is valid. Submitting is the application's: the model holds the values.

## Example

```scala
import com.anjunar.scalaee.property.Property
import com.anjunar.scalaee.reflection.annotation.reflect
import com.anjunar.scalaee.ui.dsl.DslLayer
import com.anjunar.scalaee.ui.javafx.component.FxRuntime
import com.anjunar.scalaee.ui.javafx.layout.VBox
import ember.editor.fxcontrol.FxEditor.*
import ember.editor.fxcontrol.FxForm.fxForm

@reflect
final class Article(var body: Property[String] = Property(""))

final class ArticleView(article: Article) extends VBox {
  override def compose(): Unit = DslLayer.render(this) {
    fxForm(article) {
      editor("body") {
        basePlugin(); headingPlugin(); listPlugin(); linkPlugin(); imagePlugin()
      }
    }
  }
}

// on the JavaFX application thread
FxRuntime.mountRootStage(stage, "Article")(new ArticleView(article))
```

A form over a model binds through the model's description: mark the model `@reflect` and enable Reflection's sbt
plug-in (`sbt-scala-ee-reflection`), as for Scala EE UI's forms in the browser.

## Installation

Available from 2.1.0:

```scala
libraryDependencies += "com.anjunar" %% "scala-ee-ui-ember-fx-control" % "3.0.0"
```

## Limits

No media upload yet (the browser control's upload button needs a picker and a transport): the image dialog takes an
address. No menu or floating toolbar layout, no icons, no mode links; no placeholder.

## Tests

`FxEditorSpec` (14), on the JavaFX application thread in a shown window: a form edits Markdown through the toolbar
and the keyboard and submits it; the toolbar's commands and labels; plug-ins; the link and image dialogs; a value
from the model; the source view and its fallback; validation; read-only; another
theme; unmount; standalone. Cancelled where there
is no display.

## Related modules

- [`ember-control`](../ember-control/README.md) — the control in the browser.
- [`ember-control-core`](../ember-control-core/README.md) — what both controls share.
- [`ember-fx-input`](../ember-fx-input/README.md), [`ember-fx-toolbar`](../ember-fx-toolbar/README.md) — the
  editing and the toolbar underneath.
