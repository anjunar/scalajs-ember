package ember.editor.docx

import ember.editor.core.*
import ember.editor.document.ProfileAddition
import ember.editor.format.ValueMarkType
import ember.editor.image.{MediaId, MediaReference, MediaUrlPolicy}
import ember.editor.json.*

// ---------------------------------------------------------------------------------------------
// Preserved parts
// ---------------------------------------------------------------------------------------------

/** A relationship that names a part, kept with its id (F-WL4-14): preserved fragments name their
  * pictures, headers and charts by these ids, so the export writes the relationship back under the
  * same one.
  *
  * @param source
  *   the part the relationship belongs to, `None` for the package's own
  * @param kind
  *   the relationship type, in its transitional spelling
  */
final case class DocxIncoming(source: Option[String], id: String, kind: String)

/** A relationship of a preserved part, as the file wrote it. A target inside the package is the
  * text of the file, relative to the part; the export writes it back unchanged, and the part it
  * names is preserved too.
  */
final case class DocxRelationship(
    id: String,
    kind: String,
    target: String,
    external: Boolean = false
)

/** What a preserved part holds. */
enum DocxPartContent:

  /** An XML part, as text. */
  case Xml(text: String)

  /** A binary part (a picture, an embedded workbook, a font), in the application's media store
    * (`DocxMediaStore`): documents hold no file data.
    */
  case Media(reference: MediaReference)

/** A part of an imported file that Ember carries without interpreting it (docs/WORD-LEVEL-PLAN.md,
  * 5.2.2 and 5.10): settings, the font table, the theme, document properties, headers, footers,
  * notes, comments, the numbering, pictures that a preserved drawing shows, embedded objects.
  *
  * A part that Ember maps leaves its rest here (`merged`): the main part's root element and last
  * section, the style sheet's latent styles and the styles of the kinds Ember does not map. The
  * export writes what Ember maps into that rest.
  *
  * @param name
  *   the part's name in the package, `/word/settings.xml`
  * @param relationships
  *   the part's own relationships
  * @param incoming
  *   the relationships that name the part
  * @param merged
  *   whether the export writes mapped content into this part
  */
final case class PreservedPartNode(
    id: NodeId,
    name: String,
    contentType: String,
    content: DocxPartContent,
    relationships: Vector[DocxRelationship] = Vector.empty,
    incoming: Vector[DocxIncoming] = Vector.empty,
    merged: Boolean = false
) extends AtomNode
    with HeadPartNode

object PreservedPartNode extends NodeType[PreservedPartNode]:

  val typeId: NodeTypeId = NodeTypeId("ember.docx.preserved-part/1")

  private val prefix = "ember.docx.part"

  /** The node id of the part of this name: one node per part. */
  def nodeIdOf(name: String): NodeId = NodeId(prefix + name)

  def project(node: EditorNode): Option[PreservedPartNode] = node match
    case part: PreservedPartNode => Some(part)
    case _                       => None

  def rekey(node: PreservedPartNode, id: NodeId): PreservedPartNode = node.copy(id = id)

  /** The preserved parts of a document, in the order of its head. */
  def all(document: DocumentRead): Vector[PreservedPartNode] =
    document.headId.flatMap(document.node).toVector.flatMap {
      case head: ElementNode =>
        head.children.flatMap(document.node).collect { case part: PreservedPartNode => part }
      case _ => Vector.empty
    }

// ---------------------------------------------------------------------------------------------
// The carriers in the text
// ---------------------------------------------------------------------------------------------

/** The properties of a run as the file wrote them (DocxExtras, docs/WORD-LEVEL-PLAN.md, 5.10): a
  * `w:r` with its `w:rPr` and nothing else. Ember maps what it models into marks beside this one;
  * the export writes back every property it does not model, and every one it models whose value the
  * run still has, as the file wrote it (D-WL132).
  *
  * It stands where a run's properties stand: on a text run, in a style and in the defaults.
  */
final case class DocxRunExtras(xml: String) extends TextMark:
  def markId: MarkId = DocxRunExtras.markId

object DocxRunExtras extends ValueMarkType[DocxRunExtras]("ember.docx.run-extras/1"):

  /** Not formatting that a user chose: copy formatting passes it by, and no mark displaces it. */
  override def kind: MarkKind = MarkKind.Annotation

/** The properties of a paragraph as the file wrote them: a `w:p` with its attributes and its
  * `w:pPr`, the run properties of its mark and a section that ends with it among them. The twin of
  * [[DocxRunExtras]].
  */
final case class DocxParagraphExtras(xml: String) extends FormatProperty:
  def propertyId: PropertyId = DocxParagraphExtras.propertyId

object DocxParagraphExtras extends PropertyType[DocxParagraphExtras]:
  val propertyId: PropertyId = PropertyId("ember.docx.paragraph-extras/1")

  def project(property: FormatProperty): Option[DocxParagraphExtras] = property match
    case extras: DocxParagraphExtras => Some(extras)
    case _                           => None

/** A table, a row or a cell as the file wrote it (D-WL139), the twin of [[DocxParagraphExtras]]: a
  * `w:tbl` with its attributes, what Ember does not map of its `w:tblPr` and its `w:tblGrid` where
  * the column widths are not mapped; a `w:tr` with its `w:tblPrEx` and the rest of its `w:trPr`; a
  * `w:tc` with the rest of its `w:tcPr`.
  *
  * Empty for a cell the file did not have: a row that skips columns of the grid (`w:gridBefore`,
  * `w:gridAfter`, fewer cells than the grid) is filled with empty cells, so that the table is a
  * rectangle (D-WL10), and the export leaves them out again while they are empty.
  */
final case class DocxTableExtras(xml: String) extends FormatProperty:
  def propertyId: PropertyId = DocxTableExtras.propertyId

  /** Whether this is a cell the import added to fill the grid. */
  def isFill: Boolean = xml.isEmpty

object DocxTableExtras extends PropertyType[DocxTableExtras]:
  val propertyId: PropertyId = PropertyId("ember.docx.table-extras/1")

  /** The carrier of a cell that fills the grid. */
  val fill: DocxTableExtras = DocxTableExtras("")

  def project(property: FormatProperty): Option[DocxTableExtras] = property match
    case extras: DocxTableExtras => Some(extras)
    case _                       => None

/** One element of WordprocessingML around content that Ember maps (F-WL4-15): a content control, a
  * smart tag, custom XML, a simple field, a tracked insertion, a hyperlink the link policy refuses.
  *
  * @param group
  *   which occurrence it is: the runs or blocks of one group that stand together are written back
  *   inside one element
  * @param shell
  *   the element with its own properties and without its content, as XML text
  */
final case class DocxWrapper(group: String, shell: String)

/** The wrappers around a run, the outermost first. */
final case class DocxWrap(wrappers: Vector[DocxWrapper]) extends TextMark:
  def markId: MarkId = DocxWrap.markId

object DocxWrap extends ValueMarkType[DocxWrap]("ember.docx.wrap/1"):
  override def kind: MarkKind = MarkKind.Annotation

/** The wrappers around a block, the outermost first. */
final case class DocxBlockWrap(wrappers: Vector[DocxWrapper]) extends FormatProperty:
  def propertyId: PropertyId = DocxBlockWrap.propertyId

object DocxBlockWrap extends PropertyType[DocxBlockWrap]:
  val propertyId: PropertyId = PropertyId("ember.docx.block-wrap/1")

  def project(property: FormatProperty): Option[DocxBlockWrap] = property match
    case wrap: DocxBlockWrap => Some(wrap)
    case _                   => None

// ---------------------------------------------------------------------------------------------
// The extension, the JSON and the addition
// ---------------------------------------------------------------------------------------------

/** The DOCX carriers as an extension: the preserved part, the extras of runs, paragraphs, tables
  * and sections, the two wrappers, a field's code and a picture's drawing.
  */
final class DocxExtension extends Extension:

  val id: ExtensionId = DocxExtension.id

  override val dependsOn: Vector[ExtensionId] =
    Vector(ExtensionId("ember.rich-text"), ExtensionId("ember.format"))

  override def contribute: ExtensionContributions =
    ExtensionContributions(
      nodeTypes = Vector(PreservedPartNode),
      marks = Vector(DocxRunExtras, DocxWrap, DocxFieldCode),
      properties =
        Vector(DocxParagraphExtras, DocxTableExtras, DocxBlockWrap, DocxDrawing, DocxSectionExtras)
    )

object DocxExtension:
  val id: ExtensionId = ExtensionId("ember.docx")

/** The JSON of the DOCX carriers. */
object DocxJson:

  private def strings(values: Vector[String]): JsonValue =
    JsonValue.arr(values.map(JsonValue.Str(_)))

  private def wrappersJson(wrappers: Vector[DocxWrapper]): JsonValue =
    JsonValue.arr(
      wrappers.map(wrapper =>
        JsonValue.obj(
          "group" -> JsonValue.Str(wrapper.group),
          "shell" -> JsonValue.Str(wrapper.shell)
        )
      )
    )

  private def readWrappers(
      payload: JsonValue.Obj,
      at: DiagnosticPath
  ): Either[DecodeError, Vector[DocxWrapper]] =
    payload.array("wrappers", at).flatMap { items =>
      items.zipWithIndex.foldLeft[Either[DecodeError, Vector[DocxWrapper]]](Right(Vector.empty)) {
        case (done, (item, index)) =>
          val here = at.field("wrappers").index(index)
          for
            found   <- done
            wrapper <- item.asObject(here)
            group   <- wrapper.string("group", here)
            shell   <- wrapper.string("shell", here)
          yield found :+ DocxWrapper(group, shell)
      }
    }

  val runExtras: MarkJsonCodec[DocxRunExtras] = new MarkJsonCodec[DocxRunExtras]:
    def markId: MarkId                                 = DocxRunExtras.markId
    def project(mark: TextMark): Option[DocxRunExtras] = DocxRunExtras.project(mark)
    def encode(mark: DocxRunExtras)                    = Vector("xml" -> JsonValue.Str(mark.xml))
    def decode(payload: JsonValue.Obj, at: DiagnosticPath) =
      payload.string("xml", at).map(DocxRunExtras(_))

  val fieldCode: MarkJsonCodec[DocxFieldCode] = new MarkJsonCodec[DocxFieldCode]:
    def markId: MarkId                                 = DocxFieldCode.markId
    def project(mark: TextMark): Option[DocxFieldCode] = DocxFieldCode.project(mark)
    def encode(mark: DocxFieldCode)                    =
      Vector("xml" -> JsonValue.Str(mark.xml), "kind" -> JsonValue.Str(mark.kind))
    def decode(payload: JsonValue.Obj, at: DiagnosticPath) =
      for
        xml  <- payload.string("xml", at)
        kind <- payload.string("kind", at)
      yield DocxFieldCode(xml, kind)

  val wrap: MarkJsonCodec[DocxWrap] = new MarkJsonCodec[DocxWrap]:
    def markId: MarkId                            = DocxWrap.markId
    def project(mark: TextMark): Option[DocxWrap] = DocxWrap.project(mark)
    def encode(mark: DocxWrap) = Vector("wrappers" -> wrappersJson(mark.wrappers))
    def decode(payload: JsonValue.Obj, at: DiagnosticPath) =
      readWrappers(payload, at).map(DocxWrap(_))

  val paragraphExtras: PropertyJsonCodec[DocxParagraphExtras] =
    new PropertyJsonCodec[DocxParagraphExtras]:
      def propertyId: PropertyId = DocxParagraphExtras.propertyId
      def project(property: FormatProperty): Option[DocxParagraphExtras] =
        DocxParagraphExtras.project(property)
      def encode(property: DocxParagraphExtras) = Vector("xml" -> JsonValue.Str(property.xml))
      def decode(payload: JsonValue.Obj, at: DiagnosticPath) =
        payload.string("xml", at).map(DocxParagraphExtras(_))

  val tableExtras: PropertyJsonCodec[DocxTableExtras] =
    new PropertyJsonCodec[DocxTableExtras]:
      def propertyId: PropertyId                                     = DocxTableExtras.propertyId
      def project(property: FormatProperty): Option[DocxTableExtras] =
        DocxTableExtras.project(property)
      def encode(property: DocxTableExtras) = Vector("xml" -> JsonValue.Str(property.xml))
      def decode(payload: JsonValue.Obj, at: DiagnosticPath) =
        payload.string("xml", at).map(DocxTableExtras(_))

  val drawing: PropertyJsonCodec[DocxDrawing] = new PropertyJsonCodec[DocxDrawing]:
    def propertyId: PropertyId                                 = DocxDrawing.propertyId
    def project(property: FormatProperty): Option[DocxDrawing] = DocxDrawing.project(property)
    def encode(property: DocxDrawing) = Vector("xml" -> JsonValue.Str(property.xml))
    def decode(payload: JsonValue.Obj, at: DiagnosticPath) =
      payload.string("xml", at).map(DocxDrawing(_))

  val sectionExtras: PropertyJsonCodec[DocxSectionExtras] =
    new PropertyJsonCodec[DocxSectionExtras]:
      def propertyId: PropertyId = DocxSectionExtras.propertyId
      def project(property: FormatProperty): Option[DocxSectionExtras] =
        DocxSectionExtras.project(property)
      def encode(property: DocxSectionExtras) = Vector("xml" -> JsonValue.Str(property.xml))
      def decode(payload: JsonValue.Obj, at: DiagnosticPath) =
        payload.string("xml", at).map(DocxSectionExtras(_))

  val blockWrap: PropertyJsonCodec[DocxBlockWrap] = new PropertyJsonCodec[DocxBlockWrap]:
    def propertyId: PropertyId                                   = DocxBlockWrap.propertyId
    def project(property: FormatProperty): Option[DocxBlockWrap] = DocxBlockWrap.project(property)
    def encode(property: DocxBlockWrap) = Vector("wrappers" -> wrappersJson(property.wrappers))
    def decode(payload: JsonValue.Obj, at: DiagnosticPath) =
      readWrappers(payload, at).map(DocxBlockWrap(_))

  /** The codec of a preserved part, reading media sources under `policy`. */
  def part(policy: MediaUrlPolicy): NodeJsonCodec[PreservedPartNode] =
    new NodeJsonCodec[PreservedPartNode]:
      val nodeType: NodeType[PreservedPartNode] = PreservedPartNode

      def encode(
          node: PreservedPartNode,
          context: EncodeContext
      ): Either[EncodeError, Vector[(String, JsonValue)]] =
        val content = node.content match
          case DocxPartContent.Xml(text)        => Vector("xml" -> JsonValue.Str(text))
          case DocxPartContent.Media(reference) =>
            Vector("src" -> JsonValue.Str(reference.src.value)) ++
              reference.mediaId.map(id => "mediaId" -> JsonValue.Str(id.value)).toVector
        Right(
          Vector(
            "name"        -> JsonValue.Str(node.name),
            "contentType" -> JsonValue.Str(node.contentType)
          ) ++
            content ++
            Vector(
              "relationships" -> JsonValue.arr(
                node.relationships.map(relationship =>
                  JsonValue.Obj(
                    Vector(
                      "id"     -> JsonValue.Str(relationship.id),
                      "type"   -> JsonValue.Str(relationship.kind),
                      "target" -> JsonValue.Str(relationship.target)
                    ) ++ Option
                      .when(relationship.external)("external" -> JsonValue.Bool(true))
                      .toVector
                  )
                )
              ),
              "incoming" -> JsonValue.arr(
                node.incoming.map(incoming =>
                  JsonValue.Obj(
                    incoming.source.map(source => "source" -> JsonValue.Str(source)).toVector ++
                      Vector(
                        "id"   -> JsonValue.Str(incoming.id),
                        "type" -> JsonValue.Str(incoming.kind)
                      )
                  )
                )
              )
            ) ++ Option.when(node.merged)("merged" -> JsonValue.Bool(true)).toVector
        )

      def decode(
          id: NodeId,
          payload: JsonValue.Obj,
          context: DecodeContext
      ): Either[DecodeError, PreservedPartNode] =
        val at = context.path
        for
          name        <- payload.string("name", at)
          contentType <- payload.string("contentType", at)
          content     <- payload.optionalString("xml", at).flatMap {
            case Some(text) => Right(DocxPartContent.Xml(text))
            case None       =>
              for
                raw <- payload.string("src", at)
                src <- policy
                  .parse(raw, at.field("src"))
                  .left
                  .map(error => DecodeError.InvalidValue(error.message, at.field("src")))
                mediaId <- payload.optionalString("mediaId", at).flatMap {
                  case None        => Right(None)
                  case Some(value) =>
                    MediaId
                      .parse(value)
                      .map(Some(_))
                      .toRight(
                        DecodeError.InvalidValue(s"Not a media id: `$value`", at.field("mediaId"))
                      )
                }
              yield DocxPartContent.Media(MediaReference(src, mediaId))
          }
          relationships <- list(payload, "relationships", at) { (item, here) =>
            for
              rid      <- item.string("id", here)
              kind     <- item.string("type", here)
              target   <- item.string("target", here)
              external <- flag(item, "external", here)
            yield DocxRelationship(rid, kind, target, external)
          }
          incoming <- list(payload, "incoming", at) { (item, here) =>
            for
              source <- item.optionalString("source", here)
              rid    <- item.string("id", here)
              kind   <- item.string("type", here)
            yield DocxIncoming(source, rid, kind)
          }
          merged <- flag(payload, "merged", at)
        yield PreservedPartNode(id, name, contentType, content, relationships, incoming, merged)

  private def flag(
      payload: JsonValue.Obj,
      name: String,
      at: DiagnosticPath
  ): Either[DecodeError, Boolean] =
    payload.get(name) match
      case None | Some(JsonValue.Null) => Right(false)
      case Some(JsonValue.Bool(value)) => Right(value)
      case Some(other)                 =>
        Left(DecodeError.TypeMismatch("boolean", JsonValue.kindOf(other), at.field(name)))

  private def list[A](payload: JsonValue.Obj, name: String, at: DiagnosticPath)(
      read: (JsonValue.Obj, DiagnosticPath) => Either[DecodeError, A]
  ): Either[DecodeError, Vector[A]] =
    payload.get(name) match
      case None | Some(JsonValue.Null) => Right(Vector.empty)
      case Some(value)                 =>
        value.asArray(at.field(name)).flatMap { items =>
          items.zipWithIndex.foldLeft[Either[DecodeError, Vector[A]]](Right(Vector.empty)) {
            case (done, (item, index)) =>
              val here = at.field(name).index(index)
              for
                found   <- done
                object_ <- item.asObject(here)
                value   <- read(object_, here)
              yield found :+ value
          }
        }

  /** Everything of the DOCX carriers, reading media sources under `policy`. */
  def support(policy: MediaUrlPolicy): JsonSupport =
    JsonSupport
      .of(part(policy))
      .withMarks(MarkSupport.of(runExtras, wrap, fieldCode))
      .withProperties(
        PropertySupport.of(paragraphExtras, tableExtras, blockWrap, drawing, sectionExtras)
      )

/** DOCX as an addition of the Word profile (docs/WORD-LEVEL-PLAN.md, 5.12): what a document needs
  * that has come from a DOCX file and goes back to one. An application that imports or exports DOCX
  * hands it to its `DocumentProfile`; one that does not pays nothing.
  */
object DocxFormat:

  /** The addition, reading the sources of preserved media under `media`, which should be the
    * profile's own media policy.
    */
  def addition(media: MediaUrlPolicy = MediaUrlPolicy.default): ProfileAddition =
    ProfileAddition("docx", _ => Vector(DocxExtension()), json = DocxJson.support(media))
