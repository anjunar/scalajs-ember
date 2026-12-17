package ember.editor.ribbon

import ember.editor.toolbar.ToolbarGroup
import org.scalatest.funsuite.AnyFunSuite

/** The table of docs/RIBBON-PLAN.md, 6.2: which tabs are in the strip and which is selected. */
final class RibbonContextsSpec extends AnyFunSuite:

  private val items = new RibbonTesting()

  private def tab(id: String, context: Option[ContextSelect] = None) = new RibbonTab(
    id,
    id,
    Vector(
      new RibbonGroup(id, id, Vector(GroupLayout.of(Column.stack(new Control.Button(s"do-$id")))))
    ),
    context.map(select => new RibbonContext(id, () => false, select))
  )

  private val tabs =
    val definition = new Ribbon(
      Vector(
        tab("home"),
        tab("insert"),
        tab("table", Some(ContextSelect.Never)),
        tab("picture", Some(ContextSelect.OnActivate)),
        tab("header", Some(ContextSelect.OnEnter))
      ),
      Vector.empty
    )
    val actions = definition.tabs.map(t => items.action(s"do-${t.id}"))
    RibbonResolver.resolve(definition, Vector(ToolbarGroup("all", actions))).tabs

  private val start = TabSelection("insert")

  private def strip(state: TabSelection) =
    RibbonContexts.strip(tabs, state.active).map(_.id)

  private def update(state: TabSelection, holds: String*) =
    val (next, appeared) = RibbonContexts.update(tabs, state, holds.toSet)
    (next, appeared.map(_.id))

  test("the caret enters a table: the tab appears at the end and waits") {
    val (next, appeared) = update(start, "table")
    assert(strip(next) == Vector("home", "insert", "table"))
    assert(next.selected == "insert" && appeared == Vector("table"))
    // Heard of once.
    assert(update(next, "table") == (next, Vector.empty))
    assert(update(next)._1.selected == "insert")
  }

  test("the caret leaves the table while its tab is selected: the tab before it comes back") {
    val inside = RibbonContexts.select(tabs, update(start, "table")._1, "table")
    assert(inside.selected == "table")
    assert(update(inside)._1.selected == "insert")
    assert(strip(update(inside)._1) == Vector("home", "insert"))
  }

  test("a picture's tab waits for a double click") {
    val picked = update(start, "picture")._1
    assert(picked.selected == "insert")
    assert(RibbonContexts.activate(tabs, picked, "picture").selected == "picture")
    // A table does not, and a context that does not hold has no tab to select.
    assert(RibbonContexts.activate(tabs, update(start, "table")._1, "table").selected == "insert")
    assert(RibbonContexts.activate(tabs, start, "picture").selected == "insert")
  }

  test("a header is entered and left: its tab, then the tab before") {
    val (inside, appeared) = update(start, "header")
    assert(inside.selected == "header" && appeared == Vector("header"))
    assert(update(inside)._1.selected == "insert")
  }

  test("a table in a header: both tabs in the definition's order, entering wins over waiting") {
    val both = update(start, "header", "table")._1
    assert(strip(both) == Vector("home", "insert", "table", "header"))
    assert(both.selected == "header")
    val table = RibbonContexts.select(tabs, both, "table")
    // The table goes: the header is still there and was selected before it.
    val left = update(table, "header")._1
    assert(left.selected == "header")
    assert(update(left)._1.selected == "insert")
    // Both go at once.
    assert(update(table)._1.selected == "insert")
  }

  test("a tab that is not in the strip is not selected") {
    assert(RibbonContexts.select(tabs, start, "table") == start)
    assert(RibbonContexts.select(tabs, start, "nowhere") == start)
    assert(RibbonContexts.select(tabs, start, "home").selected == "home")
  }
