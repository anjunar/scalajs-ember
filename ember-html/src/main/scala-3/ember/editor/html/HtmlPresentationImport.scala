package ember.editor.html

import ember.editor.core.*

/** What an element's presentation says about the document, beside what its rule decides
  * (docs/WORD-LEVEL-PLAN.md, 5.3.6 and 5.10).
  *
  * A rule decides what an element is: `<p>` a paragraph, `<b>` a mark. Its `style` and its classes
  * say how it looks, and they say it on any element, also on one no rule claims (`<span>`) or one
  * whose rule knows nothing of formatting. So the import asks this beside the rule, for every
  * element:
  *
  *   - [[marks]] turns the marks open at the element into those its content carries: a `font-size`
  *     adds a size, a `font-weight: normal` takes an open bold away;
  *   - [[node]] gives the node a rule created for the element what the element says about it: a
  *     paragraph its alignment and spacing.
  *
  * The content profile reads no presentation: [[HtmlPresentationImport.none]] keeps everything as
  * the rules made it. Neither method may fail; what it cannot use it reports with
  * `HtmlImportScope.note`.
  */
trait HtmlPresentationImport:

  /** The marks the element's content carries, from those open at it. */
  def marks(element: HtmlFragment.Element, open: MarkSet, scope: HtmlImportScope): MarkSet

  /** The node a rule created for the element, with what its presentation says. */
  def node(element: HtmlFragment.Element, created: EditorNode, scope: HtmlImportScope): EditorNode

  /** The parsed fragments before any rule sees them: a dialect whose structure is in its
    * presentation, as Word's lists are in `mso-list`, is rewritten into the elements the rules
    * know.
    */
  def fragments(parsed: Vector[HtmlFragment]): Vector[HtmlFragment] = parsed

object HtmlPresentationImport:

  /** Reads nothing: the import of the content profile. */
  val none: HtmlPresentationImport = new HtmlPresentationImport:
    def marks(element: HtmlFragment.Element, open: MarkSet, scope: HtmlImportScope): MarkSet = open
    def node(
        element: HtmlFragment.Element,
        created: EditorNode,
        scope: HtmlImportScope
    ): EditorNode = created
