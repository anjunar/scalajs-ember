package ember.editor.demo.word

import ember.editor.core.*
import ember.editor.decoration.SpellChecker
import ember.editor.document.{DocumentProfile, ProfileAddition}
import ember.editor.format.*
import ember.editor.json.DocumentJson
import ember.editor.layout.Pages
import ember.editor.review.{Author, AuthorProvider, Review, ReviewSettings}
import ember.editor.list.{ListItemNode, ListKind, ListNode, ListNumbering}
import ember.editor.richtext.{HeadingLevel, HeadingNode, ParagraphNode, StandardMarks}
import ember.editor.table.{ColumnSpan, Covered, TableCellNode, TableNode, TableRowNode}

/** The document of the Word editor's page in both demos (D-WL123): a short German tour of what WL2
  * to WL5 built, styles and character formatting, numbering, a table with a style and merged cells,
  * find and replace, spelling and pages. The browser demo (`ember-demo`) and the JavaFX demo
  * (`ember-fx-demo`) compile this one file, so both show the same document.
  */
object WordSample:

  /** Comments and tracked changes (WL8), by the demo's one author. */
  val review: ProfileAddition =
    Review.addition(ReviewSettings(authors = AuthorProvider.fixed(Author("demo", "Demo", "DE"))))

  /** The demos' Word profile, with the review; the editors add the pages. */
  def editorProfile: DocumentProfile = new DocumentProfile(additions = Vector(review))

  /** The profile of the demos' Word editor: the Word profile with pages and the review. */
  def profile: DocumentProfile = Pages.profile(editorProfile)

  /** The sample as Ember JSON for [[profile]]. */
  def json: Either[String, String] =
    val chosen    = profile
    val generator = NodeIdGenerator.sequential("w")
    for
      resolved <- ExtensionResolver
        .resolve(chosen.extensions(generator))
        .left
        .map(_.map(_.render).mkString("; "))
      document <- this.document(resolved.schema, generator).left.map(_.map(_.render).mkString("; "))
      text     <- DocumentJson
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

  /** The sample under `schema`, its ids from `generator`. */
  def document(schema: Schema, generator: NodeIdGenerator): Either[Vector[Violation], Document] =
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

    def text(value: String, format: FormatSet = FormatSet.empty): NodeId =
      paragraph(format, run(value))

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

    val blocks = Vector(
      styled(StyleId("Title"), "Ember Word-Editor"),
      styled(
        StyleId("Subtitle"),
        "Formatvorlagen, Nummerierung, Tabellen, Suche, Rechtschreibung und Seiten"
      ),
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
      heading("Seiten", numbered => FormatSet.of(numbered, PageBreakBefore(true))),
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
      )
    )

    nodes += RootNode(root, blocks)
    nodes += DefaultTemplate.headOf(head)
    // The template under German: the document's language is the default of its style sheet.
    val defaults = DefaultTemplate.defaults
    nodes += StyleSheetNode.of(
      defaults.copy(marks = defaults.marks + german),
      DefaultTemplate.styles
    )
    nodes ++= DefaultTemplate.nodes.filterNot(_.isInstanceOf[StyleSheetNode])
    Document.build(schema, root, nodes.result(), Some(head))
