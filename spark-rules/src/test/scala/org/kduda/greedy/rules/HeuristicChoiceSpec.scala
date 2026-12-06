package org.kduda.greedy.rules

import org.apache.spark.sql.DataFrame
import org.kduda.greedy.rules.testing.PendingUntilImplemented
import org.kduda.greedy.rules.testing.Rules
import org.kduda.greedy.rules.testing.Tables.table
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

/** Port of the legacy `HeuristicChoiceTest`: which attribute each heuristic adds to a rule, how ties are broken, how
  * identical rules merge and what support they get. Tables and expected lists are the legacy ones, verified against the
  * legacy code on 2026-10-27; they differ between heuristics and column orders, which is what makes them discriminate.
  * Pending until Phase 3 implements [[RuleInduction.induce]].
  */
class HeuristicChoiceSpec extends AnyFunSuite with Matchers with PendingUntilImplemented {

  // T1: for row (0,0,y), M(T(A))=2 vs M(T(B))=1, but RM(T(A))=2/5 < RM(T(B))=1/2
  private def t1: DataFrame = table("A,B,D", "0,0,y", "0,1,y", "0,2,y", "0,3,n", "0,4,n", "1,0,n")

  // T1': the same data with the condition columns swapped
  private def t1Swapped: DataFrame = table("B,A,D", "0,0,y", "1,0,y", "2,0,y", "3,0,n", "4,0,n", "0,1,n")

  private def rules(heuristic: Heuristic, table: DataFrame): Seq[String] =
    Rules.render(RuleInduction.induce(table, Mode.DECISION_TABLE, heuristic))

  private val all: Seq[Heuristic] = Heuristic.values.toSeq

  test("M prefers the fewest other-decision rows while RM prefers the lowest ratio") {
    pendingUntilFixed {
      rules(Heuristic.M, t1) shouldBe Seq(
        "A=1 => D=n [1]",
        "B=0 & A=0 => D=y [1]",
        "B=1 => D=y [1]",
        "B=2 => D=y [1]",
        "B=3 => D=n [1]",
        "B=4 => D=n [1]"
      )
      rules(Heuristic.RM, t1) shouldBe Seq(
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
    pendingUntilFixed {
      val expected = Seq(
        "A=0 & B=0 => D=y [1]",
        "A=0 & B=1 => D=y [1]",
        "A=0 & B=2 => D=y [1]",
        "A=1 => D=n [1]",
        "B=3 => D=n [1]",
        "B=4 => D=n [1]"
      )
      rules(Heuristic.MAX_COV, t1) shouldBe expected
      rules(Heuristic.POLY, t1) shouldBe expected
    }
  }

  test("log breaks exact score ties by column order") {
    pendingUntilFixed {
      // for row (0,0,y) both attributes score exactly 1.0: 1/log2(2) and 2/log2(4)
      rules(Heuristic.LOG, t1) shouldBe Seq(
        "A=0 & B=0 => D=y [1]",
        "A=1 => D=n [1]",
        "B=1 => D=y [1]",
        "B=2 => D=y [1]",
        "B=3 => D=n [1]",
        "B=4 => D=n [1]"
      )
      rules(Heuristic.LOG, t1Swapped) shouldBe Seq(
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
    pendingUntilFixed {
      rules(Heuristic.POLY, t1Swapped) shouldBe Seq(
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
    pendingUntilFixed {
      rules(Heuristic.MAX_COV, t1Swapped) shouldBe Seq(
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
    pendingUntilFixed {
      all.foreach { heuristic =>
        withClue(s"$heuristic: ") {
          rules(heuristic, table("A,B,D", "0,0,y", "0,1,n", "1,0,n", "1,1,y")) shouldBe Seq(
            "A=0 & B=0 => D=y [1]",
            "A=0 & B=1 => D=n [1]",
            "A=1 & B=0 => D=n [1]",
            "A=1 & B=1 => D=y [1]"
          )
          rules(heuristic, table("B,A,D", "0,0,y", "1,0,n", "0,1,n", "1,1,y")) shouldBe Seq(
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
    pendingUntilFixed {
      all.foreach { heuristic =>
        withClue(s"$heuristic: ") {
          rules(heuristic, table("A,B,D", "0,0,y", "0,1,y", "1,0,n", "1,1,n")) shouldBe Seq(
            "A=0 => D=y [2]",
            "A=1 => D=n [2]"
          )
        }
      }
    }
  }

  test("attributes that do not separate decisions are not chosen") {
    pendingUntilFixed {
      // C is constant: choosing it changes nothing; maxCov's beta > 0 filter is what skips it there
      all.foreach { heuristic =>
        withClue(s"$heuristic: ") {
          rules(heuristic, table("C,A,D", "k,0,y", "k,1,n")) shouldBe Seq("A=0 => D=y [1]", "A=1 => D=n [1]")
        }
      }
    }
  }

  test("empty cells in a consistent table are ordinary values") {
    pendingUntilFixed {
      // an empty condition or decision matches only other empty cells; legacy printed it as null
      val withEmpty = table("A,B,D", ",0,y", ",1,", "1,0,n")
      Seq(Heuristic.M, Heuristic.RM, Heuristic.POLY, Heuristic.LOG).foreach { heuristic =>
        withClue(s"$heuristic: ") {
          rules(heuristic, withEmpty) shouldBe Seq("A=1 => D=n [1]", "A=null & B=0 => D=y [1]", "B=1 => D=null [1]")
        }
      }
      // maxCov: for ("",1,"") both columns have alpha 0, so the tie goes to A
      rules(Heuristic.MAX_COV, withEmpty) shouldBe Seq(
        "A=1 => D=n [1]",
        "A=null & B=0 => D=y [1]",
        "A=null & B=1 => D=null [1]"
      )
    }
  }

  test("registry #10: an empty condition in an inconsistent group no longer crashes") {
    pendingUntilFixed {
      // legacy: the MCD join never matched the null condition, so the pair stayed inconsistent and every heuristic
      // threw NoSuchElementException; now MCD gives the "" group the decision n, which leaves one decision value
      all.foreach { heuristic =>
        withClue(s"$heuristic: ") {
          rules(heuristic, table("A,D", ",y", ",n", "1,n")) shouldBe empty
        }
      }
    }
  }
}
