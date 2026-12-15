package ember.editor.core

/** A value that names nodes of the head: a paragraph's style, the thread of a comment mark, the
  * story of a note reference (docs/WORD-LEVEL-PLAN.md, sections 5.2.2 and C-WL12).
  *
  * A format property, a text mark or a node extends this trait to say what in the head it depends
  * on. Nothing in the core resolves the names; this is how code that moves content between
  * documents learns what has to travel with it. The clipboard reads it: a copy carries the head
  * nodes its content names, and a paste merges them into the receiving document's head by id.
  *
  * The names are node ids, so a definition in the head is a node and is named by its id. Two
  * documents that mean the same definition give it the same id; a part of which a document has one
  * (a style sheet, the numbering) has a fixed id for that reason.
  */
trait HeadReference:

  /** The head nodes this value names. A name that is not in the head names nothing. */
  def headNodes: Set[NodeId]

object HeadReference:

  /** Every head node a node names: through itself, through its format and through its marks. */
  def namedBy(node: EditorNode): Set[NodeId] =
    val own = node match
      case reference: HeadReference => reference.headNodes
      case _                        => Set.empty[NodeId]
    val format = node match
      case formatted: FormattedNode => named(formatted.format.properties)
      case _                        => Set.empty[NodeId]
    val marks = node match
      case marked: MarkedNode => named(marked.marks.marks)
      case _                  => Set.empty[NodeId]
    own ++ format ++ marks

  private def named(values: Vector[Any]): Set[NodeId] =
    values.iterator.flatMap {
      case reference: HeadReference => reference.headNodes
      case _                        => Set.empty[NodeId]
    }.toSet
