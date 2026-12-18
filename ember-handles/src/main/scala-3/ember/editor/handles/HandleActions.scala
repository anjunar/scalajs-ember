package ember.editor.handles

import ember.editor.actions.{ActionText, EditorAddition}
import ember.editor.core.*
import ember.editor.toolbar.*

import scala.collection.mutable

/** What the handles of one session remember between gestures (WL11): the picture in crop mode, if
  * one is, and how large a picture's bytes are, which only the platform that loaded them knows.
  */
final class HandleState private ():

  private var cropped                                   = Option.empty[NodeId]
  private var listeners                                 = Vector.empty[(Long, () => Unit)]
  private var nextListener                              = 0L
  private var naturalSize: NodeId => Option[(Int, Int)] = _ => None

  /** The picture in crop mode. */
  def cropping: Option[NodeId] = cropped

  /** The mode of the handles of picture `id`. */
  def modeOf(id: NodeId): HandleMode =
    if cropped.contains(id) then HandleMode.Crop else HandleMode.Resize

  /** Puts picture `id` into crop mode, or, with `None`, ends it. */
  def crop(id: Option[NodeId]): Unit =
    if cropped != id then
      cropped = id
      listeners.foreach(_._2())

  /** Calls `listener` whenever the crop mode starts or ends. */
  def onChange(listener: () => Unit): Subscription =
    nextListener += 1
    val handle = nextListener
    listeners = listeners :+ (handle -> listener)
    Subscription(() => listeners = listeners.filterNot(_._1 == handle))

  /** How large the bytes of picture `id` are, in pixels, where the platform knows it. */
  def natural(id: NodeId): Option[(Int, Int)] = naturalSize(id)

  /** Lets the platform tell how large a picture's bytes are, until the answer is disposed. */
  def knowSizes(sizes: NodeId => Option[(Int, Int)]): Subscription =
    naturalSize = sizes
    Subscription(() => if naturalSize eq sizes then naturalSize = _ => None)

object HandleState:

  private val known = mutable.ArrayBuffer.empty[(EditorSession, HandleState)]

  /** The state of the handles over `session`: the same for every view of it. */
  def of(session: EditorSession): HandleState =
    known.filterInPlace((known, _) => !known.isDisposed)
    known.find(_._1 eq session).map(_._2).getOrElse {
      val state = new HandleState()
      known += session -> state
      state
    }

/** The commands of the handles (WL11), as items a toolbar, a ribbon or a context menu shows: crop
  * mode, turning by a quarter, resetting a picture, selecting a table. Their ids are stable; a
  * ribbon places them by id (docs/RIBBON-PLAN.md, 5.4).
  */
object HandleActions:

  /** The ids of the items, in the order of their group. */
  val ids: Vector[String] =
    Vector(
      "image-crop",
      "image-rotate-right",
      "image-rotate-left",
      "image-reset-size",
      "table-select"
    )

  /** The items over `session`, labelled by `text`; `available` says whether the editor takes
    * commands now.
    */
  def items(
      session: EditorSession,
      text: ActionText,
      available: () => Boolean
  ): Vector[ToolbarItem] =
    val words    = text.orElse(HandleText.forLanguage(text.language))
    val pictures = new PictureEdits(session)
    val tables   = new TableEdits(session)
    val state    = HandleState.of(session)
    def picked   = pictures.selected.map(_.id)
    def onPicture(more: NodeId => Boolean = _ => true) =
      () => CommandState(available() && picked.exists(more))
    def withPicture(run: NodeId => Either[EditorError, Unit]) =
      () =>
        picked match
          case None     => Left(HandleError(words("no-picture")))
          case Some(id) => run(id)
    Vector(
      ToolbarAction(
        "image-crop",
        words("image-crop"),
        () =>
          CommandState(
            available() && picked.isDefined,
            Some(picked.exists(id => state.cropping.contains(id)).toString)
          ),
        withPicture { id =>
          state.crop(if state.cropping.contains(id) then None else Some(id))
          Right(())
        },
        icon = Some("crop")
      ),
      ToolbarAction(
        "image-rotate-right",
        words("image-rotate-right"),
        onPicture(),
        withPicture(pictures.turnBy(_, 90)),
        icon = Some("rotate_right")
      ),
      ToolbarAction(
        "image-rotate-left",
        words("image-rotate-left"),
        onPicture(),
        withPicture(pictures.turnBy(_, -90)),
        icon = Some("rotate_left")
      ),
      ToolbarAction(
        "image-reset-size",
        words("image-reset-size"),
        onPicture(),
        withPicture(id => pictures.reset(id, state.natural(id))),
        icon = Some("restart_alt")
      ),
      ToolbarAction(
        "table-select",
        words("table-select"),
        () => CommandState(available() && tables.current.isDefined),
        () =>
          tables.current match
            case None     => Left(HandleError(words("no-table")))
            case Some(id) => tables.select(id)
        ,
        icon = Some("select_all")
      )
    )

  /** The items as a toolbar group, labelled "Picture and table". */
  def group(session: EditorSession, text: ActionText, available: () => Boolean): ToolbarGroup =
    val words = text.orElse(HandleText.forLanguage(text.language))
    ToolbarGroup(words("handles"), items(session, text, available))

/** The handles' commands as an editor addition: their group after the editor's (D-WL271). The
  * platforms' additions, which draw the handles, are this and more; an editor without them can
  * still take the commands.
  */
class HandleAddition extends EditorAddition:

  override def groups(
      session: EditorSession,
      text: ActionText,
      available: () => Boolean
  ): Vector[ToolbarGroup] =
    Vector(HandleActions.group(session, text, available))
