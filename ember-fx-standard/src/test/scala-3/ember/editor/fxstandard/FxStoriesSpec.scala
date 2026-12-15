package ember.editor.fxstandard

import ember.editor.core.*
import ember.editor.fx.*
import ember.editor.richtext.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** The JavaFX view shows the body story: a note in a paragraph is one unit there, and its text is
  * another story (C-WL16, F-WL3-1).
  */
final class FxStoriesSpec extends AnyFlatSpec with Matchers:
  import FxFixture.*
  import FxStoriesSpec.*

  private def id(value: String): NodeId = NodeId(value)

  /** `root > [p0 "Vor" note(n > np "Notiz") " nach", p1 "Ende"]`. */
  private val withNote: Vector[EditorNode] =
    Vector[EditorNode](
      root("p0", "p1"),
      ParagraphNode(id("p0"), Vector(id("t0"), id("n"), id("t1"))),
      TextNode(id("t0"), "Vor"),
      Note(id("n"), Vector(id("np"))),
      TextNode(id("t1"), " nach")
    ) ++ paragraph("np", "nt" -> "Notiz") ++ paragraph("p1", "t2" -> "Ende")

  private def using[A](body: FxFixture => A): A =
    val fixture = new FxFixture(withNote, shown = true, extensions = Vector(Notes))
    try body(fixture)
    finally fixture.dispose()

  "A note in a paragraph" should "be one model index of the paragraph, not its text" in using { f =>
    f.fx {
      val block = f.view.textBlock(id("p0")).get
      block.length shouldBe 9
      block.plainText shouldBe "Vor￼ nach"
      f.view.textBlocks shouldBe Vector(id("p0"), id("p1"))
      f.view.accessibleText shouldBe "Vor￼ nach\nEnde"
    }
    f.shownText("p0") should not include "Notiz"
  }

  it should "leave the points inside it unlocated, and those around it where they are" in using {
    f =>
      f.fx {
        val positions = f.view.positions
        positions.locate(Point.textBefore(id("nt"), 2)) shouldBe None
        positions.textBlockOf(id("nt")) shouldBe None
        positions.textBlockOf(id("n")).map(_.nodeId) shouldBe Some(id("p0"))
        positions.locate(Point.textBefore(id("t1"), 1)) shouldBe Some(FxLocation(id("p0"), 5))
        positions.locate(Point.childrenBefore(id("p0"), 2)) shouldBe Some(FxLocation(id("p0"), 4))
        positions.pointAt(FxLocation(id("p0"), 4)).flatMap(positions.locate) shouldBe
          Some(FxLocation(id("p0"), 4))
      }
  }

  it should "change the paragraph's flow when its text changes, and nothing else" in using { f =>
    f.edit(_.spliceText(id("nt"), 0, 0, "Neue "): Unit)
    f.settle()
    f.fx(f.view.textBlock(id("p0")).get.plainText) shouldBe "Vor￼ nach"
  }

object FxStoriesSpec:

  /** A note: a story of its own, and one unit in the paragraph that holds it. */
  final case class Note(id: NodeId, children: Vector[NodeId])
      extends OpaqueElementNode
      with StoryNode

  object Note extends ElementNodeType[Note]:
    val typeId: NodeTypeId                      = NodeTypeId("ember.test.fx-note/1")
    def project(node: EditorNode): Option[Note] = node match
      case note: Note => Some(note)
      case _          => None
    def rekey(node: Note, id: NodeId): Note                      = node.copy(id = id)
    def withChildren(node: Note, children: Vector[NodeId]): Note = node.copy(children = children)

  object Notes extends Extension:
    val id: ExtensionId                             = ExtensionId("ember.test.fx-notes")
    override val dependsOn: Vector[ExtensionId]     = Vector(ExtensionId("ember.rich-text"))
    override def contribute: ExtensionContributions =
      ExtensionContributions(nodeTypes = Vector(Note))
