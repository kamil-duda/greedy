package org.kduda.greedy.rules

import org.apache.spark.sql.DataFrame
import org.kduda.greedy.rules.testing.PendingUntilImplemented
import org.kduda.greedy.rules.testing.Rules
import org.kduda.greedy.rules.testing.Tables.table
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

/** Port of the legacy `DecisionTablePreparationTest`, expressed through rules: duplicate removal, most-common-decision
  * (MCD) inconsistency removal and the decision tables of mode `is`. Heuristic M unless stated otherwise. The lists of
  * the first, second and fourth test were derived by hand and checked against the legacy code on 2026-11-08. Pending
  * until Phase 3 implements [[RuleInduction.induce]].
  */
class PreparationSpec extends AnyFunSuite with Matchers with PendingUntilImplemented {

  private def rules(table: DataFrame, mode: Mode = Mode.DECISION_TABLE, heuristic: Heuristic = Heuristic.M) =
    Rules.render(RuleInduction.induce(table, mode, heuristic))

  test("the most common decision is counted after removing duplicate rows") {
    pendingUntilFixed {
      // MCD counts distinct rows: raw n=4, y=3; distinct y=3, n=2
      rules(table("A,D", "0,y", "0,n", "1,n", "1,n", "1,n", "2,y", "3,y")) shouldBe Seq(
        "A=0 => D=y [1]",
        "A=1 => D=n [1]",
        "A=2 => D=y [1]",
        "A=3 => D=y [1]"
      )
    }
  }

  test("an inconsistent group takes the globally most frequent decision") {
    pendingUntilFixed {
      rules(table("A,D", "0,y", "0,n", "1,n", "2,n", "3,y")) shouldBe Seq(
        "A=0 => D=n [1]",
        "A=1 => D=n [1]",
        "A=2 => D=n [1]",
        "A=3 => D=y [1]"
      )
    }
  }

  test("registry #2: MCD ties go to the smallest decision value") {
    pendingUntilFixed {
      // legacy: ties in the frequency ranking had no defined order, so A=0 got y or n
      rules(table("A,D", "0,y", "0,n", "1,y", "2,n")) shouldBe Seq("A=0 => D=n [1]", "A=1 => D=y [1]", "A=2 => D=n [1]")
    }
  }

  test("an information system gives one decision table per column, that column last, the others in upload order") {
    pendingUntilFixed {
      // every condition separates both rows, so each rule takes the earliest remaining column
      Heuristic.values.foreach { heuristic =>
        withClue(s"$heuristic: ") {
          rules(table("B,A,C", "0,0,x", "1,1,y"), Mode.INFORMATION_SYSTEM, heuristic) shouldBe Seq(
            "A=0 => B=0 [1]",
            "A=1 => B=1 [1]",
            "B=0 => A=0 [1]",
            "B=0 => C=x [1]",
            "B=1 => A=1 [1]",
            "B=1 => C=y [1]"
          )
        }
      }
    }
  }

  test("a table with one decision value yields no rules") {
    pendingUntilFixed {
      rules(table("A,D", "0,y", "1,y")) shouldBe empty
    }
  }

  test("a header-only table yields no rules") {
    pendingUntilFixed {
      rules(table("A,B,D")) shouldBe empty
    }
  }
}
