package ember.editor.integration

import com.anjunar.scalaee.property.Property
import com.anjunar.scalaee.ui.browser.{HydratingRoot, UiBrowser}
import com.anjunar.scalaee.ui.component.{AbstractComponent, Runtime}
import com.anjunar.scalaee.ui.dsl.DslLayer.render
import com.anjunar.scalaee.ui.html.ElementComponent
import com.anjunar.scalaee.ui.i18n.{I18n, I18nLocale, I18nResolver, I18nRuntime, MessageCatalog}
import com.anjunar.scalaee.ui.ssr.UiServer
import com.anjunar.scalaee.ui.viewport.Viewport.viewport
import ember.editor.control.{Editor, EditorMessages, MediaUploadStatus, NativeEditorBinding}
import ember.editor.control.plugins.*
import org.scalajs.dom

import scala.scalajs.js.annotation.{JSExport, JSExportTopLevel}

/** Browser test application only: the editor control of `ember-control` with its application's
  * languages, as scalajs-ui 1.1.7's editor fixture exercised it there.
  */
@JSExportTopLevel("editorFixtures")
object EditorFixtures {
  private var root: AbstractComponent      = null
  private var control: Editor              = null
  private var binding: NativeEditorBinding = null
  private var mountedSessions              = 0
  private val locale                       = Property(I18nLocale.En)
  private val language                     = I18nRuntime(
    locale,
    I18nResolver(
      MessageCatalog(
        I18n.entry(EditorMessages.view.key).translations(I18nLocale("de")       -> "Ansicht"),
        I18n.entry(EditorMessages.edit.key).translations(I18nLocale("de")       -> "Bearbeiten"),
        I18n.entry(EditorMessages.readonly.key).translations(I18nLocale("de")   -> "Lesemodus"),
        I18n.entry(EditorMessages.undo.key).translations(I18nLocale("de")       -> "Rückgängig"),
        I18n.entry(EditorMessages.redo.key).translations(I18nLocale("de")       -> "Wiederholen"),
        I18n.entry(EditorMessages.bold.key).translations(I18nLocale("de")       -> "Fett"),
        I18n.entry(EditorMessages.formatting.key).translations(I18nLocale("de") -> "Formatierung"),
        I18n.entry(EditorMessages.insert.key).translations(I18nLocale("de")     -> "Einfügen"),
        I18n
          .entry(EditorMessages.moreTools.key)
          .translations(I18nLocale("de") -> "Weitere Werkzeuge"),
        I18n
          .entry(EditorMessages.closeTools.key)
          .translations(I18nLocale("de") -> "Werkzeuge schließen"),
        I18n.entry(EditorMessages.history.key).translations(I18nLocale("de")  -> "Verlauf"),
        I18n.entry(EditorMessages.editText.key).translations(I18nLocale("de") -> "Text bearbeiten"),
        I18n.entry(EditorMessages.editLink.key).translations(I18nLocale("de") -> "Link bearbeiten"),
        I18n.entry(EditorMessages.address.key).translations(I18nLocale("de")  -> "Adresse"),
        I18n.entry(EditorMessages.title.key).translations(I18nLocale("de")    -> "Titel"),
        I18n.entry(EditorMessages.apply.key).translations(I18nLocale("de")    -> "Übernehmen"),
        I18n.entry(EditorMessages.cancel.key).translations(I18nLocale("de")   -> "Abbrechen"),
        I18n
          .entry(EditorMessages.uploading(0).key)
          .translations(I18nLocale("de") -> "{count} Bilder werden hochgeladen")
      )
    )
  )

  /** The tree's languages: the application's catalogue, or none for an empty locale (1.x mounted no
    * provider then).
    */
  private def runtime(initialLocale: String): I18nRuntime =
    if (initialLocale.nonEmpty) language else I18nRuntime.Identity

  @JSExport def mount(container: dom.Element, initialLocale: String): Unit = {
    dispose()
    mountedSessions = 0
    locale.set(I18nLocale(Option(initialLocale).filter(_.nonEmpty).getOrElse("en")))
    root = UiBrowser.render(container, UiBrowser.environment(runtime(initialLocale)))(
      new EditorFixtureRoot
    )
  }

  @JSExport def mountHydrated(container: dom.Element, initialLocale: String): Unit = {
    dispose()
    mountedSessions = 0
    locale.set(I18nLocale(initialLocale))
    container.innerHTML =
      UiServer.renderToString(UiServer.environment(runtime(initialLocale)))(new EditorFixtureRoot)
    val target = new HydratingRoot(container)
    root = Runtime.mountRoot(
      new EditorFixtureRoot,
      target,
      UiBrowser.environment(runtime(initialLocale))
    )
    target.completeHydration()
  }

  private final class EditorFixtureRoot extends ElementComponent {
    val tagName                  = "main"
    override def compose(): Unit = render(this) {
      viewport {
        control = Editor.editor("body", standalone = true) {
          basePlugin(); headingPlugin(); listPlugin(); linkPlugin(); imagePlugin()
          codePlugin(); horizontalRulePlugin(); tablePlugin()
          Editor.value = "Original text"
          summon[Editor].onNativeSession = Some(value => {
            binding = value; mountedSessions += 1
          })
        }
      }
    }
  }

  @JSExport def setLocale(code: String): Unit = language.setLocale(I18nLocale(code))
  @JSExport def value(): String               = control.valueProperty.get
  @JSExport def selection(): String           = binding.session.selection.toString
  @JSExport def sessions(): Int               = mountedSessions
  @JSExport def pending(count: Int): Unit     =
    control.mediaStatusProperty.set(MediaUploadStatus(pending = count))
  @JSExport def setEditable(value: Boolean): Unit = control.editableProperty.set(value)
  @JSExport def dispose(): Unit                   = {
    if (root != null) { Runtime.unmount(root); root = null }
  }
}
