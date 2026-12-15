package ember.editor.standard.stories

import ember.editor.core.*
import ember.editor.richtext.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** The head as a second root (C-WL1 of docs/WORD-LEVEL-PLAN.md): what the validator accepts and
  * names, what the operations refuse, and that the body reads as it always did.
  */
final class HeadDocumentSpec extends AnyFlatSpec with Matchers:

  private val fixture = new StorySession()
  private val schema  = fixture.schema
  private val root    = StorySession.root
  private val head    = StorySession.head
  private val nodes   = StorySession.sampleNodes

  private def id(value: String): NodeId = NodeId(value)

  private def document: Document = fixture.document

  private def violationsOf(
      nodes: Vector[EditorNode],
      headId: Option[NodeId] = Some(head)
  ): Vector[Violation] =
    Document.build(schema, root, nodes, headId) match
      case Left(violations) => violations
      case Right(_)         => fail("the document is valid, a violation was expected")

  private def replaced(replacement: EditorNode): Vector[EditorNode] =
    nodes.map(node => if node.id == replacement.id then replacement else node)

  private def body: Vector[EditorNode] =
    val under = document.subtreeOf(head).toSet
    nodes.filterNot(node => under.contains(node.id))

  // ---------------------------------------------------------------------------------------
  // Two trees
  // ---------------------------------------------------------------------------------------

  "A document with a head" should "have two trees that share nothing" in {
    document.headId shouldBe Some(head)
    document.parentOf(head) shouldBe None
    document.parentOf(root) shouldBe None

    val inBody    = document.subtreeOf(root).toSet
    val underHead = document.subtreeOf(head).toSet
    (inBody intersect underHead) shouldBe empty
    (inBody union underHead) shouldBe document.ids.toSet
    document.size shouldBe nodes.length
  }

  it should "list the body in document order as before, and the head beside it" in {
    document.inDocumentOrder.map(_.id.value).toVector shouldBe Vector(
      "root",
      "h",
      "h-t",
      "p1",
      "a",
      "n1",
      "n1a",
      "n1a-t",
      "n1b",
      "n1b-t",
      "b",
      "p2",
      "c",
      "d",
      "n2",
      "n2a",
      "n2a-t",
      "p3",
      "p3-t"
    )
    document.inHeadOrder.map(_.id.value).toVector shouldBe
      Vector("head", "sheet", "e1", "e2", "header", "hp", "hp-t")
  }

  it should "know the top of every node's tree" in {
    document.topOf(id("n1b-t")) shouldBe root
    document.topOf(id("hp-t")) shouldBe head
    document.topOf(root) shouldBe root
    document.topOf(head) shouldBe head
    document.ancestorsOf(id("hp-t")) shouldBe Vector(id("hp"), id("header"), head)
    document.pathIndices(id("e2")) shouldBe Vector(0, 1)
  }

  it should "order every point of the body before every point under the head" in {
    val lastOfBody  = Point.textBefore(id("p3-t"), 15)
    val firstOfHead = Point.childrenBefore(head, 0)
    val inHeader    = Point.textBefore(id("hp-t"), 0)
    val firstOfBody = Point.childrenBefore(root, 0)

    document.comparePoints(lastOfBody, firstOfHead) should be < 0
    document.comparePoints(firstOfHead, lastOfBody) should be > 0
    document.comparePoints(firstOfBody, inHeader) should be < 0
    document.comparePoints(firstOfHead, inHeader) should be < 0
    document.comparePoints(inHeader, inHeader) shouldBe 0
    // Child positions alone would say the opposite: both paths start with index 0.
    document.comparePoints(
      Point.textBefore(id("h-t"), 3),
      Point.textBefore(id("e1"), 0)
    ) should be < 0
  }

  "A document without a head" should "be what it was" in {
    val plain = Document.build(schema, root, body).getOrElse(fail("the body alone is valid"))
    plain.headId shouldBe None
    plain.inHeadOrder.toVector shouldBe empty
    plain.inDocumentOrder.map(_.id).toVector shouldBe document.inDocumentOrder.map(_.id).toVector
    plain should not be document
    plain shouldBe Document.unsafe(schema, root, body)
  }

  // ---------------------------------------------------------------------------------------
  // The validator
  // ---------------------------------------------------------------------------------------

  "The validator" should "miss a head that is named and not there" in {
    violationsOf(body) shouldBe Vector(Violation.MissingHead(head))
  }

  it should "refuse a head that is not a HeadNode, or that is the root" in {
    violationsOf(body, Some(id("p3"))) should contain(Violation.NotAHead(id("p3")))
    violationsOf(body, Some(root)) should contain(Violation.NotAHead(root))
  }

  it should "refuse a head that is somebody's child" in {
    val nested = replaced(RootNode(root, Vector(id("h"), id("p1"), id("p2"), id("p3"), head)))
    violationsOf(nested) should contain(Violation.HeadIsChild(head, root))
  }

  it should "refuse a second head" in {
    val second = replaced(RootNode(root, Vector(id("h"), id("p1"), id("p2"), id("p3"), id("x")))) :+
      HeadNode.empty(id("x"))
    violationsOf(second) should contain(Violation.StrayHead(id("x")))
  }

  it should "refuse a head part outside the head, with or without a head" in {
    val moved = replaced(HeadNode(head, Vector(id("header")))).map {
      case RootNode(`root`, children) => RootNode(root, children :+ id("sheet"))
      case other                      => other
    }
    violationsOf(moved) should contain(Violation.HeadPartOutsideHead(id("sheet"), Some(root)))

    val headless = body.map {
      case RootNode(`root`, children) => RootNode(root, children :+ id("sheet"))
      case other                      => other
    } ++ Vector(
      SheetNode(id("sheet"), Vector(id("e1"))),
      EntryNode(id("e1"), "Normal", "11pt")
    )
    violationsOf(headless, None) should contain(
      Violation.HeadPartOutsideHead(id("sheet"), Some(root))
    )
  }

  it should "refuse anything but a head part directly under the head" in {
    val stray = replaced(HeadNode(head, Vector(id("sheet"), id("header"), id("q")))) ++ Vector(
      ParagraphNode(id("q"), Vector(id("q-t"))),
      TextNode(id("q-t"), "Text ohne Ort")
    )
    violationsOf(stray) should contain(Violation.NotAHeadPart(head, id("q")))
  }

  it should "still find a node that hangs in neither tree" in {
    violationsOf(nodes :+ TextNode(id("lost"), "nirgends")) shouldBe
      Vector(Violation.UnreachableNode(id("lost")))
  }

  it should "let each head part judge what it holds" in {
    val wrong = replaced(SheetNode(id("sheet"), Vector(id("e1"), id("e2"), id("q")))) ++ Vector(
      ParagraphNode(id("q"), Vector(id("q-t"))),
      TextNode(id("q-t"), "kein Eintrag")
    )
    violationsOf(wrong).map(_.message) should contain("A sheet holds entries")
  }

  // ---------------------------------------------------------------------------------------
  // The operations
  // ---------------------------------------------------------------------------------------

  private def refused(operation: Operation): OperationError =
    document.applyOperation(operation) match
      case Left(error) => error
      case Right(_)    => fail(s"$operation was accepted")

  private def applied(operation: Operation): Document =
    val result = document.applyOperation(operation) match
      case Right(value) => value
      case Left(error)  => fail(s"$operation refused: ${error.render}")
    Document.build(schema, root, result.document.nodes.toVector, result.document.headId) match
      case Right(rebuilt)   => rebuilt shouldBe result.document
      case Left(violations) => fail(violations.map(_.render).mkString("; "))
    result.document

  "The operations" should "neither remove nor move the head" in {
    refused(Operation.Remove(head)) shouldBe OperationError.RootIsImmovable(head)
    refused(Operation.Move(head, root, 0)) shouldBe OperationError.RootIsImmovable(head)
    refused(Operation.Remove(root)) shouldBe OperationError.RootIsImmovable(root)
  }

  it should "keep head parts under the head and everything else out of it" in {
    refused(Operation.Move(id("sheet"), root, 0)) shouldBe a[OperationError.HeadRule]
    refused(Operation.Move(id("p3"), head, 0)) shouldBe a[OperationError.HeadRule]
    refused(Operation.insertLeaf(root, 0, SheetNode(id("s2"), Vector.empty))) shouldBe
      a[OperationError.HeadRule]
    refused(Operation.insertLeaf(head, 0, ParagraphNode.empty(id("q")))) shouldBe
      a[OperationError.HeadRule]
    refused(Operation.insertLeaf(head, 0, HeadNode.empty(id("h2")))) shouldBe
      a[OperationError.HeadRule]
    refused(
      Operation.Insert(
        root,
        0,
        QuoteNode(id("q"), Vector(id("s2"))),
        Vector(SheetNode(id("s2"), Vector.empty))
      )
    ) shouldBe a[OperationError.HeadRule]
  }

  it should "not let a replacement make or unmake a head or a head part" in {
    refused(Operation.Replace(head, RootNode(head, document.childrenOf(head)))) shouldBe
      a[OperationError.HeadRule]
    refused(Operation.Replace(id("header"), QuoteNode(id("header"), Vector(id("hp"))))) shouldBe
      a[OperationError.HeadRule]
    refused(Operation.Replace(id("p3"), HeaderNode(id("p3"), Vector(id("p3-t"))))) shouldBe
      a[OperationError.HeadRule]
  }

  it should "treat head parts as ordinary nodes otherwise" in {
    applied(Operation.Replace(id("e1"), EntryNode(id("e1"), "Normal", "12pt")))
      .node(id("e1")) shouldBe Some(EntryNode(id("e1"), "Normal", "12pt"))

    applied(Operation.insertLeaf(head, 1, SheetNode(id("s2"), Vector.empty)))
      .childrenOf(head) shouldBe Vector(id("sheet"), id("s2"), id("header"))

    val without = applied(Operation.Remove(id("sheet")))
    without.childrenOf(head) shouldBe Vector(id("header"))
    without.contains(id("e2")) shouldBe false

    applied(Operation.Move(id("header"), head, 0)).childrenOf(head) shouldBe
      Vector(id("header"), id("sheet"))

    applied(Operation.SpliceText(id("hp-t"), 0, 4, "Fuss"))
      .node(id("hp-t")) shouldBe Some(TextNode(id("hp-t"), "Fusszeile"))

    applied(Operation.insertLeaf(id("sheet"), 2, EntryNode(id("e3"), "Titel", "28pt")))
      .childrenOf(id("sheet")) shouldBe Vector(id("e1"), id("e2"), id("e3"))
  }

  it should "report a change under the head with the head as a touched ancestor, not the root" in {
    val result = document
      .applyOperation(Operation.SpliceText(id("hp-t"), 0, 0, "X"))
      .getOrElse(fail("refused"))
    result.changes.textSplices.keySet shouldBe Set(id("hp-t"))
    result.changes.touchedAncestors shouldBe Set(id("hp"), id("header"), head)
  }
