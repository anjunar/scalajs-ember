import java.util.concurrent.ConcurrentHashMap

import scala.jdk.CollectionConverters.*

import org.scalajs.sbtplugin.ScalaJSPlugin.autoImport.*
import org.scalajs.testing.adapter.TestAdapter
import sbt.*
import sbt.Keys.*

/** The Node processes of a Scala.js project's tests, closed as soon as the project's tests end.
  *
  * The Scala.js plugin keeps every test adapter, and with it a Node process for each thread that
  * ran tests of the project, until the whole command ends (its `onComplete`). Under one
  * `Test/testOnly *` over the build that was 138 Node processes with 9.5 GB at once, beside the sbt
  * JVM's 8 GB: more than the 16 GB of a GitHub runner, which lost the CI's test step twice
  * (F-DX1-7). Here a project's adapters are closed when its test task reports its results, so
  * its Node processes live as long as its tests; whatever a broken run leaves is closed when the
  * command ends, as before. Replayed on four processors, the step peaked at 5.9 GB with 32 Node
  * processes, and took 166 s instead of 332 s.
  *
  * The loading is the plugin's own (`loadedTestFrameworks` in `ScalaJSPluginInternal`), without its
  * checks for a forked or empty test configuration, which no project of this build has.
  */
object JsTestAdapters {

  private val open = new ConcurrentHashMap[String, List[TestAdapter]]()

  private def register(project: String, adapter: TestAdapter): TestAdapter = {
    open.merge(project, List(adapter), (kept, added) => added ++ kept)
    adapter
  }

  /** Closes the adapters of one project. */
  def close(project: String): Unit =
    Option(open.remove(project)).foreach(_.foreach(_.close()))

  /** Closes every adapter still open. */
  def closeAll(): Unit =
    open.keySet.asScala.toList.foreach(close)

  /** The settings of a Scala.js project: its tests' adapter, closed when its tests end. */
  val settings: Seq[Setting[?]] = Seq(
    Test / loadedTestFrameworks := Def.uncached {
      val project    = thisProject.value.id
      val input      = (Test / jsEnvInput).value
      val frameworks = (Test / testFrameworks).value
      val log        = (Test / streams).value.log
      val config     = TestAdapter
        .Config()
        .withLogger((Test / scalaJSLoggerFactory).value(log))
        .withEnv((Test / envVars).value)
      val adapter = register(project, new TestAdapter((Test / jsEnv).value, input, config))
      val loaded  = adapter.loadFrameworks(frameworks.map(_.implClassNames.toList).toList)
      frameworks.zip(loaded).collect { case (framework, Some(found)) => (framework, found) }.toMap
    },
    Test / testResultLogger := closing((Test / testResultLogger).value, thisProject.value.id),
    Test / testFull / testResultLogger :=
      closing((Test / testFull / testResultLogger).value, thisProject.value.id)
  )

  // The last step of a test task, after the runners are done: a cleanup of the test options runs
  // before `Runner.done`, which still needs the adapter.
  private def closing(inner: TestResultLogger, project: String): TestResultLogger =
    TestResultLogger((log, results, taskName, cached) =>
      try inner.run(log, results, taskName, cached)
      finally close(project)
    )

  /** For the build's global settings: what a broken run leaves, closed when the command ends. */
  val global: Seq[Setting[?]] = Seq(
    // sbt runs the hook itself; no setting or task of the build reads it.
    Global / excludeLintKeys += onComplete,
    Global / onComplete := {
      val previous = (Global / onComplete).value
      () => {
        previous()
        closeAll()
      }
    }
  )
}
