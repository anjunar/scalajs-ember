package ember.editor.actions

/** The labels of the document actions and dialogs, by key (docs/WORD-LEVEL-PLAN.md, 5.12: labels
  * are keys the application resolves; English and German ship). A key without an entry is its own
  * label.
  *
  * @param language
  *   the language of the labels, as a tag: what the editor names other things in, a section break
  *   in the flow view among them
  */
final class ActionText(entries: Map[String, String], val language: String = "en"):

  def apply(key: String): String = entries.getOrElse(key, key)

  /** The keys this text has a label for. */
  def keys: Set[String] = entries.keySet

  /** The label of `key` with `%s` replaced by `value`. */
  def apply(key: String, value: String): String = apply(key).replace("%s", value)

  /** This text with other entries over it: an application's own words for some keys. */
  def ++(other: Map[String, String]): ActionText = new ActionText(entries ++ other, language)

  /** This text with `defaults` for the keys it does not have: the labels of an addition, such as
    * the page module's Layout group, which an application's own entries still override.
    */
  def orElse(defaults: Map[String, String]): ActionText =
    new ActionText(defaults ++ entries, language)

object ActionText:

  /** The keys, each with its English and German label. */
  private val table: Vector[(String, String, String)] = Vector(
    ("toolbar", "Formatting", "Formatierung"),
    ("history", "History", "Verlauf"),
    ("undo", "Undo", "Rückgängig"),
    ("redo", "Redo", "Wiederholen"),
    ("styles", "Styles", "Formatvorlagen"),
    ("style", "Style", "Formatvorlage"),
    ("font", "Font", "Schriftart"),
    ("font-family", "Font", "Schriftart"),
    ("font-size", "Font size", "Schriftgrad"),
    ("bold", "Bold", "Fett"),
    ("italic", "Italic", "Kursiv"),
    ("underline", "Underline", "Unterstrichen"),
    ("strike", "Strikethrough", "Durchgestrichen"),
    ("superscript", "Superscript", "Hochgestellt"),
    ("subscript", "Subscript", "Tiefgestellt"),
    ("text-color", "Font colour", "Schriftfarbe"),
    ("highlight", "Highlight", "Texthervorhebungsfarbe"),
    ("clear-formatting", "Clear formatting", "Formatierung löschen"),
    ("font-dialog", "Font…", "Schriftart…"),
    ("paragraph", "Paragraph", "Absatz"),
    ("alignment", "Alignment", "Ausrichtung"),
    ("align-start", "Align left", "Linksbündig"),
    ("align-center", "Center", "Zentriert"),
    ("align-end", "Align right", "Rechtsbündig"),
    ("align-justify", "Justify", "Blocksatz"),
    ("line-spacing", "Line spacing", "Zeilenabstand"),
    ("bullets", "Bullets", "Aufzählungszeichen"),
    ("numbering", "Numbering", "Nummerierung"),
    ("multilevel", "Multilevel list", "Liste mit mehreren Ebenen"),
    ("number-headings", "Number headings", "Überschriften nummerieren"),
    ("restart-numbering", "Restart at 1", "Neu beginnen mit 1"),
    ("continue-numbering", "Continue numbering", "Nummerierung fortsetzen"),
    ("indent-increase", "Increase indent", "Einzug vergrößern"),
    ("indent-decrease", "Decrease indent", "Einzug verkleinern"),
    ("paragraph-dialog", "Paragraph…", "Absatz…"),
    ("automatic", "Automatic", "Automatisch"),
    ("none", "None", "Keine"),
    ("ok", "OK", "OK"),
    ("cancel", "Cancel", "Abbrechen"),
    ("font-style", "Font style", "Schriftschnitt"),
    ("underline-style", "Underline style", "Unterstreichungsart"),
    ("underline-color", "Underline colour", "Farbe der Unterstreichung"),
    ("effects", "Effects", "Effekte"),
    ("small-caps", "Small caps", "Kapitälchen"),
    ("all-caps", "All caps", "Großbuchstaben"),
    ("hidden", "Hidden", "Ausgeblendet"),
    ("underline-single", "Single", "Einfach"),
    ("underline-double", "Double", "Doppelt"),
    ("underline-thick", "Thick", "Dick"),
    ("underline-dotted", "Dotted", "Gepunktet"),
    ("underline-dashed", "Dashed", "Gestrichelt"),
    ("underline-wave", "Wave", "Wellenlinie"),
    ("underline-words", "Words only", "Nur Wörter"),
    ("indentation", "Indentation", "Einzug"),
    ("indent-start", "Left", "Links"),
    ("indent-end", "Right", "Rechts"),
    ("special", "Special", "Sondereinzug"),
    ("special-none", "(none)", "(ohne)"),
    ("special-first-line", "First line", "Erste Zeile"),
    ("special-hanging", "Hanging", "Hängend"),
    ("by", "By", "Um"),
    ("spacing", "Spacing", "Abstand"),
    ("space-before", "Before", "Vor"),
    ("space-after", "After", "Nach"),
    ("line-rule", "Line spacing", "Zeilenabstand"),
    ("line-single", "Single", "Einfach"),
    ("line-one-and-half", "1.5 lines", "1,5 Zeilen"),
    ("line-double", "Double", "Doppelt"),
    ("line-at-least", "At least", "Mindestens"),
    ("line-exactly", "Exactly", "Genau"),
    ("line-multiple", "Multiple", "Mehrfach"),
    ("at", "At", "Von"),
    (
      "contextual-spacing",
      "Don't add space between paragraphs of the same style",
      "Keinen Abstand zwischen Absätzen gleicher Formatierung einfügen"
    ),
    ("table", "Table", "Tabelle"),
    ("insert-table", "Insert table", "Tabelle einfügen"),
    ("insert-row-above", "Insert above", "Oberhalb einfügen"),
    ("insert-row-below", "Insert below", "Unterhalb einfügen"),
    ("insert-column-left", "Insert left", "Links einfügen"),
    ("insert-column-right", "Insert right", "Rechts einfügen"),
    ("delete-row", "Delete rows", "Zeilen löschen"),
    ("delete-column", "Delete columns", "Spalten löschen"),
    ("delete-table", "Delete table", "Tabelle löschen"),
    ("merge-cells", "Merge cells", "Zellen verbinden"),
    ("split-cell", "Split cells", "Zellen teilen"),
    ("table-style", "Table style", "Tabellenformatvorlage"),
    ("mixed", "(mixed)", "(gemischt)"),
    ("font-style-regular", "Regular", "Standard"),
    ("font-style-italic", "Italic", "Kursiv"),
    ("font-style-bold", "Bold", "Fett"),
    ("font-style-bold-italic", "Bold italic", "Fett kursiv"),
    ("general", "General", "Allgemein"),
    ("unchanged", "(unchanged)", "(unverändert)"),
    ("length-unit", "in", "cm"),
    ("decimal", ".", ","),
    ("not-a-size", "Not a font size: %s", "Kein Schriftgrad: %s"),
    ("not-a-font", "Not a font name: %s", "Kein Schriftname: %s"),
    ("not-a-length", "%s: not a length", "%s: keine gültige Maßangabe"),
    ("not-a-number", "%s: not a number", "%s: keine gültige Zahl"),
    ("short-bold", "B", "F"),
    ("short-italic", "I", "K"),
    ("short-underline", "U", "U"),
    ("short-strike", "abc", "abc"),
    ("short-superscript", "x²", "x²"),
    ("short-subscript", "x₂", "x₂"),
    ("editing", "Editing", "Bearbeiten"),
    ("find-replace", "Find and Replace…", "Suchen und Ersetzen…"),
    ("find-replace-title", "Find and Replace", "Suchen und Ersetzen"),
    ("find-what", "Find what", "Suchen nach"),
    ("replace-with", "Replace with", "Ersetzen durch"),
    ("search-options", "Search options", "Suchoptionen"),
    ("match-case", "Match case", "Groß-/Kleinschreibung beachten"),
    ("whole-words", "Find whole words only", "Nur ganzes Wort suchen"),
    ("use-regex", "Use regular expressions", "Reguläre Ausdrücke verwenden"),
    ("find-next", "Find Next", "Weitersuchen"),
    ("replace", "Replace", "Ersetzen"),
    ("replace-all", "Replace All", "Alle ersetzen"),
    ("close", "Close", "Schließen"),
    ("match-position", "Match %s", "Treffer %s"),
    ("match-count", "%s matches", "%s Treffer"),
    ("not-found", "The search item was not found.", "Das Suchelement wurde nicht gefunden."),
    ("find-nothing", "Type what to find.", "Geben Sie ein, wonach gesucht werden soll."),
    ("not-a-pattern", "Not a regular expression: %s", "Kein regulärer Ausdruck: %s"),
    ("replaced-count", "All done. %s replacements made.", "Fertig. %s Ersetzungen vorgenommen."),
    ("spelling", "Spelling", "Rechtschreibung"),
    ("spelling-ignore-all", "Ignore All", "Alle ignorieren"),
    ("spelling-none", "(No Spelling Suggestions)", "(Keine Rechtschreibvorschläge)"),
    ("status", "Status bar", "Statusleiste"),
    ("status-page", "Page %s of %s", "Seite %s von %s"),
    ("status-word", "%s word", "%s Wort"),
    ("status-words", "%s words", "%s Wörter"),
    ("status-language", "Language", "Sprache"),
    ("zoom", "Zoom", "Zoom"),
    ("zoom-in", "Zoom in", "Vergrößern"),
    ("zoom-out", "Zoom out", "Verkleinern"),
    ("view", "View", "Ansicht"),
    ("view-pages", "Print Layout", "Drucklayout"),
    ("view-flow", "Draft", "Entwurf"),
    ("ruler", "Ruler", "Lineal"),
    ("ruler-first-line", "First Line Indent", "Erstzeileneinzug"),
    ("ruler-hanging", "Hanging Indent", "Hängender Einzug"),
    ("ruler-start", "Left Indent", "Linker Einzug"),
    ("ruler-end", "Right Indent", "Rechter Einzug"),
    ("ruler-tab", "Tab stop: %s", "Tabstopp: %s"),
    (
      "not-available",
      "The editor takes no changes now.",
      "Der Editor nimmt gerade keine Änderungen an."
    )
  )

  val English: ActionText = new ActionText(table.map((key, en, _) => key -> en).toMap)

  val German: ActionText = new ActionText(table.map((key, _, de) => key -> de).toMap, "de")

  /** The text for a language tag: German for `de`, English for anything else. `EditorLanguage` of
    * `ember-languages` has further ones.
    */
  def forLanguage(tag: String): ActionText =
    if tag.toLowerCase.startsWith("de") then German else English
