package ember.editor.demo.mail

import ember.editor.core.*
import ember.editor.document.DocumentProfile
import ember.editor.format.*
import ember.editor.json.DocumentJson
import ember.editor.richtext.{ParagraphNode, StandardMarks}
import ember.editor.table.{TableCellNode, TableNode, TableRowNode}

/** The message of the mail composer's page in both demos (RB4): a few lines and a small table, in
  * the document editor without pages, under the mail ribbon of one tab (docs/RIBBON-PLAN.md, 6.4).
  * With the caret in the table its chip stands at the line's end. The browser demo (`ember-demo`)
  * and the JavaFX demo (`ember-fx-demo`) compile this one file, so both show the same message.
  */
object MailSample:

  /** The mail composer's profile: the Word profile's formatting, no pages (5.12). */
  def profile: DocumentProfile = new DocumentProfile()

  /** Whom the message is for, shown above it. */
  val to: String = "anna.berger@example.org"

  /** What the message is about, shown above it. */
  val subject: String = "Sommerfest am Donnerstag"

  /** The message as Ember JSON. */
  def json: Either[String, String] =
    val chosen    = profile
    val generator = NodeIdGenerator.sequential("m")
    for
      resolved <- ExtensionResolver
        .resolve(chosen.extensions(generator))
        .left
        .map(_.map(_.render).mkString("; "))
      document <- this
        .document(resolved.schema, generator)
        .left
        .map(_.map(_.render).mkString("; "))
      text <- DocumentJson
        .encodeToString(document, chosen.json)
        .left
        .map(_.map(_.message).mkString("; "))
    yield text

  private val german = Language(LanguageTag("de-DE"))

  /** The message under `schema`, its ids from `generator`. */
  def document(schema: Schema, generator: NodeIdGenerator): Either[Vector[Violation], Document] =
    val nodes          = Vector.newBuilder[EditorNode]
    def next(): NodeId = generator.next(_ => false)
    val root           = next()
    val head           = next()

    def run(text: String, marks: TextMark*): NodeId =
      val id = next()
      nodes += TextNode(id, text, MarkSet.of(marks*))
      id

    def paragraph(runs: NodeId*): NodeId =
      val id = next()
      nodes += ParagraphNode(id, runs.toVector, FormatSet.empty)
      id

    def text(value: String): NodeId = paragraph(run(value))

    def cell(value: String, header: Boolean = false): NodeId =
      val id = next()
      nodes += TableCellNode(id, Vector(text(value)), header = header)
      id

    // Who brings what: a table of three columns under a row of headings, in Word's grid style.
    def table(): NodeId =
      val id   = next()
      val rows = Vector(
        Vector(cell("Was", header = true), cell("Wer", header = true), cell("Bis", header = true)),
        Vector(cell("Kuchen und Salate"), cell("Anna"), cell("Mittwoch")),
        Vector(cell("Getränke"), cell("Ben"), cell("Donnerstag, 12 Uhr")),
        Vector(cell("Musik"), cell("noch offen"), cell("Dienstag"))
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
      text("Hallo Anna,"),
      paragraph(
        run("das Sommerfest steigt am "),
        run("Donnerstag ab 17 Uhr", StandardMarks.Strong),
        run(" im Hof. Wer was mitbringt, steht in der Tabelle; trag dich gern noch ein.")
      ),
      table(),
      paragraph(
        run("Die Befehle stehen in "),
        run("einer", StandardMarks.Emphasis),
        run(
          " Zeile über der Nachricht. Der Pfeil nach einer Gruppe öffnet sie ganz, und steht der " +
            "Cursor in der Tabelle, hat die Zeile an ihrem Ende einen Chip mit den Befehlen der Tabelle."
        )
      ),
      text("Viele Grüße"),
      text("Ben")
    )

    nodes += RootNode(root, blocks)
    nodes += DefaultTemplate.headOf(head)
    // The template under German: the message's language is the default of its style sheet.
    val defaults = DefaultTemplate.defaults
    nodes += StyleSheetNode.of(
      defaults.copy(marks = defaults.marks + german),
      DefaultTemplate.styles
    )
    nodes ++= DefaultTemplate.nodes.filterNot(_.isInstanceOf[StyleSheetNode])
    Document.build(schema, root, nodes.result(), Some(head))
