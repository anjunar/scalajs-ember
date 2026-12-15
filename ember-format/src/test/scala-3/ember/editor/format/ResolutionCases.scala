package ember.editor.format

import ember.editor.core.*
import ember.editor.richtext.StandardMarks.{Emphasis, Strike, Strong, Underline}

/** What a case expects of the resolver: one of these, compared by value. */
enum Outcome:
  /** The resolved block format of the paragraph. */
  case Block(format: FormatSet)

  /** The resolved marks of the run. */
  case Marks(marks: MarkSet)

  /** The resolved format of the cell the paragraph stands in. */
  case Cell(format: FormatSet)

  /** The tab stops of the paragraph. */
  case Tabs(stops: Vector[TabStop])

  /** The numbering that stands for the paragraph. */
  case NumberedAs(numbering: Option[Numbering.Numbered])

  /** The marks of the numbering label. */
  case Label(marks: MarkSet)

  /** The level of a definition that names a paragraph style. */
  case LinkedLevel(definition: NumberingId, style: StyleId, level: Option[Int])

enum Expect:
  /** The same under every reading of every open question. */
  case Always(outcome: Outcome)

  /** Two results, by the answer to one question, and the same under every reading of the others. */
  case Depends(question: Question, literal: Outcome, other: Outcome)

/** A numbering definition of the cases: its key and its levels from level 0. */
final case class NumberingDefinition(id: NumberingId, levels: Vector[NumberingLevelFormat])

/** The numbering definitions of a case, as the resolver reads them through [[NumberingSource]]. */
final case class Numberings(definitions: Vector[NumberingDefinition] = Vector.empty):

  /** What the resolver reads. */
  def source: NumberingSource =
    NumberingSource.of(definitions.map(definition => definition.id -> definition.levels).toMap)

  /** The level of a definition that names a paragraph style. */
  def levelLinkedTo(id: NumberingId, style: StyleId): Option[Int] =
    definitions
      .find(_.id == id)
      .flatMap(definition => NumberingSource.levelLinkedTo(definition.levels, style))

/** One resolution case of spike S-WL5, the fixtures of WL2: a style sheet, a paragraph and a run as
  * data, and what the resolver has to make of them.
  *
  * `source` names where in ECMA-376 part 1 the expectation comes from, or says that the rule is
  * Ember's own. The cases are the fixtures phase WL2 is accepted against.
  */
final case class ResolutionCase(
    id: String,
    title: String,
    source: String,
    sheet: StyleSheet = StyleSheet(),
    numberings: Numberings = Numberings(),
    paragraph: ParagraphInput = ParagraphInput(),
    run: RunInput = RunInput(),
    expect: Vector[Expect]
)

object ResolutionCases:

  import Expect.*
  import Outcome.*
  import TableRegion.*

  // ---------------------------------------------------------------------------------------
  // How the cases are written
  // ---------------------------------------------------------------------------------------

  private def tw(value: Int): Length                        = Length.twips(value)
  private def size(points: Int): FontSize                   = FontSize(Length.points(points))
  private def block(properties: FormatProperty*): FormatSet = FormatSet.of(properties*)
  private def marks(values: TextMark*): MarkSet             = MarkSet.of(values*)
  private def off(mark: TextMark): MarkOff                  = MarkOff.of(mark)
  private def sid(value: String): StyleId                   = StyleId(value)
  private def some(value: String): Option[StyleId] = Option.when(value.nonEmpty)(StyleId(value))
  private def stops(values: TabStop*): TabStops    = TabStops(values.toVector)
  private def stop(at: Int, align: TabAlign = TabAlign.Start): TabStop = TabStop(tw(at), align)

  private def paragraphStyle(
      id: String,
      basedOn: String = "",
      linked: String = "",
      default: Boolean = false,
      block: FormatSet = FormatSet.empty,
      marks: MarkSet = MarkSet.empty
  ): StyleNode =
    StyleNode.of(
      sid(id),
      StyleKind.Paragraph,
      basedOn = some(basedOn),
      linked = some(linked),
      isDefault = default,
      format = StyleFormat(block, marks)
    )

  private def characterStyle(
      id: String,
      basedOn: String = "",
      linked: String = "",
      default: Boolean = false,
      marks: MarkSet = MarkSet.empty
  ): StyleNode =
    StyleNode.of(
      sid(id),
      StyleKind.Character,
      basedOn = some(basedOn),
      linked = some(linked),
      isDefault = default,
      format = StyleFormat(marks = marks)
    )

  private def tableStyle(
      id: String,
      basedOn: String = "",
      default: Boolean = false,
      whole: StyleFormat = StyleFormat.empty,
      regions: Map[TableRegion, StyleFormat] = Map.empty,
      rowBand: Option[Int] = None
  ): StyleNode =
    StyleNode.of(
      sid(id),
      StyleKind.Table,
      basedOn = some(basedOn),
      isDefault = default,
      format = whole,
      regions = regions,
      rowBand = rowBand
    )

  private def renamed(style: StyleNode, id: String): StyleNode =
    style.copy(id = StyleNode.nodeIdOf(sid(id)), styleId = sid(id))

  private def sheet(styles: StyleNode*): StyleSheet = StyleSheet(styles = styles.toVector)
  private def sheetWith(defaults: StyleFormat)(styles: StyleNode*): StyleSheet =
    StyleSheet(defaults, styles.toVector)
  private def plain(properties: FormatProperty*): ParagraphInput = ParagraphInput(
    block(properties*)
  )
  private def styled(style: String, properties: FormatProperty*): ParagraphInput =
    ParagraphInput(block((ParagraphStyle(sid(style)) +: properties)*))
  private def run(values: TextMark*): RunInput                      = RunInput(marks(values*))
  private def runStyled(style: String, values: TextMark*): RunInput =
    RunInput(marks((CharacterStyle(sid(style)) +: values)*))
  private def shade(rgb: Int): StyleFormat = StyleFormat(cell = block(CellShading(Color.rgb(rgb))))
  private def shaded(rgb: Int): FormatSet  = block(CellShading(Color.rgb(rgb)))

  // A table of four rows and three columns. Bands are off unless a case asks for them.
  private def look(
      firstRow: Boolean = false,
      lastRow: Boolean = false,
      firstColumn: Boolean = false,
      lastColumn: Boolean = false,
      rowBands: Boolean = false,
      columnBands: Boolean = false
  ): Option[TableLook] = Some(
    TableLook(firstRow, lastRow, firstColumn, lastColumn, rowBands, columnBands)
  )

  private val bare: Option[TableLook] = look()

  private def at(
      row: Int,
      column: Int,
      look: Option[TableLook],
      style: String = "Grid",
      headers: Set[Int] = Set.empty
  )(
      paragraph: ParagraphInput
  ): ParagraphInput =
    paragraph.copy(place = Some(TablePlace(4, 3, row, column, some(style), look, headers)))

  private val Red  = TextColor(Color.rgb(0xc00000))
  private val Grey = TextColor(Color.rgb(0x808080))

  private val White      = 0xffffff
  private val HeadFill   = 0x1f3864
  private val FootFill   = 0x2f5496
  private val FirstFill  = 0x8eaadb
  private val LastFill   = 0xb4c6e7
  private val RowOdd     = 0xd9e2f3
  private val RowEven    = 0xf2f2f2
  private val ColumnOdd  = 0xfff2cc
  private val ColumnEven = 0xfbe5d6
  private val CornerNW   = 0xc00000
  private val CornerSE   = 0x7030a0

  /** A table style with every region the cases use. */
  private val grid: StyleNode = tableStyle(
    "Grid",
    whole = StyleFormat(block(Alignment(Align.Start)), marks(size(10)), shaded(White)),
    regions = Map(
      Band1Horizontal -> shade(RowOdd),
      Band2Horizontal -> shade(RowEven),
      Band1Vertical   -> shade(ColumnOdd),
      Band2Vertical   -> shade(ColumnEven),
      FirstRow    -> StyleFormat(block(Alignment(Align.Center)), marks(Strong), shaded(HeadFill)),
      LastRow     -> shade(FootFill),
      FirstColumn -> StyleFormat(marks = marks(Strong), cell = shaded(FirstFill)),
      LastColumn  -> shade(LastFill),
      NorthWest   -> shade(CornerNW),
      SouthEast   -> shade(CornerSE)
    )
  )

  private val gridWithoutCorners: StyleNode =
    renamed(grid, "Plain").copy(regions = grid.regions - NorthWest - SouthEast)

  /** A table style with rows only: bands and a first row. */
  private val rows: StyleNode = tableStyle(
    "Rows",
    whole = shade(White),
    regions = Map(
      Band1Horizontal -> shade(RowOdd),
      Band2Horizontal -> shade(RowEven),
      FirstRow        -> shade(HeadFill)
    )
  )

  /** A table style that makes its whole table bold, for the toggle cases. */
  private val boldTable: StyleNode = tableStyle("T", whole = StyleFormat(marks = marks(Strong)))

  private val listId = NumberingId("list")

  /** A numbering definition: level 0 at 720 with a hanging indent of 360, a list tab at 720 and a
    * bold label of 16 points; level 1 at 1440. The values of the standard's own example.
    */
  private val lists: Numberings = Numberings(
    Vector(
      NumberingDefinition(
        listId,
        Vector(
          NumberingLevelFormat(
            block(
              IndentStart(tw(720)),
              FirstLineIndent(tw(-360)),
              stops(stop(720, TabAlign.Number))
            ),
            marks(Strong, size(16))
          ),
          NumberingLevelFormat(block(IndentStart(tw(1440)), FirstLineIndent(tw(-360))))
        )
      )
    )
  )

  private def numbered(level: Int): Numbering.Numbered =
    Numbering.Numbered(listId, level)

  private val listNumber: StyleNode =
    paragraphStyle("ListNumber", block = block(numbered(0), IndentStart(tw(1080))))

  // ---------------------------------------------------------------------------------------
  // DEF: document defaults
  // ---------------------------------------------------------------------------------------

  val documentDefaults: Vector[ResolutionCase] = Vector(
    ResolutionCase(
      id = "DEF-1",
      title = "document defaults reach a paragraph and a run that say nothing",
      source = "17.7.5 docDefaults, with the standard's example: bold and centred",
      sheet = sheetWith(StyleFormat(block(Alignment(Align.Center)), marks(Strong, size(10))))(),
      expect = Vector(
        Always(Block(block(Alignment(Align.Center)))),
        Always(Marks(marks(Strong, size(10))))
      )
    ),
    ResolutionCase(
      id = "DEF-2",
      title = "a style sheet without defaults gives nothing: the defaults are the application's",
      source = "17.7.5 docDefaults: omitted means application-defined",
      sheet = sheet(),
      expect = Vector(Always(Block(block())), Always(Marks(marks())))
    ),
    ResolutionCase(
      id = "DEF-3",
      title = "the default paragraph style lies over the document defaults",
      source = "17.7.2 levels 1 and 4; 17.7.4 style, attribute default",
      sheet = sheetWith(StyleFormat(block(SpaceAfter(tw(200))), marks(size(10))))(
        paragraphStyle(
          "Normal",
          default = true,
          block = block(SpaceAfter(tw(160))),
          marks = marks(FontFamily(FontName("Aptos")))
        )
      ),
      expect = Vector(
        Always(Block(block(SpaceAfter(tw(160))))),
        Always(Marks(marks(size(10), FontFamily(FontName("Aptos")))))
      )
    ),
    ResolutionCase(
      id = "DEF-4",
      title = "of two styles that claim to be the default, the last is it",
      source = "17.7.4 style, attribute default",
      sheet = sheet(
        paragraphStyle("First", default = true, block = block(Alignment(Align.Start))),
        paragraphStyle("Second", default = true, block = block(Alignment(Align.End)))
      ),
      expect = Vector(Always(Block(block(Alignment(Align.End)))))
    ),
    ResolutionCase(
      id = "DEF-5",
      title = "bold in the document defaults stays bold under a paragraph style that is bold too",
      source = "17.7.3: true in the document defaults is true, whatever the styles say",
      sheet = sheetWith(StyleFormat(marks = marks(Strong)))(
        paragraphStyle("Loud", marks = marks(Strong))
      ),
      paragraph = styled("Loud"),
      expect = Vector(Always(Marks(marks(Strong))))
    ),
    ResolutionCase(
      id = "DEF-6",
      title = "only the run itself takes bold out of bold document defaults",
      source = "17.7.3: direct formatting is used as it is",
      sheet = sheetWith(StyleFormat(marks = marks(Strong)))(),
      run = run(off(Strong)),
      expect = Vector(Always(Marks(marks())))
    ),
    ResolutionCase(
      id = "DEF-7",
      title = "\"not bold\" in the document defaults adds nothing: a bold style is bold",
      source = "17.7.3: the defaults count only when they say true",
      sheet = sheetWith(StyleFormat(marks = marks(off(Strong))))(
        paragraphStyle("Loud", marks = marks(Strong))
      ),
      paragraph = styled("Loud"),
      expect = Vector(Always(Marks(marks(Strong))))
    )
  )

  // ---------------------------------------------------------------------------------------
  // PAR: paragraph styles and their chains
  // ---------------------------------------------------------------------------------------

  val paragraphStyles: Vector[ResolutionCase] = Vector(
    ResolutionCase(
      id = "PAR-1",
      title = "a chain of three styles: each overrides what it names and inherits the rest",
      source = "17.7.1 style inheritance; 17.7.4.3 basedOn",
      sheet = sheet(
        paragraphStyle(
          "A",
          block = block(Alignment(Align.Start), SpaceAfter(tw(120))),
          marks = marks(size(10))
        ),
        paragraphStyle(
          "B",
          basedOn = "A",
          block = block(IndentStart(tw(360))),
          marks = marks(size(12))
        ),
        paragraphStyle("C", basedOn = "B", block = block(Alignment(Align.Center)))
      ),
      paragraph = styled("C"),
      expect = Vector(
        Always(Block(block(Alignment(Align.Center), IndentStart(tw(360)), SpaceAfter(tw(120))))),
        Always(Marks(marks(size(12))))
      )
    ),
    ResolutionCase(
      id = "PAR-2",
      title = "a later style switches off what an earlier one switched on",
      source =
        "17.7.1: a later level overrides, also by turning a property off; 17.3.2 u is no toggle",
      sheet = sheet(
        paragraphStyle("A", block = block(KeepWithNext(true)), marks = marks(Underline)),
        paragraphStyle(
          "B",
          basedOn = "A",
          block = block(KeepWithNext(false)),
          marks = marks(off(Underline))
        )
      ),
      paragraph = styled("B"),
      expect = Vector(Always(Block(block(KeepWithNext(false)))), Always(Marks(marks())))
    ),
    ResolutionCase(
      id = "PAR-3",
      title = "bold in a style and in the style it is based on is bold, not bold twice",
      source = "17.7.3: inside one level the first value found along basedOn is the level's",
      sheet = sheet(
        paragraphStyle("A", marks = marks(Strong)),
        paragraphStyle("B", basedOn = "A", marks = marks(Strong))
      ),
      paragraph = styled("B"),
      expect = Vector(Always(Marks(marks(Strong))))
    ),
    ResolutionCase(
      id = "PAR-4",
      title = "\"not bold\" in a style hides the bold of the style it is based on",
      source = "17.7.3: the first value found is false, so the paragraph level says false",
      sheet = sheet(
        paragraphStyle("A", marks = marks(Strong)),
        paragraphStyle("B", basedOn = "A", marks = marks(off(Strong)))
      ),
      paragraph = styled("B"),
      expect = Vector(Always(Marks(marks())))
    ),
    ResolutionCase(
      id = "PAR-5",
      title = "a style based on a style that is not there is a root",
      source = "17.7.4.3 basedOn: a reference without a style is ignored",
      sheet = sheetWith(StyleFormat(block(SpaceAfter(tw(200)))))(
        paragraphStyle("B", basedOn = "Gone", block = block(IndentStart(tw(360))))
      ),
      paragraph = styled("B"),
      expect = Vector(Always(Block(block(IndentStart(tw(360)), SpaceAfter(tw(200))))))
    ),
    ResolutionCase(
      id = "PAR-6",
      title = "a paragraph style based on a character style is a root",
      source = "17.7.4.3 basedOn: the parent has to be of the same type, or the element is ignored",
      sheet = sheet(
        characterStyle("C", marks = marks(Strong)),
        paragraphStyle("P", basedOn = "C", marks = marks(size(12)))
      ),
      paragraph = styled("P"),
      expect = Vector(Always(Marks(marks(size(12)))))
    ),
    ResolutionCase(
      id = "PAR-7",
      title = "two styles based on each other resolve, and the one that is named has the last word",
      source =
        "Ember: the standard is silent on a cycle; it is a violation (5.3.4) and the chain ends where it closes",
      sheet = sheet(
        paragraphStyle("A", basedOn = "B", block = block(Alignment(Align.Center))),
        paragraphStyle(
          "B",
          basedOn = "A",
          block = block(Alignment(Align.End), IndentStart(tw(360)))
        )
      ),
      paragraph = styled("A"),
      expect = Vector(Always(Block(block(Alignment(Align.Center), IndentStart(tw(360))))))
    ),
    ResolutionCase(
      id = "PAR-8",
      title = "the paragraph's own value overrides its style, also when it is zero",
      source = "17.7.2 level 6, direct formatting",
      sheet = sheet(paragraphStyle("Indented", block = block(IndentStart(tw(720))))),
      paragraph = styled("Indented", IndentStart(Length.zero)),
      expect = Vector(Always(Block(block(IndentStart(Length.zero)))))
    ),
    ResolutionCase(
      id = "PAR-9",
      title = "a paragraph that names a style which is not there",
      source =
        "17.3.1 pStyle: no paragraph style is applied; the plan (5.3.4) resolves it like the default style",
      sheet = sheetWith(StyleFormat(block(SpaceAfter(tw(200)))))(
        paragraphStyle(
          "Normal",
          default = true,
          block = block(SpaceAfter(tw(160)), Alignment(Align.Start))
        )
      ),
      paragraph = styled("Gone"),
      expect = Vector(
        Depends(
          Question.MissingStyle,
          literal = Block(block(SpaceAfter(tw(200)))),
          other = Block(block(SpaceAfter(tw(160)), Alignment(Align.Start)))
        )
      )
    ),
    ResolutionCase(
      id = "PAR-10",
      title =
        "the parts of an indent are inherited one by one: a new left indent keeps the hanging one",
      source = "17.3.1 ind: an attribute that is omitted keeps the value of the level before",
      sheet = sheet(
        paragraphStyle("Hanging", block = block(IndentStart(tw(1440)), FirstLineIndent(tw(-720))))
      ),
      paragraph = styled("Hanging", IndentStart(tw(2880))),
      expect = Vector(Always(Block(block(IndentStart(tw(2880)), FirstLineIndent(tw(-720))))))
    ),
    ResolutionCase(
      id = "PAR-11",
      title = "a first-line indent on a paragraph whose style has a hanging indent",
      source =
        "17.3.1 ind: hanging and firstLine are two attributes, and of the two hanging stands",
      sheet = sheet(
        paragraphStyle("Hanging", block = block(IndentStart(tw(720)), FirstLineIndent(tw(-360))))
      ),
      paragraph = styled("Hanging", FirstLineIndent(tw(720))),
      expect = Vector(
        Depends(
          Question.FirstLine,
          literal = Block(block(IndentStart(tw(720)), FirstLineIndent(tw(-360)))),
          other = Block(block(IndentStart(tw(720)), FirstLineIndent(tw(720))))
        )
      )
    )
  )

  // ---------------------------------------------------------------------------------------
  // CHR: character styles
  // ---------------------------------------------------------------------------------------

  val characterStyles: Vector[ResolutionCase] = Vector(
    ResolutionCase(
      id = "CHR-1",
      title = "a chain of character styles",
      source = "17.7.1; 17.7.4.3 basedOn",
      sheet = sheet(
        characterStyle("X", marks = marks(Red, size(9))),
        characterStyle("Y", basedOn = "X", marks = marks(size(14)))
      ),
      run = runStyled("Y"),
      expect = Vector(Always(Marks(marks(Red, size(14)))))
    ),
    ResolutionCase(
      id = "CHR-2",
      title = "a character style overrides what the paragraph style gives its runs, value by value",
      source = "17.7.2 levels 4 and 5",
      sheet = sheet(
        paragraphStyle("P", marks = marks(size(12), FontFamily(FontName("Georgia")))),
        characterStyle("C", marks = marks(size(16)))
      ),
      paragraph = styled("P"),
      run = runStyled("C"),
      expect = Vector(Always(Marks(marks(size(16), FontFamily(FontName("Georgia"))))))
    ),
    ResolutionCase(
      id = "CHR-3",
      title = "the run's own value overrides its character style",
      source = "17.7.2 level 6",
      sheet = sheet(characterStyle("C", marks = marks(size(16)))),
      run = runStyled("C", size(8)),
      expect = Vector(Always(Marks(marks(size(8)))))
    ),
    ResolutionCase(
      id = "CHR-4",
      title = "the default character style reaches a run that names none",
      source = "17.7.4 style, attribute default: for every object of the type that names no style",
      sheet = sheet(characterStyle("Base", default = true, marks = marks(Grey))),
      expect = Vector(Always(Marks(marks(Grey))))
    ),
    ResolutionCase(
      id = "CHR-5",
      title = "a run that names a character style which is not there",
      source =
        "17.3.2 rStyle: no character style is applied; the plan (5.3.4) resolves it like the default style",
      sheet = sheet(characterStyle("Base", default = true, marks = marks(Grey))),
      run = runStyled("Gone"),
      expect =
        Vector(Depends(Question.MissingStyle, literal = Marks(marks()), other = Marks(marks(Grey))))
    )
  )

  // ---------------------------------------------------------------------------------------
  // TOG: toggle properties
  // ---------------------------------------------------------------------------------------

  private val loud: StyleNode    = paragraphStyle("P", marks = marks(Strong))
  private val loudRun: StyleNode = characterStyle("C", marks = marks(Strong))
  private val inBoldTable        = at(1, 1, bare, "T")

  val toggles: Vector[ResolutionCase] = Vector(
    ResolutionCase(
      id = "TOG-1",
      title = "a bold character style in a bold paragraph style is not bold",
      source = "17.7.3: exclusive or of the paragraph and the character level",
      sheet = sheet(loud, loudRun),
      paragraph = styled("P"),
      run = runStyled("C"),
      expect = Vector(Always(Marks(marks())))
    ),
    ResolutionCase(
      id = "TOG-2",
      title =
        "every toggle property is combined by itself: bold from one level, italic from another",
      source = "17.7.3",
      sheet = sheet(loud, characterStyle("C", marks = marks(Emphasis))),
      paragraph = styled("P"),
      run = runStyled("C"),
      expect = Vector(Always(Marks(marks(Strong, Emphasis))))
    ),
    ResolutionCase(
      id = "TOG-3",
      title = "bold in the table style, the paragraph style and the character style",
      source =
        "17.7.3: true at an odd number of levels is true; Microsoft's note on 17.7.8 for Word",
      sheet = sheet(boldTable, loud, loudRun),
      paragraph = inBoldTable(styled("P")),
      run = runStyled("C"),
      expect =
        Vector(Depends(Question.Toggle, literal = Marks(marks(Strong)), other = Marks(marks())))
    ),
    ResolutionCase(
      id = "TOG-4",
      title = "a bold paragraph style in a table whose style is bold",
      source =
        "17.7.3, the standard's own example: not bold; Microsoft's note on 17.7.8: Word sets bold",
      sheet = sheet(boldTable, loud),
      paragraph = inBoldTable(styled("P")),
      expect =
        Vector(Depends(Question.Toggle, literal = Marks(marks()), other = Marks(marks(Strong))))
    ),
    ResolutionCase(
      id = "TOG-5",
      title = "a paragraph style that says \"not bold\" in a table whose style is bold",
      source =
        "17.3.2.1 b: false in a style leaves the state as it is; Microsoft's note on 17.7.8: Word sets the value",
      sheet = sheet(boldTable, paragraphStyle("P", marks = marks(off(Strong)))),
      paragraph = inBoldTable(styled("P")),
      expect =
        Vector(Depends(Question.Toggle, literal = Marks(marks(Strong)), other = Marks(marks())))
    ),
    ResolutionCase(
      id = "TOG-6",
      title = "bold on the run itself is bold, whatever three bold styles make of each other",
      source = "17.7.3: direct formatting is looked at first and used as it is",
      sheet = sheet(boldTable, loud, loudRun),
      paragraph = inBoldTable(styled("P")),
      run = runStyled("C", Strong),
      expect = Vector(Always(Marks(marks(Strong))))
    ),
    ResolutionCase(
      id = "TOG-7",
      title = "\"not bold\" on the run itself is not bold, whatever the styles say",
      source = "17.3.2.1 b: false as direct formatting switches bold off",
      sheet = sheet(boldTable, loud, loudRun),
      paragraph = inBoldTable(styled("P")),
      run = runStyled("C", off(Strong)),
      expect = Vector(Always(Marks(marks())))
    ),
    ResolutionCase(
      id = "TOG-8",
      title = "a chain of two bold character styles counts once against a bold paragraph style",
      source = "17.7.3: the chain is one level; the levels are combined, not the styles",
      sheet = sheet(
        loud,
        characterStyle("X", marks = marks(Strong)),
        characterStyle("Y", basedOn = "X", marks = marks(Strong))
      ),
      paragraph = styled("P"),
      run = runStyled("Y"),
      expect = Vector(Always(Marks(marks())))
    ),
    ResolutionCase(
      id = "TOG-9",
      title =
        "a character style cannot switch off the bold of a paragraph style by saying \"not bold\"",
      source = "17.3.2.1 b: false in a style leaves the state as it is",
      sheet = sheet(loud, characterStyle("C", marks = marks(off(Strong)))),
      paragraph = styled("P"),
      run = runStyled("C"),
      expect = Vector(Always(Marks(marks(Strong))))
    ),
    ResolutionCase(
      id = "TOG-10",
      title = "capitals and small capitals are two toggle properties, and both can be on",
      source = "17.7.3: caps and smallCaps are both in the list of twelve",
      sheet = sheet(
        paragraphStyle("P", marks = marks(AllCaps)),
        characterStyle("C", marks = marks(SmallCaps))
      ),
      paragraph = styled("P"),
      run = runStyled("C"),
      expect = Vector(Always(Marks(marks(AllCaps, SmallCaps))))
    ),
    ResolutionCase(
      id = "TOG-11",
      title = "underline is no toggle property: underlined twice is underlined",
      source = "17.3.2 u: not in the list of 17.7.3; a later level overrides",
      sheet = sheet(
        paragraphStyle("P", marks = marks(Underline)),
        characterStyle("C", marks = marks(Underline))
      ),
      paragraph = styled("P"),
      run = runStyled("C"),
      expect = Vector(Always(Marks(marks(Underline))))
    ),
    ResolutionCase(
      id = "TOG-12",
      title = "hidden text that a character style hides again is shown; its strike stays",
      source = "17.7.3: vanish and strike are toggle properties",
      sheet = sheet(
        paragraphStyle("P", marks = marks(Hidden, Strike)),
        characterStyle("C", marks = marks(Hidden))
      ),
      paragraph = styled("P"),
      run = runStyled("C"),
      expect = Vector(Always(Marks(marks(Strike))))
    )
  )

  // ---------------------------------------------------------------------------------------
  // LNK: linked styles
  // ---------------------------------------------------------------------------------------

  private val heading = paragraphStyle(
    "Heading1",
    linked = "Heading1Char",
    block = block(SpaceBefore(tw(240))),
    marks = marks(size(16), Strong)
  )
  private val headingChar =
    characterStyle("Heading1Char", linked = "Heading1", marks = marks(size(16), Strong))

  val linkedStyles: Vector[ResolutionCase] = Vector(
    ResolutionCase(
      id = "LNK-1",
      title = "a linked pair used on a paragraph is its paragraph style",
      source = "17.7.4.6 link: one style for the user, two in the file",
      sheet = sheet(heading, headingChar),
      paragraph = styled("Heading1"),
      expect =
        Vector(Always(Block(block(SpaceBefore(tw(240))))), Always(Marks(marks(size(16), Strong))))
    ),
    ResolutionCase(
      id = "LNK-2",
      title = "a linked pair used on a run is its character style, and the paragraph gets nothing",
      source = "17.7.4.6 link",
      sheet = sheet(heading, headingChar),
      run = runStyled("Heading1Char"),
      expect = Vector(Always(Block(block())), Always(Marks(marks(size(16), Strong))))
    ),
    ResolutionCase(
      id = "LNK-3",
      title = "both halves of a linked pair on one run: the size stands, the bold toggles off",
      source = "17.7.3 has no exception for a linked pair; 17.7.4.6 does not speak of resolution",
      sheet = sheet(heading, headingChar),
      paragraph = styled("Heading1"),
      run = runStyled("Heading1Char"),
      expect = Vector(Always(Marks(marks(size(16)))))
    ),
    ResolutionCase(
      id = "LNK-4",
      title = "a link to nothing, or to a style of the same type, changes no resolution",
      source = "17.7.4.6 link: such a link is ignored",
      sheet = sheet(
        paragraphStyle("P", linked = "Gone", marks = marks(size(12))),
        paragraphStyle("Q", basedOn = "P", linked = "P", marks = marks(Red))
      ),
      paragraph = styled("Q"),
      expect = Vector(Always(Marks(marks(size(12), Red))))
    )
  )

  // ---------------------------------------------------------------------------------------
  // TBL: table styles and their regions
  // ---------------------------------------------------------------------------------------

  val tableStyles: Vector[ResolutionCase] = Vector(
    ResolutionCase(
      id = "TBL-1",
      title = "the whole-table format reaches the cell, the paragraph and the run",
      source = "17.7.6 table styles; 17.7.2 level 2",
      sheet = sheet(grid),
      paragraph = at(1, 1, bare)(plain()),
      expect = Vector(
        Always(Cell(shaded(White))),
        Always(Block(block(Alignment(Align.Start)))),
        Always(Marks(marks(size(10))))
      )
    ),
    ResolutionCase(
      id = "TBL-2",
      title = "a table style lies over the document defaults",
      source = "17.7.2 levels 1 and 2",
      sheet = sheetWith(StyleFormat(block(Alignment(Align.End))))(grid),
      paragraph = at(1, 1, bare)(plain()),
      expect = Vector(Always(Block(block(Alignment(Align.Start)))))
    ),
    ResolutionCase(
      id = "TBL-3",
      title = "a paragraph style lies over the table style",
      source = "17.7.2 levels 2 and 4",
      sheet = sheet(
        grid,
        paragraphStyle("Body", block = block(Alignment(Align.Justify)), marks = marks(size(12)))
      ),
      paragraph = at(1, 1, bare)(styled("Body")),
      expect =
        Vector(Always(Block(block(Alignment(Align.Justify)))), Always(Marks(marks(size(12)))))
    ),
    ResolutionCase(
      id = "TBL-4",
      title = "row bands: the second row is in the even band",
      source = "17.7.6 band1Horz, band2Horz; band size 1 when none is given",
      sheet = sheet(grid),
      paragraph = at(1, 1, look(rowBands = true))(plain()),
      expect = Vector(Always(Cell(shaded(RowEven))))
    ),
    ResolutionCase(
      id = "TBL-5",
      title = "a cell in a row band and in a column band",
      source =
        "17.7.6: column bands, then row bands; Microsoft's note on 17.7.6.6: row bands, then column bands",
      sheet = sheet(grid),
      paragraph = at(0, 1, look(rowBands = true, columnBands = true))(plain()),
      expect = Vector(
        Depends(
          Question.RegionOrder,
          literal = Cell(shaded(RowOdd)),
          other = Cell(shaded(ColumnEven))
        )
      )
    ),
    ResolutionCase(
      id = "TBL-6",
      title = "the cell where the first row meets the first column, in a style without corners",
      source =
        "17.7.6: first row, then first column; Microsoft's note on 17.7.6.6: first column, then first row",
      sheet = sheet(gridWithoutCorners),
      paragraph = at(0, 0, look(firstRow = true, firstColumn = true), "Plain")(plain()),
      expect = Vector(
        Depends(
          Question.RegionOrder,
          literal = Cell(shaded(FirstFill)),
          other = Cell(shaded(HeadFill))
        ),
        Always(Marks(marks(size(10), Strong)))
      )
    ),
    ResolutionCase(
      id = "TBL-7",
      title = "a corner format lies over row and column",
      source = "17.7.6: the corners are applied last",
      sheet = sheet(grid),
      paragraph = at(0, 0, look(firstRow = true, firstColumn = true))(plain()),
      expect = Vector(Always(Cell(shaded(CornerNW))))
    ),
    ResolutionCase(
      id = "TBL-8",
      title = "the top left cell when only the first row is switched on",
      source =
        "17.4.55 tblLook has no flag for a corner; Microsoft's note: a corner is a special row and a special column",
      sheet = sheet(grid),
      paragraph = at(0, 0, look(firstRow = true))(plain()),
      expect = Vector(
        Depends(Question.Corners, literal = Cell(shaded(CornerNW)), other = Cell(shaded(HeadFill)))
      )
    ),
    ResolutionCase(
      id = "TBL-9",
      title = "a region that the table does not switch on is not applied",
      source = "17.4.55 tblLook",
      sheet = sheet(grid),
      paragraph = at(0, 1, bare)(plain()),
      expect = Vector(
        Always(Cell(shaded(White))),
        Always(Block(block(Alignment(Align.Start)))),
        Always(Marks(marks(size(10))))
      )
    ),
    ResolutionCase(
      id = "TBL-10",
      title = "a table that says nothing about its look",
      source = "17.4.55 tblLook: 0x0000 when omitted; Microsoft's note: Word assumes 0x04A0",
      sheet = sheet(rows),
      paragraph = at(0, 1, None, "Rows")(plain()),
      expect = Vector(
        Depends(
          Question.LookDefault,
          literal = Cell(shaded(RowOdd)),
          other = Cell(shaded(HeadFill))
        )
      )
    ),
    ResolutionCase(
      id = "TBL-11",
      title = "bands of two rows: the second row is still in the odd band",
      source = "17.7.6 tblStyleRowBandSize",
      sheet = sheet(renamed(rows, "Rows2").copy(rowBand = Some(2))),
      paragraph = at(1, 1, look(rowBands = true), "Rows2")(plain()),
      expect = Vector(Always(Cell(shaded(RowOdd))))
    ),
    ResolutionCase(
      id = "TBL-12",
      title = "the row below a first row that has a format of its own",
      source = "17.7.6 says how many rows a band has, and not where the count begins",
      sheet = sheet(rows),
      paragraph = at(1, 1, look(firstRow = true, rowBands = true), "Rows")(plain()),
      expect = Vector(
        Depends(Question.BandStart, literal = Cell(shaded(RowEven)), other = Cell(shaded(RowOdd)))
      )
    ),
    ResolutionCase(
      id = "TBL-13",
      title = "a later row that is marked as a header row takes the first row's format",
      source = "17.7.6 firstRow: also for every later row with tblHeader",
      sheet = sheet(rows),
      paragraph = at(1, 1, look(firstRow = true, rowBands = true), "Rows", Set(0, 1))(plain()),
      expect = Vector(Always(Cell(shaded(HeadFill))))
    ),
    ResolutionCase(
      id = "TBL-14",
      title =
        "a table style whose parent formats the first row and which itself formats the whole table",
      source = "17.7.1 and 17.7.6 together: the standard does not say how regions are inherited",
      sheet = sheet(
        tableStyle("Parent", regions = Map(FirstRow -> shade(HeadFill))),
        tableStyle("Child", basedOn = "Parent", whole = shade(White))
      ),
      paragraph = at(0, 1, look(firstRow = true), "Child")(plain()),
      expect = Vector(
        Depends(
          Question.TableInheritance,
          literal = Cell(shaded(HeadFill)),
          other = Cell(shaded(White))
        )
      )
    ),
    ResolutionCase(
      id = "TBL-15",
      title = "a region of a table style overrides the same region of its parent, value by value",
      source = "17.7.1: a later level overrides what it names and keeps the rest",
      sheet = sheet(
        tableStyle(
          "Parent",
          regions = Map(FirstRow -> StyleFormat(marks = marks(Strong), cell = shaded(HeadFill)))
        ),
        tableStyle("Child", basedOn = "Parent", regions = Map(FirstRow -> shade(FootFill)))
      ),
      paragraph = at(0, 1, look(firstRow = true), "Child")(plain()),
      expect = Vector(Always(Cell(shaded(FootFill))), Always(Marks(marks(Strong))))
    ),
    ResolutionCase(
      id = "TBL-16",
      title =
        "bold for the whole table and for its first row is bold: regions override, they do not toggle",
      source =
        "17.7.6: a later format overrides an earlier one; 17.7.3 combines the table level as one",
      sheet = sheet(
        tableStyle(
          "Bold",
          whole = StyleFormat(marks = marks(Strong)),
          regions = Map(FirstRow -> StyleFormat(marks = marks(Strong)))
        )
      ),
      paragraph = at(0, 1, look(firstRow = true), "Bold")(plain()),
      expect = Vector(Always(Marks(marks(Strong))))
    ),
    ResolutionCase(
      id = "TBL-17",
      title = "a region gives paragraph properties to the paragraphs of its cells",
      source = "17.7.6.6 tblStylePr: a region holds paragraph, run, table, row and cell properties",
      sheet = sheet(grid),
      paragraph = at(0, 1, look(firstRow = true))(plain()),
      expect = Vector(
        Always(Block(block(Alignment(Align.Center)))),
        Always(Marks(marks(size(10), Strong)))
      )
    ),
    ResolutionCase(
      id = "TBL-18",
      title = "the default table style reaches a table that names none",
      source = "17.7.4 style, attribute default",
      sheet = sheet(tableStyle("TableNormal", default = true, whole = shade(White))),
      paragraph = at(1, 1, bare, "")(plain()),
      expect = Vector(Always(Cell(shaded(White))))
    ),
    ResolutionCase(
      id = "TBL-19",
      title = "the bottom right cell with last row and last column switched on",
      source = "17.7.6 seCell",
      sheet = sheet(grid),
      paragraph = at(3, 2, look(lastRow = true, lastColumn = true))(plain()),
      expect = Vector(Always(Cell(shaded(CornerSE))))
    )
  )

  // ---------------------------------------------------------------------------------------
  // NUM: numbering levels
  // ---------------------------------------------------------------------------------------

  private val headingsId = NumberingId("headings")

  val numbering: Vector[ResolutionCase] = Vector(
    ResolutionCase(
      id = "NUM-1",
      title = "a numbered paragraph takes the indents of its level",
      source = "17.9 lvl, pPr: for every paragraph that names the definition and the level",
      numberings = lists,
      paragraph = plain(numbered(0)),
      expect = Vector(
        Always(Block(block(IndentStart(tw(720)), FirstLineIndent(tw(-360))))),
        Always(NumberedAs(Some(numbered(0))))
      )
    ),
    ResolutionCase(
      id = "NUM-2",
      title = "numbering on the paragraph itself: the level's indent beats the paragraph style's",
      source = "17.7.2 level 6: direct numbering is applied with its paragraph properties",
      sheet = sheet(paragraphStyle("Body", block = block(IndentStart(tw(240))))),
      numberings = lists,
      paragraph = styled("Body", numbered(0)),
      expect = Vector(Always(Block(block(IndentStart(tw(720)), FirstLineIndent(tw(-360))))))
    ),
    ResolutionCase(
      id = "NUM-3",
      title =
        "the paragraph's own indent beats the level's, and the hanging indent of the level stays",
      source =
        "17.9 lvl, pPr: the paragraph's own properties override; 17.3.1 ind: attribute by attribute",
      numberings = lists,
      paragraph = plain(numbered(0), IndentStart(tw(1440))),
      expect = Vector(Always(Block(block(IndentStart(tw(1440)), FirstLineIndent(tw(-360))))))
    ),
    ResolutionCase(
      id = "NUM-4",
      title = "numbering through a paragraph style: the style's indent beats the level's",
      source = "17.7.8 numbering in paragraph styles: the level is applied before the style",
      sheet = sheet(listNumber),
      numberings = lists,
      paragraph = styled("ListNumber"),
      expect = Vector(
        Always(Block(block(IndentStart(tw(1080)), FirstLineIndent(tw(-360))))),
        Always(NumberedAs(Some(numbered(0))))
      )
    ),
    ResolutionCase(
      id = "NUM-5",
      title = "a numbered style that is based on a style with an indent",
      source =
        "17.7.2 puts numbering before paragraph styles; 17.7.8 puts the level before \"the style\"",
      sheet = sheet(
        paragraphStyle("Base", block = block(IndentStart(tw(240)), SpaceAfter(tw(100)))),
        paragraphStyle("Numbered", basedOn = "Base", block = block(numbered(0)))
      ),
      numberings = lists,
      paragraph = styled("Numbered"),
      expect = Vector(
        Depends(
          Question.StyleNumbering,
          literal =
            Block(block(IndentStart(tw(240)), FirstLineIndent(tw(-360)), SpaceAfter(tw(100)))),
          other = Block(block(IndentStart(tw(720)), FirstLineIndent(tw(-360)), SpaceAfter(tw(100))))
        )
      )
    ),
    ResolutionCase(
      id = "NUM-6",
      title =
        "a style based on a numbered style inherits the numbering and overrides the level's indent",
      source = "17.7.1; 17.7.8",
      sheet = sheet(
        paragraphStyle("Base", block = block(numbered(0))),
        paragraphStyle("Derived", basedOn = "Base", block = block(IndentStart(tw(1080))))
      ),
      numberings = lists,
      paragraph = styled("Derived"),
      expect = Vector(
        Always(Block(block(IndentStart(tw(1080)), FirstLineIndent(tw(-360))))),
        Always(NumberedAs(Some(numbered(0))))
      )
    ),
    ResolutionCase(
      id = "NUM-7",
      title = "the run properties of a level format the label and not the text",
      source = "17.9 lvl, rPr: only the numbering text itself",
      numberings = lists,
      paragraph = plain(numbered(0)),
      expect = Vector(Always(Marks(marks())), Always(Label(marks(Strong, size(16)))))
    ),
    ResolutionCase(
      id = "NUM-8",
      title =
        "\"not numbered\" on a paragraph takes away the numbering of its style, and the level's indents with it",
      source = "17.9 numId: the value 0 removes numbering at a level of the hierarchy",
      sheet = sheet(listNumber),
      numberings = lists,
      paragraph = styled("ListNumber", Numbering.Unnumbered),
      expect = Vector(Always(Block(block(IndentStart(tw(1080))))), Always(NumberedAs(None)))
    ),
    ResolutionCase(
      id = "NUM-9",
      title =
        "numbering on the paragraph replaces the numbering of its style: one level formats, not two",
      source = "17.7.2 level 6; that the style's level no longer applies is Ember's reading",
      sheet = sheet(listNumber),
      numberings = lists,
      paragraph = styled("ListNumber", numbered(1)),
      expect = Vector(
        Always(Block(block(IndentStart(tw(1440)), FirstLineIndent(tw(-360))))),
        Always(NumberedAs(Some(numbered(1))))
      )
    ),
    ResolutionCase(
      id = "NUM-10",
      title = "the level of a numbered style is the one that names the style",
      source = "17.9 numPr and the pStyle of a level: a level written into the style is ignored",
      numberings = Numberings(
        Vector(
          NumberingDefinition(
            headingsId,
            Vector(
              NumberingLevelFormat(linkedStyle = some("Heading1")),
              NumberingLevelFormat(linkedStyle = some("Heading2"))
            )
          )
        )
      ),
      expect = Vector(
        Always(LinkedLevel(headingsId, sid("Heading2"), Some(1))),
        Always(LinkedLevel(headingsId, sid("Title"), None))
      )
    ),
    ResolutionCase(
      id = "NUM-11",
      title = "the list tab of a level and its hanging indent are one tab stop",
      source =
        "17.9, the standard's example: a tab of type num at 720 beside ind left 720, hanging 360",
      numberings = lists,
      paragraph = plain(numbered(0)),
      expect = Vector(Always(Tabs(Vector(stop(720, TabAlign.Number)))))
    ),
    ResolutionCase(
      id = "NUM-12",
      title = "a numbering level lies over the table style",
      source = "17.7.2 levels 2 and 3",
      sheet = sheet(
        tableStyle("T", whole = StyleFormat(block = block(IndentStart(tw(100))))),
        paragraphStyle("ListPlain", block = block(numbered(0)))
      ),
      numberings = lists,
      paragraph = at(1, 1, bare, "T")(styled("ListPlain")),
      expect = Vector(Always(Block(block(IndentStart(tw(720)), FirstLineIndent(tw(-360))))))
    )
  )

  // ---------------------------------------------------------------------------------------
  // TAB: tab stops
  // ---------------------------------------------------------------------------------------

  private val twoStops = paragraphStyle("Base", block = block(stops(stop(2160), stop(5040))))

  val tabStops: Vector[ResolutionCase] = Vector(
    ResolutionCase(
      id = "TAB-1",
      title = "the tab stops of a style are added to those of the style it is based on",
      source =
        "17.3.1 tabs: the stops of every level are added to each other; the standard's 2160 and 5040",
      sheet = sheet(
        twoStops,
        paragraphStyle("Derived", basedOn = "Base", block = block(stops(stop(7200, TabAlign.End))))
      ),
      paragraph = styled("Derived"),
      expect = Vector(Always(Tabs(Vector(stop(2160), stop(5040), stop(7200, TabAlign.End)))))
    ),
    ResolutionCase(
      id = "TAB-2",
      title = "a style clears a stop of the style it is based on",
      source = "17.3.1 tab, type clear: the stop is removed",
      sheet = sheet(
        twoStops,
        paragraphStyle(
          "Derived",
          basedOn = "Base",
          block = block(TabStops(Vector(stop(7200, TabAlign.End)), Vector(tw(2160))))
        )
      ),
      paragraph = styled("Derived"),
      expect = Vector(Always(Tabs(Vector(stop(5040), stop(7200, TabAlign.End)))))
    ),
    ResolutionCase(
      id = "TAB-3",
      title = "the paragraph itself clears a stop of its style",
      source = "17.3.1 tab, type clear",
      sheet = sheet(twoStops),
      paragraph = styled("Base", TabStops(Vector.empty, Vector(tw(5040)))),
      expect = Vector(Always(Tabs(Vector(stop(2160)))))
    ),
    ResolutionCase(
      id = "TAB-4",
      title = "a stop where an earlier level has one replaces it",
      source = "Ember: the standard does not say what two stops at one position are",
      sheet = sheet(twoStops),
      paragraph = styled("Base", stops(TabStop(tw(2160), TabAlign.Decimal, TabLeader.Dots))),
      expect = Vector(
        Always(Tabs(Vector(TabStop(tw(2160), TabAlign.Decimal, TabLeader.Dots), stop(5040))))
      )
    ),
    ResolutionCase(
      id = "TAB-5",
      title =
        "a cleared stop can be set again further down, and clearing where no stop is does nothing",
      source = "17.3.1 tabs and tab: levels in their order",
      sheet = sheet(
        paragraphStyle("Base", block = block(stops(stop(2160)))),
        paragraphStyle(
          "Mid",
          basedOn = "Base",
          block = block(TabStops(Vector.empty, Vector(tw(2160), tw(9000))))
        ),
        paragraphStyle("Leaf", basedOn = "Mid", block = block(stops(stop(2160, TabAlign.End))))
      ),
      paragraph = styled("Leaf"),
      expect = Vector(Always(Tabs(Vector(stop(2160, TabAlign.End)))))
    ),
    ResolutionCase(
      id = "TAB-6",
      title = "a hanging indent is a tab stop where the other lines begin",
      source = "17.3.1 tabs: a hanging indent always creates a custom tab stop at its place",
      sheet = sheet(
        paragraphStyle("Hanging", block = block(IndentStart(tw(720)), FirstLineIndent(tw(-360))))
      ),
      paragraph = styled("Hanging"),
      expect = Vector(Always(Tabs(Vector(stop(720)))))
    ),
    ResolutionCase(
      id = "TAB-7",
      title =
        "the stops of the paragraph style, of the numbering level and of the paragraph add up",
      source = "17.3.1 tabs; 17.7.2",
      sheet = sheet(paragraphStyle("Body", block = block(stops(stop(4320, TabAlign.Center))))),
      numberings = lists,
      paragraph = styled("Body", numbered(0), stops(stop(8640, TabAlign.End))),
      expect = Vector(
        Always(
          Tabs(
            Vector(
              stop(720, TabAlign.Number),
              stop(4320, TabAlign.Center),
              stop(8640, TabAlign.End)
            )
          )
        )
      )
    ),
    ResolutionCase(
      id = "TAB-8",
      title = "the stops of a table style and of a paragraph style add up",
      source = "17.3.1 tabs: every level of the hierarchy",
      sheet = sheet(
        tableStyle("T", whole = StyleFormat(block = block(stops(stop(1000))))),
        paragraphStyle("Body", block = block(stops(stop(2000))))
      ),
      paragraph = at(1, 1, bare, "T")(styled("Body")),
      expect = Vector(Always(Tabs(Vector(stop(1000), stop(2000)))))
    )
  )

  // ---------------------------------------------------------------------------------------
  // OFF: "not this mark" against an inherited value
  // ---------------------------------------------------------------------------------------

  val offs: Vector[ResolutionCase] = Vector(
    ResolutionCase(
      id = "OFF-1",
      title = "\"not bold\" on a run in a bold style",
      source = "17.3.2.1 b with the value false as direct formatting",
      sheet = sheet(loud),
      paragraph = styled("P"),
      run = run(off(Strong)),
      expect = Vector(Always(Marks(marks())))
    ),
    ResolutionCase(
      id = "OFF-2",
      title = "\"not underlined\" on a run in an underlined style",
      source = "17.3.2 u: a later level overrides",
      sheet = sheet(paragraphStyle("Lined", marks = marks(Underline))),
      paragraph = styled("Lined"),
      run = run(off(Underline)),
      expect = Vector(Always(Marks(marks())))
    ),
    ResolutionCase(
      id = "OFF-3",
      title = "an \"off\" against nothing resolves to nothing, and no \"off\" is ever in a result",
      source = "Ember (D-WL2)",
      run = run(off(Strong), off(Underline)),
      expect = Vector(Always(Marks(marks())))
    ),
    ResolutionCase(
      id = "OFF-4",
      title = "\"not underlined\" in a character style overrides an underlined paragraph style",
      source = "17.7.2 levels 4 and 5; underline is no toggle property",
      sheet = sheet(
        paragraphStyle("Lined", marks = marks(Underline)),
        characterStyle("Clean", marks = marks(off(Underline)))
      ),
      paragraph = styled("Lined"),
      run = runStyled("Clean"),
      expect = Vector(Always(Marks(marks())))
    ),
    ResolutionCase(
      id = "OFF-5",
      title = "an \"off\" against a mark with a value takes the inherited value away",
      source = "Ember: WordprocessingML has no form for it (F-WL5-12)",
      sheet = sheet(paragraphStyle("Big", marks = marks(size(14)))),
      paragraph = styled("Big"),
      run = run(MarkOff(FontSize.markId)),
      expect = Vector(Always(Marks(marks())))
    )
  )

  val all: Vector[ResolutionCase] =
    documentDefaults ++ paragraphStyles ++ characterStyles ++ toggles ++ linkedStyles ++ tableStyles ++ numbering ++ tabStops ++ offs
