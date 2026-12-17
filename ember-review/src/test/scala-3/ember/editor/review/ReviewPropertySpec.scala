package ember.editor.review

import ember.editor.clipboard.{ClipboardCommands, DocumentFragment}
import ember.editor.core.*
import ember.editor.richtext.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.util.Random

import ReviewTesting.*

/** The acceptance properties of WL8 (docs/WORD-LEVEL-PLAN.md, section 8): over random sequences of
  * edits, accepting every change of the tracked document gives what editing without tracking gives,
  * rejecting every change gives the original, undoing every edit gives the original back, and the
  * final and original views read right after each step.
  */
final class ReviewPropertySpec extends AnyFlatSpec with Matchers:

  private enum Op:
    case Type(at: Int, text: String)
    case Enter(at: Int)
    case Back(at: Int)
    case Forward(at: Int)
    case Cut(from: Int, to: Int)
    case Replace(from: Int, to: Int, text: String)
    case Split(from: Int, to: Int)
    case Paste(from: Int, to: Int, at: Int, over: Int)

  private val start = Vector("Ein erster Satz.", "", "Noch einer, länger.", "Ende")

  private def op(random: Random, size: Int): Op =
    val at   = random.nextInt(size)
    def span =
      val other = random.nextInt(size)
      if other == at then (at, math.min(at + 1, size - 1))
      else (math.min(at, other), math.max(at, other))
    def word = random.shuffle(Vector("x", "yz", " ", "ab c")).head
    random.nextInt(11) match
      case 0 | 1 => Op.Type(at, word)
      case 2     => Op.Enter(at)
      case 3 | 4 => Op.Back(at)
      case 5     => Op.Forward(at)
      case 6     => span match { case (from, to) => Op.Cut(from, to) }
      case 7     => span match { case (from, to) => Op.Replace(from, to, word) }
      case 8     => span match { case (from, to) => Op.Split(from, to) }
      case _     =>
        span match
          case (from, to) =>
            val target = random.nextInt(size)
            Op.Paste(from, to, target, math.min(size - 1, target + random.nextInt(3)))

  /** Puts the selection where the op says, in units of the final view, and runs it. */
  private def run(session: EditorSession, op: Op): Unit =
    val spots                       = units(session.document)
    def point(index: Int)           = spots(index).at
    def caretAt(index: Int)         = select(session, RangeSelection.caret(point(index)))
    def rangeOf(from: Int, to: Int) = select(session, RangeSelection(point(from), point(to)))
    op match
      case Op.Type(at, text) =>
        caretAt(at)
        exec(session, RichText.InsertText, text)
      case Op.Enter(at) =>
        caretAt(at)
        exec(session, RichText.InsertParagraph)
      case Op.Back(at) =>
        caretAt(at)
        exec(session, RichText.DeleteBackward)
      case Op.Forward(at) =>
        caretAt(at)
        exec(session, RichText.DeleteForward)
      case Op.Cut(from, to) =>
        rangeOf(from, to)
        exec(session, RichText.DeleteBackward)
      case Op.Replace(from, to, text) =>
        rangeOf(from, to)
        exec(session, RichText.InsertText, text)
      case Op.Split(from, to) =>
        rangeOf(from, to)
        exec(session, RichText.InsertParagraph)
      case Op.Paste(from, to, at, over) =>
        rangeOf(from, to)
        val fragment = DocumentFragment
          .extract(session.document, session.selection.get)
          .fold(error => fail(error.message), identity)
        if over == at then caretAt(at) else rangeOf(at, over)
        exec(session, ClipboardCommands.Paste, fragment)

  "Random edits with tracking on" should "accept to the untracked result and reject to the original" in {
    (0 until 300).foreach { seed =>
      val random   = new Random(seed)
      val original = open(start, tracking = false)
      val plain    = open(start, tracking = false)
      val accepted = open(start, tracking = true)
      val rejected = open(start, tracking = true)
      val undone   = open(start, tracking = true)
      val initial  = undone.session.document
      val ops      = Vector.newBuilder[Op]
      val origin   = text(original.session.document)
      (0 until 1 + random.nextInt(10)).foreach { _ =>
        val next = op(random, units(plain.session.document).size)
        ops += next
        def trail = ops.result().mkString(s"seed $seed: ", ", ", "")
        withClue(trail) {
          run(plain.session, next)
          run(accepted.session, next)
          run(rejected.session, next)
          run(undone.session, next)
          val tracked = accepted.session.document
          withClue(shape(tracked).mkString("\n", "\n", "\n")) {
            text(tracked) shouldBe text(plain.session.document)
            text(tracked, accepted = false) shouldBe origin
          }
        }
      }
      withClue(
        ops.result().mkString(s"seed $seed: ", ", ", "") + shape(accepted.session.document)
          .mkString("\n", "\n", "\n")
      ) {
        exec(accepted.session, ReviewCommands.AcceptAll)
        exec(rejected.session, ReviewCommands.RejectAll)
        shape(accepted.session.document) shouldBe shape(plain.session.document)
        shape(rejected.session.document) shouldBe shape(original.session.document)
        undoAll(undone)
        undone.session.document.inDocumentOrder.toVector shouldBe initial.inDocumentOrder.toVector
      }
    }
  }
