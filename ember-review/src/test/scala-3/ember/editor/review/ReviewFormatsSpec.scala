package ember.editor.review

import ember.editor.clipboard.{ClipboardCommands, DocumentFragment}
import ember.editor.core.*
import ember.editor.html.HtmlExport
import ember.editor.json.DocumentJson
import ember.editor.richtext.*
import ember.editor.table.*
import org.scalatest.LoneElement
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import ReviewTesting.*

/** The review in the formats (docs/WORD-LEVEL-PLAN.md, 5.9): every node, mark and property through
  * Ember JSON and back, `<ins>` and `<del>` in HTML, and a paste with tracking on.
  */
final class ReviewFormatsSpec extends AnyFlatSpec with Matchers with LoneElement:

  private val texts    = Vector("Erster Satz hier.", "Zweiter Satz dort.", "Dritter.")
  private val settings = ReviewSettings()
  private val profile  = ReviewTesting.profile(settings)

  /** A document with every kind of the review in it. */
  private def everything: Document =
    val opened  = open(texts, tracking = true, withTable = true)
    val session = opened.session
    caret(session, "p0-t", 6)
    exec(session, RichText.InsertText, " neu")
    range(session, "p0-t" -> 0, "p0-t" -> 6)
    exec(session, RichText.ToggleMark, StandardMarks.Strong)
    caret(session, "p1-t", 7)
    exec(session, RichText.DeleteBackward)
    exec(session, RichText.InsertParagraph)
    atStart(session, "p2")
    exec(session, RichText.DeleteBackward)
    exec(session, RichText.SetHeading, HeadingLevel.fromInt(2))
    caret(session, "q00-t", 1)
    exec(session, TableCommands.InsertRow, RowPosition.Below)
    caret(session, "q10-t", 1)
    exec(session, TableCommands.DeleteRow)
    range(session, "p1-t" -> 0, "p1-t" -> 3)
    exec(session, ReviewCommands.AddComment, "Eine Frage\nin zwei Zeilen")
    val thread = CommentsNode.threads(session.document).loneElement.id
    opened.who.current = bob
    exec(session, ReviewCommands.Reply, (thread, "Antwort"))
    exec(session, ReviewCommands.ResolveThread, thread)
    session.document

  "Ember JSON" should "carry every node, mark and property of the review" in {
    val document = everything
    val marks    = document.nodes.collect { case marked: MarkedNode => marked.marks.marks }.flatten
    val formats  = document.nodes.collect { case formatted: FormattedNode =>
      formatted.format.properties
    }.flatten
    marks.map(_.markId).toSet should contain allOf (
      Inserted.markId,
      Deleted.markId,
      Reformatted.markId,
      CommentRefs.markId
    )
    formats.map(_.propertyId).toSet should contain allOf (
      ParagraphInserted.propertyId,
      ParagraphDeleted.propertyId,
      FormatChanged.propertyId,
      RowInserted.propertyId,
      RowDeleted.propertyId
    )
    val json = DocumentJson
      .encodeToString(document, profile.json)
      .fold(errors => fail(errors.map(_.message).mkString("; ")), identity)
    json should include("ember.review.track-changes/1")
    val back = DocumentJson
      .decodeString(json, document.schema, profile.json)
      .fold(errors => fail(errors.map(_.message).mkString("; ")), _.document)
    back shouldBe document
    DocumentJson.encodeToString(back, profile.json) shouldBe Right(json)
  }

  it should "refuse a change without an author" in {
    val document = everything
    val json     = DocumentJson
      .encodeToString(document, profile.json)
      .fold(errors => fail(errors.map(_.message).mkString("; ")), identity)
    val broken = json.replaceFirst("\"author\":\\{\"id\":\"alice\"", "\"author\":{\"id\":\"\"")
    broken should not be json
    DocumentJson.decodeString(broken, document.schema, profile.json).isLeft shouldBe true
  }

  "HTML" should "wrap inserted text in ins and deleted text in del" in {
    val opened = open(texts, tracking = true)
    caret(opened.session, "p0-t", 6)
    exec(opened.session, RichText.InsertText, " neu")
    range(opened.session, "p1-t" -> 0, "p1-t" -> 7)
    exec(opened.session, RichText.DeleteBackward)
    val html = HtmlExport
      .render(opened.session.document, profile.html)
      .getOrElse(fail("a node without a shape"))
    html should include("<ins> neu</ins>")
    html should include("<del>Zweiter</del>")
    html should not include "track-changes"
  }

  "Paste with tracking on" should "mark what it brings and keep what it replaces" in {
    def steps(session: EditorSession): Unit =
      range(session, "p2-t" -> 0, "p2-t" -> 7)
      val fragment = DocumentFragment
        .extract(session.document, session.selection.get)
        .fold(error => fail(error.message), identity)
      range(session, "p0-t" -> 7, "p0-t" -> 11)
      exec(session, ClipboardCommands.Paste, fragment)
    val plain   = open(texts, tracking = false)
    val tracked = open(texts, tracking = true)
    steps(plain.session)
    steps(tracked.session)
    text(tracked.session.document) shouldBe text(plain.session.document)
    text(tracked.session.document, accepted = false) shouldBe texts.mkString("", "\n", "\n")
    deletedText(tracked.session.document) shouldBe "Satz"
    insertedText(tracked.session.document) shouldBe "Dritter"
    exec(tracked.session, ReviewCommands.AcceptAll)
    shape(tracked.session.document) shouldBe shape(plain.session.document)
  }

  it should "mark pasted paragraphs as inserted, and reject to the original" in {
    def steps(session: EditorSession): Unit =
      range(session, "p1-t" -> 8, "p2-t" -> 3)
      val fragment = DocumentFragment
        .extract(session.document, session.selection.get)
        .fold(error => fail(error.message), identity)
      caret(session, "p0-t", 6)
      exec(session, ClipboardCommands.Paste, fragment)
    val plain    = open(texts, tracking = false)
    val accepted = open(texts, tracking = true)
    val rejected = open(texts, tracking = true)
    steps(plain.session)
    steps(accepted.session)
    steps(rejected.session)
    text(accepted.session.document) shouldBe text(plain.session.document)
    exec(accepted.session, ReviewCommands.AcceptAll)
    exec(rejected.session, ReviewCommands.RejectAll)
    shape(accepted.session.document) shouldBe shape(plain.session.document)
    text(rejected.session.document) shouldBe texts.mkString("", "\n", "\n")
  }

  "A page break typed with tracking on" should "be marked as an inserted unit" in {
    val opened = open(texts, tracking = true)
    caret(opened.session, "p0-t", 6)
    exec(opened.session, RichText.InsertBreak, BreakKind.Page)
    text(opened.session.document, accepted = false) shouldBe texts.mkString("", "\n", "\n")
    exec(opened.session, ReviewCommands.RejectAll)
    text(opened.session.document) shouldBe texts.mkString("", "\n", "\n")
  }

  "A horizontal line typed with tracking on" should "be marked inserted, or refused" in {
    val opened = open(texts, tracking = true)
    caret(opened.session, "p0-t", 6)
    val handled = !attempt(opened.session, RichText.InsertThematicBreak, ())
    if handled then
      exec(opened.session, ReviewCommands.RejectAll)
      shape(opened.session.document) shouldBe shape(open(texts, tracking = false).session.document)
  }
