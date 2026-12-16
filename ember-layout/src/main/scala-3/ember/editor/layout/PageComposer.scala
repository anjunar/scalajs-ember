package ember.editor.layout

import ember.editor.core.*
import ember.editor.section.{PageAlign, SectionStart}

import scala.collection.mutable

/** The page composer (docs/WORD-LEVEL-PLAN.md, 5.7.2): the blocks of a body with their extents in,
  * pages with the parts of blocks out.
  *
  * Pure and deterministic for given measurements, and the same on both platforms. It decides:
  *
  *   - page and column breaks between lines and rows, and those the text asks for;
  *   - keep with next (a chain of blocks moves as a whole, unless it would not fit on an empty
  *     page), keep lines together, widow and orphan control (two lines each), page break before;
  *   - tables break between rows, and their header rows repeat; a row taller than a page is clipped
  *     until rows split (WL9);
  *   - the space before a block is left out at the top of a page a natural break began, and the
  *     space after a block may hang over the bottom;
  *   - columns, filled one after the other and balanced before a continuous section break;
  *   - how a section begins: on the next page, the next odd or even page (with a blank page between
  *     where needed), on the same page below what stands there (continuous; a section with another
  *     page size or margins begins a page), or in a new column (treated as continuous);
  *   - page numbers, restarted where a section says so: on its first page, or on the page after for
  *     a section that begins in the middle of one;
  *   - the vertical alignment of a page that holds one section: centre, bottom, or justified, where
  *     the space is shared out between the parts on a page that does not end its section.
  *
  * It composes page by page. [[Composition.advance]] lets the platform slice the work, and a
  * composition that starts from an earlier layout restarts at the page before the first changed
  * block and stops as soon as a page begins as before with nothing changed behind it.
  */
object PageComposer:

  /** Every page at once. */
  def compose(input: LayoutInput, measurer: BlockMeasurer): PageLayout =
    val composition = start(input, measurer)
    composition.advance(Int.MaxValue): Unit
    composition.layout

  /** A composition to advance in slices.
    *
    * @param previous
    *   the layout of the document before the change, if there is one
    * @param changed
    *   the blocks whose extent or rules changed; blocks inserted or removed are found from the
    *   order
    */
  def start(
      input: LayoutInput,
      measurer: BlockMeasurer,
      previous: Option[PageLayout] = None,
      changed: Set[NodeId] = Set.empty
  ): Composition =
    new Composition(input, measurer, previous, changed)

/** One composition of a body, page by page. */
final class Composition private[layout] (
    input: LayoutInput,
    measurer: BlockMeasurer,
    previous: Option[PageLayout],
    changed: Set[NodeId]
):

  import Composition.*

  private val sections = input.sections

  private val extents = mutable.HashMap.empty[(NodeId, Double), BlockExtent]
  private val lines   = mutable.HashMap.empty[(NodeId, Double), IndexedSeq[BreakPoint]]

  private def extent(block: LayoutBlock, width: Double): BlockExtent =
    extents.getOrElseUpdate((block.id, width), measurer.extent(block.id, width))

  private def linesOf(block: LayoutBlock, width: Double): IndexedSeq[BreakPoint] =
    if block.kind == BlockKind.Atom then IndexedSeq.empty
    else lines.getOrElseUpdate((block.id, width), measurer.breakPoints(block.id, width))

  private val pages  = mutable.ArrayBuffer.empty[Page]
  private val starts = mutable.ArrayBuffer.empty[PageStart]

  private var state: Option[State] = Some(
    State(Cursor(0, 0, 0, 0), 1, natural = false, begun = false)
  )

  // ---------------------------------------------------------------------------------------------
  // Restart and converge
  // ---------------------------------------------------------------------------------------------

  // Kept by the input from one keystroke to the next: then the same vector, compared at once.
  private val signature = input.signature

  private val base: Option[PageLayout] =
    previous.filter(old => old.pages.nonEmpty && old.signature == signature && sections.nonEmpty)

  // An edit inside a block keeps the order, as the same vector: then nothing is counted again (WL5.6).
  private lazy val newPosition: Map[NodeId, Int] = input.positions
  private lazy val oldPosition: Map[NodeId, Int] =
    base.fold(Map.empty[NodeId, Int])(old =>
      if old.order eq input.order then input.positions else old.order.zipWithIndex.toMap
    )

  /** Every block whose place or extent may differ: the named ones and those only one order has. */
  private lazy val touched: Set[NodeId] =
    base.fold(Set.empty[NodeId]) { old =>
      if old.order eq input.order then changed
      else
        val now    = newPosition.keySet
        val before = oldPosition.keySet
        changed ++ (now -- before) ++ (before -- now)
    }

  private lazy val lastNew: Int = touched.flatMap(newPosition.get).maxOption.getOrElse(-1)
  private lazy val lastOld: Int = touched.flatMap(oldPosition.get).maxOption.getOrElse(-1)

  private lazy val oldStarts: Map[PageStart, Int] =
    base.fold(Map.empty[PageStart, Int])(_.starts.zipWithIndex.toMap)

  // The old page that begins where a new one does: an edit keeps the pages after it where they were
  // or moves them by a page, so the pages near the new one's index are asked before every page is
  // counted (WL5.6).
  private def startIndex(old: PageLayout, start: PageStart): Option[Int] =
    val at = pages.length
    Iterator(at, at - 1, at + 1, at - 2, at + 2)
      .find(index => old.starts.lift(index).contains(start))
      .orElse(oldStarts.get(start))

  private var restartAt = 0

  base.foreach { old =>
    // The first old page that holds a touched block or the block before one, one page earlier:
    // keep with next and widow control reach back one page.
    val near = touched.flatMap(id =>
      Vector(Some(id), newPosition.get(id).filter(_ > 0).map(p => input.order(p - 1))).flatten
    )
    // Found by halving the old pages where every near block stood on them; else page by page (WL5.6).
    val parts = near.toVector.map(id => old.partsOf(id, oldPosition))
    val first =
      if near.isEmpty then -1
      else if parts.forall(_.nonEmpty) then parts.map(_.head._1).min
      else
        old.pages.indexWhere(page =>
          page.fragments.exists(fragment => near(fragment.block)) ||
            old.starts(page.index).block.exists(near)
        )
    val from    = if first < 0 then old.pages.length - 1 else math.max(0, first - 1)
    val resumed =
      (from to 0 by -1).iterator.flatMap(index => resume(old.starts(index)).map((index, _)))
    resumed.nextOption() match
      case Some((index, resumedState)) =>
        pages ++= old.pages.take(index)
        starts ++= old.starts.take(index)
        state = Some(resumedState)
        restartAt = index
      case None => ()
  }

  /** The state an old page began with, in this input's indices. */
  private def resume(start: PageStart): Option[State] =
    sections.lift(start.section).flatMap { section =>
      val block = start.block match
        case None     => Some(section.blocks.length)
        case Some(id) => Some(section.blocks.indexWhere(_.id == id)).filter(_ >= 0)
      block.map(index =>
        State(
          Cursor(start.section, index, start.line, start.part),
          start.number,
          start.natural,
          start.begun
        )
      )
    }

  private def pageStart(at: State): PageStart =
    PageStart(
      at.cursor.section,
      sections(at.cursor.section).blocks.lift(at.cursor.block).map(_.id),
      at.cursor.line,
      at.cursor.part,
      at.number,
      at.natural,
      at.begun
    )

  /** Whether the old layout goes on from here as it was. */
  private def converge(next: State): Boolean =
    base.exists { old =>
      val start = pageStart(next)
      startIndex(old, start) match
        case Some(index) if index >= restartAt =>
          val newPlace = start.block.flatMap(newPosition.get).getOrElse(input.order.length)
          val oldPlace = start.block.flatMap(oldPosition.get).getOrElse(old.order.length)
          if newPlace > lastNew && oldPlace > lastOld then
            // A page that keeps its index is the same page, so that a view sees it unchanged (WL5.6).
            old.pages
              .drop(index)
              .foreach(page =>
                pages += (if page.index == pages.length then page
                          else page.copy(index = pages.length))
              )
            starts ++= old.starts.drop(index)
            true
          else false
        case _ => false
    }

  // ---------------------------------------------------------------------------------------------
  // Advancing
  // ---------------------------------------------------------------------------------------------

  /** Whether every page is composed. */
  def done: Boolean = state.isEmpty

  /** Composes at most `limit` more pages; `true` when the composition is done. */
  def advance(limit: Int): Boolean =
    var left = limit
    while left > 0 && state.isDefined do
      val at              = state.get
      val (page, nextOne) = composePage(at)
      starts += pageStart(at)
      pages += page.copy(index = pages.length)
      state = nextOne.filterNot(converge)
      left -= 1
    done

  /** The pages composed so far. */
  def layout: PageLayout =
    PageLayout(pages.toVector, starts.toVector, input.order, signature)

  // ---------------------------------------------------------------------------------------------
  // A page
  // ---------------------------------------------------------------------------------------------

  private def composePage(at: State): (Page, Option[State]) =
    if sections.isEmpty then
      (
        Page(
          0,
          at.number,
          ember.editor.format.NumberFormat.Decimal,
          0,
          PageGeometry(0, 0, 0, 0, 0, 0),
          Vector.empty
        ),
        None
      )
    else composeSections(at)

  private def composeSections(at: State): (Page, Option[State]) =
    var cursor  = at.cursor
    var number  = at.number
    var natural = at.natural
    val section = sections(cursor.section)

    if !at.begun then
      number = section.numbering.start.getOrElse(number)
      val wrongParity = cursor.section > 0 && (section.start match
        case SectionStart.OddPage  => number % 2 == 0
        case SectionStart.EvenPage => number % 2 != 0
        case _                     => false)
      if wrongParity then
        val blank =
          Page(
            0,
            number,
            section.numbering.format,
            cursor.section,
            section.geometry,
            Vector.empty,
            blank = true
          )
        return (blank, Some(State(cursor, number + 1, natural = false, begun = true)))

    val first       = !at.begun || (cursor.block == 0 && cursor.line == 0 && cursor.part == 0)
    val pageOf      = cursor.section
    val geometry    = section.geometry
    val regions     = Vector.newBuilder[Region]
    var top         = 0.0
    var empty       = true
    var restart     = Option.empty[Int]
    var next        = Option.empty[State]
    var ending      = false
    var endsSection = false

    while !ending do
      val current = sections(cursor.section)
      val room    = geometry.bodyHeight - top
      val filled  = fillRegion(current, cursor, natural, top, room, empty, strict = false)
      empty = empty && filled.columns.forall(_.fragments.isEmpty)
      filled.end match
        case RegionEnd.Page(naturally) =>
          regions += Region(cursor.section, top, room, filled.columns)
          next = Some(State(filled.cursor, restart.getOrElse(number + 1), naturally, begun = true))
          ending = true
        case RegionEnd.Section =>
          val following = sections.lift(cursor.section + 1)
          following match
            case None =>
              regions += Region(cursor.section, top, filled.used, filled.columns)
              next = None
              ending = true
              endsSection = true
            case Some(after)
                if (after.start == SectionStart.Continuous || after.start == SectionStart.NextColumn) &&
                  after.geometry == current.geometry =>
              val (columns, height) =
                if current.columns.length > 1 && !filled.forcedColumn then
                  balance(current, cursor, natural, top, room, empty, filled)
                else (filled.columns, filled.used)
              regions += Region(cursor.section, top, height, columns)
              top += height
              cursor = Cursor(cursor.section + 1, 0, 0, 0)
              natural = false
              after.numbering.start.foreach(start => restart = Some(start))
              if top >= geometry.bodyHeight - Px.Slack then
                next = Some(
                  State(cursor, restart.getOrElse(number + 1), natural = false, begun = true)
                )
                ending = true
            case Some(_) =>
              regions += Region(cursor.section, top, filled.used, filled.columns)
              next = Some(
                State(
                  Cursor(cursor.section + 1, 0, 0, 0),
                  number + 1,
                  natural = false,
                  begun = false
                )
              )
              ending = true
              endsSection = true

    val laid = aligned(section, geometry, regions.result(), endsSection)
    (Page(0, number, section.numbering.format, pageOf, geometry, laid, first = first), next)

  /** The page's vertical alignment, where one section fills it. */
  private def aligned(
      section: LayoutSection,
      geometry: PageGeometry,
      regions: Vector[Region],
      endsSection: Boolean
  ): Vector[Region] =
    if regions.length != 1 || section.verticalAlign == PageAlign.Top then regions
    else
      val region = regions.head
      val used   = region.fragments.map(_.bottom).maxOption.getOrElse(0.0)
      val free   = geometry.bodyHeight - used
      if free <= 0 then regions
      else
        def shifted(by: (Fragment, Int) => Double): Region =
          region.copy(columns =
            region.columns.map(column =>
              column.copy(fragments =
                column.fragments.zipWithIndex.map((fragment, index) =>
                  fragment.copy(top = fragment.top + by(fragment, index))
                )
              )
            )
          )
        section.verticalAlign match
          case PageAlign.Center => Vector(shifted((_, _) => free / 2))
          case PageAlign.Bottom => Vector(shifted((_, _) => free))
          case PageAlign.Justify if !endsSection && region.columns.length == 1 =>
            val count = region.columns.head.fragments.length
            if count < 2 then regions else Vector(shifted((_, index) => free * index / (count - 1)))
          case _ => regions

  // ---------------------------------------------------------------------------------------------
  // Regions and columns
  // ---------------------------------------------------------------------------------------------

  private def fillRegion(
      section: LayoutSection,
      start: Cursor,
      naturalStart: Boolean,
      top: Double,
      height: Double,
      pageEmpty: Boolean,
      strict: Boolean
  ): Filled =
    val columns      = Vector.newBuilder[Column]
    var cursor       = start
    var natural      = naturalStart
    var empty        = pageEmpty
    var used         = 0.0
    var end          = Option.empty[RegionEnd]
    var forcedColumn = false
    var failed       = false
    var index        = 0
    while index < section.columns.length do
      val box = section.columns(index)
      if end.isDefined then columns += Column(box, Vector.empty)
      else
        val column = fillColumn(section, cursor, natural, top, height, box.width, empty, strict)
        columns += Column(box, column.fragments)
        used = math.max(used, column.used)
        empty = empty && column.fragments.isEmpty
        cursor = column.cursor
        failed = failed || column.failed
        val last = index == section.columns.length - 1
        column.end match
          case ColumnEnd.Section    => end = Some(RegionEnd.Section)
          case ColumnEnd.ForcedPage => end = Some(RegionEnd.Page(naturally = false))
          case ColumnEnd.Full       =>
            natural = true
            if last then end = Some(RegionEnd.Page(naturally = true))
          case ColumnEnd.ForcedColumn =>
            natural = false
            forcedColumn = true
            if last then end = Some(RegionEnd.Page(naturally = false))
      index += 1
    Filled(
      columns.result(),
      cursor,
      end.getOrElse(RegionEnd.Page(naturally = true)),
      used,
      forcedColumn,
      failed
    )

  /** The columns of a section's last stretch on a page shortened until the next column would
    * overflow, so that they end level, as Word balances them before a continuous section break.
    */
  private def balance(
      section: LayoutSection,
      start: Cursor,
      natural: Boolean,
      top: Double,
      room: Double,
      pageEmpty: Boolean,
      filled: Filled
  ): (Vector[Column], Double) =
    def attempt(height: Double): Option[Filled] =
      val trial = fillRegion(section, start, natural, top, height, pageEmpty, strict = true)
      Option.when(!trial.failed && trial.end == RegionEnd.Section)(trial)
    var low  = 0.0
    var high = math.min(room, filled.used)
    var best = attempt(high)
    if best.isEmpty then (filled.columns, filled.used)
    else
      while high - low > Px.Slack do
        val middle = (low + high) / 2
        attempt(middle) match
          case Some(trial) =>
            best = Some(trial)
            high = middle
          case None => low = middle
      best.fold((filled.columns, filled.used))(found => (found.columns, found.used))

  private def fillColumn(
      section: LayoutSection,
      start: Cursor,
      naturalStart: Boolean,
      top: Double,
      height: Double,
      width: Double,
      pageEmpty: Boolean,
      strict: Boolean
  ): Filled1 =
    val blocks    = section.blocks
    val fragments = Vector.newBuilder[Fragment]
    var cursor    = start
    var used      = 0.0
    var empty     = pageEmpty
    var end       = Option.empty[ColumnEnd]
    var failed    = false

    def place(fragment: Fragment): Unit =
      fragments += fragment
      used += fragment.height
      empty = false

    def nextBlock(): Unit = cursor = Cursor(cursor.section, cursor.block + 1, 0, 0)

    def stop(reason: ColumnEnd): Unit = end = Some(reason)

    while end.isEmpty do
      if cursor.block >= blocks.length then stop(ColumnEnd.Section)
      else
        val block  = blocks(cursor.block)
        val room   = height - used
        val extent = this.extent(block, width)
        val atTop  = used == 0
        val begins = cursor.line == 0 && cursor.part == 0
        if begins && block.rules.pageBreakBefore && !empty then stop(ColumnEnd.ForcedPage)
        else
          // The space before is left out at the top of a column a natural break began.
          val offset = if begins && atTop && naturalStart then extent.spaceBefore else 0.0
          val whole  = extent.height - offset
          val fits   = begins && !block.forced && whole - extent.spaceAfter <= room + Px.Slack
          if fits then
            if block.rules.keepWithNext && !atTop &&
              !chainFits(section, cursor.block, room - whole, width) &&
              chainFits(section, cursor.block, height - extent.height, width)
            then stop(ColumnEnd.Full)
            else
              place(Fragment(block.id, 0, 0, None, top + used, math.min(whole, room), offset))
              nextBlock()
          else if begins && block.kind == BlockKind.Text && block.rules.keepLines && !block.forced &&
            !atTop
          then stop(ColumnEnd.Full)
          else
            val points = linesOf(block, width)
            if points.isEmpty then
              if !atTop then stop(ColumnEnd.Full)
              else if strict then
                failed = true
                stop(ColumnEnd.Full)
              else
                // Taller than a column and not to be split: it stands alone and is clipped.
                place(
                  Fragment(
                    block.id,
                    cursor.part,
                    0,
                    None,
                    top + used,
                    math.min(whole, room),
                    offset
                  )
                )
                nextBlock()
            else
              val outcome =
                breakLines(block, extent, points, cursor, offset, room, height, atTop, strict)
              outcome match
                case Lines.Move => stop(ColumnEnd.Full)
                case Lines.Fail =>
                  failed = true
                  stop(ColumnEnd.Full)
                case Lines.Last(fragment, forced) =>
                  place(fragment.copy(top = top + used))
                  nextBlock()
                  forced.foreach(kind => stop(ColumnEnd.of(kind)))
                case Lines.Part(fragment, next, forced) =>
                  place(fragment.copy(top = top + used))
                  cursor = Cursor(cursor.section, cursor.block, next, cursor.part + 1)
                  stop(forced.fold(ColumnEnd.Full)(ColumnEnd.of))
    Filled1(fragments.result(), cursor, end.get, used, failed)

  /** Where a block that does not fit whole, or that asks for a break, breaks in this column. */
  private def breakLines(
      block: LayoutBlock,
      extent: BlockExtent,
      points: IndexedSeq[BreakPoint],
      cursor: Cursor,
      offset: Double,
      room: Double,
      height: Double,
      atTop: Boolean,
      strict: Boolean
  ): Lines =
    val from   = cursor.line
    val total  = points.length
    val left   = total - from
    val origin = if from == 0 then offset else points(from).top
    val header = repeatedHeader(block, points, from, height)
    val space  = room - header
    val rest   = extent.height - origin
    val forced = (from until total).find(points(_).forced.isDefined)
    val limit  = forced.fold(left)(_ - from + 1)
    val keep   = if block.kind == BlockKind.Text && block.rules.widowControl then 2 else 1

    def fitting: Int =
      var count = 0
      while from + count < total && points(from + count).bottom - origin <= space + Px.Slack do
        count += 1
      count

    def part(take: Int): Fragment =
      Fragment(
        block.id,
        cursor.part,
        from,
        Some(from + take),
        0,
        points(from + take - 1).bottom - origin + header,
        origin,
        header
      )

    def last: Fragment =
      Fragment(block.id, cursor.part, from, None, 0, math.min(rest + header, room), origin, header)

    if limit == left && rest - extent.spaceAfter <= space + Px.Slack then
      Lines.Last(last, points.last.forced)
    else
      val fits = fitting
      if limit < left && fits >= limit then
        Lines.Part(part(limit), from + limit, points(from + limit - 1).forced)
      else
        var take =
          if fits >= left then left
          else
            var taken = fits
            if left - taken < keep then taken = left - keep
            if taken < keep then 0 else taken
        take = math.min(take, limit)
        if take == 0 && atTop then
          if strict then return Lines.Fail
          // A column that holds nothing yet must take something, or the document never ends.
          take = math.max(1, math.min(math.min(left - 1, fits), limit))
        if take == 0 then Lines.Move
        else if take >= left then
          if strict then Lines.Fail else Lines.Last(last, points.last.forced)
        else if strict && fits == 0 then Lines.Fail
        else Lines.Part(part(take), from + take, None)

  /** The height of a table's header rows to repeat above a later part, or 0. */
  private def repeatedHeader(
      block: LayoutBlock,
      points: IndexedSeq[BreakPoint],
      from: Int,
      height: Double
  ): Double =
    if block.kind != BlockKind.Rows || from == 0 then 0.0
    else
      val count = points.indexWhere(!_.header) match
        case -1    => points.length
        case index => index
      if count == 0 || from < count then 0.0
      else
        val repeated = points(count - 1).bottom - points(0).top
        // A header that leaves no room for a row is not repeated.
        if repeated + (points(from).bottom - points(from).top) > height + Px.Slack then 0.0
        else repeated

  /** Whether the blocks that keep with the one at `index` fit in `room` with the beginning of the
    * block they keep with.
    */
  private def chainFits(section: LayoutSection, index: Int, room: Double, width: Double): Boolean =
    var left   = room
    var at     = index + 1
    var answer = Option.empty[Boolean]
    while answer.isEmpty do
      section.blocks.lift(at) match
        case None        => answer = Some(true)
        case Some(block) =>
          val extent = this.extent(block, width)
          val whole  = extent.height - extent.spaceAfter <= left + Px.Slack && !block.forced
          if block.rules.pageBreakBefore then answer = Some(true)
          else if block.rules.keepWithNext && whole then
            left -= extent.height
            at += 1
          else if whole then answer = Some(true)
          else if block.kind == BlockKind.Atom || block.rules.keepLines then answer = Some(false)
          else
            val points = linesOf(block, width)
            val keep   = if block.kind == BlockKind.Text && block.rules.widowControl then 2 else 1
            val fits   = points.indexWhere(_.bottom > left + Px.Slack) match
              case -1    => points.length
              case count => count
            // As breakLines takes them: the lines that leave `keep` lines for the next page too. A
            // paragraph of three lines with room for two moves whole, and the heading with it
            // (F-WL5P-14).
            val take = if fits >= points.length then fits else math.min(fits, points.length - keep)
            answer = Some(points.nonEmpty && take >= math.min(keep, points.length))
    answer.get

object Composition:

  private[layout] final case class Cursor(section: Int, block: Int, line: Int, part: Int)

  private[layout] final case class State(
      cursor: Cursor,
      number: Int,
      natural: Boolean,
      begun: Boolean
  )

  private[layout] enum ColumnEnd:
    case Section, Full, ForcedColumn, ForcedPage

  private[layout] object ColumnEnd:
    def of(kind: ForcedBreak): ColumnEnd = kind match
      case ForcedBreak.Page   => ColumnEnd.ForcedPage
      case ForcedBreak.Column => ColumnEnd.ForcedColumn

  private[layout] enum RegionEnd:
    case Section
    case Page(naturally: Boolean)

  private[layout] final case class Filled1(
      fragments: Vector[Fragment],
      cursor: Cursor,
      end: ColumnEnd,
      used: Double,
      failed: Boolean
  )

  private[layout] final case class Filled(
      columns: Vector[Column],
      cursor: Cursor,
      end: RegionEnd,
      used: Double,
      forcedColumn: Boolean,
      failed: Boolean
  )

  private[layout] enum Lines:
    case Move
    case Fail
    case Last(fragment: Fragment, forced: Option[ForcedBreak])
    case Part(fragment: Fragment, next: Int, forced: Option[ForcedBreak])
