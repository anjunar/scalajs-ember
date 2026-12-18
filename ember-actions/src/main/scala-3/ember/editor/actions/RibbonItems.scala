package ember.editor.actions

import ember.editor.clipboard.ClipboardCommands
import ember.editor.core.*
import ember.editor.format.*
import ember.editor.image.*
import ember.editor.link.*
import ember.editor.ribbon.Symbols
import ember.editor.richtext.{BreakKind, Flow, RangeFormatting, RichText}
import ember.editor.table.*
import ember.editor.toolbar.*

/** The items of the Word profile that a ribbon shows and the toolbar does not (docs/RIBBON-PLAN.md,
  * 5.6 and appendix A.2): 22 over commands of the document. `DocumentActions.ribbonItems` gives
  * them; they are ordinary items, and an application that keeps the toolbar may put one of them
  * into a group of its own.
  */
private[actions] final class RibbonItems(
    session: EditorSession,
    actions: DocumentActions,
    base: ActionText,
    available: () => Boolean,
    links: LinkUrlPolicy,
    media: MediaUrlPolicy
):

  private val text      = RibbonText.over(base)
  private val measures  = Measures(text)
  private val forms     = new RibbonForms(session, text, links, media, this)
  private val generator = NodeIdGenerator.random("r")

  // The ids of the pictures this class makes.
  private[actions] def newId(document: DocumentRead): NodeId = generator.nextFor(document)

  private def enabled: Boolean = available() && session.selection.isDefined

  /** Runs `body` as one step of the history; a body that answers false takes back what it did. */
  private[actions] def run(id: String)(body: Transaction => Boolean): Either[EditorError, Unit] =
    if !available() then Left(ToolbarFailure(text("not-available")))
    else
      session
        .update(TransactionMeta.labelled(id).withHistory(HistoryPolicy.Push)) { tx =>
          if !body(tx) then tx.reject(ToolbarFailure(text(id))): Unit
        }
        .map(_ => ())

  private def command[A](id: String, command: EditorCommand[A], payload: A) =
    run(id)(_.dispatch(command, payload) == CommandResult.Handled)

  private def common[A](values: Vector[A]): Option[A] =
    values.headOption.filter(first => values.forall(_ == first))

  val all: Vector[ToolbarItem] = Vector(
    formatPainter,
    sizeStep("grow-font", up = true, "text_increase"),
    sizeStep("shrink-font", up = false, "text_decrease"),
    selectAll,
    pageBreak,
    tableGrid,
    ToolbarDialog(
      "insert-table-dialog",
      text("insert-table-dialog"),
      () => CommandState(enabled && cellAt.isEmpty),
      () => Right(forms.insertTable),
      Some("table_edit")
    ),
    ToolbarDialog(
      "picture-url",
      text("picture-url"),
      () => CommandState(enabled),
      () => Right(forms.picture),
      Some("add_photo_alternate")
    ),
    ToolbarDialog(
      "link",
      text("link"),
      () => CommandState(enabled, Some(linkAt.isDefined.toString)),
      () => Right(forms.link),
      Some("link")
    ),
    ToolbarAction(
      "remove-link",
      text("remove-link"),
      () => CommandState(enabled && linkAt.isDefined),
      () => command("remove-link", LinkCommands.RemoveLink, ()),
      icon = Some("link_off")
    ),
    symbol,
    ToolbarAction(
      "rule",
      text("rule"),
      () => CommandState(enabled),
      () => command("rule", RichText.InsertThematicBreak, ()),
      icon = Some("horizontal_rule")
    ),
    indent("paragraph-indent-start", _.indentStart, IndentStart(_), "format_indent_increase"),
    indent("paragraph-indent-end", _.indentEnd, IndentEnd(_), "format_indent_decrease"),
    spacing("paragraph-space-before", _.spaceBefore, SpaceBefore(_), "vertical_align_top"),
    spacing("paragraph-space-after", _.spaceAfter, SpaceAfter(_), "vertical_align_bottom"),
    headerRow,
    columnAlignment,
    ToolbarDialog(
      "table-properties",
      text("table-properties"),
      () => CommandState(enabled && cellAt.isDefined),
      () =>
        cellAt match
          case Some(at) => Right(forms.tableProperties(at))
          case None     => Left(ToolbarFailure(text("table-properties")))
      ,
      Some("table_edit")
    ),
    pictureSide("picture-width", _.width, wide = true, "arrow_range"),
    pictureSide("picture-height", _.height, wide = false, "height"),
    ToolbarDialog(
      "alt-text",
      text("alt-text"),
      () => CommandState(enabled && picture.isDefined),
      () =>
        picture match
          case Some(image) => Right(forms.altText(image))
          case None        => Left(ToolbarFailure(text("alt-text")))
      ,
      Some("accessibility_new")
    )
  )

  // ---------------------------------------------------------------------------------------------
  // Text
  // ---------------------------------------------------------------------------------------------

  /** Word's Format Painter: it copies the formatting at the selection, stays pressed, and puts it
    * on the next selection the pointer makes ([[DocumentActions.paint]]). Pressed again it lets go.
    */
  private def formatPainter: ToolbarAction = ToolbarAction(
    "format-painter",
    text("format-painter"),
    () => CommandState(enabled, Some(actions.painting.toString)),
    () => actions.togglePainter(),
    icon = Some("format_paint")
  )

  // To the next or the previous of the usual sizes, each run from its own, as Word's buttons do: a
  // selection of two sizes keeps two.
  private def sizeStep(id: String, up: Boolean, icon: String): ToolbarAction =
    def step(size: Double): Option[Double] =
      val sizes = DocumentActions.sizes
      if up then
        sizes.find(_ > size + 1e-9).orElse(Some(math.min(1638, (size / 10).floor * 10 + 10)))
      else sizes.findLast(_ < size - 1e-9).orElse(Some(size - 1).filter(_ >= 1))
    ToolbarAction(
      id,
      text(id),
      () => CommandState(enabled && actions.runs.exists(_.size.isDefined)),
      () =>
        val sizes = actions.runs.flatMap(_.size).map(FontSettings.points)
        common(sizes) match
          case Some(size) =>
            step(size).flatMap(DocumentActions.points) match
              case Some(next) => command(id, FormatCommands.SetMark, FontSize(next))
              case None       => Right(())
          case None => run(id)(eachRun(_, step))
      ,
      icon = Some(icon)
    )

  private def eachRun(tx: Transaction, step: Double => Option[Double]): Boolean =
    val covered = session.selection match
      case Some(range: RangeSelection) =>
        RangeFormatting
          .runsIn(tx.document, range)
          .zip(actions.runs)
          .map((run, format) =>
            (run, format.size.map(FontSettings.points), bounds(tx.document, range, run))
          )
      case _ => Vector.empty
    // Each stretch is selected, changed, and where it then lies remembered: cutting a run at the
    // selection's edge makes a new one of its other part.
    val changed = covered.map { case (run, size, (from, to)) =>
      tx.select(RangeSelection(Point.textBefore(run.id, from), Point.textBefore(run.id, to))): Unit
      size
        .flatMap(step)
        .flatMap(DocumentActions.points)
        .foreach(next => tx.dispatch(FormatCommands.SetMark, FontSize(next)): Unit)
      tx.selection
    }
    (changed.headOption.flatten, changed.lastOption.flatten) match
      case (Some(first: RangeSelection), Some(last: RangeSelection)) =>
        tx.select(RangeSelection(first.anchor, last.focus)).isRight
      case _ => false

  private def bounds(
      document: DocumentRead,
      range: RangeSelection,
      run: TextNode
  ): (Int, Int) =
    val (start, end)       = range.ordered(document)
    def offsetIn(p: Point) = p match
      case Point.Text(node, offset, _) if node == run.id => Some(offset)
      case _                                             => None
    (offsetIn(start).getOrElse(0), offsetIn(end).getOrElse(run.text.length))

  /** Selects the story the caret is in from its first to its last text: the body, a header, a note.
    */
  private def selectAll: ToolbarAction = ToolbarAction(
    "select-all",
    text("select-all"),
    () => CommandState(enabled),
    () =>
      val document = session.document
      val story    = session.selection match
        case Some(range: RangeSelection) => Flow.storyOfPoint(document, range.focus)
        case _                           => document.rootId
      (Flow.firstCaret(document, story), Flow.lastCaret(document, story)) match
        case (Some(first), Some(last)) =>
          session
            .update(TransactionMeta.labelled("select-all"))(
              _.select(RangeSelection(first, last)): Unit
            )
            .map(_ => ())
        case _ => Left(ToolbarFailure(text("select-all")))
    ,
    icon = Some("select_all")
  )

  private def pageBreak: ToolbarAction = ToolbarAction(
    "page-break",
    text("page-break"),
    () => CommandState(enabled),
    () => command("page-break", RichText.InsertBreak, BreakKind.Page),
    icon = Some("insert_page_break")
  )

  /** The symbols as a gallery; choosing one types it, in place of the selection. */
  private def symbol: ToolbarGallery[String] =
    val entries = Symbols.all.map(char => GalleryEntry(char, char, Preview()))
    ToolbarGallery[String](
      "symbol",
      text("symbol"),
      () => entries,
      () => ValueState(enabled, None),
      char => command("symbol", RichText.InsertText, char)
    )

  /** The link the selection's focus stands in. */
  def linkAt: Option[LinkNode] =
    session.selection
      .collect { case range: RangeSelection => range.focus }
      .flatMap(Links.linkAt(session.document, _))

  /** Links the selection, or retargets the link the caret is in. At a caret outside a link, `shown`
    * is typed first and linked, as Word's dialog does with its text to display; the caret stands
    * behind the new link then, so that what is typed next is no part of it.
    */
  def setLink(url: LinkUrl, title: Option[String], shown: String): Either[EditorError, Unit] =
    run("link") { tx =>
      // Whether the link's text was typed here; none where that failed.
      val typed: Option[Boolean] = tx.selection match
        case Some(range: RangeSelection) if range.isCollapsed && linkAt.isEmpty && shown.nonEmpty =>
          tx.dispatch(RichText.InsertText, shown)
          (range.focus, tx.selection) match
            case (Point.Text(_, _, _), Some(after: RangeSelection)) =>
              after.focus match
                case Point.Text(run, end, _) =>
                  val start = end - shown.length
                  Option.when(
                    start >= 0 && tx
                      .select(
                        RangeSelection(Point.textBefore(run, start), Point.textBefore(run, end))
                      )
                      .isRight
                  )(true)
                case _ => None
            case _ => None
        case _ => Some(false)
      typed.exists { own =>
        tx.dispatch(LinkCommands.SetLink, LinkTarget(url, title)) == CommandResult.Handled &&
        (!own || behindLink(tx))
      }
    }

  // The caret behind the link the selection ends in, where the paragraph goes on.
  private def behindLink(tx: Transaction): Boolean =
    val document = tx.document
    val behind   =
      for
        focus  <- tx.selection.collect { case range: RangeSelection => range.focus }
        link   <- Links.linkAt(document, focus)
        parent <- document.parentOf(link.id)
        at     <- document.indexOfChild(link.id)
      yield Point.childrenBefore(parent, at + 1)
    behind.forall(point => tx.select(RangeSelection.caret(point)).isRight)

  // ---------------------------------------------------------------------------------------------
  // The paragraph
  // ---------------------------------------------------------------------------------------------

  private def lengthOf(value: Length, perUnit: Int): Double =
    math.round(value.toEmu.toDouble / perUnit * 10000) / 10000.0

  private def number(
      id: String,
      unit: String,
      step: Double,
      min: Double,
      max: Double,
      icon: String,
      state: () => ValueState[Length],
      set: Length => Either[EditorError, Unit]
  ): ToolbarNumber =
    val per = RibbonItems.perUnit(unit)
    new ToolbarNumber(
      id,
      text(id),
      () =>
        val now = state()
        ValueState(now.enabled, now.current.map(lengthOf(_, per)))
      ,
      value =>
        Length
          .ofUnits(value, per)
          .toRight(ToolbarFailure(text("not-a-length", text(id))))
          .flatMap(set),
      step,
      min,
      max,
      value => s"${measures.number(value)} $unit",
      typed => measures.parse(typed, unit).map(lengthOf(_, per)).filter(v => v >= min && v <= max),
      Some(icon)
    )

  private def indent(
      id: String,
      read: ParagraphSettings => Option[Length],
      write: Length => FormatProperty,
      icon: String
  ): ToolbarNumber =
    val metric = measures.unit == "cm"
    number(
      id,
      measures.unit,
      if metric then 0.25 else 0.1,
      if metric then -20 else -8,
      if metric then 50 else 20,
      icon,
      () => ValueState(enabled, read(actions.paragraph)),
      length => command(id, FormatCommands.SetBlockFormat, write(length))
    )

  private def spacing(
      id: String,
      read: ParagraphSettings => Option[Length],
      write: Length => FormatProperty,
      icon: String
  ): ToolbarNumber =
    number(
      id,
      "pt",
      6,
      0,
      1584,
      icon,
      () => ValueState(enabled, read(actions.paragraph)),
      length => command(id, FormatCommands.SetBlockFormat, write(length))
    )

  // ---------------------------------------------------------------------------------------------
  // Tables
  // ---------------------------------------------------------------------------------------------

  private def cellAt: Option[CellContext] =
    Tables.contextAt(session.document, session.selection)

  /** A table of `rows` and `columns` in the Table Grid style, as the toolbar's button makes one. */
  def insertTable(rows: Int, columns: Int): Either[EditorError, Unit] =
    run("insert-table") { tx =>
      val size = TableSize(math.max(1, rows), math.max(1, columns), header = false)
      tx.dispatch(TableCommands.InsertTable, size) == CommandResult.Handled && {
        tx.dispatch(TableFormatCommands.SetTableStyle, Some(DefaultTemplate.TableGrid)): Unit
        true
      }
    }

  private def tableGrid: ToolbarGrid = new ToolbarGrid(
    "table-grid",
    text("table-grid"),
    () => CommandState(enabled && cellAt.isEmpty),
    insertTable,
    icon = Some("table")
  )

  private def headerRow: ToolbarAction = ToolbarAction(
    "header-row",
    text("header-row"),
    () =>
      val at = cellAt
      CommandState(enabled && at.isDefined, Some(at.exists(_.grid.table.header).toString))
    ,
    () => command("header-row", TableCommands.ToggleHeaderRow, ()),
    icon = Some("toolbar")
  )

  // The text blocks in the selected columns, top to bottom.
  private def columnBlocks(document: DocumentRead): Vector[NodeId] =
    Tables.coveredAt(document, session.selection).toVector.flatMap { (context, _, columns) =>
      for
        row    <- context.grid.cells
        column <- columns.toVector
        cell   <- row.lift(column).toVector.filterNot(_.covered)
        block  <- Flow.blocks(document, cell.id)
      yield block
    }

  /** The alignment of every paragraph in the selected columns. Word aligns paragraphs; a column's
    * own alignment, which Markdown has, is shown by no view of the Word profile and not in DOCX
    * (F-RB2).
    */
  private def columnAlignment: ToolbarChoice[Align] =
    ToolbarChoice[Align](
      "column-alignment",
      text("column-alignment"),
      Vector(
        ToolbarOption(Align.Start, text("align-start"), Some("align_horizontal_left")),
        ToolbarOption(Align.Center, text("align-center"), Some("align_horizontal_center")),
        ToolbarOption(Align.End, text("align-end"), Some("align_horizontal_right"))
      ),
      () =>
        val inTable = enabled && cellAt.isDefined
        ValueState(
          inTable,
          if inTable then common(columnBlocks(session.document).map(actions.alignmentOf)) else None
        )
      ,
      align =>
        run("column-alignment") { tx =>
          val kept   = tx.selection
          val blocks = columnBlocks(tx.document)
          blocks.foreach { block =>
            Flow.firstCaret(tx.document, block).foreach { at =>
              tx.select(RangeSelection.caret(at)): Unit
              tx.dispatch(FormatCommands.SetBlockFormat, Alignment(align)): Unit
            }
          }
          blocks.nonEmpty && tx.setSelection(kept).isRight
        }
    )

  /** Applies what the Table Properties dialog changed, as one step. */
  private[actions] def formatTable(
      changes: Vector[TableFormatChange],
      widths: Option[(NodeId, Vector[Length])],
      header: Boolean
  ): Either[EditorError, Unit] =
    if changes.isEmpty && widths.isEmpty && !header then Right(())
    else
      run("table-properties") { tx =>
        val formatted = changes.forall(change =>
          tx.dispatch(TableFormatCommands.FormatTable, change) == CommandResult.Handled
        )
        val sized = widths.forall(payload =>
          tx.dispatch(TableFormatCommands.SetColumnWidths, payload) == CommandResult.Handled
        )
        val headed =
          !header || tx.dispatch(TableCommands.ToggleHeaderRow, ()) == CommandResult.Handled
        formatted && sized && headed
      }

  // ---------------------------------------------------------------------------------------------
  // Pictures
  // ---------------------------------------------------------------------------------------------

  /** The picture the selection names: one selected as a node, or the one after a caret between
    * children.
    */
  def picture: Option[ImageNode] = actions.picture

  // Width or height, in the language's unit; the other side follows, as Word keeps the proportions.
  private def pictureSide(
      id: String,
      read: ImageNode => Option[PositivePixels],
      wide: Boolean,
      icon: String
  ): ToolbarNumber =
    number(
      id,
      measures.unit,
      if measures.unit == "cm" then 0.5 else 0.2,
      if measures.unit == "cm" then 0.1 else 0.05,
      if measures.unit == "cm" then 55.88 else 22,
      icon,
      () =>
        val image = picture
        ValueState(
          enabled && image.isDefined,
          image.flatMap(read).map(pixels => Length.pixels(pixels.value))
        )
      ,
      length =>
        val pixels = math.max(1, math.round(length.toEmu.toDouble / Length.PerPixel).toInt)
        command(
          id,
          ImageCommands.UpdateImage,
          image =>
            val side = PositivePixels.parse(pixels)
            def other(from: Option[PositivePixels], to: Option[PositivePixels]) =
              for
                old    <- from
                across <- to
                next   <- PositivePixels.parse(
                  math.max(1, math.round(across.value.toDouble * pixels / old.value).toInt)
                )
              yield next
            if wide then
              image
                .copy(width = side, height = other(image.width, image.height).orElse(image.height))
            else
              image.copy(
                height = side,
                width = other(image.height, image.width).orElse(image.width)
              )
        )
    )

  /** Puts a picture at the selection, or gives the selected one another address. */
  def setPicture(
      url: MediaUrl,
      alt: String,
      size: Option[(PositivePixels, PositivePixels)] = None
  ): Either[EditorError, Unit] =
    picture match
      case Some(_) =>
        command(
          "picture-url",
          ImageCommands.UpdateImage,
          image =>
            image.copy(
              source = if image.src == url then image.source else MediaReference(url),
              alt = alt
            )
        )
      case None => insertPicture(url, alt, size)

  /** Puts a picture at the selection, in place of what is selected. */
  def insertPicture(
      url: MediaUrl,
      alt: String,
      size: Option[(PositivePixels, PositivePixels)]
  ): Either[EditorError, Unit] =
    run("picture-url") { tx =>
      val open = tx.selection match
        case Some(range: RangeSelection) if !range.isCollapsed =>
          tx.dispatch(ClipboardCommands.DeleteSelection) == CommandResult.Handled
        case _ => true
      open && tx.dispatch(
        ImageCommands.InsertImage,
        ImageNode(
          newId(tx.document),
          MediaReference(url),
          alt,
          width = size.map(_._1),
          height = size.map(_._2)
        )
      ) == CommandResult.Handled
    }

  /** Gives the selected picture another source and, where it is known, its proportions at the width
    * it has.
    */
  def replacePicture(
      url: MediaUrl,
      size: Option[(PositivePixels, PositivePixels)]
  ): Either[EditorError, Unit] =
    command(
      "replace-picture",
      ImageCommands.UpdateImage,
      image =>
        val height = (image.width, size) match
          case (Some(width), Some((newWidth, newHeight))) =>
            PositivePixels.parse(
              math.max(1, math.round(width.value.toDouble * newHeight.value / newWidth.value).toInt)
            )
          case _ => image.height
        image.copy(source = MediaReference(url), height = height.orElse(image.height))
    )

  private[actions] def setAlt(alt: String): Either[EditorError, Unit] =
    command("alt-text", ImageCommands.UpdateImage, (_: ImageNode).copy(alt = alt))

private[actions] object RibbonItems:

  /** EMU per unit. */
  def perUnit(unit: String): Int = unit match
    case "in" => Length.PerInch
    case "pt" => Length.PerPoint
    case _    => Length.PerMillimetre * 10
