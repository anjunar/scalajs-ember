package ember.editor.templates

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.list.{ListItemNode, ListKind, ListNode, ListNumbering}
import ember.editor.richtext.{HeadingLevel, HeadingNode, ParagraphNode, StandardMarks}
import ember.editor.table.{ColumnAlignment, TableCellNode, TableNode, TableRowNode}

/** Ember's own templates (docs/WORD-LEVEL-PLAN.md, 5.13; D-WL260): a blank document, a letter, a
  * report and meeting minutes, each with styles of its own on the default template's, and their
  * text in English or German. They use the nodes every document of the Word profile has, and
  * nothing of pages, so that the profile without pages takes them too. Their placeholders stand in
  * square brackets, as the user is to replace them.
  */
object BuiltInTemplates:

  /** The ids of the templates, in the gallery's order. */
  val Blank: String   = "blank"
  val Letter: String  = "letter"
  val Report: String  = "report"
  val Minutes: String = "minutes"

  private def pt(value: Int): Length     = Length.points(value)
  private def id(value: String): StyleId = StyleId(value)
  private def rgb(value: Int): Color     = Color.rgb(value)

  /** The four templates in `language`: German for `de`, else English. */
  def all(language: String): Vector[DocumentTemplate] =
    val german                                = language == "de"
    def say(english: String, deutsch: String) = if german then deutsch else english
    val lang                                  =
      Language(LanguageTag.parse(if german then "de-DE" else "en-US").get): TextMark
    Vector(
      DocumentTemplate(
        Blank,
        say("Blank document", "Leeres Dokument"),
        say("An empty page with the default styles", "Eine leere Seite mit den Standardformaten"),
        (schema, _) => blank(schema, lang)
      ),
      DocumentTemplate(
        Letter,
        say("Letter", "Brief"),
        say(
          "A letter with sender, address, date and subject, in a serif face",
          "Ein Brief mit Absender, Anschrift, Datum und Betreff, in einer Serifenschrift"
        ),
        (schema, _) => letter(schema, lang, say)
      ),
      DocumentTemplate(
        Report,
        say("Report", "Bericht"),
        say(
          "A report with title, headings, lists and a table, in teal",
          "Ein Bericht mit Titel, Überschriften, Listen und einer Tabelle, in Petrol"
        ),
        (schema, _) => report(schema, lang, say)
      ),
      DocumentTemplate(
        Minutes,
        say("Meeting minutes", "Protokoll"),
        say(
          "Minutes with agenda, decisions and action items, in dark bars",
          "Ein Protokoll mit Tagesordnung, Beschlüssen und Aufgaben, mit dunklen Balken"
        ),
        (schema, _) => minutes(schema, lang, say)
      )
    )

  // -------------------------------------------------------------------------------------------
  // Building
  // -------------------------------------------------------------------------------------------

  /** The nodes of one template, each with an id of its own under the template's prefix. */
  private final class Builder(prefix: String):
    private var serial = 0
    private val built  = Vector.newBuilder[EditorNode]

    def next(): NodeId =
      serial += 1
      NodeId(s"$prefix-$serial")

    def add(node: EditorNode): NodeId =
      built += node
      node.id

    def run(text: String, marks: TextMark*): NodeId =
      add(TextNode(next(), text, MarkSet.of(marks*)))

    def para(
        text: String,
        style: Option[StyleId] = None,
        marks: Vector[TextMark] = Vector.empty
    ): NodeId =
      val runs = if text.isEmpty then Vector.empty else Vector(run(text, marks*))
      add(ParagraphNode(next(), runs, FormatSet.from(style.map(ParagraphStyle(_)))))

    def styled(text: String, style: StyleId): NodeId = para(text, Some(style))

    def heading(text: String, level: HeadingLevel): NodeId =
      add(HeadingNode(next(), Vector(run(text)), level))

    def list(kind: ListKind, definition: NumberingId, items: String*): NodeId =
      add(
        ListNode(
          next(),
          items.toVector.map(item => add(ListItemNode(next(), Vector(para(item))))),
          kind,
          format = FormatSet.of(ListNumbering(definition))
        )
      )

    /** A table of `rows` of texts, the first a header row where `header` says so. */
    def table(
        rows: Vector[Vector[String]],
        widths: Vector[Length],
        style: StyleId,
        header: Boolean
    ): NodeId =
      val made = rows.zipWithIndex.map { (cells, index) =>
        val head = header && index == 0
        add(
          TableRowNode(
            next(),
            cells.map { text =>
              // A header row's text is bold, whether the table style says so or not.
              val marks = if head then Vector(StandardMarks.Strong) else Vector.empty
              add(TableCellNode(next(), Vector(para(text, marks = marks)), header = head))
            },
            if head then FormatSet.of(RepeatHeaderRow(true)) else FormatSet.empty
          )
        )
      }
      add(
        TableNode(
          next(),
          made,
          header = header,
          Vector.fill(widths.size)(ColumnAlignment.Default),
          FormatSet.of(
            TableStyle(style),
            TableStyleOptions(if header then TableLook.word else TableLook(firstColumn = true)),
            ColumnWidths(widths)
          )
        )
      )

    /** The document: the blocks under a root, the default template's head with `styles` in place of
      * its own of the same id or after them, and `defaults` as the document defaults.
      */
    def document(
        schema: Schema,
        blocks: Vector[NodeId],
        defaults: StyleFormat,
        styles: Vector[StyleNode]
    ): Either[EditorError, Document] =
      val own    = styles.map(style => style.styleId -> style).toMap
      val merged = DefaultTemplate.styles.map(style => own.getOrElse(style.styleId, style)) ++
        styles.filterNot(style => DefaultTemplate.styles.exists(_.styleId == style.styleId))
      val sheet = StyleSheetNode.of(defaults, merged)
      val root  = RootNode(NodeId(s"$prefix-root"), blocks)
      val head  = DefaultTemplate.headOf(NodeId(s"$prefix-head"))
      val nodes = built.result() ++ Vector(root, head, sheet) ++ merged ++
        (DefaultTemplate.numberingNode +: DefaultTemplate.definitions)
      Document
        .build(schema, root.id, nodes, Some(head.id))
        .left
        .map(violations => TemplateError.Invalid(violations.map(_.render)))

  private def defaults(lang: TextMark, font: FontName, size: Int, after: Int): StyleFormat =
    StyleFormat(
      FormatSet.of(SpaceAfter(pt(after)), LineSpacing(LineRule.Multiple(259))),
      MarkSet.of(FontFamily(font), FontSize.points(size), lang)
    )

  /** The default template's style of this id, its formats laid over with these. */
  private def restyle(
      style: StyleId,
      block: Vector[FormatProperty] = Vector.empty,
      marks: Vector[TextMark] = Vector.empty
  ): StyleNode =
    val base = DefaultTemplate.styles.find(_.styleId == style).get
    base.copy(format =
      base.format.copy(
        block = block.foldLeft(base.format.block)(_ + _),
        marks = marks.foldLeft(base.format.marks)(_ + _)
      )
    )

  /** A paragraph style of the template's own, based on Normal, in the gallery. */
  private def own(
      style: StyleId,
      name: String,
      priority: Int,
      block: Vector[FormatProperty] = Vector.empty,
      marks: Vector[TextMark] = Vector.empty
  ): StyleNode =
    StyleNode.of(
      style,
      StyleKind.Paragraph,
      name = name,
      basedOn = Some(DefaultTemplate.Normal),
      next = Some(DefaultTemplate.Normal),
      format = StyleFormat(FormatSet.from(block), MarkSet.from(marks)),
      gallery = true,
      priority = Some(priority)
    )

  private def line(width: Int, color: Int, space: Int = 1): Border =
    Border(BorderStyle.Single, Length.emu(Length.PerPoint * width / 4), rgb(color), pt(space))

  // -------------------------------------------------------------------------------------------
  // The templates
  // -------------------------------------------------------------------------------------------

  private def blank(schema: Schema, lang: TextMark): Either[EditorError, Document] =
    val b = new Builder(Blank)
    b.document(
      schema,
      Vector(b.para("")),
      defaults(lang, FontName("Calibri"), 11, 8),
      Vector.empty
    )

  private val Sender: StyleId     = id("Sender")
  private val Address: StyleId    = id("Address")
  private val LetterDate: StyleId = id("LetterDate")
  private val Subject: StyleId    = id("Subject")
  private val Closing: StyleId    = id("Closing")

  private def letter(
      schema: Schema,
      lang: TextMark,
      say: (String, String) => String
  ): Either[EditorError, Document] =
    val serif  = FontName("Cambria")
    val ink    = 0x7b2c2c
    val b      = new Builder(Letter)
    val blocks = Vector(
      b.styled(say("[Your name] · [Street] · [City]", "[Ihr Name] · [Straße] · [PLZ Ort]"), Sender),
      b.styled(say("[Recipient]", "[Empfänger]"), Address),
      b.styled(say("[Street]", "[Straße]"), Address),
      b.styled(say("[City, ZIP]", "[PLZ Ort]"), Address),
      b.styled(say("[City], [Date]", "[Ort], [Datum]"), LetterDate),
      b.styled(say("[Subject]", "[Betreff]"), Subject),
      b.para(say("Dear [Name],", "Sehr geehrte Damen und Herren,")),
      b.para(
        say(
          "[Type your letter here. Replace the text in brackets with your own.]",
          "[Hier steht Ihr Text. Ersetzen Sie die Angaben in eckigen Klammern durch Ihre eigenen.]"
        )
      ),
      b.styled(say("Kind regards", "Mit freundlichen Grüßen"), Closing),
      b.para(say("[Your name]", "[Ihr Name]"))
    )
    b.document(
      schema,
      blocks,
      StyleFormat(
        FormatSet.of(LineSpacing.single),
        MarkSet.of(FontFamily(serif), FontSize.points(11), lang)
      ),
      Vector(
        restyle(DefaultTemplate.Normal, block = Vector(SpaceAfter(pt(10)))),
        restyle(
          id("Title"),
          marks = Vector(FontFamily(serif), FontSize.points(26), TextColor(rgb(ink)))
        ),
        restyle(DefaultTemplate.heading(1), marks = Vector(FontFamily(serif), TextColor(rgb(ink)))),
        restyle(DefaultTemplate.heading(2), marks = Vector(FontFamily(serif), TextColor(rgb(ink)))),
        restyle(DefaultTemplate.heading(3), marks = Vector(FontFamily(serif), TextColor(rgb(ink)))),
        own(
          Sender,
          say("Sender", "Absender"),
          20,
          block = Vector(SpaceAfter(pt(6)), BorderBottom(line(2, 0x808080))),
          marks = Vector(FontSize.points(8), TextColor(rgb(0x595959)))
        ),
        own(Address, say("Address", "Anschrift"), 21, block = Vector(SpaceAfter(Length.zero))),
        own(
          LetterDate,
          say("Letter date", "Briefdatum"),
          22,
          block = Vector(Alignment(Align.End), SpaceBefore(pt(24)), SpaceAfter(pt(24)))
        ),
        own(
          Subject,
          say("Subject", "Betreff"),
          23,
          block = Vector(SpaceAfter(pt(18))),
          marks = Vector(StandardMarks.Strong)
        ),
        own(
          Closing,
          say("Closing", "Grußformel"),
          24,
          block = Vector(SpaceBefore(pt(12)), SpaceAfter(pt(36)))
        )
      )
    )

  private def report(
      schema: Schema,
      lang: TextMark,
      say: (String, String) => String
  ): Either[EditorError, Document] =
    val teal   = 0x17666b
    val light  = FontName("Calibri Light")
    val b      = new Builder(Report)
    val blocks = Vector(
      b.styled(say("[Report title]", "[Titel des Berichts]"), id("Title")),
      b.styled(say("[Subtitle] · [Date]", "[Untertitel] · [Datum]"), id("Subtitle")),
      b.heading(say("Summary", "Zusammenfassung"), HeadingLevel.H1),
      b.para(
        say(
          "[Sum up the report in a few sentences: what was looked at, and what came of it.]",
          "[Fassen Sie den Bericht in wenigen Sätzen zusammen: was untersucht wurde und was dabei herauskam.]"
        )
      ),
      b.heading(say("Background", "Ausgangslage"), HeadingLevel.H1),
      b.para(say("[Describe where things stood.]", "[Beschreiben Sie, wie es stand.]")),
      b.list(
        ListKind.Unordered,
        DefaultTemplate.Bullets,
        say("[First point]", "[Erster Punkt]"),
        say("[Second point]", "[Zweiter Punkt]"),
        say("[Third point]", "[Dritter Punkt]")
      ),
      b.heading(say("Figures", "Zahlen"), HeadingLevel.H2),
      b.table(
        Vector(
          Vector(say("Measure", "Kennzahl"), say("Value", "Wert"), say("Change", "Veränderung")),
          Vector("[…]", "[…]", "[…]"),
          Vector("[…]", "[…]", "[…]")
        ),
        Vector(Length.millimetres(70), Length.millimetres(45), Length.millimetres(45)),
        DefaultTemplate.GridTable4,
        header = true
      ),
      b.heading(say("Next steps", "Nächste Schritte"), HeadingLevel.H1),
      b.list(
        ListKind.Ordered,
        DefaultTemplate.Numbers,
        say("[What comes first]", "[Was zuerst kommt]"),
        say("[What follows]", "[Was folgt]")
      )
    )
    b.document(
      schema,
      blocks,
      defaults(lang, FontName("Calibri"), 11, 8),
      Vector(
        restyle(
          id("Title"),
          block = Vector(SpaceAfter(pt(6)), BorderBottom(line(6, teal, 4))),
          marks = Vector(FontFamily(light), TextColor(rgb(teal)))
        ),
        restyle(id("Subtitle"), block = Vector(SpaceAfter(pt(18)))),
        restyle(
          DefaultTemplate.heading(1),
          block = Vector(SpaceBefore(pt(18)), SpaceAfter(pt(6))),
          marks = Vector(FontFamily(light), TextColor(rgb(teal)))
        ),
        restyle(
          DefaultTemplate.heading(2),
          marks = Vector(FontFamily(light), TextColor(rgb(teal)))
        ),
        restyle(DefaultTemplate.heading(3), marks = Vector(TextColor(rgb(0x0f4549))))
      )
    )

  private def minutes(
      schema: Schema,
      lang: TextMark,
      say: (String, String) => String
  ): Either[EditorError, Document] =
    val dark   = 0x262626
    val sans   = FontName("Arial")
    val b      = new Builder(Minutes)
    val blocks = Vector(
      b.styled(say("Meeting minutes", "Protokoll"), id("Title")),
      b.table(
        Vector(
          Vector(say("Date", "Datum"), say("[Date]", "[Datum]")),
          Vector(say("Place", "Ort"), say("[Place]", "[Ort]")),
          Vector(say("Present", "Teilnehmende"), say("[Names]", "[Namen]")),
          Vector(say("Minutes by", "Protokollführung"), say("[Name]", "[Name]"))
        ),
        Vector(Length.millimetres(40), Length.millimetres(120)),
        DefaultTemplate.PlainTable1,
        header = false
      ),
      b.heading(say("Agenda", "Tagesordnung"), HeadingLevel.H1),
      b.list(
        ListKind.Ordered,
        DefaultTemplate.Numbers,
        say("[First item]", "[Erster Punkt]"),
        say("[Second item]", "[Zweiter Punkt]"),
        say("[Any other business]", "[Verschiedenes]")
      ),
      b.heading(say("Decisions", "Beschlüsse"), HeadingLevel.H1),
      b.list(
        ListKind.Unordered,
        DefaultTemplate.Bullets,
        say("[What was decided]", "[Was beschlossen wurde]")
      ),
      b.heading(say("Action items", "Aufgaben"), HeadingLevel.H1),
      b.table(
        Vector(
          Vector(say("Task", "Aufgabe"), say("Owner", "Wer"), say("Due", "Bis wann")),
          Vector("[…]", "[…]", "[…]")
        ),
        Vector(Length.millimetres(90), Length.millimetres(40), Length.millimetres(30)),
        DefaultTemplate.TableGrid,
        header = true
      )
    )
    b.document(
      schema,
      blocks,
      defaults(lang, sans, 10, 6),
      Vector(
        restyle(
          id("Title"),
          block = Vector(SpaceAfter(pt(12)), BorderBottom(line(12, dark, 4))),
          marks = Vector(
            FontFamily(sans),
            FontSize.points(22),
            StandardMarks.Strong,
            TextColor(rgb(dark))
          )
        ),
        restyle(
          DefaultTemplate.heading(1),
          block = Vector(
            SpaceBefore(pt(14)),
            SpaceAfter(pt(6)),
            Shading(rgb(0x404040)),
            // The bar's own colour around it, so that the text stands inside it.
            BorderTop(line(2, 0x404040, 2)),
            BorderBottom(line(2, 0x404040, 2)),
            BorderStart(line(2, 0x404040, 4)),
            BorderEnd(line(2, 0x404040, 4))
          ),
          marks = Vector(
            FontFamily(sans),
            FontSize.points(12),
            StandardMarks.Strong,
            TextColor(rgb(0xffffff))
          )
        ),
        restyle(
          DefaultTemplate.heading(2),
          marks = Vector(FontFamily(sans), StandardMarks.Strong, TextColor(rgb(0x404040)))
        ),
        restyle(DefaultTemplate.heading(3), marks = Vector(FontFamily(sans), TextColor(rgb(dark))))
      )
    )
