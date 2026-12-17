package ember.editor.reviewactions

import ember.editor.actions.ActionText

/** The labels of the Review group and the review pane, in English and German, as Word names them.
  * They go under an editor's [[ActionText]], whose own entries win.
  */
object ReviewText:

  private val entries: Vector[(String, String, String)] = Vector(
    ("review", "Review", "Überprüfen"),
    ("track-changes", "Track Changes", "Änderungen nachverfolgen"),
    ("review-display", "Display for Review", "Zur Überprüfung anzeigen"),
    ("all-markup", "All Markup", "Alle Markups"),
    ("simple-markup", "Simple Markup", "Einfaches Markup"),
    ("final", "No Markup", "Kein Markup"),
    ("original", "Original", "Original"),
    ("reviewing-pane", "Reviewing Pane", "Überarbeitungsbereich"),
    ("previous-change", "Previous Change", "Vorherige Änderung"),
    ("next-change", "Next Change", "Nächste Änderung"),
    ("accept", "Accept", "Annehmen"),
    ("reject", "Reject", "Ablehnen"),
    ("accept-all", "Accept All Changes", "Alle Änderungen annehmen"),
    ("reject-all", "Reject All Changes", "Alle Änderungen ablehnen"),
    ("new-comment", "New Comment", "Neuer Kommentar"),
    ("comment-text", "Comment", "Kommentar"),
    ("no-comment-text", "Write the comment first.", "Schreiben Sie zuerst den Kommentar."),
    ("no-change", "There is no change here.", "Hier gibt es keine Änderung."),
    ("changes", "Changes", "Änderungen"),
    ("comments", "Comments", "Kommentare"),
    ("no-changes", "No changes and no comments.", "Keine Änderungen und keine Kommentare."),
    ("insertion", "Inserted", "Eingefügt"),
    ("deletion", "Deleted", "Gelöscht"),
    ("formatting", "Formatted", "Formatiert"),
    ("paragraph-insertion", "Inserted paragraph", "Absatz eingefügt"),
    ("paragraph-deletion", "Deleted paragraph mark", "Absatzmarke gelöscht"),
    ("block-formatting", "Formatted paragraph", "Absatz formatiert"),
    ("row-insertion", "Inserted row", "Zeile eingefügt"),
    ("row-deletion", "Deleted row", "Zeile gelöscht"),
    ("reply", "Reply", "Antworten"),
    ("resolve", "Resolve", "Lösen"),
    ("reopen", "Reopen", "Erneut öffnen"),
    ("delete-thread", "Delete", "Löschen"),
    ("resolved", "Resolved", "Gelöst"),
    ("go-to", "Go to", "Gehe zu"),
    ("reply-text", "Reply", "Antwort"),
    ("compare", "Compare", "Vergleichen"),
    ("compare-documents", "Compare Documents", "Dokumente vergleichen"),
    ("compare-original", "Original document", "Originaldokument"),
    ("compare-revised", "Revised document", "Überarbeitetes Dokument"),
    ("compare-label", "Label changes with", "Änderungen markieren mit"),
    ("compare-current", "This document as it is", "Dieses Dokument, wie es ist"),
    ("compare-as-opened", "This document as opened", "Dieses Dokument, wie geöffnet"),
    (
      "compare-same",
      "Choose two different documents.",
      "Wählen Sie zwei verschiedene Dokumente."
    ),
    (
      "compare-original-changes",
      "The original document has tracked changes. Accept or reject them first.",
      "Das Originaldokument enthält nachverfolgte Änderungen. Nehmen Sie sie zuerst an oder lehnen Sie sie ab."
    ),
    (
      "compare-revised-changes",
      "The revised document has tracked changes. Accept or reject them first.",
      "Das überarbeitete Dokument enthält nachverfolgte Änderungen. Nehmen Sie sie zuerst an oder lehnen Sie sie ab."
    ),
    ("protect", "Protect", "Schützen"),
    ("restrict-editing", "Restrict Editing", "Bearbeitung einschränken"),
    ("protect-start", "Start Enforcing Protection", "Schutz anwenden"),
    ("protect-stop", "Stop Protection", "Schutz aufheben"),
    ("protect-restriction", "Editing restrictions", "Bearbeitungseinschränkungen"),
    ("protect-read-only", "No changes (Read only)", "Keine Änderungen (Schreibgeschützt)"),
    ("protect-tracked-changes", "Tracked changes", "Überarbeitungen"),
    ("protect-comments", "Comments", "Kommentare"),
    ("protect-forms", "Filling in forms", "Ausfüllen von Formularen"),
    ("protect-password-section", "Password (optional)", "Kennwort (optional)"),
    ("protect-password", "Enter new password", "Neues Kennwort eingeben"),
    (
      "protect-confirmation",
      "Reenter password to confirm",
      "Kennwort zur Bestätigung erneut eingeben"
    ),
    ("protect-password-only", "Password", "Kennwort"),
    (
      "protect-mismatch",
      "The passwords do not match.",
      "Die Kennwörter stimmen nicht überein."
    ),
    ("protect-wrong-password", "The password is incorrect.", "Das Kennwort ist falsch."),
    (
      "protect-already",
      "The document is protected already.",
      "Das Dokument ist bereits geschützt."
    ),
    ("unprotect", "Stop Protection", "Schutz aufheben")
  )

  /** The labels in English. */
  val English: Map[String, String] = entries.map((key, english, _) => key -> english).toMap

  /** The labels in German. */
  val German: Map[String, String] = entries.map((key, _, german) => key -> german).toMap

  /** `text` with the labels of its language beneath it: German for `de`, else English. */
  def over(text: ActionText): ActionText =
    text.orElse(if text.language == "de" then German else English)
