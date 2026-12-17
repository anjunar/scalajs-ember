package ember.editor.docx

import ember.editor.core.*
import ember.editor.richtext.ParagraphNode
import ember.editor.section.*
import org.scalatest.flatspec.AsyncFlatSpec
import org.scalatest.matchers.should.Matchers

/** Text boxes in DOCX (docs/WORD-LEVEL-PLAN.md, 5.7.10; WL9, D-WL226): a shape of Word 2010 with a
  * text box read as a [[TextBoxNode]] with its text, size and place; written back in the run the
  * file had, its fallback kept while the size and the place are as the file wrote them; a box made
  * in Ember written as Word's new one; on JVM and Scala.js.
  */
final class DocxTextBoxSpec extends AsyncFlatSpec with Matchers:

  implicit override def executionContext: scala.concurrent.ExecutionContext =
    TestPlatform.executionContext

  import DocxRoundTripSpec.{docx, part, read, replaced, write}

  behavior of "DOCX text boxes"

  private val namespaces = Vector(
    "wp"  -> "http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing",
    "a"   -> "http://schemas.openxmlformats.org/drawingml/2006/main",
    "mc"  -> "http://schemas.openxmlformats.org/markup-compatibility/2006",
    "wps" -> "http://schemas.microsoft.com/office/word/2010/wordprocessingShape",
    "v"   -> "urn:schemas-microsoft-com:vml"
  ).map((prefix, ns) => s"""xmlns:$prefix="$ns"""").mkString(" ")

  private val text =
    """<w:p><w:r><w:rPr><w:b/></w:rPr><w:t>Im Kasten</w:t></w:r></w:p><w:p><w:r><w:t>Zweite</w:t></w:r></w:p>"""

  /** A run with a text box as Word writes it: the shape in the choice, VML in the fallback. */
  private def box(content: String = text, fallback: Boolean = true): String =
    val vml =
      if fallback then
        s"""<mc:Fallback><w:pict><v:rect style="position:absolute;width:144pt;height:72pt"><v:textbox><w:txbxContent>$content</w:txbxContent></v:textbox></v:rect></w:pict></mc:Fallback>"""
      else ""
    s"""<w:r $namespaces><w:rPr><w:noProof/></w:rPr><mc:AlternateContent><mc:Choice Requires="wps"><w:drawing><wp:anchor distT="45720" distB="45720" distL="114300" distR="114300" simplePos="0" relativeHeight="251659264" behindDoc="0" locked="0" layoutInCell="1" allowOverlap="1">""" +
      """<wp:simplePos x="0" y="0"/><wp:positionH relativeFrom="column"><wp:posOffset>0</wp:posOffset></wp:positionH><wp:positionV relativeFrom="paragraph"><wp:posOffset>0</wp:posOffset></wp:positionV>""" +
      """<wp:extent cx="1828800" cy="914400"/><wp:effectExtent l="0" t="0" r="0" b="0"/><wp:wrapSquare wrapText="bothSides"/><wp:docPr id="1" name="Textfeld 1"/><wp:cNvGraphicFramePr/>""" +
      """<a:graphic><a:graphicData uri="http://schemas.microsoft.com/office/word/2010/wordprocessingShape"><wps:wsp><wps:cNvSpPr txBox="1"/><wps:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="1828800" cy="914400"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></wps:spPr>""" +
      s"""<wps:txbx><w:txbxContent>$content</w:txbxContent></wps:txbx><wps:bodyPr/></wps:wsp></a:graphicData></a:graphic></wp:anchor></w:drawing></mc:Choice>$vml</mc:AlternateContent></w:r>"""

  private def body(run: String): Array[Byte] =
    docx(s"""<w:p><w:r><w:t>Vor dem Kasten</w:t></w:r>$run</w:p>""")

  private val square = Floating(
    FloatAxis(FloatFrom.Column),
    FloatAxis(FloatFrom.Paragraph),
    FloatWrap.Square,
    FloatDistances(
      Length.emu(45720),
      Length.emu(45720),
      Length.emu(114300),
      Length.emu(114300)
    )
  )

  private def boxes(document: Document): Vector[TextBoxNode] =
    document.nodes.toVector.collect { case found: TextBoxNode => found }

  private def textOf(document: Document, id: NodeId): Vector[String] =
    document
      .childrenOf(id)
      .map(block =>
        document
          .subtreeOf(block)
          .flatMap(document.node)
          .collect { case text: TextNode => text.text }
          .mkString
      )

  private def carrier(found: TextBoxNode): String =
    found.format
      .get(DocxDrawing.propertyId)
      .collect { case drawing: DocxDrawing => drawing.xml }
      .getOrElse("")

  private def count(in: String, what: String): Int = in.sliding(what.length).count(_ == what)

  it should "read Word's text box as a text box with its text, its size and its place" in {
    for imported <- read(body(box()))
    yield
      val found = boxes(imported.document)
      found should have length 1
      found.head.width shouldBe Length.emu(1828800)
      found.head.height shouldBe Length.emu(914400)
      found.head.floating shouldBe Some(square)
      textOf(imported.document, found.head.id) shouldBe Vector("Im Kasten", "Zweite")
      // The run as the file wrote it, without the text of the box.
      carrier(found.head) should include("<w:noProof/>")
      carrier(found.head) should include("mc:Fallback")
      count(carrier(found.head), "Im Kasten") shouldBe 1
      imported.losses.map(_.kind) should not contain DocxLossKind.PreservedOnly
  }

  it should "write an unchanged text box back with its fallback, its text in both" in {
    for
      first  <- read(body(box()))
      bytes  <- write(first.document)
      main   <- part(bytes, "/word/document.xml")
      second <- read(bytes)
    yield
      main should include("<mc:Fallback>")
      main should include("<w:noProof/>")
      count(main, "Im Kasten") shouldBe 2
      count(main, "cx=\"1828800\"") shouldBe 2
      val again = boxes(second.document)
      again.map(_.floating) shouldBe Vector(Some(square))
      textOf(second.document, again.head.id) shouldBe Vector("Im Kasten", "Zweite")
      carrier(again.head) shouldBe carrier(boxes(first.document).head)
  }

  it should "leave the fallback out once the box's text changed" in {
    for
      first <- read(body(box()))
      document = replaced(first.document) {
        case text: TextNode if text.text == "Zweite" => text.copy(text = "Geändert")
      }
      bytes  <- write(document)
      main   <- part(bytes, "/word/document.xml")
      second <- read(bytes)
    yield
      main should not include "mc:Fallback"
      count(main, "Im Kasten") shouldBe 1
      main should include("Geändert")
      val again = boxes(second.document)
      textOf(second.document, again.head.id) shouldBe Vector("Im Kasten", "Geändert")
  }

  it should "write a changed size and place into the drawing, without the fallback" in {
    val moved = Floating(
      FloatAxis(FloatFrom.Margin, align = Some(FloatAlign.End)),
      FloatAxis(FloatFrom.Paragraph, Length.emu(36000)),
      FloatWrap.TopAndBottom
    )
    for
      first <- read(body(box()))
      document = replaced(first.document) { case found: TextBoxNode =>
        found.copy(width = Length.emu(2743200), format = found.format + moved)
      }
      bytes  <- write(document)
      main   <- part(bytes, "/word/document.xml")
      second <- read(bytes)
    yield
      main should not include "mc:Fallback"
      main should include("Requires=\"wps\"")
      count(main, "cx=\"2743200\"") shouldBe 2
      main should include("<wp:align>right</wp:align>")
      main should include("<wp:wrapTopAndBottom/>")
      count(main, "Im Kasten") shouldBe 1
      val again = boxes(second.document)
      again.map(_.width) shouldBe Vector(Length.emu(2743200))
      again.map(_.floating) shouldBe Vector(Some(moved))
      textOf(second.document, again.head.id) shouldBe Vector("Im Kasten", "Zweite")
  }

  it should "write a text box made in Ember as Word's new text box" in {
    val floating = Floating(wrap = FloatWrap.Square)
    for
      first <- read(docx("<w:p><w:r><w:t>Text</w:t></w:r></w:p>"))
      document = {
        val source    = first.document
        val paragraph = DocxRoundTripSpec
          .blocks(source)
          .collectFirst { case p: ParagraphNode =>
            p
          }
          .get
        val made = TextBoxNode(
          NodeId("box"),
          Length.pixels(200),
          Length.pixels(90),
          Vector(NodeId("box-p")),
          FormatSet.of(floating)
        )
        Document
          .build(
            DocxRoundTripSpec.schema,
            source.rootId,
            source.nodes.toVector.map {
              case p: ParagraphNode if p.id == paragraph.id =>
                p.copy(children = p.children :+ made.id)
              case other => other
            } ++ Vector(
              made,
              ParagraphNode(NodeId("box-p"), Vector(NodeId("box-t"))),
              TextNode(NodeId("box-t"), "Neu")
            ),
            source.headId
          )
          .fold(e => throw new AssertionError(e.toString), identity)
      }
      bytes  <- write(document)
      main   <- part(bytes, "/word/document.xml")
      second <- read(bytes)
    yield
      main should include("<mc:Choice Requires=\"wps\">")
      main should include("<wps:cNvSpPr txBox=\"1\"/>")
      main should include("<wp:anchor ")
      main should not include "docPr id=\"\""
      main should not include "mc:Fallback"
      val again = boxes(second.document)
      again.map(_.width) shouldBe Vector(Length.pixels(200))
      again.map(_.floating) shouldBe Vector(Some(floating))
      textOf(second.document, again.head.id) shouldBe Vector("Neu")
  }

  it should "keep a text box foreign that holds another, and one in a wrapper" in {
    val nested = s"""<w:p>${box(fallback = false)}</w:p>"""
    for
      inner   <- read(body(box(nested, fallback = false)))
      wrapped <- read(
        body(s"""<w:smartTag w:uri="urn:x" w:element="y">${box()}</w:smartTag>""")
      )
    yield
      boxes(inner.document) shouldBe empty
      boxes(wrapped.document) shouldBe empty
      DocxPictureSpec.foreignOf(inner.document).map(_.display.name) should contain("Text box")
      inner.losses.map(_.kind) should contain(DocxLossKind.PreservedOnly)
  }
