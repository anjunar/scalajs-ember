package ember.editor.pageactions

import ember.editor.actions.{ActionText, EditorAddition, EditorParts, RibbonAddition}
import ember.editor.core.*
import ember.editor.field.{FieldCommands, FieldKind}
import ember.editor.ribbon.RibbonFragment
import ember.editor.richtext.{Flow, RichText}
import ember.editor.section.*
import ember.editor.toolbar.*

/** Word's Header & Footer group of the Insert tab and its Header & Footer tools
  * (docs/WORD-LEVEL-PLAN.md, 5.7.6 and 5.12; WL6): headers, footers, page numbers and dates; a
  * different first page, different odd and even pages, the link to the section before, removing a
  * header or footer and closing it. An application hands it to a document editor that shows pages
  * (`DocumentEditorOptions.additions`), beside [[PageActions]] and [[ReferenceActions]].
  */
object HeaderFooterActions extends EditorAddition with RibbonAddition:

  override def needsPages: Boolean = true

  override def ribbonTexts(language: String): Map[String, String] =
    PageRibbonText.forLanguage(language)

  /** Where the items go in a ribbon (docs/RIBBON-PLAN.md, 5.4). */
  def ribbon(parts: EditorParts): RibbonFragment = PageRibbon.headerFooter(parts)

  override def groups(
      session: EditorSession,
      text: ActionText,
      available: () => Boolean
  ): Vector[ToolbarGroup] =
    val actions = new HeaderFooterActions(session, text, available)
    Vector(actions.group, actions.tools)

  /** The patterns of the Date & Time list in a language: a short date, a long one and the time. */
  def datePatterns(language: String): Vector[(String, String)] =
    val (short, long, time) = language.toLowerCase.takeWhile(_.isLetter) match
      case "de" => ("dd.MM.yyyy", "d. MMMM yyyy", "HH:mm")
      case "es" => ("dd/MM/yyyy", "d 'de' MMMM 'de' yyyy", "H:mm")
      case "fr" => ("dd/MM/yyyy", "d MMMM yyyy", "HH:mm")
      case "it" => ("dd/MM/yyyy", "d MMMM yyyy", "HH:mm")
      case "nl" => ("dd-MM-yyyy", "d MMMM yyyy", "HH:mm")
      case "pl" => ("dd.MM.yyyy", "d MMMM yyyy", "HH:mm")
      case "pt" => ("dd/MM/yyyy", "d 'de' MMMM 'de' yyyy", "HH:mm")
      case "sv" => ("yyyy-MM-dd", "d MMMM yyyy", "HH:mm")
      case "tr" => ("dd.MM.yyyy", "d MMMM yyyy", "HH:mm")
      case "cs" => ("dd.MM.yyyy", "d. MMMM yyyy", "H:mm")
      case "ru" => ("dd.MM.yyyy", "d MMMM yyyy 'г.'", "H:mm")
      case "uk" => ("dd.MM.yyyy", "d MMMM yyyy 'р.'", "HH:mm")
      case "ja" => ("yyyy/MM/dd", "yyyy年M月d日", "H:mm")
      case "ko" => ("yyyy-MM-dd", "yyyy년 M월 d일", "HH:mm")
      case "zh" => ("yyyy/M/d", "yyyy年M月d日", "H:mm")
      case _    => ("M/d/yyyy", "MMMM d, yyyy", "h:mm AM/PM")
    Vector("date-short" -> short, "date-long" -> long, "time" -> time)

/** Where the Page Number list puts a page number: at the top or the bottom of the caret's pages, in
  * their header or footer, or at the caret; Page X of Y and the number of pages at the caret.
  */
enum PageNumberPlace(val key: String):
  case Top         extends PageNumberPlace("page-number-top")
  case Bottom      extends PageNumberPlace("page-number-bottom")
  case Current     extends PageNumberPlace("page-number-current")
  case PageOfPages extends PageNumberPlace("page-number-of-pages")
  case PageCount   extends PageNumberPlace("page-number-count")

/** The Header & Footer groups over one session.
  *
  * Header and Footer put the caret into the header or footer of the caret's section (D-WL163), made
  * where there is none, as [[SectionCommands.EditHeaderFooter]] does; the page view shows it live
  * on the page it stands on. The tools act on the header or footer the caret is in: on the section
  * this group entered it for, where the caret is in the story that section shows, else on the
  * section that holds the story. Close puts the caret back where it was in the body.
  */
final class HeaderFooterActions(
    session: EditorSession,
    base: ActionText,
    available: () => Boolean = () => true
):

  private val text = StoryText.over(base)

  // The selection outside any header or footer as the group last saw it, for Close; and the target
  // this group last entered, for the tools.
  private var bodySelection: Option[Selection]    = None
  private var entered: Option[HeaderFooterTarget] = None

  private def enabled: Boolean = available() && session.selection.isDefined

  private def focus: Option[Point] = session.selection.collect { case range: RangeSelection =>
    range.focus
  }

  /** The header or footer the caret is in. */
  def story: Option[HeaderFooterNode] =
    val document = session.document
    focus.flatMap(point =>
      document.node(Flow.storyOfPoint(document, point)).collect { case node: HeaderFooterNode =>
        node
      }
    )

  /** What the tools act on: the header or footer the caret is in, for the section this group
    * entered it for where that section shows it, else for the section that holds it.
    */
  def target: Option[HeaderFooterTarget] =
    val document = session.document
    story.flatMap(node =>
      entered
        .filter(target => HeaderFooters.storyOf(document, target).exists(_.id == node.id))
        .orElse(HeaderFooters.targetOf(document, node.id))
    )

  // Keeps the selection while it is outside the headers and footers: after each commit, so that the
  // group sees each selection the user makes there. It listens itself, since a ribbon asks only the
  // items it shows for their state, where the toolbar asks every one (F-RB3). The session ends with
  // its editor, and the listener with it.
  private def remember(): Unit =
    if story.isEmpty then session.selection.foreach(selection => bodySelection = Some(selection))

  session.onCommit(commit => if commit.selectionChanged then remember()): Unit

  private def inStory: Boolean =
    remember()
    enabled && story.isDefined

  // The section of the caret: the target's where it is in a header or footer, else the first the
  // selection touches.
  private def section: Int =
    target
      .map(_.section)
      .getOrElse(
        Sections.touchedBy(session.document, session.selection).headOption.fold(0)(_.index)
      )

  private def failed(id: String): Left[EditorError, Unit] = Left(ToolbarFailure(text(id)))

  // Runs `body` as one step of the history; a body that answers false takes back what it did.
  private def run(id: String)(body: Transaction => Boolean): Either[EditorError, Unit] =
    if !available() then Left(ToolbarFailure(text("not-available")))
    else
      var done = false
      session
        .update(TransactionMeta.labelled(id).withHistory(HistoryPolicy.Push)) { tx =>
          done = body(tx)
          if !done then tx.reject(ToolbarFailure(text(id))): Unit
        }
        .left
        .map(error => error: EditorError)
        .flatMap(_ => if done then Right(()) else failed(id))

  private def handled(result: CommandResult): Boolean = result == CommandResult.Handled

  /** Puts the caret into the header or footer of the caret's section, in the variant of the one it
    * is in, if any.
    */
  def edit(role: HeaderFooterRole): Either[EditorError, Unit] =
    remember()
    val wanted = HeaderFooterTarget(
      role,
      target.map(_.variant).getOrElse(HeaderFooterVariant.Default),
      section
    )
    val id = if role == HeaderFooterRole.Header then "header" else "footer"
    run(id)(tx => handled(tx.dispatch(SectionCommands.EditHeaderFooter, wanted)))
      .map(_ => entered = Some(wanted))

  /** Puts a page number where the Page Number list says. */
  def pageNumber(place: PageNumberPlace): Either[EditorError, Unit] =
    remember()
    def field(tx: Transaction, kind: FieldKind) =
      handled(tx.dispatch(FieldCommands.InsertField, kind))
    def typed(tx: Transaction, value: String) = handled(tx.dispatch(RichText.InsertText, value))
    place match
      case PageNumberPlace.Top | PageNumberPlace.Bottom =>
        val role =
          if place == PageNumberPlace.Top then HeaderFooterRole.Header else HeaderFooterRole.Footer
        val wanted = HeaderFooterTarget(role, HeaderFooterVariant.Default, section)
        run(place.key)(tx =>
          handled(tx.dispatch(SectionCommands.EditHeaderFooter, wanted)) &&
            field(tx, FieldKind.PageNumber)
        ).map(_ => entered = Some(wanted))
      case PageNumberPlace.Current     => run(place.key)(field(_, FieldKind.PageNumber))
      case PageNumberPlace.PageOfPages =>
        run(place.key)(tx =>
          typed(tx, text("page-word")) && field(tx, FieldKind.PageNumber) &&
            typed(tx, text("of-word")) && field(tx, FieldKind.PageCount)
        )
      case PageNumberPlace.PageCount => run(place.key)(field(_, FieldKind.PageCount))

  /** Puts the date or time now at the caret, in a pattern of the Date & Time list. */
  def dateTime(pattern: String): Either[EditorError, Unit] =
    run("date-time")(tx =>
      handled(tx.dispatch(FieldCommands.InsertField, FieldKind.DateTime(pattern)))
    )

  // Changes the page setup of the target's section by `edit`, through a selection in that section
  // for the length of the step.
  private def changeSetup(id: String, edit: PageSetup => PageSetup): Either[EditorError, Unit] =
    target match
      case None         => failed(id)
      case Some(target) =>
        val document = session.document
        val sections = Sections.of(document)
        sections.lift(target.section) match
          case None          => failed(id)
          case Some(section) =>
            val in = section.node match
              case Some(marker) =>
                document.indexOfChild(marker).map(Point.childrenBefore(document.rootId, _))
              case None => Some(Point.childrenBefore(document.rootId, 0))
            val change = PageSetupChange(each =
              setup =>
                FormatSet.from(
                  edit(setup).properties.properties.filterNot(property =>
                    setup.properties.get(property.propertyId).contains(property)
                  )
                )
            )
            val kept = session.selection
            in.fold(failed(id))(point =>
              run(id)(tx =>
                tx.select(RangeSelection.caret(point)).isRight &&
                  handled(tx.dispatch(SectionCommands.ChangePageSetup, change)) &&
                  tx.setSelection(kept).isRight
              )
            )

  /** Whether the target's section has a different first page. */
  def titlePage: Option[Boolean] =
    target
      .flatMap(target => Sections.of(session.document).lift(target.section))
      .map(_.setup.titlePage)

  /** Gives the target's section a different first page, or takes it away. */
  def setTitlePage(on: Boolean): Either[EditorError, Unit] =
    changeSetup("different-first-page", _.copy(titlePage = on))

  /** Gives the even pages headers and footers of their own, or takes them away (D-WL162). */
  def setOddEven(on: Boolean): Either[EditorError, Unit] =
    run("odd-even")(tx => handled(tx.dispatch(SectionCommands.SetOddEvenPages, on)))

  /** Whether the target takes its story from the section before. */
  def linked: Option[Boolean] =
    target.map(target => HeaderFooters.linked(session.document, target))

  /** Links the target to the section before, or unlinks it. */
  def link(on: Boolean): Either[EditorError, Unit] =
    target.filter(_.section > 0) match
      case None         => failed("link-to-previous")
      case Some(target) =>
        run("link-to-previous")(tx =>
          handled(tx.dispatch(SectionCommands.LinkHeaderFooter, HeaderFooterLink(target, on)))
        )

  // The body's selection kept, where it still holds, else the body's first caret.
  private def backInBody(tx: Transaction): Boolean =
    val document = tx.document
    val kept     = bodySelection.filter {
      case range: RangeSelection =>
        range.anchor.validateIn(document).isEmpty && range.focus.validateIn(document).isEmpty &&
        document.node(Flow.storyOfPoint(document, range.focus)).forall {
          case _: HeaderFooterNode => false
          case _                   => true
        }
      case _ => false
    }
    kept
      .orElse(Flow.firstCaret(document, document.rootId).map(RangeSelection.caret))
      .exists(selection => tx.select(selection).isRight)

  /** Deletes the header or footer the caret is in, for every section that shows it, and puts the
    * caret back into the body.
    */
  def remove(): Either[EditorError, Unit] =
    target match
      case None         => failed("remove-header-footer")
      case Some(target) =>
        run("remove-header-footer")(tx =>
          handled(tx.dispatch(SectionCommands.RemoveHeaderFooter, target)) && backInBody(tx)
        )

  /** Puts the caret back where it was in the body before it went into a header or footer. */
  def close(): Either[EditorError, Unit] =
    if !available() then Left(ToolbarFailure(text("not-available")))
    else
      var done = false
      session
        .update(TransactionMeta.labelled("close-header-footer")) { tx => done = backInBody(tx) }
        .left
        .map(error => error: EditorError)
        .flatMap(_ => if done then Right(()) else failed("close-header-footer"))

  private def toggle(on: Option[Boolean]): Option[String] = Some(on.contains(true).toString)

  /** Word's Header & Footer group of the Insert tab, with the Date & Time list. */
  def group: ToolbarGroup =
    ToolbarGroup(
      text("header-footer"),
      Vector(
        ToolbarAction(
          "header",
          text("header"),
          () =>
            remember()
            CommandState(enabled)
          ,
          () => edit(HeaderFooterRole.Header),
          icon = Some("vertical_align_top")
        ),
        ToolbarAction(
          "footer",
          text("footer"),
          () =>
            remember()
            CommandState(enabled)
          ,
          () => edit(HeaderFooterRole.Footer),
          icon = Some("vertical_align_bottom")
        ),
        ToolbarChoice[PageNumberPlace](
          "page-number",
          text("page-number"),
          PageNumberPlace.values.toVector.map(place => ToolbarOption(place, text(place.key))),
          () => ValueState(enabled, None),
          pageNumber
        ),
        ToolbarChoice[String](
          "date-time",
          text("date-time"),
          HeaderFooterActions
            .datePatterns(text.language)
            .map((key, pattern) => ToolbarOption(pattern, text(key))),
          () => ValueState(enabled, None),
          dateTime
        )
      )
    )

  /** Word's Header & Footer tools, for the header or footer the caret is in. */
  def tools: ToolbarGroup =
    ToolbarGroup(
      text("header-footer-tools"),
      Vector(
        ToolbarAction(
          "different-first-page",
          text("different-first-page"),
          () => CommandState(inStory, toggle(titlePage)),
          () => setTitlePage(!titlePage.contains(true))
        ),
        ToolbarAction(
          "odd-even",
          text("odd-even"),
          () => CommandState(inStory, toggle(Some(HeaderFooters.oddEven(session.document)))),
          () => setOddEven(!HeaderFooters.oddEven(session.document))
        ),
        ToolbarAction(
          "link-to-previous",
          text("link-to-previous"),
          () => CommandState(inStory && target.exists(_.section > 0), toggle(linked)),
          () => link(!linked.contains(true))
        ),
        ToolbarAction(
          "remove-header-footer",
          text("remove-header-footer"),
          () => CommandState(inStory),
          () => remove()
        ),
        ToolbarAction(
          "close-header-footer",
          text("close-header-footer"),
          () => CommandState(inStory),
          () => close(),
          icon = Some("close")
        )
      )
    )
