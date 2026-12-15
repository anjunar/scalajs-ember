package ember.editor.fxcontrol

import com.anjunar.scalaee.property.{Property, ReadOnlyProperty}
import com.anjunar.scalaee.reflection.TypeToken
import com.anjunar.scalaee.ui.component.AbstractComponent
import com.anjunar.scalaee.ui.context.Context
import com.anjunar.scalaee.ui.dsl.DslLayer
import com.anjunar.scalaee.ui.forms.{Editable, FormController, Formular, ServerViolation}
import com.anjunar.scalaee.ui.javafx.layout.VBox

/** A form of Scala EE UI's `scala-ee-ui-forms` on JavaFX: a `Formular` over a model of type `M` in
  * a `VBox`, whose controls bind to the model's properties by name and are validated live against
  * the model's constraints, as the browser's `Form` does.
  *
  * Scala EE UI 1.1 has the forms' model on the JVM but no form component on JavaFX and no context a
  * JavaFX control registers with; this is the smallest one [[FxEditor]] needs, until Scala EE UI
  * has its own. Its controls are the editor and any other `Control` that registers with
  * [[FxForm.FormContext]].
  *
  * Submitting is the application's: `validate()` shows every control's messages and answers whether
  * the model is valid, and the model holds the values.
  */
final class FxForm[M](
    initialModel: M,
    override val modelToken: Option[TypeToken[M]],
    override val name: String = "default"
) extends VBox,
      Formular[M] {

  override val value: Property[M] = Property(initialModel)

  private val ownViolations = Property(Vector.empty[ServerViolation])

  /** The server's violations addressed to the form itself. */
  val formMessages: ReadOnlyProperty[Vector[String]] = ownViolations.map(_.map(_.message))

  override protected def acceptOwnViolations(violations: Seq[ServerViolation]): Unit =
    ownViolations.set(violations.toVector)

  def setModel(model: M): Unit = value.set(model)

  override def compose(): Unit =
    DslLayer.render(this) {
      FxForm.FormContext.provide(this)
      checkModel()
      bindEditableState()
    }
}

object FxForm {
  export Editable.{editable, editable_=, editableProperty}

  /** The controller the controls of a block register with: the innermost form. */
  val FormContext: Context[FormController] = Context.create[FormController]("FxFormController")

  /** A form over `model`, whose type Reflection describes. */
  def fxForm[M](model: M)(
      body: FxForm[M] ?=> Unit
  )(using parent: AbstractComponent, token: TypeToken[M]): FxForm[M] =
    DslLayer.child(new FxForm[M](model, Some(token)))(body)

  /** A form without a model: its controls keep their own values. */
  def fxForm(body: FxForm[Any] ?=> Unit)(using AbstractComponent): FxForm[Any] =
    DslLayer.child(new FxForm[Any](null, None))(body)
}
