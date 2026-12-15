package ember.editor.browser

import ember.editor.core.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** The rules of §11 and §22 for restoring a selection: may the focus be taken, does a bookmark
  * still mean anything.
  *
  * Until 2.1 these tests were part of `SelectionPolicySpec` in `ember-browser`, which keeps the
  * rule for writing a selection into the DOM. Here they run on Scala.js and the JVM.
  */
final class RestorePolicySpec extends AnyFlatSpec with Matchers {

  // ---------------------------------------------------------------------------------------
  // Fokus
  // ---------------------------------------------------------------------------------------

  "The focus" should "never move on a background restore" in {
    // §22, and the sentence this whole type exists for.
    FocusPolicy.mayTakeFocus(
      FocusIntent.SelectionOnly,
      bookmarkHadFocus = true,
      focusWithin = false,
      focusable = true
    ) shouldBe false
  }

  it should "come back to a dialog that took it, and not to one that did not" in {
    // §22: "Schliessen stellt Fokus nur im passenden Interaktionskontext wieder her." A dialog
    // opened from a toolbar while the caret sat in the text should give it back; one opened from
    // a sidebar the user was working in should not.
    FocusPolicy.mayTakeFocus(
      FocusIntent.IfItWasOurs,
      bookmarkHadFocus = true,
      focusWithin = false,
      focusable = true
    ) shouldBe true

    FocusPolicy.mayTakeFocus(
      FocusIntent.IfItWasOurs,
      bookmarkHadFocus = false,
      focusWithin = false,
      focusable = true
    ) shouldBe false
  }

  it should "follow an explicit request regardless of what came before" in {
    FocusPolicy.mayTakeFocus(
      FocusIntent.Always,
      bookmarkHadFocus = false,
      focusWithin = false,
      focusable = true
    ) shouldBe true
  }

  it should "stay put when it is already inside" in {
    // Re-focusing an element that has focus is not free: browsers scroll it into view.
    FocusPolicy.mayTakeFocus(
      FocusIntent.Always,
      bookmarkHadFocus = true,
      focusWithin = true,
      focusable = true
    ) shouldBe false
  }

  it should "not be forced onto a host that cannot take it" in {
    // §22: "Fokusfaehigkeit und Editierbarkeit sind getrennte Entscheidungen." A readonly view
    // without a tabindex is not a place to put the keyboard.
    FocusPolicy.mayTakeFocus(
      FocusIntent.Always,
      bookmarkHadFocus = true,
      focusWithin = false,
      focusable = false
    ) shouldBe false
  }

  "A restore that takes the focus" should "write the selection without waiting for it" in {
    // The focus call and the selection write happen in the same turn; `focusWithin` is still
    // false when the gate runs. Asking it to follow focus here would skip every restore.
    FocusPolicy.writeIntent(takesFocus = true) shouldBe WriteIntent.Explicit
    FocusPolicy.writeIntent(takesFocus = false) shouldBe WriteIntent.FollowFocus
  }

  // ---------------------------------------------------------------------------------------
  // Bookmarks
  // ---------------------------------------------------------------------------------------

  private val run   = NodeId("t1")
  private val other = NodeId("t2")

  private def bookmark(
      anchorOffset: Int = 2,
      focusOffset: Int = 5,
      revision: Long = 3,
      hadFocus: Boolean = true
  ): SelectionBookmark =
    SelectionBookmark.of(
      RangeSelection(Point.textBefore(run, anchorOffset), Point.textBefore(run, focusOffset)),
      Revision(revision),
      hadFocus
    )

  "A selection bookmark" should "come back unchanged through an unchanged document" in {
    val mapping = RevisionMapping.identity(Revision(3))

    bookmark().resolve(mapping) shouldBe
      Right(RangeSelection(Point.textBefore(run, 2), Point.textBefore(run, 5)))
  }

  it should "map anchor and focus independently" in {
    // §11 says exactly that, and it is why this holds two bookmarks. A pair collapsed into one
    // position would come back as a caret where the user had a range.
    val mapping = RevisionMapping(
      Revision(3),
      Revision(4),
      PositionMapping.of() {
        case Point.Text(node, offset, affinity) if offset == 5 =>
          MappedPoint.Preserved(Point.Text(node, 9, affinity))
        case point => MappedPoint.Preserved(point)
      }
    )

    bookmark().resolve(mapping) shouldBe
      Right(RangeSelection(Point.textBefore(run, 2), Point.textBefore(run, 9)))
  }

  it should "accept the replacement boundary, unlike an upload bookmark" in {
    // The difference `MappedPoint.Displaced` exists for: "Ein Caret darf auf die Grenze
    // zurueckfallen -- der Cursor muss irgendwo stehen. Ein Upload-Bookmark darf das nicht."
    val boundary = Point.childrenBefore(other, 0)
    val mapping  = RevisionMapping(
      Revision(3),
      Revision(4),
      PositionMapping.of(Set(run))(_ => MappedPoint.Displaced(boundary))
    )

    bookmark().resolve(mapping) shouldBe Right(RangeSelection(boundary, boundary))
    Bookmark(Point.textBefore(run, 2), Revision(3)).resolve(mapping).isLeft shouldBe true
  }

  it should "expire against a mapping that starts somewhere else" in {
    // §11: "wenn benoetigte Maps nicht mehr verfuegbar sind, entsteht ein expliziter
    // ExpiredBookmark statt einer falschen Einfuegung."
    bookmark(revision = 3).resolve(RevisionMapping.identity(Revision(4))).isLeft shouldBe true
  }

  it should "remember whether the editor had the focus" in {
    bookmark(hadFocus = true).hadFocus shouldBe true
    bookmark(hadFocus = false).hadFocus shouldBe false
  }

  it should "carry the revision it was taken at" in {
    bookmark(revision = 11).revision shouldBe Revision(11)
  }
}
