package ember.editor.docx

import ember.editor.core.*
import ember.editor.document.{ForeignDisplay, ForeignInlineNode, PictureCrop, PictureRotation}
import ember.editor.image.{ImageNode, MediaReference, PositivePixels}
import ember.editor.richtext.{ParagraphNode, StandardMarks}
import org.scalatest.flatspec.AsyncFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.concurrent.Future

/** Pictures, floating drawings, alternative content and the pictures of foreign objects in DOCX
  * (docs/WORD-LEVEL-PLAN.md, appendix B, DX2 steps 3 to 6; D-WL153 to D-WL158), on the JVM and on
  * Scala.js.
  */
final class DocxPictureSpec extends AsyncFlatSpec with Matchers:

  implicit override def executionContext: scala.concurrent.ExecutionContext =
    TestPlatform.executionContext

  import DocxPictureSpec.*
  import DocxRoundTripSpec.{children, comparable, part, replaced, schema, withoutParts}

  behavior of "DOCX pictures"

  it should "read a picture in the line as an image with its source, size, text and title" in {
    val media = DocxMediaStore.inMemory()
    for imported <- read(pictures(), media)
    yield
      val document = imported.document
      val images   = imagesOf(document)
      images should have length 2
      val inline = images(0)
      inline.alt shouldBe "Ein Hund"
      inline.title shouldBe Some("Bello")
      inline.width.map(_.value) shouldBe Some(100)
      inline.height.map(_.value) shouldBe Some(50)
      media.entries(inline.source.src.value) shouldBe png(4, 2)
      // The run's formatting stands on the picture, the drawing in its carrier.
      inline.marks.contains(StandardMarks.Strong.markId) shouldBe true
      drawingOf(inline) should include("a:srcRect")
      // The floating picture floats where the schema has pages (WL9, D-WL223; DocxFloatingSpec);
      // its anchor is kept.
      val floating = images(1)
      floating.title shouldBe None
      floating.source shouldBe inline.source
      drawingOf(floating) should include("wp:anchor")
      drawingOf(floating) should include("wp:wrapSquare")
      floating.format.get(ember.editor.section.Floating) shouldBe defined
  }

  it should "keep what it shows by neither engine, and show the fallback picture of a foreign object" in {
    val media = DocxMediaStore.inMemory()
    for imported <- read(pictures(), media)
    yield
      val displays = foreignOf(imported.document).map(_.display)
      displays.map(_.name) shouldBe Vector("Picture", "Chart", "Shape", "Object", "Text box")
      displays(0) shouldBe ForeignDisplay.Box("Picture")
      displays(1) shouldBe ForeignDisplay.Box("Chart")
      // The shape's alternative content: no choice Ember maps, so the fallback's picture.
      displays(2) match
        case ForeignDisplay.Picture(source, "Shape", width, height) =>
          media.entries(source.src.value) shouldBe png(3, 3)
          width.map(_.value) shouldBe Some(96)
          height.map(_.value) shouldBe Some(48)
        case other => fail(other.toString)
      // An embedded object shows its preview in a type Ember shows.
      displays(3) match
        case ForeignDisplay.Picture(_, "Object", width, height) =>
          width.map(_.value) shouldBe Some(72)
          height.map(_.value) shouldBe Some(36)
        case other => fail(other.toString)
      displays(4) shouldBe ForeignDisplay.Box("Text box")
  }

  it should "give the same document after an export and write an unchanged picture back unchanged" in {
    val media = DocxMediaStore.inMemory()
    for
      first <- read(pictures(), media)
      bytes <- write(first.document, media)
      again = DocxMediaStore.inMemory()
      second <- read(bytes, again)
      main   <- part(bytes, "/word/document.xml")
      rels   <- part(bytes, "/word/_rels/document.xml.rels")
      third  <- write(second.document, again).flatMap(read(_, DocxMediaStore.inMemory()))
    yield
      withoutParts(second.document) shouldBe withoutParts(first.document)
      comparable(third.document) shouldBe comparable(second.document)
      main should include("r:embed=\"rId7\"")
      main should include("<a:srcRect l=\"1000\" t=\"2000\"/>")
      rels should include("media/image1.png")
      rels should include("media/image2.emf")
      again.entries.values.toVector.map(_.toVector) should contain(png(4, 2).toVector)
  }

  it should "write a changed size, text and title into the drawing the file had" in {
    val media = DocxMediaStore.inMemory()
    for
      first <- read(pictures(), media)
      changed = replaced(first.document) {
        case image: ImageNode if image.title.contains("Bello") =>
          image.copy(
            alt = "Zwei Hunde",
            title = None,
            width = PositivePixels.parse(200),
            height = PositivePixels.parse(100)
          )
      }
      bytes  <- write(changed, media)
      main   <- part(bytes, "/word/document.xml")
      second <- read(bytes, DocxMediaStore.inMemory())
    yield
      val image = imagesOf(second.document).head
      (image.alt, image.title, image.width.map(_.value), image.height.map(_.value)) shouldBe
        ("Zwei Hunde", None, Some(200), Some(100))
      main should include("<wp:extent cx=\"1905000\" cy=\"952500\"/>")
      main should include("<a:ext cx=\"1905000\" cy=\"952500\"/>")
      // What Ember does not map stays: the crop, the name, the attribute order.
      main should include("<a:srcRect l=\"1000\" t=\"2000\"/>")
      main should include("<wp:docPr id=\"1\" name=\"Bild 1\" descr=\"Zwei Hunde\"/>")
  }

  it should "read a picture's crop and turn and write changed ones into its drawing (WL11)" in {
    val media = DocxMediaStore.inMemory()
    for
      first <- read(pictures(), media)
      before  = imagesOf(first.document).head
      changed = replaced(first.document) {
        case image: ImageNode if image.title.contains("Bello") =>
          image.copy(format =
            image.format + PictureRotation(5400000) + PictureCrop(5000, 0, 10000, 0)
          )
      }
      bytes  <- write(changed, media)
      main   <- part(bytes, "/word/document.xml")
      second <- read(bytes, DocxMediaStore.inMemory())
    yield
      before.format.get(PictureCrop) shouldBe Some(PictureCrop(1000, 2000, 0, 0))
      before.format.get(PictureRotation) shouldBe None
      val image = imagesOf(second.document).head
      image.format.get(PictureRotation) shouldBe Some(PictureRotation(5400000))
      image.format.get(PictureCrop) shouldBe Some(PictureCrop(5000, 0, 10000, 0))
      main should include("<a:srcRect l=\"5000\" r=\"10000\"/><a:stretch>")
      main should include("<a:xfrm rot=\"5400000\">")
      // Turned a quarter, the picture of 100 by 50 pixels reaches 25 pixels above and below its box;
      // it reaches less far sideways, which takes no room.
      main should include("<wp:effectExtent l=\"0\" t=\"238125\" r=\"0\" b=\"238125\"/>")
      // The floating picture is as it was.
      imagesOf(second.document)(1).format.get(PictureRotation) shouldBe None
  }

  it should "take a crop and a turn off a picture" in {
    val media = DocxMediaStore.inMemory()
    for
      first <- read(pictures(), media)
      turned = replaced(first.document) {
        case image: ImageNode if image.title.contains("Bello") =>
          image.copy(format = image.format + PictureRotation(2700000))
      }
      once <- write(turned, media).flatMap(read(_, media))
      plain = replaced(once.document) {
        case image: ImageNode if image.title.contains("Bello") =>
          image.copy(format = image.format - PictureRotation.propertyId - PictureCrop.propertyId)
      }
      bytes  <- write(plain, media)
      main   <- part(bytes, "/word/document.xml")
      second <- read(bytes, DocxMediaStore.inMemory())
    yield
      val image = imagesOf(second.document).head
      image.format.get(PictureRotation) shouldBe None
      image.format.get(PictureCrop) shouldBe None
      // The first picture's drawing; the EMF picture further on keeps its crop as a foreign object.
      val drawn = main.substring(0, main.indexOf("Bild 2"))
      drawn should not include "srcRect"
      drawn should not include "rot="
      drawn should include("<wp:effectExtent l=\"0\" t=\"0\" r=\"0\" b=\"0\"/>")
  }

  it should "write the turn and crop of a picture made in Ember" in {
    val media = DocxMediaStore.inMemory()
    for
      first  <- read(pictures(), media)
      stored <- media.store(png(32, 16), "image/png", "neu.png")(using executionContext)
      source = stored.fold(e => fail(e.kind), identity)
      made   = ImageNode(
        NodeId("made"),
        source,
        alt = "Neu",
        format = FormatSet.of(PictureRotation(10800000), PictureCrop(0, 25000, 0, 0))
      )
      document = added(first.document, made)
      bytes  <- write(document, media)
      main   <- part(bytes, "/word/document.xml")
      second <- read(bytes, DocxMediaStore.inMemory())
    yield
      val image = imagesOf(second.document).find(_.alt == "Neu").get
      image.format.get(PictureRotation) shouldBe Some(PictureRotation(10800000))
      image.format.get(PictureCrop) shouldBe Some(PictureCrop(0, 25000, 0, 0))
      main should include("<a:srcRect t=\"25000\"/>")
      main should include("rot=\"10800000\"")
  }

  it should "write a picture made in Ember into a part of its own, at the size its bytes say" in {
    val media = DocxMediaStore.inMemory()
    for
      first  <- read(pictures(), media)
      stored <- media.store(png(32, 16), "image/png", "neu.png")(using executionContext)
      source   = stored.fold(e => fail(e.kind), identity)
      made     = ImageNode(NodeId("made"), source, alt = "Neu")
      document = added(first.document, made)
      bytes <- write(document, media)
      main  <- part(bytes, "/word/document.xml")
      rels  <- part(bytes, "/word/_rels/document.xml.rels")
      parts <- DocxRoundTripSpec.names(bytes)
      again = DocxMediaStore.inMemory()
      second <- read(bytes, again)
    yield
      rels should include("Target=\"media/ember-image1.png\"")
      parts should contain("/word/media/ember-image1.png")
      val image = imagesOf(second.document).find(_.alt == "Neu").get
      image.alt shouldBe "Neu"
      (image.width.map(_.value), image.height.map(_.value)) shouldBe (Some(32), Some(16))
      again.entries(image.source.src.value).toVector shouldBe png(32, 16).toVector
      // Every drawing has an id of its own.
      val ids = "<wp:docPr id=\"(\\d+)\"".r.findAllMatchIn(main).map(_.group(1)).toVector
      ids.distinct shouldBe ids
      ids should have length 6
  }

  it should "give a copied picture an id of its own and the same part" in {
    val media = DocxMediaStore.inMemory()
    for
      first <- read(pictures(), media)
      original = imagesOf(first.document).head
      document = added(first.document, original.copy(id = NodeId("copy")))
      bytes  <- write(document, media)
      main   <- part(bytes, "/word/document.xml")
      second <- read(bytes, DocxMediaStore.inMemory())
    yield
      "r:embed=\"rId7\"".r.findAllMatchIn(main).length shouldBe 3
      val ids = "<wp:docPr id=\"(\\d+)\"".r.findAllMatchIn(main).map(_.group(1)).toVector
      ids.distinct shouldBe ids
      imagesOf(second.document) should have length 3
  }

  it should "name the new part of a picture whose source changed, without the old one's extensions" in {
    val media = DocxMediaStore.inMemory()
    for
      first  <- read(pictures(), media)
      stored <- media.store(png(8, 8), "image/png", "anders.png")(using executionContext)
      source  = stored.fold(e => fail(e.kind), identity)
      changed = replaced(first.document) {
        case image: ImageNode if image.title.contains("Bello") => image.copy(source = source)
      }
      bytes <- write(changed, media)
      main  <- part(bytes, "/word/document.xml")
      rels  <- part(bytes, "/word/_rels/document.xml.rels")
    yield
      rels should include("Target=\"media/ember-image1.png\"")
      main should not include "svgBlip"
      // The size stays the drawing's: the picture fills the frame it had.
      main should include("<wp:extent cx=\"952500\" cy=\"476250\"/>")
  }

  it should "leave out a picture whose bytes the store does not have, and say so" in {
    val media = DocxMediaStore.inMemory()
    for
      first <- read(pictures(), media)
      source = MediaReference(
        ember.editor.image.MediaUrlPolicy.default.parse("media/fehlt.png").toOption.get,
        None
      )
      document = added(first.document, ImageNode(NodeId("lost"), source))
      exported <- DocxExport
        .write(document, media)
        .map(_.fold(e => throw new AssertionError(e.kind), identity))
    yield exported.losses.map(_.kind) should contain(DocxLossKind.DroppedContent)
  }

  it should "give a repeated drawing id a fresh one when it reads a file" in {
    val media = DocxMediaStore.inMemory()
    for imported <- read(pictures(repeatId = true), media)
    yield
      val ids = imagesOf(imported.document).map(drawingOf).map { xml =>
        "<wp:docPr id=\"(\\d+)\"".r.findFirstMatchIn(xml).map(_.group(1)).get
      }
      ids.distinct shouldBe ids
  }

  it should "keep a picture a foreign object where the profile has no images" in {
    val profile = new ember.editor.document.DocumentProfile(
      additions = Vector(DocxFormat.addition())
    )
    val withoutImages = ExtensionResolver
      .resolve(
        profile
          .extensions(NodeIdGenerator.sequential("n"))
          .filterNot(_.id == ExtensionId("ember.image"))
      )
      .fold(e => throw new IllegalStateException(e.toString), _.schema)
    for imported <- DocxImport
        .read(pictures(), withoutImages, DocxMediaStore.inMemory(), NodeIdGenerator.sequential("n"))
        .map(_.fold(e => throw new AssertionError(e.kind), identity))
    yield
      imagesOf(imported.document) shouldBe empty
      foreignOf(imported.document).head.display match
        case ForeignDisplay.Picture(_, "Picture", width, _) => width.map(_.value) shouldBe Some(100)
        case other                                          => fail(other.toString)
  }

object DocxPictureSpec:

  def read(bytes: Array[Byte], media: DocxMediaStore)(using
      scala.concurrent.ExecutionContext
  ): Future[DocxImported] =
    DocxImport
      .read(bytes, DocxRoundTripSpec.schema, media, NodeIdGenerator.sequential("n"))
      .map(_.fold(error => throw new AssertionError(error.kind), identity))

  def write(document: DocumentRead, media: DocxMediaStore)(using
      scala.concurrent.ExecutionContext
  ): Future[Array[Byte]] =
    DocxExport
      .write(document, media)
      .map(_.fold(error => throw new AssertionError(error.kind), _.bytes))

  /** The start of a PNG file that says its size: signature and header chunk, no picture data. */
  def png(width: Int, height: Int): Array[Byte] =
    def be32(value: Int) =
      Array((value >>> 24).toByte, (value >>> 16).toByte, (value >>> 8).toByte, value.toByte)
    Array[Byte](0x89.toByte, 'P', 'N', 'G', 13, 10, 26, 10, 0, 0, 0, 13, 'I', 'H', 'D', 'R') ++
      be32(width) ++ be32(height) ++ Array[Byte](8, 6, 0, 0, 0, 0, 0, 0, 0)

  def imagesOf(document: DocumentRead): Vector[ImageNode] =
    inlines(document).collect { case image: ImageNode => image }

  def foreignOf(document: DocumentRead): Vector[ForeignInlineNode] =
    inlines(document).collect { case foreign: ForeignInlineNode => foreign }

  private def inlines(document: DocumentRead): Vector[EditorNode] =
    DocxRoundTripSpec.blocks(document).flatMap(block => children(document, block.id))

  private def children(document: DocumentRead, id: NodeId): Vector[EditorNode] =
    DocxRoundTripSpec.children(document, id)

  def drawingOf(image: ImageNode): String =
    image.format
      .get(DocxDrawing.propertyId)
      .collect { case drawing: DocxDrawing => drawing.xml }
      .getOrElse("")

  /** The document with `node` at the end of its first paragraph. */
  def added(document: Document, node: EditorNode): Document =
    val first = DocxRoundTripSpec.blocks(document).collectFirst { case p: ParagraphNode => p }.get
    Document
      .build(
        DocxRoundTripSpec.schema,
        document.rootId,
        document.nodes.toVector.map {
          case paragraph: ParagraphNode if paragraph.id == first.id =>
            paragraph.copy(children = paragraph.children :+ node.id)
          case other => other
        } :+ node,
        document.headId
      )
      .fold(e => throw new AssertionError(e.toString), identity)

  private val namespaces =
    Vector(
      "w"    -> "http://schemas.openxmlformats.org/wordprocessingml/2006/main",
      "r"    -> "http://schemas.openxmlformats.org/officeDocument/2006/relationships",
      "wp"   -> "http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing",
      "a"    -> "http://schemas.openxmlformats.org/drawingml/2006/main",
      "pic"  -> "http://schemas.openxmlformats.org/drawingml/2006/picture",
      "c"    -> "http://schemas.openxmlformats.org/drawingml/2006/chart",
      "mc"   -> "http://schemas.openxmlformats.org/markup-compatibility/2006",
      "wps"  -> "http://schemas.microsoft.com/office/word/2010/wordprocessingShape",
      "v"    -> "urn:schemas-microsoft-com:vml",
      "o"    -> "urn:schemas-microsoft-com:office:office",
      "asvg" -> "http://schemas.microsoft.com/office/drawing/2016/SVG/main"
    ).map((prefix, ns) => s"""xmlns:$prefix="$ns"""").mkString(" ")

  private def inLine(id: Int, embed: String, extras: String = ""): String =
    s"""<w:drawing><wp:inline distT="0" distB="0" distL="0" distR="0">
       |<wp:extent cx="952500" cy="476250"/><wp:effectExtent l="0" t="0" r="0" b="0"/>
       |<wp:docPr id="$id" name="Bild $id" descr="Ein Hund" title="Bello"/>
       |<wp:cNvGraphicFramePr><a:graphicFrameLocks noChangeAspect="1"/></wp:cNvGraphicFramePr>
       |<a:graphic><a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture">
       |<pic:pic><pic:nvPicPr><pic:cNvPr id="0" name="hund.png"/><pic:cNvPicPr/></pic:nvPicPr>
       |<pic:blipFill><a:blip r:embed="$embed">$extras</a:blip><a:srcRect l="1000" t="2000"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>
       |<pic:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="952500" cy="476250"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></pic:spPr>
       |</pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing>""".stripMargin

  /** A body of every kind of drawing DX2 maps or shows: a picture in the line with an SVG
    * extension, a floating one, an EMF picture, a chart, a shape with a VML fallback picture, an
    * embedded object with a preview and a VML text box.
    */
  def pictures(repeatId: Boolean = false): Array[Byte] =
    val svg =
      """<a:extLst><a:ext uri="{96DAC541-7B7A-43D3-8B79-37D633B846F1}"><asvg:svgBlip r:embed="rId11"/></a:ext></a:extLst>"""
    val body =
      s"""<w:p><w:r><w:rPr><w:b/></w:rPr>${inLine(1, "rId7", svg)}</w:r><w:r><w:t>Text</w:t></w:r></w:p>
         |<w:p><w:r><w:drawing><wp:anchor distT="0" distB="0" distL="114300" distR="114300" simplePos="0" relativeHeight="2" behindDoc="0" locked="0" layoutInCell="1" allowOverlap="1">
         |<wp:simplePos x="0" y="0"/><wp:positionH relativeFrom="column"><wp:posOffset>0</wp:posOffset></wp:positionH>
         |<wp:positionV relativeFrom="paragraph"><wp:posOffset>0</wp:posOffset></wp:positionV>
         |<wp:extent cx="952500" cy="476250"/><wp:effectExtent l="0" t="0" r="0" b="0"/><wp:wrapSquare wrapText="bothSides"/>
         |<wp:docPr id="${
          if repeatId then 1 else 2
        }" name="Bild 2"/><wp:cNvGraphicFramePr/>
         |<a:graphic><a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture">
         |<pic:pic><pic:nvPicPr><pic:cNvPr id="0" name="hund.png"/><pic:cNvPicPr/></pic:nvPicPr>
         |<pic:blipFill><a:blip r:embed="rId7"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>
         |<pic:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="952500" cy="476250"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></pic:spPr>
         |</pic:pic></a:graphicData></a:graphic></wp:anchor></w:drawing></w:r></w:p>
         |<w:p><w:r>${inLine(3, "rId8").replace("Bello", "EMF")}</w:r></w:p>
         |<w:p><w:r><w:drawing><wp:inline><wp:extent cx="952500" cy="952500"/><wp:docPr id="4" name="Diagramm 4"/>
         |<a:graphic><a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/chart"><c:chart r:id="rId9"/></a:graphicData></a:graphic>
         |</wp:inline></w:drawing></w:r></w:p>
         |<w:p><w:r><mc:AlternateContent><mc:Choice Requires="wps"><w:drawing><wp:anchor distT="0" distB="0" distL="0" distR="0" simplePos="0" relativeHeight="3" behindDoc="0" locked="0" layoutInCell="1" allowOverlap="1">
         |<wp:simplePos x="0" y="0"/><wp:positionH relativeFrom="column"><wp:posOffset>0</wp:posOffset></wp:positionH>
         |<wp:positionV relativeFrom="paragraph"><wp:posOffset>0</wp:posOffset></wp:positionV>
         |<wp:extent cx="914400" cy="457200"/><wp:wrapNone/><wp:docPr id="5" name="Form 5"/><wp:cNvGraphicFramePr/>
         |<a:graphic><a:graphicData uri="http://schemas.microsoft.com/office/word/2010/wordprocessingShape"><wps:wsp><wps:cNvSpPr/><wps:spPr/><wps:bodyPr/></wps:wsp></a:graphicData></a:graphic>
         |</wp:anchor></w:drawing></mc:Choice><mc:Fallback><w:pict><v:rect style="position:absolute;width:72pt;height:36pt"><v:imagedata r:id="rId10" o:title=""/></v:rect></w:pict></mc:Fallback></mc:AlternateContent></w:r></w:p>
         |<w:p><w:r><w:object w:dxaOrig="1440" w:dyaOrig="720"><v:shape id="_x0000_i1025" type="#_x0000_t75" style="width:54pt;height:27pt" o:ole=""><v:imagedata r:id="rId10" o:title=""/></v:shape><o:OLEObject Type="Embed" ProgID="Excel.Sheet.12" ShapeID="_x0000_i1025" DrawAspect="Content" ObjectID="_1" r:id="rId12"/></w:object></w:r></w:p>
         |<w:p><w:r><w:pict><v:shape style="width:100pt;height:50pt"><v:textbox><w:txbxContent><w:p><w:r><w:t>Kasten</w:t></w:r></w:p></w:txbxContent></v:textbox></v:shape></w:pict></w:r></w:p>""".stripMargin
    val main  = s"""<w:document $namespaces><w:body>$body</w:body></w:document>"""
    val image = "http://schemas.openxmlformats.org/officeDocument/2006/relationships/image"
    val rels  =
      s"""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
         |<Relationship Id="rId7" Type="$image" Target="media/image1.png"/>
         |<Relationship Id="rId8" Type="$image" Target="media/image2.emf"/>
         |<Relationship Id="rId9" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/chart" Target="charts/chart1.xml"/>
         |<Relationship Id="rId10" Type="$image" Target="media/image3.png"/>
         |<Relationship Id="rId11" Type="$image" Target="media/image4.svg"/>
         |<Relationship Id="rId12" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/package" Target="embeddings/sheet1.xlsx"/>
         |</Relationships>""".stripMargin
    Fixtures.zip(
      Seq(
        Fixtures.deflated(
          "[Content_Types].xml",
          """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
            |<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
            |<Default Extension="xml" ContentType="application/xml"/>
            |<Default Extension="png" ContentType="image/png"/>
            |<Default Extension="emf" ContentType="image/x-emf"/>
            |<Default Extension="svg" ContentType="image/svg+xml"/>
            |<Default Extension="xlsx" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"/>
            |<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
            |<Override PartName="/word/charts/chart1.xml" ContentType="application/vnd.openxmlformats-officedocument.drawingml.chart+xml"/>
            |</Types>""".stripMargin
        ),
        Fixtures.deflated("_rels/.rels", Fixtures.packageRelationships),
        Fixtures.deflated("word/document.xml", main),
        Fixtures.deflated("word/_rels/document.xml.rels", rels),
        Fixtures.stored("word/media/image1.png", png(4, 2)),
        Fixtures.stored("word/media/image2.emf", Array[Byte](1, 0, 0, 0)),
        Fixtures.stored("word/media/image3.png", png(3, 3)),
        Fixtures.stored("word/media/image4.svg", "<svg xmlns=\"http://www.w3.org/2000/svg\"/>"),
        Fixtures.stored("word/embeddings/sheet1.xlsx", Array[Byte](0x50, 0x4b, 5, 6)),
        Fixtures.deflated(
          "word/charts/chart1.xml",
          """<c:chartSpace xmlns:c="http://schemas.openxmlformats.org/drawingml/2006/chart"/>"""
        )
      )
    )
