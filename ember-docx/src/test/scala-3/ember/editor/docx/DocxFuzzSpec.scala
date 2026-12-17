package ember.editor.docx

import ember.editor.core.{Document, NodeIdGenerator, Schema}
import org.scalatest.flatspec.AsyncFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.concurrent.Future
import scala.util.Random

/** Fuzz tests of the import and the export (docs/WORD-LEVEL-PLAN.md, 5.10, security): the hand-made
  * fixture changed at random, with a fixed seed, so that a failure comes back on every run and on
  * both platforms. Whatever the bytes, the import ends in a document or in an error with a kind,
  * never in an exception; and what it takes, the export writes and the import takes again, as the
  * same Ember model.
  */
final class DocxFuzzSpec extends AsyncFlatSpec with Matchers:

  implicit override def executionContext: scala.concurrent.ExecutionContext =
    TestPlatform.executionContext

  import DocxRoundTripSpec.{schema, withoutParts}

  /** What one changed file did: refused, or taken and written back as the same model. */
  private def attempt(bytes: Array[Byte]): Future[String] = attemptWith(bytes, schema, withoutParts)

  /** The same with another schema and its comparison: the review's (DX4). */
  private def attemptWith(
      bytes: Array[Byte],
      schema: Schema,
      withoutParts: Document => String
  ): Future[String] =
    DocxImport
      .read(bytes, schema, DocxMediaStore.inMemory(), NodeIdGenerator.sequential("n"))
      .flatMap {
        case Left(error)  => Future.successful("refused: " + error.kind)
        case Right(first) =>
          val media = DocxMediaStore.inMemory()
          DocxExport.write(first.document, media).flatMap {
            case Left(error) => Future.successful("export failed: " + error.kind)
            case Right(out)  =>
              DocxImport
                .read(out.bytes, schema, DocxMediaStore.inMemory(), NodeIdGenerator.sequential("n"))
                .map {
                  case Left(error)   => "reimport failed: " + error.kind
                  case Right(second) =>
                    if withoutParts(second.document) == withoutParts(first.document) then "taken"
                    else "model differs"
                }
          }
      }
      .recover { case error: Throwable => "exception: " + error.getClass.getName }

  /** The outcomes of every case, one after the other. */
  private def all(
      cases: Vector[Array[Byte]],
      one: Array[Byte] => Future[String] = attempt
  ): Future[Vector[String]] =
    cases.foldLeft(Future.successful(Vector.empty[String])) { (done, bytes) =>
      done.flatMap(outcomes => one(bytes).map(outcomes :+ _))
    }

  private val pieces = Vector(
    "<",
    ">",
    "&",
    "\"",
    "'",
    "<w:p>",
    "</w:p>",
    "<w:r>",
    "</w:r>",
    "<w:t>",
    "</w:t>",
    "&amp;",
    "&#0;",
    "&#xD800;",
    "&bogus;",
    "<!DOCTYPE x>",
    "<![CDATA[",
    "]]>",
    "<?pi?>",
    "<!--",
    "-->",
    "\u0000",
    "￾",
    "xmlns:w=\"\"",
    " w:val=\"1\"",
    "<w:sdt><w:sdtContent>",
    "</w:sdtContent>",
    "<w:ins w:id=\"1\">",
    "</w:ins>",
    "<w:hyperlink r:id=\"rId99\">",
    "</w:hyperlink>",
    "<w:fldChar w:fldCharType=\"begin\"/>",
    "<w:fldChar w:fldCharType=\"end\"/>",
    "<w:instrText> HYPERLINK \"javascript:x\" </w:instrText>",
    "<mc:AlternateContent>",
    "<w:sym w:font=\"Wingdings\" w:char=\"F0FC\"/>",
    "<w:rPr><w:b/></w:rPr>"
  )

  /** Markup of tables, for the table cases alone: the other cases keep their seeds' changes. */
  private val tablePieces = Vector(
    "<w:tc><w:p/></w:tc>",
    "<w:tc><w:tcPr><w:gridSpan w:val=\"2\"/></w:tcPr><w:p/></w:tc>",
    "<w:tc><w:tcPr><w:vMerge/></w:tcPr><w:p/></w:tc>",
    "<w:tr><w:tc><w:p/></w:tc></w:tr>",
    "<w:tbl><w:tblPr/><w:tblGrid/><w:tr><w:tc><w:p/></w:tc></w:tr></w:tbl>",
    "<w:tblGrid><w:gridCol w:w=\"100\"/></w:tblGrid>",
    "<w:gridSpan w:val=\"3\"/>",
    "<w:gridSpan w:val=\"0\"/>",
    "<w:gridSpan w:val=\"99999\"/>",
    "<w:vMerge/>",
    "<w:vMerge w:val=\"restart\"/>",
    "<w:gridBefore w:val=\"2\"/>",
    "<w:gridAfter w:val=\"-1\"/>",
    "<w:gridCol w:w=\"x\"/>",
    "<w:tblHeader/>",
    "<w:trHeight w:val=\"400\" w:hRule=\"exact\"/>",
    "<w:tcMar><w:top w:w=\"10\" w:type=\"dxa\"/></w:tcMar>",
    "<w:tblLook w:val=\"04A0\"/>",
    "<w:tblW w:w=\"50%\" w:type=\"pct\"/>",
    "<w:sdt><w:sdtContent><w:p/></w:sdtContent></w:sdt>",
    "<w:bookmarkStart w:id=\"9\" w:name=\"m\"/>",
    "<w:bookmarkEnd w:id=\"9\"/>",
    "<w:p/>",
    "<w:r><w:t>x</w:t></w:r>"
  )

  /** `text` with one to three changes: a range deleted, markup put in, a range repeated. */
  private def changed(text: String, random: Random): String =
    var out   = text
    val times = 1 + random.nextInt(3)
    for _ <- 0 until times do
      val at = if out.isEmpty then 0 else random.nextInt(out.length)
      out = random.nextInt(3) match
        case 0 =>
          val end = math.min(out.length, at + 1 + random.nextInt(40))
          out.substring(0, at) + out.substring(end)
        case 1 =>
          out.substring(0, at) + pieces(random.nextInt(pieces.length)) + out.substring(at)
        case _ =>
          val end = math.min(out.length, at + 1 + random.nextInt(80))
          out.substring(0, end) + out.substring(at, end) + out.substring(end)
    out

  /** Where the elements of `text` start and end, empty ones too. */
  private def elements(text: String): Vector[(Int, Int)] =
    val tag   = "<(/?)([^\\s>/]+)[^>]*?(/?)>".r
    val spans = Vector.newBuilder[(Int, Int)]
    var open  = List.empty[Int]
    tag.findAllMatchIn(text).foreach { m =>
      if m.group(1) == "/" then
        open match
          case start :: rest => spans += ((start, m.end)); open = rest
          case Nil           => ()
      else if m.group(3) == "/" then spans += ((m.start, m.end))
      else open = m.start :: open
    }
    spans.result()

  /** `text` with one to three changes of whole elements: one deleted, one put in, one repeated, one
    * moved. The XML stays well formed, so every case reaches the table mapping.
    */
  private def changedElements(text: String, random: Random, pieces: Vector[String]): String =
    var out   = text
    val times = 1 + random.nextInt(3)
    for _ <- 0 until times if elements(out).nonEmpty do
      val spans      = elements(out)
      val (from, to) = spans(random.nextInt(spans.length))
      val places     = spans.flatMap((a, b) => Vector(a, b))
      val at         = places(random.nextInt(places.length))
      out = random.nextInt(4) match
        case 0 => out.substring(0, from) + out.substring(to)
        case 1 => out.substring(0, at) + pieces(random.nextInt(pieces.length)) + out.substring(at)
        case 2 => out.substring(0, to) + out.substring(from, to) + out.substring(to)
        case _ =>
          val element = out.substring(from, to)
          val rest    = out.substring(0, from) + out.substring(to)
          val there   = elements(rest).flatMap((a, b) => Vector(a, b)) :+ 0
          val into    = there(random.nextInt(there.length))
          rest.substring(0, into) + element + rest.substring(into)
    out

  behavior of "the DOCX import, given changed files"

  it should "end in a document or an error with a kind when the bytes of the package change" in {
    val random   = new Random(20261216L)
    val original = Fixtures.docx()
    val cases    = Vector.fill(150) {
      val bytes = original.clone()
      random.nextInt(3) match
        case 0 =>
          for _ <- 0 until 1 + random.nextInt(4) do
            bytes(random.nextInt(bytes.length)) = random.nextInt(256).toByte
          bytes
        case 1 => bytes.take(random.nextInt(bytes.length))
        case _ =>
          val from = random.nextInt(bytes.length)
          val to   = math.min(bytes.length, from + 1 + random.nextInt(64))
          bytes.take(to) ++ bytes.slice(from, to) ++ bytes.drop(to)
    }
    for outcomes <- all(cases)
    yield
      outcomes.filter(_.startsWith("exception")) shouldBe empty
      outcomes.filterNot(o => o.startsWith("refused") || o == "taken") shouldBe empty
  }

  it should "write back what it takes of a main part changed at random, as the same model" in {
    val random = new Random(4711L)
    val cases  = Vector.fill(150) {
      Fixtures.docx(replace =
        Map(
          "word/document.xml" -> Fixtures.deflated(
            "word/document.xml",
            changed(Fixtures.document, random)
          )
        )
      )
    }
    for outcomes <- all(cases)
    yield
      outcomes.filterNot(o => o.startsWith("refused") || o == "taken") shouldBe empty
      // The changes must leave some files readable, or the test proves nothing about the export.
      outcomes.count(_ == "taken") should be > 10
  }

  it should "write back what it takes of a table changed at random, as the same model" in {
    val random = new Random(1216L)
    val tables = DocxTableSpec.merged + DocxTableSpec.simple +
      """<w:tbl><w:tblPr/><w:tblGrid><w:gridCol w:w="4000"/></w:tblGrid><w:tr><w:tc>
        |<w:tbl><w:tblPr/><w:tblGrid><w:gridCol w:w="2000"/></w:tblGrid><w:tr><w:tc><w:p/></w:tc></w:tr></w:tbl>
        |<w:p/></w:tc></w:tr></w:tbl><w:p/>""".stripMargin
    val cases =
      Vector.fill(200)(DocxRoundTripSpec.docx(changedElements(tables, random, tablePieces)))
    for outcomes <- all(cases)
    yield
      // The changes keep the XML well formed: every case is taken (4000 cases of another seed
      // were, once).
      outcomes.distinct shouldBe Vector("taken")
  }

  it should "write back what it takes of a table style changed at random, as the same model" in {
    val random = new Random(1217L)
    val pieces = tablePieces ++ Vector(
      "<w:tblStylePr w:type=\"lastCol\"><w:rPr><w:i/></w:rPr></w:tblStylePr>",
      "<w:tblStylePr w:type=\"firstRow\"/>",
      "<w:tblStylePr w:type=\"nonsense\"><w:pPr/></w:tblStylePr>",
      "<w:tblStyleColBandSize w:val=\"0\"/>",
      "<w:tblStyleRowBandSize w:val=\"3\"/>",
      "<w:tcPr><w:vAlign w:val=\"bottom\"/></w:tcPr>",
      "<w:trPr><w:cantSplit/></w:trPr>",
      "<w:tblPr><w:jc w:val=\"center\"/></w:tblPr>"
    )
    val cases = Vector.fill(200)(
      DocxRoundTripSpec.docx(
        DocxTableSpec.simple,
        styles = Some(changedElements(DocxTableSpec.tableStyles, random, pieces))
      )
    )
    for outcomes <- all(cases)
    yield
      // A case that deletes the style part's root, repeats it or moves an element out of it leaves
      // a part that is no XML document, which the import refuses as such (21 of the 200).
      outcomes.filterNot(o => o.startsWith("refused: xml:") || o == "taken") shouldBe empty
      outcomes.count(_ == "taken") should be > 150
  }

  it should "write back what it takes of a numbering part changed at random, as the same model" in {
    val random = new Random(1745L)
    val pieces = Vector(
      "<w:lvl w:ilvl=\"0\"><w:numFmt w:val=\"upperLetter\"/></w:lvl>",
      "<w:lvl w:ilvl=\"12\"/>",
      "<w:lvlRestart w:val=\"0\"/>",
      "<w:lvlRestart w:val=\"7\"/>",
      "<w:start w:val=\"-3\"/>",
      "<w:start w:val=\"x\"/>",
      "<w:numFmt w:val=\"nonsense\"/>",
      "<w:suff w:val=\"space\"/>",
      "<w:pStyle w:val=\"Heading1\"/>",
      "<w:isLgl/>",
      "<w:lvlOverride w:ilvl=\"1\"><w:startOverride w:val=\"4\"/></w:lvlOverride>",
      "<w:lvlOverride w:ilvl=\"0\"><w:lvl w:ilvl=\"0\"/></w:lvlOverride>",
      "<w:abstractNumId w:val=\"1\"/>",
      "<w:abstractNumId w:val=\"77\"/>",
      "<w:numStyleLink w:val=\"Heading1\"/>",
      "<w:styleLink w:val=\"Heading1\"/>",
      "<w:num w:numId=\"3\"><w:abstractNumId w:val=\"0\"/></w:num>",
      "<w:abstractNum w:abstractNumId=\"0\"/>"
    )
    val body  = DocxNumberingSpec.body + DocxNumberingSpec.styledBody
    val cases = Vector.fill(200)(
      DocxRoundTripSpec.docx(
        body,
        styles = Some(DocxNumberingSpec.styles),
        numbering = Some(changedElements(DocxNumberingSpec.numberingWithLink, random, pieces))
      )
    )
    for outcomes <- all(cases)
    yield
      // As with the table styles, a case that leaves the part no XML document is refused as such.
      outcomes.filterNot(o => o.startsWith("refused: xml:") || o == "taken") shouldBe empty
      outcomes.count(_ == "taken") should be > 150
  }

  it should "write back what it takes of a style part changed at random, as the same model" in {
    val random = new Random(1704L)
    // A small part: most changes leave it no XML, so more cases.
    val cases = Vector.fill(200) {
      Fixtures.docx(replace =
        Map(
          "word/styles.xml" -> Fixtures.stored("word/styles.xml", changed(Fixtures.styles, random))
        )
      )
    }
    for outcomes <- all(cases)
    yield
      outcomes.filterNot(o => o.startsWith("refused") || o == "taken") shouldBe empty
      outcomes.count(_ == "taken") should be > 2
  }

  /** Markup of sections, headers and footers, fields, bookmarks and notes, for the cases of DX3. */
  private val storyPieces = Vector(
    "<w:sectPr/>",
    "<w:sectPr><w:pgSz w:w=\"0\" w:h=\"-5\"/></w:sectPr>",
    "<w:pPr><w:sectPr><w:type w:val=\"continuous\"/></w:sectPr></w:pPr>",
    "<w:headerReference w:type=\"default\" r:id=\"rIdH2\"/>",
    "<w:headerReference w:type=\"even\" r:id=\"rIdNone\"/>",
    "<w:footerReference w:type=\"first\" r:id=\"rIdF1\"/>",
    "<w:footerReference w:type=\"nonsense\" r:id=\"rIdH1\"/>",
    "<w:titlePg/>",
    "<w:titlePg w:val=\"0\"/>",
    "<w:cols w:num=\"0\"/>",
    "<w:cols w:num=\"99\" w:space=\"x\"/>",
    "<w:pgNumType w:fmt=\"nonsense\" w:start=\"-1\"/>",
    "<w:pgMar w:top=\"-1\"/>",
    "<w:vAlign w:val=\"both\"/>",
    "<w:evenAndOddHeaders/>",
    "<w:fldSimple w:instr=\" PAGE \"><w:r><w:t>1</w:t></w:r></w:fldSimple>",
    "<w:fldSimple w:instr=\"\"/>",
    "<w:r><w:fldChar w:fldCharType=\"begin\"/></w:r>",
    "<w:r><w:fldChar w:fldCharType=\"separate\"/></w:r>",
    "<w:r><w:fldChar w:fldCharType=\"end\"/></w:r>",
    "<w:r><w:instrText> REF _Ref100 \\h </w:instrText></w:r>",
    "<w:r><w:instrText> SEQ </w:instrText></w:r>",
    "<w:r><w:instrText> TOC \\o \"3-1\" </w:instrText></w:r>",
    "<w:r><w:instrText> PAGEREF _Toc2 </w:instrText></w:r>",
    "<w:bookmarkStart w:id=\"7\" w:name=\"_Toc1\"/>",
    "<w:bookmarkStart w:id=\"1\" w:name=\"_Ref101\"/>",
    "<w:bookmarkEnd w:id=\"7\"/>",
    "<w:bookmarkEnd w:id=\"1\"/>",
    "<w:hyperlink w:anchor=\"_Toc2\"><w:r><w:t>y</w:t></w:r></w:hyperlink>",
    "<w:r><w:footnoteReference w:id=\"1\"/></w:r>",
    "<w:r><w:footnoteReference w:id=\"99\"/></w:r>",
    "<w:r><w:endnoteReference w:id=\"2\"/></w:r>",
    "<w:r><w:footnoteRef/></w:r>",
    "<w:footnote w:id=\"1\"><w:p/></w:footnote>",
    "<w:footnote w:type=\"separator\" w:id=\"5\"/>",
    "<w:sdt><w:sdtContent><w:p/></w:sdtContent></w:sdt>",
    "<w:p/>",
    "<w:r><w:t>x</w:t></w:r>"
  )

  behavior of "the DOCX import of DX3, given changed files"

  it should "write back what it takes of fields, bookmarks and a table of contents changed at random" in {
    val random = new Random(1747L)
    val body   = DocxFieldSpec.fields + DocxFieldSpec.toc
    val cases  = Vector.fill(200)(
      DocxRoundTripSpec.docx(
        changedElements(body, random, storyPieces),
        styles = Some(DocxFieldSpec.headingStyles)
      )
    )
    for outcomes <- all(cases)
    yield
      // The changes keep the XML of the main part well formed: every case is taken (3,000 cases
      // of two other seeds were, once).
      outcomes.distinct shouldBe Vector("taken")
  }

  it should "write back what it takes of sections, headers and footers changed at random" in {
    val random = new Random(1748L)
    val parts  = Vector(
      "word/document.xml",
      "word/header1.xml",
      "word/header3.xml",
      "word/footer1.xml",
      "word/settings.xml"
    )
    val cases = Vector.fill(200) {
      val part = parts(random.nextInt(parts.length))
      DocxSectionSpec.sectioned((name, text) =>
        if name == part then changedElements(text, random, storyPieces) else text
      )
    }
    for outcomes <- all(cases)
    yield
      // A case that deletes a part's root, repeats it or moves an element out of it leaves a part
      // that is no XML document, which the import refuses as such.
      outcomes.filterNot(o => o.startsWith("refused: xml:") || o == "taken") shouldBe empty
      outcomes.count(_ == "taken") should be > 150
  }

  it should "write back what it takes of notes and their parts changed at random" in {
    val random = new Random(1749L)
    val parts  = Vector("word/document.xml", "word/footnotes.xml", "word/endnotes.xml")
    val cases  = Vector.fill(200) {
      val part = parts(random.nextInt(parts.length))
      DocxNoteSpec.noted((name, text) =>
        if name == part then changedElements(text, random, storyPieces) else text
      )
    }
    for outcomes <- all(cases)
    yield
      outcomes.filterNot(o => o.startsWith("refused: xml:") || o == "taken") shouldBe empty
      outcomes.count(_ == "taken") should be > 150
  }

  /** Markup of the review, for its cases alone. */
  private val reviewPieces = Vector(
    "<w:ins w:id=\"90\" w:author=\"X\">",
    "</w:ins>",
    "<w:del w:id=\"91\" w:author=\"\" w:date=\"nonsense\">",
    "</w:del>",
    "<w:r><w:delText>y</w:delText></w:r>",
    "<w:r><w:delInstrText> TOC </w:delInstrText></w:r>",
    "<w:moveFrom w:id=\"92\">",
    "</w:moveFrom>",
    "<w:moveTo w:id=\"93\" w:author=\"X\">",
    "</w:moveTo>",
    "<w:moveFromRangeStart w:id=\"94\" w:name=\"move1\"/>",
    "<w:moveFromRangeEnd w:id=\"94\"/>",
    "<w:moveToRangeStart w:id=\"95\" w:name=\"\"/>",
    "<w:moveToRangeEnd w:id=\"99\"/>",
    "<w:commentRangeStart w:id=\"0\"/>",
    "<w:commentRangeStart w:id=\"7\"/>",
    "<w:commentRangeEnd w:id=\"1\"/>",
    "<w:commentRangeEnd w:id=\"2\"/>",
    "<w:r><w:commentReference w:id=\"3\"/></w:r>",
    "<w:r><w:commentReference w:id=\"0\"/></w:r>",
    "<w:rPrChange w:id=\"96\"><w:rPr><w:i/><w:u w:val=\"single\"/></w:rPr></w:rPrChange>",
    "<w:pPrChange w:id=\"97\" w:author=\"X\"><w:pPr><w:pStyle w:val=\"Heading1\"/></w:pPr></w:pPrChange>",
    "<w:pPrChange w:id=\"98\"><w:pPr><w:numPr><w:numId w:val=\"1\"/></w:numPr></w:pPr></w:pPrChange>",
    "<w:trPr><w:del w:id=\"99\"/></w:trPr>",
    "<w:trackRevisions/>",
    "<w:trackRevisions w:val=\"0\"/>",
    "<w:annotationRef/>",
    "<w15:commentEx w15:paraId=\"0A000002\" w15:paraIdParent=\"0A000002\"/>",
    "<w15:commentEx w15:paraId=\"0A000001\" w15:paraIdParent=\"0A000002\" w15:done=\"x\"/>",
    "<w:comment w:id=\"0\" w:author=\"Z\"><w:p><w:r><w:t>wieder</w:t></w:r></w:p></w:comment>",
    "<w:hyperlink w:anchor=\"x\">",
    "</w:hyperlink>"
  ) ++ storyPieces.take(4)

  behavior of "the DOCX import of DX4, given changed files"

  it should "write back what it takes of comments and tracked changes changed at random" in {
    val random = new Random(1750L)
    val parts  = Vector(
      "word/document.xml",
      "word/document.xml",
      "word/comments.xml",
      "word/commentsExtended.xml",
      "word/settings.xml"
    )
    val cases = Vector.fill(300) {
      val part = parts(random.nextInt(parts.length))
      DocxReviewSpec.reviewed((name, text) =>
        if name == part then changedElements(text, random, reviewPieces) else text
      )
    }
    for outcomes <- all(
        cases,
        attemptWith(_, DocxReviewSpec.schema, DocxReviewSpec.withoutParts)
      )
    yield
      // 6,000 cases of two other seeds were taken or refused as no XML, once.
      outcomes.filterNot(o => o.startsWith("refused: xml:") || o == "taken") shouldBe empty
      outcomes.count(_ == "taken") should be > 220
  }
