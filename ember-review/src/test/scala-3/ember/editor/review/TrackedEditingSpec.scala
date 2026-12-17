package ember.editor.review

import ember.editor.core.*
import ember.editor.richtext.*
import ember.editor.table.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import ReviewTesting.*

/** Tracked editing (docs/WORD-LEVEL-PLAN.md, 5.9, WL8): for every editing command a twin, the same
  * steps once with and once without tracking. Accepting every change of the tracked document gives
  * the untracked one, rejecting every change gives the original, and the final view of the tracked
  * document reads as the untracked one all along.
  */
final class TrackedEditingSpec extends AnyFlatSpec with Matchers:

  private val texts = Vector("Erster Satz hier.", "Zweiter Satz dort.", "Dritter.")

  /** Runs `steps` on an untracked document and on two tracked ones, then accepts all in one and
    * rejects all in the other; returns the tracked document before that.
    */
  private def twin(
      steps: EditorSession => Any,
      start: Vector[String] = texts,
      withTable: Boolean = false
  ): Document =
    val original = open(start, tracking = false, withTable = withTable)
    val plain    = open(start, tracking = false, withTable = withTable)
    val accepted = open(start, tracking = true, withTable = withTable)
    val rejected = open(start, tracking = true, withTable = withTable)
    steps(plain.session)
    steps(accepted.session)
    steps(rejected.session)
    val tracked = accepted.session.document
    withClue(shape(tracked).mkString("tracked:\n", "\n", "\n")) {
      text(tracked) shouldBe text(plain.session.document)
      text(tracked, accepted = false) shouldBe text(original.session.document)
      exec(accepted.session, ReviewCommands.AcceptAll)
      exec(rejected.session, ReviewCommands.RejectAll)
      shape(accepted.session.document) shouldBe shape(plain.session.document)
      shape(rejected.session.document) shouldBe shape(original.session.document)
      changeIds(accepted.session.document) shouldBe empty
      changeIds(rejected.session.document) shouldBe empty
    }
    tracked

  "Typing with tracking on" should "mark the typed text as inserted" in {
    val tracked = twin { session =>
      caret(session, "p0-t", 6)
      exec(session, RichText.InsertText, "neuer ")
      exec(session, RichText.InsertText, "Text ")
    }
    insertedText(tracked) shouldBe "neuer Text "
    changeIds(tracked).size shouldBe 1
  }

  it should "replace a selection by deleting it with tracking" in {
    val tracked = twin { session =>
      range(session, "p0-t" -> 7, "p0-t" -> 11)
      exec(session, RichText.InsertText, "Wort")
    }
    deletedText(tracked) shouldBe "Satz"
    insertedText(tracked) shouldBe "Wort"
  }

  it should "type at a block's start and end" in {
    twin { session =>
      atStart(session, "p1")
      exec(session, RichText.InsertText, ">> ")
      atEnd(session, "p1")
      exec(session, RichText.InsertText, " <<")
    }
  }

  "Deleting with tracking on" should "mark text instead of removing it" in {
    val tracked = twin { session =>
      caret(session, "p0-t", 11)
      exec(session, RichText.DeleteBackward)
      exec(session, RichText.DeleteBackward)
      caret(session, "p1-t", 0)
      exec(session, RichText.DeleteForward)
    }
    deletedText(tracked) shouldBe "tzZ"
  }

  it should "really remove what the same author just inserted" in {
    val tracked = twin { session =>
      caret(session, "p0-t", 6)
      exec(session, RichText.InsertText, "abc")
      exec(session, RichText.DeleteBackward)
    }
    insertedText(tracked) shouldBe "ab"
    deletedText(tracked) shouldBe ""
  }

  it should "join blocks by marking the paragraph mark deleted" in {
    val backward = twin { session =>
      caret(session, "p1-t", 0)
      exec(session, RichText.DeleteBackward)
    }
    textBlocks(backward).size shouldBe 3
    val forward = twin { session =>
      atEnd(session, "p1")
      exec(session, RichText.DeleteForward)
      exec(session, RichText.InsertText, "-")
    }
    textBlocks(forward).size shouldBe 3
  }

  it should "join an empty block" in {
    twin(
      { session =>
        atStart(session, "p2")
        exec(session, RichText.DeleteBackward)
        atStart(session, "p1")
        exec(session, RichText.DeleteBackward)
      },
      start = Vector("Eins", "", "Drei")
    )
  }

  it should "delete a range across blocks" in {
    twin { session =>
      range(session, "p0-t" -> 6, "p2-t" -> 3)
      exec(session, RichText.DeleteBackward)
    }
  }

  it should "skip text that is already deleted" in {
    val tracked = twin { session =>
      range(session, "p0-t" -> 6, "p0-t" -> 11)
      exec(session, RichText.DeleteBackward)
      exec(session, RichText.DeleteBackward)
      exec(session, RichText.DeleteBackward)
    }
    deletedText(tracked) shouldBe "er Satz"
  }

  it should "do nothing at the start of the document" in {
    twin { session =>
      caret(session, "p0-t", 0)
      exec(session, RichText.DeleteBackward)
    }
  }

  "Enter with tracking on" should "insert a paragraph mark" in {
    val tracked = twin { session =>
      caret(session, "p0-t", 6)
      exec(session, RichText.InsertParagraph)
    }
    textBlocks(tracked).size shouldBe 4
  }

  it should "work at a block's start and end, and typed text follows it" in {
    twin { session =>
      caret(session, "p1-t", 0)
      exec(session, RichText.InsertParagraph)
      atEnd(session, "p2")
      exec(session, RichText.InsertParagraph)
      exec(session, RichText.InsertText, "Vierter.")
    }
  }

  it should "replace a selection across blocks" in {
    twin { session =>
      range(session, "p0-t" -> 3, "p1-t" -> 4)
      exec(session, RichText.InsertParagraph)
    }
  }

  "Formatting with tracking on" should "record the previous marks" in {
    val tracked = twin { session =>
      range(session, "p0-t" -> 0, "p0-t" -> 6)
      exec(session, RichText.ToggleMark, StandardMarks.Strong)
    }
    runs(tracked).exists(run => ReviewMarks.reformatted(run.marks).isDefined) shouldBe true
  }

  it should "record a block's previous kind" in {
    val tracked = twin { session =>
      caret(session, "p1-t", 3)
      exec(session, RichText.SetHeading, HeadingLevel.fromInt(2))
    }
    textBlocks(tracked).exists(block =>
      ReviewProperties.formatChanged(ReviewFlow.formatOf(tracked, block)).isDefined
    ) shouldBe true
  }

  "Tables with tracking on" should "flag deleted rows and keep them" in {
    val tracked = twin(
      { session =>
        caret(session, "q10-t", 2)
        exec(session, TableCommands.DeleteRow)
      },
      withTable = true
    )
    tracked
      .node(NodeId("r1"))
      .collect { case row: TableRowNode => row.format }
      .flatMap(
        ReviewProperties.rowDeleted
      ) shouldBe defined
  }

  it should "flag inserted rows" in {
    twin(
      { session =>
        caret(session, "q00-t", 2)
        exec(session, TableCommands.InsertRow, RowPosition.Below)
        exec(session, RichText.InsertText, "neu")
      },
      withTable = true
    )
  }

  "An untrackable command" should "be refused under the strict policy" in {
    val opened = open(texts, tracking = true)
    caret(opened.session, "p0-t", 3)
    val before = opened.session.document
    attempt(opened.session, RichText.Quote, ()) shouldBe true
    opened.session.document shouldBe before
  }

  it should "be made and reported under the lenient policy" in {
    val opened = open(texts, tracking = true, policy = TrackingPolicy.Lenient)
    caret(opened.session, "p0-t", 3)
    exec(opened.session, RichText.Quote)
    opened.untracked.toVector shouldBe Vector(RichText.Quote.name)
  }

  "The safety net" should "refuse a user's edit that changes the original without a record" in {
    val opened = open(texts, tracking = true)
    val result = opened.session.update(tx => tx.spliceText(NodeId("p0-t"), 0, 6, ""): Unit)
    result.isLeft shouldBe true
    text(opened.session.document) shouldBe texts.map(_ + "\n").mkString
  }

  it should "let an import through" in {
    val opened = open(texts, tracking = true)
    val result = opened.session.update(TransactionMeta.labelled("import", Origin.Import))(tx =>
      tx.spliceText(NodeId("p0-t"), 0, 6, ""): Unit
    )
    result.isRight shouldBe true
  }

  "Undo" should "bring the original back after tracked edits" in {
    val opened = open(texts, tracking = true)
    val start  = opened.session.document
    caret(opened.session, "p0-t", 6)
    exec(opened.session, RichText.InsertText, "x")
    exec(opened.session, RichText.InsertParagraph)
    range(opened.session, "p1-t" -> 0, "p1-t" -> 7)
    exec(opened.session, RichText.DeleteBackward)
    undoAll(opened)
    shape(opened.session.document) shouldBe shape(start)
    opened.session.document.inDocumentOrder.toVector shouldBe start.inDocumentOrder.toVector
  }

  "Tracking" should "switch with its command, undoably" in {
    val opened = open(texts, tracking = false)
    TrackChangesNode.isOn(opened.session.document) shouldBe false
    exec(opened.session, ReviewCommands.ToggleTracking)
    TrackChangesNode.isOn(opened.session.document) shouldBe true
    caret(opened.session, "p0-t", 0)
    exec(opened.session, RichText.InsertText, "a")
    insertedText(opened.session.document) shouldBe "a"
    exec(opened.session, ReviewCommands.SetTracking, false)
    exec(opened.session, RichText.InsertText, "b")
    insertedText(opened.session.document) shouldBe "a"
    runs(opened.session.document).map(_.text).mkString should startWith("ab")
  }

  "Two authors" should "make two changes, and each deletes the other's text with a record" in {
    val opened = open(texts, tracking = true)
    caret(opened.session, "p0-t", 6)
    exec(opened.session, RichText.InsertText, "abc")
    opened.who.current = bob
    exec(opened.session, RichText.DeleteBackward)
    val document = opened.session.document
    insertedText(document) shouldBe "abc"
    deletedText(document) shouldBe "c"
    changeIds(document).size shouldBe 2
    exec(opened.session, ReviewCommands.RejectAll)
    text(opened.session.document) shouldBe texts.map(_ + "\n").mkString
  }

  "Accepting one change" should "leave the others" in {
    val opened = open(texts, tracking = true)
    caret(opened.session, "p0-t", 6)
    exec(opened.session, RichText.InsertText, "abc")
    opened.who.current = bob
    caret(opened.session, "p2-t", 0)
    exec(opened.session, RichText.InsertText, "xyz")
    val ids = changeIds(opened.session.document)
    ids.size shouldBe 2
    val first = ReviewMarks
      .inserted(runs(opened.session.document).find(_.text == "abc").get.marks)
      .get
      .change
      .id
    exec(opened.session, ReviewCommands.AcceptChange, first)
    changeIds(opened.session.document) shouldBe (ids - first)
    insertedText(opened.session.document) shouldBe "xyz"
  }

  "Accept at a caret" should "take the change the caret stands in" in {
    val opened = open(texts, tracking = true)
    caret(opened.session, "p0-t", 6)
    exec(opened.session, RichText.InsertText, "abc")
    caret(opened.session, "p2-t", 0)
    exec(opened.session, RichText.InsertParagraph)
    val document = opened.session.document
    val run      = runs(document).find(_.text == "abc").get
    select(opened.session, RangeSelection.caret(Point.textBefore(run.id, 1)))
    exec(opened.session, ReviewCommands.Reject)
    insertedText(opened.session.document) shouldBe ""
    changeIds(opened.session.document).size shouldBe 1
  }

  "Next change" should "select the changes in turn" in {
    val opened = open(texts, tracking = true)
    caret(opened.session, "p0-t", 6)
    exec(opened.session, RichText.InsertText, "abc")
    caret(opened.session, "p2-t", 3)
    exec(opened.session, RichText.InsertText, "xyz")
    caret(opened.session, "p0-t", 0)
    exec(opened.session, ReviewCommands.NextChange)
    selectedText(opened.session) shouldBe "abc"
    exec(opened.session, ReviewCommands.NextChange)
    selectedText(opened.session) shouldBe "xyz"
    exec(opened.session, ReviewCommands.PreviousChange)
    selectedText(opened.session) shouldBe "abc"
  }

  private def selectedText(session: EditorSession): String =
    session.selection match
      case Some(range: RangeSelection) =>
        val (start, end) = range.ordered(session.document)
        ReviewFlow
          .pieces(session.document, start, end)
          .collect { case Piece.Chars(run, from, to) =>
            run.text.substring(from, to)
          }
          .mkString
      case _ => ""
