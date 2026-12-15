package ember.editor.json

import ember.editor.core.*

/** Die Codecs der Knotenarten, die der Kern selbst mitbringt.
  *
  * Genau zwei, wie [[Schema.core]]: Wurzel und Textlauf. Paragraph, Heading, Liste, Link und Bild
  * gehoeren in ihre Feature-Module (§6) und bringen dort ihren eigenen Codec mit.
  */
object CoreJsonSupport:

  /** Die Wurzel hat keine eigenen Felder -- nur Kinder, und die schreibt das Envelope. */
  val root: NodeJsonCodec[RootNode] = new NodeJsonCodec[RootNode]:
    val nodeType: NodeType[RootNode] = RootNode

    def encode(
        node: RootNode,
        context: EncodeContext
    ): Either[EncodeError, Vector[(String, JsonValue)]] = Right(Vector.empty)

    def decode(
        id: NodeId,
        payload: JsonValue.Obj,
        context: DecodeContext
    ): Either[DecodeError, RootNode] = Right(RootNode.empty(id))

  /** Ein Textlauf: sein Text und seine normalisierten Markierungen.
    *
    * `marks` fehlt in der Ausgabe, wenn die Menge leer ist. Das ist die haeufigste Belegung, und
    * ein `"marks":[]` in jedem Textlauf waere Rauschen ohne Aussage. Beim Lesen bedeutet ein
    * fehlendes Feld dasselbe wie ein leeres Array.
    */
  val text: NodeJsonCodec[TextNode] = new NodeJsonCodec[TextNode]:
    val nodeType: NodeType[TextNode] = TextNode

    def encode(
        node: TextNode,
        context: EncodeContext
    ): Either[EncodeError, Vector[(String, JsonValue)]] =
      FormatJson
        .marks(node.marks, context)
        .map(marks => ("text" -> JsonValue.Str(node.text)) +: marks)

    def decode(
        id: NodeId,
        payload: JsonValue.Obj,
        context: DecodeContext
    ): Either[DecodeError, TextNode] =
      for
        value <- payload.string("text", context.path)
        _     <- checkLength(value, context)
        marks <- FormatJson.readMarks(payload, context)
      yield TextNode(id, value, marks)

    private def checkLength(value: String, context: DecodeContext): Either[DecodeError, Unit] =
      if value.length <= context.limits.maxTextChars then Right(())
      else
        Left(
          DecodeError.LimitExceeded(
            "maxTextChars",
            context.limits.maxTextChars,
            value.length,
            context.path.field("text")
          )
        )

  /** The head has no fields of its own either: its children are written by the envelope. Not part
    * of [[all]], as [[HeadNode]] is not part of `Schema.core`: a profile that has a head adds both.
    */
  val head: NodeJsonCodec[HeadNode] = new NodeJsonCodec[HeadNode]:
    val nodeType: NodeType[HeadNode] = HeadNode

    def encode(
        node: HeadNode,
        context: EncodeContext
    ): Either[EncodeError, Vector[(String, JsonValue)]] = Right(Vector.empty)

    def decode(
        id: NodeId,
        payload: JsonValue.Obj,
        context: DecodeContext
    ): Either[DecodeError, HeadNode] = Right(HeadNode.empty(id))

  /** Beide Codecs des Kerns. */
  val all: JsonSupport = JsonSupport.of(root, text)
