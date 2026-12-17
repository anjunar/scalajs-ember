package ember.editor.autocorrect

/** What a trigger corrects, as ranges of the text before it: the trigger itself stands at the
  * text's length.
  */
enum AutoCorrection:

  /** `[start, end)` becomes `text`. */
  case Replace(start: Int, end: Int, text: String)

  /** `[start, end)` is set as superscript: an ordinal's suffix. */
  case Raise(start: Int, end: Int)

  /** `[start, end)` becomes a link to `url`. */
  case Link(start: Int, end: Int, url: String)

  /** `[0, end)`, a list marker and the space after it, goes, and the paragraph becomes an item of a
    * bulleted list, or a numbered one.
    */
  case List(bullets: Boolean, end: Int)

  /** Where the corrected range begins. */
  def from: Int = this match
    case Replace(start, _, _) => start
    case Raise(start, _)      => start
    case Link(start, _, _)    => start
    case List(_, _)           => 0

  /** Where the corrected range ends. */
  def until: Int = this match
    case Replace(_, end, _) => end
    case Raise(_, end)      => end
    case Link(_, end, _)    => end
    case List(_, end)       => end

/** Where the text stands that a trigger ends.
  *
  * @param language
  *   the language of the text at the trigger, as a BCP 47 tag
  * @param cell
  *   whether the paragraph is a table cell's first
  * @param listable
  *   whether the paragraph may become a list item: a paragraph outside a list
  * @param linked
  *   whether the character at an index is in a link already
  */
final case class TriggerContext(
    language: String,
    cell: Boolean = false,
    listable: Boolean = true,
    linked: Int => Boolean = _ => false
)

/** The rules of autocorrect on text alone (docs/WORD-LEVEL-PLAN.md, 5.13; WL10, D-WL238): what a
  * trigger the user types corrects in the text of the paragraph before it.
  */
object AutoCorrectText:

  /** The trigger of the end of a paragraph, which is in no text. */
  val Paragraph: Char = '\n'

  /** What an object such as a line break stands for in a paragraph's text. */
  val Object: Char = '￼'

  private val Punctuation = ".,;:!?)]}\"'»›"
  private val Openers     = "([{\"'„“‚‘«‹"
  private val Closers     = ")]}\"'”“’‘»›"
  private val OpenAfter   = "([{<-–—/„“‚‘«‹\"'"
  private val Fractions   = Map("1/2" -> "½", "1/4" -> "¼", "3/4" -> "¾")
  private val Schemes     = Vector("http://", "https://", "ftp://", "mailto:")
  private val Email       = "[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+".r
  private val Ordinal     = "(\\d+)(st|nd|rd|th)".r

  /** Whether typing `c` can correct something: white space, the end of a paragraph or an object,
    * punctuation, a quote.
    */
  def isTrigger(c: Char): Boolean =
    c == Paragraph || c == Object || c == ' ' || Character.isWhitespace(c) ||
      Punctuation.indexOf(c) >= 0

  private def space(c: Char): Boolean =
    c == Paragraph || c == Object || c == ' ' || Character.isWhitespace(c)

  /** What typing `trigger` after `line`, the paragraph's text before it, corrects, in the order of
    * the text.
    */
  def corrections(
      line: String,
      trigger: Char,
      context: TriggerContext,
      settings: AutoCorrectSettings
  ): Vector[AutoCorrection] =
    val at = line.length
    if settings.lists && context.listable && (trigger == ' ' || trigger == '\t') &&
      Set("*", "-", "•", "1.", "1)").contains(line)
    then Vector(AutoCorrection.List(Set("*", "-", "•").contains(line), at + 1))
    else
      val quote   = if settings.quotes then smartQuote(line, trigger, context.language) else None
      val opening = (trigger == '"' || trigger == '\'') && opens(line)
      val inWord  = trigger == '\'' && line.lastOption.exists(_.isLetterOrDigit)
      val words   =
        if opening || inWord then Vector.empty else wordEnd(line, trigger, context, settings)
      val own = quote
        .filterNot(_ => words.exists(_.until > at))
        .map(text => AutoCorrection.Replace(at, at + 1, text))
      (words ++ own).sortBy(_.from)

  // Whether a quote typed after `line` opens: at the start, after white space, a bracket, a dash
  // or another quote.
  private def opens(line: String): Boolean =
    line.lastOption.forall(c => space(c) || OpenAfter.indexOf(c) >= 0)

  /** The quote a straight one typed after `line` becomes: German „…“ and ‚…‘, otherwise English “…”
    * and ‘…’; after a letter or digit a single one is an apostrophe, ’, unless a German ‚ is open.
    */
  def smartQuote(line: String, trigger: Char, language: String): Option[String] =
    val german = language.toLowerCase.startsWith("de")
    val open   = opens(line)
    val quote  = trigger match
      case '"' =>
        Some(if open then (if german then "„" else "“") else (if german then "“" else "”"))
      case '\'' =>
        Some(
          if open then (if german then "‚" else "‘")
          else if german && line.lastIndexOf('‚') > line.lastIndexOf('‘') then "‘"
          else "’"
        )
      case _ => None
    quote.filterNot(_ == trigger.toString)

  // The corrections of the word the trigger ends.
  private def wordEnd(
      line: String,
      trigger: Char,
      context: TriggerContext,
      settings: AutoCorrectSettings
  ): Vector[AutoCorrection] =
    val start     = line.lastIndexWhere(space) + 1
    val token     = line.substring(start)
    val core      = token.dropWhile(Openers.indexOf(_) >= 0)
    val coreStart = start + token.length - core.length
    val replaced  =
      if settings.replace then replacement(line, trigger, settings.entries) else None
    if token.isEmpty then Vector.empty
    else
      replaced match
        case Some((from, to, text)) =>
          val capital = from == coreStart && text.headOption.exists(_.isLower) &&
            sentenceStart(line, start, settings, context)
          Vector(AutoCorrection.Replace(from, to, if capital then capitalized(text) else text))
        case None =>
          val link =
            if settings.links && space(trigger) then linkOf(core, coreStart, context) else None
          link match
            case Some(found) => Vector(found)
            case None        =>
              capitals(line, start, core, coreStart, context, settings) ++
                (if settings.ordinals && context.language.toLowerCase.startsWith("en") then
                   ordinal(core, coreStart)
                 else Vector.empty) ++
                (if settings.fractions then
                   Fractions
                     .get(core)
                     .map(AutoCorrection.Replace(coreStart, coreStart + 3, _))
                     .toVector
                 else Vector.empty) ++
                (if settings.dashes then dashes(line, start, core, coreStart) else Vector.empty)

  /** The longest entry the text ends with: one ending with the trigger against the text with it,
    * else one against the text before it. An entry with a letter or a digit must not follow one; a
    * capital first letter, or all capitals, carries over to the replacement.
    */
  private def replacement(
      line: String,
      trigger: Char,
      entries: Vector[AutoCorrectEntry]
  ): Option[(Int, Int, String)] =
    val withTrigger =
      if space(trigger) then None
      else longest(line + trigger, entries.filter(_.from.lastOption.contains(trigger)))
    withTrigger
      .map((from, text) => (from, line.length + 1, text))
      .orElse(longest(line, entries).map((from, text) => (from, line.length, text)))

  private def longest(text: String, entries: Vector[AutoCorrectEntry]): Option[(Int, String)] =
    entries
      .filter(_.from.nonEmpty)
      .sortBy(-_.from.length)
      .iterator
      .flatMap(entry => entryAt(text, entry))
      .nextOption()

  private def entryAt(text: String, entry: AutoCorrectEntry): Option[(Int, String)] =
    val from = entry.from
    if text.length < from.length then None
    else
      val start = text.length - from.length
      val found = text.substring(start)
      val to    =
        if found == from then Some(entry.to)
        else if from.exists(_.isLetter) && found == capitalized(from) && from != capitalized(from)
        then Some(capitalized(entry.to))
        else if from.count(_.isLetter) > 1 && found == from.toUpperCase && from != from.toUpperCase
        then Some(entry.to.toUpperCase)
        else None
      val bounded = !from.exists(_.isLetterOrDigit) || start == 0 ||
        !text(start - 1).isLetterOrDigit
      to.filter(_ => bounded).map(start -> _)

  private def capitalized(text: String): String =
    if text.isEmpty then text
    else s"${Character.toTitleCase(text.head)}${text.tail}"

  // Two initial capitals and the first letter of a sentence or a cell.
  private def capitals(
      line: String,
      start: Int,
      core: String,
      coreStart: Int,
      context: TriggerContext,
      settings: AutoCorrectSettings
  ): Vector[AutoCorrection] =
    if core.isEmpty || !core.forall(_.isLetter) then Vector.empty
    else if core.length >= 4 && core(0).isUpper && core(1).isUpper &&
      core.drop(2).forall(_.isLower) && settings.twoInitialCapitals &&
      !settings.exceptions.exists(_.equalsIgnoreCase(core))
    then Vector(AutoCorrection.Replace(coreStart + 1, coreStart + 2, core(1).toLower.toString))
    else if core(0).isLower && !core
        .exists(_.isUpper) && sentenceStart(line, start, settings, context)
    then
      Vector(
        AutoCorrection.Replace(coreStart, coreStart + 1, Character.toTitleCase(core(0)).toString)
      )
    else Vector.empty

  /** Whether the word at `start` begins a sentence that the settings capitalize: the paragraph's
    * first word (a cell's first paragraph by `cellCapitals`), or a word after a full stop, a
    * question or an exclamation mark, past closing quotes and brackets; not after an ellipsis, one
    * of the exceptions, a single letter or a number.
    */
  private def sentenceStart(
      line: String,
      start: Int,
      settings: AutoCorrectSettings,
      context: TriggerContext
  ): Boolean =
    var i = start - 1
    while i >= 0 && space(line(i)) && line(i) != Object do i -= 1
    if i < 0 then if context.cell then settings.cellCapitals else settings.sentenceCapitals
    else if !settings.sentenceCapitals then false
    else
      while i >= 0 && Closers.indexOf(line(i)) >= 0 do i -= 1
      if i < 0 then false
      else
        line(i) match
          case '!' | '?' => true
          case '.'       =>
            val wordStart = line.lastIndexWhere(space, i) + 1
            val word      = line.substring(wordStart, i + 1).dropWhile(Openers.indexOf(_) >= 0)
            val bare      = word.dropRight(1)
            !(word.endsWith("..") || bare.isEmpty || bare.length == 1 && bare(0).isLetter ||
              bare.forall(_.isDigit) || settings.exceptions.exists(_.equalsIgnoreCase(word)))
          case _ => false

  private def ordinal(core: String, coreStart: Int): Vector[AutoCorrection] =
    core match
      case Ordinal(number, suffix) =>
        val value  = BigInt(number)
        val wanted =
          if (value % 100) >= 11 && (value % 100) <= 13 then "th"
          else
            (value % 10).toInt match
              case 1 => "st"
              case 2 => "nd"
              case 3 => "rd"
              case _ => "th"
        if suffix == wanted then
          Vector(AutoCorrection.Raise(coreStart + number.length, coreStart + core.length))
        else Vector.empty
      case _ => Vector.empty

  // "a--b" with an em dash; "a - b" and "a -- b" with an en dash, as the word after them ends.
  private def dashes(
      line: String,
      start: Int,
      core: String,
      coreStart: Int
  ): Vector[AutoCorrection] =
    val em =
      val at = core.indexOf("--")
      if at > 0 && at + 2 < core.length && core(at - 1).isLetterOrDigit &&
        core(at + 2).isLetterOrDigit && core.indexOf("--", at + 2) < 0
      then Vector(AutoCorrection.Replace(coreStart + at, coreStart + at + 2, "—"))
      else Vector.empty
    val before = line.substring(0, start)
    val en     =
      if !core.exists(_.isLetterOrDigit) then Vector.empty
      else if before.endsWith(" -- ") && before.length >= 5 && !space(before(before.length - 5))
      then Vector(AutoCorrection.Replace(start - 3, start - 1, "–"))
      else if before.endsWith(" - ") && before.length >= 4 && !space(before(before.length - 4))
      then Vector(AutoCorrection.Replace(start - 2, start - 1, "–"))
      else Vector.empty
    en ++ em

  // An Internet or e-mail address, without the punctuation after it, not in a link yet.
  private def linkOf(
      core: String,
      coreStart: Int,
      context: TriggerContext
  ): Option[AutoCorrection] =
    val address =
      core.reverse.dropWhile(c => ".,;:!?".indexOf(c) >= 0 || Closers.indexOf(c) >= 0).reverse
    val lower = address.toLowerCase
    val url   =
      if Schemes.exists(scheme => lower.startsWith(scheme) && lower.length > scheme.length) then
        Some(address)
      else if lower.startsWith("www.") && lower.indexOf('.', 4) > 4 then Some(s"http://$address")
      else if Email.matches(address) then Some(s"mailto:$address")
      else None
    url
      .filterNot(_ => (coreStart until coreStart + address.length).exists(context.linked))
      .map(AutoCorrection.Link(coreStart, coreStart + address.length, _))
