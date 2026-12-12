package org.kduda.greedy.rules.behaviours

import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import org.kduda.greedy.rules.testing.InMemoryTable
import org.kduda.greedy.rules.testing.Inducer
import org.kduda.greedy.rules.testing.RuleRow
import org.scalatest.Args
import org.scalatest.Reporter
import org.scalatest.events.Event
import org.scalatest.events.TestFailed
import org.scalatest.events.TestPending
import org.scalatest.events.TestSucceeded
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

import scala.collection.mutable

/** A registry test on an inducer that does not implement the entry yet is pending while it fails and fails once it
  * passes, so the change that implements the entry also takes it off the inducer's list.
  */
class InducerSuiteSpec extends AnyFunSuite with Matchers {

  test("a registry test is pending while it fails on an inducer that does not implement the entry") {
    outcome(passes = false) shouldBe a[TestPending]
  }

  test("a registry test fails once it passes there") {
    outcome(passes = true) shouldBe a[TestFailed]
  }

  test("a registry test runs as usual on an inducer that implements the entry") {
    outcome(passes = true, pendingRegistry = Set.empty) shouldBe a[TestSucceeded]
  }

  private def outcome(passes: Boolean, pendingRegistry: Set[Int] = Set(RegistryNumber)): Event = {
    val events = mutable.Buffer.empty[Event]
    val reporter: Reporter = event => events += event
    new OneRegistryTest(new NoRules(pendingRegistry), passes).run(None, Args(reporter))
    val outcomes = events.collect { case e @ (_: TestSucceeded | _: TestFailed | _: TestPending) => e }
    outcomes should have size 1
    outcomes.head
  }

  private val RegistryNumber = 99

  private final class NoRules(override val pendingRegistry: Set[Int]) extends Inducer {
    override def name: String = "no rules"
    override def rules(table: InMemoryTable, mode: Mode, heuristic: Heuristic): Seq[RuleRow] = Seq.empty
    override def inconsistentTableFailure: Class[_ <: Exception] = classOf[IllegalStateException]
  }

  private final class OneRegistryTest(inducer: Inducer, passes: Boolean) extends InducerSuite(inducer) {
    test(s"registry #$RegistryNumber") {
      registry(RegistryNumber) {
        if (!passes) fail("not implemented")
      }
    }
  }
}
