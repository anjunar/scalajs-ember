package ember.editor.docx

import ember.editor.code.CodeBlockNode
import ember.editor.core.*
import ember.editor.document.{ForeignBlockNode, ForeignInlineNode}
import ember.editor.format.*
import ember.editor.link.LinkNode
import ember.editor.list.{ListItemNode, ListNode}
import ember.editor.richtext.{BreakKind, BreakNode, ThematicBreakNode}

/** The ids of the main part's relationships to links: one per target, the ids the file had where a
  * link still points where it pointed, fresh ones past the largest for the rest.
  */
private[docx] final class LinkIds(existing: Vector[DocxRelationship]):

  private val number = "rId(\\d+)".r

  private var last = existing
    .flatMap(relationship =>
      relationship.id match
        case number(digits) => digits.toIntOption
        case _              => None
    )
    .maxOption
    .getOrElse(0)

  private val byTarget = scala.collection.mutable.LinkedHashMap.from(
    existing.collect {
      case relationship if relationship.external && relationship.kind == Wml.HyperlinkRel =>
        relationship.target -> relationship.id
    }.reverse
  )

  private val added = Vector.newBuilder[DocxRelationship]

  /** A fresh id past every id of the part. */
  def fresh(): String =
    last += 1
    s"rId$last"

  /** The id of the relationship to `url`. */
  def idOf(url: String): String =
    byTarget.getOrElseUpdate(
      url, {
        val id = fresh()
        added += DocxRelationship(id, Wml.HyperlinkRel, url, external = true)
        id
      }
    )

  /** The relationships this writing added. */
  def result: Vector[DocxRelationship] = added.result()

/** One block or run as written, with the wrappers it stands in, outermost first. */
private[docx] final case class Wrapped(element: XElem, wraps: Vector[DocxWrapper])

/** Ember's blocks to the body of a WordprocessingML document (docs/WORD-LEVEL-PLAN.md, appendix B;
  * D-WL132): the mapped values written into the elements the file had, foreign objects written back
  * as they came, wrappers put around what they wrapped.
  */
private[docx] final class BodyWriter(
    document: DocumentRead,
    props: Props,
    sheet: StyleSheet,
    links: LinkIds,
    losses: DocxLoss.Report,
    limits: DocxLimits
):

  private def fragment(text: String): Option[XElem] = XmlTree.parse(text, limits).toOption

  // -------------------------------------------------------------------------------------------
  // Wrappers
  // -------------------------------------------------------------------------------------------

  private val used = scala.collection.mutable.HashSet.empty[String]

  /** `items` with their wrappers around them: adjacent items of one wrapper inside one element. */
  def nest(items: Vector[Wrapped]): Vector[XElem] = nestAt(items, 0)

  private def nestAt(items: Vector[Wrapped], depth: Int): Vector[XElem] =
    val out   = Vector.newBuilder[XElem]
    var index = 0
    while index < items.length do
      val item = items(index)
      if item.wraps.length <= depth then
        out += item.element
        index += 1
      else
        val wrapper = item.wraps(depth)
        var end     = index + 1
        while end < items.length && items(end).wraps.length > depth && items(end)
            .wraps(depth)
            .group == wrapper.group
        do end += 1
        val inner = nestAt(items.slice(index, end), depth + 1)
        out ++= wrap(wrapper, inner)
        index = end
    out.result()

  private def wrap(wrapper: DocxWrapper, content: Vector[XElem]): Vector[XElem] =
    fragment(wrapper.shell) match
      case None        => content
      case Some(shell) =>
        // A group written a second time, after other content came between, is a second element:
        // it does not take the first one's id.
        val again = !used.add(wrapper.group)
        val own   =
          if again && shell.name == Wml.w("sdt") then
            shell.elements.map(child =>
              if child.name == Wml.w("sdtPr") then
                child.copy(children = child.children.filter {
                  case element: XElem => element.name != Wml.w("id")
                  case _              => true
                })
              else child
            )
          else shell.elements
        if shell.name == Wml.w("sdt") then
          Vector(shell.copy(children = own :+ XElem(Wml.w("sdtContent"), children = content)))
        else Vector(shell.copy(children = own ++ content))

  // -------------------------------------------------------------------------------------------
  // Blocks
  // -------------------------------------------------------------------------------------------

  /** The blocks of a story. */
  def blocks(ids: Vector[NodeId]): Vector[XElem] =
    nest(ids.flatMap(document.node).flatMap(block))

  private def blockWraps(format: FormatSet): Vector[DocxWrapper] =
    format
      .get(DocxBlockWrap.propertyId)
      .collect { case wrap: DocxBlockWrap => wrap.wrappers }
      .getOrElse(Vector.empty)

  private def block(node: EditorNode): Vector[Wrapped] = node match
    case foreign: ForeignBlockNode =>
      if foreign.payload.format != "docx" then
        losses.add(DocxLossKind.DroppedContent, s"a foreign object of ${foreign.payload.format}")
        Vector.empty
      else fragment(foreign.payload.content).map(Wrapped(_, blockWraps(foreign.format))).toVector
    case list: ListNode =>
      losses.add(DocxLossKind.DroppedProperty, "the numbering of a list")
      list.children.flatMap(document.node).flatMap(block)
    case item: ListItemNode =>
      item.children.flatMap(document.node).flatMap(block)
    case rule: ThematicBreakNode =>
      val line = Border(
        BorderStyle.Single,
        Length.emu(Length.PerPoint * 3 / 4),
        Color.Auto,
        Length.points(1)
      )
      Vector(
        Wrapped(
          paragraphElement(None, rule.format.properties :+ BorderBottom(line), Vector.empty),
          Vector.empty
        )
      )
    case code: CodeBlockNode =>
      losses.add(DocxLossKind.DroppedProperty, "a code block, written as a paragraph")
      Vector(Wrapped(paragraphElement(None, Vector.empty, inlines(code.children)), Vector.empty))
    case formatted: (ElementNode & FormattedNode) if isTextBlock(formatted) =>
      Vector(Wrapped(paragraph(formatted), blockWraps(formatted.format)))
    case other: ElementNode =>
      losses.add(DocxLossKind.DroppedContent, other.getClass.getSimpleName)
      other.children.flatMap(document.node).flatMap(block)
    case other =>
      losses.add(DocxLossKind.DroppedContent, other.getClass.getSimpleName)
      Vector.empty

  private def isTextBlock(node: EditorNode): Boolean = node match
    case _: ember.editor.richtext.ParagraphNode | _: ember.editor.richtext.HeadingNode => true
    case _                                                                             => false

  private val carriers = Set(DocxParagraphExtras.propertyId, DocxBlockWrap.propertyId)

  /** A paragraph or a heading. */
  def paragraph(node: ElementNode & FormattedNode): XElem =
    val extras = node.format
      .get(DocxParagraphExtras.propertyId)
      .collect { case extras: DocxParagraphExtras =>
        extras.xml
      }
      .flatMap(fragment)
    val style  = ParagraphStyles.namedBy(node, sheet).map(ParagraphStyle(_))
    val values = node.format.properties.filterNot(property =>
      carriers(property.propertyId) || property.propertyId == ParagraphStyle.propertyId
    ) ++ style
    paragraphElement(extras, values, inlines(node.children))

  private def paragraphElement(
      shell: Option[XElem],
      values: Vector[FormatProperty],
      content: Vector[XElem]
  ): XElem =
    val original    = shell.flatMap(_.child(Wml.w("pPr")))
    val (pPr, lost) = props.paragraphProperties(values, original)
    lost.foreach(value => losses.add(DocxLossKind.DroppedProperty, Exports.nameOf(value)))
    XElem(Wml.w("p"), shell.fold(Vector.empty[XAttr])(_.attributes), pPr.toVector ++ content)

  // -------------------------------------------------------------------------------------------
  // Lines
  // -------------------------------------------------------------------------------------------

  /** The content of a text block. */
  def inlines(ids: Vector[NodeId]): Vector[XElem] = nest(items(ids))

  private def wrapsOf(marks: MarkSet): Vector[DocxWrapper] =
    marks
      .get(DocxWrap.markId)
      .collect { case wrap: DocxWrap => wrap.wrappers }
      .getOrElse(Vector.empty)

  private def items(ids: Vector[NodeId]): Vector[Wrapped] =
    ids.flatMap(document.node).flatMap {
      case text: TextNode if text.text.isEmpty => Vector.empty
      case text: TextNode                      =>
        Vector(Wrapped(run(text.marks, textContent(text.text)), wrapsOf(text.marks)))
      case break: BreakNode =>
        val content = break.kind match
          case BreakKind.Soft   => textContent(" ")
          case BreakKind.Hard   => Vector(Field.element("br"))
          case BreakKind.Page   => Vector(Field.element("br", "type" -> "page"))
          case BreakKind.Column => Vector(Field.element("br", "type" -> "column"))
        Vector(Wrapped(run(break.marks, content), wrapsOf(break.marks)))
      case foreign: ForeignInlineNode =>
        if foreign.payload.format != "docx" then
          losses.add(DocxLossKind.DroppedContent, s"a foreign object of ${foreign.payload.format}")
          Vector.empty
        else fragment(foreign.payload.content).map(Wrapped(_, wrapsOf(foreign.marks))).toVector
      case link: LinkNode =>
        val children = items(link.children)
        if children.isEmpty then Vector.empty
        else
          val common = children.map(_.wraps).reduce { (a, b) =>
            a.lazyZip(b).takeWhile((x, y) => x.group == y.group).map(_._1).toVector
          }
          val inner = nest(children.map(item => item.copy(wraps = item.wraps.drop(common.length))))
          // A revision holds runs and no `w:hyperlink`: a link inside one is written as the
          // field Word writes there (F-DX1-5).
          if common.exists(runsOnly) then field(link, inner).map(Wrapped(_, common))
          else Vector(Wrapped(hyperlink(link, inner), common))
      case other: ElementNode =>
        losses.add(DocxLossKind.DroppedContent, other.getClass.getSimpleName)
        items(other.children)
      case other =>
        losses.add(DocxLossKind.DroppedContent, other.getClass.getSimpleName)
        Vector.empty
    }

  /** Wrappers whose content is runs: the revisions of a run (CT_RunTrackChange). */
  private val revisions = Set("ins", "del", "moveFrom", "moveTo").map(Wml.w)

  private def runsOnly(wrapper: DocxWrapper): Boolean =
    fragment(wrapper.shell).exists(shell => revisions(shell.name))

  /** A link as a `HYPERLINK` field around `content`: begin, the instruction, separate, the result,
    * end.
    */
  private def field(link: LinkNode, content: Vector[XElem]): Vector[XElem] =
    def quoted(text: String) = "\"" + text.replace("\"", "\\\"") + "\""
    def char(kind: String)   =
      XElem(Wml.w("r"), children = Vector(Field.element("fldChar", "fldCharType" -> kind)))
    val url         = link.target.url.value
    val target      = if url.startsWith("#") then "\\l " + quoted(url.substring(1)) else quoted(url)
    val tooltip     = link.target.title.fold("")(title => " \\o " + quoted(title))
    val instruction = XElem(
      Wml.w("instrText"),
      Vector(XAttr(XName(Wml.Xml, "space"), "preserve")),
      Vector(XText(s" HYPERLINK $target$tooltip "))
    )
    Vector(char("begin"), XElem(Wml.w("r"), children = Vector(instruction)), char("separate")) ++
      content :+ char("end")

  private def hyperlink(link: LinkNode, content: Vector[XElem]): XElem =
    val url    = link.target.url.value
    val target =
      if url.startsWith("#") then Vector(XAttr(Wml.w("anchor"), url.substring(1)))
      else Vector(XAttr(Wml.r("id"), links.idOf(url)))
    val tooltip = link.target.title.map(title => XAttr(Wml.w("tooltip"), title))
    XElem(Wml.w("hyperlink"), target ++ tooltip :+ XAttr(Wml.w("history"), "1"), content)

  /** Text as WordprocessingML writes it: tabs, the non-breaking and the soft hyphen as elements. */
  def textContent(text: String): Vector[XElem] =
    val out           = Vector.newBuilder[XElem]
    val buffer        = new StringBuilder
    def flush(): Unit =
      if buffer.nonEmpty then
        val value     = buffer.toString
        val preserved = value.head.isWhitespace || value.last.isWhitespace
        out += XElem(
          Wml.w("t"),
          if preserved then Vector(XAttr(XName(Wml.Xml, "space"), "preserve")) else Vector.empty,
          Vector(XText(value))
        )
        buffer.clear()
    text.foreach {
      case '\t' =>
        flush()
        out += Field.element("tab")
      case '‑' =>
        flush()
        out += Field.element("noBreakHyphen")
      case '­' =>
        flush()
        out += Field.element("softHyphen")
      case '\n' =>
        flush()
        out += Field.element("br")
      case char => buffer.append(char)
    }
    flush()
    out.result()

  private val runCarriers = Set(DocxRunExtras.markId, DocxWrap.markId)

  /** A run of `content` with these marks, into the run shell the file had. */
  def run(marks: MarkSet, content: Vector[XElem]): XElem =
    val shell = marks
      .get(DocxRunExtras.markId)
      .collect { case extras: DocxRunExtras => extras.xml }
      .flatMap(fragment)
    val values      = marks.marks.filterNot(mark => runCarriers(mark.markId))
    val (rPr, lost) = props.runProperties(values, shell.flatMap(_.child(Wml.w("rPr"))))
    lost.foreach(value => losses.add(DocxLossKind.DroppedProperty, Exports.nameOf(value)))
    XElem(Wml.w("r"), shell.fold(Vector.empty[XAttr])(_.attributes), rPr.toVector ++ content)

/** Helpers of the export. */
private[docx] object Exports:

  /** The name of a value for the loss report: its wire id, never its content. */
  def nameOf(value: Any): String = value match
    case MarkOff(target)          => s"off: ${target.value}"
    case mark: TextMark           => mark.markId.value
    case property: FormatProperty => property.propertyId.value
    case other                    => other.getClass.getSimpleName
