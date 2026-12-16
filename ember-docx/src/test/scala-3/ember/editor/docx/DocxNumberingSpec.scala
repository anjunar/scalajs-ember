package ember.editor.docx

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.list.{ListItemNode, ListKind, ListNode, ListNumbering, NumberingIndex}
import ember.editor.richtext.{HeadingNode, ParagraphNode}
import org.scalatest.flatspec.AsyncFlatSpec
import org.scalatest.matchers.should.Matchers

/** Numbering of DOCX (docs/WORD-LEVEL-PLAN.md, 5.4, DX2 step 2; D-WL145 to D-WL150): definitions,
  * instances and their overrides, the `w:numPr` of paragraphs and styles, Ember's lists written as
  * Word's numbered paragraphs, and the round trip, on the JVM and on Scala.js.
  */
final class DocxNumberingSpec extends AsyncFlatSpec with Matchers:

  implicit override def executionContext: scala.concurrent.ExecutionContext =
    TestPlatform.executionContext

  import DocxNumberingSpec.*
  import DocxRoundTripSpec.*

  behavior of "DOCX numbering"

  it should "read definitions, instances, restarts and the numbering of paragraphs" in {
    for first <- read(docx(body, numbering = Some(numbering)))
    yield
      val document = first.document
      val catalog  = NumberingCatalog.of(document)
      catalog.definitions.keySet.map(_.value) shouldBe
        Set("0", "1", "n4", "bullets", "numbers", "outline", "headings")
      val decimal = catalog.definition(NumberingId("0")).get
      decimal.levels.map(_.format) shouldBe Vector(NumberFormat.Decimal, NumberFormat.LowerLetter)
      decimal.levels.map(_.pattern) shouldBe Vector("%1.", "%2)")
      decimal.levels.map(_.start) shouldBe Vector(1, 1)
      decimal.levels(1).block.get(IndentStart) shouldBe Some(IndentStart(Length.twips(1440)))
      val bullets = catalog.definition(NumberingId("1")).get
      bullets.name shouldBe "Punkte"
      bullets.levels(0).format shouldBe NumberFormat.Bullet
      // No `w:start`: the standard's 0 (17.9.25).
      bullets.levels(0).start shouldBe 0
      bullets.levels(0).labelMarks.marks should not be empty
      // A format Ember does not compute counts in decimals, and is kept in the file.
      bullets.levels(1).format shouldBe NumberFormat.Decimal
      val own = catalog.definition(NumberingId("n4")).get
      own.levels(0).format shouldBe NumberFormat.UpperRoman
      own.levels(1) shouldBe decimal.levels(1)

      val paragraphs = blocks(document).collect { case p: ParagraphNode => p }
      paragraphs.map(_.format.get(Numbering)) shouldBe Vector(
        Some(Numbering.Numbered(NumberingId("0"), 0)),
        Some(Numbering.Numbered(NumberingId("0"), 1)),
        Some(Numbering.Numbered(NumberingId("0"), 0)),
        Some(Numbering.Numbered(NumberingId("0"), 0)),
        Some(Numbering.Numbered(NumberingId("0"), 0)),
        Some(Numbering.Unnumbered),
        Some(Numbering.Numbered(NumberingId("1"), 0)),
        Some(Numbering.Numbered(NumberingId("n4"), 0)),
        None
      )
      paragraphs.map(_.format.get(NumberingRestart)) shouldBe
        Vector(None, None, Some(NumberingRestart(1)), None, None, None, None, None, None)
      // What the export writes again as it stands leaves the carrier: the instance a paragraph
      // names where it is the definition's current one (D-WL146).
      paragraphs.map(extrasOf) shouldBe Vector(
        "",
        "",
        "<w:numId w:val=\"2\"/>",
        "",
        "<w:numId w:val=\"1\"/>",
        "",
        "",
        "",
        "<w:numId w:val=\"5\"/>"
      )
      labels(document) shouldBe Vector(
        "1.",
        "a)",
        "1.",
        "2.",
        "3.",
        "",
        "•",
        "I.",
        ""
      )
      val kept = first.losses.filter(_.kind == DocxLossKind.PreservedOnly).map(_.what).toSet
      kept should contain("w:numFmt (ordinal)")
      kept should contain("w:lvlJc (right)")
      kept should contain("w:numPr (no definition)")
  }

  it should "write every paragraph's instance back and be the same model after a round trip" in {
    for
      first  <- read(docx(body, numbering = Some(numbering)))
      bytes  <- write(first.document)
      main   <- part(bytes, "/word/document.xml")
      parts  <- part(bytes, "/word/numbering.xml")
      second <- read(bytes)
      third  <- write(second.document).flatMap(read)
    yield
      withoutParts(second.document) shouldBe withoutParts(first.document)
      comparable(third.document) shouldBe comparable(second.document)
      numIds(main) shouldBe Vector(1, 1, 2, 2, 1, 0, 3, 4, 5)
      parts should include("<w:nsid w:val=\"1A2B3C4D\"/>")
      parts should include("<w:numFmt w:val=\"ordinal\"/>")
      parts should include("<w:lvlJc w:val=\"right\"/>")
      parts should include("<w:startOverride w:val=\"1\"/>")
      // Nothing names the template's definitions: they are left out.
      parts should not include "abstractNumId=\"2\""
  }

  it should "number styles at the level that names them, and keep their numbering" in {
    for
      first  <- read(docx(styledBody, styles = Some(styles), numbering = Some(numberingWithLink)))
      bytes  <- write(first.document)
      out    <- part(bytes, "/word/styles.xml")
      second <- read(bytes)
      third  <- write(second.document).flatMap(read)
    yield
      val sheet                 = StyleSheet.of(first.document)
      def numbering(id: String) =
        sheet.style(StyleId.parse(id).get).flatMap(_.format.block.get(Numbering))
      // The level of a numbered style is the one that names it (NUM-10), not the one written.
      numbering("Heading1") shouldBe Some(Numbering.Numbered(NumberingId("0"), 1))
      numbering("ListBullet") shouldBe Some(Numbering.Numbered(NumberingId("1"), 1))
      numbering("Plain") shouldBe Some(Numbering.Unnumbered)
      labels(first.document) shouldBe Vector("a)", "1", "")
      withoutParts(second.document) shouldBe withoutParts(first.document)
      comparable(third.document) shouldBe comparable(second.document)
      out should include("<w:numPr><w:numId w:val=\"1\"/></w:numPr>")
      out should include("<w:numPr><w:ilvl w:val=\"1\"/><w:numId w:val=\"3\"/></w:numPr>")
  }

  it should "write changed numbering: another level, no numbering, a restart Ember made" in {
    for
      first <- read(docx(body, numbering = Some(numbering)))
      changed = edited(first.document)
      bytes  <- write(changed)
      main   <- part(bytes, "/word/document.xml")
      parts  <- part(bytes, "/word/numbering.xml")
      second <- read(bytes)
    yield
      labels(second.document) shouldBe labels(changed)
      labels(changed) shouldBe Vector("1.", "a)", "1.", "2.", "5.", "", "", "a)")
      val paragraphs = blocks(second.document).collect { case p: ParagraphNode => p }
      paragraphs(4).format.get(NumberingRestart) shouldBe Some(NumberingRestart(5))
      paragraphs(6).format.get(Numbering) shouldBe None
      paragraphs(7).format.get(Numbering) shouldBe Some(Numbering.Numbered(NumberingId("0"), 1))
      // The restart is a new instance that starts at 5, past every number the file had.
      parts should include(
        "<w:num w:numId=\"6\"><w:abstractNumId w:val=\"0\"/><w:lvlOverride w:ilvl=\"0\"><w:startOverride w:val=\"5\"/></w:lvlOverride></w:num>"
      )
      // After a restart, the definition's paragraphs name the instance that restarted (D-WL146).
      numIds(main) shouldBe Vector(1, 1, 2, 2, 6, 0, 6)
  }

  it should "write Ember's lists as numbered paragraphs that count as the lists did" in {
    val document = lists
    for
      bytes  <- write(document)
      parts  <- part(bytes, "/word/numbering.xml")
      second <- read(bytes)
      third  <- write(second.document).flatMap(read)
    yield
      labelled(second.document).dropRight(1) shouldBe labelled(document)
      // A list without a definition is written with the template's for its kind, from 1.
      labelled(second.document).last shouldBe ("ohne Definition" -> "1.")
      labelled(document) shouldBe Vector(
        "a"    -> "•",
        "b"    -> "•",
        "b1"   -> "◦",
        "eins" -> "1.",
        "zwei" -> "2.",
        "drei" -> "1.",
        "vier" -> "2."
      )
      // The lists that start where Word would go on counting, and only they, have an instance of
      // their own: the third, and the one without a definition behind the fourth.
      "<w:startOverride ".r.findAllMatchIn(parts).length shouldBe 2
      parts should include("<w:name w:val=\"Bullets\"/>")
      val paragraphs = blocks(second.document).collect { case p: ParagraphNode => p }
      // The second block of an item stands where the item's text does.
      paragraphs
        .find(p => texts(second.document, p.id) == Vector("zwei weiter"))
        .get
        .format
        .get(IndentStart) shouldBe Some(IndentStart(Length.twips(720)))
      withoutParts(third.document) shouldBe withoutParts(second.document)
  }

  it should "keep a w:numPr without a level as it was, after a restart too" in {
    // Word leaves the first level out (17.9.3); 64 paragraphs of the corpus name the plain
    // instance again after another one restarted the definition.
    val levelless = (id: Int, text: String) =>
      s"""<w:p><w:pPr><w:numPr><w:numId w:val="$id"/></w:numPr></w:pPr><w:r><w:t>$text</w:t></w:r></w:p>"""
    val body =
      Vector(levelless(1, "eins"), levelless(1, "zwei"), levelless(2, "neu"), levelless(1, "alt"))
    for
      first  <- read(docx(body.mkString, numbering = Some(numbering)))
      bytes  <- write(first.document)
      main   <- part(bytes, "/word/document.xml")
      second <- read(bytes)
    yield
      withoutParts(second.document) shouldBe withoutParts(first.document)
      "<w:numPr><w:numId w:val=\"[12]\"/></w:numPr>".r.findAllMatchIn(main).length shouldBe 4
      labels(first.document) shouldBe Vector("1.", "2.", "1.", "2.")
  }

  it should "write no numbering part for a document that numbers nothing" in {
    for
      first  <- read(docx("<w:p><w:r><w:t>Text</w:t></w:r></w:p>"))
      bytes  <- write(first.document)
      parts  <- names(bytes)
      second <- read(bytes)
    yield
      parts should not contain "/word/numbering.xml"
      NumberingCatalog.of(first.document).definitions.size shouldBe 4
      withoutParts(second.document) shouldBe withoutParts(first.document)
  }

object DocxNumberingSpec:

  import DocxRoundTripSpec.*

  private val wordNs = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"

  private def lvl(
      ilvl: Int,
      format: String,
      text: String,
      start: Boolean = true,
      extra: String = ""
  ) =
    val first = if start then "<w:start w:val=\"1\"/>" else ""
    s"""<w:lvl w:ilvl="$ilvl" w:tplc="0409000F">$first<w:numFmt w:val="$format"/><w:lvlText w:val="$text"/><w:lvlJc w:val="left"/><w:pPr><w:ind w:left="${720 * (ilvl + 1)}" w:hanging="360"/></w:pPr>$extra</w:lvl>"""

  /** Two abstract definitions; a plain instance, one that restarts, one of bullets, one with a
    * level of its own, and one whose abstract definition the part lacks.
    */
  val numbering: String =
    val bulletLevel = lvl(
      0,
      "bullet",
      "•",
      start = false,
      extra = "<w:rPr><w:rFonts w:ascii=\"Symbol\" w:hAnsi=\"Symbol\" w:hint=\"default\"/></w:rPr>"
    )
    val ordinal =
      lvl(1, "ordinal", "%2").replace("<w:lvlJc w:val=\"left\"/>", "<w:lvlJc w:val=\"right\"/>")
    s"""<w:numbering xmlns:w="$wordNs">
       |<w:abstractNum w:abstractNumId="0"><w:nsid w:val="1A2B3C4D"/><w:multiLevelType w:val="hybridMultilevel"/>
       |${lvl(0, "decimal", "%1.")}${lvl(1, "lowerLetter", "%2)").replace(
        "w:tplc=\"0409000F\"",
        "w:tplc=\"04090019\""
      )}
       |</w:abstractNum>
       |<w:abstractNum w:abstractNumId="1"><w:name w:val="Punkte"/>$bulletLevel$ordinal</w:abstractNum>
       |<w:num w:numId="1"><w:abstractNumId w:val="0"/></w:num>
       |<w:num w:numId="2"><w:abstractNumId w:val="0"/><w:lvlOverride w:ilvl="0"><w:startOverride w:val="1"/></w:lvlOverride></w:num>
       |<w:num w:numId="3"><w:abstractNumId w:val="1"/></w:num>
       |<w:num w:numId="4"><w:abstractNumId w:val="0"/><w:lvlOverride w:ilvl="0"><w:lvl w:ilvl="0"><w:start w:val="1"/><w:numFmt w:val="upperRoman"/><w:lvlText w:val="%1."/></w:lvl></w:lvlOverride></w:num>
       |<w:num w:numId="5"><w:abstractNumId w:val="9"/></w:num>
       |</w:numbering>""".stripMargin

  private def p(numId: Int, ilvl: Int, text: String): String =
    s"""<w:p><w:pPr><w:numPr><w:ilvl w:val="$ilvl"/><w:numId w:val="$numId"/></w:numPr></w:pPr><w:r><w:t>$text</w:t></w:r></w:p>"""

  val body: String = Vector(
    p(1, 0, "eins"),
    p(1, 1, "a"),
    p(2, 0, "neu"),
    p(2, 0, "zwei"),
    p(1, 0, "weiter"),
    p(0, 0, "ohne"),
    p(3, 0, "punkt"),
    p(4, 0, "roemisch"),
    p(5, 0, "nichts")
  ).mkString

  /** Abstract definition 0 names `Heading1` at its second level. */
  val styles: String =
    s"""<w:styles xmlns:w="$wordNs">
       |<w:style w:type="paragraph" w:styleId="Heading1"><w:name w:val="heading 1"/><w:pPr><w:numPr><w:numId w:val="1"/></w:numPr></w:pPr></w:style>
       |<w:style w:type="paragraph" w:styleId="ListBullet"><w:name w:val="List Bullet"/><w:pPr><w:numPr><w:ilvl w:val="1"/><w:numId w:val="3"/></w:numPr></w:pPr></w:style>
       |<w:style w:type="paragraph" w:styleId="Plain"><w:name w:val="Plain"/><w:basedOn w:val="ListBullet"/><w:pPr><w:numPr><w:numId w:val="0"/></w:numPr></w:pPr></w:style>
       |</w:styles>""".stripMargin

  val styledBody: String =
    Vector("Heading1" -> "Kapitel", "ListBullet" -> "Punkt", "Plain" -> "Text").map {
      (style, text) =>
        s"""<w:p><w:pPr><w:pStyle w:val="$style"/></w:pPr><w:r><w:t>$text</w:t></w:r></w:p>"""
    }.mkString

  /** The numbering part of the styles' file: level 1 of definition 0 names `Heading1`. */
  def numberingWithLink: String =
    numbering.replace(
      "<w:numFmt w:val=\"lowerLetter\"/>",
      "<w:numFmt w:val=\"lowerLetter\"/><w:pStyle w:val=\"Heading1\"/>"
    )

  private def extrasOf(node: ParagraphNode): String =
    node.format
      .get(DocxParagraphExtras.propertyId)
      .collect { case extras: DocxParagraphExtras => extras.xml }
      .flatMap(xml => "<w:numId [^>]*/>".r.findFirstIn(xml))
      .getOrElse("")

  /** The label of each paragraph of the body, empty where it has none. */
  def labels(document: DocumentRead): Vector[String] =
    val index = NumberingIndex.compute(document)
    blocks(document).collect { case block @ (_: ParagraphNode | _: HeadingNode) =>
      index.labelOf(block.id).fold("")(_.text)
    }

  /** The labelled blocks of a document in its order, with their text. */
  def labelled(document: DocumentRead): Vector[(String, String)] =
    val index                                      = NumberingIndex.compute(document)
    def walk(id: NodeId): Vector[(String, String)] =
      document.node(id).toVector.flatMap {
        case p: ParagraphNode =>
          index.labelOf(p.id).map(label => texts(document, p.id).mkString -> label.text).toVector
        case element: ElementNode => element.children.flatMap(walk)
        case _                    => Vector.empty
      }
    walk(document.rootId)

  def numIds(main: String): Vector[Int] =
    "<w:numId w:val=\"([0-9]+)\"/>".r.findAllMatchIn(main).map(_.group(1).toInt).toVector

  /** The imported body changed: the fifth paragraph restarts at 5, the seventh is not numbered, the
    * eighth is at the second level of definition 0, the last is gone.
    */
  def edited(document: Document): Document =
    val paragraphs = blocks(document).collect { case p: ParagraphNode => p }
    val changed    = Map(
      paragraphs(4).id -> paragraphs(4).withFormat(paragraphs(4).format + NumberingRestart(5)),
      paragraphs(6).id -> paragraphs(6).withFormat(paragraphs(6).format - Numbering.propertyId),
      paragraphs(7).id -> paragraphs(7).withFormat(
        paragraphs(7).format + Numbering.Numbered(NumberingId("0"), 1)
      )
    )
    val last  = paragraphs.last
    val nodes = document.nodes.toVector
      .filterNot(node => node.id == last.id || last.children.contains(node.id))
      .map {
        case root: RootNode if root.id == document.rootId =>
          root.copy(children = root.children.filterNot(_ == last.id))
        case node => changed.getOrElse(node.id, node)
      }
    Document
      .build(schema, document.rootId, nodes, document.headId)
      .fold(e => throw new AssertionError(e.toString), identity)

  /** A document made in Ember: bullets with a nested list, numbers, numbers that start again,
    * numbers that go on, and a list without a definition.
    */
  def lists: Document =
    var next         = 0
    def id(): NodeId =
      next += 1
      NodeId(s"x$next")
    val nodes                           = Vector.newBuilder[EditorNode]
    def paragraph(text: String): NodeId =
      val (pid, tid) = (id(), id())
      nodes += ParagraphNode(pid, Vector(tid))
      nodes += TextNode(tid, text, MarkSet.empty)
      pid
    def item(blocks: NodeId*): NodeId =
      val itemId = id()
      nodes += ListItemNode(itemId, blocks.toVector)
      itemId
    def list(kind: ListKind, format: FormatSet, items: NodeId*): NodeId =
      val listId = id()
      nodes += ListNode(listId, items.toVector, kind, format = format)
      listId
    val bullets = FormatSet.of(ListNumbering(DefaultTemplate.Bullets))
    val numbers = FormatSet.of(ListNumbering(DefaultTemplate.Numbers))
    val nested  = list(ListKind.Unordered, FormatSet.empty, item(paragraph("b1")))
    val top     = Vector(
      list(ListKind.Unordered, bullets, item(paragraph("a")), item(paragraph("b"), nested)),
      paragraph("Zwischen"),
      list(
        ListKind.Ordered,
        numbers,
        item(paragraph("eins")),
        item(paragraph("zwei"), paragraph("zwei weiter"))
      ),
      list(ListKind.Ordered, numbers, item(paragraph("drei"))),
      list(
        ListKind.Ordered,
        FormatSet.of(ListNumbering(DefaultTemplate.Numbers, continues = true)),
        item(paragraph("vier"))
      ),
      list(ListKind.Ordered, FormatSet.empty, item(paragraph("ohne Definition")))
    )
    val (rootId, headId) = (id(), id())
    Document
      .build(
        schema,
        rootId,
        Vector(RootNode(rootId, top), HeadNode(headId, DefaultTemplate.parts)) ++
          DefaultTemplate.nodes ++ nodes.result(),
        Some(headId)
      )
      .fold(e => throw new AssertionError(e.toString), identity)
