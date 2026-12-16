package ember.editor.decoration

import ember.editor.core.*

/** A misspelt word, where it stands now, and the language it was checked in. */
final case class Misspelling(
    from: Point.Text,
    to: Point.Text,
    word: String,
    language: Option[String]
)

/** One block's misspelt words, `[start, end)` in its [[BlockText]], at one revision. */
final case class SpellingAnswer(
    block: NodeId,
    revision: Revision,
    text: String,
    misspelt: Vector[(Int, Int, Option[String])]
)

/** Spelling as decorations (docs/WORD-LEVEL-PLAN.md, 5.8): every text block checked on a
  * [[BlockScheduler]], each misspelt word underlined, and the word and its suggestions found again
  * at a point for a context menu.
  *
  * @param checker
  *   the dictionary
  * @param language
  *   the language of a run, such as the `Language` mark the formatting resolves for it; `None` for
  *   the checker's default
  * @param skip
  *   text blocks that are not checked, such as code blocks
  * @param proofed
  *   whether a run is checked: not where the formatting says not to (Word's `noProof`)
  * @param schedule
  *   runs the checks when there is work: at once by default; an editor hands it its next frame
  * @param budget
  *   the most blocks checked in one go
  */
final class SpellingDecorations(
    checker: SpellChecker,
    language: (DocumentRead, NodeId) => Option[String] = (_, _) => None,
    skip: (EditorNode, DocumentRead) => Boolean = (_, _) => false,
    proofed: (DocumentRead, NodeId) => Boolean = (_, _) => true,
    val options: SpellingOptions = SpellingOptions(),
    schedule: (() => Unit) => Unit = run => run(),
    budget: Int = 200,
    style: DecorationStyle = DecorationStyle.Spelling
) extends DecorationSource:

  private var layer: Option[DecorationLayer] = None
  private var ignoredWords                   = Set.empty[String]

  private val analysis = new BlockAnalysis[SpellingAnswer]:

    def covers(node: EditorNode, document: DocumentRead): Boolean =
      BlockText.isTextBlock(node, document) && !skip(node, document)

    def analyze(
        block: NodeId,
        revision: Revision,
        document: DocumentRead,
        reply: SpellingAnswer => Unit
    ): Subscription =
      reply(check(block, revision, document))
      Subscription.cancelled

    def blockOf(answer: SpellingAnswer): NodeId      = answer.block
    def revisionOf(answer: SpellingAnswer): Revision = answer.revision

    def isCurrent(answer: SpellingAnswer, document: DocumentRead): Boolean =
      BlockText.of(document, answer.block).text == answer.text

    def isEmpty(answer: SpellingAnswer): Boolean = answer.misspelt.isEmpty

    def forget(block: NodeId): Unit = ()

  private val blocks = new BlockDecorations[SpellingAnswer](
    analysis,
    (answer, document) => {
      val text = BlockText.of(document, answer.block)
      answer.misspelt.flatMap((start, end, _) => text.decoration(start, end, style))
    },
    schedule,
    budget
  )
  blocks.target = this

  /** Checks one block now, as the scheduler would. */
  def check(block: NodeId, revision: Revision, document: DocumentRead): SpellingAnswer =
    val text     = BlockText.of(document, block)
    val misspelt = Words.checked(text.text, options).flatMap { word =>
      text.startAt(word.start).filter(point => proofed(document, point.node)).flatMap { point =>
        val tag = language(document, point.node)
        Option.when(!ignoredWords(word.text) && checker.check(word.text, tag).contains(false))(
          (word.start, word.end, tag)
        )
      }
    }
    SpellingAnswer(block, revision, text.text, misspelt)

  /** The misspelt word at `point`, if one is underlined there. */
  def misspeltAt(point: Point): Option[Misspelling] =
    (layer, point) match
      case (Some(on), at: Point.Text) =>
        val document = on.session.document
        on.setOf(this)
          .inline
          .iterator
          .flatMap { decoration =>
            val pieces = DecorationSet.cut(document, decoration)
            val hit    = pieces.exists((run, segment) =>
              run == at.node && segment.start <= at.utf16Offset && at.utf16Offset <= segment.end
            )
            Option.when(hit) {
              val word = pieces.map { (run, segment) =>
                document
                  .node(run)
                  .collect { case text: TextNode => text.text }
                  .getOrElse("")
                  .slice(segment.start, segment.end)
              }.mkString
              Misspelling(
                decoration.from,
                decoration.to,
                word,
                language(document, decoration.from.node)
              )
            }
          }
          .nextOption()
      case _ => None

  /** Corrections for a misspelt word, the likeliest first. */
  def suggestions(misspelling: Misspelling, limit: Int = 8): Vector[String] =
    checker.suggest(misspelling.word, misspelling.language, limit)

  /** Stops marking `word` in this session, as Word's Ignore All does, and checks again. */
  def ignore(word: String): Unit =
    if !ignoredWords(word) then
      ignoredWords += word
      restart()

  /** The words [[ignore]] was told of. */
  def ignored: Set[String] = ignoredWords

  /** Checks every block again: the dictionary or the languages changed. */
  def restart(): Unit = blocks.restart()

  /** Runs the pending checks now. */
  def flush(): Unit = blocks.flush()

  /** The scheduler while the source is on a layer. */
  def scheduler: Option[BlockScheduler[SpellingAnswer]] = blocks.blocks

  def decorations(
      state: EditorState,
      previous: DecorationSet,
      commit: Option[Commit]
  ): DecorationSet = blocks.decorations(state, previous, commit)

  override def attached(layer: DecorationLayer): Unit =
    this.layer = Some(layer)
    blocks.attached(layer)

  override def detached(layer: DecorationLayer): Unit =
    blocks.detached(layer)
    if this.layer.contains(layer) then this.layer = None
