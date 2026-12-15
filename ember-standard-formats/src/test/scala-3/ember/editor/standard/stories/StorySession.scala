package ember.editor.standard.stories

import ember.editor.core.*
import ember.editor.history.{History, HistoryConfig}
import ember.editor.richtext.*

/** A test session: the rich-text profile, history and [[StoryExtension]] over a document with a
  * head.
  */
final class StorySession(build: (Schema, NodeIdGenerator) => Document = StorySession.sample):

  val generator: NodeIdGenerator = NodeIdGenerator.sequential("g")
  val history: History           = new History(HistoryConfig.default)

  val resolved: ResolvedExtensions =
    ExtensionResolver.resolve(Vector(RichText(generator), history, StoryExtension(generator))) match
      case Right(value) => value
      case Left(errors) => sys.error(errors.map(_.render).mkString("; "))

  val schema: Schema = resolved.schema

  val session: EditorSession =
    EditorSession.create(build(schema, generator), resolved, resolved.sessionConfig()) match
      case Right(value) => value
      case Left(errors) => sys.error(errors.map(_.render).mkString("; "))

  def document: Document = session.document

object StorySession:

  private def id(value: String): NodeId = NodeId(value)

  /** The nodes of the sample, body first, and the ids of its root and its head.
    *
    * {{{
    * head ── sheet ── entry "Normal", entry "Heading1"
    *      └─ header ── hp ── "Kopfzeile"
    * root ── h   (H1)  "Titel"
    *      ├─ p1  "Erster Satz" · note n1 · " und weiter."
    *      │                      n1 ── n1a ── "Erste Fussnote, erster Absatz."
    *      │                         └─ n1b ── "Zweiter Absatz der Fussnote."
    *      ├─ p2  "Zweiter " · "Absatz" (strong) · note n2
    *      │                                       n2 ── n2a ── "Zweite Fussnote."
    *      └─ p3  "Dritter Absatz."
    * }}}
    */
  val sampleNodes: Vector[EditorNode] =
    def paragraph(name: String, text: String): Vector[EditorNode] =
      Vector(ParagraphNode(id(name), Vector(id(s"$name-t"))), TextNode(id(s"$name-t"), text))
    Vector[EditorNode](
      RootNode(id("root"), Vector(id("h"), id("p1"), id("p2"), id("p3"))),
      HeadingNode(id("h"), Vector(id("h-t")), HeadingLevel.H1),
      TextNode(id("h-t"), "Titel"),
      ParagraphNode(id("p1"), Vector(id("a"), id("n1"), id("b"))),
      TextNode(id("a"), "Erster Satz"),
      NoteNode(id("n1"), Vector(id("n1a"), id("n1b"))),
      TextNode(id("b"), " und weiter."),
      ParagraphNode(id("p2"), Vector(id("c"), id("d"), id("n2"))),
      TextNode(id("c"), "Zweiter "),
      TextNode(id("d"), "Absatz", MarkSet.of(StandardMarks.Strong)),
      NoteNode(id("n2"), Vector(id("n2a"))),
      HeadNode(id("head"), Vector(id("sheet"), id("header"))),
      SheetNode(id("sheet"), Vector(id("e1"), id("e2"))),
      EntryNode(id("e1"), "Normal", "11pt"),
      EntryNode(id("e2"), "Heading1", "16pt bold"),
      HeaderNode(id("header"), Vector(id("hp")))
    ) ++
      paragraph("n1a", "Erste Fussnote, erster Absatz.") ++
      paragraph("n1b", "Zweiter Absatz der Fussnote.") ++
      paragraph("n2a", "Zweite Fussnote.") ++
      paragraph("p3", "Dritter Absatz.") ++
      paragraph("hp", "Kopfzeile")

  val root: NodeId = id("root")
  val head: NodeId = id("head")

  def sample(schema: Schema, generator: NodeIdGenerator): Document =
    Document.build(schema, root, sampleNodes, Some(head)) match
      case Right(document)  => document
      case Left(violations) => sys.error(violations.map(_.render).mkString("; "))
