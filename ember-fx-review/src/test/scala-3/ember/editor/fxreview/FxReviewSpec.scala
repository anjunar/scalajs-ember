package ember.editor.fxreview

import com.anjunar.scalaee.ui.component.{AbstractComponent, Runtime}
import com.anjunar.scalaee.ui.javafx.component.FxRuntime
import com.anjunar.scalaee.ui.javafx.layout.VBox
import com.anjunar.scalaee.ui.javafx.stage.SceneComponent
import ember.editor.actions.ActionText
import ember.editor.core.*
import ember.editor.document.DocumentProfile
import ember.editor.fxdocumentcontrol.{FxDocumentEditor, FxDocumentEditorOptions}
import ember.editor.fxtestkit.FxTestRuntime
import ember.editor.review.*
import ember.editor.reviewactions.ReviewViewState
import ember.editor.richtext.RichText
import javafx.scene.control.ScrollPane
import javafx.scene.layout.HBox
import javafx.scene.shape.Rectangle
import javafx.stage.Stage
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

import scala.jdk.CollectionConverters.*

/** The review in the JavaFX document editor (WL8, D-WL202): the group, the display, the change bars
  * and the pane, over a real editor.
  */
final class FxReviewSpec extends AnyFunSuite with Matchers:

  private val alice = Author("alice", "Alice Example", "AE")

  private def fx[A](body: => A): A = FxTestRuntime.runOnFxAndWait()(body)

  test("the review shows its display, its change bars and its pane in the JavaFX editor") {
    val state                    = new ReviewViewState()
    var stage: Stage             = null
    var root: AbstractComponent  = null
    var editor: FxDocumentEditor = null
    fx {
      stage = new Stage()
      root = FxRuntime.mountRootStage(stage, "Review", 1100, 600, show = true)(new VBox)
      val box = root.children.head.asInstanceOf[SceneComponent].children.head.asInstanceOf[VBox]
      editor = FxDocumentEditor
        .create(
          None,
          FxDocumentEditorOptions(
            text = ActionText.German,
            profile = new DocumentProfile(
              additions = Vector(
                Review.addition(
                  ReviewSettings(
                    authors = AuthorProvider.fixed(alice),
                    clock = ReviewClock.fixed(Timestamp(1_800_000_000_000L))
                  )
                )
              )
            ),
            additions = Vector(new FxReview(state))
          )
        )
        .fold(error => throw new AssertionError(error), identity)
      Runtime.mount(editor, box)
    }
    def settle(): Unit = fx(FxTestRuntime.forceCssAndLayout(stage.getScene.getRoot))
    settle()
    try
      val session = editor.session
      val block   = fx(session.document.childrenOf(session.document.rootId).head)
      fx {
        session.update(_.select(RangeSelection.caret(Point.childrenBefore(block, 0))): Unit)
        session.dispatch(RichText.InsertText, "Alt.").fold(e => fail(e.render), identity)
        editor.toolbar.button("track-changes").get.fire()
        TrackChangesNode.isOn(session.document) shouldBe true
        session.dispatch(RichText.InsertText, " Neu.").fold(e => fail(e.render), identity)
      }
      settle()
      def shownText: String = fx(editor.editor.view.textBlock(block).get.plainText)
      def bars: Int         = fx {
        stage.getScene.getRoot
          .lookupAll("*")
          .asScala
          .count {
            case bar: Rectangle => bar.getFill == FxReview.BarColor
            case _              => false
          }
      }
      shownText shouldBe "Alt. Neu."
      bars shouldBe 1
      // Original hides what was inserted; the caret's point stays in the model.
      fx(state.display = ReviewDisplay.Original)
      settle()
      shownText shouldBe "Alt."
      fx(state.display = ReviewDisplay.Final)
      settle()
      shownText shouldBe "Alt. Neu."
      bars shouldBe 0
      // The pane: on the right of the document, with the change and its buttons.
      fx(state.paneShown = true)
      settle()
      val pane = fx(stage.getScene.getRoot.lookup(".ember-review-pane").asInstanceOf[ScrollPane])
      pane should not be null
      fx(pane.getParent.isInstanceOf[HBox]) shouldBe true
      val texts = fx(
        pane.getContent.lookupAll(".label").asScala.collect { case l: javafx.scene.control.Label =>
          l.getText
        }
      )
      texts should contain("Alice Example, 2027-01-15 08:00")
      texts should contain("Eingefügt")
      fx {
        pane.getContent
          .lookupAll(".button")
          .asScala
          .collect { case b: javafx.scene.control.Button if b.getText == "Annehmen" => b }
          .head
          .fire()
      }
      settle()
      ReviewOverview.of(fx(session.document)).changes shouldBe empty
      fx(state.paneShown = false)
      settle()
      fx(stage.getScene.getRoot.lookup(".ember-review-pane")) shouldBe null
    finally fx(stage.close())
  }
