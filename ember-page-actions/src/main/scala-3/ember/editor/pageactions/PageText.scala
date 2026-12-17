package ember.editor.pageactions

import ember.editor.actions.ActionText

/** The labels of the Layout group and the Page Setup dialog, in English and German, as Word names
  * them. They go under an editor's [[ActionText]], whose own entries win.
  */
object PageText:

  private val entries: Vector[(String, String, String)] = Vector(
    ("layout", "Layout", "Layout"),
    ("margins", "Margins", "Seitenränder"),
    ("margins-normal", "Normal", "Normal"),
    ("margins-narrow", "Narrow", "Schmal"),
    ("margins-wide", "Wide", "Breit"),
    ("orientation", "Orientation", "Ausrichtung"),
    ("portrait", "Portrait", "Hochformat"),
    ("landscape", "Landscape", "Querformat"),
    ("page-size", "Size", "Format"),
    ("size-a4", "A4", "A4"),
    ("size-a5", "A5", "A5"),
    ("size-a3", "A3", "A3"),
    ("size-letter", "Letter", "Letter"),
    ("size-legal", "Legal", "Legal"),
    ("custom", "Custom", "Benutzerdefiniert"),
    ("columns", "Columns", "Spalten"),
    ("columns-1", "One", "Eine"),
    ("columns-2", "Two", "Zwei"),
    ("columns-3", "Three", "Drei"),
    ("breaks", "Breaks", "Umbrüche"),
    ("break-page", "Page", "Seite"),
    ("break-column", "Column", "Spalte"),
    ("break-next-page", "Section break: next page", "Abschnittsumbruch: nächste Seite"),
    ("break-continuous", "Section break: continuous", "Abschnittsumbruch: fortlaufend"),
    ("break-even-page", "Section break: even page", "Abschnittsumbruch: gerade Seite"),
    ("break-odd-page", "Section break: odd page", "Abschnittsumbruch: ungerade Seite"),
    ("line-numbers", "Line Numbers", "Zeilennummern"),
    ("line-numbers-none", "None", "Keine"),
    ("line-numbers-continuous", "Continuous", "Fortlaufend"),
    ("line-numbers-page", "Restart Each Page", "Jede Seite neu beginnen"),
    ("line-numbers-section", "Restart Each Section", "Jeden Abschnitt neu beginnen"),
    (
      "suppress-line-numbers",
      "Suppress for Current Paragraph",
      "Für aktuellen Absatz unterdrücken"
    ),
    ("hyphenation", "Hyphenation", "Silbentrennung"),
    ("hyphenation-none", "None", "Keine"),
    ("hyphenation-automatic", "Automatic", "Automatisch"),
    ("text-box", "Text Box", "Textfeld"),
    ("position", "Position", "Position"),
    ("position-top-start", "Top Left", "Oben links"),
    ("position-top-center", "Top Center", "Oben zentriert"),
    ("position-top-end", "Top Right", "Oben rechts"),
    ("position-middle-start", "Middle Left", "Mitte links"),
    ("position-middle-center", "Middle Center", "Mitte zentriert"),
    ("position-middle-end", "Middle Right", "Mitte rechts"),
    ("position-bottom-start", "Bottom Left", "Unten links"),
    ("position-bottom-center", "Bottom Center", "Unten zentriert"),
    ("position-bottom-end", "Bottom Right", "Unten rechts"),
    ("wrap-text", "Wrap Text", "Textumbruch"),
    ("wrap-inline", "In Line with Text", "Mit Text in Zeile"),
    ("wrap-square", "Square", "Quadrat"),
    ("wrap-tight", "Tight", "Passend"),
    ("wrap-through", "Through", "Transparent"),
    ("wrap-top-and-bottom", "Top and Bottom", "Oben und unten"),
    ("wrap-behind", "Behind Text", "Hinter den Text"),
    ("wrap-in-front", "In Front of Text", "Vor den Text"),
    ("page-setup", "Page Setup", "Seite einrichten"),
    ("margin-top", "Top", "Oben"),
    ("margin-bottom", "Bottom", "Unten"),
    ("margin-start", "Left", "Links"),
    ("margin-end", "Right", "Rechts"),
    ("gutter", "Gutter", "Bundsteg"),
    ("paper", "Paper", "Papier"),
    ("page-width", "Width", "Breite"),
    ("page-height", "Height", "Höhe"),
    ("header-distance", "Header from edge", "Kopfzeile vom Rand"),
    ("footer-distance", "Footer from edge", "Fußzeile vom Rand"),
    ("title-page", "Different first page", "Erste Seite anders"),
    ("vertical-alignment", "Vertical alignment", "Vertikale Ausrichtung"),
    ("align-top", "Top", "Oben"),
    ("align-center", "Center", "Zentriert"),
    ("align-justify", "Justified", "Blocksatz"),
    ("align-bottom", "Bottom", "Unten"),
    ("apply-to", "Apply to", "Übernehmen für"),
    ("apply-selected", "Selected sections", "Markierte Abschnitte"),
    ("apply-whole", "Whole document", "Gesamtes Dokument"),
    (
      "page-too-small",
      "The margins leave no room for the text.",
      "Die Seitenränder lassen keinen Platz für den Text."
    )
  )

  /** The labels in English. */
  val English: Map[String, String] = entries.map((key, english, _) => key -> english).toMap

  /** The labels in German. */
  val German: Map[String, String] = entries.map((key, _, german) => key -> german).toMap

  /** `text` with the labels of its language beneath it: German for `de`, else English. */
  def over(text: ActionText): ActionText =
    text.orElse(if text.language == "de" then German else English)
