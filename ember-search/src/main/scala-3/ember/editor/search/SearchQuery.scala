package ember.editor.search

import java.util.regex.{Pattern, PatternSyntaxException}

/** What to look for (docs/WORD-LEVEL-PLAN.md, 5.8): text, or a regular expression, with Word's
  * options.
  *
  * @param matchCase
  *   upper and lower case count; off, `Ember` finds `ember`
  * @param wholeWord
  *   only a match with no letter or digit right before or after it
  * @param regex
  *   `text` is a regular expression (Java's syntax, the subset Scala.js shares); its groups go into
  *   a replacement as `$1` to `$9`
  */
final case class SearchQuery(
    text: String,
    matchCase: Boolean = false,
    wholeWord: Boolean = false,
    regex: Boolean = false
):

  /** The pattern, or why the regular expression is not one. An empty query has none. */
  def pattern: Either[SearchProblem, Pattern] =
    if text.isEmpty then Left(SearchProblem.Empty)
    else
      val flags = if matchCase then 0 else Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
      try Right(Pattern.compile(if regex then text else Pattern.quote(text), flags))
      catch
        case error: PatternSyntaxException =>
          Left(SearchProblem.InvalidPattern(error.getDescription))

  /** The matches in one text, `[start, end)` with their groups; empty matches are left out. */
  def matchesIn(text: String): Either[SearchProblem, Vector[TextMatch]] =
    pattern.map(matchesOf(_, text))

  /** The matches of an already compiled [[pattern]] in one text. */
  def matchesOf(compiled: Pattern, text: String): Vector[TextMatch] = {
    val matcher = compiled.matcher(text)
    val found   = Vector.newBuilder[TextMatch]
    var from    = 0
    while from <= text.length && matcher.find(from) do
      val start = matcher.start()
      val end   = matcher.end()
      if end > start then
        if !wholeWord || SearchQuery.wholeWordAt(text, start, end) then
          found += TextMatch(
            start,
            end,
            (0 to matcher.groupCount()).toVector.map(group => Option(matcher.group(group)))
          )
        from = end
      else from = start + 1
    found.result()
  }

object SearchQuery:

  /** Whether `[start, end)` of `text` stands alone: no letter, digit or `_` right before or after.
    */
  def wholeWordAt(text: String, start: Int, end: Int): Boolean =
    def joins(index: Int): Boolean =
      index >= 0 && index < text.length && {
        val char = text(index)
        char.isLetterOrDigit || char == '_'
      }
    !joins(start - 1) && !joins(end)

/** A match in a text: `[start, end)`, and the regular expression's groups (the whole match first).
  */
final case class TextMatch(start: Int, end: Int, groups: Vector[Option[String]])

/** Why a search found nothing to look for. */
enum SearchProblem:

  /** There is no text to look for. */
  case Empty

  /** The regular expression does not compile. */
  case InvalidPattern(reason: String)

  def message: String = this match
    case Empty                  => "Nothing to search for."
    case InvalidPattern(reason) => s"Not a regular expression: $reason"
