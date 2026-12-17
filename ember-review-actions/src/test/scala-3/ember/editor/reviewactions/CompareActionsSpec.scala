package ember.editor.reviewactions

import ember.editor.actions.ActionText
import ember.editor.clipboard.ClipboardExtension
import ember.editor.core.*
import ember.editor.document.DocumentProfile
import ember.editor.history.{History, HistoryCommands}
import ember.editor.review.*
import ember.editor.richtext.*
import ember.editor.toolbar.*
import org.scalatest.LoneElement
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** Word's Compare group (docs/WORD-LEVEL-PLAN.md, 5.13; WL10, D-WL237): the dialog, the versions it
  * offers, the comparison as one step of the history, and what it refuses.
  */
final class CompareActionsSpec extends AnyFlatSpec with Matchers with LoneElement:

  private val alice = Author("alice", "Alice Example", "AE")

  private def open(text: String): EditorSession =
    val generator = NodeIdGenerator.sequential("g")
    val profile   = new DocumentProfile(
      additions = Vector(
        Review.addition(
          ReviewSettings(
            authors = AuthorProvider.fixed(alice),
            clock = ReviewClock.fixed(Timestamp(1_800_000_000_000L))
          )
        )
      )
    )
    val resolved = ExtensionResolver
      .resolve(
        profile.extensions(generator) ++ Vector(new ClipboardExtension(generator), new History())
      )
      .fold(errors => fail(errors.map(_.render).mkString("; ")), identity)
    val document = profile
      .emptyDocument(resolved.schema, generator)
      .fold(errors => fail(errors.toString), identity)
    val session = EditorSession
      .create(document, resolved, resolved.sessionConfig(errorSink = error => fail(error.render)))
      .fold(error => fail(error.toString), identity)
    val first = session.document.childrenOf(session.document.rootId).head
    session.update(_.select(RangeSelection.caret(Point.childrenBefore(first, 0))): Unit)
    session.dispatch(RichText.InsertText, text).fold(e => fail(e.render), identity)
    session

  private def runs(document: Document): Vector[TextNode] =
    document
      .subtreeOf(document.rootId)
      .flatMap(document.node)
      .collect { case run: TextNode =>
        run
      }
      .toVector

  private def text(document: Document, mark: MarkId): String =
    runs(document).filter(_.marks.contains(mark)).map(_.text).mkString

  "The Compare group" should "compare the document as opened with the document as it is" in {
    val session = open("Der Hund schläft.")
    val group   = new CompareAddition(DocumentVersions.asOpened())
      .groups(session, ActionText.German, () => true)
      .loneElement
    group.label shouldBe "Vergleichen"
    val dialog = group.items.collect { case dialog: ToolbarDialog => dialog }.loneElement
    dialog.label shouldBe "Dokumente vergleichen"
    // The user edits: a word replaced.
    val run = runs(session.document).head
    session.update(
      _.select(RangeSelection(Point.textBefore(run.id, 4), Point.textBefore(run.id, 8))): Unit
    )
    session.dispatch(RichText.InsertText, "Kater").fold(e => fail(e.render), identity)
    val form   = dialog.form().fold(error => fail(error.message), identity)
    val fields = form.sections.loneElement.fields
    fields.collect { case choice: FormField.Choice => choice.options.map(_.label) }.head shouldBe
      Vector("Dieses Dokument, wie geöffnet", "Dieses Dokument, wie es ist")
    form.submit(
      Map("original" -> "as-opened", "revised" -> "current", "label" -> "Bob Beispiel")
    ) shouldBe
      Right(())
    text(session.document, Deleted.markId) shouldBe "Hund"
    text(session.document, Inserted.markId) shouldBe "Kater"
    val author = ReviewOverview.of(session.document).changes.head.change.author
    author.name shouldBe "Bob Beispiel"
    author.initials shouldBe "BB"
    // One step of the history: undo gives the edited document back, without changes.
    session.dispatch(HistoryCommands.Undo, ()).fold(e => fail(e.render), identity)
    Compare.hasChanges(session.document) shouldBe false
    runs(session.document).map(_.text).mkString shouldBe "Der Kater schläft."
  }

  it should "refuse the same version twice and a document with tracked changes" in {
    val session = open("Ein Satz.")
    val actions =
      new CompareActions(session, DocumentVersions.asOpened(), () => alice, ActionText.English)
    actions.compare("current", "current", "").left.map(_.message) shouldBe
      Left("Choose two different documents.")
    session.dispatch(ReviewCommands.SetTracking, true).fold(e => fail(e.render), identity)
    session.dispatch(RichText.InsertText, " Mehr.").fold(e => fail(e.render), identity)
    actions.compare("as-opened", "current", "").left.map(_.message) shouldBe
      Left("The revised document has tracked changes. Accept or reject them first.")
  }

  it should "offer an application's versions first and name the changes after its author" in {
    val session = open("Neu geschrieben.")
    val earlier = open("Alt geschrieben.").document
    val actions = new CompareActions(
      session,
      DocumentVersions.of(DocumentVersion("v1", "Version 1", () => Right(earlier))),
      () => alice,
      ActionText.English
    )
    actions.choices.map(_.id) shouldBe Vector("v1", "current")
    actions.compareForm.submit(Map.empty) shouldBe Right(())
    text(session.document, Deleted.markId) shouldBe "Alt"
    text(session.document, Inserted.markId) shouldBe "Neu"
    ReviewOverview.of(session.document).changes.head.change.author shouldBe alice
    actions.untracked shouldBe empty
  }
