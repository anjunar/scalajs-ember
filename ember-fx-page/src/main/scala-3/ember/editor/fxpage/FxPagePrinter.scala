package ember.editor.fxpage

import javafx.print.{PageLayout as PrintLayout, PageOrientation, Paper, Printer, PrinterJob}
import javafx.scene.transform.Scale
import javafx.stage.Window

import scala.jdk.CollectionConverters.*

/** Printing the pages of a page view through `PrinterJob` (docs/WORD-LEVEL-PLAN.md, 5.7.7): one
  * `printPage` per page box, so that the printed pages are the pages on screen. A PDF comes from a
  * PDF printer; `JobSettings.setOutputFile` names its file, and no dialog is needed.
  *
  * A page box is drawn in pixels at 96 per inch and a printer counts points, 72 per inch: each box
  * is scaled for its print. A printed node keeps its place in its parent, so the box is moved to
  * the origin while it prints; a page the cull hides is shown for its print (F-WL3-11). On the
  * JavaFX application thread.
  */
object FxPagePrinter:

  /** The paper of a page of `width` by `height` pixels: one of the printer's own that size, else a
    * paper of that size, upright or turned.
    */
  def paper(printer: Printer, width: Double, height: Double): (Paper, PageOrientation) =
    val (w, h)        = (width * 72 / 96, height * 72 / 96)
    val landscape     = w > h
    val (short, long) = if landscape then (h, w) else (w, h)
    val known         = Vector(Paper.A4, Paper.A5, Paper.A3, Paper.NA_LETTER, Paper.LEGAL) ++
      printer.getPrinterAttributes.getSupportedPapers.asScala.toVector
    val paper = known
      .find(p => math.abs(p.getWidth - short) < 2 && math.abs(p.getHeight - long) < 2)
      .getOrElse(Paper.A4)
    (paper, if landscape then PageOrientation.LANDSCAPE else PageOrientation.PORTRAIT)

  /** A page layout without margins of the printer's own: a page box has its margins. */
  def layout(printer: Printer, width: Double, height: Double): PrintLayout =
    val (sheet, orientation) = paper(printer, width, height)
    try printer.createPageLayout(sheet, orientation, 0, 0, 0, 0)
    catch
      case _: IllegalArgumentException =>
        printer.createPageLayout(sheet, orientation, Printer.MarginType.HARDWARE_MINIMUM)

  /** Prints pages of a column to a job and ends it: the column's pages from `from` up to `until`
    * (all by default). The column composes first, so that every page is there. The number of pages
    * printed, or why it failed.
    */
  def print(
      column: FxPageColumn,
      job: PrinterJob,
      from: Int = 0,
      until: Int = Int.MaxValue
  ): Either[String, Int] =
    column.paginate()
    val last    = math.min(until, column.pageCount)
    var printed = 0
    var failed  = false
    (from until last).foreach { index =>
      if !failed then
        val box     = column.page(index)
        val page    = layout(job.getPrinter, box.geometry.width, box.geometry.height)
        val visible = box.isVisible
        val scale   = new Scale(72.0 / 96.0, 72.0 / 96.0)
        box.setVisible(true)
        box.getTransforms.add(scale)
        box.setTranslateX(-box.getLayoutX)
        box.setTranslateY(-box.getLayoutY)
        try if job.printPage(page, box) then printed += 1 else failed = true
        finally
          box.setTranslateX(0)
          box.setTranslateY(0)
          box.getTransforms.remove(scale)
          box.setVisible(visible)
    }
    if failed then
      job.cancelJob()
      Left(s"printPage failed after $printed pages: ${job.getJobStatus}")
    else if job.endJob() then Right(printed)
    else Left(s"endJob failed: ${job.getJobStatus}")

  /** Asks the user for a printer, with the platform's dialog over `owner`, and prints a column's
    * pages: whether they printed, `false` where the user cancelled, or why not.
    */
  def ask(column: FxPageColumn, owner: Window): Either[String, Boolean] =
    val job = PrinterJob.createPrinterJob()
    if job == null then Left("No printer is installed.")
    else if !job.showPrintDialog(owner) then
      job.cancelJob()
      Right(false)
    else print(column, job).map(_ => true)

  /** Prints a column's pages to a file through a printer that writes files, without a dialog: the
    * given printer, or else the platform's PDF printer.
    */
  def toFile(
      column: FxPageColumn,
      path: String,
      printer: Option[Printer] = None,
      from: Int = 0,
      until: Int = Int.MaxValue
  ): Either[String, Int] =
    printer.orElse(pdfPrinter) match
      case None         => Left("No PDF printer is installed.")
      case Some(target) =>
        val job = PrinterJob.createPrinterJob(target)
        if job == null then Left("No printer job could be made.")
        else
          job.getJobSettings.setJobName("Ember pages")
          job.getJobSettings.setOutputFile(path)
          print(column, job, from, until)

  /** Windows' own PDF printer, if it is installed. */
  def pdfPrinter: Option[Printer] =
    Printer.getAllPrinters.asScala.find(_.getName == "Microsoft Print to PDF")
