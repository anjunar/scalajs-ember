package ember.editor.view

import ember.editor.core.*

import scala.collection.mutable

/** Projects document changes onto views, keyed by [[NodeId]], on any platform.
  *
  * This is the algorithm of Ember's browser projection (`DocumentProjection`, architecture §15.1)
  * without the browser: which views to build, move, splice, reorder, update, replace and forget
  * after a commit, and in which order. The [[ProjectionBackend]] does each step on its platform:
  * Scala EE UI components in the browser, JavaFX nodes on the desktop.
  *
  * ==What is deliberately not here==
  *
  * No second renderer, no virtual tree, no scheduler. The index is "a mapping, not a second
  * ownership list" (§15.1): it says which view belongs to which ID, not who owns it. Inserting,
  * moving and removing are the backend's.
  *
  * ==Building is one recursion==
  *
  * [[build]] creates a view and hands an element's view its group at once. The group builds the
  * children with [[build]] again -- in the browser while the container composes, on JavaFX straight
  * away -- so the whole tree comes into being in one pass, in document order.
  *
  * ==The order of a commit==
  *
  *   1. Mount the containers created in this commit, so that a transfer has a destination.
  *   1. Transfer moved nodes between groups. '''Before''' the reorder, or the destination would see
  *      the node as new and build it a second time.
  *   1. Apply text splices. Before the reorder, so that the group's comparison afterwards finds no
  *      difference left and does not write the whole text again.
  *   1. Reorder the changed child lists.
  *   1. Update the changed nodes; replace a view that cannot show its node any more.
  *   1. Forget removed nodes -- '''last''', because a removed container is the source of the nodes
  *      that are just leaving it.
  *   1. Refresh the owners of changed subtrees ([[ProjectionBackend.ownsSubtree]]).
  *   1. Refresh what the session's derived indexes invalidated ([[Commit.invalidated]]) with the
  *      inline content of each block, a node without a view through the view that owns it, then
  *      tell the backend which nodes changed.
  *
  * Step 3 looks like a detour and is the point of it: a splice writes the changed range, a full
  * update the whole run, and on a long paragraph that is the difference §15.1 is about.
  */
final class KeyedProjection[V, G](backend: ProjectionBackend[V, G]):

  private val views  = mutable.HashMap.empty[NodeId, V]
  private val groups = mutable.HashMap.empty[NodeId, G]

  /** Nodes arriving from another parent in the commit being applied. Empty outside one. */
  private var incoming          = Set.empty[NodeId]
  private var current: Document = null

  /** The view of a node, if it is projected. A descendant of an owning view has none. */
  def viewFor(nodeId: NodeId): Option[V] = views.get(nodeId)

  /** How many nodes have a view. */
  def size: Int = views.size

  /** The document the views show, after [[mount]] and until [[clear]]. */
  def document: Option[Document] = Option(current)

  /** Builds the views of a document's subtree at `at` -- the whole document by default -- and
    * returns the view of `at`. Placing it -- as the root of a tree, or under a parent -- is the
    * caller's.
    *
    * A node other than the root is for a view of one story: a header or a note shown in its own
    * area (XT-WL2 of docs/WORD-LEVEL-PLAN.md). Its view has no group above it, like the root's, so
    * a commit that changes its type is a replacement of the whole view and belongs to the caller.
    */
  def mount(document: Document, at: Option[NodeId] = None): V =
    val node = at match
      case None     => document.root
      case Some(id) =>
        document
          .node(id)
          .getOrElse(throw EditorContractViolation(s"`${id.value}` is not in the document."))
    current = document
    build(node)

  /** Brings the views of the given nodes up to date without a change set (XT-WL2).
    *
    * For data a view shows that is not in the node itself: a style that hundreds of paragraphs
    * resolve, a list number. Each view is updated with its node's current value -- a backend that
    * shows such data reads it again there -- and replaced if it cannot show it; an owning view also
    * refreshes its subtree. Nodes without a view are skipped.
    */
  def refresh(nodes: Iterable[NodeId]): Unit =
    if current != null then
      nodes.foreach { id =>
        updateView(id)
        if backend.ownsSubtrees then
          views.get(id).filter(backend.ownsSubtree).foreach { view =>
            current.node(id).collect { case element: ElementNode => element }.foreach { element =>
              backend.refreshSubtree(view, element, current)
            }
          }
      }

  /** The inline content of a block: its runs and atoms, and what inline elements hold, down to the
    * next block or opaque element. Those show what is theirs and are named on their own where their
    * derived data changed.
    */
  private def inlineContentOf(id: NodeId): Iterator[NodeId] =
    current.childrenOf(id).iterator.flatMap { child =>
      current.node(child) match
        case Some(_: OpaqueElementNode) => Iterator.single(child)
        case Some(_: InlineElementNode) => Iterator.single(child) ++ inlineContentOf(child)
        case Some(_: ElementNode)       => Iterator.empty
        case Some(_)                    => Iterator.single(child)
        case None                       => Iterator.empty
    }

  /** The nearest ancestor of a node that has a view owning its subtree, with that view. */
  private def ownerOf(id: NodeId): Option[(NodeId, V)] =
    var parent = current.parentOf(id)
    var found  = Option.empty[(NodeId, V)]
    while found.isEmpty && parent.nonEmpty do
      val at = parent.get
      views.get(at) match
        case Some(view) =>
          found = Some(at -> view)
          parent = None
        case None => parent = current.parentOf(at)
    found.filter((_, view) => backend.ownsSubtree(view))

  /** Forgets every view. Taking the root's view down is the caller's, as placing it was. */
  def clear(): Unit =
    views.clear()
    groups.clear()
    current = null

  /** Brings the views up to a commit. */
  def apply(commit: Commit): Unit =
    current = commit.current.document
    val changes = commit.changes

    // Nodes that keep their view and change parent. Every group built during this commit has to
    // leave them alone -- see `mountNewContainers`.
    incoming = changes.moved.filter(views.contains)

    try
      mountNewContainers(changes)
      changes.moved.foreach(transfer)
      changes.textSplices.foreach(applySplices)
      (changes.childListChanged ++ changes.moved.flatMap(current.parentOf)).foreach(reorder)
      changes.updated.foreach(updateView)
      // Last, not first. A removed container is exactly where departing children come from --
      // unlinking moves the runs out of the link and removes it in the same commit. Dropping its
      // group from the index beforehand would leave `transfer` without a source, and the
      // destination group would build the runs afresh. The groups themselves are cleared by their
      // parent's reorder either way; this only tidies the index.
      forget(changes.removed)
      // Snapshot restores can report a changed leaf without touchedAncestors. Follow parent links
      // as well; never scan unrelated blocks on each edit.
      val touched = mutable.HashSet.from(changes.changedNodes ++ changes.touchedAncestors)
      changes.changedNodes.foreach { id =>
        var parent = current.parentOf(id)
        while parent.nonEmpty do
          touched += parent.get
          parent = current.parentOf(parent.get)
      }
      if backend.ownsSubtrees then
        touched.foreach { id =>
          views.get(id).filter(backend.ownsSubtree).foreach { view =>
            current.node(id).collect { case element: ElementNode => element }.foreach { element =>
              backend.refreshSubtree(view, element, current)
            }
          }
        }
      // What a derived index changed without a change of the node (Commit.invalidated): a style
      // that hundreds of blocks resolve, a list label (XT-WL2). A block's runs show its style too,
      // so they are brought up to date with it, also where the block itself changed (a new style
      // is a change of the block and of how its runs look); what the change set updated or created
      // is up to date already.
      val derived = commit.invalidated.filter(current.contains)
      if derived.nonEmpty then
        val shown = derived.flatMap(id => Iterator.single(id) ++ inlineContentOf(id))
        refresh(shown -- changes.updated -- changes.created)
        // A node without a view of its own is shown by the view that owns its subtree: a note's
        // number in a JavaFX paragraph is drawn by the paragraph's text block (WL6).
        if backend.ownsSubtrees then
          shown
            .filterNot(views.contains)
            .flatMap(ownerOf)
            .filterNot((owner, _) => shown.contains(owner))
            .toMap
            .foreach { (owner, view) =>
              current.node(owner).collect { case element: ElementNode => element }.foreach {
                element => backend.refreshSubtree(view, element, current)
              }
            }
        shown.foreach { id =>
          touched += id
          var parent = current.parentOf(id)
          while parent.nonEmpty && !touched(parent.get) do
            touched += parent.get
            parent = current.parentOf(parent.get)
        }
      backend.applied(touched)
    finally incoming = Set.empty

  /** Replaces one node's view, with its subtree, from the current document (§15.4).
    *
    * For a caller that found the platform's view of a node changed behind the projection's back.
    * `false` if the node has no view. The root has no group above it and cannot be replaced this
    * way: that is a replacement of the whole view and belongs to whoever owns it.
    */
  def rebuild(nodeId: NodeId): Boolean =
    if current == null then false
    else
      current.node(nodeId) match
        case Some(node) if views.contains(nodeId) =>
          replaceView(nodeId, node)
          true
        case _ => false

  /** Mounts the containers created in this commit, before anything is transferred.
    *
    * ==The problem this solves==
    *
    * Wrapping a paragraph in a list is three changes at once: a list is created, an item is
    * created, and the paragraph moves into the item. A transfer needs the destination group to
    * exist -- and it does not, because the item is built by its parent's reorder, which runs
    * afterwards. Left to the plain order, the reorder drops the paragraph from the old group and
    * the new item's group builds a fresh one. §15.1's "a move keeps the node's identity" would hold
    * for every move except the most common one in a list.
    *
    * ==What happens instead==
    *
    * The new containers are built first, with two adjustments that make it safe:
    *
    *   - The item list handed to the parent group still contains the nodes that are on their way
    *     out. Without them the parent group would drop their views before anything could be
    *     transferred.
    *   - The new containers' own groups are built '''without''' the arriving nodes ([[build]]
    *     consults `incoming`). Otherwise the item's group would build a second paragraph a moment
    *     before the real one arrives.
    *
    * Afterwards the transfer finds a destination, and the closing reorder puts everything in
    * document order. The intermediate arrangement exists for the length of one synchronous commit.
    */
  private def mountNewContainers(changes: ChangeSet): Unit =
    changes.created
      .flatMap(current.parentOf)
      .foreach { parentId =>
        groups.get(parentId).foreach { group =>
          val settled = current.childrenOf(parentId)
          val leaving = incoming.toVector
            .filter(id => backend.viewIn(group, id).isDefined && !settled.contains(id))

          backend.setItems(
            group,
            (settled.filterNot(incoming.contains) ++ leaving).flatMap(current.node)
          )
        }
      }

  /** Creates a node's view and, unless the view owns its subtree, its group.
    *
    * Places nothing: the caller does that -- the owner of the projection for the root, the parent's
    * group otherwise.
    */
  private def build(node: EditorNode): V =
    val view = backend.create(node)
    views.update(node.id, view)
    node match
      case element: ElementNode =>
        if backend.ownsSubtrees && backend.ownsSubtree(view) then
          backend.refreshSubtree(view, element, current)
        else
          // Without `incoming`, a group built during a commit would create its own copy of a node
          // whose view is still shown elsewhere, moments before `transfer` brings the real one
          // over. See `mountNewContainers`.
          val group = backend.attach(
            view,
            element,
            element.children.filterNot(incoming.contains).flatMap(current.node),
            build,
            (child, value) => backend.update(child, value): Unit
          )
          groups.update(element.id, group)
      case _ => ()
    view

  private def forget(removed: Set[NodeId]): Unit =
    removed.foreach { nodeId =>
      views.remove(nodeId)
      groups.remove(nodeId)
    }

  /** §15.1: a move keeps the view. */
  private def transfer(nodeId: NodeId): Unit =
    for
      parentId    <- current.parentOf(nodeId)
      destination <- groups.get(parentId)
      source      <- groups.values.find(backend.viewIn(_, nodeId).isDefined)
      wanted = current.childrenOf(parentId).indexOf(nodeId)
      if wanted >= 0 && !(source.asInstanceOf[AnyRef] eq destination.asInstanceOf[AnyRef])
    do
      // The destination may still be missing the siblings that arrive later in this commit, so
      // the document index can be past its end. The closing reorder puts everything right.
      val room = current.childrenOf(parentId).count(backend.viewIn(destination, _).isDefined)
      backend.transfer(source, nodeId, destination, math.min(wanted, room))

  private def applySplices(entry: (NodeId, Vector[TextSplice])): Unit =
    val (nodeId, splices) = entry
    views.get(nodeId).foreach { view =>
      backend.splice(
        view,
        current.node(nodeId).collect { case text: TextNode => text.text },
        splices
      )
    }

  private def reorder(parentId: NodeId): Unit =
    for
      group <- groups.get(parentId)
      _     <- current.node(parentId)
    do backend.setItems(group, current.childrenOf(parentId).flatMap(current.node))

  private def updateView(nodeId: NodeId): Unit =
    for
      view <- views.get(nodeId)
      node <- current.node(nodeId)
    do if !backend.update(view, node) then replaceView(nodeId, node)

  /** Rebuilds the one node whose view no longer fits.
    *
    * §15.1: "a node that changes its type under the same ID is an explicit view replacement." A
    * heading that was a paragraph is exactly that -- the ID and the children stay, the view does
    * not.
    *
    * ==Two passes over the group, and why==
    *
    * A keyed group reconciles by key, so a key it already knows is updated, never rebuilt -- which
    * is the point of it and the reason unchanged siblings survive. So the node is taken out of the
    * item list (the group drops its view and forgets the key) and put back (the group builds it
    * afresh, at its position). The siblings are moved, not rebuilt.
    *
    * The subtree below goes with it. That is what a replacement means, and §15.1 says it needs
    * selection restoration.
    */
  private def replaceView(nodeId: NodeId, node: EditorNode): Unit =
    current.parentOf(nodeId).flatMap(parentId => groups.get(parentId).map(parentId -> _)) match
      case Some((parentId, group)) =>
        val children = current.childrenOf(parentId).flatMap(current.node)
        backend.setItems(group, children.filterNot(_.id == nodeId))
        forget(subtreeOf(nodeId))
        backend.setItems(group, children)
      case None =>
        // The root has no group above it. Replacing it is a remount of everything, which is a
        // decision for whoever owns the view -- not something a commit should do silently.
        throw EditorContractViolation(
          s"Die Wurzel `${nodeId.value}` hat ihre Art gewechselt. Das ist eine Ersetzung der " +
            "ganzen Ansicht und keine Aktualisierung (§15.1)."
        )

  /** A node and everything under it, as far as the document knows it. */
  private def subtreeOf(nodeId: NodeId): Set[NodeId] =
    current.node(nodeId) match
      case Some(element: ElementNode) =>
        element.children.foldLeft(Set(nodeId))((all, child) => all ++ subtreeOf(child))
      case _ => Set(nodeId)
