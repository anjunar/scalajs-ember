package ember.editor.document

import ember.editor.core.*
import ember.editor.html.*
import ember.editor.image.*
import ember.editor.json.*
import ember.editor.link.LinkNode
import ember.editor.richtext.{HeadingNode, ParagraphNode}

/** What a foreign object carries: content of another format that Ember keeps and does not read
  * (docs/WORD-LEVEL-PLAN.md, 5.6 and 5.10).
  *
  * @param format
  *   whose content it is, so that only the module that wrote it writes it back: `docx`
  * @param content
  *   the content as the format writes it, as text: for DOCX a fragment of WordprocessingML with the
  *   namespaces it needs. Inert: nothing in Ember parses, shows or runs it.
  */
final case class ForeignPayload(format: String, content: String):
  if format.isEmpty || format.exists(c => c.isWhitespace || c.isControl) then
    throw EditorContractViolation(s"Not a format name: `$format`")

/** How a foreign object shows in the views. */
enum ForeignDisplay:

  /** Not at all: a mark in the text with no look of its own, as a bookmark or a field's code. It is
    * still one position wide; the caret passes it.
    */
  case Hidden

  /** A frame with a short name of what is there: an equation, a chart, a table to come. */
  case Box(label: String)

  /** The picture the file shows in its place, at its size, with the name as alternative text. */
  case Picture(
      source: MediaReference,
      label: String,
      width: Option[PositivePixels] = None,
      height: Option[PositivePixels] = None
  )

  /** The name of what is there, for a frame, a tooltip or a loss report. Empty for a hidden one. */
  def name: String = this match
    case Hidden                  => ""
    case Box(label)              => label
    case Picture(_, label, _, _) => label

/** Content of an imported file that Ember neither maps nor drops (docs/WORD-LEVEL-PLAN.md, 5.6 and
  * D-WL130): an equation, a chart, a drawing, a field's code, a bookmark. An atom: the content
  * around it treats it as one unit, deleting it deletes what it carries, and the export that made
  * it writes the payload back where the atom stands.
  *
  * Two node types, one for a block and one for an inline atom, so that each has the place and the
  * view of its kind.
  */
sealed trait ForeignObjectNode extends AtomNode:
  def payload: ForeignPayload
  def display: ForeignDisplay

/** A foreign object that stands as a block: between paragraphs, where a table or a text box the
  * import does not map stood.
  */
final case class ForeignBlockNode(
    id: NodeId,
    payload: ForeignPayload,
    display: ForeignDisplay,
    format: FormatSet = FormatSet.empty
) extends ForeignObjectNode
    with FormattedNode:

  def withFormat(format: FormatSet): ForeignBlockNode = copy(format = format)

object ForeignBlockNode extends NodeType[ForeignBlockNode]:

  val typeId: NodeTypeId = NodeTypeId("ember.document.foreign-block/1")

  def project(node: EditorNode): Option[ForeignBlockNode] = node match
    case foreign: ForeignBlockNode => Some(foreign)
    case _                         => None

  def rekey(node: ForeignBlockNode, id: NodeId): ForeignBlockNode = node.copy(id = id)

  /** A block stands among blocks, never in a line of text. */
  override def validate(node: ForeignBlockNode, document: DocumentRead): Vector[Violation] =
    document.parentOf(node.id).flatMap(document.node) match
      case Some(_: ParagraphNode | _: HeadingNode | _: LinkNode) =>
        Vector(Violation.reject(node, "A foreign block stands between blocks.", document))
      case _ => Vector.empty

/** A foreign object in a line of text: a field's code, a bookmark, a drawing in the line. */
final case class ForeignInlineNode(
    id: NodeId,
    payload: ForeignPayload,
    display: ForeignDisplay,
    marks: MarkSet = MarkSet.empty
) extends ForeignObjectNode
    with MarkedNode:

  def withMarks(marks: MarkSet): ForeignInlineNode = copy(marks = marks)

object ForeignInlineNode extends NodeType[ForeignInlineNode]:

  val typeId: NodeTypeId = NodeTypeId("ember.document.foreign-inline/1")

  def project(node: EditorNode): Option[ForeignInlineNode] = node match
    case foreign: ForeignInlineNode => Some(foreign)
    case _                          => None

  def rekey(node: ForeignInlineNode, id: NodeId): ForeignInlineNode = node.copy(id = id)

  /** An inline atom stands in a line of text, never among the root's blocks. */
  override def validate(node: ForeignInlineNode, document: DocumentRead): Vector[Violation] =
    if document.parentOf(node.id).contains(document.rootId) then
      Vector(Violation.reject(node, "A foreign inline object stands in a line of text.", document))
    else Vector.empty

/** The two foreign objects as an extension of the Word profile. */
final class ForeignObjectExtension extends Extension:

  val id: ExtensionId = ForeignObjectExtension.id

  override val dependsOn: Vector[ExtensionId] = Vector(ExtensionId("ember.rich-text"))

  override def contribute: ExtensionContributions =
    ExtensionContributions(nodeTypes = Vector(ForeignBlockNode, ForeignInlineNode))

object ForeignObjectExtension:
  val id: ExtensionId = ExtensionId("ember.document.foreign")

/** The JSON and the HTML of the foreign objects. */
object ForeignObjects:

  /** The attribute the editor profile names a frame's label with; the browser's document views draw
    * it in front of the frame.
    */
  val LabelAttribute: String = "data-ember-foreign"

  // -------------------------------------------------------------------------------------------
  // JSON
  // -------------------------------------------------------------------------------------------

  private def payloadFields(payload: ForeignPayload): Vector[(String, JsonValue)] =
    Vector("format" -> JsonValue.Str(payload.format), "content" -> JsonValue.Str(payload.content))

  private def displayField(display: ForeignDisplay): (String, JsonValue) =
    val fields = display match
      case ForeignDisplay.Hidden     => Vector("kind" -> JsonValue.Str("hidden"))
      case ForeignDisplay.Box(label) =>
        Vector("kind" -> JsonValue.Str("box"), "label" -> JsonValue.Str(label))
      case ForeignDisplay.Picture(source, label, width, height) =>
        Vector(
          "kind"  -> JsonValue.Str("picture"),
          "label" -> JsonValue.Str(label),
          "src"   -> JsonValue.Str(source.src.value)
        ) ++ source.mediaId.map(id => "mediaId" -> JsonValue.Str(id.value)).toVector ++
          width.map(pixels => "width" -> JsonValue.num(pixels.value)).toVector ++
          height.map(pixels => "height" -> JsonValue.num(pixels.value)).toVector
    "display" -> JsonValue.Obj(fields)

  private def readPayload(
      payload: JsonValue.Obj,
      at: DiagnosticPath
  ): Either[DecodeError, ForeignPayload] =
    for
      format  <- payload.string("format", at)
      content <- payload.string("content", at)
      checked <-
        if format.nonEmpty && !format.exists(c => c.isWhitespace || c.isControl) then
          Right(ForeignPayload(format, content))
        else Left(DecodeError.InvalidValue(s"Not a format name: `$format`", at.field("format")))
    yield checked

  private def readDisplay(
      payload: JsonValue.Obj,
      policy: MediaUrlPolicy,
      at: DiagnosticPath
  ): Either[DecodeError, ForeignDisplay] =
    val here = at.field("display")
    payload.objectAt("display", at).flatMap { display =>
      display.string("kind", here).flatMap {
        case "hidden"  => Right(ForeignDisplay.Hidden)
        case "box"     => display.string("label", here).map(ForeignDisplay.Box(_))
        case "picture" =>
          for
            label <- display.string("label", here)
            raw   <- display.string("src", here)
            src   <- policy
              .parse(raw, here.field("src"))
              .left
              .map(error => DecodeError.InvalidValue(error.message, here.field("src")))
            mediaId <- display.optionalString("mediaId", here).flatMap {
              case None        => Right(None)
              case Some(value) =>
                MediaId
                  .parse(value)
                  .map(Some(_))
                  .toRight(
                    DecodeError.InvalidValue(s"Not a media id: `$value`", here.field("mediaId"))
                  )
            }
            width  <- pixels(display, "width", here)
            height <- pixels(display, "height", here)
          yield ForeignDisplay.Picture(MediaReference(src, mediaId), label, width, height)
        case other =>
          Left(
            DecodeError
              .InvalidValue(s"Not a display of a foreign object: `$other`", here.field("kind"))
          )
      }
    }

  private def pixels(
      payload: JsonValue.Obj,
      name: String,
      at: DiagnosticPath
  ): Either[DecodeError, Option[PositivePixels]] =
    payload.get(name) match
      case None | Some(JsonValue.Null) => Right(None)
      case Some(_)                     =>
        payload.int(name, at).flatMap { value =>
          PositivePixels
            .parse(value)
            .map(Some(_))
            .toRight(DecodeError.InvalidValue(s"Not a size in pixels: $value", at.field(name)))
        }

  /** The codec of a foreign block, reading picture sources under `policy`. */
  def blockCodec(policy: MediaUrlPolicy): NodeJsonCodec[ForeignBlockNode] =
    new NodeJsonCodec[ForeignBlockNode]:
      val nodeType: NodeType[ForeignBlockNode] = ForeignBlockNode

      def encode(
          node: ForeignBlockNode,
          context: EncodeContext
      ): Either[EncodeError, Vector[(String, JsonValue)]] =
        FormatJson
          .format(node.format, context)
          .map(format =>
            payloadFields(node.payload) ++ Vector(displayField(node.display)) ++ format
          )

      def decode(
          id: NodeId,
          payload: JsonValue.Obj,
          context: DecodeContext
      ): Either[DecodeError, ForeignBlockNode] =
        for
          carried <- readPayload(payload, context.path)
          display <- readDisplay(payload, policy, context.path)
          format  <- FormatJson.readFormat(payload, context)
        yield ForeignBlockNode(id, carried, display, format)

  /** The codec of a foreign inline object, reading picture sources under `policy`. */
  def inlineCodec(policy: MediaUrlPolicy): NodeJsonCodec[ForeignInlineNode] =
    new NodeJsonCodec[ForeignInlineNode]:
      val nodeType: NodeType[ForeignInlineNode] = ForeignInlineNode

      def encode(
          node: ForeignInlineNode,
          context: EncodeContext
      ): Either[EncodeError, Vector[(String, JsonValue)]] =
        FormatJson
          .marks(node.marks, context)
          .map(marks => payloadFields(node.payload) ++ Vector(displayField(node.display)) ++ marks)

      def decode(
          id: NodeId,
          payload: JsonValue.Obj,
          context: DecodeContext
      ): Either[DecodeError, ForeignInlineNode] =
        for
          carried <- readPayload(payload, context.path)
          display <- readDisplay(payload, policy, context.path)
          marks   <- FormatJson.readMarks(payload, context)
        yield ForeignInlineNode(id, carried, display, marks)

  /** Both codecs. */
  def json(policy: MediaUrlPolicy): JsonSupport =
    JsonSupport.of(blockCodec(policy), inlineCodec(policy))

  // -------------------------------------------------------------------------------------------
  // HTML
  // -------------------------------------------------------------------------------------------

  // A dashed grey frame in muted text: the look of something that is there and is not Ember's.
  private val line =
    CssBorder.Line(CssBorderStyle.Dashed, Length.emu(Length.PerPixel), CssColor.rgb(0x9ca3af))

  private val frame: Vector[CssDeclaration] = Vector(
    Css.borderTop(line),
    Css.borderBottom(line),
    Css.borderStart(line),
    Css.borderEnd(line),
    Css.color(CssColor.rgb(0x6b7280)),
    Css.paddingStart(Length.points(3)),
    Css.paddingEnd(Length.points(3))
  )

  private def identity(id: NodeId, profile: RenderProfile): Vector[HtmlAttribute] = profile match
    case RenderProfile.Content => Vector.empty
    case RenderProfile.Editor  => Vector(HtmlAttribute.editor("node", id.value))

  private def shape(
      id: NodeId,
      display: ForeignDisplay,
      block: Boolean,
      profile: RenderProfile
  ): HtmlShape =
    val tag = if block then "div" else "span"
    display match
      case ForeignDisplay.Hidden     => HtmlShape.Element("span", identity(id, profile))
      case ForeignDisplay.Box(label) =>
        val named = profile match
          case RenderProfile.Content => Vector(HtmlAttribute("title", label))
          case RenderProfile.Editor  =>
            Vector(HtmlAttribute("title", label), HtmlAttribute(LabelAttribute, label))
        HtmlShape.Element(tag, identity(id, profile) ++ named, presentation = frame)
      case ForeignDisplay.Picture(source, label, width, height) =>
        HtmlShape.Element(
          "img",
          identity(id, profile) ++ Vector(
            HtmlAttribute("src", source.src.value),
            HtmlAttribute("alt", label)
          ) ++
            width.map(pixels => HtmlAttribute("width", pixels.value.toString)).toVector ++
            height.map(pixels => HtmlAttribute("height", pixels.value.toString)).toVector
        )

  val blockHtml: HtmlSemantics[ForeignBlockNode] = new HtmlSemantics[ForeignBlockNode]:
    val nodeType: NodeType[ForeignBlockNode] = ForeignBlockNode

    def shapeOf(node: ForeignBlockNode, profile: RenderProfile): HtmlShape =
      shape(node.id, node.display, block = true, profile)

  val inlineHtml: HtmlSemantics[ForeignInlineNode] = new HtmlSemantics[ForeignInlineNode]:
    val nodeType: NodeType[ForeignInlineNode] = ForeignInlineNode

    def shapeOf(node: ForeignInlineNode, profile: RenderProfile): HtmlShape =
      shape(node.id, node.display, block = false, profile)

  /** Both shapes. */
  val html: HtmlSupport = HtmlSupport.of(blockHtml, inlineHtml)
