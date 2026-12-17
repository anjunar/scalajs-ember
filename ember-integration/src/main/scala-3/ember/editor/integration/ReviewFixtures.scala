package ember.editor.integration

import ember.editor.core.*
import ember.editor.document.ProfileAddition
import ember.editor.review.*

/** What [[DocumentEditorFixtures.mountReview]] needs of the review (WL8): who edits, a clock that
  * stands still, and the overview as JSON. Only for tests, never published.
  */
private[integration] object ReviewFixtures:

  /** Who edits: changed by a test to edit as another author. */
  final class Who(var current: Author = author("alice")) extends AuthorProvider

  def author(id: String): Author = id match
    case "bob" => Author("bob", "Bob Example", "BE")
    case other => Author(other, s"${other.capitalize} Example")

  def addition(who: Who): ProfileAddition =
    Review.addition(
      ReviewSettings(authors = who, clock = ReviewClock.fixed(Timestamp(1_800_000_000_000L)))
    )

  private def quote(text: String): String =
    "\"" + text.flatMap {
      case '"'          => "\\\""
      case '\\'         => "\\\\"
      case c if c < ' ' => f"\\u${c.toInt}%04x"
      case c            => c.toString
    } + "\""

  /** `{"changes":[{"author","kinds","text"}],"threads":[{"quoted","resolved","comments"}]}`. */
  def overview(document: DocumentRead): String =
    val overview = ReviewOverview.of(document)
    val changes  = overview.changes.map { entry =>
      s"""{"author":${quote(entry.change.author.id)},"kinds":[${entry.kinds
          .map(kind => quote(kind.key))
          .mkString(",")}],"text":${quote(entry.text)}}"""
    }
    val threads = overview.threads.map { thread =>
      s"""{"quoted":${quote(
          thread.quoted
        )},"resolved":${thread.resolved},"comments":[${thread.comments
          .map(comment => quote(comment.text))
          .mkString(",")}]}"""
    }
    s"""{"changes":[${changes.mkString(",")}],"threads":[${threads.mkString(",")}]}"""
