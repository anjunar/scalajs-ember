package ember.editor.fxspelling

import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files

/** Hunspell dictionaries behind the spelling SPI, read by Lucene: two small dictionaries written
  * for these tests, an English one with a plural rule and a German one with capitalised nouns.
  */
final class HunspellSpellCheckerSpec extends AnyFlatSpec with Matchers:

  private def stream(name: String) =
    getClass.getResourceAsStream(s"/ember/editor/fxspelling/$name")

  private def dictionary(language: String): HunspellDictionary =
    val affix = stream(s"$language.aff")
    val words = stream(s"$language.dic")
    try HunspellDictionary.read(affix, Seq(words)).fold(problem => fail(problem.message), identity)
    finally
      affix.close()
      words.close()

  private lazy val english = dictionary("en")
  private lazy val german  = dictionary("de")
  private lazy val checker =
    new HunspellSpellChecker(Map("en-US" -> english, "de" -> german), default = Some("en-US"))

  "A word of the dictionary" should "be correct with its affixes, and one that is not, wrong" in {
    checker.check("house", Some("en-US")) shouldBe Some(true)
    checker.check("houses", Some("en-US")) shouldBe Some(true)
    checker.check("housse", Some("en-US")) shouldBe Some(false)
    checker.check("schöne", Some("de")) shouldBe Some(true)
    checker.check("schöner", Some("de")) shouldBe Some(false)
  }

  "Capitals" should "follow Hunspell: a word may begin a sentence, a noun keeps its capital" in {
    checker.check("House", Some("en-US")) shouldBe Some(true)
    checker.check("Haus", Some("de")) shouldBe Some(true)
    checker.check("haus", Some("de")) shouldBe Some(false)
  }

  "Suggestions" should "come from the dictionary, in the case of the word" in {
    checker.suggest("housse", Some("en-US")) should contain("house")
    val capitalised = checker.suggest("Housse", Some("en-US"))
    capitalised should contain("House")
    all(capitalised.map(_.head.isUpper)) shouldBe true
    checker.suggest("Hauss", Some("de")).headOption shouldBe Some("Haus")
    checker.suggest("housse", Some("en-US"), limit = 1).size shouldBe 1
  }

  "A language" should "find its dictionary by its tag, its primary language or a neighbour" in {
    checker.dictionaryFor(Some("en-US")) shouldBe Some(english)
    checker.dictionaryFor(Some("EN_us")) shouldBe Some(english)
    checker.dictionaryFor(Some("de-AT")) shouldBe Some(german)
    checker.dictionaryFor(Some("en-GB")) shouldBe Some(english)
    checker.dictionaryFor(None) shouldBe Some(english)
  }

  it should "check nothing where no dictionary is" in {
    checker.check("maison", Some("fr")) shouldBe None
    checker.suggest("maisonn", Some("fr")) shouldBe empty
    new HunspellSpellChecker(Map("de" -> german)).check("house", None) shouldBe None
  }

  "A dictionary on disk" should "be read from its files" in {
    val folder = Files.createTempDirectory("ember-hunspell")
    try
      val affix = folder.resolve("en.aff")
      val words = folder.resolve("en.dic")
      Files.copy(stream("en.aff"), affix)
      Files.copy(stream("en.dic"), words)
      val read =
        HunspellDictionary.load(affix, Seq(words)).fold(problem => fail(problem.message), identity)
      read.spell("gardens") shouldBe true
      read.spell("gardn") shouldBe false
    finally
      Files.list(folder).forEach(Files.delete(_))
      Files.delete(folder)
  }

  "A broken dictionary" should "be a problem, not an exception" in {
    def bytes(text: String) = new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8))
    HunspellDictionary
      .read(bytes("SET UTF-8\nSFX S Y x\n"), Seq(bytes("1\nhouse/S\n")))
      .isLeft shouldBe true
    HunspellDictionary.read(bytes("SET UTF-8\n"), Seq.empty).isLeft shouldBe true
    val missing = Files.createTempDirectory("ember-hunspell").resolve("none.aff")
    HunspellDictionary.load(missing, Seq(missing)).isLeft shouldBe true
  }
