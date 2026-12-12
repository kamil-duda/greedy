package org.kduda.greedy.rules

import org.kduda.greedy.rules.oracle.Oracle
import org.kduda.greedy.rules.oracle.Semantics
import org.kduda.greedy.rules.testing.EngineInducer
import org.kduda.greedy.rules.testing.Generators
import org.kduda.greedy.rules.testing.Rules
import org.kduda.greedy.rules.testing.ScalaCheckDefaults
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

import scala.util.Failure
import scala.util.Success
import scala.util.Try

/** The engine against the reference implementation on generated tables, under the semantics the engine has now. */
class EngineOracleSpec extends AnyFunSuite with Matchers with ScalaCheckDefaults {

  private val reference = Semantics.afterRegistry(10)

  test("the engine induces the reference's rules") {
    forAll(Generators.tables, Generators.modes, Generators.heuristics) { (table, mode, heuristic) =>
      Try(Oracle.induce(table, mode, heuristic, reference)) match {
        case Success(expected) =>
          Rules.render(EngineInducer.rules(table, mode, heuristic)) shouldBe Rules.render(expected)
        case Failure(_: NoSuchElementException) =>
          // an inconsistent group legacy left alone
          an[IllegalStateException] should be thrownBy EngineInducer.rules(table, mode, heuristic)
        case Failure(other) => throw other
      }
    }
  }
}
