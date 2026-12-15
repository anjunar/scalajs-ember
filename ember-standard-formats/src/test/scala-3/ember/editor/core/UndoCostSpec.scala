package ember.editor.core

import ember.editor.history.*
import ember.editor.richtext.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.collection.immutable.AbstractMap

/** C-WL13 of docs/WORD-LEVEL-PLAN.md: undo and redo of an edit cost what the edit cost.
  *
  * The witness is the one `LocalHistoryCostSpec` of ember-history uses for recording: a node map
  * that counts every walk over its entries, under a document of 100,000 nodes. In 2.x an undo
  * walked it several times (`DocumentDiff.between` builds the key sets of both states); now a
  * restore from one end of a history entry to the other compares the nodes the entry names.
  *
  * In the core's package, like that suite, to reach `Document.trusted` and the node map.
  */
final class UndoCostSpec extends AnyFlatSpec with Matchers:

  private class Counter:
    var scans = 0

  private class ObservedMap[V](underlying: Map[NodeId, V], counter: Counter)
      extends AbstractMap[NodeId, V]:
    override def size                   = underlying.size
    def get(key: NodeId): Option[V]     = underlying.get(key)
    def iterator: Iterator[(NodeId, V)] =
      counter.scans += 1
      underlying.iterator
    def removed(key: NodeId): Map[NodeId, V] = new ObservedMap(underlying.removed(key), counter)
    def updated[V1 >: V](key: NodeId, value: V1): Map[NodeId, V1] =
      new ObservedMap(underlying.updated(key, value), counter)
    // `Insert` adds a subtree with `++`. A hash map takes the new entries one by one; the generic
    // `concat` this wrapper would inherit builds a new map from a walk over the old one, which is
    // the wrapper's cost and not the document's. So the real map does it, and the result is
    // observed again.
    override def concat[V1 >: V](suffix: IterableOnce[(NodeId, V1)]): Map[NodeId, V1] =
      new ObservedMap(underlying.concat(suffix), counter)

  private final class Fixture:
    val history: History = new History(HistoryConfig.default)
    private val resolved =
      ExtensionResolver
        .resolve(Vector(RichText(NodeIdGenerator.sequential("g")), history))
        .toOption
        .get
    private val blocks = Vector.tabulate(50000)(i => NodeId(s"p$i"))
    private val nodes  = Vector(RootNode(NodeId("root"), blocks)) ++ blocks.zipWithIndex.flatMap {
      (id, i) =>
        Vector(ParagraphNode(id, Vector(NodeId(s"t$i"))), TextNode(NodeId(s"t$i"), "hello"))
    }
    private val original = Document.unsafe(resolved.schema, NodeId("root"), nodes)
    val counter          = new Counter()
    private val observed = Document.trusted(
      original.schema,
      original.rootId,
      new ObservedMap(original.byId, counter),
      original.parents
    )
    val session: EditorSession =
      EditorSession.create(observed, resolved, resolved.sessionConfig()).toOption.get

    var commits = Vector.empty[Commit]
    session.onCommit(commit => commits :+= commit)

    def caret(run: String, offset: Int): Unit =
      session
        .update(_.select(RangeSelection.caret(Point.textBefore(NodeId(run), offset))): Unit)
        .isRight shouldBe true

    def text(run: String): String =
      session.document.node(NodeId(run)).collect { case node: TextNode => node.text }.get

  "Undo and redo of one keystroke" should "not walk the node map of a document of 100,000 nodes" in {
    val f = new Fixture
    f.session.document.size shouldBe 100001
    f.caret("t25000", 5)
    f.counter.scans = 0

    f.session.dispatch(RichText.InsertText, "x").isRight shouldBe true
    f.text("t25000") shouldBe "hellox"
    f.counter.scans shouldBe 0

    f.history.undo() shouldBe Right(true)
    f.text("t25000") shouldBe "hello"
    f.counter.scans shouldBe 0
    f.commits.last.changes.changedNodes shouldBe Set(NodeId("t25000"))
    f.commits.last.changes.documentReplaced shouldBe true

    f.history.redo() shouldBe Right(true)
    f.text("t25000") shouldBe "hellox"
    f.counter.scans shouldBe 0

    // And through the command, which restores inside a running draft.
    f.session.dispatch(HistoryCommands.Undo).map(_.wasHandled) shouldBe Right(true)
    f.text("t25000") shouldBe "hello"
    f.session.dispatch(HistoryCommands.Redo).map(_.wasHandled) shouldBe Right(true)
    f.text("t25000") shouldBe "hellox"
    f.counter.scans shouldBe 0
    f.session.dispose()
  }

  it should "not walk it for a paragraph split and joined again either" in {
    val f = new Fixture
    f.caret("t25000", 2)
    f.counter.scans = 0

    var walks                                   = Vector.empty[(String, Int)]
    def step(name: String)(body: => Unit): Unit =
      val before = f.counter.scans
      body
      walks :+= name -> (f.counter.scans - before)

    step("split")(f.session.dispatch(RichText.InsertParagraph).isRight shouldBe true)
    f.session.document.size shouldBe 100003
    step("undo")(f.history.undo() shouldBe Right(true))
    f.session.document.size shouldBe 100001
    f.text("t25000") shouldBe "hello"
    step("redo")(f.history.redo() shouldBe Right(true))
    f.session.document.size shouldBe 100003
    step("undo again")(f.history.undo() shouldBe Right(true))
    walks shouldBe Vector("split" -> 0, "undo" -> 0, "redo" -> 0, "undo again" -> 0)
    f.session.dispose()
  }

  "An undo from somewhere else than the entry's end" should "compare every node, as before" in {
    val f = new Fixture
    f.caret("t25000", 5)
    f.session.dispatch(RichText.InsertText, "x").isRight shouldBe true

    // A commit the history is told to ignore moves the session away from the entry's end.
    f.session
      .update(TransactionMeta.user.withHistory(HistoryPolicy.Ignore))(
        _.spliceText(NodeId("t100"), 0, 1, "J"): Unit
      )
      .isRight shouldBe true
    f.text("t100") shouldBe "Jello"
    f.counter.scans = 0

    f.history.undo() shouldBe Right(true)
    // The snapshot before the keystroke comes back whole: the ignored change goes with it, and the
    // change set says so, which the entry's own nodes could not.
    f.text("t25000") shouldBe "hello"
    f.text("t100") shouldBe "hello"
    f.commits.last.changes.changedNodes shouldBe Set(NodeId("t25000"), NodeId("t100"))
    f.counter.scans should be > 0
    f.session.dispose()
  }
