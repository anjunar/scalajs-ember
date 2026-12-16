package ember.editor.actions

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.toolbar.ToolbarFailure

/** A marker of the ruler that the pointer drags (docs/WORD-LEVEL-PLAN.md, 5.12). */
enum RulerMarker:

  /** The first line's indent: the triangle at the top. */
  case FirstLine

  /** The start indent of the lines after the first: the triangle at the bottom. The first line
    * stays where it is.
    */
  case Hanging

  /** The start indent of every line: the box below the hanging indent. The first line moves with
    * it.
    */
  case Start

  /** The end indent: the triangle at the bottom on the end side. */
  case End

/** One tab stop on the ruler: where, from the start margin, and how text lines up at it. */
final case class RulerTab(position: Length, align: TabAlign)

/** The page a ruler stands over: its width and where its body begins and ends, from the page's
  * start edge.
  */
final case class RulerPage(width: Length, bodyStart: Length, bodyEnd: Length)

/** What the ruler shows for the caret's paragraph. Every length is from the page's start edge,
  * except the tab stops', which are from the start margin, as the format keeps them.
  *
  * @param indentStart
  *   the paragraph's start indent, from the body's start
  * @param indentEnd
  *   its end indent, from the body's end
  * @param firstLine
  *   the first line's offset from the start indent, negative for a hanging indent
  * @param tabs
  *   its tab stops
  * @param interval
  *   the default stops' interval, from the start margin
  */
final case class RulerState(
    page: RulerPage,
    indentStart: Length,
    indentEnd: Length,
    firstLine: Length,
    tabs: Vector[RulerTab],
    interval: Length = TabLayout.DefaultInterval
):

  /** Where a marker stands. */
  def at(marker: RulerMarker): Length = marker match
    case RulerMarker.FirstLine                   => page.bodyStart + indentStart + firstLine
    case RulerMarker.Hanging | RulerMarker.Start => page.bodyStart + indentStart
    case RulerMarker.End                         => page.bodyEnd - indentEnd

  /** Where a tab stop stands. */
  def at(tab: RulerTab): Length = page.bodyStart + tab.position

  /** The indents after `marker` is dragged to `to`: the start, the end and the first line's offset.
    * The marker stays on the page, and the text keeps [[RulerState.Narrowest]] between its start
    * and its end.
    */
  def dragged(marker: RulerMarker, to: Length): (Length, Length, Length) =
    val narrowest = RulerState.Narrowest.toEmu
    val x         = math.max(0, math.min(page.width.toEmu, to.toEmu))
    val first     = at(RulerMarker.FirstLine).toEmu
    val start     = at(RulerMarker.Start).toEmu
    val end       = at(RulerMarker.End).toEmu
    marker match
      case RulerMarker.FirstLine =>
        val placed = math.min(x, end - narrowest)
        (indentStart, indentEnd, Length.emu(placed - start))
      case RulerMarker.Hanging =>
        val placed = math.min(x, end - narrowest)
        (Length.emu(placed - page.bodyStart.toEmu), indentEnd, Length.emu(first - placed))
      case RulerMarker.Start =>
        val shift = x - start
        val most  = end - narrowest - math.max(first, start)
        val moved = math.min(shift, most)
        (Length.emu(start + moved - page.bodyStart.toEmu), indentEnd, firstLine)
      case RulerMarker.End =>
        val placed = math.max(x, math.max(first, start) + narrowest)
        (indentStart, Length.emu(page.bodyEnd.toEmu - placed), firstLine)

  /** The default stops the ruler marks: every interval from the start margin, after the last custom
    * stop and before the body's end.
    */
  def defaultStops: Vector[Length] =
    val step = math.max(1, interval.toEmu)
    val from = tabs.map(_.position.toEmu).maxOption.getOrElse(0)
    val last = page.bodyEnd.toEmu - page.bodyStart.toEmu
    Iterator
      .iterate(step)(_ + step)
      .takeWhile(_ < last)
      .filter(_ > from)
      .map(Length.emu)
      .toVector

object RulerState:

  /** The least room the indents leave for the text: half a centimetre. */
  val Narrowest: Length = Length.millimetres(5)

  /** `position` on the grid of `step` from `origin`, as the ruler snaps: a quarter of a centimetre
    * in German, an eighth of an inch in English.
    */
  def snap(position: Length, origin: Length, step: Length): Length =
    val size   = math.max(1, step.toEmu).toDouble
    val offset = position.toEmu - origin.toEmu
    Length.emu(origin.toEmu + (math.round(offset / size) * size).toInt)

/** The ruler over the caret's paragraph (docs/WORD-LEVEL-PLAN.md, 5.12): its indents and tab stops
  * on the page that `page` gives, and what the pointer does to them. Each change is one step of the
  * history, for every selected paragraph; the tab stops shown and changed are the first
  * paragraph's.
  *
  * @param page
  *   the page the caret's paragraph stands on, or none: then there is no ruler
  */
final class ParagraphRuler(
    session: EditorSession,
    actions: DocumentActions,
    text: ActionText,
    available: () => Boolean,
    page: () => Option[RulerPage]
):

  private val measures = Measures(text)

  /** The grid the markers snap to: a quarter of a centimetre, or an eighth of an inch. */
  val step: Length =
    if measures.unit == "in" then Length.emu(Length.PerInch / 8)
    else Length.emu(Length.PerMillimetre * 5 / 2)

  /** A length as the ruler's tooltip shows it, in the language's unit. */
  def show(length: Length): String = measures.show(length, measures.unit)

  /** What the ruler shows now, if there is a paragraph and a page. */
  def state: Option[RulerState] =
    for
      box   <- page()
      block <- actions.blocks.headOption
    yield RulerState(
      box,
      block.indentStart,
      block.indentEnd,
      block.firstLineIndent,
      block.tabStops
        .filter(_.align != TabAlign.Number)
        .map(stop => RulerTab(stop.position, stop.align))
    )

  private def enabled: Boolean = available() && session.selection.isDefined

  private def change(label: String)(properties: Vector[FormatProperty]): Either[EditorError, Unit] =
    if !enabled then Left(ToolbarFailure(text("not-available")))
    else if properties.isEmpty then Right(())
    else
      session
        .update(TransactionMeta.labelled(label).withHistory(HistoryPolicy.Push)) { tx =>
          properties.foreach(property => tx.dispatch(FormatCommands.SetBlockFormat, property): Unit)
        }
        .map(_ => ())

  /** Drags a marker to `to`, from the page's start edge. */
  def drag(marker: RulerMarker, to: Length): Either[EditorError, Unit] =
    state.fold[Either[EditorError, Unit]](Right(())) { now =>
      val (start, end, first) = now.dragged(marker, to)
      change("ruler-indent")(
        Vector(
          Option.when(start != now.indentStart)(IndentStart(start)),
          Option.when(end != now.indentEnd)(IndentEnd(end)),
          Option.when(first != now.firstLine)(FirstLineIndent(first))
        ).flatten
      )
    }

  // The first selected paragraph's own stops.
  private def own: TabStops =
    TextBlocks
      .blocksIn(session.document, session.selection)
      .headOption
      .flatMap(session.document.node)
      .collect { case node: FormattedNode => node.format }
      .flatMap(_.get(TabStops))
      .getOrElse(TabStops(Vector.empty))

  private def without(stops: TabStops, position: Length): TabStops =
    val owned = stops.stops.exists(_.position == position)
    TabStops(
      stops.stops.filterNot(_.position == position),
      if owned then stops.cleared else (stops.cleared :+ position).distinct.sorted
    )

  private def adding(stops: TabStops, stop: TabStop): TabStops =
    TabStops(
      (stops.stops.filterNot(_.position == stop.position) :+ stop).sortBy(_.position),
      stops.cleared.filterNot(_ == stop.position)
    )

  /** Adds a tab stop at `at`, from the page's start edge, on the body. */
  def addTab(at: Length, align: TabAlign = TabAlign.Start): Either[EditorError, Unit] =
    state.fold[Either[EditorError, Unit]](Right(())) { now =>
      val position = at - now.page.bodyStart
      if position.toEmu <= 0 || at.toEmu >= now.page.bodyEnd.toEmu then Right(())
      else change("ruler-tab")(Vector(adding(own, TabStop(position, align))))
    }

  /** Moves a tab stop to `to`, from the page's start edge; off the body it is taken away. */
  def moveTab(tab: RulerTab, to: Length): Either[EditorError, Unit] =
    state.fold[Either[EditorError, Unit]](Right(())) { now =>
      val position = to - now.page.bodyStart
      val gone     = without(own, tab.position)
      if position == tab.position then Right(())
      else if position.toEmu <= 0 || to.toEmu >= now.page.bodyEnd.toEmu then
        change("ruler-tab")(Vector(gone))
      else
        val leader = own.stops.find(_.position == tab.position).fold(TabLeader.Blank)(_.leader)
        change("ruler-tab")(Vector(adding(gone, TabStop(position, tab.align, leader))))
    }

  /** Takes a tab stop away. */
  def removeTab(tab: RulerTab): Either[EditorError, Unit] =
    state.fold[Either[EditorError, Unit]](Right(()))(_ =>
      change("ruler-tab")(Vector(without(own, tab.position)))
    )
