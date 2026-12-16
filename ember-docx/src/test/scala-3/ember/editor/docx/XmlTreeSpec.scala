package ember.editor.docx

import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** The XML tree: read from text and written back, with the prefixes it had. */
final class XmlTreeSpec extends AnyFlatSpec with Matchers:

  private val W = Wml.W

  private def tree(text: String): XElem =
    XmlTree.parse(text).fold(error => fail(error.kind), identity)

  behavior of "a tree read from text"

  it should "hold elements, attributes, text and the declarations of each element" in {
    val root = tree(
      s"""<w:document xmlns:w="$W" xmlns:x="urn:x"><w:body><w:p x:a="1"><w:t xml:space="preserve"> a &amp; b </w:t></w:p></w:body></w:document>"""
    )
    root.name shouldBe XName(W, "document")
    root.declared shouldBe Vector("w" -> W, "x" -> "urn:x")
    val t = root.descendants.find(_.name == Wml.w("t")).get
    t.attr(XName(Wml.Xml, "space")) shouldBe Some("preserve")
    t.text shouldBe " a & b "
    root.descendants.find(_.name == Wml.w("p")).get.attr(XName("urn:x", "a")) shouldBe Some("1")
  }

  it should "resolve the prefixes of markup compatibility where they were declared" in {
    val root = tree(
      """<w:document xmlns:w="urn:w" xmlns:mc="http://schemas.openxmlformats.org/markup-compatibility/2006" xmlns:w14="urn:w14" xmlns:wp14="urn:wp14" mc:Ignorable="w14 wp14 unknown"><w:p mc:PreserveElements="w14:paraId x:y"/></w:document>"""
    )
    root.attr(XName(XmlTree.Mc, "Ignorable")) shouldBe Some("{urn:w14} {urn:wp14} unknown")
    root.elements.head.attr(XName(XmlTree.Mc, "PreserveElements")) shouldBe Some(
      "{urn:w14}paraId x:y"
    )
    XmlTree.namespacesOf("{urn:w14} {urn:wp14} unknown") shouldBe Vector("urn:w14", "urn:wp14")
  }

  it should "not exhaust the stack on a part as deep as the limit" in {
    val depth = DocxLimits.default.maxXmlDepth
    val root  = tree("<a>" * depth + "x" + "</a>" * depth)
    root.text shouldBe "x"
    XmlWriter.fragment(root) shouldBe "<a>" * depth + "x" + "</a>" * depth
  }

  behavior of "a tree written as text"

  it should "come back as the same tree" in {
    val text =
      s"""<w:document xmlns:w="$W" xmlns:r="${Wml.R}" xmlns:mc="${XmlTree.Mc}" xmlns:w14="${Wml.W14}" mc:Ignorable="w14"><w:body><w:p w14:paraId="1A2B"><w:r><w:t xml:space="preserve">  Tab\there &lt;&amp;&gt; "quoted" </w:t></w:r><w:hyperlink r:id="rId4"/></w:p></w:body></w:document>"""
    val first = tree(text)
    val again = tree(XmlWriter.write(first))
    // The declarations come in the order of first use (F-DX1-4); the text is a fixed point.
    def sorted(element: XElem): XElem = element.copy(
      declared = element.declared.sortBy(_._1),
      children = element.children.map {
        case child: XElem => sorted(child)
        case text         => text
      }
    )
    sorted(again) shouldBe sorted(first)
    XmlWriter.write(again) shouldBe XmlWriter.write(first)
    XmlWriter.write(first) should startWith(XmlWriter.declaration + "<w:document xmlns:w=")
    XmlWriter.write(first) should include("mc:Ignorable=\"w14\"")
  }

  it should "keep the prefixes the part had, and give the standard ones to namespaces it did not declare" in {
    val element = XElem(
      XName(W, "p"),
      Vector(XAttr(XName(Wml.W14, "paraId"), "1"), XAttr(XName("urn:own", "x"), "2")),
      Vector(XElem(XName(Wml.R, "id"))),
      Vector("q" -> W)
    )
    XmlWriter.fragment(element) shouldBe
      s"""<q:p xmlns:q="$W" xmlns:w14="${Wml.W14}" xmlns:ns1="urn:own" xmlns:r="${Wml.R}" w14:paraId="1" ns1:x="2"><r:id/></q:p>"""
  }

  it should "use the default namespace where the tree had it so" in {
    val ns   = OpcPackage.ContentTypesNamespace
    val root = XElem(
      XName(ns, "Types"),
      children = Vector(XElem(XName(ns, "Default"), Vector(XAttr(XName("", "Extension"), "xml")))),
      declared = Vector("" -> ns)
    )
    XmlWriter.fragment(root) shouldBe s"""<Types xmlns="$ns"><Default Extension="xml"/></Types>"""
  }

  it should "escape what must be escaped and leave out characters XML does not allow" in {
    val element = XElem(
      XName("", "a"),
      Vector(XAttr(XName("", "b"), "x\"<&\t\n\r")),
      Vector(XText("1 < 2 & 3 > 2\r\u0001\uD800😀￿"))
    )
    val written = XmlWriter.fragment(element)
    written shouldBe "<a b=\"x&quot;&lt;&amp;&#9;&#10;&#13;\">1 &lt; 2 &amp; 3 &gt; 2&#13;😀</a>"
    tree(written).text shouldBe "1 < 2 & 3 > 2\r😀"
    tree(written).plain("b") shouldBe Some("x\"<&\t\n\r")
    XmlWriter.isLegal("ab\tc😀") shouldBe true
    XmlWriter.isLegal("a\u0001") shouldBe false
    XmlWriter.isLegal("a\uDC00") shouldBe false
  }

  it should "write the tokens of markup compatibility with the prefixes it declares" in {
    val root = XElem(
      XName(W, "document"),
      Vector(XAttr(XName(XmlTree.Mc, "Ignorable"), s"{${Wml.W14}} {urn:unknown} plain")),
      Vector(XElem(XName(Wml.W14, "x")))
    )
    XmlWriter.fragment(root) should include("mc:Ignorable=\"w14 ns1\"")
    XmlWriter.fragment(root) should include(s"xmlns:w14=\"${Wml.W14}\"")
  }
