package ember.editor.format

import ember.editor.core.*

/** What a style formats. */
enum StyleKind:
  case Paragraph, Character, Table, Numbering

/** Mark sets as levels of the formatting hierarchy (docs/WORD-LEVEL-PLAN.md, 5.3.5). */
object MarkLayers:

  /** `mark` put into `marks` as a level of a style or of the hierarchy: it replaces the value of
    * its kind, a mark displaces its "off" and an "off" its mark. Nothing else is displaced: what a
    * level says about one mark says nothing about another.
    */
  def put(marks: MarkSet, mark: TextMark): MarkSet = mark match
    case MarkOff(target) => (marks - target) + mark
    case other           => (marks - MarkOff.idOf(other.markId)) + other

  /** `later` laid over `earlier` as the next level. */
  def overlay(earlier: MarkSet, later: MarkSet): MarkSet =
    if later.isEmpty then earlier
    else if earlier.isEmpty then later
    else later.marks.foldLeft(earlier)(put)

  /** A set without any "off" and without the reference to a character style: what a view reads. */
  def effective(marks: MarkSet): MarkSet =
    if marks.marks.exists(structural) then MarkSet.from(marks.marks.filterNot(structural))
    else marks

  private def structural(mark: TextMark): Boolean = mark match
    case _: MarkOff | _: CharacterStyle => true
    case _                              => false

/** What one style, one region of a table style or the document defaults give: to paragraphs, to
  * runs, to cells, to rows and to the table itself (F-WL5-8).
  *
  * A paragraph or character style fills the first two sets; a table style may fill all five, for
  * the whole table and for each region.
  */
final case class StyleFormat(
    block: FormatSet = FormatSet.empty,
    marks: MarkSet = MarkSet.empty,
    cell: FormatSet = FormatSet.empty,
    row: FormatSet = FormatSet.empty,
    table: FormatSet = FormatSet.empty
):

  /** Whether the format gives nothing. */
  def isEmpty: Boolean =
    block.isEmpty && marks.isEmpty && cell.isEmpty && row.isEmpty && table.isEmpty

  /** `later` laid over this format as the next level, set by set. */
  def overlaid(later: StyleFormat): StyleFormat =
    if later.isEmpty then this
    else if isEmpty then later
    else
      StyleFormat(
        block.overlaid(later.block),
        MarkLayers.overlay(marks, later.marks),
        cell.overlaid(later.cell),
        row.overlaid(later.row),
        table.overlaid(later.table)
      )

  /** Every value in the five sets, for what looks through them: head references, codecs. */
  def values: Vector[Any] =
    block.properties ++ marks.marks ++ cell.properties ++ row.properties ++ table.properties

object StyleFormat:

  /** A format that gives nothing. */
  val empty: StyleFormat = StyleFormat()

/** The parts of a table that a table style may format in a way of their own: the conditional
  * formats of ECMA-376 part 1, 17.7.6.
  */
enum TableRegion:
  case WholeTable, Band1Vertical, Band2Vertical, Band1Horizontal, Band2Horizontal
  case FirstRow, LastRow, FirstColumn, LastColumn
  case NorthWest, NorthEast, SouthWest, SouthEast

/** A style: a node in the head, under the [[StyleSheetNode]] (docs/WORD-LEVEL-PLAN.md, 5.3.4).
  *
  * So "modify style" is an ordinary replace with undo, change set and JSON. Blocks and runs name a
  * style by its [[styleId]], not by its node id; the node id is made from the key
  * ([[StyleNode.nodeIdOf]]), so that a document has at most one style of a key and a copy can carry
  * a style to another document by id (D-WL24).
  *
  * @param isDefault
  *   the style of its kind for everything that names none; of several, the last in the sheet
  * @param next
  *   the style of the paragraph that Enter creates at the end of one of this style
  * @param linked
  *   a paragraph style and its character twin
  * @param format
  *   what the style gives; a table style's for the whole table
  * @param regions
  *   a table style's conditional formats
  * @param rowBand
  *   a table style's rows per band, one or more; one without
  * @param gallery
  *   whether the style gallery shows the style (`w:qFormat`)
  * @param priority
  *   where the gallery and the style pane sort it (`w:uiPriority`), lower first
  * @param hidden
  *   whether the style pane hides it (`w:semiHidden`)
  */
final case class StyleNode(
    id: NodeId,
    styleId: StyleId,
    kind: StyleKind,
    name: String = "",
    basedOn: Option[StyleId] = None,
    next: Option[StyleId] = None,
    linked: Option[StyleId] = None,
    isDefault: Boolean = false,
    format: StyleFormat = StyleFormat.empty,
    regions: Map[TableRegion, StyleFormat] = Map.empty,
    rowBand: Option[Int] = None,
    columnBand: Option[Int] = None,
    gallery: Boolean = false,
    priority: Option[Int] = None,
    hidden: Boolean = false
) extends EditorNode
    with HeadReference:

  /** What the gallery shows: the name, or the key where the style has none. */
  def displayName: String = if name.nonEmpty then name else styleId.value

  /** The format this style gives a region; the whole table is the style's own format. */
  def formatOf(region: TableRegion): StyleFormat =
    if region == TableRegion.WholeTable then format
    else regions.getOrElse(region, StyleFormat.empty)

  /** The styles this one names, and what its formats name: a copy carries them along. */
  def headNodes: Set[NodeId] =
    val styles = (basedOn.iterator ++ next.iterator ++ linked.iterator).map(StyleNode.nodeIdOf)
    val values = (format +: regions.values.toVector).iterator.flatMap(_.values).flatMap {
      case reference: HeadReference => reference.headNodes
      case _                        => Set.empty[NodeId]
    }
    (styles ++ values).toSet - id

/** The descriptor of a style. */
object StyleNode extends NodeType[StyleNode]:

  val typeId: NodeTypeId = NodeTypeId("ember.format.style/1")

  private val prefix = "ember.style."

  /** The node id of the style of this key. */
  def nodeIdOf(style: StyleId): NodeId = NodeId(prefix + style.value)

  /** The key of the style whose node has this id, if it is one. */
  def styleIdOf(id: NodeId): Option[StyleId] =
    if id.value.startsWith(prefix) then StyleId.parse(id.value.substring(prefix.length)) else None

  /** A style of this key, with the node id made from the key. */
  def of(
      styleId: StyleId,
      kind: StyleKind,
      name: String = "",
      basedOn: Option[StyleId] = None,
      next: Option[StyleId] = None,
      linked: Option[StyleId] = None,
      isDefault: Boolean = false,
      format: StyleFormat = StyleFormat.empty,
      regions: Map[TableRegion, StyleFormat] = Map.empty,
      rowBand: Option[Int] = None,
      columnBand: Option[Int] = None,
      gallery: Boolean = false,
      priority: Option[Int] = None,
      hidden: Boolean = false
  ): StyleNode =
    StyleNode(
      nodeIdOf(styleId),
      styleId,
      kind,
      name,
      basedOn,
      next,
      linked,
      isDefault,
      format,
      regions,
      rowBand,
      columnBand,
      gallery,
      priority,
      hidden
    )

  def project(node: EditorNode): Option[StyleNode] = node match
    case style: StyleNode => Some(style)
    case _                => None

  def rekey(node: StyleNode, id: NodeId): StyleNode = node.copy(id = id)

  /** A style stands in the style sheet, under the id made from its key, with bands of one or more,
    * and is not based on itself through any chain: a cycle is a violation (5.3.4). A parent that is
    * not there, or is of another kind, is not: the resolver ignores it and reports it.
    */
  override def validate(node: StyleNode, document: DocumentRead): Vector[Violation] =
    val place = document.parentOf(node.id).flatMap(document.node) match
      case Some(_: StyleSheetNode) => Vector.empty
      case _ => Vector(Violation.reject(node, "A style stands in the style sheet.", document))
    val key =
      if node.id == nodeIdOf(node.styleId) then Vector.empty
      else
        Vector(
          Violation.reject(
            node,
            s"A style's node id is made from its key: `${nodeIdOf(node.styleId).value}`.",
            document
          )
        )
    val bands = (node.rowBand.iterator ++ node.columnBand.iterator).collect {
      case size if size < 1 =>
        Violation.reject(node, s"A band holds one row or column or more: $size.", document)
    }.toVector
    key ++ place ++ bands ++ cycle(node, document)

  private def cycle(node: StyleNode, document: DocumentRead): Vector[Violation] =
    var seen    = Set(node.styleId)
    var current = node.basedOn
    var found   = false
    while current.isDefined && !found do
      val parent = current.get
      if seen(parent) then found = true
      else
        seen += parent
        current = document
          .node(nodeIdOf(parent))
          .collect { case style: StyleNode =>
            style.basedOn
          }
          .flatten
    if found then
      Vector(
        Violation.reject(
          node,
          s"The style `${node.styleId.value}` is based on itself through its parents.",
          document
        )
      )
    else Vector.empty

/** The style sheet: the head part that holds the styles and the document defaults
  * (docs/WORD-LEVEL-PLAN.md, 5.3.4).
  *
  * A document has at most one. Its node id is fixed ([[StyleSheetNode.fixedId]]), so that two
  * documents agree on it and a paste merges styles into the receiving sheet by id (D-WL24).
  *
  * @param defaults
  *   the document defaults: the level under every style (`w:docDefaults`)
  */
final case class StyleSheetNode(
    id: NodeId,
    children: Vector[NodeId],
    defaults: StyleFormat = StyleFormat.empty
) extends ElementNode
    with HeadPartNode
    with HeadReference:

  /** What the defaults name, such as a numbering. */
  def headNodes: Set[NodeId] = defaults.values.iterator.flatMap {
    case reference: HeadReference => reference.headNodes
    case _                        => Set.empty[NodeId]
  }.toSet

/** The descriptor of the style sheet. */
object StyleSheetNode extends ElementNodeType[StyleSheetNode]:

  val typeId: NodeTypeId = NodeTypeId("ember.format.style-sheet/1")

  /** The node id of every style sheet. */
  val fixedId: NodeId = NodeId("ember.format.styles")

  /** A style sheet with these styles, under the fixed id. */
  def of(defaults: StyleFormat, styles: Vector[StyleNode]): StyleSheetNode =
    StyleSheetNode(fixedId, styles.map(_.id), defaults)

  def project(node: EditorNode): Option[StyleSheetNode] = node match
    case sheet: StyleSheetNode => Some(sheet)
    case _                     => None

  def rekey(node: StyleSheetNode, id: NodeId): StyleSheetNode = node.copy(id = id)

  def withChildren(node: StyleSheetNode, children: Vector[NodeId]): StyleSheetNode =
    node.copy(children = children)

  /** The sheet has the fixed id and holds styles and nothing else. */
  override def validate(node: StyleSheetNode, document: DocumentRead): Vector[Violation] =
    val fixed =
      if node.id == fixedId then Vector.empty
      else
        Vector(
          Violation.reject(node, s"The style sheet's node id is `${fixedId.value}`.", document)
        )
    val content = node.children.flatMap(document.node).collect {
      case child if !child.isInstanceOf[StyleNode] =>
        Violation.NodeRejected(node.id, "A style sheet holds styles.", document.pathTo(child.id))
    }
    fixed ++ content

/** The styles of a document and its defaults, as the resolver reads them. A value: two sheets with
  * the same defaults and the same styles in the same order are equal.
  */
final class StyleSheet private (val defaults: StyleFormat, val styles: Vector[StyleNode]):

  // Lazy: a sheet read again only to be compared with the one before builds no map (WL5.6).
  private lazy val byId: Map[StyleId, StyleNode] = styles.map(style => style.styleId -> style).toMap

  /** The style of this key. */
  def style(id: StyleId): Option[StyleNode] = byId.get(id)

  /** Whether a style of this key is there. */
  def contains(id: StyleId): Boolean = byId.contains(id)

  // Lazy as `byId`: the default is asked for every text block the numbering index or a reader
  // walks, and the sheet stays as it is (DX2, D-WL151).
  private lazy val defaultOfKind: Map[StyleKind, StyleNode] =
    styles.filter(_.isDefault).map(style => style.kind -> style).toMap // the last of a kind wins

  /** The style for what names none: of several that claim to be it, the last (17.7.4, `style`). */
  def default(kind: StyleKind): Option[StyleNode] = defaultOfKind.get(kind)

  /** The styles of a kind, in the order of the sheet. */
  def ofKind(kind: StyleKind): Vector[StyleNode] = styles.filter(_.kind == kind)

  override def equals(other: Any): Boolean = other match
    case that: StyleSheet => (this eq that) || defaults == that.defaults && styles == that.styles
    case _                => false

  override def hashCode(): Int = (defaults, styles).hashCode()

  override def toString: String =
    styles.map(_.styleId.value).mkString(s"StyleSheet($defaults; ", ", ", ")")

object StyleSheet:

  /** No defaults, no styles: what a document without a style sheet resolves against. */
  val empty: StyleSheet = new StyleSheet(StyleFormat.empty, Vector.empty)

  def apply(
      defaults: StyleFormat = StyleFormat.empty,
      styles: Vector[StyleNode] = Vector.empty
  ): StyleSheet = new StyleSheet(defaults, styles)

  // The last sheet read, with the nodes it was read from: an edit of the body keeps them, and the
  // same sheet comes back, its index of styles made once (WL5.6).
  @volatile private var lastRead
      : (DocumentRead, StyleSheetNode, Vector[StyleNode], StyleSheet) | Null =
    null

  /** The style sheet in a document's head, or [[empty]] without one. */
  def of(document: DocumentRead): StyleSheet =
    val known = lastRead
    if known != null && (known._1 eq document) then known._4
    else
      nodeOf(document).fold(empty) { sheet =>
        val styles =
          sheet.children.flatMap(document.node).collect { case style: StyleNode => style }
        val same = known != null && (known._2 eq sheet) && known._3.length == styles.length &&
          known._3.lazyZip(styles).forall(_ eq _)
        val read = if same then known._4 else StyleSheet(sheet.defaults, styles)
        lastRead = (document, sheet, styles, read)
        read
      }

  /** The style sheet node of a document's head. */
  def nodeOf(document: DocumentRead): Option[StyleSheetNode] =
    document.headId.flatMap { head =>
      document.node(StyleSheetNode.fixedId).collect {
        case sheet: StyleSheetNode if document.parentOf(sheet.id).contains(head) => sheet
      }
    }
