package ember.editor.standard

import ember.editor.html.*
import ember.editor.json.*
import ember.editor.markdown.*
import ember.editor.table.*
import ember.editor.ui.*

/** Tables in every format (X01), with the views for `ember-ui`.
  *
  * Since 2.1 the formats -- semantic HTML, JSON codecs, the GFM Markdown rule and the HTML import
  * rules -- are [[TableFormats]] in `ember-standard-formats`, which runs on the JVM too. The values
  * here are the same instances; only [[views]] needs the browser.
  *
  * None of the standard bundles includes tables: an application that wants them adds these values
  * to what it has (see [[TableFormats]]).
  */
object TableSupport:

  // -----------------------------------------------------------------------------------------
  // HTML
  // -----------------------------------------------------------------------------------------

  /** `table` with an inner `tbody`; see [[TableFormats.table]]. */
  val table: HtmlSemantics[TableNode] = TableFormats.table

  val row: HtmlSemantics[TableRowNode] = TableFormats.row

  /** `th` or `td`, with `align` when the column has one. */
  val cell: HtmlSemantics[TableCellNode] = TableFormats.cell

  val semantics: HtmlSupport = TableFormats.semantics

  /** Every standard adapter, tables included. */
  val everything: HtmlSupport = TableFormats.everything

  val views: ViewSupport = ViewSupport.semantic(everything)

  // -----------------------------------------------------------------------------------------
  // JSON
  // -----------------------------------------------------------------------------------------

  val tableCodec: NodeJsonCodec[TableNode] = TableFormats.tableCodec

  val rowCodec: NodeJsonCodec[TableRowNode] = TableFormats.rowCodec

  val cellCodec: NodeJsonCodec[TableCellNode] = TableFormats.cellCodec

  val json: JsonSupport = TableFormats.json

  // -----------------------------------------------------------------------------------------
  // Markdown
  // -----------------------------------------------------------------------------------------

  /** GFM pipe tables. Read only under a profile with tables (`commonMarkSafeWithTables`); see
    * [[TableFormats.markdown]] for what Markdown cannot write.
    */
  val markdown: MarkdownBlockRule = TableFormats.markdown

  val markdownRules: MarkdownSupport = TableFormats.markdownRules

  // -----------------------------------------------------------------------------------------
  // HTML import
  // -----------------------------------------------------------------------------------------

  val tableImport: HtmlImportRule = TableFormats.tableImport

  val rowImport: HtmlImportRule = TableFormats.rowImport

  val cellImport: HtmlImportRule = TableFormats.cellImport

  /** A caption has no place in the table model; its text goes with a diagnosis. */
  val captionImport: HtmlImportRule = TableFormats.captionImport

  val htmlImport: Vector[HtmlImportRule] = TableFormats.htmlImport
