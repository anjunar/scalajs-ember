package ember.editor.languages

import com.anjunar.scalaee.ui.i18n.RuntimeMessage
import ember.editor.actions.ActionText
import ember.editor.control.EditorMessages

/** Ember's words in German. The labels are in the modules themselves, beside the English ones. */
object German extends EditorLanguage:

  val tag: String = "de"

  def labels: Map[String, String] = Map.empty

  override def text: ActionText = ActionText.German

  lazy val messages: Vector[(RuntimeMessage, String)] = Vector(
    EditorMessages.history             -> "Verlauf",
    EditorMessages.undo                -> "Rückgängig",
    EditorMessages.redo                -> "Wiederholen",
    EditorMessages.text                -> "Text",
    EditorMessages.bold                -> "Fett",
    EditorMessages.italic              -> "Kursiv",
    EditorMessages.inlineCode          -> "Code im Text",
    EditorMessages.paragraph           -> "Absatz",
    EditorMessages.heading1            -> "Überschrift 1",
    EditorMessages.heading2            -> "Überschrift 2",
    EditorMessages.heading3            -> "Überschrift 3",
    EditorMessages.quote               -> "Zitat",
    EditorMessages.unquote             -> "Zitat aufheben",
    EditorMessages.lists               -> "Listen",
    EditorMessages.bulletList          -> "Aufzählung",
    EditorMessages.orderedList         -> "Nummerierte Liste",
    EditorMessages.indent              -> "Einzug vergrößern",
    EditorMessages.outdent             -> "Einzug verkleinern",
    EditorMessages.insert              -> "Einfügen",
    EditorMessages.link                -> "Link",
    EditorMessages.editImage           -> "Bild bearbeiten",
    EditorMessages.codeBlock           -> "Codeblock",
    EditorMessages.insertTable         -> "Tabelle einfügen",
    EditorMessages.uploadImage         -> "Bild hochladen",
    EditorMessages.rule                -> "Horizontale Linie",
    EditorMessages.table               -> "Tabelle",
    EditorMessages.rowAbove            -> "Zeile darüber einfügen",
    EditorMessages.rowBelow            -> "Zeile darunter einfügen",
    EditorMessages.columnBefore        -> "Spalte davor einfügen",
    EditorMessages.columnAfter         -> "Spalte danach einfügen",
    EditorMessages.deleteRow           -> "Zeile löschen",
    EditorMessages.deleteColumn        -> "Spalte löschen",
    EditorMessages.deleteTable         -> "Tabelle löschen",
    EditorMessages.editText            -> "Text bearbeiten",
    EditorMessages.editLink            -> "Link bearbeiten",
    EditorMessages.address             -> "Adresse",
    EditorMessages.title               -> "Titel",
    EditorMessages.removeLink          -> "Link entfernen",
    EditorMessages.insertImage         -> "Bild einfügen",
    EditorMessages.imageAddress        -> "Adresse des Bildes",
    EditorMessages.alternativeText     -> "Alternativtext",
    EditorMessages.imageWidth          -> "Breite in Pixeln (leer für die Originalgröße)",
    EditorMessages.invalidWidth        -> "Geben Sie eine Bildbreite zwischen 1 und 100000 ein.",
    EditorMessages.invalidImageAddress -> "Die Adresse des Bildes ist nicht erlaubt.",
    EditorMessages.missingUploader     -> "Es ist kein Hochladen von Bildern eingerichtet.",
    EditorMessages.closeDialog         -> "Schließen Sie zuerst den offenen Dialog.",
    EditorMessages.noLongerEditable    -> "Der Editor lässt sich nicht mehr bearbeiten.",
    EditorMessages.apply               -> "Übernehmen",
    EditorMessages.cancel              -> "Abbrechen",
    EditorMessages.edit                -> "Bearbeiten",
    EditorMessages.readonly            -> "Schreibgeschützt",
    EditorMessages.visual              -> "Visuell",
    EditorMessages.markdown            -> "Markdown",
    EditorMessages.view                -> "Ansicht des Editors",
    EditorMessages.toolbar             -> "Symbolleiste des Editors",
    EditorMessages.formatting          -> "Formatierung",
    EditorMessages.moreTools           -> "Weitere Werkzeuge",
    EditorMessages.closeTools          -> "Werkzeuge schließen",
    EditorMessages.invalidImages -> "Bilder brauchen eine interne URL und auf Wunsch eine positive Breite in Pixeln.",
    EditorMessages.unavailable -> "Der visuelle Editor ist nicht verfügbar.",
    EditorMessages.unsupportedMarkdown -> "HTML und weitere Textauszeichnungen werden im Markdown-Quelltext bearbeitet.",
    EditorMessages.unsupportedImageWidth -> "Die Bildbreite liegt außerhalb des erlaubten Bereichs.",
    EditorMessages.invalidImageReference -> "Adresse oder Breite des Bildes ist ungültig.",
    EditorMessages.uploading(0)          -> "Bilder werden hochgeladen: {count}…",
    EditorMessages.markdownFallback("")  -> "Markdown-Ansicht: {reason}"
  )
