package ember.editor.search

import ember.editor.core.*
import ember.editor.history.*
import ember.editor.richtext.*
import org.scalatest.Assertions.fail

/** A note: an opaque inline element whose children are blocks, a story of its own. Test only. */
final case class TestNote(id: NodeId, children: Vector[NodeId])
    extends OpaqueElementNode
    with StoryNode

object TestNote extends ElementNodeType[TestNote]:
  val typeId: NodeTypeId                          = NodeTypeId("ember.test.search-note/1")
  def project(node: EditorNode): Option[TestNote] = node match
    case note: TestNote => Some(note)
    case _              => None
  def rekey(node: TestNote, id: NodeId): TestNote                      = node.copy(id = id)
  def withChildren(node: TestNote, children: Vector[NodeId]): TestNote =
    node.copy(children = children)

/** A header: a head part whose children are blocks, a story under the head. Test only. */
final case class TestHeader(id: NodeId, children: Vector[NodeId])
    extends ElementNode
    with HeadPartNode
    with StoryNode

object TestHeader extends ElementNodeType[TestHeader]:
  val typeId: NodeTypeId                            = NodeTypeId("ember.test.search-header/1")
  def project(node: EditorNode): Option[TestHeader] = node match
    case header: TestHeader => Some(header)
    case _                  => None
  def rekey(node: TestHeader, id: NodeId): TestHeader                      = node.copy(id = id)
  def withChildren(node: TestHeader, children: Vector[NodeId]): TestHeader =
    node.copy(children = children)

final class TestStories extends Extension:
  val id: ExtensionId                             = ExtensionId("ember.test.search-stories")
  override val dependsOn: Vector[ExtensionId]     = Vector(ExtensionId("ember.rich-text"))
  override def contribute: ExtensionContributions =
    ExtensionContributions(nodeTypes = Vector(HeadNode, TestNote, TestHeader))

/** A session over a document with stories, for the search suites.
  *
  * {{{
  * head ── header ── hp "Ember im Kopf"
  * root ── p0 "Ember sucht. ember findet." (one run)
  *      ├─ p1 "Die " · "Ember" (strong) · "-Suche" · note n1
  *      │                                     n1 ── n1p "Eine Ember-Fussnote."
  *      └─ p2 "Embers Ende, EMBER."
  * }}}
  */
object SearchFixture:

  def id(value: String): NodeId = NodeId(value)

  final class Fixture(val session: EditorSession, val history: History):
    def document: Document = session.document

    def text(run: String): String =
      document.node(id(run)).collect { case text: TextNode => text.text }.getOrElse("")

    /** The text of every block, in story order. */
    def blocks: Vector[String] =
      Search
        .blocks(document)
        .map((_, block) => ember.editor.decoration.BlockText.of(document, block).text)

    def caret(run: String, offset: Int): Unit =
      session.update(_.select(RangeSelection.caret(Point.textAfter(id(run), offset))): Unit) match
        case Right(_)    => ()
        case Left(error) => fail(error.render)

    def undo(): Unit =
      session.dispatch(HistoryCommands.Undo) match
        case Right(_)    => ()
        case Left(error) => fail(error.render)

    def edit(body: Transaction => Either[UpdateError, Unit]): Unit =
      session.update(tx => body(tx).fold(error => fail(error.render), identity)) match
        case Right(_)    => ()
        case Left(error) => fail(error.render)

  def open(): Fixture =
    val generator = NodeIdGenerator.sequential("g")
    val history   = new History(HistoryConfig.default)
    val resolved  = ExtensionResolver
      .resolve(Vector(RichText(generator), history, new TestStories))
      .fold(errors => fail(errors.map(_.render).mkString("; ")), identity)
    def paragraph(name: String, runs: TextNode*): Vector[EditorNode] =
      ParagraphNode(id(name), runs.map(_.id).toVector) +: runs.toVector
    val nodes = Vector[EditorNode](
      RootNode(id("root"), Vector(id("p0"), id("p1"), id("p2"))),
      ParagraphNode(id("p1"), Vector(id("t1a"), id("t1b"), id("t1c"), id("n1"))),
      TextNode(id("t1a"), "Die "),
      TextNode(id("t1b"), "Ember", MarkSet.of(StandardMarks.Strong)),
      TextNode(id("t1c"), "-Suche"),
      TestNote(id("n1"), Vector(id("n1p"))),
      HeadNode(id("head"), Vector(id("header"))),
      TestHeader(id("header"), Vector(id("hp")))
    ) ++
      paragraph("p0", TextNode(id("t0"), "Ember sucht. ember findet.")) ++
      paragraph("n1p", TextNode(id("n1t"), "Eine Ember-Fussnote.")) ++
      paragraph("p2", TextNode(id("t2"), "Embers Ende, EMBER.")) ++
      paragraph("hp", TextNode(id("ht"), "Ember im Kopf"))
    val document = Document
      .build(resolved.schema, id("root"), nodes, Some(id("head")))
      .fold(errors => fail(errors.map(_.render).mkString("; ")), identity)
    val session = EditorSession
      .create(document, resolved, resolved.sessionConfig(errorSink = error => fail(error.render)))
      .fold(errors => fail(errors.map(_.render).mkString("; ")), identity)
    new Fixture(session, history)
