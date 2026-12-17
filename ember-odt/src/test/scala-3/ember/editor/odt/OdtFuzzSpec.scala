package ember.editor.odt

import ember.editor.core.*
import ember.editor.docx.*
import org.scalatest.flatspec.AsyncFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.concurrent.Future
import scala.util.Random

/** The ODT import of damaged files (docs/WORD-LEVEL-PLAN.md, 5.13; WL10): the XML of an export,
  * cut, doubled and changed at random, is read into a document or refused, never with an exception.
  */
final class OdtFuzzSpec extends AsyncFlatSpec with Matchers:

  implicit override def executionContext: scala.concurrent.ExecutionContext =
    TestPlatform.executionContext

  import OdtTesting.*

  private val Rounds = 400

  private val values = Vector(
    "",
    "-1",
    "0",
    "999999",
    "x",
    "100%",
    "-3cm",
    "1e9in",
    "true",
    "#zzzzzz",
    "Standard",
    "L1"
  )

  /** The text with one stretch cut out, doubled, or one attribute value replaced. */
  private def mutate(text: String, random: Random): String =
    val at  = random.nextInt(math.max(1, text.length))
    val end = math.min(text.length, at + 1 + random.nextInt(200))
    random.nextInt(3) match
      case 0 => text.substring(0, at) + text.substring(end)
      case 1 => text.substring(0, end) + text.substring(at, end) + text.substring(end)
      case _ =>
        val quote = text.indexOf('"', at)
        val close = if quote < 0 then -1 else text.indexOf('"', quote + 1)
        if close < 0 then text
        else
          text.substring(0, quote + 1) + values(random.nextInt(values.length)) + text.substring(
            close
          )

  private def outcome(bytes: Array[Byte]): Future[String] =
    OdtImport
      .read(bytes, schema, DocxMediaStore.inMemory(), NodeIdGenerator.sequential("f"))
      .map {
        case Right(_) => "read"
        case Left(_)  => "refused"
      }
      .recover { case thrown => s"threw ${thrown.getClass.getName}: ${thrown.getMessage}" }

  "the ODT import" should "read or refuse every damaged file, never throw" in {
    val media = DocxMediaStore.inMemory()
    for
      picture <- media.store(png, "image/png", "Pictures/1.png").map(_.toOption.get)
      written <- write(sample(picture), media)
      content <- part(written.bytes, "content.xml")
      styles  <- part(written.bytes, "styles.xml")
      results <- Future.traverse((1 to Rounds).toVector) { round =>
        val random  = new Random(round.toLong)
        val damaged =
          Vector.fill(1 + random.nextInt(3))(()).foldLeft((content, styles)) { (texts, _) =>
            if random.nextBoolean() then (mutate(texts._1, random), texts._2)
            else (texts._1, mutate(texts._2, random))
          }
        pack(
          "mimetype"    -> Odf.TextType,
          "content.xml" -> damaged._1,
          "styles.xml"  -> damaged._2
        ).flatMap(outcome)
      }
    yield
      results.filter(_.startsWith("threw")).distinct shouldBe empty
      results.count(_ == "read") should be > 0
      results.count(_ == "refused") should be > 0
  }
