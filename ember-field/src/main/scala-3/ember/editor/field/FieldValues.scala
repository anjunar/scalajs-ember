package ember.editor.field

import ember.editor.core.*
import ember.editor.format.{FormatContext, MetadataNode, ParagraphStyle, StyleId}
import ember.editor.list.NumberingLabels
import ember.editor.note.{NoteLabels, NoteNode}
import ember.editor.richtext.{HeadingNode, ParagraphNode}

/** A moment as a field shows it, given by the platform: Ember's cross modules have no clock.
  *
  * @param weekday
  *   1 for Monday to 7 for Sunday
  */
final case class DateParts(
    year: Int,
    month: Int,
    day: Int,
    hour: Int = 0,
    minute: Int = 0,
    second: Int = 0,
    weekday: Int = 1
)

/** Word's date and time patterns (`\@ "dd.MM.yyyy"`): `d`, `dd`, `ddd`, `dddd`, `M`, `MM`, `MMM`,
  * `MMMM`, `yy`, `yyyy`, `H`, `HH`, `h`, `hh`, `m`, `mm`, `s`, `ss`, `AM/PM`; text in single quotes
  * is written as it stands, every other character too.
  */
object DatePattern:

  // Whether a pattern has the day of the month, as "d" or "dd", outside quotes.
  private def namesDay(pattern: String): Boolean =
    "'[^']*'?".r.replaceAllIn(pattern, " ").split("[^d]+").exists(run => run == "d" || run == "dd")

  private def two(value: Int): String = if value < 10 then s"0$value" else value.toString

  /** A moment in a pattern, with the month and day names of a language tag's language, in English
    * for one Ember does not speak ([[DateNames]]).
    */
  def format(parts: DateParts, pattern: String, language: String = "en"): String =
    val names             = DateNames.of(language)
    val months            = if namesDay(pattern) then names.months else names.alone
    val month             = months((parts.month - 1).max(0).min(11))
    val day               = names.days((parts.weekday - 1).max(0).min(6))
    val out               = new StringBuilder
    var i                 = 0
    def run(c: Char): Int =
      var n = 0
      while i + n < pattern.length && pattern.charAt(i + n) == c do n += 1
      n
    while i < pattern.length do
      val c = pattern.charAt(i)
      if c == '\'' then
        val end = pattern.indexOf('\'', i + 1)
        val to  = if end < 0 then pattern.length else end
        out.append(pattern.substring(i + 1, to))
        i = to + 1
      else if pattern.startsWith("AM/PM", i) then
        out.append(if parts.hour < 12 then "AM" else "PM")
        i += 5
      else
        val n = run(c)
        c match
          case 'd' =>
            out.append(n match
              case 1 => parts.day.toString
              case 2 => two(parts.day)
              case 3 => names.short(day)
              case _ => day)
          case 'M' =>
            out.append(n match
              case 1 => parts.month.toString
              case 2 => two(parts.month)
              case 3 => names.short(month)
              case _ => month)
          case 'y' =>
            out.append(if n <= 2 then two(parts.year % 100) else parts.year.toString)
          case 'H' =>
            out.append(if n == 1 then parts.hour.toString else two(parts.hour))
          case 'h' =>
            val hour = if parts.hour % 12 == 0 then 12 else parts.hour % 12
            out.append(if n == 1 then hour.toString else two(hour))
          case 'm' =>
            out.append(if n == 1 then parts.minute.toString else two(parts.minute))
          case 's' =>
            out.append(if n == 1 then parts.second.toString else two(parts.second))
          case other => out.append(other.toString * n)
        i += n
    out.result()

/** What a field needs to know beyond the document: the page it is drawn on, the pages of the
  * document, the time now. The page view gives each page its own; the flow view gives none, and a
  * field that depends on the pages shows its `cached` result or `#` there.
  *
  * @param page
  *   the page's number as its section numbers it ("iv", "12")
  * @param pageOf
  *   the number of the page a block stands on, for page references and the table of contents
  * @param styleRef
  *   the text of a style a running title shows on this page; without it the nearest paragraph in
  *   the style before the field is taken
  * @param labels
  *   further numbers of nodes, which win over the ones the document gives
  */
final case class FieldContext(
    page: Option[String] = None,
    pageCount: Option[Int] = None,
    sectionPages: Option[Int] = None,
    pageOf: NodeId => Option[String] = _ => None,
    styleRef: Option[StyleId => Option[String]] = None,
    now: Option[DateParts] = None,
    merge: Map[String, String] = Map.empty,
    labels: NodeId => Option[String] = _ => None,
    language: String = "en"
)

object FieldContext:

  /** No page and no clock: what the flow view and an export without either know. */
  val flow: FieldContext = FieldContext()

/** The numbers of the sequences: each sequence field's number, counted per name in the order of the
  * body (Word's `SEQ`).
  */
final case class SequenceValue(numbers: Map[NodeId, Int]):

  def numberOf(field: NodeId): Option[Int] = numbers.get(field)

object SequenceValue:

  val empty: SequenceValue = SequenceValue(Map.empty)

/** The sequence index: derived, never stored. A commit that touches no sequence field and moves no
  * block that holds one keeps the value it had.
  */
object SequenceIndex extends DerivedIndex[SequenceValue]:

  val name: String = "ember.field.sequences"

  val initial: SequenceValue = SequenceValue.empty

  /** The sequence fields of the body, in its order; notes are passed by. */
  def fieldsOf(document: DocumentRead): Vector[(FieldNode, String)] =
    val found                   = Vector.newBuilder[(FieldNode, String)]
    def visit(id: NodeId): Unit = document.node(id) match
      case Some(field @ FieldNode(_, FieldKind.Sequence(name), _, _)) => found += field -> name
      case Some(_: OpaqueElementNode)                                 => ()
      case Some(element: ElementNode) => element.children.foreach(visit)
      case _                          => ()
    visit(document.rootId)
    found.result()

  def compute(document: DocumentRead): SequenceValue =
    val counts = scala.collection.mutable.Map.empty[String, Int]
    SequenceValue(fieldsOf(document).map { (field, name) =>
      val next = counts.getOrElse(name, 0) + 1
      counts(name) = next
      field.id -> next
    }.toMap)

  private def holdsSequence(document: DocumentRead, id: NodeId): Boolean =
    document.node(id) match
      case Some(FieldNode(_, FieldKind.Sequence(_), _, _)) => true
      case Some(_: OpaqueElementNode)                      => false
      case Some(element: ElementNode) => element.children.exists(holdsSequence(document, _))
      case _                          => false

  override def update(
      previous: SequenceValue,
      document: DocumentRead,
      changes: ChangeSet
  ): SequenceValue =
    if changes.documentReplaced then compute(document)
    else
      def isSequence(id: NodeId) =
        previous.numbers.contains(id) || document.node(id).exists {
          case FieldNode(_, FieldKind.Sequence(_), _, _) => true
          case _                                         => false
        }
      val reached =
        changes.created.exists(isSequence) || changes.removed.exists(isSequence) ||
          changes.updated.exists(isSequence) || changes.moved.exists(holdsSequence(document, _))
      if !reached then previous
      else
        val next = compute(document)
        if next == previous then previous else next

  def invalidated(before: SequenceValue, after: SequenceValue): Set[NodeId] =
    if before eq after then Set.empty
    else
      (before.numbers.keySet ++ after.numbers.keySet).filter(id =>
        before.numbers.get(id) != after.numbers.get(id)
      )

/** Where the views find the numbers of the sequences, as [[NoteLabels]] finds the notes'. */
final class SequenceLabels:

  @volatile private var followed: Vector[EditorSession]                 = Vector.empty
  @volatile private var computed: Option[(DocumentRead, SequenceValue)] = None

  def follow(session: EditorSession): Unit = synchronized {
    if !followed.contains(session) then followed = followed :+ session
  }

  def unfollow(session: EditorSession): Unit = synchronized {
    followed = followed.filterNot(_ eq session)
  }

  def of(document: DocumentRead): SequenceValue =
    followed.iterator
      .filter(_.document eq document)
      .flatMap(_.state.fields.get(SequenceIndex))
      .nextOption()
      .getOrElse(
        computed match
          case Some((known, value)) if known eq document => value
          case _                                         =>
            val value = SequenceIndex.compute(document)
            computed = Some(document -> value)
            value
      )

object SequenceLabels:

  val shared: SequenceLabels = new SequenceLabels

/** What a field shows (docs/WORD-LEVEL-PLAN.md, 5.6): pure, the same on every platform.
  *
  * The numbers of headings, notes and sequences come from the shared label objects of their
  * modules, which follow a session's indexes where the application lets them.
  */
object FieldValues:

  /** Shown for a value that depends on what is not known here: a page in the flow view. */
  val unknown: String = "#"

  /** Word's text for a cross-reference whose target is gone. */
  def missing(language: String): String =
    language.toLowerCase.takeWhile(_.isLetter) match
      case "de" => "Fehler! Verweisquelle konnte nicht gefunden werden."
      case "es" => "¡Error! No se encuentra el origen de la referencia."
      case "fr" => "Erreur ! Source du renvoi introuvable."
      case "it" => "Errore. L’origine riferimento non è stata trovata."
      case "nl" => "Fout! Verwijzingsbron niet gevonden."
      case "pl" => "Błąd! Nie można odnaleźć źródła odwołania."
      case "pt" => "Erro! Fonte de referência não encontrada."
      case "sv" => "Fel! Hittar inte referenskälla."
      case "tr" => "Hata! Başvuru kaynağı bulunamadı."
      case "cs" => "Chyba! Nenalezen zdroj odkazů."
      case "ru" => "Ошибка! Источник ссылки не найден."
      case "uk" => "Помилка! Джерело посилання не знайдено."
      case "ja" => "エラー! 参照元が見つかりません。"
      case "ko" => "오류! 참조 원본을 찾을 수 없습니다."
      case "zh" => "错误！未找到引用源。"
      case _    => "Error! Reference source not found."

  /** The text of a node, its notes and fields left out. */
  def textOf(document: DocumentRead, id: NodeId): String =
    val out                     = new StringBuilder
    def visit(id: NodeId): Unit = document.node(id) match
      case Some(text: TextNode)       => out.append(text.text)
      case Some(_: OpaqueElementNode) => ()
      case Some(element: ElementNode) => element.children.foreach(visit)
      case _                          => ()
    visit(id)
    out.result()

  /** The number a node shows: given by the context, a heading's or list item's label, a note's
    * number, a caption's label and number.
    */
  def labelOf(document: DocumentRead, id: NodeId, context: FieldContext): Option[String] =
    context
      .labels(id)
      .orElse(document.node(id).collect { case _: NoteNode =>
        NoteLabels.shared.labelOf(document, id)
      })
      .orElse(numbering.labelOf(document, id).map(_.text).filter(_.nonEmpty))
      .orElse(captionOf(document, id))

  // The labels of numbered headings and list items, kept for the last document asked about.
  private val numbering = new NumberingLabels

  /** A caption's label and number: its text up to and with its first sequence field's number. */
  def captionOf(document: DocumentRead, block: NodeId): Option[String] =
    val children = document.childrenOf(block).flatMap(document.node)
    val at       = children.indexWhere {
      case FieldNode(_, FieldKind.Sequence(_), _, _) => true
      case _                                         => false
    }
    Option.when(at >= 0) {
      val before = children.take(at).collect { case text: TextNode => text.text }.mkString
      val number =
        SequenceLabels.shared.of(document).numberOf(children(at).id).fold("?")(_.toString)
      before + number
    }

  /** What a field shows. */
  def valueOf(document: DocumentRead, field: FieldNode, context: FieldContext): String =
    def orCached(value: Option[String]) =
      value.getOrElse(if field.cached.nonEmpty then field.cached else unknown)
    field.field match
      case FieldKind.PageNumber        => orCached(context.page)
      case FieldKind.PageCount         => orCached(context.pageCount.map(_.toString))
      case FieldKind.SectionPages      => orCached(context.sectionPages.map(_.toString))
      case FieldKind.DateTime(pattern) =>
        orCached(context.now.map(DatePattern.format(_, pattern, context.language)))
      case FieldKind.DocumentProperty(name) => property(document, name)
      case FieldKind.StyleRef(style)        =>
        context.styleRef match
          case Some(onPage) => orCached(onPage(style))
          case None         => styleBefore(document, field.id, style).getOrElse(field.cached)
      case FieldKind.Sequence(_) =>
        SequenceLabels.shared.of(document).numberOf(field.id).fold(field.cached)(_.toString)
      case FieldKind.CrossReference(target, show) =>
        if !document.contains(target) then missing(context.language)
        else
          show match
            case ReferenceShow.Page   => orCached(context.pageOf(target))
            case ReferenceShow.Number =>
              labelOf(document, target, context).getOrElse(textOf(document, target))
            case ReferenceShow.Text =>
              document.node(target) match
                case Some(_: NoteNode) => labelOf(document, target, context).getOrElse("")
                case _                 => textOf(document, target)
      case FieldKind.MergeField(name) =>
        context.merge
          .get(name)
          .orElse(MailMergeNode.previewValue(document, name))
          .getOrElse(s"«$name»")
      case FieldKind.Raw(_) => field.cached

  /** A property of the metadata; `author` is the creator, as Word's `AUTHOR` field reads it. */
  def property(document: DocumentRead, name: String): String =
    val wanted = name.trim.toLowerCase match
      case "author"   => "creator"
      case "comments" => "description"
      case other      => other
    MetadataNode.of(document).flatMap(_.values.toMap.get(wanted)).getOrElse("")

  /** The text of the nearest paragraph in a style before a node, in the order of its story. */
  def styleBefore(document: DocumentRead, node: NodeId, style: StyleId): Option[String] =
    val story = ember.editor.richtext.Flow.storyOf(document, node)
    val order = document.subtreeOf(story).toVector
    val at    = order.indexOf(node)
    order
      .take(if at < 0 then order.length else at)
      .reverseIterator
      .flatMap(document.node)
      .collectFirst {
        case block: ParagraphNode if block.format.get(ParagraphStyle).exists(_.style == style) =>
          textOf(document, block.id)
        case block: HeadingNode if block.format.get(ParagraphStyle).exists(_.style == style) =>
          textOf(document, block.id)
      }

/** The entries of a table of contents (D-WL168): the body's headings and the paragraphs whose
  * resolved format has an outline level, levels 1 to the spec's, in the body's order.
  */
object TocEntries:

  /** The outline level of a block: its resolved `OutlineLevel`, else a heading's level. */
  def levelOf(document: DocumentRead, context: FormatContext, block: NodeId): Option[Int] =
    document.node(block) match
      case Some(heading: HeadingNode) =>
        context.block(document, block).outlineLevel.orElse(Some(heading.level.level))
      case Some(_: ParagraphNode) => context.block(document, block).outlineLevel
      case _                      => None

  def of(document: DocumentRead, spec: TocSpec, context: FieldContext): Vector[TocEntry] =
    val format                  = FormatContext.of(document)
    val out                     = Vector.newBuilder[TocEntry]
    def visit(id: NodeId): Unit = document.node(id) match
      case Some(_: ParagraphNode | _: HeadingNode) =>
        levelOf(document, format, id).filter(_ <= spec.levels).foreach { level =>
          val text = FieldValues.textOf(document, id).trim
          if text.nonEmpty then
            out += TocEntry(
              level,
              id,
              text,
              FieldValues.labelOf(document, id, context.copy(labels = _ => None)),
              Option.when(spec.pageNumbers)(context.pageOf(id)).flatten
            )
        }
      case Some(_: OpaqueElementNode) => ()
      case Some(element: ElementNode) => element.children.foreach(visit)
      case _                          => ()
    visit(document.rootId)
    out.result()

  /** The tables of contents among the body's blocks. */
  def tocsOf(document: DocumentRead): Set[NodeId] =
    document
      .childrenOf(document.rootId)
      .filter(id => document.node(id).exists(_.isInstanceOf[TocNode]))
      .toSet

  /** Whether a commit changed a block that a table of contents may list: a heading, or a paragraph
    * with an outline level, as it was or is now. `ids` are the nodes it changed.
    */
  def listedChange(
      commit: Commit,
      ids: Iterable[NodeId],
      contextOf: DocumentRead => FormatContext
  ): Boolean =
    lazy val before = contextOf(commit.previous.document)
    lazy val after  = contextOf(commit.current.document)
    def listed(document: DocumentRead, format: => FormatContext, id: NodeId) =
      blockOf(document, id).exists(block => levelOf(document, format, block).isDefined)
    ids.exists(id =>
      listed(commit.current.document, after, id) || listed(commit.previous.document, before, id)
    )

  // The paragraph or heading a node is in, or is.
  private def blockOf(document: DocumentRead, id: NodeId): Option[NodeId] =
    var current = Option(id)
    var found   = Option.empty[NodeId]
    while found.isEmpty && current.nonEmpty do
      document.node(current.get) match
        case Some(_: HeadingNode | _: ParagraphNode) => found = current
        case Some(_)                                 => current = document.parentOf(current.get)
        case None                                    => current = None
    found
