package ember.editor.table

import ember.editor.core.*
import ember.editor.history.HistoryCommands
import ember.editor.richtext.RichText
import ember.editor.table.TableTestKit.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.util.Random

/** Merged cells under the table commands (docs/WORD-LEVEL-PLAN.md, 5.5, D-WL10 and D-WL49): merge
  * and split, rows and columns through a merged area, Tab, the repair of spans that disagree with
  * the covered cells, and random edits that keep them in agreement.
  */
final class TableMergeSpec extends AnyFlatSpec with Matchers:

  "Merging a rectangle" should "give the first cell the spans, cover the others and gather the text" in {
    val (session, _) = grid(3, 3)
    cells(session, "c00", "c11")
    exec(session, TableCommands.MergeCells) shouldBe CommandResult.Handled
    merged(session) shouldBe "00¶01¶10¶11{2x2}|~|02 / ~|~|12 / 20|21|22"
    caretText(session) shouldBe "c00@2"
  }

  it should "leave out an empty first cell and empty cells" in {
    val (session, _) = grid(2, 3)
    exec(session, TableCommands.SelectCells, (NodeId("c00"), NodeId("c00")))
    exec(session, RichText.DeleteBackward)
    cells(session, "c01", "c01")
    exec(session, RichText.DeleteBackward)
    cells(session, "c00", "c02")
    exec(session, TableCommands.MergeCells)
    merged(session) shouldBe "02{1x3}|~|~ / 10|11|12"
  }

  it should "be one undo step" in {
    val (session, _) = grid(2, 2)
    val before       = merged(session)
    cells(session, "c00", "c10")
    exec(session, TableCommands.MergeCells)
    exec(session, HistoryCommands.Undo)
    merged(session) shouldBe before
  }

  it should "pass for a single cell and outside a cell selection" in {
    val (session, _) = grid(2, 2)
    cells(session, "c00", "c00")
    exec(session, TableCommands.MergeCells) shouldBe CommandResult.Pass
    caret(session, "c00-t", 0)
    exec(session, TableCommands.MergeCells) shouldBe CommandResult.Pass
  }

  "A cell selection" should "grow over every merged area it touches" in {
    val (session, _) = grid(3, 3)
    cells(session, "c01", "c12")
    exec(session, TableCommands.MergeCells)
    cells(session, "c10", "c21")
    session.selection.collect { case selection: TableSelection =>
      selection.cells(session.document).map(_.value)
    } shouldBe Some(Vector("c00", "c01", "c02", "c10", "c11", "c12", "c20", "c21", "c22"))
  }

  "Splitting" should "show the covered cells again, empty, and keep the text in the first" in {
    val (session, _) = grid(3, 3)
    cells(session, "c00", "c11")
    exec(session, TableCommands.MergeCells)
    exec(session, TableCommands.SplitCell) shouldBe CommandResult.Handled
    merged(session) shouldBe "00¶01¶10¶11||02 / ||12 / 20|21|22"
    exec(session, TableCommands.SplitCell) shouldBe CommandResult.Pass
  }

  "A row inserted inside a vertical area" should "belong to it" in {
    val (session, _) = grid(3, 2)
    cells(session, "c00", "c20")
    exec(session, TableCommands.MergeCells)
    cells(session, "c11", "c11")
    exec(session, TableCommands.InsertRow, RowPosition.Above)
    merged(session) shouldBe "00¶10¶20{4x1}|01 / ~| / ~|11 / ~|21"
  }

  "A row inserted below a merged cell" should "come after its last row" in {
    val (session, _) = grid(3, 2)
    cells(session, "c00", "c10")
    exec(session, TableCommands.MergeCells)
    caret(session, "c00-t", 0)
    exec(session, TableCommands.InsertRow, RowPosition.Below)
    merged(session) shouldBe "00¶10{2x1}|01 / ~|11 / | / 20|21"
  }

  "A column inserted inside a horizontal area" should "belong to it" in {
    val (session, _) = grid(2, 3)
    cells(session, "c00", "c02")
    exec(session, TableCommands.MergeCells)
    cells(session, "c11", "c11")
    exec(session, TableCommands.InsertColumn, ColumnPosition.Before)
    merged(session) shouldBe "00¶01¶02{1x4}|~|~|~ / 10||11|12"
  }

  "Deleting the first row of a vertical area" should "leave the area to the row below" in {
    val (session, _) = grid(3, 2)
    cells(session, "c00", "c20")
    exec(session, TableCommands.MergeCells)
    cells(session, "c01", "c01")
    exec(session, TableCommands.DeleteRow)
    merged(session) shouldBe "00¶10¶20{2x1}|11 / ~|21"
  }

  "Deleting a column through a horizontal area" should "shrink it" in {
    val (session, _) = grid(2, 3)
    cells(session, "c00", "c02")
    exec(session, TableCommands.MergeCells)
    cells(session, "c11", "c11")
    exec(session, TableCommands.DeleteColumn)
    merged(session) shouldBe "00¶01¶02{1x2}|~ / 10|12"
  }

  "Deleting a row with the caret in a merged cell" should "delete every row of it" in {
    val (session, _) = grid(3, 2)
    cells(session, "c00", "c10")
    exec(session, TableCommands.MergeCells)
    caret(session, "c00-t", 0)
    exec(session, TableCommands.DeleteRow)
    merged(session) shouldBe "20|21"
  }

  "Tab" should "skip the covered cells" in {
    val (session, _) = grid(2, 3)
    cells(session, "c00", "c01")
    exec(session, TableCommands.MergeCells)
    exec(session, TableCommands.MoveToCell, CellDirection.Next)
    caretText(session) shouldBe "c02@2"
    exec(session, TableCommands.MoveToCell, CellDirection.Previous)
    caretText(session) shouldBe "c00@2"
  }

  "Spans that disagree with the covered cells" should "be repaired after a change to a cell" in {
    val (session, _) = grid(2, 3)
    session.update { tx =>
      def set(id: String, format: FormatSet): Unit =
        tx.document.node(NodeId(id)).collect { case cell: TableCellNode => cell }.foreach { cell =>
          tx.replace(cell.id, cell.withFormat(format)): Unit
        }
      set("c00", FormatSet.of(ColumnSpan(3)))
      set("c01", FormatSet.of(Covered))
      set("c12", FormatSet.of(Covered))
    } shouldBe a[Right[?, ?]]
    merged(session) shouldBe "00{1x2}|~|02 / 10|11|12"
  }

  "Random edits" should "keep the spans and the covered cells in agreement" in {
    val commands = Vector("merge", "split", "row", "column", "delete-row", "delete-column")
    (1 to 25).foreach { seed =>
      val random       = new Random(seed)
      val (session, _) = grid(4, 4)
      (1 to 30).foreach { step =>
        val table = session.document.inDocumentOrder.collectFirst { case t: TableNode => t }
        table.flatMap(t => Tables.grid(session.document, t.id)).filter(_.rowCount > 0) match
          case None       => ()
          case Some(grid) =>
            val all    = grid.ordered.filterNot(_.covered).map(_.id)
            val anchor = all(random.nextInt(all.length))
            val focus  = all(random.nextInt(all.length))
            exec(session, TableCommands.SelectCells, (anchor, focus))
            commands(random.nextInt(commands.length)) match
              case "merge"      => exec(session, TableCommands.MergeCells)
              case "split"      => exec(session, TableCommands.SplitCell)
              case "row"        => exec(session, TableCommands.InsertRow, RowPosition.Below)
              case "column"     => exec(session, TableCommands.InsertColumn, ColumnPosition.After)
              case "delete-row" => if grid.rowCount > 2 then exec(session, TableCommands.DeleteRow)
              case "delete-column" =>
                if grid.columns > 2 then exec(session, TableCommands.DeleteColumn)
            withClue(s"seed $seed, step $step: ${merged(session)}")(agrees(session) shouldBe true)
      }
    }
  }

  /** Every covered cell belongs to an area and every first cell states the area it has. */
  private def agrees(session: EditorSession): Boolean =
    session.document.inDocumentOrder.collect { case t: TableNode => t }.forall { table =>
      Tables.grid(session.document, table.id).forall { grid =>
        grid.cells.zipWithIndex.forall { (cells, row) =>
          cells.length == grid.columns && cells.zipWithIndex.forall { (cell, column) =>
            if cell.covered then grid.originOf(row, column) != (row, column)
            else
              val (down, across) = grid.areas.getOrElse((row, column), (1, 1))
              cell.rowSpan == down && cell.columnSpan == across
          }
        }
      }
    }
