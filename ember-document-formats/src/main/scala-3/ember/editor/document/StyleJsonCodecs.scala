package ember.editor.document

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.json.*

import JsonValues.*

/** The JSON of the style sheet and its styles (docs/WORD-LEVEL-PLAN.md, 5.3.4): head nodes, written
  * by the envelope under the head like any other node.
  *
  * A [[StyleFormat]] is an object of up to five lists, each left out when empty:
  * `{"block":[...],"marks":[...],"cell":[...],"row":[...],"table":[...]}`. The lists are written by
  * the same registries as a node's `format` and `marks`, so a style may hold any property or mark
  * the document knows.
  */
object StyleJsonCodecs:

  private def styleFormat(
      value: StyleFormat,
      context: EncodeContext
  ): Either[EncodeError, Vector[(String, JsonValue)]] =
    for
      block <- FormatJson.formatAs("block", value.block, context)
      marks <- FormatJson.marksAs("marks", value.marks, context)
      cell  <- FormatJson.formatAs("cell", value.cell, context)
      row   <- FormatJson.formatAs("row", value.row, context)
      table <- FormatJson.formatAs("table", value.table, context)
    yield block ++ marks ++ cell ++ row ++ table

  private def readStyleFormat(
      payload: JsonValue.Obj,
      context: DecodeContext
  ): Either[DecodeError, StyleFormat] =
    for
      block <- FormatJson.readFormatAs("block", payload, context)
      marks <- FormatJson.readMarksAs("marks", payload, context)
      cell  <- FormatJson.readFormatAs("cell", payload, context)
      row   <- FormatJson.readFormatAs("row", payload, context)
      table <- FormatJson.readFormatAs("table", payload, context)
    yield StyleFormat(block, marks, cell, row, table)

  /** A format as the field `name`, left out when it gives nothing. */
  private def formatField(
      name: String,
      value: StyleFormat,
      context: EncodeContext
  ): Either[EncodeError, Vector[(String, JsonValue)]] =
    if value.isEmpty then Right(Vector.empty)
    else
      styleFormat(value, context.copy(path = context.path.field(name)))
        .map(fields => Vector(name -> JsonValue.Obj(fields)))

  private def readFormatField(
      name: String,
      payload: JsonValue.Obj,
      context: DecodeContext
  ): Either[DecodeError, StyleFormat] =
    payload.get(name) match
      case None | Some(JsonValue.Null) => Right(StyleFormat.empty)
      case Some(value)                 =>
        val at = context.path.field(name)
        value.asObject(at).flatMap(readStyleFormat(_, context.copy(path = at)))

  private def styleId(raw: String, at: DiagnosticPath): Either[DecodeError, StyleId] =
    StyleId.parse(raw).toRight(DecodeError.InvalidValue(s"Not a style id: `$raw`", at))

  private def optionalStyle(
      payload: JsonValue.Obj,
      name: String,
      at: DiagnosticPath
  ): Either[DecodeError, Option[StyleId]] =
    payload.optionalString(name, at).flatMap {
      case None      => Right(None)
      case Some(raw) => styleId(raw, at.field(name)).map(Some(_))
    }

  /** The sheet: `"defaults":{...}`, a [[StyleFormat]]; its styles are its children. */
  val styleSheet: NodeJsonCodec[StyleSheetNode] = new NodeJsonCodec[StyleSheetNode]:
    val nodeType: NodeType[StyleSheetNode] = StyleSheetNode

    def encode(
        node: StyleSheetNode,
        context: EncodeContext
    ): Either[EncodeError, Vector[(String, JsonValue)]] =
      formatField("defaults", node.defaults, context)

    def decode(
        id: NodeId,
        payload: JsonValue.Obj,
        context: DecodeContext
    ): Either[DecodeError, StyleSheetNode] =
      readFormatField("defaults", payload, context).map(StyleSheetNode(id, Vector.empty, _))

  /** A style:
    * `"style":"Heading1","kind":"paragraph","name":"Heading 1","basedOn":"Normal","next":"Normal"`,
    * `"format":{...}`, and where they are set `"linked"`, `"default":true`,
    * `"regions":{"firstRow":{...}}`, `"rowBand"`, `"columnBand"`, `"gallery":true`, `"priority"`
    * and `"hidden":true`.
    */
  val style: NodeJsonCodec[StyleNode] = new NodeJsonCodec[StyleNode]:
    val nodeType: NodeType[StyleNode] = StyleNode

    def encode(
        node: StyleNode,
        context: EncodeContext
    ): Either[EncodeError, Vector[(String, JsonValue)]] =
      val head = Vector(
        "style" -> JsonValue.Str(node.styleId.value),
        "kind"  -> JsonValue.Str(name(node.kind))
      ) ++
        Option.when(node.name.nonEmpty)("name" -> JsonValue.Str(node.name)) ++
        node.basedOn.map(id => "basedOn" -> JsonValue.Str(id.value)) ++
        node.next.map(id => "next" -> JsonValue.Str(id.value)) ++
        node.linked.map(id => "linked" -> JsonValue.Str(id.value)) ++
        Option.when(node.isDefault)("default" -> JsonValue.Bool(true))
      val tail =
        node.rowBand.map(size => "rowBand" -> JsonValue.num(size)) ++
          node.columnBand.map(size => "columnBand" -> JsonValue.num(size)) ++
          Option.when(node.gallery)("gallery" -> JsonValue.Bool(true)) ++
          node.priority.map(value => "priority" -> JsonValue.num(value)) ++
          Option.when(node.hidden)("hidden" -> JsonValue.Bool(true))
      val regionsAt = context.copy(path = context.path.field("regions"))
      for
        format  <- formatField("format", node.format, context)
        regions <- TableRegion.values.toVector
          .filter(region => node.regions.get(region).exists(!_.isEmpty))
          .foldLeft[Either[EncodeError, Vector[(String, JsonValue)]]](Right(Vector.empty)) {
            (done, region) =>
              done.flatMap(written =>
                formatField(name(region), node.regions(region), regionsAt).map(written ++ _)
              )
          }
      yield head ++ format ++
        Option.when(regions.nonEmpty)("regions" -> JsonValue.Obj(regions)).toVector ++ tail

    def decode(
        id: NodeId,
        payload: JsonValue.Obj,
        context: DecodeContext
    ): Either[DecodeError, StyleNode] =
      val at = context.path
      for
        key        <- payload.string("style", at).flatMap(styleId(_, at.field("style")))
        kind       <- enumField(payload, "kind", StyleKind.values, "a style kind")(at)
        title      <- payload.optionalString("name", at)
        basedOn    <- optionalStyle(payload, "basedOn", at)
        next       <- optionalStyle(payload, "next", at)
        linked     <- optionalStyle(payload, "linked", at)
        isDefault  <- flag(payload, "default", at)
        format     <- readFormatField("format", payload, context)
        regions    <- readRegions(payload, context)
        rowBand    <- optionalInt(payload, "rowBand", at)
        columnBand <- optionalInt(payload, "columnBand", at)
        gallery    <- flag(payload, "gallery", at)
        priority   <- optionalInt(payload, "priority", at)
        hidden     <- flag(payload, "hidden", at)
      yield StyleNode(
        id,
        key,
        kind,
        title.getOrElse(""),
        basedOn,
        next,
        linked,
        isDefault,
        format,
        regions,
        rowBand,
        columnBand,
        gallery,
        priority,
        hidden
      )

  private def readRegions(
      payload: JsonValue.Obj,
      context: DecodeContext
  ): Either[DecodeError, Map[TableRegion, StyleFormat]] =
    payload.get("regions") match
      case None | Some(JsonValue.Null) => Right(Map.empty)
      case Some(value)                 =>
        val at = context.path.field("regions")
        value.asObject(at).flatMap { regions =>
          regions.fields.foldLeft[Either[DecodeError, Map[TableRegion, StyleFormat]]](
            Right(Map.empty)
          ) { case (done, (key, _)) =>
            for
              read   <- done
              region <- named(TableRegion.values, "a table region")(key, at.field(key))
              format <- readFormatField(key, regions, context.copy(path = at))
            yield read + (region -> format)
          }
        }

  /** The head, the sheet and the styles. */
  /** The metadata: its set properties by name, `"title":"Report","creator":"Ada"`. */
  val metadata: NodeJsonCodec[MetadataNode] = new NodeJsonCodec[MetadataNode]:
    val nodeType: NodeType[MetadataNode] = MetadataNode

    def encode(
        node: MetadataNode,
        context: EncodeContext
    ): Either[EncodeError, Vector[(String, JsonValue)]] =
      Right(node.values.map((name, value) => name -> JsonValue.Str(value)))

    def decode(
        id: NodeId,
        payload: JsonValue.Obj,
        context: DecodeContext
    ): Either[DecodeError, MetadataNode] =
      MetadataNode.names
        .foldLeft[Either[DecodeError, Map[String, String]]](Right(Map.empty)) { (done, name) =>
          done.flatMap(found =>
            payload
              .optionalString(name, context.path)
              .map(_.fold(found)(value => found + (name -> value)))
          )
        }
        .map(values => MetadataNode.of(values).copy(id = id))

  val json: JsonSupport = JsonSupport.of(CoreJsonSupport.head, styleSheet, style, metadata)
