package ember.editor.json

import ember.editor.core.*

/** A block property this reader has no codec for, kept under [[UnknownNodePolicy.Preserve]]
  * (docs/WORD-LEVEL-PLAN.md, 6.2).
  *
  * Like an [[UnsupportedNode]] it is not interpreted: it is the bounded JSON value it came as, and
  * it is written back unchanged. It takes part in the formatting of its node as an opaque value, so
  * that a document from a later version keeps what this one does not understand.
  */
final case class UnsupportedProperty(propertyId: PropertyId, payload: JsonValue.Obj)
    extends FormatProperty

/** A mark this reader has no codec for, kept under [[UnknownNodePolicy.Preserve]]
  * (docs/WORD-LEVEL-PLAN.md, 6.2). It is not rendered and is written back unchanged.
  */
final case class UnsupportedMark(markId: MarkId, payload: JsonValue.Obj) extends TextMark

private[json] object UnsupportedValues:

  /** The fields of a payload without its key field. */
  def without(key: String, payload: JsonValue.Obj): JsonValue.Obj =
    JsonValue.Obj(payload.fields.filterNot(_._1 == key))
