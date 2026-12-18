package ember.editor.docx

import ember.editor.core.*
import ember.editor.document.{ForeignBlockNode, ForeignDisplay, ForeignInlineNode, ForeignPayload}
import ember.editor.field.{FieldKind, FieldNode, ReferenceShow, TocNode}
import ember.editor.format.*
import ember.editor.image.{ImageNode, MediaReference}
import ember.editor.link.{LinkNode, LinkTarget, LinkUrlPolicy}
import ember.editor.note.{NoteKind, NoteNode}
import ember.editor.richtext.{BreakKind, BreakNode}
import ember.editor.review.{Deleted, FormatChanged, Inserted, ParagraphDeleted, ParagraphInserted, Reformatted, TextBlockKind}
import ember.editor.section.{HeaderFooterNode, SectionNode, TextBoxNode}
import ember.editor.table.{ColumnAlignment, TableCellNode, TableNode, TableRowNode}

/** Node ids for the nodes of an import, each issued once. */
private[docx] final class Ids(generator: NodeIdGenerator):
  private val taken = scala.collection.mutable.HashSet.empty[NodeId]

  def next(): NodeId =
    val id = generator.next(taken.contains)
    taken += id
    id

  def reserve(id: NodeId): Unit = taken += id

/** Content of a line as the import reads it, before it has node ids. */
private[docx] enum Inline:
  case Text(text: String, marks: MarkSet)
  case Break(kind: BreakKind, marks: MarkSet)

  /** A foreign object; `tag` says what it is, for the passes over a paragraph (a field's parts, a
    * bookmark), and `element` is the `w:fldChar` that begins a field.
    */
  case Foreign(
      payload: String,
      display: ForeignDisplay,
      marks: MarkSet,
      tag: String = "",
      element: Option[XElem] = None
  )
  case Link(target: LinkTarget, children: Vector[Inline])

  /** A field Ember maps (DX3): what it computes or a raw code, its result and its code. */
  case Field(read: FieldRead, marks: MarkSet)

  /** A note's reference (DX3): the note's blocks, and the formatting of its reference. */
  case Note(kind: NoteKind, blocks: Vector[Block], marks: MarkSet)

  /** A picture Ember maps (D-WL153): what it reads of it, and the drawing as the file wrote it. */
  case Picture(picture: PictureRead, drawing: String, marks: MarkSet)

  /** A text box Ember maps (WL9, D-WL226): what it reads of it, its text, and the foreign object it
    * is where it cannot stand as a text box, in a tracked change for instance.
    */
  case TextBox(box: TextBoxRead, blocks: Vector[Block], marks: MarkSet, fallback: Inline)

/** Blocks as the import reads them, before they have node ids. */
private[docx] enum Block:
  case Paragraph(
      format: Vector[FormatProperty],
      style: Option[StyleId],
      inlines: Vector[Inline],
      mark: MarkSet
  )
  case Foreign(payload: String, display: ForeignDisplay, format: Vector[FormatProperty])

  /** A table: its rows fill the grid, `columns` wide (D-WL139). */
  case Table(format: Vector[FormatProperty], columns: Int, rows: Vector[RowBlock])

  /** Where a section ends in the body: the `w:sectPr` of the paragraph before it, which the import
    * turns into the start of the next section (DX3).
    */
  case SectionEnd(sectPr: XElem)

  /** A section break: the next section's setup and its headers and footers (D-WL161). */
  case Section(setup: Vector[FormatProperty], stories: Vector[StoryBlocks])

  /** A table of contents: the paragraphs of a `TOC` field (D-WL186). */
  case Toc(spec: ember.editor.field.TocSpec)

/** A header or footer as the import reads it. */
private[docx] final case class StoryBlocks(
    role: ember.editor.section.HeaderFooterRole,
    variant: ember.editor.section.HeaderFooterVariant,
    blocks: Vector[Block]
)

/** A row of a table as the import reads it. */
private[docx] final case class RowBlock(format: Vector[FormatProperty], cells: Vector[CellBlock])

/** A cell of a table as the import reads it: one per column of the grid. */
private[docx] final case class CellBlock(format: Vector[FormatProperty], blocks: Vector[Block])

/** What the body reader needs of the rest of the import. */
private[docx] final class ReadContext(
    val props: Props,
    val declared: Vector[(String, String)],
    val relationships: Map[String, Relationship],
    val links: LinkUrlPolicy,
    val renamed: Map[String, String],
    val losses: DocxLoss.Report,
    val numbering: Option[DocxNumbering.Uses] = None,
    val media: Map[String, (String, MediaReference)] = Map.empty,
    val pictures: Boolean = false,
    val sections: Boolean = false,
    val fields: Boolean = false,
    val styleNames: Map[String, String] = Map.empty,
    val notes: Option[NoteReader] = None,
    val noteStory: Boolean = false,
    /** The bookmarks the tables of contents of the body name, and how often (D-WL185). */
    val tocNames: Option[scala.collection.mutable.HashMap[String, Int]] = None,
    /** The review, where the schema has it (DX4). */
    val review: Option[ReviewRead] = None,
    /** Whether the story is a comment's, whose first run Word begins with `w:annotationRef`. */
    val commentStory: Boolean = false,
    /** Whether the text boxes of the story are mapped: the body's, where the schema has them (WL9).
      */
    val textBoxes: Boolean = false
):

  /** The key of a style a field names, by its name or its key (DX3). */
  def styleOf(name: String): Option[StyleId] =
    styleNames
      .get(name.toLowerCase)
      .orElse(styleNames.valuesIterator.find(_ == name))
      .map(found => StyleId(renamed.getOrElse(found, found)))
  private var groups = 0

  /** A new wrapper group. */
  def group(): String =
    groups += 1
    s"g$groups"

  def style(id: StyleId): StyleId = renamed.get(id.value).flatMap(StyleId.parse).getOrElse(id)

  /** An element as a preserved fragment, its namespaces with the prefixes the part gave them. */
  def fragment(element: XElem): String =
    XmlWriter.fragment(if declared.isEmpty then element
    else element.copy(declared = declared ++ element.declared))

/** The body of a WordprocessingML document to Ember's blocks (docs/WORD-LEVEL-PLAN.md, appendix B
  * and G.5): paragraphs and runs mapped, what wraps them kept as wrappers, the rest kept where it
  * stands as foreign objects (F-WL4-13).
  */
private[docx] final class BodyReader(context: ReadContext):

  import BodyReader.*

  private val props = context.props

  private val tableProps = new TableProps(props)

  // -------------------------------------------------------------------------------------------
  // Blocks
  // -------------------------------------------------------------------------------------------

  /** The blocks of a story: the body, a cell, a content control. `leading` are markers that stood
    * before them, for the first paragraph. `top` says that they stand at the body's level, where a
    * paragraph may end a section.
    */
  def blocks(
      children: Vector[XElem],
      wraps: Vector[DocxWrapper],
      leading: Vector[Inline] = Vector.empty,
      top: Boolean = false
  ): Vector[Block] =
    val out     = Vector.newBuilder[Block]
    var pending = leading // markers between blocks, for the next paragraph
    children.foreach { child =>
      val local = if child.name.namespace == Wml.W then child.name.local else ""
      local match
        case "p" =>
          // A paragraph of the body that ends a section: its `w:sectPr` becomes a section break
          // after it (DX3).
          val sectPr =
            if top && context.sections then
              child.child(Wml.w("pPr")).flatMap(_.child(Wml.w("sectPr")))
            else None
          val bare = sectPr.fold(child)(_ =>
            child.copy(children = child.children.map {
              case pPr: XElem if pPr.name == Wml.w("pPr") =>
                pPr.copy(children = pPr.children.filter {
                  case found: XElem => found.name != Wml.w("sectPr")
                  case _            => true
                })
              case other => other
            })
          )
          out += paragraph(bare, wraps, pending)
          pending = Vector.empty
          sectPr.foreach(found => out += Block.SectionEnd(found))
        case "sdt" =>
          val content = child.child(Wml.w("sdtContent")).toVector.flatMap(_.elements)
          val inner   =
            blocks(
              content,
              wraps :+ wrapper(child, keep = name => name.local != "sdtContent"),
              top = top
            )
          if inner.isEmpty then
            out += foreignBlock(child, ForeignDisplay.Box("Content control"), wraps)
          else out ++= inner
        case "customXml" =>
          val content = child.elements.filterNot(_.name == Wml.w("customXmlPr"))
          val inner   =
            blocks(content, wraps :+ wrapper(child, keep = _ == Wml.w("customXmlPr")), top = top)
          if inner.isEmpty then out += foreignBlock(child, ForeignDisplay.Hidden, wraps)
          else out ++= inner
        case "proofErr" => ()
        case "altChunk" =>
          context.losses.add(DocxLossKind.DroppedContent, "w:altChunk")
        // A marker between blocks goes into the next paragraph of the same story, which stands in
        // the same wrappers: it takes none of its own, or the export would wrap it a second time.
        case marker if markers(marker) =>
          pending :+= Inline.Foreign(
            context.fragment(child),
            ForeignDisplay.Hidden,
            MarkSet.empty,
            BodyReader.markerTag(child)
          )
        case "tbl" =>
          DocxTables.read(child, wraps, pending, this, context, tableProps) match
            case Right(table) =>
              out += table
              pending = Vector.empty
            case Left(why) =>
              context.losses.add(DocxLossKind.PreservedOnly, s"w:tbl ($why)")
              out += foreignBlock(child, ForeignDisplay.Box("Table"), wraps)
        case _ =>
          context.losses.add(DocxLossKind.PreservedOnly, child.name.toString)
          out += foreignBlock(child, Drawings.display(child, context.media), wraps)
    }
    Fields.tocs(trailing(out.result(), pending, wraps), context)

  /** `built` with markers that stood after its last block: in its last paragraph, or in one of
    * their own.
    */
  def trailing(
      built: Vector[Block],
      pending: Vector[Inline],
      wraps: Vector[DocxWrapper]
  ): Vector[Block] =
    if pending.isEmpty then built
    else
      built.lastIndexWhere(_.isInstanceOf[Block.Paragraph]) match
        case -1 => built :+ Block.Paragraph(blockWrap(wraps).toVector, None, pending, MarkSet.empty)
        case at =>
          val last = built(at).asInstanceOf[Block.Paragraph]
          built.updated(at, last.copy(inlines = last.inlines ++ pending))

  private def foreignBlock(
      element: XElem,
      display: ForeignDisplay,
      wraps: Vector[DocxWrapper]
  ): Block =
    Block.Foreign(context.fragment(element), display, blockWrap(wraps).toVector)

  def blockWrap(wraps: Vector[DocxWrapper]): Option[FormatProperty] =
    Option.when(wraps.nonEmpty)(DocxBlockWrap(wraps))

  /** A wrapper: the element with the children `keep` names and no others. */
  def wrapper(element: XElem, keep: XName => Boolean): DocxWrapper =
    val shell = element.copy(children = element.elements.filter(child => keep(child.name)))
    DocxWrapper(context.group(), context.fragment(shell))

  private def wrapMarks(wraps: Vector[DocxWrapper]): MarkSet =
    if wraps.isEmpty then MarkSet.empty else MarkSet.of(DocxWrap(wraps))

  // -------------------------------------------------------------------------------------------
  // Paragraphs
  // -------------------------------------------------------------------------------------------

  def paragraph(p: XElem, wraps: Vector[DocxWrapper], leading: Vector[Inline]): Block.Paragraph =
    // Where the review is mapped, the revisions of the paragraph's mark and of its properties are
    // properties of their own (DX4).
    val (pPr, revised) = context.review match
      case Some(review) => revisions(p.child(Wml.w("pPr")), review)
      case None         => (p.child(Wml.w("pPr")), Vector.empty)
    val read  = props.format(pPr)
    val style = read.collectFirst { case ParagraphStyle(id) => context.style(id) }
    val numPr = pPr.flatMap(_.child(Wml.w("numPr")))
    // The numbering of the paragraph (DocxNumbering); its `w:numPr` leaves the carrier where the
    // export writes it again as it is.
    val (numbered, keepNumPr) = numPr
      .flatMap(element => context.numbering.map(_.paragraph(element)))
      .getOrElse((Vector.empty, true))
    val format = read.filterNot(_.propertyId == ParagraphStyle.propertyId) ++ numbered
    val attrs  = kept(p.attributes)
    val rest   = pPr
      .map(props.paragraphResidue)
      .map(residue =>
        if keepNumPr then residue
        else
          residue.copy(children = residue.children.filter {
            case child: XElem => child.name != Wml.w("numPr")
            case _            => true
          })
      )
      .filterNot(Props.isEmpty)
    val extras =
      Option.when(attrs.nonEmpty || rest.nonEmpty)(
        DocxParagraphExtras(context.fragment(p.copy(attributes = attrs, children = rest.toVector)))
      )
    val markOfParagraph = pPr
      .flatMap(_.child(Wml.w("rPr")))
      .fold(MarkSet.empty)(rPr => MarkSet.from(props.marks(Some(rPr)).map(characterStyle)))
    val content =
      inlines(p.elements.filterNot(_.name == Wml.w("pPr")), Vector.empty, inLink = false)
    Block.Paragraph(
      format ++ extras ++ blockWrap(wraps) ++ revised,
      style,
      Fields.lines(leading ++ content, context, inLink = false),
      markOfParagraph
    )

  /** A paragraph's properties without its revisions, and the review's properties they give: the
    * mark's insertion or deletion, a move read as one of them, and the change of the properties,
    * which the paragraph's build turns into [[FormatChanged]] (DX4).
    */
  private def revisions(
      pPr: Option[XElem],
      review: ReviewRead
  ): (Option[XElem], Vector[FormatProperty]) =
    pPr match
      case None        => (None, Vector.empty)
      case Some(found) =>
        val markRPr = found.child(Wml.w("rPr"))
        val ofMark  =
          markRPr.toVector.flatMap(_.elements).filter(e => DocxReview.markRevisions(e.name))
        val inserted = ofMark
          .find(e => e.name == Wml.w("ins") || e.name == Wml.w("moveTo"))
          .map(e => ParagraphInserted(review.change(e)))
        val deleted = ofMark
          .find(e => e.name == Wml.w("del") || e.name == Wml.w("moveFrom"))
          .map(e => ParagraphDeleted(review.change(e)))
        // A paragraph's mark has no move in Ember: moved, it is inserted or deleted, and the
        // move is reported (D-WL214).
        ofMark
          .filter(e => e.name == Wml.w("moveTo") || e.name == Wml.w("moveFrom"))
          .foreach(e =>
            context.losses.add(DocxLossKind.DroppedProperty, s"${e.name.local} of a paragraph mark")
          )
        val changed = found.child(Wml.w("pPrChange")).map { element =>
          val change = review.change(element)
          val before = element.child(Wml.w("pPr"))
          val values = props.format(before)
          val rest   = before
            .map(props.paragraphResidue)
            .map(DocxReview.without(_, _ == Wml.w("numPr")))
          if rest.exists(found => !Props.isEmpty(found)) then
            context.losses.add(DocxLossKind.DroppedProperty, "w:pPrChange")
          PendingFormatChange(
            change,
            values.filterNot(_.propertyId == ParagraphStyle.propertyId),
            values.collectFirst { case ParagraphStyle(id) => context.style(id) }
          )
        }
        val rPr  = markRPr.map(DocxReview.without(_, DocxReview.markRevisions))
        val bare = found.copy(children = found.children.flatMap {
          case child: XElem if child.name == Wml.w("pPrChange") => None
          case child: XElem if child.name == Wml.w("rPr")       =>
            rPr.filterNot(Props.isEmpty)
          case other => Some(other)
        })
        (Some(bare), inserted.toVector ++ deleted ++ changed)

  private def characterStyle(mark: TextMark): TextMark = mark match
    case CharacterStyle(id) => CharacterStyle(context.style(id))
    case other              => other

  // -------------------------------------------------------------------------------------------
  // Lines
  // -------------------------------------------------------------------------------------------

  def inlines(
      children: Vector[XElem],
      wraps: Vector[DocxWrapper],
      inLink: Boolean
  ): Vector[Inline] =
    children.flatMap { child =>
      val local = if child.name.namespace == Wml.W then child.name.local else ""
      local match
        case "r"         => run(child, wraps)
        case "hyperlink" => link(child, wraps, inLink)
        case "sdt"       =>
          wrapped(
            child,
            child.child(Wml.w("sdtContent")).toVector.flatMap(_.elements),
            wraps,
            inLink,
            keep = _ != Wml.w("sdtContent"),
            empty = ForeignDisplay.Box("Content control")
          )
        case "smartTag" =>
          wrapped(
            child,
            child.elements.filterNot(_.name == Wml.w("smartTagPr")),
            wraps,
            inLink,
            keep = _ == Wml.w("smartTagPr"),
            empty = ForeignDisplay.Hidden
          )
        case "customXml" =>
          wrapped(
            child,
            child.elements.filterNot(_.name == Wml.w("customXmlPr")),
            wraps,
            inLink,
            keep = _ == Wml.w("customXmlPr"),
            empty = ForeignDisplay.Hidden
          )
        case "fldSimple" if Fields.simple(child, context).isDefined =>
          val read    = Fields.simple(child, context).get
          val content = inlines(child.elements.filterNot(_.name == Wml.w("fldData")), wraps, inLink)
          val texts   = content.collect { case text: Inline.Text => text }
          val marks   = texts.headOption.fold(wrapMarks(wraps))(_.marks)
          Vector(Inline.Field(read.copy(cached = texts.map(_.text).mkString), marks))
        case "fldSimple" =>
          wrapped(
            child,
            child.elements.filterNot(_.name == Wml.w("fldData")),
            wraps,
            inLink,
            keep = _ == Wml.w("fldData"),
            empty = ForeignDisplay.Hidden
          )
        // A revision where the review is mapped: its content with the mark of the change, deleted
        // text read as text; a move's name comes from the range around it, in the review's pass.
        case "ins" | "moveTo" | "del" | "moveFrom" if context.review.isDefined =>
          val change = context.review.get.change(child)
          val mark   = local match
            case "ins"    => Inserted(change)
            case "moveTo" => Inserted(change, Some(""))
            case "del"    => Deleted(change)
            case _        => Deleted(change, Some(""))
          val content =
            if local == "del" || local == "moveFrom" then child.elements.map(DocxReview.undeleted)
            else child.elements
          inlines(content, wraps, inLink).map(DocxReview.marked(_, mark))
        case "ins" | "moveTo" | "dir" | "bdo" =>
          wrapped(
            child,
            child.elements,
            wraps,
            inLink,
            keep = _ => false,
            empty = ForeignDisplay.Hidden
          )
        case "del" | "moveFrom" =>
          Vector(Inline.Foreign(context.fragment(child), ForeignDisplay.Hidden, wrapMarks(wraps)))
        case "proofErr"                => Vector.empty
        case marker if markers(marker) =>
          Vector(
            Inline.Foreign(
              context.fragment(child),
              ForeignDisplay.Hidden,
              wrapMarks(wraps),
              BodyReader.markerTag(child)
            )
          )
        case _ =>
          context.losses.add(DocxLossKind.PreservedOnly, child.name.toString)
          Vector(
            Inline.Foreign(
              context.fragment(child),
              Drawings.display(child, context.media),
              wrapMarks(wraps)
            )
          )
    }

  private def wrapped(
      element: XElem,
      content: Vector[XElem],
      wraps: Vector[DocxWrapper],
      inLink: Boolean,
      keep: XName => Boolean,
      empty: ForeignDisplay
  ): Vector[Inline] =
    val inner = inlines(content, wraps :+ wrapper(element, keep), inLink)
    if inner.isEmpty then Vector(Inline.Foreign(context.fragment(element), empty, wrapMarks(wraps)))
    else inner

  private def link(h: XElem, wraps: Vector[DocxWrapper], inLink: Boolean): Vector[Inline] =
    val external = h.attr(Wml.r("id")).flatMap(context.relationships.get).collect {
      case relationship if relationship.external && relationship.kind == Wml.HyperlinkRel =>
        relationship.raw
    }
    val anchor = h.attr(Wml.w("anchor")).filter(_.nonEmpty)
    val raw    = (external, anchor) match
      case (Some(url), Some(place)) => Some(s"$url#$place")
      case (Some(url), None)        => Some(url)
      case (None, Some(place))      => Some(s"#$place")
      case (None, None)             => None
    val target = raw.filterNot(_ => inLink).flatMap(text => context.links.parse(text).toOption)
    target match
      case Some(url) =>
        val children =
          Fields.lines(inlines(h.elements, wraps, inLink = true), context, inLink = true)
        if children.isEmpty then Vector.empty
        else
          Vector(
            Inline.Link(LinkTarget(url, h.attr(Wml.w("tooltip")).filter(_.nonEmpty)), children)
          )
      case None =>
        if raw.isDefined && !inLink then
          context.losses.add(DocxLossKind.PreservedOnly, "w:hyperlink")
        wrapped(h, h.elements, wraps, inLink, keep = _ => false, empty = ForeignDisplay.Hidden)

  // -------------------------------------------------------------------------------------------
  // Runs
  // -------------------------------------------------------------------------------------------

  def run(r: XElem, wraps: Vector[DocxWrapper]): Vector[Inline] =
    val original = r.child(Wml.w("rPr"))
    val attrs    = kept(r.attributes)
    // A foreign piece of the run keeps the properties as the file wrote them.
    val shell = r.copy(attributes = attrs, children = original.toVector)
    // Where the review is mapped, a change of the run's formatting is a mark of its own (DX4).
    val changed = context.review.flatMap(review =>
      original.flatMap(_.child(Wml.w("rPrChange"))).map(review -> _)
    )
    val rPr =
      changed.fold(original)(_ => original.map(DocxReview.without(_, _ == Wml.w("rPrChange"))))
    val reformatted = changed.map { (review, element) =>
      val before = element.child(Wml.w("rPr"))
      if before.map(props.runResidue).exists(found => !Props.isEmpty(found)) then
        context.losses.add(DocxLossKind.DroppedProperty, "w:rPrChange")
      Reformatted(
        review.change(element),
        MarkSet.from(props.marks(before).map(characterStyle))
      )
    }
    // The marks of run properties, with the run's extras: what Ember does not model of them.
    def carried(properties: Option[XElem]): MarkSet =
      val rest   = properties.map(props.runResidue).filterNot(Props.isEmpty)
      val extras = Option.when(attrs.nonEmpty || rest.nonEmpty)(
        DocxRunExtras(context.fragment(r.copy(attributes = attrs, children = rest.toVector)))
      )
      MarkSet.from(
        props.marks(properties).map(characterStyle) ++ extras ++ wrapMarks(wraps).marks ++
          reformatted
      )
    val marks                                                                    = carried(rPr)
    def foreign(child: XElem, display: ForeignDisplay, tag: String = ""): Inline =
      Inline.Foreign(
        context.fragment(shell.copy(children = shell.children :+ child)),
        display,
        marks,
        tag
      )
    // A text box Ember maps: not in a wrapper or a change of the run's formatting (WL9, D-WL226).
    def isTextBox(child: XElem): Boolean =
      context.textBoxes && wraps.isEmpty && reformatted.isEmpty &&
        TextBoxes.find(child, context.review.isDefined).isDefined
    // Its text read as blocks of its own; foreign where they hold what a text box does not.
    def textBox(child: XElem): Inline =
      val (drawing, content) = TextBoxes.find(child, context.review.isDefined).get
      val blocks = new BodyReader(context).blocks(Wml.clean(content).elements, Vector.empty)
      val shown  = foreign(child, Drawings.display(child, context.media))
      if blocks.forall {
          case _: Block.Paragraph | _: Block.Table | _: Block.Foreign => true
          case _                                                      => false
        }
      then
        Inline.TextBox(
          TextBoxes.read(shell.copy(children = shell.children :+ child), drawing, context.fragment),
          blocks,
          marks,
          shown
        )
      else
        context.losses.add(DocxLossKind.PreservedOnly, "wps:txbx")
        shown
    r.elements.flatMap { child =>
      val local = if child.name.namespace == Wml.W then child.name.local else ""
      local match
        case _ if isTextBox(child)   => Some(textBox(child))
        case "rPr"                   => None
        case "t"                     => Some(Inline.Text(text(child), marks))
        case "tab"                   => Some(Inline.Text("\t", marks))
        case "noBreakHyphen"         => Some(Inline.Text("‑", marks))
        case "softHyphen"            => Some(Inline.Text("­", marks))
        case "cr"                    => Some(Inline.Break(BreakKind.Hard, marks))
        case "lastRenderedPageBreak" => None
        case "br"                    =>
          if child.attr(Wml.w("clear")).exists(_ != "none") then
            context.losses.add(DocxLossKind.DroppedProperty, "w:br/@w:clear")
          val kind = child.attr(Wml.w("type")) match
            case Some("page")   => BreakKind.Page
            case Some("column") => BreakKind.Column
            case _              => BreakKind.Hard
          Some(Inline.Break(kind, marks))
        case "sym" =>
          val char = child
            .attr(Wml.w("char"))
            .flatMap(code => scala.util.Try(Integer.parseInt(code, 16)).toOption)
            .filter(code => Character.isValidCodePoint(code) && code > 0x1f)
          val font = child.attr(Wml.w("font")).filter(FontName.isValid)
          char match
            case Some(code) =>
              val withFont = font.fold(marks) { name =>
                val family = props.symbolFont(name, rPr.flatMap(_.child(Wml.w("rFonts"))))
                // Read as the export writes the symbol's run, its `w:rFonts` the family's: the
                // extras keep only what the family does not say (F-DX1-4).
                rPr.fold(marks + family)(properties =>
                  carried(Some(props.withSymbolFont(properties, family)))
                )
              }
              Some(Inline.Text(String(Character.toChars(code)), withFont))
            case None => Some(foreign(child, ForeignDisplay.Hidden))
        case "fldChar" =>
          val kind = child.attr(Wml.w("fldCharType")).getOrElse("")
          Some(
            foreign(child, ForeignDisplay.Hidden, "fldChar:" + kind) match
              case read: Inline.Foreign if kind == "begin" => read.copy(element = Some(child))
              case other                                   => other
          )
        case "instrText" => Some(foreign(child, ForeignDisplay.Hidden, "instrText:" + child.text))
        // Where the review is mapped, a comment's reference is written again by the export and its
        // text's first mark too (DX4).
        case "commentReference" if context.review.isDefined =>
          Some(foreign(child, ForeignDisplay.Hidden, DocxReview.markerTag(child)))
        case "annotationRef" if context.commentStory                           => None
        case "commentReference" | "annotationRef" | "delText" | "delInstrText" =>
          Some(foreign(child, ForeignDisplay.Hidden))
        case "drawing" if context.pictures =>
          Drawings.picture(child, context.media) match
            case Some(read) =>
              // A floating picture floats where the schema has pages (WL9, D-WL223); elsewhere it
              // stands in the line where its anchor is (D-WL154).
              val floating = Option.when(context.sections)(Drawings.floating(child)).flatten
              if read.anchored && floating.isEmpty then
                context.losses.add(DocxLossKind.PreservedOnly, "wp:anchor")
              Some(Inline.Picture(read.copy(floating = floating), context.fragment(child), marks))
            case None =>
              context.losses.add(DocxLossKind.PreservedOnly, child.name.toString)
              Some(foreign(child, Drawings.display(child, context.media)))
        case "footnoteReference" | "endnoteReference" | "footnoteRef" | "endnoteRef" =>
          val kind = DocxNotes.kindOf(local).get
          // The mark that begins a note's text, which Ember draws itself (D-WL188).
          if local == DocxNotes.mark(kind) && context.noteStory then
            Some(foreign(child, ForeignDisplay.Hidden, "noteRef"))
          else
            val custom = child.attr(Wml.w("customMarkFollows")).exists(v => Values.onOff(Some(v)))
            val note   =
              for
                reader <- context.notes
                if local == DocxNotes.reference(kind) && !custom
                id     <- child.attr(Wml.w("id"))
                blocks <- reader.read(kind, id, marks)
              yield Inline.Note(
                kind,
                blocks,
                if DocxNotes.formatted(marks) then marks
                else marks + DocxRunExtras(context.fragment(XElem(Wml.w("r"))))
              )
            note.orElse {
              context.losses.add(DocxLossKind.PreservedOnly, child.name.toString)
              Some(foreign(child, ForeignDisplay.Box("Note")))
            }
        case _ =>
          context.losses.add(DocxLossKind.PreservedOnly, child.name.toString)
          Some(foreign(child, Drawings.display(child, context.media)))
    }

  private def text(t: XElem): String =
    val raw       = t.text.map(c => if c == '\t' || c == '\n' || c == '\r' then ' ' else c)
    val preserved = t.attr(XName(Wml.Xml, "space")).contains("preserve")
    if preserved then raw else raw.dropWhile(_ == ' ').reverse.dropWhile(_ == ' ').reverse

private[docx] object BodyReader:

  /** What a marker is, for the passes over a paragraph: a bookmark's start with its id and name,
    * its end with its id.
    */
  def markerTag(marker: XElem): String =
    if marker.name == Wml.w("bookmarkStart") then
      "bookmarkStart:" + marker.attr(Wml.w("id")).getOrElse("") + ":" +
        marker.attr(Wml.w("name")).getOrElse("")
    else if marker.name == Wml.w("bookmarkEnd") then
      "bookmarkEnd:" + marker.attr(Wml.w("id")).getOrElse("")
    else DocxReview.markerTag(marker)

  /** The markers that stand between runs and have no content: one position wide, not shown. */
  val markers: Set[String] = Set(
    "bookmarkStart",
    "bookmarkEnd",
    "commentRangeStart",
    "commentRangeEnd",
    "permStart",
    "permEnd",
    "moveFromRangeStart",
    "moveFromRangeEnd",
    "moveToRangeStart",
    "moveToRangeEnd",
    "customXmlInsRangeStart",
    "customXmlInsRangeEnd",
    "customXmlDelRangeStart",
    "customXmlDelRangeEnd",
    "customXmlMoveFromRangeStart",
    "customXmlMoveFromRangeEnd",
    "customXmlMoveToRangeStart",
    "customXmlMoveToRangeEnd"
  )

  /** Word's marks of its own sessions: wrong after the first edit, so dropped (appendix B). */
  def kept(attributes: Vector[XAttr]): Vector[XAttr] = attributes.filterNot(Wml.session)

  /** The name a frame shows for an element Ember keeps without mapping. */
  def label(element: XElem): String =
    element.name match
      case XName(Wml.W, "tbl")                           => "Table"
      case XName(Wml.W, "drawing")                       => "Drawing"
      case XName(Wml.W, "pict") | XName(Wml.W, "object") => "Object"
      case XName(Wml.M, _)                               => "Equation"
      case XName(Wml.Mc, "AlternateContent")             => "Object"
      case XName(Wml.W, "ptab")                          => "Tab"
      case XName(_, local)                               => local

/** The node ids of the blocks an import read, and the nodes. */
private[docx] object Blocks:

  /** What a paragraph keeps of its properties where it says what they were before a change: the
    * carriers of the file and its numbering, which DOCX's change of properties does not say.
    */
  val keptBefore: Set[PropertyId] = Set(
    DocxParagraphExtras.propertyId,
    DocxBlockWrap.propertyId,
    Numbering.propertyId,
    NumberingRestart.propertyId
  )

  /** The nodes of `blocks` under fresh ids, merging adjacent text of the same marks, and of the
    * headers and footers of the first section, `first`, after them. Returns the ids of the blocks
    * in order, every node and the ids of the first section's stories.
    */
  def build(
      blocks: Vector[Block],
      ids: Ids,
      sheet: StyleSheet,
      first: Vector[StoryBlocks] = Vector.empty
  ): (Vector[NodeId], Vector[EditorNode], Vector[NodeId]) =
    val nodes  = Vector.newBuilder[EditorNode]
    val groups = Groups(blocks ++ first.flatMap(_.blocks))
    // The bookmarks by their name, the first of a name: the block that holds its start, and how
    // much of it it encloses; the references waiting for them (DX3).
    val marked  = scala.collection.mutable.HashMap.empty[String, (NodeId, Bookmarks.Extent)]
    val waiting = Vector.newBuilder[(NodeId, FieldRead, MarkSet)]
    def inlines(items: Vector[Inline]): Vector[NodeId] =
      merged(items).map {
        case Inline.Text(text, marks) =>
          val id = ids.next()
          nodes += TextNode(id, text, marks)
          id
        case Inline.Break(kind, marks) =>
          val id = ids.next()
          nodes += BreakNode(id, kind, marks)
          id
        case Inline.Foreign(payload, display, marks, _, _) =>
          val id = ids.next()
          nodes += ForeignInlineNode(id, ForeignPayload("docx", payload), display, marks)
          id
        case Inline.Field(read, marks) =>
          val id = ids.next()
          read.found match
            case FieldClass.Mapped(kind) => nodes += Bookmarks.field(id, kind, read, marks)
            case _: FieldClass.Reference => waiting += ((id, read, marks))
            case _                       =>
              nodes += Bookmarks.field(id, FieldKind.Raw(read.instruction), read, marks)
          id
        case Inline.Link(target, children) =>
          val id    = ids.next()
          val inner = inlines(children)
          nodes += LinkNode(id, inner, target)
          id
        case Inline.Note(kind, content, marks) =>
          val id    = ids.next()
          val inner = content.map(block)
          val story =
            if inner.nonEmpty then inner
            else Vector(block(Block.Paragraph(Vector.empty, None, Vector.empty, MarkSet.empty)))
          nodes += NoteNode(id, kind, story, marks)
          id
        case Inline.Picture(read, drawing, marks) =>
          val id = ids.next()
          nodes += ImageNode(
            id,
            read.source,
            read.alt,
            read.title,
            read.width,
            read.height,
            FormatSet.from(Vector(DocxDrawing(drawing)) ++ read.floating ++ read.look),
            marks
          )
          id
        case Inline.TextBox(read, content, _, _) =>
          val id    = ids.next()
          val inner = content.map(block)
          val story =
            if inner.nonEmpty then inner
            else Vector(block(Block.Paragraph(Vector.empty, None, Vector.empty, MarkSet.empty)))
          nodes += TextBoxNode(
            id,
            read.width,
            read.height,
            story,
            FormatSet.from(Vector(DocxDrawing(read.carrier)) ++ read.floating)
          )
          id
      }
    def block(item: Block): NodeId = item match
      case Block.Paragraph(format, style, items, mark) =>
        val id = ids.next()
        Bookmarks
          .extents(items)
          .foreach((name, extent) => if !marked.contains(name) then marked(name) = (id, extent))
        val children =
          if items.nonEmpty then inlines(items.map(groups.inline)) else Vector.empty
        val withText =
          if children.nonEmpty then children
          else
            val text = ids.next()
            nodes += TextNode(text, "", mark)
            Vector(text)
        val pending = format.collectFirst { case found: PendingFormatChange => found }
        val current =
          FormatSet.from(groups.format(format.filterNot(_.isInstanceOf[PendingFormatChange])))
        val built = ParagraphStyles.block(id, withText, current, style, sheet)
        nodes += pending.fold(built) { found =>
          // What the paragraph was before its properties changed: the file's carriers and the
          // numbering stay as they are now (DX4).
          val kept = current.properties.filter(property => Blocks.keptBefore(property.propertyId))
          val old  =
            ParagraphStyles.block(
              id,
              Vector.empty,
              FormatSet.from(found.values ++ kept),
              found.style,
              sheet
            )
          val previous = old match
            case formatted: FormattedNode => formatted.format
            case _                        => FormatSet.empty
          val kind = TextBlockKind.of(old).filterNot(TextBlockKind.of(built).contains)
          ParagraphStyles.block(
            id,
            withText,
            current + FormatChanged(found.change, previous, kind),
            style,
            sheet
          )
        }
        id
      case Block.Foreign(payload, display, format) =>
        val id = ids.next()
        nodes += ForeignBlockNode(
          id,
          ForeignPayload("docx", payload),
          display,
          FormatSet.from(groups.format(format))
        )
        id
      case Block.Table(format, columns, rows) =>
        val id     = ids.next()
        val rowIds = rows.map { row =>
          val rowId   = ids.next()
          val cellIds = row.cells.map { cell =>
            val cellId = ids.next()
            nodes += TableCellNode(
              cellId,
              cell.blocks.map(block),
              format = FormatSet.from(groups.format(cell.format))
            )
            cellId
          }
          nodes += TableRowNode(rowId, cellIds, FormatSet.from(groups.format(row.format)))
          rowId
        }
        nodes += TableNode(
          id,
          rowIds,
          header = false,
          Vector.fill(columns)(ColumnAlignment.Default),
          FormatSet.from(groups.format(format))
        )
        id
      case Block.Section(setup, stories) =>
        val id = ids.next()
        nodes += SectionNode(id, FormatSet.from(setup), stories.map(story))
        id
      case Block.SectionEnd(_) =>
        // Replaced by a section before the build; one left over is a break without properties.
        val id = ids.next()
        nodes += SectionNode(id)
        id
      case Block.Toc(spec) =>
        val id = ids.next()
        nodes += TocNode(id, spec)
        id
    // A header or footer: its blocks, an empty paragraph where it has none (D-WL161).
    def story(read: StoryBlocks): NodeId =
      val id       = ids.next()
      val children =
        if read.blocks.nonEmpty then read.blocks.map(block)
        else Vector(block(Block.Paragraph(Vector.empty, None, Vector.empty, MarkSet.empty)))
      nodes += HeaderFooterNode(id, read.role, read.variant, children)
      id
    val top     = blocks.map(block)
    val stories = first.map(story)
    // A reference whose bookmark is known points at its block; another stays a raw field.
    val resolved = waiting.result().map { (id, read, marks) =>
      val kind = read.found match
        case FieldClass.Reference(name, show) =>
          marked
            .get(name.toLowerCase)
            .flatMap((block, extent) =>
              Bookmarks.shows(show, extent).map(FieldKind.CrossReference(block, _))
            )
        case _ => None
      Bookmarks.field(id, kind.getOrElse(FieldKind.Raw(read.instruction)), read, marks)
    }
    (top, nodes.result() ++ resolved, stories)

  /** The wrapper groups of an import numbered in the order they first stand in the document. The
    * reader takes a number for a wrapper before it knows whether the wrapper keeps any content, so
    * its numbers have gaps that a second import of the exported file does not have; the numbers are
    * names, and a document has the same names after a round trip (F-DX1-4).
    */
  private final class Groups(blocks: Vector[Block]):

    private val names: Map[String, String] =
      val order = scala.collection.mutable.LinkedHashSet.empty[String]
      def add(wrappers: Vector[DocxWrapper]): Unit = wrappers.foreach(order += _.group)
      def inline(item: Inline): Unit               = item match
        case Inline.Text(_, marks)             => add(wrapsOf(marks))
        case Inline.Break(_, marks)            => add(wrapsOf(marks))
        case Inline.Foreign(_, _, marks, _, _) => add(wrapsOf(marks))
        case Inline.Picture(_, _, marks)       => add(wrapsOf(marks))
        case Inline.Field(_, marks)            => add(wrapsOf(marks))
        case Inline.Note(_, content, marks)    =>
          add(wrapsOf(marks))
          content.foreach(block)
        case Inline.TextBox(_, content, marks, _) =>
          add(wrapsOf(marks))
          content.foreach(block)
        case Inline.Link(_, children) => children.foreach(inline)
      def block(item: Block): Unit = item match
        case Block.Paragraph(format, _, items, _) =>
          add(blockWrapsOf(format))
          items.foreach(inline)
        case Block.Foreign(_, _, format)  => add(blockWrapsOf(format))
        case Block.Table(format, _, rows) =>
          add(blockWrapsOf(format))
          rows.foreach { row =>
            add(blockWrapsOf(row.format))
            row.cells.foreach { cell =>
              add(blockWrapsOf(cell.format))
              cell.blocks.foreach(block)
            }
          }
        case Block.Section(_, stories) => stories.foreach(_.blocks.foreach(block))
        case Block.SectionEnd(_)       => ()
        case Block.Toc(_)              => ()
      blocks.foreach(block)
      order.iterator.zipWithIndex.map((group, index) => group -> s"g${index + 1}").toMap

    private def wrapsOf(marks: MarkSet): Vector[DocxWrapper] =
      marks
        .get(DocxWrap.markId)
        .collect { case wrap: DocxWrap => wrap.wrappers }
        .getOrElse(Vector.empty)

    private def blockWrapsOf(format: Vector[FormatProperty]): Vector[DocxWrapper] =
      format.collect { case wrap: DocxBlockWrap => wrap.wrappers }.flatten

    private def renamed(wrappers: Vector[DocxWrapper]): Vector[DocxWrapper] =
      wrappers.map(wrapper => wrapper.copy(group = names.getOrElse(wrapper.group, wrapper.group)))

    private def marks(set: MarkSet): MarkSet =
      if !set.contains(DocxWrap.markId) then set
      else
        MarkSet.from(set.marks.map {
          case wrap: DocxWrap => DocxWrap(renamed(wrap.wrappers))
          case other          => other
        })

    def format(properties: Vector[FormatProperty]): Vector[FormatProperty] =
      properties.map {
        case wrap: DocxBlockWrap => DocxBlockWrap(renamed(wrap.wrappers))
        case other               => other
      }

    def inline(item: Inline): Inline = item match
      case text: Inline.Text       => text.copy(marks = marks(text.marks))
      case break: Inline.Break     => break.copy(marks = marks(break.marks))
      case foreign: Inline.Foreign => foreign.copy(marks = marks(foreign.marks))
      case picture: Inline.Picture => picture.copy(marks = marks(picture.marks))
      case field: Inline.Field     => field.copy(marks = marks(field.marks))
      case note: Inline.Note       => note.copy(marks = marks(note.marks))
      case box: Inline.TextBox     => box.copy(marks = marks(box.marks))
      case link: Inline.Link       => link.copy(children = link.children.map(inline))

  /** Bookmarks as the targets of references (DX3, D-WL184). */
  object Bookmarks:

    /** How much of its block a bookmark encloses: all its text, a caption's label and number (its
      * text up to and with its first sequence), some other part, or more than the block.
      */
    enum Extent:
      case Whole, Caption, Part, Open

    private def visible(item: Inline): Boolean = item match
      case Inline.Text(text, _)    => text.nonEmpty
      case foreign: Inline.Foreign => foreign.display != ForeignDisplay.Hidden
      case _: Inline.Link          => true
      case _                       => true

    private def flat(items: Vector[Inline]): Vector[Inline] = items.flatMap {
      case link: Inline.Link => flat(link.children)
      case other             => Vector(other)
    }

    private def tag(item: Inline): String = item match
      case foreign: Inline.Foreign => foreign.tag
      case _                       => ""

    /** The bookmarks that start in a line, by their name in lower case, with their extent. */
    def extents(items: Vector[Inline]): Vector[(String, Extent)] =
      val line = flat(items)
      line.indices.toVector.flatMap { at =>
        val found = tag(line(at))
        if !found.startsWith("bookmarkStart:") then None
        else
          val rest   = found.stripPrefix("bookmarkStart:")
          val id     = rest.takeWhile(_ != ':')
          val name   = rest.drop(id.length + 1)
          val end    = line.indexWhere(item => tag(item) == s"bookmarkEnd:$id", at)
          val before = line.take(at).exists(visible)
          val extent =
            if end < 0 then Extent.Open
            else if before then Extent.Part
            else if !line.drop(end + 1).exists(visible) then Extent.Whole
            else
              line.slice(at, end).filter(visible).lastOption match
                case Some(
                      Inline.Field(FieldRead(FieldClass.Mapped(FieldKind.Sequence(_)), _, _, _), _)
                    ) =>
                  Extent.Caption
                case _ => Extent.Part
          Option.when(name.nonEmpty)(name.toLowerCase -> extent)
      }

    /** What a reference shows of a bookmark of this extent: as it asks, else its text where the
      * bookmark encloses the block, or a caption's label and number.
      */
    def shows(asked: Option[ReferenceShow], extent: Extent): Option[ReferenceShow] =
      asked.orElse(extent match
        case Extent.Whole   => Some(ReferenceShow.Text)
        case Extent.Caption => Some(ReferenceShow.Number)
        case _              => None)

    /** A field with its code, its result and the formatting of its result. */
    def field(id: NodeId, kind: FieldKind, read: FieldRead, marks: MarkSet): FieldNode =
      FieldNode(
        id,
        kind,
        marks + DocxFieldCode(read.code, DocxFieldCode.fingerprint(kind)),
        read.cached
      )

  /** Adjacent text of the same marks as one text. Empty text is none: a run with nothing in it
    * between two of the same marks parts them no more than its absence in the export does
    * (F-DX1-4).
    */
  def merged(items: Vector[Inline]): Vector[Inline] =
    val out                       = Vector.newBuilder[Inline]
    var open: Option[Inline.Text] = None
    items.foreach {
      case Inline.Text("", _) => ()
      case text: Inline.Text  =>
        open = open match
          case Some(before) if before.marks == text.marks =>
            Some(before.copy(text = before.text + text.text))
          case Some(before) =>
            out += before
            Some(text)
          case None => Some(text)
      case other =>
        open.foreach(out += _)
        open = None
        out += other
    }
    open.foreach(out += _)
    out.result()
