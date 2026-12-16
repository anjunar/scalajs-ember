package ember.editor.fx

import ember.editor.core.*
import ember.editor.view.ProjectionBackend

/** The JavaFX half of the keyed projection: [[FxView]]s, [[FxKeyedChildren]] groups, and text
  * blocks that own their inline subtree.
  *
  * Runs have no view here, so there is nothing to splice: a changed run makes its block draw again,
  * which writes the run's `Text` once ([[FxTextBlock.render]]).
  */
private[fx] final class FxProjectionBackend(
    context: FxViewContext,
    applied: collection.Set[NodeId] => Unit,
    document: () => Option[DocumentRead]
) extends ProjectionBackend[FxView, FxKeyedChildren]:

  // The document the projection is bringing its views to: a view of the Word profile reads its
  // styles there.
  private def current: DocumentRead =
    document().getOrElse(
      throw EditorContractViolation("The JavaFX projection has no document while it builds a view.")
    )

  def create(node: EditorNode): FxView = context.support.create(node, current, context)

  def update(view: FxView, node: EditorNode): Boolean =
    context.support.update(view, node, current, context)

  def attach(
      view: FxView,
      element: ElementNode,
      items: Vector[EditorNode],
      build: EditorNode => FxView,
      update: (FxView, EditorNode) => Unit
  ): FxKeyedChildren =
    view match
      case container: FxContainerView =>
        val group = new FxKeyedChildren(container, build, update)
        group.setItems(items)
        group
      case _ =>
        throw EditorContractViolation(
          s"`${element.id.value}` has children, but its JavaFX view is neither a container nor a " +
            "text block."
        )

  def setItems(group: FxKeyedChildren, items: Vector[EditorNode]): Unit = group.setItems(items)

  def viewIn(group: FxKeyedChildren, id: NodeId): Option[FxView] = group.viewFor(id)

  def transfer(
      source: FxKeyedChildren,
      id: NodeId,
      destination: FxKeyedChildren,
      index: Int
  ): Unit =
    source.transferTo(id, destination, index)

  def splice(view: FxView, committed: Option[String], splices: Vector[TextSplice]): Unit = ()

  override def ownsSubtrees: Boolean = true

  // A text block shows its inline subtree itself; a leaf view of an element (a section break, an
  // element without children to show) shows the element whole, so there is nothing to project.
  override def ownsSubtree(view: FxView): Boolean =
    view.isInstanceOf[FxTextBlock] || view.isInstanceOf[FxLeafView]

  override def refreshSubtree(view: FxView, element: ElementNode, document: DocumentRead): Unit =
    view match
      case block: FxTextBlock => block.render(element, document): Unit
      case _                  => ()

  override def applied(changed: collection.Set[NodeId]): Unit = applied.apply(changed)
