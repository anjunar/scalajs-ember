package ember.editor.json

import ember.editor.core.*

/** Wie eine Markierungsart als JSON aussieht.
  *
  * Marks sind offen (§8.2) und der Kern kennt keine einzige -- Strong, Emphasis und die uebrigen
  * kommen aus `ember-rich-text` (P12). Damit ein Textlauf trotzdem heute schon verlustfrei
  * persistierbar ist, gibt es die SPI jetzt und nicht erst mit ihren ersten Nutzern.
  */
trait MarkJsonCodec[M <: TextMark]:

  def markId: MarkId

  /** Der Typzeuge, wie [[NodeType.project]]. */
  def project(mark: TextMark): Option[M]

  /** Die eigenen Felder der Markierung. Leer, wenn sie keine Nutzdaten traegt. */
  def encode(mark: M): Vector[(String, JsonValue)]

  def decode(payload: JsonValue.Obj, at: DiagnosticPath): Either[DecodeError, M]

  /** As [[encode]], with the context of the node that carries the mark (WL8 of
    * docs/WORD-LEVEL-PLAN.md): for a mark whose value holds marks or block properties of its own,
    * as a tracked change of format holds the previous ones, written with the codecs of the context
    * through [[FormatJson]]. By default [[encode]].
    */
  def encodeIn(mark: M, context: EncodeContext): Either[EncodeError, Vector[(String, JsonValue)]] =
    Right(encode(mark))

  /** As [[decode]], with the context of the node that carries the mark; by default [[decode]]. */
  def decodeIn(
      payload: JsonValue.Obj,
      context: DecodeContext,
      at: DiagnosticPath
  ): Either[DecodeError, M] = decode(payload, at)
