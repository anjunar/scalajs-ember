package ember.editor.fxcontrol

import com.anjunar.scalaee.property.{Property, ReadOnlyProperty, Subscription as PropertySubscription}
import com.anjunar.scalaee.reflection.TypeToken
import com.anjunar.scalaee.ui.component.{AbstractComponent, Runtime}
import com.anjunar.scalaee.ui.dsl.DslLayer
import com.anjunar.scalaee.ui.forms.{Check, Editable, FieldControl}
import com.anjunar.scalaee.ui.javafx.control.text.{Label, TextArea}
import com.anjunar.scalaee.ui.javafx.layout.VBox
import ember.editor.input.{EditorMode, TabPolicy}
import ember.editor.clipboard.ClipboardCodec
import ember.editor.control.*
import ember.editor.core.*
import ember.editor.fx.{FxTheme, FxViewOptions}
import ember.editor.fxinput.{FxCompositionGate, FxEditableComponent, FxInputOptions}
import ember.editor.fxstandard.FxStandardViews
import ember.editor.fxtoolbar.{FxDialogHost, FxDialogTexts, FxEditorToolbar}
import ember.editor.inputsupport.{StandardInput, TableInput}
import ember.editor.link.LinkUrlPolicy
import ember.editor.standard.{StandardHtmlImport, StandardJsonSupport, TableFormats}
import ember.editor.toolbar.{EditorDialogService, ToolbarGroup}
import javafx.application.Platform
import javafx.scene.control as jfxc
import javafx.scene.layout.Priority

import scala.collection.mutable
import scala.util.control.NonFatal

/** The Ember editor as a form control of Scala EE UI on JavaFX, with Markdown as its value: the
  * counterpart of `ember-control`'s `Editor`.
  *
  * Its value is the same Markdown dialect the browser's control reads and writes (CommonMark with
  * tables and `{width=N}` on images, internal image addresses only), its commands and their labels
  * are the browser's, and it binds to a model's `String` property like any other field of a form.
  * Inside an [[FxForm]] it registers with the form; `standalone = true` keeps it out of any.
  *
  * It shows a toolbar ([[FxEditorToolbar]], with the link and image dialogs) over the editable
  * document view ([[FxEditableComponent]]), and under it a status line with the control's messages
  * and a failed command's reason. Read-only, the toolbar is hidden and the document view stays: it
  * is read-only, not replaced. Markdown the visual editor cannot read (raw HTML, extra text marks)
  * is shown as its source in a text area instead, as in the browser.
  *
  * {{{
  * fxForm(article) {
  *   editor("body") {
  *     basePlugin(); headingPlugin(); listPlugin(); linkPlugin(); imagePlugin()
  *   }
  * }
  * }}}
  *
  * On the JavaFX application thread only.
  */
final class FxEditor private[fxcontrol] (
    val name: String,
    val standalone: Boolean,
    configure: FxEditor ?=> Unit
) extends VBox,
      FieldControl[String] {

  val value: Property[String] = Property("")

  def valueToken: Option[TypeToken[String]] = Some(FxEditor.stringToken)

  /** Which image addresses the Markdown may hold; internal addresses (`/media/…`) by default. */
  var mediaUrlPolicy: MediaUrlPolicy = MediaUrlPolicy.internal

  /** Shows the Markdown source in a text area instead of the visual editor. */
  val markdownModeProperty: Property[Boolean] = Property(false)

  /** What the status line shows besides the messages: a failed command's or dialog's reason, or why
    * the visual editor could not show the value. Empty while there is nothing.
    */
  val statusProperty: Property[String] = Property("")

  private val plugins                              = mutable.LinkedHashSet.empty[String]
  private lazy val labels                          = EditorText(this)
  private var editing: ControlEditing              = null
  private var gate: FxCompositionGate              = null
  private var session: EditorSession               = null
  private var editorComponent: FxEditableComponent = null
  private var clipboard: ClipboardCodec            = null
  private var themeInUse: FxTheme                  = FxTheme.default
  private var themeWaits                           = false
  private var toolbarComponent: FxEditorToolbar    = null
  private var sourceArea: TextArea                 = null
  private var statusLabel: jfxc.Label              = null
  private var surface: VBox                        = null
  private var dialogService: EditorDialogService   = null
  private var dialogHost: FxDialogHost             = null
  private var dialogs: ControlDialogs              = null
  private var commits: Subscription                = null
  private var applying                             = false
  private var lastMarkdown                         = ""
  private var closed                               = false

  /** The fonts and colours the document is shown in: `FxTheme.default`, unless an application sets
    * its own.
    */
  def theme: FxTheme = themeInUse

  /** Shows the document in other fonts and colours, for an application that follows a light and a
    * dark theme, before the control is mounted or at any time after. The value does not change, and
    * the session stays, with its selection and its history, and so do the focus and the place the
    * view is scrolled to; the editable view is made again over it. While an input method composes
    * the theme waits until it is done. The toolbar, the status line and the Markdown source are the
    * application's CSS.
    */
  def theme_=(value: FxTheme): Unit =
    if (value != themeInUse) {
      themeInUse = value
      if (editorComponent != null)
        if (editorComponent.input.composing.isEmpty) showTheme() else themeWaits = true
    }

  /** The editable document view, while the visual editor is shown. */
  def editorView: Option[FxEditableComponent] = Option(editorComponent)

  /** The toolbar, while the visual editor is shown. */
  def toolbar: Option[FxEditorToolbar] = Option(toolbarComponent)

  /** The editor's session, while the visual editor is shown. */
  def editorSession: Option[EditorSession] = Option(session)

  /** The link and image dialogs' host, while the visual editor is shown. */
  def dialogHostOption: Option[FxDialogHost] = Option(dialogHost)

  /** The text area of the Markdown source, while it is shown. */
  def sourceView: Option[jfxc.TextArea] = Option(sourceArea).map(_.node)

  /** The status line's text. */
  def statusText: String = if statusLabel == null then "" else statusLabel.getText

  private[fxcontrol] def registerPlugin(plugin: String): Unit = plugins += plugin

  override def compose(): Unit = {
    configure(using this)
    DslLayer.render(this) {
      node.getStyleClass.add("ember-fx-editor")
      node.setSpacing(4.0)
      // Form registration can replace the value with the model's before the editor reads it.
      observeChecks()
      registerWithForm()
      value.set(MarkdownImages.discardEmbedded(value.get))
      checks.add(Check[String](EditorMessages.invalidImages) { markdown =>
        MarkdownImages.validationError(markdown, mediaUrlPolicy).isDefined
      })
      // The toolbar and the editor, or the Markdown source; the status line under them.
      surface = VBox.vbox()
      javafx.scene.layout.VBox.setVgrow(surface.node, Priority.ALWAYS)
      statusLabel = Label.label("")().node
      statusLabel.getStyleClass.add("ember-fx-editor-status")
      statusLabel.setWrapText(true)
    }
    own(messages.observe(_ => showStatus()))
    own(statusProperty.observe(_ => showStatus()))
    own(value.onChange((_, markdown) => syncExternalValue(markdown)))
    own(editableProperty.observe(editable => updateEditable(editable)))
    own(PropertySubscription.onClose(destroyEditor()))
    showStatus()
  }

  // The view mounts once the control is: its children go into the mounted surface.
  override def afterCompose(): Unit =
    own(markdownModeProperty.observe(source => showView(source)))

  private def registerWithForm(): Unit =
    if (!standalone) {
      val controller = FxForm.FormContext
        .inject(using this)
        .getOrElse(throw new IllegalStateException(s"Editor '$name' requires an FxForm context."))
      controller.register(this)
      own(PropertySubscription.onClose(controller.unregister(this)))
    }

  private def showStatus(): Unit = if (statusLabel != null) {
    val text = (messages.get ++ Option(statusProperty.get).filter(_.nonEmpty)).mkString("\n")
    statusLabel.setText(text)
    statusLabel.setVisible(text.nonEmpty)
    statusLabel.setManaged(text.nonEmpty)
  }

  /** The visual editor, or the Markdown source when `source` is set or the value cannot be shown.
    */
  private def showView(source: Boolean): Unit =
    if (!closed) {
      destroyEditor()
      destroySource()
      if (source) mountSource()
      else
        try mountEditor()
        catch {
          case NonFatal(error) =>
            destroyEditor()
            statusProperty.set(
              labels.now(
                EditorMessages.markdownFallback(
                  Option(error.getMessage)
                    .filter(_.nonEmpty)
                    .getOrElse(labels.now(EditorMessages.unavailable))
                )
              )
            )
            markdownModeProperty.set(true)
        }
    }

  private def mountSource(): Unit =
    DslLayer.renderInto(surface) {
      sourceArea = TextArea.textArea(value) {
        summon[TextArea].node.setWrapText(true)
        summon[TextArea].node.setEditable(editableProperty.get)
        summon[TextArea].node.setAccessibleText(name)
      }
    }
    grow()

  private def destroySource(): Unit =
    if (sourceArea != null) {
      Runtime.unmount(sourceArea)
      sourceArea = null
    }

  private def mountEditor(): Unit = {
    editing = new ControlEditing(name, mediaUrlPolicy, labels)
    gate = new FxCompositionGate()
    val config = editing.resolved.sessionConfig()
    session = EditorSession
      .create(
        editing.decode(value.get),
        editing.resolved,
        config.copy(preCommitRules = config.preCommitRules :+ gate.rule)
      )
      .fold(
        errors => throw new IllegalArgumentException(errors.map(_.render).mkString("; ")),
        identity
      )
    lastMarkdown = value.get
    clipboard = new ClipboardCodec(
      "ui.editor.markdown",
      editing.resolved.schema,
      StandardJsonSupport.everything(media = editing.mediaPolicy) ++ TableFormats.json,
      TableFormats.everything,
      StandardHtmlImport
        .everything(LinkUrlPolicy.default, editing.mediaPolicy)
        .withRules(TableFormats.htmlImport*)
    )
    dialogService = new EditorDialogService(
      session,
      editing.generator,
      () => available,
      mediaPolicy = editing.mediaPolicy
    )
    dialogs = new ControlDialogs(
      dialogService,
      editing.generator,
      mediaUrlPolicy,
      editing.mediaPolicy,
      labels
    )
    dialogHost = new FxDialogHost(
      dialogService,
      this,
      () => focusEditor(),
      FxDialogTexts(labels.now(EditorMessages.apply), labels.now(EditorMessages.cancel))
    )
    val model = new ControlToolbar(
      session,
      editing.history,
      if (plugins.isEmpty) ControlToolbar.defaultPlugins else plugins.toSet,
      labels,
      () => available
    )
    val groups = model
      .groups(() => openForm(dialogs.link), () => openForm(dialogs.image))
      .map(_.mapActions(a => a.copy(shortLabel = FxEditor.shortLabels.get(a.id))))
    DslLayer.renderInto(surface) {
      toolbarComponent = FxEditorToolbar.editorToolbar(
        session,
        groups,
        labels.now(EditorMessages.toolbar),
        () => focusEditor(),
        error => statusProperty.set(error.message)
      )()
    }
    mountView()
    commits = session.onCommit { commit =>
      if (!commit.changes.isEmpty) statusProperty.set("")
      if (!applying && !commit.changes.isEmpty)
        editing.codec
          .encode(session.document)
          .fold(
            error => statusProperty.set(error.message),
            markdown =>
              if (markdown != lastMarkdown) {
                lastMarkdown = markdown
                publishMarkdown(markdown)
              }
          )
      // Not inside the commit: the view that is to go still hears of it.
      if (themeWaits) Platform.runLater(() => if (!closed && themeWaits) showTheme())
    }
    updateEditable(editableProperty.get)
  }

  // The editable view over the session, in the theme in use.
  private def mountView(): Unit = {
    themeWaits = false
    DslLayer.renderInto(surface) {
      editorComponent = FxEditableComponent.editor(
        session,
        FxStandardViews.support,
        themeInUse,
        FxViewOptions(),
        FxInputOptions(
          keys = StandardInput.everythingKeys ++ TableInput.keys,
          tabPolicy = TabPolicy.LeavesEditor,
          history = Some(editing.history),
          clipboard = Some(clipboard),
          composition = gate,
          mode = if (editableProperty.get) EditorMode.Editable else EditorMode.ReadOnly,
          errors = message => statusProperty.set(message)
        )
      ) {}
    }
    editorComponent.view.content.focusedProperty.addListener((_, _, focused) =>
      focusedProperty.set(focused)
    )
    grow()
  }

  private def showTheme(): Unit =
    if (editorComponent != null && editorComponent.input.composing.isEmpty) {
      val focused = editorComponent.view.content.isFocusWithin
      val place   = editorComponent.view.scrollPane.getVvalue
      Runtime.unmount(editorComponent)
      mountView()
      val shown              = editorComponent.view
      def scrollBack(): Unit = {
        surface.node.layout()
        shown.scrollPane.setVvalue(place)
      }
      // The view's content is in the scene once its scroll pane has a skin.
      shown.scrollPane.applyCss()
      scrollBack()
      if (focused) focusEditor()
      // The content knows its height at its width only after a second layout, which it asks for in
      // the first (F-FX1-8).
      Platform.runLater(() => if (!shown.isDisposed) scrollBack())
    }

  private def grow(): Unit = {
    Option(editorComponent).foreach(c =>
      javafx.scene.layout.VBox.setVgrow(c.view.node, Priority.ALWAYS)
    )
    Option(sourceArea).foreach(a => javafx.scene.layout.VBox.setVgrow(a.node, Priority.ALWAYS))
  }

  private def available: Boolean =
    editorComponent != null && !closed && !editorComponent.input.isDisposed &&
      editorComponent.input.mode == EditorMode.Editable && editorComponent.input.composing.isEmpty

  private def focusEditor(): Unit =
    Option(editorComponent).filterNot(_ => closed).foreach(_.view.content.requestFocus())

  private def openForm(form: ControlDialogForm): Either[EditorError, Unit] =
    dialogHost.open(
      labels.now(form.title),
      form.fields.map((caption, initial) => labels.now(caption) -> initial)
    )(
      form.submit,
      form.extra.map((caption, action) => labels.now(caption) -> action)
    )

  private def publishMarkdown(markdown: String): Unit = {
    dirtyProperty.set(true)
    val next = MarkdownImages.discardEmbedded(markdown)
    if (value.get != next) value.set(next)
  }

  private def syncExternalValue(markdown: String): Unit =
    if (session != null && markdown != lastMarkdown && !closed)
      try {
        val document = editing.decode(markdown)
        applying = true
        try
          session
            .update(TransactionMeta(origin = Origin.Import))(_.restore(document, None))
            .fold(error => throw new IllegalArgumentException(error.message), _ => ())
        finally applying = false
        lastMarkdown = markdown
      } catch {
        case NonFatal(error) =>
          statusProperty.set(
            labels.now(
              EditorMessages.markdownFallback(Option(error.getMessage).getOrElse(""))
            )
          )
          markdownModeProperty.set(true)
      }

  private def updateEditable(editable: Boolean): Unit = {
    Option(editorComponent).foreach { component =>
      component.input.mode = if (editable) EditorMode.Editable else EditorMode.ReadOnly
    }
    Option(toolbarComponent).foreach { bar =>
      bar.node.setVisible(editable)
      bar.node.setManaged(editable)
      bar.refresh()
    }
    if (!editable && dialogHost != null) dialogHost.close()
    Option(sourceArea).foreach(_.node.setEditable(editable))
  }

  private def destroyEditor(): Unit = {
    if (dialogHost != null) dialogHost.dispose()
    if (dialogService != null) dialogService.dispose()
    if (commits != null) commits.dispose()
    if (toolbarComponent != null && !toolbarComponent.isDisposed) Runtime.unmount(toolbarComponent)
    if (editorComponent != null && !editorComponent.isDisposed) Runtime.unmount(editorComponent)
    if (session != null) session.dispose()
    dialogHost = null
    dialogService = null
    dialogs = null
    commits = null
    toolbarComponent = null
    editorComponent = null
    session = null
    clipboard = null
    themeWaits = false
    focusedProperty.set(false)
  }

  override protected def onDispose(): Unit = {
    closed = true
    destroyEditor()
    super.onDispose()
  }
}

object FxEditor {
  private val stringToken: TypeToken[String] = summon[TypeToken[String]]

  export Editable.{editable, editable_=, editableProperty}

  /** The buttons' short texts; the full label is the tooltip and the accessible text. */
  val shortLabels: Map[String, String] = Map(
    "undo"                -> "↶",
    "redo"                -> "↷",
    "bold"                -> "B",
    "italic"              -> "I",
    "inline-code"         -> "</>",
    "paragraph"           -> "¶",
    "heading-1"           -> "H1",
    "heading-2"           -> "H2",
    "heading-3"           -> "H3",
    "quote"               -> "“”",
    "unquote"             -> "✕“”",
    "bullet-list"         -> "•",
    "ordered-list"        -> "1.",
    "indent"              -> "⇥",
    "outdent"             -> "⇤",
    "link"                -> "Link",
    "image"               -> "Image",
    "code-block"          -> "{ }",
    "table-insert"        -> "Table",
    "rule"                -> "―",
    "table-row-above"     -> "↑+",
    "table-row-below"     -> "↓+",
    "table-column-before" -> "←+",
    "table-column-after"  -> "→+",
    "table-delete-row"    -> "−↔",
    "table-delete-column" -> "−↕",
    "table-delete"        -> "✕Table"
  )

  /** The editor as a field of the enclosing [[FxForm]], or alone with `standalone = true`. */
  def editor(name: String, standalone: Boolean = false)(body: FxEditor ?=> Unit = ())(using
      AbstractComponent
  ): FxEditor =
    DslLayer.child(new FxEditor(name, standalone, body)) {}

  def value(using editor: FxEditor): String = editor.value.get

  def value_=(next: String)(using editor: FxEditor): Unit =
    editor.value.set(Option(next).getOrElse(""))

  def valueProperty(using editor: FxEditor): Property[String] = editor.value

  def messages(using editor: FxEditor): ReadOnlyProperty[Vector[String]] = editor.messages

  def mediaUrlPolicy(using editor: FxEditor): MediaUrlPolicy = editor.mediaUrlPolicy

  def mediaUrlPolicy_=(policy: MediaUrlPolicy)(using editor: FxEditor): Unit =
    editor.mediaUrlPolicy = policy

  def theme(using editor: FxEditor): FxTheme = editor.theme

  def theme_=(value: FxTheme)(using editor: FxEditor): Unit = editor.theme = value

  def markdownMode(using editor: FxEditor): Boolean = editor.markdownModeProperty.get

  def markdownMode_=(value: Boolean)(using editor: FxEditor): Unit =
    editor.markdownModeProperty.set(value)

  def basePlugin()(using editor: FxEditor): Unit           = editor.registerPlugin("base")
  def headingPlugin()(using editor: FxEditor): Unit        = editor.registerPlugin("heading")
  def listPlugin()(using editor: FxEditor): Unit           = editor.registerPlugin("list")
  def linkPlugin()(using editor: FxEditor): Unit           = editor.registerPlugin("link")
  def imagePlugin()(using editor: FxEditor): Unit          = editor.registerPlugin("image")
  def codePlugin()(using editor: FxEditor): Unit           = editor.registerPlugin("code")
  def tablePlugin()(using editor: FxEditor): Unit          = editor.registerPlugin("table")
  def horizontalRulePlugin()(using editor: FxEditor): Unit = editor.registerPlugin("horizontalRule")
}
