package ember.editor.view

import ember.editor.core.*
import ember.editor.richtext.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.collection.mutable

/** The keyed projection's steps on a backend of plain objects, on both platforms.
  *
  * The browser suite checks the same steps on the DOM (`projection.spec.mjs`) and the JavaFX suite
  * on JavaFX nodes (`FxProjectionSpec`); this one checks what the projection asks a backend to do,
  * which neither platform shows directly: which views it builds, updates, splices and moves.
  */
final class KeyedProjectionSpec extends AnyFlatSpec with Matchers {

  /** A view: the node it shows, and the group of its children if it has one. */
  private final class View(val id: NodeId, var value: EditorNode):
    var group: Group   = null
    var spliced: Int   = 0
    var updates: Int   = 0
    var refreshes: Int = 0
    var text: String   = value match
      case run: TextNode => run.text
      case _             => ""
    def kind: String = value.getClass.getSimpleName

  /** A group: its views in order, keyed by node ID. */
  private final class Group(val owner: NodeId):
    val order               = mutable.ArrayBuffer.empty[View]
    def ids: Vector[NodeId] = order.map(_.id).toVector

  /** Builds, keeps and counts views; with `owning`, a paragraph owns its runs. */
  private final class Backend(owning: Boolean) extends ProjectionBackend[View, Group]:
    val built   = mutable.ArrayBuffer.empty[NodeId]
    val dropped = mutable.ArrayBuffer.empty[NodeId]
    var moves   = 0

    def create(node: EditorNode): View =
      built += node.id
      new View(node.id, node)

    def update(view: View, node: EditorNode): Boolean =
      if view.value.getClass != node.getClass then false
      else
        view.updates += 1
        view.value = node
        node match
          case run: TextNode => view.text = run.text
          case _             => ()
        true

    def attach(
        view: View,
        element: ElementNode,
        items: Vector[EditorNode],
        build: EditorNode => View,
        update: (View, EditorNode) => Unit
    ): Group =
      val group = new Group(element.id)
      view.group = group
      builders(group) = (build, update)
      items.foreach(item => group.order += build(item))
      group

    private val builders =
      mutable.HashMap.empty[Group, (EditorNode => View, (View, EditorNode) => Unit)]

    def setItems(group: Group, items: Vector[EditorNode]): Unit =
      val (build, update) = builders(group)
      val wanted          = items.map(_.id).toSet
      group.order.filterNot(view => wanted(view.id)).foreach(view => dropped += view.id)
      val kept = group.order.filter(view => wanted(view.id)).map(view => view.id -> view).toMap
      val next = items.map { item =>
        kept.get(item.id) match
          case Some(view) =>
            if view.value != item then update(view, item)
            view
          case None => build(item)
      }
      group.order.clear()
      group.order ++= next

    def viewIn(group: Group, id: NodeId): Option[View] = group.order.find(_.id == id)

    def transfer(source: Group, id: NodeId, destination: Group, index: Int): Unit =
      val view = viewIn(source, id).get
      source.order -= view
      destination.order.insert(index, view)
      moves += 1

    def splice(view: View, committed: Option[String], splices: Vector[TextSplice]): Unit =
      if !committed.contains(view.text) then
        splices.foreach { splice =>
          view.text = view.text.patch(splice.start, splice.inserted, splice.deleteCount)
        }
        view.spliced += 1

    override def ownsSubtrees: Boolean = owning

    override def ownsSubtree(view: View): Boolean = view.value.isInstanceOf[ParagraphNode]

    override def refreshSubtree(view: View, element: ElementNode, document: DocumentRead): Unit =
      view.refreshes += 1
      view.text =
        element.children.flatMap(document.node).collect { case run: TextNode => run.text }.mkString

  /** A derived index of the test: the length of the first run, which "the third paragraph shows",
    * so that a change of it invalidates `p2`.
    */
  private object FirstLength extends DerivedIndex[Int]:
    val name: String                         = "test.first-length"
    val initial: Int                         = 0
    def compute(document: DocumentRead): Int =
      document.node(NodeId("t0")).collect { case run: TextNode => run.text.length }.getOrElse(0)
    def invalidated(before: Int, after: Int): Set[NodeId] =
      if before == after then Set.empty else Set(NodeId("p2"))

  private object FirstLengthExtension extends Extension:
    val id: ExtensionId                             = ExtensionId("test.first-length")
    override def contribute: ExtensionContributions =
      ExtensionContributions(fields = Vector(FirstLength))

  private final class Fixture(owning: Boolean = false, extra: Vector[Extension] = Vector.empty):
    val generator: NodeIdGenerator = NodeIdGenerator.sequential("n")

    private val resolved = ExtensionResolver
      .resolve(RichText(generator) +: extra)
      .getOrElse(throw new AssertionError("extensions do not resolve"))

    val session: EditorSession = EditorSession
      .create(
        Document.unsafe(
          resolved.schema,
          NodeId("root"),
          Vector(
            RootNode(NodeId("root"), Vector(NodeId("p0"), NodeId("p1"), NodeId("p2"))),
            ParagraphNode(NodeId("p0"), Vector(NodeId("t0"))),
            TextNode(NodeId("t0"), "Hallo"),
            ParagraphNode(NodeId("p1"), Vector(NodeId("t1"))),
            TextNode(NodeId("t1"), "Welt"),
            ParagraphNode(NodeId("p2"), Vector(NodeId("t2"))),
            TextNode(NodeId("t2"), "Drei")
          )
        ),
        resolved,
        resolved.sessionConfig()
      )
      .getOrElse(throw new AssertionError("session does not start"))

    val backend    = new Backend(owning)
    val projection = new KeyedProjection[View, Group](backend)
    val root: View = projection.mount(session.document)
    session.onCommit(projection.apply): Unit

    def view(id: String): View = projection.viewFor(NodeId(id)).get

    def update(body: Transaction => Unit): Unit =
      session.update(body).getOrElse(throw new AssertionError("update failed")): Unit

  "A keyed projection" should "build every node once, in document order" in {
    val fixture = new Fixture()
    fixture.backend.built.map(_.value) shouldBe Vector("root", "p0", "t0", "p1", "t1", "p2", "t2")
    fixture.projection.size shouldBe 7
    fixture.root.group.ids.map(_.value) shouldBe Vector("p0", "p1", "p2")
  }

  it should "splice a run's text into its view and touch nothing else" in {
    val fixture = new Fixture()
    val before  = fixture.backend.built.length
    fixture.update(_.spliceText(NodeId("t1"), 4, 0, "!"): Unit)
    fixture.view("t1").text shouldBe "Welt!"
    fixture.view("t1").spliced shouldBe 1
    fixture.backend.built.length shouldBe before
    Vector("p0", "p1", "p2", "t0", "t2").foreach(id => fixture.view(id).updates shouldBe 0)
  }

  it should "not splice a view that shows the committed text already" in {
    val fixture = new Fixture()
    fixture.view("t1").text = "Welt!"
    fixture.update(_.spliceText(NodeId("t1"), 4, 0, "!"): Unit)
    fixture.view("t1").spliced shouldBe 0
    fixture.view("t1").text shouldBe "Welt!"
  }

  it should "keep a paragraph's view when it moves into a container created in the same commit" in {
    val fixture   = new Fixture()
    val paragraph = fixture.view("p1")
    fixture.update { tx =>
      tx.insert(NodeId("root"), 1, QuoteNode(NodeId("q"), Vector.empty)): Unit
      tx.move(NodeId("p1"), NodeId("q"), 0): Unit
    }
    fixture.root.group.ids.map(_.value) shouldBe Vector("p0", "q", "p2")
    fixture.view("q").group.order.toVector shouldBe Vector(paragraph)
    (fixture.view("p1") eq paragraph) shouldBe true
    fixture.backend.built.count(_ == NodeId("p1")) shouldBe 1
    fixture.backend.moves shouldBe 1
  }

  it should "forget a removed node and keep its siblings" in {
    val fixture  = new Fixture()
    val siblings = Vector("p0", "p2").map(fixture.view)
    fixture.update(_.remove(NodeId("p1")): Unit)
    fixture.projection.viewFor(NodeId("p1")) shouldBe None
    fixture.root.group.order.toVector shouldBe siblings
  }

  it should "replace a view that cannot show its node any more, and only that one" in {
    val fixture   = new Fixture()
    val neighbour = fixture.view("p2")
    val old       = fixture.view("p1")
    fixture.update(tx =>
      tx.replace(
        NodeId("p1"),
        HeadingNode(NodeId("p1"), Vector(NodeId("t1")), HeadingLevel.H2)
      ): Unit
    )
    val replaced = fixture.view("p1")
    (replaced eq old) shouldBe false
    replaced.kind shouldBe "HeadingNode"
    (fixture.view("p2") eq neighbour) shouldBe true
    fixture.root.group.ids.map(_.value) shouldBe Vector("p0", "p1", "p2")
  }

  it should "rebuild a node's view on request, and refuse an unknown node" in {
    val fixture = new Fixture()
    val old     = fixture.view("p0")
    fixture.projection.rebuild(NodeId("p0")) shouldBe true
    (fixture.view("p0") eq old) shouldBe false
    fixture.projection.rebuild(NodeId("missing")) shouldBe false
  }

  it should "forget everything on clear" in {
    val fixture = new Fixture()
    fixture.projection.clear()
    fixture.projection.size shouldBe 0
    fixture.projection.document shouldBe None
  }

  it should "mount at a node other than the root" in {
    val fixture    = new Fixture()
    val backend    = new Backend(owning = false)
    val projection = new KeyedProjection[View, Group](backend)
    val view       = projection.mount(fixture.session.document, Some(NodeId("p1")))
    view.id shouldBe NodeId("p1")
    backend.built.map(_.value) shouldBe Vector("p1", "t1")
    an[EditorContractViolation] should be thrownBy
      projection.mount(fixture.session.document, Some(NodeId("missing")))
  }

  it should "bring given views up to date without a change set" in {
    val fixture = new Fixture(owning = true)
    fixture.projection.refresh(Vector(NodeId("p0"), NodeId("t0"), NodeId("missing")))
    fixture.view("p0").updates shouldBe 1
    fixture.view("p0").refreshes shouldBe 2
    fixture.view("p1").updates shouldBe 0
    fixture.view("p1").refreshes shouldBe 1
  }

  "An owning view" should "show its runs itself and be refreshed once per commit that changes them" in {
    val fixture = new Fixture(owning = true)
    fixture.backend.built.map(_.value) shouldBe Vector("root", "p0", "p1", "p2")
    fixture.projection.viewFor(NodeId("t1")) shouldBe None
    fixture.view("p1").text shouldBe "Welt"
    fixture.view("p1").refreshes shouldBe 1

    fixture.update { tx =>
      tx.spliceText(NodeId("t1"), 4, 0, "!"): Unit
      tx.spliceText(NodeId("t1"), 0, 0, "Die "): Unit
    }
    fixture.view("p1").text shouldBe "Die Welt!"
    fixture.view("p1").refreshes shouldBe 2
    fixture.view("p0").refreshes shouldBe 1
    fixture.view("p2").refreshes shouldBe 1
  }

  it should "be refreshed when a run moves in from another owner" in {
    val fixture = new Fixture(owning = true)
    fixture.update { tx =>
      tx.move(NodeId("t2"), NodeId("p1"), 1): Unit
      tx.remove(NodeId("p2")): Unit
    }
    fixture.view("p1").text shouldBe "WeltDrei"
    fixture.projection.viewFor(NodeId("p2")) shouldBe None
    fixture.root.group.ids.map(_.value) shouldBe Vector("p0", "p1")
  }

  "A derived index" should "have the projection bring what it invalidated up to date, with the runs" in {
    val fixture = new Fixture(extra = Vector(FirstLengthExtension))
    fixture.update(_.spliceText(NodeId("t0"), 5, 0, "!"): Unit)
    fixture.view("p2").updates shouldBe 1
    fixture.view("t2").updates shouldBe 1
    Vector("p0", "p1", "t1").foreach(id => fixture.view(id).updates shouldBe 0)
    fixture.update(_.spliceText(NodeId("t1"), 0, 0, "-"): Unit)
    fixture.view("p2").updates shouldBe 1
  }

  it should "refresh an owning view whose block it invalidated" in {
    val fixture = new Fixture(owning = true, extra = Vector(FirstLengthExtension))
    fixture.update(_.spliceText(NodeId("t0"), 5, 0, "!"): Unit)
    fixture.view("p2").updates shouldBe 1
    fixture.view("p2").refreshes shouldBe 2
    fixture.view("p1").refreshes shouldBe 1
  }
}
