package ember.editor.format

import ember.editor.core.*

/** One level of a numbering definition, as far as formatting goes: the indents and tab stops it
  * gives its paragraphs, the marks of its label, and the paragraph style that stands for it
  * (docs/WORD-LEVEL-PLAN.md, 5.4 and F-WL5-14).
  *
  * `labelMarks` format the label and nothing else (17.9, the `rPr` of a level).
  */
final case class NumberingLevelFormat(
    block: FormatSet = FormatSet.empty,
    labelMarks: MarkSet = MarkSet.empty,
    linkedStyle: Option[StyleId] = None
)

/** Where the resolver finds the formatting of a numbering level: the seam between styles and the
  * numbering definitions, which come with WL3 (docs/WORD-LEVEL-PLAN.md, 5.4).
  */
trait NumberingSource:

  /** The level of a definition, or `None` where the definition or the level is not there. */
  def level(definition: NumberingId, level: Int): Option[NumberingLevelFormat]

object NumberingSource:

  /** Knows no definition: every numbering names nothing, and the resolver reports it. */
  val none: NumberingSource = new NumberingSource:
    def level(definition: NumberingId, level: Int): Option[NumberingLevelFormat] = None

  /** These definitions, each a list of its levels from level 0. */
  def of(definitions: Map[NumberingId, Vector[NumberingLevelFormat]]): NumberingSource =
    new NumberingSource:
      def level(definition: NumberingId, level: Int): Option[NumberingLevelFormat] =
        definitions.get(definition).flatMap(_.lift(level))

  /** The level of a definition that names this paragraph style.
    *
    * In WordprocessingML a paragraph style that carries numbering names the definition only: its
    * level is the one that names the style, and a level written into the style is ignored (17.9,
    * `numPr` and the `pStyle` of a level). Ember's [[Numbering.Numbered]] holds the level itself,
    * so this is a question the DOCX import asks once per style, not one the resolver asks.
    */
  def levelLinkedTo(levels: Vector[NumberingLevelFormat], style: StyleId): Option[Int] =
    Some(levels.indexWhere(_.linkedStyle.contains(style))).filter(_ >= 0)
