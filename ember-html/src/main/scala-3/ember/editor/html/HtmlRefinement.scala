package ember.editor.html

import ember.editor.core.*

/** A change to the shape another description gave a node in its document (docs/WORD-LEVEL-PLAN.md,
  * C-WL18): how an addition marks up what it adds to nodes it does not own, as the review wraps
  * inserted text in `<ins>` and deleted text in `<del>`.
  *
  * [[HtmlSupport]] applies its refinements in order to the shape it found with
  * [[HtmlSupport.shapeIn]]; a refinement returns the shape unchanged for a node it has nothing to
  * add to.
  */
trait HtmlRefinement:

  def refine(
      node: EditorNode,
      document: DocumentRead,
      profile: RenderProfile,
      shape: HtmlShape
  ): HtmlShape
