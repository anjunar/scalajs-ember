package ember.editor.document

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.richtext.*

/** Documents of the Word profile for the format tests: a body of given blocks under `root` and the
  * default template under `head`.
  */
object DocumentFixture:

  val profile: DocumentProfile = new DocumentProfile()

  val resolved: ResolvedExtensions =
    ExtensionResolver.resolve(profile.extensions(NodeIdGenerator.sequential("n"))) match
      case Right(value) => value
      case Left(errors) => throw new IllegalStateException(errors.map(_.render).mkString("; "))

  val schema: Schema = resolved.schema

  val root: NodeId = NodeId("root")
  val head: NodeId = NodeId("head")

  def id(value: String): NodeId = NodeId(value)

  def pt(value: Double): Length = Length.ofUnits(value, Length.PerPoint).get

  def text(name: String, value: String, marks: TextMark*): TextNode =
    TextNode(id(name), value, MarkSet.from(marks.toVector))

  /** A document of these nodes, the blocks of the body named by `blocks`, with `styles` in the
    * head.
    */
  def document(
      blocks: Vector[String],
      nodes: Vector[EditorNode],
      styles: Vector[EditorNode] = DefaultTemplate.nodes
  ): Document =
    Document.build(
      schema,
      root,
      (RootNode(root, blocks.map(id)) +: nodes) ++
        (HeadNode(head, styles.collect { case part: HeadPartNode => part.id }) +: styles),
      Some(head)
    ) match
      case Right(value)     => value
      case Left(violations) =>
        throw new IllegalStateException(violations.map(_.render).mkString("; "))

  /** A heading, a paragraph in a style and one with direct formatting of every kind. */
  lazy val sample: Document = document(
    Vector("h", "q", "p"),
    Vector(
      HeadingNode(id("h"), Vector(id("h.t")), HeadingLevel.H1),
      text("h.t", "Title"),
      ParagraphNode(id("q"), Vector(id("q.t")), FormatSet.of(ParagraphStyle(StyleId("Quote")))),
      text("q.t", "Quoted"),
      ParagraphNode(
        id("p"),
        Vector("p.a", "p.b", "p.c", "p.d", "p.e", "p.f").map(id),
        FormatSet.of(
          Alignment(Align.Center),
          SpaceBefore(pt(6)),
          SpaceAfter(Length.zero),
          IndentStart(pt(36)),
          FirstLineIndent(-pt(18)),
          LineSpacing(LineRule.Exactly(pt(14))),
          BorderTop(Border(BorderStyle.Single, pt(1), Color.rgb(0xff0000), pt(2))),
          Shading(Color.rgb(0xd9e2f3)),
          PageBreakBefore(true)
        )
      ),
      text("p.a", "plain "),
      text(
        "p.b",
        "bold red ",
        StandardMarks.Strong,
        FontSize.points(14),
        TextColor(Color.rgb(0xc00000))
      ),
      text(
        "p.c",
        "double ",
        StandardMarks.Underline,
        UnderlineStyle(UnderlineKind.Double, Color.rgb(0x0000ff))
      ),
      text("p.d", "2", VerticalPosition(Script.Superscript)),
      text("p.e", " marked", Highlight(Color.rgb(0xffff00)), CharacterSpacing(pt(1))),
      text(
        "p.f",
        " caps",
        AllCaps,
        SmallCaps,
        FontFamily(FontName("Times New Roman")),
        Language(LanguageTag("de-DE"))
      )
    )
  )
