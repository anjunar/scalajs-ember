package ember.editor.docx

import ember.editor.core.*
import ember.editor.document.*
import ember.editor.format.*
import ember.editor.json.{DocumentJson, JsonText, JsonValue}
import ember.editor.link.LinkNode
import ember.editor.richtext.{BreakNode, HeadingNode, ParagraphNode, StandardMarks}
import org.scalatest.flatspec.AsyncFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.concurrent.Future

/** Import and export of DOCX (docs/WORD-LEVEL-PLAN.md, 5.10): what DX1 maps, what it keeps, and the
  * round trip, on the JVM and on Scala.js.
  */
final class DocxRoundTripSpec extends AsyncFlatSpec with Matchers:

  implicit override def executionContext: scala.concurrent.ExecutionContext =
    TestPlatform.executionContext

  import DocxRoundTripSpec.*

  behavior of "the DOCX import"

  it should "map paragraphs, runs and styles and keep the rest where it stands" in {
    for imported <- read(Fixtures.docx())
    yield
      val document   = imported.document
      val paragraphs = blocks(document)
      paragraphs should have length 3
      val first = paragraphs(0).asInstanceOf[ParagraphNode]
      first.format.get(ParagraphStyle.propertyId) shouldBe Some(
        ParagraphStyle(StyleId("Vertragsklausel"))
      )
      first.format.get(Alignment.propertyId) shouldBe Some(Alignment(Align.Justify))
      texts(document, first.id) shouldBe Vector(
        "Sehr geehrte Frau Mustermann, ",
        "Größe & Maß\tEnde"
      )
      val bold = children(document, first.id).collect { case text: TextNode => text }.last
      bold.marks.contains(StandardMarks.Strong.markId) shouldBe true
      // The field codes are hidden atoms, the HYPERLINK field a link, the simple field a wrapper.
      val second = children(document, paragraphs(1).id)
      second.collect { case foreign: ForeignInlineNode => foreign.display }.distinct shouldBe
        Vector(ForeignDisplay.Hidden)
      second.collect { case link: LinkNode => link.target.url.value } shouldBe
        Vector("https://beispiel.invalid/geheimer-pfad?kunde=4711")
      val toc = second.collect { case text: TextNode if text.text == "Inhalt" => text }.head
      toc.marks
        .get(DocxWrap.markId)
        .collect { case wrap: DocxWrap => wrap.wrappers.map(_.shell) }
        .get
        .head should
        include("fldSimple")
      // The paragraph that ends a section keeps its section among its extras.
      paragraphs(1)
        .asInstanceOf[ParagraphNode]
        .format
        .get(DocxParagraphExtras.propertyId)
        .collect { case extras: DocxParagraphExtras =>
          extras.xml
        }
        .get should include("w:sectPr")
      val third = children(document, paragraphs(2).id)
      third.collect { case foreign: ForeignInlineNode => foreign.display.name } shouldBe
        Vector("Drawing", "Kundennummer")
      third.collect { case break: BreakNode => break } should have length 1
      val inserted = third.collect { case text: TextNode if text.text == "eingefügt" => text }.head
      inserted.marks.contains(DocxWrap.markId) shouldBe true
      // The style sheet holds the file's style; the settings are a preserved part.
      StyleSheet.of(document).style(StyleId("Vertragsklausel")).map(_.name) shouldBe
        Some("Vertragsklausel der Firma")
      PreservedPartNode.all(document).map(_.name) should contain allOf (
        "/word/document.xml",
        "/word/styles.xml",
        "/word/settings.xml"
      )
      imported.losses.map(_.kind).distinct should contain(DocxLossKind.PreservedOnly)
  }

  it should "give a heading style the key Ember knows, so that its paragraphs are headings" in {
    val styles =
      """<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
        |<w:style w:type="paragraph" w:default="1" w:styleId="Standard"><w:name w:val="Normal"/></w:style>
        |<w:style w:type="paragraph" w:styleId="berschrift1"><w:name w:val="heading 1"/><w:basedOn w:val="Standard"/><w:next w:val="Standard"/>
        |<w:pPr><w:keepNext/><w:spacing w:before="240" w:after="0"/><w:outlineLvl w:val="0"/></w:pPr>
        |<w:rPr><w:rFonts w:asciiTheme="majorHAnsi" w:hAnsiTheme="majorHAnsi"/><w:sz w:val="32"/></w:rPr></w:style>
        |</w:styles>""".stripMargin
    val body =
      """<w:p><w:pPr><w:pStyle w:val="berschrift1"/></w:pPr><w:r><w:t>Titel</w:t></w:r></w:p>
        |<w:p><w:r><w:t>Text</w:t></w:r></w:p>""".stripMargin
    for imported <- read(docx(body, styles = Some(styles)))
    yield
      val document = imported.document
      blocks(document).map(_.getClass.getSimpleName) shouldBe Vector("HeadingNode", "ParagraphNode")
      val sheet   = StyleSheet.of(document)
      val heading = sheet.style(StyleId("Heading1")).get
      heading.basedOn shouldBe Some(StyleId("Standard"))
      heading.format.block.get(KeepWithNext.propertyId) shouldBe Some(KeepWithNext(true))
      heading.format.block.get(OutlineLevel.propertyId) shouldBe Some(OutlineLevel(1))
      heading.format.marks.get(FontSize.markId) shouldBe Some(FontSize.halfPoints(32))
      sheet.default(StyleKind.Paragraph).map(_.styleId) shouldBe Some(StyleId("Standard"))
  }

  it should "resolve theme fonts and colours with tints" in {
    val theme =
      """<a:theme xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" name="Office"><a:themeElements>
        |<a:clrScheme name="Office"><a:dk1><a:sysClr val="windowText" lastClr="000000"/></a:dk1><a:lt1><a:sysClr val="window" lastClr="FFFFFF"/></a:lt1>
        |<a:dk2><a:srgbClr val="44546A"/></a:dk2><a:lt2><a:srgbClr val="E7E6E6"/></a:lt2><a:accent1><a:srgbClr val="4472C4"/></a:accent1>
        |</a:clrScheme><a:fontScheme name="Office"><a:majorFont><a:latin typeface="Calibri Light"/><a:ea typeface=""/><a:cs typeface=""/></a:majorFont>
        |<a:minorFont><a:latin typeface="Calibri"/><a:ea typeface=""/><a:cs typeface=""/></a:minorFont></a:fontScheme></a:themeElements></a:theme>""".stripMargin
    val body =
      """<w:p><w:r><w:rPr><w:rFonts w:asciiTheme="minorHAnsi" w:hAnsiTheme="minorHAnsi"/><w:color w:val="000000" w:themeColor="accent1" w:themeTint="99"/></w:rPr><w:t>Farbe</w:t></w:r></w:p>"""
    for imported <- read(docx(body, theme = Some(theme)))
    yield
      val text = children(imported.document, blocks(imported.document).head.id).collect {
        case t: TextNode => t
      }.head
      text.marks.get(FontFamily.markId) shouldBe Some(FontFamily(FontName("Calibri")))
      text.marks.get(TextColor.markId) shouldBe
        Some(
          TextColor(
            Color.Rgb(Theme.tinted(0x4472c4, 0x99), Some(ThemeColor("accent1", tint = 0x99)))
          )
        )
      // The theme link is not Ember's to write: the run keeps the element as the file had it.
      text.marks.contains(DocxRunExtras.markId) shouldBe true
  }

  it should "refuse a document that requires a namespace Ember does not know" in {
    val main =
      """<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"
        |  xmlns:mc="http://schemas.openxmlformats.org/markup-compatibility/2006" xmlns:x="urn:x" mc:MustUnderstand="x">
        |<w:body><w:p/></w:body></w:document>""".stripMargin
    for result <- DocxImport.read(
        zipped(main),
        schema,
        DocxMediaStore.inMemory(),
        NodeIdGenerator.sequential("n")
      )
    yield result shouldBe Left(DocxError.MustUnderstand)
  }

  it should "read a strict document in the transitional names" in {
    val main =
      """<w:document xmlns:w="http://purl.oclc.org/ooxml/wordprocessingml/main"><w:body>
        |<w:p><w:pPr><w:jc w:val="end"/><w:ind w:start="720"/></w:pPr><w:r><w:rPr><w:b w:val="true"/><w:sz w:val="12pt"/></w:rPr><w:t>Streng</w:t></w:r></w:p>
        |</w:body></w:document>""".stripMargin
    for imported <- read(zipped(main))
    yield
      val paragraph = blocks(imported.document).head.asInstanceOf[ParagraphNode]
      paragraph.format.get(Alignment.propertyId) shouldBe Some(Alignment(Align.End))
      paragraph.format.get(IndentStart.propertyId) shouldBe Some(IndentStart(Length.twips(720)))
      val text = children(imported.document, paragraph.id).collect { case t: TextNode => t }.head
      text.marks.contains(StandardMarks.Strong.markId) shouldBe true
      text.marks.get(FontSize.markId) shouldBe Some(FontSize.points(12))
  }

  behavior of "the DOCX round trip"

  it should "give the same document after an export and an import" in {
    for
      first  <- read(Fixtures.docx())
      bytes  <- write(first.document)
      second <- read(bytes)
      third  <- write(second.document).flatMap(read)
    yield
      // The model is the same at once; the carriers after the first export, which leaves out the
      // picture nothing names and declares the extension namespace ignorable.
      withoutParts(second.document) shouldBe withoutParts(first.document)
      comparable(third.document) shouldBe comparable(second.document)
  }

  it should "write back what Ember does not map, and only the pictures content still names" in {
    for
      first <- read(Fixtures.docx())
      bytes <- write(first.document)
      parts <- names(bytes)
      main  <- part(bytes, "/word/document.xml")
      rels  <- part(bytes, "/word/_rels/document.xml.rels")
    yield
      parts should contain allOf ("/word/document.xml", "/word/styles.xml", "/word/settings.xml")
      // The picture the drawing never named goes; the link's relationship keeps its id.
      parts should not contain "/word/media/image1.png"
      rels should include("rId4")
      rels should not include "image1.png"
      main should include("w:sectPr")
      main should include("w:titlePg")
      main should include("Kundennummer")
      main should include("w:fldSimple")
      main should include("w:ins")
      main should include("<w:hyperlink r:id=\"rId4\"")
      main should not include "w:rsid"
  }

  it should "write a changed property into the element the file had, keeping what Ember does not model" in {
    val body =
      """<w:p><w:r><w:rPr><w:b/><w:bCs/><w:sz w:val="24"/><w:szCs w:val="24"/></w:rPr><w:t>Zwilling</w:t></w:r></w:p>"""
    for
      imported <- read(docx(body))
      document = imported.document
      text     = children(document, blocks(document).head.id).collect { case t: TextNode => t }.head
      changed  = Document
        .build(
          schema,
          document.rootId,
          document.nodes.toVector.map {
            case node if node.id == text.id =>
              text.withMarks(text.marks - StandardMarks.Strong.markId + FontSize.points(14))
            case node => node
          },
          document.headId
        )
        .fold(errors => fail(errors.toString), identity)
      bytes <- write(changed)
      main  <- part(bytes, "/word/document.xml")
    yield
      main should include("<w:bCs/>")
      main should include("<w:szCs w:val=\"24\"/>")
      main should include("<w:sz w:val=\"28\"/>")
      main should not include "<w:b/>"
  }

  it should "write a new document Word can open: document, styles, settings" in {
    val profile = DocxRoundTripSpec.profile
    val empty   = profile
      .emptyDocument(schema, NodeIdGenerator.sequential("e"))
      .fold(e => fail(e.toString), identity)
    for
      bytes <- write(empty)
      parts <- names(bytes)
      again <- read(bytes)
    yield
      parts shouldBe Vector("/word/document.xml", "/word/styles.xml", "/word/settings.xml")
      StyleSheet.of(again.document).styles.map(_.styleId) shouldBe StyleSheet
        .of(empty)
        .styles
        .filter(style => DocxStyles.mapped(style.kind))
        .map(_.styleId)
  }

  it should "keep its content through the JSON of the profile" in {
    for imported <- read(Fixtures.docx())
    yield
      val json = DocumentJson
        .encodeToString(imported.document, profile.json)
        .fold(e => fail(e.toString), identity)
      val back = DocumentJson
        .decodeString(json, schema, profile.json)
        .fold(e => fail(e.toString), _.document)
      DocumentJson.encodeToString(back, profile.json) shouldBe Right(json)
  }

object DocxRoundTripSpec:

  val profile: DocumentProfile = new DocumentProfile(additions = Vector(DocxFormat.addition()))

  val schema: Schema =
    ExtensionResolver.resolve(profile.extensions(NodeIdGenerator.sequential("n"))) match
      case Right(value) => value.schema
      case Left(errors) => throw new IllegalStateException(errors.map(_.render).mkString("; "))

  def read(bytes: Array[Byte])(using scala.concurrent.ExecutionContext): Future[DocxImported] =
    DocxImport
      .read(bytes, schema, DocxMediaStore.inMemory(), NodeIdGenerator.sequential("n"))
      .map(_.fold(error => throw new AssertionError(error.kind), identity))

  def write(document: DocumentRead)(using scala.concurrent.ExecutionContext): Future[Array[Byte]] =
    DocxExport
      .write(document, DocxMediaStore.inMemory())
      .map(_.fold(error => throw new AssertionError(error.kind), _.bytes))

  def names(bytes: Array[Byte])(using scala.concurrent.ExecutionContext): Future[Vector[String]] =
    OpcPackage
      .open(bytes)
      .map(_.parts.map(_.value).filterNot(_.endsWith(".rels")))
      .run
      .map(
        _.fold(error => throw new AssertionError(error.kind), identity)
      )

  def part(bytes: Array[Byte], name: String)(using
      scala.concurrent.ExecutionContext
  ): Future[String] =
    OpcPackage
      .open(bytes)
      .flatMap(_.readText(PartName.unsafe(name)))
      .run
      .map(
        _.fold(error => throw new AssertionError(error.kind), identity)
      )

  def blocks(document: DocumentRead): Vector[EditorNode] =
    document
      .node(document.rootId)
      .collect { case root: ElementNode => root.children.flatMap(document.node) }
      .get

  def children(document: DocumentRead, id: NodeId): Vector[EditorNode] =
    document
      .node(id)
      .collect { case element: ElementNode => element.children.flatMap(document.node) }
      .get

  def texts(document: DocumentRead, id: NodeId): Vector[String] =
    children(document, id).collect { case text: TextNode => text.text }

  /** The document as JSON without its preserved parts: the Ember model. */
  def withoutParts(document: Document): String =
    val nodes = document.nodes.toVector.filterNot(_.isInstanceOf[PreservedPartNode]).map {
      case head: HeadNode =>
        head.copy(children = head.children.filterNot(_.value.startsWith("ember.docx.part")))
      case other => other
    }
    val rebuilt = Document
      .build(schema, document.rootId, nodes, document.headId)
      .fold(e => throw new AssertionError(e.toString), identity)
    DocumentJson
      .encodeToString(rebuilt, profile.json)
      .fold(e => throw new AssertionError(e.toString), identity)

  /** The document as JSON, with the parts the export merges into compared by their XML. */
  def comparable(document: Document): String =
    val nodes = document.nodes.toVector.map {
      case part: PreservedPartNode =>
        part.content match
          case DocxPartContent.Xml(text) =>
            part.copy(content =
              DocxPartContent.Xml(
                XmlTree.parse(text).fold(_ => text, tree => XmlWriter.write(tree))
              )
            )
          case _ => part
      case other => other
    }
    val rebuilt = Document
      .build(schema, document.rootId, nodes, document.headId)
      .fold(e => throw new AssertionError(e.toString), identity)
    DocumentJson
      .encodeToString(rebuilt, profile.json)
      .fold(e => throw new AssertionError(e.toString), identity)

  private val wordNs = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"

  /** A package of one main part and nothing else. */
  def zipped(main: String): Array[Byte] =
    Fixtures.zip(
      Seq(
        Fixtures.deflated(
          "[Content_Types].xml",
          """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
            |<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
            |<Default Extension="xml" ContentType="application/xml"/>
            |<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
            |</Types>""".stripMargin
        ),
        Fixtures.deflated("_rels/.rels", Fixtures.packageRelationships),
        Fixtures.deflated("word/document.xml", main)
      )
    )

  /** A package with this body, and a style part and a theme where given. */
  def docx(body: String, styles: Option[String] = None, theme: Option[String] = None): Array[Byte] =
    val main =
      s"""<w:document xmlns:w="$wordNs" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><w:body>$body</w:body></w:document>"""
    val overrides =
      styles
        .map(_ =>
          """<Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>"""
        )
        .getOrElse("") +
        theme
          .map(_ =>
            """<Override PartName="/word/theme/theme1.xml" ContentType="application/vnd.openxmlformats-officedocument.theme+xml"/>"""
          )
          .getOrElse("")
    val rels =
      styles
        .map(_ =>
          """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>"""
        )
        .getOrElse("") +
        theme
          .map(_ =>
            """<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/theme" Target="theme/theme1.xml"/>"""
          )
          .getOrElse("")
    Fixtures.zip(
      Seq(
        Fixtures.deflated(
          "[Content_Types].xml",
          s"""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
             |<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
             |<Default Extension="xml" ContentType="application/xml"/>
             |<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
             |$overrides</Types>""".stripMargin
        ),
        Fixtures.deflated("_rels/.rels", Fixtures.packageRelationships),
        Fixtures.deflated("word/document.xml", main),
        Fixtures.deflated(
          "word/_rels/document.xml.rels",
          s"""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">$rels</Relationships>"""
        )
      ) ++ styles.map(Fixtures.deflated("word/styles.xml", _)) ++ theme.map(
        Fixtures.deflated("word/theme/theme1.xml", _)
      )
    )
