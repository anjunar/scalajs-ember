package ember.editor.ribbon

import org.scalatest.funsuite.AnyFunSuite

/** How labels are written, with the labels of the design (docs/RIBBON-PLAN.md, section 12). */
final class RibbonLabelsSpec extends AnyFunSuite:

  import RibbonLabels.*

  test("a large button's label breaks once, at a space or a soft hyphen") {
    Vector(
      "Einfügen"                          -> ("Einfügen", None),
      "Ausrichtung"                       -> ("Ausrichtung", None),
      "Querverweis"                       -> ("Querverweis", None),
      "Textumbruch"                       -> ("Textumbruch", None),
      "Bild ändern…"                      -> ("Bild ändern", None),
      "100 %"                             -> ("100 %", None),
      "Seiten­umbruch"                    -> ("Seiten-", Some("umbruch")),
      "Seiten­ränder"                     -> ("Seiten-", Some("ränder")),
      "Inhalts­verzeichnis"               -> ("Inhalts-", Some("verzeichnis")),
      "Tabellen­eigenschaften…"           -> ("Tabellen-", Some("eigenschaften")),
      "Neuer Kommentar"                   -> ("Neuer", Some("Kommentar")),
      "Datum und Uhrzeit"                 -> ("Datum und", Some("Uhrzeit")),
      "Horizontale Linie"                 -> ("Horizontale", Some("Linie")),
      "Änderungen nachverfolgen"          -> ("Änderungen", Some("nachverfolgen")),
      "Seriendruckfeld einfügen"          -> ("Seriendruckfeld", Some("einfügen")),
      "Fertig stellen und zusammenführen" -> ("Fertig stellen", Some("und zusammenführen")),
      "Kopf- und Fußzeile schließen"      -> ("Kopf- und", Some("Fußzeile schließen")),
      // A word with a hyphen of its own breaks after it, and gets no second one.
      "AutoKorrektur-\u00adOptionen" -> ("AutoKorrektur-", Some("Optionen")),
      "AutoKorrektur-Optionen"       -> ("AutoKorrektur-Optionen", None),
      "Nachverfolgung"               -> ("Nachverfolgung", None)
    ).foreach((label, expected) => assert(lines(label) == expected, label))
  }

  test("a dialog's ellipsis stands in a menu and not in the panel") {
    assert(panel("Suchen und Ersetzen…") == "Suchen und Ersetzen")
    assert(panel("Find and Replace...") == "Find and Replace")
    assert(dialogEntry("Seite einrichten") == "Seite einrichten…")
    assert(dialogEntry("Tabelle einfügen…") == "Tabelle einfügen…")
    assert(plain("Seiten­umbruch") == "Seitenumbruch")
  }
