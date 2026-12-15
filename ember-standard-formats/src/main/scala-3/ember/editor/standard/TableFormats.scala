package ember.editor.standard

import ember.editor.core.*
import ember.editor.html.*
import ember.editor.json.*
import ember.editor.markdown.*
import ember.editor.richtext.*
import ember.editor.table.*

/** Tables in every format (X01).
  *
  * ==Separately chosen, like everything else==
  *
  * None of the bundles an application already uses -- [[ImageSemantics.everything]],
  * `StandardJsonSupport.everything`, `MarkdownSupports.everything`, `StandardHtmlImport.everything`
  * -- includes tables. X01's acceptance says why: "normale Editoren ziehen das Modul nicht herein."
  * An application that wants tables adds the values below to what it has, and one that does not
  * links none of `ember-table`.
  *
  * ==Platforms==
  *
  * Since 2.1 this object is part of `ember-standard-formats` and runs on Scala.js and the JVM: with
  * it a JVM application reads and writes tables as JSON and Markdown, imports them from HTML and
  * has their semantic HTML. `TableSupport` in `ember-standard` adds the views for `ember-ui` and
  * forwards to the values here.
  */
object TableFormats:

  // -----------------------------------------------------------------------------------------
  // HTML
  // -----------------------------------------------------------------------------------------

  /** `table` with an inner `tbody`.
    *
    * No `thead`: a semantic description sees one node, and splitting the rows between two wrappers
    * would need the table to render its children. The first row's cells are `th`, which is what
    * gives a screen reader the column headers -- `thead` adds nothing it needs.
    */
  val table: HtmlSemantics[TableNode] = new HtmlSemantics[TableNode]:
    val nodeType: NodeType[TableNode] = TableNode

    def shapeOf(node: TableNode, profile: RenderProfile): HtmlShape =
      HtmlShape.Element("table", Identity.of(node.id, profile), Vector("tbody"))

  val row: HtmlSemantics[TableRowNode] = new HtmlSemantics[TableRowNode]:
    val nodeType: NodeType[TableRowNode] = TableRowNode

    def shapeOf(node: TableRowNode, profile: RenderProfile): HtmlShape =
      HtmlShape.Element("tr", Identity.of(node.id, profile))

  /** `th` or `td`, with `align` when the column has one.
    *
    * A merged area (C-WL7) writes `colspan` and `rowspan` on its first cell, and each cell it
    * covers as `hidden`: a shape describes one node and has no way to write none, and a hidden cell
    * takes no place in the table's grid, so a browser shows the area as `colspan` and `rowspan`
    * alone would.
    */
  val cell: HtmlSemantics[TableCellNode] = new HtmlSemantics[TableCellNode]:
    val nodeType: NodeType[TableCellNode] = TableCellNode

    def shapeOf(node: TableCellNode, profile: RenderProfile): HtmlShape =
      val align = node.alignment match
        case ColumnAlignment.Default => Vector.empty
        case other                   => Vector(HtmlAttribute("align", other.toString.toLowerCase))
      val spans =
        Option.when(node.columnSpan > 1)(HtmlAttribute("colspan", node.columnSpan.toString)) ++
          Option.when(node.rowSpan > 1)(HtmlAttribute("rowspan", node.rowSpan.toString)) ++
          Option.when(node.covered)(HtmlAttribute("hidden", ""))
      HtmlShape.Element(
        if node.header then "th" else "td",
        Identity.of(node.id, profile) ++ align ++ spans
      )

  val semantics: HtmlSupport = HtmlSupport.of(table, row, cell)

  /** Every standard adapter, tables included. */
  val everything: HtmlSupport = ImageSemantics.everything ++ semantics

  // -----------------------------------------------------------------------------------------
  // JSON
  // -----------------------------------------------------------------------------------------

  private def alignmentName(alignment: ColumnAlignment): String = alignment.toString.toLowerCase

  private def alignmentOf(raw: String, at: DiagnosticPath): Either[DecodeError, ColumnAlignment] =
    ColumnAlignment.values
      .find(_.toString.equalsIgnoreCase(raw))
      .toRight(DecodeError.InvalidValue(s"`$raw` ist keine Spaltenausrichtung.", at))

  private def flag(
      payload: JsonValue.Obj,
      name: String,
      at: DiagnosticPath
  ): Either[DecodeError, Boolean] =
    payload.get(name) match
      case None | Some(JsonValue.Null) => Right(false)
      case Some(JsonValue.Bool(value)) => Right(value)
      case Some(other)                 =>
        Left(DecodeError.TypeMismatch("boolean", other.getClass.getSimpleName, at.field(name)))

  /** The version a formatted node is written as: 1 without formatting, as in 2.x, otherwise 2. */
  private def formattedVersion(format: FormatSet): Int = if format.isEmpty then 1 else 2

  val tableCodec: NodeJsonCodec[TableNode] = new NodeJsonCodec[TableNode]:
    val nodeType: NodeType[TableNode] = TableNode

    override def codecVersion: Int = 2

    override def writtenVersion(node: TableNode): Int = formattedVersion(node.format)

    def encode(
        node: TableNode,
        context: EncodeContext
    ): Either[EncodeError, Vector[(String, JsonValue)]] =
      FormatJson.format(node.format, context).map { format =>
        Vector(
          "header"     -> JsonValue.Bool(node.header),
          "alignments" -> JsonValue.Arr(
            node.alignments.map(value => JsonValue.Str(alignmentName(value)))
          )
        ) ++ format
      }

    def decode(
        id: NodeId,
        payload: JsonValue.Obj,
        context: DecodeContext
    ): Either[DecodeError, TableNode] =
      for
        header <- flag(payload, "header", context.path)
        raw    <- payload.get("alignments") match
          case None | Some(JsonValue.Null) => Right(Vector.empty)
          case Some(_)                     => payload.array("alignments", context.path)
        alignments <- raw.zipWithIndex.foldLeft[Either[DecodeError, Vector[ColumnAlignment]]](
          Right(Vector.empty)
        ) { case (result, (value, index)) =>
          val at = context.path.field("alignments").field(index.toString)
          result.flatMap { collected =>
            value match
              case JsonValue.Str(name) => alignmentOf(name, at).map(collected :+ _)
              case other               =>
                Left(DecodeError.TypeMismatch("string", other.getClass.getSimpleName, at))
          }
        }
        format <- FormatJson.readFormat(payload, context)
      yield TableNode(id, Vector.empty, header, alignments, format)

  val rowCodec: NodeJsonCodec[TableRowNode] = new NodeJsonCodec[TableRowNode]:
    val nodeType: NodeType[TableRowNode] = TableRowNode

    override def codecVersion: Int = 2

    override def writtenVersion(node: TableRowNode): Int = formattedVersion(node.format)

    def encode(
        node: TableRowNode,
        context: EncodeContext
    ): Either[EncodeError, Vector[(String, JsonValue)]] = FormatJson.format(node.format, context)

    def decode(
        id: NodeId,
        payload: JsonValue.Obj,
        context: DecodeContext
    ): Either[DecodeError, TableRowNode] =
      FormatJson.readFormat(payload, context).map(TableRowNode(id, Vector.empty, _))

  val cellCodec: NodeJsonCodec[TableCellNode] = new NodeJsonCodec[TableCellNode]:
    val nodeType: NodeType[TableCellNode] = TableCellNode

    override def codecVersion: Int = 2

    override def writtenVersion(node: TableCellNode): Int = formattedVersion(node.format)

    def encode(
        node: TableCellNode,
        context: EncodeContext
    ): Either[EncodeError, Vector[(String, JsonValue)]] =
      FormatJson.format(node.format, context).map { format =>
        Option.when(node.header)("header" -> JsonValue.Bool(true)).toVector ++
          Option
            .when(node.alignment != ColumnAlignment.Default)(
              "alignment" -> JsonValue.Str(alignmentName(node.alignment))
            )
            .toVector ++ format
      }

    def decode(
        id: NodeId,
        payload: JsonValue.Obj,
        context: DecodeContext
    ): Either[DecodeError, TableCellNode] =
      for
        header    <- flag(payload, "header", context.path)
        raw       <- payload.optionalString("alignment", context.path)
        alignment <- raw.fold(Right(ColumnAlignment.Default))(
          alignmentOf(_, context.path.field("alignment"))
        )
        format <- FormatJson.readFormat(payload, context)
      yield TableCellNode(id, Vector.empty, header, alignment, format)

  /** `{"property":"ember.table.column-span/1","columns":2}`. */
  val columnSpanCodec: PropertyJsonCodec[ColumnSpan] = new PropertyJsonCodec[ColumnSpan]:
    val propertyId: PropertyId = ColumnSpan.propertyId

    def project(property: FormatProperty): Option[ColumnSpan] = ColumnSpan.project(property)

    def encode(property: ColumnSpan): Vector[(String, JsonValue)] =
      Vector("columns" -> JsonValue.num(property.columns))

    def decode(payload: JsonValue.Obj, at: DiagnosticPath): Either[DecodeError, ColumnSpan] =
      payload.int("columns", at).map(ColumnSpan(_))

  /** `{"property":"ember.table.row-span/1","rows":2}`. */
  val rowSpanCodec: PropertyJsonCodec[RowSpan] = new PropertyJsonCodec[RowSpan]:
    val propertyId: PropertyId = RowSpan.propertyId

    def project(property: FormatProperty): Option[RowSpan] = RowSpan.project(property)

    def encode(property: RowSpan): Vector[(String, JsonValue)] =
      Vector("rows" -> JsonValue.num(property.rows))

    def decode(payload: JsonValue.Obj, at: DiagnosticPath): Either[DecodeError, RowSpan] =
      payload.int("rows", at).map(RowSpan(_))

  /** `{"property":"ember.table.covered/1"}`. */
  val coveredCodec: PropertyJsonCodec[Covered.type] = new PropertyJsonCodec[Covered.type]:
    val propertyId: PropertyId = CoveredType.propertyId

    def project(property: FormatProperty): Option[Covered.type] = CoveredType.project(property)

    def encode(property: Covered.type): Vector[(String, JsonValue)] = Vector.empty

    def decode(payload: JsonValue.Obj, at: DiagnosticPath): Either[DecodeError, Covered.type] =
      Right(Covered)

  /** The codecs of the cell spans. */
  val properties: PropertySupport = PropertySupport.of(columnSpanCodec, rowSpanCodec, coveredCodec)

  /** The node codecs with the span codecs. */
  val json: JsonSupport = JsonSupport.of(tableCodec, rowCodec, cellCodec).withProperties(properties)

  // -----------------------------------------------------------------------------------------
  // Markdown
  // -----------------------------------------------------------------------------------------

  private def toSyntax(alignment: ColumnAlignment): TableAlignment = alignment match
    case ColumnAlignment.Default => TableAlignment.Unspecified
    case ColumnAlignment.Left    => TableAlignment.Left
    case ColumnAlignment.Center  => TableAlignment.Center
    case ColumnAlignment.Right   => TableAlignment.Right

  private def fromSyntax(alignment: TableAlignment): ColumnAlignment = alignment match
    case TableAlignment.Unspecified => ColumnAlignment.Default
    case TableAlignment.Left        => ColumnAlignment.Left
    case TableAlignment.Center      => ColumnAlignment.Center
    case TableAlignment.Right       => ColumnAlignment.Right

  /** GFM pipe tables. Read only under a profile with tables (`commonMarkSafeWithTables`).
    *
    * ==What Markdown cannot write==
    *
    * A GFM cell is one line of inline content, and a table always has a header row. A cell with two
    * paragraphs, a list or a code block, and a table without a header, have no spelling -- they are
    * written as closely as possible and reported as a loss, so that `Strict` refuses the export and
    * `AllowLossy` says what went (§18.2).
    */
  val markdown: MarkdownBlockRule = new MarkdownBlockRule:
    val id = "ember.markdown.table"

    def decode(block: MarkdownBlock, children: Vector[NodeId], sink: NodeSink): Option[NodeId] =
      block match
        case MarkdownBlock.Table(_, span, alignments, rows) =>
          val header = rows.headOption.collect { case row: MarkdownBlock.TableRow => row.header }
          Some(
            sink.add(span)(
              TableNode(_, children, header.getOrElse(true), alignments.map(fromSyntax))
            )
          )
        case MarkdownBlock.TableRow(_, span, _, _) =>
          Some(sink.add(span)(TableRowNode(_, children)))
        case MarkdownBlock.TableCell(_, span, header, alignment, _) =>
          val paragraph = sink.add(span)(ParagraphNode(_, children))
          Some(sink.add(span)(TableCellNode(_, Vector(paragraph), header, fromSyntax(alignment))))
        case _ => None

    def handles(node: EditorNode): Boolean = node match
      case _: TableNode | _: TableRowNode | _: TableCellNode => true
      case _                                                 => false

    def encode(
        node: EditorNode,
        children: MarkdownChildren,
        sink: SyntaxSink
    ): Option[MarkdownBlock] = node match
      case value: TableNode =>
        if !value.header then
          sink.lost(
            s"Tabelle `${value.id.value}` ohne Kopfzeile: GFM schreibt die erste Zeile als Kopf."
          )
        val rows = children.blocks.zipWithIndex.map {
          case (row: MarkdownBlock.TableRow, index) => row.copy(header = index == 0)
          case (other, _)                           => other
        }
        Some(MarkdownBlock.Table(sink.fresh(), sink.nowhere, value.alignments.map(toSyntax), rows))

      case _: TableRowNode =>
        Some(MarkdownBlock.TableRow(sink.fresh(), sink.nowhere, false, children.blocks))

      case value: TableCellNode =>
        // GFM has no merged cells. The covered cells are written as the empty cells they are, so
        // the grid keeps its shape and only the merge itself is lost.
        if value.columnSpan > 1 || value.rowSpan > 1 then
          sink.lost(
            s"Cell `${value.id.value}` spans ${value.columnSpan} columns and ${value.rowSpan} rows; " +
              "GFM has no merged cells."
          )
        val inlines = children.blocks match
          case Vector()                                       => Vector.empty
          case Vector(MarkdownBlock.Paragraph(_, _, content)) => content
          case blocks                                         =>
            sink.lost(
              s"Zelle `${value.id.value}` enthaelt mehr als eine Zeile; GFM-Zellen sind einzeilig."
            )
            blocks.flatMap {
              case MarkdownBlock.Paragraph(_, _, content)     => content
              case MarkdownBlock.Heading(_, _, _, _, content) => content
              case other                                      => Vector.empty
            }
        Some(
          MarkdownBlock.TableCell(
            sink.fresh(),
            sink.nowhere,
            value.header,
            toSyntax(value.alignment),
            inlines
          )
        )

      case _ => None

  val markdownRules: MarkdownSupport = MarkdownSupport.of(markdown)

  // -----------------------------------------------------------------------------------------
  // HTML import
  // -----------------------------------------------------------------------------------------

  private def alignmentAttribute(element: HtmlFragment.Element): ColumnAlignment =
    element.attributes
      .find(_.name == "align")
      .flatMap(attribute =>
        ColumnAlignment.values.find(_.toString.equalsIgnoreCase(attribute.value))
      )
      .getOrElse(ColumnAlignment.Default)

  /** The rows of a pasted table, through `thead`, `tbody` and `tfoot`. */
  private def rowsOf(fragment: HtmlFragment.Element): Vector[HtmlFragment.Element] =
    fragment.children.flatMap {
      case child: HtmlFragment.Element if child.tag == "tr" => Vector(child)
      case child: HtmlFragment.Element if Set("thead", "tbody", "tfoot").contains(child.tag) =>
        rowsOf(child)
      case _ => Vector.empty
    }

  private def cellsOf(row: HtmlFragment.Element): Vector[HtmlFragment.Element] =
    row.children.collect {
      case cell: HtmlFragment.Element if cell.tag == "td" || cell.tag == "th" => cell
    }

  /** Whether the first row of a pasted table holds header cells. */
  private def firstRowIsHeader(element: HtmlFragment.Element): Boolean =
    rowsOf(element).headOption.exists(cellsOf(_).exists(_.tag == "th"))

  /** The alignment of each column: the first `align` found in it, from the top.
    *
    * The table holds the column facts and [[TableNormalization]] copies them onto the cells when
    * the table enters a session, so an alignment that only the cells had would be reset there.
    * Empty when no cell has one, as before 2.1.
    */
  private def columnAlignments(element: HtmlFragment.Element): Vector[ColumnAlignment] =
    val rows    = rowsOf(element).map(cellsOf(_).map(alignmentAttribute))
    val columns = rows.map(_.length).maxOption.getOrElse(0)
    val found   = Vector.tabulate(columns) { column =>
      rows
        .flatMap(_.lift(column))
        .find(_ != ColumnAlignment.Default)
        .getOrElse(ColumnAlignment.Default)
    }
    if found.forall(_ == ColumnAlignment.Default) then Vector.empty else found

  val tableImport: HtmlImportRule = new HtmlImportRule:
    val name = "html.table"

    def handles(element: HtmlFragment.Element): Boolean = element.tag == "table"

    def decide(element: HtmlFragment.Element, scope: HtmlImportScope): HtmlImportDecision =
      val header     = firstRowIsHeader(element)
      val alignments = columnAlignments(element)
      HtmlImportDecision.Container(
        children => TableNode(scope.nextId(), children, header, alignments),
        NodeLevel.Block,
        ChildMode.Blocks
      )

  val rowImport: HtmlImportRule =
    HtmlImportRule.container("html.table-row", Set("tr"), ChildMode.Blocks) {
      (_, children, scope) =>
        TableRowNode(scope.nextId(), children)
    }

  val cellImport: HtmlImportRule =
    HtmlImportRule.container("html.table-cell", Set("td", "th"), ChildMode.Blocks) {
      (element, children, scope) =>
        TableCellNode(scope.nextId(), children, element.tag == "th", alignmentAttribute(element))
    }

  /** A caption has no place in the table model; its text goes with a diagnosis. */
  val captionImport: HtmlImportRule = new HtmlImportRule:
    val name = "html.table-caption"

    def handles(element: HtmlFragment.Element): Boolean = element.tag == "caption"

    def decide(element: HtmlFragment.Element, scope: HtmlImportScope): HtmlImportDecision =
      HtmlImportDecision.Discard("Tabellenbeschriftung hat im Dokument keinen Platz")

  val htmlImport: Vector[HtmlImportRule] = Vector(tableImport, rowImport, cellImport, captionImport)
