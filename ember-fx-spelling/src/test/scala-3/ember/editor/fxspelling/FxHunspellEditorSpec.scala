package ember.editor.fxspelling

import com.anjunar.scalaee.ui.component.{AbstractComponent, Runtime}
import com.anjunar.scalaee.ui.javafx.component.FxRuntime
import com.anjunar.scalaee.ui.javafx.layout.VBox
import com.anjunar.scalaee.ui.javafx.stage.SceneComponent
import ember.editor.actions.ActionText
import ember.editor.core.*
import ember.editor.format.*
import ember.editor.fx.FxPositionMap
import ember.editor.fxdocumentcontrol.{FxDocumentEditor, FxDocumentEditorOptions}
import ember.editor.fxtestkit.FxTestRuntime
import ember.editor.richtext.{Flow, RichText}
import javafx.event.Event
import javafx.scene.control as jfxc
import javafx.scene.input.ContextMenuEvent
import javafx.stage.Stage
import org.scalatest.funsuite.AnyFunSuite

/** The JavaFX editor of the Word profile with Hunspell dictionaries: each run checked in the
  * language its formatting resolves to, a misspelt word underlined and corrected from the context
  * menu.
  */
final class FxHunspellEditorSpec extends AnyFunSuite:

  private def dictionary(language: String): HunspellDictionary =
    def stream(name: String) = getClass.getResourceAsStream(s"/ember/editor/fxspelling/$name")
    val affix                = stream(s"$language.aff")
    val words                = stream(s"$language.dic")
    try HunspellDictionary.read(affix, Seq(words)).fold(problem => fail(problem.message), identity)
    finally
      affix.close()
      words.close()

  private def fx[A](body: => A): A = FxTestRuntime.runOnFxAndWait()(body)

  test("Each language is checked with its dictionary, and a word is corrected from the menu (WL4)"):
    val checker =
      new HunspellSpellChecker(Map("en" -> dictionary("en"), "de" -> dictionary("de")))
    var stage: Stage             = null
    var root: AbstractComponent  = null
    var editor: FxDocumentEditor = null
    fx {
      stage = new Stage()
      root = FxRuntime.mountRootStage(stage, "Document", 1100, 600, show = true)(new VBox)
      val box = root.children.head.asInstanceOf[SceneComponent].children.head.asInstanceOf[VBox]
      editor = FxDocumentEditor
        .create(None, FxDocumentEditorOptions(text = ActionText.German, spelling = Some(checker)))
        .fold(error => throw new AssertionError(error), identity)
      Runtime.mount(editor, box)
    }
    def settle(): Unit         = fx(FxTestRuntime.forceCssAndLayout(stage.getScene.getRoot))
    def session                = editor.session
    def block: NodeId          = fx(session.document.childrenOf(session.document.rootId).head)
    def runs: Vector[TextNode] = fx {
      val document = session.document
      Flow
        .runs(document, block)
        .flatMap(document.node)
        .collect { case run: TextNode => run }
        .toVector
    }
    def text: String = runs.map(_.text).mkString
    // The point at a character of the block's text, over its runs.
    def at(offset: Int): Point =
      var left = offset
      runs
        .find { run =>
          if left < run.text.length then true
          else
            left -= run.text.length
            false
        }
        .map(run => Point.textBefore(run.id, left))
        .getOrElse(Point.textBefore(runs.last.id, runs.last.text.length))
    def misspelt: Vector[String] = fx {
      val document = session.document
      editor.decorations.current
        .segments(document)
        .toVector
        .flatMap { (run, segments) =>
          val text = document.node(run).collect { case t: TextNode => t.text }.getOrElse("")
          segments.map(segment => text.slice(segment.start, segment.end))
        }
        .sorted
    }
    try
      settle()
      fx(
        session.update(
          _.select(
            RangeSelection(Point.textBefore(runs.head.id, 0), Point.textBefore(runs.head.id, 0))
          ): Unit
        )
      ): Unit
      fx(session.dispatch(RichText.InsertText, "The housse is new. Das Hauss ist neu.")): Unit
      settle()
      settle()
      // The document is in English (the default template's language): the German words are wrong.
      assert(misspelt == Vector("Das", "Hauss", "housse", "ist", "neu"))
      // Marked as German, the second sentence is checked with the German dictionary.
      val german = text.indexOf("Das")
      fx {
        session.update(_.select(RangeSelection(at(german), at(text.length))): Unit)
        session.dispatch(FormatCommands.SetMark, Language(LanguageTag("de-DE")))
      }: Unit
      settle()
      settle()
      assert(misspelt == Vector("Hauss", "housse"))
      assert(fx(editor.decorationPainter.drawn).nonEmpty)
      // The menu over the German word offers the German noun.
      val menu = fx {
        val view             = editor.editor.view
        val offset           = text.indexOf("Hauss") + 1
        val location         = view.positions.locate(at(offset)).get
        val (x, top, bottom) =
          FxPositionMap.caretBox(view.positions.caretShape(location, false)).get
        val scene  = view.content.localToScene(x, (top + bottom) / 2)
        val screen = view.content.localToScreen(x, (top + bottom) / 2)
        Event.fireEvent(
          view.content,
          new ContextMenuEvent(
            ContextMenuEvent.CONTEXT_MENU_REQUESTED,
            scene.getX,
            scene.getY,
            screen.getX,
            screen.getY,
            false,
            null
          )
        )
        editor.spellingMenu.getOrElse(throw new AssertionError("no menu"))
      }
      assert(fx(menu.getItems.get(0).getText) == "Haus")
      fx(menu.getItems.get(0).fire())
      settle()
      settle()
      assert(text == "The housse is new. Das Haus ist neu.")
      assert(misspelt == Vector("housse"))
    finally
      fx {
        if root != null && !root.isDisposed then Runtime.unmount(root)
        if stage != null then stage.close()
      }
