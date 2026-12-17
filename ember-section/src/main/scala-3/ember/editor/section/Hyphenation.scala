package ember.editor.section

import ember.editor.core.*
import ember.editor.format.FormatPropertyType

/** Automatic hyphenation of the document (docs/WORD-LEVEL-PLAN.md, 5.7.10; WL9): Word's
  * `w:autoHyphenation` with its zone, the most lines in a row that may end in a hyphen, and whether
  * words in capitals are hyphenated. Document-wide, as in Word: it is read from the first section's
  * setup and refused on a later section's break, as odd and even pages are (D-WL162). A paragraph
  * leaves itself out with `SuppressHyphenation` of `ember-format`.
  *
  * The browser's page view hyphenates in the language of the text, where the engine has a
  * dictionary for it; the zone, the limit and the capitals are kept for the file and not shown, as
  * CSS has no form for them that every engine reads. JavaFX has no hyphenation: its pages wrap
  * without it (D-WL219).
  *
  * @param zone
  *   how far from the right edge a word must end to be hyphenated, or `None` for Word's 0.25 inch
  * @param limit
  *   the most lines in a row that end in a hyphen, 0 for any number
  * @param caps
  *   whether words in capitals are hyphenated (Word's `w:doNotHyphenateCaps` says they are not)
  */
final case class Hyphenation(
    auto: Boolean = true,
    zone: Option[Length] = None,
    limit: Int = 0,
    caps: Boolean = true
) extends FormatProperty:
  if limit < 0 || limit > 32767 then
    throw EditorContractViolation(s"Hyphenation limits the lines in a row to 0 to 32767: $limit")
  zone.foreach(length =>
    if length.toEmu < 0 then
      throw EditorContractViolation(s"The hyphenation zone is not negative: ${length.toEmu}")
  )

  def propertyId: PropertyId = Hyphenation.propertyId

object Hyphenation extends FormatPropertyType[Hyphenation]("ember.section.hyphenation/1"):

  /** No automatic hyphenation, Word's default. */
  val off: Hyphenation = Hyphenation(auto = false)

  /** The document's hyphenation: the first section's, or none. */
  def of(document: DocumentRead): Hyphenation =
    FirstSectionNode.of(document).flatMap(_.setup.get(Hyphenation)).getOrElse(off)
