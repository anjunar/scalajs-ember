package ember.editor.fxcontrol

import com.anjunar.scalaee.ui.component.Runtime
import com.anjunar.scalaee.ui.dsl.DslLayer
import ember.editor.fx.FxTheme
import ember.editor.input.EditorMode
import javafx.scene.paint.Color
import org.scalatest.funsuite.AnyFunSuite

/** The Ember editor as a form control of Scala EE UI on JavaFX, with Markdown as its value. */
final class FxEditorSpec extends AnyFunSuite:

  test("a form on JavaFX edits Markdown through the toolbar and the keyboard, and submits it") {
    val f = new FxEditorFixture("Hello world")
    try
      assert(f.text == "Hello world")
      assert(f.fx(f.form.fields.keys.toVector) == Vector("body"))
      assert(f.fx(f.editor.dirtyProperty.get) == false)
      f.select("Hello")
      f.click("bold")
      assert(f.article.body.get.trim == "**Hello** world")
      assert(f.fx(f.editor.dirtyProperty.get) == true)
      f.click("heading-1")
      assert(f.article.body.get.trim == "# **Hello** world")
      f.caretAtEnd()
      f.typeText("!")
      assert(f.article.body.get.trim == "# **Hello** world!")
      // Submitting is the application's: the form validates and the model holds the Markdown.
      assert(f.fx(f.form.validate()) == true)
      assert(f.fx(f.editor.value.get) == f.article.body.get)
    finally f.dispose()
  }

  test("the toolbar is the browser control's, with short texts and the full labels") {
    val f = new FxEditorFixture("Text")
    try
      val buttons = f.fx(
        f.editor.toolbar.get.buttons.map((id, button) =>
          (id, button.getText, button.getAccessibleText)
        )
      )
      assert(buttons.map(_._1).take(4) == Vector("undo", "redo", "bold", "italic"))
      assert(buttons.find(_._1 == "bold").contains(("bold", "B", "Bold")))
      assert(buttons.find(_._1 == "heading-1").contains(("heading-1", "H1", "Heading 1")))
      assert(buttons.exists(_._1 == "link") && buttons.exists(_._1 == "image"))
      assert(!buttons.exists(_._1 == "upload-image"))
    finally f.dispose()
  }

  test("plug-ins choose the toolbar's commands") {
    val f = new FxEditorFixture("Text", { FxEditor.basePlugin(); FxEditor.linkPlugin() })
    try
      val ids = f.fx(f.editor.toolbar.get.buttons.map(_._1))
      assert(ids.contains("bold") && ids.contains("link"))
      assert(!ids.contains("heading-1") && !ids.contains("image") && !ids.contains("bullet-list"))
    finally f.dispose()
  }

  test("the link dialog makes the selection a link in the Markdown") {
    val f = new FxEditorFixture("Hello world")
    try
      f.select("world")
      f.click("link")
      val dialog = f.dialog
      assert(f.fx(dialog.fields.map(_.getAccessibleText)) == Vector("Address", "Title"))
      f.fx {
        dialog.fields(0).setText("https://example.com/")
        dialog.applyNow()
      }
      assert(f.fx(f.editor.dialogHostOption.get.isOpen) == false)
      assert(f.article.body.get.trim == "Hello [world](https://example.com/)")
    finally f.dispose()
  }

  test("the image dialog inserts an internal image and refuses an outside address") {
    val f = new FxEditorFixture("Hello world")
    try
      f.caretAtEnd()
      f.click("image")
      val dialog = f.dialog
      assert(f.fx(dialog.windowTitle) == "Insert image")
      assert(f.fx(dialog.fields.size) == 4)
      f.fx {
        dialog.fields(0).setText("https://external.test/cat.webp")
        dialog.applyNow()
      }
      assert(f.fx(f.editor.dialogHostOption.get.isOpen) == true)
      assert(f.fx(dialog.error) == "The image address is not allowed.")
      f.fx {
        dialog.fields(0).setText("/media/cat.webp")
        dialog.fields(1).setText("Cat")
        dialog.fields(3).setText("320")
        dialog.applyNow()
      }
      assert(f.fx(f.editor.dialogHostOption.get.isOpen) == false)
      assert(f.article.body.get.contains("![Cat](/media/cat.webp){width=320}"))
    finally f.dispose()
  }

  test("the model's value reaches the editor without making it dirty") {
    val f = new FxEditorFixture("Hello world")
    try
      f.fx(f.article.body.set("Other *text*"))
      assert(f.text == "Other text")
      assert(f.fx(f.editor.dirtyProperty.get) == false)
      assert(f.fx(f.editor.value.get) == "Other *text*")
    finally f.dispose()
  }

  test("Markdown the visual editor cannot show is shown as its source, with the reason") {
    val f = new FxEditorFixture("<div>Text</div>")
    try
      assert(f.fx(f.editor.editorView).isEmpty)
      assert(f.fx(f.editor.sourceView.map(_.getText)).contains("<div>Text</div>"))
      assert(f.fx(f.editor.statusText).contains("HTML and additional text marks"))
      // Edits in the source reach the model.
      f.fx(f.editor.sourceView.get.setText("Plain"))
      assert(f.article.body.get == "Plain")
      // And the visual editor takes it back.
      f.fx(f.editor.markdownModeProperty.set(false))
      assert(f.fx(f.editor.sourceView).isEmpty)
      assert(f.text == "Plain")
    finally f.dispose()
  }

  test("an image outside the policy fails the form's validation") {
    val f = new FxEditorFixture("Text")
    try
      f.fx(f.editor.markdownModeProperty.set(true))
      f.fx(f.editor.sourceView.get.setText("![x](https://external.test/a.png)"))
      assert(f.fx(f.form.validate()) == false)
      assert(f.fx(f.editor.messages.get).nonEmpty)
      assert(f.fx(f.editor.statusText).contains("Images require an internal URL"))
    finally f.dispose()
  }

  test(
    "read-only hides the toolbar, closes the dialog and keeps the document; editable brings them back"
  ) {
    val f = new FxEditorFixture("Hello world")
    try
      f.select("Hello")
      f.click("link")
      assert(f.fx(f.editor.dialogHostOption.get.isOpen) == true)
      f.fx(f.form.editableProperty.set(false))
      assert(f.fx(f.editor.dialogHostOption.get.isOpen) == false)
      assert(f.fx(f.editor.toolbar.get.node.isVisible) == false)
      assert(f.fx(f.editor.editorView.get.input.mode) == EditorMode.ReadOnly)
      assert(f.text == "Hello world")
      f.fx(f.form.editableProperty.set(true))
      assert(f.fx(f.editor.toolbar.get.node.isVisible) == true)
      assert(f.fx(f.editor.editorView.get.input.mode) == EditorMode.Editable)
    finally f.dispose()
  }

  private val night = FxTheme.default.copy(
    textColor = Color.web("#eeeeee"),
    mutedColor = Color.web("#999999"),
    background = Color.web("#101010"),
    caretColor = Color.web("#eeeeee")
  )

  test("another theme is shown while one writes, and the value, the history and the focus stay") {
    val f = new FxEditorFixture("Hello world")
    try
      f.caretAtEnd()
      f.typeText("!")
      val session   = f.session
      val selection = f.fx(session.selection)
      val before    = f.fx(f.editor.editorView.get)
      f.fx(f.editor.theme = night)
      f.settle()
      assert(f.fx(f.editor.theme) == night)
      assert(f.fx(f.editor.editorView.get) ne before)
      assert(f.session eq session)
      assert(f.fx(session.selection) == selection)
      assert(f.fx(f.editor.editorView.get.view.content.isFocused) == true)
      assert(f.fx(f.texts.map(_.getFill)) == Vector(night.textColor))
      assert(f.article.body.get.trim == "Hello world!")
      // The toolbar is above the view, and it and the keyboard still reach the session.
      assert(
        f.fx(
          f.editor.toolbar.get.node.getParent.getChildrenUnmodifiable.indexOf(
            f.editor.toolbar.get.node
          )
        ) == 0
      )
      f.typeText("?")
      assert(f.article.body.get.trim == "Hello world!?")
      f.click("undo")
      assert(f.article.body.get.trim == "Hello world")
    finally f.dispose()
  }

  test("a theme set before mounting, and with the source shown, is there once the view is") {
    val f = new FxEditorFixture("Text", FxEditor.theme = night)
    try
      assert(f.fx(f.texts.map(_.getFill)) == Vector(night.textColor))
      f.fx(f.editor.markdownModeProperty.set(true))
      f.fx(f.editor.theme = FxTheme.default)
      assert(f.fx(f.editor.sourceView).isDefined)
      f.fx(f.editor.markdownModeProperty.set(false))
      assert(f.fx(f.texts.map(_.getFill)) == Vector(FxTheme.default.textColor))
    finally f.dispose()
  }

  test("an application's rule for labels does not colour the document's") {
    val f = new FxEditorFixture("- one\n\n```scala\nval x = 1\n```\n")
    try
      f.fx(
        f.stage.getScene.getStylesheets.add(
          "data:text/css," + ".label { -fx-text-fill: red; }".replace(" ", "%20")
        )
      )
      f.settle()
      def labels = f.fx(f.labels.map(label => label.getText -> label.getTextFill).toMap)
      assert(
        labels("•") == FxTheme.default.textColor && labels("scala") == FxTheme.default.mutedColor
      )
      f.fx(f.editor.theme = night)
      f.settle()
      assert(labels("•") == night.textColor && labels("scala") == night.mutedColor)
    finally f.dispose()
  }

  test("unmounting leaves the form and disposes the session") {
    val f = new FxEditorFixture("Hello world")
    try
      val session = f.session
      f.fx(Runtime.unmount(f.editor))
      assert(session.isDisposed)
      assert(f.fx(f.form.fields).isEmpty)
      f.fx(f.article.body.set("After"))
      assert(f.fx(f.editor.value.get) == "Hello world")
    finally f.dispose()
  }

  test("outside a form it needs standalone") {
    val f = new FxEditorFixture("Text")
    try
      var alone: FxEditor = null
      f.fx(DslLayer.renderInto(f.box) { alone = FxEditor.editor("notes", standalone = true) {} })
      f.fx(alone.value.set("*Alone*"))
      assert(
        f.fx(
          alone.editorSession.map(
            _.document.inDocumentOrder
              .collect { case t: ember.editor.core.TextNode => t.text }
              .mkString
          )
        ).contains("Alone")
      )
      assert(f.fx(f.form.fields.keys.toVector) == Vector("body"))
      val failure =
        intercept[Throwable](f.fx(DslLayer.renderInto(f.box)(FxEditor.editor("stray") {})))
      assert(
        Iterator
          .iterate(failure)(_.getCause)
          .takeWhile(_ != null)
          .exists(_.getMessage.contains("requires an FxForm"))
      )
    finally f.dispose()
  }
