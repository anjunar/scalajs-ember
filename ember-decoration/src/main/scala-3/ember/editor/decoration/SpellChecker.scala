package ember.editor.decoration

/** Checks words and suggests corrections (docs/WORD-LEVEL-PLAN.md, 5.8): the SPI a spell checker
  * implements. `ember-fx-spelling` implements it over Hunspell dictionaries for JavaFX, which has
  * no spell checker of its own; in the browser the native one works without it, and an application
  * that wants the same dictionary on both platforms plugs this in there as well.
  *
  * Synchronous: a Hunspell lookup takes microseconds, and [[SpellingDecorations]] spreads the
  * blocks of a long document over several frames.
  *
  * A language is a BCP 47 tag, such as `de-DE`; `None` is the checker's default language.
  */
trait SpellChecker:

  /** Whether `word` is spelt correctly in `language`; `None` if the checker has no dictionary for
    * it. A word in a language nobody knows is not marked.
    */
  def check(word: String, language: Option[String]): Option[Boolean]

  /** Corrections for a misspelt `word`, the likeliest first, at most `limit`. */
  def suggest(word: String, language: Option[String], limit: Int = 8): Vector[String]

object SpellChecker:

  /** A checker over word lists, for tests and small vocabularies: a word is correct if its list
    * holds it as it is, or in lower case. It suggests the listed words that differ by one edit, in
    * the case of the word: capitalised for a capitalised word, in capitals for one in capitals.
    *
    * @param words
    *   the words of each language; the entry under `None` serves the default
    */
  def ofWords(words: Map[Option[String], Set[String]]): SpellChecker = new SpellChecker:

    private def listOf(language: Option[String]): Option[Set[String]] =
      words.get(language).orElse(language.flatMap(tag => words.get(Some(tag.takeWhile(_ != '-')))))

    def check(word: String, language: Option[String]): Option[Boolean] =
      listOf(language).map(list => list.contains(word) || list.contains(word.toLowerCase))

    def suggest(word: String, language: Option[String], limit: Int): Vector[String] =
      listOf(language).toVector
        .flatMap { list =>
          list.toVector.filter(candidate => distance(candidate, word.toLowerCase) == 1).sorted
        }
        .map(caseOf(word))
        .distinct
        .take(limit)

  // A suggestion in the case of the word it corrects.
  private def caseOf(word: String)(suggestion: String): String =
    if word.length > 1 && word.forall(char => !char.isLetter || char.isUpper) then
      suggestion.toUpperCase
    else if word.headOption.exists(_.isUpper) then suggestion.capitalize
    else suggestion

  /** The Levenshtein distance of two words, capped at 2. */
  private def distance(left: String, right: String): Int =
    if math.abs(left.length - right.length) > 1 then 2
    else
      val previous = Array.tabulate(right.length + 1)(identity)
      val current  = new Array[Int](right.length + 1)
      left.indices.foreach { i =>
        current(0) = i + 1
        right.indices.foreach { j =>
          val cost = if left(i) == right(j) then 0 else 1
          current(j + 1) =
            math.min(math.min(current(j) + 1, previous(j + 1) + 1), previous(j) + cost)
        }
        Array.copy(current, 0, previous, 0, current.length)
      }
      math.min(previous(right.length), 2)
