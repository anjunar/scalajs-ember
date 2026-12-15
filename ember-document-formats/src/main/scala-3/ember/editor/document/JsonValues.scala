package ember.editor.document

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.json.*

/** How the values of the Word profile are written in JSON (docs/WORD-LEVEL-PLAN.md, 5.3.3): the
  * pieces the mark, property and style codecs are made of.
  *
  *   - a length is a whole number of EMU (D-WL3), exact on both platforms;
  *   - a colour is `"auto"`, `"#rrggbb"`, or with its theme slot an object
  *     `{"rgb":"#rrggbb","theme":"accent1","tint":0,"shade":191}`;
  *   - an enum case is its name with a lower-case first letter, as WordprocessingML spells most of
  *     them: `"dashDotHeavy"`, `"thinThickSmallGap"`.
  *
  * Every reader checks what it reads and answers with a [[DecodeError]], never with an exception: a
  * value the model refuses (a font size of zero, an outline level of 12) is an `InvalidValue`.
  */
private[document] object JsonValues:

  // ---------------------------------------------------------------------------------------
  // Reading fields
  // ---------------------------------------------------------------------------------------

  /** The model's own check, as a decode error: its constructors throw for what they refuse. */
  def guarded[A](at: DiagnosticPath)(make: => A): Either[DecodeError, A] =
    try Right(make)
    catch
      case refused: EditorContractViolation =>
        Left(DecodeError.InvalidValue(refused.getMessage, at))

  def bool(payload: JsonValue.Obj, name: String, at: DiagnosticPath): Either[DecodeError, Boolean] =
    payload.required(name, at).flatMap {
      case JsonValue.Bool(value) => Right(value)
      case other                 =>
        Left(DecodeError.TypeMismatch("boolean", JsonValue.kindOf(other), at.field(name)))
    }

  /** A flag that is `false` where it is missing or `null`. */
  def flag(payload: JsonValue.Obj, name: String, at: DiagnosticPath): Either[DecodeError, Boolean] =
    payload.get(name) match
      case None | Some(JsonValue.Null) => Right(false)
      case Some(_)                     => bool(payload, name, at)

  def optionalInt(
      payload: JsonValue.Obj,
      name: String,
      at: DiagnosticPath
  ): Either[DecodeError, Option[Int]] =
    payload.get(name) match
      case None | Some(JsonValue.Null) => Right(None)
      case Some(value)                 => value.asInt(at.field(name)).map(Some(_))

  /** Each item of a list read, the first failure ends it. */
  def each[A](items: Vector[JsonValue], at: DiagnosticPath)(
      read: (JsonValue, DiagnosticPath) => Either[DecodeError, A]
  ): Either[DecodeError, Vector[A]] =
    items.zipWithIndex.foldLeft[Either[DecodeError, Vector[A]]](Right(Vector.empty)) {
      case (done, (item, index)) =>
        done.flatMap(values => read(item, at.index(index)).map(values :+ _))
    }

  // ---------------------------------------------------------------------------------------
  // Lengths
  // ---------------------------------------------------------------------------------------

  def length(value: Length): JsonValue = JsonValue.num(value.toEmu)

  def readLength(value: JsonValue, at: DiagnosticPath): Either[DecodeError, Length] =
    value.asInt(at).map(Length.emu)

  def lengthField(payload: JsonValue.Obj, name: String, at: DiagnosticPath) =
    payload.int(name, at).map(Length.emu)

  // ---------------------------------------------------------------------------------------
  // Enums
  // ---------------------------------------------------------------------------------------

  /** The wire name of an enum case: its name with a lower-case first letter. */
  def name(value: Any): String =
    val text = value.toString
    text.take(1).toLowerCase + text.drop(1)

  /** The case of `values` with this wire name. */
  def named[E](values: Array[E], what: String)(
      raw: String,
      at: DiagnosticPath
  ): Either[DecodeError, E] =
    values.find(name(_) == raw).toRight(DecodeError.InvalidValue(s"Not $what: `$raw`", at))

  def enumField[E](payload: JsonValue.Obj, field: String, values: Array[E], what: String)(
      at: DiagnosticPath
  ): Either[DecodeError, E] =
    payload.string(field, at).flatMap(named(values, what)(_, at.field(field)))

  // ---------------------------------------------------------------------------------------
  // Colours
  // ---------------------------------------------------------------------------------------

  def color(value: Color): JsonValue = value match
    case Color.Auto                 => JsonValue.Str("auto")
    case Color.Rgb(rgb, None)       => JsonValue.Str(Color.Rgb(rgb).hex)
    case Color.Rgb(rgb, Some(slot)) =>
      JsonValue.Obj(
        Vector("rgb" -> JsonValue.Str(Color.Rgb(rgb).hex), "theme" -> JsonValue.Str(slot.slot)) ++
          Option.when(slot.tint != 0)("tint" -> JsonValue.num(slot.tint)) ++
          Option.when(slot.shade != 0)("shade" -> JsonValue.num(slot.shade))
      )

  def readColor(value: JsonValue, at: DiagnosticPath): Either[DecodeError, Color] = value match
    case JsonValue.Str("auto") => Right(Color.Auto)
    case JsonValue.Str(hex)    =>
      Color.parseHex(hex).toRight(DecodeError.InvalidValue(s"Not a colour: `$hex`", at))
    case themed: JsonValue.Obj =>
      for
        hex   <- themed.string("rgb", at)
        rgb   <- Color.parseHex(hex).toRight(DecodeError.InvalidValue(s"Not a colour: `$hex`", at))
        slot  <- themed.string("theme", at)
        tint  <- optionalInt(themed, "tint", at)
        shade <- optionalInt(themed, "shade", at)
        theme <- guarded(at)(ThemeColor(slot, tint.getOrElse(0), shade.getOrElse(0)))
      yield Color.Rgb(rgb.value, Some(theme))
    case other => Left(DecodeError.TypeMismatch("colour", JsonValue.kindOf(other), at))

  def colorField(payload: JsonValue.Obj, name: String, at: DiagnosticPath) =
    payload.required(name, at).flatMap(readColor(_, at.field(name)))

  // ---------------------------------------------------------------------------------------
  // Borders and tab stops
  // ---------------------------------------------------------------------------------------

  def border(value: Border): Vector[(String, JsonValue)] = Vector(
    "style" -> JsonValue.Str(name(value.style)),
    "width" -> length(value.width),
    "color" -> color(value.color),
    "space" -> length(value.space)
  )

  def readBorder(payload: JsonValue.Obj, at: DiagnosticPath): Either[DecodeError, Border] =
    for
      style  <- enumField(payload, "style", BorderStyle.values, "a border style")(at)
      width  <- lengthField(payload, "width", at)
      color  <- colorField(payload, "color", at)
      space  <- lengthField(payload, "space", at)
      border <- guarded(at)(Border(style, width, color, space))
    yield border

  def tabStop(stop: TabStop): JsonValue = JsonValue.Obj(
    Vector("position" -> length(stop.position)) ++
      Option.when(stop.align != TabAlign.Start)("align" -> JsonValue.Str(name(stop.align))) ++
      Option.when(stop.leader != TabLeader.Blank)("leader" -> JsonValue.Str(name(stop.leader)))
  )

  def readTabStop(value: JsonValue, at: DiagnosticPath): Either[DecodeError, TabStop] =
    for
      payload  <- value.asObject(at)
      position <- lengthField(payload, "position", at)
      align    <- payload.optionalString("align", at).flatMap {
        case None      => Right(TabAlign.Start)
        case Some(raw) => named(TabAlign.values, "a tab alignment")(raw, at.field("align"))
      }
      leader <- payload.optionalString("leader", at).flatMap {
        case None      => Right(TabLeader.Blank)
        case Some(raw) => named(TabLeader.values, "a tab leader")(raw, at.field("leader"))
      }
    yield TabStop(position, align, leader)
