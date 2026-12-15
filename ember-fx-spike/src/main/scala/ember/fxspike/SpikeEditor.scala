package ember.fxspike

import ember.editor.browser.*
import ember.editor.core.*
import ember.editor.history.{History, HistoryCommands, HistoryConfig}
import ember.editor.richtext.*

/** Ember's side of the spike: the rich-text profile with history, a generated document, and the
  * intent bindings.
  *
  * The bindings are `ember-input`'s types on the JVM: the same `InputIntent` the browser reads from
  * `beforeinput`, here read from JavaFX key events, and answered by the same commands as
  * `ember-browser-support`'s `RichTextBindings` and `HistoryBindings` (FX4 will share those
  * themselves, see appendix E).
  */
final class SpikeEditor(paragraphs: Int):

  val generator: NodeIdGenerator = NodeIdGenerator.sequential("n")
  val history: History           = new History(HistoryConfig.default)

  private val resolved: ResolvedExtensions =
    ExtensionResolver.resolve(Vector(RichText(generator), history)) match
      case Right(value) => value
      case Left(errors) => sys.error(errors.map(_.render).mkString("; "))

  private val t0       = System.nanoTime()
  private val document = SpikeDocument.generate(resolved.schema, generator, paragraphs)
  private val t1       = System.nanoTime()

  val session: EditorSession =
    EditorSession.create(document, resolved, resolved.sessionConfig()) match
      case Right(value) => value
      case Left(errors) => sys.error(errors.map(_.render).mkString("; "))

  private val t2 = System.nanoTime()

  RichText
    .caretAtStart(session.document)
    .foreach(caret => session.update(_.select(caret): Unit): Unit)

  /** How long the model took to build, for the startup line of `--bench`. */
  val timings: Vector[(String, Long)] =
    Vector("generate document" -> (t1 - t0), "create session" -> (t2 - t1))

  val bindings: InputBindings =
    InputBindings.of(
      {
        case InputIntent.InsertText(text) =>
          session => session.dispatch(RichText.InsertText, text)
        case InputIntent.InsertParagraph =>
          session => session.dispatch(RichText.InsertParagraph)
        case InputIntent
              .Delete(Direction.Backward, Granularity.Character | Granularity.Selection) =>
          session => session.dispatch(RichText.DeleteBackward)
        case InputIntent.Delete(Direction.Forward, Granularity.Character | Granularity.Selection) =>
          session => session.dispatch(RichText.DeleteForward)
      },
      {
        case InputIntent.Format(NativeFormat.Bold) =>
          session => session.dispatch(RichText.ToggleMark, StandardMarks.Strong)
        case InputIntent.Format(NativeFormat.Italic) =>
          session => session.dispatch(RichText.ToggleMark, StandardMarks.Emphasis)
      },
      {
        case InputIntent.History(HistoryDirection.Undo) =>
          session => session.dispatch(HistoryCommands.Undo)
        case InputIntent.History(HistoryDirection.Redo) =>
          session => session.dispatch(HistoryCommands.Redo)
      }
    )

  /** Runs an intent; `false` when nothing answers it or the command refuses. */
  def perform(intent: InputIntent): Boolean =
    bindings.resolve(intent).exists(run => run(session).isRight)

  def select(anchor: Point, focus: Point): Unit =
    session.update(_.select(RangeSelection(anchor, focus)): Unit): Unit

/** A document of `count` paragraphs of German prose, with some strong and emphasised runs. */
object SpikeDocument:

  private val words = Vector(
    "Ember",
    "schreibt",
    "jeden",
    "Absatz",
    "in",
    "einen",
    "eigenen",
    "Textfluss",
    "und",
    "jede",
    "Auszeichnung",
    "als",
    "Lauf",
    "der",
    "Cursor",
    "steht",
    "zwischen",
    "zwei",
    "Zeichen",
    "wo",
    "die",
    "Eingabe",
    "ankommt",
    "Größe",
    "Überschrift",
    "Straße",
    "Äpfel",
    "über",
    "für",
    "mit",
    "Dokument",
    "Sitzung",
    "Befehl",
    "Auswahl",
    "Zeile",
    "Fenster",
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
    "zusammen"
  )

  def generate(schema: Schema, generator: NodeIdGenerator, count: Int): Document =
    val random                   = new scala.util.Random(42)
    val nodes                    = Vector.newBuilder[EditorNode]
    def next(): NodeId           = generator.next(_ => false)
    val root                     = next()
    def sentence(n: Int): String =
      Vector.fill(n)(words(random.nextInt(words.length))).mkString(" ")
    val blocks = Vector.tabulate(count) { index =>
      val block = next()
      val runs  = 1 + random.nextInt(4)
      val texts = Vector.tabulate(runs) { run =>
        val text   = next()
        val length = 6 + random.nextInt(24)
        val body   = sentence(length) + (if run == runs - 1 then "." else " ")
        val marks  = run % 3 match
          case 1 => MarkSet.of(StandardMarks.Strong)
          case 2 => MarkSet.of(StandardMarks.Emphasis)
          case _ => MarkSet.empty
        nodes += TextNode(text, if run == 0 then s"${index + 1}. $body" else body, marks)
        text
      }
      nodes += ParagraphNode(block, texts)
      block
    }
    nodes += RootNode(root, blocks)
    Document.unsafe(schema, root, nodes.result())
