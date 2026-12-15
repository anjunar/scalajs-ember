package ember.editor.control

import ember.editor.core.*
import ember.editor.richtext.*
import ember.editor.list.*
import ember.editor.code.*
import ember.editor.codehighlighting.CodeDecorations
import ember.editor.table.*
import ember.editor.link.*
import ember.editor.image.{ImageExtension, ImageCommands, ImageNode, PositivePixels, MediaUrlPolicy as NativeMediaPolicy, MediaReference as NativeMediaReference, MediaId}
import ember.editor.history.*
import ember.editor.markdown.{ListKind as MarkdownListKind, *}
import ember.editor.standard.*
import ember.editor.browser.*
import ember.editor.browsersupport.*
import ember.editor.clipboard.*
import ember.editor.toolbar.*
import ember.editor.forms.{MediaCoordinator as NativeMediaCoordinator, *}
import ember.editor.ui.DocumentView
import com.anjunar.scalaee.ui.component.{AbstractComponent, Runtime}
import com.anjunar.scalaee.ui.i18n.RuntimeMessage
import com.anjunar.scalaee.ui.dsl.DslLayer
import com.anjunar.scalaee.ui.viewport.Viewport
import ember.editor.control.plugins.EditorPlugin
import org.scalajs.dom
import scala.scalajs.js
import scala.concurrent.{Future, ExecutionContext}
import scala.util.control.NonFatal
import scala.collection.mutable.ArrayBuffer
import scala.scalajs.concurrent.JSExecutionContext
import com.anjunar.scalaee.ui.browser.DomRoot
import com.anjunar.scalaee.ui.browser.UiBrowser
import ember.editor.input.*

/** One native Ember session in the shared UI runtime. Markdown remains the form boundary. */
private[control] final class NativeEditorAdapter(
    name: String,
    owner: AbstractComponent,
    labels: EditorText,
    surface: dom.HTMLDivElement,
    toolbar: dom.HTMLElement,
    plugins: Seq[EditorPlugin],
    toolbarMode: EditorToolbarMode,
    mediaUploader: Option[MediaUploader],
    mediaUrlPolicy: MediaUrlPolicy,
    onMediaStatus: MediaUploadStatus => Unit,
    onMarkdownChanged: String => Unit,
    onFocusChanged: Boolean => Unit
) extends AutoCloseable {
  private given ExecutionContext = JSExecutionContext.queue
  private val holder             = new CompositionHolder()
  private val gate               = new Extension {
    val id                  = ExtensionId("ui.editor.composition")
    override def contribute =
      ExtensionContributions(preCommitRules = Vector(BrowserInputController.busyRule(holder)))
  }
  private val editing       = new ControlEditing(name, mediaUrlPolicy, labels, Vector(gate))
  private val generator     = editing.generator
  private val history       = editing.history
  private val mediaPolicy   = editing.mediaPolicy
  private val markdownCodec = editing.codec
  private val resolved      = editing.resolved
  private var session: EditorSession                    = null
  private var view: DocumentView                        = null
  private var selection: SelectionPort                  = null
  private var input: BrowserInputController             = null
  private var bar: NativeEditorToolbar                  = null
  private var dialogWindow: Option[Viewport.WindowConf] = None
  private var closeDialog: () => Unit                   = () => ()
  private var dialogService: EditorDialogService        = null
  private var dialogs: ControlDialogs                   = null
  private var clipboard: BrowserClipboardController     = null
  private var media: NativeMediaCoordinator[dom.File]   = null
  private var picker: BrowserMediaPicker                = null
  private val cleanups                                  = ArrayBuffer.empty[() => Unit]
  private var applying                                  = false
  private var lastMarkdown                              = ""
  private var closed                                    = false
  private val fileInput                                 =
    surface.ownerDocument.createElement("input").asInstanceOf[dom.HTMLInputElement]

  private def decode(source: String): Document = editing.decode(source)

  def mount(markdown: String, editable: Boolean): Unit = {
    require(!closed && session == null)
    lastMarkdown = markdown
    session = EditorSession
      .create(decode(markdown), resolved, resolved.sessionConfig())
      .fold(errors => throw new IllegalArgumentException(errors.toString), identity)
    view = DocumentView.mount(session, new DomRoot(surface), TableSupport.views)
    // Paints code blocks via the CSS Custom Highlight API, never touching the document DOM --
    // ember-code-highlighting (X02), added right before ember 1.0.0. Disposed like every other
    // one-off subscription below; painting itself degrades silently where the API is unsupported
    // (CodeDecorations.isSupported).
    val decorations = CodeDecorations.attach(session, view)
    cleanups += (() => decorations.dispose())
    selection = SelectionPort.attachTo(session, view, surface)
    // A cell rectangle dragged across a table (ember-table, X01): painted through a stylesheet in
    // the document head, never the editor's own DOM. Escape collapses it back to a caret; Tab stays
    // untouched here (TabPolicy.LeavesEditor below), so cell-to-cell Tab navigation from
    // TableBindings.tabNavigation would be dead code -- arrow keys already move the caret across
    // cells like any other block boundary.
    val cellSelection = TableSelectionView.attach(session, view, selection)
    cleanups += (() => cellSelection.dispose())
    input = BrowserInputController.attachTo(
      session,
      view,
      selection,
      EditorBindings.everything,
      EditorBindings.everythingKeyboard ++ TableBindings.keyboard,
      semantics = Some(TableSupport.everything)
    )
    holder.bind(input)
    val compositionHistory = HistoryBindings.groupCompositions(input, history)
    cleanups += (() => compositionHistory.dispose())
    fileInput.`type` = "file"
    fileInput.accept = "image/png,image/jpeg,image/webp,image/gif"
    fileInput.setAttribute("hidden", "")
    toolbar.parentNode.appendChild(fileInput)
    dialogService =
      new EditorDialogService(session, generator, () => available, mediaPolicy = mediaPolicy)
    dialogs = new ControlDialogs(dialogService, generator, mediaUrlPolicy, mediaPolicy, labels)
    val uploader = new MediaService[dom.File] {
      def upload(file: dom.File, token: MediaCancellation): Future[NativeMediaReference] = {
        val abort  = new dom.AbortController()
        val cancel = token.onCancel(() => abort.abort())
        val result = mediaUploader match {
          case Some(service) =>
            service.upload(file, abort.signal).map { reference =>
              val checked = MediaUrlPolicy
                .checked(mediaUrlPolicy, reference.src)
                .getOrElse(
                  throw new IllegalArgumentException(labels.now(EditorMessages.invalidImageAddress))
                )
              val url = mediaPolicy
                .parse(checked.src)
                .fold(e => throw new IllegalArgumentException(e.message), identity)
              NativeMediaReference(url, Some(MediaId(reference.mediaId)))
            }
          case None =>
            Future.failed(new IllegalStateException(labels.now(EditorMessages.missingUploader)))
        }
        result
          .recoverWith { case js.JavaScriptException(error: js.Error) =>
            Future.failed(new RuntimeException(error.message))
          }
          .andThen { case _ => cancel.dispose() }
      }
    }
    media = new NativeMediaCoordinator(
      session,
      uploader,
      generator,
      availability = () =>
        if (closed || input.mode != EditorMode.Editable) MediaAvailability.ReadOnly
        else if (input.state != ControllerState.Ready) MediaAvailability.CompositionBusy
        else MediaAvailability.Ready,
      previews = BrowserMediaPreviews.in(selection.scope.window.get),
      changed = statuses => {
        val pending = statuses.count(s =>
          s.phase match {
            case MediaPhase.Uploading | MediaPhase.Waiting(_) => true
            case _                                            => false
          }
        )
        val error = statuses.reverseIterator.map(_.phase).collectFirst {
          case MediaPhase.Failed(reason) => reason
        }
        onMediaStatus(MediaUploadStatus(pending, error))
      }
    )
    picker = new BrowserMediaPicker(
      fileInput,
      session,
      selection,
      media,
      () => "",
      report = result => result.left.foreach(e => announce(e.message))
    )
    val codec = new ClipboardCodec(
      "ui.editor.markdown",
      resolved.schema,
      StandardJsonSupport.everything(media = mediaPolicy) ++ TableSupport.json,
      TableSupport.everything,
      StandardHtmlImport
        .everything(LinkUrlPolicy.default, mediaPolicy)
        .withRules(TableSupport.htmlImport*)
    )
    clipboard = new BrowserClipboardController(
      session,
      selection,
      input,
      codec,
      report = result => result.left.foreach(e => announce(e.message)),
      files = picker.receive
    )
    val toolbarModel = new ControlToolbar(
      session,
      history,
      if (plugins.isEmpty) ControlToolbar.defaultPlugins else plugins.map(_.name).toSet,
      labels,
      () => available
    )
    def groups = toolbarModel.groups(
      () => openLink(),
      () => openImage(),
      Option.when(mediaUploader.nonEmpty)(() => picker.open())
    )
    // Keep the native ribbon visually and semantically aligned with ember-demo's DemoRibbon.
    // EditorToolbar puts the full, localised action label in aria-label/title, so icon ligatures
    // retain an accessible name instead of falling back to abbreviated visible text.
    val icons = Map(
      "undo"                -> "undo",
      "redo"                -> "redo",
      "bold"                -> "format_bold",
      "italic"              -> "format_italic",
      "inline-code"         -> "code",
      "paragraph"           -> "notes",
      "heading-1"           -> "looks_one",
      "heading-2"           -> "looks_two",
      "heading-3"           -> "looks_3",
      "quote"               -> "format_quote",
      "unquote"             -> "format_clear",
      "bullet-list"         -> "format_list_bulleted",
      "ordered-list"        -> "format_list_numbered",
      "indent"              -> "format_indent_increase",
      "outdent"             -> "format_indent_decrease",
      "link"                -> "link",
      "image"               -> "image",
      "code-block"          -> "code",
      "table-insert"        -> "table_chart",
      "upload-image"        -> "upload",
      "rule"                -> "horizontal_rule",
      "table-row-above"     -> "arrow_upward",
      "table-row-below"     -> "arrow_downward",
      "table-column-before" -> "arrow_back",
      "table-column-after"  -> "arrow_forward",
      "table-delete-row"    -> "remove",
      "table-delete-column" -> "remove",
      "table-delete"        -> "delete"
    )
    def iconGroups = groups.map(group =>
      group.copy(actions = group.actions.map(action => action.copy(icon = icons.get(action.id))))
    )
    val ribbon = toolbarMode == EditorToolbarMode.Ribbon
    // Ember's labels are constructor values. Replace only the toolbar when the locale changes;
    // the document view, selection, composition controller, uploads and undo history stay alive.
    def mountToolbar(): Unit = {
      val focusedCommand = Option(surface.ownerDocument.activeElement)
        .filter(toolbar.contains)
        .flatMap(element => Option(element.getAttribute("data-command")))
      if (bar != null) Runtime.unmount(bar)
      val translatedGroups = iconGroups
      bar = new NativeEditorToolbar(
        session,
        selection,
        translatedGroups,
        labels,
        ribbon
      )
      UiBrowser.render(toolbar)(bar)
      focusedCommand.foreach { id =>
        Option(toolbar.querySelector(s"[data-command='$id']"))
          .foreach(_.asInstanceOf[dom.HTMLElement].focus())
      }
    }
    mountToolbar()
    val localeChanges = labels.runtime.locale.onChange((_, _) => mountToolbar())
    cleanups += (() => localeChanges.close())
    toolbar.classList.add(if (ribbon) "scalajs-ui-editor__ribbon" else "scalajs-ui-editor__compact")
    val composition = input.onComposition { _ =>
      bar.refresh()
      if (input.state == ControllerState.Ready) media.resume()
    }
    cleanups += (() => composition.dispose())
    val commits = session.onCommit { commit =>
      if (!applying && !commit.changes.isEmpty) {
        markdownCodec
          .encode(session.document)
          .fold(
            error => announce(error.message),
            result =>
              if (result != lastMarkdown) {
                lastMarkdown = result
                onMarkdownChanged(result)
              }
          )
      }
    }
    cleanups += (() => commits.dispose())
    val focusIn: js.Function1[dom.Event, Unit]  = _ => onFocusChanged(true)
    val focusOut: js.Function1[dom.Event, Unit] = _ => onFocusChanged(false)
    // Images are atomic document nodes. A pointer click selects the node, rather than
    // letting the browser leave a caret before or after it and opening an insert dialog.
    val selectImage: js.Function1[dom.MouseEvent, Unit] = event =>
      if (available && event.button == 0 && !event.shiftKey && !event.ctrlKey && !event.metaKey)
        event.target match {
          case image: dom.HTMLImageElement =>
            Option(image.getAttribute("data-ember-node"))
              .map(NodeId.apply)
              .filter(id => session.document.node(id).exists(_.isInstanceOf[ImageNode]))
              .foreach { id =>
                event.preventDefault()
                selection.scope.focus()
                session.update(tx => { tx.select(NodeSelection(Set(id))); () })
                selection.write(session.selection, WriteIntent.Explicit)
              }
          case _ => ()
        }
    surface.addEventListener("mousedown", selectImage)
    cleanups += (() => surface.removeEventListener("mousedown", selectImage))
    surface.addEventListener("focusin", focusIn)
    surface.addEventListener("focusout", focusOut)
    cleanups += (() => {
      surface.removeEventListener("focusin", focusIn);
      surface.removeEventListener("focusout", focusOut)
    })
    setEditable(editable)
  }

  /** The mounted session for [[Editor.onNativeSession]]. Only valid after [[mount]]. */
  private[control] def binding: NativeEditorBinding = {
    require(session != null, "The editor session is not mounted.")
    new NativeEditorBinding(
      session,
      markdownCodec,
      StandardJsonSupport.everything(media = mediaPolicy) ++ TableSupport.json,
      LinkUrlPolicy.default,
      history
    )
  }

  private def available =
    input != null && input.mode == EditorMode.Editable && input.state == ControllerState.Ready && !closed
  private def announce(message: String): Unit = if (bar != null) bar.announce(message)

  private def openLink(): Either[EditorError, Unit] = openForm(dialogs.link)

  private def openImage(): Either[EditorError, Unit] = {
    if (selection.scope.focusWithin) selection.importPendingNative()
    openForm(dialogs.image)
  }

  private def openForm(form: ControlDialogForm): Either[EditorError, Unit] =
    openWindow(form.title, form.fields)(form.submit, form.extra)

  private def openWindow(title: RuntimeMessage, fields: Vector[(RuntimeMessage, String)])(
      submit: (DialogTarget, Vector[String]) => Either[EditorError, Unit],
      extra: Option[(RuntimeMessage, (DialogTarget, Vector[String]) => Either[EditorError, Unit])] =
        None
  ): Either[EditorError, Unit] = {
    if (dialogWindow.nonEmpty)
      return Left(ToolbarFailure(labels.now(EditorMessages.closeDialog)))
    if (selection.scope.focusWithin) selection.importPendingNative()
    dialogService.capture().map { target =>
      var applied                   = false
      var finished                  = false
      var conf: Viewport.WindowConf = null
      def finish(): Unit            = if (!finished) {
        finished = true
        val mapped = dialogService.resolve(target).toOption
        dialogService.cancel(target)
        dialogWindow = None
        Viewport.closeWindow(conf)
        if (!closed) {
          selection.scope.focus()
          selection.write(
            if (applied) session.selection else mapped.orElse(session.selection),
            WriteIntent.Explicit
          )
        }
      }
      def applyResult(result: Either[EditorError, Unit]): Either[EditorError, Unit] =
        result.map { _ => applied = true }
      conf = new Viewport.WindowConf(
        body = {
          DslLayer.child(
            new EditorDialogForm(
              labels,
              fields,
              values => applyResult(submit(target, values)),
              extra.map((label, action) =>
                label -> ((values: Vector[String]) => applyResult(action(target, values)))
              ),
              () => finish()
            )
          ) {}
        },
        widthPx = 520,
        heightPx = if (fields.size > 2) 460 else 360,
        onClose = Some(_ => finish())
      )
      conf.title = labels.text(title)
      dialogWindow = Some(conf)
      closeDialog = () => finish()
      Viewport.addWindow(conf)(using owner)
    }
  }

  def syncMarkdown(markdown: String): Unit = if (
    session != null && markdown != lastMarkdown && !closed
  ) {
    val document = decode(markdown)
    applying = true
    try {
      session
        .update(TransactionMeta(origin = Origin.Import))(_.restore(document, None))
        .fold(error => throw new IllegalArgumentException(error.message), _ => ())
      lastMarkdown = markdown
    } finally applying = false
  }

  def setEditable(editable: Boolean): Unit = if (input != null) {
    if (!editable && bar != null) bar.closePanel()
    if (!editable) closeDialog()
    input.setMode(if (editable) EditorMode.Editable else EditorMode.ReadOnly)
    if (media != null) {
      if (editable) media.resume()
      else media.invalidate(labels.now(EditorMessages.noLongerEditable))
    }
    surface.setAttribute("aria-readonly", (!editable).toString)
    surface.classList.toggle("ember-read-only", !editable)
    toolbar.style.display = if (editable) "" else "none"
    bar.refresh()
  }

  override def close(): Unit = if (!closed) {
    closed = true
    cleanups.reverseIterator.foreach(_())
    cleanups.clear()
    closeDialog()
    if (dialogService != null) dialogService.dispose()
    if (picker != null) picker.dispose()
    if (media != null) media.dispose()
    if (clipboard != null) clipboard.dispose()
    if (bar != null) Runtime.unmount(bar)
    if (input != null) input.dispose()
    if (selection != null) selection.dispose()
    if (view != null) view.dispose()
    if (session != null) session.dispose()
    holder.release()
    fileInput.remove()
    onFocusChanged(false)
  }
}
