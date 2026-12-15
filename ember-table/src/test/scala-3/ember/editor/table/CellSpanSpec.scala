package ember.editor.table

import ember.editor.core.*
import ember.editor.richtext.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** The cell span vocabulary of C-WL7 (docs/WORD-LEVEL-PLAN.md, 5.5): spans as properties of the
  * first cell, covered cells in place, and what the descriptors refuse.
  */
final class CellSpanSpec extends AnyFlatSpec with Matchers:

  private def cell(format: FormatSet): TableCellNode =
    TableCellNode(NodeId("c"), Vector.empty, format = format)

  /** Replaces a cell of the test kit's table and returns what the session said. */
  private def replace(id: String, change: TableCellNode => EditorNode): Either[UpdateError, Unit] =
    val (session, _) = TableTestKit.open()
    val existing     = session.document.node(NodeId(id)).collect { case value: TableCellNode =>
      value
    }
    session.update(tx => tx.replace(NodeId(id), change(existing.get)): Unit).map(_ => ())

  private def reasons(result: Either[UpdateError, Unit]): Vector[String] = result match
    case Left(UpdateError.InvalidDocument(violations)) => violations.map(_.message)
    case other                                         => fail(other.toString)

  "A cell" should "span one column and one row and be uncovered without the properties" in {
    val plain = cell(FormatSet.empty)
    (plain.columnSpan, plain.rowSpan, plain.covered) shouldBe (1, 1, false)
  }

  it should "read its spans and whether it is covered from its format" in {
    val anchor = cell(FormatSet.of(ColumnSpan(2), RowSpan(3)))
    (anchor.columnSpan, anchor.rowSpan, anchor.covered) shouldBe (2, 3, false)
    cell(FormatSet.of(Covered)).covered shouldBe true
  }

  "The table extension" should "describe the three properties" in {
    val (session, _) = TableTestKit.open()
    val known        = session.document.schema.propertyTypes
    val ids          = Vector(ColumnSpan.propertyId, RowSpan.propertyId, CoveredType.propertyId)
    ids.filterNot(known.knows) shouldBe empty
  }

  "A merged area" should "be accepted as spans on its first cell and covered cells in place" in {
    // The test kit's first row: c00 spans both columns and covers c01.
    val (session, _) = TableTestKit.open()
    val result       = session.update { tx =>
      val document = tx.document
      Vector("c00" -> FormatSet.of(ColumnSpan(2)), "c01" -> FormatSet.of(Covered)).foreach {
        (id, format) =>
          document.node(NodeId(id)).collect { case value: TableCellNode => value }.foreach {
            value => tx.replace(value.id, value.withFormat(format)): Unit
          }
      }
    }
    result.isRight shouldBe true
    TableTestKit.table(session) shouldBe "*A|*B / 1|2"
  }

  "A span below two" should "be refused: one is spelled by leaving the span out" in {
    reasons(replace("c00", _.withFormat(FormatSet.of(ColumnSpan(1))))) shouldBe Vector(
      "A column span is two or more; one is the absence of the span."
    )
    reasons(replace("c00", _.withFormat(FormatSet.of(RowSpan(0))))) shouldBe Vector(
      "A row span is two or more; one is the absence of the span."
    )
  }

  "A covered cell" should "span nothing itself" in {
    reasons(replace("c01", _.withFormat(FormatSet.of(Covered, ColumnSpan(2))))) shouldBe Vector(
      "A covered cell spans nothing itself."
    )
  }

  "A span or a cover" should "be refused on anything but a cell" in {
    val (session, _) = TableTestKit.open()
    val result       = session.update(
      _.replace(
        NodeId("p0"),
        ParagraphNode(
          NodeId("p0"),
          Vector(NodeId("p0-t")),
          FormatSet.of(ColumnSpan(2), Covered)
        )
      ): Unit
    )
    reasons(result.map(_ => ())) should contain theSameElementsAs Vector(
      "Only a table cell spans columns.",
      "Only a table cell is covered."
    )
  }
