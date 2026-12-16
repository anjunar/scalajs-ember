package ember.editor.section

import ember.editor.core.*
import ember.editor.document.{DocumentProfile, ProfileAddition}
import ember.editor.format.DefaultTemplate
import ember.editor.history.History
import ember.editor.richtext.*
import org.scalatest.Assertions.fail

/** A session of the Word profile with sections added, and ways to read its sections back as text.
  *
  * {{{
  * root
  *   p0  "Erste Seite"
  *   p1  "Zweite Seite"
  *   p2  "Dritte Seite"
  * head
  *   the default template
  * }}}
  */
object SectionTestKit:

  /** The pages' addition as the page modules hand it to the profile. */
  val addition: ProfileAddition = ProfileAddition(
    "pages",
    generator => Vector(SectionExtension(generator)),
    SectionJsonCodecs.json,
    SectionHtml.html
  )

  val profile: DocumentProfile = new DocumentProfile(additions = Vector(addition))

  /** The Word profile without pages: the mail profile's formatting. */
  val plain: DocumentProfile = new DocumentProfile()

  val root: NodeId = NodeId("root")
  val head: NodeId = NodeId("head")

  def paragraph(name: String, text: String): Vector[EditorNode] =
    Vector(
      ParagraphNode(NodeId(name), Vector(NodeId(s"$name-t"))),
      TextNode(NodeId(s"$name-t"), text)
    )

  val pages: Vector[EditorNode] =
    paragraph("p0", "Erste Seite") ++ paragraph("p1", "Zweite Seite") ++ paragraph(
      "p2",
      "Dritte Seite"
    )

  /** The nodes of a document: `blocks` under the root, `nodes` for them, `parts` in the head after
    * the default template.
    */
  def build(
      schema: Schema,
      blocks: Vector[String],
      nodes: Vector[EditorNode],
      parts: Vector[HeadPartNode & EditorNode] = Vector.empty
  ): Either[Vector[Violation], Document] =
    val template  = DefaultTemplate.nodes
    val headParts = template.collect { case part: HeadPartNode => part.id } ++ parts.map(_.id)
    Document.build(
      schema,
      root,
      (RootNode(root, blocks.map(NodeId(_))) +: nodes) ++
        (HeadNode(head, headParts) +: template) ++ parts,
      Some(head)
    )

  def open(
      blocks: Vector[String] = Vector("p0", "p1", "p2"),
      nodes: Vector[EditorNode] = pages,
      parts: Vector[HeadPartNode & EditorNode] = Vector.empty
  ): (EditorSession, History) =
    val generator = NodeIdGenerator.sequential("g")
    val history   = new History()
    val resolved  = ExtensionResolver
      .resolve(profile.extensions(generator) :+ history)
      .fold(errors => fail(errors.map(_.render).mkString("; ")), identity)
    val document = build(resolved.schema, blocks, nodes, parts)
      .fold(violations => fail(violations.map(_.render).mkString("; ")), identity)
    val session = EditorSession
      .create(document, resolved, resolved.sessionConfig(errorSink = error => fail(error.render)))
      .fold(error => fail(error.toString), identity)
    (session, history)

  def caret(session: EditorSession, run: String, offset: Int): Unit =
    session.update(
      _.select(RangeSelection.caret(Point.textBefore(NodeId(run), offset))): Unit
    ) match
      case Right(_)    => ()
      case Left(error) => fail(error.render)

  def range(session: EditorSession, from: (String, Int), to: (String, Int)): Unit =
    session.update(
      _.select(
        RangeSelection(
          Point.textBefore(NodeId(from._1), from._2),
          Point.textBefore(NodeId(to._1), to._2)
        )
      ): Unit
    ) match
      case Right(_)    => ()
      case Left(error) => fail(error.render)

  def exec[A](session: EditorSession, command: EditorCommand[A], payload: A): CommandResult =
    session.dispatch(command, payload) match
      case Right(outcome) => outcome.result
      case Left(error)    => fail(error.render)

  def exec(session: EditorSession, command: EditorCommand[Unit]): CommandResult =
    exec(session, command, ())

  def textOf(document: DocumentRead, id: NodeId): String =
    document
      .subtreeOf(id)
      .flatMap(document.node)
      .collect { case text: TextNode => text.text }
      .mkString

  /** The body as text: each block's text, a break as `[nextPage]` and the like. */
  def blocks(session: EditorSession): String =
    val document = session.document
    document
      .childrenOf(document.rootId)
      .map(id =>
        document.node(id) match
          case Some(marker: SectionNode) => s"[${SectionLabels.wire(marker.start)}]"
          case _                         => textOf(document, id)
      )
      .mkString(" · ")

  /** Each section as `start size orientation blocks`: `nextPage A4 portrait 1`. */
  def sections(session: EditorSession): Vector[String] =
    Sections.of(session.document).map { section =>
      val page = section.setup.size
      val size =
        if page == PageSize.A4 || page == PageSize.A4.turned then "A4"
        else if page == PageSize.Letter || page == PageSize.Letter.turned then "Letter"
        else "other"
      val orientation = if page.landscape then "landscape" else "portrait"
      s"${SectionLabels.wire(section.start)} $size $orientation ${section.blocks.length}"
    }

  /** Where the caret stands: `run@offset`. */
  def caretText(session: EditorSession): String =
    session.selection match
      case Some(RangeSelection(_, Point.Text(node, offset, _))) => s"${node.value}@$offset"
      case other                                                => other.toString
