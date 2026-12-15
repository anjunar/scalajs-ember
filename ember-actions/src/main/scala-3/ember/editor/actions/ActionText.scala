package ember.editor.actions

/** The labels of the document actions and dialogs, by key (docs/WORD-LEVEL-PLAN.md, 5.12: labels
  * are keys the application resolves; English and German ship). A key without an entry is its own
  * label.
  */
final class ActionText(entries: Map[String, String]):

  def apply(key: String): String = entries.getOrElse(key, key)

  /** This text with other entries over it: an application's own words for some keys. */
  def ++(other: Map[String, String]): ActionText = new ActionText(entries ++ other)

object ActionText:

  /** The keys, each with its English and German label. */
  private val table: Vector[(String, String, String)] = Vector(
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
    ("mixed", "(mixed)", "(gemischt)")
  )

  val English: ActionText = new ActionText(table.map((key, en, _) => key -> en).toMap)

  val German: ActionText = new ActionText(table.map((key, _, de) => key -> de).toMap)

  /** The text for a language tag: German for `de`, English for anything else. */
  def forLanguage(tag: String): ActionText =
    if tag.toLowerCase.startsWith("de") then German else English
