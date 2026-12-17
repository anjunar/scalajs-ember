package ember.editor.ribbon

/** The characters of the symbol gallery (docs/RIBBON-PLAN.md, 10.4): what one misses on a keyboard,
  * the commonest first, in groups.
  */
object Symbols:

  /** The groups: currency and signs, typography, arrows, mathematics, Greek. */
  val groups: Vector[Vector[String]] = Vector(
    Vector("€", "£", "¥", "¢", "§", "©", "®", "™", "°", "‰", "†", "‡", "¶", "№"),
    Vector("…", "–", "—", "„", "“", "”", "‚", "‘", "’", "«", "»", "‹", "›", "•", "·", "¡", "¿"),
    Vector("→", "←", "↑", "↓", "↔", "⇒", "⇐", "⇔"),
    Vector(
      "±",
      "×",
      "÷",
      "≤",
      "≥",
      "≠",
      "≈",
      "∞",
      "√",
      "∑",
      "∏",
      "∫",
      "∂",
      "∆",
      "∈",
      "∩",
      "∪",
      "¬",
      "½",
      "¼",
      "¾",
      "²",
      "³"
    ),
    Vector(
      "α",
      "β",
      "γ",
      "δ",
      "ε",
      "θ",
      "λ",
      "µ",
      "π",
      "ρ",
      "σ",
      "τ",
      "φ",
      "ω",
      "Γ",
      "Δ",
      "Σ",
      "Φ",
      "Ω"
    )
  )

  /** Every character, in the order of the gallery. */
  val all: Vector[String] = groups.flatten

  /** The columns of the gallery. */
  val Columns: Int = 9

  /** What the row of the characters used last shows before one was used. */
  val start: Vector[String] = Vector("€", "–", "„", "“", "→", "×")
