package ember.editor.browser

import ember.editor.core.*
import ember.editor.input.*
import org.scalajs.dom

import scala.scalajs.js

/** The shortcut table of an editor, in order. */
final class KeyboardBindings private (val bindings: Vector[KeyBinding]):

  /** Every binding for this combination, in order. See [[InputBindings.resolveAll]]. */
  def resolveAll(
      shortcut: Shortcut
  ): Vector[EditorSession => Either[UpdateError, DispatchOutcome]] =
    bindings.collect { case binding if binding.isDefinedAt(shortcut) => binding(shortcut) }

  def resolve(shortcut: Shortcut): Option[EditorSession => Either[UpdateError, DispatchOutcome]] =
    resolveAll(shortcut).headOption

  def ++(other: KeyboardBindings): KeyboardBindings = new KeyboardBindings(
    bindings ++ other.bindings
  )

object KeyboardBindings:

  val empty: KeyboardBindings = new KeyboardBindings(Vector.empty)

  def of(bindings: KeyBinding*): KeyboardBindings = new KeyboardBindings(bindings.toVector)

  /** A platform-neutral table in the browser's terms (from 2.1.0): each of its bindings becomes one
    * binding here, in the same order, so that `resolveAll` finds the same commands in the same
    * order.
    */
  def fromChords(chords: ChordBindings): KeyboardBindings =
    new KeyboardBindings(chords.bindings.map { binding =>
      {
        case shortcut if binding.isDefinedAt(shortcut.chord) => binding(shortcut.chord)
      }: KeyBinding
    })
