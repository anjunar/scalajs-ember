package ember.editor.browserdecoration

import ember.editor.decoration.*

/** The CSS a typed [[DecorationStyle]] becomes in the browser.
  *
  * Each value goes through a custom property named after the style, so that a page restyles a
  * decoration without knowing its rule: `--ember-spelling-underline: blue` turns the spelling line
  * blue, `--ember-table-selection` colours selected cells.
  */
object DecorationCss:

  /** The declarations of an inline decoration, for `::highlight(name)`. */
  def inline(style: DecorationStyle): String =
    val name  = style.name
    val lines = Vector(
      style.underline.map(_ => "underline"),
      Option.when(style.strike)("line-through")
    ).flatten
    Vector(
      style.background.map(color => s"background-color:var(--$name,${color.css})"),
      style.color.map(color => s"color:var(--$name-color,${color.css})"),
      Option.when(lines.nonEmpty)(s"text-decoration-line:${lines.mkString(" ")}"),
      style.underline.map(line => s"text-decoration-style:${kind(line.kind)}"),
      style.underline
        .flatMap(_.color)
        .map(color => s"text-decoration-color:var(--$name-underline,${color.css})")
    ).flatten.mkString(";")

  /** The declarations of a node decoration: its background and text colour. Lines are for text and
    * are not drawn around whole nodes.
    */
  def block(style: DecorationStyle): String =
    val name = style.name
    Vector(
      style.background.map(color => s"background-color:var(--$name,${color.css})"),
      style.color.map(color => s"color:var(--$name-color,${color.css})")
    ).flatten.mkString(";")

  /** A CSS string with `"` and `\` escaped, for an attribute selector. */
  def quote(value: String): String = value.flatMap {
    case '"'  => "\\\""
    case '\\' => "\\\\"
    case '\n' => "\\a "
    case char => char.toString
  }

  private def kind(kind: UnderlineKind): String = kind match
    case UnderlineKind.Solid  => "solid"
    case UnderlineKind.Double => "double"
    case UnderlineKind.Dotted => "dotted"
    case UnderlineKind.Dashed => "dashed"
    case UnderlineKind.Wavy   => "wavy"
