package ember.editor.standard.stories

import ember.editor.core.*
import ember.editor.richtext.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.util.Random

/** Random editing through the rich-text commands over a document with a head, a header and notes
  * (docs/WORD-LEVEL-PLAN.md, 5.2.1).
  *
  * The operations are judged by `HeadOperationModelSpec`. This suite judges what sits on top of
  * them: the commands whose text walks moved onto [[Flow]], in sessions, with the transforms and
  * the commit-time validation that real editing has. After every step:
  *
  *   1. [[Document.build]] validates the whole document from scratch, head and stories included.
  *   1. The head is the head, and the sheet under it is untouched: no command reaches it.
  *   1. A range selection has both ends in one story.
  *   1. A command changed nothing outside the story its selection was in, and inside the stories
  *      nested in that one it changed nothing either: a note goes or moves as a whole, or stays as
  *      it is.
  *
  * Selections are set the way a view would set them: inside one story.
  */
final class StoryCommandModelSpec extends AnyFlatSpec with Matchers:

  private val head  = StorySession.head
  private val sheet = NodeId("sheet")

  private enum Step:
    case Select(selection: RangeSelection)
    case Command(name: String, run: EditorSession => Either[UpdateError, DispatchOutcome])
    case History(name: String, run: StorySession => Either[UpdateError, Boolean])

  private def storyTops(document: Document): Vector[NodeId] = Flow.stories(document)

  private def textOf(document: Document, run: NodeId): String =
    document.node(run).collect { case text: TextNode => text.text }.getOrElse("")

  private def pointIn(random: Random, document: Document, run: NodeId): Point =
    val text   = textOf(document, run)
    val offset = random.nextInt(text.length + 1)
    Point.textBefore(run, if Point.splitsSurrogatePair(text, offset) then offset - 1 else offset)

  /** A caret or a range inside one story, sometimes with the boundaries between the story's blocks
    * as its ends, as a native "select all" has them.
    */
  private def selection(random: Random, document: Document): Option[RangeSelection] =
    val tops  = storyTops(document)
    val story = tops(random.nextInt(tops.length))
    val runs  = Flow.runs(document, story).toVector
    if runs.isEmpty then None
    else
      def somewhere(): Point = pointIn(random, document, runs(random.nextInt(runs.length)))
      random.nextInt(10) match
        case 0 | 1 | 2 | 3 => Some(RangeSelection.caret(somewhere()))
        case 4             =>
          // The start or the end of a run: where atoms and notes are neighbours.
          val run = runs(random.nextInt(runs.length))
          val at  = if random.nextBoolean() then 0 else textOf(document, run).length
          Some(RangeSelection.caret(Point.textBefore(run, at)))
        case 5 =>
          val count = document.childrenOf(story).length
          val from  = random.nextInt(count + 1)
          val to    = random.nextInt(count + 1)
          Some(RangeSelection(Point.childrenBefore(story, from), Point.childrenBefore(story, to)))
        case _ => Some(RangeSelection(somewhere(), somewhere()))

  private val typed = Vector("x", "ab ", "ß", "😀", " ", "Wort")
  private val marks = Vector(StandardMarks.Strong, StandardMarks.Emphasis, StandardMarks.InlineCode)

  private def choose(random: Random, document: Document): Option[Step] =
    def command[A](name: String, editorCommand: EditorCommand[A], payload: A): Option[Step] =
      Some(Step.Command(name, _.dispatch(editorCommand, payload)))

    random.nextInt(28) match
      case 0 | 1 | 2 | 3 | 4 | 5 | 6 => selection(random, document).map(Step.Select(_))
      case 7 | 8 | 9 | 10            =>
        command("type", RichText.InsertText, typed(random.nextInt(typed.length)))
      case 11 | 12 | 13 => command("backspace", RichText.DeleteBackward, ())
      case 14 | 15 | 16 => command("delete", RichText.DeleteForward, ())
      case 17 | 18      => command("enter", RichText.InsertParagraph, ())
      case 19 | 20      => command("mark", RichText.ToggleMark, marks(random.nextInt(marks.length)))
      case 21           =>
        val level = if random.nextBoolean() then Some(HeadingLevel.H2) else None
        command("heading", RichText.SetHeading, level)
      case 22 => command("quote", RichText.Quote, ())
      case 23 => command("unquote", RichText.Unquote, ())
      case 24 =>
        val kind = if random.nextBoolean() then BreakKind.Soft else BreakKind.Hard
        command("break", RichText.InsertBreak, kind)
      case 25 => command("note", StoryExtension.InsertNote, ())
      case 26 => Some(Step.History("undo", _.history.undo()))
      case _  => Some(Step.History("redo", _.history.redo()))

  /** A selection with what its ends stand on, for the clue of a refusal. */
  private def describe(document: Document, selection: Selection): String =
    def at(point: Point): String =
      val owner = document.node(point.owner).fold("?")(_.getClass.getSimpleName)
      val above =
        document.ancestorsOf(point.owner).flatMap(document.node).map(_.getClass.getSimpleName)
      s"$owner@${point.offset} under ${above.mkString("/")}"
    selection match
      case range: RangeSelection if range.isCollapsed => s"caret ${at(range.focus)}"
      case range: RangeSelection => s"range ${at(range.anchor)} .. ${at(range.focus)}"
      case other                 => other.toString

  /** Whether a node hangs under `top`, or is it. */
  private def within(document: Document, node: NodeId, top: NodeId): Boolean =
    node == top || document.ancestorsOf(node).contains(top)

  private def subtree(document: Document, top: NodeId): Vector[EditorNode] =
    document.subtreeOf(top).flatMap(document.node).toVector

  /** The story tops that are part of `story`'s flow: the notes anchored in it. */
  private def nestedStories(document: Document, story: NodeId): Vector[NodeId] =
    Flow
      .nodes(document, story)
      .filter(node => document.node(node).exists(_.isInstanceOf[StoryNode]))
      .toVector

  "Random editing over a head, a header and notes" should
    "keep the document valid, the head in place and every range in one story" in {
      val random   = new Random(20261215L)
      var commands = Map.empty[String, Int]
      var refused  = Map.empty[String, Int]
      var reasons  = Vector.empty[String]
      var inNotes  = 0
      var inHeader = 0
      var ranges   = 0

      (1 to 30).foreach { round =>
        val stories = new StorySession()
        val session = stories.session
        val schema  = stories.schema
        val root    = session.document.rootId
        val pinned  = subtree(session.document, sheet)

        (1 to 120).foreach { step =>
          choose(random, session.document).foreach { chosen =>
            val before = session.state
            val name   = chosen match
              case Step.Select(_)        => "select"
              case Step.Command(name, _) => name
              case Step.History(name, _) => name
            val clue = s"round $round, step $step, $name on ${before.selection}: "

            val commit: Option[Commit] = chosen match
              case Step.Select(selection) =>
                session.update(_.select(selection): Unit) match
                  case Right(commit) => Some(commit)
                  case Left(error)   => fail(clue + error.render)
              case Step.Command(_, run) =>
                run(session) match
                  case Right(outcome) => Some(outcome.commit)
                  case Left(error)    =>
                    // A refused command leaves the session exactly as it was. Which commands may
                    // refuse at all is settled at the end.
                    withClue(clue + s"refused with ${error.render}: ") {
                      (session.state eq before) shouldBe true
                    }
                    refused = refused.updated(name, refused.getOrElse(name, 0) + 1)
                    reasons :+= s"$name on ${before.selection.fold("nothing")(describe(before.document, _))}: ${error.render}"
                    None
              case Step.History(_, run) =>
                run(stories) match
                  case Right(_)    => None
                  case Left(error) => fail(clue + error.render)

            commands = commands.updated(name, commands.getOrElse(name, 0) + 1)
            val after = session.document

            withClue(clue + "full validation: ") {
              Document.build(schema, root, after.nodes.toVector, after.headId) match
                case Left(violations) => fail(violations.map(_.render).mkString("\n"))
                case Right(rebuilt)   => rebuilt shouldBe after
            }

            withClue(clue + "the head: ") {
              after.headId shouldBe Some(head)
              after.node(head).exists(_.isInstanceOf[HeadNode]) shouldBe true
              subtree(after, sheet) shouldBe pinned
              (after.subtreeOf(root).toSet intersect after.subtreeOf(head).toSet) shouldBe empty
            }

            withClue(clue + "every story has a block, every block a run: ") {
              Flow.stories(after).foreach { story =>
                after.childrenOf(story) should not be empty
              }
              after.nodes
                .collect { case paragraph: ParagraphNode => paragraph.children }
                .foreach(_ should not be empty)
            }

            session.selection.foreach {
              case range: RangeSelection =>
                withClue(clue + s"selection $range: ") {
                  Vector(range.anchor, range.focus).flatMap(_.validateIn(after)) shouldBe empty
                  Flow.inOneStory(after, range) shouldBe true
                }
                if !range.isCollapsed then ranges += 1
                Flow.storyOfPoint(after, range.focus) match
                  case story if story == root                                        => ()
                  case story if after.node(story).exists(_.isInstanceOf[HeaderNode]) =>
                    inHeader += 1
                  case _ => inNotes += 1
              case other => fail(clue + s"unexpected selection $other")
            }

            // A command stays in the story it was given.
            (chosen, commit, before.selection) match
              case (Step.Command(_, _), Some(done), Some(range: RangeSelection)) =>
                val story = Flow.storyOfPoint(before.document, range.focus)
                withClue(clue + s"changes outside story ${story.value}: ") {
                  done.changes.changedNodes.filterNot { node =>
                    val home = if after.contains(node) then after else before.document
                    within(home, node, story)
                  } shouldBe empty
                }
                // Stories nested in that one go or move as a whole, or stay as they are.
                nestedStories(before.document, story).filter(after.contains).foreach { nested =>
                  withClue(clue + s"inside the nested story ${nested.value}: ") {
                    subtree(after, nested) shouldBe subtree(before.document, nested)
                  }
                }
              case _ => ()
          }
        }
      }

      info(
        s"steps: ${commands.toVector.sortBy(_._1).map((name, count) => s"$name $count").mkString(", ")}; " +
          s"selection in a note after $inNotes steps, in the header after $inHeader, a range after $ranges"
      )
      // No command is refused. Before the two repairs of F-WL1-6 four were, each on a selection
      // whose focus was a boundary between the blocks of a story (see the findings).
      withClue(s"refused: $refused:\n${reasons.distinct.take(40).mkString("\n")}\n") {
        refused shouldBe empty
      }
      info(s"refused and left unchanged: ${refused.toVector.sorted.mkString(", ")}")
      reasons.distinct.foreach(reason => info(s"refused: $reason"))
      commands.values.sum should be > 3000
      inNotes should be > 200
      inHeader should be > 100
    }
