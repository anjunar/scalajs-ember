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
    applied: collection.Set[NodeId] => Unit
) extends ProjectionBackend[FxView, FxKeyedChildren]:

  def create(node: EditorNode): FxView = context.support.create(node, context)

  def update(view: FxView, node: EditorNode): Boolean = context.support.update(view, node, context)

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

  override def ownsSubtree(view: FxView): Boolean = view.isInstanceOf[FxTextBlock]

  override def refreshSubtree(view: FxView, element: ElementNode, document: DocumentRead): Unit =
    view match
      case block: FxTextBlock => block.render(element, document): Unit
      case _                  => ()

  override def applied(changed: collection.Set[NodeId]): Unit = applied.apply(changed)
