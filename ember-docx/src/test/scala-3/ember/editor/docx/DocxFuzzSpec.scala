package ember.editor.docx

import ember.editor.core.NodeIdGenerator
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
  private def attempt(bytes: Array[Byte]): Future[String] =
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
  private def all(cases: Vector[Array[Byte]]): Future[Vector[String]] =
    cases.foldLeft(Future.successful(Vector.empty[String])) { (done, bytes) =>
      done.flatMap(outcomes => attempt(bytes).map(outcomes :+ _))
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
