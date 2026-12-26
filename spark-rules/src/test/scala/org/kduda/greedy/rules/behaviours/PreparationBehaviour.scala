package org.kduda.greedy.rules.behaviours

import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import org.kduda.greedy.rules.testing.InMemoryTable
import org.kduda.greedy.rules.testing.InMemoryTable.literal
import org.kduda.greedy.rules.testing.Inducer

/** Port of the legacy `DecisionTablePreparationTest`, expressed through rules: duplicate removal, most-common-decision
  * (MCD) inconsistency removal and the decision tables of mode `is`. Heuristic M unless stated otherwise. The lists of
  * the first, second and fourth test were derived by hand and checked against the legacy code on 2026-11-08.
  */
abstract class PreparationBehaviour(inducer: Inducer) extends InducerSuite(inducer) {

  test("the most common decision is counted after removing duplicate rows") {
    // MCD counts distinct rows: raw n=4, y=3; distinct y=3, n=2
    rules(literal("A,D", "0,y", "0,n", "1,n", "1,n", "1,n", "2,y", "3,y")) shouldBe Seq(
      "A=0 => D=y [1]",
      "A=1 => D=n [1]",
      "A=2 => D=y [1]",
      "A=3 => D=y [1]"
    )
  }

  test("an inconsistent group takes the globally most frequent decision") {
    rules(literal("A,D", "0,y", "0,n", "1,n", "2,n", "3,y")) shouldBe Seq(
      "A=0 => D=n [1]",
      "A=1 => D=n [1]",
      "A=2 => D=n [1]",
      "A=3 => D=y [1]"
    )
  }

  test("registry #2: MCD ties go to the smallest decision value") {
    registry(2) {
      // legacy: ties in the frequency ranking had no defined order, so A=0 got y or n
      rules(literal("A,D", "0,y", "0,n", "1,y", "2,n")) shouldBe Seq(
        "A=0 => D=n [1]",
        "A=1 => D=y [1]",
        "A=2 => D=n [1]"
      )
    }
  }

  test("an information system gives one decision table per column, that column last, the others in upload order") {
    // every condition separates both rows, so each rule takes the earliest remaining column
    Heuristic.values.foreach { heuristic =>
      withClue(s"$heuristic: ") {
        rules(literal("B,A,C", "0,0,x", "1,1,y"), Mode.INFORMATION_SYSTEM, heuristic) shouldBe Seq(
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

  test("registry #9: an empty cell, MISSING, NULL and ? in any case are one value: missing") {
    registry(9) {
      // four rows become one, so y counts once
      val table = literal("a,d", "?,y", "NULL,y", "missing,y", ",y", "1,n")
      rules(table) shouldBe Seq("a=1 => d=n [1]", "a=null => d=y [1]")
      inducer.rules(table, Mode.DECISION_TABLE, Heuristic.M).flatMap(_.conditions) should contain("a" -> "")
      rules(literal("a,d", "Null,y", "MiSsInG,y", "?,n", "1,n", "2,n")) shouldBe empty
    }
  }

  test("registry #9: a row whose decision is missing is left out") {
    registry(9) {
      everyHeuristic { heuristic =>
        rulesOf(heuristic, literal("a,d", "1,y", "2,n", "3,?")) shouldBe Seq("a=1 => d=y [1]", "a=2 => d=n [1]")
        rulesOf(heuristic, literal("a,d", "1,y", "1,", "2,n")) shouldBe Seq("a=1 => d=y [1]", "a=2 => d=n [1]")
      }
    }
  }

  test("registry #9: in an information system each decision table leaves out rows of its own") {
    registry(9) {
      rules(literal("a,b", "1,x", "?,y", "2,z"), Mode.INFORMATION_SYSTEM) shouldBe Seq(
        "a=1 => b=x [1]",
        "a=2 => b=z [1]",
        "a=null => b=y [1]",
        "b=x => a=1 [1]",
        "b=z => a=2 [1]"
      )
    }
  }

  test("registry #9: missing decisions alone, or beside one other value, give no rules") {
    registry(9) {
      everyHeuristic { heuristic =>
        rulesOf(heuristic, literal("a,d", "1,?", "2,", "3,NULL")) shouldBe empty
        rulesOf(heuristic, literal("a,d", "1,y", "2,?", "3,y")) shouldBe empty
      }
    }
  }

  test("registry #9: other texts are values, also when they look alike") {
    rules(literal("a,d", " ?,y", "N/A,n", "??,x", "NULL ,z", "nulls,v")) should have size 5
    rules(InMemoryTable(Vector("a", "d"), Vector(Vector("?\n", "y"), Vector("?", "n"), Vector("mıssıng", "x")))) should
      have size 3
  }

  test("a table with one decision value yields no rules") {
    rules(literal("A,D", "0,y", "1,y")) shouldBe empty
  }

  test("a header-only table yields no rules") {
    rules(literal("A,B,D")) shouldBe empty
  }

  private def everyHeuristic(check: Heuristic => Unit): Unit =
    Heuristic.values.foreach(heuristic => withClue(s"$heuristic: ")(check(heuristic)))

  private def rulesOf(heuristic: Heuristic, table: InMemoryTable): Seq[String] =
    rules(table, Mode.DECISION_TABLE, heuristic)
}
