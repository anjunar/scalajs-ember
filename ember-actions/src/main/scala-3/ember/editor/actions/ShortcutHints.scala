package ember.editor.actions

import ember.editor.input.KeyChord

/** The keys that do what an item does, for screen tips and menus (docs/RIBBON-PLAN.md, 5.8): item
  * id, or `id:n` for the option `n` of a choice, to [[KeyChord]].
  *
  * The bindings are partial functions and cannot be listed, so the table is written by hand, and a
  * test keeps it true: pressing the chord in one session and running the item in a twin of it must
  * leave the same document and the same selection.
  */
object ShortcutHints:

  /** Keys of the tables both platforms read (`DocumentInput`, `StandardInput`). */
  val bound: Vector[(String, KeyChord)] = Vector(
    "undo"         -> KeyChord("z", primary = true),
    "redo"         -> KeyChord("y", primary = true),
    "bold"         -> KeyChord("b", primary = true),
    "italic"       -> KeyChord("i", primary = true),
    "underline"    -> KeyChord("u", primary = true),
    "alignment:0"  -> KeyChord("l", primary = true),
    "alignment:1"  -> KeyChord("e", primary = true),
    "alignment:2"  -> KeyChord("r", primary = true),
    "alignment:3"  -> KeyChord("j", primary = true),
    "find-replace" -> KeyChord("f", primary = true)
  )

  /** Keys each platform answers itself: the clipboard's and Select All. */
  val platform: Vector[(String, KeyChord)] = Vector(
    "cut"        -> KeyChord("x", primary = true),
    "copy"       -> KeyChord("c", primary = true),
    "paste"      -> KeyChord("v", primary = true),
    "select-all" -> KeyChord("a", primary = true)
  )

  /** The ribbon's own keys, which it answers itself with `Ctrl` on every platform (9.2), by the id
    * of what the key does in the ribbon's menu.
    */
  val ribbon: Vector[(String, KeyChord)] = Vector(
    "ribbon-collapse" -> KeyChord("F1", primary = true)
  )

  private val table: Map[String, KeyChord] = (bound ++ platform).toMap

  private val own: Map[String, KeyChord] = ribbon.toMap

  /** The chord of one of the ribbon's own keys, which is `Ctrl` on a Mac as well. */
  def ribbonChord(id: String): Option[KeyChord] = own.get(id)

  /** The chord of an item, if it has one. */
  def chord(id: String): Option[KeyChord] = table.get(id)

  /** A chord as the user reads it: `Strg+B` in German, `Ctrl+B` in English, `⌘B` on a Mac. */
  def show(chord: KeyChord, text: ActionText, mac: Boolean): String =
    val words = RibbonText.over(text)
    val key   = if chord.key.length == 1 then chord.key.toUpperCase else chord.key
    if mac then
      (if chord.alt then "⌥" else "") + (if chord.shift then "⇧" else "") +
        (if chord.primary then "⌘" else "") + key
    else
      Vector(
        Option.when(chord.primary)(words("key-ctrl")),
        Option.when(chord.alt)(words("key-alt")),
        Option.when(chord.shift)(words("key-shift")),
        Some(key)
      ).flatten.mkString("+")

  /** A chord as `aria-keyshortcuts` writes it: `Control+B`, `Meta+B` on a Mac. */
  def aria(chord: KeyChord, mac: Boolean): String =
    Vector(
      Option.when(chord.primary)(if mac then "Meta" else "Control"),
      Option.when(chord.alt)("Alt"),
      Option.when(chord.shift)("Shift"),
      Some(if chord.key.length == 1 then chord.key.toUpperCase else chord.key)
    ).flatten.mkString("+")
