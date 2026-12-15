package ember.editor.json

import ember.editor.core.*

/** Registry der Markierungscodecs.
  *
  * Since 3.0 two kinds of marks need no codec of their own: a [[MarkOff]], which the core defines
  * and this registry writes as `{"mark":"ember.core.mark-off/1","target":"..."}`, and an
  * [[UnsupportedMark]], kept under [[UnknownNodePolicy.Preserve]] and written back as it came.
  */
final class MarkSupport private (val codecs: Vector[MarkJsonCodec[?]]):

  private val byId: Map[MarkId, MarkJsonCodec[?]] =
    codecs.map(codec => codec.markId -> codec).toMap

  def ++(other: MarkSupport): MarkSupport = new MarkSupport(codecs ++ other.codecs)

  private[json] def encode(
      mark: TextMark,
      nodeId: NodeId,
      at: DiagnosticPath
  ): Either[EncodeError, JsonValue] =
    mark match
      case MarkOff(target) =>
        Right(
          JsonValue.Obj(
            Vector(
              "mark"   -> JsonValue.Str(MarkOff.typeName),
              "target" -> JsonValue.Str(target.value)
            )
          )
        )
      case kept: UnsupportedMark =>
        Right(JsonValue.Obj(("mark" -> JsonValue.Str(kept.markId.value)) +: kept.payload.fields))
      case _ =>
        codecs.find(_.project(mark).isDefined) match
          case Some(codec) => Right(write(codec, mark))
          case None        => Left(EncodeError.NoMarkCodec(nodeId, mark.markId, at))

  private def write[M <: TextMark](codec: MarkJsonCodec[M], mark: TextMark): JsonValue =
    val fields = codec.project(mark).map(codec.encode).getOrElse(Vector.empty)
    JsonValue.Obj(("mark" -> JsonValue.Str(codec.markId.value)) +: fields)

  private[json] def decode(
      value: JsonValue,
      at: DiagnosticPath,
      unknown: UnknownNodePolicy = UnknownNodePolicy.Strict
  ): Either[DecodeError, TextMark] =
    for
      payload <- value.asObject(at)
      name    <- payload.string("mark", at)
      markId  <- MarkId
        .parse(name)
        .toRight(DecodeError.InvalidValue(s"Keine gueltige MarkId: `$name`", at))
      mark <-
        if name == MarkOff.typeName then decodeOff(payload, at)
        else
          byId.get(markId) match
            case Some(codec) => codec.decode(payload, at)
            case None        =>
              unknown match
                case UnknownNodePolicy.Strict   => Left(DecodeError.UnknownMark(name, at))
                case UnknownNodePolicy.Preserve =>
                  Right(UnsupportedMark(markId, UnsupportedValues.without("mark", payload)))
    yield mark

  private def decodeOff(payload: JsonValue.Obj, at: DiagnosticPath): Either[DecodeError, MarkOff] =
    for
      raw    <- payload.string("target", at)
      target <- MarkId
        .parse(raw)
        .filter(id => MarkOff.targetOf(id).isEmpty)
        .toRight(
          DecodeError.InvalidValue(s"Not a mark an off can name: `$raw`", at.field("target"))
        )
    yield MarkOff(target)

object MarkSupport:

  val empty: MarkSupport = new MarkSupport(Vector.empty)

  def of(codecs: MarkJsonCodec[?]*): MarkSupport = new MarkSupport(codecs.toVector)
