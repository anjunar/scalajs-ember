package ember.editor.docx

import ember.editor.core.*
import ember.editor.review.*

import scala.collection.mutable

/** Comments and tracked changes in WordprocessingML (docs/WORD-LEVEL-PLAN.md, appendix B; DX4).
  *
  * Where the schema has the review's nodes, the import maps `w:ins`, `w:del`, `w:moveFrom` and
  * `w:moveTo` to the marks [[Inserted]] and [[Deleted]], `w:rPrChange` to [[Reformatted]], the
  * revisions of a paragraph's mark, of its properties and of a row to the review's properties, the
  * setting `w:trackRevisions` to [[TrackChangesNode]], and the comments part with its extended part
  * to threads in the head whose ranges are the mark [[CommentRefs]]. Without them, a profile keeps
  * all of it as DX1 did. The export writes the same elements back; a change's number and a
  * comment's are the file's business and are made anew.
  */
private[docx] object DocxReview:

  val CommentsType =
    "application/vnd.openxmlformats-officedocument.wordprocessingml.comments+xml"
  val CommentsExtendedType =
    "application/vnd.openxmlformats-officedocument.wordprocessingml.commentsExtended+xml"
  val CommentsRel = "http://schemas.openxmlformats.org/officeDocument/2006/relationships/comments"
  val CommentsExtendedRel =
    "http://schemas.microsoft.com/office/2011/relationships/commentsExtended"

  /** Word's durable ids and the dates of its newer comments: keyed by the paragraphs of comments
    * that the export makes anew, so wrong after it. Word makes them again.
    */
  val regenerated: Set[String] = Set(
    "http://schemas.microsoft.com/office/2016/09/relationships/commentsIds",
    "http://schemas.microsoft.com/office/2018/08/relationships/commentsExtensible"
  )

  /** Whether a schema has the review's nodes: then comments and changes are mapped. */
  def mapped(schema: Schema): Boolean =
    schema.knows(TrackChangesNode.typeId) && schema.knows(CommentsNode.typeId) &&
      schema.knows(CommentThreadNode.typeId) && schema.knows(CommentNode.typeId)

  /** The author an element names. Word has no ids for people: the name is the id, and Word writes
    * `Author` where it knows no name.
    */
  def author(element: XElem, initials: Boolean = false): Author =
    val name = element.attr(Wml.w("author")).map(_.trim).filter(_.nonEmpty).getOrElse("Author")
    Author(
      name,
      name,
      if initials then element.attr(Wml.w("initials")).map(_.trim).getOrElse("") else ""
    )

  /** The date an element names, in whole seconds: the export writes no fractions. */
  def date(element: XElem): Option[Timestamp] =
    element.attr(Wml.w("date")).flatMap(Timestamp.parse).map(whole)

  def whole(at: Timestamp): Timestamp =
    Timestamp(at.epochMillis - Math.floorMod(at.epochMillis, 1000L))

  /** The name the file writes for an author. */
  def nameOf(author: Author): String = if author.name.nonEmpty then author.name else author.id

  /** The attributes of a revision: its number, its author and its date. */
  def attributes(id: Int, author: Author, at: Option[Timestamp]): Vector[XAttr] =
    Vector(XAttr(Wml.w("id"), id.toString), XAttr(Wml.w("author"), nameOf(author))) ++
      at.map(time => XAttr(Wml.w("date"), whole(time).iso))

  /** Whether the settings say that changes are tracked. */
  def tracking(settings: Option[XElem]): Boolean =
    settings
      .flatMap(_.child(Wml.w("trackRevisions")))
      .exists(found => Values.onOff(found.attr(Wml.w("val"))))

  /** `settings` saying whether changes are tracked: the file's element while it says the same. */
  def withTracking(settings: XElem, on: Boolean): XElem =
    if tracking(Some(settings)) == on then settings
    else
      val kept = settings.children.filter {
        case found: XElem => found.name != Wml.w("trackRevisions")
        case _            => true
      }
      settings.copy(children =
        if on then
          DocxSections.inserted(kept, Field.element("trackRevisions"), DocxSections.settingsOrder)
        else kept
      )

  // -------------------------------------------------------------------------------------------
  // Restrict Editing (WL10, D-WL246)
  // -------------------------------------------------------------------------------------------

  /** Whether a schema has the protection: then `w:documentProtection` is mapped. */
  def protecting(schema: Schema): Boolean = schema.knows(ProtectionNode.typeId)

  /** The protection the settings name: `w:documentProtection` with a restriction Ember knows, and
    * the hash of its password in either form Word writes, the transitional `w:hash` with
    * `w:cryptAlgorithmSid` or the newer `w:hashValue` with `w:algorithmName`. A hash of an
    * algorithm Ember does not know is kept as it is and matches no password.
    */
  def protection(settings: Option[XElem]): Option[ProtectionNode] =
    settings.flatMap(_.child(Wml.w("documentProtection"))).flatMap { element =>
      def attribute(local: String) = element.attr(Wml.w(local)).map(_.trim).filter(_.nonEmpty)
      attribute("edit").flatMap(EditingRestriction.named).map { restriction =>
        val transitional = for
          hash <- attribute("hash")
          salt <- attribute("salt")
        yield ProtectionHash(
          attribute("cryptAlgorithmSid")
            .flatMap(_.toIntOption)
            .flatMap(ProtectionHash.algorithmOfSid)
            .getOrElse("sid:" + attribute("cryptAlgorithmSid").getOrElse("")),
          hash,
          salt,
          attribute("cryptSpinCount").flatMap(_.toIntOption).getOrElse(0)
        )
        val newer = for
          hash      <- attribute("hashValue")
          salt      <- attribute("saltValue")
          algorithm <- attribute("algorithmName")
        yield ProtectionHash(
          algorithm,
          hash,
          salt,
          attribute("spinCount").flatMap(_.toIntOption).getOrElse(0)
        )
        ProtectionNode(
          ProtectionNode.fixedId,
          restriction,
          Values.onOff(element.attr(Wml.w("enforcement"))),
          transitional.orElse(newer)
        )
      }
    }

  /** The attributes of `w:documentProtection` that say what Ember maps. */
  private val protectionAttributes: Set[String] = Set(
    "edit",
    "enforcement",
    "cryptProviderType",
    "cryptAlgorithmClass",
    "cryptAlgorithmType",
    "cryptAlgorithmSid",
    "cryptSpinCount",
    "hash",
    "salt",
    "algorithmName",
    "hashValue",
    "saltValue",
    "spinCount"
  )

  /** `settings` with the document's protection: the file's element while it says the same, else one
    * written as Word 2013 writes it, with the file's other attributes (its formatting restriction).
    */
  def withProtection(settings: XElem, protection: Option[ProtectionNode]): XElem =
    if DocxReview.protection(Some(settings)) == protection then settings
    else
      val found = settings.child(Wml.w("documentProtection"))
      val kept  = settings.children.filter {
        case element: XElem => element.name != Wml.w("documentProtection")
        case _              => true
      }
      protection match
        case None       => settings.copy(children = kept)
        case Some(node) =>
          val others = found.toVector
            .flatMap(_.attributes)
            .filterNot(attribute =>
              attribute.name.namespace == Wml.W && protectionAttributes(attribute.name.local)
            )
          val password = node.password.toVector.flatMap { hash =>
            val sid = ProtectionHash.sidOf(hash.algorithm)
            sid.fold(
              Vector(
                "algorithmName" -> hash.algorithm,
                "hashValue"     -> hash.hash,
                "saltValue"     -> hash.salt,
                "spinCount"     -> hash.spinCount.toString
              )
            )(sid =>
              Vector(
                "cryptProviderType"   -> (if sid == 4 then "rsaFull" else "rsaAES"),
                "cryptAlgorithmClass" -> "hash",
                "cryptAlgorithmType"  -> "typeAny",
                "cryptAlgorithmSid"   -> sid.toString,
                "cryptSpinCount"      -> hash.spinCount.toString,
                "hash"                -> hash.hash,
                "salt"                -> hash.salt
              )
            )
          }
          val element = Field.element(
            "documentProtection",
            (Vector(
              "edit"        -> node.restriction.wordName,
              "enforcement" -> (if node.enforced then "1" else "0")
            ) ++ password)*
          )
          settings.copy(children =
            DocxSections.inserted(
              kept,
              element.copy(attributes = element.attributes ++ others),
              DocxSections.settingsOrder
            )
          )

  /** The revision elements of a run's properties and of a paragraph's mark. */
  val markRevisions: Set[XName] = Set("ins", "del", "moveFrom", "moveTo").map(Wml.w)

  /** `element` without its children of these names. */
  def without(element: XElem, names: XName => Boolean): XElem =
    element.copy(children = element.children.filter {
      case child: XElem => !names(child.name)
      case _            => true
    })

  /** Deleted text as text: `w:delText` and `w:delInstrText` read as `w:t` and `w:instrText`. */
  def undeleted(element: XElem): XElem =
    val renamed =
      if element.name == Wml.w("delText") then element.copy(name = Wml.w("t"))
      else if element.name == Wml.w("delInstrText") then element.copy(name = Wml.w("instrText"))
      else element
    if !renamed.children.exists(_.isInstanceOf[XElem]) then renamed
    else
      renamed.copy(children = renamed.children.map {
        case child: XElem => undeleted(child)
        case other        => other
      })

  /** Text as deleted text, the twin of [[undeleted]]. */
  def deleted(element: XElem): XElem =
    val renamed =
      if element.name == Wml.w("t") then element.copy(name = Wml.w("delText"))
      else if element.name == Wml.w("instrText") then element.copy(name = Wml.w("delInstrText"))
      else element
    if !renamed.children.exists(_.isInstanceOf[XElem]) then renamed
    else
      renamed.copy(children = renamed.children.map {
        case child: XElem => deleted(child)
        case other        => other
      })

  /** The marks of a piece of a line; a link has none of its own. */
  def marksOf(inline: Inline): MarkSet = inline match
    case Inline.Text(_, marks)       => marks
    case Inline.Break(_, marks)      => marks
    case foreign: Inline.Foreign     => foreign.marks
    case Inline.Field(_, marks)      => marks
    case Inline.Note(_, _, marks)    => marks
    case Inline.Picture(_, _, marks) => marks
    case box: Inline.TextBox         => box.marks
    case _: Inline.Link              => MarkSet.empty

  /** A piece of a line with `marks` in place of its own; a link stays as it is. */
  def withMarks(inline: Inline, marks: MarkSet): Inline = inline match
    case Inline.Text(text, _)             => Inline.Text(text, marks)
    case Inline.Break(kind, _)            => Inline.Break(kind, marks)
    case foreign: Inline.Foreign          => foreign.copy(marks = marks)
    case Inline.Field(read, _)            => Inline.Field(read, marks)
    case Inline.Note(kind, blocks, _)     => Inline.Note(kind, blocks, marks)
    case Inline.Picture(read, drawing, _) => Inline.Picture(read, drawing, marks)
    case box: Inline.TextBox              => box.copy(marks = marks)
    case link: Inline.Link                => link

  /** `inline` with `mark`, on every piece of it. */
  def marked(inline: Inline, mark: TextMark): Inline = inline match
    case Inline.Text(text, marks)             => Inline.Text(text, marks + mark)
    case Inline.Break(kind, marks)            => Inline.Break(kind, marks + mark)
    case foreign: Inline.Foreign              => foreign.copy(marks = foreign.marks + mark)
    case Inline.Link(target, children)        => Inline.Link(target, children.map(marked(_, mark)))
    case Inline.Field(read, marks)            => Inline.Field(read, marks + mark)
    case Inline.Note(kind, blocks, marks)     => Inline.Note(kind, blocks, marks + mark)
    case Inline.Picture(read, drawing, marks) => Inline.Picture(read, drawing, marks + mark)
    // A text box in a tracked change stays the foreign object it was (WL9).
    case box: Inline.TextBox => marked(box.fallback, mark)

  /** The tag of a marker the review maps: comment ranges and references, the ranges of moves. */
  def markerTag(marker: XElem): String =
    val id = marker.attr(Wml.w("id")).getOrElse("")
    marker.name.local match
      case "commentRangeStart" | "commentRangeEnd" | "commentReference" | "moveFromRangeEnd" |
          "moveToRangeEnd" =>
        marker.name.local + ":" + id
      case "moveFromRangeStart" | "moveToRangeStart" =>
        marker.name.local + ":" + id + ":" + marker.attr(Wml.w("name")).getOrElse("")
      case _ => ""

  /** The review's names settled once the document is read (D-WL203): each thread's stand-in id
    * replaced by `threads`, and the changes named "r1", "r2" … in the order `order` holds them, the
    * marks and properties of one node in their own order. A revision that held nothing names no
    * change, and Word may nest an insertion in a move or the other way round: the names do not
    * depend on either, so that a round trip gives the same ones.
    */
  def settled(order: Vector[EditorNode], threads: Map[NodeId, NodeId]): EditorNode => EditorNode =
    val names                        = mutable.HashMap.empty[String, String]
    def name(change: Change): Change =
      change.copy(id = names.getOrElseUpdate(change.id, s"r${names.size + 1}"))
    def mark(found: TextMark): TextMark = found match
      case Inserted(change, move)      => Inserted(name(change), move)
      case Deleted(change, move)       => Deleted(name(change), move)
      case Reformatted(change, before) => Reformatted(name(change), before)
      case CommentRefs(ids)            => CommentRefs(ids.map(id => threads.getOrElse(id, id)))
      case other                       => other
    def property(found: FormatProperty): FormatProperty = found match
      case ParagraphInserted(change)           => ParagraphInserted(name(change))
      case ParagraphDeleted(change)            => ParagraphDeleted(name(change))
      case FormatChanged(change, before, kind) => FormatChanged(name(change), before, kind)
      case RowInserted(change)                 => RowInserted(name(change))
      case RowDeleted(change)                  => RowDeleted(name(change))
      case other                               => other
    def renamed(node: EditorNode): EditorNode =
      val marked = node match
        case found: MarkedNode if found.marks.markIds.exists(ReviewMarks.ids) =>
          found.withMarks(MarkSet.from(found.marks.marks.map(mark)))
        case other => other
      marked match
        case found: FormattedNode if found.format.ids.exists(ReviewProperties.ids) =>
          found.withFormat(FormatSet.from(found.format.properties.map(property)))
        case other => other
    // Named in the document's order first, so that the names do not depend on the order the
    // nodes are then renamed in.
    order.foreach(renamed)
    renamed

/** A paragraph's format changed: what it was, read with the paragraph and made a property when the
  * paragraph is built, which knows the style sheet. Never in a document.
  */
private[docx] final case class PendingFormatChange(
    change: Change,
    values: Vector[ember.editor.core.FormatProperty],
    style: Option[ember.editor.format.StyleId]
) extends FormatProperty:
  def propertyId: PropertyId = PendingFormatChange.propertyId

private[docx] object PendingFormatChange:
  val propertyId: PropertyId = PropertyId("ember.docx.pending-format-change")

/** What the import needs of the review while it reads: the changes, each revision under a name of
  * its own until [[DocxReview.settled]] names them, and the stand-in ids of the threads the
  * comments belong to.
  */
private[docx] final class ReviewRead(threads: Map[String, NodeId]):

  private var count = 0

  /** A change of the revision `element`. */
  def change(element: XElem): Change =
    count += 1
    Change(s"r$count", DocxReview.author(element), DocxReview.date(element))

  /** A name to set apart the part of a change inside one link. */
  def part(): String =
    count += 1
    s"~$count"

  /** The thread of a comment of the comments part. */
  def threadOf(id: String): Option[NodeId] = threads.get(id)

/** Ranges over a story (DX4): the comment ranges become [[CommentRefs]] on what they hold, the
  * ranges of moves name the moves inside them, and a comment without a range takes the character
  * after its reference, or the one before it at a paragraph's end (D-WL197). The markers it reads
  * leave the text; a marker of a comment the comments part does not have stays where it stands.
  */
private[docx] final class ReviewPass(
    review: ReviewRead,
    anchored: mutable.HashSet[NodeId],
    comments: Boolean = true
):

  private val open      = mutable.LinkedHashMap.empty[String, NodeId]
  private val pending   = mutable.HashSet.empty[NodeId]
  private val movesFrom = mutable.LinkedHashMap.empty[String, String]
  private val movesTo   = mutable.LinkedHashMap.empty[String, String]

  def blocks(items: Vector[Block]): Vector[Block] = items.map(block)

  private def block(item: Block): Block = item match
    case paragraph: Block.Paragraph => paragraph.copy(inlines = line(paragraph.inlines))
    case table: Block.Table         =>
      table.copy(rows =
        table.rows.map(row =>
          row.copy(cells = row.cells.map(cell => cell.copy(blocks = blocks(cell.blocks))))
        )
      )
    case section: Block.Section =>
      section.copy(stories =
        section.stories.map(story =>
          story.copy(blocks =
            new ReviewPass(review, anchored, comments = false).blocks(story.blocks)
          )
        )
      )
    case other => other

  private def line(items: Vector[Inline]): Vector[Inline] =
    val out    = mutable.ArrayBuffer.empty[Inline]
    val points = mutable.ArrayBuffer.empty[(Int, NodeId)]
    def known(id: String)(apply: NodeId => Unit, otherwise: => Unit): Unit =
      review.threadOf(id) match
        case Some(thread) => apply(thread)
        case None         => otherwise
    def range(rest: String): (String, String) =
      val (id, name) = rest.span(_ != ':')
      (id, name.drop(1))
    items.foreach {
      case foreign: Inline.Foreign if foreign.tag.nonEmpty =>
        val tag = foreign.tag
        if tag.startsWith("commentRangeStart:") then
          val id = tag.stripPrefix("commentRangeStart:")
          // A thread holds one range, its first: Word gives a reply the range of the comment it
          // answers, and a second range would not come back as written (D-WL204).
          known(id)(
            thread =>
              if comments && !anchored(thread) && !open.valuesIterator.contains(thread) then
                open(id) = thread,
            out += annotated(foreign)
          )
        else if tag.startsWith("commentRangeEnd:") then
          val id = tag.stripPrefix("commentRangeEnd:")
          known(id)(_ => open.remove(id), out += annotated(foreign))
        else if tag.startsWith("commentReference:") then
          known(tag.stripPrefix("commentReference:"))(
            thread =>
              if comments && !anchored(thread) && !pending(thread) then
                pending += thread
                points += ((out.length, thread)),
            out += annotated(foreign)
          )
        else if tag.startsWith("moveFromRangeStart:") then
          val (id, name) = range(tag.stripPrefix("moveFromRangeStart:"))
          movesFrom(id) = name
        else if tag.startsWith("moveToRangeStart:") then
          val (id, name) = range(tag.stripPrefix("moveToRangeStart:"))
          movesTo(id) = name
        else if tag.startsWith("moveFromRangeEnd:") then
          movesFrom.remove(tag.stripPrefix("moveFromRangeEnd:"))
        else if tag.startsWith("moveToRangeEnd:") then
          movesTo.remove(tag.stripPrefix("moveToRangeEnd:"))
        else out += annotated(foreign)
      case Inline.Link(target, children) => out += Inline.Link(target, line(children))
      case other                         => out += annotated(other)
    }
    // From the last to the first, so that a split leaves the places before it as they were.
    points.reverseIterator.foreach((at, thread) => anchor(out, at, thread))
    val pieces = joined(out.toVector)
    // A change does not cross the edge of a link: what stands in a link, and what stands between
    // two, is a part of its own (D-WL205).
    if !pieces.exists(_.isInstanceOf[Inline.Link]) then pieces
    else
      var part = ""
      pieces.map {
        case link: Inline.Link =>
          val inside = review.part()
          part = review.part()
          apart(link, inside)
        case other => if part.isEmpty then other else apart(other, part)
      }

  /** Pieces side by side of one author's change of one kind at one time are one change (D-WL206):
    * Word may write as one run what Ember holds as pieces, and the export writes each piece as a
    * run with a revision of its own, which reads back as changes side by side.
    */
  private def joined(items: Vector[Inline]): Vector[Inline] =
    val names                               = mutable.HashMap.empty[String, String]
    var before                              = MarkSet.empty
    def same(change: Change, other: Change) =
      change.id != other.id && change.author == other.author && change.at == other.at
    def name(change: Change, previous: Option[Change]): Change =
      names.get(change.id).orElse(previous.filter(same(change, _)).map(_.id)) match
        case Some(id) =>
          names(change.id) = id
          change.copy(id = id)
        case None => change
    def join(mark: TextMark): TextMark = mark match
      case Inserted(change, move) =>
        Inserted(
          name(change, ReviewMarks.inserted(before).filter(_.move == move).map(_.change)),
          move
        )
      case Deleted(change, move) =>
        Deleted(
          name(change, ReviewMarks.deleted(before).filter(_.move == move).map(_.change)),
          move
        )
      case Reformatted(change, previous) =>
        Reformatted(
          name(
            change,
            ReviewMarks.reformatted(before).filter(_.previous == previous).map(_.change)
          ),
          previous
        )
      case other => other
    items.map {
      case link: Inline.Link =>
        before = MarkSet.empty
        link
      case inline =>
        val marks = DocxReview.marksOf(inline)
        if !marks.markIds.exists(ReviewMarks.changeIds) then
          before = marks
          inline
        else
          val renamed = MarkSet.from(marks.marks.map(join))
          before = renamed
          DocxReview.withMarks(inline, renamed)
    }

  /** `inline` with its changes set apart as `part`. Word's hyperlink holds revisions, never the
    * other way round, so the export writes a change on both sides of a link's edge as two; the
    * import reads it as the export will write it (D-WL205).
    */
  private def apart(inline: Inline, part: String): Inline =
    def split(marks: MarkSet): MarkSet =
      if !marks.markIds.exists(ReviewMarks.changeIds) then marks
      else
        MarkSet.from(marks.marks.map {
          case Inserted(change, move)      => Inserted(change.copy(id = change.id + part), move)
          case Deleted(change, move)       => Deleted(change.copy(id = change.id + part), move)
          case Reformatted(change, before) =>
            Reformatted(change.copy(id = change.id + part), before)
          case other => other
        })
    inline match
      case Inline.Text(text, marks)             => Inline.Text(text, split(marks))
      case Inline.Break(kind, marks)            => Inline.Break(kind, split(marks))
      case foreign: Inline.Foreign              => foreign.copy(marks = split(foreign.marks))
      case Inline.Field(read, marks)            => Inline.Field(read, split(marks))
      case Inline.Note(kind, content, marks)    => Inline.Note(kind, content, split(marks))
      case Inline.Picture(read, drawing, marks) => Inline.Picture(read, drawing, split(marks))
      case box: Inline.TextBox                  => box.copy(marks = split(box.marks))
      case Inline.Link(target, children)        => Inline.Link(target, children.map(apart(_, part)))

  /** `inline` in the open comment ranges, its moves named. */
  private def annotated(inline: Inline): Inline =
    val withMoves = inline match
      case Inline.Note(kind, content, marks) =>
        Inline.Note(kind, new ReviewPass(review, anchored, comments).blocks(content), named(marks))
      case Inline.Text(text, marks)             => Inline.Text(text, named(marks))
      case Inline.Break(kind, marks)            => Inline.Break(kind, named(marks))
      case foreign: Inline.Foreign              => foreign.copy(marks = named(foreign.marks))
      case Inline.Field(read, marks)            => Inline.Field(read, named(marks))
      case Inline.Picture(read, drawing, marks) => Inline.Picture(read, drawing, named(marks))
      case box: Inline.TextBox                  => box.copy(marks = named(box.marks))
      case link: Inline.Link                    => link
    if open.isEmpty then withMoves
    else
      val threads = open.valuesIterator.toSet
      withMoves match
        case Inline.Text("", _) => withMoves
        case _                  =>
          anchored ++= threads
          withRefs(withMoves, threads)

  private def named(marks: MarkSet): MarkSet =
    def name(ranges: mutable.LinkedHashMap[String, String]) =
      ranges.lastOption.map(_._2).filter(_.nonEmpty)
    val inserted = ReviewMarks.inserted(marks).filter(_.move.contains("")) match
      case Some(mark) => marks + mark.copy(move = name(movesTo))
      case None       => marks
    ReviewMarks.deleted(inserted).filter(_.move.contains("")) match
      case Some(mark) => inserted + mark.copy(move = name(movesFrom))
      case None       => inserted

  private def withRefs(inline: Inline, threads: Set[NodeId]): Inline =
    def add(marks: MarkSet) = marks + CommentRefs(ReviewMarks.comments(marks) ++ threads)
    inline match
      case Inline.Text(text, marks)             => Inline.Text(text, add(marks))
      case Inline.Break(kind, marks)            => Inline.Break(kind, add(marks))
      case foreign: Inline.Foreign              => foreign.copy(marks = add(foreign.marks))
      case Inline.Field(read, marks)            => Inline.Field(read, add(marks))
      case Inline.Note(kind, content, marks)    => Inline.Note(kind, content, add(marks))
      case Inline.Picture(read, drawing, marks) => Inline.Picture(read, drawing, add(marks))
      case box: Inline.TextBox                  => box.copy(marks = add(box.marks))
      case Inline.Link(target, children) => Inline.Link(target, children.map(withRefs(_, threads)))

  /** A comment without a range on the character after `at`, else on the one before it. */
  private def anchor(out: mutable.ArrayBuffer[Inline], at: Int, thread: NodeId): Unit =
    def width(text: String, fromEnd: Boolean): Int =
      val char = if fromEnd then text.charAt(text.length - 1) else text.charAt(0)
      if text.length > 1 && (if fromEnd then char.isLowSurrogate else char.isHighSurrogate) then 2
      else 1
    val after = (at until out.length).find(index =>
      out(index) match
        case Inline.Text(text, _) => text.nonEmpty
        case _                    => false
    )
    val before = (at - 1 to 0 by -1).find(index =>
      out(index) match
        case Inline.Text(text, _) => text.nonEmpty
        case _                    => false
    )
    after.map(_ -> false).orElse(before.map(_ -> true)).foreach { (index, fromEnd) =>
      val Inline.Text(text, marks) = out(index): @unchecked
      val cut                      =
        if fromEnd then text.length - width(text, fromEnd = true) else width(text, fromEnd = false)
      val (head, tail) = text.splitAt(cut)
      val refs         = marks + CommentRefs(ReviewMarks.comments(marks) + thread)
      val pieces       =
        if fromEnd then Vector(head -> marks, tail -> refs) else Vector(head -> refs, tail -> marks)
      out.remove(index)
      out.insertAll(
        index,
        pieces.collect { case (piece, set) if piece.nonEmpty => Inline.Text(piece, set) }
      )
      anchored += thread
    }

/** The comments part and its extended part as the import reads them (DX4): which comment belongs to
  * which thread, each thread under an id of its own, and whether it is resolved. A reply names the
  * last paragraph of the comment it answers (`w15:paraIdParent`); a comment the extended part does
  * not name begins a thread of its own.
  */
private[docx] final class CommentReader(root: XElem, extended: Option[XElem]):

  private val W14ParaId = XName(Wml.W14, "paraId")

  /** The comments by their id, in the order of the part; of two of one id the first. */
  val comments: Vector[(String, XElem)] =
    root.elements
      .filter(_.name == Wml.w("comment"))
      .flatMap(element => element.attr(Wml.w("id")).map(_ -> element))
      .distinctBy(_._1)

  private val byId: Map[String, XElem] = comments.toMap

  private def paraIdOf(comment: XElem): Option[String] =
    comment.elements.filter(_.name == Wml.w("p")).lastOption.flatMap(_.attr(W14ParaId))

  private val entries: Map[String, (Option[String], Boolean)] =
    extended.toVector
      .flatMap(_.elements)
      .filter(_.name == XName(Wml.W15, "commentEx"))
      .flatMap { entry =>
        entry
          .attr(XName(Wml.W15, "paraId"))
          .map(
            _ -> (
              entry.attr(XName(Wml.W15, "paraIdParent")),
              entry.attr(XName(Wml.W15, "done")).exists(value => Values.onOff(Some(value)))
            )
          )
      }
      .toMap

  private val byParaId: Map[String, String] =
    comments.flatMap((id, comment) => paraIdOf(comment).map(_ -> id)).toMap

  private def rootOf(id: String, seen: Set[String] = Set.empty): String =
    val parent = byId
      .get(id)
      .flatMap(paraIdOf)
      .flatMap(entries.get)
      .flatMap(_._1)
      .flatMap(byParaId.get)
      .filterNot(found => found == id || seen(found))
    parent.fold(id)(found => rootOf(found, seen + id))

  /** The threads, each its comments' ids with the first one first, in the order of their first. */
  val threads: Vector[Vector[String]] =
    val grouped = mutable.LinkedHashMap.empty[String, Vector[String]]
    comments.foreach((id, _) => grouped(rootOf(id)) = grouped.getOrElse(rootOf(id), Vector.empty))
    comments.foreach { (id, _) =>
      val first = rootOf(id)
      if id != first then grouped(first) = grouped(first) :+ id
    }
    grouped.toVector.map((first, replies) => first +: replies)

  /** A stand-in id of each thread, by the id of its first comment, until the text is read: only a
    * thread the text holds takes an id of the generator, so that a comment the import drops changes
    * no other id and a round trip issues the same ones.
    */
  val threadIds: Map[String, NodeId] =
    threads.map(thread => thread.head -> NodeId(s"ember.docx.thread:${thread.head}")).toMap

  /** The thread of each comment. */
  val threadOf: Map[String, NodeId] =
    threads.flatMap(thread => thread.map(_ -> threadIds(thread.head))).toMap

  /** Whether a thread is resolved: its first comment says it is done. */
  def resolved(first: String): Boolean =
    byId
      .get(first)
      .flatMap(paraIdOf)
      .flatMap(entries.get)
      .exists(_._2)

  def element(id: String): Option[XElem] = byId.get(id)
