package ember.editor.standard.stories

import ember.editor.core.*
import ember.editor.richtext.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** The rich-text commands on a document with notes and a head (docs/WORD-LEVEL-PLAN.md, 5.2.1):
  * each case is a behaviour that follows from "a note is one unit of its paragraph and a story of
  * its own", and that 2.x could not have, because its text walks went through every run of the
  * document in document order.
  */
final class StoryEditingSpec extends AnyFlatSpec with Matchers:

  private def id(value: String): NodeId = NodeId(value)

  private final class Fixture(build: (Schema, NodeIdGenerator) => Document = StorySession.sample):
    val stories: StorySession  = new StorySession(build)
    val session: EditorSession = stories.session
    val start: Document        = session.document

    def document: Document = session.document

    private def ok[A](result: Either[UpdateError, A]): A = result match
      case Right(value) => value
      case Left(error)  => fail(error.render)

    def caret(node: String, offset: Int): Unit =
      ok(
        session.update(_.select(RangeSelection.caret(Point.textBefore(id(node), offset))): Unit)
      ): Unit

    def select(anchor: Point, focus: Point): Unit =
      ok(session.update(_.select(RangeSelection(anchor, focus)): Unit)): Unit

    def run[A](command: EditorCommand[A], payload: A): DispatchOutcome =
      val outcome = ok(session.dispatch(command, payload))
      valid()
      outcome

    def run(command: EditorCommand[Unit]): DispatchOutcome = run(command, ())

    /** The document as [[Document.build]] sees it: every rule, head included. */
    def valid(): Unit =
      Document.build(
        stories.schema,
        document.rootId,
        document.nodes.toVector,
        document.headId
      ) match
        case Right(rebuilt)   => rebuilt shouldBe document
        case Left(violations) => fail(violations.map(_.render).mkString("; "))

    def text(node: String): String =
      document
        .node(id(node))
        .collect { case run: TextNode => run.text }
        .getOrElse(fail(s"no run $node"))

    def marks(node: String): MarkSet =
      document
        .node(id(node))
        .collect { case run: TextNode => run.marks }
        .getOrElse(fail(s"no run $node"))

    def children(node: String): Vector[String] = document.childrenOf(id(node)).map(_.value)

    def has(node: String): Boolean = document.contains(id(node))

    def caretNow: Option[(String, Int)] =
      session.selection
        .collect { case range: RangeSelection if range.isCollapsed => range.focus }
        .collect { case Point.Text(node, offset, _) => (node.value, offset) }

    /** The text of a story's flow, block by block. */
    def story(top: String): Vector[String] =
      Flow.blocks(document, id(top)).toVector.map { block =>
        Flow
          .runs(document, block)
          .flatMap(document.node)
          .collect { case run: TextNode => run.text }
          .mkString
      }

    def under(top: String): Vector[EditorNode] =
      document.subtreeOf(id(top)).flatMap(document.node).toVector

  private val strong = MarkSet.of(StandardMarks.Strong)

  // ---------------------------------------------------------------------------------------
  // A note is one unit of its paragraph
  // ---------------------------------------------------------------------------------------

  "Backspace right behind a note" should "take the note as a whole and no character" in {
    val f = new Fixture
    f.caret("b", 0)
    f.run(RichText.DeleteBackward)

    f.has("n1") shouldBe false
    f.has("n1a-t") shouldBe false
    f.has("n1b") shouldBe false
    // The two runs around the note have grown together.
    f.children("p1") shouldBe Vector("a")
    f.text("a") shouldBe "Erster Satz und weiter."
    f.caretNow shouldBe Some(("a", 11))
  }

  "Delete right before a note" should "take the note as a whole and no character" in {
    val f = new Fixture
    f.caret("a", 11)
    f.run(RichText.DeleteForward)

    f.has("n1") shouldBe false
    f.children("p1") shouldBe Vector("a")
    f.text("a") shouldBe "Erster Satz und weiter."
    f.caretNow shouldBe Some(("a", 11))
  }

  "A range deleted across a note" should "take the note with the text" in {
    val f = new Fixture
    f.select(Point.textBefore(id("a"), 7), Point.textBefore(id("b"), 4))
    f.run(RichText.DeleteBackward)

    f.has("n1") shouldBe false
    f.story("root") shouldBe Vector("Titel", "Erster  weiter.", "Zweiter Absatz", "Dritter Absatz.")
  }

  "Enter in front of a note" should "take the note to the new paragraph with the rest of the line" in {
    val f = new Fixture
    f.caret("a", 6)
    f.run(RichText.InsertParagraph)

    f.children("p1") shouldBe Vector("a")
    f.text("a") shouldBe "Erster"
    val created = f.children("root")(2)
    f.children(created).drop(1) shouldBe Vector("n1", "b")
    f.under("n1") shouldBe f.start.subtreeOf(id("n1")).flatMap(f.start.node).toVector
    f.caretNow shouldBe Some((f.children(created).head, 0))
  }

  "Backspace at the start of the paragraph behind one that ends with a note" should
    "join the two and keep the note" in {
      val f = new Fixture
      f.caret("p3-t", 0)
      f.run(RichText.DeleteBackward)

      f.has("p3") shouldBe false
      f.children("p2") shouldBe Vector("c", "d", "n2", "p3-t")
      f.story("root") shouldBe Vector(
        "Titel",
        "Erster Satz und weiter.",
        "Zweiter AbsatzDritter Absatz."
      )
      // The caret stands where the joined text begins: behind the note, not at the end of the
      // run in front of it (F-WL1-7 of docs/WORD-LEVEL-PLAN.md).
      f.caretNow shouldBe Some(("p3-t", 0))
    }

  // ---------------------------------------------------------------------------------------
  // A note is a story of its own
  // ---------------------------------------------------------------------------------------

  "Backspace at the start of a note" should "do nothing" in {
    val f = new Fixture
    f.caret("n1a-t", 0)
    f.run(RichText.DeleteBackward)
    f.document shouldBe f.start
  }

  "Delete at the end of a note" should "do nothing" in {
    val f = new Fixture
    f.caret("n1b-t", 28)
    f.run(RichText.DeleteForward)
    f.document shouldBe f.start
  }

  "Backspace at the start of a note's second paragraph" should "join inside the note" in {
    val f = new Fixture
    f.caret("n1b-t", 0)
    f.run(RichText.DeleteBackward)

    f.children("n1") shouldBe Vector("n1a")
    f.story("n1") shouldBe Vector("Erste Fussnote, erster Absatz.Zweiter Absatz der Fussnote.")
    f.under("root")
      .filterNot(node =>
        f.document.ancestorsOf(node.id).contains(id("n1")) || node.id == id("n1")
      ) shouldBe
      f.start
        .subtreeOf(id("root"))
        .flatMap(f.start.node)
        .toVector
        .filterNot(node => f.start.ancestorsOf(node.id).contains(id("n1")) || node.id == id("n1"))
  }

  "Delete at the end of the body" should "not reach the head" in {
    val f = new Fixture
    f.caret("p3-t", 15)
    f.run(RichText.DeleteForward)
    f.document shouldBe f.start
  }

  "A note emptied by a range" should "keep a block to write in" in {
    val f = new Fixture
    f.select(Point.textBefore(id("n1a-t"), 0), Point.textBefore(id("n1b-t"), 28))
    f.run(RichText.DeleteBackward)

    f.has("n1") shouldBe true
    f.story("n1") shouldBe Vector("")
    f.children("p1") shouldBe Vector("a", "n1", "b")
  }

  // ---------------------------------------------------------------------------------------
  // Marks
  // ---------------------------------------------------------------------------------------

  "A mark over a stretch of the body" should "not reach into the notes anchored in it" in {
    val f = new Fixture
    f.select(Point.textBefore(id("a"), 0), Point.textBefore(id("p3-t"), 15))
    RangeFormatting.activeMarks(f.session.state) shouldBe MarkSet.empty
    RangeFormatting
      .runsIn(f.document, f.session.selection.collect { case r: RangeSelection => r }.get)
      .map(_.id.value) shouldBe Vector("a", "b", "c", "d", "p3-t")

    f.run(RichText.ToggleMark, StandardMarks.Strong)

    // Every run of the body from the range's start on is strong now ("Zweiter " and "Absatz" have
    // grown into one run), the heading before the range is not.
    val body = Flow.runs(f.document, id("root")).toVector.map(_.value)
    body shouldBe Vector("h-t", "a", "b", "c", "p3-t")
    body.drop(1).map(f.marks) shouldBe Vector.fill(4)(strong)
    f.text("c") shouldBe "Zweiter Absatz"
    f.marks("h-t") shouldBe MarkSet.empty
    Vector("n1a-t", "n1b-t", "n2a-t", "hp-t").map(f.marks) shouldBe Vector.fill(4)(MarkSet.empty)
    RangeFormatting.activeMarks(f.session.state) shouldBe strong
  }

  "A mark over the whole body by its child boundaries" should "cover the body and nothing else" in {
    val f = new Fixture
    f.select(Point.childrenBefore(id("root"), 0), Point.childrenBefore(id("root"), 4))
    f.run(RichText.ToggleMark, StandardMarks.Emphasis)

    Flow.runs(f.document, id("root")).toVector.foreach { run =>
      f.marks(run.value).contains(StandardMarks.Emphasis.markId) shouldBe true
    }
    Vector("n1a-t", "n1b-t", "n2a-t", "hp-t").map(f.marks) shouldBe Vector.fill(4)(MarkSet.empty)
  }

  "A mark inside a note" should "stay inside the note" in {
    val f = new Fixture
    f.select(Point.textBefore(id("n1a-t"), 6), Point.textBefore(id("n1b-t"), 7))
    f.run(RichText.ToggleMark, StandardMarks.Strong)

    f.story("n1") shouldBe Vector("Erste Fussnote, erster Absatz.", "Zweiter Absatz der Fussnote.")
    Flow
      .runs(f.document, id("n1"))
      .toVector
      .map(run => (f.text(run.value), f.marks(run.value))) shouldBe
      Vector(
        ("Erste ", MarkSet.empty),
        ("Fussnote, erster Absatz.", strong),
        ("Zweiter", strong),
        (" Absatz der Fussnote.", MarkSet.empty)
      )
    Vector("a", "b", "c", "p3-t").map(f.marks) shouldBe Vector.fill(4)(MarkSet.empty)
  }

  // ---------------------------------------------------------------------------------------
  // Where a caret starts, and new notes
  // ---------------------------------------------------------------------------------------

  "The caret at the start of a document" should "stand in the body, not in a note that comes first" in {
    val f = new Fixture((schema, _) =>
      Document.unsafe(
        schema,
        id("root"),
        Vector(
          RootNode(id("root"), Vector(id("p"))),
          ParagraphNode(id("p"), Vector(id("n"), id("t"))),
          NoteNode(id("n"), Vector(id("np"))),
          ParagraphNode(id("np"), Vector(id("nt"))),
          TextNode(id("nt"), "Anmerkung"),
          TextNode(id("t"), "Text"),
          HeadNode.empty(id("head"))
        ),
        Some(id("head"))
      )
    )
    RichText.caretAtStart(f.document) shouldBe Some(
      RangeSelection.caret(Point.textBefore(id("t"), 0))
    )
  }

  "InsertNote" should "put an empty note at the caret and the caret into it" in {
    val f = new Fixture
    f.caret("p3-t", 7)
    f.run(StoryExtension.InsertNote).wasHandled shouldBe true

    val Vector(left, note, right) = f.children("p3"): @unchecked
    left shouldBe "p3-t"
    f.text(left) shouldBe "Dritter"
    f.text(right) shouldBe " Absatz."
    f.document.node(id(note)).exists(_.isInstanceOf[NoteNode]) shouldBe true
    f.story(note) shouldBe Vector("")
    Flow.storyOfPoint(
      f.document,
      f.session.selection.collect { case r: RangeSelection => r.focus }.get
    ) shouldBe id(note)

    f.run(RichText.InsertText, "Anmerkung")
    f.story(note) shouldBe Vector("Anmerkung")
    f.story("root").last shouldBe "Dritter Absatz."

    while f.stories.history.canUndo do f.stories.history.undo() shouldBe Right(true)
    f.valid()
    f.document shouldBe f.start
  }

  it should "pass inside a note and in the header" in {
    val f = new Fixture
    f.caret("n1a-t", 3)
    f.run(StoryExtension.InsertNote).wasHandled shouldBe false
    f.caret("hp-t", 3)
    f.run(StoryExtension.InsertNote).wasHandled shouldBe false
    f.document shouldBe f.start
  }

  // ---------------------------------------------------------------------------------------
  // The story under the head
  // ---------------------------------------------------------------------------------------

  "Editing the header" should "change the header and leave the body as it is" in {
    val f = new Fixture
    f.caret("hp-t", 9)
    f.run(RichText.InsertText, "!")
    f.text("hp-t") shouldBe "Kopfzeile!"

    f.caret("hp-t", 4)
    f.run(RichText.InsertParagraph)
    f.story("header") shouldBe Vector("Kopf", "zeile!")

    f.caret("hp-t", 0)
    val before = f.document
    f.run(RichText.DeleteBackward)
    f.document shouldBe before

    f.document.inDocumentOrder.toVector shouldBe f.start.inDocumentOrder.toVector
    f.under("sheet") shouldBe f.start.subtreeOf(id("sheet")).flatMap(f.start.node).toVector
    f.document.headId shouldBe f.start.headId
  }

  // ---------------------------------------------------------------------------------------
  // A range stays in one story
  // ---------------------------------------------------------------------------------------

  "A range from the body into a note" should "be refused before commit" in {
    val f      = new Fixture
    val before = f.session.selection
    val result =
      f.session.update(
        _.select(
          RangeSelection(Point.textBefore(id("a"), 2), Point.textBefore(id("n1a-t"), 3))
        ): Unit
      )
    result match
      case Left(UpdateError.RuleRejected(_, RangeAcrossStories(anchor, focus))) =>
        anchor shouldBe Point.textBefore(id("a"), 2)
        focus shouldBe Point.textBefore(id("n1a-t"), 3)
      case other => fail(s"expected the rule to refuse the range, got $other")
    f.session.selection shouldBe before
  }

  it should "be refused between the body and the head, and between two notes" in {
    val f = new Fixture
    Vector(
      Point.textBefore(id("p3-t"), 1)  -> Point.textBefore(id("hp-t"), 1),
      Point.textBefore(id("n1a-t"), 0) -> Point.textBefore(id("n2a-t"), 0)
    ).foreach { (anchor, focus) =>
      f.session.update(_.select(RangeSelection(anchor, focus)): Unit) shouldBe a[Left[?, ?]]
    }
  }

  "A range inside one story" should "be accepted, in the body, a note and the header" in {
    val f = new Fixture
    Vector(
      Point.textBefore(id("a"), 0)        -> Point.textBefore(id("p3-t"), 3),
      Point.textBefore(id("n1a-t"), 0)    -> Point.textBefore(id("n1b-t"), 3),
      Point.textBefore(id("hp-t"), 0)     -> Point.textBefore(id("hp-t"), 4),
      Point.childrenBefore(id("root"), 0) -> Point.childrenBefore(id("root"), 4)
    ).foreach { (anchor, focus) =>
      f.session.update(_.select(RangeSelection(anchor, focus)): Unit) shouldBe a[Right[?, ?]]
    }
  }
