package ember.editor.standard.stories

import ember.editor.richtext.StandardMarks
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** The 2.x wire format, held byte for byte (docs/WORD-LEVEL-PLAN.md, 6.2).
  *
  * [[Fixtures2x]] is what 2.x wrote for the documents of [[FixtureDocuments]]. The 3.x code must
  * read each of them and write the very same text again, and must write the same text for the same
  * documents built afresh.
  */
final class Json2xFixtureSpec extends AnyFlatSpec with Matchers:

  Fixtures2x.documents.foreach { (name, text) =>
    s"The 2.x fixture `$name`" should "be read and written again byte for byte" in {
      val document = FixtureDocuments.decode(name, text)
      document.headId shouldBe None
      FixtureDocuments.encode(document) shouldBe text
    }
  }

  "The fixture documents, built afresh" should "be written as 2.x wrote them" in {
    val written =
      FixtureDocuments.all.map((name, document) => name -> FixtureDocuments.encode(document))
    written.map(_._1) shouldBe Fixtures2x.documents.map(_._1)
    written.zip(Fixtures2x.documents).foreach { case ((name, text), (_, fixture)) =>
      withClue(s"$name: ") { text shouldBe fixture }
    }
  }

  "The fixtures" should "use every standard node type and every standard mark" in {
    val all   = Fixtures2x.documents.map(_._2).mkString("\n")
    val named = """"(ember\.[a-z-]+\.[a-z-]+/\d+)"""".r.findAllMatchIn(all).map(_.group(1)).toSet

    FixtureDocuments.schema.types.map(_.typeId.value).filterNot(named.contains) shouldBe empty
    StandardMarks.all.map(_.markId.value).filterNot(named.contains) shouldBe empty
    all should include("\"formatVersion\":1")
    all should not include "\"head\""
    all should include("example.widget/3")
  }
