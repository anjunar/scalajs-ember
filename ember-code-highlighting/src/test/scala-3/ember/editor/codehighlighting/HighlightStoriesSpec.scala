package ember.editor.codehighlighting

import ember.editor.code.*
import ember.editor.core.*
import ember.editor.richtext.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** The scheduler finds the code blocks of every story, those under the head too (C-WL16). */
final class HighlightStoriesSpec extends AnyFlatSpec with Matchers:
  import HighlightStoriesSpec.*

  private def id(value: String): NodeId = NodeId(value)

  private def open(): EditorSession =
    val generator = NodeIdGenerator.sequential("g")
    val resolved  = ExtensionResolver
      .resolve(Vector(RichText(generator), CodeExtension(generator), Headers))
      .fold(errors => fail(errors.map(_.render).mkString("; ")), identity)
    EditorSession
      .create(
        Document
          .build(
            resolved.schema,
            id("root"),
            Vector(
              RootNode(id("root"), Vector(id("c0"))),
              CodeBlockNode(id("c0"), Vector(id("tc")), CodeInfo.of("scala")),
              TextNode(id("tc"), "val x = 1"),
              HeadNode(id("head"), Vector(id("h"))),
              Header(id("h"), Vector(id("hc"))),
              CodeBlockNode(id("hc"), Vector(id("ht")), CodeInfo.of("scala")),
              TextNode(id("ht"), "val y = 2")
            ),
            Some(id("head"))
          )
          .fold(errors => fail(errors.map(_.render).mkString("; ")), identity),
        resolved,
        resolved.sessionConfig(errorSink = error => fail(error.render))
      )
      .fold(errors => fail(errors.map(_.render).mkString("; ")), identity)

  private object Sink extends HighlightSink:
    def show(result: HighlightResult): Boolean = true
    def clear(block: NodeId): Unit             = ()

  "Starting" should "ask for the code blocks under the head as well" in {
    val scheduler = new HighlightScheduler(open(), new LocalHighlighter(), Sink)
    scheduler.start()
    scheduler.dirtyBlocks shouldBe Set(id("c0"), id("hc"))
  }

  "Typing in a header's code block" should "make it dirty" in {
    val session   = open()
    val scheduler = new HighlightScheduler(session, new LocalHighlighter(), Sink)
    scheduler.start()
    scheduler.flush()
    session.update(_.spliceText(id("ht"), 0, 0, "x"): Unit).fold(e => fail(e.render), _ => ())
    scheduler.dirtyBlocks shouldBe Set(id("hc"))
  }

object HighlightStoriesSpec:

  final case class Header(id: NodeId, children: Vector[NodeId])
      extends ElementNode
      with HeadPartNode
      with StoryNode

  object Header extends ElementNodeType[Header]:
    val typeId: NodeTypeId                        = NodeTypeId("ember.test.highlight-header/1")
    def project(node: EditorNode): Option[Header] = node match
      case header: Header => Some(header)
      case _              => None
    def rekey(node: Header, id: NodeId): Header                      = node.copy(id = id)
    def withChildren(node: Header, children: Vector[NodeId]): Header =
      node.copy(children = children)

  object Headers extends Extension:
    val id: ExtensionId                             = ExtensionId("ember.test.highlight-headers")
    override val dependsOn: Vector[ExtensionId]     = Vector(ExtensionId("ember.rich-text"))
    override def contribute: ExtensionContributions =
      ExtensionContributions(nodeTypes = Vector(HeadNode, Header))
