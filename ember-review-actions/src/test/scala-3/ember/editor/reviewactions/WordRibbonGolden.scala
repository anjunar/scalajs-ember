package ember.editor.reviewactions

/** The Word profile's ribbon as `RibbonPrinter` writes it: the golden text of `WordRibbonSpec`. */
private[reviewactions] object WordRibbonGolden:

  /** The items of the additions' toolbar groups, in the additions' order: the ids of 3.3 and WL10,
    * which applications name.
    */
  val additionIds: Vector[Vector[String]] = Vector(
    Vector(
      "margins",
      "orientation",
      "page-size",
      "columns",
      "breaks",
      "line-numbers",
      "suppress-line-numbers",
      "hyphenation",
      "page-setup",
      "text-box",
      "position",
      "wrap-text"
    ),
    Vector("header", "footer", "page-number", "date-time"),
    Vector(
      "different-first-page",
      "odd-even",
      "link-to-previous",
      "remove-header-footer",
      "close-header-footer"
    ),
    Vector(
      "table-of-contents",
      "insert-footnote",
      "insert-endnote",
      "go-to-note",
      "convert-note",
      "insert-caption",
      "cross-reference"
    ),
    Vector(
      "select-recipients",
      "insert-merge-field",
      "preview-results",
      "go-to-record",
      "finish-merge",
      "end-mail-merge"
    ),
    Vector(
      "track-changes",
      "review-display",
      "reviewing-pane",
      "previous-change",
      "next-change",
      "accept",
      "reject",
      "accept-all",
      "reject-all",
      "new-comment"
    ),
    Vector("compare-documents"),
    Vector("restrict-editing")
  )

  val text: String =
    """|quick access: undo, redo
      |tab home "Start"
      |  shrinks: styles, styles, editing, clipboard, styles, font, paragraph, styles, font, styles, editing, clipboard, paragraph, font
      |  touch: bold, italic, underline, highlight, text-color, bullets, numbering, indent-decrease, indent-increase, alignment, style
      |  group clipboard "Zwischen-ablage", icon content_paste
      |    0: paste:L split(paste, paste-plain) | cut:M / copy:M / format-painter:M
      |    1: paste:L split(paste, paste-plain) | cut:S / copy:S / format-painter:S
      |    line: paste, format-painter
      |  group font "Schriftart", icon text_format, launcher font-dialog
      |    0: {font-family:field 136 font-size:field 54 grow-font:S shrink-font:S · clear-formatting:S ; bold:S italic:S underline:S strike:S subscript:S superscript:S · highlight:colour suggested text-color:colour tints}
      |    1: {font-family:field 118 font-size:field 54 ; bold:S italic:S underline:S strike:S subscript:S superscript:S ; highlight:colour suggested text-color:colour tints grow-font:S shrink-font:S clear-formatting:S}
      |    2: {font-family:field 96 font-size:field 50 ; bold:S italic:S underline:S strike:S ; highlight:colour suggested text-color:colour tints more-font:S menu(subscript, superscript, -, grow-font, shrink-font, clear-formatting)}
      |    line: bold, italic, underline, font-size, font-family, text-color, highlight
      |  group paragraph "Absatz", icon format_paragraph, launcher paragraph-dialog
      |    0: {bullets:S numbering:S multilevel-menu:S menu(multilevel, number-headings, -, restart-numbering, continue-numbering) · indent-decrease:S indent-increase:S ; alignment:segmented[4] · line-spacing:S choice[6]}
      |    1: {bullets:S numbering:S multilevel-menu:S menu(multilevel, number-headings, -, restart-numbering, continue-numbering) ; alignment:segmented[4] ; indent-decrease:S indent-increase:S line-spacing:S choice[6]}
      |    line: bullets, numbering, alignment
      |  group styles "Format-vorlagen", icon style
      |    0: style:gallery x6(clear-formatting)
      |    1: style:gallery x5(clear-formatting)
      |    2: style:gallery x4(clear-formatting)
      |    3: style:gallery x3(clear-formatting)
      |    4: style:gallery x2(clear-formatting)
      |    line: style
      |  group editing "Bearbeiten", icon search
      |    0: find-replace:M / select-all:M
      |    1: find-replace:S / select-all:S
      |    line: find-replace
      |tab insert "Einfügen"
      |  shrinks: header-footer, links, symbols, text, header-footer, links, comments, illustrations, pages, tables
      |  touch: table-grid, picture, link, new-comment, page-break, symbol
      |  group pages "Seiten", icon insert_page_break
      |    0: page-break:L
      |    line: page-break
      |  group tables "Tabellen", icon table
      |    0: table-grid:L grid(insert-table-dialog)
      |    line: table-grid
      |  group illustrations "Illustra-tionen", icon image
      |    0: picture:L menu(picture-file, picture-url)
      |    line: picture
      |  group links "Links", icon link
      |    0: link:L split(link, remove-link) | cross-reference:L
      |    1: link:M split(link, remove-link) / cross-reference:M
      |    line: link
      |  group comments "Kommentare", icon add_comment
      |    0: new-comment:L
      |    line: new-comment
      |  group header-footer "Kopf- und Fußzeile", icon page_header
      |    0: header:L | footer:L | page-number:L choice[5]
      |    1: header:M / footer:M / page-number:M choice[5]
      |    line: header, footer, page-number
      |  group text "Text", icon insert_text
      |    0: text-box:L | date-time:L choice[3]
      |    line: text-box, date-time
      |  group symbols "Symbole", icon special_character
      |    0: symbol:L gallery | rule:L
      |    1: symbol:L gallery | rule:S
      |    line: symbol
      |tab layout "Layout"
      |  shrinks: arrange, page-setup, arrange, page-setup, paragraph-layout
      |  touch: margins, orientation, page-size, columns, breaks
      |  group page-setup "Seite einrichten", icon fit_page, launcher page-setup
      |    0: margins:L choice[3](page-setup) | orientation:L choice[2] | page-size:L choice[5] | columns:L choice[3] | breaks:M choice[6] / line-numbers:M choice[4](suppress-line-numbers) / hyphenation:M choice[2]
      |    1: margins:M choice[3](page-setup) / orientation:M choice[2] / page-size:M choice[5] | columns:M choice[3] / breaks:M choice[6] / line-numbers:M choice[4](suppress-line-numbers) | hyphenation:M choice[2]
      |    line: margins, orientation, page-size, columns
      |  group paragraph-layout "Absatz", icon format_paragraph, launcher paragraph-dialog
      |    0: "Einzug" / paragraph-indent-start:stepper 132 "Links" / paragraph-indent-end:stepper 132 "Rechts" | "Abstand" / paragraph-space-before:stepper 132 "Vor" / paragraph-space-after:stepper 132 "Nach"
      |    line: paragraph-indent-start, paragraph-indent-end, paragraph-space-before, paragraph-space-after
      |  group arrange "Anordnen", icon picture_in_picture
      |    0: position:L choice[9] | wrap-text:L choice[7]
      |    1: position:M choice[9] / wrap-text:M choice[7]
      |    line: position, wrap-text
      |tab references "Referenzen"
      |  shrinks: footnotes, captions, footnotes, contents
      |  touch: insert-footnote, table-of-contents, insert-caption, cross-reference
      |  group contents "Inhalts-verzeichnis", icon toc
      |    0: table-of-contents:L
      |    line: table-of-contents
      |  group footnotes "Fußnoten", icon asterisk
      |    0: insert-footnote:L | insert-endnote:M / go-to-note:M choice[4] / convert-note:M
      |    1: insert-footnote:L | insert-endnote:S / go-to-note:S choice[4] / convert-note:S
      |    line: insert-footnote, insert-endnote, go-to-note, convert-note
      |  group captions "Beschrif-tungen", icon subtitles
      |    0: insert-caption:L | cross-reference:L
      |    line: insert-caption, cross-reference
      |tab mailings "Sendungen"
      |  shrinks: finish, finish, preview, write-fields, start-merge
      |  touch: insert-merge-field, preview-results, go-to-record
      |  group start-merge "Seriendruck starten", icon group
      |    0: select-recipients:L
      |    line: select-recipients
      |  group write-fields "Felder einfügen", icon variable_insert
      |    0: insert-merge-field:L
      |    line: insert-merge-field
      |  group preview "Vorschau", icon preview
      |    0: preview-results:L | go-to-record:segmented[4]
      |    line: preview-results, go-to-record
      |  group finish "Fertig stellen", icon merge
      |    0: finish-merge:L | end-mail-merge:M
      |    1: finish-merge:L | end-mail-merge:S
      |    line: finish-merge, end-mail-merge
      |tab review "Überprüfen"
      |  shrinks: changes, tracking, compare, changes, tracking, comments, protect
      |  touch: track-changes, accept, reject, previous-change, next-change, new-comment
      |  group comments "Kommentare", icon add_comment
      |    0: new-comment:L
      |    line: new-comment
      |  group tracking "Nachver-folgung", icon track_changes
      |    0: track-changes:L | review-display:list[4] / reviewing-pane:M
      |    1: track-changes:M / review-display:list[4] / reviewing-pane:M
      |    line: track-changes
      |  group changes "Änderungen", icon check
      |    0: accept:L split(accept, accept-all) | reject:L split(reject, reject-all) | previous-change:M / next-change:M
      |    1: accept:M split(accept, accept-all) / reject:M split(reject, reject-all) | previous-change:S / next-change:S
      |    line: accept, reject
      |  group compare "Vergleichen", icon two_pager
      |    0: compare-documents:L
      |    line: compare-documents
      |  group protect "Schützen", icon lock
      |    0: restrict-editing:L
      |    line: restrict-editing
      |tab view "Ansicht"
      |  shrinks: zoom, zoom, show, views
      |  touch: view-mode, zoom
      |  group views "Ansichten", icon description
      |    0: view-mode:L radio[2]
      |    line: view-mode
      |  group show "Anzeigen", icon visibility
      |    0: show-ruler:check / reviewing-pane:check
      |    line: show-ruler, reviewing-pane
      |  group zoom "Zoom", icon zoom_in
      |    0: zoom-100:L | zoom-page-width:M / zoom-one-page:M / zoom:stepper 112 "Zoom"
      |    1: zoom-100:S / zoom-page-width:S / zoom-one-page:S | zoom:stepper 112 "Zoom"
      |    line: zoom
      |tab table "Tabelle" [while table, select Never]
      |  shrinks: rows-columns, merge, table-format, rows-columns, table-props, cell-alignment, merge
      |  touch: insert-row-below, insert-column-right, merge-cells, split-cell, table-delete, column-alignment
      |  group table-format "Tabellen-format", icon table_chart
      |    0: table-style:list[3] / header-row:check
      |    line: table-style, header-row
      |  group rows-columns "Zeilen und Spalten", icon add_row_below
      |    0: insert-row-above:M / insert-row-below:M | insert-column-left:M / insert-column-right:M | table-delete:L menu(delete-row, delete-column, -, delete-table)
      |    1: insert-row-above:S / insert-row-below:S | insert-column-left:S / insert-column-right:S | table-delete:M menu(delete-row, delete-column, -, delete-table)
      |    line: insert-row-below, insert-column-right
      |  group merge "Zusammen-führen", icon cell_merge
      |    0: merge-cells:M / split-cell:M
      |    1: merge-cells:S / split-cell:S
      |    line: merge-cells, split-cell
      |  group cell-alignment "Ausrichtung", icon align_horizontal_left
      |    0: column-alignment:segmented[3]
      |    line: column-alignment
      |  group table-props "Tabelle", icon table_edit
      |    0: table-properties:L
      |    line: table-properties
      |tab picture "Bild" [while picture, select OnActivate]
      |  touch: wrap-text, position, alt-text, replace-picture
      |  group picture-arrange "Anordnen", icon picture_in_picture
      |    0: position:L choice[9] | wrap-text:L choice[7]
      |    line: position, wrap-text
      |  group picture-size "Größe", icon aspect_ratio
      |    0: picture-width:stepper 132 "Breite" / picture-height:stepper 132 "Höhe"
      |    line: picture-width, picture-height
      |  group picture-access "Barriere-freiheit", icon accessibility_new
      |    0: alt-text:L
      |    line: alt-text
      |  group picture-adjust "Bild", icon image
      |    0: replace-picture:L
      |    line: replace-picture
      |tab header-footer "Kopf- und Fußzeile" [while header-footer, select OnEnter, leave close-header-footer]
      |  touch: page-number, date-time, close-header-footer
      |  group hf-insert "Einfügen", icon tag
      |    0: page-number:L choice[5] | date-time:L choice[3]
      |    line: page-number, date-time
      |  group hf-options "Optionen", icon tune
      |    0: different-first-page:check / odd-even:check / link-to-previous:check
      |    line: different-first-page, odd-even, link-to-previous
      |  group hf-close "Schließen", icon close
      |    0: remove-header-footer:M | close-header-footer:L
      |    line: remove-header-footer, close-header-footer
      |""".stripMargin
