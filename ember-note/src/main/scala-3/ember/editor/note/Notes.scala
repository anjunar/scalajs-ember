package ember.editor.note

import ember.editor.core.*
import ember.editor.format.{NumberFormat, NumberLabels}
import ember.editor.richtext.{BreakNode, Flow, HeadingNode, ParagraphNode, StoryNode}

/** Whether a note stands at the foot of a page or at the end of the document. */
enum NoteKind:
  case Footnote, Endnote

/** A footnote or an endnote (docs/WORD-LEVEL-PLAN.md, 5.2.4; D-WL165): an opaque inline element in
  * the text of the body, which is its reference mark, and the root of the note's story, whose
  * children are the blocks of the note.
  *
  * To its paragraph it is one unit, as a picture is; its own text is edited on its own. The number
  * a reader sees is derived ([[NoteIndex]]), never stored. Owned through parent and child: copying
  * the paragraph copies its notes, deleting the reference deletes the note, and undo brings it
  * back.
  *
  * @param marks
  *   the formatting of the reference mark, as a run's
  */
final case class NoteNode(
    id: NodeId,
    kind: NoteKind = NoteKind.Footnote,
    children: Vector[NodeId] = Vector.empty,
    marks: MarkSet = MarkSet.empty
) extends OpaqueElementNode
    with StoryNode
    with MarkedNode:

  def withMarks(marks: MarkSet): NoteNode = copy(marks = marks)

object NoteNode extends ElementNodeType[NoteNode]:

  val typeId: NodeTypeId = NodeTypeId("ember.note.note/1")

  def project(node: EditorNode): Option[NoteNode] = node match
    case note: NoteNode => Some(note)
    case _              => None

  def rekey(node: NoteNode, id: NodeId): NoteNode = node.copy(id = id)

  def withChildren(node: NoteNode, children: Vector[NodeId]): NoteNode =
    node.copy(children = children)

  /** Where a note may stand and what it holds (5.2.1): its reference among the inline content of a
    * text block of the body, no note in a note, a header or a comment; blocks in its story.
    */
  override def validate(node: NoteNode, document: DocumentRead): Vector[Violation] =
    val content = node.children.flatMap(document.node).collect {
      case child @ (_: TextNode | _: InlineElementNode | _: OpaqueElementNode | _: BreakNode) =>
        Violation.NodeRejected(node.id, "A note holds blocks.", document.pathTo(child.id))
    }
    val anchored = document.parentOf(node.id).flatMap(document.node) match
      case Some(_: ParagraphNode | _: HeadingNode | _: InlineElementNode) => Vector.empty
      case _ => Vector(Violation.reject(node, "A note is anchored in a block's text.", document))
    val body =
      document.parentOf(node.id) match
        case Some(parent) if Flow.storyOf(document, parent) == document.rootId => Vector.empty
        case _                                                                 =>
          Vector(Violation.reject(node, "A note stands in the text of the body.", document))
    content ++ anchored ++ body

/** The notes of a document in the order of their references, and their numbers.
  *
  * @param footnotes
  *   the footnotes, in the body's order
  * @param endnotes
  *   the endnotes, in the body's order
  * @param labels
  *   the number each note shows, at its reference and before its text
  */
final case class NoteValue(
    footnotes: Vector[NodeId],
    endnotes: Vector[NodeId],
    labels: Map[NodeId, String]
):

  /** The number a note shows. */
  def labelOf(note: NodeId): Option[String] = labels.get(note)

  /** Whether the document has notes. */
  def isEmpty: Boolean = labels.isEmpty

object NoteValue:

  val empty: NoteValue = NoteValue(Vector.empty, Vector.empty, Map.empty)

/** The note index (docs/WORD-LEVEL-PLAN.md, 5.2.4): the numbers of a document's notes, derived and
  * never stored. Footnotes count 1, 2, 3 and endnotes i, ii, iii, each kind on its own, in the
  * order of their references in the body, as Word numbers them by default (D-WL165).
  *
  * A commit that creates, removes, changes or moves no note, and moves no block that holds one,
  * returns the index it had, the same object: a keystroke costs a look at the ids it changed.
  */
object NoteIndex extends DerivedIndex[NoteValue]:

  val name: String = "ember.note.notes"

  val initial: NoteValue = NoteValue.empty

  /** How a kind's notes are numbered. */
  def formatOf(kind: NoteKind): NumberFormat = kind match
    case NoteKind.Footnote => NumberFormat.Decimal
    case NoteKind.Endnote  => NumberFormat.LowerRoman

  /** Every note of the body in the order of its references; a note's own story holds none. */
  def notesOf(document: DocumentRead): Vector[NoteNode] =
    val found                   = Vector.newBuilder[NoteNode]
    def visit(id: NodeId): Unit = document.node(id) match
      case Some(note: NoteNode)       => found += note
      case Some(_: OpaqueElementNode) => ()
      case Some(element: ElementNode) => element.children.foreach(visit)
      case _                          => ()
    visit(document.rootId)
    found.result()

  def compute(document: DocumentRead): NoteValue =
    val notes = notesOf(document)
    if notes.isEmpty then NoteValue.empty
    else
      val footnotes = notes.filter(_.kind == NoteKind.Footnote).map(_.id)
      val endnotes  = notes.filter(_.kind == NoteKind.Endnote).map(_.id)
      def numbered(ids: Vector[NodeId], kind: NoteKind) =
        ids.zipWithIndex.map((id, index) => id -> NumberLabels.number(index + 1, formatOf(kind)))
      NoteValue(
        footnotes,
        endnotes,
        (numbered(footnotes, NoteKind.Footnote) ++ numbered(endnotes, NoteKind.Endnote)).toMap
      )

  private def holdsNote(document: DocumentRead, id: NodeId): Boolean =
    document.node(id) match
      case Some(_: NoteNode)          => true
      case Some(_: OpaqueElementNode) => false
      case Some(element: ElementNode) => element.children.exists(holdsNote(document, _))
      case _                          => false

  override def update(
      previous: NoteValue,
      document: DocumentRead,
      changes: ChangeSet
  ): NoteValue =
    if changes.documentReplaced then compute(document)
    else
      def isNote(id: NodeId) =
        previous.labels.contains(id) || document.node(id).exists(_.isInstanceOf[NoteNode])
      val reached =
        changes.created.exists(isNote) || changes.removed.exists(isNote) ||
          changes.updated.exists(isNote) || changes.moved.exists(holdsNote(document, _))
      if !reached then previous
      else
        val next = compute(document)
        if next == previous then previous else next

  /** The notes whose number changed, came or went. */
  def invalidated(before: NoteValue, after: NoteValue): Set[NodeId] =
    if before eq after then Set.empty
    else
      (before.labels.keySet ++ after.labels.keySet).filter(id =>
        before.labels.get(id) != after.labels.get(id)
      )

/** Where the views find the numbers of the notes of the document they draw: the [[NoteIndex]] of a
  * session this object follows, or the numbers computed from the document, kept for as long as the
  * same document is asked about. The twin of `NumberingLabels`.
  */
final class NoteLabels:

  @volatile private var followed: Vector[EditorSession]             = Vector.empty
  @volatile private var computed: Option[(DocumentRead, NoteValue)] = None

  /** Reads the numbers of this session's documents from its index. */
  def follow(session: EditorSession): Unit = synchronized {
    if !followed.contains(session) then followed = followed :+ session
  }

  /** Stops reading from this session. */
  def unfollow(session: EditorSession): Unit = synchronized {
    followed = followed.filterNot(_ eq session)
  }

  /** The notes of a document. */
  def of(document: DocumentRead): NoteValue =
    followed.iterator
      .filter(_.document eq document)
      .flatMap(_.state.fields.get(NoteIndex))
      .nextOption()
      .getOrElse(
        computed match
          case Some((known, value)) if known eq document => value
          case _                                         =>
            val value = NoteIndex.compute(document)
            computed = Some(document -> value)
            value
      )

  /** The number a note of a document shows; `*` for a note the document does not number. */
  def labelOf(document: DocumentRead, note: NodeId): String =
    of(document).labelOf(note).getOrElse("*")

object NoteLabels:

  /** One for a whole application, as the views of every editor can share it. */
  val shared: NoteLabels = new NoteLabels
