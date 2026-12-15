package ember.editor.json

import ember.editor.core.*

/** Registry der Knotencodecs.
  *
  * Heterogen und ohne oeffentliches `Any`, wie [[Schema]] im Kern und `HtmlSupport` in
  * `ember-html`: der Typzeuge ist der Deskriptor des jeweiligen Eintrags.
  */
final class JsonSupport private (
    val codecs: Vector[NodeJsonCodec[?]],
    val marks: MarkSupport,
    val properties: PropertySupport
):

  def ++(other: JsonSupport): JsonSupport =
    new JsonSupport(codecs ++ other.codecs, marks ++ other.marks, properties ++ other.properties)

  /** Ergaenzt Markierungscodecs, ohne die Knotencodecs anzufassen. */
  def withMarks(additional: MarkSupport): JsonSupport =
    new JsonSupport(codecs, marks ++ additional, properties)

  /** Adds property codecs, leaving the node and mark codecs alone (docs/WORD-LEVEL-PLAN.md, C-WL8).
    */
  def withProperties(additional: PropertySupport): JsonSupport =
    new JsonSupport(codecs, marks, properties ++ additional)

  def codecFor(node: EditorNode): Option[NodeJsonCodec[?]] =
    codecs.find(_.nodeType.project(node).isDefined)

  def codecFor(typeId: NodeTypeId): Option[NodeJsonCodec[?]] =
    codecs.find(_.nodeType.typeId == typeId)

  private[json] def encode(
      node: EditorNode,
      at: DiagnosticPath
  ): Either[EncodeError, (NodeTypeId, Int, Vector[(String, JsonValue)])] =
    codecFor(node) match
      case Some(codec) => write(codec, node, at)
      case None        =>
        Left(EncodeError.NoCodec(node.id, node.getClass.getSimpleName, at))

  private def write[N <: EditorNode](
      codec: NodeJsonCodec[N],
      node: EditorNode,
      at: DiagnosticPath
  ): Either[EncodeError, (NodeTypeId, Int, Vector[(String, JsonValue)])] =
    codec.nodeType.project(node) match
      case Some(typed) =>
        codec
          .encode(typed, EncodeContext(node.id, at, marks, properties))
          .flatMap(fields => checkWritten(node, fields, at))
          .map((codec.nodeType.typeId, codec.writtenVersion(typed), _))
      case None =>
        // Kann nur eintreten, wenn `codecFor` und `project` sich uneins sind -- also nie.
        Left(EncodeError.NoCodec(node.id, node.getClass.getSimpleName, at))

  /** A codec that wrote no `format` for a formatted node, or no `marks` for a marked one, would
    * lose them without a word. This is the one place that sees every node, so it is where that is
    * caught.
    */
  private def checkWritten(
      node: EditorNode,
      fields: Vector[(String, JsonValue)],
      at: DiagnosticPath
  ): Either[EncodeError, Vector[(String, JsonValue)]] =
    def wrote(name: String) = fields.exists(_._1 == name)
    node match
      case formatted: FormattedNode if formatted.format.nonEmpty && !wrote("format") =>
        Left(EncodeError.FormatNotWritten(node.id, at))
      case marked: MarkedNode if marked.marks.nonEmpty && !wrote("marks") =>
        Left(EncodeError.MarksNotWritten(node.id, at))
      case _ => Right(fields)

  private[json] def decode(
      codec: NodeJsonCodec[?],
      id: NodeId,
      payload: JsonValue.Obj,
      codecVersion: Int,
      limits: DecodeLimits,
      at: DiagnosticPath,
      unknown: UnknownNodePolicy = UnknownNodePolicy.Strict
  ): Either[DecodeError, EditorNode] =
    codec.decode(
      id,
      payload,
      DecodeContext(codecVersion, at, limits, marks, properties, unknown)
    )

object JsonSupport:

  val empty: JsonSupport = new JsonSupport(Vector.empty, MarkSupport.empty, PropertySupport.empty)

  def of(codecs: NodeJsonCodec[?]*): JsonSupport =
    new JsonSupport(codecs.toVector, MarkSupport.empty, PropertySupport.empty)
