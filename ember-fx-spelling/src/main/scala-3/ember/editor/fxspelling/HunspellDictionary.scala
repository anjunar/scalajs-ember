package ember.editor.fxspelling

import org.apache.lucene.analysis.hunspell.{Dictionary, Hunspell, SortingStrategy, TimeoutPolicy}

import java.io.InputStream
import java.nio.file.{Files, Path}
import scala.jdk.CollectionConverters.*
import scala.util.Using
import scala.util.control.NonFatal

/** Why a dictionary could not be read. */
final case class DictionaryProblem(message: String)

/** A Hunspell dictionary (docs/WORD-LEVEL-PLAN.md, 5.8): an affix file (`.aff`) and one or more
  * word lists (`.dic`), read once into memory by Apache Lucene's pure-Java Hunspell. The
  * dictionaries are the application's (Q-WL7): Ember ships none.
  *
  * A lookup takes microseconds. A suggestion may take longer on a large dictionary; it stops after
  * `suggestionMillis` with what it has found by then, so that a menu opens without waiting.
  */
final class HunspellDictionary private (dictionary: Dictionary, val suggestionMillis: Long):

  private val hunspell = new Hunspell(dictionary, TimeoutPolicy.RETURN_PARTIAL_RESULT, () => ())

  /** Whether `word` is spelt correctly. Capitalisation follows Hunspell: a word of the list may
    * start with a capital or be written in capitals, a noun listed with a capital may not lose it.
    */
  def spell(word: String): Boolean = synchronized(hunspell.spell(word))

  /** Corrections for `word`, the likeliest first, in the case of the word. */
  def suggest(word: String): Vector[String] =
    synchronized(hunspell.suggest(word, suggestionMillis).asScala.toVector)

object HunspellDictionary:

  /** How long a suggestion may take, in milliseconds, as Lucene's own default. */
  val DefaultSuggestionMillis: Long = 250

  /** Reads a dictionary from streams; the caller closes them. */
  def read(
      affix: InputStream,
      words: Seq[InputStream],
      suggestionMillis: Long = DefaultSuggestionMillis
  ): Either[DictionaryProblem, HunspellDictionary] =
    if words.isEmpty then Left(DictionaryProblem("a dictionary needs at least one word list"))
    else
      try
        Right(
          new HunspellDictionary(
            new Dictionary(affix, words.asJava, false, SortingStrategy.inMemory()),
            suggestionMillis
          )
        )
      catch case NonFatal(error) => Left(problem(error))

  /** Reads a dictionary from files, such as `de_DE.aff` and `de_DE.dic`. */
  def load(
      affix: Path,
      words: Seq[Path],
      suggestionMillis: Long = DefaultSuggestionMillis
  ): Either[DictionaryProblem, HunspellDictionary] =
    Using
      .Manager { use =>
        val opened = words.map(path => use(Files.newInputStream(path)))
        read(use(Files.newInputStream(affix)), opened, suggestionMillis)
      }
      .fold(error => Left(problem(error)), identity)

  private def problem(error: Throwable): DictionaryProblem =
    DictionaryProblem(
      Option(error.getMessage).filter(_.nonEmpty).getOrElse(error.getClass.getSimpleName)
    )
