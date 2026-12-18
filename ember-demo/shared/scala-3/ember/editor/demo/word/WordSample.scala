package ember.editor.demo.word

import ember.editor.autocorrect.{AutoCorrect, AutoCorrectEntry, AutoCorrectSettings}
import ember.editor.core.*
import ember.editor.decoration.SpellChecker
import ember.editor.document.{DocumentProfile, PictureCrop, PictureRotation, ProfileAddition}
import ember.editor.field.{FieldKind, FieldNode, ReferenceShow, TocNode, TocSpec}
import ember.editor.format.*
import ember.editor.image.{ImageNode, MediaReference, MediaUrl, MediaUrlPolicy, PositivePixels}
import ember.editor.json.DocumentJson
import ember.editor.layout.Pages
import ember.editor.note.{NoteKind, NoteNode}
import ember.editor.review.{Author, AuthorProvider, Change, CommentNode, CommentRefs, CommentThreadNode, CommentsNode, Deleted, Inserted, Review, ReviewSettings, Timestamp, TrackChangesNode}
import ember.editor.list.{ListItemNode, ListKind, ListNode, ListNumbering}
import ember.editor.richtext.{HeadingLevel, HeadingNode, ParagraphNode, StandardMarks}
import ember.editor.section.{FirstSectionNode, FloatAlign, FloatAxis, FloatDistances, FloatFrom, FloatWrap, Floating, HeaderFooterNode, HeaderFooterRole, Hyphenation, LineNumbering, SectionBreak, SectionNode, SectionStart, TextBoxNode}
import ember.editor.table.{ColumnSpan, Covered, TableCellNode, TableNode, TableRowNode}

/** The document of the Word editor's page in both demos (D-WL123): a short German tour of what WL2
  * to WL9 built, styles and character formatting, numbering, a table with a style and merged cells,
  * find and replace, spelling and pages; a header and a footer with page numbers, a table of
  * contents, a footnote and fields (WL6); a comment and tracked changes (WL8); a floating picture,
  * a text box, line numbers and hyphenation (WL9). The browser demo (`ember-demo`) and the JavaFX
  * demo (`ember-fx-demo`) compile this one file, so both show the same document.
  */
object WordSample:

  /** Comments and tracked changes (WL8), by the demo's one author. */
  val review: ProfileAddition =
    Review.addition(ReviewSettings(authors = AuthorProvider.fixed(Author("demo", "Demo", "DE"))))

  /** Autocorrect (WL10), with Word's symbols and a few German typing errors of the demo's own; the
    * options dialog of both demos changes it for every editor.
    */
  val autoCorrect: AutoCorrect = new AutoCorrect(
    AutoCorrectSettings(
      entries = AutoCorrectSettings.symbols ++ Vector(
        AutoCorrectEntry("udn", "und"),
        AutoCorrectEntry("nciht", "nicht"),
        AutoCorrectEntry("dsa", "das"),
        AutoCorrectEntry("mfg", "Mit freundlichen Grüßen")
      ),
      language = "de-DE"
    ),
    // The review cannot record a list or a link autocorrect makes: none while changes are tracked.
    document => !TrackChangesNode.isOn(document)
  )

  /** The demos' Word profile, with the review and autocorrect; the editors add the pages. `media`
    * is the sources of pictures it accepts: the JavaFX demo shows its picture from a file.
    */
  def editorProfileWith(media: MediaUrlPolicy): DocumentProfile =
    new DocumentProfile(media = media, additions = Vector(review, autoCorrect.addition))

  /** The browser demo's profile: pictures from its own site. */
  def editorProfile: DocumentProfile = editorProfileWith(MediaUrlPolicy.default)

  /** The profile of the demos' Word editor: the Word profile with pages and the review. */
  def profile: DocumentProfile = Pages.profile(editorProfile)

  /** The floating picture of the browser demo: the landscape its site serves. */
  val picture: String = "./landscape.svg"

  /** The sample as Ember JSON for [[profile]], with its floating picture from `picture`. */
  def json: Either[String, String] = json(picture, MediaUrlPolicy.default)

  /** The sample as Ember JSON, its floating picture from `picture`, which `media` accepts. */
  def json(picture: String, media: MediaUrlPolicy): Either[String, String] =
    val chosen    = Pages.profile(editorProfileWith(media))
    val generator = NodeIdGenerator.sequential("w")
    for
      resolved <- ExtensionResolver
        .resolve(chosen.extensions(generator))
        .left
        .map(_.map(_.render).mkString("; "))
      source   <- media.parse(picture).left.map(_.render)
      document <- this
        .document(resolved.schema, generator, source)
        .left
        .map(_.map(_.render).mkString("; "))
      text <- DocumentJson
        .encodeToString(document, chosen.json)
        .left
        .map(_.map(_.message).mkString("; "))
    yield text

  /** The misspelt words of the sample, with their corrections. */
  val typos: Map[String, Vector[String]] = Map(
    "rechtschriebung" -> Vector("Rechtschreibung"),
    "dokumnet"        -> Vector("Dokument", "Dokumente")
  )

  /** The JavaFX demo's spell check without a dictionary: it knows the typos above, every other word
    * passes. An application hands `ember-fx-spelling`'s Hunspell checker instead.
    */
  val spelling: SpellChecker = new SpellChecker:
    def check(word: String, language: Option[String]): Option[Boolean] =
      Some(!typos.contains(word.toLowerCase))
    def suggest(word: String, language: Option[String], limit: Int): Vector[String] =
      typos.getOrElse(word.toLowerCase, Vector.empty).take(limit)

  private def pt(value: Int): Length = Length.points(value)

  private val german = Language(LanguageTag("de-DE"))

  // A tab stop at the end of the line with a leader of dots.
  private val leaders = FormatSet.of(TabStops.of(TabStop(pt(425), TabAlign.End, TabLeader.Dots)))

  /** The sample under `schema`, its ids from `generator`, its floating picture from `picture`. */
  def document(
      schema: Schema,
      generator: NodeIdGenerator,
      picture: MediaUrl = MediaUrlPolicy.default.unsafe(WordSample.picture)
  ): Either[Vector[Violation], Document] =
    val nodes          = Vector.newBuilder[EditorNode]
    def next(): NodeId = generator.next(_ => false)
    val root           = next()
    val head           = next()

    def run(text: String, marks: TextMark*): NodeId =
      val id = next()
      nodes += TextNode(id, text, MarkSet.of(marks*))
      id

    def paragraph(format: FormatSet, runs: NodeId*): NodeId =
      val id = next()
      nodes += ParagraphNode(id, runs.toVector, format)
      id

    def add(node: EditorNode): NodeId =
      nodes += node
      node.id

    def text(value: String, format: FormatSet = FormatSet.empty): NodeId =
      paragraph(format, run(value))

    def field(kind: FieldKind): NodeId = add(FieldNode(next(), kind))

    // A story of one paragraph: a header's, a footer's, a note's, a comment's.
    def header(role: HeaderFooterRole, inlines: NodeId*): NodeId =
      add(HeaderFooterNode(next(), role, children = Vector(paragraph(FormatSet.empty, inlines*))))

    def note(value: String): NodeId =
      add(NoteNode(next(), NoteKind.Footnote, Vector(text(value))))

    // The review's demo author, and a moment for its changes and its comment.
    val author   = Author("demo", "Demo", "DE")
    val at       = Timestamp.parse("2026-12-17T09:00:00Z")
    val thread   = next()
    val comments = add(
      CommentsNode(
        CommentsNode.fixedId,
        Vector(
          add(
            CommentThreadNode(
              thread,
              Vector(
                add(
                  CommentNode(
                    next(),
                    author,
                    at,
                    Vector(
                      text(
                        "Ein Kommentar: der Überarbeitungsbereich zeigt ihn mit seinen Antworten."
                      )
                    )
                  )
                )
              )
            )
          )
        )
      )
    )

    // Header and footer of every page, and automatic hyphenation for the whole document (WL6, WL9).
    val first = FirstSectionNode(
      FirstSectionNode.fixedId,
      FormatSet.of(Hyphenation(auto = true)),
      Vector(
        header(HeaderFooterRole.Header, run("Ember Word-Editor · Beispieldokument")),
        header(
          HeaderFooterRole.Footer,
          run("Seite "),
          field(FieldKind.PageNumber),
          run(" von "),
          field(FieldKind.PageCount)
        )
      )
    )
    nodes += first

    // A picture and a text box at the right margin, the text around them (WL9).
    val right = Floating(
      FloatAxis(FloatFrom.Margin, align = Some(FloatAlign.End)),
      FloatAxis(FloatFrom.Paragraph),
      FloatWrap.Square,
      FloatDistances(start = Length.millimetres(3), end = Length.millimetres(3))
    )
    def floatingPicture(): NodeId =
      add(
        ImageNode(
          next(),
          MediaReference(picture),
          alt = "Abstrakte Landschaft in warmen Abendfarben",
          width = Some(PositivePixels(240)),
          height = Some(PositivePixels(103)),
          format = FormatSet.of(right)
        )
      )
    // A picture in the line, turned a little and cropped to its middle: its handles' work (WL11).
    def turnedPicture(): NodeId =
      add(
        ImageNode(
          next(),
          MediaReference(picture),
          alt = "Ausschnitt der Landschaft, leicht gedreht",
          width = Some(PositivePixels(150)),
          height = Some(PositivePixels(90)),
          format = FormatSet.of(
            PictureRotation.ofDegrees(6).get,
            PictureCrop.ofShares(0.2, 0.1, 0.2, 0.1).get
          )
        )
      )
    def textBox(): NodeId =
      add(
        TextBoxNode(
          next(),
          Length.millimetres(55),
          Length.millimetres(24),
          Vector(
            text("Ein Textfeld", FormatSet.of(Alignment(Align.Center))),
            text("Es steht am rechten Rand; klicke hinein und schreibe.")
          ),
          FormatSet.of(right)
        )
      )

    def styled(style: StyleId, value: String): NodeId =
      text(value, FormatSet.of(ParagraphStyle(style)))

    def heading(value: String, format: Numbering => FormatSet = FormatSet.of(_)): NodeId =
      val id = next()
      nodes += HeadingNode(
        id,
        Vector(run(value)),
        HeadingLevel.H1,
        format(Numbering.Numbered(DefaultTemplate.Headings, 0))
      )
      id

    def list(definition: NumberingId, kind: ListKind, items: (String, Vector[String])*): NodeId =
      val id       = next()
      val children = items.toVector.map { (item, nested) =>
        val itemId = next()
        val inner  = Option.when(nested.nonEmpty) {
          val listId = next()
          val inside = nested.map { value =>
            val nestedId = next()
            nodes += ListItemNode(nestedId, Vector(text(value)))
            nestedId
          }
          nodes += ListNode(listId, inside, kind, format = FormatSet.of(ListNumbering(definition)))
          listId
        }
        nodes += ListItemNode(itemId, text(item) +: inner.toVector)
        itemId
      }
      nodes += ListNode(id, children, kind, format = FormatSet.of(ListNumbering(definition)))
      id

    def cell(value: String, header: Boolean = false, format: FormatSet = FormatSet.empty): NodeId =
      val id = next()
      nodes += TableCellNode(id, Vector(text(value)), header = header, format = format)
      id

    def table(): NodeId =
      val id   = next()
      val rows = Vector(
        Vector(
          cell("Modul", header = true),
          cell("Plattform", header = true),
          cell("Seit", header = true)
        ),
        Vector(cell("ember-document-control"), cell("Browser"), cell("WL2")),
        Vector(cell("ember-fx-document-control"), cell("JavaFX"), cell("WL2")),
        Vector(cell("ember-page"), cell("Browser"), cell("WL5")),
        Vector(cell("ember-fx-page"), cell("JavaFX"), cell("WL5")),
        Vector(
          cell(
            "Gemeinsam: ember-format, ember-layout und ember-section, auf beiden Plattformen",
            format = FormatSet.of(ColumnSpan(3))
          ),
          cell("", format = FormatSet.of(Covered)),
          cell("", format = FormatSet.of(Covered))
        )
      ).map { cells =>
        val row = next()
        nodes += TableRowNode(row, cells)
        row
      }
      nodes += TableNode(
        id,
        rows,
        header = true,
        format = FormatSet.of(
          TableStyle(DefaultTemplate.GridTable4),
          TableStyleOptions(TableLook.word)
        )
      )
      id

    val pagesHeading = heading("Seiten", numbered => FormatSet.of(numbered, PageBreakBefore(true)))
    val change       = (id: String) => Change(id, author, at)

    val blocks = Vector(
      styled(StyleId("Title"), "Ember Word-Editor"),
      styled(
        StyleId("Subtitle"),
        "Formatvorlagen, Nummerierung, Tabellen, Suche, Rechtschreibung, Seiten, Kopf- und " +
          "Fußzeilen, Kommentare und Änderungen, Objekte"
      ),
      paragraph(FormatSet.empty, run("Inhalt", StandardMarks.Strong)),
      add(TocNode(next(), TocSpec(1))),
      heading("Formatvorlagen und Zeichen"),
      paragraph(
        FormatSet.empty,
        run(
          "Dieses Dokument ist mit Ember geschrieben, dem Editor, der im Browser und auf JavaFX " +
            "dasselbe Dokument bearbeitet. Wähle oben eine Formatvorlage, oder setze Zeichen "
        ),
        run("fett", StandardMarks.Strong),
        run(", "),
        run("kursiv", StandardMarks.Emphasis),
        run(", "),
        run("unterstrichen", StandardMarks.Underline),
        run(", "),
        run("durchgestrichen", StandardMarks.Strike),
        run(", "),
        run("hoch", VerticalPosition(Script.Superscript)),
        run(" und "),
        run("tief", VerticalPosition(Script.Subscript)),
        run(".")
      ),
      paragraph(
        FormatSet.empty,
        run("Der Dialog Schriftart setzt "),
        run("die Schrift", FontFamily(FontName("Times New Roman"))),
        run(", "),
        run("die Größe", FontSize.points(14)),
        run(", "),
        run("die Farbe", TextColor(Color.rgb(0xc00000))),
        run(" und "),
        run("eine Hervorhebung", Highlight(Color.rgb(0xffff00))),
        run(
          "; der Dialog Absatz setzt Einzüge, Abstände, Zeilenabstand und Tabstopps. Das Lineal " +
            "über der Seite zeigt Einzüge und Tabstopps des Absatzes, in dem der Cursor steht."
        )
      ),
      styled(StyleId("Quote"), "Ein Dokument, zwei Plattformen, ein Modell."),
      text("Plattformen\tBrowser und JavaFX", leaders),
      text("Stand\tWL5, Seiten", leaders),
      heading("Nummerierung"),
      text(
        "Die Symbolleiste nummeriert Listen mit Aufzählungszeichen, mit Zahlen oder als " +
          "Gliederung; Tab und Umschalt+Tab wechseln die Ebene. Auch die Überschriften dieses " +
          "Dokuments sind nummeriert."
      ),
      list(
        DefaultTemplate.Outline,
        ListKind.Ordered,
        "Planen"    -> Vector("Ziele sammeln", "Termine festlegen"),
        "Schreiben" -> Vector.empty,
        "Prüfen"    -> Vector("Lesen", "Korrigieren")
      ),
      list(
        DefaultTemplate.Bullets,
        ListKind.Unordered,
        "Fett mit Strg+B, kursiv mit Strg+I"            -> Vector.empty,
        "Rückgängig mit Strg+Z, wiederholen mit Strg+Y" -> Vector.empty
      ),
      heading("Tabellen"),
      text(
        "Zellen lassen sich verbinden und wieder teilen, Spaltenränder ziehen, Zeilen und Spalten " +
          "einfügen und löschen. Eine Tabellenformatvorlage färbt Kopfzeile, erste Spalte und Bänder."
      ),
      table(),
      heading("Suchen und Rechtschreibung"),
      text(
        "Strg+F sucht im ganzen Dokument, Strg+H ersetzt; F3 und Umschalt+F3 springen zum " +
          "nächsten und vorigen Treffer. Versuche es mit dem Wort Seite."
      ),
      text(
        "Die Rechtschriebung prüft jedes Wort in der Sprache seines Textes. Dieses Dokumnet " +
          "enthält zwei Tippfehler mit Absicht: ein Rechtsklick auf ein unterstrichenes Wort " +
          "zeigt die Vorschläge."
      ),
      heading("Kopf- und Fußzeilen, Felder und Fußnoten"),
      paragraph(
        FormatSet.empty,
        run(
          "Oben auf jeder Seite steht die Kopfzeile, unten die Fußzeile mit „Seite X von Y“: ein " +
            "Doppelklick dorthin bearbeitet sie, die Gruppe Kopf- und Fußzeile fügt sie ein. Dieser " +
            "Satz hat eine Fußnote."
        ),
        note("Die Fußnote steht unten auf der Seite ihres Verweises und wandert mit ihm."),
        run(" Das Kapitel „Seiten“ beginnt auf Seite "),
        field(FieldKind.CrossReference(pagesHeading, ReferenceShow.Page)),
        run(", ein Querverweis; heute ist der "),
        field(FieldKind.DateTime("dd.MM.yyyy")),
        run(
          ". Das Inhaltsverzeichnis oben folgt den Überschriften, die Gruppe Verweise fügt " +
            "Fußnoten, Beschriftungen und Querverweise ein."
        )
      ),
      heading("Kommentare und Änderungen"),
      paragraph(
        FormatSet.empty,
        run(
          "Die Gruppe Überprüfen zeigt Kommentare und Änderungen, der Überarbeitungsbereich " +
            "listet sie neben den Seiten. "
        ),
        run("Dieser Satz", CommentRefs(Set(thread))),
        run(" hat einen Kommentar; "),
        run("dieser Text ist als eingefügt markiert", Inserted(change("demo-1"))),
        run(", "),
        run("dieser als gelöscht", Deleted(change("demo-2"))),
        run(
          ". Mit „Änderungen nachverfolgen“ wird jede Bearbeitung so markiert; Annehmen und " +
            "Ablehnen übernehmen oder verwerfen sie."
        )
      ),
      pagesHeading,
      text(
        "In der Seitenansicht verteilt Ember den Text auf Seiten im Format A4. Diese Überschrift " +
          "beginnt eine neue Seite, weil ihr Absatz einen Seitenumbruch davor verlangt."
      ),
      text(
        "Die Statusleiste unten zeigt die Seite des Cursors und die Wörter, schaltet zwischen " +
          "Seiten- und Fließansicht und zoomt. Beim Umschalten bleiben Auswahl und Verlauf, was " +
          "rückgängig gemacht wird, gilt in beiden Ansichten."
      ),
      text(
        "Die Gruppe Layout richtet die Seite ein: Format, Ausrichtung und Ränder. Ein Absatz, der " +
          "nicht mehr auf eine Seite passt, wird geteilt; eine Überschrift bleibt bei dem Absatz, " +
          "der ihr folgt, und eine einzelne Zeile bleibt nicht allein am Ende oder am Anfang einer " +
          "Seite stehen."
      ),
      text(
        "Tippe am Ende einer Seite weiter, und der Text fließt auf die nächste. Der Druck gibt die " +
          "Seiten so aus, wie sie hier stehen."
      ),
      // A section of its own on a new page, with line numbers (WL9).
      add(
        SectionNode(
          next(),
          FormatSet.of(SectionBreak(SectionStart.NextPage), LineNumbering())
        )
      ),
      heading("Objekte, Zeilennummern und Silbentrennung"),
      paragraph(
        FormatSet.empty,
        floatingPicture(),
        run(
          "Das Bild steht frei am rechten Rand, der Text weicht ihm aus: er steht darüber und " +
            "darunter, noch nicht daneben. Die Gruppe Layout stellt Position und Textumbruch " +
            "ein, „Hinter den Text“ legt das Bild unter die Zeilen. Lange Wörter wie Donaudampfschifffahrts" +
            "gesellschaftskapitän oder Rechtsschutzversicherungsgesellschaften werden am " +
            "Zeilenende getrennt, denn die automatische Silbentrennung des Dokuments ist " +
            "eingeschaltet."
        )
      ),
      paragraph(
        FormatSet.empty,
        textBox(),
        run(
          "Darüber steht ein Textfeld, auch am rechten Rand; die Gruppe Layout fügt weitere ein. " +
            "Dieser Abschnitt beginnt auf einer neuen Seite und hat Zeilennummern am linken Rand, " +
            "die auf jeder Seite wieder bei 1 beginnen: Überschriften zählen mit, Tabellen und " +
            "Textfelder nicht, wie in Word. Kraftfahrzeughaftpflichtversicherung und " +
            "Grundstücksverkehrsgenehmigungszuständigkeitsübertragungsverordnung sind weitere " +
            "Wörter, die am Zeilenende getrennt werden."
        )
      ),
      paragraph(
        FormatSet.empty,
        run(
          "Ein Klick auf ein Bild zeigt seinen Rahmen mit acht Griffen: die Ecken ändern die Größe im " +
            "Seitenverhältnis, mit Umschalt frei, der runde Griff darüber dreht es, mit Umschalt in Schritten " +
            "von 15 Grad. „Zuschneiden“ im Kontextmenü zeigt das ganze Bild hinter dem Ausschnitt. Dieses " +
            "ist gedreht und zugeschnitten: "
        ),
        turnedPicture(),
        run(" Das Bild am rechten Rand lässt sich mit der Maus über die Seite ziehen.")
      ),
      text(
        "Über einer Tabelle stehen ihre Griffe: oben links verschiebt und markiert sie, unten rechts " +
          "ändert ihre Größe, eine Zeilenkante ihre Höhe, und das „+“ am Rand fügt eine Zeile oder Spalte " +
          "ein. Ohne Maus tun es die Tasten: Umschalt+Pfeil für die Größe, Alt+Pfeil zum Drehen, " +
          "Umschalt+F10 für das Kontextmenü."
      ),
      text(
        "Kopf- und Fußzeile hat dieser Abschnitt vom ersten übernommen, wie in Word mit " +
          "„Mit vorheriger verknüpfen“."
      )
    )

    nodes += RootNode(root, blocks)
    val bare = DefaultTemplate.headOf(head)
    nodes += bare.copy(children = bare.children ++ Vector(first.id, comments))
    // The template under German: the document's language is the default of its style sheet.
    val defaults = DefaultTemplate.defaults
    nodes += StyleSheetNode.of(
      defaults.copy(marks = defaults.marks + german),
      DefaultTemplate.styles
    )
    nodes ++= DefaultTemplate.nodes.filterNot(_.isInstanceOf[StyleSheetNode])
    Document.build(schema, root, nodes.result(), Some(head))
