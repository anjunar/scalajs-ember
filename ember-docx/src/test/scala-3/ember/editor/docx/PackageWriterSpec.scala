package ember.editor.docx

import org.scalatest.flatspec.AsyncFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.concurrent.Future

/** The writers of the container: ZIP and package, each read back by the readers, on the JVM and on
  * Scala.js.
  */
final class PackageWriterSpec extends AsyncFlatSpec with Matchers:

  implicit override def executionContext: scala.concurrent.ExecutionContext =
    TestPlatform.executionContext

  private def written(items: Seq[ZipItem]): Future[Array[Byte]] =
    ZipWriter.write(items).map(_.fold(error => fail(error.kind), identity))

  private def opened(bytes: Array[Byte]): ZipArchive =
    ZipArchive.open(bytes).fold(error => fail(error.kind), identity)

  private val text = "Ein Absatz mit ä, ö, ü und ß. " * 200

  behavior of "the ZIP writer"

  it should "write an archive the reader takes, stored and deflated" in {
    val items = Seq(
      ZipItem("[Content_Types].xml", Utf8.encode(text)),
      ZipItem("word/media/image1.png", Fixtures.picture, compress = false),
      ZipItem("word/leer.xml", Array.empty),
      ZipItem("word/größe.xml", Utf8.encode("<x/>"))
    )
    for
      bytes <- written(items)
      archive = opened(bytes)
      first  <- archive.read(archive.entries(0))
      second <- archive.read(archive.entries(1))
      third  <- archive.read(archive.entries(2))
      fourth <- archive.read(archive.entries(3))
    yield
      archive.entries.map(_.name) shouldBe Vector(
        "[Content_Types].xml",
        "word/media/image1.png",
        "word/leer.xml",
        "word/größe.xml"
      )
      archive.entries.map(_.method) shouldBe Vector(8, 0, 0, 0)
      archive.entries(0).compressedSize should be < (archive.entries(0).size / 10)
      first.map(Utf8.decode) shouldBe Right(Right(text))
      second.map(_.toVector) shouldBe Right(Fixtures.picture.toVector)
      third.map(_.length) shouldBe Right(0)
      fourth.map(Utf8.decode) shouldBe Right(Right("<x/>"))
  }

  it should "give the same bytes for the same items" in {
    val items = Seq(ZipItem("a.xml", Utf8.encode(text)), ZipItem("b.bin", Array[Byte](1, 2, 3)))
    for
      first  <- written(items)
      second <- written(items)
    yield first.toVector shouldBe second.toVector
  }

  behavior of "the package writer"

  private val main     = PartName.unsafe("/word/document.xml")
  private val styles   = PartName.unsafe("/word/styles.xml")
  private val image    = PartName.unsafe("/word/media/image1.png")
  private val core     = PartName.unsafe("/docProps/core.xml")
  private val custom   = PartName.unsafe("/customXml/item1.xml")
  private val document = Fixtures.document

  it should "write parts, content types and relationships the package reader takes" in {
    val parts = Vector(
      OutputPart(main, Wml.MainType, Utf8.encode(document)),
      OutputPart(styles, Wml.StylesType, Utf8.encode(Fixtures.styles)),
      OutputPart(image, "image/png", Fixtures.picture),
      OutputPart(
        core,
        Wml.CoreType,
        Utf8.encode("<cp:coreProperties xmlns:cp=\"" + Wml.CP + "\"/>")
      ),
      OutputPart(custom, "application/xml", Utf8.encode("<a/>"))
    )
    val relationships = Map(
      None -> Vector(
        Relationship("rId1", Wml.OfficeDocumentRel, Right(main)),
        Relationship("rId2", Wml.CoreRel, Right(core))
      ),
      Some(main) -> Vector(
        Relationship("rId1", Wml.StylesRel, Right(styles)),
        Relationship("rId2", Wml.ImageRel, Right(image)),
        Relationship("rId3", "urn:custom", Right(custom)),
        Relationship(
          "rId4",
          Wml.HyperlinkRel,
          Left("https://beispiel.invalid/a?b=1&c=2"),
          external = true
        )
      )
    )
    for
      bytes <- PackageWriter
        .write(parts, relationships)
        .map(_.fold(error => fail(error.kind), identity))
      pack   <- OpcPackage.open(bytes).run.map(_.fold(error => fail(error.kind), identity))
      found  <- pack.mainDocument.run
      ofMain <- pack.relationships(Some(main)).run
      text   <- TestText.paragraphs(bytes).run
      raw    <- pack.readText(PartName.unsafe("/word/_rels/document.xml.rels")).run
    yield
      found shouldBe Right(main)
      pack.parts.map(_.value) shouldBe Vector(
        "/_rels/.rels",
        "/word/document.xml",
        "/word/styles.xml",
        "/word/media/image1.png",
        "/docProps/core.xml",
        "/customXml/item1.xml",
        "/word/_rels/document.xml.rels"
      )
      pack.contentType(main) shouldBe Some(Wml.MainType)
      pack.contentType(image) shouldBe Some("image/png")
      pack.contentType(custom) shouldBe Some("application/xml")
      pack.contentType(core) shouldBe Some(Wml.CoreType)
      ofMain.map(_.map(relationship => relationship.id -> relationship.target)) shouldBe Right(
        Vector(
          "rId1" -> Right(styles),
          "rId2" -> Right(image),
          "rId3" -> Right(custom),
          "rId4" -> Left("https://beispiel.invalid/a?b=1&c=2")
        )
      )
      raw.map(_.contains("Target=\"../customXml/item1.xml\"")) shouldBe Right(true)
      raw.map(_.contains("Target=\"media/image1.png\"")) shouldBe Right(true)
      text.map(_.length) shouldBe Right(3)
  }

  it should "write a relationship's target relative to the part that names it" in {
    PartName.relative(None, main) shouldBe "word/document.xml"
    PartName.relative(Some(main), styles) shouldBe "styles.xml"
    PartName.relative(Some(main), image) shouldBe "media/image1.png"
    PartName.relative(Some(main), custom) shouldBe "../customXml/item1.xml"
    PartName.relative(
      Some(PartName.unsafe("/word/glossary/document.xml")),
      styles
    ) shouldBe "../styles.xml"
    Vector(styles, image, custom).map(part =>
      PartName.resolve(Some(main), PartName.relative(Some(main), part))
    ) shouldBe
      Vector(Right(styles), Right(image), Right(custom))
  }
