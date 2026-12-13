package ember.editor.control

import com.anjunar.scalaee.ui.component.AbstractComponent
import com.anjunar.scalaee.ui.i18n.{I18nLocale, I18nResolver, I18nRuntime, MessageCatalog, RuntimeMessage}
import com.anjunar.scalaee.property.{Property, ReadOnlyProperty}

/** Resolves native Ember labels and detached Viewport dialogs in the owning editor's locale. */
private[control] final class EditorText(val runtime: I18nRuntime) {
  def now(message: RuntimeMessage): String                    = runtime.resolveNow(message)
  def text(message: RuntimeMessage): ReadOnlyProperty[String] = runtime.text(message)
}

private[control] object EditorText {
  def fallback: EditorText = new EditorText(
    I18nRuntime(Property(I18nLocale.En), I18nResolver(MessageCatalog.empty))
  )

  /** The runtime of the owner's tree. A component that is in no tree yet shows the English source
    * texts.
    */
  def apply(owner: AbstractComponent): EditorText =
    new EditorText(if (owner.isBound) I18nRuntime.require(using owner) else I18nRuntime.Identity)
}
