package ember.editor.document

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.json.*

import JsonValues.*

/** The JSON of the Word profile's marks and block properties (docs/WORD-LEVEL-PLAN.md, 5.3.1 to
  * 5.3.3), one codec per descriptor of `ember-format`.
  *
  * A mark is written as `{"mark":"<id>", ...its fields}`, a property as
  * `{"property":"<id>", ...its fields}`; the registries write the id, the codecs here the fields.
  * The comment of each codec shows its fields. Lengths are EMU, colours as [[JsonValues]] writes
  * them.
  */
object FormatJsonCodecs:

  private def mark[M <: TextMark](kind: MarkType[M])(write: M => Vector[(String, JsonValue)])(
      read: (JsonValue.Obj, DiagnosticPath) => Either[DecodeError, M]
  ): MarkJsonCodec[M] = new MarkJsonCodec[M]:
    val markId: MarkId                                = kind.markId
    def project(candidate: TextMark): Option[M]       = kind.project(candidate)
    def encode(value: M): Vector[(String, JsonValue)] = write(value)
    def decode(payload: JsonValue.Obj, at: DiagnosticPath): Either[DecodeError, M] =
      read(payload, at)

  private def presence(value: TextMark): MarkJsonCodec[TextMark] = new MarkJsonCodec[TextMark]:
    val markId: MarkId                                      = value.markId
    def project(candidate: TextMark): Option[TextMark]      = Option.when(candidate == value)(value)
    def encode(mark: TextMark): Vector[(String, JsonValue)] = Vector.empty
    def decode(payload: JsonValue.Obj, at: DiagnosticPath): Either[DecodeError, TextMark] =
      Right(value)

  private def property[P <: FormatProperty](kind: PropertyType[P])(
      write: P => Vector[(String, JsonValue)]
  )(read: (JsonValue.Obj, DiagnosticPath) => Either[DecodeError, P]): PropertyJsonCodec[P] =
    new PropertyJsonCodec[P]:
      val propertyId: PropertyId                        = kind.propertyId
      def project(candidate: FormatProperty): Option[P] = kind.project(candidate)
      def encode(value: P): Vector[(String, JsonValue)] = write(value)
      def decode(payload: JsonValue.Obj, at: DiagnosticPath): Either[DecodeError, P] =
        read(payload, at)

  private def lengthProperty[P <: FormatProperty](kind: PropertyType[P])(of: P => Length)(
      make: Length => P
  ): PropertyJsonCodec[P] =
    property(kind)(value => Vector("length" -> length(of(value))))((payload, at) =>
      lengthField(payload, "length", at).flatMap(value => guarded(at)(make(value)))
    )

  private def switch[P <: FormatProperty](kind: PropertyType[P])(of: P => Boolean)(
      make: Boolean => P
  ): PropertyJsonCodec[P] =
    property(kind)(value => Vector("on" -> JsonValue.Bool(of(value))))((payload, at) =>
      bool(payload, "on", at).map(make)
    )

  private def borderProperty[P <: FormatProperty](kind: PropertyType[P])(of: P => Border)(
      make: Border => P
  ): PropertyJsonCodec[P] =
    property(kind)(value => JsonValues.border(of(value)))((payload, at) =>
      readBorder(payload, at).map(make)
    )

  private def colorProperty[P <: FormatProperty](kind: PropertyType[P])(of: P => Color)(
      make: Color => P
  ): PropertyJsonCodec[P] =
    property(kind)(value => Vector("color" -> color(of(value))))((payload, at) =>
      colorField(payload, "color", at).map(make)
    )

  private def styleId(raw: String, at: DiagnosticPath): Either[DecodeError, StyleId] =
    StyleId.parse(raw).toRight(DecodeError.InvalidValue(s"Not a style id: `$raw`", at))

  // ---------------------------------------------------------------------------------------
  // Marks
  // ---------------------------------------------------------------------------------------

  /** `"font":"Calibri"`, and `"eastAsian"` and `"complex"` where a run has them. */
  val fontFamily: MarkJsonCodec[FontFamily] = mark(FontFamily) { value =>
    Vector("font" -> JsonValue.Str(value.font.name)) ++
      value.font.eastAsian.map("eastAsian" -> JsonValue.Str(_)) ++
      value.font.complex.map("complex" -> JsonValue.Str(_))
  } { (payload, at) =>
    for
      name      <- payload.string("font", at)
      eastAsian <- payload.optionalString("eastAsian", at)
      complex   <- payload.optionalString("complex", at)
      font      <- guarded(at)(FontName(name, eastAsian, complex))
    yield FontFamily(font)
  }

  /** `"size":139700`: 11 pt in EMU. */
  val fontSize: MarkJsonCodec[FontSize] =
    mark(FontSize)(value => Vector("size" -> length(value.size)))((payload, at) =>
      lengthField(payload, "size", at).flatMap(size => guarded(at)(FontSize(size)))
    )

  /** `"color":"#1f3864"`. */
  val textColor: MarkJsonCodec[TextColor] =
    mark(TextColor)(value => Vector("color" -> color(value.color)))((payload, at) =>
      colorField(payload, "color", at).map(TextColor(_))
    )

  /** `"color":"#ffff00"`. */
  val highlight: MarkJsonCodec[Highlight] =
    mark(Highlight)(value => Vector("color" -> color(value.color)))((payload, at) =>
      colorField(payload, "color", at).map(Highlight(_))
    )

  /** `"script":"superscript"`. */
  val verticalPosition: MarkJsonCodec[VerticalPosition] =
    mark(VerticalPosition)(value => Vector("script" -> JsonValue.Str(name(value.script))))(
      (payload, at) =>
        enumField(payload, "script", Script.values, "a script")(at).map(VerticalPosition(_))
    )

  /** `"spacing":-12700`: negative condenses. */
  val characterSpacing: MarkJsonCodec[CharacterSpacing] =
    mark(CharacterSpacing)(value => Vector("spacing" -> length(value.spacing)))((payload, at) =>
      lengthField(payload, "spacing", at).map(CharacterSpacing(_))
    )

  /** `"tag":"de-DE"`. */
  val language: MarkJsonCodec[Language] =
    mark(Language)(value => Vector("tag" -> JsonValue.Str(value.tag.value)))((payload, at) =>
      payload
        .string("tag", at)
        .flatMap(raw =>
          LanguageTag
            .parse(raw)
            .toRight(DecodeError.InvalidValue(s"Not a language tag: `$raw`", at.field("tag")))
        )
        .map(Language(_))
    )

  /** `"kind":"double","color":"auto"`. */
  val underlineStyle: MarkJsonCodec[UnderlineStyle] = mark(UnderlineStyle) { value =>
    Vector("kind" -> JsonValue.Str(name(value.kind)), "color" -> color(value.color))
  } { (payload, at) =>
    for
      kind  <- enumField(payload, "kind", UnderlineKind.values, "an underline kind")(at)
      color <- colorField(payload, "color", at)
    yield UnderlineStyle(kind, color)
  }

  /** `"style":"Strong"`. */
  val characterStyle: MarkJsonCodec[CharacterStyle] =
    mark(CharacterStyle)(value => Vector("style" -> JsonValue.Str(value.style.value)))(
      (payload, at) =>
        payload.string("style", at).flatMap(styleId(_, at.field("style"))).map(CharacterStyle(_))
    )

  val allCaps: MarkJsonCodec[TextMark]   = presence(AllCaps)
  val smallCaps: MarkJsonCodec[TextMark] = presence(SmallCaps)
  val hidden: MarkJsonCodec[TextMark]    = presence(Hidden)
  val noProof: MarkJsonCodec[TextMark]   = presence(NoProof)

  /** The codecs of `ember-format`'s marks; the five of the rich-text profile come from
    * `StandardJsonSupport.marks`.
    */
  val marks: MarkSupport = MarkSupport.of(
    fontFamily,
    fontSize,
    textColor,
    highlight,
    verticalPosition,
    characterSpacing,
    language,
    underlineStyle,
    characterStyle,
    allCaps,
    smallCaps,
    hidden,
    noProof
  )

  // ---------------------------------------------------------------------------------------
  // Block properties
  // ---------------------------------------------------------------------------------------

  /** `"align":"justify"`. */
  val alignment: PropertyJsonCodec[Alignment] =
    property(Alignment)(value => Vector("align" -> JsonValue.Str(name(value.align))))(
      (payload, at) =>
        enumField(payload, "align", Align.values, "an alignment")(at).map(Alignment(_))
    )

  /** `"direction":"rightToLeft"`. */
  val textDirection: PropertyJsonCodec[TextDirection] =
    property(TextDirection)(value => Vector("direction" -> JsonValue.Str(name(value.direction))))(
      (payload, at) =>
        enumField(payload, "direction", Direction.values, "a direction")(at).map(TextDirection(_))
    )

  /** `"length":457200`, and so for the other lengths of a paragraph. */
  val indentStart: PropertyJsonCodec[IndentStart] =
    lengthProperty(IndentStart)(_.length)(IndentStart(_))
  val indentEnd: PropertyJsonCodec[IndentEnd] = lengthProperty(IndentEnd)(_.length)(IndentEnd(_))
  val firstLineIndent: PropertyJsonCodec[FirstLineIndent] =
    lengthProperty(FirstLineIndent)(_.length)(FirstLineIndent(_))
  val spaceBefore: PropertyJsonCodec[SpaceBefore] =
    lengthProperty(SpaceBefore)(_.length)(SpaceBefore(_))
  val spaceAfter: PropertyJsonCodec[SpaceAfter] =
    lengthProperty(SpaceAfter)(_.length)(SpaceAfter(_))

  /** `"rule":"multiple","per240":259`, or `"rule":"atLeast"` and `"exactly"` with `"height"`. */
  val lineSpacing: PropertyJsonCodec[LineSpacing] = property(LineSpacing) { value =>
    value.rule match
      case LineRule.Multiple(per240) =>
        Vector("rule" -> JsonValue.Str("multiple"), "per240" -> JsonValue.num(per240))
      case LineRule.AtLeast(height) =>
        Vector("rule" -> JsonValue.Str("atLeast"), "height" -> length(height))
      case LineRule.Exactly(height) =>
        Vector("rule" -> JsonValue.Str("exactly"), "height" -> length(height))
  } { (payload, at) =>
    payload.string("rule", at).flatMap {
      case "multiple" =>
        payload
          .int("per240", at)
          .flatMap(value => guarded(at)(LineSpacing(LineRule.Multiple(value))))
      case "atLeast" =>
        lengthField(payload, "height", at)
          .flatMap(value => guarded(at)(LineSpacing(LineRule.AtLeast(value))))
      case "exactly" =>
        lengthField(payload, "height", at)
          .flatMap(value => guarded(at)(LineSpacing(LineRule.Exactly(value))))
      case other => Left(DecodeError.InvalidValue(s"Not a line rule: `$other`", at.field("rule")))
    }
  }

  /** `"on":true`, and so for the other switches. */
  val contextualSpacing: PropertyJsonCodec[ContextualSpacing] =
    switch(ContextualSpacing)(_.on)(ContextualSpacing(_))
  val keepWithNext: PropertyJsonCodec[KeepWithNext] = switch(KeepWithNext)(_.on)(KeepWithNext(_))
  val keepLines: PropertyJsonCodec[KeepLines]       = switch(KeepLines)(_.on)(KeepLines(_))
  val pageBreakBefore: PropertyJsonCodec[PageBreakBefore] =
    switch(PageBreakBefore)(_.on)(PageBreakBefore(_))
  val widowControl: PropertyJsonCodec[WidowControl] = switch(WidowControl)(_.on)(WidowControl(_))
  val suppressHyphenation: PropertyJsonCodec[SuppressHyphenation] =
    switch(SuppressHyphenation)(_.on)(SuppressHyphenation(_))

  /** `"stops":[{"position":914400,"align":"decimal","leader":"dots"}],"cleared":[457200]`; `align`
    * and `leader` are left out at `start` and `blank`.
    */
  val tabStops: PropertyJsonCodec[TabStops] = property(TabStops) { value =>
    Vector("stops" -> JsonValue.Arr(value.stops.map(tabStop))) ++
      Option.when(value.cleared.nonEmpty)("cleared" -> JsonValue.Arr(value.cleared.map(length)))
  } { (payload, at) =>
    for
      stops   <- payload.array("stops", at).flatMap(each(_, at.field("stops"))(readTabStop))
      cleared <- payload.get("cleared") match
        case None | Some(JsonValue.Null) => Right(Vector.empty)
        case Some(value)                 =>
          value.asArray(at.field("cleared")).flatMap(each(_, at.field("cleared"))(readLength))
    yield TabStops(stops.sortBy(_.position), cleared)
  }

  /** `"style":"single","width":6350,"color":"auto","space":0`, and so for every side. */
  val borderTop: PropertyJsonCodec[BorderTop] = borderProperty(BorderTop)(_.border)(BorderTop(_))
  val borderBottom: PropertyJsonCodec[BorderBottom] =
    borderProperty(BorderBottom)(_.border)(BorderBottom(_))
  val borderStart: PropertyJsonCodec[BorderStart] =
    borderProperty(BorderStart)(_.border)(BorderStart(_))
  val borderEnd: PropertyJsonCodec[BorderEnd] = borderProperty(BorderEnd)(_.border)(BorderEnd(_))
  val borderBetween: PropertyJsonCodec[BorderBetween] =
    borderProperty(BorderBetween)(_.border)(BorderBetween(_))

  /** `"color":"#d9e2f3"`. */
  val shading: PropertyJsonCodec[Shading] = colorProperty(Shading)(_.fill)(Shading(_))

  /** `"style":"Heading1"`. */
  val paragraphStyle: PropertyJsonCodec[ParagraphStyle] =
    property(ParagraphStyle)(value => Vector("style" -> JsonValue.Str(value.style.value)))(
      (payload, at) =>
        payload.string("style", at).flatMap(styleId(_, at.field("style"))).map(ParagraphStyle(_))
    )

  /** `"level":7`. */
  val outlineLevel: PropertyJsonCodec[OutlineLevel] =
    property(OutlineLevel)(value => Vector("level" -> JsonValue.num(value.level)))((payload, at) =>
      payload.int("level", at).flatMap(level => guarded(at)(OutlineLevel(level)))
    )

  /** `"definition":"bullets","level":0` for a numbered paragraph; no field for "not numbered". */
  val numbering: PropertyJsonCodec[Numbering] = property(Numbering) {
    case Numbering.Numbered(definition, level) =>
      Vector("definition" -> JsonValue.Str(definition.value), "level" -> JsonValue.num(level))
    case Numbering.Unnumbered => Vector.empty
  } { (payload, at) =>
    payload.optionalString("definition", at).flatMap {
      case None      => Right(Numbering.Unnumbered)
      case Some(raw) =>
        for
          definition <- NumberingId
            .parse(raw)
            .toRight(
              DecodeError.InvalidValue(s"Not a numbering id: `$raw`", at.field("definition"))
            )
          level    <- payload.int("level", at)
          numbered <- guarded(at)(Numbering.Numbered(definition, level))
        yield numbered
    }
  }

  /** `"start":1`. */
  val numberingRestart: PropertyJsonCodec[NumberingRestart] =
    property(NumberingRestart)(value => Vector("start" -> JsonValue.num(value.start)))(
      (payload, at) =>
        payload.int("start", at).flatMap(start => guarded(at)(NumberingRestart(start)))
    )

  /** `"color":"#e7e6e6"`. */
  val cellShading: PropertyJsonCodec[CellShading] =
    colorProperty(CellShading)(_.fill)(CellShading(_))

  /** `"align":"center"`. */
  val cellVerticalAlignment: PropertyJsonCodec[CellVerticalAlignment] =
    property(CellVerticalAlignment)(value => Vector("align" -> JsonValue.Str(name(value.align))))(
      (payload, at) =>
        enumField(payload, "align", VerticalAlign.values, "a vertical alignment")(at)
          .map(CellVerticalAlignment(_))
    )

  /** The codecs of every block property of `ember-format`. */
  val properties: PropertySupport = PropertySupport.of(
    alignment,
    textDirection,
    indentStart,
    indentEnd,
    firstLineIndent,
    spaceBefore,
    spaceAfter,
    lineSpacing,
    contextualSpacing,
    keepWithNext,
    keepLines,
    pageBreakBefore,
    widowControl,
    tabStops,
    borderTop,
    borderBottom,
    borderStart,
    borderEnd,
    borderBetween,
    shading,
    paragraphStyle,
    outlineLevel,
    numbering,
    numberingRestart,
    suppressHyphenation,
    cellShading,
    cellVerticalAlignment
  )
