package ember.editor.review

import ember.editor.core.*
import ember.editor.format.TextBlocks
import ember.editor.richtext.StoryNode

/** How a view shows the review (docs/WORD-LEVEL-PLAN.md, 5.9; D-WL200): Word's four displays for
  * review. It is an option of the view, not state of the document: two views of one session may
  * show it differently, and switching it is no edit.
  *
  * A run a display hides has no geometry in the view, and the caret passes it: on JavaFX the text
  * block leaves it out, in the browser it is not displayed and the caret is shown beside it.
  */
enum ReviewDisplay(val key: String):

  /** Every change marked in its author's colour, change bars, comment ranges. */
  case AllMarkup extends ReviewDisplay("all-markup")

  /** The document as accepting would make it, with change bars and comment ranges. */
  case SimpleMarkup extends ReviewDisplay("simple-markup")

  /** The document as accepting would make it, and nothing else. */
  case Final extends ReviewDisplay("final")

  /** The document as rejecting would make it, and nothing else. */
  case Original extends ReviewDisplay("original")

  /** Whether a run with these marks is hidden: deleted text in the displays of the final text,
    * inserted text in the original.
    */
  def hides(marks: MarkSet): Boolean = this match
    case AllMarkup            => false
    case SimpleMarkup | Final => marks.contains(Deleted.markId)
    case Original             => marks.contains(Inserted.markId)

  /** Whether the display hides any run at all. */
  def hidesRuns: Boolean = this != AllMarkup

  /** Whether changes are marked in their authors' colours. */
  def marksChanges: Boolean = this == AllMarkup

  /** Whether changed blocks have a bar in the margin. */
  def showsBars: Boolean = this == AllMarkup || this == SimpleMarkup

  /** Whether the ranges of comments are shown. */
  def showsComments: Boolean = this == AllMarkup || this == SimpleMarkup

object ReviewDisplay:

  /** The display a key names. */
  def of(key: String): Option[ReviewDisplay] = values.find(_.key == key)

  /** Where a view shows `point` under `display`: the point itself where its run is shown; else the
    * end of the nearest shown run before it in its block, else the start of the nearest shown run
    * after it, else the point. A caret the model keeps in hidden text is drawn there, and the
    * browser's native caret is put there.
    */
  def shownPoint(document: DocumentRead, point: Point, display: ReviewDisplay): Point =
    if !display.hidesRuns then point
    else
      point match
        case Point.Text(run, _, _) if hidden(document, run, display) =>
          val runs = TextBlocks
            .blockOf(document, run)
            .map(block => textRuns(document, block))
            .getOrElse(Vector.empty)
          val at = runs.indexWhere(_.id == run)
          runs
            .take(math.max(at, 0))
            .findLast(text => !display.hides(text.marks))
            .map(text => Point.textBefore(text.id, text.text.length))
            .orElse(
              runs
                .drop(at + 1)
                .find(text => !display.hides(text.marks))
                .map(text => Point.textAfter(text.id, 0))
            )
            .getOrElse(point)
        case _ => point

  private def hidden(document: DocumentRead, run: NodeId, display: ReviewDisplay): Boolean =
    document.node(run).exists {
      case text: TextNode => display.hides(text.marks)
      case _              => false
    }

  // The runs of a block in document order, inline elements entered, notes and other stories not.
  private[review] def textRuns(document: DocumentRead, block: NodeId): Vector[TextNode] =
    val out                     = Vector.newBuilder[TextNode]
    def visit(id: NodeId): Unit = document.node(id).foreach {
      case text: TextNode       => out += text
      case _: OpaqueElementNode => ()
      case _: StoryNode         => ()
      case element: ElementNode => element.children.foreach(visit)
      case _                    => ()
    }
    document.childrenOf(block).foreach(visit)
    out.result()
