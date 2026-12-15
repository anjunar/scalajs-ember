package ember.editor.format

import ember.editor.core.*

import scala.collection.mutable

/** Style resolution (docs/WORD-LEVEL-PLAN.md, 5.3.5): a pure function from a style sheet, the
  * numbering levels and a paragraph or run to what is to be shown. Shared by both platforms and by
  * the headless exports.
  *
  * ==The hierarchy==
  *
  * ECMA-376 part 1, 17.7.2, in its order, with the numbering at two places (F-WL5-5):
  *
  * {{{
  * blocks   document defaults -> table style, region by region -> numbering level (when a style
  *          brings the numbering) -> paragraph styles, root first -> numbering level (when the
  *          paragraph itself names the numbering) -> the paragraph's own formatting
  * runs     document defaults -> table style -> paragraph styles -> character styles -> the run's
  *          own marks
  * }}}
  *
  * A level overrides the one before, property by property and mark by mark. A property may say how
  * it lies over an earlier level instead ([[FormatProperty.over]]): tab stops add up. Toggle marks
  * ([[MarkResolution.Toggle]]) are not overridden but combined: what the run itself says stands;
  * otherwise "on" in the document defaults stands; otherwise the mark is on if an odd number of the
  * three levels table, paragraph and character say so, where a level says what the nearest style of
  * its chain says. A bold character style in a bold paragraph style is therefore not bold.
  *
  * ==What it does not decide==
  *
  * The nine points of [[Question]]. It follows the [[Readings]] it is given, by default
  * [[Readings.recommended]] (D-WL28).
  *
  * ==Memoized==
  *
  * Its inputs are values and its results depend on nothing else, so it keeps what it resolved in a
  * bounded cache: most paragraphs of a document share their style and their direct formatting, and
  * resolve once. A resolver holds one style sheet; a changed sheet takes a new resolver
  * ([[FormatContext]] keeps it while the sheet is unchanged).
  *
  * @param markTypes
  *   the mark descriptors: which marks toggle
  */
final class FormatResolver(
    val sheet: StyleSheet,
    numbering: NumberingSource = NumberingSource.none,
    markTypes: MarkTypes = FormatMarks.types,
    val readings: Readings = Readings.recommended
):

  private val toggles: Vector[MarkId] =
    markTypes.types.filter(_.resolution == MarkResolution.Toggle).map(_.markId).sortBy(_.value)

  private final class Notes:
    private var seen  = Set.empty[FormatDiagnostic]
    private val found = Vector.newBuilder[FormatDiagnostic]

    def add(diagnostic: FormatDiagnostic): Unit =
      if !seen(diagnostic) then
        seen += diagnostic
        found += diagnostic

    def result: Vector[FormatDiagnostic] = found.result()

  // ---------------------------------------------------------------------------------------
  // The cache
  // ---------------------------------------------------------------------------------------

  private val capacity   = 1024
  private val paragraphs = mutable.HashMap.empty[ParagraphInput, ResolvedBlockFormat]
  private val runs       = mutable.HashMap.empty[(ParagraphInput, RunInput), ResolvedRunFormat]

  private def cached[K, V](cache: mutable.HashMap[K, V], key: K)(compute: => V): V =
    cache.synchronized(cache.get(key)) match
      case Some(value) => value
      case None        =>
        val value = compute
        cache.synchronized {
          if cache.size >= capacity then cache.clear()
          cache.update(key, value)
        }
        value

  // ---------------------------------------------------------------------------------------
  // Styles
  // ---------------------------------------------------------------------------------------

  /** The style an object uses: the one it names, or the default of the kind when it names none
    * (17.7.4, `style`). A name without a style of that kind behind it is the question
    * [[Question.MissingStyle]].
    */
  private def named(kind: StyleKind, reference: Option[StyleId], notes: Notes): Option[StyleNode] =
    reference match
      case None     => sheet.default(kind)
      case Some(id) =>
        sheet.style(id).filter(_.kind == kind) match
          case found @ Some(_) => found
          case None            =>
            notes.add(FormatDiagnostic.MissingStyle(kind, id))
            if readings(Question.MissingStyle) then sheet.default(kind) else None

  /** A style and what it is based on, the root first. A parent that does not exist or is of another
    * kind is ignored and the style is a root (17.7.4.3). The standard says nothing of a cycle; in
    * Ember it is a violation, and here the chain ends where it would close.
    */
  private def chain(style: StyleNode, notes: Notes): Vector[StyleNode] =
    var chain   = List(style)
    var seen    = Set(style.styleId)
    var current = style
    var open    = style.kind != StyleKind.Numbering
    while open do
      current.basedOn match
        case None           => open = false
        case Some(parentId) =>
          sheet.style(parentId).filter(_.kind == style.kind) match
            case None =>
              notes.add(FormatDiagnostic.BasedOnIgnored(current.styleId, parentId))
              open = false
            case Some(parent) if seen(parent.styleId) =>
              notes.add(FormatDiagnostic.BasedOnCycle(current.styleId))
              open = false
            case Some(parent) =>
              chain = parent :: chain
              seen += parent.styleId
              current = parent
    chain.toVector

  /** The chain of a style, the root first: what a style dialog shows as "based on". */
  def chainOf(style: StyleId): Vector[StyleNode] =
    sheet.style(style).fold(Vector.empty)(chain(_, Notes()))

  /** What the table style gives the cell of a place, as levels in the order they are applied. */
  private def tableLevels(place: TablePlace, notes: Notes): Vector[StyleFormat] =
    named(StyleKind.Table, place.style, notes) match
      case None        => Vector.empty
      case Some(style) =>
        val styles = chain(style, notes)
        val look   = place.look.getOrElse(
          if readings(Question.LookDefault) then TableLook.word else TableLook.standard
        )
        val rowBand    = styles.reverseIterator.flatMap(_.rowBand).nextOption().getOrElse(1)
        val columnBand = styles.reverseIterator.flatMap(_.columnBand).nextOption().getOrElse(1)
        val regions    = TableRegions.of(place, look, rowBand, columnBand, readings)
        if readings(Question.TableInheritance) then
          styles.flatMap(style => regions.map(style.formatOf))
        else
          regions.map(region =>
            styles.foldLeft(StyleFormat.empty)((format, style) =>
              format.overlaid(style.formatOf(region))
            )
          )

  // ---------------------------------------------------------------------------------------
  // Paragraphs
  // ---------------------------------------------------------------------------------------

  private final case class Levels(
      table: Vector[StyleFormat],
      styles: Vector[StyleNode],
      numbering: Option[Numbering],
      levelOfStyle: Option[(StyleId, NumberingLevelFormat)],
      levelOfParagraph: Option[NumberingLevelFormat]
  )

  private def levels(input: ParagraphInput, notes: Notes): Levels =
    val styles = named(StyleKind.Paragraph, input.format.get(ParagraphStyle).map(_.style), notes)
      .map(chain(_, notes))
      .getOrElse(Vector.empty)
    // A list numbers its items: their blocks carry no numbering of their own (5.4), and the list's
    // stands where theirs would, as direct formatting.
    val direct = input.list
      .map(place => Numbering.Numbered(place.definition, place.level))
      .orElse(input.format.get(Numbering))
    // The numbering a style brings is that of the nearest style of the chain that says anything.
    val ofStyle = styles.reverseIterator
      .flatMap(style => style.format.block.get(Numbering).map(style.styleId -> _))
      .nextOption()

    def levelOf(choice: Numbering): Option[NumberingLevelFormat] = choice match
      case Numbering.Numbered(definition, level) =>
        val found = numbering.level(definition, level)
        if found.isEmpty then notes.add(FormatDiagnostic.MissingNumbering(definition, level))
        found
      case Numbering.Unnumbered => None

    Levels(
      table = input.place.map(tableLevels(_, notes)).getOrElse(Vector.empty),
      styles = styles,
      // One numbering stands: the paragraph's own before its style's. Only its level formats.
      numbering = direct.orElse(ofStyle.map(_._2)),
      levelOfStyle =
        if direct.isEmpty then ofStyle.flatMap((owner, choice) => levelOf(choice).map(owner -> _))
        else None,
      levelOfParagraph = direct.flatMap(levelOf)
    )

  /** `later` over `earlier` as the next level of block formatting. */
  private def overlay(earlier: FormatSet, later: FormatSet): FormatSet =
    val laid = earlier.overlaid(later)
    if readings(Question.FirstLine) then laid
    else
      // Read literally `ind` has two attributes that are inherited one by one. A hanging indent of
      // an earlier level is then still there beside the first-line indent of a later one, and of
      // the two `hanging` stands.
      (earlier.get(FirstLineIndent), later.get(FirstLineIndent)) match
        case (Some(before), Some(after)) if before.length.isNegative && !after.length.isNegative =>
          laid + before
        case _ => laid

  /** The block formatting of a paragraph. */
  def paragraph(input: ParagraphInput): ResolvedBlockFormat =
    cached(paragraphs, input)(resolveParagraph(input))

  private def resolveParagraph(input: ParagraphInput): ResolvedBlockFormat =
    val notes  = Notes()
    val all    = levels(input, notes)
    var format = FormatSet.empty

    def lay(level: FormatSet): Unit = format = overlay(format, level)

    lay(sheet.defaults.block)
    all.table.foreach(level => lay(level.block))
    val beforeChain = !readings(Question.StyleNumbering)
    if beforeChain then all.levelOfStyle.foreach((_, level) => lay(level.block))
    all.styles.foreach { style =>
      if !beforeChain then
        all.levelOfStyle.filter(_._1 == style.styleId).foreach((_, level) => lay(level.block))
      lay(style.format.block)
    }
    // 17.7.2: numbering that is direct formatting comes with the direct formatting, its level's
    // properties first and the paragraph's own over them.
    all.levelOfParagraph.foreach(level => lay(level.block))
    // A later block of a list item stands where the item's text begins, with no label to hang.
    if input.list.exists(!_.labelled) && format.contains(FirstLineIndent.propertyId) then
      format = format + FirstLineIndent(Length.zero)
    lay(input.format)

    val custom = format.get(TabStops).fold(Vector.empty[TabStop])(_.stops)
    // 17.3.1, `tabs`: a hanging indent is a tab stop where the other lines begin.
    val hanging =
      for
        first <- format.get(FirstLineIndent) if first.length.isNegative
        at = format.get(IndentStart).fold(Length.zero)(_.length)
        if !custom.exists(_.position == at)
      yield TabStop(at)

    ResolvedBlockFormat(
      format = format - ParagraphStyle.propertyId - Numbering.propertyId - TabStops.propertyId -
        NumberingRestart.propertyId,
      style = all.styles.lastOption.map(_.styleId),
      numbering =
        if input.list.exists(!_.labelled) then None
        else all.numbering.collect { case numbered: Numbering.Numbered => numbered },
      tabStops = (custom ++ hanging).sortBy(_.position),
      labelMarks =
        if input.list.exists(!_.labelled) then MarkSet.empty
        else
          all.levelOfParagraph.orElse(all.levelOfStyle.map(_._2)).fold(MarkSet.empty)(_.labelMarks)
      ,
      diagnostics = notes.result
    )

  // ---------------------------------------------------------------------------------------
  // Runs
  // ---------------------------------------------------------------------------------------

  /** The marks of a run in a paragraph. */
  def run(paragraph: ParagraphInput, run: RunInput): ResolvedRunFormat =
    cached(runs, (paragraph, run))(resolveRun(paragraph, run))

  private def resolveRun(paragraph: ParagraphInput, run: RunInput): ResolvedRunFormat =
    val notes     = Notes()
    val all       = levels(paragraph, notes)
    val character = named(
      StyleKind.Character,
      run.marks.get(CharacterStyle.markId).collect { case CharacterStyle(style) => style },
      notes
    ).map(chain(_, notes)).getOrElse(Vector.empty)

    val defaults    = sheet.defaults.marks
    val ofTable     = all.table.map(_.marks)
    val ofParagraph = all.styles.map(_.format.marks)
    val ofCharacter = character.map(_.format.marks)
    val everything  = (defaults +: ofTable) ++ ofParagraph ++ ofCharacter :+ run.marks
    val overridden  = everything.foldLeft(MarkSet.empty)(MarkLayers.overlay)

    // What a level says about a toggle mark: what the last of its sets says that says anything.
    // For a chain of styles that is the nearest style, for a table style the last region.
    def said(level: Vector[MarkSet], mark: MarkId): Option[Boolean] =
      level.reverseIterator.flatMap(MarkOff.stated(_, mark)).nextOption()

    val marks = toggles.foldLeft(overridden) { (marks, mark) =>
      val on = MarkOff.stated(run.marks, mark).getOrElse {
        if MarkOff.stated(defaults, mark).contains(true) then true
        else
          val inTable     = said(ofTable, mark)
          val inParagraph = said(ofParagraph, mark)
          val inCharacter = said(ofCharacter, mark).getOrElse(false)
          if readings(Question.Toggle) then
            inParagraph.orElse(inTable).getOrElse(false) ^ inCharacter
          else inTable.getOrElse(false) ^ inParagraph.getOrElse(false) ^ inCharacter
      }
      val without = marks - mark - MarkOff.idOf(mark)
      if on then everything.iterator.flatMap(_.get(mark)).nextOption().fold(without)(without + _)
      else without
    }
    ResolvedRunFormat(MarkLayers.effective(marks), notes.result)

  /** Whether the levels below a run's own marks give it a presence mark: what a toggle command has
    * to know (5.3.1).
    */
  def inherited(paragraph: ParagraphInput, run: RunInput, mark: MarkId): Boolean =
    this.run(paragraph, RunInput(run.marks - mark - MarkOff.idOf(mark))).marks.contains(mark)

  // ---------------------------------------------------------------------------------------
  // Cells
  // ---------------------------------------------------------------------------------------

  /** The formatting of the cell at a place, with its own laid over the table style's. Borders are
    * laid over side by side: a level that states one side keeps the others.
    */
  def cell(place: TablePlace, direct: FormatSet = FormatSet.empty): ResolvedCellFormat =
    val notes  = Notes()
    val format = tableLevels(place, notes).foldLeft(FormatSet.empty)((format, level) =>
      TableLevels.overlaid(format, level.cell)
    )
    ResolvedCellFormat(TableLevels.overlaid(format, direct), notes.result)

  /** The formatting of a table: what its style and the styles it is based on give the whole table,
    * with its own laid over it (5.5). Without a style the default table style.
    */
  def table(style: Option[StyleId], direct: FormatSet = FormatSet.empty): ResolvedTableFormat =
    val notes  = Notes()
    val levels = named(StyleKind.Table, style, notes).map(chain(_, notes)).getOrElse(Vector.empty)
    val format = levels.foldLeft(FormatSet.empty)((format, style) =>
      TableLevels.overlaid(format, style.format.table)
    )
    ResolvedTableFormat(TableLevels.overlaid(format, direct), notes.result)

  /** The formatting of a row: what the regions of its style give the rows at a place (a first row
    * or a band), with its own laid over it.
    */
  def row(place: TablePlace, direct: FormatSet = FormatSet.empty): FormatSet =
    val notes = Notes()
    tableLevels(place, notes)
      .foldLeft(FormatSet.empty)((format, level) => format.overlaid(level.row))
      .overlaid(direct)

/** How the levels of a table's formats are laid over each other: as [[FormatSet.overlaid]], but
  * borders side by side.
  */
private object TableLevels:

  def overlaid(earlier: FormatSet, later: FormatSet): FormatSet =
    val tables = (earlier.get(TableBorders), later.get(TableBorders)) match
      case (Some(a), Some(b)) => Some(a.overlaid(b))
      case _                  => None
    val cells = (earlier.get(CellBorders), later.get(CellBorders)) match
      case (Some(a), Some(b)) => Some(a.overlaid(b))
      case _                  => None
    val laid = earlier.overlaid(later)
    cells.fold(tables.fold(laid)(laid + _))(cell => tables.fold(laid)(laid + _) + cell)

/** The toggle of section 5.3.1 as a function of a run's own marks.
  *
  * The user asks for the opposite of what is shown. If the levels below the run already give that,
  * the run needs to say nothing and loses its mark or its "off"; otherwise it gets the one of the
  * two that says it. Without styles nothing is inherited, and an "off" never appears.
  */
object StyleAwareToggle:

  def toggled(direct: MarkSet, mark: TextMark, inherited: Boolean): MarkSet =
    val shown   = MarkOff.stated(direct, mark.markId).getOrElse(inherited)
    val wanted  = !shown
    val without = direct - mark.markId - MarkOff.idOf(mark.markId)
    if wanted == inherited then without
    else if wanted then without + mark
    else without + MarkOff.of(mark)
