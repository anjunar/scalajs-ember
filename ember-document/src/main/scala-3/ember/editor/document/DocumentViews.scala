package ember.editor.document

import ember.editor.core.*
import ember.editor.html.RenderProfile
import ember.editor.richtext.{HeadingNode, ParagraphNode}
import ember.editor.ui.{NodeView, TextRunElement, ViewSupport}
import com.anjunar.scalaee.ui.component.AbstractComponent

/** The Word profile in the browser (docs/WORD-LEVEL-PLAN.md, WL2): every node of the profile as its
  * shape in [[DocumentSemantics]], formatted text with its resolved formatting as typed CSS, the
  * root as a column whose blocks space themselves. The twin of `ember-fx-document`.
  *
  * The views read the document each node is in, so a paragraph shows the styles in the head. When a
  * style changes, the session's indexes name every paragraph it reaches and every neighbour whose
  * shared border or contextual spacing changes with it; the projection updates their views, which
  * resolve again.
  *
  * Mount them in the editor profile (`RenderProfile.Editor`): there a multiple line spacing is
  * written against the font's line, hidden text is shown dotted, and the root is a column, so that
  * the space after one paragraph and before the next add up as in Word.
  *
  * A run in a paragraph or a heading shows each of its tabs in an element of its own, which
  * [[DocumentTabs]] sizes to the paragraph's tab stops; a run in code keeps its tabs as text.
  */
object DocumentViews:

  /** The views of a profile, sharing its resolver. */
  def of(profile: DocumentProfile): ViewSupport =
    ViewSupport.of(ViewSupport.semantic(profile.html).views.map(tabbed)*)

  /** Whether the tabs of a run are shown one by one: in a paragraph and in a heading. */
  def tabsOneByOne(node: EditorNode, document: DocumentRead): Boolean =
    node.isInstanceOf[TextNode] && document
      .parentOf(node.id)
      .flatMap(document.node)
      .exists {
        case _: ParagraphNode | _: HeadingNode => true
        case _                                 => false
      }

  private def tabbed[N <: EditorNode](view: NodeView[N]): NodeView[N] =
    new NodeView[N]:
      val nodeType: NodeType[N] = view.nodeType

      def create(node: N, profile: RenderProfile): AbstractComponent = view.create(node, profile)

      def update(component: AbstractComponent, node: N, profile: RenderProfile): Unit =
        view.update(component, node, profile)

      def accepts(component: AbstractComponent, node: N, profile: RenderProfile): Boolean =
        view.accepts(component, node, profile)

      override def create(
          node: N,
          document: DocumentRead,
          profile: RenderProfile
      ): AbstractComponent =
        mark(view.create(node, document, profile), node, document)

      override def update(
          component: AbstractComponent,
          node: N,
          document: DocumentRead,
          profile: RenderProfile
      ): Unit =
        view.update(component, node, document, profile)
        mark(component, node, document): Unit

      override def accepts(
          component: AbstractComponent,
          node: N,
          document: DocumentRead,
          profile: RenderProfile
      ): Boolean = view.accepts(component, node, document, profile)

      private def mark(component: AbstractComponent, node: N, document: DocumentRead) =
        component match
          case run: TextRunElement =>
            run.setShape(Option.when(tabsOneByOne(node, document))(TabbedRun.shape))
          case _ => ()
        component
