package ember.editor.review

import ember.editor.clipboard.ClipboardExtension
import ember.editor.core.*
import ember.editor.format.{Align, Alignment, DefaultTemplate}
import ember.editor.list.{ListItemNode, ListKind, ListNode}
import ember.editor.richtext.*
import ember.editor.table.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.util.Random

import ReviewTesting.*

/** Word's Compare (docs/WORD-LEVEL-PLAN.md, 5.13; WL10): the differences between two documents as
  * tracked changes, so that accepting every change gives the revised document and rejecting every
  * change the original. Cases by hand, then the two properties over random documents with
  * paragraphs, headings, formatting, tables and lists, and random edits of them.
  */
final class CompareSpec extends AnyFlatSpec with Matchers:

  // -----------------------------------------------------------------------------------------
  // Documents
  // -----------------------------------------------------------------------------------------

  private type Runs = Vector[(String, Set[TextMark])]

  private final case class T(runs: Runs, level: Int = 0, align: Option[Align] = None)

  private enum B:
    case P(text: T)
    case Tab(rows: Vector[Vector[Vector[T]]])
    case Lst(items: Vector[Vector[T]])

  private def plain(text: String): T = T(Vector((text, Set.empty)))

  /** The review profile, resolved without a history, so that several sessions may share it. */
  private def resolve(): ResolvedExtensions =
    val generator = NodeIdGenerator.sequential("g")
    val settings  = ReviewSettings(
      authors = new Who(alice),
      clock = ReviewClock.fixed(Timestamp(1_800_000_000_000L))
    )
    ExtensionResolver
      .resolve(profile(settings).extensions(generator) :+ new ClipboardExtension(generator))
      .fold(errors => fail(errors.map(_.render).mkString("; ")), identity)

  private def document(resolved: ResolvedExtensions, prefix: String, blocks: Vector[B]): Document =
    var serial       = 0
    def id(): NodeId =
      serial += 1
      NodeId(s"$prefix$serial")
    val nodes                  = Vector.newBuilder[EditorNode]
    def text(value: T): NodeId =
      val runs = value.runs.filter(_._1.nonEmpty) match
        case Vector() => Vector(("", Set.empty[TextMark]))
        case some     => some
      val ids = runs.map { (content, marks) =>
        val run = id()
        nodes += TextNode(run, content, MarkSet.from(marks))
        run
      }
      val block  = id()
      val format = value.align.fold(FormatSet.empty)(align => FormatSet.of(Alignment(align)))
      nodes += (
        if value.level == 0 then ParagraphNode(block, ids, format)
        else HeadingNode(block, ids, HeadingLevel.fromInt(value.level).get, format)
      )
      block
    def block(value: B): NodeId = value match
      case B.P(content) => text(content)
      case B.Tab(rows)  =>
        val table  = id()
        val rowIds = rows.map { cells =>
          val row     = id()
          val cellIds = cells.map { paragraphs =>
            val cell = id()
            nodes += TableCellNode(cell, paragraphs.map(text))
            cell
          }
          nodes += TableRowNode(row, cellIds)
          row
        }
        nodes += TableNode(
          table,
          rowIds,
          header = false,
          alignments = Vector.fill(rows.head.length)(ColumnAlignment.Default)
        )
        table
      case B.Lst(items) =>
        val list    = id()
        val itemIds = items.map { paragraphs =>
          val item = id()
          nodes += ListItemNode(item, paragraphs.map(text))
          item
        }
        nodes += ListNode(list, itemIds, ListKind.Unordered)
        list
    val children = blocks.map(block)
    val template = DefaultTemplate.nodes
    Document
      .build(
        resolved.schema,
        root,
        (RootNode(root, children) +: nodes.result()) ++
          (HeadNode(head, template.collect { case part: HeadPartNode => part.id }) +: template),
        Some(head)
      )
      .fold(violations => fail(violations.map(_.render).mkString("; ")), identity)

  private def session(resolved: ResolvedExtensions, document: Document): EditorSession =
    EditorSession
      .create(document, resolved, resolved.sessionConfig(errorSink = error => fail(error.render)))
      .fold(error => fail(error.toString), identity)

  private final case class Compared(
      original: Document,
      revised: Document,
      comparison: Comparison,
      resolved: ResolvedExtensions
  ):
    def document: Document = comparison.document

    /** The comparison with every change accepted (`accept`) or rejected. */
    def resolvedAll(accept: Boolean): Document =
      val opened = session(resolved, comparison.document)
      exec(opened, if accept then ReviewCommands.AcceptAll else ReviewCommands.RejectAll)
      opened.document

    /** A document as a session of the profile holds it. */
    def held(document: Document): Document = session(resolved, document).document

  private def compare(original: Vector[B], revised: Vector[B]): Compared =
    val resolved = resolve()
    val left     = document(resolved, "o", original)
    val right    = document(resolved, "r", revised)
    Compare.documents(left, right, bob) match
      case Right(comparison) => Compared(left, right, comparison, resolved)
      case Left(error)       => fail(error.message)

  private def assertBoth(compared: Compared, clue: => String = ""): Unit =
    withClue(clue) {
      shape(compared.resolvedAll(accept = true)) shouldBe shape(compared.held(compared.revised))
      shape(compared.resolvedAll(accept = false)) shouldBe shape(compared.held(compared.original))
    }

  private def changes(document: Document): Vector[ChangeEntry] =
    ReviewOverview.of(document).changes

  // -----------------------------------------------------------------------------------------
  // By hand
  // -----------------------------------------------------------------------------------------

  "Compare" should "find nothing between two documents that read the same" in {
    val blocks   = Vector(B.P(plain("Ein Satz.")), B.P(plain("Noch einer.")))
    val compared = compare(blocks, blocks)
    changes(compared.document) shouldBe empty
    compared.comparison.untracked shouldBe empty
    assertBoth(compared)
  }

  it should "show a word replaced as one change: the old word deleted, the new one inserted" in {
    val compared = compare(
      Vector(B.P(plain("Der Hund schläft heute."))),
      Vector(B.P(plain("Der Kater schläft heute.")))
    )
    val found = changes(compared.document)
    found.map(_.kinds) shouldBe Vector(Vector(ChangeKind.Deletion, ChangeKind.Insertion))
    found.head.change.author shouldBe bob
    deletedText(compared.document) shouldBe "Hund"
    insertedText(compared.document) shouldBe "Kater"
    assertBoth(compared)
  }

  it should "show a paragraph deleted by the mark before it, keeping its own properties" in {
    val compared = compare(
      Vector(
        B.P(plain("Erster.")),
        B.P(T(Vector(("Weg damit.", Set.empty)), level = 2)),
        B.P(plain("Dritter."))
      ),
      Vector(B.P(plain("Erster.")), B.P(plain("Dritter.")))
    )
    val document = compared.document
    val blocks   = textBlocks(document)
    blocks.map(document.node(_).get.getClass.getSimpleName) shouldBe
      Vector("ParagraphNode", "HeadingNode", "ParagraphNode")
    // The first paragraph's mark goes, the heading's text with it; no format change is shown.
    ReviewProperties.paragraphDeleted(ReviewFlow.formatOf(document, blocks(0))) should not be empty
    ReviewProperties.formatChanged(ReviewFlow.formatOf(document, blocks(1))) shouldBe empty
    deletedText(document) shouldBe "Weg damit."
    assertBoth(compared)
  }

  it should "show a paragraph inserted with its own properties" in {
    val compared = compare(
      Vector(B.P(plain("Erster.")), B.P(plain("Dritter."))),
      Vector(
        B.P(plain("Erster.")),
        B.P(T(Vector(("Neu hier.", Set.empty)), align = Some(Align.Center))),
        B.P(plain("Dritter."))
      )
    )
    val document = compared.document
    insertedText(document) shouldBe "Neu hier."
    textBlocks(document).flatMap(block =>
      ReviewProperties.formatChanged(ReviewFlow.formatOf(document, block))
    ) shouldBe empty
    assertBoth(compared)
  }

  it should "show formatting the revised text has as a format change of the same text" in {
    val compared = compare(
      Vector(B.P(plain("Ein wichtiges Wort."))),
      Vector(
        B.P(
          T(
            Vector(
              ("Ein ", Set.empty),
              ("wichtiges", Set(StandardMarks.Strong)),
              (" Wort.", Set.empty)
            )
          )
        )
      )
    )
    val found = changes(compared.document)
    found.map(_.kinds) shouldBe Vector(Vector(ChangeKind.Formatting))
    found.head.text shouldBe "wichtiges"
    assertBoth(compared)
  }

  it should "show a paragraph made a heading as a format change of its kind" in {
    val compared = compare(
      Vector(B.P(plain("Kapitel eins"))),
      Vector(B.P(T(Vector(("Kapitel eins", Set.empty)), level = 1)))
    )
    val document = compared.document
    val block    = textBlocks(document).head
    document.node(block).get shouldBe a[HeadingNode]
    ReviewProperties.formatChanged(ReviewFlow.formatOf(document, block)).flatMap(_.kind) shouldBe
      Some(TextBlockKind.Paragraph)
    assertBoth(compared)
  }

  it should "compare a table cell by cell and show rows deleted and inserted as rows" in {
    def cell(text: String) = Vector(plain(text))
    val compared           = compare(
      Vector(
        B.Tab(
          Vector(
            Vector(cell("A1"), cell("B1")),
            Vector(cell("A2"), cell("B2")),
            Vector(cell("A3"), cell("B3"))
          )
        )
      ),
      Vector(
        B.Tab(
          Vector(
            Vector(cell("A1"), cell("B1 neu")),
            Vector(cell("A3"), cell("B3")),
            Vector(cell("A4"), cell("B4"))
          )
        )
      )
    )
    val kinds = changes(compared.document).flatMap(_.kinds).toSet
    kinds should contain allOf (
      ChangeKind.Insertion,
      ChangeKind.RowDeletion,
      ChangeKind.RowInsertion
    )
    assertBoth(compared)
  }

  it should "show a list item deleted and a list inserted whole" in {
    val compared = compare(
      Vector(B.Lst(Vector(Vector(plain("Eins")), Vector(plain("Zwei")), Vector(plain("Drei"))))),
      Vector(
        B.Lst(Vector(Vector(plain("Eins")), Vector(plain("Drei")))),
        B.P(plain("Dazwischen.")),
        B.Lst(Vector(Vector(plain("Neu"))))
      )
    )
    deletedText(compared.document) shouldBe "Zwei"
    insertedText(compared.document) should include("Neu")
    assertBoth(compared)
  }

  it should "delete a paragraph that stood alone before a table and insert one after it" in {
    val table = B.Tab(Vector(Vector(Vector(plain("Zelle")))))
    assertBoth(compare(Vector(B.P(plain("Vorher")), table), Vector(table, B.P(plain("Nachher")))))
    assertBoth(compare(Vector(B.P(plain("Nur Text"))), Vector(table)))
    assertBoth(compare(Vector(table), Vector(B.P(plain("Nur Text")))))
  }

  it should "refuse a document that has tracked changes" in {
    val opened = open(Vector("Ein Satz."), tracking = true)
    caret(opened.session, "p0-t", 3)
    exec(opened.session, RichText.InsertText, " neu")
    val clean = open(Vector("Ein Satz."), tracking = false).session.document
    Compare.documents(opened.session.document, clean, bob) shouldBe
      Left(CompareError.HasChanges(ComparedDocument.Original))
  }

  it should "take the revised document's comments and leave the original's out" in {
    val opened = open(Vector("Ein Satz mit Kommentar."), tracking = false)
    range(opened.session, "p0-t" -> 4, "p0-t" -> 8)
    exec(opened.session, ReviewCommands.AddComment, "Warum?")
    val commented = opened.session.document
    val plainOne  = open(Vector("Ein Satz ohne Kommentar."), tracking = false).session.document
    val forward   = Compare.documents(plainOne, commented, bob).toOption.get.document
    ReviewOverview.of(forward).threads.map(_.quoted) shouldBe Vector("Satz")
    val backward = Compare.documents(commented, plainOne, bob).toOption.get.document
    ReviewOverview.of(backward).threads shouldBe empty
    backward.nodes.collect { case run: TextNode =>
      ReviewMarks.comments(run.marks)
    }.flatten shouldBe
      empty
  }

  // -----------------------------------------------------------------------------------------
  // The properties
  // -----------------------------------------------------------------------------------------

  private val vocabulary =
    Vector("Ein", "Satz", "hier", "und", "noch", "mehr", "Text", "ist", "da", "Wort", ",", ".")

  private def sentence(random: Random): String =
    Vector.fill(1 + random.nextInt(5))(vocabulary(random.nextInt(vocabulary.length))).mkString(" ")

  private def marks(random: Random): Set[TextMark] =
    Set[TextMark](StandardMarks.Strong, StandardMarks.Emphasis).filter(_ => random.nextInt(4) == 0)

  private def runs(random: Random): Runs =
    Vector.fill(1 + random.nextInt(3))(
      (sentence(random) + (if random.nextBoolean() then " " else ""), marks(random))
    )

  private def text(random: Random): T =
    T(
      runs(random),
      level = if random.nextInt(5) == 0 then 1 + random.nextInt(2) else 0,
      align = Option.when(random.nextInt(5) == 0)(Align.Center)
    )

  private def block(random: Random): B = random.nextInt(8) match
    case 0 =>
      B.Tab(
        Vector.fill(1 + random.nextInt(3))(
          Vector.fill(2)(Vector.fill(1 + random.nextInt(2))(text(random)))
        )
      )
    case 1 =>
      B.Lst(Vector.fill(1 + random.nextInt(3))(Vector.fill(1 + random.nextInt(2))(text(random))))
    case _ => B.P(text(random))

  /** Edits a text: a word replaced, put in or taken out, a run's marks, its kind or alignment. */
  private def edit(value: T, random: Random): T =
    random.nextInt(6) match
      case 0 => value.copy(level = (value.level + 1 + random.nextInt(2)) % 3)
      case 1 => value.copy(align = if value.align.isDefined then None else Some(Align.Center))
      case 2 =>
        val at = random.nextInt(value.runs.length)
        value.copy(runs = value.runs.updated(at, (value.runs(at)._1, marks(random))))
      case _ =>
        val at    = random.nextInt(value.runs.length)
        val words = value.runs(at)._1.split(" ").toVector
        val word  = random.nextInt(math.max(words.length, 1))
        val next  = random.nextInt(3) match
          case 0 => words.patch(word, Vector(vocabulary(random.nextInt(vocabulary.length))), 1)
          case 1 => words.patch(word, Vector(vocabulary(random.nextInt(vocabulary.length))), 0)
          case _ => words.patch(word, Vector.empty, 1)
        value.copy(runs = value.runs.updated(at, (next.mkString(" "), value.runs(at)._2)))

  /** The texts of a document in order, edited one by `f` at index `at`. */
  private def editAt(blocks: Vector[B], at: Int, f: T => Vector[T]): Vector[B] =
    var index                    = -1
    def one(value: T): Vector[T] =
      index += 1
      if index == at then f(value) else Vector(value)
    def many(values: Vector[T]): Vector[T] =
      val edited = values.flatMap(one)
      if edited.isEmpty then Vector(plain("")) else edited
    blocks.flatMap {
      case B.P(value)   => one(value).map(B.P(_))
      case B.Tab(rows)  => Vector(B.Tab(rows.map(_.map(many))))
      case B.Lst(items) => Vector(B.Lst(items.map(many)))
    }

  private def texts(blocks: Vector[B]): Int =
    blocks.map {
      case B.P(_)       => 1
      case B.Tab(rows)  => rows.flatten.map(_.length).sum
      case B.Lst(items) => items.map(_.length).sum
    }.sum

  private def mutate(blocks: Vector[B], random: Random): Vector[B] =
    val edited = change(blocks, random).map {
      case B.P(value) if value.runs.isEmpty => B.P(plain(""))
      case other                            => other
    }
    if edited.isEmpty then Vector(B.P(plain(""))) else separated(edited)

  // Two lists side by side are one to the editor: touched, its normalization joins them.
  private def separated(blocks: Vector[B]): Vector[B] =
    blocks.headOption.toVector ++ blocks
      .sliding(2)
      .collect {
        case Vector(B.Lst(_), second: B.Lst) => Vector(B.P(plain("Zwischen")), second)
        case Vector(_, second)               => Vector(second)
      }
      .flatten

  private def change(blocks: Vector[B], random: Random): Vector[B] =
    random.nextInt(10) match
      case 0 | 1 | 2 =>
        editAt(blocks, random.nextInt(texts(blocks)), value => Vector(edit(value, random)))
      case 3 =>
        // A text split in two at a run.
        editAt(
          blocks,
          random.nextInt(texts(blocks)),
          value =>
            val at = random.nextInt(value.runs.length + 1)
            Vector(
              value.copy(runs = value.runs.take(at)),
              plain("").copy(runs = value.runs.drop(at))
            ).map(part =>
              if part.runs.isEmpty then part.copy(runs = Vector(("", Set.empty))) else part
            )
        )
      case 4 =>
        // Two paragraphs of the body joined.
        val pairs = blocks.indices
          .dropRight(1)
          .filter(i => blocks(i).isInstanceOf[B.P] && blocks(i + 1).isInstanceOf[B.P])
        if pairs.isEmpty then blocks
        else
          val at                        = pairs(random.nextInt(pairs.length))
          val (B.P(first), B.P(second)) = (blocks(at), blocks(at + 1)): @unchecked
          blocks.patch(at, Vector(B.P(first.copy(runs = first.runs ++ second.runs))), 2)
      case 5 => blocks.patch(random.nextInt(blocks.length + 1), Vector(block(random)), 0)
      case 6 =>
        if blocks.length > 1 then blocks.patch(random.nextInt(blocks.length), Vector.empty, 1)
        else blocks
      case 7 => editAt(blocks, random.nextInt(texts(blocks)), value => Vector(value, text(random)))
      case 8 => editAt(blocks, random.nextInt(texts(blocks)), _ => Vector.empty)
      case _ =>
        blocks.map {
          case B.Tab(rows) if random.nextBoolean() =>
            if rows.length > 1 && random.nextBoolean() then
              B.Tab(rows.patch(random.nextInt(rows.length), Vector.empty, 1))
            else
              B.Tab(
                rows.patch(
                  random.nextInt(rows.length + 1),
                  Vector(Vector.fill(2)(Vector(text(random)))),
                  0
                )
              )
          case B.Lst(items) if random.nextBoolean() =>
            if items.length > 1 && random.nextBoolean() then
              B.Lst(items.patch(random.nextInt(items.length), Vector.empty, 1))
            else
              B.Lst(items.patch(random.nextInt(items.length + 1), Vector(Vector(text(random))), 0))
          case other => other
        }

  "Comparing random documents" should "give the revised one on accepting and the original on rejecting" in {
    (1 to 300).foreach { seed =>
      val random   = new Random(seed)
      val original = separated(Vector.fill(2 + random.nextInt(6))(block(random)))
      var revised  = original
      (0 until 1 + random.nextInt(4)).foreach(_ => revised = mutate(revised, random))
      val compared = compare(original, revised)
      assertBoth(compared, s"seed $seed")
      compared.comparison.untracked shouldBe empty
    }
  }

  it should "give the same in reverse, and nothing between a document and itself" in {
    (301 to 400).foreach { seed =>
      val random   = new Random(seed)
      val original = separated(Vector.fill(2 + random.nextInt(6))(block(random)))
      var revised  = original
      (0 until 1 + random.nextInt(4)).foreach(_ => revised = mutate(revised, random))
      assertBoth(compare(revised, original), s"seed $seed")
      changes(compare(original, original).document) shouldBe empty
    }
  }
