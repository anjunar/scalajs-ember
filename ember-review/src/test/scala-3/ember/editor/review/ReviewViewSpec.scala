package ember.editor.review

import ember.editor.core.*
import ember.editor.decoration.*
import ember.editor.richtext.*
import org.scalatest.LoneElement
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import ReviewTesting.*

/** What the views show of the review (docs/WORD-LEVEL-PLAN.md, 5.9; D-WL200, D-WL201): the
  * displays, the overview the pane lists and the decorations the painters draw.
  */
final class ReviewViewSpec extends AnyFlatSpec with Matchers with LoneElement:

  private val texts = Vector("Ein Satz hier.", "Noch einer.")

  // Alice deletes "Satz ", Bob types "Wort " in its place, Alice comments on "hier".
  private def edited(): Opened =
    val opened = open(texts, tracking = true)
    range(opened.session, "p0-t" -> 4, "p0-t" -> 9)
    exec(opened.session, RichText.DeleteBackward)
    opened.who.current = bob
    exec(opened.session, RichText.InsertText, "Wort ")
    opened

  private def runText(document: DocumentRead, point: Point): String = point match
    case Point.Text(run, offset, _) =>
      document.node(run).collect { case text: TextNode => text.text.take(offset) }.getOrElse("?")
    case other => other.toString

  "A display" should "hide deleted runs in the final text and inserted ones in the original" in {
    val document = edited().session.document
    val marks    = runs(document).map(run => run.text -> run.marks).toMap
    ReviewDisplay.AllMarkup.hides(marks("Satz ")) shouldBe false
    ReviewDisplay.SimpleMarkup.hides(marks("Satz ")) shouldBe true
    ReviewDisplay.Final.hides(marks("Satz ")) shouldBe true
    ReviewDisplay.Final.hides(marks("Wort ")) shouldBe false
    ReviewDisplay.Original.hides(marks("Wort ")) shouldBe true
    ReviewDisplay.Original.hides(marks("Satz ")) shouldBe false
    ReviewDisplay.values.map(display => ReviewDisplay.of(display.key)) shouldBe
      ReviewDisplay.values.map(Some(_))
  }

  it should "show a caret in hidden text beside it, in the nearest shown run" in {
    val document = edited().session.document
    val deleted  = runs(document).find(_.text == "Satz ").get
    val inserted = runs(document).find(_.text == "Wort ").get
    val inside   = Point.textBefore(deleted.id, 2)
    ReviewDisplay.shownPoint(document, inside, ReviewDisplay.AllMarkup) shouldBe inside
    // The end of the nearest run before it that the display shows.
    def expected(run: TextNode, display: ReviewDisplay) =
      val all = runs(document)
      all.take(all.indexWhere(_.id == run.id)).findLast(text => !display.hides(text.marks)).get
    val shown = ReviewDisplay.shownPoint(document, inside, ReviewDisplay.Final)
    shown shouldBe Point.textBefore(
      expected(deleted, ReviewDisplay.Final).id,
      expected(deleted, ReviewDisplay.Final).text.length
    )
    val atInsert = ReviewDisplay.shownPoint(
      document,
      Point.textBefore(inserted.id, 3),
      ReviewDisplay.Original
    )
    val before = expected(inserted, ReviewDisplay.Original)
    atInsert shouldBe Point.textBefore(before.id, before.text.length)
    runText(document, atInsert) shouldBe before.text
  }

  "The overview" should "list each change with its author, kinds and text, in document order" in {
    val opened = edited()
    caret(opened.session, "p1-t", 4)
    exec(opened.session, RichText.InsertParagraph)
    val overview = ReviewOverview.of(opened.session.document)
    val listed   = overview.changes.map(entry => (entry.change.author.id, entry.kinds, entry.text))
    listed.take(2) should contain theSameElementsAs Vector(
      ("alice", Vector(ChangeKind.Deletion), "Satz "),
      ("bob", Vector(ChangeKind.Insertion), "Wort ")
    )
    listed.drop(2) shouldBe Vector(("bob", Vector(ChangeKind.ParagraphInsertion), "¶"))
    overview.authors.map(_.id).toSet shouldBe Set("alice", "bob")
    val document = opened.session.document
    val first    = overview.changes.find(_.change.author == alice).get
    ReviewFlow.pieces(document, first.start, first.end).collect { case Piece.Chars(run, from, to) =>
      run.text.substring(from, to)
    } shouldBe Vector("Satz ")
  }

  it should "list threads with their comments and the text they discuss" in {
    val opened = open(texts, tracking = false)
    range(opened.session, "p1-t" -> 5, "p1-t" -> 10)
    exec(opened.session, ReviewCommands.AddComment, "Warum?")
    val thread = CommentsNode.threads(opened.session.document).loneElement
    opened.who.current = bob
    exec(opened.session, ReviewCommands.Reply, (thread.id, "Darum.\nZweite Zeile"))
    val entry = ReviewOverview.of(opened.session.document).threads.loneElement
    entry.quoted shouldBe "einer"
    entry.resolved shouldBe false
    entry.comments.map(comment => (comment.author.id, comment.text)) shouldBe
      Vector("alice" -> "Warum?", "bob" -> "Darum.\nZweite Zeile")
    entry.range shouldBe defined
    ReviewOverview.of(opened.session.document).changes shouldBe empty
  }

  "The decorations" should "mark changes in their authors' colours and bar the changed blocks" in {
    val opened = edited()
    val layer  = DecorationLayer.attach(opened.session)
    val source = new ReviewDecorations()
    layer.add(source): Unit
    val document = opened.session.document
    val styles   = layer.current.inline.map(_.style.name).toSet
    styles shouldBe Set(
      ReviewDecorations.deletedStyle(source.colourOf(alice)).name,
      ReviewDecorations.insertedStyle(source.colourOf(bob)).name
    )
    source.colourOf(alice) should not be source.colourOf(bob)
    layer.current.decorations.collect { case margin: Decoration.Margin => margin.anchor } shouldBe
      Vector(NodeId("p0"))
    // Simple markup: no colours, the bar stays.
    source.display = ReviewDisplay.SimpleMarkup
    layer.current.inline shouldBe empty
    layer.current.decorations.collect { case margin: Decoration.Margin => margin.anchor } shouldBe
      Vector(NodeId("p0"))
    // Final: nothing.
    source.display = ReviewDisplay.Final
    layer.current.isEmpty shouldBe true
    source.display = ReviewDisplay.AllMarkup
    // An edit in the other paragraph adds its bar and keeps the first.
    caret(opened.session, "p1-t", 4)
    exec(opened.session, RichText.InsertText, "x")
    layer.current.decorations.collect { case margin: Decoration.Margin =>
      margin.anchor
    }.toSet shouldBe
      Set(NodeId("p0"), NodeId("p1"))
    // Accepting everything leaves no decoration.
    exec(opened.session, ReviewCommands.AcceptAll)
    layer.current.isEmpty shouldBe true
    document should not be theSameInstanceAs(opened.session.document)
  }

  it should "highlight the ranges of open threads only" in {
    val opened = open(texts, tracking = false)
    val layer  = DecorationLayer.attach(opened.session)
    layer.add(new ReviewDecorations()): Unit
    range(opened.session, "p1-t" -> 5, "p1-t" -> 10)
    exec(opened.session, ReviewCommands.AddComment, "Warum?")
    layer.current.inline.map(_.style).distinct shouldBe Vector(ReviewDecorations.Comment)
    layer.current.decorations.collect { case margin: Decoration.Margin => margin } shouldBe empty
    val thread = CommentsNode.threads(opened.session.document).loneElement
    exec(opened.session, ReviewCommands.ResolveThread, thread.id)
    layer.current.isEmpty shouldBe true
    exec(opened.session, ReviewCommands.ReopenThread, thread.id)
    layer.current.inline.map(_.style).distinct shouldBe Vector(ReviewDecorations.Comment)
  }

  it should "give each author the colour they were first seen with" in {
    val source = new ReviewDecorations()
    source.colourOf(bob) shouldBe 0
    source.colourOf(alice) shouldBe 1
    source.colourOf(bob) shouldBe 0
    ReviewDecorations.insertedStyle(9).name shouldBe "ember-review-ins-1"
    DecorationStyle.validName(ReviewDecorations.deletedStyle(3).name) shouldBe true
  }
