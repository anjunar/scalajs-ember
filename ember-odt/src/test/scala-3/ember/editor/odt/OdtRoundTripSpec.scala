package ember.editor.odt

import ember.editor.core.*
import ember.editor.docx.*
import ember.editor.field.{FieldKind, FieldNode, TocNode}
import ember.editor.format.*
import ember.editor.document.{PictureCrop, PictureRotation}
import ember.editor.image.{ImageNode, PositivePixels}
import ember.editor.link.LinkNode
import ember.editor.list.{ListKind, ListNode, ListNumbering}
import ember.editor.note.{NoteKind, NoteNode}
import ember.editor.richtext.{BreakKind, BreakNode, HeadingLevel, HeadingNode, ParagraphNode, StandardMarks}
import ember.editor.section.*
import ember.editor.table.*
import org.scalatest.flatspec.AsyncFlatSpec
import org.scalatest.matchers.should.Matchers

/** ODT export and import (docs/WORD-LEVEL-PLAN.md, 5.13; WL10): the package, and a document of the
  * Word profile written and read back, on the JVM and on Scala.js.
  */
final class OdtRoundTripSpec extends AsyncFlatSpec with Matchers:

  implicit override def executionContext: scala.concurrent.ExecutionContext =
    TestPlatform.executionContext

  import OdtTesting.*

  private def exported =
    val media = DocxMediaStore.inMemory()
    for
      picture <- media.store(png, "image/png", "Pictures/1.png").map(_.toOption.get)
      written <- write(sample(picture), media)
    yield (written, media)

  behavior of "the ODT export"

  it should "write a package of OpenDocument text, the mimetype first and stored" in {
    for
      (written, _) <- exported
      manifest     <- part(written.bytes, "META-INF/manifest.xml")
    yield
      val archive = ZipArchive.open(written.bytes).toOption.get
      archive.entries.head.name shouldBe "mimetype"
      archive.entries.head.method shouldBe 0
      archive.entries.map(_.name) should contain allOf (
        "content.xml",
        "styles.xml",
        "meta.xml",
        "settings.xml",
        "Pictures/1.png",
        "META-INF/manifest.xml"
      )
      manifest should include("""manifest:full-path="/" manifest:version="1.3"""")
      manifest should include(
        """manifest:full-path="Pictures/1.png" manifest:media-type="image/png""""
      )
  }

  it should "write the text, the styles and the pages as LibreOffice names them" in {
    for
      (written, _) <- exported
      content      <- part(written.bytes, "content.xml")
      styles       <- part(written.bytes, "styles.xml")
    yield
      content should include(
        """<text:h text:style-name="Heading_20_1" text:outline-level="1">Überschrift</text:h>"""
      )
      content should include("""<text:s/>b<text:tab/>c<text:s/>""")
      content should include("""text:style-name="bullets"""")
      content should include("""<text:list-item text:start-value="3">""")
      content should include("""table:number-columns-spanned="2"""")
      content should include("<table:covered-table-cell/>")
      content should include("""<text:note text:id="ftn1" text:note-class="footnote">""")
      content should include(
        """<text:a xlink:type="simple" xlink:href="https://example.com/ember">Ember</text:a>"""
      )
      content should include(
        """<text:page-number text:select-page="current">1</text:page-number>"""
      )
      content should include("<number:date-style")
      content should include("""<text:title>Probe</text:title>""")
      content should include("""<text:table-of-content""")
      content should include("""style:master-page-name="Section_1"""")
      content should include("""<svg:desc>Bild</svg:desc>""")
      styles should include(
        """<style:style style:name="Standard" style:display-name="Normal" style:family="paragraph""""
      )
      styles should include("""<text:list-style style:name="bullets"""")
      styles should include(
        """<style:master-page style:name="Standard" style:page-layout-name="pm1">"""
      )
      styles should include("""fo:page-width="297mm"""")
      styles should include("""style:print-orientation="landscape"""")
      styles should include("""style:tab-stop-distance=""")
  }

  behavior of "the ODT import"

  it should "read the export back as the document it was" in {
    for
      (written, media) <- exported
      imported         <- read(written.bytes, media)
    yield
      val document = imported.document
      paragraphs(document) shouldBe Vector(
        "Überschrift",
        "Fett und kursiv a  b\tc rot",
        "Hinweis",
        "vor",
        "nach",
        "eins",
        "zwei",
        "zwei.a",
        "drei",
        "breit",
        "",
        "A",
        "B",
        "Fußnote Link  Seite  Datum  Titel ",
        "Notiztext",
        "Querformat "
      )
      val blocks = document.childrenOf(document.rootId).flatMap(document.node)
      blocks.head shouldBe a[HeadingNode]
      blocks.head.asInstanceOf[HeadingNode].level shouldBe HeadingLevel.H1
      blocks.head.asInstanceOf[HeadingNode].format.get(ParagraphStyle) shouldBe None
      val texts = nodesOf(document) { case text: TextNode => text }
      texts.find(_.text == "Fett").get.marks.contains(StandardMarks.Strong.markId) shouldBe true
      texts.find(_.text == "kursiv").get.marks.contains(StandardMarks.Emphasis.markId) shouldBe true
      texts.find(_.text == "rot").get.marks.get(FontSize.markId) shouldBe Some(FontSize.points(14))
      val styled = blocks(2).asInstanceOf[ParagraphNode]
      styled.format.get(ParagraphStyle) shouldBe Some(ParagraphStyle(Hint))
      styled.format.get(Alignment) shouldBe Some(Alignment(Align.Center))
      blocks(4).asInstanceOf[ParagraphNode].format.get(PageBreakBefore) shouldBe Some(
        PageBreakBefore(true)
      )
      val sheet = StyleSheet.of(document)
      sheet.default(StyleKind.Paragraph).map(_.styleId) shouldBe Some(DefaultTemplate.Normal)
      val hint = sheet.style(Hint).get
      hint.basedOn shouldBe Some(DefaultTemplate.Normal)
      hint.format.block.get(IndentStart) shouldBe Some(IndentStart(Length.millimetres(5)))
      hint.format.marks.contains(StandardMarks.Emphasis.markId) shouldBe true
      sheet.style(DefaultTemplate.heading(1)).map(_.name) shouldBe DefaultTemplate.styles
        .find(_.styleId == DefaultTemplate.heading(1))
        .map(_.name)
      val lists = blocks.collect { case list: ListNode => list }
      lists.map(_.kind) shouldBe Vector(ListKind.Unordered, ListKind.Ordered)
      lists.map(_.format.get(ListNumbering).map(_.definition)) shouldBe Vector(
        Some(DefaultTemplate.Bullets),
        Some(DefaultTemplate.Numbers)
      )
      lists(1).start shouldBe 3
      nodesOf(document) { case list: ListNode => list }.length shouldBe 3
      val table = blocks.collect { case table: TableNode => table }.head
      table.format.get(ColumnWidths) shouldBe Some(
        ColumnWidths(Vector(Length.millimetres(40), Length.millimetres(60)))
      )
      table.format.get(TableWidth) shouldBe None
      val rows = table.children.flatMap(document.node).collect { case row: TableRowNode => row }
      rows.head.format.get(RepeatHeaderRow) shouldBe Some(RepeatHeaderRow(true))
      val cells =
        rows.map(_.children.flatMap(document.node).collect { case cell: TableCellNode => cell })
      cells(0)(0).columnSpan shouldBe 2
      cells(0)(1).covered shouldBe true
      cells(1)(0).format.get(CellShading) shouldBe Some(CellShading(Color.rgb(0xffff00)))
      val note = nodesOf(document) { case note: NoteNode => note }.head
      note.kind shouldBe NoteKind.Footnote
      textOf(
        document,
        document.node(note.children.head).get.asInstanceOf[ParagraphNode].children
      ) shouldBe "Notiztext"
      nodesOf(document) { case link: LinkNode => link.url.value } shouldBe Vector(
        "https://example.com/ember"
      )
      nodesOf(document) { case field: FieldNode => field.field }.toSet shouldBe Set(
        FieldKind.PageNumber,
        FieldKind.DateTime("dd.MM.yyyy"),
        FieldKind.DocumentProperty("title")
      )
      nodesOf(document) { case toc: TocNode => toc.spec.levels } shouldBe Vector(3)
      val sections = Sections.of(document)
      sections.length shouldBe 2
      sections(0).setup.size.landscape shouldBe false
      sections(0).setup.margins.top shouldBe Length.millimetres(25)
      sections(0).setup.margins.header shouldBe Length.millimetres(12)
      sections(0).setup.margins.bottom shouldBe Length.millimetres(20)
      sections(1).setup.size.landscape shouldBe true
      sections(1).node.flatMap(document.node).collect { case found: SectionNode =>
        found.children
      } shouldBe Some(
        Vector.empty
      )
      val header = HeaderFooters.storyOf(
        document,
        sections,
        0,
        HeaderFooterRole.Header,
        HeaderFooterVariant.Default
      )
      header.map(found =>
        found.children.flatMap(document.node).collect { case block: ParagraphNode =>
          textOf(document, block.children)
        }
      ) shouldBe Some(Vector("Kopfzeile "))
      val metadata = MetadataNode.of(document).get
      (metadata.title, metadata.creator, metadata.keywords, metadata.company) shouldBe
        ("Probe", "Ember", "a, b", "Anjunar")
      val image = nodesOf(document) { case image: ImageNode => image }.head
      (image.alt, image.title, image.width.map(_.value), image.height.map(_.value)) shouldBe
        ("Bild", Some("Titel"), Some(40), Some(20))
  }

  it should "keep the picture's bytes" in {
    for
      (written, _) <- exported
      store = DocxMediaStore.inMemory()
      imported <- read(written.bytes, store)
      image = nodesOf(imported.document) { case image: ImageNode => image }.head
      bytes <- store.load(image.source)
    yield bytes.map(_.toVector) shouldBe Some(png.toVector)
  }

  it should "write what it reads again as it read it" in {
    for
      (written, media) <- exported
      first            <- read(written.bytes, media)
      again            <- write(first.document, media)
      second           <- read(again.bytes, media)
    yield
      paragraphs(second.document) shouldBe paragraphs(first.document)
      Sections.of(second.document).map(_.setup) shouldBe Sections.of(first.document).map(_.setup)
      StyleSheet.of(second.document).styles.map(style => (style.styleId, style.format)) shouldBe
        StyleSheet.of(first.document).styles.map(style => (style.styleId, style.format))
  }

  it should "lose nothing of the sample" in {
    for (written, _) <- exported
    yield written.losses shouldBe empty
  }

  behavior of "the ODT export, as LibreOffice reads it"

  it should "carry a break that ends a paragraph to the paragraph after it" in {
    val b     = new Blocks
    val ended =
      b.paragraph(FormatSet.empty, b.text("Ende"), b.add(BreakNode(b.id(), BreakKind.Page)))
    val next = b.para("Neue Seite")
    val last =
      b.paragraph(FormatSet.empty, b.text("Schluss"), b.add(BreakNode(b.id(), BreakKind.Page)))
    val source = b.document(Vector(ended, next, last))
    for
      written  <- write(source, DocxMediaStore.inMemory())
      imported <- read(written.bytes)
    yield
      val document = imported.document
      paragraphs(document) shouldBe Vector("Ende", "Neue Seite", "Schluss", "")
      val blocks = document.childrenOf(document.rootId).flatMap(document.node).collect {
        case p: ParagraphNode => p
      }
      blocks
        .map(_.format.get(PageBreakBefore).exists(_.on)) shouldBe Vector(false, true, false, true)
  }

  it should "write a picture's turn and crop as LibreOffice does and read them back (WL11)" in {
    val media = DocxMediaStore.inMemory()
    for
      stored <- media.store(header(400, 200), "image/png", "Pictures/2.png").map(_.toOption.get)
      source = {
        val b     = new Blocks
        val image = b.add(
          ImageNode(
            b.id(),
            stored,
            alt = "gedreht",
            width = PositivePixels.parse(200),
            height = PositivePixels.parse(100),
            format = FormatSet.of(
              PictureRotation(30 * PictureRotation.PerDegree),
              PictureCrop(10000, 0, 25000, 5000)
            )
          )
        )
        b.document(Vector(b.paragraph(FormatSet.empty, b.text("Bild "), image)))
      }
      written  <- write(source, media)
      content  <- part(written.bytes, "content.xml")
      imported <- read(written.bytes, media)
    yield
      written.losses shouldBe empty
      // The crop in lengths of the picture of 400 by 200 pixels, the turn counterclockwise.
      content should include("""fo:clip="rect(0cm, 75pt, 7.5pt, 30pt)"""")
      content should include("""draw:transform="rotate (-0.5235987755983) translate (37.5pt """)
      val image = nodesOf(imported.document) { case image: ImageNode => image }.head
      image.format.get(PictureRotation) shouldBe Some(PictureRotation(1800000))
      image.format.get(PictureCrop) shouldBe Some(PictureCrop(10000, 0, 25000, 5000))
      (image.width.map(_.value), image.height.map(_.value)) shouldBe (Some(200), Some(100))
  }

  it should "report a crop it cannot write, where the bytes do not say the picture's size" in {
    val media = DocxMediaStore.inMemory()
    for
      stored <- media.store(png, "image/png", "Pictures/3.png").map(_.toOption.get)
      source = {
        val b     = new Blocks
        val image = b.add(
          ImageNode(b.id(), stored, format = FormatSet.of(PictureCrop(-10000, 0, 0, 0)))
        )
        b.document(Vector(b.paragraph(FormatSet.empty, image)))
      }
      written <- write(source, media)
    yield written.losses.map(_.kind) should contain(DocxLossKind.DroppedProperty)
  }

  it should "base pictures on LibreOffice's graphic style, so that it reads them as pictures" in {
    for
      (written, _) <- exported
      content      <- part(written.bytes, "content.xml")
      styles       <- part(written.bytes, "styles.xml")
    yield
      content should include("""style:parent-style-name="Graphics"""")
      styles should include("""<style:style style:name="Graphics" style:family="graphic">""")
  }

  it should "write what a table style gives a region on the text of its cells" in {
    val b    = new Blocks
    val head = StyleId("Kopfzeile")
    val kind = StyleNode.of(
      head,
      StyleKind.Table,
      name = "Kopfzeile",
      basedOn = Some(DefaultTemplate.TableNormal),
      regions = Map(
        TableRegion.FirstRow -> StyleFormat(marks =
          MarkSet.of(StandardMarks.Strong, TextColor(Color.rgb(0xffffff)))
        )
      )
    )
    val table = b.add(
      TableNode(
        b.id(),
        Vector(
          b.add(TableRowNode(b.id(), Vector(b.cell("Kopf"), b.cell("Spalte")))),
          b.add(TableRowNode(b.id(), Vector(b.cell("Wert"), b.cell("Zahl"))))
        ),
        header = false,
        Vector.fill(2)(ColumnAlignment.Default),
        FormatSet.of(TableStyle(head))
      )
    )
    val source = b.document(Vector(table, b.para("Ende")), Vector(kind))
    for
      written  <- write(source, DocxMediaStore.inMemory())
      imported <- read(written.bytes)
    yield
      val texts                = nodesOf(imported.document) { case text: TextNode => text }
      def marks(value: String) = texts.find(_.text == value).get.marks
      marks("Kopf").contains(StandardMarks.Strong.markId) shouldBe true
      marks("Kopf").get(TextColor.markId) shouldBe Some(TextColor(Color.rgb(0xffffff)))
      marks("Wert").contains(StandardMarks.Strong.markId) shouldBe false
      written.losses.map(_.what) should contain(
        "a table style, written on its cells and their text"
      )
  }

  it should "not name a list style as LibreOffice names its chapter numbering" in {
    val b    = new Blocks
    val list = b.add(
      ListNode(
        b.id(),
        Vector(b.item(b.para("eins"))),
        ListKind.Ordered,
        format = FormatSet.of(ListNumbering(DefaultTemplate.Outline))
      )
    )
    for
      written <- write(b.document(Vector(list)), DocxMediaStore.inMemory())
      styles  <- part(written.bytes, "styles.xml")
    yield
      styles should include(
        """<text:list-style style:name="outline" style:display-name="Outline list">"""
      )
      styles should not include """style:display-name="Outline""""
  }
