package ember.editor.standard

import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** The `*Support` objects hand out the values of `ember-standard-formats`, not copies (FX2a).
  *
  * Since 2.1 the semantic HTML and the table formats live in `ember-standard-formats`, on Scala.js
  * and the JVM. The `*Support` objects keep their 2.0 members and forward them; a copy that drifted
  * from its original would give a browser and a JVM application two meanings of the same name.
  */
final class FormatForwardingSpec extends AnyFlatSpec with Matchers {

  "The *Support objects" should "forward the HTML semantics" in {
    ParagraphSupport.root should be theSameInstanceAs ParagraphSemantics.root
    ParagraphSupport.paragraph should be theSameInstanceAs ParagraphSemantics.paragraph
    ParagraphSupport.text should be theSameInstanceAs ParagraphSemantics.text
    ParagraphSupport.semantics should be theSameInstanceAs ParagraphSemantics.semantics

    RichTextSupport.heading should be theSameInstanceAs RichTextSemantics.heading
    RichTextSupport.quote should be theSameInstanceAs RichTextSemantics.quote
    RichTextSupport.lineBreak should be theSameInstanceAs RichTextSemantics.lineBreak
    RichTextSupport.thematicBreak should be theSameInstanceAs RichTextSemantics.thematicBreak
    RichTextSupport.semantics should be theSameInstanceAs RichTextSemantics.semantics

    ListSupport.list should be theSameInstanceAs ListSemantics.list
    ListSupport.item should be theSameInstanceAs ListSemantics.item
    ListSupport.semantics should be theSameInstanceAs ListSemantics.semantics
    ListSupport.withRichText should be theSameInstanceAs ListSemantics.withRichText

    LinkSupport.link should be theSameInstanceAs LinkSemantics.link
    LinkSupport.openingExternally should be theSameInstanceAs LinkSemantics.openingExternally
    LinkSupport.semantics should be theSameInstanceAs LinkSemantics.semantics
    LinkSupport.withEverything should be theSameInstanceAs LinkSemantics.withEverything

    CodeSupport.codeBlock should be theSameInstanceAs CodeSemantics.codeBlock
    CodeSupport.semantics should be theSameInstanceAs CodeSemantics.semantics
    CodeSupport.everything should be theSameInstanceAs CodeSemantics.everything

    ImageSupport.image should be theSameInstanceAs ImageSemantics.image
    ImageSupport.semantics should be theSameInstanceAs ImageSemantics.semantics
    ImageSupport.everything should be theSameInstanceAs ImageSemantics.everything
  }

  it should "forward every table format" in {
    TableSupport.table should be theSameInstanceAs TableFormats.table
    TableSupport.row should be theSameInstanceAs TableFormats.row
    TableSupport.cell should be theSameInstanceAs TableFormats.cell
    TableSupport.semantics should be theSameInstanceAs TableFormats.semantics
    TableSupport.everything should be theSameInstanceAs TableFormats.everything
    TableSupport.tableCodec should be theSameInstanceAs TableFormats.tableCodec
    TableSupport.rowCodec should be theSameInstanceAs TableFormats.rowCodec
    TableSupport.cellCodec should be theSameInstanceAs TableFormats.cellCodec
    TableSupport.json should be theSameInstanceAs TableFormats.json
    TableSupport.markdown should be theSameInstanceAs TableFormats.markdown
    TableSupport.markdownRules should be theSameInstanceAs TableFormats.markdownRules
    TableSupport.tableImport should be theSameInstanceAs TableFormats.tableImport
    TableSupport.rowImport should be theSameInstanceAs TableFormats.rowImport
    TableSupport.cellImport should be theSameInstanceAs TableFormats.cellImport
    TableSupport.captionImport should be theSameInstanceAs TableFormats.captionImport
    TableSupport.htmlImport should be theSameInstanceAs TableFormats.htmlImport
  }

  it should "build the views over the forwarded semantics" in {
    ParagraphSupport.views.views.map(_.nodeType) shouldBe
      ParagraphSemantics.semantics.entries.map(_.nodeType)
    TableSupport.views.views.map(_.nodeType) shouldBe
      TableFormats.everything.entries.map(_.nodeType)
  }
}
