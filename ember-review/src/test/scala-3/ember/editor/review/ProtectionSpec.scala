package ember.editor.review

import ember.editor.core.*
import ember.editor.document.{ForeignDisplay, ForeignInlineNode, ForeignPayload}
import ember.editor.history.HistoryCommands
import ember.editor.json.DocumentJson
import ember.editor.richtext.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.util.Random

import ReviewTesting.*

/** Restrict Editing (docs/WORD-LEVEL-PLAN.md, 5.13; WL10, D-WL242 to D-WL245): Word's password
  * hash, the four restrictions, editable ranges, and the protection with undo.
  */
final class ProtectionSpec extends AnyFlatSpec with Matchers:

  private def hex(bytes: Array[Byte]): String = bytes.map(b => f"${b & 0xff}%02x").mkString

  private val unrecorded =
    TransactionMeta.labelled("protect").withHistory(HistoryPolicy.Ignore)

  private def protect(
      session: EditorSession,
      restriction: EditingRestriction,
      password: Option[ProtectionHash] = None
  ): Either[UpdateError, DispatchOutcome] =
    session.dispatch(unrecorded)(
      ProtectionCommands.Protect,
      ProtectionRequest(restriction, password)
    )

  private def unprotect(session: EditorSession, password: String): Boolean =
    session.dispatch(unrecorded)(ProtectionCommands.Unprotect, password).isRight

  private def text(session: EditorSession, run: String): String =
    session.document.node(NodeId(run)).collect { case found: TextNode => found.text }.getOrElse("")

  "The digests" should "give the standard's values" in {
    val inputs = Vector(
      "abc",
      "",
      "abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq",
      "abcdefghbcdefghicdefghijdefghijkefghijklfghijklmghijklmnhijklmnoijklmnopjklmnopqklmnopqrlmnopqrsmnopqrstnopqrstu"
    )
    def of(algorithm: String) =
      inputs.map(input => Sha.digest(algorithm, input.getBytes("UTF-8")).map(hex).getOrElse(""))
    of("SHA-1") shouldBe Vector(
      "a9993e364706816aba3e25717850c26c9cd0d89d",
      "da39a3ee5e6b4b0d3255bfef95601890afd80709",
      "84983e441c3bd26ebaae4aa1f95129e5e54670f1",
      "a49b2446a02c645bf419f995b67091253a04a259"
    )
    of("SHA-256") shouldBe Vector(
      "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
      "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
      "248d6a61d20638b8e5c026930c3e6039a33ce45964ff2167f6ecedd419db06c1",
      "cf5b16a778af8380036ce59e7b0492370b249b11e8f07a51afac45037afee9d1"
    )
    of("SHA-384") shouldBe Vector(
      "cb00753f45a35e8bb5a03d699ac65007272c32ab0eded1631a8b605a43ff5bed8086072ba1e7cc2358baeca134c825a7",
      "38b060a751ac96384cd9327eb1b1e36a21fdb71114be07434c0cc7bf63f6e1da274edebfe76f65fbd51ad2f14898b95b",
      "3391fdddfc8dc7393707a65b1b4709397cf8b1d162af05abfe8f450de5f36bc6b0455a8520bc4e6f5fe95b1fe3c8452b",
      "09330c33f71147e83d192fc782cd1b4753111b173b3b05d22fa08086e3b0f712fcc7c71a557e2db966c3e9fa91746039"
    )
    of("SHA-512") shouldBe Vector(
      "ddaf35a193617abacc417349ae20413112e6fa4e89a97ea20a9eeee64b55d39a2192992a274fc1a836ba3c23a3feebbd454d4423643ce80e2a9ac94fa54ca49f",
      "cf83e1357eefb8bdf1542850d66d8007d620e4050b5715dc83f4a921d36ce9ce47d0d13c5d85f2b0ff8318d2877eec2f63b931bd47417a81a538327af927da3e",
      "204a8fc6dda82f0a0ced7beb8e08a41657c16ef468b228a8279be331a703c33596fd15c13b1b07f9aa1d3bea57789ca031ad85c7a71dd70354ec631238ca3445",
      "8e959b75dae313da8cf4f72814fc143f8f7779c6eb9f7fa17299aeadb6889018501d289e4900f7e4331b99dec4b5433ac7d329eeb6dd26545e96e55b874be909"
    )
    Sha.digest("MD5", Array.emptyByteArray) shouldBe None
  }

  "Word's legacy key" should "be the one ECMA-376 gives for its example" in {
    ProtectionHash.legacyKey("Example") shouldBe 0x64ceed7e
    ProtectionHash.legacyText("Example") shouldBe "7EEDCE64"
    ProtectionHash.legacyKey("34579") shouldBe 0x0005cb00
    ProtectionHash.legacyKey("") shouldBe 0
  }

  "A protection's hash" should "match the passwords of documents Word protected" in {
    // Apache POI's test-data/document/bug56076.docx (Apache-2.0): SHA-1, 100,000 rounds.
    val poi =
      ProtectionHash("SHA-1", "MUHbcmpC9AnlLsd9v3lW0j30y6E=", "2Z+i7o/0EZyUNakVeWzU/w==", 100000)
    poi.matches("Example") shouldBe true
    poi.matches("example") shouldBe false
    // LibreOffice's sw/qa/extras/ooxmlexport/data/tdf66398_permissions.docx (MPL-2.0): SHA-512.
    val libreOffice = ProtectionHash(
      "SHA-512",
      "A0/Xy6KcXljJlZjP0TwJMPJuW2rc46UwXqn2ctxckc2nCECE5i89M85z2Noh3ZEA5NBQ9RJ5ycxiUH6nzmJaKw==",
      "B8k6wb1pkjUs4Nv/8QBk/w==",
      100000
    )
    libreOffice.matches("12345") shouldBe true
    libreOffice.matches("1234") shouldBe false
  }

  it should "be made anew with a salt of its own, and read back" in {
    val made = ProtectionHash.of("geheim", new Random(7), spinCount = 1000)
    made.algorithm shouldBe "SHA-512"
    ProtectionHash.Base64.decode(made.salt).map(_.length) shouldBe Some(16)
    made.matches("geheim") shouldBe true
    made.matches("Geheim") shouldBe false
    ProtectionHash.of("geheim", new Random(8), spinCount = 1000).salt should not be made.salt
    val bytes = Array.tabulate[Byte](40)(i => (i * 37).toByte)
    (0 to 40).foreach { length =>
      val part = bytes.take(length)
      ProtectionHash.Base64.decode(ProtectionHash.Base64.encode(part)).map(_.toVector) shouldBe
        Some(part.toVector)
    }
    ProtectionHash.Base64.decode("not base64!") shouldBe None
    ProtectionHash("MD5", made.hash, made.salt, 1).matches("geheim") shouldBe false
  }

  "Read only" should "refuse every edit until the protection is lifted with its password" in {
    val opened  = open(Vector("Erster Satz.", "Zweiter Satz."), tracking = false)
    val session = opened.session
    caret(session, "p0-t", 6)
    exec(session, RichText.InsertText, "x")
    val password = Some(ProtectionHash.of("geheim", new Random(1), spinCount = 1000))
    protect(session, EditingRestriction.ReadOnly, password).isRight shouldBe true
    ProtectionNode.enforced(session.document) shouldBe Some(EditingRestriction.ReadOnly)
    attempt(session, RichText.InsertText, "y") shouldBe true
    attempt(session, RichText.DeleteBackward, ()) shouldBe true
    attempt(session, ReviewCommands.SetTracking, true) shouldBe true
    attempt(session, ReviewCommands.AddComment, "Nein") shouldBe true
    // Reading goes on: the selection moves.
    caret(session, "p1-t", 2)
    // Undo neither takes back an edit made before nor lifts the protection.
    attempt(session, HistoryCommands.Undo, ()) shouldBe true
    text(session, "p0-t") shouldBe "Ersterx Satz."
    protect(session, EditingRestriction.Comments).isLeft shouldBe true
    unprotect(session, "falsch") shouldBe false
    ProtectionNode.enforced(session.document) shouldBe Some(EditingRestriction.ReadOnly)
    unprotect(session, "geheim") shouldBe true
    ProtectionNode.of(session.document) shouldBe
      Some(ProtectionNode(ProtectionNode.fixedId, EditingRestriction.ReadOnly, false))
    exec(session, HistoryCommands.Undo)
    text(session, "p0-t") shouldBe "Erster Satz."
  }

  it should "not be lifted by undo where its step was recorded" in {
    val opened  = open(Vector("Erster Satz."), tracking = false)
    val session = opened.session
    exec(session, ProtectionCommands.Protect, ProtectionRequest(EditingRestriction.ReadOnly))
    opened.history.canUndo shouldBe true
    attempt(session, HistoryCommands.Undo, ()) shouldBe true
    ProtectionNode.enforced(session.document) shouldBe Some(EditingRestriction.ReadOnly)
    // Without a password, Stop Protection needs none.
    unprotect(session, "") shouldBe true
    ProtectionNode.enforced(session.document) shouldBe None
  }

  /** A paragraph `p` with "Vor ", a range `0` Word's `w:edGrp` or `w:ed` opens, "frei", and "
    * nach".
    */
  private def withRange(who: String): ReviewTesting.Opened =
    val opened                          = open(Vector("Vor "), tracking = false)
    val session                         = opened.session
    def marker(id: String, xml: String) =
      ForeignInlineNode(
        NodeId(id),
        ForeignPayload(
          "docx",
          xml.replace(
            "<w:",
            "<w:" // the prefix the import writes
          )
        ),
        ForeignDisplay.Hidden
      )
    val start = marker(
      "s",
      s"""<w:permStart xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" w:id="0" $who/>"""
    )
    val end = marker(
      "e",
      """<w:permEnd xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" w:id="0"/>"""
    )
    session.update { tx =>
      tx.insert(NodeId("p0"), 1, start): Unit
      tx.insert(NodeId("p0"), 2, TextNode(NodeId("free"), "frei")): Unit
      tx.insert(NodeId("p0"), 3, end): Unit
      tx.insert(NodeId("p0"), 4, TextNode(NodeId("after"), " nach")): Unit
    } shouldBe a[Right[?, ?]]
    opened

  "An editable range" should "be written while the rest stays locked" in {
    val opened  = withRange("""w:edGrp="everyone"""")
    val session = opened.session
    protect(session, EditingRestriction.ReadOnly).isRight shouldBe true
    caret(session, "free", 2)
    exec(session, RichText.InsertText, "XY")
    exec(session, RichText.InsertParagraph)
    exec(session, RichText.InsertText, "neu")
    paragraphTexts(session) shouldBe Vector("Vor frXY", "neuei nach")
    caret(session, "p0-t", 2)
    attempt(session, RichText.InsertText, "z") shouldBe true
    caret(session, "after", 2)
    attempt(session, RichText.InsertText, "z") shouldBe true
    // The range's end is locked: deleting it is refused.
    caret(session, "after", 0)
    attempt(session, RichText.DeleteBackward, ()) shouldBe true
  }

  it should "be written by the editor it names, and by no one else" in {
    val opened  = withRange("""w:ed="Bob Example"""")
    val session = opened.session
    protect(session, EditingRestriction.Comments).isRight shouldBe true
    caret(session, "free", 2)
    attempt(session, RichText.InsertText, "a") shouldBe true
    opened.who.current = bob
    exec(session, RichText.InsertText, "b")
    paragraphTexts(session) shouldBe Vector("Vor frbei nach")
  }

  "Comments" should "be the only edit outside the editable ranges" in {
    val opened  = open(Vector("Erster Satz.", "Zweiter Satz."), tracking = false)
    val session = opened.session
    protect(session, EditingRestriction.Comments).isRight shouldBe true
    range(session, "p0-t" -> 0, "p0-t" -> 6)
    exec(session, ReviewCommands.AddComment, "Warum?")
    val thread = CommentsNode.threads(session.document).head.id
    exec(session, ReviewCommands.Reply, (thread, "Darum."))
    exec(session, ReviewCommands.ResolveThread, thread)
    caret(session, "p1-t", 3)
    attempt(session, RichText.InsertText, "x") shouldBe true
    attempt(session, ReviewCommands.ToggleTracking, ()) shouldBe true
  }

  "Tracked changes" should "track every edit and keep tracking on" in {
    val opened  = open(Vector("Erster Satz."), tracking = false)
    val session = opened.session
    protect(session, EditingRestriction.TrackedChanges).isRight shouldBe true
    TrackChangesNode.isOn(session.document) shouldBe true
    caret(session, "p0-t", 6)
    exec(session, RichText.InsertText, " neuer")
    ReviewOverview.of(session.document).changes should not be empty
    attempt(session, ReviewCommands.SetTracking, false) shouldBe true
    attempt(session, ReviewCommands.AcceptAll, ()) shouldBe true
    attempt(session, ReviewCommands.RejectAll, ()) shouldBe true
    range(session, "p0-t" -> 0, "p0-t" -> 6)
    exec(session, ReviewCommands.AddComment, "Gut so?")
    unprotect(session, "") shouldBe true
    exec(session, ReviewCommands.AcceptAll)
    ReviewOverview.of(session.document).changes shouldBe empty
  }

  "Forms" should "lock the document as read only does: Ember has no form fields" in {
    val opened  = open(Vector("Erster Satz."), tracking = false)
    val session = opened.session
    protect(session, EditingRestriction.Forms).isRight shouldBe true
    caret(session, "p0-t", 3)
    attempt(session, RichText.InsertText, "x") shouldBe true
  }

  "Ember JSON" should "carry the protection and its password's hash" in {
    val opened   = open(Vector("Erster Satz."), tracking = false)
    val password = Some(ProtectionHash.of("geheim", new Random(3), spinCount = 10))
    protect(opened.session, EditingRestriction.Comments, password).isRight shouldBe true
    val document = opened.session.document
    val json     = ReviewTesting.profile(ReviewSettings()).json
    val text     = DocumentJson
      .encodeToString(document, json)
      .fold(errors => fail(errors.map(_.message).mkString("; ")), identity)
    text should include("ember.review.protection/1")
    val back = DocumentJson
      .decodeString(text, document.schema, json)
      .fold(errors => fail(errors.map(_.message).mkString("; ")), _.document)
    back shouldBe document
    ProtectionNode.of(back).flatMap(_.password).exists(_.matches("geheim")) shouldBe true
  }

  private def paragraphTexts(session: EditorSession): Vector[String] =
    val document = session.document
    document.childrenOf(document.rootId).map { block =>
      document
        .childrenOf(block)
        .flatMap(document.node)
        .collect { case run: TextNode =>
          run.text
        }
        .mkString
    }
