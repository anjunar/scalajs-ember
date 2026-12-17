package ember.editor.docx

import org.scalatest.flatspec.AsyncFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.concurrent.Future

/** Word's templates in DOCX (docs/WORD-LEVEL-PLAN.md, 5.13; WL10, D-WL261): a `.dotx` file read as
  * a template and written back as one, any document written as one, and a document made from one
  * written as a document.
  */
final class DocxTemplatesSpec extends AsyncFlatSpec with Matchers:

  implicit override def executionContext: scala.concurrent.ExecutionContext =
    TestPlatform.executionContext

  import DocxRoundTripSpec.{docx, read, write}

  /** The content types of a package. */
  private def types(bytes: Array[Byte]): Future[String] =
    val archive = ZipArchive.open(bytes).fold(error => fail(error.kind), identity)
    archive
      .read(archive.entries.find(_.name == "[Content_Types].xml").get)
      .map(_.flatMap(Utf8.decode).fold(error => fail(error.kind), identity))

  private val Template = "wordprocessingml.template.main+xml"
  private val Main     = "wordprocessingml.document.main+xml"

  "A DOCX template" should "be written as one, read as one, written back as one and made a document" in {
    for
      imported <- read(docx("<w:p><w:r><w:t>Vorlage</w:t></w:r></w:p>"))
      dotx     <- DocxTemplates
        .write(imported.document, DocxMediaStore.inMemory())
        .map(_.fold(error => fail(error.kind), _.bytes))
      written  <- types(dotx)
      template <- read(dotx)
      again    <- write(template.document)
      kept     <- types(again)
      made     <- write(DocxTemplates.asDocument(template.document))
      document <- types(made)
      plain    <- typesOf(write(imported.document))
    yield
      DocxTemplates.isTemplate(imported.document) shouldBe false
      written should include(Template)
      written should not include Main
      DocxTemplates.isTemplate(template.document) shouldBe true
      kept should include(Template)
      document should include(Main)
      document should not include Template
      plain should include(Main)
      DocxTemplates.asDocument(imported.document) should be theSameInstanceAs imported.document
  }

  private def typesOf(bytes: Future[Array[Byte]]): Future[String] = bytes.flatMap(types(_))
