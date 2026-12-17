package ember.editor.actions

/** The mail composer's ribbon as `RibbonPrinter` writes it (docs/RIBBON-PLAN.md, 6.4): the golden
  * text of `DocumentRibbonSpec`, which prints the new one where it differs.
  */
private[actions] object MailRibbonGolden:

  val text: String =
    """|quick access: undo, redo
      |tab mail "Nachricht"
      |  touch: bold, italic, underline, bullets, numbering, link, picture
      |  group styles "Format-vorlagen", icon style
      |    0: style:gallery x4(clear-formatting)
      |    line: style
      |  group font "Schriftart", icon text_format, launcher font-dialog
      |    0: {font-family:field 136 font-size:field 54 · clear-formatting:S ; bold:S italic:S underline:S strike:S · highlight:colour suggested text-color:colour tints}
      |    line: bold, italic, underline, font-size, font-family, text-color, highlight
      |  group paragraph "Absatz", icon format_paragraph, launcher paragraph-dialog
      |    0: {bullets:S numbering:S · indent-decrease:S indent-increase:S ; alignment:segmented[4] · line-spacing:S choice[6]}
      |    line: bullets, numbering, alignment
      |  group insert "Einfügen", icon add
      |    0: link:L split(link, remove-link) | picture:L menu(picture-file, picture-url) | table-grid:L grid(insert-table-dialog) | symbol:L gallery
      |    line: link, picture, table-grid, symbol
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
      |  touch: alt-text, replace-picture
      |  group picture-size "Größe", icon aspect_ratio
      |    0: picture-width:stepper 132 "Breite" / picture-height:stepper 132 "Höhe"
      |    line: picture-width, picture-height
      |  group picture-access "Barriere-freiheit", icon accessibility_new
      |    0: alt-text:L
      |    line: alt-text
      |  group picture-adjust "Bild", icon image
      |    0: replace-picture:L
      |    line: replace-picture
      |""".stripMargin
