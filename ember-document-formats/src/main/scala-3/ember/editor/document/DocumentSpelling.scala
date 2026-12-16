package ember.editor.document

import ember.editor.code.CodeBlockNode
import ember.editor.core.*
import ember.editor.decoration.{SpellChecker, SpellingDecorations, SpellingOptions}
import ember.editor.format.FormatMarkResolver

/** Spelling for the Word profile (docs/WORD-LEVEL-PLAN.md, 5.8): a [[SpellingDecorations]] source
  * that checks each run in the language its formatting resolves to (the `Language` mark, from the
  * run, its style or the document's defaults), leaves out the runs marked `NoProof` and the code
  * blocks, and ignores what Word ignores by default (words in capitals, words with digits,
  * addresses).
  *
  * The dictionary is the application's: a word list, or Hunspell's on JavaFX (`ember-fx-spelling`).
  * In the browser the native spell check needs none of this; an application that wants one
  * dictionary on both platforms hands the editor a checker.
  */
object DocumentSpelling:

  /** A spelling source over `checker` for documents of `resolver`'s profile.
    *
    * @param schedule
    *   runs the checks when there is work: the editor's next frame or idle time
    */
  def decorations(
      checker: SpellChecker,
      resolver: FormatMarkResolver,
      schedule: (() => Unit) => Unit = run => run(),
      options: SpellingOptions = SpellingOptions(),
      budget: Int = 200
  ): SpellingDecorations =
    def run(document: DocumentRead, id: NodeId) =
      val marks =
        document.node(id).collect { case text: TextNode => text.marks }.getOrElse(MarkSet.empty)
      resolver.contextOf(document).textWith(document, id, marks)
    new SpellingDecorations(
      checker,
      language = (document, id) => run(document, id).language.map(_.value),
      skip = (node, _) => node.isInstanceOf[CodeBlockNode],
      proofed = (document, id) => !run(document, id).noProof,
      options = options,
      schedule = schedule,
      budget = budget
    )
