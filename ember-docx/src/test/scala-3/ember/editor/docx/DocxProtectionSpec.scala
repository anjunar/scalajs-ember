package ember.editor.docx

import ember.editor.core.*
import ember.editor.document.ForeignInlineNode
import ember.editor.review.*
import org.scalatest.flatspec.AsyncFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.util.Random

/** Restrict Editing in DOCX (docs/WORD-LEVEL-PLAN.md, 5.13; WL10, D-WL246): `w:documentProtection`
  * in either form Word writes as the review's protection, written back as the file had it while it
  * says the same, and Word's editable ranges kept where they stand.
  */
final class DocxProtectionSpec extends AsyncFlatSpec with Matchers:

  implicit override def executionContext: scala.concurrent.ExecutionContext =
    TestPlatform.executionContext

  import DocxReviewSpec.{read, write}

  /** Word's protection of Apache POI's test-data/document/bug56076.docx (Apache-2.0). */
  private val poi =
    """<w:documentProtection w:edit="trackedChanges" w:enforcement="1" w:cryptProviderType="rsaFull" """ +
      """w:cryptAlgorithmClass="hash" w:cryptAlgorithmType="typeAny" w:cryptAlgorithmSid="4" """ +
      """w:cryptSpinCount="100000" w:hash="MUHbcmpC9AnlLsd9v3lW0j30y6E=" w:salt="2Z+i7o/0EZyUNakVeWzU/w=="/>"""

  /** LibreOffice's sw/qa/extras/ooxmlexport/data/tdf66398_permissions.docx (MPL-2.0), its hash
    * written in the newer form.
    */
  private val newer =
    """<w:documentProtection w:edit="readOnly" w:formatting="1" w:enforcement="1" w:algorithmName="SHA-512" """ +
      """w:hashValue="A0/Xy6KcXljJlZjP0TwJMPJuW2rc46UwXqn2ctxckc2nCECE5i89M85z2Noh3ZEA5NBQ9RJ5ycxiUH6nzmJaKw==" """ +
      """w:saltValue="B8k6wb1pkjUs4Nv/8QBk/w==" w:spinCount="100000"/>"""

  /** The review's test document with `protection` in its settings and an editable range for
    * everyone around its first word.
    */
  private def protectedWith(protection: String): Array[Byte] =
    DocxReviewSpec.reviewed((part, text) =>
      if part == "word/settings.xml" then text.replace("<w:trackRevisions/>", protection)
      else if part == "word/document.xml" then
        text.replaceFirst(
          """<w:r><w:t xml:space="preserve">Alt </w:t></w:r>""",
          """<w:permStart w:id="5" w:edGrp="everyone"/><w:r><w:t xml:space="preserve">Alt </w:t></w:r><w:permEnd w:id="5"/>"""
        )
      else text
    )

  behavior of "a DOCX protection"

  it should "read Word's protection, its password and its editable ranges" in {
    for imported <- read(protectedWith(poi))
    yield
      val protection = ProtectionNode.of(imported.document).get
      protection.restriction shouldBe EditingRestriction.TrackedChanges
      protection.enforced shouldBe true
      protection.password.map(_.algorithm) shouldBe Some("SHA-1")
      protection.password.exists(_.matches("Example")) shouldBe true
      val markers = imported.document.nodes.collect { case marker: ForeignInlineNode =>
        marker.payload.content
      }.toVector
      markers.exists(content =>
        content.contains("permStart") && content.contains("""w:edGrp="everyone"""")
      ) shouldBe true
      markers.exists(_.contains("permEnd")) shouldBe true
  }

  it should "write the file's element back while the protection stays as it was" in {
    for
      imported <- read(protectedWith(poi))
      bytes    <- write(imported.document)
      settings <- DocxRoundTripSpec.part(bytes, "/word/settings.xml")
      main     <- DocxRoundTripSpec.part(bytes, "/word/document.xml")
      again    <- read(bytes)
    yield
      settings should include("""w:cryptProviderType="rsaFull"""")
      settings should include("""w:hash="MUHbcmpC9AnlLsd9v3lW0j30y6E="""")
      main should include("""<w:permStart w:id="5" w:edGrp="everyone"/>""")
      main should include("""<w:permEnd w:id="5"/>""")
      ProtectionNode.of(again.document) shouldBe ProtectionNode.of(imported.document)
  }

  it should "read the newer form of the hash, and keep the formatting restriction" in {
    for
      imported <- read(protectedWith(newer))
      protection = ProtectionNode.of(imported.document).get
      changed    = protection.copy(restriction = EditingRestriction.Comments)
      bytes    <- write(replaced(imported.document, changed))
      settings <- DocxRoundTripSpec.part(bytes, "/word/settings.xml")
      again    <- read(bytes)
    yield
      protection.restriction shouldBe EditingRestriction.ReadOnly
      protection.password.exists(_.matches("12345")) shouldBe true
      // Written anew as Word 2013 writes it, with the file's formatting restriction.
      settings should include("""w:edit="comments"""")
      settings should include("""w:cryptAlgorithmSid="14"""")
      settings should include("""w:formatting="1"""")
      settings should not include "hashValue"
      ProtectionNode.of(again.document) shouldBe Some(changed)
      ProtectionNode.of(again.document).flatMap(_.password).exists(_.matches("12345")) shouldBe true
  }

  it should "write a protection made in Ember, and none where the document has none" in {
    val password = ProtectionHash.of("geheim", new Random(5), spinCount = 1000)
    val made     = ProtectionNode(
      ProtectionNode.fixedId,
      EditingRestriction.ReadOnly,
      enforced = true,
      Some(password)
    )
    for
      imported <- read(protectedWith(poi))
      bytes    <- write(replaced(imported.document, made))
      settings <- DocxRoundTripSpec.part(bytes, "/word/settings.xml")
      again    <- read(bytes)
      lifted   <- write(DocxReviewSpec.without(again.document, ProtectionNode.fixedId))
      without  <- DocxRoundTripSpec.part(lifted, "/word/settings.xml")
    yield
      settings should include("""<w:documentProtection w:edit="readOnly" w:enforcement="1" """)
      settings should include("""w:cryptProviderType="rsaAES"""")
      settings should include("""w:cryptSpinCount="1000"""")
      ProtectionNode.of(again.document).flatMap(_.password).exists(_.matches("geheim")) shouldBe
        true
      without should not include "documentProtection"
  }

  private def replaced(document: Document, protection: ProtectionNode): Document =
    Document
      .build(
        document.schema,
        document.rootId,
        document.nodes.toVector.map {
          case _: ProtectionNode => protection
          case other             => other
        },
        document.headId
      )
      .fold(e => throw new AssertionError(e.toString), identity)
