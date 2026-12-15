package ember.editor.browser

import ember.editor.core.*
import ember.editor.richtext.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** A composition protects blocks of the story it is in (C-WL16, F-WL1-13). */
final class CompositionStoriesSpec extends AnyFlatSpec with Matchers:
  import CompositionStoriesSpec.*

  private def id(value: String): NodeId = NodeId(value)

  private def paragraph(name: String, text: String): Vector[EditorNode] =
    Vector(ParagraphNode(id(name), Vector(id(s"$name-t"))), TextNode(id(s"$name-t"), text))

  /** A body of two paragraphs, the first with a note of two paragraphs; a header of two under the
    * head.
    */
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
          Header(id("h"), Vector(id("h0"), id("h1")))
        ) ++ paragraph("p1", "Mehr") ++ paragraph("n0", "Note") ++ paragraph("n1", "Weiter") ++
          paragraph("h0", "Kopf") ++ paragraph("h1", "Zeile"),
        Some(id("head"))
      )
      .fold(errors => fail(errors.map(_.render).mkString("; ")), identity)

  private def blocks(region: ProtectedRegion): Vector[String] = region match
    case ProtectedRegion.Blocks(ids) => ids.map(_.value)
    case other                       => fail(s"not blocks: $other")

  private def caret(run: String, offset: Int): Option[Selection] =
    Some(RangeSelection.caret(Point.textBefore(id(run), offset)))

  "A composition in a note" should "protect the note's block, not the body block around it" in {
    blocks(CompositionRegion.of(document, caret("n1-t", 2))) shouldBe Vector("n1")
  }

  it should "protect every block of the note it spans" in {
    val range = RangeSelection(Point.textBefore(id("n1-t"), 1), Point.textBefore(id("n0-t"), 1))
    blocks(CompositionRegion.of(document, Some(range))) shouldBe Vector("n0", "n1")
  }

  "A composition in a header under the head" should "protect the header's block, not the host" in {
    blocks(CompositionRegion.of(document, caret("h0-t", 0))) shouldBe Vector("h0")
  }

  "The block of a note" should "be the body block that holds it" in {
    CompositionRegion.blockOf(document, id("n")) shouldBe Some(id("p0"))
    CompositionRegion.blockOf(document, id("head")) shouldBe None
  }

  "Nodes of two stories" should "be protected in document order" in {
    blocks(
      CompositionRegion.of(document, Some(NodeSelection(Set(id("h0"), id("n0"), id("p1")))))
    ) shouldBe
      Vector("n0", "p1", "h0")
  }

object CompositionStoriesSpec:

  final case class Note(id: NodeId, children: Vector[NodeId])
      extends OpaqueElementNode
      with StoryNode

  object Note extends ElementNodeType[Note]:
    val typeId: NodeTypeId                      = NodeTypeId("ember.test.input-note/1")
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
    val typeId: NodeTypeId                        = NodeTypeId("ember.test.input-header/1")
    def project(node: EditorNode): Option[Header] = node match
      case header: Header => Some(header)
      case _              => None
    def rekey(node: Header, id: NodeId): Header                      = node.copy(id = id)
    def withChildren(node: Header, children: Vector[NodeId]): Header =
      node.copy(children = children)

  object Stories extends Extension:
    val id: ExtensionId                             = ExtensionId("ember.test.input-stories")
    override val dependsOn: Vector[ExtensionId]     = Vector(ExtensionId("ember.rich-text"))
    override def contribute: ExtensionContributions =
      ExtensionContributions(nodeTypes = Vector(HeadNode, Note, Header))
