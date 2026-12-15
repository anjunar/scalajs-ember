package ember.editor.standard

import ember.editor.core.*
import ember.editor.image.*
import ember.editor.richtext.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** Backspace joins two paragraphs, and the caret stands where the joined text begins: behind the
  * picture or break that ends the first paragraph, not at the end of the run in front of it
  * (F-WL1-7 of docs/WORD-LEVEL-PLAN.md). The case of a note is in `StoryEditingSpec`.
  */
final class JoinBehindUnitSpec extends AnyFlatSpec with Matchers:

  private def id(value: String): NodeId = NodeId(value)

  private val generator = NodeIdGenerator.sequential("g")
  private val resolved  =
    ExtensionResolver.resolve(Vector(RichText(generator), ImageExtension(generator))) match
      case Right(value) => value
      case Left(errors) => fail(errors.map(_.render).mkString("; "))

  private val root = id("root")

  private def picture(name: String): ImageNode =
    ImageNode(id(name), MediaReference(MediaUrlPolicy.default.unsafe("/b.png")), "Bild")

  /** `p1` is "Vorne" followed by `last`; `p2` is "Hinten". */
  private def session(last: Option[EditorNode]): EditorSession =
    val nodes = Vector[EditorNode](
      RootNode(root, Vector(id("p1"), id("p2"))),
      ParagraphNode(id("p1"), Vector(id("a")) ++ last.map(_.id)),
      TextNode(id("a"), "Vorne"),
      ParagraphNode(id("p2"), Vector(id("b"))),
      TextNode(id("b"), "Hinten")
    ) ++ last
    EditorSession.create(
      Document.unsafe(resolved.schema, root, nodes),
      resolved,
      resolved.sessionConfig()
    ) match
      case Right(value) => value
      case Left(errors) => fail(errors.map(_.render).mkString("; "))

  private def backspaceAtStartOfSecond(session: EditorSession): Option[Point] =
    session.update(_.select(RangeSelection.caret(Point.textBefore(id("b"), 0))): Unit) shouldBe a[
      Right[?, ?]
    ]
    session.dispatch(RichText.DeleteBackward).map(_.wasHandled) shouldBe Right(true)
    session.selection.collect { case range: RangeSelection if range.isCollapsed => range.focus }

  "Backspace behind a paragraph that ends with a picture" should "leave the caret behind the picture" in {
    val joined = session(Some(picture("img")))
    backspaceAtStartOfSecond(joined) shouldBe Some(Point.textBefore(id("b"), 0))
    joined.document.childrenOf(id("p1")) shouldBe Vector(id("a"), id("img"), id("b"))
    joined.document.contains(id("p2")) shouldBe false
  }

  "Backspace behind a paragraph that ends with a hard break" should "leave the caret behind the break" in {
    val joined = session(Some(BreakNode(id("br"), BreakKind.Hard)))
    backspaceAtStartOfSecond(joined) shouldBe Some(Point.textBefore(id("b"), 0))
    joined.document.childrenOf(id("p1")) shouldBe Vector(id("a"), id("br"), id("b"))
  }

  "Backspace behind a paragraph that ends with text" should "leave the caret where it always did" in {
    val joined = session(None)
    // The two runs are merged by the normalisation; the caret is mapped along to the seam.
    backspaceAtStartOfSecond(joined) shouldBe Some(Point.textBefore(id("a"), 5))
    joined.document.childrenOf(id("p1")) shouldBe Vector(id("a"))
    joined.document.node(id("a")) shouldBe Some(TextNode(id("a"), "VorneHinten"))
  }
