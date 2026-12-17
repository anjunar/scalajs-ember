package ember.editor.field

import ember.editor.core.*
import ember.editor.document.{DocumentProfile, ProfileAddition}
import ember.editor.format.DefaultTemplate
import ember.editor.history.{History, HistoryCommands}
import ember.editor.json.*
import ember.editor.note.{NoteExtension, NoteHtml, NoteJsonCodecs}
import ember.editor.richtext.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.util.Random

/** The mail merge of a document (docs/WORD-LEVEL-PLAN.md, 5.13; WL10, D-WL227): its recipients in
  * the head, the previewed record in the merge fields, the index that tells the views which fields
  * to draw again, its commands, its JSON and its rules.
  */
final class MailMergeSpec extends AnyFlatSpec with Matchers:

  private val addition = ProfileAddition(
    "fields",
    generator => Vector(NoteExtension(generator), FieldExtension(generator)),
    NoteJsonCodecs.json ++ FieldJsonCodecs.json,
    NoteHtml.html ++ FieldHtml.html
  )

  private val profile = new DocumentProfile(additions = Vector(addition))

  private val root = NodeId("root")
  private val head = NodeId("head")

  private val data = MergeData(
    Vector("Vorname", "Name", "Ort"),
    Vector(
      Vector("Ada", "Lovelace", "London"),
      Vector("Grace", "Hopper"),
      Vector("Alan", "Turing", "Wilmslow")
    )
  )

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
    val document = Document
      .build(
        resolved.schema,
        root,
        (RootNode(root, Vector(NodeId("p0"), NodeId("p1"))) +: paragraph("p0", "Liebe ")) ++
          paragraph("p1", " aus ") ++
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

  private def run[A](
      session: EditorSession,
      command: EditorCommand[A],
      payload: A
  ): DispatchOutcome =
    session.dispatch(command, payload).fold(error => fail(error.render), identity)

  private def mergeField(session: EditorSession, at: String, offset: Int, name: String): FieldNode =
    caret(session, at, offset)
    run(session, FieldCommands.InsertField, FieldKind.MergeField(name)).wasHandled shouldBe true
    fields(session).find(_.field == FieldKind.MergeField(name)).getOrElse(fail("no field"))

  private def fields(session: EditorSession): Vector[FieldNode] =
    session.document.inDocumentOrder.toVector.collect { case field: FieldNode => field }

  /** A block's text with each field as what it shows in the flow view. */
  private def shown(session: EditorSession, block: String): String =
    val document = session.document
    document
      .childrenOf(NodeId(block))
      .flatMap(document.node)
      .map {
        case text: TextNode   => text.text
        case field: FieldNode => s"[${FieldValues.valueOf(document, field, FieldContext.flow)}]"
        case _                => "?"
      }
      .mkString

  "Setting the recipients" should "put the mail merge into the head, as one step of the history" in {
    val (session, history) = open()
    MailMergeNode.of(session.document) shouldBe None
    run(session, FieldCommands.SetMergeData, data).wasHandled shouldBe true
    val merge = MailMergeNode.of(session.document).getOrElse(fail("no mail merge"))
    merge.data shouldBe data
    merge.preview shouldBe None
    session.document.parentOf(MailMergeNode.fixedId) shouldBe Some(head)
    data.record(1) shouldBe Map("Vorname" -> "Grace", "Name" -> "Hopper", "Ort" -> "")
    data.valueOf(2, "Ort") shouldBe Some("Wilmslow")
    data.valueOf(3, "Ort") shouldBe None
    data.valueOf(0, "Strasse") shouldBe None

    session.dispatch(HistoryCommands.Undo).isRight shouldBe true
    MailMergeNode.of(session.document) shouldBe None
  }

  "Previewing a record" should "show its values in the merge fields, and their names without it" in {
    val (session, _) = open()
    mergeField(session, "p0-t", 6, "Vorname")
    mergeField(session, "p1-t", 0, "Name")
    mergeField(session, "p1-t", 5, "Ort")
    mergeField(session, "p1-t", 5, "Telefon")
    shown(session, "p0") shouldBe "Liebe [«Vorname»]"

    run(session, FieldCommands.SetMergeData, data)
    shown(session, "p0") shouldBe "Liebe [«Vorname»]"
    run(session, FieldCommands.PreviewMerge, Some(0)).wasHandled shouldBe true
    shown(session, "p0") shouldBe "Liebe [Ada]"
    shown(session, "p1") shouldBe "[Lovelace] aus [«Telefon»][London]"
    run(session, FieldCommands.PreviewMerge, Some(1))
    shown(session, "p1") shouldBe "[Hopper] aus [«Telefon»][]"
    // What a context says wins over the previewed record: an export of one letter.
    FieldValues.valueOf(
      session.document,
      fields(session).head,
      FieldContext(merge = Map("Vorname" -> "Barbara"))
    ) shouldBe "Barbara"
    run(session, FieldCommands.PreviewMerge, None)
    shown(session, "p0") shouldBe "Liebe [«Vorname»]"
  }

  it should "pass where there is no mail merge or no such record" in {
    val (session, _) = open()
    mergeField(session, "p0-t", 6, "Vorname")
    run(session, FieldCommands.PreviewMerge, Some(0)).wasHandled shouldBe false
    run(session, FieldCommands.SetMergeData, data)
    run(session, FieldCommands.PreviewMerge, Some(3)).wasHandled shouldBe false
    run(session, FieldCommands.PreviewMerge, Some(-1)).wasHandled shouldBe false
    run(session, FieldCommands.PreviewMerge, Some(2)).wasHandled shouldBe true
    shown(session, "p0") shouldBe "Liebe [Alan]"
  }

  it should "name every merge field for the views to draw again, and none for an edit beside them" in {
    val (session, _) = open()
    val first        = mergeField(session, "p0-t", 6, "Vorname")
    val second       = mergeField(session, "p1-t", 0, "Name")
    run(session, FieldCommands.SetMergeData, data)
    val previewed = run(session, FieldCommands.PreviewMerge, Some(0)).commit
    previewed.invalidatedBy(MergePreview) shouldBe Set(first.id, second.id)
    caret(session, "p1-t", 2)
    val typed = run(session, RichText.InsertText, "x").commit
    typed.invalidatedBy(MergePreview) shouldBe Set.empty
    val next = run(session, FieldCommands.PreviewMerge, Some(1)).commit
    next.invalidatedBy(MergePreview) shouldBe Set(first.id, second.id)
    // A field typed in while a record is previewed is drawn with the next record too.
    val third = mergeField(session, "p0-t", 0, "Ort")
    run(session, FieldCommands.PreviewMerge, Some(2)).commit.invalidatedBy(MergePreview) shouldBe
      Set(first.id, second.id, third.id)
  }

  "New recipients" should "keep the previewed record while it is there, and drop it otherwise" in {
    val (session, _) = open()
    run(session, FieldCommands.SetMergeData, data)
    run(session, FieldCommands.PreviewMerge, Some(2))
    run(session, FieldCommands.SetMergeData, data.copy(records = data.records.take(3)))
    MailMergeNode.of(session.document).flatMap(_.preview) shouldBe Some(2)
    run(session, FieldCommands.SetMergeData, data.copy(records = data.records.take(2)))
    MailMergeNode.of(session.document).flatMap(_.preview) shouldBe None
  }

  "Ending the mail merge" should "take the recipients away and leave the fields with their names" in {
    val (session, _) = open()
    mergeField(session, "p0-t", 6, "Vorname")
    run(session, FieldCommands.EndMailMerge, ()).wasHandled shouldBe false
    run(session, FieldCommands.SetMergeData, data)
    run(session, FieldCommands.PreviewMerge, Some(0))
    shown(session, "p0") shouldBe "Liebe [Ada]"
    run(session, FieldCommands.EndMailMerge, ()).wasHandled shouldBe true
    MailMergeNode.of(session.document) shouldBe None
    shown(session, "p0") shouldBe "Liebe [«Vorname»]"
  }

  "The mail merge" should "refuse columns without a name or twice, longer records and a record that is not there" in {
    val (session, _)              = open()
    def refused(merge: MergeData) =
      session.dispatch(FieldCommands.SetMergeData, merge).isLeft shouldBe true
    refused(MergeData(Vector("Name", " ")))
    refused(MergeData(Vector("Name", "Name")))
    refused(MergeData(Vector("Name"), Vector(Vector("Ada", "Lovelace"))))
    MailMergeNode.of(session.document) shouldBe None
    val document = session.document
    MailMergeNode.validate(MailMergeNode(MailMergeNode.fixedId, data, Some(3)), document) should
      not be empty
    MailMergeNode.validate(MailMergeNode(NodeId("other"), data), document) should not be empty
    MailMergeNode.validate(MailMergeNode(MailMergeNode.fixedId, data, Some(2)), document) shouldBe
      empty
  }

  it should "go to JSON and back with its records and the previewed one" in {
    val (session, _) = open()
    mergeField(session, "p0-t", 6, "Vorname")
    run(session, FieldCommands.SetMergeData, data)
    run(session, FieldCommands.PreviewMerge, Some(1))
    val document = session.document
    val json     = DocumentJson
      .encodeToString(document, profile.json)
      .fold(errors => fail(errors.map(_.message).mkString("; ")), identity)
    json should include("\"columns\":[\"Vorname\",\"Name\",\"Ort\"]")
    json should include("\"preview\":1")
    val back = DocumentJson
      .decodeString(json, document.schema, profile.json)
      .fold(errors => fail(errors.map(_.message).mkString("; ")), _.document)
    MailMergeNode.of(back) shouldBe MailMergeNode.of(document)
    DocumentJson.encodeToString(back, profile.json) shouldBe Right(json)
  }

  "The merge preview index" should "equal a computation from scratch after random edits" in {
    val random = new Random(227)
    (0 until 20).foreach { round =>
      val (session, history) = open()
      run(session, FieldCommands.SetMergeData, data)
      (0 until 30).foreach { _ =>
        val runs = session.document.inDocumentOrder.collect { case text: TextNode => text }.toVector
        random.nextInt(7) match
          case 0 | 1 =>
            val text = runs(random.nextInt(runs.length))
            caret(session, text.id.value, random.nextInt(text.text.length + 1))
            session.dispatch(
              FieldCommands.InsertField,
              FieldKind.MergeField(data.columns(random.nextInt(3)))
            ): Unit
          case 2 =>
            session.dispatch(
              FieldCommands.PreviewMerge,
              Option.when(random.nextBoolean())(random.nextInt(3))
            ): Unit
          case 3 =>
            val text = runs(random.nextInt(runs.length))
            caret(session, text.id.value, random.nextInt(text.text.length + 1))
            session.dispatch(RichText.DeleteBackward): Unit
          case 4 => session.dispatch(HistoryCommands.Undo): Unit
          case 5 =>
            session.dispatch(
              FieldCommands.SetMergeData,
              data.copy(records = data.records.take(random.nextInt(4)))
            ): Unit
          case _ =>
            val text = runs(random.nextInt(runs.length))
            caret(session, text.id.value, random.nextInt(text.text.length + 1))
            session.dispatch(RichText.InsertText, "ab"): Unit
        withClue(s"round $round: ") {
          session.state.fields.get(MergePreview).map(_.values) shouldBe
            Some(MergePreview.compute(session.document).values)
          val fieldsNow = MergePreview.fieldsOf(session.document).map(_.id).toSet
          if MailMergeNode.of(session.document).exists(_.preview.isDefined) then
            session.state.fields.get(MergePreview).get.fields should contain allElementsOf fieldsNow
        }
      }
      history: Unit
    }
  }
