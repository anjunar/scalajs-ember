package ember.editor.table

import ember.editor.core.*

/** How many columns a cell spans, counted from its own (docs/WORD-LEVEL-PLAN.md, 5.5 and C-WL7).
  *
  * ==Merged cells are covered cells (D-WL10)==
  *
  * The grid stays rectangular: every row keeps one cell per column. The first cell of a merged area
  * carries the spans; the cells it covers stay in place, empty and marked [[Covered]]. That is why
  * [[TableGrid]], [[TableSelection]] and the table commands need no grid computation of their own.
  * HTML writes the same idea as `colspan` and `rowspan`, DOCX as `w:gridSpan` and `w:vMerge`.
  *
  * A cell without the property spans one column: one is spelled by absence, never as
  * `ColumnSpan(1)`, so that a document has one spelling for it.
  *
  * @param columns
  *   two or more
  */
final case class ColumnSpan(columns: Int) extends FormatProperty:
  def propertyId: PropertyId = ColumnSpan.propertyId

/** The descriptor of [[ColumnSpan]]: it refuses a span below two. */
object ColumnSpan extends PropertyType[ColumnSpan]:
  val propertyId: PropertyId = PropertyId("ember.table.column-span/1")

  def project(property: FormatProperty): Option[ColumnSpan] = property match
    case value: ColumnSpan => Some(value)
    case _                 => None

  override def validate(
      property: ColumnSpan,
      node: FormattedNode,
      document: DocumentRead
  ): Vector[Violation] =
    CellSpans.spanRules(node, property.columns, "column", document)

/** How many rows a cell spans, counted from its own; see [[ColumnSpan]] for the model.
  *
  * @param rows
  *   two or more
  */
final case class RowSpan(rows: Int) extends FormatProperty:
  def propertyId: PropertyId = RowSpan.propertyId

/** The descriptor of [[RowSpan]]: it refuses a span below two. */
object RowSpan extends PropertyType[RowSpan]:
  val propertyId: PropertyId = PropertyId("ember.table.row-span/1")

  def project(property: FormatProperty): Option[RowSpan] = property match
    case value: RowSpan => Some(value)
    case _              => None

  override def validate(
      property: RowSpan,
      node: FormattedNode,
      document: DocumentRead
  ): Vector[Violation] =
    CellSpans.spanRules(node, property.rows, "row", document)

/** A cell that a span of an earlier cell covers. It stays in its row, so that the grid stays
  * rectangular, and is not shown: HTML writes it hidden, Markdown as an empty cell.
  */
case object Covered extends FormatProperty:
  def propertyId: PropertyId = CoveredType.propertyId

/** The descriptor of [[Covered]]: only a cell is covered, and a covered cell spans nothing. */
object CoveredType extends PropertyType[Covered.type]:
  val propertyId: PropertyId = PropertyId("ember.table.covered/1")

  def project(property: FormatProperty): Option[Covered.type] = property match
    case Covered => Some(Covered)
    case _       => None

  override def validate(
      property: Covered.type,
      node: FormattedNode,
      document: DocumentRead
  ): Vector[Violation] =
    node match
      case cell: TableCellNode if cell.columnSpan > 1 || cell.rowSpan > 1 =>
        Vector(Violation.reject(cell, "A covered cell spans nothing itself.", document))
      case _: TableCellNode => Vector.empty
      case other => Vector(Violation.reject(other, "Only a table cell is covered.", document))

/** The cell span vocabulary as one value, for [[TableExtension]] and the format adapters.
  *
  * ==What is checked where==
  *
  * Each descriptor checks its own cell: a span of two or more, on a cell, and no span on a covered
  * cell. Whether the spans and the covered cells of a table agree with each other is a fact about
  * the whole table; WL3, which brings merge and split, keeps it, as [[TableNormalization]] keeps
  * the rows rectangular today. A writer meets a table whose covered cells nobody covers with the
  * cells as they are.
  */
object CellSpans:

  /** The three descriptors, in the order a schema lists them. */
  val types: Vector[PropertyType[?]] = Vector(ColumnSpan, RowSpan, CoveredType)

  private[table] def spanRules(
      node: FormattedNode,
      span: Int,
      what: String,
      document: DocumentRead
  ): Vector[Violation] =
    node match
      case cell: TableCellNode if span < 2 =>
        Vector(
          Violation.reject(
            cell,
            s"A $what span is two or more; one is the absence of the span.",
            document
          )
        )
      case _: TableCellNode => Vector.empty
      case other            =>
        Vector(Violation.reject(other, s"Only a table cell spans ${what}s.", document))
