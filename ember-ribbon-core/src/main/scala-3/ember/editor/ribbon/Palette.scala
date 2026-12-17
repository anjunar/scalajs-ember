package ember.editor.ribbon

/** A colour of the swatches with what it is named by: a hue and a tint, as keys of the ribbon's
  * texts (docs/RIBBON-PLAN.md, 10.3).
  */
final case class PaletteColour(rgb: Int, hue: String, tint: Option[String])

/** The colours a colour control offers where its item has none of its own to offer: eight hues in
  * five tints, the base colours first, then three lighter rows and a darker one.
  */
object Palette:

  /** The base colours and their keys. */
  val hues: Vector[(String, Int)] = Vector(
    "colour-ink"    -> 0x2c302d,
    "colour-clay"   -> 0xaf491f,
    "colour-ochre"  -> 0xb7791f,
    "colour-moss"   -> 0x5b7a3a,
    "colour-petrol" -> 0x2f7f79,
    "colour-blue"   -> 0x2f5f9e,
    "colour-plum"   -> 0x7a4a8c,
    "colour-grey"   -> 0x747b72
  )

  /** The tints under the base row: a key, and how far to white or, below zero, to black. */
  val tints: Vector[(String, Double)] = Vector(
    "tint-lighter-40" -> 0.4,
    "tint-lighter-60" -> 0.6,
    "tint-lighter-80" -> 0.8,
    "tint-darker-30"  -> -0.3
  )

  /** The rows of the swatches, from the top. */
  val rows: Vector[Vector[PaletteColour]] =
    hues.map((hue, rgb) => PaletteColour(rgb, hue, None)) +:
      tints.map((tint, amount) =>
        hues.map((hue, rgb) => PaletteColour(tinted(rgb, amount), hue, Some(tint)))
      )

  /** What a text colour control applies before one was used: the palette's warm red. */
  val Start: Int = 0xaf491f

  /** A colour mixed with white by `amount`, or with black where `amount` is below zero. */
  def tinted(rgb: Int, amount: Double): Int =
    def part(shift: Int): Int =
      val value = (rgb >> shift) & 0xff
      val mixed = if amount >= 0 then value + (255 - value) * amount else value + value * amount
      math.round(mixed).toInt << shift
    part(16) | part(8) | part(0)

  /** The colour's entry, if the swatches have it. */
  def find(rgb: Int): Option[PaletteColour] = rows.iterator.flatten.find(_.rgb == rgb)

  // The colours of Word's highlighter, which a document's file names by word.
  private val highlights: Map[Int, String] = Map(
    0xffff00 -> "colour-yellow",
    0x00ff00 -> "colour-bright-green",
    0x00ffff -> "colour-turquoise",
    0xff00ff -> "colour-pink",
    0x0000ff -> "colour-bright-blue",
    0xff0000 -> "colour-red",
    0x000080 -> "colour-dark-blue",
    0x008080 -> "colour-teal",
    0x008000 -> "colour-green",
    0x800080 -> "colour-violet",
    0x800000 -> "colour-dark-red",
    0x808000 -> "colour-dark-yellow",
    0x808080 -> "colour-grey-50",
    0xc0c0c0 -> "colour-grey-25",
    0x000000 -> "colour-black",
    0xffffff -> "colour-white"
  )

  /** What a colour is called, in the words of the ribbon's texts: a swatch's hue and tint, one of
    * Word's highlight colours, or else its digits, `#c0ffee`.
    */
  def name(rgb: Int, word: String => String): String = find(rgb) match
    case Some(colour) =>
      colour.tint.fold(word(colour.hue))(tint => s"${word(colour.hue)}, ${word(tint)}")
    case None => highlights.get(rgb & 0xffffff).fold(BoundValue.show(rgb))(word)

  /** Whether dark marks read better on the colour than white ones. */
  def isLight(rgb: Int): Boolean =
    0.299 * ((rgb >> 16) & 0xff) + 0.587 * ((rgb >> 8) & 0xff) + 0.114 * (rgb & 0xff) > 140
