package ember.editor.review

import ember.editor.core.*
import ember.editor.document.ForeignInlineNode

import scala.util.Random

/** What Word's Restrict Editing lets the reader of a protected document do
  * (docs/WORD-LEVEL-PLAN.md, 5.13; WL10, D-WL242): its `w:edit` values.
  */
enum EditingRestriction(val wordName: String):

  /** No changes: the document is read, and only its editable ranges are written. */
  case ReadOnly extends EditingRestriction("readOnly")

  /** Comments only, and the editable ranges. */
  case Comments extends EditingRestriction("comments")

  /** Every edit is tracked: tracking stays on, and no change is accepted or rejected. */
  case TrackedChanges extends EditingRestriction("trackedChanges")

  /** Filling in forms. Ember has no form fields: it treats the document as read-only. */
  case Forms extends EditingRestriction("forms")

object EditingRestriction:

  /** The restriction Word names `name`. */
  def named(name: String): Option[EditingRestriction] = values.find(_.wordName == name)

/** A protection password as Word keeps it (D-WL243): not the password, but the hash of Word's
  * legacy key of it, salted and hashed again `spinCount` times. The hash and the salt are Base64.
  * The protection is a lock on the editor, not encryption: whoever has the file reads it.
  */
final case class ProtectionHash(algorithm: String, hash: String, salt: String, spinCount: Int):

  /** Whether `password` is the one this hash was made of. */
  def matches(password: String): Boolean =
    (for
      bytes   <- ProtectionHash.Base64.decode(salt)
      derived <- ProtectionHash.derive(algorithm, bytes, password, spinCount)
    yield ProtectionHash.Base64.encode(derived) == hash).getOrElse(false)

object ProtectionHash:

  /** What Word 2013 and later write: SHA-512, 100,000 times. */
  val DefaultAlgorithm: String = "SHA-512"
  val DefaultSpinCount: Int    = 100000

  /** The hash of `password` with a new salt of 16 bytes from `random`. The salt only makes two
    * equal passwords hash differently; it is no secret, and any source will do.
    */
  def of(
      password: String,
      random: Random = new Random(),
      algorithm: String = DefaultAlgorithm,
      spinCount: Int = DefaultSpinCount
  ): ProtectionHash =
    val salt = new Array[Byte](16)
    random.nextBytes(salt)
    withSalt(password, salt, algorithm, spinCount)

  /** The hash of `password` with this salt. */
  def withSalt(
      password: String,
      salt: Array[Byte],
      algorithm: String = DefaultAlgorithm,
      spinCount: Int = DefaultSpinCount
  ): ProtectionHash =
    val derived = derive(algorithm, salt, password, spinCount)
      .getOrElse(throw EditorContractViolation(s"Not a hash algorithm Word names: `$algorithm`"))
    ProtectionHash(algorithm, Base64.encode(derived), Base64.encode(salt), spinCount)

  /** The algorithms of the file's `w:cryptAlgorithmSid`. */
  def algorithmOfSid(sid: Int): Option[String] = sid match
    case 4  => Some("SHA-1")
    case 12 => Some("SHA-256")
    case 13 => Some("SHA-384")
    case 14 => Some("SHA-512")
    case _  => None

  /** The `w:cryptAlgorithmSid` of an algorithm. */
  def sidOf(algorithm: String): Option[Int] =
    Vector(4, 12, 13, 14).find(sid => algorithmOfSid(sid).exists(_.equalsIgnoreCase(algorithm)))

  /** Word's legacy key of a password (ECMA-376 Part 4), the 32 bits Word computed before it hashed:
    * from at most 15 characters, each as one byte. `0` for no password.
    */
  def legacyKey(password: String): Int =
    if password.isEmpty then 0
    else
      val bytes = password
        .take(15)
        .map { c =>
          val low = c & 0xff
          if low != 0 then low else (c >> 8) & 0xff
        }
        .toArray
      var high = InitialCode(bytes.length - 1)
      bytes.indices.foreach { i =>
        val row = 15 - bytes.length + i
        (0 until 7).foreach(bit => if (bytes(i) & (1 << bit)) != 0 then high ^= matrix(row, bit))
      }
      var low = 0
      bytes.indices.reverse.foreach(i => low = rotate(low) ^ bytes(i))
      low = rotate(low) ^ bytes.length ^ 0xce4b
      ((high & 0xffff) << 16) | (low & 0xffff)

  /** The legacy key as Word hashes it: its bytes in reverse order, as hexadecimal digits. */
  def legacyText(password: String): String =
    val key = legacyKey(password)
    (0 until 4).map(i => f"${(key >>> (8 * i)) & 0xff}%02X").mkString

  private[review] def derive(
      algorithm: String,
      salt: Array[Byte],
      password: String,
      spinCount: Int
  ): Option[Array[Byte]] =
    val text  = legacyText(password)
    val utf16 = text.flatMap(c => Vector((c & 0xff).toByte, ((c >> 8) & 0xff).toByte)).toArray
    Sha.digest(algorithm, salt ++ utf16).map { first =>
      var hash = first
      var i    = 0
      val more = new Array[Byte](hash.length + 4)
      while i < spinCount do
        System.arraycopy(hash, 0, more, 0, hash.length)
        more(hash.length) = i.toByte
        more(hash.length + 1) = (i >>> 8).toByte
        more(hash.length + 2) = (i >>> 16).toByte
        more(hash.length + 3) = (i >>> 24).toByte
        hash = Sha.digest(algorithm, more).get
        i += 1
      hash
    }

  private val InitialCode: Vector[Int] = Vector(0xe1f0, 0x1d0f, 0xcc9c, 0x84c0, 0x110c, 0x0e10,
    0xf1ce, 0x313e, 0x1872, 0xe139, 0xd40f, 0x84f9, 0x280c, 0xa96a, 0x4ec3)

  /** The first word of each row of Word's encryption matrix; the others follow by doubling. */
  private val MatrixRows: Vector[Int] = Vector(0xaefc, 0x7b61, 0x4563, 0x0375, 0xd849, 0x6f45,
    0xeb23, 0x47d3, 0xb861, 0x45a0, 0xaa51, 0x76b4, 0x3730, 0x3331, 0x1021)

  private def matrix(row: Int, bit: Int): Int =
    var value = MatrixRows(row)
    (0 until bit).foreach { _ =>
      value <<= 1
      if (value & 0x10000) != 0 then value = (value & 0xffff) ^ 0x1021
    }
    value

  private def rotate(value: Int): Int =
    (if (value & 0x4000) == 0 then 0 else 1) | ((value << 1) & 0x7fff)

  /** Base64 as the file writes it, on both platforms. */
  private[review] object Base64:

    private val Alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    def encode(bytes: Array[Byte]): String =
      val out = new StringBuilder
      bytes.grouped(3).foreach { group =>
        val padded = group.map(_ & 0xff) ++ Array.fill(3 - group.length)(0)
        val value  = (padded(0) << 16) | (padded(1) << 8) | padded(2)
        (0 until 4).foreach { i =>
          if i <= group.length then out += Alphabet((value >> (18 - 6 * i)) & 0x3f)
          else out += '='
        }
      }
      out.result()

    def decode(text: String): Option[Array[Byte]] =
      val clean = text.filterNot(_.isWhitespace)
      if clean.length % 4 != 0 then None
      else
        val body = clean.reverse.dropWhile(_ == '=').reverse
        if clean.length - body.length > 2 || body.exists(Alphabet.indexOf(_) < 0) then None
        else
          val bits = body.map(Alphabet.indexOf(_))
          Some(
            bits
              .grouped(4)
              .flatMap { group =>
                val value = group.zipWithIndex.map((v, i) => v << (18 - 6 * i)).sum
                (0 until group.length - 1).map(i => ((value >> (16 - 8 * i)) & 0xff).toByte)
              }
              .toArray
          )

/** Word's Restrict Editing as a part of the head (D-WL242): which restriction, whether it is
  * enforced, and the hash of its password, if it has one. One per document, at a fixed id; Word
  * keeps it as the setting `w:documentProtection`. A restriction that is not enforced does nothing:
  * Word keeps it so that the next protection offers it.
  */
final case class ProtectionNode(
    id: NodeId,
    restriction: EditingRestriction,
    enforced: Boolean,
    password: Option[ProtectionHash] = None
) extends AtomNode
    with HeadPartNode

object ProtectionNode extends NodeType[ProtectionNode]:

  val typeId: NodeTypeId = NodeTypeId("ember.review.protection/1")

  /** The node id of a document's protection. */
  val fixedId: NodeId = NodeId("ember.review.protection")

  def project(node: EditorNode): Option[ProtectionNode] = node match
    case value: ProtectionNode => Some(value)
    case _                     => None

  def rekey(node: ProtectionNode, id: NodeId): ProtectionNode = node.copy(id = id)

  override def validate(node: ProtectionNode, document: DocumentRead): Vector[Violation] =
    if node.id == fixedId then Vector.empty
    else Vector(Violation.reject(node, s"The protection's id is `${fixedId.value}`.", document))

  /** The protection of `document`, enforced or not. */
  def of(document: DocumentRead): Option[ProtectionNode] =
    document.node(fixedId).collect { case found: ProtectionNode => found }

  /** The restriction `document` enforces, if it does. */
  def enforced(document: DocumentRead): Option[EditingRestriction] =
    of(document).filter(_.enforced).map(_.restriction)

/** Start Enforcing Protection: the restriction, and the hash of the password, if one is given. */
final case class ProtectionRequest(
    restriction: EditingRestriction,
    password: Option[ProtectionHash] = None
)

object ProtectionRequest:

  /** A request with the hash of `password`, none where it is empty, as Word protects without one.
    */
  def of(
      restriction: EditingRestriction,
      password: String,
      random: Random = new Random()
  ): ProtectionRequest =
    ProtectionRequest(
      restriction,
      Option.when(password.nonEmpty)(ProtectionHash.of(password, random))
    )

/** The commands of Restrict Editing (D-WL244). An application dispatches them with
  * `HistoryPolicy.Ignore`, as the actions do: undo neither lifts a protection nor puts one back.
  */
object ProtectionCommands:

  /** The restriction enforced; tracked changes switch tracking on. Refused where one is already. */
  val Protect: EditorCommand[ProtectionRequest] =
    EditorCommand.of[ProtectionRequest]("review.protect")

  /** The protection lifted with its password; `""` where it has none. */
  val Unprotect: EditorCommand[String] = EditorCommand.of[String]("review.unprotect")

/** Why a protection refused something. */
enum ProtectionError extends EditorError:

  /** An edit that the enforced restriction does not allow. */
  case Protected(restriction: EditingRestriction)

  /** Stop Protection with a password that is not the protection's. */
  case WrongPassword

  /** Start Enforcing Protection where a protection is enforced. */
  case AlreadyProtected

  def message: String = this match
    case Protected(EditingRestriction.Comments) =>
      "The document is protected: only comments can be added, outside its editable ranges."
    case Protected(EditingRestriction.TrackedChanges) =>
      "The document is protected: every change is tracked, and none is accepted or rejected."
    case Protected(_) =>
      "The document is protected: it can only be read, outside its editable ranges."
    case WrongPassword    => "The password is not the protection's."
    case AlreadyProtected => "The document is protected already."

/** Set while Stop Protection with the right password lifts it: the rule lets it pass. */
private[review] object Unprotecting extends StateField[Boolean]:
  val name: String     = "review.unprotecting"
  val initial: Boolean = false

  override val onHistoryRestore: HistoryRestorePolicy = HistoryRestorePolicy.Recompute

  override def reduce(current: Boolean, candidate: CommitCandidate): Either[EditorError, Boolean] =
    Right(false)

/** A range a protected document lets someone write (D-WL245): Word's `w:permStart` and `w:permEnd`,
  * which the import keeps as hidden foreign markers.
  */
private[review] enum Permission:
  case Start(range: String, group: Option[String], editor: Option[String])
  case End(range: String)

  /** Whether `author` may write in the range: everyone may, or it names them. */
  def allows(author: Author): Boolean = this match
    case Start(_, group, editor) =>
      group.exists(_.equalsIgnoreCase("everyone")) ||
      editor.exists(name => name.equalsIgnoreCase(author.name) || name.equalsIgnoreCase(author.id))
    case End(_) => false

private[review] object Permission:

  private val Tag = """^\s*<(?:[A-Za-z_][\w.-]*:)?perm(Start|End)\b([^>]*)>""".r

  private def attribute(attributes: String, name: String): Option[String] =
    s"""(?:^|\\s)(?:[A-Za-z_][\\w.-]*:)?$name\\s*=\\s*"([^"]*)"""".r
      .findFirstMatchIn(attributes)
      .map(_.group(1))

  /** The permission marker `node` is, if it is one. */
  def of(node: EditorNode): Option[Permission] = node match
    case marker: ForeignInlineNode if marker.payload.format == "docx" =>
      Tag.findFirstMatchIn(marker.payload.content).flatMap { found =>
        val attributes = found.group(2)
        attribute(attributes, "id").map { range =>
          if found.group(1) == "Start" then
            Start(range, attribute(attributes, "edGrp"), attribute(attributes, "ed"))
          else End(range)
        }
      }
    case _ => None

/** The document as a protection locks it (D-WL245): tokens without node ids of everything outside
  * the ranges `editor` may write, and of the head but the protection itself; with comments allowed,
  * without the comments and their ranges. An edit the restriction allows leaves it as it was.
  */
private[review] object LockedView:

  private val Blank = NodeId("ember.review.locked")

  def of(document: DocumentRead, comments: Boolean, editor: Author): Vector[Any] =
    val out     = Vector.newBuilder[Any]
    var text    = Option.empty[(StringBuilder, MarkSet)]
    var open    = Option.empty[String]
    def flush() =
      text.foreach((builder, marks) => out += (builder.result() -> marks))
      text = None
    def add(token: Any): Unit =
      flush()
      out += token
    def visit(id: NodeId): Unit = document.node(id).foreach { node =>
      Permission.of(node) match
        case Some(start: Permission.Start) if open.isEmpty && start.allows(editor) =>
          add("editable" -> start.range)
          open = Some(start.range)
        case Some(Permission.End(range)) if open.contains(range) =>
          open = None
          add("written" -> range)
        case _ =>
          node match
            case _: ProtectionNode             => ()
            case _: CommentsNode if comments   => ()
            case run: TextNode if open.isEmpty =>
              val marks = if comments then withoutComments(run.marks) else run.marks
              text match
                case Some((builder, same)) if same == marks => builder.append(run.text): Unit
                case _                                      =>
                  flush()
                  text = Some(new StringBuilder(run.text) -> marks)
            case _: TextNode => ()
            case other       =>
              if open.isEmpty then add("open" -> blank(document, other, comments))
              document.childrenOf(id).foreach(visit)
              if open.isEmpty then add("close")
    }
    visit(document.rootId)
    document.headId.foreach(visit)
    flush()
    out.result()

  private def withoutComments(marks: MarkSet): MarkSet =
    marks - CommentRefs.markId

  private def blank(document: DocumentRead, node: EditorNode, comments: Boolean): EditorNode =
    val schema  = document.schema
    val rekeyed = schema.descriptorFor(node).fold(node)(rekey(_, node))
    val empty   = schema.descriptorFor(rekeyed) match
      case Some(element: ElementNodeType[?]) => emptied(element, rekeyed)
      case _                                 => rekeyed
    empty match
      case marked: MarkedNode if comments => marked.withMarks(withoutComments(marked.marks))
      case other                          => other

  private def rekey[N <: EditorNode](descriptor: NodeType[N], node: EditorNode): EditorNode =
    descriptor.project(node).fold(node)(descriptor.rekey(_, Blank))

  private def emptied[N <: ElementNode](
      descriptor: ElementNodeType[N],
      node: EditorNode
  ): EditorNode =
    descriptor.project(node).fold(node)(descriptor.withChildren(_, Vector.empty))

/** Restrict Editing: its commands and the rule that enforces it (D-WL242 to D-WL245). */
private[review] object Protection:

  import ReviewEdits.{Result, done}

  /** Start Enforcing Protection. */
  def protect(scope: TransformScope, request: ProtectionRequest): Result =
    val document = scope.document
    if ProtectionNode.enforced(document).isDefined then
      scope.reject(ProtectionError.AlreadyProtected)
    else
      document.headId match
        case None       => scope.reject(ReviewError.NoHead)
        case Some(head) =>
          val node =
            ProtectionNode(ProtectionNode.fixedId, request.restriction, true, request.password)
          val placed =
            if ProtectionNode.of(document).isDefined then
              scope.replace(ProtectionNode.fixedId, node)
            else scope.insert(head, document.childrenOf(head).length, node)
          placed.flatMap(_ =>
            if request.restriction == EditingRestriction.TrackedChanges then
              ReviewExtension.track(scope, on = true)
            else done
          )

  /** Stop Protection: lifted with the right password, the restriction kept without it. */
  def unprotect(scope: TransformScope, password: String): Result =
    ProtectionNode.of(scope.document).filter(_.enforced) match
      case None             => done
      case Some(protection) =>
        if !protection.password.forall(_.matches(password)) then
          scope.reject(ProtectionError.WrongPassword)
        else
          scope.setField(Unprotecting, true)
          scope.replace(protection.id, protection.copy(enforced = false, password = None))

  /** The rule: with a protection enforced, an edit by the user, or undo and redo, changes no more
    * than the restriction allows. Imports, other participants and the program pass.
    */
  def rule(authors: AuthorProvider): PreCommitRule = PreCommitRule("review.protected") {
    candidate =>
      val before = candidate.previous.document
      ProtectionNode.of(before).filter(_.enforced) match
        case None             => None
        case Some(protection) =>
          val origin  = candidate.meta.origin
          val refused = Some(ProtectionError.Protected(protection.restriction))
          if (origin != Origin.User && origin != Origin.History) || !candidate.documentChanged ||
            candidate.fields(Unprotecting)
          then None
          else if candidate.changes.documentReplaced ||
            !ProtectionNode.of(candidate.document).contains(protection)
          then refused
          else
            val after = candidate.document
            protection.restriction match
              case EditingRestriction.TrackedChanges =>
                if !TrackChangesNode.isOn(after) || candidate.fields(Resolving) ||
                  OriginalView.differs(before, after, candidate.changes)
                then refused
                else None
              case restriction =>
                val comments = restriction == EditingRestriction.Comments
                val editor   = authors.current
                if LockedView.of(before, comments, editor) != LockedView.of(after, comments, editor)
                then refused
                else None
  }
