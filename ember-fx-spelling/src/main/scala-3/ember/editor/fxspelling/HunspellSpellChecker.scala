package ember.editor.fxspelling

import ember.editor.decoration.SpellChecker

/** A [[SpellChecker]] over Hunspell dictionaries, one per language (docs/WORD-LEVEL-PLAN.md, 5.8).
  * JavaFX has no spell checker of its own; with this the editor underlines what a dictionary does
  * not know and offers its suggestions. In the browser it replaces the native checker where an
  * application wants the same dictionaries on both platforms.
  *
  * A run's language finds its dictionary by its BCP 47 tag, case and `_` ignored: the dictionary of
  * the whole tag (`de-AT`), else that of its primary language (`de`), else another of the same
  * primary language (`de-DE`). A language without a dictionary is not checked, so nothing in it is
  * marked.
  *
  * @param dictionaries
  *   the dictionaries by language tag, such as `en-US` or `de`
  * @param default
  *   the language of text whose language is not known
  */
final class HunspellSpellChecker(
    val dictionaries: Map[String, HunspellDictionary],
    val default: Option[String] = None
) extends SpellChecker:

  private val byTag = dictionaries.toVector
    .map((tag, dictionary) => HunspellSpellChecker.normal(tag) -> dictionary)
    .sortBy(_._1)

  /** The dictionary that checks `language`, if one does. */
  def dictionaryFor(language: Option[String]): Option[HunspellDictionary] =
    language.orElse(default).map(HunspellSpellChecker.normal).flatMap { tag =>
      val primary = tag.takeWhile(_ != '-')
      byTag
        .collectFirst { case (`tag`, dictionary) => dictionary }
        .orElse(byTag.collectFirst { case (`primary`, dictionary) => dictionary })
        .orElse(byTag.collectFirst {
          case (other, dictionary) if other.takeWhile(_ != '-') == primary => dictionary
        })
    }

  def check(word: String, language: Option[String]): Option[Boolean] =
    dictionaryFor(language).map(_.spell(word))

  def suggest(word: String, language: Option[String], limit: Int = 8): Vector[String] =
    dictionaryFor(language).toVector.flatMap(_.suggest(word)).distinct.take(limit)

object HunspellSpellChecker:

  /** A language tag in the form the dictionaries are found by: lower case, `-` between parts. */
  def normal(tag: String): String = tag.trim.replace('_', '-').toLowerCase(java.util.Locale.ROOT)
