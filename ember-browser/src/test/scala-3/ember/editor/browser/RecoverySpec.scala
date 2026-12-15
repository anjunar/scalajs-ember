package ember.editor.browser

import ember.editor.core.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** The repair of §15.4, as far as it is a rule.
  *
  * Until 2.1 these two tests were part of `CompositionSpec`, which moved to `ember-input` with the
  * composition protocol. The repair itself rebuilds DOM and stays here; the engine-level behaviour
  * is in `mutation-race.spec.mjs`.
  */
final class RecoverySpec extends AnyFlatSpec with Matchers {

  "A repair" should "say what it did" in {
    RecoveryOutcome.Clean.render should include("stimmt")
    RecoveryOutcome.Repaired(Vector(NodeId("p1")), 1).render should include("p1")
    RecoveryOutcome
      .Exhausted(Vector(HydrationProblem.TextMismatch(NodeId("t1"), "a", "b")))
      .render should include("t1")
  }

  it should "allow exactly one retry by default" in {
    // §15.4: "Reparatur hat einen begrenzten Wiederholungsversuch" -- singular, because a rebuild
    // is itself a mutation and a failing repair produces the same records again.
    RecoveryController.DefaultLimit shouldBe 1
  }
}
