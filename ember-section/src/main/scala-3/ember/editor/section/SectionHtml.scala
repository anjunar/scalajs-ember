package ember.editor.section

import ember.editor.core.*
import ember.editor.html.*

/** The HTML of a section break (docs/WORD-LEVEL-PLAN.md, 5.2.3). HTML has no sections: the content
  * version writes an empty `div` that starts a new page in print where the section does, and the
  * editor version names the node and its kind. The first section's setup is a head part and has no
  * HTML, as the styles have none.
  */
object SectionHtml:

  val section: HtmlSemantics[SectionNode] = new HtmlSemantics[SectionNode]:
    val nodeType: NodeType[SectionNode] = SectionNode

    def shapeOf(node: SectionNode, profile: RenderProfile): HtmlShape =
      val identity = profile match
        case RenderProfile.Content => Vector.empty
        case RenderProfile.Editor  =>
          Vector(
            HtmlAttribute.editor("node", node.id.value),
            HtmlAttribute.editor("section", SectionLabels.wire(node.start))
          )
      val page = node.start match
        case SectionStart.Continuous | SectionStart.NextColumn => Vector.empty
        case _                                                 => Vector(Css.pageBreakBefore(true))
      HtmlShape.Element("div", identity, presentation = page)

  /** The section break, to add to a profile's HTML. */
  val html: HtmlSupport = HtmlSupport.of(section)
