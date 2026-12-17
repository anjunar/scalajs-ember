package ember.editor.browser

import ember.editor.core.*
import ember.editor.ui.{ContainerElement, ProjectedView, RunBody, TextRunElement}
import com.anjunar.scalaee.ui.browser.DomNodes
import org.scalajs.dom

import scala.scalajs.js

/** The explicit mapping table between model points and DOM positions (§11).
  *
  * ==Why a table and not a count==
  *
  * §11 names the problem and the remedy in one sentence: "Bei DOM-Elementoffsets zaehlen DOM-Kinder
  * einschliesslich Renderhilfen anders als Dokumentkinder; die explizite Mapping-Tabelle loest dies
  * auf." The DOM below a container holds things the document has no word for -- the runtime's
  * keyed-group comment anchors, the inner `<code>` of a code block, a placeholder `<br>`. Counting
  * DOM children and calling the result a child offset is wrong by a different amount for every
  * node.
  *
  * So nothing here counts DOM children. Every offset is derived from where the hosts of the
  * document's own children actually are, and every lookup goes through the projection -- the one
  * thing that knows.
  *
  * ==Why it asks the projection and not an attribute==
  *
  * `data-ember-node` is a decision of the render profile (§19.1) and belongs to whoever wrote the
  * semantics. A port that parsed it would work for those semantics only, and would keep working,
  * wrongly, when a profile stopped emitting it. [[ProjectedView.componentFor]] is the same index
  * the projection uses to move and update nodes; there is no second one.
  *
  * ==A node in several places==
  *
  * In the page view a node may be shown by several elements ([[ProjectedView.componentsFor]]): a
  * paragraph across a page edge by a part on each page, a run in it by a piece in each part, each
  * piece with the range of the run's text it shows (docs/WORD-LEVEL-PLAN.md, C-WL11). An offset at
  * the edge is then two places, the end of the one piece and the start of the next, and the point's
  * affinity says which: `Before` the end of the last line on the page, `After` the start of the
  * first line on the next (F-WL2-3). Read back, offset 0 of a piece that does not begin its run is
  * `After`, any other place `Before`. In the continuous view every node has one element, and this
  * is what it always was.
  */
final class DomPositionMap(view: ProjectedView, scope: BrowserScope):

  // -----------------------------------------------------------------------------------------
  // Model -> DOM
  // -----------------------------------------------------------------------------------------

  /** Where a model point sits in the DOM.
    *
    * | Punkt                      | DOM-Position                                                      |
    * |:---------------------------|:------------------------------------------------------------------|
    * | `Text(run, o)`             | der Textknoten des Laufs, Offset `o` -- beide messen UTF-16 (§11) |
    * | `Children(p, i)`, `i < n`  | im Inhaltselement von `p`, vor dem Host des `i`-ten Kindes        |
    * | `Children(p, n)`           | ebenda, hinter dem Host des letzten Kindes                        |
    * | `Children(p, 0)`, `p` leer | ebenda, Offset 0 -- kein Dokumentkind steht davor                 |
    */
  def toDom(point: Point, document: DocumentRead): Either[PositionProblem, DomPosition] =
    point match
      case Point.Text(id, offset, affinity) =>
        document.node(id) match
          case None                 => Left(PositionProblem.NoSuchNode(id))
          case Some(_: AtomNode)    => Left(PositionProblem.InsideAtom(id))
          case Some(text: TextNode) =>
            textPositionOf(id, offset.max(0).min(text.text.length), affinity)
          case Some(_) =>
            // A text point on a node without text. The document validator rejects it, so getting
            // here means someone assembled a point by hand.
            Left(PositionProblem.Unowned)

      case Point.Children(id, offset, _) =>
        document.node(id) match
          case None                       => Left(PositionProblem.NoSuchNode(id))
          case Some(_: AtomNode)          => Left(PositionProblem.InsideAtom(id))
          case Some(element: ElementNode) =>
            contentElementOf(id).flatMap { container =>
              val children = element.children
              val wanted   = offset.max(0).min(children.length)

              if children.isEmpty then Right(DomPosition(container, 0))
              else if wanted < children.length then
                hostOf(children(wanted)).flatMap(child => placeOf(child, behind = false))
              else
                hostsOf(children.last).lastOption match
                  case Some(child) => placeOf(child, behind = true)
                  case None        => Left(PositionProblem.NotProjected(children.last))
            }
          case Some(_) => Left(PositionProblem.Unowned)

  // -----------------------------------------------------------------------------------------
  // DOM -> Model
  // -----------------------------------------------------------------------------------------

  /** Which model point a DOM position means.
    *
    * A DOM position can name things the document has no word for: the inside of a mark chain, a
    * comment anchor, the `<code>` of a code block, a spot inside an atom. Each of them belongs to
    * exactly one document node, and [[nodeAt]] finds it.
    */
  def toPoint(position: DomPosition, document: DocumentRead): Either[PositionProblem, Point] =
    if !scope.contains(position.node) then Left(PositionProblem.OutsideHost)
    else
      nodeAt(position.node, document) match
        case None     => aroundRoot(position, document).toRight(PositionProblem.Unowned)
        case Some(id) =>
          document.node(id) match
            case None => Left(PositionProblem.NoSuchNode(id))

            // §11 and P21's acceptance: "Native Inputs innerhalb Atom-Views werden nicht als
            // Editortext behandelt." A position inside an atom is a position around it, in its
            // parent -- never an offset into whatever the atom happens to render.
            case Some(_: AtomNode) => boundaryAround(id, position, document)

            case Some(text: TextNode) =>
              pieceAround(id, position.node) match
                case None                        => Right(Point.textBefore(id, 0))
                case Some((run, start, wrapper)) =>
                  val local =
                    bodyOf(run, wrapper) match
                      case Some(body) => body.offsetOf(position.node, position.offset)
                      case None       =>
                        if DomKinds.isText(position.node) then
                          position.offset.max(0).min(DomKinds.extentOf(position.node))
                        // An element position in the run's wrapper or mark chain. The chain holds
                        // exactly one text node, so offset 0 is before it and anything else behind
                        // it.
                        else if position.offset == 0 then 0
                        else run.text.length
                  val offset = (start + local).min(text.text.length)
                  // The start of a piece that does not begin its run is the place after a page
                  // edge (F-WL2-3).
                  Right(
                    if local == 0 && start > 0 then Point.textAfter(id, offset)
                    else Point.textBefore(id, offset)
                  )

            case Some(element: ElementNode) =>
              if DomKinds.isText(position.node) then
                // Text sitting directly in a container is not something the projection writes.
                // It is a native insertion, and the boundary in front of it is the honest
                // answer -- P22 imports the text itself.
                childBoundaryBefore(element, position.node, id)
              else
                Right(
                  Point.childrenBefore(
                    id,
                    documentOffsetIn(element, position.node, position.offset)
                  )
                )

            case Some(_) => Left(PositionProblem.Unowned)

  /** The document node that owns a DOM node, found by descending the document, not the DOM.
    *
    * ==Why downwards==
    *
    * Walking up and asking "is this element a node host?" needs a DOM-to-node index, and that index
    * would be a second ownership list -- what §15.1 rules out for the projection, and no better
    * here. Descending asks only what the DOM already answers: `Node.contains`. Each step takes the
    * one child one of whose hosts contains the target; when none does, the target belongs to the
    * node reached, because it sits in that node's own markup. A mark chain, an inner tag and a
    * group anchor are exactly that.
    */
  def nodeAt(target: dom.Node, document: DocumentRead): Option[NodeId] =
    if !scope.contains(target) then None
    else
      val roots = hostsOf(document.rootId)
      if !roots.exists(root => (root eq target) || root.contains(target)) then None
      else
        // A story shown apart from the root's tree (a note, a header) is looked up from its root:
        // the innermost whose elements hold the target.
        def holds(id: NodeId) =
          document.contains(id) && hostsOf(id).exists(host =>
            (host eq target) || host.contains(target)
          )
        var current = view.storyRoots.filter(holds).lastOption.getOrElse(document.rootId)
        var settled = false
        while !settled do
          val next = childrenOf(current, document).find { child =>
            hostsOf(child).exists(host => (host eq target) || host.contains(target))
          }
          next match
            case Some(child) => current = child
            case None        => settled = true
        Some(current)

  /** The atom whose markup a DOM node sits in, if any.
    *
    * §15.2 requires this before any input is processed: "native Inputs/Textareas in Atom-Views,
    * unmanaged Bereiche und verschachtelte Editoren gehoeren nicht automatisch zum aeusseren
    * Editor." A caret in a control an atom renders is that control's caret. The document has a
    * position for the atom -- the boundary in its parent -- but nobody may claim the user went
    * there because a native field took focus.
    *
    * A position anchored on the atom element itself counts as inside it: a DOM position with the
    * atom as container addresses its children, not its place among siblings.
    */
  def atomAround(target: dom.Node, document: DocumentRead): Option[NodeId] =
    nodeAt(target, document).filter(id => document.node(id).exists(_.isInstanceOf[AtomNode]))

  /** The host element of a projected node: the first, where it has several. */
  def hostOf(id: NodeId): Either[PositionProblem, dom.Element] =
    hostsOf(id).headOption.toRight(PositionProblem.NotProjected(id))

  /** Every host element of a projected node, in document order: one in the continuous view. */
  def hostsOf(id: NodeId): Vector[dom.Element] =
    view.componentsFor(id).flatMap(elementOf)

  // -----------------------------------------------------------------------------------------
  // Die Stellen, an denen die Renderhilfen auffallen
  // -----------------------------------------------------------------------------------------

  private def elementOf(component: com.anjunar.scalaee.ui.component.AbstractComponent) =
    if !component.isBound then None
    else
      component.hostNodeOption
        .flatMap(DomNodes.option)
        .flatMap(DomKinds.asElement)
        .filter(scope.contains)

  /** The element that really holds a container's children.
    *
    * For a code block that is the `<code>` and not the `<pre>`. The component knows; asking it is
    * the difference between a table and a guess.
    */
  private def contentElementOf(id: NodeId): Either[PositionProblem, dom.Element] =
    view.componentsFor(id).collectFirst {
      case found: ContainerElement if found.isBound => found
    } match
      case Some(container) =>
        DomNodes.option(container.contentHost).flatMap(DomKinds.asElement) match
          case Some(element) => Right(element)
          case None          => Left(PositionProblem.NotProjected(id))
      case _ => hostOf(id)

  /** The place before or behind a child's element, in the element that holds it. */
  private def placeOf(child: dom.Element, behind: Boolean): Either[PositionProblem, DomPosition] =
    Option(child.parentNode) match
      case None         => Left(PositionProblem.Unowned)
      case Some(parent) =>
        domIndexOf(parent, child).map(index =>
          DomPosition(parent, if behind then index + 1 else index)
        )

  /** The DOM text node of a run. Public because [[NativeInputReader]] compares against it.
    *
    * A run whose body holds its text has several ([[textNodesOf]]): this is the first, and only
    * when all of them are still in the run's element.
    */
  def textNodeOf(id: NodeId): Either[PositionProblem, dom.Text] =
    textNodesOf(id).flatMap(nodes =>
      nodes.headOption.map(_._1).toRight(PositionProblem.NotProjected(id))
    )

  /** The DOM text nodes of a run, each with the offset in the run's text it starts at: one, or
    * those of the body that holds its text ([[TextRunElement.textHosts]]), over every piece that
    * shows the run. All of them have to be in their piece's element.
    */
  def textNodesOf(id: NodeId): Either[PositionProblem, Vector[(dom.Text, Int)]] =
    val pieces = view.runPieces(id).filter(_._1.isBound)
    if pieces.isEmpty then Left(PositionProblem.NotProjected(id))
    else
      val found =
        pieces.map((run, start) => nodesOf(run).map(_.map((node, at) => (node, start + at))))
      if found.forall(_.isDefined) then Right(found.flatMap(_.get))
      else Left(PositionProblem.NotProjected(id))

  /** The text of a run as its DOM holds it: what the projection's text nodes say, in order, over
    * all its pieces.
    */
  def textOf(id: NodeId): Either[PositionProblem, String] =
    textNodesOf(id).map(_.map(_._1.data).mkString)

  // A piece's text nodes, each with the offset in the piece's text it starts at, when all of them
  // are in the piece's element.
  private def nodesOf(run: TextRunElement): Option[Vector[(dom.Text, Int)]] =
    val hosts = run.textHosts
    val nodes =
      hosts.flatMap((host, at) => DomNodes.option(host).flatMap(DomKinds.asText).map(_ -> at))
    val inside = elementOf(run)
    Option.when(
      hosts.nonEmpty && nodes.size == hosts.size &&
        inside.exists(wrapper => nodes.forall((node, _) => wrapper.contains(node)))
    )(nodes)

  // The body that holds a piece's text, while all of its text nodes are in the piece's element.
  private def bodyOf(run: TextRunElement, wrapper: dom.Element): Option[RunBody] =
    if nodesOf(run).isDefined then run.runBody else None

  // The piece of a run whose element holds a DOM node, with where its text begins in the run's.
  private def pieceAround(id: NodeId, node: dom.Node): Option[(TextRunElement, Int, dom.Element)] =
    view
      .runPieces(id)
      .iterator
      .flatMap { (run, start) =>
        elementOf(run)
          .filter(element => (element eq node) || element.contains(node))
          .map((run, start, _))
      }
      .nextOption()

  private def textPositionOf(
      id: NodeId,
      offset: Int,
      affinity: Affinity
  ): Either[PositionProblem, DomPosition] =
    val pieces = view
      .runPieces(id)
      .filter(_._1.isBound)
      .map((run, start) => (run, start, start + run.text.length))
    if pieces.isEmpty then Left(PositionProblem.NotProjected(id))
    else
      // At the end of one piece and the start of the next: the affinity decides (F-WL2-3).
      val chosen = affinity match
        case Affinity.Before => pieces.find((_, from, to) => offset > from && offset <= to)
        case Affinity.After  => pieces.find((_, from, to) => offset >= from && offset < to)
      val (run, start, _) = chosen
        .orElse(pieces.find((_, from, to) => offset >= from && offset <= to))
        .getOrElse(if offset <= pieces.head._2 then pieces.head else pieces.last)
      val local = (offset - start).max(0).min(run.text.length)
      nodesOf(run) match
        case None        => Left(PositionProblem.NotProjected(id))
        case Some(nodes) =>
          run.runBody match
            case None       => Right(DomPosition(nodes.head._1, local))
            case Some(body) =>
              body
                .domPointOf(local)
                .flatMap((host, at) =>
                  DomNodes.option(host).flatMap(DomKinds.asText).map(DomPosition(_, at))
                )
                .toRight(PositionProblem.NotProjected(id))

  private def domIndexOf(parent: dom.Node, child: dom.Node): Either[PositionProblem, Int] =
    var index = 0
    var found = -1
    while index < parent.childNodes.length do
      if parent.childNodes(index) eq child then found = index
      index += 1
    if found >= 0 then Right(found) else Left(PositionProblem.Unowned)

  /** Turns a DOM child offset into a document child offset.
    *
    * Counts the document children whose first host stands before the DOM position. Group anchors,
    * inner tags and placeholders are not counted, because they are not children -- which is the
    * whole difference §11 warns about. In the continuous view the children's hosts are the
    * container's own DOM children; in the page view they may stand on an earlier page, in another
    * shell of the same container, and the order of the document is what tells.
    */
  private def documentOffsetIn(element: ElementNode, container: dom.Node, domOffset: Int): Int =
    val limit = domOffset.max(0).min(container.childNodes.length)
    val local = (0 until limit).map(index => container.childNodes(index)).toSet
    val point = boundary(container, limit)
    element.children.count { child =>
      hostsOf(child).headOption.exists(host =>
        local.contains(host) || point.exists(before(host, _))
      )
    }

  /** A position in the scope around the root's hosts rather than in them: before them it is the
    * document's start, behind them its end. A view whose editing surface holds the root's host gets
    * such positions from a native select-all; Firefox writes the surface's own bounds.
    */
  private def aroundRoot(position: DomPosition, document: DocumentRead): Option[Point] =
    val roots = hostsOf(document.rootId)
    val outer = roots.nonEmpty && roots.forall(root =>
      !(root eq position.node) && position.node.contains(root)
    )
    if !outer then None
    else
      boundary(position.node, position.offset).flatMap { point =>
        val count = childrenOf(document.rootId, document).length
        if roots.forall(before(_, point)) then Some(Point.childrenBefore(document.rootId, count))
        else if roots.forall(root => !before(root, point)) then
          Some(Point.childrenBefore(document.rootId, 0))
        else None
      }

  // A collapsed range at a DOM position, to compare other nodes with.
  private def boundary(container: dom.Node, offset: Int): Option[dom.Range] =
    Option(container.ownerDocument).map { owner =>
      val range = owner.createRange()
      range.setStart(container, offset)
      range.collapse(true)
      range
    }

  // Whether a node lies wholly before a collapsed range: its start before the range, and the range
  // not inside it.
  private def before(node: dom.Node, range: dom.Range): Boolean =
    try
      val compared = range.asInstanceOf[js.Dynamic].comparePoint(node, 0).asInstanceOf[Int]
      compared < 0 && !node.contains(range.startContainer)
    catch case _: Throwable => false

  /** A position around a node rather than inside it. The answer for atoms. */
  private def boundaryAround(
      id: NodeId,
      position: DomPosition,
      document: DocumentRead
  ): Either[PositionProblem, Point] =
    document.parentOf(id) match
      // An atom at the root has no boundary to fall back to. A valid document cannot have one --
      // the root is an ElementNode -- and reporting it beats inventing a point.
      case None           => Left(PositionProblem.InsideAtom(id))
      case Some(parentId) =>
        val index = childrenOf(parentId, document).indexOf(id)
        if index < 0 then Left(PositionProblem.InsideAtom(id))
        else
          // Which side. A DOM offset inside an atom means nothing to the document, so the only
          // reading that can be defended is "before it" -- unless the position is at the very end
          // of the atom's own markup, which is the one case that clearly means "behind".
          val behind = position.offset >= DomKinds.extentOf(position.node)
          Right(Point.childrenBefore(parentId, if behind then index + 1 else index))

  private def childBoundaryBefore(
      element: ElementNode,
      target: dom.Node,
      id: NodeId
  ): Either[PositionProblem, Point] =
    val index = Option(target.parentNode)
      .map { parent =>
        element.children.count(child => hostOf(child).toOption.exists(precedes(parent, _, target)))
      }
      .getOrElse(0)
    Right(Point.childrenBefore(id, index))

  private def precedes(parent: dom.Node, host: dom.Node, target: dom.Node): Boolean =
    (domIndexOf(parent, host), domIndexOf(parent, target)) match
      case (Right(before), Right(after)) => before < after
      case _                             =>
        // The child stands elsewhere, in another part of the same container: document order.
        boundary(parent, domIndexOf(parent, target).getOrElse(0)).exists(range =>
          !(parent eq host.parentNode) && before(host, range)
        )

  private def childrenOf(id: NodeId, document: DocumentRead): Vector[NodeId] =
    document.node(id) match
      case Some(element: ElementNode) => element.children
      case _                          => Vector.empty
