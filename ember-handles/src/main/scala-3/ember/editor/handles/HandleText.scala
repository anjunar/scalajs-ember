package ember.editor.handles

/** The words of the handles, in English and German (WL11): their commands, the names screen readers
  * give the handles, and what the keys do. An application's own entries win (`ActionText.orElse`).
  */
object HandleText:

  private val entries: Vector[(String, String, String)] = Vector(
    ("handles", "Picture and table", "Bild und Tabelle"),
    ("image-crop", "Crop", "Zuschneiden"),
    ("image-rotate-right", "Rotate right 90°", "Rechts drehen 90°"),
    ("image-rotate-left", "Rotate left 90°", "Links drehen 90°"),
    ("image-reset-size", "Reset picture and size", "Bild und Größe zurücksetzen"),
    ("table-select", "Select table", "Tabelle auswählen"),
    ("no-picture", "No picture is selected.", "Es ist kein Bild ausgewählt."),
    ("no-table", "The caret is not in a table.", "Die Einfügemarke steht in keiner Tabelle."),
    // The handles, as a screen reader names them
    ("handle.top-start", "Resize from the top left corner", "Größe an der Ecke oben links ändern"),
    ("handle.top", "Resize from the top", "Größe oben ändern"),
    ("handle.top-end", "Resize from the top right corner", "Größe an der Ecke oben rechts ändern"),
    ("handle.end", "Resize from the right", "Größe rechts ändern"),
    (
      "handle.bottom-end",
      "Resize from the bottom right corner",
      "Größe an der Ecke unten rechts ändern"
    ),
    ("handle.bottom", "Resize from the bottom", "Größe unten ändern"),
    (
      "handle.bottom-start",
      "Resize from the bottom left corner",
      "Größe an der Ecke unten links ändern"
    ),
    ("handle.start", "Resize from the left", "Größe links ändern"),
    ("handle.rotate", "Rotate", "Drehen"),
    ("crop.top-start", "Crop from the top left corner", "An der Ecke oben links zuschneiden"),
    ("crop.top", "Crop from the top", "Oben zuschneiden"),
    ("crop.top-end", "Crop from the top right corner", "An der Ecke oben rechts zuschneiden"),
    ("crop.end", "Crop from the right", "Rechts zuschneiden"),
    (
      "crop.bottom-end",
      "Crop from the bottom right corner",
      "An der Ecke unten rechts zuschneiden"
    ),
    ("crop.bottom", "Crop from the bottom", "Unten zuschneiden"),
    (
      "crop.bottom-start",
      "Crop from the bottom left corner",
      "An der Ecke unten links zuschneiden"
    ),
    ("crop.start", "Crop from the left", "Links zuschneiden"),
    ("picture-frame", "Selected picture", "Ausgewähltes Bild"),
    (
      "picture-keys",
      "Shift+arrow keys resize, Alt+Shift+arrow keys change one side, Alt+Left and Alt+Right rotate, the arrow keys move a floating picture; Ctrl makes each step finer.",
      "Umschalt+Pfeiltasten ändern die Größe, Alt+Umschalt+Pfeiltasten eine Seite, Alt+Links und Alt+Rechts drehen, die Pfeiltasten verschieben ein frei stehendes Bild; mit Strg werden die Schritte feiner."
    ),
    (
      "crop-keys",
      "Crop mode: the arrow keys move the left and top edges, Shift+arrow keys the right and bottom edges; Enter or Escape ends it.",
      "Zuschneiden: Die Pfeiltasten verschieben den linken und oberen Rand, Umschalt+Pfeiltasten den rechten und unteren; Eingabe oder Esc beendet es."
    ),
    // The handles of a table
    ("table-move-handle", "Select or move the table", "Tabelle auswählen oder verschieben"),
    ("table-resize-handle", "Resize the table", "Tabellengröße ändern"),
    ("row-height-handle", "Row height", "Zeilenhöhe"),
    ("insert-row-here", "Insert a row here", "Hier eine Zeile einfügen"),
    ("insert-column-here", "Insert a column here", "Hier eine Spalte einfügen"),
    ("context-menu", "Context menu", "Kontextmenü")
  )

  /** The entries in `language`, a tag such as `de` or `en-GB`; English for any other. */
  def forLanguage(language: String): Map[String, String] =
    val german = language.toLowerCase.startsWith("de")
    entries.map((key, english, deutsch) => key -> (if german then deutsch else english)).toMap
