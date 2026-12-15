package ember.editor.core

import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** Lengths in EMU (docs/WORD-LEVEL-PLAN.md, 5.3.3 and D-WL3). */
final class LengthSpec extends AnyFlatSpec with Matchers:

  "A length" should "take every unit of DOCX, CSS and JavaFX exactly" in {
    Length.points(1).toEmu shouldBe 12700
    Length.pixels(1).toEmu shouldBe 9525
    Length.millimetres(1).toEmu shouldBe 36000
    Length.twips(1).toEmu shouldBe 635
    Length.twips(20) shouldBe Length.points(1)
    Length.pixels(96) shouldBe Length.emu(Length.PerInch)
    Length.points(72) shouldBe Length.pixels(96)
  }

  it should "compare and add as an integer, and may be negative" in {
    val indent = Length.points(36)
    (indent - Length.points(54)).isNegative shouldBe true
    -indent shouldBe Length.points(-36)
    (indent + Length.zero) shouldBe indent
    Vector(Length.points(2), Length.points(1)).sorted shouldBe Vector(
      Length.points(1),
      Length.points(2)
    )
  }

  it should "refuse a whole count that does not fit" in {
    an[EditorContractViolation] should be thrownBy Length.millimetres(60000)
  }

  it should "take a fractional count rounded to the nearest EMU, or nothing when it does not fit" in {
    Length.ofUnits(12.5, Length.PerPoint) shouldBe Some(Length.emu(158750))
    Length.ofUnits(1.0 / 3, Length.PerPoint).map(_.toEmu) shouldBe Some(4233)
    Length.ofUnits(1e12, Length.PerPoint) shouldBe None
    Length.ofUnits(Double.NaN, Length.PerPoint) shouldBe None
  }

  it should "write its points with the same digits on every platform" in {
    Length.points(12).pointsText shouldBe "12"
    Length.ofUnits(12.5, Length.PerPoint).get.pointsText shouldBe "12.5"
    Length.ofUnits(0.25, Length.PerPoint).get.pointsText shouldBe "0.25"
    Length.ofUnits(-0.05, Length.PerPoint).get.pointsText shouldBe "-0.05"
    Length.pixels(1).pointsText shouldBe "0.75"
    Length.zero.pointsText shouldBe "0"
  }
