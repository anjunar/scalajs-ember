package ember.editor.odt

import ember.editor.core.*
import ember.editor.document.*
import ember.editor.docx.*
import ember.editor.field.{FieldExtension, FieldHtml, FieldJsonCodecs, FieldKind, FieldNode, TocNode, TocSpec}
import ember.editor.format.*
import ember.editor.image.{ImageNode, MediaReference, PositivePixels}
import ember.editor.link.{LinkNode, LinkTarget, LinkUrlPolicy}
import ember.editor.list.{ListItemNode, ListKind, ListNode, ListNumbering}
import ember.editor.note.{NoteExtension, NoteHtml, NoteJsonCodecs, NoteKind, NoteNode}
import ember.editor.review.Review
import ember.editor.richtext.{BreakKind, BreakNode, HeadingLevel, HeadingNode, ParagraphNode, StandardMarks}
import ember.editor.section.*
import ember.editor.table.*

import scala.concurrent.{ExecutionContext, Future}

/** The Word level of the tests, a document of it with a little of everything ODT maps, and the
  * means to read a package.
  */
object OdtTesting:

  val pages: ProfileAddition =
    ProfileAddition(
      "pages",
      generator =>
        Vector(SectionExtension(generator), NoteExtension(generator), FieldExtension(generator)),
      SectionJsonCodecs.json ++ NoteJsonCodecs.json ++ FieldJsonCodecs.json,
      SectionHtml.html ++ NoteHtml.html ++ FieldHtml.html
    )

  /** The Word level with the review, as the Word demo has it. */
  val profile: DocumentProfile =
    new DocumentProfile(additions = Vector(DocxFormat.addition(), pages, Review.addition()))

  val schema: Schema =
    ExtensionResolver.resolve(profile.extensions(NodeIdGenerator.sequential("n"))) match
      case Right(value) => value.schema
      case Left(errors) => throw new IllegalStateException(errors.map(_.render).mkString("; "))

  def write(document: DocumentRead, media: DocxMediaStore)(using
      ExecutionContext
  ): Future[OdtExported] =
    OdtExport
      .write(document, media)
      .map(_.fold(error => throw new AssertionError(error.kind), identity))

  def read(bytes: Array[Byte], media: DocxMediaStore = DocxMediaStore.inMemory())(using
      ExecutionContext
  ): Future[OdtImported] =
    OdtImport
      .read(bytes, schema, media, NodeIdGenerator.sequential("n"))
      .map(_.fold(error => throw new AssertionError(error.toString), identity))

  /** A file of the package as text. */
  def part(bytes: Array[Byte], name: String)(using ExecutionContext): Future[String] =
    val archive =
      ZipArchive.open(bytes).fold(error => throw new AssertionError(error.kind), identity)
    archive
      .read(archive.entry(name).getOrElse(throw new AssertionError(s"no $name")))
      .map(_.flatMap(Utf8.decode).fold(error => throw new AssertionError(error.kind), identity))

  /** A package of these files, `mimetype` first and stored. */
  def pack(files: (String, String)*)(using ExecutionContext): Future[Array[Byte]] =
    ZipWriter
      .write(
        files.map((name, content) =>
          ZipItem(name, Utf8.encode(content), compress = name != "mimetype")
        )
      )
      .map(_.fold(error => throw new AssertionError(error.kind), identity))

  /** The namespaces of OpenDocument, for a file written by hand. */
  val namespaces: String =
    Odf.prefixes.map((prefix, uri) => s"""xmlns:$prefix="$uri"""").mkString(" ") +
      """ xmlns:manifest="urn:oasis:names:tc:opendocument:xmlns:manifest:1.0""""

  /** The text of the text blocks in the body, in order, lists and tables included. */
  def paragraphs(document: DocumentRead): Vector[String] =
    document
      .subtreeOf(document.rootId)
      .toVector
      .flatMap(document.node)
      .collect {
        case block: ParagraphNode => textOf(document, block.children)
        case block: HeadingNode   => textOf(document, block.children)
      }

  def textOf(document: DocumentRead, children: Vector[NodeId]): String =
    children.flatMap(document.node).collect { case text: TextNode => text.text }.mkString

  def nodesOf[A](document: DocumentRead)(pick: PartialFunction[EditorNode, A]): Vector[A] =
    document.nodes.toVector.collect(pick)

  /** The start of a PNG file that says its size: signature and header chunk, no picture data. */
  def header(width: Int, height: Int): Array[Byte] =
    def be32(value: Int) =
      Array((value >>> 24).toByte, (value >>> 16).toByte, (value >>> 8).toByte, value.toByte)
    Array[Byte](0x89.toByte, 'P', 'N', 'G', 13, 10, 26, 10, 0, 0, 0, 13, 'I', 'H', 'D', 'R') ++
      be32(width) ++ be32(height) ++ Array[Byte](8, 6, 0, 0, 0, 0, 0, 0, 0)

  /** A PNG of two by one pixels. */
  val png: Array[Byte] = Array(
    0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a, 0x00, 0x00, 0x00, 0x0d, 0x49, 0x48, 0x44, 0x52,
    0x00, 0x00, 0x00, 0x02, 0x00, 0x00, 0x00, 0x01, 0x08, 0x02, 0x00, 0x00, 0x00, 0x7b, 0x40, 0xe8,
    0xdd, 0x00, 0x00, 0x00, 0x0e, 0x49, 0x44, 0x41, 0x54, 0x78, 0x9c, 0x63, 0xf8, 0xcf, 0xc0, 0xf0,
    0x1f, 0x00, 0x05, 0x00, 0x01, 0xff, 0x56, 0xc7, 0x2f, 0x0d, 0x00, 0x00, 0x00, 0x00, 0x49, 0x45,
    0x4e, 0x44, 0xae, 0x42, 0x60, 0x82
  ).map(_.toByte)

  /** The nodes of one new document of the Word profile, each with an id of its own. */
  final class Blocks:
    private var next  = 0
    private val built = Vector.newBuilder[EditorNode]

    def id(): NodeId =
      next += 1
      NodeId(s"t$next")

    def add(node: EditorNode): NodeId =
      built += node
      node.id

    def text(value: String, marks: TextMark*): NodeId = add(
      TextNode(id(), value, MarkSet.of(marks*))
    )

    def paragraph(format: FormatSet, inlines: NodeId*): NodeId =
      add(ParagraphNode(id(), inlines.toVector, format))

    def para(value: String, properties: FormatProperty*): NodeId =
      paragraph(FormatSet.of(properties*), text(value))

    def item(blocks: NodeId*): NodeId = add(ListItemNode(id(), blocks.toVector))

    def cell(value: String, properties: FormatProperty*): NodeId =
      add(TableCellNode(id(), Vector(para(value)), format = FormatSet.of(properties*)))

    def document(
        blocks: Vector[NodeId],
        styles: Vector[StyleNode] = Vector.empty,
        head: Vector[EditorNode] = Vector.empty
    ): Document =
      val sheet = StyleSheetNode.of(DefaultTemplate.defaults, DefaultTemplate.styles ++ styles)
      val root  = RootNode(id(), blocks)
      val bare  = DefaultTemplate.headOf(id())
      val top   = bare.copy(children = bare.children ++ head.map(_.id))
      val nodes = built.result() ++ Vector(root, top, sheet) ++ DefaultTemplate.styles ++ styles ++
        (DefaultTemplate.numberingNode +: DefaultTemplate.definitions) ++ head
      Document
        .build(schema, root.id, nodes, Some(top.id))
        .fold(errors => throw new IllegalStateException(errors.mkString("; ")), identity)

  val Hint: StyleId = StyleId("Hinweis")

  val url = LinkUrlPolicy.default.parse("https://example.com/ember").toOption.get

  /** The sample: a heading, runs, a style of its own, a page break, lists, a table with merged
    * cells, a footnote, a link, fields, a table of contents, a second section across the page with
    * a picture, a header with the page number and metadata.
    */
  def sample(picture: MediaReference): Document =
    val b    = new Blocks
    val hint = StyleNode.of(
      Hint,
      StyleKind.Paragraph,
      name = "Hinweis",
      basedOn = Some(DefaultTemplate.Normal),
      next = Some(DefaultTemplate.Normal),
      format = StyleFormat(
        block = FormatSet.of(Shading(Color.rgb(0xe7f0fa)), IndentStart(Length.millimetres(5))),
        marks = MarkSet.of(StandardMarks.Emphasis)
      ),
      gallery = true
    )
    val heading = b.add(HeadingNode(b.id(), Vector(b.text("Überschrift")), HeadingLevel.H1))
    val runs    = b.paragraph(
      FormatSet.empty,
      b.text("Fett", StandardMarks.Strong),
      b.text(" und "),
      b.text("kursiv", StandardMarks.Emphasis),
      b.text(" a  b\tc "),
      b.text("rot", TextColor(Color.rgb(0xc00000)), FontSize.points(14))
    )
    val styled = b.para("Hinweis", ParagraphStyle(Hint), Alignment(Align.Center))
    val broken = b.paragraph(
      FormatSet.empty,
      b.text("vor"),
      b.add(BreakNode(b.id(), BreakKind.Page)),
      b.text("nach")
    )
    val nested  = b.add(ListNode(b.id(), Vector(b.item(b.para("zwei.a"))), ListKind.Unordered))
    val bullets = b.add(
      ListNode(
        b.id(),
        Vector(b.item(b.para("eins")), b.item(b.para("zwei"), nested)),
        ListKind.Unordered,
        format = FormatSet.of(ListNumbering(DefaultTemplate.Bullets))
      )
    )
    val numbers = b.add(
      ListNode(
        b.id(),
        Vector(b.item(b.para("drei"))),
        ListKind.Ordered,
        start = 3,
        format = FormatSet.of(ListNumbering(DefaultTemplate.Numbers))
      )
    )
    val table = b.add(
      TableNode(
        b.id(),
        Vector(
          b.add(
            TableRowNode(
              b.id(),
              Vector(b.cell("breit", ColumnSpan(2)), b.cell("", Covered)),
              FormatSet.of(RepeatHeaderRow(true))
            )
          ),
          b.add(
            TableRowNode(b.id(), Vector(b.cell("A", CellShading(Color.rgb(0xffff00))), b.cell("B")))
          )
        ),
        header = false,
        Vector.fill(2)(ColumnAlignment.Default),
        FormatSet.of(ColumnWidths(Vector(Length.millimetres(40), Length.millimetres(60))))
      )
    )
    val notes = b.paragraph(
      FormatSet.empty,
      b.text("Fußnote"),
      b.add(NoteNode(b.id(), NoteKind.Footnote, Vector(b.para("Notiztext")))),
      b.text(" Link "),
      b.add(LinkNode(b.id(), Vector(b.text("Ember")), LinkTarget(url))),
      b.text(" Seite "),
      b.add(FieldNode(b.id(), FieldKind.PageNumber, cached = "1")),
      b.text(" Datum "),
      b.add(FieldNode(b.id(), FieldKind.DateTime("dd.MM.yyyy"), cached = "17.12.2026")),
      b.text(" Titel "),
      b.add(FieldNode(b.id(), FieldKind.DocumentProperty("title"), cached = "Probe"))
    )
    val toc     = b.add(TocNode(b.id(), TocSpec(3)))
    val section = b.add(
      SectionNode(
        b.id(),
        FormatSet.of(PageSize(Length.millimetres(297), Length.millimetres(210)))
      )
    )
    val across = b.paragraph(
      FormatSet.empty,
      b.text("Querformat "),
      b.add(
        ImageNode(
          b.id(),
          picture,
          "Bild",
          Some("Titel"),
          PositivePixels.parse(40),
          PositivePixels.parse(20)
        )
      )
    )
    val header = b.add(
      HeaderFooterNode(
        b.id(),
        HeaderFooterRole.Header,
        HeaderFooterVariant.Default,
        Vector(
          b.paragraph(
            FormatSet.empty,
            b.text("Kopfzeile "),
            b.add(FieldNode(b.id(), FieldKind.PageNumber))
          )
        )
      )
    )
    val first = FirstSectionNode(
      FirstSectionNode.fixedId,
      FormatSet.of(
        PageSize(Length.millimetres(210), Length.millimetres(297)),
        PageMargins(
          Length.millimetres(25),
          Length.millimetres(20),
          Length.millimetres(25),
          Length.millimetres(20),
          Length.millimetres(12),
          Length.millimetres(10)
        )
      ),
      Vector(header)
    )
    val metadata = MetadataNode.of(
      Map("title" -> "Probe", "creator" -> "Ember", "keywords" -> "a, b", "company" -> "Anjunar")
    )
    b.document(
      Vector(heading, runs, styled, broken, bullets, numbers, table, notes, toc, section, across),
      Vector(hint),
      Vector(metadata, first)
    )
