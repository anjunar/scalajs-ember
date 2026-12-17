package ember.editor.docx

import ember.editor.core.*
import ember.editor.richtext.ParagraphNode
import ember.editor.section.*
import org.scalatest.flatspec.AsyncFlatSpec
import org.scalatest.matchers.should.Matchers

/** Line numbers in DOCX (WL9, D-WL216): `w:lnNumType` of a section and `w:suppressLineNumbers` of a
  * paragraph, read and written on the JVM and on Scala.js. LibreOffice read the file's `start` as
  * the number before the first line's and a missing `countBy` as no numbers, as these tests do.
  */
final class DocxLineNumberSpec extends AsyncFlatSpec with Matchers:

  implicit override def executionContext: scala.concurrent.ExecutionContext =
    TestPlatform.executionContext

  import DocxRoundTripSpec.*
  import DocxSectionSpec.*

  private val pageNumbers = """<w:pgNumType w:fmt="lowerRoman" w:start="1"/>"""

  // The two sections of DocxSectionSpec, the first with these line numbers, its first paragraph
  // left out of them.
  private def numbered(element: String): Array[Byte] =
    sectioned((name, text) =>
      if name != "word/document.xml" then text
      else
        text
          .replace(pageNumbers, element + pageNumbers)
          .replace(
            "<w:p><w:r><w:t>Eins</w:t>",
            "<w:p><w:pPr><w:suppressLineNumbers/></w:pPr><w:r><w:t>Eins</w:t>"
          )
    )

  private def paragraphs(document: DocumentRead): Vector[ParagraphNode] =
    blocks(document).collect { case paragraph: ParagraphNode => paragraph }

  behavior of "line numbers in DOCX"

  it should "read a section's line numbers, with the next section's none, and a paragraph left out" in {
    val element =
      """<w:lnNumType w:countBy="2" w:start="4" w:distance="360" w:restart="newSection"/>"""
    for
      first  <- read(numbered(element))
      bytes  <- write(first.document)
      main   <- part(bytes, "/word/document.xml")
      second <- read(bytes)
    yield
      val lines = LineNumbering(2, 5, Some(Length.twips(360)), LineNumberRestart.EachSection)
      LineNumbering.of(first.document) shouldBe Vector(lines, LineNumbering.off)
      paragraphs(first.document).head.format.get(SuppressLineNumbers) shouldBe
        Some(SuppressLineNumbers(true))
      sectionExtras(FirstSectionNode.of(first.document).get.setup) should not include "lnNumType"
      main.split("<w:lnNumType").length - 1 shouldBe 1
      main should include(element)
      main should include("<w:suppressLineNumbers/>")
      withoutParts(second.document) shouldBe withoutParts(first.document)
  }

  it should "read an element without a count as no numbers, and write it back as it was" in {
    val element = """<w:lnNumType w:restart="continuous"/>"""
    for
      first  <- read(numbered(element))
      bytes  <- write(first.document)
      main   <- part(bytes, "/word/document.xml")
      second <- read(bytes)
    yield
      val lines = LineNumbering(countBy = 0, restart = LineNumberRestart.Continuous)
      LineNumbering.of(first.document) shouldBe Vector(lines, lines)
      LineNumbering.any(first.document) shouldBe false
      main should include(element)
      withoutParts(second.document) shouldBe withoutParts(first.document)
  }

  it should "keep an element it cannot read in the section's carrier" in {
    val element = """<w:lnNumType w:countBy="many"/>"""
    for
      first <- read(numbered(element))
      main  <- write(first.document).flatMap(part(_, "/word/document.xml"))
    yield
      LineNumbering.of(first.document) shouldBe Vector(LineNumbering.off, LineNumbering.off)
      sectionExtras(FirstSectionNode.of(first.document).get.setup) should include("lnNumType")
      main should include(element)
  }

  it should "write the line numbers a section made in Ember inherits into its own properties" in {
    val document = Document
      .build(
        schema,
        made.rootId,
        made.nodes.toVector.map {
          case first: FirstSectionNode => first.copy(setup = first.setup + LineNumbering(5))
          case other                   => other
        },
        made.headId
      )
      .fold(e => fail(e.toString), identity)
    for
      bytes  <- write(document)
      main   <- part(bytes, "/word/document.xml")
      second <- read(bytes)
    yield
      LineNumbering.of(document) shouldBe Vector(LineNumbering(5), LineNumbering(5))
      main.split("""<w:lnNumType w:countBy="5"/>""").length - 1 shouldBe 2
      LineNumbering.of(second.document) shouldBe Vector(LineNumbering(5), LineNumbering(5))
  }
