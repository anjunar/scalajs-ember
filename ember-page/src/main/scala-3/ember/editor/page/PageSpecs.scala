package ember.editor.page

import ember.editor.core.*
import ember.editor.richtext.{BreakNode, HeadingNode, ParagraphNode, StructuralElementNode}

/** What one part of the page view shows of a node (docs/WORD-LEVEL-PLAN.md, C-WL10): the node with
  * the parts of its children, a range of a run's text, or a node whole that has no children.
  */
private[page] enum Spec:
  def node: NodeId

  /** An element with the parts of its children that this part shows. */
  case Element(node: NodeId, children: Vector[Spec])

  /** `[from, to)` of a run's text. */
  case Run(node: NodeId, from: Int, to: Int)

  /** A node without children of its own in the view: an atom, a break, an opaque element (a section
    * break, a note's reference), which shows what it holds itself.
    */
  case Leaf(node: NodeId)

/** The parts of the page view, as data: which nodes a fragment of a block shows and how much of
  * their text. Pure, over the document.
  *
  * ==The text of a block==
  *
  * A text block's text is its inline content in document order: each run's text, one character for
  * every other leaf (an inline picture, a line break, a note's reference, which is opaque). Line
  * starts and the ranges of parts are offsets into it, as in `FxTextBlock`, where an inline atom is
  * U+FFFC.
  */
private[page] object PageSpecs:

  /** Whether a node is a text block: a paragraph, a heading, or an element whose children are all
    * inline (a code block's runs).
    */
  def isTextBlock(document: DocumentRead, id: NodeId): Boolean =
    document.node(id).exists {
      case _: ParagraphNode | _: HeadingNode => true
      case _: AtomNode                       => false
      case element: ElementNode              =>
        element.children.nonEmpty && element.children.forall(child =>
          document.node(child).exists {
            case _: TextNode | _: InlineElementNode => true
            case _: ElementNode                     => false
            case _                                  => true
          }
        )
      case _ => false
    }

  /** The length of a text block's text. */
  def textLength(document: DocumentRead, block: NodeId): Int =
    def length(id: NodeId): Int = document.node(id) match
      case Some(text: TextNode)       => text.text.length
      case Some(_: AtomNode)          => 1
      case Some(_: OpaqueElementNode) => 1
      case Some(element: ElementNode) => element.children.map(length).sum
      case Some(_)                    => 1
      case None                       => 0
    document.node(block) match
      case Some(element: ElementNode) => element.children.map(length).sum
      case _                          => 0

  /** Every leaf of a text block with where it begins in the block's text: runs, atoms, breaks. */
  def leaves(document: DocumentRead, block: NodeId): Vector[(EditorNode, Int)] =
    val out                    = Vector.newBuilder[(EditorNode, Int)]
    var offset                 = 0
    def walk(id: NodeId): Unit = document.node(id) match
      case Some(text: TextNode) =>
        out += text -> offset
        offset += text.text.length
      case Some(atom: AtomNode) =>
        out += atom -> offset
        offset += 1
      case Some(opaque: OpaqueElementNode) =>
        out += opaque -> offset
        offset += 1
      case Some(element: ElementNode) => element.children.foreach(walk)
      case Some(other)                =>
        out += other -> offset
        offset += 1
      case None => ()
    document.node(block).collect { case element: ElementNode => element.children.foreach(walk) }
    out.result()

  /** The whole subtree of a node. */
  def whole(document: DocumentRead, id: NodeId): Spec = document.node(id) match
    case Some(text: TextNode)       => Spec.Run(id, 0, text.text.length)
    case Some(_: AtomNode)          => Spec.Leaf(id)
    case Some(_: OpaqueElementNode) => Spec.Leaf(id)
    case Some(element: ElementNode) => Spec.Element(id, element.children.map(whole(document, _)))
    case _                          => Spec.Leaf(id)

  /** A text block showing `[from, to)` of its text. `last` says the part ends the block, which then
    * takes an empty run at its very end.
    */
  def range(document: DocumentRead, block: NodeId, from: Int, to: Int, last: Boolean): Spec =
    var offset                         = 0
    def inside(start: Int): Boolean    = start >= from && (start < to || (last && start == to))
    def walk(id: NodeId): Option[Spec] = document.node(id) match
      case Some(text: TextNode) =>
        val start = offset
        val end   = start + text.text.length
        offset = end
        if end > from && start < to then
          Some(Spec.Run(id, math.max(from, start) - start, math.min(to, end) - start))
        else if start == end && inside(start) then Some(Spec.Run(id, 0, 0))
        else None
      case Some(_: AtomNode) =>
        val start = offset
        offset += 1
        Option.when(start >= from && start < to)(Spec.Leaf(id))
      case Some(_: OpaqueElementNode) =>
        val start = offset
        offset += 1
        Option.when(start >= from && start < to)(Spec.Leaf(id))
      case Some(element: ElementNode) =>
        val start = offset
        val kids  = element.children.flatMap(walk)
        if kids.nonEmpty then Some(Spec.Element(id, kids))
        else Option.when(offset == start && inside(start))(Spec.Element(id, Vector.empty))
      case Some(_) =>
        val start = offset
        offset += 1
        Option.when(start >= from && start < to)(Spec.Leaf(id))
      case None => None
    val children = document.node(block) match
      case Some(element: ElementNode) => element.children.flatMap(walk)
      case _                          => Vector.empty
    Spec.Element(block, children)

  /** The last run piece of a spec, by its run and its end: where a part's text ends. */
  def lastRun(spec: Spec): Option[(NodeId, Int)] = spec match
    case Spec.Run(id, _, to)       => Some((id, to))
    case Spec.Element(_, children) => children.reverseIterator.flatMap(lastRun).nextOption()
    case Spec.Leaf(_)              => None

  /** A container showing the leaves `included` names, each with the lines it shows (`None` for all
    * of them), the text blocks among them through `textRange`. Elements around no included leaf are
    * left out, but for the cells of a row that is shown: a row that breaks across pages shows every
    * cell in each of its parts, empty where the cell has nothing there (WL9).
    */
  def container(
      document: DocumentRead,
      id: NodeId,
      included: Map[NodeId, Option[(Int, Int, Boolean)]]
  ): Option[Spec] =
    included.get(id) match
      case Some(None)                     => Some(whole(document, id))
      case Some(Some((from, to, isLast))) => Some(range(document, id, from, to, isLast))
      case None                           =>
        document.node(id) match
          case Some(element: ElementNode) =>
            val kids = element.children.map(kid => kid -> container(document, kid, included))
            if kids.forall(_._2.isEmpty) then None
            else if isRow(document, element) then
              Some(
                Spec.Element(
                  id,
                  kids.map((kid, spec) => spec.getOrElse(Spec.Element(kid, Vector.empty)))
                )
              )
            else Some(Spec.Element(id, kids.flatMap(_._2)))
          case _ => None

  // A table's row: a structural element in a structural element.
  private def isRow(document: DocumentRead, element: ElementNode): Boolean =
    element.isInstanceOf[StructuralElementNode] &&
      document
        .parentOf(element.id)
        .flatMap(document.node)
        .exists(_.isInstanceOf[StructuralElementNode])

  /** Whether the part of a text block that a spec shows ends with a line of its own to give: no
    * text at all, or a line break or a newline at its end. Such a part needs a render-only `<br>`
    * for its last line.
    */
  def needsLine(document: DocumentRead, spec: Spec): Boolean =
    // The last visible leaf, from the end: `Some(true)` a break, `Some(false)` text, `None` none.
    def last(spec: Spec): Option[Boolean] = spec match
      case Spec.Run(id, from, to) =>
        document.node(id).collect { case text: TextNode => text.text.substring(from, to) } match
          case Some(shown) if shown.nonEmpty => Some(shown.endsWith("\n"))
          case _                             => None
      case Spec.Element(_, children) =>
        children.reverseIterator.map(last).collectFirst { case Some(v) => v }
      case Spec.Leaf(id) =>
        document.node(id) match
          case Some(_: BreakNode) => Some(true)
          case Some(_)            => Some(false)
          case None               => None
    last(spec).getOrElse(true)
