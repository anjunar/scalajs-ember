package ember.editor.page

import ember.editor.core.*
import ember.editor.format.DefaultTemplate
import ember.editor.layout.Pages
import ember.editor.list.{ListItemNode, ListKind, ListNode}
import ember.editor.richtext.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** What one part of the page view shows of a block: the ranges of runs a text block's part takes,
  * the empty runs and breaks at a part's edge, and the shells of a container around the leaves a
  * part shows.
  */
final class PageSpecsSpec extends AnyFlatSpec with Matchers:

  private val schema: Schema =
    ExtensionResolver
      .resolve(Pages.profile().extensions(NodeIdGenerator.sequential("g")))
      .fold(errors => sys.error(errors.map(_.render).mkString("; ")), _.schema)

  private def id(name: String): NodeId = NodeId(name)

  private def document(blocks: Vector[NodeId], nodes: EditorNode*): Document =
    val head = id("head")
    Document.build(
      schema,
      id("root"),
      Vector(
        RootNode(id("root"), blocks),
        DefaultTemplate.headOf(head)
      ) ++ DefaultTemplate.nodes ++ nodes,
      Some(head)
    ) match
      case Right(value)     => value
      case Left(violations) => sys.error(violations.map(_.render).mkString("; "))

  // "Hallo " "Welt" " und mehr": 19 characters in three runs.
  private val prose = document(
    Vector(id("p")),
    ParagraphNode(id("p"), Vector(id("r1"), id("r2"), id("r3"))),
    TextNode(id("r1"), "Hallo "),
    TextNode(id("r2"), "Welt", MarkSet.of(StandardMarks.Strong)),
    TextNode(id("r3"), " und mehr")
  )

  "A text block's text" should "be its runs' text, one character for a break" in {
    val withBreak = document(
      Vector(id("p")),
      ParagraphNode(id("p"), Vector(id("a"), id("b"), id("c"))),
      TextNode(id("a"), "ab"),
      BreakNode(id("b"), BreakKind.Soft),
      TextNode(id("c"), "cd")
    )
    PageSpecs.textLength(withBreak, id("p")) shouldBe 5
    PageSpecs.leaves(withBreak, id("p")).map((node, at) => node.id -> at) shouldBe
      Vector(id("a") -> 0, id("b") -> 2, id("c") -> 3)
    PageSpecs.isTextBlock(withBreak, id("p")) shouldBe true
  }

  "A part of a paragraph" should "take the ranges of the runs it crosses" in {
    PageSpecs.range(prose, id("p"), 0, 8, last = false) shouldBe
      Spec.Element(id("p"), Vector(Spec.Run(id("r1"), 0, 6), Spec.Run(id("r2"), 0, 2)))
    PageSpecs.range(prose, id("p"), 8, 19, last = true) shouldBe
      Spec.Element(id("p"), Vector(Spec.Run(id("r2"), 2, 4), Spec.Run(id("r3"), 0, 9)))
  }

  it should "leave a run that ends at its start to the part before" in {
    PageSpecs.range(prose, id("p"), 6, 19, last = true) shouldBe
      Spec.Element(id("p"), Vector(Spec.Run(id("r2"), 0, 4), Spec.Run(id("r3"), 0, 9)))
  }

  it should "give an empty run at a part's edge to the part that begins there" in {
    val empty = document(
      Vector(id("p")),
      ParagraphNode(id("p"), Vector(id("a"), id("e"), id("b"))),
      TextNode(id("a"), "abc"),
      TextNode(id("e"), ""),
      TextNode(id("b"), "def")
    )
    PageSpecs.range(empty, id("p"), 0, 3, last = false) shouldBe
      Spec.Element(id("p"), Vector(Spec.Run(id("a"), 0, 3)))
    PageSpecs.range(empty, id("p"), 3, 6, last = true) shouldBe
      Spec.Element(id("p"), Vector(Spec.Run(id("e"), 0, 0), Spec.Run(id("b"), 0, 3)))
  }

  it should "give an empty run at the very end to the last part" in {
    val trailing = document(
      Vector(id("p")),
      ParagraphNode(id("p"), Vector(id("a"), id("e"))),
      TextNode(id("a"), "abc"),
      TextNode(id("e"), "")
    )
    PageSpecs.range(trailing, id("p"), 2, 3, last = true) shouldBe
      Spec.Element(id("p"), Vector(Spec.Run(id("a"), 2, 3), Spec.Run(id("e"), 0, 0)))
  }

  it should "keep a line break with the line it ends" in {
    val broken = document(
      Vector(id("p")),
      ParagraphNode(id("p"), Vector(id("a"), id("b"), id("c"))),
      TextNode(id("a"), "ab"),
      BreakNode(id("b"), BreakKind.Hard),
      TextNode(id("c"), "cd")
    )
    val first = PageSpecs.range(broken, id("p"), 0, 3, last = false)
    first shouldBe Spec.Element(id("p"), Vector(Spec.Run(id("a"), 0, 2), Spec.Leaf(id("b"))))
    PageSpecs.needsLine(broken, first) shouldBe true
    val second = PageSpecs.range(broken, id("p"), 3, 5, last = true)
    second shouldBe Spec.Element(id("p"), Vector(Spec.Run(id("c"), 0, 2)))
    PageSpecs.needsLine(broken, second) shouldBe false
  }

  "A part without text" should "need a line of its own" in {
    PageSpecs.needsLine(prose, Spec.Element(id("p"), Vector.empty)) shouldBe true
  }

  "A part of a list" should "hold the items of the leaves it shows, and no other" in {
    val list = document(
      Vector(id("l")),
      ListNode(id("l"), Vector(id("i1"), id("i2"), id("i3")), ListKind.Unordered),
      ListItemNode(id("i1"), Vector(id("p1"))),
      ListItemNode(id("i2"), Vector(id("p2"))),
      ListItemNode(id("i3"), Vector(id("p3"))),
      ParagraphNode(id("p1"), Vector(id("t1"))),
      ParagraphNode(id("p2"), Vector(id("t2"))),
      ParagraphNode(id("p3"), Vector(id("t3"))),
      TextNode(id("t1"), "eins"),
      TextNode(id("t2"), "zwei drei"),
      TextNode(id("t3"), "vier")
    )
    PageSpecs.isTextBlock(list, id("l")) shouldBe false
    PageSpecs.container(
      list,
      id("l"),
      Map(id("p1") -> None, id("p2") -> Some((0, 5, false)))
    ) shouldBe
      Some(
        Spec.Element(
          id("l"),
          Vector(
            Spec
              .Element(id("i1"), Vector(Spec.Element(id("p1"), Vector(Spec.Run(id("t1"), 0, 4))))),
            Spec.Element(id("i2"), Vector(Spec.Element(id("p2"), Vector(Spec.Run(id("t2"), 0, 5)))))
          )
        )
      )
    PageSpecs.container(
      list,
      id("l"),
      Map(id("p2") -> Some((5, 9, true)), id("p3") -> None)
    ) shouldBe
      Some(
        Spec.Element(
          id("l"),
          Vector(
            Spec
              .Element(id("i2"), Vector(Spec.Element(id("p2"), Vector(Spec.Run(id("t2"), 5, 9))))),
            Spec.Element(id("i3"), Vector(Spec.Element(id("p3"), Vector(Spec.Run(id("t3"), 0, 4)))))
          )
        )
      )
  }
