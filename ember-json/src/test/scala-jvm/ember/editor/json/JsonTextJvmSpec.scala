package ember.editor.json

import ember.editor.core.*
import org.scalatest.Inside
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** The JVM's own reading and writing of JSON text (FX0), where Scala.js has `js.JSON` and
  * JavaScript's number formatting. `JsonTextSpec` holds both rows to the same results; this suite
  * covers what only the JVM's code can get wrong: its stack, its error texts and its number
  * formatting over many values.
  */
final class JsonTextJvmSpec extends AnyFlatSpec with Matchers with Inside {

  "The JVM's parser" should "not overflow the stack on a text nested a million deep" in {
    // A recursive parser fails some ten thousand levels down; this one keeps its own stack.
    val depth = 1000000
    val deep  = "[" * depth + "]" * depth
    inside(JsonText.parse(deep, DecodeLimits.default)) {
      case Left(error: DecodeError.LimitExceeded) =>
        error.limit shouldBe "maxJsonDepth"
        error.found shouldBe DecodeLimits.default.maxJsonDepth + 1
    }
  }

  it should "check a deep value without recursing when the depth limit allows it" in {
    val depth = 1000000
    val deep  = "[" * depth + "1" + "]" * depth
    JsonText.parse(deep, DecodeLimits(maxJsonDepth = Int.MaxValue)).isRight shouldBe true
  }

  it should "name the position of a syntax error" in {
    inside(JsonText.parse("""{"a":}""", DecodeLimits.default)) {
      case Left(DecodeError.MalformedJson(reason)) =>
        reason shouldBe "Unexpected token '}' in JSON at position 5"
    }
    inside(JsonText.parse("""[1,2""", DecodeLimits.default)) {
      case Left(DecodeError.MalformedJson(reason)) => reason shouldBe "Unexpected end of JSON input"
    }
    inside(JsonText.parse("01", DecodeLimits.default)) {
      case Left(DecodeError.MalformedJson(reason)) =>
        reason shouldBe "Unexpected non-whitespace character after JSON at position 1"
    }
    inside(JsonText.parse("\"a\u0001\"", DecodeLimits.default)) {
      case Left(DecodeError.MalformedJson(reason)) => reason should include("position 2")
    }
  }

  it should "read an enormous exponent as infinity or zero, as JavaScript does" in {
    inside(JsonText.parse("1e99999999999999999999", DecodeLimits.default)) {
      case Left(error: DecodeError.InvalidValue) => error.message should include("Infinity")
    }
    JsonText.parse("1e-99999999999999999999", DecodeLimits.default) shouldBe Right(JsonValue.Num(0))
  }

  "The JVM's number formatting" should "read back as the same double, in as few digits as Java needs" in {
    val random = new scala.util.Random(20261215L)
    val values =
      Iterator
        .continually(java.lang.Double.longBitsToDouble(random.nextLong()))
        .filter { value =>
          !value.isNaN && !value.isInfinite
        }
        .take(100000)
        .toVector ++
        Iterator
          .continually(random.nextDouble() * math.pow(10, random.nextInt(40) - 20))
          .take(100000)

    values.foreach { value =>
      val text = JsonTextPlatform.formatNumber(value)
      withClue(s"$value as `$text`: ") {
        java.lang.Double.parseDouble(text) shouldBe value
        text should not include "E"
        significantDigits(text) should be <= significantDigits(java.lang.Double.toString(value))
      }
    }
  }

  it should "choose one digit where one reads back, where Java keeps two" in {
    java.lang.Double.toString(java.lang.Double.MIN_VALUE) shouldBe "4.9E-324"
    JsonTextPlatform.formatNumber(java.lang.Double.MIN_VALUE) shouldBe "5e-324"
    JsonTextPlatform.formatNumber(2 * java.lang.Double.MIN_VALUE) shouldBe "1e-323"
  }

  it should "switch to exponential notation exactly where JavaScript does" in {
    JsonTextPlatform.formatNumber(1e20) shouldBe "100000000000000000000"
    JsonTextPlatform.formatNumber(1e21) shouldBe "1e+21"
    JsonTextPlatform.formatNumber(9.999999999999999e20) shouldBe "999999999999999900000"
    JsonTextPlatform.formatNumber(1e-6) shouldBe "0.000001"
    JsonTextPlatform.formatNumber(9.99e-7) shouldBe "9.99e-7"
  }

  private def significantDigits(text: String): Int =
    val mantissa = text.takeWhile(c => c != 'e' && c != 'E').filter(_.isDigit).dropWhile(_ == '0')
    mantissa.reverse.dropWhile(_ == '0').length max 1
}
