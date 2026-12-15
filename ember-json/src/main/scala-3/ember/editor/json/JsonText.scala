package ember.editor.json

import ember.editor.core.*

/** Die Plattformgrenze: Text zu [[JsonValue]] und zurueck.
  *
  * FX0: reading text is the platform's (`JsonTextPlatform`): `js.JSON.parse` on Scala.js, a strict
  * parser of this module on the JVM. Both give the same value for the same text, under the same
  * limits and with the first error found in the same order. Writing is shared and was never
  * `js.JSON.stringify`; only a number that is not a whole number up to 2^53 is written by the
  * platform, in JavaScript's form on both. Alles darueber arbeitet auf dem ADT.
  */
object JsonText:

  /** Liest Text und konvertiert ihn vollstaendig ins ADT.
    *
    * ==Was hier nicht geprueft werden kann==
    *
    * `js.JSON.parse` fasst doppelte Objektschluessel zusammen, bevor dieses Modul den Wert zu sehen
    * bekommt: aus `{"a":1,"a":2}` wird `{"a":2}`, und die erste Belegung ist dann spurlos
    * verschwunden. Das ist keine Nachlaessigkeit, sondern die Semantik der Plattformfunktion -- ein
    * eigener Parser koennte es melden, waere aber ein zweiter, schlechter getesteter JSON-Parser
    * fuer eine Diagnose, die kein Datenverlust ist: der letzte Wert gewinnt, deterministisch und
    * dokumentiert.
    *
    * The JVM's parser (FX0) keeps this rule on purpose, and JavaScript's order of an object's keys
    * with it: keys that are array indices first, in ascending order, then the others in the order
    * of their first occurrence. The same text gives the same [[JsonValue]] on both platforms.
    *
    * '''Doppelte Node-IDs bleiben davon unberuehrt.''' Sie sind der Fall, der wirklich zaehlt, und
    * deshalb steht die Knotenliste im Format als Array und nicht als Objekt, das nach ID
    * schluesselt -- so bleibt eine doppelte ID sichtbar und wird zum Fehler
    * ([[DecodeError.DuplicateNodeId]]).
    *
    * The text of a [[DecodeError.MalformedJson]] is the platform's and may differ between them.
    */
  def parse(text: String, limits: DecodeLimits): Either[DecodeError, JsonValue] =
    if text.length > limits.maxSourceChars then
      Left(
        DecodeError
          .LimitExceeded("maxSourceChars", limits.maxSourceChars, text.length, DiagnosticPath.Root)
      )
    else JsonTextPlatform.parse(text, limits)

  /** Der erste Fehler bricht ab. §19.2: "bevor eine Session oder View entsteht" -- eine
    * Teilkonvertierung waere schon der halbgueltige Zustand, den die Abnahme ausschliesst.
    */
  private[json] def collect[A, B](items: Iterable[A])(
      step: A => Either[DecodeError, B]
  ): Either[DecodeError, Vector[B]] =
    val built                        = Vector.newBuilder[B]
    val iterator                     = items.iterator
    var failure: Option[DecodeError] = None
    while iterator.hasNext && failure.isEmpty do
      step(iterator.next()) match
        case Right(value) => built += value
        case Left(error)  => failure = Some(error)
    failure.toLeft(built.result())

  /** Serialisiert.
    *
    * '''Eigener Serialisierer, nicht `js.JSON.stringify`.''' Zwei Gruende, beide praktisch:
    *
    *   1. '''Feldreihenfolge.''' Die Ausgabe muss bei gleichem Dokument byteweise gleich sein,
    *      sonst sind Roundtrip-Fixtures wertlos. Hier bestimmt sie der Aufbau des
    *      [[JsonValue.Obj]], nicht die Einfuegereihenfolge eines JavaScript-Objekts.
    *   1. '''Einbettbarkeit.''' Der Payload landet spaeter in einem `<script>`-Tag (§16). Ein
    *      `</script` im Text wuerde ihn dort beenden -- deshalb entkommen `<`, `>` und `&`
    *      grundsaetzlich, und U+2028/U+2029 dazu, die in JavaScript-Quelltext Zeilentrenner sind.
    *      Das Ergebnis bleibt gewoehnliches JSON; jeder Parser liest dieselben Zeichen.
    */
  def render(value: JsonValue): String =
    val out = new StringBuilder
    write(value, out)
    out.result()

  /** Serialisiert eingerueckt, fuer Menschen.
    *
    * '''Nicht die Wire-Form.''' [[render]] bleibt die: kompakt, weil jedes eingefuegte Leerzeichen
    * den byteweisen Vergleich zweier Staende erschwert. Diese Fassung ist fuer Diagnoseausgaben und
    * Demos -- gleiche Zeichenmaskierung, gleiche Feldreihenfolge, nur lesbar umbrochen.
    */
  def renderPretty(value: JsonValue, indent: String = "  "): String =
    val out = new StringBuilder
    writePretty(value, out, indent, 0)
    out.result()

  private def writePretty(
      value: JsonValue,
      out: StringBuilder,
      indent: String,
      level: Int
  ): Unit =
    def newline(at: Int): Unit =
      out += '\n'
      var step = 0
      while step < at do
        out ++= indent
        step += 1

    value match
      case JsonValue.Arr(items) if items.nonEmpty =>
        out += '['
        items.zipWithIndex.foreach { (item, index) =>
          if index > 0 then out += ','
          newline(level + 1)
          writePretty(item, out, indent, level + 1)
        }
        newline(level)
        out += ']'
      case JsonValue.Obj(fields) if fields.nonEmpty =>
        out += '{'
        fields.zipWithIndex.foreach { case ((key, item), index) =>
          if index > 0 then out += ','
          newline(level + 1)
          quote(key, out)
          out ++= ": "
          writePretty(item, out, indent, level + 1)
        }
        newline(level)
        out += '}'
      case other => write(other, out)

  private def write(value: JsonValue, out: StringBuilder): Unit = value match
    case JsonValue.Null       => out ++= "null"
    case JsonValue.Bool(flag) => out ++= (if flag then "true" else "false")
    case JsonValue.Num(value) => out ++= renderNumber(value)
    case JsonValue.Str(text)  => quote(text, out)
    case JsonValue.Arr(items) =>
      out += '['
      var first = true
      items.foreach { item =>
        if !first then out += ','
        first = false
        write(item, out)
      }
      out += ']'
    case JsonValue.Obj(fields) =>
      out += '{'
      var first = true
      fields.foreach { (key, item) =>
        if !first then out += ','
        first = false
        quote(key, out)
        out += ':'
        write(item, out)
      }
      out += '}'

  /** Ganze Zahlen ohne `.0`. Ein `1.0` waere gueltiges JSON, aber ein Roundtrip-Unterschied. */
  private def renderNumber(value: Double): String =
    if value.isWhole && value.abs <= 9007199254740991d then value.toLong.toString
    else JsonTextPlatform.formatNumber(value)

  private def quote(text: String, out: StringBuilder): Unit =
    out += '"'
    text.foreach {
      case '"'                          => out ++= "\\\""
      case '\\'                         => out ++= "\\\\"
      case '\n'                         => out ++= "\\n"
      case '\r'                         => out ++= "\\r"
      case '\t'                         => out ++= "\\t"
      case '<'                          => out ++= "\\u003c"
      case '>'                          => out ++= "\\u003e"
      case '&'                          => out ++= "\\u0026"
      case ' '                          => out ++= "\\u2028"
      case ' '                          => out ++= "\\u2029"
      case character if character < ' ' =>
        out ++= "\\u%04x".format(character.toInt)
      case character => out += character
    }
    out += '"'
