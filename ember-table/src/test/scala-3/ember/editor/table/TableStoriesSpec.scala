package ember.editor.table

import ember.editor.core.*
import ember.editor.richtext.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** The table's walks over text follow the flow of a story (C-WL16, F-WL1-13): a note in a cell is
  * one unit, and its text is not the cell's.
  */
final class TableStoriesSpec extends AnyFlatSpec with Matchers:
  import TableStoriesSpec.*

  private def id(value: String): NodeId = NodeId(value)

  private def runs(texts: (String, String)*): Vector[EditorNode] =
    texts.toVector.map((run, text) => TextNode(id(run), text))

  /** A cell whose paragraph holds the given children; the notes in it hold one paragraph each. */
  private def cell(name: String, children: Vector[EditorNode]): Vector[EditorNode] =
    Vector(
      TableCellNode(id(name), Vector(id(s"$name-p"))),
      ParagraphNode(id(s"$name-p"), children.collect { case node if !isInner(node) => node.id })
    ) ++ children

  // The nodes inside a note are named `note/...`; they are not children of the cell's paragraph.
  private def isInner(node: EditorNode): Boolean = node.id.value.contains("/")

  private def note(name: String, text: String): Vector[EditorNode] =
    Vector(
      Note(id(name), Vector(id(s"$name/p"))),
      ParagraphNode(id(s"$name/p"), Vector(id(s"$name/t"))),
      TextNode(id(s"$name/t"), text)
    )

  private def open(nodes: Vector[EditorNode]): EditorSession =
    val generator = NodeIdGenerator.sequential("g")
    val resolved  = ExtensionResolver
      .resolve(Vector(RichText(generator), TableExtension(generator), Notes))
      .fold(errors => fail(errors.map(_.render).mkString("; ")), identity)
    EditorSession
      .create(
        Document
          .build(resolved.schema, id("root"), nodes)
          .fold(e => fail(e.map(_.render).mkString("; ")), identity),
        resolved,
        resolved.sessionConfig(errorSink = error => fail(error.render))
      )
      .fold(errors => fail(errors.map(_.render).mkString("; ")), identity)

  private val withNotes: Vector[EditorNode] =
    Vector[EditorNode](
      RootNode(id("root"), Vector(id("t"))),
      TableNode(
        id("t"),
        Vector(id("r")),
        header = false,
        Vector(ColumnAlignment.Default, ColumnAlignment.Default)
      ),
      TableRowNode(id("r"), Vector(id("c0"), id("c1")))
    ) ++ cell("c0", note("n0", "Erste Note") ++ runs("c0-t" -> "A")) ++
      cell("c1", runs("c1-t" -> "B") ++ note("n1", "Letzte Note"))

  "The first and the last run of a cell" should "pass over a note in it" in {
    val document = open(withNotes).document
    Tables.firstRun(document, id("c0")) shouldBe Some(id("c0-t"))
    Tables.lastRun(document, id("c1")) shouldBe Some(id("c1-t"))
    Tables.startOf(document, id("c0")) shouldBe Point.textBefore(id("c0-t"), 0)
  }

  "Inserting a table" should "not take a paragraph that holds only a note for an empty one" in {
    val session = open(
      Vector[EditorNode](
        RootNode(id("root"), Vector(id("p"))),
        ParagraphNode(id("p"), Vector(id("p-t"), id("n"))),
        TextNode(id("p-t"), "")
      ) ++ note("n", "")
    )
    TableTestKit.caret(session, "p-t", 0)

    TableTestKit.exec(session, TableCommands.InsertTable, TableSize(1, 1)) shouldBe
      CommandResult.Handled

    val blocks = session.document.childrenOf(id("root"))
    blocks.head shouldBe id("p")
    session.document.node(blocks(1)).exists(_.isInstanceOf[TableNode]) shouldBe true
    session.document.contains(id("n")) shouldBe true
  }

  "A range that leaves a table" should "take a note in a cell with the text, not empty it" in {
    // F-WL1-5: a note is isolating, as a cell is, but opaque as well. A range that leaves the
    // table keeps the cells and empties them; a note it covers goes as a whole, like a picture.
    val session = open(
      Vector[EditorNode](
        RootNode(id("root"), Vector(id("p"), id("t"))),
        ParagraphNode(id("p"), Vector(id("p-t"))),
        TextNode(id("p-t"), "Vorher"),
        TableNode(
          id("t"),
          Vector(id("r")),
          header = false,
          Vector(ColumnAlignment.Default, ColumnAlignment.Default)
        ),
        TableRowNode(id("r"), Vector(id("c0"), id("c1")))
      ) ++ cell("c0", runs("c0-t" -> "A")) ++
        cell("c1", note("n1", "Letzte Note") ++ runs("c1-t" -> "B"))
    )
    TableTestKit.range(session, "p-t" -> 3, "c1-t" -> 0)

    TableTestKit.exec(session, RichText.DeleteBackward) shouldBe CommandResult.Handled

    val document = session.document
    document.contains(id("n1")) shouldBe false
    document.contains(id("n1/t")) shouldBe false
    document.childrenOf(id("c1-p")) shouldBe Vector(id("c1-t"))
    TableTestKit.textOf(document, id("p")) shouldBe "Vor"
    TableTestKit.textOf(document, id("c1")) shouldBe "B"
    document.contains(id("c0")) shouldBe true
  }

object TableStoriesSpec:

  /** A note: a story of its own, and one unit in the paragraph that holds it. */
  final case class Note(id: NodeId, children: Vector[NodeId])
      extends OpaqueElementNode
      with StoryNode

  object Note extends ElementNodeType[Note]:
    val typeId: NodeTypeId                      = NodeTypeId("ember.test.table-note/1")
    def project(node: EditorNode): Option[Note] = node match
      case note: Note => Some(note)
      case _          => None
    def rekey(node: Note, id: NodeId): Note                      = node.copy(id = id)
    def withChildren(node: Note, children: Vector[NodeId]): Note = node.copy(children = children)

  object Notes extends Extension:
    val id: ExtensionId                             = ExtensionId("ember.test.table-notes")
    override val dependsOn: Vector[ExtensionId]     = Vector(ExtensionId("ember.rich-text"))
    override def contribute: ExtensionContributions =
      ExtensionContributions(nodeTypes = Vector(Note))
