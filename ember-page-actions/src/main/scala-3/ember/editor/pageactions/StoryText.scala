package ember.editor.pageactions

import ember.editor.actions.ActionText

/** The labels of the Header & Footer groups and the References group, in English and German, as
  * Word names them. They go under an editor's [[ActionText]], whose own entries win.
  */
object StoryText:

  private val entries: Vector[(String, String, String)] = Vector(
    ("header-footer", "Header & Footer", "Kopf- und Fußzeile"),
    ("header", "Header", "Kopfzeile"),
    ("footer", "Footer", "Fußzeile"),
    ("page-number", "Page Number", "Seitenzahl"),
    ("page-number-top", "Top of Page", "Seitenanfang"),
    ("page-number-bottom", "Bottom of Page", "Seitenende"),
    ("page-number-current", "Current Position", "Aktuelle Position"),
    ("page-number-of-pages", "Page X of Y", "Seite X von Y"),
    ("page-number-count", "Number of Pages", "Anzahl der Seiten"),
    ("page-word", "Page ", "Seite "),
    ("of-word", " of ", " von "),
    ("date-time", "Date & Time", "Datum und Uhrzeit"),
    ("date-short", "Date", "Datum"),
    ("date-long", "Date, long", "Datum, lang"),
    ("time", "Time", "Uhrzeit"),
    ("header-footer-tools", "Header & Footer Tools", "Kopf- und Fußzeilentools"),
    ("different-first-page", "Different First Page", "Erste Seite anders"),
    ("odd-even", "Different Odd & Even Pages", "Untersch. gerade & ungerade Seiten"),
    ("link-to-previous", "Link to Previous", "Mit vorheriger verknüpfen"),
    ("remove-header-footer", "Remove Header or Footer", "Kopf- oder Fußzeile entfernen"),
    ("close-header-footer", "Close Header and Footer", "Kopf- und Fußzeile schließen"),
    ("references", "References", "Referenzen"),
    ("table-of-contents", "Table of Contents", "Inhaltsverzeichnis"),
    ("insert-footnote", "Insert Footnote", "Fußnote einfügen"),
    ("insert-endnote", "Insert Endnote", "Endnote einfügen"),
    ("go-to-note", "Next Footnote", "Nächste Fußnote"),
    ("next-footnote", "Next Footnote", "Nächste Fußnote"),
    ("previous-footnote", "Previous Footnote", "Vorherige Fußnote"),
    ("next-endnote", "Next Endnote", "Nächste Endnote"),
    ("previous-endnote", "Previous Endnote", "Vorherige Endnote"),
    ("convert-note", "Convert to Endnote or Footnote", "In Endnote oder Fußnote umwandeln"),
    ("insert-caption", "Insert Caption", "Beschriftung einfügen"),
    ("caption-label", "Label", "Bezeichnung"),
    ("caption-text", "Text after the number", "Text nach der Nummer"),
    ("caption-position", "Position", "Position"),
    ("caption-below", "Below selected item", "Unter dem ausgewählten Element"),
    ("caption-above", "Above selected item", "Über dem ausgewählten Element"),
    ("label-figure", "Figure", "Abbildung"),
    ("label-table", "Table", "Tabelle"),
    ("label-equation", "Equation", "Formel"),
    ("cross-reference", "Cross-reference", "Querverweis"),
    ("reference-target", "For which", "Für welches Element"),
    ("reference-show", "Insert reference to", "Verweisen auf"),
    ("show-text", "Its text", "Seinen Text"),
    ("show-number", "Its number", "Seine Nummer"),
    ("show-page", "Its page number", "Seine Seitenzahl"),
    ("target-heading", "Heading: %s", "Überschrift: %s"),
    ("target-footnote", "Footnote %s", "Fußnote %s"),
    ("target-endnote", "Endnote %s", "Endnote %s"),
    (
      "no-reference-target",
      "Choose what the reference refers to.",
      "Wählen Sie aus, worauf der Verweis zeigt."
    )
  )

  /** The labels in English. */
  val English: Map[String, String] = entries.map((key, english, _) => key -> english).toMap

  /** The labels in German. */
  val German: Map[String, String] = entries.map((key, _, german) => key -> german).toMap

  /** `text` with the labels of its language beneath it: German for `de`, else English. */
  def over(text: ActionText): ActionText =
    text.orElse(if text.language == "de" then German else English)
