package ember.editor.odt

import ember.editor.core.*
import ember.editor.docx.*
import ember.editor.field.{FieldKind, FieldNode}
import ember.editor.format.*
import ember.editor.list.{ListKind, ListNode, ListNumbering}
import ember.editor.richtext.{HeadingLevel, HeadingNode, ParagraphNode, StandardMarks}
import ember.editor.section.*
import org.scalatest.flatspec.AsyncFlatSpec
import org.scalatest.matchers.should.Matchers

/** The ODT import of a file as LibreOffice writes one, written here by hand
  * (docs/WORD-LEVEL-PLAN.md, 5.13; WL10): its built-in styles as Word's, white space as
  * OpenDocument collapses it, tab stops from the indent, list styles as numbering definitions, the
  * page style with its header, what it loses, and the files it refuses.
  */
final class OdtImportSpec extends AsyncFlatSpec with Matchers:

  implicit override def executionContext: scala.concurrent.ExecutionContext =
    TestPlatform.executionContext

  import OdtTesting.*

  private val manifestXml =
    s"""<?xml version="1.0" encoding="UTF-8"?>
       |<manifest:manifest xmlns:manifest="urn:oasis:names:tc:opendocument:xmlns:manifest:1.0" manifest:version="1.3">
       | <manifest:file-entry manifest:full-path="/" manifest:version="1.3" manifest:media-type="application/vnd.oasis.opendocument.text"/>
       | <manifest:file-entry manifest:full-path="content.xml" manifest:media-type="text/xml"/>
       |</manifest:manifest>""".stripMargin

  private val stylesXml =
    s"""<?xml version="1.0" encoding="UTF-8"?>
       |<office:document-styles $namespaces office:version="1.3">
       | <office:font-face-decls>
       |  <style:font-face style:name="Liberation Serif" svg:font-family="'Liberation Serif'"/>
       | </office:font-face-decls>
       | <office:styles>
       |  <style:default-style style:family="paragraph">
       |   <style:paragraph-properties fo:orphans="2" fo:widows="2" style:writing-mode="page" style:tab-stop-distance="1.251cm"/>
       |   <style:text-properties style:font-name="Liberation Serif" fo:font-size="12pt" fo:language="de" fo:country="DE" fo:hyphenate="true"/>
       |  </style:default-style>
       |  <style:style style:name="Standard" style:family="paragraph" style:class="text"/>
       |  <style:style style:name="Heading" style:family="paragraph" style:parent-style-name="Standard" style:next-style-name="Text_20_body">
       |   <style:text-properties fo:font-size="14pt"/>
       |  </style:style>
       |  <style:style style:name="Text_20_body" style:display-name="Text body" style:family="paragraph" style:parent-style-name="Standard">
       |   <style:paragraph-properties fo:margin-top="0cm" fo:margin-bottom="0.247cm"/>
       |  </style:style>
       |  <style:style style:name="Heading_20_1" style:display-name="Heading 1" style:family="paragraph" style:parent-style-name="Heading" style:default-outline-level="1">
       |   <style:text-properties fo:font-weight="bold"/>
       |  </style:style>
       |  <style:style style:name="Emphasis" style:family="text">
       |   <style:text-properties fo:font-style="italic"/>
       |  </style:style>
       |  <text:list-style style:name="Bullets" style:display-name="Aufzählung">
       |   <text:list-level-style-bullet text:level="1" text:bullet-char="•">
       |    <style:list-level-properties text:list-level-position-and-space-mode="label-alignment">
       |     <style:list-level-label-alignment text:label-followed-by="listtab" text:list-tab-stop-position="0.635cm" fo:text-indent="-0.635cm" fo:margin-left="0.635cm"/>
       |    </style:list-level-properties>
       |   </text:list-level-style-bullet>
       |  </text:list-style>
       |  <text:outline-style style:name="Outline">
       |   <text:outline-level-style text:level="1" style:num-format=""/>
       |  </text:outline-style>
       |  <text:linenumbering-configuration text:number-lines="false" text:offset="0.499cm" style:num-format="1" text:number-position="left" text:increment="5"/>
       | </office:styles>
       | <office:automatic-styles>
       |  <style:page-layout style:name="pm1">
       |   <style:page-layout-properties fo:page-width="21.001cm" fo:page-height="29.7cm" style:num-format="i" fo:margin-top="1cm" fo:margin-bottom="2cm" fo:margin-left="2cm" fo:margin-right="2cm"/>
       |   <style:header-style>
       |    <style:header-footer-properties fo:min-height="0.5cm" fo:margin-bottom="0.5cm"/>
       |   </style:header-style>
       |   <style:footer-style/>
       |  </style:page-layout>
       | </office:automatic-styles>
       | <office:master-styles>
       |  <style:master-page style:name="Standard" style:page-layout-name="pm1">
       |   <style:header>
       |    <text:p text:style-name="Standard">Kopf <text:page-number text:select-page="current">i</text:page-number></text:p>
       |   </style:header>
       |  </style:master-page>
       | </office:master-styles>
       |</office:document-styles>""".stripMargin

  private val contentXml =
    s"""<?xml version="1.0" encoding="UTF-8"?>
       |<office:document-content $namespaces office:version="1.3">
       | <office:automatic-styles>
       |  <style:style style:name="P1" style:family="paragraph" style:parent-style-name="Text_20_body">
       |   <style:paragraph-properties fo:margin-left="1cm">
       |    <style:tab-stops><style:tab-stop style:position="2cm"/></style:tab-stops>
       |   </style:paragraph-properties>
       |  </style:style>
       |  <style:style style:name="T1" style:family="text">
       |   <style:text-properties fo:font-weight="bold"/>
       |  </style:style>
       |  <text:list-style style:name="L1">
       |   <text:list-level-style-number text:level="1" style:num-suffix="." style:num-format="1">
       |    <style:list-level-properties text:list-level-position-and-space-mode="label-alignment">
       |     <style:list-level-label-alignment text:label-followed-by="listtab" fo:text-indent="-0.635cm" fo:margin-left="1.27cm"/>
       |    </style:list-level-properties>
       |   </text:list-level-style-number>
       |   <text:list-level-style-number text:level="2" style:num-suffix=")" style:num-format="a" text:display-levels="2"/>
       |  </text:list-style>
       | </office:automatic-styles>
       | <office:body>
       |  <office:text>
       |   <text:sequence-decls/>
       |   <text:h text:style-name="Heading_20_1" text:outline-level="1">Titel</text:h>
       |   <text:p text:style-name="P1">
       |      Erster   Absatz <text:span text:style-name="T1">fett</text:span>,<text:s text:c="2"/>zwei<text:tab/>Tab
       |   </text:p>
       |   <text:p text:style-name="Text_20_body">mit <text:span text:style-name="Emphasis">Betonung</text:span><office:annotation><dc:creator>x</dc:creator><text:p>Kommentar</text:p></office:annotation></text:p>
       |   <text:list text:style-name="L1">
       |    <text:list-item><text:p>eins</text:p><text:list><text:list-item><text:p>eins.a</text:p></text:list-item></text:list></text:list-item>
       |    <text:list-item><text:p>zwei</text:p></text:list-item>
       |   </text:list>
       |   <text:list text:style-name="Bullets"><text:list-item><text:p>Punkt</text:p></text:list-item></text:list>
       |   <text:p>Datum <text:date style:data-style-name="N1">17.12.2026</text:date><text:date text:fixed="true">1.1.2000</text:date></text:p>
       |  </office:text>
       | </office:body>
       |</office:document-content>""".stripMargin

  private val settingsXml =
    s"""<?xml version="1.0" encoding="UTF-8"?>
       |<office:document-settings $namespaces office:version="1.3">
       | <office:settings>
       |  <config:config-item-set config:name="ooo:configuration-settings">
       |   <config:config-item config:name="TabsRelativeToIndent" config:type="boolean">true</config:config-item>
       |  </config:config-item-set>
       | </office:settings>
       |</office:document-settings>""".stripMargin

  private val metaXml =
    s"""<?xml version="1.0" encoding="UTF-8"?>
       |<office:document-meta $namespaces office:version="1.3">
       | <office:meta>
       |  <meta:generator>LibreOffice</meta:generator>
       |  <dc:title>Handgeschrieben</dc:title>
       |  <meta:keyword>eins</meta:keyword><meta:keyword>zwei</meta:keyword>
       |  <meta:user-defined meta:name="Company">Anjunar</meta:user-defined>
       | </office:meta>
       |</office:document-meta>""".stripMargin

  private def libreOffice(content: String = contentXml) =
    pack(
      "mimetype"              -> Odf.TextType,
      "META-INF/manifest.xml" -> manifestXml,
      "content.xml"           -> content,
      "styles.xml"            -> stylesXml,
      "settings.xml"          -> settingsXml,
      "meta.xml"              -> metaXml
    )

  behavior of "the ODT import of a LibreOffice file"

  it should "read LibreOffice's default and heading styles as Word's" in {
    for
      bytes    <- libreOffice()
      imported <- read(bytes)
    yield
      val document = imported.document
      val sheet    = StyleSheet.of(document)
      sheet.default(StyleKind.Paragraph).map(_.styleId) shouldBe Some(DefaultTemplate.Normal)
      val heading = sheet.style(DefaultTemplate.heading(1)).get
      heading.name shouldBe "Heading 1"
      heading.basedOn shouldBe Some(StyleId("Heading"))
      heading.format.block.get(OutlineLevel) shouldBe Some(OutlineLevel(1))
      heading.format.marks.contains(StandardMarks.Strong.markId) shouldBe true
      sheet.style(StyleId("Text_20_body")).map(_.name) shouldBe Some("Text body")
      sheet.style(StyleId("Heading")).flatMap(_.next) shouldBe Some(StyleId("Text_20_body"))
      sheet.defaults.marks.get(FontFamily.markId) shouldBe Some(
        FontFamily(FontName("Liberation Serif"))
      )
      sheet.defaults.marks.get(Language.markId).map(_.toString) should not be empty
      val first = document.childrenOf(document.rootId).flatMap(document.node).head
      first shouldBe a[HeadingNode]
      first.asInstanceOf[HeadingNode].level shouldBe HeadingLevel.H1
      first.asInstanceOf[HeadingNode].format.get(ParagraphStyle) shouldBe None
  }

  it should "collapse white space as OpenDocument does and measure tab stops from the margin" in {
    for
      bytes    <- libreOffice()
      imported <- read(bytes)
    yield
      val document = imported.document
      paragraphs(document)
        .take(3) shouldBe Vector("Titel", "Erster Absatz fett,  zwei\tTab ", "mit Betonung")
      val second =
        document.childrenOf(document.rootId).flatMap(document.node)(1).asInstanceOf[ParagraphNode]
      second.format.get(ParagraphStyle) shouldBe Some(ParagraphStyle(StyleId("Text_20_body")))
      second.format.get(IndentStart) shouldBe Some(IndentStart(Length.millimetres(10)))
      second.format.get(TabStops).map(_.stops.map(_.position)) shouldBe Some(
        Vector(Length.millimetres(30))
      )
      val texts = nodesOf(document) { case text: TextNode => text }
      texts.find(_.text == "fett").get.marks.contains(StandardMarks.Strong.markId) shouldBe true
      texts.find(_.text == "Betonung").get.marks.get(CharacterStyle.markId) shouldBe Some(
        CharacterStyle(StyleId("Emphasis"))
      )
  }

  it should "read list styles as numbering definitions" in {
    for
      bytes    <- libreOffice()
      imported <- read(bytes)
    yield
      val document = imported.document
      val lists    = document.childrenOf(document.rootId).flatMap(document.node).collect {
        case list: ListNode => list
      }
      lists.map(_.kind) shouldBe Vector(ListKind.Ordered, ListKind.Unordered)
      lists.map(_.format.get(ListNumbering).map(_.definition.value)) shouldBe Vector(
        Some("L1"),
        Some("Bullets")
      )
      val catalog = NumberingCatalog.of(document)
      val numbers = catalog.definition(NumberingId("L1")).get
      numbers.levels.map(level => (level.format, level.pattern)) shouldBe Vector(
        (NumberFormat.Decimal, "%1."),
        (NumberFormat.LowerLetter, "%1.%2)")
      )
      numbers.levels.head.block.get(IndentStart) shouldBe Some(IndentStart(Length.emu(457200)))
      numbers.levels.head.block.get(FirstLineIndent) shouldBe Some(
        FirstLineIndent(Length.emu(-228600))
      )
      catalog.definition(NumberingId("Bullets")).map(_.name) shouldBe Some("Aufzählung")
      catalog.definition(DefaultTemplate.Numbers) should not be empty
      paragraphs(document).slice(3, 7) shouldBe Vector("eins", "eins.a", "zwei", "Punkt")
  }

  it should "read the page style, its header, the fields and the metadata" in {
    for
      bytes    <- libreOffice()
      imported <- read(bytes)
    yield
      val document = imported.document
      val section  = Sections.of(document).head
      section.setup.margins.top shouldBe Length.millimetres(20)
      section.setup.margins.header shouldBe Length.millimetres(10)
      section.setup.margins.start shouldBe Length.millimetres(20)
      section.setup.numbering.format shouldBe NumberFormat.LowerRoman
      FirstSectionNode.of(document).get.setup.get(Hyphenation) shouldBe Some(
        Hyphenation(auto = true)
      )
      FirstSectionNode.of(document).get.setup.get(LineNumbering) shouldBe None
      val header = HeaderFooters
        .storyOf(document, Vector(section), 0, HeaderFooterRole.Header, HeaderFooterVariant.Default)
        .get
      val inHeader = document.subtreeOf(header.id).toVector.flatMap(document.node)
      inHeader.collect { case field: FieldNode => field.field } shouldBe Vector(
        FieldKind.PageNumber
      )
      val fields = nodesOf(document) { case field: FieldNode => field }
      fields.map(_.field) should contain(FieldKind.DateTime("yyyy-MM-dd"))
      paragraphs(document).last shouldBe "Datum 1.1.2000"
      val metadata = MetadataNode.of(document).get
      (metadata.title, metadata.keywords, metadata.company) shouldBe (
        "Handgeschrieben",
        "eins, zwei",
        "Anjunar"
      )
  }

  it should "report the comments it leaves out and LibreOffice's default tab stops" in {
    for
      bytes    <- libreOffice()
      imported <- read(bytes)
    yield
      val found = imported.losses.map(loss => (loss.kind, loss.what))
      found should contain((DocxLossKind.DroppedContent, "comments"))
      found should contain((DocxLossKind.DroppedProperty, "the distance of default tab stops"))
  }

  it should "read a date's data style as Word's picture" in {
    val dated = contentXml
      .replace(
        "</office:automatic-styles>",
        """<number:date-style style:name="N1"><number:day number:style="long"/><number:text>.</number:text>""" +
          """<number:month number:style="long"/><number:text>.</number:text><number:year number:style="long"/></number:date-style>""" +
          "</office:automatic-styles>"
      )
    for
      bytes    <- libreOffice(dated)
      imported <- read(bytes)
    yield nodesOf(imported.document) { case field: FieldNode => field.field } should contain(
      FieldKind.DateTime("dd.MM.yyyy")
    )
  }

  behavior of "the ODT import of other files"

  it should "refuse an encrypted file" in {
    val encrypted = manifestXml.replace(
      """<manifest:file-entry manifest:full-path="content.xml" manifest:media-type="text/xml"/>""",
      """<manifest:file-entry manifest:full-path="content.xml" manifest:media-type="text/xml">""" +
        """<manifest:encryption-data manifest:checksum-type="SHA1/1K" manifest:checksum="AAAA"/></manifest:file-entry>"""
    )
    for
      bytes <- pack(
        "mimetype"              -> Odf.TextType,
        "META-INF/manifest.xml" -> encrypted,
        "content.xml"           -> "x"
      )
      result <- OdtImport.read(
        bytes,
        schema,
        DocxMediaStore.inMemory(),
        NodeIdGenerator.sequential("n")
      )
    yield result shouldBe Left(DocxError.Protected)
  }

  it should "refuse a spreadsheet and a file without content" in {
    for
      sheet <- pack(
        "mimetype"    -> "application/vnd.oasis.opendocument.spreadsheet",
        "content.xml" -> "x"
      )
      bare  <- pack("mimetype" -> Odf.TextType)
      first <- OdtImport.read(
        sheet,
        schema,
        DocxMediaStore.inMemory(),
        NodeIdGenerator.sequential("n")
      )
      second <- OdtImport.read(
        bare,
        schema,
        DocxMediaStore.inMemory(),
        NodeIdGenerator.sequential("n")
      )
    yield
      first.left.map(_.kind).left.toOption.exists(_.contains("spreadsheet")) shouldBe true
      second shouldBe Left(DocxError.MissingPart("content.xml"))
  }

  it should "read the smallest text document" in {
    val content =
      s"""<office:document-content $namespaces office:version="1.3"><office:body><office:text/></office:body></office:document-content>"""
    for
      bytes    <- pack("mimetype" -> Odf.TextType, "content.xml" -> content)
      imported <- read(bytes)
    yield paragraphs(imported.document) shouldBe Vector("")
  }

  behavior of "the ODT import of what LibreOffice writes otherwise"

  private val pagedStyles =
    s"""<?xml version="1.0" encoding="UTF-8"?>
       |<office:document-styles $namespaces office:version="1.3">
       | <office:automatic-styles>
       |  <style:style style:name="MP1" style:family="paragraph" style:parent-style-name="Standard"><style:paragraph-properties fo:text-align="end"/></style:style>
       |  <style:style style:name="MP2" style:family="paragraph" style:parent-style-name="Standard"><style:paragraph-properties fo:text-align="end"/></style:style>
       |  <style:page-layout style:name="pm1"><style:page-layout-properties fo:page-width="21cm" fo:page-height="29.7cm"/></style:page-layout>
       |  <style:page-layout style:name="pm2"><style:page-layout-properties fo:page-width="29.7cm" fo:page-height="21cm"/></style:page-layout>
       | </office:automatic-styles>
       | <office:master-styles>
       |  <style:master-page style:name="Standard" style:page-layout-name="pm1">
       |   <style:header><text:p text:style-name="MP1">Kopf <text:page-number text:select-page="current">1</text:page-number></text:p></style:header>
       |  </style:master-page>
       |  <style:master-page style:name="Landscape" style:page-layout-name="pm2">
       |   <style:header><text:p text:style-name="MP2">Kopf <text:page-number text:select-page="current">2</text:page-number></text:p></style:header>
       |   <style:header-left><text:p>Links</text:p></style:header-left>
       |  </style:master-page>
       | </office:master-styles>
       |</office:document-styles>""".stripMargin

  private val pagedContent =
    s"""<?xml version="1.0" encoding="UTF-8"?>
       |<office:document-content $namespaces office:version="1.3">
       | <office:automatic-styles>
       |  <style:style style:name="P1" style:family="paragraph" style:master-page-name="Landscape"/>
       |  <style:style style:name="P2" style:family="paragraph" style:list-style-name="L1"/>
       |  <text:list-style style:name="L1"><text:list-level-style-number text:level="1" style:num-suffix="." style:num-format="I"/></text:list-style>
       | </office:automatic-styles>
       | <office:body>
       |  <office:text>
       |   <text:p>Hoch</text:p>
       |   <text:p text:style-name="P1">Quer <draw:custom-shape text:anchor-type="char" draw:name="Text Box" svg:width="5cm" svg:height="2cm"><text:p>Im Textfeld</text:p><draw:enhanced-geometry draw:type="rectangle"/></draw:custom-shape></text:p>
       |   <text:list><text:list-item><text:p text:style-name="P2">römisch</text:p></text:list-item></text:list>
       |  </office:text>
       | </office:body>
       |</office:document-content>""".stripMargin

  private def paged =
    pack(
      "mimetype"              -> Odf.TextType,
      "META-INF/manifest.xml" -> manifestXml,
      "content.xml"           -> pagedContent,
      "styles.xml"            -> pagedStyles
    )

  private def stories(document: DocumentRead, children: Vector[NodeId]) =
    children.flatMap(document.node).collect { case story: HeaderFooterNode =>
      (story.role, story.variant, paragraphsOf(document, story.children))
    }

  private def paragraphsOf(document: DocumentRead, children: Vector[NodeId]) =
    children.flatMap(document.node).collect { case block: ParagraphNode =>
      textOf(document, block.children)
    }

  it should "carry a header over to the next page style where only its fields' values differ" in {
    for
      bytes    <- paged
      imported <- read(bytes)
    yield
      val document = imported.document
      val first    = FirstSectionNode.of(document).get
      // Odd and even pages differ; the first page style has no left header, so its left pages show
      // the plain one, which the even story repeats.
      stories(document, first.children) shouldBe Vector(
        (HeaderFooterRole.Header, HeaderFooterVariant.Default, Vector("Kopf ")),
        (HeaderFooterRole.Header, HeaderFooterVariant.Even, Vector("Kopf "))
      )
      val section = document.childrenOf(document.rootId).flatMap(document.node).collect {
        case found: SectionNode => found
      }
      section.length shouldBe 1
      section.head.setup.get(PageSize).exists(_.landscape) shouldBe true
      stories(document, section.head.children) shouldBe Vector(
        (HeaderFooterRole.Header, HeaderFooterVariant.Even, Vector("Links"))
      )
  }

  it should "take a list's style from its first paragraph where the list names none" in {
    for
      bytes    <- paged
      imported <- read(bytes)
    yield
      val lists = nodesOf(imported.document) { case list: ListNode => list }
      lists.map(_.format.get(ListNumbering).map(_.definition.value)) shouldBe Vector(Some("L1"))
      lists.head.kind shouldBe ListKind.Ordered
      imported.losses.map(_.what) should not contain "the list style of a paragraph"
  }

  it should "read a shape with text, as LibreOffice writes a Word text box, as a text box" in {
    for
      bytes    <- paged
      imported <- read(bytes)
    yield
      val boxes = nodesOf(imported.document) { case box: TextBoxNode => box }
      boxes.map(box => paragraphsOf(imported.document, box.children)) shouldBe Vector(
        Vector("Im Textfeld")
      )
      boxes.head.width shouldBe Length.millimetres(50)
      imported.losses.map(_.what) should contain("the outline of a shape, read as a text box")
  }
