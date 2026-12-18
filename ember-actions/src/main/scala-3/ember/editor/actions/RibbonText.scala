package ember.editor.actions

/** The words of the Word profile's ribbon, in English and German (docs/RIBBON-PLAN.md, 5.8). They
  * go under an editor's [[ActionText]], whose own entries win; a module's addition brings its own
  * ([[RibbonAddition.ribbonTexts]]).
  *
  * Beside the labels there are, by the form of their key:
  *
  *   - `tip.<id>`: a control's line of help, for its screen tip;
  *   - `keytip.<tab>.<id>`: a key tip fixed by hand, where the generated one reads poorly; the tab
  *     one lives in, Home, has all of its tips fixed;
  *   - `hyphen.<label>`: a label with a soft hyphen where a large button may break it;
  *   - `name.<id>.<name>`: what an option of the item `id` is called: Word's own styles have
  *     English names in every document, and a user reads them in their language.
  */
object RibbonText:

  private val labels: Vector[(String, String, String)] = Vector(
    // The ribbon itself
    ("ribbon", "Ribbon", "Menüband"),
    ("ribbon-quick-access", "Quick Access", "Schnellzugriff"),
    ("ribbon-menu", "Ribbon Display Options", "Menüband-Anzeigeoptionen"),
    ("ribbon-collapse", "Show Tabs Only", "Nur Registerkarten anzeigen"),
    ("ribbon-mode", "Display", "Darstellung"),
    ("ribbon-mode-auto", "Automatic", "Automatisch"),
    ("ribbon-mode-classic", "Classic Ribbon", "Klassisches Menüband"),
    ("ribbon-mode-single-line", "Single-Line Ribbon", "Einzeiliges Menüband"),
    ("ribbon-group-all", "%s: all commands", "%s: alle Befehle"),
    ("ribbon-overflow", "More Commands", "Weitere Befehle"),
    ("ribbon-tabs-start", "Earlier Tabs", "Vorherige Registerkarten"),
    ("ribbon-tabs-end", "More Tabs", "Weitere Registerkarten"),
    ("ribbon-more", "More", "Weitere"),
    ("ribbon-launcher", "%s: all settings", "%s: alle Einstellungen"),
    ("ribbon-menu-of", "%s: more", "%s: mehr"),
    ("ribbon-list-of", "%s: open the list", "%s: Liste öffnen"),
    ("ribbon-colours-of", "%s: colours", "%s: Farben"),
    ("ribbon-step-up", "%s: increase", "%s: erhöhen"),
    ("ribbon-step-down", "%s: decrease", "%s: verringern"),
    ("ribbon-gallery-up", "Previous Row", "Vorherige Zeile"),
    ("ribbon-gallery-down", "Next Row", "Nächste Zeile"),
    ("ribbon-gallery-open", "%s: show all", "%s: alle anzeigen"),
    ("ribbon-scroll-start", "Scroll to the start", "Zum Anfang blättern"),
    ("ribbon-scroll-end", "Scroll to the end", "Zum Ende blättern"),
    ("ribbon-recent", "Recently Used", "Zuletzt verwendet"),
    ("ribbon-all-symbols", "All Symbols", "Alle Zeichen"),
    ("ribbon-symbol", "Symbol %s", "Zeichen %s"),
    ("ribbon-more-colours", "More Colours…", "Weitere Farben…"),
    ("ribbon-colour", "Colour", "Farbe"),
    ("ribbon-no-colour", "No Colour", "Keine Farbe"),
    ("ribbon-colour-value", "Colour value", "Farbwert"),
    ("ribbon-hue", "Hue", "Farbton"),
    ("ribbon-saturation", "Saturation", "Sättigung"),
    ("ribbon-brightness", "Brightness", "Helligkeit"),
    ("ribbon-grid-size", "Table %s", "Tabelle %s"),
    (
      "ribbon-grid-help",
      "%s columns and rows: choose with the arrow keys",
      "%s Spalten und Zeilen: mit den Pfeiltasten wählen"
    ),
    ("ribbon-context", "%s: tab available", "%s: Registerkarte verfügbar"),
    ("ribbon-contexts", "%s: tabs available", "%s: Registerkarten verfügbar"),
    ("ribbon-chip", "%s: commands available", "%s: Befehle verfügbar"),
    ("ribbon-mixed", "mixed", "gemischt"),
    ("key-ctrl", "Ctrl", "Strg"),
    ("key-shift", "Shift", "Umschalt"),
    ("key-alt", "Alt", "Alt"),
    // Tabs
    ("ribbon-tab-file", "File", "Datei"),
    ("ribbon-tab-home", "Home", "Start"),
    ("ribbon-tab-insert", "Insert", "Einfügen"),
    ("ribbon-tab-view", "View", "Ansicht"),
    ("ribbon-tab-table", "Table", "Tabelle"),
    ("ribbon-tab-picture", "Picture", "Bild"),
    ("ribbon-tab-mail", "Message", "Nachricht"),
    // Groups
    ("ribbon-group-clipboard", "Clipboard", "Zwischenablage"),
    ("ribbon-group-font", "Font", "Schriftart"),
    ("ribbon-group-paragraph", "Paragraph", "Absatz"),
    ("ribbon-group-styles", "Styles", "Formatvorlagen"),
    ("ribbon-group-editing", "Editing", "Bearbeiten"),
    ("ribbon-group-pages", "Pages", "Seiten"),
    ("ribbon-group-tables", "Tables", "Tabellen"),
    ("ribbon-group-illustrations", "Illustrations", "Illustrationen"),
    ("ribbon-group-links", "Links", "Links"),
    ("ribbon-group-text", "Text", "Text"),
    ("ribbon-group-symbols", "Symbols", "Symbole"),
    ("ribbon-group-views", "Views", "Ansichten"),
    ("ribbon-group-show", "Show", "Anzeigen"),
    ("ribbon-group-zoom", "Zoom", "Zoom"),
    ("ribbon-group-table-format", "Table Styles", "Tabellenformat"),
    ("ribbon-group-rows-columns", "Rows & Columns", "Zeilen und Spalten"),
    ("ribbon-group-merge", "Merge", "Zusammenführen"),
    ("ribbon-group-cell-alignment", "Alignment", "Ausrichtung"),
    ("ribbon-group-table-props", "Table", "Tabelle"),
    ("ribbon-group-picture-size", "Size", "Größe"),
    ("ribbon-group-picture-access", "Accessibility", "Barrierefreiheit"),
    ("ribbon-group-picture-adjust", "Picture", "Bild"),
    ("ribbon-group-insert", "Insert", "Einfügen"),
    // Menus of the definition and headings
    ("ribbon-more-font", "More", "Mehr"),
    ("ribbon-multilevel-menu", "Multilevel list", "Liste mit mehreren Ebenen"),
    ("ribbon-picture", "Picture", "Bild"),
    ("ribbon-table-delete", "Delete", "Löschen"),
    ("ribbon-table-select", "Select", "Auswählen"),
    // The items the toolbar does not have
    ("cut", "Cut", "Ausschneiden"),
    ("copy", "Copy", "Kopieren"),
    ("paste", "Paste", "Einfügen"),
    ("paste-plain", "Paste Text Only", "Nur Text einfügen"),
    ("format-painter", "Format Painter", "Format übertragen"),
    ("grow-font", "Increase Font Size", "Schriftgrad vergrößern"),
    ("shrink-font", "Decrease Font Size", "Schriftgrad verkleinern"),
    ("select-all", "Select All", "Alles markieren"),
    ("page-break", "Page Break", "Seitenumbruch"),
    ("table-grid", "Table", "Tabelle"),
    ("insert-table-dialog", "Insert Table…", "Tabelle einfügen…"),
    ("picture-file", "Picture from File…", "Bild aus Datei…"),
    ("picture-url", "Picture from Address…", "Bild aus Adresse…"),
    ("link", "Link", "Link"),
    ("remove-link", "Remove Link", "Link entfernen"),
    ("symbol", "Symbol", "Symbol"),
    ("rule", "Horizontal Line", "Horizontale Linie"),
    ("paragraph-indent-start", "Indent Left", "Einzug links"),
    ("paragraph-indent-end", "Indent Right", "Einzug rechts"),
    ("paragraph-space-before", "Spacing Before", "Abstand vor"),
    ("paragraph-space-after", "Spacing After", "Abstand nach"),
    ("view-mode", "View", "Ansicht"),
    ("show-ruler", "Ruler", "Lineal"),
    ("zoom-100", "100 %", "100 %"),
    ("zoom-page-width", "Page Width", "Seitenbreite"),
    ("zoom-one-page", "One Page", "Eine Seite"),
    ("header-row", "Header Row", "Tabellenkopf"),
    ("column-alignment", "Column Alignment", "Spaltenausrichtung"),
    ("table-properties", "Table Properties…", "Tabelleneigenschaften…"),
    ("picture-width", "Width", "Breite"),
    ("picture-height", "Height", "Höhe"),
    ("alt-text", "Alt Text…", "Alternativtext…"),
    ("replace-picture", "Change Picture…", "Bild ändern…"),
    ("print", "Print", "Drucken"),
    ("not-printed", "Not printed: %s", "Nicht gedruckt: %s"),
    ("pictures", "Pictures", "Bilder"),
    // Their dialogs
    ("link-insert", "Insert Link", "Link einfügen"),
    ("link-edit", "Edit Link", "Link bearbeiten"),
    ("link-address", "Address", "Adresse"),
    ("link-text", "Text to display", "Anzuzeigender Text"),
    ("link-title", "Screen tip", "QuickInfo"),
    ("picture-address", "Address", "Adresse"),
    ("alt-text-field", "Alternative text", "Alternativtext"),
    (
      "alt-text-help",
      "What the picture shows, for readers who do not see it; empty for a picture that only decorates",
      "Was das Bild zeigt, für Leser, die es nicht sehen; leer bei einem Bild, das nur schmückt"
    ),
    ("address-missing", "Type an address.", "Geben Sie eine Adresse ein."),
    (
      "not-an-address",
      "Not an address that may be used here: %s",
      "Keine hier zulässige Adresse: %s"
    ),
    (
      "picture-refused",
      "%s: this document takes pictures from addresses only.",
      "%s: Dieses Dokument nimmt Bilder nur von Adressen."
    ),
    (
      "paste-refused",
      "Paste with %s: the browser keeps its clipboard from buttons here.",
      "Mit %s einfügen: Der Browser gibt seine Zwischenablage hier nicht für Schaltflächen frei."
    ),
    ("table-size", "Table size", "Tabellengröße"),
    ("table-columns", "Number of columns", "Spaltenanzahl"),
    ("table-rows", "Number of rows", "Zeilenanzahl"),
    (
      "not-a-count",
      "Type a whole number from 1 to %s.",
      "Geben Sie eine ganze Zahl von 1 bis %s ein."
    ),
    ("table-properties-title", "Table Properties", "Tabelleneigenschaften"),
    ("table-width", "Preferred width", "Bevorzugte Breite"),
    ("table-place", "Alignment", "Ausrichtung"),
    ("table-place-start", "Left", "Links"),
    ("table-place-center", "Center", "Zentriert"),
    ("table-place-end", "Right", "Rechts"),
    ("table-indent", "Indent from left", "Einzug von links"),
    ("table-row", "Row", "Zeile"),
    ("row-height", "Height", "Höhe"),
    ("row-rule", "Row height is", "Zeilenhöhe"),
    (
      "row-break",
      "Allow row to break across pages",
      "Zeilenwechsel auf Seiten zulassen"
    ),
    ("table-column", "Column", "Spalte"),
    ("column-width", "Width", "Breite"),
    ("table-cell", "Cell", "Zelle"),
    ("cell-vertical", "Vertical alignment", "Vertikale Ausrichtung"),
    ("cell-vertical-top", "Top", "Oben"),
    ("cell-vertical-center", "Center", "Zentriert"),
    ("cell-vertical-bottom", "Bottom", "Unten"),
    // The swatches
    ("colour-ink", "Ink", "Tinte"),
    ("colour-clay", "Clay", "Ton"),
    ("colour-ochre", "Ochre", "Ocker"),
    ("colour-moss", "Moss", "Moos"),
    ("colour-petrol", "Petrol", "Petrol"),
    ("colour-blue", "Blue", "Blau"),
    ("colour-plum", "Plum", "Pflaume"),
    ("colour-grey", "Grey", "Grau"),
    ("colour-yellow", "Yellow", "Gelb"),
    ("colour-bright-green", "Bright green", "Hellgrün"),
    ("colour-turquoise", "Turquoise", "Türkis"),
    ("colour-pink", "Pink", "Rosa"),
    ("colour-bright-blue", "Bright blue", "Leuchtend blau"),
    ("colour-red", "Red", "Rot"),
    ("colour-dark-blue", "Dark blue", "Dunkelblau"),
    ("colour-teal", "Teal", "Blaugrün"),
    ("colour-green", "Green", "Grün"),
    ("colour-violet", "Violet", "Violett"),
    ("colour-dark-red", "Dark red", "Dunkelrot"),
    ("colour-dark-yellow", "Dark yellow", "Dunkelgelb"),
    ("colour-grey-50", "Grey 50 %", "Grau 50 %"),
    ("colour-grey-25", "Grey 25 %", "Grau 25 %"),
    ("colour-black", "Black", "Schwarz"),
    ("colour-white", "White", "Weiß"),
    ("tint-lighter-40", "lighter 40 %", "heller 40 %"),
    ("tint-lighter-60", "lighter 60 %", "heller 60 %"),
    ("tint-lighter-80", "lighter 80 %", "heller 80 %"),
    ("tint-darker-30", "darker 30 %", "dunkler 30 %")
  )

  // A line of help per item, for its screen tip.
  private val tips: Vector[(String, String, String)] = Vector(
    ("undo", "Takes back the last step.", "Nimmt den letzten Schritt zurück."),
    ("redo", "Does again what was taken back.", "Führt den zurückgenommenen Schritt wieder aus."),
    (
      "style",
      "Gives the paragraph a style: its font, size, colour and spacing at once.",
      "Gibt dem Absatz eine Formatvorlage: Schrift, Größe, Farbe und Abstände in einem Schritt."
    ),
    ("font-family", "The font of the selected text.", "Die Schriftart des markierten Textes."),
    (
      "font-size",
      "The size of the selected text, in points.",
      "Die Größe des markierten Textes, in Punkt."
    ),
    (
      "bold",
      "Makes the selection bold. Without one it applies to the text you type next.",
      "Macht die Markierung fett. Ohne Markierung gilt es für den Text, den Sie als Nächstes tippen."
    ),
    (
      "italic",
      "Slants the selection. Without one it applies to the text you type next.",
      "Stellt die Markierung schräg. Ohne Markierung gilt es für den Text, den Sie als Nächstes tippen."
    ),
    (
      "underline",
      "Underlines the selection. Other lines and their colour are in the font dialog.",
      "Unterstreicht die Markierung. Andere Linien und ihre Farbe stehen im Dialog Schriftart."
    ),
    ("strike", "Draws a line through the selected text.", "Streicht den markierten Text durch."),
    (
      "superscript",
      "Sets small characters above the line, as in m².",
      "Setzt kleine Zeichen über die Zeile, wie in m²."
    ),
    (
      "subscript",
      "Sets small characters below the line, as in H₂O.",
      "Setzt kleine Zeichen unter die Zeile, wie in H₂O."
    ),
    (
      "text-color",
      "Applies the colour used last. The arrow opens the colours.",
      "Wendet die zuletzt benutzte Farbe an. Der Pfeil öffnet die Farben."
    ),
    (
      "highlight",
      "Marks the text as with a highlighter. The arrow opens the colours.",
      "Hebt den Text wie mit einem Textmarker hervor. Der Pfeil öffnet die Farben."
    ),
    (
      "clear-formatting",
      "Takes every direct formatting off the selection; the text keeps its words.",
      "Nimmt der Markierung jede direkte Formatierung; der Text bleibt, wie er ist."
    ),
    (
      "font-dialog",
      "Font, size, style, effects and underlining in one dialog.",
      "Schrift, Größe, Schnitt, Effekte und Unterstreichung in einem Dialog."
    ),
    (
      "alignment",
      "Where the lines of the paragraph begin.",
      "Wo die Zeilen des Absatzes beginnen."
    ),
    (
      "alignment:0",
      "Aligns the paragraph at the left margin.",
      "Richtet den Absatz am linken Rand aus."
    ),
    (
      "alignment:1",
      "Centres the paragraph between the margins.",
      "Stellt den Absatz mittig zwischen die Ränder."
    ),
    (
      "alignment:2",
      "Aligns the paragraph at the right margin.",
      "Richtet den Absatz am rechten Rand aus."
    ),
    (
      "alignment:3",
      "Aligns the paragraph at both margins.",
      "Richtet den Absatz an beiden Rändern aus."
    ),
    (
      "line-spacing",
      "The space between the lines of the paragraph.",
      "Der Abstand zwischen den Zeilen des Absatzes."
    ),
    (
      "bullets",
      "Makes the paragraphs a list with bullets, or takes them out of it.",
      "Macht aus den Absätzen eine Liste mit Aufzählungszeichen oder löst sie wieder."
    ),
    (
      "numbering",
      "Makes the paragraphs a numbered list, or takes them out of it.",
      "Macht aus den Absätzen eine nummerierte Liste oder löst sie wieder."
    ),
    (
      "multilevel",
      "Numbers paragraphs on several levels: 1, 1.1, 1.1.1.",
      "Nummeriert Absätze auf mehreren Ebenen: 1, 1.1, 1.1.1."
    ),
    (
      "multilevel-menu",
      "Lists on several levels, numbered headings, and where a numbering starts.",
      "Listen mit mehreren Ebenen, nummerierte Überschriften und der Beginn einer Nummerierung."
    ),
    (
      "number-headings",
      "Numbers every heading of the document by its level.",
      "Nummeriert alle Überschriften des Dokuments nach ihrer Ebene."
    ),
    (
      "restart-numbering",
      "Starts the numbering at 1 from here.",
      "Beginnt die Nummerierung ab hier wieder bei 1."
    ),
    (
      "continue-numbering",
      "Goes on with the numbering of the list before.",
      "Setzt die Nummerierung der Liste davor fort."
    ),
    (
      "indent-decrease",
      "Moves the paragraph closer to the margin.",
      "Rückt den Absatz näher an den Seitenrand."
    ),
    (
      "indent-increase",
      "Moves the paragraph away from the margin.",
      "Rückt den Absatz weiter vom Seitenrand weg."
    ),
    (
      "paragraph-dialog",
      "Alignment, indents, spacing and line spacing in one dialog.",
      "Ausrichtung, Einzüge, Abstände und Zeilenabstand in einem Dialog."
    ),
    (
      "find-replace",
      "Finds text in the whole document and replaces it.",
      "Sucht Text im ganzen Dokument und ersetzt ihn."
    ),
    (
      "cut",
      "Takes the selection out of the document and onto the clipboard.",
      "Nimmt die Markierung aus dem Dokument und legt sie in die Zwischenablage."
    ),
    ("copy", "Puts the selection on the clipboard.", "Legt die Markierung in die Zwischenablage."),
    (
      "paste",
      "Puts what is on the clipboard at the caret. The arrow pastes the text alone.",
      "Fügt den Inhalt der Zwischenablage an der Schreibmarke ein. Der Pfeil fügt nur den Text ein."
    ),
    (
      "paste-plain",
      "Pastes the words without their formatting.",
      "Fügt die Wörter ohne ihre Formatierung ein."
    ),
    (
      "format-painter",
      "Takes the formatting of the selection and puts it on the next text you select.",
      "Nimmt die Formatierung der Markierung auf und überträgt sie auf den Text, den Sie als Nächstes markieren."
    ),
    ("grow-font", "The next larger font size.", "Der nächstgrößere Schriftgrad."),
    ("shrink-font", "The next smaller font size.", "Der nächstkleinere Schriftgrad."),
    ("select-all", "Selects the whole text.", "Markiert den ganzen Text."),
    (
      "more-font",
      "Script, size steps and clearing the formatting.",
      "Hoch- und Tiefstellung, Größenschritte und Formatierung löschen."
    ),
    (
      "page-break",
      "Starts a new page at the caret.",
      "Beginnt an der Schreibmarke eine neue Seite."
    ),
    (
      "table-grid",
      "Inserts a table: choose its columns and rows on the grid.",
      "Fügt eine Tabelle ein: Wählen Sie Spalten und Zeilen im Raster."
    ),
    (
      "insert-table-dialog",
      "Inserts a table by the numbers of its columns and rows.",
      "Fügt eine Tabelle nach der Anzahl ihrer Spalten und Zeilen ein."
    ),
    (
      "picture",
      "Inserts a picture from a file or from an address.",
      "Fügt ein Bild aus einer Datei oder von einer Adresse ein."
    ),
    ("picture-file", "Inserts a picture from a file.", "Fügt ein Bild aus einer Datei ein."),
    ("picture-url", "Inserts a picture by its address.", "Fügt ein Bild über seine Adresse ein."),
    (
      "link",
      "Makes the selected text a link, or edits the link at the caret.",
      "Macht den markierten Text zu einem Link oder bearbeitet den Link an der Schreibmarke."
    ),
    (
      "remove-link",
      "Takes the link away; its text stays.",
      "Entfernt den Link; sein Text bleibt stehen."
    ),
    (
      "symbol",
      "Inserts a character that is not on the keyboard.",
      "Fügt ein Zeichen ein, das nicht auf der Tastatur ist."
    ),
    (
      "rule",
      "Draws a line across the text.",
      "Zieht eine Linie quer über den Text."
    ),
    (
      "paragraph-indent-start",
      "How far the paragraph stands in from the left margin.",
      "Wie weit der Absatz vom linken Rand eingerückt ist."
    ),
    (
      "paragraph-indent-end",
      "How far the paragraph stands in from the right margin.",
      "Wie weit der Absatz vom rechten Rand eingerückt ist."
    ),
    ("paragraph-space-before", "The space above the paragraph.", "Der Abstand über dem Absatz."),
    ("paragraph-space-after", "The space below the paragraph.", "Der Abstand unter dem Absatz."),
    (
      "view-mode",
      "Shows the document on pages or as one continuous text.",
      "Zeigt das Dokument auf Seiten oder als fortlaufenden Text."
    ),
    (
      "view-mode:0",
      "Shows the document on pages, as it prints.",
      "Zeigt das Dokument auf Seiten, wie es gedruckt wird."
    ),
    (
      "view-mode:1",
      "Shows the document as one continuous text.",
      "Zeigt das Dokument als fortlaufenden Text."
    ),
    (
      "show-ruler",
      "Shows the ruler above the page, with indents and tab stops.",
      "Zeigt das Lineal über der Seite, mit Einzügen und Tabstopps."
    ),
    ("zoom", "The size the pages are shown at.", "Die Größe, in der die Seiten gezeigt werden."),
    ("zoom-100", "Shows the pages in their real size.", "Zeigt die Seiten in Originalgröße."),
    (
      "zoom-page-width",
      "Makes the page as wide as the window.",
      "Zeigt die Seite so breit wie das Fenster."
    ),
    ("zoom-one-page", "Shows a whole page.", "Zeigt eine ganze Seite."),
    ("print", "Prints the document.", "Druckt das Dokument."),
    (
      "table-style",
      "Gives the table a style: lines, shading and banded rows.",
      "Gibt der Tabelle eine Formatvorlage: Linien, Schattierung und gebänderte Zeilen."
    ),
    (
      "header-row",
      "Makes the first row the table's header, which is repeated on every page.",
      "Macht die erste Zeile zum Tabellenkopf, der auf jeder Seite wiederholt wird."
    ),
    ("insert-row-above", "Inserts a row above this one.", "Fügt über dieser Zeile eine neue ein."),
    ("insert-row-below", "Inserts a row below this one.", "Fügt unter dieser Zeile eine neue ein."),
    (
      "insert-column-left",
      "Inserts a column to the left.",
      "Fügt links neben dieser Spalte eine neue ein."
    ),
    (
      "insert-column-right",
      "Inserts a column to the right.",
      "Fügt rechts neben dieser Spalte eine neue ein."
    ),
    (
      "table-delete",
      "Deletes rows, columns or the whole table.",
      "Löscht Zeilen, Spalten oder die ganze Tabelle."
    ),
    (
      "merge-cells",
      "Makes the selected cells one.",
      "Macht aus den markierten Zellen eine."
    ),
    (
      "split-cell",
      "Splits merged cells into the cells they were.",
      "Teilt verbundene Zellen wieder in einzelne."
    ),
    (
      "column-alignment",
      "Aligns the text of the column.",
      "Richtet den Text der Spalte aus."
    ),
    (
      "column-alignment:0",
      "Aligns the column's text at the left.",
      "Richtet den Text der Spalte links aus."
    ),
    (
      "column-alignment:1",
      "Centres the column's text.",
      "Zentriert den Text der Spalte."
    ),
    (
      "column-alignment:2",
      "Aligns the column's text at the right.",
      "Richtet den Text der Spalte rechts aus."
    ),
    (
      "table-properties",
      "The table's width and place, its rows' height, its columns' width.",
      "Breite und Lage der Tabelle, Höhe der Zeilen, Breite der Spalten."
    ),
    (
      "picture-width",
      "The picture's width; the height follows.",
      "Die Breite des Bildes; die Höhe folgt."
    ),
    (
      "picture-height",
      "The picture's height; the width follows.",
      "Die Höhe des Bildes; die Breite folgt."
    ),
    (
      "alt-text",
      "Describes the picture for readers who do not see it.",
      "Beschreibt das Bild für Leser, die es nicht sehen."
    ),
    (
      "replace-picture",
      "Puts another picture in this one's place.",
      "Setzt ein anderes Bild an die Stelle dieses Bildes."
    ),
    (
      "ribbon-menu",
      "How the ribbon shows: classic, in one line, or its tabs only.",
      "Wie das Menüband erscheint: klassisch, einzeilig oder nur mit seinen Registerkarten."
    ),
    (
      "ribbon-collapse",
      "Hides the panel until you choose a tab.",
      "Blendet das Feld aus, bis Sie eine Registerkarte wählen."
    ),
    (
      "ribbon-overflow",
      "The groups the line has no room for.",
      "Die Gruppen, für die in der Zeile kein Platz ist."
    )
  )

  // German words a large button breaks; English labels have spaces.
  private val hyphens: Vector[(String, String)] = Vector(
    "Seitenumbruch"          -> "Seiten­umbruch",
    "Tabelleneigenschaften…" -> "Tabellen­eigenschaften…",
    "Alternativtext…"        -> "Alternativ­text…",
    "Seitenränder"           -> "Seiten­ränder",
    "Inhaltsverzeichnis"     -> "Inhalts­verzeichnis",
    "Zwischenablage"         -> "Zwischen­ablage",
    "Formatvorlagen"         -> "Format­vorlagen",
    "Illustrationen"         -> "Illustra­tionen",
    "Beschriftungen"         -> "Beschrif­tungen",
    "Nachverfolgung"         -> "Nachver­folgung",
    "Zusammenführen"         -> "Zusammen­führen",
    "Tabellenformat"         -> "Tabellen­format",
    "Barrierefreiheit"       -> "Barriere­freiheit"
  )

  // Word's built-in styles: a document has their English names, whatever language it is written in.
  private val styles: Vector[(String, String)] =
    Vector(
      "style.Normal"                        -> "Standard",
      "style.No Spacing"                    -> "Kein Leerraum",
      "style.Title"                         -> "Titel",
      "style.Subtitle"                      -> "Untertitel",
      "style.Quote"                         -> "Zitat",
      "style.Intense Quote"                 -> "Intensives Zitat",
      "style.List Paragraph"                -> "Listenabsatz",
      "style.Caption"                       -> "Beschriftung",
      "style.Header"                        -> "Kopfzeile",
      "style.Footer"                        -> "Fußzeile",
      "style.Footnote Text"                 -> "Fußnotentext",
      "style.Endnote Text"                  -> "Endnotentext",
      "style.Body Text"                     -> "Textkörper",
      "table-style.Normal Table"            -> "Normale Tabelle",
      "table-style.Table Grid"              -> "Tabellenraster",
      "table-style.Plain Table 1"           -> "Einfache Tabelle 1",
      "table-style.Grid Table 4 - Accent 1" -> "Gitternetztabelle 4 – Akzent 1"
    ) ++ (1 to 9).map(level => s"style.Heading $level" -> s"Überschrift $level") ++
      (1 to 9).map(level => s"style.TOC $level" -> s"Verzeichnis $level")

  // Home's key tips, English as Word has them where it has them, German as abbreviations
  // (docs/RIBBON-PLAN.md, appendix C).
  private val homeTips: Vector[(String, String, String)] = Vector(
    ("paste", "V", "V"),
    ("cut", "X", "X"),
    ("copy", "C", "C"),
    ("format-painter", "FP", "P"),
    ("font-family", "FF", "SA"),
    ("font-size", "FS", "SG"),
    ("grow-font", "FG", "SV"),
    ("shrink-font", "FK", "SK"),
    ("clear-formatting", "E", "L"),
    ("bold", "1", "1"),
    ("italic", "2", "2"),
    ("underline", "3", "3"),
    ("strike", "4", "4"),
    ("subscript", "5", "5"),
    ("superscript", "6", "6"),
    ("highlight", "I", "H"),
    ("text-color", "FC", "SF"),
    ("font-dialog", "FN", "SD"),
    ("bullets", "U", "AU"),
    ("numbering", "N", "N"),
    ("multilevel-menu", "M", "M"),
    ("indent-decrease", "AO", "EV"),
    ("indent-increase", "AI", "EG"),
    ("alignment:0", "AL", "AL"),
    ("alignment:1", "AC", "AZ"),
    ("alignment:2", "AR", "AR"),
    ("alignment:3", "AJ", "AB"),
    ("line-spacing", "K", "Z"),
    ("paragraph-dialog", "PG", "AD"),
    ("style", "L", "F"),
    ("find-replace", "FD", "SU"),
    ("select-all", "SL", "AM")
  )

  /** The controls whose key tips the ribbon's texts fix, by tab. */
  private[actions] val fixedTips: Map[String, Vector[String]] = Map("home" -> homeTips.map(_._1))

  private def table(pick: ((String, String, String)) => String): Map[String, String] =
    labels.map(entry => entry._1 -> pick(entry)).toMap ++
      tips.map(entry => s"tip.${entry._1}" -> pick(entry)) ++
      homeTips.map(entry => s"keytip.home.${entry._1}" -> pick(entry))

  /** The words in English. */
  lazy val English: Map[String, String] = table(_._2)

  /** The words in German. */
  lazy val German: Map[String, String] =
    table(_._3) ++ hyphens.map((word, broken) => s"hyphen.$word" -> broken) ++
      styles.map((name, german) => s"name.$name" -> german)

  /** `text` with the words of its language beneath it: German for `de`, else English. */
  def over(text: ActionText): ActionText =
    text.orElse(if text.language == "de" then German else English)

  /** A label as the ribbon writes it: with the soft hyphens the texts give it. */
  private[actions] def written(text: ActionText)(label: String): String =
    val key    = s"hyphen.$label"
    val broken = text(key)
    if broken == key then label else broken

  /** What an option or a gallery's entry is called: by the texts, or as it is. */
  private[actions] def named(text: ActionText)(id: String, label: String): String =
    val key = s"name.$id.$label"
    Some(text(key)).filter(_ != key).getOrElse(label)

  /** The help line of a control, if the texts have one. */
  private[actions] def tip(text: ActionText, id: String): Option[String] =
    val key = s"tip.$id"
    Some(text(key)).filter(_ != key)
