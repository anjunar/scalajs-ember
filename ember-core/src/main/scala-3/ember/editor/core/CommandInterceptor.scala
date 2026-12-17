package ember.editor.core

/** A step around the handlers of the commands (docs/WORD-LEVEL-PLAN.md, 5.9; C-WL17 and D-WL190).
  *
  * A handler of a command either takes the command or passes it on, and passing is free of side
  * effects (§12). That leaves no room for a handler that wants the command done as usual, with
  * something before or after it. Tracked changes are exactly that: a tracked insertion is the
  * standard insertion with `Inserted` among the marks of the typed text, a tracked change of format
  * the standard one with the previous value recorded beside it. A handler that cannot hand the
  * command on would have to carry a copy of every command it tracks.
  *
  * An interceptor sees every command dispatched in a session, with its payload. It may change the
  * draft, call `proceed` to run the interceptors installed after it and then the handlers, look at
  * what they did and change the draft again. It runs inside the transaction, on the scope the
  * handlers get, and is bound by their contract: nothing outside the draft, and `Pass` only when it
  * changed nothing, which `SessionConfig.strictCommands` checks as it checks the handlers. An
  * interceptor that has nothing to do with a command returns what `proceed` returns.
  *
  * Interceptors are installed on a running session ([[EditorSession.intercept]]), usually by an
  * extension's `install`, and run in the order they were installed: the first is the outermost.
  */
trait CommandInterceptor:

  /** Only for diagnosis. */
  def name: String

  /** Does what this interceptor does around `command`.
    *
    * @param proceed
    *   runs the rest: the interceptors installed after this one, then the handlers, and returns
    *   their result. At most once; not calling it means that this interceptor answers for the
    *   command alone.
    */
  def intercept[A](
      scope: TransformScope,
      command: EditorCommand[A],
      payload: A,
      proceed: () => CommandResult
  ): CommandResult

  /** The payload `proceed` hands on for `command`: the one given, unless this interceptor has the
    * rest of the chain do the command with another, as the review has a paste bring the text its
    * source showed, its tracked changes accepted. Asked once, before [[intercept]], which still
    * gets the payload as it was dispatched.
    */
  def handOn[A](scope: TransformScope, command: EditorCommand[A], payload: A): A = payload
