package ember.editor.json

import ember.editor.core.*

import java.math.{BigDecimal as JBigDecimal, MathContext, RoundingMode}

/** Reading JSON text on the JVM (FX0): a strict JSON parser of this module, with the results that
  * `js.JSON.parse` and the conversion of `src/main/scala-js` give on Scala.js.
  *
  * What "the same" means, point by point:
  *
  *   - The grammar is JSON's (RFC 8259) and nothing more, as for ECMAScript's `JSON.parse`: no
  *     comments, no trailing commas, no leading zeros, no `NaN`; whitespace is space, tab, LF and
  *     CR, and a byte order mark is not whitespace. Any value may stand at the top.
  *   - A number is read to the nearest double, as JavaScript reads it. One too large for a double
  *     becomes infinite, and the conversion refuses it with the same [[DecodeError.InvalidValue]].
  *   - A duplicate key keeps its first position and its last value, and an object's keys come in
  *     JavaScript's order: array indices (`"0"` to `"4294967294"`) ascending, then the others in
  *     the order of their first occurrence.
  *   - The whole text is read before any limit is applied, so a syntax error anywhere wins over a
  *     limit. The limits are then checked in the order of Scala.js's conversion -- depth, then an
  *     array's length or an object's field count, then the members in order -- and the first error
  *     is the one reported, at the same path.
  *
  * Only the text of a [[DecodeError.MalformedJson]] differs: JavaScript engines word their own, and
  * this parser follows V8's wording with the position in the text.
  *
  * Neither the parser nor the check recurses: a text nested millions deep within `maxSourceChars`
  * cannot overflow the thread's stack.
  */
private[json] object JsonTextPlatform:

  /** Parses text whose length [[JsonText.parse]] has already checked. */
  def parse(text: String, limits: DecodeLimits): Either[DecodeError, JsonValue] =
    val raw =
      try Right(new Reader(text).read())
      catch case malformed: Malformed => Left(DecodeError.MalformedJson(malformed.getMessage))
    raw.flatMap(value => firstError(value, limits).toLeft(value))

  /** The limits and the number rule over a parsed value, in the order of Scala.js's conversion: a
    * depth-first walk that checks a value before its members and the members in order.
    */
  private def firstError(root: JsonValue, limits: DecodeLimits): Option[DecodeError] =
    final case class Visit(value: JsonValue, depth: Int, at: DiagnosticPath)
    val pending = new java.util.ArrayDeque[Visit]()
    pending.push(Visit(root, 0, DiagnosticPath.Root))
    var error: Option[DecodeError] = None
    while error.isEmpty && !pending.isEmpty do
      val Visit(value, depth, at) = pending.pop()
      if depth > limits.maxJsonDepth then
        error = Some(DecodeError.LimitExceeded("maxJsonDepth", limits.maxJsonDepth, depth, at))
      else
        value match
          case JsonValue.Num(number) if number.isNaN || number.isInfinite =>
            error = Some(DecodeError.InvalidValue(s"`$number` ist in JSON nicht darstellbar.", at))
          case JsonValue.Arr(items) =>
            if items.length > limits.maxArrayLength then
              error = Some(
                DecodeError.LimitExceeded("maxArrayLength", limits.maxArrayLength, items.length, at)
              )
            else
              var index = items.length - 1
              while index >= 0 do
                pending.push(Visit(items(index), depth + 1, at.index(index)))
                index -= 1
          case JsonValue.Obj(fields) =>
            if fields.length > limits.maxObjectFields then
              error = Some(
                DecodeError
                  .LimitExceeded("maxObjectFields", limits.maxObjectFields, fields.length, at)
              )
            else
              var index = fields.length - 1
              while index >= 0 do
                val (key, member) = fields(index)
                pending.push(Visit(member, depth + 1, at.field(key)))
                index -= 1
          case _ => ()
    error

  /** A number that is not a whole number up to 2^53, written as JavaScript's `Number::toString`
    * writes it (ECMA-262, Number::toString with radix 10), so that [[JsonText.render]] gives the
    * same text on both platforms: the shortest digits that read back as the same double, the
    * closest of them to the value, then plain notation from 1e-6 up to 1e21 and `1.5e-7`, `1e+21`
    * outside. The JVM's own `Double.toString` differs in the notation (`1.5E-7`) and, where one
    * digit would do, sometimes keeps two (`4.9E-324` for `5e-324`).
    */
  def formatNumber(value: Double): String =
    if value.isNaN then "NaN"
    else if value.isInfinite then if value > 0 then "Infinity" else "-Infinity"
    else if value == 0d then "0"
    else
      val (digits, n) = shortestDigits(math.abs(value))
      val k           = digits.length
      val body        =
        if k <= n && n <= 21 then digits + "0" * (n - k)
        else if 0 < n && n <= 21 then digits.substring(0, n) + "." + digits.substring(n)
        else if -6 < n && n <= 0 then "0." + "0" * -n + digits
        else
          val exponent = n - 1
          val suffix   = (if exponent < 0 then "e-" else "e+") + math.abs(exponent)
          if k == 1 then digits + suffix
          else digits.substring(0, 1) + "." + digits.substring(1) + suffix
      if value < 0 then "-" + body else body

  /** The digits `s` (no trailing zero) and the exponent `n` with `value == 0.s * 10^n`, for the
    * fewest digits that read back as `value`; of two such, the closer one, and of two equally
    * close, the even one. Every double reads back from 17 digits, so the search ends.
    */
  private def shortestDigits(value: Double): (String, Int) =
    val exact               = new JBigDecimal(value)
    var digitCount          = 1
    var chosen: JBigDecimal = null
    while chosen == null do
      val below   = exact.round(new MathContext(digitCount, RoundingMode.FLOOR))
      val above   = exact.round(new MathContext(digitCount, RoundingMode.CEILING))
      val belowOk = readsBackAs(below, value)
      val aboveOk = readsBackAs(above, value)
      chosen =
        if belowOk && aboveOk then closer(below, above, exact)
        else if belowOk then below
        else if aboveOk then above
        else null
      digitCount += 1
    val stripped = chosen.stripTrailingZeros()
    val digits   = stripped.unscaledValue().toString
    (digits, digits.length - stripped.scale())

  private def readsBackAs(decimal: JBigDecimal, value: Double): Boolean =
    java.lang.Double.parseDouble(decimal.toString) == value

  private def closer(below: JBigDecimal, above: JBigDecimal, exact: JBigDecimal): JBigDecimal =
    exact.subtract(below).compareTo(above.subtract(exact)) match
      case order if order < 0 => below
      case order if order > 0 => above
      case _                  => if below.unscaledValue().testBit(0) then above else below

  /** A syntax error. Thrown inside the reader only, and without a stack trace: it is a value. */
  private final class Malformed(message: String)
      extends RuntimeException(message, null, false, false)

  /** An open array or object while the reader is inside it. */
  private sealed trait Container

  /** Holds a single member without a builder: deeply nested text is mostly arrays of one. */
  private final class ArrayContainer extends Container:
    private var single: JsonValue | Null                                                    = null
    private var many: scala.collection.mutable.Builder[JsonValue, Vector[JsonValue]] | Null = null

    def add(value: JsonValue): Unit =
      if many != null then many.nn += value
      else if single == null then single = value
      else
        val builder = Vector.newBuilder[JsonValue]
        builder += single.nn
        builder += value
        many = builder

    def result: Vector[JsonValue] =
      if many != null then many.nn.result()
      else if single != null then Vector(single.nn)
      else Vector.empty

  private final class ObjectContainer extends Container:
    /** A `put` of a present key keeps the key's place and replaces its value, as JavaScript does.
      */
    private val fields = new java.util.LinkedHashMap[String, JsonValue]()

    var key: String = ""

    def put(value: JsonValue): Unit = fields.put(key, value): Unit

    /** JavaScript's own key order: array indices ascending, then the rest as first written. */
    def result: JsonValue.Obj =
      val indices = Vector.newBuilder[(Long, (String, JsonValue))]
      val others  = Vector.newBuilder[(String, JsonValue)]
      fields.forEach { (name, value) =>
        arrayIndex(name) match
          case Some(index) => indices += index -> (name -> value)
          case None        => others += name   -> value
      }
      JsonValue.Obj(indices.result().sortBy(_._1).map(_._2) ++ others.result())

  /** A key that is an array index in ECMAScript's sense: the canonical decimal form of an integer
    * from 0 to 2^32 - 2.
    */
  private def arrayIndex(name: String): Option[Long] =
    val canonical =
      name.nonEmpty && name.length <= 10 && name.forall(c => c >= '0' && c <= '9') &&
        (name.length == 1 || name.charAt(0) != '0')
    if !canonical then None
    else
      val index = name.toLong
      if index <= 4294967294L then Some(index) else None

  private final class Reader(text: String):

    private var position = 0
    private val length   = text.length

    def read(): JsonValue =
      val open              = new java.util.ArrayDeque[Container]()
      var result: JsonValue = null
      skipWhitespace()
      while result == null do
        var value = readValueStart(open)
        // A complete value goes to its container; a closed container is a complete value too.
        var nextValue = false
        while value != null && !nextValue do
          skipWhitespace()
          if open.isEmpty then
            if position < length then
              fail(s"Unexpected non-whitespace character after JSON at position $position")
            result = value
            value = null
          else
            open.peek() match
              case array: ArrayContainer =>
                array.add(value)
                current() match
                  case ',' =>
                    position += 1
                    skipWhitespace()
                    nextValue = true
                  case ']' =>
                    position += 1
                    open.pop()
                    value = JsonValue.Arr(array.result)
                  case other => fail(unexpected(other))
              case obj: ObjectContainer =>
                obj.put(value)
                current() match
                  case ',' =>
                    position += 1
                    skipWhitespace()
                    obj.key = readKey()
                    nextValue = true
                  case '}' =>
                    position += 1
                    open.pop()
                    value = obj.result
                  case other => fail(unexpected(other))
      result

    /** Reads a scalar and returns it, or opens a container and returns `null` (the container's
      * first member comes next), or returns an empty container.
      */
    private def readValueStart(open: java.util.ArrayDeque[Container]): JsonValue =
      current() match
        case '{' =>
          position += 1
          skipWhitespace()
          if position < length && text.charAt(position) == '}' then
            position += 1
            JsonValue.Obj(Vector.empty)
          else
            val obj = new ObjectContainer
            obj.key = readKey()
            open.push(obj)
            null
        case '[' =>
          position += 1
          skipWhitespace()
          if position < length && text.charAt(position) == ']' then
            position += 1
            JsonValue.Arr(Vector.empty)
          else
            open.push(new ArrayContainer)
            null
        case '"'                                     => JsonValue.Str(readString())
        case 't'                                     => literal("true", JsonValue.Bool(true))
        case 'f'                                     => literal("false", JsonValue.Bool(false))
        case 'n'                                     => literal("null", JsonValue.Null)
        case c if c == '-' || (c >= '0' && c <= '9') => JsonValue.Num(readNumber())
        case other                                   => fail(unexpected(other))

    /** A member's name and its colon; leaves the position at the member's value. */
    private def readKey(): String =
      if current() != '"' then fail(unexpected(text.charAt(position)))
      val key = readString()
      skipWhitespace()
      if current() != ':' then fail(unexpected(text.charAt(position)))
      position += 1
      skipWhitespace()
      key

    private def readString(): String =
      val start                                   = position + 1
      var index                                   = start
      var chunk                                   = start
      var builder: java.lang.StringBuilder | Null = null
      var result: String | Null                   = null
      while result == null do
        if index >= length then fail(s"Unterminated string in JSON at position $index")
        val c = text.charAt(index)
        if c == '"' then
          result =
            if builder == null then text.substring(start, index)
            else builder.nn.append(text, chunk, index).toString
          position = index + 1
        else if c == '\\' then
          val out =
            if builder == null then new java.lang.StringBuilder else builder.nn
          builder = out
          out.append(text, chunk, index)
          index += 1
          if index >= length then fail(s"Unterminated string in JSON at position $index")
          text.charAt(index) match
            case '"'  => out.append('"')
            case '\\' => out.append('\\')
            case '/'  => out.append('/')
            case 'b'  => out.append('\b')
            case 'f'  => out.append('\f')
            case 'n'  => out.append('\n')
            case 'r'  => out.append('\r')
            case 't'  => out.append('\t')
            case 'u'  =>
              out.append(hexUnit(index + 1))
              index += 4
            case _ => fail(s"Bad escaped character in JSON at position $index")
          index += 1
          chunk = index
        else if c < ' ' then
          fail(s"Bad control character in string literal in JSON at position $index")
        else index += 1
      result.nn

    private def hexUnit(from: Int): Char =
      if from + 4 > length then fail(s"Bad Unicode escape in JSON at position ${from - 2}")
      var unit  = 0
      var index = from
      while index < from + 4 do
        val digit = Character.digit(text.charAt(index), 16)
        if digit < 0 then fail(s"Bad Unicode escape in JSON at position ${from - 2}")
        unit = unit * 16 + digit
        index += 1
      unit.toChar

    private def readNumber(): Double =
      val start = position
      if text.charAt(position) == '-' then position += 1
      if !digitAt(position) then fail(s"No number after minus sign in JSON at position $position")
      if text.charAt(position) == '0' then position += 1
      else skipDigits()
      if position < length && text.charAt(position) == '.' then
        position += 1
        if !digitAt(position) then
          fail(s"Unterminated fractional number in JSON at position $position")
        skipDigits()
      if position < length && (text.charAt(position) == 'e' || text.charAt(position) == 'E') then
        position += 1
        if position < length && (text.charAt(position) == '+' || text.charAt(position) == '-') then
          position += 1
        if !digitAt(position) then
          fail(s"Exponent part is missing a number in JSON at position $position")
        skipDigits()
      // The text is JSON's number grammar and nothing else here: Java's reading of it is the
      // nearest double, an overflow is infinite and an underflow zero, as in JavaScript.
      java.lang.Double.parseDouble(text.substring(start, position))

    private def literal(word: String, value: JsonValue): JsonValue =
      var index = 0
      while index < word.length do
        if position + index >= length then fail("Unexpected end of JSON input")
        val c = text.charAt(position + index)
        if c != word.charAt(index) then
          position += index
          fail(unexpected(c))
        index += 1
      position += word.length
      value

    private def digitAt(index: Int): Boolean =
      index < length && text.charAt(index) >= '0' && text.charAt(index) <= '9'

    private def skipDigits(): Unit =
      while digitAt(position) do position += 1

    private def skipWhitespace(): Unit =
      while position < length && isWhitespace(text.charAt(position)) do position += 1

    private def isWhitespace(c: Char): Boolean = c == ' ' || c == '\t' || c == '\n' || c == '\r'

    /** The character at the position; the end of the text is an error wherever a character is due.
      */
    private def current(): Char =
      if position >= length then fail("Unexpected end of JSON input")
      text.charAt(position)

    private def unexpected(c: Char): String =
      if c < ' ' || c == ' ' || c == ' ' then
        f"Unexpected character U+${c.toInt}%04X in JSON at position $position"
      else s"Unexpected token '$c' in JSON at position $position"

    private def fail(message: String): Nothing = throw new Malformed(message)
