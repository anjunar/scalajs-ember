package ember.editor.fx

import ember.editor.core.*

import scala.collection.mutable

/** The child views of one [[FxContainerView]], keyed by [[NodeId]]: the JavaFX counterpart of
  * `ember-ui`'s `KeyedChildren`.
  *
  * [[setItems]] reconciles by key: a key that left loses its view, a new key gets one from the
  * projection's `build`, a key whose node changed is updated, and the container's children are put
  * in the new order touching only the part that differs. [[transferTo]] moves a view to another
  * container and keeps it, which is how a move keeps a block's `TextFlow` and its layout.
  */
final class FxKeyedChildren private[fx] (
    val owner: FxContainerView,
    build: EditorNode => FxView,
    update: (FxView, EditorNode) => Unit
):

  private final case class Entry(view: FxView, value: EditorNode)

  private val entries  = mutable.HashMap.empty[NodeId, Entry]
  private var order    = Vector.empty[NodeId]
  private var updating = false

  /** The view this group holds for a key. */
  def viewFor(id: NodeId): Option[FxView] = entries.get(id).map(_.view)

  /** The views in document order. */
  def views: Vector[FxView] = order.map(entries(_).view)

  def setItems(items: Vector[EditorNode]): Unit =
    require(!updating, "Reentrant keyed update.")
    val keys = items.map(_.id)
    require(keys.distinct.length == keys.length, "Duplicate child key.")
    updating = true
    try
      val retained = keys.toSet
      entries.keysIterator.filterNot(retained).toVector.foreach(entries.remove)
      items.foreach { item =>
        entries.get(item.id) match
          case Some(entry) =>
            if entry.value != item then
              update(entry.view, item)
              entries(item.id) = Entry(entry.view, item)
          case None =>
            entries(item.id) = Entry(build(item), item)
      }
      order = keys
      place()
    finally updating = false

  def transferTo(id: NodeId, destination: FxKeyedChildren, index: Int): Unit =
    require(!updating && !destination.updating, "Reentrant keyed transfer.")
    require(destination ne this, "Use setItems to reorder within the same group.")
    val entry = entries.getOrElse(id, throw new IllegalArgumentException("Unknown child key."))
    require(!destination.entries.contains(id), "The destination holds this key already.")
    entries.remove(id)
    order = order.filterNot(_ == id)
    owner.children.remove(entry.view.node)
    val at = math.max(0, math.min(index, destination.order.length))
    destination.entries(id) = destination.Entry(entry.view, entry.value)
    destination.order = destination.order.patch(at, Seq(id), 0)
    destination.owner.children.add(math.min(at, destination.owner.children.size), entry.view.node)
    owner.place(views)
    destination.owner.place(destination.views)

  private def place(): Unit =
    FxTextBlock.place(owner.children, order.map(entries(_).view.node))
    owner.place(views)
