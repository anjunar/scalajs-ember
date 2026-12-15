package ember.editor.core

import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.util.Random

/** Derived indexes and their invalidation channel (docs/WORD-LEVEL-PLAN.md, C-WL5).
  *
  * The test index numbers the text runs of a document in reading order -- the shape of list labels
  * and note numbers: one removed run renumbers every run after it, although none of them changed.
  */
final class DerivedIndexSpec extends AnyFlatSpec with Matchers:

  private val schema = Schema.unsafe(RootNode, TextNode, LooseGroup)

  private def id(value: String): NodeId = NodeId(value)

  private val root = id("root")

  /** The ordinal of every run in reading order. Incremental where a change moves no run. */
  private object Ordinals extends DerivedIndex[Map[NodeId, Int]]:
    val name                      = "ordinals"
    val initial: Map[NodeId, Int] = Map.empty
    var computed: Int             = 0
    override def toString: String = name

    def compute(document: DocumentRead): Map[NodeId, Int] =
      computed += 1
      document
        .subtreeOf(document.rootId)
        .filter(node => document.node(node).exists(_.isInstanceOf[TextNode]))
        .zipWithIndex
        .toMap

    override def update(
        previous: Map[NodeId, Int],
        document: DocumentRead,
        changes: ChangeSet
    ): Map[NodeId, Int] =
      val structural = changes.created.nonEmpty || changes.removed.nonEmpty ||
        changes.moved.nonEmpty || changes.childListChanged.nonEmpty
      if structural then compute(document) else previous

    def invalidated(before: Map[NodeId, Int], after: Map[NodeId, Int]): Set[NodeId] =
      (before.keySet ++ after.keySet).filter(node => before.get(node) != after.get(node))

  private def start: Document = Document.unsafe(
    schema,
    root,
    Vector(
      RootNode(root, Vector(id("g1"), id("t3"))),
      LooseGroup(id("g1"), Vector(id("t1"), id("t2"))),
      TextNode(id("t1"), "eins"),
      TextNode(id("t2"), "zwei"),
      TextNode(id("t3"), "drei")
    )
  )

  private def session(document: Document = start): EditorSession =
    EditorSession.create(document, SessionConfig(fields = Vector(Ordinals)))

  private def commit(session: EditorSession)(body: Transaction => Unit): Commit =
    session.update(body).fold(error => fail(error.render), identity)

  "A derived index" should "start in a session as computed from its first document" in {
    session().state.fields(Ordinals) shouldBe Map(id("t1") -> 0, id("t2") -> 1, id("t3") -> 2)
  }

  it should "be the same function of the document outside a session" in {
    Ordinals.compute(start) shouldBe session().state.fields(Ordinals)
  }

  it should "name the nodes whose derived data a commit changed, though they are unchanged" in {
    val s       = session()
    val changed = commit(s)(_.remove(id("t1")): Unit)

    changed.changes.changedNodes should not contain id("t2")
    changed.invalidated shouldBe Set(id("t1"), id("t2"), id("t3"))
    changed.invalidatedBy(Ordinals) shouldBe changed.invalidated
  }

  it should "name nothing when the index did not change" in {
    val s       = session()
    val spliced = commit(s)(_.spliceText(id("t2"), 0, 0, "x"): Unit)

    spliced.documentChanged shouldBe true
    spliced.invalidated shouldBe empty
    (spliced.current.fields(Ordinals) eq spliced.previous.fields(Ordinals)) shouldBe true
  }

  it should "not be touched by a commit that leaves the document alone" in {
    val s      = session()
    val before = Ordinals.computed
    val moved  = commit(s)(_.select(RangeSelection.caret(Point.textBefore(id("t1"), 1))): Unit)

    moved.documentChanged shouldBe false
    moved.invalidated shouldBe empty
    Ordinals.computed shouldBe before
  }

  it should "be computed from scratch after a restore" in {
    val s    = session()
    val gone = commit(s)(_.remove(id("g1")): Unit)
    gone.current.fields(Ordinals) shouldBe Map(id("t3") -> 0)

    val back = commit(s)(_.restore(start, None): Unit)
    back.current.fields(Ordinals) shouldBe Ordinals.compute(start)
    back.invalidated shouldBe Set(id("t1"), id("t2"), id("t3"))
  }

  it should "be empty without a session index" in {
    val plain = EditorSession.create(start)
    plain.update(_.remove(id("t1")): Unit).map(_.invalidated) shouldBe Right(Set.empty)
  }

  // ---------------------------------------------------------------------------------------
  // The incremental index against the one from scratch
  // ---------------------------------------------------------------------------------------

  "The incremental index" should "equal the one from scratch after every random edit" in {
    val random = new Random(20261215L)
    var fresh  = 0

    (1 to 40).foreach { round =>
      val s = session()
      (1 to 60).foreach { step =>
        val document = s.document
        val runs     = Ordinals.compute(document).keys.toVector.sortBy(_.value)
        val groups   = document.nodes.collect { case group: LooseGroup => group.id }.toVector
        val parents  = root +: groups
        def anyRun   = runs(random.nextInt(runs.length))
        def anyParent: NodeId               = parents(random.nextInt(parents.length))
        def freshId(prefix: String): NodeId =
          fresh += 1
          id(s"$prefix-$fresh")

        val before = s.state
        val result = s.update { tx =>
          random.nextInt(7) match
            case 0 if runs.nonEmpty =>
              tx.spliceText(anyRun, 0, 0, "a"): Unit
            case 1 =>
              val parent = anyParent
              tx.insert(
                parent,
                random.nextInt(document.childrenOf(parent).length + 1),
                TextNode(freshId("t"), "neu")
              ): Unit
            case 2 if runs.length > 1 =>
              tx.remove(anyRun): Unit
            case 3 if runs.nonEmpty =>
              val parent = anyParent
              val run    = anyRun
              val size   = document.childrenOf(parent).count(_ != run)
              tx.move(run, parent, random.nextInt(size + 1)): Unit
            case 4 if runs.nonEmpty =>
              val run = anyRun
              document.node(run).collect {
                case text: TextNode if text.text.length > 1 =>
                  tx.splitText(run, 1, freshId("s")): Unit
              }
            case 5 =>
              val group = freshId("g")
              tx.insert(root, 0, LooseGroup(group, Vector.empty)): Unit
            case _ =>
              tx.restore(start, None): Unit
        }

        result match
          case Left(error)   => fail(s"round $round, step $step: ${error.render}")
          case Right(commit) =>
            val now = s.state.fields(Ordinals)
            withClue(s"round $round, step $step: ") {
              now shouldBe Ordinals.compute(s.document)
              commit.invalidated shouldBe Ordinals.invalidated(
                Ordinals.compute(before.document),
                Ordinals.compute(s.document)
              )
            }
      }
    }
  }
