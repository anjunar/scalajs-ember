package ember.editor.core

// Node types without any rule of their own, for the tests that drive the seven primitive
// operations directly. The operations keep structure and know no schema: what a paragraph may hold
// is judged at the commit, not here. So these types accept any child, and what the tests see fail
// can only be the core's own rules.

/** A head part with children that takes anything. */
final case class LooseSheet(id: NodeId, children: Vector[NodeId])
    extends ElementNode
    with HeadPartNode

object LooseSheet extends ElementNodeType[LooseSheet]:
  val typeId: NodeTypeId                            = NodeTypeId("ember.test.loose-sheet/1")
  def project(node: EditorNode): Option[LooseSheet] = node match
    case sheet: LooseSheet => Some(sheet)
    case _                 => None
  def rekey(node: LooseSheet, id: NodeId): LooseSheet                      = node.copy(id = id)
  def withChildren(node: LooseSheet, children: Vector[NodeId]): LooseSheet =
    node.copy(children = children)

/** A head part without children. */
final case class LoosePart(id: NodeId, label: String) extends HeadPartNode

object LoosePart extends NodeType[LoosePart]:
  val typeId: NodeTypeId                           = NodeTypeId("ember.test.loose-part/1")
  def project(node: EditorNode): Option[LoosePart] = node match
    case part: LoosePart => Some(part)
    case _               => None
  def rekey(node: LoosePart, id: NodeId): LoosePart = node.copy(id = id)

/** An opaque element that takes anything: a note, as far as structure goes. */
final case class LooseBox(id: NodeId, children: Vector[NodeId]) extends OpaqueElementNode

object LooseBox extends ElementNodeType[LooseBox]:
  val typeId: NodeTypeId                          = NodeTypeId("ember.test.loose-box/1")
  def project(node: EditorNode): Option[LooseBox] = node match
    case box: LooseBox => Some(box)
    case _             => None
  def rekey(node: LooseBox, id: NodeId): LooseBox                      = node.copy(id = id)
  def withChildren(node: LooseBox, children: Vector[NodeId]): LooseBox =
    node.copy(children = children)

/** A plain container that takes anything. */
final case class LooseGroup(id: NodeId, children: Vector[NodeId]) extends ElementNode

object LooseGroup extends ElementNodeType[LooseGroup]:
  val typeId: NodeTypeId                            = NodeTypeId("ember.test.loose-group/1")
  def project(node: EditorNode): Option[LooseGroup] = node match
    case group: LooseGroup => Some(group)
    case _                 => None
  def rekey(node: LooseGroup, id: NodeId): LooseGroup                      = node.copy(id = id)
  def withChildren(node: LooseGroup, children: Vector[NodeId]): LooseGroup =
    node.copy(children = children)
