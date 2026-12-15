package ember.editor.core

import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** What a node names in the head, through itself, its format and its marks (C-WL12). */
final class HeadReferenceSpec extends AnyFlatSpec with Matchers:

  private final case class Thread(thread: NodeId) extends TextMark with HeadReference:
    def markId: MarkId         = MarkId("test.thread")
    def headNodes: Set[NodeId] = Set(thread)

  private case object Bold extends TextMark:
    def markId: MarkId = MarkId("test.bold")

  private final case class Style(style: NodeId) extends FormatProperty with HeadReference:
    def propertyId: PropertyId = PropertyId("test.style/1")
    def headNodes: Set[NodeId] = Set(style)

  private final case class Plain(on: Boolean) extends FormatProperty:
    def propertyId: PropertyId = PropertyId("test.plain/1")

  private final case class Block(id: NodeId, format: FormatSet) extends FormattedNode:
    def withFormat(format: FormatSet): Block = copy(format = format)

  private final case class Note(id: NodeId, story: NodeId) extends EditorNode with HeadReference:
    def headNodes: Set[NodeId] = Set(story)

  "A node" should "name what its marks name" in {
    val run = TextNode(NodeId("t"), "x", MarkSet.of(Thread(NodeId("c1")), Bold))
    HeadReference.namedBy(run) shouldBe Set(NodeId("c1"))
  }

  it should "name what its format names, and nothing for a property that names nothing" in {
    val block = Block(NodeId("b"), FormatSet.of(Style(NodeId("h1")), Plain(true)))
    HeadReference.namedBy(block) shouldBe Set(NodeId("h1"))
  }

  it should "name what it names itself" in {
    HeadReference.namedBy(Note(NodeId("n"), NodeId("s1"))) shouldBe Set(NodeId("s1"))
  }

  it should "name nothing when nothing in it is a reference" in {
    HeadReference.namedBy(TextNode(NodeId("t"), "x")) shouldBe empty
  }
