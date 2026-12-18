package ember.editor.docx

import ember.editor.core.*
import ember.editor.field.{FieldKind, FieldNode, ReferenceShow, TocNode, TocSpec}
import ember.editor.format.*
import ember.editor.image.{ImageNode, PositivePixels}
import ember.editor.list.{ListItemNode, ListKind, ListNode, ListNumbering}
import ember.editor.note.{NoteKind, NoteNode}
import ember.editor.richtext.{BreakKind, BreakNode, HeadingLevel, HeadingNode, ParagraphNode, StandardMarks}
import ember.editor.section.{FirstSectionNode, FloatAlign, FloatAxis, FloatDistances, FloatFrom, FloatWrap, Floating, HeaderFooterNode, HeaderFooterRole, HeaderFooterVariant, Hyphenation, LineNumbering, OddEvenPages, PageNumbering, PageSize, SectionBreak, SectionNode, SectionStart, TextBoxNode, TitlePage}
import ember.editor.table.*

import java.awt.image.BufferedImage
import java.awt.{BasicStroke, GradientPaint, RenderingHints}
import java.io.ByteArrayOutputStream
import java.nio.file.{Files, Path, Paths}
import javax.imageio.ImageIO
import scala.concurrent.duration.Duration
import scala.concurrent.{Await, ExecutionContext, Future}

/** DOCX files made in Ember, for the check by hand in Word and LibreOffice
  * (docs/WORD-LEVEL-PLAN.md, Q-WL5, appendices P.6 and Q.8; docs/RELEASE-3.0.0.md, decision 2):
  * styles with run and paragraph formatting, tables with merged cells and a table style, lists,
  * pictures, the page setup of a file Ember read and wrote again; and since DX3
  * (docs/RELEASE-3.1.0.md) headers and footers with their variants and page fields, footnotes and
  * endnotes, and a table of contents with captions and cross-references. Each document says in its
  * own text what a reader should see. Every file is read back with Ember's own reader before it is
  * kept; the losses of the export and of that import are printed, by kind.
  *
  * `ember-docxJVM/Test/runMain ember.editor.docx.WordHandcheck [<folder>]` writes the files into
  * `<folder>`, by default `target/word-handcheck`.
  *
  * `ember-docxJVM/Test/runMain ember.editor.docx.WordHandcheck --round-trip <in.docx> <out.docx>`
  * reads a file of one's own, adds nothing, and writes it again, for a round trip opened in Word.
  * It prints the losses by kind and the subject WordprocessingML names, never text of the document.
  */
object WordHandcheck:

  private given ExecutionContext = ExecutionContext.parasitic

  private def await[A](future: Future[A]): A = Await.result(future, Duration.Inf)

  // The Word level with the review (DX4): it reads every file of the others as the Word level does.
  private val schema = DocxReviewSpec.schema

  def main(args: Array[String]): Unit =
    args.toList match
      case "--round-trip" :: in :: out :: Nil =>
        roundTrip(Paths.get(in), Paths.get(out))
      case rest =>
        val folder = Paths.get(rest.headOption.getOrElse("target/word-handcheck"))
        Files.createDirectories(folder)
        val media = DocxMediaStore.inMemory()
        Vector(
          "01-formatvorlagen.docx"             -> styles,
          "02-tabellen.docx"                   -> tables,
          "03-listen.docx"                     -> lists,
          "04-bilder.docx"                     -> pictures(media),
          "05-seiteneinrichtung.docx"          -> pageSetup(media),
          "06-kopf-und-fusszeilen.docx"        -> headersAndFooters,
          "07-fussnoten.docx"                  -> notes,
          "08-verzeichnis.docx"                -> contents,
          "09-kommentare-und-aenderungen.docx" -> review,
          "10-objekte-und-zeilen.docx"         -> objects(media),
          "11-bilder-gedreht.docx"             -> turned(media)
        ).foreach((name, document) => keep(folder.resolve(name), document, media))

  // -------------------------------------------------------------------------------------------
  // Writing and checking
  // -------------------------------------------------------------------------------------------

  /** The document as DOCX at `file`, after Ember's own reader took it. */
  private def keep(file: Path, document: DocumentRead, media: DocxMediaStore): Unit =
    val exported = await(DocxExport.write(document, media))
      .fold(
        error => throw new IllegalStateException(s"${file.getFileName}: ${error.kind}"),
        identity
      )
    val again = await(
      DocxImport.read(
        exported.bytes,
        schema,
        DocxMediaStore.inMemory(),
        NodeIdGenerator.sequential("r")
      )
    ).fold(
      error => throw new IllegalStateException(s"${file.getFileName}: ${error.kind}"),
      identity
    )
    // A list item says in its text which label it should have: Ember's, of the file read back.
    val labels = DocxNumberingSpec.labelled(again.document).flatMap { (text, label) =>
      said.findFirstMatchIn(text).map(m => Option(m.group(1)).getOrElse(m.group(2)) -> label)
    }
    labels.collect { case (wanted, label) if wanted != label => (wanted, label) }.foreach {
      (wanted, label) =>
        throw new IllegalStateException(s"${file.getFileName}: $label where the text says $wanted")
    }
    Files.write(file, exported.bytes)
    println(s"${file.getFileName}: ${exported.bytes.length} bytes, ${labels.length} labels as said")
    report("  export", exported.losses)
    report("  import", again.losses)

  private val said = "\\((.)\\)|soll (?:wieder )?(\\S+) sein".r

  private def report(stage: String, losses: Vector[DocxLoss]): Unit =
    if losses.isEmpty then println(s"$stage: no losses")
    else losses.foreach(loss => println(s"$stage: ${loss.kind} ${loss.what} x${loss.count}"))

  private def roundTrip(in: Path, out: Path): Unit =
    val media = DocxMediaStore.inMemory()
    val first = await(
      DocxImport.read(Files.readAllBytes(in), schema, media, NodeIdGenerator.sequential("n"))
    ).fold(error => throw new IllegalStateException(error.kind), identity)
    report("import", first.losses)
    val exported = await(DocxExport.write(first.document, media))
      .fold(error => throw new IllegalStateException(error.kind), identity)
    report("export", exported.losses)
    Option(out.toAbsolutePath.getParent).foreach(Files.createDirectories(_))
    Files.write(out, exported.bytes)
    println(s"written: ${exported.bytes.length} bytes")

  // -------------------------------------------------------------------------------------------
  // Building documents
  // -------------------------------------------------------------------------------------------

  /** The nodes of one new document of the Word profile, each with an id of its own. */
  private final class Blocks:
    private var next  = 0
    private val built = Vector.newBuilder[EditorNode]

    def id(): NodeId =
      next += 1
      NodeId(s"h$next")

    def add(node: EditorNode): NodeId =
      built += node
      node.id

    def text(value: String, marks: TextMark*): NodeId =
      add(TextNode(id(), value, MarkSet.of(marks*)))

    def paragraph(format: FormatSet, inlines: NodeId*): NodeId =
      add(ParagraphNode(id(), inlines.toVector, format))

    def para(value: String, properties: FormatProperty*): NodeId =
      paragraph(FormatSet.of(properties*), text(value))

    def empty(): NodeId = add(ParagraphNode(id(), Vector.empty))

    def heading(level: HeadingLevel, value: String): NodeId =
      add(HeadingNode(id(), Vector(text(value)), level))

    /** A paragraph that ends its page: its text, then a page break. */
    def lastOnPage(value: String): NodeId =
      paragraph(FormatSet.empty, text(value), add(BreakNode(id(), BreakKind.Page)))

    /** A header or footer whose one paragraph has `inlines`. */
    def story(role: HeaderFooterRole, variant: HeaderFooterVariant, inlines: NodeId*): NodeId =
      add(HeaderFooterNode(id(), role, variant, Vector(paragraph(FormatSet.empty, inlines*))))

    def field(kind: FieldKind): NodeId = add(FieldNode(id(), kind))

    /** A note of `kind` whose one paragraph says `value`. */
    def note(kind: NoteKind, value: String): NodeId =
      add(NoteNode(id(), kind, Vector(para(value))))

    /** The document of the blocks, with the template's styles and numbering and `styles` beside
      * them, and `first`, the first section's setup, in the head.
      */
    def document(
        blocks: Vector[NodeId],
        styles: Vector[StyleNode] = Vector.empty,
        first: Option[FirstSectionNode] = None,
        parts: Vector[NodeId] = Vector.empty
    ): Document =
      val sheet = StyleSheetNode.of(DefaultTemplate.defaults, DefaultTemplate.styles ++ styles)
      val root  = RootNode(id(), blocks)
      val bare  = DefaultTemplate.headOf(id())
      val head  = bare.copy(children = bare.children ++ first.map(_.id) ++ parts)
      val nodes = built.result() ++ Vector(root, head, sheet) ++ DefaultTemplate.styles ++ styles ++
        (DefaultTemplate.numberingNode +: DefaultTemplate.definitions) ++ first
      Document
        .build(schema, root.id, nodes, Some(head.id))
        .fold(errors => throw new IllegalStateException(errors.mkString("; ")), identity)

  private def style(value: String): ParagraphStyle = ParagraphStyle(StyleId(value))

  private val red    = Color.rgb(0xc00000)
  private val blue   = Color.rgb(0x2f5597)
  private val filler =
    "Ember setzt diesen Absatz als Blocksatz. Er ist lang genug, dass er über mehrere Zeilen " +
      "läuft, damit man sieht, dass die Zeilen bis auf die letzte an beiden Rändern stehen."

  /** Title and subtitle, three heading levels, run formatting, alignment, indents, spacing, and a
    * paragraph and a character style of the document's own.
    */
  def styles: Document =
    val b    = new Blocks
    val note = StyleNode.of(
      StyleId("Hinweis"),
      StyleKind.Paragraph,
      name = "Hinweis",
      basedOn = Some(DefaultTemplate.Normal),
      next = Some(DefaultTemplate.Normal),
      format = StyleFormat(
        block = FormatSet.of(
          Shading(Color.rgb(0xe7f0fa)),
          BorderStart(Border(BorderStyle.Single, Length.points(3), blue, Length.points(4))),
          IndentStart(Length.millimetres(5))
        ),
        marks = MarkSet.of(StandardMarks.Emphasis, TextColor(blue))
      ),
      gallery = true
    )
    val marked = StyleNode.of(
      StyleId("Markiert"),
      StyleKind.Character,
      name = "Markiert",
      basedOn = Some(DefaultTemplate.DefaultParagraphFont),
      format = StyleFormat(marks = MarkSet.of(StandardMarks.Strong, TextColor(red))),
      gallery = true
    )
    def run(value: String, marks: TextMark*): Vector[NodeId] =
      Vector(b.text(value, marks*), b.text(", "))
    val formatted = b.paragraph(
      FormatSet.empty,
      (Vector(b.text("Zeichenformat: ")) ++
        run("fett", StandardMarks.Strong) ++
        run("kursiv", StandardMarks.Emphasis) ++
        run("unterstrichen", StandardMarks.Underline) ++
        run(
          "doppelt unterstrichen",
          StandardMarks.Underline,
          UnderlineStyle(UnderlineKind.Double)
        ) ++
        run("durchgestrichen", StandardMarks.Strike) ++
        run("dunkelrot", TextColor(red)) ++
        run("gelb hervorgehoben", Highlight(Color.rgb(0xffff00))) ++
        run("14 Punkt", FontSize.points(14)) ++
        run("Courier New", FontFamily(FontName("Courier New"))) ++
        run("Kapitälchen", SmallCaps) ++
        run("Großbuchstaben", AllCaps) ++
        Vector(
          b.text("x"),
          b.text("2", VerticalPosition(Script.Superscript)),
          b.text(" und H"),
          b.text("2", VerticalPosition(Script.Subscript)),
          b.text("O.")
        ))*
    )
    val withCharacterStyle = b.paragraph(
      FormatSet.empty,
      b.text("Dieses Wort hat die Zeichenformatvorlage "),
      b.text("Markiert", CharacterStyle(StyleId("Markiert"))),
      b.text(": fett und dunkelrot.")
    )
    b.document(
      Vector(
        b.para("Ember 3.0: Formatvorlagen", style("Title")),
        b.para("Eine Datei, die Ember geschrieben hat", style("Subtitle")),
        b.para(
          "Diese Datei ist in Ember gebaut und mit ember-docx geschrieben. Word und LibreOffice " +
            "sollen sie ohne Reparaturmeldung öffnen. Jeder Absatz sagt, wie er aussehen soll."
        ),
        b.heading(HeadingLevel.H1, "Überschrift 1"),
        b.para("Die Überschriften haben die Formatvorlagen Überschrift 1 bis 3 der Vorlage."),
        b.heading(HeadingLevel.H2, "Überschrift 2"),
        b.para("Text unter Überschrift 2."),
        b.heading(HeadingLevel.H3, "Überschrift 3"),
        formatted,
        withCharacterStyle,
        b.para("Dieser Absatz ist zentriert.", Alignment(Align.Center)),
        b.para("Dieser Absatz ist rechtsbündig.", Alignment(Align.End)),
        b.para(filler, Alignment(Align.Justify)),
        b.para(
          "Dieser Absatz ist links 2 cm eingerückt, und seine erste Zeile noch 1 cm mehr. " +
            "Er ist lang genug für eine zweite Zeile, damit man den Unterschied sieht.",
          IndentStart(Length.millimetres(20)),
          FirstLineIndent(Length.millimetres(10))
        ),
        b.para(
          "Dieser Absatz hat 18 Punkt Abstand davor und danach und doppelten Zeilenabstand. " +
            "Er ist lang genug für eine zweite Zeile.",
          SpaceBefore(Length.points(18)),
          SpaceAfter(Length.points(18)),
          LineSpacing.hundredths(200)
        ),
        b.para(
          "Dieser Absatz hat die Absatzformatvorlage Hinweis: hellblau hinterlegt, links ein " +
            "blauer Strich, kursiv und blau.",
          style("Hinweis")
        )
      ),
      Vector(note, marked)
    )

  /** A table with merged cells and the grid's borders, and a table with a table style. */
  def tables: Document =
    val b          = new Blocks
    val alignments = Vector(ColumnAlignment.Left, ColumnAlignment.Center, ColumnAlignment.Right)
    def cell(row: Int, column: Int, text: String, properties: FormatProperty*): NodeId =
      val paragraph = if text.isEmpty then b.empty() else b.para(text)
      b.add(
        TableCellNode(
          b.id(),
          Vector(paragraph),
          row == 0,
          alignments(column),
          FormatSet.of(properties*)
        )
      )
    def row(cells: NodeId*)(properties: FormatProperty*): NodeId =
      b.add(TableRowNode(b.id(), cells.toVector, FormatSet.of(properties*)))
    def table(rows: Vector[NodeId], properties: FormatProperty*): NodeId =
      b.add(TableNode(b.id(), rows, header = true, alignments, FormatSet.of(properties*)))
    val merged = table(
      Vector(
        row(
          cell(0, 0, "Kopf über zwei Spalten", ColumnSpan(2)),
          cell(0, 1, "", Covered),
          cell(0, 2, "Rechts")
        )(RepeatHeaderRow(true)),
        row(
          cell(1, 0, "links"),
          cell(1, 1, "Mitte"),
          cell(
            1,
            2,
            "zwei Zeilen hoch",
            RowSpan(2),
            CellVerticalAlignment(VerticalAlign.Center),
            CellShading(Color.rgb(0xfff2cc))
          )
        )(),
        row(cell(2, 0, "links"), cell(2, 1, "Mitte"), cell(2, 2, "", Covered))(),
        row(
          cell(3, 0, "eine Zelle über alle drei Spalten", ColumnSpan(3)),
          cell(3, 1, "", Covered),
          cell(3, 2, "", Covered)
        )()
      ),
      TableStyle(DefaultTemplate.TableGrid),
      ColumnWidths(Vector(Length.millimetres(35), Length.millimetres(50), Length.millimetres(70)))
    )
    val styled = table(
      Vector(
        row(cell(0, 0, "Monat"), cell(0, 1, "Stück"), cell(0, 2, "Umsatz"))(RepeatHeaderRow(true)),
        row(cell(1, 0, "Januar"), cell(1, 1, "12"), cell(1, 2, "1.200 €"))(),
        row(cell(2, 0, "Februar"), cell(2, 1, "9"), cell(2, 2, "900 €"))(),
        row(cell(3, 0, "März"), cell(3, 1, "15"), cell(3, 2, "1.500 €"))(),
        row(cell(4, 0, "April"), cell(4, 1, "11"), cell(4, 2, "1.100 €"))()
      ),
      TableStyle(DefaultTemplate.GridTable4),
      TableStyleOptions(TableLook.word),
      ColumnWidths(Vector(Length.millimetres(50), Length.millimetres(40), Length.millimetres(50)))
    )
    b.document(
      Vector(
        b.heading(HeadingLevel.H1, "Tabelle mit verbundenen Zellen"),
        b.para(
          "Die Tabelle hat Gitternetzlinien (Formatvorlage Tabellenraster), drei Spalten von " +
            "3,5, 5 und 7 cm, links, zentriert und rechts ausgerichtet. In der ersten Zeile ist " +
            "„Kopf über zwei Spalten“ über die ersten beiden Spalten verbunden; sie wiederholt " +
            "sich als Überschriftenzeile. „zwei Zeilen hoch“ ist über die Zeilen 2 und 3 verbunden, " +
            "senkrecht zentriert und hellgelb. Die letzte Zeile ist eine Zelle über alle drei Spalten."
        ),
        merged,
        b.heading(HeadingLevel.H1, "Tabelle mit Tabellenformatvorlage"),
        b.para(
          "Diese Tabelle hat die Formatvorlage Gitternetztabelle 4 – Akzent 1: eine blaue " +
            "Kopfzeile mit weißer, fetter Schrift, die erste Spalte fett und gebänderte Zeilen."
        ),
        styled,
        b.para("Ende der Datei.")
      )
    )

  /** Bullets with a nested list, numbers, a second block in an item, a list that starts again and
    * one that goes on counting, and a list of three levels.
    */
  def lists: Document =
    val b                                  = new Blocks
    def item(blocks: NodeId*): NodeId      = b.add(ListItemNode(b.id(), blocks.toVector))
    def items(texts: String*): Seq[NodeId] = texts.map(text => item(b.para(text)))
    def list(kind: ListKind, numbering: Option[ListNumbering], children: NodeId*): NodeId =
      b.add(
        ListNode(b.id(), children.toVector, kind, format = FormatSet.from(numbering.toVector))
      )
    val bullets = Some(ListNumbering(DefaultTemplate.Bullets))
    val numbers = Some(ListNumbering(DefaultTemplate.Numbers))
    val outline = Some(ListNumbering(DefaultTemplate.Outline))
    b.document(
      Vector(
        b.heading(HeadingLevel.H1, "Aufzählung"),
        list(
          ListKind.Unordered,
          bullets,
          item(b.para("erster Punkt (•)")),
          item(
            b.para("zweiter Punkt (•) mit einer eingerückten Liste darunter"),
            list(ListKind.Unordered, None, items("eingerückt (◦)", "eingerückt (◦)")*)
          ),
          item(b.para("dritter Punkt (•)"))
        ),
        b.heading(HeadingLevel.H1, "Nummerierung"),
        list(
          ListKind.Ordered,
          numbers,
          item(b.para("soll 1. sein")),
          item(
            b.para("soll 2. sein"),
            b.para("zweiter Absatz von Punkt 2, ohne Nummer, eingerückt wie der Text darüber")
          ),
          item(b.para("soll 3. sein"))
        ),
        b.para("Ein Absatz zwischen den Listen."),
        list(ListKind.Ordered, numbers, items("neue Liste: soll wieder 1. sein")*),
        b.para("Noch ein Absatz zwischen den Listen."),
        list(
          ListKind.Ordered,
          Some(ListNumbering(DefaultTemplate.Numbers, continues = true)),
          items("zählt weiter: soll 2. sein")*
        ),
        b.heading(HeadingLevel.H1, "Liste mit drei Ebenen"),
        list(
          ListKind.Ordered,
          outline,
          item(
            b.para("soll 1. sein"),
            list(
              ListKind.Ordered,
              None,
              item(
                b.para("soll 1.1. sein"),
                list(ListKind.Ordered, None, items("soll 1.1.1. sein", "soll 1.1.2. sein")*)
              ),
              item(b.para("soll 1.2. sein"))
            )
          ),
          item(b.para("soll 2. sein"))
        ),
        b.para("Ende der Datei.")
      )
    )

  /** A picture at the size its pixels say, the same picture at half that, and text around them. */
  def pictures(media: DocxMediaStore): Document =
    val b      = new Blocks
    val stored = await(media.store(png(), "image/png", "ember-testbild.png"))
      .fold(error => throw new IllegalStateException(error.kind), identity)
    val alt  = "Testbild: blauer Farbverlauf mit der Aufschrift Ember 3.0"
    val full = b.add(ImageNode(b.id(), stored, alt = alt, title = Some("Ember-Testbild")))
    val half = b.add(
      ImageNode(
        b.id(),
        stored,
        alt = alt,
        width = Some(PositivePixels(160)),
        height = Some(PositivePixels(80))
      )
    )
    b.document(
      Vector(
        b.heading(HeadingLevel.H1, "Bilder"),
        b.para(
          "Das erste Bild steht in einer eigenen Zeile, 320 × 160 Pixel groß (etwa 8,5 × 4,2 cm): " +
            "ein blauer Verlauf mit weißem Rahmen und der Aufschrift „Ember 3.0“. Es hat einen " +
            "Alternativtext."
        ),
        b.paragraph(FormatSet.of(Alignment(Align.Center)), full),
        b.paragraph(
          FormatSet.empty,
          b.text("Das zweite Bild ist dasselbe in halber Größe, mitten im Text: vorher "),
          half,
          b.text(" nachher. Die Zeile wird so hoch wie das Bild.")
        ),
        b.para("Ende der Datei.")
      )
    )

  /** Pictures turned and cropped (WL11): a quarter of the picture cut away on the right, the
    * picture turned by 30 degrees in its line, turned a quarter and cropped, and one floating
    * beside the text, turned by 15 degrees.
    */
  def turned(media: DocxMediaStore): Document =
    import ember.editor.document.{PictureCrop, PictureRotation}
    import ember.editor.section.*
    val b      = new Blocks
    val stored = await(media.store(png(), "image/png", "ember-testbild.png"))
      .fold(error => throw new IllegalStateException(error.kind), identity)
    def picture(width: Int, height: Int, alt: String, format: FormatProperty*): NodeId =
      b.add(
        ImageNode(
          b.id(),
          stored,
          alt = alt,
          width = Some(PositivePixels(width)),
          height = Some(PositivePixels(height)),
          format = FormatSet.of(format*)
        )
      )
    val cropped = picture(120, 80, "beschnitten", PictureCrop(0, 0, 25000, 0))
    val turned  = picture(160, 80, "gedreht", PictureRotation(30 * PictureRotation.PerDegree))
    val both    = picture(
      90,
      80,
      "gedreht und beschnitten",
      PictureRotation(90 * PictureRotation.PerDegree),
      PictureCrop(10000, 0, 30000, 0)
    )
    val floating = picture(
      160,
      80,
      "schwebend und gedreht",
      PictureRotation(15 * PictureRotation.PerDegree),
      Floating(
        FloatAxis(FloatFrom.Margin, align = Some(FloatAlign.End)),
        FloatAxis(FloatFrom.Paragraph, Length.zero),
        FloatWrap.Square,
        FloatDistances()
      )
    )
    b.document(
      Vector(
        b.heading(HeadingLevel.H1, "Bilder, gedreht und beschnitten"),
        b.paragraph(
          FormatSet.empty,
          b.text("Beschnitten: rechts ein Viertel weg, 120 × 80 Pixel: "),
          cropped,
          b.text(" Ende.")
        ),
        b.paragraph(
          FormatSet.empty,
          b.text("Um 30 Grad gedreht, 160 × 80 Pixel, die Zeile hält Abstand: "),
          turned,
          b.text(" Ende.")
        ),
        b.paragraph(
          FormatSet.empty,
          b.text("Um 90 Grad gedreht und links 10 %, rechts 30 % beschnitten: "),
          both,
          b.text(" Ende.")
        ),
        b.paragraph(
          FormatSet.empty,
          floating,
          b.text(
            "Rechts am Rand schwebt das Bild, um 15 Grad gedreht, und der Text fließt links daran " +
              "vorbei. " + filler
          )
        ),
        b.para("Ende der Datei.")
      )
    )

  /** A picture to see at a glance: a gradient, a frame, and a word. */
  private def png(): Array[Byte] =
    val (width, height) = (320, 160)
    val image           = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
    val g               = image.createGraphics()
    try
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
      g.setRenderingHint(
        RenderingHints.KEY_TEXT_ANTIALIASING,
        RenderingHints.VALUE_TEXT_ANTIALIAS_ON
      )
      g.setPaint(
        new GradientPaint(
          0f,
          0f,
          new java.awt.Color(0x1f3864),
          width.toFloat,
          height.toFloat,
          new java.awt.Color(0x8faadc)
        )
      )
      g.fillRect(0, 0, width, height)
      g.setColor(java.awt.Color.WHITE)
      g.setStroke(new BasicStroke(6))
      g.drawRect(8, 8, width - 16, height - 16)
      g.setFont(new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, 44))
      val text    = "Ember 3.0"
      val metrics = g.getFontMetrics
      g.drawString(
        text,
        (width - metrics.stringWidth(text)) / 2,
        (height - metrics.getHeight) / 2 + metrics.getAscent
      )
    finally g.dispose()
    val out = new ByteArrayOutputStream()
    ImageIO.write(image, "png", out)
    out.toByteArray

  /** A file with two sections, read by Ember, a paragraph added in Ember, and written again: Ember
    * reads the page setup a file has as its sections (DX3) and writes it back.
    */
  def pageSetup(media: DocxMediaStore): Document =
    def p(text: String, properties: String = ""): String =
      val pPr = if properties.isEmpty then "" else s"<w:pPr>$properties</w:pPr>"
      s"""<w:p>$pPr<w:r><w:t xml:space="preserve">$text</w:t></w:r></w:p>"""
    val column =
      "Diese Seite ist A4 quer und hat zwei Spalten. Der Text läuft von der linken in die " +
        "rechte Spalte. "
    val body = Vector(
      p("Seiteneinrichtung"),
      p(
        "Abschnitt 1: A4 hoch, Ränder oben, unten und rechts 2 cm, links 3 cm. Ember hat diese " +
          "Datei gelesen und wieder geschrieben; die Seiteneinrichtung kam aus der Datei, Ember " +
          "liest sie seit 3.1 als seine Abschnitte und schreibt sie zurück."
      ),
      p(
        "Nach diesem Absatz endet Abschnitt 1 mit einem Abschnittswechsel (nächste Seite).",
        """<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1134" w:right="1134" w:bottom="1134" w:left="1701" w:header="709" w:footer="709" w:gutter="0"/><w:cols w:space="708"/><w:docGrid w:linePitch="360"/></w:sectPr>"""
      ),
      p("Abschnitt 2: A4 quer, zwei Spalten, Ränder 2 cm."),
      (1 to 12).map(n => p(s"$n. $column" * 3)).mkString,
      """<w:sectPr><w:type w:val="nextPage"/><w:pgSz w:w="16838" w:h="11906" w:orient="landscape"/><w:pgMar w:top="1134" w:right="1134" w:bottom="1134" w:left="1134" w:header="709" w:footer="709" w:gutter="0"/><w:cols w:num="2" w:space="567"/><w:docGrid w:linePitch="360"/></w:sectPr>"""
    ).mkString
    val read = await(
      DocxImport.read(DocxRoundTripSpec.docx(body), schema, media, NodeIdGenerator.sequential("s"))
    ).fold(error => throw new IllegalStateException(error.kind), identity)
    // A paragraph Ember adds before the last one, in the second section.
    val document      = read.document
    val root          = document.node(document.rootId).collect { case root: RootNode => root }.get
    val (added, text) = (NodeId("added"), NodeId("added-text"))
    Document
      .build(
        schema,
        document.rootId,
        document.nodes.toVector.map {
          case node: RootNode if node.id == root.id =>
            node.copy(children = root.children.init ++ Vector(added, root.children.last))
          case other => other
        } ++ Vector(
          ParagraphNode(added, Vector(text), FormatSet.of(Alignment(Align.Center))),
          TextNode(
            text,
            "Diesen zentrierten, fetten Absatz hat Ember eingefügt.",
            MarkSet.of(StandardMarks.Strong)
          )
        ),
        document.headId
      )
      .fold(errors => throw new IllegalStateException(errors.mkString("; ")), identity)

  /** Headers and footers (DX3): a first page of its own, odd and even pages, "Seite X von Y" in the
    * footer, and a second section in landscape with footers of its own, numbered i and ii, that
    * takes the headers of the first section.
    */
  def headersAndFooters: Document =
    val b     = new Blocks
    val first = FirstSectionNode(
      FirstSectionNode.fixedId,
      FormatSet.of(TitlePage(true), OddEvenPages(true)),
      Vector(
        b.story(
          HeaderFooterRole.Header,
          HeaderFooterVariant.First,
          b.text("Kopfzeile der ersten Seite: nur auf Seite 1")
        ),
        b.story(
          HeaderFooterRole.Header,
          HeaderFooterVariant.Default,
          b.text("Kopfzeile der ungeraden Seiten (3, 5, ...)")
        ),
        b.story(
          HeaderFooterRole.Header,
          HeaderFooterVariant.Even,
          b.text("Kopfzeile der geraden Seiten (2, 4, ...)")
        ),
        b.story(
          HeaderFooterRole.Footer,
          HeaderFooterVariant.First,
          b.text("Fußzeile der ersten Seite, ohne Seitenzahl")
        ),
        b.story(
          HeaderFooterRole.Footer,
          HeaderFooterVariant.Default,
          b.text("Seite "),
          b.field(FieldKind.PageNumber),
          b.text(" von "),
          b.field(FieldKind.PageCount),
          b.text(" (ungerade)")
        ),
        b.story(
          HeaderFooterRole.Footer,
          HeaderFooterVariant.Even,
          b.text("Seite "),
          b.field(FieldKind.PageNumber),
          b.text(" von "),
          b.field(FieldKind.PageCount),
          b.text(" (gerade)")
        )
      )
    )
    val second = b.add(
      SectionNode(
        b.id(),
        FormatSet.of(
          SectionBreak(SectionStart.NextPage),
          PageSize.A4.turned,
          PageNumbering(NumberFormat.LowerRoman, Some(1)),
          TitlePage(false)
        ),
        Vector(
          b.story(
            HeaderFooterRole.Footer,
            HeaderFooterVariant.Default,
            b.text("Abschnitt 2, Seite "),
            b.field(FieldKind.PageNumber),
            b.text(" (eigene Fußzeile, ungerade)")
          ),
          b.story(
            HeaderFooterRole.Footer,
            HeaderFooterVariant.Even,
            b.text("Abschnitt 2, Seite "),
            b.field(FieldKind.PageNumber),
            b.text(" (eigene Fußzeile, gerade)")
          )
        )
      )
    )
    b.document(
      Vector(
        b.heading(HeadingLevel.H1, "Kopf- und Fußzeilen"),
        b.para(
          "Abschnitt 1 hat vier Seiten A4 hoch: eine eigene erste Seite und verschiedene gerade " +
            "und ungerade Seiten. Oben und unten auf jeder Seite steht, was dort zu sehen sein soll."
        ),
        b.lastOnPage(
          "Seite 1: oben „Kopfzeile der ersten Seite“, unten „Fußzeile der ersten Seite“."
        ),
        b.lastOnPage(
          "Seite 2: oben „Kopfzeile der geraden Seiten“, unten „Seite 2 von 6 (gerade)“."
        ),
        b.lastOnPage(
          "Seite 3: oben „Kopfzeile der ungeraden Seiten“, unten „Seite 3 von 6 (ungerade)“."
        ),
        b.para(
          "Seite 4: oben „Kopfzeile der geraden Seiten“, unten „Seite 4 von 6 (gerade)“. Danach " +
            "beginnt Abschnitt 2 auf einer neuen Seite."
        ),
        second,
        b.lastOnPage(
          "Abschnitt 2 ist A4 quer und hat keine eigene erste Seite. Seite 5 des Dokuments: " +
            "unten „Abschnitt 2, Seite i (eigene Fußzeile, ungerade)“, die Seitenzahl beginnt neu " +
            "und ist römisch. Oben steht die Kopfzeile der ungeraden Seiten aus Abschnitt 1, denn " +
            "Abschnitt 2 hat keine eigene Kopfzeile („Mit vorheriger verknüpfen“)."
        ),
        b.para(
          "Seite 6 des Dokuments: unten „Abschnitt 2, Seite ii (eigene Fußzeile, gerade)“, oben " +
            "die Kopfzeile der geraden Seiten aus Abschnitt 1."
        )
      ),
      first = Some(first)
    )

  /** Footnotes and endnotes (DX3): numbered 1, 2, 3 across pages, and endnotes i, ii at the end. */
  def notes: Document =
    val b = new Blocks
    b.document(
      Vector(
        b.heading(HeadingLevel.H1, "Fuß- und Endnoten"),
        b.paragraph(
          FormatSet.empty,
          b.text("Dieser Satz hat Fußnote 1."),
          b.note(NoteKind.Footnote, "Fußnote 1: sie steht unten auf Seite 1."),
          b.text(" Dieser hat Fußnote 2."),
          b.note(
            NoteKind.Footnote,
            "Fußnote 2: über ihr steht der kurze Trennstrich, den Word über Fußnoten zeichnet."
          )
        ),
        b.paragraph(
          FormatSet.empty,
          b.text("Dieser Satz hat Endnote i."),
          b.note(
            NoteKind.Endnote,
            "Endnote i: sie steht am Ende des Dokuments, nicht auf Seite 1."
          ),
          b.text(" Nach diesem Absatz folgt ein Seitenumbruch."),
          b.add(BreakNode(b.id(), BreakKind.Page))
        ),
        b.paragraph(
          FormatSet.empty,
          b.text("Seite 2: dieser Satz hat Fußnote 3, die Zählung geht weiter."),
          b.note(NoteKind.Footnote, "Fußnote 3: unten auf Seite 2."),
          b.text(" Und dieser Endnote ii."),
          b.note(NoteKind.Endnote, "Endnote ii: nach Endnote i, am Ende des Dokuments.")
        ),
        b.para(
          "Die Nummern im Text sind hochgestellt. In jeder Notiz steht die Nummer vor dem Text; " +
            "Ember schreibt kein Leerzeichen dahinter, Word fügt beim Einfügen eines an."
        )
      )
    )

  /** A table of contents with three headings on three pages, a caption numbered by a sequence
    * field, cross-references to a heading's text and page and to the caption's number, and the date
    * (DX3).
    */
  def contents: Document =
    val b       = new Blocks
    val result  = b.heading(HeadingLevel.H1, "Ergebnis")
    val caption = b.paragraph(
      FormatSet.empty,
      b.text("Tabelle "),
      b.field(FieldKind.Sequence("Tabelle")),
      b.text(": Ein Beispiel")
    )
    b.document(
      Vector(
        b.para("Inhalt"),
        b.add(TocNode(b.id(), TocSpec(3))),
        b.para(
          "Ember schreibt das Verzeichnis und den Seitenverweis ohne Seitenzahlen und markiert " +
            "sie zum Aktualisieren. Wenn Word sie nicht selbst aktualisiert: Strg+A, dann F9. " +
            "Danach zeigt das Verzeichnis „Einleitung 2“, eingerückt „Hintergrund 2“ und " +
            "„Ergebnis 3“, jeder Eintrag ein Link zu seiner Überschrift."
        ),
        b.lastOnPage("Ende von Seite 1."),
        b.heading(HeadingLevel.H1, "Einleitung"),
        b.paragraph(
          FormatSet.empty,
          b.text("Siehe das Kapitel „"),
          b.field(FieldKind.CrossReference(result, ReferenceShow.Text)),
          b.text("“ auf Seite "),
          b.field(FieldKind.CrossReference(result, ReferenceShow.Page)),
          b.text(" (soll „Ergebnis“ und „3“ zeigen) und auf "),
          b.field(FieldKind.CrossReference(caption, ReferenceShow.Number)),
          b.text(" (soll „Tabelle 1“ zeigen).")
        ),
        b.heading(HeadingLevel.H2, "Hintergrund"),
        b.paragraph(
          FormatSet.empty,
          b.text("Heute ist der "),
          b.field(FieldKind.DateTime("dd.MM.yyyy")),
          b.text(" (das Datum des Öffnens). Nach diesem Absatz folgt ein Seitenumbruch."),
          b.add(BreakNode(b.id(), BreakKind.Page))
        ),
        result,
        caption,
        b.para("Über diesem Absatz steht „Tabelle 1: Ein Beispiel“.")
      )
    )

  /** Comments and tracked changes (DX4, docs/RELEASE-3.2.0.md): a thread with a reply, a resolved
    * one, an insertion, a deletion, a change of formatting, a paragraph inserted, a paragraph whose
    * format changed, a move and a row inserted, with tracking on.
    */
  /** WL9 (docs/RELEASE-3.3.0.md): line numbers and automatic hyphenation for the document, a
    * picture and a text box that float at the right margin with the text around them, and a table
    * whose one long row breaks across the page.
    */
  def objects(media: DocxMediaStore): Document =
    val b      = new Blocks
    val stored = await(media.store(png(), "image/png", "ember-testbild.png"))
      .fold(error => throw new IllegalStateException(error.kind), identity)
    val right = Floating(
      FloatAxis(FloatFrom.Margin, align = Some(FloatAlign.End)),
      FloatAxis(FloatFrom.Paragraph),
      FloatWrap.Square,
      FloatDistances(start = Length.millimetres(3), end = Length.millimetres(3))
    )
    val picture = b.add(
      ImageNode(
        b.id(),
        stored,
        alt = "Testbild: blauer Farbverlauf mit der Aufschrift Ember 3.0",
        width = Some(PositivePixels(160)),
        height = Some(PositivePixels(80)),
        format = FormatSet.of(right)
      )
    )
    val box = b.add(
      TextBoxNode(
        b.id(),
        Length.millimetres(55),
        Length.millimetres(25),
        Vector(
          b.para("Ein Textfeld.", Alignment(Align.Center)),
          b.para("Es steht rechts am Rand, weiß mit schwarzem Rahmen.")
        ),
        FormatSet.of(right)
      )
    )
    val filler =
      "Dieser Absatz fließt um das Objekt am rechten Rand: Seine Zeilen enden links davon, und " +
        "unter dem Objekt gehen sie wieder über die ganze Breite. Lange Wörter wie " +
        "Donaudampfschifffahrtsgesellschaftskapitän, Rechtsschutzversicherungsgesellschaften oder " +
        "Kraftfahrzeughaftpflichtversicherung werden am Zeilenende getrennt, denn die automatische " +
        "Silbentrennung ist eingeschaltet. "
    val cell = b.add(
      TableCellNode(
        b.id(),
        (1 to 60).toVector.map(n => b.para(s"Zeile $n der langen Zelle")),
        format = FormatSet.empty
      )
    )
    val short = b.add(TableCellNode(b.id(), Vector(b.para("kurze Zelle"))))
    val table = b.add(
      TableNode(
        b.id(),
        Vector(b.add(TableRowNode(b.id(), Vector(cell, short)))),
        header = false,
        Vector(ColumnAlignment.Left, ColumnAlignment.Left),
        FormatSet.of(
          TableStyle(DefaultTemplate.TableGrid),
          ColumnWidths(Vector(Length.millimetres(80), Length.millimetres(60)))
        )
      )
    )
    val first = FirstSectionNode(
      FirstSectionNode.fixedId,
      FormatSet.of(LineNumbering(), Hyphenation(auto = true))
    )
    b.document(
      Vector(
        b.heading(HeadingLevel.H1, "Objekte, Zeilennummern und Silbentrennung"),
        b.para(
          "Jede Zeile des Textes hat links eine Nummer, die auf jeder Seite wieder bei 1 beginnt; " +
            "Überschriften zählen mit, die Zeilen der Tabelle und des Textfelds nicht, wie in Word."
        ),
        b.paragraph(FormatSet.empty, picture, b.text(filler * 3)),
        b.paragraph(
          FormatSet.empty,
          box,
          b.text(
            "Hier steht ein Textfeld am rechten Rand, 5,5 × 2,5 cm groß, mit zwei Absätzen. " +
              filler * 2
          )
        ),
        b.para(
          "Die Tabelle darunter hat eine einzige Zeile mit einer Zelle von sechzig Zeilen: die " +
            "Zeile bricht über die Seite, der Rest steht oben auf der nächsten."
        ),
        table,
        b.para("Ende der Datei.")
      ),
      first = Some(first)
    )

  def review: Document =
    val b   = new Blocks
    val ada = ember.editor.review.Author("Ada Muster", "Ada Muster", "AM")
    val bob = ember.editor.review.Author("Bob Beispiel", "Bob Beispiel", "BB")
    val at  = ember.editor.review.Timestamp.parse("2026-12-17T09:00:00Z")
    def change(id: String, author: ember.editor.review.Author) =
      ember.editor.review.Change(id, author, at)
    val open                                                               = b.id()
    val resolved                                                           = b.id()
    def comment(author: ember.editor.review.Author, value: String): NodeId =
      b.add(ember.editor.review.CommentNode(b.id(), author, at, Vector(b.para(value))))
    val first = b.add(
      ember.editor.review.CommentThreadNode(
        open,
        Vector(
          comment(ada, "Bitte prüfen: stimmt das Wort?"),
          comment(bob, "Ja, das ist eine Antwort auf Adas Kommentar.")
        )
      )
    )
    val second = b.add(
      ember.editor.review.CommentThreadNode(
        resolved,
        Vector(comment(bob, "Dieser Kommentar ist als erledigt markiert.")),
        resolved = true
      )
    )
    val comments = b.add(
      ember.editor.review
        .CommentsNode(ember.editor.review.CommentsNode.fixedId, Vector(first, second))
    )
    val tracking =
      b.add(ember.editor.review.TrackChangesNode(ember.editor.review.TrackChangesNode.fixedId))
    val refs = (thread: NodeId) => ember.editor.review.CommentRefs(Set(thread))
    val row  = (values: Vector[String], format: FormatSet) =>
      b.add(
        TableRowNode(
          b.id(),
          values.map(value => b.add(TableCellNode(b.id(), Vector(b.para(value))))),
          format
        )
      )
    b.document(
      Vector(
        b.heading(HeadingLevel.H1, "Kommentare und Änderungen"),
        b.para(
          "Änderungen nachverfolgen ist eingeschaltet. Am Rand stehen zwei Kommentare und die " +
            "Änderungen von Ada Muster und Bob Beispiel."
        ),
        b.paragraph(
          FormatSet.empty,
          b.text("Dieses "),
          b.text("Wort", refs(open)),
          b.text(" trägt einen Kommentar von Ada mit Bobs Antwort darunter; dieses "),
          b.text("auch", refs(resolved)),
          b.text(" einen erledigten von Bob.")
        ),
        b.paragraph(
          FormatSet.empty,
          b.text("Eingefügt von Ada: "),
          b.text(
            "dieser Text ist als eingefügt markiert.",
            ember.editor.review.Inserted(change("c1", ada))
          )
        ),
        b.paragraph(
          FormatSet.empty,
          b.text("Gelöscht von Bob: "),
          b.text(
            "dieser Text ist als gelöscht markiert.",
            ember.editor.review.Deleted(change("c2", bob))
          )
        ),
        b.paragraph(
          FormatSet.empty,
          b.text("Formatiert von Ada: "),
          b.text(
            "fett, vorher kursiv",
            StandardMarks.Strong,
            ember.editor.review.Reformatted(change("c3", ada), MarkSet.of(StandardMarks.Emphasis))
          )
        ),
        b.paragraph(
          FormatSet.of(ember.editor.review.ParagraphInserted(change("c4", bob))),
          b.text("Dieser Absatz ist als Ganzes von Bob eingefügt.")
        ),
        b.paragraph(
          FormatSet.of(
            Alignment(Align.Center),
            ember.editor.review.FormatChanged(
              change("c5", ada),
              FormatSet.empty,
              Some(ember.editor.review.TextBlockKind.Paragraph)
            )
          ),
          b.text("Dieser Absatz ist zentriert; vorher war er linksbündig.")
        ),
        b.paragraph(
          FormatSet.empty,
          b.text("Verschoben von hier: "),
          b.text(
            "der verschobene Satz.",
            ember.editor.review.Deleted(change("c6", ada), Some("verschoben1"))
          )
        ),
        b.paragraph(
          FormatSet.empty,
          b.text("Verschoben nach hier: "),
          b.text(
            "der verschobene Satz.",
            ember.editor.review.Inserted(change("c7", ada), Some("verschoben1"))
          )
        ),
        b.add(
          TableNode(
            b.id(),
            Vector(
              row(Vector("Zeile 1", "steht schon"), FormatSet.empty),
              row(
                Vector("Zeile 2", "von Bob eingefügt"),
                FormatSet.of(ember.editor.review.RowInserted(change("c8", bob)))
              )
            ),
            header = false,
            Vector(ColumnAlignment.Default, ColumnAlignment.Default)
          )
        )
      ),
      parts = Vector(tracking, comments)
    )
