package ember.editor.browser

import ember.editor.core.*

/** A key combination, normalised, on any platform: the neutral twin of `ember-browser`'s
  * `Shortcut`, which reads itself from a DOM `KeyboardEvent`.
  *
  * The fields mean what `Shortcut`'s mean. `key` is spelt as the DOM spells `KeyboardEvent.key`
  * (`"Enter"`, `"Tab"`, `"ArrowLeft"`, a letter in lower case), so that one binding table serves
  * the browser and JavaFX alike; `primary` is the platform's command modifier, `Cmd` on Apple
  * keyboards and `Ctrl` elsewhere.
  *
  * A twin and not a move: `Shortcut.of(dom.KeyboardEvent)` is part of 2.0's API and cannot leave
  * `ember-browser`, so the browser converts (`Shortcut.chord`, `KeyboardBindings.fromChords`).
  */
final case class KeyChord(
    key: String,
    primary: Boolean = false,
    shift: Boolean = false,
    alt: Boolean = false
)

object KeyChord:

  /** Letters are compared in lower case; named keys keep their spelling. */
  def normalise(key: String): String = if key.length == 1 then key.toLowerCase else key

  /** A chord with its key normalised. */
  def of(
      key: String,
      primary: Boolean = false,
      shift: Boolean = false,
      alt: Boolean = false
  ): KeyChord =
    KeyChord(normalise(key), primary, shift, alt)

  /** Whether a surface looks at this chord in its shortcut table at all: a key without a modifier
    * that produces one character is typing, and typing takes the input path.
    */
  def isShortcutCandidate(chord: KeyChord): Boolean =
    chord.primary || chord.alt || chord.key.length > 1

/** Maps a key combination to a dispatch: the neutral twin of `KeyBinding`. Partial, for the same
  * reason [[InputBinding]] is.
  */
type ChordBinding = PartialFunction[KeyChord, EditorSession => Either[UpdateError, DispatchOutcome]]

/** A shortcut table, in order: the neutral twin of `KeyboardBindings`. */
final class ChordBindings private (val bindings: Vector[ChordBinding]):

  /** Every binding for this chord, in order: the first is tried first, and a command that answers
    * `Pass` lets the next one try.
    */
  def resolveAll(chord: KeyChord): Vector[EditorSession => Either[UpdateError, DispatchOutcome]] =
    bindings.collect { case binding if binding.isDefinedAt(chord) => binding(chord) }

  def resolve(chord: KeyChord): Option[EditorSession => Either[UpdateError, DispatchOutcome]] =
    resolveAll(chord).headOption

  def ++(other: ChordBindings): ChordBindings = new ChordBindings(bindings ++ other.bindings)

object ChordBindings:

  val empty: ChordBindings = new ChordBindings(Vector.empty)

  def of(bindings: ChordBinding*): ChordBindings = new ChordBindings(bindings.toVector)
