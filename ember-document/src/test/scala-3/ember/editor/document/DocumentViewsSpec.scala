package ember.editor.document

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.html.RenderProfile
import ember.editor.list.NumberingCommands
import ember.editor.richtext.{Flow, RichText}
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

  private def sorted(html: String): String =
    """style="([^"]*)"""".r.replaceAllIn(
      html,
      found =>
        scala.util.matching.Regex.quoteReplacement(
          "style=\"" + found.group(1).split("; ").sorted.mkString("; ") + "\""
        )
    )

  private def numbered(editor: EditorSession, from: String, to: String): Unit =
    val first = Flow.runs(editor.document, NodeId(from)).toVector.head
    val last  = Flow.runs(editor.document, NodeId(to)).toVector.last
    val end   = editor.document.node(last).collect { case run: TextNode => run.text.length }.get
    editor.update(
      _.select(RangeSelection(Point.textBefore(first, 0), Point.textBefore(last, end))): Unit
    ) shouldBe a[Right[?, ?]]
    editor.dispatch(NumberingCommands.ApplyList, DefaultTemplate.Numbers) shouldBe a[Right[?, ?]]

  it should "label numbered paragraphs, and number them again when an item comes in (WL3)" in {
    val editor = open()
    profile.labels.follow(editor)
    try
      val cursor = new SsrRoot()
      DocumentView.mount(editor, cursor, DocumentViews.of(profile), RenderProfile.Editor): Unit
      numbered(editor, "center", "end")
      val html = cursor.collectHtml()
      html should include("""data-ember-label="1."""")
      html should include("""data-ember-label="3."""")
      // The list lays its paragraphs out itself: a column without padding or markers.
      html should include regex """<ol data-ember-node="[^"]+" style="[^"]*padding-left: 0"""
      val first = Flow.runs(editor.document, NodeId("center")).toVector.head
      editor
        .update(_.select(RangeSelection.caret(Point.textBefore(first, 3))): Unit)
        .shouldBe(a[Right[?, ?]])
      editor.dispatch(RichText.InsertParagraph) shouldBe a[Right[?, ?]]
      val after = cursor.collectHtml()
      after should include("""data-ember-label="4."""")
      // The same page as a fresh one; a changed element lists its new declarations last.
      sorted(after) shouldBe sorted(
        DocumentView.renderToHtml(editor.document, DocumentViews.of(profile), RenderProfile.Editor)
      )
      // The output draws no label and leaves the list to its reader.
      DocumentView.renderToHtml(
        editor.document,
        DocumentViews.of(profile),
        RenderProfile.Content
      ) should not include ("data-ember-label")
    finally profile.labels.unfollow(editor)
  }
