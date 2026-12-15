package ember.editor.format

import ember.editor.core.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** Where a tab goes, by Word's rule: the next custom stop, then the default stops behind the last
  * one; and how far it advances for each kind of stop.
  */
final class TabLayoutSpec extends AnyFlatSpec with Matchers:

  private def pt(value: Int): Length = Length.points(value)

  // Points as the unit: the numbers below read as the positions in the dialog.
  private def unit(length: Length): Double = length.toEmu.toDouble / Length.PerPoint

  private val interval = unit(TabLayout.DefaultInterval)

  private def target(stops: Vector[TabStop], from: Double) =
    TabLayout.target(stops, from, unit, interval)

  "A tab" should "go to the next custom stop behind the place it starts at" in {
    val stops = Vector(TabStop(pt(100)), TabStop(pt(200), TabAlign.End, TabLeader.Dots))
    target(stops, 10) shouldBe TabLayout.Target(100, TabAlign.Start, TabLeader.Blank)
    target(stops, 100) shouldBe TabLayout.Target(200, TabAlign.End, TabLeader.Dots)
    target(stops, 99.99) shouldBe TabLayout.Target(200, TabAlign.End, TabLeader.Dots)
    target(stops, 99.9) shouldBe TabLayout.Target(100, TabAlign.Start, TabLeader.Blank)
  }

  it should "go to the default stops only behind the last custom one, counted from the margin" in {
    val stops = Vector(TabStop(pt(100)))
    target(Vector.empty, 0) shouldBe TabLayout.Target(36, TabAlign.Start, TabLeader.Blank)
    target(Vector.empty, 36) shouldBe TabLayout.Target(72, TabAlign.Start, TabLeader.Blank)
    target(Vector.empty, 50) shouldBe TabLayout.Target(72, TabAlign.Start, TabLeader.Blank)
    // 36 and 72 are cleared by the stop at 100; 108 is the first default behind it.
    target(stops, 100) shouldBe TabLayout.Target(108, TabAlign.Start, TabLeader.Blank)
    target(stops, 110) shouldBe TabLayout.Target(144, TabAlign.Start, TabLeader.Blank)
  }

  it should "pass over a bar stop" in {
    val stops = Vector(TabStop(pt(50), TabAlign.Bar), TabStop(pt(150)))
    target(stops, 10) shouldBe TabLayout.Target(150, TabAlign.Start, TabLeader.Blank)
    target(Vector(TabStop(pt(50), TabAlign.Bar)), 10).position shouldBe 72.0
  }

  it should "advance to a start stop, and line text up at an end, centre and decimal stop" in {
    val at = TabLayout.Target(200, TabAlign.Start, TabLeader.Blank)
    TabLayout.advance(at, 50, 30, None) shouldBe 150.0
    TabLayout.advance(at.copy(align = TabAlign.End), 50, 30, None) shouldBe 120.0
    TabLayout.advance(at.copy(align = TabAlign.Center), 50, 30, None) shouldBe 135.0
    TabLayout.advance(at.copy(align = TabAlign.Decimal), 50, 30, Some(12)) shouldBe 138.0
    TabLayout.advance(at.copy(align = TabAlign.Decimal), 50, 30, None) shouldBe 120.0
    TabLayout.advance(at.copy(align = TabAlign.Number), 50, 30, None) shouldBe 150.0
  }

  it should "not advance backwards when the text does not fit before its stop" in {
    val end = TabLayout.Target(100, TabAlign.End, TabLeader.Blank)
    TabLayout.advance(end, 80, 40, None) shouldBe 0.0
  }

  "The decimal separator" should "be the first full stop or comma" in {
    TabLayout.decimalIn("12.50") shouldBe Some(2)
    TabLayout.decimalIn("1,5") shouldBe Some(1)
    TabLayout.decimalIn("100") shouldBe None
  }
