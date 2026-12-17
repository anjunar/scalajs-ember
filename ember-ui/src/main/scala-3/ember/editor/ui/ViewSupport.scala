package ember.editor.ui

import ember.editor.core.*
import ember.editor.html.*
import com.anjunar.scalaee.ui.component.{AbstractComponent, Runtime}
import com.anjunar.scalaee.ui.html.TextComponent
import com.anjunar.scalaee.ui.browser.{DomNodes, HostElement}
import com.anjunar.scalaee.ui.component.HostNode

/** Registry der Adapter. Heterogen, mit dem Deskriptor als Typzeugen. */
final class ViewSupport private (val views: Vector[NodeView[?]]):

  def viewFor(node: EditorNode): Option[NodeView[?]] =
    views.find(_.nodeType.project(node).isDefined)

  def ++(other: ViewSupport): ViewSupport = new ViewSupport(views ++ other.views)

  /** The component of a node in its document, without its children: what a projection mounts.
    * Public for a projection other than the flow view's, as the page view is (C-WL10).
    */
  def create(
      node: EditorNode,
      document: DocumentRead,
      profile: RenderProfile
  ): AbstractComponent =
    viewFor(node) match
      case Some(view) => build(view, node, document, profile)
      case None       =>
        throw EditorContractViolation(
          s"Keine NodeView fuer `${node.id.value}` (${node.getClass.getSimpleName}) registriert."
        )

  /** Brings a component to a node. `false` means it no longer fits and must be replaced. */
  def update(
      component: AbstractComponent,
      node: EditorNode,
      document: DocumentRead,
      profile: RenderProfile
  ): Boolean =
    viewFor(node).exists(refresh(_, component, node, document, profile))

  private def build[N <: EditorNode](
      view: NodeView[N],
      node: EditorNode,
      document: DocumentRead,
      profile: RenderProfile
  ): AbstractComponent =
    view.nodeType
      .project(node)
      .map(view.create(_, document, profile))
      .getOrElse(
        throw EditorContractViolation(s"Der Adapter weist `${node.id.value}` zurueck.")
      )

  private def refresh[N <: EditorNode](
      view: NodeView[N],
      component: AbstractComponent,
      node: EditorNode,
      document: DocumentRead,
      profile: RenderProfile
  ): Boolean =
    view.nodeType.project(node).exists { typed =>
      if view.accepts(component, typed, document, profile) then
        view.update(component, typed, document, profile)
        true
      else false
    }

object ViewSupport:

  val empty: ViewSupport = new ViewSupport(Vector.empty)

  def of(views: NodeView[?]*): ViewSupport = new ViewSupport(views.toVector)

  /** Leitet die Adapter aus einer Menge semantischer Beschreibungen ab. */
  def semantic(support: HtmlSupport): ViewSupport =
    new ViewSupport(support.entries.map(fromSemantics(_, support)))

  // A view of one description, with the support's refinements on its shape in a document: the
  // review's `<ins>` and `<del>` in the editor as in its HTML (C-WL18, D-WL200).
  private def fromSemantics[N <: EditorNode](
      semantics: HtmlSemantics[N],
      support: HtmlSupport
  ): NodeView[?] =
    NodeView.semantic(new HtmlSemantics[N]:
      def nodeType: NodeType[N]                               = semantics.nodeType
      def shapeOf(node: N, profile: RenderProfile): HtmlShape = semantics.shapeOf(node, profile)
      override def shapeIn(node: N, document: DocumentRead, profile: RenderProfile): HtmlShape =
        support.refine(node, document, profile, semantics.shapeIn(node, document, profile)))
