package org.kduda.greedy.rules.behaviours

import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import org.kduda.greedy.rules.testing.InMemoryTable
import org.kduda.greedy.rules.testing.Inducer
import org.kduda.greedy.rules.testing.Rules
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

/** A suite of expectations that holds for every [[Inducer]]: the engine and the reference implementation run the same
  * tables and expected lists. A test named after a registry entry is pending on an inducer that does not implement that
  * entry yet, while it fails there; once it passes it fails, so the change that implements the entry also takes it off
  * the inducer's `pendingRegistry`.
  */
abstract class InducerSuite(protected val inducer: Inducer) extends AnyFunSuite with Matchers {

  /** The rules in the compact legacy notation, sorted (see [[Rules.render]]). */
  protected def rules(
      table: InMemoryTable,
      mode: Mode = Mode.DECISION_TABLE,
      heuristic: Heuristic = Heuristic.M
  ): Seq[String] = Rules.render(inducer.rules(table, mode, heuristic))

  /** Runs `body`; on an inducer that does not implement registry entry `number` yet, it must fail, as a pending test.
    */
  protected def registry(number: Int)(body: => Unit): Unit =
    if (inducer.pendingRegistry(number)) {
      val _ = pendingUntilFixed(body)
    } else body
}
