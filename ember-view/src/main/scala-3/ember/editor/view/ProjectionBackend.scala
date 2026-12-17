package ember.editor.view

import ember.editor.core.*

/** The platform half of a [[KeyedProjection]]: what a node's view is, and how an element's view
  * holds the views of its children.
  *
  * `V` is a node's view, `G` the group that holds an element's child views, keyed by [[NodeId]]. In
  * the browser, `V` is a Scala EE UI component and `G` Ember's `KeyedChildren`; on JavaFX, `V` is
  * an FX view and `G` a keyed list of JavaFX nodes. The projection decides '''what''' changes after
  * a commit and in which order; the backend does it on its platform.
  *
  * ==Owned subtrees==
  *
  * A backend may let a view show its element's whole subtree itself, without a view per descendant:
  * on JavaFX, a paragraph is one `TextFlow` whose runs and links are pieces of it, not nodes of
  * their own. Such a view is asked for no group; its descendants are not in the projection's index;
  * and when any of them changes, the projection calls [[refreshSubtree]] on it once, at the end of
  * the commit. In the browser only the view of an opaque element owns its subtree (a section
  * break's line, a note's reference); a backend that owns none says so ([[ownsSubtrees]]), and the
  * projection does not even look for owners there.
  */
trait ProjectionBackend[V, G]:

  /** Creates the view of one node. Its children are not built here: [[attach]] does that, or the
    * view itself in [[refreshSubtree]] if it owns them.
    */
  def create(node: EditorNode): V

  /** Shows a node's new value in its view, or answers `false` when the view cannot show it -- a
    * heading that was a paragraph is another element in the browser. The projection then replaces
    * the view, with its subtree.
    */
  def update(view: V, node: EditorNode): Boolean

  /** Gives an element's view the group that holds its children, and returns it.
    *
    * `items` are the children to show first. `build` and `update` are the projection's: the group
    * calls `build` for a child it has no view for, and `update` for a child whose value changed. A
    * backend whose view cannot hold children throws [[EditorContractViolation]].
    */
  def attach(
      view: V,
      element: ElementNode,
      items: Vector[EditorNode],
      build: EditorNode => V,
      update: (V, EditorNode) => Unit
  ): G

  /** Reconciles a group with the children it should show now: drops the views of keys that left,
    * builds new ones, updates changed ones and puts them in this order.
    */
  def setItems(group: G, items: Vector[EditorNode]): Unit

  /** The view a group holds for a key. */
  def viewIn(group: G, id: NodeId): Option[V]

  /** Moves a view from one group to another, at `index`, keeping the view itself. */
  def transfer(source: G, id: NodeId, destination: G, index: Int): Unit

  /** Applies a text run's splices to its view. `committed` is the run's text after the commit: a
    * view that already shows it (the browser typed it into the DOM first) leaves it alone.
    */
  def splice(view: V, committed: Option[String], splices: Vector[TextSplice]): Unit

  /** Whether any view of this backend may own its subtree. When `false`, [[ownsSubtree]] is never
    * asked.
    */
  def ownsSubtrees: Boolean = false

  /** Whether this view shows its element's subtree itself. */
  def ownsSubtree(view: V): Boolean = false

  /** Shows an owning view's subtree as the document has it now: after it was built, and after a
    * commit that changed it or anything below it.
    */
  def refreshSubtree(view: V, element: ElementNode, document: DocumentRead): Unit = ()

  /** Called at the end of every applied commit with the nodes it changed and all their ancestors,
    * after the views are up to date.
    */
  def applied(changed: collection.Set[NodeId]): Unit = ()
