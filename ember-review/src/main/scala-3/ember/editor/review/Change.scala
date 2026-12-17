package ember.editor.review

import ember.editor.core.*

/** Who made a change or wrote a comment (docs/WORD-LEVEL-PLAN.md, 5.9): an id that stays the same
  * across sessions, a name to show, and initials for a comment's label.
  */
final case class Author(id: String, name: String, initials: String = ""):
  if id.isEmpty then throw EditorContractViolation("An author has an id.")

  /** The initials to show: those given, else the first letter of each word of the name. */
  def label: String =
    if initials.nonEmpty then initials
    else name.split("\\s+").iterator.filter(_.nonEmpty).map(_.take(1).toUpperCase).mkString

/** Says who is editing: the application knows, the editor does not (SPI of 5.9). */
trait AuthorProvider:

  /** The author of the changes and comments made now. */
  def current: Author

object AuthorProvider:

  /** Always the same author. */
  def fixed(author: Author): AuthorProvider =
    new AuthorProvider:
      def current: Author = author

  /** An author for a document without one: Word writes `Author` where it knows no name. */
  val anonymous: AuthorProvider = fixed(Author("anonymous", "Author"))

/** A moment in UTC, in milliseconds since 1970, as a change's or a comment's date.
  *
  * Written as ISO 8601 with a `Z` (`2026-12-17T08:30:00Z`), as WordprocessingML writes `w:date`. By
  * hand and not with `java.time`, which Scala.js does not have: the calendar is the proleptic
  * Gregorian one.
  */
final case class Timestamp(epochMillis: Long):

  /** `2026-12-17T08:30:00Z`, with milliseconds only where there are some. */
  def iso: String = Timestamp.format(this)

  override def toString: String = iso

object Timestamp:

  private val MillisPerDay = 86400000L

  /** The moment of an ISO 8601 date and time: `2026-12-17T08:30:00Z`, with or without seconds,
    * fractions and an offset (`+01:00`); without an offset it is read as UTC, as Word does.
    */
  def parse(text: String): Option[Timestamp] =
    val pattern =
      """(\d{4})-(\d{2})-(\d{2})(?:[T ](\d{2}):(\d{2})(?::(\d{2})(?:\.(\d{1,9}))?)?)?(Z|[+-]\d{2}:?\d{2})?""".r
    text.trim match
      case pattern(year, month, day, hour, minute, second, fraction, zone) =>
        val y = year.toInt
        val m = month.toInt
        val d = day.toInt
        if m < 1 || m > 12 || d < 1 || d > daysIn(y, m) then None
        else
          val h      = Option(hour).fold(0)(_.toInt)
          val min    = Option(minute).fold(0)(_.toInt)
          val s      = Option(second).fold(0)(_.toInt)
          val millis = Option(fraction).fold(0)(f => (f + "00").take(3).toInt)
          val offset = Option(zone).filter(_ != "Z").fold(0) { value =>
            val digits = value.drop(1).filter(_.isDigit)
            val total  = digits.take(2).toInt * 60 + digits.drop(2).toInt
            if value.startsWith("-") then -total else total
          }
          if h > 23 || min > 59 || s > 60 then None
          else
            val days = daysFromCivil(y, m, d)
            Some(
              Timestamp(
                days * MillisPerDay + ((h * 60L + min - offset) * 60L + s) * 1000L + millis
              )
            )
      case _ => None

  /** The ISO 8601 form in UTC. */
  def format(timestamp: Timestamp): String =
    val days               = Math.floorDiv(timestamp.epochMillis, MillisPerDay)
    val inDay              = Math.floorMod(timestamp.epochMillis, MillisPerDay)
    val (year, month, day) = civilFromDays(days)
    val seconds            = inDay / 1000
    val millis             = inDay % 1000
    def two(value: Long)   = if value < 10 then s"0$value" else value.toString
    val fraction           =
      if millis == 0 then ""
      else "." + ("00" + millis.toString).takeRight(3)
    val yearText =
      if year >= 0 && year < 10000 then ("000" + year.toString).takeRight(4) else year.toString
    s"$yearText-${two(month)}-${two(day)}T${two(seconds / 3600)}:${two(seconds / 60 % 60)}:" +
      s"${two(seconds % 60)}$fraction" + "Z"

  private def leap(year: Long): Boolean =
    (year % 4 == 0 && year % 100 != 0) || year % 400 == 0

  private def daysIn(year: Int, month: Int): Int = month match
    case 2              => if leap(year) then 29 else 28
    case 4 | 6 | 9 | 11 => 30
    case _              => 31

  // Howard Hinnant's algorithms for the proleptic Gregorian calendar.
  private def daysFromCivil(year: Long, month: Long, day: Long): Long =
    val y   = if month <= 2 then year - 1 else year
    val era = Math.floorDiv(y, 400L)
    val yoe = y - era * 400
    val mp  = (month + 9) % 12
    val doy = (153 * mp + 2) / 5 + day - 1
    val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
    era * 146097 + doe - 719468

  private def civilFromDays(days: Long): (Long, Long, Long) =
    val z     = days + 719468
    val era   = Math.floorDiv(z, 146097L)
    val doe   = z - era * 146097
    val yoe   = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
    val doy   = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp    = (5 * doy + 2) / 153
    val day   = doy - (153 * mp + 2) / 5 + 1
    val month = if mp < 10 then mp + 3 else mp - 9
    val year  = yoe + era * 400 + (if month <= 2 then 1 else 0)
    (year, month, day)

/** Says when a change is made. A clock that gives no time leaves changes without a date, as a
  * document may be saved without them.
  */
trait ReviewClock:

  /** The moment of a change made now, if changes carry one. */
  def now(): Option[Timestamp]

object ReviewClock:

  /** The machine's clock. */
  val system: ReviewClock = () => Some(Timestamp(System.currentTimeMillis()))

  /** No dates. */
  val none: ReviewClock = () => None

  /** Always the same moment: for tests and for reproducible documents. */
  def fixed(at: Timestamp): ReviewClock = () => Some(at)

/** One tracked change: who made it and when (docs/WORD-LEVEL-PLAN.md, 5.9; called `Revision` in the
  * plan, `Change` here, because the editor state's version number is
  * [[ember.editor.core.Revision]]).
  *
  * The id groups the marks and properties of one change: the characters typed in one go carry one,
  * and accepting or rejecting by change takes all of them. It is unique in a document, never shown,
  * and DOCX gives each of its revisions a number of its own.
  */
final case class Change(id: String, author: Author, at: Option[Timestamp] = None):
  if id.isEmpty then throw EditorContractViolation("A change has an id.")

  /** Whether `other` was made by the same author. */
  def sameAuthor(other: Change): Boolean = author.id == other.author.id
