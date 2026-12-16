package ember.editor.docx

import org.scalatest.flatspec.AsyncFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.concurrent.Future

/** The package layer and the smallest reader of a document over it, on a document made by hand and
  * on hostile ones.
  */
final class OpcPackageSpec extends AsyncFlatSpec with Matchers:

  implicit override def executionContext: scala.concurrent.ExecutionContext =
    TestPlatform.executionContext

  import Fixtures.*

  private def name(text: String): PartName =
    PartName.parse(text).fold(error => fail(s"refused: ${error.kind}"), identity)

  private def opened(bytes: Array[Byte]): Future[OpcPackage] =
    OpcPackage.open(bytes).run.map(_.fold(error => fail(s"refused: ${error.kind}"), identity))

  private def refusal[A](step: Step[A]): Future[DocxError] =
    step.run.map {
      case Left(error) => error
      case Right(_)    => fail("it was read")
    }

  behavior of "a part name"

  it should "be accepted when it follows the grammar" in {
    Vector(
      "/word/document.xml",
      "/_rels/.rels",
      "/word/media/image1.png",
      "/customXml/item%201.xml",
      "/a/b-c_d~e.f",
      "/[trash]x"
    )
      .map(PartName.parse(_).isRight) shouldBe Vector(true, true, true, true, true, false)
    name("/word/Document.XML").key shouldBe "/word/document.xml"
    name("/word/media/image1.PNG").extension shouldBe "png"
    name("/word/document.xml").directory shouldBe "/word/"
    name("/word/document.xml").fileName shouldBe "document.xml"
  }

  it should "be refused when it could be taken for a path" in {
    val hostile = Vector(
      "word/document.xml"     -> "does not start with a slash",
      "/"                     -> "ends with a slash",
      "/word/"                -> "ends with a slash",
      "/word//document.xml"   -> "an empty segment",
      "/../evil.xml"          -> "a dot segment",
      "/word/../../evil.xml"  -> "a dot segment",
      "/word/./document.xml"  -> "a dot segment",
      "/word/.../x.xml"       -> "a dot segment",
      "/word/document.xml."   -> "ends in a dot",
      "/word\\document.xml"   -> "a backslash",
      "/C:/Windows/win.ini"   -> "a drive or a scheme",
      "/word/%2e%2e/evil.xml" -> "an escaped separator",
      "/word/a%2Fb.xml"       -> "an escaped separator",
      "/word/a%5Cb.xml"       -> "an escaped separator",
      "/word/a%00b.xml"       -> "an escaped separator",
      "/[trash]/../evil.xml"  -> "a dot segment"
    )
    hostile.foreach { (text, why) =>
      PartName.parse(text) match
        case Left(DocxError.BadPartName(reason)) => withClue(text)(reason should include(why))
        case other                               => fail(s"$text: $other")
    }
    succeed
  }

  it should "be told apart from a name that merely is no part name" in {
    val odd = Vector(
      "/[trash]/0000.dat" -> "a character a part name may not have",
      "/word/a b.xml"     -> "a character a part name may not have",
      "/word/größe.xml"   -> "a character a part name may not have",
      "/word/a?b.xml"     -> "a character a part name may not have",
      "/word/a#b.xml"     -> "a character a part name may not have",
      "/word/a%zzb.xml"   -> "a broken percent escape"
    )
    odd.foreach { (text, why) =>
      PartName.parse(text) match
        case Left(DocxError.OddPartName(reason)) => withClue(text)(reason should include(why))
        case other                               => fail(s"$text: $other")
    }
    PartName.ofEntry("[trash]/0000.dat") shouldBe Right(None)
    PartName.ofEntry("word/document.xml").map(_.map(_.value)) shouldBe Right(
      Some("/word/document.xml")
    )
    PartName.ofEntry("../evil.xml") shouldBe a[Left[?, ?]]
  }

  behavior of "a relationship's target"

  it should "be resolved against the part that names it" in {
    val document = Some(name("/word/document.xml"))
    PartName.resolve(document, "styles.xml") shouldBe Right(name("/word/styles.xml"))
    PartName.resolve(document, "media/image1.png") shouldBe Right(name("/word/media/image1.png"))
    PartName.resolve(document, "../customXml/item1.xml") shouldBe Right(
      name("/customXml/item1.xml")
    )
    PartName.resolve(document, "./styles.xml#anchor") shouldBe Right(name("/word/styles.xml"))
    PartName.resolve(document, "/word/numbering.xml") shouldBe Right(name("/word/numbering.xml"))
    PartName.resolve(None, "word/document.xml") shouldBe Right(name("/word/document.xml"))
  }

  it should "be refused when it leaves the package" in {
    val document = Some(name("/word/document.xml"))
    val leaving  = Vector(
      "../../etc/passwd",
      "media/../../../windows/win.ini",
      "/../evil.xml",
      "..\\..\\evil.xml",
      "C:\\evil.xml",
      "C:/evil.xml",
      "file:///c:/evil.xml",
      "http://beispiel.invalid/evil.xml"
    )
    leaving.foreach { target =>
      PartName.resolve(document, target) match
        case Left(_: DocxError.BadPartName) => succeed
        case other                          => fail(s"$target: $other")
    }
    PartName.resolve(None, "../x.xml") shouldBe Left(
      DocxError.BadPartName("of a relationship that leaves the package")
    )
    // A target that names nothing, or something that is no part name, is not a danger: it dangles.
    Vector("#only-a-fragment", "", "media/image 1.png").foreach { target =>
      PartName.resolve(document, target) match
        case Left(_: DocxError.OddPartName) => succeed
        case other                          => fail(s"$target: $other")
    }
    succeed
  }

  behavior of "a document made by hand"

  it should "open as a package with parts, content types and relationships" in {
    for
      pack     <- opened(docx())
      main     <- pack.mainDocument.run
      package_ <- pack.relationships(None).run
      ofMain   <- pack.relationships(Some(name("/word/document.xml"))).run
    yield
      pack.parts.map(_.value) shouldBe Vector(
        "/_rels/.rels",
        "/word/document.xml",
        "/word/_rels/document.xml.rels",
        "/word/styles.xml",
        "/word/settings.xml",
        "/word/media/image1.png"
      )
      main shouldBe Right(name("/word/document.xml"))
      pack.contentType(name("/word/document.xml")) shouldBe
        Some("application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml")
      pack.contentType(name("/word/media/image1.png")) shouldBe Some("image/png")
      pack.contentType(name("/WORD/STYLES.XML")) shouldBe Some(Wml.StylesType)
      package_.map(_.map(_.target)) shouldBe Right(Vector(Right(name("/word/document.xml"))))
      val relationships = ofMain.fold(error => fail(error.kind), identity)
      relationships.map(_.id) shouldBe Vector("rId1", "rId2", "rId3", "rId4")
      relationships(0).target shouldBe Right(name("/word/styles.xml"))
      relationships(2).target shouldBe Right(name("/word/media/image1.png"))
      // An external target is kept as text. Nothing follows it.
      relationships(3).target shouldBe Left("https://beispiel.invalid/geheimer-pfad?kunde=4711")
      relationships.map(_.external) shouldBe Vector(false, false, false, true)
  }

  it should "pass over items that are no parts, as Word's own trash items" in {
    val dangling = documentRelationships.replace("Target=\"media/image1.png\"", "Target=\"\"")
    val bytes    = docx(
      replace =
        Map("word/_rels/document.xml.rels" -> deflated("word/_rels/document.xml.rels", dangling)),
      add =
        Seq(stored("[trash]/0000.dat", "left behind"), stored("word/media/image 1.png", picture))
    )
    for
      pack   <- opened(bytes)
      ofMain <- pack.relationships(Some(name("/word/document.xml"))).run
      text   <- TestText.paragraphs(bytes).run
    yield
      pack.passedOver shouldBe 2
      pack.parts.map(_.value) should not contain "/[trash]/0000.dat"
      pack.parts.length shouldBe 6
      val relationships = ofMain.fold(error => fail(error.kind), identity)
      relationships(2).target shouldBe Left("")
      relationships(2).external shouldBe false
      text.map(_.length) shouldBe Right(3)
  }

  it should "give its paragraphs as text" in {
    TestText.paragraphs(docx()).run.map { result =>
      result shouldBe Right(
        Vector(
          "Sehr geehrte Frau Mustermann, Größe & Maß\tEnde",
          "1InhaltVerweis",
          "eingefügt\nZeile zwei"
        )
      )
    }
  }

  it should "give the bytes of a part that is not XML" in {
    opened(docx())
      .flatMap(_.read(name("/word/media/image1.png")).run)
      .map(_.map(_.toVector) shouldBe Right(picture.toVector))
  }

  behavior of "a hostile package"

  it should "be refused for an entry whose name is a path" in {
    val names = Vector(
      "../evil.xml",
      "word/../../evil.xml",
      "word\\evil.xml",
      "/absolute.xml",
      "C:/evil.xml",
      "word/%2e%2e/evil.xml",
      "word/evil.xml."
    )
    Future
      .traverse(names) { entry =>
        refusal(OpcPackage.open(docx(add = Seq(stored(entry, "<x/>"))))).map(entry -> _)
      }
      .map { results =>
        results.foreach { (entry, error) =>
          withClue(entry)(error shouldBe a[DocxError.BadPartName])
        }
        succeed
      }
  }

  it should "be refused for a relationship that points out of it" in {
    val climbing =
      documentRelationships.replace("Target=\"styles.xml\"", "Target=\"../../../windows/win.ini\"")
    val bytes = docx(replace =
      Map("word/_rels/document.xml.rels" -> deflated("word/_rels/document.xml.rels", climbing))
    )
    opened(bytes)
      .flatMap(pack => refusal(pack.relationships(Some(name("/word/document.xml")))))
      .map {
        _ shouldBe DocxError.BadPartName("of a relationship that leaves the package")
      }
  }

  it should "be refused for a document type declaration, wherever it stands" in {
    val doctype = "<!DOCTYPE x [<!ENTITY ext SYSTEM \"file:///c:/windows/win.ini\">]>"
    val inMain  = document.replace("<w:document", doctype + "<w:document").replace("Ende", "&ext;")
    val inTypes = contentTypes.replace("<Types", doctype + "<Types")
    val inRels  = packageRelationships.replace("<Relationships", doctype + "<Relationships")
    for
      main <- refusal(
        TestText.paragraphs(
          docx(replace = Map("word/document.xml" -> deflated("word/document.xml", inMain)))
        )
      )
      types <- refusal(
        OpcPackage.open(
          docx(replace = Map("[Content_Types].xml" -> deflated("[Content_Types].xml", inTypes)))
        )
      )
      rels <- refusal(
        TestText.paragraphs(docx(replace = Map("_rels/.rels" -> deflated("_rels/.rels", inRels))))
      )
    yield
      main shouldBe a[DocxError.Xml]
      main.asInstanceOf[DocxError.Xml].problem shouldBe XmlProblem.Doctype
      types.asInstanceOf[DocxError.Xml].problem shouldBe XmlProblem.Doctype
      rels.asInstanceOf[DocxError.Xml].problem shouldBe XmlProblem.Doctype
  }

  it should "be refused for an external entity without a declaration" in {
    val referring = document.replace("Ende", "&ext;")
    refusal(
      TestText.paragraphs(
        docx(replace = Map("word/document.xml" -> deflated("word/document.xml", referring)))
      )
    ).map {
      case DocxError.Xml(problem, _) => problem shouldBe XmlProblem.UndefinedEntity
      case other                     => fail(other.kind)
    }
  }

  it should "be refused for a main part that is a decompression bomb" in {
    // 5.2 MB of zeros as the main part: honest about its size, and lying about it.
    val honest = zeros("word/document.xml", 20000)
    val liar   = honest.copy(size = 2000, crc = Crc32.of(new Array[Byte](2000)))
    for
      first  <- refusal(OpcPackage.open(docx(replace = Map("word/document.xml" -> honest))))
      second <- refusal(TestText.paragraphs(docx(replace = Map("word/document.xml" -> liar))))
    yield
      first shouldBe DocxError.RatioTooHigh(100)
      second shouldBe DocxError.SizeMismatch
  }

  it should "be refused when what a package must have is missing" in {
    val noTypes = zip(docxItems().filterNot(_.name == "[Content_Types].xml"))
    val noRels  = zip(docxItems().filterNot(_.name == "_rels/.rels"))
    val noMain  = zip(docxItems().filterNot(_.name == "word/document.xml"))
    val foreign = packageRelationships.replace(
      "word/document.xml\"",
      "https://beispiel.invalid/x\" TargetMode=\"External\""
    )
    // What an OpenDocument text is: a ZIP whose first item names its type.
    val other = zip(
      Seq(
        stored("mimetype", "application/vnd.oasis.opendocument.text"),
        stored("content.xml", "<a/>")
      )
    )
    for
      odf      <- refusal(OpcPackage.open(other))
      types    <- refusal(OpcPackage.open(noTypes))
      rels     <- refusal(TestText.paragraphs(noRels))
      main     <- refusal(TestText.paragraphs(noMain))
      external <- refusal(
        TestText.paragraphs(docx(replace = Map("_rels/.rels" -> deflated("_rels/.rels", foreign))))
      )
    yield
      odf shouldBe DocxError.OpenDocument
      types shouldBe DocxError.MissingPart("[Content_Types].xml")
      rels shouldBe DocxError.MissingPart("officeDocument relationship")
      main shouldBe DocxError.MissingPart("main document part")
      external shouldBe DocxError.BadPackage("the main document is an external target")
  }

  it should "be refused for a part that is not UTF-8" in {
    val latin = document.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1)
    val utf16 = Array[Byte](0xff.toByte, 0xfe.toByte) ++ document.getBytes(
      java.nio.charset.StandardCharsets.UTF_16LE
    )
    def with_(content: Array[Byte]) =
      docx(replace = Map("word/document.xml" -> deflated("word/document.xml", content)))
    for
      first  <- refusal(TestText.paragraphs(with_(latin)))
      second <- refusal(TestText.paragraphs(with_(utf16)))
    yield
      first shouldBe DocxError.NotUtf8
      second shouldBe DocxError.Xml(XmlProblem.UnsupportedEncoding, 0)
  }
