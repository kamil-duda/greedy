package org.kduda.greedy.rules.testing

import org.kduda.greedy.rules.oracle.Oracle
import org.kduda.greedy.rules.oracle.Semantics
import org.scalacheck.Gen
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

import scala.util.Failure
import scala.util.Success
import scala.util.Try

/** The engine against the reference implementation on `tables`, under the semantics the engine has now, with
  * [[Generators.minSuccessful]] samples.
  */
abstract class EngineAgainstReference(tables: Gen[InMemoryTable], description: String)
    extends AnyFunSuite
    with Matchers
    with ScalaCheckDefaults {

  private val reference = Semantics.Target

  test(s"the engine induces the reference's rules on $description") {
    forAll(tables, Generators.modes, Generators.heuristics) { (table, mode, heuristic) =>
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
