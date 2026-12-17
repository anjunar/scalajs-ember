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

  /** A header or footer: a `div` that names its role and variant in the editor. The HTML export
    * writes none, since a section break's stories are not written with it (D-WL170); a page view
    * shows it in its own area.
    */
  val headerFooter: HtmlSemantics[HeaderFooterNode] = new HtmlSemantics[HeaderFooterNode]:
    val nodeType: NodeType[HeaderFooterNode] = HeaderFooterNode

    def shapeOf(node: HeaderFooterNode, profile: RenderProfile): HtmlShape =
      val identity = profile match
        case RenderProfile.Content => Vector.empty
        case RenderProfile.Editor  =>
          Vector(
            HtmlAttribute.editor("node", node.id.value),
            HtmlAttribute.editor(
              "header-footer",
              SectionLabels.wire(node.role) + "-" + SectionLabels.wire(node.variant)
            )
          )
      HtmlShape.Element("div", identity)

  /** A text box: a `span` that names it in the editor. The HTML export writes the box and not its
    * text, as it writes a note's reference without the note (D-WL170, D-WL226); a page view shows
    * the text in the box.
    */
  val textBox: HtmlSemantics[TextBoxNode] = new HtmlSemantics[TextBoxNode]:
    val nodeType: NodeType[TextBoxNode] = TextBoxNode

    def shapeOf(node: TextBoxNode, profile: RenderProfile): HtmlShape =
      val identity = profile match
        case RenderProfile.Content => Vector.empty
        case RenderProfile.Editor  =>
          Vector(HtmlAttribute.editor("node", node.id.value), HtmlAttribute.editor("text-box", ""))
      HtmlShape.TextRun("span", "", identity, Vector.empty)

  /** The section break, the headers and footers and text boxes, to add to a profile's HTML. */
  val html: HtmlSupport = HtmlSupport.of(section, headerFooter, textBox)
