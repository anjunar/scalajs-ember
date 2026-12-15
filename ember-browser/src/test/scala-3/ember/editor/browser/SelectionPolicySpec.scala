package ember.editor.browser

import ember.editor.core.*
import ember.editor.input.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** The rules of §11 and §22 that do not need an engine (P21).
  *
  * ==What is here and what is in the browser gate==
  *
  * The mapping table itself is about a real DOM -- where a comment anchor sits, what a mark chain
  * looks like, whether a caret survives a formatting change. Those need an engine and live in
  * `selection.spec.mjs` and `focus.spec.mjs`.
  *
  * What is here is the part that is a decision: may this selection be written, and what a reader is
  * told when it may not. Every one of those is a function of values the caller already has, and a
  * function is better tested as one. Whether the focus may be taken and whether a bookmark still
  * means anything hold on every surface; since 2.1 they are in `ember-input` (`RestorePolicySpec`).
  *
  * The same split as `HydrationBoundarySpec` makes for §17, for the same reason.
  */
final class SelectionPolicySpec extends AnyFlatSpec with Matchers {

  private def decide(
      projected: Long = 7,
      state: Long = 7,
      focusWithin: Boolean = true,
      intent: WriteIntent = WriteIntent.FollowFocus,
      capability: SelectionCapability = SelectionCapability.Document
  ): Option[SkipReason] =
    SelectionWriteGate.decide(
      Revision(projected),
      Revision(state),
      focusWithin,
      intent,
      capability
    )

  // ---------------------------------------------------------------------------------------
  // Schreiben
  // ---------------------------------------------------------------------------------------

  "A write" should "happen when projection, focus and capability all agree" in {
    decide() shouldBe None
  }

  it should "wait while the projection lags behind the state" in {
    // §11: "nur nach passender Projection-Revision schreiben". A point names nodes of a document
    // the DOM does not show yet -- the write would land on the previous arrangement.
    decide(projected = 6, state = 7) shouldBe Some(SkipReason.StaleProjection)
  }

  it should "refuse a projection that is somehow ahead, too" in {
    // Not "at least as new": a projection ahead of the state cannot happen, and treating it as
    // acceptable would hide the day it does.
    decide(projected = 8, state = 7) shouldBe Some(SkipReason.StaleProjection)
  }

  it should "leave an unfocused host alone" in {
    // §22: "Hintergrundupdates stehlen weder Page- noch Textarea-Fokus." A selection written into
    // a host nobody is in is visible, unasked for, and scrolls the page to it.
    decide(focusWithin = false) shouldBe Some(SkipReason.NotFocused)
  }

  it should "write into an unfocused host when asked explicitly" in {
    // "Select all" from a menu is a real request. It still does not move the focus -- that is a
    // separate decision, and `FocusPolicy` makes it.
    decide(focusWithin = false, intent = WriteIntent.Explicit) shouldBe None
  }

  it should "refuse where there is no selection API at all" in {
    // §15.4: a shadow root without `getSelection`. The document's selection would report the
    // shadow host and hide everything inside -- a value that looks plausible and means nothing.
    decide(capability = SelectionCapability.ShadowUnsupported) shouldBe
      Some(SkipReason.Unsupported)
    decide(capability = SelectionCapability.Detached) shouldBe Some(SkipReason.Unsupported)
  }

  it should "work in a shadow root that has one" in {
    decide(capability = SelectionCapability.ShadowNative) shouldBe None
  }

  it should "report the missing capability before anything else" in {
    // Order is a message. "Not focused" invites the caller to focus and try again; with no
    // selection API that would be an endless invitation.
    decide(
      projected = 1,
      state = 7,
      focusWithin = false,
      capability = SelectionCapability.ShadowUnsupported
    ) shouldBe Some(SkipReason.Unsupported)
  }

  // ---------------------------------------------------------------------------------------
  // Diagnosen
  // ---------------------------------------------------------------------------------------

  private val run = NodeId("t1")

  "A position problem" should "name the node it is about" in {
    PositionProblem.NotProjected(run).render should include("t1")
    PositionProblem.InsideAtom(run).render should include("t1")
    PositionProblem.NoSuchNode(run).render should include("t1")
  }

  it should "say plainly when a position is not the editor's" in {
    PositionProblem.OutsideHost.render should include("ausserhalb")
    PositionProblem.Unowned.render should include("kein Dokumentknoten")
  }

  "A skipped write" should "give a reason a reader can act on" in {
    SkipReason.StaleProjection.render should include("Projektion")
    SkipReason.NotFocused.render should include("Fokus")
    SkipReason.AlreadyThere.render should include("bereits")
  }
}
