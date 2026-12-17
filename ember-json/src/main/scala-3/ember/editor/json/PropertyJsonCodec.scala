package ember.editor.json

import ember.editor.core.*

/** How one kind of block property looks as JSON (docs/WORD-LEVEL-PLAN.md, C-WL8). The twin of
  * [[MarkJsonCodec]].
  *
  * A property is written as an object with the key `property` for its id and the fields this codec
  * gives, in a fixed order: `{"property":"ember.format.alignment/1","value":"center"}`. The list of
  * a node's properties is its `format`, written by the node's codec through [[FormatJson]].
  */
trait PropertyJsonCodec[P <: FormatProperty]:

  /** The kind of property this codec writes and reads. */
  def propertyId: PropertyId

  /** The type witness: `Some` exactly for a value this codec writes. */
  def project(property: FormatProperty): Option[P]

  /** The property's own fields, without `property`. */
  def encode(property: P): Vector[(String, JsonValue)]

  /** The property from its fields; `at` is where it stands, for errors. */
  def decode(payload: JsonValue.Obj, at: DiagnosticPath): Either[DecodeError, P]

  /** As [[encode]], with the context of the node that carries the property (WL8 of
    * docs/WORD-LEVEL-PLAN.md): for a property whose value holds block properties of its own, as a
    * tracked change of format holds the previous ones. By default [[encode]].
    */
  def encodeIn(
      property: P,
      context: EncodeContext
  ): Either[EncodeError, Vector[(String, JsonValue)]] = Right(encode(property))

  /** As [[decode]], with the context of the node that carries the property; by default [[decode]].
    */
  def decodeIn(
      payload: JsonValue.Obj,
      context: DecodeContext,
      at: DiagnosticPath
  ): Either[DecodeError, P] = decode(payload, at)
