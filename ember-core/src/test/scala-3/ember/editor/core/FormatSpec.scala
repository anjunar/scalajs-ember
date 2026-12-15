package ember.editor.core

import ember.editor.foreign.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** Block formatting and mark descriptors in the core (docs/WORD-LEVEL-PLAN.md, C-WL2 and C-WL3):
  * `FormatSet`, property keys and descriptors, `MarkType`, `MarkTypes`, `MarkOff`, the registries
  * of a schema and what the validator checks about them.
  */
final class FormatSpec extends AnyFlatSpec with Matchers:

  private def id(value: String): NodeId = NodeId(value)

  private val root = id("root")

  // ---------------------------------------------------------------------------------------
  // FormatSet
  // ---------------------------------------------------------------------------------------

  "A format set" should "hold one value per property, whatever the order they came in" in {
    val one = FormatSet.of(Align("center"), Indent(720))
    val two = FormatSet.of(Indent(720), Align("start"), Align("center"))
    one shouldBe two
    one.hashCode shouldBe two.hashCode
    one.size shouldBe 2
    one.ids shouldBe Vector(Align.id, Indent.id)
    one.properties shouldBe Vector(Align("center"), Indent(720))
    FormatSet.from(Vector(Indent(1), Indent(2))) shouldBe FormatSet.of(Indent(2))
  }

  it should "give a property by its id, and by its key with its type" in {
    val format = FormatSet.of(Align("center"), Indent(720))
    format.get(Align.id) shouldBe Some(Align("center"))
    format.get(Align).map(_.value) shouldBe Some("center")
    format.get(Indent.key).map(_.twips) shouldBe Some(720)
    format.get(Stops.id) shouldBe None
    (format - Align.id).get(Align) shouldBe None
    (format - Stops.id) should be theSameInstanceAs format
  }

  it should "give nothing for a key whose type the value under its id does not have" in {
    val stranger = PropertyKey.of[Indent](Align.id)
    FormatSet.of(Align("center")).get(stranger) shouldBe None
  }

  it should "tell an absent property from one whose value is zero" in {
    val format = FormatSet.of(Indent(0))
    format.contains(Indent.id) shouldBe true
    format.nonEmpty shouldBe true
    format should not be FormatSet.empty
    FormatSet.empty.isEmpty shouldBe true
    FormatSet.empty.toString shouldBe "FormatSet()"
  }

  it should "take a later level property by property" in {
    val earlier = FormatSet.of(Align("start"), Indent(720))
    val later   = FormatSet.of(Align("end"), Stops(Set(1000)))
    earlier.overlaid(later) shouldBe FormatSet.of(Align("end"), Indent(720), Stops(Set(1000)))
    earlier.overlaid(FormatSet.empty) should be theSameInstanceAs earlier
    FormatSet.empty.overlaid(later) should be theSameInstanceAs later
  }

  it should "let a property say how it adds up over the levels" in {
    val earlier = FormatSet.of(Stops(Set(1000, 2000)))
    val later   = FormatSet.of(Stops(Set(3000)))
    earlier.overlaid(later).get(Stops.id) shouldBe Some(Stops(Set(1000, 2000, 3000)))
  }

  "A property id" should "refuse an empty name and one with whitespace" in {
    PropertyId.parse("") shouldBe None
    PropertyId.parse("a b") shouldBe None
    PropertyId.parse("foreign.align/1").map(_.value) shouldBe Some("foreign.align/1")
    an[EditorContractViolation] should be thrownBy PropertyId("x\ty")
  }

  // ---------------------------------------------------------------------------------------
  // Mark descriptors and "off"
  // ---------------------------------------------------------------------------------------

  private val types = MarkTypes.unsafe(ForeignMarks.all*)

  "A mark without a descriptor" should "behave as every mark did in 2.x" in {
    val stranger = NamedMark("stranger").markId
    types.knows(stranger) shouldBe false
    types.kindOf(stranger) shouldBe MarkKind.Format
    types.isInclusive(stranger) shouldBe true
    types.resolution(stranger) shouldBe MarkResolution.Override
    types.isValued(stranger) shouldBe false
    MarkTypes.empty.conflict(stranger, Bold.markId) shouldBe false
  }

  "Mark descriptors" should "say what their marks are" in {
    types.kindOf(CommentRef.id) shouldBe MarkKind.Annotation
    types.kindOf(Verbatim.markId) shouldBe MarkKind.Semantic
    types.resolution(Bold.markId) shouldBe MarkResolution.Toggle
    types.isValued(Size.id) shouldBe true
    types.isInclusive(Size.id) shouldBe false
    types.get(Bold.markId).flatMap(_.project(Bold)) shouldBe Some(Bold)
    types.get(Bold.markId).flatMap(_.project(Verbatim)) shouldBe None
  }

  they should "conflict both ways when either says so, and never displace an annotation" in {
    types.conflict(Verbatim.markId, Bold.markId) shouldBe true
    types.conflict(Bold.markId, Verbatim.markId) shouldBe true
    types.conflict(Verbatim.markId, NamedMark("stranger").markId) shouldBe true
    types.conflict(Verbatim.markId, CommentRef.id) shouldBe false
    types.conflict(Bold.markId, Size.id) shouldBe false
    types.conflict(Bold.markId, Bold.markId) shouldBe false
  }

  they should "displace what conflicts when a mark is put, whichever came first" in {
    types.put(MarkSet.of(Bold, Size(12), CommentRef("c1")), Verbatim) shouldBe
      MarkSet.of(Verbatim, CommentRef("c1"))
    types.put(MarkSet.of(Verbatim, CommentRef("c1")), Bold) shouldBe
      MarkSet.of(Bold, CommentRef("c1"))
    types.put(MarkSet.of(Size(10)), Size(12)) shouldBe MarkSet.of(Size(12))
  }

  they should "refuse two descriptors of one mark" in {
    MarkTypes.of(ForeignMarks.bold, ForeignMarks.bold) shouldBe
      Left(Vector(SchemaError.DuplicateMarkId(Bold.markId)))
    an[EditorContractViolation] should be thrownBy MarkTypes.unsafe(
      ForeignMarks.size,
      ForeignMarks.size
    )
  }

  they should "take another registry's descriptors only for the marks they do not describe" in {
    val own      = MarkTypes.unsafe(ForeignMarks.bold)
    val fallback = MarkTypes.unsafe(ForeignMarks.size, ForeignMarks.verbatim)
    own.orElse(fallback).types.map(_.markId) shouldBe Vector(Bold.markId, Size.id, Verbatim.markId)
    own.orElse(MarkTypes.empty) should be theSameInstanceAs own
    MarkTypes.empty.orElse(fallback) should be theSameInstanceAs fallback
  }

  "An \"off\"" should "have an id of its own, so that code which asks for the mark does not find it" in {
    val off = MarkOff.of(Bold)
    off.markId should not be Bold.markId
    off.markId.value shouldBe "ember.core.mark-off/1~foreign.bold/1"
    MarkSet.of(off).contains(Bold.markId) shouldBe false
    MarkOff.targetOf(off.markId) shouldBe Some(Bold.markId)
    MarkOff.targetOf(Bold.markId) shouldBe None
    MarkOff.of(Size(1)).markId should not be off.markId
  }

  it should "displace its mark and be displaced by it, also with no descriptor at all" in {
    val bold    = MarkTypes.empty.put(MarkSet.empty, Bold)
    val notBold = MarkTypes.empty.put(bold, MarkOff.of(Bold))
    notBold shouldBe MarkSet.of(MarkOff.of(Bold))
    MarkTypes.empty.put(notBold, Bold) shouldBe bold
    MarkOff.stated(bold, Bold.markId) shouldBe Some(true)
    MarkOff.stated(notBold, Bold.markId) shouldBe Some(false)
    MarkOff.stated(MarkSet.empty, Bold.markId) shouldBe None
  }

  it should "not be displaced by an exclusive mark" in {
    types.put(MarkSet.of(MarkOff.of(Bold)), Verbatim) shouldBe
      MarkSet.of(MarkOff.of(Bold), Verbatim)
  }

  // ---------------------------------------------------------------------------------------
  // Schema and extensions
  // ---------------------------------------------------------------------------------------

  private val base = Schema.unsafe(RootNode, TextNode, FormattedBlock)

  "A schema" should "hold no mark or property descriptor unless given one" in {
    base.markTypes.types shouldBe empty
    base.propertyTypes.types shouldBe empty
  }

  it should "take descriptors and keep them when it is extended or aliased" in {
    val described = (for
      marks      <- base.withMarkTypes(ForeignMarks.all*)
      properties <- marks.withPropertyTypes(Align)
      extended   <- properties.extendedWith(CaptionNode)
    yield extended.withAliases(Map(NodeTypeId("foreign.old/1") -> CaptionNode.typeId)))
      .fold(errors => fail(errors.toString), identity)
    described.markTypes.knows(Size.id) shouldBe true
    described.propertyTypes.knows(Align.id) shouldBe true
    described.knows(CaptionNode.typeId) shouldBe true
  }

  it should "refuse two descriptors of one property" in {
    base.withPropertyTypes(Align, Align) shouldBe
      Left(Vector(SchemaError.DuplicatePropertyId(Align.id)))
  }

  private def contributing(name: String, contributions: ExtensionContributions): Extension =
    new Extension:
      val id                                          = ExtensionId(name)
      override def contribute: ExtensionContributions = contributions

  "The extension resolver" should "put the contributed descriptors into the schema" in {
    val resolved = ExtensionResolver.resolve(
      Vector(
        contributing("nodes", ExtensionContributions(nodeTypes = Vector(RootNode, TextNode))),
        contributing(
          "formats",
          ExtensionContributions(marks = ForeignMarks.all, properties = Vector(Align))
        )
      )
    )
    resolved.map(_.schema.markTypes.types.size) shouldBe Right(4)
    resolved.map(_.schema.propertyTypes.knows(Align.id)) shouldBe Right(true)
  }

  it should "refuse two extensions that describe one mark or one property" in {
    val twice =
      ExtensionContributions(marks = Vector(ForeignMarks.bold), properties = Vector(Align))
    ExtensionResolver.resolve(
      Vector(
        contributing("nodes", ExtensionContributions(nodeTypes = Vector(RootNode, TextNode))),
        contributing("one", twice),
        contributing("two", twice)
      )
    ) shouldBe Left(
      Vector(
        ExtensionError.DuplicateMarkType(Bold.markId),
        ExtensionError.DuplicatePropertyType(Align.id)
      )
    )
  }

  "Contributions" should "add up their marks and properties" in {
    val one = ExtensionContributions(marks = Vector(ForeignMarks.bold))
    val two = ExtensionContributions(marks = Vector(ForeignMarks.size), properties = Vector(Align))
    val sum = one ++ two
    sum.marks shouldBe Vector(ForeignMarks.bold, ForeignMarks.size)
    sum.properties shouldBe Vector(Align)
  }

  // ---------------------------------------------------------------------------------------
  // Validation
  // ---------------------------------------------------------------------------------------

  private val described =
    base.withMarkTypes(ForeignMarks.all*).flatMap(_.withPropertyTypes(Align)).toOption.get

  private def document(marks: MarkSet, format: FormatSet = FormatSet.empty) =
    Document.build(
      described,
      root,
      Vector(
        RootNode(root, Vector(id("b"))),
        FormattedBlock(id("b"), Vector(id("t")), format),
        TextNode(id("t"), "x", marks)
      )
    )

  "The validator" should "accept marks and properties it has no descriptor for" in {
    document(MarkSet.of(NamedMark("stranger")), FormatSet.of(Indent(-5))).isRight shouldBe true
    document(MarkSet.of(MarkOff(NamedMark("stranger").markId))).isRight shouldBe true
  }

  it should "refuse a mark together with its \"off\"" in {
    document(MarkSet.of(Bold, MarkOff.of(Bold))).left.map(_.map(_.getClass.getSimpleName)) shouldBe
      Left(Vector("MarkWithItsOff"))
  }

  it should "refuse an \"off\" of a mark with a value" in {
    document(MarkSet.of(MarkOff(Size.id))) match
      case Left(Vector(Violation.OffOfValuedMark(node, target, _))) =>
        node shouldBe id("t")
        target shouldBe Size.id
      case other => fail(other.toString)
  }

  it should "let a property descriptor judge the value on its node" in {
    document(MarkSet.empty, FormatSet.of(Align("center"))).isRight shouldBe true
    document(MarkSet.empty, FormatSet.of(Align("justify"))) match
      case Left(Vector(Violation.NodeRejected(node, reason, _))) =>
        node shouldBe id("b")
        reason shouldBe "No alignment `justify`."
      case other => fail(other.toString)
  }

  "A commit" should "be refused when it gives a run a mark and its \"off\"" in {
    val session = EditorSession.create(document(MarkSet.empty).toOption.get)
    session.update(
      _.replace(id("t"), TextNode(id("t"), "x", MarkSet.of(Bold, MarkOff.of(Bold))))
    ) match
      case Left(UpdateError.InvalidDocument(violations)) =>
        violations.map(_.getClass.getSimpleName) shouldBe Vector("MarkWithItsOff")
      case other => fail(other.toString)
  }

  it should "be refused when it gives a block a value its descriptor rejects" in {
    val session = EditorSession.create(document(MarkSet.empty).toOption.get)
    session.update(
      _.replace(id("b"), FormattedBlock(id("b"), Vector(id("t")), FormatSet.of(Align("up"))))
    ) match
      case Left(UpdateError.InvalidDocument(violations)) =>
        violations.map(_.message) shouldBe Vector("No alignment `up`.")
      case other => fail(other.toString)
  }

  "A text run" should "be a marked node" in {
    val run: MarkedNode = TextNode(id("t"), "x")
    run.withMarks(MarkSet.of(Bold)) shouldBe TextNode(id("t"), "x", MarkSet.of(Bold))
  }
