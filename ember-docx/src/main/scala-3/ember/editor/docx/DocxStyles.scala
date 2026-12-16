package ember.editor.docx

import ember.editor.core.*
import ember.editor.format.*

/** The style part: `w:docDefaults` and the paragraph and character styles to Ember's style sheet,
  * and back (docs/WORD-LEVEL-PLAN.md, appendix B and G.5, DX1 step 4).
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

  /** The kinds DX1 maps. */
  def mapped(kind: StyleKind): Boolean = kind == StyleKind.Paragraph || kind == StyleKind.Character

  private def value(element: XElem, local: String): Option[String] =
    element.child(Wml.w(local)).flatMap(_.attr(Wml.w("val")))

  private def flag(element: XElem, local: String): Boolean =
    element.child(Wml.w(local)).exists(child => Values.onOff(child.attr(Wml.w("val"))))

  def read(root: XElem, props: Props, losses: DocxLoss.Report): Read =
    val styles = root.childrenNamed(Wml.w("style"))
    val ids    = styles.flatMap(_.attr(Wml.w("styleId"))).toSet
    // A heading style takes the key Ember knows it by, so that its paragraphs are headings: Word
    // in German keys "heading 1" as `berschrift1` (D-WL131).
    val renamed = styles.flatMap { style =>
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
    def rename(id: String): String                     = renamed.getOrElse(id, id)
    def styleId(text: Option[String]): Option[StyleId] = text.map(rename).flatMap(StyleId.parse)
    val seen  = scala.collection.mutable.HashSet.empty[String]
    val nodes = styles.flatMap { style =>
      val kind = kindOf(style).filter(mapped)
      val id   = style.attr(Wml.w("styleId")).map(rename)
      (kind, id.flatMap(StyleId.parse)) match
        case (Some(found), Some(key)) if !seen(key.value) =>
          seen += key.value
          val pPr = style.child(Wml.w("pPr"))
          val rPr = style.child(Wml.w("rPr"))
          Some(
            StyleNode.of(
              key,
              found,
              name = value(style, "name").getOrElse(""),
              basedOn = styleId(value(style, "basedOn")),
              next = styleId(value(style, "next")),
              linked = styleId(value(style, "link")),
              isDefault = style.attr(Wml.w("default")).exists(v => Values.onOff(Some(v))),
              format = StyleFormat(
                block = FormatSet.from(
                  props.format(pPr).filterNot(_.propertyId == ParagraphStyle.propertyId)
                ),
                marks = MarkSet.from(props.marks(rPr).filterNot(_.markId == CharacterStyle.markId))
              ),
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
      losses: DocxLoss.Report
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
    val original = shell.toVector.flatMap(_.elements)
    val kept = original.filterNot(child => child.name.namespace == Wml.W && owned(child.name.local))
    val (pPr, lostBlock) =
      props.paragraphProperties(node.format.block.properties, original.find(_.name == Wml.w("pPr")))
    val (rPr, lostMarks) =
      props.runProperties(node.format.marks.marks, original.find(_.name == Wml.w("rPr")))
    (lostBlock ++ lostMarks).foreach(value =>
      losses.add(DocxLossKind.DroppedProperty, Exports.nameOf(value))
    )
    val children = (generated ++ kept ++ pPr ++ rPr).zipWithIndex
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
      losses: DocxLoss.Report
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
            styleElement(style, Some(child), props, losses)
          }
      case other => Some(other)
    }
    val added = sheet.styles.filterNot(style => written(style.styleId.value)).map { style =>
      written += style.styleId.value
      styleElement(style, None, props, losses)
    }
    val (latent, rest) = body.partition {
      case child: XElem => child.name == Wml.w("latentStyles")
      case _            => false
    }
    root.copy(children = defaults.toVector ++ latent ++ rest ++ added)
