package ember.editor.docx

import ember.editor.core.*
import ember.editor.document.*
import ember.editor.format.*
import ember.editor.json.{DocumentJson, JsonText, JsonValue}
import ember.editor.link.{LinkNode, LinkTarget, LinkUrlPolicy}
import ember.editor.richtext.{BreakNode, HeadingNode, ParagraphNode, StandardMarks}
import ember.editor.field.{FieldExtension, FieldHtml, FieldJsonCodecs, FieldKind, FieldNode}
import ember.editor.note.{NoteExtension, NoteHtml, NoteJsonCodecs}
import ember.editor.section.*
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
      val paragraphs = blocks(document).filterNot(_.isInstanceOf[SectionNode])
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
      // PAGE is a field, the field Ember does not know a raw one, the HYPERLINK field a link, the
      // table of contents in one simple field a wrapper (DX3).
      val second = children(document, paragraphs(1).id)
      second.collect { case field: FieldNode => field.field } shouldBe
        Vector(FieldKind.PageNumber, FieldKind.Raw("Geheimwort mit Text"))
      second.collect { case field: FieldNode => field.cached } shouldBe Vector("1", "")
      second.collect { case foreign: ForeignInlineNode => foreign } shouldBe empty
      second.collect { case link: LinkNode => link.target.url.value } shouldBe
        Vector("https://beispiel.invalid/geheimer-pfad?kunde=4711")
      val toc = second.collect { case text: TextNode if text.text == "Inhalt" => text }.head
      toc.marks
        .get(DocxWrap.markId)
        .collect { case wrap: DocxWrap => wrap.wrappers.map(_.shell) }
        .get
        .head should
        include("fldSimple")
      // The paragraph that ends a section gives its properties to the first section, in the head;
      // the body's last section begins after it (DX3).
      paragraphs(1)
        .asInstanceOf[ParagraphNode]
        .format
        .get(DocxParagraphExtras.propertyId)
        .collect { case extras: DocxParagraphExtras => extras.xml }
        .getOrElse("") should not include "w:sectPr"
      blocks(document)(2) shouldBe a[SectionNode]
      val sections = Sections.of(document)
      sections.map(_.setup.size.landscape) shouldBe Vector(false, true)
      sections.map(_.setup.columns.count) shouldBe Vector(2, 1)
      sections.map(_.setup.titlePage) shouldBe Vector(false, true)
      sections(1).start shouldBe SectionStart.NextPage
      FirstSectionNode.of(document).map(_.setup.get(DocxSectionExtras.propertyId).nonEmpty) shouldBe
        Some(true)
      val third = children(document, paragraphs(2).id)
      third.collect { case foreign: ForeignInlineNode => foreign.display.name } shouldBe
        Vector("Picture", "Kundennummer")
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

  // F-DX1-3: what the first cut did not test.

  it should "read the document's properties and write them back, keeping the ones Ember does not name" in {
    val core =
      """<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties"
        | xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>Rahmenvertrag</dc:title><dc:creator>Muster AG</dc:creator>
        |<cp:keywords>Vertrag, Muster</cp:keywords><cp:lastModifiedBy>Beispiel GmbH</cp:lastModifiedBy></cp:coreProperties>""".stripMargin
    val app =
      """<Properties xmlns="http://schemas.openxmlformats.org/officeDocument/2006/extended-properties">
        |<Application>Microsoft Office Word</Application><Company>Beispiel GmbH</Company></Properties>""".stripMargin
    val bytes = docx(
      "<w:p><w:r><w:t>Text</w:t></w:r></w:p>",
      packageParts = Seq(
        ("docProps/core.xml", core, Wml.CoreType, Wml.CoreRel),
        ("docProps/app.xml", app, Wml.ExtendedType, Wml.ExtendedRel)
      )
    )
    for
      first <- read(bytes)
      metadata = MetadataNode.of(first.document).get
      renamed  = replaced(first.document) { case node: MetadataNode =>
        node.copy(title = "Rahmenvertrag 2027")
      }
      written  <- write(renamed)
      corePart <- part(written, "/docProps/core.xml")
      appPart  <- part(written, "/docProps/app.xml")
      second   <- read(written)
    yield
      metadata.title shouldBe "Rahmenvertrag"
      metadata.creator shouldBe "Muster AG"
      metadata.keywords shouldBe "Vertrag, Muster"
      metadata.company shouldBe "Beispiel GmbH"
      corePart should include("Rahmenvertrag 2027")
      corePart should include("<cp:lastModifiedBy>Beispiel GmbH</cp:lastModifiedBy>")
      appPart should include("<Application>Microsoft Office Word</Application>")
      MetadataNode.of(second.document).map(_.title) shouldBe Some("Rahmenvertrag 2027")
      MetadataNode.of(second.document).map(_.company) shouldBe Some("Beispiel GmbH")
  }

  it should "write several runs of one content control into that one control" in {
    val body =
      """<w:p><w:sdt><w:sdtPr><w:alias w:val="Feld"/><w:id w:val="7"/></w:sdtPr><w:sdtContent>
        |<w:r><w:t xml:space="preserve">Eins </w:t></w:r><w:r><w:rPr><w:b/></w:rPr><w:t>zwei</w:t></w:r>
        |</w:sdtContent></w:sdt><w:r><w:t xml:space="preserve"> danach</w:t></w:r></w:p>""".stripMargin
    for
      first   <- read(docx(body))
      written <- write(first.document)
      main    <- part(written, "/word/document.xml")
      second  <- read(written)
    yield
      main.split("<w:sdt>").length - 1 shouldBe 1
      main.split("w:id w:val=\"7\"").length - 1 shouldBe 1
      val inside = main.substring(main.indexOf("<w:sdtContent>"), main.indexOf("</w:sdtContent>"))
      inside should include("Eins ")
      inside should include("zwei")
      inside should not include "danach"
      withoutParts(second.document) shouldBe withoutParts(first.document)
  }

  it should "keep the marks of an empty paragraph's mark" in {
    val body = """<w:p><w:pPr><w:rPr><w:b/><w:sz w:val="28"/></w:rPr></w:pPr></w:p>"""
    for
      first   <- read(docx(body))
      written <- write(first.document)
      main    <- part(written, "/word/document.xml")
    yield
      val paragraph = blocks(first.document).head
      val only      = children(first.document, paragraph.id).collect { case t: TextNode => t }
      only.map(_.text) shouldBe Vector("")
      only.head.marks.contains(StandardMarks.Strong.markId) shouldBe true
      only.head.marks.get(FontSize.markId) shouldBe Some(FontSize.points(14))
      main should include("<w:pPr><w:rPr><w:b/><w:sz w:val=\"28\"/></w:rPr></w:pPr>")
  }

  it should "report what it drops and what it only keeps, by kind" in {
    val body =
      """<w:p><w:r><w:t>Vor</w:t><w:br w:clear="all"/><w:t>nach</w:t></w:r>
        |<w:r><w:object w:dxaOrig="10" w:dyaOrig="10"/></w:r></w:p>""".stripMargin
    for imported <- read(docx(body))
    yield
      val losses = imported.losses.map(loss => (loss.kind, loss.what))
      losses should contain(DocxLossKind.DroppedProperty -> "w:br/@w:clear")
      losses should contain(DocxLossKind.PreservedOnly -> s"{$wordNs}object")
  }

  it should "leave a link the policy refuses as Word wrote it, and write it back" in {
    val body =
      """<w:p><w:hyperlink r:id="rId9"><w:r><w:t>Klick</w:t></w:r></w:hyperlink></w:p>"""
    val bytes = docx(
      body,
      relationships =
        """<Relationship Id="rId9" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/hyperlink" Target="javascript:alert(1)" TargetMode="External"/>"""
    )
    for
      first   <- read(bytes)
      written <- write(first.document)
      main    <- part(written, "/word/document.xml")
      rels    <- part(written, "/word/_rels/document.xml.rels")
    yield
      val paragraph = blocks(first.document).head
      children(first.document, paragraph.id).collect { case link: LinkNode => link } shouldBe empty
      val text = children(first.document, paragraph.id).collect { case t: TextNode => t }.head
      text.text shouldBe "Klick"
      text.marks.contains(DocxWrap.markId) shouldBe true
      first.losses.map(loss => (loss.kind, loss.what)) should contain(
        DocxLossKind.PreservedOnly -> "w:hyperlink"
      )
      main should include("<w:hyperlink r:id=\"rId9\"")
      rels should include("javascript:alert(1)")
  }

  it should "write a link inside an insertion as a field, which an insertion may hold (F-DX1-5)" in {
    val body =
      """<w:p><w:ins w:id="5" w:author="Muster" w:date="2026-01-01T00:00:00Z">
        |<w:r><w:t xml:space="preserve">Siehe </w:t></w:r>
        |<w:r><w:fldChar w:fldCharType="begin"/></w:r>
        |<w:r><w:instrText xml:space="preserve"> HYPERLINK "https://beispiel.invalid/a?b=c" \o "Ein \"Tipp\"" </w:instrText></w:r>
        |<w:r><w:fldChar w:fldCharType="separate"/></w:r>
        |<w:r><w:t>hier</w:t></w:r>
        |<w:r><w:fldChar w:fldCharType="end"/></w:r>
        |</w:ins></w:p>""".stripMargin
    for
      first   <- read(docx(body))
      written <- write(first.document)
      main    <- part(written, "/word/document.xml")
      second  <- read(written)
    yield
      val link = children(first.document, blocks(first.document).head.id).collect {
        case link: LinkNode => link
      }.head
      link.title shouldBe Some("Ein \"Tipp\"")
      main should not include "<w:hyperlink"
      main should include("HYPERLINK")
      main.split("<w:ins ").length - 1 shouldBe 1
      withoutParts(second.document) shouldBe withoutParts(first.document)
  }

  it should "give a link made in Ember a relationship id of its own" in {
    val styles =
      """<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
        |<w:style w:type="paragraph" w:default="1" w:styleId="Standard"><w:name w:val="Normal"/></w:style></w:styles>""".stripMargin
    for
      first <- read(docx("<w:p><w:r><w:t>Ziel</w:t></w:r></w:p>", styles = Some(styles)))
      document  = first.document
      paragraph = blocks(document).head.asInstanceOf[ParagraphNode]
      text      = children(document, paragraph.id).collect { case t: TextNode => t }.head
      url       = LinkUrlPolicy.default
        .parse("https://beispiel.invalid/neu")
        .fold(e => fail(e.toString), identity)
      linked = Document
        .build(
          schema,
          document.rootId,
          document.nodes.toVector.map {
            case node if node.id == paragraph.id =>
              paragraph.copy(children = Vector(NodeId("link")))
            case node => node
          } :+ LinkNode(NodeId("link"), Vector(text.id), LinkTarget(url)),
          document.headId
        )
        .fold(errors => fail(errors.toString), identity)
      written <- write(linked)
      main    <- part(written, "/word/document.xml")
      rels    <- part(written, "/word/_rels/document.xml.rels")
      second  <- read(written)
    yield
      val id = "<w:hyperlink r:id=\"([^\"]+)\"".r.findFirstMatchIn(main).map(_.group(1)).get
      id should not be "rId1"
      rels should include(s"""Id="$id"""")
      rels should include("https://beispiel.invalid/neu")
      rels should include("styles.xml")
      children(second.document, blocks(second.document).head.id).collect { case link: LinkNode =>
        link.url.value
      } shouldBe Vector("https://beispiel.invalid/neu")
  }

  it should "write a strict document back in the transitional names" in {
    val main =
      """<w:document xmlns:w="http://purl.oclc.org/ooxml/wordprocessingml/main"><w:body>
        |<w:p><w:r><w:t>Streng</w:t></w:r></w:p></w:body></w:document>""".stripMargin
    for
      first   <- read(zipped(main))
      written <- write(first.document)
      again   <- part(written, "/word/document.xml")
      second  <- read(written)
    yield
      again should include("http://schemas.openxmlformats.org/wordprocessingml/2006/main")
      again should not include "purl.oclc.org"
      withoutParts(second.document) shouldBe withoutParts(first.document)
  }

  // F-DX1-4: what the corpus run found between the first export and the second.

  it should "be the same document after one export, whatever the file's layout of its XML" in {
    val body =
      """
        |    <w:sdt>
        |      <w:sdtPr><w:id w:val="3"/></w:sdtPr>
        |      <w:sdtContent>
        |        <w:bookmarkStart w:id="1" w:name="Marke"/>
        |        <w:p w:rsidR="00A1B2C3" w:rsidRDefault="00A1B2C3" w14:paraId="1A2B3C4D" w14:textId="77777777">
        |          <w:pPr>
        |            <w:jc w:val="center"/>
        |            <w:kinsoku w:val="0"/>
        |            <w:spacing w:line="0" w:lineRule="atLeast"/>
        |          </w:pPr>
        |          <w:r><w:t>Im Block</w:t></w:r>
        |          <w:r><w:rPr><w:rFonts w:cs="Arial"/></w:rPr><w:t xml:space="preserve"></w:t></w:r>
        |          <w:r><w:t xml:space="preserve"> und weiter </w:t></w:r>
        |          <w:r w:rsidRPr="00D4E5F6">
        |            <w:rPr><w:highlight w:val="none"/><w:vertAlign w:val="baseline"/></w:rPr>
        |            <w:t>ohne</w:t>
        |          </w:r>
        |          <w:r><w:rPr><w:rFonts w:cs="Arial"/><w:szCs w:val="18"/></w:rPr><w:sym w:font="Wingdings" w:char="F0FC"/></w:r>
        |        </w:p>
        |        <w:bookmarkEnd w:id="1"/>
        |      </w:sdtContent>
        |    </w:sdt>
        |    <w:p><w:r><w:t>Danach</w:t></w:r></w:p>
        |""".stripMargin
    val main =
      s"""<w:document xmlns:w14="http://schemas.microsoft.com/office/word/2010/wordml"
         | xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
         | xmlns:mc="http://schemas.openxmlformats.org/markup-compatibility/2006" mc:Ignorable="w14"
         | xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>$body</w:body></w:document>""".stripMargin
    for
      first  <- read(zipped(main))
      second <- write(first.document).flatMap(read)
      third  <- write(second.document).flatMap(read)
    yield
      withoutParts(second.document) shouldBe withoutParts(first.document)
      comparable(third.document) shouldBe comparable(second.document)
      val document = first.document
      val runs     = blocks(document)
        .flatMap(block => children(document, block.id))
        .collect { case text: TextNode => text }
      // An empty run between two of the same marks parts them no more than no run does.
      runs.map(_.text) should contain("Im Block und weiter ")
      // A highlight or a position that is none is no mark: the run keeps it among its extras.
      val plain = runs.find(_.text == "ohne").get
      plain.marks.contains(Highlight.markId) shouldBe false
      plain.marks.contains(VerticalPosition.markId) shouldBe false
      extras(plain) should include("w:highlight")
      // The symbol's font is the run's family; its extras keep what the family does not say.
      val symbol = runs.find(_.text == "\uF0FC").get
      symbol.marks.get(FontFamily.markId) shouldBe
        Some(FontFamily(FontName("Wingdings", None, Some("Arial"))))
      extras(symbol) should include("w:szCs")
      extras(symbol) should not include "w:rFonts"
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

  /** The pages as `ember-layout` adds them, without that module: sections, notes and fields (DX3).
    */
  val pages: ProfileAddition =
    ProfileAddition(
      "pages",
      generator =>
        Vector(SectionExtension(generator), NoteExtension(generator), FieldExtension(generator)),
      SectionJsonCodecs.json ++ NoteJsonCodecs.json ++ FieldJsonCodecs.json,
      SectionHtml.html ++ NoteHtml.html ++ FieldHtml.html
    )

  /** The Word level: DOCX on the pages. */
  val profile: DocumentProfile =
    new DocumentProfile(additions = Vector(DocxFormat.addition(), pages))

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

  /** The XML of a text's run extras, or nothing. */
  def extras(text: TextNode): String =
    text.marks
      .get(DocxRunExtras.markId)
      .collect { case extras: DocxRunExtras => extras.xml }
      .getOrElse("")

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

  /** The document with the nodes `change` takes changed. */
  def replaced(document: Document)(change: PartialFunction[EditorNode, EditorNode]): Document =
    Document
      .build(
        schema,
        document.rootId,
        document.nodes.toVector.map(node => change.applyOrElse(node, identity[EditorNode])),
        document.headId
      )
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

  /** A package with this body, and a style part, a theme and a numbering part where given;
    * `packageParts` (name, content, content type, relationship type) hang at the package,
    * `relationships` are the main part's besides.
    */
  def docx(
      body: String,
      styles: Option[String] = None,
      theme: Option[String] = None,
      packageParts: Seq[(String, String, String, String)] = Seq.empty,
      relationships: String = "",
      numbering: Option[String] = None
  ): Array[Byte] =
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
          .getOrElse("") +
        numbering
          .map(_ =>
            """<Override PartName="/word/numbering.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.numbering+xml"/>"""
          )
          .getOrElse("") +
        packageParts
          .map((name, _, kind, _) => s"""<Override PartName="/$name" ContentType="$kind"/>""")
          .mkString
    val packageRels = packageParts.zipWithIndex.map { case ((name, _, _, kind), at) =>
      s"""<Relationship Id="rIdP$at" Type="$kind" Target="$name"/>"""
    }.mkString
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
          .getOrElse("") +
        numbering
          .map(_ =>
            """<Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/numbering" Target="numbering.xml"/>"""
          )
          .getOrElse("") + relationships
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
        Fixtures.deflated(
          "_rels/.rels",
          Fixtures.packageRelationships
            .replace("</Relationships>", packageRels + "</Relationships>")
        ),
        Fixtures.deflated("word/document.xml", main),
        Fixtures.deflated(
          "word/_rels/document.xml.rels",
          s"""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">$rels</Relationships>"""
        )
      ) ++ styles.map(Fixtures.deflated("word/styles.xml", _)) ++
        numbering.map(Fixtures.deflated("word/numbering.xml", _)) ++ theme.map(
          Fixtures.deflated("word/theme/theme1.xml", _)
        ) ++ packageParts.map((name, content, _, _) => Fixtures.deflated(name, content))
    )
