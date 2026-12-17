package ember.editor.note

import ember.editor.core.*
import ember.editor.document.{DocumentProfile, ProfileAddition}
import ember.editor.format.{DefaultTemplate, ParagraphStyle, StyleId}
import ember.editor.history.{History, HistoryCommands}
import ember.editor.html.HtmlExport
import ember.editor.json.*
import ember.editor.richtext.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.util.Random

/** Footnotes and endnotes (docs/WORD-LEVEL-PLAN.md, 5.2.4, WL6): the note at the caret, its
  * numbers, which the index keeps without a full count on every keystroke, the commands, where a
  * note may stand, and its JSON and HTML.
  */
final class NoteSpec extends AnyFlatSpec with Matchers:

  private val addition = ProfileAddition(
    "notes",
    generator => Vector(NoteExtension(generator)),
    NoteJsonCodecs.json,
    NoteHtml.html
  )

  private val profile = new DocumentProfile(additions = Vector(addition))

  private val root = NodeId("root")
  private val head = NodeId("head")

  private def paragraph(name: String, text: String): Vector[EditorNode] =
    Vector(
      ParagraphNode(NodeId(name), Vector(NodeId(s"$name-t"))),
      TextNode(NodeId(s"$name-t"), text)
    )

  private def open(): (EditorSession, History) =
    val generator = NodeIdGenerator.sequential("g")
    val history   = new History()
    val resolved  = ExtensionResolver
      .resolve(profile.extensions(generator) :+ history)
      .fold(errors => fail(errors.map(_.render).mkString("; ")), identity)
    val template = DefaultTemplate.nodes
    val nodes    = paragraph("p0", "Erster Satz.") ++ paragraph("p1", "Zweiter Satz.")
    val document = Document
      .build(
        resolved.schema,
        root,
        (RootNode(root, Vector(NodeId("p0"), NodeId("p1"))) +: nodes) ++
          (HeadNode(head, template.collect { case part: HeadPartNode => part.id }) +: template),
        Some(head)
      )
      .fold(violations => fail(violations.map(_.render).mkString("; ")), identity)
    val session = EditorSession
      .create(document, resolved, resolved.sessionConfig(errorSink = error => fail(error.render)))
      .fold(error => fail(error.toString), identity)
    (session, history)

  private def caret(session: EditorSession, run: String, offset: Int): Unit =
    session.update(
      _.select(RangeSelection.caret(Point.textBefore(NodeId(run), offset))): Unit
    ) match
      case Right(_)    => ()
      case Left(error) => fail(error.render)

  private def exec[A](
      session: EditorSession,
      command: EditorCommand[A],
      payload: A
  ): CommandResult =
    session.dispatch(command, payload) match
      case Right(outcome) => outcome.result
      case Left(error)    => fail(error.render)

  private def exec(session: EditorSession, command: EditorCommand[Unit]): CommandResult =
    exec(session, command, ())

  private def note(session: EditorSession, run: String, offset: Int, kind: NoteKind): NodeId =
    caret(session, run, offset)
    exec(session, NoteCommands.InsertNote, kind) shouldBe CommandResult.Handled
    Flow.storyOfPoint(session.document, focus(session))

  private def focus(session: EditorSession): Point =
    session.selection.collect { case range: RangeSelection => range.focus }.get

  private def textOf(document: DocumentRead, id: NodeId): String =
    document
      .subtreeOf(id)
      .flatMap(document.node)
      .collect { case text: TextNode => text.text }
      .mkString

  /** A block's text with each note as `[label]`. */
  private def shown(session: EditorSession, block: String): String =
    val document = session.document
    val labels   = NoteIndex.compute(document)
    document
      .childrenOf(NodeId(block))
      .flatMap(document.node)
      .map {
        case text: TextNode => text.text
        case note: NoteNode => s"[${labels.labelOf(note.id).getOrElse("?")}]"
        case _              => "?"
      }
      .mkString

  private def indexOf(session: EditorSession): NoteValue =
    session.state.fields.get(NoteIndex).getOrElse(fail("no note index"))

  "Inserting a footnote" should "split the run, put the note there and the caret into it" in {
    val (session, _) = open()

    val id = note(session, "p0-t", 6, NoteKind.Footnote)
    exec(session, RichText.InsertText, "Quelle") shouldBe CommandResult.Handled

    val document = session.document
    shown(session, "p0") shouldBe "Erster[1] Satz."
    textOf(document, id) shouldBe "Quelle"
    document.node(id).collect { case found: NoteNode => found.kind } shouldBe Some(
      NoteKind.Footnote
    )
    val text = document.childrenOf(id).flatMap(document.node).head.asInstanceOf[ParagraphNode]
    text.format.get(ParagraphStyle) shouldBe Some(ParagraphStyle(StyleId("FootnoteText")))
  }

  it should "be one undo step with what was typed after it apart" in {
    val (session, _) = open()
    note(session, "p0-t", 6, NoteKind.Footnote)
    exec(session, RichText.InsertText, "Quelle")

    exec(session, HistoryCommands.Undo)
    shown(session, "p0") shouldBe "Erster[1] Satz."
    exec(session, HistoryCommands.Undo)
    shown(session, "p0") shouldBe "Erster Satz."
    indexOf(session).isEmpty shouldBe true
  }

  it should "pass in a note's own text" in {
    val (session, _) = open()
    note(session, "p0-t", 6, NoteKind.Footnote)
    exec(session, NoteCommands.InsertNote, NoteKind.Footnote) shouldBe CommandResult.Pass
  }

  it should "go in right after a reference, where Go to Reference leaves the caret" in {
    val (session, _) = open()
    val first        = note(session, "p0-t", 6, NoteKind.Footnote)
    exec(session, NoteCommands.GoToNote, first) shouldBe CommandResult.Handled
    focus(session) match
      case Point.Children(parent, _, _) => parent shouldBe NodeId("p0")
      case other                        => fail(s"not between the children: $other")
    exec(session, NoteCommands.InsertNote, NoteKind.Endnote) shouldBe CommandResult.Handled
    val endnote = Flow.storyOfPoint(session.document, focus(session))
    exec(session, NoteCommands.GoToNote, endnote) shouldBe CommandResult.Handled
    exec(session, NoteCommands.InsertNote, NoteKind.Footnote) shouldBe CommandResult.Handled
    shown(session, "p0") shouldBe "Erster[1][i][2] Satz."
  }

  "The numbers of the notes" should "count each kind on its own in the order of the body" in {
    val (session, _) = open()
    note(session, "p1-t", 7, NoteKind.Footnote)
    note(session, "p1-t", 0, NoteKind.Endnote)
    note(session, "p0-t", 0, NoteKind.Footnote)
    note(session, "p0-t", 12, NoteKind.Endnote)

    shown(session, "p0") shouldBe "[1]Erster Satz.[i]"
    shown(session, "p1") shouldBe "[ii]Zweiter[2] Satz."
    indexOf(session) shouldBe NoteIndex.compute(session.document)
  }

  it should "name the notes whose number changed" in {
    val (session, _) = open()
    val later        = note(session, "p1-t", 7, NoteKind.Footnote)
    val before       = indexOf(session)
    val first        = note(session, "p0-t", 0, NoteKind.Footnote)
    val after        = indexOf(session)

    NoteIndex.invalidated(before, after) shouldBe Set(first, later)
    NoteIndex.invalidated(after, after) shouldBe Set.empty
  }

  it should "stay the same object while text is typed in the body" in {
    val (session, _) = open()
    note(session, "p1-t", 7, NoteKind.Footnote)
    val before = indexOf(session)

    caret(session, "p0-t", 0)
    exec(session, RichText.InsertText, "Der ")
    exec(session, RichText.InsertParagraph)

    indexOf(session) should be theSameInstanceAs before
  }

  it should "follow the deletion of a reference and its undo" in {
    val (session, _) = open()
    note(session, "p0-t", 6, NoteKind.Footnote)
    val second    = note(session, "p1-t", 7, NoteKind.Footnote)
    val document  = session.document
    val reference = NoteIndex.notesOf(document).head.id
    val index     = document.indexOfChild(reference).get
    session.update(
      _.select(
        RangeSelection.caret(Point.childrenBefore(document.parentOf(reference).get, index + 1))
      ): Unit
    )

    exec(session, RichText.DeleteBackward) shouldBe CommandResult.Handled
    shown(session, "p0") shouldBe "Erster Satz."
    indexOf(session).labelOf(second) shouldBe Some("1")

    exec(session, HistoryCommands.Undo)
    shown(session, "p0") shouldBe "Erster[1] Satz."
    indexOf(session).labelOf(second) shouldBe Some("2")
  }

  "Converting a note" should "make a footnote an endnote with the numbers of both kinds" in {
    val (session, _) = open()
    val first        = note(session, "p0-t", 6, NoteKind.Footnote)
    val second       = note(session, "p1-t", 7, NoteKind.Footnote)

    exec(session, NoteCommands.ConvertNote, first) shouldBe CommandResult.Handled

    indexOf(session).labelOf(first) shouldBe Some("i")
    indexOf(session).labelOf(second) shouldBe Some("1")
  }

  "Going to a note" should "put the caret into its text and back after its reference" in {
    val (session, _) = open()
    val id           = note(session, "p0-t", 6, NoteKind.Footnote)
    caret(session, "p1-t", 0)

    exec(session, NoteCommands.GoToNote, id) shouldBe CommandResult.Handled
    Flow.storyOfPoint(session.document, focus(session)) shouldBe id

    exec(session, NoteCommands.GoToNote, id) shouldBe CommandResult.Handled
    Flow.storyOfPoint(session.document, focus(session)) shouldBe session.document.rootId
  }

  "A note" should "stand only in the text of the body and hold blocks" in {
    val (session, _) = open()
    val id           = note(session, "p0-t", 6, NoteKind.Footnote)
    val document     = session.document
    // In the root among the blocks.
    val stray = NoteNode(NodeId("stray"), NoteKind.Footnote, Vector(NodeId("stray-p")))
    session
      .update(scope =>
        scope.insert(
          document.rootId,
          0,
          stray,
          Vector(
            ParagraphNode(NodeId("stray-p"), Vector(NodeId("stray-t"))),
            TextNode(NodeId("stray-t"), "")
          )
        ): Unit
      )
      .isLeft shouldBe true

    // In a note's own paragraph.
    val inner  = document.childrenOf(id).head
    val nested = NoteNode(NodeId("nested"), NoteKind.Footnote, Vector(NodeId("nested-p")))
    session
      .update(scope =>
        scope.insert(
          inner,
          0,
          nested,
          Vector(
            ParagraphNode(NodeId("nested-p"), Vector(NodeId("nested-t"))),
            TextNode(NodeId("nested-t"), "")
          )
        ): Unit
      )
      .isLeft shouldBe true

    session.document shouldBe document
  }

  "The JSON of a document with notes" should "come back as it went" in {
    val (session, _) = open()
    note(session, "p0-t", 6, NoteKind.Footnote)
    exec(session, RichText.InsertText, "Quelle")
    note(session, "p1-t", 7, NoteKind.Endnote)
    val document = session.document

    val json = DocumentJson
      .encodeToString(document, profile.json)
      .fold(errors => fail(errors.map(_.message).mkString("; ")), identity)
    json should include("\"kind\":\"footnote\"")
    json should include("\"kind\":\"endnote\"")
    val back = DocumentJson
      .decodeString(json, document.schema, profile.json)
      .fold(errors => fail(errors.map(_.message).mkString("; ")), _.document)
    back.inDocumentOrder.toVector shouldBe document.inDocumentOrder.toVector
    DocumentJson.encodeToString(back, profile.json) shouldBe Right(json)
  }

  "The HTML of a note" should "be its number raised, without its text" in {
    val (session, _) = open()
    note(session, "p0-t", 6, NoteKind.Footnote)
    exec(session, RichText.InsertText, "Quelle")
    note(session, "p1-t", 7, NoteKind.Endnote)

    val html = HtmlExport.render(session.document, profile.html).getOrElse(fail("no shape"))
    html should include("Erster<sup>1</sup>")
    html should include("Zweiter<sup>i</sup>")
    html should not include "Quelle"
  }

  "The note index" should "equal its count from scratch over random edits" in {
    val random = new Random(20261217)
    (1 to 5).foreach { _ =>
      val (session, _) = open()
      (1 to 60).foreach { _ =>
        val document = session.document
        val runs     = document
          .subtreeOf(document.rootId)
          .flatMap(document.node)
          .collect { case run: TextNode => run }
          .toVector
        val run = runs(random.nextInt(runs.size))
        caret(session, run.id.value, random.nextInt(run.text.length + 1))
        random.nextInt(8) match
          case 0 => exec(session, NoteCommands.InsertNote, NoteKind.Footnote)
          case 1 => exec(session, NoteCommands.InsertNote, NoteKind.Endnote)
          case 2 => exec(session, RichText.DeleteBackward)
          case 3 => exec(session, RichText.DeleteForward)
          case 4 => exec(session, RichText.InsertParagraph)
          case 5 =>
            NoteIndex
              .notesOf(document)
              .headOption
              .foreach(note => exec(session, NoteCommands.ConvertNote, note.id))
          case 6 => exec(session, HistoryCommands.Undo)
          case _ => exec(session, RichText.InsertText, "ab")
        indexOf(session) shouldBe NoteIndex.compute(session.document)
      }
    }
  }
