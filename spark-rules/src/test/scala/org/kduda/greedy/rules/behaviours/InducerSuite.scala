package org.kduda.greedy.rules.behaviours

import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import org.kduda.greedy.rules.testing.EngineInducer
import org.kduda.greedy.rules.testing.InMemoryTable
import org.kduda.greedy.rules.testing.Inducer
import org.kduda.greedy.rules.testing.PendingUntilImplemented
import org.kduda.greedy.rules.testing.Rules
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

/** A suite of expectations that holds for every [[Inducer]]: the engine and the reference implementation run the same
  * tables and expected lists. Tests on the engine are pending until Phase 3 implements it; a test named after a
  * registry entry stays pending while the inducer does not implement that entry yet.
  */
abstract class InducerSuite(protected val inducer: Inducer)
    extends AnyFunSuite
    with Matchers
    with PendingUntilImplemented {

  /** The rules in the compact legacy notation, sorted (see [[Rules.render]]). */
  protected def rules(
      table: InMemoryTable,
      mode: Mode = Mode.DECISION_TABLE,
      heuristic: Heuristic = Heuristic.M
  ): Seq[String] = Rules.render(inducer.rules(table, mode, heuristic))

  /** Runs `body`, reported as pending while the engine is a stub. */
  protected def checked(body: => Unit): Unit =
    if (inducer eq EngineInducer) { pendingUntilFixed(body); () }
    else body

  /** Runs `body` once the inducer implements registry entry `number`; until then the test is pending. */
  protected def registry(number: Int)(body: => Unit): Unit = {
    if (inducer.pendingRegistry(number)) pending
    checked(body)
  }
}
