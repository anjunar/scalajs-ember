package ember.editor.docx

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.richtext.ParagraphNode
import ember.editor.section.*
import org.scalatest.flatspec.AsyncFlatSpec
import org.scalatest.matchers.should.Matchers

/** Sections of DOCX with their headers and footers (docs/WORD-LEVEL-PLAN.md, appendix B, DX3;
  * D-WL179 to D-WL183): Word's section properties at the end of a section become the setup of the
  * section they end, the first in the head, the headers and footers their stories, and back, on the
  * JVM and on Scala.js.
  */
final class DocxSectionSpec extends AsyncFlatSpec with Matchers:

  implicit override def executionContext: scala.concurrent.ExecutionContext =
    TestPlatform.executionContext

  import DocxRoundTripSpec.*
  import DocxSectionSpec.*

  behavior of "a DOCX section"

  it should "read Word's sections as Ember's, the first in the head, with their headers and footers" in {
    for imported <- read(sectioned())
    yield
      val document = imported.document
      blocks(document).map(_.getClass.getSimpleName) shouldBe Vector(
        "ParagraphNode",
        "ParagraphNode",
        "SectionNode",
        "ParagraphNode"
      )
      val first = FirstSectionNode.of(document).get
      first.setup.get(PageNumbering) shouldBe Some(PageNumbering(NumberFormat.LowerRoman, Some(1)))
      first.setup.get(TitlePage) shouldBe Some(TitlePage(true))
      first.setup.get(OddEvenPages) shouldBe Some(OddEvenPages(true))
      first.setup.get(PageMargins).map(_.top) shouldBe Some(Length.twips(1417))
      sectionExtras(first.setup) should include("docGrid")
      sectionExtras(first.setup) should include("headerReference")
      val sections = Sections.of(document)
      sections.map(_.start) shouldBe Vector(SectionStart.NextPage, SectionStart.OddPage)
      sections.map(_.setup.size.landscape) shouldBe Vector(false, true)
      sections.map(_.setup.columns.count) shouldBe Vector(1, 2)
      sections(1).setup.columns.separator shouldBe true
      sections.map(_.setup.verticalAlign) shouldBe Vector(PageAlign.Top, PageAlign.Center)
      // What the second leaves out is Word's default, not the first's.
      sections.map(_.setup.titlePage) shouldBe Vector(true, false)
      sections.map(_.setup.numbering) shouldBe Vector(
        PageNumbering(NumberFormat.LowerRoman, Some(1)),
        PageNumbering()
      )
      storiesOf(document, first.id) shouldBe Vector(
        ("Header", "Default", "Kopf"),
        ("Header", "First", "Erste Seite"),
        ("Footer", "Default", "Seite {1}")
      )
      val marker = blocks(document).collectFirst { case s: SectionNode => s }.get
      storiesOf(document, marker.id) shouldBe Vector(
        ("Header", "Default", "Kopf"),
        ("Header", "Even", "Gerade"),
        ("Footer", "Default", "Seite {1}")
      )
      // One part named by both sections is a story of each.
      val ids = (first.children ++ marker.children).toSet
      ids should have size 6
  }

  it should "give the same document after an export and an import, writing each story into its part" in {
    for
      first  <- read(sectioned())
      bytes  <- write(first.document)
      parts  <- names(bytes)
      main   <- part(bytes, "/word/document.xml")
      header <- part(bytes, "/word/header1.xml")
      second <- read(bytes)
      third  <- write(second.document).flatMap(read)
    yield
      withoutParts(second.document) shouldBe withoutParts(first.document)
      comparable(third.document) shouldBe comparable(second.document)
      parts.filter(_.contains("header")).sorted shouldBe Vector(
        "/word/header1.xml",
        "/word/header2.xml",
        "/word/header3.xml"
      )
      parts.filter(_.contains("footer")) shouldBe Vector("/word/footer1.xml")
      "<w:sectPr".r.findAllMatchIn(main).length shouldBe 2
      main should include("""<w:headerReference w:type="default" r:id="rIdH1"/>""")
      main should include("""<w:pgNumType w:fmt="lowerRoman" w:start="1"/>""")
      main should include("""<w:type w:val="oddPage"/>""")
      main should include("""<w:docGrid w:linePitch="360"/>""")
      // The paragraph that ended the first section ends it again.
      main.indexOf("<w:sectPr") should be < main.indexOf("Zwei")
      header should include("Kopf")
      header should include("w:hdr")
  }

  it should "write a changed story into a part of its own where another section shares the part" in {
    for
      first <- read(sectioned())
      changed = {
        val document = first.document
        val marker   = blocks(document).collectFirst { case s: SectionNode => s }.get
        val story    = children(document, marker.id).collectFirst {
          case h: HeaderFooterNode
              if h.variant == HeaderFooterVariant.Default &&
                h.role == HeaderFooterRole.Header =>
            h
        }.get
        val text = children(document, story.children.head).collectFirst { case t: TextNode =>
          t
        }.get
        replaced(document) { case found if found.id == text.id => text.copy(text = "Kopf zwei") }
      }
      bytes  <- write(changed)
      parts  <- names(bytes)
      first1 <- part(bytes, "/word/header1.xml")
      second <- read(bytes)
    yield
      first1 should include("Kopf")
      first1 should not include "Kopf zwei"
      parts.count(_.contains("header")) shouldBe 4
      val marker = blocks(second.document).collectFirst { case s: SectionNode => s }.get
      storiesOf(second.document, marker.id).head shouldBe ("Header", "Default", "Kopf zwei")
      storiesOf(second.document, FirstSectionNode.of(second.document).get.id).head shouldBe
        ("Header", "Default", "Kopf")
  }

  it should "write a section made in Ember with its page setup, headers and footers" in {
    for
      bytes    <- write(made)
      parts    <- names(bytes)
      main     <- part(bytes, "/word/document.xml")
      settings <- part(bytes, "/word/settings.xml")
      types    <- typesOf(bytes, Vector("/word/header1.xml", "/word/footer1.xml"))
      second   <- read(bytes)
    yield
      parts should contain allOf ("/word/header1.xml", "/word/header2.xml", "/word/footer1.xml")
      types shouldBe Vector(Some(Wml.HeaderType), Some(Wml.FooterType))
      settings should include("<w:evenAndOddHeaders/>")
      main should include("""<w:type w:val="continuous"/>""")
      main should include("""<w:pgNumType w:fmt="upperRoman"/>""")
      main should include("""w:orient="landscape"""")
      val sections = Sections.of(second.document)
      sections.map(_.start) shouldBe Vector(SectionStart.NextPage, SectionStart.Continuous)
      sections.map(_.setup.size.landscape) shouldBe Vector(false, true)
      sections.map(_.setup.columns.count) shouldBe Vector(1, 2)
      sections.map(_.setup.numbering.format) shouldBe Vector(
        NumberFormat.UpperRoman,
        NumberFormat.UpperRoman
      )
      FirstSectionNode.of(second.document).get.setup.get(OddEvenPages) shouldBe
        Some(OddEvenPages(true))
      storiesOf(second.document, FirstSectionNode.of(second.document).get.id) shouldBe Vector(
        ("Header", "Default", "Kopf neu"),
        ("Header", "Even", "Gerade neu")
      )
      val marker = blocks(second.document).collectFirst { case s: SectionNode => s }.get
      storiesOf(second.document, marker.id) shouldBe Vector(("Footer", "Default", "Fuß"))
  }

  it should "give a new document the page of the profile, A4 with Normal margins (F-LO-1)" in {
    val empty = profile
      .emptyDocument(schema, NodeIdGenerator.sequential("e"))
      .fold(e => fail(e.toString), identity)
    for main <- write(empty).flatMap(part(_, "/word/document.xml"))
    yield
      main should include("""<w:pgSz w:w="11906" w:h="16838"/>""")
      main should include("<w:pgMar ")
  }

  it should "end a section in a content control in the control's paragraph" in {
    val body =
      """<w:sdt><w:sdtPr><w:alias w:val="Block"/></w:sdtPr><w:sdtContent>
        |<w:p><w:pPr><w:sectPr><w:pgSz w:w="11906" w:h="16838"/></w:sectPr></w:pPr><w:r><w:t>Im Block</w:t></w:r></w:p>
        |</w:sdtContent></w:sdt>
        |<w:p><w:r><w:t>Danach</w:t></w:r></w:p>
        |<w:sectPr><w:pgSz w:w="16838" w:h="11906" w:orient="landscape"/></w:sectPr>""".stripMargin
    for
      first  <- read(docx(body))
      bytes  <- write(first.document)
      main   <- part(bytes, "/word/document.xml")
      second <- read(bytes)
    yield
      Sections.of(first.document).map(_.setup.size.landscape) shouldBe Vector(false, true)
      withoutParts(second.document) shouldBe withoutParts(first.document)
      val content = main.substring(main.indexOf("<w:sdtContent"), main.indexOf("</w:sdtContent>"))
      content should include("<w:sectPr>")
      "<w:sdt>".r.findAllMatchIn(main).length shouldBe 1
  }

  it should "write one reference to a story, and keep what it cannot read of a page" in {
    // The second section names its even header twice, the second time a part that is not there,
    // and gives its page numbers a format Word does not have.
    val doubled = sectioned((name, text) =>
      if name == "word/document.xml" then
        text
          .replace(
            """<w:headerReference w:type="even" r:id="rIdH3"/>""",
            """<w:headerReference w:type="even" r:id="rIdH3"/><w:headerReference w:type="even" r:id="rIdNone"/>"""
          )
          .replace("""<w:cols w:num="2"""", """<w:pgNumType w:fmt="nonsense"/><w:cols w:num="2"""")
      else text
    )
    for
      first  <- read(doubled)
      bytes  <- write(first.document)
      second <- read(bytes)
    yield
      val marker = blocks(first.document).collectFirst { case s: SectionNode => s }.get
      sectionExtras(marker.setup) should not include "rIdNone"
      sectionExtras(marker.setup) should include("""<w:pgNumType w:fmt="nonsense"/>""")
      first.losses.map(_.what) should contain(s"{$wordNs}headerReference repeated")
      storiesOf(first.document, marker.id).map(_._2) shouldBe Vector("Default", "Even", "Default")
      // What the section cannot read is not Word's default: it keeps the format it inherits.
      Sections.of(first.document).map(_.setup.numbering.format) shouldBe
        Vector(NumberFormat.LowerRoman, NumberFormat.LowerRoman)
      withoutParts(second.document) shouldBe withoutParts(first.document)
  }

  it should "keep the sections as DX1 did in a profile without the pages" in {
    val plain = new ember.editor.document.DocumentProfile(additions = Vector(DocxFormat.addition()))
    val small = ExtensionResolver
      .resolve(plain.extensions(NodeIdGenerator.sequential("n")))
      .fold(e => throw new AssertionError(e.toString), _.schema)
    for
      imported <- DocxImport
        .read(sectioned(), small, DocxMediaStore.inMemory(), NodeIdGenerator.sequential("n"))
        .map(_.fold(e => throw new AssertionError(e.kind), identity))
      bytes <- write(imported.document)
      main  <- part(bytes, "/word/document.xml")
    yield
      FirstSectionNode.of(imported.document) shouldBe None
      blocks(imported.document).map(_.getClass.getSimpleName).distinct shouldBe
        Vector("ParagraphNode")
      "<w:sectPr".r.findAllMatchIn(main).length shouldBe 2
      main should include("""<w:headerReference w:type="even" r:id="rIdH3"/>""")
  }

object DocxSectionSpec:

  private val wordNs = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
  private val relNs  = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"

  /** The content types of these parts. */
  def typesOf(bytes: Array[Byte], parts: Vector[String])(using
      scala.concurrent.ExecutionContext
  ): scala.concurrent.Future[Vector[Option[String]]] =
    OpcPackage
      .open(bytes)
      .map(opened => parts.map(name => opened.contentType(PartName.unsafe(name))))
      .run
      .map(_.fold(error => throw new AssertionError(error.kind), identity))

  def sectionExtras(setup: FormatSet): String =
    setup
      .get(DocxSectionExtras.propertyId)
      .collect { case extras: DocxSectionExtras => extras.xml }
      .getOrElse("")

  /** The stories of a section by role, variant and text. */
  def storiesOf(document: DocumentRead, section: NodeId): Vector[(String, String, String)] =
    DocxRoundTripSpec.children(document, section).collect { case story: HeaderFooterNode =>
      val text = story.children
        .flatMap(document.node)
        .map(paragraph =>
          DocxRoundTripSpec
            .children(document, paragraph.id)
            .collect {
              case text: TextNode                      => text.text
              case field: ember.editor.field.FieldNode => s"{${field.cached}}"
            }
            .mkString
        )
        .mkString("|")
      (story.role.toString, story.variant.toString, text)
    }

  private def story(root: String, text: String): String =
    s"""<w:$root xmlns:w="$wordNs" xmlns:r="$relNs"><w:p><w:r><w:t>$text</w:t></w:r></w:p></w:$root>"""

  /** Two sections, `change` applied to the text of each part: the first ends with a paragraph, A4
    * with a title page and Roman numbers, a header for its first page; the second landscape, on an
    * odd page, in two columns, with a header of its own for even pages and the first's default
    * header and footer; even pages have their own headers.
    */
  def sectioned(change: (String, String) => String = (_, text) => text): Array[Byte] =
    val margins =
      """<w:pgMar w:top="1417" w:right="1417" w:bottom="1134" w:left="1417" w:header="708" w:footer="708" w:gutter="0"/>"""
    val body =
      s"""<w:p><w:r><w:t>Eins</w:t></w:r></w:p>
         |<w:p><w:pPr><w:sectPr>
         |<w:headerReference w:type="default" r:id="rIdH1"/><w:headerReference w:type="first" r:id="rIdH2"/>
         |<w:footerReference w:type="default" r:id="rIdF1"/>
         |<w:pgSz w:w="11906" w:h="16838"/>$margins<w:pgNumType w:fmt="lowerRoman" w:start="1"/>
         |<w:cols w:space="708"/><w:titlePg/><w:docGrid w:linePitch="360"/>
         |</w:sectPr></w:pPr><w:r><w:t>Zwei</w:t></w:r></w:p>
         |<w:p><w:r><w:t>Drei</w:t></w:r></w:p>
         |<w:sectPr>
         |<w:headerReference w:type="default" r:id="rIdH1"/><w:headerReference w:type="even" r:id="rIdH3"/>
         |<w:footerReference w:type="default" r:id="rIdF1"/>
         |<w:type w:val="oddPage"/><w:pgSz w:w="16838" w:h="11906" w:orient="landscape"/>$margins
         |<w:cols w:num="2" w:space="720" w:sep="1"/><w:vAlign w:val="center"/><w:docGrid w:linePitch="360"/>
         |</w:sectPr>""".stripMargin
    val footer =
      s"""<w:ftr xmlns:w="$wordNs"><w:p><w:r><w:t xml:space="preserve">Seite </w:t></w:r><w:fldSimple w:instr=" PAGE "><w:r><w:t>1</w:t></w:r></w:fldSimple></w:p></w:ftr>"""
    val settings =
      s"""<w:settings xmlns:w="$wordNs"><w:defaultTabStop w:val="708"/><w:evenAndOddHeaders/><w:compat/></w:settings>"""
    val main =
      s"""<w:document xmlns:w="$wordNs" xmlns:r="$relNs"><w:body>$body</w:body></w:document>"""
    val header     = "application/vnd.openxmlformats-officedocument.wordprocessingml.header+xml"
    val footerType = "application/vnd.openxmlformats-officedocument.wordprocessingml.footer+xml"
    val parts      = Vector(
      ("word/header1.xml", story("hdr", "Kopf"), header, "header", "rIdH1"),
      ("word/header2.xml", story("hdr", "Erste Seite"), header, "header", "rIdH2"),
      ("word/header3.xml", story("hdr", "Gerade"), header, "header", "rIdH3"),
      ("word/footer1.xml", footer, footerType, "footer", "rIdF1"),
      (
        "word/settings.xml",
        settings,
        "application/vnd.openxmlformats-officedocument.wordprocessingml.settings+xml",
        "settings",
        "rIdS"
      )
    )
    val overrides = parts
      .map((name, _, kind, _, _) => s"""<Override PartName="/$name" ContentType="$kind"/>""")
      .mkString
    val rels = parts.map { (name, _, _, kind, id) =>
      s"""<Relationship Id="$id" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/$kind" Target="${name
          .stripPrefix("word/")}"/>"""
    }.mkString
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
        Fixtures.deflated("word/document.xml", change("word/document.xml", main)),
        Fixtures.deflated(
          "word/_rels/document.xml.rels",
          s"""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">$rels</Relationships>"""
        )
      ) ++ parts.map((name, content, _, _, _) => Fixtures.deflated(name, change(name, content)))
    )

  /** A document made in Ember: a first section in Roman numbers with a default header and one for
    * even pages, which even pages have, and a second section that goes on on the same page,
    * landscape in two columns, with a footer of its own. The schema check validates its export.
    */
  def made: Document =
    val base = DocxRoundTripSpec.profile
      .emptyDocument(DocxRoundTripSpec.schema, NodeIdGenerator.sequential("e"))
      .fold(e => throw new AssertionError(e.toString), identity)
    val nodes                                       = Vector.newBuilder[EditorNode]
    def paragraph(id: String, text: String): NodeId =
      nodes += ParagraphNode(NodeId(id), Vector(NodeId(id + "t")))
      nodes += TextNode(NodeId(id + "t"), text, MarkSet.empty)
      NodeId(id)
    def story(
        id: String,
        role: HeaderFooterRole,
        variant: HeaderFooterVariant,
        text: String
    ): NodeId =
      nodes += HeaderFooterNode(NodeId(id), role, variant, Vector(paragraph(id + "p", text)))
      NodeId(id)
    val first = FirstSectionNode(
      FirstSectionNode.fixedId,
      FormatSet.of(OddEvenPages(true), PageNumbering(NumberFormat.UpperRoman)),
      Vector(
        story("h1", HeaderFooterRole.Header, HeaderFooterVariant.Default, "Kopf neu"),
        story("h2", HeaderFooterRole.Header, HeaderFooterVariant.Even, "Gerade neu")
      )
    )
    val marker = SectionNode(
      NodeId("s1"),
      FormatSet.of(
        SectionBreak(SectionStart.Continuous),
        PageSize(Length.twips(16838), Length.twips(11906)),
        SectionColumns(2, Length.twips(720))
      ),
      Vector(story("f1", HeaderFooterRole.Footer, HeaderFooterVariant.Default, "Fuß"))
    )
    val one = paragraph("p1", "Eins")
    val two = paragraph("p2", "Zwei")
    Document
      .build(
        DocxRoundTripSpec.schema,
        base.rootId,
        base.nodes.toVector.map {
          case root: RootNode if root.id == base.rootId =>
            root.copy(children = Vector(one, marker.id, two) ++ root.children)
          case head: HeadNode => head.copy(children = head.children :+ first.id)
          case other          => other
        } ++ (nodes.result() ++ Vector(first, marker)),
        base.headId
      )
      .fold(e => throw new AssertionError(e.toString), identity)
