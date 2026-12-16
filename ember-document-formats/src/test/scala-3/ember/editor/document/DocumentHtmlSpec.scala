package ember.editor.document

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.html.*
import ember.editor.richtext.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import DocumentFixture.*

/** The HTML of the Word profile (docs/WORD-LEVEL-PLAN.md, 5.3.6, 5.10 and the gate of WL2): the
  * export with presentation, the import of `style` and Word's dialect, and the round trip of a
  * formatted document. Run on both platforms, the same strings on each.
  */
final class DocumentHtmlSpec extends AnyFlatSpec with Matchers:

  private def html(document: Document): String =
    HtmlExport.render(document, profile.html).getOrElse(fail("a node without a shape"))

  /** HTML read into the profile, under the default template's head. */
  private def imported(source: String): Document =
    val read = HtmlImport
      .imported(
        source,
        schema,
        profile.htmlImport,
        NodeIdGenerator.sequential("i"),
        root,
        profile.htmlPolicy
      )
      .fold(error => fail(error.render), _.document)
    val body = read.inDocumentOrder.toVector
    Document.build(
      schema,
      root,
      body ++ (DefaultTemplate.headOf(head) +: DefaultTemplate.nodes),
      Some(head)
    ) match
      case Right(value)     => value
      case Left(violations) => fail(violations.map(_.render).mkString("; "))

  private def blocks(document: Document): Vector[EditorNode] =
    document.childrenOf(document.rootId).flatMap(document.node)

  "The export" should "write a heading, a paragraph in a style and direct formatting inline" in {
    html(sample) shouldBe
      """<h1 style="margin-top: 12pt; margin-bottom: 0; line-height: 1.079; """ +
      """font-family: &quot;Calibri Light&quot;, sans-serif; font-size: 16pt; color: #2f5496; """ +
      """font-weight: 400">Title</h1>""" +
      """<p class="MsoQuote" style="text-align: center; margin-top: 10pt; margin-bottom: 8pt; margin-left: 43.2pt; """ +
      """margin-right: 43.2pt; line-height: 1.079; font-family: &quot;Calibri&quot;, sans-serif; """ +
      """font-size: 11pt; color: #404040"><em>Quoted</em></p>""" +
      """<p style="text-align: center; margin-top: 6pt; margin-bottom: 0; margin-left: 36pt; """ +
      """text-indent: -18pt; line-height: 14pt; border-top: 1pt solid #ff0000; padding-top: 2pt; """ +
      """background-color: #d9e2f3; break-before: page; """ +
      """font-family: &quot;Calibri&quot;, sans-serif; font-size: 11pt">""" +
      """plain """ +
      """<span style="font-size: 14pt; color: #c00000"><strong>bold red </strong></span>""" +
      """<span style="text-decoration: underline; text-decoration-style: double; """ +
      """text-decoration-color: #0000ff">double </span>""" +
      """<span style="font-size: 7.33pt; vertical-align: super">2</span>""" +
      """<span style="letter-spacing: 1pt; background-color: #ffff00"> marked</span>""" +
      """<span lang="de-DE" style="font-family: &quot;Times New Roman&quot;, serif; """ +
      """text-transform: uppercase; font-variant: small-caps"> caps</span>""" +
      """</p>"""
  }

  "The editor" should "set a multiple of the line height against the font, as Word does" in {
    val shape   = profile.html.shapeIn(sample.node(id("h")).get, sample, RenderProfile.Editor)
    val heights = shape.toVector.flatMap {
      case HtmlShape.Element(_, _, _, _, presentation) =>
        presentation.filter(_.property eq CssProperty.LineHeight).map(_.render)
      case _ => Vector.empty
    }
    // 259/240 of Calibri Light's line, 1.221 of its size.
    heights shouldBe Vector("line-height: 1.318")
  }

  "A run outside a text block" should "keep the rich-text profile's shape" in {
    profile.html.shapeIn(
      TextNode(id("x"), "x", MarkSet.empty),
      sample,
      RenderProfile.Content
    ) shouldBe
      Some(HtmlShape.TextRun("span", "x"))
  }

  // ---------------------------------------------------------------------------------------
  // The round trip
  // ---------------------------------------------------------------------------------------

  /** What HTML carries of a block's formatting, resolved. */
  private def carried(format: ResolvedBlockFormat) = (
    format.alignment,
    format.spaceBefore,
    format.spaceAfter,
    format.indentStart,
    format.indentEnd,
    format.firstLineIndent,
    format.lineSpacing,
    format.borderTop,
    format.borderBottom,
    format.borderStart,
    format.borderEnd,
    format.shading,
    format.pageBreakBefore
  )

  private def runsOf(document: Document, block: NodeId): Vector[(String, MarkSet)] =
    val context = FormatContext.of(document)
    Flow
      .runs(document, block)
      .flatMap(document.node)
      .collect { case run: TextNode => run.text -> plain(context.run(document, run.id).marks) }
      .toVector

  /** Marks without the theme a colour came from: HTML carries the colour alone. */
  private def plain(marks: MarkSet): MarkSet = MarkSet.from(marks.marks.map {
    case TextColor(Color.Rgb(value, _))            => TextColor(Color.rgb(value))
    case Highlight(Color.Rgb(value, _))            => Highlight(Color.rgb(value))
    case UnderlineStyle(kind, Color.Rgb(value, _)) => UnderlineStyle(kind, Color.rgb(value))
    case other                                     => other
  })

  /** Adjacent runs of the same formatting as one, as an import merges them. */
  private def merged(runs: Vector[(String, MarkSet)]) =
    runs.foldLeft(Vector.empty[(String, MarkSet)]) { case (done, (text, marks)) =>
      done.lastOption match
        case Some((before, last)) if last == marks => done.init :+ (before + text, marks)
        case _                                     => done :+ (text, marks)
    }

  private def sameFormatting(original: Document, back: Document): Unit =
    val before  = blocks(original)
    val after   = blocks(back)
    val context = FormatContext.of(original)
    val again   = FormatContext.of(back)
    after.map(_.getClass) shouldBe before.map(_.getClass)
    before.zip(after).foreach { (was, is) =>
      withClue(s"block ${was.id.value}: ") {
        carried(again.block(back, is.id)) shouldBe carried(context.block(original, was.id))
        merged(runsOf(back, is.id)) shouldBe merged(runsOf(original, was.id))
      }
    }

  "A formatted document" should "come back from its HTML with the same formatting" in {
    sameFormatting(sample, imported(html(sample)))
  }

  it should "come back with borders on every side, a hanging indent and a multiple" in {
    val boxed = document(
      Vector("a", "b"),
      Vector(
        ParagraphNode(
          id("a"),
          Vector(id("a.t")),
          FormatSet.of(
            IndentStart(pt(36)),
            IndentEnd(pt(18)),
            FirstLineIndent(-pt(18)),
            LineSpacing(LineRule.Multiple(276)),
            BorderStart(Border(BorderStyle.Double, pt(1.5), Color.rgb(0x00ff00), pt(4))),
            BorderEnd(Border(BorderStyle.Dotted, pt(0.5), Color.rgb(0x112233), pt(1))),
            BorderBottom(Border(BorderStyle.Dashed, pt(0.75), Color.rgb(0x445566), Length.zero)),
            Alignment(Align.Justify)
          )
        ),
        text("a.t", "boxed"),
        ParagraphNode(id("b"), Vector(id("b.t")), FormatSet.of(ParagraphStyle(StyleId("Title")))),
        text("b.t", "A title", StandardMarks.Emphasis, MarkOff(StandardMarks.Strong.markId))
      )
    )
    sameFormatting(boxed, imported(html(boxed)))
  }

  // ---------------------------------------------------------------------------------------
  // Word's dialect
  // ---------------------------------------------------------------------------------------

  "A paste from Word" should "take its styles by class, its direct formatting by style" in {
    val pasted = imported(
      """<html xmlns:o="urn:schemas-microsoft-com:office:office"><body>""" +
        """<p class=MsoTitle>Report<o:p></o:p></p>""" +
        """<p class=MsoNormal style='margin-bottom:0cm;line-height:107%;mso-pagination:none'>""" +
        """<b><span style='font-size:14.0pt;font-family:"Arial",sans-serif;color:red;""" +
        """mso-bidi-font-family:Arial'>Bold</span></b>""" +
        """<span style='font-weight:normal'> plain</span><sup>2</sup>""" +
        """<span style='background:yellow;mso-highlight:yellow'> hi</span>""" +
        """<span style='text-decoration:underline;text-underline:double'> u</span><o:p></o:p></p>""" +
        """<p class=MsoQuote>Said</p>""" +
        """</body></html>"""
    )
    val Vector(title, normal, quote) = blocks(pasted): @unchecked
    title shouldBe a[ParagraphNode]
    title.asInstanceOf[ParagraphNode].format shouldBe FormatSet.of(ParagraphStyle(StyleId("Title")))
    quote.asInstanceOf[ParagraphNode].format shouldBe FormatSet.of(ParagraphStyle(StyleId("Quote")))

    normal.asInstanceOf[ParagraphNode].format shouldBe
      FormatSet.of(SpaceAfter(Length.zero), LineSpacing(LineRule.Multiple(257)))
    pasted.childrenOf(normal.id).flatMap(pasted.node).collect { case run: TextNode =>
      run.text -> run.marks
    } shouldBe Vector(
      "Bold" -> MarkSet.of(
        StandardMarks.Strong,
        FontSize.points(14),
        FontFamily(FontName("Arial")),
        TextColor(Color.rgb(0xff0000))
      ),
      " plain" -> MarkSet.empty,
      "2"      -> MarkSet.of(VerticalPosition(Script.Superscript)),
      " hi"    -> MarkSet.of(Highlight(Color.rgb(0xffff00))),
      " u"     -> MarkSet.of(StandardMarks.Underline)
    )
  }

  // ---------------------------------------------------------------------------------------
  // Neighbours, cells, hidden text, the editor's surface
  // ---------------------------------------------------------------------------------------

  private def styleOf(document: Document, node: String, shown: RenderProfile): String =
    profile.html.shapeIn(document.node(id(node)).get, document, shown) match
      case Some(HtmlShape.Element(_, _, _, _, presentation)) => Css.styleText(presentation)
      case Some(HtmlShape.TextRun(_, _, _, _, presentation)) => Css.styleText(presentation)
      case None                                              => fail(s"no shape for $node")

  "Paragraphs with the same borders" should "stand in one box, the border between them" in {
    val line    = Border(BorderStyle.Single, pt(1), Color.rgb(0xff0000), pt(4))
    val between = Border(BorderStyle.Dotted, pt(1), Color.rgb(0x0000ff), pt(2))
    val boxed   = FormatSet.of(
      BorderTop(line),
      BorderBottom(line),
      BorderBetween(between),
      SpaceAfter(pt(6))
    )
    val grouped = document(
      Vector("a", "b"),
      Vector(
        ParagraphNode(id("a"), Vector(id("a.t")), boxed),
        text("a.t", "one"),
        ParagraphNode(id("b"), Vector(id("b.t")), boxed),
        text("b.t", "two")
      )
    )
    val first  = styleOf(grouped, "a", RenderProfile.Content)
    val second = styleOf(grouped, "b", RenderProfile.Content)
    first should include("margin-bottom: 0;")
    first should include("border-top: 1pt solid #ff0000; padding-top: 4pt")
    first should include("padding-bottom: 6pt")
    first should not include "border-bottom"
    second should include("border-top: 1pt dotted #0000ff; padding-top: 2pt")
    second should include("border-bottom: 1pt solid #ff0000; padding-bottom: 4pt")
  }

  "Contextual spacing" should "drop the space between two list paragraphs" in {
    val listed = document(
      Vector("a", "b"),
      Vector(
        ParagraphNode(
          id("a"),
          Vector(id("a.t")),
          FormatSet.of(ParagraphStyle(StyleId("ListParagraph")))
        ),
        text("a.t", "one"),
        ParagraphNode(
          id("b"),
          Vector(id("b.t")),
          FormatSet.of(ParagraphStyle(StyleId("ListParagraph")))
        ),
        text("b.t", "two")
      )
    )
    styleOf(listed, "a", RenderProfile.Content) should include(
      "margin-top: 0; margin-bottom: 0;"
    )
    styleOf(listed, "b", RenderProfile.Content) should include("margin-top: 0; margin-bottom: 8pt")
  }

  "A table cell" should "carry its shading and vertical alignment there and back" in {
    import ember.editor.table.*
    val table = document(
      Vector("t"),
      Vector(
        TableNode(id("t"), Vector(id("r")), header = false),
        TableRowNode(id("r"), Vector(id("c"))),
        TableCellNode(
          id("c"),
          Vector(id("c.p")),
          format = FormatSet.of(
            CellShading(Color.rgb(0xd9e2f3)),
            CellVerticalAlignment(VerticalAlign.Center)
          )
        ),
        ParagraphNode(id("c.p"), Vector(id("c.t"))),
        text("c.t", "cell")
      )
    )
    val written = html(table)
    written should include("background-color: #d9e2f3; vertical-align: middle")
    val back = imported(written)
    back.inDocumentOrder.collect { case cell: TableCellNode => cell.format }.toVector shouldBe
      Vector(
        FormatSet.of(CellShading(Color.rgb(0xd9e2f3)), CellVerticalAlignment(VerticalAlign.Center))
      )
  }

  "Hidden text" should "be left out of the export and shown dotted in the editor" in {
    val hidden = document(
      Vector("a"),
      Vector(
        ParagraphNode(id("a"), Vector(id("a.t"), id("a.h"))),
        text("a.t", "seen "),
        text("a.h", "unseen", Hidden)
      )
    )
    styleOf(hidden, "a.h", RenderProfile.Content) shouldBe "display: none"
    styleOf(hidden, "a.h", RenderProfile.Editor) shouldBe
      "text-decoration: underline; text-decoration-style: dotted"
    imported(html(hidden)).inDocumentOrder.collect { case run: TextNode =>
      run.text -> run.marks
    }.toVector shouldBe Vector("seen " -> MarkSet.empty, "unseen" -> MarkSet.of(Hidden))
  }

  "The editor's surface" should "add up the margins of its blocks, as Word spaces paragraphs" in {
    styleOf(sample, "root", RenderProfile.Editor) shouldBe "display: flex; flex-direction: column"
    profile.html.shapeIn(sample.root, sample, RenderProfile.Content) shouldBe
      profile.html.shapeOf(sample.root, RenderProfile.Content)
  }

  // ---------------------------------------------------------------------------------------
  // Languages, for the browser's spell check (WL4)
  // ---------------------------------------------------------------------------------------

  private def langOf(document: Document, node: String, shown: RenderProfile): Option[String] =
    profile.html.shapeIn(document.node(id(node)).get, document, shown) match
      case Some(HtmlShape.Element(_, attributes, _, _, _)) =>
        attributes.find(_.name == "lang").map(_.value)
      case Some(HtmlShape.TextRun(_, _, attributes, _, _)) =>
        attributes.find(_.name == "lang").map(_.value)
      case None => fail(s"no shape for $node")

  "A block in a language of its own" should "say it with `lang`, and the editor's root the document's" in {
    val quote  = StyleId("Quote")
    val german = Language(LanguageTag("de-DE"))
    val styles = DefaultTemplate.styles.map(style =>
      if style.styleId != quote then style
      else style.copy(format = style.format.copy(marks = style.format.marks + german))
    )
    val template = (StyleSheetNode.of(DefaultTemplate.defaults, styles) +: styles) ++
      DefaultTemplate.nodes.drop(1 + DefaultTemplate.styles.length)
    val written = document(
      Vector("q", "p"),
      Vector(
        ParagraphNode(id("q"), Vector(id("q.a"), id("q.b")), FormatSet.of(ParagraphStyle(quote))),
        text("q.a", "Ein Zitat, "),
        text("q.b", "a quote", Language(LanguageTag("en-US"))),
        ParagraphNode(id("p"), Vector(id("p.t"))),
        text("p.t", "plain")
      ),
      template
    )
    langOf(written, "root", RenderProfile.Editor) shouldBe Some("en-US")
    langOf(written, "q", RenderProfile.Editor) shouldBe Some("de-DE")
    langOf(written, "q", RenderProfile.Content) shouldBe Some("de-DE")
    // A run says its language where it differs from its block's.
    langOf(written, "q.a", RenderProfile.Editor) shouldBe None
    langOf(written, "q.b", RenderProfile.Editor) shouldBe Some("en-US")
    langOf(written, "p", RenderProfile.Editor) shouldBe None
    langOf(written, "p.t", RenderProfile.Editor) shouldBe None
  }
