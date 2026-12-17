package ember.editor.ribbon

import org.scalatest.funsuite.AnyFunSuite

/** What a ribbon remembers and how it is stored (docs/RIBBON-PLAN.md, 5.5). */
final class RibbonStateSpec extends AnyFunSuite:

  test("a state reads back as it was written") {
    val states = Vector(
      new RibbonState(),
      new RibbonState(Some("insert"), collapsed = true, RibbonMode.SingleLine),
      new RibbonState(Some("my,tab=1\n2%"))
        .withColour("text-color", 0xaf491f)
        .withColour("text-color", 0x2f5f9e)
        .withColour("highlight", 0xffff00, listed = false)
        .withSymbol("€")
        .withSymbol("„")
        .withSymbol(",")
    )
    states.foreach { state =>
      val read = RibbonState.decode(state.encode)
      assert(read.contains(state), state.encode)
      assert(read.map(_.encode).contains(state.encode))
    }
  }

  test("the colour and the symbol used last come first, each once, a few of them") {
    val colours = (1 to 12).foldLeft(new RibbonState())((state, at) => state.withColour("a", at))
    assert(colours.colours("a") == 12)
    assert(colours.recentColours("a") == Vector(12, 11, 10, 9, 8, 7, 6, 5))
    assert(colours.withColour("a", 9).recentColours("a").take(3) == Vector(9, 12, 11))
    val symbols =
      "abcdefghijk".foldLeft(new RibbonState())((state, at) => state.withSymbol(at.toString))
    assert(symbols.recentSymbols == "kjihgfedc".map(_.toString).toVector)
  }

  test("a later version's lines are passed over, and what is no state is none") {
    val later = RibbonState.decode("ember-ribbon 2\ntab=view\nwidth=12\nmode=sideways\nbroken")
    assert(later.contains(new RibbonState(Some("view"))))
    assert(RibbonState.decode("").isEmpty)
    assert(RibbonState.decode("""{"tab":"view"}""").isEmpty)
    assert(
      RibbonState
        .decode("ember-ribbon 1\r\ncolour.a=zz\r\nrecent.a=12,00ff00")
        .exists(state =>
          state.colours == Map("a" -> 0x00ff00) && state.recentColours == Map(
            "a" -> Vector(0x00ff00)
          )
        )
    )
  }
