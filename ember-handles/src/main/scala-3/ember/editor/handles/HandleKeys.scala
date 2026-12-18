package ember.editor.handles

import ember.editor.input.KeyChord

/** What a gesture on a selected picture does, however it was made: by a handle or by a key. Lengths
  * are the document's pixels along the picture's own axes.
  */
enum Gesture:
  /** Pull `handle` by `(dx, dy)`. */
  case Resize(handle: Handle, dx: Double, dy: Double, keepRatio: Boolean)

  /** In crop mode, pull the side of `handle` by `(dx, dy)` over the picture. */
  case Crop(handle: Handle, dx: Double, dy: Double)

  /** Turn by `by` degrees, clockwise. */
  case Turn(by: Double)

  /** Move a floating picture by `(dx, dy)` on the page. */
  case Move(dx: Double, dy: Double)

  /** Leave crop mode. */
  case EndCrop

  /** Leave the picture: the caret after it, in its paragraph. */
  case Leave

/** The keys that do what the pointer does to a selected picture (WL11, D-WL264): every gesture of
  * the handles has one, so that a picture can be sized, turned, cropped and moved without a
  * pointer.
  *
  *   - Shift+Arrow pulls the end side (Right, Left) or the bottom (Down, Up) by 8 pixels, keeping
  *     the ratio; with Alt as well it changes that side only.
  *   - Alt+Right and Alt+Left turn by 15 degrees, as in Word.
  *   - The arrows move a floating picture by 8 pixels; an inline one stays in its line, and the
  *     arrows move the caret.
  *   - In crop mode the arrows move the start side (Right, Left) or the top (Down, Up) over the
  *     picture, and Shift+Arrow the end side or the bottom; Enter or Escape ends it.
  *   - Escape leaves the picture, the caret after it: the way out of a floating one, which the
  *     arrows move.
  *
  * With Ctrl (Cmd on a Mac) as well, each step is 1 pixel or 1 degree.
  */
object HandleKeys:

  /** A step of the keys, in pixels or degrees, and the fine one. */
  val Step: Double     = 8
  val TurnStep: Double = 15
  val Fine: Double     = 1

  /** The gesture of `chord` on a picture in `mode`; `floating` says whether the picture floats. */
  def gesture(chord: KeyChord, mode: HandleMode, floating: Boolean): Option[Gesture] =
    val step = if chord.primary then Fine else Step
    mode match
      case HandleMode.Crop =>
        chord.key match
          case "Enter" | "Escape" if !chord.shift && !chord.alt => Some(Gesture.EndCrop)
          case "ArrowRight" if !chord.alt                       =>
            Some(if chord.shift then Gesture.Crop(Handle.End, step, 0)
            else Gesture.Crop(Handle.Start, step, 0))
          case "ArrowLeft" if !chord.alt =>
            Some(if chord.shift then Gesture.Crop(Handle.End, -step, 0)
            else Gesture.Crop(Handle.Start, -step, 0))
          case "ArrowDown" if !chord.alt =>
            Some(if chord.shift then Gesture.Crop(Handle.Bottom, 0, step)
            else Gesture.Crop(Handle.Top, 0, step))
          case "ArrowUp" if !chord.alt =>
            Some(if chord.shift then Gesture.Crop(Handle.Bottom, 0, -step)
            else Gesture.Crop(Handle.Top, 0, -step))
          case _ => None
      case HandleMode.Resize =>
        val turn = if chord.primary then Fine else TurnStep
        (chord.key, chord.shift, chord.alt) match
          case ("ArrowRight", true, alt)   => Some(Gesture.Resize(Handle.End, step, 0, !alt))
          case ("ArrowLeft", true, alt)    => Some(Gesture.Resize(Handle.End, -step, 0, !alt))
          case ("ArrowDown", true, alt)    => Some(Gesture.Resize(Handle.Bottom, 0, step, !alt))
          case ("ArrowUp", true, alt)      => Some(Gesture.Resize(Handle.Bottom, 0, -step, !alt))
          case ("ArrowRight", false, true) => Some(Gesture.Turn(turn))
          case ("ArrowLeft", false, true)  => Some(Gesture.Turn(-turn))
          case ("ArrowRight", false, false) if floating => Some(Gesture.Move(step, 0))
          case ("ArrowLeft", false, false) if floating  => Some(Gesture.Move(-step, 0))
          case ("ArrowDown", false, false) if floating  => Some(Gesture.Move(0, step))
          case ("ArrowUp", false, false) if floating    => Some(Gesture.Move(0, -step))
          case ("Escape", false, false)                 => Some(Gesture.Leave)
          case _                                        => None
