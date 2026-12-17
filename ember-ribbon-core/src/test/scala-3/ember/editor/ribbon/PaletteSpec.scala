package ember.editor.ribbon

import org.scalatest.funsuite.AnyFunSuite

/** The swatches of the design (docs/RIBBON-PLAN.md, 10.3) and the symbols (10.4). */
final class PaletteSpec extends AnyFunSuite:

  private def row(index: Int) = Palette.rows(index).map(_.rgb)

  test("eight hues in five tints, the colours of the design") {
    assert(Palette.rows.map(_.size) == Vector.fill(5)(8))
    assert(
      row(0) == Vector(0x2c302d, 0xaf491f, 0xb7791f, 0x5b7a3a, 0x2f7f79, 0x2f5f9e, 0x7a4a8c,
        0x747b72)
    )
    assert(row(1).take(4) == Vector(0x808381, 0xcf9279, 0xd4af79, 0x9daf89))
    assert(row(2)(1) == 0xdfb6a5)
    assert(row(3)(1) == 0xefdbd2)
    assert(row(4)(0) == 0x1f2220)
    val all = Palette.rows.flatten
    assert(all.map(_.rgb).distinct.size == 40)
    assert(
      Palette
        .find(0xcf9279)
        .contains(PaletteColour(0xcf9279, "colour-clay", Some("tint-lighter-40")))
    )
    assert(Palette.find(0x123456).isEmpty)
  }

  test("a colour is named by its hue and tint, by Word's name, or by its digits") {
    def name(rgb: Int) = Palette.name(rgb, key => key.stripPrefix("colour-"))
    assert(name(0xaf491f) == "clay")
    assert(name(0xcf9279) == "clay, tint-lighter-40")
    assert(name(0xffff00) == "yellow")
    assert(name(0x00c0fe) == "#00c0fe")
  }

  test("a mark on a colour is dark on a light one") {
    assert(Palette.isLight(0xffff00) && Palette.isLight(0xefdbd2))
    assert(!Palette.isLight(0x2c302d) && !Palette.isLight(0xaf491f))
  }

  test("about eighty symbols, each once") {
    assert(Symbols.all.distinct.size == Symbols.all.size)
    assert(Symbols.all.size >= 75 && Symbols.all.size <= 90)
    Vector(
      "€",
      "§",
      "©",
      "®",
      "™",
      "°",
      "±",
      "×",
      "÷",
      "µ",
      "…",
      "–",
      "—",
      "→",
      "≤",
      "½",
      "α",
      "Ω",
      "∑"
    )
      .foreach(symbol => assert(Symbols.all.contains(symbol), symbol))
    assert(Symbols.start.forall(Symbols.all.contains))
    assert(Symbols.all.forall(_.codePointCount(0, 1) == 1))
  }
