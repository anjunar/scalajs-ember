package ember.editor.json

import ember.editor.core.*
import org.scalatest.Inside
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** `JsonText` at the platform boundary (FX0), on both rows.
  *
  * On Scala.js the expected values are what `js.JSON.parse` and JavaScript's `Number::toString`
  * give; the JVM row reads and writes with a parser of its own, and the same suite holds it to
  * those results: the grammar, the reading of numbers, the rule for duplicate keys and the key
  * order, the precedence of syntax errors over limits, and the form of a written number.
  */
final class JsonTextSpec extends AnyFlatSpec with Matchers with Inside {

  private def parsed(text: String, limits: DecodeLimits = DecodeLimits.default): JsonValue =
    JsonText.parse(text, limits) match
      case Right(value) => value
      case Left(error)  => fail(s"`$text` did not parse: $error")

  private def failure(text: String, limits: DecodeLimits = DecodeLimits.default): DecodeError =
    JsonText.parse(text, limits) match
      case Left(error)  => error
      case Right(value) => fail(s"`$text` parsed to $value")

  private def keys(value: JsonValue): Vector[String] = value match
    case JsonValue.Obj(fields) => fields.map(_._1)
    case other                 => fail(s"not an object: $other")

  "Parsing" should "accept every kind of value at the top" in {
    parsed("null") shouldBe JsonValue.Null
    parsed("true") shouldBe JsonValue.Bool(true)
    parsed("false") shouldBe JsonValue.Bool(false)
    parsed("0") shouldBe JsonValue.Num(0)
    parsed("\"text\"") shouldBe JsonValue.Str("text")
    parsed("[]") shouldBe JsonValue.Arr(Vector.empty)
    parsed("{}") shouldBe JsonValue.Obj(Vector.empty)
  }

  it should "take JSON's four whitespace characters around and between tokens" in {
    parsed(" \t\r\n{ \"a\" :\n[ 1 ,\t2 ] }\r\n ") shouldBe
      JsonValue.obj("a" -> JsonValue.Arr(Vector(JsonValue.Num(1), JsonValue.Num(2))))
  }

  it should "read strings with every escape" in {
    parsed("\"\\\" \\\\ \\/ \\b \\f \\n \\r \\t \\u00e9 \\u20AC\"") shouldBe
      JsonValue.Str("\" \\ / \b \f \n \r \t \u00e9 \u20ac")
  }

  it should "keep a lone surrogate written as an escape and raw line separators" in {
    parsed("\"\\ud800\"") shouldBe JsonValue.Str("\ud800")
    parsed("\"a\u2028b\u2029c\"") shouldBe JsonValue.Str("a\u2028b\u2029c")
  }

  it should "read numbers to the nearest double" in {
    parsed("-0") shouldBe JsonValue.Num(-0.0)
    parsed("1.5") shouldBe JsonValue.Num(1.5)
    parsed("-12.5e-3") shouldBe JsonValue.Num(-0.0125)
    parsed("1E2") shouldBe JsonValue.Num(100)
    parsed("1e+2") shouldBe JsonValue.Num(100)
    parsed("0.1") shouldBe JsonValue.Num(0.1)
    parsed("9007199254740993") shouldBe JsonValue.Num(9007199254740992d)
    parsed("1e-400") shouldBe JsonValue.Num(0)
    parsed("4.9e-324") shouldBe JsonValue.Num(java.lang.Double.MIN_VALUE)
    parsed("17976931348623157e292") shouldBe JsonValue.Num(Double.MaxValue)
  }

  it should "refuse a number too large for a double as not representable" in {
    inside(failure("[1e400]")) { case error: DecodeError.InvalidValue =>
      error.path shouldBe DiagnosticPath.Root.index(0)
      error.message should include("Infinity")
    }
    inside(failure("-1e400")) { case error: DecodeError.InvalidValue =>
      error.message should include("-Infinity")
    }
  }

  it should "refuse everything outside JSON's grammar" in {
    val invalid = Vector(
      "",
      " ",
      "\ufeff{}",
      "nul",
      "True",
      "undefined",
      "NaN",
      "Infinity",
      "'a'",
      "\"a",
      "\"a\nb\"",
      "\"\\x\"",
      "\"\\u12\"",
      "\"\\u12G4\"",
      "01",
      "-",
      "-a",
      "+1",
      ".5",
      "1.",
      "1.e3",
      "1e",
      "1e+",
      "0x10",
      "[1,]",
      "[,1]",
      "[1 2]",
      "{\"a\":1,}",
      "{,}",
      "{a:1}",
      "{\"a\" 1}",
      "{\"a\":}",
      "{1:2}",
      "[",
      "{",
      "{\"a\":1",
      "1 2",
      "[] []",
      "/* c */ 1",
      "1 // c"
    )
    invalid.foreach { text =>
      withClue(s"`$text`: ") {
        failure(text) shouldBe a[DecodeError.MalformedJson]
      }
    }
  }

  "A duplicate key" should "keep its first place and its last value" in {
    parsed("""{"a":1,"b":2,"a":3}""") shouldBe
      JsonValue.obj("a" -> JsonValue.Num(3), "b" -> JsonValue.Num(2))
  }

  it should "count once against maxObjectFields" in {
    parsed("""{"a":1,"a":2}""", DecodeLimits(maxObjectFields = 1)) shouldBe
      JsonValue.obj("a" -> JsonValue.Num(2))
  }

  "An object's keys" should "come in JavaScript's order: array indices ascending, then as written" in {
    keys(parsed("""{"b":0,"2":0,"a":0,"10":0,"1":0,"01":0,"-1":0,"1.5":0}""")) shouldBe
      Vector("1", "2", "10", "b", "a", "01", "-1", "1.5")
  }

  it should "treat 4294967294 as the last array index and 4294967295 as a name" in {
    keys(parsed("""{"x":0,"4294967295":0,"4294967294":0,"0":0}""")) shouldBe
      Vector("0", "4294967294", "x", "4294967295")
  }

  it should "keep `__proto__` as an ordinary key" in {
    parsed("""{"__proto__":{"a":1},"b":2}""") shouldBe
      JsonValue.obj("__proto__" -> JsonValue.obj("a" -> JsonValue.Num(1)), "b" -> JsonValue.Num(2))
  }

  "The limits" should "come after the whole text is read" in {
    val deep = "[" * 100 + "]" * 100
    failure(deep + " x", DecodeLimits(maxJsonDepth = 8)) shouldBe a[DecodeError.MalformedJson]
    failure("[1,2,3] x", DecodeLimits(maxArrayLength = 2)) shouldBe a[DecodeError.MalformedJson]
  }

  it should "be checked depth first, a container before its members" in {
    val limits = DecodeLimits(maxArrayLength = 2, maxObjectFields = 2, maxJsonDepth = 3)

    inside(failure("""{"a":[1,2,3],"b":[[[[1]]]]}""", limits)) {
      case error: DecodeError.LimitExceeded =>
        error.limit shouldBe "maxArrayLength"
        error.path shouldBe DiagnosticPath.Root.field("a")
    }
    inside(failure("""{"a":[[[[1]]]],"b":[1,2,3]}""", limits)) {
      case error: DecodeError.LimitExceeded =>
        error.limit shouldBe "maxJsonDepth"
        error.found shouldBe 4
        error.path shouldBe DiagnosticPath.Root.field("a").index(0).index(0).index(0)
    }
    inside(failure("""{"a":1,"b":2,"c":[1,2,3]}""", limits)) {
      case error: DecodeError.LimitExceeded =>
        error.limit shouldBe "maxObjectFields"
        error.path shouldBe DiagnosticPath.Root
    }
  }

  it should "report a number out of range in the order of the walk" in {
    inside(failure("""[[1e999],[1,2,3]]""", DecodeLimits(maxArrayLength = 2))) {
      case error: DecodeError.InvalidValue =>
        error.path shouldBe DiagnosticPath.Root.index(0).index(0)
    }
  }

  it should "stop a deeply nested text at maxJsonDepth" in {
    val depth = 100000
    val deep  = "[" * depth + "]" * depth
    inside(failure(deep)) { case error: DecodeError.LimitExceeded =>
      error.limit shouldBe "maxJsonDepth"
    }
  }

  "Rendering" should "write numbers as JavaScript does" in {
    val expected = Vector(
      0d                         -> "0",
      -0d                        -> "0",
      1.5                        -> "1.5",
      -1.5                       -> "-1.5",
      0.1                        -> "0.1",
      0.3                        -> "0.3",
      (2d / 3)                   -> "0.6666666666666666",
      100.5                      -> "100.5",
      4.35                       -> "4.35",
      123.456                    -> "123.456",
      0.000001                   -> "0.000001",
      0.0000012                  -> "0.0000012",
      1e-7                       -> "1e-7",
      1.5e-7                     -> "1.5e-7",
      -2.5e-9                    -> "-2.5e-9",
      9007199254740992d          -> "9007199254740992",
      9007199254740994d          -> "9007199254740994",
      1e16                       -> "10000000000000000",
      1.2345e20                  -> "123450000000000000000",
      1e21                       -> "1e+21",
      1.2345e21                  -> "1.2345e+21",
      -1e300                     -> "-1e+300",
      Double.MaxValue            -> "1.7976931348623157e+308",
      java.lang.Double.MIN_VALUE -> "5e-324",
      2.2250738585072014e-308    -> "2.2250738585072014e-308",
      123456789.12345679         -> "123456789.12345679"
    )
    expected.foreach { (number, text) =>
      withClue(s"$number: ") {
        JsonText.render(JsonValue.Num(number)) shouldBe text
      }
    }
  }

  it should "read back what it wrote" in {
    val value = JsonValue.obj(
      "text"   -> JsonValue.Str("</script> & \u2028 \u0001 \"quoted\" \\"),
      "items"  -> JsonValue.Arr(Vector(JsonValue.Num(1.5e-7), JsonValue.Num(1e21), JsonValue.Null)),
      "nested" -> JsonValue.obj("flag" -> JsonValue.Bool(false))
    )
    parsed(JsonText.render(value)) shouldBe value
    parsed(JsonText.renderPretty(value)) shouldBe value
  }
}
