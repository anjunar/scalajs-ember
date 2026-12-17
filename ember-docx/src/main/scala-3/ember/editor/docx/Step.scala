package ember.editor.docx

import scala.concurrent.{ExecutionContext, Future}

/** A piece of work that may finish later (inflating and deflating are streams in the browser) and
  * may be refused (F-WL4-1). On the JVM it is complete when it returns.
  */
private[editor] final class Step[+A](val run: Future[Either[DocxError, A]]):

  def map[B](f: A => B)(using ExecutionContext): Step[B] = new Step(run.map(_.map(f)))

  def flatMap[B](f: A => Step[B])(using ExecutionContext): Step[B] =
    new Step(run.flatMap {
      case Left(error)  => Future.successful(Left(error))
      case Right(value) => f(value).run
    })

private[editor] object Step:

  def pure[A](value: A): Step[A] = new Step(Future.successful(Right(value)))

  def fail[A](error: DocxError): Step[A] = new Step(Future.successful(Left(error)))

  def of[A](either: Either[DocxError, A]): Step[A] = new Step(Future.successful(either))

  def from[A](future: Future[Either[DocxError, A]]): Step[A] = new Step(future)

  /** One step after the other, in order: the reads of a package share one account of bytes. */
  def traverse[A, B](values: Seq[A])(f: A => Step[B])(using ExecutionContext): Step[Vector[B]] =
    values.foldLeft(pure(Vector.empty[B])) { (done, value) =>
      done.flatMap(results => f(value).map(results :+ _))
    }
