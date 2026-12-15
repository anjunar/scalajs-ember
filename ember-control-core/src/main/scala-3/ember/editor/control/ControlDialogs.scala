package ember.editor.control

import com.anjunar.scalaee.ui.i18n.RuntimeMessage
import ember.editor.clipboard.ClipboardCommands
import ember.editor.core.*
import ember.editor.image.{ImageCommands, ImageNode, MediaId, PositivePixels, MediaReference as NativeMediaReference, MediaUrlPolicy as NativeMediaPolicy}
import ember.editor.link.*
import ember.editor.toolbar.{DialogTarget, EditorDialogService, ToolbarFailure}

/** A dialog's content: its title, its text fields with their first values, what Apply does with the
  * fields' values, and an optional further action (remove the link).
  */
private[editor] final case class ControlDialogForm(
    title: RuntimeMessage,
    fields: Vector[(RuntimeMessage, String)],
    submit: (DialogTarget, Vector[String]) => Either[EditorError, Unit],
    extra: Option[(RuntimeMessage, (DialogTarget, Vector[String]) => Either[EditorError, Unit])] =
      None
)

/** The link and image dialogs of the control, without a window: the browser shows them in a
  * viewport window, the JavaFX control in a JavaFX dialog. Built when the dialog opens, from the
  * session's selection at that moment.
  */
private[editor] final class ControlDialogs(
    service: EditorDialogService,
    generator: NodeIdGenerator,
    mediaUrlPolicy: MediaUrlPolicy,
    mediaPolicy: NativeMediaPolicy,
    labels: EditorText
) {

  def link: ControlDialogForm = {
    val link = service.session.selection
      .collect { case range: RangeSelection => range.focus }
      .flatMap(Links.linkAt(service.session.document, _))
    ControlDialogForm(
      EditorMessages.editLink,
      Vector(
        EditorMessages.address -> link.map(_.target.url.value).getOrElse(""),
        EditorMessages.title   -> link.flatMap(_.target.title).getOrElse("")
      ),
      (target, values) => service.setLink(target, values(0), values(1)),
      Option.when(link.nonEmpty)(
        EditorMessages.removeLink -> ((target: DialogTarget, _: Vector[String]) =>
          service.removeLink(target)
        )
      )
    )
  }

  def image: ControlDialogForm = {
    val image = service.selectedImage
    ControlDialogForm(
      if (image.nonEmpty) EditorMessages.editImage else EditorMessages.insertImage,
      Vector(
        EditorMessages.imageAddress    -> image.map(_.src.value).getOrElse(""),
        EditorMessages.alternativeText -> image.map(_.alt).getOrElse(""),
        EditorMessages.title           -> image.flatMap(_.title).getOrElse(""),
        EditorMessages.imageWidth      -> image
          .flatMap(_.width)
          .map(_.value.toString)
          .getOrElse("")
      ),
      (target, values) =>
        MediaUrlPolicy.checked(mediaUrlPolicy, values(0)) match {
          case Some(reference) =>
            val width  = Option(values(3).trim).filter(_.nonEmpty)
            val pixels = width.flatMap(_.toIntOption).flatMap(PositivePixels.parse)
            if (width.nonEmpty && pixels.isEmpty)
              Left(ToolbarFailure(labels.now(EditorMessages.invalidWidth)))
            else
              mediaPolicy.parse(reference.src).flatMap { src =>
                val source = NativeMediaReference(src, reference.mediaId.flatMap(MediaId.parse))
                val title  = Option(values(2).trim).filter(_.nonEmpty)
                service.run(target) { tx =>
                  target.image match {
                    case Some(current) =>
                      tx.select(NodeSelection(Set(current.id)))
                      tx.dispatch(
                        ImageCommands.UpdateImage,
                        image =>
                          image
                            .copy(source = source, alt = values(1), title = title, width = pixels)
                      )
                    case None =>
                      if (!target.range.isCollapsed) tx.dispatch(ClipboardCommands.DeleteSelection)
                      tx.dispatch(
                        ImageCommands.InsertImage,
                        ImageNode(generator.nextFor(tx.document), source, values(1), title, pixels)
                      )
                  }
                }
              }
          case None => Left(ToolbarFailure(labels.now(EditorMessages.invalidImageAddress)))
        }
    )
  }
}
