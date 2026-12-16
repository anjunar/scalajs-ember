package ember.editor.codehighlighting

import ember.editor.code.CodeBlockNode
import ember.editor.core.*
import ember.editor.decoration.{BlockAnalysis, BlockScheduler, BlockSink}

/** Decides which code blocks need colours, asks for them, and throws away late answers.
  *
  * Since WL4 a view of `ember-decoration`'s [[BlockScheduler]] (C-WL14): the code blocks are the
  * blocks it analyses, the highlighter is the analysis, and a result is current while its text is
  * still the block's text.
  *
  * ==Derived view state, nothing else==
  *
  * X02's acceptance: "Highlighting ausblenden aendert kein Dokument/History." This class reads
  * commits and never writes one -- it has no transaction, no command and no state field. Its entire
  * state is which blocks are dirty and which revision was last asked for, and all of it can be
  * thrown away and rebuilt from the document (§5: ViewState is "vollstaendig aus Modell und
  * Mount-Konfiguration rekonstruierbar").
  *
  * ==What counts as stale==
  *
  * An answer is shown only if it answers the '''latest''' request for its block and its text is
  * still the block's text. The first catches a slow worker overtaken by a newer keystroke; the
  * second a result that arrives after a commit but before the flush that would have asked again.
  */
final class HighlightScheduler(
    session: EditorSession,
    highlighter: Highlighter,
    sink: HighlightSink,
    wake: () => Unit = () => ()
):

  private val blocks = new BlockScheduler[HighlightResult](
    session,
    HighlightScheduler.analysis(highlighter),
    new BlockSink[HighlightResult]:
      def show(answer: HighlightResult): Boolean = sink.show(answer)
      def clear(block: NodeId): Unit             = sink.clear(block)
    ,
    wake
  )

  def start(): Unit = blocks.start()

  def isDirty: Boolean = blocks.isDirty

  def dirtyBlocks: Set[NodeId] = blocks.dirtyBlocks

  def shownBlocks: Set[NodeId] = blocks.shownBlocks

  /** Answers that arrived too late to be shown. */
  def staleResults: Int = blocks.staleResults

  /** Asks for every dirty block. */
  def flush(): Unit = blocks.flush()

  def invalidate(block: NodeId): Unit = blocks.invalidate(block)

  def invalidateAll(): Unit = blocks.invalidateAll()

  def dispose(): Unit = blocks.dispose()

object HighlightScheduler:

  /** Code highlighting as a block analysis: code blocks, their text and language. */
  private def analysis(highlighter: Highlighter): BlockAnalysis[HighlightResult] =
    new BlockAnalysis[HighlightResult]:

      def covers(node: EditorNode, document: DocumentRead): Boolean =
        node.isInstanceOf[CodeBlockNode]

      def analyze(
          block: NodeId,
          revision: Revision,
          document: DocumentRead,
          reply: HighlightResult => Unit
      ): Subscription =
        document.node(block) match
          case Some(code: CodeBlockNode) =>
            highlighter.highlight(
              HighlightRequest(
                block,
                revision,
                code.info.language.map(_.value),
                CodeBlockNode.textOf(code, document)
              ),
              reply
            )
          case _ => Subscription.cancelled

      def blockOf(answer: HighlightResult): NodeId      = answer.block
      def revisionOf(answer: HighlightResult): Revision = answer.revision

      def isCurrent(answer: HighlightResult, document: DocumentRead): Boolean =
        document.node(answer.block).exists {
          case code: CodeBlockNode => CodeBlockNode.textOf(code, document) == answer.text
          case _                   => false
        }

      def isEmpty(answer: HighlightResult): Boolean = answer.skipped.isDefined

      def forget(block: NodeId): Unit = highlighter.forget(block)
