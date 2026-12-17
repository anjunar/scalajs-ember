package ember.editor.docx

import ember.editor.core.*
import ember.editor.document.ForeignInlineNode
import ember.editor.format.*
import ember.editor.link.LinkNode
import ember.editor.note.{NoteKind, NoteNode}
import ember.editor.richtext.ParagraphNode
import org.scalatest.flatspec.AsyncFlatSpec
import org.scalatest.matchers.should.Matchers

/** Footnotes and endnotes of DOCX (docs/WORD-LEVEL-PLAN.md, appendix B, DX3 step 5; D-WL188): a
  * reference in the body is a note whose story is the note's blocks, read with its part's own
  * relationships; the parts keep their separators and the notes nothing refers to, and the export
  * writes Ember's notes after them.
  */
final class DocxNoteSpec extends AsyncFlatSpec with Matchers:

  implicit override def executionContext: scala.concurrent.ExecutionContext =
    TestPlatform.executionContext

  import DocxRoundTripSpec.*
  import DocxNoteSpec.*

  behavior of "a DOCX note"

  it should "read each note where the body refers to it, and keep the separators in its part" in {
    for imported <- read(noted())
    yield
      val document = imported.document
      val notes    = notesOf(document)
      notes.map(_.kind) shouldBe Vector(NoteKind.Footnote, NoteKind.Endnote)
      notes.map(_.marks.get(CharacterStyle.markId)) shouldBe Vector(
        Some(CharacterStyle(StyleId("Funotenzeichen"))),
        Some(CharacterStyle(StyleId("Endnotenzeichen")))
      )
      // The mark that begins a note's text is Ember's to draw: it is left out.
      notes.map(note => storyText(document, note)) shouldBe Vector(" Eine Quelle", " Ende")
      notes.flatMap(note => document.subtreeOf(note.id).flatMap(document.node)).collect {
        case foreign: ForeignInlineNode => foreign
      } shouldBe empty
      // The link in the footnote is read with the footnotes' own relationships.
      document
        .subtreeOf(notes.head.id)
        .flatMap(document.node)
        .collect { case link: LinkNode =>
          link.target.url.value
        }
        .toVector shouldBe Vector("https://example.org/quelle")
      val shell = partText(document, "/word/footnotes.xml")
      shell should include("""w:type="separator"""")
      shell should include("Verwaist")
      shell should not include "Eine"
  }

  it should "write each note into its part after the notes it keeps, and give the same document" in {
    for
      first     <- read(noted())
      bytes     <- write(first.document)
      main      <- part(bytes, "/word/document.xml")
      footnotes <- part(bytes, "/word/footnotes.xml")
      endnotes  <- part(bytes, "/word/endnotes.xml")
      rels      <- part(bytes, "/word/_rels/footnotes.xml.rels")
      second    <- read(bytes)
      third     <- write(second.document).flatMap(read)
    yield
      withoutParts(second.document) shouldBe withoutParts(first.document)
      comparable(third.document) shouldBe comparable(second.document)
      // After the largest id of the part: the footnotes kept 2, the endnotes' separators 0 and 1.
      main should include("""<w:footnoteReference w:id="3"/>""")
      main should include("""<w:endnoteReference w:id="2"/>""")
      footnotes should include("""<w:footnote w:id="3">""")
      footnotes should include("Verwaist")
      footnotes should include(
        """<w:r><w:rPr><w:rStyle w:val="Funotenzeichen"/></w:rPr><w:footnoteRef/></w:r>"""
      )
      endnotes should include("""<w:endnote w:id="2">""")
      rels should include("https://example.org/quelle")
  }

  it should "write a note made in Ember into a new part with Word's separators" in {
    for
      bytes  <- write(made)
      main   <- part(bytes, "/word/document.xml")
      notes  <- part(bytes, "/word/footnotes.xml")
      types  <- DocxSectionSpec.typesOf(bytes, Vector("/word/footnotes.xml"))
      second <- read(bytes)
    yield
      types shouldBe Vector(Some(Wml.FootnotesType))
      notes should include("""<w:footnote w:type="separator" w:id="-1">""")
      notes should include("""<w:footnote w:type="continuationSeparator" w:id="0">""")
      notes should include("""<w:footnote w:id="1">""")
      // Without Word's "footnote reference" in the sheet the reference is raised.
      main should include(
        """<w:r><w:rPr><w:vertAlign w:val="superscript"/></w:rPr><w:footnoteReference w:id="1"/></w:r>"""
      )
      val found = notesOf(second.document)
      found.map(note => storyText(second.document, note)) shouldBe Vector("Notiz")
      found.map(_.marks.get(VerticalPosition.markId)) shouldBe
        Vector(Some(VerticalPosition(Script.Superscript)))
  }

  it should "keep a reference the file left plain, and the mark of other formatting in its note" in {
    // The reference in the body without its style: the note keeps its own mark, which is styled.
    val plain = noted((name, text) =>
      if name == "word/document.xml" then
        text.replaceFirst("""<w:rPr><w:rStyle w:val="Funotenzeichen"/></w:rPr>""", "")
      else text
    )
    for
      first  <- read(plain)
      bytes  <- write(first.document)
      main   <- part(bytes, "/word/document.xml")
      second <- read(bytes)
    yield
      val note = notesOf(first.document).head
      note.marks.contains(CharacterStyle.markId) shouldBe false
      note.marks.contains(DocxRunExtras.markId) shouldBe true
      storyText(first.document, note) shouldBe " Eine Quelle"
      // The export does not take it for a note made in Ember, which would get the style.
      main should include("""<w:r><w:footnoteReference w:id="3"/></w:r>""")
      withoutParts(second.document) shouldBe withoutParts(first.document)
  }

  it should "keep the notes as Word wrote them in a profile without notes" in {
    val plain = new ember.editor.document.DocumentProfile(additions = Vector(DocxFormat.addition()))
    val small = ExtensionResolver
      .resolve(plain.extensions(NodeIdGenerator.sequential("n")))
      .fold(e => throw new AssertionError(e.toString), _.schema)
    for
      imported <- DocxImport
        .read(noted(), small, DocxMediaStore.inMemory(), NodeIdGenerator.sequential("n"))
        .map(_.fold(e => throw new AssertionError(e.kind), identity))
      bytes     <- write(imported.document)
      footnotes <- part(bytes, "/word/footnotes.xml")
    yield
      imported.losses.map(_.what) should contain(s"{$wordNs}footnoteReference")
      footnotes should include("Eine")
      footnotes should include("""<w:footnote w:id="1">""")
  }

object DocxNoteSpec:

  private val wordNs = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
  private val relNs  = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"

  def notesOf(document: DocumentRead): Vector[NoteNode] =
    document
      .subtreeOf(document.rootId)
      .toVector
      .flatMap(document.node)
      .collect { case note: NoteNode => note }

  def storyText(document: DocumentRead, note: NoteNode): String =
    document
      .subtreeOf(note.id)
      .flatMap(document.node)
      .collect { case text: TextNode => text.text }
      .mkString

  def partText(document: DocumentRead, name: String): String =
    document.nodes.collectFirst {
      case part: PreservedPartNode if part.name == name =>
        part.content match
          case DocxPartContent.Xml(text) => text
          case _                         => ""
    }.get

  private def separators(element: String, first: Int): String =
    s"""<w:$element w:type="separator" w:id="$first"><w:p><w:r><w:separator/></w:r></w:p></w:$element>""" +
      s"""<w:$element w:type="continuationSeparator" w:id="${first + 1}"><w:p><w:r><w:continuationSeparator/></w:r></w:p></w:$element>"""

  /** A paragraph with a footnote and an endnote: the footnote with a link of its part's own, beside
    * a note nothing refers to; the endnotes with the separators of older Word, 0 and 1. `change` is
    * applied to the text of each part.
    */
  def noted(change: (String, String) => String = (_, text) => text): Array[Byte] =
    val body =
      """<w:p><w:r><w:t>Satz</w:t></w:r><w:r><w:rPr><w:rStyle w:val="Funotenzeichen"/></w:rPr><w:footnoteReference w:id="1"/></w:r>""" +
        """<w:r><w:t xml:space="preserve"> und </w:t></w:r><w:r><w:rPr><w:rStyle w:val="Endnotenzeichen"/></w:rPr><w:endnoteReference w:id="2"/></w:r></w:p>"""
    val footnotes =
      s"""<w:footnotes xmlns:w="$wordNs" xmlns:r="$relNs">${separators("footnote", -1)}""" +
        """<w:footnote w:id="1"><w:p><w:pPr><w:pStyle w:val="Funotentext"/></w:pPr><w:r><w:rPr><w:rStyle w:val="Funotenzeichen"/></w:rPr><w:footnoteRef/></w:r>""" +
        """<w:r><w:t xml:space="preserve"> Eine </w:t></w:r><w:hyperlink r:id="rIdL1"><w:r><w:t>Quelle</w:t></w:r></w:hyperlink></w:p></w:footnote>""" +
        """<w:footnote w:id="2"><w:p><w:r><w:t>Verwaist</w:t></w:r></w:p></w:footnote></w:footnotes>"""
    val endnotes =
      s"""<w:endnotes xmlns:w="$wordNs" xmlns:r="$relNs">${separators("endnote", 0)}""" +
        """<w:endnote w:id="2"><w:p><w:r><w:rPr><w:rStyle w:val="Endnotenzeichen"/></w:rPr><w:endnoteRef/></w:r>""" +
        """<w:r><w:t xml:space="preserve"> Ende</w:t></w:r></w:p></w:endnote></w:endnotes>"""
    val styles =
      s"""<w:styles xmlns:w="$wordNs">
         |<w:style w:type="paragraph" w:default="1" w:styleId="Standard"><w:name w:val="Normal"/></w:style>
         |<w:style w:type="paragraph" w:styleId="Funotentext"><w:name w:val="footnote text"/><w:basedOn w:val="Standard"/></w:style>
         |<w:style w:type="character" w:styleId="Funotenzeichen"><w:name w:val="footnote reference"/><w:rPr><w:vertAlign w:val="superscript"/></w:rPr></w:style>
         |<w:style w:type="character" w:styleId="Endnotenzeichen"><w:name w:val="endnote reference"/><w:rPr><w:vertAlign w:val="superscript"/></w:rPr></w:style>
         |</w:styles>""".stripMargin
    val main =
      s"""<w:document xmlns:w="$wordNs" xmlns:r="$relNs"><w:body>$body</w:body></w:document>"""
    val wml   = "application/vnd.openxmlformats-officedocument.wordprocessingml."
    val parts = Vector(
      ("word/footnotes.xml", footnotes, wml + "footnotes+xml", "footnotes", "rIdN1"),
      ("word/endnotes.xml", endnotes, wml + "endnotes+xml", "endnotes", "rIdN2"),
      ("word/styles.xml", styles, wml + "styles+xml", "styles", "rIdS")
    )
    val overrides = parts
      .map((name, _, kind, _, _) => s"""<Override PartName="/$name" ContentType="$kind"/>""")
      .mkString
    val rels = parts.map { (name, _, _, kind, id) =>
      s"""<Relationship Id="$id" Type="$relNs/$kind" Target="${name.stripPrefix("word/")}"/>"""
    }.mkString
    Fixtures.zip(
      Seq(
        Fixtures.deflated(
          "[Content_Types].xml",
          s"""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
             |<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
             |<Default Extension="xml" ContentType="application/xml"/>
             |<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
             |$overrides</Types>""".stripMargin
        ),
        Fixtures.deflated("_rels/.rels", Fixtures.packageRelationships),
        Fixtures.deflated("word/document.xml", change("word/document.xml", main)),
        Fixtures.deflated(
          "word/_rels/document.xml.rels",
          s"""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">$rels</Relationships>"""
        ),
        Fixtures.deflated(
          "word/_rels/footnotes.xml.rels",
          s"""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rIdL1" Type="$relNs/hyperlink" Target="https://example.org/quelle" TargetMode="External"/></Relationships>"""
        )
      ) ++ parts.map((name, content, _, _, _) => Fixtures.deflated(name, change(name, content)))
    )

  /** A document made in Ember: a paragraph with a footnote of one paragraph. */
  def made: Document =
    val base = DocxRoundTripSpec.profile
      .emptyDocument(DocxRoundTripSpec.schema, NodeIdGenerator.sequential("e"))
      .fold(e => throw new AssertionError(e.toString), identity)
    val paragraph = ParagraphNode(NodeId("p"), Vector(NodeId("pt"), NodeId("note")))
    val nodes     = Vector(
      paragraph,
      TextNode(NodeId("pt"), "Satz", MarkSet.empty),
      NoteNode(NodeId("note"), NoteKind.Footnote, Vector(NodeId("np"))),
      ParagraphNode(NodeId("np"), Vector(NodeId("nt"))),
      TextNode(NodeId("nt"), "Notiz", MarkSet.empty)
    )
    Document
      .build(
        DocxRoundTripSpec.schema,
        base.rootId,
        base.nodes.toVector.map {
          case root: RootNode if root.id == base.rootId =>
            root.copy(children = Vector(paragraph.id) ++ root.children)
          case other => other
        } ++ nodes,
        base.headId
      )
      .fold(e => throw new AssertionError(e.toString), identity)
