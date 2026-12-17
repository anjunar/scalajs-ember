package ember.editor.autocorrect

import ember.editor.core.*
import ember.editor.document.ProfileAddition
import ember.editor.format.*
import ember.editor.link.{LinkCommands, LinkNode, LinkTarget, LinkUrlPolicy}
import ember.editor.list.{ListItemNode, NumberingCommands}
import ember.editor.richtext.*
import ember.editor.table.TableCellNode

import scala.collection.mutable

/** Word's AutoCorrect and AutoFormat As You Type (docs/WORD-LEVEL-PLAN.md, 5.13; WL10, D-WL238 to
  * D-WL240): what typing a space, a punctuation mark, a quote or Enter corrects in the text before
  * it.
  *
  * A correction is a step of the history of its own, right after the typing that caused it, so that
  * undo takes back the correction and keeps what was typed, as in Word. With tracked changes on it
  * goes through the review's commands like any edit and is tracked. A list or a link the review
  * cannot record: `restructure` says in which documents autocorrect may make them, and an
  * application with the review leaves them out while changes are tracked (D-WL240).
  *
  * The options hold for an application: one `AutoCorrect` serves all its editors, and the options
  * dialog ([[AutoCorrectAddition]]) changes them for every one.
  *
  * @param restructure
  *   whether autocorrect may make lists and links in a document, as `document =>
  *   !TrackChangesNode.isOn(document)` where the review is in the profile
  */
final class AutoCorrect(
    initial: AutoCorrectSettings = AutoCorrectSettings(),
    val restructure: DocumentRead => Boolean = _ => true
):

  private var current = initial

  /** The options as they are now. */
  def settings: AutoCorrectSettings = current

  /** Changes the options, for the next trigger of every editor. */
  def settings_=(value: AutoCorrectSettings): Unit = current = value

  /** Autocorrect as an addition to a document profile: the mail profile's as well as the Word
    * profile's.
    */
  def addition: ProfileAddition =
    ProfileAddition(AutoCorrect.Name, _ => Vector(extension))

  /** Autocorrect as an extension of any profile with rich text and formatting. */
  def extension: Extension = new AutoCorrectExtension(this)

object AutoCorrect:

  /** The name of the profile addition, and the label of the steps autocorrect makes. */
  val Name: String = "autocorrect"

  /** The id of the extension. */
  val id: ExtensionId = ExtensionId("ember.autocorrect")

/** The extension: an interceptor around typing that asks for the corrections after it. */
private final class AutoCorrectExtension(autoCorrect: AutoCorrect) extends Extension:

  val id: ExtensionId = AutoCorrect.id

  override val dependsOn: Vector[ExtensionId] =
    Vector(ExtensionId("ember.rich-text"), ExtensionId("ember.format"))

  override def install(session: EditorSession): Subscription =
    session.intercept(new AutoCorrectInterceptor(session, autoCorrect))

/** What ends a word: a character typed, or a paragraph's end. */
private enum Trigger:
  case Typed(character: Char)
  case Paragraph(block: NodeId)

/** A paragraph's text with where each character stands, `U+FFFC` for an object such as a line break
  * or a picture.
  */
private final class Line(
    val block: NodeId,
    val text: String,
    befores: Vector[Point],
    afters: Vector[Point],
    nodes: Vector[Option[NodeId]],
    starts: Map[NodeId, Int],
    val linked: Set[Int]
):

  /** The point before the character at `index`; the end of the paragraph after the last. */
  def before(index: Int): Point =
    if index < befores.length then befores(index) else Point.childrenBefore(block, Int.MaxValue)

  /** The point after the character at `index`. */
  def after(index: Int): Point = afters(index)

  /** The run of the character at `index`, if it is text. */
  def run(index: Int): Option[NodeId] = nodes.lift(index).flatten

  /** The index of a point in the text, if it is in this paragraph. */
  def indexOf(document: DocumentRead, point: Point): Option[Int] = point match
    case Point.Text(node, offset, _)      => starts.get(node).map(_ + offset)
    case Point.Children(parent, index, _) =>
      starts.get(parent).map { start =>
        document.childrenOf(parent).lift(index).flatMap(starts.get).getOrElse {
          // After the last child: where the parent's text ends.
          val children = document.childrenOf(parent)
          if index <= 0 then start
          else children.lift(index - 1).flatMap(ends(document, _)).getOrElse(start)
        }
      }

  private def ends(document: DocumentRead, node: NodeId): Option[Int] =
    document.childrenOf(node).lastOption match
      case Some(last) => ends(document, last)
      case None       =>
        starts
          .get(node)
          .map(start =>
            start + document
              .node(node)
              .collect { case run: TextNode => run.text.length }
              .getOrElse(1)
          )

private object Line:

  def of(document: DocumentRead, block: NodeId, inLink: NodeId => Boolean): Line =
    val text    = new StringBuilder
    val befores = Vector.newBuilder[Point]
    val afters  = Vector.newBuilder[Point]
    val nodes   = Vector.newBuilder[Option[NodeId]]
    val starts  = mutable.Map(block -> 0)
    val linked  = Set.newBuilder[Int]

    def walk(parent: NodeId, index: Int, id: NodeId, link: Boolean): Unit =
      starts(id) = text.length
      document.node(id) match
        case Some(run: TextNode) =>
          run.text.indices.foreach { offset =>
            if link then linked += text.length
            text += run.text(offset)
            befores += Point.textBefore(run.id, offset)
            afters += Point.textBefore(run.id, offset + 1)
            nodes += Some(run.id)
          }
        case Some(_: InlineElementNode) =>
          val inner = link || inLink(id)
          document.childrenOf(id).zipWithIndex.foreach((child, at) => walk(id, at, child, inner))
        case _ =>
          text += AutoCorrectText.Object
          befores += Point.childrenBefore(parent, index)
          afters += Point.childrenBefore(parent, index + 1)
          nodes += None

    document.childrenOf(block).zipWithIndex.foreach((child, at) => walk(block, at, child, false))
    new Line(
      block,
      text.result(),
      befores.result(),
      afters.result(),
      nodes.result(),
      starts.toMap,
      linked.result()
    )

/** Around typing: after a trigger, asks for a step of its own with the corrections, where there are
  * any.
  */
private final class AutoCorrectInterceptor(session: EditorSession, autoCorrect: AutoCorrect)
    extends CommandInterceptor:

  val name: String = AutoCorrect.Name

  private val formats = FormatMarkResolver()

  private val meta =
    TransactionMeta.labelled(AutoCorrect.Name).withHistory(HistoryPolicy.Push)

  def intercept[A](
      scope: TransformScope,
      command: EditorCommand[A],
      payload: A,
      proceed: () => CommandResult
  ): CommandResult =
    val origin = scope.meta.origin
    if origin == Origin.History || origin == Origin.Import || origin == Origin.Remote ||
      scope.meta.hasTag(TransactionMeta.CompositionTag) || scope.meta.label.contains(
        AutoCorrect.Name
      )
    then proceed()
    else if command eq RichText.InsertText then
      val result = proceed()
      payload match
        case text: String
            if result == CommandResult.Handled && text.length == 1 &&
              AutoCorrectText.isTrigger(text.head) =>
          plan(Trigger.Typed(text.head))
        case _ => ()
      result
    else if (command eq RichText.InsertParagraph) ||
      ((command eq RichText.InsertBreak) && payload == BreakKind.Hard)
    then
      val at = caret(scope.selection).map(point => scope.track(point.withAffinity(Affinity.Before)))
      val result = proceed()
      if result == CommandResult.Handled then
        if command eq RichText.InsertParagraph then
          at.map(_.current.point)
            .flatMap(point => TextBlocks.blockOf(scope.document, nodeOf(point)))
            .foreach(block => plan(Trigger.Paragraph(block)))
        else plan(Trigger.Typed(AutoCorrectText.Object))
      result
    else proceed()

  // The corrections come in a step of their own after this one, on what it committed.
  private def plan(trigger: Trigger): Unit =
    session.enqueueUpdate(meta)(tx => correct(tx, trigger))

  private def caret(selection: Option[Selection]): Option[Point] = selection.collect {
    case range: RangeSelection if range.isCollapsed => range.focus
  }

  private def nodeOf(point: Point): NodeId = point match
    case Point.Text(node, _, _)       => node
    case Point.Children(parent, _, _) => parent

  private def correct(tx: Transaction, trigger: Trigger): Unit =
    val document = tx.document
    val found    = trigger match
      case Trigger.Typed(character) =>
        for
          point <- caret(tx.selection)
          block <- TextBlocks.blockOf(document, nodeOf(point))
          line = Line.of(document, block, isLink(document, _))
          index <- line.indexOf(document, point)
          if index > 0 && line.text(index - 1) == character
        yield (line, index - 1, character)
      case Trigger.Paragraph(block) =>
        if document.node(block).exists(TextBlocks.isTextBlock) then
          val line = Line.of(document, block, isLink(document, _))
          Some((line, line.text.length, AutoCorrectText.Paragraph))
        else None
    found.foreach((line, at, character) => apply(tx, line, at, character))

  private def isLink(document: DocumentRead, node: NodeId): Boolean =
    document.node(node).exists(_.isInstanceOf[LinkNode])

  private def apply(tx: Transaction, line: Line, at: Int, trigger: Char): Unit =
    val document = tx.document
    val block    = document.node(line.block)
    // The trigger's run, else the one before it: the language and the code mark are theirs.
    val run = line
      .run(at)
      .orElse(if at > 0 then line.run(at - 1) else None)
      .flatMap(document.node)
      .collect { case text: TextNode =>
        text
      }
    val settings = autoCorrect.settings
    val code     = run.exists(_.marks.contains(StandardMarks.InlineCode.markId))
    if !block.exists(_.isInstanceOf[ParagraphNode]) && !block.exists(_.isInstanceOf[HeadingNode])
      || code
    then ()
    else
      val language = run
        .flatMap(text =>
          formats.contextOf(document).textWith(document, text.id, text.marks).language
        )
        .map(_.value)
        .getOrElse(settings.language)
      val parent  = document.parentOf(line.block)
      val context = TriggerContext(
        language,
        cell = parent.exists(id =>
          document.node(id).exists(_.isInstanceOf[TableCellNode]) &&
            document.childrenOf(id).headOption.contains(line.block)
        ),
        listable = block.exists(_.isInstanceOf[ParagraphNode]) &&
          !parent.exists(id => document.node(id).exists(_.isInstanceOf[ListItemNode])) &&
          hasLists(document),
        linked = line.linked.contains
      )
      val made = AutoCorrectText.corrections(line.text.substring(0, at), trigger, context, settings)
      val corrections =
        if autoCorrect.restructure(document) then made
        else
          made.filter {
            case _: AutoCorrection.List | _: AutoCorrection.Link => false
            case _                                               => true
          }
      if corrections.nonEmpty then
        val selection = tx.selection.collect { case range: RangeSelection => range }
        // After what replaces the text before it: a correction that takes the trigger ends at the caret.
        val kept = selection.map(range =>
          (
            tx.track(range.anchor.withAffinity(Affinity.After)),
            tx.track(range.focus.withAffinity(Affinity.After))
          )
        )
        val bounds = corrections.map(correction =>
          (tx.track(line.before(correction.from)), tx.track(line.after(correction.until - 1)))
        )
        corrections.zip(bounds).reverse.foreach { (correction, bound) =>
          val range = RangeSelection(bound._1.current.point, bound._2.current.point)
          correction match
            case AutoCorrection.Replace(_, _, text) =>
              tx.select(range): Unit
              tx.dispatch(RichText.InsertText, text): Unit
            case AutoCorrection.Raise(_, _) =>
              tx.select(range): Unit
              tx.dispatch(FormatCommands.SetMark, VerticalPosition(Script.Superscript)): Unit
            case AutoCorrection.Link(_, _, url) =>
              LinkUrlPolicy.default.parse(url).foreach { parsed =>
                tx.select(range): Unit
                tx.dispatch(LinkCommands.SetLink, LinkTarget(parsed)): Unit
              }
            case AutoCorrection.List(bullets, _) =>
              tx.select(range): Unit
              tx.dispatch(RichText.DeleteBackward): Unit
              tx.dispatch(
                NumberingCommands.ApplyList,
                if bullets then DefaultTemplate.Bullets else DefaultTemplate.Numbers
              ): Unit
        }
        kept.zip(selection).foreach { case ((anchor, focus), range) =>
          tx.select(
            RangeSelection(
              anchor.current.point.withAffinity(affinityOf(range.anchor)),
              focus.current.point.withAffinity(affinityOf(range.focus))
            )
          ): Unit
        }

  private def affinityOf(point: Point): Affinity = point match
    case Point.Text(_, _, affinity)     => affinity
    case Point.Children(_, _, affinity) => affinity

  // Whether the document knows the default template's bullets and numbers.
  private def hasLists(document: DocumentRead): Boolean =
    val catalog = NumberingCatalog.of(document)
    catalog.definition(DefaultTemplate.Bullets).isDefined &&
    catalog.definition(DefaultTemplate.Numbers).isDefined
