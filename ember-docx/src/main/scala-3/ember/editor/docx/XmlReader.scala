package ember.editor.docx

import scala.collection.mutable

/** What the pull parser reports. A start tag names the namespaces it declares, prefix to namespace,
  * the empty prefix for the default namespace.
  */
private[docx] enum XmlEvent:
  case Start(name: XName, attributes: Vector[XAttr], declared: Vector[(String, String)])
  case End(name: XName)
  case Text(value: String)

private[docx] object XmlReader:

  val XmlNamespace   = "http://www.w3.org/XML/1998/namespace"
  val XmlnsNamespace = "http://www.w3.org/2000/xmlns/"

  /** How a parse ends from deep inside the reader. `next` catches it; nobody else sees it. */
  private final class Stop(val error: DocxError)
      extends Throwable
      with scala.util.control.NoStackTrace

  /** Every event of a part, or the first thing that is wrong with it. */
  def events(
      text: String,
      limits: DocxLimits = DocxLimits.default
  ): Either[DocxError, Vector[XmlEvent]] =
    val reader                    = new XmlReader(text, limits)
    val events                    = Vector.newBuilder[XmlEvent]
    var result: Option[DocxError] = None
    var more                      = true
    while more do
      reader.next() match
        case Left(error)        => result = Some(error); more = false
        case Right(None)        => more = false
        case Right(Some(event)) => events += event
    result.toLeft(events.result())

/** A strict XML 1.0 pull parser with namespaces, for parts of an Office Open XML package.
  *
  * It reads what such a part may hold and refuses everything else by construction, not by an option
  * that could be left on:
  *
  *   - '''no document type declaration''': `<!DOCTYPE` ends the parse. So there is no internal
  *     subset, no entity declaration, no external entity, no parameter entity, no "billion laughs";
  *   - '''no entities but the five of XML''' (`lt`, `gt`, `amp`, `apos`, `quot`) and character
  *     references. Any other reference is an error;
  *   - '''nothing is fetched''': the parser has a string and nothing else;
  *   - UTF-8 only: the part was decoded strictly before, and a declaration that names another
  *     encoding is refused;
  *   - limits on depth, on the attributes of one element and on the length of a name.
  *
  * Well-formedness is checked as far as a consumer needs to rely on it: one root, matching tags,
  * unique attributes, declared prefixes, legal characters. An error names what was wrong and where,
  * never the text ([[DocxError.Xml]]).
  *
  * Comments and processing instructions are skipped. A CDATA section is text.
  */
private[docx] final class XmlReader(text: String, limits: DocxLimits = DocxLimits.default):

  import XmlReader.{XmlNamespace, XmlnsNamespace}

  private val length                            = text.length
  private var at                                = 0
  private var started                           = false
  private var rootSeen                          = false
  private var failure: Option[DocxError]        = None
  private var pendingEnd: Option[XName]         = None
  private val open                              = mutable.ArrayBuffer.empty[(String, XName)]
  private var scopes: List[Map[String, String]] = List(Map("xml" -> XmlNamespace, "" -> ""))

  /** How deep the reader stands: the number of elements that are open. */
  def depth: Int = open.length

  /** The next event, `None` at the end of the document, or the error that ends the parse. */
  def next(): Either[DocxError, Option[XmlEvent]] =
    failure match
      case Some(error) => Left(error)
      case None        =>
        try Right(advance())
        catch
          case stop: XmlReader.Stop =>
            failure = Some(stop.error)
            Left(stop.error)

  private def fail(problem: XmlProblem, where: Int = at): Nothing =
    throw new XmlReader.Stop(DocxError.Xml(problem, where))

  private def malformed(what: String): Nothing = fail(XmlProblem.Malformed(what))

  // -----------------------------------------------------------------------------------------
  // The document
  // -----------------------------------------------------------------------------------------

  private def advance(): Option[XmlEvent] =
    if pendingEnd.isDefined then
      val name = pendingEnd.get
      pendingEnd = None
      close()
      return Some(XmlEvent.End(name))
    if !started then
      started = true
      if at < length && text.charAt(at) == '﻿' then at += 1
      if text.startsWith("<?xml", at) && at + 5 < length && isSpace(text.charAt(at + 5)) then
        declaration()

    var event = Option.empty[XmlEvent]
    while event.isEmpty do
      if at >= length then
        if open.nonEmpty then fail(XmlProblem.UnexpectedEnd)
        if !rootSeen then malformed("document: it has no element")
        return None
      else if text.charAt(at) == '<' then
        if text.startsWith("<!--", at) then comment()
        else if text.startsWith("<![CDATA[", at) then event = cdata()
        else if text.startsWith("<!", at) then
          // A document type declaration, or a declaration that only a DTD may hold.
          if text.startsWith("<!DOCTYPE", at) then fail(XmlProblem.Doctype)
          else malformed("markup declaration")
        else if text.startsWith("<?", at) then instruction()
        else if text.startsWith("</", at) then event = Some(endTag())
        else event = Some(startTag())
      else event = characters()
    event

  /** `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>`, at the very start only. */
  private def declaration(): Unit =
    val begin = at
    at += 5
    val pseudo = mutable.LinkedHashMap.empty[String, String]
    var done   = false
    while !done do
      skipSpace()
      if text.startsWith("?>", at) then
        at += 2
        done = true
      else
        val name = this.name()
        skipSpace()
        expect('=')
        skipSpace()
        if pseudo.contains(name) then fail(XmlProblem.DuplicateAttribute)
        pseudo.update(name, attributeValue())
    if !pseudo.keysIterator.forall(Set("version", "encoding", "standalone")) then
      malformed("XML declaration")
    if !pseudo.get("version").contains("1.0") then fail(XmlProblem.UnsupportedVersion, begin)
    pseudo.get("encoding").foreach { encoding =>
      if !encoding.equalsIgnoreCase("UTF-8") then fail(XmlProblem.UnsupportedEncoding, begin)
    }
    pseudo
      .get("standalone")
      .foreach(value => if value != "yes" && value != "no" then malformed("XML declaration"))

  private def comment(): Unit =
    val end = text.indexOf("--", at + 4)
    if end < 0 then fail(XmlProblem.UnexpectedEnd)
    if !text.startsWith("-->", end) then malformed("comment: '--' inside it")
    check(at + 4, end)
    at = end + 3

  private def instruction(): Unit =
    val begin = at
    at += 2
    val target = name()
    if target.equalsIgnoreCase("xml") then
      malformed("XML declaration: it is not at the start", begin)
    val end = text.indexOf("?>", at)
    if end < 0 then fail(XmlProblem.UnexpectedEnd)
    check(at, end)
    at = end + 2

  private def malformed(what: String, where: Int): Nothing = fail(XmlProblem.Malformed(what), where)

  private def cdata(): Option[XmlEvent] =
    if open.isEmpty then fail(XmlProblem.ContentOutsideRoot)
    val end = text.indexOf("]]>", at + 9)
    if end < 0 then fail(XmlProblem.UnexpectedEnd)
    check(at + 9, end)
    val value = normalizeLines(text.substring(at + 9, end))
    at = end + 3
    Option.when(value.nonEmpty)(XmlEvent.Text(value))

  // -----------------------------------------------------------------------------------------
  // Elements
  // -----------------------------------------------------------------------------------------

  private def startTag(): XmlEvent =
    val begin = at
    if open.isEmpty && rootSeen then fail(XmlProblem.ContentOutsideRoot)
    if open.length >= limits.maxXmlDepth then fail(XmlProblem.TooDeep(limits.maxXmlDepth))
    at += 1
    val raw        = name()
    val attributes = mutable.ArrayBuffer.empty[(String, String, Int)]
    var bindings   = scopes.head
    val declared   = Vector.newBuilder[(String, String)]
    var empty      = false
    var done       = false
    while !done do
      val spaced = skipSpace()
      if at >= length then fail(XmlProblem.UnexpectedEnd)
      val character = text.charAt(at)
      if character == '>' then
        at += 1
        done = true
      else if character == '/' then
        if !text.startsWith("/>", at) then malformed("start tag")
        at += 2
        empty = true
        done = true
      else
        if !spaced then malformed("start tag: no space before an attribute")
        val where     = at
        val attribute = name()
        skipSpace()
        expect('=')
        skipSpace()
        val value = attributeValue()
        if attribute == "xmlns" then
          if value == XmlNamespace || value == XmlnsNamespace then
            fail(XmlProblem.BadNamespace, where)
          if attributes.exists(_._1 == attribute) then fail(XmlProblem.DuplicateAttribute, where)
          bindings = bindings.updated("", value)
          declared += (("", value))
          attributes += ((attribute, "", where))
        else if attribute.startsWith("xmlns:") then
          val prefix = attribute.substring(6)
          if prefix.isEmpty || prefix.contains(':') || prefix == "xmlns" || value.isEmpty then
            fail(XmlProblem.BadNamespace, where)
          if (prefix == "xml") != (value == XmlNamespace) || value == XmlnsNamespace then
            fail(XmlProblem.BadNamespace, where)
          if attributes.exists(_._1 == attribute) then fail(XmlProblem.DuplicateAttribute, where)
          bindings = bindings.updated(prefix, value)
          declared += ((prefix, value))
          attributes += ((attribute, "", where))
        else
          if attributes.length >= limits.maxXmlAttributes then
            fail(XmlProblem.TooManyAttributes(limits.maxXmlAttributes), where)
          if attributes.exists(_._1 == attribute) then fail(XmlProblem.DuplicateAttribute, where)
          attributes += ((attribute, value, where))

    val element  = resolve(raw, bindings, isAttribute = false, begin)
    val resolved = Vector.newBuilder[XAttr]
    val seen     = mutable.HashSet.empty[XName]
    attributes.foreach { (attribute, value, where) =>
      if attribute != "xmlns" && !attribute.startsWith("xmlns:") then
        val expanded = resolve(attribute, bindings, isAttribute = true, where)
        // Two prefixes for one namespace make two spellings of one attribute.
        if !seen.add(expanded) then fail(XmlProblem.DuplicateAttribute, where)
        resolved += XAttr(expanded, value)
    }
    rootSeen = true
    open += ((raw, element))
    scopes = bindings :: scopes
    if empty then pendingEnd = Some(element)
    XmlEvent.Start(element, resolved.result(), declared.result())

  private def endTag(): XmlEvent =
    val begin = at
    at += 2
    val raw = name()
    skipSpace()
    expect('>')
    if open.isEmpty || open.last._1 != raw then fail(XmlProblem.MismatchedEndTag, begin)
    val element = open.last._2
    close()
    XmlEvent.End(element)

  private def close(): Unit =
    open.remove(open.length - 1)
    scopes = scopes.tail

  private def resolve(
      raw: String,
      bindings: Map[String, String],
      isAttribute: Boolean,
      where: Int
  ): XName =
    val colon = raw.indexOf(':')
    if colon < 0 then XName(if isAttribute then "" else bindings.getOrElse("", ""), raw)
    else
      val prefix = raw.substring(0, colon)
      val local  = raw.substring(colon + 1)
      if prefix.isEmpty || local.isEmpty || local.contains(':') then malformed("name", where)
      if prefix == "xmlns" then fail(XmlProblem.BadNamespace, where)
      bindings.get(prefix) match
        case Some(namespace) => XName(namespace, local)
        case None            => fail(XmlProblem.UnboundPrefix, where)

  // -----------------------------------------------------------------------------------------
  // Text
  // -----------------------------------------------------------------------------------------

  /** Character data up to the next `<`. Outside the root only white space may stand. */
  private def characters(): Option[XmlEvent] =
    val builder = new java.lang.StringBuilder
    while at < length && text.charAt(at) != '<' do
      val character = text.charAt(at)
      if character == '&' then reference(builder)
      else if character == '\r' then
        // XML reads CR LF and a lone CR as one line feed.
        builder.append('\n')
        at += (if at + 1 < length && text.charAt(at + 1) == '\n' then 2 else 1)
      else
        if character == ']' && text.startsWith("]]>", at) then
          malformed("text: ']]>' outside a CDATA section")
        val units = legal(at)
        builder.append(text, at, at + units)
        at += units
    val value = builder.toString
    if open.isEmpty then
      var index = 0
      while index < value.length do
        if !isSpace(value.charAt(index)) then fail(XmlProblem.ContentOutsideRoot)
        index += 1
      None
    else Option.when(value.nonEmpty)(XmlEvent.Text(value))

  /** `&name;`, `&#N;` or `&#xH;` at the cursor, appended as what it stands for. */
  private def reference(builder: java.lang.StringBuilder): Unit =
    val begin = at
    val end   = text.indexOf(';', at)
    if end < 0 || end - at > 12 then malformed("reference", begin)
    val body = text.substring(at + 1, end)
    if body.startsWith("#") then
      val hex    = body.startsWith("#x")
      val digits = body.substring(if hex then 2 else 1)
      val valid  = digits.nonEmpty && digits.forall { digit =>
        (digit >= '0' && digit <= '9') || (hex && ((digit >= 'a' && digit <= 'f') || (digit >= 'A' && digit <= 'F')))
      }
      if !valid || digits.length > 7 then fail(XmlProblem.BadCharacterReference, begin)
      val code = Integer.parseInt(digits, if hex then 16 else 10)
      if !isXmlCodePoint(code) then fail(XmlProblem.BadCharacterReference, begin)
      builder.appendCodePoint(code)
    else
      body match
        case "lt"   => builder.append('<')
        case "gt"   => builder.append('>')
        case "amp"  => builder.append('&')
        case "apos" => builder.append('\'')
        case "quot" => builder.append('"')
        // There is no document type declaration, so there is no other entity: not an internal
        // one, and above all not an external one.
        case _ => fail(XmlProblem.UndefinedEntity, begin)
    at = end + 1

  /** A quoted attribute value, with references resolved and white space normalised to spaces. */
  private def attributeValue(): String =
    if at >= length then fail(XmlProblem.UnexpectedEnd)
    val quote = text.charAt(at)
    if quote != '"' && quote != '\'' then malformed("attribute: its value is not quoted")
    at += 1
    val builder = new java.lang.StringBuilder
    var done    = false
    while !done do
      if at >= length then fail(XmlProblem.UnexpectedEnd)
      val character = text.charAt(at)
      if character == quote then
        at += 1
        done = true
      else if character == '<' then malformed("attribute: '<' in its value")
      else if character == '&' then reference(builder)
      else if character == '\r' then
        builder.append(' ')
        at += (if at + 1 < length && text.charAt(at + 1) == '\n' then 2 else 1)
      else if character == '\n' || character == '\t' then
        builder.append(' ')
        at += 1
      else
        val units = legal(at)
        builder.append(text, at, at + units)
        at += units
    builder.toString

  // -----------------------------------------------------------------------------------------
  // Characters and names
  // -----------------------------------------------------------------------------------------

  private def isSpace(character: Char): Boolean =
    character == ' ' || character == '\t' || character == '\n' || character == '\r'

  private def skipSpace(): Boolean =
    val begin = at
    while at < length && isSpace(text.charAt(at)) do at += 1
    at > begin

  private def expect(character: Char): Unit =
    if at >= length then fail(XmlProblem.UnexpectedEnd)
    if text.charAt(at) != character then malformed(s"markup: '$character' expected")
    at += 1

  private def isXmlCodePoint(code: Int): Boolean =
    code == 0x9 || code == 0xa || code == 0xd || (code >= 0x20 && code <= 0xd7ff) ||
      (code >= 0xe000 && code <= 0xfffd) || (code >= 0x10000 && code <= 0x10ffff)

  /** The number of UTF-16 units of the legal character at `index`, or the parse ends. */
  private def legal(index: Int): Int =
    val character = text.charAt(index)
    if Character.isHighSurrogate(character) then
      if index + 1 < length && Character.isLowSurrogate(text.charAt(index + 1)) then 2
      else fail(XmlProblem.IllegalCharacter, index)
    else if Character.isLowSurrogate(character) || !isXmlCodePoint(character.toInt) then
      fail(XmlProblem.IllegalCharacter, index)
    else 1

  /** Checks the characters of a stretch that is skipped: a comment, an instruction, a CDATA
    * section.
    */
  private def check(from: Int, until: Int): Unit =
    var index = from
    while index < until do index += legal(index)

  private def normalizeLines(value: String): String =
    if value.indexOf('\r') < 0 then value else value.replace("\r\n", "\n").replace('\r', '\n')

  private def isNameStart(character: Char): Boolean =
    (character >= 'a' && character <= 'z') || (character >= 'A' && character <= 'Z') || character == '_' ||
      character == ':' || (character >= 0xc0 && character != 0xd7 && character != 0xf7 && !Character
        .isSurrogate(character) &&
        character < 0xfffe) || Character.isHighSurrogate(character)

  private def isNameChar(character: Char): Boolean =
    isNameStart(
      character
    ) || (character >= '0' && character <= '9') || character == '-' || character == '.' ||
      character == 0xb7 || Character.isLowSurrogate(character)

  private def name(): String =
    val begin = at
    if at >= length then fail(XmlProblem.UnexpectedEnd)
    if !isNameStart(text.charAt(at)) then malformed("name")
    at += 1
    while at < length && isNameChar(text.charAt(at)) do at += 1
    if at - begin > limits.maxXmlNameLength then
      fail(XmlProblem.NameTooLong(limits.maxXmlNameLength), begin)
    text.substring(begin, at)
