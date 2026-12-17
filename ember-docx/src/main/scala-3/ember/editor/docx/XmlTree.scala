package ember.editor.docx

/** XML text to a tree and back (docs/WORD-LEVEL-PLAN.md, 5.10, layer 2).
  *
  * The tree is what the mapping reads and what preserved fragments are: a part is at most
  * [[DocxLimits.maxEntryBytes]] long, and its tree is built without recursion, so that a deep part
  * ends as [[XmlProblem.TooDeep]] and never as a stack overflow.
  *
  * '''Markup compatibility.''' Five attributes of ECMA-376 part 3 name namespaces by their prefixes
  * in their values: `mc:Ignorable` and `mc:MustUnderstand` hold prefixes, `mc:ProcessContent`,
  * `mc:PreserveElements` and `mc:PreserveAttributes` qualified names; so does the `Requires` of an
  * `mc:Choice`, with prefixes. A prefix means something only where it was declared, so the tree
  * holds these values resolved, each token as `{namespace}` or `{namespace}local`, and the writer
  * turns them back into the prefixes it declares. A token whose prefix is not declared stays as it
  * was.
  */
private[editor] object XmlTree:

  /** The namespace of markup compatibility. */
  val Mc = "http://schemas.openxmlformats.org/markup-compatibility/2006"

  /** The attributes of [[Mc]] whose values hold prefixes or qualified names. */
  val prefixLists: Set[String]    = Set("Ignorable", "MustUnderstand")
  val qualifiedLists: Set[String] = Set("ProcessContent", "PreserveElements", "PreserveAttributes")

  /** `mc:Choice`, whose `Requires` names the prefixes of the namespaces it needs. */
  val Choice: XName = XName(Mc, "Choice")

  private val Requires = XName("", "Requires")

  /** Whether an attribute of an element holds prefixes or qualified names. */
  def isList(element: XName, attribute: XName): Boolean =
    (attribute.namespace == Mc && (prefixLists(attribute.local) || qualifiedLists(
      attribute.local
    ))) ||
      (attribute == Requires && element == Choice)

  def parse(text: String, limits: DocxLimits = DocxLimits.default): Either[DocxError, XElem] =
    final case class Open(
        name: XName,
        attributes: Vector[XAttr],
        declared: Vector[(String, String)],
        children: scala.collection.mutable.Builder[XNode, Vector[XNode]],
        scope: Map[String, String]
    )
    val reader = new XmlReader(text, limits)
    var stack  = List.empty[Open]
    var root   = Option.empty[XElem]
    var error  = Option.empty[DocxError]
    var more   = true
    while more do
      reader.next() match
        case Left(problem) =>
          error = Some(problem)
          more = false
        case Right(None)                                             => more = false
        case Right(Some(XmlEvent.Start(name, attributes, declared))) =>
          val outer = stack.headOption.fold(Map("xml" -> XmlReader.XmlNamespace))(_.scope)
          val scope = outer ++ declared
          stack = Open(
            name,
            resolveCompatibility(name, attributes, scope),
            declared,
            Vector.newBuilder,
            scope
          ) :: stack
        case Right(Some(XmlEvent.End(_))) =>
          val open    = stack.head
          val element = XElem(open.name, open.attributes, open.children.result(), open.declared)
          stack = stack.tail
          stack.headOption match
            case Some(parent) => parent.children += element
            case None         => root = Some(element)
        case Right(Some(XmlEvent.Text(value))) =>
          stack.headOption.foreach(_.children += XText(value))
    error.toLeft(root.get)

  private def resolveCompatibility(
      element: XName,
      attributes: Vector[XAttr],
      scope: Map[String, String]
  ): Vector[XAttr] =
    if !attributes.exists(attribute => isList(element, attribute.name)) then attributes
    else
      attributes.map { attribute =>
        val local = attribute.name.local
        if !isList(element, attribute.name) then attribute
        else if prefixLists(local) || attribute.name == Requires then
          attribute.copy(value =
            tokens(attribute.value)
              .map(prefix => scope.get(prefix).fold(prefix)(ns => s"{$ns}"))
              .mkString(" ")
          )
        else if qualifiedLists(local) then
          attribute.copy(value =
            tokens(attribute.value)
              .map { token =>
                val colon = token.indexOf(':')
                if colon <= 0 then token
                else
                  scope
                    .get(token.substring(0, colon))
                    .fold(token)(ns => s"{$ns}${token.substring(colon + 1)}")
              }
              .mkString(" ")
          )
        else attribute
      }

  def tokens(value: String): Vector[String] =
    value.split("[ \t\r\n]+").iterator.filter(_.nonEmpty).toVector

  /** The namespaces a resolved token list names. */
  def namespacesOf(value: String): Vector[String] =
    tokens(value).collect {
      case token if token.startsWith("{") && token.indexOf('}') > 0 =>
        token.substring(1, token.indexOf('}'))
    }

/** Writes a tree as XML text: UTF-8, the declaration Word writes, every namespace declared on the
  * root, in the order of first use.
  *
  * A namespace gets the prefix the tree declared for it where it was read, then the prefix the
  * standard uses ([[Wml.prefixes]]), then a made-up one. The default namespace is used only for an
  * element whose tree declared it so, which is how content types, relationships and properties are
  * written; an attribute in that namespace still gets a prefix of its own. Characters XML does not
  * allow are left out: the mapping above has reported them.
  */
private[editor] object XmlWriter:

  val declaration = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\r\n"

  def write(root: XElem): String =
    val out = new java.lang.StringBuilder(1024)
    out.append(declaration)
    fragment(root, out)
    out.toString

  /** The element alone, with the declarations it needs, for a preserved fragment. */
  def fragment(root: XElem): String =
    val out = new java.lang.StringBuilder(256)
    fragment(root, out)
    out.toString

  private def fragment(root: XElem, out: java.lang.StringBuilder): Unit =
    val prefixes = assign(root)
    element(root, prefixes, out, isRoot = true)

  /** Namespace to prefix for every namespace the tree uses. */
  private def assign(root: XElem): Prefixes =
    val used    = scala.collection.mutable.LinkedHashSet.empty[String]
    val forAttr = scala.collection.mutable.HashSet.empty[String]
    val hints   = scala.collection.mutable.LinkedHashMap.empty[String, String]
    root.descendants.foreach { element =>
      element.declared.foreach((prefix, namespace) =>
        if !hints.contains(namespace) then hints.update(namespace, prefix)
      )
      if element.name.namespace.nonEmpty then used += element.name.namespace
      element.attributes.foreach { attribute =>
        if attribute.name.namespace.nonEmpty && attribute.name.namespace != XmlReader.XmlNamespace
        then
          used += attribute.name.namespace
          forAttr += attribute.name.namespace
        if XmlTree.isList(element.name, attribute.name) then
          XmlTree.namespacesOf(attribute.value).foreach(used += _)
      }
    }
    val taken           = scala.collection.mutable.HashSet("xml", "xmlns")
    val chosen          = scala.collection.mutable.LinkedHashMap.empty[String, String]
    var default         = Option.empty[String]
    var counter         = 0
    def fresh(): String =
      var candidate = ""
      while candidate.isEmpty || taken(candidate) do
        counter += 1
        candidate = s"ns$counter"
      candidate
    def pick(namespace: String, wanted: Option[String]): String =
      wanted.filter(prefix => prefix.nonEmpty && !taken(prefix) && isPrefix(prefix)) match
        case Some(prefix) => prefix
        case None         =>
          Wml.prefixes.get(namespace).filterNot(taken) match
            case Some(prefix) => prefix
            case None         => fresh()
    // The root's own default namespace stays the default where the tree had it so.
    if hints.get(root.name.namespace).contains("") && root.name.namespace.nonEmpty then
      default = Some(root.name.namespace)
    // The order of first use: a fragment declares the same whatever declared it where it was read,
    // so that it is the same text after a round trip (F-DX1-4).
    used.foreach { namespace =>
      if !default.contains(namespace) || forAttr(namespace) then
        val prefix = pick(namespace, hints.get(namespace))
        taken += prefix
        chosen.update(namespace, prefix)
    }
    Prefixes(default, chosen.toMap, chosen.toVector)

  private def isPrefix(value: String): Boolean =
    value.nonEmpty && !Ascii.lower(value).startsWith("xml") && value.forall(c =>
      c.isLetterOrDigit || c == '_' || c == '-' || c == '.'
    ) &&
      (value.head.isLetter || value.head == '_')

  private final case class Prefixes(
      default: Option[String],
      byNamespace: Map[String, String],
      ordered: Vector[(String, String)]
  ):
    def element(name: XName): String =
      if name.namespace.isEmpty then name.local
      else if default.contains(name.namespace) then name.local
      else s"${byNamespace(name.namespace)}:${name.local}"
    def attribute(name: XName): String =
      if name.namespace.isEmpty then name.local
      else if name.namespace == XmlReader.XmlNamespace then s"xml:${name.local}"
      else s"${byNamespace(name.namespace)}:${name.local}"

    /** A resolved token with the prefix this writing gives its namespace. A token the reader could
      * not resolve names a prefix nobody declared: it is left out, as a reader would refuse it.
      */
    def token(token: String): Option[String] =
      val close = token.indexOf('}')
      if !token.startsWith("{") || close < 0 then None
      else
        val rest = token.substring(close + 1)
        byNamespace
          .get(token.substring(1, close))
          .map(prefix => if rest.isEmpty then prefix else s"$prefix:$rest")

  private def element(
      node: XElem,
      prefixes: Prefixes,
      out: java.lang.StringBuilder,
      isRoot: Boolean
  ): Unit =
    out.append('<').append(prefixes.element(node.name))
    if isRoot then
      prefixes.default.foreach(namespace => attributeText(out, "xmlns", namespace))
      prefixes.ordered.foreach((namespace, prefix) =>
        attributeText(out, s"xmlns:$prefix", namespace)
      )
    node.attributes.foreach { attribute =>
      if !XmlTree.isList(node.name, attribute.name) then
        attributeText(out, prefixes.attribute(attribute.name), attribute.value)
      else
        val tokens = XmlTree.tokens(attribute.value).flatMap(prefixes.token)
        if tokens.nonEmpty then
          attributeText(out, prefixes.attribute(attribute.name), tokens.mkString(" "))
    }
    if node.children.isEmpty then out.append("/>")
    else
      out.append('>')
      node.children.foreach {
        case XText(value) => escapeText(value, out)
        case child: XElem => element(child, prefixes, out, isRoot = false)
      }
      out.append("</").append(prefixes.element(node.name)).append('>')

  private def attributeText(out: java.lang.StringBuilder, name: String, value: String): Unit =
    out.append(' ').append(name).append("=\"")
    var index = 0
    while index < value.length do
      val character = value.charAt(index)
      character match
        case '&'  => out.append("&amp;")
        case '<'  => out.append("&lt;")
        case '"'  => out.append("&quot;")
        case '\t' => out.append("&#9;")
        case '\n' => out.append("&#10;")
        case '\r' => out.append("&#13;")
        case _    => index = legal(value, index, out) - 1
      index += 1
    out.append('"')

  private def escapeText(value: String, out: java.lang.StringBuilder): Unit =
    var index = 0
    while index < value.length do
      val character = value.charAt(index)
      character match
        case '&'         => out.append("&amp;")
        case '<'         => out.append("&lt;")
        case '>'         => out.append("&gt;")
        case '\r'        => out.append("&#13;")
        case '\t' | '\n' => out.append(character)
        case _           => index = legal(value, index, out) - 1
      index += 1

  /** Appends the character at `index` if XML allows it; returns the index after it. */
  private def legal(value: String, index: Int, out: java.lang.StringBuilder): Int =
    val character = value.charAt(index)
    if Character.isHighSurrogate(character) then
      if index + 1 < value.length && Character.isLowSurrogate(value.charAt(index + 1)) then
        out.append(character).append(value.charAt(index + 1))
        index + 2
      else index + 1
    else if Character.isLowSurrogate(character) then index + 1
    else if character < 0x20 || character == 0xfffe || character == 0xffff then index + 1
    else
      out.append(character)
      index + 1

  /** Whether every character of the text may stand in XML. */
  def isLegal(text: String): Boolean =
    var index = 0
    var ok    = true
    while ok && index < text.length do
      val character = text.charAt(index)
      if Character.isHighSurrogate(character) then
        ok = index + 1 < text.length && Character.isLowSurrogate(text.charAt(index + 1))
        index += 2
      else
        ok = !Character.isLowSurrogate(character) &&
          !(character < 0x20 && character != '\t' && character != '\n' && character != '\r') &&
          character != 0xfffe && character != 0xffff
        index += 1
    ok
