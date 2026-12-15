package ember.editor.json

import ember.editor.core.*

import scala.scalajs.js

/** Reading JSON text on Scala.js: `js.JSON.parse`, then the value converted into [[JsonValue]]
  * under the [[DecodeLimits]].
  *
  * Hier und nur hier steht `js.JSON`. Alles darueber arbeitet auf dem ADT.
  *
  * FX0: this was `JsonText`'s own code in 2.0 and is unchanged. The JVM has a parser of its own
  * with the same results (`src/main/scala-jvm`); [[JsonText]] calls whichever is linked.
  */
private[json] object JsonTextPlatform:

  /** Parses text whose length [[JsonText.parse]] has already checked. */
  def parse(text: String, limits: DecodeLimits): Either[DecodeError, JsonValue] =
    val raw =
      try Right(js.JSON.parse(text))
      catch case error: Throwable => Left(DecodeError.MalformedJson(describe(error)))
    raw.flatMap(convert(_, 0, limits, DiagnosticPath.Root))

  /** A number that is not a whole number up to 2^53: JavaScript's own `Number::toString`. */
  def formatNumber(value: Double): String = value.toString

  private def describe(error: Throwable): String =
    Option(error.getMessage).filter(_.nonEmpty).getOrElse(error.getClass.getSimpleName)

  private def convert(
      raw: js.Any,
      depth: Int,
      limits: DecodeLimits,
      at: DiagnosticPath
  ): Either[DecodeError, JsonValue] =
    if depth > limits.maxJsonDepth then
      Left(DecodeError.LimitExceeded("maxJsonDepth", limits.maxJsonDepth, depth, at))
    else if raw == null then Right(JsonValue.Null)
    else
      js.typeOf(raw) match
        case "boolean" => Right(JsonValue.Bool(raw.asInstanceOf[Boolean]))
        case "string"  => Right(JsonValue.Str(raw.asInstanceOf[String]))
        case "number"  =>
          val number = raw.asInstanceOf[Double]
          // JSON kennt weder NaN noch Unendlich. `js.JSON.parse` erzeugt sie nicht -- die
          // Pruefung steht hier, weil dieselbe Funktion spaeter auch fremde js.Any-Werte
          // konvertieren koennte und ein NaN im Dokument nicht mehr serialisierbar waere.
          if number.isNaN || number.isInfinite then
            Left(DecodeError.InvalidValue(s"`$number` ist in JSON nicht darstellbar.", at))
          else Right(JsonValue.Num(number))
        case "object" =>
          if js.Array.isArray(raw) then
            convertArray(raw.asInstanceOf[js.Array[js.Any]], depth, limits, at)
          else convertObject(raw.asInstanceOf[js.Object], depth, limits, at)
        case other =>
          Left(DecodeError.InvalidValue(s"Unerwarteter JavaScript-Typ `$other`.", at))

  private def convertArray(
      raw: js.Array[js.Any],
      depth: Int,
      limits: DecodeLimits,
      at: DiagnosticPath
  ): Either[DecodeError, JsonValue] =
    if raw.length > limits.maxArrayLength then
      Left(DecodeError.LimitExceeded("maxArrayLength", limits.maxArrayLength, raw.length, at))
    else
      JsonText
        .collect(raw.indices) { index =>
          convert(raw(index), depth + 1, limits, at.index(index))
        }
        .map(JsonValue.Arr(_))

  private def convertObject(
      raw: js.Object,
      depth: Int,
      limits: DecodeLimits,
      at: DiagnosticPath
  ): Either[DecodeError, JsonValue] =
    val keys = js.Object.keys(raw)
    if keys.length > limits.maxObjectFields then
      Left(DecodeError.LimitExceeded("maxObjectFields", limits.maxObjectFields, keys.length, at))
    else
      val dynamic = raw.asInstanceOf[js.Dynamic]
      JsonText
        .collect(keys.toVector) { key =>
          convert(dynamic.selectDynamic(key), depth + 1, limits, at.field(key))
            .map(key -> _)
        }
        .map(JsonValue.Obj(_))
