package ember.editor.docx

import ember.editor.core.*
import ember.editor.format.*

/** Table, row and cell properties: `w:tblPr`, `w:trPr` and `w:tcPr` to properties, and back
  * (docs/WORD-LEVEL-PLAN.md, appendix B, DX2; D-WL139 to D-WL141). The fields work as those of a
  * paragraph (D-WL132): an element is written back as the file had it while its values are the ones
  * the node still has.
  *
  * What the grid of the table says is no field: `w:gridSpan` and `w:vMerge` of a cell, and
  * `w:gridBefore` and `w:gridAfter` of a row, are read into the shape of the grid and written from
  * it.
  */
private[docx] final class TableProps(props: Props):

  import Field.{element, switch, value}

  /** A measure of `w:w` and `w:type` in twips: of type `dxa`, or without a type. */
  private def twips(e: XElem): Option[Length] =
    if e.attr(Wml.w("type")).forall(_ == "dxa") then e.attr(Wml.w("w")).flatMap(Values.twips)
    else None

  private def twipsElement(local: String, length: Length): XElem =
    element(local, "w" -> Values.twipsText(length), "type" -> "dxa")

  // -------------------------------------------------------------------------------------------
  // Borders and margins, shared by the table and its cells
  // -------------------------------------------------------------------------------------------

  private val aliases = Map("start" -> "left", "end" -> "right")

  private def sideOf(e: XElem): String =
    if e.name.namespace == Wml.W then aliases.getOrElse(e.name.local, e.name.local) else ""

  /** A box of borders: the sides it maps, in the schema's order, and how the property holds them.
    * Sides it does not map (`w:tl2br` of a cell) stay as they were.
    */
  private def borders[P <: FormatProperty](
      name: String,
      key: FormatPropertyType[P],
      sides: Vector[String],
      order: Vector[String],
      make: Map[String, Border] => P,
      sidesOf: P => Map[String, Border]
  ): Field[FormatProperty] =
    new Field[FormatProperty]:
      val local                       = name
      def owns(value: FormatProperty) = value.propertyId == key.propertyId
      def read(e: XElem)              =
        val found = e.elements.foldLeft(Map.empty[String, Border]) { (done, side) =>
          val named = sideOf(side)
          if !sides.contains(named) || done.contains(named) then done
          else props.border(side).fold(done)(border => done.updated(named, border))
        }
        Option.when(found.nonEmpty)(make(found)).toVector
      def write(values: Vector[FormatProperty], original: Option[XElem]) =
        values.flatMap(key.project).headOption.flatMap { property =>
          val stated = sidesOf(property)
          val own    = sides.flatMap(side => stated.get(side).map(props.borderElement(side, _)))
          val kept = original.toVector.flatMap(_.elements).filterNot(e => sides.contains(sideOf(e)))
          val all  = (own ++ kept).sortBy(e =>
            order.indexOf(sideOf(e)) match
              case -1    => order.size
              case index => index
          )
          Option.when(all.nonEmpty)(element(local).copy(children = all))
        }

  /** Margins: the four sides, a side the file leaves out taken from `fill`. */
  private def margins[P <: FormatProperty](
      name: String,
      key: FormatPropertyType[P],
      make: CellSpace => P,
      spaceOf: P => CellSpace,
      fill: CellSpace
  ): Field[FormatProperty] =
    new Field[FormatProperty]:
      val local                       = name
      def owns(value: FormatProperty) = value.propertyId == key.propertyId
      def read(e: XElem)              =
        val found = e.elements.foldLeft(Map.empty[String, Length]) { (done, side) =>
          val named = sideOf(side)
          if done.contains(named) then done
          else twips(side).filterNot(_.isNegative).fold(done)(length => done.updated(named, length))
        }
        val space = CellSpace(
          found.getOrElse("top", fill.top),
          found.getOrElse("left", fill.start),
          found.getOrElse("bottom", fill.bottom),
          found.getOrElse("right", fill.end)
        )
        Option
          .when(Vector("top", "left", "bottom", "right").exists(found.contains))(make(space))
          .toVector
      def write(values: Vector[FormatProperty], original: Option[XElem]) =
        values.flatMap(key.project).headOption.map { property =>
          val space = spaceOf(property)
          element(local).copy(children =
            Vector(
              twipsElement("top", space.top),
              twipsElement("left", space.start),
              twipsElement("bottom", space.bottom),
              twipsElement("right", space.end)
            )
          )
        }

  // -------------------------------------------------------------------------------------------
  // The table
  // -------------------------------------------------------------------------------------------

  private val styleField: Field[FormatProperty] = new Field[FormatProperty]:
    val local                       = "tblStyle"
    def owns(value: FormatProperty) = value.propertyId == TableStyle.propertyId
    def read(e: XElem)              = value(e).flatMap(StyleId.parse).map(TableStyle(_)).toVector
    def write(values: Vector[FormatProperty], original: Option[XElem]) =
      values.flatMap(TableStyle.project).headOption.map(s => element(local, "val" -> s.style.value))

  /** `w:w` of a percentage: fiftieths of a percent, or a number with `%`. */
  private def percent(text: String): Option[Double] =
    val trimmed = text.trim
    (if trimmed.endsWith("%") then trimmed.dropRight(1).trim.toDoubleOption
     else trimmed.toIntOption.map(_ / 50.0))
      .filter(p => !p.isNaN && p >= 0 && p <= 1000)

  private val widthField: Field[FormatProperty] = new Field[FormatProperty]:
    val local                       = "tblW"
    def owns(value: FormatProperty) = value.propertyId == TableWidth.propertyId
    def read(e: XElem)              =
      val w = e.attr(Wml.w("w"))
      (e.attr(Wml.w("type")).getOrElse("dxa") match
        case "auto" => Some(TableMeasure.Auto)
        case "dxa"  => w.flatMap(Values.twips).filterNot(_.isNegative).map(TableMeasure.Fixed(_))
        case "pct"  => w.flatMap(percent).map(TableMeasure.Percent(_))
        case _      => None
      ).map(TableWidth(_)).toVector
    def write(values: Vector[FormatProperty], original: Option[XElem]) =
      values
        .flatMap(TableWidth.project)
        .headOption
        .map(_.width match
          case TableMeasure.Auto          => element(local, "w" -> "0", "type" -> "auto")
          case TableMeasure.Fixed(length) => twipsElement(local, length)
          case TableMeasure.Percent(p)    =>
            element(local, "w" -> math.round(p * 50).toString, "type" -> "pct"))

  private val alignmentField: Field[FormatProperty] = new Field[FormatProperty]:
    val local                       = "jc"
    def owns(value: FormatProperty) = value.propertyId == TableAlignment.propertyId
    def read(e: XElem)              = value(e).collect {
      case "left" | "start" => TableAlignment(TableAlign.Start)
      case "center"         => TableAlignment(TableAlign.Center)
      case "right" | "end"  => TableAlignment(TableAlign.End)
    }.toVector
    def write(values: Vector[FormatProperty], original: Option[XElem]) =
      values.flatMap(TableAlignment.project).headOption.map { alignment =>
        element(
          local,
          "val" -> (alignment.align match
            case TableAlign.Start  => "left"
            case TableAlign.Center => "center"
            case TableAlign.End    => "right")
        )
      }

  private val indentField: Field[FormatProperty] = new Field[FormatProperty]:
    val local                       = "tblInd"
    def owns(value: FormatProperty) = value.propertyId == TableIndent.propertyId
    def read(e: XElem)              = twips(e).map(TableIndent(_)).toVector
    def write(values: Vector[FormatProperty], original: Option[XElem]) =
      values.flatMap(TableIndent.project).headOption.map(i => twipsElement(local, i.length))

  private val tableBordersField: Field[FormatProperty] = borders(
    "tblBorders",
    TableBorders,
    Vector("top", "left", "bottom", "right", "insideH", "insideV"),
    Vector("top", "left", "bottom", "right", "insideH", "insideV"),
    found =>
      TableBorders(
        found.get("top"),
        found.get("bottom"),
        found.get("left"),
        found.get("right"),
        found.get("insideH"),
        found.get("insideV")
      ),
    property =>
      Vector(
        "top"     -> property.top,
        "left"    -> property.start,
        "bottom"  -> property.bottom,
        "right"   -> property.end,
        "insideH" -> property.insideHorizontal,
        "insideV" -> property.insideVertical
      ).collect { case (side, Some(border)) => side -> border }.toMap
  )

  private val layoutField: Field[FormatProperty] = new Field[FormatProperty]:
    val local                       = "tblLayout"
    def owns(value: FormatProperty) = value.propertyId == TableLayout.propertyId
    def read(e: XElem)              = e
      .attr(Wml.w("type"))
      .collect {
        case "fixed"   => TableLayout(TableLayoutKind.Fixed)
        case "autofit" => TableLayout(TableLayoutKind.Auto)
      }
      .toVector
    def write(values: Vector[FormatProperty], original: Option[XElem]) =
      values.flatMap(TableLayout.project).headOption.map { layout =>
        element(
          local,
          "type" -> (if layout.layout == TableLayoutKind.Fixed then "fixed" else "autofit")
        )
      }

  private val tableMarginsField: Field[FormatProperty] = margins(
    "tblCellMar",
    TableCellMargins,
    TableCellMargins(_),
    _.space,
    TableLooks.defaultMargins
  )

  // The bits of `w:val` that a file without the named attributes gives (17.4.56).
  private val lookBits: Vector[(String, Int)] = Vector(
    "firstRow"    -> 0x0020,
    "lastRow"     -> 0x0040,
    "firstColumn" -> 0x0080,
    "lastColumn"  -> 0x0100,
    "noHBand"     -> 0x0200,
    "noVBand"     -> 0x0400
  )

  private val lookField: Field[FormatProperty] = new Field[FormatProperty]:
    val local                       = "tblLook"
    def owns(value: FormatProperty) = value.propertyId == TableStyleOptions.propertyId
    def read(e: XElem)              =
      val named = lookBits.exists((name, _) => e.attr(Wml.w(name)).isDefined)
      val bits  =
        if named then
          lookBits.collect {
            case (name, bit) if e.attr(Wml.w(name)).exists(v => Values.onOff(Some(v))) => bit
          }.sum
        else
          value(e)
            .filter(v => v.nonEmpty && v.length <= 4)
            .flatMap(v => scala.util.Try(Integer.parseInt(v, 16)).toOption)
            .getOrElse(-1)
      Option
        .when(bits >= 0)(
          TableStyleOptions(
            TableLook(
              firstRow = (bits & 0x0020) != 0,
              lastRow = (bits & 0x0040) != 0,
              firstColumn = (bits & 0x0080) != 0,
              lastColumn = (bits & 0x0100) != 0,
              rowBands = (bits & 0x0200) == 0,
              columnBands = (bits & 0x0400) == 0
            )
          )
        )
        .toVector
    def write(values: Vector[FormatProperty], original: Option[XElem]) =
      values.flatMap(TableStyleOptions.project).headOption.map { options =>
        val look = options.look
        val on   = Map(
          "firstRow"    -> look.firstRow,
          "lastRow"     -> look.lastRow,
          "firstColumn" -> look.firstColumn,
          "lastColumn"  -> look.lastColumn,
          "noHBand"     -> !look.rowBands,
          "noVBand"     -> !look.columnBands
        )
        val bits = lookBits.collect { case (name, bit) if on(name) => bit }.sum
        // Both spellings, as Word writes them: the bits for readers of the first edition.
        element(
          local,
          ("val" -> Values.hexText(bits).takeRight(4)) +:
            lookBits.map((name, _) => name -> (if on(name) then "1" else "0"))*
        )
      }

  /** The table properties Ember maps, in the order of CT_TblPrBase. */
  val tableFields: Vector[Field[FormatProperty]] = Vector(
    styleField,
    widthField,
    alignmentField,
    indentField,
    tableBordersField,
    layoutField,
    tableMarginsField,
    lookField
  )

  // -------------------------------------------------------------------------------------------
  // The row
  // -------------------------------------------------------------------------------------------

  private val heightField: Field[FormatProperty] = new Field[FormatProperty]:
    val local                       = "trHeight"
    def owns(value: FormatProperty) = value.propertyId == RowHeight.propertyId
    def read(e: XElem)              =
      // Without a rule the height is a least height, as Word reads it (D-WL140).
      val rule = e.attr(Wml.w("hRule")) match
        case None | Some("atLeast") => Some(HeightRule.AtLeast)
        case Some("exact")          => Some(HeightRule.Exactly)
        case _                      => None
      (for
        found  <- rule
        height <- value(e).flatMap(Values.twips).filterNot(_.isNegative)
      yield RowHeight(height, found)).toVector
    def write(values: Vector[FormatProperty], original: Option[XElem]) =
      values.flatMap(RowHeight.project).headOption.map { height =>
        element(
          local,
          "val"   -> Values.twipsText(height.height),
          "hRule" -> (if height.rule == HeightRule.Exactly then "exact" else "atLeast")
        )
      }

  /** The row properties Ember maps. */
  val rowFields: Vector[Field[FormatProperty]] = Vector(
    switch("cantSplit", RowKeepTogether, RowKeepTogether(_), _.on),
    heightField,
    switch("tblHeader", RepeatHeaderRow, RepeatHeaderRow(_), _.on)
  )

  // -------------------------------------------------------------------------------------------
  // The cell
  // -------------------------------------------------------------------------------------------

  private val cellBordersField: Field[FormatProperty] = borders(
    "tcBorders",
    CellBorders,
    Vector("top", "left", "bottom", "right"),
    Vector("top", "left", "bottom", "right", "insideH", "insideV", "tl2br", "tr2bl"),
    found =>
      CellBorders(found.get("top"), found.get("bottom"), found.get("left"), found.get("right")),
    property =>
      Vector(
        "top"    -> property.top,
        "left"   -> property.start,
        "bottom" -> property.bottom,
        "right"  -> property.end
      ).collect { case (side, Some(border)) => side -> border }.toMap
  )

  private val cellShadingField: Field[FormatProperty] = new Field[FormatProperty]:
    val local                       = "shd"
    def owns(value: FormatProperty) = value.propertyId == CellShading.propertyId
    def read(e: XElem)              =
      value(e) match
        case Some("clear") | Some("nil") | None =>
          props
            .color(
              e.attr(Wml.w("fill")),
              e.attr(Wml.w("themeFill")),
              e.attr(Wml.w("themeFillTint")),
              e.attr(Wml.w("themeFillShade"))
            )
            .map(CellShading(_))
            .toVector
        case _ => Vector.empty
    def write(values: Vector[FormatProperty], original: Option[XElem]) =
      values.flatMap(CellShading.project).headOption.map { shading =>
        element(
          local,
          (Vector("val" -> "clear", "color" -> "auto") ++
            props.colorAttributes(shading.fill, "fill"))*
        )
      }

  private val verticalField: Field[FormatProperty] = new Field[FormatProperty]:
    val local                       = "vAlign"
    def owns(value: FormatProperty) = value.propertyId == CellVerticalAlignment.propertyId
    def read(e: XElem)              = value(e).collect {
      case "top"    => CellVerticalAlignment(VerticalAlign.Top)
      case "center" => CellVerticalAlignment(VerticalAlign.Center)
      case "bottom" => CellVerticalAlignment(VerticalAlign.Bottom)
    }.toVector
    def write(values: Vector[FormatProperty], original: Option[XElem]) =
      values.flatMap(CellVerticalAlignment.project).headOption.map { alignment =>
        element(local, "val" -> Values.camel(alignment.align.toString))
      }

  /** The cell properties Ember maps; a side of the cell's margins that the file leaves out is the
    * table's (D-WL141).
    */
  def cellFields(tableMargins: CellSpace): Vector[Field[FormatProperty]] = Vector(
    cellBordersField,
    cellShadingField,
    margins("tcMar", CellMargins, CellMargins(_), _.space, tableMargins),
    verticalField
  )

  // -------------------------------------------------------------------------------------------
  // Reading and writing a property element
  // -------------------------------------------------------------------------------------------

  /** The properties `container` gives, and what an extras carrier keeps of it: the elements no
    * field writes back as they are, without the ones in `shape`, which the grid gives.
    */
  def read(
      container: Option[XElem],
      fields: Vector[Field[FormatProperty]],
      order: Map[String, Int],
      shape: Set[String]
  ): (Vector[FormatProperty], Option[XElem]) =
    val values = Props.values(container, fields)
    val rest   = container.map { found =>
      val residue = Props.residue(found, fields, order)
      residue.copy(children = residue.children.filter {
        case child: XElem => !(child.name.namespace == Wml.W && shape(child.name.local))
        case _            => true
      })
    }
    (values, rest.filterNot(Props.isEmpty))

  /** The property element for `values`, merged with the one the file had, with the elements the
    * grid gives (`shape`) put in. Returns it, `None` for an empty one, and the values no field
    * owns.
    */
  def write(
      local: String,
      values: Vector[FormatProperty],
      original: Option[XElem],
      fields: Vector[Field[FormatProperty]],
      order: Map[String, Int],
      shape: Vector[XElem]
  ): (Option[XElem], Vector[FormatProperty]) =
    val (children, unowned) =
      Field.merge(original.toVector.flatMap(_.elements), values, fields, order)
    val shell = original.getOrElse(element(local))
    val all   = Props.sorted(children ++ shape, order).collect { case e: XElem => e }
    (Option.when(all.nonEmpty || shell.attributes.nonEmpty)(shell.copy(children = all)), unowned)

private[docx] object TableProps:

  /** CT_TblPr: the order of a table's properties. */
  val tableOrder: Map[String, Int] = Props.ranks(
    "tblStyle tblpPr tblOverlap bidiVisual tblStyleRowBandSize tblStyleColBandSize tblW jc " +
      "tblCellSpacing tblInd tblBorders shd tblLayout tblCellMar tblLook tblCaption tblDescription " +
      "tblPrChange"
  )

  /** CT_TrPr: the order Word writes a row's properties in; the schema takes any. */
  val rowOrder: Map[String, Int] = Props.ranks(
    "cnfStyle divId gridBefore gridAfter wBefore wAfter cantSplit trHeight tblHeader tblCellSpacing " +
      "jc hidden ins del trPrChange"
  )

  /** CT_TcPr: the order of a cell's properties. */
  val cellOrder: Map[String, Int] = Props.ranks(
    "cnfStyle tcW gridSpan hMerge vMerge tcBorders shd noWrap tcMar textDirection tcFitText vAlign " +
      "hideMark headers cellIns cellDel cellMerge tcPrChange"
  )

  /** What the grid gives of a row's and a cell's properties. */
  val rowShape: Set[String]  = Set("gridBefore", "gridAfter")
  val cellShape: Set[String] = Set("gridSpan", "vMerge")
