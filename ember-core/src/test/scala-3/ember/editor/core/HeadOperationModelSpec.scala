package ember.editor.core

import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.util.Random

/** Random sequences of the seven primitive operations over a document with a head, a head part with
  * children and opaque elements (docs/WORD-LEVEL-PLAN.md, C-WL1 and C-WL4).
  *
  * The twin of the core's `DocumentOperationModelSpec`, with two differences. The document has two
  * trees. And the generator also makes operations that the head rules must refuse: here the claim
  * under test is as much "this is rejected" as "this stays valid".
  *
  * After every step that should succeed, three independent judges:
  *
  *   1. [[Document.build]] validates the result from scratch, head included.
  *   1. A reference model of plain maps, which shares no code with the core, must agree.
  *   1. The head is where it was, nothing under it is reachable from the root, and tracked points
  *      still stand somewhere.
  *
  * A step that should be refused must come back as the error the rule names, and since a document
  * is immutable, the one before it is untouched by construction.
  */
final class HeadOperationModelSpec extends AnyFlatSpec with Matchers:

  private val schema =
    Schema.unsafe(RootNode, TextNode, HeadNode, LooseSheet, LoosePart, LooseBox, LooseGroup)

  private def id(value: String): NodeId = NodeId(value)

  private val root = id("root")
  private val head = id("head")

  private enum Kind:
    case Root, Head, Sheet, Part, Box, Group, Text

  private def isHeadPart(kind: Kind): Boolean = kind == Kind.Sheet || kind == Kind.Part

  /** The reference model: child lists, texts and what each node is. Deliberately dumb. */
  private final case class Model(
      children: Map[String, Vector[String]],
      texts: Map[String, String],
      kinds: Map[String, Kind]
  ):
    def parentOf(node: String): Option[String] =
      children.collectFirst { case (parent, kids) if kids.contains(node) => parent }

    def subtree(node: String): Set[String] =
      children.get(node) match
        case Some(kids) => kids.flatMap(subtree).toSet + node
        case None       => Set(node)

    def placed(parent: String, index: Int, node: String): Model =
      copy(children = children.updated(parent, children(parent).patch(index, Vector(node), 0)))

    def withText(node: String, text: String): Model =
      copy(texts = texts.updated(node, text), kinds = kinds.updated(node, Kind.Text))

    def withContainer(node: String, kind: Kind, kids: Vector[String] = Vector.empty): Model =
      copy(children = children.updated(node, kids), kinds = kinds.updated(node, kind))

    def withPart(node: String): Model = copy(kinds = kinds.updated(node, Kind.Part))

    def remove(node: String): Model =
      val gone   = subtree(node)
      val parent = parentOf(node).get
      Model(
        (children -- gone).updated(parent, children(parent).filterNot(_ == node)),
        texts -- gone,
        kinds -- gone
      )

    def move(node: String, newParent: String, index: Int): Model =
      val oldParent = parentOf(node).get
      val without   = children.updated(oldParent, children(oldParent).filterNot(_ == node))
      copy(children = without.updated(newParent, without(newParent).patch(index, Vector(node), 0)))

    def splice(node: String, start: Int, deleteCount: Int, inserted: String): Model =
      val old = texts(node)
      copy(texts =
        texts.updated(node, old.substring(0, start) + inserted + old.substring(start + deleteCount))
      )

    def split(node: String, at: Int, created: String): Model =
      val old    = texts(node)
      val parent = parentOf(node).get
      val index  = children(parent).indexOf(node)
      Model(
        children.updated(parent, children(parent).patch(index + 1, Vector(created), 0)),
        texts.updated(node, old.substring(0, at)).updated(created, old.substring(at)),
        kinds.updated(created, Kind.Text)
      )

    def merge(left: String, right: String): Model =
      val parent = parentOf(left).get
      Model(
        children.updated(parent, children(parent).filterNot(_ == right)),
        (texts - right).updated(left, texts(left) + texts(right)),
        kinds - right
      )

  private def kindOf(node: EditorNode): Kind = node match
    case _: RootNode   => Kind.Root
    case _: HeadNode   => Kind.Head
    case _: LooseSheet => Kind.Sheet
    case _: LoosePart  => Kind.Part
    case _: LooseBox   => Kind.Box
    case _: LooseGroup => Kind.Group
    case _: TextNode   => Kind.Text
    case other         => fail(s"unexpected node $other")

  private def modelOf(document: Document): Model =
    Model(
      children = document.nodes.collect { case element: ElementNode =>
        element.id.value -> element.children.map(_.value)
      }.toMap,
      texts = document.nodes.collect { case text: TextNode => text.id.value -> text.text }.toMap,
      kinds = document.nodes.map(node => node.id.value -> kindOf(node)).toMap
    )

  private val start: Document = Document.unsafe(
    schema,
    root,
    Vector(
      RootNode(root, Vector(id("g1"), id("b1"), id("t5"))),
      LooseGroup(id("g1"), Vector(id("t1"), id("t2"))),
      TextNode(id("t1"), "Hallo"),
      TextNode(id("t2"), "Welt"),
      LooseBox(id("b1"), Vector(id("t3"), id("g2"))),
      TextNode(id("t3"), "Notiz"),
      LooseGroup(id("g2"), Vector(id("t4"))),
      TextNode(id("t4"), "tief"),
      TextNode(id("t5"), "Ende"),
      HeadNode(head, Vector(id("s1"), id("part1"))),
      LooseSheet(id("s1"), Vector(id("t6"), id("g3"))),
      TextNode(id("t6"), "Stil"),
      LooseGroup(id("g3"), Vector(id("t7"))),
      TextNode(id("t7"), "Wert"),
      LoosePart(id("part1"), "Teil")
    ),
    Some(head)
  )

  private enum Expect:
    case Accept(update: Model => Model)
    case Reject(reasons: Set[String])

  private final case class Step(operation: Operation, expect: Expect)

  private def accept(operation: Operation)(update: Model => Model): Option[Step] =
    Some(Step(operation, Expect.Accept(update)))

  private def reject(operation: Operation, reasons: String*): Option[Step] =
    Some(Step(operation, Expect.Reject(reasons.toSet)))

  private def nameOf(error: OperationError): String = error match
    case _: OperationError.RootIsImmovable    => "immovable"
    case _: OperationError.HeadRule           => "head"
    case _: OperationError.MoveIntoOwnSubtree => "own-subtree"
    case other                                => other.toString

  "Random operation sequences over two trees" should
    "keep the document valid, the head in place and the head rules in force" in {
      val random   = new Random(20261215L)
      var accepted = 0
      var refused  = Map.empty[String, Int]

      (1 to 40).foreach { round =>
        var document = start
        var model    = modelOf(start)
        var tracked  = Vector(
          Point.textBefore(id("t1"), 2),
          Point.childrenBefore(root, 1),
          Point.textBefore(id("t7"), 1),
          Point.childrenBefore(head, 1)
        )
        var fresh = 0

        (1 to 60).foreach { step =>
          choose(random, document, model, () => { fresh += 1; s"n$round-$fresh" }).foreach {
            case Step(operation, Expect.Reject(reasons)) =>
              document.applyOperation(operation) match
                case Right(_) =>
                  fail(s"round $round, step $step: $operation was accepted, expected $reasons")
                case Left(error) =>
                  withClue(s"round $round, step $step, $operation: ") {
                    reasons should contain(nameOf(error))
                  }
                  refused = refused.updated(nameOf(error), refused.getOrElse(nameOf(error), 0) + 1)

            case Step(operation, Expect.Accept(update)) =>
              document.applyOperation(operation) match
                case Left(error) =>
                  fail(s"round $round, step $step: $operation refused with ${error.render}")
                case Right(result) =>
                  accepted += 1
                  val clue  = s"round $round, step $step, $operation: "
                  val after = result.document

                  withClue(clue + "full validation: ") {
                    Document.build(schema, root, after.nodes.toVector, Some(head)) match
                      case Left(violations) => fail(violations.map(_.render).mkString("\n"))
                      case Right(rebuilt)   => rebuilt shouldBe after
                  }

                  model = update(model)
                  withClue(clue + "reference model: ") { modelOf(after) shouldBe model }

                  withClue(clue + "the head: ") {
                    after.headId shouldBe Some(head)
                    after.node(head).exists(_.isInstanceOf[HeadNode]) shouldBe true
                    after.parentOf(head) shouldBe None
                    after.parentOf(root) shouldBe None
                    val body  = after.subtreeOf(root).toSet
                    val under = after.subtreeOf(head).toSet
                    (body intersect under) shouldBe empty
                    (body union under) shouldBe after.ids.toSet
                    after.inDocumentOrder.map(_.id).toSet shouldBe body
                    after.nodes
                      .collect { case part: HeadPartNode => after.parentOf(part.id) }
                      .toSet
                      .subsetOf(Set(Some(head))) shouldBe true
                    after
                      .childrenOf(head)
                      .flatMap(after.node)
                      .forall(_.isInstanceOf[HeadPartNode]) shouldBe true
                  }

                  withClue(clue + "parent index: ") {
                    after.ids.filter(node => node != root && node != head).foreach { node =>
                      val parent = after.parentOf(node).getOrElse(fail(s"$node has no parent"))
                      after.childrenOf(parent) should contain(node)
                    }
                  }

                  tracked = tracked.map(result.mapping.map(_).point)
                  withClue(clue + "tracked points: ") {
                    tracked.flatMap(_.validateIn(after)) shouldBe empty
                  }

                  document = after
          }
        }
      }

      info(s"$accepted operations accepted; refused: ${refused.toVector.sorted.mkString(", ")}")
      accepted should be > 800
      refused.getOrElse("head", 0) should be > 150
      refused.getOrElse("immovable", 0) should be > 20
    }

  /** One operation that applies to this document, with what the reference model says about it. */
  private def choose(
      random: Random,
      document: Document,
      model: Model,
      nextId: () => String
  ): Option[Step] =
    val containers = document.nodes
      .collect { case element: ElementNode => element }
      .toVector
      .sortBy(_.id)
    val texts = document.nodes.collect { case text: TextNode => text }.toVector.sortBy(_.id)
    val all   = document.ids.toVector.sorted

    def pick[A](candidates: Vector[A]): Option[A] =
      Option.when(candidates.nonEmpty)(candidates(random.nextInt(candidates.length)))

    def isHead(node: NodeId): Boolean = node == head

    random.nextInt(12) match

      case 0 => // a text run anywhere: not directly under the head
        pick(containers).flatMap { parent =>
          val index   = random.nextInt(parent.children.length + 1)
          val created = nextId()
          val insert  =
            Operation.insertLeaf(parent.id, index, TextNode(NodeId(created), s"x$created"))
          if isHead(parent.id) then reject(insert, "head")
          else
            accept(insert)(
              _.placed(parent.id.value, index, created).withText(created, s"x$created")
            )
        }

      case 1 => // an empty container: a sheet under the head and only there
        pick(containers).flatMap { parent =>
          val index   = random.nextInt(parent.children.length + 1)
          val created = nextId()
          val kind    = Vector(Kind.Group, Kind.Box, Kind.Sheet)(random.nextInt(3))
          val node    = kind match
            case Kind.Sheet => LooseSheet(NodeId(created), Vector.empty)
            case Kind.Box   => LooseBox(NodeId(created), Vector.empty)
            case _          => LooseGroup(NodeId(created), Vector.empty)
          val insert = Operation.insertLeaf(parent.id, index, node)
          if isHead(parent.id) != (kind == Kind.Sheet) then reject(insert, "head")
          else
            accept(insert)(_.placed(parent.id.value, index, created).withContainer(created, kind))
        }

      case 2 => // a head part without children: under the head and only there
        pick(containers).flatMap { parent =>
          val index   = random.nextInt(parent.children.length + 1)
          val created = nextId()
          val insert  = Operation.insertLeaf(parent.id, index, LoosePart(NodeId(created), created))
          if !isHead(parent.id) then reject(insert, "head")
          else accept(insert)(_.placed(parent.id.value, index, created).withPart(created))
        }

      case 3 => // a subtree: nothing in it may be a head part or a head
        pick(containers).flatMap { parent =>
          val index     = random.nextInt(parent.children.length + 1)
          val outer     = nextId()
          val inner     = nextId()
          val outerKind = if random.nextBoolean() then Kind.Group else Kind.Sheet
          val innerKind = Vector(Kind.Text, Kind.Part, Kind.Head)(random.nextInt(3))
          val outerNode =
            if outerKind == Kind.Sheet then LooseSheet(NodeId(outer), Vector(NodeId(inner)))
            else LooseGroup(NodeId(outer), Vector(NodeId(inner)))
          val innerNode: EditorNode = innerKind match
            case Kind.Part => LoosePart(NodeId(inner), inner)
            case Kind.Head => HeadNode.empty(NodeId(inner))
            case _         => TextNode(NodeId(inner), s"y$inner")
          val insert = Operation.Insert(parent.id, index, outerNode, Vector(innerNode))
          if innerKind != Kind.Text || isHead(parent.id) != (outerKind == Kind.Sheet) then
            reject(insert, "head")
          else
            accept(insert)(
              _.placed(parent.id.value, index, outer)
                .withContainer(outer, outerKind, Vector(inner))
                .withText(inner, s"y$inner")
            )
        }

      case 4 => // remove anything: but neither root
        pick(all).flatMap { target =>
          if target == root || target == head then reject(Operation.Remove(target), "immovable")
          else accept(Operation.Remove(target))(_.remove(target.value))
        }

      case 5 => // move anything anywhere
        (for
          node      <- pick(all)
          newParent <- pick(containers.map(_.id))
        yield (node, newParent)).flatMap { (node, newParent) =>
          val sameParent = document.parentOf(node).contains(newParent)
          val capacity   =
            if sameParent then document.childrenOf(newParent).length - 1
            else document.childrenOf(newParent).length
          val index = random.nextInt(math.max(capacity, 0) + 1)
          val move  = Operation.Move(node, newParent, index)
          if node == root || node == head then reject(move, "immovable")
          else if document.subtreeOf(node).contains(newParent) then reject(move, "own-subtree")
          else if isHead(newParent) != isHeadPart(model.kinds(node.value)) then reject(move, "head")
          else accept(move)(_.move(node.value, newParent.value, index))
        }

      case 6 => // change text, wherever the run stands
        pick(texts).flatMap { text =>
          val at          = random.nextInt(text.text.length + 1)
          val inserted    = "ab".take(random.nextInt(3))
          val deletable   = math.max(0, math.min(text.text.length - at, 2))
          val deleteCount = if deletable == 0 then 0 else random.nextInt(deletable + 1)
          if inserted == text.text.substring(at, at + deleteCount) then None
          else
            accept(Operation.SpliceText(text.id, at, deleteCount, inserted))(
              _.splice(text.id.value, at, deleteCount, inserted)
            )
        }

      case 7 => // split a run
        pick(texts).flatMap { text =>
          val at      = random.nextInt(text.text.length + 1)
          val created = nextId()
          accept(Operation.SplitText(text.id, at, NodeId(created)))(
            _.split(text.id.value, at, created)
          )
        }

      case 8 => // merge two neighbouring runs
        val mergeable = for
          parent <- containers
          pair   <- parent.children.sliding(2).collect { case Vector(l, r) => (l, r) }.toVector
          if model.texts.contains(pair._1.value) && model.texts.contains(pair._2.value)
        yield pair
        pick(mergeable).flatMap { (left, right) =>
          accept(Operation.MergeText(left, right))(_.merge(left.value, right.value))
        }

      case 9 => // replace a node by one of another type with the same children
        pick(all.filter(_ != root)).flatMap { target =>
          val kids = document.childrenOf(target)
          model.kinds(target.value) match
            case Kind.Text  => reject(Operation.Replace(target, LoosePart(target, "x")), "head")
            case Kind.Part  => reject(Operation.Replace(target, TextNode(target, "x")), "head")
            case Kind.Sheet => reject(Operation.Replace(target, LooseGroup(target, kids)), "head")
            case Kind.Head  => reject(Operation.Replace(target, LooseSheet(target, kids)), "head")
            case Kind.Group if random.nextBoolean() =>
              reject(Operation.Replace(target, LooseSheet(target, kids)), "head")
            case Kind.Group =>
              accept(Operation.Replace(target, LooseBox(target, kids)))(model =>
                model.copy(kinds = model.kinds.updated(target.value, Kind.Box))
              )
            case Kind.Box =>
              accept(Operation.Replace(target, LooseGroup(target, kids)))(model =>
                model.copy(kinds = model.kinds.updated(target.value, Kind.Group))
              )
            case Kind.Root => None
        }

      case 10 => // a second head, anywhere
        pick(containers).flatMap { parent =>
          val index = random.nextInt(parent.children.length + 1)
          reject(Operation.insertLeaf(parent.id, index, HeadNode.empty(NodeId(nextId()))), "head")
        }

      case _ => // the head replaced by itself: an ordinary update
        accept(Operation.Replace(head, HeadNode(head, document.childrenOf(head))))(identity)
