package ember.editor.html

import ember.editor.core.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** Typed presentation (docs/WORD-LEVEL-PLAN.md, 5.3.6 and C-WL9): the builders, what they write,
  * and what the reader of a `style` attribute keeps and drops.
  */
final class CssSpec extends AnyFlatSpec with Matchers:

  private def pt(value: Double): Length = Length.ofUnits(value, Length.PerPoint).get

  private def read(style: String): Vector[String] =
    CssReader.read(style).declarations.map(_.render)

  private def dropped(style: String): Vector[String] = CssReader.read(style).dropped

  // ---------------------------------------------------------------------------------------
  // Writing
  // ---------------------------------------------------------------------------------------

  "The builders" should "write each property from typed values" in {
    Vector(
      Css.textAlign(CssTextAlign.Center),
      Css.marginTop(Length.points(12)),
      Css.marginStart(pt(36)),
      Css.textIndent(-pt(18)),
      Css.lineHeight(CssLineHeight.Multiple(1150)),
      Css.lineHeight(CssLineHeight.Exactly(Length.points(14))),
      Css.fontSize(pt(10.5)),
      Css.fontWeight(CssFontWeight.Bold),
      Css.italic(true),
      Css.smallCaps(true),
      Css.allCaps(false),
      Css.textLines(Set(CssTextLine.LineThrough, CssTextLine.Underline)),
      Css.textLines(Set.empty),
      Css.verticalAlign(CssVerticalAlign.Super),
      Css.color(CssColor.rgb(0x1f3864)),
      Css.backgroundColor(CssColor.of(255, 255, 0).get),
      Css.marginBottom(Length.zero)
    ).map(_.render) shouldBe Vector(
      "text-align: center",
      "margin-top: 12pt",
      "margin-left: 36pt",
      "text-indent: -18pt",
      "line-height: 1.15",
      "line-height: 14pt",
      "font-size: 10.5pt",
      "font-weight: 700",
      "font-style: italic",
      "font-variant: small-caps",
      "text-transform: none",
      "text-decoration: underline line-through",
      "text-decoration: none",
      "vertical-align: super",
      "color: #1f3864",
      "background-color: #ffff00",
      "margin-bottom: 0"
    )
  }

  "A font family list" should "quote every name, so that none can end the declaration" in {
    Css
      .fontFamily(Vector("Times New Roman", "a\"b\\c"), Some(CssGenericFamily.Serif))
      .render shouldBe
      """font-family: "Times New Roman", "a\"b\\c", serif"""
    an[EditorContractViolation] should be thrownBy Css.fontFamily(Vector("a\nb"))
    an[EditorContractViolation] should be thrownBy Css.fontFamily(Vector.empty)
  }

  "A colour or weight" should "exist only within its range" in {
    CssColor.of(256, 0, 0) shouldBe None
    CssColor.of(0, -1, 0) shouldBe None
    CssFontWeight.of(450) shouldBe None
    CssFontWeight.of(900).map(_.value) shouldBe Some(900)
  }

  "Declarations" should "be equal by property and value" in {
    Css.italic(true) shouldBe Css.italic(true)
    Css.italic(true) should not be Css.italic(false)
    Css.styleText(Vector(Css.italic(true), Css.fontWeight(CssFontWeight.Normal))) shouldBe
      "font-style: italic; font-weight: 400"
  }

  // ---------------------------------------------------------------------------------------
  // Reading
  // ---------------------------------------------------------------------------------------

  "The reader" should "read what the builders write, to the same declaration" in {
    val written = Vector(
      Css.textAlign(CssTextAlign.Justify),
      Css.marginEnd(pt(7.25)),
      Css.textIndent(-pt(18)),
      Css.lineHeight(CssLineHeight.Multiple(2500)),
      Css.lineHeight(CssLineHeight.Exactly(Length.points(14))),
      Css.fontFamily(Vector("Calibri", "Segoe \"UI\""), Some(CssGenericFamily.SansSerif)),
      Css.fontWeight(CssFontWeight.Bold),
      Css.textLines(Set(CssTextLine.Underline)),
      Css.verticalAlign(CssVerticalAlign.Sub),
      Css.letterSpacing(pt(0.5)),
      Css.color(CssColor.rgb(0x123456))
    )
    written.foreach { declaration =>
      CssReader.read(declaration.render).declarations shouldBe Vector(declaration)
    }
  }

  it should "read Word's units and spellings into the typed form" in {
    read(
      "margin-top:0cm; MARGIN-BOTTOM: 8.0pt; margin-left:1in; text-indent:-.25in; line-height:107%"
    ) shouldBe Vector(
      "margin-top: 0",
      "margin-bottom: 8pt",
      "margin-left: 72pt",
      "text-indent: -18pt",
      "line-height: 1.07"
    )
    read("font-size:11.0pt;font-family:'Calibri',sans-serif;color:#1F3864") shouldBe Vector(
      "font-size: 11pt",
      "font-family: \"Calibri\", sans-serif",
      "color: #1f3864"
    )
    read(
      "color:rgb(255, 0, 0); background-color:#ff0; font-weight:bold; font-style:oblique"
    ) shouldBe
      Vector(
        "color: #ff0000",
        "background-color: #ffff00",
        "font-weight: 700",
        "font-style: italic"
      )
    read("font-size: 16px; letter-spacing: 1mm; margin-right: 1pc") shouldBe Vector(
      "font-size: 12pt",
      "letter-spacing: 2.83pt",
      "margin-right: 12pt"
    )
  }

  it should "let a later declaration of a property replace an earlier one, and read past !important" in {
    read("color: red; text-align: center; color: blue !important") shouldBe Vector(
      "text-align: center",
      "color: #0000ff"
    )
  }

  it should "drop every property outside the list, with the reason" in {
    dropped("mso-line-height-rule:exactly; position:fixed; background:url(x.png)") shouldBe Vector(
      "position: not a property Ember reads",
      "background: url(x.png): not a value Ember reads"
    )
  }

  it should "drop a value its builder does not take" in {
    read(
      "font-size:1.2em; margin-top:50%; line-height:normal; color:inherit; text-indent:calc(1pt + 2pt)"
    ) shouldBe empty
    dropped("text-decoration: underline wavy red green") shouldBe Vector(
      "text-decoration: underline wavy red green: not a value Ember reads"
    )
    read("font-weight: 450; font-size: -3pt; color: #12345") shouldBe empty
  }

  it should "not be led astray by a quoted or bracketed semicolon" in {
    read("""font-family: "a;b", serif; color: rgb(0, 0, 0)""") shouldBe Vector(
      "font-family: \"a;b\", serif",
      "color: #000000"
    )
    dropped("""color: expression(a;b); text-align: left""") shouldBe Vector(
      "color: expression(a;b): not a value Ember reads"
    )
  }

  it should "drop what is not a declaration" in {
    dropped("x; ;text-align:left") shouldBe Vector("x: not a declaration")
  }

  // ---------------------------------------------------------------------------------------
  // Fragments
  // ---------------------------------------------------------------------------------------

  "An imported element" should "carry its style as typed declarations, written back as style" in {
    val parsed = HtmlFragmentParser
      .parse("""<p style="text-align:center;mso-margin-top-alt:auto">a</p>""")
      .fold(error => fail(error.render), identity)

    parsed.fragments.map(HtmlFragment.render).mkString shouldBe
      """<p style="text-align: center">a</p>"""
    // Word's `mso-` hints are left out without a loss entry: they are not document content.
    parsed.diagnostics shouldBe empty
  }

  // ---------------------------------------------------------------------------------------
  // Borders, padding, page breaks and typed values
  // ---------------------------------------------------------------------------------------

  "Borders, padding and page breaks" should "be written and read back" in {
    val line = CssBorder.Line(CssBorderStyle.Double, pt(1.5), CssColor.rgb(0x112233))
    Vector(
      Css.borderTop(line),
      Css.borderStart(CssBorder.None),
      Css.paddingBottom(pt(4)),
      Css.pageBreakBefore(true)
    ).map(_.render) shouldBe Vector(
      "border-top: 1.5pt double #112233",
      "border-left: none",
      "padding-bottom: 4pt",
      "break-before: page"
    )
    read("border-bottom: 1px solid red; padding-left: 2pt; page-break-before: always") shouldBe
      Vector("border-bottom: 0.75pt solid #ff0000", "padding-left: 2pt", "break-before: page")
    read("border-top: solid; border-right: thin dotted rgb(0, 0, 255)") shouldBe
      Vector("border-top: 2.25pt solid #000000", "border-right: 0.75pt dotted #0000ff")
    dropped("border-top: 1pt wavy red") shouldBe
      Vector("border-top: 1pt wavy red: not a value Ember reads")
  }

  "A declaration" should "carry the typed value its builder took" in {
    CssReader
      .read("font-size: 12px; color: #abc; font-family: 'Calibri Light', serif")
      .declarations
      .map(_.typed) shouldBe Vector(
      CssValue.Size(Length.points(9)),
      CssValue.Colour(CssColor.rgb(0xaabbcc)),
      CssValue.Families(Vector("Calibri Light"), Some(CssGenericFamily.Serif))
    )
    Css.borderTop(CssBorder.None).typed shouldBe CssValue.Edge(CssBorder.None)
  }

  "The decoration shorthand" should "be read as lines, style and colour" in {
    read("text-decoration: underline double red") shouldBe Vector(
      "text-decoration: underline",
      "text-decoration-style: double",
      "text-decoration-color: #ff0000"
    )
    read("text-decoration-line: line-through; text-decoration-color: rgb(0, 128, 0)") shouldBe
      Vector("text-decoration: line-through", "text-decoration-color: #008000")
    read("line-height: 1.3167; display: none") shouldBe
      Vector("line-height: 1.317", "display: none")
    dropped("text-decoration: underline red blue") shouldBe
      Vector("text-decoration: underline red blue: not a value Ember reads")
  }
