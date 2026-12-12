package org.kduda.greedy.rules

import org.apache.spark.sql.DataFrame
import org.kduda.greedy.rules.testing.InMemoryTable
import org.kduda.greedy.rules.testing.InMemoryTable.literal
import org.kduda.greedy.rules.testing.Rules
import org.kduda.greedy.rules.testing.Tables
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

/** [[RuleInduction.induce]] on degenerate tables (Review Focus 3) and its output contract. */
class RuleInductionSpec extends AnyFunSuite with Matchers {

  private def induce(table: InMemoryTable, mode: Mode, heuristic: Heuristic): DataFrame =
    RuleInduction.induce(Tables.dataFrame(table), mode, heuristic)

  test("one column, one row or identical rows give no rules, for every heuristic and mode") {
    for {
      table <- Seq(literal("D", "y", "n"), literal("A,D", "1,y"), literal("A,D", "1,y", "1,y"))
      mode <- Mode.values
      heuristic <- Heuristic.values
    } withClue(s"$table $mode $heuristic: ") {
      induce(table, mode, heuristic).count() shouldBe 0
    }
  }

  test("an all-empty decision column gives no rules") {
    Heuristic.values.foreach { heuristic =>
      induce(literal("A,D", "0,", "1,"), Mode.DECISION_TABLE, heuristic).count() shouldBe 0
    }
  }

  test("in mode is, a single-valued column gives no rules while the others do") {
    Heuristic.values.foreach { heuristic =>
      withClue(s"$heuristic: ") {
        val rules = Rules.rows(induce(literal("A,B,K", "0,0,k", "1,1,k"), Mode.INFORMATION_SYSTEM, heuristic))
        rules.map(_.decisionAttribute).distinct should contain theSameElementsAs Seq("A", "B")
      }
    }
  }

  test("the result has exactly the fields and types of RuleColumns.schema, also when empty") {
    induce(literal("A,D", "0,y", "1,n"), Mode.DECISION_TABLE, Heuristic.M).schema shouldBe RuleColumns.schema
    induce(literal("A,D", "0,y", "1,y"), Mode.DECISION_TABLE, Heuristic.M).schema shouldBe RuleColumns.schema
  }
}
