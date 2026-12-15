package ember.editor.json

import ember.editor.core.*

/** The two fields every formatted or marked node writes the same way (docs/WORD-LEVEL-PLAN.md,
  * C-WL8): `format`, the list of a node's block properties, and `marks`, the list of its marks.
  *
  * A node codec calls these instead of writing the fields itself. Both are left out when empty, so
  * that a node without formatting is written byte for byte as in 2.x. The envelope checks that a
  * codec did not forget them: a formatted node whose codec wrote no `format` is an
  * [[EncodeError.FormatNotWritten]], and the same for marks.
  */
object FormatJson:

  /** The field `format` of this formatting, or nothing for an empty set. */
  def format(
      format: FormatSet,
      context: EncodeContext
  ): Either[EncodeError, Vector[(String, JsonValue)]] = formatAs("format", format, context)

  /** A set of block properties in a field of another name, written as `format` is: for a node that
    * holds several sets, as a style holds one for paragraphs, one for cells and more.
    */
  def formatAs(
      field: String,
      format: FormatSet,
      context: EncodeContext
  ): Either[EncodeError, Vector[(String, JsonValue)]] =
    if format.isEmpty then Right(Vector.empty)
    else
      val at = context.path.field(field)
      all(format.properties)(context.properties.encode(_, context.nodeId, at))
        .map(written => Vector(field -> JsonValue.Arr(written)))

  /** The formatting in the field `format`; empty where the field is missing or `null`. */
  def readFormat(payload: JsonValue.Obj, context: DecodeContext): Either[DecodeError, FormatSet] =
    readFormatAs("format", payload, context)

  /** The block properties in a field of another name; empty where it is missing or `null`. */
  def readFormatAs(
      field: String,
      payload: JsonValue.Obj,
      context: DecodeContext
  ): Either[DecodeError, FormatSet] =
    val at = context.path.field(field)
    payload.get(field) match
      case None | Some(JsonValue.Null) => Right(FormatSet.empty)
      case Some(value)                 =>
        value.asArray(at).flatMap { entries =>
          allIndexed(entries)((entry, index) =>
            context.properties.decode(entry, at.index(index), context.unknown)
          ).map(FormatSet.from)
        }

  /** The field `marks` of these marks, or nothing for an empty set. */
  def marks(
      marks: MarkSet,
      context: EncodeContext
  ): Either[EncodeError, Vector[(String, JsonValue)]] = marksAs("marks", marks, context)

  /** Marks in a field of another name, written as `marks` is. */
  def marksAs(
      field: String,
      marks: MarkSet,
      context: EncodeContext
  ): Either[EncodeError, Vector[(String, JsonValue)]] =
    if marks.isEmpty then Right(Vector.empty)
    else
      val at = context.path.field(field)
      all(marks.marks)(context.marks.encode(_, context.nodeId, at))
        .map(written => Vector(field -> JsonValue.Arr(written)))

  /** The marks in the field `marks`; empty where the field is missing or `null`. */
  def readMarks(payload: JsonValue.Obj, context: DecodeContext): Either[DecodeError, MarkSet] =
    readMarksAs("marks", payload, context)

  /** The marks in a field of another name; empty where it is missing or `null`. */
  def readMarksAs(
      field: String,
      payload: JsonValue.Obj,
      context: DecodeContext
  ): Either[DecodeError, MarkSet] =
    val at = context.path.field(field)
    payload.get(field) match
      case None | Some(JsonValue.Null) => Right(MarkSet.empty)
      case Some(value)                 =>
        value.asArray(at).flatMap { entries =>
          allIndexed(entries)((entry, index) =>
            context.marks.decode(entry, at.index(index), context.unknown)
          ).map(MarkSet.from)
        }

  private def all[A, B, E](items: Vector[A])(f: A => Either[E, B]): Either[E, Vector[B]] =
    items.foldLeft[Either[E, Vector[B]]](Right(Vector.empty)) { (done, item) =>
      done.flatMap(values => f(item).map(values :+ _))
    }

  private def allIndexed[A, B, E](items: Vector[A])(f: (A, Int) => Either[E, B]) =
    all(items.zipWithIndex)(f.tupled)
