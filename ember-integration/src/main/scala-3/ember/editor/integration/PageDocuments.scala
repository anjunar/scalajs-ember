package ember.editor.integration

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.list.{ListItemNode, ListKind, ListNode}
import ember.editor.richtext.*
import ember.editor.section.{SectionBreak, SectionColumns, SectionNode, SectionStart}
import ember.editor.table.{TableCellNode, TableNode, TableRowNode}

// The documents of the page view's browser tests: the same seeded documents the JavaFX page view's
// tests use (ember-fx-page, FxPageFixture.scala), so that both platforms lay out the same text.
// `scala.util.Random` gives the same sequence on Scala.js as on the JVM.

/** A generated document of the Word profile, after spike S-WL2's: sections of about one page, each
  * a heading and seven paragraphs of German prose with strong and emphasised runs; every fourth
  * section has a list, every sixth a table. Seeded, so every run gets the same text. `breaks` puts
  * a section break before every such section, each with its start, and with `columns` columns.
  */
object PageDocument:

  private val words = Vector(
    "Ember",
    "setzt",
    "jede",
    "Seite",
    "aus",
    "Fragmenten",
    "zusammen",
    "und",
    "ein",
    "Absatz",
    "der",
    "über",
    "den",
    "Seitenrand",
    "reicht",
    "steht",
    "in",
    "zwei",
    "Elementen",
    "mit",
    "geteiltem",
    "Text",
    "die",
    "Zeilen",
    "bricht",
    "Fluss",
    "selbst",
    "das",
    "Dokument",
    "bleibt",
    "einzige",
    "Wahrheit",
    "Auswahl",
    "Eingabe",
    "Rechtschreibung",
    "Größe",
    "Überschrift",
    "Straße",
    "Äpfel",
    "für",
    "schnell",
    "genau",
    "lange",
    "kurz",
    "Satz",
    "Wort",
    "Taste",
    "Maus",
    "rollen",
    "tippen",
    "löschen",
    "teilen",
    "Fußnote",
    "Kopfzeile",
    "Tabelle",
    "Liste",
    "Formatvorlage",
    "Einzug",
    "Abstand",
    "Blocksatz"
  )

  def generate(
      schema: Schema,
      generator: NodeIdGenerator,
      sections: Int,
      breaks: Map[Int, SectionStart] = Map.empty,
      columns: Int = 1
  ): Document =
    val random         = new scala.util.Random(42)
    val nodes          = Vector.newBuilder[EditorNode]
    def next(): NodeId = generator.next(_ => false)
    val root           = next()
    val head           = next()

    def sentence(): String =
      val count = 6 + random.nextInt(14)
      val text  = Vector.fill(count)(words(random.nextInt(words.length))).mkString(" ")
      text.head.toUpper.toString + text.tail + "."

    def run(text: String, marks: MarkSet = MarkSet.empty): NodeId =
      val id = next()
      nodes += TextNode(id, text, marks)
      id

    def paragraph(sentences: Int, marked: Int): NodeId =
      val id   = next()
      val text = Vector.fill(sentences)(sentence())
      val runs = marked match
        case 1 if sentences >= 3 =>
          Vector(
            run(text.head + " "),
            run(text(1), MarkSet.of(StandardMarks.Strong)),
            run(" " + text.drop(2).mkString(" "))
          )
        case 2 if sentences >= 2 =>
          Vector(
            run(text.init.mkString(" ") + " "),
            run(text.last, MarkSet.of(StandardMarks.Emphasis))
          )
        case _ => Vector(run(text.mkString(" ")))
      nodes += ParagraphNode(id, runs)
      id

    def heading(index: Int): NodeId =
      val id = next()
      nodes += HeadingNode(
        id,
        Vector(run(s"Abschnitt ${index + 1}: ${sentence().dropRight(1)}")),
        HeadingLevel.H2
      )
      id

    def list(): NodeId =
      val id    = next()
      val items = Vector.fill(4) {
        val item = next()
        nodes += ListItemNode(item, Vector(paragraph(1, 0)))
        item
      }
      nodes += ListNode(id, items, ListKind.Unordered)
      id

    def table(): NodeId =
      val id   = next()
      val rows = Vector.tabulate(4) { row =>
        val rowId = next()
        val cells = Vector.tabulate(3) { column =>
          val cell = next()
          val text = if row == 0 then s"Spalte ${column + 1}" else sentence()
          val para = next()
          nodes += ParagraphNode(para, Vector(run(text)))
          nodes += TableCellNode(cell, Vector(para), header = row == 0)
          cell
        }
        nodes += TableRowNode(rowId, cells)
        rowId
      }
      nodes += TableNode(id, rows, header = true)
      id

    val blocks = Vector.newBuilder[NodeId]
    (0 until sections).foreach { section =>
      breaks.get(section).foreach { start =>
        val marker = next()
        nodes += SectionNode(
          marker,
          if columns == 1 then FormatSet.of(SectionBreak(start))
          else FormatSet.of(SectionBreak(start), SectionColumns(columns))
        )
        blocks += marker
      }
      blocks += heading(section)
      (0 until 7).foreach { index =>
        blocks += paragraph(3 + random.nextInt(5), (section + index) % 3)
        if index == 2 && section % 4 == 1 then blocks += list()
        if index == 4 && section % 6 == 2 then blocks += table()
      }
    }
    nodes += RootNode(root, blocks.result())
    nodes += DefaultTemplate.headOf(head)
    nodes ++= DefaultTemplate.nodes
    Document.build(schema, root, nodes.result(), Some(head)) match
      case Right(value)     => value
      case Left(violations) => sys.error(violations.map(_.render).mkString("; "))

/** Documents with a list, a table or a quote longer than a page, for the containers across pages:
  * an opening paragraph, the container, a closing paragraph. Seeded.
  */
object ContainerDocument:

  private val words = Vector(
    "Liste",
    "Tabelle",
    "Zeile",
    "Spalte",
    "Seite",
    "Rand",
    "Absatz",
    "Wort",
    "über",
    "unter",
    "Größe",
    "Straße",
    "schnell",
    "genau",
    "teilen",
    "Kopf",
    "Fuß",
    "Zelle",
    "Punkt",
    "Eintrag"
  )

  private final class Builder(generator: NodeIdGenerator):
    val random                       = new scala.util.Random(7)
    val nodes                        = Vector.newBuilder[EditorNode]
    def next(): NodeId               = generator.next(_ => false)
    def sentence(count: Int): String =
      val text = Vector.fill(count)(words(random.nextInt(words.length))).mkString(" ")
      text.head.toUpper.toString + text.tail + "."
    def paragraph(text: String): NodeId =
      val id  = next()
      val run = next()
      nodes += TextNode(run, text)
      nodes += ParagraphNode(id, Vector(run))
      id
    def done(schema: Schema, blocks: Vector[NodeId]): Document =
      val root = next()
      val head = next()
      nodes += RootNode(root, blocks)
      nodes += DefaultTemplate.headOf(head)
      nodes ++= DefaultTemplate.nodes
      Document.build(schema, root, nodes.result(), Some(head)) match
        case Right(value)     => value
        case Left(violations) => sys.error(violations.map(_.render).mkString("; "))

  /** A list of `items` items, each one paragraph of one or two lines. */
  def list(items: Int)(schema: Schema, generator: NodeIdGenerator): Document =
    val b       = new Builder(generator)
    val open    = b.paragraph(Vector.fill(6)(b.sentence(10)).mkString(" "))
    val id      = b.next()
    val entries = Vector.tabulate(items) { i =>
      val item = b.next()
      b.nodes += ListItemNode(
        item,
        Vector(b.paragraph(s"Eintrag ${i + 1}: " + b.sentence(8 + (i % 3) * 6)))
      )
      item
    }
    b.nodes += ListNode(id, entries, ListKind.Ordered)
    b.done(schema, Vector(open, id, b.paragraph(b.sentence(12))))

  /** A table of `rows` rows of three cells, the first `header` rows repeated on every page. */
  def table(rows: Int, header: Int = 1)(schema: Schema, generator: NodeIdGenerator): Document =
    val b    = new Builder(generator)
    val open = b.paragraph(Vector.fill(4)(b.sentence(10)).mkString(" "))
    val id   = b.next()
    val all  = Vector.tabulate(rows) { r =>
      val row   = b.next()
      val cells = Vector.tabulate(3) { c =>
        val cell = b.next()
        val text = if r < header then s"Spalte ${c + 1}"
        else s"Zeile ${r + 1}: " + b.sentence(3 + (r + c) % 5)
        b.nodes += TableCellNode(cell, Vector(b.paragraph(text)), header = r < header)
        cell
      }
      val format =
        if r < header then FormatSet.of(RepeatHeaderRow(true)) else FormatSet.empty
      b.nodes += TableRowNode(row, cells, format)
      row
    }
    b.nodes += TableNode(id, all, header = header > 0)
    b.done(schema, Vector(open, id, b.paragraph(b.sentence(12))))

  /** A quote of `paragraphs` paragraphs of a few lines each. */
  def quote(paragraphs: Int)(schema: Schema, generator: NodeIdGenerator): Document =
    val b      = new Builder(generator)
    val open   = b.paragraph(Vector.fill(6)(b.sentence(10)).mkString(" "))
    val id     = b.next()
    val inside = Vector.fill(paragraphs)(b.paragraph(Vector.fill(3)(b.sentence(10)).mkString(" ")))
    b.nodes += QuoteNode(id, inside)
    b.done(schema, Vector(open, id, b.paragraph(b.sentence(12))))
