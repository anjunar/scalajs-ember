package ember.editor.document

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.richtext.{HeadingLevel, HeadingNode, ParagraphNode, StandardMarks}

/** A document of the Word profile that shows the formatting the flow views draw, a property or two
  * per paragraph, under the default template: the fixture both views are tested on (WL2), and a
  * page for a demo. Its ids are fixed.
  */
object DocumentSample:

  val root: NodeId = NodeId("root")
  val head: NodeId = NodeId("head")

  private def pt(value: Double): Length = Length.ofUnits(value, Length.PerPoint).get

  private val long =
    "A paragraph long enough to break into lines, so that its alignment, its indents and its " +
      "line spacing show: the quick brown fox jumps over the lazy dog, twice over and once more."

  private final case class Block(
      id: String,
      format: FormatSet,
      runs: Vector[(String, MarkSet)],
      heading: Option[HeadingLevel] = None
  )

  private def plain(id: String, format: FormatSet, text: String = long): Block =
    Block(id, format, Vector(text -> MarkSet.empty))

  private val red    = Border(BorderStyle.Single, pt(1.5), Color.rgb(0xc00000), pt(4))
  private val dotted = Border(BorderStyle.Dotted, pt(1), Color.rgb(0x2f5496), Length.zero)
  private val box    = Border(BorderStyle.Single, pt(1), Color.Auto, pt(1))

  private val sample: Vector[Block] = Vector(
    Block(
      "heading",
      FormatSet.empty,
      Vector("Every property" -> MarkSet.empty),
      Some(HeadingLevel.H1)
    ),
    plain("center", FormatSet.of(Alignment(Align.Center)), "Centred"),
    plain("justify", FormatSet.of(Alignment(Align.Justify))),
    plain("end", FormatSet.of(Alignment(Align.End)), "Right"),
    plain("indents", FormatSet.of(IndentStart(pt(36)), IndentEnd(pt(18)))),
    plain("first-line", FormatSet.of(FirstLineIndent(pt(18)))),
    plain("hanging", FormatSet.of(IndentStart(pt(36)), FirstLineIndent(-pt(18)))),
    plain(
      "spacing",
      FormatSet.of(SpaceBefore(pt(12)), SpaceAfter(pt(6))),
      "Space before and after"
    ),
    plain("exactly", FormatSet.of(LineSpacing(LineRule.Exactly(pt(20))))),
    plain("double", FormatSet.of(LineSpacing(LineRule.Multiple(480)))),
    plain("at-least", FormatSet.of(LineSpacing(LineRule.AtLeast(pt(24))))),
    plain(
      "bordered",
      FormatSet.of(
        IndentStart(pt(36)),
        BorderTop(red),
        BorderStart(dotted),
        Shading(Color.rgb(0xd9e2f3))
      )
    ),
    plain("group-1", FormatSet.of(BorderTop(box), BorderBottom(box)), "A border group: the first"),
    plain("group-2", FormatSet.of(BorderTop(box), BorderBottom(box)), "and the second"),
    plain("list-1", FormatSet.of(ParagraphStyle(StyleId("ListParagraph"))), "A list paragraph"),
    plain("list-2", FormatSet.of(ParagraphStyle(StyleId("ListParagraph"))), "and its neighbour"),
    plain("quote", FormatSet.of(ParagraphStyle(StyleId("Quote"))), "A quote in its style"),
    plain(
      "tabs-left",
      FormatSet.of(TabStops.of(TabStop(pt(108)))),
      "Name\tValue\tthen a default stop"
    ),
    plain(
      "tabs-aligned",
      FormatSet.of(
        TabStops.of(
          TabStop(pt(144), TabAlign.Center),
          TabStop(pt(360), TabAlign.End, TabLeader.Dots)
        )
      ),
      "Left\tCentred\tRight end"
    ),
    plain(
      "tabs-decimal",
      FormatSet.of(TabStops.of(TabStop(pt(180), TabAlign.Decimal))),
      "Price\t12.50"
    ),
    plain(
      "tabs-hanging",
      FormatSet.of(IndentStart(pt(36)), FirstLineIndent(-pt(18))),
      "1.\tA hanging paragraph whose tab goes to the indent, where its other lines begin too."
    ),
    Block(
      "tabs-runs",
      FormatSet.empty,
      Vector("Bold\t" -> MarkSet.of(StandardMarks.Strong), "plain\tend" -> MarkSet.empty)
    ),
    Block(
      "runs",
      FormatSet.empty,
      Vector(
        "bold "      -> MarkSet.of(StandardMarks.Strong),
        "italic "    -> MarkSet.of(StandardMarks.Emphasis),
        "underline " -> MarkSet.of(StandardMarks.Underline),
        "strike "    -> MarkSet.of(StandardMarks.Strike),
        "Times "     -> MarkSet.of(FontFamily(FontName("Times New Roman"))),
        "large "     -> MarkSet.of(FontSize.points(16)),
        "red "       -> MarkSet.of(TextColor(Color.rgb(0xc00000))),
        "highlight " -> MarkSet.of(Highlight(Color.rgb(0xffff00))),
        "double "    -> MarkSet.of(
          StandardMarks.Underline,
          UnderlineStyle(UnderlineKind.Double, Color.rgb(0x0070c0))
        ),
        "wavy "       -> MarkSet.of(StandardMarks.Underline, UnderlineStyle(UnderlineKind.Wave)),
        "dotted "     -> MarkSet.of(StandardMarks.Underline, UnderlineStyle(UnderlineKind.Dotted)),
        "x2"          -> MarkSet.of(VerticalPosition(Script.Superscript)),
        " H2O "       -> MarkSet.of(VerticalPosition(Script.Subscript)),
        "capitals "   -> MarkSet.of(AllCaps),
        "Small Caps " -> MarkSet.of(SmallCaps),
        "hidden"      -> MarkSet.of(Hidden),
        " plain"      -> MarkSet.empty
      )
    )
  )

  /** Where the text behind a tab lines up: at `position`, in CSS pixels from the start margin, by
    * its start, its centre, its end or its decimal separator.
    */
  final case class TabCheck(position: Double, align: TabAlign)

  /** For each paragraph with tabs, where the text behind each of its tabs lines up, in order. */
  val tabChecks: Vector[(NodeId, Vector[TabCheck])] = Vector(
    // The stop at 108 pt, then the first default stop behind it, at 144 pt.
    NodeId("tabs-left")    -> Vector(TabCheck(144, TabAlign.Start), TabCheck(192, TabAlign.Start)),
    NodeId("tabs-aligned") -> Vector(TabCheck(192, TabAlign.Center), TabCheck(480, TabAlign.End)),
    NodeId("tabs-decimal") -> Vector(TabCheck(240, TabAlign.Decimal)),
    // The hanging indent is a stop.
    NodeId("tabs-hanging") -> Vector(TabCheck(48, TabAlign.Start)),
    // Default stops, half an inch apart, the tabs in two runs.
    NodeId("tabs-runs") -> Vector(TabCheck(48, TabAlign.Start), TabCheck(96, TabAlign.Start))
  )

  /** The text blocks in their order. */
  val blocks: Vector[NodeId] = sample.map(block => NodeId(block.id))

  /** The body: the root, the blocks and their runs. */
  val body: Vector[EditorNode] =
    RootNode(root, blocks) +: sample.flatMap { block =>
      val runs = block.runs.zipWithIndex.map { case ((text, marks), index) =>
        TextNode(NodeId(s"${block.id}.$index"), text, marks)
      }
      val ids  = runs.map(_.id)
      val node = block.heading match
        case Some(level) => HeadingNode(NodeId(block.id), ids, level, block.format)
        case None        => ParagraphNode(NodeId(block.id), ids, block.format)
      node +: runs
    }

  /** The head: the default template's style sheet. */
  val headNodes: Vector[EditorNode] =
    HeadNode(head, Vector(StyleSheetNode.fixedId)) +: DefaultTemplate.nodes

  /** The document, for a schema of the Word profile ([[DocumentProfile.extensions]]). */
  def document(schema: Schema): Document =
    Document.unsafe(schema, root, body ++ headNodes, Some(head))
