package ember.editor.review

import ember.editor.core.*
import ember.editor.html.*

/** The HTML of the review (docs/WORD-LEVEL-PLAN.md, 5.9): inserted text in `<ins>`, deleted text in
  * `<del>`, outside the run's other tags; a run inserted and deleted again is both. The head, and
  * with it the comments, is not written; their ranges have no markup of their own.
  */
object ReviewHtml:

  /** Wraps the text of inserted and deleted runs. */
  val refinement: HtmlRefinement = new HtmlRefinement:
    def refine(
        node: EditorNode,
        document: DocumentRead,
        profile: RenderProfile,
        shape: HtmlShape
    ): HtmlShape =
      (node, shape) match
        case (marked: MarkedNode, run: HtmlShape.TextRun) =>
          val tags =
            Vector(
              Option.when(ReviewMarks.deleted(marked.marks).isDefined)("del"),
              Option.when(ReviewMarks.inserted(marked.marks).isDefined)("ins")
            ).flatten
          if tags.isEmpty then shape else run.copy(marks = tags ++ run.marks)
        case _ => shape

  /** The review, to add to a profile's HTML. */
  val html: HtmlSupport = HtmlSupport.empty.refinedBy(refinement)
