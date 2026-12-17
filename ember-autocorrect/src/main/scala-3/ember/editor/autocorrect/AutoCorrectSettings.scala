package ember.editor.autocorrect

/** One entry of Replace text as you type: `from`, typed and ended, becomes `to`. */
final case class AutoCorrectEntry(from: String, to: String)

/** Word's AutoCorrect options (docs/WORD-LEVEL-PLAN.md, 5.13; WL10, D-WL238): what is corrected as
  * the user types. They hold for an application, as Word's do, not for a document.
  *
  * @param replace
  *   Replace text as you type, with `entries`
  * @param twoInitialCapitals
  *   Correct TWo INitial CApitals: a word of letters with two capitals and then at least two small
  *   letters
  * @param sentenceCapitals
  *   Capitalize the first letter of sentences: of a paragraph's first word, and of a word after a
  *   full stop, question or exclamation mark, unless the word before the stop is one of
  *   `exceptions`, a single letter or a number
  * @param cellCapitals
  *   Capitalize the first letter of table cells
  * @param exceptions
  *   the abbreviations after whose full stop no sentence begins
  * @param quotes
  *   "Straight quotes" with “smart quotes”, as the text's language writes them
  * @param dashes
  *   a hyphen between spaces, or two, with an en dash; two between words with an em dash
  * @param fractions
  *   1/2, 1/4 and 3/4 with their characters
  * @param ordinals
  *   ordinals (1st) with superscript, in English
  * @param lists
  *   automatic bulleted and numbered lists: `*`, `-` or `1.` and a space at a paragraph's start
  * @param links
  *   Internet and e-mail addresses with links
  * @param language
  *   the language where the text says none
  */
final case class AutoCorrectSettings(
    replace: Boolean = true,
    entries: Vector[AutoCorrectEntry] = AutoCorrectSettings.symbols,
    twoInitialCapitals: Boolean = true,
    sentenceCapitals: Boolean = true,
    cellCapitals: Boolean = true,
    exceptions: Vector[String] = AutoCorrectSettings.abbreviations,
    quotes: Boolean = true,
    dashes: Boolean = true,
    fractions: Boolean = true,
    ordinals: Boolean = true,
    lists: Boolean = true,
    links: Boolean = true,
    language: String = "en"
)

object AutoCorrectSettings:

  /** The symbols Word replaces in every language. */
  val symbols: Vector[AutoCorrectEntry] = Vector(
    AutoCorrectEntry("(c)", "©"),
    AutoCorrectEntry("(r)", "®"),
    AutoCorrectEntry("(tm)", "™"),
    AutoCorrectEntry("(e)", "€"),
    AutoCorrectEntry("...", "…"),
    AutoCorrectEntry("-->", "→"),
    AutoCorrectEntry("<--", "←"),
    AutoCorrectEntry("==>", "⇒"),
    AutoCorrectEntry("<==", "⇐"),
    AutoCorrectEntry("<=>", "⇔"),
    AutoCorrectEntry(":)", "☺"),
    AutoCorrectEntry(":-)", "☺"),
    AutoCorrectEntry(":(", "☹"),
    AutoCorrectEntry(":-(", "☹")
  )

  /** Abbreviations in German and English after which a sentence goes on. */
  val abbreviations: Vector[String] = Vector(
    // German
    "Abb.",
    "Abs.",
    "Anm.",
    "Bd.",
    "bzgl.",
    "bzw.",
    "ca.",
    "d.h.",
    "Dr.",
    "evtl.",
    "Fa.",
    "ff.",
    "Fr.",
    "geb.",
    "ggf.",
    "Hr.",
    "Hrsg.",
    "i.d.R.",
    "inkl.",
    "Jh.",
    "Kap.",
    "lt.",
    "max.",
    "min.",
    "Mio.",
    "Mrd.",
    "Nr.",
    "o.ä.",
    "Prof.",
    "s.o.",
    "s.u.",
    "sog.",
    "St.",
    "Str.",
    "Tel.",
    "u.a.",
    "u.ä.",
    "u.U.",
    "usw.",
    "v.a.",
    "vgl.",
    "z.B.",
    "z.T.",
    "zzgl.",
    // English
    "approx.",
    "cf.",
    "Co.",
    "Corp.",
    "Dept.",
    "e.g.",
    "etc.",
    "Fig.",
    "i.e.",
    "Inc.",
    "Jr.",
    "Ltd.",
    "Mr.",
    "Mrs.",
    "Ms.",
    "No.",
    "pp.",
    "Sr.",
    "vs.",
    "Jan.",
    "Feb.",
    "Mar.",
    "Apr.",
    "Aug.",
    "Sep.",
    "Sept.",
    "Oct.",
    "Nov.",
    "Dec."
  )

  /** Entries as the options dialog shows them: one a line, `from`, a space, `to`. */
  def render(entries: Vector[AutoCorrectEntry]): String =
    entries.map(entry => s"${entry.from} ${entry.to}").mkString("\n")

  /** Entries from lines as [[render]] writes them; a line without a space or with nothing after it
    * is left out, and a later line for the same `from` wins.
    */
  def parse(lines: String): Vector[AutoCorrectEntry] =
    val read = lines
      .split("\r?\n")
      .toVector
      .map(_.trim)
      .flatMap { line =>
        val space = line.indexWhere(_.isWhitespace)
        if space <= 0 then None
        else
          val to = line.substring(space).trim
          if to.isEmpty then None else Some(AutoCorrectEntry(line.substring(0, space), to))
      }
    read.zipWithIndex
      .filter((entry, index) => !read.drop(index + 1).exists(_.from == entry.from))
      .map(_._1)
