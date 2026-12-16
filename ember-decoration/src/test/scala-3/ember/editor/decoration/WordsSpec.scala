package ember.editor.decoration

import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** How text is cut into the words a spell checker sees. */
final class WordsSpec extends AnyFlatSpec with Matchers:

  private def words(text: String): Vector[String] = Words.in(text).map(_.text)

  "Words" should "be runs of letters" in {
    words("Hello, world! (again)") shouldBe Vector("Hello", "world", "again")
  }

  it should "keep an apostrophe inside a word" in {
    words("don't 'quoted' l’homme") shouldBe Vector("don't", "quoted", "l’homme")
  }

  it should "split at hyphens and keep combining marks" in {
    words("well-known café") shouldBe Vector("well", "known", "café")
  }

  it should "measure in UTF-16 units" in {
    val found = Words.in("𝐀bc d")
    found.map(word => word.start -> word.end) shouldBe Vector(0 -> 4, 5 -> 6)
  }

  it should "stop at an atom" in {
    words(s"ab${BlockText.ObjectReplacement}cd") shouldBe Vector("ab", "cd")
  }

  "Checked words" should "leave out capitals, digits and addresses" in {
    Words
      .checked("NASA B2B www.example.org a/b c:d e@f ok I", SpellingOptions())
      .map(_.text) shouldBe
      Vector("ok", "I")
  }
