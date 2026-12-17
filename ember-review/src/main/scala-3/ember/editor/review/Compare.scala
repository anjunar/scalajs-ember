package ember.editor.review

import ember.editor.core.*
import ember.editor.richtext.{HeadingNode, ParagraphNode, StoryNode}
import ember.editor.table.TableRowNode

import scala.collection.mutable

/** Which of the two compared documents. */
enum ComparedDocument:
  case Original
  case Revised

/** Why two documents were not compared. */
enum CompareError extends EditorError:

  /** The document has tracked changes; Word asks to accept or reject them first, and so does this.
    */
  case HasChanges(document: ComparedDocument)

  /** The comparison broke a rule of the schema: what the rules said. */
  case Invalid(rules: Vector[String])

  def message: String = this match
    case HasChanges(ComparedDocument.Original) => "The original document has tracked changes."
    case HasChanges(ComparedDocument.Revised)  => "The revised document has tracked changes."
    case Invalid(rules) => rules.mkString("The comparison is not valid: ", "; ", "")

/** A difference that the comparison could not show as a tracked change (D-WL236): a block that
  * changes cannot carry, such as a table of contents or a section break that differs. The revised
  * document's node is kept as it is (`kept`), the original's left out; rejecting every change does
  * not bring the original's back.
  *
  * @param node
  *   the node in the comparison, where it is kept; else the original's node
  */
final case class Untracked(node: NodeId, typeId: NodeTypeId, kept: Boolean)

/** The result of a comparison: the revised document with the differences from the original as
  * tracked changes, and what could not be tracked.
  */
final case class Comparison(document: Document, untracked: Vector[Untracked])

/** Word's Compare (docs/WORD-LEVEL-PLAN.md, 5.13; WL10, D-WL232 to D-WL237): the differences
  * between an original and a revised document as tracked changes of one author, so that accepting
  * every change gives the revised document and rejecting every change the original.
  *
  * The blocks of each container (the body, a list, a list item, a quote, a table, and each pair of
  * cells of a row that both sides have) are matched first, whole and as they read: text, marks,
  * properties, without the review's. Between two matched blocks the rest is compared by words, a
  * paragraph's mark and the other blocks as one unit each; a unit whose own properties both sides
  * share (a table, a list, a row with the same cells) is compared inside. Each stretch of the
  * difference is one change, in the order of the document; the text both share takes the revised
  * document's formatting, with the original's as a format change where they differ; a paragraph
  * whose properties or kind differ takes the revised one's with the original's as a format change.
  * The head is the revised document's: its styles, comments and settings; the original's comments
  * are left out.
  */
object Compare:

  /** Compares `original` with `revised`, with the changes made by `author` at `at`. Both share a
    * schema, as two documents of one editor do; neither may have tracked changes.
    */
  def documents(
      original: Document,
      revised: Document,
      author: Author,
      at: Option[Timestamp] = None
  ): Either[CompareError, Comparison] =
    if hasChanges(original) then Left(CompareError.HasChanges(ComparedDocument.Original))
    else if hasChanges(revised) then Left(CompareError.HasChanges(ComparedDocument.Revised))
    else
      val run = new Run(original, revised, author, at)
      try
        val body =
          run.children(original.childrenOf(original.rootId), revised.childrenOf(revised.rootId))
        run.root(body)
        revised.headId.foreach(run.keepRevised)
        Document
          .build(revised.schema, revised.rootId, run.nodes, revised.headId)
          .left
          .map(violations => CompareError.Invalid(violations.map(_.render)))
          .map(document => Comparison(document, run.untrackedOnes))
      catch
        case violation: EditorContractViolation =>
          Left(CompareError.Invalid(Vector(violation.getMessage)))

  /** Whether a document has a tracked change anywhere, in its body or its head. */
  def hasChanges(document: DocumentRead): Boolean =
    document.nodes.exists {
      case marked: MarkedNode if ReviewMarks.changeIds.exists(marked.marks.contains) => true
      case formatted: FormattedNode if ReviewProperties.ids.exists(formatted.format.contains) =>
        true
      case _ => false
    }

  // -----------------------------------------------------------------------------------------
  // Tokens and steps
  // -----------------------------------------------------------------------------------------

  private enum Kind:
    case Text, Atom, End, Unit

  /** One thing the comparison matches: a word, a run of white space or one other character (with
    * the marks of each of its characters), an inline unit, a text block's mark, a block as a unit.
    *
    * @param node
    *   the unit, the atom, or the block whose mark it is
    * @param wrappers
    *   the inline elements, such as links, that the word or atom stands in, outermost first
    */
  private final case class Tok(
      kind: Kind,
      key: Int,
      side: Side,
      node: NodeId,
      text: String = "",
      marks: Vector[MarkSet] = Vector.empty,
      wrappers: Vector[NodeId] = Vector.empty
  )

  private enum Side:
    case Original, Revised

  /** One step of the merged sequence: both sides have it, the original only, the revised only.
    * `group` is the change it belongs to: the stretch of both, or the stretch of a difference.
    */
  private enum Step:
    case Same(o: Tok, r: Tok, group: Int)
    case Gone(o: Tok, group: Int)
    case Added(r: Tok, group: Int)

    def token: Tok = this match
      case Same(_, r, _) => r
      case Gone(o, _)    => o
      case Added(r, _)   => r

  /** An item of a container: a text block or another node. */
  private enum Item:
    case Block(content: Vector[Step], end: Step)
    case Node(id: NodeId, goneOnAccept: Boolean, goneOnReject: Boolean)

  private val Fixed: NodeId = NodeId("compare")

  // -----------------------------------------------------------------------------------------
  // One comparison
  // -----------------------------------------------------------------------------------------

  private final class Run(
      original: Document,
      revised: Document,
      author: Author,
      at: Option[Timestamp]
  ):

    private val out          = mutable.ArrayBuffer.empty[EditorNode]
    private val untracked    = Vector.newBuilder[Untracked]
    private val issued       = mutable.HashSet.empty[NodeId]
    private var serial       = 0
    private var groups       = 0
    private val changes      = mutable.HashMap.empty[Int, Change]
    private var changeSerial = 0
    private val types        = revised.schema.markTypes

    // Keys: one number for each shape, shared by both sides.
    private val interned                = mutable.HashMap.empty[Any, Int]
    private def intern(value: Any): Int = interned.getOrElseUpdate(value, interned.size)
    private val canons                  = Map(
      Side.Original -> mutable.HashMap.empty[NodeId, Int],
      Side.Revised  -> mutable.HashMap.empty[NodeId, Int]
    )

    def nodes: Vector[EditorNode]        = out.toVector
    def untrackedOnes: Vector[Untracked] = untracked.result()

    private def doc(side: Side): Document = side match
      case Side.Original => original
      case Side.Revised  => revised

    private def fresh(): NodeId =
      var id = NodeId(s"compare-$serial")
      while revised.contains(id) || issued(id) do
        serial += 1
        id = NodeId(s"compare-$serial")
      serial += 1
      issued += id
      id

    /** The change of a group, made when the first of its marks is written: in document order. */
    private def changeOf(group: Int): Change =
      changes.getOrElseUpdate(
        group, {
          changeSerial += 1
          Change(s"compare-$changeSerial", author, at)
        }
      )

    private def newChange(): Change =
      groups += 1
      changeOf(groups)

    def root(children: Vector[NodeId]): Unit =
      out += withChildren(revised, revised.root, children)

    // ---------------------------------------------------------------------------------------
    // Nodes rebuilt
    // ---------------------------------------------------------------------------------------

    private def rekey(document: Document, node: EditorNode, id: NodeId): EditorNode =
      if node.id == id then node
      else
        def run[N <: EditorNode](kind: NodeType[N]): EditorNode =
          kind.rekey(kind.project(node).get, id)
        document.schema.descriptorFor(node) match
          case Some(kind) => run(kind)
          case None       => throw EditorContractViolation(s"No node type for ${node.id.value}")

    private def withChildren(
        document: Document,
        node: EditorNode,
        children: Vector[NodeId]
    ): EditorNode =
      node match
        case element: ElementNode if element.children != children =>
          def run[N <: ElementNode](kind: ElementNodeType[N]): EditorNode =
            kind.withChildren(kind.project(element).get, children)
          document.schema.descriptorFor(element) match
            case Some(kind: ElementNodeType[?]) => run(kind)
            case _ => throw EditorContractViolation(s"No element type for ${node.id.value}")
        case other => other

    /** The node as a shape: no id, no children, without the review's marks and properties. */
    private def shell(
        document: Document,
        node: EditorNode,
        format: Boolean = true,
        marks: Boolean = true
    ): EditorNode =
      val bare = withChildren(document, rekey(document, node, Fixed), Vector.empty) match
        case formatted: FormattedNode =>
          formatted.withFormat(
            if format then ReviewProperties.without(formatted.format) else FormatSet.empty
          )
        case other => other
      bare match
        case marked: MarkedNode =>
          marked.withMarks(if marks then ReviewMarks.withoutReview(marked.marks) else MarkSet.empty)
        case other => other

    // ---------------------------------------------------------------------------------------
    // Shapes
    // ---------------------------------------------------------------------------------------

    /** The key of a node and everything below it, as it reads. */
    private def canon(side: Side, id: NodeId): Int =
      canons(side).get(id) match
        case Some(key) => key
        case None      =>
          val document = doc(side)
          val node     = document.node(id).get
          val key      = node match
            case _ if ReviewFlow.isTextBlock(document, id) =>
              intern(("block", shell(document, node), inlineKeys(side, id)))
            case _: InlineElementNode =>
              intern(("inline", shell(document, node), inlineKeys(side, id)))
            case element: ElementNode =>
              intern(("element", shell(document, node), element.children.map(canon(side, _))))
            case leaf => intern(("leaf", shell(document, leaf)))
          canons(side)(id) = key
          key

    /** The keys of a text block's or inline element's children, runs with the same marks as one. */
    private def inlineKeys(side: Side, parent: NodeId): Vector[Any] =
      val document      = doc(side)
      val keys          = Vector.newBuilder[Any]
      var text          = new StringBuilder
      var marks         = Option.empty[MarkSet]
      def flush(): Unit =
        marks.foreach(set => if text.nonEmpty then keys += (("run", text.toString, set)))
        text = new StringBuilder
        marks = None
      document.childrenOf(parent).foreach { child =>
        document.node(child) match
          case Some(run: TextNode) =>
            val set = ReviewMarks.withoutReview(run.marks)
            if !marks.contains(set) then flush()
            marks = Some(set)
            text.append(run.text)
          case _ =>
            flush()
            keys += canon(side, child)
      }
      flush()
      keys.result()

    /** The key of an atom without its own marks: its marks are formatting, compared apart. */
    private def atomKey(side: Side, id: NodeId): Int =
      val document = doc(side)
      val node     = document.node(id).get
      val children = node match
        case element: ElementNode => element.children.map(canon(side, _))
        case _                    => Vector.empty
      intern(("atom", shell(document, node, marks = false), children))

    /** Whether the comparison goes into a block that both sides have with the same properties. */
    private def entered(document: Document, node: EditorNode): Boolean = node match
      case _: TableRowNode      => true
      case _: InlineElementNode => false
      case _: OpaqueElementNode => false
      case _: StoryNode         => false
      case _: MarkedNode        => false
      case _: ElementNode       => !ReviewFlow.isTextBlock(document, node.id)
      case _                    => false

    private def unitKey(side: Side, id: NodeId): Int =
      val document = doc(side)
      val node     = document.node(id).get
      node match
        case row: TableRowNode =>
          intern(
            (
              "row",
              shell(document, row),
              row.children.flatMap(document.node).map(shell(document, _))
            )
          )
        case _ if entered(document, node) => intern(("shell", shell(document, node)))
        case _                            => intern(("canon", canon(side, id)))

    /** The class of a text block's mark: a paragraph's and a heading's match each other, the mark
      * of another kind of text block only one of the same kind (D-WL234).
      */
    private def endKey(side: Side, id: NodeId): Int =
      val document = doc(side)
      document.node(id).get match
        case _: ParagraphNode | _: HeadingNode => intern("end")
        case other => intern(("end", shell(document, other, format = false)))

    // ---------------------------------------------------------------------------------------
    // Tokens
    // ---------------------------------------------------------------------------------------

    private def tokensOf(side: Side, id: NodeId): Vector[Tok] =
      val document = doc(side)
      if ReviewFlow.isTextBlock(document, id) then
        val found = Vector.newBuilder[Tok]
        words(side, id, Vector.empty, found)
        found += Tok(Kind.End, endKey(side, id), side, id)
        found.result()
      else Vector(Tok(Kind.Unit, unitKey(side, id), side, id))

    private def words(
        side: Side,
        parent: NodeId,
        wrappers: Vector[NodeId],
        found: mutable.Builder[Tok, Vector[Tok]]
    ): Unit =
      val document      = doc(side)
      val chars         = new StringBuilder
      val marks         = mutable.ArrayBuffer.empty[MarkSet]
      val shells        = wrappers.map(id => intern(shell(document, document.node(id).get)))
      def flush(): Unit =
        val text = chars.toString
        var at   = 0
        while at < text.length do
          val first = text.codePointAt(at)
          val kind  = classOf(first)
          var end   = at + Character.charCount(first)
          if kind != 2 then
            while end < text.length && classOf(text.codePointAt(end)) == kind do
              end += Character.charCount(text.codePointAt(end))
          val word = text.substring(at, end)
          found += Tok(
            Kind.Text,
            intern(("text", word, shells)),
            side,
            parent,
            word,
            marks.slice(at, end).toVector,
            wrappers
          )
          at = end
        chars.clear()
        marks.clear()
      document.childrenOf(parent).foreach { child =>
        document.node(child) match
          case Some(run: TextNode) =>
            chars.append(run.text)
            (0 until run.text.length).foreach(_ => marks += run.marks)
          case Some(_: InlineElementNode) =>
            flush()
            words(side, child, wrappers :+ child, found)
          case Some(_) =>
            flush()
            found += Tok(
              Kind.Atom,
              intern((atomKey(side, child), shells)),
              side,
              child,
              wrappers = wrappers
            )
          case None => ()
      }
      flush()

    /** 0 a word, 1 white space, 2 anything else, one character a token. */
    private def classOf(codePoint: Int): Int =
      val kind = Character.getType(codePoint)
      if kind == Character.NON_SPACING_MARK || kind == Character.COMBINING_SPACING_MARK ||
        kind == Character.ENCLOSING_MARK || Character.isLetterOrDigit(codePoint)
      then 0
      else if Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint) then 1
      else 2

    // ---------------------------------------------------------------------------------------
    // Merging
    // ---------------------------------------------------------------------------------------

    /** The merged children of a container: the original's `os` and the revised one's `rs`. */
    def children(os: Vector[NodeId], rs: Vector[NodeId]): Vector[NodeId] =
      build(slide(merge(os, rs)))

    private def merge(os: Vector[NodeId], rs: Vector[NodeId]): Vector[Step] =
      val steps = Vector.newBuilder[Step]
      val pairs =
        Lcs.pairs(os.map(canon(Side.Original, _)).toArray, rs.map(canon(Side.Revised, _)).toArray)
      var lastO = 0
      var lastR = 0
      (pairs :+ ((os.length, rs.length))).foreach { (i, j) =>
        if i > lastO || j > lastR then gap(os.slice(lastO, i), rs.slice(lastR, j), steps)
        if i < os.length then
          val o = tokensOf(Side.Original, os(i))
          val r = tokensOf(Side.Revised, rs(j))
          if o.map(_.key) == r.map(_.key) then
            groups += 1
            o.zip(r).foreach((a, b) => steps += Step.Same(a, b, groups))
          else gap(Vector(os(i)), Vector(rs(j)), steps)
        lastO = i + 1
        lastR = j + 1
      }
      steps.result()

    /** The steps of a stretch between two matched blocks: words, marks and units matched, each
      * difference one group, its units first, then what the original had, then what the revised one
      * has (D-WL233).
      */
    private def gap(
        os: Vector[NodeId],
        rs: Vector[NodeId],
        steps: mutable.Builder[Step, Vector[Step]]
    ): Unit =
      val o     = os.flatMap(tokensOf(Side.Original, _))
      val r     = rs.flatMap(tokensOf(Side.Revised, _))
      val pairs = Lcs.pairs(o.map(_.key).toArray, r.map(_.key).toArray)
      var lastO = 0
      var lastR = 0
      var same  = -1
      (pairs :+ ((o.length, r.length))).foreach { (i, j) =>
        if i > lastO || j > lastR then
          groups += 1
          val gone      = o.slice(lastO, i)
          val added     = r.slice(lastR, j)
          val goneUnits = gone.takeWhile(_.kind == Kind.Unit)
          val addUnits  = added.takeWhile(_.kind == Kind.Unit)
          goneUnits.foreach(token => steps += Step.Gone(token, groups))
          addUnits.foreach(token => steps += Step.Added(token, groups))
          gone.drop(goneUnits.length).foreach(token => steps += Step.Gone(token, groups))
          added.drop(addUnits.length).foreach(token => steps += Step.Added(token, groups))
          same = -1
        if i < o.length then
          if same < 0 then
            groups += 1
            same = groups
          steps += Step.Same(o(i), r(j), same)
        lastO = i + 1
        lastR = j + 1
      }

    /** A difference that is one or more whole paragraphs after a paragraph both have, "X ¶" after
      * "¶", is shown as "¶ X": the mark before it changes rather than its own, so that the
      * paragraph keeps its properties and the one before it its own (D-WL233).
      */
    private def slide(steps: Vector[Step]): Vector[Step] =
      val result = steps.toArray
      var p      = 0
      while p < result.length do
        result(p) match
          case Step.Same(oEnd, rEnd, _) if oEnd.kind == Kind.End =>
            // The hunk after it: all gone or all added, text only, its last step a mark.
            var q = p + 1
            while q < result.length && !result(q).isInstanceOf[Step.Same] do q += 1
            val hunk = result.slice(p + 1, q)
            val gone = hunk.nonEmpty && hunk.forall(_.isInstanceOf[Step.Gone])
            val add  = hunk.nonEmpty && hunk.forall(_.isInstanceOf[Step.Added])
            if (gone || add) && hunk.forall(_.token.kind != Kind.Unit) &&
              hunk.last.token.kind == Kind.End && hunk.last.token.key == oEnd.key
            then
              (hunk.last: @unchecked) match
                case Step.Gone(last, group) =>
                  result(p) = Step.Gone(oEnd, group)
                  result(q - 1) = Step.Same(last, rEnd, groups + 1)
                case Step.Added(last, group) =>
                  result(p) = Step.Added(rEnd, group)
                  result(q - 1) = Step.Same(oEnd, last, groups + 1)
              groups += 1
              p = q - 1
            else p += 1
          case _ => p += 1
      result.toVector

    // ---------------------------------------------------------------------------------------
    // Building
    // ---------------------------------------------------------------------------------------

    private def build(steps: Vector[Step]): Vector[NodeId] =
      val items   = Vector.newBuilder[Item]
      val content = Vector.newBuilder[Step]
      var open    = false
      steps.foreach { step =>
        step.token.kind match
          case Kind.End =>
            items += Item.Block(content.result(), step)
            content.clear()
            open = false
          case Kind.Unit =>
            if open then throw EditorContractViolation("A block stands inside a paragraph.")
            unit(step).foreach(items += _)
          case _ =>
            content += step
            open = true
      }
      if open then throw EditorContractViolation("A paragraph has no mark.")
      blocks(items.result())

    /** A block of one side or both: kept, compared inside, or marked whole. */
    private def unit(step: Step): Option[Item] = step match
      case Step.Same(o, r, _) =>
        if canon(Side.Original, o.node) == canon(Side.Revised, r.node) then keepRevised(r.node)
        else inside(o.node, r.node)
        Some(Item.Node(r.node, false, false))
      case Step.Gone(o, group)  => whole(Side.Original, o.node, group)
      case Step.Added(r, group) => whole(Side.Revised, r.node, group)

    /** A block both sides have with the same properties: its children compared. A row's cells are
      * compared pair by pair.
      */
    private def inside(o: NodeId, r: NodeId): Unit =
      revised.node(r).get match
        case row: TableRowNode =>
          val cells = original.childrenOf(o).zip(row.children)
          cells.foreach { (oCell, rCell) =>
            val merged = children(original.childrenOf(oCell), revised.childrenOf(rCell))
            out += withChildren(revised, revised.node(rCell).get, merged)
          }
          out += row
        case node =>
          out += withChildren(
            revised,
            node,
            children(original.childrenOf(o), revised.childrenOf(r))
          )

    /** A block one side has: deleted or inserted whole, with everything in it, or not tracked. */
    private def whole(side: Side, id: NodeId, group: Int): Option[Item] =
      val document  = doc(side)
      val node      = document.node(id).get
      val gone      = side == Side.Original
      def change    = changeOf(group)
      val trackable = node match
        case _: MarkedNode | _: FormattedNode => true
        case _                                => false
      if !trackable then
        if gone then
          untracked += Untracked(id, document.schema.descriptorFor(node).get.typeId, kept = false)
          None
        else
          keepRevised(id)
          untracked += Untracked(id, document.schema.descriptorFor(node).get.typeId, kept = true)
          Some(Item.Node(id, false, false))
      else
        val copied = copy(side, id, flagged(document, id, gone, change))
        Some(Item.Node(copied, gone, !gone))

    /** What a block deleted or inserted whole carries: its rows the row's flag, an atom the mark;
      * another block the paragraph's flag, and the text blocks in it, but not those in a row; every
      * run and atom of its flow the mark.
      */
    private def flagged(
        document: Document,
        top: NodeId,
        gone: Boolean,
        change: Change
    ): Map[NodeId, EditorNode => EditorNode] =
      val actions                   = mutable.HashMap.empty[NodeId, EditorNode => EditorNode]
      val mark: TextMark            = if gone then Deleted(change) else Inserted(change)
      val paragraph: FormatProperty =
        if gone then ParagraphDeleted(change) else ParagraphInserted(change)
      val rowFlag: FormatProperty = if gone then RowDeleted(change) else RowInserted(change)
      def marked(node: EditorNode): EditorNode = node match
        case value: MarkedNode => value.withMarks(value.marks + mark)
        case other             => other
      def formatted(property: FormatProperty)(node: EditorNode): EditorNode = node match
        case value: FormattedNode => value.withFormat(value.format + property)
        case other                => other
      def walk(id: NodeId, inRow: Boolean, isTop: Boolean): Unit =
        document.node(id).foreach {
          case node: MarkedNode  => actions(id) = marked
          case row: TableRowNode =>
            actions(id) = formatted(rowFlag)
            row.children.foreach(walk(_, inRow = true, isTop = false))
          case node: ElementNode if ReviewFlow.isTextBlock(document, id) =>
            if !inRow then actions(id) = formatted(paragraph)
            node.children.foreach(walk(_, inRow, isTop = false))
          case node: InlineElementNode => node.children.foreach(walk(_, inRow, isTop = false))
          case node: ElementNode if entered(document, node) =>
            node match
              case _: FormattedNode if isTop && !isTable(node) => actions(id) = formatted(paragraph)
              case _                                           => ()
            node.children.foreach(walk(_, inRow, isTop = false))
          case node: FormattedNode if isTop => actions(id) = formatted(paragraph)
          case _                            => ()
        }
      walk(top, inRow = false, isTop = true)
      actions.toMap

    private def isTable(node: EditorNode): Boolean =
      node.isInstanceOf[ember.editor.table.TableNode]

    // ---------------------------------------------------------------------------------------
    // Copies
    // ---------------------------------------------------------------------------------------

    /** The revised document's subtree as it is. */
    def keepRevised(id: NodeId): Unit =
      revised.subtreeOf(id).flatMap(revised.node).foreach(out += _)

    /** A subtree of either side with `actions` applied: the revised one's under its ids, the
      * original's under new ones and without its comments.
      */
    private def copy(
        side: Side,
        top: NodeId,
        actions: Map[NodeId, EditorNode => EditorNode]
    ): NodeId =
      val document                = doc(side)
      val ids                     = mutable.HashMap.empty[NodeId, NodeId]
      def map(id: NodeId): NodeId =
        if side == Side.Revised then id else ids.getOrElseUpdate(id, fresh())
      document.subtreeOf(top).foreach { id =>
        document.node(id).foreach { node =>
          val children = node match
            case element: ElementNode => element.children.map(map)
            case _                    => Vector.empty
          val keyed = withChildren(document, rekey(document, node, map(id)), children)
          val clean = if side == Side.Original then cleaned(keyed) else keyed
          out += actions.get(id).fold(clean)(_(clean))
        }
      }
      map(top)

    /** An original's node without the review's marks: its comments are not in the comparison. */
    private def cleaned(node: EditorNode): EditorNode = node match
      case marked: MarkedNode if ReviewMarks.ids.exists(marked.marks.contains) =>
        marked.withMarks(ReviewMarks.withoutReview(marked.marks))
      case other => other

    // ---------------------------------------------------------------------------------------
    // Text blocks
    // ---------------------------------------------------------------------------------------

    /** The text blocks among the items made, with the kind and properties that make accepting every
      * change give the revised block and rejecting every change the original (D-WL235).
      */
    private def blocks(items: Vector[Item]): Vector[NodeId] =
      val ends = items.map {
        case Item.Block(_, end) => Some(end)
        case _                  => None
      }
      def isGone(index: Int)  = ends(index).exists(_.isInstanceOf[Step.Gone])
      def isAdded(index: Int) = ends(index).exists(_.isInstanceOf[Step.Added])
      // Whether accepting (or rejecting) every change takes the item away before the marks join.
      def taken(index: Int, accept: Boolean): Boolean = items(index) match
        case Item.Node(_, onAccept, onReject) => if accept then onAccept else onReject
        case _                                => false
      // The next item that stays when every change is accepted (or rejected).
      def next(index: Int, accept: Boolean): Option[Int] =
        var at = index + 1
        while at < items.length && taken(at, accept) do at += 1
        Option.when(at < items.length)(at)
      def previous(index: Int, accept: Boolean): Option[Int] =
        var at = index - 1
        while at >= 0 && taken(at, accept) do at -= 1
        Option.when(at >= 0)(at)
      // The block a run of joins ends in: the revised block of its last mark on accepting, the
      // original block of it on rejecting.
      def target(index: Int, accept: Boolean): Option[(Side, NodeId)] =
        var at: Option[Int] = Some(index)
        while at.exists(i => ends(i).isDefined && (if accept then isGone(i) else isAdded(i))) do
          at = next(at.get, accept)
        at.flatMap(i => ends(i)).map {
          case Step.Same(o, r, _) =>
            if accept then (Side.Revised, r.node) else (Side.Original, o.node)
          case Step.Gone(o, _)  => (Side.Original, o.node)
          case Step.Added(r, _) => (Side.Revised, r.node)
        }
      def starts(index: Int, accept: Boolean): Boolean =
        previous(index, accept).forall(before =>
          ends(before).isEmpty || (if accept then !isGone(before) else !isAdded(before))
        )

      items.indices.map { index =>
        items(index) match
          case Item.Node(id, _, _)      => id
          case Item.Block(content, end) =>
            val own = end match
              case Step.Same(_, r, _) => (Side.Revised, r.node)
              case Step.Gone(o, _)    => (Side.Original, o.node)
              case Step.Added(r, _)   => (Side.Revised, r.node)
            val onAccept =
              if starts(index, accept = true) then target(index, accept = true) else None
            val onReject =
              if starts(index, accept = false) then target(index, accept = false) else None
            val current = onAccept.orElse(onReject).getOrElse(own)
            val before  = onReject.getOrElse(current)
            block(content, end, current, before)
      }.toVector

    private def block(
        content: Vector[Step],
        end: Step,
        current: (Side, NodeId),
        before: (Side, NodeId)
    ): NodeId =
      val id = end match
        case Step.Same(_, r, _) => r.node
        case Step.Added(r, _)   => r.node
        case Step.Gone(_, _)    => fresh()
      val children = inlineNodes(content, 0)
      val source   = doc(current._1)
      val node     = source.node(current._2).get
      val format   = node match
        case formatted: FormattedNode => ReviewProperties.without(formatted.format)
        case _                        => FormatSet.empty
      val earlier       = doc(before._1).node(before._2).get
      val earlierFormat = earlier match
        case formatted: FormattedNode => ReviewProperties.without(formatted.format)
        case _                        => FormatSet.empty
      val sameKind =
        shell(source, node, format = false) == shell(doc(before._1), earlier, format = false)
      val kind =
        if sameKind then None
        else
          (TextBlockKind.of(node), TextBlockKind.of(earlier)) match
            case (Some(_), Some(was)) => Some(was)
            case _                    =>
              untracked += Untracked(id, source.schema.descriptorFor(node).get.typeId, kept = true)
              None
      val mark: Option[FormatProperty] = end match
        case Step.Gone(_, group)  => Some(ParagraphDeleted(changeOf(group)))
        case Step.Added(_, group) => Some(ParagraphInserted(changeOf(group)))
        case _                    => None
      val change: Option[FormatProperty] =
        Option.when(kind.isDefined || earlierFormat != format)(
          FormatChanged(newChange(), earlierFormat, kind)
        )
      val flags   = mark.toVector ++ change.toVector
      val rebuilt = withChildren(source, rekey(source, node, id), children) match
        case formatted: FormattedNode => formatted.withFormat(flags.foldLeft(format)(_ + _))
        case other                    => other
      out += rebuilt
      id

    /** The inline children of steps: runs, atoms, and the inline elements around them. */
    private def inlineNodes(steps: Vector[Step], depth: Int): Vector[NodeId] =
      val result = Vector.newBuilder[NodeId]
      var at     = 0
      while at < steps.length do
        val wrapper = wrapperKey(steps(at), depth)
        var end     = at + 1
        while end < steps.length && wrapperKey(steps(end), depth) == wrapper do end += 1
        val group = steps.slice(at, end)
        wrapper match
          case None    => result ++= leaves(group)
          case Some(_) =>
            val first    = group.map(step => (step.token.side, step.token.wrappers(depth))).head
            val document = doc(first._1)
            val node     = rekey(document, document.node(first._2).get, fresh())
            val shelled  = if first._1 == Side.Original then cleaned(node) else node
            val id       = shelled.id
            out += withChildren(document, shelled, inlineNodes(group, depth + 1))
            result += id
        at = end
      result.result()

    private def wrapperKey(step: Step, depth: Int): Option[Int] =
      val token = step.token
      token.wrappers.lift(depth).map { id =>
        val document = doc(token.side)
        intern(shell(document, document.node(id).get))
      }

    /** Runs and atoms at one depth: characters with the same marks are one run. */
    private def leaves(steps: Vector[Step]): Vector[NodeId] =
      val result        = Vector.newBuilder[NodeId]
      val text          = new StringBuilder
      var marks         = Option.empty[MarkSet]
      def flush(): Unit =
        marks.foreach { set =>
          val id = fresh()
          out += TextNode(id, text.toString, set)
          result += id
        }
        text.clear()
        marks = None
      def char(value: Char, set: MarkSet): Unit =
        if !marks.contains(set) then flush()
        marks = Some(set)
        text.append(value)
      steps.foreach { step =>
        step.token.kind match
          case Kind.Text =>
            step match
              case Step.Same(o, r, group) =>
                r.text.indices.foreach { k =>
                  char(r.text(k), reformatted(o.marks(k), r.marks(k), group))
                }
              case Step.Gone(o, group) =>
                o.text.indices.foreach { k =>
                  char(o.text(k), ReviewMarks.withoutReview(o.marks(k)) + Deleted(changeOf(group)))
                }
              case Step.Added(r, group) =>
                r.text.indices.foreach(k => char(r.text(k), r.marks(k) + Inserted(changeOf(group))))
          case _ =>
            flush()
            atom(step).foreach(result += _)
      }
      flush()
      result.result()

    /** The revised marks, and the original's formatting as a format change where it differs. */
    private def reformatted(was: MarkSet, now: MarkSet, group: Int): MarkSet =
      val before = ReviewMarks.formatting(types, ReviewMarks.withoutReview(was))
      if before == ReviewMarks.formatting(types, now) then now
      else now + Reformatted(changeOf(group), before)

    private def atom(step: Step): Option[NodeId] = step match
      case Step.Same(o, r, group) =>
        keepRevised(r.node)
        revised.node(r.node).get match
          case marked: MarkedNode =>
            val was = original.node(o.node).collect { case value: MarkedNode => value.marks }
            val now = reformatted(was.getOrElse(MarkSet.empty), marked.marks, group)
            if now != marked.marks then
              val index = out.lastIndexWhere(_.id == r.node)
              out(index) = marked.withMarks(now)
          case _ => ()
        Some(r.node)
      case Step.Gone(o, group) =>
        original.node(o.node).get match
          case _: MarkedNode =>
            val mark: EditorNode => EditorNode = {
              case value: MarkedNode => value.withMarks(value.marks + Deleted(changeOf(group)))
              case other             => other
            }
            Some(copy(Side.Original, o.node, Map(o.node -> mark)))
          case node =>
            untracked += Untracked(
              o.node,
              original.schema.descriptorFor(node).get.typeId,
              kept = false
            )
            None
      case Step.Added(r, group) =>
        revised.node(r.node).get match
          case _: MarkedNode =>
            val mark: EditorNode => EditorNode = {
              case value: MarkedNode => value.withMarks(value.marks + Inserted(changeOf(group)))
              case other             => other
            }
            Some(copy(Side.Revised, r.node, Map(r.node -> mark)))
          case node =>
            keepRevised(r.node)
            untracked += Untracked(
              r.node,
              revised.schema.descriptorFor(node).get.typeId,
              kept = true
            )
            Some(r.node)
