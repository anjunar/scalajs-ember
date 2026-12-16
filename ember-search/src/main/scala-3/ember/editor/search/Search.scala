package ember.editor.search

import ember.editor.core.*
import ember.editor.decoration.{BlockText, Decoration}
import ember.editor.richtext.Flow

import java.util.regex.Pattern

/** A match in a document: `[start, end)` of a block's text (as [[BlockText]] reads it), and the
  * points that range runs between.
  *
  * A match stays inside one block. One that would begin or end on an inline picture has no point
  * there and is not found.
  */
final case class SearchMatch(
    story: NodeId,
    block: NodeId,
    start: Int,
    end: Int,
    from: Point.Text,
    to: Point.Text,
    groups: Vector[Option[String]]
):

  /** The text matched. */
  def text: String = groups.headOption.flatten.getOrElse("")

  /** The match as a selection, `from` to `to`. */
  def selection: RangeSelection = RangeSelection(from, to)

  /** The decoration that marks it. */
  def decoration(style: ember.editor.decoration.DecorationStyle): Decoration.Inline =
    Decoration.Inline(from, to, style)

/** Finding text in a document (docs/WORD-LEVEL-PLAN.md, 5.8): over every story, the body first,
  * then the stories in it, then the head's (`Flow.stories`); in each, block by block.
  */
object Search:

  /** How many matches a search keeps at most. A document with more is not one to see them all in;
    * the search says it stopped.
    */
  val DefaultLimit: Int = 10000

  /** Every match of `query`, in story and block order, at most `limit`. */
  def find(
      document: DocumentRead,
      query: SearchQuery,
      limit: Int = DefaultLimit
  ): Either[SearchProblem, Vector[SearchMatch]] =
    query.pattern.map { pattern =>
      val found = Vector.newBuilder[SearchMatch]
      var count = 0
      val all   = for
        story <- Flow.stories(document).iterator
        block <- Flow.blocks(document, story)
      yield (story, block)
      while count < limit && all.hasNext do
        val (story, block) = all.next()
        val matches        = inBlock(document, story, block, query, pattern).take(limit - count)
        found ++= matches
        count += matches.length
      found.result()
    }

  /** The blocks of every story in order, with their story. */
  def blocks(document: DocumentRead): Vector[(NodeId, NodeId)] =
    Flow.stories(document).flatMap(story => Flow.blocks(document, story).map(story -> _))

  /** The matches in one block. */
  def inBlock(
      document: DocumentRead,
      story: NodeId,
      block: NodeId,
      query: SearchQuery,
      pattern: Pattern
  ): Vector[SearchMatch] =
    val text = BlockText.of(document, block)
    if text.text.isEmpty then Vector.empty
    else
      query.matchesOf(pattern, text.text).flatMap { found =>
        for
          from <- text.startAt(found.start)
          to   <- text.endAt(found.end)
        yield SearchMatch(story, block, found.start, found.end, from, to, found.groups)
      }

  /** The text that replaces `found`: `replacement` as it is, or, for a regular expression, with
    * `$0` to `$9` standing for the groups and `$$` for a dollar sign.
    */
  def expand(query: SearchQuery, replacement: String, found: SearchMatch): String =
    if !query.regex then replacement
    else
      val out   = new StringBuilder
      var index = 0
      while index < replacement.length do
        val char = replacement(index)
        if char == '$' && index + 1 < replacement.length then
          val next = replacement(index + 1)
          if next == '$' then
            out += '$'
            index += 2
          else if next.isDigit then
            val group = next - '0'
            out ++= found.groups.lift(group).flatten.getOrElse("")
            index += 2
          else
            out += char
            index += 1
        else
          out += char
          index += 1
      out.result()
