# scala-ee-ui-ember-control

The Ember editor as a form control of [Scala EE UI](https://github.com/anjunar/scala-ee-ui), with Markdown as its
value.

| | |
| --- | --- |
| sbt ID | `ember-control` |
| Artifact | `com.anjunar:scala-ee-ui-ember-control` |
| Scala package | `ember.editor.control` |
| Production dependencies | `scala-ee-ui-ember-control-core`, `scala-ee-ui-ember-browser-support`, `scala-ee-ui-ember-standard`, `scala-ee-ui-ember-toolbar`, `scala-ee-ui-ember-forms`, `scala-ee-ui-ember-table`, `scala-ee-ui-ember-code-highlighting`, `com.anjunar:scala-ee-ui-browser-forms`, `com.anjunar:scala-ee-ui-browser-viewport` |

## Overview

This is `scalajs-ui` 1.1.7's editor (`scalajs-ui-editor`, package `ui.editor`), which moved into Ember in 2.0. Its
DSL stays; its package is `ember.editor.control`. Markdown is the public value in every environment: on the server
the read-only editor renders Markdown's HTML and the editable one a textarea; in the browser both are enhanced to the
Ember surface after compose. The editor is a `FieldControl[String]` of Scala EE UI's forms, so it binds to a model's
`String` property like any other field.

From 2.1 the Markdown dialect, the messages and the media references are in
[`ember-control-core`](../ember-control-core/README.md), same package, together with the session, toolbar and
dialogs this control and the JavaFX one ([`ember-fx-control`](../ember-fx-control/README.md)) are built from, so
the two cannot drift apart.

It is the topmost library module: it may import every module below it and the framework's forms and viewport, and
nothing below it knows it exists.

## Installation

```scala
libraryDependencies += "com.anjunar" %% "scala-ee-ui-ember-control" % "3.0.0"
```

A form over a model binds through the model's description, so an application with typed forms also enables
`sbt-scala-ee-reflection` and marks its models.

## Usage

```scala
import com.anjunar.scalaee.ui.component.AbstractComponent
import com.anjunar.scalaee.ui.component.AbstractComponent.*
import com.anjunar.scalaee.property.Property
import ember.editor.control.Editor.*
import ember.editor.control.MediaUrlPolicy
import ember.editor.control.plugins.{basePlugin, headingPlugin}

def render()(using AbstractComponent): Unit = {
  val state = Property("")
  editor("article", standalone = true) {
    mediaUrlPolicy = MediaUrlPolicy.internal
    basePlugin()
    headingPlugin()
    own(valueProperty.observe(state.set))
  }
}
```

The plug-ins (`basePlugin`, `headingPlugin`, `listPlugin`, `linkPlugin`, `imagePlugin`, `codePlugin`, `tablePlugin`,
`horizontalRulePlugin`) decide which node types and toolbar commands the editor offers.

## Moving from `scalajs-ui-editor`

Scala EE UI's Scalafix rules (`"com.anjunar" %% "scala-ee-ui-rules"`, rule `ScalaEeUi`) rewrite the `ui.editor`
imports to this package together with the rest of a `scalajs-ui` 1.1 application.

## Tests

`sbt --server "ember-control/test"` runs the suites on Node.js with Scala EE UI's test kit. The browser
suites (`editor-control*.spec.mjs`) run in [`ember-integration`](../ember-integration/README.md).
