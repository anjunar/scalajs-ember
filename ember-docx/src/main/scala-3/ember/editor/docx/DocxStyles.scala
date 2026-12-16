package ember.editor.docx

import ember.editor.core.*
import ember.editor.format.*

/** The style part: `w:docDefaults` and the paragraph, character and table styles to Ember's style
  * sheet, and back (docs/WORD-LEVEL-PLAN.md, appendix B and G.5, DX1 step 4, DX2 step 1). A table
  * style gives paragraphs, runs, cells, rows and the table, for the whole table and for each of its
  * regions (`w:tblStylePr`, D-WL144).
  *
  * The part itself is kept as a residue: the latent styles and the styles of the kinds Ember does
  * not map stay as they are, and a mapped style keeps there what Ember does not model of it (its
  * aliases, `w:locked`, its unknown properties), so that the export writes the sheet's values into
  * the style the file had.
  */
private[docx] object DocxStyles:

  final case class Read(
      sheet: StyleSheetNode,
      styles: Vector[StyleNode],
      residue: XElem,
      renamed: Map[String, String]
  )

  private val headingName = "heading ([1-9])".r

  def kindOf(style: XElem): Option[StyleKind] =
    style.attr(Wml.w("type")).getOrElse("paragraph") match
      case "paragraph" => Some(StyleKind.Paragraph)
      case "character" => Some(StyleKind.Character)
      case "table"     => Some(StyleKind.Table)
      case "numbering" => Some(StyleKind.Numbering)
      case _           => None

  /** The kinds the import maps: numbering styles are DX2's next step. */
  def mapped(kind: StyleKind): Boolean = kind != StyleKind.Numbering

  /** The regions of a table style by their `w:type`, in the order of `ST_TblStyleOverrideType`. The
    * whole table is the style's own format; a `w:tblStylePr` of that type is kept and not shown
    * (D-WL144).
    */
  private val regionTypes: Vector[(String, TableRegion)] = Vector(
    "firstRow"  -> TableRegion.FirstRow,
    "lastRow"   -> TableRegion.LastRow,
    "firstCol"  -> TableRegion.FirstColumn,
    "lastCol"   -> TableRegion.LastColumn,
    "band1Vert" -> TableRegion.Band1Vertical,
    "band2Vert" -> TableRegion.Band2Vertical,
    "band1Horz" -> TableRegion.Band1Horizontal,
    "band2Horz" -> TableRegion.Band2Horizontal,
    "neCell"    -> TableRegion.NorthEast,
    "nwCell"    -> TableRegion.NorthWest,
    "seCell"    -> TableRegion.SouthEast,
    "swCell"    -> TableRegion.SouthWest
  )

  private val regionOf: Map[String, TableRegion] = regionTypes.toMap
  private val typeOf: Map[TableRegion, String]   = regionTypes.map(_.swap).toMap

  /** The band sizes a table style's `w:tblPr` holds: the style's `rowBand` and `columnBand`. */
  private val bandShape = Set("tblStyleRowBandSize", "tblStyleColBandSize")

  private def bandSize(tblPr: Option[XElem], local: String): Option[Int] =
    tblPr.flatMap(value(_, local)).flatMap(Values.int).filter(_ >= 1)

  /** The cell margins a table style's cells fill a side from: its own, or Word's. */
  private def marginsOf(table: FormatSet): CellSpace =
    table.get(TableCellMargins).map(_.space).getOrElse(TableLooks.defaultMargins)

  /** What a style, or a region of a table style, gives: the five sets of `StyleFormat`. */
  private def formatOf(
      holder: XElem,
      props: Props,
      tables: TableProps,
      margins: Option[CellSpace]
  ): StyleFormat =
    val (table, _) = tables.read(
      holder.child(Wml.w("tblPr")),
      tables.tableFields,
      TableProps.tableOrder,
      bandShape
    )
    val tableSet = FormatSet.from(table)
    val (row, _) =
      tables.read(holder.child(Wml.w("trPr")), tables.rowFields, TableProps.rowOrder, Set.empty)
    val (cell, _) = tables.read(
      holder.child(Wml.w("tcPr")),
      tables.cellFields(margins.getOrElse(marginsOf(tableSet))),
      TableProps.cellOrder,
      Set.empty
    )
    StyleFormat(
      block = FormatSet.from(
        props
          .format(holder.child(Wml.w("pPr")))
          .filterNot(_.propertyId == ParagraphStyle.propertyId)
      ),
      marks = MarkSet.from(
        props.marks(holder.child(Wml.w("rPr"))).filterNot(_.markId == CharacterStyle.markId)
      ),
      cell = FormatSet.from(cell),
      row = FormatSet.from(row),
      table = tableSet
    )

  private def value(element: XElem, local: String): Option[String] =
    element.child(Wml.w(local)).flatMap(_.attr(Wml.w("val")))

  private def flag(element: XElem, local: String): Boolean =
    element.child(Wml.w(local)).exists(child => Values.onOff(child.attr(Wml.w("val"))))

  /** The styles whose key Ember changes: a heading style takes the key Ember knows it by, so that
    * its paragraphs are headings. Word in German keys "heading 1" as `berschrift1` (D-WL131).
    */
  def renamesOf(root: XElem): Map[String, String] =
    val styles = root.childrenNamed(Wml.w("style"))
    val ids    = styles.flatMap(_.attr(Wml.w("styleId"))).toSet
    styles.flatMap { style =>
      for
        kind  <- kindOf(style) if kind == StyleKind.Paragraph
        id    <- style.attr(Wml.w("styleId"))
        name  <- value(style, "name")
        level <- Ascii.lower(name.trim) match
          case headingName(digit) => Some(digit)
          case _                  => None
        wanted = s"Heading$level" if wanted != id && !ids.contains(wanted)
      yield id -> wanted
    }.toMap

  /** The style part as Ember's style sheet.
    *
    * @param numbering
    *   the numbering that a paragraph style's `w:numPr` gives ([[DocxNumbering.Uses]])
    */
  def read(
      root: XElem,
      props: Props,
      losses: DocxLoss.Report,
      numbering: (StyleId, XElem) => Option[Numbering] = (_, _) => None
  ): Read =
    val styles                                         = root.childrenNamed(Wml.w("style"))
    val renamed                                        = renamesOf(root)
    def rename(id: String): String                     = renamed.getOrElse(id, id)
    def styleId(text: Option[String]): Option[StyleId] = text.map(rename).flatMap(StyleId.parse)
    val seen   = scala.collection.mutable.HashSet.empty[String]
    val tables = new TableProps(props)
    val nodes  = styles.flatMap { style =>
      val kind = kindOf(style).filter(mapped)
      val id   = style.attr(Wml.w("styleId")).map(rename)
      (kind, id.flatMap(StyleId.parse)) match
        case (Some(found), Some(key)) if !seen(key.value) =>
          seen += key.value
          val read     = formatOf(style, props, tables, None)
          val numbered =
            if found != StyleKind.Paragraph then None
            else
              style
                .child(Wml.w("pPr"))
                .flatMap(_.child(Wml.w("numPr")))
                .flatMap(numbering(key, _))
          val own = read.copy(block = numbered.fold(read.block)(read.block + _))
          // A region fills a side of its cells' margins from the style's (D-WL144).
          val regions =
            if found != StyleKind.Table then Map.empty[TableRegion, StyleFormat]
            else
              val firsts = style
                .childrenNamed(Wml.w("tblStylePr"))
                .flatMap(element => element.attr(Wml.w("type")).map(_ -> element))
                .distinctBy(_._1)
              firsts.foreach { (kind, _) =>
                if !regionOf.contains(kind) then
                  losses.add(DocxLossKind.PreservedOnly, s"w:tblStylePr ($kind)")
              }
              firsts.flatMap { (kind, element) =>
                regionOf
                  .get(kind)
                  .map(_ -> formatOf(element, props, tables, Some(marginsOf(own.table))))
              }.toMap
          val tblPr = style.child(Wml.w("tblPr"))
          Some(
            StyleNode.of(
              key,
              found,
              name = value(style, "name").getOrElse(""),
              basedOn = styleId(value(style, "basedOn")),
              next = styleId(value(style, "next")),
              linked = styleId(value(style, "link")),
              isDefault = style.attr(Wml.w("default")).exists(v => Values.onOff(Some(v))),
              format =
                if found == StyleKind.Table then own else StyleFormat(own.block, own.marks),
              regions = regions,
              rowBand = Option
                .when(found == StyleKind.Table)(bandSize(tblPr, "tblStyleRowBandSize"))
                .flatten,
              columnBand = Option
                .when(found == StyleKind.Table)(bandSize(tblPr, "tblStyleColBandSize"))
                .flatten,
              gallery = flag(style, "qFormat"),
              priority = value(style, "uiPriority").flatMap(Values.int),
              hidden = flag(style, "semiHidden")
            )
          )
        case (Some(_), Some(key)) =>
          losses.add(DocxLossKind.BrokenReference, "w:style (a second style of one key)")
          None
        case (Some(_), None) =>
          losses.add(DocxLossKind.BrokenReference, "w:style (no key)")
          None
        case _ => None
    }
    val defaults = root.child(Wml.w("docDefaults")).fold(StyleFormat.empty) { defaults =>
      val pPr = defaults.child(Wml.w("pPrDefault")).flatMap(_.child(Wml.w("pPr")))
      val rPr = defaults.child(Wml.w("rPrDefault")).flatMap(_.child(Wml.w("rPr")))
      StyleFormat(block = FormatSet.from(props.format(pPr)), marks = MarkSet.from(props.marks(rPr)))
    }
    val residue = root.copy(children = root.children.map {
      case style: XElem if style.name == Wml.w("style") => renameIn(style, rename)
      case other                                        => other
    })
    Read(StyleSheetNode.of(defaults, nodes), nodes, residue, renamed)

  private val references = Set("basedOn", "next", "link")

  private def renameIn(style: XElem, rename: String => String): XElem =
    val id     = style.attr(Wml.w("styleId")).map(rename)
    val withId = id.fold(style)(value => style.withAttribute(Wml.w("styleId"), value))
    withId.copy(children = withId.children.flatMap {
      case child: XElem if child.name == Wml.w("rsid")                                   => None
      case child: XElem if child.name.namespace == Wml.W && references(child.name.local) =>
        Some(
          child
            .attr(Wml.w("val"))
            .fold(child)(value => child.withAttribute(Wml.w("val"), rename(value)))
        )
      case other => Some(other)
    })

  // -------------------------------------------------------------------------------------------
  // Writing
  // -------------------------------------------------------------------------------------------

  private val order: Map[String, Int] =
    ("name aliases basedOn next link autoRedefine hidden uiPriority semiHidden unhideWhenUsed " +
      "qFormat locked personal personalCompose personalReply rsid pPr rPr tblPr trPr tcPr tblStylePr")
      .split(" ")
      .zipWithIndex
      .toMap

  private val owned = Set(
    "name",
    "basedOn",
    "next",
    "link",
    "uiPriority",
    "semiHidden",
    "qFormat",
    "pPr",
    "rPr",
    "rsid"
  )

  /** What a table style owns besides: its table, row and cell properties and its regions. */
  private val ownedByTables = Set("tblPr", "trPr", "tcPr", "tblStylePr")

  /** CT_TblStylePr: the order of a region's properties. */
  private val regionOrder: Map[String, Int] = Props.ranks("pPr rPr tblPr trPr tcPr")

  private def kindName(kind: StyleKind): String = kind match
    case StyleKind.Paragraph => "paragraph"
    case StyleKind.Character => "character"
    case StyleKind.Table     => "table"
    case StyleKind.Numbering => "numbering"

  /** The style element of `node`, into the one the file had. */
  def styleElement(
      node: StyleNode,
      shell: Option[XElem],
      props: Props,
      losses: DocxLoss.Report,
      numbering: DocxNumbering.Writer
  ): XElem =
    def own(local: String, value: String): XElem = Field.element(local, "val" -> value)
    val generated                                = Vector(
      Option.when(node.name.nonEmpty)(own("name", node.name)),
      node.basedOn.map(id => own("basedOn", id.value)),
      node.next.map(id => own("next", id.value)),
      node.linked.map(id => own("link", id.value)),
      node.priority.map(value => own("uiPriority", value.toString)),
      Option.when(node.hidden)(Field.element("semiHidden")),
      Option.when(node.gallery)(Field.element("qFormat"))
    ).flatten
    val original = withNumbering(node, shell.toVector.flatMap(_.elements), numbering, losses)
    val table    = node.kind == StyleKind.Table
    val kept     = original.filterNot(child =>
      child.name.namespace == Wml.W &&
        (owned(child.name.local) || (table && ownedByTables(child.name.local)))
    )
    val tables = new TableProps(props)
    val parts  =
      if table then tableParts(node, original, props, tables, losses)
      else formatParts(withoutNumbering(node.format), original, None, props, tables, None, losses)
    val children = (generated ++ kept ++ parts).zipWithIndex
      .sortBy { (child, index) =>
        val rank = if child.name.namespace == Wml.W then
          order.getOrElse(child.name.local, order.size)
        else order.size
        (rank, index)
      }
      .map(_._1)
    val attributes =
      Vector(XAttr(Wml.w("type"), kindName(node.kind))) ++
        Option.when(node.isDefault)(XAttr(Wml.w("default"), "1")) ++
        Vector(XAttr(Wml.w("styleId"), node.styleId.value)) ++
        shell.toVector
          .flatMap(_.attributes)
          .filterNot(attribute =>
            attribute.name == Wml.w("type") || attribute.name == Wml.w(
              "default"
            ) || attribute.name == Wml.w("styleId")
          )
    XElem(Wml.w("style"), attributes, children)

  private def withoutNumbering(format: StyleFormat): StyleFormat =
    format.copy(block = format.block - Numbering.propertyId)

  /** The elements of a style with the `w:numPr` of its numbering in its `w:pPr`: a paragraph
    * style's, through the numbering part (DocxNumbering).
    */
  private def withNumbering(
      node: StyleNode,
      original: Vector[XElem],
      numbering: DocxNumbering.Writer,
      losses: DocxLoss.Report
  ): Vector[XElem] =
    val numbered = node.format.block.get(Numbering)
    if node.kind != StyleKind.Paragraph then
      numbered.foreach(value => losses.add(DocxLossKind.DroppedProperty, Exports.nameOf(value)))
      original
    else
      val pPr     = original.find(_.name == Wml.w("pPr"))
      val carrier = pPr.flatMap(_.child(Wml.w("numPr")))
      val numPr   = numbering.style(node.styleId, numbered, carrier)
      if numPr == carrier then original
      else
        val shell = pPr.getOrElse(Field.element("pPr"))
        val inner = shell.children.filter {
          case child: XElem => child.name != Wml.w("numPr")
          case _            => true
        } ++ numPr
        val changed = shell.copy(children = inner)
        if pPr.isDefined then
          original.map(child => if child.name == Wml.w("pPr") then changed else child)
        else original :+ changed

  /** The property elements of `format` into the ones `original` holds: `w:pPr` and `w:rPr`, and for
    * a table style (`bands` given) `w:tblPr`, `w:trPr` and `w:tcPr` with the bands put into the
    * first.
    */
  private def formatParts(
      format: StyleFormat,
      original: Vector[XElem],
      bands: Option[Vector[XElem]],
      props: Props,
      tables: TableProps,
      margins: Option[CellSpace],
      losses: DocxLoss.Report
  ): Vector[XElem] =
    def find(local: String) = original.find(_.name == Wml.w(local))
    val (pPr, lostBlock)    = props.paragraphProperties(format.block.properties, find("pPr"))
    val (rPr, lostMarks)    = props.runProperties(format.marks.marks, find("rPr"))
    (lostBlock ++ lostMarks).foreach(value =>
      losses.add(DocxLossKind.DroppedProperty, Exports.nameOf(value))
    )
    val tableParts = bands match
      case None        => Vector.empty
      case Some(bands) =>
        val withoutBands = find("tblPr").map(tblPr =>
          tblPr.copy(children = tblPr.children.filter {
            case child: XElem => !(child.name.namespace == Wml.W && bandShape(child.name.local))
            case _            => true
          })
        )
        val (tblPr, lostTable) = tables.write(
          "tblPr",
          format.table.properties,
          withoutBands,
          tables.tableFields,
          TableProps.tableOrder,
          bands
        )
        val (trPr, lostRow) = tables.write(
          "trPr",
          format.row.properties,
          find("trPr"),
          tables.rowFields,
          TableProps.rowOrder,
          Vector.empty
        )
        val (tcPr, lostCell) = tables.write(
          "tcPr",
          format.cell.properties,
          find("tcPr"),
          tables.cellFields(margins.getOrElse(marginsOf(format.table))),
          TableProps.cellOrder,
          Vector.empty
        )
        (lostTable ++ lostRow ++ lostCell).foreach(value =>
          losses.add(DocxLossKind.DroppedProperty, Exports.nameOf(value))
        )
        tblPr.toVector ++ trPr ++ tcPr
    pPr.toVector ++ rPr ++ tableParts

  /** A table style's properties and regions, into the elements the file had: a region the style no
    * longer has is left out, one of a type Ember does not map is kept, new ones follow in the
    * schema's order.
    */
  private def tableParts(
      node: StyleNode,
      original: Vector[XElem],
      props: Props,
      tables: TableProps,
      losses: DocxLoss.Report
  ): Vector[XElem] =
    def band(local: String, size: Option[Int]) =
      size.map(value => Field.element(local, "val" -> value.toString))
    val bands = band("tblStyleRowBandSize", node.rowBand).toVector ++
      band("tblStyleColBandSize", node.columnBand)
    val own     = formatParts(node.format, original, Some(bands), props, tables, None, losses)
    val margins = Some(marginsOf(node.format.table))
    val written = scala.collection.mutable.HashSet.empty[TableRegion]
    def region(kind: TableRegion, shell: Option[XElem]): XElem =
      written += kind
      val inner   = shell.toVector.flatMap(_.elements)
      val unknown = inner.filterNot(child =>
        child.name.namespace == Wml.W && regionOrder.contains(child.name.local)
      )
      val parts =
        formatParts(node.formatOf(kind), inner, Some(Vector.empty), props, tables, margins, losses)
      val attributes = shell.fold(Vector(XAttr(Wml.w("type"), typeOf(kind))))(_.attributes)
      XElem(
        Wml.w("tblStylePr"),
        attributes,
        Props.sorted(parts ++ unknown, regionOrder).collect { case e: XElem => e }
      )
    val fromFile = original.filter(_.name == Wml.w("tblStylePr")).flatMap { element =>
      element.attr(Wml.w("type")).flatMap(regionOf.get) match
        case Some(kind) if !written(kind) =>
          Option.when(node.regions.contains(kind))(region(kind, Some(element)))
        case Some(_) => None
        case None    => Some(element)
    }
    val added = regionTypes.collect {
      case (_, kind) if node.regions.contains(kind) && !written(kind) => region(kind, None)
    }
    own ++ fromFile ++ added

  /** `w:docDefaults` for `defaults`, into the one the file had. */
  def defaultsElement(
      defaults: StyleFormat,
      shell: Option[XElem],
      props: Props,
      losses: DocxLoss.Report
  ): Option[XElem] =
    def inner(holder: String, local: String) =
      shell.flatMap(_.child(Wml.w(holder))).flatMap(_.child(Wml.w(local)))
    val (pPr, lostBlock) =
      props.paragraphProperties(defaults.block.properties, inner("pPrDefault", "pPr"))
    val (rPr, lostMarks) = props.runProperties(defaults.marks.marks, inner("rPrDefault", "rPr"))
    (lostBlock ++ lostMarks).foreach(value =>
      losses.add(DocxLossKind.DroppedProperty, Exports.nameOf(value))
    )
    val children = Vector(
      rPr.map(value => Field.element("rPrDefault").copy(children = Vector(value))),
      pPr.map(value => Field.element("pPrDefault").copy(children = Vector(value)))
    ).flatten
    Option.when(children.nonEmpty || shell.isDefined)(
      shell.getOrElse(Field.element("docDefaults")).copy(children = children)
    )

  /** The style part for a sheet, into the residue of the one the file had. */
  def write(
      sheet: StyleSheet,
      residue: Option[XElem],
      props: Props,
      losses: DocxLoss.Report,
      numbering: DocxNumbering.Writer
  ): XElem =
    val root     = residue.getOrElse(XElem(Wml.w("styles"), declared = Vector("w" -> Wml.W)))
    val byId     = sheet.styles.map(style => style.styleId.value -> style).toMap
    val written  = scala.collection.mutable.HashSet.empty[String]
    val defaults = defaultsElement(sheet.defaults, root.child(Wml.w("docDefaults")), props, losses)
    val body     = root.children.flatMap {
      case child: XElem if child.name == Wml.w("docDefaults")                           => None
      case child: XElem if child.name == Wml.w("style") && kindOf(child).exists(mapped) =>
        child
          .attr(Wml.w("styleId"))
          .flatMap(byId.get)
          .filterNot(style => written(style.styleId.value))
          .map { style =>
            written += style.styleId.value
            styleElement(style, Some(child), props, losses, numbering)
          }
      case other => Some(other)
    }
    val added = sheet.styles.filterNot(style => written(style.styleId.value)).map { style =>
      written += style.styleId.value
      styleElement(style, None, props, losses, numbering)
    }
    val (latent, rest) = body.partition {
      case child: XElem => child.name == Wml.w("latentStyles")
      case _            => false
    }
    root.copy(children = defaults.toVector ++ latent ++ rest ++ added)
