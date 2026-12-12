package org.kduda.greedy.rules

import org.kduda.greedy.rules.testing.EngineInducer
import org.kduda.greedy.rules.testing.Generators
import org.kduda.greedy.rules.testing.InMemoryTable
import org.scalacheck.Gen
import org.scalacheck.rng.Seed
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

/** Registry #1: rules are condition sets, and the engine never gives two rules with the same set, so de-duplicating by
  * set changes nothing. It holds by construction (the proof is in `RulePropertiesBehaviour`), so these cases pass
  * without any de-duplication step; they pin it per heuristic on one generated table with many rules.
  */
class RuleSetSpec extends AnyFunSuite with Matchers {

  /** The first generated table, from seed 1 on, with at least 30 rows, 4 condition columns and 3 decision values. */
  private val table: InMemoryTable = Iterator
    .iterate(Seed(1L))(_.next)
    .map(seed => Generators.tables.pureApply(Gen.Parameters.default, seed))
    .find(t => t.rows.size >= 30 && t.columns.size >= 5 && t.rows.map(_.last).filter(_.nonEmpty).distinct.size >= 3)
    .get

  Heuristic.values.foreach { heuristic =>
    test(s"registry #1: $heuristic gives no two rules with the same condition set") {
      Mode.values.foreach { mode =>
        withClue(s"$mode: ") {
          val rules = EngineInducer.rules(table, mode, heuristic)
          rules should not be empty
          rules.distinctBy(rule =>
            (rule.decisionAttribute, rule.conditions.toSet)
          ) should contain theSameElementsAs rules
        }
      }
    }
  }
}
