package ember.editor.fxpage

import ember.editor.core.*
import ember.editor.field.{FieldCommands, FieldKind, MergeData}
import ember.editor.merge.MailMerge
import ember.editor.richtext.{ParagraphNode, RichText}
import ember.editor.section.SectionNode
import org.scalatest.funsuite.AnyFunSuite

/** The mail merge in the JavaFX page view (docs/WORD-LEVEL-PLAN.md, 5.13; WL10), the twins of the
  * browser's page-mailings.spec.mjs: the merge fields show the previewed record on the pages and
  * their names without one, and a merged document puts every record on pages of its own.
  */
final class FxMailMergeSpec extends AnyFunSuite:

  import FxPageFixture.*

  private val data = MergeData(
    Vector("Vorname", "Name"),
    Vector(Vector("Ada", "Lovelace"), Vector("Grace", "Hopper"), Vector("Alan", "Turing"))
  )

  // The first paragraph of the body and its first run.
  private def firstParagraph(f: FxPageFixture): (NodeId, NodeId) = f.fx {
    val document = f.editor.session.document
    val id       = document
      .childrenOf(document.rootId)
      .find(id => document.node(id).exists(_.isInstanceOf[ParagraphNode]))
      .get
    (id, document.childrenOf(id).head)
  }

  private def labels(f: FxPageFixture, paragraph: NodeId): Vector[String] = f.fx(
    FxPageColumn.atomLabelsIn(f.editor.view.textBlock(paragraph).get.flow).map(_.value)
  )

  private def withField(f: FxPageFixture): NodeId =
    val (paragraph, run) = firstParagraph(f)
    f.fx(
      f.editor.session.update(_.select(RangeSelection.caret(Point.textBefore(run, 0))): Unit)
    )
    f.settle()
    f.dispatch(FieldCommands.SetMergeData, data)
    f.dispatch(FieldCommands.InsertField, FieldKind.MergeField("Vorname"))
    paragraph

  test("the merge fields show the previewed record, and their names without one") {
    using(new FxPageFixture(1)) { f =>
      val paragraph = withField(f)
      assert(labels(f, paragraph) == Vector("«Vorname»"))
      f.dispatch(FieldCommands.PreviewMerge, Some(0))
      assert(labels(f, paragraph) == Vector("Ada"))
      f.dispatch(FieldCommands.PreviewMerge, Some(2))
      assert(labels(f, paragraph) == Vector("Alan"))
      assert(f.sound().isEmpty, f.sound())
      f.dispatch(FieldCommands.PreviewMerge, None)
      assert(labels(f, paragraph) == Vector("«Vorname»"))
      assert(f.sound().isEmpty, f.sound())
    }
  }

  test("a merged document puts every record on pages of its own") {
    using(new FxPageFixture(1)) { f =>
      withField(f)
      val blocks =
        f.fx(f.editor.session.document.childrenOf(f.editor.session.document.rootId).length)
      f.fx {
        val merged = MailMerge.merge(f.editor.session.document).fold(e => fail(e.render), identity)
        f.editor.session.update(_.restore(merged, RichText.caretAtStart(merged)): Unit)
      }
      f.settle()
      f.fx {
        val document = f.editor.session.document
        val children = document.childrenOf(document.rootId)
        assert(children.length == blocks * 3 + 2)
        val layout        = f.column.layout
        def page(at: Int) = layout.pagesOf(children(at)).head
        assert(page(blocks + 1) > page(blocks - 1))
        assert(page(2 * blocks + 2) > page(2 * blocks))
        assert(children.count(id => document.node(id).exists(_.isInstanceOf[SectionNode])) == 2)
      }
      assert(f.sound().isEmpty, f.sound())
    }
  }
