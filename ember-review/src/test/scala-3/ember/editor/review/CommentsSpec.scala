package ember.editor.review

import ember.editor.core.*
import ember.editor.history.HistoryCommands
import ember.editor.richtext.*
import org.scalatest.LoneElement
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import ReviewTesting.*

/** Comments (docs/WORD-LEVEL-PLAN.md, 5.9; D-WL197): threads in the head, their ranges a mark on
  * the text, the commands of a thread, and a thread that goes with its text.
  */
final class CommentsSpec extends AnyFlatSpec with Matchers with LoneElement:

  private val texts = Vector("Erster Satz hier.", "Zweiter Satz dort.", "Dritter.")

  private def threads(document: DocumentRead): Vector[CommentThreadNode] =
    CommentsNode.threads(document)

  private def commented(document: DocumentRead, thread: NodeId): String =
    runs(document)
      .filter(run => ReviewMarks.comments(run.marks).contains(thread))
      .map(_.text)
      .mkString

  private def commentText(document: DocumentRead, comment: NodeId): String =
    document
      .childrenOf(comment)
      .map(block =>
        document
          .childrenOf(block)
          .flatMap(document.node)
          .collect { case run: TextNode =>
            run.text
          }
          .mkString
      )
      .mkString("\n")

  private def comments(document: DocumentRead, thread: NodeId): Vector[CommentNode] =
    document.childrenOf(thread).flatMap(document.node).collect { case comment: CommentNode =>
      comment
    }

  "A new comment" should "start a thread in the head and mark its range" in {
    val opened = open(texts, tracking = false)
    range(opened.session, "p0-t" -> 7, "p0-t" -> 11)
    exec(opened.session, ReviewCommands.AddComment, "Warum Satz?\nZweite Zeile")
    val document = opened.session.document
    val thread   = threads(document).loneElement
    commented(document, thread.id) shouldBe "Satz"
    val first = comments(document, thread.id).loneElement
    first.author shouldBe alice
    first.at shouldBe Some(Timestamp(1_800_000_000_000L))
    commentText(document, first.id) shouldBe "Warum Satz?\nZweite Zeile"
    document.parentOf(CommentsNode.fixedId) shouldBe Some(head)
    // A comment changes the original of nothing: no change is recorded for it.
    changeIds(document) shouldBe empty
  }

  it should "take one character at a caret" in {
    val opened = open(texts, tracking = false)
    caret(opened.session, "p1-t", 7)
    exec(opened.session, ReviewCommands.AddComment, "hier")
    val thread = threads(opened.session.document).loneElement
    commented(opened.session.document, thread.id) shouldBe "r"
    atStart(opened.session, "p2")
    exec(opened.session, ReviewCommands.AddComment, "am Anfang")
    val second = threads(opened.session.document).last
    commented(opened.session.document, second.id) shouldBe "D"
  }

  it should "let ranges overlap" in {
    val opened = open(texts, tracking = false)
    range(opened.session, "p0-t" -> 0, "p0-t" -> 11)
    exec(opened.session, ReviewCommands.AddComment, "eins")
    inBlock(opened.session, "p0", 7, 17)
    exec(opened.session, ReviewCommands.AddComment, "zwei")
    val document     = opened.session.document
    val Vector(a, b) = threads(document)
    commented(document, a.id) shouldBe "Erster Satz"
    commented(document, b.id) shouldBe "Satz hier."
    runs(document).exists(run => ReviewMarks.comments(run.marks) == Set(a.id, b.id)) shouldBe true
  }

  "A thread" should "take replies, edits, resolving and reopening" in {
    val opened = open(texts, tracking = false)
    range(opened.session, "p0-t" -> 0, "p0-t" -> 6)
    exec(opened.session, ReviewCommands.AddComment, "Frage")
    val thread = threads(opened.session.document).loneElement.id
    opened.who.current = bob
    exec(opened.session, ReviewCommands.Reply, (thread, "Antwort"))
    val Vector(first, reply) = comments(opened.session.document, thread)
    reply.author shouldBe bob
    commentText(opened.session.document, reply.id) shouldBe "Antwort"
    exec(opened.session, ReviewCommands.EditComment, (reply.id, "Bessere Antwort\nmit Zeile"))
    commentText(opened.session.document, reply.id) shouldBe "Bessere Antwort\nmit Zeile"
    comments(opened.session.document, thread).map(_.author) shouldBe Vector(alice, bob)
    exec(opened.session, ReviewCommands.ResolveThread, thread)
    threads(opened.session.document).loneElement.resolved shouldBe true
    exec(opened.session, ReviewCommands.ReopenThread, thread)
    threads(opened.session.document).loneElement.resolved shouldBe false
    exec(opened.session, ReviewCommands.DeleteComment, reply.id)
    comments(opened.session.document, thread).map(_.id) shouldBe Vector(first.id)
  }

  it should "go with its first comment, and its range with it" in {
    val opened = open(texts, tracking = false)
    range(opened.session, "p0-t" -> 0, "p0-t" -> 6)
    exec(opened.session, ReviewCommands.AddComment, "Frage")
    val thread = threads(opened.session.document).loneElement
    exec(opened.session, ReviewCommands.DeleteComment, thread.children.head)
    threads(opened.session.document) shouldBe empty
    runs(opened.session.document).forall(run => ReviewMarks.comments(run.marks).isEmpty) shouldBe
      true
    text(opened.session.document) shouldBe texts.mkString("", "\n", "\n")
  }

  it should "go when its text goes with tracking off, and come back with undo" in {
    val opened = open(texts, tracking = false)
    range(opened.session, "p1-t" -> 8, "p1-t" -> 12)
    exec(opened.session, ReviewCommands.AddComment, "Satz?")
    val withThread = opened.session.document
    inBlock(opened.session, "p1", 7, 13)
    exec(opened.session, RichText.DeleteBackward)
    threads(opened.session.document) shouldBe empty
    exec(opened.session, HistoryCommands.Undo)
    threads(opened.session.document).map(_.id) shouldBe threads(withThread).map(_.id)
    commented(opened.session.document, threads(withThread).head.id) shouldBe "Satz"
  }

  it should "stay while its text is only marked deleted, and go when that is accepted" in {
    val opened = open(texts, tracking = true)
    range(opened.session, "p1-t" -> 8, "p1-t" -> 12)
    exec(opened.session, ReviewCommands.AddComment, "Satz?")
    inBlock(opened.session, "p1", 7, 13)
    exec(opened.session, RichText.DeleteBackward)
    threads(opened.session.document) should have size 1
    exec(opened.session, ReviewCommands.AcceptAll)
    threads(opened.session.document) shouldBe empty
  }

  it should "stay when only part of its text goes" in {
    val opened = open(texts, tracking = false)
    range(opened.session, "p1-t" -> 8, "p1-t" -> 12)
    exec(opened.session, ReviewCommands.AddComment, "Satz?")
    inBlock(opened.session, "p1", 8, 10)
    exec(opened.session, RichText.DeleteBackward)
    commented(opened.session.document, threads(opened.session.document).loneElement.id) shouldBe
      "tz"
  }

  "Typing in a commented stretch" should "extend the range inside it and not at its ends" in {
    val opened = open(texts, tracking = false)
    range(opened.session, "p0-t" -> 7, "p0-t" -> 11)
    exec(opened.session, ReviewCommands.AddComment, "Satz")
    val thread = threads(opened.session.document).loneElement.id
    val inside = runs(opened.session.document)
      .find(run => ReviewMarks.comments(run.marks).nonEmpty)
      .get
    caret(opened.session, inside.id.value, 2)
    exec(opened.session, RichText.InsertText, "x")
    commented(opened.session.document, thread) shouldBe "Saxtz"
    val after = runs(opened.session.document)
      .find(run => ReviewMarks.comments(run.marks).nonEmpty)
      .get
    caret(opened.session, after.id.value, after.text.length)
    exec(opened.session, RichText.InsertText, "!")
    commented(opened.session.document, thread) shouldBe "Saxtz"
  }

  "Editing a comment's text" should "never be tracked" in {
    val opened = open(texts, tracking = true)
    range(opened.session, "p0-t" -> 0, "p0-t" -> 6)
    exec(opened.session, ReviewCommands.AddComment, "Frage")
    val thread  = threads(opened.session.document).loneElement
    val comment = thread.children.head
    val block   = opened.session.document.childrenOf(comment).head
    val run     = opened.session.document.childrenOf(block).head
    caret(opened.session, run.value, 5)
    exec(opened.session, RichText.InsertText, "n")
    exec(opened.session, RichText.DeleteBackward)
    exec(opened.session, RichText.DeleteBackward)
    commentText(opened.session.document, comment) shouldBe "Frag"
    changeIds(opened.session.document) shouldBe empty
  }
