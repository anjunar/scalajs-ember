package ember.editor.fxinput

import com.anjunar.scalaee.ui.dsl.DslLayer
import com.anjunar.scalaee.ui.javafx.component.FxRuntime
import com.anjunar.scalaee.ui.javafx.layout.VBox
import com.anjunar.scalaee.ui.javafx.stage.SceneComponent
import ember.editor.browser.TabPolicy
import ember.editor.clipboard.*
import ember.editor.code.*
import ember.editor.core.*
import ember.editor.fx.FxViewOptions
import ember.editor.fxstandard.FxStandardViews
import ember.editor.history.History
import ember.editor.image.*
import ember.editor.inputsupport.*
import ember.editor.link.*
import ember.editor.list.*
import ember.editor.richtext.*
import ember.editor.standard.{ImageSemantics, StandardHtmlImport, StandardJsonSupport}
import ember.editor.table.*
import javafx.animation.PauseTransition
import javafx.application.Platform
import javafx.scene.image.WritableImage
import javafx.scene.layout.Priority
import javafx.stage.Stage
import javafx.util.Duration

import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/** An editable document in a window, to try the JavaFX input by hand: keyboard, an input method,
  * the mouse, the system clipboard and drag and drop. Start it with
  * `sbt "scalajs-ember-fx-input/Test/runMain ember.editor.fxinput.FxInputDemo"`. Dropped files and
  * errors are printed to the console. Given a PNG path, it writes a picture of the window once it
  * is shown and closes: a check that it starts, without a person at the screen.
  */
object FxInputDemo:

  private def id(value: String): NodeId = NodeId(value)

  private def paragraph(name: String, text: String): Vector[EditorNode] =
    Vector(ParagraphNode(id(name), Vector(id(s"$name-t"))), TextNode(id(s"$name-t"), text))

  def document: Vector[EditorNode] =
    def cell(name: String, text: String, header: Boolean = false): Vector[EditorNode] =
      TableCellNode(id(name), Vector(id(s"$name-p")), header) +: paragraph(s"$name-p", text)
    Vector(
      RootNode(id("root"), Vector("h", "p", "l", "c", "t", "q", "end").map(id)),
      HeadingNode(id("h"), Vector(id("h-t")), HeadingLevel.H1),
      TextNode(id("h-t"), "Ember auf JavaFX zum Ausprobieren"),
      ParagraphNode(id("p"), Vector(id("p1"), id("p2"), id("p3"), id("lk"), id("p4"))),
      TextNode(id("p1"), "Tippen, markieren, ziehen. Hier ist "),
      TextNode(id("p2"), "fetter", MarkSet.of(StandardMarks.Strong)),
      TextNode(id("p3"), " Text und ein "),
      LinkNode(
        id("lk"),
        Vector(id("lk-t")),
        LinkTarget(LinkUrlPolicy.default.parse("https://example.org").toOption.get)
      ),
      TextNode(id("lk-t"), "Verweis"),
      TextNode(
        id("p4"),
        ". Ein langer Satz, damit die Zeile umbricht und Pfeil hoch und runter etwas zu tun haben."
      ),
      ListNode(id("l"), Vector(id("i1"), id("i2")), ListKind.Unordered),
      ListItemNode(id("i1"), Vector(id("i1-p"))),
      ListItemNode(id("i2"), Vector(id("i2-p"))),
      CodeBlockNode(id("c"), Vector(id("c-t")), CodeInfo(CodeLanguage.parse("scala"))),
      TextNode(id("c-t"), "val answer = 42\nprintln(answer)"),
      TableNode(id("t"), Vector(id("r0"), id("r1"))),
      TableRowNode(id("r0"), Vector(id("a"), id("b"))),
      TableRowNode(id("r1"), Vector(id("x"), id("y"))),
      QuoteNode(id("q"), Vector(id("q-p")))
    ) ++ paragraph("i1-p", "Tab rückt ein, Escape und dann Tab verlässt den Editor") ++
      paragraph("i2-p", "Strg+Shift+8 schaltet die Liste") ++
      cell("a", "Spalte A", header = true) ++ cell("b", "Spalte B", header = true) ++
      cell("x", "Tab springt weiter") ++ cell("y", "in der letzten Zelle fügt Tab eine Zeile an") ++
      paragraph("q-p", "Ein Zitat.") ++ paragraph("end", "Ende.")

  def main(args: Array[String]): Unit =
    val generator = NodeIdGenerator.sequential("n")
    val history   = new History()
    val gate      = new FxCompositionGate()
    val resolved  = ExtensionResolver
      .resolve(
        Vector(
          RichText(generator),
          history,
          new ClipboardExtension(generator),
          ListExtension(generator),
          LinkExtension(generator),
          ImageExtension(generator),
          CodeExtension(generator),
          TableExtension(generator)
        )
      )
      .fold(
        problems => throw new IllegalStateException(problems.map(_.render).mkString("; ")),
        identity
      )
    val config =
      resolved.sessionConfig(errorSink = error => Console.err.println(s"error: ${error.render}"))
    val session = EditorSession
      .create(
        Document.unsafe(resolved.schema, id("root"), document),
        resolved,
        config.copy(preCommitRules = config.preCommitRules :+ gate.rule)
      )
      .fold(
        problems => throw new IllegalStateException(problems.map(_.render).mkString("; ")),
        identity
      )
    val codec = new ClipboardCodec(
      "standard/1",
      session.document.schema,
      StandardJsonSupport.everything(),
      ImageSemantics.everything,
      StandardHtmlImport.everything(LinkUrlPolicy.default, MediaUrlPolicy.default)
    )
    val options = FxInputOptions(
      keys =
        StandardInput.everythingKeys ++ TableInput.keys ++ TableInput.tabNavigation ++ StandardInput.tabIndentation,
      tabPolicy = TabPolicy.IndentsUntilEscape,
      history = Some(history),
      clipboard = Some(codec),
      composition = gate,
      files = Some { drop =>
        println(s"dropped: ${drop.files.map(_.getName).mkString(", ")}")
        Right(())
      },
      errors = message => Console.err.println(s"input: $message")
    )
    Platform.startup { () =>
      val stage = new Stage()
      val root  = FxRuntime.mountRootStage(stage, "Ember auf JavaFX", 820, 640, show = false) {
        new VBox
      }
      val box = root.children.head.asInstanceOf[SceneComponent].children.head.asInstanceOf[VBox]
      var editor: FxEditableComponent = null
      DslLayer.renderInto(box) {
        editor = FxEditableComponent.editor(
          session,
          FxStandardViews.support,
          options = FxViewOptions(),
          input = options
        ) {}
      }
      box.node.getChildren.forEach(child =>
        javafx.scene.layout.VBox.setVgrow(child, Priority.ALWAYS)
      )
      stage.show()
      editor.view.content.requestFocus()
      args.headOption.foreach { path =>
        val later = new PauseTransition(Duration.seconds(1))
        later.setOnFinished { _ =>
          val image  = stage.getScene.snapshot(null: WritableImage)
          val width  = image.getWidth.toInt
          val height = image.getHeight.toInt
          val out    = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
          val reader = image.getPixelReader
          for y <- 0 until height; x <- 0 until width do out.setRGB(x, y, reader.getArgb(x, y))
          val target = new File(path)
          ImageIO.write(out, "png", target)
          println(s"Wrote ${target.getAbsolutePath} ($width x $height)")
          stage.close()
          Platform.exit()
        }
        later.play()
      }
    }
