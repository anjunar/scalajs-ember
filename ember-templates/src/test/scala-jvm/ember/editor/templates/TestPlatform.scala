package ember.editor.templates

import scala.concurrent.ExecutionContext

/** The JVM: every read is done when it returns; any context will do. */
object TestPlatform:
  val executionContext: ExecutionContext = ExecutionContext.global
