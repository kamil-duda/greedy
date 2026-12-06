package org.kduda.greedy.rules.behaviours

import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import org.kduda.greedy.rules.testing.InMemoryTable
import org.kduda.greedy.rules.testing.InMemoryTable.literal
import org.kduda.greedy.rules.testing.Inducer

/** Port of the legacy `HeuristicChoiceTest`: which attribute each heuristic adds to a rule, how ties are broken, how
  * identical rules merge and what support they get. Tables and expected lists are the legacy ones, verified against the
  * legacy code on 2026-10-27; they differ between heuristics and column orders, which is what makes them discriminate.
  */
abstract class HeuristicChoiceBehaviour(inducer: Inducer) extends InducerSuite(inducer) {

  // T1: for row (0,0,y), M(T(A))=2 vs M(T(B))=1, but RM(T(A))=2/5 < RM(T(B))=1/2
  private val t1: InMemoryTable = literal("A,B,D", "0,0,y", "0,1,y", "0,2,y", "0,3,n", "0,4,n", "1,0,n")

  // T1': the same data with the condition columns swapped
  private val t1Swapped: InMemoryTable = literal("B,A,D", "0,0,y", "1,0,y", "2,0,y", "3,0,n", "4,0,n", "0,1,n")

  private def rulesOf(heuristic: Heuristic, table: InMemoryTable): Seq[String] =
    rules(table, Mode.DECISION_TABLE, heuristic)

  private val all: Seq[Heuristic] = Heuristic.values.toSeq

  test("M prefers the fewest other-decision rows while RM prefers the lowest ratio") {
    checked {
      rulesOf(Heuristic.M, t1) shouldBe Seq(
        "A=1 => D=n [1]",
        "B=0 & A=0 => D=y [1]",
        "B=1 => D=y [1]",
        "B=2 => D=y [1]",
        "B=3 => D=n [1]",
        "B=4 => D=n [1]"
      )
      rulesOf(Heuristic.RM, t1) shouldBe Seq(
        "A=0 & B=0 => D=y [1]",
        "A=1 => D=n [1]",
        "B=1 => D=y [1]",
        "B=2 => D=y [1]",
        "B=3 => D=n [1]",
        "B=4 => D=n [1]"
      )
    }
  }

  test("maxCov and poly prefer the smallest loss of same-decision rows") {
    checked {
      val expected = Seq(
        "A=0 & B=0 => D=y [1]",
        "A=0 & B=1 => D=y [1]",
        "A=0 & B=2 => D=y [1]",
        "A=1 => D=n [1]",
        "B=3 => D=n [1]",
        "B=4 => D=n [1]"
      )
      rulesOf(Heuristic.MAX_COV, t1) shouldBe expected
      rulesOf(Heuristic.POLY, t1) shouldBe expected
    }
  }

  test("log breaks exact score ties by column order") {
    checked {
      // for row (0,0,y) both attributes score exactly 1.0: 1/log2(2) and 2/log2(4)
      rulesOf(Heuristic.LOG, t1) shouldBe Seq(
        "A=0 & B=0 => D=y [1]",
        "A=1 => D=n [1]",
        "B=1 => D=y [1]",
        "B=2 => D=y [1]",
        "B=3 => D=n [1]",
        "B=4 => D=n [1]"
      )
      rulesOf(Heuristic.LOG, t1Swapped) shouldBe Seq(
        "A=1 => D=n [1]",
        "B=0 & A=0 => D=y [1]",
        "B=1 => D=y [1]",
        "B=2 => D=y [1]",
        "B=3 => D=n [1]",
        "B=4 => D=n [1]"
      )
    }
  }

  test("poly ignores column order when scores differ") {
    checked {
      rulesOf(Heuristic.POLY, t1Swapped) shouldBe Seq(
        "A=0 & B=0 => D=y [1]",
        "A=1 => D=n [1]",
        "B=1 => D=y [1]",
        "B=2 => D=y [1]",
        "B=3 => D=n [1]",
        "B=4 => D=n [1]"
      )
    }
  }

  test("maxCov rules depend on column order") {
    checked {
      rulesOf(Heuristic.MAX_COV, t1Swapped) shouldBe Seq(
        "A=0 & B=0 => D=y [1]",
        "A=0 & B=1 => D=y [1]",
        "A=0 & B=2 => D=y [1]",
        "B=0 & A=1 => D=n [1]",
        "B=3 => D=n [1]",
        "B=4 => D=n [1]"
      )
    }
  }

  test("ties go to the earliest column for every heuristic") {
    checked {
      all.foreach { heuristic =>
        withClue(s"$heuristic: ") {
          rulesOf(heuristic, literal("A,B,D", "0,0,y", "0,1,n", "1,0,n", "1,1,y")) shouldBe Seq(
            "A=0 & B=0 => D=y [1]",
            "A=0 & B=1 => D=n [1]",
            "A=1 & B=0 => D=n [1]",
            "A=1 & B=1 => D=y [1]"
          )
          rulesOf(heuristic, literal("B,A,D", "0,0,y", "1,0,n", "0,1,n", "1,1,y")) shouldBe Seq(
            "B=0 & A=0 => D=y [1]",
            "B=0 & A=1 => D=n [1]",
            "B=1 & A=0 => D=n [1]",
            "B=1 & A=1 => D=y [1]"
          )
        }
      }
    }
  }

  test("identical rules from different rows are merged and support is counted") {
    checked {
      all.foreach { heuristic =>
        withClue(s"$heuristic: ") {
          rulesOf(heuristic, literal("A,B,D", "0,0,y", "0,1,y", "1,0,n", "1,1,n")) shouldBe Seq(
            "A=0 => D=y [2]",
            "A=1 => D=n [2]"
          )
        }
      }
    }
  }

  test("attributes that do not separate decisions are not chosen") {
    checked {
      // C is constant: choosing it changes nothing; maxCov's beta > 0 filter is what skips it there
      all.foreach { heuristic =>
        withClue(s"$heuristic: ") {
          rulesOf(heuristic, literal("C,A,D", "k,0,y", "k,1,n")) shouldBe Seq("A=0 => D=y [1]", "A=1 => D=n [1]")
        }
      }
    }
  }

  test("RM can choose an attribute that does not narrow the table, and keeps it") {
    checked {
      // for (k,0,0,y) and (k,1,1,y) the constant A scores RM 2/5 against 1/2 for B and C, so A comes first; legacy
      // keeps such a condition. Derived by hand (Phase 3 plan, Task 6 confirms it against the legacy code).
      rulesOf(Heuristic.RM, literal("A,B,C,D", "k,0,0,y", "k,0,1,n", "k,1,0,n", "k,1,1,y", "k,2,2,y")) shouldBe Seq(
        "A=k & B=0 & C=0 => D=y [1]",
        "A=k & B=1 & C=1 => D=y [1]",
        "B=0 & C=1 => D=n [1]",
        "B=1 & C=0 => D=n [1]",
        "B=2 => D=y [1]"
      )
    }
  }

  test("empty cells in a consistent table are ordinary values") {
    checked {
      // an empty condition or decision matches only other empty cells; legacy printed it as null
      val withEmpty = literal("A,B,D", ",0,y", ",1,", "1,0,n")
      Seq(Heuristic.M, Heuristic.RM, Heuristic.POLY, Heuristic.LOG).foreach { heuristic =>
        withClue(s"$heuristic: ") {
          rulesOf(heuristic, withEmpty) shouldBe Seq("A=1 => D=n [1]", "A=null & B=0 => D=y [1]", "B=1 => D=null [1]")
        }
      }
      // maxCov: for ("",1,"") both columns have alpha 0, so the tie goes to A
      rulesOf(Heuristic.MAX_COV, withEmpty) shouldBe Seq(
        "A=1 => D=n [1]",
        "A=null & B=0 => D=y [1]",
        "A=null & B=1 => D=null [1]"
      )
    }
  }

  test("registry #10: an empty condition in an inconsistent group no longer crashes") {
    registry(10) {
      // legacy: the MCD join never matched the null condition, so the pair stayed inconsistent and every heuristic
      // threw NoSuchElementException; now MCD gives the "" group the decision n, which leaves one decision value
      all.foreach { heuristic =>
        withClue(s"$heuristic: ") {
          rulesOf(heuristic, literal("A,D", ",y", ",n", "1,n")) shouldBe empty
        }
      }
    }
  }
}
