package ember.editor.clipboard

import ember.editor.core.*

/** Merges the head a fragment carries into the head of the document it is pasted into (C-WL12).
  *
  * By id, the way Word brings styles along: a head node keeps its id, because the content names it
  * by that id. Where the receiving document already has a node of that id, the receiving document's
  * wins, whatever it is; where it has the same kind of node in its head, the merge goes on among
  * that node's children. What it lacks is added at the end of its parent.
  *
  * Nothing here can make a paste fail. A node of a kind the receiving schema does not know, or one
  * its validation refuses, is left behind, as is everything under it; a document without a head
  * takes no head at all. Content naming a definition that stayed behind names nothing, which is
  * what every resolver of a name must expect anyway: an imported document can say the same.
  */
private[clipboard] object FragmentHead:

  def merge(scope: TransformScope, source: Document): Either[UpdateError, Unit] =
    (source.headId, scope.document.headId) match
      case (Some(from), Some(into)) => mergeChildren(scope, source, from, into)
      case _                        => Right(())

  private def mergeChildren(
      scope: TransformScope,
      source: Document,
      from: NodeId,
      into: NodeId
  ): Either[UpdateError, Unit] =
    source.childrenOf(from).foldLeft[Either[UpdateError, Unit]](Right(())) { (result, child) =>
      result.flatMap(_ => mergeNode(scope, source, child, into))
    }

  private def mergeNode(
      scope: TransformScope,
      source: Document,
      id: NodeId,
      into: NodeId
  ): Either[UpdateError, Unit] =
    val target = scope.document
    source.node(id) match
      case None           => Right(())
      case Some(incoming) =>
        target.node(id) match
          case Some(existing) =>
            val sameKind = target.schema.descriptorFor(existing).map(_.typeId) ==
              source.schema.descriptorFor(incoming).map(_.typeId)
            if sameKind && target.headId.contains(target.topOf(id)) then
              mergeChildren(scope, source, id, id)
            else Right(())
          case None =>
            val nodes  = addable(target, source, id)
            val insert =
              Operation.Insert(into, target.childrenOf(into).size, nodes.head, nodes.tail)
            if target.applyOperation(insert).isRight then scope.apply(insert) else Right(())

  /** The incoming node with the part of its subtree the receiving document can take: children whose
    * id it already has, or whose kind it does not know, stay behind.
    */
  private def addable(target: Document, source: Document, id: NodeId): Vector[EditorNode] =
    def takes(child: NodeId): Boolean =
      !target.contains(child) &&
        source.node(child).exists(target.schema.descriptorFor(_).isDefined)
    source.node(id).toVector.flatMap {
      case element: ElementNode =>
        val children = element.children.filter(takes)
        FragmentNodes.children(source, element, children) +:
          children.flatMap(addable(target, source, _).iterator)
      case other => Vector(other)
    }
