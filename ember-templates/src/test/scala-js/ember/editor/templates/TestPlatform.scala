package ember.editor.templates

import scala.concurrent.ExecutionContext

/** Scala.js: inflating is a stream, and its answer comes from the event loop. ScalaTest's own
  * serial context for asynchronous suites only runs what is already queued.
  */
object TestPlatform:
  val executionContext: ExecutionContext = scala.scalajs.concurrent.JSExecutionContext.queue
