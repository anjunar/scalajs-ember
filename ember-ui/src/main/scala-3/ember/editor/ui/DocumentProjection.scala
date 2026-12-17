package ember.editor.ui

import ember.editor.core.*
import ember.editor.html.RenderProfile
import ember.editor.view.{KeyedProjection, ProjectionBackend}
import com.anjunar.scalaee.ui.component.{AbstractComponent, Runtime}

import scala.collection.mutable

/** Projiziert Dokumentaenderungen in den UI-Komponentenbaum.
  *
  * ==Was hier bewusst nicht steht==
  *
  * Kein zweiter Renderer, kein VDOM, kein Scheduler (§2, §15.1). Diese Klasse erzeugt kein einziges
  * DOM-Element und bewegt keines. Sie ordnet Knoten-IDs Komponenten zu und ruft `Runtime`-APIs --
  * Besitz, Einfuegen, Verschieben und Entfernen gehoeren ausschliesslich UI.
  *
  * ==The algorithm is not here either==
  *
  * Since 2.1 (FX3 of docs/JAVAFX-PLAN.md) the order of a commit -- new containers, transfers, text
  * splices, reorders, updates, view replacements, forgetting -- is [[KeyedProjection]]'s, in the
  * cross module `ember-view`, so that the JavaFX view runs the same steps on JavaFX nodes. This
  * class is its browser backend: a node's view is the component its [[NodeView]] creates, an
  * element's children are a [[KeyedChildren]] group, keyed on [[NodeId]], whose order the runtime
  * reconciles (`Runtime.reorderChildren`), and a move between groups is `transferTo`, which keeps
  * both key indexes consistent (UI_CORE_INTEGRATION.md). The group is the one of scalajs-ui 1.1.x;
  * Scala EE UI has only the keyed `foreach`, so Ember keeps it itself.
  *
  * ==Der Aufbau ist eine einzige Rekursion==
  *
  * The projection creates a component and hands a container its group '''before''' the mount. The
  * group composes while the container does and builds its children then. So the whole tree comes
  * into being in one pass, in document order, and every child lands exactly where it belongs.
  *
  * A text splice writes `CharacterData.replaceData` for the changed range, a `setText` the whole
  * run. On a long paragraph that is the difference §15.1 is about; [[KeyedProjection]] applies the
  * splices before the reorder for that reason.
  */
final class DocumentProjection private[ui] (
    support: ViewSupport,
    profile: RenderProfile
):

  private type Group = KeyedChildren[NodeId, EditorNode, AbstractComponent]

  private val main                             = new Backend(None)
  private val engine                           = new KeyedProjection[AbstractComponent, Group](main)
  private var rootComponent: AbstractComponent = null
  main.engine = engine

  // The stories shown apart from the root's tree, each through a projection of its own over the same
  // commits: a note's text listed after the body (WL6). Its root's view is the caller's container,
  // which the caller places.
  private val stories =
    mutable.LinkedHashMap.empty[NodeId, KeyedProjection[AbstractComponent, Group]]

  /** Die Komponente zu einer Knoten-ID, sofern projiziert. */
  def componentFor(nodeId: NodeId): Option[AbstractComponent] =
    engine.viewFor(nodeId).orElse(stories.valuesIterator.flatMap(_.viewFor(nodeId)).nextOption())

  /** Every component of a node: the one of the root's tree, then a story's (a note's reference in
    * its paragraph and its text after the body).
    */
  def componentsFor(nodeId: NodeId): Vector[AbstractComponent] =
    engine.viewFor(nodeId).toVector ++ stories.valuesIterator.flatMap(_.viewFor(nodeId))

  def size: Int = engine.size

  /** The roots of the stories shown apart, in the order they were mounted. */
  def storyRoots: Vector[NodeId] = stories.keys.toVector

  /** Builds the views of a story apart from the root's tree: `at`'s subtree, with `root()` as the
    * view of `at` itself, holding its children. The caller places it, and takes it down with
    * [[unmountStory]]. The views follow every commit from then on. `None` if the document has no
    * such node; the views already built if the story is shown.
    */
  private[ui] def mountStory(
      document: Document,
      at: NodeId,
      root: () => AbstractComponent
  ): Option[AbstractComponent] =
    stories.get(at).flatMap(_.viewFor(at)).orElse {
      document.node(at).map { _ =>
        val backend = new Backend(Some(at -> root))
        val story   = new KeyedProjection[AbstractComponent, Group](backend)
        backend.engine = story
        val view = story.mount(document, Some(at))
        stories.update(at, story)
        view
      }
    }

  /** Takes a story's views down: its root's view is unmounted. */
  private[ui] def unmountStory(at: NodeId): Unit =
    stories.remove(at).foreach { story =>
      story
        .viewFor(at)
        .foreach(view => if view.isBound && !view.isDisposed then Runtime.unmount(view))
      story.clear()
    }

  /** Brings the views of nodes up to date without a change: data they show from elsewhere. */
  private[ui] def refresh(nodes: Iterable[NodeId]): Unit =
    engine.refresh(nodes)
    stories.valuesIterator.foreach(_.refresh(nodes))

  /** Baut die erste Ansicht auf. `place` montiert die Wurzel: als Wurzel eines Baums oder unter
    * einer Komponente. Was 1.x der Cursor sagte, sagt jetzt der Ort, an dem montiert wird.
    */
  private[ui] def mount(document: Document)(
      place: AbstractComponent => AbstractComponent
  ): AbstractComponent =
    rootComponent = place(engine.mount(document))
    rootComponent

  private[ui] def unmount(): Unit =
    // Der Elternknoten darf denselben Baum abgeraeumt haben -- eine Ansicht, die in einer
    // Komponente haengt, wird mit ihr entsorgt. Ein zweiter Aufruf ist deshalb kein Fehler.
    if rootComponent != null && !rootComponent.isDisposed then Runtime.unmount(rootComponent)
    stories.keys.toVector.foreach(unmountStory)
    engine.clear()
    rootComponent = null

  /** Traegt einen Commit nach: in den Baum der Wurzel und in jede Geschichte, die nicht mehr fehlt.
    */
  private[ui] def apply(commit: Commit): Unit =
    engine.apply(commit)
    stories.foreach { (at, story) =>
      if commit.current.document.contains(at) then story.apply(commit)
    }

  /** Rebuilds one node's view from the current document (§15.4).
    *
    * "Der Controller prueft den betroffenen Besitzbereich und importiert entweder ein zulaessiges
    * Fragment oder laesst UI diesen Bereich aus dem gueltigen State neu aufbauen." This is the
    * second half of that sentence, and the reason it is here rather than in the browser module:
    * rebuilding means unmounting and remounting through the runtime, and §15.1 gives that to the
    * projection alone. A repair that wrote `innerHTML` is ruled out in the same section.
    */
  private[ui] def rebuild(nodeId: NodeId): Boolean = engine.rebuild(nodeId)

  /** Scan backwards to the last visible leaf. Empty runs and inline wrappers must not hide an
    * earlier break; normal typing stops at the final nonempty run.
    */
  private def terminalLine(
      engine: KeyedProjection[AbstractComponent, Group],
      id: NodeId
  ): Option[Boolean] =
    engine.document.flatMap(_.node(id)) match
      case Some(text: TextNode) =>
        Option.when(text.text.nonEmpty)(text.text.endsWith("\n"))
      case Some(element: ElementNode) =>
        element.children.reverseIterator.map(terminalLine(engine, _)).collectFirst {
          case Some(value) =>
            value
        }
      case Some(_) =>
        engine.viewFor(id) match
          case Some(element: ContainerElement) if element.tagName == "br"   => Some(true)
          case Some(element: ContainerElement) if element.tagName == "span" => None
          case _                                                            => Some(false)
      case _ => None

  /** The browser half of the projection: components, [[KeyedChildren]] groups, DOM splices. A
    * story's has its root's view from the caller.
    */
  private final class Backend(root: Option[(NodeId, () => AbstractComponent)])
      extends ProjectionBackend[AbstractComponent, Group]:

    var engine: KeyedProjection[AbstractComponent, Group] = null

    // The document the engine is bringing the views to: set before it builds or updates a view.
    private def current: DocumentRead =
      engine.document.getOrElse(
        throw EditorContractViolation("The projection builds a view before it has a document.")
      )

    def create(node: EditorNode): AbstractComponent = root match
      case Some((id, made)) if id == node.id => made()
      case _                                 => support.create(node, current, profile)

    def update(view: AbstractComponent, node: EditorNode): Boolean =
      root match
        case Some((id, _)) if id == node.id => true
        case _                              => support.update(view, node, current, profile)

    /** `create` und `update` greifen auf denselben Index zu wie die Projektion -- darueber findet
      * ein spaeteres `transferTo` seine Komponenten wieder.
      */
    def attach(
        view: AbstractComponent,
        element: ElementNode,
        items: Vector[EditorNode],
        build: EditorNode => AbstractComponent,
        update: (AbstractComponent, EditorNode) => Unit
    ): Group =
      view match
        case container: ContainerElement =>
          val group = new KeyedChildren[NodeId, EditorNode, AbstractComponent](
            items,
            _.id,
            build,
            update
          )
          container.attach(group)
          container.setCaretProbe(() => terminalLine(engine, element.id).getOrElse(true))
          group
        case _ =>
          throw EditorContractViolation(
            s"`${element.id.value}` hat Kinder, seine NodeView liefert aber keinen Container. " +
              "Ein Knoten mit Kindern braucht ein Element, an dem sie haengen koennen (§15.1)."
          )

    /** An opaque element's view may show its subtree itself ([[OpaqueElement]], D-WL170): then no
      * group is attached and its descendants have no views.
      */
    override def ownsSubtrees: Boolean = true

    override def ownsSubtree(view: AbstractComponent): Boolean = view.isInstanceOf[OpaqueElement]

    override def refreshSubtree(
        view: AbstractComponent,
        element: ElementNode,
        document: DocumentRead
    ): Unit = view match
      case opaque: OpaqueElement => opaque.showSubtree(element, document)
      case _                     => ()

    def setItems(group: Group, items: Vector[EditorNode]): Unit = group.setItems(items)

    def viewIn(group: Group, id: NodeId): Option[AbstractComponent] = group.componentFor(id)

    def transfer(source: Group, id: NodeId, destination: Group, index: Int): Unit =
      source.transferTo(id, destination, index)

    /** Applies text splices -- unless the DOM is already showing the result.
      *
      * ==Why that case exists at all==
      *
      * Because a native input is read '''out of''' the DOM (§15.2): the browser typed the character
      * first, the controller noticed on `input`, and the transaction that follows only brings the
      * model up to date. By the time the commit arrives, the text node already contains what the
      * splice would insert -- and applying it would insert it a second time.
      *
      * A browser test found it as `aababc` after typing `abc`.
      *
      * The comparison is against the '''committed''' text, so an ordinary edit is unaffected: there
      * the component still holds the previous string and the splice is exactly what is needed. This
      * is the same no-op contract §15.1 asks for on unchanged nodes, one level up.
      */
    def splice(
        view: AbstractComponent,
        committed: Option[String],
        splices: Vector[TextSplice]
    ): Unit =
      view match
        case run: TextRunElement =>
          if !committed.contains(run.text) then
            splices.foreach(splice =>
              run.spliceText(splice.start, splice.deleteCount, splice.inserted)
            )
        case _ => ()

    /** A render-only BR gives an empty block or a trailing newline its line box; every changed
      * block and its ancestors check whether they need one now.
      */
    override def applied(changed: collection.Set[NodeId]): Unit =
      changed.foreach { id =>
        engine.viewFor(id).collect { case container: ContainerElement =>
          container.refreshCaretPlaceholder()
        }
      }
