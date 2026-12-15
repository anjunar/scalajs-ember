package ember.editor.list

import ember.editor.core.*
import ember.editor.format.*

/** The numbering definition a list names (docs/WORD-LEVEL-PLAN.md, 5.4, L1): its look per level
  * comes from the definition, and its level is its nesting depth. A list inside a numbered list
  * that names none takes the definition of the list around it, as a nested list in Word takes the
  * next level of its definition.
  *
  * A list without this property keeps its [[ListKind]] as its look, as in the content profile.
  *
  * @param continues
  *   whether the list goes on counting where the last list or paragraph of its definition stopped,
  *   instead of starting at its own `start`: Word's "continue numbering"
  */
final case class ListNumbering(definition: NumberingId, continues: Boolean = false)
    extends FormatProperty
    with HeadReference:

  def propertyId: PropertyId = ListNumbering.propertyId

  /** The definition, which a copy carries along. */
  def headNodes: Set[NodeId] = Set(NumberingDefinitionNode.nodeIdOf(definition))

/** The descriptor of [[ListNumbering]]: only a list names a definition. */
object ListNumbering extends FormatPropertyType[ListNumbering]("ember.list.numbering/1"):

  override def validate(
      property: ListNumbering,
      node: FormattedNode,
      document: DocumentRead
  ): Vector[Violation] = node match
    case _: ListNode => Vector.empty
    case other       =>
      Vector(Violation.reject(other, "Only a list names a numbering definition.", document))

/** Lists read in numbering terms: the definition a list has, its own or the one around it, and the
  * place of a text block in a numbered list.
  */
object ListNumberings extends NumberingReader:

  /** The definitions in the document's head. */
  def definitions(document: DocumentRead): NumberingSource = NumberingCatalog.of(document)

  /** The definition and the nesting depth of a list: its own definition, otherwise the nearest one
    * of the lists around it; the depth counts the lists around it.
    */
  def definitionOf(document: DocumentRead, list: NodeId): (Option[NumberingId], Int) =
    val lists = (list +: document.ancestorsOf(list)).flatMap(document.node).collect {
      case found: ListNode => found
    }
    (
      lists.iterator.flatMap(_.format.get(ListNumbering)).map(_.definition).nextOption(),
      lists.length - 1
    )

  def listOf(document: DocumentRead, block: NodeId): Option[ListPlace] =
    for
      itemId <- document.parentOf(block)
      item   <- document.node(itemId).collect { case found: ListItemNode => found }
      listId <- document.parentOf(itemId)
      if document.node(listId).exists(_.isInstanceOf[ListNode])
      (definition, depth) = definitionOf(document, listId)
      numbering <- definition
    yield ListPlace(numbering, math.min(depth, 8), item.children.headOption.contains(block))
