package ember.editor.fxpage

import ember.editor.section.SectionStart
import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.{Files, Path}

/** Printing the pages through `PrinterJob` to Windows' PDF printer (5.7.7): one sheet per page on
  * screen, of the page's size, the text kept as text. Where that printer is not installed, the test
  * is cancelled; no other printer is ever printed to.
  */
final class FxPagePrintSpec extends AnyFunSuite:

  import FxPageFixture.*

  test("the pages print one sheet each, a landscape section on turned paper") {
    using(new FxPageFixture(4, breaks = Map(2 -> SectionStart.NextPage))) { f =>
      val printer = f.fx(FxPagePrinter.pdfPrinter)
      assume(printer.isDefined, "Microsoft Print to PDF is not installed")
      val pages  = f.fx(f.column.pageCount)
      val target = Path.of("target", "fx-page-print").toAbsolutePath
      Files.createDirectories(target)
      val file = target.resolve("pages.pdf")
      Files.deleteIfExists(file)
      val printed = f.fx(FxPagePrinter.toFile(f.column, file.toString, until = 3))
      assert(printed == Right(3), printed)
      // The printer writes the file after the job ends.
      val deadline = System.currentTimeMillis() + 30000
      while !(Files.exists(file) && Files.size(file) > 1000) && System
          .currentTimeMillis() < deadline
      do Thread.sleep(200)
      assert(Files.exists(file), s"$file")
      val bytes = new String(Files.readAllBytes(file), java.nio.charset.StandardCharsets.ISO_8859_1)
      assert(bytes.startsWith("%PDF"))
      assert("/Count 3".r.findFirstIn(bytes).isDefined, "three pages")
      assert(
        !bytes.contains("/Subtype /Image") && !bytes.contains("/Subtype/Image"),
        "text, no image"
      )
      assert(pages >= 3)
    }
  }

  test("the paper of a page: A4 upright, A4 turned, Letter") {
    FxPageFixture.using(new FxPageFixture(1)) { f =>
      val printer = f.fx(FxPagePrinter.pdfPrinter)
      assume(printer.isDefined, "Microsoft Print to PDF is not installed")
      f.fx {
        import javafx.print.{PageOrientation, Paper}
        assert(
          FxPagePrinter.paper(printer.get, 793.7, 1122.5) == (Paper.A4, PageOrientation.PORTRAIT)
        )
        assert(
          FxPagePrinter.paper(printer.get, 1122.5, 793.7) == (Paper.A4, PageOrientation.LANDSCAPE)
        )
        assert(FxPagePrinter.paper(printer.get, 816, 1056)._1 == Paper.NA_LETTER)
      }
    }
  }
