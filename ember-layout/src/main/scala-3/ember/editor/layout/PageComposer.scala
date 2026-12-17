package ember.editor.layout

import ember.editor.core.*
import ember.editor.section.{FloatFrom, PageAlign, SectionStart}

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
  *   - headers and footers (WL6, D-WL164): a page's body begins below a header taller than its top
  *     margin leaves room for, and ends above such a footer, with the heights a [[StoryMeasurer]]
  *     gives;
  *   - footnotes (D-WL166): at the foot of the column that holds the lines of their references,
  *     below a gap with the separator; a line whose notes do not fit moves on with them, and only
  *     in a column that holds nothing else is a note divided, its rest continued first in the next
  *     column. Endnotes are blocks after the last block ([[LayoutInput.of]]).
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

  // ---------------------------------------------------------------------------------------------
  // Stories of pages (WL6)
  // ---------------------------------------------------------------------------------------------

  private val stories = input.stories

  private val storyMeasurer: Option[StoryMeasurer] = measurer match
    case story: StoryMeasurer => Some(story)
    case _                    => None

  private val storyHeights = mutable.HashMap.empty[(NodeId, Double), Double]

  // ---------------------------------------------------------------------------------------------
  // Floating pictures (WL9)
  // ---------------------------------------------------------------------------------------------

  private val floatMeasurer: Option[FloatMeasurer] = measurer match
    case floats: FloatMeasurer => Some(floats)
    case _                     => None

  // The geometry of the page being composed, for the bands of pictures placed on the page.
  private var pageGeometry = PageGeometry(0, 0, 0, 0, 0, 0)

  private def storyHeight(story: NodeId, width: Double): Double =
    storyMeasurer.fold(0.0)(story_ =>
      storyHeights.getOrElseUpdate((story, width), story_.storyHeight(story, width))
    )

  /** A page's geometry: its section's, with the body below a header and above a footer that the
    * margins leave too little room for (D-WL164).
    */
  private def geometryOf(section: Int, number: Int, first: Boolean, blank: Boolean): PageGeometry =
    val layout           = sections(section)
    val paper            = layout.geometry
    val (header, footer) = stories.storiesOf(section, layout.titlePage, number, first, blank)
    val above            = header.fold(0.0)(storyHeight(_, paper.bodyWidth))
    val below            = footer.fold(0.0)(storyHeight(_, paper.bodyWidth))
    val top    = if above > 0 then math.max(paper.top, paper.header + above) else paper.top
    val bottom = if below > 0 then math.max(paper.bottom, paper.footer + below) else paper.bottom
    if top == paper.top && bottom == paper.bottom then paper
    else paper.copy(top = top, bottom = bottom)

  // The footnotes still to place, carried from the page before: the first may have begun there.
  private var carry: Vector[NotePart] = Vector.empty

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
      // A footnote's block that changed is its reference's block that changed.
      val named = changed.map(id => stories.owners.getOrElse(id, id))
      if old.order eq input.order then named
      else
        val now    = newPosition.keySet
        val before = oldPosition.keySet
        named ++ (now -- before) ++ (before -- now)
    }

  private lazy val lastNew: Int = touched.flatMap(newPosition.get).maxOption.getOrElse(-1)
  private lazy val lastOld: Int = touched.flatMap(oldPosition.get).maxOption.getOrElse(-1)

  private lazy val oldStarts: Map[PageStart, Int] =
    base.fold(Map.empty[PageStart, Int])(_.starts.zipWithIndex.toMap)

  // The first and the last old page whose body no longer stands where it stood: a header or a footer
  // of another height (WL6).
  private lazy val stale: (Int, Int) =
    base.fold((Int.MaxValue, -1)) { old =>
      var first = Int.MaxValue
      var last  = -1
      if sections.nonEmpty then
        old.pages.foreach { page =>
          if page.section < sections.length &&
            page.geometry != geometryOf(page.section, page.number, page.first, page.blank)
          then
            if first == Int.MaxValue then first = page.index
            last = page.index
        }
      (first, last)
    }

  // Whether an old page began with the rest of a footnote from the page before: no new composition
  // resumes or meets the old one there, as a page start does not say what it carried.
  private def beganWithCarry(page: Page): Boolean =
    page.fragments
      .find(fragment => !oldPosition.contains(fragment.block))
      .exists(fragment => fragment.part > 0 || !stories.firstBlocks(fragment.block))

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
    // keep with next and widow control reach back one page. A new block was on no old page: the
    // block after it was, where nothing stands before it (a table of contents put first, WL6).
    val near = touched.flatMap { id =>
      val at = newPosition.get(id)
      Vector(
        Some(id),
        at.filter(_ > 0).map(p => input.order(p - 1)),
        at.filter(p => !oldPosition.contains(id) && p + 1 < input.order.length)
          .map(p => input.order(p + 1))
      ).flatten
    }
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
    val near0 = if first < 0 then old.pages.length - 1 else math.max(0, first - 1)
    val from  = math.min(near0, stale._1)
    // Not from the first page: it begins where the body begins, and a block put before the first one
    // would be left out by a start that names the first block (WL6).
    val resumed =
      (from to 1 by -1).iterator
        .filterNot(index => index < old.pages.length && beganWithCarry(old.pages(index)))
        .flatMap(index => resume(old.starts(index)).map((index, _)))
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
        case Some(index)
            if index >= restartAt && carry.isEmpty && stale._2 < index &&
              !beganWithCarry(old.pages(index)) =>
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
            geometryOf(cursor.section, number, first = false, blank = true),
            Vector.empty,
            blank = true
          )
        return (blank, Some(State(cursor, number + 1, natural = false, begun = true)))

    val first    = !at.begun || (cursor.block == 0 && cursor.line == 0 && cursor.part == 0)
    val pageOf   = cursor.section
    val geometry = geometryOf(cursor.section, number, first, blank = false)
    pageGeometry = geometry
    val regions     = Vector.newBuilder[Region]
    var top         = 0.0
    var empty       = true
    var restart     = Option.empty[Int]
    var next        = Option.empty[State]
    var ending      = false
    var endsSection = false

    // A region's columns with their notes: at the foot of the page's body, or right below the
    // region's text where a continuous section follows it on the page.
    def withNotes(fill: Fill, below: Option[Double]): (Vector[Column], Double) =
      val text   = fill.notes.map(_.bodyUsed).maxOption.getOrElse(0.0)
      val area   = fill.notes.map(_.height).maxOption.getOrElse(0.0)
      val placed = fill.filled.columns.zip(fill.notes).map { (column, notes) =>
        if notes.fragments.isEmpty then column
        else
          val areaTop = below.fold(geometry.bodyHeight - notes.height)(_ + text)
          column.copy(fragments =
            column.fragments ++ notes.fragments.map(part => part.copy(top = areaTop + part.top))
          )
      }
      (placed, if area > 0 then text + area else fill.filled.used)

    while !ending do
      val current = sections(cursor.section)
      val room    = geometry.bodyHeight - top
      val fill    = fillRegion(current, cursor, natural, top, room, empty, strict = false, carry)
      val filled  = fill.filled
      carry = fill.carry
      empty = empty && filled.columns.forall(_.fragments.isEmpty)
      filled.end match
        case RegionEnd.Page(naturally) =>
          regions += Region(cursor.section, top, room, withNotes(fill, None)._1)
          next = Some(State(filled.cursor, restart.getOrElse(number + 1), naturally, begun = true))
          ending = true
        case RegionEnd.Section =>
          val following = sections.lift(cursor.section + 1)
          following match
            case None =>
              regions += Region(cursor.section, top, filled.used, withNotes(fill, None)._1)
              next =
                // The rest of a footnote goes on after the last block, on pages of its own.
                Option.when(carry.nonEmpty)(
                  State(filled.cursor, restart.getOrElse(number + 1), natural = false, begun = true)
                )
              ending = true
              endsSection = true
            case Some(after)
                if (after.start == SectionStart.Continuous || after.start == SectionStart.NextColumn) &&
                  after.geometry == current.geometry =>
              val balanced =
                if current.columns.length > 1 && !filled.forcedColumn then
                  balance(current, cursor, natural, top, room, empty, fill)
                else fill
              carry = balanced.carry
              val (columns, height) = withNotes(balanced, Some(top))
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
              regions += Region(cursor.section, top, filled.used, withNotes(fill, None)._1)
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

  /** The page's vertical alignment, where one section fills it. Notes stay at the foot. */
  private def aligned(
      section: LayoutSection,
      geometry: PageGeometry,
      regions: Vector[Region],
      endsSection: Boolean
  ): Vector[Region] =
    if regions.length != 1 || section.verticalAlign == PageAlign.Top then regions
    else
      val region = regions.head
      val body   = region.fragments.filterNot(fragment => stories.isNoteBlock(fragment.block))
      val notes  = region.fragments.filter(fragment => stories.isNoteBlock(fragment.block))
      val floor  = notes.map(_.top).minOption.fold(geometry.bodyHeight)(_ - NoteArea.Gap)
      val used   = body.map(_.bottom).maxOption.getOrElse(0.0)
      val free   = floor - used
      if free <= 0 then regions
      else
        def shifted(by: (Fragment, Int) => Double): Region =
          region.copy(columns = region.columns.map { column =>
            val (text, foot) =
              column.fragments.partition(fragment => !stories.isNoteBlock(fragment.block))
            column.copy(fragments =
              text.zipWithIndex.map((fragment, index) =>
                fragment.copy(top = fragment.top + by(fragment, index))
              ) ++ foot
            )
          })
        section.verticalAlign match
          case PageAlign.Center => Vector(shifted((_, _) => free / 2))
          case PageAlign.Bottom => Vector(shifted((_, _) => free))
          case PageAlign.Justify if !endsSection && region.columns.length == 1 =>
            val count = body.length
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
      strict: Boolean,
      carried: Vector[NotePart]
  ): Fill =
    val columns      = Vector.newBuilder[Column]
    val notes        = Vector.newBuilder[ColumnNotes]
    var cursor       = start
    var natural      = naturalStart
    var empty        = pageEmpty
    var used         = 0.0
    var end          = Option.empty[RegionEnd]
    var forcedColumn = false
    var failed       = false
    var pending      = carried
    var index        = 0
    while index < section.columns.length do
      val box = section.columns(index)
      if end.isDefined then
        columns += Column(box, Vector.empty)
        notes += ColumnNotes(Vector.empty, 0, 0)
      else
        val (column, foot) =
          fillColumn(section, cursor, natural, top, height, box.width, empty, strict, pending)
        columns += Column(box, column.fragments)
        notes += foot
        pending = foot.carry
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
    Fill(
      Filled(
        columns.result(),
        cursor,
        end.getOrElse(RegionEnd.Page(naturally = true)),
        used,
        forcedColumn,
        failed
      ),
      notes.result(),
      pending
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
      fill: Fill
  ): Fill =
    val filled                                = fill.filled
    def attempt(height: Double): Option[Fill] =
      val trial =
        fillRegion(section, start, natural, top, height, pageEmpty, strict = true, Vector.empty)
      Option.when(!trial.filled.failed && trial.filled.end == RegionEnd.Section)(trial)
    // Notes carried into the stretch, or divided in it, are not balanced.
    if fill.carry.nonEmpty || fill.notes.exists(_.carried) then fill
    else
      var low  = 0.0
      var high = math.min(room, filled.used + fill.notes.map(_.height).maxOption.getOrElse(0.0))
      var best = attempt(high)
      if best.isEmpty then fill
      else
        while high - low > Px.Slack do
          val middle = (low + high) / 2
          attempt(middle) match
            case Some(trial) =>
              best = Some(trial)
              high = middle
            case None => low = middle
        best.getOrElse(fill)

  private def fillColumn(
      section: LayoutSection,
      start: Cursor,
      naturalStart: Boolean,
      top: Double,
      height: Double,
      width: Double,
      pageEmpty: Boolean,
      strict: Boolean,
      carried: Vector[NotePart]
  ): (Filled1, ColumnNotes) =
    val blocks    = section.blocks
    val fragments = Vector.newBuilder[Fragment]
    var cursor    = start
    var used      = 0.0
    var empty     = pageEmpty
    var end       = Option.empty[ColumnEnd]
    var failed    = false

    // The note area at the foot (D-WL166): parts of footnotes with tops from the area's top.
    val notes    = Vector.newBuilder[Fragment]
    var noteUsed = 0.0
    var pending  = Vector.empty[NotePart]
    // The space after the last block, which may hang over the notes as it may over the page's foot.
    var hang         = 0.0
    def area: Double = if noteUsed > 0 then NoteArea.Gap + noteUsed else 0.0

    def noteHeight(block: LayoutBlock): Double = extent(block, width).height

    // What notes cost in the column, the gap included where they are the first.
    def costOf(blocks: Iterable[LayoutBlock]): Double =
      val cost = blocks.iterator.map(noteHeight).sum
      if cost > 0 && noteUsed == 0 then cost + NoteArea.Gap else cost

    /** Places note parts in the room the body leaves; the parts that do not fit are returned. In a
      * column that holds no note yet, the first part takes a line at least, so that a note longer
      * than a column goes on.
      */
    def placeNotes(parts: Vector[NotePart], progress: Boolean): Vector[NotePart] =
      var queue   = parts
      var stopped = false
      while queue.nonEmpty && !stopped do
        val note   = queue.head
        val gap    = if noteUsed == 0 then NoteArea.Gap else 0.0
        val free   = height - (used - hang) - noteUsed - gap
        val whole  = noteHeight(note.block)
        val starts = note.line == 0 && note.part == 0
        if starts && whole <= free + Px.Slack then
          notes += Fragment(note.block.id, 0, 0, None, NoteArea.Gap + noteUsed, whole)
          noteUsed += whole
          queue = queue.tail
        else
          val points = linesOf(note.block, width)
          val force  = progress && noteUsed == 0
          if points.isEmpty then
            if force then
              notes += Fragment(
                note.block.id,
                note.part,
                0,
                None,
                NoteArea.Gap,
                math.min(whole, free)
              )
              noteUsed += math.min(whole, free)
              queue = queue.tail
            stopped = true
          else
            val from   = note.line
            val origin = if from == 0 then 0.0 else points(from).top
            var count  = 0
            while from + count < points.length &&
              points(from + count).bottom - origin <= free + Px.Slack
            do count += 1
            if count == 0 && force then count = 1
            if count == 0 then stopped = true
            else if from + count >= points.length then
              val rest = whole - origin
              notes += Fragment(
                note.block.id,
                note.part,
                from,
                None,
                NoteArea.Gap + noteUsed,
                rest,
                origin
              )
              noteUsed += rest
              queue = queue.tail
            else
              val part = points(from + count - 1).bottom - origin
              notes += Fragment(
                note.block.id,
                note.part,
                from,
                Some(from + count),
                NoteArea.Gap + noteUsed,
                part,
                origin
              )
              noteUsed += part
              queue = NotePart(note.block, from + count, note.part + 1) +: queue.tail
              stopped = true
      queue

    // The rest of a note from the column before comes first.
    val carriedIn = carried.nonEmpty
    if carriedIn then
      pending = placeNotes(carried, progress = true)
      if strict && pending.nonEmpty then failed = true

    // The footnotes of a block: on the lines of their references, the last line where the measurer
    // cannot tell.
    def notesOf(block: LayoutBlock): Vector[LayoutNote] =
      stories.footnotes.getOrElse(block.id, Vector.empty)

    def noteLines(
        block: LayoutBlock,
        notes: Vector[LayoutNote],
        lines: Int
    ): Vector[(LayoutNote, Int)] =
      notes.map(note =>
        note -> storyMeasurer
          .flatMap(_.noteLine(block.id, note.note, width))
          .getOrElse(lines - 1)
          .max(0)
          .min(math.max(0, lines - 1))
      )

    // Places the notes of the given lines after their text; what does not fit is carried on.
    def placeNotesOf(found: Vector[LayoutNote]): Unit =
      if found.nonEmpty then
        val parts = found.flatMap(_.blocks.map(NotePart(_, 0, 0)))
        if pending.nonEmpty then pending = pending ++ parts
        else
          pending = placeNotes(parts, progress = true)
          if strict && pending.nonEmpty then failed = true

    def place(fragment: Fragment, after: Double = 0): Unit =
      fragments += fragment
      used += fragment.height
      hang = if fragment.height >= after then after else 0.0
      empty = false

    def nextBlock(): Unit = cursor = Cursor(cursor.section, cursor.block + 1, 0, 0)

    def stop(reason: ColumnEnd): Unit = end = Some(reason)

    // The stretches floating pictures keep free of text, from the column's top (WL9): a block's own
    // are known when it begins, measured from where its first part would stand, and the text after
    // that, its own lines included, goes below them. `Floats.boxes` places the pictures the same
    // way.
    val bands   = mutable.ArrayBuffer.empty[(Double, Double)]
    val claimed = mutable.HashSet.empty[NodeId]
    // Where the column stood before the block it claimed for, which may still move on.
    var beforeClaim                     = Option.empty[(NodeId, Double, Double, Int)]
    def claim(block: LayoutBlock): Unit =
      floatMeasurer.foreach { floats =>
        val found = floats.floatBands(block.id, pageGeometry)
        if found.nonEmpty then
          beforeClaim = Some((block.id, used, hang, bands.length))
          found.foreach { band =>
            val shift = if band.from == FloatFrom.Paragraph then used else -top
            if band.bottom > band.top then bands += ((band.top + shift, band.bottom + shift))
          }
      }
    // Text that stands in a band goes below it.
    def leaveBands(): Unit =
      var moved = true
      while moved do
        moved = false
        bands.foreach { (from, to) =>
          if from <= used + Px.Slack && to > used then
            used = to
            hang = 0.0
            moved = true
        }
    // The top of the next band below the text, where it comes before the column's foot.
    def nextBand(room: Double): Option[Double] =
      bands.iterator.map(_._1).filter(_ > used + Px.Slack).minOption.filter(_ - used < room)
    // A column that is full above a band goes on below it.
    def full(band: Option[Double]): Unit = band match
      case Some(at) =>
        used = bands.collect { case (from, to) if from == at => to }.max
        hang = 0.0
      case None => stop(ColumnEnd.Full)

    while end.isEmpty do
      leaveBands()
      if cursor.block < blocks.length && cursor.line == 0 && cursor.part == 0 &&
        floatMeasurer.isDefined && !claimed(blocks(cursor.block).id)
      then
        val first = blocks(cursor.block)
        claimed += first.id
        claim(first)
        leaveBands()
      if cursor.block >= blocks.length then stop(ColumnEnd.Section)
      else if pending.nonEmpty then
        // A note goes on in the next column: so does the text after it.
        stop(ColumnEnd.Full)
      else
        val block  = blocks(cursor.block)
        val free   = height - used - area
        val band   = nextBand(free)
        val room   = band.fold(free)(_ - used)
        val extent = this.extent(block, width)
        // A column that holds a carried note is not empty: its text may move on.
        val atTop  = used == 0 && !carriedIn
        val begins = cursor.line == 0 && cursor.part == 0
        val own    = notesOf(block)
        if begins && block.rules.pageBreakBefore && !empty then stop(ColumnEnd.ForcedPage)
        else
          // The space before is left out at the top of a column a natural break began.
          val offset = if begins && used == 0 && naturalStart then extent.spaceBefore else 0.0
          val whole  = extent.height - offset
          val cost   = if begins then costOf(own.flatMap(_.blocks)) else 0.0
          val fits = begins && !block.forced && whole - extent.spaceAfter + cost <= room + Px.Slack
          if fits then
            if block.rules.keepWithNext && !atTop &&
              !chainFits(section, cursor.block, room - whole - cost, width) &&
              chainFits(section, cursor.block, height - extent.height, width)
            then full(band)
            else
              place(
                Fragment(block.id, 0, 0, None, top + used, math.min(whole, room), offset),
                if whole <= room then extent.spaceAfter else 0.0
              )
              placeNotesOf(own)
              nextBlock()
          else if begins && block.kind == BlockKind.Text && block.rules.keepLines && !block.forced &&
            !atTop
          then full(band)
          else
            val points = linesOf(block, width)
            if points.isEmpty then
              if !atTop then full(band)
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
                placeNotesOf(own)
                nextBlock()
            else
              val onLines = noteLines(block, own, points.length)
              def between(from: Int, to: Int): Vector[LayoutNote] =
                onLines.collect { case (note, line) if line >= from && line < to => note }
              def linesCost(from: Int, to: Int): Double = costOf(
                between(from, to).flatMap(_.blocks)
              )
              val outcome =
                breakLines(
                  block,
                  extent,
                  points,
                  cursor,
                  offset,
                  room,
                  height,
                  atTop,
                  strict,
                  linesCost
                )
              outcome match
                case Lines.Move => full(band)
                case Lines.Fail =>
                  failed = true
                  stop(ColumnEnd.Full)
                case Lines.Last(fragment, forced) =>
                  place(fragment.copy(top = top + used), extent.spaceAfter)
                  placeNotesOf(between(cursor.line, points.length))
                  nextBlock()
                  forced.foreach(kind => stop(ColumnEnd.of(kind)))
                case Lines.Part(fragment, next, forced) =>
                  place(fragment.copy(top = top + used))
                  placeNotesOf(between(cursor.line, next))
                  cursor = Cursor(cursor.section, cursor.block, next, cursor.part + 1)
                  forced match
                    case Some(kind) => stop(ColumnEnd.of(kind))
                    case None       => full(band)
    // A block that claimed bands and then moved on to the next column takes them along.
    beforeClaim.foreach { (block, before, hangBefore, count) =>
      if cursor.block < blocks.length && blocks(cursor.block).id == block && cursor.line == 0 &&
        cursor.part == 0
      then
        used = before
        hang = hangBefore
        bands.dropRightInPlace(bands.length - count)
    }
    (
      Filled1(fragments.result(), cursor, end.get, used, failed),
      ColumnNotes(notes.result(), area, used, pending, carriedIn || pending.nonEmpty)
    )

  /** Where a block that does not fit whole, or that asks for a break, breaks in this column.
    * `notes(from, to)` is what the footnotes of lines `from` to `to` take in the column.
    */
  private def breakLines(
      block: LayoutBlock,
      extent: BlockExtent,
      points: IndexedSeq[BreakPoint],
      cursor: Cursor,
      offset: Double,
      room: Double,
      height: Double,
      atTop: Boolean,
      strict: Boolean,
      notes: (Int, Int) => Double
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
      while from + count < total &&
        points(from + count).bottom - origin + notes(from, from + count + 1) <= space + Px.Slack
      do count += 1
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

    if limit == left && rest - extent.spaceAfter + notes(from, total) <= space + Px.Slack then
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

  // A part of a footnote still to place: its block, the line it goes on from and the part's index.
  private final case class NotePart(block: LayoutBlock, line: Int, part: Int)

  // The note area of a column: parts with tops from the area's top, the area's height with its gap,
  // the height of the column's text, the parts that go on in the next column, and whether a note
  // was carried in or divided here.
  private final case class ColumnNotes(
      fragments: Vector[Fragment],
      height: Double,
      bodyUsed: Double,
      carry: Vector[NotePart] = Vector.empty,
      carried: Boolean = false
  )

  // A region's columns with their note areas and the parts of footnotes that go on after it.
  private final case class Fill(filled: Filled, notes: Vector[ColumnNotes], carry: Vector[NotePart])

  private[layout] enum Lines:
    case Move
    case Fail
    case Last(fragment: Fragment, forced: Option[ForcedBreak])
    case Part(fragment: Fragment, next: Int, forced: Option[ForcedBreak])
