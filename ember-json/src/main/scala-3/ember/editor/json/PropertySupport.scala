package ember.editor.json

import ember.editor.core.*

/** The registry of property codecs (docs/WORD-LEVEL-PLAN.md, C-WL8). The twin of [[MarkSupport]].
  *
  * A property without a codec is refused when it is written. When it is read, the
  * [[UnknownNodePolicy]] decides, as it does for nodes and marks: `Strict` refuses it, `Preserve`
  * keeps it as an [[UnsupportedProperty]], which is written back as it came.
  */
final class PropertySupport private (val codecs: Vector[PropertyJsonCodec[?]]):

  private val byId: Map[PropertyId, PropertyJsonCodec[?]] =
    codecs.map(codec => codec.propertyId -> codec).toMap

  /** The codecs of both. */
  def ++(other: PropertySupport): PropertySupport = new PropertySupport(codecs ++ other.codecs)

  private[json] def encode(
      property: FormatProperty,
      nodeId: NodeId,
      at: DiagnosticPath
  ): Either[EncodeError, JsonValue] =
    property match
      case kept: UnsupportedProperty =>
        Right(
          JsonValue.Obj(("property" -> JsonValue.Str(kept.propertyId.value)) +: kept.payload.fields)
        )
      case _ =>
        codecs.find(_.project(property).isDefined) match
          case Some(codec) => Right(write(codec, property))
          case None        => Left(EncodeError.NoPropertyCodec(nodeId, property.propertyId, at))

  /** As [[encode]], through the codecs' contextual side (WL8): what [[FormatJson]] calls. */
  private[json] def encodeIn(
      property: FormatProperty,
      context: EncodeContext,
      at: DiagnosticPath
  ): Either[EncodeError, JsonValue] =
    property match
      case _: UnsupportedProperty => encode(property, context.nodeId, at)
      case _                      =>
        codecs.find(_.project(property).isDefined) match
          case Some(codec) => writeIn(codec, property, context.copy(path = at))
          case None => Left(EncodeError.NoPropertyCodec(context.nodeId, property.propertyId, at))

  private def writeIn[P <: FormatProperty](
      codec: PropertyJsonCodec[P],
      property: FormatProperty,
      context: EncodeContext
  ): Either[EncodeError, JsonValue] =
    codec
      .project(property)
      .fold(Right(Vector.empty))(codec.encodeIn(_, context))
      .map(fields => JsonValue.Obj(("property" -> JsonValue.Str(codec.propertyId.value)) +: fields))

  /** As [[decode]], through the codecs' contextual side (WL8): what [[FormatJson]] calls. */
  private[json] def decodeIn(
      value: JsonValue,
      context: DecodeContext,
      at: DiagnosticPath
  ): Either[DecodeError, FormatProperty] =
    for
      payload  <- value.asObject(at)
      name     <- payload.string("property", at)
      property <- PropertyId.parse(name).flatMap(byId.get) match
        case Some(codec) => codec.decodeIn(payload, context.copy(path = at), at)
        case None        => decode(value, at, context.unknown)
    yield property

  private def write[P <: FormatProperty](codec: PropertyJsonCodec[P], property: FormatProperty) =
    val fields = codec.project(property).map(codec.encode).getOrElse(Vector.empty)
    JsonValue.Obj(("property" -> JsonValue.Str(codec.propertyId.value)) +: fields)

  private[json] def decode(
      value: JsonValue,
      at: DiagnosticPath,
      unknown: UnknownNodePolicy
  ): Either[DecodeError, FormatProperty] =
    for
      payload    <- value.asObject(at)
      name       <- payload.string("property", at)
      propertyId <- PropertyId
        .parse(name)
        .toRight(DecodeError.InvalidValue(s"Not a property id: `$name`", at))
      property <- byId.get(propertyId) match
        case Some(codec) => codec.decode(payload, at)
        case None        =>
          unknown match
            case UnknownNodePolicy.Strict   => Left(DecodeError.UnknownProperty(name, at))
            case UnknownNodePolicy.Preserve =>
              Right(UnsupportedProperty(propertyId, UnsupportedValues.without("property", payload)))
    yield property

object PropertySupport:

  /** No codecs: only a node without formatting can be written. */
  val empty: PropertySupport = new PropertySupport(Vector.empty)

  /** A registry of these codecs. */
  def of(codecs: PropertyJsonCodec[?]*): PropertySupport = new PropertySupport(codecs.toVector)
