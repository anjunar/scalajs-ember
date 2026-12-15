package ember.editor.format

import ember.editor.core.*

/** How a level writes its counter (ECMA-376 part 1, 17.9.17, `numFmt`): the formats Ember computes.
  * The DOCX import maps the others onto these and reports it.
  */
enum NumberFormat:
  /** 1, 2, 3 */
  case Decimal

  /** 01, 02, ..., 10 */
  case DecimalZero

  /** a, b, ..., z, aa, bb */
  case LowerLetter

  /** A, B, ..., Z, AA, BB */
  case UpperLetter

  /** i, ii, iii */
  case LowerRoman

  /** I, II, III */
  case UpperRoman

  /** No counter: the label is the level's pattern as it stands, a bullet character. */
  case Bullet

  /** No counter and no label text from it: a `%n` of this level is empty. */
  case NoNumber

/** What follows a level's label (17.9.28, `suff`). */
enum LevelSuffix:
  /** A tab to the next tab stop, the hanging indent's included: Word's default. */
  case Tab
  case Space
  case Nothing

/** When a level's counter starts again (17.9.10, `lvlRestart`). */
enum LevelRestart:

  /** After any level above it: Word's default. */
  case AfterHigher

  /** After this level, 0 to 8, or one above it; not after the levels between. */
  case AfterLevel(level: Int)

  /** Never: the counter runs on through every level above it. */
  case Never

/** One level of a numbering definition (docs/WORD-LEVEL-PLAN.md, 5.4; 17.9.6, `lvl`).
  *
  * @param format
  *   how the counter is written
  * @param pattern
  *   the label, where `%1` to `%9` stand for the counters of the levels 0 to 8 (`lvlText`):
  *   `%1.%2.` is "1.3." at the second level. A bullet level holds its character
  * @param start
  *   the counter's first value, 0 or more
  * @param restart
  *   when the counter starts again
  * @param suffix
  *   what follows the label
  * @param legal
  *   whether every `%n` of a level above this one is written in decimal (`isLgl`): legal numbering,
  *   "1.1" under "I"
  * @param labelMarks
  *   the marks of the label and of nothing else (the level's `rPr`)
  * @param block
  *   the paragraph formatting the level gives its paragraphs: the indents and tab stops
  * @param linkedStyle
  *   the paragraph style that stands for this level: a numbered heading's
  */
final case class NumberingLevel(
    format: NumberFormat = NumberFormat.Decimal,
    pattern: String = "",
    start: Int = 1,
    restart: LevelRestart = LevelRestart.AfterHigher,
    suffix: LevelSuffix = LevelSuffix.Tab,
    legal: Boolean = false,
    labelMarks: MarkSet = MarkSet.empty,
    block: FormatSet = FormatSet.empty,
    linkedStyle: Option[StyleId] = None
):
  if start < 0 then throw EditorContractViolation(s"A level starts at 0 or later: $start")

  /** What the resolver takes of the level. */
  def formatted: NumberingLevelFormat = NumberingLevelFormat(block, labelMarks, linkedStyle)

/** A numbering definition: a node of the head, under the [[NumberingSheetNode]]
  * (docs/WORD-LEVEL-PLAN.md, 5.4).
  *
  * Word's two steps, an abstract definition and the instances that name it with level overrides,
  * are one here: a list names a definition, and restarting or continuing is said where the
  * numbering is used ([[NumberingRestart]], and a list's own start). Paragraphs and lists name a
  * definition by its [[definition]] key; its node id is made from the key ([[nodeIdOf]]), as a
  * style's is, so that a copy carries it to another document by id (D-WL24).
  *
  * @param levels
  *   one to nine; level 0 first
  * @param name
  *   what a gallery shows; the key where it is empty
  */
final case class NumberingDefinitionNode(
    id: NodeId,
    definition: NumberingId,
    levels: Vector[NumberingLevel],
    name: String = ""
) extends EditorNode
    with HeadReference:

  /** A level, 0 to 8, where the definition has it. */
  def level(index: Int): Option[NumberingLevel] = levels.lift(index)

  /** What the gallery shows. */
  def displayName: String = if name.nonEmpty then name else definition.value

  /** The styles its levels name, and what their marks and formats name. */
  def headNodes: Set[NodeId] =
    levels.iterator.flatMap { level =>
      level.linkedStyle.map(StyleNode.nodeIdOf).iterator ++
        (level.labelMarks.marks.iterator ++ level.block.properties.iterator).flatMap {
          case reference: HeadReference => reference.headNodes
          case _                        => Set.empty[NodeId]
        }
    }.toSet

/** The descriptor of a numbering definition. */
object NumberingDefinitionNode extends NodeType[NumberingDefinitionNode]:

  val typeId: NodeTypeId = NodeTypeId("ember.format.numbering-definition/1")

  private val prefix = "ember.numbering."

  /** The node id of the definition of this key. */
  def nodeIdOf(definition: NumberingId): NodeId = NodeId(prefix + definition.value)

  /** The key of the definition whose node has this id, if it is one. */
  def definitionIdOf(id: NodeId): Option[NumberingId] =
    if id.value.startsWith(prefix) then NumberingId.parse(id.value.substring(prefix.length))
    else None

  /** A definition of this key, with the node id made from the key. */
  def of(
      definition: NumberingId,
      levels: Vector[NumberingLevel],
      name: String = ""
  ): NumberingDefinitionNode =
    NumberingDefinitionNode(nodeIdOf(definition), definition, levels, name)

  def project(node: EditorNode): Option[NumberingDefinitionNode] = node match
    case definition: NumberingDefinitionNode => Some(definition)
    case _                                   => None

  def rekey(node: NumberingDefinitionNode, id: NodeId): NumberingDefinitionNode =
    node.copy(id = id)

  /** A definition stands in the numbering sheet, under the id made from its key, with one to nine
    * levels; a level restarts after a level above it.
    */
  override def validate(node: NumberingDefinitionNode, document: DocumentRead): Vector[Violation] =
    def reject(reason: String) = Violation.reject(node, reason, document)
    val place                  = document.parentOf(node.id).flatMap(document.node) match
      case Some(_: NumberingSheetNode) => Vector.empty
      case _ => Vector(reject("A numbering definition stands in the numbering sheet."))
    val key =
      if node.id == nodeIdOf(node.definition) then Vector.empty
      else
        Vector(
          reject(
            s"A definition's node id is made from its key: `${nodeIdOf(node.definition).value}`."
          )
        )
    val count =
      if node.levels.nonEmpty && node.levels.length <= 9 then Vector.empty
      else Vector(reject(s"A definition has one to nine levels, not ${node.levels.length}."))
    val restarts = node.levels.zipWithIndex.flatMap { (level, index) =>
      level.restart match
        case LevelRestart.AfterLevel(after) if after < 0 || after >= index =>
          Some(reject(s"Level $index restarts after a level above it, not after $after."))
        case _ => None
    }
    place ++ key ++ count ++ restarts

/** The numbering sheet: the head part that holds the numbering definitions
  * (docs/WORD-LEVEL-PLAN.md, 5.4). A document has at most one, under a fixed id, as it has one
  * style sheet.
  */
final case class NumberingSheetNode(id: NodeId, children: Vector[NodeId])
    extends ElementNode
    with HeadPartNode

/** The descriptor of the numbering sheet. */
object NumberingSheetNode extends ElementNodeType[NumberingSheetNode]:

  val typeId: NodeTypeId = NodeTypeId("ember.format.numbering-sheet/1")

  /** The node id of every numbering sheet. */
  val fixedId: NodeId = NodeId("ember.format.numbering")

  /** A numbering sheet with these definitions, under the fixed id. */
  def of(definitions: Vector[NumberingDefinitionNode]): NumberingSheetNode =
    NumberingSheetNode(fixedId, definitions.map(_.id))

  def project(node: EditorNode): Option[NumberingSheetNode] = node match
    case sheet: NumberingSheetNode => Some(sheet)
    case _                         => None

  def rekey(node: NumberingSheetNode, id: NodeId): NumberingSheetNode = node.copy(id = id)

  def withChildren(node: NumberingSheetNode, children: Vector[NodeId]): NumberingSheetNode =
    node.copy(children = children)

  /** The sheet has the fixed id and holds definitions and nothing else. */
  override def validate(node: NumberingSheetNode, document: DocumentRead): Vector[Violation] =
    val fixed =
      if node.id == fixedId then Vector.empty
      else
        Vector(
          Violation.reject(node, s"The numbering sheet's node id is `${fixedId.value}`.", document)
        )
    val content = node.children.flatMap(document.node).collect {
      case child if !child.isInstanceOf[NumberingDefinitionNode] =>
        Violation.NodeRejected(
          node.id,
          "A numbering sheet holds numbering definitions.",
          document.pathTo(child.id)
        )
    }
    fixed ++ content

/** The numbering definitions of a document, as the resolver and the numbering index read them. A
  * value: two catalogs of the same definitions are equal, so that a context is kept while the
  * head's numbering is unchanged.
  */
final case class NumberingCatalog(definitions: Map[NumberingId, NumberingDefinitionNode])
    extends NumberingSource:

  def definition(id: NumberingId): Option[NumberingDefinitionNode] = definitions.get(id)

  def level(definition: NumberingId, level: Int): Option[NumberingLevelFormat] =
    definitions.get(definition).flatMap(_.level(level)).map(_.formatted)

object NumberingCatalog:

  /** No definitions. */
  val empty: NumberingCatalog = NumberingCatalog(Map.empty)

  /** The definitions in a document's head, or [[empty]] without a numbering sheet. */
  def of(document: DocumentRead): NumberingCatalog =
    nodeOf(document).fold(empty) { sheet =>
      NumberingCatalog(
        sheet.children
          .flatMap(document.node)
          .collect { case definition: NumberingDefinitionNode =>
            definition.definition -> definition
          }
          .toMap
      )
    }

  /** The numbering sheet of a document's head. */
  def nodeOf(document: DocumentRead): Option[NumberingSheetNode] =
    document.headId.flatMap { head =>
      document.node(NumberingSheetNode.fixedId).collect {
        case sheet: NumberingSheetNode if document.parentOf(sheet.id).contains(head) => sheet
      }
    }

  /** Whether a change of this node can change the catalog: the sheet or a definition. */
  def isPart(id: NodeId): Boolean =
    id == NumberingSheetNode.fixedId || NumberingDefinitionNode.definitionIdOf(id).isDefined

/** The text of labels (17.9.11, `lvlText`, and 17.18.59, `ST_NumberFormat`). Pure functions, the
  * same on every platform.
  */
object NumberLabels:

  private val romans = Vector(
    1000 -> "m",
    900  -> "cm",
    500  -> "d",
    400  -> "cd",
    100  -> "c",
    90   -> "xc",
    50   -> "l",
    40   -> "xl",
    10   -> "x",
    9    -> "ix",
    5    -> "v",
    4    -> "iv",
    1    -> "i"
  )

  private def roman(value: Int): String =
    if value <= 0 || value >= 4000 then value.toString
    else
      val out  = new StringBuilder
      var rest = value
      romans.foreach { (amount, letters) =>
        while rest >= amount do
          out.append(letters)
          rest -= amount
      }
      out.result()

  // Word's letters: a to z, then aa to zz, then aaa: the letter repeated, not a base-26 count.
  private def letters(value: Int): String =
    if value <= 0 then value.toString
    else
      val letter = ('a' + (value - 1) % 26).toChar
      letter.toString * ((value - 1) / 26 + 1)

  /** A counter written in a format; empty for a bullet and for no number. */
  def number(value: Int, format: NumberFormat): String = format match
    case NumberFormat.Decimal     => value.toString
    case NumberFormat.DecimalZero => if value >= 0 && value < 10 then s"0$value" else value.toString
    case NumberFormat.LowerLetter => letters(value)
    case NumberFormat.UpperLetter => letters(value).toUpperCase
    case NumberFormat.LowerRoman  => roman(value)
    case NumberFormat.UpperRoman  => roman(value).toUpperCase
    case NumberFormat.Bullet      => ""
    case NumberFormat.NoNumber    => ""

  /** The label of a level: its pattern with each `%n` replaced by the counter of level `n - 1` in
    * that level's format. A legal level writes the counters of the levels above it in decimal; a
    * `%n` whose level the definition lacks, or that is deeper than the level itself, is left out.
    *
    * @param counters
    *   the counters of the levels 0 to `level`
    */
  def label(levels: Vector[NumberingLevel], level: Int, counters: Vector[Int]): String =
    levels.lift(level) match
      case None        => ""
      case Some(shown) =>
        val pattern = shown.pattern
        val out     = new StringBuilder
        var index   = 0
        while index < pattern.length do
          val char = pattern.charAt(index)
          if char == '%' && index + 1 < pattern.length && pattern.charAt(index + 1).isDigit &&
            pattern.charAt(index + 1) != '0'
          then
            val referenced = pattern.charAt(index + 1) - '1'
            if referenced <= level then
              for
                value <- counters.lift(referenced)
                of    <- levels.lift(referenced)
              do
                val format =
                  if shown.legal && referenced < level && of.format != NumberFormat.NoNumber then
                    NumberFormat.Decimal
                  else of.format
                out.append(number(value, format))
            index += 2
          else
            out.append(char)
            index += 1
        out.result()

/** Where a text block stands in a numbered list: the definition its list names (or inherits) and
  * the level its nesting gives (docs/WORD-LEVEL-PLAN.md, 5.4, L1).
  *
  * @param labelled
  *   whether the block is the first of its item and shows the item's label; the others are indented
  *   like it, without a hanging first line
  */
final case class ListPlace(definition: NumberingId, level: Int, labelled: Boolean)

/** What a [[FormatContext]] reads of a document's numbering: the seam between the resolver and the
  * list module (docs/WORD-LEVEL-PLAN.md, 5.4), as [[TablePlaceLocator]] is for tables.
  */
trait NumberingReader:

  /** The definitions of a document. Equal for documents whose definitions are equal: a context is
    * kept while they are.
    */
  def definitions(document: DocumentRead): NumberingSource

  /** The numbered list a text block is an item of, or `None`. */
  def listOf(document: DocumentRead, block: NodeId): Option[ListPlace]

object NumberingReader:

  /** Knows no definition and no list. */
  val none: NumberingReader = fixed(NumberingSource.none)

  /** These definitions whatever the document holds, and no list: for a resolver over a fixed set.
    */
  def fixed(source: NumberingSource): NumberingReader = new NumberingReader:
    def definitions(document: DocumentRead): NumberingSource             = source
    def listOf(document: DocumentRead, block: NodeId): Option[ListPlace] = None

  /** The definitions in the document's head, and no list: what the format module knows by itself.
    * The list module's reader adds the lists.
    */
  val head: NumberingReader = new NumberingReader:
    def definitions(document: DocumentRead): NumberingSource = NumberingCatalog.of(document)
    def listOf(document: DocumentRead, block: NodeId): Option[ListPlace] = None

/** The numbering of a text block outside a list: its own, otherwise that of the nearest style of
  * its chain that says anything (docs/WORD-LEVEL-PLAN.md, 5.4). The same answer as the resolver's,
  * for the numbering index.
  */
object ParagraphNumbering:

  /** The numbering that applies: `Unnumbered` where the block or its style switches it off. */
  def of(node: EditorNode, sheet: StyleSheet): Option[Numbering] =
    val own = node match
      case formatted: FormattedNode => formatted.format.get(Numbering)
      case _                        => None
    own.orElse(ParagraphStyles.of(node, sheet).flatMap(ofStyle(_, sheet)))

  /** The numbering a paragraph style brings through its chain. */
  def ofStyle(style: StyleId, sheet: StyleSheet): Option[Numbering] =
    var seen    = Set.empty[StyleId]
    var current = sheet.style(style).filter(_.kind == StyleKind.Paragraph)
    var found   = Option.empty[Numbering]
    while current.isDefined && found.isEmpty do
      val at = current.get
      seen += at.styleId
      found = at.format.block.get(Numbering)
      current = at.basedOn
        .filterNot(seen)
        .flatMap(sheet.style)
        .filter(_.kind == StyleKind.Paragraph)
    found
