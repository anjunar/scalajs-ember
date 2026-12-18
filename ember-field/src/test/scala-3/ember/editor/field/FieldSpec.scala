package ember.editor.field

import ember.editor.core.*
import ember.editor.document.{DocumentProfile, ProfileAddition}
import ember.editor.format.{DefaultTemplate, MetadataNode, ParagraphStyle, StyleId}
import ember.editor.history.{History, HistoryCommands}
import ember.editor.html.HtmlExport
import ember.editor.json.*
import ember.editor.note.{NoteCommands, NoteExtension, NoteHtml, NoteJsonCodecs, NoteKind}
import ember.editor.richtext.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.util.Random

/** Fields (docs/WORD-LEVEL-PLAN.md, 5.6, WL6): inserting one, what each kind shows with and without
  * pages, dates in Word's patterns, captions and their sequences, cross-references, the table of
  * contents, where they may stand, and their JSON and HTML.
  */
final class FieldSpec extends AnyFlatSpec with Matchers:

  private val addition = ProfileAddition(
    "fields",
    generator => Vector(NoteExtension(generator), FieldExtension(generator)),
    NoteJsonCodecs.json ++ FieldJsonCodecs.json,
    NoteHtml.html ++ FieldHtml.html
  )

  private val profile = new DocumentProfile(additions = Vector(addition))

  private val root = NodeId("root")
  private val head = NodeId("head")

  private def paragraph(
      name: String,
      text: String,
      style: Option[String] = None
  ): Vector[EditorNode] =
    Vector(
      ParagraphNode(
        NodeId(name),
        Vector(NodeId(s"$name-t")),
        style.fold(FormatSet.empty)(id => FormatSet.of(ParagraphStyle(StyleId(id))))
      ),
      TextNode(NodeId(s"$name-t"), text)
    )

  private def heading(name: String, text: String, level: Int): Vector[EditorNode] =
    Vector(
      HeadingNode(
        NodeId(name),
        Vector(NodeId(s"$name-t")),
        HeadingLevel.fromInt(level).get,
        FormatSet.of(ParagraphStyle(DefaultTemplate.heading(level)))
      ),
      TextNode(NodeId(s"$name-t"), text)
    )

  // h1 "Einleitung" · p0 · h2 "Grundlagen" · p1 · s3 "Details" (paragraph in Heading 3) · p2
  private val body: Vector[EditorNode] =
    heading("h1", "Einleitung", 1) ++ paragraph("p0", "Erster Satz.") ++
      heading("h2", "Grundlagen", 2) ++ paragraph("p1", "Zweiter Satz.") ++
      paragraph("s3", "Details", Some("Heading3")) ++ paragraph("p2", "Dritter Satz.")

  private def open(
      parts: Vector[HeadPartNode & EditorNode] = Vector.empty
  ): (EditorSession, History) =
    val generator = NodeIdGenerator.sequential("g")
    val history   = new History()
    val resolved  = ExtensionResolver
      .resolve(profile.extensions(generator) :+ history)
      .fold(errors => fail(errors.map(_.render).mkString("; ")), identity)
    val template = DefaultTemplate.nodes
    val blocks   = Vector("h1", "p0", "h2", "p1", "s3", "p2").map(NodeId(_))
    val document = Document
      .build(
        resolved.schema,
        root,
        (RootNode(root, blocks) +: body) ++
          (HeadNode(
            head,
            template.collect { case part: HeadPartNode => part.id } ++ parts.map(_.id)
          ) +:
            template) ++ parts,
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

  private def field(session: EditorSession, run: String, offset: Int, kind: FieldKind): FieldNode =
    caret(session, run, offset)
    exec(session, FieldCommands.InsertField, kind) shouldBe CommandResult.Handled
    fieldsOf(session).find(_.field == kind).getOrElse(fail("no field"))

  private def fieldsOf(session: EditorSession): Vector[FieldNode] =
    val document = session.document
    document.inDocumentOrder.toVector.collect { case f: FieldNode => f }

  /** A block's text with each field as what it shows in this context. */
  private def shown(
      session: EditorSession,
      block: String,
      context: FieldContext = FieldContext.flow
  ): String =
    val document = session.document
    document
      .childrenOf(NodeId(block))
      .flatMap(document.node)
      .map {
        case text: TextNode   => text.text
        case field: FieldNode => s"[${FieldValues.valueOf(document, field, context)}]"
        case _                => "?"
      }
      .mkString

  "Inserting a field" should "split the run, put the field there and the caret after it" in {
    val (session, _) = open()

    field(session, "p0-t", 6, FieldKind.PageNumber)
    exec(session, RichText.InsertText, " von ") shouldBe CommandResult.Handled
    exec(session, FieldCommands.InsertField, FieldKind.PageCount) shouldBe CommandResult.Handled

    shown(session, "p0", FieldContext(page = Some("3"), pageCount = Some(12))) shouldBe
      "Erster[3] von [12] Satz."
    shown(session, "p0") shouldBe "Erster[#] von [#] Satz."
  }

  it should "go in after a field or a note, where the caret stands between two atoms" in {
    val (session, _) = open()
    field(session, "p0-t", 12, FieldKind.PageNumber)
    exec(session, FieldCommands.InsertField, FieldKind.PageCount) shouldBe CommandResult.Handled
    shown(session, "p0", FieldContext(page = Some("3"), pageCount = Some(12))) shouldBe
      "Erster Satz.[3][12]"
    exec(session, NoteCommands.InsertNote, NoteKind.Footnote) shouldBe CommandResult.Handled
    val note = session.document.inDocumentOrder.collectFirst {
      case found: ember.editor.note.NoteNode => found.id
    }.get
    exec(session, NoteCommands.GoToNote, note) shouldBe CommandResult.Handled
    exec(session, FieldCommands.InsertField, FieldKind.PageNumber) shouldBe CommandResult.Handled
    shown(session, "p0", FieldContext(page = Some("3"), pageCount = Some(12))) shouldBe
      "Erster Satz.[3][12]?[3]"
    // A table of contents and a caption go by the caret's block as well.
    exec(session, FieldCommands.InsertTableOfContents, TocSpec()) shouldBe CommandResult.Handled
    exec(session, FieldCommands.InsertCaption, CaptionSpec()) shouldBe CommandResult.Handled
  }

  it should "be one undo step" in {
    val (session, _) = open()
    field(session, "p0-t", 6, FieldKind.PageNumber)
    exec(session, HistoryCommands.Undo)
    fieldsOf(session) shouldBe empty
    shown(session, "p0") shouldBe "Erster Satz."
  }

  "A field on pages" should "show its cached result where no page is known" in {
    val (session, _) = open()
    val page         = field(session, "p0-t", 0, FieldKind.SectionPages)
    session.update(_.replace(page.id, page.copy(cached = "4")): Unit)

    FieldValues.valueOf(session.document, fieldsOf(session).head, FieldContext.flow) shouldBe "4"
    FieldValues.valueOf(
      session.document,
      fieldsOf(session).head,
      FieldContext(sectionPages = Some(7))
    ) shouldBe "7"
    FieldKind.SectionPages.onPages shouldBe true
    FieldKind.DateTime("d").onPages shouldBe false
  }

  "A date" should "have the names of its language, as they stand in a date and alone" in {
    val day = DateParts(2026, 12, 17, 9, 5, 7, weekday = 4)

    DatePattern.format(day, "d MMMM yyyy", "fr-CA") shouldBe "17 décembre 2026"
    DatePattern.format(day, "d 'de' MMMM 'de' yyyy", "es") shouldBe "17 de diciembre de 2026"
    DatePattern.format(day, "dddd, d MMMM yyyy", "ru") shouldBe "четверг, 17 декабря 2026"
    DatePattern.format(day, "MMMM yyyy", "ru") shouldBe "декабрь 2026"
    DatePattern.format(day, "dddd, MMMM 'd.' yyyy", "pl") shouldBe "czwartek, grudzień d. 2026"
    DatePattern.format(day, "yyyy年M月d日 ddd MMM", "ja") shouldBe "2026年12月17日 木曜日 12月"
    DatePattern.format(day, "MMMM d, yyyy", "fi") shouldBe "December 17, 2026"

    Vector("de", "es", "fr", "it", "nl", "pl", "pt", "sv", "tr", "cs", "ru", "uk", "ja", "ko", "zh")
      .foreach { language =>
        val months =
          (1 to 12).map(month => DatePattern.format(day.copy(month = month), "MMMM", language))
        val days =
          (1 to 7).map(weekday => DatePattern.format(day.copy(weekday = weekday), "dddd", language))
        withClue(language) {
          (months ++ days).distinct should have size 19
          FieldValues.missing(language) should not be FieldValues.missing("en")
        }
      }
  }

  it should "follow Word's patterns in English and German" in {
    val day = DateParts(2026, 12, 17, 9, 5, 7, weekday = 4)

    DatePattern.format(day, "dd.MM.yyyy") shouldBe "17.12.2026"
    DatePattern.format(day, "d. MMMM yyyy", "de-DE") shouldBe "17. Dezember 2026"
    DatePattern.format(day, "dddd, d MMMM yy") shouldBe "Thursday, 17 December 26"
    DatePattern.format(day, "ddd d MMM", "de") shouldBe "Don 17 Dez"
    DatePattern.format(day, "HH:mm:ss") shouldBe "09:05:07"
    DatePattern.format(day.copy(hour = 15), "h:mm AM/PM") shouldBe "3:05 PM"
    DatePattern.format(day, "'Stand:' d.M.yyyy") shouldBe "Stand: 17.12.2026"

    val (session, _) = open()
    field(session, "p0-t", 0, FieldKind.DateTime("dd.MM.yyyy"))
    shown(session, "p0", FieldContext(now = Some(day))) shouldBe "[17.12.2026]Erster Satz."
    shown(session, "p0") shouldBe "[#]Erster Satz."
  }

  "A document property" should "read the metadata, the author as its creator" in {
    val metadata     = MetadataNode(MetadataNode.fixedId, title = "Bericht", creator = "Ada")
    val (session, _) = open(Vector(metadata))
    field(session, "p0-t", 0, FieldKind.DocumentProperty("title"))
    field(session, "p1-t", 0, FieldKind.DocumentProperty("Author"))
    field(session, "p2-t", 0, FieldKind.DocumentProperty("company"))

    shown(session, "p0") shouldBe "[Bericht]Erster Satz."
    shown(session, "p1") shouldBe "[Ada]Zweiter Satz."
    shown(session, "p2") shouldBe "[]Dritter Satz."
  }

  "A running title" should "be the nearest paragraph in its style before it, or the page's" in {
    val (session, _) = open()
    field(session, "p1-t", 0, FieldKind.StyleRef(DefaultTemplate.heading(1)))

    shown(session, "p1") shouldBe "[Einleitung]Zweiter Satz."
    shown(session, "p1", FieldContext(styleRef = Some(_ => Some("Kapitel 4")))) shouldBe
      "[Kapitel 4]Zweiter Satz."
  }

  "A merge field" should "show its value or its name in chevrons" in {
    val (session, _) = open()
    field(session, "p0-t", 0, FieldKind.MergeField("Name"))
    shown(session, "p0") shouldBe "[«Name»]Erster Satz."
    shown(
      session,
      "p0",
      FieldContext(merge = Map("Name" -> "Grace"))
    ) shouldBe "[Grace]Erster Satz."
  }

  "Captions" should "count per label in the order of the body" in {
    val (session, _) = open()
    caret(session, "p1-t", 3)
    exec(session, FieldCommands.InsertCaption, CaptionSpec("Abbildung", ": Aufbau")) shouldBe
      CommandResult.Handled
    caret(session, "p0-t", 3)
    exec(session, FieldCommands.InsertCaption, CaptionSpec("Abbildung", ": Übersicht"))
    caret(session, "p2-t", 0)
    exec(session, FieldCommands.InsertCaption, CaptionSpec("Tabelle", above = true))

    val document = session.document
    val captions = document
      .childrenOf(root)
      .flatMap(document.node)
      .collect {
        case block: ParagraphNode
            if block.format.get(ParagraphStyle).contains(ParagraphStyle(StyleId("Caption"))) =>
          shown(session, block.id.value)
      }
    captions shouldBe Vector("Abbildung [1]: Übersicht", "Abbildung [2]: Aufbau", "Tabelle [1]")
    val order = document.childrenOf(root).map(id => shown(session, id.value))
    order(order.indexOf("Tabelle [1]") + 1) shouldBe "Dritter Satz."
  }

  "A cross-reference" should "show a caption's number, a heading's text, a page or a note's number" in {
    val (session, _) = open()
    caret(session, "p1-t", 3)
    exec(session, FieldCommands.InsertCaption, CaptionSpec("Figure", ": Setup"))
    val caption = session.document
      .childrenOf(root)
      .find(id => shown(session, id.value).startsWith("Figure"))
      .get
    caret(session, "p0-t", 6)
    exec(session, NoteCommands.InsertNote, NoteKind.Footnote)
    val note = session.document.inDocumentOrder.toVector.collectFirst {
      case n: ember.editor.note.NoteNode => n.id
    }.get

    field(session, "p2-t", 0, FieldKind.CrossReference(caption, ReferenceShow.Number))
    field(session, "p2-t", 0, FieldKind.CrossReference(NodeId("h2"), ReferenceShow.Text))
    field(session, "p2-t", 0, FieldKind.CrossReference(NodeId("h2"), ReferenceShow.Page))
    field(session, "p2-t", 0, FieldKind.CrossReference(note, ReferenceShow.Number))
    field(session, "p2-t", 0, FieldKind.CrossReference(NodeId("gone"), ReferenceShow.Text))

    val context = FieldContext(pageOf = id => Option.when(id == NodeId("h2"))("2"))
    shown(session, "p2", context) shouldBe
      "[Figure 1][Grundlagen][2][1][Error! Reference source not found.]Dritter Satz."
    shown(session, "p2", context.copy(language = "de")) should include(
      "[Fehler! Verweisquelle konnte nicht gefunden werden.]"
    )
  }

  "A table of contents" should "list the headings and outline levels up to its levels, with pages" in {
    val (session, _) = open()
    caret(session, "h1-t", 0)
    exec(session, FieldCommands.InsertTableOfContents, TocSpec()) shouldBe CommandResult.Handled

    val document = session.document
    val toc   = document.node(document.childrenOf(root).head).collect { case t: TocNode => t }.get
    val pages = FieldContext(pageOf = id => Some(if id == NodeId("h1") then "1" else "2"))
    TocEntries.of(document, toc.spec, pages).map(e => (e.level, e.text, e.page)) shouldBe Vector(
      (1, "Einleitung", Some("1")),
      (2, "Grundlagen", Some("2")),
      (3, "Details", Some("2"))
    )
    TocEntries
      .of(document, TocSpec(levels = 2, pageNumbers = false), pages)
      .map(e => (e.text, e.page)) shouldBe
      Vector(("Einleitung", None), ("Grundlagen", None))
  }

  it should "go after the caret's block where the caret is not at its start" in {
    val (session, _) = open()
    caret(session, "p0-t", 3)
    exec(session, FieldCommands.InsertTableOfContents, TocSpec(levels = 1))
    val third = session.document.childrenOf(root)(2)
    session.document.node(third) shouldBe Some(TocNode(third, TocSpec(levels = 1)))
  }

  "Fields and tables of contents" should "stand where they belong" in {
    val (session, _) = open()
    val document     = session.document

    session
      .update(_.insert(root, 0, FieldNode(NodeId("f"), FieldKind.PageNumber)): Unit)
      .isLeft shouldBe true
    session.update(_.insert(NodeId("p0"), 0, TocNode(NodeId("t"))): Unit).isLeft shouldBe true
    session
      .update(_.insert(NodeId("p0"), 0, FieldNode(NodeId("s"), FieldKind.Sequence(" "))): Unit)
      .isLeft shouldBe true
    session.document shouldBe document
    an[EditorContractViolation] should be thrownBy TocSpec(levels = 10)
  }

  "The JSON of fields" should "come back as it went, every kind" in {
    val (session, _) = open()
    val kinds        = Vector(
      FieldKind.PageNumber,
      FieldKind.PageCount,
      FieldKind.SectionPages,
      FieldKind.DateTime("dd.MM.yyyy"),
      FieldKind.DocumentProperty("title"),
      FieldKind.StyleRef(StyleId("Heading1")),
      FieldKind.Sequence("Figure"),
      FieldKind.CrossReference(NodeId("h2"), ReferenceShow.Page),
      FieldKind.MergeField("Name"),
      FieldKind.Raw("SYMBOL 183 \\f Symbol")
    )
    kinds.foreach(kind => field(session, "p0-t", 0, kind))
    val raw = fieldsOf(session).find(_.field.isInstanceOf[FieldKind.Raw]).get
    session.update(_.replace(raw.id, raw.copy(cached = "•")): Unit)
    caret(session, "h1-t", 0)
    exec(
      session,
      FieldCommands.InsertTableOfContents,
      TocSpec(2, pageNumbers = false, links = true)
    )
    val document = session.document

    val json = DocumentJson
      .encodeToString(document, profile.json)
      .fold(errors => fail(errors.map(_.message).mkString("; ")), identity)
    json should include("\"kind\":\"crossReference\"")
    json should include("\"cached\":\"•\"")
    val back = DocumentJson
      .decodeString(json, document.schema, profile.json)
      .fold(errors => fail(errors.map(_.message).mkString("; ")), _.document)
    back.inDocumentOrder.toVector shouldBe document.inDocumentOrder.toVector
    fieldsOf(session).map(_.field).toSet shouldBe kinds.toSet
    DocumentJson.encodeToString(back, profile.json) shouldBe Right(json)
  }

  "The HTML of fields" should "be what they show, and a table of contents a nav" in {
    val (session, _) = open()
    field(session, "p0-t", 0, FieldKind.MergeField("Name"))
    field(session, "p1-t", 0, FieldKind.DateTime("yyyy"))
    caret(session, "h1-t", 0)
    exec(session, FieldCommands.InsertTableOfContents, TocSpec())

    val html = HtmlExport.render(session.document, profile.html).getOrElse(fail("no shape"))
    html should include("«Name»Erster")
    html should include("#Zweiter")
    html should include("<nav></nav>")
    val clock = new DocumentProfile(additions =
      Vector(
        addition.copy(html =
          NoteHtml.html ++ FieldHtml.withContext(FieldContext(now = Some(DateParts(2027, 1, 2))))
        )
      )
    )
    val dated = HtmlExport
      .render(session.document, clock.html)
      .getOrElse(fail("no shape"))
    dated should include("2027Zweiter")
  }

  "The sequence index" should "equal its count from scratch over random edits" in {
    val random = new Random(20261217)
    (1 to 4).foreach { _ =>
      val (session, _) = open()
      (1 to 50).foreach { _ =>
        val document = session.document
        val runs     = document
          .subtreeOf(document.rootId)
          .flatMap(document.node)
          .collect { case run: TextNode => run }
          .toVector
        val run = runs(random.nextInt(runs.size))
        caret(session, run.id.value, random.nextInt(run.text.length + 1))
        random.nextInt(7) match
          case 0 => exec(session, FieldCommands.InsertCaption, CaptionSpec("Figure"))
          case 1 => exec(session, FieldCommands.InsertCaption, CaptionSpec("Table", above = true))
          case 2 => exec(session, FieldCommands.InsertField, FieldKind.Sequence("Figure"))
          case 3 => exec(session, RichText.DeleteBackward)
          case 4 => exec(session, RichText.InsertParagraph)
          case 5 => exec(session, HistoryCommands.Undo)
          case _ => exec(session, RichText.InsertText, "ab")
        session.state.fields.get(SequenceIndex) shouldBe Some(
          SequenceIndex.compute(session.document)
        )
      }
    }
  }
