package ember.editor.clipboard

import org.scalatest.funsuite.AnyFunSuite

/** The internal format in the HTML of a copy (docs/RIBBON-PLAN.md, 13.6; XT-RB2). */
final class FragmentHtmlSpec extends AnyFunSuite:

  private val html = "<p>Ein <strong>Sätze</strong> &amp; &quot;mehr&quot;</p><p>a &lt; b</p>"
  private val json = """{"text":"Grüße & <b>\"fett\"</b>","n":[1,2]}"""

  private def carried: String = FragmentHtml.carry(html, json).get

  test("What goes in comes out, and the HTML is the same but for one attribute"):
    assert(carried.startsWith(s"<p ${FragmentHtml.Attribute}=\""))
    assert(carried.replaceFirst(s""" ${FragmentHtml.Attribute}="[^"]*"""", "") == html)
    // Letters outside ASCII are written as JSON's escapes.
    val read = FragmentHtml.read(carried).get
    assert(read == json.replace("ü", "\\u00fc").replace("ß", "\\u00df"))
    assert(carried.replace("ä", "").forall(_ < 128))

  test("HTML that begins with no element carries nothing, and one without the attribute has none"):
    assert(FragmentHtml.carry("nur Text", json).isEmpty)
    assert(FragmentHtml.carry("", json).isEmpty)
    assert(FragmentHtml.read(html).isEmpty)
    assert(FragmentHtml.read(s"""<p ${FragmentHtml.Attribute}="kaputt">x</p>""").isEmpty)
    assert(FragmentHtml.read(s"""<p ${FragmentHtml.Attribute}="ohne Ende""").isEmpty)

  test("A browser's cleaning leaves the fragment readable"):
    val cleaned = carried
      .replace("<strong>", """<strong style="color: rgb(0, 0, 0); content: '>'">""")
      .replace("</p><p>", "</p>\n<!-- a comment -->\n<p class=\"x\">")
    val framed =
      s"<html><head><meta charset=\"utf-8\"><style>p > b { color: red }</style></head><body>\n" +
        s"<!--StartFragment-->$cleaned<!--EndFragment-->\n</body></html>"
    assert(FragmentHtml.read(framed) == FragmentHtml.read(carried))
    // The same text, written with other references.
    val written = carried.replace("Sätze", "S&#228;tze").replace("&quot;mehr&quot;", "\"mehr\"")
    assert(FragmentHtml.read(written) == FragmentHtml.read(carried))

  test("Where the text was changed since, the HTML counts"):
    assert(FragmentHtml.read(carried.replace("Ein ", "Kein ")).isEmpty)
    assert(FragmentHtml.read(carried + "<p>Zusatz</p>").isEmpty)
    assert(FragmentHtml.read(carried.replace("a &lt; b", "a &gt; b")).isEmpty)
