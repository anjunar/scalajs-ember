package ember.editor.format

/** A point of style resolution with two readings: because ECMA-376 does not say, or because
  * Microsoft's implementation notes say that Word does something else (docs/WORD-LEVEL-PLAN.md,
  * appendix H.2).
  *
  * `literal` is the standard's text read as it stands, or where it is silent the reading that
  * follows from its general rules; `other` is the alternative. The resolver takes the reading it is
  * given ([[Readings]]), so that a check in Word changes a default and not code (Q-WL5).
  */
enum Question(val literal: String, val other: String):

  /** A toggle property that a table style and a paragraph style both set. */
  case Toggle
      extends Question(
        "exclusive or of the table, paragraph and character levels (17.7.3)",
        "a value in the paragraph style replaces the table style's (Microsoft's note on 17.7.8)"
      )

  /** The order in which the regions of a table style are applied. */
  case RegionOrder
      extends Question(
        "columns before rows: bands, then first and last row, then first and last column (17.7.6)",
        "rows before columns: bands, then first and last column, then first and last row " +
          "(Microsoft's note on 17.7.6.6)"
      )

  /** Where the count of the bands starts when the first row or column has a format of its own. */
  case BandStart
      extends Question(
        "at the first row and the first column of the table",
        "behind the first row or column, which is then in no band"
      )

  /** What a table style inherits from the one it is based on. */
  case TableInheritance
      extends Question(
        "region by region: the regions of both styles after the whole-table formats of both",
        "style by style: all of the parent style, then all of the child style"
      )

  /** Where the level stands when the numbering comes from a paragraph style that is based on
    * another.
    */
  case StyleNumbering
      extends Question(
        "before the whole chain of paragraph styles (17.7.2: numbering, then paragraph styles)",
        "directly before the style that carries the numbering"
      )

  /** What a table that has no `tblLook` switches on. */
  case LookDefault
      extends Question(
        "nothing but the bands: 0x0000 (17.4.55)",
        "first row, first column and row bands: 0x04A0 (Microsoft's note on 17.4.55)"
      )

  /** Whether a corner cell needs its row and its column switched on. */
  case Corners
      extends Question(
        "no: nothing in `tblLook` switches a corner",
        "yes: a corner is where a special row meets a special column (Microsoft's note on 17.4.55)"
      )

  /** What a reference to a style that does not exist means. */
  case MissingStyle
      extends Question(
        "no style of that type at all (17.3.1 `pStyle`, 17.3.2 `rStyle`)",
        "the default style of that type, as if nothing were named (section 5.3.4 of the plan)"
      )

  /** A first-line indent at a later level against a hanging indent at an earlier one. */
  case FirstLine
      extends Question(
        "two attributes, inherited one by one, and `hanging` beats `firstLine` (17.3.1 `ind`)",
        "one value: the later level stands"
      )

/** The readings a resolver follows: the questions it answers the other way. */
final case class Readings(other: Set[Question] = Set.empty):

  /** Whether the question is answered the other way. */
  def apply(question: Question): Boolean = other(question)

  /** These readings with the question answered as given. */
  def answered(question: Question, otherWay: Boolean): Readings =
    Readings(if otherWay then other + question else other - question)

object Readings:

  /** The standard read literally, everywhere. */
  val literal: Readings = Readings()

  /** What Ember's own model decided and nothing else: a first-line indent is one value, and a style
    * that is not there resolves like the default style (F-WL5-11, F-WL5-12). The spike's default.
    */
  val ember: Readings = Readings(Set(Question.FirstLine, Question.MissingStyle))

  /** The resolver's default (D-WL28, F-WL5-10, D-WL160): Microsoft's reading where Microsoft has
    * written down what Word does (`Toggle`, `RegionOrder`, `LookDefault`, `Corners`), because the
    * documents come from Word and Q-WL5 wants them to look as they do there; Ember's own where its
    * model has decided (`FirstLine`, `MissingStyle`); LibreOffice's where Microsoft says nothing
    * and LibreOffice decides (`BandStart`, `StyleNumbering`: appendix R of the plan, where
    * LibreOffice takes Microsoft's reading at each of the four points above); literal where no one
    * says anything (`TableInheritance`, which LibreOffice does not inherit at all). To be confirmed
    * in Word.
    */
  val recommended: Readings = Readings(
    Set(
      Question.Toggle,
      Question.RegionOrder,
      Question.LookDefault,
      Question.Corners,
      Question.FirstLine,
      Question.MissingStyle,
      Question.BandStart,
      Question.StyleNumbering
    )
  )

  /** Every combination of answers: 512. */
  val all: Vector[Readings] = Question.values.toSet.subsets().map(Readings(_)).toVector
