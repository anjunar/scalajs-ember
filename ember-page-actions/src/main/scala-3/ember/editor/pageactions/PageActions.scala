package ember.editor.pageactions

import ember.editor.actions.{ActionText, DocumentActions, EditorAddition, EditorParts, Measures, ParagraphRuler, RibbonAddition, RulerPage}
import ember.editor.core.*
import ember.editor.format.{FormatCommands, TextBlocks}
import ember.editor.image.{ImageCommands, ImageNode}
import ember.editor.ribbon.RibbonFragment
import ember.editor.richtext.{BreakKind, Flow, RichText}
import ember.editor.section.*
import ember.editor.toolbar.*

/** The Layout group of the Word profile (docs/WORD-LEVEL-PLAN.md, 5.12): margins, orientation,
  * size, columns, breaks, line numbers, hyphenation, the Page Setup dialog, a new text box, and a
  * selected picture's position and wrapping (WL9), over the sections the selection touches. An
  * application hands it to a document editor beside the page module's view
  * (`DocumentEditorOptions.additions`); an editor without pages leaves it out (D-WL112).
  */
object PageActions extends EditorAddition with RibbonAddition:

  override def needsPages: Boolean = true

  override def ribbonTexts(language: String): Map[String, String] =
    PageRibbonText.forLanguage(language)

  /** Where the items go in a ribbon (docs/RIBBON-PLAN.md, 5.4). */
  def ribbon(parts: EditorParts): RibbonFragment = PageRibbon.layout(parts)

  override def groups(
      session: EditorSession,
      text: ActionText,
      available: () => Boolean
  ): Vector[ToolbarGroup] =
    Vector(new PageActions(session, text, available).group)

  /** The ruler over the page of the caret's paragraph: its width and its body, from the section it
    * lies in. In a section of several columns the body is the first column's (D-WL114).
    */
  override def ruler(
      session: EditorSession,
      actions: DocumentActions,
      text: ActionText,
      available: () => Boolean
  ): Option[ParagraphRuler] =
    Some(new ParagraphRuler(session, actions, text, available, () => pageOf(session)))

  /** The page of the first section the selection touches, as the ruler measures it. */
  def pageOf(session: EditorSession): Option[RulerPage] =
    Sections.touchedBy(session.document, session.selection).headOption.map { section =>
      val setup = section.setup
      val start = setup.margins.start + setup.margins.gutter
      setup.columnBoxes.headOption match
        case Some((offset, width)) if setup.columns.count > 1 =>
          RulerPage(setup.size.width, start + offset, start + offset + width)
        case _ => RulerPage(setup.size.width, start, setup.size.width - setup.margins.end)
    }

  /** The margins of the Margins list, in its order. */
  val margins: Vector[(String, PageMargins)] = Vector(
    "normal" -> PageMargins.Normal,
    "narrow" -> PageMargins.Narrow,
    "wide"   -> PageMargins.Wide
  )

  /** The paper sizes of the Size list, upright. */
  val sizes: Vector[(String, PageSize)] = Vector(
    "a4"     -> PageSize.A4,
    "a5"     -> PageSize.A5,
    "a3"     -> PageSize.A3,
    "letter" -> PageSize.Letter,
    "legal"  -> PageSize.Legal
  )

  /** The narrowest and the lowest body a page setup may leave: a centimetre. */
  val Smallest: Length = Length.millimetres(10)

  /** A size upright, its width the smaller length. */
  def upright(size: PageSize): PageSize = if size.landscape then size.turned else size

  /** The Line Numbers list, in Word's order: none, or numbers that restart where the key says. */
  val lineNumbers: Vector[(String, Option[LineNumberRestart])] = Vector(
    "none"       -> None,
    "continuous" -> Some(LineNumberRestart.Continuous),
    "page"       -> Some(LineNumberRestart.EachPage),
    "section"    -> Some(LineNumberRestart.EachSection)
  )

  /** The key of the Line Numbers list a section's numbers show as. */
  def lineNumbersKey(numbering: LineNumbering): String =
    if !numbering.on then "none"
    else
      numbering.restart match
        case LineNumberRestart.Continuous  => "continuous"
        case LineNumberRestart.EachPage    => "page"
        case LineNumberRestart.EachSection => "section"

  /** The Wrap Text list, in Word's order: a picture in its line, or floating with the text wrapped
    * as the key says (D-WL224).
    */
  val wraps: Vector[(String, Option[FloatWrap])] = Vector(
    "inline"         -> None,
    "square"         -> Some(FloatWrap.Square),
    "tight"          -> Some(FloatWrap.Tight),
    "through"        -> Some(FloatWrap.Through),
    "top-and-bottom" -> Some(FloatWrap.TopAndBottom),
    "behind"         -> Some(FloatWrap.Behind),
    "in-front"       -> Some(FloatWrap.InFront)
  )

  /** The Position list, in Word's order: a floating picture aligned in the margins, down and
    * across.
    */
  val positions: Vector[(String, (FloatAlign, FloatAlign))] =
    for
      (downKey, down) <- Vector(
        "top"    -> FloatAlign.Start,
        "middle" -> FloatAlign.Center,
        "bottom" -> FloatAlign.End
      )
      (acrossKey, across) <- Vector(
        "start"  -> FloatAlign.Start,
        "center" -> FloatAlign.Center,
        "end"    -> FloatAlign.End
      )
    yield (s"$downKey-$acrossKey", (down, across))

/** What the Breaks list inserts, in Word's order: a page or column break in the text, or a section
  * break.
  */
enum PageBreak(val key: String):
  case Page       extends PageBreak("break-page")
  case Column     extends PageBreak("break-column")
  case NextPage   extends PageBreak("break-next-page")
  case Continuous extends PageBreak("break-continuous")
  case EvenPage   extends PageBreak("break-even-page")
  case OddPage    extends PageBreak("break-odd-page")

/** The Layout group over one session.
  *
  * The lists show the value every touched section shares and nothing where they differ; a choice
  * sets it in each of them and leaves the rest of each section's setup as it is, a section after
  * them keeping what it showed. The dialog shows the values the touched sections share, and empty
  * fields where they differ; what the user leaves alone stays as it is in each section, unless the
  * dialog applies to the whole document, which takes every value it shows, as Word's does.
  */
final class PageActions(
    session: EditorSession,
    base: ActionText,
    available: () => Boolean = () => true
):

  private val text     = PageText.over(base)
  private val measures = Measures(text)

  // The sections the selection touches, read once per document and selection.
  private var readFrom: AnyRef              = null
  private var readAt: Option[Selection]     = None
  private var readSections: Vector[Section] = Vector.empty

  /** The sections the selection touches, in order. */
  def sections: Vector[Section] =
    val document  = session.document
    val selection = session.selection
    if (readFrom ne document) || readAt != selection then
      readSections = Sections.touchedBy(document, selection)
      readFrom = document
      readAt = selection
    readSections

  /** One value of every touched section, or none where they differ. */
  def common[A](of: PageSetup => A): Option[A] =
    sections.map(section => of(section.setup)).distinct match
      case Vector(one) => Some(one)
      case _           => None

  private def enabled: Boolean = available() && session.selection.isDefined

  private def dispatch[A](
      id: String,
      command: EditorCommand[A],
      payload: A
  ): Either[EditorError, Unit] =
    if !available() then Left(ToolbarFailure(text("not-available")))
    else
      session
        .dispatch(TransactionMeta.labelled(id).withHistory(HistoryPolicy.Push))(command, payload)
        .flatMap(outcome =>
          if outcome.wasHandled then Right(()) else Left(ToolbarFailure(text(id)))
        )

  // Changes the targets' setups by `edit`, each from its own; refuses a body smaller than a
  // centimetre, and does nothing where nothing changes.
  private def change(
      id: String,
      targets: Vector[Section],
      scope: SectionScope,
      edit: PageSetup => PageSetup
  ): Either[EditorError, Unit] =
    val edited = targets.map(section => edit(section.setup))
    if edited.exists(setup =>
        setup.bodyWidth.toEmu < PageActions.Smallest.toEmu ||
          setup.bodyHeight.toEmu < PageActions.Smallest.toEmu
      )
    then Left(ToolbarFailure(text("page-too-small")))
    else if targets.zip(edited).forall((section, setup) => section.setup == setup) then Right(())
    else
      val each = (setup: PageSetup) =>
        val after = edit(setup).properties
        FormatSet.from(
          after.properties.filterNot(property =>
            setup.properties.get(property.propertyId).contains(property)
          )
        )
      dispatch(id, SectionCommands.ChangePageSetup, PageSetupChange(scope = scope, each = each))

  private def changeSelected(id: String, edit: PageSetup => PageSetup): Either[EditorError, Unit] =
    change(id, sections, SectionScope.Selected, edit)

  /** The group: margins, orientation, size, columns, breaks, line numbers, hyphenation and the Page
    * Setup dialog.
    */
  def group: ToolbarGroup =
    ToolbarGroup(
      text("layout"),
      Vector(
        ToolbarChoice[String](
          "margins",
          text("margins"),
          PageActions.margins.map((key, _) => ToolbarOption(key, text(s"margins-$key"))),
          () =>
            ValueState(
              enabled,
              common(_.margins).flatMap(margins =>
                PageActions.margins.find(_._2 == margins).map(_._1)
              )
            ),
          key =>
            PageActions.margins.find(_._1 == key) match
              case Some((_, margins)) => changeSelected("margins", _.copy(margins = margins))
              case None               => Left(ToolbarFailure(text("margins")))
        ),
        ToolbarChoice[Boolean](
          "orientation",
          text("orientation"),
          Vector(
            ToolbarOption(false, text("portrait"), Some("crop_portrait")),
            ToolbarOption(true, text("landscape"), Some("crop_landscape"))
          ),
          () => ValueState(enabled, common(_.size.landscape)),
          landscape =>
            changeSelected(
              "orientation",
              setup =>
                if setup.size.landscape == landscape then setup
                else setup.copy(size = setup.size.turned)
            )
        ),
        ToolbarChoice[String](
          "page-size",
          text("page-size"),
          PageActions.sizes.map((key, _) => ToolbarOption(key, text(s"size-$key"))),
          () =>
            ValueState(
              enabled,
              common(setup => PageActions.upright(setup.size))
                .flatMap(size => PageActions.sizes.find(_._2 == size).map(_._1))
            ),
          key =>
            PageActions.sizes.find(_._1 == key) match
              case Some((_, size)) =>
                changeSelected(
                  "page-size",
                  setup => setup.copy(size = if setup.size.landscape then size.turned else size)
                )
              case None => Left(ToolbarFailure(text("page-size")))
        ),
        ToolbarChoice[Int](
          "columns",
          text("columns"),
          Vector(1, 2, 3).map(count => ToolbarOption(count, text(s"columns-$count"))),
          () =>
            ValueState(
              enabled,
              common(_.columns)
                .filter(_.equal)
                .map(_.count)
                .filter(count => count >= 1 && count <= 3)
            ),
          count =>
            changeSelected(
              "columns",
              setup =>
                setup.copy(columns =
                  setup.columns.copy(count = count, widths = Vector.empty, spaces = Vector.empty)
                )
            )
        ),
        ToolbarChoice[PageBreak](
          "breaks",
          text("breaks"),
          PageBreak.values.toVector.map(kind => ToolbarOption(kind, text(kind.key))),
          () => ValueState(enabled, None),
          insertBreak
        ),
        ToolbarChoice[String](
          "line-numbers",
          text("line-numbers"),
          PageActions.lineNumbers.map((key, _) => ToolbarOption(key, text(s"line-numbers-$key"))),
          () => ValueState(enabled, commonLines.map(PageActions.lineNumbersKey)),
          lineNumbers
        ),
        ToolbarAction(
          "suppress-line-numbers",
          text("suppress-line-numbers"),
          () =>
            CommandState(
              enabled && suppressible.nonEmpty,
              Some(if suppressed then "true" else "false")
            ),
          () => suppressLineNumbers(!suppressed)
        ),
        ToolbarChoice[Boolean](
          "hyphenation",
          text("hyphenation"),
          Vector(
            ToolbarOption(false, text("hyphenation-none")),
            ToolbarOption(true, text("hyphenation-automatic"))
          ),
          () => ValueState(enabled, Some(Hyphenation.of(session.document).auto)),
          hyphenate
        ),
        ToolbarDialog(
          "page-setup",
          text("page-setup"),
          () => CommandState(enabled),
          () => Right(form)
        ),
        ToolbarAction(
          "text-box",
          text("text-box"),
          () => CommandState(enabled && boxable),
          () => insertTextBox()
        ),
        ToolbarChoice[String](
          "position",
          text("position"),
          PageActions.positions.map((key, _) => ToolbarOption(key, text(s"position-$key"))),
          () => ValueState(enabled && sized, placedAt),
          place
        ),
        ToolbarChoice[String](
          "wrap-text",
          text("wrap-text"),
          PageActions.wraps.map((key, _) => ToolbarOption(key, text(s"wrap-$key"))),
          () => ValueState(enabled && sized, picture.map(wrapKey)),
          wrapText
        )
      )
    )

  // -----------------------------------------------------------------------------------------
  // Text boxes (WL9, D-WL226)
  // -----------------------------------------------------------------------------------------

  // A caret in the text of the body, a header or a footer: where a text box can stand.
  private def boxable: Boolean =
    session.selection match
      case Some(range: RangeSelection) =>
        val document = session.document
        TextBoxNode.allowedIn(document, Flow.storyOfPoint(document, range.focus))
      case _ => false

  /** Puts a text box at the caret, square to the text at the start of its column, as Word's Draw
    * Text Box makes one, and the caret into it; one step.
    */
  def insertTextBox(): Either[EditorError, Unit] =
    dispatch("text-box", SectionCommands.InsertTextBox, TextBoxInsert())

  // -----------------------------------------------------------------------------------------
  // Pictures: position and wrapping (WL9)
  // -----------------------------------------------------------------------------------------

  /** The picture the selection names: one selected as a node, or the one after a caret between
    * children.
    */
  def picture: Option[ImageNode] =
    val document = session.document
    session.selection match
      case Some(selection: NodeSelection) =>
        selection.nodes.toVector.flatMap(document.node).collectFirst { case image: ImageNode =>
          image
        }
      case Some(range: RangeSelection) =>
        range.focus match
          case Point.Children(parent, index, _) =>
            document.childrenOf(parent).lift(index).flatMap(document.node).collect {
              case image: ImageNode => image
            }
          case _ => None
      case _ => None

  // Only a picture that says its size floats: the composer keeps that much free.
  private def sized: Boolean =
    picture.exists(image => image.width.isDefined && image.height.isDefined)

  private def wrapKey(image: ImageNode): String =
    val wrap = image.format.get(Floating).map(_.wrap)
    PageActions.wraps.find(_._2 == wrap).fold("inline")(_._1)

  private def placedAt: Option[String] =
    picture.flatMap(_.format.get(Floating)).flatMap { floating =>
      (floating.vertical, floating.horizontal) match
        case (
              FloatAxis(FloatFrom.Margin, _, Some(down)),
              FloatAxis(FloatFrom.Margin, _, Some(across))
            ) =>
          PageActions.positions.find(_._2 == (down, across)).map(_._1)
        case _ => None
    }

  // Gives the selected picture a new format, as one step; nothing where it stays the same.
  private def reformat(id: String, edit: ImageNode => FormatSet): Either[EditorError, Unit] =
    picture.filter(_ => sized) match
      case None        => Left(ToolbarFailure(text(id)))
      case Some(image) =>
        val format = edit(image)
        if format == image.format then Right(())
        else dispatch(id, ImageCommands.UpdateImage, (_: ImageNode).copy(format = format))

  /** Wraps the text around the selected picture as the key of the Wrap Text list says, or puts it
    * in its line. A picture that floats already keeps its place; one that comes out of its line
    * stands at the start of its column, at the top of its paragraph.
    */
  def wrapText(key: String): Either[EditorError, Unit] =
    PageActions.wraps.find(_._1 == key) match
      case None            => Left(ToolbarFailure(text("wrap-text")))
      case Some((_, wrap)) =>
        reformat(
          "wrap-text",
          image =>
            wrap.fold(image.format - Floating.propertyId)(kind =>
              image.format + image.format
                .get(Floating)
                .fold(Floating(wrap = kind))(
                  _.copy(wrap = kind)
                )
            )
        )

  /** Aligns the selected picture in the margins as the key of the Position list says. A picture in
    * its line floats with the text wrapped square around it, as Word's list does; one that floats
    * already keeps its wrapping and distances.
    */
  def place(key: String): Either[EditorError, Unit] =
    PageActions.positions.find(_._1 == key) match
      case None                      => Left(ToolbarFailure(text("position")))
      case Some((_, (down, across))) =>
        reformat(
          "position",
          image =>
            val floating = image.format.get(Floating).getOrElse(Floating(wrap = FloatWrap.Square))
            image.format + floating.copy(
              horizontal = FloatAxis(FloatFrom.Margin, align = Some(across)),
              vertical = FloatAxis(FloatFrom.Margin, align = Some(down))
            )
        )

  // -----------------------------------------------------------------------------------------
  // Line numbers (WL9)
  // -----------------------------------------------------------------------------------------

  /** The line numbers of every touched section, or none where they differ. */
  def commonLines: Option[LineNumbering] =
    val all = LineNumbering.of(session.document)
    sections.flatMap(section => all.lift(section.index)).distinct match
      case Vector(one) => Some(one)
      case _           => None

  /** Numbers the lines of the selected sections as the key of the Line Numbers list says: `none`,
    * or `continuous`, `page` or `section` for where the count restarts. A section that numbers
    * already keeps its step, first number and distance; one that does not starts with Word's: every
    * line, from 1, at the automatic distance.
    */
  def lineNumbers(key: String): Either[EditorError, Unit] =
    PageActions.lineNumbers.find(_._1 == key) match
      case None               => Left(ToolbarFailure(text("line-numbers")))
      case Some((_, restart)) =>
        val first = LineNumbering
          .of(session.document)
          .lift(sections.headOption.fold(0)(_.index))
          .filter(_.on)
          .getOrElse(LineNumbering())
        val value = restart.fold(LineNumbering.off)(at => first.copy(restart = at))
        if commonLines.contains(value) then Right(())
        else
          dispatch(
            "line-numbers",
            SectionCommands.ChangePageSetup,
            PageSetupChange(set = FormatSet.of(value))
          )

  // The paragraphs and headings of the selection, the blocks whose lines are counted.
  private def suppressible: Vector[EditorNode] =
    val document = session.document
    TextBlocks
      .blocksIn(document, session.selection)
      .flatMap(document.node)
      .filter(node => TextBlocks.isTextBlock(node))

  private def suppressed: Boolean =
    val blocks = suppressible
    blocks.nonEmpty && blocks.forall {
      case formatted: FormattedNode => formatted.format.get(SuppressLineNumbers).exists(_.on)
      case _                        => false
    }

  /** Leaves the selected paragraphs out of the count, or takes them back into it. */
  def suppressLineNumbers(on: Boolean): Either[EditorError, Unit] =
    if on then
      dispatch("suppress-line-numbers", FormatCommands.SetBlockFormat, SuppressLineNumbers(true))
    else
      dispatch(
        "suppress-line-numbers",
        FormatCommands.ClearBlockFormat,
        SuppressLineNumbers.propertyId
      )

  /** Hyphenates the document automatically, or not: Word's Hyphenation list. Its zone, limit and
    * capitals stay as they are.
    */
  def hyphenate(on: Boolean): Either[EditorError, Unit] =
    val current = Hyphenation.of(session.document)
    if current.auto == on then Right(())
    else dispatch("hyphenation", SectionCommands.SetHyphenation, current.copy(auto = on))

  /** Inserts a break of the Breaks list at the selection. */
  def insertBreak(kind: PageBreak): Either[EditorError, Unit] = kind match
    case PageBreak.Page     => dispatch(kind.key, RichText.InsertBreak, BreakKind.Page)
    case PageBreak.Column   => dispatch(kind.key, RichText.InsertBreak, BreakKind.Column)
    case PageBreak.NextPage =>
      dispatch(kind.key, SectionCommands.InsertSectionBreak, SectionStart.NextPage)
    case PageBreak.Continuous =>
      dispatch(kind.key, SectionCommands.InsertSectionBreak, SectionStart.Continuous)
    case PageBreak.EvenPage =>
      dispatch(kind.key, SectionCommands.InsertSectionBreak, SectionStart.EvenPage)
    case PageBreak.OddPage =>
      dispatch(kind.key, SectionCommands.InsertSectionBreak, SectionStart.OddPage)

  /** Word's Page Setup dialog: margins, orientation, paper, the header's and footer's distances, a
    * different first page and the vertical alignment, for the selected sections or the whole
    * document.
    */
  def form: DialogForm =
    val unit                            = measures.unit
    def length(of: PageSetup => Length) = common(of).fold("")(measures.show(_, unit))
    val sizeKey = common(setup => PageActions.upright(setup.size)).fold("")(size =>
      PageActions.sizes.find(_._2 == size).fold("custom")(_._1)
    )
    val shown = DialogForm(
      text("page-setup"),
      Vector(
        FormSection(
          text("margins"),
          Vector(
            FormField.Text("margin-top", text("margin-top"), length(_.margins.top)),
            FormField.Text("margin-bottom", text("margin-bottom"), length(_.margins.bottom)),
            FormField.Text("margin-start", text("margin-start"), length(_.margins.start)),
            FormField.Text("margin-end", text("margin-end"), length(_.margins.end)),
            FormField.Text("gutter", text("gutter"), length(_.margins.gutter))
          )
        ),
        FormSection(
          text("orientation"),
          Vector(
            FormField.Choice(
              "orientation",
              text("orientation"),
              Vector(
                FormOption("portrait", text("portrait")),
                FormOption("landscape", text("landscape"))
              ),
              common(_.size.landscape).fold("")(landscape =>
                if landscape then "landscape" else "portrait"
              )
            )
          )
        ),
        FormSection(
          text("paper"),
          Vector(
            FormField.Choice(
              "page-size",
              text("page-size"),
              PageActions.sizes.map((key, _) => FormOption(key, text(s"size-$key"))) :+
                FormOption("custom", text("custom")),
              sizeKey
            ),
            FormField.Text("page-width", text("page-width"), length(_.size.width)),
            FormField.Text("page-height", text("page-height"), length(_.size.height))
          )
        ),
        FormSection(
          text("layout"),
          Vector(
            FormField.Text(
              "header-distance",
              text("header-distance"),
              length(_.margins.header)
            ),
            FormField.Text(
              "footer-distance",
              text("footer-distance"),
              length(_.margins.footer)
            ),
            FormField
              .Check("title-page", text("title-page"), common(_.titlePage).fold("")(_.toString)),
            FormField.Choice(
              "vertical-alignment",
              text("vertical-alignment"),
              PageAlign.values.toVector.map(align =>
                FormOption(align.toString, text(s"align-${align.toString.toLowerCase}"))
              ),
              common(_.verticalAlign).fold("")(_.toString)
            )
          )
        ),
        FormSection(
          text("apply-to"),
          Vector(
            FormField.Choice(
              "apply-to",
              text("apply-to"),
              Vector(
                FormOption("selected", text("apply-selected")),
                FormOption("whole", text("apply-whole"))
              ),
              "selected"
            )
          )
        )
      ),
      _ => Right(()),
      apply = text("ok"),
      cancel = text("cancel")
    )
    shown.copy(submit = values => submit(shown.initial, values))

  // Applies the dialog's values: what changed for the selected sections, everything shown for the
  // whole document.
  private def submit(
      before: Map[String, String],
      values: Map[String, String]
  ): Either[EditorError, Unit] =
    val whole                              = values.get("apply-to").contains("whole")
    def typed(key: String): Option[String] =
      values
        .get(key)
        .map(_.trim)
        .filter(value => value.nonEmpty && (whole || value != before.getOrElse(key, "").trim))
    def lengthOf(key: String, positive: Boolean = false): Either[EditorError, Option[Length]] =
      typed(key) match
        case None        => Right(None)
        case Some(value) =>
          measures
            .parse(value, measures.unit)
            .filter(length => if positive then length.toEmu > 0 else length.toEmu >= 0)
            .map(Some(_))
            .toRight(ToolbarFailure(text("not-a-length", text(key))))
    for
      top    <- lengthOf("margin-top")
      bottom <- lengthOf("margin-bottom")
      start  <- lengthOf("margin-start")
      end    <- lengthOf("margin-end")
      gutter <- lengthOf("gutter")
      header <- lengthOf("header-distance")
      footer <- lengthOf("footer-distance")
      width  <- lengthOf("page-width", positive = true)
      height <- lengthOf("page-height", positive = true)
      result <-
        val preset =
          typed("page-size").flatMap(key => PageActions.sizes.find(_._1 == key)).map(_._2)
        val landscape = typed("orientation").map(_ == "landscape")
        val titlePage = typed("title-page").map(_ == "true")
        val align     =
          typed("vertical-alignment").flatMap(name => PageAlign.values.find(_.toString == name))
        val edit = (setup: PageSetup) =>
          val margins = setup.margins.copy(
            top = top.getOrElse(setup.margins.top),
            bottom = bottom.getOrElse(setup.margins.bottom),
            start = start.getOrElse(setup.margins.start),
            end = end.getOrElse(setup.margins.end),
            gutter = gutter.getOrElse(setup.margins.gutter),
            header = header.getOrElse(setup.margins.header),
            footer = footer.getOrElse(setup.margins.footer)
          )
          // Typed lengths win over a chosen size, as Word's dialog turns to Custom when one is typed.
          val sized =
            if width.isDefined || height.isDefined then
              PageSize(width.getOrElse(setup.size.width), height.getOrElse(setup.size.height))
            else preset.fold(setup.size)(size => if setup.size.landscape then size.turned else size)
          val turned = landscape match
            case Some(wanted) if wanted != sized.landscape => sized.turned
            case _                                         => sized
          setup.copy(
            size = turned,
            margins = margins,
            titlePage = titlePage.getOrElse(setup.titlePage),
            verticalAlign = align.getOrElse(setup.verticalAlign)
          )
        if whole then change("page-setup", Sections.of(session.document), SectionScope.Whole, edit)
        else change("page-setup", sections, SectionScope.Selected, edit)
    yield result
