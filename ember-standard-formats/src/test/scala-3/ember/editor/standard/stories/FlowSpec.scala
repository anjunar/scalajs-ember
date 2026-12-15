package ember.editor.standard.stories

import ember.editor.core.*
import ember.editor.richtext.*
import ember.editor.table.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.util.Random

/** [[Flow]] against its definition (docs/WORD-LEVEL-PLAN.md, 5.2.1).
  *
  * First on the sample document, with the expected answers written out. Then on generated
  * documents, against a reference that is written the obvious way: the flow of a story is its
  * subtree in document order without the inside of opaque elements, by recursion, and "before" and
  * "after" are what `comparePoints` says. `Flow` walks siblings and parents instead; the two must
  * agree on every run, every neighbour and every child boundary.
  */
final class FlowSpec extends AnyFlatSpec with Matchers:

  private def id(value: String): NodeId = NodeId(value)

  private val sample: Document = new StorySession().document
  private val root             = StorySession.root
  private val head             = StorySession.head

  private def texts(document: Document, runs: IterableOnce[NodeId]): Vector[String] =
    runs.iterator.flatMap(document.node).collect { case run: TextNode => run.text }.toVector

  // ---------------------------------------------------------------------------------------
  // The sample
  // ---------------------------------------------------------------------------------------

  "The stories of the sample" should "be the body, its two notes and the header" in {
    Flow.stories(sample) shouldBe Vector(root, id("n1"), id("n2"), id("header"))
  }

  "The story of a node" should "be the nearest story above it, or the top of its tree" in {
    Flow.storyOf(sample, id("a")) shouldBe root
    Flow.storyOf(sample, id("p3")) shouldBe root
    Flow.storyOf(sample, root) shouldBe root
    // A note is a unit of the story around it, and the top of its own.
    Flow.storyOf(sample, id("n1")) shouldBe root
    Flow.storyOf(sample, id("n1a")) shouldBe id("n1")
    Flow.storyOf(sample, id("n1b-t")) shouldBe id("n1")
    Flow.storyOf(sample, id("hp-t")) shouldBe id("header")
    Flow.storyOf(sample, id("header")) shouldBe head
    Flow.storyOf(sample, id("e1")) shouldBe head

    Flow.sameStory(sample, id("a"), id("p3-t")) shouldBe true
    Flow.sameStory(sample, id("a"), id("n1a-t")) shouldBe false
    Flow.sameStory(sample, id("n1a-t"), id("n1b-t")) shouldBe true
    Flow.sameStory(sample, id("n1a-t"), id("n2a-t")) shouldBe false
    Flow.sameStory(sample, id("p3-t"), id("hp-t")) shouldBe false
  }

  "The runs of a story" should "leave out the text of the notes in it" in {
    texts(sample, Flow.runs(sample, root)) shouldBe
      Vector("Titel", "Erster Satz", " und weiter.", "Zweiter ", "Absatz", "Dritter Absatz.")
    texts(sample, Flow.runs(sample, id("n1"))) shouldBe
      Vector("Erste Fussnote, erster Absatz.", "Zweiter Absatz der Fussnote.")
    texts(sample, Flow.runs(sample, id("header"))) shouldBe Vector("Kopfzeile")
    Flow.runs(sample, id("sheet")).toVector shouldBe empty
    // The head's own story holds no text: the header is a story of its own, not part of it.
    Flow.runs(sample, head).toVector shouldBe empty
    Flow.nodes(sample, head).toVector shouldBe
      Vector(id("sheet"), id("e1"), id("e2"), id("header"))
  }

  "The runs after a top" should "be the runs of its story, and those after a story's top the ones behind it" in {
    Flow.runsAfter(sample, root).toVector shouldBe Flow.runs(sample, root).toVector
    Flow.runsAfter(sample, head).toVector shouldBe empty
    // A note is one unit of its paragraph: what comes after it is the rest of the body.
    texts(sample, Flow.runsAfter(sample, id("n1"))) shouldBe
      Vector(" und weiter.", "Zweiter ", "Absatz", "Dritter Absatz.")
    Flow.runsAfter(sample, id("header")).toVector shouldBe empty
  }

  "The blocks of a story" should "be the blocks that hold its text" in {
    Flow.blocks(sample, root).toVector shouldBe Vector(id("h"), id("p1"), id("p2"), id("p3"))
    Flow.blocks(sample, id("n1")).toVector shouldBe Vector(id("n1a"), id("n1b"))
    Flow.blocks(sample, id("header")).toVector shouldBe Vector(id("hp"))
  }

  "A neighbouring run" should "be found past a note and never inside or outside one" in {
    // "Erster Satz" · note · " und weiter."
    Flow.nextRun(sample, id("a")) shouldBe Some(id("b"))
    Flow.previousRun(sample, id("b")) shouldBe Some(id("a"))
    // The note at the end of the second paragraph is passed on the way to the third.
    Flow.nextRun(sample, id("d")) shouldBe Some(id("p3-t"))
    Flow.previousRun(sample, id("p3-t")) shouldBe Some(id("d"))
    // Inside a note the walk ends where the note ends.
    Flow.previousRun(sample, id("n1a-t")) shouldBe None
    Flow.nextRun(sample, id("n1a-t")) shouldBe Some(id("n1b-t"))
    Flow.nextRun(sample, id("n1b-t")) shouldBe None
    // And at the ends of the body and of the header.
    Flow.previousRun(sample, id("h-t")) shouldBe None
    Flow.nextRun(sample, id("p3-t")) shouldBe None
    Flow.previousRun(sample, id("hp-t")) shouldBe None
    Flow.nextRun(sample, id("hp-t")) shouldBe None
  }

  "The runs between two runs" should "be the stretch of one story, and nothing across stories" in {
    texts(sample, Flow.runsBetween(sample, id("a"), id("p3-t"))) shouldBe
      Vector("Erster Satz", " und weiter.", "Zweiter ", "Absatz", "Dritter Absatz.")
    Flow.runsBetween(sample, id("a"), id("a")) shouldBe Vector(id("a"))
    Flow.runsBetween(sample, id("p3-t"), id("a")) shouldBe empty
    Flow.runsBetween(sample, id("a"), id("n1a-t")) shouldBe empty
    Flow.runsBetween(sample, id("n1a-t"), id("b")) shouldBe empty
  }

  "The caret positions of a story" should "be its first and its last" in {
    Flow.firstCaret(sample, root) shouldBe Some(Point.textBefore(id("h-t"), 0))
    Flow.lastCaret(sample, root) shouldBe Some(Point.textBefore(id("p3-t"), 15))
    Flow.firstCaret(sample, id("n1")) shouldBe Some(Point.textBefore(id("n1a-t"), 0))
    Flow.lastCaret(sample, id("n1")) shouldBe Some(Point.textBefore(id("n1b-t"), 28))
    Flow.firstCaret(sample, id("header")) shouldBe Some(Point.textBefore(id("hp-t"), 0))
    Flow.firstCaret(sample, id("gone")) shouldBe None
    // The second paragraph ends with a note: its last run is the one before it.
    Flow.lastRunIn(sample, id("p2")) shouldBe Some(id("d"))
    Flow.firstRunIn(sample, id("n2")) shouldBe Some(id("n2a-t"))
  }

  "A run at a child boundary" should "be looked for in the boundary's own story" in {
    Flow.runAtOrAfter(sample, Point.childrenBefore(root, 0)) shouldBe Some(id("h-t"))
    Flow.runAtOrAfter(sample, Point.childrenBefore(root, 4)) shouldBe None
    Flow.runAtOrBefore(sample, Point.childrenBefore(root, 0)) shouldBe None
    Flow.runAtOrBefore(sample, Point.childrenBefore(root, 4)) shouldBe Some(id("p3-t"))
    // Behind "Absatz" in the second paragraph stands only the note: the next run is in the third.
    Flow.runAtOrAfter(sample, Point.childrenBefore(id("p2"), 2)) shouldBe Some(id("p3-t"))
    Flow.runAtOrBefore(sample, Point.childrenBefore(id("p1"), 2)) shouldBe Some(id("a"))
    // A boundary inside a note never leads out of it.
    Flow.runAtOrAfter(sample, Point.childrenBefore(id("n1"), 2)) shouldBe None
    Flow.runAtOrBefore(sample, Point.childrenBefore(id("n1"), 0)) shouldBe None
    Flow.runAtOrAfter(sample, Point.childrenBefore(id("n1"), 1)) shouldBe Some(id("n1b-t"))
  }

  "A range" should "lie in one story or not" in {
    def range(from: Point, to: Point) = RangeSelection(from, to)
    val inBody                        = Point.textBefore(id("a"), 2)
    val inNote                        = Point.textBefore(id("n1a-t"), 2)
    val inHeader                      = Point.textBefore(id("hp-t"), 2)

    Flow.inOneStory(sample, range(inBody, Point.textBefore(id("p3-t"), 1))) shouldBe true
    Flow.inOneStory(sample, range(inBody, inNote)) shouldBe false
    Flow.inOneStory(sample, range(inNote, Point.textBefore(id("n1b-t"), 1))) shouldBe true
    Flow.inOneStory(sample, range(inBody, inHeader)) shouldBe false
    Flow.inOneStory(sample, range(inNote, inNote)) shouldBe true
    // A boundary between a story's blocks belongs to that story.
    Flow.storyOfPoint(sample, Point.childrenBefore(id("n1"), 1)) shouldBe id("n1")
    Flow.storyOfPoint(sample, Point.childrenBefore(id("p1"), 1)) shouldBe root
    Flow.storyOfPoint(sample, Point.childrenBefore(root, 2)) shouldBe root
    Flow.storyOfPoint(sample, Point.childrenBefore(id("header"), 0)) shouldBe id("header")
    Flow.inOneStory(
      sample,
      range(Point.childrenBefore(root, 0), Point.childrenBefore(root, 4))
    ) shouldBe true
    Flow.inOneStory(
      sample,
      range(Point.childrenBefore(root, 0), Point.childrenBefore(id("n1"), 1))
    ) shouldBe false
  }

  // ---------------------------------------------------------------------------------------
  // Generated documents against the definition
  // ---------------------------------------------------------------------------------------

  private val generator = NodeIdGenerator.sequential("g")

  private val schema: Schema =
    ExtensionResolver
      .resolve(Vector(RichText(generator), TableExtension(generator), StoryExtension(generator)))
      .map(_.schema)
      .getOrElse(fail("extensions"))

  /** Paragraphs with runs and notes, quotes, 2x2 tables, notes with paragraphs and quotes, and a
    * header. A paragraph may consist of notes alone, and a run may be empty.
    */
  private def generate(random: Random): Document =
    val nodes                         = Vector.newBuilder[EditorNode]
    var counter                       = 0
    def fresh(prefix: String): NodeId =
      counter += 1
      NodeId(s"$prefix$counter")

    def run(): NodeId =
      val created = fresh("t")
      nodes += TextNode(created, if random.nextInt(8) == 0 then "" else s"w$counter ")
      created

    def paragraph(notes: Boolean): NodeId =
      val created = fresh("p")
      val inline  = Vector.fill(1 + random.nextInt(4)) {
        if notes && random.nextInt(4) == 0 then note() else run()
      }
      nodes += ParagraphNode(created, inline)
      created

    def note(): NodeId =
      val created = fresh("n")
      val blocks  = Vector.fill(1 + random.nextInt(2)) {
        if random.nextInt(4) == 0 then quote(notes = false) else paragraph(notes = false)
      }
      nodes += NoteNode(created, blocks)
      created

    def quote(notes: Boolean): NodeId =
      val created = fresh("q")
      nodes += QuoteNode(created, Vector.fill(1 + random.nextInt(2))(paragraph(notes)))
      created

    def table(notes: Boolean): NodeId =
      val created = fresh("tb")
      val rows    = Vector.fill(2) {
        val row   = fresh("r")
        val cells = Vector.fill(2) {
          val cell = fresh("c")
          nodes += TableCellNode(cell, Vector.fill(1 + random.nextInt(2))(paragraph(notes)))
          cell
        }
        nodes += TableRowNode(row, cells)
        row
      }
      nodes += TableNode(
        created,
        rows,
        header = false,
        Vector(ColumnAlignment.Default, ColumnAlignment.Default)
      )
      created

    def block(notes: Boolean): NodeId = random.nextInt(6) match
      case 0 => quote(notes)
      case 1 => table(notes)
      case _ => paragraph(notes)

    val body   = Vector.fill(3 + random.nextInt(6))(block(notes = true))
    val header = Vector.fill(1 + random.nextInt(2))(paragraph(notes = false))
    nodes += RootNode(root, body)
    nodes += HeadNode(head, Vector(id("header")))
    nodes += HeaderNode(id("header"), header)

    Document.build(schema, root, nodes.result(), Some(head)) match
      case Right(document)  => document
      case Left(violations) => fail(violations.map(_.render).mkString("; "))

  private def isOpaque(document: Document, node: NodeId): Boolean =
    document.node(node).exists(_.isInstanceOf[OpaqueElementNode])

  private def isStory(document: Document, node: NodeId): Boolean =
    document.node(node).exists(_.isInstanceOf[StoryNode])

  private def isRun(document: Document, node: NodeId): Boolean =
    document.node(node).exists(_.isInstanceOf[TextNode])

  /** The flow below `top` by the definition. Recursive on purpose. */
  private def flowOf(document: Document, top: NodeId): Vector[NodeId] =
    def walk(node: NodeId): Vector[NodeId] =
      node +: (if isOpaque(document, node) then Vector.empty
               else document.childrenOf(node).flatMap(walk))
    document.childrenOf(top).flatMap(walk)

  "Flow" should "agree with its definition on generated documents" in {
    val random   = new Random(20261215L)
    var runCount = 0
    var stories  = 0

    (1 to 60).foreach { round =>
      val document = generate(random)
      val expected = root +:
        (document.subtreeOf(root).drop(1) ++ document.subtreeOf(head).drop(1))
          .filter(isStory(document, _))
          .toVector

      withClue(s"round $round: ") {
        Flow.stories(document) shouldBe expected

        expected.foreach { story =>
          stories += 1
          val flow = flowOf(document, story)
          val runs = flow.filter(isRun(document, _))
          runCount += runs.length

          withClue(s"story ${story.value}: ") {
            Flow.nodes(document, story).toVector shouldBe flow
            Flow.runs(document, story).toVector shouldBe runs
            Flow.firstRunIn(document, story) shouldBe runs.headOption
            Flow.lastRunIn(document, story) shouldBe runs.lastOption
            Flow.blocks(document, story).toVector shouldBe
              runs.flatMap(run => Flow.blockOf(document, run)).distinct

            runs.zipWithIndex.foreach { (run, index) =>
              withClue(s"run ${run.value}: ") {
                Flow.storyOf(document, run) shouldBe story
                Flow.previousRun(document, run) shouldBe runs.lift(index - 1)
                Flow.nextRun(document, run) shouldBe runs.lift(index + 1)
                Flow.runsAfter(document, run).toVector shouldBe runs.drop(index + 1)
                Flow.runsBefore(document, run).toVector shouldBe runs.take(index).reverse
              }
            }

            if runs.nonEmpty then
              (1 to 12).foreach { _ =>
                val from = random.nextInt(runs.length)
                val to   = random.nextInt(runs.length)
                Flow.runsBetween(document, runs(from), runs(to)) shouldBe
                  (if from <= to then runs.slice(from, to + 1) else Vector.empty)
              }

            // Every boundary between the children of an element of this story's flow.
            val elements = story +: flow.filter(node =>
              !isOpaque(document, node) && document.node(node).exists(_.isInstanceOf[ElementNode])
            )
            elements.foreach { parent =>
              (0 to document.childrenOf(parent).length).foreach { offset =>
                val point = Point.childrenBefore(parent, offset)
                withClue(s"boundary ${parent.value}/$offset: ") {
                  Flow.storyOfPoint(document, point) shouldBe story
                  Flow.runAtOrAfter(document, point) shouldBe
                    runs.find(run => document.comparePoints(point, Point.textBefore(run, 0)) < 0)
                  Flow.runAtOrBefore(document, point) shouldBe
                    runs.findLast(run =>
                      document.comparePoints(Point.textBefore(run, 0), point) < 0
                    )
                }
              }
            }
          }
        }

        // No stretch of runs reaches from one story into another.
        val all = expected.map(story => flowOf(document, story).filter(isRun(document, _)))
        for
          left  <- all.flatMap(_.headOption)
          right <- all.flatMap(_.lastOption)
          if Flow.storyOf(document, left) != Flow.storyOf(document, right)
        do Flow.runsBetween(document, left, right) shouldBe empty
      }
    }

    info(s"$stories stories and $runCount runs compared")
    stories should be > 150
  }

  /** The order of two points as the core defines it: the tree, the way of child positions from the
    * tree's top, the offset; of two addresses that agree as far as the shorter goes, the shorter
    * comes first.
    */
  private def byAddress(document: Document, left: Point, right: Point): Int =
    def address(point: Point): Vector[Int] =
      val tree = if document.headId.contains(document.topOf(point.owner)) then 1 else 0
      (tree +: document.pathIndices(point.owner)) :+ point.offset
    val (a, b) = (address(left), address(right))
    a.zip(b).collectFirst { case (x, y) if x != y => x - y }.getOrElse(a.length - b.length)

  "comparePoints" should "order any two points as their addresses do, in both trees" in {
    val random = new Random(20261215L)
    var pairs  = 0

    (1 to 40).foreach { round =>
      val document = generate(random)
      val points   = document.nodes.toVector.sortBy(_.id).flatMap {
        case run: TextNode =>
          Vector(Point.textBefore(run.id, 0), Point.textAfter(run.id, run.text.length))
        case element: ElementNode =>
          (0 to element.children.length).map(Point.childrenBefore(element.id, _))
        case _ => Vector.empty
      }

      (1 to 800).foreach { _ =>
        val left  = points(random.nextInt(points.length))
        val right = points(random.nextInt(points.length))
        pairs += 1
        withClue(s"round $round, $left and $right: ") {
          math.signum(document.comparePoints(left, right)) shouldBe
            math.signum(byAddress(document, left, right))
          math.signum(document.comparePoints(right, left)) shouldBe
            -math.signum(document.comparePoints(left, right))
        }
      }
    }

    info(s"$pairs pairs of points compared")
  }
