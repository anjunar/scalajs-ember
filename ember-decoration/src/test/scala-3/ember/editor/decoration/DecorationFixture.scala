package ember.editor.decoration

import ember.editor.core.*
import ember.editor.richtext.*
import org.scalatest.Assertions.fail

/** Sessions over paragraphs of runs, for the decoration suites.
  *
  * {{{
  * root
  *   p0  t0 "alpha beta gamma"
  *   p1  t1 "delta " t2 "epsilon" (strong)
  * }}}
  */
object DecorationFixture:

  def id(value: String): NodeId = NodeId(value)

  val standard: Vector[(String, Vector[TextNode])] = Vector(
    "p0" -> Vector(TextNode(id("t0"), "alpha beta gamma")),
    "p1" -> Vector(
      TextNode(id("t1"), "delta "),
      TextNode(id("t2"), "epsilon", MarkSet.of(StandardMarks.Strong))
    )
  )

  def open(blocks: Vector[(String, Vector[TextNode])] = standard): EditorSession =
    val generator = NodeIdGenerator.sequential("g")
    val resolved  = ExtensionResolver
      .resolve(Vector(RichText(generator)))
      .fold(errors => fail(errors.map(_.render).mkString("; ")), identity)
    val nodes = Vector(RootNode(id("root"), blocks.map((block, _) => id(block)))) ++
      blocks.flatMap((block, runs) => ParagraphNode(id(block), runs.map(_.id)) +: runs)
    EditorSession
      .create(
        Document
          .build(resolved.schema, id("root"), nodes)
          .fold(errors => fail(errors.map(_.render).mkString("; ")), identity),
        resolved,
        resolved.sessionConfig(errorSink = error => fail(error.render))
      )
      .fold(errors => fail(errors.map(_.render).mkString("; ")), identity)

  def edit(session: EditorSession)(body: Transaction => Either[UpdateError, Unit]): Unit =
    session.update(tx => body(tx).fold(error => fail(error.render), identity)) match
      case Right(_)    => ()
      case Left(error) => fail(error.render)

  def textOf(document: DocumentRead, run: NodeId): String =
    document.node(run).collect { case text: TextNode => text.text }.getOrElse("")

  /** The text each inline decoration covers, cut at its runs and joined. */
  def covered(set: DecorationSet, document: DocumentRead): Vector[String] =
    set.inline.map { decoration =>
      DecorationSet
        .cut(document, decoration)
        .map((run, segment) => textOf(document, run).slice(segment.start, segment.end))
        .mkString
    }
