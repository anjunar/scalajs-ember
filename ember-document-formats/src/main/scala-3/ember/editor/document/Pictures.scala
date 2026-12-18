package ember.editor.document

import ember.editor.core.*
import ember.editor.format.FormatPropertyType
import ember.editor.html.*
import ember.editor.image.ImageNode
import ember.editor.json.*

// Pictures turned and cropped (docs/WORD-LEVEL-PLAN.md, 5.14; WL11). Both are properties of the
// picture's format, as its place is (`Floating`): `ImageNode` keeps its fields (5.6). The size a
// picture has in its line stays its width and height in pixels; these say how the picture is drawn
// in that box. Every view of the Word profile draws them, in the flow and on the pages, and DOCX,
// ODT and HTML write them.

/** A picture turned clockwise about its centre, in sixty-thousandths of a degree as DrawingML's
  * `rot` (WL11): more than nothing and less than a whole turn. Its box in the line keeps the size
  * the picture has unturned.
  */
final case class PictureRotation(angle: Int) extends FormatProperty:
  if angle <= 0 || angle >= PictureRotation.Turn then
    throw EditorContractViolation(s"A rotation is more than none and less than a turn: $angle")

  def propertyId: PropertyId = PictureRotation.propertyId

  /** The turn in degrees, clockwise. */
  def degrees: Double = angle.toDouble / PictureRotation.PerDegree

object PictureRotation
    extends FormatPropertyType[PictureRotation]("ember.document.picture-rotation/1"):

  override def validate(
      property: PictureRotation,
      node: FormattedNode,
      document: DocumentRead
  ): Vector[Violation] = PictureExtension.onPicture(node, "turned")

  /** Sixty-thousandths of a degree in one degree. */
  val PerDegree: Int = 60000

  /** A whole turn, in sixty-thousandths of a degree. */
  val Turn: Int = 360 * PerDegree

  /** The rotation of `angle` sixty-thousandths of a degree brought into one turn; none for a whole
    * number of turns.
    */
  def normalized(angle: Long): Option[PictureRotation] =
    val within = ((angle % Turn) + Turn) % Turn
    Option.when(within != 0)(PictureRotation(within.toInt))

  /** The rotation of `degrees`, clockwise, to the nearest sixty-thousandth; none for none. */
  def ofDegrees(degrees: Double): Option[PictureRotation] =
    if degrees.isNaN || degrees.isInfinite then None
    else normalized(math.round(degrees * PerDegree))

/** What is cut off a picture at each side, in thousandths of a percent of its own size as
  * DrawingML's `a:srcRect` says it: 100,000 is the whole side (WL11). A negative share leaves space
  * beside the picture instead. What shows is the rest, stretched over the picture's box: at least a
  * thousandth of a percent of each side.
  */
final case class PictureCrop(left: Int, top: Int, right: Int, bottom: Int) extends FormatProperty:
  Vector(left, top, right, bottom).foreach(side =>
    if side <= -PictureCrop.Whole || side >= PictureCrop.Whole then
      throw EditorContractViolation(s"A crop cuts less than the whole side: $side")
  )
  if left.toLong + right >= PictureCrop.Whole || top.toLong + bottom >= PictureCrop.Whole then
    throw EditorContractViolation(
      s"A crop leaves something of the picture: $left, $top, $right, $bottom"
    )
  if left == 0 && top == 0 && right == 0 && bottom == 0 then
    throw EditorContractViolation("A crop cuts something: leave it out instead.")

  def propertyId: PropertyId = PictureCrop.propertyId

  /** The share of the picture's width that shows. */
  def shownAcross: Double = 1.0 - (left.toDouble + right) / PictureCrop.Whole

  /** The share of the picture's height that shows. */
  def shownDown: Double = 1.0 - (top.toDouble + bottom) / PictureCrop.Whole

object PictureCrop extends FormatPropertyType[PictureCrop]("ember.document.picture-crop/1"):

  override def validate(
      property: PictureCrop,
      node: FormattedNode,
      document: DocumentRead
  ): Vector[Violation] = PictureExtension.onPicture(node, "cropped")

  /** A whole side, in thousandths of a percent. */
  val Whole: Int = 100000

  /** The crop of these shares, each a fraction of its side; none where nothing is cut or what is
    * left is less than the least a picture shows.
    */
  def ofShares(left: Double, top: Double, right: Double, bottom: Double): Option[PictureCrop] =
    def whole(share: Double) =
      if share.isNaN || share.isInfinite || math.abs(share) >= 1 then Whole
      else math.round(share * Whole).toInt
    of(whole(left), whole(top), whole(right), whole(bottom))

  /** The crop of these sides, in thousandths of a percent; none where nothing is cut or what is
    * left is less than the least a picture shows.
    */
  def of(left: Int, top: Int, right: Int, bottom: Int): Option[PictureCrop] =
    val inside = Vector(left, top, right, bottom).forall(side => side > -Whole && side < Whole)
    if !inside || left.toLong + right >= Whole || top.toLong + bottom >= Whole then None
    else if left == 0 && top == 0 && right == 0 && bottom == 0 then None
    else Some(PictureCrop(left, top, right, bottom))

/** How the views draw a picture (WL11): turned and cropped in its box. */
object Pictures:

  /** A picture's turn in degrees, clockwise; 0 for none. */
  def degrees(image: ImageNode): Double = image.format.get(PictureRotation).fold(0.0)(_.degrees)

  /** What is cut off a picture, if anything. */
  def crop(image: ImageNode): Option[PictureCrop] = image.format.get(PictureCrop)

  /** The width and height of the box that holds a box of `width` by `height` turned by `degrees`.
    */
  def turned(width: Double, height: Double, degrees: Double): (Double, Double) =
    val radians = math.toRadians(degrees)
    val cos     = math.abs(math.cos(radians))
    val sin     = math.abs(math.sin(radians))
    (width * cos + height * sin, width * sin + height * cos)

  // A picture that floats is placed by the page view, which keeps no margins beside it.
  private val FloatingId = PropertyId("ember.section.floating/1")

  /** How a picture is drawn in the browser and in HTML: the whole picture behind what shows, turned
    * about the box's centre, cut to the box; and, for a picture turned in its line whose size is
    * known, margins as wide as the turned picture reaches beyond its box, so that the lines keep
    * clear of it; none where it reaches less far. Nothing for a picture neither turned nor cropped.
    */
  def presentation(image: ImageNode): Vector[CssDeclaration] =
    val turn = degrees(image)
    val cut  = crop(image)
    if turn == 0 && cut.isEmpty then Vector.empty
    else
      val (across, down) = cut.fold((1.0, 1.0))(found => (found.shownAcross, found.shownDown))
      val (left, top)    = cut.fold((0.0, 0.0))(found =>
        (found.left.toDouble / PictureCrop.Whole, found.top.toDouble / PictureCrop.Whole)
      )
      val drawn = Css.picture(turn, -left / across * 100, -top / down * 100, 1 / across, 1 / down)
      val clip  = cut.flatMap(found =>
        Css.clipInset(
          found.top.toDouble / PictureCrop.Whole * 100,
          found.right.toDouble / PictureCrop.Whole * 100,
          found.bottom.toDouble / PictureCrop.Whole * 100,
          found.left.toDouble / PictureCrop.Whole * 100
        )
      )
      val room =
        (image.width, image.height) match
          case (Some(width), Some(height)) if turn != 0 && image.format.get(FloatingId).isEmpty =>
            val (w, h) = turned(width.value.toDouble, height.value.toDouble, turn)
            // No margin narrower than none: the line keeps the box at least, as Word keeps it.
            val sideway = (w - width.value) / 2
            val upward  = (h - height.value) / 2
            Vector(
              CssProperty.MarginTop    -> upward,
              CssProperty.MarginBottom -> upward,
              CssProperty.MarginLeft   -> sideway,
              CssProperty.MarginRight  -> sideway
            ).collect { case (side, room) if room > 0.005 => Css.marginPixels(side, room) }
          case _ => Vector.empty
      drawn ++ clip.toVector ++ room

  /** The pictures' look on their shapes, in the editor's views and in HTML alike. */
  val refinement: HtmlRefinement = new HtmlRefinement:
    def refine(
        node: EditorNode,
        document: DocumentRead,
        profile: RenderProfile,
        shape: HtmlShape
    ): HtmlShape =
      (node, shape) match
        case (image: ImageNode, element: HtmlShape.Element) =>
          val look = presentation(image)
          if look.isEmpty then shape
          else
            element.copy(presentation =
              element.presentation.filterNot(own => look.exists(_.property eq own.property)) ++
                look
            )
        case _ => shape

/** The picture properties of the Word profile as an extension (WL11): their descriptors, which keep
  * a turn and a crop on pictures.
  */
final class PictureExtension extends Extension:

  val id: ExtensionId = PictureExtension.id

  override def contribute: ExtensionContributions =
    ExtensionContributions(properties = Vector(PictureRotation, PictureCrop))

object PictureExtension:
  val id: ExtensionId = ExtensionId("ember.document.picture")

  /** A turn or a crop on a node that is no picture. */
  private[document] def onPicture(node: FormattedNode, what: String): Vector[Violation] =
    if node.isInstanceOf[ImageNode] then Vector.empty
    else
      Vector(
        Violation.NodeRejected(
          node.id,
          s"Only a picture is $what.",
          DiagnosticPath.node(node.id.value).field("format")
        )
      )

/** The JSON of the picture properties (WL11): a turn as its angle in sixty-thousandths of a degree,
  * a crop as its four sides in thousandths of a percent, a side of nothing left out.
  */
object PictureJsonCodecs:

  private def guarded[A](at: DiagnosticPath)(make: => A): Either[DecodeError, A] =
    try Right(make)
    catch
      case refused: EditorContractViolation =>
        Left(DecodeError.InvalidValue(refused.getMessage, at))

  private def optionalInt(payload: JsonValue.Obj, name: String, at: DiagnosticPath) =
    payload.get(name) match
      case None | Some(JsonValue.Null) => Right(0)
      case Some(value)                 => value.asInt(at.field(name))

  val rotation: PropertyJsonCodec[PictureRotation] = new PropertyJsonCodec[PictureRotation]:
    val propertyId: PropertyId                                      = PictureRotation.propertyId
    def project(candidate: FormatProperty): Option[PictureRotation] =
      PictureRotation.project(candidate)
    def encode(value: PictureRotation): Vector[(String, JsonValue)] =
      Vector("angle" -> JsonValue.num(value.angle))
    def decode(payload: JsonValue.Obj, at: DiagnosticPath): Either[DecodeError, PictureRotation] =
      payload.int("angle", at).flatMap(angle => guarded(at)(PictureRotation(angle)))

  val crop: PropertyJsonCodec[PictureCrop] = new PropertyJsonCodec[PictureCrop]:
    val propertyId: PropertyId                                  = PictureCrop.propertyId
    def project(candidate: FormatProperty): Option[PictureCrop] = PictureCrop.project(candidate)
    def encode(value: PictureCrop): Vector[(String, JsonValue)] =
      Vector(
        "left"   -> value.left,
        "top"    -> value.top,
        "right"  -> value.right,
        "bottom" -> value.bottom
      )
        .collect { case (name, side) if side != 0 => name -> JsonValue.num(side) }
    def decode(payload: JsonValue.Obj, at: DiagnosticPath): Either[DecodeError, PictureCrop] =
      for
        left   <- optionalInt(payload, "left", at)
        top    <- optionalInt(payload, "top", at)
        right  <- optionalInt(payload, "right", at)
        bottom <- optionalInt(payload, "bottom", at)
        crop   <- guarded(at)(PictureCrop(left, top, right, bottom))
      yield crop

  /** The picture properties. */
  val properties: PropertySupport = PropertySupport.of(rotation, crop)
