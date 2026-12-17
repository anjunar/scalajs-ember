package ember.editor.review

import ember.editor.core.*
import ember.editor.richtext.Flow

import scala.collection.mutable

/** What a change did to one piece of the document (docs/WORD-LEVEL-PLAN.md, 5.9). */
enum ChangeKind(val key: String):
  case Insertion          extends ChangeKind("insertion")
  case Deletion           extends ChangeKind("deletion")
  case Formatting         extends ChangeKind("formatting")
  case ParagraphInsertion extends ChangeKind("paragraph-insertion")
  case ParagraphDeletion  extends ChangeKind("paragraph-deletion")
  case BlockFormatting    extends ChangeKind("block-formatting")
  case RowInsertion       extends ChangeKind("row-insertion")
  case RowDeletion        extends ChangeKind("row-deletion")

/** One change as the review pane lists it: one stretch of the document that a change took.
  *
  * @param change
  *   its record: id, author, time
  * @param kinds
  *   what it did there, in the order the stretch shows them
  * @param text
  *   the text it took: inserted, deleted or reformatted characters, `¶` for a paragraph mark
  * @param start
  *   where the stretch starts
  * @param end
  *   where it ends
  */
final case class ChangeEntry(
    change: Change,
    kinds: Vector[ChangeKind],
    text: String,
    start: Point,
    end: Point
)

/** One comment of a thread: its author, time and text, a line per paragraph. */
final case class CommentEntry(id: NodeId, author: Author, at: Option[Timestamp], text: String)

/** A comment thread as the review pane lists it.
  *
  * @param quoted
  *   the text the thread discusses
  * @param range
  *   from the start of that text to its end; none where its text is gone
  */
final case class ThreadEntry(
    thread: NodeId,
    resolved: Boolean,
    comments: Vector[CommentEntry],
    quoted: String,
    range: Option[(Point, Point)]
)

/** The changes and comments of a document, in document order (docs/WORD-LEVEL-PLAN.md, 5.9; WL8):
  * what the review pane shows. Comment threads come in the order of their ranges, threads whose
  * text is gone last.
  */
final case class ReviewOverview(changes: Vector[ChangeEntry], threads: Vector[ThreadEntry]):

  /** Whether the document has neither changes nor comments. */
  def isEmpty: Boolean = changes.isEmpty && threads.isEmpty

  /** The authors of the changes and comments, in the order they first appear. */
  def authors: Vector[Author] =
    (changes.map(_.change.author) ++ threads.flatMap(_.comments.map(_.author)))
      .foldLeft(Vector.empty[Author])((found, author) =>
        if found.exists(_.id == author.id) then found else found :+ author
      )

object ReviewOverview:

  val empty: ReviewOverview = ReviewOverview(Vector.empty, Vector.empty)

  /** The overview of `document`. */
  def of(document: DocumentRead): ReviewOverview =
    ReviewOverview(changesOf(document), threadsOf(document))

  /** The stories whose changes the review records: every story but the text of comments. */
  private[review] def trackedStories(document: DocumentRead): Vector[NodeId] =
    Flow
      .stories(document)
      .filterNot(story => document.node(story).exists(_.isInstanceOf[CommentNode]))

  // -----------------------------------------------------------------------------------------
  // Changes
  // -----------------------------------------------------------------------------------------

  private final class Open(
      val change: Change,
      val start: Point,
      var end: Point,
      val kinds: mutable.LinkedHashSet[ChangeKind],
      val text: StringBuilder
  )

  private def nonEmpty(piece: Piece): Boolean = piece match
    case Piece.Chars(_, from, to) => from < to
    case _                        => true

  private def changesOf(document: DocumentRead): Vector[ChangeEntry] =
    val ordering: Ordering[Point] = (left, right) => document.comparePoints(left, right)
    trackedStories(document).flatMap { story =>
      val done = Vector.newBuilder[(Point, ChangeEntry)]
      var open = Map.empty[String, Open]
      // An empty run has nothing to show and breaks no change in two.
      ReviewFlow.all(document, story).filter(nonEmpty).foreach { piece =>
        val records = recordsOf(document, piece)
        open.foreach { (id, entry) =>
          if !records.exists(_._1.id == id) then done += entry.start -> entryOf(entry)
        }
        open = records
          .groupBy(_._1.id)
          .map { (id, found) =>
            val entry = open.getOrElse(
              id,
              new Open(
                found.head._1,
                ReviewFlow.startOf(document, piece),
                ReviewFlow.endOf(document, piece),
                mutable.LinkedHashSet.empty,
                new StringBuilder
              )
            )
            entry.end = ReviewFlow.endOf(document, piece)
            found.foreach((_, kind) => entry.kinds += kind)
            entry.text.append(textOf(piece))
            id -> entry
          }
      }
      open.values.foreach(entry => done += entry.start -> entryOf(entry))
      // Stable: entries that start together keep the order the walk closed them in.
      done.result().sortBy(_._1)(using ordering).map(_._2)
    }

  private def entryOf(open: Open): ChangeEntry =
    ChangeEntry(open.change, open.kinds.toVector, open.text.result(), open.start, open.end)

  private def textOf(piece: Piece): String = piece match
    case Piece.Chars(run, from, to) => run.text.substring(from, to)
    case Piece.End(_)               => "¶"
    case _                          => ""

  /** The changes a piece records, each with what it did there. */
  private[review] def recordsOf(
      document: DocumentRead,
      piece: Piece
  ): Vector[(Change, ChangeKind)] =
    def ofMarks(marks: MarkSet) =
      ReviewMarks.inserted(marks).map(_.change -> ChangeKind.Insertion).toVector ++
        ReviewMarks.deleted(marks).map(_.change -> ChangeKind.Deletion) ++
        ReviewMarks.reformatted(marks).map(_.change -> ChangeKind.Formatting)
    def ofFormat(format: FormatSet) =
      ReviewProperties
        .paragraphInserted(format)
        .map(_.change -> ChangeKind.ParagraphInsertion)
        .toVector ++
        ReviewProperties.paragraphDeleted(format).map(_.change -> ChangeKind.ParagraphDeletion) ++
        ReviewProperties.formatChanged(format).map(_.change -> ChangeKind.BlockFormatting)
    piece match
      case Piece.Chars(run, _, _)  => ofMarks(run.marks)
      case Piece.Atom(node, _, _)  => ofMarks(node.marks)
      case Piece.End(block)        => ofFormat(ReviewFlow.formatOf(document, block))
      case Piece.Block(node, _, _) => ofFormat(ReviewFlow.formatOf(document, node.id))
      case Piece.Row(row, _, _)    =>
        val format = ReviewFlow.formatOf(document, row.id)
        ReviewProperties.rowInserted(format).map(_.change -> ChangeKind.RowInsertion).toVector ++
          ReviewProperties.rowDeleted(format).map(_.change -> ChangeKind.RowDeletion)

  // -----------------------------------------------------------------------------------------
  // Comments
  // -----------------------------------------------------------------------------------------

  private def threadsOf(document: DocumentRead): Vector[ThreadEntry] =
    val threads = CommentsNode.threads(document)
    if threads.isEmpty then Vector.empty
    else
      val wanted = threads.map(_.id).toSet
      val quoted = mutable.LinkedHashMap.empty[NodeId, (StringBuilder, Point, Point)]
      trackedStories(document).foreach { story =>
        ReviewFlow.all(document, story).foreach { piece =>
          val (marks, text) = piece match
            case Piece.Chars(run, from, to) => (Some(run.marks), run.text.substring(from, to))
            case Piece.Atom(node, _, _)     => (Some(node.marks), "")
            case _                          => (None, "")
          marks.toVector.flatMap(ReviewMarks.comments).filter(wanted).foreach { thread =>
            val end = ReviewFlow.endOf(document, piece)
            quoted.get(thread) match
              case Some((builder, start, _)) =>
                builder.append(text)
                quoted(thread) = (builder, start, end)
              case None =>
                quoted(thread) = (new StringBuilder(text), ReviewFlow.startOf(document, piece), end)
          }
        }
      }
      val anchored = quoted.keys.toVector
      val order    = anchored ++ threads.map(_.id).filterNot(quoted.contains)
      val byId     = threads.map(thread => thread.id -> thread).toMap
      order.flatMap(byId.get).map { thread =>
        val found = quoted.get(thread.id)
        ThreadEntry(
          thread.id,
          thread.resolved,
          thread.children.flatMap(document.node).collect { case comment: CommentNode =>
            CommentEntry(comment.id, comment.author, comment.at, commentText(document, comment))
          },
          found.fold("")(_._1.result()),
          found.map((_, start, end) => (start, end))
        )
      }

  /** A comment's text: its paragraphs' text, a line each. */
  def commentText(document: DocumentRead, comment: CommentNode): String =
    comment.children
      .map(block => ReviewDisplay.textRuns(document, block).map(_.text).mkString)
      .mkString("\n")
