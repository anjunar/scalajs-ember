package ember.fxspike

import com.anjunar.scalaee.ui.component.{AbstractComponent, AbstractCustomComponent}
import com.anjunar.scalaee.ui.dsl.DslLayer
import com.anjunar.scalaee.ui.dsl.DslLayer.render
import com.anjunar.scalaee.ui.javafx.component.NodeComponent
import com.anjunar.scalaee.ui.javafx.control.container.ScrollPane
import com.anjunar.scalaee.ui.javafx.control.container.ScrollPane.*
import com.anjunar.scalaee.ui.javafx.control.text.Label.label
import com.anjunar.scalaee.ui.javafx.dsl.LayoutConstraintsDsl.*
import com.anjunar.scalaee.ui.javafx.layout.VBox.vbox
import javafx.application.Platform
import javafx.beans.property.{SimpleStringProperty, StringProperty}
import javafx.beans.value.ObservableValue
import javafx.scene.Scene
import javafx.scene.layout.Priority

/** The window (`done` gets the checks at the end of `--bench` or `--check`): a status line over the
  * editor in a scroll pane, composed with Scala EE UI's JavaFX DSL. The editor itself is a plain
  * JavaFX node, mounted as a [[NodeComponent]].
  */
final class SpikeApp(
    options: SpikeOptions,
    startedAt: Long,
    done: Vector[String] => Unit = _ => Platform.exit()
) extends AbstractCustomComponent:

  private val status: StringProperty = new SimpleStringProperty("")

  override def compose(): Unit =
    val editor  = new SpikeEditor(options.paragraphs)
    val probe   = new LatencyProbe
    val content = new EditorContent(editor, probe, blink = !options.bench, cull = options.cull)
    render(this) {
      vbox {
        label(status: ObservableValue[String]) {}
        val pane = scrollPane {
          fitToWidth = true
          vgrow = Priority.ALWAYS
          EditorSurface(content)
        }
        content.scrollPane = pane.node
      }
    }
    def attached(scene: Scene): Unit =
      scene.addPreLayoutPulseListener { () =>
        probe.preLayout()
        content.beforeLayout()
      }
      scene.addPostLayoutPulseListener(() => probe.pulse())
      Platform.runLater(() => content.requestFocus())
      new BenchDriver(options, startedAt, editor, content, probe, status, done).start()
    val scene = content.getScene
    if scene != null then attached(scene)
    else
      content.sceneProperty.addListener((_, previous, next) =>
        if previous == null && next != null then attached(next)
      )

/** The editor as a component of the DSL: its node is the [[EditorContent]] region. */
final class EditorSurface(content: EditorContent) extends NodeComponent[EditorContent]:
  override protected def createNode(): EditorContent = content

object EditorSurface:
  def apply(content: EditorContent)(using AbstractComponent): EditorSurface =
    DslLayer.child(new EditorSurface(content))(())
