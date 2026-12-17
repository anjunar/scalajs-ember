package ember.editor.toolbar

import ember.editor.core.*

/** Rows and columns picked on a grid: the size of a new table (docs/RIBBON-PLAN.md, 5.6). A ribbon
  * draws it as a button that opens the grid. The toolbars skip the kind.
  *
  * @param choose
  *   takes the rows, then the columns, each from 1
  * @param rows
  *   the rows the grid shows
  * @param columns
  *   the columns the grid shows
  */
final class ToolbarGrid(
    val id: String,
    val label: String,
    val state: () => CommandState,
    val choose: (Int, Int) => Either[EditorError, Unit],
    val rows: Int = 8,
    val columns: Int = 10,
    val icon: Option[String] = None
) extends ToolbarItem
