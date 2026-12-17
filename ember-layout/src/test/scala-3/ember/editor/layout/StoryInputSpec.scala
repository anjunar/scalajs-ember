package ember.editor.layout

import ember.editor.core.*
import ember.editor.document.{DocumentProfile, ProfileAddition}
import ember.editor.format.*
import ember.editor.note.*
import ember.editor.richtext.*
import ember.editor.section.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** What the composer reads of a document's stories (WL6): the headers and footers each section
  * shows, the footnotes of each block, the endnotes after the last block, and how a kept input
  * follows edits.
  */
final class StoryInputSpec extends AnyFlatSpec with Matchers:

  private val profile = new DocumentProfile(additions = Vector(Pages.addition))

  private val schema: Schema =
    ExtensionResolver
      .resolve(profile.extensions(NodeIdGenerator.sequential("g")))
      .fold(errors => fail(errors.map(_.render).mkString("; ")), _.schema)

  private def id(value: String) = NodeId(value)

  private def paragraph(name: String, children: String*): ParagraphNode =
    ParagraphNode(id(name), children.map(id).toVector)

  private def edit(document: Document, operation: Operation): Document =
    document
      .applyOperation(operation)
      .fold(error => fail(error.toString), _.document)

  private val document: Document =
    val template = DefaultTemplate.nodes
    val nodes    = Vector(
      RootNode(id("root"), Vector("p", "q", "s", "r").map(id)),
      paragraph("p", "p.a", "fn", "p.b", "en"),
      TextNode(id("p.a"), "with notes"),
      NoteNode(id("fn"), NoteKind.Footnote, Vector(id("fn.p"))),
      paragraph("fn.p", "fn.t"),
      TextNode(id("fn.t"), "a footnote"),
      TextNode(id("p.b"), " and"),
      NoteNode(id("en"), NoteKind.Endnote, Vector(id("en.p"))),
      paragraph("en.p", "en.t"),
      TextNode(id("en.t"), "an endnote"),
      paragraph("q", "q.t"),
      TextNode(id("q.t"), "plain"),
      SectionNode(id("s"), FormatSet.of(SectionBreak(SectionStart.NextPage)), Vector(id("hf"))),
      HeaderFooterNode(id("hf"), HeaderFooterRole.Header, children = Vector(id("hf.p"))),
      paragraph("hf.p", "hf.t"),
      TextNode(id("hf.t"), "second header"),
      paragraph("r", "r.t"),
      TextNode(id("r.t"), "last")
    ) ++ (HeadNode(id("head"), template.collect { case part: HeadPartNode => part.id }) +: template)
    Document
      .build(schema, id("root"), nodes, Some(id("head")))
      .fold(violations => fail(violations.map(_.render).mkString("; ")), identity)

  "The input of a document with stories" should "have its endnotes after the last block" in {
    val input = LayoutInput.of(document, FormatContext.of(document))

    input.order shouldBe Vector("p", "q", "r", "en.p").map(id)
    input.sections.last.blocks.map(_.id) shouldBe Vector(id("r"), id("en.p"))
  }

  it should "have the footnotes of each block and the headers of each section" in {
    val stories = LayoutInput.of(document, FormatContext.of(document)).stories

    stories.footnotes.keySet shouldBe Set(id("p"))
    stories.footnotes(id("p")).map(note => note.note -> note.blocks.map(_.id)) shouldBe
      Vector(id("fn") -> Vector(id("fn.p")))
    stories.owners shouldBe Map(id("fn.p") -> id("p"))
    stories.sections.map(_.headers.get(HeaderFooterVariant.Default)) shouldBe
      Vector(None, Some(id("hf")))
    stories.storiesOf(1, titlePage = false, number = 2, first = true, blank = false) shouldBe
      (Some(id("hf")), None)
  }

  "A kept input" should "read the footnotes of a touched block again" in {
    val inputs  = new LayoutInputs
    val context = FormatContext.of(document)
    val first   = inputs.of(document, context, Set.empty)

    val edited =
      edit(document, Operation.Replace(id("fn.t"), TextNode(id("fn.t"), "a longer footnote")))
    val same = inputs.of(edited, context, Set(id("p")))
    same.order should be theSameInstanceAs first.order
    same.stories.footnotes(id("p")).head.blocks.map(_.id) shouldBe Vector(id("fn.p"))

    val removed = edit(edited, Operation.Remove(id("fn")))
    inputs.of(removed, context, Set(id("p"))).stories.footnotes shouldBe empty
  }

  it should "read everything again when the endnotes of a block changed" in {
    val inputs  = new LayoutInputs
    val context = FormatContext.of(document)
    inputs.of(document, context, Set.empty)

    val converted =
      edit(
        document,
        Operation.Replace(id("fn"), NoteNode(id("fn"), NoteKind.Endnote, Vector(id("fn.p"))))
      )
    val input = inputs.of(converted, context, Set(id("p")))

    input.order shouldBe Vector("p", "q", "r", "fn.p", "en.p").map(id)
    input.stories.footnotes shouldBe empty
  }

  it should "not read everything again for an edit inside a header" in {
    val inputs  = new LayoutInputs
    val context = FormatContext.of(document)
    val first   = inputs.of(document, context, Set.empty)

    val edited =
      edit(document, Operation.Replace(id("hf.t"), TextNode(id("hf.t"), "another header")))
    inputs.of(edited, context, Set(id("s"))) should be theSameInstanceAs first
  }
