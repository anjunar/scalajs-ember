package ember.editor.docx

import ember.editor.core.*
import ember.editor.document.ForeignInlineNode
import ember.editor.field.*
import ember.editor.format.*
import ember.editor.richtext.{HeadingLevel, HeadingNode, ParagraphNode}
import org.scalatest.flatspec.AsyncFlatSpec
import org.scalatest.matchers.should.Matchers

/** Fields of DOCX (docs/WORD-LEVEL-PLAN.md, appendix B, DX3; D-WL183 to D-WL186): the kinds Ember
  * computes, references to bookmarks, raw fields with their result, tables of contents, and the
  * round trip of each, on the JVM and on Scala.js.
  */
final class DocxFieldSpec extends AsyncFlatSpec with Matchers:

  implicit override def executionContext: scala.concurrent.ExecutionContext =
    TestPlatform.executionContext

  import DocxRoundTripSpec.*
  import DocxFieldSpec.*

  behavior of "a DOCX field"

  it should "read the fields Ember computes, references to bookmarks and raw fields" in {
    for imported <- read(docx(fields, styles = Some(headingStyles)))
    yield
      val document = imported.document
      val found    = fieldsOf(document)
      val heading  = blocks(document).collectFirst { case h: HeadingNode => h }.get
      val caption  = blocks(document)(2)
      found.map(_.field) shouldBe Vector(
        FieldKind.PageNumber,
        FieldKind.PageCount,
        FieldKind.DateTime("dd.MM.yyyy"),
        FieldKind.DocumentProperty("title"),
        FieldKind.DocumentProperty("creator"),
        FieldKind.StyleRef(StyleId("Heading1")),
        FieldKind.Sequence("Abbildung"),
        FieldKind.CrossReference(heading.id, ReferenceShow.Text),
        FieldKind.CrossReference(caption.id, ReferenceShow.Number),
        FieldKind.CrossReference(heading.id, ReferenceShow.Number),
        FieldKind.CrossReference(heading.id, ReferenceShow.Page),
        FieldKind.Raw(" REF Nirgends \\h "),
        FieldKind.MergeField("Vorname"),
        FieldKind.Raw(" USERNAME "),
        FieldKind.PageNumber
      )
      found.map(_.cached) shouldBe Vector(
        "3",
        "9",
        "01.02.2026",
        "Titel",
        "Erika",
        "Einleitung",
        "1",
        "Einleitung",
        "Abbildung 1",
        "1",
        "2",
        "Fehler!",
        "«Vorname»",
        "erika",
        "4"
      )
      // A field of mixed formatting, a nested one and a form field stay as Word wrote them.
      val kept = blocks(document).last
      children(document, kept.id).collect { case foreign: ForeignInlineNode => foreign } should
        not be empty
      children(document, kept.id).collect { case field: FieldNode => field.field } shouldBe
        Vector(FieldKind.PageNumber)
  }

  it should "write each field as the file wrote it, and the same document after an import" in {
    for
      first  <- read(docx(fields, styles = Some(headingStyles)))
      bytes  <- write(first.document)
      main   <- part(bytes, "/word/document.xml")
      second <- read(bytes)
      third  <- write(second.document).flatMap(read)
    yield
      withoutParts(second.document) shouldBe withoutParts(first.document)
      comparable(third.document) shouldBe comparable(second.document)
      main should include("""<w:fldSimple w:instr=" NUMPAGES \* MERGEFORMAT ">""")
      main should include(""" DATE \@ "dd.MM.yyyy" """)
      main should include(""" REF _Ref100 \h """)
      main should include(""" PAGEREF _Ref100 \h """)
      main should include("""<w:fldChar w:fldCharType="begin" w:dirty="true"/>""")
  }

  it should "write a field of another kind than it was in a code of its own" in {
    for
      first <- read(docx(fields, styles = Some(headingStyles)))
      changed = replaced(first.document) {
        case field: FieldNode if field.field == FieldKind.PageNumber =>
          field.copy(field = FieldKind.SectionPages)
      }
      bytes  <- write(changed)
      main   <- part(bytes, "/word/document.xml")
      second <- read(bytes)
    yield
      main should include(" SECTIONPAGES ")
      main should not include " PAGE "
      fieldsOf(second.document).map(_.field).count(_ == FieldKind.SectionPages) shouldBe 2
  }

  it should "write references made in Ember with bookmarks of their own around their targets" in {
    for
      bytes  <- write(made)
      main   <- part(bytes, "/word/document.xml")
      second <- read(bytes)
    yield
      main should include("""w:name="_Ref000000001"""")
      main should include(""" REF _Ref000000001 \h """)
      main should include(" SEQ Abbildung \\* ARABIC ")
      main should include(" PAGE ")
      val document = second.document
      val heading  = blocks(document).collectFirst { case h: HeadingNode => h }.get
      val caption  = blocks(document)(1)
      fieldsOf(document).map(_.field) shouldBe Vector(
        FieldKind.Sequence("Abbildung"),
        FieldKind.CrossReference(heading.id, ReferenceShow.Text),
        FieldKind.CrossReference(caption.id, ReferenceShow.Number),
        FieldKind.PageNumber
      )
      fieldsOf(document).map(_.cached).take(3) shouldBe Vector("1", "Einleitung", "Abbildung 1")
  }

  behavior of "a DOCX table of contents"

  it should "read Word's table of contents as one block, and write it back as Word does" in {
    for
      first  <- read(docx(toc, styles = Some(headingStyles)))
      bytes  <- write(first.document)
      main   <- part(bytes, "/word/document.xml")
      second <- read(bytes)
    yield
      val tocs = blocks(first.document).collect { case t: TocNode => t }
      tocs.map(_.spec) shouldBe Vector(TocSpec(2, pageNumbers = true, links = true))
      blocks(first.document).map(_.getClass.getSimpleName) shouldBe Vector(
        "ParagraphNode",
        "TocNode",
        "HeadingNode",
        "HeadingNode"
      )
      withoutParts(second.document) shouldBe withoutParts(first.document)
      // The bookmarks only the entries name are the table's (D-WL185): the import leaves them, the
      // export makes them anew, on the two headings, not on the title.
      blocks(first.document).collect { case h: HeadingNode => h.children.length } shouldBe
        Vector(1, 1)
      main should include(""" TOC \o "1-2" \h \z \u """)
      main should include("""<w:hyperlink w:anchor="_Toc000000001" w:history="1">""")
      main should include(""" PAGEREF _Toc000000002 \h """)
      main should include("""<w:pStyle w:val="TOC1"/>""")
      main should not include "_Toc1\""
      main should not include "_Toc000000003"
      // The title in "TOC Heading" is body text: no entry.
      TocEntries.of(first.document, tocs.head.spec, FieldContext.flow).map(_.text) shouldBe
        Vector("Anfang", "Mitte")
  }

  it should "keep a bookmark of a heading that something besides the table names, beside its own" in {
    val linked =
      toc + """
              |<w:p><w:hyperlink w:anchor="_Toc2"><w:r><w:t>Zur Mitte</w:t></w:r></w:hyperlink></w:p>""".stripMargin
    for
      first  <- read(docx(linked, styles = Some(headingStyles)))
      bytes  <- write(first.document)
      main   <- part(bytes, "/word/document.xml")
      second <- read(bytes)
    yield
      blocks(first.document).collect { case h: HeadingNode => h.children.length } shouldBe
        Vector(1, 3)
      main should include("""<w:bookmarkStart w:id="2" w:name="_Toc2"/>""")
      main should include(""" PAGEREF _Toc000000001 \h """)
      main should include(""" PAGEREF _Toc000000002 \h """)
      main should include("""<w:hyperlink w:anchor="_Toc2" """)
      withoutParts(second.document) shouldBe withoutParts(first.document)
  }

  it should "read a field again that held a bookmark of the table, and number new ones after it" in {
    // The end of the second heading's bookmark stands in a field; a paragraph has an end alone.
    val field =
      """<w:r><w:fldChar w:fldCharType="begin"/></w:r><w:r><w:instrText xml:space="preserve"> PAGE </w:instrText></w:r>""" +
        """<w:r><w:fldChar w:fldCharType="separate"/></w:r><w:bookmarkEnd w:id="2"/><w:r><w:t>2</w:t></w:r><w:r><w:fldChar w:fldCharType="end"/></w:r>"""
    val body = toc.replace(
      """<w:t>Mitte</w:t></w:r><w:bookmarkEnd w:id="2"/></w:p>""",
      s"""<w:t>Mitte</w:t></w:r>$field</w:p>"""
    ) + """
          |<w:p><w:bookmarkEnd w:id="7"/><w:r><w:t>Ende</w:t></w:r></w:p>""".stripMargin
    for
      first  <- read(docx(body, styles = Some(headingStyles)))
      bytes  <- write(first.document)
      main   <- part(bytes, "/word/document.xml")
      second <- read(bytes)
    yield
      // Without the bookmark the field is one Ember computes, as it is when the file comes back.
      fieldsOf(first.document).map(_.field) should contain(FieldKind.PageNumber)
      // A new bookmark's id comes after every id of the file, an end's too.
      main should include("""<w:bookmarkStart w:id="8" w:name="_Toc000000001"/>""")
      main should include("""<w:bookmarkEnd w:id="7"/>""")
      withoutParts(second.document) shouldBe withoutParts(first.document)
  }

  it should "stay in the content control around it, which it loses as its own" in {
    val wrapped =
      """<w:sdt><w:sdtPr><w:docPartObj><w:docPartGallery w:val="Table of Contents"/></w:docPartObj></w:sdtPr><w:sdtContent>""" +
        toc.linesIterator.take(4).mkString("\n") +
        """<w:p><w:r><w:t>Danach</w:t></w:r></w:p></w:sdtContent></w:sdt>""" +
        toc.linesIterator.drop(4).mkString("\n")
    for
      first  <- read(docx(wrapped, styles = Some(headingStyles)))
      bytes  <- write(first.document)
      main   <- part(bytes, "/word/document.xml")
      second <- read(bytes)
    yield
      first.losses.map(_.what) should contain("w:sdt around a table of contents")
      blocks(first.document).map(_.getClass.getSimpleName).take(3) shouldBe
        Vector("ParagraphNode", "TocNode", "ParagraphNode")
      "<w:sdt>".r.findAllMatchIn(main).length shouldBe 1
      withoutParts(second.document) shouldBe withoutParts(first.document)
  }

  it should "write a table of contents made in Ember with bookmarks on its headings" in {
    for
      bytes  <- write(madeToc)
      main   <- part(bytes, "/word/document.xml")
      second <- read(bytes)
    yield
      main should include("""w:name="_Toc000000001"""")
      main should include("""<w:fldChar w:fldCharType="begin" w:dirty="true"/>""")
      blocks(second.document).collect { case t: TocNode => t.spec } shouldBe Vector(TocSpec(3))
      texts(second.document, blocks(second.document)(1).id) shouldBe Vector("Anfang")
  }

  it should "write a merge field of a mail merge and say that the recipients stay behind (WL10)" in {
    val data   = MergeData(Vector("Vorname"), Vector(Vector("Ada")))
    val merge  = MailMergeNode(MailMergeNode.fixedId, data, Some(0))
    val base   = made
    val head   = base.headId.get
    val merged = Document
      .build(
        base.schema,
        base.rootId,
        base.nodes.toVector.map {
          case found: HeadNode if found.id == head =>
            found.copy(children = found.children :+ merge.id)
          case other => other
        } :+ merge,
        base.headId
      )
      .fold(e => throw new AssertionError(e.toString), identity)
    for
      exported <- DocxExport
        .write(merged, DocxMediaStore.inMemory())
        .map(_.fold(error => throw new AssertionError(error.kind), identity))
      second <- read(exported.bytes)
    yield
      exported.losses.map(loss => (loss.kind, loss.what)) should contain(
        DocxLossKind.DroppedContent -> "the recipients of a mail merge"
      )
      MailMergeNode.of(second.document) shouldBe None
  }

object DocxFieldSpec:

  /** A document made in Ember: a table of contents, then two headings with text below each. */
  def madeToc: Document =
    val base = DocxRoundTripSpec.profile
      .emptyDocument(DocxRoundTripSpec.schema, NodeIdGenerator.sequential("e"))
      .fold(e => throw new AssertionError(e.toString), identity)
    def text(id: String, value: String) = TextNode(NodeId(id), value, MarkSet.empty)
    val blocks                          = Vector(
      TocNode(NodeId("toc"), TocSpec(3)),
      HeadingNode(NodeId("h1"), Vector(NodeId("h1t")), HeadingLevel.H1),
      ParagraphNode(NodeId("p1"), Vector(NodeId("p1t"))),
      HeadingNode(NodeId("h2"), Vector(NodeId("h2t")), HeadingLevel.H2),
      ParagraphNode(NodeId("p2"), Vector(NodeId("p2t")))
    )
    Document
      .build(
        DocxRoundTripSpec.schema,
        base.rootId,
        base.nodes.toVector.map {
          case root: RootNode if root.id == base.rootId =>
            root.copy(children = blocks.map(_.id) ++ root.children)
          case other => other
        } ++ blocks ++ Vector(
          text("h1t", "Anfang"),
          text("p1t", "Der erste Abschnitt."),
          text("h2t", "Mitte"),
          text("p2t", "Der zweite Abschnitt.")
        ),
        base.headId
      )
      .fold(e => throw new AssertionError(e.toString), identity)

  private val wordNs = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"

  def fieldsOf(document: DocumentRead): Vector[FieldNode] =
    document
      .subtreeOf(document.rootId)
      .toVector
      .flatMap(document.node)
      .collect { case field: FieldNode => field }

  val headingStyles: String =
    s"""<w:styles xmlns:w="$wordNs">
       |<w:style w:type="paragraph" w:default="1" w:styleId="Standard"><w:name w:val="Normal"/></w:style>
       |<w:style w:type="paragraph" w:styleId="berschrift1"><w:name w:val="heading 1"/><w:basedOn w:val="Standard"/>
       |<w:pPr><w:outlineLvl w:val="0"/></w:pPr></w:style>
       |<w:style w:type="paragraph" w:styleId="berschrift2"><w:name w:val="heading 2"/><w:basedOn w:val="Standard"/>
       |<w:pPr><w:outlineLvl w:val="1"/></w:pPr></w:style>
       |<w:style w:type="paragraph" w:styleId="TOCHeading"><w:name w:val="TOC Heading"/><w:basedOn w:val="berschrift1"/>
       |<w:pPr><w:outlineLvl w:val="9"/></w:pPr></w:style>
       |</w:styles>""".stripMargin

  private def complex(instruction: String, result: String, rPr: String = ""): String =
    val r = s"<w:r>$rPr"
    s"""$r<w:fldChar w:fldCharType="begin"/></w:r>$r<w:instrText xml:space="preserve">$instruction</w:instrText></w:r>""" +
      s"""$r<w:fldChar w:fldCharType="separate"/></w:r>$r<w:t xml:space="preserve">$result</w:t></w:r>$r<w:fldChar w:fldCharType="end"/></w:r>"""

  /** A heading with a bookmark around its text, a caption with one around its label and number, and
    * every kind of field.
    */
  val fields: String =
    s"""<w:p><w:pPr><w:pStyle w:val="berschrift1"/></w:pPr><w:bookmarkStart w:id="100" w:name="_Ref100"/><w:r><w:t>Einleitung</w:t></w:r><w:bookmarkEnd w:id="100"/></w:p>
       |<w:p>${complex(
        " PAGE ",
        "3"
      )}<w:fldSimple w:instr=" NUMPAGES \\* MERGEFORMAT "><w:r><w:t>9</w:t></w:r></w:fldSimple>
       |${complex(" DATE \\@ \"dd.MM.yyyy\" ", "01.02.2026")}${complex(
        " DOCPROPERTY Title ",
        "Titel"
      )}${complex(" AUTHOR ", "Erika")}
       |${complex(" STYLEREF \"heading 1\" ", "Einleitung")}</w:p>
       |<w:p><w:bookmarkStart w:id="101" w:name="_Ref101"/><w:r><w:t xml:space="preserve">Abbildung </w:t></w:r>${complex(
        " SEQ Abbildung \\* ARABIC ",
        "1"
      )}<w:bookmarkEnd w:id="101"/><w:r><w:t>: Ein Bild</w:t></w:r></w:p>
       |<w:p>${complex(" REF _Ref100 \\h ", "Einleitung")}${complex(
        " REF _Ref101 \\h ",
        "Abbildung 1"
      )}${complex(" REF _Ref100 \\r \\h ", "1")}
       |${complex(" PAGEREF _Ref100 \\h ", "2")}${complex(
        " REF Nirgends \\h ",
        "Fehler!"
      )}${complex(" MERGEFIELD Vorname ", "«Vorname»")}
       |<w:r><w:fldChar w:fldCharType="begin" w:dirty="true"/></w:r><w:r><w:instrText xml:space="preserve"> USERNAME </w:instrText></w:r><w:r><w:fldChar w:fldCharType="separate"/></w:r><w:r><w:t>erika</w:t></w:r><w:r><w:fldChar w:fldCharType="end"/></w:r></w:p>
       |<w:p><w:r><w:fldChar w:fldCharType="begin"/></w:r><w:r><w:instrText xml:space="preserve"> USERADDRESS </w:instrText></w:r><w:r><w:fldChar w:fldCharType="separate"/></w:r><w:r><w:rPr><w:b/></w:rPr><w:t>fett</w:t></w:r><w:r><w:t>normal</w:t></w:r><w:r><w:fldChar w:fldCharType="end"/></w:r>
       |<w:r><w:fldChar w:fldCharType="begin"/></w:r><w:r><w:instrText xml:space="preserve"> IF 1 = 1 </w:instrText></w:r>${complex(
        " PAGE ",
        "4"
      )}<w:r><w:fldChar w:fldCharType="separate"/></w:r><w:r><w:t>ja</w:t></w:r><w:r><w:fldChar w:fldCharType="end"/></w:r>
       |<w:r><w:fldChar w:fldCharType="begin"><w:ffData><w:name w:val="Text1"/></w:ffData></w:fldChar></w:r><w:r><w:instrText xml:space="preserve"> FORMTEXT </w:instrText></w:r><w:r><w:fldChar w:fldCharType="separate"/></w:r><w:r><w:t>Eingabe</w:t></w:r><w:r><w:fldChar w:fldCharType="end"/></w:r></w:p>""".stripMargin

  /** Word's table of contents: a title, in Word's "TOC Heading", which is body text against the
    * "Heading 1" it is based on, the field around two entries linked to their headings, then the
    * headings with their bookmarks.
    */
  val toc: String =
    def entry(style: String, name: String, text: String, page: String) =
      s"""<w:pPr><w:pStyle w:val="$style"/></w:pPr><w:hyperlink w:anchor="$name" w:history="1"><w:r><w:t>$text</w:t></w:r><w:r><w:tab/></w:r>${complex(
          s" PAGEREF $name \\h ",
          page
        )}</w:hyperlink>"""
    s"""<w:p><w:pPr><w:pStyle w:val="TOCHeading"/></w:pPr><w:r><w:t>Inhalt</w:t></w:r></w:p>
       |<w:p>${entry("TOC1", "_Toc1", "Anfang", "1").replace(
        "<w:hyperlink",
        """<w:r><w:fldChar w:fldCharType="begin"/></w:r><w:r><w:instrText xml:space="preserve"> TOC \o "1-2" \h \z \u </w:instrText></w:r><w:r><w:fldChar w:fldCharType="separate"/></w:r><w:hyperlink"""
      )}</w:p>
       |<w:p>${entry("TOC2", "_Toc2", "Mitte", "2")}</w:p>
       |<w:p><w:r><w:fldChar w:fldCharType="end"/></w:r></w:p>
       |<w:p><w:pPr><w:pStyle w:val="berschrift1"/></w:pPr><w:bookmarkStart w:id="1" w:name="_Toc1"/><w:r><w:t>Anfang</w:t></w:r><w:bookmarkEnd w:id="1"/></w:p>
       |<w:p><w:pPr><w:pStyle w:val="berschrift2"/></w:pPr><w:bookmarkStart w:id="2" w:name="_Toc2"/><w:r><w:t>Mitte</w:t></w:r><w:bookmarkEnd w:id="2"/></w:p>""".stripMargin

  /** A document made in Ember: a heading, a caption with a sequence, a paragraph that refers to
    * both and shows its page.
    */
  def made: Document =
    val base = DocxRoundTripSpec.profile
      .emptyDocument(DocxRoundTripSpec.schema, NodeIdGenerator.sequential("e"))
      .fold(e => throw new AssertionError(e.toString), identity)
    def text(id: String, value: String) = TextNode(NodeId(id), value, MarkSet.empty)
    val heading = HeadingNode(NodeId("h"), Vector(NodeId("ht")), HeadingLevel.H1)
    val caption = ParagraphNode(NodeId("c"), Vector(NodeId("ct"), NodeId("cs"), NodeId("cr")))
    val refers  =
      ParagraphNode(NodeId("r"), Vector(NodeId("rt"), NodeId("r1"), NodeId("r2"), NodeId("r3")))
    val nodes = Vector(
      heading,
      text("ht", "Einleitung"),
      caption,
      text("ct", "Abbildung "),
      FieldNode(NodeId("cs"), FieldKind.Sequence("Abbildung")),
      text("cr", ": Ein Bild"),
      refers,
      text("rt", "Siehe "),
      FieldNode(NodeId("r1"), FieldKind.CrossReference(heading.id, ReferenceShow.Text)),
      FieldNode(NodeId("r2"), FieldKind.CrossReference(caption.id, ReferenceShow.Number)),
      FieldNode(NodeId("r3"), FieldKind.PageNumber)
    )
    Document
      .build(
        DocxRoundTripSpec.schema,
        base.rootId,
        base.nodes.toVector.map {
          case root: RootNode if root.id == base.rootId =>
            root.copy(children = Vector(heading.id, caption.id, refers.id) ++ root.children)
          case other => other
        } ++ nodes,
        base.headId
      )
      .fold(e => throw new AssertionError(e.toString), identity)
