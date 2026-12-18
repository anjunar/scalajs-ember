package ember.editor.handles

import ember.editor.clipboard.{ClipboardCommands, FragmentMove}
import ember.editor.core.*
import ember.editor.document.{PictureCrop, PictureRotation}
import ember.editor.image.{ImageCommands, ImageNode, PositivePixels}
import ember.editor.layout.{PageLayout, Px}
import ember.editor.section.{FloatAxis, Floating}

/** Why a gesture on a picture or a table changed nothing. */
final case class HandleError(message: String) extends EditorError

/** The gestures on a picture as edits of the document (WL11): each one transaction with one step of
  * history, through the picture's own command, `ImageCommands.UpdateImage`, so that whatever
  * intercepts commands sees them -- the review records or refuses them as it does a change from the
  * picture's dialog (D-WL270). The picture is selected by the transaction, as a click on it does.
  */
final class PictureEdits(session: EditorSession):

  /** The picture with the id `id`. */
  def picture(id: NodeId): Option[ImageNode] =
    session.document.node(id).collect { case image: ImageNode => image }

  /** The picture the selection names: one selected as a node. */
  def selected: Option[ImageNode] = session.selection match
    case Some(nodes: NodeSelection) =>
      nodes.nodes.toVector.flatMap(session.document.node).collectFirst { case image: ImageNode =>
        image
      }
    case _ => None

  /** Whether the picture floats beside the text, apart from its line. */
  def floats(id: NodeId): Boolean = picture(id).exists(_.format.get(Floating).isDefined)

  /** Changes the picture `id` in one step of history labelled `label`. */
  def change(id: NodeId, label: String)(edit: ImageNode => ImageNode): Either[EditorError, Unit] =
    picture(id) match
      case None    => Left(HandleError(s"There is no picture $id."))
      case Some(_) =>
        session
          .update(PictureEdits.meta(label)) { tx =>
            tx.select(NodeSelection(Set(id))): Unit
            if tx.dispatch(ImageCommands.UpdateImage, edit) != CommandResult.Handled then
              tx.reject(HandleError("The picture cannot be changed here.")): Unit
          }
          .map(_ => ())

  /** Gives the picture the frame of `change`: its size, turn and crop. A floating picture's place
    * moves by the change's shift where it is not aligned, so that the side that was not dragged
    * stays where it was.
    */
  def frame(id: NodeId, change: FrameChange, label: String): Either[EditorError, Unit] =
    this.change(id, label) { image =>
      val framed = change.frame.applyTo(image)
      framed.format.get(Floating) match
        case None           => framed
        case Some(floating) =>
          val moved = floating.copy(
            horizontal = shifted(floating.horizontal, change.shiftX),
            vertical = shifted(floating.vertical, change.shiftY)
          )
          framed.copy(format = framed.format + moved)
    }

  private def shifted(axis: FloatAxis, by: Double): FloatAxis =
    if axis.align.isDefined || math.abs(by) < 0.5 then axis
    else
      axis.copy(offset =
        Length.ofUnits(Px.of(axis.offset) + by, Length.PerPixel).getOrElse(axis.offset)
      )

  /** Turns the picture by `degrees` more, clockwise. */
  def turnBy(id: NodeId, degrees: Double): Either[EditorError, Unit] =
    change(id, "picture-rotate") { image =>
      val now  = image.format.get(PictureRotation).fold(0.0)(_.degrees)
      val next = image.format - PictureRotation.propertyId
      image.copy(format = PictureRotation.ofDegrees(now + degrees).fold(next)(next + _))
    }

  /** Leaves the picture: the caret after it, in its paragraph, as a plain change of the selection.
    */
  def leave(id: NodeId): Either[EditorError, Unit] =
    val document = session.document
    document.parentOf(id).map(parent => parent -> document.childrenOf(parent).indexOf(id)) match
      case Some((parent, at)) if at >= 0 =>
        session
          .update(tx =>
            tx.setSelection(Some(RangeSelection.caret(Point.childrenAfter(parent, at + 1)))): Unit
          )
          .map(_ => ())
      case _ => Left(HandleError(s"There is no picture $id."))

  /** Takes the picture's turn and crop away and gives it `natural` as its size: the size of its
    * bytes, where the platform knows it; else the size its whole shows at now.
    */
  def reset(id: NodeId, natural: Option[(Int, Int)]): Either[EditorError, Unit] =
    change(id, "picture-reset") { image =>
      val whole = PictureFrame.of(image).map(_.whole).map((_, _, w, h) => (w, h))
      val size  = natural
        .map((w, h) => (w.toDouble, h.toDouble))
        .orElse(whole)
      val plain = image.format - PictureRotation.propertyId - PictureCrop.propertyId
      size match
        case Some((w, h)) =>
          image.copy(
            width = PositivePixels.parse(math.round(w).toInt).orElse(image.width),
            height = PositivePixels.parse(math.round(h).toInt).orElse(image.height),
            format = plain
          )
        case None => image.copy(format = plain)
    }

  /** Puts a dragged floating picture where `placement` says, in its new paragraph if it moves to
    * one. Moving it to another paragraph is a move of content, which the review cannot record:
    * where that is refused, `kept` -- the same place measured from the paragraph it stands in -- is
    * used instead, if the drop allows one (D-WL268).
    */
  def place(
      id: NodeId,
      placement: FloatPlacement,
      kept: => Option[FloatPlacement]
  ): Either[EditorError, Unit] =
    def placed(floating: Floating)(image: ImageNode) = image.copy(format = image.format + floating)
    def moved                                        =
      session
        .update(PictureEdits.meta("picture-move")) { tx =>
          val result = tx.dispatch(
            ClipboardCommands.Move,
            FragmentMove(NodeSelection(Set(id)), Point.childrenBefore(placement.anchor, 0))
          )
          if result != CommandResult.Handled then
            tx.reject(HandleError("The picture cannot be moved here.")): Unit
          else
            tx.select(NodeSelection(Set(id))): Unit
            if tx.dispatch(ImageCommands.UpdateImage, placed(placement.floating)) !=
                CommandResult.Handled
            then tx.reject(HandleError("The picture cannot be changed here.")): Unit
        }
        .map(_ => ())
    if !placement.moves then change(id, "picture-move")(placed(placement.floating))
    else
      moved match
        case Right(())   => Right(())
        case Left(error) =>
          kept match
            case Some(stays) => change(id, "picture-move")(placed(stays.floating))
            case None        => Left(error)

  /** Moves the floating picture `id` so that its box's top start corner stands at `(x, y)` of page
    * `page` of `layout`, snapping to the margins by `snap` pixels.
    */
  def drop(
      id: NodeId,
      layout: PageLayout,
      page: Int,
      x: Double,
      y: Double,
      snap: Double = FloatPlacement.Snap
  ): Either[EditorError, Unit] =
    val document = session.document
    FloatPlacement.placed(document, layout, id, page, x, y, snap) match
      case None            => Left(HandleError("The picture cannot be placed there."))
      case Some(placement) =>
        place(
          id,
          placement,
          FloatPlacement.placed(document, layout, id, page, x, y, snap, keep = true)
        )

  /** Moves the floating picture `id` by `(dx, dy)` pixels from where it stands, without snapping:
    * what the arrow keys do.
    */
  def nudge(id: NodeId, layout: PageLayout, dx: Double, dy: Double): Either[EditorError, Unit] =
    FloatPlacement.boxOf(session.document, layout, id) match
      case None              => Left(HandleError("The picture does not float on a page."))
      case Some((page, box)) => drop(id, layout, page, box.x + dx, box.y + dy, snap = 0)

object PictureEdits:

  /** A transaction of one gesture: labelled, one step of history. */
  def meta(label: String): TransactionMeta =
    TransactionMeta.labelled(label).withHistory(HistoryPolicy.Push)
