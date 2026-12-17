package ember.editor.page

import ember.editor.field.DatePattern
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.scalajs.js

/** The browser's clock for the date fields: JavaScript counts the days of the week from Sunday, 0,
  * the fields from Monday, 1, to Sunday, 7.
  */
final class PageClockSpec extends AnyFlatSpec with Matchers:

  "The page view's clock" should "give a Sunday the weekday 7" in {
    val sunday = PageView.partsOf(new js.Date(2026, 11, 20, 9, 30))
    sunday.weekday shouldBe 7
    (sunday.year, sunday.month, sunday.day, sunday.hour, sunday.minute) shouldBe (2026, 12, 20, 9,
      30)
    DatePattern.format(sunday, "dddd, d. MMMM yyyy", "de-DE") shouldBe "Sonntag, 20. Dezember 2026"
  }

  it should "give a Monday the weekday 1" in {
    PageView.partsOf(new js.Date(2026, 11, 21, 9, 30)).weekday shouldBe 1
  }
