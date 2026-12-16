package ember.editor.decoration

/** A word of a text: `[start, end)` in UTF-16 units, and the word itself. */
final case class Word(start: Int, end: Int, text: String)

/** Which words a spell checker leaves alone, with Word's defaults.
  *
  * @param ignoreUppercase
  *   words in capitals, such as `NASA`
  * @param ignoreDigits
  *   words with a digit in them, such as `B2B`
  * @param ignoreAddresses
  *   the parts of web and mail addresses and of file names, such as `example` in `example.com`
  */
final case class SpellingOptions(
    ignoreUppercase: Boolean = true,
    ignoreDigits: Boolean = true,
    ignoreAddresses: Boolean = true
)

/** Cuts text into the words a spell checker looks at. */
object Words:

  /** The words of `text`: runs of letters, combining marks and digits, with an apostrophe inside a
    * word kept (`don't`, `l’homme`). A hyphen separates words; Hunspell checks the parts.
    */
  def in(text: String): Vector[Word] =
    val words = Vector.newBuilder[Word]
    var index = 0
    while index < text.length do
      val code = text.codePointAt(index)
      if isWordCharacter(code) then
        val start = index
        var end   = index + Character.charCount(code)
        var going = true
        while going && end < text.length do
          val next = text.codePointAt(end)
          if isWordCharacter(next) then end += Character.charCount(next)
          else if isApostrophe(next) && end + 1 < text.length &&
            Character.isLetter(text.codePointAt(end + 1))
          then end += 1
          else going = false
        words += Word(start, end, text.substring(start, end))
        index = end
      else index += Character.charCount(code)
    words.result()

  /** The words of `text` a spell checker should check under `options`. */
  def checked(text: String, options: SpellingOptions): Vector[Word] =
    in(text).filterNot { word =>
      (options.ignoreDigits && word.text.exists(_.isDigit)) ||
      (options.ignoreUppercase && word.text.length > 1 && isUppercase(word.text)) ||
      (options.ignoreAddresses && inAddress(text, word))
    }

  private def isWordCharacter(code: Int): Boolean =
    Character.isLetterOrDigit(code) || {
      val kind = Character.getType(code)
      kind == Character.NON_SPACING_MARK || kind == Character.COMBINING_SPACING_MARK ||
      kind == Character.ENCLOSING_MARK
    }

  private def isApostrophe(code: Int): Boolean = code == '\'' || code == 0x2019

  private def isUppercase(word: String): Boolean =
    word.exists(_.isLetter) && word.forall(char => !char.isLetter || char.isUpper)

  /** Whether a word is part of an address or a file name: it touches `@`, `/`, `\`, `_` or `:`, or
    * a dot with a letter or digit on its other side.
    */
  private def inAddress(text: String, word: Word): Boolean =
    def at(index: Int): Option[Char] = Option.when(index >= 0 && index < text.length)(text(index))
    def joins(char: Option[Char]): Boolean     = char.exists(c => "@/\\_:".contains(c))
    def dotted(dot: Int, beyond: Int): Boolean =
      at(dot).contains('.') && at(beyond).exists(_.isLetterOrDigit)
    joins(at(word.start - 1)) || joins(at(word.end)) || dotted(word.end, word.end + 1) ||
    dotted(word.start - 1, word.start - 2)
