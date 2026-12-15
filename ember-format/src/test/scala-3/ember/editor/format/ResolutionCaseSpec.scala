package ember.editor.format

import ember.editor.core.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** The resolution cases of spike S-WL5 against the prototype of `FormatResolver`.
  *
  * Every case runs under every combination of answers to the open questions: 512 resolvers. A case
  * that expects one result has to get it from all of them, so that none depends on a point the
  * standard leaves open without saying so. A case that turns on a question has to get the one
  * result from the 256 resolvers that answer it literally and the other from the 256 that do not.
  */
final class ResolutionCaseSpec extends AnyFlatSpec with Matchers:

  private def resolved(entry: ResolutionCase, readings: Readings, like: Outcome): Outcome =
    val resolver = FormatResolver(entry.sheet, entry.numberings.source, FormatMarks.types, readings)
    like match
      case _: Outcome.Block      => Outcome.Block(resolver.paragraph(entry.paragraph).format)
      case _: Outcome.Marks      => Outcome.Marks(resolver.run(entry.paragraph, entry.run).marks)
      case _: Outcome.Tabs       => Outcome.Tabs(resolver.paragraph(entry.paragraph).tabStops)
      case _: Outcome.NumberedAs =>
        Outcome.NumberedAs(resolver.paragraph(entry.paragraph).numbering)
      case _: Outcome.Label => Outcome.Label(resolver.paragraph(entry.paragraph).labelMarks)
      case _: Outcome.Cell  =>
        Outcome.Cell(
          entry.paragraph.place.fold(FormatSet.empty)(place => resolver.cell(place).format)
        )
      case Outcome.LinkedLevel(definition, style, _) =>
        Outcome.LinkedLevel(definition, style, entry.numberings.levelLinkedTo(definition, style))

  private def said(readings: Readings): String =
    if readings.other.isEmpty then "every question read literally"
    else readings.other.toVector.sortBy(_.ordinal).mkString("read the other way: ", ", ", "")

  ResolutionCases.all.foreach { entry =>
    s"${entry.id}, ${entry.title}," should "resolve as written under every reading of the open questions" in {
      Readings.all.foreach { readings =>
        entry.expect.foreach {
          case Expect.Always(outcome) =>
            withClue(s"${entry.id}, ${said(readings)}: ")(
              resolved(entry, readings, outcome) shouldBe outcome
            )
          case Expect.Depends(question, literal, other) =>
            val wanted = if readings(question) then other else literal
            withClue(s"${entry.id}, ${said(readings)}: ")(
              resolved(entry, readings, wanted) shouldBe wanted
            )
        }
      }
    }
  }

  "The cases" should "have an id each, a source each, and something to expect" in {
    val ids = ResolutionCases.all.map(_.id)
    ids.distinct shouldBe ids
    ResolutionCases.all.foreach { entry =>
      withClue(entry.id)(entry.source should not be empty)
      withClue(entry.id)(entry.expect should not be empty)
    }
  }

  they should "turn on a question only where its two readings differ, and on every question at least once" in {
    val turning = ResolutionCases.all.flatMap(entry =>
      entry.expect.collect { case depends: Expect.Depends => entry.id -> depends }
    )
    turning.foreach { (id, depends) => withClue(id)(depends.literal should not be depends.other) }
    turning.map(_._2.question).toSet shouldBe Question.values.toSet
  }

  they should "be the fixtures the plan names: 83 in nine groups" in {
    ResolutionCases.all
      .groupBy(_.id.takeWhile(_ != '-'))
      .view
      .mapValues(_.length)
      .toMap shouldBe Map(
      "DEF" -> 7,
      "PAR" -> 11,
      "CHR" -> 5,
      "TOG" -> 12,
      "LNK" -> 4,
      "TBL" -> 19,
      "NUM" -> 12,
      "TAB" -> 8,
      "OFF" -> 5
    )
  }

  "The readings" should "be every combination of answers" in {
    Readings.all.length shouldBe 512
    Readings.all.distinct.length shouldBe 512
    Readings.all should contain(Readings.literal)
    Readings.all should contain(Readings.ember)
  }
