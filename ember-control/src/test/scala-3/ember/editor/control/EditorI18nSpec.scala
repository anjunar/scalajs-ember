package ember.editor.control

import com.anjunar.scalaee.ui.component.{AbstractCustomComponent, Runtime}
import com.anjunar.scalaee.ui.dsl.DslLayer.render
import com.anjunar.scalaee.ui.html.ElementComponent
import com.anjunar.scalaee.ui.i18n.{I18n, I18nLocale, I18nResolver, I18nRuntime, MessageCatalog}
import com.anjunar.scalaee.ui.ssr.{SsrRoot, UiServer}
import com.anjunar.scalaee.property.Property
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

final class EditorI18nSpec extends AnyFlatSpec with Matchers {
  private def runtime(): I18nRuntime = I18nRuntime(
    Property(I18nLocale.En),
    I18nResolver(
      MessageCatalog(
        I18n.entry(EditorMessages.view.key).translations(I18nLocale("de")     -> "Ansicht"),
        I18n.entry(EditorMessages.edit.key).translations(I18nLocale("de")     -> "Bearbeiten"),
        I18n.entry(EditorMessages.visual.key).translations(I18nLocale("de")   -> "Visuell"),
        I18n.entry(EditorMessages.readonly.key).translations(I18nLocale("de") -> "Lesemodus"),
        I18n.entry(EditorMessages.toolbar.key).translations(I18nLocale("de")  -> "Werkzeugleiste"),
        I18n
          .entry(EditorMessages.uploading(0).key)
          .translations(I18nLocale("de") -> "{count} Bilder werden hochgeladen"),
        I18n.entry(EditorMessages.address.key).translations(I18nLocale("de") -> "Adresse"),
        I18n.entry(EditorMessages.apply.key).translations(I18nLocale("de")   -> "Übernehmen"),
        I18n.entry(EditorMessages.cancel.key).translations(I18nLocale("de")  -> "Abbrechen")
      )
    )
  )

  "Editor messages" should "fall back to English without an application runtime" in {
    val labels = EditorText(new AbstractCustomComponent {})
    labels.now(EditorMessages.undo) shouldBe "Undo"
    labels.now(EditorMessages.uploading(3)) shouldBe "Uploading 3 image(s)…"
    labels.now(EditorMessages.markdownFallback("Unsupported content")) shouldBe
      "Markdown view: Unsupported content"
  }

  it should "translate server-rendered controls and pending counts without changing Markdown" in {
    val language        = runtime()
    val server          = new SsrRoot()
    var control: Editor = null
    val root            = Runtime.mountRoot(
      new ElementComponent {
        val tagName                                = "main"
        override def compose(): Unit = render(this) {
          control = Editor.editor("body", standalone = true) {
            Editor.value = "**Keep this**"
            Editor.markdownMode = true
          }
        }
      },
      server, UiServer.environment(language)
    )
    try {
      control.mediaStatusProperty.set(MediaUploadStatus(pending = 2))
      server.collectHtml() should include("Uploading 2 image(s)…")
      server.collectHtml() should include(">Edit</option>")
      language.setLocale(I18nLocale("de"))
      val translated = server.collectHtml()
      translated should include(">Bearbeiten</option>")
      translated should include(">Lesemodus</option>")
      translated should include(">Ansicht</span>")
      translated should include("aria-label=\"Werkzeugleiste\"")
      translated should include("2 Bilder werden hochgeladen")
      control.valueProperty.get shouldBe "**Keep this**"
      control.mediaStatusProperty.set(MediaUploadStatus(pending = 4))
      server.collectHtml() should include("4 Bilder werden hochgeladen")
    } finally Runtime.unmount(root)
    // Locale subscriptions belong to mounted components.
    language.setLocale(I18nLocale.En)
    server.collectHtml() shouldBe ""
  }

  it should "keep explicit application mode labels" in {
    val language = runtime()
    language.setLocale(I18nLocale("de"))
    val html = UiServer.renderToString(UiServer.environment(language)) {
      new ElementComponent {
        val tagName                                = "main"
        override def compose(): Unit = render(this) {
          Editor.editor("body", standalone = true) {
            Editor.readonlyLabel = "Application preview"
          }
        }
      }
    }
    html should include(">Application preview</a>")
    html should not include ">Lesemodus</a>"
  }

  it should "translate a detached dialog through its owner and retain field values" in {
    val language = runtime()
    val server   = new SsrRoot()
    val form     = new EditorDialogForm(
      new EditorText(language),
      Vector(EditorMessages.address -> "https://example.test/?x=<value>"),
      _ => Right(()),
      None,
      () => ()
    )
    Runtime.mountRoot(form, server, UiServer.environment())
    try {
      server.collectHtml() should include(">Apply</button>")
      language.setLocale(I18nLocale("de"))
      val html = server.collectHtml()
      html should include("<label>Adresse<input")
      html should include(">Übernehmen</button>")
      html should include(">Abbrechen</button>")
      html should include("https://example.test/?x=&lt;value>")
    } finally Runtime.unmount(form)
  }
}
