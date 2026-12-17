package ember.editor.actions

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.image.{ImageNode, MediaUrlPolicy}
import ember.editor.link.LinkUrlPolicy
import ember.editor.richtext.Flow
import ember.editor.table.*
import ember.editor.toolbar.*

/** The dialogs of the ribbon's items (docs/RIBBON-PLAN.md, 10.7): a link, a picture from an
  * address, its alternative text, a table by its size, and a table's properties, as
  * [[DialogForm]]s, which each platform shows as it shows the font dialog.
  */
private[actions] final class RibbonForms(
    session: EditorSession,
    text: ActionText,
    links: LinkUrlPolicy,
    media: MediaUrlPolicy,
    items: => RibbonItems
):

  private val measures = Measures(text)

  // A form of one group of fields. The group has a name only where it says more than the title.
  private def form(
      title: String,
      fields: Vector[FormField],
      submit: Map[String, String] => Either[EditorError, Unit],
      section: String = ""
  ): DialogForm =
    DialogForm(
      title,
      Vector(FormSection(section, fields)),
      submit,
      apply = text("ok"),
      cancel = text("cancel")
    )

  // An item's label as a title: without its ellipsis and its soft hyphens.
  private def titled(key: String): String =
    ember.editor.ribbon.RibbonLabels.plain(ember.editor.ribbon.RibbonLabels.panel(text(key)))

  private def missing: Left[EditorError, Nothing] = Left(ToolbarFailure(text("address-missing")))

  // ---------------------------------------------------------------------------------------------
  // Links and pictures
  // ---------------------------------------------------------------------------------------------

  /** Word's link dialog: the address, a screen tip, and at a caret outside a link the text to show.
    * It is called Insert Link, or Edit Link in a link. An address is read as one types it
    * ([[RibbonForms.address]]).
    */
  def link: DialogForm =
    val there = items.linkAt
    val caret = session.selection.exists {
      case range: RangeSelection => range.isCollapsed; case _ => false
    }
    val typing = there.isEmpty && caret
    form(
      text(if there.isDefined then "link-edit" else "link-insert"),
      Vector(
        FormField.Text(
          "link-address",
          text("link-address"),
          there.fold("")(_.target.url.value),
          columns = 36
        )
      ) ++ Option.when(typing)(
        FormField.Text("link-text", text("link-text"), "", columns = 36)
      ) :+ FormField.Text(
        "link-title",
        text("link-title"),
        there.flatMap(_.target.title).getOrElse(""),
        columns = 36
      ),
      values =>
        val typed = values.getOrElse("link-address", "").trim
        val title = Some(values.getOrElse("link-title", "").trim).filter(_.nonEmpty)
        if typed.isEmpty then missing
        else
          links.parse(RibbonForms.address(typed)) match
            case Left(_)    => Left(ToolbarFailure(text("not-an-address", typed)))
            case Right(url) =>
              val shown = values.getOrElse("link-text", "")
              items.setLink(url, title, if shown.trim.isEmpty then typed else shown)
    )

  /** A picture from an address the media policy accepts, or the selected one's address. */
  def picture: DialogForm =
    val there = items.picture
    form(
      titled("picture-url"),
      Vector(
        FormField.Text(
          "picture-address",
          text("picture-address"),
          there.fold("")(_.src.value),
          columns = 36
        ),
        FormField.Text("picture-alt", text("alt-text-field"), there.fold("")(_.alt), columns = 36)
      ),
      values =>
        val typed = values.getOrElse("picture-address", "").trim
        if typed.isEmpty then missing
        else
          media.parse(typed) match
            case Left(_)    => Left(ToolbarFailure(text("not-an-address", typed)))
            case Right(url) => items.setPicture(url, values.getOrElse("picture-alt", "").trim)
    )

  /** The alternative text of a picture; empty for one that only decorates. The field's label says
    * what to write, and stands over it.
    */
  def altText(image: ImageNode): DialogForm = form(
    titled("alt-text"),
    Vector(
      FormField.Lines("picture-alt", text("alt-text-help"), image.alt, rows = 4, columns = 44)
    ),
    values => items.setAlt(values.getOrElse("picture-alt", "").replace('\n', ' ').trim)
  )

  // ---------------------------------------------------------------------------------------------
  // Tables
  // ---------------------------------------------------------------------------------------------

  /** Word's Insert Table: the numbers of columns and rows, under Word's heading for them. */
  def insertTable: DialogForm = form(
    titled("insert-table-dialog"),
    Vector(
      FormField.Text("table-columns", text("table-columns"), "5", columns = 5),
      FormField.Text("table-rows", text("table-rows"), "2", columns = 5)
    ),
    values =>
      def count(key: String, most: Int): Either[EditorError, Int] =
        values
          .getOrElse(key, "")
          .trim
          .toIntOption
          .filter(value => value >= 1 && value <= most)
          .toRight(ToolbarFailure(text("not-a-count", most.toString)))
      for
        columns <- count("table-columns", 63)
        rows    <- count("table-rows", 500)
        result  <- items.insertTable(rows, columns)
      yield result
    ,
    text("table-size")
  )

  private val alignments = Vector(
    "start"  -> TableAlign.Start,
    "center" -> TableAlign.Center,
    "end"    -> TableAlign.End
  )

  private val verticals = Vector(
    "top"    -> VerticalAlign.Top,
    "center" -> VerticalAlign.Center,
    "bottom" -> VerticalAlign.Bottom
  )

  /** Word's Table Properties: the table's width, place and indent, the selected rows' height and
    * whether they may break across pages, a header row, the selected columns' width, the selected
    * cells' vertical alignment. A field left as it was changes nothing.
    */
  def tableProperties(at: CellContext): DialogForm =
    val unit    = measures.unit
    val grid    = at.grid
    val table   = grid.table.format
    val covered = Tables.coveredAt(session.document, session.selection)
    val rows    =
      covered.toVector.flatMap((_, rows, _) => rows.toVector).flatMap(grid.rows.lift)
    val columns = covered.toVector.flatMap((_, _, columns) => columns.toVector)
    val cells   = (for
      (_, rows, columns) <- covered.toVector
      row                <- rows.toVector
      column             <- columns.toVector
      cell               <- grid.cellAt(row, column)
      if !cell.covered
    yield cell).distinctBy(_.id)
    def one[A](values: Vector[A]): Option[A] =
      values.headOption.filter(first => values.forall(_ == first))
    def shown(length: Length) = measures.show(length, unit)

    val width = table.get(TableWidth).map(_.width) match
      case Some(TableMeasure.Fixed(length)) => shown(length)
      case Some(TableMeasure.Percent(p))    => s"${measures.number(p)} %"
      case _                                => ""
    val place    = table.get(TableAlignment).fold(TableAlign.Start)(_.align)
    val tableIn  = table.get(TableIndent).fold(Length.zero)(_.length)
    val height   = one(rows.map(_.format.get(RowHeight)))
    val together = one(rows.map(_.format.get(RowKeepTogether).exists(_.on)))
    val widths   = table.get(ColumnWidths).map(_.widths).getOrElse(Vector.empty)
    val column   = one(columns.map(widths.lift)).flatten
    val vertical =
      one(cells.map(_.format.get(CellVerticalAlignment).fold(VerticalAlign.Top)(_.align)))

    val shownForm = DialogForm(
      text("table-properties-title"),
      Vector(
        FormSection(
          text("table"),
          Vector(
            FormField.Text("table-width", text("table-width"), width, Vector("100 %", "50 %")),
            FormField.Choice(
              "table-place",
              text("table-place"),
              alignments.map((key, _) => FormOption(key, text(s"table-place-$key"))),
              alignments.find(_._2 == place).fold("start")(_._1)
            ),
            FormField.Text("table-indent", text("table-indent"), shown(tableIn)),
            FormField.Check("table-header", text("header-row"), grid.table.header.toString)
          )
        ),
        FormSection(
          text("table-row"),
          Vector(
            FormField.Text(
              "row-height",
              text("row-height"),
              height.flatten.fold("")(value => shown(value.height))
            ),
            FormField.Choice(
              "row-rule",
              text("row-rule"),
              Vector(
                FormOption("at-least", text("line-at-least")),
                FormOption("exactly", text("line-exactly"))
              ),
              height.fold("")(value =>
                if value.exists(_.rule == HeightRule.Exactly) then "exactly" else "at-least"
              )
            ),
            FormField
              .Check("row-break", text("row-break"), together.fold("")(on => (!on).toString))
          )
        ),
        FormSection(
          text("table-column"),
          Vector(
            FormField.Text("column-width", text("column-width"), column.fold("")(shown))
          )
        ),
        FormSection(
          text("table-cell"),
          Vector(
            FormField.Choice(
              "cell-vertical",
              text("cell-vertical"),
              verticals.map((key, _) => FormOption(key, text(s"cell-vertical-$key"))),
              vertical.flatMap(align => verticals.find(_._2 == align)).fold("")(_._1)
            )
          )
        )
      ),
      _ => Right(()),
      apply = text("ok"),
      cancel = text("cancel")
    )

    val before                                                         = shownForm.initial
    def submit(values: Map[String, String]): Either[EditorError, Unit] =
      def changed(key: String): Option[String] =
        values.get(key).map(_.trim).filter(value => value != before.getOrElse(key, "").trim)
      def length(key: String, negative: Boolean = false): Either[EditorError, Option[Length]] =
        changed(key).filter(_.nonEmpty) match
          case None        => Right(None)
          case Some(typed) =>
            measures
              .parse(typed, unit)
              .filter(length => negative || !length.isNegative)
              .map(Some(_))
              .toRight(ToolbarFailure(text("not-a-length", text(key))))
      def measure: Either[EditorError, Option[Option[TableMeasure]]] =
        changed("table-width") match
          case None                               => Right(None)
          case Some("")                           => Right(Some(None))
          case Some(typed) if typed.endsWith("%") =>
            measures
              .parseNumber(typed.stripSuffix("%"))
              .filter(percent => percent > 0 && percent <= 1000)
              .map(percent => Some(Some(TableMeasure.Percent(percent))))
              .toRight(ToolbarFailure(text("not-a-length", text("table-width"))))
          case Some(typed) =>
            measures
              .parse(typed, unit)
              .filter(_.toEmu > 0)
              .map(length => Some(Some(TableMeasure.Fixed(length))))
              .toRight(ToolbarFailure(text("not-a-length", text("table-width"))))
      for
        wide   <- measure
        indent <- length("table-indent", negative = true)
        high   <- length("row-height")
        across <- length("column-width")
        result <-
          val set = Vector(
            wide.flatten.map(TableWidth(_)),
            changed("table-place")
              .flatMap(key => alignments.find(_._1 == key))
              .map(found => TableAlignment(found._2)),
            indent.map(TableIndent(_))
          ).flatten
          val clear = Option.when(wide.contains(None))(TableWidth.propertyId).toSet
          val rule  =
            if values.get("row-rule").contains("exactly") then HeightRule.Exactly
            else HeightRule.AtLeast
          // The rule alone changes a height that is there.
          val rowHeight = high.orElse(
            changed("row-rule").flatMap(_ => height.flatten.map(_.height))
          )
          val noHeight = changed("row-height").contains("")
          val rowSet   = Vector(
            rowHeight.filterNot(_ => noHeight).map(RowHeight(_, rule)),
            changed("row-break").map(allow => RowKeepTogether(allow == "false"))
          ).flatten
          val rowClear = Option.when(noHeight)(RowHeight.propertyId).toSet
          val cellSet  =
            changed("cell-vertical")
              .flatMap(key => verticals.find(_._1 == key))
              .map(found => CellVerticalAlignment(found._2))
          val changes = Vector(
            Option.when(set.nonEmpty || clear.nonEmpty)(
              TableFormatChange(TablePart.Table, FormatSet.from(set), clear)
            ),
            Option.when(rowSet.nonEmpty || rowClear.nonEmpty)(
              TableFormatChange(TablePart.Rows, FormatSet.from(rowSet), rowClear)
            ),
            cellSet.map(property => TableFormatChange(TablePart.Cells, FormatSet.of(property)))
          ).flatten
          // A width for one column needs one for each: those without share what the table has left.
          val newWidths = across.map { wanted =>
            val total =
              if widths.nonEmpty then widths.foldLeft(Length.zero)(_ + _)
              else Length.emu(wanted.toEmu * grid.columns)
            val all = TableLooks.columnWidths(table, grid.columns, total)
            grid.table.id -> columns.foldLeft(all)((known, at) => known.updated(at, wanted))
          }
          items.formatTable(
            changes,
            newWidths,
            changed("table-header").exists(_ != grid.table.header.toString)
          )
      yield result
    shownForm.copy(submit = submit)

private[actions] object RibbonForms:

  private val Scheme = "^[A-Za-z][A-Za-z0-9+.-]*:.*".r
  private val Mail   = "^[^\\s/@:?#]+@[^\\s/@:?#]+\\.[^\\s/@:?#]+$".r

  /** An address as one types it, as Word reads it: `www.example.org` is a page of the web, and
    * `name@example.org` somebody to write to. What names its scheme stays as it is, and so does
    * everything else: a path in the application's own site, a place in the page.
    */
  def address(typed: String): String =
    val value = typed.trim
    if Scheme.matches(value) then value
    else if value.toLowerCase.startsWith("www.") then s"https://$value"
    else if Mail.matches(value) then s"mailto:$value"
    else value
