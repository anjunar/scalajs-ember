package ember.editor.review

import ember.editor.core.*
import ember.editor.json.*

/** The JSON of the review (docs/WORD-LEVEL-PLAN.md, 5.9): the switch, the comments, the marks and
  * the properties. A change is written where it is used, as an object with its id, its author and
  * its date: the marks of one change repeat it, which keeps every mark readable on its own.
  */
object ReviewJson:

  // ---------------------------------------------------------------------------------------
  // Values
  // ---------------------------------------------------------------------------------------

  private def author(value: Author): JsonValue =
    JsonValue.Obj(
      Vector("id" -> JsonValue.Str(value.id), "name" -> JsonValue.Str(value.name)) ++
        Option.when(value.initials.nonEmpty)("initials" -> JsonValue.Str(value.initials))
    )

  private def readAuthor(value: JsonValue, at: DiagnosticPath): Either[DecodeError, Author] =
    for
      payload  <- value.asObject(at)
      id       <- payload.string("id", at)
      name     <- payload.string("name", at)
      initials <- payload.optionalString("initials", at)
      author   <- guarded(at)(Author(id, name, initials.getOrElse("")))
    yield author

  private def date(at: Option[Timestamp]): Vector[(String, JsonValue)] =
    at.map(value => "at" -> JsonValue.Str(value.iso)).toVector

  private def readDate(
      payload: JsonValue.Obj,
      at: DiagnosticPath
  ): Either[DecodeError, Option[Timestamp]] =
    payload.optionalString("at", at).flatMap {
      case None       => Right(None)
      case Some(text) =>
        Timestamp
          .parse(text)
          .map(Some(_))
          .toRight(DecodeError.InvalidValue(s"`$text` is not a date.", at.field("at")))
    }

  private def change(value: Change): JsonValue =
    JsonValue.Obj(
      Vector("id" -> JsonValue.Str(value.id), "author" -> author(value.author)) ++ date(value.at)
    )

  private def readChange(payload: JsonValue.Obj, at: DiagnosticPath): Either[DecodeError, Change] =
    for
      value <- payload.objectAt("change", at)
      where = at.field("change")
      id     <- value.string("id", where)
      by     <- value.required("author", where).flatMap(readAuthor(_, where.field("author")))
      when   <- readDate(value, where)
      result <- guarded(where)(Change(id, by, when))
    yield result

  private def move(value: Option[String]): Vector[(String, JsonValue)] =
    value.map(id => "move" -> JsonValue.Str(id)).toVector

  private def guarded[A](at: DiagnosticPath)(value: => A): Either[DecodeError, A] =
    try Right(value)
    catch
      case error: EditorContractViolation => Left(DecodeError.InvalidValue(error.getMessage, at))

  // ---------------------------------------------------------------------------------------
  // Marks
  // ---------------------------------------------------------------------------------------

  private abstract class ReviewMarkCodec[M <: TextMark](kind: MarkType[M]) extends MarkJsonCodec[M]:
    val markId: MarkId                     = kind.markId
    def project(mark: TextMark): Option[M] = kind.project(mark)

  val inserted: MarkJsonCodec[Inserted] = new ReviewMarkCodec(Inserted):
    def encode(mark: Inserted): Vector[(String, JsonValue)] =
      Vector("change" -> change(mark.change)) ++ move(mark.move)
    def decode(payload: JsonValue.Obj, at: DiagnosticPath): Either[DecodeError, Inserted] =
      for
        made  <- readChange(payload, at)
        moved <- payload.optionalString("move", at)
      yield Inserted(made, moved)

  val deleted: MarkJsonCodec[Deleted] = new ReviewMarkCodec(Deleted):
    def encode(mark: Deleted): Vector[(String, JsonValue)] =
      Vector("change" -> change(mark.change)) ++ move(mark.move)
    def decode(payload: JsonValue.Obj, at: DiagnosticPath): Either[DecodeError, Deleted] =
      for
        made  <- readChange(payload, at)
        moved <- payload.optionalString("move", at)
      yield Deleted(made, moved)

  /** The previous marks with the codecs of the context: they are any of the profile's. */
  val reformatted: MarkJsonCodec[Reformatted] = new ReviewMarkCodec(Reformatted):
    def encode(mark: Reformatted): Vector[(String, JsonValue)] =
      throw EditorContractViolation("A format change is written with its context.")
    def decode(payload: JsonValue.Obj, at: DiagnosticPath): Either[DecodeError, Reformatted] =
      Left(DecodeError.InvalidValue("A format change is read with its context.", at))
    override def encodeIn(
        mark: Reformatted,
        context: EncodeContext
    ): Either[EncodeError, Vector[(String, JsonValue)]] =
      FormatJson
        .marksAs("previous", mark.previous, context)
        .map(previous => Vector("change" -> change(mark.change)) ++ previous)
    override def decodeIn(
        payload: JsonValue.Obj,
        context: DecodeContext,
        at: DiagnosticPath
    ): Either[DecodeError, Reformatted] =
      for
        made     <- readChange(payload, at)
        previous <- FormatJson.readMarksAs("previous", payload, context.copy(path = at))
      yield Reformatted(made, previous)

  val comments: MarkJsonCodec[CommentRefs] = new ReviewMarkCodec(CommentRefs):
    def encode(mark: CommentRefs): Vector[(String, JsonValue)] =
      Vector(
        "threads" -> JsonValue.arr(mark.threads.toVector.map(_.value).sorted.map(JsonValue.Str(_)))
      )
    def decode(payload: JsonValue.Obj, at: DiagnosticPath): Either[DecodeError, CommentRefs] =
      for
        items   <- payload.array("threads", at)
        threads <- items.zipWithIndex.foldLeft[Either[DecodeError, Set[NodeId]]](Right(Set.empty)) {
          case (acc, (item, index)) =>
            for
              set  <- acc
              text <- item.asString(at.field("threads").index(index))
              id   <- NodeId
                .parse(text)
                .toRight(DecodeError.InvalidValue(s"`$text` is no node id.", at.field("threads")))
            yield set + id
        }
      yield CommentRefs(threads)

  // ---------------------------------------------------------------------------------------
  // Properties
  // ---------------------------------------------------------------------------------------

  private def flag[P <: FormatProperty](kind: PropertyType[P], make: Change => P, of: P => Change) =
    new PropertyJsonCodec[P]:
      val propertyId: PropertyId                        = kind.propertyId
      def project(candidate: FormatProperty): Option[P] = kind.project(candidate)
      def encode(value: P): Vector[(String, JsonValue)] = Vector("change" -> change(of(value)))
      def decode(payload: JsonValue.Obj, at: DiagnosticPath): Either[DecodeError, P] =
        readChange(payload, at).map(make)

  val paragraphInserted: PropertyJsonCodec[ParagraphInserted] =
    flag(ParagraphInserted, ParagraphInserted(_), _.change)
  val paragraphDeleted: PropertyJsonCodec[ParagraphDeleted] =
    flag(ParagraphDeleted, ParagraphDeleted(_), _.change)
  val rowInserted: PropertyJsonCodec[RowInserted] = flag(RowInserted, RowInserted(_), _.change)
  val rowDeleted: PropertyJsonCodec[RowDeleted]   = flag(RowDeleted, RowDeleted(_), _.change)

  private def kind(value: TextBlockKind): JsonValue = value match
    case TextBlockKind.Paragraph      => JsonValue.Str("paragraph")
    case TextBlockKind.Heading(level) => JsonValue.Str(s"heading-$level")

  private def readKind(text: String, at: DiagnosticPath): Either[DecodeError, TextBlockKind] =
    text match
      case "paragraph" => Right(TextBlockKind.Paragraph)
      case heading
          if heading.startsWith("heading-") && heading
            .drop(8)
            .toIntOption
            .exists(level => level >= 1 && level <= 6) =>
        Right(TextBlockKind.Heading(heading.drop(8).toInt))
      case other => Left(DecodeError.InvalidValue(s"`$other` is not a kind of block.", at))

  val formatChanged: PropertyJsonCodec[FormatChanged] = new PropertyJsonCodec[FormatChanged]:
    val propertyId: PropertyId                                    = FormatChanged.propertyId
    def project(candidate: FormatProperty): Option[FormatChanged] = FormatChanged.project(candidate)
    def encode(value: FormatChanged): Vector[(String, JsonValue)] =
      throw EditorContractViolation("A format change is written with its context.")
    def decode(payload: JsonValue.Obj, at: DiagnosticPath): Either[DecodeError, FormatChanged] =
      Left(DecodeError.InvalidValue("A format change is read with its context.", at))
    override def encodeIn(
        value: FormatChanged,
        context: EncodeContext
    ): Either[EncodeError, Vector[(String, JsonValue)]] =
      FormatJson
        .formatAs("previous", value.previous, context)
        .map(previous =>
          Vector("change" -> change(value.change)) ++ previous ++
            value.kind.map(made => "kind" -> kind(made)).toVector
        )
    override def decodeIn(
        payload: JsonValue.Obj,
        context: DecodeContext,
        at: DiagnosticPath
    ): Either[DecodeError, FormatChanged] =
      for
        made     <- readChange(payload, at)
        previous <- FormatJson.readFormatAs("previous", payload, context.copy(path = at))
        raw      <- payload.optionalString("kind", at)
        kinds    <- raw.fold[Either[DecodeError, Option[TextBlockKind]]](Right(None))(text =>
          readKind(text, at.field("kind")).map(Some(_))
        )
      yield FormatChanged(made, previous, kinds)

  // ---------------------------------------------------------------------------------------
  // Nodes
  // ---------------------------------------------------------------------------------------

  val trackChanges: NodeJsonCodec[TrackChangesNode] = new NodeJsonCodec[TrackChangesNode]:
    val nodeType: NodeType[TrackChangesNode] = TrackChangesNode
    def encode(
        node: TrackChangesNode,
        context: EncodeContext
    ): Either[EncodeError, Vector[(String, JsonValue)]] =
      Right(Vector.empty)
    def decode(
        id: NodeId,
        payload: JsonValue.Obj,
        context: DecodeContext
    ): Either[DecodeError, TrackChangesNode] =
      Right(TrackChangesNode(id))

  val protection: NodeJsonCodec[ProtectionNode] = new NodeJsonCodec[ProtectionNode]:
    val nodeType: NodeType[ProtectionNode] = ProtectionNode
    def encode(
        node: ProtectionNode,
        context: EncodeContext
    ): Either[EncodeError, Vector[(String, JsonValue)]] =
      Right(
        Vector(
          "restriction" -> JsonValue.Str(node.restriction.wordName),
          "enforced"    -> JsonValue.Bool(node.enforced)
        ) ++ node.password.map(hash =>
          "password" -> JsonValue.obj(
            "algorithm" -> JsonValue.Str(hash.algorithm),
            "hash"      -> JsonValue.Str(hash.hash),
            "salt"      -> JsonValue.Str(hash.salt),
            "spinCount" -> JsonValue.num(hash.spinCount)
          )
        )
      )
    def decode(
        id: NodeId,
        payload: JsonValue.Obj,
        context: DecodeContext
    ): Either[DecodeError, ProtectionNode] =
      val at = context.path
      for
        name        <- payload.string("restriction", at)
        restriction <- EditingRestriction
          .named(name)
          .toRight(
            DecodeError.InvalidValue(s"`$name` is no editing restriction.", at.field("restriction"))
          )
        enforced <- payload.get("enforced") match
          case Some(JsonValue.Bool(value)) => Right(value)
          case None                        => Right(false)
          case Some(other)                 =>
            Left(DecodeError.TypeMismatch("boolean", JsonValue.kindOf(other), at.field("enforced")))
        password <- payload.get("password") match
          case None | Some(JsonValue.Null) => Right(None)
          case Some(value)                 =>
            val inner = at.field("password")
            for
              fields    <- value.asObject(inner)
              algorithm <- fields.string("algorithm", inner)
              hash      <- fields.string("hash", inner)
              salt      <- fields.string("salt", inner)
              spinCount <- fields.int("spinCount", inner)
            yield Some(ProtectionHash(algorithm, hash, salt, spinCount))
      yield ProtectionNode(id, restriction, enforced, password)

  val commentsPart: NodeJsonCodec[CommentsNode] = new NodeJsonCodec[CommentsNode]:
    val nodeType: NodeType[CommentsNode] = CommentsNode
    def encode(
        node: CommentsNode,
        context: EncodeContext
    ): Either[EncodeError, Vector[(String, JsonValue)]] =
      Right(Vector.empty)
    def decode(
        id: NodeId,
        payload: JsonValue.Obj,
        context: DecodeContext
    ): Either[DecodeError, CommentsNode] =
      Right(CommentsNode(id))

  val thread: NodeJsonCodec[CommentThreadNode] = new NodeJsonCodec[CommentThreadNode]:
    val nodeType: NodeType[CommentThreadNode] = CommentThreadNode
    def encode(
        node: CommentThreadNode,
        context: EncodeContext
    ): Either[EncodeError, Vector[(String, JsonValue)]] =
      Right(Option.when(node.resolved)("resolved" -> JsonValue.Bool(true)).toVector)
    def decode(
        id: NodeId,
        payload: JsonValue.Obj,
        context: DecodeContext
    ): Either[DecodeError, CommentThreadNode] =
      payload.get("resolved") match
        case None | Some(JsonValue.Null)    => Right(CommentThreadNode(id))
        case Some(JsonValue.Bool(resolved)) => Right(CommentThreadNode(id, resolved = resolved))
        case Some(other)                    =>
          Left(
            DecodeError.TypeMismatch(
              "boolean",
              JsonValue.kindOf(other),
              context.path.field("resolved")
            )
          )

  val comment: NodeJsonCodec[CommentNode] = new NodeJsonCodec[CommentNode]:
    val nodeType: NodeType[CommentNode] = CommentNode
    def encode(
        node: CommentNode,
        context: EncodeContext
    ): Either[EncodeError, Vector[(String, JsonValue)]] =
      Right(Vector("author" -> author(node.author)) ++ date(node.at))
    def decode(
        id: NodeId,
        payload: JsonValue.Obj,
        context: DecodeContext
    ): Either[DecodeError, CommentNode] =
      for
        by <- payload
          .required("author", context.path)
          .flatMap(readAuthor(_, context.path.field("author")))
        when <- readDate(payload, context.path)
      yield CommentNode(id, by, when)

  /** Everything of the review, to add to a profile's JSON. */
  val json: JsonSupport =
    JsonSupport
      .of(trackChanges, commentsPart, thread, comment, protection)
      .withMarks(MarkSupport.of(inserted, deleted, reformatted, comments))
      .withProperties(
        PropertySupport
          .of(paragraphInserted, paragraphDeleted, formatChanged, rowInserted, rowDeleted)
      )
