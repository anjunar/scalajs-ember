package ember.editor.docx

import ember.editor.core.*
import ember.editor.document.{ForeignBlockNode, ForeignInlineNode}
import ember.editor.format.*
import ember.editor.note.NoteNode
import ember.editor.review.*
import ember.editor.section.HeaderFooterNode

import scala.collection.mutable

/** The review as the export writes it (DX4), the twin of the import's [[ReviewRead]] and
  * [[ReviewPass]]: each stretch of a change in its revision element, deleted text as `w:delText`,
  * the comment ranges around the first and the last piece of text that holds a thread, with the
  * references after them, a move's ranges around its parts, the revisions of a paragraph's mark, of
  * its properties and of a row, and the comments with their extended part.
  *
  * Revisions and comments are numbered anew, above every number the content the file keeps carries,
  * so that no number of a kept revision or comment is taken twice. One change of Ember's that
  * stands in several places is several revisions in the file, as Word records them; each has the
  * change's author and date.
  */
private[docx] final class ReviewWriter(
    document: DocumentRead,
    props: Props,
    sheet: StyleSheet,
    losses: DocxLoss.Report
):

  import ReviewWriter.*

  private var next = ReviewWriter.above(document)

  /** A number no revision or comment of the file has taken. */
  def fresh(): Int =
    val id = next
    next += 1
    id

  // -------------------------------------------------------------------------------------------
  // Revisions of runs
  // -------------------------------------------------------------------------------------------

  private val shells = mutable.HashMap.empty[(String, Change), DocxWrapper]

  /** The revision elements a piece of text with these marks stands in, the insertion outside. */
  def wrappers(marks: MarkSet): Vector[DocxWrapper] =
    val inserted = ReviewMarks
      .inserted(marks)
      .map(mark => wrapper(if mark.move.exists(_.nonEmpty) then "moveTo" else "ins", mark.change))
    val deleted = ReviewMarks
      .deleted(marks)
      .map(mark => wrapper(if mark.move.exists(_.nonEmpty) then "moveFrom" else "del", mark.change))
    inserted.toVector ++ deleted

  private def wrapper(local: String, change: Change): DocxWrapper =
    shells.getOrElseUpdate(
      (local, change),
      DocxWrapper(
        s"$Group$local:${change.id}",
        XmlWriter.fragment(XElem(Wml.w(local), DocxReview.attributes(0, change.author, change.at)))
      )
    )

  /** A revision element around `content`, under a number of its own; deleted text as such. */
  def revision(shell: XElem, content: Vector[XElem]): XElem =
    val inner = if shell.name == Wml.w("del") then content.map(DocxReview.deleted) else content
    shell.copy(
      attributes = XAttr(Wml.w("id"), fresh().toString) +: shell.attributes.filterNot(
        _.name == Wml.w("id")
      ),
      children = inner
    )

  /** A run's properties with the change of its formatting: what it was, after the rest. */
  def runProperties(rPr: Option[XElem], marks: MarkSet): Option[XElem] =
    ReviewMarks.reformatted(marks) match
      case None       => rPr
      case Some(mark) =>
        val values = mark.previous.marks.filterNot(found =>
          runCarriers(found.markId) || ReviewMarks.ids(found.markId)
        )
        val (before, lost) = props.runProperties(values, None)
        lost.foreach(value => losses.add(DocxLossKind.DroppedProperty, Exports.nameOf(value)))
        val change = XElem(
          Wml.w("rPrChange"),
          DocxReview.attributes(fresh(), mark.change.author, mark.change.at),
          Vector(before.getOrElse(XElem(Wml.w("rPr"))))
        )
        val shell = rPr.getOrElse(XElem(Wml.w("rPr")))
        Some(shell.copy(children = Props.sorted(shell.children :+ change, Props.runOrder)))

  // -------------------------------------------------------------------------------------------
  // Paragraphs and rows
  // -------------------------------------------------------------------------------------------

  /** The paragraph `p` of a block of this format with the revisions of its mark and of its
    * properties. `heading` is the block's level where it is a heading.
    */
  def paragraph(p: XElem, format: FormatSet, heading: Option[Int]): XElem =
    val inserted = ReviewProperties.paragraphInserted(format)
    val deleted  = ReviewProperties.paragraphDeleted(format)
    val changed  = ReviewProperties.formatChanged(format)
    if inserted.isEmpty && deleted.isEmpty && changed.isEmpty then p
    else
      val pPr    = p.child(Wml.w("pPr")).getOrElse(XElem(Wml.w("pPr")))
      val ofMark = inserted.map(found => mark("ins", found.change)).toVector ++
        deleted.map(found => mark("del", found.change))
      val withMark =
        if ofMark.isEmpty then pPr.children
        else
          val rPr = pPr.child(Wml.w("rPr")).getOrElse(XElem(Wml.w("rPr")))
          val now = rPr.copy(children = Props.sorted(rPr.children ++ ofMark, Props.runOrder))
          pPr.children.filter {
            case found: XElem => found.name != Wml.w("rPr")
            case _            => true
          } :+ now
      val withChange = withMark ++ changed.map(found => formatChange(found, format, heading, pPr))
      val written    = pPr.copy(children = Props.sorted(withChange, Props.paragraphOrder))
      p.copy(children = written +: p.children.filter {
        case found: XElem => found.name != Wml.w("pPr")
        case _            => true
      })

  private def mark(local: String, change: Change): XElem =
    XElem(Wml.w(local), DocxReview.attributes(fresh(), change.author, change.at))

  /** `w:pPrChange` with the properties the block had: its style, or the heading its kind implies,
    * and the numbering it has now where that did not change.
    */
  private def formatChange(
      changed: FormatChanged,
      format: FormatSet,
      heading: Option[Int],
      pPr: XElem
  ): XElem =
    val previous            = changed.previous
    def implied(level: Int) =
      val style = DefaultTemplate.heading(level)
      Option.when(sheet.contains(style))(style)
    val style = previous
      .get(ParagraphStyle)
      .map(_.style)
      .orElse(changed.kind match
        case Some(TextBlockKind.Heading(level)) => implied(level)
        case Some(TextBlockKind.Paragraph)      => None
        case None                               => heading.flatMap(implied))
    val values = previous.properties.filterNot(property =>
      formatCarriers(property.propertyId) || ReviewProperties.ids(property.propertyId)
    ) ++ style.map(ParagraphStyle(_))
    val (before, lost) = props.paragraphProperties(values, None)
    lost.foreach(value => losses.add(DocxLossKind.DroppedProperty, Exports.nameOf(value)))
    val numbered =
      previous.get(Numbering.propertyId) == format.get(Numbering.propertyId) &&
        previous.get(NumberingRestart.propertyId) == format.get(NumberingRestart.propertyId)
    if !numbered then losses.add(DocxLossKind.DroppedProperty, "w:pPrChange/w:numPr")
    val numPr = pPr.child(Wml.w("numPr")).filter(_ => numbered)
    val inner = before.getOrElse(XElem(Wml.w("pPr")))
    XElem(
      Wml.w("pPrChange"),
      DocxReview.attributes(fresh(), changed.change.author, changed.change.at),
      Vector(inner.copy(children = Props.sorted(inner.children ++ numPr, Props.paragraphOrder)))
    )

  /** The revisions of a row's properties: its insertion and its deletion. */
  def row(format: FormatSet): Vector[XElem] =
    ReviewProperties.rowInserted(format).map(found => mark("ins", found.change)).toVector ++
      ReviewProperties.rowDeleted(format).map(found => mark("del", found.change))

  // -------------------------------------------------------------------------------------------
  // Comments and moves: the ranges
  // -------------------------------------------------------------------------------------------

  /** The threads in their order, each with its comments and their numbers. */
  val threads: Vector[(CommentThreadNode, Vector[(CommentNode, Int)])] =
    CommentsNode.threads(document).map { thread =>
      thread -> thread.children
        .flatMap(document.node)
        .collect { case comment: CommentNode => comment }
        .map(_ -> fresh())
    }

  // Comment ranges stand inside the revisions of the text they begin or end at, so that a revision
  // stays one element; a move's ranges stand around its revisions, as Word writes them.
  private val before = mutable.HashMap.empty[NodeId, Vector[XElem]]
  private val after  = mutable.HashMap.empty[NodeId, Vector[XElem]]
  private val around = mutable.HashMap.empty[NodeId, (Vector[XElem], Vector[XElem])]

  /** The threads whose range the text holds: the comments part has them alone. */
  val anchored: Set[NodeId] =
    val numbers = threads.map((thread, comments) => thread.id -> comments.map(_._2)).toMap
    val placed  = mutable.LinkedHashSet.empty[NodeId]
    val style   = sheet
      .ofKind(StyleKind.Character)
      .find(_.name.equalsIgnoreCase("annotation reference"))
      .map(_.styleId)
    def reference(id: Int): XElem =
      XElem(
        Wml.w("r"),
        children = style.toVector.map(found =>
          XElem(
            Wml.w("rPr"),
            children = Vector(Field.element("rStyle", "val" -> found.value))
          )
        ) :+ Field.element("commentReference", "id" -> id.toString)
      )
    stories(document).foreach { leaves =>
      // Each thread's first and last piece of text, in this story.
      val first = mutable.LinkedHashMap.empty[NodeId, NodeId]
      val last  = mutable.HashMap.empty[NodeId, NodeId]
      // Each move's first and last part: of its source, of its destination.
      val moves = mutable.LinkedHashMap.empty[(Boolean, String), (NodeId, NodeId, Change)]
      leaves.foreach { leaf =>
        ReviewMarks.comments(leaf.marks).foreach { thread =>
          if !first.contains(thread) then first(thread) = leaf.id
          last(thread) = leaf.id
        }
        ReviewMarks
          .deleted(leaf.marks)
          .flatMap(mark => mark.move.filter(_.nonEmpty).map((true, _) -> mark.change))
          .toVector
          .++(
            ReviewMarks
              .inserted(leaf.marks)
              .flatMap(mark => mark.move.filter(_.nonEmpty).map((false, _) -> mark.change))
          )
          .foreach { (key, change) =>
            moves(key) = moves
              .get(key)
              .fold((leaf.id, leaf.id, change))(found => (found._1, leaf.id, found._3))
          }
      }
      moves.foreach { case ((source, name), (start, end, change)) =>
        val id             = fresh()
        val prefix         = if source then "moveFrom" else "moveTo"
        val (starts, ends) = around.getOrElse(start, (Vector.empty, Vector.empty))
        around(start) = (
          starts :+ XElem(
            Wml.w(prefix + "RangeStart"),
            DocxReview.attributes(id, change.author, change.at) :+ XAttr(Wml.w("name"), name)
          ),
          ends
        )
        val (opened, closed) = around.getOrElse(end, (Vector.empty, Vector.empty))
        around(end) = (opened, closed :+ Field.element(prefix + "RangeEnd", "id" -> id.toString))
      }
      first.foreach { (thread, start) =>
        numbers.get(thread).filter(_ => placed.add(thread)).foreach { ids =>
          before(start) = before.getOrElse(start, Vector.empty) ++
            ids.map(id => Field.element("commentRangeStart", "id" -> id.toString))
          val end = last(thread)
          after(end) = ids.map(id => Field.element("commentRangeEnd", "id" -> id.toString)) ++
            ids.map(reference) ++ after.getOrElse(end, Vector.empty)
        }
      }
    }
    val all = threads.map(_._1.id).toSet
    (all -- placed).foreach(_ =>
      losses.add(DocxLossKind.DroppedContent, "a comment whose text is gone")
    )
    placed.toSet

  /** The ranges of moves that begin and end at a piece of text, outside its revisions. */
  def movesAt(id: NodeId): (Vector[XElem], Vector[XElem]) =
    around.getOrElse(id, (Vector.empty, Vector.empty))

  /** The markers before a piece of text: the starts of comment ranges. */
  def markersBefore(id: NodeId): Vector[XElem] = before.getOrElse(id, Vector.empty)

  /** The markers after a piece of text: the ends of ranges and the references of comments. */
  def markersAfter(id: NodeId): Vector[XElem] = after.getOrElse(id, Vector.empty)

  // -------------------------------------------------------------------------------------------
  // The comments part
  // -------------------------------------------------------------------------------------------

  private var paragraphs = 0

  private def paraId(): String =
    paragraphs += 1
    val value = 0x10000000 + paragraphs
    val hex   = Integer.toHexString(value).toUpperCase
    ("0" * (8 - hex.length)) + hex

  /** The comments of the threads the text holds, their text written by `blocks`, and their entries
    * of the extended part: which comment answers which, and whether a thread is resolved.
    */
  def comments(blocks: Vector[NodeId] => Vector[XElem]): (Vector[XElem], Vector[XElem]) =
    val written = threads
      .filter((thread, _) => anchored(thread.id))
      .map { (thread, comments) =>
        var first = Option.empty[String]
        comments.map { (comment, id) =>
          val own     = paraId()
          val content = annotated(blocks(comment.children), own)
          val element = XElem(
            Wml.w("comment"),
            DocxReview.attributes(id, comment.author, comment.at) ++
              Option.when(comment.author.initials.nonEmpty)(
                XAttr(Wml.w("initials"), comment.author.initials)
              ),
            content
          )
          val entry = XElem(
            XName(Wml.W15, "commentEx"),
            Vector(XAttr(XName(Wml.W15, "paraId"), own)) ++
              first.map(parent => XAttr(XName(Wml.W15, "paraIdParent"), parent)) :+
              XAttr(XName(Wml.W15, "done"), if thread.resolved then "1" else "0")
          )
          if first.isEmpty then first = Some(own)
          (element, entry)
        }
      }
      .flatten
    (written.map(_._1), written.map(_._2))

  /** A comment's text with the mark Word begins it with, and the id of its last paragraph. */
  private def annotated(content: Vector[XElem], own: String): Vector[XElem] =
    val style = sheet
      .ofKind(StyleKind.Character)
      .find(_.name.equalsIgnoreCase("annotation reference"))
      .map(_.styleId)
    val mark = XElem(
      Wml.w("r"),
      children = style.toVector.map(found =>
        XElem(Wml.w("rPr"), children = Vector(Field.element("rStyle", "val" -> found.value)))
      ) :+ Field.element("annotationRef")
    )
    val body =
      if content.nonEmpty then content else Vector(XElem(Wml.w("p")))
    val first = body.head
    val begun =
      if first.name != Wml.w("p") then body
      else
        val (own, rest) = first.children.span {
          case found: XElem => found.name == Wml.w("pPr")
          case _            => false
        }
        first.copy(children = (own :+ mark) ++ rest) +: body.tail
    begun.lastIndexWhere(_.name == Wml.w("p")) match
      case -1 => begun
      case at => begun.updated(at, begun(at).withAttribute(XName(Wml.W14, "paraId"), own))

private[docx] object ReviewWriter:

  /** The group of a revision element the export makes: never one of a file's. */
  val Group = "ember.review:"

  def isRevision(wrapper: DocxWrapper): Boolean = wrapper.group.startsWith(Group)

  /** The marks a run's properties do not say: the carriers of the file. */
  private val runCarriers: Set[MarkId] =
    Set(DocxRunExtras.markId, DocxWrap.markId, DocxFieldCode.markId)

  /** What a paragraph's earlier properties do not write: the carriers, the numbering (which
    * `w:numPr` says, as now) and the style (written from the kind).
    */
  private val formatCarriers: Set[PropertyId] = Set(
    DocxParagraphExtras.propertyId,
    DocxBlockWrap.propertyId,
    Numbering.propertyId,
    NumberingRestart.propertyId,
    ParagraphStyle.propertyId
  )

  private val number = "\\bw:id=\"(\\d{1,9})\"".r

  /** One more than the largest number of an annotation the kept content of the file carries. */
  def above(document: DocumentRead): Int =
    val texts = document.nodes.flatMap {
      case foreign: ForeignInlineNode => Iterator.single(foreign.payload.content)
      case foreign: ForeignBlockNode  => Iterator.single(foreign.payload.content)
      case formatted: FormattedNode   =>
        formatted.format.properties.iterator.collect {
          case extras: DocxParagraphExtras => extras.xml
          case extras: DocxTableExtras     => extras.xml
        }
      case _ => Iterator.empty
    }
    texts.foldLeft(0)((largest, text) =>
      number.findAllMatchIn(text).foldLeft(largest)((found, hit) => found.max(hit.group(1).toInt))
    ) + 1

  /** The stories a comment can stand in, each its pieces of text in order: the body, then each
    * note. A header or a footer holds no comment in Word.
    */
  def stories(document: DocumentRead): Vector[Vector[MarkedNode]] =
    val out   = Vector.newBuilder[Vector[MarkedNode]]
    val queue = mutable.Queue(document.childrenOf(document.rootId))
    while queue.nonEmpty do
      val story                           = Vector.newBuilder[MarkedNode]
      def walk(ids: Vector[NodeId]): Unit =
        ids.flatMap(document.node).foreach {
          case note: NoteNode =>
            story += note
            queue.enqueue(note.children)
          case _: HeaderFooterNode                 => ()
          case text: TextNode if text.text.isEmpty => ()
          case element: ElementNode                => walk(element.children)
          case marked: MarkedNode                  => story += marked
          case _                                   => ()
        }
      walk(queue.dequeue())
      out += story.result()
    out.result()
