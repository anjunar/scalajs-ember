package ember.editor.document

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.html.RenderProfile
import ember.editor.ui.DocumentView
import com.anjunar.scalaee.ui.ssr.SsrRoot
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** The Word profile's views in the projection, without a browser: what the editor writes, and that
  * a change of a style reaches every paragraph that shows it. The browser suite of
  * `ember-integration` checks the computed styles in three engines (`document.spec.mjs`).
  */
final class DocumentViewsSpec extends AnyFlatSpec with Matchers:

  private val profile = new DocumentProfile()

  private def open(): EditorSession =
    val resolved = ExtensionResolver
      .resolve(profile.extensions(NodeIdGenerator.sequential("g")))
      .getOrElse(fail("extensions"))
    EditorSession
      .create(
        DocumentSample.document(resolved.schema),
        resolved,
        resolved.sessionConfig(errorSink = error => fail(error.render))
      )
      .getOrElse(fail("session"))

  "The editor" should "write the sample as the HTML output writes it, in the editor's profile" in {
    val editor = open()
    val cursor = new SsrRoot()
    DocumentView.mount(editor, cursor, DocumentViews.of(profile), RenderProfile.Editor): Unit
    cursor.collectHtml() shouldBe DocumentView.renderToHtml(
      editor.document,
      DocumentViews.of(profile),
      RenderProfile.Editor
    )
    cursor.collectHtml() should include("display: flex")
    // An editable text block keeps its white space and its presentation both.
    cursor.collectHtml() should include(
      """<p data-ember-node="center" style="white-space: pre-wrap; text-align: center"""
    )
  }

  it should "redraw every paragraph a changed style reaches" in {
    val editor = open()
    val cursor = new SsrRoot()
    DocumentView.mount(editor, cursor, DocumentViews.of(profile), RenderProfile.Editor): Unit
    cursor.collectHtml() should not include ("font-size: 20pt")
    val normal = StyleSheet.of(editor.document).style(DefaultTemplate.Normal).get
    editor.dispatch(
      FormatCommands.ModifyStyle,
      normal.copy(format = normal.format.copy(marks = normal.format.marks + FontSize.points(20)))
    ) shouldBe a[Right[?, ?]]
    val html = cursor.collectHtml()
    html should include("font-size: 20pt")
    html shouldBe DocumentView.renderToHtml(
      editor.document,
      DocumentViews.of(profile),
      RenderProfile.Editor
    )
  }
