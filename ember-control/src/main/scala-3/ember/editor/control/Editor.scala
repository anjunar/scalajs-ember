package ember.editor.control

import com.anjunar.scalaee.ui.component.AbstractComponent
import com.anjunar.scalaee.ui.browser.UrlScope

import com.anjunar.scalaee.ui.html.AttributeDsl.{ariaLabel, ariaLabel_=, setAttribute as setDslAttribute}
import com.anjunar.scalaee.ui.html.ClassDsl.{addClass, classes}
import com.anjunar.scalaee.ui.dsl.DslLayer
import com.anjunar.scalaee.ui.dsl.DslLayer.render
import com.anjunar.scalaee.ui.html.StyleDsl.*
import com.anjunar.scalaee.ui.statement.when
import com.anjunar.scalaee.ui.html.Div
import com.anjunar.scalaee.ui.html.Div.div
import com.anjunar.scalaee.ui.html.TextComponent.text
import com.anjunar.scalaee.ui.browser.DomNodes
import com.anjunar.scalaee.property.{Property, ReadOnlyProperty, Subscription, computed}
import com.anjunar.scalaee.ui.statement.dynamic
import ember.editor.control.plugins.EditorPlugin
import com.anjunar.scalaee.ui.forms.Form.FormContext
import com.anjunar.scalaee.ui.forms.{Check, Editable, FieldControl, Placeholder}
import com.anjunar.scalaee.reflection.TypeToken

import org.scalajs.dom.{HTMLDivElement, HTMLElement}

import scala.collection.mutable
import scala.compiletime.uninitialized
import org.scalajs.dom.HTMLTextAreaElement
import scala.util.control.NonFatal
import com.anjunar.scalaee.ui.browser.Rendering
import com.anjunar.scalaee.ui.html.ElementComponent

/** A Markdown-valued editor.
  *
  * Markdown is the public value in every environment. On the server, readonly mode produces
  * semantic HTML and editable mode produces a textarea. In the browser both server representations
  * are progressively enhanced to Ember after compose; its own editable state then decides whether
  * the mounted surface is interactive. Ember imports and exports Markdown at the component
  * boundary.
  */
final class Editor private[control] (
    val name: String,
    val standalone: Boolean,
    configure: Editor ?=> Unit
) extends ElementComponent,
      FieldControl[String],
      Placeholder {

  override val tagName: String = "div"

  val value: Property[String] = Property("")

  def valueToken: Option[TypeToken[String]] = Some(Editor.stringToken)

  private val placeholderProperty                      = Property("")
  private val presentationError                        = Property(Option.empty[String])
  private lazy val labels                              = EditorText(this)
  private val markdownModeProperty                     = Property(false)
  private val plugins                                  = mutable.ArrayBuffer.empty[EditorPlugin]
  var mediaUploader: Option[MediaUploader]             = None
  var mediaUrlPolicy: MediaUrlPolicy                   = MediaUrlPolicy.internal
  var onMediaStatus: MediaUploadStatus => Unit         = _ => ()
  val mediaStatusProperty: Property[MediaUploadStatus] = Property(MediaUploadStatus())

  /** Called each time the visual surface mounts a new Ember session -- in the browser only, and
    * again after the source view hands back to the visual one. The session belongs to the surface;
    * see [[NativeEditorBinding]].
    */
  private[editor] var onNativeSession: Option[NativeEditorBinding => Unit] = None

  private var toolbarModeValue: EditorToolbarMode       = EditorToolbarMode.Ribbon
  private var editUrlValue: Option[String]              = None
  private var editLabelValue: Option[String]            = None
  private var readonlyUrlValue: Option[String]          = None
  private var readonlyLabelValue: Option[String]        = None
  private var showModeActionsValue                      = true
  private var toolbarHost: Div                          = uninitialized
  private var fallbackHost: Div                         = uninitialized
  private var surfaceHost: Div                          = uninitialized
  private var nativeAdapter: NativeEditorAdapter | Null = null
  private var browserRendering                          = false
  private var configuredEditable: Option[Either[Boolean, Property[Boolean]]]     = None
  private var configuredMarkdownMode: Option[Either[Boolean, Property[Boolean]]] = None

  override def compose(): Unit = {
    configure(using this)

    render(this) {
      // Form registration can synchronously replace the constructor value with the model value.
      // It must happen before the dynamic Markdown fallback is built, otherwise hydration would
      // claim a different subtree than SSR produced.
      installControlObservers()
      registerWithForm()
      valueProperty.set(MarkdownImages.discardEmbedded(valueProperty.get))
      checks.add(Check[String](EditorMessages.invalidImages) { markdown =>
        MarkdownImages.validationError(markdown, mediaUrlPolicy).isDefined
      })
      installConfiguredEditable()
      installConfiguredMarkdownMode()
      initializeUrlMode()

      browserRendering = Rendering.isBrowser(using this)
      addClass("scalajs-ui-editor-host")
      addClass("scalajs-ui-editor-host--markdown")
      setAttribute("name", name)
      setAttribute("role", "group")
      setAttribute("data-scalajs-ui-editor-format", "markdown")
      setAttribute("data-scalajs-ui-editor-loading", Rendering.isBrowser(using this).toString)

      div {
        classes = Seq("scalajs-ui-editor")

        div {
          classes = Seq("scalajs-ui-editor__shell")

          div {
            classes = "scalajs-ui-editor__toolbar-frame"
            setDslAttribute("role", "group")
            ariaLabel = labels.text(EditorMessages.toolbar)
            if (!showModeActionsValue) style { display = "contents" }
            toolbarHost = div {
              classes = Seq("scalajs-ui-editor__toolbar")
              ariaLabel = labels.text(EditorMessages.toolbar)
              style { display = "none" }
            }
            if (showModeActionsValue) {
              DslLayer.child(
                new EditorViewSelector(
                  editableProperty,
                  markdownModeProperty,
                  labels,
                  editLabelValue.map(Property(_)).getOrElse(labels.text(EditorMessages.edit)),
                  readonlyLabelValue
                    .map(Property(_))
                    .getOrElse(labels.text(EditorMessages.readonly))
                )
              ) {}
              dynamic(editableProperty.map[AbstractComponent] { editable =>
                if (editable)
                  new EditorModeFallback(
                    readonlyUrlValue.getOrElse(modeUrl(editable = false)),
                    readonlyLabelValue
                      .map(Property(_))
                      .getOrElse(labels.text(EditorMessages.readonly)),
                    readonly = true,
                    onActivate = () => editableProperty.set(false)
                  )
                else
                  new EditorModeFallback(
                    editUrlValue.getOrElse(modeUrl(editable = true)),
                    editLabelValue.map(Property(_)).getOrElse(labels.text(EditorMessages.edit)),
                    readonly = false,
                    onActivate = () => editableProperty.set(true)
                  )
              })
            }
          }

          div {
            classes = Seq("scalajs-ui-editor__media-status")
            setDslAttribute("role", "status")
            setDslAttribute("aria-live", "polite")
            style {
              display = mediaStatusProperty.map(status =>
                if (status.pending > 0 || status.error.nonEmpty) "" else "none"
              )
            }
            text(computed {
              val status = mediaStatusProperty()
              status.error.getOrElse(
                if (status.pending > 0)
                  labels.runtime.translate(EditorMessages.uploading(status.pending))
                else ""
              )
            }) {}
          }

          div {
            setDslAttribute("role", "status")
            text(computed {
              presentationError().fold("")(detail =>
                labels.runtime.translate(
                  EditorMessages.markdownFallback(
                    Option(detail)
                      .filter(_.nonEmpty)
                      .getOrElse(labels.runtime.translate(EditorMessages.unavailable))
                  )
                )
              )
            }) {}
          }

          div {
            classes = Seq("scalajs-ui-editor__surface-wrap")

            fallbackHost = div {
              classes = Seq("scalajs-ui-editor__fallback")
              dynamic(editableProperty.map[AbstractComponent] { editable =>
                if (editable)
                  new MarkdownTextArea(
                    name,
                    valueProperty,
                    placeholderProperty,
                    publishMarkdown,
                    updateFocus
                  )
                else new MarkdownReadonly(valueProperty, mediaUrlPolicy)
              })
            }

            surfaceHost = div {
              classes = Seq(
                "scalajs-ui-editor__surface",
                "ember-editor-container",
                "ember-editor-input"
              )
              setDslAttribute("role", "textbox")
              setDslAttribute("aria-label", name)
              setDslAttribute("aria-multiline", "true")
              setDslAttribute("contenteditable", editableProperty.get.toString)
              setDslAttribute("aria-readonly", (!editableProperty.get).toString)
              setDslAttribute("spellcheck", "true")
              style {
                display = "none"
                opacity = "0"
              }
            }

            div {
              classes = Seq("scalajs-ui-editor__placeholder")
              style {
                display = computed {
                  if (value().trim.isEmpty && placeholderProperty().trim.nonEmpty) "" else "none"
                }
              }
              when(placeholderProperty.map(_.trim.nonEmpty)) {
                text(placeholderProperty.map(_.trim)) {}
              }
            }
          }
        }
      }
    }
  }

  override def afterCompose(): Unit =
    if (Rendering.isBrowser(using this)) {
      domElement[HTMLElement](fallbackHost)
        .flatMap(host => Option(host.querySelector("textarea")))
        .collect { case input: HTMLTextAreaElement => input }
        .filter(input => input.value != input.textContent)
        .foreach(input => publishMarkdown(input.value))
      mountNative()
      // Composition is over whichever view is showing -- an editor that starts in Markdown mode
      // mounts no native editor and must not stay marked as loading.
      setAttribute("data-scalajs-ui-editor-loading", "false")
    }

  override protected def setPlaceholder(value: String): Unit =
    placeholderProperty.set(Option(value).getOrElse(""))

  private[control] def registerPlugin(plugin: EditorPlugin): Unit =
    if (!plugins.exists(_.name == plugin.name)) plugins += plugin

  private[control] def toolbarMode: EditorToolbarMode = toolbarModeValue

  private[control] def toolbarMode_=(mode: EditorToolbarMode): Unit =
    toolbarModeValue = Option(mode).getOrElse(EditorToolbarMode.Ribbon)

  private[control] def editUrl: Option[String] = editUrlValue

  private[control] def editUrl_=(value: String): Unit =
    editUrlValue = Option(value).map(_.trim).filter(_.nonEmpty)

  private[control] def editLabel: String = editLabelValue.getOrElse(labels.now(EditorMessages.edit))

  private[control] def editLabel_=(value: String): Unit =
    editLabelValue = Option(value).map(_.trim).filter(_.nonEmpty)

  private[control] def readonlyUrl: Option[String] = readonlyUrlValue

  private[control] def readonlyUrl_=(value: String): Unit =
    readonlyUrlValue = Option(value).map(_.trim).filter(_.nonEmpty)

  private[control] def readonlyLabel: String =
    readonlyLabelValue.getOrElse(labels.now(EditorMessages.readonly))

  private[control] def readonlyLabel_=(value: String): Unit =
    readonlyLabelValue = Option(value).map(_.trim).filter(_.nonEmpty)

  private[control] def showModeActions: Boolean = showModeActionsValue

  private[control] def showModeActions_=(value: Boolean): Unit = showModeActionsValue = value

  private[editor] def configureEditable(value: Boolean): Unit = {
    configuredEditable = Some(Left(value))
    editableProperty.set(value)
  }

  private[editor] def configureEditable(value: Property[Boolean]): Unit = {
    configuredEditable = Some(Right(value))
    editableProperty.set(value.get)
  }

  private[editor] def configureMarkdownMode(value: Boolean): Unit = {
    configuredMarkdownMode = Some(Left(value))
    markdownModeProperty.set(value)
  }

  private[editor] def configureMarkdownMode(value: Property[Boolean]): Unit = {
    configuredMarkdownMode = Some(Right(value))
    markdownModeProperty.set(value.get)
  }

  private def installConfiguredEditable(): Unit =
    configuredEditable.foreach {
      case Left(value)  => editableProperty.set(value)
      case Right(value) =>
        own(editableProperty.bindBidirectional(value))
    }

  private def installConfiguredMarkdownMode(): Unit =
    configuredMarkdownMode.foreach {
      case Left(value)  => markdownModeProperty.set(value)
      case Right(value) =>
        own(markdownModeProperty.bindBidirectional(value))
    }

  private def initializeUrlMode(): Unit =
    UrlScope
      .current(using this)
      .flatMap(scope => EditorModeUrl.read(scope.url, name))
      .foreach(editableProperty.set)

  private def modeUrl(editable: Boolean): String =
    UrlScope
      .current(using this)
      .map(scope => EditorModeUrl.write(scope.url, name, editable))
      .getOrElse(EditorModeUrl.fallback(name, editable))

  private def installControlObservers(): Unit = {
    // What the control shows follows its value, its checks and whether the user touched it.
    observeChecks()
    own(valueProperty.onChange((_, value) => syncExternalValue(value)))
    own(editableProperty.observe { editable =>
      setAttribute("aria-disabled", (!editable && !showModeActionsValue).toString)
      updateEditable(editable)
    })
    own(markdownModeProperty.observe { markdownMode =>
      if (markdownMode) destroyEditor()
      else if (browserRendering) mountNative()
      syncPresentation(editableProperty.get)
    })
    own(Subscription.onClose(destroyEditor()))
  }

  private def registerWithForm(): Unit =
    if (!standalone) {
      val controller = FormContext
        .inject(using this)
        .getOrElse(
          throw new IllegalStateException(s"Editor '$name' requires a Form or FieldSet context.")
        )
      controller.register(this)
      own(Subscription.onClose(controller.unregister(this)))
    }

  private def mountNative(): Unit =
    if (nativeAdapter == null && !markdownModeProperty.get)
      for {
        surface <- domElement[HTMLDivElement](surfaceHost)
        toolbar <- domElement[HTMLElement](toolbarHost)
      } {
        val adapter = new NativeEditorAdapter(
          name = name,
          owner = this,
          labels = labels,
          surface = surface,
          toolbar = toolbar,
          plugins = plugins.toSeq,
          toolbarMode = toolbarModeValue,
          mediaUploader = mediaUploader,
          mediaUrlPolicy = mediaUrlPolicy,
          onMediaStatus = status => { mediaStatusProperty.set(status); onMediaStatus(status) },
          onMarkdownChanged = publishMarkdown,
          onFocusChanged = updateFocus
        )
        try {
          adapter.mount(valueProperty.get, editableProperty.get)
          nativeAdapter = adapter
          presentationError.set(None)
        } catch {
          case NonFatal(error) =>
            adapter.close()
            markdownModeProperty.set(true)
            presentationError.set(Some(Option(error.getMessage).getOrElse("")))
        }
        syncPresentation(editableProperty.get)
        // Outside the try: a failing listener is the application's error, not a reason to fall
        // back to the Markdown view.
        Option(nativeAdapter).foreach(mounted => onNativeSession.foreach(_(mounted.binding)))
      }

  private def updateEditable(editable: Boolean): Unit = {
    if (
      browserRendering && editable && !markdownModeProperty.get && nativeAdapter == null && Option(
        surfaceHost
      ).exists(
        _.isBound
      )
    )
      mountNative()

    Option(nativeAdapter).foreach(_.setEditable(editable))
    syncPresentation(editable)
  }

  private def syncPresentation(editable: Boolean): Unit = {
    // Once Ember has been mounted in the browser, keep it as the live surface when the
    // control becomes readonly. The adapter applies Ember's readonly state and hides the
    // toolbar; falling back to MarkdownRenderer here would unnecessarily replace the DOM and
    // lose the hydrated Ember surface.
    val enhanced = browserRendering && nativeAdapter != null
    Option(fallbackHost).foreach(_.setStyle("display", if (enhanced) "none" else ""))
    Option(surfaceHost).foreach { surface =>
      surface.setStyle("display", if (enhanced) "" else "none")
      surface.setStyle("opacity", if (enhanced) "1" else "0")
    }
    if (!enhanced) Option(toolbarHost).foreach(_.setStyle("display", "none"))
  }

  private def publishMarkdown(markdown: String): Unit = {
    dirtyProperty.set(true)
    val value = MarkdownImages.discardEmbedded(markdown)
    if (valueProperty.get != value) valueProperty.set(value)
  }

  private def syncExternalValue(value: String): Unit =
    Option(nativeAdapter).foreach { adapter =>
      try adapter.syncMarkdown(value)
      catch {
        case NonFatal(error) =>
          markdownModeProperty.set(true)
          presentationError.set(Some(Option(error.getMessage).getOrElse("")))
          syncPresentation(editableProperty.get)
      }
    }

  private def updateFocus(focused: Boolean): Unit = {
    focusedProperty.set(focused)
  }

  private def destroyEditor(): Unit = {
    Option(nativeAdapter).foreach(_.close())
    nativeAdapter = null
    focusedProperty.set(false)
  }

  private def domElement[A <: HTMLElement](component: AbstractComponent): Option[A] =
    Option(component)
      .flatMap(_.hostNodeOption)
      .flatMap(DomNodes.option)
      .map(_.asInstanceOf[A])

}

object Editor {
  private val stringToken: TypeToken[String] = summon[TypeToken[String]]

  export Editable.{editable, editable_=, editableProperty}
  export Placeholder.{placeholder, placeholder_=}

  def editor(
      name: String,
      standalone: Boolean = false
  )(body: Editor ?=> Unit = {})(using AbstractComponent): Editor =
    DslLayer.child(new Editor(name, standalone, body)) {}

  def mediaUploader_=(uploader: MediaUploader)(using editor: Editor): Unit = editor.mediaUploader =
    Some(uploader)
  def mediaUrlPolicy_=(policy: MediaUrlPolicy)(using editor: Editor): Unit = editor.mediaUrlPolicy =
    policy
  def mediaUploader(using editor: Editor): Option[MediaUploader]             = editor.mediaUploader
  def mediaUrlPolicy(using editor: Editor): MediaUrlPolicy                   = editor.mediaUrlPolicy
  def mediaStatusProperty(using editor: Editor): Property[MediaUploadStatus] =
    editor.mediaStatusProperty

  def onMediaStatus_=(callback: MediaUploadStatus => Unit)(using editor: Editor): Unit =
    editor.onMediaStatus = callback

  def onMediaStatus(using editor: Editor): MediaUploadStatus => Unit =
    editor.onMediaStatus

  def value(using editor: Editor): String = editor.valueProperty.get

  def value_=(nextValue: String)(using editor: Editor): Unit =
    editor.valueProperty.set(Option(nextValue).getOrElse(""))

  def valueProperty(using editor: Editor): Property[String] = editor.valueProperty

  def messages(using editor: Editor): ReadOnlyProperty[Vector[String]] = editor.messages

  def toolbarMode(using editor: Editor): EditorToolbarMode = editor.toolbarMode

  def toolbarMode_=(mode: EditorToolbarMode)(using editor: Editor): Unit =
    editor.toolbarMode = mode

  def ribbonToolbar()(using editor: Editor): Unit = editor.toolbarMode = EditorToolbarMode.Ribbon

  def menuToolbar()(using editor: Editor): Unit = editor.toolbarMode = EditorToolbarMode.Menu

  def floatingToolbar()(using editor: Editor): Unit = editor.toolbarMode =
    EditorToolbarMode.Floating

  def editUrl(using editor: Editor): Option[String] = editor.editUrl

  def editUrl_=(value: String)(using editor: Editor): Unit = editor.editUrl = value

  def editLabel(using editor: Editor): String = editor.editLabel

  def editLabel_=(value: String)(using editor: Editor): Unit = editor.editLabel = value

  def readonlyUrl(using editor: Editor): Option[String] = editor.readonlyUrl

  def readonlyUrl_=(value: String)(using editor: Editor): Unit = editor.readonlyUrl = value

  def readonlyLabel(using editor: Editor): String = editor.readonlyLabel

  def readonlyLabel_=(value: String)(using editor: Editor): Unit = editor.readonlyLabel = value

  def showModeActions(using editor: Editor): Boolean = editor.showModeActions

  def showModeActions_=(value: Boolean)(using editor: Editor): Unit = editor.showModeActions = value

  def markdownMode(using editor: Editor): Boolean = editor.markdownModeProperty.get

  def markdownMode_=(value: Boolean)(using editor: Editor): Unit =
    editor.configureMarkdownMode(value)

  def markdownMode_=(value: Property[Boolean])(using editor: Editor): Unit =
    editor.configureMarkdownMode(value)

  def markdownModeProperty(using editor: Editor): Property[Boolean] = editor.markdownModeProperty
}
