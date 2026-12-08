package ember.editor.control

import com.anjunar.scalaee.ui.forms.{Control, FormController, ServerViolation}

import scala.collection.mutable

private final class RecordingFormController extends FormController {
  override val prefix: String                   = ""
  val controls: mutable.ArrayBuffer[Control[?]] = mutable.ArrayBuffer.empty

  override def register(field: Control[?]): Unit                           = controls += field
  override def unregister(field: Control[?]): Unit                         = controls -= field
  override def validateBindings(): Seq[String]                             = Seq.empty
  override def setServerViolations(violations: Seq[ServerViolation]): Unit = ()
  override def clearErrors(): Unit                                         = ()
  override def resetInteractionState(): Unit                               = ()
}
