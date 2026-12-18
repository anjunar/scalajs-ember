package ember.editor.pageactions

/** The ribbon's words for the page module's items, in English and German: the tabs and groups it
  * brings, and a line of help per item (docs/RIBBON-PLAN.md, 5.8).
  */
private[pageactions] object PageRibbonText:

  private val entries: Vector[(String, String, String)] = Vector(
    ("ribbon-tab-layout", "Layout", "Layout"),
    ("ribbon-tab-references", "References", "Referenzen"),
    ("ribbon-tab-mailings", "Mailings", "Sendungen"),
    ("ribbon-tab-header-footer", "Header & Footer", "Kopf- und Fußzeile"),
    ("ribbon-group-page-setup", "Page Setup", "Seite einrichten"),
    ("ribbon-group-paragraph-layout", "Paragraph", "Absatz"),
    ("ribbon-group-arrange", "Arrange", "Anordnen"),
    ("ribbon-picture-rotate", "Rotate", "Drehen"),
    ("ribbon-group-header-footer", "Header & Footer", "Kopf- und Fußzeile"),
    ("ribbon-group-contents", "Table of Contents", "Inhaltsverzeichnis"),
    ("ribbon-group-footnotes", "Footnotes", "Fußnoten"),
    ("ribbon-group-captions", "Captions", "Beschriftungen"),
    ("ribbon-group-start-merge", "Start Mail Merge", "Seriendruck starten"),
    ("ribbon-group-write-fields", "Write & Insert Fields", "Felder einfügen"),
    ("ribbon-group-preview", "Preview Results", "Vorschau"),
    ("ribbon-group-finish", "Finish", "Fertig stellen"),
    ("ribbon-group-hf-insert", "Insert", "Einfügen"),
    ("ribbon-group-hf-options", "Options", "Optionen"),
    ("ribbon-group-hf-close", "Close", "Schließen"),
    ("ribbon-indent", "Indent", "Einzug"),
    ("ribbon-spacing", "Spacing", "Abstand"),
    // Lines of help
    (
      "tip.margins",
      "The space around the text, for the selected sections.",
      "Der Rand um den Text, für die markierten Abschnitte."
    ),
    (
      "tip.orientation",
      "Upright or lying: portrait or landscape.",
      "Hoch- oder Querformat der Seite."
    ),
    ("tip.page-size", "The size of the paper.", "Die Größe des Papiers."),
    (
      "tip.columns",
      "Sets the text in one, two or three columns.",
      "Setzt den Text in einer, zwei oder drei Spalten."
    ),
    (
      "tip.breaks",
      "Inserts a page, column or section break.",
      "Fügt einen Seiten-, Spalten- oder Abschnittsumbruch ein."
    ),
    (
      "tip.line-numbers",
      "Numbers the lines at the margin.",
      "Nummeriert die Zeilen am Seitenrand."
    ),
    (
      "tip.suppress-line-numbers",
      "Leaves this paragraph out of the count.",
      "Lässt diesen Absatz bei der Zählung aus."
    ),
    (
      "tip.hyphenation",
      "Divides long words at the end of a line.",
      "Trennt lange Wörter am Zeilenende."
    ),
    (
      "tip.page-setup",
      "Margins, paper, orientation and the header's distance in one dialog.",
      "Seitenränder, Papier, Ausrichtung und Abstand der Kopfzeile in einem Dialog."
    ),
    (
      "tip.text-box",
      "Inserts a box of text that the other text flows around.",
      "Fügt ein Feld mit Text ein, das der übrige Text umfließt."
    ),
    (
      "tip.position",
      "Places the selected picture on the page.",
      "Legt fest, wo das markierte Bild auf der Seite steht."
    ),
    (
      "tip.wrap-text",
      "How the text flows around the selected picture.",
      "Wie der Text um das markierte Bild fließt."
    ),
    (
      "tip.header",
      "Edits the text at the top of every page.",
      "Bearbeitet den Text am oberen Rand jeder Seite."
    ),
    (
      "tip.footer",
      "Edits the text at the bottom of every page.",
      "Bearbeitet den Text am unteren Rand jeder Seite."
    ),
    (
      "tip.page-number",
      "Inserts the page's number, at the top, at the bottom or here.",
      "Fügt die Seitenzahl ein, oben, unten oder an dieser Stelle."
    ),
    ("tip.date-time", "Inserts the date or the time.", "Fügt das Datum oder die Uhrzeit ein."),
    (
      "tip.different-first-page",
      "Gives the first page a header and a footer of its own.",
      "Gibt der ersten Seite eine eigene Kopf- und Fußzeile."
    ),
    (
      "tip.odd-even",
      "Gives left and right pages headers and footers of their own.",
      "Gibt linken und rechten Seiten eigene Kopf- und Fußzeilen."
    ),
    (
      "tip.link-to-previous",
      "Takes the header or footer of the section before.",
      "Übernimmt die Kopf- oder Fußzeile des vorherigen Abschnitts."
    ),
    (
      "tip.remove-header-footer",
      "Removes this header or footer from every page that shows it.",
      "Entfernt diese Kopf- oder Fußzeile von allen Seiten, die sie zeigen."
    ),
    ("tip.close-header-footer", "Goes back to the text.", "Kehrt zum Text zurück."),
    (
      "tip.table-of-contents",
      "Inserts a table of contents made from the headings.",
      "Fügt ein Inhaltsverzeichnis aus den Überschriften ein."
    ),
    (
      "tip.insert-footnote",
      "Inserts a note at the bottom of the page.",
      "Fügt eine Anmerkung am Ende der Seite ein."
    ),
    (
      "tip.insert-endnote",
      "Inserts a note at the end of the document.",
      "Fügt eine Anmerkung am Ende des Dokuments ein."
    ),
    (
      "tip.go-to-note",
      "Goes to the next or the previous note.",
      "Geht zur nächsten oder vorherigen Anmerkung."
    ),
    (
      "tip.convert-note",
      "Makes this footnote an endnote, or an endnote a footnote.",
      "Macht aus dieser Fußnote eine Endnote oder umgekehrt."
    ),
    (
      "tip.insert-caption",
      "Numbers a figure or a table and gives it a text.",
      "Nummeriert eine Abbildung oder Tabelle und gibt ihr einen Text."
    ),
    (
      "tip.cross-reference",
      "Refers to a heading, a caption or a note.",
      "Verweist auf eine Überschrift, eine Beschriftung oder eine Anmerkung."
    ),
    (
      "tip.select-recipients",
      "The list of those who get the letter.",
      "Die Liste derer, die den Brief bekommen."
    ),
    (
      "tip.insert-merge-field",
      "Inserts a column of the list, such as the name.",
      "Fügt eine Spalte der Liste ein, zum Beispiel den Namen."
    ),
    (
      "tip.preview-results",
      "Shows the letter with a recipient's data.",
      "Zeigt den Brief mit den Daten eines Empfängers."
    ),
    ("tip.go-to-record", "Goes from recipient to recipient.", "Geht von Empfänger zu Empfänger."),
    (
      "tip.go-to-record:0",
      "Shows the first recipient's letter.",
      "Zeigt den Brief des ersten Empfängers."
    ),
    (
      "tip.go-to-record:1",
      "Shows the letter of the recipient before.",
      "Zeigt den Brief des vorherigen Empfängers."
    ),
    (
      "tip.go-to-record:2",
      "Shows the next recipient's letter.",
      "Zeigt den Brief des nächsten Empfängers."
    ),
    (
      "tip.go-to-record:3",
      "Shows the last recipient's letter.",
      "Zeigt den Brief des letzten Empfängers."
    ),
    (
      "tip.finish-merge",
      "Makes one document with a letter for every recipient.",
      "Macht ein Dokument mit einem Brief für jeden Empfänger."
    ),
    (
      "tip.end-mail-merge",
      "Takes the recipients away: a normal document again.",
      "Entfernt die Empfänger: wieder ein normales Dokument."
    )
  )

  def forLanguage(language: String): Map[String, String] =
    entries
      .map((key, english, german) => key -> (if language == "de" then german else english))
      .toMap
