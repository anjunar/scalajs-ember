package ember.editor.review

import ember.editor.core.*
import ember.editor.decoration.*
import ember.editor.format.TextBlocks
import ember.editor.richtext.Flow

import scala.collection.mutable

/** The review drawn as decorations (docs/WORD-LEVEL-PLAN.md, 5.8 and 5.9; D-WL201), on both
  * platforms through their painters:
  *
  *   - inserted text in its author's colour, underlined, deleted text struck through, in
  *     [[ReviewDisplay.AllMarkup]];
  *   - the ranges of open comment threads with a background, in the displays with markup;
  *   - a bar in the margin beside every block a change touched ([[ChangeBar]]), in the displays
  *     with markup.
  *
  * Hidden runs are not drawn here: the views leave them out (`FxDocumentView.hideRuns` on JavaFX,
  * the review's stylesheet in the browser).
  *
  * The decorations are kept in a group per text block (and per block the flow passes whole). A
  * commit recomputes the groups of the blocks it changed; a new display, or a commit that replaced
  * the document or changed a thread, recomputes all of them. An author keeps the colour they were
  * first seen with for as long as the source lives.
  */
final class ReviewDecorations(initial: ReviewDisplay = ReviewDisplay.AllMarkup)
    extends DecorationSource:

  private var shown                          = initial
  private var everything                     = true
  private var layer: Option[DecorationLayer] = None
  private val colours                        = mutable.LinkedHashMap.empty[String, Int]

  /** The display the decorations are for. */
  def display: ReviewDisplay = shown

  /** Shows the decorations of another display. */
  def display_=(next: ReviewDisplay): Unit =
    if next != shown then
      shown = next
      everything = true
      layer.foreach(_.refresh(this))

  /** The index in [[ReviewDecorations.palette]] of an author's colour. */
  def colourOf(author: Author): Int =
    colours.getOrElseUpdate(author.id, colours.size % ReviewDecorations.palette.size)

  def decorations(
      state: EditorState,
      previous: DecorationSet,
      commit: Option[Commit]
  ): DecorationSet =
    val document = state.document
    val all      = everything || commit.exists(commit =>
      commit.changes.documentReplaced ||
        commit.changes.changedNodes.exists(id =>
          commit.previous.document.node(id).orElse(document.node(id)).exists {
            case _: CommentThreadNode | _: CommentsNode => true
            case _                                      => false
          }
        )
    )
    everything = false
    if all then
      blocksOf(document, ReviewOverview.trackedStories(document)).foldLeft(DecorationSet.empty)(
        (set, block) => group(set, document, block)
      )
    else
      commit.filter(_.documentChanged) match
        case None         => previous
        case Some(commit) =>
          val stale = commit.changes.changedNodes.flatMap(id => affected(document, id))
          stale.foldLeft(previous)((set, block) => group(set, document, block))

  override def attached(layer: DecorationLayer): Unit =
    this.layer = Some(layer)
    everything = true

  override def detached(layer: DecorationLayer): Unit =
    if this.layer.contains(layer) then this.layer = None

  // -----------------------------------------------------------------------------------------

  /** The groups a changed node calls for again: its text block, or the blocks below it. */
  private def affected(document: DocumentRead, id: NodeId): Vector[NodeId] =
    if !document.contains(id) then Vector(id)
    else
      TextBlocks.blockOf(document, id) match
        case Some(block) => Vector(block)
        case None        =>
          val story = Flow.storyOf(document, id)
          if document.node(story).exists(_.isInstanceOf[CommentNode]) then Vector.empty
          else blocksOf(document, Vector(id))

  /** The groups below `tops`: text blocks and the blocks the flow passes whole, in order. */
  private def blocksOf(document: DocumentRead, tops: Vector[NodeId]): Vector[NodeId] =
    val out                     = Vector.newBuilder[NodeId]
    def visit(id: NodeId): Unit = document.node(id).foreach {
      case _: TextNode | _: AtomNode                                   => ()
      case node if ReviewFlow.isTextBlock(document, id)                => out += id
      case node if ReviewFlow.passedWhole(node) && !tops.contains(id)  => out += id
      case element: ElementNode if !element.isInstanceOf[CommentsNode] =>
        element.children.foreach(visit)
      case _ => ()
    }
    tops.foreach(visit)
    out.result()

  /** `set` with the group of `block` computed again; without it where the block is gone. */
  private def group(set: DecorationSet, document: DocumentRead, block: NodeId): DecorationSet =
    if !document.contains(block) then set.removed(block)
    else
      val found = decorationsOf(document, block)
      if found.isEmpty then set.removed(block) else set.updated(block, found)

  private def decorationsOf(document: DocumentRead, block: NodeId): Vector[Decoration] =
    if !shown.showsBars && !shown.marksChanges && !shown.showsComments then Vector.empty
    else
      val out     = Vector.newBuilder[Decoration]
      var changed = false
      if ReviewFlow.isTextBlock(document, block) then
        val format = ReviewFlow.formatOf(document, block)
        changed = ReviewProperties.paragraphInserted(format).isDefined ||
          ReviewProperties.paragraphDeleted(format).isDefined ||
          ReviewProperties.formatChanged(format).isDefined ||
          rowChanged(document, block)
        ReviewDisplay.textRuns(document, block).foreach { run =>
          val marks = run.marks
          if run.text.nonEmpty then
            if shown.marksChanges then
              ReviewMarks.inserted(marks).foreach { inserted =>
                out += Decoration.inline(
                  run.id,
                  0,
                  run.text.length,
                  ReviewDecorations.insertedStyle(colourOf(inserted.change.author))
                )
              }
              ReviewMarks.deleted(marks).foreach { deleted =>
                out += Decoration.inline(
                  run.id,
                  0,
                  run.text.length,
                  ReviewDecorations.deletedStyle(colourOf(deleted.change.author))
                )
              }
            if shown.showsComments && !shown.hides(marks) &&
              ReviewMarks.comments(marks).exists(open(document, _))
            then out += Decoration.inline(run.id, 0, run.text.length, ReviewDecorations.Comment)
          if run.text.nonEmpty && (ReviewMarks.inserted(marks).isDefined ||
              ReviewMarks.deleted(marks).isDefined || ReviewMarks.reformatted(marks).isDefined)
          then changed = true
        }
        inlineAtomsChanged(document, block) match
          case true  => changed = true
          case false => ()
      else
        val format = ReviewFlow.formatOf(document, block)
        changed = ReviewProperties.paragraphInserted(format).isDefined ||
          ReviewProperties.paragraphDeleted(format).isDefined ||
          ReviewProperties.formatChanged(format).isDefined
      if changed && shown.showsBars then
        out += Decoration.Margin(block, ReviewDecorations.ChangeBar)
      out.result()

  private def open(document: DocumentRead, thread: NodeId): Boolean =
    document.node(thread).exists {
      case node: CommentThreadNode => !node.resolved
      case _                       => false
    }

  // Whether an inline unit of the block (a picture, a break) carries a change.
  private def inlineAtomsChanged(document: DocumentRead, block: NodeId): Boolean =
    def visit(id: NodeId): Boolean = document.node(id).exists {
      case _: TextNode        => false
      case marked: MarkedNode =>
        ReviewMarks.inserted(marked.marks).isDefined || ReviewMarks.deleted(marked.marks).isDefined
      case _: OpaqueElementNode => false
      case element: ElementNode => element.children.exists(visit)
      case _                    => false
    }
    document.childrenOf(block).exists(visit)

  // Whether the row a block stands in was inserted or deleted.
  private def rowChanged(document: DocumentRead, block: NodeId): Boolean =
    document
      .ancestorsOf(block)
      .exists(id =>
        document
          .node(id)
          .exists(node =>
            node.isInstanceOf[ember.editor.table.TableRowNode] && {
              val format = ReviewFlow.formatOf(document, id)
              ReviewProperties.rowInserted(format).isDefined ||
              ReviewProperties.rowDeleted(format).isDefined
            }
          )
      )

object ReviewDecorations:

  /** What the margin of a changed block shows: a bar. */
  val ChangeBar: WidgetKey = WidgetKey("ember-review-change-bar")

  /** The authors' colours, in the order authors are first seen. */
  val palette: Vector[DecorationColor] = Vector(
    DecorationColor(192, 0, 0),
    DecorationColor(0, 90, 190),
    DecorationColor(0, 125, 60),
    DecorationColor(130, 0, 160),
    DecorationColor(200, 95, 0),
    DecorationColor(0, 125, 125),
    DecorationColor(165, 0, 95),
    DecorationColor(95, 95, 0)
  )

  /** Inserted text of the author with colour `index`. */
  def insertedStyle(index: Int): DecorationStyle =
    val colour = palette(math.floorMod(index, palette.size))
    DecorationStyle(
      s"ember-review-ins-${math.floorMod(index, palette.size)}",
      color = Some(colour),
      underline = Some(DecorationUnderline(UnderlineKind.Solid, Some(colour)))
    )

  /** Deleted text of the author with colour `index`. */
  def deletedStyle(index: Int): DecorationStyle =
    val colour = palette(math.floorMod(index, palette.size))
    DecorationStyle(
      s"ember-review-del-${math.floorMod(index, palette.size)}",
      color = Some(colour),
      strike = true
    )

  /** The range of an open comment thread. */
  val Comment: DecorationStyle =
    DecorationStyle("ember-review-comment", background = Some(DecorationColor(255, 214, 102, 0.45)))
