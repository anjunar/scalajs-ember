package ember.editor.ribbon

import org.scalatest.funsuite.AnyFunSuite

import scala.util.Random

/** Key tips (docs/RIBBON-PLAN.md, 9.5 and appendix C). */
final class KeyTipsSpec extends AnyFunSuite:

  private def targets(labels: (String, String)*) = labels.toVector.map(TipTarget(_, _))

  private val german = targets(
    "home"       -> "Start",
    "insert"     -> "Einfügen",
    "layout"     -> "Layout",
    "references" -> "Referenzen",
    "mailings"   -> "Sendungen",
    "review"     -> "Überprüfen",
    "view"       -> "Ansicht",
    "table"      -> "Tabelle",
    "picture"    -> "Bild",
    "hf"         -> "Kopf- und Fußzeile"
  )

  private val english = targets(
    "home"       -> "Home",
    "insert"     -> "Insert",
    "layout"     -> "Layout",
    "references" -> "References",
    "mailings"   -> "Mailings",
    "review"     -> "Review",
    "view"       -> "View",
    "table"      -> "Table",
    "picture"    -> "Picture",
    "hf"         -> "Header & Footer"
  )

  private val fixed = Map("undo" -> "1", "redo" -> "2")

  test("the tabs of appendix C, in German and in English") {
    def letters(of: Vector[TipTarget]) =
      val tips = KeyTips.assign(of, fixed)
      of.map(target => tips(target.id)).mkString
    assert(letters(german) == "SELRNUATBK")
    assert(letters(english) == "HILRMEVTPA")
  }

  test("a tab's tips in two keys where the letters do not suffice, the fixed ones as they are") {
    val home = targets(
      "paste"           -> "Einfügen",
      "cut"             -> "Ausschneiden",
      "copy"            -> "Kopieren",
      "format-painter"  -> "Format übertragen",
      "font-family"     -> "Schriftart",
      "font-size"       -> "Schriftgrad",
      "grow-font"       -> "Schriftgrad vergrößern",
      "shrink-font"     -> "Schriftgrad verkleinern",
      "clear"           -> "Formatierung löschen",
      "bold"            -> "Fett",
      "italic"          -> "Kursiv",
      "underline"       -> "Unterstrichen",
      "strike"          -> "Durchgestrichen",
      "subscript"       -> "Tiefgestellt",
      "superscript"     -> "Hochgestellt",
      "highlight"       -> "Texthervorhebungsfarbe",
      "text-color"      -> "Schriftfarbe",
      "font-dialog"     -> "Schriftart",
      "bullets"         -> "Aufzählungszeichen",
      "numbering"       -> "Nummerierung",
      "multilevel-menu" -> "Liste mit mehreren Ebenen",
      "decrease"        -> "Einzug verkleinern",
      "increase"        -> "Einzug vergrößern",
      "left"            -> "Linksbündig",
      "centre"          -> "Zentriert",
      "right"           -> "Rechtsbündig",
      "justify"         -> "Blocksatz",
      "line-spacing"    -> "Zeilenabstand",
      "paragraph"       -> "Absatz",
      "style"           -> "Formatvorlage",
      "find"            -> "Suchen und Ersetzen",
      "select-all"      -> "Alles markieren"
    )
    val conventions = Map(
      "paste"       -> "V",
      "cut"         -> "X",
      "copy"        -> "C",
      "bold"        -> "1",
      "italic"      -> "2",
      "underline"   -> "3",
      "strike"      -> "4",
      "subscript"   -> "5",
      "superscript" -> "6"
    )
    val tips = KeyTips.assign(home, conventions)
    assert(KeyTips.isPrefixFree(tips.values))
    assert(tips.size == home.size)
    // The "generated" column of appendix C.
    Map(
      "format-painter" -> "FO",
      "font-family"    -> "SC",
      "font-size"      -> "SH",
      "grow-font"      -> "SR",
      "highlight"      -> "T",
      "bullets"        -> "AU",
      "numbering"      -> "N",
      "right"          -> "R",
      "justify"        -> "B",
      "find"           -> "SU"
    ).foreach((id, tip) => assert(tips(id) == tip, id))
    assert(conventions.forall((id, tip) => tips(id) == tip))
  }

  test("no tip is the beginning of another, over generated labels and fixed tips") {
    val letters = "abcdefghijklmnopqrstuvwxyzäöüß".toVector
    (1 to 2000).foreach { seed =>
      val random = new Random(seed)
      val many   = Vector.tabulate(1 + random.nextInt(60))(index =>
        TipTarget(
          s"t$index",
          // Labels that begin alike are the hard case.
          (if random.nextBoolean() then "Einfügen " else "") +
            Vector.fill(random.nextInt(9))(letters(random.nextInt(letters.size))).mkString
        )
      )
      val some = many.filter(_ => random.nextInt(6) == 0).zipWithIndex.map { (target, index) =>
        val letter = ('A' + index % 26).toChar
        target.id -> (if index < 9 then (index + 1).toString else s"$letter${index % 10}")
      }
      val given0 = some.toMap
      assert(KeyTips.isPrefixFree(given0.values))
      val tips = KeyTips.assign(many, given0)
      assert(tips.keySet == many.map(_.id).toSet)
      assert(KeyTips.isPrefixFree(tips.values), s"seed $seed: $tips")
      assert(given0.forall((id, tip) => tips(id) == tip))
      assert(tips.values.forall(tip => tip.length == 1 || tip.length == 2))
    }
  }

  test("a fixed tip keeps its key free where its control is missing") {
    val tips = KeyTips.assign(targets("a" -> "Absatz", "b" -> "Anordnen"), Map("gone" -> "A"))
    assert(!tips.values.exists(_.startsWith("A")))
    assert(KeyTips.isPrefixFree(tips.values ++ Vector("A")))
  }

  test("the keys of a label are its letters without their accents") {
    assert(KeyTips.keysOf("Fußnote ü 1") == "FUSSNOTEU1".toVector)
    assert(KeyTips.keysOf("Ünü, »x«") == "UNUX".toVector)
    assert(KeyTips.keysOf("日本") == Vector.empty)
    assert(KeyTips.assign(targets("a" -> "日本", "b" -> "語")).values.toSet == Set("A", "B"))
  }

  test("typing tips: the strip, a tab's controls, a first key, escape back to the document") {
    import KeyTipState.*
    val strip    = Map("tab:home" -> "S", "undo" -> "1", "redo" -> "2")
    val controls = Map("bold" -> "1", "family" -> "SA", "size" -> "SG")
    assert(KeyTipSession.typed(Tabs(), 's', strip) == KeyTipStep.Strip("tab:home"))
    assert(KeyTipSession.typed(Tabs(), '1', strip) == KeyTipStep.Strip("undo"))
    assert(KeyTipSession.typed(Tabs(), 'q', strip) == KeyTipStep.Show(Tabs()))
    val first = KeyTipSession.typed(Controls("home"), 'S', controls)
    assert(first == KeyTipStep.Show(Controls("home", "S")))
    assert(KeyTipSession.shows("SA", "S") && !KeyTipSession.shows("1", "S"))
    assert(KeyTipSession.typed(Controls("home", "S"), 'g', controls) == KeyTipStep.Fire("size"))
    // A key that fits nothing leaves what was typed.
    assert(
      KeyTipSession.typed(Controls("home", "S"), 'x', controls) ==
        KeyTipStep.Show(Controls("home", "S"))
    )
    // An unavailable control's tip does not fire.
    assert(
      KeyTipSession.typed(Controls("home"), '1', controls, _ != "bold") ==
        KeyTipStep.Show(Controls("home"))
    )
    assert(KeyTipSession.escape(Controls("home", "S")) == KeyTipStep.Show(Controls("home")))
    assert(KeyTipSession.escape(Controls("home")) == KeyTipStep.Show(Tabs()))
    assert(KeyTipSession.escape(Tabs()) == KeyTipStep.Leave)
    assert(KeyTipSession.typed(Idle, 's', strip) == KeyTipStep.Show(Idle))
  }
