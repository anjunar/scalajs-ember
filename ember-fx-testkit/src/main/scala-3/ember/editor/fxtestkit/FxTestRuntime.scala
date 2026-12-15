package ember.editor.fxtestkit

import java.lang.ref.WeakReference
import java.util.concurrent.{CompletableFuture, ConcurrentLinkedQueue, ExecutionException, TimeUnit, TimeoutException}
import java.util.concurrent.atomic.AtomicBoolean
import javafx.application.Platform
import javafx.scene.Parent
import org.scalatest.Assertions.{cancel, fail}

/** Runs test code on the JavaFX application thread.
  *
  * A copy of `FxTestRuntime` from Scala EE UI's JavaFX test sources (1.1.0), which is not published
  * (XR-FX1 of docs/JAVAFX-PLAN.md asks for it as a test kit). Two changes: [[ensureStarted]]
  * cancels the test instead of failing it where the toolkit cannot start (no display), and the
  * toolkit does not exit when the last window closes.
  */
object FxTestRuntime {

  private val startupRequested = new AtomicBoolean(false)
  private val ready            = new CompletableFuture[Unit]()
  private val uncaught         = new ConcurrentLinkedQueue[Throwable]()

  private def initializeOnFxThread(): Unit = {
    if (!ready.isDone) {
      try {
        Platform.setImplicitExit(false)
        Thread.currentThread().setUncaughtExceptionHandler((_, error) => uncaught.add(error))
        ready.complete(())
      } catch {
        case error: Throwable => ready.completeExceptionally(error)
      }
    }
  }

  /** Starts the toolkit once; cancels the calling test where it cannot start. */
  def ensureStarted(): Unit = {
    if (Platform.isFxApplicationThread()) {
      startupRequested.set(true)
      initializeOnFxThread()
    } else if (startupRequested.compareAndSet(false, true)) {
      try {
        Platform.startup(() => initializeOnFxThread())
      } catch {
        case alreadyStarted: IllegalStateException =>
          try Platform.runLater(() => initializeOnFxThread())
          catch {
            case error: Throwable =>
              if (error ne alreadyStarted) error.addSuppressed(alreadyStarted)
              ready.completeExceptionally(error)
          }
        case error: Throwable => ready.completeExceptionally(error)
      }
    }
    try await(ready, TimeoutSeconds, "JavaFX Platform.startup")
    catch {
      case error: UnsupportedOperationException =>
        cancel(s"No JavaFX toolkit here: ${error.getMessage}")
      case error: UnsatisfiedLinkError => cancel(s"No JavaFX toolkit here: ${error.getMessage}")
    }
  }

  /** How long a test waits for the toolkit and for the FX thread. A whole build runs the JavaFX
    * modules' forks beside the Scala.js linker and Node; there the first window of a fork took more
    * than 15 s (the WL2 gate, docs/WORD-LEVEL-PLAN.md appendix L). A hang still fails, a minute
    * later.
    */
  val TimeoutSeconds: Long = 60L

  /** Runs `body` on the FX thread and waits for it; also reports what failed on that thread since.
    */
  def runOnFxAndWait[A](timeoutSeconds: Long = TimeoutSeconds)(body: => A): A = {
    ensureStarted()
    if (Platform.isFxApplicationThread()) body
    else {
      val completion = new CompletableFuture[A]()
      Platform.runLater { () =>
        val result =
          try Right(body)
          catch { case error: Throwable => Left(error) }

        Platform.runLater { () =>
          // Report all errors up to this checkpoint. The handler also records work between calls.
          val failure = Iterator
            .continually(uncaught.poll())
            .takeWhile(_ != null)
            .foldLeft(result.left.toOption) {
              case (Some(primary), error) =>
                if (primary ne error) primary.addSuppressed(error)
                Some(primary)
              case (None, error) => Some(error)
            }
          failure match {
            case Some(error) => completion.completeExceptionally(error)
            case None        => completion.complete(result.toOption.get)
          }
        }
      }
      await(completion, timeoutSeconds, "FX thread execution")
    }
  }

  private def await[A](future: CompletableFuture[A], timeoutSeconds: Long, operation: String): A =
    try future.get(timeoutSeconds, TimeUnit.SECONDS)
    catch {
      case error: ExecutionException => throw error.getCause
      case _: TimeoutException       =>
        fail(s"Timed out after ${timeoutSeconds}s waiting for $operation.")
    }

  def forceCssAndLayout(parent: Parent): Unit = {
    parent.applyCss()
    parent.layout()
  }

  /** Fails unless every reference is collected after a few garbage collections. */
  def assertCollectable(refs: WeakReference[?]*): Unit = {
    var attempt = 0
    while (refs.exists(_.get() != null) && attempt < 50) {
      val _ = new Array[Byte](256 * 1024)
      System.gc()
      // Give JavaFX cleaner/disposer a turn on the FX thread as well.
      if (ready.isDone && !Platform.isFxApplicationThread()) {
        runOnFxAndWait(timeoutSeconds = 2L) { () }
      }
      Thread.sleep(15)
      attempt += 1
    }
    refs.zipWithIndex.foreach { case (ref, idx) =>
      val leaked = ref.get()
      if (leaked != null) {
        fail(
          s"Leak check failed for reference #$idx (${leaked.getClass.getName}): still strongly reachable after GC."
        )
      }
    }
  }
}
