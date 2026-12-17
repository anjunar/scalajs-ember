package ember.editor.section

import ember.editor.core.*
import ember.editor.format.NumberFormat
import ember.editor.json.*

/** The JSON of sections (docs/WORD-LEVEL-PLAN.md, 5.2.3 and 5.3.3): the two section nodes, whose
  * page setup is written under `setup`, and the page properties. A length is a whole number of EMU,
  * an enum case its name with a lower-case first letter, as the Word profile writes them.
  *
  * The Word profile takes these through its additions (D-WL77): `ember-document-formats` does not
  * know sections, so that the mail profile pays nothing for them.
  */
object SectionJsonCodecs:

  private def guarded[A](at: DiagnosticPath)(make: => A): Either[DecodeError, A] =
    try Right(make)
    catch
      case refused: EditorContractViolation =>
        Left(DecodeError.InvalidValue(refused.getMessage, at))

  private def length(value: Length): JsonValue = JsonValue.num(value.toEmu)

  private def lengthAt(payload: JsonValue.Obj, name: String, at: DiagnosticPath) =
    payload.int(name, at).map(Length.emu)

  private def optionalLength(payload: JsonValue.Obj, name: String, at: DiagnosticPath) =
    payload.get(name) match
      case None | Some(JsonValue.Null) => Right(Length.zero)
      case Some(value)                 => value.asInt(at.field(name)).map(Length.emu)

  private def wire(value: Any): String =
    val text = value.toString
    text.take(1).toLowerCase + text.drop(1)

  private def named[E](values: Array[E], what: String)(
      raw: String,
      at: DiagnosticPath
  ): Either[DecodeError, E] =
    values.find(wire(_) == raw).toRight(DecodeError.InvalidValue(s"`$raw` is not $what.", at))

  private def enumAt[E](payload: JsonValue.Obj, name: String, values: Array[E], what: String)(
      at: DiagnosticPath
  ): Either[DecodeError, E] =
    payload.string(name, at).flatMap(named(values, what)(_, at.field(name)))

  private def property[P <: FormatProperty](kind: PropertyType[P])(
      write: P => Vector[(String, JsonValue)]
  )(read: (JsonValue.Obj, DiagnosticPath) => Either[DecodeError, P]): PropertyJsonCodec[P] =
    new PropertyJsonCodec[P]:
      val propertyId: PropertyId                        = kind.propertyId
      def project(candidate: FormatProperty): Option[P] = kind.project(candidate)
      def encode(value: P): Vector[(String, JsonValue)] = write(value)
      def decode(payload: JsonValue.Obj, at: DiagnosticPath): Either[DecodeError, P] =
        read(payload, at)

  val pageSize: PropertyJsonCodec[PageSize] =
    property(PageSize)(size =>
      Vector("width" -> length(size.width), "height" -> length(size.height))
    ) { (payload, at) =>
      for
        width  <- lengthAt(payload, "width", at)
        height <- lengthAt(payload, "height", at)
        size   <- guarded(at)(PageSize(width, height))
      yield size
    }

  val pageMargins: PropertyJsonCodec[PageMargins] =
    property(PageMargins)(margins =>
      Vector(
        "top"    -> length(margins.top),
        "bottom" -> length(margins.bottom),
        "start"  -> length(margins.start),
        "end"    -> length(margins.end),
        "header" -> length(margins.header),
        "footer" -> length(margins.footer)
      ) ++ Option.when(margins.gutter != Length.zero)("gutter" -> length(margins.gutter))
    ) { (payload, at) =>
      for
        top     <- lengthAt(payload, "top", at)
        bottom  <- lengthAt(payload, "bottom", at)
        start   <- lengthAt(payload, "start", at)
        end     <- lengthAt(payload, "end", at)
        header  <- lengthAt(payload, "header", at)
        footer  <- lengthAt(payload, "footer", at)
        gutter  <- optionalLength(payload, "gutter", at)
        margins <- guarded(at)(PageMargins(top, bottom, start, end, header, footer, gutter))
      yield margins
    }

  val sectionColumns: PropertyJsonCodec[SectionColumns] =
    property(SectionColumns)(columns =>
      Vector("count" -> JsonValue.num(columns.count), "space" -> length(columns.space)) ++
        Option.when(columns.separator)("separator" -> JsonValue.Bool(true)) ++
        Option.when(!columns.equal)("widths" -> JsonValue.arr(columns.widths.map(length))) ++
        Option.when(!columns.equal)("spaces" -> JsonValue.arr(columns.spaces.map(length)))
    ) { (payload, at) =>
      def lengths(name: String): Either[DecodeError, Vector[Length]] =
        payload.get(name) match
          case None | Some(JsonValue.Null) => Right(Vector.empty)
          case Some(value)                 =>
            value.asArray(at.field(name)).flatMap { items =>
              items.zipWithIndex.foldLeft[Either[DecodeError, Vector[Length]]](
                Right(Vector.empty)
              ) { case (done, (item, index)) =>
                done.flatMap(read =>
                  item.asInt(at.field(name).index(index)).map(read :+ Length.emu(_))
                )
              }
            }
      for
        count     <- payload.int("count", at)
        space     <- lengthAt(payload, "space", at)
        separator <- payload.get("separator") match
          case None | Some(JsonValue.Null) => Right(false)
          case Some(JsonValue.Bool(on))    => Right(on)
          case Some(other)                 =>
            Left(
              DecodeError.TypeMismatch("boolean", JsonValue.kindOf(other), at.field("separator"))
            )
        widths  <- lengths("widths")
        spaces  <- lengths("spaces")
        columns <- guarded(at)(SectionColumns(count, space, separator, widths, spaces))
      yield columns
    }

  val sectionBreak: PropertyJsonCodec[SectionBreak] =
    property(SectionBreak)(value => Vector("start" -> JsonValue.Str(wire(value.start))))(
      (payload, at) =>
        enumAt(payload, "start", SectionStart.values, "a section start")(at).map(SectionBreak(_))
    )

  val pageNumbering: PropertyJsonCodec[PageNumbering] =
    property(PageNumbering)(value =>
      Vector("format" -> JsonValue.Str(wire(value.format))) ++
        value.start.map(start => "start" -> JsonValue.num(start))
    ) { (payload, at) =>
      for
        format <- enumAt(payload, "format", NumberFormat.values, "a number format")(at)
        start  <- payload.get("start") match
          case None | Some(JsonValue.Null) => Right(None)
          case Some(value)                 => value.asInt(at.field("start")).map(Some(_))
        numbering <- guarded(at)(PageNumbering(format, start))
      yield numbering
    }

  val titlePage: PropertyJsonCodec[TitlePage] =
    property(TitlePage)(value => Vector("on" -> JsonValue.Bool(value.on)))((payload, at) =>
      payload.required("on", at).flatMap {
        case JsonValue.Bool(on) => Right(TitlePage(on))
        case other              =>
          Left(DecodeError.TypeMismatch("boolean", JsonValue.kindOf(other), at.field("on")))
      }
    )

  val verticalAlignment: PropertyJsonCodec[PageVerticalAlignment] =
    property(PageVerticalAlignment)(value => Vector("align" -> JsonValue.Str(wire(value.align))))(
      (payload, at) =>
        enumAt(payload, "align", PageAlign.values, "a vertical alignment")(at)
          .map(PageVerticalAlignment(_))
    )

  val oddEvenPages: PropertyJsonCodec[OddEvenPages] =
    property(OddEvenPages)(value => Vector("on" -> JsonValue.Bool(value.on)))((payload, at) =>
      payload.required("on", at).flatMap {
        case JsonValue.Bool(on) => Right(OddEvenPages(on))
        case other              =>
          Left(DecodeError.TypeMismatch("boolean", JsonValue.kindOf(other), at.field("on")))
      }
    )

  /** Line numbers (WL9): the count, the first number, the restart, and the distance where one is
    * given.
    */
  val lineNumbering: PropertyJsonCodec[LineNumbering] =
    property(LineNumbering)(value =>
      Vector(
        "countBy" -> JsonValue.num(value.countBy),
        "start"   -> JsonValue.num(value.start),
        "restart" -> JsonValue.Str(wire(value.restart))
      ) ++ value.distance.map(distance => "distance" -> length(distance))
    ) { (payload, at) =>
      for
        countBy <- payload.int("countBy", at)
        start   <- payload.int("start", at)
        restart <- enumAt(payload, "restart", LineNumberRestart.values, "a line number restart")(at)
        distance <- payload.get("distance") match
          case None | Some(JsonValue.Null) => Right(None)
          case Some(value)                 =>
            value.asInt(at.field("distance")).map(emu => Some(Length.emu(emu)))
        numbering <- guarded(at)(LineNumbering(countBy, start, distance, restart))
      yield numbering
    }

  val suppressLineNumbers: PropertyJsonCodec[SuppressLineNumbers] =
    property(SuppressLineNumbers)(value => Vector("on" -> JsonValue.Bool(value.on)))(
      (payload, at) =>
        payload.required("on", at).flatMap {
          case JsonValue.Bool(on) => Right(SuppressLineNumbers(on))
          case other              =>
            Left(DecodeError.TypeMismatch("boolean", JsonValue.kindOf(other), at.field("on")))
        }
    )

  val hyphenation: PropertyJsonCodec[Hyphenation] =
    property(Hyphenation)(value =>
      Vector(
        "auto"  -> JsonValue.Bool(value.auto),
        "limit" -> JsonValue.num(value.limit),
        "caps"  -> JsonValue.Bool(value.caps)
      ) ++ value.zone.map(zone => "zone" -> length(zone))
    ) { (payload, at) =>
      def flag(name: String): Either[DecodeError, Boolean] =
        payload.required(name, at).flatMap {
          case JsonValue.Bool(on) => Right(on)
          case other              =>
            Left(DecodeError.TypeMismatch("boolean", JsonValue.kindOf(other), at.field(name)))
        }
      for
        auto  <- flag("auto")
        limit <- payload.int("limit", at)
        caps  <- flag("caps")
        zone  <- payload.get("zone") match
          case None | Some(JsonValue.Null) => Right(None)
          case Some(value)                 =>
            value.asInt(at.field("zone")).map(emu => Some(Length.emu(emu)))
        hyphenation <- guarded(at)(Hyphenation(auto, zone, limit, caps))
      yield hyphenation
    }

  // One axis of a floating picture, flat under its prefix: `acrossFrom`, `across`, `acrossAlign`.
  private def axis(prefix: String, value: FloatAxis): Vector[(String, JsonValue)] =
    Vector(prefix + "From" -> JsonValue.Str(wire(value.from))) ++
      Option.when(value.offset != Length.zero)(prefix -> length(value.offset)) ++
      value.align.map(align => prefix + "Align" -> JsonValue.Str(wire(align)))

  private def axisAt(
      payload: JsonValue.Obj,
      prefix: String,
      at: DiagnosticPath
  ): Either[DecodeError, FloatAxis] =
    for
      from <- enumAt(payload, prefix + "From", FloatFrom.values, "a frame of a floating picture")(
        at
      )
      offset <- optionalLength(payload, prefix, at)
      align  <- payload.get(prefix + "Align") match
        case None | Some(JsonValue.Null) => Right(None)
        case Some(_)                     =>
          enumAt(payload, prefix + "Align", FloatAlign.values, "an alignment")(at).map(Some(_))
    yield FloatAxis(from, offset, align)

  val floating: PropertyJsonCodec[Floating] =
    property(Floating) { value =>
      val distances = value.distances
      axis("across", value.horizontal) ++ axis("down", value.vertical) ++
        Vector("wrap" -> JsonValue.Str(wire(value.wrap))) ++
        Vector(
          "distanceTop"    -> distances.top,
          "distanceBottom" -> distances.bottom,
          "distanceStart"  -> distances.start,
          "distanceEnd"    -> distances.end
        ).collect { case (name, distance) if distance != Length.zero => name -> length(distance) }
    } { (payload, at) =>
      for
        horizontal <- axisAt(payload, "across", at)
        vertical   <- axisAt(payload, "down", at)
        wrap       <- enumAt(payload, "wrap", FloatWrap.values, "a wrap")(at)
        top        <- optionalLength(payload, "distanceTop", at)
        bottom     <- optionalLength(payload, "distanceBottom", at)
        start      <- optionalLength(payload, "distanceStart", at)
        end        <- optionalLength(payload, "distanceEnd", at)
        floating   <- guarded(at)(
          Floating(horizontal, vertical, wrap, FloatDistances(top, bottom, start, end))
        )
      yield floating
    }

  /** The page properties. */
  val properties: PropertySupport = PropertySupport.of(
    pageSize,
    pageMargins,
    sectionColumns,
    sectionBreak,
    pageNumbering,
    titlePage,
    verticalAlignment,
    oddEvenPages,
    lineNumbering,
    suppressLineNumbers,
    hyphenation,
    floating
  )

  val section: NodeJsonCodec[SectionNode] = new NodeJsonCodec[SectionNode]:
    val nodeType: NodeType[SectionNode] = SectionNode

    def encode(
        node: SectionNode,
        context: EncodeContext
    ): Either[EncodeError, Vector[(String, JsonValue)]] =
      FormatJson.formatAs("setup", node.setup, context)

    def decode(
        id: NodeId,
        payload: JsonValue.Obj,
        context: DecodeContext
    ): Either[DecodeError, SectionNode] =
      FormatJson.readFormatAs("setup", payload, context).map(SectionNode(id, _))

  val firstSection: NodeJsonCodec[FirstSectionNode] = new NodeJsonCodec[FirstSectionNode]:
    val nodeType: NodeType[FirstSectionNode] = FirstSectionNode

    def encode(
        node: FirstSectionNode,
        context: EncodeContext
    ): Either[EncodeError, Vector[(String, JsonValue)]] =
      FormatJson.formatAs("setup", node.setup, context)

    def decode(
        id: NodeId,
        payload: JsonValue.Obj,
        context: DecodeContext
    ): Either[DecodeError, FirstSectionNode] =
      FormatJson.readFormatAs("setup", payload, context).map(FirstSectionNode(id, _))

  /** A header or footer: its role and variant, `header` and `default` as JSON writes enum cases. */
  val headerFooter: NodeJsonCodec[HeaderFooterNode] = new NodeJsonCodec[HeaderFooterNode]:
    val nodeType: NodeType[HeaderFooterNode] = HeaderFooterNode

    def encode(
        node: HeaderFooterNode,
        context: EncodeContext
    ): Either[EncodeError, Vector[(String, JsonValue)]] =
      Right(
        Vector(
          "role"    -> JsonValue.Str(wire(node.role)),
          "variant" -> JsonValue.Str(wire(node.variant))
        )
      )

    def decode(
        id: NodeId,
        payload: JsonValue.Obj,
        context: DecodeContext
    ): Either[DecodeError, HeaderFooterNode] =
      for
        role <- enumAt(payload, "role", HeaderFooterRole.values, "a header or footer role")(
          context.path
        )
        variant <- enumAt(
          payload,
          "variant",
          HeaderFooterVariant.values,
          "a header or footer variant"
        )(context.path)
      yield HeaderFooterNode(id, role, variant)

  /** A text box: its width and height in EMU, and its format with its floating (WL9). */
  val textBox: NodeJsonCodec[TextBoxNode] = new NodeJsonCodec[TextBoxNode]:
    val nodeType: NodeType[TextBoxNode] = TextBoxNode

    def encode(
        node: TextBoxNode,
        context: EncodeContext
    ): Either[EncodeError, Vector[(String, JsonValue)]] =
      FormatJson
        .format(node.format, context)
        .map(format =>
          Vector("width" -> length(node.width), "height" -> length(node.height)) ++ format
        )

    def decode(
        id: NodeId,
        payload: JsonValue.Obj,
        context: DecodeContext
    ): Either[DecodeError, TextBoxNode] =
      val at = context.path
      for
        width  <- lengthAt(payload, "width", at)
        height <- lengthAt(payload, "height", at)
        format <- FormatJson.readFormat(payload, context)
        box    <- guarded(at)(TextBoxNode(id, width, height, format = format))
      yield box

  /** The section nodes, their headers and footers, text boxes and the page properties, to add to a
    * profile's JSON.
    */
  val json: JsonSupport =
    JsonSupport.of(section, firstSection, headerFooter, textBox).withProperties(properties)
