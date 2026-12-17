package ember.editor.actions

import ember.editor.core.*
import ember.editor.image.{MediaUrl, PositivePixels}
import ember.editor.toolbar.*

/** The items over the editor around the document (docs/RIBBON-PLAN.md, 5.6): the clipboard, a
  * picture file, the view, the zoom, the ruler and printing, the same for both platforms. What a
  * platform or an editor does not have makes no item, and the ribbon then leaves its control out.
  */
final class ShellActions(parts: EditorParts):

  private val shell = parts.shell
  private val text  = RibbonText.over(parts.text)

  private def enabled: Boolean =
    parts.available() && parts.session.selection.isDefined

  private def selected: Boolean = parts.session.selection.exists {
    case range: RangeSelection => !range.isCollapsed
    case _                     => true
  }

  private def action(
      id: String,
      icon: String,
      state: () => CommandState,
      run: () => Either[EditorError, Unit]
  ): ToolbarAction = ToolbarAction(id, text(id), state, run, icon = Some(icon))

  private def done(body: => Unit): Either[EditorError, Unit] =
    body
    Right(())

  /** The items the editor can fill. */
  def items: Vector[ToolbarItem] = clipboard ++ pictures ++ view ++ printing

  private def clipboard: Vector[ToolbarItem] = shell.clipboard.toVector.flatMap { clipboard =>
    Vector(
      action("cut", "content_cut", () => CommandState(enabled && selected), clipboard.cut),
      action(
        "copy",
        "content_copy",
        () => CommandState(parts.session.selection.isDefined && selected),
        clipboard.copy
      )
    ) ++ (
      if clipboard.canPaste then
        Vector(
          action("paste", "content_paste", () => CommandState(enabled), clipboard.paste),
          action(
            "paste-plain",
            "content_paste_go",
            () => CommandState(enabled),
            clipboard.pastePlain
          )
        )
      else Vector.empty
    )
  }

  // ---------------------------------------------------------------------------------------------
  // Picture files
  // ---------------------------------------------------------------------------------------------

  // The chooser, where the document can take what it gives: the profile accepts its addresses, or
  // the application stores the files.
  private val chooser: Option[PictureChooser] = shell.choosePicture.filter(chooser =>
    parts.pictures.isDefined || parts.media.schemes.contains(chooser.scheme)
  )

  // The user chooses a file, the store gives it an address, and `use` puts that into the document.
  // Both may take their time, so what goes wrong is told to the shell.
  private def picked(chooser: PictureChooser)(
      use: (RibbonItems, MediaUrl, PickedPicture) => Either[EditorError, Unit]
  ): Either[EditorError, Unit] =
    val items = new RibbonItems(
      parts.session,
      parts.actions,
      parts.text,
      parts.available,
      parts.links,
      parts.media
    )
    def accepted(address: String, picture: PickedPicture): Either[EditorError, MediaUrl] =
      parts.media
        .parse(address)
        .left
        .map(_ => ToolbarFailure(text("picture-refused", picture.name)))
    done(
      chooser.choose { picture =>
        parts.pictures
          .getOrElse(PictureStore.asPicked)
          .store(
            picture,
            _.flatMap(accepted(_, picture))
              .flatMap(use(items, _, picture))
              .left
              .foreach(shell.report)
          )
      }
    )

  private def pictures: Vector[ToolbarItem] = chooser.toVector.flatMap { chooser =>
    Vector(
      action(
        "picture-file",
        "image",
        () => CommandState(enabled),
        () =>
          picked(chooser)((items, url, picture) =>
            items.insertPicture(url, "", ShellActions.fitting(picture))
          )
      ),
      action(
        "replace-picture",
        "image_arrow_up",
        () => CommandState(enabled && parts.actions.picture.isDefined),
        () =>
          picked(chooser)((items, url, picture) =>
            items.replacePicture(url, ShellActions.sizeOf(picture))
          )
      )
    )
  }

  // ---------------------------------------------------------------------------------------------
  // The view
  // ---------------------------------------------------------------------------------------------

  private def view: Vector[ToolbarItem] =
    val ruler =
      if shell.rulerShown.isEmpty then Vector.empty
      else
        Vector(
          action(
            "show-ruler",
            "straighten",
            () => CommandState(shell.showsPages, Some(shell.rulerShown.contains(true).toString)),
            () => done(shell.showRuler(!shell.rulerShown.contains(true)))
          )
        )
    if !shell.canShowPages then ruler
    else
      val mode = ToolbarChoice[Boolean](
        "view-mode",
        text("view-mode"),
        Vector(
          ToolbarOption(true, text("view-pages"), Some("description")),
          ToolbarOption(false, text("view-flow"), Some("subject"))
        ),
        () => ValueState(true, Some(shell.showsPages)),
        pages => done(shell.showPages(pages): Unit)
      )
      def zoomed(id: String, icon: String)(run: => Unit) =
        action(id, icon, () => CommandState(shell.showsPages), () => done(run))
      mode +: (ruler ++ Vector(
        zoomed("zoom-100", "view_real_size")(shell.setZoom(1)),
        zoomed("zoom-page-width", "fit_page_width")(shell.zoomToFit(ZoomFit.PageWidth)),
        zoomed("zoom-one-page", "fit_page")(shell.zoomToFit(ZoomFit.OnePage)),
        new ToolbarNumber(
          "zoom",
          text("zoom"),
          () =>
            ValueState(
              shell.showsPages,
              Option.when(shell.showsPages)(math.round(shell.zoom * 100).toDouble)
            ),
          percent => done(shell.setZoom(percent / 100)),
          step = 10,
          min = 10,
          max = 500,
          show = percent => s"${math.round(percent)} %",
          parse = _.trim.stripSuffix("%").trim.replace(',', '.').toDoubleOption,
          icon = Some("zoom_in")
        )
      ))

  private def printing: Vector[ToolbarItem] = shell.print.toVector.map(print =>
    action("print", "print", () => CommandState(true), () => done(print()))
  )

object ShellActions:

  /** The widest a new picture gets, in pixels: what a page of A4 with Word's margins holds. A
    * larger one is made as wide, in its proportions.
    */
  val Widest: Int = 604

  private[actions] def sizeOf(picture: PickedPicture): Option[(PositivePixels, PositivePixels)] =
    for
      width  <- picture.width.flatMap(PositivePixels.parse)
      height <- picture.height.flatMap(PositivePixels.parse)
    yield (width, height)

  private[actions] def fitting(picture: PickedPicture): Option[(PositivePixels, PositivePixels)] =
    sizeOf(picture).flatMap { (width, height) =>
      if width.value <= Widest then Some((width, height))
      else
        for
          wide <- PositivePixels.parse(Widest)
          high <- PositivePixels.parse(
            math.max(1, math.round(height.value.toDouble * Widest / width.value).toInt)
          )
        yield (wide, high)
    }
