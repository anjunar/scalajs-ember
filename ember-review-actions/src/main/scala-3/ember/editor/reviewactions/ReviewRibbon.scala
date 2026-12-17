package ember.editor.reviewactions

import ember.editor.actions.EditorParts
import ember.editor.ribbon.*
import ember.editor.ribbon.ControlSize.*

/** Where the review's items go in a ribbon, and the ribbon's words for them (docs/RIBBON-PLAN.md,
  * 5.4, 6.1 and 6.3).
  */
private[reviewactions] object ReviewRibbon:

  private def large(id: String): Column = Column.Tall(new Control.Button(id, Large))

  private def medium(id: String): Control = new Control.Button(id, Medium)

  private def split(id: String, more: String, size: ControlSize): Control =
    new Control.Split(id, Vector(MenuEntry.Item(id), MenuEntry.Item(more)), size)

  private val place: Place = Place.After("mailings", "references", "layout", "insert")

  /** The Review tab, the comment on Insert and the reviewing pane on View. */
  def review(parts: EditorParts): RibbonFragment =
    val text                     = parts.text
    val display                  = new Control.Choice("review-display", ChoiceForm.Dropdown, Medium)
    def steps(size: ControlSize) = Column.stack(
      new Control.Button("previous-change", size),
      new Control.Button("next-change", size)
    )
    def comments = new RibbonGroup(
      "comments",
      text("ribbon-group-comments"),
      Vector(GroupLayout.of(large("new-comment"))),
      icon = Some("add_comment")
    )
    new RibbonFragment()
      .withTabs(
        new RibbonTab(
          "review",
          text("ribbon-tab-review"),
          Vector(
            comments,
            new RibbonGroup(
              "tracking",
              text("ribbon-group-tracking"),
              Vector(
                GroupLayout.of(
                  large("track-changes"),
                  Column.stack(display, medium("reviewing-pane"))
                ),
                GroupLayout.of(
                  Column.stack(medium("track-changes"), display, medium("reviewing-pane"))
                )
              ),
              icon = Some("track_changes"),
              essentials = Vector("track-changes")
            ),
            new RibbonGroup(
              "changes",
              text("ribbon-group-changes"),
              Vector(
                GroupLayout.of(
                  Column.Tall(split("accept", "accept-all", Large)),
                  Column.Tall(split("reject", "reject-all", Large)),
                  steps(Medium)
                ),
                GroupLayout.of(
                  Column.stack(
                    split("accept", "accept-all", Medium),
                    split("reject", "reject-all", Medium)
                  ),
                  steps(Small)
                )
              ),
              icon = Some("check"),
              essentials = Vector("accept", "reject")
            )
          ),
          scaling = Vector("changes", "tracking", "compare", "changes", "tracking", "comments"),
          touch = Vector(
            "track-changes",
            "accept",
            "reject",
            "previous-change",
            "next-change",
            "new-comment"
          )
        ) -> place
      )
      .withGroups(
        ("insert", comments, Place.After("links", "illustrations", "tables", "pages")),
        (
          "view",
          new RibbonGroup(
            "show",
            text("ribbon-group-show"),
            Vector(GroupLayout.of(Column.stack(new Control.Check("reviewing-pane")))),
            icon = Some("visibility")
          ),
          Place.After("views")
        )
      )
      .withIcons(
        Map(
          "review-display"  -> "visibility",
          "reviewing-pane"  -> "view_sidebar",
          "previous-change" -> "arrow_upward",
          "next-change"     -> "arrow_downward",
          "accept"          -> "check",
          "reject"          -> "close",
          "accept-all"      -> "done_all",
          "reject-all"      -> "playlist_remove",
          "new-comment"     -> "add_comment"
        )
      )

  /** Word's Compare on the Review tab, after the changes; with the review or without it. */
  def compare(parts: EditorParts): RibbonFragment =
    val text = parts.text
    new RibbonFragment()
      .withTabs(
        new RibbonTab(
          "review",
          text("ribbon-tab-review"),
          Vector(
            new RibbonGroup(
              "compare",
              text("ribbon-group-compare"),
              Vector(GroupLayout.of(large("compare-documents"))),
              icon = Some("two_pager")
            )
          )
        ) -> place
      )
      .withIcons(Map("compare-documents" -> "two_pager"))

  /** Word's Protect on the Review tab, after Compare and the changes wherever the addition stands
    * among the others; with the review or without it. The set of drawings has no lock: Restrict
    * Editing wears the page one only looks at (F-RB16).
    */
  def protect(parts: EditorParts): RibbonFragment =
    val text = parts.text
    new RibbonFragment()
      .withTabs(
        // The tab, where no other addition brought it; its groups are placed below.
        new RibbonTab(
          "review",
          text("ribbon-tab-review"),
          Vector.empty,
          scaling = Vector("protect")
        )
          -> place
      )
      .withGroups(
        (
          "review",
          new RibbonGroup(
            "protect",
            text("ribbon-group-protect"),
            Vector(GroupLayout.of(large("restrict-editing"))),
            icon = Some("preview")
          ),
          Place.After("compare", "changes", "tracking", "comments")
        )
      )
      .withIcons(Map("restrict-editing" -> "preview"))

  private val entries: Vector[(String, String, String)] = Vector(
    ("ribbon-tab-review", "Review", "Überprüfen"),
    ("ribbon-group-comments", "Comments", "Kommentare"),
    ("ribbon-group-tracking", "Tracking", "Nachverfolgung"),
    ("ribbon-group-changes", "Changes", "Änderungen"),
    ("ribbon-group-compare", "Compare", "Vergleichen"),
    ("ribbon-group-protect", "Protect", "Schützen"),
    (
      "tip.track-changes",
      "Records every change until it is accepted or rejected.",
      "Zeichnet jede Änderung auf, bis sie angenommen oder abgelehnt ist."
    ),
    (
      "tip.review-display",
      "How changes are shown: with every mark, a few, none, or as it was.",
      "Wie Änderungen erscheinen: mit allen Markups, einfach, ohne oder wie im Original."
    ),
    (
      "tip.reviewing-pane",
      "Lists the changes and the comments beside the text.",
      "Listet die Änderungen und Kommentare neben dem Text auf."
    ),
    ("tip.previous-change", "Goes to the change before.", "Geht zur Änderung davor."),
    ("tip.next-change", "Goes to the next change.", "Geht zur nächsten Änderung."),
    (
      "tip.accept",
      "Takes the change over. The arrow accepts them all.",
      "Übernimmt die Änderung. Der Pfeil nimmt alle an."
    ),
    (
      "tip.reject",
      "Undoes the change. The arrow rejects them all.",
      "Macht die Änderung rückgängig. Der Pfeil lehnt alle ab."
    ),
    ("tip.accept-all", "Takes every change over.", "Übernimmt alle Änderungen."),
    ("tip.reject-all", "Undoes every change.", "Macht alle Änderungen rückgängig."),
    (
      "tip.new-comment",
      "Adds a remark to the selected text.",
      "Fügt dem markierten Text eine Anmerkung hinzu."
    ),
    (
      "tip.compare-documents",
      "Shows the differences of two versions as tracked changes.",
      "Zeigt die Unterschiede zweier Fassungen als nachverfolgte Änderungen."
    ),
    (
      "tip.restrict-editing",
      "Limits what may be changed in the document, with a password if wanted.",
      "Schränkt ein, was im Dokument geändert werden darf, auf Wunsch mit Kennwort."
    )
  )

  def texts(language: String): Map[String, String] =
    entries
      .map((key, english, german) => key -> (if language == "de" then german else english))
      .toMap
