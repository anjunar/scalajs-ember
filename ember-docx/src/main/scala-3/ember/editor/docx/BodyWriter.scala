package ember.editor.docx

import ember.editor.code.CodeBlockNode
import ember.editor.core.*
import ember.editor.document.{ForeignBlockNode, ForeignInlineNode}
import ember.editor.field.{FieldContext, FieldKind, FieldNode, FieldValues, TocEntries, TocNode}
import ember.editor.image.ImageNode
import ember.editor.format.*
import ember.editor.link.LinkNode
import ember.editor.list.{ListItemNode, ListKind, ListNode, ListNumbering, ListNumberings}
import ember.editor.note.NoteNode
import ember.editor.review.{ReviewMarks, ReviewProperties}
import ember.editor.richtext.{BreakKind, BreakNode, ParagraphNode, ThematicBreakNode}
import ember.editor.section.{Floating, SectionNode, TextBoxNode}
import ember.editor.table.{ColumnAlignment, ColumnSpan, CoveredType, RowSpan, TableCellNode, TableGrid, TableNode, Tables}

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

  /** A new relationship to a part of the package, `target` relative to the main part. */
  def internal(kind: String, target: String): String =
    val id = fresh()
    added += DocxRelationship(id, kind, target)
    id

  /** The relationships this writing added. */
  def result: Vector[DocxRelationship] = added.result()

/** Where a block of a list item stands: its list's definition and depth, whether it shows the
  * item's label, and where the list starts its counter again.
  */
private[docx] final case class Listed(
    definition: NumberingId,
    level: Int,
    restart: Option[Int],
    labelled: Boolean
)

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
    limits: DocxLimits,
    numbering: DocxNumbering.Writer,
    pictures: Option[PictureWriter] = None,
    breaks: Map[NodeId, XElem] = Map.empty,
    bookmarks: Option[DocxBookmarks] = None,
    fieldContext: FieldContext = FieldContext.flow,
    notes: Option[DocxNotes.Sink] = None,
    review: Option[ReviewWriter] = None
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
      case None => content
      // A revision the export makes: under a number of its own (DX4).
      case Some(shell) if ReviewWriter.isRevision(wrapper) && review.isDefined =>
        Vector(review.get.revision(shell, content))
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

  /** The blocks of a story. A section break leaves the `w:sectPr` of the section it ends, `breaks`
    * gives it, in the paragraph before it (DX3); it stands in the wrappers of the block before it,
    * so that a content control around both stays one.
    */
  def blocks(ids: Vector[NodeId]): Vector[XElem] =
    val nodes   = ids.flatMap(document.node)
    val written = nodes.map {
      case _: SectionNode => Vector.empty[Wrapped]
      case node           => block(node)
    }
    // A table of contents stands in the wrappers the blocks on both sides of it share: the import
    // keeps none of its own (D-WL186), and the wrapper it stood in stays one.
    def after(from: Int): Vector[DocxWrapper] =
      (from until nodes.length).iterator
        .map(written)
        .find(_.nonEmpty)
        .fold(Vector.empty)(_.head.wraps)
    def before(at: Int): Vector[DocxWrapper] =
      (at - 1 to 0 by -1).iterator.map(written).find(_.nonEmpty).fold(Vector.empty)(_.last.wraps)
    val placed = nodes.indices.map { at =>
      nodes(at) match
        case _: TocNode =>
          val shared = before(at).zip(after(at + 1)).takeWhile(_ == _).map(_._1)
          written(at).map(item => if item.wraps.isEmpty then item.copy(wraps = shared) else item)
        case _ => written(at)
    }
    val items = Vector.newBuilder[Wrapped]
    var wraps = Vector.empty[DocxWrapper]
    nodes.indices.foreach { at =>
      nodes(at) match
        case marker: SectionNode =>
          items += Wrapped(
            XElem(DocxSections.Break, children = breaks.get(marker.id).toVector),
            wraps
          )
        case _ =>
          placed(at).lastOption.foreach(last => wraps = last.wraps)
          items ++= placed(at)
    }
    DocxSections.attach(nest(items.result()))

  private def blockWraps(format: FormatSet): Vector[DocxWrapper] =
    format
      .get(DocxBlockWrap.propertyId)
      .collect { case wrap: DocxBlockWrap => wrap.wrappers }
      .getOrElse(Vector.empty)

  /** A block; `align` is the alignment of the column it stands in, for a paragraph that names none
    * (D-WL143).
    */
  private def block(node: EditorNode, align: Option[Align] = None): Vector[Wrapped] = node match
    case foreign: ForeignBlockNode =>
      if foreign.payload.format != "docx" then
        losses.add(DocxLossKind.DroppedContent, s"a foreign object of ${foreign.payload.format}")
        Vector.empty
      else fragment(foreign.payload.content).map(Wrapped(_, blockWraps(foreign.format))).toVector
    case list: ListNode =>
      listBlocks(list, align)
    case item: ListItemNode =>
      item.children.flatMap(document.node).flatMap(block(_))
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
    case table: TableNode =>
      Vector(Wrapped(tableElement(table), blockWraps(table.format)))
    case toc: TocNode =>
      tocParagraphs(toc).map(Wrapped(_, Vector.empty))
    case formatted: (ElementNode & FormattedNode) if isTextBlock(formatted) =>
      Vector(Wrapped(paragraph(formatted, align), blockWraps(formatted.format)))
    case other: ElementNode =>
      losses.add(DocxLossKind.DroppedContent, other.getClass.getSimpleName)
      other.children.flatMap(document.node).flatMap(block(_))
    case other =>
      losses.add(DocxLossKind.DroppedContent, other.getClass.getSimpleName)
      Vector.empty

  /** A list as Word's numbered paragraphs (5.4): the first block of each item numbered by the
    * list's definition at the list's depth, the others indented like it. A list that does not go on
    * counting says where it starts where Word would count otherwise (D-WL149), and where its first
    * paragraph came from one that started the counter again at the list's start (D-WL151).
    */
  private def listBlocks(list: ListNode, align: Option[Align]): Vector[Wrapped] =
    val (own, depth) = ListNumberings.definitionOf(document, list.id)
    own.filter(numbering.definition(_).isEmpty).foreach { _ =>
      losses.add(DocxLossKind.BrokenReference, "a numbering definition the document lacks")
    }
    val definition = own
      .filter(numbering.definition(_).isDefined)
      .getOrElse(
        if list.kind == ListKind.Unordered then DefaultTemplate.Bullets else DefaultTemplate.Numbers
      )
    val level     = math.min(depth, 8)
    val continues = list.format.get(ListNumbering).exists(_.continues)
    var first     = true
    list.children.flatMap(document.node).flatMap {
      case item: ListItemNode =>
        item.children.zipWithIndex.flatMap { (child, index) =>
          document.node(child).toVector.flatMap {
            case formatted: (ElementNode & FormattedNode) if isTextBlock(formatted) =>
              val labelled = index == 0
              val restart  =
                if labelled && first then
                  first = false
                  val carried =
                    numbering.restartNamed(definition, level, numberingCarrier(formatted))
                  Option.when(
                    !continues && (carried.contains(list.start) ||
                      !numbering.next(definition, level).contains(list.start))
                  )(list.start)
                else None
              val place = Listed(definition, level, restart, labelled)
              Vector(
                Wrapped(paragraph(formatted, align, Some(place)), blockWraps(formatted.format))
              )
            case other => block(other, align)
          }
        }
      case other => block(other)
    }

  private def isTextBlock(node: EditorNode): Boolean = node match
    case _: ember.editor.richtext.ParagraphNode | _: ember.editor.richtext.HeadingNode => true
    case _                                                                             => false

  private val carriers = Set(DocxParagraphExtras.propertyId, DocxBlockWrap.propertyId)

  /** The element a paragraph's carrier keeps of the file. */
  private def extrasOf(node: FormattedNode): Option[XElem] =
    node.format
      .get(DocxParagraphExtras.propertyId)
      .collect { case extras: DocxParagraphExtras => extras.xml }
      .flatMap(fragment)

  /** The `w:numPr` a paragraph's carrier keeps. */
  private def numberingCarrier(node: FormattedNode): Option[XElem] =
    extrasOf(node).flatMap(_.child(Wml.w("pPr"))).flatMap(_.child(Wml.w("numPr")))

  /** A paragraph or a heading. */
  def paragraph(
      node: ElementNode & FormattedNode,
      align: Option[Align] = None,
      listed: Option[Listed] = None
  ): XElem =
    val extras = extrasOf(node)
    val named  = ParagraphStyles.namedBy(node, sheet)
    val style  = named.map(ParagraphStyle(_))
    // A block after the first of a list item stands where the item's text does (5.4).
    val indent = listed
      .filterNot(_.labelled)
      .filter(_ => node.format.get(IndentStart).isEmpty)
      .flatMap(place => numbering.definition(place.definition).flatMap(_.level(place.level)))
      .flatMap(_.block.get(IndentStart))
    val values = node.format.properties.filterNot(property =>
      carriers(property.propertyId) || property.propertyId == ParagraphStyle.propertyId ||
        ReviewProperties.ids(property.propertyId)
    ) ++ style ++ align.filter(_ => node.format.get(Alignment).isEmpty).map(Alignment(_)) ++ indent
    val written = paragraphElement(
      extras,
      values,
      withBookmarks(node.id, node.children),
      listed,
      named.flatMap(ParagraphNumbering.ofStyle(_, sheet))
    )
    val level = node match
      case heading: ember.editor.richtext.HeadingNode => Some(heading.level.level)
      case _                                          => None
    review.fold(written)(_.paragraph(written, node.format, level))

  /** The content of a block with the bookmarks the export adds to it around its text (D-WL184). */
  private def withBookmarks(block: NodeId, children: Vector[NodeId]): Vector[XElem] =
    val added = bookmarks.toVector.flatMap(_.of(block))
    if added.isEmpty then inlines(children)
    else
      val sequence = children.indexWhere(id =>
        document.node(id).exists {
          case FieldNode(_, FieldKind.Sequence(_), _, _) => true
          case _                                         => false
        }
      )
      def start(name: String, id: Int) =
        Field.element("bookmarkStart", "id" -> id.toString, "name" -> name)
      def end(id: Int) = Field.element("bookmarkEnd", "id" -> id.toString)
      val whole        = added.filter(_._3 == DocxBookmarks.Extent.Whole)
      val upTo         = added.filter(_._3 == DocxBookmarks.Extent.UntilSequence)
      val split        = if upTo.nonEmpty && sequence >= 0 then sequence + 1 else children.length
      added.map((name, id, _) => start(name, id)) ++ inlines(children.take(split)) ++
        upTo.map((_, id, _) => end(id)) ++ inlines(children.drop(split)) ++
        whole.map((_, id, _) => end(id))

  // -------------------------------------------------------------------------------------------
  // Fields (DX3, D-WL183 to D-WL186)
  // -------------------------------------------------------------------------------------------

  private def fieldChar(kind: String, attributes: (String, String)*): XElem =
    Field.element("fldChar", (("fldCharType" -> kind) +: attributes.toVector)*)

  private def instructionText(instruction: String): XElem =
    XElem(
      Wml.w("instrText"),
      Vector(XAttr(XName(Wml.Xml, "space"), "preserve")),
      Vector(XText(instruction))
    )

  /** A field's parts as runs of `marks`: begin, the instruction, separate, the result, end. */
  private def complex(
      marks: MarkSet,
      begin: XElem,
      instruction: String,
      result: Vector[XElem]
  ): Vector[XElem] =
    Vector(
      run(marks, Vector(begin)),
      run(marks, Vector(instructionText(instruction))),
      run(marks, Vector(fieldChar("separate")))
    ) ++ result :+ run(marks, Vector(fieldChar("end")))

  /** A field as the file wrote it while it is still the kind it was, else in a code of the export's
    * own; its result is the file's, or what Ember computes of a field made in Ember.
    */
  private def fieldElements(field: FieldNode): Vector[XElem] =
    val marks   = field.marks - DocxFieldCode.markId
    val carried = field.marks
      .get(DocxFieldCode.markId)
      .collect { case code: DocxFieldCode => code }
      .filter(_.kind == DocxFieldCode.fingerprint(field.field))
      .flatMap(code => fragment(code.xml))
    val text =
      if carried.isDefined || field.cached.nonEmpty then field.cached
      else
        val value = FieldValues.valueOf(document, field, fieldContext)
        if value == FieldValues.unknown then "" else value
    val result = if text.isEmpty then Vector.empty else Vector(run(marks, textContent(text)))
    carried match
      case Some(simple) if simple.name == Wml.w("fldSimple") =>
        Vector(simple.copy(children = simple.children ++ result))
      case Some(begin) =>
        val instruction = begin.child(Wml.w("instrText")).fold("")(_.text)
        val bare        = begin.copy(children = begin.children.filter {
          case child: XElem => child.name != Wml.w("instrText")
          case _            => true
        })
        complex(marks, bare, instruction, result)
      case None =>
        DocxFieldCodes.instruction(
          field.field,
          sheet,
          (target, show) => bookmarks.flatMap(_.reference(target, show))
        ) match
          case Some(instruction) =>
            val begin =
              if text.isEmpty then fieldChar("begin", "dirty" -> "true") else fieldChar("begin")
            complex(marks, begin, instruction, result)
          case None =>
            losses.add(DocxLossKind.DroppedContent, "a cross-reference to a node Word cannot mark")
            result

  /** The style of a table of contents' level: the sheet's `toc n`, else Word's key for it. */
  private def tocStyle(level: Int): String =
    sheet
      .ofKind(StyleKind.Paragraph)
      .find(_.name.equalsIgnoreCase(s"toc $level"))
      .fold(s"TOC$level")(_.styleId.value)

  /** A table of contents as Word writes it (D-WL186): the `TOC` field around a paragraph for each
    * entry in the style of its level, its text linked to its heading's bookmark, with the page
    * where the context knows it; a field whose pages are not known is marked for Word to update.
    */
  private def tocParagraphs(toc: TocNode): Vector[XElem] =
    val entries = TocEntries.of(document, toc.spec, fieldContext)
    val unknown = toc.spec.pageNumbers && entries.exists(_.page.isEmpty)
    val begin   = Vector(
      run(
        MarkSet.empty,
        Vector(if unknown then fieldChar("begin", "dirty" -> "true") else fieldChar("begin"))
      ),
      run(MarkSet.empty, Vector(instructionText(DocxFieldCodes.tocInstruction(toc.spec)))),
      run(MarkSet.empty, Vector(fieldChar("separate")))
    )
    val end = run(MarkSet.empty, Vector(fieldChar("end")))
    def paragraph(style: Option[String], content: Vector[XElem]): XElem =
      XElem(
        Wml.w("p"),
        children = style.toVector.map(found =>
          XElem(Wml.w("pPr"), children = Vector(Field.element("pStyle", "val" -> found)))
        ) ++ content
      )
    if entries.isEmpty then Vector(paragraph(None, begin :+ end))
    else
      entries.zipWithIndex.map { (entry, index) =>
        val bookmark = Option.when(toc.spec.links)(bookmarks.map(_.toc(entry.target))).flatten
        val text     = entry.label.fold("")(_ + "\t") + entry.text
        val page     =
          if !toc.spec.pageNumbers then Vector.empty
          else
            val reference = bookmark.fold(Vector.empty[XElem]) { name =>
              complex(
                MarkSet.empty,
                fieldChar("begin"),
                s" PAGEREF $name \\h ",
                entry.page.toVector.map(found => run(MarkSet.empty, textContent(found)))
              )
            }
            run(MarkSet.empty, Vector(Field.element("tab"))) +: reference
        val content = run(MarkSet.empty, textContent(text)) +: page
        val linked  = bookmark.fold(content)(name =>
          Vector(
            XElem(
              Wml.w("hyperlink"),
              Vector(XAttr(Wml.w("anchor"), name), XAttr(Wml.w("history"), "1")),
              content
            )
          )
        )
        paragraph(
          Some(tocStyle(entry.level)),
          (if index == 0 then begin else Vector.empty) ++ linked ++
            (if index == entries.length - 1 then Vector(end) else Vector.empty)
        )
      }

  /** A paragraph's numbering: its own or its list's, and where its counter starts again; written as
    * a `w:numPr` through the numbering part (DocxNumbering).
    *
    * @param styled
    *   the numbering its style gives
    */
  private def paragraphElement(
      shell: Option[XElem],
      values: Vector[FormatProperty],
      content: Vector[XElem],
      listed: Option[Listed] = None,
      styled: Option[Numbering] = None
  ): XElem =
    val own                  = values.collectFirst { case found: Numbering => found }
    val restart              = values.collectFirst { case found: NumberingRestart => found.start }
    val styledNumber         = styled.collect { case found: Numbering.Numbered => found }
    val (effective, startAt) = listed match
      case Some(place) if place.labelled =>
        (Some(Numbering.Numbered(place.definition, place.level)), place.restart)
      // A block of a list item is numbered by its list or not at all (5.4).
      case Some(_) => (styledNumber.map(_ => Numbering.Unnumbered), None)
      case None    => (own.orElse(restart.flatMap(_ => styledNumber)), restart)
    if effective.isEmpty then
      restart.foreach(start =>
        losses.add(DocxLossKind.DroppedProperty, Exports.nameOf(NumberingRestart(start)))
      )
      if listed.isEmpty then styledNumber.foreach(numbering.counted)
    val rest = values.filterNot(value =>
      value.propertyId == Numbering.propertyId || value.propertyId == NumberingRestart.propertyId
    )
    val original = shell.flatMap(_.child(Wml.w("pPr")))
    val carrier  = original.flatMap(_.child(Wml.w("numPr")))
    val numPr    = numbering.paragraph(effective, startAt, carrier)
    val merged   =
      if numPr == carrier then original
      else
        val pPr = original.getOrElse(Field.element("pPr"))
        Some(pPr.copy(children = pPr.children.filter {
          case child: XElem => child.name != Wml.w("numPr")
          case _            => true
        } ++ numPr))
    val (pPr, lost) = props.paragraphProperties(rest, merged)
    lost.foreach(value => losses.add(DocxLossKind.DroppedProperty, Exports.nameOf(value)))
    XElem(Wml.w("p"), shell.fold(Vector.empty[XAttr])(_.attributes), pPr.toVector ++ content)

  // -------------------------------------------------------------------------------------------
  // Tables
  // -------------------------------------------------------------------------------------------

  private val tableProps = new TableProps(props)

  /** What a table, a row or a cell carries that is no property of its `w:tblPr`, `w:trPr` or
    * `w:tcPr`: the carriers, and the shape of the grid.
    */
  private val tableCarriers = Set(
    DocxTableExtras.propertyId,
    DocxBlockWrap.propertyId,
    ColumnSpan.propertyId,
    RowSpan.propertyId,
    CoveredType.propertyId,
    ColumnWidths.propertyId
  )

  private def tableShell(format: FormatSet): Option[XElem] =
    format
      .get(DocxTableExtras.propertyId)
      .collect { case extras: DocxTableExtras if !extras.isFill => extras.xml }
      .flatMap(fragment)

  private def attributesOf(shell: Option[XElem]): Vector[XAttr] =
    shell.fold(Vector.empty[XAttr])(_.attributes)

  private def lose(values: Vector[FormatProperty]): Unit =
    values.foreach(value => losses.add(DocxLossKind.DroppedProperty, Exports.nameOf(value)))

  /** The width of the text of a Letter page with Word's default margins: what the columns share
    * that no width names, in a table of no fixed width (D-WL143).
    */
  private val textWidth = Length.twips(9360)

  private def tableElement(table: TableNode): XElem =
    val shell         = tableShell(table.format)
    val values        = table.format.properties.filterNot(p => tableCarriers(p.propertyId))
    val (tblPr, lost) = tableProps.write(
      "tblPr",
      values,
      shell.flatMap(_.child(Wml.w("tblPr"))),
      tableProps.tableFields,
      TableProps.tableOrder,
      Vector.empty
    )
    lose(lost)
    val grid    = Tables.grid(document, table.id)
    val columns = grid.fold(0)(_.columns)
    val total   = table.format.get(TableWidth).map(_.width) match
      case Some(TableMeasure.Fixed(length)) => length
      case _                                => textWidth
    def gridOf(widths: Vector[Length]) =
      XElem(
        Wml.w("tblGrid"),
        children = widths.map(width => Field.element("gridCol", "w" -> Values.twipsText(width)))
      )
    val tblGrid =
      if table.format.get(ColumnWidths).nonEmpty then
        gridOf(TableLooks.columnWidths(table.format, columns, total))
      else
        shell
          .flatMap(_.child(Wml.w("tblGrid")))
          .getOrElse(gridOf(TableLooks.columnWidths(table.format, columns, total)))
    val rows = grid.toVector.flatMap(found =>
      found.rows.indices.map(r =>
        Wrapped(rowElement(table, found, r), blockWraps(found.rows(r).format))
      )
    )
    XElem(
      Wml.w("tbl"),
      attributesOf(shell),
      tblPr.getOrElse(XElem(Wml.w("tblPr"))) +: tblGrid +: nest(rows)
    )

  /** Whether a cell holds nothing: one paragraph without properties and without text. */
  private def holdsNothing(cell: TableCellNode): Boolean =
    cell.children.flatMap(document.node) match
      case Vector(paragraph: ParagraphNode) =>
        paragraph.format.isEmpty && paragraph.children.flatMap(document.node).forall {
          case text: TextNode => text.text.isEmpty
          case _              => false
        }
      case _ => false

  /** A cell the import added to fill the grid, still empty. */
  private def isFill(cell: TableCellNode): Boolean =
    !cell.covered && holdsNothing(cell) && cell.format
      .get(DocxTableExtras.propertyId)
      .exists {
        case extras: DocxTableExtras => extras.isFill
        case _                       => false
      }

  private def rowElement(table: TableNode, grid: TableGrid, r: Int): XElem =
    val row    = grid.rows(r)
    val cells  = grid.cells(r)
    val before = cells.takeWhile(isFill).length
    val after = if before == cells.length then 0 else cells.reverseIterator.takeWhile(isFill).length
    val shape = Vector(
      Option.when(before > 0)(Field.element("gridBefore", "val" -> before.toString)),
      Option.when(after > 0)(Field.element("gridAfter", "val" -> after.toString))
    ).flatten
    val shell = tableShell(row.format)
    // The header of a table of another format repeats as Word's header row (D-WL143).
    val header = table.header && r == 0 && row.format.get(RepeatHeaderRow).isEmpty
    val values = row.format.properties.filterNot(p =>
      tableCarriers(p.propertyId) || ReviewProperties.ids(p.propertyId)
    ) ++ Option.when(header)(RepeatHeaderRow(true))
    val (trPr, lost) = tableProps.write(
      "trPr",
      values,
      shell.flatMap(_.child(Wml.w("trPr"))),
      tableProps.rowFields,
      TableProps.rowOrder,
      shape ++ review.toVector.flatMap(_.row(row.format))
    )
    lose(lost)
    val margins =
      table.format.get(TableCellMargins).map(_.space).getOrElse(TableLooks.defaultMargins)
    val fields  = tableProps.cellFields(margins)
    val written =
      (before until cells.length - after).toVector.flatMap(c => cellElement(grid, r, c, fields))
    XElem(
      Wml.w("tr"),
      attributesOf(shell),
      shell.flatMap(_.child(Wml.w("tblPrEx"))).toVector ++ trPr.toVector ++ nest(written)
    )

  private def cellElement(
      grid: TableGrid,
      r: Int,
      c: Int,
      fields: Vector[Field[FormatProperty]]
  ): Option[Wrapped] =
    val cell   = grid.cells(r)(c)
    val origin = grid.originOf(r, c)
    if origin != (r, c) && c != origin._2 then
      // Inside a merged area to the right of its first column: the span of the area writes it.
      if !holdsNothing(cell) then
        losses.add(DocxLossKind.DroppedContent, "the content of a covered cell")
      None
    else
      val (down, across) = grid.areas.getOrElse(origin, (1, 1))
      val shape          = Vector(
        Option.when(across > 1)(Field.element("gridSpan", "val" -> across.toString)),
        if origin != (r, c) then Some(Field.element("vMerge"))
        else Option.when(down > 1)(Field.element("vMerge", "val" -> "restart"))
      ).flatten
      val shell        = tableShell(cell.format)
      val values       = cell.format.properties.filterNot(p => tableCarriers(p.propertyId))
      val (tcPr, lost) = tableProps.write(
        "tcPr",
        values,
        shell.flatMap(_.child(Wml.w("tcPr"))),
        fields,
        TableProps.cellOrder,
        shape
      )
      lose(lost)
      val align = cell.alignment match
        case ColumnAlignment.Left    => Some(Align.Start)
        case ColumnAlignment.Center  => Some(Align.Center)
        case ColumnAlignment.Right   => Some(Align.End)
        case ColumnAlignment.Default => None
      val content = nest(cell.children.flatMap(document.node).flatMap(block(_, align)))
      // Word ends a cell with a paragraph, after a table in it too; a paragraph in a content
      // control is one.
      val ended =
        if content.nonEmpty && !content.last.name.equals(Wml.w("tbl")) then content
        else content :+ XElem(Wml.w("p"))
      Some(
        Wrapped(
          XElem(Wml.w("tc"), attributesOf(shell), tcPr.toVector ++ ended),
          blockWraps(cell.format)
        )
      )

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
    ids.flatMap(document.node).flatMap(node => reviewed(node, itemsOf(node)))

  /** What a piece of text writes, in the revisions its marks say, with the ranges that begin and
    * end at it (DX4).
    */
  private def reviewed(node: EditorNode, written: Vector[Wrapped]): Vector[Wrapped] =
    (review, node) match
      case (Some(found), marked: MarkedNode) =>
        val revisions = found.wrappers(marked.marks)
        val within    =
          if revisions.isEmpty then written
          else written.map(item => item.copy(wraps = item.wraps ++ revisions))
        val wraps                               = wrapsOf(marked.marks) ++ revisions
        val before                              = found.markersBefore(node.id)
        val after                               = found.markersAfter(node.id)
        val (starts, ends)                      = found.movesAt(node.id)
        def outside(wraps: Vector[DocxWrapper]) = wraps.filterNot(ReviewWriter.isRevision)
        if before.isEmpty && after.isEmpty && starts.isEmpty && ends.isEmpty then within
        else
          val first = within.headOption.fold(wraps)(_.wraps)
          val last  = within.lastOption.fold(wraps)(_.wraps)
          starts.map(Wrapped(_, outside(first))) ++ before.map(Wrapped(_, first)) ++ within ++
            after.map(Wrapped(_, last)) ++ ends.map(Wrapped(_, outside(last)))
      case _ => written

  private def itemsOf(node: EditorNode): Vector[Wrapped] =
    node match {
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
      case field: FieldNode =>
        fieldElements(field).map(Wrapped(_, wrapsOf(field.marks)))
      case note: NoteNode =>
        notes.flatMap(_.reference(note)) match
          case Some(id) =>
            val reference = Field.element(DocxNotes.reference(note.kind), "id" -> id)
            Vector(Wrapped(run(referenceMarks(note), Vector(reference)), wrapsOf(note.marks)))
          case None =>
            losses.add(DocxLossKind.DroppedContent, "a note outside the text of the body")
            Vector.empty
      case box: TextBoxNode =>
        // The run the file had, or a new one, with the box's text written in it (WL9, D-WL226).
        val carrier = box.format
          .get(DocxDrawing.propertyId)
          .collect { case drawing: DocxDrawing => drawing.xml }
          .flatMap(fragment)
        Vector(Wrapped(TextBoxes.run(box, blocks(box.children), carrier), Vector.empty))
      case image: ImageNode =>
        // Placed in the body, and wherever it floats (F-WL9-2).
        val place = image.format.get(Floating).isDefined ||
          ember.editor.richtext.Flow.storyOf(document, image.id) == document.rootId
        pictures.flatMap(_.drawing(image, place)) match
          case Some(drawing) =>
            Vector(Wrapped(run(image.marks, Vector(drawing)), wrapsOf(image.marks)))
          case None =>
            if pictures.isEmpty then losses.add(DocxLossKind.DroppedContent, "ImageNode")
            Vector.empty
      case link: LinkNode =>
        val children = items(link.children)
        if children.isEmpty then Vector.empty
        else
          val common = children.map(_.wraps).reduce { (a, b) =>
            a.lazyZip(b)
              .takeWhile((x, y) => x.group == y.group && !ReviewWriter.isRevision(x))
              .map(_._1)
              .toVector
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

  /** The formatting of a note's reference: its own, and where it is neither styled nor raised nor
    * from a file, as a note made in Ember is, Word's "footnote reference" or "endnote reference" of
    * the sheet, else raised (D-WL188).
    */
  private def referenceMarks(note: NoteNode): MarkSet =
    if DocxNotes.formatted(note.marks) then note.marks
    else
      sheet
        .ofKind(StyleKind.Character)
        .find(_.name.equalsIgnoreCase(DocxNotes.styleName(note.kind)))
        .fold(note.marks + VerticalPosition(Script.Superscript))(style =>
          note.marks + CharacterStyle(style.styleId)
        )

  /** The content of a note in its part: its blocks, and at the start of its first paragraph the
    * mark that begins its text, which the import leaves out where it has the reference's
    * formatting. A note that begins with a mark of other formatting kept it as the file wrote it.
    */
  def noteContent(note: NoteNode): Vector[XElem] =
    val written                    = blocks(note.children)
    val name                       = Wml.w(DocxNotes.mark(note.kind))
    def bookmark(node: EditorNode) = node match
      case foreign: ForeignInlineNode =>
        fragment(foreign.payload.content).exists(found =>
          found.name == Wml.w("bookmarkStart") || found.name == Wml.w("bookmarkEnd")
        )
      case _ => false
    val leading = note.children.headOption
      .flatMap(document.node)
      .collect { case element: ElementNode => element.children }
      .getOrElse(Vector.empty)
      .flatMap(document.node)
      .find(node => !bookmark(node))
    val kept = leading.exists {
      case foreign: ForeignInlineNode =>
        fragment(foreign.payload.content).exists(_.descendants.exists(_.name == name)) &&
        foreign.marks - DocxWrap.markId != note.marks - DocxWrap.markId
      case _ => false
    }
    // Into the first block where it is a paragraph, inside the wrappers around it, as the import
    // looks for it: a note that begins with a table has its mark where the file put it.
    def into(elements: Vector[XElem]): Option[Vector[XElem]] =
      elements.headOption.flatMap { first =>
        val properties = Set("pPr", "sdtPr", "sdtEndPr", "customXmlPr").map(Wml.w)
        def inside(element: XElem)(change: Vector[XElem] => Option[Vector[XElem]]): Option[XElem] =
          val (own, others) = element.children.span {
            case child: XElem => properties(child.name)
            case _            => false
          }
          val content = others.collect { case child: XElem => child }
          change(content).map(changed => element.copy(children = own ++ changed))
        val changed =
          if first.name == Wml.w("p") then
            inside(first)(content =>
              Some(run(referenceMarks(note), Vector(XElem(name))) +: content)
            )
          else if first.name == Wml.w("sdt") then
            inside(first)(content =>
              content.headOption
                .filter(_.name == Wml.w("sdtContent"))
                .flatMap(sdtContent =>
                  into(sdtContent.elements)
                    .map(inner => sdtContent.copy(children = inner) +: content.tail)
                )
            )
          else if first.name == Wml.w("customXml") then inside(first)(into)
          else None
        changed.map(_ +: elements.tail)
      }
    if kept then written else into(written).getOrElse(written)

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

  private val runCarriers = Set(DocxRunExtras.markId, DocxWrap.markId, DocxFieldCode.markId)

  /** A run of `content` with these marks, into the run shell the file had. */
  def run(marks: MarkSet, content: Vector[XElem]): XElem =
    val shell = marks
      .get(DocxRunExtras.markId)
      .collect { case extras: DocxRunExtras => extras.xml }
      .flatMap(fragment)
    val values =
      marks.marks.filterNot(mark => runCarriers(mark.markId) || ReviewMarks.ids(mark.markId))
    val (properties, lost) = props.runProperties(values, shell.flatMap(_.child(Wml.w("rPr"))))
    lost.foreach(value => losses.add(DocxLossKind.DroppedProperty, Exports.nameOf(value)))
    val rPr = review.fold(properties)(_.runProperties(properties, marks))
    XElem(Wml.w("r"), shell.fold(Vector.empty[XAttr])(_.attributes), rPr.toVector ++ content)

/** Helpers of the export. */
private[docx] object Exports:

  /** The name of a value for the loss report: its wire id, never its content. */
  def nameOf(value: Any): String = value match
    case MarkOff(target)          => s"off: ${target.value}"
    case mark: TextMark           => mark.markId.value
    case property: FormatProperty => property.propertyId.value
    case other                    => other.getClass.getSimpleName
