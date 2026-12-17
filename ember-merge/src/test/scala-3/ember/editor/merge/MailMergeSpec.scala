package ember.editor.merge

import ember.editor.core.*
import ember.editor.document.{DocumentProfile, ProfileAddition}
import ember.editor.field.*
import ember.editor.format.{DefaultTemplate, NumberFormat}
import ember.editor.history.History
import ember.editor.json.DocumentJson
import ember.editor.note.{NoteExtension, NoteHtml, NoteJsonCodecs}
import ember.editor.richtext.*
import ember.editor.section.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** Word's Finish & Merge (docs/WORD-LEVEL-PLAN.md, 5.13; WL10, D-WL228): one document of every
  * record, each on pages of its own, or one document for each.
  */
final class MailMergeSpec extends AnyFlatSpec with Matchers:

  private val addition = ProfileAddition(
    "pages",
    generator =>
      Vector(SectionExtension(generator), NoteExtension(generator), FieldExtension(generator)),
    SectionJsonCodecs.json ++ NoteJsonCodecs.json ++ FieldJsonCodecs.json,
    SectionHtml.html ++ NoteHtml.html ++ FieldHtml.html
  )

  private val profile = new DocumentProfile(additions = Vector(addition))

  private val resolved = ExtensionResolver
    .resolve(profile.extensions(NodeIdGenerator.sequential("g")) :+ new History())
    .fold(errors => fail(errors.map(_.render).mkString("; ")), identity)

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

  private val bold = MarkSet.empty + StandardMarks.Strong

  private def id(name: String) = NodeId(name)

  /** h0 "Angebot" · p1 "Liebe «Vorname» «Name»," · p2 "siehe [h0] auf Seite [page]" · p3 "«Ort»" in
    * bold · p4 "Gruß"; a header "An «Name»" on the first section, which numbers in roman, and the
    * recipients.
    */
  private def template(
      recipients: Option[MergeData] = Some(data)
  ): Document =
    val body = Vector(
      HeadingNode(id("h0"), Vector(id("h0-t")), HeadingLevel.H1),
      TextNode(id("h0-t"), "Angebot"),
      ParagraphNode(id("p1"), Vector("p1-a", "p1-f1", "p1-b", "p1-f2", "p1-c").map(id)),
      TextNode(id("p1-a"), "Liebe "),
      FieldNode(id("p1-f1"), FieldKind.MergeField("Vorname")),
      TextNode(id("p1-b"), " "),
      FieldNode(id("p1-f2"), FieldKind.MergeField("Name")),
      TextNode(id("p1-c"), ","),
      ParagraphNode(id("p2"), Vector("p2-a", "p2-x", "p2-b", "p2-p").map(id)),
      TextNode(id("p2-a"), "siehe "),
      FieldNode(id("p2-x"), FieldKind.CrossReference(id("h0"), ReferenceShow.Text)),
      TextNode(id("p2-b"), " auf Seite "),
      FieldNode(id("p2-p"), FieldKind.PageNumber),
      ParagraphNode(id("p3"), Vector(id("p3-f"))),
      FieldNode(id("p3-f"), FieldKind.MergeField("Ort"), bold),
      ParagraphNode(id("p4"), Vector(id("p4-t"))),
      TextNode(id("p4-t"), "Gruß")
    )
    val first = FirstSectionNode(
      FirstSectionNode.fixedId,
      FormatSet.of(PageNumbering(NumberFormat.LowerRoman), OddEvenPages(true)),
      Vector(id("hdr"))
    )
    val story = Vector(
      HeaderFooterNode(id("hdr"), HeaderFooterRole.Header, children = Vector(id("hdr-p"))),
      ParagraphNode(id("hdr-p"), Vector(id("hdr-a"), id("hdr-f"))),
      TextNode(id("hdr-a"), "An "),
      FieldNode(id("hdr-f"), FieldKind.MergeField("Name"))
    )
    val parts: Vector[HeadPartNode & EditorNode] =
      Vector(first) ++ recipients.map(MailMergeNode(MailMergeNode.fixedId, _, Some(1)))
    val defaults = DefaultTemplate.nodes
    Document
      .build(
        resolved.schema,
        root,
        (RootNode(root, Vector("h0", "p1", "p2", "p3", "p4").map(id)) +: body) ++
          (HeadNode(
            head,
            defaults.collect { case part: HeadPartNode => part.id } ++ parts.map(_.id)
          ) +: defaults) ++ parts ++ story,
        Some(head)
      )
      .fold(violations => fail(violations.map(_.render).mkString("; ")), identity)

  /** A block's text, each field as `[kind]`. */
  private def textOf(document: DocumentRead, block: NodeId): String =
    document
      .childrenOf(block)
      .flatMap(document.node)
      .map {
        case text: TextNode   => text.text
        case field: FieldNode => s"[${field.field.toString.takeWhile(_ != '(')}]"
        case _                => "?"
      }
      .mkString

  private def merged(document: Document = template()): Document =
    MailMerge.merge(document).fold(error => fail(error.render), identity)

  "Merging every record" should "put each on pages of its own after a section break" in {
    val document = merged()
    val blocks   = document.childrenOf(root)
    blocks.length shouldBe 5 * 3 + 2
    val sections = blocks.flatMap(document.node).collect { case section: SectionNode => section }
    sections.length shouldBe 2
    blocks(5) shouldBe sections(0).id
    blocks(11) shouldBe sections(1).id
    Sections.of(document).map(_.blocks.length) shouldBe Vector(5, 5, 5)
    val paragraphs =
      blocks.filter(block => document.node(block).exists(_.isInstanceOf[ParagraphNode]))
    paragraphs.map(textOf(document, _)) shouldBe Vector(
      "Liebe Ada Lovelace,",
      "siehe [CrossReference] auf Seite [PageNumber]",
      "London",
      "Gruß",
      "Liebe Grace Hopper,",
      "siehe [CrossReference] auf Seite [PageNumber]",
      "",
      "Gruß",
      "Liebe Alan Turing,",
      "siehe [CrossReference] auf Seite [PageNumber]",
      "Wilmslow",
      "Gruß"
    )
    // One run where the values went, the field's marks on a value that stands alone.
    document.childrenOf(paragraphs(0)).length shouldBe 1
    document.node(document.childrenOf(paragraphs(2)).head) shouldBe
      Some(TextNode(id("p3-f"), "London", bold))
    // The first record keeps the main document's ids.
    blocks.take(5) shouldBe Vector("h0", "p1", "p2", "p3", "p4").map(id)
    MailMergeNode.of(document) shouldBe None
  }

  it should "begin each record with the first section's page setup, its headers and page 1" in {
    val document = merged()
    val sections = document.nodes.collect { case section: SectionNode => section }.toVector
    sections.foreach { section =>
      section.start shouldBe SectionStart.NextPage
      section.setup.get(PageNumbering) shouldBe
        Some(PageNumbering(NumberFormat.LowerRoman, Some(1)))
      section.setup.contains(OddEvenPages.propertyId) shouldBe false
      section.setup.get(PageSize) shouldBe Some(PageSize.A4)
    }
    Sections.of(document).map(_.setup.numbering.format).distinct shouldBe
      Vector(NumberFormat.LowerRoman)
    def header(holder: NodeId) =
      document.childrenOf(holder).flatMap(document.childrenOf).map(textOf(document, _))
    header(FirstSectionNode.fixedId) shouldBe Vector("An Lovelace")
    sections.map(section => header(section.id)) shouldBe Vector(
      Vector("An Hopper"),
      Vector("An Turing")
    )
  }

  it should "point a cross-reference of a record into that record" in {
    val document   = merged()
    val references = document.inDocumentOrder.collect {
      case FieldNode(_, FieldKind.CrossReference(target, _), _, _) => target
    }.toVector
    references.length shouldBe 3
    references.head shouldBe id("h0")
    references.distinct.length shouldBe 3
    references.foreach(target =>
      document.node(target).exists(_.isInstanceOf[HeadingNode]) shouldBe true
    )
  }

  it should "make a document the editor opens and JSON keeps" in {
    val document = merged()
    val session  = EditorSession
      .create(document, resolved, resolved.sessionConfig(errorSink = error => fail(error.render)))
      .fold(error => fail(error.toString), identity)
    session.document.size shouldBe document.size
    val json = DocumentJson
      .encodeToString(document, profile.json)
      .fold(errors => fail(errors.map(_.message).mkString("; ")), identity)
    val back = DocumentJson
      .decodeString(json, document.schema, profile.json)
      .fold(errors => fail(errors.map(_.message).mkString("; ")), _.document)
    back.inDocumentOrder.toVector shouldBe document.inDocumentOrder.toVector
  }

  "One letter per record" should "be the main document with that record's values" in {
    val letters = MailMerge.letters(template()).fold(error => fail(error.render), identity)
    letters.length shouldBe 3
    letters.map(letter => textOf(letter, id("p1"))) shouldBe
      Vector("Liebe Ada Lovelace,", "Liebe Grace Hopper,", "Liebe Alan Turing,")
    letters.foreach { letter =>
      letter.nodes.collect { case section: SectionNode => section } shouldBe empty
      MailMergeNode.of(letter) shouldBe None
    }
    val one = MailMerge
      .letter(template(None), Map("Vorname" -> "Barbara", "Name" -> "Liskov"))
      .fold(error => fail(error.render), identity)
    textOf(one, id("p1")) shouldBe "Liebe Barbara Liskov,"
    textOf(one, id("p3")) shouldBe ""
  }

  "A merge without records" should "say so" in {
    MailMerge.merge(template(None)) shouldBe Left(MergeError.NoRecipients)
    MailMerge.merge(template(), data.copy(records = Vector.empty)) shouldBe
      Left(MergeError.NoRecords)
    MailMerge.letters(template(None)) shouldBe Left(MergeError.NoRecipients)
  }

  "Recipients from text" should "read CSV, semicolons and tabs with RFC 4180's quotes" in {
    MergeTable.parse("Vorname,Name\r\nAda,Lovelace\r\nGrace,Hopper\r\n") shouldBe
      Right(
        MergeData(
          Vector("Vorname", "Name"),
          Vector(Vector("Ada", "Lovelace"), Vector("Grace", "Hopper"))
        )
      )
    MergeTable.parse("﻿Name;Ort\nTuring;\"Wilmslow; Cheshire\"\n\nHopper;") shouldBe
      Right(
        MergeData(
          Vector("Name", "Ort"),
          Vector(Vector("Turing", "Wilmslow; Cheshire"), Vector("Hopper", ""))
        )
      )
    MergeTable.parse("Name\tZitat\nAda\t\"Sie sagte \"\"ja\"\"\nund ging\"") shouldBe
      Right(MergeData(Vector("Name", "Zitat"), Vector(Vector("Ada", "Sie sagte \"ja\"\nund ging"))))
    MergeTable.parse(" Name , Ort \nAda") shouldBe
      Right(MergeData(Vector("Name", "Ort"), Vector(Vector("Ada"))))
  }

  it should "name the line of what it cannot read" in {
    MergeTable.parse("") shouldBe Left(
      MergeTableError(1, "The list has no header line with the columns.")
    )
    MergeTable.parse("Name,,Ort").left.map(_.line) shouldBe Left(1)
    MergeTable.parse("Name,Name").left.map(_.line) shouldBe Left(1)
    MergeTable.parse("Name,Ort\nAda,London\nGrace,New York,USA").left.map(_.line) shouldBe Left(3)
    MergeTable.parse("Name\nA\"da").left.map(_.line) shouldBe Left(2)
    MergeTable.parse("Name\n\"Ada").left.map(_.line) shouldBe Left(2)
  }

  it should "write back what it reads" in {
    val text = MergeTable.render(
      MergeData(Vector("Name", "Zitat"), Vector(Vector("Ada", "a, \"b\"\nc"), Vector("Grace", "")))
    )
    text shouldBe "Name,Zitat\r\nAda,\"a, \"\"b\"\"\nc\"\r\nGrace,\r\n"
    MergeTable.parse(text).map(MergeTable.render(_)) shouldBe Right(text)
  }
