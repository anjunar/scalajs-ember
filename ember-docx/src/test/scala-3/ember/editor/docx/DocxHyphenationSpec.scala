package ember.editor.docx

import ember.editor.core.*
import ember.editor.section.*
import org.scalatest.flatspec.AsyncFlatSpec
import org.scalatest.matchers.should.Matchers

/** Hyphenation in DOCX (WL9): the four settings of Word's automatic hyphenation, read into the
  * document's [[Hyphenation]] on the first section and written back, on the JVM and on Scala.js.
  */
final class DocxHyphenationSpec extends AsyncFlatSpec with Matchers:

  implicit override def executionContext: scala.concurrent.ExecutionContext =
    TestPlatform.executionContext

  import DocxRoundTripSpec.*
  import DocxSectionSpec.*

  // The sections of DocxSectionSpec with these settings of hyphenation before the odd and even pages.
  private def hyphenated(settings: String): Array[Byte] =
    sectioned((name, text) =>
      if name != "word/settings.xml" then text
      else text.replace("<w:evenAndOddHeaders/>", settings + "<w:evenAndOddHeaders/>")
    )

  private def withHyphenation(document: Document, value: Hyphenation): Document =
    Document
      .build(
        document.schema,
        document.rootId,
        document.nodes.toVector.map {
          case first: FirstSectionNode =>
            first.copy(setup =
              if value == Hyphenation.off then first.setup - Hyphenation.propertyId
              else first.setup + value
            )
          case other => other
        },
        document.headId
      )
      .fold(e => fail(e.toString), identity)

  behavior of "hyphenation in DOCX"

  it should "read Word's four settings and write them back as they were" in {
    val settings =
      """<w:autoHyphenation/><w:consecutiveHyphenLimit w:val="2"/>""" +
        """<w:hyphenationZone w:val="425"/><w:doNotHyphenateCaps/>"""
    for
      first   <- read(hyphenated(settings))
      bytes   <- write(first.document)
      written <- part(bytes, "/word/settings.xml")
      second  <- read(bytes)
    yield
      val expected = Hyphenation(zone = Some(Length.twips(425)), limit = 2, caps = false)
      Hyphenation.of(first.document) shouldBe expected
      written should include(settings + "<w:evenAndOddHeaders/>")
      Hyphenation.of(second.document) shouldBe expected
      withoutParts(second.document) shouldBe withoutParts(first.document)
  }

  it should "write a change made in Ember in Word's order, and none where it is off" in {
    for
      first   <- read(hyphenated("""<w:autoHyphenation w:val="false"/>"""))
      on      <- write(withHyphenation(first.document, Hyphenation(limit = 3)))
      onText  <- part(on, "/word/settings.xml")
      off     <- write(withHyphenation(first.document, Hyphenation.off))
      offText <- part(off, "/word/settings.xml")
      back    <- read(on)
    yield
      Hyphenation.of(first.document) shouldBe Hyphenation.off
      onText should include(
        """<w:defaultTabStop w:val="708"/><w:autoHyphenation/><w:consecutiveHyphenLimit w:val="3"/>"""
      )
      Hyphenation.of(back.document) shouldBe Hyphenation(limit = 3)
      // Off as the file says it: its own element stays.
      offText should include("""<w:autoHyphenation w:val="false"/>""")
  }

  it should "read a zone it cannot read as Word's default, and keep the file's element" in {
    val settings = """<w:autoHyphenation/><w:hyphenationZone w:val="wide"/>"""
    for
      first   <- read(hyphenated(settings))
      written <- write(first.document).flatMap(part(_, "/word/settings.xml"))
    yield
      Hyphenation.of(first.document) shouldBe Hyphenation()
      written should include(settings)
  }

  it should "give a document made in Ember its hyphenation in new settings" in {
    for
      bytes   <- write(withHyphenation(made, Hyphenation()))
      written <- part(bytes, "/word/settings.xml")
      back    <- read(bytes)
    yield
      written should include("<w:autoHyphenation/>")
      Hyphenation.of(back.document) shouldBe Hyphenation()
  }
