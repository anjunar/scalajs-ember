package ember.editor.fxpage

import ember.editor.core.*
import ember.editor.fx.*
import javafx.scene.input.KeyCode
import org.scalatest.funsuite.AnyFunSuite

/** The owner's requirement of 2026-12-15: a mode without visible pages, one continuous surface (a
  * mail composer). The page view and FX3's flow view swap at runtime over one session; the
  * selection and the history stay.
  */
final class FxPageSwapSpec extends AnyFunSuite:

  test("page view and flow view swap over one session; selection and history stay") {
    FxPageFixture.using(new FxPageFixture(6)) { f =>
      val (id, page)  = f.split
      val (_, to1)    = f.range(id, 0)
      val (from2, _)  = f.range(id, 1)
      val original    = f.text(id)
      val pagesBefore = f.fx(f.column.pageCount)
      assert(f.fx(f.editor.paged))

      // An edit on the first part, then a selection across the page edge.
      f.caretAt(id, to1 - 20)
      f.typeText("ABC")
      val typed = f.text(id)
      assert(typed == original.patch(to1 - 20, "ABC", 0))
      f.select((id, to1 - 10), (id, from2 + 12))
      val selected = f.selection
      assert(selected.contains(((id, to1 - 10), (id, from2 + 12))))
      val history = f.fx(f.editor.history.state.undo.size)

      // Flow view: no pages, the same selection drawn, the same text.
      f.show(paged = false)
      assert(!f.fx(f.editor.paged))
      assert(f.fx(f.editor.view.rootView.exists(_.isInstanceOf[FxPageColumn])) == false)
      assert(f.fx(f.editor.view.textBlock(id).map(_.fragments.size)).contains(1))
      assert(f.selection == selected)
      assert(f.fx(f.editor.view.selectionElements.nonEmpty))
      assert(f.text(id) == typed)
      assert(f.fx(f.editor.history.state.undo.size) == history)

      // Undo in the flow view takes back the edit made in the page view.
      f.key(KeyCode.Z, shortcut = true)
      assert(f.text(id) == original)
      f.key(KeyCode.Y, shortcut = true)
      assert(f.text(id) == typed)

      // An edit in the flow view, then back to pages: the paragraph splits again, undo takes the
      // flow view's edit back.
      f.caretAt(id, from2 + 5)
      f.typeText("XY")
      val flowTyped = f.text(id)
      f.show(paged = true)
      assert(f.fx(f.editor.paged))
      assert(f.text(id) == flowTyped)
      assert(f.caret.contains((id, from2 + 7)))
      assert(f.fx(f.editor.view.textBlock(id).map(_.fragments.size)).contains(2))
      assert(f.fx(f.column.pageCount) == pagesBefore)
      assert(f.sound().isEmpty, f.sound())
      f.key(KeyCode.Z, shortcut = true)
      assert(f.text(id) == typed)
      f.key(KeyCode.Z, shortcut = true)
      assert(f.text(id) == original)
      assert(f.sound().isEmpty, f.sound())
      assert(f.fx(f.editor.errors).isEmpty)
      info(s"split paragraph ${id.value} on pages $page-${page + 1}, swapped twice")
    }
  }
