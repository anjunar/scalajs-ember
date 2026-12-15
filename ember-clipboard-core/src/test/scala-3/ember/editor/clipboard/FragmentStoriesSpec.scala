package ember.editor.clipboard

import ember.editor.core.*
import ember.editor.richtext.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** A copy is taken from the story the selection is in (C-WL16, F-WL1-13). */
final class FragmentStoriesSpec extends AnyFlatSpec with Matchers:
  import FragmentStoriesSpec.*

  private def id(value: String): NodeId = NodeId(value)

  private def paragraph(name: String, text: String): Vector[EditorNode] =
    Vector(ParagraphNode(id(name), Vector(id(s"$name-t"))), TextNode(id(s"$name-t"), text))

  private val document: Document =
    val resolved = ExtensionResolver
      .resolve(Vector(RichText(NodeIdGenerator.sequential("g")), Stories))
      .fold(errors => fail(errors.map(_.render).mkString("; ")), identity)
    Document
      .build(
        resolved.schema,
        id("root"),
        Vector[EditorNode](
          RootNode(id("root"), Vector(id("p0"), id("p1"))),
          ParagraphNode(id("p0"), Vector(id("p0-t"), id("n"))),
          TextNode(id("p0-t"), "Text"),
          Note(id("n"), Vector(id("n0"), id("n1"))),
          HeadNode(id("head"), Vector(id("h"))),
          Header(id("h"), Vector(id("h0")))
        ) ++ paragraph("p1", "Mehr") ++ paragraph("n0", "Note") ++ paragraph("n1", "Weiter") ++
          paragraph("h0", "Kopf"),
        Some(id("head"))
      )
      .fold(errors => fail(errors.map(_.render).mkString("; ")), identity)

  private def copy(from: (String, Int), to: (String, Int)): DocumentFragment =
    DocumentFragment
      .extract(
        document,
        RangeSelection(Point.textBefore(id(from._1), from._2), Point.textBefore(id(to._1), to._2))
      )
      .fold(error => fail(error.message), identity)

  private def texts(fragment: DocumentFragment): Vector[String] =
    fragment.document.inDocumentOrder.collect { case text: TextNode => text.text }.toVector

  "A copy inside a note" should "be the note's blocks, not the paragraph around the note" in {
    val fragment = copy(("n0-t", 1), ("n1-t", 3))
    fragment.roots shouldBe Vector(id("n0"), id("n1"))
    texts(fragment) shouldBe Vector("ote", "Wei")
    (fragment.openStart, fragment.openEnd) shouldBe (1, 1)
  }

  "A copy in a header under the head" should "be the header's blocks" in {
    val fragment = copy(("h0-t", 1), ("h0-t", 3))
    fragment.roots shouldBe Vector(id("h0"))
    texts(fragment) shouldBe Vector("op")
  }

  "A copy of body text across a note" should "take the note whole" in {
    val fragment = copy(("p0-t", 2), ("p1-t", 2))
    fragment.roots shouldBe Vector(id("p0"), id("p1"))
    texts(fragment) shouldBe Vector("xt", "Note", "Weiter", "Me")
  }

  "A node selection in a note" should "be taken from the note" in {
    val fragment = DocumentFragment
      .extract(document, NodeSelection(Set(id("n1"))))
      .fold(error => fail(error.message), identity)
    fragment.roots shouldBe Vector(id("n1"))
    (fragment.openStart, fragment.openEnd) shouldBe (0, 0)
  }

object FragmentStoriesSpec:

  final case class Note(id: NodeId, children: Vector[NodeId])
      extends OpaqueElementNode
      with StoryNode

  object Note extends ElementNodeType[Note]:
    val typeId: NodeTypeId                      = NodeTypeId("ember.test.clipboard-note/1")
    def project(node: EditorNode): Option[Note] = node match
      case note: Note => Some(note)
      case _          => None
    def rekey(node: Note, id: NodeId): Note                      = node.copy(id = id)
    def withChildren(node: Note, children: Vector[NodeId]): Note = node.copy(children = children)

  final case class Header(id: NodeId, children: Vector[NodeId])
      extends ElementNode
      with HeadPartNode
      with StoryNode

  object Header extends ElementNodeType[Header]:
    val typeId: NodeTypeId                        = NodeTypeId("ember.test.clipboard-header/1")
    def project(node: EditorNode): Option[Header] = node match
      case header: Header => Some(header)
      case _              => None
    def rekey(node: Header, id: NodeId): Header                      = node.copy(id = id)
    def withChildren(node: Header, children: Vector[NodeId]): Header =
      node.copy(children = children)

  object Stories extends Extension:
    val id: ExtensionId                             = ExtensionId("ember.test.clipboard-stories")
    override val dependsOn: Vector[ExtensionId]     = Vector(ExtensionId("ember.rich-text"))
    override def contribute: ExtensionContributions =
      ExtensionContributions(nodeTypes = Vector(HeadNode, Note, Header))
