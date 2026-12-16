package ember.editor.docx

import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** The XML pull parser: what it reads, and what it refuses by construction. */
final class XmlReaderSpec extends AnyFlatSpec with Matchers:

  import XmlEvent.{End, Text}

  /** A start tag that declares no namespace: what [[events]] reports for every one. */
  private def Start(name: XName, attributes: Vector[XAttr]): XmlEvent =
    XmlEvent.Start(name, attributes, Vector.empty)

  private val W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"

  private def events(text: String, limits: DocxLimits = DocxLimits.default): Vector[XmlEvent] =
    XmlReader.events(text, limits) match
      case Right(found) =>
        found.map {
          case XmlEvent.Start(name, attributes, _) => Start(name, attributes)
          case other                               => other
        }
      case Left(error) =>
        fail(s"refused: ${error.kind} at ${error match {
            case DocxError.Xml(_, offset) => offset; case _ => -1
          }}")

  private def problem(text: String, limits: DocxLimits = DocxLimits.default): XmlProblem =
    XmlReader.events(text, limits) match
      case Left(DocxError.Xml(found, _)) => found
      case Left(other)                   => fail(s"another error: ${other.kind}")
      case Right(_)                      => fail("the text was read")

  behavior of "a well-formed part"

  it should "give its elements, attributes and text with their namespaces" in {
    val found = events(
      s"""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
         |<w:document xmlns:w="$W" xmlns="urn:default"><w:p w:rsidR="00A1" plain='x'><w:t xml:space="preserve"> a </w:t></w:p><leer/></w:document>""".stripMargin
    )
    found shouldBe Vector(
      Start(XName(W, "document"), Vector.empty),
      Start(
        XName(W, "p"),
        Vector(XAttr(XName(W, "rsidR"), "00A1"), XAttr(XName("", "plain"), "x"))
      ),
      Start(XName(W, "t"), Vector(XAttr(XName(XmlReader.XmlNamespace, "space"), "preserve"))),
      Text(" a "),
      End(XName(W, "t")),
      End(XName(W, "p")),
      Start(XName("urn:default", "leer"), Vector.empty),
      End(XName("urn:default", "leer")),
      End(XName(W, "document"))
    )
  }

  it should "resolve the five entities and character references, and nothing else" in {
    events(
      """<a b="&lt;&quot;&#65;&#x1F600;">&amp;&gt;&apos;&#228;&#x10FFFF;</a>"""
    ) shouldBe Vector(
      Start(XName("", "a"), Vector(XAttr(XName("", "b"), "<\"A\uD83D\uDE00"))),
      Text("&>'ä\uDBFF\uDFFF"),
      End(XName("", "a"))
    )
  }

  it should "read CDATA as text and skip comments and instructions" in {
    events(
      "<a><!-- a comment - with one dash --><![CDATA[<b> & ]]]]><?target some data?>x</a><!-- after -->"
    ) shouldBe Vector(
      Start(XName("", "a"), Vector.empty),
      Text("<b> & ]]"),
      Text("x"),
      End(XName("", "a"))
    )
  }

  it should "normalise line ends in text and white space in attribute values" in {
    events("<a b='1\r\n2\t3\n4'>x\r\ny\rz</a>") shouldBe Vector(
      Start(XName("", "a"), Vector(XAttr(XName("", "b"), "1 2 3 4"))),
      Text("x\ny\nz"),
      End(XName("", "a"))
    )
  }

  it should "scope namespace declarations to their element" in {
    val found = events(
      """<a xmlns="urn:one" xmlns:p="urn:p"><b xmlns="urn:two" p:x="1"><c xmlns=""/></b><d/></a>"""
    )
    found.collect { case XmlEvent.Start(name, _, _) => name } shouldBe Vector(
      XName("urn:one", "a"),
      XName("urn:two", "b"),
      XName("", "c"),
      XName("urn:one", "d")
    )
    found.collect {
      case XmlEvent.Start(_, attributes, _) if attributes.nonEmpty => attributes.head.name
    } shouldBe Vector(XName("urn:p", "x"))
  }

  it should "accept a byte order mark, and a part without a declaration" in {
    events("\uFEFF<a/>") shouldBe Vector(Start(XName("", "a"), Vector.empty), End(XName("", "a")))
    events("  \n<a/>\n") should have length 2
  }

  it should "read a large part" in {
    val rows = (0 until 20000)
      .map(index => s"""<w:p w:n="$index"><w:r><w:t>Absatz $index &amp; mehr</w:t></w:r></w:p>""")
      .mkString
    val all = events(s"""<w:body xmlns:w="$W">$rows</w:body>""")
    all.count { case XmlEvent.Start(XName(W, "p"), _, _) => true; case _ => false } shouldBe 20000
    all.length shouldBe 2 + 20000 * 7
  }

  behavior of "a document type declaration"

  it should "end the parse, whatever it declares" in {
    problem("""<!DOCTYPE a><a/>""") shouldBe XmlProblem.Doctype
    problem(
      """<?xml version="1.0"?><!DOCTYPE a SYSTEM "http://beispiel.invalid/a.dtd"><a/>"""
    ) shouldBe XmlProblem.Doctype
    problem(
      """<!DOCTYPE a [<!ENTITY ext SYSTEM "file:///c:/windows/win.ini">]><a>&ext;</a>"""
    ) shouldBe XmlProblem.Doctype
    problem(
      """<!DOCTYPE a [<!ENTITY % p SYSTEM "http://beispiel.invalid/p.dtd"> %p;]><a/>"""
    ) shouldBe XmlProblem.Doctype
    // The billion laughs: ten entities, each ten of the one before.
    val laughs = (1 to 9)
      .map(n => s"""<!ENTITY l$n "${(1 to 10).map(_ => s"&l${n - 1};").mkString}">""")
      .mkString
    problem(s"""<!DOCTYPE a [<!ENTITY l0 "ha">$laughs]><a>&l9;</a>""") shouldBe XmlProblem.Doctype
    problem("""<a><!DOCTYPE b></a>""") shouldBe XmlProblem.Doctype
  }

  behavior of "an entity that is not one of the five"

  it should "be refused in text and in an attribute, with no declaration to find" in {
    problem("<a>&ext;</a>") shouldBe XmlProblem.UndefinedEntity
    problem("<a b='&ext;'/>") shouldBe XmlProblem.UndefinedEntity
    problem("<a>&nbsp;</a>") shouldBe XmlProblem.UndefinedEntity
    problem("<a>&LT;</a>") shouldBe XmlProblem.UndefinedEntity
  }

  behavior of "what is not well-formed"

  it should "be refused: tags" in {
    problem("<a><b></a></b>") shouldBe XmlProblem.MismatchedEndTag
    problem("<a></A>") shouldBe XmlProblem.MismatchedEndTag
    problem("</a>") shouldBe XmlProblem.MismatchedEndTag
    problem("<a><b>") shouldBe XmlProblem.UnexpectedEnd
    problem("<a") shouldBe XmlProblem.UnexpectedEnd
    problem("<a/><b/>") shouldBe XmlProblem.ContentOutsideRoot
    problem("text<a/>") shouldBe XmlProblem.ContentOutsideRoot
    problem("<a/>text") shouldBe XmlProblem.ContentOutsideRoot
    problem("<a/><![CDATA[x]]>") shouldBe XmlProblem.ContentOutsideRoot
    problem("") shouldBe a[XmlProblem.Malformed]
    problem("   ") shouldBe a[XmlProblem.Malformed]
    problem("< a/>") shouldBe a[XmlProblem.Malformed]
    problem("<1a/>") shouldBe a[XmlProblem.Malformed]
  }

  it should "be refused: attributes" in {
    problem("<a b='1' b='2'/>") shouldBe XmlProblem.DuplicateAttribute
    problem(
      "<a xmlns:p='urn:x' xmlns:q='urn:x' p:b='1' q:b='2'/>"
    ) shouldBe XmlProblem.DuplicateAttribute
    problem("<a b=1/>") shouldBe a[XmlProblem.Malformed]
    problem("<a b/>") shouldBe a[XmlProblem.Malformed]
    problem("<a b='1'c='2'/>") shouldBe a[XmlProblem.Malformed]
    problem("<a b='<'/>") shouldBe a[XmlProblem.Malformed]
    problem("<a b='1/>") shouldBe XmlProblem.UnexpectedEnd
  }

  it should "be refused: namespaces" in {
    problem("<p:a/>") shouldBe XmlProblem.UnboundPrefix
    problem("<a p:b='1'/>") shouldBe XmlProblem.UnboundPrefix
    problem("<a xmlns:p='urn:p'><b/></a><p:c/>") shouldBe XmlProblem.ContentOutsideRoot
    problem("<a><b xmlns:p='urn:p'/><p:c/></a>") shouldBe XmlProblem.UnboundPrefix
    problem("<a xmlns:p=''/>") shouldBe XmlProblem.BadNamespace
    problem("<a xmlns:xmlns='urn:x'/>") shouldBe XmlProblem.BadNamespace
    problem("<a xmlns:xml='urn:x'/>") shouldBe XmlProblem.BadNamespace
    problem("<a xmlns:p='http://www.w3.org/XML/1998/namespace'/>") shouldBe XmlProblem.BadNamespace
    problem("<xmlns:a xmlns:p='urn:p'/>") shouldBe XmlProblem.BadNamespace
    problem("<a:b:c xmlns:a='urn:a'/>") shouldBe a[XmlProblem.Malformed]
  }

  it should "be refused: characters and references" in {
    problem("<a>\u0001</a>") shouldBe XmlProblem.IllegalCharacter
    problem("<a b='\u0000'/>") shouldBe XmlProblem.IllegalCharacter
    problem("<a>\uD800</a>") shouldBe XmlProblem.IllegalCharacter
    problem("<a>\uDC00x</a>") shouldBe XmlProblem.IllegalCharacter
    problem("<a>\uFFFF</a>") shouldBe XmlProblem.IllegalCharacter
    problem("<a><!-- \u0008 --></a>") shouldBe XmlProblem.IllegalCharacter
    problem("<a>&#0;</a>") shouldBe XmlProblem.BadCharacterReference
    problem("<a>&#xD800;</a>") shouldBe XmlProblem.BadCharacterReference
    problem("<a>&#x110000;</a>") shouldBe XmlProblem.BadCharacterReference
    problem("<a>&#;</a>") shouldBe XmlProblem.BadCharacterReference
    problem("<a>&#x;</a>") shouldBe XmlProblem.BadCharacterReference
    problem("<a>&#12a;</a>") shouldBe XmlProblem.BadCharacterReference
    problem("<a>& </a>") shouldBe a[XmlProblem.Malformed]
    problem("<a>&amp</a>") shouldBe a[XmlProblem.Malformed]
    problem("<a>]]></a>") shouldBe a[XmlProblem.Malformed]
    problem("<a><!-- a -- b --></a>") shouldBe a[XmlProblem.Malformed]
    problem("<a><!-- open</a>") shouldBe XmlProblem.UnexpectedEnd
    problem("<a><![CDATA[open</a>") shouldBe XmlProblem.UnexpectedEnd
  }

  it should "be refused: declarations" in {
    problem("""<?xml version="1.1"?><a/>""") shouldBe XmlProblem.UnsupportedVersion
    problem(
      """<?xml version="1.0" encoding="ISO-8859-1"?><a/>"""
    ) shouldBe XmlProblem.UnsupportedEncoding
    problem(
      """<?xml version="1.0" encoding="UTF-16"?><a/>"""
    ) shouldBe XmlProblem.UnsupportedEncoding
    problem("""<?xml encoding="UTF-8"?><a/>""") shouldBe XmlProblem.UnsupportedVersion
    problem("""<a/><?xml version="1.0"?>""") shouldBe a[XmlProblem.Malformed]
    problem(""" <?xml version="1.0"?><a/>""") shouldBe a[XmlProblem.Malformed]
    problem("""<?xml version="1.0" standalone="maybe"?><a/>""") shouldBe a[XmlProblem.Malformed]
    events("""<?xml version='1.0' encoding='utf-8'?><a/>""") should have length 2
  }

  behavior of "the limits"

  it should "bound the depth, the attributes of an element and the length of a name" in {
    val deep = "<a>" * 40 + "</a>" * 40
    events(deep, DocxLimits(maxXmlDepth = 40)) should have length 80
    problem(deep, DocxLimits(maxXmlDepth = 39)) shouldBe XmlProblem.TooDeep(39)
    // A hundred thousand levels do not exhaust a stack: the reader has none of its own per level.
    problem("<a>" * 100000) shouldBe XmlProblem.TooDeep(DocxLimits.default.maxXmlDepth)

    val many = "<a " + (0 until 20).map(index => s"b$index='1'").mkString(" ") + "/>"
    events(many, DocxLimits(maxXmlAttributes = 20)) should have length 2
    problem(many, DocxLimits(maxXmlAttributes = 19)) shouldBe XmlProblem.TooManyAttributes(19)

    problem("<" + "n" * 300 + "/>") shouldBe XmlProblem.NameTooLong(
      DocxLimits.default.maxXmlNameLength
    )
  }

  behavior of "an error"

  it should "say where, and never quote the part" in {
    val text = "<a>\n  <b>Streng geheim &geheimnis; und mehr</b>\n</a>"
    XmlReader.events(text) match
      case Left(error @ DocxError.Xml(XmlProblem.UndefinedEntity, offset)) =>
        offset shouldBe text.indexOf("&geheimnis;")
        error.kind should not include "geheim"
        error.toString should not include "geheim"
      case other => fail(s"unexpected: $other")
  }

  it should "stay the same error once the parse has ended" in {
    val reader = new XmlReader("<a><b></a>")
    reader.next().isRight shouldBe true
    reader.next().isRight shouldBe true
    val first = reader.next()
    first.isLeft shouldBe true
    reader.next() shouldBe first
  }

  behavior of "a start tag"

  it should "name the namespaces it declares, and no others" in {
    XmlReader.events(
      """<a xmlns="urn:one" xmlns:p="urn:p" x="1"><b xmlns:q="urn:q"/><c/></a>"""
    ) match
      case Right(found) =>
        found.collect { case XmlEvent.Start(name, _, declared) =>
          name.local -> declared
        } shouldBe Vector(
          "a" -> Vector("" -> "urn:one", "p" -> "urn:p"),
          "b" -> Vector("q" -> "urn:q"),
          "c" -> Vector.empty
        )
      case Left(error) => fail(error.kind)
  }
