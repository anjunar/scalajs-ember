package ember.editor.docx

/** An expanded name: the namespace a prefix stood for, and the local part. */
private[editor] final case class XName(namespace: String, local: String):
  override def toString: String = if namespace.isEmpty then local else s"{$namespace}$local"

private[editor] final case class XAttr(name: XName, value: String)

/** A node of an XML tree: an element or text. Comments and processing instructions are not kept. */
private[editor] sealed trait XNode

private[editor] final case class XText(value: String) extends XNode

/** An element of an XML tree.
  *
  * @param declared
  *   the namespace declarations the element carried where it was read, prefix to namespace (the
  *   empty prefix for the default namespace). The writer takes them as the preferred prefixes, so
  *   that a preserved fragment comes back with the prefixes it had.
  */
private[editor] final case class XElem(
    name: XName,
    attributes: Vector[XAttr] = Vector.empty,
    children: Vector[XNode] = Vector.empty,
    declared: Vector[(String, String)] = Vector.empty
) extends XNode:

  def attr(attribute: XName): Option[String] =
    attributes.collectFirst { case XAttr(`attribute`, value) => value }

  /** The value of an attribute in no namespace, as content types and relationships have them. */
  def plain(local: String): Option[String] = attr(XName("", local))

  def elements: Vector[XElem] = children.collect { case element: XElem => element }

  def child(element: XName): Option[XElem] = elements.find(_.name == element)

  def childrenNamed(element: XName): Vector[XElem] = elements.filter(_.name == element)

  /** The text of the element and of all its descendants, in order. */
  def text: String =
    val out                     = new java.lang.StringBuilder
    def walk(node: XNode): Unit = node match
      case XText(value)   => out.append(value)
      case element: XElem => element.children.foreach(walk)
    children.foreach(walk)
    out.toString

  def withAttribute(attribute: XName, value: String): XElem =
    copy(attributes = attributes.filterNot(_.name == attribute) :+ XAttr(attribute, value))

  def withoutAttribute(attribute: XName): XElem =
    copy(attributes = attributes.filterNot(_.name == attribute))

  def withChildren(nodes: Vector[XNode]): XElem = copy(children = nodes)

  /** Every element of the subtree, this one first. */
  def descendants: Iterator[XElem] =
    Iterator.single(this) ++ elements.iterator.flatMap(_.descendants)

  /** Whether two elements say the same: names, attributes in any order, elements and text in order;
    * text that is only whitespace between elements and the declarations do not count.
    */
  def same(other: XElem): Boolean =
    def significant(node: XNode) = node match
      case XText(value) => value.exists(c => c != ' ' && c != '\t' && c != '\n' && c != '\r')
      case _            => true
    name == other.name && attributes.toSet == other.attributes.toSet && {
      val mine   = children.filter(significant)
      val theirs = other.children.filter(significant)
      mine.length == theirs.length && mine.lazyZip(theirs).forall {
        case (a: XElem, b: XElem) => a.same(b)
        case (XText(a), XText(b)) => a == b
        case _                    => false
      }
    }

private[editor] object XElem:
  def of(name: XName, attributes: (XName, String)*)(children: XNode*): XElem =
    XElem(name, attributes.map((key, value) => XAttr(key, value)).toVector, children.toVector)
