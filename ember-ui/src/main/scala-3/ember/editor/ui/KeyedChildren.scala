package ember.editor.ui

import com.anjunar.scalaee.ui.browser.HostMutationGuard
import com.anjunar.scalaee.ui.component.{AbstractComponent, AbstractCustomComponent, HostNode, Runtime}
import com.anjunar.scalaee.ui.html.TextComponent

import scala.collection.mutable

/** Keyed physical children: scalajs-ui 1.1.x's `KeyedChildren`, which the projection orders its
  * containers' children with, kept here since Scala EE UI's core has only the keyed `foreach`, a
  * row per key with a holder for its value (Scala EE UI F29). The projection needs what that form
  * does not give: the component of a key, a list set from outside, and the transfer of a component
  * between two groups, which keeps its identity (§15.1).
  *
  * Runtime owns order and lifecycle; this index owns only keys and item data. Updates do not
  * recompose existing components. A throwing user update is not transactional; callers may retry
  * `setItems` with their canonical snapshot. Duplicate keys and guards are checked before any
  * mutation. Components must not be moved out behind this collection's back.
  *
  * The class keeps its name: a virtual component's anchors carry its simple name, and the server's
  * markup of a document (`<!--ui:KeyedChildren:start-->`) stays what 1.x wrote, so that markup
  * served before hydrates.
  */
final class KeyedChildren[K, V, C <: AbstractComponent](
    initial: Seq[V],
    private val key: V => K,
    create: V => C,
    update: (C, V) => Unit
) extends AbstractCustomComponent:
  private final case class Entry(component: C, value: V)
  private val entries      = mutable.HashMap.empty[K, Entry]
  private var initialItems = initial.toVector
  private var updating     = false

  def componentFor(id: K): Option[C] = entries.get(id).map(_.component)

  override def compose(): Unit = reconcile(initialItems, initial = true)

  def setItems(values: Seq[V]): Unit =
    require(!isDisposed, "KeyedChildren is disposed.")
    if !isBound then
      validateKeys(values)
      initialItems = values.toVector
    else reconcile(values.toVector, initial = false)

  private def validateKeys(values: Seq[V]): Vector[K] =
    val keys = values.iterator.map(key).toVector
    require(keys.distinct.size == keys.size, "Duplicate child key.")
    keys

  /** The element the children's nodes are in: the nearest component above with a node of its own.
    */
  private def parentHost: Option[HostNode] =
    var at = parent
    while at.exists(_.isVirtual) do at = at.flatMap(_.parent)
    at.flatMap(_.hostNodeOption)

  private def reconcile(values: Vector[V], initial: Boolean): Unit =
    require(!updating, "Reentrant keyed update.")
    val keys = validateKeys(values)
    if !initial then
      parentHost.foreach(HostMutationGuard.checkWrite)
      children.foreach(_.physicalHosts.foreach(HostMutationGuard.checkRemoval))
    updating = true
    try
      val retained = keys.toSet
      entries.keysIterator.filterNot(retained).toVector.foreach { id =>
        Runtime.unmount(entries(id).component)
        entries.remove(id)
      }
      values.zip(keys).foreach { case (value, id) =>
        entries.get(id) match
          case Some(entry) =>
            if entry.value != value then
              update(entry.component, value)
              entries(id) = Entry(entry.component, value)
          case None =>
            val component = create(value)
            require(
              !component.isVirtual && !component.isInstanceOf[TextComponent],
              "Keyed children require physical element components."
            )
            // Append new hosts, then let Runtime permute the complete child list once.
            Runtime.mount(component, this)
            entries(id) = Entry(component, value)
      }
      if !initial then Runtime.reorderChildren(this, keys.map(id => entries(id).component))
    finally updating = false

  /** Explicit transfer keeps both key indexes and Runtime ownership consistent. */
  def transferTo(id: K, destination: KeyedChildren[K, V, C], index: Int): Unit =
    require(!updating && !destination.updating, "Reentrant keyed transfer.")
    require(destination ne this, "Use setItems to reorder within the same collection.")
    val entry = entries.getOrElse(id, throw new IllegalArgumentException("Unknown child key."))
    require(
      destination.key(entry.value) == id && !destination.entries.contains(id),
      "Destination key is different or already present."
    )
    Runtime.move(entry.component, destination, index)
    entries.remove(id)
    destination.entries(id) = destination.Entry(entry.component, entry.value)

  override protected def onDispose(): Unit =
    entries.clear()
    initialItems = Vector.empty
