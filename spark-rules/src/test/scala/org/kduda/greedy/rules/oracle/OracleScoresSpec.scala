package org.kduda.greedy.rules.oracle

import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.testing.Generators
import org.kduda.greedy.rules.testing.ScalaCheckDefaults
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

class OracleScoresSpec extends AnyFunSuite with Matchers with ScalaCheckDefaults {

  private val arithmetics = Seq(Arithmetic.Legacy, Arithmetic.Exact)

  /** Counts with the given RM fraction `m / nTa`. */
  private def rm(m: Long, nTa: Long): Counts = Counts(nTa, nTa - m, nTa, nTa - m)

  /** Counts with the given `beta` and `alpha + 2`. */
  private def log(beta: Long, alphaPlusTwo: Long): Counts = {
    val nTd = alphaPlusTwo - 1
    Counts(nTd + beta, nTd, 1, 1)
  }

  test("helpers build the intended counts") {
    rm(1, 3) shouldBe Counts(3, 2, 3, 2)
    log(2, 25).beta shouldBe 2
    log(2, 25).alpha shouldBe 23
  }

  for (heuristic <- Heuristic.values; arithmetic <- arithmetics) {
    test(s"$heuristic under $arithmetic compares as a total preorder") {
      val compare = OracleScores.compare(heuristic, arithmetic) _
      forAll(Generators.counts, Generators.counts, Generators.counts) { (x, y, z) =>
        compare(x, x) shouldBe 0
        Integer.signum(compare(x, y)) shouldBe -Integer.signum(compare(y, x))
        if (compare(x, y) <= 0 && compare(y, z) <= 0) compare(x, z) should be <= 0
      }
    }
  }

  test("maxCov considers only conditions that remove a row with another decision; the others consider every one") {
    forAll(Generators.counts) { c =>
      OracleScores.eligible(Heuristic.MAX_COV, c) shouldBe (c.beta > 0)
      Seq(Heuristic.M, Heuristic.RM, Heuristic.POLY, Heuristic.LOG).foreach { heuristic =>
        OracleScores.eligible(heuristic, c) shouldBe true
      }
    }
  }

  test("each heuristic prefers the better score in both arithmetics") {
    for (arithmetic <- arithmetics) {
      withClue(s"$arithmetic: ") {
        // M and RM: fewer other-decision rows; maxCov: fewer same-decision rows lost; poly and log: more removed
        OracleScores.compare(Heuristic.M, arithmetic)(Counts(10, 5, 4, 3), Counts(10, 5, 4, 2)) should be < 0
        OracleScores.compare(Heuristic.RM, arithmetic)(rm(1, 3), rm(1, 2)) should be < 0
        OracleScores.compare(Heuristic.MAX_COV, arithmetic)(Counts(10, 5, 4, 4), Counts(10, 5, 4, 3)) should be < 0
        OracleScores.compare(Heuristic.POLY, arithmetic)(Counts(10, 5, 4, 4), Counts(10, 5, 5, 4)) should be < 0
        OracleScores.compare(Heuristic.LOG, arithmetic)(log(2, 2), log(1, 2)) should be < 0
      }
    }
  }

  test("RM fractions that are equal as Float32 tie under Legacy and are ordered under Exact") {
    val third = rm(1, 3)
    // a fraction just above 1/3 whose Float32 quotient rounds to 1.0f/3.0f, denominators near 2^24
    val candidates = for {
      nTa <- ((1 << 24) - 64 until (1 << 24)).iterator
      m <- (nTa / 3 - 1 to nTa / 3 + 1).iterator
      if m.toFloat / nTa.toFloat == 1.0f / 3.0f && 3L * m != nTa
    } yield rm(m.toLong, nTa.toLong)
    val nearThird = candidates.next()

    OracleScores.compare(Heuristic.RM, Arithmetic.Legacy)(third, nearThird) shouldBe 0
    val exact = OracleScores.compare(Heuristic.RM, Arithmetic.Exact)(third, nearThird)
    exact should not be 0
    exact shouldBe Integer.signum((BigInt(nearThird.nTa) - BigInt(3) * nearThird.m).toInt)
  }

  test("log scores 1/log2(2) and 2/log2(4) tie in both arithmetics") {
    for (arithmetic <- arithmetics) {
      OracleScores.compare(Heuristic.LOG, arithmetic)(log(1, 2), log(2, 4)) shouldBe 0
    }
  }

  test("log scores 1/log2(5) and 2/log2(25) tie exactly, and also in legacy doubles on this JVM") {
    OracleScores.compare(Heuristic.LOG, Arithmetic.Exact)(log(1, 5), log(2, 25)) shouldBe 0
    // pinned: 1 / (log10(5) / log10(2)) and 2 / (log10(25) / log10(2)) are both 0.430676558073393 here
    OracleScores.compare(Heuristic.LOG, Arithmetic.Legacy)(log(1, 5), log(2, 25)) shouldBe 0
  }

  test("log scores 1/log2(5) and 3/log2(125) tie exactly, while legacy doubles prefer the second") {
    OracleScores.compare(Heuristic.LOG, Arithmetic.Exact)(log(1, 5), log(3, 125)) shouldBe 0
    // pinned: legacy computes 0.430676558073393 against 0.4306765580733931 on this JVM
    OracleScores.compare(Heuristic.LOG, Arithmetic.Legacy)(log(1, 5), log(3, 125)) shouldBe 1
  }
}
