package ember.editor.fxtoolbar

import ember.editor.core.*
import ember.editor.link.*
import ember.editor.toolbar.*

/** The texts of the link and image dialogs; an application passes them in its language. The
  * defaults are the browser's `LinkDialog` and `ImageDialog` texts.
  */
final case class FxEditorDialogTexts(
    editLink: String = "Link bearbeiten",
    address: String = "Adresse",
    title: String = "Titel",
    removeLink: String = "Link entfernen",
    insertImage: String = "Bild einfügen",
    editImage: String = "Bild bearbeiten",
    imageAddress: String = "Bildadresse",
    alternativeText: String = "Alternativtext (leer für dekorative Bilder)"
)

/** The link dialog on JavaFX: the browser's `LinkDialog` over an [[FxDialogHost]]. It edits the
  * link at the caret, or makes the selection one; a link that is there can be removed.
  */
final class FxLinkDialog(
    service: EditorDialogService,
    host: FxDialogHost,
    texts: FxEditorDialogTexts = FxEditorDialogTexts()
):
  def open(): Either[EditorError, Unit] =
    val link = service.session.selection
      .collect { case range: RangeSelection => range.focus }
      .flatMap(Links.linkAt(service.session.document, _))
    host.open(
      texts.editLink,
      Vector(
        texts.address -> link.map(_.target.url.value).getOrElse(""),
        texts.title   -> link.flatMap(_.target.title).getOrElse("")
      )
    )(
      (target, values) => service.setLink(target, values(0), values(1)),
      Option.when(link.nonEmpty)(
        texts.removeLink -> ((target: DialogTarget, _: Vector[String]) =>
          service.removeLink(target)
        )
      )
    )

/** The image dialog on JavaFX: the browser's `ImageDialog` over an [[FxDialogHost]]. It inserts an
  * image at the selection, or edits the selected one's address and alternative text.
  */
final class FxImageDialog(
    service: EditorDialogService,
    host: FxDialogHost,
    texts: FxEditorDialogTexts = FxEditorDialogTexts()
):
  def open(): Either[EditorError, Unit] =
    val image = service.selectedImage
    host.open(
      if image.nonEmpty then texts.editImage else texts.insertImage,
      Vector(
        texts.imageAddress    -> image.map(_.src.value).getOrElse(""),
        texts.alternativeText -> image.map(_.alt).getOrElse("")
      )
    )((target, values) => service.insertImage(target, values(0), values(1)))
