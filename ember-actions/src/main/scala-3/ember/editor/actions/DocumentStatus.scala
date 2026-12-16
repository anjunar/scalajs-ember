package ember.editor.actions

import ember.editor.core.*
import ember.editor.richtext.Flow

import scala.collection.mutable

/** What a document editor's status bar shows (docs/WORD-LEVEL-PLAN.md, 5.12): the page of the
  * selection and how many there are, the words of the body, the language at the caret and the zoom,
  * in the labels of [[ActionText]]. Read on both platforms, which draw it each their own way.
  *
  * Counting the words reads every block of the body; a block whose runs are the very nodes they
  * were at the last count is not read again, so that a count after a keystroke reads one block.
  *
  * @param actions
  *   the editor's actions, whose resolved formatting gives the language at the caret
  */
final class DocumentStatus(session: EditorSession, actions: DocumentActions, text: ActionText):

  private val counted = mutable.HashMap.empty[NodeId, (Vector[AnyRef], Int)]

  /** The words of the body: runs of characters between white space, as Word counts them. */
  def words: Int =
    val document = session.document
    val seen     = mutable.HashSet.empty[NodeId]
    val total    = Flow
      .blocks(document, document.rootId)
      .map { block =>
        seen += block
        val runs  = Flow.runs(document, block).flatMap(document.node).toVector
        val known = counted
          .get(block)
          .filter((nodes, _) =>
            nodes.length == runs.length && nodes.indices.forall(at => nodes(at) eq runs(at))
          )
        known.fold {
          val count = DocumentStatus.count(runs.collect { case run: TextNode => run.text })
          counted.update(block, (runs, count))
          count
        }(_._2)
      }
      .sum
    counted.filterInPlace((block, _) => seen(block))
    total

  /** The language of the text at the caret, or of the selection's first run, as a tag. */
  def language: Option[String] = actions.runs.headOption.flatMap(_.language).map(_.value)

  /** "Page 3 of 12", where the selection is on page `page` (from 0) of `count`. */
  def pageLabel(page: Int, count: Int): String =
    text("status-page").replaceFirst("%s", (page + 1).toString).replaceFirst("%s", count.toString)

  /** "1,234 words", with the count as given; "1 word" for one. */
  def wordsLabel(words: Int): String =
    text(if words == 1 then "status-word" else "status-words", words.toString)

  /** "120 %", for a zoom of 1.2. */
  def zoomLabel(zoom: Double): String = s"${math.round(zoom * 100)} %"

object DocumentStatus:

  /** The zoom steps the buttons beside the slider go to, as Word's do: 10 % below 100 %, 25 % from
    * there to 200 %, 50 % beyond.
    */
  val ZoomSteps: Vector[Double] =
    ((1 to 9).map(_ / 10.0) ++ (4 to 8).map(_ / 4.0) ++ (5 to 10).map(_ / 2.0)).toVector

  /** The step after `zoom`, upwards or downwards. */
  def nextZoom(zoom: Double, up: Boolean): Double =
    if up then ZoomSteps.find(_ > zoom + 1e-9).getOrElse(ZoomSteps.last)
    else ZoomSteps.findLast(_ < zoom - 1e-9).getOrElse(ZoomSteps.head)

  /** The words of a block's texts: sequences of characters other than white space. A word does not
    * end at a run's edge.
    */
  def count(texts: Iterable[String]): Int =
    var words  = 0
    var inWord = false
    texts.foreach { text =>
      var at = 0
      while at < text.length do
        val space = Character.isWhitespace(text.charAt(at)) || text.charAt(at) == ' '
        if space then inWord = false
        else if !inWord then
          inWord = true
          words += 1
        at += 1
    }
    words
