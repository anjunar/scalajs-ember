package ember.editor.docx

import ember.editor.core.*
import ember.editor.document.{ForeignDisplay, PictureCrop, PictureRotation, Pictures}
import ember.editor.image.{ImageNode, MediaReference, PositivePixels}
import ember.editor.section.*

/** A picture's drawing as the file wrote it (docs/WORD-LEVEL-PLAN.md, appendix B; D-WL153): the
  * `w:drawing` with its frame, `wp:inline` or `wp:anchor`, its graphic and the picture's own
  * properties. Ember maps the picture's source, size, alternative text and title into the
  * `ImageNode` that carries this, its place where it floats (WL9) and its turn and crop (WL11); the
  * export writes those into it and the rest back as it came: effects, borders, flips (D-WL154).
  */
final case class DocxDrawing(xml: String) extends FormatProperty:
  def propertyId: PropertyId = DocxDrawing.propertyId

object DocxDrawing extends PropertyType[DocxDrawing]:
  val propertyId: PropertyId = PropertyId("ember.docx.drawing/1")

  def project(property: FormatProperty): Option[DocxDrawing] = property match
    case drawing: DocxDrawing => Some(drawing)
    case _                    => None

/** What the import reads of a picture it maps (D-WL153). */
private[docx] final case class PictureRead(
    source: MediaReference,
    alt: String,
    title: Option[String],
    width: Option[PositivePixels],
    height: Option[PositivePixels],
    anchored: Boolean,
    floating: Option[Floating] = None,
    look: Vector[FormatProperty] = Vector.empty
)

/** Drawings, pictures and the pictures foreign objects show (D-WL153 to D-WL158). */
private[editor] object Drawings:

  private val Chart   = "http://schemas.openxmlformats.org/drawingml/2006/chart"
  private val ChartEx = "http://schemas.microsoft.com/office/drawing/2014/chartex"
  private val Diagram = "http://schemas.openxmlformats.org/drawingml/2006/diagram"
  private val Locked  = "http://schemas.openxmlformats.org/drawingml/2006/lockedCanvas"
  private val Wps     = "http://schemas.microsoft.com/office/word/2010/wordprocessingShape"
  private val Wpg     = "http://schemas.microsoft.com/office/word/2010/wordprocessingGroup"
  private val Wpc     = "http://schemas.microsoft.com/office/word/2010/wordprocessingCanvas"

  /** English Metric Units in one CSS pixel: 914,400 to the inch, 96 pixels to the inch. */
  val emuPerPixel: Long = 9525L

  /** The content types of pictures Ember shows, in a browser and in JavaFX alike, with the
    * extension a new part of that type gets (D-WL153). EMF, WMF and TIFF are shown by neither.
    */
  val shown: Map[String, String] = Map(
    "image/png"  -> "png",
    "image/jpeg" -> "jpeg",
    "image/gif"  -> "gif",
    "image/bmp"  -> "bmp"
  )

  def isShown(contentType: String): Boolean = shown.contains(Ascii.lower(contentType))

  private def wp(local: String): XName  = XName(Wml.WP, local)
  private def a(local: String): XName   = XName(Wml.A, local)
  private def pic(local: String): XName = XName(Wml.Pic, local)
  private def plain(local: String)      = XName("", local)

  /** The pixels of a length in EMU, rounded; none for a length no picture has. */
  def pixels(emu: Long): Option[PositivePixels] =
    val px = math.round(emu.toDouble / emuPerPixel).max(1L)
    if emu <= 0 || px > PositivePixels.max then None else PositivePixels.parse(px.toInt)

  private def emu(element: XElem, local: String): Option[Long] =
    element.attr(plain(local)).flatMap(_.toLongOption).filter(_ > 0)

  /** The frame of a drawing, `wp:inline` or `wp:anchor`, when it has exactly one. */
  def frame(drawing: XElem): Option[XElem] =
    drawing.elements match
      case Vector(only) if only.name == wp("inline") || only.name == wp("anchor") => Some(only)
      case _                                                                      => None

  private def graphicData(frame: XElem): Option[XElem] =
    frame.child(a("graphic")).flatMap(_.child(a("graphicData")))

  private def picOf(frame: XElem): Option[XElem] =
    graphicData(frame)
      .filter(_.attr(plain("uri")).contains(Wml.Pic))
      .flatMap(_.child(pic("pic")))

  private def blipOf(frame: XElem): Option[XElem] =
    picOf(frame).flatMap(_.child(pic("blipFill"))).flatMap(_.child(a("blip")))

  /** The alternative text, the title and the size a frame says, as the import reads them. */
  private def said(
      frame: XElem
  ): (String, Option[String], Option[PositivePixels], Option[PositivePixels]) =
    val docPr  = frame.child(wp("docPr"))
    val extent = frame.child(wp("extent"))
    (
      docPr.flatMap(_.attr(plain("descr"))).getOrElse(""),
      docPr.flatMap(_.attr(plain("title"))).filter(_.trim.nonEmpty),
      extent.flatMap(emu(_, "cx")).flatMap(pixels),
      extent.flatMap(emu(_, "cy")).flatMap(pixels)
    )

  private def spPrOf(frame: XElem): Option[XElem] = picOf(frame).flatMap(_.child(pic("spPr")))

  private def srcRectOf(frame: XElem): Option[XElem] =
    picOf(frame).flatMap(_.child(pic("blipFill"))).flatMap(_.child(a("srcRect")))

  /** The turn a frame's picture is drawn with (WL11): `a:xfrm`'s `rot`, brought into one turn. */
  def turnOf(frame: XElem): Option[PictureRotation] =
    spPrOf(frame)
      .flatMap(_.child(a("xfrm")))
      .flatMap(_.attr(plain("rot")))
      .flatMap(_.trim.toLongOption)
      .flatMap(PictureRotation.normalized)

  /** The crop of a frame's picture (WL11): `a:srcRect`, in thousandths of a percent, or in percent
    * where a value ends in `%` (the strict schema); none for a crop that cuts nothing or leaves
    * nothing, which the file keeps as it wrote it.
    */
  def cropOf(frame: XElem): Option[PictureCrop] =
    srcRectOf(frame).flatMap { rect =>
      def side(name: String): Option[Int] = rect.attr(plain(name)).map(_.trim) match
        case None                               => Some(0)
        case Some(value) if value.endsWith("%") =>
          value
            .dropRight(1)
            .toDoubleOption
            .filter(_.abs < 1000)
            .map(share => math.round(share * 1000).toInt)
        case Some(value) => value.toIntOption
      for
        left   <- side("l")
        top    <- side("t")
        right  <- side("r")
        bottom <- side("b")
        crop   <- PictureCrop.of(left, top, right, bottom)
      yield crop
    }

  /** A drawing as a picture Ember maps (D-WL153, D-WL154): a picture whose blip embeds a part of a
    * type Ember shows. `media` are the parts in the media store by the id of the relationship that
    * names them, with their content types.
    */
  def picture(
      drawing: XElem,
      media: Map[String, (String, MediaReference)]
  ): Option[PictureRead] =
    for
      frame                 <- frame(drawing)
      blip                  <- blipOf(frame)
      id                    <- blip.attr(Wml.r("embed"))
      (contentType, source) <- media.get(id)
      if isShown(contentType)
    yield
      val (alt, title, width, height) = said(frame)
      PictureRead(
        source,
        alt,
        title,
        width,
        height,
        frame.name == wp("anchor"),
        look = turnOf(frame).toVector ++ cropOf(frame).toVector
      )

  // -------------------------------------------------------------------------------------------
  // What a foreign object shows (D-WL157, D-WL158)
  // -------------------------------------------------------------------------------------------

  /** What a drawing, a VML picture, an embedded object or an alternative content Ember does not map
    * shows: the picture the file has for it in a type Ember shows, otherwise a box with its name.
    */
  def display(element: XElem, media: Map[String, (String, MediaReference)]): ForeignDisplay =
    element.name match
      case XName(Wml.W, "drawing")                       => drawingDisplay(element, media)
      case XName(Wml.W, "pict") | XName(Wml.W, "object") => vmlDisplay(element, media)
      case XName(Wml.Mc, "AlternateContent")             =>
        // Named after what the first choice is, shown by the branch a reader takes.
        val named = element
          .childrenNamed(XmlTree.Choice)
          .headOption
          .flatMap(_.elements.headOption)
          .orElse(branch(element).headOption)
        val name = named.fold("Object")(display(_, media).name)
        branch(element)
          .map(display(_, media))
          .collectFirst { case picture: ForeignDisplay.Picture => picture.copy(label = name) }
          .getOrElse(ForeignDisplay.Box(name))
      case _ => ForeignDisplay.Box(BodyReader.label(element))

  /** The content of an alternative content that a reader takes: the first choice whose required
    * namespaces Ember understands, otherwise the fallback (Part 3, 10.2).
    */
  def branch(alternate: XElem): Vector[XElem] =
    alternate
      .childrenNamed(XmlTree.Choice)
      .find(choice =>
        choice
          .attr(plain("Requires"))
          .toVector
          .flatMap(XmlTree.namespacesOf)
          .forall(namespace => Wml.understood(namespace))
      )
      .orElse(alternate.child(XName(Wml.Mc, "Fallback")))
      .toVector
      .flatMap(_.elements)

  /** The name of what a drawing holds. */
  def label(drawing: XElem): String =
    frame(drawing).flatMap(graphicData).fold("Drawing") { data =>
      data.attr(plain("uri")).getOrElse("") match
        case Wml.Pic         => "Picture"
        case Chart | ChartEx => "Chart"
        case Diagram         => "Diagram"
        case Wps             =>
          if data.descendants.exists(_.name == XName(Wps, "txbx")) then "Text box" else "Shape"
        case Wpg    => "Group"
        case Wpc    => "Canvas"
        case Locked => "Drawing"
        case _      => "Drawing"
    }

  private def drawingDisplay(
      drawing: XElem,
      media: Map[String, (String, MediaReference)]
  ): ForeignDisplay =
    val name = label(drawing)
    (for
      frame                 <- frame(drawing)
      blip                  <- blipOf(frame)
      id                    <- blip.attr(Wml.r("embed"))
      (contentType, source) <- media.get(id)
      if isShown(contentType)
    yield
      val (_, _, width, height) = said(frame)
      ForeignDisplay.Picture(source, name, width, height)
    ).getOrElse(ForeignDisplay.Box(name))

  private def vmlDisplay(
      element: XElem,
      media: Map[String, (String, MediaReference)]
  ): ForeignDisplay =
    val textBox = element.descendants.exists(_.name == XName(Wml.V, "textbox"))
    val images  = element.descendants.filter(_.name == XName(Wml.V, "imagedata")).toVector
    val name    =
      if element.name == Wml.w("object") then "Object"
      else if textBox then "Text box"
      else if images.nonEmpty then "Picture"
      else "Shape"
    // The shape that holds the picture, for its size.
    val shapes = element.descendants.filter(_.elements.exists(images.contains)).toVector
    images.iterator
      .flatMap { image =>
        image
          .attr(Wml.r("id"))
          .orElse(image.attr(XName(Wml.O, "relid")))
          .flatMap(media.get)
          .filter((contentType, _) => isShown(contentType))
          .map { (_, source) =>
            val style = shapes.find(_.elements.contains(image)).flatMap(_.attr(plain("style")))
            ForeignDisplay.Picture(
              source,
              name,
              style.flatMap(styleLength(_, "width")),
              style.flatMap(styleLength(_, "height"))
            )
          }
      }
      .nextOption()
      .getOrElse(ForeignDisplay.Box(name))

  /** A length of a VML style (`width:451.5pt;height:263.25pt`) in pixels. */
  def styleLength(style: String, property: String): Option[PositivePixels] =
    style
      .split(';')
      .iterator
      .map(_.trim)
      .collectFirst {
        case declaration
            if declaration.indexOf(':') > 0 &&
              Ascii.lower(declaration.substring(0, declaration.indexOf(':')).trim) == property =>
          declaration.substring(declaration.indexOf(':') + 1).trim
      }
      .flatMap { value =>
        val lower  = Ascii.lower(value)
        val unit   = lower.dropWhile(c => c.isDigit || c == '.' || c == '-')
        val number = lower.dropRight(unit.length).toDoubleOption
        val perPx  = unit match
          case "px" => Some(1.0)
          case "pt" => Some(0.75)
          case "pc" => Some(0.0625)
          case "in" => Some(1.0 / 96)
          case "cm" => Some(2.54 / 96)
          case "mm" => Some(25.4 / 96)
          case _    => None
        for
          n     <- number
          scale <- perPx
          px    <- PositivePixels.parse(math.round(n / scale).toInt)
        yield px
      }

  // -------------------------------------------------------------------------------------------
  // Drawing ids (D-WL156)
  // -------------------------------------------------------------------------------------------

  /** The tree with every drawing id (`wp:docPr/@id`) unique: the first of an id keeps it, a
    * repeated one and a missing one get the next free number past every id of the tree.
    */
  def unique(tree: XElem): XElem =
    val ids  = tree.descendants.filter(_.name == wp("docPr")).flatMap(_.attr(plain("id"))).toVector
    val good = ids.filter(id => id.nonEmpty && id.forall(_.isDigit) && id.length < 10)
    if ids.length == good.distinct.length && good.length == countOf(tree) then tree
    else
      var next                        = good.map(_.toLong).maxOption.getOrElse(0L)
      val seen                        = scala.collection.mutable.HashSet.empty[String]
      def walk(element: XElem): XElem =
        val own =
          if element.name != wp("docPr") then element
          else
            element.attr(plain("id")) match
              case Some(id) if good.contains(id) && seen.add(id) => element
              case _                                             =>
                next += 1
                seen += next.toString
                set(element, plain("id"), next.toString)
        if own.children.exists(_.isInstanceOf[XElem]) then
          own.copy(children = own.children.map {
            case child: XElem => walk(child)
            case text         => text
          })
        else own
      walk(tree)

  private def countOf(tree: XElem): Int = tree.descendants.count(_.name == wp("docPr"))

  // -------------------------------------------------------------------------------------------
  // Writing a picture (D-WL155)
  // -------------------------------------------------------------------------------------------

  /** `element` with `attribute` set where it stands, or added at the end. */
  def set(element: XElem, attribute: XName, value: String): XElem =
    if element.attr(attribute).isDefined then
      element.copy(attributes = element.attributes.map {
        case XAttr(`attribute`, _) => XAttr(attribute, value)
        case other                 => other
      })
    else element.copy(attributes = element.attributes :+ XAttr(attribute, value))

  /** The children of `element` with `change` applied to those named `name`. */
  private def within(element: XElem, name: XName)(change: XElem => XElem): XElem =
    element.copy(children = element.children.map {
      case child: XElem if child.name == name => change(child)
      case other                              => other
    })

  /** The id of the relationship a drawing's blip embeds. */
  def embedOf(drawing: XElem): Option[String] =
    frame(drawing).flatMap(blipOf).flatMap(_.attr(Wml.r("embed")))

  /** A new drawing for a picture Ember made: in the line, its blip stretched over its size. */
  def fresh(embed: String, cx: Long, cy: Long): XElem =
    def ext(name: XName) = XElem.of(name, plain("cx") -> cx.toString, plain("cy") -> cy.toString)()
    XElem.of(Wml.w("drawing"))(
      XElem.of(
        wp("inline"),
        plain("distT") -> "0",
        plain("distB") -> "0",
        plain("distL") -> "0",
        plain("distR") -> "0"
      )(
        ext(wp("extent")),
        // The id is given by `unique`, past every id of the part.
        XElem.of(wp("docPr"), plain("id") -> "", plain("name") -> "Picture")(),
        XElem.of(wp("cNvGraphicFramePr"))(
          XElem.of(a("graphicFrameLocks"), plain("noChangeAspect") -> "1")()
        ),
        XElem.of(a("graphic"))(
          XElem.of(a("graphicData"), plain("uri") -> Wml.Pic)(
            XElem.of(pic("pic"))(
              XElem.of(pic("nvPicPr"))(
                XElem.of(pic("cNvPr"), plain("id") -> "0", plain("name") -> "Picture")(),
                XElem.of(pic("cNvPicPr"))()
              ),
              XElem.of(pic("blipFill"))(
                XElem.of(a("blip"), Wml.r("embed") -> embed)(),
                XElem.of(a("stretch"))(XElem.of(a("fillRect"))())
              ),
              XElem.of(pic("spPr"))(
                XElem.of(a("xfrm"))(
                  XElem.of(a("off"), plain("x") -> "0", plain("y") -> "0")(),
                  ext(a("ext"))
                ),
                XElem.of(a("prstGeom"), plain("prst") -> "rect")(XElem.of(a("avLst"))())
              )
            )
          )
        )
      )
    )

  /** A drawing with the picture's values written in where they differ from what it says: the blip
    * embeds `embed`, the size, the alternative text and the title. A value the drawing still says
    * stays as the file wrote it, so that an unchanged picture writes back unchanged (D-WL132).
    */
  def updated(drawing: XElem, image: ImageNode, embed: String): XElem =
    frame(drawing).fold(drawing) { frame =>
      val (alt, title, width, height) = said(frame)
      val extent                      = frame.child(wp("extent"))
      val cx                          = extent.flatMap(emu(_, "cx"))
      val cy                          = extent.flatMap(emu(_, "cy"))
      // The size: a pixel value the drawing does not say is written in EMU; one side that is not
      // given follows the other at the drawing's own ratio.
      val newCx = image.width.filter(px => !width.contains(px)).map(_.value * emuPerPixel)
      val newCy = image.height.filter(px => !height.contains(px)).map(_.value * emuPerPixel)
      val (sizeX, sizeY) = (newCx, newCy) match
        case (None, None)    => (None, None)
        case (Some(x), None) =>
          (Some(x), if image.height.isEmpty then cx.zip(cy).map((w, h) => x * h / w) else None)
        case (None, Some(y)) =>
          (if image.width.isEmpty then cx.zip(cy).map((w, h) => y * w / h) else None, Some(y))
        case (Some(x), Some(y)) => (Some(x), Some(y))
      def sized(element: XElem): XElem =
        val withX = sizeX.fold(element)(x => set(element, plain("cx"), x.toString))
        sizeY.fold(withX)(y => set(withX, plain("cy"), y.toString))
      def described(element: XElem): XElem =
        val withAlt =
          if image.alt == alt then element
          else if image.alt.isEmpty then element.withoutAttribute(plain("descr"))
          else set(element, plain("descr"), image.alt)
        if image.title == title then withAlt
        else
          image.title.fold(withAlt.withoutAttribute(plain("title")))(value =>
            set(withAlt, plain("title"), value)
          )
      val before                      = blipOf(frame).flatMap(_.attr(Wml.r("embed")))
      def blip(element: XElem): XElem =
        if before.contains(embed) then element
        else
          // Another picture: the extensions of the blip that name parts of the old one go.
          val kept = element.children.flatMap {
            case list: XElem if list.name == a("extLst") =>
              val exts = list.elements.filterNot(ext =>
                ext.descendants.exists(_.attributes.exists(_.name.namespace == Wml.R))
              )
              Option.when(exts.nonEmpty)(list.copy(children = exts))
            case other => Some(other)
          }
          set(element.copy(children = kept), Wml.r("embed"), embed)
      val newFrame = within(
        within(within(frame, wp("extent"))(sized), wp("docPr"))(described),
        a("graphic")
      )(graphic =>
        within(graphic, a("graphicData"))(data =>
          within(data, pic("pic")) { picture =>
            val filled = within(picture, pic("blipFill"))(fill => within(fill, a("blip"))(blip))
            within(filled, pic("spPr"))(sp =>
              within(sp, a("xfrm"))(x => within(x, a("ext"))(sized))
            )
          }
        )
      )
      val looked = drawn(
        newFrame,
        image,
        (turnOf(frame), cropOf(frame)),
        resized = sizeX.isDefined || sizeY.isDefined,
        sizeX.orElse(cx),
        sizeY.orElse(cy)
      )
      drawing.copy(children = drawing.children.map {
        case element: XElem if element eq frame => looked
        case other                              => other
      })
    }

  // The picture of a frame, changed by `change`.
  private def inPicture(frame: XElem)(change: XElem => XElem): XElem =
    within(frame, a("graphic"))(graphic =>
      within(graphic, a("graphicData"))(data => within(data, pic("pic"))(change))
    )

  /** `frame` with the picture's turn and crop written where they differ from what the file said
    * (WL11), and where the turn changed, or the size of a turned picture, the room the turned
    * picture takes beside its extent: `wp:effectExtent`, never less than none, as Word keeps a
    * turned picture's line clear of it.
    */
  private def drawn(
      frame: XElem,
      image: ImageNode,
      said: (Option[PictureRotation], Option[PictureCrop]),
      resized: Boolean,
      width: Option[Long],
      height: Option[Long]
  ): XElem =
    val (turn, cut) = said
    val wantedTurn  = image.format.get(PictureRotation)
    val wantedCut   = image.format.get(PictureCrop)
    val turned      =
      if wantedTurn == turn then frame
      else
        inPicture(frame)(picture =>
          within(picture, pic("spPr"))(rotated(_, wantedTurn, width, height))
        )
    val cropped =
      if wantedCut == cut then turned
      else inPicture(turned)(picture => within(picture, pic("blipFill"))(clipped(_, wantedCut)))
    if wantedTurn != turn || (resized && wantedTurn.isDefined) then
      extended(cropped, wantedTurn, width, height)
    else cropped

  private def rotated(
      shape: XElem,
      turn: Option[PictureRotation],
      width: Option[Long],
      height: Option[Long]
  ): XElem =
    shape.child(a("xfrm")) match
      case Some(_) =>
        within(shape, a("xfrm"))(xfrm =>
          turn.fold(xfrm.withoutAttribute(plain("rot")))(found =>
            set(xfrm, plain("rot"), found.angle.toString)
          )
        )
      case None =>
        turn.fold(shape) { found =>
          val xfrm = XElem.of(a("xfrm"), plain("rot") -> found.angle.toString)(
            XElem.of(a("off"), plain("x") -> "0", plain("y") -> "0")(),
            XElem.of(
              a("ext"),
              plain("cx") -> width.getOrElse(0L).toString,
              plain("cy") -> height.getOrElse(0L).toString
            )()
          )
          shape.copy(children = xfrm +: shape.children)
        }

  // The fill without its crop, and with the new one after the blip, before its tile or stretch.
  private def clipped(fill: XElem, crop: Option[PictureCrop]): XElem =
    val without = fill.copy(children = fill.children.filter {
      case element: XElem => element.name != a("srcRect")
      case _              => true
    })
    crop.fold(without) { found =>
      val sides = Vector(
        "l" -> found.left,
        "t" -> found.top,
        "r" -> found.right,
        "b" -> found.bottom
      ).collect { case (name, side) if side != 0 => plain(name) -> side.toString }
      val rect = XElem.of(a("srcRect"), sides*)()
      val blip = without.children.indexWhere {
        case element: XElem => element.name == a("blip")
        case _              => false
      }
      without.copy(children = without.children.patch(blip + 1, Vector(rect), 0))
    }

  // The frame with the room its turned picture takes beside its extent, after the extent.
  private def extended(
      frame: XElem,
      turn: Option[PictureRotation],
      width: Option[Long],
      height: Option[Long]
  ): XElem =
    val (across, down) = (turn, width, height) match
      case (Some(found), Some(w), Some(h)) =>
        val (turnedWidth, turnedHeight) = Pictures.turned(w.toDouble, h.toDouble, found.degrees)
        (
          math.max(0L, math.round((turnedWidth - w) / 2)),
          math.max(0L, math.round((turnedHeight - h) / 2))
        )
      case _ => (0L, 0L)
    val room = XElem.of(
      wp("effectExtent"),
      plain("l") -> across.toString,
      plain("t") -> down.toString,
      plain("r") -> across.toString,
      plain("b") -> down.toString
    )()
    if frame.child(wp("effectExtent")).isDefined then within(frame, wp("effectExtent"))(_ => room)
    else
      val extent = frame.children.indexWhere {
        case element: XElem => element.name == wp("extent")
        case _              => false
      }
      frame.copy(children = frame.children.patch(extent + 1, Vector(room), 0))

  // -------------------------------------------------------------------------------------------
  // Floating pictures (WL9, D-WL223)
  // -------------------------------------------------------------------------------------------

  private def length(value: Option[String]): Length =
    value
      .flatMap(_.trim.toLongOption)
      .filter(v => v.abs <= Int.MaxValue)
      .fold(Length.zero)(v => Length.emu(v.toInt))

  private def distance(frame: XElem, local: String): Length =
    val read = length(frame.attr(plain(local)))
    if read.toEmu < 0 then Length.zero else read

  // One axis of `wp:positionH` or `wp:positionV`: an alignment wins over an offset.
  private def axis(position: Option[XElem], across: Boolean): FloatAxis =
    val from = position.flatMap(_.attr(plain("relativeFrom"))).getOrElse("") match
      case "page"                 => FloatFrom.Page
      case "margin"               => FloatFrom.Margin
      case "column" if across     => FloatFrom.Column
      case "character" if across  => FloatFrom.Character
      case "paragraph" if !across => FloatFrom.Paragraph
      case "line" if !across      => FloatFrom.Line
      case _ if across            => if position.isEmpty then FloatFrom.Column else FloatFrom.Page
      case _ => if position.isEmpty then FloatFrom.Paragraph else FloatFrom.Page
    val align = position.flatMap(_.child(wp("align"))).map(_.text.trim).collect {
      case "left" | "top" | "inside"      => FloatAlign.Start
      case "center"                       => FloatAlign.Center
      case "right" | "bottom" | "outside" => FloatAlign.End
    }
    val offset = position
      .flatMap(_.child(wp("posOffset")))
      .fold(Length.zero)(found => length(Some(found.text)))
    FloatAxis(from, offset, align)

  /** Where a floating picture of the file stands and how the text goes around it; none for a
    * picture in the line. Word's frames Ember has no case for are read as the nearest one: the
    * margin areas and the inside and outside margins as the page; a simple position from the page's
    * corner as offsets from the page. The export writes the file's elements back while the value
    * stays the same (D-WL223).
    */
  def floating(drawing: XElem): Option[Floating] =
    frame(drawing).filter(_.name == wp("anchor")).map { anchor =>
      val simple = anchor.attr(plain("simplePos")).exists(value => Values.onOff(Some(value)))
      val (horizontal, vertical) =
        if simple then
          val at = anchor.child(wp("simplePos"))
          (
            FloatAxis(FloatFrom.Page, length(at.flatMap(_.attr(plain("x"))))),
            FloatAxis(FloatFrom.Page, length(at.flatMap(_.attr(plain("y")))))
          )
        else
          (
            axis(anchor.child(wp("positionH")), across = true),
            axis(anchor.child(wp("positionV")), across = false)
          )
      val behind = anchor.attr(plain("behindDoc")).exists(value => Values.onOff(Some(value)))
      val wrap   = anchor.elements.map(_.name).collectFirst {
        case XName(Wml.WP, "wrapTopAndBottom") => FloatWrap.TopAndBottom
        case XName(Wml.WP, "wrapSquare")       => FloatWrap.Square
        case XName(Wml.WP, "wrapTight")        => FloatWrap.Tight
        case XName(Wml.WP, "wrapThrough")      => FloatWrap.Through
      }
      Floating(
        horizontal,
        vertical,
        wrap.getOrElse(if behind then FloatWrap.Behind else FloatWrap.InFront),
        FloatDistances(
          distance(anchor, "distT"),
          distance(anchor, "distB"),
          distance(anchor, "distL"),
          distance(anchor, "distR")
        )
      )
    }

  private def position(name: String, value: FloatAxis): XElem =
    val from = value.from match
      case FloatFrom.Page      => "page"
      case FloatFrom.Margin    => "margin"
      case FloatFrom.Column    => "column"
      case FloatFrom.Paragraph => "paragraph"
      case FloatFrom.Character => "character"
      case FloatFrom.Line      => "line"
    val across = name == "positionH"
    val inner  = value.align match
      case Some(align) =>
        val word = align match
          case FloatAlign.Start  => if across then "left" else "top"
          case FloatAlign.Center => "center"
          case FloatAlign.End    => if across then "right" else "bottom"
        XElem.of(wp("align"))(XText(word))
      case None => XElem.of(wp("posOffset"))(XText(value.offset.toEmu.toString))
    XElem.of(wp(name), plain("relativeFrom") -> from)(inner)

  private def wrapElement(wrap: FloatWrap): XElem =
    // A tight or a through wrap needs an outline: the picture's box, in Word's 21600 units.
    def polygon = XElem.of(wp("wrapPolygon"), plain("edited") -> "0")(
      XElem.of(wp("start"), plain("x") -> "0", plain("y") -> "0")(),
      XElem.of(wp("lineTo"), plain("x") -> "0", plain("y") -> "21600")(),
      XElem.of(wp("lineTo"), plain("x") -> "21600", plain("y") -> "21600")(),
      XElem.of(wp("lineTo"), plain("x") -> "21600", plain("y") -> "0")(),
      XElem.of(wp("lineTo"), plain("x") -> "0", plain("y") -> "0")()
    )
    wrap match
      case FloatWrap.TopAndBottom => XElem.of(wp("wrapTopAndBottom"))()
      case FloatWrap.Square       => XElem.of(wp("wrapSquare"), plain("wrapText") -> "bothSides")()
      case FloatWrap.Tight   => XElem.of(wp("wrapTight"), plain("wrapText") -> "bothSides")(polygon)
      case FloatWrap.Through =>
        XElem.of(wp("wrapThrough"), plain("wrapText") -> "bothSides")(polygon)
      case FloatWrap.InFront | FloatWrap.Behind => XElem.of(wp("wrapNone"))()

  private val wraps = Set("wrapNone", "wrapSquare", "wrapTight", "wrapThrough", "wrapTopAndBottom")

  private def distances(element: XElem, value: FloatDistances): XElem =
    Vector(
      "distT" -> value.top,
      "distB" -> value.bottom,
      "distL" -> value.start,
      "distR" -> value.end
    ).foldLeft(element)((at, entry) => set(at, plain(entry._1), entry._2.toEmu.toString))

  /** A drawing placed as `wanted` says: in the line for none, floating for one. A drawing that says
    * the same already stays as the file wrote it; one that floats otherwise gets the place, the
    * wrap and the distances written in, its other elements kept; one that changes between the line
    * and floating gets the other frame, with its size, its effect extent, its description and its
    * graphic (D-WL223).
    */
  def placed(drawing: XElem, wanted: Option[Floating]): XElem =
    frame(drawing).fold(drawing) { frame =>
      val anchored = frame.name == wp("anchor")
      if floating(drawing) == wanted && (wanted.isDefined || !anchored) then drawing
      else
        val newFrame = wanted match
          case None =>
            val kept = Vector("extent", "effectExtent", "docPr", "cNvGraphicFramePr", "graphic")
              .flatMap(local => frame.child(wp(local)).orElse(frame.child(a(local))))
            XElem(
              wp("inline"),
              Vector("distT", "distB", "distL", "distR").map(local => XAttr(plain(local), "0")),
              kept,
              frame.declared
            )
          case Some(value) if anchored =>
            val wrapKind =
              frame.elements.find(e => e.name.namespace == Wml.WP && wraps(e.name.local))
            val sameWrap = floating(drawing).map(_.wrap).contains(value.wrap)
            val children = frame.children.map {
              case e: XElem if e.name == wp("positionH") => position("positionH", value.horizontal)
              case e: XElem if e.name == wp("positionV") => position("positionV", value.vertical)
              case e: XElem if wrapKind.exists(_ eq e) && !sameWrap => wrapElement(value.wrap)
              case other                                            => other
            }
            val withPositions =
              if frame.child(wp("positionH")).isDefined then children
              else
                // A simple position: the two axes go after it.
                children.flatMap {
                  case e: XElem if e.name == wp("simplePos") =>
                    Vector(
                      e,
                      position("positionH", value.horizontal),
                      position("positionV", value.vertical)
                    )
                  case other => Vector(other)
                }
            val behind = set(
              set(distances(frame, value.distances), plain("simplePos"), "0"),
              plain("behindDoc"),
              if value.wrap == FloatWrap.Behind then "1" else "0"
            )
            behind.copy(children = withPositions)
          case Some(value) =>
            val attributes = distances(XElem(wp("anchor")), value.distances).attributes ++ Vector(
              XAttr(plain("simplePos"), "0"),
              XAttr(plain("relativeHeight"), "251658240"),
              XAttr(plain("behindDoc"), if value.wrap == FloatWrap.Behind then "1" else "0"),
              XAttr(plain("locked"), "0"),
              XAttr(plain("layoutInCell"), "1"),
              XAttr(plain("allowOverlap"), "1")
            )
            val own   = Vector("extent", "effectExtent").flatMap(local => frame.child(wp(local)))
            val after =
              Vector("docPr", "cNvGraphicFramePr").flatMap(local => frame.child(wp(local))) ++
                frame.child(a("graphic")).toVector
            XElem(
              wp("anchor"),
              attributes,
              Vector(
                XElem.of(wp("simplePos"), plain("x") -> "0", plain("y") -> "0")(),
                position("positionH", value.horizontal),
                position("positionV", value.vertical)
              ) ++ own ++ Vector(wrapElement(value.wrap)) ++ after,
              frame.declared
            )
        drawing.copy(children = drawing.children.map {
          case element: XElem if element eq frame => newFrame
          case other                              => other
        })
    }

  // -------------------------------------------------------------------------------------------
  // The bytes of a picture
  // -------------------------------------------------------------------------------------------

  /** The content type of a picture's bytes by their signature, among the types Ember shows. */
  def sniff(bytes: Array[Byte]): Option[String] =
    def at(index: Int): Int = if index < bytes.length then bytes(index) & 0xff else -1
    if at(0) == 0x89 && at(1) == 'P' && at(2) == 'N' && at(3) == 'G' then Some("image/png")
    else if at(0) == 0xff && at(1) == 0xd8 && at(2) == 0xff then Some("image/jpeg")
    else if at(0) == 'G' && at(1) == 'I' && at(2) == 'F' && at(3) == '8' then Some("image/gif")
    else if at(0) == 'B' && at(1) == 'M' && bytes.length > 26 then Some("image/bmp")
    else None

  /** The size in pixels a picture's bytes say, for a picture Ember made without one. */
  def intrinsic(bytes: Array[Byte]): Option[(Int, Int)] =
    def at(index: Int): Int      = if index < bytes.length then bytes(index) & 0xff else 0
    def be16(index: Int)         = (at(index) << 8) | at(index + 1)
    def le16(index: Int)         = at(index) | (at(index + 1) << 8)
    def be32(index: Int)         = (be16(index) << 16) | be16(index + 2)
    def le32(index: Int)         = le16(index) | (le16(index + 2) << 16)
    val size: Option[(Int, Int)] = sniff(bytes) match
      case Some("image/png")  => Some((be32(16), be32(20)))
      case Some("image/gif")  => Some((le16(6), le16(8)))
      case Some("image/bmp")  => Some((le32(18), math.abs(le32(22))))
      case Some("image/jpeg") =>
        // The first start of a frame: SOF0 to SOF15 but for DHT, JPG and DAC.
        var index                     = 2
        var found: Option[(Int, Int)] = None
        while found.isEmpty && index + 9 < bytes.length do
          if at(index) != 0xff then index = bytes.length
          else
            val marker = at(index + 1)
            if marker == 0xff then index += 1
            else if marker >= 0xc0 && marker <= 0xcf && marker != 0xc4 && marker != 0xc8 &&
              marker != 0xcc
            then found = Some((be16(index + 7), be16(index + 5)))
            else if marker == 0xd8 || (marker >= 0xd0 && marker <= 0xd7) then index += 2
            else index += 2 + be16(index + 2)
        found
      case _ => None
    size.filter((w, h) => w > 0 && h > 0 && w <= PositivePixels.max && h <= PositivePixels.max)

/** A new part the export writes for a picture whose source has none in the file (D-WL155). */
private[docx] final case class NewPicturePart(name: String, contentType: String, bytes: Array[Byte])

/** The pictures of an export (D-WL155): which part each source is, under which relationship of the
  * main part, and the parts the file does not have yet.
  *
  * @param parts
  *   the preserved parts of the document
  * @param existing
  *   the relationships of the main part as the file had them
  * @param loaded
  *   the bytes of the sources no preserved part holds, as the media store gave them
  */
private[docx] final class PictureWriter(
    mainName: String,
    parts: Vector[PreservedPartNode],
    existing: Vector[DocxRelationship],
    loaded: Map[MediaReference, Array[Byte]],
    links: LinkIds,
    losses: DocxLoss.Report,
    limits: DocxLimits,
    taken: Option[scala.collection.mutable.HashSet[String]] = None,
    floats: Boolean = false
):

  private val main = PartName.unsafe(mainName)

  private val sourceOf: Map[String, MediaReference] = parts.collect {
    case PreservedPartNode(_, name, _, DocxPartContent.Media(reference), _, _, _) =>
      name -> reference
  }.toMap

  /** The part of each source, the first where two parts hold the same. */
  private val partOf: Map[MediaReference, String] =
    parts
      .collect { case PreservedPartNode(_, name, _, DocxPartContent.Media(reference), _, _, _) =>
        reference -> name
      }
      .reverse
      .toMap

  /** The part each picture relationship of the main part names. */
  private val targetOf: Map[String, String] = existing.flatMap { relationship =>
    Option
      .when(!relationship.external && relationship.kind == Wml.ImageRel)(relationship)
      .flatMap(found => PartName.resolve(Some(main), found.target).toOption)
      .map(part => relationship.id -> part.value)
  }.toMap

  private val idOf = scala.collection.mutable.Map.from(targetOf.toVector.reverse.map(_.swap))

  // The part names in use, shared by the writers of every part of one export (DX3).
  private val names = taken.getOrElse(scala.collection.mutable.HashSet.from(parts.map(_.name)))
  private val added = scala.collection.mutable.LinkedHashMap.empty[MediaReference, NewPicturePart]

  /** The parts this writer added. */
  def newParts: Vector[NewPicturePart] = added.values.toVector

  private def relate(name: String): String =
    idOf.getOrElseUpdate(
      name,
      links.internal(Wml.ImageRel, PartName.relative(Some(main), PartName.unsafe(name)))
    )

  /** The id of the relationship to the part of `source`: the drawing's own while it still names
    * that part, another to the same part, or one to a new part with the store's bytes.
    */
  private def embed(source: MediaReference, own: Option[String]): Option[String] =
    own
      .filter(id => targetOf.get(id).flatMap(sourceOf.get).contains(source))
      .orElse(partOf.get(source).map(relate))
      .orElse {
        added.get(source).map(part => relate(part.name)).orElse {
          for
            bytes       <- loaded.get(source)
            contentType <- Drawings.sniff(bytes)
          yield
            val extension = Drawings.shown(contentType)
            val name      = Iterator
              .from(1)
              .map(n => s"/word/media/ember-image$n.$extension")
              .find(candidate => !names.contains(candidate))
              .get
            names += name
            added(source) = NewPicturePart(name, contentType, bytes)
            relate(name)
        }
      }

  /** The `w:drawing` of a picture, or none when the file cannot have its bytes. `place` says
    * whether the picture's place is written as it floats or stands in the line: in the body, where
    * the import reads it so, and wherever the picture floats; a picture in the line of a header, a
    * note or a comment keeps the frame its file had, as the import keeps it there (F-WL9-2).
    */
  def drawing(image: ImageNode, place: Boolean = true): Option[XElem] =
    val carrier = image.format
      .get(DocxDrawing.propertyId)
      .collect { case drawing: DocxDrawing => drawing.xml }
      .flatMap(xml => XmlTree.parse(xml, limits).toOption)
      .filter(drawing => Drawings.frame(drawing).isDefined)
    embed(image.source, carrier.flatMap(Drawings.embedOf)) match
      case None =>
        losses.add(DocxLossKind.DroppedContent, "a picture without bytes of PNG, JPEG, GIF or BMP")
        None
      case Some(id) =>
        // Floating or in the line as the picture says, where the schema has pages (D-WL223).
        def placed(drawing: XElem): XElem =
          if floats && place then Drawings.placed(drawing, image.format.get(Floating)) else drawing
        carrier match
          case Some(drawing) => Some(placed(Drawings.updated(drawing, image, id)))
          case None          =>
            // The size the bytes say, for a side the picture does not give.
            val own             = loaded.get(image.source).flatMap(Drawings.intrinsic)
            val (width, height) = (image.width.map(_.value), image.height.map(_.value)) match
              case (Some(w), Some(h)) => (w, h)
              case (Some(w), None) => own.fold((w, w))((ow, oh) => (w, (w.toLong * oh / ow).toInt))
              case (None, Some(h)) => own.fold((h, h))((ow, oh) => ((h.toLong * ow / oh).toInt, h))
              case (None, None)    => own.getOrElse((96, 96))
            val drawing = Drawings.fresh(
              id,
              width.max(1) * Drawings.emuPerPixel,
              height.max(1) * Drawings.emuPerPixel
            )
            // Alternative text and title as for a picture of the file.
            Some(
              placed(Drawings.updated(drawing, image.copy(width = None, height = None), id))
            )
