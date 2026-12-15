package ember.editor.document

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.json.*
import ember.editor.list.ListNumbering

import JsonValues.*

/** The JSON of numbering (docs/WORD-LEVEL-PLAN.md, 5.4): the numbering sheet and its definitions,
  * head nodes like the styles, and the property through which a list names its definition.
  *
  * A level is an object whose defaults are left out:
  * `{"format":"lowerRoman","pattern":"%3.","start":1,"restart":"never","suffix":"space","legal":true,`
  * `"label":[...marks],"block":[...properties],"linkedStyle":"Heading3"}`. `restart` is left out
  * for "after any higher level", is `"never"`, or is the number of the level it restarts after.
  */
object NumberingJsonCodecs:

  private def numberingId(raw: String, at: DiagnosticPath): Either[DecodeError, NumberingId] =
    NumberingId.parse(raw).toRight(DecodeError.InvalidValue(s"Not a numbering id: `$raw`", at))

  private def level(
      value: NumberingLevel,
      context: EncodeContext
  ): Either[EncodeError, JsonValue] =
    val head = Vector("format" -> JsonValue.Str(name(value.format))) ++
      Option.when(value.pattern.nonEmpty)("pattern" -> JsonValue.Str(value.pattern)) ++
      Option.when(value.start != 1)("start" -> JsonValue.num(value.start)) ++
      (value.restart match
        case LevelRestart.AfterHigher       => None
        case LevelRestart.Never             => Some("restart" -> JsonValue.Str("never"))
        case LevelRestart.AfterLevel(after) => Some("restart" -> JsonValue.num(after))) ++
      Option.when(value.suffix != LevelSuffix.Tab)("suffix" -> JsonValue.Str(name(value.suffix))) ++
      Option.when(value.legal)("legal" -> JsonValue.Bool(true))
    for
      label <- FormatJson.marksAs("label", value.labelMarks, context)
      block <- FormatJson.formatAs("block", value.block, context)
    yield JsonValue.Obj(
      head ++ label ++ block ++
        value.linkedStyle.map(style => "linkedStyle" -> JsonValue.Str(style.value))
    )

  private def readRestart(
      payload: JsonValue.Obj,
      at: DiagnosticPath
  ): Either[DecodeError, LevelRestart] =
    payload.get("restart") match
      case None | Some(JsonValue.Null)  => Right(LevelRestart.AfterHigher)
      case Some(JsonValue.Str("never")) => Right(LevelRestart.Never)
      case Some(other: JsonValue.Str)   =>
        Left(DecodeError.InvalidValue(s"Not a restart: `${other.value}`", at.field("restart")))
      case Some(other) => other.asInt(at.field("restart")).map(LevelRestart.AfterLevel(_))

  private def readLevel(
      value: JsonValue,
      context: DecodeContext
  ): Either[DecodeError, NumberingLevel] =
    val at = context.path
    value.asObject(at).flatMap { payload =>
      for
        format  <- enumField(payload, "format", NumberFormat.values, "a number format")(at)
        pattern <- payload.optionalString("pattern", at)
        start   <- optionalInt(payload, "start", at)
        restart <- readRestart(payload, at)
        suffix  <- payload.get("suffix") match
          case None | Some(JsonValue.Null) => Right(LevelSuffix.Tab)
          case Some(_) => enumField(payload, "suffix", LevelSuffix.values, "a suffix")(at)
        legal  <- flag(payload, "legal", at)
        label  <- FormatJson.readMarksAs("label", payload, context)
        block  <- FormatJson.readFormatAs("block", payload, context)
        linked <- payload.optionalString("linkedStyle", at).flatMap {
          case None      => Right(None)
          case Some(raw) =>
            StyleId
              .parse(raw)
              .toRight(DecodeError.InvalidValue(s"Not a style id: `$raw`", at.field("linkedStyle")))
              .map(Some(_))
        }
        level <- guarded(at)(
          NumberingLevel(
            format,
            pattern.getOrElse(""),
            start.getOrElse(1),
            restart,
            suffix,
            legal,
            label,
            block,
            linked
          )
        )
      yield level
    }

  /** The numbering sheet: no fields; its definitions are its children. */
  val numberingSheet: NodeJsonCodec[NumberingSheetNode] = new NodeJsonCodec[NumberingSheetNode]:
    val nodeType: NodeType[NumberingSheetNode] = NumberingSheetNode

    def encode(
        node: NumberingSheetNode,
        context: EncodeContext
    ): Either[EncodeError, Vector[(String, JsonValue)]] = Right(Vector.empty)

    def decode(
        id: NodeId,
        payload: JsonValue.Obj,
        context: DecodeContext
    ): Either[DecodeError, NumberingSheetNode] = Right(NumberingSheetNode(id, Vector.empty))

  /** A definition: `"definition":"numbers","name":"Numbers","levels":[...]`. */
  val definition: NodeJsonCodec[NumberingDefinitionNode] =
    new NodeJsonCodec[NumberingDefinitionNode]:
      val nodeType: NodeType[NumberingDefinitionNode] = NumberingDefinitionNode

      def encode(
          node: NumberingDefinitionNode,
          context: EncodeContext
      ): Either[EncodeError, Vector[(String, JsonValue)]] =
        val at = context.path.field("levels")
        node.levels.zipWithIndex
          .foldLeft[Either[EncodeError, Vector[JsonValue]]](Right(Vector.empty)) {
            case (done, (value, index)) =>
              done.flatMap(written =>
                level(value, context.copy(path = at.index(index))).map(written :+ _)
              )
          }
          .map(levels =>
            Vector("definition" -> JsonValue.Str(node.definition.value)) ++
              Option.when(node.name.nonEmpty)("name" -> JsonValue.Str(node.name)) ++
              Vector("levels" -> JsonValue.Arr(levels))
          )

      def decode(
          id: NodeId,
          payload: JsonValue.Obj,
          context: DecodeContext
      ): Either[DecodeError, NumberingDefinitionNode] =
        val at = context.path
        for
          key    <- payload.string("definition", at).flatMap(numberingId(_, at.field("definition")))
          title  <- payload.optionalString("name", at)
          items  <- payload.array("levels", at)
          levels <- items.zipWithIndex.foldLeft[Either[DecodeError, Vector[NumberingLevel]]](
            Right(Vector.empty)
          ) { case (done, (item, index)) =>
            done.flatMap(read =>
              readLevel(item, context.copy(path = at.field("levels").index(index))).map(read :+ _)
            )
          }
        yield NumberingDefinitionNode(id, key, levels, title.getOrElse(""))

  /** `"definition":"numbers"`, and `"continues":true` for a list that continues. */
  val listNumbering: PropertyJsonCodec[ListNumbering] = new PropertyJsonCodec[ListNumbering]:
    val propertyId: PropertyId                                    = ListNumbering.propertyId
    def project(candidate: FormatProperty): Option[ListNumbering] = ListNumbering.project(candidate)
    def encode(value: ListNumbering): Vector[(String, JsonValue)] =
      Vector("definition" -> JsonValue.Str(value.definition.value)) ++
        Option.when(value.continues)("continues" -> JsonValue.Bool(true))
    def decode(payload: JsonValue.Obj, at: DiagnosticPath): Either[DecodeError, ListNumbering] =
      for
        definition <- payload
          .string("definition", at)
          .flatMap(numberingId(_, at.field("definition")))
        continues <- flag(payload, "continues", at)
      yield ListNumbering(definition, continues)

  /** The property of the list module. */
  val properties: PropertySupport = PropertySupport.of(listNumbering)

  /** The numbering sheet and its definitions. */
  val json: JsonSupport = JsonSupport.of(numberingSheet, definition)
